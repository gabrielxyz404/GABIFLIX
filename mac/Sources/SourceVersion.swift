import Foundation

/// "Fonte de outra versão" (porte de SourceVersion.java; mesmos vetores em tools/versao-fonte/vectors.txt). A duração REAL do ficheiro (do cabeçalho, antes de tocar, ou do leitor)
/// não é explicada pelo runtime do catálogo nem pelo fim das legendas candidatas, sob nenhuma razão de fps conhecida. Caso real: "Rocky IV" (1985, 91 min) servido com o recorte de
/// 2021 (5632 s). Lógica pura e genérica; nunca decide sozinha uma troca (quem chama junta a recusa do áudio e as regras de segurança).
enum SourceVersion {
    static let minExpectedMs: Int64 = 30 * 60_000
    static let minRealMs: Int64 = 10 * 60_000
    static let absTolMs: Int64 = 90_000
    static let relTol = 0.015
    static let creditsTailMs: Int64 = 150_000
    static let fileFps: [Int] = [23976, 24000, 25000]
    /// ficheiro / runtime nominal: ao ritmo do filme ou acelerado para PAL. O sentido contrário (4 % mais longo) é a assinatura de outro recorte
    static let expectedRatios: [Double] = [1.0, 23.976 / 25.0, 24.0 / 25.0]
    static let unknownSubRatios: [Double] = [1.0, 23.976 / 25.0, 24.0 / 25.0]
    static let message = "Esta fonte parece ser outra versão do filme; as legendas podem não acertar. Outra fonte"

    /// Math.round do Java (meio para cima)
    static func jround(_ x: Double) -> Int64 { Int64((x + 0.5).rounded(.down)) }

    static func tolMs(_ realMs: Int64) -> Int64 { max(absTolMs, jround(relTol * Double(realMs))) }

    static func explainedByExpected(_ realMs: Int64, _ expectedMs: Int64) -> Bool {
        if realMs <= 0 || expectedMs <= 0 { return false }
        let tol = Double(tolMs(realMs))
        for r in expectedRatios where abs(Double(realMs) - Double(expectedMs) * r) <= tol { return true }
        return false
    }

    static func subRatios(_ fps: Int) -> [Double] {
        if fps <= 0 { return unknownSubRatios }
        return fileFps.map { Double(fps) / Double($0) } + [1.0]
    }

    static func explainedBySub(_ realMs: Int64, _ subEndMs: Int64, _ fps: Int) -> Bool {
        if realMs <= 0 || subEndMs <= 0 { return false }
        let tol = Double(tolMs(realMs))
        for r in subRatios(fps) {
            let diff = Double(realMs) - Double(subEndMs) * r
            if diff >= -tol && diff <= Double(creditsTailMs) { return true }
        }
        return false
    }

    static func explainedByAnySub(_ realMs: Int64, _ ends: [Int64], _ fps: [Int]) -> Bool {
        for (i, e) in ends.enumerated() where explainedBySub(realMs, e, i < fps.count ? fps[i] : 0) { return true }
        return false
    }

    static func worthAsking(_ realMs: Int64, _ ends: [Int64], _ fps: [Int], series: Bool, subOk: Bool) -> Bool {
        if series || subOk || realMs < minRealMs || ends.isEmpty { return false }
        return !explainedByAnySub(realMs, ends, fps)
    }

    static func otherVersion(_ realMs: Int64, _ expectedMs: Int64, _ ends: [Int64], _ fps: [Int], series: Bool, subOk: Bool) -> Bool {
        if series || subOk || realMs < minRealMs || expectedMs < minExpectedMs { return false }
        if explainedByExpected(realMs, expectedMs) { return false }
        return !explainedByAnySub(realMs, ends, fps)
    }

    // ---------- textos do motor de áudio ----------
    static func audioRefusedText(_ s: String?) -> Bool {
        guard let s = s else { return false }
        return s.hasPrefix("Sem confiança: o áudio não confirma") || s.hasPrefix("Já conferida pelo áudio: sem confiança nesta legenda")
    }
    static func audioAcceptedText(_ s: String?) -> Bool {
        guard let s = s else { return false }
        return s.hasPrefix("Legenda conferida pelo áudio") || s.hasPrefix("Legenda acertada pelo áudio") || s.hasPrefix("Mantive o seu ajuste manual")
    }

    // ---------- marcas de outra versão no nome ----------
    private static let markRegex = try! NSRegularExpression(
        pattern: "(?<![a-z0-9])(director'?s?[ ._-]?cut|extended|unrated|uncut|final[ ._-]?cut|redux|ultimate[ ._-]?(cut|edition)|special[ ._-]?edition|vs\\.?|versus|remaster(ed)?|imax)(?![a-z0-9])", options: [])

    private static func norm(_ x: String?) -> String { (x ?? "").lowercased().replacingOccurrences(of: "\u{2019}", with: "'").replacingOccurrences(of: "_", with: " ") }

    static func versionMark(_ srcText: String?, _ catalogTitle: String?) -> String {
        let s = norm(srcText), t = norm(catalogTitle)
        let ns = s as NSString
        for m in markRegex.matches(in: s, options: [], range: NSRange(location: 0, length: ns.length)) {
            var g = ns.substring(with: m.range(at: 1))
            if g == "vs." { g = "vs" }
            if !t.contains(g.replacingOccurrences(of: ".", with: " ").trimmingCharacters(in: .whitespaces)) { return g }
        }
        return ""
    }

    // ---------- matriz fonte x legenda ----------
    static func fit(_ realMs: Int64, _ subEndMs: Int64, _ fps: Int) -> Int {
        if realMs < minRealMs || subEndMs <= 0 { return 0 }
        return explainedBySub(realMs, subEndMs, fps) ? 1 : -1
    }

    static func fitExpected(_ realMs: Int64, _ expectedMs: Int64) -> Int {
        if realMs < minRealMs || expectedMs < minExpectedMs { return 0 }
        return explainedByExpected(realMs, expectedMs) ? 1 : -1
    }

    static func matrix(_ real: [Int64], _ ends: [Int64], _ fps: [Int], series: Bool) -> [[Int]] {
        var m = [[Int]](repeating: [Int](repeating: 0, count: ends.count), count: real.count)
        if series { return m }
        for i in 0..<real.count { for j in 0..<ends.count { m[i][j] = fit(real[i], ends[j], j < fps.count ? fps[j] : 0) } }
        return m
    }

    private static func bad(_ row: [Int], _ real: Int64, _ expected: Int64) -> Bool {
        if real <= 0 { return false }
        var allNo = !row.isEmpty
        for v in row { if v > 0 { return false }; if v != -1 { allNo = false } }
        return allNo || fitExpected(real, expected) < 0
    }

    static func preferCompatible(_ m: [[Int]], _ real: [Int64], _ expected: Int64, samePool: [Bool]?) -> Int {
        if m.isEmpty { return -1 }
        if !bad(m[0], real[0], expected) { return -1 }
        for i in 1..<max(1, m.count) where i < m.count {
            if let p = samePool, !p[i] { continue }
            if m[i].contains(where: { $0 > 0 }) && fitExpected(real[i], expected) >= 0 { return i }
        }
        return -1
    }

    static func compatibleSubs(_ row: [Int]) -> [Int] {
        let ok = row.indices.filter { row[$0] >= 0 }
        return ok.isEmpty ? Array(row.indices) : ok
    }

    static func bestSub(_ row: [Int], hash: [Bool]?) -> Int {
        var best = -1
        for j in row.indices where row[j] > 0 {
            if best < 0 || ((hash?[j] ?? false) && !(hash?[best] ?? false)) { best = j }
        }
        return best
    }

    static func mapPosition(_ posMs: Int64, _ realMs: Int64, _ expectedMs: Int64) -> Int64 {
        if posMs <= 0 || realMs <= 0 || expectedMs <= 0 { return max(0, posMs) }
        let k = Double(expectedMs) / Double(realMs)
        if k < 0.85 || k > 1.15 { return posMs }
        return jround(Double(posMs) * k)
    }

    /// as fontes alternativas, da melhor para a pior: mesma qualidade, ainda não tentadas, sem marca de outra versão, de outro addon/grupo; empates mantêm a ordem de chegada
    static func rankedAlternatives(cur: EpisodeFlow.Src, cands: [EpisodeFlow.Src], triedIds: Set<String>, triedUrls: Set<String>, catalogTitle: String) -> [EpisodeFlow.Src] {
        var out: [(EpisodeFlow.Src, Int)] = []
        for c in cands {
            if c.url.isEmpty || triedUrls.contains(c.url) || triedIds.contains(EpisodeFlow.identity(c)) { continue }
            let sim = EpisodeFlow.similarity(cur, c)
            if sim < 0 { continue }
            var s = 0
            if !versionMark(c.name + " " + c.title + " " + c.filename, catalogTitle).isEmpty { s -= 200 }
            if cur.addon != c.addon { s += 25 }
            let gc = EpisodeFlow.group(cur), gd = EpisodeFlow.group(c)
            if !gc.isEmpty && gc != gd { s += 30 }
            if cur.size > 0 && c.size > 0 && c.size == cur.size { s -= 100 }
            s += sim / 4
            if s < -150 { continue }
            var at = out.count
            while at > 0 && out[at - 1].1 < s { at -= 1 }
            out.insert((c, s), at: at)
        }
        return out.map { $0.0 }
    }
}
