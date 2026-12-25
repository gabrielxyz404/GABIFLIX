import Foundation
import AppKit

/// "Tradução no aparelho" no Mac (paridade com android/.../TradutorFlow.java): sem nenhuma legenda PT utilizável, traduz EM SEGUNDO PLANO a melhor legenda inglesa com o tradutor
/// da Apple (macOS 15+; português do Brasil, e o rótulo diz-o) e entrega-a como mais uma faixa. A traduzida tem EXATAMENTE os tempos da inglesa; o motor de sincronização
/// trata-a como qualquer outra. O mesmo vale para espanhol, francês, alemão e italiano: onde aqui se lê PT, é a língua das legendas do título (lang). Começa logo que os addons dizem que não há PT, a partir da posição do filme, e entrega as primeiras falas em segundos; o resto junta-se à mesma
/// faixa. Fonte da inglesa: (1) a do addon que casa com o hash, (2) a embutida no ficheiro (MKV, pelo índice) ou a do addon que bate com esse índice, (3) consenso por tempos.
/// Guardadas para sempre (storeDir).
final class MacTradutor {
    struct Result {
        var srt = ""
        var source: SubTranslate.Source = .embedded
        var hashMatch = false, cached = false, forced = false, manual = false
        /// ainda só as primeiras falas: o resto chega em entregas seguintes
        var partial = false
        var firstMs = 0
        var lang = "pt"
        var engineId: String { return "apple-translation-" + AppleTranslator.target(lang) }
        var extractMs = 0, translateMs = 0, totalMs = 0
        var translated = 0, total = 0, skipped = 0
        var peakMb = 0
        var status = ""
    }

    struct Host {
        var dead: () -> Bool
        var subsAttached: () -> Bool
        /// o filme está a encher o buffer (a rede é dele)
        var videoBusy: () -> Bool
        /// onde o filme está (ms): a tradução começa por aí
        var positionMs: () -> Int64
        var ptAvailable: () -> Bool
        var embeddedPtFull: () -> Bool
        var titleId: () -> String
        var fileId: () -> String
        var videoURL: () -> URL
        var fetchText: (String) -> String?
        var log: (String) -> Void
        var notice: (String, Double) -> Void
        /// cria a sessão da Apple (thread principal)
        /// offscreen: o idioma já está instalado (não vai aparecer o pedido de descarregar, que precisa de uma janela visível)
        var makeSession: (_ offscreen: Bool) -> AppleTranslator.Session?
        /// entrega na thread principal
        var deliver: (Result) -> Void
        var report: (String, String) -> Void
        /// o pedido da pessoa acabou sem legenda: motivo em palavras simples
        var manualFailed: (String) -> Void
    }

    private let host: Host
    private let en: [SubtitleSync.Found]
    /// a língua para que se traduz
    let lang: String
    private let lock = NSLock()
    private var cancelledFlag = false, running = false, delivered = false, manualFlag = false, shownFlag = false
    private var rejected: [ObjectIdentifier] = []

    init(host: Host, english: [SubtitleSync.Found], lang: String) { self.host = host; self.en = english; self.lang = lang }

    var cancelled: Bool { lock.lock(); defer { lock.unlock() }; return cancelledFlag }
    func cancel() { lock.lock(); cancelledFlag = true; lock.unlock() }

    private var manual: Bool { lock.lock(); defer { lock.unlock() }; return manualFlag }
    /// o leitor já mostra as primeiras falas
    private var shown: Bool { lock.lock(); defer { lock.unlock() }; return shownFlag }
    /// a traduzir agora (para o resumo de fluidez)
    var isRunning: Bool { lock.lock(); defer { lock.unlock() }; return running }
    var busy: Bool { lock.lock(); defer { lock.unlock() }; return manualFlag && running }

    /// as traduções ficam na pasta da app (não na cache do sistema)
    static func storeDir() -> URL {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first ?? FileManager.default.temporaryDirectory
        return base.appendingPathComponent("FramePlay/traducoes", isDirectory: true)
    }

    private static func oldCacheDir() -> URL {
        let base = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first ?? FileManager.default.temporaryDirectory
        return base.appendingPathComponent("FramePlay/traducao", isDirectory: true)
    }

    /// depois da procura nos addons: se não há PT, traduz já
    func start() { launch(forced: false) }

    /// as legendas do título são de outro vídeo (SubtitleSync.otherVideo): só a inglesa do próprio ficheiro (ou a do hash) serve
    private var otherFlag = false
    private var isOther: Bool { lock.lock(); defer { lock.unlock() }; return otherFlag }
    func markOther() { lock.lock(); otherFlag = true; lock.unlock() }
    /// não há outra fonte certa: traduz já a inglesa que vem no ficheiro
    func otherVideo() { markOther(); host.log("tradução no aparelho: as PT não batem com o vídeo"); launch(forced: true) }

    /// a pessoa pediu: traduz mesmo que haja PT, sem esperar por ninguém
    func request() {
        lock.lock(); manualFlag = true; lock.unlock()
        host.log("tradução no aparelho: pedida pela pessoa (menu)")
        launch(forced: false)
    }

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
        DispatchQueue.global(qos: .utility).async { [weak self] in
            self?.run(forced: forced)
            guard let s = self else { return }
            s.lock.lock(); s.running = false; let again = s.manualFlag && !s.delivered; s.lock.unlock()
            if again && !s.gone() { s.launch(forced: false) }   // pediram enquanto a automática decidia que não era preciso
        }
    }

    private func gone() -> Bool { return cancelled || host.dead() }

    /// já se sabe que a tradução não faz falta (há PT e ninguém a pediu)
    private func needless(_ forced: Bool) -> Bool {
        if forced || manual || shown { return false }
        if host.ptAvailable() { return true }
        lock.lock(); let seen = embSeen; lock.unlock()
        if seen { return false }   // as faixas do ficheiro não mudam: pergunta-se uma só vez ao leitor
        let known = host.subsAttached(), full = host.embeddedPtFull()
        if known && !full { lock.lock(); embSeen = true; lock.unlock() }
        return full
    }
    private var embSeen = false

    /// o filme primeiro: só se traduz depois de o vídeo tocar 3 s seguidos sem encher o buffer (no máximo 40 s à espera)
    private func awaitSteady(_ forced: Bool) {
        awaitAttached()
        var calm = 0, i = 0
        while i < 200 && calm < 15 && !gone() && !needless(forced) { calm = host.videoBusy() ? 0 : calm + 1; Thread.sleep(forTimeInterval: 0.2); i += 1 }
    }

    /// espera que o leitor conheça as faixas do ficheiro (só aí se sabe se ele traz PT); no máximo 20 s
    private func awaitAttached() { var i = 0; while i < 100 && !host.subsAttached() && !gone() { Thread.sleep(forTimeInterval: 0.2); i += 1 } }

    /// o fim de uma decisão sem tradução
    private func end(_ result: String, _ r: Result, _ problem: String, _ t0: Date) {
        host.log("tradução no aparelho: " + (result == "nao_precisa" ? "não é preciso (\(problem))" : "fim: \(result) (\(problem))"))
        host.report(MacTradutor.reportBody(r, problem: problem, t0: t0), result)
        if result == "nao_precisa" { return }
        lock.lock(); let was = manualFlag; manualFlag = false; lock.unlock()
        if was { host.manualFailed(TradutorRegras.plainReason(result)) }
    }

    /// textos das inglesas do addon, pedidos todos ao mesmo tempo e uma só vez
    private final class Fetch { let done = DispatchGroup(); var text: String? }
    private var fetches: [String: Fetch] = [:]
    @discardableResult private func ask(_ url: String) -> Fetch {
        lock.lock()
        if let f = fetches[url] { lock.unlock(); return f }
        let f = Fetch()
        fetches[url] = f
        f.done.enter()
        lock.unlock()
        DispatchQueue.global(qos: .utility).async { [host] in f.text = host.fetchText(url); f.done.leave() }
        return f
    }
    private func textOf(_ url: String) -> String? { let f = ask(url); return f.done.wait(timeout: .now() + 30) == .success ? f.text : nil }

    private func peakMb() -> Int {
        var ru = rusage()
        getrusage(RUSAGE_SELF, &ru)
        return Int(ru.ru_maxrss) / 1_048_576   // no macOS o ru_maxrss vem em bytes (a tradução em si corre no serviço do sistema, fora deste processo)
    }

    private func run(forced: Bool) {
        let t0 = Date()
        host.log("tradução no aparelho: arrancou" + (forced ? " (forçada: o sincronizador recusou as PT)" : "") + "; inglesas do addon: \(en.count)")
        do { var r0 = Result(); r0.forced = forced; r0.lang = lang; host.report(MacTradutor.reportBody(r0, problem: nil, t0: t0), "arrancou") }
        // não se espera por ninguém: sem PT nos addons começa-se já; se o vídeo afinal trouxer PT (só se sabe quando arranca), pára-se
        if needless(forced) { end("nao_precisa", Result(), "há legenda PT", t0); return }
        var r = Result()
        r.forced = forced
        r.lang = lang
        let dir = MacTradutor.storeDir()
        TradutorCache.adopt(from: MacTradutor.oldCacheDir(), to: dir)
        let engineId = AppleTranslator.fakeBatchSeconds != nil ? (lang == "pt" ? "teste" : "teste-" + lang) : r.engineId
        let title = host.titleId(), file = host.fileId()

        // 1) já traduzida antes? (cada título só uma vez)
        var ids: [(String, SubTranslate.Source)] = [("emb", .embedded)]
        for f in en { ids.append(((f.hashMatch ? "h:" : "c:") + f.url, f.hashMatch ? .hash : .consensus)) }
        for (id, src) in ids {
            if (forced || isOther) && src == .consensus { continue }
            if let srt = TradutorCache.get(dir, TradutorCache.key(title: title, file: file, enId: id, engineId: engineId)) {
                r.srt = srt; r.cached = true; r.source = src; r.hashMatch = src != .consensus
                r.totalMs = Int(Date().timeIntervalSince(t0) * 1000)
                awaitAttached()
                if gone() { return }
                if needless(forced) { end("nao_precisa", r, "há legenda PT no vídeo", t0); return }
                host.log("tradução no aparelho: já estava traduzida (cache, fonte \(src.rawValue))")
                finish(r)
                return
            }
        }

        // 2) a inglesa: hash > embutida (ou a do addon que bate com o índice do vídeo) > consenso
        var enText: String? = nil, enId = ""
        let x0 = Date()
        var why1 = ""
        for f in en.prefix(4) { ask(f.url) }
        // a que casa com o ficheiro pelo hash já prova a versão: não se espera pelo vídeo
        for f in en where f.hashMatch {
            let t = textOf(f.url)
            if gone() || needless(forced) { break }
            if TradutorRegras.isEnglishSrt(t) { enText = t; enId = "h:" + f.url; r.source = .hash; r.hashMatch = true; host.log("tradução no aparelho: inglesa do addon que casa com o ficheiro"); break }
        }
        if enText == nil && !gone() { awaitAttached() }   // o vídeo abre primeiro: só depois se lê o índice dele
        if gone() { return }
        if needless(forced) { end("nao_precisa", r, "há legenda PT", t0); return }
        if enText != nil { why1 = "não foi preciso" }
        else if let es = EmbeddedSubs.source(for: host.videoURL()) {
            let o = EmbeddedSubs.extractEnglish(source: es, cancelled: { [weak self] in guard let s = self else { return true }; return s.gone() || s.needless(forced) }, deadline: Date().addingTimeInterval(240),
                log: { [host] m in host.log("tradução no aparelho: embutida: " + m) },
                whole: { [weak self] idx in
                    guard let s = self else { return nil }
                    for f in s.en {
                        if s.gone() { return nil }
                        if let t = TradutorRegras.fitToIndex(s.textOf(f.url), idx) { return t }
                    }
                    s.host.log("tradução no aparelho: nenhuma inglesa do addon bate com o índice do vídeo (\(s.en.count)); lê a do vídeo devagar")
                    return nil
                }, hold: host.videoBusy)
            es.close()
            if let s = o.srt, o.cues >= TradutorRegras.minCues {
                enText = s; enId = "emb"; r.source = .embedded; r.hashMatch = true
                host.log("tradução no aparelho: " + (o.whole ? "inglesa do addon confirmada pelo índice do vídeo" : "inglesa embutida lida") + " (\(o.cues) falas em \(o.ms) ms)")
            } else { why1 = o.why }
        } else { why1 = "endereço do vídeo não suportado" }
        if enText == nil { host.log("tradução no aparelho: sem inglesa embutida (\(why1))") }
        if gone() { return }
        if needless(forced) { end("nao_precisa", r, "há legenda PT", t0); return }
        if enText == nil && isOther { end("outro_video", r, "as legendas do título não são deste vídeo e a inglesa do ficheiro não se lê (\(why1))", t0); return }
        if enText == nil && !forced {
            var texts: [(String, String)] = [], starts: [[Int64]] = []
            for f in en where !f.hashMatch && texts.count < 3 {
                guard let t = textOf(f.url), TradutorRegras.isEnglishSrt(t) else { continue }
                let st = SubtitleAlign.alignStarts(t)
                if st.count < TradutorRegras.minCues { continue }
                texts.append((f.url, t)); starts.append(st)
            }
            outer: for a in 0..<texts.count { for b in (a + 1)..<max(a + 1, texts.count) where TradutorRegras.agree(starts[a], starts[b]) {
                enText = texts[a].1; enId = "c:" + texts[a].0; r.source = .consensus; r.hashMatch = false; break outer
            } }
            // a pessoa pediu e só há uma inglesa sem prova de versão: serve na mesma (o acerto pelo áudio trata dos tempos)
            if enText == nil, manual, let t = texts.first {
                enText = t.1; enId = "c:" + t.0; r.source = .consensus; r.hashMatch = false
                host.log("tradução no aparelho: só há uma inglesa, sem prova de versão: serve porque foi pedida")
            }
        }
        r.extractMs = Int(Date().timeIntervalSince(x0) * 1000)
        if gone() { return }
        guard let text = enText else { end("sem_fonte_en", r, "nenhuma legenda inglesa utilizável (embutida: \(why1); addon: \(en.count))", t0); return }

        // o mesmo texto inglês já foi traduzido para outra cópia deste título: serve tal e qual
        let textId = "t:" + TradutorCache.key(title: "", file: "", enId: text, engineId: "")
        if let srt = TradutorCache.get(dir, TradutorCache.key(title: title, file: "", enId: textId, engineId: engineId)) {
            r.srt = srt; r.cached = true
            TradutorCache.put(dir, TradutorCache.key(title: title, file: file, enId: enId, engineId: engineId), srt)
            r.totalMs = Int(Date().timeIntervalSince(t0) * 1000)
            awaitAttached()
            if gone() { return }
            if needless(forced) { end("nao_precisa", r, "há legenda PT no vídeo", t0); return }
            host.log("tradução no aparelho: este texto já estava traduzido (outra cópia do título)")
            finish(r)
            return
        }

        // 3) o tradutor da Apple: disponível neste macOS / idioma instalado?
        let statusBox = TrBox<String>("?")
        let sem0 = DispatchSemaphore(value: 0)
        Task.detached { [lang] in statusBox.value = await AppleTranslator.status(lang); sem0.signal() }
        _ = sem0.wait(timeout: .now() + 20)
        let status = statusBox.value
        r.status = status
        if let why = AppleTranslator.unavailableReason(status, lang) {
            if !manual { host.notice("Tradução no aparelho indisponível: \(why)", 5) }
            end("indisponivel", r, why, t0)
            return
        }
        if status == "supported" {
            awaitAttached()   // não se pede nada antes de saber que faz falta
            if gone() { return }
            if needless(forced) { end("nao_precisa", r, "há legenda PT", t0); return }
            host.notice("O macOS vai pedir para descarregar o idioma da tradução (\(lang == "pt" ? "português do Brasil" : TrackMemory.langInPt(lang)))", 8)
        }

        // 4) traduzir (a tradução corre no serviço do sistema; este processo só espera)
        let sessionBox = TrBox<AppleTranslator.Session?>(nil)
        DispatchQueue.main.sync { sessionBox.value = host.makeSession(status == "installed") }
        guard let ses = sessionBox.value else { end("erro", r, "sem sessão do tradutor da Apple", t0); return }
        awaitSteady(forced)
        if gone() { ses.close(); return }
        if needless(forced) { ses.close(); end("nao_precisa", r, "há legenda PT no vídeo", t0); return }
        let from = max(0, host.positionMs() - 10_000)
        host.log("tradução no aparelho: a traduzir em segundo plano (fonte \(r.source.rawValue), tradutor da Apple, \(AppleTranslator.target(lang)), a partir de \(from / 1000) s)")
        let entries = SubTranslate.parse(text)
        let statsBox = TrBox<SubTranslate.Stats>(SubTranslate.Stats())
        let sem = DispatchSemaphore(value: 0)
        let news = TrBox<(String, Int, Int)?>(nil)   // {SRT com as falas já feitas, quantas, de quantas}
        let newsLock = NSLock()
        Task.detached(priority: .utility) { [weak self, host] in
            var lastPart = Date.distantPast
            statsBox.value = await SubTranslate.translate(entries, startMs: from, firstBatch: 12, batch: 48, budgetMs: 0,
                stop: { guard let s = self else { return true }; return s.gone() || s.needless(forced) },
                progress: { done, total in
                    if done < 24 || Date().timeIntervalSince(lastPart) < 10 { return }
                    lastPart = Date()
                    let part = SubTranslate.toSrt(entries)
                    newsLock.lock(); news.value = (part, done, total); newsLock.unlock()
                }, engine: { [host] batch in
                    var n = 0
                    while n < 150 && host.videoBusy() { try await Task.sleep(nanoseconds: 200_000_000); n += 1 }   // o filme está a encher o buffer: espera
                    return try await ses.translate(batch)
                })
            sem.signal()
        }
        var waited = 0
        while sem.wait(timeout: .now() + 0.2) == .timedOut {
            waited += 1
            if gone() || waited > 9000 { cancel(); break }
            newsLock.lock(); let n = news.value; newsLock.unlock()
            // as falas já traduzidas vão logo para o leitor; enquanto ele não conhece as faixas do ficheiro, a parte fica à espera
            guard let (part, done, total) = n, host.subsAttached(), !needless(forced), shown || TradutorRegras.looks(lang, part) else { continue }
            newsLock.lock(); if news.value?.1 == done { news.value = nil }; newsLock.unlock()
            if !shown {
                lock.lock(); shownFlag = true; lock.unlock()
                r.firstMs = Int(Date().timeIntervalSince(t0) * 1000)
                host.log("tradução no aparelho: primeiras \(done) falas prontas em " + String(format: "%.1f", Double(r.firstMs) / 1000) + " s; o resto vai chegando")
            }
            var p = r
            p.partial = true; p.srt = part; p.translated = done; p.total = total; p.manual = manual
            let out = p
            DispatchQueue.main.async { [host] in host.deliver(out) }
        }
        ses.close()
        if gone() { return }
        if needless(forced) { end("nao_precisa", r, "há legenda PT no vídeo", t0); return }
        let stats = statsBox.value
        r.translated = stats.translated; r.total = stats.total; r.skipped = stats.skippedMusic; r.translateMs = stats.ms; r.peakMb = peakMb()
        let need = stats.total - stats.skippedMusic
        let complete = !stats.stopped && stats.failedBatches == 0 && need > 0 && Double(stats.translated) >= Double(need) * 0.95
        if !complete {
            let err = stats.stopped ? "interrompida" : "só \(stats.translated) de \(need) falas traduzidas (\(stats.failedBatches) lotes falharam)"
            end("falhou", r, err, t0)
            return
        }
        let srt = SubTranslate.toSrt(entries)
        if let bad = TradutorRegras.validate(text, srt, lang) { end("descartada", r, bad, t0); return }
        r.srt = srt
        TradutorCache.put(dir, TradutorCache.key(title: title, file: file, enId: enId, engineId: engineId), srt)
        TradutorCache.put(dir, TradutorCache.key(title: title, file: "", enId: textId, engineId: engineId), srt)
        r.totalMs = Int(Date().timeIntervalSince(t0) * 1000)
        if !shown { awaitAttached() }
        if gone() { return }
        if needless(forced) { end("nao_precisa", r, "há legenda PT no vídeo", t0); return }
        finish(r)
    }

    private func finish(_ r: Result) {
        if gone() { return }
        var out = r
        lock.lock(); delivered = true; out.manual = manualFlag; manualFlag = false; lock.unlock()
        let fin = out
        DispatchQueue.main.async { [host] in host.deliver(fin) }
    }

    /// linhas do relatório ANALISE: o que se traduziu, com quê, quanto demorou e a memória do app (só números e rótulos; nunca títulos nem endereços)
    static func reportBody(_ r: Result, problem: String?, t0: Date) -> String {
        let total = r.totalMs > 0 ? r.totalMs : Int(Date().timeIntervalSince(t0) * 1000)
        return "tradutor=Apple Translation (framework do macOS, \(AppleTranslator.target(r.lang))) estado_idioma=\(r.status)\n"
            + "fonte_en=\(r.source.rawValue) hash_ficheiro=\(r.hashMatch) cache=\(r.cached)\n"
            + "falas=\(r.total) traduzidas=\(r.translated) musica=\(r.skipped)\n"
            + String(format: "tempo_total_s=%.1f tempo_traduzir_s=%.1f ler_inglesa_s=%.1f\n", Double(total) / 1000, Double(r.translateMs) / 1000, Double(r.extractMs) / 1000)
            + (r.firstMs > 0 ? String(format: "primeiras_falas_s=%.1f\n", Double(r.firstMs) / 1000) : "")
            + "ram_pico_mb=\(r.peakMb) (so este processo; a tradução corre no serviço do sistema)\n"
            + (problem.map { "problema=\($0)\n" } ?? "")
    }
}
