import Foundation

// Paridade com Java e JS: lê tools/idiomas/legendas-fixtures.json (argumento 1) e confere a normalização, a língua do sistema e o rank das legendas;
// confere também que cada <lang>.lproj/Localizable.strings (argumento 2: mac/Resources) tem as mesmas chaves e os mesmos {n}.
var falhas = 0
func eq<T: Equatable>(_ a: T, _ b: T, _ m: String) { if a != b { falhas += 1; print("FALHA \(m): obtido \(a), esperado \(b)") } }

let args = CommandLine.arguments
guard args.count >= 3, let data = FileManager.default.contents(atPath: args[1]),
      let j = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { print("uso: idioma-test fixtures.json Resources"); exit(2) }

let pref = j["preferidas"] as! [String: [String]]
for (ui, esperado) in pref { eq(IdiomaCore.legendasPreferidas(ui), esperado, "preferidas \(ui)") }
var n = 0
for c in j["casos"] as! [[Any]] {
    let ui = c[0] as! String, lang = c[1] as! String, r = c[2] as! Int
    eq(IdiomaCore.rank(ui, lang), r, "rank(\(ui), \(lang))"); n += 1
}
for c in j["sistema"] as! [[Any]] { eq(IdiomaCore.doSistema(c[0] as? String), c[1] as! String, "sistema \(c[0])") }
eq(IdiomaCore.formatar("a {0} b {1}", [1, "x"]), "a 1 b x", "formatar")
eq(IdiomaCore.nome("de"), "Deutsch", "nome de")

func lerStrings(_ p: String) -> [String: String]? { (NSDictionary(contentsOfFile: p) as? [String: String]) }
func marcas(_ s: String) -> [String] { var o: [String] = []; var i = s.startIndex
    while let a = s[i...].firstIndex(of: "{") { if let b = s[a...].firstIndex(of: "}") { o.append(String(s[a...b])); i = s.index(after: b) } else { break } }
    return o.sorted() }
var chaves: Set<String>? = nil
for l in ["en", "es", "fr", "de"] {
    guard let t = lerStrings("\(args[2])/\(l).lproj/Localizable.strings") else { falhas += 1; print("FALHA: não leu \(l).lproj"); continue }
    if chaves == nil { chaves = Set(t.keys) } else { eq(Set(t.keys), chaves!, "chaves \(l)") }
    for (k, v) in t { eq(marcas(v), marcas(k), "placeholders \(l): \(k.prefix(40))"); if v.isEmpty { falhas += 1; print("vazio \(l): \(k)") } }
}
print("idioma: \(n) casos de rank, \(chaves?.count ?? 0) textos por língua, \(falhas) falhas")
exit(falhas == 0 ? 0 : 1)
