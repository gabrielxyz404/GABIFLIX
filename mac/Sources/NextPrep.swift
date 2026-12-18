import Foundation

/// Episódio seguinte instantâneo (igual ao NextPrep do Android): a meio do episódio, com a fonte do seguinte já achada, faz-se em fundo
/// o hash do ficheiro (acorda também o link do debrid), a pesquisa de legendas e o descarregamento das PT e das referências.
/// Fica em memória (o leitor seguinte abre na mesma app) e o leitor seguinte usa-o em vez de voltar à rede. Nunca regista endereços (têm chaves).
final class NextPrep {
    final class Entry {
        let url: String, videoId: String
        let at = Date()
        var vh: PlayerWindowController.VideoHash?
        var sr: SubtitleSync.SearchResult?
        var bytes: [String: Data] = [:]
        var done = false
        init(url: String, videoId: String) { self.url = url; self.videoId = videoId }
    }
    private static let lock = NSLock()
    private static var cur: Entry?
    static let maxAge: TimeInterval = 3 * 3600

    /// nova preparação (nil = esta fonte já está a ser preparada)
    static func begin(url: String, videoId: String) -> Entry? {
        lock.lock(); defer { lock.unlock() }
        if let e = cur, e.url == url, e.videoId == videoId { return nil }
        let n = Entry(url: url, videoId: videoId)
        cur = n
        return n
    }
    static func put(_ e: Entry, _ f: (Entry) -> Void) { lock.lock(); f(e); lock.unlock() }

    private static func fresh(_ url: String) -> Entry? {
        guard let e = cur, e.url == url else { return nil }
        if Date().timeIntervalSince(e.at) > maxAge { cur = nil; return nil }
        return e
    }
    static func hash(_ url: String) -> PlayerWindowController.VideoHash? { lock.lock(); defer { lock.unlock() }; return fresh(url)?.vh }
    static func search(_ url: String, _ videoId: String) -> SubtitleSync.SearchResult? {
        lock.lock(); defer { lock.unlock() }
        guard let e = fresh(url), e.done, e.videoId == videoId else { return nil }
        return e.sr
    }
    /// uma legenda já descarregada (só uma vez)
    static func take(_ u: String) -> Data? { lock.lock(); defer { lock.unlock() }; return cur?.bytes.removeValue(forKey: u) }
}
