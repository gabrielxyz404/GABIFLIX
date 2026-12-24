import AppKit
import WebKit

// Trailer DENTRO da app (como na TV: TvTrailerActivity). Uma sobreposição preta por cima de toda a janela do site, com o player do YouTube (IFrame API) num WKWebView
// que só nasce quando se carrega em "Trailer" e é libertado ao fechar. Esc e o botão Fechar voltam à ficha; o áudio para ao fechar; nunca abre o navegador, a não ser
// que o utilizador carregue no botão explícito "Abrir no YouTube" da mensagem que aparece quando o vídeo não pode ser embebido.
// Sem cookies nem conta Google: o WKWebView usa um armazenamento que não guarda nada (nonPersistent).

/// valor de um argumento de teste ("--nome valor"); só os testes automáticos os usam
func gfTestArg(_ name: String) -> String? {
    let a = CommandLine.arguments
    if let i = a.firstIndex(of: name), i + 1 < a.count { return a[i + 1] }
    return nil
}

/// registo dos testes automáticos (só com argumentos --gf-test*); no uso normal não escreve nada
enum TrailerLog {
    static let on = CommandLine.arguments.contains { $0.hasPrefix("--gf-test") }
    static func write(_ s: String) {
        guard on else { return }
        let line = "\(Int(Date().timeIntervalSince1970 * 1000)) GFTRAILER \(s)\n"
        let path = "/tmp/frameplay-trailer.log"
        if let h = FileHandle(forWritingAtPath: path) { h.seekToEndOfFile(); h.write(Data(line.utf8)); h.closeFile() }
        else { try? line.write(toFile: path, atomically: true, encoding: .utf8) }
    }
}

/// o único sítio por onde a app abre um endereço no navegador do Mac. Os testes provam por aqui que o trailer não o chama
/// (com --gf-test-no-open só regista, para o runner não abrir nenhum navegador)
enum ExternalOpen {
    static var count = 0
    static func open(_ url: URL, why: String) {
        count += 1
        TrailerLog.write("ABRIR-EXTERNO why=\(why) url=\(url.absoluteString)")
        if CommandLine.arguments.contains("--gf-test-no-open") { return }
        NSWorkspace.shared.open(url)
    }
}

/// recebe as mensagens do player sem prender a sobreposição (o WKUserContentController guarda o seu recetor com referência forte)
private final class TrailerMessageProxy: NSObject, WKScriptMessageHandler {
    weak var owner: TrailerOverlayView?
    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
        guard message.frameInfo.isMainFrame else { return }   // só a nossa página; o iframe do YouTube não fala com a app
        owner?.handle(message.body)
    }
}

/// o vídeo não recebe cliques (o YouTube mostraria menus e ligações); os cliques ficam com a sobreposição
private final class TrailerWebView: WKWebView {
    override func hitTest(_ point: NSPoint) -> NSView? { nil }
}

private final class TrailerGradientView: NSView {
    private let grad = CAGradientLayer()
    init(top: Bool) {
        super.init(frame: .zero)
        wantsLayer = true
        grad.colors = [NSColor(white: 0, alpha: top ? 0.78 : 0).cgColor, NSColor(white: 0, alpha: top ? 0 : 0.85).cgColor]
        grad.startPoint = CGPoint(x: 0.5, y: 1)
        grad.endPoint = CGPoint(x: 0.5, y: 0)
        layer?.addSublayer(grad)
    }
    required init?(coder: NSCoder) { fatalError("não usado") }
    override func setFrameSize(_ newSize: NSSize) {
        super.setFrameSize(newSize)
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        grad.frame = CGRect(origin: .zero, size: newSize)
        CATransaction.commit()
    }
}

/// barra de cima: arrasta a janela (a sobreposição tapa a barra de título)
private final class TrailerTopBar: NSView {
    override func mouseDown(with event: NSEvent) { window?.performDrag(with: event) }
}

final class TrailerOverlayView: NSView, WKNavigationDelegate, WKUIDelegate {
    /// chamado quando fecha (para a app largar a referência)
    var onClosed: (() -> Void)?
    /// ecrã inteiro da janela (tecla F e botão)
    var onToggleFullScreen: (() -> Void)?

    let ytId: String
    private let titleText: String
    private let base: String
    private let api: String
    private var web: WKWebView?
    private let proxy = TrailerMessageProxy()

    private let loadingView = NSView()
    private let loadingMsg = NSTextField(labelWithString: Textos.t("A carregar o trailer…"))
    private let spinner = NSProgressIndicator()
    private let messageView = NSView()
    private let messageTitle = NSTextField(labelWithString: Textos.t(TrailerLogic.unavailableTitle))
    private let messageDetail = NSTextField(labelWithString: Textos.t(TrailerLogic.unavailableDetail))
    private let topBar = TrailerTopBar()
    private let bottomBar = NSView()
    private let stateLabel = NSTextField(labelWithString: "▶")
    private let timeLabel = NSTextField(labelWithString: "0:00 / 0:00")
    private let track = NSView()
    private let fill = NSView()

    private var startWork: DispatchWorkItem?
    private var hideWork: DispatchWorkItem?
    private var previousResponder: NSResponder?
    private var enteredFullScreen = false

    private(set) var started = false
    private(set) var paused = false
    private(set) var failed = false
    private(set) var closed = false
    private var ready = false
    private var extended = false
    private var pageRequested = false
    private var cur: Double = 0
    private var dur: Double = 0
    private var lastLog: TimeInterval = 0

    init(ytId: String, title: String) {
        self.ytId = ytId
        self.titleText = title
        self.base = gfTestArg("--gf-test-trailer-base") ?? TrailerLogic.defaultBase
        self.api = gfTestArg("--gf-test-trailer-api") ?? TrailerLogic.defaultApi
        super.init(frame: .zero)
        wantsLayer = true
        layer?.backgroundColor = NSColor.black.cgColor
        proxy.owner = self
        buildLoading()
        buildMessage()
        buildBars()
        setAccessibilityLabel("Trailer")
    }

    required init?(coder: NSCoder) { fatalError("não usado") }

    override var acceptsFirstResponder: Bool { true }
    override var isOpaque: Bool { true }
    override func keyDown(with event: NSEvent) { _ = handleKey(event.keyCode) }   // sem o sinal sonoro das teclas sem uso
    override func mouseDown(with event: NSEvent) {
        if started { js("gfToggle()") }   // clicar no vídeo pausa e retoma
        showBar()
    }

    // ---------- interface ----------

    private func text(_ s: String, size: CGFloat, weight: NSFont.Weight, color: NSColor, lines: Int = 1) -> NSTextField {
        let t = NSTextField(labelWithString: s)
        t.font = .systemFont(ofSize: size, weight: weight)
        t.textColor = color
        t.maximumNumberOfLines = lines
        t.lineBreakMode = lines == 1 ? .byTruncatingTail : .byWordWrapping
        t.alignment = .center
        t.backgroundColor = .clear
        return t
    }

    private func button(_ pt: String, _ action: Selector) -> NSButton {
        let title = Textos.t(pt)
        let b = NSButton(title: title, target: self, action: action)
        b.bezelStyle = .rounded
        b.controlSize = .large
        b.appearance = NSAppearance(named: .darkAqua)
        b.setAccessibilityLabel(title)
        return b
    }

    private func buildLoading() {
        loadingView.wantsLayer = true
        loadingView.layer?.backgroundColor = NSColor.black.cgColor
        loadingView.autoresizingMask = [.width, .height]
        let name = text(titleText, size: 26, weight: .semibold, color: NSColor(white: 1, alpha: 0.95), lines: 2)
        name.preferredMaxLayoutWidth = 700
        name.isHidden = titleText.isEmpty
        loadingMsg.font = .systemFont(ofSize: 15)
        loadingMsg.textColor = NSColor(white: 1, alpha: 0.6)
        loadingMsg.alignment = .center
        spinner.style = .spinning
        spinner.controlSize = .small
        spinner.appearance = NSAppearance(named: .darkAqua)
        spinner.startAnimation(nil)
        let stack = NSStackView(views: [name, loadingMsg, spinner])
        stack.orientation = .vertical
        stack.alignment = .centerX
        stack.spacing = 14
        stack.translatesAutoresizingMaskIntoConstraints = false
        loadingView.addSubview(stack)
        NSLayoutConstraint.activate([
            stack.centerXAnchor.constraint(equalTo: loadingView.centerXAnchor),
            stack.centerYAnchor.constraint(equalTo: loadingView.centerYAnchor),
            stack.widthAnchor.constraint(lessThanOrEqualToConstant: 720),
        ])
        addSubview(loadingView)
    }

    private func buildMessage() {
        messageView.wantsLayer = true
        messageView.layer?.backgroundColor = NSColor.black.cgColor
        messageView.autoresizingMask = [.width, .height]
        messageView.isHidden = true
        messageTitle.font = .systemFont(ofSize: 24, weight: .semibold)
        messageTitle.textColor = NSColor(white: 1, alpha: 0.95)
        messageTitle.alignment = .center
        messageDetail.font = .systemFont(ofSize: 15)
        messageDetail.textColor = NSColor(white: 1, alpha: 0.6)
        messageDetail.alignment = .center
        let openBtn = button("Abrir no YouTube", #selector(openInYouTube))
        let closeBtn = button("Fechar", #selector(closeTapped))
        let row = NSStackView(views: [openBtn, closeBtn])
        row.orientation = .horizontal
        row.spacing = 12
        let stack = NSStackView(views: [messageTitle, messageDetail, row])
        stack.orientation = .vertical
        stack.alignment = .centerX
        stack.spacing = 14
        stack.setCustomSpacing(26, after: messageDetail)
        stack.translatesAutoresizingMaskIntoConstraints = false
        messageView.addSubview(stack)
        NSLayoutConstraint.activate([
            stack.centerXAnchor.constraint(equalTo: messageView.centerXAnchor),
            stack.centerYAnchor.constraint(equalTo: messageView.centerYAnchor),
        ])
        addSubview(messageView)
    }

    private func buildBars() {
        // cima: sombra, título e botões (por baixo dos semáforos da janela, que ficam à esquerda)
        let topH: CGFloat = 56
        topBar.wantsLayer = true
        topBar.autoresizingMask = [.width, .minYMargin]
        let shade = TrailerGradientView(top: true)
        shade.frame = NSRect(x: 0, y: 0, width: 100, height: topH)
        shade.autoresizingMask = [.width, .height]
        topBar.addSubview(shade)
        let fs = button("Ecrã inteiro", #selector(fullScreenTapped))
        fs.controlSize = .regular
        let close = button("Fechar", #selector(closeTapped))
        close.controlSize = .regular
        close.toolTip = Textos.t("Fechar o trailer (Esc)")
        fs.toolTip = Textos.t("Ecrã inteiro (F)")
        close.sizeToFit(); fs.sizeToFit()
        close.autoresizingMask = [.minXMargin]
        fs.autoresizingMask = [.minXMargin]
        topBar.addSubview(fs)
        topBar.addSubview(close)
        topBarButtons = (fs, close)
        addSubview(topBar)

        // baixo: sombra, estado, título, tempo e linha de progresso vermelha (aparece uns instantes e some em 3 s)
        bottomBar.wantsLayer = true
        bottomBar.autoresizingMask = [.width, .maxYMargin]
        let shade2 = TrailerGradientView(top: false)
        shade2.autoresizingMask = [.width, .height]
        bottomBar.addSubview(shade2)
        bottomShade = shade2
        stateLabel.font = .systemFont(ofSize: 20, weight: .bold)
        stateLabel.textColor = .white
        stateLabel.backgroundColor = .clear
        bottomBar.addSubview(stateLabel)
        titleLabel.stringValue = titleText.isEmpty ? Textos.t("Trailer") : titleText + "  ·  " + Textos.t("Trailer")
        titleLabel.font = .systemFont(ofSize: 18, weight: .semibold)
        titleLabel.textColor = .white
        titleLabel.lineBreakMode = .byTruncatingTail
        titleLabel.backgroundColor = .clear
        bottomBar.addSubview(titleLabel)
        timeLabel.font = .monospacedDigitSystemFont(ofSize: 14, weight: .regular)
        timeLabel.textColor = NSColor(white: 1, alpha: 0.65)
        timeLabel.alignment = .right
        timeLabel.backgroundColor = .clear
        bottomBar.addSubview(timeLabel)
        track.wantsLayer = true
        track.layer?.backgroundColor = NSColor(white: 1, alpha: 0.25).cgColor
        track.layer?.cornerRadius = 2.5
        track.autoresizingMask = [.width]
        fill.wantsLayer = true
        fill.layer?.backgroundColor = NSColor(srgbRed: 0.898, green: 0.035, blue: 0.078, alpha: 1).cgColor   // vermelho da app (#E50914)
        fill.layer?.cornerRadius = 2.5
        track.addSubview(fill)
        bottomBar.addSubview(track)
        bottomBar.alphaValue = 0
        bottomBar.isHidden = true
        addSubview(bottomBar)
    }

    private let titleLabel = NSTextField(labelWithString: "")
    private var topBarButtons: (NSButton, NSButton)?
    private var bottomShade: NSView?

    override func layout() { super.layout(); layoutAll() }
    override func resizeSubviews(withOldSize oldSize: NSSize) { super.resizeSubviews(withOldSize: oldSize); layoutAll() }

    private func layoutAll() {
        let w = bounds.width, h = bounds.height
        loadingView.frame = bounds
        messageView.frame = bounds
        let topH: CGFloat = 56
        topBar.frame = NSRect(x: 0, y: h - topH, width: w, height: topH)
        if let btns = topBarButtons {
            let fs = btns.0, close = btns.1
            let y = (topH - close.frame.height) / 2
            close.frame.origin = NSPoint(x: w - 24 - close.frame.width, y: y)
            fs.frame.origin = NSPoint(x: close.frame.minX - 10 - fs.frame.width, y: y)
        }
        let bh: CGFloat = 96, pad: CGFloat = 56
        bottomBar.frame = NSRect(x: 0, y: 0, width: w, height: bh)
        bottomShade?.frame = bottomBar.bounds
        stateLabel.frame = NSRect(x: pad, y: 46, width: 32, height: 26)
        timeLabel.sizeToFit()
        let tw = max(timeLabel.frame.width, 120)
        timeLabel.frame = NSRect(x: w - pad - tw, y: 48, width: tw, height: 20)
        titleLabel.frame = NSRect(x: pad + 36, y: 46, width: max(60, w - pad * 2 - 36 - tw - 12), height: 26)
        track.frame = NSRect(x: pad, y: 28, width: max(0, w - pad * 2), height: 5)
        updateBar()
    }

    // ---------- abrir e fechar ----------

    /// põe a sobreposição por cima de tudo na janela e só depois (a seguir ao primeiro quadro) cria o WKWebView
    func present(in host: NSView) {
        frame = host.bounds
        autoresizingMask = [.width, .height]
        alphaValue = 0
        host.addSubview(self)
        layoutAll()
        previousResponder = window?.firstResponder
        window?.makeFirstResponder(self)
        NSAnimationContext.runAnimationGroup { ctx in
            ctx.duration = 0.18
            self.animator().alphaValue = 1
        }
        TrailerLog.write("aberto id=\(ytId) base=\(base)")
        DispatchQueue.main.async { [weak self] in
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.05) { self?.startWeb() }
        }
    }

    /// fecha: para o áudio, liberta o WKWebView e devolve a janela ao site
    func close() {
        guard !closed else { return }
        closed = true
        startWork?.cancel(); hideWork?.cancel()
        releaseWeb()
        if enteredFullScreen { enteredFullScreen = false; onToggleFullScreen?() }
        if let r = previousResponder, let win = window, r !== self { win.makeFirstResponder(r) } else { window?.makeFirstResponder(nil) }
        previousResponder = nil
        onClosed?()
        NSAnimationContext.runAnimationGroup({ ctx in
            ctx.duration = 0.15
            self.animator().alphaValue = 0
        }, completionHandler: { [weak self] in self?.removeFromSuperview() })
        TrailerLog.write("fechado")
    }

    private func releaseWeb() {
        guard let w = web else { return }
        web = nil
        w.navigationDelegate = nil
        w.uiDelegate = nil
        w.evaluateJavaScript("try{P.stopVideo()}catch(e){}", completionHandler: nil)
        w.stopLoading()
        w.configuration.userContentController.removeScriptMessageHandler(forName: "gft")
        w.loadHTMLString("<html></html>", baseURL: nil)   // a página do player deixa de existir já: o áudio para
        w.removeFromSuperview()
        TrailerLog.write("webview libertado")
    }

    @objc private func closeTapped() { close() }
    @objc private func fullScreenTapped() { toggleFullScreen() }

    private func toggleFullScreen() {
        guard let win = window else { return }
        enteredFullScreen = !win.styleMask.contains(.fullScreen)   // só sai do ecrã inteiro ao fechar se foi o trailer a pô-lo
        onToggleFullScreen?()
    }

    @objc private func openInYouTube() {
        // o único caminho do trailer para o navegador: o botão explícito da mensagem
        if let u = TrailerLogic.youtubeURL(ytId) { ExternalOpen.open(u, why: "botao-abrir-no-youtube") }
        close()
    }

    // ---------- WebView ----------

    private func startWeb() {
        guard !closed, web == nil else { return }
        let cfg = WKWebViewConfiguration()
        cfg.websiteDataStore = .nonPersistent()                    // nada de cookies nem conta Google guardados
        cfg.mediaTypesRequiringUserActionForPlayback = []
        cfg.applicationNameForUserAgent = "Version/17.0 Safari/605.1.15"
        cfg.preferences.javaScriptCanOpenWindowsAutomatically = false
        let ucc = WKUserContentController()
        ucc.add(proxy, name: "gft")
        cfg.userContentController = ucc
        let w = TrailerWebView(frame: bounds, configuration: cfg)
        w.autoresizingMask = [.width, .height]
        w.navigationDelegate = self
        w.uiDelegate = self
        w.setValue(false, forKey: "drawsBackground")
        addSubview(w, positioned: .below, relativeTo: loadingView)   // por baixo do ecrã de carregamento (opaco) até o vídeo tocar
        web = w
        let html = TrailerLogic.page(id: ytId, base: base, api: api)
        w.loadHTMLString(html, baseURL: URL(string: base))
        schedule(TrailerLogic.startTimeout)
        TrailerLog.write("webview criado, a carregar o player api=\(api)")
    }

    private func schedule(_ seconds: TimeInterval) {
        startWork?.cancel()
        let item = DispatchWorkItem { [weak self] in
            guard let s = self, !s.started else { return }
            s.fail("timeout")
        }
        startWork = item
        DispatchQueue.main.asyncAfter(deadline: .now() + seconds, execute: item)
    }

    /// o que o JavaScript do player conta (mensagens "gft": ready, state, error, time)
    fileprivate func handle(_ body: Any) {
        guard !closed, let d = body as? [String: Any], let t = d["t"] as? String else { return }
        let a = (d["a"] as? NSNumber)?.doubleValue ?? 0
        let b = (d["b"] as? NSNumber)?.doubleValue ?? 0
        switch t {
        case "log": TrailerLog.write("mensagem do player: " + ((d["a"] as? String) ?? ""))   // só para diagnóstico nos testes (TrailerLog não escreve fora deles)
        case "ready": ready = true; TrailerLog.write("player pronto")
        case "state": onState(Int(a))
        case "error": TrailerLog.write("erro do player codigo=\(Int(a))"); fail("yt\(Int(a))")
        case "time": onTime(a.isFinite ? a : 0, b.isFinite ? b : 0)
        default: break
        }
    }

    private func onState(_ s: Int) {
        guard !failed else { return }
        TrailerLog.write("state=\(s) t=\(String(format: "%.1f", cur))")
        switch s {
        case 3:
            if !started && !extended {
                extended = true
                schedule(TrailerLogic.startTimeoutBuffering - TrailerLogic.startTimeout)
            }
        case 1:
            let wasPaused = paused
            paused = false
            if !started {
                started = true
                startWork?.cancel()
                NSAnimationContext.runAnimationGroup({ ctx in
                    ctx.duration = 0.22
                    self.loadingView.animator().alphaValue = 0
                }, completionHandler: { [weak self] in self?.loadingView.isHidden = true })
                showBar()
            } else if wasPaused { showBar() }
        case 2:
            paused = true
            showBar(keep: true)
        case 0:
            close()   // acabou o trailer: volta à ficha
            return
        default: break
        }
        updateBar()
    }

    private func onTime(_ c: Double, _ d: Double) {
        cur = c; dur = d
        let now = ProcessInfo.processInfo.systemUptime
        if started && !paused && now - lastLog >= 2 { lastLog = now; TrailerLog.write(String(format: "time=%.1f dur=%.0f state=PLAYING", c, d)) }
        if !bottomBar.isHidden { updateBar() }
    }

    /// o vídeo não pode ser embebido (150/152/153, 100, 101...), não começou a tempo ou o processo da página caiu: mensagem dentro da app, nunca o navegador
    private func fail(_ why: String) {
        guard !closed, !failed else { return }
        failed = true
        startWork?.cancel(); hideWork?.cancel()
        TrailerLog.write("falhou: \(why) -> mensagem dentro da app (sem navegador)")
        releaseWeb()                      // o áudio para e o WebView é libertado
        loadingView.isHidden = true
        bottomBar.isHidden = true
        topBar.isHidden = true            // a mensagem tem os seus próprios botões (Abrir no YouTube, Fechar)
        messageView.isHidden = false
        messageView.alphaValue = 0
        NSAnimationContext.runAnimationGroup { ctx in
            ctx.duration = 0.2
            self.messageView.animator().alphaValue = 1
        }
    }

    // ---------- navegação do WebView: nunca sai da página do player ----------

    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        guard let url = action.request.url, let scheme = url.scheme?.lowercased() else { decisionHandler(.cancel); return }
        if action.targetFrame?.isMainFrame == false {
            // o iframe do YouTube (e o que ele precisar por dentro)
            decisionHandler(scheme == "http" || scheme == "https" || scheme == "about" || scheme == "blob" || scheme == "data" ? .allow : .cancel); return
        }
        // página principal: só a nossa, uma vez; qualquer outra navegação ou janela nova é cancelada (nunca abre o navegador)
        if !pageRequested && action.targetFrame != nil { pageRequested = true; decisionHandler(.allow); return }
        TrailerLog.write("navegacao bloqueada \(url.host ?? scheme)")
        decisionHandler(.cancel)
    }

    func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration, for navigationAction: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
        TrailerLog.write("janela nova bloqueada")
        return nil
    }

    /// navegação cancelada de propósito (a nossa política, ou outra página pedida logo a seguir): não é falha de rede
    private func isCancel(_ error: Error) -> Bool {
        let e = error as NSError
        return (e.domain == NSURLErrorDomain && e.code == NSURLErrorCancelled) || (e.domain == "WebKitErrorDomain" && e.code == 102)
    }
    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) { if !isCancel(error) { fail("rede") } }
    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) { if !isCancel(error) { fail("rede") } }
    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) { fail("render-gone") }

    // ---------- barra e teclas ----------

    private func showBar(keep: Bool = false) {
        guard !closed, !failed else { return }
        if bottomBar.isHidden { bottomBar.isHidden = false; bottomBar.alphaValue = 0 }
        updateBar()
        NSAnimationContext.runAnimationGroup { ctx in
            ctx.duration = 0.15
            self.bottomBar.animator().alphaValue = 1
            self.topBar.animator().alphaValue = 1
        }
        hideWork?.cancel()
        if keep || paused { return }   // em pausa a barra fica
        let item = DispatchWorkItem { [weak self] in
            guard let s = self, !s.paused, !s.failed else { return }
            NSAnimationContext.runAnimationGroup({ ctx in
                ctx.duration = 0.3
                s.bottomBar.animator().alphaValue = 0
                s.topBar.animator().alphaValue = 0
            }, completionHandler: { [weak s] in if let s = s, !s.paused { s.bottomBar.isHidden = true } })
        }
        hideWork = item
        DispatchQueue.main.asyncAfter(deadline: .now() + TrailerLogic.barSeconds, execute: item)
    }

    private func updateBar() {
        guard !bottomBar.isHidden || started else { return }
        timeLabel.stringValue = TrailerLogic.fmt(cur) + " / " + TrailerLogic.fmt(dur)
        stateLabel.stringValue = paused ? "❚❚" : "▶"
        let f = TrailerLogic.progress(cur: cur, dur: dur)
        fill.frame = NSRect(x: 0, y: 0, width: track.bounds.width * CGFloat(f), height: track.bounds.height)
    }

    override func mouseMoved(with event: NSEvent) { if started { showBar() } }

    override func updateTrackingAreas() {
        super.updateTrackingAreas()
        for t in trackingAreas { removeTrackingArea(t) }
        addTrackingArea(NSTrackingArea(rect: .zero, options: [.mouseMoved, .activeInKeyWindow, .inVisibleRect], owner: self, userInfo: nil))
    }

    /// teclas do trailer; devolve true se tratou (a app não a passa ao site). Esc fecha; Espaço pausa; setas ±10 s; F ecrã inteiro
    func handleKey(_ code: UInt16) -> Bool {
        guard !closed else { return false }
        switch TrailerLogic.key(for: code) {
        case .close: close(); return true
        case .toggle: if started { js("gfToggle()"); showBar() }; return true
        case .back: seek(-1); return true
        case .forward: seek(1); return true
        case .fullscreen: toggleFullScreen(); return true
        case .none: return false
        }
    }

    private func seek(_ dir: Double) {
        guard started else { return }
        var t = cur + dir * TrailerLogic.seekSeconds
        if dur > 1 { t = min(t, dur - 1) }
        cur = max(0, t)   // a barra já mostra o destino; o próximo valor do player confirma
        js("gfSeek(\(Int(dir * TrailerLogic.seekSeconds)))")
        showBar()
    }

    private func js(_ code: String) {
        web?.evaluateJavaScript(code, completionHandler: nil)
    }

    // ---------- testes automáticos ----------

    /// só nos testes: carrega no botão "Abrir no YouTube" da mensagem (o único caminho do trailer para o navegador)
    func testPressOpenInYouTube() { if !messageView.isHidden { openInYouTube() } }

    /// estado em JSON para os testes (só com --gf-test-web)
    func statusJSON() -> String {
        let d: [String: Any] = [
            "id": ytId, "started": started, "paused": paused, "failed": failed, "closed": closed, "ready": ready,
            "web": web != nil, "message": !messageView.isHidden, "loading": !loadingView.isHidden,
            "cur": cur, "dur": dur, "externos": ExternalOpen.count, "aberto": true, "janelas": NSApp.windows.filter { $0.isVisible }.count,
            "persistente": web?.configuration.websiteDataStore.isPersistent ?? false,
        ]
        let data = (try? JSONSerialization.data(withJSONObject: d, options: [.sortedKeys])) ?? Data("{}".utf8)
        return String(data: data, encoding: .utf8) ?? "{}"
    }
}
