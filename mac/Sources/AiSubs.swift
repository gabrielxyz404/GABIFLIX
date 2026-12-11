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

    static func ready(_ body: Data) -> Bool {
        if body.count < 100 { return false }
        return isReal(SubtitleText.decode([UInt8](body)))
    }

    static func fetch(_ url: URL, total: Double = totalSeconds, session: URLSession = .shared, cancelled: () -> Bool = { false }) -> HttpGet.Patient {
        return HttpGet.patient(url, total: total, session: session, cancelled: cancelled, ready: ready)
    }
}
