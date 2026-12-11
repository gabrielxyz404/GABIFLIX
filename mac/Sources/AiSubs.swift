import Foundation

/// Download das legendas de addons de tradução por IA (ex.: Auto-Subs). Estes addons geram a tradução a pedido: a 1.ª vez que um título é pedido numa língua demora
/// minutos (a página do addon diz "1–2 minutos"; o AlternativeTo "vários minutos"), as seguintes vêm da cache, já. Um download normal (10 s por pedido, 2 tentativas)
/// desiste antes de a legenda existir e o título ficava sem PT.
///
/// Regras (app pública, sem nada específico de uma conta): só quando NÃO há PT humana (SubtitleAddons.aiAllowed / SearchResult.ai); corre SEMPRE em fundo (o filme arranca sem
/// esperar e a legenda entra quando chegar); segue redirects, repete respostas provisórias até ao prazo e nunca aceita uma legenda-aviso como se fosse a tradução.
/// Igual ao Android (AiSubs.java). Lógica pura (provada em mac/tests/aisubs).
enum AiSubs {
    /// prazo total para a tradução aparecer (a 1.ª tradução pode levar 1–3 minutos)
    static let totalSeconds = 240.0

    /// número de falas (linhas "inicio --> fim")
    static func cueCount(_ text: String) -> Int {
        var n = 0
        var rest = Substring(text)
        while let r = rest.range(of: "-->") { n += 1; rest = rest[r.upperBound...] }
        return n
    }

    /// o texto já é uma legenda de verdade (muitas falas), e não a resposta provisória com um aviso?
    static func isReal(_ text: String?) -> Bool {
        guard let text = text else { return false }
        let n = cueCount(text)
        if n >= 20 { return true }
        if n <= 3 { return false }
        let pat = #"traduz|translat|aguard|\bwait|loading|processing|a gerar|generat|please|try again|tente|em curso|in progress|queued|pending|a preparar|preparing"#
        return text.range(of: pat, options: [.regularExpression, .caseInsensitive]) == nil
    }

    private static let enRe = try! NSRegularExpression(pattern: #"\b(the|you|and|that|what|this|with|have|are|not|but|your|i'm|it's|don't|they|there|just|know|is|to|of|in|for|me|my|we|he|she|was|do|can|will)\b"#, options: [.caseInsensitive])
    private static let ptRe = try! NSRegularExpression(pattern: #"\b(não|você|vocês|estou|então|isso|são|também|muito|porque|pra|obrigado|tá|nós|meu|minha|ele|dela|já|até|bem|tudo|aqui|foi|vai|tem|sim|uma|um|de|que|o|a|os|as|e|é|em|com|para|por|se|mas|eu|te|lhe)\b"#, options: [.caseInsensitive])

    private static func count(_ re: NSRegularExpression, _ s: String) -> Int {
        return re.numberOfMatches(in: s, options: [], range: NSRange(s.startIndex..., in: s))
    }

    /// detetor para texto de IA, mais tolerante que SubtitleText.looksPortuguese (que rejeita traduções com nomes/gíria em inglês): conta palavras funcionais
    static func relaxedPt(_ text: String) -> Bool {
        let s = text.count > 300_000 ? String(text.prefix(300_000)) : text
        let pt = count(ptRe, s), en = count(enRe, s)
        var ptMark = 0, esMark = 0
        for c in s.unicodeScalars {
            switch c {
            case "ã", "õ", "Ã", "Õ", "ç", "Ç": ptMark += 1
            case "ñ", "Ñ", "¿", "¡": esMark += 1
            default: break
            }
        }
        return pt >= 30 && Double(pt) > 2.0 * Double(en) && ptMark >= 5 && ptMark > esMark
    }

    private static func isPt(_ t: String) -> Bool { return SubtitleText.looksPortuguese(t) || relaxedPt(t) }

    /// só português: o texto, ou (legenda dupla: original + tradução) o texto sem as linhas em inglês; nil se mesmo assim não é português (inglês original, aviso em inglês, outra língua)
    static func toPortuguese(_ text: String?) -> String? {
        guard let text = text else { return nil }
        if isPt(text) { return text }
        var out = ""
        for ln in text.components(separatedBy: "\n") {
            let l = ln.trimmingCharacters(in: .whitespacesAndNewlines)
            let structural = l.isEmpty || l.contains("-->") || Int(l) != nil || l.hasPrefix("WEBVTT")
            if !structural && count(enRe, l) > count(ptRe, l) { continue }   // linha do original em inglês
            out += ln + "\n"
        }
        return cueCount(out) > 0 && isPt(out) ? out : nil
    }

    /// pronta = legenda de verdade (não um aviso, em qualquer língua) E em português: o original em inglês ou um aviso em inglês com várias falas contam como provisórios
    static func ready(_ body: Data) -> Bool {
        if body.count < 100 { return false }
        guard let t = SubtitleText.decode([UInt8](body)) else { return false }
        return isReal(t) && toPortuguese(t) != nil
    }

    /// diagnóstico das falhas: as 2 primeiras falas (só o texto da legenda, cada uma a 80 caracteres no máximo, sem endereços)
    static func sampleCues(_ body: Data?) -> [String] {
        guard let body = body else { return [] }
        let t = SubtitleText.decode([UInt8](body)) ?? String(decoding: body, as: UTF8.self)
        var out: [String] = [], cur: [String] = []
        var inCue = false
        func cut(_ s: String) -> String {
            var r = s.replacingOccurrences(of: #"(?i)(https?://|www\.)\S+"#, with: "[link]", options: .regularExpression)
            r = r.replacingOccurrences(of: "<[^>]*>", with: "", options: .regularExpression)
            return String(r.prefix(80))
        }
        for ln in t.components(separatedBy: "\n") {
            let l = ln.trimmingCharacters(in: .whitespacesAndNewlines)
            if l.contains("-->") { inCue = true; cur = []; continue }
            if inCue && l.isEmpty { if !cur.isEmpty { out.append(cut(cur.joined(separator: " / "))) }; inCue = false; if out.count >= 2 { return out }; continue }
            if inCue { cur.append(l) }
        }
        if inCue && !cur.isEmpty && out.count < 2 { out.append(cut(cur.joined(separator: " / "))) }
        return out
    }

    static func fetch(_ url: URL, total: Double = totalSeconds, session: URLSession = .shared, cancelled: () -> Bool = { false }) -> HttpGet.Patient {
        return HttpGet.patient(url, total: total, session: session, cancelled: cancelled, ready: ready)
    }
}
