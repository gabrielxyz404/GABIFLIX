import Foundation

var fails = 0
func check<T: Equatable>(_ what: String, _ got: T, _ want: T) {
    if got == want { print("ok    \(what): \(got)") } else { print("FALHA \(what): obtido \(got), esperado \(want)"); fails += 1 }
}
let LEN: Int64 = 7_200_000

// três toques = um só salto de +30 s
do {
    var c = SeekCoalescer()
    check("1.º toque mostra já", c.tap(10_000, now: 0, playerTime: 100_000, length: LEN), 110_000)
    check("2.º toque", c.tap(10_000, now: 100, playerTime: 100_000, length: LEN), 120_000)
    check("3.º toque", c.tap(10_000, now: 200, playerTime: 100_000, length: LEN), 130_000)
    check("janela conta do último toque (400)", c.due(now: 400), false)
    check("janela acabou (500)", c.due(now: 500), true)
    check("um só seek de +30 s", c.commit(), 130_000)
    check("nada mais por enviar", c.commit(), -1)
}
do {
    var c = SeekCoalescer()
    _ = c.tap(10_000, now: 1000, playerTime: 50_000, length: LEN)
    check("antes dos 150 ms", c.due(now: 1149), false)
    check("aos 150 ms (toque isolado)", c.due(now: 1150), true)
    check("a barra fica retida", c.holdsUi(now: 1010), true)
    check("destino mostrado", c.shownTarget(now: 1010), 60_000)
}
do {
    var c = SeekCoalescer()
    check("recuar não passa de 0", c.tap(-10_000, now: 0, playerTime: 4_000, length: LEN), 0)
    _ = c.commit()
    check("avançar não passa do fim", c.tap(10_000, now: 10, playerTime: LEN - 3000, length: LEN), LEN - 1000)
}
// depois de enviar, os toques seguintes partem do destino e não do tempo velho do player
do {
    var c = SeekCoalescer()
    _ = c.tap(10_000, now: 0, playerTime: 100_000, length: LEN)
    let t = c.commit()
    check("o seek segue", c.started(from: 100_000, target: t, now: 300, playing: true), true)
    check("2.º toque parte do destino", c.tap(10_000, now: 700, playerTime: 100_400, length: LEN), 120_000)
}
// chegada
do {
    var c = SeekCoalescer()
    _ = c.started(from: 100_000, target: 110_000, now: 0, playing: true)
    check("tempo velho não conta", c.onTime(100_300, now: 300), false)
    check("barra retida", c.holdsUi(now: 300), true)
    check("chegou", c.onTime(110_100, now: 900), true)
    check("barra solta", c.holdsUi(now: 900), false)
    check("já não voa", c.flying, false)
}
do {
    var c = SeekCoalescer()
    _ = c.started(from: 100_000, target: 110_000, now: 0, playing: true)
    check("seek rápido aterra numa chave antes do destino", c.onTime(106_000, now: 800), true)
}
do {
    var c = SeekCoalescer()
    _ = c.started(from: 100_000, target: 110_000, now: 0, playing: true)
    check("aterrou fora da trajetória velha", c.onTime(103_500, now: 500), true)
}
do {
    var c = SeekCoalescer()
    _ = c.started(from: 100_000, target: 110_000, now: 0, playing: true)
    check("tempo velho 1", c.onTime(100_000, now: 100), false)
    check("tempo velho 2", c.onTime(100_450, now: 450), false)
    check("tempo velho 3", c.onTime(101_200, now: 1200), false)
}
do {
    var c = SeekCoalescer()
    _ = c.started(from: 100_000, target: 70_000, now: 0, playing: false)
    check("pausado: o tempo velho não se mexe", c.onTime(100_000, now: 2000), false)
    check("pausado: chegou", c.onTime(70_020, now: 2500), true)
}
// indicador
do {
    var c = SeekCoalescer()
    _ = c.started(from: 0, target: 60_000, now: 1000, playing: true)
    check("indicador antes dos 400 ms", c.spinnerWanted(now: 1399), false)
    check("indicador aos 400 ms", c.spinnerWanted(now: 1400), true)
    check("chegou", c.onTime(60_100, now: 1500), true)
    check("indicador some", c.spinnerWanted(now: 1600), false)
}
do {
    var c = SeekCoalescer()
    _ = c.started(from: 0, target: 60_000, now: 0, playing: true)
    check("retido até 10 s", c.holdsUi(now: 9999), true)
    check("larga aos 10 s", c.holdsUi(now: 10_000), false)
    check("sem indicador aos 10 s", c.spinnerWanted(now: 10_000), false)
    check("a próxima leitura fecha o voo", c.onTime(1000, now: 10_001), true)
}
do {
    var c = SeekCoalescer()
    check("1.º", c.started(from: 0, target: 60_000, now: 0, playing: true), true)
    check("mesmo destino não se repete", c.started(from: 100, target: 60_000, now: 200, playing: true), false)
    check("destino novo segue", c.started(from: 100, target: 70_000, now: 300, playing: true), true)
}
do {
    var c = SeekCoalescer()
    _ = c.started(from: 100_000, target: 100_800, now: 0, playing: true)
    check("salto pequeno não espera", c.onTime(100_200, now: 100), true)
}
do {
    var c = SeekCoalescer()
    _ = c.tap(10_000, now: 0, playerTime: 1000, length: LEN)
    _ = c.started(from: 1000, target: 11_000, now: 0, playing: true)
    c.cancel()
    check("cancelar limpa", c.holdsUi(now: 10), false)
    check("cancelar limpa o destino", c.shownTarget(now: 10), -1)
}
print(fails == 0 ? "TUDO OK" : "FALHAS: \(fails)")
exit(fails == 0 ? 0 : 1)
