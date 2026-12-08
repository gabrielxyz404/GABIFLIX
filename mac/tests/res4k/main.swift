import Foundation

var fails = 0
func check<T: Equatable>(_ what: String, _ got: T, _ want: T) {
    if got == want { print("ok    \(what): \(got)") } else { print("FALHA \(what): obtido \(got), esperado \(want)"); fails += 1 }
}

let path = CommandLine.arguments.count > 1 ? CommandLine.arguments[1] : "../tools/fontes-fixtures/res4k.json"
guard let data = FileManager.default.contents(atPath: path), let fx = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
    print("FALHA: não li \(path)"); exit(1)
}

for s in (fx["streams"] as? [[String: Any]]) ?? [] {
    let id = s["id"] as! String, name = s["name"] as! String, title = s["title"] as! String
    let file = (s["filename"] as? String) ?? "", size = (s["size"] as? NSNumber)?.int64Value ?? 0
    check("\(id) / upscaled", SourceRes.upscaled(name, title, file), s["upscaled"] as! Bool)
    check("\(id) / claims4k", SourceRes.claims4k(name, title), s["claims4k"] as! Bool)
    if let k = s["key"] as? String {
        let got = SourceRes.key(filename: file, title: title, sizeBytes: size)
        check("\(id) / chave", got, k)
        check("\(id) / chave sem endereços", got.contains("http") || got.contains("//"), false)
    }
}
for d in (fx["dims"] as? [[Any]]) ?? [] {
    let w = (d[0] as! NSNumber).intValue, h = (d[1] as! NSNumber).intValue
    check("imagem \(w)x\(h) não é 4K", SourceRes.isNot4k(width: w, height: h), (d[2] as! NSNumber).boolValue)
}
print(fails == 0 ? "TUDO OK" : "\(fails) FALHAS")
exit(fails == 0 ? 0 : 1)
