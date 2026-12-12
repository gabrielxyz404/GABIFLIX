import Foundation

/**
 * Cache da decisão do motor por ficheiro (lógica pura; quem a usa guarda o texto de serialize()). Porta de audiosync/DecisionCache.java.
 * Chave: o ficheiro (hash, ou tamanho + CRC do cabeçalho) + o id da legenda + a versão do motor. Só se guardam decisões CONFIRMADAS
 * (APPLY com a transformação global, ou ALREADY_ALIGNED); NEED_MORE, REJECT, recusas e ajustes por partes não se guardam.
 */
final class AudioDecisionCache {
    static let apply = 0, already = 1
    static let maxEntries = 200

    struct Entry {
        let state: Int
        let scale: Double
        let offsetMs: Double
        let atMs: Int
    }

    private let engineVersion: Int
    /** do mais antigo para o mais recente */
    private var items: [(key: String, entry: Entry)] = []

    init(engineVersion: Int) { self.engineVersion = engineVersion }

    static func fileKey(hash: String?, size: Int, headCrc: Int) -> String {
        if let h = hash, !h.isEmpty { return "h" + h.lowercased() }
        return "s\(size):" + String(format: "%08lx", headCrc & 0xffffffff)
    }

    private func key(_ fileKey: String, _ subId: String) -> String { return "\(engineVersion)|\(fileKey)|\(subId)" }

    private func remove(_ k: String) -> Entry? {
        guard let i = items.firstIndex(where: { $0.key == k }) else { return nil }
        return items.remove(at: i).entry
    }

    @discardableResult
    func put(_ fileKey: String, _ subId: String, verdictState: Int, pieces: Bool, scale: Double, offsetMs: Double, nowMs: Int) -> Bool {
        let st: Int
        if verdictState == AudioArbiter.APPLY && !pieces { st = AudioDecisionCache.apply }
        else if verdictState == AudioArbiter.ALREADY_ALIGNED { st = AudioDecisionCache.already }
        else { return false }
        let k = key(fileKey, subId)
        _ = remove(k)
        items.append((k, Entry(state: st, scale: scale, offsetMs: offsetMs, atMs: nowMs)))
        while items.count > AudioDecisionCache.maxEntries { items.removeFirst() }
        return true
    }

    func get(_ fileKey: String, _ subId: String) -> Entry? {
        let k = key(fileKey, subId)
        guard let e = remove(k) else { return nil }
        items.append((k, e))
        return e
    }

    var size: Int { return items.count }

    func serialize() -> String {
        var b = ""
        for it in items { b += "\(it.key)\t\(it.entry.state)\t\(it.entry.scale)\t\(it.entry.offsetMs)\t\(it.entry.atMs)\n" }
        return b
    }

    static func parse(_ text: String?, engineVersion: Int) -> AudioDecisionCache {
        let c = AudioDecisionCache(engineVersion: engineVersion)
        guard let t = text else { return c }
        let pre = "\(engineVersion)|"
        for ln in t.components(separatedBy: "\n") {
            let f = ln.components(separatedBy: "\t")
            if f.count != 5 || !f[0].hasPrefix(pre) { continue }
            guard let st = Int(f[1]), st == apply || st == already, let sc = Double(f[2]), let off = Double(f[3]), let at = Int(f[4]) else { continue }
            _ = c.remove(f[0])
            c.items.append((f[0], Entry(state: st, scale: sc, offsetMs: off, atMs: at)))
        }
        while c.items.count > maxEntries { c.items.removeFirst() }
        return c
    }
}
