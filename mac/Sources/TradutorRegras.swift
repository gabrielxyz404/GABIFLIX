import Foundation
import CryptoKit

/// Regras puras da tradução no aparelho (paridade com android/.../TradutorRegras.java): provadas em mac/tests/subtranslate.
enum TradutorRegras {
    static let minCues = 40

    /// a definição vem do site pelo extra "traducao"; ausente = ligada
    static func settingOn(_ v: Bool?) -> Bool { return v ?? true }

    /// é uma legenda com falas e NÃO é portuguesa (a inglesa que se traduz)
    static func isEnglishSrt(_ t: String?) -> Bool {
        guard let t = t else { return false }
        return SubTranslate.parse(t).count >= minCues && !SubtitleText.looksPortuguese(t)
    }

    /// duas listas de inícios "concordam" se 90% das falas de uma têm outra da segunda a menos de 2 s (a mesma versão do filme; outra versão desvia dezenas de segundos)
    static func agree(_ a: [Int64]?, _ b: [Int64]?) -> Bool {
        guard let a = a, let b = b, a.count >= minCues, b.count >= minCues else { return false }
        var j = 0, ok = 0
        for x in a {
            while j + 1 < b.count && b[j + 1] <= x { j += 1 }
            var d = abs(b[j] - x)
            if j + 1 < b.count { d = min(d, abs(b[j + 1] - x)) }
            if d <= 2000 { ok += 1 }
        }
        return Double(ok) >= 0.9 * Double(a.count)
    }

    /// a saída tem de ser português e cada fala dela tem de ter os tempos de uma fala da inglesa, pela mesma ordem (>= 95% das falas); nil = boa
    static func validate(_ enSrt: String, _ ptSrt: String) -> String? {
        let a = SubTranslate.parse(enSrt), b = SubTranslate.parse(ptSrt)
        if b.count < minCues || Double(b.count) < 0.95 * Double(a.count) { return "poucas falas (\(b.count) de \(a.count))" }
        var i = 0
        for e in b {
            while i < a.count && (a[i].startMs != e.startMs || a[i].endMs != e.endMs) { i += 1 }
            if i >= a.count { return "os tempos não são os da inglesa" }
            i += 1
        }
        if !SubtitleText.looksPortuguese(ptSrt) { return "o resultado não parece português" }
        return nil
    }
}

/// caixa para devolver um valor de uma tarefa assíncrona (o Swift não deixa mudar uma variável local de dentro dela)
final class TrBox<T>: @unchecked Sendable {
    var value: T
    init(_ v: T) { value = v }
}

/// cache das traduções: uma por (título, ficheiro, legenda inglesa, motor); nunca guarda endereços nem títulos em claro (a chave é um SHA-1)
enum TradutorCache {
    static let maxAge: TimeInterval = 90 * 86_400, maxFiles = 60

    static func key(title: String, file: String, enId: String, engineId: String) -> String {
        let d = Insecure.SHA1.hash(data: Data((title + "\n" + file + "\n" + enId + "\n" + engineId).utf8))
        return d.map { String(format: "%02x", $0) }.joined()
    }

    static func get(_ dir: URL, _ key: String) -> String? {
        let f = dir.appendingPathComponent(key + ".srt")
        guard let at = try? FileManager.default.attributesOfItem(atPath: f.path), let m = at[.modificationDate] as? Date, Date().timeIntervalSince(m) < maxAge else { return nil }
        return try? String(contentsOf: f, encoding: .utf8)
    }

    static func put(_ dir: URL, _ key: String, _ srt: String) {
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let tmp = dir.appendingPathComponent(key + ".tmp"), dst = dir.appendingPathComponent(key + ".srt")
        guard (try? Data(srt.utf8).write(to: tmp)) != nil else { return }
        try? FileManager.default.removeItem(at: dst)
        try? FileManager.default.moveItem(at: tmp, to: dst)
        let fs = ((try? FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: [.contentModificationDateKey])) ?? []).filter { $0.pathExtension == "srt" }
        let sorted = fs.sorted { ((try? $0.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate) ?? .distantPast) > ((try? $1.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate) ?? .distantPast) }
        if sorted.count > maxFiles { for f in sorted[maxFiles...] { try? FileManager.default.removeItem(at: f) } }
    }
}
