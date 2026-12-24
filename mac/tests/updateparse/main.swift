import Foundation

var fails = 0
func check<T: Equatable>(_ what: String, _ got: T, _ want: T) {
    if got == want { print("ok    \(what): \(got)") } else { print("FALHA \(what): obtido \(got), esperado \(want)"); fails += 1 }
}

// (a) release antiga
let oldName = "FramePlay para Mac"
let oldBody = "Versão 1.0.45 — Mac com chip Apple (M1, M2, M3, M4…), macOS 11 ou mais novo.\nInstalar: ..."
let a = UpdateParse.parse(name: oldName, body: oldBody)
check("antigo: build", a.build, 45)
check("antigo: marketing", a.marketing ?? "", "1.0.45")

// (b) release nova (o corpo que o mac.yml publica, com o run 46)
let newName = "FramePlay para Mac"
let newBody = "Versão 2.1 — Mac com chip Apple (M1, M2, M3, M4…), macOS 11 ou mais novo.\n<!-- build 1.0.46 -->\nInstalar: ..."
let b = UpdateParse.parse(name: newName, body: newBody)
check("novo: build", b.build, 46)
check("novo: marketing", b.marketing ?? "", "2.1")

// (c) o regex ANTIGO exacto (main.swift até 1.0.45) sobre name+" "+body da release nova
let text = "\(newName) \(newBody)"
let re = try! NSRegularExpression(pattern: "1\\.0\\.(\\d+)")
let m = re.firstMatch(in: text, range: NSRange(location: 0, length: (text as NSString).length))!
check("regex antigo sobre release nova", Int((text as NSString).substring(with: m.range(at: 1))) ?? -1, 46)

// (d) vários dígitos; sem marcador não há build
check("build 123", UpdateParse.parse(name: newName, body: "Versão 2.1 — x\n<!-- build 1.0.123 -->").build, 123)
check("sem marcador", UpdateParse.parse(name: newName, body: "Versão 2.1 — x").build, -1)

// (e) a versão mostrada NÃO sobe sozinha: mesma versão 2.6 e build maior -> oferece a atualização e mostra "2.6"
func offered(_ body: String, installedBuild: Int, installedVersion: String) -> String? {
    let p = UpdateParse.parse(name: newName, body: body)
    guard p.build > installedBuild else { return nil }
    return UpdateParse.offerSentence(marketing: p.marketing, installed: installedVersion)
}
let b26 = "Versão 2.6 — Mac com chip Apple (M1, M2, M3, M4…), macOS 11 ou mais novo.\n<!-- build 1.0.301 -->\nInstalar: ..."
let p26 = UpdateParse.parse(name: newName, body: b26)
check("2.6: build", p26.build, 301)
check("2.6: marketing", p26.marketing ?? "", "2.6")
check("2.6 -> 2.6 build maior: oferece, sem número", offered(b26, installedBuild: 300, installedVersion: "2.6") ?? "NADA", "Está disponível uma nova atualização.")
check("2.6 -> 2.6 mesmo build: nada", offered(b26, installedBuild: 301, installedVersion: "2.6") ?? "NADA", "NADA")

// (f) futuro "1.0": build maior continua a oferecer e mostra "1.0"; "Versão 1.0" não é o formato antigo "1.0.N"
let b10 = "Versão 1.0 — Mac com chip Apple (M1, M2, M3, M4…), macOS 11 ou mais novo.\n<!-- build 1.0.302 -->\nInstalar: ..."
let p10 = UpdateParse.parse(name: newName, body: b10)
check("1.0: build", p10.build, 302)
check("1.0: marketing", p10.marketing ?? "", "1.0")
check("2.6 -> 1.0 build maior: oferece e mostra 1.0", offered(b10, installedBuild: 301, installedVersion: "2.6") ?? "NADA", "Está disponível a versão 1.0.")
check("1.0 -> 1.0 build maior: oferece, sem número", offered(b10, installedBuild: 301, installedVersion: "1.0") ?? "NADA", "Está disponível uma nova atualização.")
check("1.0 sem marcador não tem build", UpdateParse.parse(name: newName, body: "Versão 1.0 — x").build, -1)
check("1.0 sem marcador: marketing", UpdateParse.parse(name: newName, body: "Versão 1.0 — x").marketing ?? "", "1.0")
check("marcador manda sobre o 1.0.N do texto", UpdateParse.parse(name: newName, body: "Versão 1.0.9 — x\n<!-- build 1.0.77 -->").build, 77)
// o regex ANTIGO exacto dos Macs ≤ 1.0.45 sobre a release "1.0" também acha o build
let text10 = "\(newName) \(b10)"
let m10 = re.firstMatch(in: text10, range: NSRange(location: 0, length: (text10 as NSString).length))!
check("regex antigo sobre release 1.0", Int((text10 as NSString).substring(with: m10.range(at: 1))) ?? -1, 302)
check("frase sem versão", UpdateParse.offerSentence(marketing: nil, installed: "2.6"), "Está disponível uma nova atualização.")

// novidades do aviso da página
let nb = "x\n<!-- novidades\npt: Uma\npt: Duas\nen: One\n-->\ny"
check("novidades pt", UpdateParse.notes(body: nb, lang: "pt").joined(separator: "|"), "Uma|Duas")
check("novidades de sem texto usa o inglês", UpdateParse.notes(body: nb, lang: "de").joined(separator: "|"), "One")
check("sem bloco: nada", UpdateParse.notes(body: "Versão 2.6", lang: "pt").count, 0)

exit(fails == 0 ? 0 : 1)
