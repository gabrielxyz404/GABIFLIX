// Faixa 5.1 de OUTRA língua quando a principal é 2.0: só serve para a arbitragem do atraso (o refino fino corre na faixa principal). Porte 1:1 de DubTrack.java.
import Foundation

enum DubTrack {
    static func norm(_ lang: String?) -> String {
        guard let lang = lang else { return "" }
        var l = lang.trimmingCharacters(in: .whitespaces).lowercased()
        if let d = l.firstIndex(of: "-"), d != l.startIndex { l = String(l[l.startIndex..<d]) }
        if let d = l.firstIndex(of: "_"), d != l.startIndex { l = String(l[l.startIndex..<d]) }
        switch l {
        case "en", "eng", "english": return "eng"
        case "es", "spa", "spanish": return "spa"
        case "fr", "fra", "fre", "french": return "fra"
        case "de", "deu", "ger", "german": return "deu"
        case "it", "ita", "italian": return "ita"
        case "pt", "por", "portuguese": return "por"
        case "ja", "jpn", "japanese": return "jpn"
        case "ko", "kor", "korean": return "kor"
        case "ru", "rus", "russian": return "rus"
        case "pl", "pol", "polish": return "pol"
        case "uk", "ukr", "ukrainian": return "ukr"
        case "bg", "bul", "bulgarian": return "bul"
        case "lt", "lit", "lithuanian": return "lit"
        case "lv", "lav", "latvian": return "lav"
        default: return l.count == 3 ? l : ""
        }
    }

    static func langOk(_ c: String) -> Bool { return ["eng", "spa", "fra", "deu", "ita", "por", "jpn", "kor"].contains(c) }

    static func titleBad(_ title: String?) -> Bool {
        guard let title = title else { return false }
        let t = title.lowercased()
        if t.contains("lektor") || t.contains("voiceover") || t.contains("voice-over") || t.contains("voice over") { return true }
        var w = ""
        for ch in (t + " ") {
            if ch.unicodeScalars.count == 1, let u = ch.unicodeScalars.first, u.value >= 97 && u.value <= 122 { w.append(ch); continue }
            if !w.isEmpty {
                if w == "ad" || w == "description" || w == "descriptive" || w == "commentary" || w == "director" { return true }
                w = ""
            }
        }
        return false
    }

    static func eligible(_ lang: String?, _ title: String?, visualImpaired: Bool, commentary: Bool, channels: Int) -> Bool {
        if channels < 6 { return false }
        if visualImpaired || commentary { return false }
        if titleBad(title) { return false }
        return langOk(norm(lang))
    }

    /** a hipótese vencedora tem z >= 1,0 na faixa principal, ou nenhuma contradição (pico com z >= 5 noutro atraso) */
    static func crossCheck(_ zMainAtHypothesis: Double, _ contradictions: Int) -> Bool { return zMainAtHypothesis >= 1.0 || contradictions == 0 }
}
