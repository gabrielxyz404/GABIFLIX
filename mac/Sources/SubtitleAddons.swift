import Foundation

/// Vários addons de legendas do Stremio ao mesmo tempo (como o Stremio faz com os instalados), atrás de uma flag DESLIGADA. Igual a SubtitleAddons.java do Android.
///
/// - A lista "incluída" de origem: OpenSubtitles v3 (o de sempre), TugaSubs (PT-PT) e OpenSubtitles PRO (configuração pública sem segredos: português + português-BR, fonte "all", sem IA, autoAdjustment).
/// - Pedidos em paralelo, com os mesmos extras de hoje (videoHash/videoSize/filename). O addon de sempre mantém os prazos de hoje; os outros têm um prazo curto
///   (extraTimeout desde o início) e, se não chegarem a tempo, não entram. A busca já corre fora do arranque do vídeo.
/// - Deduplicação (a mesma legenda em dois addons), depois a mesma escolha de hoje (SubtitlePre.order: hash, release, fps; PT-PT antes de PT-BR em empate) com o máximo
///   de SubtitlePre.maxPt (5) PT no total. Cada legenda leva o id do addon de origem (Found.origin) para o registo.
/// - O PRO pode ter o autoAdjustment ligado (o servidor dele pode já ter mexido nos tempos): o motor mede o tempo real de qualquer legenda.
/// - Com a flag desligada, ou com um endereço de teste (FP_TEST_ADDON_BASE), nada muda.
enum SubtitleAddons {
    /// desligada até os números da bancada (tools/bancada-real, ramo bancada-real-run-fontes-1) serem vistos
    static let enabled = false
    /// só os testes: força a flag (nil = valor de `enabled`)
    static var testOverride: Bool? = nil
    static var isEnabled: Bool { return testOverride ?? enabled }

    static let extraTimeout: Double = 5

    struct Addon {
        let id: String
        let name: String
        let base: String
    }

    static let osV3 = Addon(id: "os_v3", name: "OpenSubtitles", base: "https://opensubtitles-v3.strem.io")
    /// {"langs":["portuguese","portuguese-br"],"source":"all","aiTranslated":false,"autoAdjustment":true} em base64: sem chaves nem conta
    static let osPro = Addon(id: "os_pro", name: "OpenSubtitles PRO",
                             base: "https://opensubtitlesv3-pro.dexter21767.com/eyJsYW5ncyI6WyJwb3J0dWd1ZXNlIiwicG9ydHVndWVzZS1iciJdLCJzb3VyY2UiOiJhbGwiLCJhaVRyYW5zbGF0ZWQiOmZhbHNlLCJhdXRvQWRqdXN0bWVudCI6dHJ1ZX0=")

    /// TugaSubs: legendas só em PT-PT (filmes, séries e anime); sem configuração. Entra à frente do PRO (PT-PT antes de PT-BR).
    static let tugaSubs = Addon(id: "tugasubs", name: "TugaSubs", base: "https://tugasubs.pt-pt.workers.dev")

    /// os addons de legendas incluídos de origem (o primeiro é o principal)
    static var included: [Addon] { return [osV3, tugaSubs, osPro] }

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
        var rs: [SubtitleSync.SearchResult] = [], ids: [String] = [], notes: [String] = []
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
            ids.append(a.id)
            notes.append("\(a.id)=\(r.pt.count) PT/\(r.total) (\(state == "ok" ? "\(ms) ms" : state))")
        }
        let m = merge(rs, ids, videoName: videoName)
        m.note = "addons de legendas: " + notes.joined(separator: ", ") + " -> \(m.pt.count) PT"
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

    /// junta os resultados (o 1.º é o principal): dedup, origem, e a mesma escolha de hoje com o máximo de 5 PT no total. Função pura.
    static func merge(_ rs: [SubtitleSync.SearchResult], _ ids: [String], videoName: String?) -> SubtitleSync.SearchResult {
        let out = SubtitleSync.SearchResult()
        var all: [SubtitleSync.Found] = []
        var urls = Set<String>(), files = Set<String>()
        for (i, r) in rs.enumerated() {
            if r.ok { out.ok = true }
            if r.sawMatchField { out.sawMatchField = true }
            out.total += r.total
            for f in r.pt {
                if f.origin.isEmpty { f.origin = ids[i] }
                let fk = fileKey(f)
                let newUrl = urls.insert(canonUrl(f.url)).inserted
                if !newUrl { continue }
                if let fk = fk, !files.insert(fk).inserted { continue }
                all.append(f)
            }
        }
        let hs = all.map { $0.hashMatch }, ns = all.map { SubtitleAlign.nameSimilarity(videoName, $0.rel) }, fp = all.map { $0.fpsMilli }, vr = all.map { SubtitlePre.variantOfLang($0.lang) }
        for i in SubtitlePre.order(hs, ns, fp, vr, SubtitlePre.fileFpsHint(videoName), SubtitlePre.maxPt) { out.pt.append(all[i]) }
        // referências de tempo: as com hash primeiro (de qualquer addon), sem repetidas, até 3
        var ru = Set<String>()
        for pass in 0..<2 where out.refs.count < 3 {
            for (i, r) in rs.enumerated() {
                for f in r.refs {
                    if out.refs.count >= 3 { break }
                    if (pass == 0) != f.hashMatch { continue }
                    if f.origin.isEmpty { f.origin = ids[i] }
                    if ru.insert(canonUrl(f.url)).inserted { out.refs.append(f) }
                }
            }
        }
        out.refsAssumed = !out.refs.isEmpty && rs[0].refsAssumed && out.refs.count == rs[0].refs.count && !out.refs.contains(where: { $0.hashMatch })
        return out
    }
}
