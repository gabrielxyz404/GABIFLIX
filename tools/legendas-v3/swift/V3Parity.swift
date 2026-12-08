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

private func v3Kind(_ d: AudioDecision) -> Int { return d.kind == .fix ? 0 : d.kind == .ok ? 1 : 2 }

/** como V3Bench.finish: classifica contra a verdade (devolve a classe e a fração certa) */
private func v3Finish(_ used: V3Sub, _ d: AudioDecision, _ truth: [AudioCue]) -> (String, Double) {
    if d.kind == .refused { return ("recusou", 0) }
    var good = 0, n = 0
    for i in 0..<used.cues.count {
        if used.truthIdx[i] < 0 { n += 1; continue }
        let want = truth[used.truthIdx[i]].startMs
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
    P.nearCutRounds = 0; P.suspectErrMs = 1e12; P.bigShiftMs = 1e12; P.trim = false; P.tailCheck = false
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
    let P = AudioAligner.Params()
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

// ------------------------------------------------------------------ AudioCaptureFill com capturas guionadas
private struct V3Step {
    let pcmMs: Int, end: String, failed: Bool, wall: Double, bytes: Int
}
private func vS(_ pcmMs: Int, _ end: String) -> V3Step? { return V3Step(pcmMs: pcmMs, end: end, failed: false, wall: 3.0, bytes: pcmMs * 32) }
private func vF(_ end: String, _ wall: Double) -> V3Step? { return V3Step(pcmMs: 0, end: end, failed: true, wall: wall, bytes: -1) }

private func v3Fill(_ name: String, _ start: Int, _ len: Int, _ minFrac: Double, _ maxParts: Int, _ stopAfter: Int, _ steps: [V3Step?]) -> String {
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
    }, minFrac, maxParts, { stopAfter >= 0 && call >= stopAfter })
    var sum = 0
    if let pcm = f.pcm { for j in 0..<pcm.count { sum = (sum + (j + 1) * Int(pcm[j])) % 1_000_000_007 } }
    return "fill \(name) pcm=\(f.pcm == nil ? -1 : f.pcm!.count) sum=\(sum) complete=\(f.complete ? 1 : 0) parts=\(f.parts) alt=\(f.usedAlt ? 1 : 0) fail=[\(f.fail)] trail=[\(f.trail)] calls=\(calls)"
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
    return results.flatMap { $0 } + v3Fills()
}
