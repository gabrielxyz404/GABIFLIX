import Foundation

var fails = 0
func check<T: Equatable>(_ what: String, _ got: T, _ want: T) {
    if got == want { print("ok    \(what): \(got)") } else { print("FALHA \(what): obtido \(got), esperado \(want)"); fails += 1 }
}
let base = CommandLine.arguments.count > 1 ? CommandLine.arguments[1] : "http://127.0.0.1:11555"
func u(_ p: String) -> URL { URL(string: base + p)! }

// a decisão de repetir
check("rede: repete", HttpGet.retryable(status: nil, error: true), true)
check("503: repete", HttpGet.retryable(status: 503, error: false), true)
check("429: repete", HttpGet.retryable(status: 429, error: false), true)
check("404: definitivo", HttpGet.retryable(status: 404, error: false), false)
check("403: definitivo", HttpGet.retryable(status: 403, error: false), false)

// contra o servidor de teste (tools/player/flaky.py): /ok sempre responde; /uma-falha-503 falha 1x com 503 e depois responde;
// /uma-falha-corta fecha a ligação sem responder 1x; /sempre-503 nunca; /404 definitivo (o servidor conta os pedidos de cada caminho)
var retries: [String] = []
let t0 = Date()
let ok = HttpGet.data(u("/ok"), pause: 0.2)
check("/ok responde", ok.map { String(data: $0, encoding: .utf8) ?? "" } ?? "nil", "legenda-ok")
let r1 = HttpGet.data(u("/uma-falha-503"), pause: 0.2, onRetry: { retries.append($0) })
check("uma falha 503: a 2.ª tentativa salva", r1.map { String(data: $0, encoding: .utf8) ?? "" } ?? "nil", "legenda-ok")
check("  e a nova tentativa foi anunciada", retries.count, 1)
retries = []
let r2 = HttpGet.data(u("/uma-falha-corta"), timeout: 3, pause: 0.2, onRetry: { retries.append($0) })
check("ligação cortada uma vez: a 2.ª tentativa salva", r2.map { String(data: $0, encoding: .utf8) ?? "" } ?? "nil", "legenda-ok")
retries = []
let r3 = HttpGet.data(u("/sempre-503"), pause: 0.2, onRetry: { retries.append($0) })
check("sempre 503: desiste (nil) depois de 2 pedidos", r3 == nil && retries.count == 1, true)
retries = []
let r4 = HttpGet.data(u("/404"), pause: 0.2, onRetry: { retries.append($0) })
check("404: nil e SEM repetir", r4 == nil && retries.isEmpty, true)
let r5 = HttpGet.data(u("/uma-falha-503-b"), attempts: 1, pause: 0.2)
check("attempts=1 reproduz o comportamento de antes (sem repetir)", r5 == nil, true)
let big = HttpGet.data(u("/grande"), maxBytes: 1000)
check("resposta enorme é cortada", big?.count ?? -1, 1000)
print(String(format: "tempo total %.1f s", Date().timeIntervalSince(t0)))
print(fails == 0 ? "TUDO OK" : "\(fails) FALHAS")
exit(fails == 0 ? 0 : 1)
