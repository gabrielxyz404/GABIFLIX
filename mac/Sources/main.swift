// FramePlay para Mac: abre o FramePlay (site) numa janela própria e toca os vídeos no player
// embutido com VLC (PlayerWindow.swift) — como o app Android.
import Cocoa
import CryptoKit
import WebKit
import VLCKit

// teste automático (só no GitHub): --gf-test-url <endereço> carrega o site da branch em vez do site publicado
let TEST_URL: URL? = { let a = CommandLine.arguments; if let i = a.firstIndex(of: "--gf-test-url"), i + 1 < a.count { return URL(string: a[i + 1]) }; return nil }()
let SITE_NOVO = URL(string: "https://gabrielxyz404.github.io/FramePlay/")!
let SITE_ANTIGO = URL(string: "https://gabrielxyz404.github.io/GABIFLIX/")!
/// O site mora no GitHub Pages, que NÃO redireciona quando o repositório muda de nome: testa os dois endereços ao mesmo tempo
/// (o novo tem preferência). A origem é a mesma (gabrielxyz404.github.io), então o login e os dados guardados continuam.
func resolveSite(_ done: @escaping (URL) -> Void) {
    if let t = TEST_URL { done(t); return }
    // testa os dois ao mesmo tempo, mas NÃO espera pelo antigo quando o novo (preferido) já respondeu: um endereço lento
    // não segura mais a abertura do app (antes esperava sempre pelos dois, até 4 s)
    var state: [Bool?] = [nil, nil]
    var finished = false
    let lock = NSLock()
    func settle() { // chamado com o lock tomado
        if finished { return }
        let pick: URL?
        if state[0] == true { pick = SITE_NOVO }
        else if state[0] == false, state[1] == true { pick = SITE_ANTIGO }
        else if state[0] == false, state[1] == false { pick = lastSite ?? SITE_ANTIGO }
        else { pick = nil } // o novo ainda não respondeu: espera
        guard let url = pick else { return }
        finished = true
        DispatchQueue.main.async { done(url) }
    }
    for (i, base) in [SITE_NOVO, SITE_ANTIGO].enumerated() {
        var req = URLRequest(url: base.appendingPathComponent("manifest.json"), timeoutInterval: 4)
        req.httpMethod = "HEAD"
        req.cachePolicy = .reloadIgnoringLocalCacheData
        URLSession.shared.dataTask(with: req) { _, resp, _ in
            lock.lock()
            state[i] = (resp as? HTTPURLResponse)?.statusCode == 200
            settle()
            lock.unlock()
        }.resume()
    }
}
/// último endereço que respondeu (guardado entre arranques: o app abre já nele e confirma em segundo plano)
let LAST_SITE_KEY = "fp.lastSite"
var lastSite: URL? = {
    guard let s = UserDefaults.standard.string(forKey: LAST_SITE_KEY) else { return nil }
    return [SITE_NOVO, SITE_ANTIGO].first { $0.absoluteString == s }
}()
let APP_HOST = TEST_URL?.host ?? "gabrielxyz404.github.io"

// versão do app (a mostrada nas Configurações do site, no lugar da versão do motor do site)
let APP_VERSION: String = (Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String) ?? ""

// O site chama window.FramePlayNative.playSession(...) (o mesmo nome usado no Android); GabiFlixNative é o nome antigo, o mesmo objeto.
let BRIDGE_JS = """
(function () {
  if (window.FramePlayNative || window.GabiFlixNative) return;
  window.FramePlayNative = window.GabiFlixNative = {
    playSession: function (url, subs, type, id, start) {
      window.webkit.messageHandlers.frameplay.postMessage({
        url: String(url || ''), subs: String(subs || '[]'), type: String(type || ''),
        id: String(id || ''), start: String(start || '0')
      });
    },
    // como playSession, com os dados do próximo episódio automático e da fonte de reserva (JSON em texto)
    playSessionX: function (url, subs, type, id, start, extra) {
      window.webkit.messageHandlers.frameplay.postMessage({
        url: String(url || ''), subs: String(subs || '[]'), type: String(type || ''),
        id: String(id || ''), start: String(start || '0'), extra: String(extra || '')
      });
    },
    // trailer dentro da app (só no Mac): sobreposição com o player do YouTube, sem abrir o navegador
    playTrailer: function (id, title) {
      window.webkit.messageHandlers.gfmac.postMessage({ cmd: 'trailer', id: String(id || ''), title: String(title || '') });
    },
    // a página mostra «Continuar»: resolve já o link da fonte que esse botão abre
    warm: function (url) { window.webkit.messageHandlers.gfmac.postMessage({ cmd: 'warm', url: String(url || '') }); },
    // o aviso de versão nova desenhado pela página (ui/js/aviso.js); a página nunca passa endereços
    updateCheck: function (lang) { window.webkit.messageHandlers.gfmac.postMessage({ cmd: 'updateCheck', lang: String(lang || 'pt') }); },
    updateStart: function () { window.webkit.messageHandlers.gfmac.postMessage({ cmd: 'updateStart' }); },
    version: function () { return 5; }
  };
})();
"""

final class AppDelegate: NSObject, NSApplicationDelegate, WKScriptMessageHandler, WKNavigationDelegate, WKUIDelegate, NSWindowDelegate {
    var window: NSWindow!
    var web: WKWebView!
    var player: PlayerWindowController?
    var lastOpen = Date.distantPast
    var checkingUpdate = false
    // o aviso da página: quem mostra, o que a própria app leu da publicação e a transferência em curso
    private var webOwnsUpdate = false
    private var nativeAskedBuild = 0
    private var foundAsset: (url: URL, size: Int64, digest: String, body: String)?
    private var webRelease: (zip: URL, build: Int)?
    private var webDownloading = false
    private var webDone: Int64 = 0
    private var webReadyZip: URL?
    private var webInstallTimer: Timer?
    var leftoverTried = false
    var overlay: LoadingOverlay?
    var keyMonitor: Any?
    var trailer: TrailerOverlayView?

    func applicationDidFinishLaunching(_ notification: Notification) {
        NSApp.appearance = NSAppearance(named: .darkAqua)
        buildMenu()

        let config = WKWebViewConfiguration()
        config.websiteDataStore = .default() // guarda o login e as configurações
        config.applicationNameForUserAgent = "Version/17.0 Safari/605.1.15 GabiFlixApp/mac" + (TEST_URL != nil ? " GfSemAbertura" : "")   // a abertura animada não aparece nos testes automáticos
        config.mediaTypesRequiringUserActionForPlayback = []
        let content = WKUserContentController()
        content.addUserScript(WKUserScript(source: BRIDGE_JS, injectionTime: .atDocumentStart, forMainFrameOnly: true))
        content.add(self, name: "frameplay")
        content.add(self, name: "gabiflix") // nome antigo (transição)
        content.add(self, name: "gfmac") // comandos do site (arrastar a janela pelo cabeçalho, tela cheia, trailer)
        // só nos testes automáticos: um script de dados simulados que corre antes do site (--gf-test-inject <ficheiro>)
        if let f = gfTestArg("--gf-test-inject"), let src = try? String(contentsOfFile: f, encoding: .utf8) {
            content.addUserScript(WKUserScript(source: src, injectionTime: .atDocumentStart, forMainFrameOnly: true))
        }
        config.userContentController = content
        // Web Inspector só nos testes automáticos ou quando ligado à mão (defaults write io.github.gabrielxyz404.gabiflix gf-devtools -bool YES)
        let devTools = UserDefaults.standard.bool(forKey: "gf-devtools") || CommandLine.arguments.contains(where: { $0.hasPrefix("--gf-test") })
        if devTools { config.preferences.setValue(true, forKey: "developerExtrasEnabled") }

        web = WKWebView(frame: .zero, configuration: config)
        web.navigationDelegate = self
        web.uiDelegate = self
        // sem o gesto de dois dedos do Safari: deslizar nas filas fazia "voltar atrás" no histórico e mostrava a página anterior por baixo. Voltar é pelo Esc e pelo cubo do topo
        web.allowsBackForwardNavigationGestures = false
        web.setValue(false, forKey: "drawsBackground")

        let screen = NSScreen.main?.visibleFrame ?? NSRect(x: 0, y: 0, width: 1440, height: 900)
        let size = NSSize(width: min(1440, screen.width * 0.9), height: min(920, screen.height * 0.9))
        window = NSWindow(contentRect: NSRect(origin: .zero, size: size),
                          styleMask: [.titled, .closable, .miniaturizable, .resizable, .fullSizeContentView],
                          backing: .buffered, defer: false)
        window.title = "FramePlay"
        window.titlebarAppearsTransparent = true
        window.titleVisibility = .hidden
        if #available(macOS 11.0, *) { window.titlebarSeparatorStyle = .none }
        window.backgroundColor = .black // sem clarão branco enquanto o site abre
        window.collectionBehavior = [.fullScreenPrimary]
        window.minSize = NSSize(width: 860, height: 560) // abaixo disso as 9 barras dos serviços não cabem direito
        window.isReleasedWhenClosed = false

        // o site ocupa a janela toda; por cima fica a tela de abertura (logo + carregando) até o site desenhar
        let container = NSView()
        container.wantsLayer = true
        container.layer?.backgroundColor = NSColor.black.cgColor
        web.frame = container.bounds
        web.autoresizingMask = [.width, .height]
        container.addSubview(web)
        let ov = LoadingOverlay()
        ov.frame = container.bounds
        ov.autoresizingMask = [.width, .height]
        ov.onRetry = { [weak self] in self?.retryLoad() }
        container.addSubview(ov)
        overlay = ov
        window.contentView = container
        window.delegate = self
        window.setFrameAutosaveName("GabiFlixMain")
        if !window.setFrameUsingName("GabiFlixMain") { window.center() }
        window.makeKeyAndOrderFront(nil)
        NSApp.activate(ignoringOtherApps: true)
        DispatchQueue.main.async { [weak self] in self?.placeTrafficLights() }

        loadSite()

        // Esc volta uma tela (como o botão Voltar do site); só na janela do site, nunca no player
        keyMonitor = NSEvent.addLocalMonitorForEvents(matching: .keyDown) { [weak self] e in
            // com o trailer aberto: Esc fecha-o, Espaço pausa, setas ±10 s, F ecrã inteiro (o site por baixo não recebe estas teclas)
            if let self = self, let t = self.trailer, e.window === self.window {
                if e.modifierFlags.intersection([.command, .control, .option]).isEmpty, t.handleKey(e.keyCode) { return nil }
                return e
            }
            guard let self = self, e.keyCode == 53, e.window === self.window, self.player == nil else { return e }
            self.goBackInApp(blurFirst: true)
            return nil
        }

        // procura versão nova alguns segundos depois de abrir (não no teste automático)
        if !CommandLine.arguments.contains("--gf-test-play") && !CommandLine.arguments.contains("--gf-test-web") && !AppDelegate.TEST_UPDATE {
            DispatchQueue.main.asyncAfter(deadline: .now() + 6) { [weak self] in self?.checkForUpdates(silent: true) }
        }

        // teste automático (só no GitHub): --gf-test-play <link do vídeo> <código IMDb>
        let args = CommandLine.arguments
        // teste automático do atualizador (só no GitHub): --gf-test-update <caminho de um .zip>
        if let i = args.firstIndex(of: "--gf-test-update"), i + 1 < args.count {
            let z = URL(fileURLWithPath: args[i + 1])
            AppDelegate.updateLog("versão \(Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "?") a instalar \(z.lastPathComponent)")
            DispatchQueue.main.asyncAfter(deadline: .now() + 3) { [weak self] in self?.testInstall(zip: z) }
        }
        // teste automático da janela do site: --gf-test-web. O script escreve linhas em /tmp/gf-web: "resize L A" ou "js <código>" (resultado em /tmp/gf-web.out)
        if args.contains("--gf-test-web") {
            Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { [weak self] _ in
                guard let self = self, let c = try? String(contentsOfFile: "/tmp/gf-web", encoding: .utf8) else { return }
                try? FileManager.default.removeItem(atPath: "/tmp/gf-web")
                for line in c.split(separator: "\n") {
                    let l = String(line)
                    if l.hasPrefix("resize ") {
                        let n = l.split(separator: " ").compactMap { Int($0) }
                        if n.count == 2 {
                            self.window.setContentSize(NSSize(width: n[0], height: n[1]))
                            self.window.center()
                        }
                    } else if l == "fs" {
                        self.window.toggleFullScreen(nil)
                    } else if l == "esc" {
                        self.goBackInApp(blurFirst: true)
                    } else if l == "trailer" {
                        // estado da sobreposição do trailer (JSON) e quantas vezes a app abriu o navegador
                        let out = (self.trailer?.statusJSON() ?? "{\"aberto\":false,\"externos\":\(ExternalOpen.count)}") + "\n"
                        try? out.write(toFile: "/tmp/gf-web.out", atomically: true, encoding: .utf8)
                    } else if l == "trailer-yt" {
                        // carrega no botão "Abrir no YouTube" da mensagem de erro do trailer (o único caminho do trailer para o navegador)
                        self.trailer?.testPressOpenInYouTube()
                    } else if l.hasPrefix("key ") {
                        // uma tecla a sério pelo caminho do teclado (passa pelo monitor de teclas da app): "key 53" = Esc
                        if let n = UInt16(l.dropFirst(4).trimmingCharacters(in: .whitespaces)),
                           let ev = NSEvent.keyEvent(with: .keyDown, location: .zero, modifierFlags: [], timestamp: ProcessInfo.processInfo.systemUptime,
                                                     windowNumber: self.window.windowNumber, context: nil, characters: "", charactersIgnoringModifiers: "", isARepeat: false, keyCode: n) {
                            NSApp.sendEvent(ev)
                        }
                    } else if l.hasPrefix("hit ") {
                        // qual vista recebe o clique neste ponto (x, y a partir do topo da janela)? usado para conferir os botões do cabeçalho
                        let n = l.split(separator: " ").compactMap { Double($0) }
                        if n.count == 2, let frameView = self.window.contentView?.superview {
                            let p = NSPoint(x: n[0], y: Double(self.window.frame.height) - n[1])
                            let v = frameView.hitTest(frameView.convert(p, from: nil))
                            let out = "hit \(n[0]),\(n[1]) -> \(v.map { NSStringFromClass(type(of: $0)) } ?? "nil")\n"
                            if let h = try? FileHandle(forWritingTo: URL(fileURLWithPath: "/tmp/gf-web.out")) { h.seekToEndOfFile(); h.write(out.data(using: .utf8)!); h.closeFile() }
                            else { try? out.write(toFile: "/tmp/gf-web.out", atomically: true, encoding: .utf8) }
                        }
                    } else if l.hasPrefix("js ") {
                        self.web.evaluateJavaScript(String(l.dropFirst(3))) { r, e in
                            let out = "\(r ?? "nil") \(e?.localizedDescription ?? "")\n"
                            try? out.write(toFile: "/tmp/gf-web.out", atomically: true, encoding: .utf8)
                        }
                    }
                }
            }
        }
        if let i = args.firstIndex(of: "--gf-test-play"), i + 2 < args.count, let u = URL(string: args[i + 1]) {
            let id = args[i + 2]
            PlayerWindowController.testLog = true
            if ProcessInfo.processInfo.environment["FP_TEST_WARM"] == "1" { LinkCache.warm(u) }   // como a página de um título com «Continuar»
            VLCLibrary.shared().debugLogging = true
            VLCLibrary.shared().debugLoggingLevel = 3
            // --gf-test-sub <link de uma legenda SRT>: legenda do "site" (sem busca no addon quando o código IMDb é "-")
            var subs: [URL] = []
            // pode repetir: várias legendas PT candidatas (prova do motor automático)
            for (k, a) in args.enumerated() where a == "--gf-test-sub" && k + 1 < args.count { if let su = URL(string: args[k + 1]) { subs.append(su) } }
            // --gf-test-ep <código do vídeo> <addons "nome|endereço,nome|endereço"> <base das fichas> <arquivo da fonte atual> [duração mínima ms]: abre como série, com o
            // próximo episódio automático e a fonte de reserva ligados (só nos testes)
            if let e = args.firstIndex(of: "--gf-test-ep"), e + 4 < args.count {
                let vid = args[e + 1]
                var x = FlowExtras(json: nil, url: u.absoluteString)
                for part in args[e + 2].split(separator: ",") {
                    let kv = part.split(separator: "|", maxSplits: 1).map(String.init)
                    if kv.count == 2 { x.bases.append((kv[0], kv[1])) }
                }
                x.metaBase = args[e + 3]
                x.src.addon = x.bases.first?.name ?? ""
                x.src.filename = args[e + 4]
                x.src.size = 1_073_741_824
                if e + 5 < args.count, let m = Int64(args[e + 5]) { x.minLenMs = m }
                DispatchQueue.main.asyncAfter(deadline: .now() + 6) {
                    self.openPlayer(url: u, subs: subs, type: "series", id: vid, start: 0, title: "Teste  ·  T1 E1", extra: x)
                    Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { [weak self] _ in
                        guard let p = self?.player, let c = try? String(contentsOfFile: "/tmp/gf-cmd", encoding: .utf8) else { return }
                        try? FileManager.default.removeItem(atPath: "/tmp/gf-cmd")
                        for line in c.split(separator: "\n") { p.testCommand(String(line)) }
                    }
                }
                return
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + 6) {
                let p = id == "-" ? PlayerWindowController(url: u, subtitles: subs, type: "", id: "", startMs: 0, title: "Filme de teste  ·  T1 E3")
                                  : PlayerWindowController(url: u, subtitles: subs, type: "movie", id: id, startMs: 0)
                self.player = p
                p.showWindow(nil)
                // comandos de teste: o script escreve uma linha em /tmp/gf-cmd (scale N | sync | speech | delay MS | close)
                Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { [weak p] _ in
                    guard let p = p, let c = try? String(contentsOfFile: "/tmp/gf-cmd", encoding: .utf8) else { return }
                    try? FileManager.default.removeItem(atPath: "/tmp/gf-cmd")
                    for line in c.split(separator: "\n") { p.testCommand(String(line)) }
                }
            }
        }
    }

    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool { true }

    func applicationWillTerminate(_ notification: Notification) {
        player?.close() // entrega o progresso antes de sair
        PowerGuard.shared.release() // nunca deixa o Mac acordado depois de sair
    }

    // ---------- menu (Copiar/Colar no login, Navegar, Atualizar, Tela cheia, Sair) ----------
    func buildMenu() {
        let main = NSMenu()

        let appItem = NSMenuItem()
        let appMenu = NSMenu()
        appMenu.addItem(withTitle: Textos.t("Sobre o FramePlay"), action: #selector(AppDelegate.showAbout), keyEquivalent: "")
        appMenu.addItem(withTitle: Textos.t("Procurar atualizações…"), action: #selector(checkUpdatesMenu), keyEquivalent: "")
        appMenu.addItem(.separator())
        appMenu.addItem(menuItem("Definições…", #selector(goSettings), ","))
        appMenu.addItem(.separator())
        appMenu.addItem(withTitle: Textos.t("Ocultar FramePlay"), action: #selector(NSApplication.hide(_:)), keyEquivalent: "h")
        let hideOthers = NSMenuItem(title: Textos.t("Ocultar Outros"), action: #selector(NSApplication.hideOtherApplications(_:)), keyEquivalent: "h")
        hideOthers.keyEquivalentModifierMask = [.command, .option]
        appMenu.addItem(hideOthers)
        appMenu.addItem(withTitle: Textos.t("Mostrar Tudo"), action: #selector(NSApplication.unhideAllApplications(_:)), keyEquivalent: "")
        appMenu.addItem(.separator())
        appMenu.addItem(withTitle: Textos.t("Sair do FramePlay"), action: #selector(NSApplication.terminate(_:)), keyEquivalent: "q")
        appItem.submenu = appMenu
        main.addItem(appItem)

        let editItem = NSMenuItem()
        let edit = NSMenu(title: Textos.t("Editar"))
        edit.addItem(withTitle: Textos.t("Desfazer"), action: Selector(("undo:")), keyEquivalent: "z")
        edit.addItem(withTitle: Textos.t("Refazer"), action: Selector(("redo:")), keyEquivalent: "Z")
        edit.addItem(.separator())
        edit.addItem(withTitle: Textos.t("Recortar"), action: #selector(NSText.cut(_:)), keyEquivalent: "x")
        edit.addItem(withTitle: Textos.t("Copiar"), action: #selector(NSText.copy(_:)), keyEquivalent: "c")
        edit.addItem(withTitle: Textos.t("Colar"), action: #selector(NSText.paste(_:)), keyEquivalent: "v")
        edit.addItem(withTitle: Textos.t("Selecionar Tudo"), action: #selector(NSText.selectAll(_:)), keyEquivalent: "a")
        editItem.submenu = edit
        main.addItem(editItem)

        // Navegar: as telas do site e voltar/avançar
        let navItem = NSMenuItem()
        let nav = NSMenu(title: Textos.t("Navegar"))
        nav.addItem(menuItem("Início", #selector(goHome), "1"))
        nav.addItem(menuItem("Mais Tarde", #selector(goLibrary), "2"))
        nav.addItem(menuItem("Addons", #selector(goAddons), "4"))
        nav.addItem(.separator())
        nav.addItem(menuItem("Pesquisar", #selector(goSearch), "f"))
        nav.addItem(.separator())
        nav.addItem(menuItem("Voltar", #selector(goBack), "["))
        nav.addItem(menuItem("Avançar", #selector(goForward), "]"))
        navItem.submenu = nav
        main.addItem(navItem)

        let viewItem = NSMenuItem()
        let view = NSMenu(title: Textos.t("Visualizar"))
        view.addItem(menuItem("Atualizar", #selector(reloadSite), "r"))
        view.addItem(.separator())
        let fs = NSMenuItem(title: Textos.t("Ecrã Inteiro"), action: #selector(NSWindow.toggleFullScreen(_:)), keyEquivalent: "f")
        fs.keyEquivalentModifierMask = [.command, .control]
        view.addItem(fs)
        viewItem.submenu = view
        main.addItem(viewItem)

        let winItem = NSMenuItem()
        let win = NSMenu(title: Textos.t("Janela"))
        win.addItem(withTitle: Textos.t("Minimizar"), action: #selector(NSWindow.performMiniaturize(_:)), keyEquivalent: "m")
        win.addItem(withTitle: Textos.t("Ampliar"), action: #selector(NSWindow.performZoom(_:)), keyEquivalent: "")
        win.addItem(withTitle: Textos.t("Fechar"), action: #selector(NSWindow.performClose(_:)), keyEquivalent: "w")
        win.addItem(.separator())
        win.addItem(withTitle: Textos.t("Trazer Tudo para a Frente"), action: #selector(NSApplication.arrangeInFront(_:)), keyEquivalent: "")
        winItem.submenu = win
        main.addItem(winItem)
        NSApp.windowsMenu = win

        let helpItem = NSMenuItem()
        let help = NSMenu(title: Textos.t("Ajuda"))
        help.addItem(menuItem("Atalhos do teclado", #selector(showShortcuts), ""))
        helpItem.submenu = help
        main.addItem(helpItem)
        NSApp.helpMenu = help

        NSApp.mainMenu = main
    }

    private func menuItem(_ title: String, _ action: Selector, _ key: String) -> NSMenuItem {
        let it = NSMenuItem(title: Textos.t(title), action: action, keyEquivalent: key)
        it.target = self
        return it
    }

    /** vai para uma tela do site (o site usa o endereço depois do # como rota) */
    private func goRoute(_ hash: String) {
        if player != nil { return } // com o player aberto os atalhos do site não valem
        trailer?.close()
        web.evaluateJavaScript("location.hash = '\(hash)'; true")
        window.makeKeyAndOrderFront(nil)
    }
    @objc func goHome() { goRoute("#/") }
    @objc func goLibrary() { goRoute("#/library") }
    @objc func goAddons() { goRoute("#/addons") }
    @objc func goSettings() { openSettingsWindow() }

    // ---------- Definições numa janela própria (⌘,) ----------
    var settingsWin: NSWindow?
    var settingsWeb: WKWebView?

    /** abre (ou traz para a frente) a janela das Definições: um segundo WKWebView com o mesmo armazenamento (WKWebsiteDataStore) que a janela principal, para a conta e as preferências ficarem as mesmas; ⌘W fecha-a.
        Sem endereço do site ainda conhecido, cai para as Definições dentro da janela principal. */
    func openSettingsWindow() {
        if player != nil { return }
        if let w = settingsWin { w.makeKeyAndOrderFront(nil); NSApp.activate(ignoringOtherApps: true); return }
        guard let site = lastSite, var comps = URLComponents(url: uiURL(site), resolvingAgainstBaseURL: false) else { goRoute("#/settings"); return }
        comps.fragment = "/settings"
        guard let url = comps.url else { goRoute("#/settings"); return }
        let cfg = WKWebViewConfiguration()
        cfg.websiteDataStore = web.configuration.websiteDataStore // o mesmo armazenamento: login e preferências partilhados
        cfg.applicationNameForUserAgent = web.configuration.applicationNameForUserAgent
        let uc = WKUserContentController()
        uc.addUserScript(WKUserScript(source: BRIDGE_JS, injectionTime: .atDocumentStart, forMainFrameOnly: true))
        uc.addUserScript(WKUserScript(source: "document.documentElement.setAttribute('data-fp-win','settings');", injectionTime: .atDocumentStart, forMainFrameOnly: true)) // o site esconde a navegação (menu, voltar)
        uc.add(self, name: "frameplay")
        uc.add(self, name: "gabiflix") // nome antigo (transição)
        uc.add(self, name: "gfmac")
        cfg.userContentController = uc
        let wv = WKWebView(frame: .zero, configuration: cfg)
        wv.uiDelegate = self
        wv.allowsBackForwardNavigationGestures = false
        wv.setValue(false, forKey: "drawsBackground")
        let w = NSWindow(contentRect: NSRect(x: 0, y: 0, width: 780, height: 680),
                         styleMask: [.titled, .closable, .miniaturizable, .resizable, .fullSizeContentView],
                         backing: .buffered, defer: false)
        w.title = Textos.t("Definições")
        w.titlebarAppearsTransparent = true
        w.titleVisibility = .hidden
        if #available(macOS 11.0, *) { w.titlebarSeparatorStyle = .none }
        w.backgroundColor = NSColor(red: 11.0 / 255, green: 11.0 / 255, blue: 15.0 / 255, alpha: 1)
        w.minSize = NSSize(width: 560, height: 420)
        w.isReleasedWhenClosed = false
        w.collectionBehavior = [.fullScreenNone]
        wv.frame = NSRect(origin: .zero, size: w.contentRect(forFrameRect: w.frame).size)
        wv.autoresizingMask = [.width, .height]
        w.contentView = wv
        w.delegate = self
        w.setFrameAutosaveName("GabiFlixSettings")
        if !w.setFrameUsingName("GabiFlixSettings") { w.center() }
        settingsWin = w
        settingsWeb = wv
        wv.load(URLRequest(url: url))
        w.makeKeyAndOrderFront(nil)
        NSApp.activate(ignoringOtherApps: true)
        DispatchQueue.main.async { Chrome.positionTrafficLights(w, centerY: 26, leading: 20) }
    }
    @objc func goSearch() {
        goRoute("#/search")
        // põe o cursor no campo de busca assim que a tela abre
        let js = "(function f(n){var i=document.querySelector('[class*=\"search-input\"] input, input[type=\"text\"]');if(i){i.focus();return true;}if(n<15)setTimeout(function(){f(n+1)},150);return false;})(0)"
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) { [weak self] in self?.web.evaluateJavaScript(js) }
    }

    @objc func reloadSite() {
        trailer?.close()
        // mesmo efeito do "Atualizar" do menu do site: busca a versão nova
        web.evaluateJavaScript("window.gfUpdateApp ? (window.gfUpdateApp(), true) : false") { result, _ in
            if (result as? Bool) != true { self.web.reloadFromOrigin() }
        }
    }

    /** volta uma tela como o botão Voltar do site (fecha janelas abertas, serviço -> início, título -> anterior) */
    func goBackInApp(blurFirst: Bool) {
        let blur = blurFirst ? "var a=document.activeElement;if(a&&(a.tagName==='INPUT'||a.tagName==='TEXTAREA')){a.blur();return true;}" : ""
        web.evaluateJavaScript("(function(){" + blur + "return window.gfBack ? window.gfBack() : false;})()")
    }

    @objc func goBack() { if let t = trailer { t.close(); return }; if player == nil { goBackInApp(blurFirst: false) } }
    @objc func goForward() { if trailer == nil && player == nil && web.canGoForward { web.goForward() } }

    @objc func showShortcuts() {
        let a = NSAlert()
        a.messageText = Textos.t("Atalhos do FramePlay")
        a.informativeText = Textos.t("""
        No site
        ⌘1  Início     ⌘2  Mais Tarde     ⌘4  Addons
        ⌘F  Pesquisar     ⌘,  Definições
        Esc ou ⌘[  Voltar     ⌘]  Avançar     ⌘R  Atualizar

        No player
        Espaço  Pausar/continuar     ←  →  10 s para trás/frente
        ↑  ↓  Volume     M  Silenciar     F  Ecrã inteiro
        S  Legendas     A  Áudio     L  Sincronizar legenda
        Esc  Fechar o painel ou sair do ecrã inteiro/do player
        """)
        a.addButton(withTitle: "OK")
        a.runModal()
    }

    // ---------- ponte do site ----------
    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
        // só a página do próprio site (frame principal) fala com o app; um iframe (anúncio, embed) não pode abrir o player nem mandar comandos
        guard message.frameInfo.isMainFrame else { return }
        if message.name == "gfmac" { handleMacCommand(message.body, from: message.webView?.window); return }
        guard message.name == "frameplay" || message.name == "gabiflix", let body = message.body as? [String: Any],
              let link = body["url"] as? String, link.hasPrefix("http://") || link.hasPrefix("https://"),
              let url = URL(string: link) else { return }
        if Date().timeIntervalSince(lastOpen) < 3 { return } // cliques repetidos
        lastOpen = Date()
        let type = body["type"] as? String ?? ""
        let id = body["id"] as? String ?? ""
        let start = Int64(body["start"] as? String ?? "0") ?? 0
        var subs: [URL] = []
        if let s = body["subs"] as? String, let data = s.data(using: .utf8),
           let arr = try? JSONSerialization.jsonObject(with: data) as? [String] {
            subs = arr.compactMap { URL(string: $0) }.filter { $0.scheme == "http" || $0.scheme == "https" }
        }
        player?.close()
        trailer?.close()
        let extra = FlowExtras(json: body["extra"] as? String, url: link)
        if Textos.usar(extra.uiLang) { buildMenu() }   // antes de se desenhar o leitor
        // o título que está na tela do site (a página do filme/série) vai para o topo do player
        let js = "(function(){var t=document.querySelector('.gf-d-title');return t?String(t.textContent||'').trim():'';})()"
        web.evaluateJavaScript(js) { [weak self] result, _ in
            guard let self = self else { return }
            let title = !extra.title.isEmpty ? extra.title : AppDelegate.playerTitle(site: (result as? String) ?? "", id: id, link: url)
            self.openPlayer(url: url, subs: subs, type: type, id: id, start: start, title: title, extra: extra)
        }
    }

    /** abre a janela do player (e liga o progresso e o "passar para outro vídeo" ao site) */
    func openPlayer(url: URL, subs: [URL], type: String, id: String, start: Int64, title: String, extra: FlowExtras) {
        let link = url.absoluteString
        let p = PlayerWindowController(url: url, subtitles: subs, type: type, id: id, startMs: start, title: title, flow: extra)
        p.onNot4k = { [weak self] key, h in self?.sendNot4kToSite(key: key, height: h) }
        p.onProgress = { [weak p] time, length in AppDelegate.saveLast(time: time, length: length, ended: false, url: link, videoId: id, credits: p?.knownCredits ?? 0) }
        p.onFinish = { [weak self, weak p] time, length, ended in self?.deliverProgress(time: time, length: length, ended: ended, url: link, videoId: id, credits: p?.knownCredits ?? 0) }
        p.onAdvance = { [weak self, weak p] req, time, length, ended in
            guard let self = self, let p = p else { return }
            self.advance(from: p, req: req, time: time, length: length, ended: ended, oldUrl: link, oldId: id, type: type, subs: subs)
        }
        player = p
        p.showWindow(nil)
        p.window?.makeKeyAndOrderFront(nil)
        watchPlaying(p, extra: extra)
    }

    // ---------- «em uso»: o site diz à conta o que este Mac está a ver (ui/js/emuso.js); aqui só se avisa que o leitor abriu, continua aberto ou fechou ----------
    private var playingSrc: (name: String, title: String)?
    private var playingTimer: Timer?

    private func watchPlaying(_ p: PlayerWindowController, extra: FlowExtras) {
        playingSrc = (extra.src.name, extra.src.title)
        tellPlaying(true)
        if playingTimer == nil {
            playingTimer = Timer.scheduledTimer(withTimeInterval: 10, repeats: true) { [weak self] _ in
                if self?.playingSrc != nil { self?.tellPlaying(true) }
            }
        }
        var token: NSObjectProtocol?
        token = NotificationCenter.default.addObserver(forName: NSWindow.willCloseNotification, object: p.window, queue: nil) { [weak self, weak p] _ in
            if let t = token { NotificationCenter.default.removeObserver(t); token = nil }
            guard let self = self, let closed = p, self.player === closed else { return }
            self.playingSrc = nil
            self.tellPlaying(false)
        }
    }

    private func tellPlaying(_ open: Bool) {
        let v = [playingSrc?.name ?? "", playingSrc?.title ?? ""]
        let q = (try? String(data: JSONSerialization.data(withJSONObject: v), encoding: .utf8)) ?? "[\"\",\"\"]"
        web.evaluateJavaScript("(function(){var a=\(q);if(window.gfPlayerState){window.gfPlayerState(\(open ? "true" : "false"),a[0],a[1]);}})()", completionHandler: nil)
    }

    /** o player quer outro vídeo: o próximo episódio, outra fonte da mesma qualidade, ou a janela de fontes do episódio seguinte */
    private func advance(from p: PlayerWindowController, req: FlowRequest, time: Int64, length: Int64, ended: Bool, oldUrl: String, oldId: String, type: String, subs: [URL]) {
        var x = FlowExtras()
        x.bases = p.flowBases
        x.metaBase = p.flowMetaBase
        x.subBases = p.flowSubBases; x.traducao = p.flowTraducao   // os addons de legendas da conta e a definição da tradução valem também no vídeo seguinte
        let pf = p.flowProfile   // o episódio seguinte e a troca de fonte continuam no mesmo perfil
        x.profileId = pf.id; x.subLang = pf.sub; x.audioLang = pf.audio
        switch req {
        case .next(let nid, _, let season, let episode, let src):
            // o episódio que acabou vai ao site (Continuar a ver passa para o seguinte) e o seguinte abre com a fonte "igual"
            if time > 0 { sendToSite(time: time, length: length, ended: true, url: oldUrl, videoId: oldId) }
            x.src = src
            x.title = AppDelegate.retitle(p.flowTitle, season: season, episode: episode)
            guard let u = URL(string: src.url) else { return }
            openPlayer(url: u, subs: subs, type: type, id: nid, start: 0, title: x.title, extra: x)
        case .picker(let nid):
            // `ended` vem do leitor: true só no fim do episódio (próximo episódio sem fonte igual); «Escolher outra fonte» a meio não marca como visto
            if time > 0 { sendToSite(time: time, length: length, ended: ended, url: oldUrl, videoId: oldId) }
            player = nil
            window.makeKeyAndOrderFront(nil)
            let q = (try? String(data: JSONSerialization.data(withJSONObject: [nid]), encoding: .utf8)) ?? "[\"\"]"
            web.evaluateJavaScript("(function(){var i=\(q)[0];function go(n){if(window.gfOpenEpisodeSources){window.gfOpenEpisodeSources(i);}else if(n<20){setTimeout(function(){go(n+1)},400);}}go(0);})()", completionHandler: nil)
        case .versionSwap(let src, let pos, let switches, let vSw, let tIds, let tUrls):
            x.src = src
            x.title = p.flowTitle
            x.switches = switches
            x.verSwitches = vSw
            x.triedIds = tIds
            x.triedUrls = tUrls
            x.notice = type == "series" ? "O ficheiro era de outro vídeo: fonte trocada" : "Outra versão do filme: fonte trocada"
            guard let u = URL(string: src.url) else { return }
            openPlayer(url: u, subs: subs, type: type, id: oldId, start: pos, title: x.title, extra: x)
        case .swap(let src, let pos, let switches, let tIds, let tUrls):
            x.src = src
            x.title = p.flowTitle
            x.switches = switches
            x.triedIds = tIds
            x.triedUrls = tUrls
            x.notice = "Fonte trocada ✓"
            guard let u = URL(string: src.url) else { return }
            openPlayer(url: u, subs: subs, type: type, id: oldId, start: pos, title: x.title, extra: x)
        }
    }

    /** "Série  ·  T1 E3" -> "Série  ·  T1 E4" */
    static func retitle(_ title: String, season: Int, episode: Int) -> String {
        let tag = "T\(season) E\(episode)"
        if let r = title.range(of: "T\\d+\\s*E\\d+\\s*$", options: .regularExpression) { return title.replacingCharacters(in: r, with: tag) }
        return title.isEmpty ? tag : title + "  ·  " + tag
    }

    /** "Nome do filme" ou "Nome da série · T1 E3"; sem nome no site, usa o nome do arquivo do link */
    static func playerTitle(site: String, id: String, link: URL) -> String {
        var base = site
        if base.isEmpty {
            var f = (link.lastPathComponent.removingPercentEncoding ?? link.lastPathComponent)
            if let dot = f.lastIndex(of: "."), f.distance(from: dot, to: f.endIndex) <= 5 { f = String(f[f.startIndex..<dot]) }
            base = f.replacingOccurrences(of: ".", with: " ").replacingOccurrences(of: "_", with: " ")
        }
        let parts = id.split(separator: ":")
        if parts.count >= 3, let s = Int(parts[parts.count - 2]), let e = Int(parts[parts.count - 1]) { base += "  ·  T\(s) E\(e)" }
        return base
    }

    /** comandos que o site manda: arrastar a janela pelo cabeçalho, zoom, tela cheia */
    private func handleMacCommand(_ body: Any, from origin: NSWindow? = nil) {
        guard let d = body as? [String: Any], let cmd = d["cmd"] as? String else { return }
        let target: NSWindow = origin ?? window   // a janela de onde veio o comando (a principal ou a das Definições)
        switch cmd {
        case "drag":
            // só enquanto o botão do mouse ainda está apertado (a mensagem chega um instante depois do clique)
            if NSEvent.pressedMouseButtons & 1 != 0, let e = NSApp.currentEvent,
               e.type == .leftMouseDown || e.type == .leftMouseDragged { target.performDrag(with: e) }
        case "zoom":
            // duplo clique na faixa de cima: faz o que o sistema pede para a barra de título (Definições do Sistema > Ambiente de trabalho e Dock: ampliar, minimizar ou nada)
            switch UserDefaults.standard.string(forKey: "AppleActionOnDoubleClick") ?? "Maximize" {
            case "Minimize": target.performMiniaturize(nil)
            case "None": break
            default: target.performZoom(nil)
            }
        case "fullscreen": window.toggleFullScreen(nil)
        case "updateCheck": if origin === window { webUpdateCheck(lang: d["lang"] as? String ?? "pt") }
        case "updateStart": if origin === window { webUpdateStart() }
        case "warm": if let s = d["url"] as? String, s.hasPrefix("http"), let u = URL(string: s) { LinkCache.warm(u) }
        case "trailer":
            // o botão Trailer da ficha: abre o trailer dentro da app (o mesmo comportamento da TV)
            openTrailer(id: d["id"] as? String ?? "", title: d["title"] as? String ?? "")
        default: break
        }
    }

    /** trailer do YouTube dentro da janela da app (sobreposição por cima do site); só cria o WKWebView quando se carrega em Trailer e liberta-o ao fechar */
    func openTrailer(id: String, title: String) {
        guard TrailerLogic.validId(id), trailer == nil, player == nil, let host = window.contentView else { return }
        let t = TrailerOverlayView(ytId: id, title: String(title.prefix(160)))
        t.onClosed = { [weak self, weak t] in if let s = self, s.trailer === t { s.trailer = nil } }
        t.onToggleFullScreen = { [weak self] in self?.window.toggleFullScreen(nil) }
        trailer = t
        t.present(in: host)
    }

    /** devolve ao site onde o vídeo parou (o site guarda em Continuar a ver) */
    func deliverProgress(time: Int64, length: Int64, ended: Bool, url: String, videoId: String = "", credits: Int64 = 0) {
        player = nil
        window.makeKeyAndOrderFront(nil) // também quando fechou sem tocar nada (tempo 0): a janela do site tem de voltar à frente
        guard time > 0 else { return }
        // guarda antes de entregar: se o app fechar antes do site receber, entrega na próxima abertura
        AppDelegate.saveLast(time: time, length: length, ended: ended, url: url, videoId: videoId, credits: credits)
        sendToSite(time: time, length: length, ended: ended, url: url, videoId: videoId, credits: credits)
        window.makeKeyAndOrderFront(nil)
    }

    /** 4K de verdade: a fonte dizia 4K e o leitor mediu menos: o site guarda (window.gfNot4k) e da próxima vez mostra "não é 4K" */
    private func sendNot4kToSite(key: String, height: Int) {
        guard let q = (try? String(data: JSONSerialization.data(withJSONObject: [[key, height]]), encoding: .utf8)) else { return }
        web.evaluateJavaScript("(function(){var a=\(q);function go(n){if(window.gfNot4k){window.gfNot4k(a);}else if(n<40){setTimeout(function(){go(n+1)},500);}}go(0);})()", completionHandler: nil)
    }

    /** at = quando se viu (s desde 1970; 0 = agora); credits = onde começa o genérico (ms; 0 = não se sabe) */
    private func sendToSite(time: Int64, length: Int64, ended: Bool, url: String, videoId: String = "", at: Double = 0, credits: Int64 = 0) {
        let seen = Int64((at > 0 ? at : Date().timeIntervalSince1970) * 1000)
        let quoted = (try? String(data: JSONSerialization.data(withJSONObject: [url, videoId]), encoding: .utf8)) ?? "[\"\",\"\"]"
        let js = "(function(){var u=\(quoted)[0],v=\(quoted)[1];function go(n){if(window.gfNativeProgress){window.gfNativeProgress(\(time),\(length),\(ended ? "true" : "false"),u,v,\(seen),\(credits));}else if(n<40){setTimeout(function(){go(n+1)},500);}}if(window.gfNativeProgress){go(0);return true;}go(0);return false;})()"
        web.evaluateJavaScript(js) { result, error in
            // entregue na hora: não precisa guardar mais
            if error == nil, (result as? Bool) == true { AppDelegate.clearLast() }
        }
    }

    // última sessão do player (como o "gf-last-session" do Android)
    static let lastKey = "gf-last-session"
    static func saveLast(time: Int64, length: Int64, ended: Bool, url: String, videoId: String = "", credits: Int64 = 0) {
        guard time > 0 else { return }
        let d: [String: Any] = ["time": NSNumber(value: time), "length": NSNumber(value: length), "ended": ended,
                                "url": url, "videoId": videoId, "at": Date().timeIntervalSince1970, "credits": NSNumber(value: credits)]
        UserDefaults.standard.set(d, forKey: lastKey)
    }
    static func clearLast() { UserDefaults.standard.removeObject(forKey: lastKey) }

    /** progresso que sobrou de uma sessão anterior (o app fechou antes de entregar) */
    func deliverLeftover() {
        guard player == nil, let d = UserDefaults.standard.dictionary(forKey: AppDelegate.lastKey),
              let t = (d["time"] as? NSNumber)?.int64Value, t > 0,
              let url = d["url"] as? String,
              let at = d["at"] as? Double, Date().timeIntervalSince1970 - at < 30 * 24 * 3600 else {   // o site não passa por cima do que outro aparelho viu depois
            AppDelegate.clearLast(); return
        }
        let len = (d["length"] as? NSNumber)?.int64Value ?? 0
        let ended = d["ended"] as? Bool ?? false
        sendToSite(time: t, length: len, ended: ended, url: url, videoId: (d["videoId"] as? String) ?? "", at: at, credits: (d["credits"] as? NSNumber)?.int64Value ?? 0)
    }

    // ---------- tela de abertura ----------
    /** tira a tela de abertura quando o site já desenhou algo (ou depois de uns 8 s, para nunca ficar presa) */
    private func waitForSiteThenReveal(_ attempt: Int = 0) {
        guard overlay != nil else { return }
        web.evaluateJavaScript("window.gfMacReady ? window.gfMacReady() : false") { [weak self] result, _ in
            guard let self = self else { return }
            if (result as? Bool) == true || attempt >= 40 { self.revealSite() }
            else { DispatchQueue.main.asyncAfter(deadline: .now() + 0.2) { self.waitForSiteThenReveal(attempt + 1) } }
        }
    }

    private func revealSite() {
        web.evaluateJavaScript("FP.lang()") { [weak self] r, _ in if Textos.usar(r as? String) { self?.buildMenu() } }   // os menus na língua da app
        guard let ov = overlay else { return }
        overlay = nil
        NSAnimationContext.runAnimationGroup({ ctx in
            ctx.duration = 0.4
            ov.animator().alphaValue = 0
        }, completionHandler: { ov.removeFromSuperview() })
    }

    /// a interface mora em <site>/ui/: abre-se lá diretamente
    private func uiURL(_ base: URL) -> URL {
        TEST_URL != nil ? base : base.appendingPathComponent("ui", isDirectory: true)
    }

    private func loadSite() {
        // já houve um endereço bom: carrega-o logo, sem esperar pela rede, e confirma em paralelo; só recarrega se o endereço certo for outro
        let known = lastSite
        if let k = known { web.load(URLRequest(url: uiURL(k))) }
        resolveSite { [weak self] url in
            guard let self = self else { return }
            if url != known {
                lastSite = url
                if TEST_URL == nil { UserDefaults.standard.set(url.absoluteString, forKey: LAST_SITE_KEY) }
                if known == nil || self.player == nil { self.web.load(URLRequest(url: self.uiURL(url))) }
            }
        }
    }

    private func retryLoad() {
        overlay?.showLoading()
        loadSite()
    }

    /// navegação cancelada de propósito (link externo aberto no navegador, outra página pedida logo a seguir): não é falta de internet
    private func isCancel(_ error: Error) -> Bool {
        let e = error as NSError
        return (e.domain == NSURLErrorDomain && e.code == NSURLErrorCancelled) || (e.domain == "WebKitErrorDomain" && e.code == 102)
    }

    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        if isCancel(error) { return }
        overlay?.showError("Não consegui abrir o FramePlay.\nVerifique a ligação à internet.")
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        if isCancel(error) { return }
        overlay?.showError("Não consegui abrir o FramePlay.\nVerifique a ligação à internet.")
    }

    // ---------- janela ----------
    /** os botões vermelho/amarelo/verde ficam alinhados com o nome FramePlay do topo (52 pontos de altura) */
    func placeTrafficLights() {
        Chrome.positionTrafficLights(window, centerY: 26, leading: 20)
    }
    func windowDidResize(_ notification: Notification) {
        if let w = notification.object as? NSWindow, w === settingsWin { DispatchQueue.main.async { Chrome.positionTrafficLights(w, centerY: 26, leading: 20) }; return }
        DispatchQueue.main.async { [weak self] in self?.placeTrafficLights() }
    }
    func windowDidBecomeKey(_ notification: Notification) {
        if let w = notification.object as? NSWindow, w === settingsWin { DispatchQueue.main.async { Chrome.positionTrafficLights(w, centerY: 26, leading: 20) }; return }
        DispatchQueue.main.async { [weak self] in self?.placeTrafficLights() }
    }
    func windowWillClose(_ notification: Notification) {
        guard let w = notification.object as? NSWindow else { return }
        if w === settingsWin {   // liberta o segundo WKWebView
            settingsWeb?.stopLoading(); settingsWin?.contentView = nil; settingsWeb = nil; settingsWin = nil
        } else if w === window, let sw = settingsWin { sw.close() }   // fechar a principal fecha também as Definições
    }
    func windowWillEnterFullScreen(_ notification: Notification) {
        web.evaluateJavaScript("window.gfMacFullscreen && window.gfMacFullscreen(true)")
    }
    func windowDidExitFullScreen(_ notification: Notification) {
        web.evaluateJavaScript("window.gfMacFullscreen && window.gfMacFullscreen(false)")
        DispatchQueue.main.async { [weak self] in self?.placeTrafficLights() }
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        waitForSiteThenReveal()
        if !leftoverTried {
            leftoverTried = true
            deliverLeftover()
        }
    }

    // ---------- atualizações ----------
    /// lê a release "mac" pelo nome novo do repositório e, se não responder, pelo antigo
    static let releaseAPIs = ["FramePlay", "GABIFLIX"].map { URL(string: "https://api.github.com/repos/gabrielxyz404/\($0)/releases/tags/mac")! }

    @objc func checkUpdatesMenu() { checkForUpdates(silent: false) }

    /// "Sobre": só a versão "2.0", sem o número do build entre parênteses
    @objc func showAbout() {
        NSApp.activate(ignoringOtherApps: true)
        NSApp.orderFrontStandardAboutPanel(options: [.applicationVersion: APP_VERSION, .version: ""])
    }

    func checkForUpdates(silent: Bool) {
        if checkingUpdate { return }
        checkingUpdate = true
        fetchRelease(AppDelegate.releaseAPIs[...]) { [weak self] latest, marketing, zip in
            guard let self = self else { return }
            self.checkingUpdate = false
            self.showUpdateResult(latest: latest, marketing: marketing, zip: zip, silent: silent)
        }
    }

    private func fetchRelease(_ urls: ArraySlice<URL>, _ done: @escaping (Int, String?, URL?) -> Void) {
        guard let first = urls.first else { done(-1, nil, nil); return }
        var req = URLRequest(url: first, timeoutInterval: 15)
        req.setValue("FramePlay", forHTTPHeaderField: "User-Agent")
        req.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
        URLSession.shared.dataTask(with: req) { [weak self] data, resp, _ in
            var latest = -1
            var marketing: String?
            var zip: URL?
            if let h = resp as? HTTPURLResponse, h.statusCode < 400, let data = data,
               let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] {
                // o build vem do marcador "build 1.0.<build>" (ou do formato antigo "Versão 1.0.<build>"); a versão mostrada vem de "Versão X.Y"
                let p = UpdateParse.parse(name: json["name"] as? String ?? "", body: json["body"] as? String ?? "")
                latest = p.build
                marketing = p.marketing
                if let assets = json["assets"] as? [[String: Any]] {
                    for a in assets {
                        if let n = a["name"] as? String, n.lowercased().hasSuffix(".zip"), (zip == nil || n.lowercased().contains("frameplay")),
                           let u = a["browser_download_url"] as? String, let url = URL(string: u) {
                            zip = url
                            let found = (url: url, size: (a["size"] as? NSNumber)?.int64Value ?? 0, digest: a["digest"] as? String ?? "", body: json["body"] as? String ?? "")
                            DispatchQueue.main.async { self?.foundAsset = found }
                        }
                    }
                }
            }
            DispatchQueue.main.async {
                if latest < 0 || zip == nil, urls.count > 1, let self = self { self.fetchRelease(urls.dropFirst(), done) }
                else { done(latest, marketing, zip) }
            }
        }.resume()
    }

    private func showUpdateResult(latest: Int, marketing: String?, zip: URL?, silent: Bool) {
        let mine = Int(Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "") ?? 0
        if latest < 0 || zip == nil {
            if !silent {
                let a = NSAlert()
                a.messageText = Textos.t("Não foi possível procurar atualizações agora")
                a.informativeText = Textos.t("Verifica a ligação à internet e tenta de novo.")
                a.addButton(withTitle: "OK")
                a.runModal()
            }
            return
        }
        if latest > mine, let zip = zip {
            // o diálogo nativo é o recurso: ao abrir, dá à página uns segundos para dizer que é ela que avisa
            if silent {
                DispatchQueue.main.asyncAfter(deadline: .now() + 10) { [weak self] in
                    guard let self = self, !self.webOwnsUpdate else { return }
                    self.nativeAskedBuild = latest
                    self.askUpdate(marketing: marketing, zip: zip)
                }
            } else {
                askUpdate(marketing: marketing, zip: zip)
            }
        } else if !silent {
            let a = NSAlert()
            a.messageText = Textos.t("Já tens a versão mais recente")
            a.informativeText = Textos.t("O FramePlay está atualizado (versão \(AnalysisReport.displayVersion())).")
            a.addButton(withTitle: "OK")
            a.runModal()
        }
    }

    private func askUpdate(marketing: String?, zip: URL) {
        let a = NSAlert()
        a.messageText = Textos.t("Nova versão do FramePlay")
        a.informativeText = Textos.t(UpdateParse.offerSentence(marketing: marketing, installed: AnalysisReport.displayVersion()) + " O FramePlay descarrega, instala e abre sozinho.")
        a.addButton(withTitle: Textos.t("Atualizar agora"))
        a.addButton(withTitle: Textos.t("Agora não"))
        if a.runModal() == .alertFirstButtonReturn { installUpdate(zip: zip) }
    }

    // ---------- o aviso desenhado pela página (ui/js/aviso.js) ----------
    private func sayUpdate(_ message: [String: Any]) {
        guard let data = try? JSONSerialization.data(withJSONObject: message), let json = String(data: data, encoding: .utf8) else { return }
        web.evaluateJavaScript("window.gfUpdate&&window.gfUpdate(\(json))", completionHandler: nil)
    }

    private func sayProgress() {
        sayUpdate(["state": "progress", "build": webRelease?.build ?? 0, "done": webDone, "total": foundAsset?.size ?? 0])
    }

    private func webUpdateCheck(lang: String) {
        // nos testes automáticos da app não há aviso por cima do que se está a provar
        if CommandLine.arguments.contains(where: { $0.hasPrefix("--gf-test") }) { return }
        webOwnsUpdate = true
        if webDownloading || webReadyZip != nil { sayProgress(); return }
        fetchRelease(AppDelegate.releaseAPIs[...]) { [weak self] latest, marketing, zip in
            guard let self = self, !self.webDownloading else { return }
            let mine = Int(Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "") ?? 0
            guard latest >= 0, let zip = zip, let asset = self.foundAsset else { self.sayUpdate(["state": "nocheck"]); return }
            if latest <= mine { self.webRelease = nil; self.sayUpdate(["state": "none"]); return }
            if latest == self.nativeAskedBuild { return } // já respondeu ao diálogo nativo: não se pergunta duas vezes
            self.webRelease = (zip: zip, build: latest)
            self.sayUpdate(["state": "offer", "build": latest, "version": marketing ?? "", "size": asset.size,
                            "notes": UpdateParse.notes(body: asset.body, lang: lang)])
        }
    }

    private func webUpdateStart() {
        if webDownloading || webReadyZip != nil { sayProgress(); return }
        guard let release = webRelease else { sayUpdate(["state": "error"]); return }
        if !FileManager.default.isWritableFile(atPath: (Bundle.main.bundlePath as NSString).deletingLastPathComponent) {
            sayUpdate(["state": "installing"])
            updateFailed("O FramePlay não tem permissão para se atualizar nesta pasta. Mova-o para a pasta Aplicações e tente de novo.")
            return
        }
        webDownloading = true
        webDone = 0
        download(release.zip, progress: { [weak self] done in self?.webDone = done; self?.sayProgress() }) { [weak self] file in
            guard let self = self else { return }
            self.webDownloading = false
            guard let file = file else { self.sayUpdate(["state": "error"]); return }
            self.webReadyZip = file
            self.installWhenFree()
        }
    }

    /// nunca fecha a app a meio de um vídeo: com o leitor ou o trailer abertos, instala quando fecharem
    private func installWhenFree() {
        guard let file = webReadyZip else { return }
        if player != nil || trailer != nil {
            if webInstallTimer == nil {
                webInstallTimer = Timer.scheduledTimer(withTimeInterval: 3, repeats: true) { [weak self] _ in self?.installWhenFree() }
            }
            return
        }
        webInstallTimer?.invalidate()
        webInstallTimer = nil
        webReadyZip = nil
        sayUpdate(["state": "installing"])
        finishInstall(zipFile: file)
    }

    /// transfere o .zip para uma pasta temporária só desta atualização e confere o tamanho e a soma que a publicação diz; nil se não deu
    private func download(_ zip: URL, progress: ((Int64) -> Void)?, done: @escaping (URL?) -> Void) {
        let expected = foundAsset?.url == zip ? foundAsset : nil
        // sessão própria com prazo: sem rede a meio do download o aviso não fica preso para sempre
        let cfg = URLSessionConfiguration.ephemeral
        cfg.timeoutIntervalForRequest = 30
        cfg.timeoutIntervalForResource = 600
        var ticker: Timer?
        let task = URLSession(configuration: cfg).downloadTask(with: zip) { tmp, resp, err in
            var dest: URL?
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 200
            if let tmp = tmp, err == nil, code < 400, let dir = AppDelegate.uniqueTempDir() {
                let d = dir.appendingPathComponent("FramePlay-update.zip")
                if (try? FileManager.default.moveItem(at: tmp, to: d)) != nil {
                    if AppDelegate.matches(d, size: expected?.size ?? 0, digest: expected?.digest ?? "") { dest = d }
                    else { try? FileManager.default.removeItem(at: dir) }
                }
            }
            DispatchQueue.main.async { ticker?.invalidate(); done(dest) }
        }
        if let progress = progress {
            ticker = Timer.scheduledTimer(withTimeInterval: 0.3, repeats: true) { [weak task] _ in
                if let task = task { progress(task.countOfBytesReceived) }
            }
        }
        task.resume()
    }

    /// o ficheiro tem o tamanho e a soma ("sha256:…") da publicação (0 e "" quando ela não os diz)
    static func matches(_ file: URL, size: Int64, digest: String) -> Bool {
        guard let data = try? Data(contentsOf: file, options: .mappedIfSafe) else { return false }
        if size > 0 && Int64(data.count) != size { return false }
        if !digest.hasPrefix("sha256:") { return true }
        return SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined() == digest.dropFirst(7).lowercased()
    }

    // baixa o .zip pelo próprio app (sem a marca "vindo da internet", que o macOS usa para bloquear), troca o app e abre de novo
    private var updatePanel: NSPanel?

    /// teste automático do atualizador (só no CI): sem janelas, escreve o que aconteceu em /tmp/gf-update.log
    static let TEST_UPDATE = CommandLine.arguments.contains("--gf-test-update")
    static func updateLog(_ line: String) {
        guard TEST_UPDATE else { return }
        let out = line + "\n"
        if let h = FileHandle(forWritingAtPath: "/tmp/gf-update.log") { h.seekToEndOfFile(); h.write(out.data(using: .utf8)!); h.closeFile() }
        else { try? out.write(toFile: "/tmp/gf-update.log", atomically: true, encoding: .utf8) }
    }

    private func updateFailed(_ text: String) {
        AppDelegate.updateLog("falhou: " + text)
        if AppDelegate.TEST_UPDATE { return }
        let a = NSAlert()
        a.messageText = Textos.t("Não foi possível atualizar")
        a.informativeText = Textos.t(text)
        a.addButton(withTitle: "OK")
        a.runModal()
    }

    private func installUpdate(zip: URL) {
        let appPath = Bundle.main.bundlePath
        let parent = (appPath as NSString).deletingLastPathComponent
        if !FileManager.default.isWritableFile(atPath: parent) {
            updateFailed("O FramePlay não tem permissão para se atualizar nesta pasta. Mova-o para a pasta Aplicações e tente de novo.")
            return
        }
        let panel = NSPanel(contentRect: NSRect(x: 0, y: 0, width: 320, height: 90), styleMask: [.titled], backing: .buffered, defer: false)
        panel.title = "FramePlay"
        let label = NSTextField(labelWithString: Textos.t("A descarregar a atualização…"))
        label.frame = NSRect(x: 20, y: 50, width: 280, height: 20)
        let bar = NSProgressIndicator(frame: NSRect(x: 20, y: 22, width: 280, height: 16))
        bar.style = .bar
        bar.isIndeterminate = true
        bar.startAnimation(nil)
        panel.contentView?.addSubview(label)
        panel.contentView?.addSubview(bar)
        panel.center()
        panel.makeKeyAndOrderFront(nil)
        updatePanel = panel
        download(zip, progress: nil) { [weak self] file in self?.finishInstall(zipFile: file) }
    }

    /// pasta temporária só desta atualização (nome único, na pasta temporária do utilizador — não um caminho fixo em /tmp)
    static func uniqueTempDir() -> URL? {
        let d = FileManager.default.temporaryDirectory.appendingPathComponent("frameplay-upd-" + UUID().uuidString)
        return (try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: false, attributes: [.posixPermissions: 0o700])) != nil ? d : nil
    }

    @discardableResult
    private static func run(_ tool: String, _ args: [String]) -> Int32 {
        let p = Process()
        p.executableURL = URL(fileURLWithPath: tool)
        p.arguments = args
        p.standardOutput = FileHandle.nullDevice
        p.standardError = FileHandle.nullDevice
        do { try p.run() } catch { return -1 }
        p.waitUntilExit()
        return p.terminationStatus
    }

    /// texto entre aspas simples para o bash (qualquer caminho, mesmo com espaços ou aspas)
    private static func shq(_ s: String) -> String { "'" + s.replacingOccurrences(of: "'", with: "'\\''") + "'" }

    /**
     Abre o .zip numa pasta ao lado do app (mesmo disco, para a troca ser um simples "mudar o nome") e confere tudo ANTES de fechar o app:
     é o FramePlay (mesmo identificador), é mais novo, tem o executável e a assinatura de código está intacta.
     Devolve o app novo pronto a trocar, ou o motivo da recusa.
     */
    static func stageUpdate(zip: URL, appPath: String) -> (staged: URL?, stageDir: URL?, error: String?) {
        let fm = FileManager.default
        let parent = URL(fileURLWithPath: (appPath as NSString).deletingLastPathComponent)
        let stage = parent.appendingPathComponent(".FramePlay-update-" + UUID().uuidString)
        do { try fm.createDirectory(at: stage, withIntermediateDirectories: false) } catch {
            return (nil, nil, "Não consegui preparar a atualização (sem permissão na pasta do app).")
        }
        func fail(_ text: String) -> (staged: URL?, stageDir: URL?, error: String?) { try? fm.removeItem(at: stage); return (nil, nil, text) }
        if run("/usr/bin/ditto", ["-x", "-k", zip.path, stage.path]) != 0 { return fail("O ficheiro da atualização está danificado.") }
        let app = stage.appendingPathComponent("FramePlay.app")
        guard let info = NSDictionary(contentsOf: app.appendingPathComponent("Contents/Info.plist")) as? [String: Any] else {
            return fail("A atualização não contém o FramePlay.")
        }
        let mineId = Bundle.main.bundleIdentifier ?? ""
        if (info["CFBundleIdentifier"] as? String ?? "") != mineId { return fail("A atualização não é do FramePlay.") }
        let mine = Int(Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "") ?? 0
        let theirs = Int(info["CFBundleVersion"] as? String ?? "") ?? -1
        if theirs <= mine { return fail("A versão descarregada (\(theirs)) não é mais nova que a instalada (\(mine)).") }
        let exe = app.appendingPathComponent("Contents/MacOS/" + (info["CFBundleExecutable"] as? String ?? "FramePlay"))
        if !fm.isExecutableFile(atPath: exe.path) { return fail("A atualização está incompleta.") }
        if run("/usr/bin/codesign", ["--verify", "--deep", "--strict", app.path]) != 0 {
            return fail("A assinatura da atualização não confere (ficheiro alterado ou incompleto).")
        }
        run("/usr/bin/xattr", ["-cr", app.path])
        return (app, stage, nil)
    }

    private func finishInstall(zipFile: URL?) {
        updatePanel?.close()
        updatePanel = nil
        guard let zipFile = zipFile else {
            updateFailed("Não consegui descarregar a nova versão. Verifica a ligação à internet e tenta de novo.")
            return
        }
        let appPath = Bundle.main.bundlePath
        let tmpDir = zipFile.deletingLastPathComponent()
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            let r = AppDelegate.stageUpdate(zip: zipFile, appPath: appPath)
            DispatchQueue.main.async {
                guard let self = self else { return }
                guard let staged = r.staged, let stage = r.stageDir else {
                    try? FileManager.default.removeItem(at: tmpDir)
                    self.updateFailed(r.error ?? "Não consegui preparar a atualização.")
                    return
                }
                AppDelegate.updateLog("conferida: " + staged.path)
                self.swapAndRelaunch(staged: staged, stage: stage, appPath: appPath, tmpDir: tmpDir)
            }
        }
    }

    /// depois de o app fechar: troca pelo novo (o antigo só é apagado quando o novo já está no lugar; se a troca falhar, o antigo volta)
    private func swapAndRelaunch(staged: URL, stage: URL, appPath: String, tmpDir: URL) {
        let q = AppDelegate.shq
        let pid = ProcessInfo.processInfo.processIdentifier
        let app = q(appPath), new = q(staged.path), old = q(stage.appendingPathComponent("FramePlay-antigo.app").path)
        let script = """
        #!/bin/bash
        while kill -0 \(pid) 2>/dev/null; do sleep 0.3; done
        if mv \(app) \(old); then
          if mv \(new) \(app); then rm -rf \(q(stage.path)); else mv \(old) \(app); fi
        fi
        rm -rf \(q(tmpDir.path))
        open \(app)
        """
        let sh = tmpDir.appendingPathComponent("frameplay-update.sh")
        do { try script.write(to: sh, atomically: true, encoding: .utf8) } catch {
            try? FileManager.default.removeItem(at: stage)
            updateFailed("Não consegui preparar a atualização.")
            return
        }
        let p = Process()
        p.executableURL = URL(fileURLWithPath: "/bin/bash")
        p.arguments = ["-c", "nohup /bin/bash \(q(sh.path)) >/dev/null 2>&1 &"]
        do { try p.run() } catch {
            try? FileManager.default.removeItem(at: stage)
            updateFailed("Não consegui iniciar a atualização.")
            return
        }
        AppDelegate.updateLog("a trocar e reabrir")
        NSApp.terminate(nil)
    }

    /// teste automático: instala a partir de um .zip local (copiado para uma pasta temporária única, como o download faz)
    func testInstall(zip: URL) {
        guard let dir = AppDelegate.uniqueTempDir() else { updateFailed("sem pasta temporária"); return }
        let d = dir.appendingPathComponent("FramePlay-update.zip")
        do { try FileManager.default.copyItem(at: zip, to: d) } catch { updateFailed("não copiou o zip"); return }
        finishInstall(zipFile: d)
    }

    // ---------- links ----------
    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        guard let url = action.request.url, let scheme = url.scheme?.lowercased() else { decisionHandler(.allow); return }
        if scheme == "about" || scheme == "blob" || scheme == "data" { decisionHandler(.allow); return }
        let host = (url.host ?? "").lowercased()
        if (scheme == "http" || scheme == "https") && host == APP_HOST.lowercased() {
            decisionHandler(.allow); return
        }
        // iframes: só o do trailer do YouTube (o player do site); qualquer outro iframe de terceiros (anúncio, rastreio) é bloqueado
        if (scheme == "http" || scheme == "https") && action.targetFrame?.isMainFrame == false {
            let yt = host == "youtube.com" || host.hasSuffix(".youtube.com") || host == "youtube-nocookie.com" || host.hasSuffix(".youtube-nocookie.com")
            decisionHandler(yt ? .allow : .cancel); return
        }
        // qualquer outro link (YouTube, sites) abre no navegador do Mac
        if action.targetFrame?.isMainFrame == true || action.targetFrame == nil {
            ExternalOpen.open(url, why: "link-do-site")
            decisionHandler(.cancel); return
        }
        decisionHandler(.allow)
    }

    func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration, for action: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
        if let url = action.request.url { ExternalOpen.open(url, why: "janela-nova-do-site") }
        return nil
    }

    func webView(_ webView: WKWebView, runJavaScriptAlertPanelWithMessage message: String, initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping () -> Void) {
        let a = NSAlert()
        a.messageText = message
        a.runModal()
        completionHandler()
    }

    func webView(_ webView: WKWebView, runJavaScriptConfirmPanelWithMessage message: String, initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping (Bool) -> Void) {
        let a = NSAlert()
        a.messageText = message
        a.addButton(withTitle: "OK")
        a.addButton(withTitle: Textos.t("Cancelar"))
        completionHandler(a.runModal() == .alertFirstButtonReturn)
    }

    /// o processo da página morreu (pouca memória, falha): recarrega, mas no máximo 3 vezes por minuto, para não entrar em ciclo
    private static var reloadTimes: [Date] = []
    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        let now = Date()
        AppDelegate.reloadTimes = AppDelegate.reloadTimes.filter { now.timeIntervalSince($0) < 60 }
        if AppDelegate.reloadTimes.count >= 3 {
            overlay?.showError("A página parou várias vezes.\nFeche e abra o FramePlay de novo.")
            return
        }
        AppDelegate.reloadTimes.append(now)
        webView.reload()
    }
}

/** tela de abertura: o nome «Frame»+«Play» (o mesmo do topo do site, sem o cubo antigo) e "carregando"; se o site não abrir mostra o erro e um botão para tentar de novo */
final class LoadingOverlay: NSView {
    var onRetry: (() -> Void)?
    private let icon = NSTextField(labelWithString: "")
    private let spinner = NSProgressIndicator()
    private let label = NSTextField(labelWithString: "")
    private let retry = NSButton()

    override init(frame frameRect: NSRect) {
        super.init(frame: frameRect)
        wantsLayer = true
        layer?.backgroundColor = NSColor.black.cgColor
        let wmFont = NSFont.systemFont(ofSize: 46, weight: .semibold)
        let wm = NSMutableAttributedString(string: "Frame", attributes: [.font: wmFont, .foregroundColor: NSColor.white, .kern: -0.7])
        wm.append(NSAttributedString(string: "Play", attributes: [.font: wmFont, .foregroundColor: NSColor(red: 242.0 / 255, green: 67.0 / 255, blue: 77.0 / 255, alpha: 1), .kern: -0.7]))
        icon.attributedStringValue = wm
        icon.alignment = .center
        icon.translatesAutoresizingMaskIntoConstraints = false
        spinner.style = .spinning
        spinner.controlSize = .small
        spinner.appearance = NSAppearance(named: .darkAqua)
        spinner.startAnimation(nil)
        label.textColor = NSColor(white: 1, alpha: 0.72)
        label.font = .systemFont(ofSize: 14)
        label.alignment = .center
        label.maximumNumberOfLines = 0
        label.isHidden = true
        retry.title = Textos.t("Tentar de novo")
        retry.bezelStyle = .rounded
        retry.target = self
        retry.action = #selector(retryTapped)
        retry.isHidden = true
        let stack = NSStackView(views: [icon, spinner, label, retry])
        stack.orientation = .vertical
        stack.alignment = .centerX
        stack.spacing = 20
        stack.translatesAutoresizingMaskIntoConstraints = false
        addSubview(stack)
        NSLayoutConstraint.activate([
            stack.centerXAnchor.constraint(equalTo: centerXAnchor),
            stack.centerYAnchor.constraint(equalTo: centerYAnchor, constant: -10),
        ])
    }

    required init?(coder: NSCoder) { fatalError("não usado") }

    override var mouseDownCanMoveWindow: Bool { true }

    func showError(_ text: String) {
        spinner.stopAnimation(nil)
        spinner.isHidden = true
        label.stringValue = Textos.t(text)
        label.isHidden = false
        retry.isHidden = false
    }

    func showLoading() {
        label.isHidden = true
        retry.isHidden = true
        spinner.isHidden = false
        spinner.startAnimation(nil)
    }

    @objc private func retryTapped() { onRetry?() }
}

/** ajustes da janela (botões vermelho/amarelo/verde) usados pela janela do site e pelo player */
enum Chrome {
    /** põe os 3 botões da janela com o centro a `centerY` pontos do topo e o primeiro a `leading` pontos da esquerda.
        O contêiner da barra de título cresce junto (senão os botões ficam cortados e sem clique). */
    static func positionTrafficLights(_ w: NSWindow, centerY: CGFloat, leading: CGFloat) {
        if w.styleMask.contains(.fullScreen) { return }
        guard let close = w.standardWindowButton(.closeButton),
              let mini = w.standardWindowButton(.miniaturizeButton),
              let zoom = w.standardWindowButton(.zoomButton),
              let titlebar = close.superview, let container = titlebar.superview else { return }
        let h = max(centerY * 2, 28)
        var f = container.frame
        f.size.height = h
        f.origin.y = w.frame.height - h
        container.frame = f
        titlebar.frame = NSRect(x: 0, y: 0, width: container.frame.width, height: h)
        let step = max(mini.frame.origin.x - close.frame.origin.x, 18)
        for (i, b) in [close, mini, zoom].enumerated() {
            b.setFrameOrigin(NSPoint(x: leading + CGFloat(i) * step, y: (h - b.frame.height) / 2))
        }
    }

}

let app = NSApplication.shared
let delegate = AppDelegate()
app.delegate = delegate
app.setActivationPolicy(.regular)
app.run()
