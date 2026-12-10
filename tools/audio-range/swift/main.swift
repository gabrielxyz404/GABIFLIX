// CLI de teste do porte Swift: main <ficheiro> <t0_s> <dur_s> <saida-prefixo>  -> escreve <prefixo>-<t0>.mkv e imprime MINI como o ArTest (--keep)
import Foundation
let a = CommandLine.arguments
if a.count < 5 { print("uso: main ficheiro t0 dur prefixo"); exit(2) }
do {
    let src = try ARFileSource(path: a[1])
    let h = try AudioOnlyRange.open(src)
    let t0 = Int(Double(a[2])!), dur = Int(Double(a[3])!)
    let r = try h.extract(t0Ms: t0 * 1000, t1Ms: (t0 + dur) * 1000, out: "\(a[4])-\(t0).mkv")
    print(String(format: "MINI t0=%d baseUs=%d baseUsF=%.3f endUs=%.3f pkts=%d", t0, r.baseUs, r.baseUsF, r.endUs, r.packets))
} catch { print("ERRO \(error)"); exit(1) }
