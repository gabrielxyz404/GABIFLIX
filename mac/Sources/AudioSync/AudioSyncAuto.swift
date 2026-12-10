// Sincronização da legenda pelo áudio, totalmente automática (porte de AudioSyncAuto.java do Android/TV): quando o vídeo está tocando e há uma
// legenda baixada ativa, ouve o filme (3 janelas de 90 s numa segunda instância do VLCKit, fila de qualidade de serviço baixa) e, se o alinhador
// tem certeza, acerta o atraso da legenda. O mesmo motor atende o item "Sincronizar automaticamente" do menu de legendas (chain).
//
// Quantas vezes se analisa (igual ao Android/TV; pedido do usuário: o motor verificava a legenda vezes demais):
//  - depois de um resultado CONFIANTE (acertou ou "já estava certa") a legenda NÃO é analisada de novo nesta sessão e o resultado fica guardado
//    por filme+legenda durante 30 dias (reabrir o mesmo filme não analisa de novo). Só volta a analisar quando o usuário troca de faixa de legenda
//    (outra legenda), quando há um salto de mais de 10 min na linha do tempo JUNTO com um ajuste manual do atraso, ou quando toca em
//    "Sincronizar automaticamente";
//  - depois de um resultado SEM CONFIANÇA tenta de novo 45 s depois (janelas noutro ponto, somando as já ouvidas), depois 3 min e 10 min depois (no máximo 4 tentativas, como no Android), e só então para (a marca
//    "recusada" já não bloqueia o título);
//  - v2: sem espera de 25 s (a análise começa no primeiro quadro; uma janela é pré-capturada antes de a legenda existir); legenda do hash conferida com UMA janela;
//    "a carregar" do VLCKit só conta se o tempo do vídeo parar de facto, e então a captura PAUSA e retoma (nunca cancela tudo);
//  - só aparece aviso na tela quando o atraso muda de verdade; confirmação silenciosa só na primeira conferência de um filme.
// Toda decisão de iniciar (ou não) uma análise sai no registro: "AUDIOSYNC GATILHO motivo=… decisão=…".
//
// Regras: o atraso manual do usuário sempre vence (atraso guardado que não foi posto por aqui, ou mexido depois, nunca é alterado); na dúvida não
// mexe; nada disto toca o player de reprodução nem a vista do vídeo (só o atraso da legenda, pelo mesmo caminho do ajuste manual).
import Foundation

/** o que a janela do player empresta a este controlador (tudo chamado na thread principal) */
struct AudioSyncHost {
    /** tocando agora: não pausado */
    var playing: () -> Bool
    var buffering: () -> Bool
    /** relógio (uptime, ms) em que o vídeo mostrou o primeiro quadro; 0 = ainda não */
    var firstFrameMs: () -> Int
    /** o usuário pausou (não é engasgo) */
    var userPaused: () -> Bool
    /** a legenda ativa casa com o hash do arquivo (o addon marcou m="h"): referência fiável, conferida com UMA janela */
    var trustedActive: () -> Bool
    /** vale a pena ouvir o filme desde já: há legendas a vir (site ou addon) e ainda não se sabe que não há nenhuma */
    var wantsAudio: () -> Bool
    var timeMs: () -> Int
    var durationMs: () -> Int
    var url: () -> URL
    /** a legenda baixada ativa (nil se for embutida, desativada ou ainda desconhecida) */
    var activeCand: () -> SubtitleSync.Cand?
    /** chave do atraso guardado dessa legenda (a mesma do ajuste manual) */
    var delayKey: () -> String?
    var delayMs: () -> Int
    var savedDelay: (String) -> Int
    /** muda o atraso (guardando por legenda se persist) pelo mesmo caminho do ajuste manual */
    var applyDelay: (Int, Bool) -> Void
    var notice: (String) -> Void
    /** o motor ACABOU de mexer na legenda (atraso, escala, partes ou troca de legenda): a janela mostra a nota breve "Legendas acertadas" (~2,5 s) e esconde-a sozinha. Nunca há indicador durante a análise */
    var corrected: () -> Void
    /** as legendas PT baixadas e ligadas ao player, na ordem do menu */
    var candidates: () -> [SubtitleSync.Cand]
    /** v5: os textos das legendas de referência de outro idioma (no máximo 3; vazio se não há): só servem ao consenso por tempos, nunca são mostradas */
    var refTexts: () -> [String]
    /** v5: o nome do ficheiro em reprodução (só desempata a escolha da PT dentro do grupo, pela release) */
    var videoName: () -> String?
    /** chave do atraso guardado de uma legenda baixada (a mesma que delayKey dá quando ela é a ativa) */
    var keyOfCand: (SubtitleSync.Cand) -> String?
    /** "Português (Portugal) 2": o nome dela no menu */
    var labelOf: (SubtitleSync.Cand) -> String
    /** liga a faixa desta legenda (sem marcar que foi o usuário) e carrega o atraso guardado dela */
    var switchTo: (SubtitleSync.Cand) -> Bool
    /** reescreve os tempos da legenda por partes (cortes) e redesenha */
    var applyPieces: (SubtitleSync.Cand, [AudioSegment]) -> Void
    /** quadros de vídeo perdidos até agora (diagnóstico; -1 se não sabe) */
    var lostFrames: () -> Int
    var debug: () -> String
    var log: (String) -> Void
}

/** pequena caixa com trava, para o que as threads de fundo e a principal trocam entre si */
final class AudioBox<T> {
    private var v: T
    private let l = NSLock()
    init(_ v: T) { self.v = v }
    var value: T {
        get { l.lock(); defer { l.unlock() }; return v }
        set { l.lock(); v = newValue; l.unlock() }
    }
}

final class AudioSyncAuto {
    private static let prefs = "audio-sync-1:"
    private static let tickS = 1.0
    /** NEW = ainda não analisada; DONE = resultado confiante (não se analisa de novo); HOLD = DONE mas o usuário mexeu no atraso à mão; OFF = parou */
    private enum St { case new, done, hold, off }
    /** quanto vale um resultado confiante guardado (fix/ok) e um "sem confiança" */
    private static let confidentTtlMs = 30 * 86_400_000
    private static let noTtlMs = 3 * 86_400_000

    /** estado de UMA legenda (por filme+fonte+legenda) nesta sessão do player; fica guardado se a faixa for trocada e voltar */
    private final class Sub {
        var st = St.new
        /** análises começadas para esta legenda nesta sessão (para o registro/provas) */
        var analyses = 0
        /** análises que terminaram sem confiança (recusada, erro): no máximo 2 */
        var attempts = 0
        var retryPending = false, retryFromRefusal = false
        /** ms desde o primeiro quadro até a análise começar (a "espera" de produção) */
        var startedAfterMs = -1
        var retryAt = 0, keySince = 0
        var mScale = 1.0, mOffset = 0.0
        var lastWritten = 0
        var nextFollowAt = 0
        /** gatilho "ajuste manual + salto grande": os dois têm de acontecer depois do resultado confiante */
        var manualEdited = false, farSeek = false
        /** adiamentos por engasgo/rede lenta (teto de 3 + uma tentativa tardia) */
        var stallAborts = 0
        /** a análise corrente começou com um atraso manual (só a escala pode mudar) */
        var manualRun = false
        /** verificação a meio (SubtitlePre.midDue): feita (uma vez por legenda e sessão), ou a legenda não a admite (por partes) */
        var midDone = false, pcs = false
        /** a correção a meio: a partir de midFrom (instante do vídeo) vale o deslocamento midOff (antes, o antigo); midOn = ligada */
        var midOn = false
        var midOff = 0.0
        var midFrom = 0
        /** ajustes manuais do atraso: (tempo do vídeo ms, atraso ms, relógio ms); os últimos 4 ficam guardados por legenda */
        var pts: [(Int, Int, Int)] = []
    }

    /** o áudio e o ajuste manual do usuário podem discordar até isto (ms) no instante da análise para a escala entrar em volta do ponto manual */
    private static let manualAgreeMs = 1500
    private static let driftMsg = "Legenda a desviar — corrigi a velocidade"
    /** com escala diferente de 1 o atraso acompanha o modelo a cada tanto (ms): com 15 s a legenda de 25 fps num filme de 23,976 fps errava até 0,6 s entre dois passos */
    private static let followMs = 2_000
    private static let ptsPrefix = "audio-sync-pts:"
    /** vigia dos ajustes manuais: o atraso que ESPERAMOS (o último que nós ou o player pusemos); qualquer outro valor é do usuário */
    private var expectDelay = 0
    private var expectInit = false
    private var baseSince = 0, editSeenAt = 0

    private let h: AudioSyncHost
    /** v5 ligado (por omissão; o ambiente GF_V5=0 desliga, só para testes) */
    private let v5On: Bool = ProcessInfo.processInfo.environment["GF_V5"] != "0"
    private let core = AudioSyncCore()
    private let queue = DispatchQueue(label: "frameplay.audiosync", qos: .utility)
    private let token = AudioBox<Int>(0)
    private var started = false, stopped = false
    private var timer: Timer?

    // configuração (as variáveis de ambiente só existem nos testes)
    private let autoOn: Bool
    private var startAfterMs = 0
    /** depois de um resultado sem confiança: uma segunda e última tentativa daqui a tanto (teste: FP_AUDIO_RETRY_SEC encurta) */
    private var retryMs = 45_000
    /** a terceira (e última) tentativa */
    private var lastRetryMs = 10 * 60_000
    /** salto na linha do tempo que conta como "salto grande" (teste: FP_AUDIO_FARSEEK_SEC) */
    private var farSeekMs = 600_000
    /** prazo da análise automática (ms): passado isto resolve com o que ouviu (teste: FP_AUDIO_BUDGET_SEC) */
    private var autoBudgetMs = 285_000
    /** o que o menu de legendas mostra enquanto a análise automática corre (nil = nada a correr); escrito de qualquer thread */
    private let live = AudioBox<String?>(nil)
    private var liveSince = 0

    private var subs: [String: Sub] = [:]
    private var cur: Sub?
    private var key: String?
    private var running = false
    /** token da análise automática em andamento (para o resultado atrasado de uma análise cancelada soltar o "running") */
    private var runTok = -1
    private var lastStartAt = 0
    /** duração do filme ainda desconhecida: desde quando se espera (0 = não se espera) */
    private var durWaitSince = 0
    private static let durWaitMs = 60_000
    /** confirmação por hash com UMA janela: DESLIGADA (igual ao Android, CONFIRM_FIRST=false): a legenda do hash entra direto na análise; só se liga com bancada do Mac (linhas CONF) */
    private static let confirmFirst = false
    private let rescanAt = AudioBox<Int>(0)
    private let keyNow = AudioBox<String?>(nil)
    private var lastPosMs = -1, lastPosWall = 0

    // saúde da reprodução (para medir que a análise não trava o filme)
    private var lastWall = 0, lastT = 0, hN = 0, hStalls = 0, hBuf = 0, lostAtStart = 0, lastStallAt = 0
    private var hMinRatio = 9.0
    private var lastPl = false, lastBuf = false
    // engasgo REAL: o tempo do vídeo parou (o "a carregar" do VLCKit sozinho não conta: ele diz isso com o vídeo a andar)
    private var progT = -1, progWall = 0
    private var stalled = false, calmSince = 0, stallEpisodes = 0, seekGraceUntil = 0
    private var capPaused = false, capPausedTotalMs = 0, capPausedFrom = 0
    // pré-captura
    private var precapStarted = false, precapRunning = false
    private var lastDiag = 0
    /** maior intervalo entre duas passadas do ciclo (a thread principal não pode engasgar enquanto se analisa) */
    private var maxTickGapMs = 0
    private var lastTickAt = 0

    init(host: AudioSyncHost) {
        h = host
        let env = ProcessInfo.processInfo.environment
        autoOn = env["FP_AUDIO_AUTO"] != "false"
        if let v = env["FP_AUDIO_START_SEC"], let n = Int(v) { startAfterMs = n * 1000 }
        if let v = env["FP_AUDIO_RETRY_SEC"], let n = Int(v) { retryMs = n * 1000; lastRetryMs = n * 1000 }
        if let v = env["FP_AUDIO_FARSEEK_SEC"], let n = Int(v) { farSeekMs = n * 1000 }
        if let v = env["FP_AUDIO_BUDGET_SEC"], let n = Int(v), n > 10 { autoBudgetMs = n * 1000 }
        if env["FP_AUDIO_DSP"] == "true" { core.forceDsp = true }
        let hh = host
        core.logger = { hh.log($0) }
    }

    /** sem limite de dados: a sincronização automática roda sempre, qualquer que seja o tamanho do arquivo e o tipo de rede (decisão do usuário) */
    private func autoBudget() -> Int { return AudioSyncCore.noLimit }

    private static func now() -> Int { return Int(DispatchTime.now().uptimeNanoseconds / 1_000_000) }
    private func log(_ s: String) { h.log("AUDIOSYNC " + s) }
    private static func shortKey(_ k: String?) -> String { return k == nil ? "-" : String(k!.suffix(48)) }
    private static func stName(_ st: St) -> String {
        switch st {
        case .new: return "nova"
        case .done: return "confiante"
        case .hold: return "manual"
        case .off: return "parada"
        }
    }

    /** o registro de cada gatilho (iniciar ou não uma análise) e a razão: o log do CI conta as linhas "decisão=análise" */
    private func trigger(_ why: String, _ k: String?, _ decision: String) {
        var extra = ""
        if let kk = k, let s = subs[kk] { extra = " [análises=\(s.analyses) sem_confiança=\(s.attempts) estado=\(AudioSyncAuto.stName(s.st))]" }
        log("GATILHO motivo=\(why) legenda=\(AudioSyncAuto.shortKey(k)) decisão=\(decision)\(extra)")
    }

    func start() {
        if started || stopped { return }
        started = true
        purgeOldMarks()
        log("pronto (sem limite de dados; automático=\(autoOn), começa no primeiro quadro (pré-captura de uma janela; sem espera de 25 s); resultado confiante vale \(AudioSyncAuto.confidentTtlMs / 86_400_000) dias e não se reverifica; sem confiança: nova tentativa em \(retryMs / 1000) s e outra em \(lastRetryMs / 1000) s; salto grande = \(farSeekMs / 1000) s)")
        let t = Timer(timeInterval: AudioSyncAuto.tickS, repeats: true) { [weak self] _ in self?.tick() }
        RunLoop.main.add(t, forMode: .common)
        timer = t
    }

    /** a janela vai fechar: cancela tudo e solta o player de captura e o ONNX Runtime */
    func stop() {
        stopped = true
        token.value += 1
        timer?.invalidate()
        timer = nil
        core.close()
    }

    /** saúde da reprodução desde a última análise (para os testes) */
    func healthText() -> String { return healthLine() }

    /** texto de diagnóstico do estado, para os testes */
    func stateText() -> String {
        let name = cur == nil ? "-" : AudioSyncAuto.stName(cur!.st)
        return "st=\(name) executando=\(running) análises=\(cur?.analyses ?? 0) sem_confiança=\(cur?.attempts ?? 0) mScale=\(cur?.mScale ?? 1.0) mOffset=\(Int(cur?.mOffset ?? 0)) escrito=\(cur?.lastWritten ?? 0) maiorIntervaloDoCiclo=\(maxTickGapMs) ms"
    }

    // ------------------------------------------------------------ item do menu (o painel de legendas)

    /**
     * Motor do item de menu: a referência/consenso de sempre primeiro; depois o áudio confere e, se tem certeza, corrige (ele manda no atraso).
     * Se o áudio recusa, vale o resultado de antes. Corre fora da thread principal. url/duração são lidos antes, na thread principal.
     */
    func chain(ref: AutoSyncEngine, url: URL, durationMs: Int, budgetMs: Int) -> AutoSyncEngine {
        return AudioChainEngine(auto: self, ref: ref, url: url, durationMs: durationMs, budgetMs: budgetMs)
    }

    /** texto de andamento da análise automática para o menu ("A ouvir o filme… 37 s"); nil se não há análise a correr */
    func liveStatus() -> String? {
        guard let t = live.value else { return nil }
        let el = max(0, (AudioSyncAuto.now() - liveSince) / 1000)
        return "\(t) \(el) s"
    }

    /** o botão desistiu (tempo esgotado) ou a janela fechou: derruba a captura em andamento; o resultado atrasado é descartado por quem chamou */
    func cancelButton() {
        token.value += 1
        core.cancel()
    }

    /** andamento (janela atual, total) da análise do botão; chamado fora da thread principal */
    func setProgress(_ f: ((Int, Int) -> Void)?) {
        core.progress = { [weak self] i, n in
            if self?.live.value != nil { self?.live.value = "A ouvir o filme (trecho \(i) de \(n))…" }
            f?(i, n)
        }
    }

    /** o item do botão aplicou o atraso por conta própria: o vigia dos ajustes manuais não deve tomá-lo por um ajuste do usuário (chamar na thread principal) */
    func noteExternalDelay() {
        expectDelay = h.delayMs()
        expectInit = true
        editSeenAt = 0
    }

    fileprivate func runForButton(ref: AutoSyncEngine, url: URL, durationMs: Int, budgetMs: Int, active: SubtitleSync.Cand, videoTimeMs: Int64, currentDelayMs: Int) -> AutoSyncResult {
        let r1 = ref.sync(active: active, videoTimeMs: videoTimeMs, currentDelayMs: currentDelayMs)
        if stopped { return r1 }
        let d1 = r1.status == .fixed ? r1.delayMs : currentDelayMs
        token.value += 1   // a execução automática em andamento (se houver) é descartada
        core.cancel()
        let k = keyNow.value
        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }
            if let kk = k, let s = self.subs[kk] { s.analyses += 1 }
            self.trigger("botão-sincronizar", k, "análise (o botão ignora o resultado guardado: sempre analisa de novo)")
        }
        live.value = nil
        core.parallel = 3
        // v5: o botão usa o mesmo motor do automático (consenso entre as legendas + arbitragem pelo áudio, janelas curtas extra se faltar prova); sem o v5 (uma legenda só, ou sem grupo) o caminho v4
        // de sempre. Nunca há duas análises ao mesmo tempo: a execução automática foi cancelada acima (token + core.cancel)
        var v5in: [AudioSyncCore.V5Sub] = []
        // o painel do botão corre fora da thread principal e o host fala com a janela: os dados do player vêm da thread principal
        let snap: ([SubtitleSync.Cand], [String], String?) = Thread.isMainThread ? (h.candidates(), h.refTexts(), h.videoName()) : DispatchQueue.main.sync { (h.candidates(), h.refTexts(), h.videoName()) }
        let v5Act = AudioSyncAuto.buildV5(snap.0, active, snap.1, snap.2, &v5in)
        let o: AudioSyncCore.Outcome
        if v5On && v5Act >= 0 && v5in.count >= 2 {
            core.prepare(token.value)   // repõe as bandeiras de cancelamento (o cancel() de cima era para a execução automática)
            o = core.runAuto(tok: token.value, url: url, inAll: v5in, actPos: v5Act, activeText: active.text, durMs: durationMs, posMs: Int(videoTimeMs), currentDelay: d1, maxBytes: AudioSyncCore.noLimit, budgetMs: budgetMs, others: [], earlyHook: nil, skipFar: false)
        } else {
            o = core.run(url: url, subText: active.text, durMs: durationMs, nowMs: Int(videoTimeMs), currentDelay: d1, maxBytes: AudioSyncCore.noLimit, budgetMs: budgetMs)
        }
        // o botão só aplica um atraso/escala global: o ajuste por partes é do automático (que reescreve os tempos); aqui continua como antes: avisa e não mexe
        if o.kind == .fix && o.pieces != nil { o.kind = .refused; o.pieces = nil; o.msg = "A legenda parece ter cortes em relação ao filme: não mexi. Usa o ajuste manual." }
        log("botão: \(o.note) | \(o.st.summary())")
        let body = AudioSyncCore.reportBody(o, durationMs, "origem=botao_sincronizar\natraso_ao_iniciar_ms=\(d1)\n")
        func tag(_ r: AutoSyncResult) -> AutoSyncResult {
            var x = r
            x.z = o.result?.z ?? 0
            x.report = body
            x.fromAudio = true
            return x
        }
        switch o.kind {
        case .fix:
            if let k = k { mark(k, "fix", o.scale, o.offsetMs, o.targetDelay) }   // o painel guarda este atraso como qualquer outro
            rescanAt.value = AudioSyncAuto.now() + 1500
            var r = AutoSyncResult.fixed(o.targetDelay, "áudio " + o.note)
            r.scale = o.scale
            r.offsetMs = o.offsetMs
            return tag(r)
        case .ok:
            if let k = k { mark(k, "ok", 1.0, o.offsetMs, d1) }
            rescanAt.value = AudioSyncAuto.now() + 1500
            return tag(r1.status == .fixed ? r1 : AutoSyncResult.ok("já estava certa (o áudio confirma)"))
        case .refused:
            // uma recusa do botão não apaga um resultado confiante que já estava guardado (senão a legenda já certa deixava de ser acompanhada)
            if let k = k, readMark(k).map({ $0[1] == "no" }) ?? true { mark(k, "no", 1.0, 0, 0) }
            rescanAt.value = AudioSyncAuto.now() + 1500
            // com o v5 quem decide é o árbitro: uma recusa dele não se desfaz com o resultado da referência (só texto)
            return tag(r1.status == .failed || (o.v5 != nil && !o.v5Fallback) ? AutoSyncResult.failedMsg(r1.note + " | áudio: " + o.note, o.msg) : r1)
        case .cancelled:
            return r1
        default: // erro de captura, pulado: diz o motivo em vez de um "não consegui" genérico (se a referência já acertou, vale a referência)
            return tag(r1.status == .failed ? AutoSyncResult.failedMsg(r1.note + " | áudio: " + o.note, o.msg.isEmpty ? "Não consegui ouvir o áudio do filme." : o.msg) : r1)
        }
    }

    /** monta a lista do v5 (a ativa, as outras PT e as referências) e devolve a posição da ativa (-1 = não está na lista) */
    fileprivate static func buildV5(_ pool: [SubtitleSync.Cand], _ cand: SubtitleSync.Cand, _ refs: [String], _ video: String?, _ inList: inout [AudioSyncCore.V5Sub]) -> Int {
        var act = -1
        for (i, c) in pool.enumerated() {
            guard let text = c.text else { continue }
            if c === cand { act = inList.count }
            let v = c.ptVariant >= 0 ? c.ptVariant : AudioPtVariant.detect(c.lang, text)
            var sb = AudioSyncCore.V5Sub(i, "p\(i)", text: text, pt: true, variant: v)
            sb.rel = AudioV5Flow.relScore(video, c.rel)
            inList.append(sb)
        }
        var nr = 0
        for rt in refs { inList.append(AudioSyncCore.V5Sub(-1, "r\(nr)", text: rt, pt: false, variant: 0)); nr += 1 }
        return act
    }

    // ------------------------------------------------------------ marcas guardadas (cache por filme+legenda)

    private func mark(_ k: String, _ kind: String, _ scale: Double, _ off: Double, _ delay: Int) {
        UserDefaults.standard.set("\(AudioSyncCore.version)|\(kind)|\(scale)|\(off)|\(delay)|\(Int(Date().timeIntervalSince1970 * 1000))", forKey: AudioSyncAuto.prefs + k)
    }

    private static func expired(_ a: [String]) -> Bool {
        let age = Int(Date().timeIntervalSince1970 * 1000) - (Int(a[5]) ?? 0)
        // "sem confiança" vale por 3 dias (a causa pode ter sido passageira); o confiante por 30 dias
        return age > (a[1] == "no" ? noTtlMs : confidentTtlMs)
    }

    private func readMark(_ k: String) -> [String]? {
        guard let v = UserDefaults.standard.string(forKey: AudioSyncAuto.prefs + k) else { return nil }
        let a = v.components(separatedBy: "|")
        if a.count != 6 || a[0] != AudioSyncCore.version { return nil }
        if AudioSyncAuto.expired(a) { return nil }
        if a[1] == "no" { return nil }   // v2: uma recusa antiga já não bloqueia o título (só serve de diagnóstico)
        return a
    }

    /** apaga as marcas vencidas (30 dias; "sem confiança" 3 dias) e as de versões antigas do motor */
    private func purgeOldMarks() {
        let d = UserDefaults.standard
        var n = 0
        for (name, val) in d.dictionaryRepresentation() where name.hasPrefix(AudioSyncAuto.prefs) && !name.hasPrefix(AudioSyncAuto.prefs + "filme:") {
            guard let v = val as? String else { continue }
            let a = v.components(separatedBy: "|")
            if a.count != 6 || a[0] != AudioSyncCore.version || AudioSyncAuto.expired(a) { d.removeObject(forKey: name); n += 1 }
        }
        if n > 0 { log("marcas vencidas apagadas: \(n)") }
    }

    /** a primeira conferência deste filme (nenhuma outra marca dele guardada antes): só nela a confirmação silenciosa mostra um aviso */
    private func firstCheckOfFilm(_ k: String) -> Bool {
        let film = AudioSyncAuto.prefs + "filme:" + (k.components(separatedBy: "|").first ?? k)
        let nowMs = Int(Date().timeIntervalSince1970 * 1000)
        if let v = UserDefaults.standard.string(forKey: film), let t = Int(v), nowMs - t < AudioSyncAuto.confidentTtlMs { return false }
        UserDefaults.standard.set(String(nowMs), forKey: film)
        return true
    }

    // ------------------------------------------------------------ o ciclo (1 vez por segundo, na thread principal)

    private func resetHealth() {
        hN = 0; hStalls = 0; hBuf = 0
        hMinRatio = 9
        lostAtStart = h.lostFrames()
    }

    private func healthLine() -> String {
        let lost = h.lostFrames()
        let lostTxt = (lost < 0 || lostAtStart < 0) ? "?" : String(lost - lostAtStart)
        return String(format: "saúde da reprodução: amostras=%d paradas=%d razão_mínima=%.2f carregando=%d quadros_perdidos=%@ maior_intervalo_do_ciclo=%d ms",
                      hN, hStalls, hN == 0 ? 0.0 : hMinRatio, hBuf, lostTxt, maxTickGapMs)
    }

    private func sampleHealth(_ now: Int, _ pl: Bool) {
        let t = h.timeMs()
        let buf = h.buffering()
        if buf && !lastBuf { hBuf += 1 }
        if lastWall > 0 && pl && lastPl && now - lastWall >= 700 {
            let ratio = Double(t - lastT) / Double(now - lastWall)
            if ratio >= 0 && ratio < 3 {
                hN += 1
                if ratio < hMinRatio { hMinRatio = ratio }
                if ratio < 0.5 { hStalls += 1; lastStallAt = now }
            }
        }
        lastWall = now; lastT = t; lastPl = pl; lastBuf = buf
        trackStall(now, t)
    }

    /** o tempo do vídeo não avança há >= 1,5 s sem o usuário ter pausado: engasgo real. Salto do usuário não conta (nem o carregar logo depois dele) */
    private func trackStall(_ now: Int, _ t: Int) {
        if h.firstFrameMs() == 0 { return }
        if progT < 0 || t != progT || h.userPaused() {
            progT = t; progWall = now
            if stalled { stalled = false; calmSince = now; log("o filme voltou a andar (tempo \(t / 1000) s)") }
            return
        }
        if !stalled && now - progWall >= 1500 {
            stalled = true
            if now >= seekGraceUntil { stallEpisodes += 1; lastStallAt = now }
            log("engasgo real: o tempo do vídeo parou há \(now - progWall) ms" + (now < seekGraceUntil ? " (logo depois de um salto do usuário: não conta)" : " (episódio \(stallEpisodes))"))
        }
    }

    /** salto na linha do tempo (para frente ou para trás) maior que o limite: guarda para o gatilho "ajuste manual + salto grande" */
    private func watchSeek(_ now: Int, _ pl: Bool) {
        let t = h.timeMs()
        if lastPosMs >= 0 && t > 0 {
            let expected = lastPosMs + (pl ? now - lastPosWall : 0)
            let jump = abs(t - expected)
            // escala diferente de 1: depois de qualquer salto o atraso certo é outro (a deriva muda com a posição): acompanha o modelo já, sem esperar o próximo passo
            if jump > 2500 { seekGraceUntil = now + 10_000 }
            if jump > 2500, let sc = cur, sc.st == .done, abs(sc.mScale - 1.0) > 1e-9 { sc.nextFollowAt = 0 }
            if jump > farSeekMs, let s = cur {
                log("salto na linha do tempo de \(jump / 1000) s (de \(lastPosMs / 1000) s para \(t / 1000) s): só conta se o usuário também mexer no atraso à mão; sozinho não dispara análise")
                s.farSeek = true
            }
        }
        if t > 0 { lastPosMs = t; lastPosWall = now }
    }

    /** a legenda ativa mudou: o estado de cada legenda fica guardado (voltar a ela não recomeça do zero) */
    private func switchSub(_ k: String?, _ now: Int) {
        if running, let kk = k, let old = key, kk != old {
            token.value += 1
            core.cancel()
            running = false
            log("legenda trocada: análise em andamento cancelada")
        }
        key = k
        keyNow.value = k
        guard let kk = k else { cur = nil; return }
        var fresh = false
        var found = subs[kk]
        if found == nil {
            let n = Sub()
            n.keySince = now
            subs[kk] = n
            found = n
            fresh = true
        }
        cur = found
        expectInit = false
        editSeenAt = 0
        baseSince = now
        if fresh, let f = found { loadPts(f, kk) }
        let seen = found.map { "já vista nesta sessão: \(AudioSyncAuto.stName($0.st)), análises=\($0.analyses)" } ?? ""
        log("legenda ativa: " + AudioSyncAuto.shortKey(kk) + (fresh ? " (nova nesta sessão)" : " (" + seen + ")"))
        if fresh { trigger("troca-de-legenda", kk, "avaliar (no primeiro quadro; se há resultado guardado, não analisa)") }
    }

    private func tick() {
        if stopped { return }
        let now = AudioSyncAuto.now()
        if lastTickAt > 0 { maxTickGapMs = max(maxTickGapMs, now - lastTickAt) }
        lastTickAt = now
        if now - lastDiag >= 20_000 { lastDiag = now; log("estado: st=\(cur == nil ? "-" : AudioSyncAuto.stName(cur!.st)) executando=\(running) " + h.debug()) }
        let pl = h.playing()
        sampleHealth(now, pl)
        watchSeek(now, pl)
        let cand = h.activeCand()
        let k: String? = (cand == nil || cand?.text == nil) ? nil : h.delayKey()
        if k != key { switchSub(k, now) }
        if let kk = k, let c0 = cur { watchManual(c0, kk, now) }
        // com o automático desligado o modelo com escala (achado pelos ajustes manuais) continua valendo: o atraso acompanha o filme
        if k != nil, let c1 = cur, !autoOn, c1.st == .done, abs(c1.mScale - 1.0) > 1e-9, now >= c1.nextFollowAt, pl, h.delayMs() == c1.lastWritten { follow(c1, now) }
        if autoOn { maybePrecapture(now, pl) }
        if autoOn { stallControl(now) }
        guard let kk = k, let cd = cand, let s = cur, autoOn else { return }
        if running && capPaused && capPausedTotalMs + (now - capPausedFrom) > 180_000 { abortForStall(s, kk) }
        // vigia: a análise tem prazo próprio (autoBudgetMs); se passou 60 s do prazo e o resultado não chegou, algo prendeu (captura que não solta): desiste e avisa
        // o prazo conta desde que a análise CORREU de facto (não desde que foi pedida: pode ter esperado até 170 s pela pré-captura) e sem as pausas por engasgo
        let began = core.runBeganAt
        let pausedNow = capPausedTotalMs + (capPaused ? now - capPausedFrom : 0)
        if running && began > 0 && now - began - pausedNow > autoBudgetMs + 60_000 {
            log("vigia: a análise automática passou do prazo (\(autoBudgetMs / 1000) s + 60 s) sem terminar: cancelo")
            token.value += 1
            core.cancel()
            running = false
            live.value = nil
            reportEnd("tempo_esgotado", "a análise automática passou do prazo (\(autoBudgetMs / 1000) s) sem terminar", s, kk)
            inconclusive(s, kk, "passou do prazo")
            return
        }
        let ra = rescanAt.value
        if ra > 0 && now >= ra && !running {
            // o item de menu acabou de terminar: adota o resultado que ele guardou (sem nova captura)
            rescanAt.value = 0
            s.st = .new; s.keySince = Int.min / 4; s.attempts = 0; s.retryPending = false; s.retryFromRefusal = false
            trigger("botão-adotar-resultado", kk, "sem análise (só lê a marca que o botão guardou)")
        }
        switch s.st {
        case .new:
            if running || !pl || now - s.keySince < startAfterMs || (s.retryPending && now < s.retryAt) { return }
            // v2: sem espera de 25 s. Só uns instantes de assentamento depois do primeiro quadro, e nada durante um engasgo real (nem nos 4 s depois dele).
            // Adotar uma marca guardada não captura nada: não espera
            if readMark(kk) == nil {
                let sp = sincePlayMs()
                if sp >= 0 && sp < 2000 { return }
                if stalled || (lastStallAt > 0 && now - lastStallAt < 4000) { return }
                // duração ainda desconhecida: espera no ciclo (nunca desliga o motor para este filme)
                if h.durationMs() <= 0 {
                    if durWaitSince == 0 { durWaitSince = now; log("a duração do filme ainda é desconhecida: espero até \(AudioSyncAuto.durWaitMs / 1000) s") }
                    if now - durWaitSince < AudioSyncAuto.durWaitMs { return }
                    durWaitSince = 0
                    s.retryPending = true; s.retryAt = now + 60_000
                    log("duração desconhecida há \(AudioSyncAuto.durWaitMs / 1000) s: adio 60 s (nunca desligo o motor por isto)")
                    return
                }
            }
            durWaitSince = 0
            decideStart(s, cd, kk)
        case .done:
            if h.delayMs() != s.lastWritten && abs(s.mScale - 1.0) > 1e-9 { return }   // modelo com escala: o ajuste manual em andamento é tratado em watchManual (reancora o modelo no ponto)
            if h.delayMs() != s.lastWritten {
                s.st = .hold
                s.manualEdited = true
                s.midOn = false
                log("atraso mexido à mão: não mexo no atraso; só uma nova análise se também houver um salto de mais de \(farSeekMs / 1000) s na linha do tempo")
                return
            }
            if running || core.busy { return }
            if s.midOn && now >= s.nextFollowAt && pl { midFollow(s, now) }
            else if abs(s.mScale - 1.0) > 1e-9 && now >= s.nextFollowAt && pl { follow(s, now) }
            if pl && !s.midDone && midReady(s, now) { startMid(s, cd, kk) }
        case .hold:
            if running || core.busy || !pl { return }
            if s.manualEdited && s.farSeek && h.durationMs() > 0 {
                s.manualEdited = false
                s.farSeek = false
                startRun(s, cd, kk, "ajuste-manual+salto-grande")
            }
        case .off:
            break
        }
    }

    /** a legenda tem de ser uma que o motor ainda não viu; atraso manual guardado vence */
    private func decideStart(_ s: Sub, _ cand: SubtitleSync.Cand, _ k: String) {
        let saved = h.savedDelay(k)
        let second = s.retryFromRefusal
        if !second, let m = readMark(k) {
            if m[1] == "pc" {
                if let sg = UserDefaults.standard.string(forKey: AudioSyncAuto.pcPrefix + k).flatMap({ AudioSyncAuto.segsFromString($0) }), saved == 0, h.delayMs() == 0 {
                    h.applyPieces(cand, sg)
                    s.pcs = true
                    s.mScale = 1.0; s.mOffset = 0; s.lastWritten = 0; s.st = .done; s.nextFollowAt = 0
                    trigger("início", k, "ignorado: ajuste por partes confiante guardado: reaplicado sem captura")
                    return
                }
                s.st = .off
                trigger("início", k, "ignorado: ajuste por partes guardado, mas há atraso manual ou ele se perdeu")
                return
            }
            let markDelay = Int(m[4]) ?? Int.min
            if saved != markDelay {
                s.st = .off
                trigger("início", k, "ignorado: atraso guardado (\(saved) ms) não é o do áudio (\(markDelay) ms): é manual")
                return
            }
            s.mScale = Double(m[2]) ?? 1.0
            s.mOffset = Double(m[3]) ?? 0.0
            if m[1] == "ok" { s.mOffset = Double(h.delayMs()) }
            s.lastWritten = h.delayMs()
            s.st = .done
            s.nextFollowAt = 0
            let dias = (Int(Date().timeIntervalSince1970 * 1000) - (Int(m[5]) ?? 0)) / 86_400_000
            trigger("início", k, "ignorado: resultado confiante guardado (\(m[1]), há \(dias) dias): sem captura e sem reverificação")
            return
        }
        if AudioSyncAuto.confirmFirst && !second && saved == 0 && h.delayMs() == 0 && s.attempts == 0 && h.trustedActive() {
            startConfirm(s, cand, k)
            return
        }
        if saved != 0 || h.delayMs() != 0 {
            // atraso manual guardado: o deslocamento dele vence sempre, mas a legenda pode estar DESVIANDO (escala): a análise roda assim mesmo, com janelas
            // espalhadas, e só a escala pode entrar (ancorada no ponto de alinhamento do usuário)
            startRun(s, cand, k, (second ? "segunda-tentativa" : "início") + "-com-atraso-manual(\(saved != 0 ? saved : h.delayMs()) ms)")
            return
        }
        startRun(s, cand, k, second ? "segunda-tentativa" : "início")
    }

    private func startRun(_ s: Sub, _ cand: SubtitleSync.Cand, _ k: String, _ why: String) {
        if running || core.busy { trigger(why, k, "ignorado: já há uma análise em andamento (nunca duas ao mesmo tempo)"); return }
        token.value += 1
        let tok = token.value
        running = true
        runTok = tok
        s.analyses += 1
        s.retryPending = false
        s.retryFromRefusal = false
        trigger(why, k, "análise")
        lastStartAt = AudioSyncAuto.now()
        s.startedAfterMs = sincePlayMs()
        let d0 = h.delayMs()
        s.manualRun = d0 != 0 || h.savedDelay(k) != 0
        let pos = h.timeMs(), dur = h.durationMs()
        let url = h.url()
        let text = cand.text
        log("antes da análise: " + healthLine())
        resetHealth()
        maxTickGapMs = 0
        capPausedTotalMs = 0
        let budget = autoBudget()
        log("começando: posição \(pos / 1000) s, duração \(dur / 1000) s, atraso atual \(d0) ms, sem limite de dados, prazo \(autoBudgetMs / 1000) s")
        live.value = "A ouvir o filme…"
        liveSince = AudioSyncAuto.now()
        let bud = autoBudgetMs
        // ouvir uma vez, testar todas: as outras legendas PT (cópia tirada aqui; lidas e testadas na fila de trabalho, sem tocar a da tela)
        let pool = h.candidates()
        curPool = pool
        let more = s.attempts > 0 && !s.manualRun
        let manualRun = s.manualRun
        let refsNow = h.refTexts()
        let vname = h.videoName()
        // v4 passo 3 / X1: havendo referência embutida e nenhuma PT validada por ela (ou a escolhida validada, com a política ligada): só a etapa 1 e a janela tardia
        var anyRefEmb = false
        var nAlignedPool = 0
        for c in pool { if c.refEmb { anyRefEmb = true }; if c.aligned { nAlignedPool += 1 } }
        let skipFar = !manualRun && AudioPathPolicy.skipFarWindows(anyRefEmb, cand.refEmb && cand.aligned, nAlignedPool)
        core.prepare(tok)   // thread principal, ANTES de entregar à fila: repõe as bandeiras de cancelamento e fixa o token (um cancelamento durante a espera pelo runLock não se perde)
        queue.async { [weak self] in
            guard let self = self else { return }
            self.core.parallel = self.core.suggestedParallel(url, durMs: dur)
            var others: [AudioCandidateScan.Cand] = [], all: [AudioCandidateScan.Cand] = []
            var activeId = -1
            if !manualRun {
                for (i, c) in pool.enumerated() {
                    guard let ctext = c.text else { continue }
                    let isActive = c === cand
                    if isActive { activeId = i }
                    if isActive && !more { continue }
                    let cues = AudioCue.parseSrt(ctext)
                    let v = c.ptVariant >= 0 ? c.ptVariant : AudioPtVariant.detect(c.lang, ctext)
                    let cc = AudioCandidateScan.Cand(id: i, cues: cues, variant: v, prior: i)
                    all.append(cc)
                    if !isActive { others.append(cc) }
                }
            }
            // v5: o conjunto para o consenso: a ativa e as outras PT (as cópias já tiradas) e os textos das referências de outro idioma
            var v5in: [AudioSyncCore.V5Sub] = []
            let v5Act = AudioSyncAuto.buildV5(pool, cand, refsNow, vname, &v5in)
            let o: AudioSyncCore.Outcome
            if more && activeId >= 0 { o = self.core.runMore(tok: tok, url: url, durMs: dur, nowMs: pos, currentDelay: d0, all: all, activeId: activeId, budgetMs: bud) }
            else if self.v5On && !manualRun && v5Act >= 0 && v5in.count >= 2 {
                o = self.core.runAuto(tok: tok, url: url, inAll: v5in, actPos: v5Act, activeText: text, durMs: dur, posMs: pos, currentDelay: d0, maxBytes: budget, budgetMs: bud, others: others,
                                      earlyHook: { eo in DispatchQueue.main.async { self.finishEarly(tok, k, d0, eo) } }, skipFar: skipFar)
            }
            else { o = self.core.run(tok: tok, url: url, subText: text, durMs: dur, nowMs: pos, currentDelay: d0, maxBytes: budget, budgetMs: bud, others: others,
                                     earlyHook: { eo in DispatchQueue.main.async { self.finishEarly(tok, k, d0, eo) } }, skipFar: skipFar) }
            DispatchQueue.main.async { self.finishRun(tok, k, d0, o) }
        }
    }

    /**
     * Engasgos reais do filme: a captura PAUSA enquanto o tempo do vídeo está parado e retoma 2 s depois de ele voltar a andar (nunca se cancela tudo por um engasgo).
     * Chamada uma vez por segundo, também durante a pré-captura.
     */
    private func stallControl(_ now: Int) {
        let active = running || precapRunning || core.busy
        if !active {
            if capPaused { core.pauseCapture(false); capPaused = false }
            return
        }
        if stalled && !capPaused {
            capPaused = true
            capPausedFrom = now
            core.pauseCapture(true)
        } else if capPaused && !stalled && now - calmSince >= 2000 {
            capPaused = false
            capPausedTotalMs += now - capPausedFrom
            core.pauseCapture(false)
        }
    }

    /** a captura esteve em pausa por engasgos mais de 3 min no total (rede que não aguenta o filme e a análise juntos): pára esta tentativa e adia; não conta como falha */
    private func abortForStall(_ s: Sub, _ k: String) {
        log("a captura esteve em pausa \(capPausedTotalMs / 1000) s por engasgos do filme: paro esta tentativa (não conta como falha)")
        token.value += 1
        core.cancel()
        core.pauseCapture(false)
        capPaused = false
        running = false
        live.value = nil
        reportEnd("cancelada_engasgo", "a captura esteve em pausa \(capPausedTotalMs / 1000) s por engasgos do filme (rede lenta): tentativa parada", s, k)
        postpone(s, k)
    }

    /**
     * Adiamento com teto (igual ao Android): 3 adiamentos com recuo a duplicar (retryMs, 2x, 4x: o engasgo foi durante a captura), depois UMA tentativa tardia (25 min) e para
     * (o botão Sincronizar automaticamente continua disponível). Evita repetir uma análise de minutos o filme inteiro numa rede fraca.
     */
    private func postpone(_ s: Sub, _ k: String) {
        s.stallAborts += 1
        let n = s.stallAborts
        let wait: Int
        if n <= 3 { wait = retryMs << (n - 1) }
        else if n == 4 { wait = 25 * 60_000 }
        else {
            s.st = .off; s.retryPending = false
            trigger("adiado-demais", k, "parar: \(n - 1) adiamentos por rede lenta/engasgos (incluindo a tentativa tardia)")
            return
        }
        s.st = .new; s.retryPending = true; s.retryFromRefusal = false; s.retryAt = AudioSyncAuto.now() + wait
        log("adiamento \(n): nova tentativa em \(wait / 1000) s")
    }

    /** pré-captura: no primeiro quadro (mais uns instantes) ouve UMA janela perto da posição atual, antes de a legenda existir; a análise reaproveita-a como janela 1 */
    private func maybePrecapture(_ now: Int, _ pl: Bool) {
        if precapStarted || stopped { return }
        let ff = h.firstFrameMs()
        if ff == 0 || !pl || now - ff < 2500 || stalled { return }
        if !h.wantsAudio() { return }
        let dur = h.durationMs()
        if dur < 8 * 60_000 { return }
        if let kk = key, readMark(kk) != nil { precapStarted = true; log("pré-captura dispensada: já há resultado guardado para esta legenda"); return }
        precapStarted = true
        precapRunning = true
        let pos = h.timeMs(), url = h.url()
        log("pré-captura: começa \((now - ff) / 1000) s depois do primeiro quadro, posição \(pos / 1000) s (antes de a legenda estar pronta)")
        if !core.busy { core.resetCancel() }   // as bandeiras repõem-se aqui (thread principal), nunca dentro do motor
        queue.async { [weak self] in
            guard let self = self else { return }
            _ = self.core.precapture(url: url, durMs: dur, posMs: pos)
            DispatchQueue.main.async { self.precapRunning = false }
        }
    }

    /** legenda que casa com o hash: UMA janela de áudio confirma, sem decidir nada novo (KEEP = está certa, não se mexe) */
    private func startConfirm(_ s: Sub, _ cand: SubtitleSync.Cand, _ k: String) {
        if running || core.busy { return }
        token.value += 1
        let tok = token.value
        running = true
        runTok = tok
        s.analyses += 1
        trigger("início", k, "conferir a legenda do hash com UMA janela (referência fiável)")
        lastStartAt = AudioSyncAuto.now()
        s.startedAfterMs = sincePlayMs()
        live.value = "A confirmar a legenda…"
        liveSince = AudioSyncAuto.now()
        let pos = h.timeMs(), dur = h.durationMs(), url = h.url(), text = cand.text, d0 = h.delayMs()
        let bud = min(autoBudgetMs, 120_000)
        queue.async { [weak self] in
            guard let self = self else { return }
            let ck = self.core.confirmOne(url: url, subText: text, durMs: dur, nowMs: pos, delayMs: d0, budgetMs: bud)
            DispatchQueue.main.async { self.finishConfirm(tok, k, cand, d0, ck) }
        }
    }

    private func finishConfirm(_ tok: Int, _ k: String, _ cand: SubtitleSync.Cand, _ d0: Int, _ ck: AudioSyncCore.Check) {
        if tok == runTok { running = false; runTok = -1; live.value = nil }
        if stopped || tok != token.value { log("confirmação do hash descartada (outra execução/legenda/tela)"); return }
        guard let s = subs[k] else { return }
        if let kk = key, k != kk { return }
        if h.delayMs() != d0 { s.st = .off; log("o usuário mexeu no atraso durante a confirmação: descartada"); return }
        log("confirmação do hash: \(ck.note) confirmada=\(ck.explained)")
        if ck.explained {
            s.mScale = 1.0
            s.mOffset = Double(d0)
            s.lastWritten = d0
            mark(k, "ok", 1.0, 0, d0)
            s.st = .done
            s.attempts = 0
            log("RESULTADO t_play_ms=\(sincePlayMs()) espera_ms=\(s.startedAfterMs) origem=hash tipo=ok decisao=confirmada_pela_janela")
            return
        }
        startRun(s, cand, k, "hash-não-confirmado")
    }

    /** resultado sem confiança (recusada, erro de captura): nova tentativa ~45 s depois (janelas noutro ponto, somando as já ouvidas), outra 10 min depois, e só então pára */
    private func inconclusive(_ s: Sub, _ k: String, _ why: String) {
        s.attempts += 1
        if s.attempts >= 4 {
            s.st = .off
            s.retryPending = false
            trigger("sem-confiança", k, "parar: \(why) (4 tentativas feitas)")
        } else {
            let wait = s.attempts == 1 ? retryMs : s.attempts == 2 ? 3 * 60_000 : lastRetryMs
            s.st = .new
            s.retryPending = true
            s.retryFromRefusal = true
            s.retryAt = AudioSyncAuto.now() + wait
            trigger("sem-confiança", k, "agendar nova tentativa em \(wait / 1000) s (janelas noutro ponto): \(why)")
        }
    }

    private func unmark(_ k: String) { UserDefaults.standard.removeObject(forKey: AudioSyncAuto.prefs + k) }

    // ---- v4/T1-T2: o resultado cedo (a decisão da etapa 1) aplica-se logo; a auditoria que vem a seguir só o confirma (nada a fazer) ou o revê (corrige, sem piscar a legenda)
    private var earlyTok = -1, earlyD0 = 0, earlyDelayAfter = 0
    private var earlyKind = AudioSyncCore.Kind.error
    private var earlyApplied = false

    private func finishEarly(_ tok: Int, _ k: String, _ d0: Int, _ eo: AudioSyncCore.Outcome) {
        if stopped || tok != token.value || tok != runTok { log("resultado cedo descartado (outra execução/legenda/tela)"); return }
        guard let s = subs[k] else { return }
        if let kk = key, k != kk { return }
        if h.delayMs() != d0 { log("resultado cedo: o usuário mexeu no atraso durante a análise: descartado"); return }
        log("resultado cedo: " + eo.note + " | origem=audio")
        earlyTok = tok; earlyD0 = d0; earlyKind = eo.kind
        applyOutcome(k, s, nil, d0, eo, false)
        earlyDelayAfter = h.delayMs()
        earlyApplied = true
    }

    private func finishRun(_ tok: Int, _ k: String, _ d0In: Int, _ o: AudioSyncCore.Outcome) {
        var d0 = d0In
        // BUG achado no teste do botão Sincronizar: o botão cancela a análise automática em andamento (token + 1); o resultado atrasado dela caía aqui
        // e saía SEM soltar "running": o ciclo ficava parado para sempre, e a adoção do resultado do botão (escala/follow) nunca acontecia
        if tok == runTok { running = false; runTok = -1; live.value = nil }
        if stopped || tok != token.value { log("resultado descartado (outra execução/legenda/tela): " + o.note); return }
        log("resultado: " + o.note + (o.cuts ? " [aviso: a legenda parece ter cortes]" : "") + " | " + o.st.summary())
        log(healthLine())
        guard let s = subs[k] else { earlyApplied = false; return }
        if let kk = key, k != kk { earlyApplied = false; return }
        if earlyApplied && earlyTok == tok {
            earlyApplied = false
            let usable = o.kind == .fix || o.kind == .ok || o.kind == .refused
            if o.auditSame || !usable {
                log("auditoria: o resultado que já se mostrou fica" + (o.auditSame ? " (confirmado)" : " (a auditoria não deu veredito: " + o.note + ")"))
                if !o.auditSame { unmark(k) }   // sem veredito da auditoria a marca (que evita reanalisar) não se guarda: da próxima vez volta a conferir
                return
            }
            if h.delayMs() != earlyDelayAfter { log("auditoria: o usuário mexeu no atraso depois do resultado cedo: não reviso"); return }
            // a auditoria discorda: o que já se mostrou é revisto pelo caminho de sempre. Se o novo resultado não corrige (recusa / já certa) desfaz-se a correção antiga primeiro
            if earlyKind == .fix && o.kind != .fix {
                writeDelay(earlyD0, true)   // com persistência: a correção que se desfaz também tinha sido guardada
                s.mScale = 1.0; s.mOffset = Double(earlyD0); s.lastWritten = earlyD0
            }
            d0 = h.delayMs()
            log("auditoria: revejo o resultado que já se mostrou (atraso agora \(d0) ms)")
        }
        if h.delayMs() != d0 { s.st = .off; log("o usuário mexeu no atraso durante a análise: descartado"); sendReport(o, s, d0, "descartado: o usuário mexeu no atraso durante a análise"); return }
        applyOutcome(k, s, nil, d0, o, false)
    }

    private var curPool: [SubtitleSync.Cand] = []

    /**
     * A legenda ativa foi recusada mas o áudio (já ouvido) confirmou OUTRA legenda PT pelas mesmas portas: liga essa, aplica o ajuste dela e guarda o resultado.
     * Tudo na thread principal; nenhuma captura nova (o resultado já está pronto).
     */
    private func adoptAlt(_ sOld: Sub, _ kOld: String, _ d0: Int, _ o: AudioSyncCore.Outcome) -> Bool {
        guard let alt = o.alt, alt.id >= 0, alt.id < curPool.count else { return false }
        let c = curPool[alt.id]
        guard let k2 = h.keyOfCand(c), k2 != kOld else { return false }
        if h.savedDelay(k2) != 0 { log("alternativa #\(alt.id) confirmada, mas tem um atraso manual guardado: não troco"); return false }
        if !h.switchTo(c) { return false }
        h.corrected()
        sOld.st = .off
        mark(kOld, "no", 1.0, 0, 0)
        let s2: Sub
        if let e = subs[k2] { s2 = e } else { s2 = Sub(); s2.keySince = AudioSyncAuto.now(); subs[k2] = s2 }
        let o2 = AudioSyncCore.Outcome()
        o2.kind = alt.dec.kind == .fix ? .fix : .ok
        o2.scale = alt.dec.scale; o2.offsetMs = alt.dec.offsetMs; o2.targetDelay = alt.dec.targetDelay; o2.drift = alt.dec.drift; o2.pieces = alt.dec.pieces
        o2.result = alt.result; o2.note = alt.dec.note; o2.windows = o.windows
        key = k2; keyNow.value = k2; cur = s2; expectInit = false; editSeenAt = 0; baseSince = AudioSyncAuto.now()
        let d2 = h.delayMs()
        log("legenda trocada pelo áudio: #\(alt.id) (" + h.labelOf(c) + ") passa nas portas com as janelas já ouvidas (\(alt.tested) testadas em \(alt.scanMs) ms); a anterior foi recusada")
        trigger("alternativa-confirmada", k2, "aplicar sem nova captura")
        applyOutcome(k2, s2, c, d2, o2, true)
        return true
    }

    private static func segsToString(_ sg: [AudioSegment]) -> String {
        return sg.map { "\($0.fromSubMs):\($0.scale):\($0.offsetMs)" }.joined(separator: ";")
    }

    private static func segsFromString(_ v: String) -> [AudioSegment]? {
        var out: [AudioSegment] = []
        for p in v.components(separatedBy: ";") {
            let q = p.components(separatedBy: ":")
            guard q.count == 3, let a = Int(q[0]), let b = Double(q[1]), let c = Double(q[2]) else { return nil }
            out.append(AudioSegment(fromSubMs: a, scale: b, offsetMs: c))
        }
        return out.count >= 2 ? out : nil
    }

    private static let pcPrefix = "audio-sync-pc:"

    /** ajuste por partes (cortes): reescreve os tempos da legenda e deixa o atraso em 0; guardado como "pc" (+ os trechos) para não reanalisar na próxima abertura */
    private func applyPieced(_ k: String, _ s: Sub, _ c: SubtitleSync.Cand?, _ d0: Int, _ o: AudioSyncCore.Outcome) {
        guard let c = c, let pcs = o.pieces else { log("por partes: sem legenda ativa para reescrever"); return }
        h.applyPieces(c, pcs)
        s.pcs = true
        h.corrected()
        if d0 != 0 { writeDelay(0, false) }
        s.mScale = 1.0; s.mOffset = 0; s.lastWritten = h.delayMs()
        UserDefaults.standard.set(AudioSyncAuto.segsToString(pcs), forKey: AudioSyncAuto.pcPrefix + k)
        mark(k, "pc", 1.0, 0, 0)
        s.st = .done; s.attempts = 0; s.manualEdited = false; s.farSeek = false
        log("aplicado por partes: " + AudioSyncAuto.segsToString(pcs) + " (resultado confiante: não será reverificado)")
        sendReport(o, s, d0, "aplicou_por_partes: \(pcs.count) trechos")
    }

    /** aplica um resultado (da análise da ativa, ou de uma alternativa já confirmada, alt=true) à legenda de chave k */
    private func applyOutcome(_ k: String, _ s: Sub, _ candAlt: SubtitleSync.Cand?, _ d0: Int, _ o: AudioSyncCore.Outcome, _ alt: Bool) {
        switch o.kind {
        case .fix:
            if o.pieces != nil && !s.manualRun { applyPieced(k, s, candAlt ?? h.activeCand(), d0, o); return }
            let scaled = abs(o.scale - 1.0) > 1e-9
            let tNow = h.timeMs()
            if s.manualRun {
                // atraso manual presente: o deslocamento do usuário vence; só a escala (deriva) pode entrar, ancorada no ponto de alinhamento dele (agora)
                if !scaled {
                    s.mScale = 1.0; s.mOffset = Double(d0); s.lastWritten = d0
                    mark(k, "ok", 1.0, o.offsetMs, d0)
                    s.st = .done; s.attempts = 0; s.manualEdited = false; s.farSeek = false
                    log("o áudio sugere atraso \(o.targetDelay) ms, mas o ajuste manual de \(d0) ms vence: não mexi")
                    sendReport(o, s, d0, "manteve_manual: o áudio sugere \(o.targetDelay) ms (sem escala)")
                    return
                }
                let engineNow = ManualDrift.delayAt(o.scale, o.offsetMs, Double(tNow))
                if abs(engineNow - Double(d0)) > Double(AudioSyncAuto.manualAgreeMs) {
                    s.mScale = 1.0; s.mOffset = Double(d0); s.lastWritten = d0
                    mark(k, "ok", 1.0, o.offsetMs, d0)
                    s.st = .done; s.attempts = 0
                    log("escala \(o.scale) achada, mas o atraso do áudio agora (\(jround(engineNow)) ms) e o manual (\(d0) ms) discordam por mais de \(AudioSyncAuto.manualAgreeMs) ms: não mexi")
                    sendReport(o, s, d0, "manteve_manual: escala \(o.scale) mas áudio e manual discordam em \(jround(abs(engineNow - Double(d0)))) ms")
                    return
                }
                s.mScale = o.scale
                s.mOffset = ManualDrift.anchorOffset(o.scale, Double(d0), Double(tNow))
                s.lastWritten = d0
                h.corrected()
                mark(k, "fix", o.scale, s.mOffset, d0)
                s.st = .done; s.attempts = 0; s.manualEdited = false; s.farSeek = false
                s.nextFollowAt = AudioSyncAuto.now() + AudioSyncAuto.followMs
                log("aplicado em volta do ponto manual: escala \(o.scale), atraso \(d0) ms em \(tNow / 1000) s (o áudio daria \(jround(engineNow)) ms ali); não pula")
                sendReport(o, s, d0, "aplicou_escala_ancorada_no_manual: escala \(o.scale) ancora=\(d0) ms em \(tNow / 1000) s")
                return
            }
            let persist = !scaled
            let changed = o.targetDelay != d0 || !persist
            if changed { writeDelay(o.targetDelay, persist); h.corrected() }
            s.mScale = o.scale
            s.mOffset = o.offsetMs
            s.lastWritten = changed ? o.targetDelay : d0
            mark(k, "fix", o.scale, o.offsetMs, persist ? o.targetDelay : 0)
            s.st = .done
            s.attempts = 0
            s.manualEdited = false
            s.farSeek = false
            s.nextFollowAt = AudioSyncAuto.now() + AudioSyncAuto.followMs
            // o atraso mudou de verdade: único caso com aviso (além da primeira confirmação do filme); na troca de legenda já saiu "Mudei para … ✓": um aviso só
            log("aplicado: atraso \(o.targetDelay) ms, escala \(o.scale) (resultado confiante: não será reverificado)")
            sendReport(o, s, d0, !persist ? "aplicou_escala" + (o.drift ? "_por_deriva" : "") + ": \(o.scale) desl=\(jround(o.offsetMs))" : "aplicou_atraso: \(o.targetDelay) ms")
        case .ok:
            s.mScale = 1.0
            s.mOffset = Double(h.delayMs())
            s.lastWritten = h.delayMs()
            mark(k, "ok", 1.0, o.offsetMs, h.delayMs())
            s.st = .done
            s.attempts = 0
            s.manualEdited = false
            s.farSeek = false
            log("a legenda já estava certa (deslocamento medido \(jround(o.offsetMs)) ms): não mexi (resultado confiante: não será reverificado)")
            sendReport(o, s, d0, "ja_certa: nao_mexeu")
        case .refused:
            if !alt && o.alt != nil && adoptAlt(s, k, d0, o) { return }
            mark(k, "no", 1.0, 0, 0)
            log("o áudio não tem certeza: legenda deixada como estava")
            sendReport(o, s, d0, "recusou: manteve" + (s.manualRun ? "_o_manual" : ""))
            inconclusive(s, k, "o áudio não tem certeza")
        default: // erro, cancelado, pulado
            sendReport(o, s, d0, "\(o.kind): \(o.note)")
            if o.kind == .cancelled {
                log("análise cancelada (\(o.note)): conta para o recuo crescente dos adiamentos (não conta como tentativa sem confiança)")
                postpone(s, k)
            } else if o.kind == .skipped && o.note == "duração desconhecida" {
                s.st = .new; s.retryPending = true; s.retryAt = AudioSyncAuto.now() + 60_000
                log("duração ainda desconhecida: adio 60 s (nunca desligo o motor por isto)")
            } else if o.kind == .skipped {
                s.st = .off
                trigger("pulado", k, "parar: \(o.note)")
            } else { inconclusive(s, k, "erro: \(o.note)") }
        }
    }


    // ------------------------------------------------------------ verificação a meio do filme (uma vez, 1-2 janelas, origem=meio)

    /** o limite de leitura por janela da verificação a meio (a estimativa é o tamanho do ficheiro repartido pela duração): remuxes enormes não se reverificam */
    private static let midMaxBytes = 160 * 1024 * 1024

    /** pronta: a legenda ativa está confirmada (done), sem ajuste manual nem por partes, o filme toca sem engasgos e a posição está em 45-55 % */
    private func midReady(_ s: Sub, _ now: Int) -> Bool {
        if running || core.busy || s.manualRun || s.manualEdited || s.pcs { return false }
        if !SubtitlePre.midDue(Int64(h.timeMs()), Int64(h.durationMs()), done: false) { return false }
        let sp = sincePlayMs()
        if sp >= 0 && sp < 5000 { return false }
        if stalled || (lastStallAt > 0 && now - lastStallAt < 8000) || now < seekGraceUntil { return false }
        return true
    }

    private func startMid(_ s: Sub, _ cand: SubtitleSync.Cand, _ k: String) {
        s.midDone = true
        guard let text = cand.text else { return }
        token.value += 1
        let tok = token.value
        running = true
        runTok = tok
        s.analyses += 1
        trigger("meio-do-filme", k, "reverificação (1-2 janelas, origem=meio)")
        let d0 = h.delayMs()
        let pos = h.timeMs(), dur = h.durationMs()
        let url = h.url()
        let scale = s.mScale, off = s.mOffset
        let t0 = AudioSyncAuto.now()
        log("meio do filme: posição \(pos / 1000) s de \(dur / 1000) s (\(Int((100.0 * Double(pos) / Double(dur)).rounded())) %), modelo escala \(scale) desl \(Int(off.rounded())) ms")
        resetHealth()
        core.prepare(tok)
        // v5: a verificação a meio usa a MESMA arbitragem do início, sobre a legenda já levada ao modelo aplicado: "já certa" confirma; qualquer outra coisa (salto, outra montagem, sem prova)
        // só se regista: cortes e saltos a meio nunca se corrigem sozinhos (igual ao Android); o v4 (Recheck) só corre sem v5 (uma legenda sozinha, ou v5 desligado)
        let poolM = h.candidates()
        let refsM = h.refTexts()
        if v5On && (poolM.count + refsM.count) >= 2 {
            let vname = h.videoName()
            queue.async { [weak self] in
                guard let self = self else { return }
                var inList: [AudioSyncCore.V5Sub] = []
                let act = AudioSyncAuto.buildV5(poolM, cand, refsM, vname, &inList)
                let o: AudioSyncCore.Outcome
                if act < 0 { o = AudioSyncCore.Outcome(); o.kind = .error; o.note = "legenda ativa fora da lista" }
                else {
                    // a ativa já no modelo aplicado (tempo do ficheiro): o árbitro vê o estado atual da legenda
                    let src = AudioCue.parseSrt(inList[act].text)
                    var mp: [AudioCue] = []
                    for c in src { mp.append(AudioCue(startMs: Int((scale * Double(c.startMs) + off).rounded()), endMs: Int((scale * Double(c.endMs) + off).rounded()), chars: c.chars, speech: c.speech)) }
                    let a = inList[act]
                    var ma = AudioSyncCore.V5Sub(a.poolIdx, a.id, cues: mp, pt: true, variant: a.variant)
                    ma.rel = a.rel
                    inList[act] = ma
                    o = self.core.runV5(tok: tok, url: url, inAll: inList, actPos: act, durMs: dur, posMs: pos, currentDelay: 0, budgetMs: self.autoBudgetMs)
                }
                DispatchQueue.main.async { self.finishMidV5(tok, k, s, pos, dur, scale, off, o, AudioSyncAuto.now() - t0) }
            }
            return
        }
        queue.async { [weak self] in
            guard let self = self else { return }
            let c1 = self.core.recheck(url: url, subText: text, durMs: dur, posMs: pos, scale: scale, offsetMs: off, prev: nil, failing: [], maxBytes: AudioSyncAuto.midMaxBytes)
            var c2: AudioSyncCore.Check? = nil
            // 2.ª janela quando a 1.ª propôs um salto OU quando o modelo não explica o áudio e a busca ficou sem prova com UMA só janela (o Recheck exige 2 blocos para provar)
            if c1.kind == .ok, let o1 = c1.out, let w1 = c1.window, !c1.explained,
               o1.verdict != .keep || (o1.z > 0 && o1.reason.hasPrefix("sem evidência")) {
                let second = SubtitlePre.midSecondWindow(Int64(pos), Int64(dur))
                if second > 0 {
                    c2 = self.core.recheck(url: url, subText: text, durMs: dur, captureMs: Int(second), applyMs: pos, scale: scale, offsetMs: off, prev: o1, failing: [w1], maxBytes: AudioSyncAuto.midMaxBytes)
                }
            }
            DispatchQueue.main.async { self.finishMid(tok, k, s, d0, pos, dur, scale, off, c1, c2, AudioSyncAuto.now() - t0) }
        }
    }

    /** o fim da verificação a meio pelo v5: só confirma ou regista (nunca mexe na legenda) */
    private func finishMidV5(_ tok: Int, _ k: String, _ s: Sub, _ pos: Int, _ dur: Int, _ scale: Double, _ off: Double, _ o: AudioSyncCore.Outcome, _ tookMs: Int) {
        if tok == runTok { running = false; runTok = -1 }
        if stopped || tok != token.value { log("meio do filme (v5): resultado descartado (outra execução/legenda/tela)"); return }
        let decision: String
        if o.kind == .ok { decision = "confirmada: o áudio a meio confirma o modelo aplicado" }
        else if o.kind == .fix { decision = "mantida: o áudio a meio pede outra correção (\(Int(o.offsetMs.rounded())) ms, escala \(o.scale)); saltos a meio não se corrigem sozinhos" }
        else if o.kind == .refused { decision = "mantida: " + (o.v5State == AudioArbiter.SEGMENT_MISMATCH ? "o áudio a meio indica outra montagem; não mexo" : "sem prova suficiente a meio") }
        else { decision = "nada: " + o.note }
        log("meio do filme (v5): " + decision + " | " + o.v5Line + " | análise=\(tookMs) ms | origem=meio")
    }

    private func finishMid(_ tok: Int, _ k: String, _ s: Sub, _ d0: Int, _ pos: Int, _ dur: Int, _ scale: Double, _ off: Double, _ c1: AudioSyncCore.Check, _ c2: AudioSyncCore.Check?, _ tookMs: Int) {
        if tok == runTok { running = false; runTok = -1 }
        if stopped || tok != token.value { log("meio do filme: resultado descartado (outra execução/legenda/tela)"); return }
        let last = c2 ?? c1
        let windows = (c1.window != nil ? 1 : 0) + (c2?.window != nil ? 1 : 0)
        let ro = last.out
        var decision: String
        var apply = false
        if last.kind != .ok || ro == nil { decision = "nada: " + last.note }
        else if c1.explained { decision = "mantida: o modelo atual explica o áudio a meio" }
        else if ro!.verdict == .keep { decision = "mantida: " + ro!.reason }
        else if ro!.verdict == .proposed { decision = "mantida: salto proposto de \(Int((ro!.newOffsetMs - off).rounded())) ms, sem confirmação (" + ro!.reason + ")" }
        else {
            let r = ro!
            let jump = r.newOffsetMs - off
            let hasGap = r.applyFromSubMs != Int.max
            if !SubtitlePre.midApply(change: true, windows: windows, jumpMs: jump, hasGap: hasGap) { decision = "mantida: salto de \(Int(jump.rounded())) ms sem prova suficiente (janelas=\(windows), pausa para aplicar=\(hasGap))" }
            else if h.delayMs() != d0 || s.st != .done || s.manualEdited { decision = "mantida: o utilizador mexeu no atraso" }
            else if key == nil || key! != k { decision = "mantida: a legenda ativa mudou" }
            else {
                apply = true
                s.midOn = true
                s.midOff = r.newOffsetMs
                s.midFrom = Int((scale * Double(r.applyFromSubMs) + off).rounded())
                s.nextFollowAt = 0
                decision = "corrigida: salto de \(Int(jump.rounded())) ms a partir de \(s.midFrom / 1000) s (\(r.reason))"
            }
        }
        log("meio do filme: \(decision) | janelas=\(windows) análise=\(tookMs) ms | \(last.note) | origem=meio")
        if apply {
            h.corrected()
            h.notice("Legenda acertada a meio do filme (" + AudioSyncAuto.secs(Int((s.midOff - off).rounded())) + ").")
        }
        let body = "origem=meio\nduracao_s=\(dur / 1000) posicao_s=\(pos / 1000) janelas=\(windows)\ndecisao=\(decision)\nmodelo escala=\(scale) deslocamento_ms=\(Int(off.rounded()))\ntempos total_ms=\(tookMs) captura_ms=\(c1.tookMs)" + (c2 != nil ? "+\(c2!.tookMs)" : "") + "\nnota=\(last.note)\n"
        log("ANALISE\n" + body)
        AnalysisReport.send(origin: "automatico", result: apply ? "corrigir" : "ja_certa", reason: decision, scale: scale, offsetMs: apply ? s.midOff : off, z: ro?.z ?? 0,
                            subSource: "externa", fpsHint: AnalysisReport.fpsHint(scale), url: h.url(), durationMs: dur, attempt: 1, engineBody: body)
    }

    /** a correção a meio vale a partir de midFrom (instante do vídeo): antes, o deslocamento antigo; depois, o novo (acompanha saltos para trás e para a frente) */
    private func midFollow(_ s: Sub, _ now: Int) {
        s.nextFollowAt = now + 1_000
        let t = h.timeMs()
        let d = AudioSyncAuto.delayAt(s.mScale, t >= s.midFrom ? s.midOff : s.mOffset, t)
        if abs(d - h.delayMs()) < 100 { return }
        writeDelay(d, false)
        s.lastWritten = d
    }

    // ------------------------------------------------------------ escala diferente de 1: o atraso acompanha o modelo (sem nova análise)

    private static func delayAt(_ a: Double, _ off: Double, _ t: Int) -> Int {
        let cue = (Double(t) - off) / a
        let v = jround(((a - 1.0) * cue + off) / 10.0) * 10
        return max(-600_000, min(600_000, v))
    }

    private func follow(_ s: Sub, _ now: Int) {
        s.nextFollowAt = now + AudioSyncAuto.followMs
        let d = AudioSyncAuto.delayAt(s.mScale, s.mOffset, h.timeMs())
        if abs(d - h.delayMs()) < 100 { return }
        writeDelay(d, false)
        s.lastWritten = d
    }

    /** põe um atraso pelo caminho do ajuste manual e anota que fomos nós (o vigia dos ajustes manuais não confunde com o usuário) */
    private func writeDelay(_ ms: Int, _ persist: Bool) {
        h.applyDelay(ms, persist)
        expectDelay = h.delayMs()
        expectInit = true
    }

    // ------------------------------------------------------------ ajustes manuais do atraso (dica de deriva)

    private func loadPts(_ s: Sub, _ k: String) {
        guard let v = UserDefaults.standard.string(forKey: AudioSyncAuto.ptsPrefix + k), !v.isEmpty else { return }
        let nowW = Int(Date().timeIntervalSince1970 * 1000)
        for it in v.split(separator: ";") {
            let a = it.split(separator: ",").compactMap { Int($0) }
            if a.count == 3 && nowW - a[2] < AudioSyncAuto.confidentTtlMs { s.pts.append((a[0], a[1], a[2])) }
        }
    }

    private func savePts(_ s: Sub, _ k: String) {
        let v = s.pts.map { "\($0.0),\($0.1),\($0.2)" }.joined(separator: ";")
        UserDefaults.standard.set(v, forKey: AudioSyncAuto.ptsPrefix + k)
    }

    /** vigia o atraso: qualquer valor que não foi posto por nós (nem carregado pelo player ao abrir a legenda) é do usuário; quando assenta (4 s sem mexer) vira um ponto manual */
    private func watchManual(_ s: Sub, _ k: String, _ now: Int) {
        let d = h.delayMs()
        if !expectInit || now - baseSince < 4000 { expectDelay = d; expectInit = true; return }
        if d != expectDelay { expectDelay = d; editSeenAt = now; return }
        if editSeenAt > 0 && now - editSeenAt >= 4000 {
            editSeenAt = 0
            onManualPoint(s, k, d)
        }
    }

    private func onManualPoint(_ s: Sub, _ k: String, _ d: Int) {
        let t = h.timeMs()
        let wall = Int(Date().timeIntervalSince1970 * 1000)
        log("ajuste manual registrado: posição \(t / 1000) s, atraso \(d) ms")
        s.pts.append((t, d, wall))
        while s.pts.count > 4 { s.pts.removeFirst() }
        savePts(s, k)
        if s.st == .done && abs(s.mScale - 1.0) > 1e-9 {
            // o modelo com escala está ativo e o usuário reajustou: o modelo passa por este novo ponto (mesma escala)
            s.mOffset = ManualDrift.anchorOffset(s.mScale, Double(d), Double(t))
            s.lastWritten = d
            s.nextFollowAt = AudioSyncAuto.now() + AudioSyncAuto.followMs
            mark(k, "fix", s.mScale, s.mOffset, h.savedDelay(k))
            log("modelo com escala \(s.mScale) reancorado no ajuste manual (\(d) ms em \(t / 1000) s)")
            return
        }
        // dica de deriva: outro ponto manual a mais de 10 min de distância no filme, com mudança de atraso que bate com uma razão de fps conhecida
        var best: ManualDrift.Fit? = nil
        var with: (Int, Int, Int)? = nil
        let known = AudioAligner.Params().knownScales
        var i = s.pts.count - 2
        while i >= 0 {
            let q = s.pts[i]
            if let f = ManualDrift.fit(q.0, Double(q.1), t, Double(d), known), best == nil || f.errMs < best!.errMs { best = f; with = q }
            i -= 1
        }
        guard let b = best, let w = with else {
            log("ajuste manual: \(s.pts.count) ponto(s); nenhum par com mais de 10 min e mudança que bata com uma razão de fps conhecida")
            if s.st == .done && abs(s.mScale - 1.0) < 1e-9 && d != s.lastWritten { s.st = .hold; s.manualEdited = true; s.midOn = false }
            return
        }
        s.mScale = b.scale
        s.mOffset = b.offsetMs
        s.lastWritten = d
        s.st = .done
        s.attempts = 0
        s.retryPending = false
        s.nextFollowAt = AudioSyncAuto.now() + AudioSyncAuto.followMs
        mark(k, "fix", b.scale, b.offsetMs, h.savedDelay(k))
        h.corrected()
        log("deriva pelos ajustes manuais: \(w.1) ms em \(w.0 / 1000) s e \(d) ms em \(t / 1000) s => escala \(b.scale) (inclinação " + String(format: "%.6f", b.slope) + ", erro \(jround(b.errMs)) ms); modelo ancorado no último ponto")
    }

    private func manualLine(_ s: Sub) -> String {
        let nowW = Int(Date().timeIntervalSince1970 * 1000)
        return "manual pontos=[" + s.pts.map { "(t_s=\($0.0 / 1000),atraso_ms=\($0.1),ha_s=\((nowW - $0.2) / 1000))" }.joined() + "]"
    }

    /** relatório de uma análise que acabou SEM resultado do motor (engasgo da reprodução, vigia): vai ao ntfy como as outras */
    private func reportEnd(_ result: String, _ reason: String, _ s: Sub, _ k: String) {
        log("ANALISE (sem resultado do motor) resultado=\(result) motivo=\(reason)")
        AnalysisReport.send(origin: "automatico", result: result, reason: reason, scale: 1.0, offsetMs: 0, z: 0, subSource: "externa", fpsHint: "-", url: h.url(),
                            durationMs: h.durationMs(), attempt: s.attempts + 1, engineBody: "")
    }

    /** relatório de cada análise (no Mac vai para o registro, linha "AUDIOSYNC ANALISE ...") */
    private func sendReport(_ o: AudioSyncCore.Outcome, _ s: Sub, _ d0: Int, _ decision: String, origin: String = "audio") {
        let tp = sincePlayMs()
        let extra = "decisao=\(decision)\natraso_ao_iniciar_ms=\(d0) atraso_manual_guardado=\(s.manualRun ? 1 : 0) tentativa=\(s.attempts + 1)\n"
            + "t_play_ms=\(tp) espera_ms=\(s.startedAfterMs) origem=\(origin)\n" + manualLine(s) + "\n"
        log("RESULTADO t_play_ms=\(tp) espera_ms=\(s.startedAfterMs) origem=\(origin) tipo=\(o.kind) decisao=\(decision)")
        let body = AudioSyncCore.reportBody(o, h.durationMs(), extra)
        log("ANALISE\n" + body)
        AnalysisReport.send(origin: "automatico", result: String(describing: o.kind), reason: decision, scale: o.scale, offsetMs: o.offsetMs, z: o.result?.z ?? 0,
                            subSource: "externa", fpsHint: AnalysisReport.fpsHint(o.scale), url: h.url(), durationMs: h.durationMs(), attempt: s.attempts + 1, engineBody: body)
    }

    /** ms desde o primeiro quadro do filme (-1 se ainda não tocou): a medida da meta "legenda certa em N s" */
    private func sincePlayMs() -> Int {
        let f = h.firstFrameMs()
        return f > 0 ? AudioSyncAuto.now() - f : -1
    }

    /** "+1,2 s" / "−3,0 s" (sinal de menos de verdade, vírgula decimal) */
    static func secs(_ ms: Int) -> String {
        let v = String(format: "%.1f", Double(abs(ms)) / 1000.0).replacingOccurrences(of: ".", with: ",")
        return (ms > 0 ? "+" : ms < 0 ? "\u{2212}" : "") + v + " s"
    }
}

/** liga o item de menu ao motor: a referência primeiro, depois o áudio (que manda se tem certeza) */
final class AudioChainEngine: AutoSyncEngine {
    private weak var auto: AudioSyncAuto?
    private let ref: AutoSyncEngine
    private let url: URL
    private let durationMs: Int
    private let budgetMs: Int

    fileprivate init(auto: AudioSyncAuto, ref: AutoSyncEngine, url: URL, durationMs: Int, budgetMs: Int) {
        self.auto = auto
        self.ref = ref
        self.url = url
        self.durationMs = durationMs
        self.budgetMs = budgetMs
    }

    func sync(active: SubtitleSync.Cand, videoTimeMs: Int64, currentDelayMs: Int) -> AutoSyncResult {
        guard let a = auto else { return ref.sync(active: active, videoTimeMs: videoTimeMs, currentDelayMs: currentDelayMs) }
        return a.runForButton(ref: ref, url: url, durationMs: durationMs, budgetMs: budgetMs, active: active, videoTimeMs: videoTimeMs, currentDelayMs: currentDelayMs)
    }
}
