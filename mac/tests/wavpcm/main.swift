import Foundation
var falhas = 0
func check(_ n: String, _ ok: Bool) { print((ok ? "ok    " : "FALHA ") + n); if !ok { falhas += 1 } }
func le(_ v: Int, _ n: Int) -> [UInt8] { return (0..<n).map { UInt8((v >> (8 * $0)) & 0xff) } }
func wav(_ rate: Int, _ s: [Int16], _ size: Int) -> Data {
    var b = Array("RIFF".utf8) + le(0, 4) + Array("WAVEfmt ".utf8) + le(16, 4) + le(1, 2) + le(1, 2) + le(rate, 4) + le(rate * 2, 4) + le(2, 2) + le(16, 2) + Array("data".utf8) + le(size, 4)
    b.reserveCapacity(b.count + s.count * 2)
    for v in s { let u = UInt16(bitPattern: v); b.append(UInt8(u & 0xff)); b.append(UInt8(u >> 8)) }
    return Data(b)
}
let secs = 10
var s = [Int16](repeating: 0, count: 48000 * secs)
for k in 0..<secs { for i in 0..<480 { s[k * 48000 + i] = Int16(16000 * sin(2 * Double.pi * 1000 * Double(i) / 48000)) } }
for size in [s.count * 2, 0, 0xffffffff] {
    let r = AudioWavPcm.parse(wav(48000, s, size))
    check("duração certa (tamanho no cabeçalho \(size))", r.count == 16000 * secs)
    var bad = 0
    for k in 0..<secs {
        let at = (max(0, k * 16000 - 200)..<(k * 16000 + 400)).first { abs(Int(r[$0])) > 4000 } ?? -9999
        if abs(at - k * 16000) > 8 { bad += 1 }
    }
    check("cliques no segundo certo", bad == 0)
}
func amp(_ f: Double) -> Double {
    let t = (0..<48000).map { Int16(10000 * sin(2 * Double.pi * f * Double($0) / 48000)) }
    let r = AudioWavPcm.parse(wav(48000, t, 96000)).dropFirst(1000).dropLast(1000)
    return (2 * r.reduce(0.0) { $0 + Double($1) * Double($1) } / Double(r.count)).squareRoot()
}
check("1 kHz sem perda", abs(amp(1000) - 10000) < 150)
check("11 kHz filtrado", amp(11000) < 200)
check("16 kHz fica igual", AudioWavPcm.parse(wav(16000, [1, -2, 3], 6)) == [1, -2, 3])
check("vazio e cortado", AudioWavPcm.parse(Data()).isEmpty && AudioWavPcm.parse(Data([0x52, 0x49])).isEmpty && AudioWavPcm.parse(wav(48000, [], 0)).isEmpty && AudioWavPcm.parse(wav(48000, [5], 2)).count == 1)
exit(falhas == 0 ? 0 : 1)
