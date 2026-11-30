import Foundation

/// Pergunta ao servidor se o link do vídeo está MORTO de vez (e não só lento): resposta HTTP de erro (4xx/5xx, menos 429), ligação recusada, sem rota
/// ou nome que não existe. Pedido de 1 byte (Range 0-0). Tempo esgotado ou outro erro = desconhecido: fica a escada de recuperação de sempre
/// (retomar, pedir a posição, refazer), que serve para links lentos, pendurados ou em apagão.
enum DeadLinkProbe {
    enum Result: Equatable { case dead(String), alive, unknown }

    /// a decisão, sem rede (testável): status HTTP ou, sem resposta, o código de erro do URLSession
    static func classify(status: Int?, errorCode: Int?) -> Result {
        if let s = status {
            if s >= 400 && s != 429 { return .dead("HTTP \(s)") }
            return s >= 200 && s < 400 ? .alive : .unknown
        }
        switch errorCode {
        case NSURLErrorCannotConnectToHost?: return .dead("ligação recusada")
        case NSURLErrorCannotFindHost?, NSURLErrorDNSLookupFailed?: return .dead("nome não existe")
        case NSURLErrorTimedOut?: return .unknown
        default: return .unknown
        }
    }

    /// bloqueia até ~timeout s: chamar fora da thread principal
    static func check(_ url: URL, timeout: Double = 3) -> Result {
        var req = URLRequest(url: url, timeoutInterval: timeout)
        req.setValue("bytes=0-0", forHTTPHeaderField: "Range")
        req.setValue("FramePlay", forHTTPHeaderField: "User-Agent")
        final class Box { var status: Int?; var code: Int? }
        let box = Box()
        let sem = DispatchSemaphore(value: 0)
        let task = URLSession.shared.dataTask(with: req) { _, resp, err in
            box.status = (resp as? HTTPURLResponse)?.statusCode
            box.code = (err as NSError?)?.code
            sem.signal()
        }
        task.resume()
        if sem.wait(timeout: .now() + timeout + 1) == .timedOut { task.cancel(); return .unknown }
        return classify(status: box.status, errorCode: box.code)
    }
}
