import Foundation

/// Língua da app (Definições > Idioma): português (Portugal) por omissão, English, Español, Français, Deutsch.
/// A CHAVE de cada texto é o texto em português (catálogo i18n/*.txt, gerado para <lang>.lproj/Localizable.strings): sem tradução, aparece o português.
/// Mesma lógica de IdiomaCore/IdiomaLegendas (Java) e ui/js/i18n.js; os três leem os mesmos casos em tools/idiomas/legendas-fixtures.json.
enum IdiomaCore {
    static let codigos = ["pt", "en", "es", "fr", "de"]

    /// o código se for uma das 5 línguas ("pt", "pt-PT", "de_DE", "EN"...), senão nil
    static func normalizar(_ c: String?) -> String? {
        guard let c = c else { return nil }
        let l = String(c.trimmingCharacters(in: .whitespaces).lowercased().prefix(while: { $0.isLetter }))
        return codigos.contains(l) ? l : nil
    }

    /// a língua por omissão: a do sistema se for uma das 5, senão português
    static func doSistema(_ sistema: String?) -> String { normalizar(sistema) ?? "pt" }

    /// o nome de cada língua na própria língua (nunca se traduz)
    static func nome(_ codigo: String) -> String {
        switch normalizar(codigo) ?? "pt" {
        case "en": return "English"
        case "es": return "Español"
        case "fr": return "Français"
        case "de": return "Deutsch"
        default: return "Português"
        }
    }

    /// {0} {1}: argumentos pela posição
    static func formatar(_ texto: String, _ args: [Any]) -> String {
        var r = texto
        for (i, a) in args.enumerated() { r = r.replacingOccurrences(of: "{\(i)}", with: "\(a)") }
        return r
    }

    // ---------- língua de legendas preferida (FASE 1: só a tabela; o motor de legendas ainda não a usa) ----------

    /// etiquetas regionais preferidas, da melhor para a pior
    static func legendasPreferidas(_ ui: String?) -> [String] {
        switch normalizar(ui) ?? "pt" {
        case "en": return ["en"]
        case "es": return ["es-ES", "es-419"]
        case "fr": return ["fr-FR", "fr-CA"]
        case "de": return ["de"]
        default: return ["pt-PT", "pt-BR"]
        }
    }

    /// os códigos de addon de cada etiqueta regional (minúsculas): o 1.º é o ISO 639-2 do OpenSubtitles
    static func codigosDaEtiqueta(_ e: String) -> [String] {
        switch e {
        case "pt-PT": return ["por", "pt", "pt-pt", "ptpt"]
        case "pt-BR": return ["pob", "pt-br", "ptbr", "ptb"]
        case "es-ES": return ["spa", "es", "es-es", "spn"]
        case "es-419": return ["spl", "es-419", "es-la", "es-mx", "es-ar", "eslatam"]
        case "en": return ["eng", "en", "en-us", "en-gb", "en-au"]
        case "fr-FR": return ["fre", "fra", "fr", "fr-fr"]
        case "fr-CA": return ["fr-ca", "frc", "frca"]
        case "de": return ["ger", "deu", "de", "de-de", "de-at", "de-ch"]
        default: return []
        }
    }

    /// 0 = variante principal da língua, 1 = secundária, -1 = o código do addon não é desta língua
    static func rank(_ ui: String?, _ langDoAddon: String?) -> Int {
        guard let a = langDoAddon else { return -1 }
        let l = a.trimmingCharacters(in: .whitespaces).lowercased().replacingOccurrences(of: "_", with: "-")
        if l.isEmpty { return -1 }
        for (i, e) in legendasPreferidas(ui).enumerated() where codigosDaEtiqueta(e).contains(l) { return i }
        return -1
    }

    static func todosOsCodigos(_ ui: String?) -> [String] { legendasPreferidas(ui).flatMap { codigosDaEtiqueta($0) } }
}

enum Idioma {
    static let chave = "frameplay_idioma"
    private static var tabela: [String: String] = [:]
    private static var atual: String = "pt"

    /// língua escolhida (guardada neste Mac) ou, sem escolha, a do sistema se for uma das 5, senão português
    static func carregar() {
        let guardada = IdiomaCore.normalizar(UserDefaults.standard.string(forKey: chave))
        atual = guardada ?? IdiomaCore.doSistema(Locale.preferredLanguages.first)
        tabela = [:]
        if atual != "pt", let p = Bundle.main.path(forResource: "Localizable", ofType: "strings", inDirectory: nil, forLocalization: atual),
           let d = NSDictionary(contentsOfFile: p) as? [String: String] { tabela = d }
    }

    static var codigo: String { atual }

    /// grava a escolha e recarrega a tabela; devolve true se mudou
    @discardableResult static func definir(_ c: String) -> Bool {
        guard let n = IdiomaCore.normalizar(c) else { return false }
        let mudou = n != atual
        UserDefaults.standard.set(n, forKey: chave)
        carregar()
        return mudou
    }

    /// texto na língua ativa (a chave é o português); T("Remover {0}", nome)
    static func T(_ pt: String, _ args: Any...) -> String {
        let s = tabela[pt] ?? pt
        return args.isEmpty ? s : IdiomaCore.formatar(s, args)
    }

    static func legendasPreferidas() -> [String] { IdiomaCore.legendasPreferidas(atual) }
}
