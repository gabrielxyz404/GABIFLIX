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

// 5) ERRO DE CONTA/CHAVE do addon dito numa legenda (achado real): para já, sem repetir, nunca é mostrada, o addon fica marcado
func cuesText(_ t: [String]) -> String {
    var b = ""
    for (i, x) in t.enumerated() { b += "\(i + 1)\n00:00:\(String(format: "%02d", 1 + i * 10)),000 --> 00:00:\(String(format: "%02d", 8 + i * 10)),500\n\(x)\n\n" }
    return b
}
let erroPt = "A sua chave de API do Auto-Subs não foi reconhecida. Verifique em dash.auto-subs.example"
check("detetor: o achado real, repetido", AiSubs.isAccountError(cuesText([erroPt, erroPt, erroPt])), true)
check("detetor: uma só fala", AiSubs.isAccountError(cuesText([erroPt])), true)
check("detetor: EN not recognized", AiSubs.isAccountError(cuesText(["Your API key was not recognized. Please check dash.example.io", "Your API key was not recognized."])), true)
check("detetor: EN invalid API key", AiSubs.isAccountError(cuesText(["Invalid API key"])), true)
check("detetor: ES clave", AiSubs.isAccountError(cuesText(["Su clave de API no ha sido reconocida. Revise su cuenta."])), true)
check("detetor: unauthorized", AiSubs.isAccountError(cuesText(["401 Unauthorized", "401 Unauthorized"])), true)
check("detetor: assinatura expirada", AiSubs.isAccountError(cuesText(["A sua assinatura expirou. Renove em dash.exemplo.pt"])), true)
check("detetor: subscription expired", AiSubs.isAccountError(cuesText(["Your subscription has expired."])), true)
check("detetor: quota", AiSubs.isAccountError(cuesText(["Quota exceeded for this month", "Limite diário excedido"])), true)
check("detetor: maiúsculas", AiSubs.isAccountError(cuesText(["A SUA CHAVE DE API NÃO FOI RECONHECIDA."])), true)
check("detetor: diálogo com 'chave' nunca é apanhado", AiSubs.isAccountError(cuesText(["Perdi a chave do carro.", "Procura na gaveta, a chave está lá.", "Não é a chave certa.", "A chave de casa não é a mesma."])), false)
check("detetor: diálogo em inglês com 'key'", AiSubs.isAccountError(cuesText(["Where is the key?", "The key is not here.", "Your key is in the drawer."])), false)
check("detetor: legenda a sério (300 falas)", AiSubs.isAccountError(srt(300)), false)
check("detetor: 1 fala suspeita entre 5 normais", AiSubs.isAccountError(cuesText(["Bom dia.", "Não, a chave de API não foi reconhecida, disse o polícia.", "Vamos embora.", "Depressa.", "Sim."])), false)
check("detetor: muitas falas iguais ao erro", AiSubs.isAccountError(cuesText([String](repeating: erroPt, count: 40))), false)
check("detetor: nil/vazio", AiSubs.isAccountError(nil) || AiSubs.isAccountError(""), false)
check("detetor: o aviso de tradução em curso continua provisório", AiSubs.isAccountError(aviso), false)
check("detetor: chave errada = chave/conta", AiSubs.accountErrorReason(cuesText([erroPt, erroPt])), AiSubs.brokenWhy)

// 5b) conta sem plano: o teste grátis terminou
let planoPt = "Seu teste grátis de 7 dias terminou. Planos pagos a partir de $1.99/mês — faça upgrade em dash.auto-subs.example/plano. Os títulos que você já assistiu continuam grátis para reassistir."
check("plano: achado real", AiSubs.accountErrorReason(cuesText([planoPt])), AiSubs.planWhy)
check("plano: repetido", AiSubs.accountErrorReason(cuesText([planoPt, planoPt])), AiSubs.planWhy)
check("plano: EN", AiSubs.accountErrorReason(cuesText(["Your free trial has ended. Upgrade to a paid plan from $1.99/month at dash.example.io"])), AiSubs.planWhy)
check("plano: ES", AiSubs.accountErrorReason(cuesText(["Su prueba gratuita ha terminado. Planes de pago desde $1.99/mes."])), AiSubs.planWhy)
check("plano: período de teste expirou", AiSubs.accountErrorReason(cuesText(["O seu período de teste expirou."])), AiSubs.planWhy)
check("plano: diálogo normal (PT) nunca", AiSubs.accountErrorReason(cuesText(["O teste de matemática foi difícil.", "O período da aula terminou.", "Vou fazer o teste amanhã.", "Acabou o tempo."])), nil)
check("plano: diálogo normal (EN) nunca", AiSubs.accountErrorReason(cuesText(["The trial ended yesterday.", "The judge said the plan was good.", "I paid the bill.", "It costs ten dollars a month."])), nil)
check("plano: 1 fala entre 5 normais nunca", AiSubs.accountErrorReason(cuesText(["Bom dia.", "O teste grátis terminou, disse ele.", "Vamos.", "Sim.", "Depressa."])), nil)

for (rota, quer401) in [("conta", false), ("contaeco", false), ("conta401", true), ("plano", false)] {
    let tc = Date()
    let pc = AiSubs.fetch(u("\(rota)/\(KEY)-\(rota).srt"), total: 40)
    check("\(rota): sem dados (nunca é legenda)", pc.data == nil, true)
    check("  sem amostra de diagnóstico", pc.sample == nil, true)
    check("  marcado como mal configurado", pc.broken, true)
    check("  um só pedido (sem repetir)", pc.attempts, 1)
    check("  motivo", pc.why, quer401 ? "HTTP 401" : rota == "plano" ? AiSubs.planWhy : AiSubs.brokenWhy)
    check("  imediato (< 5 s)", Date().timeIntervalSince(tc) < 5, true)
    check("  o resultado nunca leva a chave nem o endereço", "\(pc)".contains(KEY) || "\(pc)".contains("127.0.0.1"), false)
    let n = String(data: HttpGet.data(u("stats/\(KEY)-\(rota).srt"), timeout: 5, attempts: 1) ?? Data(), encoding: .utf8) ?? "?"
    check("  o servidor viu 1 pedido (sem repetições)", n, "1")
}

AiSubs.resetSession()
check("sessão nova: nada mal configurado", AiSubs.anyBroken, false)
AiSubs.markBroken("Auto-Subs")
check("marcado (sem distinguir maiúsculas)", AiSubs.isBroken("auto-subs"), true)
check("outro addon não", AiSubs.isBroken("Outro"), false)
check("nomes para o relatório", AiSubs.brokenNames, ["Auto-Subs"])
check("aviso: 1.ª vez", AiSubs.takeWarning(), true)
check("aviso: só uma vez por sessão", AiSubs.takeWarning(), false)
check("texto do aviso", AiSubs.warningText("Auto-Subs"), "Auto-Subs: a chave da conta não é válida — atualiza o addon na tua conta Stremio")
check("aviso sem endereço nem chave", AiSubs.warningText("https://x.example/\(KEY)/manifest.json").contains("http") || AiSubs.warningText("https://x.example/\(KEY)/manifest.json").contains(KEY), false)
check("aviso sem nome", AiSubs.warningText(nil), "Addon de IA: a chave da conta não é válida — atualiza o addon na tua conta Stremio")
AiSubs.resetSession()
AiSubs.markBroken("Auto-Subs", why: AiSubs.planWhy)
AiSubs.markBroken("Outro IA")
check("aviso de plano", AiSubs.warningText("Auto-Subs", why: AiSubs.planWhy), "Auto-Subs: o período grátis terminou — as traduções IA precisam de plano pago")
check("linhas do ANALISE (uma por motivo, só nomes)", AiSubs.reportLines(), "legenda_motivo=addon mal configurado (chave/conta) addon=Outro IA\nlegenda_motivo=addon sem plano (teste grátis terminou) addon=Auto-Subs\n")
AiSubs.resetSession()
check("reiniciar a app limpa tudo", AiSubs.anyBroken, false)
check("  e o aviso volta a poder aparecer", AiSubs.takeWarning(), true)
AiSubs.resetSession()

print(fails == 0 ? "TUDO OK" : "\(fails) FALHAS")
exit(fails == 0 ? 0 : 1)
