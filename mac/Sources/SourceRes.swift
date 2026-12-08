import Foundation

/// 4K de verdade ou não. As MESMAS regras de android/.../SourceRes.java (TV e leitor do Android) e de ui/js/sources.js (FP.sources.res, janela de fontes do telemóvel e do Mac);
/// os casos reais de nomes estão em tools/fontes-fixtures/res4k.json e são lidos pelos três testes. Se mudar uma, mude as outras.
/// No Mac o site calcula a chave e se a fonte dizia 4K (srcKey, srcClaim4k); o leitor só mede a imagem e avisa o site quando não é 4K.
enum SourceRes {
    private static let W = "a-z0-9\\u00e0-\\u00ff"
    private static let SEP = "[ ._\\-]*"

    private static func re(_ p: String) -> NSRegularExpression { try! NSRegularExpression(pattern: p, options: [.caseInsensitive]) }

    private static let claim = re("(?<![\(W)])(2160p|4k|uhd)(?![\(W)])")
    private static let upscaledRe = re("(?<![\(W)])(?:"
        + "up\(SEP)scal(?:e|ed|er|ing)"
        + "|up\(SEP)(?:res|rez)(?:ed|olution)?"
        + "|up\(SEP)(?:sampl(?:e|ed|ing)|convert(?:ed|ing)?)"
        + "|ai\(SEP)(?:enhanc(?:e|ed|ement)|remaster(?:ed)?|restor(?:ed|ation)|upscal(?:e|ed|ing)|4k|2160p)"
        + "|(?:fake|faux|pseudo)\(SEP)(?:4k|uhd|2160p)"
        + "|topaz\(SEP)(?:video\(SEP))?ai|gigapixel|esrgan|waifu2x"
        + ")(?![\(W)])")
    private static let fromHd = re("(?<![\(W)])(?:480p|576p|720p|1080[pi]|f?hd|full\(SEP)hd|sd)\(SEP)(?:to|into|upto|up\(SEP)to|->|=>|\\u2192|\\u2794)\(SEP)(?:2160p|4k|uhd)(?![\(W)])")
    private static let ext = re("\\.(?:mkv|mp4|avi|m4v|mov|ts|webm|wmv|mpg|mpeg)\\s*$")
    private static let sizeRe = re("(\\d+(?:[.,]\\d+)?)\\s*(GiB|GB|MiB|MB)")

    private static func has(_ r: NSRegularExpression, _ t: String) -> Bool {
        r.firstMatch(in: t, options: [], range: NSRange(location: 0, length: (t as NSString).length)) != nil
    }

    private static func join(_ texts: [String?]) -> String { texts.compactMap { $0 }.joined(separator: "\n") }

    /// o nome ou a descrição da fonte diz que o 4K foi ampliado ("UpScaled 2160p", "AI Upscale", "1080p to 4K"...)
    static func upscaled(_ texts: String?...) -> Bool {
        let t = join(texts)
        return has(upscaledRe, t) || has(fromHd, t)
    }

    /// a fonte diz que é 4K (2160p, 4K, UHD)
    static func claims4k(_ texts: String?...) -> Bool { has(claim, join(texts)) }

    /// o leitor mediu a imagem: não é 4K se tiver menos de 2000 px de altura e menos de 3000 de largura (0 = "não sei": nunca marca)
    static func isNot4k(width: Int, height: Int) -> Bool { width > 0 && height > 0 && height < 2000 && width < 3000 }

    /// nome do ficheiro (ou a 1.ª linha da descrição) só com letras e algarismos, sem extensão, e o tamanho em MB; "" se não há nome
    static func key(filename: String?, title: String?, sizeBytes: Int64) -> String {
        var f = (filename ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let t = title ?? ""
        if f.isEmpty { f = (t.components(separatedBy: "\n").first ?? "").trimmingCharacters(in: .whitespacesAndNewlines) }
        if let m = ext.firstMatch(in: f, options: [], range: NSRange(location: 0, length: (f as NSString).length)) { f = (f as NSString).replacingCharacters(in: m.range, with: "") }
        var n = ""
        for c in f.lowercased().unicodeScalars where (c.value >= 97 && c.value <= 122) || (c.value >= 48 && c.value <= 57) { if n.count < 120 { n.unicodeScalars.append(c) } }
        if n.isEmpty { return "" }
        var mb: Int64 = 0
        if sizeBytes > 0 { mb = Int64((Double(sizeBytes) / 1048576.0).rounded()) }
        else if let m = sizeRe.firstMatch(in: t, options: [], range: NSRange(location: 0, length: (t as NSString).length)) {
            let ns = t as NSString
            let num = ns.substring(with: m.range(at: 1)).replacingOccurrences(of: ",", with: ".")
            if let v = Double(num) { mb = Int64((ns.substring(with: m.range(at: 2)).lowercased().hasPrefix("g") ? v * 1024.0 : v).rounded()) }
        }
        return "\(n)|\(mb)"
    }
}
