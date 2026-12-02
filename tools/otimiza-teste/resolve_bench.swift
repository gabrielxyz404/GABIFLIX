// Mede o que o app do Mac esperava, a cada abertura, antes de começar a carregar o site: o pedido HEAD ao endereço novo (como resolveSite em mac/Sources/main.swift:
// DNS + TCP + TLS + ida e volta). Sessão nova por amostra (como o app, que começa sem ligação aberta). Uso: swiftc -O resolve_bench.swift -o rb && ./rb
import Foundation
let url = URL(string: "https://gabrielxyz404.github.io/FramePlay/manifest.json")!
var ms: [Double] = []
for _ in 0..<8 {
    let cfg = URLSessionConfiguration.ephemeral
    let s = URLSession(configuration: cfg)
    var req = URLRequest(url: url, timeoutInterval: 4); req.httpMethod = "HEAD"; req.cachePolicy = .reloadIgnoringLocalCacheData
    let sem = DispatchSemaphore(value: 0); let t0 = Date(); var code = -1
    s.dataTask(with: req) { _, r, _ in code = (r as? HTTPURLResponse)?.statusCode ?? -1; sem.signal() }.resume()
    sem.wait()
    ms.append(Date().timeIntervalSince(t0) * 1000)
    print(String(format: "HEAD %d em %.0f ms", code, ms.last!))
    s.invalidateAndCancel(); Thread.sleep(forTimeInterval: 0.3)
}
ms.sort()
print(String(format: "RESOLVE_MEDIANA_MS=%.0f MIN=%.0f MAX=%.0f", ms[ms.count / 2], ms.first!, ms.last!))
