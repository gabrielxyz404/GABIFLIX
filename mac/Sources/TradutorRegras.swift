import Foundation
import CryptoKit

/// Regras puras da tradução no aparelho (paridade com android/.../TradutorRegras.java): provadas em mac/tests/subtranslate.
enum TradutorRegras {
    static let minCues = 40

    /// as línguas para que se traduz (a de partida é sempre a inglesa) -> o código com que os addons a marcam. O português do Mac é o do Brasil
    private static let codes = ["pt": "pob", "es": "spa", "fr": "fre", "de": "ger", "it": "ita"]
    static func target(_ lang: String) -> Bool { return codes[lang] != nil }
    static func code(_ lang: String) -> String { return codes[lang] ?? "pob" }
    static func looks(_ lang: String, _ t: String) -> Bool { return lang == "pt" ? SubtitleText.looksPortuguese(t) : SubtitleText.looks(lang, t) }
    /// o nome da faixa traduzida no menu
    static func label(_ lang: String) -> String { return lang == "pt" ? SubTranslate.label : TrackMemory.langName(lang) + " (tradução no aparelho)" }
    /// a fala do motor de mentira dos testes, na língua pedida
    static func fakeLine(_ lang: String) -> String {
        switch lang {
        case "es": return "Usted no sabe lo que ella hizo por nosotros, pero también está todo muy bien"
        case "fr": return "Vous ne savez pas ce qu'elle a fait pour nous, mais tout va très bien avec elle"
        case "de": return "Sie wissen nicht, was sie für uns getan hat, aber es ist auch alles gut mit ihr"
        case "it": return "Lei non sa che cosa ha fatto per noi, ma anche questo va molto bene con lei"
        default: return "Você não sabe o que ela fez para nós, mas também está tudo bem"
        }
    }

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

    /// o fim de um pedido da pessoa, em palavras simples
    static func plainReason(_ result: String) -> String {
        switch result {
        case "sem_fonte_en": return "Não encontrei uma legenda em inglês que dê para traduzir"
        case "outro_video": return "Este vídeo parece ser outro episódio ou outra série: não há legenda certa para traduzir"
        case "indisponivel": return "Este Mac não consegue traduzir: precisa do macOS 15 ou mais recente, com essa língua disponível"
        default: return "Não consegui traduzir a legenda. Tenta outra vez"
        }
    }

    /// A inglesa do addon (um ficheiro, um pedido) com os tempos DESTE vídeo, provados contra o índice da inglesa embutida (só horas, sem texto); nil = não é a mesma versão.
    static func fitToIndex(_ en: String?, _ index: [Int64]?) -> String? {
        guard let en = en, let index = index, index.count >= minCues, isEnglishSrt(en) else { return nil }
        let st = SubtitleAlign.alignStarts(en)
        if st.count < minCues || Double(st.count) < 0.6 * Double(index.count) || Double(st.count) > 1.7 * Double(index.count) { return nil }
        if SubtitleAlign.sameTiming(st, index) && hits(st, index) >= 0.85 { return en }
        let f = SubtitleAlign.align(index, st)
        if f.cuts != nil || f.sparse || f.sparseRef || f.coverage < 0.9 { return nil }
        let moved = J.str(SubtitleAlign.transform(J.u16(en), f.scale, f.offsetMs))
        let ms = SubtitleAlign.alignStarts(moved)
        return hits(ms, index) >= 0.85 && SubtitleAlign.sameTiming(ms, index) ? moved : nil
    }

    private static func hits(_ a: [Int64], _ b: [Int64]) -> Double { return Double(SubtitleAlign.matchesTol(b, a, 0, 500)) / Double(max(1, min(a.count, b.count))) }

    /// a saída tem de ser da língua pedida e cada fala dela tem de ter os tempos de uma fala da inglesa, pela mesma ordem (>= 95% das falas); nil = boa
    static func validate(_ enSrt: String, _ ptSrt: String, _ lang: String = "pt") -> String? {
        let a = SubTranslate.parse(enSrt), b = SubTranslate.parse(ptSrt)
        if b.count < minCues || Double(b.count) < 0.95 * Double(a.count) { return "poucas falas (\(b.count) de \(a.count))" }
        var i = 0
        for e in b {
            while i < a.count && (a[i].startMs != e.startMs || a[i].endMs != e.endMs) { i += 1 }
            if i >= a.count { return "os tempos não são os da inglesa" }
            i += 1
        }
        if !looks(lang, ptSrt) { return "o resultado não parece \(TrackMemory.langInPt(lang))" }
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
    /// não caducam; só saem as usadas há mais tempo quando passam de maxFiles (~80 KB cada)
    static let maxFiles = 1500

    /// as traduções feitas antes desta versão estavam na cache do sistema: passam para o sítio definitivo
    static func adopt(from old: URL, to store: URL) {
        let fm = FileManager.default
        let fs = ((try? fm.contentsOfDirectory(at: old, includingPropertiesForKeys: nil)) ?? []).filter { $0.pathExtension == "srt" }
        if fs.isEmpty { return }
        try? fm.createDirectory(at: store, withIntermediateDirectories: true)
        for f in fs {
            let to = store.appendingPathComponent(f.lastPathComponent)
            if fm.fileExists(atPath: to.path) { try? fm.removeItem(at: f) } else { try? fm.moveItem(at: f, to: to) }
        }
    }

    static func key(title: String, file: String, enId: String, engineId: String) -> String {
        let d = Insecure.SHA1.hash(data: Data((title + "\n" + file + "\n" + enId + "\n" + engineId).utf8))
        return d.map { String(format: "%02x", $0) }.joined()
    }

    static func get(_ dir: URL, _ key: String) -> String? {
        let f = dir.appendingPathComponent(key + ".srt")
        guard let s = try? String(contentsOf: f, encoding: .utf8) else { return nil }
        try? FileManager.default.setAttributes([.modificationDate: Date()], ofItemAtPath: f.path)
        return s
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
