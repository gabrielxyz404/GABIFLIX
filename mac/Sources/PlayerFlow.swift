import AppKit
import Foundation

/// Dados que o site manda com o vídeo (playSessionX) para o próximo episódio automático e a fonte de reserva.
struct FlowExtras {
    var bases: [(name: String, base: String)] = []
    /// addons de LEGENDAS da conta [(nome, endereço)]: o endereço pode levar uma chave pessoal (nunca em logs nem relatórios; ver SubtitleAddons.scrub)
    var subBases: [(name: String, base: String)] = []
    var src = EpisodeFlow.Src()
    var metaBase = ""
    var title = ""
    var switches = 0
    /// trocas por "fonte de outra versão" já feitas neste título (no máximo PlayerFlow.maxVerSwitches)
    var verSwitches = 0
    var triedIds: [String] = []
    var triedUrls: [String] = []
    var notice = ""
    /// 4K de verdade: a chave da fonte (nome do ficheiro + tamanho) e se a fonte dizia 4K, já calculadas pelo site (SourceRes)
    var srcKey = ""
    var srcClaim4k = false
    /// definição "Tradução no aparelho" que o site manda com cada vídeo (nil = o site não disse: ligada)
    var traducao: Bool? = nil
    /// o perfil em uso no site: id ("" = sem perfil: chaves antigas) e as línguas dele ("" = não pede)
    var profileId = "", subLang = "", audioLang = "", uiLang = "", conta = ""
    /// só nos testes: duração mínima para o cartão aparecer (ms)
    var minLenMs: Int64 = 4 * 60_000

    init() {}

    /// o JSON do site: {bases:[{n,b}], srcAddon, srcName, srcTitle, srcFile, srcSize, metaBase, title}
    init(json: String?, url: String) {
        src.url = url
        guard let s = json, let d = s.data(using: .utf8), let o = try? JSONSerialization.jsonObject(with: d) as? [String: Any] else { return }
        for b in (o["bases"] as? [[String: Any]]) ?? [] {
            if let base = b["b"] as? String, base.hasPrefix("http") {
                bases.append(((b["n"] as? String) ?? "Addon", base.replacingOccurrences(of: "/+$", with: "", options: .regularExpression)))
            }
        }
        for b in (o["subBases"] as? [[String: Any]]) ?? [] {
            if let base = b["b"] as? String, base.hasPrefix("http") {
                subBases.append(((b["n"] as? String) ?? "Addon", base.replacingOccurrences(of: "/+$", with: "", options: .regularExpression)))
            }
        }
        src.addon = (o["srcAddon"] as? String) ?? ""
        src.name = (o["srcName"] as? String) ?? ""
        src.title = (o["srcTitle"] as? String) ?? ""
        src.filename = (o["srcFile"] as? String) ?? ""
        src.size = (o["srcSize"] as? NSNumber)?.int64Value ?? 0
        if src.filename.isEmpty {
            let f = url.split(separator: "/").last.map(String.init)?.components(separatedBy: "?").first ?? ""
            src.filename = f.removingPercentEncoding ?? f
        }
        if src.size <= 0 { src.size = EpisodeFlow.sizeFromText(src.title) }
        if let t = o["traducao"] as? NSNumber { traducao = t.boolValue }
        profileId = ((o["perfil"] as? String) ?? "").filter { $0.isASCII && ($0.isLetter || $0.isNumber || $0 == "-" || $0 == "_") }
        subLang = (o["subLang"] as? String) ?? ""
        uiLang = (o["uiLang"] as? String) ?? ""
        conta = (o["conta"] as? String) ?? ""   // a sessão da conta (nunca em registos)
        audioLang = (o["audioLang"] as? String) ?? ""
        srcKey = (o["srcKey"] as? String) ?? ""
        srcClaim4k = ((o["srcClaim4k"] as? NSNumber)?.intValue ?? 0) == 1
        if let m = o["metaBase"] as? String, m.hasPrefix("http") { metaBase = m }
        title = ((o["title"] as? String) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

/// o que o player pede ao app quando quer trocar de vídeo
enum FlowRequest {
    case next(id: String, label: String, season: Int, episode: Int, src: EpisodeFlow.Src)
    case picker(id: String)
    case swap(src: EpisodeFlow.Src, posMs: Int64, switches: Int, triedIds: [String], triedUrls: [String])
    /// fonte de outra versão: como swap, com a posição já mapeada e a contagem das trocas por versão
    case versionSwap(src: EpisodeFlow.Src, posMs: Int64, switches: Int, verSwitches: Int, triedIds: [String], triedUrls: [String])
}

/// Pedidos aos addons (sempre fora da thread principal): as fontes de um vídeo e a ficha da série.
enum SourceResolver {
    private static func enc(_ s: String) -> String {
        var cs = CharacterSet.urlPathAllowed
        cs.remove(charactersIn: "/")
        return s.addingPercentEncoding(withAllowedCharacters: cs) ?? s
    }

    /// as fontes com link direto de videoId, de todos os addons ao mesmo tempo; bloqueia até ~total s
    static func streams(bases: [(name: String, base: String)], type: String, videoId: String, total: Double = 10) -> [EpisodeFlow.Src] {
        let lock = NSLock()
        var all: [EpisodeFlow.Src] = []
        let group = DispatchGroup()
        for b in bases {
            group.enter()
            DispatchQueue.global(qos: .utility).async {
                defer { group.leave() }
                guard let u = URL(string: b.base + "/stream/" + enc(type) + "/" + enc(videoId) + ".json"),
                      let d = HttpGet.data(u, timeout: 6, attempts: 2, pause: 0.3),
                      let o = (try? JSONSerialization.jsonObject(with: d)) as? [String: Any],
                      let arr = o["streams"] as? [[String: Any]] else { return }
                let found = arr.map { EpisodeFlow.src(from: $0, addon: b.name) }.filter { !$0.url.isEmpty }
                lock.lock(); all.append(contentsOf: found); lock.unlock()
            }
        }
        _ = group.wait(timeout: .now() + total)
        lock.lock(); defer { lock.unlock() }
        return all
    }

    /// "148 min", "2h 10min", "1h": a duração em ms (0 = não se percebe). Igual a SourceResolver.parseRuntimeMs do Android
    static func parseRuntimeMs(_ r: String?) -> Int {
        guard let r = r else { return 0 }
        let ns = r as NSString
        let full = NSRange(location: 0, length: ns.length)
        if let h = try? NSRegularExpression(pattern: "(\\d+)\\s*h(?:\\D+(\\d+))?", options: [.caseInsensitive]), let m = h.firstMatch(in: r, options: [], range: full) {
            let hours = Int(ns.substring(with: m.range(at: 1))) ?? 0
            let mins = m.range(at: 2).location == NSNotFound ? 0 : (Int(ns.substring(with: m.range(at: 2))) ?? 0)
            return (hours * 60 + mins) * 60_000
        }
        if let d = try? NSRegularExpression(pattern: "(\\d+)", options: []), let m = d.firstMatch(in: r, options: [], range: full) { return (Int(ns.substring(with: m.range(at: 1))) ?? 0) * 60_000 }
        return 0
    }

    /// a duração esperada do filme/série (campo "runtime" da ficha; a base de fichas dada, senão o Cinemeta); 0 = não se sabe. Só para o "ficheiro de aviso" (v4/B2). Bloqueia: chamar fora da thread principal
    static func runtimeMs(metaBase: String, type: String, id: String) -> Int {
        var tries: [String] = []
        if metaBase.hasPrefix("http") { tries.append(metaBase.replacingOccurrences(of: "/+$", with: "", options: .regularExpression)) }
        tries.append("https://v3-cinemeta.strem.io")
        for base in tries {
            guard let u = URL(string: base + "/meta/" + enc(type) + "/" + enc(id) + ".json"),
                  let d = HttpGet.data(u, timeout: 6, attempts: 1, pause: 0.3),
                  let o = (try? JSONSerialization.jsonObject(with: d)) as? [String: Any],
                  let m = o["meta"] as? [String: Any] else { continue }
            let ms = parseRuntimeMs(m["runtime"] as? String)
            if ms > 0 { return ms }
        }
        return 0
    }

    /// a lista de episódios da série (a base de fichas dada, senão o Cinemeta)
    static func videos(metaBase: String, seriesId: String) -> [[String: Any]]? {
        var tries: [String] = []
        if metaBase.hasPrefix("http") { tries.append(metaBase.replacingOccurrences(of: "/+$", with: "", options: .regularExpression)) }
        tries.append("https://v3-cinemeta.strem.io")
        for base in tries {
            guard let u = URL(string: base + "/meta/series/" + enc(seriesId) + ".json"),
                  let d = HttpGet.data(u, timeout: 8, attempts: 2, pause: 0.3),
                  let o = (try? JSONSerialization.jsonObject(with: d)) as? [String: Any],
                  let m = o["meta"] as? [String: Any], let v = m["videos"] as? [[String: Any]], !v.isEmpty else { continue }
            return v
        }
        return nil
    }
}

/// Cápsula «A seguir» (canto de baixo à direita): imagem, episódio e um círculo que conta os segundos. Clicar (ou Return) vê já; o «✕» (ou Esc) fica nos créditos.
final class NextUpCard: NSView {
    var onWatchNow: (() -> Void)?
    var onCancel: (() -> Void)?
    /// 0..1 da contagem já passada
    var progress: CGFloat = 0 { didSet { ring.strokeEnd = max(0, min(1, progress)) } }
    private let box = NSView(), picture = NSView(), circle = NSView()
    private let head = NSTextField(labelWithString: ""), episode = NSTextField(labelWithString: ""), name = NSTextField(labelWithString: "")
    private let close = NSButton(title: "✕", target: nil, action: nil)
    private let ring = CAShapeLayer()
    private var pictureWidth: NSLayoutConstraint!, gap: NSLayoutConstraint!

    override init(frame: NSRect) {
        super.init(frame: frame)
        for v in [box, picture, circle] { v.wantsLayer = true }
        box.layer?.backgroundColor = NSColor(red: 16 / 255, green: 16 / 255, blue: 20 / 255, alpha: 0.9).cgColor
        box.layer?.cornerRadius = 30
        picture.layer?.cornerRadius = 16
        picture.layer?.masksToBounds = true
        picture.layer?.contentsGravity = .resizeAspectFill
        head.font = .systemFont(ofSize: 14, weight: .semibold)
        head.textColor = NSColor(white: 0.79, alpha: 1)
        for t in [episode, name] { t.font = .systemFont(ofSize: 18, weight: .semibold); t.textColor = .white; t.lineBreakMode = .byTruncatingTail }
        name.maximumNumberOfLines = 2
        name.cell?.wraps = true
        name.cell?.truncatesLastVisibleLine = true
        name.preferredMaxLayoutWidth = 166

        // o círculo: aro apagado, aro que enche (a partir do topo) e o disco branco com o ▶
        let c = CGPoint(x: 29, y: 29), arc = CGMutablePath()
        arc.addArc(center: c, radius: 27, startAngle: .pi / 2, endAngle: .pi / 2 - 2 * .pi, clockwise: true)
        let back = CAShapeLayer(), disc = CAShapeLayer(), play = CAShapeLayer()
        for l in [back, ring] { l.path = arc; l.fillColor = nil; l.lineWidth = 3; l.lineCap = .round }
        back.strokeColor = NSColor(white: 1, alpha: 0.25).cgColor
        ring.strokeColor = NSColor.white.cgColor
        ring.strokeEnd = 0
        disc.path = CGPath(ellipseIn: CGRect(x: 7, y: 7, width: 44, height: 44), transform: nil)
        disc.fillColor = NSColor.white.cgColor
        let tri = CGMutablePath()
        tri.addLines(between: [CGPoint(x: 24.5, y: 37), CGPoint(x: 37, y: 29), CGPoint(x: 24.5, y: 21)])
        tri.closeSubpath()
        play.path = tri
        play.fillColor = NSColor(red: 11 / 255, green: 11 / 255, blue: 15 / 255, alpha: 1).cgColor
        play.strokeColor = play.fillColor
        play.lineWidth = 2
        play.lineJoin = .round
        for l in [back, ring, disc, play] { circle.layer?.addSublayer(l) }

        close.isBordered = false
        close.wantsLayer = true
        close.layer?.backgroundColor = NSColor(red: 58 / 255, green: 58 / 255, blue: 68 / 255, alpha: 1).cgColor
        close.layer?.cornerRadius = 14
        close.font = .systemFont(ofSize: 12, weight: .bold)
        close.contentTintColor = .white
        close.focusRingType = .none
        close.setAccessibilityLabel(Textos.t("Cancelar"))
        close.target = self; close.action = #selector(cancelTapped)

        for v in [box, picture, head, episode, name, circle, close] { v.translatesAutoresizingMaskIntoConstraints = false; addSubview(v) }
        let text = NSLayoutGuide()
        addLayoutGuide(text)
        pictureWidth = picture.widthAnchor.constraint(equalToConstant: 150)
        gap = text.leadingAnchor.constraint(equalTo: picture.trailingAnchor, constant: 16)
        NSLayoutConstraint.activate([
            box.leadingAnchor.constraint(equalTo: leadingAnchor), box.bottomAnchor.constraint(equalTo: bottomAnchor),
            box.topAnchor.constraint(equalTo: topAnchor, constant: 8), box.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -8),
            box.heightAnchor.constraint(equalToConstant: 112),
            picture.leadingAnchor.constraint(equalTo: box.leadingAnchor, constant: 14), picture.centerYAnchor.constraint(equalTo: box.centerYAnchor),
            pictureWidth, picture.heightAnchor.constraint(equalToConstant: 84),
            gap, text.centerYAnchor.constraint(equalTo: box.centerYAnchor), text.widthAnchor.constraint(equalToConstant: 166),
            head.topAnchor.constraint(equalTo: text.topAnchor), episode.topAnchor.constraint(equalTo: head.bottomAnchor, constant: 2),
            name.topAnchor.constraint(equalTo: episode.bottomAnchor, constant: 1), name.bottomAnchor.constraint(equalTo: text.bottomAnchor),
            circle.leadingAnchor.constraint(equalTo: text.trailingAnchor, constant: 16), circle.centerYAnchor.constraint(equalTo: box.centerYAnchor),
            circle.widthAnchor.constraint(equalToConstant: 58), circle.heightAnchor.constraint(equalToConstant: 58),
            circle.trailingAnchor.constraint(equalTo: box.trailingAnchor, constant: -20),
            close.topAnchor.constraint(equalTo: topAnchor), close.trailingAnchor.constraint(equalTo: trailingAnchor),
            close.widthAnchor.constraint(equalToConstant: 28), close.heightAnchor.constraint(equalToConstant: 28)
        ])
        for t in [head, episode, name] {
            t.leadingAnchor.constraint(equalTo: text.leadingAnchor).isActive = true
            t.trailingAnchor.constraint(equalTo: text.trailingAnchor).isActive = true
        }
        setAccessibilityElement(true)
        setAccessibilityRole(.button)
        setAccessibilityLabel(Textos.t("Próximo episódio"))
        isHidden = true
    }

    required init?(coder: NSCoder) { fatalError("não usado") }

    /// pick = não se achou a mesma fonte: passar abre a janela das fontes
    func set(episode e: String, name n: String, picture p: CGImage?, pick: Bool) {
        head.stringValue = Textos.t(pick ? "Escolher a fonte" : "A seguir")
        episode.stringValue = e
        name.stringValue = n
        picture.layer?.contents = p
        pictureWidth.constant = p == nil ? 0 : 150
        gap.constant = p == nil ? 6 : 16
        CATransaction.begin(); CATransaction.setDisableActions(true); progress = 0; CATransaction.commit()
    }

    // toda a cápsula é um botão, menos o «✕»
    override func hitTest(_ point: NSPoint) -> NSView? {
        guard !isHidden, let h = super.hitTest(point) else { return nil }
        return h === close ? close : self
    }
    override func acceptsFirstMouse(for event: NSEvent?) -> Bool { true }
    override func mouseDown(with event: NSEvent) {}
    override func mouseUp(with event: NSEvent) { if bounds.contains(convert(event.locationInWindow, from: nil)) { onWatchNow?() } }
    override func accessibilityPerformPress() -> Bool { onWatchNow?(); return true }
    @objc private func cancelTapped() { onCancel?() }
}

/// «Saltar abertura»: uma pílula escura que enche à medida que a abertura passa
final class SkipPill: NSButton {
    private let fill = CALayer()
    /// 0..1 do trecho já passado
    var filled: CGFloat = 0 { didSet { place() } }

    func setUp() {
        isBordered = false
        wantsLayer = true
        layer?.backgroundColor = NSColor(red: 16 / 255, green: 16 / 255, blue: 20 / 255, alpha: 0.85).cgColor
        layer?.borderWidth = 1.5
        layer?.borderColor = NSColor(white: 1, alpha: 0.9).cgColor
        layer?.cornerRadius = 24
        layer?.masksToBounds = true
        fill.backgroundColor = NSColor(white: 1, alpha: 0.26).cgColor
        layer?.addSublayer(fill)
        font = .systemFont(ofSize: 17, weight: .semibold)
        contentTintColor = .white
        focusRingType = .none
        image = NSImage(systemSymbolName: "forward.end.fill", accessibilityDescription: nil)
        imagePosition = .imageTrailing
        if #available(macOS 11.0, *) { imageHugsTitle = true; symbolConfiguration = .init(pointSize: 16, weight: .semibold) }
    }
    override var intrinsicContentSize: NSSize { let s = super.intrinsicContentSize; return NSSize(width: s.width + 54, height: 48) }
    override func layout() { super.layout(); place() }
    private func place() {
        CATransaction.begin(); CATransaction.setDisableActions(true)
        fill.frame = CGRect(x: 0, y: 0, width: bounds.width * max(0, min(1, filled)), height: bounds.height)
        CATransaction.commit()
    }
}

/// O estado do próximo episódio e da fonte de reserva de UM vídeo (a parte sem janela). A janela chama tick()/onEnded()/giveUp()/refreshedUrl().
final class PlayerFlow {
    static let maxSwitches = 3, maxRefresh = 3, maxVerSwitches = 2

    struct Next { let id: String; let label: String; let season: Int; let episode: Int; let src: EpisodeFlow.Src?; var name = ""; var picture: CGImage? = nil }

    let x: FlowExtras
    let type: String, videoId: String, seriesId: String
    let isSeries: Bool
    var cur: EpisodeFlow.Src
    var gate = EpisodeFlow.Gate()
    private(set) var next: Next?
    private(set) var resolved = false
    private var resolving = false
    private var triedIds: Set<String>, triedUrls: Set<String>
    private var refreshes = 0
    private(set) var switches: Int
    private(set) var verSwitches: Int
    private var creditsCache: EpisodeFlow.CreditsAt?
    private var creditsLen: Int64 = -1
    private var creditsAt = Date.distantPast
    private let lock = NSLock()
    var log: ((String) -> Void)?
    /// a fonte do episódio seguinte foi achada (thread de fundo): o leitor prepara-o já (NextPrep)
    var onNextSource: ((Next) -> Void)?

    init(extras: FlowExtras, type: String, videoId: String, url: String) {
        x = extras
        self.type = type
        self.videoId = videoId
        isSeries = type == "series" && EpisodeFlow.parseEpisodeId(videoId) != nil
        seriesId = EpisodeFlow.seriesId(of: videoId)
        cur = extras.src
        cur.url = url
        switches = extras.switches
        verSwitches = extras.verSwitches
        triedIds = Set(extras.triedIds)
        triedUrls = Set(extras.triedUrls)
        triedIds.insert(EpisodeFlow.identity(cur))
        triedUrls.insert(url)
        gate.minLenMs = extras.minLenMs
    }

    /// a imagem do episódio, já pequena (nil = não há)
    private static func thumb(_ s: String) -> CGImage? {
        guard s.hasPrefix("http"), let u = URL(string: s), let d = HttpGet.data(u, timeout: 6, attempts: 1, pause: 0.3), let src = CGImageSourceCreateWithData(d as CFData, nil) else { return nil }
        return CGImageSourceCreateThumbnailAtIndex(src, 0, [kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceThumbnailMaxPixelSize: 400] as CFDictionary)
    }

    private static func today() -> String {
        let f = DateFormatter()
        f.dateFormat = "yyyy-MM-dd"
        f.timeZone = TimeZone(identifier: "UTC")
        f.locale = Locale(identifier: "en_US_POSIX")
        return f.string(from: Date())
    }

    /// resolve em segundo plano o episódio seguinte e a fonte "igual" (a partir de metade do episódio)
    private func resolveNext() {
        lock.lock(); if resolving || resolved { lock.unlock(); return }; resolving = true; lock.unlock()
        DispatchQueue.global(qos: .utility).async { [self] in
            var n: Next? = nil
            let vids = SourceResolver.videos(metaBase: x.metaBase, seriesId: seriesId)
            if let nid = EpisodeFlow.nextEpisodeId(videos: vids, current: videoId, today: PlayerFlow.today()), let p = EpisodeFlow.parseEpisodeId(nid) {
                var name = "", pic = ""
                for v in vids ?? [] where (v["id"] as? String) == nid { name = (v["name"] as? String) ?? (v["title"] as? String) ?? ""; pic = (v["thumbnail"] as? String) ?? "" }
                let label = "T\(p.season) · E\(p.episode)" + (name.isEmpty ? "" : "  —  " + name)
                var pick: EpisodeFlow.Src? = nil
                if !x.bases.isEmpty {
                    let found = SourceResolver.streams(bases: x.bases, type: "series", videoId: nid)
                    pick = EpisodeFlow.matchNext(cur: cur, cands: found)
                    log?("próximo episódio: \(nid) fontes=\(found.count) igual=\(pick.map { $0.addon + " | " + $0.filename } ?? "nenhuma (abre a janela de fontes)")")
                } else { log?("próximo episódio: \(nid) sem addons: abre a janela de fontes") }
                n = Next(id: nid, label: label, season: p.season, episode: p.episode, src: pick, name: name, picture: PlayerFlow.thumb(pic))
                if let nn = n, pick != nil { onNextSource?(nn) }
            } else { log?("próximo episódio: não há (último episódio ou ainda não estreou)") }
            DispatchQueue.main.async { self.next = n; self.resolved = true; self.resolving = false }
        }
    }

    // ---------- ficheiro de aviso (v4/B2) ----------
    private var noticeChecked = false
    private var noticeLen: Int64 = -1
    private var noticeSeenAt = Date.distantPast
    /// a verificação do ficheiro de aviso está a decidir: o fim do vídeo não o marca como visto até haver veredito
    private(set) var noticePending = false
    private var shortCleared = false   // o ficheiro é curto mas o título também: progresso normal
    /// ficheiro curto (<= 3 min) que é um vídeo de aviso, ou ainda por decidir: o progresso não se grava (com segundos de duração qualquer ponto contava como «visto»)
    func shortUndecided(_ length: Int64) -> Bool { return !videoId.isEmpty && length > 0 && length <= Int64(AudioSourceNotice.maxNoticeMs) && !shortCleared }

    /// O ficheiro que está a tocar é um vídeo de aviso (dura segundos, o título dura dezenas de minutos)? Vale para qualquer serviço: compara a duração real com a da ficha
    /// (AudioSourceNotice.byDuration). Barato: um ficheiro normal é despachado pela duração, sem rede; só um ficheiro curto (<= 3 min) pede a ficha, fora da thread principal, e só
    /// depois de a duração se manter igual durante 1 s. Chamar na thread principal; completion (thread principal) só se for aviso: quem chama passa à fonte seguinte.
    func checkNotice(length: Int64, completion: @escaping () -> Void) {
        if noticeChecked || length <= 0 { return }
        if length > Int64(AudioSourceNotice.maxNoticeMs) { noticeChecked = true; return }
        let now = Date()
        if noticeLen != length { noticeLen = length; noticeSeenAt = now; return }
        if now.timeIntervalSince(noticeSeenAt) < 1.0 { return }
        noticeChecked = true
        guard !x.bases.isEmpty, switches < PlayerFlow.maxSwitches, !videoId.isEmpty else { return }
        noticePending = true
        let len = Int(length)
        DispatchQueue.global(qos: .utility).async { [self] in
            let exp = SourceResolver.runtimeMs(metaBase: x.metaBase, type: isSeries ? "series" : "movie", id: isSeries ? seriesId : videoId)
            let yes = AudioSourceNotice.byDuration(len, exp)
            DispatchQueue.main.async {
                self.noticePending = false
                if !yes { self.shortCleared = exp > 0 || len >= 30_000 }   // sem duração na ficha, só um vídeo de poucos segundos continua suspeito
                if yes {
                    self.log?("fonte de aviso: o ficheiro dura \(len / 1000) s e o título \(exp / 60_000) min: passa à fonte seguinte")
                    completion()
                }
            }
        }
    }

    /// a cada tick (thread principal). chapters = nomes e inícios; lastCue = fim da última fala da legenda ativa (ms, 0 = não se sabe)
    func tick(time: Int64, length: Int64, paused: Bool, chapterNames: [String]?, chapterStarts: [Int64]?, lastCue: Int64) -> EpisodeFlow.Gate.Change {
        guard isSeries, length > 0 else { return .none }
        if !resolved && !resolving && time >= length / 2 && length >= gate.minLenMs { resolveNext() }
        guard resolved, next != nil else { return .none }
        if creditsCache == nil || creditsLen != length || Date().timeIntervalSince(creditsAt) > 4 {
            let c = EpisodeFlow.creditsStart(length: length, chapterNames: chapterNames, chapterStarts: chapterStarts, lastCueEnd: lastCue)
            if creditsCache?.ms != c.ms { log?("créditos: começam em \(c.ms) ms de \(length) ms (\(c.how))") }
            creditsCache = c; creditsLen = length; creditsAt = Date()
        }
        return gate.step(time: time, length: length, credits: creditsCache!.ms, paused: paused, enabled: true)
    }

    /// O genérico final já começou? (Continuar a ver: quem fecha a meio do genérico, num filme ou num episódio, acabou de ver, mesmo antes dos 92 %.)
    private(set) var creditsSeen = false
    /// onde começa o genérico (ms), só quando se sabe pelo vídeo ou pela legenda; 0 = palpite, não serve de regra
    private(set) var creditsKnown: Int64 = 0
    private var noteMs: Int64 = 0, noteLen: Int64 = -1, noteAt = Date.distantPast
    func noteCredits(time: Int64, length: Int64, chapterNames: [String]?, chapterStarts: [Int64]?, lastCue: Int64) {
        guard length >= 4 * 60_000 else { return }
        if noteLen != length || Date().timeIntervalSince(noteAt) > 4 {
            let c = EpisodeFlow.creditsStart(length: length, chapterNames: chapterNames, chapterStarts: chapterStarts, lastCueEnd: lastCue)
            noteMs = c.ms
            creditsKnown = c.how == "fim" ? 0 : c.ms
            noteLen = length
            noteAt = Date()
        }
        creditsSeen = time >= noteMs && time <= length + 2000
    }

    /// o filme chegou ao fim: há próximo episódio e a pessoa não cancelou? (então a janela passa já para ele)
    func shouldAdvanceAtEnd() -> Bool { isSeries && resolved && next != nil && !gate.cancelled }

    func request() -> FlowRequest? {
        guard let n = next else { return nil }
        if let s = n.src { return .next(id: n.id, label: n.label, season: n.season, episode: n.episode, src: s) }
        return .picker(id: n.id)
    }

    /// a recuperação desistiu: a próxima fonte da mesma qualidade, na mesma posição (em segundo plano; completion na thread principal; nil = nenhuma)
    func fallback(posMs: Int64, completion: @escaping (FlowRequest?) -> Void) {
        guard switches < PlayerFlow.maxSwitches, !x.bases.isEmpty else { completion(nil); return }
        DispatchQueue.global(qos: .utility).async { [self] in
            let found = SourceResolver.streams(bases: x.bases, type: isSeries ? "series" : "movie", videoId: videoId)
            let pick = EpisodeFlow.fallback(cur: cur, cands: found, triedIds: triedIds, triedUrls: triedUrls)
            log?("fonte de reserva: \(found.count) fontes, escolhida=\(pick.map { $0.addon + " | " + $0.filename } ?? "nenhuma")")
            DispatchQueue.main.async {
                guard let p = pick else { completion(nil); return }
                completion(.swap(src: p, posMs: posMs, switches: self.switches + 1,
                                 triedIds: Array(self.triedIds) + [EpisodeFlow.identity(p)], triedUrls: Array(self.triedUrls) + [p.url]))
            }
        }
    }

    /// «Esta fonte está lenta»: procura (em segundo plano) outra fonte da mesma resolução (senão a mais leve) do mesmo título/episódio; completion na thread principal com kind .none = nenhuma
    func lighter(posMs: Int64, completion: @escaping (SlowSource.Choice, FlowRequest?) -> Void) {
        guard switches < PlayerFlow.maxSwitches, !x.bases.isEmpty else { completion(SlowSource.Choice(src: nil, kind: .none), nil); return }
        DispatchQueue.global(qos: .utility).async { [self] in
            let found = SourceResolver.streams(bases: x.bases, type: isSeries ? "series" : "movie", videoId: videoId)
            let pick = SlowSource.choose(cur: cur, cands: found, triedIds: triedIds, triedUrls: triedUrls)
            log?("fonte lenta: \(found.count) fontes, " + (pick.src.map { (pick.kind == .same ? "mesma resolucao=sim " : "mais leve=sim ") + String(EpisodeFlow.height($0)) + "p " + SlowSource.sizeText($0.size) } ?? "outra=nenhuma"))
            DispatchQueue.main.async {
                guard let p = pick.src else { completion(pick, nil); return }
                completion(pick, .swap(src: p, posMs: posMs, switches: self.switches + 1,
                                       triedIds: Array(self.triedIds) + [EpisodeFlow.identity(p)], triedUrls: Array(self.triedUrls) + [p.url]))
            }
        }
    }

    // ---------- fonte de outra versão (SourceVersion) ----------
    private var subOk = false, audioRefused = false, verChecked = false, verPending = false

    /// o veredito do motor de áudio (AnalysisReport.onVerdict; thread principal): recusa "não casa" arma a regra, confirmação desliga-a para sempre
    func onAudioVerdict(accepted: Bool, refused: Bool) {
        if accepted { subOk = true } else if refused { audioRefused = true }
    }

    /// só corre depois de o áudio ter recusado a legenda (nada de pedidos extra no arranque): conta local primeiro (duração do leitor x fim das legendas); só se nenhuma legenda a
    /// explica pede o runtime do catálogo, uma vez, em fundo. Séries, legenda que acertou ou mexida à mão: nunca. Thread principal. noOther: nada a fazer / sem outra fonte (mostra o aviso)
    func checkVersion(length: Int64, time: Int64, subEnds: [Int64], subFps: [Int]? = nil, userEdits: Int, swap: @escaping (FlowRequest) -> Void, noOther: @escaping () -> Void) {
        if !audioRefused || verChecked || verPending || isSeries || subOk || userEdits > 0 || length <= 0 { return }
        verChecked = true
        let fps = subFps ?? [Int](repeating: 0, count: subEnds.count)
        if !SourceVersion.worthAsking(length, subEnds, fps, series: false, subOk: false) {
            log?("fonte de outra versão: a duração (\(length / 1000) s) é explicada pelas legendas: nada a fazer")
            return
        }
        verPending = true
        DispatchQueue.global(qos: .utility).async { [self] in
            let exp = Int64(SourceResolver.runtimeMs(metaBase: x.metaBase, type: "movie", id: videoId))
            let other = SourceVersion.otherVersion(length, exp, subEnds, fps, series: false, subOk: false)
            DispatchQueue.main.async {
                self.verPending = false
                if self.subOk { return }
                self.log?("fonte de outra versão: ficheiro \(length / 1000) s, catálogo \(exp / 1000) s, legendas \(subEnds.count) -> " + (other ? "OUTRA VERSÃO" : "compatível"))
                if !other { return }
                if self.x.bases.isEmpty || self.verSwitches >= PlayerFlow.maxVerSwitches || self.switches >= PlayerFlow.maxSwitches { noOther(); return }
                self.swapVersion(length: length, exp: exp, time: time, swap: swap, noOther: noOther)
            }
        }
    }

    /// PRÉ-ARRANQUE (sem esperar pela recusa do áudio; igual a PlayerFlow.preVersion do Android): chamado logo que as 5 PT estão lidas e a duração do ficheiro (cabeçalho) é conhecida.
    /// Só filmes, sem legenda do hash, sem nenhuma legenda a explicar a duração, e só nos primeiros 2 min de reprodução; só troca para uma fonte provadamente compatível
    /// (duração pelo cabeçalho bate com o catálogo). Nunca em série, nunca com ajuste manual. Em dúvida, fica. Thread principal.
    func preVersion(length: Int64, ends: [Int64], fps: [Int], anyHash: Bool, time: @escaping () -> Int64, userEdits: @escaping () -> Int, swap: @escaping (FlowRequest) -> Void) {
        if verChecked || verPending || isSeries || subOk || userEdits() > 0 { return }
        if !SubtitlePre.preVersionWorth(length, ends, fps, anyHash: anyHash, series: isSeries) { log?("pré-arranque: fonte compatível com as legendas (ou sem prova): nada a fazer"); return }
        verChecked = true
        verPending = true
        let pos0 = time()
        DispatchQueue.global(qos: .utility).async { [self] in
            let exp = Int64(SourceResolver.runtimeMs(metaBase: x.metaBase, type: "movie", id: videoId))
            let other = SourceVersion.otherVersion(length, exp, ends, fps, series: false, subOk: false)
            DispatchQueue.main.async {
                self.verPending = false
                let pos = time()
                if self.subOk || userEdits() > 0 || pos > SubtitlePre.preSwapMaxPosMs { self.verChecked = false; return }
                self.log?("pré-arranque: ficheiro \(length / 1000) s, catálogo \(exp / 1000) s, legendas \(ends.count) -> " + (other ? "OUTRA VERSÃO" : "compatível"))
                if !other { return }
                if self.x.bases.isEmpty || self.verSwitches >= PlayerFlow.maxVerSwitches || self.switches >= PlayerFlow.maxSwitches { self.verChecked = false; return }
                self.swapVersion(length: length, exp: exp, time: Swift.max(pos, pos0), strict: true, swap: swap, noOther: { self.verChecked = false; self.log?("pré-arranque: nenhuma outra fonte provadamente compatível: fico com esta") })
            }
        }
    }

    private func swapVersion(length: Int64, exp: Int64, time: Int64, strict: Bool = false, swap: @escaping (FlowRequest) -> Void, noOther: @escaping () -> Void) {
        DispatchQueue.global(qos: .utility).async { [self] in
            let found = SourceResolver.streams(bases: x.bases, type: "movie", videoId: videoId)
            let ranked = SourceVersion.rankedAlternatives(cur: cur, cands: found, triedIds: triedIds, triedUrls: triedUrls, catalogTitle: x.title)
            let pick = probeAndPick(ranked, exp, strict: strict)
            log?("fonte de outra versão: \(found.count) fontes, \(ranked.count) do mesmo nível, escolhida=\(pick.map { $0.addon + " | " + $0.filename } ?? "nenhuma")")
            DispatchQueue.main.async {
                guard let p = pick else { noOther(); return }
                swap(.versionSwap(src: p, posMs: SourceVersion.mapPosition(time, length, exp), switches: self.switches + 1, verSwitches: self.verSwitches + 1,
                                  triedIds: Array(self.triedIds) + [EpisodeFlow.identity(p)], triedUrls: Array(self.triedUrls) + [p.url]))
            }
        }
    }

    /// o vídeo é OUTRO (gémeo de PlayerFlow.swapOther no Android): procura um ficheiro cuja legenda de dentro bata com as do título (ou, sem legenda de dentro, cuja duração bata quando a deste
    /// não bate) e passa para ele. Thread principal; noOther = nenhuma
    func swapOther(subStarts: [[Int64]], ends: [Int64], fps: [Int], length: Int64, time: @escaping () -> Int64, swap: @escaping (FlowRequest) -> Void, noOther: @escaping () -> Void) {
        if x.bases.isEmpty || verSwitches >= PlayerFlow.maxVerSwitches || switches >= PlayerFlow.maxSwitches { noOther(); return }
        DispatchQueue.global(qos: .userInitiated).async { [self] in
            let found = SourceResolver.streams(bases: x.bases, type: isSeries ? "series" : "movie", videoId: videoId)
            let order = SourceVersion.otherVideoOrder(cur: cur, cands: found, triedIds: triedIds, triedUrls: triedUrls, catalogTitle: x.title, max: 12)
            let curFits = length <= 0 || SourceVersion.explainedByAnySub(length, ends, fps)
            var pick: EpisodeFlow.Src? = nil, byLen: EpisodeFlow.Src? = nil, from = 0
            while from < order.count && pick == nil {
                let lot = Array(order[from..<min(order.count, from + 4)])
                let v = probeOther(lot, subStarts, ends, fps)
                for (i, r) in v.enumerated() {
                    log?("vídeo errado: sonda \(from + i + 1) \(EpisodeFlow.height(lot[i]))p -> " + (r == 2 ? "É O CERTO (legenda de dentro bate)" : r == 1 ? "duração bate, sem legenda de dentro" : r < 0 ? "também é outro vídeo" : "não se sabe"))
                    if r == 2 && pick == nil { pick = lot[i] }
                    if r == 1 && byLen == nil && !curFits { byLen = lot[i] }
                }
                from += 4
            }
            let p0 = pick ?? byLen
            log?("vídeo errado: \(found.count) fontes, \(order.count) a experimentar, escolhida=\(p0.map { $0.addon + " | " + $0.filename } ?? "nenhuma")")
            DispatchQueue.main.async {
                guard let p = p0 else { noOther(); return }
                swap(.versionSwap(src: p, posMs: time(), switches: self.switches + 1, verSwitches: self.verSwitches + 1,
                                  triedIds: Array(self.triedIds) + [EpisodeFlow.identity(p)], triedUrls: Array(self.triedUrls) + [p.url]))
            }
        }
    }

    /// 2 = a legenda de dentro bate com uma do título; 1 = sem legenda de dentro, mas a duração bate; 0 = não se sabe; -1 = também é outro vídeo
    private func probeOther(_ lot: [EpisodeFlow.Src], _ subStarts: [[Int64]], _ ends: [Int64], _ fps: [Int]) -> [Int] {
        let box = AudioBox<[Int]>([Int](repeating: 0, count: lot.count)), boxLock = NSLock(), group = DispatchGroup()
        let end = Date().addingTimeInterval(9)
        for (i, c) in lot.enumerated() {
            group.enter()
            DispatchQueue.global(qos: .userInitiated).async {
                defer { group.leave() }
                guard let u = URL(string: c.url), let es = EmbeddedSubs.source(for: u) else { return }
                let o = EmbeddedSubs.foreignStarts(source: es, cancelled: { Date() > end }, deadline: end, log: { _ in })
                es.close()
                var r = 0
                if let st = o.starts, st.count >= 100 { r = subStarts.contains { SubtitleAlign.align(st, $0).ok() } ? 2 : -1 }
                else {
                    let d = SourceProbe.duration(key: EpisodeFlow.identity(c), url: c.url, total: max(0.3, end.timeIntervalSinceNow))
                    if d >= SourceVersion.minRealMs && SourceVersion.explainedByAnySub(d, ends, fps) { r = 1 }
                }
                boxLock.lock(); var v = box.value; v[i] = r; box.value = v; boxLock.unlock()
            }
        }
        _ = group.wait(timeout: .now() + 10.5)
        boxLock.lock(); defer { boxLock.unlock() }
        return box.value
    }

    /// as 4 primeiras da ordem, sondadas em paralelo pelo cabeçalho (até ~144 KiB cada, 4 s no total): a primeira cuja duração bate com o catálogo ganha; as de duração desconhecida só
    /// valem se nenhuma bateu. Bloqueia: fora da thread principal
    private func probeAndPick(_ ranked: [EpisodeFlow.Src], _ exp: Int64, strict: Bool = false) -> EpisodeFlow.Src? {
        let top = Array(ranked.prefix(4))
        if top.isEmpty { return nil }
        let box = AudioBox<[Int64]>([Int64](repeating: 0, count: top.count))
        let boxLock = NSLock()   // ler e escrever a lista é uma operação só: sem isto uma sonda apagava o resultado de outra
        let group = DispatchGroup()
        for (i, c) in top.enumerated() {
            group.enter()
            DispatchQueue.global(qos: .utility).async {
                let d = SourceProbe.duration(key: EpisodeFlow.identity(c), url: c.url, total: 3.5)
                boxLock.lock(); var v = box.value; v[i] = d; box.value = v; boxLock.unlock()
                group.leave()
            }
        }
        _ = group.wait(timeout: .now() + 4)
        let dur = box.value
        var unknown: EpisodeFlow.Src? = nil
        for (i, c) in top.enumerated() {
            let fit = SourceVersion.fitExpected(dur[i], exp)
            log?("sonda: fonte \(i + 1) duração=\(dur[i] / 1000) s (" + (fit > 0 ? "bate" : fit < 0 ? "outra versão" : "desconhecida") + ")")
            if SubtitlePre.swapTargetOk(fit) { return c }
            if fit == 0 && unknown == nil { unknown = c }
        }
        return strict ? nil : unknown
    }

    /// vale a pena pedir o link de novo ao addon antes de refazer a ligação?
    func shouldRefresh(rebuilds: Int, why: String) -> Bool {
        return !x.bases.isEmpty && refreshes < PlayerFlow.maxRefresh && (rebuilds >= 2 || why.contains("erro") || why.contains("fechada") || why.contains("parou"))
    }

    /// o link do mesmo arquivo, renovado pelo addon (bloqueia até ~8 s: chamar fora da thread principal); nil = fica o mesmo
    func refreshedUrl() -> String? {
        guard refreshes < PlayerFlow.maxRefresh else { return nil }
        refreshes += 1
        let found = SourceResolver.streams(bases: x.bases, type: isSeries ? "series" : "movie", videoId: videoId, total: 8)
        if let r = EpisodeFlow.refresh(cur: cur, cands: found), r.url != cur.url {
            log?("recuperação: o addon deu um link novo para o mesmo arquivo (\(r.filename))")
            cur.url = r.url
            triedUrls.insert(r.url)
            return r.url
        }
        log?("recuperação: o addon não deu link novo (\(found.count) fontes)")
        return nil
    }
}
