// Parte do relatório ANALISE que diz DE QUE ADDON veio a legenda e quantas PT cada addon deu (igual ao Android: `legenda=externa addon=<nome>` e a nota de SubtitleAddons).
// Só leva NOMES de addons, nunca endereços: tudo passa por SubtitleAddons.scrub (chaves da conta) e por ReportSanitizer. Sem AppKit: compila nos testes soltos.
import Foundation

enum AnalysisAddons {
    /// quantas candidatas PT se listam no relatório
    static let maxList = 5
    /// tamanho máximo do nome da release no relatório
    static let maxRel = 60

    private static func clean(_ s: String) -> String { return ReportSanitizer.clean(SubtitleAddons.scrub(s)) }

    /// nome do addon seguro para o relatório: sem endereço, sem chave, só letras, números e " ._+-"
    static func safeName(_ s: String) -> String {
        let n = String(clean(s).filter { $0.isLetter || $0.isNumber || " ._+-".contains($0) }).trimmingCharacters(in: .whitespaces)
        return n.isEmpty ? "?" : String(n.prefix(40))
    }

    /// o valor de `legenda=` para uma legenda externa: "externa addon=<nome>" (sem nome: "externa")
    static func sourceLabel(origin: String) -> String {
        return origin.isEmpty ? "externa" : "externa addon=" + safeName(origin)
    }

    static func langLabel(_ lang: String) -> String {
        let l = lang.lowercased()
        return l == "pob" || l == "pt-br" || l == "ptb" || l == "ptbr" ? "pt-br" : "pt"
    }

    /// nome da release encurtado (sem extensão), limpo
    static func shortRel(_ rel: String) -> String {
        var t = rel.replacingOccurrences(of: #"(?i)\.(srt|ass|ssa|vtt|sub|mkv|mp4|avi|m4v)\b"#, with: "", options: .regularExpression)
        t = t.replacingOccurrences(of: #"\s+"#, with: " ", options: .regularExpression).trimmingCharacters(in: .whitespaces)
        t = clean(t)
        if t.isEmpty { return "-" }
        return t.count > maxRel ? String(t.prefix(maxRel - 3)) + "..." : t
    }

    /// a nota por addon (quantas PT deu cada um e em quanto tempo, incluindo tempo esgotado / sem resposta); sem nota (um só addon) faz o resumo com o que há
    static func noteLine(note: String, ptCount: Int, total: Int) -> String {
        var t = note.isEmpty ? "addons de legendas: OpenSubtitles=\(ptCount) PT/\(total) (tempo não medido)" : note
        // "Nome=2 PT/10" -> "Nome deu 2 PT/10": um nome de addon com "torbox"/"debrid"/"token" seguido de "=" seria tomado por uma chave pelo ReportSanitizer
        t = t.replacingOccurrences(of: #"=(\d+ PT/)"#, with: " deu $1", options: .regularExpression)
        return clean(t)
    }

    /// as linhas `pt_disponiveis=N`, a lista curta das candidatas e a nota por addon; cada linha termina em "\n"
    static func section(pt: [SubtitleSync.Found], note: String, total: Int) -> String {
        var s = "pt_disponiveis=\(pt.count)\n"
        for (i, f) in pt.prefix(maxList).enumerated() {
            s += "  pt\(i + 1) addon=\(safeName(f.origin.isEmpty ? "OpenSubtitles" : f.origin)) idioma=\(langLabel(f.lang)) hash=\(f.hashMatch ? "sim" : "não") rel=\(shortRel(f.rel))\n"
        }
        if pt.count > maxList { s += "  (mais \(pt.count - maxList))\n" }
        s += noteLine(note: note, ptCount: pt.count, total: total) + "\n"
        return s
    }
}
