// Paridade do V5Flow (Swift) com o Java (tools/legendas-v5/V5Parity.java): os cenarios da bancada x 3 sementes, ativa/outras PT + 2 referencias, pelo fluxo completo
// (consenso, janelas perto, arbitragem, janelas curtas extra, refino). O audio das janelas vem de V3Rand (= java.util.Random) na ordem em que o motor as PEDE: a linha confere
// tambem o plano de janelas. As linhas tem de ser iguais as de tools/legendas-v5/expected-v5.txt.
import Foundation

private func v5f(_ fmt: String, _ a: CVarArg...) -> String { return String(format: fmt, arguments: a) }

private func v5Ref(_ truth: [AudioCue], _ k: Double, _ off: Double, _ drop: Double, _ jit: Double, _ r: V3Rand) -> [AudioCue] {
    var o: [AudioCue] = []
    for c in truth {
        if r.nextDouble() < drop { continue }
        let j = (r.nextDouble() * 2 - 1) * jit
        o.append(AudioCue(startMs: jround((Double(c.startMs) - off) / k + j), endMs: jround((Double(c.endMs) - off) / k + j), chars: c.chars, speech: true))
    }
    return o
}

private func v5Dbg(_ c: AudioArbiter.Cand?) -> String {
    guard let c = c else { return "-" }
    return v5f("k=%.17g d=%.17g z=%.17g sup=%d cov=%.17g e=[", c.k, c.deltaMs, c.z, c.support, c.coverage) + c.eRegion.map { v5f("%.17g,", $0) }.joined() + "]"
}

private func v5Cand(_ c: AudioArbiter.Cand?) -> String {
    guard let c = c else { return "-" }
    return v5f("g%d/%.5f/%+.0f/%.1f/%d/%.3f", c.g, c.k, c.deltaMs, c.total, c.support, c.coverage)
}

private func v5Kind(_ d: AudioDecision) -> String { return d.kind == .fix ? "fix" : d.kind == .ok ? "ok" : "recusa" }

func v5Lines(_ seeds: Int = 3, safe: Bool = false, plus: Bool = false, retry: Bool = false) -> [String] {
    let keys = ["01", "02", "06", "07", "08", "09", "10", "11", "12", "13", "15", "16", "17", "18", "19", "20", "21", "22", "23", "24"]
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
        v4Scenario(key, seed, &c)
        var subs: [AudioV5Flow.SubIn] = [AudioV5Flow.SubIn("ativa", c.active.cues, true, c.active.variant)]
        for (k, o) in c.others.enumerated() { subs.append(AudioV5Flow.SubIn("o\(k)", o.cues, true, o.variant)) }
        let rr = V3Rand(seed * 31 + 7)
        subs.append(AudioV5Flow.SubIn("ref1", v5Ref(truth, 1.0, 0, 0.15, 120, rr), false, 0))
        subs.append(AudioV5Flow.SubIn("ref2", v5Ref(truth, 25 / 23.976, 1200, 0.15, 120, rr), false, 0))
        let wr = V3Rand(seed)
        var heard = 0
        var plan: [String] = []
        let wf = c.wf!
        var lines: [String] = []
        do {
            var calls = 0
            let o = try AudioV5Flow.run(subs, 0, v3Dur, c.pos, v3Len, { st, ln in
                calls += 1
                // modo retry: falha passageira deterministica (o 2.o pedido de cada 4 falha); ver V5Parity.java
                if retry && calls % 4 == 2 { plan.append("\(st):\(ln)!"); return nil }
                let w = wf(st, ln, heard, wr)
                if w != nil { heard += 1 }
                plan.append("\(st):\(ln)")
                return w
            }, AudioAligner.Params(), { var p = AudioArbiter.Params(); if retry { p.applyRetrySet() } else if plus { p.applySafePlusSet() } else if safe { p.applySafeSet() }; return p }(), AudioConsensus.Params(), c.pos)
            let v = o.verdict
            lines.append(v5f("v5 %@ seed=%d nogrupo=%d estado=%@ ch=%d jan=%d reg=%d extra=%d bud=%d tipo=%@ scale=%.6f off=%.0f tgt=%d pcs=%d ngr=%d", key, seed, o.noGroup ? 1 : 0,
                             v == nil ? "-" : AudioArbiter.STATE[v!.state], o.chosen, o.windows, o.regions, o.extraWins, o.budgetStop ? 1 : 0, v5Kind(o.dec), o.dec.scale, o.dec.offsetMs, o.dec.targetDelay,
                             o.dec.pieces?.count ?? 0, o.groups?.nGroups ?? 0)
                + " melhor=" + (v == nil ? "-" : v5Cand(v!.best)) + " segunda=" + (v == nil ? "-" : v5Cand(v!.second)) + " w=" + plan.joined(separator: ","))
            if ProcessInfo.processInfo.environment["V5DBG"] != nil, let vv = v { print("DBG \(key) seed=\(seed) melhor \(v5Dbg(vv.best)) segunda \(v5Dbg(vv.second))") }
            AudioV5Flow.adjustToDelay(o, 1500, 350)
            lines.append(v5f("adj %@ seed=%d tipo=%@ tgt=%d scale=%.6f", key, seed, v5Kind(o.dec), o.dec.targetDelay, o.dec.scale))
        } catch {
            lines.append("v5 \(key) seed=\(seed) ERRO \(error)")
        }
        lock.lock(); results[i] = lines; lock.unlock()
    }
    var out = results.flatMap { $0 }
    let rel: [(String?, String)] = [("Rocky.IV.1985.1080p.BluRay.x264-GROUP.mkv", "Rocky IV 1985 BluRay x264 GROUP.srt"), ("Movie.2020.720p.WEB-DL.mkv", "movie.por.srt"), (nil, "x.srt"),
                                    ("A.Bela.e.o.Monstro.2017.2160p.HDR.mkv", "A Bela e o Monstro 2017 2160p HDR PT.srt")]
    for r in rel { out.append("rel \(AudioV5Flow.relScore(r.0, r.1))") }
    return out
}
