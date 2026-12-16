import Foundation

/// Tradução de uma legenda inglesa para português NO APARELHO (Mac): lê o SRT, tira as marcações, pede a tradução a um motor, repõe as marcações e devolve
/// um SRT com EXATAMENTE os tempos da inglesa (o motor de sincronização trata a traduzida como qualquer outra candidata). Paridade com android/.../SubTranslate.java.
/// Motor do Mac: framework Translation da Apple (macOS 15+), tudo no dispositivo (AppleTranslator.swift). Quando usar: ver MacTradutor.swift.
enum SubTranslate {
    /// definição "Tradução no aparelho" (UserDefaults, ligada por omissão; o site manda o valor com cada vídeo, ver FlowExtras.traducao)
    static var enabled: Bool { UserDefaults.standard.object(forKey: "traducaoLegendas") == nil ? true : UserDefaults.standard.bool(forKey: "traducaoLegendas") }
    /// o framework Translation da Apple só traduz para o português do Brasil: o rótulo di-lo
    static let label = "PT-BR (tradução no aparelho)"

    /// de onde veio a legenda inglesa traduzida, por ordem de preferência: a embutida no próprio ficheiro de vídeo herda tempos certos desde o 1.º fotograma
    enum Source: String { case embedded = "embutida", hash = "hash", consensus = "consenso" }

    /// a melhor fonte disponível (embutida > hash > consenso com o áudio); nil se não há nenhuma
    static func pickSource(embeddedEn: Bool, hashEn: Bool, consensusEn: Bool) -> Source? {
        if embeddedEn { return .embedded }
        if hashEn { return .hash }
        return consensusEn ? .consensus : nil
    }

    /// as duas listas têm as mesmas falas (nº, início e fim em ms, por ordem): é a prova de que a traduzida herda os tempos da inglesa
    static func sameTimes(_ a: [Entry], _ b: [Entry]) -> Bool {
        if a.count != b.count { return false }
        for i in 0..<a.count where a[i].startMs != b[i].startMs || a[i].endMs != b[i].endMs { return false }
        return true
    }

    final class Entry {
        let index: Int
        let startMs: Int64, endMs: Int64
        let raw: String
        let plain: String
        let italic: Bool
        let music: Bool
        var translated: String? = nil
        init(index: Int, startMs: Int64, endMs: Int64, raw: String) {
            self.index = index; self.startMs = startMs; self.endMs = endMs; self.raw = raw
            let t = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            let firstClose = t.range(of: "<i>", range: t.index(t.startIndex, offsetBy: min(3, t.count))..<t.endIndex)
            self.italic = t.hasPrefix("<i>") && t.hasSuffix("</i>") && firstClose == nil
            let p = SubTranslate.stripTags(raw)
            let ls = p.components(separatedBy: "\n")
            var dashes = 0
            for l in ls where l.trimmingCharacters(in: .whitespaces).hasPrefix("-") { dashes += 1 }
            let dialog = dashes >= 2
            var sb = ""
            for l in ls {
                let s = l.trimmingCharacters(in: .whitespaces)
                if s.isEmpty { continue }
                if !sb.isEmpty { sb += dialog ? "\n" : " " }
                sb += s
            }
            self.plain = sb
            let letters = sb.contains { $0.isLetter }
            self.music = !letters || (sb.contains("♪") && !SubTranslate.hasWordsOutsideNotes(sb))
        }
    }

    static func hasWordsOutsideNotes(_ s: String) -> Bool {
        var words = 0
        for w in s.replacingOccurrences(of: "♪", with: " ").split(whereSeparator: { $0 == " " || $0 == "\n" || $0 == "\t" }) {
            if let c = w.first, c.isLetter { words += 1 }
        }
        return words >= 3
    }

    /// tira <tags> e {\ass}
    static func stripTags(_ s: String) -> String {
        let c = Array(s)
        var out = ""
        var i = 0
        while i < c.count {
            if c[i] == "<" {
                var e = i + 1
                while e < c.count && c[e] != ">" && e - i <= 12 { e += 1 }
                if e < c.count && c[e] == ">" && e > i { i = e + 1; continue }
            } else if c[i] == "{" && i + 1 < c.count && c[i + 1] == "\\" {
                var e = i + 1
                while e < c.count && c[e] != "}" && e - i <= 40 { e += 1 }
                if e < c.count && c[e] == "}" { i = e + 1; continue }
            }
            out.append(c[i])
            i += 1
        }
        return out
    }

    static func ts(_ str: String) -> Int64 {
        var s = str.trimmingCharacters(in: .whitespaces)
        if let sp = s.firstIndex(of: " ") { s = String(s[s.startIndex..<sp]) }
        let p = s.replacingOccurrences(of: ".", with: ",").split(whereSeparator: { $0 == ":" || $0 == "," }).map { String($0).trimmingCharacters(in: .whitespaces) }
        if p.count != 4 { return -1 }
        guard let h = Int64(p[0]), let m = Int64(p[1]), let sec = Int64(p[2]), let ms = Int64(p[3]) else { return -1 }
        return h * 3_600_000 + m * 60_000 + sec * 1000 + ms
    }

    static func fmt(_ ms: Int64) -> String {
        return String(format: "%02ld:%02ld:%02ld,%03ld", Int(ms / 3_600_000), Int(ms / 60_000 % 60), Int(ms / 1000 % 60), Int(ms % 1000))
    }

    static func parse(_ srt: String) -> [Entry] {
        var out: [Entry] = []
        var text = srt
        if text.hasPrefix("\u{FEFF}") { text.removeFirst() }
        let lines = text.replacingOccurrences(of: "\r\n", with: "\n").replacingOccurrences(of: "\r", with: "\n").components(separatedBy: "\n")
        var i = 0
        while i < lines.count {
            guard let r = lines[i].range(of: "-->") else { i += 1; continue }
            let a = ts(String(lines[i][lines[i].startIndex..<r.lowerBound])), b = ts(String(lines[i][r.upperBound...]))
            i += 1
            var body: [String] = []
            while i < lines.count && !lines[i].trimmingCharacters(in: .whitespaces).isEmpty && !lines[i].contains("-->") {
                body.append(lines[i]); i += 1
            }
            if a >= 0 && b >= a && !body.isEmpty { out.append(Entry(index: out.count, startMs: a, endMs: b, raw: body.joined(separator: "\n"))) }
        }
        return out
    }

    /// duas linhas equilibradas se passar de 42 letras; repõe o itálico
    static func rewrap(_ t: String, _ italic: Bool) -> String {
        var s = t.trimmingCharacters(in: .whitespacesAndNewlines)
        if !s.contains("\n") && s.count > 42 {
            let c = Array(s)
            let mid = c.count / 2
            var best = -1
            var d = 0
            while d < mid {
                if mid - d > 0 && c[mid - d] == " " { best = mid - d; break }
                if mid + d < c.count && c[mid + d] == " " { best = mid + d; break }
                d += 1
            }
            if best > 0 { s = String(c[0..<best]) + "\n" + String(c[(best + 1)...]) }
        }
        return italic ? "<i>" + s.replacingOccurrences(of: "\n", with: "</i>\n<i>") + "</i>" : s
    }

    /// SRT só com as falas já traduzidas, mesmos tempos da original
    static func toSrt(_ es: [Entry]) -> String {
        var sb = ""
        var n = 0
        for e in es {
            var body: String
            if e.music { body = e.raw } else if let t = e.translated { body = rewrap(t, e.italic) } else { continue }
            if body.isEmpty { continue }
            n += 1
            sb += "\(n)\n\(fmt(e.startMs)) --> \(fmt(e.endMs))\n\(body)\n\n"
        }
        return sb
    }

    enum Reason { case none, noPt, noPtMatches }

    /// regra de produto (paridade com SubTranslate.decide do Android): (a) sem nenhuma PT e há EN; (b) há PT mas todas recusadas pelo motor de sincronização e há EN que bate com esta versão.
    static func decide(hasAnyPt: Bool, allPtRejected: Bool, anyEn: Bool, enMatchesThisVersion: Bool, enabled: Bool = SubTranslate.enabled) -> Reason {
        if !enabled { return .none }
        if !hasAnyPt { return anyEn ? .noPt : .none }
        if allPtRejected && enMatchesThisVersion { return .noPtMatches }
        return .none
    }

    struct Stats { var total = 0, translated = 0, skippedMusic = 0, failedBatches = 0; var ms = 0; var stopped = false }

    /// ordem de trabalho: da fala mais perto de startMs para a frente; depois do início até à posição
    static func order(_ es: [Entry], _ startMs: Int64) -> [Int] {
        var first = es.count
        for i in 0..<es.count where es[i].endMs >= startMs { first = i; break }
        return Array(first..<es.count) + Array(0..<first)
    }

    /// Traduz por lotes na ordem de `order`. Para ao passar `budgetMs` (0 = sem limite) ou quando `stop()` devolve true. Lote que falha deixa as falas por traduzir;
    /// 3 falhas seguidas param.
    /// `firstBatch`: tamanho do 1.º lote (os seguintes duplicam até `batch`): as primeiras falas saem logo, o resto vai em lotes grandes. `progress`(traduzidas, total) depois de cada lote.
    static func translate(_ es: [Entry], startMs: Int64, firstBatch: Int? = nil, batch: Int, budgetMs: Int, stop: () -> Bool, progress: ((Int, Int) -> Void)? = nil,
                          engine: ([String]) async throws -> [String]) async -> Stats {
        var st = Stats()
        st.total = es.count
        let t0 = DispatchTime.now().uptimeNanoseconds
        func elapsedMs() -> Int { return Int((DispatchTime.now().uptimeNanoseconds - t0) / 1_000_000) }
        let ord = order(es, startMs)
        var cur: [Entry] = []
        var fails = 0
        var p = 0
        var size = max(1, min(firstBatch ?? batch, batch))
        while p <= ord.count {
            if p < ord.count {
                let e = es[ord[p]]
                if e.music { st.skippedMusic += 1 } else { cur.append(e) }
            }
            let flush = cur.count >= size || (p == ord.count && !cur.isEmpty)
            p += 1
            if !flush { continue }
            if stop() || (budgetMs > 0 && elapsedMs() > budgetMs) { st.stopped = true; break }
            do {
                let dst = try await engine(cur.map { $0.plain })
                if dst.count != cur.count { throw NSError(domain: "SubTranslate", code: 1) }
                for i in 0..<dst.count {
                    let d = dst[i].trimmingCharacters(in: .whitespacesAndNewlines)
                    if !d.isEmpty { cur[i].translated = d; st.translated += 1 }
                }
                fails = 0
            } catch {
                st.failedBatches += 1
                fails += 1
                if fails >= 3 { st.stopped = true; break }
            }
            cur.removeAll()
            size = min(batch, size * 2)
            progress?(st.translated, st.total - st.skippedMusic)
        }
        st.ms = elapsedMs()
        return st
    }
}
