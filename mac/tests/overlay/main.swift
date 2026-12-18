import Foundation
import Cocoa

var fails = 0
func check<T: Equatable>(_ what: String, _ got: T, _ want: T) {
    if got == want { print("ok    \(what)") } else { print("FALHA \(what): obtido \(got), esperado \(want)"); fails += 1 }
}
func srt(_ rows: [(Int, Int, String)]) -> String {
    func t(_ ms: Int) -> String { String(format: "%02d:%02d:%02d,%03d", ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000) }
    return rows.enumerated().map { "\($0.offset + 1)\n\(t($0.element.0)) --> \(t($0.element.1))\n\($0.element.2)\n" }.joined(separator: "\n")
}

// (1) fala longa seguida de muitas curtas: antes sumia depois de 7 falas
var rows: [(Int, Int, String)] = [(1000, 31_000, "Canção que dura 30 s")]
for i in 0..<20 { rows.append((2000 + i * 1000, 2800 + i * 1000, "curta \(i)")) }
let c = OverlayCues.parse(srt(rows))
check("fala longa: aos 20 s (já 18 falas curtas depois dela) ainda aparece", c.at(20_500)?.hasPrefix("Canção que dura 30 s") ?? false, true)
check("fala longa: depois do fim some", c.at(32_000), nil)
check("fala longa + curta ao mesmo tempo: as duas, longa primeiro", c.at(5_100), "Canção que dura 30 s\ncurta 3")
check("antes da primeira: nada", c.at(500), nil)

// (2) fala repetida no mesmo instante aparece uma vez só
let d = OverlayCues.parse(srt([(1000, 4000, "Olá"), (1000, 4000, "Olá"), (2000, 4000, "Tudo bem?")]))
check("cópia colada não duplica", d.at(2500), "Olá\nTudo bem?")

// (3) comportamento de sempre: sobrepostas, vazio, tolerância
let e = OverlayCues.parse(srt([(1000, 3000, "A"), (2000, 5000, "B")]))
check("sobreposição curta: a nova substitui (a antiga não sobe)", e.at(2500), "B")
let e2 = OverlayCues.parse(srt([(1000, 21000, "Canção"), (5000, 8000, "Fala")]))
check("sobreposição longa: ficam as duas", e2.at(6000), "Canção\nFala")
check("só B", e.at(4000), "B")
check("tolerância adiantada", e.at(900, tolEarlyMs: 150), "A")
check("sem tolerância ainda nada", e.at(900), nil)
check("sem falas", OverlayCues.parse("").at(1000), nil)

// (4) tamanho da letra: mais escala, mais linhas para o mesmo texto e a mesma largura
let txt = "Quando a cidade dormia, ele atravessava a ponte devagar, a pensar em tudo o que tinha perdido e no pouco que ainda lhe restava"
func lines(_ k: CGFloat) -> Int {
    let size = max(SubtitleOverlayView.minSize, (810 * SubtitleOverlayView.sizeOfHeight * k).rounded())
    return SubtitleOverlayView.layout(txt, font: SubtitleOverlayView.font(size), maxW: 1440 * 0.88).count
}
let l = SubtitleOverlayView.sizeSteps.map { lines($0.1) }
print("linhas por tamanho:", l)
check("o tamanho Normal é o de sempre (escala 1)", SubtitleOverlayView.sizeSteps.first(where: { $0.0 == "Normal" })?.1, 1.0)
check("mais letra nunca dá menos linhas", zip(l, l.dropFirst()).allSatisfy { $0 <= $1 }, true)
check("a escala da vista guarda e pede redesenho", { () -> CGFloat in let v = SubtitleOverlayView(frame: .zero); v.sizeScale = 1.5; return v.sizeScale }(), 1.5)

print(fails == 0 ? "TUDO OK" : "\(fails) FALHAS")
exit(fails == 0 ? 0 : 1)
