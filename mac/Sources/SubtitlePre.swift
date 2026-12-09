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
        return (a == 23976 && b == 24000) || (a == 24000 && b == 23976)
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
        return Array(idx.prefix(Swift.max(0, max)))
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
