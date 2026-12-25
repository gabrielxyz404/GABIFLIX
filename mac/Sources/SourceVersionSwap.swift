import Foundation

/// A parte de SourceVersion que precisa de EpisodeFlow (as fontes alternativas); separada para a lógica pura (SourceVersion.swift) compilar sozinha nos testes de paridade.
extension SourceVersion {
    fileprivate static let debridRegex = try! NSRegularExpression(pattern: "\\[\\s*(RD|TB)\\s*(\\+|⚡|cached)?\\s*\\]", options: [.caseInsensitive])

    /// Real-Debrid / TorBox primeiro: pronta na hora (+) vale mais; sem marca de serviço, nada (a qualidade igual, 4K -> 4K, já vem de EpisodeFlow.similarity)
    static func debridBonus(_ c: EpisodeFlow.Src) -> Int {
        let t = c.name + " " + c.title
        let ns = t as NSString
        guard let m = debridRegex.firstMatch(in: t, options: [], range: NSRange(location: 0, length: ns.length)) else { return 0 }
        return m.range(at: 2).location != NSNotFound ? 60 : 40
    }

    /// as fontes alternativas, da melhor para a pior: mesma qualidade, ainda não tentadas, sem marca de outra versão, de outro addon/grupo; empates mantêm a ordem de chegada
    static func rankedAlternatives(cur: EpisodeFlow.Src, cands: [EpisodeFlow.Src], triedIds: Set<String>, triedUrls: Set<String>, catalogTitle: String) -> [EpisodeFlow.Src] {
        var out: [(EpisodeFlow.Src, Int)] = []
        for c in cands {
            if c.url.isEmpty || triedUrls.contains(c.url) || triedIds.contains(EpisodeFlow.identity(c)) { continue }
            let sim = EpisodeFlow.similarity(cur, c)
            if sim < 0 { continue }
            var s = 0
            if !versionMark(c.name + " " + c.title + " " + c.filename, catalogTitle).isEmpty { s -= 200 }
            if cur.addon != c.addon { s += 25 }
            let gc = EpisodeFlow.group(cur), gd = EpisodeFlow.group(c)
            if !gc.isEmpty && gc != gd { s += 30 }
            if cur.size > 0 && c.size > 0 && c.size == cur.size { s -= 100 }
            s += debridBonus(c)
            s += sim / 4
            if s < -150 { continue }
            var at = out.count
            while at > 0 && out[at - 1].1 < s { at -= 1 }
            out.insert((c, s), at: at)
        }
        return out.map { $0.0 }
    }

    /// a ordem para procurar o vídeo certo quando este é outro (gémeo de SourceSwap.otherVideo): mesma resolução primeiro, depois as restantes; fora as do mesmo tamanho exato e as por descarregar
    static func otherVideoOrder(cur: EpisodeFlow.Src, cands: [EpisodeFlow.Src], triedIds: Set<String>, triedUrls: Set<String>, catalogTitle: String, max: Int) -> [EpisodeFlow.Src] {
        let first = rankedAlternatives(cur: cur, cands: cands, triedIds: triedIds, triedUrls: triedUrls, catalogTitle: catalogTitle)
        let had = Set(first.map { $0.url })
        let rest = cands.filter { !$0.url.isEmpty && !had.contains($0.url) && !triedUrls.contains($0.url) && !triedIds.contains(EpisodeFlow.identity($0)) }
            .enumerated().sorted { (EpisodeFlow.height($0.element), -$0.offset) > (EpisodeFlow.height($1.element), -$1.offset) }.map { $0.element }
        var out: [EpisodeFlow.Src] = [], sizes = Set<Int64>()
        if cur.size > 0 { sizes.insert(Int64(cur.size)) }
        for c in first + rest {
            if out.count >= max { break }
            if debridBonus(c) == 40 || (c.size > 0 && !sizes.insert(Int64(c.size)).inserted) { continue }
            out.append(c)
        }
        return out
    }
}
