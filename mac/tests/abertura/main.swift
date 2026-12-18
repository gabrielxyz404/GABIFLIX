import Foundation

// gerador determinista (o mesmo em todas as máquinas)
struct Rng { var s: UInt64; mutating func next() -> Double { s = s &* 6364136223846793005 &+ 1442695040888963407; return Double(s >> 11) / Double(1 << 53) }
    mutating func gauss() -> Double { let u = max(next(), 1e-12), v = next(); return sqrt(-2 * log(u)) * cos(2 * Double.pi * v) } }

func noise(_ n: Int, _ seed: UInt64) -> [Double] { var r = Rng(s: seed); return (0..<n).map { r.gauss() * 3000 * (0.5 + 0.5 * sin(Double($0) / 3000)) } }
func music(_ n: Int, _ seed: UInt64, _ gain: Double) -> [Double] {
    var r = Rng(s: seed); var f1 = 0.0, f2 = 0.0
    var drum = [Double](repeating: 0, count: 6400); for i in 0..<1600 { drum[i] = r.gauss() * exp(-Double(i) / 300) }
    var out = [Double](); out.reserveCapacity(n)
    for i in 0..<n {
        if i % 6400 == 0 { f1 = 200 + Double(Int(r.next() * 800)); f2 = f1 * (1.2 + r.next()) }
        let t = Double(i) / 16000; var v = 0.0
        for h in 1...5 { v += (0.3 * sin(2 * .pi * f1 * Double(h) * t) + 0.2 * sin(2 * .pi * f2 * Double(h) * t)) / Double(h) }
        out.append((v * 0.5 + 0.15 * drum[i % 6400]) * 20000 * gain)
    }
    return out
}
func episode(cold: Double, total: Double, seed: UInt64, gain: Double) -> [Int16] {
    let c = Int(cold * 16000), introN = 40 * 16000
    let s = noise(c, seed * 100) + music(introN, 42, gain) + noise(Int(total * 16000) - c - introN, seed * 100 + 1)
    var r = Rng(s: seed + 7)
    return s.map { Int16(max(-32767, min(32767, $0 + r.gauss() * 300))) }
}

var fails = 0
func check(_ ok: Bool, _ what: String) { print((ok ? "OK    " : "FALHA ") + what); if !ok { fails += 1 } }

let e1 = episode(cold: 95.037, total: 240, seed: 1, gain: 1), e2 = episode(cold: 20.061, total: 240, seed: 2, gain: 0.7)
let p1 = IntroFinder.print(e1)
let m = IntroFinder.common(p1, IntroFinder.print(e2), minFrames: IntroFinder.minIntroFrames)
print("medido: \(m.map { "\($0)" } ?? "nada")")
check(m != nil && abs(m!.aStartS - 95) < 1.5 && abs(m!.aEndS - 135) < 1.5 && abs(m!.bStartS - 20) < 1.5, "abertura comum em sítios diferentes")
if let m = m {
    let intro = IntroFinder.decode(IntroFinder.encode(IntroFinder.slice(p1, from: m.aStart, len: m.len)))
    let m3 = IntroFinder.common(IntroFinder.print(episode(cold: 0, total: 200, seed: 3, gain: 0.8)), intro, minFrames: IntroFinder.minIntroFrames)
    check(m3 != nil && abs(m3!.aStartS) < 1.5 && abs(m3!.aEndS - 40) < 1.5, "abertura guardada achada num terceiro episódio")
}
let a = noise(240 * 16000, 11).map { Int16(max(-32767, min(32767, $0))) }, b = noise(240 * 16000, 12).map { Int16(max(-32767, min(32767, $0))) }
check(IntroFinder.common(IntroFinder.print(a), IntroFinder.print(b), minFrames: IntroFinder.minIntroFrames) == nil, "episódios sem abertura comum: nada")
exit(fails == 0 ? 0 : 1)
