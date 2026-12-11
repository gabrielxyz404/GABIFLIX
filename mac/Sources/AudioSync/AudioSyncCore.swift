// Motor de sincronização pelo áudio (a parte pesada, sem interface): captura 3 janelas de 90 s do filme numa segunda instância do VLCKit,
// passa o VAD (Silero; DSP de reserva se o ONNX Runtime não carregar) e resolve com o alinhador validado (z >= 9, porta de concordância de
// 150 ms entre as janelas, banda morta de 1100 ms, só escalas de fps conhecidas, cortes só como aviso). Roda numa fila de qualidade de serviço
// baixa, uma execução por vez, com memória limitada (16 kHz mono, uma janela de PCM por vez) e cancelável. Porte de AudioSyncCore.java.
import Foundation

final class AudioSyncCore {
    /** versão do motor + política: muda o que está guardado (cache) sobre cada legenda */
    static let version = "m3"
    static let winMs = 90_000
    static let nWin = 3
    /** janelas espalhadas pelo filme na análise (sem limite de dados); até maxDriftWindows com as extras */
    static let driftWin = 6
    /** a leitura estimada das 3 janelas: o automático só roda se couber no orçamento da rede (ver AudioSyncAuto); o botão nunca pula */
    static let noLimit = Int.max
    private static let minDurationMs = 8 * 60_000
    private static let minSpeechCues = 40

    struct Stats {
        var vad = "?"
        var windows = 0
        var captureWallMs = 0, vadMs = 0, vadCpuMs = 0, solveMs = 0, solveCpuMs = 0, totalCpuMs = 0, totalWallMs = 0
        var estBytes = 0
        var rssStartKb = 0, rssEndKb = 0
        /** rede: latência do servidor (ms até o primeiro byte), velocidade (KB/s), janela escolhida (s) e quantas vieram cortadas pelo tempo */
        var linkTtfbMs = -1, linkKBps = -1, winLenS = 0, partialWindows = 0
        /** a análise parou por falta de tempo (o que já tinha foi resolvido) */
        var outOfTime = false
        var planned = 0, solves = 0
        /** segundos de PCM que cada janela capturada trouxe (para ver se o comprimento bate com o pedido) */
        var pcmS: [Double] = []
        /** ms que a captura esteve em pausa por engasgo real do filme (o prazo é alongado deste tanto) e janelas cujo comprimento passou do pedido */
        var pausedMs = 0, guardExcess = 0
        /** capturas a mais para completar janelas que vieram curtas (AudioCaptureFill) */
        var capParts = 0

        func summary() -> String {
            return String(format: "vad=%@ janelas=%d captura=%d ms vad=%d ms (cpu %d) solve=%d ms (cpu %d) cpu_thread=%d ms total=%d ms leitura_estimada=%d MB rss=%d->%d MB",
                          vad, windows, captureWallMs, vadMs, vadCpuMs, solveMs, solveCpuMs, totalCpuMs, totalWallMs, estBytes >> 20, rssStartKb >> 10, rssEndKb >> 10)
                + String(format: " rede: ttfb=%d ms vel=%d KB/s janela=%d s cortadas=%d planejadas=%d resolvidas=%d sem_tempo=%d", linkTtfbMs, linkKBps, winLenS, partialWindows, planned, solves, outOfTime ? 1 : 0)
                + " pcm_s=[" + pcmS.map { String(format: "%.2f", $0) }.joined(separator: ",") + "]" + String(format: " pausada=%d ms excesso=%d", pausedMs, guardExcess)
        }
    }

    enum Kind { case fix, ok, refused, error, cancelled, skipped }

    final class Outcome {
        var kind = Kind.error
        var note = ""
        /** modelo achado: tempo corrigido = scale * tempoDaLegenda + offsetMs (offset sem a banda morta) */
        var scale = 1.0, offsetMs = 0.0
        /** atraso (ms) que a legenda deve ter AGORA para ficar certa (igual a offsetMs com escala 1) */
        var targetDelay = 0
        var cuts = false
        /** a escala (1,001 ou outra razão de fps) foi aceita pela prova de deriva das janelas */
        var drift = false
        /** frase pronta, em português simples, para mostrar ao usuário quando nada foi mudado ("" = não há) */
        var msg = ""
        var result: AudioResult?
        var windows: [AudioWindow] = []
        var st = Stats()
        /** ajuste por partes (cortes) a aplicar reescrevendo os tempos; nil = ajuste global */
        var pieces: [AudioSegment]?
        /** outra legenda PT que o áudio confirmou quando a ativa foi recusada (ouvir uma vez, testar todas) */
        var alt: Alt?
        /** o que se fez depois da análise (v3): outras legendas testadas, janela extra de confirmação, troços; nil = não correu (ver AudioNearFlow.Out) */
        var flow: AudioNearFlow.Out?
        var near: AudioSyncSession.NearStats?
        /** erro estimado da correção final (ms) e se foi preciso confirmá-la (ver AudioDecision) */
        var estErrMs = 0.0
        /** v4/B2: o ficheiro é um vídeo de aviso (muito mais curto do que o título): a FONTE não serve (não é falha de captura); quem chama passa à fonte seguinte */
        var unavailable = false
        /** v4/T1-T2: este resultado já tinha sido entregue antes (early) e a auditoria o confirmou (auditSame) ou o reviu */
        var earlyDelivered = false, auditSame = false
        /** v5: o resultado do fluxo consenso + arbitragem (nil = não correu) e a linha de números dele; v5Fallback = não havia grupo: quem chama usa o caminho v4 */
        var v5: AudioV5Flow.Out?
        var v5Line = ""
        /** só números: fases do motor (espera das janelas, consenso, árbitro por ronda, CPU do fio do motor, VAD) */
        var v5Phases = ""
        var v5Fallback = false
        /** v5: estado do árbitro depois do último pedido (NEED_MORE = o v4 pode ser consultado, com a regra de AudioV5Flow.v4Agrees) */
        var v5State = -1
        var v5Subs: [AudioV5Flow.SubIn] = []
        var v5Kept: [V5Sub] = []
        /** o v4 foi consultado e a hipótese dele coincide com a melhor ou a segunda do v5 (só assim o v4 conta) */
        var v4Counted = false
    }

    /** uma legenda para o v5: índice no conjunto de candidatas do app (-1 = referência de outro idioma), texto, se é PT (pode ser mostrada) e a variante PT-PT/PT-BR */
    struct V5Sub {
        let poolIdx: Int
        let id: String
        let text: String?
        let pt: Bool
        let variant: Int
        /** já lidas (a bancada tem as falas e não o texto); nil = ler de text */
        let cues: [AudioCue]?
        /** termos de release em comum com o nome do ficheiro (só desempata) */
        var rel = 0
        init(_ poolIdx: Int, _ id: String, text: String?, pt: Bool, variant: Int) { self.poolIdx = poolIdx; self.id = id; self.text = text; self.pt = pt; self.variant = variant; self.cues = nil }
        init(_ poolIdx: Int, _ id: String, cues: [AudioCue], pt: Bool, variant: Int) { self.poolIdx = poolIdx; self.id = id; self.text = nil; self.pt = pt; self.variant = variant; self.cues = cues }
    }

    /** o consenso corre no máximo com este número de legendas: a ativa, as outras PT e depois as referências (igual ao Android) */
    static let v5MaxSubs = 8
    /** limite de leitura (bytes) das janelas curtas EXTRA; 0 = sem limite */
    static var v5ExtraBudget = 256 << 20

    /** a melhor outra legenda confirmada pelas janelas já capturadas */
    final class Alt {
        var id = -1
        var dec = AudioDecision()
        var result: AudioResult?
        var tested = 0
        var scanMs = 0
    }

    // ---- janelas já capturadas e passadas pelo VAD (não dependem da legenda): servem a todas as legendas candidatas e às tentativas seguintes
    private var wcache: [AudioWindow] = []
    private var wcacheKey = ""
    /** v4/B2: a duração esperada do título (a que quem chama deu) e se uma captura provou que o ficheiro é um vídeo de aviso (sem bytes lidos no Mac, só a duração do leitor decide: ver PlayerFlow.checkNotice) */
    private var expectedMs = 0
    private var noticeSeen = false
    private var noticeMs = 0
    private let wcacheLock = NSLock()

    /** o áudio é o mesmo enquanto o filme for o mesmo */
    func cacheKey(_ url: URL, _ durMs: Int) {
        let k = url.absoluteString + "|" + String(durMs)
        wcacheLock.lock(); defer { wcacheLock.unlock() }
        expectedMs = durMs
        noticeSeen = false
        noticeMs = 0
        if k != wcacheKey { wcache = []; wcacheKey = k }
    }

    private func cachedExact(_ st: Int, _ ln: Int) -> AudioWindow? {
        wcacheLock.lock(); defer { wcacheLock.unlock() }
        return wcache.first { $0.startMs == st && $0.durationMs == ln }
    }

    private func cachePut(_ w: AudioWindow) {
        wcacheLock.lock(); defer { wcacheLock.unlock() }
        if wcache.count < 24 && !wcache.contains(where: { $0.startMs == w.startMs && $0.durationMs == w.durationMs }) { wcache.append(w) }
    }

    func cachedWindows() -> [AudioWindow] {
        wcacheLock.lock(); defer { wcacheLock.unlock() }
        return wcache
    }

    /** testa as outras legendas contra as janelas em cache, uma de cada vez (incremental: pára se cancelado); só devolve uma que passa nas MESMAS portas */
    private func scanOthers(_ others: [AudioCandidateScan.Cand], _ durMs: Int, _ nowMs: Int, _ P: AudioAligner.Params) -> Alt? {
        let ws = cachedWindows()
        if others.isEmpty || ws.isEmpty { return nil }
        let t0 = AudioSyncCore.nowMs()
        var rows: [AudioCandidateScan.Row] = []
        var tested = 0
        for c in others {
            if cap.isCancelled { break }
            let r = AudioCandidateScan.score(c, ws, durMs, nowMs, 0, P)
            tested += 1
            rows.append(r)
            log("legenda alternativa #\(c.id): " + (r.decision?.note ?? "sem resultado") + " (\(r.ms) ms)")
            Thread.sleep(forTimeInterval: 0.02)   // cede a CPU ao filme entre uma legenda e outra
        }
        let b = AudioCandidateScan.best(rows)
        let ms = AudioSyncCore.nowMs() - t0
        log("alternativas: \(tested) de \(others.count) testadas em \(ms) ms sobre \(ws.count) janelas já capturadas; escolhida=" + (b == nil ? "nenhuma" : "#\(b!.cand.id)"))
        guard let bb = b, let d = bb.decision else { return nil }
        let a = Alt()
        a.id = bb.cand.id; a.dec = d; a.result = bb.result; a.tested = tested; a.scanMs = ms
        return a
    }

    final class Check {
        var out: AudioRecheck.Out?
        var window: AudioWindow?
        /** o modelo atual explica o áudio desta janela */
        var explained = false
        var kind = Kind.error
        var note = ""
        var tookMs = 0, cpuMs = 0
    }

    private let dir: URL
    private let cap = AudioCap()
    /** capturas extras em paralelo (botão numa rede lenta: as latências de cada busca se sobrepõem em vez de somar); cada uma tem o seu player */
    private var extraCaps: [AudioCap] = []
    private let extraLock = NSLock()
    private let vadLock = NSLock()
    private let statLock = NSLock()
    /** quantas janelas capturar ao mesmo tempo na etapa 1 (1 = uma de cada vez, o que a análise automática faz para não disputar a rede com o filme) */
    var parallel = 1
    private var vad: AudioVad?
    private var vadName = "?"
    private let busyLock = NSLock()
    private var busyFlag = false
    /** só nos testes: força o VAD por DSP (reserva) em vez do Silero */
    var forceDsp = false
    private let runLock = NSRecursiveLock()
    /** execução autorizada: quem arranca uma análise (thread principal, `prepare`) põe aqui o seu token; uma análise que ficou à espera do runLock (p.ex. da pré-captura) com outro token sai logo,
     *  e um cancelamento durante essa espera nunca se perde (as bandeiras só se repõem na thread principal, antes de entregar o trabalho) */
    private let tokLock = NSLock()
    private var activeTok = 0
    private var beganAtMs = 0
    /** quando a análise corrente passou a correr de facto (depois de esperar pelo runLock); 0 = ainda não */
    var runBeganAt: Int { tokLock.lock(); defer { tokLock.unlock() }; return beganAtMs }
    var logger: ((String) -> Void)?
    /** (janela atual, total) a cada captura: o botão mostra o andamento (chamado fora da thread principal) */
    var progress: ((Int, Int) -> Void)?

    init() {
        dir = FileManager.default.temporaryDirectory.appendingPathComponent("frameplay-audiosync-\(ProcessInfo.processInfo.processIdentifier)")
    }

    var busy: Bool { busyLock.lock(); defer { busyLock.unlock() }; return busyFlag }
    private func setBusy(_ b: Bool) { busyLock.lock(); busyFlag = b; busyLock.unlock() }

    /** thread principal, ANTES de entregar a análise à fila: repõe as bandeiras de cancelamento e fixa o token */
    func prepare(_ tok: Int) {
        tokLock.lock(); activeTok = tok; beganAtMs = 0; tokLock.unlock()
        resetCancel()
    }

    /** repõe só as bandeiras de cancelamento (thread principal) */
    func resetCancel() {
        cap.reset()
        extraLock.lock(); let ex = extraCaps; extraLock.unlock()
        for e in ex { e.reset() }
    }

    /** dentro do runLock: false = esta execução foi cancelada ou substituída enquanto esperava; tok < 0 = sem token (botão): repõe como antes */
    private func began(_ tok: Int) -> Bool {
        if tok < 0 { cap.reset(); return true }
        tokLock.lock(); defer { tokLock.unlock() }
        if tok != activeTok { return false }
        beganAtMs = AudioSyncCore.nowMs()
        return !cap.isCancelled
    }

    /** cancela o que estiver rodando (pode ser chamado de qualquer thread) */
    func cancel() {
        cap.cancel()
        extraLock.lock(); let ex = extraCaps; extraLock.unlock()
        for e in ex { e.cancel() }
    }
    private var anyCancelled: Bool { return cap.isCancelled }

    /** cancela e libera o player de captura e o ONNX Runtime sem prender quem chama (a thread principal): espera a execução acabar */
    func close() {
        cancel()
        DispatchQueue.global(qos: .utility).async { [self] in
            runLock.lock()
            cap.close()
            extraLock.lock(); let ex = extraCaps; extraCaps = []; extraLock.unlock()
            for e in ex { e.close() }
            vad = nil
            runLock.unlock()
            try? FileManager.default.removeItem(at: dir)
        }
    }

    private func log(_ s: String) { logger?("AUDIOSYNC " + s) }

    private func theVad() -> AudioVad {
        if let v = vad { return v }
        if !forceDsp, let s = AudioSileroVad.make(log: { [weak self] in self?.log("Silero indisponível: " + $0) }) {
            vad = s
            vadName = "silero"
        } else {
            // ONNX Runtime não carregou neste Mac (biblioteca/arquitetura/memória): usa o VAD por DSP (sem biblioteca nativa)
            if !forceDsp { log("usando o VAD por DSP") }
            let d = AudioDspVad()
            vad = d
            vadName = d.name
        }
        return vad!
    }

    /**
     * O tamanho do arquivo (bytes) pelo servidor, ou -1. Muitos servidores de links diretos recusam o HEAD (403/405): então pede só o
     * primeiro byte (Range: bytes=0-0) e lê o total em Content-Range.
     */
    static func contentLength(_ url: URL) -> Int {
        guard let sc = url.scheme, sc.hasPrefix("http") else { return -1 }
        let n = probe(url, head: true)
        return n > 0 ? n : probe(url, head: false)
    }

    private static func probe(_ url: URL, head: Bool) -> Int {
        var req = URLRequest(url: url)
        req.httpMethod = head ? "HEAD" : "GET"
        req.timeoutInterval = 8
        req.setValue("Mozilla/5.0 (Macintosh) FramePlay", forHTTPHeaderField: "User-Agent")
        if !head { req.setValue("bytes=0-0", forHTTPHeaderField: "Range") }
        let sem = DispatchSemaphore(value: 0)
        var len = -1
        let task = URLSession.shared.dataTask(with: req) { _, resp, _ in
            if let h = resp as? HTTPURLResponse, h.statusCode < 400 {
                if let cr = h.value(forHTTPHeaderField: "Content-Range"), let slash = cr.lastIndex(of: "/"), let t = Int(cr[cr.index(after: slash)...].trimmingCharacters(in: .whitespaces)) { len = t }
                else if h.statusCode == 200, h.expectedContentLength > 0 { len = Int(h.expectedContentLength) }
            }
            sem.signal()
        }
        task.resume()
        if sem.wait(timeout: .now() + 9) == .timedOut { task.cancel(); return -1 }
        return len
    }

    /** primeira resposta visível desejada numa rede lenta (ms): o tamanho das janelas é escolhido para as 3 primeiras caberem aqui */
    static let firstAnswerTargetMs = 85_000

    struct Link {
        var ttfbMs = -1
        var kbps = -1
        var size = -1
        var http = false
        /** velocidade da rede / débito do filme: segundos de filme que chegam por segundo (0 = não se sabe) */
        func rate(durMs: Int) -> Double {
            if kbps <= 0 || size <= 0 || durMs <= 0 { return 0 }
            return Double(kbps) * 1024.0 / (Double(size) / (Double(durMs) / 1000.0))
        }
    }

    /** Mede a rede em ~1-3 s: um pedido Range de 700 kB na posição do filme (segue redirecionamentos); mede o primeiro byte e a velocidade. Também aquece o
        caminho (o servidor de torrent começa a buscar essas peças, que a primeira janela vai pedir). Arquivo local ou sem resposta: tudo -1. */
    static func probeLink(_ url: URL, posMs: Int, durMs: Int, budgetMs: Int) -> Link {
        var l = Link()
        guard let sc = url.scheme, sc.hasPrefix("http") else { return l }
        l.http = true
        let tSize = Date()
        let size = probe(url, head: false)   // 1 pedido Range de 1 byte: o tamanho (Content-Range) e a latência de uma ida-e-volta (sem o HEAD, que muitos servidores recusam)
        let sizeMs = Int(Date().timeIntervalSince(tSize) * 1000)
        l.size = size
        if size <= 0 { return l }
        let at = max(0, min(size - 800_000, Int(Double(size) * Double(max(0, posMs)) / Double(max(1, durMs)))))
        var req = URLRequest(url: url)
        req.timeoutInterval = Double(budgetMs) / 1000.0
        req.setValue("bytes=\(at)-\(at + 700_000 - 1)", forHTTPHeaderField: "Range")
        req.setValue("Mozilla/5.0 (Macintosh) FramePlay", forHTTPHeaderField: "User-Agent")
        let pr = LinkProbe(limit: 700_000)
        let cfg = URLSessionConfiguration.ephemeral
        cfg.timeoutIntervalForRequest = Double(budgetMs) / 1000.0
        let sess = URLSession(configuration: cfg, delegate: pr, delegateQueue: nil)
        let t0 = Date()
        let task = sess.dataTask(with: req)
        task.resume()
        _ = pr.sem.wait(timeout: .now() + .milliseconds(budgetMs))
        task.cancel()
        sess.invalidateAndCancel()
        pr.lock.lock()
        defer { pr.lock.unlock() }
        l.ttfbMs = sizeMs
        if let f = pr.firstAt {
            l.ttfbMs = min(sizeMs, Int(f.timeIntervalSince(t0) * 1000))
            let end = pr.lastAt ?? f
            // velocidade depois do primeiro pedaço (o primeiro marca o fim da latência)
            let span = end.timeIntervalSince(f)
            if pr.bytes > pr.firstBytes && span > 0.05 { l.kbps = Int(Double(pr.bytes - pr.firstBytes) / span / 1024.0) }
            else if pr.bytes > 0 { l.kbps = Int(Double(pr.bytes) / max(0.05, end.timeIntervalSince(t0)) / 1024.0) }
        }
        return l
    }

    /** tamanho das janelas: a maior de 90/75/60 s (menos de 60 s não passa no alinhador: estudo em Java, 40 s nunca aceitou) cujas 3 janelas (com a latência de cada busca) cabem em targetMs; 90 s se a rede é rápida,
        60 s se não se conseguiu medir (nem todo servidor deixa), 60 s no mínimo */
    static func windowLenMs(_ link: Link, durMs: Int, targetMs: Int) -> Int {
        let rate = link.rate(durMs: durMs)
        if !link.http { return 90_000 }                       // arquivo local: rápido
        if link.ttfbMs < 0 || rate <= 0 { return 60_000 }     // http sem medida (servidor que não deixa): 60 s
        // cada janela custa ~4 idas-e-voltas (cabeçalho, índice, busca, dados) + len / rate
        let lat = Double(max(link.ttfbMs, 30)) * 4.0 / 1000.0
        for len in [90_000, 75_000, 60_000] {
            let t = 3.0 * (lat + Double(len) / 1000.0 / rate) * 1000.0
            if t <= Double(targetMs) { return len }
        }
        return 60_000
    }

    /** leitura estimada (bytes) para `seconds` s de filme: o tamanho do arquivo repartido pela duração; -1 se não deu para saber */
    static func estimateBytes(_ url: URL, _ durMs: Int, _ seconds: Int) -> Int {
        let len = contentLength(url)
        return len > 0 && durMs > 0 ? Int(Double(len) / Double(durMs) * 1000.0 * Double(seconds)) : -1
    }

    static func mb(_ bytes: Int) -> String {
        return bytes >= 1 << 30 ? String(format: "%.1f GB", Double(bytes) / 1073741824.0).replacingOccurrences(of: ".", with: ",") : "\(bytes >> 20) MB"
    }

    private static func countSpeech(_ cues: [AudioCue]) -> Int {
        var n = 0
        for c in cues where c.speech { n += 1 }
        return n
    }

    // ---------------------------------------------------------------- medidas
    private static func threadCpuMs() -> Int {
        var ts = timespec()
        if clock_gettime(CLOCK_THREAD_CPUTIME_ID, &ts) != 0 { return 0 }
        return Int(ts.tv_sec) * 1000 + Int(ts.tv_nsec) / 1_000_000
    }

    static func nowMs() -> Int { return Int(DispatchTime.now().uptimeNanoseconds / 1_000_000) }

    /** memória residente do processo, em KB */
    static func rssKb() -> Int {
        var info = mach_task_basic_info()
        var count = mach_msg_type_number_t(MemoryLayout<mach_task_basic_info>.size / MemoryLayout<natural_t>.size)
        let kr = withUnsafeMutablePointer(to: &info) {
            $0.withMemoryRebound(to: integer_t.self, capacity: Int(count)) { task_info(mach_task_self_, task_flavor_t(MACH_TASK_BASIC_INFO), $0, &count) }
        }
        return kr == KERN_SUCCESS ? Int(info.resident_size) / 1024 : 0
    }

    /** por que a última captura falhou (frase curta, para o registro e para o aviso) */
    private var lastCapFail = ""
    /** quanto demorou (s) a última captura que veio (para saber se cabe mais uma no tempo que resta) */
    private var lastWallS = 0.0


    // ---------------------------------------------------------------- engasgo do filme: pausa/retoma (nunca cancela tudo)
    func pauseCapture(_ p: Bool) {
        cap.setPaused(p)
        extraLock.lock(); let ex = extraCaps; extraLock.unlock()
        for e in ex { e.setPaused(p) }
        log(p ? "captura em pausa: o filme engasgou (o tempo do vídeo parou)" : "captura retomada: o filme voltou a andar")
    }

    // ---------------------------------------------------------------- rede medida em paralelo (nunca bloqueia o começo da captura)
    private var linkInfo: Link?
    private var linkKey = ""
    private let linkLock = NSLock()

    /** começa a medir a rede em segundo plano (uma vez por filme); a análise usa o valor se já chegou, senão o padrão do tipo de arquivo */
    func probeLinkAsync(_ url: URL, posMs: Int, durMs: Int) {
        let k = url.absoluteString
        linkLock.lock()
        if linkKey == k { linkLock.unlock(); return }
        linkKey = k
        linkInfo = nil
        linkLock.unlock()
        DispatchQueue.global(qos: .utility).async { [weak self] in
            let l = AudioSyncCore.probeLink(url, posMs: posMs, durMs: durMs, budgetMs: 10_000)
            self?.linkLock.lock()
            if self?.linkKey == k { self?.linkInfo = l }
            self?.linkLock.unlock()
            self?.log("rede (medida em paralelo): primeiro byte \(l.ttfbMs) ms, \(l.kbps) KB/s, arquivo \(l.size >> 20) MB")
        }
    }

    func knownLink(_ url: URL) -> Link? {
        linkLock.lock(); defer { linkLock.unlock() }
        return linkKey == url.absoluteString ? linkInfo : nil
    }

    /** o que se sabe da rede sem esperar: arquivo local = rápido; http medido = o medido; http ainda sem medida = desconhecido (janelas de 60 s) */
    func linkNow(_ url: URL) -> Link {
        if let l = knownLink(url) { return l }
        var l = Link()
        l.http = url.scheme?.hasPrefix("http") ?? false
        return l
    }

    /** quantas janelas capturar ao mesmo tempo: arquivo local, ou rede pelo menos 8 vezes mais rápida que o filme; senão uma de cada vez (não disputa a rede com o filme) */
    func suggestedParallel(_ url: URL, durMs: Int) -> Int {
        if let v = ProcessInfo.processInfo.environment["FP_AUDIO_PARALLEL"], let n = Int(v), n >= 1 { return min(3, n) }
        let l = linkNow(url)
        if !l.http { return 3 }
        return l.rate(durMs: durMs) >= 8.0 ? 3 : 1
    }

    /** janela de uma janela pré-capturada que serve de janela 1 do plano (começa até tol ms de onde o plano a queria e tem pelo menos 55 s) */
    private func cachedNear(_ st: Int, _ tolMs: Int) -> AudioWindow? {
        wcacheLock.lock(); defer { wcacheLock.unlock() }
        return wcache.filter { abs($0.startMs - st) <= tolMs && $0.durationMs >= 55_000 }.min { abs($0.startMs - st) < abs($1.startMs - st) }
    }

    /** A janela pré-capturada (às cegas, sem legenda) só serve se tiver fala suficiente segundo as falas da legenda; senão captura-se a planeada. */
    private func preServe(_ pre: AudioWindow, _ cues: [AudioCue], planSt: Int, planLen: Int, minAbs: Double) -> Bool {
        let dPre = AudioSyncSession.density(cues, pre)
        let dPlan = AudioSyncSession.density(cues, AudioWindow(startMs: planSt, p: [Float](repeating: 0, count: max(1, planLen / 10))))
        return dPre >= minAbs || dPre >= 0.6 * dPlan
    }

    /**
     * Pré-captura: logo depois do primeiro quadro, antes de a legenda existir, ouve UMA janela perto da posição atual (o áudio não depende da legenda). Quando a legenda
     * ficar pronta, a análise já tem a janela 1. Não conta como análise (não mexe em nada); cancelável; segura o runLock (a análise espera por ela, e ela é a janela 1).
     */
    @discardableResult
    func precapture(url: URL, durMs: Int, posMs: Int) -> Bool {
        runLock.lock()
        defer { runLock.unlock() }
        if cap.isCancelled { return false }   // as bandeiras repõem-se na thread principal (resetCancel), nunca aqui: um cancelamento durante a espera pelo runLock vale
        if durMs < AudioSyncCore.minDurationMs { return false }
        let tmp = Outcome()
        begin(tmp)
        cacheKey(url, durMs)
        probeLinkAsync(url, posMs: posMs, durMs: durMs)
        let local = !(url.scheme?.hasPrefix("http") ?? false)
        let len = local ? 90_000 : 60_000
        var st = max(posMs + 5000, durMs / 25)
        let hi = durMs - durMs / 25 - len
        if st > hi { st = max(durMs / 25, hi) }
        st = st / 10 * 10
        if cachedNear(st, 45_000) != nil { return true }
        let t0 = AudioSyncCore.nowMs()
        guard let w = captureWindow(url, st, len, tmp, deadline: AudioSyncCore.nowMs() + 170_000) else {
            log("pré-captura falhou (\(lastCapFail))")
            return false
        }
        cachePut(w)
        log("pré-captura: janela de \(len / 1000) s em \(st / 1000) s pronta em \(AudioSyncCore.nowMs() - t0) ms (antes de a legenda estar pronta)")
        return true
    }

    /**
     * Conferência de uma legenda que já vem com referência fiável (casa com o hash do arquivo): UMA janela de áudio, sem decidir nada novo. KEEP (o modelo atual explica o áudio)
     * quer dizer "está certa": não se mexe em nada. Qualquer outra resposta devolve explained = false e a análise normal corre (a janela fica em cache).
     */
    func confirmOne(url: URL, subText: String?, durMs: Int, nowMs: Int, delayMs: Int, budgetMs: Int) -> Check {
        runLock.lock()
        defer { runLock.unlock() }
        let ck = Check()
        cap.reset()
        let tmp = Outcome()
        begin(tmp)
        cacheKey(url, durMs)
        let cues = AudioCue.parseSrt(subText)
        if AudioSyncCore.countSpeech(cues) < AudioSyncCore.minSpeechCues || durMs < AudioSyncCore.minDurationMs { ck.kind = .skipped; ck.note = "sem condições"; return ck }
        probeLinkAsync(url, posMs: nowMs, durMs: durMs)
        let local = !(url.scheme?.hasPrefix("http") ?? false)
        let len = local ? 90_000 : 60_000
        var st = max(nowMs + 5000, durMs / 25)
        let hi = durMs - durMs / 25 - len
        if st > hi { st = max(durMs / 25, hi) }
        st = st / 10 * 10
        var w = cachedNear(st, 45_000)
        if let ww = w, !preServe(ww, cues, planSt: st, planLen: len, minAbs: 0.10) { log("pré-captura com pouca fala: captura-se a janela planeada"); w = nil }
        if w == nil {
            w = captureWindow(url, st, len, tmp, deadline: AudioSyncCore.nowMs() + budgetMs)
            if let ww = w { cachePut(ww) }
        }
        guard let win = w else { ck.kind = .error; ck.note = "captura falhou: \(lastCapFail)"; return ck }
        ck.window = win
        // como no Android (runConfirm): o alinhador completo com UMA janela; só confirma se aceita, sem correção (banda morta) e com ncc >= confirmMinNcc
        let P = AudioAligner.Params()
        let r = AudioAligner.solve(cues, [win], durMs, P)
        ck.explained = AudioAligner.confirmOk(r, P)
        ck.kind = .ok
        ck.note = (ck.explained ? "confirmada por 1 janela: " : "1 janela não bastou para confirmar: ") + String(format: "aceita=%@ emSincronia=%@ ncc=%.2f z=%.1f", r.accepted ? "sim" : "não", r.inSync ? "sim" : "não", r.nccMean, r.z)
        return ck
    }

    /** teste do guarda de comprimento (só nos testes): captura uma janela de um arquivo com um clique a cada segundo inteiro e mede onde o 1.º clique caiu */
    func captureClicksProbe(url: URL, startMs: Int, lenMs: Int) -> String {
        let c = AudioCap()
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let wav = dir.appendingPathComponent("clk\(startMs).wav")
        defer { try? FileManager.default.removeItem(at: wav); c.close() }
        let co = c.capture(url: url, startMs: startMs, durMs: lenMs, out: wav, timeoutS: 120)
        let pcm = AudioCap.readWav(wav)
        var peaks: [Double] = []
        var i = 0
        while i < pcm.count {
            if abs(Int(pcm[i])) > 12000 { peaks.append(Double(i) / 16.0); i += 8000 } else { i += 1 }   // ms desde o começo do PCM; cliques a ≥ 0,5 s um do outro
        }
        let first = peaks.first ?? -1
        // cliques nos segundos inteiros do filme: o primeiro cai em (teto(inicio/1000)*1000 - inicio) ms
        let exp = Double(((startMs + 999) / 1000) * 1000 - startMs)
        let shift = peaks.isEmpty ? 0 : (first - exp).truncatingRemainder(dividingBy: 1000)
        let sh = shift > 500 ? shift - 1000 : (shift < -500 ? shift + 1000 : shift)
        return String(format: "CAPTURA_TESTE inicio=%d len=%d ok=%d fim=%@ pcm_s=%.3f primeiro_clique_ms=%.1f esperado_ms=%.0f desvio_ms=%.1f cliques=%d", startMs, lenMs, co.ok ? 1 : 0, co.end, co.pcmS, first, exp, sh, peaks.count)
    }

    /** fração mínima do pedido que ainda serve como janela (mais curta) */
    static let minPartial = 0.40

    /**
     * UMA captura (de um pedaço da janela): o PCM que veio e porquê acabou; nil = cancelado. Devolve também o PCM curto (o CaptureFill pede só o RESTO a partir de onde parou).
     * cfg 1 = configuração alternativa: o VLCKit já corre sem descodificação por hardware, por isso a alternativa é um player de captura NOVO (o anterior pode estar preso).
     */
    private func capturePart(_ cp: AudioCap, _ url: URL, _ startMs: Int, _ lenMs: Int, _ o: Outcome, _ deadline: Int?, _ cfg: Int) -> AudioCaptureFill.Part? {
        if cp.isCancelled { return nil }
        let wav = dir.appendingPathComponent("w\(startMs).wav")
        defer { try? FileManager.default.removeItem(at: wav) }
        let t0 = AudioSyncCore.nowMs()
        // com prazo (análise do botão e automática): nenhuma leitura de rede pode passar do prazo; sem prazo (reverificação) é o comportamento de sempre
        let budgetS = deadline.map { Double($0 - AudioSyncCore.nowMs()) / 1000.0 } ?? 420
        if cfg == 1 { cp.close() }
        let co: AudioCap.Out
        if deadline == nil { co = cp.capture(url: url, startMs: startMs, durMs: lenMs, out: wav, timeoutS: 420, minPartialS: 0) }
        else {
            // primeiro dado em 30 s, parada de 20 s; o PCM que vier, mesmo curto, volta (quem decide se serve é o CaptureFill)
            co = cp.capture(url: url, startMs: startMs, durMs: lenMs, out: wav, timeoutS: max(5, budgetS), firstDataS: 30, stallS: 20, minPartialS: 0)
        }
        statLock.lock()
        o.st.captureWallMs += AudioSyncCore.nowMs() - t0
        o.st.pausedMs += Int(co.pausedS * 1000)
        statLock.unlock()
        var p = AudioCaptureFill.Part()
        p.end = co.end
        p.wallS = co.wallS
        if !co.ok { p.failed = true; log("captura falhou em \(startMs / 1000) s: \(co.end)"); return cp.isCancelled ? nil : p }
        lastWallS = co.wallS
        var pcm = AudioCap.readWav(wav)
        // guarda de comprimento: o comprimento obtido contra o pedido. Sobra (> 150 ms) numa captura que acabou por si: o motor assume que o PCM começa em startMs e acaba
        // em startMs + lenMs; o excesso é cortado do FIM (de que lado ele realmente cai é medido pela prova "cliques"; ver CAPTURA_TESTE) e fica no registro
        let want = 16 * lenMs
        let excessMs = Double(pcm.count - want) / 16.0
        log(String(format: "captura %d s +%d s: %.2f s de PCM em %.2f s (%@) primeiro_dado=%.1f s%@", startMs / 1000, lenMs / 1000, co.pcmS, co.wallS, co.end, co.firstDataS, cfg >= 0 ? " cfg=\(cfg)" : ""))
        if co.end == "fim" && excessMs > 150 {
            statLock.lock(); o.st.guardExcess += 1; statLock.unlock()
            log(String(format: "guarda de comprimento: a janela de %d s em %d s veio com %.0f ms a mais; corto do fim", lenMs / 1000, startMs / 1000, excessMs))
            pcm.removeLast(pcm.count - want)
        }
        p.pcm = pcm
        statLock.lock(); o.st.pcmS.append(Double(pcm.count) / 16000.0); statLock.unlock()
        if pcm.count < want * 97 / 100 { log("captura curta: \(pcm.count / 16000) s de \(lenMs / 1000) s (\(co.end))") }
        return p
    }

    private func captureWindow(_ url: URL, _ startMs: Int, _ lenMs: Int, _ o: Outcome, deadline: Int? = nil, using capObj: AudioCap? = nil) -> AudioWindow? {
        let cp = capObj ?? cap
        // se a captura acaba CEDO por um motivo anormal (o VLC parou, erro, ligação cortada: "o áudio veio curto (10 s de 90 s)"), pede o RESTO a partir de onde parou e junta;
        // se ainda ficar abaixo do mínimo útil, tenta a janela inteira com a configuração alternativa (ver AudioCaptureFill)
        let f = AudioCaptureFill.fill(startMs, lenMs, { s, l, cfg in
            self.capturePart(cp, url, s, l, o, deadline, cfg)
        }, AudioSyncCore.minPartial, 3, { cp.isCancelled || (deadline.map { AudioSyncCore.nowMs() >= $0 } ?? false) }, expectedMs: expectedMs)
        if f.notice {
            wcacheLock.lock(); noticeSeen = true; noticeMs = f.noticeMs; wcacheLock.unlock()
            lastCapFail = f.fail
            log("janela de \(startMs / 1000) s: \(f.fail) [\(f.trail)]: a fonte não serve (não é falha de captura), sem mais tentativas")
            return nil
        }
        if f.parts > 1 || f.pcm == nil { log("janela de \(startMs / 1000) s: \(f.parts) \(f.parts == 1 ? "captura" : "capturas") [\(f.trail)]" + (f.pcm == nil ? " -> não serviu: \(f.fail)" : f.complete ? " -> completa" : " -> cortada (serve)")) }
        guard let pcm = f.pcm else {
            if f.fail != "cancelado" && !cp.isCancelled { lastCapFail = f.fail.hasPrefix("o áudio veio curto") ? f.fail + " [" + f.trail + "]" : f.fail }
            return nil
        }
        statLock.lock()
        if !f.complete { o.st.partialWindows += 1 }
        o.st.capParts += f.parts - 1
        statLock.unlock()
        vadLock.lock()
        defer { vadLock.unlock() }
        let c0 = AudioSyncCore.threadCpuMs(), w0 = AudioSyncCore.nowMs()
        var vd = theVad()
        var p = vd.speechProb(pcm, pcm.count, 16000)
        if p.count < pcm.count / 160 - 2 && vadName == "silero" {
            // o ONNX Runtime falhou no meio: troca de vez para o VAD por DSP
            log("Silero falhou (\(audioVadLastError(vd))): usando o VAD por DSP")
            let d = AudioDspVad()
            vad = d; vadName = d.name; vd = d
            p = vd.speechProb(pcm, pcm.count, 16000)
        }
        o.st.vadCpuMs += AudioSyncCore.threadCpuMs() - c0
        o.st.vadMs += AudioSyncCore.nowMs() - w0
        o.st.vad = vadName
        return AudioWindow(startMs: startMs, p: p)
    }

    private func begin(_ o: Outcome) {
        o.st.rssStartKb = AudioSyncCore.rssKb()
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
    }

    private func end(_ o: Outcome, _ cpu0: Int, _ wall0: Int) {
        o.st.totalCpuMs = AudioSyncCore.threadCpuMs() - cpu0
        o.st.totalWallMs = AudioSyncCore.nowMs() - wall0
        o.st.rssEndKb = AudioSyncCore.rssKb()
    }

    /**
     * Sincronização completa (3 janelas de 90 s no plano por densidade de falas).
     * nowMs: posição do vídeo agora; currentDelay: atraso aplicado agora (a decisão de mexer compara com ele);
     * maxBytes: pula (.skipped) se a leitura estimada das 3 janelas passar disto; noLimit = botão do usuário (nunca pula)
     */
    /** earlyHook (v4/T1-T2; nil = como no v3: um só resultado, no fim): recebe, logo que a etapa 1 decide (já certa, ou correção pequena), o resultado a mostrar já; a janela tardia e a 3.ª janela
     correm depois como auditoria e a Outcome devolvida é a final (earlyDelivered; auditSame = a auditoria confirmou o que já se mostrou) */
    func run(tok: Int = -1, url: URL, subText: String?, durMs: Int, nowMs: Int, currentDelay: Int, maxBytes: Int, budgetMs: Int = 285_000, others: [AudioCandidateScan.Cand] = [], earlyHook: ((Outcome) -> Void)? = nil, skipFar: Bool = false) -> Outcome {
        runLock.lock()
        defer { runLock.unlock() }
        setBusy(true)
        defer { setBusy(false) }
        let o = Outcome()
        let cpu0 = AudioSyncCore.threadCpuMs(), wall0 = AudioSyncCore.nowMs()
        defer { end(o, cpu0, wall0) }
        if !began(tok) { o.kind = .cancelled; o.note = "cancelado antes de começar"; return o }
        begin(o)
        cacheKey(url, durMs)
        let cues = AudioCue.parseSrt(subText)
        if AudioSyncCore.countSpeech(cues) < AudioSyncCore.minSpeechCues { o.kind = .refused; o.note = "poucas falas na legenda"; o.msg = "A legenda tem poucas falas para conferir pelo áudio."; return o }
        if durMs <= 0 { o.kind = .skipped; o.note = "duração desconhecida"; o.msg = "A duração do filme ainda não é conhecida."; return o }
        if durMs < AudioSyncCore.minDurationMs { o.kind = .skipped; o.note = "vídeo curto"; o.msg = "O vídeo é curto demais para conferir pelo áudio."; return o }
        if maxBytes == AudioSyncCore.noLimit {
            // sem limite: a primeira captura começa já; a estimativa (só para o registro) é calculada ao lado, sem esperar
            let ob = o
            DispatchQueue.global(qos: .utility).async { ob.st.estBytes = AudioSyncCore.estimateBytes(url, durMs, AudioSyncCore.winMs * AudioSyncCore.nWin / 1000) }
        } else {
            o.st.estBytes = AudioSyncCore.estimateBytes(url, durMs, AudioSyncCore.winMs * AudioSyncCore.nWin / 1000)
        }
        if maxBytes != AudioSyncCore.noLimit && o.st.estBytes > maxBytes {
            o.kind = .skipped
            o.note = "leitura estimada de \(o.st.estBytes >> 20) MB passa do limite de \(maxBytes >> 20) MB: só pelo botão"
            o.msg = "Ficheiro muito pesado para analisar sozinho (≈ \(AudioSyncCore.mb(o.st.estBytes)) a ler). Usa Sincronizar automaticamente para analisar."
            return o
        }
        var P0 = AudioAligner.Params()
        P0.posMs = nowMs   // v4/A3: os trechos já vistos (atrás da posição) não exigem prova
        P0.farWindows = !skipFar   // v4 passo 3 / X1
        let P = P0
        var earlyDec: AudioDecision? = nil
        var ec: AudioSyncSession.Early? = nil
        if earlyHook != nil { ec = { er, n, two in
            guard let d = AudioDecision.early(er, nowMs, currentDelay, P, two: two) else { return }   // nada seguro para mostrar já: espera pelo resultado final
            earlyDec = d
            let eo = Outcome()
            AudioSyncCore.applyDecision(eo, d)
            eo.result = er
            eo.estErrMs = d.estErrMs
            eo.earlyDelivered = true
            eo.st.windows = n
            eo.note = "[cedo, com \(n) janelas" + (two ? ", já certa" : "") + "] " + d.note
            self.log("resultado cedo (\(n) janelas): \(d.note) (a auditoria corre a seguir)")
            earlyHook?(eo)
        } }
        // PRAZO: a análise inteira acaba (com resposta) em budgetMs, qualquer que seja a rede. Antes eram ~9 janelas de 90 s espalhadas pelo filme
        // (≈ 12 min de áudio, cada uma com busca longe do começo): numa rede lenta (torrent, link direto com redirecionamentos) passava dos 300 s sempre.
        // Agora: mede a rede, escolhe o tamanho das janelas, ouve 3 janelas à frente da posição atual e só vai mais longe se o alinhador não aceitar.
        let deadline = AudioSyncCore.nowMs() + budgetMs
        let reserveMs = 12_000   // resolver (alinhador) + VAD da última janela
        // a sonda de rede NÃO bloqueia mais o começo da captura: corre em paralelo (e já correu durante a pré-captura); sem medida, 60 s para http e 90 s para arquivo local
        probeLinkAsync(url, posMs: nowMs, durMs: durMs)
        let link = linkNow(url)
        o.st.linkTtfbMs = link.ttfbMs
        o.st.linkKBps = link.kbps
        let lenMs = AudioSyncCore.windowLenMs(link, durMs: durMs, targetMs: min(AudioSyncCore.firstAnswerTargetMs, budgetMs / 2))
        o.st.winLenS = lenMs / 1000
        log("rede: primeiro byte \(link.ttfbMs) ms, \(link.kbps) KB/s, arquivo \(link.size >> 20) MB, janelas de \(lenMs / 1000) s (prazo \(budgetMs / 1000) s)")
        var used: [AudioWindow] = []
        var stats = AudioSyncSession.NearStats()
        var failedAt = 0
        var first = true
        let c0 = AudioSyncCore.threadCpuMs(), w0 = AudioSyncCore.nowMs()
        // etapa 1 em paralelo (só o botão): as janelas 2 e 3 começam já, cada uma no seu player; as latências de cada busca (3-4 pedidos por janela) se sobrepõem
        // em vez de somar. O VAD continua um de cada vez. A análise automática (parallel = 1) captura uma por vez para não disputar a rede com o filme.
        final class Slot { let sem = DispatchSemaphore(value: 0); var win: AudioWindow?; var failed = false }
        var slots: [Int: Slot] = [:]
        let slotLock = NSLock()
        let par = parallel
        let res = AudioSyncSession.analyzeNear(cues, durMs, lenMs, nowMs, 300_000, { st, ln, i, total in
            if self.cap.isCancelled { return nil }
            if let hit = self.cachedExact(st, ln) { self.statLock.lock(); o.st.windows += 1; self.statLock.unlock(); return hit }   // já ouvida (outra tentativa/legenda): sem captura nem VAD
            if i == 0, let pre = self.cachedNear(st, 45_000), self.preServe(pre, cues, planSt: st, planLen: ln, minAbs: 0.25) {   // a pré-captura (feita antes de a legenda existir) serve de janela 1
                self.log("janela 1 reaproveitada da pré-captura: \(pre.startMs / 1000) s (o plano queria \(st / 1000) s)")
                self.statLock.lock(); o.st.windows += 1; self.statLock.unlock()
                return pre
            }
            slotLock.lock(); let sl = slots[st]; slotLock.unlock()
            self.progress?(i + 1, total)
            if let sl = sl {
                // janela já em captura numa linha à parte: espera por ela (no máximo até o prazo)
                let wait = max(1.0, Double(deadline + o.st.pausedMs - reserveMs - AudioSyncCore.nowMs()) / 1000.0 + 5)
                if sl.sem.wait(timeout: .now() + wait) == .timedOut { failedAt = i + 1; return nil }
                sl.sem.signal()
                guard let w = sl.win else { failedAt = i + 1; return nil }
                statLock.lock(); o.st.windows += 1; statLock.unlock()
                return w
            }
            if !first { Thread.sleep(forTimeInterval: 0.5) }   // respiro entre as capturas: o player ao lado não disputa o tempo todo
            first = false
            guard let w = self.captureWindow(url, st, ln, o, deadline: deadline + o.st.pausedMs - reserveMs) else { failedAt = i + 1; return nil }
            statLock.lock(); o.st.windows += 1; statLock.unlock()
            self.cachePut(w)
            return w
        }, P, stop: {
            if self.cap.isCancelled { return true }
            // cabe mais uma janela? (o que a última demorou + folga) senão resolve já com o que tem
            let left = deadline + o.st.pausedMs - reserveMs - AudioSyncCore.nowMs()
            let need = Int(self.lastWallS * 1000) + 3000
            if o.st.windows > 0 && left < need { o.st.outOfTime = true; return true }
            if left < 8000 { o.st.outOfTime = true; return true }
            return false
        }, prefetch: { plan in
            if par < 2 { return }
            // a janela 1 corre na linha desta análise; as outras (até par - 1) começam já, cada uma com o seu AudioCap
            for p in plan.dropFirst().prefix(par - 1) {
                let sl = Slot()
                slotLock.lock(); slots[p[0]] = sl; slotLock.unlock()
                let ac = AudioCap()
                self.extraLock.lock(); self.extraCaps.append(ac); self.extraLock.unlock()
                let start = p[0], ln = p[1]
                Thread.detachNewThread {
                    let w = self.captureWindow(url, start, ln, o, deadline: deadline + o.st.pausedMs - reserveMs, using: ac)
                    sl.win = w
                    sl.failed = w == nil
                    sl.sem.signal()
                }
            }
        }, early: ec, used: &used, stats: &stats)
        o.st.planned = stats.planned
        o.st.solves = stats.solves
        log("janelas usadas: \(used.map { "\($0.startMs / 1000)s" }.joined(separator: ",")) | etapa 1 aceita=\(stats.stage1Accepted) | sem tempo=\(o.st.outOfTime) | falhas=\(stats.failed)" + (skipFar ? " etapa2=só-se-houver-estrutura" : "") + (stats.futile ? " inútil-às=\(stats.futileWins)" : "") + (stats.farFailed > 0 ? " longe-falhadas=\(stats.farFailed)" : ""))
        guard let r = res else {
            if cap.isCancelled { o.kind = .cancelled; o.note = "cancelado"; return o }
            o.kind = .error
            if noticeSeen {
                o.unavailable = true
                o.note = AudioSourceNotice.message(noticeMs)
                o.msg = "Esta fonte é um vídeo de aviso, não o filme. Tenta outra fonte."
            } else if o.st.outOfTime {
                o.note = "sem tempo: só \(used.count) janela(s) em \(budgetMs / 1000) s (rede lenta)"
                o.msg = "A rede está lenta: não deu para ouvir o filme a tempo. Tenta de novo mais tarde ou ajusta à mão."
            } else {
                o.note = "captura da janela \(max(1, failedAt)) falhou: \(lastCapFail)"
                o.msg = "Não consegui ouvir o áudio do filme (\(lastCapFail))."
            }
            return o
        }
        o.windows = used
        o.st.solveCpuMs = AudioSyncCore.threadCpuMs() - c0 - o.st.vadCpuMs
        o.st.solveMs = 0
        o.near = stats
        o.result = r
        o.cuts = r.cutsWarning
        // o que se faz com o resultado (v3): recusada ou suspeita -> as outras legendas PT contra as janelas JÁ ouvidas; suspeita -> janela extra mais tarde no filme
        let nf = AudioNearFlow.finish(cues, r, durMs, nowMs, currentDelay, P, cachedWindows(), others, lenMs, 3 * 300_000 + lenMs, { st, ln in
            if self.cap.isCancelled || AudioSyncCore.nowMs() >= deadline + o.st.pausedMs { return nil }
            if let hit = self.cachedExact(st, ln) { self.statLock.lock(); o.st.windows += 1; self.statLock.unlock(); return hit }
            guard let w = self.captureWindow(url, st, ln, o, deadline: deadline + o.st.pausedMs) else { return nil }
            self.statLock.lock(); o.st.windows += 1; self.statLock.unlock()
            self.cachePut(w)
            return w
        }, { self.cap.isCancelled || AudioSyncCore.nowMs() >= deadline + o.st.pausedMs + 60_000 })
        o.flow = nf
        o.windows = cachedWindows()
        if let ed = earlyDec {
            o.earlyDelivered = true
            o.auditSame = nf.altId < 0 && AudioDecision.same(ed, nf.dec)
            log("auditoria: " + (o.auditSame ? "confirma o resultado que já se mostrou" : "REVÊ o resultado que já se mostrou"))
        }
        AudioSyncCore.applyDecision(o, nf.altId >= 0 ? nf.activeDec : nf.dec)
        o.estErrMs = nf.dec.estErrMs
        if nf.altId >= 0 {
            // a ativa fica recusada (ou rebaixada) e quem chama troca para a outra, já confirmada pelas janelas ouvidas
            let a = Alt()
            a.id = nf.altId; a.dec = nf.dec; a.result = nf.result; a.tested = nf.tried; a.scanMs = nf.scanMs
            o.alt = a
            o.kind = .refused
        }
        if !nf.note.isEmpty { o.note = o.note + " | " + nf.note; log(nf.note) }
        if nf.tried > 0 { log("outras legendas: \(nf.tried) de \(nf.triedOf) testadas em \(nf.scanMs) ms sobre \(cachedWindows().count) janelas já ouvidas; escolhida=" + (nf.altId >= 0 ? "#\(nf.altId)" : "nenhuma")) }
        return o
    }

    /**
     * Legendas v5 (porte de AudioSyncCore.runV5): consenso por tempos entre todas as legendas (a ativa, as outras PT, as referências), arbitragem pelo áudio com janelas de 90 s perto da
     * posição e, se faltar prova, até 6 janelas curtas (12 s) longe delas. O resultado vem na mesma Outcome do v4 (a ativa pode ser trocada por outra do grupo: Outcome.alt). Sem grupo (poucas falas)
     * devolve v5Fallback: quem chama usa o v4. Corre em segundo plano; nunca mexe no player.
     */
    func runV5(tok: Int = -1, url: URL, inAll: [V5Sub], actPos: Int, durMs: Int, posMs: Int, currentDelay: Int, budgetMs: Int) -> Outcome {
        runLock.lock()
        defer { runLock.unlock() }
        setBusy(true)
        defer { setBusy(false) }
        let o = Outcome()
        let cpu0 = AudioSyncCore.threadCpuMs(), wall0 = AudioSyncCore.nowMs()
        defer { end(o, cpu0, wall0) }
        if !began(tok) { o.kind = .cancelled; o.note = "cancelado antes de começar"; return o }
        begin(o)
        cacheKey(url, durMs)
        if durMs <= 0 { o.kind = .skipped; o.note = "duração desconhecida"; o.msg = "A duração do filme ainda não é conhecida."; return o }
        if durMs < AudioSyncCore.minDurationMs { o.kind = .skipped; o.note = "vídeo curto"; o.msg = "O vídeo é curto demais para conferir pelo áudio."; return o }
        if actPos < 0 || actPos >= inAll.count { o.kind = .error; o.note = "legenda ativa fora da lista"; return o }
        // no máximo v5MaxSubs: a ativa primeiro, depois as PT, depois as referências
        var ordered: [V5Sub] = [inAll[actPos]]
        for i in 0..<inAll.count where i != actPos && inAll[i].pt && ordered.count < AudioSyncCore.v5MaxSubs { ordered.append(inAll[i]) }
        for i in 0..<inAll.count where i != actPos && !inAll[i].pt && ordered.count < AudioSyncCore.v5MaxSubs { ordered.append(inAll[i]) }
        var subs: [AudioV5Flow.SubIn] = []
        var kept: [V5Sub] = []
        for (n, x) in ordered.enumerated() {
            let cs = x.cues ?? AudioCue.parseSrt(x.text)
            if n == 0 && AudioSyncCore.countSpeech(cs) < AudioSyncCore.minSpeechCues { o.kind = .refused; o.note = "poucas falas na legenda"; o.msg = "A legenda tem poucas falas para conferir pelo áudio."; return o }
            subs.append(AudioV5Flow.SubIn(x.id, cs, x.pt, x.variant, x.rel))
            kept.append(x)
        }
        var AP = AudioAligner.Params()
        AP.posMs = posMs
        var AB = AudioArbiter.Params()
        let CP = AudioConsensus.Params()
        let dl = AudioSyncCore.nowMs() + budgetMs
        let len = AudioSyncCore.v5ExtraBudget > 0 ? AudioSyncCore.contentLength(url) : -1
        if len > 0 { AB.bytesPerSec = Double(len) / (Double(durMs) / 1000.0); AB.byteBudget = AudioSyncCore.v5ExtraBudget }
        probeLinkAsync(url, posMs: posMs, durMs: durMs)
        var got = 0
        let APf = AP, ABf = AB
        let grab: AudioV5Flow.Grab = { st, ln in
            if self.cap.isCancelled || AudioSyncCore.nowMs() >= dl + o.st.pausedMs { return nil }
            self.progress?(got + 1, 3 + ABf.extraWins)
            if let hit = self.cachedExact(st, ln) { self.statLock.lock(); o.st.windows += 1; self.statLock.unlock(); got += 1; return hit }
            guard let w = self.captureWindow(url, st, ln, o, deadline: dl + o.st.pausedMs) else { return nil }
            self.statLock.lock(); o.st.windows += 1; self.statLock.unlock()
            got += 1
            self.cachePut(w)
            return w
        }
        let cw0 = AudioSyncCore.nowMs(), cpu0 = AudioSyncCore.threadCpuMs()
        let out: AudioV5Flow.Out
        do { out = try AudioV5Flow.run(subs, 0, durMs, posMs, AudioSyncCore.winMs, grab, APf, ABf, CP, posMs) }
        catch { o.kind = .error; o.note = "erro: \(error)"; return o }
        o.st.captureWallMs = AudioSyncCore.nowMs() - cw0
        o.st.solveCpuMs = (out.consensusNs + out.arbiterNs) / 1_000_000
        o.v5 = out
        o.v5Subs = subs
        o.v5Kept = kept
        o.v5Line = AudioV5Flow.summary(out)
        o.v5State = out.verdict?.state ?? -1
        o.v5Phases = out.phases() + " cpu_fio_motor_ms=\(AudioSyncCore.threadCpuMs() - cpu0) vad_wall_ms=\(o.st.vadMs) vad_cpu_ms=\(o.st.vadCpuMs)"
        log("v5: " + o.v5Line + " consenso_ms=\(out.consensusNs / 1_000_000) arbitro_ms=\(out.arbiterNs / 1_000_000) | " + o.v5Phases)
        if cap.isCancelled { o.kind = .cancelled; o.note = "cancelado"; return o }
        o.windows = cachedWindows()
        if out.noGroup { o.v5Fallback = true; o.kind = .refused; o.note = out.note + " | " + o.v5Line; return o }
        AudioV5Flow.adjustToDelay(out, currentDelay, ABf.noCorrTolMs)
        let d = out.dec
        if let v = out.verdict, out.windows < 2, v.state == AudioArbiter.NEED_MORE, got < 2, !lastCapFail.isEmpty {
            o.kind = .error
            if noticeSeen {
                o.unavailable = true
                o.note = AudioSourceNotice.message(noticeMs)
                o.msg = "Esta fonte é um vídeo de aviso, não o filme. Tenta outra fonte."
            } else {
                o.note = "captura falhou: \(lastCapFail) | " + o.v5Line
                o.msg = "Não consegui ouvir o áudio do filme (\(lastCapFail))."
            }
            return o
        }
        if out.chosen >= 0 && out.chosen != 0 && (d.kind == .fix || d.kind == .ok) {
            // outra legenda PT do grupo é a que o áudio confirma: a ativa fica recusada e quem chama troca para a outra
            let a = Alt()
            a.id = kept[out.chosen].poolIdx; a.dec = d; a.result = nil; a.tested = kept.count; a.scanMs = (out.consensusNs + out.arbiterNs) / 1_000_000
            o.alt = a
            o.kind = .refused
            o.note = d.note + " | " + o.v5Line
            o.msg = "Sem confiança: o áudio não confirma esta legenda."
            return o
        }
        AudioSyncCore.applyDecision(o, d)
        o.note = d.note + " | " + o.v5Line
        o.cuts = out.verdict?.state == AudioArbiter.SEGMENT_MISMATCH
        return o
    }

    /**
     * O caminho completo do produto (porte de runAuto): v5; sem grupo, o v4 como até aqui; v5 em NEED_MORE (nunca REJECT/SEGMENT_MISMATCH/APPLY) e o v4 propõe uma correção global que é a
     * melhor ou a segunda hipótese do árbitro: vale a do v4 (as janelas já ouvidas vêm da cache). Em qualquer outro caso o v5 decide sozinho.
     */
    func runAuto(tok: Int = -1, url: URL, inAll: [V5Sub], actPos: Int, activeText: String?, durMs: Int, posMs: Int, currentDelay: Int, maxBytes: Int, budgetMs: Int, others: [AudioCandidateScan.Cand], earlyHook: ((Outcome) -> Void)?, skipFar: Bool) -> Outcome {
        let o = runV5(tok: tok, url: url, inAll: inAll, actPos: actPos, durMs: durMs, posMs: posMs, currentDelay: currentDelay, budgetMs: budgetMs)
        if o.v5Fallback {
            log("v5: sem grupo de consenso: caminho v4")
            let o4 = run(tok: tok, url: url, subText: activeText, durMs: durMs, nowMs: posMs, currentDelay: currentDelay, maxBytes: maxBytes, budgetMs: budgetMs, others: others, earlyHook: earlyHook, skipFar: skipFar)
            o4.v5Line = o.v5Line + " (v4)"
            return o4
        }
        if o.kind == .refused && o.v5State == AudioArbiter.NEED_MORE && o.alt == nil && !cap.isCancelled {
            let o4 = run(tok: tok, url: url, subText: activeText, durMs: durMs, nowMs: posMs, currentDelay: currentDelay, maxBytes: maxBytes, budgetMs: budgetMs, others: [], earlyHook: nil, skipFar: skipFar)
            if o4.kind == .fix && o4.pieces == nil && o4.alt == nil && AudioV5Flow.v4Agrees(o.v5, o.v5Subs, 0, o4.scale, o4.offsetMs, 700) {
                o4.v5 = o.v5; o4.v5Line = o.v5Line; o4.v5State = o.v5State; o4.v4Counted = true
                o4.note = "v4 confirmado por uma das duas melhores hipóteses do v5 | " + o4.note + " | " + o.v5Line
                log("v5 NEED_MORE + v4 coincide com a melhor/segunda hipótese: vale o v4")
                return o4
            }
            log("v5 NEED_MORE e o v4 " + (o4.kind == .fix ? "propõe outra coisa" : "não propõe nada") + ": sem alteração")
        }
        return o
    }

    /**
     * Segunda tentativa sem recomeçar do zero (porte de runMore): ouve trechos NOVOS (fora dos já em cache) e testa de novo TODAS as legendas contra todas as janelas já
     * ouvidas. Mesmas portas; a ativa vence se passar; senão a melhor das outras (alt).
     */
    func runMore(tok: Int = -1, url: URL, durMs: Int, nowMs: Int, currentDelay: Int, all: [AudioCandidateScan.Cand], activeId: Int, budgetMs: Int = 285_000) -> Outcome {
        runLock.lock()
        defer { runLock.unlock() }
        setBusy(true)
        defer { setBusy(false) }
        let o = Outcome()
        let cpu0 = AudioSyncCore.threadCpuMs(), wall0 = AudioSyncCore.nowMs()
        defer { end(o, cpu0, wall0) }
        if !began(tok) { o.kind = .cancelled; o.note = "cancelado antes de começar"; return o }
        begin(o)
        if durMs <= 0 { o.kind = .skipped; o.note = "duração desconhecida"; return o }
        if durMs < AudioSyncCore.minDurationMs { o.kind = .skipped; o.note = "vídeo curto"; return o }
        cacheKey(url, durMs)
        var merged: [AudioCue] = []
        for c in all { merged.append(contentsOf: c.cues) }
        let have = cachedWindows().map { $0.startMs }
        let lenMore = linkNow(url).http ? 60_000 : AudioSyncCore.winMs
        let plan = AudioSyncSession.planFresh(merged, durMs, AudioSyncCore.nWin, lenMore, have)
        let deadline = AudioSyncCore.nowMs() + budgetMs
        var i = 0
        for p in plan {
            if cap.isCancelled { o.kind = .cancelled; o.note = "cancelado"; return o }
            if i > 0 { Thread.sleep(forTimeInterval: 0.5) }
            i += 1
            progress?(i, plan.count)
            guard let w = captureWindow(url, p[0], p[1], o, deadline: deadline + o.st.pausedMs - 12_000) else {
                o.kind = cap.isCancelled ? .cancelled : .error
                o.note = "captura da janela \(i) falhou: \(lastCapFail)"
                o.msg = "Não consegui ouvir o áudio do filme (\(lastCapFail))."
                return o
            }
            o.st.windows += 1
            cachePut(w)
        }
        let P = AudioAligner.Params()
        let ws = cachedWindows()
        var rows: [AudioCandidateScan.Row] = []
        for c in all {
            if cap.isCancelled { o.kind = .cancelled; o.note = "cancelado"; return o }
            let r = AudioCandidateScan.score(c, ws, durMs, nowMs, c.id == activeId ? currentDelay : 0, P)
            rows.append(r)
            log("segunda tentativa, legenda #\(c.id)" + (c.id == activeId ? " (ativa)" : "") + ": " + (r.decision?.note ?? "sem resultado") + " (\(r.ms) ms)")
            Thread.sleep(forTimeInterval: 0.02)
        }
        o.windows = ws
        let act = rows.first { $0.cand.id == activeId }
        var chosen = AudioCandidateScan.best(rows)
        if let a = act, let d = a.decision, d.kind != .refused { chosen = a }
        guard let b = chosen else {
            o.kind = .refused
            o.result = act?.result
            o.note = "nenhuma das \(all.count) legendas PT passou nas portas com \(ws.count) janelas"
            o.msg = "Sem confiança: o áudio não confirma nenhuma das legendas."
            return o
        }
        o.result = b.result
        let tmp = Outcome()
        AudioSyncCore.fill(tmp, b.result!, nowMs, b.cand.id == activeId ? currentDelay : 0, P)
        o.kind = tmp.kind; o.note = tmp.note; o.msg = tmp.msg; o.scale = tmp.scale; o.offsetMs = tmp.offsetMs; o.targetDelay = tmp.targetDelay; o.drift = tmp.drift; o.pieces = tmp.pieces
        if b.cand.id != activeId {
            let a = Alt()
            a.id = b.cand.id; a.dec = b.decision ?? AudioDecision(); a.result = b.result; a.tested = rows.count
            o.alt = a
            o.kind = .refused   // para a ativa continua recusada; quem chama troca para a alternativa
        }
        return o
    }

    /** Corpo do relatório de cada análise (no Mac vai só para o registro): só números do motor, sem título, endereço ou nome de arquivo. Porte de reportBody. */
    static func reportBody(_ o: Outcome, _ durMs: Int, _ extra: String) -> String {
        var b = ""
        let r = o.result
        b += "duracao_s=\(durMs / 1000) janelas=\(o.windows.count) rodadas=\(r?.rounds ?? 0) vad=\(o.st.vad) motor=\(version)\n"
        if let r = r {
            for (i, w) in r.wins.enumerated() {
                b += String(format: "j%d inicio_s=%d centro_s=%d atraso_ms=%.0f ncc=%.2f segundo=%.2f z=%.1f confiavel=%d\n", i + 1, w.startMs / 1000, jround(w.centerMs / 1000), w.delayMs, w.ncc, w.second, w.z, w.confident ? 1 : 0)
            }
            b += String(format: "ajuste escala=%.6f deslocamento_ms=%.0f inclinacao=%.6f residuo_ms=%.0f residuo_sem_escala_ms=%.0f deriva_janelas_ms=%.0f deriva_filme_ms=%.0f confiaveis=%d deriva_provada=%d\n",
                        r.scale, r.rawOffsetMs, r.driftSlope, r.driftResMs, r.unitResMs, r.driftMeasMs, r.driftContentMs, r.driftConfident, r.driftScale ? 1 : 0)
            b += String(format: "inicio_de_fala n=%d mediana_ms=%.0f contraste=%.1f aplicado_ms=%.0f\n", r.onsetN, r.onsetMed, r.onsetMad, r.onsetApplied)
            b += "plano_b=\(r.planB ? 1 : 0) consenso=\(r.winConsensus ? 1 : 0) deriva_concorda=\(r.driftAgree ? 1 : 0) janelas_na_reta=\(r.winsFit)/\(r.winsValid)\n"
            b += "motivo=" + r.reason.trimmingCharacters(in: .whitespaces) + " | " + r.driftNote + "\n"
        }
        if !o.v5Line.isEmpty { b += o.v5Line + "\n" }
        b += "resultado=\(o.kind) nota=\(o.note)\n"
        b += "estat: " + o.st.summary() + "\n"
        return b + extra
    }

    /** transforma o resultado do alinhador em decisão (a regra está em AudioDecision, a mesma da bancada): mexer só se aceito e se o atraso certo difere do atual por mais que a banda morta */
    static func fill(_ o: Outcome, _ r: AudioResult, _ nowMs: Int, _ currentDelay: Int, _ P: AudioAligner.Params) {
        applyDecision(o, AudioDecision.of(r, nowMs, currentDelay, P))
    }

    static func applyDecision(_ o: Outcome, _ d: AudioDecision) {
        o.note = d.note
        o.msg = d.msg
        o.kind = d.kind == .fix ? .fix : d.kind == .ok ? .ok : .refused
        o.scale = d.scale
        o.offsetMs = d.offsetMs
        o.targetDelay = d.targetDelay
        o.drift = d.drift
        o.pieces = d.pieces
    }

    // ---------------------------------------------------------------- reverificação

    /**
     * Reverificação (monitor): captura 90 s a partir da posição atual e chama o Recheck. Nunca muda nada sozinha; devolve o veredito.
     * model = (scale, offsetMs) em uso; failing = janelas recentes que o modelo não explicava (até 2)
     */
    func recheck(url: URL, subText: String?, durMs: Int, posMs: Int, scale: Double, offsetMs: Double, prev: AudioRecheck.Out?, failing: [AudioWindow], maxBytes: Int) -> Check {
        return recheck(url: url, subText: subText, durMs: durMs, captureMs: posMs, applyMs: posMs, scale: scale, offsetMs: offsetMs, prev: prev, failing: failing, maxBytes: maxBytes)
    }

    /// captura em captureMs; applyMs = a posição de reprodução de que se parte para "a próxima pausa entre falas" (a verificação a meio captura 2 janelas seguidas e aplica a partir da 1.ª)
    func recheck(url: URL, subText: String?, durMs: Int, captureMs: Int, applyMs: Int, scale: Double, offsetMs: Double, prev: AudioRecheck.Out?, failing: [AudioWindow], maxBytes: Int) -> Check {
        let posMs = captureMs
        runLock.lock()
        defer { runLock.unlock() }
        setBusy(true)
        defer { setBusy(false) }
        let ck = Check()
        let tmp = Outcome()
        let cpu0 = AudioSyncCore.threadCpuMs(), wall0 = AudioSyncCore.nowMs()
        defer {
            end(tmp, cpu0, wall0)
            ck.tookMs = tmp.st.totalWallMs
            ck.cpuMs = tmp.st.totalCpuMs
            tmp.st.windows = ck.window == nil ? 0 : 1
            log("reverificação: " + tmp.st.summary())
        }
        cap.reset()
        begin(tmp)
        let cues = AudioCue.parseSrt(subText)
        if AudioSyncCore.countSpeech(cues) < AudioSyncCore.minSpeechCues || durMs < AudioSyncCore.minDurationMs { ck.kind = .skipped; ck.note = "sem condições"; return ck }
        let est = AudioSyncCore.estimateBytes(url, durMs, AudioSyncCore.winMs / 1000)
        if maxBytes != AudioSyncCore.noLimit && est > maxBytes {
            ck.kind = .skipped
            ck.note = "cada janela leria ≈ \(AudioSyncCore.mb(est)), acima do limite de \(AudioSyncCore.mb(maxBytes)): não reverifico"
            return ck
        }
        let st = max(0, min(posMs, durMs - AudioSyncCore.winMs)) / 10 * 10
        guard let w = captureWindow(url, st, AudioSyncCore.winMs, tmp) else { ck.kind = .error; ck.note = "captura falhou: \(lastCapFail)"; return ck }
        ck.window = w
        let cur = AudioResult()
        cur.accepted = true
        cur.scale = scale
        cur.offsetMs = offsetMs
        let wins = [w] + failing
        let ro = AudioRecheck.check(cues, wins, cur, applyMs, durMs, false, prev, AudioAligner.Params(), AudioRecheck.Params())
        ck.out = ro
        ck.explained = ro.verdict == .keep && ro.reason == "ok"
        ck.kind = .ok
        ck.note = "\(ro.verdict) (\(ro.reason)) " + String(format: "ncc=%.2f z=%.1f", ro.nccAtCurrent, ro.z) + " análise=\(ro.tookMs) ms"
        return ck
    }

    /**
     * Um CHANGE da reverificação só vale depois de uma sessão completa em volta da posição com as mesmas portas do alinhamento inicial:
     * a janela já capturada + 2 à frente. Devolve o resultado (kind fix/ok/refused...).
     */
    func confirmChange(url: URL, subText: String?, durMs: Int, posMs: Int, scale: Double, offsetMs: Double, have: AudioWindow) -> Outcome {
        runLock.lock()
        defer { runLock.unlock() }
        setBusy(true)
        defer { setBusy(false) }
        let o = Outcome()
        let cpu0 = AudioSyncCore.threadCpuMs(), wall0 = AudioSyncCore.nowMs()
        defer {
            end(o, cpu0, wall0)
            log("confirmação do reajuste: " + o.st.summary())
        }
        cap.reset()
        begin(o)
        let cues = AudioCue.parseSrt(subText)
        let P = AudioAligner.Params()
        let ses = AudioSyncSession(cues: cues, mediaDurationMs: durMs, params: P)
        ses.addWindow(have)
        o.st.windows = 1
        for s0 in [have.startMs + 150_000, have.startMs + 300_000] {
            var s = min(s0, durMs - AudioSyncCore.winMs) / 10 * 10
            if s < have.startMs + 100_000 { s = max(0, have.startMs - (s0 - have.startMs)) / 10 * 10 }
            if cap.isCancelled { o.kind = .cancelled; return o }
            guard let w = captureWindow(url, s, AudioSyncCore.winMs, o) else { o.kind = .error; o.note = "captura falhou"; return o }
            ses.addWindow(w)
            o.st.windows += 1
            Thread.sleep(forTimeInterval: 1.0)
        }
        let r = ses.solve()
        o.result = r
        // o modelo atual, em tempo de legenda, na posição: o atraso certo agora vem do novo deslocamento
        let curDelay = jround((scale - 1.0) * ((Double(posMs) - offsetMs) / scale) + offsetMs)
        AudioSyncCore.fill(o, r, posMs, curDelay, P)
        if o.kind == .fix && o.pieces != nil { o.kind = .refused; o.pieces = nil }   // a reverificação nunca aplica por partes
        return o
    }
}

/** delegado do probeLink: marca o primeiro dado, o último e o total (para em `limit` bytes) */
final class LinkProbe: NSObject, URLSessionDataDelegate {
    let sem = DispatchSemaphore(value: 0)
    let lock = NSLock()
    let limit: Int
    var firstAt: Date?
    var lastAt: Date?
    var bytes = 0, firstBytes = 0
    private var done = false
    init(limit: Int) { self.limit = limit }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        lock.lock()
        let now = Date()
        if firstAt == nil { firstAt = now; firstBytes = data.count }
        lastAt = now
        bytes += data.count
        let finished = bytes >= limit && !done
        if finished { done = true }
        lock.unlock()
        if finished { sem.signal() }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        lock.lock()
        let fin = !done
        done = true
        lock.unlock()
        if fin { sem.signal() }
    }
}
