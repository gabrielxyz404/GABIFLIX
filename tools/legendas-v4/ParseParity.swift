// Paridade da leitura da resposta do addon de legendas (B1), lado Swift: SubtitleSync.parseSearch (mac/Sources/SubSync.swift) sobre os mesmos casos do
// ParseParity.java (respostas reais da sonda em tools/legendas-v4/fixtures + variações da marca "m"); escreve o mesmo TSV.
// Uso: parseparity fixturesDir saida.tsv
import Foundation

func fnv(_ s: String) -> UInt64 {
    var h: UInt64 = 0xcbf29ce484222325
    for c in s.utf16 {
        h ^= UInt64(c & 0xFF); h = h &* 0x100000001b3
        h ^= UInt64(c >> 8); h = h &* 0x100000001b3
    }
    return h
}
func hx(_ v: UInt64) -> String { let s = String(v, radix: 16); return String(repeating: "0", count: max(0, 16 - s.count)) + s }
func b(_ v: Bool) -> String { return v ? "1" : "0" }

func line(_ name: String, _ json: String) -> String {
    let r = SubtitleSync.parseSearch(json.data(using: .utf8))
    var s = name + "\tflags=" + b(r.ok) + b(r.sawMatchField) + b(r.refsAssumed) + "/\(r.total)\tpt="
    for f in r.pt { s += hx(fnv(f.url)) + ":" + b(f.hashMatch) + ":" + f.lang + ":" + hx(fnv(f.rel)) + ";" }
    s += "\trefs="
    for f in r.refs { s += hx(fnv(f.url)) + ":" + b(f.hashMatch) + ":" + f.lang + ":" + hx(fnv(f.rel)) + ";" }
    return s
}

func variant(_ mark: String?, _ lang: String) -> String {
    return "{\"subtitles\":[{\"id\":\"1\",\"lang\":\"por\",\"url\":\"http://x/u1.srt\",\"m\":\"i\"},{\"id\":\"2\",\"lang\":\"" + lang + "\",\"url\":\"http://x/u2.srt\""
        + (mark == nil ? "" : ",\"m\":" + mark!) + ",\"subtitleFileName\":\"Filme.2020.1080p.WEB-DL.x264-GRP.srt\"},{\"id\":\"3\",\"lang\":\"eng\",\"url\":\"http://x/u3.srt\",\"m\":\"i\"}]}"
}

let args = CommandLine.arguments
let dir = args[1]
var out: [String] = []
let names = ((try? FileManager.default.contentsOfDirectory(atPath: dir)) ?? []).filter { $0.hasSuffix(".json") }.sorted()
for n in names {
    if n == "manifest.json" || n.hasPrefix("resumo") { continue }
    let t = (try? String(contentsOfFile: dir + "/" + n, encoding: .utf8)) ?? ""
    out.append(line("fx:" + n, t))
}
let marks: [String?] = ["\"h\"", "\"H\"", "\" h \"", "\"hash\"", "\"moviehash\"", "\"MovieHash\"", "\"f\"", "\"i\"", "\"t\"", "\"\"", "true", "1", "null", nil]
for lang in ["por", "pob", "eng", "spa"] {
    for i in 0..<marks.count { out.append(line("syn:" + lang + ":\(i)", variant(marks[i], lang))) }
}
out.append(line("syn:vazio", "{\"subtitles\":[]}"))
out.append(line("syn:semcampo", "{}"))
out.append(line("syn:lixo", "nao e json"))
out.sort { Array($0.utf8).lexicographicallyPrecedes(Array($1.utf8)) }
try! (out.joined(separator: "\n") + "\n").write(toFile: args[2], atomically: true, encoding: .utf8)
print("casos: \(out.count)")
