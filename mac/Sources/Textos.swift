import Foundation

/// Os textos do leitor e das janelas nativas na língua da app. O código continua todo em português: traduz-se só no momento de mostrar (`Textos.t(s)`), por isso
/// nada do que o leitor decide pelos nomes muda. Igual a Textos.java (a tabela é a mesma: tools/textos/leitor.txt). Sem tradução fica o próprio texto.
enum Textos {
    private static let teste = CommandLine.arguments.contains { $0.hasPrefix("--gf-test") }
    private static var carregada = "pt"
    private static var exatos: [String: String] = [:]
    private static var modelos: [([String], [String])] = []
    private static var cache: [String: String] = [:]

    /// a última que o site pediu; no primeiro arranque, a do Mac. Nos testes automáticos: português, ou a de --gf-test-lang
    private(set) static var lingua: String = {
        if teste { return arg("--gf-test-lang") ?? "pt" }
        if let l = UserDefaults.standard.string(forKey: "gf-lingua") { return l }
        for p in Locale.preferredLanguages { let c = String(p.prefix(2)); if ["pt", "en", "es", "fr", "de"].contains(c) { return c } }
        return "pt"
    }()

    private static func arg(_ n: String) -> String? {
        let a = CommandLine.arguments
        if let i = a.firstIndex(of: n), i + 1 < a.count { return a[i + 1] }
        return nil
    }

    /// a língua que o site está a usar; true se mudou (quem já desenhou textos, como os menus, desenha-os de novo)
    @discardableResult static func usar(_ l: String?) -> Bool {
        guard let l = l, ["pt", "en", "es", "fr", "de"].contains(l), !teste else { return false }
        UserDefaults.standard.set(l, forKey: "gf-lingua")
        if l == lingua { return false }
        lingua = l
        return true
    }

    /// só na thread principal (é onde se desenha)
    static func t(_ s: String) -> String {
        if lingua == "pt" || s.isEmpty { return s }
        if lingua != carregada { carregar() }
        if let r = cache[s] { return r }
        var r = traduzir(s, 0) ?? s
        if teste, r == s, s.range(of: "\\p{L}{3}", options: .regularExpression) != nil, exatos[s.trimmingCharacters(in: .whitespacesAndNewlines)] == nil { NSLog("GABIFLIX TEXTO SEM TRADUÇÃO: %@", s) }
        if lingua == "en" { r = r.replacingOccurrences(of: "(\\d),(\\d)", with: "$1.$2", options: .regularExpression) }
        if cache.count > 500 { cache = [:] }
        cache[s] = r
        return r
    }

    private static func carregar() {
        carregada = lingua
        cache = [:]; exatos = [:]; modelos = []
        guard let u = Bundle.main.url(forResource: "leitor-textos", withExtension: "json"), let d = try? Data(contentsOf: u) else { return }
        tabela(d, lingua)
    }

    /// à parte, para se provar sem a app
    static func tabela(_ d: Data, _ l: String) {
        exatos = [:]; modelos = []
        guard let o = (try? JSONSerialization.jsonObject(with: d)) as? [String: Any], let ls = o["linguas"] as? [String], let k = ls.firstIndex(of: l),
              let ts = o["textos"] as? [String: [String]] else { return }
        for (pt, tr) in ts where k < tr.count {
            if pt.contains("{}") { modelos.append((pt.components(separatedBy: "{}"), tr[k].components(separatedBy: "{}"))) } else { exatos[pt] = tr[k] }
        }
        // o modelo com mais texto fixo primeiro (e, no empate, sempre pela mesma ordem)
        modelos.sort { let a = fixo($0.0), b = fixo($1.0); return a != b ? a > b : $0.0.joined(separator: "{}") < $1.0.joined(separator: "{}") }
    }

    private static func fixo(_ p: [String]) -> Int { return p.reduce(0) { $0 + $1.count } }

    /// nil = a tabela não o tem
    static func traduzir(_ s: String, _ fundo: Int) -> String? {
        let c = s.trimmingCharacters(in: .whitespacesAndNewlines)
        if c.isEmpty { return nil }
        var r = exatos[c] ?? exatos[s]
        if fundo < 4 {
            if r == nil { for m in modelos { r = casar(c, m, fundo); if r != nil { break } } }
            // várias linhas, ou colunas separadas por espaços (a lista de atalhos): bocado a bocado
            if r == nil { r = aosBocados(c, c.contains("\n") ? "\n" : "  ", fundo) }
            // o tempo que se junta ao fim ("A ouvir o filme… 12 s") e a frase a meio de outra, com a primeira letra pequena
            if r == nil, let f = c.range(of: " \\d+ s$", options: .regularExpression) { r = traduzir(String(c[..<f.lowerBound]), fundo + 1).map { $0 + String(c[f]) } }
            if r == nil, let p = c.first, p.isLowercase, let g = traduzir(p.uppercased() + String(c.dropFirst()), fundo + 1) { r = carregada == "de" ? g : g.prefix(1).lowercased() + String(g.dropFirst()) }
        }
        guard let x = r, let i = s.range(of: c) else { return nil }
        return String(s[..<i.lowerBound]) + x + String(s[i.upperBound...])
    }

    private static func aosBocados(_ s: String, _ sep: String, _ fundo: Int) -> String? {
        let p = s.components(separatedBy: sep)
        if p.count < 2 { return nil }
        let t = p.map { traduzir($0, fundo + 1) }
        return t.contains { $0 != nil } ? zip(p, t).map { $1 ?? $0 }.joined(separator: sep) : nil
    }

    private static func casar(_ s: String, _ m: ([String], [String]), _ fundo: Int) -> String? {
        let (p, t) = m, fim = p.count - 1
        guard s.count >= fixo(p), p[0].isEmpty || s.hasPrefix(p[0]), p[fim].isEmpty || s.hasSuffix(p[fim]) else { return nil }
        var at = s.index(s.startIndex, offsetBy: p[0].count)
        let ate = s.index(s.endIndex, offsetBy: -p[fim].count)
        var b = t[0]
        for i in 1...fim {
            var n = ate, depois = ate
            if i < fim {
                guard at <= ate, let r = s.range(of: p[i], range: at..<ate) else { return nil }
                n = r.lowerBound; depois = r.upperBound
            }
            let x = String(s[at..<n])
            b += (traduzir(x, fundo + 1) ?? x) + t[i]
            at = depois
        }
        return b
    }
}
