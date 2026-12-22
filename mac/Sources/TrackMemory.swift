import Foundation

/// Lembrar áudio e legenda como a Netflix (lógica pura; igual ao TrackMemory.java do Android).
///  - Áudio: lembra-se a LÍNGUA da faixa escolhida (ou o nome normalizado), nunca o número da faixa. Numa série vale para todos os episódios;
///    a última língua escolhida à mão vale também como preferência global para títulos novos. Nunca se troca para uma língua que o arquivo não tem.
///  - Legenda: lembra-se o TIPO de escolha (desligada / inglês / traduzida / português), nunca uma faixa por número.
enum TrackMemory {
    static let subOff = "off", subEn = "en", subTr = "tr", subPt = "pt"
    /// língua das legendas de um título: "pt" (omissão), "de" ou outra das que um perfil pode pedir
    static let langPt = "pt", langDe = "de", langEn = "en"
    static let langs = ["pt", "en", "de", "es", "fr", "it"]

    /// só as línguas de `langs` valem; o resto (ou nada, ou "") = nil (nada lembrado / o perfil não pede língua)
    static func normSubLang(_ v: String?) -> String? {
        guard let t = v?.trimmingCharacters(in: .whitespaces).lowercased() else { return nil }
        return langs.contains(t) ? t : nil
    }

    /// Que língua de legendas usar num título. remembered = o que ESTE PERFIL escolheu à mão nesta série (ou filme; nil = nada); profileLang = a língua das legendas do perfil
    /// ("" ou nil = não pede); audioKey = a chave (audioKey) da faixa de áudio em uso. Escolha do título > perfil > áudio alemão > português.
    static func decideSubLang(remembered: String?, profileLang: String? = nil, audioKey: String?) -> String {
        if let r = normSubLang(remembered) { return r }
        if let p = normSubLang(profileLang) { return p }
        return audioKey == "l:de" ? langDe : langPt
    }

    /// as línguas dos itens «Língua»: português, a do perfil (se não é português; senão alemão) e, se for ainda outra, a que o título está a usar
    static func langChoices(profileLang: String?, current: String?) -> [String] {
        let p = normSubLang(profileLang)
        let second = p == nil || p == langPt ? langDe : p!
        guard let c = normSubLang(current), c != langPt, c != second else { return [langPt, second] }
        return [langPt, second, c]
    }

    /// o nome da língua nela própria (menus)
    static func langName(_ lang: String) -> String {
        switch lang {
        case "en": return "English"
        case "de": return "Deutsch"
        case "es": return "Español"
        case "fr": return "Français"
        case "it": return "Italiano"
        default: return "Português"
        }
    }

    /// o nome da língua em português (avisos: «legendas em alemão»)
    static func langInPt(_ lang: String) -> String {
        switch lang {
        case "en": return "inglês"
        case "de": return "alemão"
        case "es": return "espanhol"
        case "fr": return "francês"
        case "it": return "italiano"
        default: return "português"
        }
    }

    /// a chave do que se lembra, por perfil. Sem id de perfil ficam as chaves de sempre (o que já estava lembrado não se perde)
    static func scoped(_ profileId: String, _ key: String) -> String { profileId.isEmpty ? key : "p:" + profileId + "|" + key }

    /// o id curto para relatórios (nunca o nome nem o email); "-" sem perfil
    static func shortProfile(_ profileId: String) -> String {
        let t = profileId.filter { $0.isASCII && ($0.isLetter || $0.isNumber) }
        return t.isEmpty ? "-" : String(t.prefix(6))
    }

    /// áudio com a língua do perfil: a escolha à mão desta série (deste perfil) > a língua do perfil > a última escolhida à mão (deste perfil). Nunca uma língua que o arquivo não tem
    static func decideAudio(seriesKey: String?, profileLang: String?, globalKey: String?, names: [String], cur: Int) -> Int? {
        if seriesKey != nil, let k = pickAudio(key: seriesKey, names: names, cur: cur) { return k }
        if let p = normSubLang(profileLang), let k = pickAudio(key: "l:" + p, names: names, cur: cur) { return k }
        return seriesKey != nil ? nil : pickAudio(key: globalKey, names: names, cur: cur)
    }

    /// a chave para guardar a língua das legendas: por série (os episódios seguintes herdam) ou por filme
    static func subLangKey(_ seriesOrMovieId: String) -> String { "slang:" + seriesOrMovieId }

    /// "Track 2 - [Português]" e "Track 1 - [Português]" são a mesma faixa
    static func normName(_ n: String) -> String {
        var t = n.lowercased().trimmingCharacters(in: .whitespaces)
        if t.hasPrefix("track "), let r = t.range(of: "-") { t = String(t[r.upperBound...]).trimmingCharacters(in: .whitespaces) }
        t = t.replacingOccurrences(of: "[", with: "").replacingOccurrences(of: "]", with: "")
        return t.split(whereSeparator: { $0 == " " || $0 == "\t" }).joined(separator: " ")
    }

    /// "l:ja" (língua) ou "n:nome normalizado"; nil se a faixa não diz nada
    static func audioKey(_ trackName: String?) -> String? {
        guard let n = trackName else { return nil }
        let lang = EpisodeFlow.langOfTrackName(n)
        if !lang.isEmpty { return "l:" + lang }
        let nn = normName(n)
        return nn.isEmpty ? nil : "n:" + nn
    }

    /// a posição em names da faixa que corresponde à chave; se a atual (cur, -1 se nenhuma) já corresponde, é ela; nil se o arquivo não tem
    static func pickAudio(key: String?, names: [String], cur: Int) -> Int? {
        guard let k = key else { return nil }
        if cur >= 0, cur < names.count, audioKey(names[cur]) == k { return cur }
        return names.firstIndex { audioKey($0) == k }
    }

    /// com memória da série manda ela (língua que não existe aqui: nil = fica a escolha automática); sem ela vale a global
    static func decideAudio(seriesKey: String?, globalKey: String?, names: [String], cur: Int) -> Int? {
        if seriesKey != nil { return pickAudio(key: seriesKey, names: names, cur: cur) }
        return pickAudio(key: globalKey, names: names, cur: cur)
    }

    /// o tipo de legenda que um nome do menu representa; nil se não é para lembrar
    static func subKind(_ label: String?) -> String? {
        guard let l = label else { return nil }
        let t = l.lowercased().trimmingCharacters(in: .whitespaces)
        if t.isEmpty { return nil }
        if t == "desativado" || t == "desativada" || t == "off" { return subOff }
        if t.hasPrefix("inglês") || t.hasPrefix("ingles") || t.hasPrefix("english") { return subEn }
        if t.contains("tradu") { return subTr }
        if t.hasPrefix("português") || t.hasPrefix("portugues") || t.hasPrefix("pt") { return subPt }
        return nil
    }

    /// a posição em labels do primeiro nome do tipo lembrado; nil se o arquivo (ainda) não o tem. "pt" (a escolha automática) dá nil de propósito
    static func pickSub(kind: String?, labels: [String]) -> Int? {
        guard let k = kind, k != subPt else { return nil }
        return labels.firstIndex { subKind($0) == k }
    }
}
