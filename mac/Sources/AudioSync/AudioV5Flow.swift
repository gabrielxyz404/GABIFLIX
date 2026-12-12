import Foundation

/**
 * Legendas v5 / F4: porte 1:1 de audiosync/V5Flow.java (consenso + arbitragem sobre janelas de áudio injetadas).
 * Mesmo fluxo, mesmas constantes, mesmas ordens de iteração: a paridade com o Java é verificada por vetores (V5Parity) no CI.
 */
enum AudioV5Flow {
    typealias Grab = (_ startMs: Int, _ lenMs: Int) throws -> AudioWindow?

    struct SubIn {
        let id: String
        let cues: [AudioCue]
        /** true = legenda PT que se pode aplicar; false = só referência (outro idioma) */
        let pt: Bool
        let variant: Int
        /** termos de release em comum com o nome do ficheiro (relScore): só desempata a escolha da PT dentro do grupo */
        let rel: Int
        init(_ id: String, _ cues: [AudioCue], _ pt: Bool, _ variant: Int, _ rel: Int = 0) {
            self.id = id; self.cues = cues; self.pt = pt; self.variant = variant; self.rel = rel
        }
    }

    final class Out {
        var dec = AudioDecision()
        var verdict: AudioArbiter.Verdict?
        var groups: AudioConsensus.Groups?
        /** índice (em subs) da legenda a mostrar; -1 = nenhuma */
        var chosen = -1
        var noGroup = false
        var windows = 0, regions = 0, rounds = 0
        var audioMs = 0, consensusNs = 0, arbiterNs = 0, bytesEst = 0, extraBytes = 0
        /** tempo (ns) à espera das janelas (rede + descodificação + VAD) e o do árbitro por ronda */
        var grabNs = 0
        var roundNs: [Int] = []
        private var lastArbiterNs = 0
        func endRound() { rounds += 1; roundNs.append(arbiterNs - lastArbiterNs); lastArbiterNs = arbiterNs }
        func phases() -> String {
            return "fases_ms espera_janelas=\(grabNs / 1_000_000) consenso=\(consensusNs / 1_000_000) arbitro=\(arbiterNs / 1_000_000) rondas_arbitro=[" + roundNs.map { String($0 / 1_000_000) }.joined(separator: ",") + "]"
        }
        var extraWins = 0
        var budgetStop = false
        var note = ""
        var xform: AudioConsensus.Xform?
    }

    static func describe(_ X: AudioConsensus.Xform) -> String {
        var sb = ""
        for i in 0..<X.from.count {
            if i > 0 { sb += " " }
            sb += String(format: "[%@ k=%.5f off=%+.0fms]", i == 0 ? "0" : "\(X.from[i] / 1000)s", X.k[i], X.off[i])
        }
        return sb
    }

    /** uma linha só com números (sem endereços nem nomes) */
    static func summary(_ o: Out?) -> String {
        guard let o = o else { return "" }
        var b = "v5"
        if o.noGroup { return b + " sem_grupo" }
        let v = o.verdict
        b += " estado=" + (v == nil ? "?" : AudioArbiter.STATE[v!.state])
        if let g = o.groups { b += " grupos=\(g.nGroups)" }
        b += " janelas=\(o.windows) extra=\(o.extraWins) regioes=\(o.regions)"
        b += " bytes_est_mb=\(o.bytesEst >> 20)"
        if let v = v {
            if let be = v.best, let se = v.second { b += String(format: " margem=%.1f", be.total - se.total) }
            if let be = v.best { b += " melhor{" + be.label() + "}" }
            if let se = v.second { b += " segunda{" + se.label() + "}" }
        }
        return b
    }

    private final class GroupInfo {
        var g = 0
        var mask: [AudioCue] = []
        var hasPt = false
        var obs: [AudioArbiter.Obs] = []
    }

    private static func nowNs() -> Int { return Int(DispatchTime.now().uptimeNanoseconds) }

    static func run(_ subs: [SubIn], _ act: Int, _ durMs: Int, _ posMs: Int, _ lenMs: Int, _ grabIn: @escaping Grab,
                    _ AP: AudioAligner.Params, _ AB: AudioArbiter.Params, _ CP: AudioConsensus.Params, _ nowMs: Int) throws -> Out {
        let o = Out()
        let grab: Grab = { st, ln in
            let tg = nowNs()
            defer { o.grabNs += nowNs() - tg }
            let w = try grabIn(st, ln)
            if w != nil || !AB.retryWin { return w }
            return try grabIn(st, ln)
        }
        var tr: [AudioConsensus.Track] = []
        for s in subs { tr.append(AudioConsensus.track(s.id, s.cues)) }
        let t0 = nowNs()
        let G = AudioConsensus.cluster(tr, CP)
        o.consensusNs = nowNs() - t0
        o.groups = G
        if G.group[act] < 0 {
            o.noGroup = true
            o.note = "a legenda ativa tem poucas falas para o consenso"
            o.dec.kind = .refused
            return o
        }
        var gi: [GroupInfo] = []
        for g in 0..<G.nGroups {
            let x = GroupInfo()
            x.g = g
            x.mask = subs[G.root[g]].cues
            for i in G.membersOf(g) where subs[i].pt { x.hasPt = true }
            gi.append(x)
        }
        var whole = [Bool](repeating: false, count: G.nGroups)
        for g in 0..<G.nGroups {
            let mm = G.membersOf(g)
            var w = true
            var corro = 0   // membros (PT ou referência) ligados ao pivô por um só troço, sem parcialidade: corroboram que a legenda é inteira
            for i in mm where i != G.root[g] {
                guard let e = G.toRoot[i] else { w = false; continue }
                if e.partial { if subs[i].pt { w = false }; continue }   // uma referência parcial (outro idioma, mais curta) não desfaz a prova dos outros
                if e.t.from.count != 1 { w = false } else { corro += 1 }
            }
            whole[g] = w && corro >= 1
        }
        var curK = [Double](repeating: Double.nan, count: G.nGroups)
        var curD = [Double](repeating: Double.nan, count: G.nGroups)
        let ga = G.group[act]
        do {
            let T = G.toRoot[act]!.t
            let mid = Double(tr[act].first() + tr[act].lastStart()) / 2.0
            let kT = T.scaleAt(mid), dT = T.offsetAt(mid)
            curK[ga] = 1.0 / kT
            curD[ga] = -dT / kT
        }
        var heard: [AudioWindow] = []
        var blk: [Int] = []
        var starts: [Int] = []
        var plan = AudioSyncSession.planNear(subs[act].cues, durMs, 3, lenMs, posMs, 300_000)
        var v: AudioArbiter.Verdict! = nil
        let maxWins = AB.maxRegions
        while true {
            var added = 0
            for p in plan {
                if heard.count >= maxWins { break }
                guard let w = try grab(p[0], p[1]) else { continue }
                o.bytesEst += Int(Double(w.durationMs) / 1000.0 * AB.bytesPerSec)
                heard.append(w)
                blk.append(0)
                starts.append(w.startMs)
                added += 1
                let ta = nowNs()
                for x in gi where x.hasPt {
                    let ob = AudioArbiter.observe(x.mask, [w], AP, AB)
                    for q in ob { q.win = heard.count - 1; x.obs.append(q) }
                }
                o.arbiterNs += nowNs() - ta
            }
            var all = [[AudioArbiter.Obs]](repeating: [], count: G.nGroups)
            let ta = nowNs()
            for x in gi {
                if !x.hasPt { all[x.g] = []; continue }
                AudioArbiter.regionize(x.obs, AB)
                all[x.g] = x.obs
            }
            v = AudioArbiter.decide(all, curK, curD, durMs, AB, whole)
            o.arbiterNs += nowNs() - ta
            o.endRound()
            if v.state != AudioArbiter.NEED_MORE || added == 0 || heard.count >= maxWins { break }
            let b = v.best
            let m = b == nil ? subs[G.root[ga]].cues : gi[b!.g].mask
            let bk = b == nil ? 1.0 : b!.k, bd = b == nil ? 0.0 : b!.deltaMs
            if AB.extraLenMs > 0 && AB.extraWins > 0 { break }
            plan = AudioSyncSession.planConfirm(m, bk, bd, durMs, 2, lenMs, starts)
            if plan.isEmpty { break }
        }
        if v.state == AudioArbiter.NEED_MORE && AB.extraLenMs > 0 && AB.extraWins > 0 && heard.count < AB.maxRegions + AB.extraWins {
            let bms = (AB.extraLenMs / AB.frameMs - 5) * AB.frameMs
            var b0 = v.best
            var extra = 0
            var extraBytes = 0
            var fi = 0, triedThirds = 0
            while true {
                if extra >= AB.extraWins || v.state != AudioArbiter.NEED_MORE { break }
                let f: Double
                let want = v.missingThirds & ~triedThirds
                if want != 0 {
                    let t = want.trailingZeroBitCount
                    triedThirds |= 1 << t
                    f = Double(2 * t + 1) / 6.0
                } else if fi < AB.extraFracs.count { f = AB.extraFracs[fi]; fi += 1 }
                else if AB.adaptFallback && fi < AB.extraFracs.count + 12 {
                    f = 0.05 + (Double(fi - AB.extraFracs.count) * 0.137 + 0.06).truncatingRemainder(dividingBy: 0.9); fi += 1
                }
                else { break }
                if AB.byteBudget > 0 && AB.bytesPerSec > 0 && Double(extraBytes) + Double(AB.extraLenMs) / 1000.0 * AB.bytesPerSec > Double(AB.byteBudget) { o.budgetStop = true; break }
                let m = b0 == nil ? subs[G.root[ga]].cues : gi[b0!.g].mask
                let bk = b0 == nil ? 1.0 : b0!.k, bd = b0 == nil ? 0.0 : b0!.deltaMs
                var st = planSpread(m, bk, bd, durMs, f, AB.extraLenMs, heard, AB.regionGapMs)
                if st < 0 && AB.adaptFallback {
                    st = planSpread(m, bk, bd, durMs, f, AB.extraLenMs, heard, AB.adaptGapMs, 0.05)
                    if st < 0 { st = planSpread(m, bk, bd, durMs, f, AB.extraLenMs, heard, AB.adaptGapMs, 0.15) }
                }
                if st < 0 { continue }
                guard let w = try grab(st, AB.extraLenMs) else { continue }
                heard.append(w)
                blk.append(bms)
                starts.append(w.startMs)
                extra += 1
                extraBytes += Int(Double(w.durationMs) / 1000.0 * AB.bytesPerSec)
                let ta = nowNs()
                for x in gi where x.hasPt {
                    let ob = AudioArbiter.observe(x.mask, [w], AP, AB, bms)
                    for q in ob { q.win = heard.count - 1; x.obs.append(q) }
                }
                var all = [[AudioArbiter.Obs]](repeating: [], count: G.nGroups)
                for x in gi {
                    if !x.hasPt { all[x.g] = []; continue }
                    AudioArbiter.regionize(x.obs, AB)
                    all[x.g] = x.obs
                }
                v = AudioArbiter.decide(all, curK, curD, durMs, AB, whole)
                b0 = v.best   // as janelas extra seguintes planeiam-se pela melhor hipótese ATUAL
                o.arbiterNs += nowNs() - ta
                o.endRound()
            }
            o.extraWins = extra
            o.extraBytes = extraBytes
        }
        if AB.refineMore && v.state == AudioArbiter.APPLY, let vb0 = v.best, !vb0.cur, vb0.coverage < AB.refineMoreCov {
            let v0: AudioArbiter.Verdict = v
            var add = 0, fj = 0
            let m = gi[vb0.g].mask
            let fr: [Double] = [0.20, 0.50, 0.80, 0.35, 0.65, 0.92, 0.12, 0.42, 0.72]
            let bms = (AB.extraLenMs / AB.frameMs - 5) * AB.frameMs
            while add < AB.refineMoreWins && fj < fr.count {
                let fF = fr[fj]; fj += 1
                let st = planSpread(m, vb0.k, vb0.deltaMs, durMs, fF, AB.extraLenMs, heard, AB.regionGapMs)
                if st < 0 { continue }
                guard let w = try grab(st, AB.extraLenMs) else { continue }
                heard.append(w); blk.append(bms); starts.append(w.startMs); add += 1
                for x in gi where x.hasPt {
                    let ob = AudioArbiter.observe(x.mask, [w], AP, AB, bms)
                    for q in ob { q.win = heard.count - 1; x.obs.append(q) }
                }
            }
            if add > 0 {
                var all2 = [[AudioArbiter.Obs]](repeating: [], count: G.nGroups)
                for x in gi {
                    if !x.hasPt { all2[x.g] = []; continue }
                    AudioArbiter.regionize(x.obs, AB)
                    all2[x.g] = x.obs
                }
                let v2 = AudioArbiter.decide(all2, curK, curD, durMs, AB, whole)
                o.extraWins += add
                if v2.state == AudioArbiter.APPLY, let b2 = v2.best, b2.g == vb0.g, hypDev(vb0, b2, durMs) <= AB.refineMoreMaxMs {
                    v2.note = String(format: "refineMore: +%d janelas, delta %+.0f -> %+.0f; ", add, vb0.deltaMs, b2.deltaMs) + v2.note
                    v = v2
                } else {
                    v0.note = String(format: "refineMore: +%d janelas não confirmam a mesma hipótese (%@): fica a anterior; ", add, AudioArbiter.STATE[v2.state]) + v0.note
                }
            }
        }
        o.verdict = v
        // os outros membros PT do grupo da melhor hipótese, cada um com a SUA máscara: só quando o veredicto do pivô não é APPLY/ALREADY
        var mem: [Member] = []
        if v.state != AudioArbiter.APPLY && v.state != AudioArbiter.ALREADY_ALIGNED, let vb = v.best {
            for i in G.membersOf(vb.g) {
                if !subs[i].pt || i == G.root[vb.g] { continue }
                var ob: [AudioArbiter.Obs] = []
                for wi in 0..<heard.count {
                    let q = blk[wi] == 0 ? AudioArbiter.observe(subs[i].cues, [heard[wi]], AP, AB) : AudioArbiter.observe(subs[i].cues, [heard[wi]], AP, AB, blk[wi])
                    for x in q { x.win = wi; ob.append(x) }
                }
                AudioArbiter.regionize(ob, AB)
                let m = Member(i: i, v: AudioArbiter.decide([ob], [1.0], [0.0], durMs, AB, [whole[vb.g]]))
                mem.append(m)
            }
        }
        o.windows = heard.count
        o.regions = v.regions
        for w in heard { o.audioMs += w.durationMs }
        o.bytesEst = Int(Double(o.audioMs) / 1000.0 * AB.bytesPerSec)
        var d = AudioDecision()
        defer { o.dec = d }
        d.note = v.describe()
        let longW = heard.filter { $0.durationMs >= AB.refineMinMs }
        let hw = longW.isEmpty ? heard : longW
        if v.state == AudioArbiter.ALREADY_ALIGNED {
            o.chosen = act
            d.kind = .ok
            d.msg = "A legenda já está sincronizada."
            return o
        }
        if v.state != AudioArbiter.APPLY {
            if AB.memberRetry && !mem.isEmpty, let sel = chooseMember(mem, subs, G, v, AB) {
                d.note += " | membro \(subs[sel.i].id) aceite com a sua máscara: " + sel.v.describe()
                return finish(o, &d, subs, act, sel.i, AudioConsensus.Xform.affine(1.0, 0.0), subs[sel.i].cues, sel.v.best!, sel.v.state == AudioArbiter.ALREADY_ALIGNED, hw, AP, AB, nowMs)
            }
            d.kind = .refused
            d.msg = v.state == AudioArbiter.SEGMENT_MISMATCH ? "A legenda parece ser de outra montagem do filme: não mexi." : "Sem confiança: o áudio não confirma esta legenda."
            return o
        }
        let b = v.best!
        var pick = -1
        if G.group[act] == b.g && subs[act].pt { pick = act }
        else {
            for i in G.membersOf(b.g) {
                if !subs[i].pt { continue }
                if pick < 0 { pick = i; continue }
                let better: Bool
                if subs[i].rel != subs[pick].rel { better = subs[i].rel > subs[pick].rel }
                else { better = (subs[i].variant == 0 && subs[pick].variant != 0) || (subs[i].variant == subs[pick].variant && tr[i].n > tr[pick].n) }
                if better { pick = i }
            }
        }
        if pick < 0 { d.kind = .refused; d.msg = "Sem legenda PT no grupo que o áudio confirma."; return o }
        d.note += pick != act ? " | troca para " + subs[pick].id : ""
        return finish(o, &d, subs, act, pick, G.toRoot[pick]!.t, gi[b.g].mask, b, false, hw, AP, AB, nowMs)
    }

    final class Member {
        let i: Int
        let v: AudioArbiter.Verdict
        init(i: Int, v: AudioArbiter.Verdict) { self.i = i; self.v = v }
    }

    /** o tempo da legenda cujo tempo no pivô é r (inversa por bisecção) */
    static func invert(_ X: AudioConsensus.Xform, _ r: Double) -> Double {
        var lo = -1e7, hi = 2e8
        for _ in 0..<80 {
            let mid = (lo + hi) / 2
            if X.map(mid) < r { lo = mid } else { hi = mid }
        }
        return (lo + hi) / 2
    }

    static func memberDev(_ subs: [SubIn], _ G: AudioConsensus.Groups, _ m: Int, _ cm: AudioArbiter.Cand, _ j: Int, _ cj: AudioArbiter.Cand) -> Double {
        var dev = 0.0
        let ac = subs[m].cues
        for q in 0..<16 where !ac.isEmpty {
            let t = Double(ac[(ac.count - 1) * q / 15].startMs)
            let r = G.toRoot[m]!.t.map(t)
            let fm = cm.k * t + cm.deltaMs
            let fj = cj.k * invert(G.toRoot[j]!.t, r) + cj.deltaMs
            dev = max(dev, abs(fm - fj))
        }
        return dev
    }

    static func mainDev(_ subs: [SubIn], _ G: AudioConsensus.Groups, _ m: Int, _ cm: AudioArbiter.Cand, _ H: AudioArbiter.Cand) -> Double {
        var dev = 0.0
        let ac = subs[m].cues
        for q in 0..<16 where !ac.isEmpty {
            let t = Double(ac[(ac.count - 1) * q / 15].startMs)
            let r = G.toRoot[m]!.t.map(t)
            dev = max(dev, abs((cm.k * t + cm.deltaMs) - (H.k * r + H.deltaMs)))
        }
        return dev
    }

    static func chooseMember(_ mem: [Member], _ subs: [SubIn], _ G: AudioConsensus.Groups, _ main: AudioArbiter.Verdict, _ AB: AudioArbiter.Params) -> Member? {
        var acc: [Member] = mem.filter { ($0.v.state == AudioArbiter.APPLY || $0.v.state == AudioArbiter.ALREADY_ALIGNED) && $0.v.best != nil }
        // ordenação estável por Z decrescente (como List.sort do Java)
        acc = acc.enumerated().sorted { a, b in
            let za = a.element.v.best!.total, zb = b.element.v.best!.total
            return za != zb ? za > zb : a.offset < b.offset
        }.map { $0.element }
        var sel: Member? = nil
        for m in acc {
            let c = m.v.best!
            let strong = c.total >= AB.memberMinZ && c.coverage >= AB.memberMinCov
            var agree = 0, dis = 0
            for n in acc where n !== m {
                if memberDev(subs, G, m.i, c, n.i, n.v.best!) <= AB.memberAgreeMs { agree += 1 } else { dis += 1 }
            }
            let dMain = main.best == nil ? 1e9 : mainDev(subs, G, m.i, c, main.best!)
            let agrees = acc.count > 1 ? ((agree >= 2 && agree >= dis) || dMain <= AB.memberAgreeMs) : true
            let vote = AB.memberVote && !strong && c.total >= AB.memberVoteMinZ && c.coverage >= AB.memberVoteMinCov && agree >= AB.memberVoteMinAgree && agree >= dis && (agree + 1) * 2 > acc.count
            if sel == nil && ((strong && agrees) || vote) { sel = m }
        }
        // o estado atual da ativa tem apoio: não se troca de legenda por membro (só quando está claramente contrariado)
        if sel != nil && (main.curSupport >= AB.swapBlockSupport || main.curNearBest) { return nil }
        return sel
    }

    static func devFromIdentity(_ ac: [AudioCue], _ X: AudioConsensus.Xform) -> Double {
        var dev = 0.0
        for q in 0..<16 where !ac.isEmpty {
            let t = ac[(ac.count - 1) * q / 15].startMs
            dev = max(dev, abs(X.map(Double(t)) - Double(t)))
        }
        return dev
    }

    /** o fim do APPLY (e de um membro aceite): ver V5Flow.finish */
    static func finish(_ o: Out, _ d: inout AudioDecision, _ subs: [SubIn], _ act: Int, _ pick: Int, _ base: AudioConsensus.Xform, _ mask: [AudioCue], _ b: AudioArbiter.Cand, _ alreadyHyp: Bool,
                       _ hw: [AudioWindow], _ AP: AudioAligner.Params, _ AB: AudioArbiter.Params, _ nowMs: Int) -> Out {
        let X0 = base.then(b.k, b.deltaMs)
        var X = alreadyHyp ? AudioConsensus.Xform.affine(1.0, 0.0) : X0
        if !alreadyHyp {
            let dev0 = pick == act ? devFromIdentity(subs[act].cues, X0) : 1e18
            if pick == act && dev0 <= AB.noCorrTolMs {
                d.kind = .ok
                o.chosen = act
                d.msg = "A legenda já está sincronizada."
                return o
            }
            let dRef = AudioArbiter.refine(mask, hw, b.k, b.deltaMs, AP, AB)
            let X1 = base.then(b.k, dRef)
            var corr = 0.0
            if AP.onsetRefine {
                var mapped: [AudioCue] = []
                for c in subs[pick].cues { mapped.append(AudioCue(startMs: X1.mapMs(c.startMs), endMs: X1.mapMs(c.endMs), chars: c.chars, speech: c.speech)) }
                let on = AudioAligner.onsetCorr(mapped, hw, 1.0, 0.0, AP)
                let n = Int(on[0])
                let ev = n >= AP.onsetMinN && on[2] >= AP.onsetMinContrast && abs(on[1]) < AP.onsetMaxMs - 20 && on[3] >= max(AP.onsetMinPeak, AP.onsetPeakFrac * Double(n))
                    && on[3] >= AP.onsetPeakRatio * on[4] && on[5] >= Double(AP.onsetMinWins) && on[6] <= AP.onsetWinSpreadMs
                if ev { corr = max(-AP.onsetClampMs, min(AP.onsetClampMs, on[1] - AB.leadMs)) }
                d.note += String(format: " | inícios n=%d med=%.0f corr=%.0f", n, on[1], corr)
            }
            let shift = (dRef - b.deltaMs) + corr
            if abs(shift) > AB.refineMaxMs {
                d.note += String(format: " | o refino somaria %.0f ms (> %.0f): fica a hipótese sem refino", shift, AB.refineMaxMs)
            } else {
                X = X1
                if corr != 0 {
                    var oo = X.off
                    for i in 0..<oo.count { oo[i] += corr }
                    X = AudioConsensus.Xform(X.from, X.k, oo)
                }
            }
            if pick == act && devFromIdentity(subs[act].cues, X) <= (AB.postTolMs >= 0 ? AB.postTolMs : AB.noCorrTolMs) {
                d.kind = .ok
                o.chosen = act
                d.msg = "A legenda já está sincronizada."
                return o
            }
        } else if pick == act {
            d.kind = .ok
            o.chosen = act
            d.msg = "A legenda já está sincronizada."
            return o
        }
        o.chosen = pick
        o.xform = X
        d.kind = .fix
        d.drift = abs(X.k[0] - 1.0) > 1e-9
        if X.from.count == 1 {
            d.scale = X.k[0]
            d.offsetMs = X.off[0]
            let cue = (Double(nowMs) - d.offsetMs) / d.scale
            var target = (d.scale - 1.0) * cue + d.offsetMs
            target = max(-600_000, min(600_000, target))
            d.targetDelay = AudioConsensus.jround(target / 10.0) * 10
        } else {
            var sg: [AudioSegment] = []
            for i in 0..<X.from.count { sg.append(AudioSegment(fromSubMs: X.from[i], scale: X.k[i], offsetMs: X.off[i])) }
            d.pieces = sg
            d.scale = X.k[0]
            d.offsetMs = X.off[0]
        }
        d.note += " | " + describe(X)
        return o
    }

    /** onde pôr uma janela curta de lenMs perto da fração frac do filme (porte de V5Flow.planSpread); -1 = não há lugar */
    /** o maior desvio (ms) entre duas hipóteses (k, delta) do mesmo grupo, aos tempos 0, 1/2 e fim do pivô */
    static func hypDev(_ a: AudioArbiter.Cand, _ b: AudioArbiter.Cand, _ durMs: Int) -> Double {
        var dev = 0.0
        for t in [0.0, Double(durMs) / 2.0, Double(durMs)] { dev = max(dev, abs((a.k * t + a.deltaMs) - (b.k * t + b.deltaMs))) }
        return dev
    }

    static func planSpread(_ mask: [AudioCue], _ k: Double, _ delta: Double, _ durMs: Int, _ frac: Double, _ lenMs: Int, _ heard: [AudioWindow], _ gapMs: Double, _ band: Double = 0.05) -> Int {
        let bin = 1000
        let nb = durMs / bin + 1
        var sp = [Double](repeating: 0, count: nb + 1)
        var on = [Double](repeating: 0, count: nb + 1)
        for c in mask {
            if !c.speech { continue }
            let a = k * Double(c.startMs) + delta, e = k * Double(c.speechEnd(true)) + delta
            if a >= 0 && a < Double(durMs) { on[Int(a / Double(bin))] += 1 }
            var t = Int(max(0.0, a)) / bin * bin
            while Double(t) < e && t < durMs {
                let ov = min(Double(t + bin), e) - max(Double(t), a)
                if ov > 0 { sp[t / bin] += ov / Double(bin) }
                t += bin
            }
        }
        var pre = [Double](repeating: 0, count: nb + 2)
        var preOn = [Double](repeating: 0, count: nb + 2)
        for i in 0...nb { pre[i + 1] = pre[i] + sp[i]; preOn[i + 1] = preOn[i] + on[i] }
        let wb = max(1, lenMs / bin)
        let lo = max(durMs / 25, Int(frac * Double(durMs) - band * Double(durMs)))
        let hi = min(durMs - durMs / 25 - lenMs, Int(frac * Double(durMs) + band * Double(durMs)))
        var best = -1.0
        var pick = -1
        var s0 = lo / bin * bin
        while s0 <= hi {
            defer { s0 += bin }
            let center = s0 + lenMs / 2
            var clash = false
            for w in heard where abs(Double(center - (w.startMs + w.durationMs / 2))) < gapMs { clash = true; break }
            if clash { continue }
            let i = s0 / bin
            if i + wb > nb { break }
            let fala = (pre[i + wb] - pre[i]) / Double(wb), nOn = preOn[i + wb] - preOn[i]
            if fala < planMinDensity || nOn <= 0 { continue }
            // score = inícios de fala na janela x (1 - |fração de fala - 0,5|): só com os tempos das legendas
            let d = nOn * (1.0 - abs(fala - 0.5)) - abs(Double(s0 + lenMs / 2) - frac * Double(durMs)) / (0.5 * Double(durMs)) * 0.05
            if d > best { best = d; pick = s0 }
        }
        return best < 0 ? -1 : pick / 10 * 10
    }

    /// densidade mínima de fala (fração da janela) para uma janela extra valer a pena (era 0,25)
    static let planMinDensity = 0.10

    /** regra da reserva v4 (F3): só conta se o v5 ficou em NEED_MORE e o v4 coincide com a melhor ou a segunda hipótese */
    static func v4Agrees(_ o: Out?, _ subs: [SubIn], _ sub: Int, _ v4scale: Double, _ v4offsetMs: Double, _ tolMs: Double) -> Bool {
        guard let o = o, let G = o.groups, let V = o.verdict, V.state == AudioArbiter.NEED_MORE else { return false }
        let g = G.group[sub]
        if g < 0 { return false }
        let ac = subs[sub].cues
        for c in [V.best, V.second] {
            guard let c = c, c.g == g else { continue }
            let X = G.toRoot[sub]!.t.then(c.k, c.deltaMs)
            var dev = 0.0
            for q in 0..<16 where !ac.isEmpty {
                let t = ac[(ac.count - 1) * q / 15].startMs
                dev = max(dev, abs(X.map(Double(t)) - (v4scale * Double(t) + v4offsetMs)))
            }
            if dev <= tolMs { return true }
        }
        return false
    }

    /** o atraso que o leitor aplica AGORA conta (porte de V5Flow.adjustToDelay) */
    static func adjustToDelay(_ o: Out, _ currentDelay: Int, _ deadbandMs: Double) {
        var d = o.dec
        defer { o.dec = d }
        if o.chosen != 0 && o.chosen >= 0 { return }
        if d.kind == .ok && abs(Double(currentDelay)) >= deadbandMs {
            d.kind = .fix
            d.scale = 1.0; d.offsetMs = 0; d.targetDelay = 0; d.drift = false; d.pieces = nil
            d.note += " | atraso atual \(currentDelay) ms: volta a 0"
        } else if d.kind == .fix && d.pieces == nil && abs(d.scale - 1.0) < 1e-9 && abs(Double(d.targetDelay - currentDelay)) < deadbandMs {
            d.kind = .ok
            d.note += " | o atraso atual (\(currentDelay) ms) já é o certo"
        }
    }

    private static let COMMON: Set<String> = ["the", "and", "mkv", "mp4", "avi", "srt", "sub", "subs", "por", "pob", "eng", "pt", "br", "movie", "film", "filme", "com", "www", "net", "org", "dvd", "cd1", "cd2"]

    private static func tokens(_ s: String) -> [String] {
        var out: [String] = []
        var cur = ""
        for u in s.lowercased().unicodeScalars {
            if (u.value >= 97 && u.value <= 122) || (u.value >= 48 && u.value <= 57) { cur.unicodeScalars.append(u) }
            else { if !cur.isEmpty { out.append(cur); cur = "" } }
        }
        if !cur.isEmpty { out.append(cur) }
        return out
    }

    private static func isYear(_ t: String) -> Bool { return t.count == 4 && t.unicodeScalars.allSatisfy { $0.value >= 48 && $0.value <= 57 } }

    /** termos de release em comum entre o nome do vídeo e o da legenda: 0 = nada em comum / sem nomes */
    static func relScore(_ video: String?, _ rel: String?) -> Int {
        guard let video = video, let rel = rel, !video.isEmpty, !rel.isEmpty else { return 0 }
        var a = Set<String>()
        for t in tokens(video) where t.count >= 3 && !COMMON.contains(t) && !isYear(t) { a.insert(t) }
        var n = 0
        var seen = Set<String>()
        for t in tokens(rel) where t.count >= 3 && !COMMON.contains(t) && seen.insert(t).inserted && a.contains(t) { n += 1 }
        return n
    }
}
