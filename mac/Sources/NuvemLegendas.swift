import Foundation

/// As traduções completas feitas no Mac vão para o servidor do FramePlay (tools/servidor), para a TV as ter. Gémeo do NuvemLegendas.java.
/// A sessão é da conta do FramePlay: o ecrã de entrada (feito à parte) grava o token em UserDefaults "fpContaToken"; sem ele não sai nada. O token nunca vai para registos.
enum NuvemLegendas {
    static let base = testArg("--gf-test-nuvem") ?? "https://frameplay.frameplay-casa.workers.dev"
    static let tokenKey = "fpContaToken"
    private static let sentKey = "fpNuvemEnviadas"

    private static func testArg(_ n: String) -> String? {
        let a = CommandLine.arguments
        guard a.contains("--gf-test-play"), let i = a.firstIndex(of: n), i + 1 < a.count else { return nil }
        return a[i + 1]
    }

    static func token() -> String? {
        guard let t = testArg("--gf-test-nuvem-token") ?? UserDefaults.standard.string(forKey: tokenKey),
              t.range(of: "^[0-9a-f]{64}$", options: .regularExpression) != nil else { return nil }
        return t
    }

    static func okTitle(_ t: String) -> Bool { return t.range(of: "^[A-Za-z0-9_-]{1,40}(:[0-9]{1,4}){0,2}$", options: .regularExpression) != nil }

    /// o token não segue para outro sítio
    private final class NoRedirect: NSObject, URLSessionTaskDelegate {
        func urlSession(_ s: URLSession, task: URLSessionTask, willPerformHTTPRedirection r: HTTPURLResponse, newRequest: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) { completionHandler(nil) }
    }
    private static let session = URLSession(configuration: .ephemeral, delegate: NoRedirect(), delegateQueue: nil)

    private static func mark(_ s: String) -> String { return TradutorCache.key(title: "", file: "", enId: s, engineId: "") }

    /// envia uma vez cada legenda; se falhar, tenta outra vez da próxima vez que o título abrir
    static func send(title: String, srt: String, tries: Int = 3, log: @escaping (String) -> Void) {
        guard let token = token(), okTitle(title), let url = URL(string: base + "/legenda/" + title) else { return }
        let m = mark(srt)
        if (UserDefaults.standard.dictionary(forKey: sentKey)?[title] as? String) == m { return }
        var q = URLRequest(url: url, timeoutInterval: 20)
        q.httpMethod = "PUT"
        q.setValue("Bearer " + token, forHTTPHeaderField: "Authorization")
        q.setValue("text/plain; charset=utf-8", forHTTPHeaderField: "Content-Type")
        session.uploadTask(with: q, from: Data(srt.utf8)) { _, r, _ in
            let code = (r as? HTTPURLResponse)?.statusCode ?? 0
            DispatchQueue.main.async {
                if code == 204 {
                    var d = UserDefaults.standard.dictionary(forKey: sentKey) ?? [:]
                    d[title] = m
                    UserDefaults.standard.set(d, forKey: sentKey)
                    log("legenda para a TV: enviada")
                } else if tries > 1 && (code == 0 || code >= 500) {
                    DispatchQueue.main.asyncAfter(deadline: .now() + 5) { send(title: title, srt: srt, tries: tries - 1, log: log) }
                } else { log("legenda para a TV: não enviada (" + (code == 0 ? "sem ligação" : "HTTP \(code)") + ")") }
            }
        }.resume()
    }
}
