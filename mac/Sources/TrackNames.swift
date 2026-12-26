import Foundation

/// Os nomes simples das páginas do áudio e das legendas (as mesmas regras de TrackNames.java): os do ficheiro vêm como quem o fez os escreveu
/// («Dub, LeDoyen - [Ukrainian]», «Track 5 - [English]»). Só texto; ver mac/tests/tracknames.
enum TrackNames {
    struct Version: Equatable { let id: Int; var name: String; var note: String }   // em português: passam por Textos
    struct Group: Equatable { var title: String; var items: [Version] }

    private static func has(_ s: String, _ re: String) -> Bool { s.range(of: re, options: [.regularExpression, .caseInsensitive]) != nil }

    private static let codes: [String: String] = {
        let en = Locale(identifier: "en_US")
        var m: [String: String] = [:]
        for c in Locale.isoLanguageCodes where c.count == 2 { if let n = en.localizedString(forLanguageCode: c) { m[n.lowercased()] = c } }
        return m
    }()

    /// «English» -> «Inglês» (na língua da app); o que não se conhece fica como vem
    static func language(_ english: String, _ ui: String) -> String {
        let k = (english.components(separatedBy: "(").first ?? english).trimmingCharacters(in: .whitespaces).lowercased()
        guard let c = codes[k], let n = Locale(identifier: ui == "pt" ? "pt_PT" : ui).localizedString(forLanguageCode: c), !n.isEmpty else { return english }
        return n.prefix(1).uppercased() + n.dropFirst()
    }

    /// as faixas de áudio por língua, a original primeiro; format = o que se sabe do som de cada faixa («5.1»)
    static func audio(_ tracks: [(id: Int, name: String)], format: [Int: String], ui: String) -> [Group] {
        struct T { var id: Int; var label: String; var dub: Bool }
        var titles: [String] = [], by: [String: [T]] = [:]
        for t in tracks where t.id != -1 {
            var raw = t.name.trimmingCharacters(in: .whitespaces), lang = ""
            if let r = raw.range(of: "\\s*-?\\s*\\[[^\\]]+\\]\\s*$", options: .regularExpression) {
                lang = String(raw[r]).trimmingCharacters(in: CharacterSet(charactersIn: " -[]")); raw = String(raw[..<r.lowerBound])
            } else if let w = raw.components(separatedBy: CharacterSet.letters.inverted).first(where: { $0.count > 3 && codes[$0.lowercased()] != nil }) { lang = w }
            var title = lang.isEmpty || lang.lowercased().hasPrefix("und") ? "" : language(lang, ui)
            if codes[lang.lowercased()] == "pt" { let all = raw + " " + lang; title += has(all, "bra[sz]il|pt-br") ? " (Brasil)" : has(all, "portugal|pt-pt|europe") ? " (Portugal)" : "" }
            let dub = has(raw, "\\bdub|dobrad|dublad|doblad|doublage|synchronis|дубл|\\b[mad]vo\\b|voice.?over|закадр")
            let label = has(raw, "comment|comentári|comentario|kommentar|коммент") ? "Comentários" : has(raw, "descri(ptive|ption|ção)|visually") ? "Descrição de áudio"
                : dub ? "Dobrado" : has(raw, "\\borig") ? "Original" : ""
            if by[title] == nil { titles.append(title) }
            by[title, default: []].append(T(id: t.id, label: label, dub: dub))
        }
        // a original: a que o diz; senão, a única língua sem nenhuma faixa dobrada quando há outras dobradas
        var orig = titles.first { by[$0]!.contains { $0.label == "Original" } }
        let plain = titles.filter { !by[$0]!.contains { $0.dub } }
        if orig == nil, titles.count > 1, plain.count == 1 {
            orig = plain[0]
            let free = by[plain[0]]!.indices.filter { by[plain[0]]![$0].label.isEmpty }
            if free.count == 1 { by[plain[0]]![free[0]].label = "Original" }
        }
        if let o = orig { titles.removeAll { $0 == o }; titles.insert(o, at: 0) }
        return titles.map { t in Group(title: t, items: number(by[t]!.map { Version(id: $0.id, name: $0.label, note: format[$0.id] ?? "") })) }
    }

    /// os nomes das versões de uma língua: «Português (Brasil) 3» -> «Brasil 1» (conta dentro de cada tipo)
    static func versions(_ rows: [(String, Int)], lang: String) -> [Version] {
        number(rows.map { r in
            var b = r.0.replacingOccurrences(of: "\\s+\\d+$", with: "", options: .regularExpression).replacingOccurrences(of: ", sincronizável", with: "")
            if b.contains("tradução no aparelho") { return Version(id: r.1, name: "Tradução no aparelho", note: "") }
            if b.hasPrefix(lang) { b = String(b.dropFirst(lang.count)).trimmingCharacters(in: .whitespaces) }
            b = b.replacingOccurrences(of: "^\\d+\\s*", with: "", options: .regularExpression)
            b = b.replacingOccurrences(of: "^\\(([^)]*)\\)\\s*\\d*\\s*(.*)$", with: "$1 $2", options: .regularExpression).replacingOccurrences(of: "PT-BR", with: "Brasil").replacingOccurrences(of: "PT-PT", with: "Portugal").trimmingCharacters(in: .whitespaces)
            return Version(id: r.1, name: b.prefix(1).uppercased() + b.dropFirst(), note: "")
        })
    }

    private static func number(_ l: [Version]) -> [Version] {
        l.enumerated().map { i, v in
            let same = l.filter { $0.name == v.name }.count, k = l[...i].filter { $0.name == v.name }.count
            return Version(id: v.id, name: v.name.isEmpty ? "Versão \(k)" : same > 1 ? "\(v.name) \(k)" : v.name, note: v.note)
        }
    }
}
