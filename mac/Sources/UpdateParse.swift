import Foundation

/// Lê a release "mac" da API: o número do build (inteiro, o do run) e a versão de marketing ("2.6").
/// A versão mostrada vem do ficheiro VERSAO e NÃO sobe sozinha (pode até ser "1.0"); só o build sobe, e é ele que faz o app detetar a atualização.
/// Formato novo: título "FramePlay para Mac", corpo "Versão 2.6 — …" + marcador invisível `<!-- build 1.0.46 -->`.
/// O marcador mantém o formato "1.0.<build>" que os Macs antigos (≤ 1.0.45) procuram com o regex `1\.0\.(\d+)`.
/// Formato antigo: "Versão 1.0.45 — …" (o build é o último número). "Versão 1.0 — …" (sem terceiro número) é a versão mostrada 1.0, nunca um build.
enum UpdateParse {
    static func firstGroup(_ pattern: String, in text: String) -> String? {
        guard let re = try? NSRegularExpression(pattern: pattern) else { return nil }
        let ns = text as NSString
        guard let m = re.firstMatch(in: text, range: NSRange(location: 0, length: ns.length)), m.numberOfRanges > 1,
              m.range(at: 1).location != NSNotFound else { return nil }
        return ns.substring(with: m.range(at: 1))
    }

    /// (build, versão de marketing). build = -1 se não achar.
    static func parse(name: String, body: String) -> (build: Int, marketing: String?) {
        let text = "\(name) \(body)"
        // o marcador "build 1.0.46" manda; só sem marcador vale o formato antigo "Versão 1.0.45" (nunca um "Versão 1.0" solto)
        let build = (firstGroup("build\\s+1\\.0\\.(\\d+)", in: text) ?? firstGroup("Vers[ãa]o\\s+1\\.0\\.(\\d+)", in: text)).flatMap { Int($0) } ?? -1
        // versão de marketing: "Versão X.Y" no corpo (no formato antigo dá "1.0.45")
        let marketing = firstGroup("Vers[ãa]o\\s+(\\d+(?:\\.\\d+)+)", in: body)
        return (build, marketing)
    }

    /// as novidades escondidas no corpo da release ("<!-- novidades", uma linha "pt: …" por novidade, no máximo 3); sem texto na língua pedida usa o inglês
    static func notes(body: String, lang: String) -> [String] {
        func lines(_ l: String) -> [String] {
            guard let a = body.range(of: "<!-- novidades"), let b = body.range(of: "-->", range: a.upperBound..<body.endIndex) else { return [] }
            var out: [String] = []
            for raw in body[a.upperBound..<b.lowerBound].split(whereSeparator: { $0.isNewline }) {
                let t = raw.trimmingCharacters(in: .whitespaces)
                guard t.hasPrefix(l + ":") else { continue }
                let text = t.dropFirst(l.count + 1).trimmingCharacters(in: .whitespaces)
                if !text.isEmpty && out.count < 3 { out.append(text) }
            }
            return out
        }
        let own = lines(lang)
        return own.isEmpty && lang != "pt" ? lines("en") : own
    }

    /// frase do aviso de atualização: com a versão mostrada igual à instalada (o normal, a versão não sobe sozinha) ou desconhecida,
    /// "Está disponível uma nova atualização."; com outra versão, "Está disponível a versão 1.0."
    static func offerSentence(marketing: String?, installed: String) -> String {
        guard let m = marketing, !m.isEmpty, m != installed else { return "Está disponível uma nova atualização." }
        return "Está disponível a versão \(m)."
    }
}
