import Foundation

var fails = 0
func check<T: Equatable>(_ what: String, _ got: T, _ want: T) {
    if got == want { print("ok    \(what): \(got)") } else { print("FALHA \(what): obtido \(got), esperado \(want)"); fails += 1 }
}
let base = CommandLine.arguments.count > 1 ? CommandLine.arguments[1] : "http://127.0.0.1:11556"
let KEY = "SEGREDOCHAVE0123456789"
func u(_ p: String) -> URL { URL(string: base + "/" + p)! }

func srt(_ n: Int) -> String {
    var b = ""
    for i in 0..<n {
        let s = 5 + i * 3
        b += "\(i + 1)\n" + String(format: "00:%02d:%02d,000 --> 00:%02d:%02d,500\n", s / 60, s % 60, (s + 2) / 60, (s + 2) % 60) + "Não sei o que você está a dizer, mas é isso que eu quero.\n\n"
    }
    return b
}
let aviso = "1\n00:00:01,000 --> 00:00:09,000\nA traduzir a legenda, aguarde um momento...\n\n"

// o que conta como legenda de verdade
check("300 falas: real", AiSubs.isReal(srt(300)), true)
check("aviso de 1 fala: provisória", AiSubs.isReal(aviso), false)
check("vazio: provisória", AiSubs.isReal(""), false)
check("nil: provisória", AiSubs.isReal(nil), false)
check("curta verdadeira (8 falas, sem palavras de aviso): vale", AiSubs.isReal(srt(8)), true)
check("poucas falas com palavras de aviso: provisória", AiSubs.isReal(aviso + aviso + aviso + aviso), false)
check("cueCount", AiSubs.cueCount(srt(7)), 7)
check("backoff cresce", HttpGet.backoff(attempt: 0, retryAfter: 0) < HttpGet.backoff(attempt: 2, retryAfter: 0), true)
check("backoff com Retry-After", HttpGet.backoff(attempt: 0, retryAfter: 5), 5.0)
check("backoff limitado", HttpGet.backoff(attempt: 0, retryAfter: 120), 15.0)

// 1) redirect -> 202 -> aviso -> .srt de verdade
let t0 = Date()
let p1 = AiSubs.fetch(u("ia/\(KEY)-a.srt"), total: 40)
check("a .srt chegou", p1.data != nil, true)
check("  motivo ok", p1.why, "ok")
check("  repetiu a resposta provisória (>= 3 pedidos)", p1.attempts >= 3, true)
check("  era a legenda de verdade", AiSubs.isReal(p1.data.flatMap { SubtitleText.decode([UInt8]($0)) }), true)
check("  não esperou além do necessário (< 25 s)", Date().timeIntervalSince(t0) < 25, true)

// 1b) provisória em inglês (várias falas) e original em inglês nunca valem: repete até chegar o português
let p1b = AiSubs.fetch(u("ingles/\(KEY)-b.srt"), total: 40)
check("em inglês primeiro, depois PT: chegou", p1b.data != nil, true)
check("  o texto final é português", AiSubs.toPortuguese(p1b.data.flatMap { SubtitleText.decode([UInt8]($0)) }) != nil, true)
check("  repetiu >= 3 vezes", p1b.attempts >= 3, true)
let enText = (0..<40).map { "\($0 + 1)\n00:00:\(String(format: "%02d", $0)),000 --> 00:00:\(String(format: "%02d", $0)),500\nI don't know what you are saying, but that is what you want and they have it.\n" }.joined(separator: "\n")
check("inglês nunca é português", AiSubs.toPortuguese(enText) == nil, true)
check("amostra: 2 falas a 80", AiSubs.sampleCues(Data(enText.utf8)).count == 2 && AiSubs.sampleCues(Data(enText.utf8)).allSatisfy { $0.count <= 80 }, true)

// 2) 404 é definitivo: um pedido só
let t1 = Date()
let p2 = AiSubs.fetch(u("nada/x.srt"), total: 40)
check("404: sem dados", p2.data == nil, true)
check("  um só pedido", p2.attempts, 1)
check("  motivo HTTP 404", p2.why, "HTTP 404")
check("  rápido", Date().timeIntervalSince(t1) < 4, true)

// 3) a tradução nunca fica pronta: desiste no prazo e nunca devolve o aviso
let t2 = Date()
let p3 = AiSubs.fetch(u("aviso/x.srt"), total: 6)
check("aviso para sempre: nunca vira legenda", p3.data == nil, true)
check("  tentou mais de uma vez", p3.attempts >= 2, true)
check("  respeita o prazo total", Date().timeIntervalSince(t2) < 10, true)
check("  o motivo não leva endereço nem chave", p3.why.contains("127.0.0.1") || p3.why.contains(KEY), false)

// 4) cancelar corta a espera
let t3 = Date()
let p4 = AiSubs.fetch(u("aviso/y.srt"), total: 60, cancelled: { Date().timeIntervalSince(t3) > 2 })
check("cancelado: desiste cedo", Date().timeIntervalSince(t3) < 8 && p4.data == nil, true)

print(fails == 0 ? "TUDO OK" : "\(fails) FALHAS")
exit(fails == 0 ? 0 : 1)
