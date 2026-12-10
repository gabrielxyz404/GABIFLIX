import Foundation

/// Sondagem barata de uma fonte ANTES de a tocar (porte de SourceProbe.java): a duração do ficheiro pelo cabeçalho, com pedidos Range (128 KiB do início e, num MP4 com o moov no
/// fim, 16 KiB dele), tempo-limite curto e cache por fonte. Bloqueia: chamar sempre fora da thread principal. Nunca mais de 144 KiB por fonte; o link nunca vai para o registo.
enum SourceProbe {
    static let maxBytes = HeaderDuration.headBytes + HeaderDuration.moovBytes
    private static var cache: [String: Int64] = [:]
    private static let lock = NSLock()
    /// bytes realmente lidos pela última sondagem (só diagnóstico)
    private(set) static var lastBytes = 0

    static func duration(key: String, url: String, total: Double = 3.5) -> Int64 {
        lock.lock(); let c = cache[key]; lock.unlock()
        if let c = c { return c }
        let deadline = Date().addingTimeInterval(total)
        var bytes = 0
        var ms: Int64 = 0
        if let head = range(url, from: 0, length: HeaderDuration.headBytes, deadline: deadline) {
            bytes += head.count
            ms = HeaderDuration.parse(head, head.count)
            if ms == 0 {
                let off = HeaderDuration.mp4MoovOffset(head, head.count)
                if off > 0, let tail = range(url, from: off, length: HeaderDuration.moovBytes, deadline: deadline) {
                    bytes += tail.count
                    ms = HeaderDuration.parse(tail, tail.count)
                }
            }
        }
        lock.lock(); lastBytes = bytes; if Date() <= deadline { cache[key] = ms }; lock.unlock()
        return ms
    }

    private static var icache: [String: HeaderInfo] = [:]

    /// duração + fps real + legendas embutidas dos MESMOS pedidos Range; nunca nil (campos a 0 = não se sabe)
    static func info(key: String, url: String, total: Double = 3.5) -> HeaderInfo {
        lock.lock(); let c = icache[key]; lock.unlock()
        if let c = c { return c }
        let deadline = Date().addingTimeInterval(total)
        var bytes = 0
        var h = HeaderInfo()
        if let head = range(url, from: 0, length: HeaderDuration.headBytes, deadline: deadline) {
            bytes += head.count
            h = HeaderInfo.parse(head, head.count)
            if h.durationMs == 0 {
                let off = HeaderDuration.mp4MoovOffset(head, head.count)
                if off > 0, let tail = range(url, from: off, length: HeaderDuration.moovBytes, deadline: deadline) {
                    bytes += tail.count
                    h.merge(HeaderInfo.parse(tail, tail.count))
                }
            }
        }
        lock.lock(); lastBytes = bytes; if Date() <= deadline { cache[key] = h.durationMs; icache[key] = h }; lock.unlock()
        return h
    }

    private static func range(_ u: String, from: Int64, length: Int, deadline: Date) -> [UInt8]? {
        let left = deadline.timeIntervalSinceNow
        guard left > 0.3, let url = URL(string: u) else { return nil }
        var req = URLRequest(url: url)
        req.timeoutInterval = min(3, left)
        req.setValue("bytes=\(from)-\(from + Int64(length) - 1)", forHTTPHeaderField: "Range")
        req.setValue("GabiFlix", forHTTPHeaderField: "User-Agent")
        let sem = DispatchSemaphore(value: 0)
        var out: [UInt8]? = nil
        let task = URLSession.shared.dataTask(with: req) { data, resp, _ in
            if let h = resp as? HTTPURLResponse, (h.statusCode == 206 || (h.statusCode == 200 && from == 0)), let d = data {
                out = Array(d.prefix(length))
            }
            sem.signal()
        }
        task.resume()
        if sem.wait(timeout: .now() + left) == .timedOut { task.cancel(); return nil }
        return out
    }
}
