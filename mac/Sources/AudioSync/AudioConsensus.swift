import Foundation

/**
 * Legendas v5 / F1: CONSENSO POR TEMPOS (porte 1:1 de audiosync/Consensus.java; os mesmos vetores no CI: tools/legendas-v5). Sem áudio e sem texto: só os tempos das falas de
 * cada legenda (qualquer idioma). Alinha os envelopes de falas de duas legendas por troços (~540 s) sob cada escala de fps conhecida (não confia no fps declarado), com um
 * caminho de Viterbi sobre os troços (a deriva é um passo pequeno, um corte é um salto com custo) e refina o deslocamento de cada troço pelo emparelhamento dos inícios de fala.
 * O resultado de cada par é uma transformação exata (por partes) tempo da legenda -> tempo da outra; as legendas que se alinham ao mesmo pivô formam um GRUPO.
 */
enum AudioConsensus {
    struct Params {
        var scales: [Double] = [1.0, 24.0 / 23.976, 23.976 / 24.0, 25.0 / 23.976, 23.976 / 25.0, 25.0 / 24.0, 24.0 / 25.0,
                                30.0 / 29.97, 29.97 / 30.0]
        var scalePenalty = 0.03
        /** pivô = medoide entre as legendas livres com mais falas (número de candidatos) */
        var pivotCandidates = 2
        var coarseMs = 1000, fineMs = 100
        var lagMs = 120_000
        var pieceMs = 540_000
        var pieceMin = 3, pieceMax = 14
        var minCues = 8
        var driftBins = 3
        var jumpCost = 0.25
        var fineRadius = 14
        var matchTolWide = 700, matchTol = 350
        var okFrac = 0.45
        var sameFrac = 0.6
        var minOkPieces = 2
        var partialCov = 0.7
        var constTolMs = 150, lineTolMs = 200, cutMs = 1200
        var snapTol = 0.0004
        var verifyCycles = true
        var cycleMaxPairs = 6, cycleSamples = 12
        var cycleAgreeFrac = 0.7
        var cycleTolMs = 500
        var minTrackCues = 60
        var maxCueMs = 7000, minCueMs = 300
    }

    // ---------------------------------------------------------------- legendas (só tempos)
    final class Track {
        let id: String
        let st: [Int], en: [Int]
        let n: Int
        init(_ id: String, _ st0: [Int], _ en0: [Int]) {
            self.id = id
            let m = st0.count
            var keys = [Int](repeating: 0, count: m)
            for i in 0..<m { keys[i] = st0[i] * 65536 + i }
            keys.sort()
            var s = [Int](repeating: 0, count: m), e = [Int](repeating: 0, count: m)
            for i in 0..<m {
                let j = keys[i] & 65535
                s[i] = st0[j]
                e[i] = en0[j]
            }
            self.st = s
            self.en = e
            self.n = m
        }
        func first() -> Int { return n == 0 ? 0 : st[0] }
        func lastStart() -> Int { return n == 0 ? 0 : st[n - 1] }
        func lastEnd() -> Int {
            var e = 0
            for i in 0..<n where en[i] > e { e = en[i] }
            return e
        }
    }

    /** as falas de fala (não efeitos sonoros) de uma legenda */
    static func track(_ id: String, _ cues: [AudioCue]) -> Track {
        var a: [Int] = [], b: [Int] = []
        for c in cues where c.speech && c.startMs >= 0 { a.append(c.startMs); b.append(c.endMs) }
        return Track(id, a, b)
    }

    // ---------------------------------------------------------------- transformação por partes
    final class Xform {
        let from: [Int]
        let k: [Double], off: [Double]
        init(_ from: [Int], _ k: [Double], _ off: [Double]) { self.from = from; self.k = k; self.off = off }
        static func affine(_ k: Double, _ off: Double) -> Xform { return Xform([Int.min / 4], [k], [off]) }
        func seg(_ t: Double) -> Int {
            var s = 0
            var i = 1
            while i < from.count {
                if t >= Double(from[i]) { s = i } else { break }
                i += 1
            }
            return s
        }
        func map(_ t: Double) -> Double { let s = seg(t); return k[s] * t + off[s] }
        func mapMs(_ t: Int) -> Int { return jround(map(Double(t))) }
        func then(_ kH: Double, _ dH: Double) -> Xform {
            var k2 = [Double](repeating: 0, count: k.count), o2 = [Double](repeating: 0, count: k.count)
            for i in 0..<k.count { k2[i] = kH * k[i]; o2[i] = kH * off[i] + dH }
            return Xform(from, k2, o2)
        }
        func scaleAt(_ t: Double) -> Double { return k[seg(t)] }
        func offsetAt(_ t: Double) -> Double { return off[seg(t)] }
    }

    final class Piece {
        var aFrom = 0, aTo = 0
        var cnt = 0, matched = 0
        var frac = 0.0, ncc = 0.0
        var delta = 0
        var info = false, ok = false
    }

    final class Edge {
        var a = 0, b = 0
        var scale = 1.0
        var pieces: [Piece] = []
        var infoPieces = 0, okPieces = 0
        var quality = 0.0
        var residMs = 0.0
        var coverage = 0.0
        var same = false, partial = false
        var score = 0.0, scoreOther = 0.0
        var t: Xform = Xform.affine(1.0, 0.0)
        var note = ""
    }

    // ---------------------------------------------------------------- bits
    static func jround(_ x: Double) -> Int { return Int((x + 0.5).rounded(.down)) }

    static func get64(_ a: [UInt64], _ pos: Int) -> UInt64 {
        if pos <= -64 || pos >= a.count * 64 { return 0 }
        let w = pos >> 6, s = pos & 63
        let lo: UInt64 = (w >= 0 && w < a.count) ? a[w] : 0
        if s == 0 { return lo }
        let hi: UInt64 = (w + 1 >= 0 && w + 1 < a.count) ? a[w + 1] : 0
        return (lo >> UInt64(s)) | (hi << UInt64(64 - s))
    }

    static func envelope(_ t: Track, _ k: Double, _ bin: Int, _ nBins: Int, _ P: Params) -> [UInt64] {
        var cov = [Int](repeating: 0, count: nBins + 1)
        for i in 0..<t.n {
            var d = t.en[i] - t.st[i]
            if d < P.minCueMs { d = P.minCueMs }
            if d > P.maxCueMs { d = P.maxCueMs }
            var a = jround(k * Double(t.st[i]))
            var b = jround(k * Double(t.st[i] + d))
            if b <= a { b = a + 1 }
            if a < 0 { a = 0 }
            var q = a / bin
            while q < nBins && q * bin < b {
                let lo = max(a, q * bin), hi = min(b, (q + 1) * bin)
                if hi > lo { cov[q] += hi - lo }
                q += 1
            }
        }
        var w = [UInt64](repeating: 0, count: (nBins + 63) / 64 + 1)
        for q in 0..<nBins where cov[q] * 2 >= bin { w[q >> 6] |= UInt64(1) << UInt64(q & 63) }
        return w
    }

    static func prefix(_ w: [UInt64]) -> [Int] {
        var p = [Int](repeating: 0, count: w.count + 1)
        for i in 0..<w.count { p[i + 1] = p[i] + w[i].nonzeroBitCount }
        return p
    }

    static func ones(_ w: [UInt64], _ pf: [Int], _ pos: Int) -> Int {
        if pos <= 0 { return 0 }
        if pos >= w.count * 64 { return pf[w.count] }
        let q = pos >> 6, r = pos & 63
        return pf[q] + (r == 0 ? 0 : (w[q] & ((UInt64(1) << UInt64(r)) - 1)).nonzeroBitCount)
    }

    static func ncc(_ aw: [UInt64], _ aOnes: Int, _ L: Int, _ i0: Int, _ eB: [UInt64], _ pfB: [Int], _ lag: Int) -> Double {
        let nw = aw.count
        var ab = 0
        for w in 0..<nw {
            var bw = get64(eB, i0 + lag + 64 * w)
            if w == nw - 1 && (L & 63) != 0 { bw &= (UInt64(1) << UInt64(L & 63)) - 1 }
            ab += (aw[w] & bw).nonzeroBitCount
        }
        let b = ones(eB, pfB, i0 + lag + L) - ones(eB, pfB, i0 + lag)
        if b < 4 || aOnes < 4 || b >= L || aOnes >= L { return 0.0 }
        let num = Double(L) * Double(ab) - Double(aOnes) * Double(b)
        let den = (Double(aOnes) * Double(L - aOnes) * (Double(b) * Double(L - b))).squareRoot()
        return den <= 0 ? 0.0 : num / den
    }

    static func slice(_ eA: [UInt64], _ i0: Int, _ L: Int) -> [UInt64] {
        let nw = (L + 63) / 64
        var aw = [UInt64](repeating: 0, count: nw)
        for w in 0..<nw { aw[w] = get64(eA, i0 + 64 * w) }
        if (L & 63) != 0 { aw[nw - 1] &= (UInt64(1) << UInt64(L & 63)) - 1 }
        return aw
    }

    static func popcount(_ w: [UInt64]) -> Int {
        var c = 0
        for x in w { c += x.nonzeroBitCount }
        return c
    }

    static func median(_ v: [Int], _ n: Int) -> Int {
        if n == 0 { return 0 }
        let c = Array(v[0..<n]).sorted()
        if (n & 1) == 1 { return c[n / 2] }
        return (c[n / 2 - 1] + c[n / 2]) / 2
    }

    static func medianD(_ v: [Double], _ n: Int) -> Double {
        if n == 0 { return 0 }
        let c = Array(v[0..<n]).sorted()
        if (n & 1) == 1 { return c[n / 2] }
        return (c[n / 2 - 1] + c[n / 2]) / 2.0
    }

    static func nearest(_ bs: [Int], _ n: Int, _ x: Int) -> Int {
        var lo = 0, hi = n
        while lo < hi { let m = (lo + hi) >> 1; if bs[m] < x { lo = m + 1 } else { hi = m } }
        if lo == 0 { return n == 0 ? -1 : 0 }
        if lo == n { return n - 1 }
        return (x - bs[lo - 1] <= bs[lo] - x) ? lo - 1 : lo
    }

    // ---------------------------------------------------------------- alinhamento de um par
    static func align(_ A: Track, _ B: Track, _ P: Params) -> Edge {
        let E = Edge()
        if A.n < P.minTrackCues || B.n < P.minTrackCues { E.note = "poucas falas"; E.t = Xform.affine(1.0, 0.0); return E }
        let t0 = A.first(), t1 = A.lastStart() + 1
        var np = jround(Double(t1 - t0) / Double(P.pieceMs))
        if np < P.pieceMin { np = P.pieceMin }
        if np > P.pieceMax { np = P.pieceMax }
        var bound = [Int](repeating: 0, count: np + 1)
        for p in 0...np { bound[p] = t0 + (t1 - t0) * p / np }
        var cntP = [Int](repeating: 0, count: np)
        var pOfCue = [Int](repeating: 0, count: A.n)
        var pp = 0
        for i in 0..<A.n {
            while pp < np - 1 && A.st[i] >= bound[pp + 1] { pp += 1 }
            pOfCue[i] = pp
            cntP[pp] += 1
        }
        var kmax = 1.0
        for k in P.scales where k > kmax { kmax = k }
        let maxScaled = jround(kmax * Double(A.lastEnd() + P.maxCueMs))
        let horizon = max(maxScaled, B.lastEnd() + P.maxCueMs) + 2 * P.lagMs + 10_000
        let nC = horizon / P.coarseMs + 2
        let eBc = envelope(B, 1.0, P.coarseMs, nC, P)
        let pfBc = prefix(eBc)
        let Rb = P.lagMs / P.coarseMs, NL = 2 * Rb + 1
        var bestScore = -1e18, secondScore = -1e18
        var kScore = [Double](repeating: 0, count: P.scales.count)
        var bestPath: [Int] = []
        var bestK = 1.0
        var bestKi = 0
        for ki in 0..<P.scales.count {
            let k = P.scales[ki]
            let eAc = envelope(A, k, P.coarseMs, nC, P)
            var V = [[Double]](repeating: [Double](repeating: 0, count: NL), count: np)
            var pred = [[Int]](repeating: [Int](repeating: 0, count: NL), count: np)
            var havePrev = false
            for p in 0..<np {
                var s = [Double](repeating: 0, count: NL)
                if cntP[p] >= P.minCues {
                    let i0 = jround(k * Double(bound[p])) / P.coarseMs, i1 = jround(k * Double(bound[p + 1])) / P.coarseMs
                    let L = i1 - i0
                    if L >= 16 {
                        let aw = slice(eAc, i0, L)
                        let ao = popcount(aw)
                        for j in 0..<NL { s[j] = ncc(aw, ao, L, i0, eBc, pfBc, j - Rb) }
                    }
                }
                if !havePrev {
                    for j in 0..<NL { V[p][j] = s[j]; pred[p][j] = j }
                } else {
                    let prev = V[p - 1]
                    var gi = 0
                    for j in 1..<NL where prev[j] > prev[gi] { gi = j }
                    let gm = prev[gi] - P.jumpCost
                    for j in 0..<NL {
                        let lo = max(0, j - P.driftBins), hi = min(NL - 1, j + P.driftBins)
                        var bi = lo
                        var q = lo + 1
                        while q <= hi { if prev[q] > prev[bi] { bi = q }; q += 1 }
                        if prev[bi] >= gm { V[p][j] = s[j] + prev[bi]; pred[p][j] = bi }
                        else { V[p][j] = s[j] + gm; pred[p][j] = gi }
                    }
                }
                havePrev = true
            }
            let last = V[np - 1]
            var bj = 0
            for j in 1..<NL where last[j] > last[bj] { bj = j }
            let sc = last[bj] - (k == 1.0 ? 0.0 : P.scalePenalty)
            kScore[ki] = sc
            if sc > bestScore {
                bestScore = sc
                bestK = k
                bestKi = ki
                var path = [Int](repeating: 0, count: np)
                var j = bj
                var p = np - 1
                while p >= 0 { path[p] = j - Rb; j = pred[p][j]; p -= 1 }
                bestPath = path
            }
        }
        for ki in 0..<P.scales.count where ki != bestKi && kScore[ki] > secondScore && abs(P.scales[ki] - bestK) > 0.0015 { secondScore = kScore[ki] }
        E.scale = bestK
        E.score = bestScore
        E.scoreOther = secondScore
        let path = bestPath
        // ---- fina
        let nF = horizon / P.fineMs + 2
        let eBf = envelope(B, 1.0, P.fineMs, nF, P)
        let pfBf = prefix(eBf)
        let eAf = envelope(A, bestK, P.fineMs, nF, P)
        var scaledSt = [Int](repeating: 0, count: A.n)
        for i in 0..<A.n { scaledSt[i] = jround(bestK * Double(A.st[i])) }
        var diffs = [Int](repeating: 0, count: A.n)
        for p in 0..<np {
            let pc = Piece()
            pc.aFrom = bound[p]
            pc.aTo = bound[p + 1]
            pc.cnt = cntP[p]
            pc.info = cntP[p] >= P.minCues
            E.pieces.append(pc)
            if !pc.info { continue }
            E.infoPieces += 1
            let i0 = jround(bestK * Double(bound[p])) / P.fineMs, i1 = jround(bestK * Double(bound[p + 1])) / P.fineMs
            let L = i1 - i0
            let lagMs = path[p] * P.coarseMs
            var fineLag = lagMs
            if L >= 16 {
                let aw = slice(eAf, i0, L)
                let ao = popcount(aw)
                let c0 = lagMs / P.fineMs
                var bn = -2.0
                var bl = c0
                for d in -P.fineRadius...P.fineRadius {
                    let v = ncc(aw, ao, L, i0, eBf, pfBf, c0 + d)
                    if v > bn + 1e-12 { bn = v; bl = c0 + d }
                }
                pc.ncc = bn
                fineLag = bl * P.fineMs
            }
            var cur = fineLag
            var mCnt = 0
            for rd in 0..<2 {
                let tol = rd == 0 ? P.matchTolWide : P.matchTol
                var m = 0
                for i in 0..<A.n {
                    if pOfCue[i] != p { continue }
                    let pr = scaledSt[i] + cur
                    let q = nearest(B.st, B.n, pr)
                    if q < 0 { continue }
                    let dd = B.st[q] - scaledSt[i]
                    if abs(B.st[q] - pr) <= tol { diffs[m] = dd; m += 1 }
                }
                mCnt = m
                if m >= 6 { cur = median(diffs, m) } else { break }
            }
            pc.delta = cur
            pc.matched = mCnt
            pc.frac = Double(mCnt) / Double(cntP[p])
            pc.ok = mCnt >= 6 && pc.frac >= P.okFrac
            if pc.ok { E.okPieces += 1 }
        }
        buildXform(E, A, B, bestK, scaledSt, pOfCue, P)
        evaluate(E, A, B, P)
        E.scale = E.t.scaleAt(Double((A.first() + A.lastStart()) / 2))
        E.same = E.okPieces >= P.minOkPieces && E.okPieces >= Int((P.sameFrac * Double(E.infoPieces) - 1e-9).rounded(.up)) && E.quality >= P.okFrac * 0.8
        let span = Double(B.lastStart() - B.first())
        let mapped = E.t.map(Double(A.lastStart())) - E.t.map(Double(A.first()))
        E.coverage = span <= 0 ? 0 : min(1.0, max(0.0, mapped / span))
        E.partial = E.coverage < P.partialCov
        return E
    }

    static func buildXform(_ E: Edge, _ A: Track, _ B: Track, _ k: Double, _ scaledSt: [Int], _ pOfCue: [Int], _ P: Params) {
        let np = E.pieces.count
        var m = 0
        var cx = [Int](repeating: 0, count: np), dl = [Int](repeating: 0, count: np), pf = [Int](repeating: 0, count: np), pt = [Int](repeating: 0, count: np)
        for p in 0..<np where E.pieces[p].ok {
            cx[m] = (E.pieces[p].aFrom + E.pieces[p].aTo) / 2; dl[m] = E.pieces[p].delta; pf[m] = E.pieces[p].aFrom; pt[m] = E.pieces[p].aTo; m += 1
        }
        if m == 0 { E.t = Xform.affine(k, 0.0); return }
        var from = [Int](), kk = [Double](), oo = [Double]()
        var r0 = 0
        var startOfRun = Int.min / 4
        while r0 < m {
            var r1 = r0
            while r1 + 1 < m && abs(dl[r1 + 1] - dl[r1]) < P.cutMs { r1 += 1 }
            let len = r1 - r0 + 1
            let rd = Array(dl[r0...r1])
            let med = median(rd, len)
            var constant = true
            for i in 0..<len where abs(rd[i] - med) > P.constTolMs { constant = false }
            if constant {
                from.append(startOfRun); kk.append(k); oo.append(Double(med))
            } else {
                var line = false
                var s = 0.0, b = 0.0
                if len >= 3 {
                    let cnt = len * (len - 1) / 2
                    var sl = [Double](repeating: 0, count: cnt)
                    var q = 0
                    for i in r0...r1 { for j in (i + 1)..<(r1 + 1) { sl[q] = Double(dl[j] - dl[i]) / Double(cx[j] - cx[i]); q += 1 } }
                    s = medianD(sl, cnt)
                    var bs = [Double](repeating: 0, count: len)
                    for i in 0..<len { bs[i] = Double(dl[r0 + i]) - s * Double(cx[r0 + i]) }
                    b = medianD(bs, len)
                    line = true
                    for i in 0..<len where abs(Double(dl[r0 + i]) - (s * Double(cx[r0 + i]) + b)) > Double(P.lineTolMs) { line = false }
                }
                if line {
                    let ke = k + s
                    var kb = k + s
                    var bestD = P.snapTol
                    for q in 0..<P.scales.count {
                        let dd = abs(ke - P.scales[q])
                        if dd <= bestD { bestD = dd; kb = P.scales[q] }
                    }
                    var b2 = b
                    if kb != ke {
                        var bv = [Double](repeating: 0, count: len)
                        for i in 0..<len { bv[i] = Double(dl[r0 + i]) + (k - kb) * Double(cx[r0 + i]) }
                        b2 = medianD(bv, len)
                        var fits = true
                        for i in 0..<len where abs(Double(dl[r0 + i]) - ((kb - k) * Double(cx[r0 + i]) + b2)) > Double(P.lineTolMs) { fits = false }
                        if !fits { kb = ke; b2 = b }
                    }
                    from.append(startOfRun); kk.append(kb); oo.append(b2)
                } else {
                    from.append(startOfRun); kk.append(k); oo.append(Double(dl[r0]))
                    if r0 < r1 {
                        for i in r0..<r1 {
                            let kp = k + Double(dl[i + 1] - dl[i]) / Double(cx[i + 1] - cx[i])
                            from.append(cx[i]); kk.append(kp); oo.append((k * Double(cx[i]) + Double(dl[i])) - kp * Double(cx[i]))
                        }
                    }
                    from.append(cx[r1]); kk.append(k); oo.append(Double(dl[r1]))
                }
            }
            if r1 + 1 < m { startOfRun = cutPoint(A, B, scaledSt, pf[r1], pt[r1 + 1], dl[r1], dl[r1 + 1]) }
            r0 = r1 + 1
        }
        E.t = Xform(from, kk, oo)
    }

    static func cutPoint(_ A: Track, _ B: Track, _ scaledSt: [Int], _ tLo: Int, _ tHi: Int, _ d0: Int, _ d1: Int) -> Int {
        var lo = -1, hi = -1
        for i in 0..<A.n {
            if A.st[i] >= tLo && lo < 0 { lo = i }
            if A.st[i] < tHi { hi = i + 1 }
        }
        if lo < 0 || hi <= lo { return (tLo + tHi) / 2 }
        let cnt = hi - lo
        var cls = [Int](repeating: 0, count: cnt)
        for i in lo..<hi {
            let e0 = errAt(B, scaledSt[i] + d0), e1 = errAt(B, scaledSt[i] + d1)
            cls[i - lo] = e1 + 100 < e0 ? 1 : (e0 + 100 < e1 ? -1 : 0)
        }
        var c = 0
        for i in 0..<cnt where cls[i] == -1 { c += 1 }
        var best = c, bb = 0
        if cnt >= 1 {
            for b in 1...cnt {
                if cls[b - 1] == 1 { c += 1 } else if cls[b - 1] == -1 { c -= 1 }
                if c < best { best = c; bb = b }
            }
        }
        if bb >= cnt { return tHi }
        return A.st[lo + bb]
    }

    static func errAt(_ B: Track, _ x: Int) -> Int {
        let q = nearest(B.st, B.n, x)
        return q < 0 ? Int.max / 4 : abs(B.st[q] - x)
    }

    static func evaluate(_ E: Edge, _ A: Track, _ B: Track, _ P: Params) {
        var res = [Int](repeating: 0, count: A.n)
        var m = 0
        for i in 0..<A.n {
            let x = E.t.mapMs(A.st[i])
            let q = nearest(B.st, B.n, x)
            if q < 0 { continue }
            let e = abs(B.st[q] - x)
            if e <= P.matchTol { res[m] = e; m += 1 }
        }
        E.quality = A.n == 0 ? 0 : Double(m) / Double(A.n)
        E.residMs = m == 0 ? 0 : Double(median(res, m))
    }

    // ---------------------------------------------------------------- grupos
    final class Groups {
        var tracks: [Track] = []
        var group: [Int] = []
        var root: [Int] = []
        var toRoot: [Edge?] = []
        var nGroups = 0
        var alignments = 0, evicted = 0
        func membersOf(_ g: Int) -> [Int] {
            var r: [Int] = []
            for i in 0..<group.count where group[i] == g { r.append(i) }
            return r
        }
    }

    static func cluster(_ tracks: [Track], _ P: Params) -> Groups {
        let n = tracks.count
        let G = Groups()
        G.tracks = tracks
        G.group = [Int](repeating: -2, count: n)
        G.toRoot = [Edge?](repeating: nil, count: n)
        var roots: [Int] = []
        var ng = 0
        for i in 0..<n where tracks[i].n < P.minTrackCues { G.group[i] = -1 }
        while true {
            // candidatos a pivô: as P.pivotCandidates legendas livres com mais falas; pivô = o medoide (a que, alinhada às outras, liga mais legendas "same": cada aresta vale 1, mais 1 se não parcial, mais a qualidade)
            var cand: [Int] = []
            var used = [Bool](repeating: false, count: n)
            while cand.count < P.pivotCandidates {
                var r = -1
                for i in 0..<n where G.group[i] == -2 && !used[i] && (r < 0 || tracks[i].n > tracks[r].n) { r = i }
                if r < 0 { break }
                used[r] = true
                cand.append(r)
            }
            if cand.isEmpty { break }
            var free = 0
            for i in 0..<n where G.group[i] == -2 { free += 1 }
            var r = cand[0]
            var bestEdges = [Edge?](repeating: nil, count: n)
            if cand.count == 1 || free < 3 {
                for i in 0..<n {
                    if G.group[i] != -2 || i == r { continue }
                    bestEdges[i] = align(tracks[i], tracks[r], P)
                    G.alignments += 1
                }
            } else {
                var bestScore = -1.0
                for rc in cand {
                    var es = [Edge?](repeating: nil, count: n)
                    var sc = 0.0
                    for i in 0..<n {
                        if G.group[i] != -2 || i == rc { continue }
                        let e = align(tracks[i], tracks[rc], P)
                        es[i] = e
                        G.alignments += 1
                        if e.same { sc += 1.0 + (e.partial ? 0.0 : 1.0) + e.quality }
                    }
                    if sc > bestScore + 1e-9 { bestScore = sc; r = rc; bestEdges = es }
                    // pivô limpo: todas as outras livres ligadas por arestas "same" não parciais: não há melhor medoide a procurar (poupa CPU no caso comum)
                    var clean = true
                    for i in 0..<n { if let e = es[i], !(e.same && !e.partial) { clean = false } }
                    if clean && rc == cand[0] { break }
                }
            }
            roots.append(r)
            G.group[r] = ng
            let id = Edge()
            id.a = r; id.b = r; id.same = true; id.quality = 1.0; id.coverage = 1.0; id.t = Xform.affine(1.0, 0.0)
            G.toRoot[r] = id
            for i in 0..<n {
                if G.group[i] != -2 { continue }
                guard let e = bestEdges[i] else { continue }
                e.a = i; e.b = r
                if e.same { G.group[i] = ng; G.toRoot[i] = e }
            }
            ng += 1
        }
        G.nGroups = ng
        G.root = roots
        for i in 0..<n where G.group[i] == -2 { G.group[i] = -1 }
        if P.verifyCycles { verifyCycles(G, P) }
        return G
    }

    /** consistência de ciclos (ver Consensus.verifyCycles): o membro que mais discorda sai do grupo */
    static func verifyCycles(_ G: Groups, _ P: Params) {
        for g in 0..<G.nGroups {
            let mem = G.membersOf(g)
            var cnt = 0
            var bad = [Int](repeating: 0, count: G.tracks.count)
            var tot = [Int](repeating: 0, count: G.tracks.count)
            var a = 0
            while a < mem.count && cnt < P.cycleMaxPairs {
                var b = a + 1
                while b < mem.count && cnt < P.cycleMaxPairs {
                    let i = mem[a], j = mem[b]
                    b += 1
                    if i == G.root[g] || j == G.root[g] || G.toRoot[i]!.partial || G.toRoot[j]!.partial { continue }
                    cnt += 1
                    let e = align(G.tracks[i], G.tracks[j], P)
                    G.alignments += 1
                    tot[i] += 1; tot[j] += 1
                    var ok = e.same
                    if ok {
                        let A = G.tracks[i]
                        var agree = 0, n = 0
                        for q in 0..<P.cycleSamples {
                            let t = A.st[(A.n - 1) * q / max(1, P.cycleSamples - 1)]
                            let viaRoot = G.toRoot[i]!.t.map(Double(t))
                            let direct = G.toRoot[j]!.t.map(e.t.map(Double(t)))
                            n += 1
                            if abs(viaRoot - direct) <= Double(P.cycleTolMs) { agree += 1 }
                        }
                        ok = Double(agree) >= P.cycleAgreeFrac * Double(n)
                    }
                    if !ok { bad[i] += 1; bad[j] += 1 }
                }
                a += 1
            }
            var worst = -1
            for i in mem where tot[i] > 0 && bad[i] * 2 > tot[i] && (worst < 0 || bad[i] > bad[worst] || (bad[i] == bad[worst] && G.toRoot[i]!.quality < G.toRoot[worst]!.quality - 1e-9)) { worst = i }
            if worst >= 0 { G.group[worst] = -1; G.toRoot[worst] = nil; G.evicted += 1 }
        }
    }
}
