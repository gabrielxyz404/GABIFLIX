// Redução do áudio capturado para o canal de diálogo (modo "diálogo" da captura; desligado por omissão). Porte 1:1 de DialogReduce.java
// (android/.../audiosync): mesma lógica, mesmos nomes de parâmetros, mesma ordem das contas (o resultado tem de coincidir com o do Java).
//  - 1 canal: igual; 3+ canais com central: fica com o C (menos centerLR de (L+R)/2), ou, se o C estiver mudo em relação a L/R, a extração de centro;
//  - 2 canais (ou 3+ sem central): extração de centro (stereoMode: 0 média, 1 porta de banda larga, 2 bandas).
import Foundation

struct DialogParams {
    var centerLR = 0.0
    var silentCenterDb = -20.0
    var stereoMode = 0   // extração de centro estéreo medida e dispensada: por omissão a média (L+R)/2 = o mono de hoje
    var timeAlpha = 0.7
    var freqSpan = 2
    var power = 2.0
    // stereoMS (média/diferença por bin, com rejeição tonal estável)
    var msLowHz = 220.0, msHighHz = 3800.0, msSide = 0.8, msTonal = 0.75, msFloor = 0.15, msEma = 0.9
    var msHist = 25
}

struct DialogFmt {
    var ok = false
    var tag = 0, channels = 0, rate = 0, bits = 0, mask = 0
    var dataOff = 0, dataBytes = 0
    var frames: Int { return channels > 0 && bits == 16 ? dataBytes / (2 * channels) : 0 }
}

enum DialogReduce {
    static let stereoMid = 0, stereoGate = 1, stereoBands = 2, stereoMS = 3

    // ------------------------------------------------------------------ cabeçalho do WAV
    private static func u16(_ b: [UInt8], _ i: Int) -> Int { return Int(b[i]) | Int(b[i + 1]) << 8 }
    private static func u32(_ b: [UInt8], _ i: Int) -> Int { return Int(b[i]) | Int(b[i + 1]) << 8 | Int(b[i + 2]) << 16 | Int(b[i + 3]) << 24 }

    static func parse(_ b: [UInt8], _ len: Int, _ fileLen: Int) -> DialogFmt {
        var f = DialogFmt()
        var p = 12
        if len < 20 || b[0] != 0x52 || b[1] != 0x49 || b[2] != 0x46 || b[3] != 0x46 { return f }
        var haveFmt = false
        while p + 8 <= len {
            let sz = u32(b, p + 4)
            let isFmt = b[p] == 0x66 && b[p + 1] == 0x6d && b[p + 2] == 0x74 && b[p + 3] == 0x20
            let isData = b[p] == 0x64 && b[p + 1] == 0x61 && b[p + 2] == 0x74 && b[p + 3] == 0x61
            let q = p + 8
            if isFmt && q + 16 <= len {
                f.tag = u16(b, q)
                f.channels = u16(b, q + 2)
                f.rate = u32(b, q + 4)
                f.bits = u16(b, q + 14)
                if f.tag == 0xFFFE && sz >= 40 && q + 28 <= len {
                    f.mask = u32(b, q + 20)
                    f.tag = u16(b, q + 24)
                }
                haveFmt = true
            } else if isData {
                f.dataOff = q
                let avail = max(0, fileLen - q)
                f.dataBytes = (sz == 0 || sz > avail) ? avail : sz
                f.ok = haveFmt && f.tag == 1 && f.bits == 16 && f.channels >= 1
                return f
            }
            p = q + sz + (sz & 1)
        }
        return f
    }

    private static func maskOk(_ channels: Int, _ mask: Int) -> Bool { return mask != 0 && mask.nonzeroBitCount == channels }

    /** ver DialogReduce.indexOf (Java): máscara coerente = ordem WAVE; sem ela, a ordem do libVLC 3 (L R RL RR C LFE); 7 e 8 canais sem máscara coerente: nenhum índice */
    static func indexOf(_ channels: Int, _ mask: Int, _ bit: Int) -> Int {
        if !maskOk(channels, mask) {
            if channels == 2 { return bit == 0 ? 0 : bit == 1 ? 1 : -1 }
            switch channels {
            case 3: return bit == 0 ? 0 : bit == 1 ? 1 : bit == 2 ? 2 : -1
            case 4: return bit == 0 ? 0 : bit == 1 ? 1 : (bit == 4 || bit == 9) ? 2 : (bit == 5 || bit == 10) ? 3 : -1
            case 5, 6:
                switch bit {
                case 0: return 0
                case 1: return 1
                case 4, 9: return 2
                case 5, 10: return 3
                case 2: return 4
                case 3: return channels == 6 ? 5 : -1
                default: return -1
                }
            default: return -1
            }
        }
        if (mask & (1 << bit)) == 0 { return -1 }
        return (mask & ((1 << bit) - 1)).nonzeroBitCount
    }
    static func centerIndex(_ channels: Int, _ mask: Int) -> Int { return indexOf(channels, mask, 2) }
    static func leftIndex(_ channels: Int, _ mask: Int) -> Int { return indexOf(channels, mask, 0) }
    static func rightIndex(_ channels: Int, _ mask: Int) -> Int { return indexOf(channels, mask, 1) }

    static func clip(_ v: Double) -> Int16 {
        let r = v.rounded(.toNearestOrAwayFromZero)   // Math.round do Java arredonda .5 para cima; para o áudio a diferença é de 1 LSB em casos raros (ver paridade)
        return Int16(r > 32767 ? 32767 : r < -32768 ? -32768 : r)
    }

    /** Math.round do Java: floor(v + 0,5) */
    static func jround(_ v: Double) -> Double { return (v + 0.5).rounded(.down) }
    static func clipJ(_ v: Double) -> Int16 {
        let r = jround(v)
        return Int16(r > 32767 ? 32767 : r < -32768 ? -32768 : r)
    }

    static func silent(_ ec: Double, _ em: Double, _ P: DialogParams) -> Bool {
        if em <= 0 { return false }
        if ec <= 0 { return true }
        return 10.0 * log10(ec / em) < P.silentCenterDb
    }

    // ------------------------------------------------------------------ redução em memória
    static func reduce(_ x: [Int16], _ channels: Int, _ mask: Int, _ P: DialogParams) -> [Int16] {
        if channels <= 1 { return x }
        let n = x.count / channels
        let ci = centerIndex(channels, mask), li = leftIndex(channels, mask), ri = rightIndex(channels, mask)
        if ci >= 0 {
            var sil = false
            if li >= 0 && ri >= 0 {
                var ec = 0.0, em = 0.0
                for i in 0..<n {
                    let c = Double(x[i * channels + ci]), m = 0.5 * Double(Int(x[i * channels + li]) + Int(x[i * channels + ri]))
                    ec += c * c; em += m * m
                }
                sil = silent(ec, em, P)
            }
            if !sil {
                var o = [Int16](repeating: 0, count: n)
                let k = li >= 0 && ri >= 0 ? P.centerLR : 0.0
                for i in 0..<n {
                    var v = Double(x[i * channels + ci])
                    if k != 0 { v -= k * 0.5 * Double(Int(x[i * channels + li]) + Int(x[i * channels + ri])) }
                    o[i] = clipJ(v)
                }
                return o
            }
        }
        if li >= 0 && ri >= 0 {
            var l = [Int16](repeating: 0, count: n), r = [Int16](repeating: 0, count: n)
            for i in 0..<n { l[i] = x[i * channels + li]; r[i] = x[i * channels + ri] }
            return stereo(l, r, n, P)
        }
        var o = [Int16](repeating: 0, count: n)
        for i in 0..<n {
            var s = 0
            for c in 0..<channels { s += Int(x[i * channels + c]) }
            o[i] = Int16(truncatingIfNeeded: s / channels)
        }
        return o
    }

    static func stereo(_ l: [Int16], _ r: [Int16], _ n: Int, _ P: DialogParams) -> [Int16] {
        var o = [Int16](repeating: 0, count: n)
        if P.stereoMode == stereoMid {
            for i in 0..<n { o[i] = clipJ(0.5 * Double(Int(l[i]) + Int(r[i]))) }
            return o
        }
        let sc = StereoCenter(P)
        var w = 0
        let sink: ([Int16], Int) -> Void = { a, m in
            let c = min(m, n - w)
            if c > 0 { for i in 0..<c { o[w + i] = a[i] }; w += c }
        }
        sc.push(l, r, n, sink)
        sc.finish(n, sink)
        return o
    }

    // ------------------------------------------------------------------ extração de centro (em fluxo)
    final class StereoCenter {
        static let N = 512, H = 256, BINS = 257
        private let P: DialogParams
        private let fft = AudioFft(512)
        private var win = [Double](repeating: 0, count: 512)
        private var inL = [Double](repeating: 0, count: 512), inR = [Double](repeating: 0, count: 512), acc = [Double](repeating: 0, count: 512)
        private var re = [Double](repeating: 0, count: 512), im = [Double](repeating: 0, count: 512)
        private var num = [Double](repeating: 0, count: 257), den = [Double](repeating: 0, count: 257)
        private var lr = [Double](repeating: 0, count: 257), li = [Double](repeating: 0, count: 257)
        private var rr = [Double](repeating: 0, count: 257), ri = [Double](repeating: 0, count: 257)
        private var gNum = 0.0, gDen = 0.0
        private var hist = [[Double]](), base = [Double]()
        private var histN = 0, histPos = 0
        private var have = 0
        private var frames = 0
        private(set) var emitted = 0
        private var outBuf = [Int16](repeating: 0, count: 256)

        init(_ P: DialogParams) {
            self.P = P
            for i in 0..<StereoCenter.N { win[i] = sin(Double.pi * (Double(i) + 0.5) / Double(StereoCenter.N)) }
        }

        func push(_ l: [Int16], _ r: [Int16], _ n: Int, _ sink: ([Int16], Int) -> Void) {
            var i = 0
            let H = StereoCenter.H
            while i < n {
                let take = min(H - have, n - i)
                for j in 0..<take { inL[H + have + j] = Double(l[i + j]); inR[H + have + j] = Double(r[i + j]) }
                have += take
                i += take
                if have == H { frame(sink); have = 0 }
            }
        }

        func finish(_ total: Int, _ sink: ([Int16], Int) -> Void) {
            let z = [Int16](repeating: 0, count: StereoCenter.H)
            while emitted < total { push(z, z, StereoCenter.H, sink) }
        }

        private func frame(_ sink: ([Int16], Int) -> Void) {
            let N = StereoCenter.N, H = StereoCenter.H, bins = StereoCenter.BINS
            if P.stereoMode == DialogReduce.stereoMS {
                for i in 0..<N { re[i] = inL[i] * win[i]; im[i] = inR[i] * win[i] }
                fft.transform(&re, &im, false)
                if hist.isEmpty { hist = [[Double]](repeating: [Double](repeating: 0, count: bins), count: P.msHist); base = [Double](repeating: 0, count: bins) }
                let kLo = Int((P.msLowHz * Double(N) / 16000.0).rounded(.up)), kHi = Int((P.msHighHz * Double(N) / 16000.0).rounded(.down))
                var mre = [Double](repeating: 0, count: bins), mim = [Double](repeating: 0, count: bins)
                for k in 0..<bins {
                    let nk = (N - k) & (N - 1)
                    let ar = re[k], ai = im[k], br = re[nk], bi = im[nk]
                    let l_r = 0.5 * (ar + br), l_i = 0.5 * (ai - bi), r_r = 0.5 * (ai + bi), r_i = -0.5 * (ar - br)
                    let m_r = 0.5 * (l_r + r_r), m_i = 0.5 * (l_i + r_i), s_r = 0.5 * (l_r - r_r), s_i = 0.5 * (l_i - r_i)
                    mre[k] = m_r; mim[k] = m_i
                    let mm = (m_r * m_r + m_i * m_i).squareRoot(), ss = (s_r * s_r + s_i * s_i).squareRoot()
                    hist[histPos][k] = (k >= kLo && k <= kHi) ? max(0.0, mm - P.msSide * ss) : 0.0
                }
                let curIdx = histPos
                histPos = (histPos + 1) % P.msHist
                if histN < P.msHist { histN += 1 }
                for k in 0..<bins {
                    var mn = Double.greatestFiniteMagnitude
                    for h in 0..<histN { let v = hist[h][k]; if v < mn { mn = v } }
                    base[k] = P.msEma * base[k] + (1 - P.msEma) * mn
                    let A = hist[curIdx][k]
                    let Ac = max(P.msFloor * A, A - P.msTonal * base[k])
                    let mm = (mre[k] * mre[k] + mim[k] * mim[k]).squareRoot()
                    let g = mm > 1e-12 ? Ac / mm : 0.0
                    re[k] = mre[k] * g; im[k] = mim[k] * g
                    if k > 0 && k < bins - 1 { re[N - k] = re[k]; im[N - k] = -im[k] }
                }
                im[0] = 0; im[bins - 1] = 0
                fft.transform(&re, &im, true)
                let inv = 1.0 / Double(N)
                for i in 0..<N { acc[i] += re[i] * inv * win[i] }
            } else if P.stereoMode == DialogReduce.stereoGate {
                var sumLR = 0.0, sumPow = 0.0
                for i in 0..<N { let a = inL[i] * win[i], b = inR[i] * win[i]; sumLR += a * b; sumPow += 0.5 * (a * a + b * b) }
                gNum = P.timeAlpha * gNum + (1 - P.timeAlpha) * sumLR
                gDen = P.timeAlpha * gDen + (1 - P.timeAlpha) * sumPow
                let psi = gDen > 1e-9 ? gNum / gDen : 0
                let g = psi > 0 ? pow(psi, P.power) : 0
                for i in 0..<N { acc[i] += g * 0.5 * (inL[i] + inR[i]) * win[i] * win[i] }
            } else {
                for i in 0..<N { re[i] = inL[i] * win[i]; im[i] = inR[i] * win[i] }
                fft.transform(&re, &im, false)
                for k in 0..<bins {
                    let nk = (N - k) & (N - 1)
                    let ar = re[k], ai = im[k], br = re[nk], bi = im[nk]
                    lr[k] = 0.5 * (ar + br); li[k] = 0.5 * (ai - bi)
                    rr[k] = 0.5 * (ai + bi); ri[k] = -0.5 * (ar - br)
                }
                let a = P.timeAlpha
                for k in 0..<bins {
                    let cross = lr[k] * rr[k] + li[k] * ri[k]
                    let pw = 0.5 * (lr[k] * lr[k] + li[k] * li[k] + rr[k] * rr[k] + ri[k] * ri[k])
                    num[k] = a * num[k] + (1 - a) * cross
                    den[k] = a * den[k] + (1 - a) * pw
                }
                let span = P.freqSpan
                for k in 0..<bins {
                    var sn = 0.0, sd = 0.0
                    let k0 = max(0, k - span), k1 = min(bins - 1, k + span)
                    for j in k0...k1 { sn += num[j]; sd += den[j] }
                    let psi = sd > 1e-9 ? sn / sd : 0
                    let g = psi > 0 ? (P.power == 2.0 ? psi * psi : pow(psi, P.power)) : 0
                    let mr = 0.5 * (lr[k] + rr[k]) * g, mi = 0.5 * (li[k] + ri[k]) * g
                    re[k] = mr; im[k] = mi
                    if k > 0 && k < bins - 1 { re[N - k] = mr; im[N - k] = -mi }
                }
                im[0] = 0; im[bins - 1] = 0
                fft.transform(&re, &im, true)
                let inv = 1.0 / Double(N)
                for i in 0..<N { acc[i] += re[i] * inv * win[i] }
            }
            let pos0 = (frames - 1) * H
            frames += 1
            var from = 0
            if pos0 < 0 { from = min(H, -pos0) }
            let cnt = H - from
            if cnt > 0 {
                for i in 0..<cnt { outBuf[i] = DialogReduce.clipJ(acc[from + i]) }
                emitted += cnt
                sink(outBuf, cnt)
            }
            for i in 0..<(N - H) { acc[i] = acc[H + i]; inL[i] = inL[H + i]; inR[i] = inR[H + i] }
            for i in (N - H)..<N { acc[i] = 0 }
        }
    }

    // ------------------------------------------------------------------ redução de um ficheiro WAV (em fluxo)
    /** devolve o número de canais do original (1 = já era mono, `out` não foi tocado), 0 = não deu para ler o cabeçalho */
    @discardableResult
    static func reduceFile(_ input: URL, _ output: URL, _ P: DialogParams) throws -> Int {
        guard let fh = try? FileHandle(forReadingFrom: input) else { return 0 }
        let size = Int((try fh.seekToEnd()))
        try fh.seek(toOffset: 0)
        let head = [UInt8](fh.readData(ofLength: min(size, 4096)))
        let f = parse(head, head.count, size)
        if !f.ok { try? fh.close(); return 0 }
        if f.channels == 1 { try? fh.close(); return 1 }
        let ch = f.channels
        let ci = centerIndex(ch, f.mask), li = leftIndex(ch, f.mask), ri = rightIndex(ch, f.mask)
        let chunk = 4000
        func readBlock(_ left: inout Int) -> [Int16] {
            let want = min(left, chunk)
            if want <= 0 { return [] }
            let d = [UInt8](fh.readData(ofLength: want * 2 * ch))
            let got = d.count / (2 * ch)
            var o = [Int16](repeating: 0, count: got * ch)
            for i in 0..<(got * ch) { o[i] = Int16(bitPattern: UInt16(d[2 * i]) | UInt16(d[2 * i + 1]) << 8) }
            left = got < want ? 0 : left - got
            return o
        }
        var useCenter = false
        if ci >= 0 {
            useCenter = true
            if li >= 0 && ri >= 0 {
                var ec = 0.0, em = 0.0
                try fh.seek(toOffset: UInt64(f.dataOff))
                var left = f.frames
                while true {
                    let blk = readBlock(&left)
                    if blk.isEmpty { break }
                    for i in 0..<(blk.count / ch) {
                        let c = Double(blk[i * ch + ci]), m = 0.5 * Double(Int(blk[i * ch + li]) + Int(blk[i * ch + ri]))
                        ec += c * c; em += m * m
                    }
                }
                useCenter = !silent(ec, em, P)
            }
        }
        try fh.seek(toOffset: UInt64(f.dataOff))
        var left = f.frames
        var outBytes = [UInt8]()
        var written = 0
        var cap = Int.max
        let sink: ([Int16], Int) -> Void = { a, m0 in
            let m = min(m0, cap - written)
            if m <= 0 { return }
            for i in 0..<m { outBytes.append(UInt8(truncatingIfNeeded: a[i])); outBytes.append(UInt8(truncatingIfNeeded: a[i] >> 8)) }
            written += m
        }
        let sc: StereoCenter? = !useCenter && li >= 0 && ri >= 0 && P.stereoMode != stereoMid ? StereoCenter(P) : nil
        var got = 0
        while true {
            let blk = readBlock(&left)
            if blk.isEmpty { break }
            let g = blk.count / ch
            got += g
            var mono = [Int16](repeating: 0, count: g)
            if useCenter {
                let k = li >= 0 && ri >= 0 ? P.centerLR : 0.0
                for i in 0..<g {
                    var v = Double(blk[i * ch + ci])
                    if k != 0 { v -= k * 0.5 * Double(Int(blk[i * ch + li]) + Int(blk[i * ch + ri])) }
                    mono[i] = clipJ(v)
                }
                sink(mono, g)
            } else if li >= 0 && ri >= 0 {
                var l = [Int16](repeating: 0, count: g), r = [Int16](repeating: 0, count: g)
                for i in 0..<g { l[i] = blk[i * ch + li]; r[i] = blk[i * ch + ri] }
                if let sc = sc { sc.push(l, r, g, sink) }
                else { for i in 0..<g { mono[i] = clipJ(0.5 * Double(Int(l[i]) + Int(r[i]))) }; sink(mono, g) }
            } else {
                for i in 0..<g { var s = 0; for c in 0..<ch { s += Int(blk[i * ch + c]) }; mono[i] = Int16(truncatingIfNeeded: s / ch) }
                sink(mono, g)
            }
        }
        try? fh.close()
        cap = got
        if let sc = sc { sc.finish(got, sink) }
        var out = header(written * 2, f.rate > 0 ? f.rate : 16000)
        out.append(contentsOf: outBytes)
        try Data(out).write(to: output, options: .atomic)
        return ch
    }

    static func header(_ dataLen: Int, _ rate: Int) -> [UInt8] {
        var h = [UInt8](repeating: 0, count: 44)
        func put(_ o: Int, _ s: String) { for (i, c) in s.utf8.enumerated() { h[o + i] = c } }
        func le32(_ o: Int, _ v: Int) { for i in 0..<4 { h[o + i] = UInt8(truncatingIfNeeded: v >> (8 * i)) } }
        put(0, "RIFF"); le32(4, 36 + dataLen); put(8, "WAVE"); put(12, "fmt "); le32(16, 16)
        h[20] = 1; h[22] = 1; le32(24, rate); le32(28, rate * 2); h[32] = 2; h[34] = 16
        put(36, "data"); le32(40, dataLen)
        return h
    }
}

/** Flag do modo "diálogo" da captura (DESLIGADO por omissão): variável de ambiente FP_AUDIO_DIALOGO=1 ou a preferência "audioDialogo" (UserDefaults). */
enum AudioDialogFlag {
    static var broken = false
    static var enabled: Bool {
        if let v = ProcessInfo.processInfo.environment["FP_AUDIO_DIALOGO"] { return v == "1" || v == "true" }
        return UserDefaults.standard.bool(forKey: "audioDialogo")
    }
}
