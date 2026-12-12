// Legendas v5: arbitragem por hipóteses no áudio (porte 1:1 de Arbiter.java). Mesmos limiares, mesmas contas, mesma ordem de desempate.
import Foundation

enum AudioArbiter {
    static let ALREADY_ALIGNED = 0, APPLY = 1, NEED_MORE = 2, REJECT = 3, SEGMENT_MISMATCH = 4
    static let STATE = ["ALREADY_ALIGNED", "APPLY", "NEED_MORE", "REJECT", "SEGMENT_MISMATCH"]

    struct Params {
        var frameMs = 40, blockMs = 30_000, lagFrames = 15_000, poolFrames = 1
        var regionGapMs = 150_000.0
        var zCap = 6.0, zFloor = -3.0, capSlope = 0.1
        var agg = 1
        var llrMu = 2.5, llrPi = 0.6
        var scales: [Double] = AudioConsensus.Params().scales
        var prior: [Double] = [0.537634, 0.043011, 0.043011, 0.150538, 0.086022, 0.075269, 0.043011, 0.010753, 0.010753]
        var curPrior = 0.50
        var zApply = 7.5, margin = 2.5, zSupport = 1.8
        var zSupportShort = 1.2
        var minRegions = 3
        var minCoverage = 0.25
        var bigShiftMs = 5000.0
        var bigRegions = 4
        var bigCoverage = 0.40
        var noCorrTolMs = 350.0, noCorrKEps = 0.0005
        var alreadyCoverage = 0.0
        /** antecedência típica de uma legenda humana certa sobre o início da fala, medida com o mesmo VAD (mediana -133 ms, bancada real); o v4 mantém 250 */
        var leadMs = 130.0
        var refineMaxMs = 400.0
        var memberRetry = true
        var memberMinZ = 15.0, memberMinCov = 0.6, memberAgreeMs = 500.0
        /** voto entre membros (conjunto "safe", desligado por omissão): ver Arbiter.java */
        var memberVote = false
        var memberVoteMinCov = 0.45, memberVoteMinZ = 20.0
        var memberVoteMinAgree = 2
        /** tolerância SÓ da verificação final (depois do refino); -1 = igual a noCorrTolMs (conjunto "safe": 150) */
        var postTolMs = -1.0
        /** adaptFallback / refineMore (desligados): ver Arbiter.Params; applySafePlusSet liga os dois */
        var adaptFallback = false
        var adaptGapMs = 90_000.0
        var refineMore = false
        var refineMoreCov = 0.60, refineMoreMaxMs = 1000.0
        var refineMoreWins = 3
        /** um APPLY com cobertura < thirdsCoverage só passa com janelas nos 3 terços do filme ou se o consenso diz que a legenda é inteira; senão NEED_MORE e pede o terço em falta */
        var thirdsRule = true
        var thirdsCoverage = 0.60
        /** troca de membro: nunca se o estado ATUAL da ativa tem apoio (>= swapBlockSupport regiões com e >= zSupport no atraso cur) ou é a 2.ª hipótese a menos de 2*margin da melhor */
        var swapBlockSupport = 2
        /** a melhor hipótese tem contradições por região: passa à seguinte que cumpra todas as regras com 0 contradições */
        var contraFallthrough = true
        var zContra = 5.0, zContraShort = 1.5
        var maxContra = 0
        var famMargin = 4.0, famCoverage = 0.55
        var extraWins = 6
        var extraLenMs = 20_000
        var refineMinMs = 30_000
        var extraFracs: [Double] = [0.20, 0.50, 0.80, 0.35, 0.65, 0.92]
        var byteBudget = 0
        var bytesPerSec = 0.0
        var needMoreZ = 3.5
        var maxRegions = 9
        /** o conjunto "safe" (bancada dev): até 12 janelas, uma região contraditória já não veta, tolerância final de 150 ms, voto entre membros; ver Arbiter.applySafeSet */
        mutating func applySafeSet() {
            maxRegions = 12; extraWins = 9
            extraFracs = [0.20, 0.50, 0.80, 0.35, 0.65, 0.92, 0.12, 0.42, 0.72]
            maxContra = 1
            postTolMs = 150
            memberVote = true
        }
        /** o conjunto "safe" + adaptFallback + refineMore (Arbiter.Params.applySafePlusSet) */
        mutating func applySafePlusSet() {
            applySafeSet()
            adaptFallback = true
            refineMore = true
        }
        /** uma janela de áudio que falha (nil) é pedida UMA vez mais antes de se desistir dela; ver Arbiter.Params.retryWin. Por omissão desligado */
        var retryWin = false
        /** o conjunto "safe"+ com a repetição das janelas falhadas (Arbiter.Params.applyRetrySet) */
        mutating func applyRetrySet() {
            applySafePlusSet()
            retryWin = true
        }
        var kFamily = 0.0015, distinctSepMs = 2000.0
        var bgExcl = 50
        var jumpLambda = 4.5
        var jumpTolFrames = 8
        var mismatchGain = 2.0, mismatchStrongZ = 3.0
        var mismatchSupport = 2
        var refineClampMs = 250.0, huberMs = 100.0
    }

    final class Obs {
        var uMs = 0, winCenterMs = 0
        var region = 0, win = 0
        var z: [Float] = []
        var shortBlock = false
    }

    /** atribui a região de cada observação (as janelas cujos centros distam < regionGapMs são a mesma região) */
    static func regionize(_ obs: [Obs], _ P: Params) {
        let n = obs.count
        let ord = (0..<n).sorted { a, b in obs[a].winCenterMs != obs[b].winCenterMs ? obs[a].winCenterMs < obs[b].winCenterMs : a < b }
        var r = -1
        var prev = -1e18
        for k in 0..<n {
            let o = obs[ord[k]]
            if Double(o.winCenterMs) - prev > P.regionGapMs { r += 1 }
            o.region = r
            prev = Double(o.winCenterMs)
        }
    }

    static func observe(_ mask: [AudioCue], _ ws: [AudioWindow], _ AP: AudioAligner.Params, _ P: Params) -> [Obs] { return observe(mask, ws, AP, P, P.blockMs) }

    static func observe(_ mask: [AudioCue], _ ws: [AudioWindow], _ AP: AudioAligner.Params, _ P: Params, _ blockMs: Int) -> [Obs] {
        var Q = AudioAligner.Params()
        Q.frameMs = P.frameMs; Q.blockMs = blockMs; Q.lagFrames = P.lagFrames; Q.trimCues = AP.trimCues; Q.smoothMs = AP.smoothMs; Q.minSpeechFrac = AP.minSpeechFrac; Q.topK = 1
        let fine = AudioAligner.fineMask(mask, Q.trimCues)
        let coarse = AudioAligner.coarseMask(fine, Q.frameMs)
        let bl = AudioAligner.makeBlocks(ws, Q)
        let N = AudioFft.nextPow2(2 * Q.lagFrames + Q.blockMs / Q.frameMs)
        let fft = AudioFft(N)
        var xr = [Double](repeating: 0, count: N), xi = [Double](repeating: 0, count: N), yr = [Double](repeating: 0, count: N), yi = [Double](repeating: 0, count: N)
        let region = regionsOf(ws, P)
        var out: [Obs] = []
        for b in bl {
            if !b.valid { continue }
            AudioAligner.correlate(b, coarse, Q, fft, &xr, &xi, &yr, &yi)
            let c = b.c
            var mu = 0.0, s2 = 0.0
            for v in c { mu += Double(v); s2 += Double(v) * Double(v) }
            mu /= Double(c.count)
            let sd = max(1e-12, s2 / Double(c.count) - mu * mu).squareRoot()
            var z = [Float](repeating: 0, count: c.count)
            for i in 0..<c.count { z[i] = Float((Double(c[i]) - mu) / sd) }
            let o = Obs()
            o.uMs = b.centerMs; o.win = b.win; o.region = region[b.win]
            o.winCenterMs = ws[b.win].startMs + ws[b.win].durationMs / 2
            o.z = pool(z, P.poolFrames)
            o.shortBlock = blockMs < P.blockMs * 3 / 4
            out.append(o)
            b.c = []
        }
        return out
    }

    static func pool(_ z: [Float], _ r: Int) -> [Float] {
        if r <= 0 { return z }
        var o = [Float](repeating: 0, count: z.count)
        for i in 0..<z.count {
            var m = z[i]
            var j = max(0, i - r)
            let hi = min(z.count - 1, i + r)
            while j <= hi { if z[j] > m { m = z[j] }; j += 1 }
            o[i] = m
        }
        return o
    }

    static func regionsOf(_ ws: [AudioWindow], _ P: Params) -> [Int] {
        let n = ws.count
        let key = { (i: Int) -> Int in ws[i].startMs + ws[i].durationMs / 2 }
        let ord = (0..<n).sorted { a, b in key(a) != key(b) ? key(a) < key(b) : a < b }
        var reg = [Int](repeating: 0, count: n)
        var r = -1
        var prev = -1e18
        for k in 0..<n {
            let i = ord[k]
            let c = Double(ws[i].startMs) + Double(ws[i].durationMs) / 2.0
            if c - prev > P.regionGapMs { r += 1 }
            reg[i] = r
            prev = c
        }
        return reg
    }

    // ------------------------------------------------------------------ evidência
    final class Cand {
        var g = 0
        var k = 0.0, deltaMs = 0.0
        var m = 0
        var z = 0.0, lnP = 0.0, total = 0.0
        var support = 0, contra = 0
        var coverage = 0.0
        var eRegion: [Double] = []
        var cur = false
        func label() -> String {
            return String(format: "g%d k=%.5f d=%+.0fms Z=%.1f%+.1f=%.1f apoio=%d cob=%.0f%%", g, k, deltaMs, z, lnP, total, support, coverage * 100)
        }
    }

    static func nRegions(_ obs: [Obs]) -> Int {
        var m = -1
        for o in obs { m = max(m, o.region) }
        return m + 1
    }

    static func sumCurve(_ obs: [Obs], _ R: Int, _ k: Double, _ P: Params, _ eOut: UnsafeMutablePointer<[[Double]]>?) -> [Double] {
        let Q = P.lagFrames, M = 2 * Q + 1
        let alpha = 1.0 - 1.0 / k
        let nb = obs.count
        var shift = [Int](repeating: 0, count: nb)
        for b in 0..<nb { shift[b] = Int((alpha * Double(obs[b].uMs) / Double(P.frameMs) + 0.5).rounded(.down)) }
        var cnt = [Int](repeating: 0, count: R)
        for o in obs { cnt[o.region] += 1 }
        var inv = [Double](repeating: 0, count: R)
        for r in 0..<R { inv[r] = cnt[r] == 0 ? 0 : 1.0 / Double(cnt[r]).squareRoot() }
        var S = [Double](repeating: 0, count: M)
        var acc = [Double](repeating: 0, count: R)
        for mi in 0..<M {
            let m = mi - Q
            for r in 0..<R { acc[r] = 0 }
            for b in 0..<nb {
                let idx = Q + shift[b] + m
                if idx >= 0 && idx < M { acc[obs[b].region] += Double(obs[b].z[idx]) }
            }
            var s = 0.0
            for r in 0..<R {
                var e = acc[r] * inv[r]
                if let eo = eOut { eo.pointee[r][mi] = e > P.zCap ? P.zCap : e }
                if e > P.zCap { e = P.zCap + P.capSlope * (e - P.zCap) } else if e < P.zFloor { e = P.zFloor }
                s += P.agg == 1 ? llr(e, P) : e
            }
            S[mi] = s
        }
        return S
    }

    static func llr(_ z: Double, _ P: Params) -> Double {
        return log(P.llrPi * exp(P.llrMu * z - 0.5 * P.llrMu * P.llrMu) + (1.0 - P.llrPi))
    }

    static func peaks(_ S: [Double], _ n: Int, _ P: Params) -> [Cand] {
        let M = S.count
        var used = S
        var out: [Cand] = []
        for _ in 0..<n {
            var bi = 0
            for i in 1..<M where used[i] > used[bi] { bi = i }
            if used[bi] <= -1e17 { break }
            var mu = 0.0, s2 = 0.0
            var c = 0
            for i in 0..<M where abs(i - bi) > P.bgExcl { mu += S[i]; s2 += S[i] * S[i]; c += 1 }
            mu /= Double(max(1, c))
            let sd = max(1e-12, s2 / Double(max(1, c)) - mu * mu).squareRoot()
            let cd = Cand()
            cd.m = bi - P.lagFrames
            cd.z = (S[bi] - mu) / sd
            out.append(cd)
            var i = max(0, bi - P.bgExcl)
            let hi = min(M - 1, bi + P.bgExcl)
            while i <= hi { used[i] = -1e18; i += 1 }
        }
        return out
    }

    static func priorOf(_ P: Params, _ k: Double, _ curK: Double, _ hasCur: Bool) -> Double {
        var p = 0.001
        for i in 0..<P.scales.count where abs(P.scales[i] - k) < 1e-9 { p = P.prior[i] }
        if hasCur && abs(k - curK) < 1e-9 { p = max(p, P.curPrior) }
        return p
    }

    // ------------------------------------------------------------------ decisão
    final class Verdict {
        var state = REJECT
        var best: Cand?, second: Cand?
        var regions = 0, blocks = 0
        var note = ""
        var levelDelta: [Double] = []
        var levelFromMs: [Int] = []
        var noCorr = false
        var contradicts = 0
        /** NEED_MORE por falta de janelas nalgum terço: máscara de bits dos terços SEM janela */
        var missingThirds = 0
        /** regiões que apoiam o estado atual da ativa; a 2.ª hipótese é o estado atual e está a menos de 2*margin da melhor */
        var curSupport = 0
        var curNearBest = false
        func describe() -> String {
            return STATE[state] + " " + note + (best == nil ? "" : " | melhor " + best!.label()) + (second == nil ? "" : " | 2.ª " + second!.label())
        }
    }

    static func decide(_ obs: [[Obs]], _ curK: [Double]?, _ curD: [Double]?, _ durMs: Int, _ P: Params) -> Verdict { return decide(obs, curK, curD, durMs, P, nil) }

    static func thirdsMask(_ obs: [Obs], _ durMs: Int, _ b: Cand, _ P: Params) -> Int {
        var m = 0
        for o in obs where o.region < b.eRegion.count && b.eRegion[o.region] >= P.zSupport { m |= 1 << max(0, min(2, 3 * o.winCenterMs / max(1, durMs))) }
        return m
    }

    static func decide(_ obs: [[Obs]], _ curK: [Double]?, _ curD: [Double]?, _ durMs: Int, _ P: Params, _ whole: [Bool]?) -> Verdict {
        let V = Verdict()
        var all: [Cand] = []
        var regions = 0, blocks = 0
        var curSupportMax = 0
        for g in 0..<obs.count {
            if obs[g].isEmpty { continue }
            let R = nRegions(obs[g])
            regions = max(regions, R)
            blocks = max(blocks, obs[g].count)
            let hasCur = curK != nil && g < curK!.count && !curK![g].isNaN
            var ks: [Double] = P.scales
            if hasCur {
                var have = false
                for k in P.scales where abs(k - curK![g]) < 1e-9 { have = true }
                if !have { ks.append(curK![g]) }
            }
            var shortReg = [Bool](repeating: true, count: R)
            for o in obs[g] where !o.shortBlock { shortReg[o.region] = false }
            for k in ks {
                var e = [[Double]](repeating: [Double](repeating: 0, count: 2 * P.lagFrames + 1), count: R)
                let S = sumCurve(obs[g], R, k, P, &e)
                if hasCur && abs(k - curK![g]) < 1e-9 && !curD![g].isNaN {
                    let ci = Int(floor(curD![g] / (Double(P.frameMs) * k) + 0.5)) + P.lagFrames
                    if ci >= 0 && ci < S.count {
                        var n = 0
                        for r in 0..<R where e[r][ci] >= P.zSupport { n += 1 }
                        curSupportMax = max(curSupportMax, n)
                    }
                }
                let pk = peaks(S, 2, P)
                let lp = log(priorOf(P, k, hasCur ? curK![g] : Double.nan, hasCur))
                for c in pk {
                    c.g = g; c.k = k; c.lnP = lp; c.total = c.z + lp
                    c.deltaMs = Double(c.m) * Double(P.frameMs) * k
                    c.eRegion = [Double](repeating: 0, count: R)
                    var lo = Int.max, hi = Int.min
                    for r in 0..<R {
                        c.eRegion[r] = e[r][c.m + P.lagFrames]
                        if c.eRegion[r] >= P.zSupport + (shortReg[r] ? P.zSupportShort : 0) {
                            c.support += 1
                            for o in obs[g] where o.region == r { lo = min(lo, o.uMs); hi = max(hi, o.uMs) }
                        }
                    }
                    c.coverage = c.support == 0 || durMs <= 0 ? 0 : Double(hi - lo) / Double(durMs)
                    c.cur = hasCur && abs(k - curK![g]) <= P.noCorrKEps && abs(c.deltaMs - curD![g]) <= P.noCorrTolMs
                    all.append(c)
                }
            }
        }
        V.regions = regions; V.blocks = blocks
        return evaluate(V, all, obs, curK, curD, durMs, P, whole, regions, curSupportMax, 0)
    }

    /// a avaliação das hipóteses candidatas (ordenadas por total); depth > 0 = repetição sem a hipótese anterior que tinha contradições
    static func evaluate(_ V: Verdict, _ allIn: [Cand], _ obs: [[Obs]], _ curK: [Double]?, _ curD: [Double]?, _ durMs: Int, _ P: Params, _ whole: [Bool]?, _ regions: Int, _ curSupportMax: Int, _ depth: Int) -> Verdict {
        var all = allIn
        if all.isEmpty { V.state = regions < P.maxRegions ? NEED_MORE : REJECT; V.note = "sem blocos válidos"; return V }
        // ordenação estável por total decrescente (como List.sort do Java)
        all = all.enumerated().sorted { a, b in a.element.total != b.element.total ? a.element.total > b.element.total : a.offset < b.offset }.map { $0.element }
        let b = all[0]
        var s: Cand? = nil
        for i in 1..<max(1, all.count) where i < all.count {
            let c = all[i]
            let sameFamily = c.g == b.g && abs(c.k - b.k) <= P.kFamily
            if sameFamily && abs(c.deltaMs - b.deltaMs) <= max(P.distinctSepMs, 0.0015 * Double(durMs)) { continue }
            s = c; break
        }
        V.best = b; V.second = s
        V.curSupport = curSupportMax
        V.curNearBest = s != nil && s!.cur && b.total - s!.total < 2 * P.margin
        var mate: Cand? = nil
        for c in all where c !== b && c.g == b.g && abs(c.k - b.k) <= P.kFamily && abs(c.k - b.k) > 1e-9 && (mate == nil || c.total > mate!.total) { mate = c }
        let famAmbiguous = mate != nil && !b.cur && b.total - mate!.total < P.famMargin
        b.contra = contradictions(obs[b.g], b, P)
        V.contradicts = b.contra
        let margin = s == nil ? 99.0 : b.total - s!.total
        let big = !b.cur && (hasBigK(b, curK) || abs(b.deltaMs - curDelta(b, curD)) >= P.bigShiftMs)
        let needReg = big ? P.bigRegions : P.minRegions
        let needCov = big ? P.bigCoverage : P.minCoverage
        var why = ""
        var ok = true
        if b.total < P.zApply { ok = false; why += String(format: " Z %.1f < %.1f;", b.total, P.zApply) }
        if margin < P.margin { ok = false; why += String(format: " margem %.1f < %.1f;", margin, P.margin) }
        if b.support < needReg { ok = false; why += " apoio \(b.support) < \(needReg) regiões;" }
        if famAmbiguous && b.coverage < P.famCoverage { ok = false; why += String(format: " família 1,001 por provar (cobertura %.0f%% < %.0f%%);", b.coverage * 100, P.famCoverage * 100) }
        if b.coverage < (b.cur ? P.alreadyCoverage : needCov) { ok = false; why += String(format: " cobertura %.0f%% < %.0f%%;", b.coverage * 100, needCov * 100) }
        if ok && b.contra > P.maxContra {
            ok = false
            why += " \(b.contra) região(ões) com pico forte noutro atraso;"
            V.contradicts = b.contra
            // a melhor tem contradições: passa a outra hipótese (de outro grupo ou outro patamar) que cumpra TODAS as regras com 0 contradições
            if P.contraFallthrough && depth < 2 {
                var rest: [Cand] = []
                for c in all where !(c.g == b.g && abs(c.k - b.k) <= P.kFamily && abs(c.deltaMs - b.deltaMs) <= max(P.distinctSepMs, 0.0015 * Double(durMs))) { rest.append(c) }
                if !rest.isEmpty {
                    let V2 = Verdict()
                    V2.regions = V.regions; V2.blocks = V.blocks
                    let r = evaluate(V2, rest, obs, curK, curD, durMs, P, whole, regions, curSupportMax, depth + 1)
                    if (r.state == APPLY || r.state == ALREADY_ALIGNED) && r.best != nil && r.best!.contra == 0 {
                        r.note = "(a 1.ª hipótese tinha contradições; passou a seguinte) " + r.note
                        return r
                    }
                }
            }
        }
        if ok && !b.cur && P.thirdsRule && b.coverage < P.thirdsCoverage && !(whole != nil && b.g < whole!.count && whole![b.g]) {
            let tm = thirdsMask(obs[b.g], durMs, b, P)
            if tm != 7 {
                V.missingThirds = 7 & ~tm
                V.state = regions < P.maxRegions ? NEED_MORE : REJECT
                V.note = String(format: "cobertura %.0f%% < %.0f%% sem janelas em todos os terços (faltam máscara %d) e o consenso não garante a legenda inteira", b.coverage * 100, P.thirdsCoverage * 100, V.missingThirds)
                return V
            }
        }
        if b.cur && !ok && b.total >= P.zApply && margin >= P.margin && b.support >= needReg && b.contra <= P.maxContra { ok = true }
        if ok {
            V.state = b.cur ? ALREADY_ALIGNED : APPLY
            V.noCorr = b.cur
            V.note = b.cur ? "a legenda já está certa" : (big ? "correção grande com evidência distribuída" : "correção")
            return V
        }
        if V.contradicts > 0 && b.support >= 2 && b.total >= P.needMoreZ { V.state = SEGMENT_MISMATCH; V.note = "montagem diferente (uma região contradiz):" + why; return V }
        if regions >= 3 && mismatch(V, obs[b.g], b, durMs, P) { V.state = SEGMENT_MISMATCH; V.note = "montagem diferente:" + why; return V }
        if regions < P.maxRegions && (regions < P.minRegions || b.total >= P.needMoreZ) { V.state = NEED_MORE; V.note = "falta evidência:" + why; return V }
        V.state = REJECT
        V.note = "sem prova:" + why
        return V
    }

    static func contradictions(_ obs: [Obs], _ b: Cand, _ P: Params) -> Int {
        let Q = P.lagFrames
        let R = nRegions(obs)
        var n = 0
        var e = [[Double]](repeating: [Double](repeating: 0, count: 2 * Q + 1), count: R)
        _ = sumCurve(obs, R, b.k, P, &e)
        var shortReg = [Bool](repeating: true, count: R)
        for o in obs where !o.shortBlock { shortReg[o.region] = false }
        let p0 = Q + b.m
        var bad = [Bool](repeating: false, count: R)
        for r in 0..<R {
            let at = p0 >= 0 && p0 < e[r].count ? e[r][p0] : 0
            if at >= P.zSupport + (shortReg[r] ? P.zSupportShort : 0) { continue }
            var alt = -1e18
            for q in 0..<e[r].count where abs(q - p0) > P.jumpTolFrames && e[r][q] > alt { alt = e[r][q] }
            if alt >= P.zContra + (shortReg[r] ? P.zContraShort : 0) { bad[r] = true }
        }
        // a soma da região pode diluir o pico de UMA janela que contradiz (outro patamar): uma janela que, no atraso previsto, não chega a zSupport e noutro atraso tem pico forte também marca a região
        let alpha = 1.0 - 1.0 / b.k
        for o in obs {
            if bad[o.region] { continue }
            let pw = Q + Int((alpha * Double(o.uMs) / Double(P.frameMs) + 0.5).rounded(.down)) + b.m
            let at = (pw >= 0 && pw < o.z.count) ? Double(o.z[pw]) : 0
            if at >= P.zSupport { continue }
            var alt = -1e18
            for q in 0..<o.z.count where abs(q - pw) > P.jumpTolFrames && Double(o.z[q]) > alt { alt = Double(o.z[q]) }
            if alt >= P.zContra + (o.shortBlock ? P.zContraShort : 0) { bad[o.region] = true }
        }
        for r in 0..<R where bad[r] { n += 1 }
        return n
    }

    static func hasBigK(_ b: Cand, _ curK: [Double]?) -> Bool { return curK == nil || b.g >= curK!.count || curK![b.g].isNaN || abs(b.k - curK![b.g]) > 0.0005 }
    static func curDelta(_ b: Cand, _ curD: [Double]?) -> Double { return curD == nil || b.g >= curD!.count || curD![b.g].isNaN ? 0 : curD![b.g] }

    static func localMax(_ a: [Double], _ i: Int, _ r: Int) -> Double {
        var m = -1e18
        var j = max(0, i - r)
        let hi = min(a.count - 1, i + r)
        while j <= hi { if a[j] > m { m = a[j] }; j += 1 }
        return m
    }

    static func mismatch(_ V: Verdict, _ obs: [Obs], _ b: Cand, _ durMs: Int, _ P: Params) -> Bool {
        let R = nRegions(obs)
        var e = [[Double]](repeating: [Double](repeating: 0, count: 2 * P.lagFrames + 1), count: R)
        _ = sumCurve(obs, R, b.k, P, &e)
        var ru = [Int](repeating: 0, count: R)
        var rc = [Int](repeating: 0, count: R)
        for o in obs { ru[o.region] += o.uMs; rc[o.region] += 1 }
        for r in 0..<R { ru[r] = rc[r] == 0 ? 0 : ru[r] / rc[r] }
        var lv: [Int] = [b.m + P.lagFrames]
        for r in 0..<R {
            var x = e[r]
            for _ in 0..<3 {
                var bi = 0
                for i in 1..<x.count where x[i] > x[bi] { bi = i }
                if x[bi] < 1.0 { break }
                var dup = false
                for l in lv where abs(l - bi) <= P.jumpTolFrames { dup = true }
                if !dup { lv.append(bi) }
                var i = max(0, bi - 50)
                let hi = min(x.count - 1, bi + 50)
                while i <= hi { x[i] = -1e9; i += 1 }
            }
        }
        let L = lv.count
        var dp = [[Double]](repeating: [Double](repeating: 0, count: L), count: R)
        var from = [[Int]](repeating: [Int](repeating: 0, count: L), count: R)
        for r in 0..<R {
            for l in 0..<L {
                let sc = localMax(e[r], lv[l], 2)
                if r == 0 { dp[r][l] = sc; continue }
                var bestPrev = -1e18
                var bp = 0
                for q in 0..<L {
                    let v = dp[r - 1][q] - (abs(lv[q] - lv[l]) <= P.jumpTolFrames ? 0 : P.jumpLambda)
                    if v > bestPrev { bestPrev = v; bp = q }
                }
                dp[r][l] = sc + bestPrev
                from[r][l] = bp
            }
        }
        var bl = 0
        for l in 1..<max(1, L) where l < L && dp[R - 1][l] > dp[R - 1][bl] { bl = l }
        var path = [Int](repeating: 0, count: R)
        var cur = bl
        var r = R - 1
        while r >= 0 { path[r] = cur; cur = from[r][cur]; r -= 1 }
        var single = 0.0
        for r in 0..<R { single += e[r][b.m + P.lagFrames] }
        let gain = dp[R - 1][bl] - single
        var runs: [(Int, Int)] = []
        var start = 0
        var rr = 1
        while rr <= R {
            if rr == R || abs(lv[path[rr]] - lv[path[start]]) > P.jumpTolFrames { runs.append((start, rr - 1)); start = rr }
            rr += 1
        }
        if runs.count < 2 || gain < P.mismatchGain { return false }
        var strongRuns = 0
        var lvl = [Double](repeating: 0, count: runs.count)
        var frm = [Int](repeating: 0, count: runs.count)
        for q in 0..<runs.count {
            let ru2 = runs[q]
            var sup = 0
            for r in ru2.0...ru2.1 where localMax(e[r], lv[path[r]], 2) >= P.mismatchStrongZ { sup += 1 }
            if sup >= P.mismatchSupport { strongRuns += 1 }
            lvl[q] = Double(lv[path[ru2.0]] - P.lagFrames) * Double(P.frameMs) * b.k
            frm[q] = ru[ru2.0]
        }
        if strongRuns < 2 { return false }
        V.levelDelta = lvl; V.levelFromMs = frm
        return true
    }

    // ------------------------------------------------------------------ refino robusto (vizinhança)
    static func refine(_ mask: [AudioCue], _ ws: [AudioWindow], _ k: Double, _ deltaMs: Double, _ AP: AudioAligner.Params, _ P: Params) -> Double {
        let fine = AudioAligner.fineMask(mask, AP.trimCues)
        let R = Int(P.refineClampMs / 10) + 8
        var d = [Double](repeating: 0, count: ws.count)
        var w = [Double](repeating: 0, count: ws.count)
        var n = 0
        for win in ws {
            let p = AudioAligner.smooth(win.p, AP.smoothMs)
            let f = AudioAligner.fineWindow(p, win.startMs, fine, k, deltaMs, R)
            if f.speechFrac < AP.minSpeechFrac || f.z < P.zSupport { continue }
            d[n] = f.bestDelta
            w[n] = min(1.0, f.ncc)
            n += 1
        }
        if n == 0 { return deltaMs }
        var sorted = Array(d[0..<n])
        sorted.sort()
        var c = sorted[n / 2]
        for _ in 0..<6 {
            var sw = 0.0, sx = 0.0
            for i in 0..<n {
                let r = abs(d[i] - c)
                let h = r <= P.huberMs ? 1.0 : P.huberMs / r
                sw += w[i] * h; sx += w[i] * h * d[i]
            }
            if sw <= 0 { break }
            c = sx / sw
        }
        c = max(-P.refineClampMs, min(P.refineClampMs, c))
        return deltaMs + c
    }
}
