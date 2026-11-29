import Foundation

/// Download pequeno e síncrono (legendas, busca no addon) com UMA nova tentativa para falhas passageiras.
/// Antes: um pedido só; se a rede lenta/o proxy do OpenSubtitles dava 5xx ou cortava a ligação, a legenda ficava "sem legendas em português" para o filme todo.
/// Tenta de novo (depois de uma pausa curta) só quando vale a pena: erro de rede/tempo esgotado, 408, 429 ou 5xx. 404/403 etc. são definitivos.
enum HttpGet {
    /// true se vale a pena repetir o pedido
    static func retryable(status: Int?, error: Bool) -> Bool {
        if error { return true }
        guard let s = status else { return true }
        return s == 408 || s == 429 || s >= 500
    }

    /// maxBytes: corta respostas enormes (uma legenda não passa de uns MB). attempts: nº máximo de pedidos. Os testes passam o `session`.
    static func data(_ url: URL, timeout: Double = 10, attempts: Int = 2, pause: Double = 1.0, maxBytes: Int = 5_000_000,
                     session: URLSession = .shared, onRetry: ((String) -> Void)? = nil) -> Data? {
        var n = 0
        while n < max(1, attempts) {
            n += 1
            var req = URLRequest(url: url, timeoutInterval: timeout)
            req.setValue("FramePlay", forHTTPHeaderField: "User-Agent")
            let sem = DispatchSemaphore(value: 0)
            let box = Box()
            session.dataTask(with: req) { data, resp, err in
                box.lock.lock()
                box.status = (resp as? HTTPURLResponse)?.statusCode
                box.failed = err != nil
                box.data = data
                box.lock.unlock()
                sem.signal()
            }.resume()
            let timedOut = sem.wait(timeout: .now() + timeout + 1) == .timedOut
            box.lock.lock()
            let status = box.status, failed = box.failed || timedOut, d = box.data
            box.lock.unlock()
            if !failed, let s = status, s < 400, let d = d { return d.count > maxBytes ? Data(d.prefix(maxBytes)) : d }
            if n >= attempts || !retryable(status: status, error: failed) { return nil }
            onRetry?("pedido \(n) falhou (\(failed ? "rede" : "HTTP \(status ?? 0)")): nova tentativa em \(pause) s")
            Thread.sleep(forTimeInterval: pause)
        }
        return nil
    }

    private final class Box {
        let lock = NSLock()
        var status: Int? = nil
        var failed = false
        var data: Data? = nil
    }
}
