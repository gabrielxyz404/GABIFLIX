import Foundation

/// Vários addons de legendas do serviço de origem ao mesmo tempo (como o serviço de origem faz com os instalados), atrás de uma flag DESLIGADA. Igual a SubtitleAddons.java do Android.
///
/// - Fixo: OpenSubtitles v3 (o principal, com os prazos de hoje). Incluídos de origem: TugaSubs (PT-PT) e OpenSubtitles PRO (configuração pública sem segredos).
/// - Da conta do utilizador (account): todos os addons da coleção da conta que declaram o recurso "subtitles" para movie/series (o site calcula a lista [{n,b}] e passa-a ao
///   player em `subBases`). O endereço pode levar uma CHAVE PESSOAL (ex.: Auto-Subs): nunca vai para logs, relatórios, commits nem CI (scrub).
/// - Pedidos em paralelo, com videoHash/videoSize/filename. Os secundários têm prazo curto (extraTimeout, 3 s desde o início); se não chegarem, não entram.
/// - Só entram legendas PT (por/pob e variantes); outras línguas dos addons da conta são ignoradas (nem como referência de tempo).
/// - Deduplicação, depois a mesma escolha de hoje (SubtitlePre.order: hash, release, fps; PT-PT antes de PT-BR em empate), no máximo 5 PT no total.
/// - Legendas de addons de tradução por IA (ex.: Auto-Subs) ficam em SearchResult.ai, nunca no lote humano: só como último recurso (aiAllowed).
/// - Cada legenda leva o NOME do addon de origem (Found.origin), nunca o endereço.
enum SubtitleAddons {
    /// desligada até as provas (testes, Mac, emulador) e os números da bancada (tools/bancada-real, ramo bancada-real-run-fontes-1) serem vistos
    static let enabled = false
    /// só os testes: força a flag (nil = valor de `enabled`)
    static var testOverride: Bool? = nil
    static var isEnabled: Bool { return testOverride ?? enabled }

    static let extraTimeout: Double = 3

    struct Addon {
        let name: String
        let base: String
        let account: Bool     // vem da conta do utilizador (o endereço pode ter uma chave)
        let ai: Bool          // traduz por IA: só último recurso
    }

    static let osV3 = Addon(name: "OpenSubtitles", base: "https://opensubtitles-v3.strem.io", account: false, ai: false)
    /// TugaSubs: legendas só em PT-PT (filmes, séries e anime); sem configuração. Entra à frente do PRO (PT-PT antes de PT-BR).
    static let tugaSubs = Addon(name: "TugaSubs", base: "https://tugasubs.pt-pt.workers.dev", account: false, ai: false)
    /// {"langs":["portuguese","portuguese-br"],"source":"all","aiTranslated":false,"autoAdjustment":true} em base64: sem chaves nem conta
    static let osPro = Addon(name: "OpenSubtitles PRO",
                             base: "https://opensubtitlesv3-pro.dexter21767.com/eyJsYW5ncyI6WyJwb3J0dWd1ZXNlIiwicG9ydHVndWVzZS1iciJdLCJzb3VyY2UiOiJhbGwiLCJhaVRyYW5zbGF0ZWQiOmZhbHNlLCJhdXRvQWRqdXN0bWVudCI6dHJ1ZX0=", account: false, ai: false)

    /// os addons de legendas incluídos de origem (o primeiro é o principal)
    static var included: [Addon] { return [osV3, tugaSubs, osPro] }
    /// os que se perguntam de facto: com a flag desligada só o OpenSubtitles v3; os da CONTA entram sempre (requisito do utilizador)
    static var active: [Addon] { return isEnabled ? included : [osV3] }

    // ---------- addons da conta ----------
    private static func canonBase(_ b: String) -> String { return b.replacingOccurrences(of: "/+$", with: "", options: .regularExpression).lowercased() }

    private static func isAi(_ name: String) -> Bool {
        return name.range(of: #"auto[\s_-]?subs|translat|traduz|\bAI\b|\bIA\b"#, options: [.regularExpression, .caseInsensitive]) != nil
    }

    /// [(nome, endereço)] da conta (FlowExtras.subBases) -> addons, sem repetir os fixos/incluídos. Regista os endereços para o scrub.
    static func accountAddons(_ bases: [(name: String, base: String)]) -> [Addon] {
        var out: [Addon] = []
        var seen = Set(included.map { canonBase($0.base) })
        for b in bases {
            let name = b.name.trimmingCharacters(in: .whitespaces).isEmpty ? "Addon" : b.name.trimmingCharacters(in: .whitespaces)
            if !seen.insert(canonBase(b.base)).inserted { continue }
            out.append(Addon(name: name, base: b.base, account: true, ai: isAi(name)))
        }
        registerSecrets(out)
        return out
    }

    // ---------- chaves pessoais: nunca em logs ----------
    private static let secretLock = NSLock()
    private static var secretHosts = Set<String>()
    private static var secretPieces: [String] = []

    private static func registerSecrets(_ as_: [Addon]) {
        secretLock.lock(); defer { secretLock.unlock() }
        for a in as_ where a.account {
            guard let u = URL(string: a.base) else { continue }
            if let h = u.host?.lowercased() { secretHosts.insert(h) }
            if let q = u.query, !q.isEmpty, !secretPieces.contains(q) { secretPieces.append(q) }
            for seg in u.path.split(separator: "/") where seg.count >= 8 && !secretPieces.contains(String(seg)) { secretPieces.append(String(seg)) }   // segmentos longos = chaves/configuração pessoal
            if let user = u.user, !user.isEmpty { secretPieces.append(user) }
        }
    }

    /// tira do texto qualquer endereço de um addon da conta (e qualquer pedaço que seja chave/configuração dele). Idempotente; sem addons da conta registados, devolve o texto igual.
    static func scrub(_ s: String) -> String {
        secretLock.lock()
        let hosts = secretHosts, pieces = secretPieces
        secretLock.unlock()
        if hosts.isEmpty && pieces.isEmpty { return s }
        var out = s
        if !hosts.isEmpty, let re = try? NSRegularExpression(pattern: #"https?://[^\s"'<>)]+"#, options: [.caseInsensitive]) {
            let ns = out as NSString
            var res = "", last = 0
            for m in re.matches(in: out, options: [], range: NSRange(location: 0, length: ns.length)) {
                res += ns.substring(with: NSRange(location: last, length: m.range.location - last))
                let url = ns.substring(with: m.range)
                res += hosts.contains((URL(string: url)?.host ?? "").lowercased()) ? "<addon>" : url
                last = m.range.location + m.range.length
            }
            res += ns.substring(from: last)
            out = res
        }
        for p in pieces where !p.isEmpty { out = out.replacingOccurrences(of: p, with: "<chave>") }
        return out
    }

    // ---------- regra do último recurso (IA) ----------
    /// Mesma tabela de verdade de SubTranslate.decide (ramo legendas-traducao), sem a parte do inglês (aqui o addon já dá PT):
    /// (a) nenhuma PT humana; (b) há PT humana mas o motor de sincronização recusou todas. Qualquer outro caso: não. Quando o SubTranslate chegar à main, delega nele.
    static func aiAllowed(hasHumanPt: Bool, allHumanPtRejected: Bool) -> Bool { return !hasHumanPt || allHumanPtRejected }

    // ---------- pesquisa ----------
    private final class Slot {
        let lock = NSLock()
        var result: SubtitleSync.SearchResult?
        var doneMs = 0
    }

    /// `fetch(addon, primary)`: faz o pedido a UM addon (o principal com os prazos de hoje; os outros com prazo curto) e devolve o resultado já interpretado.
    static func searchAll(_ addons: [Addon], videoName: String?, extraTimeout: Double = SubtitleAddons.extraTimeout,
                          fetch: @escaping (Addon, Bool) -> SubtitleSync.SearchResult) -> SubtitleSync.SearchResult {
        let t0 = Date()
        let slots = addons.map { _ in Slot() }
        let sems = addons.map { _ in DispatchSemaphore(value: 0) }
        for (i, a) in addons.enumerated() {
            DispatchQueue.global(qos: .userInitiated).async {
                let r = fetch(a, i == 0)
                slots[i].lock.lock()
                slots[i].result = r
                slots[i].doneMs = Int(Date().timeIntervalSince(t0) * 1000)
                slots[i].lock.unlock()
                sems[i].signal()
            }
        }
        var rs: [SubtitleSync.SearchResult] = [], notes: [String] = []
        for (i, a) in addons.enumerated() {
            var state = "ok"
            if i == 0 {
                sems[i].wait()
            } else {
                let left = max(0, extraTimeout - Date().timeIntervalSince(t0))
                if sems[i].wait(timeout: .now() + left) == .timedOut { state = "tempo esgotado" }
            }
            slots[i].lock.lock()
            let r = state == "ok" ? (slots[i].result ?? SubtitleSync.SearchResult()) : SubtitleSync.SearchResult()
            let ms = slots[i].doneMs
            slots[i].lock.unlock()
            if state == "ok" && !r.ok { state = "sem resposta" }
            rs.append(r)
            // só o NOME do addon (nunca o endereço)
            notes.append("\(a.name)=\(r.pt.count) PT/\(r.total)" + (r.pt.isEmpty && !r.ai.isEmpty ? " (IA \(r.ai.count))" : "") + " (\(state == "ok" ? "\(ms) ms" : state))")
        }
        let m = merge(rs, addons, videoName: videoName)
        // último recurso: sem NENHUMA PT humana, as traduzidas por IA (ex.: Auto-Subs) passam a ser as candidatas
        let usouIa = m.pt.isEmpty && !m.ai.isEmpty
        if usouIa { m.pt.append(contentsOf: m.ai) }
        m.note = "addons de legendas: " + notes.joined(separator: ", ") + " -> \(m.pt.count) PT" + (m.ai.isEmpty ? "" : ", \(m.ai.count) IA (último recurso" + (usouIa ? ", usada" : ", não usada") + ")")
        return m
    }

    private static func canonUrl(_ u: String) -> String {
        var s = u
        if let q = s.firstIndex(of: "?") { s = String(s[s.startIndex..<q]) }
        if let h = s.firstIndex(of: "#") { s = String(s[s.startIndex..<h]) }
        return s.lowercased()
    }

    /// a mesma legenda listada por dois addons: o mesmo endereço (sem parâmetros), ou o mesmo nome de ficheiro/release na mesma variante e fps
    private static func fileKey(_ f: SubtitleSync.Found) -> String? {
        let rel = f.rel.lowercased().replacingOccurrences(of: "[^a-z0-9]+", with: "", options: .regularExpression)
        return rel.count < 8 ? nil : "\(SubtitlePre.variantOfLang(f.lang))|\(f.fpsMilli)|\(rel)"
    }

    /// junta os resultados (o 1.º é o principal): só PT, dedup, origem (nome), IA à parte, e a mesma escolha de hoje com o máximo de 5 PT no total. Função pura.
    static func merge(_ rs: [SubtitleSync.SearchResult], _ addons: [Addon], videoName: String?) -> SubtitleSync.SearchResult {
        let out = SubtitleSync.SearchResult()
        var all: [SubtitleSync.Found] = []
        var urls = Set<String>(), files = Set<String>()
        for (i, r) in rs.enumerated() {
            let a = addons[i]
            if r.ok { out.ok = true }
            if r.sawMatchField { out.sawMatchField = true }
            out.total += r.total
            for f in r.pt {
                if f.origin.isEmpty { f.origin = a.name }
                let fk = fileKey(f)
                if !urls.insert(canonUrl(f.url)).inserted { continue }
                if a.ai { f.ai = true; if out.ai.count < SubtitlePre.maxPt { out.ai.append(f) }; continue }
                if let fk = fk, !files.insert(fk).inserted { continue }
                all.append(f)
            }
        }
        // alemão: de todos os addons (também os da conta), sem duplicados, pelo mesmo critério e no máximo SubtitlePre.maxDe
        var deAll: [SubtitleSync.Found] = []
        var deUrls = Set<String>(), deFiles = Set<String>()
        for (i, r) in rs.enumerated() {
            let a = addons[i]
            if a.ai { continue }
            for f in r.de {
                if f.origin.isEmpty { f.origin = a.name }
                let fk = fileKey(f)
                if !deUrls.insert(canonUrl(f.url)).inserted { continue }
                if let fk = fk, !deFiles.insert(fk).inserted { continue }
                deAll.append(f)
            }
        }
        let dhs = deAll.map { $0.hashMatch }, dns = deAll.map { SubtitleAlign.nameSimilarity(videoName, $0.rel) }, dfp = deAll.map { $0.fpsMilli }, dvr = deAll.map { _ in 0 }
        for i in SubtitlePre.order(dhs, dns, dfp, dvr, SubtitlePre.fileFpsHint(videoName), SubtitlePre.maxDe) { out.de.append(deAll[i]) }
        let hs = all.map { $0.hashMatch }, ns = all.map { SubtitleAlign.nameSimilarity(videoName, $0.rel) }, fp = all.map { $0.fpsMilli }, vr = all.map { SubtitlePre.variantOfLang($0.lang) }
        for i in SubtitlePre.order(hs, ns, fp, vr, SubtitlePre.fileFpsHint(videoName), SubtitlePre.maxPt) { out.pt.append(all[i]) }
        // inglês para a tradução no aparelho: dos addons fixos/incluídos (os da conta só dão PT), as que casam com o hash primeiro
        var eu = Set<String>()
        for pass in 0..<2 {
            for (i, r) in rs.enumerated() where !addons[i].account {
                for f in r.en where f.hashMatch == (pass == 0) && out.en.count < 3 && eu.insert(canonUrl(f.url)).inserted { out.en.append(f) }
            }
        }
        // referências de tempo (outra língua): só dos addons fixos/incluídos; os da conta só dão PT
        var ru = Set<String>()
        for pass in 0..<2 where out.refs.count < 3 {
            for (i, r) in rs.enumerated() where !addons[i].account {
                for f in r.refs {
                    if out.refs.count >= 3 { break }
                    if (pass == 0) != f.hashMatch { continue }
                    if f.origin.isEmpty { f.origin = addons[i].name }
                    if ru.insert(canonUrl(f.url)).inserted { out.refs.append(f) }
                }
            }
        }
        out.refsAssumed = !out.refs.isEmpty && rs[0].refsAssumed && out.refs.count == rs[0].refs.count && !out.refs.contains(where: { $0.hashMatch })
        return out
    }
}
