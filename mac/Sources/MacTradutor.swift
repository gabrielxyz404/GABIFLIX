import Foundation
import AppKit

/// "Tradução no aparelho" no Mac (paridade com android/.../TradutorFlow.java): sem nenhuma legenda PT utilizável, traduz EM SEGUNDO PLANO a melhor legenda inglesa com o tradutor
/// da Apple (macOS 15+; português do Brasil, e o rótulo diz-o) e entrega-a como mais uma faixa. A traduzida tem EXATAMENTE os tempos da inglesa; o motor de sincronização
/// trata-a como qualquer outra PT. Fonte da inglesa: (1) a embutida no ficheiro (MKV, lida pelo índice), (2) a do addon que casa com o hash, (3) consenso por tempos.
final class MacTradutor {
    struct Result {
        var srt = ""
        var source: SubTranslate.Source = .embedded
        var hashMatch = false, cached = false, forced = false
        var engineId = "apple-translation-pt-BR"
        var extractMs = 0, translateMs = 0, totalMs = 0
        var translated = 0, total = 0, skipped = 0
        var peakMb = 0
        var status = ""
    }

    struct Host {
        var dead: () -> Bool
        var subsAttached: () -> Bool
        var aiStarted: () -> Bool
        var aiPending: () -> Bool
        var ptAvailable: () -> Bool
        var embeddedPtFull: () -> Bool
        var titleId: () -> String
        var fileId: () -> String
        var videoURL: () -> URL
        var fetchText: (String) -> String?
        var log: (String) -> Void
        var notice: (String, Double) -> Void
        /// cria a sessão da Apple (thread principal)
        var makeSession: () -> AppleTranslator.Session?
        /// entrega na thread principal
        var deliver: (Result) -> Void
        var report: (String, String) -> Void
    }

    private let host: Host
    private let en: [SubtitleSync.Found]
    private let lock = NSLock()
    private var cancelledFlag = false, running = false, delivered = false
    private var rejected: [ObjectIdentifier] = []

    init(host: Host, english: [SubtitleSync.Found]) { self.host = host; self.en = english }

    var cancelled: Bool { lock.lock(); defer { lock.unlock() }; return cancelledFlag }
    func cancel() { lock.lock(); cancelledFlag = true; lock.unlock() }

    static func cacheDir() -> URL {
        let base = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first ?? FileManager.default.temporaryDirectory
        return base.appendingPathComponent("FramePlay/traducao", isDirectory: true)
    }

    /// depois da procura nos addons: espera (sem bloquear nada) que se perceba se há PT e, se não houver, traduz
    func start() { launch(forced: false) }

    /// o sincronizador recusou esta candidata PT; se foram TODAS, a tradução da inglesa que prova a versão passa a ser último recurso
    func ptNotConfirmed(_ cand: AnyObject, ptCandidates: Int) {
        lock.lock()
        let id = ObjectIdentifier(cand)
        if !rejected.contains(id) { rejected.append(id) }
        let all = ptCandidates > 0 && rejected.count >= ptCandidates
        lock.unlock()
        if all { host.log("tradução no aparelho: todas as PT foram recusadas pelo sincronizador"); launch(forced: true) }
    }

    private func launch(forced: Bool) {
        lock.lock()
        if running || delivered || cancelledFlag { lock.unlock(); return }
        running = true
        lock.unlock()
        DispatchQueue.global(qos: .background).async { [weak self] in
            self?.run(forced: forced)
            self?.lock.lock(); self?.running = false; self?.lock.unlock()
        }
    }

    private func gone() -> Bool { return cancelled || host.dead() }

    private func peakMb() -> Int {
        var ru = rusage()
        getrusage(RUSAGE_SELF, &ru)
        return Int(ru.ru_maxrss) / 1_048_576   // no macOS o ru_maxrss vem em bytes (a tradução em si corre no serviço do sistema, fora deste processo)
    }

    private func run(forced: Bool) {
        let t0 = Date()
        var i = 0
        host.log("tradução no aparelho: arrancou" + (forced ? " (forçada: o sincronizador recusou as PT)" : ""))
        do { var r0 = Result(); r0.forced = forced; host.report(MacTradutor.reportBody(r0, problem: nil, t0: t0), "arrancou") }
        while i < 40 && !host.subsAttached() && !gone() { Thread.sleep(forTimeInterval: 0.5); i += 1 }
        if gone() { return }
        if !host.subsAttached() { host.log("tradução no aparelho: as legendas baixadas ainda não estão ligadas ao leitor; segue mesmo assim") }
        if !forced {
            if host.aiStarted() { i = 0; while i < 1200 && host.aiPending() && !gone() { Thread.sleep(forTimeInterval: 0.5); i += 1 }; Thread.sleep(forTimeInterval: 4) }
            if gone() { return }
            if host.ptAvailable() || host.embeddedPtFull() { host.log("tradução no aparelho: não é preciso (há legenda PT)"); host.report(MacTradutor.reportBody(Result(), problem: "há legenda PT", t0: t0), "nao_precisa"); return }
        }
        var r = Result()
        r.forced = forced
        let dir = MacTradutor.cacheDir()
        let engineId = r.engineId
        let title = host.titleId(), file = host.fileId()

        // 1) já traduzida antes? (cada título só uma vez)
        var ids: [(String, SubTranslate.Source)] = [("emb", .embedded)]
        for f in en { ids.append(((f.hashMatch ? "h:" : "c:") + f.url, f.hashMatch ? .hash : .consensus)) }
        for (id, src) in ids {
            if forced && src == .consensus { continue }
            if let srt = TradutorCache.get(dir, TradutorCache.key(title: title, file: file, enId: id, engineId: engineId)) {
                r.srt = srt; r.cached = true; r.source = src; r.hashMatch = src != .consensus
                r.totalMs = Int(Date().timeIntervalSince(t0) * 1000)
                host.log("tradução no aparelho: já estava traduzida (cache, fonte \(src.rawValue))")
                finish(r)
                return
            }
        }

        // 2) a inglesa: embutida > hash > consenso
        var enText: String? = nil, enId = ""
        let x0 = Date()
        var why1 = ""
        if let es = EmbeddedSubs.source(for: host.videoURL()) {
            let o = EmbeddedSubs.extractEnglish(source: es, cancelled: { [weak self] in self?.gone() ?? true }, deadline: Date().addingTimeInterval(75), log: { [host] m in host.log("tradução no aparelho: embutida: " + m) })
            es.close()
            if let s = o.srt, o.cues >= TradutorRegras.minCues { enText = s; enId = "emb"; r.source = .embedded; r.hashMatch = true; host.log("tradução no aparelho: inglesa embutida lida (\(o.cues) falas em \(o.ms) ms)") }
            else { why1 = o.why }
        } else { why1 = "endereço do vídeo não suportado" }
        if enText == nil { host.log("tradução no aparelho: sem inglesa embutida (\(why1))") }
        if gone() { return }
        if enText == nil {
            for f in en where f.hashMatch {
                if let t = host.fetchText(f.url), TradutorRegras.isEnglishSrt(t) { enText = t; enId = "h:" + f.url; r.source = .hash; r.hashMatch = true; break }
            }
        }
        if enText == nil && !forced {
            var texts: [(String, String)] = [], starts: [[Int64]] = []
            for f in en where !f.hashMatch && texts.count < 3 {
                guard let t = host.fetchText(f.url), TradutorRegras.isEnglishSrt(t) else { continue }
                let st = SubtitleAlign.alignStarts(t)
                if st.count < TradutorRegras.minCues { continue }
                texts.append((f.url, t)); starts.append(st)
            }
            outer: for a in 0..<texts.count { for b in (a + 1)..<max(a + 1, texts.count) where TradutorRegras.agree(starts[a], starts[b]) {
                enText = texts[a].1; enId = "c:" + texts[a].0; r.source = .consensus; r.hashMatch = false; break outer
            } }
        }
        r.extractMs = Int(Date().timeIntervalSince(x0) * 1000)
        guard let text = enText, !gone() else { if !gone() { host.log("tradução no aparelho: nenhuma legenda inglesa utilizável (embutida, hash ou consenso)"); host.report(MacTradutor.reportBody(r, problem: "sem inglesa utilizável (embutida: \(why1))", t0: t0), "sem_fonte_en") }; return }

        // 3) o tradutor da Apple: disponível neste macOS / idioma instalado?
        let statusBox = TrBox<String>("?")
        let sem0 = DispatchSemaphore(value: 0)
        Task.detached { statusBox.value = await AppleTranslator.status(); sem0.signal() }
        _ = sem0.wait(timeout: .now() + 20)
        let status = statusBox.value
        r.status = status
        if let why = AppleTranslator.unavailableReason(status) {
            host.log("tradução no aparelho: desligada (\(why))")
            host.notice("Tradução no aparelho indisponível: \(why)", 5)
            host.report(MacTradutor.reportBody(r, problem: why, t0: t0), "indisponivel")
            return
        }
        if status == "supported" { host.notice("O macOS vai pedir para descarregar o idioma da tradução (português do Brasil)", 8) }

        // 4) traduzir (a tradução corre no serviço do sistema; este processo só espera)
        let sessionBox = TrBox<AppleTranslator.Session?>(nil)
        DispatchQueue.main.sync { sessionBox.value = host.makeSession() }
        guard let ses = sessionBox.value else { host.log("tradução no aparelho: sem sessão do tradutor da Apple"); return }
        host.log("tradução no aparelho: a traduzir em segundo plano (fonte \(r.source.rawValue), tradutor da Apple, português do Brasil)")
        let entries = SubTranslate.parse(text)
        let statsBox = TrBox<SubTranslate.Stats>(SubTranslate.Stats())
        let sem = DispatchSemaphore(value: 0)
        Task.detached(priority: .background) { [weak self] in
            statsBox.value = await SubTranslate.translate(entries, startMs: 0, batch: 48, budgetMs: 0, stop: { self?.gone() ?? true }, engine: { try await ses.translate($0) })
            sem.signal()
        }
        var waited = 0
        while sem.wait(timeout: .now() + 0.5) == .timedOut { waited += 1; if gone() || waited > 1500 { cancel(); break } }
        ses.close()
        if gone() { return }
        let stats = statsBox.value
        r.translated = stats.translated; r.total = stats.total; r.skipped = stats.skippedMusic; r.translateMs = stats.ms; r.peakMb = peakMb()
        let need = stats.total - stats.skippedMusic
        let complete = !stats.stopped && stats.failedBatches == 0 && need > 0 && Double(stats.translated) >= Double(need) * 0.95
        if !complete {
            let err = stats.stopped ? "interrompida" : "só \(stats.translated) de \(need) falas traduzidas (\(stats.failedBatches) lotes falharam)"
            host.log("tradução no aparelho: falhou (\(err))")
            host.report(MacTradutor.reportBody(r, problem: err, t0: t0), "falhou")
            return
        }
        let srt = SubTranslate.toSrt(entries)
        if let bad = TradutorRegras.validate(text, srt) {
            host.log("tradução no aparelho: descartada (\(bad))")
            host.report(MacTradutor.reportBody(r, problem: bad, t0: t0), "descartada")
            return
        }
        r.srt = srt
        TradutorCache.put(dir, TradutorCache.key(title: title, file: file, enId: enId, engineId: engineId), srt)
        r.totalMs = Int(Date().timeIntervalSince(t0) * 1000)
        finish(r)
    }

    private func finish(_ r: Result) {
        if gone() { return }
        lock.lock(); delivered = true; lock.unlock()
        DispatchQueue.main.async { [host] in host.deliver(r) }
    }

    /// linhas do relatório ANALISE: o que se traduziu, com quê, quanto demorou e a memória do app (só números e rótulos; nunca títulos nem endereços)
    static func reportBody(_ r: Result, problem: String?, t0: Date) -> String {
        let total = r.totalMs > 0 ? r.totalMs : Int(Date().timeIntervalSince(t0) * 1000)
        return "tradutor=Apple Translation (framework do macOS, pt-BR) estado_idioma=\(r.status)\n"
            + "fonte_en=\(r.source.rawValue) hash_ficheiro=\(r.hashMatch) cache=\(r.cached)\n"
            + "falas=\(r.total) traduzidas=\(r.translated) musica=\(r.skipped)\n"
            + String(format: "tempo_total_s=%.1f tempo_traduzir_s=%.1f ler_inglesa_s=%.1f\n", Double(total) / 1000, Double(r.translateMs) / 1000, Double(r.extractMs) / 1000)
            + "ram_pico_mb=\(r.peakMb) (so este processo; a tradução corre no serviço do sistema)\n"
            + (problem.map { "problema=\($0)\n" } ?? "")
    }
}
