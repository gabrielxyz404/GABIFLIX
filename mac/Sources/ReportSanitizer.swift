// Limpeza de TODO o texto que sai do app para o relatório (hoje o ANALISE; qualquer relatório novo passa pelo mesmo ponto: AnalysisReport.post).
// Tira: endereços (com utilizador, caminho, consulta e magnet), chaves e tokens (debrid, API, authKey do Stremio, Authorization/Bearer), e-mails, IPs e MACs,
// pastas pessoais (/Users/nome) e nomes de arquivos de vídeo/legenda, e qualquer sequência longa que pareça um token. Idempotente.
// Os MESMOS padrões estão em android/.../ReportSanitizer.java; os dois testes leem tools/relatorios/sanitizar-casos.tsv e têm de dar o mesmo resultado.
// Sem dependências do app (Foundation apenas), para compilar nos testes soltos.
import Foundation

enum ReportSanitizer {
    private static let rules: [(String, String)] = [
        (#"(?i)\bmagnet:\?\S+"#, #"<url>"#),
        (#"(?i)\b[a-z][a-z0-9+.-]{1,15}://[^\s"'<>]+"#, #"<url>"#),
        (#"(?i)\b(?:[a-z0-9-]+\.)+(?:com|net|org|io|tv|me|cc|to|xyz|app|dev|co|info|stream|link|club|ru|de|fr|pt|br|eu|us|uk|biz|top|site|online|cloud)(?::\d+)?/[^\s"'<>]*"#, #"<url>"#),
        (#"(?i)\b(authorization|proxy-authorization)\b(\s*[:=]\s*)(?:(?:bearer|basic|token)\s+)?[^\s"',;]+"#, #"$1$2<segredo>"#),
        (#"(?i)\bbearer\s+[A-Za-z0-9._~+/=-]{8,}"#, #"Bearer <segredo>"#),
        (#"(?i)(\b[\w.-]*(?:api[_-]?key|apikey|auth[_-]?key|authkey|access[_-]?token|refresh[_-]?token|token|secret|passw(?:or)?d|pwd|passkey|credential|cookie|session[_-]?id|signature|debrid|torbox|premiumize|offcloud|putio)[\w.-]*|\b(?:key|auth|sig|sid|username|login))("?\s*[:=]\s*"?)[^\s"',;&|}\]]+"#, #"$1$2<segredo>"#),
        (#"(?<![\w/])[\w.%+~-]+:[^\s@/]+@(?=[\w-]+\.)"#, #"<credenciais>@"#),
        (#"[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)+"#, #"<email>"#),
        (#"(?<![\w.])(?:25[0-5]|2[0-4]\d|1?\d?\d)(?:\.(?:25[0-5]|2[0-4]\d|1?\d?\d)){3}(?![\w.]*\d)"#, #"<ip>"#),
        (#"(?i)(?<![\w:])(?:[0-9a-f]{1,4}:){7}[0-9a-f]{1,4}(?![\w:])"#, #"<ip>"#),
        (#"(?i)(?<![\w:])(?=[^\s]*\d)(?:[0-9a-f]{1,4}:){1,7}:(?:[0-9a-f]{1,4}(?::[0-9a-f]{1,4}){0,6})?(?![\w:])"#, #"<ip>"#),
        (#"(?i)(?<![\w:])(?:[0-9a-f]{2}:){5}[0-9a-f]{2}(?![\w:])"#, #"<mac>"#),
        (#"/Users/[^/\s"']+"#, #"/Users/<utilizador>"#),
        (#"/home/[^/\s"']+"#, #"/home/<utilizador>"#),
        (#"/Volumes/[^/\s"']+"#, #"/Volumes/<volume>"#),
        (#"(?i)[A-Z]:\\Users\\[^\\\s"']+"#, #"C:\\Users\\<utilizador>"#),
        (#"(?<=/storage/)(?!emulated\b|self\b)[A-Za-z0-9-]{4,}"#, #"<cartao>"#),
        (#"(?i)[A-Za-z0-9_.()\[\]-]+\.(mkv|mp4|avi|srt|ass|ssa|vtt|sub|m4v|webm|ts|mov|wmv|flv|m2ts)\b"#, #"<arquivo>"#),
        (#"(?i)\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\b"#, #"<token>"#),
        (#"\b(?=[A-Za-z0-9_-]*\d)(?=[A-Za-z0-9_-]*[A-Za-z])[A-Za-z0-9_-]{20,}\b"#, #"<token>"#),
        (#"(?i)\b[0-9a-f]{32,}\b"#, #"<token>"#),
    ]

    private static let compiled: [(NSRegularExpression, String)] = rules.map { (p, r) in
        // um padrão que não compila é erro de programação: o teste (e o arranque nos testes) falha logo
        (try! NSRegularExpression(pattern: p, options: []), r)
    }

    /// o texto sem nada que identifique o utilizador ou dê acesso a uma conta
    static func clean(_ s: String) -> String {
        if s.isEmpty { return "" }
        var t = s
        for (re, repl) in compiled {
            t = re.stringByReplacingMatches(in: t, options: [], range: NSRange(t.startIndex..., in: t), withTemplate: repl)
        }
        return t
    }
}
