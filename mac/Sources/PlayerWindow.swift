// Player do FramePlay para Mac, com o VLC (VLCKit): toca qualquer formato e áudio (MKV, HEVC, Dolby, DTS),
// liga só legendas em português (as que combinam com o filme), começa de onde parou e devolve o progresso ao site.
import Cocoa
import VLCKit

/** ajudante em Objective-C (mac/shim/trycatch.m): fotografia do VLC que devolve um código em vez de lançar a exceção "No video output" */
@_silgen_name("fp_try_snapshot")
private func fpTrySnapshot(_ player: AnyObject, _ path: NSString, _ w: UInt, _ h: UInt) -> Int32

/** Faixa com degradê preto transparente (igual ao Android: D9→80→00 em cima, 00→8C→E6 embaixo), sem barra cinza. Cliques fora dos botões passam para o vídeo. */
final class GradientBar: NSView {
    private let grad = CAGradientLayer()
    init(top: Bool) {
        super.init(frame: .zero)
        wantsLayer = true
        let a: [CGFloat] = top ? [0.85, 0.50, 0.0] : [0.0, 0.55, 0.90]
        grad.colors = a.map { NSColor(white: 0, alpha: $0).cgColor }
        grad.locations = [0, 0.5, 1]
        grad.startPoint = CGPoint(x: 0.5, y: 1)   // topo da vista
        grad.endPoint = CGPoint(x: 0.5, y: 0)
        layer?.addSublayer(grad)
    }
    required init?(coder: NSCoder) { fatalError("não usado") }
    override func layout() { super.layout(); grad.frame = bounds }
    override func hitTest(_ point: NSPoint) -> NSView? { let v = super.hitTest(point); return v === self ? nil : v }
}

/** Linha do tempo como a do Android: trilho branco 28%, parte tocada vermelha (E50914) e bolinha vermelha */
final class RedSliderCell: NSSliderCell {
    static let red = NSColor(srgbRed: 0xE5 / 255.0, green: 0x09 / 255.0, blue: 0x14 / 255.0, alpha: 1)
    override func drawBar(inside rect: NSRect, flipped: Bool) {
        let th = max(3, min(rect.height, (controlView?.bounds.height ?? 24) * 0.16))
        let r = NSRect(x: rect.minX, y: rect.midY - th / 2, width: rect.width, height: th)
        NSColor(white: 1, alpha: 0.28).setFill()
        NSBezierPath(roundedRect: r, xRadius: th / 2, yRadius: th / 2).fill()
        let kx = knobRect(flipped: flipped).midX
        let w = max(th, min(r.width, kx - r.minX))
        RedSliderCell.red.setFill()
        NSBezierPath(roundedRect: NSRect(x: r.minX, y: r.minY, width: w, height: th), xRadius: th / 2, yRadius: th / 2).fill()
    }
    override func drawKnob(_ knobRect: NSRect) {
        let d = min(knobRect.height * 0.62, knobRect.width)
        let r = NSRect(x: knobRect.midX - d / 2, y: knobRect.midY - d / 2, width: d, height: d)
        RedSliderCell.red.setFill()
        NSBezierPath(ovalIn: r).fill()
    }
    override var knobThickness: CGFloat { max(14, (controlView?.bounds.height ?? 24) * 0.62) }
}

/** Botão de vidro do player (como no Android): redondo só com ícone, ou cápsula com ícone e texto; borda branca fina e fundo preto translúcido */
final class GlassButton: NSButton {
    var circle = false
    var symbolName: String?
    var labelText = ""
    var iconPt: CGFloat = 18
    var fontPt: CGFloat = 15
    private var hovered = false
    private var area: NSTrackingArea?
    override init(frame: NSRect) { super.init(frame: frame); setup() }
    required init?(coder: NSCoder) { super.init(coder: coder); setup() }
    private func setup() {
        isBordered = false
        bezelStyle = .regularSquare
        setButtonType(.momentaryChange)
        wantsLayer = true
        layer?.borderWidth = 1
        imageScaling = .scaleNone
        imageHugsTitle = true
        alignment = .center
        refusesFirstResponder = true
        setContentHuggingPriority(.required, for: .horizontal)
        setContentCompressionResistancePriority(.required, for: .horizontal)
        refresh()
    }
    func set(symbol: String?, label: String = "") { symbolName = symbol; labelText = Textos.t(label); refresh() }
    func refresh() {
        // estilo «Limpo» (escolhido): sem caixas. Ícones brancos com sombra; os com nome têm o nome por baixo, cinzento, e ficam brancos com o rato
        // por cima; os redondos ganham um disco branco leve com o rato por cima.
        let fg: NSColor = circle || hovered ? .white : NSColor(white: 1, alpha: 0.72)
        layer?.backgroundColor = circle && hovered ? NSColor(white: 1, alpha: 0.18).cgColor : NSColor.clear.cgColor
        layer?.borderColor = NSColor.clear.cgColor
        layer?.shadowColor = NSColor.black.cgColor
        layer?.shadowOpacity = 0.6
        layer?.shadowRadius = 4
        layer?.shadowOffset = CGSize(width: 0, height: -1)
        contentTintColor = fg
        image = nil
        if #available(macOS 11.0, *), let n = symbolName,
           let img = NSImage(systemSymbolName: n, accessibilityDescription: labelText.isEmpty ? nil : labelText) {
            image = img.withSymbolConfiguration(NSImage.SymbolConfiguration(pointSize: iconPt, weight: .semibold))
        }
        imagePosition = labelText.isEmpty ? .imageOnly : (image == nil ? .noImage : .imageAbove)
        attributedTitle = NSAttributedString(string: labelText,
                                             attributes: [.foregroundColor: fg, .font: NSFont.systemFont(ofSize: fontPt * 0.82, weight: .semibold)])
        invalidateIntrinsicContentSize()
    }
    override var intrinsicContentSize: NSSize {
        let s = super.intrinsicContentSize
        return circle ? s : NSSize(width: max(s.width + fontPt, fontPt * 5), height: s.height)
    }
    override func layout() { super.layout(); layer?.cornerRadius = bounds.height / 2 }
    override var alignmentRectInsets: NSEdgeInsets { NSEdgeInsetsZero }   // sem margens do botão do sistema: a altura pedida é a altura desenhada (círculo de verdade)
    override func updateTrackingAreas() {
        super.updateTrackingAreas()
        if let a = area { removeTrackingArea(a) }
        let t = NSTrackingArea(rect: .zero, options: [.mouseEnteredAndExited, .activeAlways, .inVisibleRect], owner: self, userInfo: nil)
        addTrackingArea(t); area = t
    }
    override func mouseEntered(with event: NSEvent) { hovered = true; refresh() }
    override func mouseExited(with event: NSEvent) { hovered = false; refresh() }
}

/** Vista principal do player: recebe teclado e mouse */
final class PlayerRootView: NSView {
    var onKey: ((NSEvent) -> Bool)?
    var onMouseMove: (() -> Void)?
    var onDoubleClick: (() -> Void)?
    private var tracking: NSTrackingArea?

    override var acceptsFirstResponder: Bool { true }
    override func keyDown(with event: NSEvent) { if onKey?(event) != true { super.keyDown(with: event) } }
    override func mouseMoved(with event: NSEvent) { onMouseMove?() }
    override func mouseDown(with event: NSEvent) {
        onMouseMove?()
        if event.clickCount == 2 { onDoubleClick?() }
    }
    override func updateTrackingAreas() {
        super.updateTrackingAreas()
        if let t = tracking { removeTrackingArea(t) }
        let t = NSTrackingArea(rect: bounds, options: [.mouseMoved, .activeAlways, .inVisibleRect], owner: self, userInfo: nil)
        addTrackingArea(t)
        tracking = t
    }
}

final class PlayerWindowController: NSWindowController, NSWindowDelegate {
    var onFinish: ((Int64, Int64, Bool) -> Void)?
    /** progresso periódico (tempo, duração), a cada ~5 s, como o reportSession do Android */
    var onProgress: ((Int64, Int64) -> Void)?

    private var url: URL
    private var subtitleURLs: [URL]
    private let metaType: String
    private let metaId: String
    private let startMs: Int64
    private var openedAtMs: Int64 = 0   // onde o motor abriu o filme (0 = do início)

    // o tamanho das legendas só vale se for passado aqui (opção da biblioteca), ver SubStyle
    // FP_VLC_OPTS (só no teste automático, ex.: --vout=dummy no GitHub, que não tem placa gráfica)
    private let player = VLCMediaPlayer(options: SubStyle.libraryOptions + PlayerWindowController.vlcQuietOptions + (ProcessInfo.processInfo.environment["FP_VLC_OPTS"] ?? "").split(separator: " ").map(String.init))
    /** A fotografia das barras (saveVideoSnapshot) fazia o VLC desenhar sozinho, em cima do vídeo, a miniatura da fotografia (canto superior esquerdo,
        ~25% da largura) e o texto com o caminho do ficheiro (OSD); a imagem ficava "suja" por muito tempo. O app desenha as próprias legendas e controles:
        sem miniatura, sem OSD e sem título do vídeo, o VLC não desenha nada por conta própria. */
    static let vlcQuietOptions = ["--no-snapshot-preview", "--no-osd", "--no-video-title-show"]
    private let videoView = VLCVideoView()
    private let root = NSView()
    private let overlay = PlayerRootView()
    private let controls = GradientBar(top: false)
    private let glassPanel = NSVisualEffectView()
    private let topBar = GradientBar(top: true)
    private let playButton = GlassButton()
    private let slider: NSSlider = { let s = NSSlider(); s.cell = RedSliderCell(); return s }()
    private let titleLabel = NSTextField(labelWithString: "")
    private let centerBox = NSStackView()
    private let optsRow = NSStackView()
    private var backBtn = GlassButton(), rwBtn = GlassButton(), ffBtn = GlassButton()
    private var optBtns: [GlassButton] = []
    private var uiK: CGFloat = 0
    private var uiC: [String: NSLayoutConstraint] = [:]
    private var playIconName = ""
    private let titleText: String
    private let timeLabel = NSTextField(labelWithString: "0:00")
    private let lengthLabel = NSTextField(labelWithString: "0:00")
    private let spinner = NSProgressIndicator()
    private let message = NSTextField(labelWithString: "")

    private var timer: Timer?
    private var hideAt = Date.distantFuture
    private var startedPlaying = false
    /** relógio (uptime, ms) do primeiro quadro: a origem dos tempos "desde o primeiro quadro" do motor de legendas; 0 = ainda não tocou */
    private var firstFrameUptimeMs = 0
    private var resumeDone = false
    /** continuar de onde parou, com confirmação e novas tentativas (ver ResumeGuard) */
    private var resume = ResumeGuard()
    private var ended = false
    private var finished = false
    private var userSeeking = false
    private var lastTime: Int64 = 0
    private var lastLength: Int64 = 0
    private var lastReport = Date.distantPast
    private var playingSince = Date.distantFuture
    // recuperação de quedas (PlayerRecovery.swift) e pausa de propósito
    private var watchdog = StallWatchdog()
    /** pausa pedida pelo utilizador (ou pelo painel de falas): o vigia não mexe e o ecrã pode adormecer */
    private var userPaused = false
    private var pausedOddSince: Date?
    private var rebuilding = false
    private var graceUntil = Date.distantPast
    private var openedAt = Date()
    private var openRetries = 0
    private var restoreSnap: TrackSnapshot? = nil
    private var stallSpinnerOn = false
    private struct TrackSnapshot { var audio: Int32; var sub: Int32 }

    // legendas baixadas (arquivos já em UTF-8) e as que já vinham no vídeo
    private var cands: [SubtitleSync.Cand] = []
    // língua das legendas do título: português (omissão) ou alemão. Lembrada por série/filme; as alemãs só se descarregam quando a língua passa a «de»
    private var subLang = TrackMemory.langPt
    private var langChoices = [TrackMemory.langPt, "en"]
    // o perfil em uso (vem com cada vídeo): id e línguas (nil = não pede)
    private var profileId: String { return flow.x.profileId }
    private var profileSub: String? { return TrackMemory.normSubLang(gfTestArg("--gf-test-sublang") ?? flow.x.subLang) }
    private var profileAudio: String? { return TrackMemory.normSubLang(flow.x.audioLang) }
    var flowProfile: (id: String, sub: String, audio: String) { return (flow.x.profileId, flow.x.subLang, flow.x.audioLang) }
    /// a chave do que se lembra, por perfil
    private func pk(_ k: String) -> String { return TrackMemory.scoped(profileId, k) }
    private var mainLang = TrackMemory.langPt       // a língua que o arranque descarregou
    private var subLangExplicit = false             // lembrada ou escolhida: o áudio alemão já não a muda
    private var subLangPrev: String? = nil          // o que estava guardado antes de a pessoa escolher agora (repõe-se se não houver alemãs)
    private var subLangJustSaved = false
    private var srAll: SubtitleSync.SearchResult? = nil
    private var otherCands: [String: [SubtitleSync.Cand]] = [:]
    /// as candidatas descarregadas de uma língua ("pt" = cands, como sempre)
    private func candsOf(_ lang: String) -> [SubtitleSync.Cand] { return lang == TrackMemory.langPt ? cands : (otherCands[lang] ?? []) }
    private var loadedLangs = Set<String>()
    private var extraLoading = false
    /// as inglesas dos addons (a fonte da tradução); nil = a procura ainda não acabou
    private var trEnglish: [SubtitleSync.Found]? = nil
    private var embeddedOtherId: Int? = nil   // a embutida da língua que não é o português
    private var audioLangDone = false
    private var addonInfo = ""   // AnalysisAddons.section: pt_disponiveis, candidatas PT e nota por addon (só nomes) para o relatório ANALISE
    private var subsDownloaded = false
    private var subsAttached = false
    private var addedSubs = 0
    private var embeddedSubs = Set<Int>()
    private var embeddedKnown = false
    private var embeddedCheckDone = false
    private var subLabels: [String] = []
    /** tempos das falas das referências (outros idiomas ou PT do hash), para a sincronização automática */
    private var refStartsAll: [[Int64]] = []
    private var autoRunning = false
    private var autoCtx = AutoCtx()
    /** geração da sincronização do botão: o resultado de uma geração antiga (desistida por tempo ou superada) é descartado */
    private var autoGen = 0
    private var autoStartedAt = Date.distantPast
    private var autoTicker: Timer?
    private var autoProgress = ""
    private var autoAttempts = 0
    /** o item "A sincronizar…" do menu de legendas aberto (atualizado a cada segundo) e o texto final da última tentativa */
    private var syncMenuItem: NSMenuItem?
    private var autoDoneText = ""
    private var menuLiveTimer: Timer?
    /** ajustes manuais feitos pelo usuário (botões, teclado, lista de falas): a sincronização só descarta o resultado se este número mudou durante a análise */
    private var userEdits = 0
    /** motivo da última falha, mostrado no painel do ajuste manual que abre sozinho */
    private var syncReason: String? = nil
    /** legenda embutida cujo texto foi lido: nome da faixa -> (legenda virtual desenhada pelo app, faixa do VLC dela) */
    private var embVirtual: [String: (SubtitleSync.Cand, Int)] = [:]
    private var syncPill: GlassButton?
    /** tempo máximo de um toque em Sincronizar (leitura da legenda embutida + áudio): passado isto a pessoa recebe a resposta e o ajuste manual */
    private static let autoBudgetS: Double = {
        if let v = ProcessInfo.processInfo.environment["FP_SYNC_BUDGET_SEC"], let n = Double(v), n > 0 { return n }   // só nos testes
        return 300.0
    }()
    /** sincronização pelo áudio (ver AudioSync/): corre fora da thread principal e só mexe no atraso da legenda */
    private var audioAuto: AudioSyncAuto?
    /** ajuste manual da legenda (ms; positivo = a legenda aparece mais tarde), lembrado por título */
    private var subDelayMs = 0
    private var srcHash: String? = nil
    private var srcName: String? = nil
    private var refTrusted = false
    private var diagHash = "…"
    private var diagEmb = ""
    /** última combinação vídeo+fonte+legenda para a qual o atraso foi carregado; "\0" = ainda nenhuma */
    private var lastSyncKey = "\u{0}"
    private var announcedKey = ""
    private var scaleMode = 0
    private var scaleButton: NSButton?
    private var lastScaleKey = ""
    // Estabilidade do recorte (a imagem deslocada vinha de mexer no vout vivo): o recorte só muda no toque do usuário, na troca de
    // tamanho (esperando 0,35 s sem mexer, como na animação da tela cheia), ao nascer o vout, na troca de resolução do vídeo e em UM ajuste das barras
    private var viewW = 0, viewH = 0
    private var sizeStamp = Date.distantPast
    private var resizeTimer: Timer?
    private var aspectCleared = false
    private var voutWasUp = false
    private var barRefineLeft = 1
    private var trackSize = CGSize.zero
    private var lastCropAt = Date.distantPast
    // legenda desenhada pelo app (SubOverlay.swift)
    private var overlayWin: NSWindow?
    private var overlayView: SubtitleOverlayView?
    private var overlayTimer: Timer?
    private var overlayCues: [Int: OverlayCues] = [:]   // por rank da candidata
    private var overlayLast: String? = nil
    private static let overlayTolEarlyMs: Int64 = 150
    private var lastCropSet: String? = nil
    private var bars = (t: 0.0, b: 0.0, l: 0.0, r: 0.0)
    private var barTimer: Timer?
    private var barTicks = 0
    private var barBusy = false
    // Troca para Preencher em um passo só: enquanto as barras gravadas no vídeo não foram medidas, a imagem fica como está (Normal) e as
    // amostras vêm em rajada; só então o recorte final é aplicado. Sem medida em 2,5 s, aplica como antes e a medida normal refina.
    private var barsMeasured = false
    private var fillPending = false
    private var fillGen = 0
    private var srcSize = CGSize.zero
    private var pixelAspect = 1.0
    private var cropRect: (x0: Double, y0: Double, x1: Double, y1: Double)? = nil   // recorte atual, em fração do quadro
    private var cropGen = 0
    private var snapWorld = 0   // 0 = ainda não se sabe, 1 = a fotografia é do quadro inteiro, 2 = só da parte recortada
    private var barSamplesGen = -1   // só mexe na barQueue
    private let barQueue = DispatchQueue(label: "frameplay.barras", qos: .utility)
    private var barSamples: [(rows: [Bool], cols: [Bool])] = []   // só mexe na barQueue
    private var tickN = 0
    // próximo episódio automático e fonte de reserva (PlayerFlow.swift / EpisodeFlow.swift)
    private let flow: PlayerFlow
    private let nextCard = NextUpCard(frame: .zero)
    /// «Saltar abertura» (IntroStore, achada ao preparar este episódio no anterior)
    private let skipIntroBtn = NSButton(title: Textos.t("Saltar abertura  ⏭"), target: nil, action: nil)
    private var introRange: (Int, Int)?
    private var skipMarks: (recap: (Int64, Int64)?, intro: (Int64, Int64)?) = (nil, nil)
    private var skipNow: (Int64, Int64)?
    /// onde começa o genérico deste vídeo (ms; 0 = não se sabe), para o Continuar a ver
    var knownCredits: Int64 { flow.creditsKnown }
    private var introLookAt = Date.distantPast
    private var introDone = false, recapDone = false
    private var countdown: Timer?
    private var countdownLeft: Double = 0
    private var countdownAt = Date()
    private var advancing = false
    private var switchingSource = false
    private var pendingNotice = ""
    /** o app abre o vídeo seguinte (outro episódio, outra fonte) ou a janela de fontes; (pedido, tempo, duração, terminou) */
    var onAdvance: ((FlowRequest, Int64, Int64, Bool) -> Void)?
    var flowTitle: String { titleText }

    // ---- 4K de verdade: o leitor sabe o tamanho real da imagem; se a fonte dizia 4K e tem menos de 2000 px de altura (e menos de 3000 de largura) avisa o site, que o guarda
    // no aparelho (nome do ficheiro normalizado, tamanho e altura; nunca endereços) e da próxima vez mostra a fonte como "não é 4K". Não mexe no vídeo.
    var onNot4k: ((String, Int) -> Void)?
    private var real4kDone = false, real4kTries = 0
    private func checkReal4k() {
        if real4kDone { return }
        let vs = lastCropSet == nil ? player.videoSize : srcSize   // sem recorte do Preencher, para não ler o quadro já recortado
        let w = Int(vs.width), h = Int(vs.height)
        if w <= 0 || h <= 0 {
            real4kTries += 1
            if real4kTries < 6 { DispatchQueue.main.asyncAfter(deadline: .now() + 1.0) { [weak self] in self?.checkReal4k() } }
            return
        }
        real4kDone = true
        let claimed = flow.x.srcClaim4k
        log("4K real: imagem \(w)x\(h)\(claimed ? ", a fonte dizia 4K" : "")")
        if claimed && SourceRes.isNot4k(width: w, height: h) && !flow.x.srcKey.isEmpty {
            log("4K real: não é 4K (\(h) px de altura): avisa o site")
            onNot4k?(flow.x.srcKey, h)
        }
    }
    var flowBases: [(name: String, base: String)] { flow.x.bases }
    var flowMetaBase: String { flow.x.metaBase }
    var flowSubBases: [(name: String, base: String)] { flow.x.subBases }
    var flowTraducao: Bool? { flow.x.traducao }
    private let noticeLabel = NSTextField(labelWithString: "")
    /** fonte de outra versão sem outra fonte para onde passar: o botão discreto "Outra fonte" por baixo do aviso (10 s) */
    private let otherSourceBtn = NSButton(title: Textos.t("Outra fonte"), target: nil, action: nil)
    private var otherSourceUntil = Date.distantPast
    // «Esta fonte está lenta» (SlowSource.swift)
    private var slowDet = SlowDetector()
    private let slowCard = NSView()
    private let slowTitle = NSTextField(labelWithString: Textos.t(SlowSource.titleWarn))
    private let slowSwapBtn = NSButton(title: Textos.t(SlowSource.btnLighter), target: nil, action: nil)
    private let slowKeepBtn = NSButton(title: Textos.t(SlowSource.btnKeep), target: nil, action: nil)
    private var slowUntil = Date.distantPast
    private var slowReq: FlowRequest?
    private var slowChoice: SlowSource.Choice?
    private var slowGraceUntil = Date.distantPast
    private var slowShownFlag = false, slowSwapped = false
    private var statusGate = StatusLogGate()
    private var lastListsKey = ""
    // download medido (VLCMedia.statistics.readBytes): total e só durante as paragens, para a linha «rede:»
    private var dlLastBytes: Int64 = -1, dlLastAt = 0.0, dlTotalBytes: Int64 = 0, dlTotalSecs = 0.0, dlStallBytes: Int64 = 0, dlStallSecs = 0.0, dlStuckTicks = 0
    /** a nota breve "Legendas acertadas" (canto superior direito): só aparece quando o motor mexeu na legenda, ~2,5 s; nunca há indicador durante a análise */
    private let tuneLabel = NSTextField(labelWithString: "")
    private var tuneUntil = Date.distantPast
    private var noticeUntil = Date.distantPast
    private var syncPanel: NSView?
    private var syncRows: [[SyncButton]] = []
    private var syncFocus = (0, 0)
    private var syncValue: NSTextField?
    private var enterStart = Date.distantPast
    private var enterLast = Date.distantPast
    private var speechPanel: NSView?
    private var speechTable: NSTableView?
    var speechCues: [SubtitleAlign.Cue] = []
    private var speechNow: Int64 = 0
    private var speechWasPlaying = false
    private var attached: [SubtitleSync.Cand] = []
    private var userPickedSub = false
    private var embeddedPtId: Int? = nil
    /** diagnóstico mostrado no topo do menu de legendas */
    private var diagId = "A procurar legendas…"
    private var diagRef = ""

    init(url: URL, subtitles: [URL], type: String, id: String, startMs: Int64, title: String = "", flow extras: FlowExtras? = nil) {
        self.url = url
        self.flow = PlayerFlow(extras: extras ?? FlowExtras(), type: type, videoId: id, url: url.absoluteString)
        self.pendingNotice = extras?.notice ?? ""
        self.subtitleURLs = subtitles
        self.metaType = type
        self.metaId = id
        self.startMs = startMs
        self.titleText = title.trimmingCharacters(in: .whitespacesAndNewlines)
        let screen = NSScreen.main?.visibleFrame ?? NSRect(x: 0, y: 0, width: 1440, height: 900)
        let w = NSWindow(contentRect: screen, styleMask: [.titled, .closable, .miniaturizable, .resizable, .fullSizeContentView],
                         backing: .buffered, defer: false)
        w.title = title.isEmpty ? "FramePlay" : title
        w.titlebarAppearsTransparent = true
        w.titleVisibility = .hidden
        w.backgroundColor = .black
        w.collectionBehavior = [.fullScreenPrimary]
        w.minSize = NSSize(width: 820, height: 460) // abaixo disso a linha de botões espremia a linha do tempo (29 px a 700 px de janela)
        w.isReleasedWhenClosed = false
        super.init(window: w)
        w.delegate = self
        buildUI()
        initSubLang()   // língua das legendas lembrada para este título (omissão: português); tem de ser antes da pesquisa
        loadSubtitles()
        start()
    }

    required init?(coder: NSCoder) { fatalError("não usado") }

    // ---------- interface ----------
    private func buildUI() {
        guard let w = window else { return }
        root.wantsLayer = true
        root.layer?.backgroundColor = NSColor.black.cgColor
        w.contentView = root

        videoView.translatesAutoresizingMaskIntoConstraints = false
        videoView.fillScreen = false
        videoView.backColor = .black   // fundo do desenho do VLC sempre preto (propriedade da vista, não mexe na hierarquia)
        root.addSubview(videoView)

        spinner.style = .spinning
        spinner.controlSize = .large
        spinner.translatesAutoresizingMaskIntoConstraints = false
        spinner.appearance = NSAppearance(named: .darkAqua)
        spinner.startAnimation(nil)
        root.addSubview(spinner)

        message.textColor = .white
        message.font = .boldSystemFont(ofSize: 17)
        message.alignment = .center
        message.isHidden = true
        message.translatesAutoresizingMaskIntoConstraints = false
        root.addSubview(message)

        noticeLabel.textColor = .white
        noticeLabel.font = .boldSystemFont(ofSize: 15)
        noticeLabel.alignment = .center
        noticeLabel.drawsBackground = true
        noticeLabel.backgroundColor = NSColor(white: 0, alpha: 0.7)
        noticeLabel.isHidden = true
        noticeLabel.translatesAutoresizingMaskIntoConstraints = false
        root.addSubview(noticeLabel)

        otherSourceBtn.bezelStyle = .rounded
        otherSourceBtn.isBordered = false
        otherSourceBtn.wantsLayer = true
        otherSourceBtn.layer?.cornerRadius = 9
        otherSourceBtn.layer?.backgroundColor = NSColor(white: 1, alpha: 0.22).cgColor
        otherSourceBtn.font = .systemFont(ofSize: 13, weight: .semibold)
        otherSourceBtn.contentTintColor = .white
        otherSourceBtn.focusRingType = .none
        otherSourceBtn.target = self
        otherSourceBtn.action = #selector(otherSourceTapped)
        otherSourceBtn.isHidden = true
        otherSourceBtn.translatesAutoresizingMaskIntoConstraints = false
        root.addSubview(otherSourceBtn)
        slowCard.wantsLayer = true
        slowCard.layer?.cornerRadius = 12
        slowCard.layer?.backgroundColor = NSColor(white: 0, alpha: 0.7).cgColor
        slowCard.isHidden = true
        slowCard.translatesAutoresizingMaskIntoConstraints = false
        slowTitle.textColor = .white
        slowTitle.font = .boldSystemFont(ofSize: 15)
        slowTitle.alignment = .center
        slowTitle.translatesAutoresizingMaskIntoConstraints = false
        for (b, act) in [(slowSwapBtn, #selector(slowSwapTapped)), (slowKeepBtn, #selector(slowKeepTapped))] {
            b.bezelStyle = .rounded
            b.isBordered = false
            b.wantsLayer = true
            b.layer?.cornerRadius = 9
            b.layer?.backgroundColor = NSColor(white: 1, alpha: 0.22).cgColor
            b.font = .systemFont(ofSize: 13, weight: .semibold)
            b.contentTintColor = .white
            b.focusRingType = .none
            b.target = self
            b.action = act
            b.translatesAutoresizingMaskIntoConstraints = false
        }
        slowCard.addSubview(slowTitle)
        slowCard.addSubview(slowSwapBtn)
        slowCard.addSubview(slowKeepBtn)
        root.addSubview(slowCard)

        tuneLabel.stringValue = Textos.t("  Legendas acertadas  ")
        tuneLabel.textColor = NSColor(white: 1, alpha: 0.75)
        tuneLabel.font = .systemFont(ofSize: 12, weight: .medium)
        tuneLabel.alignment = .center
        tuneLabel.drawsBackground = true
        tuneLabel.backgroundColor = NSColor(white: 0, alpha: 0.38)
        tuneLabel.wantsLayer = true
        tuneLabel.layer?.cornerRadius = 8
        tuneLabel.isHidden = true
        tuneLabel.translatesAutoresizingMaskIntoConstraints = false
        root.addSubview(tuneLabel)

        // camada transparente por cima do vídeo: recebe cliques, movimento do mouse e teclado
        overlay.translatesAutoresizingMaskIntoConstraints = false
        root.addSubview(overlay)

        // Controles como no player do Android/TV: degradê transparente (sem barras cinza), voltar + título em cima, voltar/pausa/avançar 10 s no centro,
        // linha do tempo vermelha e opções (Legendas, Áudio, Tela) embaixo. Tudo em função do tamanho da janela (uiK), ver applyUiScale
        topBar.translatesAutoresizingMaskIntoConstraints = false
        centerBox.translatesAutoresizingMaskIntoConstraints = false
        controls.translatesAutoresizingMaskIntoConstraints = false
        root.addSubview(centerBox)
        root.addSubview(topBar)
        root.addSubview(controls)
        nextCard.translatesAutoresizingMaskIntoConstraints = false
        root.addSubview(nextCard)
        NSLayoutConstraint.activate([
            nextCard.trailingAnchor.constraint(equalTo: root.trailingAnchor, constant: -40),
            nextCard.bottomAnchor.constraint(equalTo: root.bottomAnchor, constant: -170)
        ])
        nextCard.onWatchNow = { [weak self] in self?.flowWatchNow() }
        skipIntroBtn.bezelStyle = .rounded
        skipIntroBtn.isBordered = false
        skipIntroBtn.wantsLayer = true
        skipIntroBtn.layer?.cornerRadius = 10
        skipIntroBtn.layer?.backgroundColor = NSColor(calibratedWhite: 0.08, alpha: 0.92).cgColor
        skipIntroBtn.layer?.borderWidth = 1
        skipIntroBtn.layer?.borderColor = NSColor(white: 1, alpha: 0.4).cgColor
        skipIntroBtn.font = .systemFont(ofSize: 15, weight: .semibold)
        skipIntroBtn.contentTintColor = .white
        skipIntroBtn.focusRingType = .none
        skipIntroBtn.target = self; skipIntroBtn.action = #selector(skipIntroTapped)
        skipIntroBtn.isHidden = true
        skipIntroBtn.translatesAutoresizingMaskIntoConstraints = false
        root.addSubview(skipIntroBtn)
        NSLayoutConstraint.activate([
            skipIntroBtn.trailingAnchor.constraint(equalTo: root.trailingAnchor, constant: -40),
            skipIntroBtn.bottomAnchor.constraint(equalTo: root.bottomAnchor, constant: -170),
            skipIntroBtn.heightAnchor.constraint(equalToConstant: 42),
            skipIntroBtn.widthAnchor.constraint(equalToConstant: 190)
        ])
        nextCard.onCancel = { [weak self] in self?.flowCancel() }

        func glass(_ sym: String, _ label: String, _ circle: Bool, _ action: Selector) -> GlassButton {
            let g = GlassButton()
            g.circle = circle
            g.target = self
            g.action = action
            g.translatesAutoresizingMaskIntoConstraints = false
            g.set(symbol: sym, label: label)
            return g
        }
        let back = glass("arrow.left", "", true, #selector(closePlayer))
        back.setAccessibilityLabel(Textos.t("Voltar"))
        backBtn = back
        topBar.addSubview(back)
        titleLabel.stringValue = titleText
        titleLabel.textColor = .white
        titleLabel.lineBreakMode = .byTruncatingTail
        titleLabel.maximumNumberOfLines = 1
        titleLabel.translatesAutoresizingMaskIntoConstraints = false
        titleLabel.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
        topBar.addSubview(titleLabel)

        playButton.circle = true
        playButton.target = self
        playButton.action = #selector(togglePlay)
        playButton.translatesAutoresizingMaskIntoConstraints = false
        playButton.set(symbol: "pause.fill")
        let rw = glass("gobackward.10", "", true, #selector(rewind))
        let ff = glass("goforward.10", "", true, #selector(forward))
        rwBtn = rw
        ffBtn = ff
        centerBox.orientation = .horizontal
        centerBox.alignment = .centerY
        centerBox.addArrangedSubview(rw)
        centerBox.addArrangedSubview(playButton)
        centerBox.addArrangedSubview(ff)

        for l in [timeLabel, lengthLabel] {
            l.textColor = .white
            l.translatesAutoresizingMaskIntoConstraints = false
        }
        slider.minValue = 0
        slider.maxValue = 1000
        slider.target = self
        slider.action = #selector(sliderMoved)
        slider.isContinuous = false
        slider.translatesAutoresizingMaskIntoConstraints = false
        slider.setContentHuggingPriority(.defaultLow, for: .horizontal)
        // estilo «Vidro»: tempos, linha e opções num painel escuro translúcido (desfoca o que está por trás) de cantos redondos
        glassPanel.material = .hudWindow
        glassPanel.blendingMode = .withinWindow
        glassPanel.state = .active
        glassPanel.appearance = NSAppearance(named: .darkAqua)
        glassPanel.wantsLayer = true
        glassPanel.layer?.cornerRadius = 16
        glassPanel.layer?.masksToBounds = true
        glassPanel.layer?.borderWidth = 1
        glassPanel.layer?.borderColor = NSColor(white: 1, alpha: 0.10).cgColor
        glassPanel.translatesAutoresizingMaskIntoConstraints = false
        glassPanel.isHidden = true   // estilo «Limpo»: sem painel
        controls.addSubview(glassPanel)
        controls.addSubview(timeLabel)
        controls.addSubview(slider)
        controls.addSubview(lengthLabel)

        let syncB = glass("arrow.triangle.2.circlepath", "Sincronizar", false, #selector(autoSyncPicked))   // igual ao Android; a mesma ação de "Sincronizar automaticamente" do menu de legendas
        let subs = glass("captions.bubble", "Legendas", false, #selector(chooseSubtitles))
        let audio = glass("speaker.wave.2.fill", "Áudio", false, #selector(chooseAudio))
        let scale = glass("aspectratio", "Ecrã: Normal", false, #selector(toggleScale(_:)))
        let fs = glass("arrow.up.left.and.arrow.down.right", "Ecrã inteiro", false, #selector(toggleFullScreen))
        scaleButton = scale
        optBtns = [syncB, subs, audio, scale, fs]
        syncPill = syncB
        optsRow.orientation = .horizontal
        optsRow.alignment = .centerY
        optsRow.translatesAutoresizingMaskIntoConstraints = false
        for b in optBtns { optsRow.addArrangedSubview(b) }
        controls.addSubview(optsRow)

        func c(_ k: String, _ x: NSLayoutConstraint) -> NSLayoutConstraint { uiC[k] = x; return x }
        var all: [NSLayoutConstraint] = [
            videoView.leadingAnchor.constraint(equalTo: root.leadingAnchor),
            videoView.trailingAnchor.constraint(equalTo: root.trailingAnchor),
            videoView.topAnchor.constraint(equalTo: root.topAnchor),
            videoView.bottomAnchor.constraint(equalTo: root.bottomAnchor),
            overlay.leadingAnchor.constraint(equalTo: root.leadingAnchor),
            overlay.trailingAnchor.constraint(equalTo: root.trailingAnchor),
            overlay.topAnchor.constraint(equalTo: root.topAnchor),
            overlay.bottomAnchor.constraint(equalTo: root.bottomAnchor),
            spinner.centerXAnchor.constraint(equalTo: root.centerXAnchor),
            spinner.centerYAnchor.constraint(equalTo: root.centerYAnchor),
            message.centerXAnchor.constraint(equalTo: root.centerXAnchor),
            message.centerYAnchor.constraint(equalTo: root.centerYAnchor),
            message.widthAnchor.constraint(lessThanOrEqualTo: root.widthAnchor, constant: -80),
            noticeLabel.centerXAnchor.constraint(equalTo: root.centerXAnchor),
            noticeLabel.topAnchor.constraint(equalTo: root.topAnchor, constant: 84),
            noticeLabel.widthAnchor.constraint(lessThanOrEqualTo: root.widthAnchor, constant: -80),
            otherSourceBtn.centerXAnchor.constraint(equalTo: root.centerXAnchor),
            otherSourceBtn.topAnchor.constraint(equalTo: noticeLabel.bottomAnchor, constant: 8),
            otherSourceBtn.widthAnchor.constraint(equalToConstant: 130),
            otherSourceBtn.heightAnchor.constraint(equalToConstant: 30),
            slowCard.centerXAnchor.constraint(equalTo: root.centerXAnchor),
            slowCard.topAnchor.constraint(equalTo: root.topAnchor, constant: 130),
            slowCard.widthAnchor.constraint(equalToConstant: 380),
            slowCard.heightAnchor.constraint(equalToConstant: 96),
            slowTitle.topAnchor.constraint(equalTo: slowCard.topAnchor, constant: 12),
            slowTitle.centerXAnchor.constraint(equalTo: slowCard.centerXAnchor),
            slowSwapBtn.leadingAnchor.constraint(equalTo: slowCard.leadingAnchor, constant: 14),
            slowSwapBtn.bottomAnchor.constraint(equalTo: slowCard.bottomAnchor, constant: -14),
            slowSwapBtn.widthAnchor.constraint(equalToConstant: 210),
            slowSwapBtn.heightAnchor.constraint(equalToConstant: 32),
            slowKeepBtn.trailingAnchor.constraint(equalTo: slowCard.trailingAnchor, constant: -14),
            slowKeepBtn.bottomAnchor.constraint(equalTo: slowCard.bottomAnchor, constant: -14),
            slowKeepBtn.widthAnchor.constraint(equalToConstant: 120),
            slowKeepBtn.heightAnchor.constraint(equalToConstant: 32),
            tuneLabel.trailingAnchor.constraint(equalTo: root.trailingAnchor, constant: -28),
            tuneLabel.topAnchor.constraint(equalTo: root.topAnchor, constant: 54),

            topBar.leadingAnchor.constraint(equalTo: root.leadingAnchor),
            topBar.trailingAnchor.constraint(equalTo: root.trailingAnchor),
            topBar.topAnchor.constraint(equalTo: root.topAnchor),
            c("topH", topBar.heightAnchor.constraint(equalToConstant: 120)),
            c("backLead", back.leadingAnchor.constraint(equalTo: topBar.leadingAnchor, constant: 28)),
            c("backTop", back.topAnchor.constraint(equalTo: topBar.topAnchor, constant: 18)),
            c("backW", back.widthAnchor.constraint(equalToConstant: 46)),
            c("backH", back.heightAnchor.constraint(equalToConstant: 46)),
            c("titleLead", titleLabel.leadingAnchor.constraint(equalTo: back.trailingAnchor, constant: 16)),
            titleLabel.centerYAnchor.constraint(equalTo: back.centerYAnchor),
            c("titleTrail", titleLabel.trailingAnchor.constraint(lessThanOrEqualTo: topBar.trailingAnchor, constant: -28)),

            centerBox.centerXAnchor.constraint(equalTo: root.centerXAnchor),
            centerBox.centerYAnchor.constraint(equalTo: root.centerYAnchor),
            c("rwW", rw.widthAnchor.constraint(equalToConstant: 60)), c("rwH", rw.heightAnchor.constraint(equalToConstant: 60)),
            c("ffW", ff.widthAnchor.constraint(equalToConstant: 60)), c("ffH", ff.heightAnchor.constraint(equalToConstant: 60)),
            c("playW", playButton.widthAnchor.constraint(equalToConstant: 84)), c("playH", playButton.heightAnchor.constraint(equalToConstant: 84)),

            controls.leadingAnchor.constraint(equalTo: root.leadingAnchor),
            controls.trailingAnchor.constraint(equalTo: root.trailingAnchor),
            controls.bottomAnchor.constraint(equalTo: root.bottomAnchor),
            c("ctlH", controls.heightAnchor.constraint(equalToConstant: 150)),
            c("seekLead", timeLabel.leadingAnchor.constraint(equalTo: controls.leadingAnchor, constant: 28)),
            c("seekTrail", lengthLabel.trailingAnchor.constraint(equalTo: controls.trailingAnchor, constant: -28)),
            c("timeW", timeLabel.widthAnchor.constraint(equalToConstant: 48)),
            c("lenW", lengthLabel.widthAnchor.constraint(equalToConstant: 48)),
            c("seekSp1", slider.leadingAnchor.constraint(equalTo: timeLabel.trailingAnchor, constant: 14)),
            c("seekSp2", lengthLabel.leadingAnchor.constraint(equalTo: slider.trailingAnchor, constant: 14)),
            c("seekH", slider.heightAnchor.constraint(equalToConstant: 30)),
            c("seekGap", slider.bottomAnchor.constraint(equalTo: optsRow.topAnchor, constant: -6)),
            timeLabel.centerYAnchor.constraint(equalTo: slider.centerYAnchor),
            lengthLabel.centerYAnchor.constraint(equalTo: slider.centerYAnchor),
            c("optsTrail", optsRow.centerXAnchor.constraint(equalTo: controls.centerXAnchor)),   // estilo «Limpo»: opções ao centro
            c("optsBottom", optsRow.bottomAnchor.constraint(equalTo: controls.bottomAnchor, constant: -22)),
            c("glassLead", glassPanel.leadingAnchor.constraint(equalTo: controls.leadingAnchor, constant: 14)),
            c("glassTrail", glassPanel.trailingAnchor.constraint(equalTo: controls.trailingAnchor, constant: -14)),
            c("glassBottom", glassPanel.bottomAnchor.constraint(equalTo: controls.bottomAnchor, constant: -10)),
            c("glassTop", glassPanel.topAnchor.constraint(equalTo: slider.topAnchor, constant: -8)),
            c("optsH", optsRow.heightAnchor.constraint(equalToConstant: 58)),
        ]
        for b in optBtns { all.append(b.heightAnchor.constraint(equalTo: optsRow.heightAnchor)) }
        NSLayoutConstraint.activate(all)
        applyUiScale()

        overlay.onMouseMove = { [weak self] in self?.showControls() }
        overlay.onDoubleClick = { [weak self] in self?.toggleFullScreen() }
        overlay.onKey = { [weak self] e in self?.handleKey(e) ?? false }
        w.makeFirstResponder(overlay)
        w.acceptsMouseMovedEvents = true
    }

    /** tamanhos de toda a barra em função da janela (referência: MacBook Air 13" em tela cheia, 1470x956 pontos): nada em pixels fixos */
    private func applyUiScale(shrink: CGFloat = 1) {
        let w = root.bounds.width, h = root.bounds.height
        guard w > 0, h > 0 else { return }
        let k = max(0.55, min(1.7, min(w / 1470, h / 956)))
        let kb = k * 1.4 * shrink   // botões das opções e do centro: ~1,5x os do Android em relação à janela
        if abs(k - uiK) < 0.01 && shrink == 1 { return }
        uiK = k
        func set(_ key: String, _ v: CGFloat) { uiC[key]?.constant = (v * k).rounded() }
        set("topH", 120); set("backLead", 28); set("backTop", 18); set("backW", 46); set("backH", 46); set("titleLead", 16)
        func setB(_ key: String, _ v: CGFloat) { uiC[key]?.constant = (v * kb).rounded() }
        setB("rwW", 60); setB("rwH", 60); setB("ffW", 60); setB("ffH", 60); setB("playW", 84); setB("playH", 84); setB("optsH", 58)
        uiC["ctlH"]?.constant = (42 * kb + 80 * k).rounded()
        set("seekLead", 28); set("seekH", 34); set("seekGap", 6)
        set("timeW", 64); set("lenW", 64); set("seekSp1", 14); set("seekSp2", 14)
        uiC["seekTrail"]?.constant = -(28 * k).rounded()
        uiC["titleTrail"]?.constant = -(28 * k).rounded()
        uiC["optsBottom"]?.constant = -(22 * k).rounded()
        set("glassLead", 14); set("glassTop", -8)
        uiC["glassTrail"]?.constant = -(14 * k).rounded()
        uiC["glassBottom"]?.constant = -(10 * k).rounded()
        glassPanel.layer?.cornerRadius = (16 * k).rounded()
        centerBox.spacing = (28 * kb).rounded()
        optsRow.spacing = (40 * kb).rounded()
        for g in [backBtn, rwBtn, ffBtn, playButton] { g.iconPt = ((g === playButton ? 34 * kb : (g === backBtn ? 20 * k : 26 * kb))).rounded(); g.refresh() }
        for g in optBtns { g.iconPt = (24 * kb).rounded(); g.fontPt = (15 * kb).rounded(); g.refresh() }
        titleLabel.font = .systemFont(ofSize: (21 * k).rounded(), weight: .semibold)
        for l in [timeLabel, lengthLabel] { l.font = .monospacedDigitSystemFont(ofSize: (16 * k).rounded(), weight: .medium) }
        timeLabel.alignment = .left
        lengthLabel.alignment = .right
        timeLabel.textColor = .white
        lengthLabel.textColor = NSColor(white: 1, alpha: 0.85)
        // janela estreita: se a linha de opções não cabe, encolhe só os botões (nunca corta)
        if shrink == 1 {
            let avail = w - 56 * k
            let fit = optsRow.fittingSize.width
            if fit > avail && fit > 0 { uiK = 0; applyUiScale(shrink: max(0.5, avail / fit)); return }
        }
        root.needsLayout = true
        log("interface: escala \(String(format: "%.2f", k)) janela=\(Int(w))x\(Int(h)) título=\"\(titleText)\"")
    }

    private func setPlayIcon(_ playing: Bool) {
        let n = playing ? "pause.fill" : "play.fill"
        if n != playIconName { playIconName = n; playButton.set(symbol: n) }
    }

    /** controles, título e botões do centro aparecem e somem juntos */
    private func setChrome(alpha: CGFloat, animated: Bool, duration: Double) {
        if !animated { controls.alphaValue = alpha; topBar.alphaValue = alpha; centerBox.alphaValue = alpha; return }
        NSAnimationContext.runAnimationGroup { ctx in
            ctx.duration = duration
            controls.animator().alphaValue = alpha
            topBar.animator().alphaValue = alpha
            centerBox.animator().alphaValue = alpha
        }
    }

    private func button(_ title: String, _ action: Selector) -> NSButton {
        let b = NSButton(title: Textos.t(title), target: self, action: action)
        styleButton(b, action)
        return b
    }

    private func styleButton(_ b: NSButton, _ action: Selector) {
        b.target = self
        b.action = action
        b.bezelStyle = .rounded
        b.isBordered = false
        b.wantsLayer = true
        b.layer?.cornerRadius = 10
        b.layer?.backgroundColor = NSColor(white: 1, alpha: 0.12).cgColor
        b.contentTintColor = .white
        b.attributedTitle = NSAttributedString(string: "  \(b.title)  ", attributes: [
            .foregroundColor: NSColor.white, .font: b.font ?? NSFont.boldSystemFont(ofSize: 13)])
        b.setContentHuggingPriority(.required, for: .horizontal)
        b.refusesFirstResponder = true
    }

    private func pill(_ title: String, _ action: Selector) -> NSButton {
        let b = button(title, action)
        b.font = .boldSystemFont(ofSize: 14)
        b.translatesAutoresizingMaskIntoConstraints = false
        return b
    }

    // ---------- reprodução ----------
    /** o VLCMedia do filme; startMs > 0 abre já nessa posição (usado ao refazer a ligação depois de uma queda) */
    private func makeMedia(startMs: Int64 = 0) -> VLCMedia {
        let media = VLCMedia(url: LinkCache.known(url) ?? url)
        // 4K / débito alto enche mais à frente (ver BufferPlan); FP_NET_CACHE só para a prova
        let high = BufferPlan.isHigh(height: Int(player.videoSize.height), claims4k: flow.x.srcClaim4k || SourceRes.claims4k(flow.cur.name, flow.cur.title, flow.cur.filename), sizeBytes: flow.cur.size, durationMs: Int64(player.media?.length.intValue ?? 0))
        bufferMs = BufferPlan.netCacheMs(high: high, env: ProcessInfo.processInfo.environment["FP_NET_CACHE"])
        media.addOption(":network-caching=" + String(bufferMs))
        let prefetch = BufferPlan.prefetchKB(high: high, env: ProcessInfo.processInfo.environment["FP_PREFETCH_KB"])
        media.addOption(":prefetch-buffer-size=" + String(prefetch))
        log("buffer_ms=\(bufferMs) prefetch_mb=\(prefetch / 1024) (\(high ? "4K ou débito alto" : "normal"))")
        if PlayerWindowController.fastSeek { media.addOption(":input-fast-seek") }
        media.addOption(":http-reconnect")
        media.addOption(":sub-language=pob,por,pt")
        if startMs > 0 { media.addOption(":start-time=" + String(format: "%.3f", Double(startMs) / 1000.0)) }
        return media
    }

    private func start() {
        PowerGuard.shared.onLog = { [weak self] in self?.log($0) }
        player.drawable = videoView
        openedAt = Date()
        // FP_TEST_START_SEC só existe nos testes: abre o filme já numa zona com muita fala (os primeiros minutos do filme de prova são genérico, quase sem diálogo)
        let testStart = Int64(Double(ProcessInfo.processInfo.environment["FP_TEST_START_SEC"] ?? "") ?? 0) * 1000
        // a retomar: abre já no ponto em vez de abrir do início e só depois saltar (o ResumeGuard confirma e, se o VLC não respeitou, salta)
        let saved = savedPosition()
        openedAtMs = testStart > 0 ? testStart : (saved > 30000 ? saved : 0)
        player.media = makeMedia(startMs: openedAtMs)
        log("arranque: play()")
        player.play()
        showControls()
        timer = Timer.scheduledTimer(withTimeInterval: 0.4, repeats: true) { [weak self] _ in self?.tick() }
        startAudioSync()
    }

    // ---------- sincronização pelo áudio ----------
    private func startAudioSync() {
        let host = AudioSyncHost(
            playing: { [weak self] in guard let s = self else { return false }; return s.startedPlaying && s.player.isPlaying },
            buffering: { [weak self] in
                guard let s = self else { return false }
                return s.player.state == .buffering || s.testFakeBuffering()
            },
            firstFrameMs: { [weak self] in self?.firstFrameUptimeMs ?? 0 },
            userPaused: { [weak self] in self?.userPaused ?? false },
            trustedActive: { [weak self] in
                guard let s = self else { return false }
                return s.candForTrack(Int(s.player.currentVideoSubTitleIndex))?.hashMatch ?? false
            },
            wantsAudio: { [weak self] in
                guard let s = self else { return false }
                if s.subsDownloaded && s.cands.isEmpty { return false }
                return !s.subtitleURLs.isEmpty || !s.metaId.isEmpty
            },
            timeMs: { [weak self] in Int(self?.player.time.intValue ?? 0) },
            durationMs: { [weak self] in Int(self?.player.media?.length.intValue ?? 0) },
            url: { [weak self] in self?.url ?? URL(fileURLWithPath: "/") },
            activeCand: { [weak self] in
                guard let s = self else { return nil }
                let c = s.candForTrack(Int(s.player.currentVideoSubTitleIndex))
                return c != nil && c === s.trCand && s.trPartial ? nil : c   // com a tradução a meio não se analisa: espera pelo texto completo
            },
            delayKey: { [weak self] in
                guard let s = self else { return nil }
                return s.delayKeyFor(Int(s.player.currentVideoSubTitleIndex))
            },
            delayMs: { [weak self] in self?.subDelayMs ?? 0 },
            savedDelay: { [weak self] k in self?.savedDelay(k) ?? 0 },
            applyDelay: { [weak self] ms, persist in self?.applyAutoDelay(ms, persist: persist) },
            notice: { [weak self] s in self?.notice(s, seconds: 2) },   // aviso discreto de 2 s
            corrected: { [weak self] in DispatchQueue.main.async { self?.showTuned() } },
            candidates: { [weak self] in
                guard let s = self else { return [] }
                let l = s.trPartial ? s.attached.filter { $0 !== s.trCand } : s.attached
                return l.filter { SubtitleSync.otherLangOf($0.lang) == s.subLang }   // só as da língua mostrada
            },
            keyOfCand: { [weak self] c in
                guard let s = self else { return nil }
                return "d3:" + (s.metaId.isEmpty ? "u" : s.metaId) + "|" + s.sourceId() + "|" + (c.url ?? "cand\(c.rank)") + "#" + c.sig
            },
            labelOf: { [weak self] c in
                guard let s = self, let i = s.attached.firstIndex(where: { $0 === c }) else { return "Português" }
                return PlayerWindowController.variantLabel(c, SubtitleSync.otherLangOf(c.lang) == "pt" ? i + 1 : s.langIndexOf(c))
            },
            switchTo: { [weak self] c in self?.switchToCand(c) ?? false },
            applyPieces: { [weak self] c, sg in self?.applyPieces(c, sg) },
            lostFrames: { [weak self] in self?.lostVideoFrames() ?? -1 },
            debug: { [weak self] in
                guard let s = self else { return "" }
                return "faixa=\(s.player.currentVideoSubTitleIndex) atraso=\(s.subDelayMs) tempo=\(s.player.time.intValue)"
            },
            log: { [weak self] in self?.log($0) })
        let a = AudioSyncAuto(host: host)
        audioAuto = a
        AnalysisReport.log = { [weak self] in self?.log($0) }
        AnalysisReport.onVerdict = { [weak self] origin, result, reason, body in
            // fonte de outra versão: o que o motor concluiu (confirmou ou recusou por "não casa"; recusas por cortes ou rede não contam)
            let accepted = ["fix", "ok", "sincronizada", "ja_certa"].contains(result)
            let tail = reason.components(separatedBy: " | ").last ?? reason
            let refused = origin == "automatico" ? (result == "refused" && !body.contains("por partes") && !reason.contains("cortes"))
                                                 : (result == "nao_confirmou" && SourceVersion.audioRefusedText(tail))
            if refused { DispatchQueue.main.async { self?.tradutorPtRefused() } }   // tradução no aparelho: se foram TODAS as PT recusadas, a inglesa traduzida é último recurso
            if !accepted && !refused { return }
            DispatchQueue.main.async { self?.flow.onAudioVerdict(accepted: accepted, refused: refused) }
        }
        AnalysisReport.flushPending()
        log("FramePlay \(AnalysisReport.appVersion())")
        a.setProgress { [weak self] i, n in DispatchQueue.main.async { self?.autoProgress = n > 1 ? " (janela \(i) de \(n))" : "" } }
        a.start()
    }

    /** atraso posto pelo motor do áudio: com persist vale como o ajuste manual (guardado por legenda); sem persist (escala diferente de 1) só se aplica */
    private func applyAutoDelay(_ ms: Int, persist: Bool) {
        if persist { setSubDelay(ms); return }
        let m = PlayerWindowController.maxDelayMs
        subDelayMs = max(-m, min(m, ms))
        applySubDelay()
        syncValue?.stringValue = Textos.t(delayLabel())
        log("atraso da legenda (automático, não guardado): \(subDelayMs) ms")
    }

    /** a nota "Legendas acertadas": o motor acabou de mexer na legenda; fica ~2,5 s e esconde-se sozinha (o tique e um temporizador garantem que nunca fica presa) */
    private func showTuned() {
        if finished { return }
        tuneUntil = Date().addingTimeInterval(2.5)
        if tuneLabel.isHidden { tuneLabel.isHidden = false; log("nota Legendas acertadas: visível") }
        DispatchQueue.main.asyncAfter(deadline: .now() + 2.6) { [weak self] in self?.hideTuned(force: false) }
    }

    private func hideTuned(force: Bool) {
        if tuneLabel.isHidden { return }
        if force || finished || Date() >= tuneUntil { tuneLabel.isHidden = true; tuneUntil = .distantPast; log("nota Legendas acertadas: escondida") }
    }

    /** só nos testes: FP_TEST_FAKE_BUFFER="inicio:duração,inicio:duração" (segundos depois do primeiro quadro) faz o motor VER o estado "a carregar" com o vídeo a andar
        (o VLCKit faz isto de verdade). Sem a variável não faz nada */
    private lazy var fakeBuffer: [(Double, Double)] = {
        guard let v = ProcessInfo.processInfo.environment["FP_TEST_FAKE_BUFFER"] else { return [] }
        return v.split(separator: ",").compactMap { p in
            let a = p.split(separator: ":").compactMap { Double($0) }
            return a.count == 2 ? (a[0], a[1]) : nil
        }
    }()

    private func testFakeBuffering() -> Bool {
        if fakeBuffer.isEmpty || firstFrameUptimeMs == 0 { return false }
        let el = Double(Int(DispatchTime.now().uptimeNanoseconds / 1_000_000) - firstFrameUptimeMs) / 1000.0
        return fakeBuffer.contains { el >= $0.0 && el < $0.0 + $0.1 }
    }

    /// uma linha por filme em ~/Library/Logs/FramePlay/fluidez.log (máx. ~200 KB): só números e rótulos, sem título nem endereço
    private var startupS = 0.0   // da abertura ao primeiro quadro
    private func writeFluidez() {
        let waited = startedPlaying ? startupS : Date().timeIntervalSince(openedAt)
        if waited >= 6 && !PlayerWindowController.testLog {   // demorou a abrir (ou foi fechado antes de abrir): só números
            let lk = LinkCache.took(url)
            AnalysisReport.arranque("título \(metaId) | " + (startedPlaying ? "abriu em " : "fechado sem abrir ao fim de ") + String(format: "%.1f s", waited)
                + "\nserviço da fonte a dar o ficheiro: " + (lk < 0 ? "?" : String(format: "%.1f s", lk)) + " (o resto do tempo é o servidor do ficheiro a enviar)\nparagens=\(stallCount) \(redeFields())")
        }
        guard startedPlaying else { return }
        let dir = FileManager.default.urls(for: .libraryDirectory, in: .userDomainMask).first!.appendingPathComponent("Logs/FramePlay", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let f = dir.appendingPathComponent("fluidez.log")
        if let a = try? FileManager.default.attributesOfItem(atPath: f.path), (a[.size] as? Int ?? 0) > 200_000 { try? FileManager.default.removeItem(at: f) }
        let df = ISO8601DateFormatter()
        let tv = (player.videoSize.width, player.videoSize.height)
        let line = "\(df.string(from: Date())) versao=\(AnalysisReport.appVersion()) visto_s=\(Int(Double(playTicks + stallTicks) * 0.4)) paragens=\(stallCount) parado_s=\(Int(Double(stallTicks) * 0.4))"
            + " imagens_perdidas=\(lostVideoFrames()) traducao_s=\(Int(Double(trTicks) * 0.4)) legendas=\(cands.count) traduzida=\(trCand != nil ? "sim" : "nao")"
            + " acerto_audio=\(audioAuto != nil ? "sim" : "nao") engasgos_com_audio=\(audioAuto?.capStallsTotal ?? 0) video=\(Int(tv.0))x\(Int(tv.1)) buffer_ms=\(bufferMs) mem_pico_mb=\(max(memPeakMB, PlayerWindowController.residentMB())) \(redeFields()) perfil=\(AnalysisReport.perfil) lingua=\(subLang) audio=\(AnalysisReport.audioLang) aviso_lenta=\(slowShownFlag ? "sim" : "nao") trocou=\(slowSwapped ? "sim" : "nao") fluxo=\(AnalysisReport.streamType(url)) macos=\(ProcessInfo.processInfo.operatingSystemVersionString)\n"
        if let h = try? FileHandle(forWritingTo: f) { h.seekToEndOfFile(); h.write(Data(line.utf8)); h.closeFile() }
        else { try? line.write(to: f, atomically: true, encoding: .utf8) }
        // o mesmo resumo vai para o servidor de relatórios (o relatório diário vê onde o Mac engasga); só filmes vistos mais de 5 min
        let seen = Int(Double(playTicks + stallTicks) * 0.4)
        if (seen >= 300 || stallCount >= 2) && !PlayerWindowController.testLog {
            let body = "título \(metaId) | memória do app \(PlayerWindowController.residentMB()) MB\n" + line.replacingOccurrences(of: " ", with: "\n")
            AnalysisReport.fluidez(body)
        }
    }

    /** memória residente do app (MB), para o resumo de fluidez */
    static func residentMB() -> Int {
        var info = mach_task_basic_info()
        var count = mach_msg_type_number_t(MemoryLayout<mach_task_basic_info>.size / MemoryLayout<natural_t>.size)
        let kr = withUnsafeMutablePointer(to: &info) { $0.withMemoryRebound(to: integer_t.self, capacity: Int(count)) { task_info(mach_task_self_, task_flavor_t(MACH_TASK_BASIC_INFO), $0, &count) } }
        return kr == KERN_SUCCESS ? Int(info.resident_size / 1_048_576) : -1
    }

    /** as estatísticas do VLCMedia: no VLCKit o dicionário chama-se `stats` (`statistics` é uma struct de C, que nunca se lia: dava sempre -1) */
    private func mediaStats() -> [String: Any]? {
        guard let m = player.media else { return nil }
        if m.responds(to: NSSelectorFromString("stats")), let d = m.value(forKey: "stats") as? [String: Any] { return d }
        return nil
    }

    /** quadros de vídeo perdidos até agora, só para o diagnóstico (-1 se o VLCKit não diz) */
    private func lostVideoFrames() -> Int {
        // Estatísticas do VLC (VLCMedia.statistics): imagens perdidas desde o começo da mídia; -1 se o VLCKit não dá.
        guard let d = mediaStats() else { return -1 }
        for k in ["lostPictures", "lostPicture", "lost_pictures"] {
            if let n = d[k] as? NSNumber { return n.intValue }
        }
        return -1
    }

    /** bytes lidos da rede até agora (VLCMedia.statistics.readBytes); -1 se o VLCKit não diz */
    private func readBytesSoFar() -> Int64 {
        guard let d = mediaStats() else { return -1 }
        for k in ["readBytes", "read_bytes", "demuxReadBytes"] {
            if let n = d[k] as? NSNumber { return n.int64Value }
        }
        return -1
    }

    /** de 2 em 2 s: bytes lidos desde a última amostra, contados no total e (se o intervalo foi sobretudo parado) à parte, para medir a ligação */
    private func sampleDownload() {
        let b = readBytesSoFar()
        let now = Date().timeIntervalSince1970
        defer { dlStuckTicks = 0 }
        guard b >= 0 else { return }
        if dlLastBytes >= 0 && b >= dlLastBytes && now > dlLastAt {
            let db = b - dlLastBytes, dt = now - dlLastAt
            dlTotalBytes += db; dlTotalSecs += dt
            if dlStuckTicks >= 3 { dlStallBytes += db; dlStallSecs += dt }
        }
        dlLastBytes = b; dlLastAt = now
    }

    /** download medido em Mbps: durante as paragens (a ligação a limitar) se houve ≥ 4 s delas; senão a média de tudo; 0 = não se sabe */
    private func downloadMbps() -> Double {
        if dlStallSecs >= 4 { return Double(dlStallBytes) * 8 / dlStallSecs / 1_000_000 }
        if dlTotalSecs >= 10 { return Double(dlTotalBytes) * 8 / dlTotalSecs / 1_000_000 }
        return 0
    }

    /** os mesmos números em pares chave=valor sem espaços (o resumo FLUIDEZ separa por espaços) */
    private func redeFields() -> String {
        let v = SlowSource.videoMbps(sizeBytes: flow.cur.size, durationMs: Int64(player.media?.length.intValue ?? 0))
        let d = downloadMbps()
        return "ficheiro=" + SlowSource.sizeText(flow.cur.size).replacingOccurrences(of: " ", with: "") + " debito_video_mbps=" + (v > 0 ? String(Int(v.rounded())) : "?") + " download_mbps=" + (d > 0 ? String(Int(d.rounded())) : "?")
    }

    /** «rede: ficheiro=58,3 GB debito_video=62 Mbps download=35 Mbps paragens=10 parado_s=31 → …» (só números; nada de endereços) */
    private func redeLine() -> String {
        let tv = player.videoSize
        return SlowSource.redeLine(sizeBytes: flow.cur.size, durationMs: Int64(player.media?.length.intValue ?? 0), width: Int(tv.width), height: Int(tv.height),
                                   downloadMbps: downloadMbps(), stops: stallCount, stalledS: Int(Double(stallTicks) * 0.4))
    }

    /** seek rápido do VLC (input-fast-seek): vai para a chave mais próxima em vez de descodificar até ao tempo exato. FP_FAST_SEEK=0/1 só para a prova */
    static var fastSeek = (ProcessInfo.processInfo.environment["FP_FAST_SEEK"] ?? "0") == "1"
    static var testLog = false
    static var testDropSeeks = Int(ProcessInfo.processInfo.environment["FP_TEST_DROP_SEEKS"] ?? "") ?? 0
    /** @autoclosure: o texto só é montado quando o registro de teste está ligado. Antes o tick (a cada 0,4 s) montava SEMPRE a linha de estado, com
        as listas de faixas de legenda e de áudio pedidas ao libvlc, só para a deitar fora no uso normal */
    /** as últimas linhas do registo, sempre em memória (para o «Reportar um problema»); o ficheiro só nos testes */
    private static var ring: [String] = []
    private static let ringLock = NSLock()
    private static let hms: DateFormatter = { let f = DateFormatter(); f.dateFormat = "HH:mm:ss"; return f }()

    private func log(_ text: @autoclosure () -> String) {
        let msg = SubtitleAddons.scrub(text())
        PlayerWindowController.ringLock.lock()
        PlayerWindowController.ring.append(PlayerWindowController.hms.string(from: Date()) + " " + msg)
        if PlayerWindowController.ring.count > 300 { PlayerWindowController.ring.removeFirst(PlayerWindowController.ring.count - 300) }
        PlayerWindowController.ringLock.unlock()
        guard PlayerWindowController.testLog else { return }
        let line = "\(Date().timeIntervalSince1970) \(msg)\n"   // endereços dos addons da conta podem levar chaves pessoais: nunca chegam ao registo
        let url = URL(fileURLWithPath: "/tmp/frameplay-player.log")
        if let h = try? FileHandle(forWritingTo: url) { h.seekToEndOfFile(); h.write(line.data(using: .utf8)!); h.closeFile() }
        else { try? line.write(to: url, atomically: true, encoding: .utf8) }
    }

    private var prevTickTime: Int64 = -1
    /// fluidez do filme (para o resumo ao fechar): quantas vezes e quanto tempo parou a carregar depois de começar, e se a tradução correu
    private var stallCount = 0, stallTicks = 0, playTicks = 0, trTicks = 0
    private var inStall = false
    private var sameTicks = 0
    /** :network-caching decidido para este filme (ms) e a memória residente máxima amostrada durante o filme (MB), para o resumo FLUIDEZ */
    private var bufferMs = 0, memPeakMB = 0, memTicks = 0

    private func tick() {
        memTicks += 1
        if memTicks % 25 == 1 { memPeakMB = max(memPeakMB, PlayerWindowController.residentMB()) }   // de 10 em 10 s (a leitura custa microssegundos)
        var state = player.state
        let t = Int64(player.time.intValue)
        // o VLCKit às vezes continua a dizer "carregando" mesmo com o vídeo a andar: se o tempo avança, está tocando
        if state != .playing && state != .error && player.isPlaying && t > 0 && t != prevTickTime { state = .playing }
        if startedPlaying && !userPaused {
            sameTicks = t > 0 && t == prevTickTime && state != .paused && !ended ? sameTicks + 1 : 0
            let stuck = sameTicks >= 3   // o VLCKit diz "carregando" com o vídeo a andar: só conta como parado ao fim de ~1,2 s sem o tempo avançar
            if stuck { stallTicks += 1; dlStuckTicks += 1; if !inStall { inStall = true; stallCount += 1 } } else { inStall = false; playTicks += 1 }
            if slowDet.tick(now: Date().timeIntervalSince1970, stalled: stuck, ignore: Date() < slowGraceUntil) { showSlowCard() }
            if tradutor?.isRunning ?? false { trTicks += 1 }
        } else if startedPlaying {   // em pausa: a paragem que estava aberta fecha aqui (senão a pausa contava toda como fonte lenta)
            inStall = false
            _ = slowDet.tick(now: Date().timeIntervalSince1970, stalled: false, ignore: true)
        }
        prevTickTime = t
        let len = Int64(player.media?.length.intValue ?? 0)
        if tickN % 5 == 4 { sampleDownload() }
        // a linha de estado só entra no anel (e no REPORTE) quando algo muda ou a cada 10 s; as listas de faixas só quando mudam (nos testes, sempre, como antes)
        let stKey = "\(state.rawValue)|\(player.isPlaying)|\(addedSubs)/\(cands.count)|\(player.currentVideoSubTitleIndex)|\(player.currentAudioTrackIndex)"
        if statusGate.shouldLog(key: stKey, now: Date().timeIntervalSince1970) || PlayerWindowController.testLog {
            var lists = ""
            let lk = "\((player.videoSubTitlesNames as? [String]) ?? [])|\((player.audioTrackNames as? [String]) ?? [])"
            if lk != lastListsKey || PlayerWindowController.testLog {
                lastListsKey = lk
                lists = " faixasLeg=\((player.videoSubTitlesNames as? [String]) ?? []) audio=\((player.audioTrackNames as? [String]) ?? [])"
            }
            log("estado=\(state.rawValue) tempo=\(t) duração=\(len) tocando=\(player.isPlaying) legendas=\(addedSubs)/\(cands.count)" + lists)
        }
        if t > 0 { lastTime = t }
        if len > 0 { lastLength = len }

        // o ecrã fica acordado enquanto toca (ou carrega); pausa, erro e fim soltam a asserção
        PowerGuard.shared.set(!finished && !userPaused && !watchdog.gaveUp && !openFailed
                              && (rebuilding || state == .playing || state == .buffering || state == .opening))
        if recoverStep(state: state, t: t, len: len) { return }
        flowTick(t: t, len: len)

        switch state {
        case .playing:
            if !stallSpinnerOn && !seekSpinning { spinner.isHidden = true }
            if let snap = restoreSnap, t > 0 { restoreSnap = nil; DispatchQueue.main.asyncAfter(deadline: .now() + 1.0) { [weak self] in self?.restoreTracks(snap) } }
            if !startedPlaying {
                startedPlaying = true
                playingSince = Date()
                startupS = Date().timeIntervalSince(openedAt)
                firstFrameUptimeMs = max(1, Int(DispatchTime.now().uptimeNanoseconds / 1_000_000))
                log("primeiro quadro: tempo=\(t) ms")
                slowGraceUntil = Date().addingTimeInterval(10)
                DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) { [weak self] in self?.checkReal4k() }
                startOverlay()
                DispatchQueue.main.asyncAfter(deadline: .now() + 2.5) { [weak self] in self?.selectEmbeddedPortuguese() }
            }
            if !resumeDone && len > 0 {
                resumeDone = true
                let saved = savedPosition()
                if saved > 30000 && saved < len - 60000 { resume.begin(target: saved, now: Date().timeIntervalSince1970); log("retomar: ponto guardado \(saved) ms") }
                else if saved > 30000 && openedAtMs == saved { log("retomar: o ponto \(saved) ms está no fim; volta ao início"); player.time = VLCTime(int: 0) }
            }
        case .buffering, .opening:
            if !startedPlaying { spinner.isHidden = false }
        case .error:
            // a meio do filme o vigia refaz a ligação; a mensagem só aparece se não houver mais o que tentar (ou se nunca chegou a tocar)
            if !startedPlaying && openFailed || watchdog.gaveUp { showFatal() }
        default:
            break
        }

        stepResume(t)
        restoreVolume()
        applyRememberedAudio()
        avoidSilentAudio()
        audioAuto?.audioTrackId = Int(player.currentAudioTrackIndex)
        audioDeLang()
        applyRemembered()
        attachReadySubs()
        // a faixa só fica ativa uns instantes depois de addPlaybackSlave (medido: logo depois do add o índice ainda é -1):
        // se a legenda ativa mudar por qualquer motivo, carrega o atraso guardado dela (sem efeito quando a chave é a mesma)
        if subsAttached && !finished { syncDelayToTrack(Int(player.currentVideoSubTitleIndex)) }
        reportProgress(force: false)
        // o recorte é reenviado só quando o vout (re)nasce (antes: 6 reenvios seguidos ao começar); fora disso, só se algo mudou
        let voutUp = player.hasVideoOut
        if voutUp && !voutWasUp { voutWasUp = true; applyScale(force: true) }
        else if !voutUp { voutWasUp = false; applyScale() }
        else { applyScale() }
        tickN += 1
        if tickN % 5 == 0 { checkSourceSize() }
        if !noticeLabel.isHidden && Date() > noticeUntil { noticeLabel.isHidden = true }
        if !otherSourceBtn.isHidden && Date() > otherSourceUntil { otherSourceBtn.isHidden = true }
        if !slowCard.isHidden && Date() > slowUntil { hideSlowCard(why: "ignorado") }
        hideTuned(force: false)

        setPlayIcon(player.isPlaying)
        applyUiScale()
        let seekHold = seeker.holdsUi(now: nowMs())
        if !userSeeking && !seekHold && len > 0 { slider.doubleValue = Double(t) * 1000 / Double(len) }
        if !seekHold { timeLabel.stringValue = format(t) }
        lengthLabel.stringValue = format(len)

        // esconde os controles e o cursor depois de 3,5 s parado (só tocando), como no Android
        if player.isPlaying && Date() > hideAt && controls.alphaValue > 0 {
            setChrome(alpha: 0, animated: true, duration: 0.25)
            NSCursor.setHiddenUntilMouseMoves(true)
        }
    }

    // ---------- recuperação de quedas ----------
    private var openFailed = false
    private static func playState(_ s: VLCMediaPlayerState) -> PlayState {
        switch s {
        case .playing: return .playing
        case .buffering: return .buffering
        case .opening: return .opening
        case .paused: return .paused
        case .stopped: return .stopped
        case .ended: return .ended
        case .error: return .error
        default: return .other
        }
    }

    /// v4/B2: o ficheiro que tocava era um vídeo de aviso (mais curto do que o título): a mensagem do fim di-lo
    private var noticeShown = false

    private func showFatal() {
        spinner.isHidden = true
        message.stringValue = Textos.t(noticeShown ? "Esta fonte é um vídeo de aviso, não o filme.\nVolte e escolha outra fonte." : startedPlaying ? "A ligação ao vídeo perdeu-se.\nVolte e escolha outra fonte."
                                             : "Não foi possível reproduzir este vídeo.\nVolte e escolha outra fonte.")
        message.isHidden = false
        showControls()
    }

    /** Devolve true se o tick deve parar aqui (o filme acabou). Roda a cada ~0,4 s. */
    private func recoverStep(state: VLCMediaPlayerState, t: Int64, len: Int64) -> Bool {
        let now = Date()
        if rebuilding || now < graceUntil {
            watchdog.reset(now: now.timeIntervalSince1970, timeMs: t)
            return false
        }
        if !startedPlaying {
            // nunca chegou a tocar: erro ou abertura pendurada -> volta a tentar abrir (no máximo 2 vezes), depois mostra a mensagem
            let hung = now.timeIntervalSince(openedAt) > 75
            if (state == .error || hung) && !openFailed {
                if openRetries < 2 {
                    openRetries += 1
                    rebuild(why: state == .error ? "erro ao abrir" : "abertura parada há 75 s", at: savedOpenPosition())
                } else { openFailed = true; flowGiveUp(posMs: savedOpenPosition()) { [weak self] in self?.showFatal() } }
            }
            return false
        }
        // o VLC fica em "pausado" sozinho quando a ligação morre e o link não volta (ex.: link do debrid expirado, 403): sem a flag do utilizador isso é uma
        // queda, não uma pausa. Passado um tempo assim, o vigia vê "carregando" e segue a escada de recuperação (o app só pausa com userPaused ligado)
        var seen = state
        if state == .paused && !userPaused {
            if pausedOddSince == nil { pausedOddSince = now }
            if let p0 = pausedOddSince, now.timeIntervalSince(p0) > 3 { seen = .buffering }
        } else { pausedOddSince = nil }
        let act = watchdog.observe(now: now.timeIntervalSince1970, timeMs: t, lengthMs: len > 0 ? len : lastLength, state: PlayerWindowController.playState(seen),
                                   started: startedPlaying, userPaused: userPaused)
        // (acima: com o link morto o VLC para com duração 0; sem a duração guardada isso parecia o fim do filme e o player fechava)
        // roda dos pontos enquanto parado (o vídeo não deve parecer congelado sem explicação)
        let stalled = watchdog.stalledSeconds(now: now.timeIntervalSince1970)
        if stalled >= 3 && !userPaused { spinner.isHidden = false; stallSpinnerOn = true }
        else if stallSpinnerOn { stallSpinnerOn = false; spinner.isHidden = true }
        switch act {
        case .none: return false
        case .finish: endNow(); return true
        case .resume:
            log("recuperação 1/3: parado há \(Int(stalled)) s em \(t) ms (estado \(state.rawValue)) -> play")
            NSLog("FramePlay recuperação 1/3: retomar em %lld ms", t)
            player.play()
            probeSource(posMs: t)
        case .reseek(let at):
            log("recuperação 2/3: parado há \(Int(stalled)) s em \(at) ms -> pedir de novo a posição (abre um pedido HTTP novo)")
            NSLog("FramePlay recuperação 2/3: seek em %lld ms", at)
            player.time = VLCTime(int: Int32(truncatingIfNeeded: at))
        case .rebuild(let why, let at):
            probeSource(posMs: at)
            rebuild(why: why, at: at)
        case .giveUp(let why):
            log("recuperação: desisto (\(why))")
            NSLog("FramePlay recuperação: desisto (%@)", why)
            flowGiveUp(posMs: t) { [weak self] in self?.showFatal() }
        }
        return false
    }

    private func savedOpenPosition() -> Int64 {
        let s = savedPosition()
        return s > 30000 ? s : 0
    }

    // ---- fonte morta de vez: renova o link uma vez e, se não der, passa logo à fonte de reserva (sem esperar a escada inteira) ----
    private var probing = false
    private var deadProbeAt = Date.distantPast
    private var renewedAtGood: Int64 = -1_000_000

    /** quando a reprodução pára: pergunta ao servidor (fora da thread principal) se o link está morto; só vale a pena havendo addons para renovar/trocar */
    private func probeSource(posMs: Int64) {
        guard !probing, !finished, !advancing, !flow.x.bases.isEmpty, flow.switches < PlayerFlow.maxSwitches, Date().timeIntervalSince(deadProbeAt) > 4 else { return }
        deadProbeAt = Date()
        probing = true
        let u = url, tAt = lastTime
        DispatchQueue.global(qos: .utility).async { [weak self] in
            let r = DeadLinkProbe.check(u)
            DispatchQueue.main.async {
                guard let self = self else { return }
                self.probing = false
                guard !self.finished, !self.advancing, !self.switchingSource, case .dead(let why) = r else { return }
                if self.lastTime > tAt + 1500 && self.player.isPlaying { return }   // voltou a andar sozinho
                self.deadSource(posMs: posMs, why: why)
            }
        }
    }

    private func deadSource(posMs: Int64, why: String) {
        log("recuperação: a fonte está morta (\(why)) em \(posMs) ms")
        guard lastTime > renewedAtGood + 60_000 else { flowGiveUp(posMs: posMs) { [weak self] in self?.showFatal() }; return }
        renewedAtGood = lastTime
        notice("Ligação caída: a renovar…", seconds: 2)
        DispatchQueue.global(qos: .utility).async { [weak self] in
            var fresh = self?.flow.refreshedUrl()
            if let f = fresh, let u = URL(string: f), case .dead = DeadLinkProbe.check(u) { fresh = nil }
            let newLink = fresh
            DispatchQueue.main.async {
                guard let self = self, !self.finished, !self.advancing else { return }
                if let f = newLink, let u = URL(string: f) {
                    self.url = u
                    self.notice("Ligação renovada ✓", seconds: 2)
                    self.rebuilding = false
                    self.rebuild(why: "link renovado", at: posMs)
                } else {
                    self.flowGiveUp(posMs: posMs) { [weak self] in self?.showFatal() }
                }
            }
        }
    }

    /** Refaz a ligação: pára o VLC, abre um VLCMedia novo (ligação HTTP nova) já na mesma posição e repõe áudio, legendas e atraso. */
    private func rebuild(why: String, at posMs: Int64) {
        guard !rebuilding, !finished else { return }
        rebuilding = true
        LinkCache.drop(url)
        let n = startedPlaying ? watchdog.rebuilds : openRetries
        log("recuperação 3/3 (\(n)): refazendo a ligação em \(posMs) ms: \(why)")
        NSLog("FramePlay recuperação 3/3 (%d): refazer ligação em %lld ms: %@", n, posMs, why)
        var snap = TrackSnapshot(audio: player.currentAudioTrackIndex, sub: player.currentVideoSubTitleIndex)
        if snap.audio == -1, let good = restoreSnap { snap = good }   // segunda queda seguida: o filme novo ainda não tem faixas; vale a fotografia de antes da primeira
        if startedPlaying { notice("A ligação falhou — a recuperar…", seconds: 6) }
        player.stop()
        // o link do debrid pode ter expirado: pede o link do mesmo arquivo de novo ao addon em vez de refazer o mesmo link morto (fora da thread principal)
        if flow.shouldRefresh(rebuilds: n, why: why) {
            DispatchQueue.global(qos: .utility).async { [weak self] in
                let fresh = self?.flow.refreshedUrl()
                DispatchQueue.main.async {
                    guard let self = self, !self.finished else { return }
                    if let f = fresh, let u = URL(string: f) { self.url = u; self.notice("Ligação renovada ✓", seconds: 2) }
                    self.continueRebuild(posMs: posMs, snap: snap)
                }
            }
            return
        }
        continueRebuild(posMs: posMs, snap: snap)
    }

    private func continueRebuild(posMs: Int64, snap: TrackSnapshot) {
        player.media = makeMedia(startMs: posMs)
        player.play()
        rebuilding = false
        graceUntil = Date().addingTimeInterval(3)
        openedAt = Date()
        prevTickTime = -1
        voutWasUp = false
        if startedPlaying { restoreSnap = snap; resumeDone = true }
        userPaused = false
    }

    /** depois de um refazer: volta a anexar as legendas (os "escravos" do VLC não passam para o VLCMedia novo) e repõe faixa de áudio, legenda e atraso */
    private func restoreTracks(_ snap: TrackSnapshot) {
        guard !finished else { return }
        // as legendas que o filme novo já tem (o carregamento pode tê-las juntado depois de reabrir): só junta as que faltam, senão ficavam a dobrar
        let names = (player.videoSubTitlesNames as? [String]) ?? []
        let have = names.filter { $0.contains("branco-") }.count
        if have > 0 { log("recuperação: o filme já tem \(have) legenda(s) baixada(s) de \(attached.count): só junto as que faltam") }
        for c in attached.dropFirst(have) {
            guard let f = c.file else { continue }
            let blank = c.blank ?? f.deletingLastPathComponent().appendingPathComponent("branco-\(c.rank + 1).srt")
            if FileManager.default.fileExists(atPath: blank.path) { _ = player.addPlaybackSlave(blank, type: .subtitle, enforce: false) }
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) { [weak self] in
            guard let self = self, !self.finished else { return }
            let audioIds = (self.player.audioTrackIndexes as? [NSNumber])?.map { $0.int32Value } ?? []
            if audioIds.contains(snap.audio) { self.player.currentAudioTrackIndex = snap.audio }
            let subIds = (self.player.videoSubTitlesIndexes as? [NSNumber])?.map { $0.int32Value } ?? []
            if subIds.contains(snap.sub) { self.player.currentVideoSubTitleIndex = snap.sub }
            self.applySubDelay()
            self.log("recuperação: faixas repostas (áudio \(snap.audio), legenda \(snap.sub), atraso \(self.subDelayMs) ms)")
        }
    }

    private func endNow() {
        if flow.noticePending { log("fim do vídeo curto: à espera do veredito do ficheiro de aviso"); return }
        // série com próximo episódio: passa para ele em vez de fechar
        if flow.shouldAdvanceAtEnd(), !advancing, let req = flow.request() { ended = true; lastTime = lastLength; flowAdvance(req); return }
        ended = true
        lastTime = lastLength
        clearPosition()
        closePlayer()
    }

    // ---------- continuar de onde parou / avisar o site ----------
    private func positionKey() -> String {
        var h: UInt64 = 5381
        for b in url.absoluteString.utf8 { h = (h &* 33) &+ UInt64(b) }
        return "fp-pos-\(h)"
    }
    /** aberto pelo site: o ponto certo é o da biblioteca; sem código do título, usa o último ponto guardado aqui */
    private func savedPosition() -> Int64 {
        if !metaId.isEmpty { return startMs }
        return Int64(UserDefaults.standard.double(forKey: positionKey()))
    }
    private func clearPosition() { if metaId.isEmpty { UserDefaults.standard.removeObject(forKey: positionKey()) } }

    private func reportProgress(force: Bool) {
        if ended || finished { return }
        if resume.active || resume.failed { return }   // ainda a voltar ao ponto guardado: o tempo atual (0:05...) NÃO pode sobrescrever o progresso
        let now = Date()
        if !force && now.timeIntervalSince(lastReport) < 5 { return }
        lastReport = now
        let t = Int64(player.time.intValue)
        let len = Int64(player.media?.length.intValue ?? 0)
        if t <= 0 || flow.shortUndecided(len) { return }
        if metaId.isEmpty { UserDefaults.standard.set(Double(t), forKey: positionKey()) }
        else { onProgress?(t, len) }
    }

    private func showControls() {
        hideAt = Date().addingTimeInterval(3.5)
        if controls.alphaValue < 1 { setChrome(alpha: 1, animated: true, duration: 0.15) }
    }

    @objc private func togglePlay() {
        if player.isPlaying { userPaused = true; player.pause(); reportProgress(force: true) } else { userPaused = false; player.play() }
        showControls()
    }

    /** salto do utilizador (seta, «avançar 10 s»): a barra e o tempo saltam JÁ para o destino; toques seguidos somam-se (ver SeekCoalescer) e seguem como
        UM só seek quando a pessoa pára 300 ms */
    private func skip(_ ms: Int64) {
        let len = Int64(player.media?.length.intValue ?? 0)
        let t = seeker.tap(ms, now: nowMs(), playerTime: Int64(player.time.intValue), length: len)
        showSeekTarget(t, len: len)
        resume.cancel()
        armSeekCommit()
        showControls()
    }
    @objc private func rewind() { skip(-10000) }
    @objc private func forward() { skip(10000) }

    @objc private func sliderMoved() {
        let len = Int64(player.media?.length.intValue ?? 0)
        guard len > 0 else { return }
        let target = Int64(slider.doubleValue / 1000 * Double(len))
        timeLabel.stringValue = format(target)
        seeker.setAbsolute(target, now: nowMs())
        resume.cancel()
        // arrastar a barra gera dezenas de eventos: só o último vai para o VLC (ao largar o rato segue já)
        if NSApp.currentEvent?.type == .leftMouseUp { commitSkip() } else { armSeekCommit() }
        showControls()
    }

    // ---------- salto do utilizador: um só seek, resposta visual imediata, indicador se demorar ----------
    private var seeker = SeekCoalescer()
    private var seekCommitTimer: Timer?
    private var seekWatchTimer: Timer?
    private var seekSpinning = false

    private func nowMs() -> Int64 { Int64(DispatchTime.now().uptimeNanoseconds / 1_000_000) }

    private func showSeekTarget(_ t: Int64, len: Int64) {
        if len > 0 { slider.doubleValue = Double(t) * 1000 / Double(len) }
        timeLabel.stringValue = format(t)
    }

    private func armSeekCommit() {
        seekCommitTimer?.invalidate()
        let tm = Timer(timeInterval: Double(seeker.currentWindowMs) / 1000, repeats: false) { [weak self] _ in self?.commitSkip() }
        RunLoop.main.add(tm, forMode: .common)
        seekCommitTimer = tm
    }

    private func commitSkip() {
        seekCommitTimer?.invalidate(); seekCommitTimer = nil
        let t = seeker.commit()
        if t >= 0 { userSetTime(t) }
    }

    /** o seek que segue para o VLC: regista o voo (barra retida, indicador, sem repetir o mesmo destino) */
    private func userSetTime(_ ms: Int64) {
        let now = nowMs(), from = Int64(player.time.intValue)
        guard seeker.started(from: from, target: ms, now: now, playing: player.isPlaying) else { log("seek repetido ignorado: \(ms) ms"); return }
        userSeekCount += 1
        slowGraceUntil = Date().addingTimeInterval(8)   // um salto do utilizador não conta como fonte lenta
        if probeOn { let pn = nowMs(); if probeFirstIssue < 0 { probeFirstIssue = pn }; probeLastIssue = pn }
        player.time = VLCTime(int: Int32(truncatingIfNeeded: ms))
        let dt = nowMs() - now
        if dt >= 8 { log("seek: player.time demorou \(dt) ms na thread principal") }
        log("seek: \(from) -> \(ms) ms")
        // vigia curta enquanto o seek não chega: tira a retenção da barra e põe/tira o indicador de carregamento sem esperar pelo tick de 0,4 s
        seekWatchTimer?.invalidate()
        let w = Timer(timeInterval: 0.05, repeats: true) { [weak self] _ in self?.seekWatch() }
        RunLoop.main.add(w, forMode: .common)
        seekWatchTimer = w
    }

    private func seekWatch() {
        let now = nowMs()
        if seeker.onTime(Int64(player.time.intValue), now: now) { seekLanded(); return }
        if !seeker.flying { seekLanded(); return }
        if seeker.spinnerWanted(now: now) && !seekSpinning { seekSpinning = true; spinner.isHidden = false }
    }

    private func seekLanded() {
        seekWatchTimer?.invalidate(); seekWatchTimer = nil
        if seekSpinning { seekSpinning = false; if !stallSpinnerOn { spinner.isHidden = true } }
    }

    // ---------- só nos testes: medição do tempo entre o toque em «avançar/recuar» e o quadro novo ----------
    /** saltos pedidos ao VLC pelo utilizador (seta, botão, barra): a sonda conta quantos cada toque gerou */
    private var userSeekCount = 0

    /** quadros mostrados pelo VLC desde o início da mídia (-1 se o VLCKit não dá): as estatísticas do VLCMedia, que o VLCKit expõe como `stats` (ou `statistics`) */
    private func displayedPictures() -> Int {
        guard let d = mediaStats() else { return -1 }
        for k in ["displayedPictures", "displayedPicture", "displayed_pictures"] {
            if let n = d[k] as? NSNumber { return n.intValue }
        }
        return -1
    }

    /** instantes (uptime, ms) do 1.º e do último seek do utilizador durante a sonda, e do último fim de buffer; só a sonda os lê */
    private var probeFirstIssue: Int64 = -1, probeLastIssue: Int64 = -1
    private var probeOn = false

    /** val = "delta_ms,toques,intervalo_ms": faz os toques como a seta (skip) e regista "MEDIDA ..." com os tempos desde o 1.º toque.
        quadro_ms = quando o 1.º quadro novo foi mostrado: o fim da 1.ª pausa (>= 100 ms) na contagem de quadros mostrados que começa no seek e acaba depois do último seek;
        retoma_ms = o estado do VLC volta a "tocando" depois de "carregando" (a seguir ao último seek); visual_ms = barra e relógio já no destino final */
    private func runTapsProbe(_ val: String) {
        let a = val.split(separator: ",").map { Int64($0.trimmingCharacters(in: .whitespaces)) ?? 0 }
        let d = a.count > 0 ? a[0] : 10000
        let n = a.count > 1 ? Int(a[1]) : 1
        let gap = a.count > 2 ? a[2] : 100
        let from = Int64(player.time.intValue), len = Int64(player.media?.length.intValue ?? 0)
        let goal = max(0, min(len > 0 ? len - 1000 : Int64.max, from + d * Int64(n)))
        let t0 = Int64(DispatchTime.now().uptimeNanoseconds / 1_000_000)
        let seeks0 = userSeekCount
        var mark: [Int64] = [-1, -1, -1]   // visual, quadro, retoma
        var picCount = displayedPictures(), picAt: Int64 = 0
        let statsOk = picCount >= 0
        var sawBuffering = false
        probeOn = true; probeFirstIssue = -1; probeLastIssue = -1
        log("MEDIDA inicio toques=\(n) delta=\(d) de=\(from) alvo=\(goal) intervalo=\(gap) estatisticas=\(statsOk)")
        for i in 0..<n {
            if i == 0 { skip(d) } else { DispatchQueue.main.asyncAfter(deadline: .now() + .milliseconds(Int(Int64(i) * gap))) { [weak self] in self?.skip(d) } }
        }
        let want = format(goal)
        func poll() {
            let now = Int64(DispatchTime.now().uptimeNanoseconds / 1_000_000) - t0
            if mark[0] < 0 && now >= Int64(n - 1) * gap && timeLabel.stringValue == want { mark[0] = now }
            if statsOk {
                let c = displayedPictures()
                if c > picCount {
                    let g = now - picAt
                    let afterSeek = probeFirstIssue >= 0 && picAt + t0 >= probeFirstIssue - 60 && now + t0 > probeLastIssue
                    if mark[1] < 0 && afterSeek && g >= 100 { mark[1] = now }
                    picCount = c; picAt = now
                }
            }
            if probeLastIssue >= 0 && now + t0 > probeLastIssue {
                if player.state == .buffering { sawBuffering = true }
                else if sawBuffering && player.state == .playing && mark[2] < 0 { mark[2] = now }
            }
            if mark[1] >= 0 || (!statsOk && mark[2] >= 0) || now > 25000 {
                probeOn = false
                log("MEDIDA fim toques=\(n) delta=\(d) visual_ms=\(mark[0]) quadro_ms=\(mark[1]) retoma_ms=\(mark[2]) quadro_desde_ultimo_ms=\(mark[1] < 0 ? -1 : mark[1] - Int64(n - 1) * gap) saltos=\(userSeekCount - seeks0) primeiro_seek_ms=\(probeFirstIssue < 0 ? -1 : probeFirstIssue - t0) tempo_final=\(Int64(player.time.intValue)) alvo=\(goal)")
                return
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + .milliseconds(10)) { poll() }
        }
        poll()
    }

    @objc private func toggleFullScreen() { window?.toggleFullScreen(nil) }

    private func handleKey(_ e: NSEvent) -> Bool {
        if syncPanel != nil || speechPanel != nil { return panelKey(e) }
        // Cmd/Ctrl/Option + tecla é do menu do macOS, não do player (antes Cmd+S abria o painel de sincronização)
        if !e.modifierFlags.intersection([.command, .control, .option]).isEmpty { return false }
        // cartão do próximo episódio à vista: Return = ver agora, Esc = cancelar (em vez de fechar o player)
        if !nextCard.isHidden {
            if e.keyCode == 36 || e.keyCode == 76 { flowWatchNow(); return true }
            if e.keyCode == 53 { flowCancel(); return true }
        }
        switch e.keyCode {
        case 126: changeVolume(5); return true             // ↑ volume
        case 125: changeVolume(-5); return true            // ↓ volume
        case 46: toggleMute(); return true                 // M: sem som / com som
        case 33: changeRate(-1); return true               // [ mais devagar
        case 30: changeRate(1); return true                // ] mais depressa
        case 42: changeRate(0); return true                // \ velocidade normal
        case 27, 78: changeSubSize(-1); return true        // - letra da legenda menor
        case 24, 69: changeSubSize(1); return true         // + letra da legenda maior
        case 8: cycleSubtitle(); return true               // C: próxima legenda (e desativada)
        case 0: cycleAudio(); return true                  // A: próxima faixa de áudio
        case 49: togglePlay(); return true                 // espaço
        case 123: skip(-10000); return true                // ←
        case 124: skip(10000); return true                 // →
        case 3: toggleFullScreen(); return true            // F
        case 5: manualAdjust(-100); return true            // G: legenda mais cedo (como no VLC)
        case 4: manualAdjust(100); return true             // H: legenda mais tarde
        case 1: showSyncPanel(); return true               // S: painel "Sincronizar pela fala"
        case 53:                                           // Esc
            if window?.styleMask.contains(.fullScreen) == true { toggleFullScreen() } else { closePlayer() }
            return true
        default: return false
        }
    }

    // ---------- áudio ----------
    @objc private func chooseAudio(_ sender: NSButton) {
        let names = (player.audioTrackNames as? [String]) ?? []
        let ids = (player.audioTrackIndexes as? [NSNumber])?.map { $0.intValue } ?? []
        let menu = NSMenu()
        for (i, id) in ids.enumerated() where i < names.count {
            let item = NSMenuItem(title: id == -1 ? Textos.t("Desativado") : names[i], action: #selector(pickAudio(_:)), keyEquivalent: "")
            item.target = self
            item.tag = id
            item.state = Int(player.currentAudioTrackIndex) == id ? .on : .off
            menu.addItem(item)
        }
        if menu.items.isEmpty { menu.addItem(withTitle: Textos.t("Sem opções de áudio"), action: nil, keyEquivalent: "") }
        menu.popUp(positioning: nil, at: NSPoint(x: 0, y: sender.bounds.height + 4), in: sender)
        showControls()
    }
    @objc private func pickAudio(_ item: NSMenuItem) { chooseAudioTrack(item.tag) }

    private func chooseAudioTrack(_ id: Int) {
        audioRestoreDone = true
        silentTries = 0; silentDone = id == -1   // se a escolhida for TrueHD, volta a uma que o Mac toque
        player.currentAudioTrackIndex = Int32(id)
        if id == -1 { return }
        let names = (player.audioTrackNames as? [String]) ?? []
        let ids = (player.audioTrackIndexes as? [NSNumber])?.map { $0.intValue } ?? []
        if let i = ids.firstIndex(of: id), i < names.count {
            UserDefaults.standard.set(names[i], forKey: audioPickKey())
            // a língua vale para os outros episódios da série e é a preferida nos títulos novos
            if let k = TrackMemory.audioKey(names[i]) {
                UserDefaults.standard.set(k, forKey: audioSeriesKey())
                UserDefaults.standard.set(k, forKey: audioGlobalKeyNow())
            }
            audioLangDone = false
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { [weak self] in self?.audioDeLang() }   // áudio alemão escolhido à mão: sem língua lembrada, legendas em alemão
        }
    }

    // O VLCKit não traz descodificador de TrueHD/MLP ("codec not found (TrueHD Audio)"): com essa faixa o filme ficava sem som nenhum.
    private var silentTries = 0, silentDone = false
    private static let noDecoder: Set<UInt32> = Set(["trhd", "mlp "].map { $0.utf8.enumerated().reduce(UInt32(0)) { $0 | UInt32($1.element) << UInt32(8 * $1.offset) } })

    private func avoidSilentAudio() {
        guard startedPlaying, audioRestoreDone, !silentDone, !finished else { return }
        silentTries += 1
        let audio = ((player.media?.tracksInformation as? [[String: Any]]) ?? []).filter { ($0[VLCMediaTracksInformationType] as? String) == VLCMediaTracksInformationTypeAudio }
        if audio.isEmpty { silentDone = silentTries > 25; return }
        silentDone = true
        func num(_ d: [String: Any], _ k: String) -> Int { return (d[k] as? NSNumber)?.intValue ?? -1 }
        let bad = audio.filter { PlayerWindowController.noDecoder.contains(UInt32(truncatingIfNeeded: num($0, VLCMediaTracksInformationCodec))) }
        let badIds = Set(bad.map { num($0, VLCMediaTracksInformationId) })
        let cur = Int(player.currentAudioTrackIndex)
        guard !bad.isEmpty, cur == -1 || badIds.contains(cur) else { return }
        func lang(_ id: Int) -> String { return audio.first { num($0, VLCMediaTracksInformationId) == id }?[VLCMediaTracksInformationLanguage] as? String ?? "" }
        let want = lang(badIds.contains(cur) ? cur : num(bad[0], VLCMediaTracksInformationId))
        let names = (player.audioTrackNames as? [String]) ?? []
        let ids = (player.audioTrackIndexes as? [NSNumber])?.map { $0.intValue } ?? []
        let ok = ids.enumerated().filter { $0.element != -1 && $0.offset < names.count && !badIds.contains($0.element) }
        let main = ok.filter { !names[$0.offset].lowercased().contains("comment") }
        guard let pick = main.first(where: { lang($0.element) == want }) ?? main.first ?? ok.first else {
            log("áudio: só há TrueHD, que o Mac não toca")
            notice("Esta fonte só tem som TrueHD, que o Mac não toca. Escolhe outra fonte.", seconds: 8)
            return
        }
        player.currentAudioTrackIndex = Int32(pick.element)
        log("áudio: a faixa TrueHD não toca no Mac; passa para \(names[pick.offset]) (faixa \(pick.element))")
        notice("O som TrueHD não toca no Mac: passei para «\(names[pick.offset])»", seconds: 4)
    }

    private func cycleAudio() {
        let names = (player.audioTrackNames as? [String]) ?? []
        let ids = (player.audioTrackIndexes as? [NSNumber])?.map { $0.intValue } ?? []
        let rows = ids.enumerated().filter { $0.element != -1 && $0.offset < names.count }
        guard rows.count > 1 else { notice(rows.isEmpty ? "Sem outras faixas de áudio" : "Só há uma faixa de áudio", seconds: 1.5); return }
        let cur = Int(player.currentAudioTrackIndex)
        let k = rows.firstIndex(where: { $0.element == cur }) ?? -1
        let next = rows[(k + 1) % rows.count]
        chooseAudioTrack(next.element)
        notice("Áudio: " + names[next.offset], seconds: 2)
        showControls()
    }

    // ---------- o que o app lembra por título (legenda, áudio, volume, tamanho da letra) ----------
    // Sempre por título (código do serviço de origem; sem código, pelo endereço do vídeo), e só se aplica se a faixa existir neste arquivo.
    private var audioRestoreDone = false, audioRestoreTries = 0
    private var rememberedDone = false, rememberTries = 0
    /** a faixa de legenda lembrada, depois de aplicada: reposta se o addPlaybackSlave a tirar do lugar; esquecida se a pessoa escolher outra */
    private var rememberedId: Int? = nil
    private var volumeRestored = false
    private var mutedFrom: Int? = nil

    private func titleScope() -> String { metaId.isEmpty ? positionKey() : metaId }
    private func audioPickKey() -> String { pk("aud-pick-1:" + titleScope()) }
    /// a série (o id antes de «:T:E»); num filme, o próprio título
    private func seriesScope() -> String { metaId.isEmpty ? positionKey() : EpisodeFlow.seriesId(of: metaId) }
    private func audioSeriesKey() -> String { pk("aud-ser-1:" + seriesScope()) }
    private func subKindKey() -> String { pk("sub-kind-1:" + seriesScope()) }
    private func audioGlobalKeyNow() -> String { pk(PlayerWindowController.audioGlobalKey) }
    private static let audioGlobalKey = "aud-global-1"
    private func subPickKey() -> String { pk("sub-pick-1:" + (metaId.isEmpty ? "u" : metaId) + "|" + sourceId()) }
    private static let volumeKey = "fp-volume-1"
    private static let subSizeKey = "fp-sub-size-1"

    /** "Track 2 - [Português]" e "Track 1 - [Português]" são a mesma faixa para quem lembra: tira o "Track N - " */
    static func normAudio(_ n: String) -> String {
        var t = n.lowercased().trimmingCharacters(in: .whitespaces)
        if t.hasPrefix("track "), let r = t.range(of: "-") { t = String(t[r.upperBound...]).trimmingCharacters(in: .whitespaces) }
        return t
    }

    private func applyRememberedAudio() {
        guard startedPlaying, !audioRestoreDone, !finished else { return }
        let names = (player.audioTrackNames as? [String]) ?? []
        let ids = (player.audioTrackIndexes as? [NSNumber])?.map { $0.intValue } ?? []
        if names.count < 2 { audioRestoreTries += 1; if audioRestoreTries > 20 { audioRestoreDone = true }; return }   // as faixas ainda não apareceram
        audioRestoreDone = true
        let d = UserDefaults.standard
        if let saved = d.string(forKey: audioPickKey()) {   // o mesmo título (retomar): a faixa exata
            let want = PlayerWindowController.normAudio(saved)
            for (i, id) in ids.enumerated() where i < names.count && id != -1 && PlayerWindowController.normAudio(names[i]) == want {
                if Int(player.currentAudioTrackIndex) != id { player.currentAudioTrackIndex = Int32(id) }
                log("áudio lembrado: \(names[i]) (faixa \(id))")
                return
            }
        }
        // a língua lembrada para a série (ou filme); sem ela, a última língua escolhida à mão em qualquer título. Nunca uma língua que o arquivo não tem.
        let real = ids.enumerated().filter { $0.element != -1 && $0.offset < names.count }
        let realNames = real.map { names[$0.offset] }
        let cur = Int(player.currentAudioTrackIndex)
        let curIdx = real.firstIndex(where: { $0.element == cur }) ?? -1
        let serKey = d.string(forKey: audioSeriesKey())
        if let k = TrackMemory.decideAudio(seriesKey: serKey, profileLang: profileAudio, globalKey: d.string(forKey: audioGlobalKeyNow()), names: realNames, cur: curIdx) {
            let id = real[k].element
            if id != cur { player.currentAudioTrackIndex = Int32(id) }
            let fromSeries = serKey != nil && TrackMemory.pickAudio(key: serKey, names: realNames, cur: curIdx) != nil
            let fromProfile = !fromSeries && profileAudio != nil && TrackMemory.pickAudio(key: "l:" + (profileAudio ?? ""), names: realNames, cur: curIdx) != nil
            let why = fromSeries ? "a língua lembrada (da série)" : fromProfile ? "a língua do perfil (\(profileAudio ?? ""))" : "a língua lembrada (preferida)"
            log("áudio: \(why): \(realNames[k])")
        } else {
            log("áudio lembrado: a língua não existe neste arquivo (ou nada lembrado): fica o do VLC")
        }
    }

    /** o id da faixa do VLC onde está a legenda baixada com este endereço (o inverso de candForTrack) */
    private func trackForCand(url want: String) -> Int? {
        var n = 0
        for (id, _) in subTracks() {
            if id == -1 || !isDownloaded(id) { continue }
            if n < attached.count, attached[n].url == want { return id }
            n += 1
        }
        return nil
    }

    private func rememberSubChoice(_ id: Int) {
        var d: String? = nil
        if id == -1 { d = "off" }
        else if let c = candForTrack(id) { d = c.url }
        else if let nm = subTracks().first(where: { $0.0 == id })?.1 { d = "emb:" + nm }
        guard let v = d, !v.isEmpty else { return }
        UserDefaults.standard.set(v, forKey: subPickKey())
        // e o TIPO da escolha vale para os outros episódios da série (desligada / traduzida / português); nunca a faixa por número
        let label: String? = id == -1 ? "Desativado" : subtitleRows().first(where: { $0.1 == id })?.0
        // a legenda da língua que o título está a usar (ex.: «Deutsch 1», «English (do vídeo)») é a escolha automática dela
        let ownLang = subLang != TrackMemory.langPt && (label?.hasPrefix(TrackMemory.langName(subLang)) ?? false)
        let picked: String? = ownLang ? TrackMemory.subPt : TrackMemory.subKind(label)
        if let kind = picked { UserDefaults.standard.set(kind, forKey: subKindKey()); log("legenda: tipo de escolha guardado: \(kind)") }
    }

    /** depois de as legendas estarem anexadas: põe a que a pessoa tinha escolhido neste título (inclusive "Desativado") em vez da escolha automática */
    private func applyRemembered(force: Bool = false) {
        guard subsAttached, !finished else { return }
        if force, let id = rememberedId {
            if Int(player.currentVideoSubTitleIndex) != id { player.currentVideoSubTitleIndex = Int32(id); log("legenda lembrada reposta: faixa \(id)") }
            syncDelayToTrack(id)
            return
        }
        guard !rememberedDone, !userPickedSub else { return }
        guard let want = UserDefaults.standard.string(forKey: subPickKey()) else { applySeriesSubKind(); return }
        rememberTries += 1
        var id: Int? = nil
        if want == "off" { id = -1 }
        else if want.hasPrefix("emb:") {
            let nm = String(want.dropFirst(4))
            id = subTracks().first(where: { $0.0 != -1 && !isDownloaded($0.0) && $0.1 == nm })?.0
        } else { id = trackForCand(url: want) }
        if let id = id {
            rememberedDone = true
            userPickedSub = true
            rememberedId = id
            if Int(player.currentVideoSubTitleIndex) != id { player.currentVideoSubTitleIndex = Int32(id) }
            syncDelayToTrack(id)
            log("legenda lembrada: \(id == -1 ? "desativada" : want) (faixa \(id))")
        } else if rememberTries > 15 {
            rememberedDone = true
            log("legenda lembrada (\(want)) não está entre as faixas deste arquivo: fica a escolha automática")
        }
    }

    /// episódio novo da série (sem escolha guardada para este título): repõe o TIPO de legenda lembrado (desligada / traduzida); português fica a automática
    private func applySeriesSubKind() {
        let kind = UserDefaults.standard.string(forKey: subKindKey())
        guard let kind = kind, kind != TrackMemory.subPt else { rememberedDone = true; return }
        rememberTries += 1
        let rows = subtitleRows()
        if let i = TrackMemory.pickSub(kind: kind, labels: rows.map { $0.0 }) {
            let id = rows[i].1
            rememberedDone = true
            userPickedSub = true
            rememberedId = id
            if Int(player.currentVideoSubTitleIndex) != id { player.currentVideoSubTitleIndex = Int32(id) }
            syncDelayToTrack(id)
            log("legenda: tipo lembrado reposto (\(kind)) (faixa \(id))")
        } else if rememberTries > 600 {   // a traduzida pode chegar tarde
            rememberedDone = true
            log("legenda: o tipo lembrado (\(kind)) não existe neste arquivo: fica a escolha automática")
        }
    }

    private func chooseSubTrack(_ id: Int) {
        userPickedSub = true
        trWaiting = false
        rememberedId = nil
        player.currentVideoSubTitleIndex = Int32(id)
        syncDelayToTrack(id)
        rememberSubChoice(id)
    }

    private func cycleSubtitle() {
        let rows = subtitleRows()
        guard rows.count > 1 else { notice("Sem legendas para trocar", seconds: 1.5); return }
        let cur = Int(player.currentVideoSubTitleIndex)
        let k = rows.firstIndex(where: { $0.1 == cur }) ?? -1
        let next = rows[(k + 1) % rows.count]
        chooseSubTrack(next.1)
        notice("Legenda: " + next.0, seconds: 2)
        showControls()
    }

    // ---------- volume, velocidade, tamanho da letra ----------
    // O VLCKit expõe estas propriedades; pedem-se por KVC com respondsToSelector para não depender de a versão as ter.
    private func vlcAudio() -> NSObject? { player.value(forKey: "audio") as? NSObject }
    private func volume() -> Int? { (vlcAudio()?.value(forKey: "volume") as? NSNumber)?.intValue }
    private func setVolume(_ v: Int) {
        guard let a = vlcAudio(), a.responds(to: NSSelectorFromString("setVolume:")) else { return }
        a.setValue(NSNumber(value: max(0, min(125, v))), forKey: "volume")
    }
    private func restoreVolume() {
        guard startedPlaying, !volumeRestored else { return }
        volumeRestored = true
        let d = UserDefaults.standard
        if d.object(forKey: PlayerWindowController.volumeKey) != nil { setVolume(d.integer(forKey: PlayerWindowController.volumeKey)) }
        log("volume ao começar: \(volume() ?? -1)")
    }
    private func changeVolume(_ delta: Int) {
        let cur = mutedFrom != nil ? 0 : (volume() ?? 100)
        mutedFrom = nil
        let v = max(0, min(125, cur + delta))
        setVolume(v)
        UserDefaults.standard.set(v, forKey: PlayerWindowController.volumeKey)
        notice(v == 0 ? "Sem som" : "Volume \(v)%", seconds: 1.5)
        log("volume: \(v) (lido de volta: \(volume() ?? -1))")
        showControls()
    }
    private func toggleMute() {
        if let before = mutedFrom {
            mutedFrom = nil; setVolume(before); notice("Volume \(before)%", seconds: 1.5)
        } else {
            let cur = volume() ?? 100
            if cur == 0 { setVolume(100); notice("Volume 100%", seconds: 1.5) }
            else { mutedFrom = cur; setVolume(0); notice("Sem som", seconds: 1.5) }
        }
        log("mudo: \(mutedFrom != nil) (volume lido: \(volume() ?? -1))")
        showControls()
    }

    private static let rates: [Float] = [0.5, 0.75, 1.0, 1.25, 1.5, 2.0]
    private func currentRate() -> Float { (player.value(forKey: "rate") as? NSNumber)?.floatValue ?? 1 }
    /** dir: -1 mais devagar, +1 mais depressa, 0 normal */
    private func changeRate(_ dir: Int) {
        guard player.responds(to: NSSelectorFromString("setRate:")) else { return }
        let cur = currentRate()
        var i = PlayerWindowController.rates.enumerated().min(by: { abs($0.element - cur) < abs($1.element - cur) })?.offset ?? 2
        i = dir == 0 ? 2 : max(0, min(PlayerWindowController.rates.count - 1, i + dir))
        let r = PlayerWindowController.rates[i]
        player.setValue(NSNumber(value: r), forKey: "rate")
        notice(r == 1 ? "Velocidade normal" : String(format: "Velocidade %.2f×", r).replacingOccurrences(of: ".00×", with: "×").replacingOccurrences(of: ".", with: ","), seconds: 1.5)
        log("velocidade: \(r) (lida de volta: \(currentRate()))")
        showControls()
    }

    private var subSizeCache: Int? = nil
    private var subSizeIndex: Int {
        get {
            if let c = subSizeCache { return c }
            let d = UserDefaults.standard
            let v = d.object(forKey: PlayerWindowController.subSizeKey) == nil ? 1
                : max(0, min(SubtitleOverlayView.sizeSteps.count - 1, d.integer(forKey: PlayerWindowController.subSizeKey)))
            subSizeCache = v
            return v
        }
        set {
            let v = max(0, min(SubtitleOverlayView.sizeSteps.count - 1, newValue))
            subSizeCache = v
            UserDefaults.standard.set(v, forKey: PlayerWindowController.subSizeKey)
        }
    }
    private func changeSubSize(_ delta: Int) { setSubSize(subSizeIndex + delta) }
    private func setSubSize(_ i: Int) {
        subSizeIndex = i
        overlayView?.sizeScale = SubtitleOverlayView.sizeSteps[subSizeIndex].1
        notice("Tamanho da legenda: " + SubtitleOverlayView.sizeSteps[subSizeIndex].0, seconds: 1.5)
        log("tamanho da legenda: \(subSizeIndex) (\(SubtitleOverlayView.sizeSteps[subSizeIndex].1))")
        showControls()
    }
    @objc private func pickSubSize(_ item: NSMenuItem) { setSubSize(item.tag) }

    /** o passo da retoma ("continuar de onde parou"): ver ResumeGuard */
    private func stepResume(_ t: Int64) {
        guard resume.active else { return }
        switch resume.observe(now: Date().timeIntervalSince1970, timeMs: t, seekable: player.isSeekable) {
        case .seek(let at):
            if PlayerWindowController.testDropSeeks > 0 {
                // só na prova (FP_TEST_DROP_SEEKS=N): faz de conta que o VLC ainda não aceita os N primeiros seeks
                PlayerWindowController.testDropSeeks -= 1
                log("retomar: seek \(resume.tries) para \(at) ms DESCARTADO (prova: o VLC não aceitou)")
            } else {
                log("retomar: seek \(resume.tries) para \(at) ms (tempo atual \(t) ms)")
                player.time = VLCTime(int: Int32(truncatingIfNeeded: at))
            }
        case .landed: log("retomar: chegou ao ponto guardado (tempo \(t) ms)")
        case .gaveUp: log("retomar: não consegui voltar ao ponto guardado (tempo \(t) ms); o progresso guardado fica como estava até a pessoa mexer no tempo")
        case .none: break
        }
    }

    // ---------- legendas em português ----------
    private static let ptRegex = try? NSRegularExpression(pattern: "portug|brazil|brasil|\\bpt\\b|\\bpor\\b|\\bpob\\b|pt-br|pt_br", options: .caseInsensitive)
    private func isPortuguese(_ s: String) -> Bool {
        guard let r = PlayerWindowController.ptRegex else { return false }
        return r.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)) != nil
    }
    private func isDownloaded(_ id: Int) -> Bool { addedSubs > 0 && embeddedKnown && id != -1 && !embeddedSubs.contains(id) }

    /// a meio do episódio: o hash, a pesquisa e as legendas do seguinte, em fundo e devagar (é a mesma ligação que traz o filme)
    static func prepNext(videoId: String, url: String, lang: String, curId: String, curURL: URL?, account: [(name: String, base: String)], busy: @escaping () -> Bool, gone: @escaping () -> Bool, log: @escaping (String) -> Void) {
        guard let u = URL(string: url), let e = NextPrep.begin(url: url, videoId: videoId) else { return }
        log("próximo episódio: a preparar \(videoId) em segundo plano (hash, legendas)")
        DispatchQueue.global(qos: .utility).async {
            let t0 = Date()
            let vh = computeHashTimeboxed(u, seconds: 25)
            let fname = fileName(of: u, vh)
            let extras = makeExtras(vh, fname)
            var sr: SubtitleSync.SearchResult? = extras.isEmpty ? nil : search("series", videoId, extras, videoName: fname, account: account)
            if sr == nil || (sr?.pt.isEmpty ?? true) || (sr?.of(lang).isEmpty ?? true) {
                let plain = search("series", videoId, "", videoName: fname, account: account)
                if let cur = sr {
                    if cur.pt.isEmpty { cur.pt.append(contentsOf: plain.pt) }
                    if cur.refs.isEmpty { cur.refs.append(contentsOf: plain.refs); cur.refsAssumed = plain.refsAssumed }
                    if cur.en.isEmpty { cur.en.append(contentsOf: plain.en) }
                    cur.addOthers(plain)
                    if !cur.ok { cur.ok = plain.ok }
                } else { sr = plain }
            }
            guard let s = sr else { return }
            var want: [String] = []
            for f in s.of(lang) where !f.ai && want.count < (lang == TrackMemory.langPt ? SubtitlePre.maxPt : SubtitlePre.maxDe) { want.append(f.url) }
            let pt = want.count
            if !s.refsAssumed { for f in s.refs { want.append(f.url) } }
            var got: [String: Data] = [:]
            for w in want {
                Thread.sleep(forTimeInterval: 0.3)
                if let wu = URL(string: w), let d = HttpGet.data(wu), d.count <= 2_000_000 { got[w] = d }
            }
            NextPrep.put(e) { $0.vh = vh; $0.sr = s; $0.bytes = got; $0.done = true }
            log("próximo episódio preparado: hash \(vh.hash != nil ? "sim" : "não"), \(lang.uppercased())=\(pt), referências=\(s.refs.count), \(got.count) legendas em memória, \(Int(Date().timeIntervalSince(t0))) s")
            IntroStore.learn(nextId: videoId, nextURL: u, curId: curId, curURL: curURL, busy: busy, gone: gone, log: log)   // «Saltar abertura» no seguinte
        }
    }

    struct VideoHash {
        var hash: String? = nil
        var size: Int64 = 0
        var error = ""
        var headerName: String? = nil
        var finalURL: URL? = nil
    }

    private static func shortReason(_ s: String) -> String { s.count > 48 ? String(s.prefix(48)) : s }
    private static func langShort(_ l: String) -> String {
        if l.isEmpty { return "?" }
        if l == "eng" || l == "en" { return "EN" }
        return l.uppercased()
    }
    /** baixa as legendas (porte do loadSubtitlesInBackground do Android): hash do arquivo (como o desktop do serviço de origem), busca no OpenSubtitles
        do serviço de origem com hash/tamanho/nome (os resultados do hash vêm primeiro) mais as do site; alinha cada uma à referência de tempo
        (outro idioma com o mesmo hash, ou a PT do hash); cada uma vira UTF-8 e só fica se for legenda de verdade e em português */
    private func loadSubtitles() {
        let given = subtitleURLs.map { $0.absoluteString }
        let type = metaType, id = metaId
        let videoURL = url
        let startLang = subLang   // só se descarregam as legendas dessa língua no arranque
        let otherMain = startLang != TrackMemory.langPt   // língua do perfil ou lembrada que não é o português; em português nada muda
        mainLang = startLang
        // pré-arranque: a duração do ficheiro pelo cabeçalho (sondagem Range de ~144 KiB), EM PARALELO com o hash e as legendas (nunca bloqueia o arranque)
        let probeBox = AudioBox<Int64>(0)
        let probeSem = DispatchSemaphore(value: 0)
        let preT0 = Date()
        DispatchQueue.global(qos: .utility).async {
            probeBox.value = SourceProbe.duration(key: "pre|" + videoURL.absoluteString, url: videoURL.absoluteString, total: 3.0)
            probeSem.signal()
        }
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            let preSr = NextPrep.search(videoURL.absoluteString, id)
            if preSr != nil { self?.log("legendas deste episódio já preparadas no anterior: sem nova pesquisa") }
            let vh = NextPrep.hash(videoURL.absoluteString) ?? PlayerWindowController.computeHashTimeboxed(videoURL, seconds: 25)
            let fname = PlayerWindowController.fileName(of: videoURL, vh)
            DispatchQueue.main.async { self?.srcHash = vh.hash; self?.srcName = fname }
            if let h = vh.hash { self?.log("hash=\(h) tamanho=\(vh.size) arquivo=\(fname ?? "?")") }
            else { self?.log("hash não calculado: \(vh.error); arquivo=\(fname ?? "?")") }

            var sr: SubtitleSync.SearchResult? = preSr
            if sr == nil && !type.isEmpty && !id.isEmpty {
                let extras = PlayerWindowController.makeExtras(vh, fname)
                if !extras.isEmpty { sr = PlayerWindowController.search(type, id, extras, videoName: fname, account: self?.flow.x.subBases ?? []) }
                if sr == nil || (sr?.pt.isEmpty ?? true) || (sr?.of(startLang).isEmpty ?? true) {
                    let plain = PlayerWindowController.search(type, id, "", videoName: fname, account: self?.flow.x.subBases ?? [])
                    if let cur = sr {
                        if cur.pt.isEmpty { cur.pt.append(contentsOf: plain.pt) }
                        if cur.refs.isEmpty { cur.refs.append(contentsOf: plain.refs); cur.refsAssumed = plain.refsAssumed }
                        if cur.en.isEmpty { cur.en.append(contentsOf: plain.en) }   // inglês para a tradução no aparelho
                        cur.addOthers(plain)   // as outras línguas (só se usam quando a língua das legendas é essa)
                        if !cur.ok { cur.ok = plain.ok }
                    } else { sr = plain }
                }
            }
            if let s = sr { for f in s.pt + SubtitleSync.otherLangs.flatMap({ s.of($0) }) where f.origin.isEmpty { f.origin = "OpenSubtitles" } }   // um só addon: sem nome o relatório não diria de onde veio
            var hashHits = 0
            if let s = sr {
                for f in s.pt where f.hashMatch { hashHits += 1 }
                for f in s.refs where f.hashMatch { hashHits += 1 }
            }
            let hashLine = hashHits > 0 ? "sim" : vh.hash != nil ? "calculado, sem casamento" : "não"
            let idLine: String
            if vh.hash == nil { idLine = "Vídeo não identificado (sem hash: \(PlayerWindowController.shortReason(vh.error)))" }
            else if sr == nil || sr?.ok != true { idLine = "Hash calculado, mas a busca de legendas falhou" }
            else if sr?.sawMatchField != true { idLine = "Hash calculado (o addon não confirma a correspondência)" }
            else if hashHits > 0 { idLine = "Vídeo identificado ✓" }
            else { idLine = "Hash calculado, sem correspondência no OpenSubtitles" }
            var addonLine = ""
            if let s = sr { addonLine = "; addon: \(s.total) itens, PT=\(s.pt.count), referências=\(s.refs.count)" + (s.refsAssumed ? " (palpite)" : "") + ", hash igual=\(hashHits)" }
            self?.log(idLine + addonLine)
            if let s = sr, !s.note.isEmpty { self?.log(s.note) }   // só com vários addons (flag em SubtitleAddons): quantas PT deu cada um e em quanto tempo

            var merged: [SubtitleSync.Found] = []
            var seen = Set<String>()
            let srFinal = sr
            DispatchQueue.main.async { self?.srAll = srFinal }   // para ir buscar as legendas da outra língua quando a pessoa a mudar
            if otherMain {   // outra língua: as dela no lugar das PT (no máximo 3); as PT só se descarregam se a pessoa voltar ao português
                for f in (sr?.of(startLang) ?? []) where seen.insert(f.url).inserted { merged.append(f) }
                while merged.count > SubtitlePre.maxDe { merged.removeLast() }
            } else {
            for f in (sr?.pt ?? []) where seen.insert(f.url).inserted { merged.append(f) }
            for u in given where u.hasPrefix("http") && seen.insert(u).inserted { let g = SubtitleSync.Found(u, false, "por"); g.origin = "site"; merged.append(g) }
            while merged.count > SubtitlePre.maxPt { merged.removeLast() }   // no máximo 5 legendas PT por título
            }
            // addons de tradução por IA (ex.: Auto-Subs): a 1.ª tradução de um título demora minutos, por isso NÃO entram nos downloads curtos de baixo (o filme não espera):
            // só quando não há PT humana (aiAllowed), pedem-se em fundo com paciência e a legenda entra no leitor quando chegar (lateAttachAi)
            let aiFound = merged.first { $0.ai }
            merged.removeAll { $0.ai }
            self?.log("candidatas para baixar: \(merged.count) (do site: \(given.count))")

            let dir = FileManager.default.temporaryDirectory.appendingPathComponent("frameplay-legendas", isDirectory: true)
            try? FileManager.default.removeItem(at: dir)
            try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            if let ai = aiFound {
                if SubtitleAddons.aiAllowed(hasHumanPt: !merged.isEmpty, allHumanPtRejected: false) { DispatchQueue.main.async { self?.startAiSubtitle(ai, dir: dir) } }
                else { self?.log("legenda de IA ignorada: há PT humana") }
            }

            // referências de tempo (outro idioma, nunca mostradas), baixadas ao mesmo tempo que as legendas PT.
            // Referência "de palpite" (o addon não diz quem casa com o hash): outra versão do filme daria um tempo errado com cara de certo; na dúvida não usa
            var refList: [SubtitleSync.Found] = []
            if let s = sr, !s.refsAssumed { refList = s.refs }
            var refResults = [[Int64]?](repeating: nil, count: refList.count)
            let lock = NSLock()
            let rgroup = DispatchGroup()
            for (i, r) in refList.enumerated() {
                rgroup.enter()
                DispatchQueue.global(qos: .userInitiated).async {
                    let st = PlayerWindowController.fetchStarts(r.url)
                    lock.lock()
                    refResults[i] = st
                    lock.unlock()
                    rgroup.leave()
                }
            }
            // sem referência do hash: os tempos de uma faixa de texto em OUTRO idioma que o próprio MKV traz (só do índice, sem texto), em paralelo com os downloads
            var embOut: EmbeddedSubs.Out? = nil
            let egroup = DispatchGroup()
            if refList.isEmpty && !merged.isEmpty {
                let eu = videoURL
                egroup.enter()
                DispatchQueue.global(qos: .utility).async {
                    if let es = EmbeddedSubs.source(for: eu) {
                        let o = EmbeddedSubs.foreignStarts(source: es, cancelled: { false }, deadline: Date().addingTimeInterval(12), log: { m in DispatchQueue.main.async { self?.log(m) } })
                        es.close()
                        lock.lock(); embOut = o; lock.unlock()
                    }
                    egroup.leave()
                }
            }
            let ok = PlayerWindowController.fetchAll(merged, dir: dir)
            _ = rgroup.wait(timeout: .now() + 10)
            _ = egroup.wait(timeout: .now() + 6)
            lock.lock()
            let gotRefs = refResults
            lock.unlock()
            var refStarts: [[Int64]] = []
            var refLang = ""
            for (i, st) in gotRefs.enumerated() {
                if let st = st, st.count >= 20 {
                    refStarts.append(st)
                    if refLang.isEmpty { refLang = refList[i].lang }
                }
            }
            var embRef = false
            lock.lock(); let eo = embOut; lock.unlock()
            if let eo = eo {
                if let st = eo.starts, st.count >= 20 {
                    refStarts.append(st); refLang = eo.lang; embRef = true
                    self?.log("referência de tempo do próprio arquivo: legenda embutida \(PlayerWindowController.langShort(eo.lang)) (\(st.count) falas lidas do índice em \(eo.ms) ms)")
                } else { self?.log("sem referência embutida: \(eo.why)") }
            }
            self?.log("legendas \(startLang.uppercased()) válidas: \(ok.count) de \(merged.count); referências baixadas: \(refStarts.count)")

            // alinha cada legenda PT à referência (escala x deslocamento)
            let lg = StrBuf().a("alinhamento com \(refStarts.count) referência(s):")
            let ar = SubtitleSync.alignAll(ok, refStarts, lg)
            let nAligned = ar.aligned
            for c in ok { c.refEmb = embRef && ar.refKind == "outro idioma" }   // v4 passo 3 / X1
            self?.log(lg.s + "\n  alinhadas: \(nAligned)")
            let assumed = sr?.refsAssumed ?? false
            let hasRefs = !(sr?.refs.isEmpty ?? true)
            var refLine: String
            if ar.refKind == "outro idioma" { refLine = "outro idioma (\(PlayerWindowController.langShort(refLang)))" + (embRef ? ", do próprio arquivo" : assumed ? ", palpite" : ", do hash") + (nAligned == 0 ? ", nenhuma legenda casou" : "") }
            else if ar.refKind == "PT do hash" { refLine = "PT do hash" }
            else if ar.refKind == "consenso" { refLine = "nenhuma de tempo; consenso entre \(ar.ptCount) PT (maior grupo: \(ar.consensusMax)) escolhe a legenda certa, não alinha" }
            else { refLine = (assumed && hasRefs) ? "nenhuma (o addon não confirma o hash: referência de palpite ignorada)" : hasRefs ? "nenhuma (a referência não baixou)" : "nenhuma" }
            // pré-arranque: com a duração do ficheiro à mão (espera no máximo ~600 ms), a legenda mais compatível fica à frente e a escala de fps provada entra ANTES de ser ligada;
            // sem resposta a tempo arranca-se como sempre e a mesma conta corre com a duração do leitor (SubtitleSync.rank)
            let preWait0 = Date()
            var preMs: Int64 = 0
            if probeSem.wait(timeout: .now() + .milliseconds(Int(SubtitlePre.preWaitMs))) == .success { preMs = probeBox.value }
            let preWaitedMs = Int(Date().timeIntervalSince(preWait0) * 1000)
            let preLg = StrBuf()
            if preMs >= SourceVersion.minRealMs { SubtitleSync.prepareByDuration(ok, preMs, fname, preLg) }
            self?.log("pré-arranque: duração do ficheiro pelo cabeçalho " + (preMs > 0 ? "\(preMs / 1000) s" : "não chegou a tempo (usa a do leitor)") + "; espera extra \(preWaitedMs) ms (sonda \(Int(Date().timeIntervalSince(preT0) * 1000)) ms desde o início, \(SourceProbe.lastBytes) bytes)" + preLg.s)
            var preEnds: [Int64] = [], preFps: [Int] = []
            let anyHashPre = ok.contains { $0.hashMatch }
            for c in ok where c.lastMs > 0 { preEnds.append(Int64(c.lastMs)); preFps.append(c.fpsMilli) }
            let fPreMs = preMs, fPreEnds = preEnds, fPreFps = preFps
            let other = SubtitleSync.otherVideo(ok, embeddedRef: embRef, ar)
            let subStarts = other ? ok.compactMap { $0.text.map(SubtitleAlign.alignStarts) } : []

            if ar.pieced > 0 { refLine += "; \(ar.pieced) por partes (cortes)" }
            if ar.freeScaled > 0 { refLine += "; \(ar.freeScaled) com escala livre" }
            let trusted = (ar.refKind == "outro idioma" && (embRef || !assumed)) || ar.refKind == "PT do hash"

            let fId = idLine, fRef = refLine, fHash = hashLine
            let enForTr = sr?.en ?? []
            let fAddon = AnalysisAddons.section(pt: merged, note: sr?.note ?? "", total: sr?.total ?? 0)
            DispatchQueue.main.async {
                guard let self = self else { return }
                if otherMain { self.otherCands[startLang] = ok } else { self.cands = ok }
                self.loadedLangs.insert(self.mainLang)
                self.addonInfo = fAddon
                self.refStartsAll = refStarts
                self.diagId = fId
                self.diagRef = fRef
                self.diagHash = fHash
                self.refTrusted = trusted
                self.subsDownloaded = true
                self.attachReadySubs()
                // com a língua «de» a tradução inglês→português não entra (fica guardada: arranca se a pessoa voltar ao português)
                self.trEnglish = enForTr
                self.otherVideo = other   // antes do tradutor: marca a tradução como sendo só deste ficheiro («!»), para não aparecer no episódio certo na TV
                self.tradutorFor(self.subLang)
                if other {
                    self.tradutor?.markOther()
                    self.log("VIDEO_OUTRO: nenhuma legenda do título bate com a do próprio vídeo")
                    self.flow.swapOther(subStarts: subStarts, ends: fPreEnds, fps: fPreFps, length: fPreMs, time: { [weak self] in Int64(self?.player.time.intValue ?? 0) }, swap: { [weak self] req in
                        guard let self = self, !self.finished, !self.advancing, !self.switchingSource else { return }
                        self.flowAdvance(req)
                    }, noOther: { [weak self] in
                        self?.showVersionNotice(SourceVersion.other)
                        self?.tradutor?.otherVideo()
                    })
                } else if fPreMs >= SourceVersion.minRealMs {   // fonte de outra versão ANTES de tocar (só com prova)
                    self.flow.preVersion(length: fPreMs, ends: fPreEnds, fps: fPreFps, anyHash: anyHashPre, time: { [weak self] in Int64(self?.player.time.intValue ?? 0) }, userEdits: { [weak self] in self?.userEdits ?? 0 }, swap: { [weak self] req in
                        guard let self = self, !self.finished, !self.advancing, !self.switchingSource else { return }
                        self.flowAdvance(req)
                    })
                }
            }
        }
    }

    private static func fetchAll(_ items: [SubtitleSync.Found], dir: URL, rankBase: Int = 0) -> [SubtitleSync.Cand] {
        var results = [SubtitleSync.Cand?](repeating: nil, count: items.count)
        let lock = NSLock()
        let group = DispatchGroup()
        for (i, f) in items.enumerated() {
            group.enter()
            DispatchQueue.global(qos: .userInitiated).async {
                let c = fetchSubtitle(f, dir: dir, rank: rankBase + i)
                lock.lock()
                results[i] = c
                lock.unlock()
                group.leave()
            }
        }
        _ = group.wait(timeout: .now() + 24)
        lock.lock()
        let out = results.compactMap { $0 }
        lock.unlock()
        return out
    }

    /** texto UTF-8 de uma legenda baixada (nil se não for legenda): gzip/zip, BOM, UTF-16, cp1252, ASS, fins de linha (ver SubtitleText) */
    private static func fetchText(_ u: String) -> String? {
        guard let url = URL(string: u), let d = get(url) else { return nil }
        return SubtitleText.decode([UInt8](d))
    }

    private static func fetchStarts(_ u: String) -> [Int64]? {
        guard let t = fetchText(u) else { return nil }
        return SubtitleAlign.alignStarts(t)
    }

    /** baixa uma legenda; devolve nil se não for uma legenda válida em português */
    private static func fetchSubtitle(_ fo: SubtitleSync.Found, dir: URL, rank: Int) -> SubtitleSync.Cand? {
        return candFromText(fo, dir: dir, rank: rank, text: fetchText(fo.url))
    }

    /** a legenda já descarregada (texto UTF-8) vira candidata; nil se não for português */
    private static func candFromText(_ fo: SubtitleSync.Found, dir: URL, rank: Int, text: String?) -> SubtitleSync.Cand? {
        guard let text = text else { return nil }
        let foLang = SubtitleSync.otherLangOf(fo.lang)
        if !SubtitleText.looks(foLang, text) { return nil } // legenda de outro idioma com etiqueta errada
        let out = dir.appendingPathComponent("\(rank + 1)." + (text.hasPrefix("WEBVTT") ? "vtt" : "srt"))
        do { try Data(text.utf8).write(to: out) } catch { return nil } // sempre UTF-8: acentos certos no VLC
        let c = SubtitleSync.Cand()
        c.url = fo.url
        c.file = out
        c.text = text
        c.lastMs = SubtitleText.lastCueEnd(text)
        c.rank = rank
        c.hashMatch = fo.hashMatch
        c.rel = fo.rel
        c.origin = fo.origin
        c.lang = fo.lang
        c.fpsMilli = fo.fpsMilli
        c.rawText = text
        c.ptVariant = foLang != "pt" ? AudioPtVariant.unknown : AudioPtVariant.detect(fo.lang, text)   // aqui (fila de download), nunca na thread principal
        return c
    }

    // ---------- língua das legendas do título: a do perfil, a escolhida à mão, ou português ----------
    // Lembrada por perfil e por série (os episódios seguintes herdam) ou filme. Sem nada lembrado vale a língua do perfil; sem ela é português, exceto com áudio alemão em uso.
    // Em português o caminho é o de sempre; as das outras línguas só se descarregam quando a língua passa a ser essa. Igual ao Android.
    private func subLangKey() -> String { pk(TrackMemory.subLangKey(seriesScope())) }
    private func savedSubLang() -> String? { TrackMemory.normSubLang(UserDefaults.standard.string(forKey: subLangKey())) }
    private func saveSubLang(_ lang: String?) {
        if let l = lang { UserDefaults.standard.set(l, forKey: subLangKey()) } else { UserDefaults.standard.removeObject(forKey: subLangKey()) }
    }

    /// ao abrir: a língua lembrada para a série/filme; senão português (o áudio alemão pode pedir alemão mais tarde, ver audioDeLang)
    private func initSubLang() {
        let r = savedSubLang()
        subLang = TrackMemory.decideSubLang(remembered: r, profileLang: profileSub, audioKey: nil)
        subLangExplicit = r != nil || profileSub != nil
        mainLang = subLang
        langChoices = TrackMemory.langChoices(profileLang: profileSub, current: subLang)
        AnalysisReport.subLang = subLang
        AnalysisReport.perfil = TrackMemory.shortProfile(profileId)
        AnalysisReport.audioLang = profileAudio ?? "-"
        log("perfil=\(AnalysisReport.perfil) legendas=\(profileSub ?? "-") áudio=\(AnalysisReport.audioLang)")
        log("língua das legendas: \(subLang)" + (r != nil ? " (lembrada)" : profileSub != nil ? " (do perfil)" : " (omissão)"))
    }

    /// sem língua lembrada, áudio alemão em uso pede legendas alemãs (o episódio seguinte repete-o pelo áudio lembrado da série)
    private func audioDeLang() {
        guard startedPlaying, audioRestoreDone, !audioLangDone, !subLangExplicit, !userPickedSub, subLang != TrackMemory.langDe, !finished else { return }
        audioLangDone = true
        let names = (player.audioTrackNames as? [String]) ?? []
        let ids = (player.audioTrackIndexes as? [NSNumber])?.map { $0.intValue } ?? []
        let cur = Int(player.currentAudioTrackIndex)
        var key: String? = nil
        for (i, id) in ids.enumerated() where id == cur && id != -1 && i < names.count { key = TrackMemory.audioKey(names[i]) }
        if TrackMemory.decideSubLang(remembered: nil, audioKey: key) == TrackMemory.langDe {
            log("áudio alemão em uso: as legendas passam a alemão")
            switchSubLang(TrackMemory.langDe, user: false)
        }
    }

    /// a legenda baixada é da língua mostrada?
    private func candVisible(_ c: SubtitleSync.Cand) -> Bool {
        return SubtitleSync.otherLangOf(c.lang) == subLang
    }

    private func langIndexOf(_ c: SubtitleSync.Cand) -> Int {
        var n = 0
        let l = SubtitleSync.otherLangOf(c.lang)
        for a in attached { if SubtitleSync.otherLangOf(a.lang) == l { n += 1 }; if a === c { return n } }
        return n + 1
    }

    /// o arranque acabou de ligar as suas legendas: se entretanto a língua mudou, mostra a outra; sem alemãs nenhumas avisa
    private func onMainAttached() {
        if subLang != mainLang { DispatchQueue.main.async { [weak self] in self?.showLang(self?.subLang ?? TrackMemory.langPt) }; return }
        if subLang != TrackMemory.langPt && candsOf(subLang).isEmpty && findEmbeddedOther(subLang, allowForced: true) == nil { DispatchQueue.main.async { [weak self] in self?.noLang() } }
    }

    @objc private func pickSubLang(_ item: NSMenuItem) {
        guard item.tag >= 0, item.tag < langChoices.count else { return }
        switchSubLang(langChoices[item.tag], user: true)
    }

    private func switchSubLang(_ lang: String, user: Bool) {
        guard !finished, lang != subLang else { return }
        trWaiting = false
        subLang = lang
        AnalysisReport.subLang = lang
        if user {
            subLangExplicit = true
            userPickedSub = true   // a escolha automática não a desfaz
            subLangPrev = savedSubLang()
            subLangJustSaved = true
            saveSubLang(lang)
        }
        log("língua das legendas: \(lang)" + (user ? " (escolha da pessoa)" : " (pelo áudio)"))
        showLang(lang)
    }

    private func showLang(_ lang: String) {
        guard !finished, subsAttached else { return }
        tradutorFor(lang)
        if !loadedLangs.contains(lang) { loadExtraLang(lang); return }
        selectLangBest(lang, tries: 12)
    }

    /// liga a melhor legenda da língua (a embutida primeiro, como em português; senão a primeira baixada, que é a melhor pela ordem do motor); sem nenhuma em alemão avisa e volta ao português
    private func selectLangBest(_ lang: String, tries: Int) {
        guard !finished, lang == subLang else { return }
        let pt = lang == TrackMemory.langPt
        let haveDl = attached.contains { SubtitleSync.otherLangOf($0.lang) == lang }
        var id: Int? = pt ? findEmbeddedPt(allowForced: !haveDl) : findEmbeddedOther(lang, allowForced: !haveDl)
        var pending = false
        if id == nil, let idx = attached.firstIndex(where: { SubtitleSync.otherLangOf($0.lang) == lang }) {
            var n = 0
            for (tid, _) in subTracks() {
                if tid == -1 || !isDownloaded(tid) { continue }
                if n == idx { id = tid; break }
                n += 1
            }
            if id == nil { pending = true }   // a faixa ainda não apareceu no leitor
        }
        if pending && tries > 0 { DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { [weak self] in self?.selectLangBest(lang, tries: tries - 1) }; return }
        guard let tid = id else {
            if !pt { noLang(); return }
            player.currentVideoSubTitleIndex = -1   // sem legendas portuguesas: nada ligado (como no arranque)
            syncDelayToTrack(-1)
            log("legendas PT: não há para ligar")
            trWaiting = trComing()
            return
        }
        if pt { embeddedPtId = findEmbeddedPt(allowForced: true) } else { embeddedOtherId = findEmbeddedOther(lang, allowForced: true) }
        rememberedId = nil
        player.currentVideoSubTitleIndex = Int32(tid)
        syncDelayToTrack(tid)
        subLangJustSaved = false
        rememberSubChoice(tid)
        log("língua das legendas: ligada a faixa \(tid) (\(TrackMemory.langInPt(lang)))")
    }

    private func noLang() {
        let name = TrackMemory.langInPt(subLang)
        if trComing() {   // não há, mas dá para traduzir: espera-se por ela em vez de voltar ao português
            log("legendas em \(name): não há; a traduzir do inglês")
            notice("Não há legendas em \(name). A traduzir do inglês", seconds: 4)
            trWaiting = true
            subLangJustSaved = false
            return
        }
        log("legendas em \(name): não há (nem baixadas nem embutidas)")
        notice("Não há legendas em \(name) para este título", seconds: 4)
        if subLangJustSaved { saveSubLang(subLangPrev); subLangJustSaved = false }   // a escolha de agora não fica lembrada: não havia
        subLang = TrackMemory.langPt
        AnalysisReport.subLang = subLang
        showLang(TrackMemory.langPt)
    }

    /// descarrega, acerta e liga as legendas da língua que o arranque não descarregou (a lista vem da pesquisa dos addons já feita)
    private func loadExtraLang(_ lang: String) {
        if extraLoading { return }
        let pt = lang == TrackMemory.langPt
        let code = lang.uppercased()
        var list: [SubtitleSync.Found] = []
        if let sr = srAll { for f in sr.of(lang) where !f.ai && list.count < (pt ? SubtitlePre.maxPt : SubtitlePre.maxDe) { list.append(f) } }
        if list.isEmpty { loadedLangs.insert(lang); showLang(lang); return }
        extraLoading = true
        let refs = refStartsAll
        log("legendas \(code): a descarregar \(list.count) (a língua mudou)")
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            let dir = FileManager.default.temporaryDirectory.appendingPathComponent("frameplay-legendas/" + lang, isDirectory: true)
            try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            // ranks próprios (o desenho do app guarda as falas por rank): 100+ alemãs, 200+ portuguesas
            let ok = PlayerWindowController.fetchAll(list, dir: dir, rankBase: pt ? 200 : 1000 + 100 * (SubtitleSync.otherLangs.firstIndex(of: lang) ?? 0))
            let lg = StrBuf().a("alinhamento (\(code)) com \(refs.count) referência(s):")
            _ = SubtitleSync.alignAll(ok, refs, lg)
            DispatchQueue.main.async {
                self?.log(lg.s + "\n  válidas: \(ok.count) de \(list.count)")
                self?.attachExtra(lang, ok)
            }
        }
    }

    private func attachExtra(_ lang: String, _ ok: [SubtitleSync.Cand]) {
        extraLoading = false
        loadedLangs.insert(lang)
        guard !finished else { return }
        let code = lang.uppercased()
        if !ok.isEmpty {
            if lang == TrackMemory.langPt { cands.append(contentsOf: ok) } else { otherCands[lang, default: []].append(contentsOf: ok) }
            let lg = StrBuf().a("ranking das legendas (\(code)):")
            let use = SubtitleSync.rank(ok, Int64(player.media?.length.intValue ?? 0), srcName, lg)
            log(lg.s)
            for (i, c) in use.enumerated() where i < 6 {
                guard let f = c.file else { continue }
                overlayCues[c.rank] = OverlayCues.parse(c.text ?? "")
                let blank = f.deletingLastPathComponent().appendingPathComponent("branco-\(c.rank + 1).srt")
                guard (try? Data("1\n00:00:00,000 --> 00:00:00,001\n\u{200B}\n".utf8).write(to: blank)) != nil else { log("legenda em branco não gravada: não anexo a legenda \(c.rank + 1) (evita texto duplicado)"); continue }
                _ = player.addPlaybackSlave(blank, type: .subtitle, enforce: false)
                addedSubs += 1
                attached.append(c)
                subLabels.append(PlayerWindowController.variantLabel(c, i + 1) + (c.sparse ? " (poucas falas)" : ""))
            }
            log("legendas \(code): \(use.count) no menu")
        }
        showLang(subLang)   // se a pessoa mudou outra vez entretanto, mostra a que ficou
    }

    // ---------- legenda de addon de tradução por IA: em fundo, entra quando chegar ----------
    private var aiSubStarted = false
    private var aiSubPending = false

    private func startAiSubtitle(_ fo: SubtitleSync.Found, dir: URL) {
        guard !aiSubStarted, !finished, let url = URL(string: fo.url) else { return }
        aiSubStarted = true
        aiSubPending = true
        let name = fo.origin.isEmpty ? "IA" : fo.origin
        log("legenda de IA (\(name)): a pedir em segundo plano (até \(Int(AiSubs.totalSeconds)) s, repete respostas provisórias); o filme não espera")
        DispatchQueue.global(qos: .utility).async { [weak self] in
            let t0 = Date()
            let p = AiSubs.fetch(url, cancelled: { self?.finished ?? true })
            DispatchQueue.main.async { self?.aiSubPending = false }
            if p.broken {
                // erro de conta/chave do addon (não é tradução em curso): parou já, nada foi mostrado; fica marcado como mal configurado até a app reiniciar (sem endereço nem chave em lado nenhum)
                AiSubs.markBroken(fo.origin, why: p.why)
                DispatchQueue.main.async {
                    self?.log("legenda de IA (\(name)): \(p.why == AiSubs.planWhy ? AiSubs.planWhy : AiSubs.brokenWhy) (\(p.attempts) pedido(s), \(Int(Date().timeIntervalSince(t0))) s); não volta a ser pedida nesta sessão")
                    if AiSubs.takeWarning() { self?.notice(AiSubs.warningText(name, why: p.why), seconds: 6) }
                }
                return
            }
            guard let body = p.data else { DispatchQueue.main.async { self?.log("legenda de IA (\(name)): não chegou (\(p.why), \(p.attempts) tentativas, \(Int(Date().timeIntervalSince(t0))) s)" + (p.sample != nil ? "; a resposta nunca veio em português, falas: \(AiSubs.sampleCues(p.sample))" : "")) }; return }
            let rankDir = dir.appendingPathComponent("ia", isDirectory: true)
            try? FileManager.default.createDirectory(at: rankDir, withIntermediateDirectories: true)
            guard let c = PlayerWindowController.candFromText(fo, dir: rankDir, rank: 900, text: AiSubs.toPortuguese(SubtitleText.decode([UInt8](body)))) else {
                DispatchQueue.main.async { self?.log("legenda de IA (\(name)): chegou mas não é português") }
                return
            }
            // espera (no máximo 2 min) pelo fim do arranque das outras legendas, para entrar depois delas sem mexer na ordem das faixas
            var waited = 0.0
            while waited < 120 {
                var done = false
                DispatchQueue.main.sync { done = (self?.subsDownloaded ?? true) || (self?.finished ?? true) }
                if done { break }
                Thread.sleep(forTimeInterval: 0.5); waited += 0.5
            }
            let secs = Int(Date().timeIntervalSince(t0))
            DispatchQueue.main.async {
                self?.log("legenda de IA (\(name)): chegou em \(secs) s (\(p.attempts) tentativas)")
                self?.lateAttachAi(c, name: name, tries: 0)
            }
        }
    }

    /** a legenda de IA chegou depois do arranque: junta-a como mais uma faixa (a última) e, se não há nenhuma PT melhor nem escolha da pessoa, ativa-a */
    private func lateAttachAi(_ c: SubtitleSync.Cand, name: String, tries: Int) {
        guard !finished else { return }
        if !subsAttached {
            if tries < 60 { DispatchQueue.main.asyncAfter(deadline: .now() + 1) { [weak self] in self?.lateAttachAi(c, name: name, tries: tries + 1) } }
            return
        }
        if !cands.isEmpty { log("legenda de IA ignorada: entretanto há PT humana"); return }
        if embeddedPtId != nil && findEmbeddedPt(allowForced: false) != nil { log("legenda de IA ignorada: o ficheiro traz PT embutida"); return }   // a "forçada" não conta
        guard let f = c.file else { return }
        let blank = f.deletingLastPathComponent().appendingPathComponent("branco-ia.srt")
        guard (try? Data("1\n00:00:00,000 --> 00:00:00,001\n\u{200B}\n".utf8).write(to: blank)) != nil else { log("legenda de IA: legenda em branco não gravada"); return }
        c.blank = blank
        overlayCues[c.rank] = OverlayCues.parse(c.text ?? "")
        let before = Set(subTracks().map { $0.0 })
        _ = player.addPlaybackSlave(blank, type: .subtitle, enforce: false)
        addedSubs += 1
        attached.append(c)
        cands.append(c)
        subLabels.append("Português (tradução por IA)")
        awaitNewTrack(before: before, tries: 24) { [weak self] id in
            guard let self = self, !self.finished else { return }
            guard let tid = id else { self.log("legenda de IA: o VLC não mostrou a faixa nova"); return }
            if self.subLang != TrackMemory.langPt { return }   // as legendas estão noutra língua: fica só no menu do português
            if self.userPickedSub { self.notice("Legenda traduzida por IA disponível no menu de legendas", seconds: 4); return }
            self.player.currentVideoSubTitleIndex = Int32(tid)
            self.syncDelayToTrack(tid)
            self.notice("Legenda em português (\(name), tradução por IA) pronta", seconds: 4)
        }
    }

    // ---------- tradução no aparelho (tradutor da Apple, macOS 15+): ver MacTradutor ----------
    private var tradutor: MacTradutor?
    private var trLang: String? = nil          // a língua para que se está a traduzir
    private var trAuto = false, trFailed = false   // arrancou sozinha / acabou sem legenda
    private var trWaiting = false              // a pessoa mudou para esta língua e só falta a tradução: liga-se quando chegar

    /// a tradução segue a língua das legendas: uma de cada vez; a que já mostra falas acaba primeiro (fica no menu da língua dela)
    private func tradutorFor(_ lang: String) {
        guard let en = trEnglish, !finished, lang == subLang, lang != trLang, TradutorRegras.target(lang) else { return }
        if trPartial, tradutor?.isRunning ?? false { DispatchQueue.main.asyncAfter(deadline: .now() + 2) { [weak self] in self?.tradutorFor(lang) }; return }
        tradutor?.cancel()
        trCand = nil; trPartial = false; trFailed = false; trAuto = false
        trLang = lang
        startTradutor(en, lang)
    }

    /// há inglesa e a tradução automática desta língua ainda pode chegar
    private func trComing() -> Bool { return trAuto && !trFailed && subLang == trLang && (trCand != nil || canTranslate()) }

    /// a tradução automática acabou sem legenda: se não há mais nada nesta língua, faz-se como sempre (avisa e volta ao português)
    private func trGaveUp(_ lang: String) {
        guard !finished, lang == trLang, !trFailed else { return }
        trFailed = true
        if lang != TrackMemory.langPt && lang == subLang && trCand == nil && subsAttached && loadedLangs.contains(lang) { selectLangBest(lang, tries: 0) }
    }
    private var trCand: SubtitleSync.Cand?
    private var otherVideo = false     // as legendas do título não batem com este vídeo (outro episódio ou outra série)
    private var trPartial = false      // a faixa traduzida ainda está a receber falas
    private var trLines = 0
    private var trHasEnglish = false   // há inglesas nos addons
    private var trAskedTrack = -2      // a faixa que estava ligada quando a pessoa pediu

    private func startTradutor(_ en: [SubtitleSync.Found], _ lang: String) {
        trHasEnglish = !en.isEmpty
        let host = MacTradutor.Host(
            dead: { [weak self] in DispatchQueue.main.sync { self?.finished ?? true } },
            subsAttached: { [weak self] in DispatchQueue.main.sync { self?.subsAttached ?? false } },
            videoBusy: { [weak self] in DispatchQueue.main.sync { guard let s = self else { return false }; return s.player.state == .buffering && !s.player.isPlaying } },
            positionMs: { [weak self] in DispatchQueue.main.sync { guard let s = self else { return 0 }; let t = Int64(s.player.time.intValue); return t > 0 ? t : s.startMs } },
            ptAvailable: { [weak self] in DispatchQueue.main.sync { guard let s = self else { return true }; return s.candsOf(lang).contains { $0 !== s.trCand } } },
            embeddedPtFull: { [weak self] in DispatchQueue.main.sync { guard let s = self else { return true }; return lang == TrackMemory.langPt ? s.embeddedPtId != nil && s.findEmbeddedPt(allowForced: false) != nil : s.findEmbeddedOther(lang, allowForced: false) != nil } },
            titleId: { [weak self] in DispatchQueue.main.sync { self?.metaId ?? "" } },
            fileId: { [weak self] in DispatchQueue.main.sync { self?.srcHash ?? self?.srcName ?? "" } },
            videoURL: { [weak self] in DispatchQueue.main.sync { self?.url ?? URL(fileURLWithPath: "/") } },
            fetchText: { PlayerWindowController.fetchText($0) },
            log: { [weak self] m in DispatchQueue.main.async { self?.log(m) } },
            notice: { [weak self] m, secs in DispatchQueue.main.async { self?.notice(m, seconds: secs) } },
            makeSession: { [weak self] offscreen in
                guard let v = self?.window?.contentView else { return nil }
                return AppleTranslator.Session.create(attachedTo: v, lang: lang, offscreen: offscreen)
            },
            deliver: { [weak self] r in
                guard let s = self else { return }
                s.lateAttachTr(r)
                if !r.partial { NuvemLegendas.send(key: gfTestArg("--gf-test-nuvem-chave") ?? s.flow.x.conta, title: s.metaId, lang: lang, file: (s.otherVideo ? "!" : "") + (s.srcHash ?? s.srcName ?? ""), srt: r.srt, log: { [weak s] m in s?.log(m) }) }
            },
            report: { [weak self] body, result in
                guard let s = self else { return }
                if result != "arrancou" && result != "nao_precisa" { DispatchQueue.main.async { s.trGaveUp(lang) } }
                AnalysisReport.send(origin: "traducao_aparelho", result: result, reason: "", scale: 1, offsetMs: 0, z: 0, subSource: "traducao", fpsHint: "", url: s.url,
                                    durationMs: Int(s.player.media?.length.intValue ?? 0), attempt: 1, engineBody: body)
            },
            manualFailed: { [weak self] why in DispatchQueue.main.async { guard let s = self, !s.finished else { return }; s.notice(why, seconds: 5) } })
        tradutor = MacTradutor(host: host, english: en, lang: lang)
        // desligada nas definições: não arranca sozinha, mas o pedido no menu de legendas funciona
        trAuto = TradutorRegras.settingOn(flow.x.traducao)
        if trAuto { tradutor?.start() } else { log("tradução no aparelho: desligada nas definições") }
    }

    /// há uma inglesa para traduzir e ainda não há tradução deste título
    private func canTranslate() -> Bool {
        guard tradutor != nil, trCand == nil, subsAttached, AppleTranslator.exists, subLang == trLang else { return false }
        return trHasEnglish || subTracks().contains { id, name in
            let n = name.lowercased()
            return id != -1 && !isDownloaded(id) && (n.contains("english") || n.contains("ingl")) && !n.contains("forced") && !n.contains("sign") && !n.contains("song")
        }
    }

    @objc private func translatePicked() {
        guard canTranslate(), let t = tradutor, !t.busy else { return }
        trAskedTrack = Int(player.currentVideoSubTitleIndex)
        t.request()
        notice("A traduzir do inglês. O filme pode continuar", seconds: 4)
    }

    /// mais falas traduzidas para a faixa que já está no leitor: troca o texto sem tocar na faixa nem no que está no ecrã
    private func growTr(_ r: MacTradutor.Result) {
        guard let c = trCand else { return }
        trLines = r.translated
        // ler milhares de falas não se faz na thread do ecrã
        trQueue.async { [weak self] in
            let last = SubtitleText.lastCueEnd(r.srt), cues = OverlayCues.parse(r.srt)
            DispatchQueue.main.async { self?.grownTr(r, c, last, cues) }
        }
    }

    private let trQueue = DispatchQueue(label: "gf-traducao", qos: .utility)

    private func grownTr(_ r: MacTradutor.Result, _ c: SubtitleSync.Cand, _ last: Int64, _ cues: OverlayCues) {
        guard !finished else { return }
        c.text = r.srt
        c.rawText = r.srt
        c.lastMs = last
        overlayCues[c.rank] = cues
        if r.partial { return }
        trPartial = false   // completa: a partir daqui o acerto pelo áudio pode usá-la
        log("tradução no aparelho: completa (\(r.translated) falas, \(r.translateMs / 1000) s)")
        reportTr(r)
    }

    private func reportTr(_ r: MacTradutor.Result) {
        AnalysisReport.send(origin: "traducao_aparelho", result: "ok", reason: r.source.rawValue, scale: 1, offsetMs: 0, z: 0, subSource: "traducao", fpsHint: "", url: url,
                            durationMs: Int(player.media?.length.intValue ?? 0), attempt: 1, engineBody: MacTradutor.reportBody(r, problem: nil, t0: Date()))
    }

    /// o sincronizador recusou a PT ativa: conta como recusada; se foram todas, a tradução é último recurso válido
    private func tradutorPtRefused() {
        guard let t = tradutor, let ac = candForTrack(Int(player.currentVideoSubTitleIndex)), ac !== trCand else { return }
        t.ptNotConfirmed(ac, ptCandidates: candsOf(t.lang).filter { $0 !== trCand }.count)
    }

    /// a tradução ficou pronta: junta-a como mais uma faixa ("PT-BR (tradução no aparelho)") e, se não há PT melhor nem escolha da pessoa, ativa-a
    private func lateAttachTr(_ r: MacTradutor.Result, tries: Int = 0) {
        guard !finished else { return }
        if !subsAttached {
            if tries < 60 { DispatchQueue.main.asyncAfter(deadline: .now() + 1) { [weak self] in self?.lateAttachTr(r, tries: tries + 1) } }
            return
        }
        let lang = r.lang
        if lang != trLang { return }   // entretanto passou-se a traduzir para outra língua
        if trCand != nil { if trPartial && (!r.partial || r.translated >= trLines) { growTr(r) }; return }
        if !r.forced && !r.manual && candsOf(lang).contains(where: { $0 !== trCand }) { log("tradução no aparelho: ignorada, entretanto há PT"); return }
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("frameplay-legendas/tr-" + lang, isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let fo = SubtitleSync.Found("traducao:" + r.engineId, r.hashMatch, TradutorRegras.code(lang))
        fo.origin = "Tradução no aparelho"
        guard let c = PlayerWindowController.candFromText(fo, dir: dir, rank: lang == TrackMemory.langPt ? 901 : 910 + (SubtitleSync.otherLangs.firstIndex(of: lang) ?? 0), text: r.srt), let f = c.file else { log("tradução no aparelho: o resultado não passou como legenda em \(TrackMemory.langInPt(lang))"); return }
        let blank = f.deletingLastPathComponent().appendingPathComponent("branco-tr.srt")
        guard (try? Data("1\n00:00:00,000 --> 00:00:00,001\n\u{200B}\n".utf8).write(to: blank)) != nil else { log("tradução no aparelho: legenda em branco não gravada"); return }
        c.blank = blank
        trCand = c
        trPartial = r.partial
        trLines = r.translated
        overlayCues[c.rank] = OverlayCues.parse(c.text ?? "")
        let before = Set(subTracks().map { $0.0 })
        _ = player.addPlaybackSlave(blank, type: .subtitle, enforce: false)
        addedSubs += 1
        attached.append(c)
        if lang == TrackMemory.langPt { cands.append(c) } else { otherCands[lang, default: []].append(c) }
        subLabels.append(TradutorRegras.label(lang))
        log("tradução no aparelho: faixa \"\(TradutorRegras.label(lang))\" pronta (fonte \(r.source.rawValue), \(r.partial ? "primeiras " : "")\(r.translated) falas, \(r.translateMs / 1000) s" + (r.cached ? ", da cache" : "") + ")")
        if !r.partial { reportTr(r) }
        awaitNewTrack(before: before, tries: 24) { [weak self] id in
            guard let self = self, !self.finished else { return }
            guard let tid = id else { self.log("tradução no aparelho: o VLC não mostrou a faixa nova"); return }
            if self.subLang != lang { self.log("tradução no aparelho: pronta, mas as legendas estão em \(TrackMemory.langInPt(self.subLang)) (fica escondida)"); return }
            if r.manual && Int(self.player.currentVideoSubTitleIndex) == self.trAskedTrack { self.userPickedSub = true; self.log("tradução pedida: ligada (faixa \(tid))") }
            else if (self.userPickedSub || r.manual) && !self.trWaiting { self.notice("Legenda traduzida no aparelho disponível no menu de legendas", seconds: 4); return }
            self.trWaiting = false
            self.player.currentVideoSubTitleIndex = Int32(tid)
            self.syncDelayToTrack(tid)
            self.notice("Legenda em \(lang == TrackMemory.langPt ? "português do Brasil" : TrackMemory.langInPt(lang)) (tradução no aparelho) pronta", seconds: 4)
        }
    }

    /** legenda PT/BR que veio dentro do arquivo (a primeira que não seja "forçada"); nil se não houver.
        allowForced=false: ignora a faixa "forçada" (só traduz falas estrangeiras; escolhê-la no lugar da legenda completa deixaria o filme sem diálogo legendado) */
    private func findEmbeddedPt(allowForced: Bool) -> Int? {
        var forced: Int? = nil
        for (id, name) in subTracks() where id != -1 && isPortuguese(name) {
            if embeddedKnown && !embeddedSubs.contains(id) { continue }
            let n = name.lowercased()
            if n.contains("forced") || n.contains("forçad") || n.contains("forcad") || n.contains("foreign") {
                if forced == nil { forced = id }
                continue
            }
            return id
        }
        return allowForced ? forced : nil
    }

    private static let deRegex = try? NSRegularExpression(pattern: "deutsch|german|alem[aã]o|\\bger\\b|\\bdeu\\b|\\bde[-_ ](de|at|ch)\\b", options: .caseInsensitive)
    /** o nome que o VLC dá à faixa diz que é alemã (Deutsch, German, ger, deu, de-DE...) */
    private func isGerman(_ s: String) -> Bool {
        guard let r = PlayerWindowController.deRegex else { return false }
        return r.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)) != nil || EpisodeFlow.langOfTrackName(s) == "de"
    }

    private static let langRegex: [String: NSRegularExpression] = [
        "es": "spanish|espa[nñ]ol|castellano|\\bspa\\b|\\bes[-_ ](es|419|mx)\\b",
        "fr": "french|fran[cç]ais|franc[eê]s|\\bfre\\b|\\bfra\\b|\\bfr[-_ ](fr|ca)\\b",
        "it": "italian|italiano|\\bita\\b|\\bit[-_ ]it\\b",
        "en": "(?<![\\p{L}])(en|eng|english|ingl[eê]s)(?![\\p{L}])",
    ].compactMapValues { try? NSRegularExpression(pattern: $0, options: .caseInsensitive) }
    /** o nome da faixa diz que é desta língua ("de", "en", "es", "fr" ou "it"; "pt" = português) */
    private func isTrackLang(_ lang: String, _ s: String) -> Bool {
        if lang == "de" { return isGerman(s) }
        guard lang != TrackMemory.langPt, let r = PlayerWindowController.langRegex[lang] else { return isPortuguese(s) }
        return r.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)) != nil
    }

    /** legenda de outra língua que veio dentro do arquivo (a primeira que não seja "forçada"); nil se não houver. Mesma regra da PT, pela língua da faixa */
    private func findEmbeddedOther(_ lang: String, allowForced: Bool) -> Int? {
        if lang == TrackMemory.langPt { return nil }
        var forced: Int? = nil
        for (id, name) in subTracks() where id != -1 && isTrackLang(lang, name) {
            if embeddedKnown && !embeddedSubs.contains(id) { continue }
            let n = name.lowercased()
            if n.contains("forced") || n.contains("forçad") || n.contains("forcad") || n.contains("foreign") || n.contains("erzwungen") {
                if forced == nil { forced = id }
                continue
            }
            return id
        }
        return allowForced ? forced : nil
    }

    /** as faixas de legenda do VLC: (id, nome) */
    private func subTracks() -> [(Int, String)] {
        let names = (player.videoSubTitlesNames as? [String]) ?? []
        let ids = (player.videoSubTitlesIndexes as? [NSNumber])?.map { $0.intValue } ?? []
        var out: [(Int, String)] = []
        for (i, id) in ids.enumerated() where i < names.count { out.append((id, names[i])) }
        return out
    }

    /** liga as legendas baixadas: as alinhadas à referência primeiro; a legenda PT embutida no arquivo (se houver) fica ativa */
    private func attachReadySubs() {
        guard startedPlaying, subsDownloaded, !subsAttached, !finished else { return }
        let len = Int64(player.media?.length.intValue ?? 0)
        // espera um pouco depois do play, e a duração aparecer (até ~13 s)
        let since = Date().timeIntervalSince(playingSince)
        if since < 1.5 { return }
        if len <= 0 && since < 13 { return }
        subsAttached = true
        embeddedKnown = true
        embeddedSubs = Set(subTracks().map { $0.0 })
        // a faixa embutida "forçada" só vale se não houver NENHUMA legenda baixada para mostrar no lugar dela
        embeddedPtId = findEmbeddedPt(allowForced: cands.isEmpty)
        embeddedOtherId = findEmbeddedOther(mainLang, allowForced: candsOf(mainLang).isEmpty)
        let otherMainNow = mainLang != TrackMemory.langPt
        let showNow = mainLang == subLang   // a língua do arranque ainda é a escolhida (senão as baixadas entram sem se ligar)
        let pool = candsOf(mainLang)
        let embId: Int? = !showNow ? nil : otherMainNow ? embeddedOtherId : embeddedPtId
        log("legenda \(mainLang.uppercased()) embutida: " + (embId == nil ? "não há" : "faixa \(embId ?? -1)"))
        diagEmb = embId == nil ? "" : refTrusted ? "PT embutida mantida (há referência confiável do hash; o texto embutido não é lido)"
            : "PT embutida mantida, sem validação (sem referência de tempo confiável)"
        if pool.isEmpty { onMainAttached(); return }
        let lg = StrBuf().a("ranking das legendas:")
        let use = SubtitleSync.rank(pool, len, srcName, lg)
        log(lg.s)
        let embeddedFirst = embId != nil
        for (i, c) in use.enumerated() where i < 6 {
            guard let f = c.file else { continue }
            // o VLC recebe uma legenda EM BRANCO (mesma faixa no menu); o texto verdadeiro é desenhado pelo app (SubOverlay)
            overlayCues[c.rank] = OverlayCues.parse(c.text ?? "")
            let blank = f.deletingLastPathComponent().appendingPathComponent("branco-\(c.rank + 1).srt")
            let blankText = "1\n00:00:00,000 --> 00:00:00,001\n\u{200B}\n"
            // a legenda em branco é o que impede o VLC de desenhar o texto (o app o desenha): se não deu para gravá-la NÃO se anexa a legenda de verdade
            // (antes caía no arquivo real e o texto saía duas vezes: a do VLC e a do app)
            guard (try? Data(blankText.utf8).write(to: blank)) != nil else { log("legenda em branco não gravada: não anexo a legenda \(c.rank + 1) (evita texto duplicado)"); continue }
            let slave = blank
            _ = player.addPlaybackSlave(slave, type: .subtitle, enforce: i == 0 && !embeddedFirst && showNow)
            addedSubs += 1
            attached.append(c)
            subLabels.append(PlayerWindowController.variantLabel(c, subLabels.count + 1) + (c.aligned ? (c.pieced ? " (sincronizada por partes)" : " (sincronizada)") : c.consensus ? " (consenso)" : c.hashMatch ? " (do hash)" : "") + (c.fixed ? " (corrigida)" : "") + (c.sparse ? " (poucas falas)" : ""))
        }
        if embeddedFirst && !userPickedSub, let id = embId { player.currentVideoSubTitleIndex = Int32(id) }
        if let f = use.first {
            let pick: String = embeddedFirst ? "embutida (faixa \(embId ?? -1))" : "candidata #\(f.rank)"
            log("escolhida: " + pick + "; melhor baixada: #\(f.rank) alinhada=\(f.aligned) nota=" + J.fmt(f.alignScore, 2) + " deslocamento=\(f.alignOffsetMs)ms hash=\(f.hashMatch) corrigida=\(f.fixed); \(addedSubs) no menu")
        }
        syncDelayToTrack(embeddedFirst && !userPickedSub ? (embId ?? -1) : Int(player.currentVideoSubTitleIndex))
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) { [weak self] in
            guard let self = self, !self.finished else { return }
            if embeddedFirst && !self.userPickedSub && self.mainLang == self.subLang, let id = embId { self.player.currentVideoSubTitleIndex = Int32(id) }
            self.applyRemembered(force: true)
            self.syncDelayToTrack(Int(self.player.currentVideoSubTitleIndex))
        }
        // a legenda baixada escolhida por addPlaybackSlave pode demorar a ficar ativa: confere de novo
        DispatchQueue.main.asyncAfter(deadline: .now() + 4) { [weak self] in
            guard let self = self, !self.finished else { return }
            self.applyRemembered(force: true)
            self.syncDelayToTrack(Int(self.player.currentVideoSubTitleIndex))
        }
        onMainAttached()
    }

    /** liga a PT/BR que vier dentro do arquivo (vem perfeitamente sincronizada); se não houver nada em português, desliga */
    private func selectEmbeddedPortuguese() {
        guard !embeddedCheckDone, !finished else { return }
        embeddedCheckDone = true
        let otherNow = subLang != TrackMemory.langPt
        if let id = otherNow ? findEmbeddedOther(subLang, allowForced: candsOf(subLang).isEmpty && !subsDownloaded) : findEmbeddedPt(allowForced: cands.isEmpty && !subsDownloaded) {
            if otherNow { embeddedOtherId = id } else { embeddedPtId = id }
            if !userPickedSub { player.currentVideoSubTitleIndex = Int32(id); syncDelayToTrack(id) }
            return
        }
        if addedSubs > 0 { return }
        player.currentVideoSubTitleIndex = -1
    }

    private func greyItem(_ pt: String) -> NSMenuItem {
        let text = Textos.t(pt)
        let it = NSMenuItem(title: text, action: nil, keyEquivalent: "")
        it.isEnabled = false
        it.attributedTitle = NSAttributedString(string: text, attributes: [
            .foregroundColor: NSColor.secondaryLabelColor, .font: NSFont.systemFont(ofSize: 11)])
        return it
    }

    /** qualificadores de uma faixa embutida, pelo nome que o VLC mostra */
    private func embeddedQualifiers(_ name: String) -> [String] {
        let n = name.lowercased()
        var q: [String] = []
        if n.contains("forced") || n.contains("forçad") || n.contains("forcad") || n.contains("foreign") { q.append("forçada") }
        if n.contains("sdh") || n.contains("hearing") || n.contains("surdos") { q.append("SDH") }
        if n.contains("brazil") || n.contains("brasil") || n.contains("pt-br") || n.contains("pt_br") || n.contains("pob") { q.append("PT-BR") }
        return q
    }

    /** as linhas da lista de legendas: (título, id da faixa); só nomes limpos, sem sufixos técnicos */
    private func subtitleRows() -> [(String, Int)] {
        var rows: [(String, Int)] = []
        var nDown = 0, nEmb = 0
        let shown = subLang
        for (id, name) in subTracks() {
            if id == -1 { rows.append(("Desativado", id)); continue }
            if isDownloaded(id) {
                nDown += 1
                if nDown - 1 < attached.count && !candVisible(attached[nDown - 1]) { continue }   // as da outra língua não aparecem (em português todas as de antes aparecem como sempre)
                let virt = nDown - 1 < attached.count && (attached[nDown - 1].url ?? "").hasPrefix("emb:")
                let tr = nDown - 1 < attached.count && (attached[nDown - 1].url ?? "").hasPrefix("traducao:")
                let rowLang = nDown - 1 < attached.count ? SubtitleSync.otherLangOf(attached[nDown - 1].lang) : "pt"
                rows.append((tr ? (rowLang == "pt" ? "Português do Brasil" : TrackMemory.langName(rowLang)) + " (tradução no aparelho)" : virt ? "\(TrackMemory.langName(rowLang)) (do vídeo, sincronizável)" : "\(TrackMemory.langName(rowLang)) \(nDown)", id))
            } else if isTrackLang(shown, name) {
                nEmb += 1
                let q = embeddedQualifiers(name)
                rows.append((TrackMemory.langName(shown) + " (do vídeo) \(nEmb)" + (q.isEmpty ? "" : " (" + q.joined(separator: ", ") + ")"), id))
            }
        }
        return rows
    }

    private func menuAction(_ title: String, _ sel: Selector, tag: Int = 0, enabled: Bool = true) -> NSMenuItem {
        let it = NSMenuItem(title: Textos.t(title), action: sel, keyEquivalent: "")
        it.target = self
        it.tag = tag
        it.isEnabled = enabled
        return it
    }

    /** o menu do botão "Legendas": lista de faixas, sincronização automática e ajuste manual */
    private func buildSubtitleMenu() -> NSMenu {
        let current = Int(player.currentVideoSubTitleIndex)
        let rows = subtitleRows()
        let menu = NSMenu()
        menu.autoenablesItems = false
        log("menu de legendas: \(diagId) · hash \(diagHash) · referência \(diagRef.isEmpty ? "…" : diagRef)" + (diagEmb.isEmpty ? "" : " · " + diagEmb))
        // 0) língua das legendas (português é a omissão)
        if !langChoices.contains(subLang) { langChoices.append(subLang) }   // o áudio alemão pode ter mudado a língua depois de abrir
        for (i, lang) in langChoices.enumerated() where langChoices.count > 1 {
            let it = menuAction("Língua: " + TrackMemory.langName(lang), #selector(pickSubLang(_:)), tag: i)
            it.title = Textos.t("Língua:") + " " + TrackMemory.langName(lang)   // cada língua com o próprio nome, como no telemóvel
            it.state = subLang == lang ? .on : .off
            menu.addItem(it)
        }
        if langChoices.count > 1 { menu.addItem(NSMenuItem.separator()) }
        // 1) lista de faixas
        if rows.count <= 1 {
            for (title, id) in rows {
                let item = menuAction(title, #selector(pickSubtitle(_:)), tag: id)
                item.state = current == id ? .on : .off
                menu.addItem(item)
            }
            let otherNone = subLang != TrackMemory.langPt
            let inLang = TrackMemory.langInPt(subLang)
            menu.addItem(greyItem(!subsDownloaded || !loadedLangs.contains(subLang) ? "A procurar legendas em \(inLang)…" : aiSubPending && !otherNone ? "A preparar a legenda traduzida por IA… pode demorar alguns minutos" : trComing() ? "Não há legendas em \(inLang). A traduzir do inglês…" : "Não há legendas em \(inLang)"))
        } else {
            for (title, id) in rows {
                let item = menuAction(title, #selector(pickSubtitle(_:)), tag: id)
                item.state = current == id ? .on : .off
                menu.addItem(item)
            }
        }
        if canTranslate() {
            menu.addItem(tradutor?.busy ?? false ? greyItem("A traduzir do inglês…") : menuAction("Traduzir do inglês", #selector(translatePicked)))
        } else if trPartial {
            menu.addItem(greyItem("A traduzir o resto da legenda…"))
        }
        // 2) sincronização automática (só com legenda baixada ativa)
        menu.addItem(NSMenuItem.separator())
        let active = candForTrack(current)
        syncMenuItem = nil
        if autoRunning {
            let it = menuAction(syncStatusText(), #selector(autoSyncPicked), enabled: false)
            syncMenuItem = it
            menu.addItem(it)
        } else if let live = audioAuto?.liveStatus() {
            // a análise automática (a que começa sozinha ao abrir o filme) também aparece: antes o menu não dizia nada
            let it = menuAction("Sincronização automática: " + live.prefix(1).lowercased() + live.dropFirst(), #selector(autoSyncPicked), enabled: false)
            syncMenuItem = it
            menu.addItem(it)
        } else if current != -1 {
            menu.addItem(menuAction("Sincronizar automaticamente", #selector(autoSyncPicked)))
            if active == nil { menu.addItem(greyItem("Legenda do vídeo: o app lê o texto dela antes de sincronizar")) }
        } else {
            menu.addItem(menuAction("Sincronizar automaticamente", #selector(autoSyncPicked), enabled: false))
            menu.addItem(greyItem("Escolha uma legenda em português para usar"))
        }
        // 3) ajuste manual
        menu.addItem(NSMenuItem.separator())
        menu.addItem(greyItem("Ajuste manual"))
        let canAdjust = current != -1
        for (t, d) in [("\u{2212}10 s", -10000), ("\u{2212}5 s", -5000), ("\u{2212}1 s", -1000), ("+1 s", 1000), ("+5 s", 5000), ("+10 s", 10000)] {
            menu.addItem(menuAction(t, #selector(manualDelta(_:)), tag: d, enabled: canAdjust))
        }
        menu.addItem(menuAction("Repor", #selector(manualReset), enabled: canAdjust))
        menu.addItem(greyItem("Atraso: " + (subDelayMs == 0 ? "0,0 s" : SubtitleSync.signedSecs(Int64(subDelayMs))) + " · \u{2212} mais cedo, + mais tarde"))
        // 4) tamanho da letra (vale para as legendas que o app desenha; a legenda embutida no vídeo, ainda não lida, tem o tamanho do arquivo)
        menu.addItem(NSMenuItem.separator())
        menu.addItem(greyItem("Tamanho da letra (teclas \u{2212} e +)"))
        for (i, st) in SubtitleOverlayView.sizeSteps.enumerated() {
            let it = menuAction(st.0, #selector(pickSubSize(_:)), tag: i)
            it.state = i == subSizeIndex ? .on : .off
            menu.addItem(it)
        }
        menu.addItem(NSMenuItem.separator())
        menu.addItem(menuAction("Reportar um problema…", #selector(reportProblem)))
        menu.addItem(greyItem("FramePlay " + AnalysisReport.displayVersion()))
        return menu
    }

    /** o texto do item do menu enquanto o botão sincroniza ("A sincronizar… 37 s (trecho 2 de 3)"): atualizado a cada segundo MESMO com o menu aberto */
    private func syncStatusText() -> String {
        let el = Int(Date().timeIntervalSince(autoStartedAt))
        return "\(autoCtx.what) \(el) s\(autoProgress)"
    }

    /** chamado a cada segundo: mantém vivo o item do menu aberto (o NSMenu não se reconstrói sozinho) */
    private func refreshSyncMenuItem() {
        guard let it = syncMenuItem else { return }
        if autoRunning { it.title = Textos.t(syncStatusText()) }
        else if let live = audioAuto?.liveStatus() { it.title = Textos.t("Sincronização automática: " + live.prefix(1).lowercased() + live.dropFirst()) }
        else { it.title = Textos.t(autoDoneText.isEmpty ? "Sincronizar automaticamente" : autoDoneText); it.isEnabled = false; syncMenuItem = nil }
    }

    /** «Reportar um problema»: o estado do leitor agora e o registo recente, enviados na hora ao servidor de relatórios */
    @objc private func reportProblem() {
        let t = Int64(player.time.intValue), len = Int64(player.media?.length.intValue ?? 0)
        var b = "PEDIDO PELO UTILIZADOR (menu de legendas)\n"
        b += "título \(metaId) «\(titleText)»\n"
        b += "posição \(format(max(0, t))) de \(format(max(0, len))) | a tocar=\(player.isPlaying)\n"
        b += "legenda: faixa \(player.currentVideoSubTitleIndex) | atraso \(subDelayMs) ms | áudio faixa \(player.currentAudioTrackIndex)\n"
        b += "perfil=\(AnalysisReport.perfil) lingua=\(subLang) audio=\(AnalysisReport.audioLang)\n"
        b += redeLine() + "\n"
        b += "fonte_lenta: aviso=\(slowShownFlag ? "sim" : "nao") trocou=\(slowSwapped ? "sim" : "nao")\n"
        PlayerWindowController.ringLock.lock()
        let recent = PlayerWindowController.ring.suffix(160).joined(separator: "\n")
        PlayerWindowController.ringLock.unlock()
        b += "\nregisto recente:\n" + recent
        log("REPORTE: o utilizador pediu, a enviar")
        AnalysisReport.userReport(b) { [weak self] ok in
            self?.notice(ok ? "Obrigado! O relatório foi enviado." : "Não foi possível enviar agora. Tenta outra vez.", seconds: 4)
        }
    }

    @objc private func chooseSubtitles(_ sender: NSButton) {
        let menu = buildSubtitleMenu()
        // o menu aberto não se reconstrói: um relógio (modo comum, corre durante o menu) atualiza o item "A sincronizar… N s" e o resultado
        menuLiveTimer?.invalidate()
        let lt = Timer(timeInterval: 1.0, repeats: true) { [weak self] _ in self?.refreshSyncMenuItem() }
        RunLoop.main.add(lt, forMode: .common)
        menuLiveTimer = lt
        menu.popUp(positioning: nil, at: NSPoint(x: 0, y: sender.bounds.height + 4), in: sender)
        menuLiveTimer?.invalidate()
        menuLiveTimer = nil
        syncMenuItem = nil
        showControls()
    }

    @objc private func manualDelta(_ item: NSMenuItem) { manualAdjust(item.tag) }
    @objc private func manualReset() { manualAdjust(nil) }
    /** ajuste manual (delta em ms; nil = repor): vale por fonte+legenda como sempre e ganha da sincronização automática */
    private func manualAdjust(_ delta: Int?) {
        if Int(player.currentVideoSubTitleIndex) == -1 { notice("Escolha uma legenda primeiro"); return }
        if let d = delta { changeSubDelay(d, reset: false) } else { changeSubDelay(0, reset: true) }
        notice(delayLabel())
    }

    // ---------- sincronização automática (motor pluggable: ver AutoSync.swift) ----------
    // O toque em Sincronizar (botão da barra ou item do menu de legendas) SEMPRE termina numa resposta visível dentro de autoBudgetS segundos:
    //   "Legenda sincronizada (+X,X s)" | "Legenda já estava certa" | "Não consegui confirmar pelo áudio — ajusta à mão" (e o painel do ajuste manual abre sozinho).
    // Nunca ignora o toque em silêncio (durante uma análise responde "já estou a sincronizar"), nunca usa o resultado guardado (sempre analisa de novo)
    // e funciona também com a legenda embutida no MKV (o texto dela é lido pelo índice do arquivo, ver EmbeddedSubs.swift).
    private struct AutoCtx {
        var track = -1
        var edits = 0
        var delayAtStart = 0
        var source = "externa"
        var what = "A sincronizar…"
    }

    /** ponto único para ligar outro motor (por exemplo o do áudio) */
    private func makeAutoEngine() -> AutoSyncEngine {
        let ref = RefAutoSyncEngine(refs: refStartsAll, others: cands)
        guard let a = audioAuto else { return ref }
        // primeiro a referência/consenso de sempre; depois o áudio confere e, se tem certeza, corrige
        // o motor tem prazo próprio, 15 s mais curto que o do botão: acaba ele mesmo com a resposta (e o relatório) antes de o cronômetro do botão desistir
        let engineBudgetMs = Int(max(20.0, PlayerWindowController.autoBudgetS - 15.0) * 1000)
        return a.chain(ref: ref, url: url, durationMs: Int(player.media?.length.intValue ?? 0), budgetMs: engineBudgetMs)
    }

    @objc private func autoSyncPicked() { runAutoSync() }

    private func runAutoSync() {
        if finished { return }
        if autoRunning {
            let s = Int(Date().timeIntervalSince(autoStartedAt))
            notice("Já estou a sincronizar… \(s) s\(autoProgress)", seconds: 4)
            return
        }
        if !startedPlaying { notice("O vídeo ainda está a carregar. Tenta de novo daqui a pouco.", seconds: 5); return }
        let track = Int(player.currentVideoSubTitleIndex)
        if track == -1 { notice("Escolhe uma legenda em português (botão Legendas) e toca em Sincronizar de novo.", seconds: 6); return }
        if !subsAttached { notice("Ainda estou a preparar as legendas. Tenta de novo daqui a pouco.", seconds: 5); return }
        if trPartial, candForTrack(track) === trCand { notice("Ainda estou a traduzir o resto da legenda. Tenta de novo daqui a pouco.", seconds: 5); return }
        autoAttempts += 1
        autoGen += 1
        let gen = autoGen
        autoRunning = true
        autoStartedAt = Date()
        autoProgress = ""
        autoCtx = AutoCtx()
        autoCtx.track = track
        if let c = candForTrack(track), !c.origin.isEmpty { autoCtx.source = AnalysisAddons.sourceLabel(origin: c.origin) }
        autoCtx.edits = userEdits
        autoCtx.delayAtStart = subDelayMs
        log("sincronização: toque #\(autoAttempts) faixa=\(track) atraso=\(subDelayMs) ms (sempre analisa de novo; limite \(Int(PlayerWindowController.autoBudgetS)) s)")
        let t = Timer(timeInterval: 1.0, repeats: true) { [weak self] _ in self?.autoTick(gen) }
        RunLoop.main.add(t, forMode: .common)
        autoTicker?.invalidate()
        autoTicker = t
        showAutoProgress()
        if let active = candForTrack(track) {
            beginAnalysis(active, track, gen)
        } else {
            beginEmbedded(track, gen)
        }
    }

    private func showAutoProgress() {
        let el = Int(Date().timeIntervalSince(autoStartedAt))
        noticeLabel.stringValue = Textos.t("  \(autoCtx.what) \(el) s\(autoProgress)  ")
        noticeLabel.isHidden = false
        noticeUntil = Date().addingTimeInterval(3)
    }

    /** a cada segundo: mantém o aviso "A sincronizar… N s" na tela e desiste ao passar do limite (nunca fica rodando para sempre) */
    private func autoTick(_ gen: Int) {
        guard gen == autoGen, autoRunning, !finished else { autoTicker?.invalidate(); autoTicker = nil; return }
        let el = Date().timeIntervalSince(autoStartedAt)
        if el >= PlayerWindowController.autoBudgetS {
            autoGen += 1                    // o resultado que chegar depois é descartado
            audioAuto?.cancelButton()
            log("sincronização: tempo esgotado (\(Int(el)) s): desisto e entrego o ajuste manual")
            concludeAutoSync("tempo_esgotado", "passou de \(Int(PlayerWindowController.autoBudgetS)) s sem terminar (rede lenta, o filme ainda a carregar ou o servidor não responde)", res: nil,
                             msg: "Não consegui confirmar pelo áudio \u{2014} ajusta à mão",
                             manual: "Demorou demais a ouvir o filme (rede lenta ou o filme ainda a carregar). Ajuste à mão ou toque em Sincronizar de novo mais tarde.")
            return
        }
        showAutoProgress()
        refreshSyncMenuItem()
    }

    /** o fim de uma tentativa: aviso visível, relatório anônimo (ntfy) e, se não deu para confirmar, o painel do ajuste manual */
    private func concludeAutoSync(_ label: String, _ reason: String, res: AutoSyncResult?, msg: String, manual: String?) {
        autoTicker?.invalidate()
        autoTicker = nil
        autoRunning = false
        autoDoneText = msg
        refreshSyncMenuItem()
        log("sincronização: resultado=\(label) motivo=\(reason) em \(Int(Date().timeIntervalSince(autoStartedAt))) s")
        if let rep = res?.report, !rep.isEmpty { log("ANALISE do botão (motor)\n" + rep) }
        notice(msg, seconds: 8)
        AnalysisReport.send(origin: "botao_sincronizar", result: label, reason: reason, scale: res?.scale ?? 1.0, offsetMs: res?.offsetMs ?? 0, z: res?.z ?? 0,
                            subSource: autoCtx.source, fpsHint: AnalysisReport.fpsHint(res?.scale ?? 1.0), url: url, durationMs: Int(player.media?.length.intValue ?? 0),
                            attempt: autoAttempts, engineBody: res?.report ?? "", addonInfo: addonInfo + AiSubs.reportLines())
        if let m = manual, !finished {
            syncReason = m
            showSyncPanel()
        }
    }

    /** a análise pelo áudio (a referência primeiro, depois o áudio) numa fila à parte; o vídeo continua a tocar */
    private func beginAnalysis(_ active: SubtitleSync.Cand, _ track: Int, _ gen: Int) {
        guard gen == autoGen, autoRunning, !finished else { return }
        autoCtx.track = track
        autoCtx.what = "A sincronizar…"
        autoCtx.delayAtStart = subDelayMs
        autoCtx.edits = userEdits
        let delayAtStart = subDelayMs
        let now = Int64(player.time.intValue)
        let eng = makeAutoEngine()
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            let r = eng.sync(active: active, videoTimeMs: now, currentDelayMs: delayAtStart)
            DispatchQueue.main.async { self?.finishAutoSync(r, gen) }
        }
    }

    private func finishAutoSync(_ res: AutoSyncResult, _ gen: Int) {
        guard gen == autoGen, autoRunning else { log("sincronização: resultado de uma tentativa antiga (já respondida) descartado"); return }
        if finished { autoRunning = false; return }
        log("sincronização automática: status=\(res.status) atraso=\(res.delayMs) ms escala=\(res.scale) (\(res.note))")
        if Int(player.currentVideoSubTitleIndex) != autoCtx.track {
            concludeAutoSync("descartado", "a legenda foi trocada durante a análise", res: res, msg: "A legenda mudou durante a análise. Toca em Sincronizar de novo.", manual: nil)
            return
        }
        if userEdits != autoCtx.edits {
            concludeAutoSync("descartado", "o usuário mexeu no atraso à mão durante a análise", res: res, msg: "Ajuste manual feito: não alterei.", manual: nil)
            return
        }
        switch res.status {
        case .fixed:
            let scaled = res.fromAudio && abs(res.scale - 1.0) > 1e-9
            setSubDelay(res.delayMs)                 // guardado por fonte+legenda, como o ajuste manual
            var shown = res.delayMs
            if scaled {
                // escala diferente de 1 (legenda de outro fps): o atraso certo AGORA, sem esperar o ciclo (que depois acompanha o modelo)
                let lim = Double(PlayerWindowController.maxDelayMs)
                let d = max(-lim, min(lim, ManualDrift.delayAt(res.scale, res.offsetMs, Double(player.time.intValue))))
                shown = Int((d / 10.0).rounded()) * 10
                applyAutoDelay(shown, persist: false)
            }
            audioAuto?.noteExternalDelay()
            let hint = scaled ? " \u{2014} velocidade corrigida (\(AnalysisReport.fpsHint(res.scale)))" : ""
            concludeAutoSync("sincronizada", res.note, res: res, msg: "Legenda sincronizada (" + SubtitleSync.signedSecs(Int64(shown)) + ")" + hint, manual: nil)
        case .ok:
            let extra = subDelayMs != 0 ? " (" + SubtitleSync.signedSecs(Int64(subDelayMs)) + " confere)" : ""
            audioAuto?.noteExternalDelay()
            concludeAutoSync("ja_certa", res.note, res: res, msg: "Legenda já estava certa" + extra, manual: nil)
        case .failed:
            let why = res.userMsg ?? "Não consegui acertar esta legenda."
            concludeAutoSync("nao_confirmou", res.note + " | " + why, res: res, msg: "Não consegui confirmar pelo áudio \u{2014} ajusta à mão", manual: why + " Ajuste à mão com os botões abaixo.")
        }
    }

    // ---------- legenda embutida: ler o texto pelo índice do MKV e desenhá-la pelo app (assim o atraso, a escala e a sincronização funcionam) ----------
    private func beginEmbedded(_ track: Int, _ gen: Int) {
        guard let name = subTracks().first(where: { $0.0 == track })?.1 else {
            concludeAutoSync("erro", "faixa de legenda não encontrada", res: nil, msg: "Não consegui confirmar pelo áudio \u{2014} ajusta à mão", manual: "Não achei a legenda ativa.")
            return
        }
        autoCtx.source = "embutida"
        if let known = embVirtual[name], subTracks().contains(where: { $0.0 == known.1 }) {
            log("legenda embutida já lida antes: uso o texto guardado")
            switchToVirtual(known.0, known.1, name, gen)
            return
        }
        let ids = subTracks().map { $0.0 }.filter { $0 != -1 && embeddedSubs.contains($0) }
        let ordinal = ids.firstIndex(of: track) ?? -1
        autoCtx.what = "A ler a legenda do vídeo…"
        let u = url
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            guard let src = EmbeddedSubs.source(for: u) else {
                var o = EmbeddedSubs.Out()
                o.why = "endereço do vídeo não suportado"
                DispatchQueue.main.async { self?.embeddedRead(o, track, name, gen) }
                return
            }
            let out = EmbeddedSubs.extract(source: src, ordinal: ordinal, cancelled: { [weak self] in (self?.autoGen ?? -1) != gen }, deadline: Date().addingTimeInterval(150),
                                           log: { [weak self] m in DispatchQueue.main.async { self?.log(m) } })
            src.close()
            DispatchQueue.main.async { self?.embeddedRead(out, track, name, gen) }
        }
    }

    private func embeddedRead(_ out: EmbeddedSubs.Out, _ track: Int, _ name: String, _ gen: Int) {
        guard gen == autoGen, autoRunning, !finished else { return }
        guard let srt = out.srt else {
            autoCtx.source = "embutida(sem texto: \(out.why))"
            log("legenda embutida: não deu para ler o texto: \(out.why)")
            concludeAutoSync("nao_confirmou", "legenda embutida sem texto: \(out.why)", res: nil, msg: "Não consegui confirmar pelo áudio \u{2014} ajusta à mão",
                             manual: "Não consegui ler o texto da legenda do vídeo (\(out.why)). Ela costuma já vir certa; se não estiver, ajuste à mão.")
            return
        }
        autoCtx.source = "embutida(texto lido: \(out.cues) falas, \(out.codec), \(out.ms) ms)"
        log("legenda embutida lida: \(out.cues) falas em \(out.ms) ms (\(out.codec)); passa a ser desenhada pelo app")
        let n = embVirtual.count
        let c = SubtitleSync.Cand()
        c.url = "emb:" + name
        if subLang != TrackMemory.langPt && isTrackLang(subLang, name) && !isPortuguese(name) { c.lang = subLang }   // a faixa de outra língua do vídeo conta como legenda dessa língua
        c.text = srt
        c.lastMs = SubtitleText.lastCueEnd(srt)
        c.rank = 500 + n
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("frameplay-legendas", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let blank = dir.appendingPathComponent("branco-emb-\(n + 1).srt")
        try? Data("1\n00:00:00,000 --> 00:00:00,001\n\u{200B}\n".utf8).write(to: blank)
        c.file = blank; c.blank = blank
        overlayCues[c.rank] = OverlayCues.parse(srt)
        let before = Set(subTracks().map { $0.0 })
        _ = player.addPlaybackSlave(blank, type: .subtitle, enforce: false)
        addedSubs += 1
        attached.append(c)
        awaitNewTrack(before: before, tries: 24) { [weak self] id in
            guard let self = self, gen == self.autoGen, self.autoRunning, !self.finished else { return }
            guard let tid = id else {
                self.concludeAutoSync("erro", "o VLC não aceitou a legenda lida", res: nil, msg: "Não consegui confirmar pelo áudio \u{2014} ajusta à mão", manual: "O player não aceitou a legenda lida do vídeo. Ajuste à mão.")
                return
            }
            self.embVirtual[name] = (c, tid)
            self.switchToVirtual(c, tid, name, gen)
        }
    }

    private func awaitNewTrack(before: Set<Int>, tries: Int, _ done: @escaping (Int?) -> Void) {
        let now = Set(subTracks().map { $0.0 })
        if let id = now.subtracting(before).sorted().last { done(id); return }
        if tries <= 0 { done(nil); return }
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) { [weak self] in self?.awaitNewTrack(before: before, tries: tries - 1, done) }
    }

    /** passa para a legenda virtual (a embutida com o texto lido, em branco no VLC e desenhada pelo app), mantém o atraso que a pessoa já tinha e analisa */
    private func switchToVirtual(_ c: SubtitleSync.Cand, _ tid: Int, _ name: String, _ gen: Int) {
        let carry = subDelayMs
        userPickedSub = true
        player.currentVideoSubTitleIndex = Int32(tid)
        lastSyncKey = "\u{0}"
        syncDelayToTrack(tid)
        if carry != 0 && subDelayMs == 0 { setSubDelay(carry) }
        log("legenda embutida \"\(name)\" agora desenhada pelo app (faixa \(tid)); atraso mantido: \(subDelayMs) ms")
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.6) { [weak self] in
            guard let self = self, gen == self.autoGen, self.autoRunning, !self.finished else { return }
            if Int(self.player.currentVideoSubTitleIndex) != tid { self.player.currentVideoSubTitleIndex = Int32(tid) }
            self.syncDelayToTrack(tid)
            self.beginAnalysis(c, tid, gen)
        }
    }

    @objc private func pickSubtitle(_ item: NSMenuItem) { chooseSubTrack(item.tag) }

    // ---------- ajuste manual do atraso da legenda ----------
    // VLCKit: currentVideoSubTitleDelay em microssegundos; positivo = a legenda aparece MAIS TARDE.
    // O atraso é guardado por VÍDEO + FONTE (hash/nome do arquivo) + LEGENDA (url da baixada ou "emb:" + nome da faixa), como no Android ("sub-delay-4"):
    // só volta a ser aplicado quando a mesma fonte E a mesma legenda estão ativas. O antigo "fp-subdelay-" (por título) não é mais lido.
    private static let delayPrefs = "sub-delay-4:"
    private static let maxDelayMs = 600000

    /** String.hashCode() do Java (sobre as unidades UTF-16) */
    private static func javaHash(_ s: String) -> Int32 {
        var h: Int32 = 0
        for u in s.utf16 { h = h &* 31 &+ Int32(u) }
        return h
    }

    private func sourceId() -> String {
        if let h = srcHash { return "h:" + h }
        if let n = srcName ?? PlayerWindowController.fileName(of: url, VideoHash()) { return "f:" + n }
        var u = url.absoluteString
        if let q = u.firstIndex(of: "?") { u = String(u[u.startIndex..<q]) }
        return "u:" + String(UInt32(bitPattern: PlayerWindowController.javaHash(u)), radix: 16)
    }

    /** legenda baixada que corresponde à faixa do VLC (as baixadas são as faixas novas, na ordem em que foram adicionadas); nil se for embutida/desativada */
    private func candForTrack(_ trackId: Int) -> SubtitleSync.Cand? {
        if trackId == -1 { return nil }
        var n = 0
        for (id, _) in subTracks() {
            if id == -1 || !isDownloaded(id) { continue }
            if id == trackId { return n < attached.count ? attached[n] : nil }
            n += 1
        }
        return nil
    }

    /** chave do atraso para a faixa; nil se não há legenda ativa */
    private func delayKeyFor(_ trackId: Int) -> String? {
        if trackId == -1 { return nil }
        var sub: String? = nil
        if let c = candForTrack(trackId) {
            // o atraso manual é medido em cima do arquivo JÁ reescrito pelo ajuste automático: se o ajuste for outro, o atraso guardado não vale
            sub = (c.url ?? "cand\(c.rank)") + "#" + c.sig
        } else {
            for (id, name) in subTracks() where id == trackId { sub = "emb:" + name }
        }
        guard let s = sub else { return nil }
        return "d3:" + (metaId.isEmpty ? "u" : metaId) + "|" + sourceId() + "|" + s
    }

    private func savedDelay(_ key: String?) -> Int {
        guard let k = key else { return 0 }
        return UserDefaults.standard.integer(forKey: PlayerWindowController.delayPrefs + k)
    }

    /** a legenda ativa mudou (ou ficou conhecida): carrega o atraso guardado dela (ou 0) e aplica */
    private func syncDelayToTrack(_ trackId: Int) {
        let k = delayKeyFor(trackId)
        let tag = k ?? ""
        if delayUnsaved, let k = k {
            // o atraso foi posto à mão antes de a legenda ativa ser conhecida: guarda agora (o ajuste manual persiste por fonte+legenda) em vez de o apagar com o valor guardado
            delayUnsaved = false
            lastSyncKey = tag
            UserDefaults.standard.set(subDelayMs, forKey: PlayerWindowController.delayPrefs + k)
            log("atraso da legenda guardado depois: \(subDelayMs) ms (\(k))")
            return
        }
        if tag == lastSyncKey { return }
        lastSyncKey = tag
        let m = PlayerWindowController.maxDelayMs
        subDelayMs = max(-m, min(m, savedDelay(k)))
        applySubDelay()
        log("atraso da legenda ativa (\(k ?? "nenhuma")): \(subDelayMs) ms")
        if subDelayMs != 0 && tag != announcedKey {
            announcedKey = tag
            notice("Legenda: atraso guardado " + SubtitleSync.signedSecs(Int64(subDelayMs)))
        }
    }

    /** "Português (Portugal) 2", "Português (Brasil) 3" ou "Português 4" (variante desconhecida) */
    static func variantLabel(_ c: SubtitleSync.Cand, _ n: Int) -> String {
        let l = SubtitleSync.otherLangOf(c.lang)
        if l != "pt" { return "\(TrackMemory.langName(l)) \(n)" }
        return "Português" + (c.ptVariant == AudioPtVariant.pt ? " (Portugal)" : c.ptVariant == AudioPtVariant.br ? " (Brasil)" : "") + " \(n)"
    }

    /** liga a faixa desta legenda (como se o usuário a escolhesse, sem marcar que foi ele) e carrega o atraso guardado dela */
    private func switchToCand(_ c: SubtitleSync.Cand) -> Bool {
        guard let idx = attached.firstIndex(where: { $0 === c }) else { return false }
        var n = 0
        var id: Int? = nil
        for (tid, _) in subTracks() {
            if tid == -1 || !isDownloaded(tid) { continue }
            if n == idx { id = tid; break }
            n += 1
        }
        guard let t = id else { return false }
        player.currentVideoSubTitleIndex = Int32(t)
        log("áudio: troquei para a faixa \(t) (" + PlayerWindowController.variantLabel(c, idx + 1) + ")")
        syncDelayToTrack(t)
        return true
    }

    /** reescreve os tempos da legenda por partes (cortes) e redesenha; sempre sobre o texto original (nunca duas vezes) */
    private func applyPieces(_ c: SubtitleSync.Cand, _ sg: [AudioSegment]) {
        guard sg.count >= 2 else { return }
        if c.rawText == nil { c.rawText = c.text }
        guard let raw = c.rawText else { return }
        var cuts: [Int64] = [], offs: [Int64] = []
        for (i, s) in sg.enumerated() { offs.append(Int64(jround(s.offsetMs))); if i > 0 { cuts.append(Int64(s.fromSubMs)) } }
        let t = J.str(SubtitleAlign.transformSegments(J.u16(raw), sg[0].scale, cuts, offs))
        c.text = t
        overlayCues[c.rank] = OverlayCues.parse(t)
        overlayLast = nil
        log("áudio: ajuste por partes aplicado na legenda (\(sg.count) trechos)")
    }

    private func notice(_ s: String, seconds: Double = 3) {
        log("AVISO na tela: " + s)
        noticeLabel.stringValue = Textos.t("  " + s + "  ")
        noticeLabel.isHidden = false
        noticeUntil = Date().addingTimeInterval(seconds)
    }

    private func applySubDelay() { player.currentVideoSubTitleDelay = subDelayMs * 1000 }

    private func delayLabel() -> String {
        return "Atraso da legenda: " + (subDelayMs == 0 ? "0,0 s" : SubtitleSync.signedSecs(Int64(subDelayMs)))
    }

    /** define o atraso da legenda ativa (limite ±600 s), guarda por fonte+legenda, aplica e atualiza o texto */
    private func setSubDelay(_ ms: Int) {
        let m = PlayerWindowController.maxDelayMs
        subDelayMs = max(-m, min(m, ms))
        let k = delayKeyFor(Int(player.currentVideoSubTitleIndex))
        if let k = k {
            lastSyncKey = k
            delayUnsaved = false
            UserDefaults.standard.set(subDelayMs, forKey: PlayerWindowController.delayPrefs + k)
        } else { delayUnsaved = true }
        applySubDelay()
        syncValue?.stringValue = Textos.t(delayLabel())
        log("atraso da legenda: \(subDelayMs) ms (\(k ?? "sem legenda ativa, não guardado"))")
    }

    /** o atraso foi mexido sem haver chave de legenda (ainda desconhecida): guarda assim que ela ficar conhecida (syncDelayToTrack) */
    private var delayUnsaved = false

    private func changeSubDelay(_ delta: Int, reset: Bool) {
        userEdits += 1
        let was = subDelayMs
        setSubDelay(reset ? 0 : subDelayMs + delta)
        // o ajuste manual sempre vence e se vê na hora: redesenha a fala já com o atraso novo (sem esperar o próximo ciclo de 100 ms) e deixa o estado no registro
        overlayTick()
        let cues = candForTrack(Int(player.currentVideoSubTitleIndex)).flatMap { overlayCues[$0.rank]?.count } ?? 0
        log("ajuste manual: \(was) -> \(subDelayMs) ms (legenda do app \(overlayWin != nil || cues > 0 ? "ligada" : "desligada: o libVLC desenha"), falas=\(cues), tempo \(player.time.intValue) ms, fala na tela=\(overlayLast.map { "\"" + String($0.prefix(30)).replacingOccurrences(of: "\n", with: " / ") + "\"" } ?? "nada"))")
    }

    // ---------- painel "Sincronizar legenda" (por cima do vídeo; teclado: setas/Enter/Esc; mouse: clique, segurar repete) ----------
    private func panelLabel(_ s: String, _ size: CGFloat, bold: Bool = false, color: NSColor = .white) -> NSTextField {
        let t = NSTextField(wrappingLabelWithString: Textos.t(s))
        t.font = bold ? .boldSystemFont(ofSize: size) : .systemFont(ofSize: size)
        t.textColor = color
        t.alignment = .center
        t.maximumNumberOfLines = 0
        t.preferredMaxLayoutWidth = 420
        return t
    }

    private func syncButton(_ title: String) -> SyncButton {
        let b = SyncButton(title: Textos.t(title), target: nil, action: nil)
        b.setButtonType(.momentaryPushIn)
        b.isBordered = false
        b.wantsLayer = true
        b.layer?.cornerRadius = 12
        b.layer?.backgroundColor = NSColor(white: 1, alpha: 0.16).cgColor
        b.layer?.borderWidth = 1
        b.layer?.borderColor = NSColor(white: 1, alpha: 0.18).cgColor
        b.attributedTitle = NSAttributedString(string: "  \(title)  ", attributes: [.foregroundColor: NSColor.white, .font: NSFont.boldSystemFont(ofSize: 15)])
        b.refusesFirstResponder = true
        return b
    }

    /** botão de passo: toque = um passo; segurar repete a cada ~150 ms e acelera (1×, 3×, 10×, 30×) */
    private func stepButton(_ title: String, _ delta: Int) -> SyncButton {
        let b = syncButton(title)
        b.onTap = { [weak self] in self?.changeSubDelay(delta, reset: false) }
        b.onHold = { [weak self] el in
            let mult = el < 1.5 ? 1 : el < 3 ? 3 : el < 5 ? 10 : 30
            self?.changeSubDelay(delta * mult, reset: false)
        }
        return b
    }

    private func makePanel() -> NSVisualEffectView {
        let p = NSVisualEffectView()
        p.material = .hudWindow
        p.blendingMode = .withinWindow
        p.state = .active
        p.appearance = NSAppearance(named: .darkAqua)
        p.wantsLayer = true
        p.layer?.cornerRadius = 18
        p.translatesAutoresizingMaskIntoConstraints = false
        return p
    }

    private func place(_ p: NSView, in stack: NSStackView, width: CGFloat) {
        stack.translatesAutoresizingMaskIntoConstraints = false
        p.addSubview(stack)
        root.addSubview(p)
        NSLayoutConstraint.activate([
            stack.leadingAnchor.constraint(equalTo: p.leadingAnchor, constant: 24),
            stack.trailingAnchor.constraint(equalTo: p.trailingAnchor, constant: -24),
            stack.topAnchor.constraint(equalTo: p.topAnchor, constant: 20),
            stack.bottomAnchor.constraint(equalTo: p.bottomAnchor, constant: -20),
            p.widthAnchor.constraint(equalToConstant: width),
            p.centerXAnchor.constraint(equalTo: root.centerXAnchor),
            p.centerYAnchor.constraint(equalTo: root.centerYAnchor),
        ])
    }

    private func buttonRow(_ bs: [SyncButton]) -> NSStackView {
        let r = NSStackView(views: bs)
        r.orientation = .horizontal
        r.spacing = 12
        return r
    }

    private func setSyncFocus(_ r: Int, _ c: Int) {
        guard !syncRows.isEmpty else { return }
        let rr = max(0, min(syncRows.count - 1, r))
        let cc = max(0, min(syncRows[rr].count - 1, c))
        syncFocus = (rr, cc)
        for (i, row) in syncRows.enumerated() { for (j, b) in row.enumerated() { b.focused = (i == rr && j == cc) } }
    }

    @objc private func showSyncPanel() {
        closePanels()
        let active = candForTrack(Int(player.currentVideoSubTitleIndex))
        let value = panelLabel(delayLabel(), 20, bold: true)
        syncValue = value
        var views: [NSView] = [panelLabel("Sincronizar legenda", 22, bold: true)]
        if let why = syncReason {
            views.append(panelLabel(why, 14, color: NSColor(red: 1, green: 0.78, blue: 0.34, alpha: 1)))
            syncReason = nil
        }
        var rows: [[SyncButton]] = []
        if let a = active, a.text != nil {
            // principal: acertar pela fala (só com legenda baixada ativa: a embutida não tem texto acessível)
            let sp = syncButton("Sincronizar pela fala")
            sp.onTap = { [weak self] in self?.showSpeechPicker(a) }
            rows.append([sp])
            views.append(buttonRow([sp]))
            views.append(panelLabel("Pause numa fala, escolha-a na lista e a legenda acerta sozinha.", 13, color: NSColor(white: 0.63, alpha: 1)))
        } else {
            views.append(panelLabel("Sincronizar pela fala: só com legenda baixada ou depois de o app ler a legenda do vídeo (toque em Sincronizar). Use os botões abaixo.", 13, color: NSColor(red: 1, green: 0.78, blue: 0.34, alpha: 1)))
        }
        views.append(value)
        let m30 = stepButton("−30 s", -30000), m5 = stepButton("−5 s", -5000), m1 = stepButton("−1 s", -1000)
        let p1 = stepButton("+1 s", 1000), p5 = stepButton("+5 s", 5000), p30 = stepButton("+30 s", 30000)
        let m05 = stepButton("−0,5 s", -500), p05 = stepButton("+0,5 s", 500)
        let m01 = stepButton("−0,1 s", -100), p01 = stepButton("+0,1 s", 100)
        let reset = syncButton("Repor")
        reset.onTap = { [weak self] in self?.changeSubDelay(0, reset: true) }
        let close = syncButton("Fechar")
        close.onTap = { [weak self] in self?.closePanels() }
        views.append(panelLabel("Legenda DEPOIS da fala (adiantar):", 14))
        views.append(buttonRow([m30, m5, m1]))
        views.append(panelLabel("Legenda ANTES da fala (atrasar):", 14))
        views.append(buttonRow([p1, p5, p30]))
        views.append(buttonRow([m01, p01]))
        views.append(buttonRow([m05, p05, reset]))
        views.append(panelLabel("Segure o botão para repetir (acelera). Setas escolhem, Enter aplica, Esc fecha.", 12, color: NSColor(white: 0.63, alpha: 1)))
        views.append(buttonRow([close]))
        let startRow = rows.count
        rows.append([m30, m5, m1])
        rows.append([p1, p5, p30])
        rows.append([m01, p01])
        rows.append([m05, p05, reset])
        rows.append([close])
        let stack = NSStackView(views: views)
        stack.orientation = .vertical
        stack.alignment = .centerX
        stack.spacing = 8
        let p = makePanel()
        place(p, in: stack, width: 480)
        syncPanel = p
        syncRows = rows
        setSyncFocus(startRow + 1, 0) // como no Android: o foco começa no +1 s
        window?.makeFirstResponder(overlay)
        showControls()
    }

    private func closePanels() {
        syncPanel?.removeFromSuperview(); syncPanel = nil
        speechPanel?.removeFromSuperview(); speechPanel = nil
        syncRows = []
        syncValue = nil
        speechTable = nil
        if speechWasPlaying { speechWasPlaying = false; userPaused = false; player.play() }
        window?.makeFirstResponder(overlay)
    }

    /** teclas com um painel aberto (devolve true: a tecla foi usada) */
    private func panelKey(_ e: NSEvent) -> Bool {
        if speechPanel != nil {
            guard let t = speechTable else { return true }
            switch e.keyCode {
            case 53: closePanels()
            case 126: speechSelect(t.selectedRow - 1)
            case 125: speechSelect(t.selectedRow + 1)
            case 116: speechSelect(t.selectedRow - 8)
            case 121: speechSelect(t.selectedRow + 8)
            case 36, 76: speechChoose(t.selectedRow)
            default: break
            }
            return true
        }
        switch e.keyCode {
        case 53: closePanels()
        case 123: setSyncFocus(syncFocus.0, syncFocus.1 - 1)
        case 124: setSyncFocus(syncFocus.0, syncFocus.1 + 1)
        case 126: setSyncFocus(syncFocus.0 - 1, syncFocus.1)
        case 125: setSyncFocus(syncFocus.0 + 1, syncFocus.1)
        case 36, 76, 49:
            guard syncFocus.0 < syncRows.count, syncFocus.1 < syncRows[syncFocus.0].count else { return true }
            let b = syncRows[syncFocus.0][syncFocus.1]
            if !e.isARepeat { enterStart = Date(); enterLast = Date.distantPast; b.onTap?() }
            else if let h = b.onHold, Date().timeIntervalSince(enterLast) >= 0.15 {
                enterLast = Date()
                h(Date().timeIntervalSince(enterStart))
            }
        default: break
        }
        return true
    }

    static func clockString(_ ms: Int64) -> String {
        let s = max(0, ms) / 1000, h = s / 3600, m = (s % 3600) / 60, sec = s % 60
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, sec) : String(format: "%02d:%02d", m, sec)
    }

    /** "Sincronizar pela fala": pausa, lista as falas da legenda ativa em volta do momento (±180 s no tempo da legenda) e,
        ao escolher a que estava sendo dita, o atraso passa a ser (tempo atual do vídeo − início dessa fala) */
    private func showSpeechPicker(_ active: SubtitleSync.Cand) {
        guard let text = active.text else { return }
        let wasPlaying = player.isPlaying
        closePanels()
        if wasPlaying { userPaused = true; player.pause() }
        speechWasPlaying = wasPlaying
        let now = Int64(player.time.intValue)
        let center = now - Int64(subDelayMs) // onde estamos no tempo da legenda
        var list: [SubtitleAlign.Cue] = []
        var sel = 0
        var bestD = Int64.max
        for c in SubtitleAlign.cues(text) {
            let d = abs(c.startMs - center)
            if d > 180000 { continue }
            if d < bestD { bestD = d; sel = list.count }
            list.append(c)
        }
        if list.isEmpty {
            notice("Esta legenda não tem falas perto deste momento (±3 min). Use os botões de ajuste.", seconds: 5)
            closePanels()
            return
        }
        speechCues = list
        speechNow = now
        let table = NSTableView()
        let col = NSTableColumn(identifier: NSUserInterfaceItemIdentifier("fala"))
        col.width = 560
        table.addTableColumn(col)
        table.headerView = nil
        table.backgroundColor = .clear
        table.rowHeight = 26
        table.dataSource = self
        table.delegate = self
        table.target = self
        table.action = #selector(speechClicked)
        table.selectionHighlightStyle = .regular
        let scroll = NSScrollView()
        scroll.documentView = table
        scroll.hasVerticalScroller = true
        scroll.drawsBackground = false
        scroll.translatesAutoresizingMaskIntoConstraints = false
        scroll.heightAnchor.constraint(equalToConstant: 340).isActive = true
        scroll.widthAnchor.constraint(equalToConstant: 580).isActive = true
        let stack = NSStackView(views: [
            panelLabel("Qual fala estava sendo dita?", 20, bold: true),
            panelLabel("Pause numa fala, escolha-a na lista e a legenda acerta sozinha. Setas e Enter, ou clique; Esc cancela.", 13, color: NSColor(white: 0.63, alpha: 1)),
            scroll,
        ])
        stack.orientation = .vertical
        stack.alignment = .centerX
        stack.spacing = 10
        let p = makePanel()
        place(p, in: stack, width: 630)
        speechPanel = p
        speechTable = table
        table.reloadData()
        speechSelect(sel)
        window?.makeFirstResponder(overlay)
        showControls()
    }

    private func speechSelect(_ i: Int) {
        guard let t = speechTable, !speechCues.isEmpty else { return }
        let r = max(0, min(speechCues.count - 1, i))
        t.selectRowIndexes(IndexSet(integer: r), byExtendingSelection: false)
        t.scrollRowToVisible(r)
    }

    @objc private func speechClicked() {
        if let t = speechTable, t.clickedRow >= 0 { speechChoose(t.clickedRow) }
    }

    private func speechChoose(_ i: Int) {
        guard i >= 0 && i < speechCues.count else { return }
        let m = PlayerWindowController.maxDelayMs
        let nd = Int(max(Int64(-m), min(Int64(m), speechNow - speechCues[i].startMs)))
        userEdits += 1
        setSubDelay(nd)
        notice("Atraso da legenda: " + SubtitleSync.signedSecs(Int64(nd)))
        closePanels() // retoma a reprodução
    }

    /** comandos do teste automático (só no GitHub) */
    func testCommand(_ line: String) {
        let w = line.split(separator: " ").map(String.init)
        guard let cmd = w.first else { return }
        let n = w.count > 1 ? Int(w[1]) ?? 0 : 0
        log("comando de teste: \(line)")
        switch cmd {
        case "scale": setScaleMode(n)
        case "stats": log("stats: tempo=\(player.time.intValue) perdidos=\(lostVideoFrames()) tocando=\(player.isPlaying) tamanho=\(Int(player.videoSize.width))x\(Int(player.videoSize.height)) janela=\(Int(videoView.bounds.width))x\(Int(videoView.bounds.height))")
        case "snap":
            // sonda: fotografia do VLC na thread principal ou numa de fundo (w[1] = main|bg), com ou sem recorte
            let mode = w.count > 1 ? w[1] : "main"
            let tag = lastCropSet == nil ? "nocrop" : "crop"
            let path = "/tmp/frameplay-probe-\(mode)-\(tag).png"
            log("snap: \(mode) \(tag) hasVideoOut=\(player.hasVideoOut) tocando=\(player.isPlaying) tamanho=\(player.videoSize.width)x\(player.videoSize.height)")
            if mode == "bg" {
                DispatchQueue.global().async { [weak self] in
                    guard let self = self else { return }
                    self.log("snap: bg código=\(fpTrySnapshot(self.player, path as NSString, 192, 0))")
                }
            } else {
                log("snap: main código=\(fpTrySnapshot(player, path as NSString, 192, 0))")
            }
        case "slowswap": slowSwapTapped()   // só nos testes: o clique em «Trocar para outra fonte 4K» ou «… mais leve»
        case "slow": showSlowCard()   // só nos testes: faz aparecer o aviso «Esta fonte está lenta» já
        case "power": log("sono: segurando=\(PowerGuard.shared.isHeld) pausadoPeloUtilizador=\(userPaused) estado=\(player.state.rawValue) tempo=\(player.time.intValue)")
        case "watch": log("vigia: degrau=\(watchdog.level) refazeres=\(watchdog.rebuilds) parado=\(Int(watchdog.stalledSeconds(now: Date().timeIntervalSince1970))) s tempo=\(player.time.intValue)")
        case "seek": player.time = VLCTime(int: Int32(truncatingIfNeeded: n)); log("seek: \(n)")
        case "taps": runTapsProbe(w.count > 1 ? w[1] : "10000,1,100")   // só nos testes: N toques em «avançar» e o tempo até aparecer o quadro novo
        case "captura":
            // captura S L (ms): guarda de comprimento / onde cai o primeiro clique (arquivo de cliques, só nos testes)
            let st = n, ln = w.count > 2 ? Int(w[2]) ?? 60000 : 60000
            let u = url, trk = Int(player.currentAudioTrackIndex)
            DispatchQueue.global(qos: .utility).async { [weak self] in
                let probe = AudioSyncCore(); probe.audioTrackId = trk
                let r = probe.captureClicksProbe(url: u, startMs: st, lenMs: ln)
                self?.log(r)
            }
        case "flowcancel": flowCancel()
        case "flownow": flowWatchNow()
        case "flowstate": log("próximo episódio: estado cartão=\(!nextCard.isHidden) resolvido=\(flow.resolved) próximo=\(flow.next?.id ?? "nenhum") trocas=\(flow.switches) url=\(url.absoluteString)")
        case "sync": showSyncPanel()
        case "speech":
            showSyncPanel()
            if let c = candForTrack(Int(player.currentVideoSubTitleIndex)) { showSpeechPicker(c) }
        case "delay": userEdits += 1; setSubDelay(n)
        case "nudge": changeSubDelay(n, reset: false)   // o mesmo caminho dos botões +/- do ajuste manual
        case "pill":
            // o toque de verdade no botão Sincronizar da barra (a mesma ação do mouse)
            if let b = syncPill { log("toque no botão Sincronizar (visível=\(!b.isHidden && b.alphaValue > 0) enabled=\(b.isEnabled))"); b.performClick(nil) } else { log("toque no botão Sincronizar: sem botão") }
        case "panelstate":
            log("painel do ajuste manual: aberto=\(syncPanel != nil) botões=\(syncRows.map { $0.count }) atraso=\(subDelayMs) ms")
        case "panelclick":
            // toca no botão R,C do painel do ajuste manual (o mesmo caminho do clique)
            let col = w.count > 2 ? Int(w[2]) ?? 0 : 0
            if n < syncRows.count, col < syncRows[n].count { let before = subDelayMs; syncRows[n][col].onTap?(); log("painel: toque em \(n),\(col): atraso \(before) -> \(subDelayMs) ms") } else { log("painel: sem botão \(n),\(col)") }
        case "embstate": log("embutidas lidas: \(embVirtual.keys.sorted()) faixaAtiva=\(player.currentVideoSubTitleIndex) legendaApp=\(candForTrack(Int(player.currentVideoSubTitleIndex))?.url ?? "nenhuma")")
        case "ref":
            // referência de tempo conhecida, só para teste: baixa uma legenda e guarda os tempos das falas
            if w.count > 1 { let u = w[1]; DispatchQueue.global().async { [weak self] in
                let st = PlayerWindowController.fetchStarts(u)
                DispatchQueue.main.async { if let st = st, st.count >= 20 { self?.refStartsAll.append(st) }; self?.log("referência de teste: \(st?.count ?? 0) falas") }
            } }
        case "track": userPickedSub = true; player.currentVideoSubTitleIndex = Int32(n); syncDelayToTrack(n)
        case "autosync": runAutoSync()
        case "audiostate": log("audiosync: " + (audioAuto?.stateText() ?? "desligado"))
        case "audiohealth": log("AUDIOSYNC " + (audioAuto?.healthText() ?? "desligado"))
        case "closeplayer": closePlayer()
        case "menudump":
            let m = buildSubtitleMenu()
            log("menu: " + m.items.map { $0.isSeparatorItem ? "-----" : (($0.state == .on ? "[x] " : "") + $0.title + ($0.isEnabled ? "" : " (desativado)")) }.joined(separator: " | "))
        case "menu":
            // abre o menu de verdade (a captura de tela tem de ser feita de fora); fecha sozinho depois de n segundos
            let m = buildSubtitleMenu()
            log("menu aberto: " + m.items.map { $0.isSeparatorItem ? "-----" : (($0.state == .on ? "[x] " : "") + $0.title + ($0.isEnabled ? "" : " (desativado)")) }.joined(separator: " | "))
            let t = Timer(timeInterval: Double(n > 0 ? n : 4), repeats: false) { [weak m] _ in m?.cancelTracking() }
            RunLoop.main.add(t, forMode: .common)
            let lt = Timer(timeInterval: 1.0, repeats: true) { [weak self] _ in self?.refreshSyncMenuItem() }   // o mesmo relógio do menu de verdade
            RunLoop.main.add(lt, forMode: .common)
            if let v = window?.contentView { m.popUp(positioning: nil, at: NSPoint(x: v.bounds.width - 330, y: v.bounds.height - 60), in: v) }
            lt.invalidate()
            syncMenuItem = nil
        case "reporttest":
            // só na prova: manda UM relatório de verdade ao ntfy (ou ao FP_REPORT_URL) para ver o caminho de envio funcionar
            AnalysisReport.send(origin: "teste_ci", result: "teste", reason: "teste do envio do relatório (CI), pode ignorar", scale: 1.0, offsetMs: 0, z: 0, subSource: "externa",
                                fpsHint: "-", url: url, durationMs: Int(player.media?.length.intValue ?? 0), attempt: 0, engineBody: "")
        case "menuclick":
            // clica no item do menu cujo título começa com o texto dado (mesmo caminho do clique real)
            let want = line.dropFirst(cmd.count + 1).trimmingCharacters(in: .whitespaces)
            let m = buildSubtitleMenu()
            if let it = m.items.first(where: { $0.title.hasPrefix(want) && !$0.isSeparatorItem }), it.isEnabled, let act = it.action {
                log("clique no menu: \(it.title)")
                NSApp.sendAction(act, to: it.target, from: it)
            } else { log("clique no menu: item não encontrado ou desativado: \(want)") }
        case "close": closePanels()
        case "sair": window?.close()   // como o botão de fechar: o resumo de fluidez fica gravado
        case "key":
            let ev = NSEvent.keyEvent(with: .keyDown, location: .zero, modifierFlags: [], timestamp: 0, windowNumber: window?.windowNumber ?? 0,
                                      context: nil, characters: "", charactersIgnoringModifiers: "", isARepeat: false, keyCode: UInt16(n))
            if let ev = ev { _ = handleKey(ev) }
        case "show": showControls()
        case "showforce": setChrome(alpha: 1, animated: false, duration: 0); hideAt = Date().addingTimeInterval(30)
        case "dump":
            log("dump: controls alpha=\(controls.alphaValue) hidden=\(controls.isHidden) frame=\(controls.frame) topBar alpha=\(topBar.alphaValue) tocando=\(player.isPlaying) hideEm=\(hideAt.timeIntervalSinceNow) ordem=\(root.subviews.map { NSStringFromClass(type(of: $0)).split(separator: ".").last.map(String.init) ?? "" }) videoLayer=\(String(describing: videoView.layer))")
        case "fs": toggleFullScreen()
        case "chrome":
            // só nos testes: fotografa a própria vista do player (controles por cima de preto; o vídeo não entra, o GitHub não tem placa gráfica) com a janela
            // no tamanho pedido, mesmo maior do que o ecrã do computador: "chrome 2560 1600 /tmp/x.png"
            let n2 = w.count > 2 ? Int(w[2]) ?? 0 : 0
            guard n > 0, n2 > 0, w.count > 3, let win = window else { break }
            win.styleMask = [.borderless, .resizable]   // sem barra de título o AppKit não limita a janela ao tamanho do ecrã
            win.setFrame(NSRect(x: 0, y: 0, width: n, height: n2), display: true)
            testCommand("showforce")
            root.layoutSubtreeIfNeeded()
            if let rep = root.bitmapImageRepForCachingDisplay(in: root.bounds) {
                root.cacheDisplay(in: root.bounds, to: rep)
                try? rep.representation(using: .png, properties: [:])?.write(to: URL(fileURLWithPath: w[3]))
            }
            log("chrome: \(Int(root.bounds.width))x\(Int(root.bounds.height)) -> \(w[3])")
        case "resize":
            let n2 = w.count > 2 ? Int(w[2]) ?? 0 : 0
            if n > 0 && n2 > 0 { window?.setContentSize(NSSize(width: n, height: n2)); window?.center() }
        case "layout":
            // mede se a barra de controles cabe: largura da linha de botões contra a largura da barra
            root.layoutSubtreeIfNeeded()
            var parts: [String] = []
            if let row = controls.subviews.first as? NSStackView {
                for v in row.arrangedSubviews { parts.append("\(NSStringFromClass(type(of: v)).split(separator: ".").last ?? "")@\(Int(v.frame.minX))-\(Int(v.frame.maxX))") }
                log("layout: janela=\(Int(root.bounds.width))x\(Int(root.bounds.height)) barra=\(Int(controls.frame.width)) linha=\(Int(row.frame.width)) fitting=\(Int(row.fittingSize.width)) slider=\(Int(slider.frame.width)) itens=\(parts.joined(separator: " "))")
            }
        case "hold":
            // simula segurar o botão da fila N,M do painel (mouse apertado por 1,3 s) e solta
            let col = w.count > 2 ? Int(w[2]) ?? 0 : 0
            guard n < syncRows.count, col < syncRows[n].count, let win = window else { log("hold: sem botão"); break }
            let b = syncRows[n][col]
            let before = subDelayMs
            let pt = b.convert(NSPoint(x: b.bounds.midX, y: b.bounds.midY), to: nil)
            if let d = NSEvent.mouseEvent(with: .leftMouseDown, location: pt, modifierFlags: [], timestamp: ProcessInfo.processInfo.systemUptime, windowNumber: win.windowNumber, context: nil, eventNumber: 1, clickCount: 1, pressure: 1) {
                b.mouseDown(with: d)
                DispatchQueue.main.asyncAfter(deadline: .now() + 1.3) { [weak self, weak b] in
                    if let u = NSEvent.mouseEvent(with: .leftMouseUp, location: pt, modifierFlags: [], timestamp: ProcessInfo.processInfo.systemUptime, windowNumber: win.windowNumber, context: nil, eventNumber: 1, clickCount: 1, pressure: 0) { b?.mouseUp(with: u) }
                    self?.log("hold: atraso antes=\(before) depois=\(self?.subDelayMs ?? -1)")
                }
            }
        case "pick": chooseSubTrack(n)                       // o mesmo caminho do clique no menu de legendas
        case "audio": chooseAudioTrack(n)                    // o mesmo caminho do clique no menu de áudio
        case "subsize": setSubSize(n)
        case "avstate":
            let an = (player.audioTrackNames as? [String]) ?? [], ai = (player.audioTrackIndexes as? [NSNumber])?.map { $0.intValue } ?? []
            log("avstate: volume=\(volume() ?? -1) mudo=\(mutedFrom != nil) velocidade=\(currentRate()) audio=\(player.currentAudioTrackIndex) faixasAudio=\(zip(ai, an).map { "\($0.0):\($0.1)" }) legenda=\(player.currentVideoSubTitleIndex) tamanho=\(subSizeIndex) retomarAtivo=\(resume.active) tempo=\(player.time.intValue) posicaoGuardada=\(savedPosition())")
        case "bench":
            // mede, neste app e com o VLC de verdade, o custo por chamada (µs) do log do tick e do overlay
            let N = 400
            let was = PlayerWindowController.testLog
            PlayerWindowController.testLog = false
            func usPer(_ f: () -> Void) -> Double { let t0 = CFAbsoluteTimeGetCurrent(); for _ in 0..<N { f() }; return (CFAbsoluteTimeGetCurrent() - t0) * 1e6 / Double(N) }
            var sink = 0
            // antes: o argumento do log era montado SEMPRE (listas de faixas pedidas ao libvlc) mesmo com o registro desligado
            let eager = usPer { let s = "estado=\(player.state.rawValue) tempo=\(player.time.intValue) tocando=\(player.isPlaying) legendas=\(addedSubs)/\(cands.count) faixasLeg=\((player.videoSubTitlesNames as? [String]) ?? []) audio=\((player.audioTrackNames as? [String]) ?? [])"; sink &+= s.count }
            // agora: @autoclosure, nada é montado
            let lazy = usPer { log("estado=\(player.state.rawValue) tempo=\(player.time.intValue) tocando=\(player.isPlaying) legendas=\(addedSubs)/\(cands.count) faixasLeg=\((player.videoSubTitlesNames as? [String]) ?? []) audio=\((player.audioTrackNames as? [String]) ?? [])") }
            let cand = usPer { sink &+= candForTrack(Int(player.currentVideoSubTitleIndex)) == nil ? 1 : 2 }
            let ovl = usPer { overlayTick() }
            PlayerWindowController.testLog = was
            log(String(format: "bench: N=%d | log do tick: antes %.1f us, agora %.2f us | candForTrack (overlay, 10x/s) %.2f us | overlayTick completo %.2f us (sink %d)", N, eager, lazy, cand, ovl, sink))
        case "state":
            log("estado: faixa=\(player.currentVideoSubTitleIndex) atraso=\(subDelayMs) vlcDelay=\(player.currentVideoSubTitleDelay) legendas=\(subTracks()) escolhida=\(candForTrack(Int(player.currentVideoSubTitleIndex))?.rank ?? -1)")
        default: break
        }
    }

    // ---------- legenda desenhada pelo app ----------
    private func startOverlay() {
        if overlayTimer != nil { return }
        let t = Timer(timeInterval: 0.1, repeats: true) { [weak self] _ in self?.overlayTick() }
        RunLoop.main.add(t, forMode: .common)
        overlayTimer = t
    }

    private func stopOverlay() {
        overlayTimer?.invalidate()
        overlayTimer = nil
        if let o = overlayWin { window?.removeChildWindow(o); o.orderOut(nil) }
        overlayWin = nil
        overlayView = nil
    }

    private var clkRaw: Int64 = -1
    private var clkWall = 0.0
    private var clkOut: Int64 = -1

    /** o tempo do vídeo para a legenda: o `player.time` do VLCKit avança aos saltos (de ~0,25 a 0,5 s) e a legenda entrava até um passo tarde; entre duas leituras
        o relógio anda sozinho (velocidade do player, no máximo 0,6 s à frente da última leitura, só enquanto toca). Nunca anda para trás sem um salto de verdade */
    private func smoothVideoTime() -> Int64 {
        let raw = Int64(player.time.intValue)
        let now = ProcessInfo.processInfo.systemUptime
        if raw != clkRaw { clkRaw = raw; clkWall = now }
        var out = raw
        if player.isPlaying && player.state == .playing && !userPaused {
            let r = max(0.25, min(4.0, Double(player.rate)))
            out = raw + Int64(min(0.6, max(0.0, now - clkWall)) * r * 1000.0)
        }
        if clkOut >= 0 && out < clkOut && clkOut - out < 1500 { out = clkOut }   // um passo para trás por causa da leitura nova: segura
        clkOut = out
        return out
    }

    /** a cada 100 ms: o que mostrar = falas no tempo do leitor menos o atraso (a janela só existe enquanto há texto de uma legenda baixada) */
    private func overlayTick() {
        guard !finished, let win = window else { return }
        var txt: String? = nil
        if player.isPlaying || player.state == .paused, let c = candForTrack(Int(player.currentVideoSubTitleIndex)), let cues = overlayCues[c.rank] {
            let t = smoothVideoTime() - Int64(subDelayMs)
            txt = cues.at(t, tolEarlyMs: PlayerWindowController.overlayTolEarlyMs)
        }
        if txt == nil && overlayWin == nil { return }
        if overlayWin == nil {
            let o = NSWindow(contentRect: NSRect(x: 0, y: 0, width: 200, height: 100), styleMask: .borderless, backing: .buffered, defer: false)
            o.isOpaque = false
            o.backgroundColor = .clear
            o.hasShadow = false
            o.ignoresMouseEvents = true
            o.isReleasedWhenClosed = false
            let v = SubtitleOverlayView(frame: NSRect(x: 0, y: 0, width: 200, height: 100))
            v.autoresizingMask = [.width, .height]
            o.contentView = v
            overlayWin = o
            overlayView = v
            win.addChildWindow(o, ordered: .above)
        }
        guard let o = overlayWin, let v = overlayView else { return }
        // segue a área do vídeo (janela, tamanho, tela cheia); só se LÊ a vista do vídeo
        let r = win.convertToScreen(videoView.convert(videoView.bounds, to: nil))
        if o.frame != r { o.setFrame(r, display: false) }
        let controlsUp = controls.alphaValue > 0.3 && !controls.isHidden
        v.bottomMargin = controlsUp ? max(24, controls.frame.minY + max(slider.frame.maxY, timeLabel.frame.maxY) + 14 * uiK) : max(24, (r.height * 0.06).rounded())   // com os controlos: acima da linha do tempo
        v.sizeScale = SubtitleOverlayView.sizeSteps[subSizeIndex].1
        v.text = txt
        if txt != overlayLast {
            overlayLast = txt
            log("legenda do app: t=\(clkOut >= 0 ? clkOut : Int64(player.time.intValue)) atraso=\(subDelayMs) " + (txt.map { "\"" + String($0.prefix(40)).replacingOccurrences(of: "\n", with: " / ") + "\"" } ?? "nada"))
        }
    }

    // ---------- tela: Normal / Preencher (como no Android e na TV) ----------
    // O VLC desenha as legendas DENTRO da imagem do vídeo. Por isso os 2 modos usam sempre a mesma vista (fillScreen = false, sem ampliar a vista).
    // Normal = como vem (com barras pretas se for preciso). Preencher = recorte (videoCropGeometry): a imagem REAL (sem as barras pretas
    // gravadas dentro do ficheiro de vídeo) cobre a janela, centrada e sem esticar. Só se usam propriedades do leitor: nada na hierarquia de vistas.
    private static let scaleNames = ["Normal", "Preencher"]
    /** Preencher: zoom máximo sobre o modo Normal (igual em X e em Y). Escolhido pelo usuário: 1,10x (corta no máximo 4,5% de cada lado): um 1,85:1 num quadro 16:9 (pede 1,04x) fica sem barras, um 2,39:1 fica com barras bem mais finas do que com 1,05x. UMA constante, fácil de mudar */
    private static let zoomMax = 1.10

    private func applyScale(force: Bool = false) {
        let w = Int(videoView.bounds.width.rounded()), h = Int(videoView.bounds.height.rounded())
        if w <= 0 || h <= 0 { return }
        // tamanho da janela a mudar (tela cheia, arrastar): espera parar antes de mexer no recorte. Mexer no vout durante a animação deixava a
        // imagem deslocada e uma cópia velha no canto até o próximo redimensionamento
        if force { viewW = w; viewH = h }
        else if w != viewW || h != viewH {
            let first = lastScaleKey.isEmpty
            viewW = w; viewH = h
            if !first {
                sizeStamp = Date()
                resizeTimer?.invalidate()
                let t = Timer(timeInterval: 0.35, repeats: false) { [weak self] _ in self?.applyScale() }
                RunLoop.main.add(t, forMode: .common)
                resizeTimer = t
                return
            }
        } else if Date().timeIntervalSince(sizeStamp) < 0.3 { return }
        // tamanho do quadro (pixels do vídeo) lido enquanto ainda não há recorte, para não confundir com o quadro já recortado
        if lastCropSet == nil { let vs = player.videoSize; if vs.width > 0 && vs.height > 0 { srcSize = vs } }
        let key = "\(w)x\(h)/\(scaleMode)/\(barsKey())/\(fillPending)"
        if !force && lastScaleKey == key { return }
        lastScaleKey = key
        if videoView.fillScreen { videoView.fillScreen = false }
        if !aspectCleared { aspectCleared = true; player.videoAspectRatio = nil }   // nunca se muda a proporção: uma vez basta
        var crop: String? = nil
        var rect: (x0: Double, y0: Double, x1: Double, y1: Double)? = nil
        if scaleMode == 1, !fillPending, let c = cropGeometry(viewW: w, viewH: h) { crop = c.0; rect = c.1 }
        // "force" só reenvia o recorte quando há recorte; Normal sem recorte não toca no vout (antes: 6 envios de "nenhum" ao começar)
        if crop != lastCropSet || (force && crop != nil) {
            let changed = crop != lastCropSet
            lastCropSet = crop
            cropRect = rect
            if changed { cropGen += 1 }   // as amostras de barras recomeçam: eram de outro enquadramento (reenvio igual não conta)
            lastCropAt = Date()
            if let c = crop { vlcCropString(c).withCString { player.videoCropGeometry = UnsafeMutablePointer(mutating: $0) } }
            else { player.videoCropGeometry = nil }
            log("vout: recorte enviado \(crop.map { vlcCropString($0) } ?? "nenhum") (mudou=\(changed))")
        }
        log("tela: \(PlayerWindowController.scaleNames[scaleMode]) \(w):\(h) recorte=\(crop ?? "nenhum") barras=\(barsKey()) vlc=\(crop.map { vlcCropString($0) } ?? "nenhum")")
    }

    /** o vídeo mudou de resolução no meio da reprodução (troca de variante HLS, outro episódio...): o recorte antigo era de outro quadro.
        Lê o tamanho da FAIXA de vídeo (não muda com o recorte), recomeça a medida das barras e reenvia o recorte uma vez. */
    private func checkSourceSize() {
        guard startedPlaying, let infos = player.media?.tracksInformation as? [[String: Any]] else { return }
        for d in infos {
            guard (d[VLCMediaTracksInformationType] as? String) == VLCMediaTracksInformationTypeVideo,
                  let tw = (d[VLCMediaTracksInformationVideoWidth] as? NSNumber)?.doubleValue,
                  let th = (d[VLCMediaTracksInformationVideoHeight] as? NSNumber)?.doubleValue, tw >= 16, th >= 16 else { continue }
            let ns = CGSize(width: tw, height: th)
            if trackSize == .zero { trackSize = ns; return }
            if abs(ns.width - trackSize.width) > 2 || abs(ns.height - trackSize.height) > 2 {
                log("vídeo: resolução mudou \(Int(trackSize.width))x\(Int(trackSize.height)) -> \(Int(ns.width))x\(Int(ns.height)); recorte refeito uma vez")
                trackSize = ns
                srcSize = ns
                bars = (0, 0, 0, 0); barsMeasured = false; snapWorld = 0; pixelAspect = 1; barRefineLeft = 1; barTicks = 0
                cropGen += 1
                applyScale(force: true)
                if scaleMode == 1 { scheduleBarTick(after: 1.5) }
            }
            return
        }
    }

    /** O libvlc 3.0.x (o do VLCKit 3.7.3, medido) lê "LxA+X+Y" como X até L e Y até A (L e A viram a borda de direita/baixo), não como largura e altura.
        O formato por bordas "esq+topo+dir+baixo" (pixels tirados de cada lado) é sem ambiguidade (medido com o libvlc 3.0.23, mesmo commit 79128878):
        é o que se manda ao VLC. O texto "LxA+X+Y" continua sendo o formato interno (log, testes). Só a proporção ("960:600") passa como está. */
    private func vlcCropString(_ c: String) -> String {
        let parts = c.split(separator: "+").map(String.init)
        guard parts.count == 3, let wh = parts.first?.split(separator: "x").map(String.init), wh.count == 2,
              let w = Int(wh[0]), let h = Int(wh[1]), let x = Int(parts[1]), let y = Int(parts[2]) else { return c }
        let fw = Int(srcSize.width), fh = Int(srcSize.height)
        guard fw > 0, fh > 0 else { return c }
        return "\(x)+\(y)+\(max(0, fw - x - w))+\(max(0, fh - y - h))"
    }

    @objc private func toggleScale(_ sender: NSButton) {
        setScaleMode((scaleMode + 1) % 2)
        showControls()
    }

    /** qualquer valor que não seja 1 (Preencher), incluindo o antigo "Esticar", vira Normal */
    func setScaleMode(_ m: Int) {
        scaleMode = m == 1 ? 1 : 0
        (scaleButton as? GlassButton)?.set(symbol: "aspectratio", label: "Ecrã: \(PlayerWindowController.scaleNames[scaleMode])")
        fillGen += 1
        barRefineLeft = 1
        barTicks = 0
        fillPending = scaleMode == 1 && !barsMeasured && startedPlaying
        applyScale(force: true)
        if scaleMode == 1 {
            barTicks = 0
            scheduleBarTick(after: fillPending ? 0.12 : 1.5)
            if fillPending {
                let g = fillGen
                let wait = Double(ProcessInfo.processInfo.environment["FP_FILL_WAIT"] ?? "") ?? 3.0   // FP_FILL_WAIT só nos testes (fotografias simuladas são lentas)
                DispatchQueue.main.asyncAfter(deadline: .now() + wait) { [weak self] in
                    guard let self = self, self.fillGen == g, self.fillPending else { return }
                    self.log("tela: sem medir as barras a tempo; aplica sem elas")
                    self.fillPending = false
                    self.applyScale(force: true)
                    self.barTicks = 0   // a rajada gastou os ticks "rápidos": a medida normal recomeça (2 s, 2 s, ...)
                    self.scheduleBarTick(after: 1.5)
                }
            }
        } else { barTimer?.invalidate(); barTimer = nil }
    }

    // ---------- barras pretas gravadas dentro do vídeo ----------
    // Amostras pequenas (fotografia do VLC, 192 px de largura) feitas fora da thread principal, de 2 em 2 s no início e depois de 20 em 20 s.
    // Uma linha/coluna só é "barra" se foi preta em TODAS as últimas 8 amostras (mínimo 3): cenas escuras não criam barras falsas.
    // A fotografia pode vir do quadro inteiro ou só da parte recortada (depende do VLC): o tamanho dela diz qual dos dois (snapWorld),
    // e as barras são sempre guardadas em fração do quadro inteiro.
    private static let barMinSamples = 3, barMaxSamples = 8, barLuma = 40

    private func barsKey() -> String { String(format: "%.3f/%.3f/%.3f/%.3f", bars.t, bars.b, bars.l, bars.r) }

    private func scheduleBarTick(after: TimeInterval? = nil) {
        barTimer?.invalidate()
        barTimer = nil
        // fotografias só enquanto servem: depois de ~20 rondas (≈ 4 min) já não há o que medir (cada fotografia é uma chamada ao vout vivo)
        guard scaleMode == 1, !finished, barTicks <= 20 else { return }
        let delay = after ?? (fillPending ? 0.12 : (barTicks < 10 ? 2.0 : 20.0))
        let t = Timer(timeInterval: delay, repeats: false) { [weak self] _ in self?.barTick() }
        RunLoop.main.add(t, forMode: .common)
        barTimer = t
    }

    /** teste automático sem placa gráfica (FP_SNAP_SIM = pasta): o "VLC" é simulado por um script que lê pedido.txt e escreve resposta.png */
    private static func simSnapshot(dir: String, path: String, crop: String) -> Int32 {
        let req = dir + "/pedido.txt", resp = dir + "/resposta.png"
        try? FileManager.default.removeItem(atPath: resp)
        do { try crop.write(toFile: req, atomically: true, encoding: .utf8) } catch { return -4 }
        for _ in 0..<80 {
            if FileManager.default.fileExists(atPath: resp) {
                usleep(100_000)
                try? FileManager.default.moveItem(atPath: resp, toPath: path)
                return 0
            }
            usleep(100_000)
        }
        return -5
    }

    private func barTick() {
        barTicks += 1
        scheduleBarTick()
        let env = ProcessInfo.processInfo.environment
        guard scaleMode == 1, startedPlaying, !finished, player.isPlaying, !barBusy, env["FP_NO_BARS"] == nil else { return }
        // sem o tamanho do quadro ou com um recorte que não conhecemos: não se mede
        if srcSize.width < 16 || srcSize.height < 16 || (lastCropSet != nil && cropRect == nil) { return }
        // logo depois de mexer no recorte o vout ainda está a refazer a imagem: a fotografia espera
        if !fillPending && Date().timeIntervalSince(lastCropAt) < 1.0 { return }
        barBusy = true
        let path = NSTemporaryDirectory() + "frameplay-barras-\(ProcessInfo.processInfo.processIdentifier).png"
        let gen = cropGen, rect = cropRect, tickNo = barTicks, cropNow = lastCropSet ?? "none"
        let sim = env["FP_SNAP_SIM"]
        barQueue.async { [weak self] in
            guard let self = self else { return }
            try? FileManager.default.removeItem(atPath: path)
            // sem saída de vídeo (ou a mudar): o ajudante devolve erro em vez de a exceção fechar o app
            var rc: Int32 = -3
            if let d = sim { rc = PlayerWindowController.simSnapshot(dir: d, path: path, crop: cropNow) }
            else if self.player.hasVideoOut { rc = fpTrySnapshot(self.player, path as NSString, 192, 0) }
            if rc != 0 { self.log("barras: sem fotografia (código \(rc))") }
            let res = rc == 0 ? self.analyzeSnapshot(path: path, gen: gen) : nil
            // só no teste automático: guarda as primeiras fotografias para se ver o que o VLC mede
            if PlayerWindowController.testLog && tickNo <= 14 { try? FileManager.default.copyItem(atPath: path, toPath: "/tmp/frameplay-snap-\(tickNo).png") }
            try? FileManager.default.removeItem(atPath: path)
            DispatchQueue.main.async {
                self.barBusy = false
                if let r = res { self.barResult(r, gen: gen, rect: rect) }
            }
        }
    }

    private struct BarResult { var t = 0.0, b = 0.0, l = 0.0, r = 0.0, w = 0, h = 0, samples = 0 }

    private static func lead(_ a: [Bool]) -> Int { var n = 0; while n < a.count && !a[n] { n += 1 }; return n == a.count ? 0 : n }
    private static func trail(_ a: [Bool]) -> Int { var n = 0; while n < a.count && !a[a.count - 1 - n] { n += 1 }; return n == a.count ? 0 : n }

    /** fila de fundo: lê a fotografia, regista que linhas/colunas têm algo que não é preto e, com amostras suficientes, devolve as barras
        (fração da própria fotografia). As amostras recomeçam quando o recorte muda (gen). */
    private func analyzeSnapshot(path: String, gen: Int) -> BarResult? {
        guard let src = CGImageSourceCreateWithURL(URL(fileURLWithPath: path) as CFURL, nil), let img = CGImageSourceCreateImageAtIndex(src, 0, nil) else {
            log("barras: ficheiro da fotografia ilegível"); return nil }
        let w = img.width, h = img.height
        guard w >= 32, h >= 16, w <= 2000, h <= 2000 else { return nil }
        var px = [UInt8](repeating: 0, count: w * h * 4)
        let drawn: Bool = px.withUnsafeMutableBytes { buf in
            guard let ctx = CGContext(data: buf.baseAddress, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4, space: CGColorSpaceCreateDeviceRGB(),
                                      bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return false }
            ctx.draw(img, in: CGRect(x: 0, y: 0, width: w, height: h))
            return true
        }
        if !drawn { return nil }
        let pxs = px
        func luma(_ x: Int, _ y: Int) -> Int { let i = (y * w + x) * 4; return (Int(pxs[i]) * 77 + Int(pxs[i + 1]) * 150 + Int(pxs[i + 2]) * 29) >> 8 }
        let thr = PlayerWindowController.barLuma
        var rows = [Bool](repeating: false, count: h), cols = [Bool](repeating: false, count: w)
        let x0 = w / 5, x1 = w * 4 / 5, y0 = h / 5, y1 = h * 13 / 20   // colunas: só 20%-65% da altura (a legenda fica em baixo)
        var any = 0
        for y in 0..<h {
            var c = 0
            for x in x0..<x1 where luma(x, y) > thr { c += 1 }
            rows[y] = c * 100 > (x1 - x0) * 2
            if rows[y] { any += 1 }
        }
        for x in 0..<w {
            var c = 0
            for y in y0..<y1 where luma(x, y) > thr { c += 1 }
            cols[x] = c * 100 > (y1 - y0) * 2
        }
        // quadro quase todo preto (fade, transição): não conta
        if any * 100 < h * 8 { log("barras: fotografia \(w)x\(h) quase toda preta, ignorada"); return nil }
        if barSamplesGen != gen { barSamples.removeAll(); barSamplesGen = gen }
        if let f = barSamples.first, f.rows.count != h || f.cols.count != w { barSamples.removeAll() }
        barSamples.append((rows, cols))
        while barSamples.count > PlayerWindowController.barMaxSamples { barSamples.removeFirst() }
        var res = BarResult(); res.w = w; res.h = h; res.samples = barSamples.count
        if barSamples.count < PlayerWindowController.barMinSamples { return res }
        var ur = [Bool](repeating: false, count: h), uc = [Bool](repeating: false, count: w)
        for s in barSamples {
            for i in 0..<h where s.rows[i] { ur[i] = true }
            for i in 0..<w where s.cols[i] { uc[i] = true }
        }
        var t = Double(PlayerWindowController.lead(ur)) / Double(h), b = Double(PlayerWindowController.trail(ur)) / Double(h)
        var l = Double(PlayerWindowController.lead(uc)) / Double(w), r = Double(PlayerWindowController.trail(uc)) / Double(w)
        // folga de 1 linha/coluna da fotografia: a transição suave da borda não deixa uma risca preta
        if t > 0 { t += 1.0 / Double(h) }
        if b > 0 { b += 1.0 / Double(h) }
        if l > 0 { l += 1.0 / Double(w) }
        if r > 0 { r += 1.0 / Double(w) }
        res.t = t; res.b = b; res.l = l; res.r = r
        return res
    }

    /** thread principal: põe o resultado da fotografia em fração do QUADRO INTEIRO e, se as barras mudaram, refaz o recorte */
    private func barResult(_ r: BarResult, gen: Int, rect: (x0: Double, y0: Double, x1: Double, y1: Double)?) {
        if scaleMode != 1 || gen != cropGen { return }   // o recorte mudou entretanto: amostra de outro enquadramento
        if r.samples < PlayerWindowController.barMinSamples { return }
        barsMeasured = true
        let fw = Double(srcSize.width), fh = Double(srcSize.height)
        let s = Double(r.w) / Double(r.h), frameAspect = fw / fh
        var R = (x0: 0.0, y0: 0.0, x1: 1.0, y1: 1.0)
        if let c = rect, c.x1 - c.x0 < 0.98 || c.y1 - c.y0 < 0.98 {
            // recorte menor que o quadro: a fotografia é do quadro inteiro (mundo 1) ou só da parte recortada (mundo 2)? O formato diz.
            let cropAspect = (c.x1 - c.x0) * fw / ((c.y1 - c.y0) * fh)
            let isFrame = abs(s / (frameAspect * pixelAspect) - 1) < 0.03, isCrop = abs(s / (cropAspect * pixelAspect) - 1) < 0.03
            if isFrame && !isCrop { snapWorld = 1 } else if isCrop && !isFrame { snapWorld = 2 }
            else if snapWorld == 0 { log("barras: fotografia \(r.w)x\(r.h) ambígua, ignorada"); return }
            if snapWorld == 2 { R = c }
        } else {
            // quadro inteiro: a proporção da fotografia dá a proporção dos pixels (SAR)
            let pa = s / frameAspect
            pixelAspect = (pa > 0.5 && pa < 2) ? (abs(pa - 1) < 0.02 ? 1 : pa) : 1
        }
        let rw = R.x1 - R.x0, rh = R.y1 - R.y0
        // fração do quadro: com barra medida, a borda dela; sem barra na fotografia, o que já se sabia (nunca mais do que a borda da fotografia)
        var t = r.t > 0 ? R.y0 + r.t * rh : min(bars.t, R.y0)
        var b = r.b > 0 ? (1 - R.y1) + r.b * rh : min(bars.b, 1 - R.y1)
        var l = r.l > 0 ? R.x0 + r.l * rw : min(bars.l, R.x0)
        var rr = r.r > 0 ? (1 - R.x1) + r.r * rw : min(bars.r, 1 - R.x1)
        if t < 0.015 { t = 0 }
        if b < 0.015 { b = 0 }
        if l < 0.015 { l = 0 }
        if rr < 0.015 { rr = 0 }
        // na dúvida, sem barras: sobraria pouco da imagem
        if 1 - t - b < 0.35 || 1 - l - rr < 0.35 { t = 0; b = 0; l = 0; rr = 0 }
        // barras de cima e de baixo vêm sempre em par (a legenda "suja" a de baixo): sem a de cima não se confia na de baixo
        if t == 0 { b = 0 } else if t > b { b = t }
        let ch = abs(t - bars.t) > 0.004 || abs(b - bars.b) > 0.004 || abs(l - bars.l) > 0.004 || abs(rr - bars.r) > 0.004
        if ch && (fillPending || barRefineLeft > 0) {
            // durante o Preencher pendente a mudança entra no recorte final (um só envio, logo abaixo); depois dele há UM ajuste fino
            if !fillPending { barRefineLeft -= 1 }
            bars = (t, b, l, rr)
            log("barras: cima \(String(format: "%.3f", t)) baixo \(String(format: "%.3f", b)) esq \(String(format: "%.3f", l)) dir \(String(format: "%.3f", rr)) (amostras \(r.samples), fotografia \(r.w)x\(r.h), mundo \(snapWorld), vídeo \(Int(fw))x\(Int(fh)))")
            if !fillPending { applyScale() }
        } else if ch { log("barras: mudança ignorada (o ajuste fino já foi feito; o recorte não mexe mais)") }
        if fillPending { fillPending = false; applyScale(force: true) }   // medida pronta: aplica o recorte final de uma vez
    }

    /** recorte "LxA+X+Y" (pixels do vídeo): a imagem real (sem as barras) cobre a vista com a proporção dela, centrada, sem esticar.
        Devolve também o recorte em fração do quadro (nil se só se conhece a proporção da vista). */
    private func cropGeometry(viewW: Int, viewH: Int) -> (String, (x0: Double, y0: Double, x1: Double, y1: Double)?)? {
        let ratio = "\(viewW):\(viewH)"
        let fw = Double(srcSize.width), fh = Double(srcSize.height)
        // sem o tamanho do vídeo (ainda a abrir): só a proporção da vista (recorte centrado sobre o quadro todo)
        if fw < 16 || fh < 16 { return (ratio, nil) }
        let ax = bars.l * fw, ay = bars.t * fh
        let aw = fw - ax - bars.r * fw, ah = fh - ay - bars.b * fh
        if aw < 16 || ah < 16 { return (ratio, nil) }
        // proporção da vista em pixels do vídeo (a proporção dos pixels pode não ser 1:1)
        let rp = Double(viewW) / Double(viewH) / pixelAspect
        var cw = aw, ch = aw / rp
        if ch > ah { ch = ah; cw = ah * rp }
        // limite de zoom (igual em X e em Y): no máximo zoomMax vezes a imagem do modo Normal; se as barras pedirem mais, o recorte
        // cresce até o limite e sobram barras mais finas (o recorte pode incluir parte das barras)
        let nFit = min(Double(viewH) / fh, Double(viewW) / (fw * pixelAspect))
        let minCh = Double(viewH) / (nFit * PlayerWindowController.zoomMax)
        if ch < minCh { ch = minCh; cw = ch * rp }
        // cada dimensão é limitada ao quadro sozinha (sem manter a proporção da janela): assim o zoom nunca passa do limite; se as duas passam
        // do quadro, o recorte é o quadro inteiro (= Normal) e o VLC põe as barras da janela
        cw = min(cw, fw); ch = min(ch, fh)
        let cx = ax + aw / 2, cy = ay + ah / 2
        var x = Int((cx - cw / 2).rounded()), y = Int((cy - ch / 2).rounded())
        var iw = Int(cw.rounded()), ih = Int(ch.rounded())
        iw = max(16, min(Int(fw), iw)); ih = max(16, min(Int(fh), ih))
        x = max(0, min(Int(fw) - iw, x)); y = max(0, min(Int(fh) - ih, y))
        return ("\(iw)x\(ih)+\(x)+\(y)", (Double(x) / fw, Double(y) / fh, Double(x + iw) / fw, Double(y + ih) / fh))
    }

    private static func get(_ url: URL) -> Data? {
        if let pre = NextPrep.take(url.absoluteString) { return pre }   // o episódio anterior já a descarregou
        return HttpGet.data(url, onRetry: { m in NSLog("FramePlay download: %@", m) })
    }

    // ---------- hash do OpenSubtitles ----------
    private static let chunkSize = 65536

    private struct RangeResult {
        var data: Data? = nil
        var total: Int64 = -1
        var finalURL: URL? = nil
        var disposition: String? = nil
        var error = ""
    }

    /** coleta no máximo `need` bytes de uma resposta com Range e cancela o resto (um servidor sem Range mandaria o arquivo inteiro);
        segue os redirecionamentos do debrid mantendo o Range */
    private final class RangeFetcher: NSObject, URLSessionDataDelegate {
        var data = Data()
        var status = 0
        var total: Int64 = -1
        var finalURL: URL?
        var disposition: String?
        var failure = ""
        var cancelledByUs = false
        let sem = DispatchSemaphore(value: 0)
        let need: Int
        let mustBePartial: Bool
        let range: String
        init(need: Int, mustBePartial: Bool, range: String) { self.need = need; self.mustBePartial = mustBePartial; self.range = range }

        func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                        newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
            var r = request
            r.setValue(range, forHTTPHeaderField: "Range")
            r.setValue("identity", forHTTPHeaderField: "Accept-Encoding")
            completionHandler(r)
        }
        func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive response: URLResponse,
                        completionHandler: @escaping (URLSession.ResponseDisposition) -> Void) {
            if let h = response as? HTTPURLResponse {
                status = h.statusCode
                finalURL = h.url
                disposition = h.value(forHTTPHeaderField: "Content-Disposition")
                if let cr = h.value(forHTTPHeaderField: "Content-Range"), let slash = cr.lastIndex(of: "/") {
                    total = Int64(cr[cr.index(after: slash)...].trimmingCharacters(in: .whitespaces)) ?? -1
                }
                if total < 0 && status == 200 { total = Int64(h.value(forHTTPHeaderField: "Content-Length") ?? "") ?? -1 }
                if !(status == 206 || (status == 200 && !mustBePartial)) {
                    failure = status == 200 ? "servidor sem suporte a Range" : "HTTP \(status)"
                    cancelledByUs = true
                    completionHandler(.cancel)
                    return
                }
            }
            completionHandler(.allow)
        }
        func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
            self.data.append(data)
            if self.data.count >= need { cancelledByUs = true; dataTask.cancel() }
        }
        func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
            if let e = error, !cancelledByUs { failure = e.localizedDescription }
            sem.signal()
        }
    }

    private static func getRange(_ url: URL, _ range: String, mustBePartial: Bool) -> RangeResult {
        let direct = LinkCache.resolve(url)
        let r = getRangeAt(direct, range, mustBePartial: mustBePartial)
        if r.data != nil || direct == url { return r }
        LinkCache.drop(url)   // o destino guardado não serviu: pelo link original
        return getRangeAt(url, range, mustBePartial: mustBePartial)
    }
    private static func getRangeAt(_ url: URL, _ range: String, mustBePartial: Bool) -> RangeResult {
        var res = RangeResult()
        let fetcher = RangeFetcher(need: chunkSize, mustBePartial: mustBePartial, range: range)
        let cfg = URLSessionConfiguration.ephemeral
        cfg.timeoutIntervalForRequest = 12 // o debrid pode demorar para resolver o link
        let session = URLSession(configuration: cfg, delegate: fetcher, delegateQueue: nil)
        var req = URLRequest(url: url, timeoutInterval: 12)
        req.setValue(range, forHTTPHeaderField: "Range")
        req.setValue("identity", forHTTPHeaderField: "Accept-Encoding")
        req.setValue("FramePlay", forHTTPHeaderField: "User-Agent")
        let task = session.dataTask(with: req)
        task.resume()
        if fetcher.sem.wait(timeout: .now() + 15) == .timedOut {
            task.cancel()
            session.invalidateAndCancel()
            res.error = "tempo esgotado"
            return res
        }
        session.finishTasksAndInvalidate()
        if !(fetcher.status == 206 || (fetcher.status == 200 && !mustBePartial)) {
            res.error = fetcher.failure.isEmpty ? "HTTP \(fetcher.status)" : fetcher.failure
            return res
        }
        res.data = Data(fetcher.data.prefix(chunkSize))
        res.total = fetcher.total
        res.finalURL = fetcher.finalURL
        res.disposition = fetcher.disposition
        return res
    }

    private static func headSize(_ url: URL) -> Int64 {
        var req = URLRequest(url: url, timeoutInterval: 6)
        req.httpMethod = "HEAD"
        req.setValue("FramePlay", forHTTPHeaderField: "User-Agent")
        let sem = DispatchSemaphore(value: 0)
        var size: Int64 = -1
        URLSession.shared.dataTask(with: req) { _, resp, _ in
            if let h = resp as? HTTPURLResponse, h.statusCode < 400 { size = Int64(h.value(forHTTPHeaderField: "Content-Length") ?? "") ?? -1 }
            sem.signal()
        }.resume()
        _ = sem.wait(timeout: .now() + 7)
        return size
    }

    private static func sum64(_ d: Data) -> UInt64 {
        let b = [UInt8](d)
        var s: UInt64 = 0
        var i = 0
        while i + 8 <= b.count {
            var w: UInt64 = 0
            for k in 0..<8 { w |= UInt64(b[i + k]) << UInt64(8 * k) } // little-endian
            s = s &+ w
            i += 8
        }
        return s
    }

    /** nome do arquivo no Content-Disposition (filename*=UTF-8''... ou filename="...") */
    private static func dispositionName(_ cd: String?) -> String? {
        guard let cd = cd else { return nil }
        let ns = cd as NSString
        let full = NSRange(location: 0, length: ns.length)
        if let re = try? NSRegularExpression(pattern: "filename\\*\\s*=\\s*[^']*'[^']*'([^;]+)", options: .caseInsensitive),
           let m = re.firstMatch(in: cd, range: full), m.numberOfRanges > 1 {
            let raw = ns.substring(with: m.range(at: 1)).trimmingCharacters(in: .whitespaces)
            return raw.removingPercentEncoding ?? raw
        }
        if let re = try? NSRegularExpression(pattern: "filename\\s*=\\s*\"?([^\";]+)\"?", options: .caseInsensitive),
           let m = re.firstMatch(in: cd, range: full), m.numberOfRanges > 1 {
            return ns.substring(with: m.range(at: 1)).trimmingCharacters(in: .whitespaces)
        }
        return nil
    }

    /** hash = tamanho + soma das palavras de 64 bits dos primeiros e dos últimos 64 KiB, módulo 2^64 */
    private static func computeHash(_ url: URL) -> VideoHash {
        var v = VideoHash()
        guard url.scheme == "http" || url.scheme == "https" else { v.error = "link não é http"; return v }
        // o início e o fim do arquivo pedem-se AO MESMO TEMPO (o fim com "bytes=-65536"): num debrid cada pedido custa 1-3 s e antes eram em fila.
        // Se o servidor não aceita esse pedido do fim, cai no jeito de antes (tamanho pelo início, depois o fim)
        let tail = AudioBox<RangeResult?>(nil)
        let g = DispatchGroup()
        g.enter()
        DispatchQueue.global(qos: .userInitiated).async { tail.value = getRange(url, "bytes=-\(chunkSize)", mustBePartial: true); g.leave() }
        let a = getRange(url, "bytes=0-\(chunkSize - 1)", mustBePartial: false)
        g.wait()
        guard let ad = a.data else { v.error = "início do arquivo: \(a.error)"; return v }
        if ad.count != chunkSize { v.error = "início do arquivo curto (\(ad.count) bytes)"; return v }
        v.headerName = dispositionName(a.disposition)
        v.finalURL = a.finalURL
        var size = a.total
        var bdata: Data? = nil
        if let t = tail.value, let td = t.data, td.count == chunkSize, t.total >= Int64(chunkSize), size < 0 || size == t.total {
            size = t.total
            bdata = td
        }
        if size < 0 { size = headSize(a.finalURL ?? url) }
        if size < Int64(chunkSize) { v.error = "tamanho do arquivo desconhecido"; return v }
        if bdata == nil {
            let range = "bytes=\(size - Int64(chunkSize))-\(size - 1)"
            // o link final já está resolvido pelo debrid: usa direto; se falhar, tenta o link original
            var b = getRange(a.finalURL ?? url, range, mustBePartial: true)
            if b.data == nil, let fu = a.finalURL, fu != url { b = getRange(url, range, mustBePartial: true) }
            guard let bd = b.data else { v.error = "fim do arquivo: \(b.error)"; return v }
            if bd.count != chunkSize { v.error = "fim do arquivo curto (\(bd.count) bytes)"; return v }
            bdata = bd
        }
        let h = UInt64(size) &+ sum64(ad) &+ sum64(bdata!)
        v.hash = String(format: "%016llx", h)
        v.size = size
        return v
    }

    /** nunca devolve nil: `error` diz o que houve */
    private static func computeHashTimeboxed(_ url: URL, seconds: Double) -> VideoHash {
        let lock = NSLock()
        var result: VideoHash? = nil
        let sem = DispatchSemaphore(value: 0)
        DispatchQueue.global(qos: .userInitiated).async {
            let r = computeHash(url)
            lock.lock()
            result = r
            lock.unlock()
            sem.signal()
        }
        if sem.wait(timeout: .now() + seconds) == .timedOut {
            var t = VideoHash()
            t.error = "tempo esgotado (\(Int(seconds)) s)"
            return t
        }
        lock.lock()
        defer { lock.unlock() }
        return result ?? VideoHash()
    }

    private static let videoExts = ["mkv", "mp4", "avi", "m4v", "mov", "wmv", "ts", "webm", "mpg", "mpeg"]
    private static func videoLike(_ name: String?) -> String? {
        guard let n = name, !n.isEmpty else { return nil }
        let ext = (n as NSString).pathExtension.lowercased()
        return videoExts.contains(ext) && n.count > ext.count + 1 ? n : nil
    }

    /** nome do arquivo: último trecho do caminho do link ORIGINAL (decodificado; nos links do Torrentio é o nome real da release),
        senão o Content-Disposition, senão o último trecho do link final; nil se nenhum parecer um vídeo */
    private static func fileName(of url: URL, _ vh: VideoHash) -> String? {
        if let n = videoLike(url.lastPathComponent) { return n }
        if let n = videoLike(vh.headerName) { return n }
        if let fu = vh.finalURL, let n = videoLike(fu.lastPathComponent) { return n }
        return nil
    }

    private static func encodeComponent(_ s: String, keep: String = "") -> String {
        // como o Uri.encode do Android: só letras e dígitos ASCII e _-!.~'()* ficam como estão (mais `keep`)
        s.addingPercentEncoding(withAllowedCharacters: CharacterSet(charactersIn: "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_-!.~'()*" + keep)) ?? s
    }

    /** extras no formato do serviço de origem (videoHash=...&videoSize=...&filename=...), só com o que temos */
    private static func makeExtras(_ vh: VideoHash, _ filename: String?) -> String {
        var parts: [String] = []
        if let h = vh.hash { parts.append("videoHash=\(h)"); parts.append("videoSize=\(vh.size)") }
        if let f = filename { parts.append("filename=\(encodeComponent(f))") }
        return parts.joined(separator: "&")
    }

    private static func search(_ type: String, _ id: String, _ extras: String, videoName: String? = nil, account: [(name: String, base: String)] = []) -> SubtitleSync.SearchResult {
        // FP_TEST_ADDON_BASE só existe nos testes (um addon falso local); nunca afeta o uso normal
        let base = ProcessInfo.processInfo.environment["FP_TEST_ADDON_BASE"] ?? SubtitleAddons.osV3.base
        // um addon: o principal com os prazos de hoje (primary), os outros com prazo curto e sem repetir o pedido
        let one: (String, Bool) -> SubtitleSync.SearchResult = { b, primary in
            let path = b + "/subtitles/\(encodeComponent(type))/\(encodeComponent(id, keep: ":"))"
                + (extras.isEmpty ? "" : "/" + extras) + ".json"
            guard let api = URL(string: path) else { return SubtitleSync.SearchResult() }
            let data = primary ? get(api) : HttpGet.data(api, timeout: 4, attempts: 1)
            return SubtitleSync.parseSearch(data, videoName: videoName)
        }
        // vários addons de legendas: os da conta sempre, os incluídos extra só com a flag e só com o endereço de produção (um endereço de teste é o principal falso; só entram os da conta)
        // FP_TEST_SUBBASES ("nome|endereço,nome|endereço"): só nos testes (addons da conta falsos locais)
        var acc = account
        if let t = ProcessInfo.processInfo.environment["FP_TEST_SUBBASES"] {
            for part in t.split(separator: ",") { let kv = part.split(separator: "|", maxSplits: 1).map(String.init); if kv.count == 2 { acc.append((kv[0], kv[1])) } }
        }
        // um addon de IA que já respondeu com erro de conta/chave nesta sessão (AiSubs.markBroken) não se volta a perguntar até a app reiniciar
        let accA = SubtitleAddons.accountAddons(acc).filter { !($0.ai && AiSubs.skipBroken && AiSubs.isBroken($0.name)) }
        let prod = base == SubtitleAddons.osV3.base
        if !accA.isEmpty || (prod && SubtitleAddons.isEnabled) {
            let first: [SubtitleAddons.Addon] = prod ? SubtitleAddons.active : [SubtitleAddons.Addon(name: "OpenSubtitles", base: base, account: false, ai: false)]
            return SubtitleAddons.searchAll(first + accA, videoName: videoName) { a, primary in one(a.base, primary) }
        }
        return one(base, true)
    }

    // ---------- próximo episódio e fonte de reserva ----------
    /** os capítulos do arquivo (nome e início em ms) lidos do VLCKit por ligação dinâmica (sem depender do nome exato da API); nil se não há */
    private func chapterInfo() -> ([String], [Int64])? {
        let sel = NSSelectorFromString("chapterDescriptionsOfTitle:")
        guard player.responds(to: sel), let imp = player.method(for: sel) else { return nil }
        typealias F = @convention(c) (AnyObject, Selector, Int) -> NSArray?
        guard let arr = unsafeBitCast(imp, to: F.self)(player, sel, 0), arr.count > 0 else { return nil }
        var names: [String] = [], starts: [Int64] = []
        for case let d as [String: Any] in arr {
            var name = "", off: Int64 = 0
            for (k, v) in d {
                if k.hasSuffix("Name"), let s = v as? String { name = s }
                if k.hasSuffix("TimeOffset"), let n = v as? NSNumber { off = n.int64Value }
            }
            names.append(name); starts.append(off)
        }
        return (names, starts)
    }

    private var creditsChAt = Date.distantPast
    private var creditsCh: ([String], [Int64])?
    private func introTick(_ t: Int64, len: Int64) {
        guard metaType == "series" || metaId.contains(":") else { return }   // só episódios: num filme a abertura faz parte do filme
        if Date() >= introLookAt {
            introLookAt = Date().addingTimeInterval(5)
            if introRange == nil { introRange = IntroStore.range(metaId) }
            let ch = chapterInfo(), old = skipMarks
            skipMarks = SkipMarks.of(names: ch?.0, starts: ch?.1, length: len, audioIntro: introRange.map { (Int64($0.0), Int64($0.1)) })
            if let m = skipMarks.recap, old.recap == nil { log("resumo deste episódio: \(m.0 / 1000)-\(m.1 / 1000) s") }
            if let m = skipMarks.intro, old.intro == nil { log("abertura deste episódio: \(m.0 / 1000)-\(m.1 / 1000) s") }
        }
        func inside(_ r: (Int64, Int64)?) -> Bool { guard let r = r else { return false }; return t >= r.0 && t < r.1 - 1500 }
        let recap = !recapDone && inside(skipMarks.recap)
        skipNow = recap ? skipMarks.recap : !introDone && inside(skipMarks.intro) ? skipMarks.intro : nil
        let want = skipNow != nil && nextCard.isHidden
        if want { skipIntroBtn.title = Textos.t(recap ? "Saltar resumo  ⏭" : "Saltar abertura  ⏭") }
        if want == skipIntroBtn.isHidden {
            skipIntroBtn.isHidden = !want
            if want { log("botão «\(recap ? "Saltar resumo" : "Saltar abertura")» à vista") }
        }
    }

    @objc private func skipIntroTapped() {
        guard let r = skipNow else { return }
        if let q = skipMarks.recap, q == r, !recapDone { recapDone = true } else { introDone = true }
        skipNow = nil
        skipIntroBtn.isHidden = true
        log("saltar abertura/resumo: \(Int(player.time.intValue) / 1000) s -> \(r.1 / 1000) s")
        userSetTime(r.1)
    }

    private func flowTick(t: Int64, len: Int64) {
        if !pendingNotice.isEmpty && startedPlaying { let n = pendingNotice; pendingNotice = ""; notice(n, seconds: 2) }
        guard startedPlaying, !advancing, !switchingSource, !rebuilding, t > 0, len > 0 else { return }
        introTick(t, len: len)
        flow.log = { [weak self] s in DispatchQueue.main.async { self?.log(s) } }
        flow.onNextSource = { [weak self] n in
            guard let src = n.src, !src.url.isEmpty, let self = self else { return }
            let subs = self.flow.x.subBases
            let log: (String) -> Void = { [weak self] s in DispatchQueue.main.async { self?.log(s) } }
            PlayerWindowController.prepNext(videoId: n.id, url: src.url, lang: self.subLang, curId: self.metaId, curURL: self.url, account: subs,
                busy: { [weak self] in self?.inStall ?? true }, gone: { [weak self] in self?.finished ?? true }, log: log)
        }
        let ch = flow.isSeries && flow.resolved ? chapterInfo() : nil
        var cue: Int64 = 0
        if let c = candForTrack(Int(player.currentVideoSubTitleIndex)), c.lastMs > 0 { cue = Int64(c.lastMs) + Int64(subDelayMs) }
        // o genérico final (também nos filmes): fechar a meio dele conta como acabado no Continuar a ver
        if Date().timeIntervalSince(creditsChAt) > 4 { creditsCh = ch ?? chapterInfo(); creditsChAt = Date() }
        flow.noteCredits(time: t, length: len, chapterNames: creditsCh?.0, chapterStarts: creditsCh?.1, lastCue: cue)
        // fonte de outra versão: só depois de o áudio recusar a legenda (nada de pedidos no arranque); séries, legenda certa ou mexida à mão: nunca
        let withEnd = attached.filter { $0.lastMs > 0 }
        let subEnds: [Int64] = withEnd.map { Int64($0.lastMs) }
        flow.checkVersion(length: len, time: t, subEnds: subEnds, subFps: withEnd.map { $0.fpsMilli }, userEdits: userEdits, swap: { [weak self] req in
            guard let self = self, !self.finished, !self.advancing, !self.switchingSource else { return }
            self.flowAdvance(req)
        }, noOther: { [weak self] in self?.showVersionNotice() })
        flow.checkNotice(length: len) { [weak self] in
            guard let self = self, !self.finished, !self.advancing, !self.switchingSource else { return }
            self.noticeShown = true
            self.flowGiveUp(posMs: self.savedOpenPosition()) { [weak self] in self?.showFatal() }
        }
        switch flow.tick(time: t, length: len, paused: userPaused, chapterNames: ch?.0, chapterStarts: ch?.1, lastCue: cue) {
        case .show: showNextCard()
        case .hide: hideNextCard(); log("próximo episódio: o cartão saiu (voltou antes dos créditos)")
        case .none: break
        }
    }

    private func showNextCard() {
        guard let n = flow.next else { return }
        nextCard.set(head: "Próximo episódio em \(EpisodeFlow.countdownSeconds) s", episode: n.label)
        if let s = n.src?.url, let u = URL(string: s) { LinkCache.warm(u) }   // o destino do link fica pronto durante a contagem
        nextCard.isHidden = false
        countdownLeft = Double(EpisodeFlow.countdownSeconds)
        countdownAt = Date()
        log("próximo episódio: cartão à vista (\(n.label), fonte \(n.src == nil ? "a escolher" : "igual achada"))")
        countdown?.invalidate()
        countdown = Timer.scheduledTimer(withTimeInterval: 0.25, repeats: true) { [weak self] _ in self?.countdownTick() }
    }

    private func hideNextCard() {
        nextCard.isHidden = true
        countdown?.invalidate()
        countdown = nil
    }

    private func countdownTick() {
        let now = Date()
        if !userPaused { countdownLeft -= now.timeIntervalSince(countdownAt) }
        countdownAt = now
        if countdownLeft <= 0 { flowWatchNow(); return }
        let s = Int(countdownLeft.rounded(.up))
        nextCard.setHead(flow.next?.src != nil ? "Próximo episódio em \(s) s" : "Próximo episódio: escolher a fonte em \(s) s")
    }

    private func flowCancel() {
        _ = flow.gate.cancel()
        hideNextCard()
        log("próximo episódio: cancelado pela pessoa")
    }

    private func flowWatchNow() {
        guard !advancing, let req = flow.request() else { return }
        hideNextCard()
        ended = true
        lastTime = lastLength
        flowAdvance(req)
    }

    /** a fonte parece ser outra versão e não há outra para onde passar: mensagem curta e discreta com o botão "Outra fonte"; nunca bloqueia a reprodução */
    private func showVersionNotice(_ text: String = SourceVersion.message) {
        guard !finished, !advancing else { return }
        log("fonte de outra versão: sem outra fonte compatível; aviso na tela")
        notice(text, seconds: 10)
        otherSourceBtn.isHidden = false
        otherSourceUntil = Date().addingTimeInterval(10)
    }

    // ---------- «Esta fonte está lenta» ----------
    /** o aviso: procura primeiro a fonte mais leve (em fundo) para o botão dizer a verdade; some sozinho ao fim de ~12 s */
    private func showSlowCard() {
        guard !finished, !advancing, !switchingSource, slowCard.isHidden, !metaId.isEmpty || PlayerWindowController.testLog else { return }
        let tv = player.videoSize
        log("FONTE_LENTA paragens=\(stallCount) parado_s=\(Int(Double(stallTicks) * 0.4)) video=\(Int(tv.width))x\(Int(tv.height)) trocou=nao (aviso)")
        slowShownFlag = true
        flow.lighter(posMs: max(Int64(player.time.intValue), lastTime)) { [weak self] choice, req in
            guard let self = self, !self.finished, !self.advancing else { return }
            self.slowReq = req
            self.slowChoice = choice
            self.slowSwapBtn.title = Textos.t(SlowSource.buttonText(choice, curHeight: EpisodeFlow.height(self.flow.cur)))
            self.slowCard.isHidden = false
            self.slowUntil = Date().addingTimeInterval(SlowSource.showSeconds)
        }
    }

    private func hideSlowCard(why: String) {
        slowCard.isHidden = true
        log("FONTE_LENTA \(why) trocou=\(slowSwapped ? "sim" : "nao")")
    }

    @objc private func slowKeepTapped() { hideSlowCard(why: "continuar") }

    @objc private func slowSwapTapped() {
        guard !advancing else { return }
        if metaId.isEmpty { hideSlowCard(why: "sem título (teste)"); return }
        slowSwapped = true
        slowCard.isHidden = true
        let tv = player.videoSize
        log("FONTE_LENTA paragens=\(stallCount) parado_s=\(Int(Double(stallTicks) * 0.4)) video=\(Int(tv.width))x\(Int(tv.height)) trocou=sim (" + SlowSource.reportText(slowReq != nil ? slowChoice : nil, curHeight: EpisodeFlow.height(flow.cur)) + ")")
        if let r = slowReq { flowAdvance(r) } else { flowAdvance(.picker(id: metaId)) }
    }

    @objc private func otherSourceTapped() {
        otherSourceBtn.isHidden = true
        guard !advancing, !metaId.isEmpty else { return }
        log("fonte de outra versão: a pessoa pediu outra fonte; abre a janela de fontes")
        flowAdvance(.picker(id: metaId))
    }

    /** a recuperação desistiu: tenta a próxima fonte da mesma qualidade na mesma posição; sem ela, a mensagem de sempre */
    private func flowGiveUp(posMs: Int64, orElse: @escaping () -> Void) {
        guard !advancing, !switchingSource, flow.switches < PlayerFlow.maxSwitches, !flow.x.bases.isEmpty else { orElse(); return }
        switchingSource = true
        spinner.isHidden = false
        notice("A procurar outra fonte…", seconds: 2)
        flow.fallback(posMs: max(posMs, lastTime)) { [weak self] req in
            guard let self = self, !self.finished else { return }
            self.switchingSource = false
            if let r = req { self.log("fonte de reserva: trocando"); self.flowAdvance(r) } else { orElse() }
        }
    }

    /** entrega o pedido ao app (abrir o vídeo seguinte) e fecha esta janela sem o fecho normal (o app entrega o progresso deste vídeo ao site) */
    private func flowAdvance(_ req: FlowRequest) {
        guard !advancing else { return }
        advancing = true
        switch req {
        case .next(let id, _, _, _, let src): log("próximo episódio: tocando \(id) (\(src.addon) | \(src.filename))")
        case .picker(let id): log("próximo episódio: sem fonte igual; abre a janela de fontes de \(id)")
        case .swap(let src, let pos, let n, _, _): log("fonte de reserva: trocando para \(src.addon) | \(src.filename) em \(pos) ms (troca \(n) de \(PlayerFlow.maxSwitches))")
        case .versionSwap(let src, let pos, _, let vn, _, _): log("fonte de outra versão: trocando para \(src.addon) | \(src.filename) em \(pos) ms (troca de versão \(vn) de \(PlayerFlow.maxVerSwitches))")
        }
        let cb = onAdvance
        onFinish = nil
        // pára o vídeo antes de abrir o seguinte (um player de cada vez)
        finish()
        let t = lastTime, l = lastLength, e = ended
        window?.close()
        cb?(req, t, l, e)
    }

    // ---------- fechar ----------
    @objc func closePlayer() { window?.performClose(nil) }

    func windowWillClose(_ notification: Notification) { finish() }
    func windowDidResize(_ notification: Notification) { applyUiScale(); applyScale() }

    override func close() {
        finish()
        super.close()
    }

    private func finish() {
        if finished { return }
        finished = true
        writeFluidez()
        hideTuned(force: true)
        countdown?.invalidate()
        countdown = nil
        timer?.invalidate(); seekCommitTimer?.invalidate(); seekWatchTimer?.invalidate()
        timer = nil
        barTimer?.invalidate()
        barTimer = nil
        stopOverlay()
        tradutor?.cancel(); tradutor = nil   // sair do vídeo cancela a tradução
        autoGen += 1
        autoTicker?.invalidate()
        autoTicker = nil
        audioAuto?.stop()
        audioAuto = nil
        let t = Int64(player.time.intValue)
        if t > 0 { lastTime = t }
        // fechado antes de a retoma chegar ao ponto guardado: o progresso fica o que era (não vira 0:03)
        if resume.active || resume.failed { lastTime = resume.target; resume.cancel() }
        if ended { lastTime = lastLength }
        let warn = noticeShown || flow.shortUndecided(lastLength)   // vídeo de aviso do debrid: não é progresso do filme nem o marca como visto
        if warn { lastTime = 0 }
        if !ended && lastTime > 0 && metaId.isEmpty { UserDefaults.standard.set(Double(lastTime), forKey: positionKey()) }
        PowerGuard.shared.release()
        player.stop()
        player.drawable = nil
        onFinish?(lastTime, lastLength, !warn && (ended || flow.creditsSeen))
        onFinish = nil
    }

    private func format(_ ms: Int64) -> String {
        let s = max(0, ms) / 1000
        let h = s / 3600, m = (s % 3600) / 60, sec = s % 60
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, sec) : String(format: "%d:%02d", m, sec)
    }
}


/** botão do painel de sincronização: clique = onTap; segurar (mouse) repete onHold a cada ~150 ms, depois de 0,4 s; borda branca = foco do teclado */
final class SyncButton: NSButton {
    var onTap: (() -> Void)?
    /** segurando: segundos desde o começo do segurar */
    var onHold: ((TimeInterval) -> Void)?
    private var holdTimer: Timer?
    private var holdStart = Date()
    private var held = false
    var focused = false {
        didSet {
            layer?.borderWidth = focused ? 3 : 1
            layer?.borderColor = NSColor(white: 1, alpha: focused ? 1 : 0.18).cgColor
            layer?.backgroundColor = NSColor(white: 1, alpha: focused ? 0.28 : 0.16).cgColor
        }
    }

    override var acceptsFirstResponder: Bool { false }

    override func mouseDown(with event: NSEvent) {
        held = false
        holdStart = Date()
        holdTimer?.invalidate()
        if onHold != nil {
            holdTimer = Timer.scheduledTimer(withTimeInterval: 0.4, repeats: false) { [weak self] _ in self?.startRepeat() }
        }
        layer?.backgroundColor = NSColor(white: 1, alpha: 0.34).cgColor
    }

    private func startRepeat() {
        held = true
        fire()
        holdTimer = Timer.scheduledTimer(withTimeInterval: 0.15, repeats: true) { [weak self] _ in self?.fire() }
    }

    private func fire() { onHold?(Date().timeIntervalSince(holdStart)) }

    override func mouseUp(with event: NSEvent) {
        holdTimer?.invalidate()
        holdTimer = nil
        layer?.backgroundColor = NSColor(white: 1, alpha: focused ? 0.28 : 0.16).cgColor
        if !held && bounds.contains(convert(event.locationInWindow, from: nil)) { onTap?() }
        held = false
    }
}

// lista de falas do "Sincronizar pela fala"
extension PlayerWindowController: NSTableViewDataSource, NSTableViewDelegate {
    func numberOfRows(in tableView: NSTableView) -> Int { return speechCues.count }

    func tableView(_ tableView: NSTableView, viewFor tableColumn: NSTableColumn?, row: Int) -> NSView? {
        let c = speechCues[row]
        let one = c.text.replacingOccurrences(of: "\n", with: " ")
        let t = NSTextField(labelWithString: PlayerWindowController.clockString(c.startMs) + "   " + one)
        t.textColor = .white
        t.font = .monospacedDigitSystemFont(ofSize: 14, weight: .regular)
        t.lineBreakMode = .byTruncatingTail
        return t
    }
}
