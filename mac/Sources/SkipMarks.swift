import Foundation

/// O que se pode saltar no início de um episódio, só com o que o próprio vídeo traz (sem serviços externos). Igual ao SkipMarks.java do Android:
/// o resumo só pelo capítulo com esse nome (pelas legendas não se sabe onde acaba, e entre o resumo e a abertura há muitas vezes uma cena nova);
/// a abertura pelo capítulo (serve logo no primeiro episódio), senão a que se achou pelo som.
enum SkipMarks {
    private static func rx(_ p: String) -> NSRegularExpression { return try! NSRegularExpression(pattern: p, options: [.caseInsensitive]) }
    private static let intro = rx("^(intro(duction)?|intro start|opening( (credits|titles?|theme|sequence))?|op|main titles?|title (sequence|credits)|titles|theme( song)?|abertura|introdu[cç][aã]o|vorspann|g[eé]n[eé]rique( de d[eé]but)?|cabecera|sigla)$")
    private static let recap = rx("^(recap|previously( on\\b.*)?|last time( on\\b.*)?|resumo|anteriormente\\b.*|r[uü]ckblick|was bisher geschah|r[eé]sum[eé]|pr[eé]c[eé]demment\\b.*|resumen)$")
    static let minMs: Int64 = 8_000, maxIntroMs: Int64 = 150_000, maxRecapMs: Int64 = 300_000, minLenMs: Int64 = 4 * 60_000

    private static func hit(_ r: NSRegularExpression, _ s: String) -> Bool { return r.firstMatch(in: s, options: [], range: NSRange(location: 0, length: (s as NSString).length)) != nil }

    static func of(names: [String]?, starts: [Int64]?, length: Int64, audioIntro: (Int64, Int64)?) -> (recap: (Int64, Int64)?, intro: (Int64, Int64)?) {
        var r: (Int64, Int64)?, i: (Int64, Int64)?
        if let names = names, let starts = starts, length >= minLenMs, min(names.count, starts.count) > 1 {
            for k in 0..<(min(names.count, starts.count) - 1) {
                let n = names[k].trimmingCharacters(in: .whitespacesAndNewlines), a = starts[k], b = starts[k + 1], d = b - a
                if d < minMs || a > length * 2 / 5 { continue }
                if r == nil && d <= maxRecapMs && hit(recap, n) { r = (a, b) }
                else if i == nil && d <= maxIntroMs && hit(intro, n) { i = (a, b) }
            }
        }
        return (r, i ?? audioIntro)
    }
}
