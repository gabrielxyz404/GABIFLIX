// Teste da limpeza dos relatórios (ReportSanitizer): os mesmos casos que o teste Java (tools/relatorios/sanitizar-casos.tsv) + propriedades.
import Foundation

var failures = 0
func check(_ ok: Bool, _ msg: String) { if !ok { failures += 1; print("FALHOU: \(msg)") } }

let path = CommandLine.arguments.count > 1 ? CommandLine.arguments[1] : "../tools/relatorios/sanitizar-casos.tsv"
guard let raw = try? String(contentsOfFile: path, encoding: .utf8) else { print("FALHOU: não li \(path)"); exit(1) }
var n = 0
for line in raw.components(separatedBy: "\n") where !line.isEmpty && !line.hasPrefix("#") {
    let p = line.components(separatedBy: "\t")
    if p.count < 2 { check(false, "linha sem tabulação: \(line)"); continue }
    let got = ReportSanitizer.clean(p[0])
    check(got == p[1], "caso: \(p[0])\n   esperado: \(p[1])\n   veio:     \(got)")
    check(ReportSanitizer.clean(got) == got, "não idempotente: \(p[0])")
    n += 1
}
check(n >= 15, "poucos casos: \(n)")

// o que o relatório ANALISE do Mac manda: nenhum segredo sobrevive, o resto fica
let rd = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789ABCDEFGHIJKLMNOP"
let body = "origem=auto tentativa=1\nresultado=ok\nmotivo=https://real-debrid.com/d/\(rd)?apikey=\(rd)\nlegenda=/Users/gabi/Movies/Filme.mkv\nescala=1.042710 z=7.3\n"
let out = ReportSanitizer.clean(body)
check(!out.contains(rd) && !out.contains("gabi") && !out.contains("real-debrid") && !out.contains("Filme"), "segredo ficou: \(out)")
check(out.contains("escala=1.042710 z=7.3") && out.contains("resultado=ok"), "perdeu texto útil: \(out)")
check(ReportSanitizer.clean("") == "", "vazio")

if failures == 0 { print("OK: \(n) casos + propriedades"); exit(0) }
print("\(failures) falha(s)"); exit(1)
