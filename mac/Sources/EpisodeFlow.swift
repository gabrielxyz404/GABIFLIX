import Foundation

/// Lógica pura (sem VLC, sem janela) do "próximo episódio" e da "fonte de reserva". Mesmos números e regras do EpisodeFlow.java do Android
/// (que tem os testes na JVM); aqui os testes ficam em mac/tests/episodeflow.
///  - qual é o episódio seguinte (nextEpisodeId); onde começam os créditos (creditsStart: capítulos, depois a cauda sem falas da legenda,
///    depois os últimos ~30 s); o cartão "Próximo episódio em 10 s" (Gate); que fonte do episódio seguinte é "a mesma" (matchNext), a próxima
///    fonte da mesma qualidade quando a atual caiu (fallback) e a mesma fonte com o link renovado (refresh); o áudio do mesmo idioma.
enum EpisodeFlow {
    static let countdownSeconds = 10

    // ---------- episódios ----------
    /// "tt123:1:2" -> ("tt123", 1, 2); nil se não for um episódio
    static func parseEpisodeId(_ id: String) -> (series: String, season: Int, episode: Int)? {
        let p = id.split(separator: ":", omittingEmptySubsequences: false).map(String.init)
        guard p.count >= 3, let s = Int(p[p.count - 2]), let e = Int(p[p.count - 1]) else { return nil }
        return (p[0..<(p.count - 2)].joined(separator: ":"), s, e)
    }

    static func seriesId(of videoId: String) -> String { parseEpisodeId(videoId)?.series ?? videoId }

    /// O episódio depois de cur (ordem de temporada e episódio; os "Especiais", temporada 0, só entram se cur também for especial).
    /// today = "yyyy-MM-dd" (UTC): episódios com estreia no futuro não contam. nil = não há próximo (ou não se sabe qual é).
    static func nextEpisodeId(videos: [[String: Any]]?, current: String, today: String?) -> String? {
        guard let videos = videos else { return nil }
        struct V { let id: String; let s: Int; let e: Int; let rel: String }
        var list: [V] = []
        for v in videos {
            guard let id = v["id"] as? String, !id.isEmpty else { continue }
            let s = (v["season"] as? NSNumber)?.intValue ?? -1
            let e = (v["episode"] as? NSNumber)?.intValue ?? (v["number"] as? NSNumber)?.intValue ?? -1
            if s < 0 || e < 0 { continue }
            list.append(V(id: id, s: s, e: e, rel: (v["released"] as? String) ?? (v["firstAired"] as? String) ?? ""))
        }
        guard let cur = list.first(where: { $0.id == current }) else { return nil }
        let special = cur.s == 0
        list.sort { $0.s != $1.s ? $0.s < $1.s : $0.e < $1.e }
        var seen = false
        for v in list {
            if !seen { if v.id == current { seen = true }; continue }
            if v.s == 0 && !special { continue }
            if let t = today, v.rel.count >= 10, String(v.rel.prefix(10)) > t { return nil }
            return v.id
        }
        return nil
    }

    // ---------- créditos ----------
    struct CreditsAt { let ms: Int64; let how: String }

    private static let creditsName = try! NSRegularExpression(
        pattern: "(^|[^a-z])(credits?|end ?credits?|ending|outro|cr[eé]ditos?|encerramento|closing)([^a-z]|$)|^\\s*end\\s*$", options: [.caseInsensitive])

    /// Onde começam os créditos finais (ms): capítulos com nome de créditos (depois da metade), senão a cauda sem falas da legenda (último diálogo + 4 s,
    /// quando depois dele sobra entre 45 s e 8 min), senão os últimos 30 s (2% da duração nos episódios longos, até 90 s).
    /// as linhas de quem fez a legenda (e a publicidade dos sites), que ficam muitas vezes no fim do ficheiro, já dentro dos créditos (igual a SubtitleText.MAKER do Android)
    private static let maker = try! NSRegularExpression(pattern: #"(?i)https?:|www\.|\.(com|org|net|tv)\b|opensubtitles|subscene|addic7ed|subtitles?( and sync(ed)?)? by|subtitles?\s*:|captions? by|captioned|sync(ed|hroni[sz]ed)?(,? .{0,20})? by|corrections? by|translated by|translation\s*:|transcripts? by|ripped by|encoded by|legendas?( e .{0,25})?( por\b|\s*:)|legendado|traduzido por|tradu[cç][aã]o( e .{0,25})?( de| por|\s*:)|revis[aã]o( de| por|\s*:)|sincroni[sz](ado|ação|a[cç][aã]o)( por|\s*:)|subt[ií]tulos( por|\s*:)|traducido por|untertitel( von|\s*:|ung)|übersetzung|sous-titres?( par|\s*:)|traduit par|traduction\s*:"#)
    private static let cueEnd = try! NSRegularExpression(pattern: #"-->\s*(?:(\d+):)?(\d{1,2}):(\d\d)[,.](\d{3})"#)

    /// o fim da última fala a sério (ms), sem as linhas de quem fez a legenda nem as que não têm texto; 0 = nenhuma. Só lê o fim do ficheiro
    static func speechEnd(_ text: String) -> Int64 {
        let t = String(text.suffix(16_000)).replacingOccurrences(of: "\r\n", with: "\n") as NSString
        let ms = cueEnd.matches(in: t as String, range: NSRange(location: 0, length: t.length))
        var best: Int64 = 0, any: Int64 = 0
        for (i, m) in ms.enumerated() {
            func n(_ g: Int) -> Int64 { m.range(at: g).location == NSNotFound ? 0 : Int64(t.substring(with: m.range(at: g))) ?? 0 }
            let end = ((n(1) * 60 + n(2)) * 60 + n(3)) * 1000 + n(4)
            any = max(any, end)
            let from = m.range.location + m.range.length
            var body = t.substring(with: NSRange(location: from, length: (i + 1 < ms.count ? ms[i + 1].range.location : t.length) - from))
            if i + 1 < ms.count, let nl = body.range(of: "\n", options: .backwards) { body = String(body[..<nl.lowerBound]) }   // a linha com o início da fala seguinte
            body = body.replacingOccurrences(of: #"<[^>]*>|\{[^}]*\}"#, with: "", options: .regularExpression)
            if maker.firstMatch(in: body, range: NSRange(location: 0, length: (body as NSString).length)) != nil || body.rangeOfCharacter(from: .letters) == nil { continue }
            best = max(best, end)
        }
        return best > 0 ? best : any
    }

    /// a da legenda em uso (0 = não se sabe), salvo se duas ou mais das outras concordam (até 6 s) num fim bem mais cedo: então a em uso tem linhas a mais nos créditos
    static func agreedEnd(_ mine: Int64, _ others: [Int64]) -> Int64 {
        var best: Int64 = 0, most = 1
        for a in others where a > 0 {
            let near = others.filter { $0 > 0 && abs($0 - a) <= 6000 }, last = near.max() ?? 0
            if near.count > most || (near.count == most && most > 1 && last > best) { most = near.count; best = last }
        }
        if best <= 0 { return mine }
        return mine <= 0 || mine - best > 20_000 ? best : mine
    }

    static func creditsStart(length: Int64, chapterNames: [String]?, chapterStarts: [Int64]?, lastCueEnd: Int64) -> CreditsAt {
        if let names = chapterNames, let starts = chapterStarts {
            for i in 0..<min(names.count, starts.count) {
                let n = names[i]
                if creditsName.firstMatch(in: n, options: [], range: NSRange(location: 0, length: (n as NSString).length)) == nil { continue }
                let st = starts[i]
                if st >= length / 2 && length - st >= 10_000 && length - st <= 15 * 60_000 { return CreditsAt(ms: st, how: "capítulo") }
            }
        }
        if lastCueEnd > 0 && lastCueEnd >= length / 2 {
            let tail = length - lastCueEnd
            if tail >= 45_000 && tail <= 8 * 60_000 { return CreditsAt(ms: min(lastCueEnd + 4000, length - 25_000), how: "legenda") }
        }
        let win = max(30_000, min(90_000, length / 50))
        return CreditsAt(ms: length - win, how: "fim")
    }

    // ---------- o cartão ----------
    /// Aparece quando o filme chega aos créditos (só em séries com próximo episódio e sem pausa da pessoa); depois de Cancelar não volta;
    /// recuar antes dos créditos esconde-o (e pode voltar). Puro: só números.
    struct Gate {
        var cancelled = false
        var shown = false
        var minLenMs: Int64 = 4 * 60_000
        enum Change { case none, show, hide }
        mutating func cancel() -> Bool { cancelled = true; let was = shown; shown = false; return was }
        mutating func step(time: Int64, length: Int64, credits: Int64, paused: Bool, enabled: Bool) -> Change {
            if !enabled || cancelled || length < minLenMs { return shown ? hide() : .none }
            let inCredits = time >= credits && time <= length + 2000
            if shown { return inCredits ? .none : hide() }
            if inCredits && !paused { shown = true; return .show }
            return .none
        }
        private mutating func hide() -> Change { shown = false; return .hide }
    }

    // ---------- fontes ----------
    struct Src {
        var addon = "", name = "", title = "", url = "", filename = ""
        var size: Int64 = 0
    }

    static func src(from s: [String: Any], addon: String) -> Src {
        var r = Src()
        r.addon = addon
        r.name = ((s["name"] as? String) ?? "").replacingOccurrences(of: "\n", with: " ").trimmingCharacters(in: .whitespaces)
        r.title = ((s["title"] as? String) ?? (s["description"] as? String) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let u = (s["url"] as? String) ?? ""
        r.url = u.hasPrefix("http") ? u : ""
        if let h = s["behaviorHints"] as? [String: Any] {
            r.filename = (h["filename"] as? String) ?? ""
            r.size = (h["videoSize"] as? NSNumber)?.int64Value ?? 0
        }
        if r.size <= 0 { r.size = sizeFromText(r.title) }
        if r.filename.isEmpty { r.filename = (r.title.components(separatedBy: "\n").first ?? "").trimmingCharacters(in: .whitespaces) }
        return r
    }

    private static let sizeRe = try! NSRegularExpression(pattern: "(\\d+(?:[.,]\\d+)?)\\s*(GiB|GB|MiB|MB)", options: [.caseInsensitive])

    static func sizeFromText(_ t: String) -> Int64 {
        let ns = t as NSString
        guard let m = sizeRe.firstMatch(in: t, options: [], range: NSRange(location: 0, length: ns.length)) else { return 0 }
        let num = ns.substring(with: m.range(at: 1)).replacingOccurrences(of: ",", with: ".")
        guard let v = Double(num) else { return 0 }
        let unit = ns.substring(with: m.range(at: 2)).lowercased()
        return Int64(v * (unit.hasPrefix("g") ? 1024.0 * 1024 * 1024 : 1024.0 * 1024))
    }

    static func sizeClass(_ bytes: Int64) -> Int {
        if bytes <= 0 { return -1 }
        let mb = bytes / (1024 * 1024)
        return mb < 700 ? 0 : mb < 2048 ? 1 : mb < 5120 ? 2 : mb < 12288 ? 3 : mb < 30720 ? 4 : 5
    }

    private static func blob(_ s: Src) -> String { (s.name + " " + s.title + " " + s.filename).lowercased() }

    static func height(_ s: Src) -> Int {
        let t = blob(s)
        if t.contains("2160") || t.contains("4k") || t.contains("uhd") { return 2160 }
        if t.contains("1440") { return 1440 }
        if t.contains("1080") { return 1080 }
        if t.contains("720") { return 720 }
        if t.contains("480") { return 480 }
        return 0
    }

    private static let groupBracket = try! NSRegularExpression(pattern: "^\\s*\\[([^\\]]{2,24})\\]")
    private static let groupDash = try! NSRegularExpression(pattern: "-([A-Za-z0-9]{2,12})(?:\\.[A-Za-z0-9]{2,4})?$")
    private static let notGroup = try! NSRegularExpression(pattern: "^(\\d{3,4}p|x26[45]|hevc|dl|rip|ray)$", options: [.caseInsensitive])

    /// o grupo de lançamento do nome do arquivo ("...x265-NTb.mkv" -> "ntb"; "[SubsPlease] Show - 03" -> "subsplease"); "" se não há
    static func group(_ s: Src) -> String {
        var f = s.filename.trimmingCharacters(in: .whitespaces)
        if let nl = f.firstIndex(of: "\n") { f = String(f[f.startIndex..<nl]).trimmingCharacters(in: .whitespaces) }
        let ns = f as NSString
        let full = NSRange(location: 0, length: ns.length)
        if let b = groupBracket.firstMatch(in: f, options: [], range: full) { return ns.substring(with: b.range(at: 1)).lowercased() }
        if let d = groupDash.firstMatch(in: f, options: [], range: full) {
            let g = ns.substring(with: d.range(at: 1))
            if notGroup.firstMatch(in: g, options: [], range: NSRange(location: 0, length: (g as NSString).length)) == nil { return g.lowercased() }
        }
        return ""
    }

    private static func tag(_ s: Src, _ opts: [String]) -> String {
        let t = blob(s).replacingOccurrences(of: ".", with: " ").replacingOccurrences(of: "-", with: " ").replacingOccurrences(of: "_", with: " ")
        for o in opts where t.contains(o) { return o }
        return ""
    }
    private static func sourceTag(_ s: Src) -> String { tag(s, ["remux", "blu ray", "bluray", "web dl", "webdl", "webrip", "hdtv", "bdrip"]).replacingOccurrences(of: " ", with: "") }
    private static func codecTag(_ s: Src) -> String {
        return tag(s, ["x265", "hevc", "h265", "x264", "h264", "av1"]).replacingOccurrences(of: "hevc", with: "x265").replacingOccurrences(of: "h265", with: "x265").replacingOccurrences(of: "h264", with: "x264")
    }
    private static func hdr(_ s: Src) -> Bool { let t = blob(s); return t.contains("hdr") || t.contains("dolby vision") || t.contains(" dv ") }

    /// nota de parecença (-1 = não serve: outra qualidade ou sem link direto)
    static func similarity(_ cur: Src, _ cand: Src) -> Int {
        if cand.url.isEmpty { return -1 }
        if height(cur) != height(cand) { return -1 }
        var s = 0
        let gc = group(cur), gd = group(cand)
        if !gc.isEmpty && gc == gd { s += 40 } else if gc.isEmpty && gd.isEmpty { s += 20 }
        if cur.addon == cand.addon { s += 20 }
        if !sourceTag(cur).isEmpty && sourceTag(cur) == sourceTag(cand) { s += 15 }
        if !codecTag(cur).isEmpty && codecTag(cur) == codecTag(cand) { s += 10 }
        if hdr(cur) == hdr(cand) { s += 10 }
        let a = sizeClass(cur.size), b = sizeClass(cand.size)
        if a >= 0 && b >= 0 { if a == b { s += 15 } else if abs(a - b) == 1 { s += 5 } else { s -= 10 } }
        return s
    }

    /// A fonte do próximo episódio que "é a mesma" (mesmo addon, qualidade, grupo e tamanho parecidos; nota mínima 60). nil = abre a janela normal de fontes.
    static func matchNext(cur: Src, cands: [Src]) -> Src? {
        var best: Src? = nil
        var bs = -1
        for c in cands where c.addon == cur.addon {
            let s = similarity(cur, c)
            if s > bs { bs = s; best = c }
        }
        return bs >= 60 ? best : nil
    }

    static func identity(_ s: Src) -> String {
        return s.addon + "|" + (s.filename.isEmpty ? s.title : s.filename).lowercased().trimmingCharacters(in: .whitespaces) + "|" + String(s.size)
    }

    /// o mesmo arquivo com o link renovado (os links do debrid expiram): mesmo addon e mesmo nome de arquivo
    static func refresh(cur: Src, cands: [Src]) -> Src? {
        let id = identity(cur)
        var best: Src? = nil
        for c in cands {
            if c.url.isEmpty || c.addon != cur.addon { continue }
            if identity(c) != id && !(cur.filename.count > 8 && cur.filename.caseInsensitiveCompare(c.filename) == .orderedSame) { continue }
            if c.url != cur.url { return c }
            if best == nil { best = c }
        }
        return best
    }

    /// a próxima fonte da MESMA qualidade ainda não tentada: a mais parecida primeiro, com bónus para outro addon
    static func fallback(cur: Src, cands: [Src], triedIds: Set<String>, triedUrls: Set<String>) -> Src? {
        var best: Src? = nil
        var bs = Int.min
        for c in cands {
            if c.url.isEmpty || triedUrls.contains(c.url) || triedIds.contains(identity(c)) { continue }
            var s = similarity(cur, c)
            if s < 0 { continue }
            if cur.addon != c.addon { s += 25 }
            if s > bs { bs = s; best = c }
        }
        return best
    }

    // ---------- áudio ----------
    private static let langs = ["portuguese", "português", "portugues", "brazil", "english", "inglês", "ingles", "japanese", "japonês", "spanish", "español", "french", "français", "german", "deutsch", "italian", "korean", "chinese", "russian", "hindi", "arabic", "turkish", "polish", "dutch", "swedish", "por", "eng", "jpn", "spa", "fre", "fra", "ger", "deu", "ita", "kor", "chi", "zho", "rus"]

    private static func canon(_ l: String) -> String {
        switch l {
        case "portuguese", "português", "portugues", "brazil", "por": return "pt"
        case "english", "inglês", "ingles", "eng": return "en"
        case "japanese", "japonês", "jpn": return "ja"
        case "spanish", "español", "spa": return "es"
        case "french", "français", "fre", "fra": return "fr"
        case "german", "deutsch", "ger", "deu": return "de"
        case "italian", "ita": return "it"
        case "korean", "kor": return "ko"
        case "chinese", "chi", "zho": return "zh"
        case "russian", "rus": return "ru"
        default: return l
        }
    }

    static func langOfTrackName(_ name: String) -> String {
        let t = name.lowercased()
        for l in langs {
            let pat = "(^|[^a-zà-ú])" + NSRegularExpression.escapedPattern(for: l) + "([^a-zà-ú]|$)"
            if t.range(of: pat, options: .regularExpression) != nil { return canon(l) }
        }
        return ""
    }

    /// qual das faixas (nomes) é a que a pessoa usava: o mesmo nome; senão o mesmo idioma; nil se nenhuma
    static func pickAudioByPreference(wanted: String?, names: [String]) -> Int? {
        guard let w = wanted else { return nil }
        if let i = names.firstIndex(of: w) { return i }
        let lang = langOfTrackName(w)
        if lang.isEmpty { return nil }
        return names.firstIndex { langOfTrackName($0) == lang }
    }
}
