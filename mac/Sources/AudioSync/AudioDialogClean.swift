// Peças de limpeza da probabilidade de fala (atrás da mesma flag do modo "diálogo"). Porte 1:1 de DialogClean.java: peso do centro por trama de 40 ms,
// modulação silábica (DSP puro), p_limpo = silero · w · min(1, m/m_p75) menos a média móvel local de 15 s, inícios de fala e a máscara de inícios da legenda.
import Foundation

enum DialogClean {
    static func centerWeight(_ l: [Int16], _ r: [Int16], _ n: Int) -> [Float] {
        let frames = n / 160
        var w = [Float](repeating: 0, count: frames)
        var f = 0
        while f < frames {
            var em = 0.0, es = 0.0
            let a = f * 160, b = min(n, a + 640)
            for i in a..<b { let s = Double(Int(l[i]) + Int(r[i])), d = Double(Int(l[i]) - Int(r[i])); em += s * s; es += d * d }
            let v = em + es > 0 ? em / (em + 2.0 * es) : 1.0
            let x = Float(max(0.2, min(1.0, v)))
            for k in f..<min(frames, f + 4) { w[k] = x }
            f += 4
        }
        return w
    }

    static func bandpass(_ fs: Double, _ f0: Double, _ q: Double) -> [Double] {
        let w0 = 2 * Double.pi * f0 / fs, alpha = sin(w0) / (2 * q), c = cos(w0)
        let a0 = 1 + alpha
        return [alpha / a0, 0, -alpha / a0, -2 * c / a0, (1 - alpha) / a0]
    }

    static func biquad(_ x: [Double], _ n: Int, _ k: [Double]) -> [Double] {
        var y = [Double](repeating: 0, count: n)
        var x1 = 0.0, x2 = 0.0, y1 = 0.0, y2 = 0.0
        for i in 0..<n {
            let v = k[0] * x[i] + k[1] * x1 + k[2] * x2 - k[3] * y1 - k[4] * y2
            x2 = x1; x1 = x[i]; y2 = y1; y1 = v
            y[i] = v
        }
        return y
    }

    /** em fluxo: o biquad de 300–3400 Hz corre amostra a amostra e só a energia por trama de 20 ms é guardada (memória de n/320 doubles) */
    static func syllabic(_ pcm: [Int16], _ n: Int) -> [Float] {
        let fr = n / 320
        let g = (300.0 * 3400.0).squareRoot()
        let k = bandpass(16000, g, g / (3400.0 - 300.0))
        var e = [Double](repeating: 0, count: fr)
        var x1 = 0.0, x2 = 0.0, y1 = 0.0, y2 = 0.0
        for t in 0..<fr {
            var s = 0.0
            for i in (t * 320)..<(t * 320 + 320) {
                let xi = Double(pcm[i]) / 32768.0
                let v = k[0] * xi + k[1] * x1 + k[2] * x2 - k[3] * y1 - k[4] * y2
                x2 = x1; x1 = xi; y2 = y1; y1 = v
                s += v * v
            }
            e[t] = log(1e-9 + s / 320.0)
        }
        let g2 = (3.0 * 6.0).squareRoot()
        let z = biquad(e, fr, bandpass(50, g2, g2 / (6.0 - 3.0)))
        var m50 = [Double](repeating: 0, count: fr)
        for t in 0..<fr { m50[t] = abs(z[t]) }
        var sm = [Double](repeating: 0, count: fr)
        for t in 0..<fr {
            let a = max(0, t - 3), b = min(fr - 1, t + 2)
            var s = 0.0
            for i in a...b { s += m50[i] }
            sm[t] = s / Double(b - a + 1)
        }
        let n100 = n / 160
        var m = [Float](repeating: 0, count: n100)
        if fr == 0 { return m }
        for i in 0..<n100 {
            let pos = Double(i) * 0.5
            let t0 = Int(pos.rounded(.down))
            let fr0 = pos - Double(t0)
            let a = sm[min(fr - 1, t0)], b = sm[min(fr - 1, t0 + 1)]
            m[i] = Float(a * (1 - fr0) + b * fr0)
        }
        return m
    }

    static func p75(_ m: [Float]) -> Float {
        if m.isEmpty { return 0 }
        let c = m.sorted()
        return c[min(c.count - 1, Int((0.75 * Double(c.count - 1)).rounded(.down)))]
    }

    static func gate(_ silero: [Float], _ wc: [Float]?, _ m: [Float]?) -> [Float] {
        let n = silero.count
        var p = [Float](repeating: 0, count: n)
        let ref: Float = m != nil ? p75(m!) : 0
        for i in 0..<n {
            var v = Double(silero[i])
            if let wc = wc, i < wc.count { v *= Double(wc[i]) }
            if let m = m, ref > 1e-9, i < m.count { v *= min(1.0, Double(m[i] / ref)) }
            p[i] = Float(v)
        }
        return p
    }

    static func subtractLocalMean(_ p: [Float], _ winFrames: Int) -> [Float] {
        let n = p.count
        var cs = [Double](repeating: 0, count: n + 1)
        for i in 0..<n { cs[i + 1] = cs[i] + Double(p[i]) }
        var o = [Float](repeating: 0, count: n)
        let h = winFrames / 2
        for i in 0..<n {
            let a = max(0, i - h), b = min(n, i + h + 1)
            o[i] = Float(Double(p[i]) - (cs[b] - cs[a]) / Double(b - a))
        }
        return o
    }

    static func clean(_ silero: [Float], _ wc: [Float]?, _ m: [Float]?) -> [Float] { return subtractLocalMean(gate(silero, wc, m), 1500) }

    static func onsets(_ p: [Float]) -> [Float] {
        var o = [Float](repeating: 0, count: p.count)
        if p.count > 2 { for i in 2..<p.count { o[i] = max(0, p[i] - p[i - 2]) } }
        return o
    }

    /** inícios de fala (ms) de cada fala da legenda -> trem de impulsos triangular de ±120 ms a 10 ms */
    static func onsetMask(_ startsMs: [Int], _ lenFrames: Int) -> [Float] {
        var m = [Float](repeating: 0, count: lenFrames)
        for s in startsMs {
            let i0 = Int((Double(s) / 10.0).rounded(.toNearestOrAwayFromZero))
            for k in -12...12 {
                let i = i0 + k
                if i >= 0 && i < lenFrames { m[i] += Float(1.0 - Double(abs(k)) / 12.0) }
            }
        }
        return m
    }
}
