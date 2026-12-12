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
        var timedOutErr = false
        var retryAfter = 0.0
        var data: Data? = nil
    }

    // ---------- download PACIENTE (addons de legendas traduzidas por IA) ----------

    /// resultado: data != nil se chegou uma resposta pronta; why = motivo curto (nunca leva o endereço, que pode ter uma chave pessoal)
    struct Patient {
        var data: Data? = nil
        var sample: Data? = nil    // a última resposta 200 que `ready` recusou (diagnóstico: só o texto, nunca o endereço)
        var attempts = 0
        var why = ""
        var broken = false         // o addon respondeu com um erro de conta/chave (configuração): não repetir nem mostrar
    }

    /// espera entre tentativas: a 1.ª resposta de uma tradução nova pode demorar minutos; as seguintes vêm da cache do addon
    static func backoff(attempt: Int, retryAfter: Double) -> Double {
        if retryAfter > 0 { return max(1, min(retryAfter, 15)) }
        return min(8, 1.5 * pow(2, Double(min(attempt, 3))))
    }

    /// Pede ao endereço até haver uma resposta pronta (`ready`) ou o prazo total acabar: segue redirects (o URLSession segue-os, também http -> https), repete respostas
    /// provisórias (202/204/425/429/5xx, corpo que `ready` recusa) e ligações que caem ou estouram o tempo. 4xx definitivo (404, 403...) desiste. Correr SEMPRE fora da thread principal.
    static func patient(_ url: URL, readTimeout: Double = 75, total: Double, maxBytes: Int = 5_000_000, session: URLSession = .shared,
                        cancelled: () -> Bool = { false }, abort: ((Data) -> String?)? = nil, ready: (Data) -> Bool) -> Patient {
        var p = Patient()
        let deadline = Date().addingTimeInterval(total)
        while true {
            let left = deadline.timeIntervalSinceNow
            if left <= 0.5 || cancelled() { if p.why.isEmpty { p.why = "prazo" }; return p }
            p.attempts += 1
            let t = min(readTimeout, left)
            var req = URLRequest(url: url, timeoutInterval: t)
            req.setValue("FramePlay", forHTTPHeaderField: "User-Agent")
            let sem = DispatchSemaphore(value: 0)
            let box = Box()
            let task = session.dataTask(with: req) { data, resp, err in
                box.lock.lock()
                box.status = (resp as? HTTPURLResponse)?.statusCode
                if let ra = (resp as? HTTPURLResponse)?.value(forHTTPHeaderField: "Retry-After"), let v = Double(ra.trimmingCharacters(in: .whitespaces)) { box.retryAfter = v }
                box.failed = err != nil
                box.timedOutErr = (err as? URLError)?.code == .timedOut
                box.data = data
                box.lock.unlock()
                sem.signal()
            }
            task.resume()
            let timedOut = sem.wait(timeout: .now() + t + 1) == .timedOut
            if timedOut { task.cancel() }
            box.lock.lock()
            let status = box.status, failed = box.failed || timedOut, d = box.data, ra = box.retryAfter, toErr = box.timedOutErr
            box.lock.unlock()
            if failed {
                p.why = (timedOut || toErr) ? "tempo esgotado" : "ligação"
            } else if let s = status {
                if (s == 200 || s == 206), let d = d {
                    let body = d.count > maxBytes ? Data(d.prefix(maxBytes)) : d
                    if let stop = abort?(body) { p.why = stop; p.broken = true; p.sample = nil; return p }   // erro de conta/chave: parar já, sem repetir nem guardar o texto
                    if ready(body) { p.data = body; p.why = "ok"; return p }
                    p.why = "provisória"
                    p.sample = body
                } else if s == 202 || s == 204 || s == 425 || s == 429 || s == 408 || s >= 500 {
                    p.why = "HTTP \(s)"
                } else {
                    p.why = "HTTP \(s)"
                    if abort != nil && (s == 401 || s == 402) { p.broken = true }   // não autorizado / pagamento necessário: a conta do addon
                    return p   // 404/403/410...: definitivo
                }
            } else { p.why = "ligação" }
            let wait = min(backoff(attempt: p.attempts - 1, retryAfter: ra), max(0, deadline.timeIntervalSinceNow - 0.5))
            if wait <= 0 { return p }
            Thread.sleep(forTimeInterval: wait)
        }
    }
}
