import Foundation

/**
 O destino final de cada link de fonte (o mesmo que LinkCache.java no Android). Os addons dão um link do serviço deles, que demora (pede o ficheiro ao debrid) e só depois
 redireciona para o ficheiro. Pergunta-se uma vez; quem chega a meio espera pela mesma resposta. Se o destino falhar: drop() e volta-se ao link original. Só na memória.
 */
enum LinkCache {
    static let maxAge: TimeInterval = 45 * 60
    private final class Entry { var fin: URL?; var at = Date(); var done = false; var took = -1.0 }
    private static var map: [URL: Entry] = [:]
    private static let cond = NSCondition()
    static var ask: (URL) -> URL? = askNet

    private static func knownLocked(_ u: URL) -> URL? {
        guard let e = map[u], e.done, Date().timeIntervalSince(e.at) < maxAge else { return nil }
        return e.fin
    }

    /** o destino já sabido, sem rede; nil = não se sabe */
    static func known(_ u: URL) -> URL? { cond.lock(); defer { cond.unlock() }; return knownLocked(u) }

    /** o destino, perguntando se for preciso (nunca na thread principal). Se falhar devolve u: quem chama segue pelo caminho de sempre */
    static func resolve(_ u: URL) -> URL {
        guard let s = u.scheme?.lowercased(), s.hasPrefix("http") else { return u }
        cond.lock()
        if let k = knownLocked(u) { cond.unlock(); return k }
        if let e = map[u], !e.done {
            let until = Date().addingTimeInterval(15)
            while !e.done, cond.wait(until: until) {}
            let f = e.done ? e.fin : nil
            cond.unlock()
            return f ?? u
        }
        if map.count > 60 { map = map.filter { !$0.value.done } }
        let e = Entry()
        map[u] = e
        cond.unlock()
        let t0 = Date()
        let fin = ask(u)
        cond.lock()
        e.fin = fin; e.at = Date(); e.took = e.at.timeIntervalSince(t0); e.done = true
        if fin == nil, map[u] === e { map[u] = nil }
        cond.broadcast()
        cond.unlock()
        return fin ?? u
    }

    /** quanto demorou o serviço a dar o ficheiro (s), para o relatório; -1 = não se sabe */
    static func took(_ u: URL) -> Double { cond.lock(); defer { cond.unlock() }; return map[u]?.took ?? -1 }

    /** o destino deixou de servir (expirou): o próximo pedido volta a perguntar */
    static func drop(_ u: URL) { cond.lock(); if map[u]?.done == true { map[u] = nil }; cond.unlock() }

    /** pergunta já, em segundo plano (a página de um título com «Continuar»: quando a pessoa carrega, o link está pronto) */
    static func warm(_ u: URL) {
        if known(u) != nil { return }
        DispatchQueue.global(qos: .userInitiated).async { _ = resolve(u) }
    }

    /** só o primeiro passo: o serviço é que é lento; se o destino redirecionar outra vez, quem o abre segue-o */
    private static func askNet(_ u: URL) -> URL? {
        let d = FirstHop()
        let cfg = URLSessionConfiguration.ephemeral
        cfg.timeoutIntervalForRequest = 15
        let s = URLSession(configuration: cfg, delegate: d, delegateQueue: nil)
        defer { s.invalidateAndCancel() }
        var r = URLRequest(url: u, timeoutInterval: 15)
        r.setValue("bytes=0-0", forHTTPHeaderField: "Range")
        r.setValue("FramePlay", forHTTPHeaderField: "User-Agent")
        s.dataTask(with: r).resume()
        guard d.sem.wait(timeout: .now() + 15) == .success, d.status > 0, d.status < 400 else { return nil }
        return d.next ?? u
    }

    private final class FirstHop: NSObject, URLSessionDataDelegate {
        let sem = DispatchSemaphore(value: 0)
        var status = 0
        var next: URL?
        func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                        newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
            next = request.url
            completionHandler(nil)
        }
        func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive response: URLResponse,
                        completionHandler: @escaping (URLSession.ResponseDisposition) -> Void) {
            status = (response as? HTTPURLResponse)?.statusCode ?? 0
            completionHandler(.cancel)   // só interessa o cabeçalho
        }
        func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) { sem.signal() }
    }
}
