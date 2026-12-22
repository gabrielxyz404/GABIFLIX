// Lê o WAV da captura (mono, s16) e devolve sempre 16 kHz. Gémeo de android/.../audiosync/WavPcm.java.
//
// Porquê 48 kHz no ficheiro: o libVLC converte a frequência bloco a bloco e arredonda cada bloco para baixo. Um bloco de TrueHD tem 40 amostras: a 16 kHz são 13,33 e
// saem menos (medido no VLC 3: -2,5 % do tempo; nos relatórios do Mac vinham só 13 % do áudio pedido). A 48 kHz o libVLC não converte nada nessas fontes; a passagem a
// 16 kHz (3:1, com filtro) faz-se aqui, sobre o áudio seguido.
import Foundation

enum AudioWavPcm {
    /// a frequência pedida ao libVLC e os bytes por segundo do ficheiro (mono, 16 bits)
    static let fileRate = 48000
    static let fileBytesPerS = 96000
    private static let half = 24
    private static let taps = 49

    /// passa-baixo (sinc com janela de Hamming) cortado a 7,2 kHz, com ganho 1
    private static let fir: [Float] = {
        let fc = 7200.0 / Double(fileRate)
        var h = [Double](repeating: 0, count: taps)
        var sum = 0.0
        for i in 0..<taps {
            let k = Double(i - half)
            let s = i == half ? 2 * fc : sin(2 * Double.pi * fc * k) / (Double.pi * k)
            h[i] = s * (0.54 + 0.46 * cos(Double.pi * k / Double(half)))
            sum += h[i]
        }
        return h.map { Float($0 / sum) }
    }()

    static func read(_ url: URL) -> [Int16] {
        guard let d = try? Data(contentsOf: url, options: .mappedIfSafe) else { return [] }
        return parse(d)
    }

    static func parse(_ d: Data) -> [Int16] {
        return d.withUnsafeBytes { (b: UnsafeRawBufferPointer) -> [Int16] in
            func le32(_ p: Int) -> Int { return Int(b[p]) | Int(b[p + 1]) << 8 | Int(b[p + 2]) << 16 | Int(b[p + 3]) << 24 }
            var p = 12
            var rate = 16000
            while p + 8 <= b.count {
                let sz = le32(p + 4)
                let isData = b[p] == 0x64 && b[p + 1] == 0x61 && b[p + 2] == 0x74 && b[p + 3] == 0x61
                let isFmt = b[p] == 0x66 && b[p + 1] == 0x6d && b[p + 2] == 0x74
                p += 8
                if isData {
                    let avail = (b.count - p) / 2
                    let n = (sz == 0 || sz > b.count) ? avail : min(avail, sz / 2)   // 0 ou enorme = o ficheiro não foi fechado
                    var s = [Int16](repeating: 0, count: n)
                    for i in 0..<n { s[i] = Int16(bitPattern: UInt16(b[p + 2 * i]) | UInt16(b[p + 2 * i + 1]) << 8) }
                    return rate == fileRate ? decimate(s) : s
                }
                if isFmt && sz >= 16 && p + 8 <= b.count { rate = le32(p + 4) }
                p += sz + (sz & 1)
            }
            return []
        }
    }

    /// 3:1 com o filtro centrado: a amostra k da saída cai exatamente em cima da amostra 3k da entrada (sem atraso)
    static func decimate(_ x: [Int16]) -> [Int16] {
        let n = x.count
        if n == 0 { return [] }
        let m = (n + 2) / 3
        var out = [Int16](repeating: 0, count: m)
        x.withUnsafeBufferPointer { xp in
            fir.withUnsafeBufferPointer { h in
                for k in 0..<m {
                    let c = 3 * k
                    var a: Float = 0
                    let lo = max(0, half - c), hi = min(taps, n - c + half)
                    var i = lo
                    while i < hi { a += h[i] * Float(xp[c - half + i]); i += 1 }
                    out[k] = Int16(max(-32768, min(32767, a.rounded())))
                }
            }
        }
        return out
    }
}
