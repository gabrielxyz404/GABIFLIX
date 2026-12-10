// Paridade do consenso por tempos (Swift) com o Java (tools/legendas-v5/ConsensusParity.java): o Rocky IV real (fixture só com tempos) e casos sintéticos com o mesmo
// gerador pseudoaleatório (V3Rand = java.util.Random; só nextInt/nextDouble). As linhas têm de ser iguais às de tools/legendas-v5/expected-consensus.txt.
import Foundation

private func cf(_ fmt: String, _ a: CVarArg...) -> String { return String(format: fmt, arguments: a) }

private func cEdge(_ out: inout [String], _ name: String, _ e: AudioConsensus.Edge) {
    out.append(cf("E %@ same=%ld scale=%.9f ok=%ld/%ld q=%.6f resid=%.1f cov=%.6f partial=%ld score=%.6f other=%.6f", name, e.same ? 1 : 0, e.scale, e.okPieces, e.infoPieces, e.quality, e.residMs, e.coverage, e.partial ? 1 : 0, e.score, e.scoreOther))
    for (p, c) in e.pieces.enumerated() {
        out.append(cf("  P %ld %ld %ld cnt=%ld matched=%ld delta=%ld ncc=%.6f ok=%ld", p, c.aFrom, c.aTo, c.cnt, c.matched, c.delta, c.ncc, c.ok ? 1 : 0))
    }
    var x = "  X"
    for i in 0..<e.t.from.count { x += cf(" [%ld k=%.9f off=%.4f]", e.t.from[i], e.t.k[i], e.t.off[i]) }
    out.append(x)
}

private func cGroups(_ out: inout [String], _ name: String, _ G: AudioConsensus.Groups) {
    out.append("G \(name) grupos=\(G.nGroups) alinhamentos=\(G.alignments) group=\(G.group) root=\(G.root)")
    for i in 0..<G.tracks.count {
        if let e = G.toRoot[i], i != G.root[G.group[i]] { cEdge(&out, G.tracks[i].id, e) }
    }
}

private func cGen(_ seed: Int) -> [[Int]] {
    let r = V3Rand(seed)
    var o: [[Int]] = []
    var t = 30_000
    while t < 5_340_000 {
        if r.nextDouble() < 0.02 { t += 60_000 + r.nextInt(120_000) }
        let d = 1200 + r.nextInt(3000)
        o.append([t, t + d])
        t += d + 300 + r.nextInt(7000)
    }
    return o
}

private func cDerive(_ id: String, _ base: [[Int]], _ k: Double, _ off: Double, _ jit: Int, _ drop: Double, _ cutFrom: Int, _ cutTo: Int, _ r: V3Rand) -> AudioConsensus.Track {
    var x: [Int] = [], y: [Int] = []
    let gap = cutTo - cutFrom
    for c in base {
        if c[0] >= cutFrom && c[0] < cutTo { continue }
        if r.nextDouble() < drop { continue }
        var s = c[0], e = c[1]
        if gap > 0 && s >= cutTo { s -= gap; e -= gap }
        let j = jit == 0 ? 0 : r.nextInt(2 * jit + 1) - jit
        let a = AudioConsensus.jround((Double(s) - off) / k + Double(j)), b = AudioConsensus.jround((Double(e) - off) / k + Double(j))
        if a < 0 { continue }
        x.append(a); y.append(max(b, a + 500))
    }
    return AudioConsensus.Track(id, x, y)
}

func consensusLines(_ fixture: String) -> [String] {
    var out: [String] = []
    let P = AudioConsensus.Params()
    guard let data = FileManager.default.contents(atPath: fixture),
          let root = (try? JSONSerialization.jsonObject(with: data)) as? [String: [[Double]]] else { return ["fixture ilegível"] }
    var tr: [AudioConsensus.Track] = []
    for key in root.keys.sorted() {
        let rows = root[key]!
        var a: [Int] = [], b: [Int] = []
        for q in rows { a.append(AudioConsensus.jround(q[0] * 1000)); b.append(AudioConsensus.jround(q[1] * 1000)) }
        let f = key.split(separator: "|", omittingEmptySubsequences: false).map(String.init)
        tr.append(AudioConsensus.Track(f[1] + "/" + f[2], a, b))
    }
    cGroups(&out, "rocky", AudioConsensus.cluster(tr, P))
    let base = cGen(11)
    let r = V3Rand(5)
    let cs: [[Double]] = [[1.0, 0, 0], [25.0 / 23.976, -400, 0], [23.976 / 25.0, 800, 0], [1.0, 2300, 0], [1.0, -45_000, 0], [24.0 / 23.976, 600, 0], [1.0, 0, 1]]
    let truth = cDerive("verdade", base, 1.0, 0, 0, 0.0, 0, 0, r)
    for i in 0..<cs.count {
        let cfr = cs[i][2] == 1 ? 2_400_000 : 0, ct = cs[i][2] == 1 ? 2_490_000 : 0
        let a = cDerive("c\(i)", base, cs[i][0], cs[i][1], 150, 0.25, cfr, ct, r)
        cEdge(&out, "caso\(i)", AudioConsensus.align(a, truth, P))
    }
    var ext: [[Int]] = []
    for c in base {
        let sh = (c[0] >= 1_500_000 ? 180_000 : 0) + (c[0] >= 3_300_000 ? 120_000 : 0)
        ext.append([c[0] + sh, c[1] + sh])
    }
    let other = cGen(12)
    let ts: [AudioConsensus.Track] = [
        cDerive("A1", base, 1.0, 500, 150, 0.2, 0, 0, r), cDerive("A2", base, 25.0 / 23.976, -300, 150, 0.25, 0, 0, r),
        cDerive("B1", ext, 1.0, 0, 150, 0.2, 0, 0, r), cDerive("B2", ext, 25.0 / 23.976, 700, 150, 0.2, 0, 0, r),
        cDerive("Z", other, 1.0, 0, 0, 0.0, 0, 0, r)]
    cGroups(&out, "montagens", AudioConsensus.cluster(ts, P))
    return out
}

/** paridade do consenso por tempos com o Java: as linhas têm de ser iguais às esperadas */
func runConsensus(_ fixture: String, _ expectedPath: String) {
    let t0 = DispatchTime.now()
    let lines = consensusLines(fixture)
    print("consenso: \(lines.count) linhas geradas em \(ms(t0)) ms")
    guard let d = FileManager.default.contents(atPath: expectedPath), let s = String(data: d, encoding: .utf8) else { check(false, "consenso: esperado ilegível"); return }
    var exp = s.components(separatedBy: "\n")
    while let l = exp.last, l.isEmpty { exp.removeLast() }
    check(exp.count == lines.count, "consenso: \(lines.count) linhas (esperado \(exp.count))")
    var bad = 0
    for i in 0..<min(lines.count, exp.count) where lines[i] != exp[i] {
        bad += 1
        if bad <= 10 { print("DIVERGE  consenso swift:    " + lines[i]); print("DIVERGE  consenso esperado: " + exp[i]) }
    }
    check(bad == 0, "consenso: linhas divergentes: \(bad) de \(lines.count)")
}
