import Foundation

/// As traduções completas feitas no Mac ficam guardadas na conta FramePlay (cloudflare/contas: subtitlePut), para a TV as ter. Gémeo do NuvemLegendas.java.
/// A chave é a sessão da conta: nunca vai para registos.
enum NuvemLegendas {
    static let base = gfTestArg("--gf-test-nuvem") ?? "https://frameplay-contas.frameplay-casa.workers.dev/api/"
    private static let sentKey = "fpNuvemEnviadas"

    /// a chave não segue para outro sítio
    private final class NoRedirect: NSObject, URLSessionTaskDelegate {
        func urlSession(_ s: URLSession, task: URLSessionTask, willPerformHTTPRedirection r: HTTPURLResponse, newRequest: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) { completionHandler(nil) }
    }
    private static let session = URLSession(configuration: .ephemeral, delegate: NoRedirect(), delegateQueue: nil)

    /// envia uma vez cada legenda; se falhar, tenta outra vez da próxima vez que o título abrir. Só na thread principal
    static func send(key: String, title: String, lang: String, file: String, srt: String, tries: Int = 3, log: @escaping (String) -> Void) {
        guard key.range(of: "^[0-9a-f]{64}$", options: .regularExpression) != nil,
              title.range(of: "^[A-Za-z0-9_-]{1,40}(:[0-9]{1,4}){0,2}$", options: .regularExpression) != nil,
              let url = URL(string: base + "subtitlePut"),
              let body = try? JSONSerialization.data(withJSONObject: ["authKey": key, "title": title, "lang": lang, "file": file, "srt": srt]) else { return }
        let what = lang + "|" + title, m = TradutorCache.key(title: "", file: "", enId: srt, engineId: "")
        if (UserDefaults.standard.dictionary(forKey: sentKey)?[what] as? String) == m { return }
        var q = URLRequest(url: url, timeoutInterval: 20)
        q.httpMethod = "POST"
        q.setValue("application/json", forHTTPHeaderField: "Content-Type")
        session.uploadTask(with: q, from: body) { d, r, _ in
            let code = (r as? HTTPURLResponse)?.statusCode ?? 0
            let o = d.flatMap { try? JSONSerialization.jsonObject(with: $0) } as? [String: Any]
            DispatchQueue.main.async {
                if o?["result"] != nil {
                    var s = UserDefaults.standard.dictionary(forKey: sentKey) ?? [:]
                    s[what] = m
                    UserDefaults.standard.set(s, forKey: sentKey)
                    log("tradução na conta: guardada")
                } else if tries > 1 && (code == 0 || code >= 500) {
                    DispatchQueue.main.asyncAfter(deadline: .now() + 5) { send(key: key, title: title, lang: lang, file: file, srt: srt, tries: tries - 1, log: log) }
                } else { log("tradução na conta: não guardada (" + (code == 0 ? "sem ligação" : "HTTP \(code)") + ")") }
            }
        }.resume()
    }
}
