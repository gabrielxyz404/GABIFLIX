import Foundation

extension IntroStore {
    static let capMs = 5 * 60_000

    /// ao preparar o episódio seguinte (fora da thread principal): ouve o início dele e acha a abertura (a da temporada, ou o trecho comum com o anterior)
    static func learn(nextId: String, nextURL: URL, curId: String, curURL: URL?, log: @escaping (String) -> Void) {
        guard let season = seasonKey(nextId), range(nextId) == nil else { return }
        let t0 = Date()
        func took() -> Int { Int(Date().timeIntervalSince(t0)) }
        guard let next = listen(nextURL, log) else { return }
        if let known = intro(season) {
            if let m = IntroFinder.common(next, known, minFrames: min(IntroFinder.minIntroFrames, max(80, known.count * 6 / 10))) {
                putRange(nextId, Int(m.aStartS * 1000), Int(m.aEndS * 1000))
                log("abertura do próximo episódio: \(fmt(m.aStartS))-\(fmt(m.aEndS)) (abertura da temporada, \(took()) s)")
            } else { log("abertura do próximo episódio: não a encontrei nos primeiros \(capMs / 60000) min") }
            return
        }
        var prev: IntroFinder.Print? = nil, prevId = ""
        if let l = last(season), l.0 != nextId { prevId = l.0; prev = l.1 }
        else if let u = curURL, seasonKey(curId) == season { prevId = curId; prev = listen(u, log) }
        guard let p = prev else { putLast(season, nextId, next); return }
        guard let m = IntroFinder.common(p, next, minFrames: IntroFinder.minIntroFrames) else {
            putLast(season, nextId, next)
            log("abertura: sem trecho comum entre os dois episódios (\(took()) s)")
            return
        }
        putIntro(season, IntroFinder.slice(p, from: m.aStart, len: m.len))
        putRange(prevId, Int(m.aStartS * 1000), Int(m.aEndS * 1000))
        putRange(nextId, Int(m.bStartS * 1000), Int(m.bEndS * 1000))
        dropLast(season)
        log("abertura encontrada: \(m); o próximo episódio salta \(fmt(m.bStartS))-\(fmt(m.bEndS)) (\(took()) s)")
    }

    private static func listen(_ url: URL, _ log: (String) -> Void) -> IntroFinder.Print? {
        let f = FileManager.default.temporaryDirectory.appendingPathComponent("frameplay-abertura-\(abs(url.absoluteString.hashValue)).wav")
        defer { try? FileManager.default.removeItem(at: f) }
        let cap = AudioCap()
        defer { cap.close() }
        let o = cap.capture(url: url, startMs: 0, durMs: capMs, out: f, timeoutS: 240)
        guard o.ok, o.pcmS >= Double(capMs) / 1000 * 0.8 else { log("abertura: a escuta não chegou ao fim (\(o.end))"); return nil }
        return IntroFinder.print(AudioCap.readWav(f))
    }

    private static func fmt(_ s: Double) -> String { let v = Int(s.rounded()); return String(format: "%d:%02d", v / 60, v % 60) }
}
