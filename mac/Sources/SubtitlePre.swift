import Foundation

/// Escolha da legenda ANTES de o filme tocar (pré-arranque) e verificação única a meio (porte de SubtitlePre.java; mesmos vetores em tools/legenda-pre/vectors.txt).
/// Lógica pura e genérica. Máximo 5 legendas PT por título, pela compatibilidade com o ficheiro: hash 'h' > mesma release > fps compatível > resto (PT-PT antes de PT-BR em empate).
/// Com a duração do ficheiro, uma legenda de outro fps só é reescalada com PROVA (a duração só se explica por uma razão de fps, nunca por 1; a do hash nunca se mexe).
enum SubtitlePre {
    static let maxPt = 5
    static let preWaitMs: Int64 = 600
    static let preSwapMaxPosMs: Int64 = 120_000
    static let midFrom = 0.45, midTo = 0.55
    static let midMinDurationMs: Int64 = 20 * 60_000
    static let midMaxWindows = 2

    // ---------- 1) ordem pelos metadados ----------
    static func fileFpsHint(_ name: String?) -> Int {
        guard let name = name else { return 0 }
        let v = name.lowercased()
        let f25 = v.contains("25fps") || v.contains("hdtv") || v.contains(".pal") || v.contains(" pal") || v.contains("-pal")
        let f23 = v.contains("bluray") || v.contains("blu-ray") || v.contains("brrip") || v.contains("bdrip") || v.contains("web") || v.contains("23.976") || v.contains("remux")
        if f25 == f23 { return 0 }
        return f25 ? 25000 : 23976
    }

    static func sameFps(_ a: Int, _ b: Int) -> Bool {
        if a == b { return true }
        return a > 0 && b > 0 && abs(a - b) <= 30   // 23976, 23980 e 24000 são a mesma família; 25000 nunca
    }

    /// a família de fps de uma legenda: 24 (23,976/24), 25, o próprio valor, ou 0 = desconhecida
    static func fpsFamily(_ f: Int) -> Int {
        if f <= 0 { return 0 }
        if sameFps(f, 24000) || sameFps(f, 23976) { return 24 }
        if abs(f - 25000) <= 30 { return 25 }
        return f
    }

    static func tier(_ hash: Bool, _ nameSim: Double, _ subFps: Int, _ fileFpsHint: Int) -> Int {
        if hash { return 0 }
        if nameSim >= 0.6 { return 1 }
        if subFps > 0 && fileFpsHint > 0 && !sameFps(subFps, fileFpsHint) { return 3 }
        return 2
    }

    /// os índices pela ordem de preferência (no máximo `max`); estável: PT-PT (variant 0) antes de PT-BR dentro do nível, depois a ordem do addon
    static func order(_ hash: [Bool], _ nameSim: [Double], _ subFps: [Int], _ variant: [Int], _ fileFpsHint: Int, _ max: Int) -> [Int] {
        let n = hash.count
        var key = [Int](repeating: 0, count: n)
        for i in 0..<n { key[i] = tier(hash[i], nameSim[i], subFps[i], fileFpsHint) * 4 + (variant[i] == 0 ? 0 : 1) }
        let idx = (0..<n).sorted { key[$0] != key[$1] ? key[$0] < key[$1] : $0 < $1 }
        let m = Swift.min(n, Swift.max(0, max))
        var sel = Array(idx.prefix(m))
        // diversidade de fps (v1.0.191, Rocky IV): ver SubtitlePre.order do Android
        if n > m && m >= 3 {
            var added = 0
            var j = m
            while j < n && added < 2 {
                defer { j += 1 }
                let fam = fpsFamily(subFps[idx[j]])
                if fam == 0 { continue }
                if sel.contains(where: { fpsFamily(subFps[$0]) == fam }) { continue }
                var evict = -1
                var k = m - 1
                while k >= 0 {
                    if hash[sel[k]] { k -= 1; continue }
                    let fk = fpsFamily(subFps[sel[k]])
                    let same = sel.filter { fpsFamily(subFps[$0]) == fk }.count
                    if fk != 0 && same <= 1 { k -= 1; continue }
                    evict = k; break
                }
                if evict < 0 { continue }
                sel[evict] = idx[j]
                added += 1
            }
            sel.sort { key[$0] != key[$1] ? key[$0] < key[$1] : $0 < $1 }
        }
        return sel
    }

    static func variantOfLang(_ lang: String?) -> Int {
        guard let lang = lang else { return 1 }
        let l = lang.lowercased()
        return l == "por" || l == "pt" || l == "pt-pt" ? 0 : 1
    }

    // ---------- 2) com a duração do ficheiro ----------
    static func durFit(_ realMs: Int64, _ subEndMs: Int64, _ subFps: Int) -> Int { SourceVersion.fit(realMs, subEndMs, subFps) }

    static func endsAt(_ realMs: Int64, _ subEndMs: Int64) -> Bool {
        if realMs < SourceVersion.minRealMs || subEndMs <= 0 { return false }
        let d = Double(realMs - subEndMs)
        return d >= -Double(SourceVersion.tolMs(realMs)) && d <= Double(SourceVersion.creditsTailMs)
    }

    static let stdFps = [23976, 24000, 25000]

    /// a razão a multiplicar nos tempos da legenda (fps_legenda / fps_ficheiro) quando a duração a PROVA; 0 = sem prova
    static func scaleProof(_ realMs: Int64, _ subEndMs: Int64, _ subFps: Int, _ fileFpsHint: Int) -> Double {
        if realMs < SourceVersion.minRealMs || subEndMs <= 0 || subFps <= 0 { return 0 }
        if !stdFps.contains(subFps) { return 0 }
        let tol = Double(SourceVersion.tolMs(realMs))
        if endsAt(realMs, subEndMs) { return 0 }
        var best = 0.0, bestAbs = Double.greatestFiniteMagnitude
        for f in stdFps {
            if sameFps(f, subFps) { continue }
            if fileFpsHint > 0 && !sameFps(f, fileFpsHint) { continue }
            let r = Double(subFps) / Double(f)
            let diff = Double(realMs) - Double(subEndMs) * r
            if diff >= -tol && diff <= Double(SourceVersion.creditsTailMs) && abs(diff) < bestAbs { best = r; bestAbs = abs(diff) }
        }
        return best
    }

    /// com o fps REAL do contentor (ctrClass 24/25/0; ver HeaderInfo.fpsClassOf): quando a escala conhecida e o "genérico longo" competem decide o contentor; sem ele, sem prova, não se aplica
    static func scaleProof(_ realMs: Int64, _ subEndMs: Int64, _ subFps: Int, _ fileFpsHint0: Int, _ ctrClass: Int) -> Double {
        var fileFpsHint = fileFpsHint0
        if realMs < SourceVersion.minRealMs || subEndMs <= 0 || subFps <= 0 { return 0 }
        if !stdFps.contains(subFps) { return 0 }
        let tol = Double(SourceVersion.tolMs(realMs))
        if endsAt(realMs, subEndMs) { return 0 }
        let dl = Double(realMs) - Double(subEndMs)
        let looseUnscaled = dl >= -tol && dl <= Double(looseTailMs)
        let dc = HeaderInfo.fpsClassOf(subFps)
        if ctrClass > 0 {
            fileFpsHint = ctrClass == 25 ? 25000 : 23976
            if dc == ctrClass { return 0 }
        }
        var best = 0.0, bestAbs = Double.greatestFiniteMagnitude
        for f in stdFps {
            if sameFps(f, subFps) { continue }
            if fileFpsHint > 0 && !sameFps(f, fileFpsHint) { continue }
            let r = Double(subFps) / Double(f)
            let diff = Double(realMs) - Double(subEndMs) * r
            if diff >= -tol && diff <= Double(SourceVersion.creditsTailMs) && abs(diff) < bestAbs { best = r; bestAbs = abs(diff) }
        }
        if best > 0 && looseUnscaled && ctrClass <= 0 { return 0 }
        return best
    }

    /// depois do fim da última fala os créditos podem durar mais do que creditsTailMs (Rocky IV: ~290 s): só para ORDENAR (nunca para aplicar escala)
    static let looseTailMs: Int64 = 330_000

    /// quão bem o fim da legenda explica a duração, a escala só como último recurso (ver SubtitlePre.endTier do Android): 0..4, -1 = não se sabe
    static func endTier(_ realMs: Int64, _ subEndMs: Int64, _ subFps: Int) -> Int {
        if realMs < SourceVersion.minRealMs || subEndMs <= 0 { return -1 }
        let tol = Double(SourceVersion.tolMs(realMs))
        var us = false, ul = false, ss = false, sl = false
        for r in SourceVersion.subRatios(subFps) {
            let d = Double(realMs) - Double(subEndMs) * r
            let strict = d >= -tol && d <= Double(SourceVersion.creditsTailMs), loose = d >= -tol && d <= Double(looseTailMs)
            if abs(r - 1.0) < 0.0015 { us = us || strict; ul = ul || loose } else { ss = ss || strict; sl = sl || loose }
        }
        return us ? 0 : ul ? 1 : ss ? 2 : sl ? 3 : 4
    }

    /// com o fps real do contentor (ctrClass) e a escala PROVADA pelo consenso (proven; 0 = sem prova): ver SubtitlePre.endTier do Android
    static func endTier(_ realMs: Int64, _ subEndMs: Int64, _ subFps: Int, _ ctrClass: Int, _ proven: Double) -> Int {
        if realMs < SourceVersion.minRealMs || subEndMs <= 0 { return -1 }
        let tol = Double(SourceVersion.tolMs(realMs))
        if proven > 0 {
            let d = Double(realMs) - Double(subEndMs) * proven
            let strict = d >= -tol && d <= Double(SourceVersion.creditsTailMs), loose = d >= -tol && d <= Double(looseTailMs)
            let unity = abs(proven - 1.0) < 0.0015
            return unity ? (strict ? 0 : (loose ? 1 : 4)) : (strict ? 2 : (loose ? 3 : 4))
        }
        var us = false, ul = false, ss = false, sl = false
        for r in SourceVersion.subRatios(subFps) {
            let d = Double(realMs) - Double(subEndMs) * r
            let strict = d >= -tol && d <= Double(SourceVersion.creditsTailMs), loose = d >= -tol && d <= Double(looseTailMs)
            if abs(r - 1.0) < 0.0015 { us = us || strict; ul = ul || loose } else { ss = ss || strict; sl = sl || loose }
        }
        if !us && ul && ss && ctrClass > 0 {
            let dc = HeaderInfo.fpsClassOf(subFps)
            if dc != 0 && dc != ctrClass { return 2 }
        }
        return us ? 0 : (ul ? 1 : (ss ? 2 : (sl ? 3 : 4)))
    }

    static func tierAdj(_ tier: Int) -> Double {
        switch tier { case 0: return -0.05; case 1: return -0.03; case 2: return -0.01; case 3: return 0.01; case 4: return 0.04; default: return 0 }
    }

    static func refBonus(_ tier: Int) -> Double {
        switch tier { case 0: return 2.0; case 1: return 1.5; case 2: return 0.5; default: return 0 }
    }

    static func scoreAdj(_ fit: Int) -> Double { fit > 0 ? -0.04 : fit < 0 ? 0.04 : 0 }
    static func hashFirst(_ hash: Bool, _ fit: Int) -> Bool { hash && fit >= 0 }

    static func bestIndex(_ realMs: Int64, _ ends: [Int64], _ fps: [Int]?, _ hash: [Bool]) -> Int {
        var row = [Int](repeating: 0, count: ends.count)
        for j in 0..<ends.count { row[j] = durFit(realMs, ends[j], fps != nil && j < fps!.count ? fps![j] : 0) }
        return SourceVersion.bestSub(row, hash: hash)
    }

    // ---------- fonte de outra versão ANTES de tocar ----------
    static func preVersionWorth(_ realMs: Int64, _ ends: [Int64], _ fps: [Int], anyHash: Bool, series: Bool) -> Bool {
        if series || anyHash || ends.count < 2 { return false }
        return SourceVersion.worthAsking(realMs, ends, fps, series: false, subOk: false)
    }

    static func swapTargetOk(_ fitExpected: Int) -> Bool { fitExpected > 0 }

    // ---------- 3) verificação a meio ----------
    static func midDue(_ posMs: Int64, _ durMs: Int64, done: Bool) -> Bool {
        if done || durMs < midMinDurationMs || posMs <= 0 { return false }
        let f = Double(posMs) / Double(durMs)
        return f >= midFrom && f <= midTo
    }

    static func midSecondWindow(_ firstMs: Int64, _ durMs: Int64) -> Int64 {
        let p = firstMs + 150_000
        return Double(p) <= Double(durMs) * 0.60 ? p : -1
    }

    static func midApply(change: Bool, windows: Int, jumpMs: Double, hasGap: Bool) -> Bool {
        return change && windows >= 2 && hasGap && abs(jumpMs) <= 120_000
    }
}
