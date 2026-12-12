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

    // ---------- erro de CONTA/CHAVE do addon (configuração, não tradução em curso) ----------

    /// motivo fixo (PT-PT) que vai para o relatório ANALISE; nunca leva endereço nem chave
    static let brokenWhy = "addon mal configurado (chave/conta)"
    /// motivo fixo quando a resposta diz que o período grátis/teste terminou (conta sem plano pago)
    static let planWhy = "addon sem plano (teste grátis terminou)"

    /// "Seu teste grátis de 7 dias terminou. Planos pagos a partir de $1.99/mês — faça upgrade em dash.auto-subs.com/…": conta sem plano (PT/EN/ES)
    private static let planErrRe = try! NSRegularExpression(pattern: [
        #"(?:teste|trial|per[ií]odo|prueba)\b.{0,60}?(?:terminou|acabou|expirou|chegou\s+ao\s+fim|ended|expired|\bover\b|termin[óo]|finaliz|venci[óo])"#,
        #"|(?:terminou|acabou|expirou|ended|expired|termin[óo]|venci[óo])\b.{0,40}?(?:teste\s+gr[aá]tis|free\s+trial|trial|per[ií]odo\s+(?:de\s+teste|gr[aá]tis|gratuito)|prueba\s+gratu)"#,
        #"|teste\s+gr[aá]tis|free\s+trial|prueba\s+gratu"#,
        #"|\bplanos?\s+pagos?\b|\bpaid\s+plans?\b|\bplanes?\s+de\s+pago\b"#,
        #"|(?:fa[cç]a|make|hacer|do)\s+(?:o\s+|an?\s+)?upgrade|\bupgrade\s+(?:to|para|your|a)\b|\bupgrade\b.{0,40}?(?:plano|plan)\b"#,
        #"|\$\s?\d+(?:[.,]\d{1,2})?\s*/\s*(?:m[êe]s|month|mes|mo)\b"#,
        #"|(?:a\s+partir\s+de|starting\s+(?:at|from)|from)\s+(?:US)?\$\s?\d"#,
    ].joined(), options: [.caseInsensitive, .dotMatchesLineSeparators])

    /// Alguns addons respondem a uma chave errada/antiga com uma LEGENDA cujas falas são a mensagem de erro ("A sua chave de API do Auto-Subs não foi reconhecida. Verifique em dash…"),
    /// repetida. Isso não é tradução em curso: repetir o pedido até ao prazo é em vão. Padrões em PT/EN/ES (igual ao Android, AiSubs.java).
    private static let accountErrRe = try! NSRegularExpression(pattern: [
        #"(?:chave|\bkeys?\b|clave|\bapi\b|\btoken\b|licen[cç]a|license|licencia)\b.{0,60}?(?:n[ãa]o\s+(?:foi\s+|[ée]\s+|est[áa]\s+)?(?:reconhecid|v[áa]lid)|not\s+(?:been\s+)?(?:recogni[sz]ed|valid|found)|invalid|inv[áa]lid|incorrect|expired|expirad|caducad|no\s+(?:ha\s+sido\s+|es\s+)?(?:reconocid|v[áa]lid)|wrong|errad|revogad|revoked)"#,
        #"|(?:invalid|inv[áa]lid[ao]?|incorrect[ao]?|wrong|expired|expirad[ao]|revoked)\s+(?:\w+\s+){0,3}?(?:api|key|chave|clave|token)\b"#,
        #"|unauthori[sz]ed|n[ãa]o\s+autorizad|no\s+autorizad|access\s+denied|acesso\s+negado|acceso\s+denegado"#,
        #"|(?:subscription|subscri[cç][ãa]o|assinatura|suscripci[óo]n)\b.{0,40}?(?:expir|inactiv|inativ|cancel|venc|caduc|suspen|ended|terminad)"#,
        #"|(?:expired|expirad|vencid|caducad|inactiv|inativ|suspen)\w*\s+(?:\w+\s+){0,3}?(?:subscription|subscri[cç][ãa]o|assinatura|suscripci[óo]n)"#,
        #"|(?:quota|\bcota\b|cuota|rate\s+limit|limite|\blimit\b)\b.{0,40}?(?:exceed|exced|reached|atingid|alcanz|esgotad|agotad|ultrapassad)"#,
        #"|(?:exceeded|excedeu|excedido|atingiu|esgotou)\b.{0,40}?(?:quota|\bcota\b|cuota|limit|limite)"#,
        #"|\bdash\.[a-z0-9-]{3,}"#,
    ].joined(),
        options: [.caseInsensitive, .dotMatchesLineSeparators])

    /// as falas (só o texto, uma por entrada) de um SRT/VTT
    static func cueTexts(_ text: String) -> [String] {
        var out: [String] = [], cur: [String] = []
        var inCue = false
        for raw in text.components(separatedBy: "\n") {
            let ln = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            if ln.contains("-->") { if inCue && !cur.isEmpty { out.append(cur.joined(separator: " ")) }; inCue = true; cur = []; continue }
            if inCue && ln.isEmpty { if !cur.isEmpty { out.append(cur.joined(separator: " ")) }; inCue = false; cur = []; continue }
            if inCue { cur.append(ln.replacingOccurrences(of: "<[^>]*>", with: "", options: .regularExpression)) }
        }
        if inCue && !cur.isEmpty { out.append(cur.joined(separator: " ")) }
        return out
    }

    /// no máximo isto de falas: uma resposta de erro tem 1-3 falas repetidas; uma legenda a sério tem centenas
    static let errMaxCues = 6

    /// brokenWhy (chave/conta), planWhy (teste grátis terminou / sem plano pago) ou nil se a resposta não é um erro de conta. Exige (1) poucas falas (<= 6) e (2) que PELO MENOS METADE
    /// delas tenha um padrão de erro: uma legenda de verdade em que uma fala de diálogo fala numa "chave" ("Perdi a chave do carro") nunca é apanhada.
    static func accountErrorReason(_ text: String?) -> String? {
        guard let text = text else { return nil }
        let cues = cueTexts(text)
        let n = cues.count
        if n < 1 || n > errMaxCues { return nil }
        var hit = 0, plan = 0
        for c in cues {
            let r = NSRange(c.startIndex..., in: c)
            let pl = planErrRe.firstMatch(in: c, options: [], range: r) != nil
            if pl { plan += 1 }
            if pl || accountErrRe.firstMatch(in: c, options: [], range: r) != nil { hit += 1 }
        }
        if hit < 1 || hit * 2 < n { return nil }
        return plan > 0 ? planWhy : brokenWhy
    }

    static func isAccountError(_ text: String?) -> Bool { return accountErrorReason(text) != nil }

    static func accountErrorReason(body: Data) -> String? {
        if body.isEmpty || body.count > 6000 { return nil }   // uma mensagem de erro é minúscula
        guard let t = SubtitleText.decode([UInt8](body)) else { return nil }
        return accountErrorReason(t)
    }

    static func isAccountError(body: Data) -> Bool { return accountErrorReason(body: body) != nil }

    /// para HttpGet.patient: devolve o motivo fixo se a resposta é erro de conta/chave/plano (parar já), senão nil
    static let abort: (Data) -> String? = { AiSubs.accountErrorReason(body: $0) }

    // ---------- addons mal configurados nesta sessão (em memória: recomeça quando a app reinicia) ----------
    private static let lock = NSLock()
    private static var broken: [String: (name: String, why: String)] = [:]   // nome em minúsculas -> nome limpo para mostrar e motivo
    private static var warned = false
    /// só os testes o desligam; na app fica sempre ligado
    static var skipBroken = true

    private static func key(_ a: String) -> String { return a.trimmingCharacters(in: .whitespaces).lowercased() }

    /// o nome como pode sair em relatórios e avisos: sem endereços, sem chaves (SubtitleAddons.scrub) e só letras/números/espaços/._+-
    static func cleanName(_ n: String) -> String {
        var s = SubtitleAddons.scrub(n).replacingOccurrences(of: #"(?i)(https?://|www\.)\S+"#, with: "", options: .regularExpression)
        s = String(s.filter { $0.isLetter || $0.isNumber || " ._+-".contains($0) }).trimmingCharacters(in: .whitespaces)
        return String(s.prefix(40))
    }

    static func markBroken(_ addon: String, why: String = AiSubs.brokenWhy) { lock.lock(); broken[key(addon)] = (cleanName(addon), why == AiSubs.planWhy ? AiSubs.planWhy : AiSubs.brokenWhy); lock.unlock() }
    static func isBroken(_ addon: String) -> Bool { lock.lock(); defer { lock.unlock() }; return broken[key(addon)] != nil }
    static var anyBroken: Bool { lock.lock(); defer { lock.unlock() }; return !broken.isEmpty }
    /// os nomes (nunca endereços), ordenados, para o relatório
    static var brokenNames: [String] { lock.lock(); defer { lock.unlock() }; return broken.values.map { $0.name }.sorted() }
    /// as linhas `legenda_motivo=<motivo> addon=<nomes>` do ANALISE, uma por motivo (só nomes); vazio se nenhum (igual ao Android)
    static func reportLines() -> String {
        lock.lock(); defer { lock.unlock() }
        var b = ""
        for why in [brokenWhy, planWhy] {
            let l = broken.values.filter { $0.why == why }.map { $0.name }.sorted()
            if !l.isEmpty { b += "legenda_motivo=\(why) addon=\(l.joined(separator: ","))\n" }
        }
        return b
    }
    /// true só na 1.ª vez da sessão: o aviso ao utilizador aparece no máximo uma vez
    static func takeWarning() -> Bool { lock.lock(); defer { lock.unlock() }; if warned { return false }; warned = true; return true }
    /// só os testes
    static func resetSession() { lock.lock(); broken = [:]; warned = false; skipBroken = true; lock.unlock() }

    /// o aviso discreto (PT-PT) mostrado no player; o nome sai já limpo (sem endereços nem chaves)
    static func warningText(_ addonName: String?, why: String = AiSubs.brokenWhy) -> String {
        var n = cleanName(addonName ?? "")
        if n.isEmpty { n = "Addon de IA" }
        if why == planWhy { return n + ": o período grátis terminou — as traduções IA precisam de plano pago" }
        return n + ": a chave da conta não é válida — atualiza o addon na tua conta Stremio"
    }

    static func fetch(_ url: URL, total: Double = totalSeconds, session: URLSession = .shared, cancelled: () -> Bool = { false }) -> HttpGet.Patient {
        return HttpGet.patient(url, total: total, session: session, cancelled: cancelled, abort: abort, ready: ready)
    }
}
