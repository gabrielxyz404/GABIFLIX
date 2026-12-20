import Foundation

/// Lembrar áudio e legenda como a Netflix (lógica pura; igual ao TrackMemory.java do Android).
///  - Áudio: lembra-se a LÍNGUA da faixa escolhida (ou o nome normalizado), nunca o número da faixa. Numa série vale para todos os episódios;
///    a última língua escolhida à mão vale também como preferência global para títulos novos. Nunca se troca para uma língua que o arquivo não tem.
///  - Legenda: lembra-se o TIPO de escolha (desligada / inglês / traduzida / português), nunca uma faixa por número.
enum TrackMemory {
    static let subOff = "off", subEn = "en", subTr = "tr", subPt = "pt"
    /// língua das legendas de um título: "pt" (omissão) ou "de"
    static let langPt = "pt", langDe = "de"

    /// só "pt" e "de" valem; o resto (ou nada) = nil (nada lembrado)
    static func normSubLang(_ v: String?) -> String? {
        guard let t = v?.trimmingCharacters(in: .whitespaces).lowercased() else { return nil }
        return t == langDe ? langDe : t == langPt ? langPt : nil
    }

    /// Que língua de legendas usar num título. remembered = o que se lembra para a série (ou filme; nil = nada); audioKey = a chave (audioKey) da faixa de áudio em uso.
    /// Lembrado manda; sem nada lembrado, o áudio alemão pede legendas alemãs; senão é sempre português (a omissão global nunca muda).
    static func decideSubLang(remembered: String?, audioKey: String?) -> String {
        if let r = normSubLang(remembered) { return r }
        return audioKey == "l:de" ? langDe : langPt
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
