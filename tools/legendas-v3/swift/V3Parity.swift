// Paridade do motor de legendas v3 (Swift) com o Java: os cenários 06 a 13 da bancada (V3Bench), 6 sementes, pelos dois fluxos (B = o de antes, A = AudioNearFlow) e o
// AudioCaptureFill com capturas guionadas. O mesmo gerador pseudoaleatório do Java (java.util.Random: LCG de 48 bits e nextGaussian) produz o áudio das janelas na ordem
// em que o motor as PEDE, por isso as linhas conferem também o plano de janelas. Gera as mesmas linhas que tools/legendas-v3/V3Parity.java (expected-v3.txt).
import Foundation

/** java.util.Random com nextGaussian (o JavaRandom do motor não o tem) */
final class V3Rand {
    private var seed: UInt64
    private static let mask: UInt64 = (1 << 48) - 1
    private var haveNext = false
    private var nextNext = 0.0

    init(_ s: Int) { seed = (UInt64(bitPattern: Int64(s)) ^ 0x5DEECE66D) & V3Rand.mask }

    private func next(_ bits: Int) -> Int32 {
        seed = (seed &* 0x5DEECE66D &+ 0xB) & V3Rand.mask
        return Int32(truncatingIfNeeded: Int64(bitPattern: seed >> UInt64(48 - bits)))
    }

    func nextInt(_ bound: Int) -> Int {
        let b = Int32(bound)
        var r = next(31)
        let m = b &- 1
        if (b & m) == 0 {
            r = Int32(truncatingIfNeeded: (Int64(b) &* Int64(r)) >> 31)
        } else {
            var u = r
            while true {
                r = u % b
                if u &- r &+ m >= 0 { break }
                u = next(31)
            }
        }
        return Int(r)
    }

    func nextDouble() -> Double {
        let a = Int64(next(26))
        let b = Int64(next(27))
        return Double((a << 27) &+ b) * (1.0 / 9007199254740992.0)
    }

    func nextGaussian() -> Double {
        if haveNext { haveNext = false; return nextNext }
        var v1 = 0.0, v2 = 0.0, s = 0.0
        repeat {
            v1 = 2 * nextDouble() - 1
            v2 = 2 * nextDouble() - 1
            s = v1 * v1 + v2 * v2
        } while s >= 1 || s == 0
        let mul = (-2 * log(s) / s).squareRoot()
        nextNext = v2 * mul
        haveNext = true
        return v1 * mul
    }
}

private let v3Dur = 5_400_000, v3Len = 90_000, v3NearSpan = 3 * 300_000 + 90_000
private let v3Lead = 250.0

private struct V3Sub {
    var cues: [AudioCue] = []
    var truthIdx: [Int] = []
    var variant = AudioPtVariant.unknown
}

private func v3Gen(_ seed: Int) -> [AudioCue] {
    let r = V3Rand(seed)
    var out: [AudioCue] = []
    var t = 30_000
    while t < v3Dur - 60_000 {
        if r.nextDouble() < 0.02 { t += 60_000 + r.nextInt(120_000) }
        let d = 1200 + r.nextInt(3000)
        out.append(AudioCue(startMs: t, endMs: t + d, chars: d / 70, speech: true))
        t += d + 300 + Int(-log(1 - r.nextDouble()) * 3500)
    }
    return out
}

/** tempoDaLegenda = (tempoVideo - off) / k */
private func v3Make(_ truth: [AudioCue], _ k: Double, _ off: Double) -> V3Sub {
    var s = V3Sub()
    for (i, c) in truth.enumerated() {
        s.cues.append(AudioCue(startMs: jround((Double(c.startMs) - off) / k), endMs: jround((Double(c.endMs) - off) / k), chars: c.chars, speech: c.speech))
        s.truthIdx.append(i)
    }
    return s
}

private func v3Cuts(_ truth: [AudioCue], _ at: [Int], _ shift: [Int]) -> V3Sub {
    var s = V3Sub()
    for (i, c) in truth.enumerated() {
        var sh = 0
        var dropped = false
        for k in 0..<at.count {
            if c.startMs >= at[k] { sh += shift[k] }
            if shift[k] < 0 && c.startMs >= at[k] && c.startMs < at[k] - shift[k] { dropped = true }
        }
        if dropped { continue }
        s.cues.append(AudioCue(startMs: c.startMs - sh, endMs: c.endMs - sh, chars: c.chars, speech: c.speech))
        s.truthIdx.append(i)
    }
    return s
}

private func v3Other(_ seed: Int) -> V3Sub {
    var s = v3Make(v3Gen(seed), 1, 0)
    s.truthIdx = [Int](repeating: -1, count: s.truthIdx.count)
    return s
}

private func v3Win(_ truth: [AudioCue], _ st: Int, _ len: Int, _ r: V3Rand, _ noise: Double, _ keep: Double, _ devMs: Double) -> AudioWindow {
    var p = [Float](repeating: 0, count: len / 10)
    for c in truth {
        if keep < 1 && r.nextDouble() > keep { continue }
        let a = jround(Double(c.startMs) + v3Lead + devMs), b = jround(Double(c.speechEnd(true)) + v3Lead + devMs)
        var x = max(a, st)
        while x < min(b, st + len) { p[(x - st) / 10] = 0.9; x += 10 }
    }
    for i in 0..<p.count { p[i] = max(0, min(1, p[i] + Float(r.nextGaussian() * noise))) }
    return AudioWindow(startMs: st, p: p)
}

private typealias V3WinFn = (_ st: Int, _ ln: Int, _ idx: Int, _ r: V3Rand) -> AudioWindow?

private struct V3Ctx {
    var active = V3Sub()
    var others: [V3Sub] = []
    var wf: V3WinFn? = nil
    var truth: [AudioCue] = []
    /** v4: a posição de quem vê (ms) e se só contam as falas a partir dela */
    var pos = 60_000
    var aheadOnly = false
}

private func v3Scenario(_ key: String, _ s: Int, _ c: inout V3Ctx) {
    let d = Double(v3Dur)
    switch key {
    case "06": c.active = v3Cuts(c.truth, [Int(d * 0.30)], [-20_000])
    case "07": c.active = v3Cuts(c.truth, [Int(d * 0.55)], [-20_000])
    case "08": c.active = v3Cuts(c.truth, [Int(d * 0.40)], [14_000])
    case "09": c.active = v3Cuts(c.truth, [Int(d * 0.30), Int(d * 0.65)], [-12_000, 9_000])
    case "10":
        c.active = v3Make(c.truth, 1, 3000)
        let t = c.truth
        c.wf = { st, ln, i, r in i == 1 ? v3Win(t, st, ln, r, 0.30, 0.35, 650) : v3Win(t, st, ln, r, 0.12, 1, 0) }
    case "11":
        c.active = v3Other(900 + s)
        var o1 = v3Other(950 + s); o1.variant = AudioPtVariant.br
        var o2 = v3Make(c.truth, 1, 4000); o2.variant = AudioPtVariant.br
        var o3 = v3Make(c.truth, 1, -2500); o3.variant = AudioPtVariant.pt
        c.others = [o1, o2, o3]
    case "12":
        c.active = v3Cuts(c.truth, [Int(d * 0.30)], [-20_000]); c.active.variant = AudioPtVariant.pt
        let o1 = v3Other(970 + s)
        var o2 = v3Make(c.truth, 1, 2500); o2.variant = AudioPtVariant.br
        c.others = [o1, o2]
    default:   // "13"
        c.active = v3Other(980 + s); c.others = [v3Other(981 + s), v3Other(982 + s)]
    }
}

/** os cenários do fluxo v4 (iguais aos de scenarios4 do Java) */
private func v4Scenario(_ key: String, _ s: Int, _ c: inout V3Ctx) {
    let d = Double(v3Dur)
    switch key {
    case "01": c.active = v3Make(c.truth, 1, 0)
    case "02": c.active = v3Make(c.truth, 1, Double((s % 2 == 0 ? 1 : -1) * 3000))
    case "15":
        c.active = v3Cuts(c.truth, [Int(d * 0.30), Int(d * 0.65)], [-12_000, 9_000]); c.pos = Int(d * 0.55) / 10 * 10; c.aheadOnly = true
    case "16":
        c.active = v3Cuts(c.truth, [Int(d * 0.06), Int(d * 0.62)], [-20_000, 14_000]); c.pos = Int(d * 0.55) / 10 * 10; c.aheadOnly = true
    case "17":
        c.active = v3Cuts(c.truth, [Int(d * 0.06)], [-20_000]); c.pos = Int(d * 0.55) / 10 * 10; c.aheadOnly = true
    case "18":
        c.active = v3Cuts(c.truth, [Int(d * 0.15), Int(d * 0.70)], [-22_000, 16_000]); c.pos = Int(d * 0.62) / 10 * 10; c.aheadOnly = true
    // passo 3: R1 (banda), N1 (correção grande: janela na 2.ª metade), F1 (inútil continuar); os mesmos da bancada (19 a 22)
    case "19":
        c.active = v3Make(c.truth, 1, 3000)
        let t = c.truth
        c.wf = { st, ln, i, r in v3Win(t, st, ln, r, 0.12, 1, i % 2 == 1 ? 450 : 0) }
    case "20": c.active = v3Cuts(c.truth, [0, Int(d * 0.40)], [-26_000, 9_000])
    case "21": c.active = v3Make(c.truth, 1, 26000); c.pos = Int(d * 0.55) / 10 * 10; c.aheadOnly = true
    case "22": c.active = v3Cuts(c.truth, [Int(d * 0.10), Int(d * 0.30), Int(d * 0.50), Int(d * 0.70)], [-9_000, 7_000, -8_000, 12_000])
    // v5 (razões vizinhas): 25->24 e 25->23,976 com janelas intercaladas fracas
    case "23":
        c.active = v3Make(c.truth, 25.0 / 24.0, 500)
        let t = c.truth
        c.wf = { st, ln, i, r in i % 2 == 1 ? v3Win(t, st, ln, r, 0.30, 0.35, 0) : v3Win(t, st, ln, r, 0.12, 1, 0) }
    case "24":
        c.active = v3Make(c.truth, 25 / 23.976, 500)
        let t = c.truth
        c.wf = { st, ln, i, r in i % 2 == 1 ? v3Win(t, st, ln, r, 0.30, 0.35, 0) : v3Win(t, st, ln, r, 0.12, 1, 0) }
    default: v3Scenario(key, s, &c)   // 06-10
    }
}

/** v4 passo 3: os interruptores novos desligados = o comportamento do v3 (as linhas "v3" não mudam) */
private func v3P3Off(_ P: inout AudioAligner.Params) {
    P.band = false; P.futileStop = false; P.farConfirm = false; P.farFailMax = 0; P.altMinWins = 0
}

private func v3Kind(_ d: AudioDecision) -> Int { return d.kind == .fix ? 0 : d.kind == .ok ? 1 : 2 }

/** como V3Bench.finish: classifica contra a verdade (devolve a classe e a fração certa) */
private func v3Finish(_ used: V3Sub, _ d: AudioDecision, _ truth: [AudioCue], _ from: Int = 0) -> (String, Double) {
    if d.kind == .refused { return ("recusou", 0) }
    var good = 0, n = 0
    for i in 0..<used.cues.count {
        if used.truthIdx[i] < 0 { n += 1; continue }
        let want = truth[used.truthIdx[i]].startMs
        if want < from { continue }
        let got = d.kind == .ok ? used.cues[i].startMs : d.pieces != nil ? AudioDecision.retime(d.pieces!, used.cues[i].startMs) : jround(d.scale * Double(used.cues[i].startMs) + d.offsetMs)
        n += 1
        if abs(got - want) <= 500 { good += 1 }
    }
    let frac = n == 0 ? 0.0 : Double(good) / Double(n)
    return (frac >= 0.95 ? "acertou" : d.kind == .ok ? "nao_vi" : "estragou", frac)
}

private func v3Dec(_ d: AudioDecision, _ cls: String, _ good: Double) -> String {
    var offs = ""
    if let pcs = d.pieces { offs = pcs.map { "\($0.fromSubMs)/\(jround($0.offsetMs))" }.joined(separator: ",") }
    return String(format: "dk=%d sus=%d err=%d scale=%.6f off=%d tgt=%d pcs=%d[%@] cls=%@ good=%.3f", v3Kind(d), d.suspect ? 1 : 0, jround(d.estErrMs), d.scale, jround(d.offsetMs), d.targetDelay,
                  d.pieces?.count ?? 0, offs, cls, good)
}

private func v3Stats(_ n: AudioSyncSession.NearStats) -> String {
    return String(format: "ns=%d/%d/%d/%d/%d/%d/%d/%d", n.planned, n.failed, n.solves, n.cutRounds, n.tail, n.tailContradicts ? 1 : 0, n.stage1Accepted ? 1 : 0, n.stoppedEarly ? 1 : 0)
}

private func v3Starts(_ ws: [AudioWindow]) -> String { return ws.map { String($0.startMs / 10) }.joined(separator: ",") }

private func v3RunBefore(_ key: String, _ seed: Int, _ c: V3Ctx) -> [String] {
    var P = AudioAligner.Params()
    P.nearCutRounds = 0; P.suspectErrMs = 1e12; P.bigShiftMs = 1e12; P.trim = false; P.tailCheck = false; v3P3Off(&P)
    var heard: [AudioWindow] = []
    let r = V3Rand(seed)
    var ns = AudioSyncSession.NearStats()
    var usedW: [AudioWindow] = []
    let wf = c.wf!
    let res = AudioSyncSession.analyzeNear(c.active.cues, v3Dur, v3Len, 60_000, 300_000, { st, ln, i, _ in
        let w = wf(st, ln, i, r)
        if let w = w { heard.append(w) }
        return w
    }, P, stop: { false }, used: &usedW, stats: &ns)
    guard let rs = res else { return ["v3 \(key) seed=\(seed) flow=B erro", "nota \(key) seed=\(seed) flow=B"] }
    var d = AudioDecision.of(rs, 60_000, 0, P)
    var used = -2
    var usedSub = c.active
    var tried = 0
    if d.kind == .refused && !c.others.isEmpty {
        var rows: [AudioCandidateScan.Row] = []
        for (k, o) in c.others.enumerated() { rows.append(AudioCandidateScan.score(AudioCandidateScan.Cand(id: k, cues: o.cues, variant: o.variant, prior: k), heard, v3Dur, 60_000, 0, P)) }
        tried = rows.count
        if let b = AudioCandidateScan.best(rows) { used = b.cand.id; d = b.decision!; usedSub = c.others[used] }
    }
    let (cls, good) = v3Finish(usedSub, d, c.truth)
    return [String(format: "v3 %@ seed=%d flow=B alt=%d wins=%d tried=%d %@ %@ w=%@", key, seed, used, heard.count, tried, v3Stats(ns), v3Dec(d, cls, good), v3Starts(heard)),
            "nota \(key) seed=\(seed) flow=B | " + d.note]
}

private func v3RunAfter(_ key: String, _ seed: Int, _ c: V3Ctx) -> [String] {
    var P1 = AudioAligner.Params()
    v3P3Off(&P1)
    let P = P1
    var heard: [AudioWindow] = []
    let r = V3Rand(seed)
    var ns = AudioSyncSession.NearStats()
    var usedW: [AudioWindow] = []
    let wf = c.wf!
    let res = AudioSyncSession.analyzeNear(c.active.cues, v3Dur, v3Len, 60_000, 300_000, { st, ln, i, _ in
        let w = wf(st, ln, i, r)
        if let w = w { heard.append(w) }
        return w
    }, P, stop: { false }, used: &usedW, stats: &ns)
    guard let rs = res else { return ["v3 \(key) seed=\(seed) flow=A erro", "nota \(key) seed=\(seed) flow=A"] }
    var oc: [AudioCandidateScan.Cand] = []
    for (k, o) in c.others.enumerated() { oc.append(AudioCandidateScan.Cand(id: k, cues: o.cues, variant: o.variant, prior: k)) }
    let nNear = heard.count
    let snapshot = heard
    let f = AudioNearFlow.finish(c.active.cues, rs, v3Dur, 60_000, 0, P, snapshot, oc, v3Len, v3NearSpan, { st, ln in
        let w = wf(st, ln, 99, r)
        if let w = w { heard.append(w) }
        return w
    }, nil)
    let (cls, good) = v3Finish(f.altId >= 0 ? c.others[f.altId] : c.active, f.dec, c.truth)
    let line = String(format: "v3 %@ seed=%d flow=A alt=%d wins=%d near=%d dem=%d conf=%d cw=%d tried=%d/%d adk=%d %@ %@ w=%@", key, seed, f.altId, heard.count, nNear, f.demoted ? 1 : 0, f.confirmed ? 1 : 0,
                      f.confirmWins, f.tried, f.triedOf, v3Kind(f.activeDec), v3Stats(ns), v3Dec(f.dec, cls, good), v3Starts(heard))
    let note = f.note.replacingOccurrences(of: "em \\d+ ms", with: "em X ms", options: .regularExpression)
    return [line, "nota \(key) seed=\(seed) flow=A | " + note + " | " + f.dec.note]
}

/** v4: T1/T2 (resultado cedo), A3 (posição) e a auditoria; como runV4 do Java */
private func v4Run(_ key: String, _ seed: Int, _ c: V3Ctx) -> [String] {
    var P0 = AudioAligner.Params()
    P0.posMs = c.pos
    let P = P0
    var heard: [AudioWindow] = []
    let r = V3Rand(seed)
    var ns = AudioSyncSession.NearStats()
    var usedW: [AudioWindow] = []
    let wf = c.wf!
    var ed: AudioDecision? = nil
    var ew = -1
    var two = false
    let pos = c.pos
    let res = AudioSyncSession.analyzeNear(c.active.cues, v3Dur, v3Len, pos, 300_000, { st, ln, i, _ in
        let w = wf(st, ln, i, r)
        if let w = w { heard.append(w) }
        return w
    }, P, stop: { false }, early: { er, _, tw in
        if let d = AudioDecision.early(er, pos, 0, P, two: tw) { ed = d; ew = heard.count; two = tw }
    }, used: &usedW, stats: &ns)
    guard let rs = res else { return ["v4 \(key) seed=\(seed) erro", "nota v4 \(key) seed=\(seed)"] }
    var oc: [AudioCandidateScan.Cand] = []
    for (k, o) in c.others.enumerated() { oc.append(AudioCandidateScan.Cand(id: k, cues: o.cues, variant: o.variant, prior: k)) }
    let nNear = heard.count
    let snapshot = heard
    let f = AudioNearFlow.finish(c.active.cues, rs, v3Dur, pos, 0, P, snapshot, oc, v3Len, v3NearSpan, { st, ln in
        let w = wf(st, ln, 99, r)
        if let w = w { heard.append(w) }
        return w
    }, nil)
    let from = c.aheadOnly ? pos : 0
    let (cls, good) = v3Finish(f.altId >= 0 ? c.others[f.altId] : c.active, f.dec, c.truth, from)
    var early = "-"
    if let e = ed {
        let (ecls, _) = v3Finish(c.active, e, c.truth, from)
        let same = f.altId < 0 && AudioDecision.same(e, f.dec)
        early = "\(ew)/\(two ? 1 : 0)/ek=\(v3Kind(e))/etgt=\(e.targetDelay)/rev=\(same ? 0 : 1)/ecls=\(ecls)"
    }
    let line = String(format: "v4 %@ seed=%d pos=%d alt=%d wins=%d near=%d early=%@ dem=%d conf=%d cw=%d tried=%d/%d bd=%d %@ p3=%d/%d/%d/%d %@ w=%@", key, seed, pos / 10, f.altId, heard.count, nNear, early, f.demoted ? 1 : 0, f.confirmed ? 1 : 0,
                      f.confirmWins, f.tried, f.triedOf, rs.behindDropped, v3Stats(ns), ns.futile ? 1 : 0, ns.futileWins, ns.farFailed, rs.bandAccepted ? rs.bandWins : 0, v3Dec(f.dec, cls, good), v3Starts(heard))
    let note = f.note.replacingOccurrences(of: "em \\d+ ms", with: "em X ms", options: .regularExpression)
    return [line, "nota v4 \(key) seed=\(seed) | " + note + " | " + f.dec.note]
}

// ------------------------------------------------------------------ AudioCaptureFill com capturas guionadas
private struct V3Step {
    let pcmMs: Int, end: String, failed: Bool, wall: Double, bytes: Int
}
private func vS(_ pcmMs: Int, _ end: String) -> V3Step? { return V3Step(pcmMs: pcmMs, end: end, failed: false, wall: 3.0, bytes: pcmMs * 32) }
private func vF(_ end: String, _ wall: Double) -> V3Step? { return V3Step(pcmMs: 0, end: end, failed: true, wall: wall, bytes: -1) }

private func vB(_ pcmMs: Int, _ end: String, _ bytes: Int) -> V3Step? { return V3Step(pcmMs: pcmMs, end: end, failed: false, wall: 3.0, bytes: bytes) }

private func v3Fill(_ name: String, _ start: Int, _ len: Int, _ minFrac: Double, _ maxParts: Int, _ stopAfter: Int, _ steps: [V3Step?], _ expectedMs: Int = 0) -> String {
    var call = 0
    var calls = ""
    let f = AudioCaptureFill.fill(start, len, { s, l, cfg in
        let k = call
        call += 1
        calls += (calls.isEmpty ? "" : ",") + "\(s)+\(l)@\(cfg)"
        if k >= steps.count { return nil }
        guard let st = steps[k] else { return nil }
        var p = AudioCaptureFill.Part()
        p.pcm = (0..<(16 * st.pcmMs)).map { Int16((s / 10 + $0) % 20011) }
        p.end = st.end; p.wallS = st.wall; p.bytes = st.bytes; p.failed = st.failed
        return p
    }, minFrac, maxParts, { stopAfter >= 0 && call >= stopAfter }, expectedMs: expectedMs)
    var sum = 0
    if let pcm = f.pcm { for j in 0..<pcm.count { sum = (sum + (j + 1) * Int(pcm[j])) % 1_000_000_007 } }
    return "fill \(name) pcm=\(f.pcm == nil ? -1 : f.pcm!.count) sum=\(sum) complete=\(f.complete ? 1 : 0) parts=\(f.parts) alt=\(f.usedAlt ? 1 : 0) fail=[\(f.fail)] trail=[\(f.trail)] calls=\(calls)" + (expectedMs > 0 ? " notice=\(f.notice ? 1 : 0) noticeMs=\(f.noticeMs)" : "")
}

private func v3Fills() -> [String] {
    let E = "erro do libVLC"
    return [
        v3Fill("inteira", 100_000, 90_000, 0.4, 3, -1, [vS(90_000, "fim")]),
        v3Fill("resto", 100_000, 90_000, 0.4, 3, -1, [vS(10_000, E), vS(80_000, "fim")]),
        v3Fill("tres_partes", 100_000, 90_000, 0.4, 3, -1, [vS(10_000, E), vS(30_000, "parou"), vS(50_000, "fim")]),
        v3Fill("prazo", 100_000, 90_000, 0.4, 3, -1, [vS(60_000, "tempo esgotado")]),
        v3Fill("prazo_curto", 100_000, 90_000, 0.4, 3, -1, [vS(20_000, "tempo esgotado")]),
        v3Fill("falha_rapida_depois_ok", 100_000, 90_000, 0.4, 3, -1, [vF(E, 2.0), vS(90_000, "fim")]),
        v3Fill("falha_lenta", 100_000, 90_000, 0.4, 3, -1, [vF(E, 25.0), vS(90_000, "fim")]),
        v3Fill("rede", 100_000, 90_000, 0.4, 3, -1, [vF("sem dados do servidor", 5.0), vS(90_000, "fim")]),
        v3Fill("alternativa", 100_000, 90_000, 0.4, 2, -1, [vS(5_000, E), vS(4_000, E), vS(90_000, "fim")]),
        v3Fill("alternativa_falha", 100_000, 90_000, 0.4, 2, -1, [vS(5_000, E), vS(4_000, E), vF(E, 1.0)]),
        v3Fill("alternativa_sem_resposta", 100_000, 90_000, 0.4, 2, -1, [vS(5_000, E), vS(4_000, E), nil]),
        v3Fill("sem_resposta", 100_000, 90_000, 0.4, 3, -1, [nil]),
        v3Fill("cancelado", 100_000, 90_000, 0.4, 3, 1, [vS(10_000, E), vS(80_000, "fim")]),
        v3Fill("abaixo_do_minimo", 100_000, 90_000, 0.9, 3, -1, [vS(30_000, E), vS(30_000, E), vS(20_000, E), vS(20_000, E)]),
        v3Fill("sobra", 100_000, 90_000, 0.4, 3, -1, [vS(95_000, "fim")]),
        v3Fill("quase", 100_000, 90_000, 0.4, 3, -1, [vS(88_000, "fim")]),
        v3Fill("curta_vinte", 100_000, 20_000, 0.4, 3, -1, [vS(8_000, E), vS(11_500, "fim")]),
    ]
}

/** v4/B2: o ficheiro de aviso nas capturas guionadas e as três regras sobre uma grelha de casos (como v4fills do Java) */
private func v4Fills() -> [String] {
    let T90 = 5_400_000, MIN = 60_000
    let E = "erro do libVLC"
    var out = [
        v3Fill("aviso_10s", 100_000, 90_000, 0.4, 3, -1, [vB(10_000, "fim", 450_000)], T90),
        v3Fill("aviso_sem_duracao", 100_000, 90_000, 0.4, 3, -1, [vB(10_000, "fim", 450_000), vS(80_000, "fim")], 0),
        v3Fill("aviso_bytes_grandes", 100_000, 90_000, 0.4, 3, -1, [vB(10_000, "fim", 50 << 20), vS(80_000, "fim")], T90),
        v3Fill("aviso_bytes_desconhecidos", 100_000, 90_000, 0.4, 3, -1, [vB(10_000, "fim", -1), vS(80_000, "fim")], T90),
        v3Fill("aviso_erro_do_libvlc", 100_000, 90_000, 0.4, 3, -1, [vB(10_000, E, 450_000), vS(80_000, "fim")], T90),
        v3Fill("aviso_titulo_curto", 100_000, 90_000, 0.4, 3, -1, [vB(10_000, "fim", 450_000), vS(80_000, "fim")], 10 * MIN),
        v3Fill("aviso_depois_de_parte", 100_000, 90_000, 0.4, 3, -1, [vS(10_000, E), vB(3_000, "fim", 96_000)], T90),
        v3Fill("aviso_parte_grande", 100_000, 90_000, 0.4, 3, -1, [vS(60_000, E), vB(3_000, "fim", 96_000), vS(30_000, "fim")], T90),
        v3Fill("aviso_metade", 100_000, 90_000, 0.4, 3, -1, [vB(44_000, "fim", 450_000), vS(46_000, "fim")], T90),
        v3Fill("aviso_prazo", 100_000, 90_000, 0.4, 3, -1, [vB(10_000, "tempo esgotado", 450_000)], T90),
    ]
    let reals = [0, 8_000, 10_000, 60_000, 180_000, 181_000, 540_000]
    let exps = [0, 600_000, 900_000, 1_200_000, 1_800_000, 5_400_000, 7_200_000]
    for real in reals { for exp in exps { out.append("notice dur real=\(real) exp=\(exp) -> \(AudioSourceNotice.byDuration(real, exp) ? 1 : 0)") } }
    let sizes = [0, 400_000, 6_000_000, 12_582_911, 12_582_912, 80_000_000]
    for sz in sizes { for exp in exps { out.append("notice size bytes=\(sz) exp=\(exp) -> \(AudioSourceNotice.bySize(sz, exp) ? 1 : 0)") } }
    let ends = ["fim", "tempo esgotado", "erro do libVLC"]
    let gots = [0, 3_000, 10_000, 44_999, 45_000, 180_000]
    let bys = [-1, 450_000, 8_388_607, 8_388_608]
    for e in ends { for g in gots { for b in bys { out.append("notice cap end=\(e) got=\(g) bytes=\(b) -> \(AudioSourceNotice.byCapture(e, g, 90_000, b, 5_400_000) ? 1 : 0)") } } }
    // v4 passo 3 / E1: o erro de cálculo do hash por ficheiro curto
    let herr: [String?] = ["início do arquivo curto (450000 bytes)", "início do arquivo curto (65535 bytes)", "início do arquivo curto (65536 bytes)", "início do arquivo curto (0 bytes)", "início do arquivo curto (abc bytes)",
                           "início do arquivo curto (", "tempo esgotado", "", nil]
    for e in herr { for exp in exps { out.append("notice hash err=\(e ?? "null") exp=\(exp) -> \(AudioSourceNotice.byHashError(e, exp) ? 1 : 0)") } }
    // v4 passo 3 / X1: a política do caminho
    for emb in 0..<2 { for ch in 0..<2 { for n in 0..<3 { out.append("policy emb=\(emb) chosen=\(ch) aligned=\(n) -> \(AudioPathPolicy.skipFarWindows(emb == 1, ch == 1, n) ? 1 : 0)") } } }
    return out
}

/** as linhas do Swift, na mesma ordem das do Java (cenário, semente, fluxo B e A, depois o CaptureFill) */
func v3Lines(_ seeds: Int = 6) -> [String] {
    let keys = ["06", "07", "08", "09", "10", "11", "12", "13"]
    var jobs: [(String, Int)] = []
    for k in keys { for s in 1...seeds { jobs.append((k, s)) } }
    var results = [[String]](repeating: [], count: jobs.count)
    let lock = NSLock()
    DispatchQueue.concurrentPerform(iterations: jobs.count) { i in
        let (key, seed) = jobs[i]
        var c = V3Ctx()
        c.truth = v3Gen(seed)
        let truth = c.truth
        c.wf = { st, ln, _, r in v3Win(truth, st, ln, r, 0.12, 1, 0) }
        v3Scenario(key, seed, &c)
        let lines = v3RunBefore(key, seed, c) + v3RunAfter(key, seed, c)
        lock.lock(); results[i] = lines; lock.unlock()
    }
    // v4: depois das linhas do v3 (que não mudaram), os cenários com o resultado cedo (T1/T2) e a posição (A3), e o ficheiro de aviso (B2)
    let keys4 = ["01", "02", "06", "07", "08", "09", "10", "15", "16", "17", "18", "19", "20", "21", "22", "23", "24"]
    var jobs4: [(String, Int)] = []
    for k in keys4 { for s in 1...seeds { jobs4.append((k, s)) } }
    var results4 = [[String]](repeating: [], count: jobs4.count)
    DispatchQueue.concurrentPerform(iterations: jobs4.count) { i in
        let (key, seed) = jobs4[i]
        var c = V3Ctx()
        c.truth = v3Gen(seed)
        let truth = c.truth
        c.wf = { st, ln, _, r in v3Win(truth, st, ln, r, 0.12, 1, 0) }
        v4Scenario(key, seed, &c)
        let lines = v4Run(key, seed, c)
        lock.lock(); results4[i] = lines; lock.unlock()
    }
    return results.flatMap { $0 } + v3Fills() + results4.flatMap { $0 } + v4Fills()
}
