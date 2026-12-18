import Foundation

/// «Saltar abertura» sem servidor (igual ao IntroFinder.java): a abertura é o pedaço de áudio que se repete no início dos episódios da série.
/// Impressão do áudio (PCM mono 16 kHz) a cada 100 ms com 32 bits (Haitsma-Kalker: diferenças de energia entre bandas vizinhas e no tempo)
/// e o trecho comum mais longo entre duas impressões.
enum IntroFinder {
    static let rate = 16000, hop = 1600, win = 4096, bands = 33
    static let frameS = Double(hop) / Double(rate)
    static let maxBits = 10.5, smooth = 20, maxGap = 12
    static let minIntroFrames = 150, maxIntroFrames = 1500

    struct Print { var bits: [UInt32]; var valid: [Bool]; var count: Int { bits.count } }

    static func print(_ pcm: [Int16]) -> Print {
        let n = pcm.count < win ? 0 : (pcm.count - win) / hop + 1
        var p = Print(bits: [UInt32](repeating: 0, count: n), valid: [Bool](repeating: false, count: n))
        let fft = AudioFft(win)
        let w = (0..<win).map { 0.5 - 0.5 * cos(2 * Double.pi * Double($0) / Double(win - 1)) }
        func mel(_ hz: Double) -> Double { 2595 * log10(1 + hz / 700) }
        func hz(_ m: Double) -> Double { 700 * (pow(10, m / 2595) - 1) }
        let lo = mel(300), hi = mel(3400)
        let edge = (0...bands).map { Int((hz(lo + (hi - lo) * Double($0) / Double(bands)) * Double(win) / Double(rate)).rounded()) }
        var re = [Double](repeating: 0, count: win), im = re
        var prev = [Double](repeating: 0, count: bands), cur = prev
        var havePrev = false
        for f in 0..<n {
            let o = f * hop
            var energy = 0.0
            for i in 0..<win { let v = Double(pcm[o + i]) / 32768.0; energy += v * v; re[i] = v * w[i]; im[i] = 0 }
            fft.transform(&re, &im, false)
            for b in 0..<bands {
                var s = 1e-12
                for k in edge[b]..<max(edge[b] + 1, edge[b + 1]) { s += re[k] * re[k] + im[k] * im[k] }
                cur[b] = log(s)
            }
            let loud = energy / Double(win) > 1e-6
            var bits: UInt32 = 0
            if havePrev { for b in 0..<32 where (cur[b] - cur[b + 1]) - (prev[b] - prev[b + 1]) > 0 { bits |= 1 << UInt32(b) } }
            p.bits[f] = loud ? bits : 0
            p.valid[f] = loud && havePrev
            prev = cur
            havePrev = true
        }
        return p
    }

    struct Match: CustomStringConvertible {
        var aStart = 0, bStart = 0, len = 0, hits = 0
        var aStartS: Double { Double(aStart) * frameS }
        var aEndS: Double { Double(aStart + len) * frameS }
        var bStartS: Double { Double(bStart) * frameS }
        var bEndS: Double { Double(bStart + len) * frameS }
        var description: String { String(format: "A %.1f-%.1f s, B %.1f-%.1f s (%d/%d quadros iguais)", aStartS, aEndS, bStartS, bEndS, hits, len) }
    }

    static func common(_ a: Print, _ b: Print, minFrames: Int) -> Match? {
        var best: Match? = nil
        let na = a.count, nb = b.count
        if na == 0 || nb == 0 { return nil }
        var cnt = [Double](repeating: 0, count: min(na, nb) + 1), sum = cnt
        for d in -(na - 1)..<nb {
            let i0 = max(0, -d), i1 = min(na, nb - d)
            let L = i1 - i0
            if L < minFrames { continue }
            for k in 0..<L {
                let i = i0 + k
                let v = a.valid[i] && b.valid[i + d]
                cnt[k + 1] = cnt[k] + (v ? 1 : 0)
                sum[k + 1] = sum[k] + (v ? Double((a.bits[i] ^ b.bits[i + d]).nonzeroBitCount) : 0)
            }
            var runStart = -1, lastHit = -1, hits = 0
            for k in 0...L {
                var hit = false
                if k < L {
                    let lo = max(0, k - smooth / 2), hi = min(L, k + smooth / 2)
                    let c = cnt[hi] - cnt[lo]
                    hit = c >= Double(smooth) * 0.5 && (sum[hi] - sum[lo]) / c <= maxBits && a.valid[i0 + k] && b.valid[i0 + k + d]
                }
                if hit {
                    if runStart < 0 { runStart = k; hits = 0 }
                    lastHit = k; hits += 1
                } else if runStart >= 0 && (k == L || k - lastHit > maxGap) {
                    let len = lastHit - runStart + 1
                    if len >= minFrames && Double(hits) >= Double(len) * 0.6 && (best == nil || len > best!.len) {
                        best = Match(aStart: i0 + runStart, bStart: i0 + runStart + d, len: len, hits: hits)
                    }
                    runStart = -1
                }
            }
        }
        if let b = best, b.len > maxIntroFrames { return nil }
        return best
    }

    static func slice(_ p: Print, from: Int, len: Int) -> Print { Print(bits: Array(p.bits[from..<from + len]), valid: Array(p.valid[from..<from + len])) }

    static func encode(_ p: Print) -> String { (0..<p.count).map { p.valid[$0] ? String(p.bits[$0], radix: 16) : "-" }.joined(separator: ",") }
    static func decode(_ s: String) -> Print {
        let t = s.isEmpty ? [] : s.split(separator: ",", omittingEmptySubsequences: false)
        var p = Print(bits: [UInt32](repeating: 0, count: t.count), valid: [Bool](repeating: false, count: t.count))
        for (i, x) in t.enumerated() where x != "-" { p.bits[i] = UInt32(x, radix: 16) ?? 0; p.valid[i] = true }
        return p
    }
}

/// onde fica a abertura (igual ao IntroStore.java): trecho por episódio em UserDefaults, impressões em Application Support/FramePlay/aberturas
enum IntroStore {
    static func seasonKey(_ episodeId: String) -> String? {
        let p = episodeId.split(separator: ":")
        return p.count >= 3 ? "\(p[0]):\(p[1])" : nil
    }
    static func range(_ episodeId: String) -> (Int, Int)? {
        guard let v = UserDefaults.standard.string(forKey: "fpAbertura:" + episodeId) else { return nil }
        let p = v.split(separator: ",").compactMap { Int($0) }
        return p.count == 2 ? (p[0], p[1]) : nil
    }
    static func putRange(_ episodeId: String, _ a: Int, _ b: Int) { UserDefaults.standard.set("\(a),\(b)", forKey: "fpAbertura:" + episodeId) }

    private static var dir: URL {
        let d = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("FramePlay/aberturas", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }
    private static func file(_ k: String, _ ext: String) -> URL { dir.appendingPathComponent(k.replacingOccurrences(of: "[^A-Za-z0-9_-]", with: "_", options: .regularExpression) + "." + ext) }

    static func intro(_ season: String) -> IntroFinder.Print? { (try? String(contentsOf: file(season, "abertura"), encoding: .utf8)).map(IntroFinder.decode) }
    static func putIntro(_ season: String, _ p: IntroFinder.Print) { try? IntroFinder.encode(p).write(to: file(season, "abertura"), atomically: true, encoding: .utf8) }
    static func last(_ season: String) -> (String, IntroFinder.Print)? {
        guard let s = try? String(contentsOf: file(season, "ultimo"), encoding: .utf8), let nl = s.firstIndex(of: "\n") else { return nil }
        return (String(s[..<nl]), IntroFinder.decode(String(s[s.index(after: nl)...])))
    }
    static func putLast(_ season: String, _ id: String, _ p: IntroFinder.Print) { try? (id + "\n" + IntroFinder.encode(p)).write(to: file(season, "ultimo"), atomically: true, encoding: .utf8) }
    static func dropLast(_ season: String) { try? FileManager.default.removeItem(at: file(season, "ultimo")) }
}

