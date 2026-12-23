import Foundation
var fails = 0
func ok(_ c: Bool, _ m: String) { print((c ? "ok   " : "FALHA ") + m); if !c { fails += 1 } }
let a = URL(string: "http://servico/a")!, f = URL(string: "http://cdn/f.mkv")!
let real = LinkCache.ask
var n = 0; let l = NSLock()
LinkCache.ask = { _ in l.lock(); n += 1; l.unlock(); Thread.sleep(forTimeInterval: 0.3); return f }
let g = DispatchGroup()
for _ in 0..<4 { DispatchQueue.global().async(group: g) { ok(LinkCache.resolve(a) == f, "destino partilhado") } }
g.wait()
ok(n == 1, "uma só pergunta para 4 pedidos (\(n))")
ok(LinkCache.known(a) == f, "fica sabido")
LinkCache.drop(a); ok(LinkCache.known(a) == nil, "drop esquece")
LinkCache.ask = { _ in nil }
ok(LinkCache.resolve(a) == a && LinkCache.known(a) == nil, "falhou: link original e nada guardado")
let file = URL(fileURLWithPath: "/tmp/x.mkv"); ok(LinkCache.resolve(file) == file, "ficheiro local intacto")
// rede a sério: o serviço de prova redireciona ao fim de 300 ms
LinkCache.ask = real
let b = CommandLine.arguments[1]
ok(LinkCache.resolve(URL(string: b + "/r/300/f.mkv")!).path == "/f/f.mkv", "segue só o redirecionamento")
ok(LinkCache.resolve(URL(string: b + "/f/f.mkv")!).path == "/f/f.mkv", "sem redirecionamento: o mesmo link")
exit(fails == 0 ? 0 : 1)
