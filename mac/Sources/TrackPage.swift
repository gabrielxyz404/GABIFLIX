import Cocoa

/// A página das legendas e a do áudio: por cima do filme, a língua à esquerda e as versões dela à direita; nas legendas, em baixo, o acerto do tempo.
/// Só desenha o que o leitor lhe dá (Model) e avisa do que se carregou. Rato ou setas + Return; Esc fecha.
final class TrackPage: NSView {
    struct Row: Equatable { var title: String; var note = ""; var on = false }
    struct Model: Equatable {
        var subtitles = false
        var langs: [Row] = [], versions: [Row] = []
        var empty = ""                  // o que dizer sem versões
        var status = "", canAdjust = false, delay = ""
        var translate: String?, translateOn = true
    }
    enum Action { case lang(Int), version(Int), sync, translate, size(Int), delay(Int), reset, report, close }
    var onAction: ((Action) -> Void)?
    private var model = Model()
    private var items: [PageItem] = []
    private var focused: Int?           // com as setas; nil = ninguém (só rato)
    private var lists: [NSScrollView] = [], guide: NSLayoutGuide?
    private var statusLabel: NSTextField?, delayItem: PageItem?

    override init(frame: NSRect) {
        super.init(frame: frame)
        wantsLayer = true
        layer?.backgroundColor = NSColor(red: 10 / 255, green: 10 / 255, blue: 14 / 255, alpha: 0.95).cgColor
        setAccessibilityElement(true)
        setAccessibilityRole(.group)
    }
    required init?(coder: NSCoder) { fatalError("não usado") }

    override func mouseDown(with event: NSEvent) {}
    override func scrollWheel(with event: NSEvent) {}
    override func acceptsFirstMouse(for event: NSEvent?) -> Bool { true }

    /// redesenha só se alguma coisa mudou; o estado e o tempo mudam no sítio (um botão que se está a segurar não pode desaparecer)
    func show(_ m: Model) {
        guard m != model || items.isEmpty else { return }
        var same = m
        same.status = model.status; same.delay = model.delay
        let light = same == model && !items.isEmpty
        if !light {
            let tops = m.subtitles == model.subtitles ? lists.map { $0.contentView.bounds.origin } : [], key = focused.flatMap { $0 < items.count ? items[$0].key : nil }
            model = m
            build()
            layoutSubtreeIfNeeded()
            for (l, t) in zip(lists, tops) { l.contentView.scroll(to: t); l.reflectScrolledClipView(l.contentView) }
            focused = key.flatMap { k in items.firstIndex { $0.key == k } }
            paintFocus()
        }
        model = m
        statusLabel?.stringValue = m.status
        delayItem?.title = m.delay
    }

    private func add(_ i: PageItem, _ a: Action) -> PageItem { i.onTap = { [weak self] in self?.onAction?(a) }; items.append(i); return i }
    private func label(_ s: String, _ size: CGFloat, _ color: NSColor) -> NSTextField {
        let t = NSTextField(labelWithString: s)
        t.font = .systemFont(ofSize: size, weight: .medium); t.textColor = color; t.lineBreakMode = .byTruncatingTail
        t.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
        return t
    }
    private func column(_ rows: [NSView]) -> NSStackView {
        let s = NSStackView(views: rows)
        s.orientation = .vertical; s.spacing = 2; s.alignment = .leading
        for r in rows { r.widthAnchor.constraint(equalTo: s.widthAnchor).isActive = true }
        return s
    }
    /// uma coluna que anda quando não cabe
    private func list(_ rows: [NSView]) -> NSScrollView {
        let c = column(rows), doc = Flipped(), l = NSScrollView()
        l.drawsBackground = false; l.hasVerticalScroller = true; l.scrollerStyle = .overlay; l.autohidesScrollers = true
        doc.addSubview(c)
        l.documentView = doc
        for v in [c, doc, l] as [NSView] { v.translatesAutoresizingMaskIntoConstraints = false }
        NSLayoutConstraint.activate([doc.leadingAnchor.constraint(equalTo: l.contentView.leadingAnchor), doc.topAnchor.constraint(equalTo: l.contentView.topAnchor), doc.widthAnchor.constraint(equalTo: l.contentView.widthAnchor),
                                     c.leadingAnchor.constraint(equalTo: doc.leadingAnchor), c.trailingAnchor.constraint(equalTo: doc.trailingAnchor), c.topAnchor.constraint(equalTo: doc.topAnchor), c.bottomAnchor.constraint(equalTo: doc.bottomAnchor)])
        lists.append(l)
        return l
    }
    private final class Flipped: NSView { override var isFlipped: Bool { true } }

    private func build() {
        subviews.forEach { $0.removeFromSuperview() }
        if let g = guide { removeLayoutGuide(g) }
        items = []; lists = []; statusLabel = nil; delayItem = nil
        let grey = NSColor(white: 0.62, alpha: 1), m = model
        let hl = label(Textos.t("Língua"), 15, grey), hv = label(Textos.t("Versão"), 15, grey)
        let langs = list(m.langs.enumerated().map { add(PageItem(.row, $1.title, note: $1.note, on: $1.on, key: "l\($1.title)"), .lang($0)) })
        let vers: [NSView] = m.versions.isEmpty ? [label("   " + m.empty, 16, NSColor(white: 0.72, alpha: 1))] : m.versions.enumerated().map { add(PageItem(.row, $1.title, note: $1.note, on: $1.on, key: "v\($0)"), .version($0)) }
        let versions = list(vers)
        for v in [hl, hv, langs, versions] as [NSView] { v.translatesAutoresizingMaskIntoConstraints = false; addSubview(v) }

        let g = NSLayoutGuide()
        addLayoutGuide(g); guide = g
        let wide = g.widthAnchor.constraint(equalToConstant: 920); wide.priority = .defaultHigh
        var cs = [g.centerXAnchor.constraint(equalTo: centerXAnchor), wide, g.widthAnchor.constraint(lessThanOrEqualTo: widthAnchor, constant: -64),
                  g.topAnchor.constraint(equalTo: topAnchor, constant: 64), g.bottomAnchor.constraint(equalTo: bottomAnchor, constant: -34),
                  hl.leadingAnchor.constraint(equalTo: g.leadingAnchor, constant: 16), hl.topAnchor.constraint(equalTo: g.topAnchor),
                  langs.leadingAnchor.constraint(equalTo: g.leadingAnchor), langs.topAnchor.constraint(equalTo: hl.bottomAnchor, constant: 8), langs.widthAnchor.constraint(equalToConstant: 230),
                  langs.bottomAnchor.constraint(equalTo: versions.bottomAnchor),
                  hv.leadingAnchor.constraint(equalTo: versions.leadingAnchor, constant: 16), hv.topAnchor.constraint(equalTo: g.topAnchor),
                  versions.leadingAnchor.constraint(equalTo: langs.trailingAnchor, constant: 40), versions.trailingAnchor.constraint(equalTo: g.trailingAnchor), versions.topAnchor.constraint(equalTo: hv.bottomAnchor, constant: 8)]
        var corner: [NSView] = []
        if m.subtitles {
            let st = label(m.status, 14, NSColor(white: 0.78, alpha: 1)); statusLabel = st
            let sync = add(PageItem(.pill, Textos.t("Acertar com o som"), key: "sync"), .sync); sync.enabled = m.canAdjust
            var left: [NSView] = [sync]
            if let t = m.translate { let b = add(PageItem(.pill, Textos.t(t), key: "tr"), .translate); b.enabled = m.translateOn; left.append(b) }
            let minus = add(PageItem(.round, "\u{2212}", key: "d-"), .delay(-100)), plus = add(PageItem(.round, "+", key: "d+"), .delay(100)), value = add(PageItem(.quiet, m.delay, key: "d0"), .reset)
            for (b, d) in [(minus, -100), (plus, 100)] { b.enabled = m.canAdjust; b.onRepeat = { [weak self] k in self?.onAction?(.delay(d * k)) } }
            delayItem = value
            value.toolTip = Textos.t("Repor"); value.setAccessibilityLabel(Textos.t("Repor") + ", " + m.delay)
            minus.setAccessibilityLabel(Textos.t("Legenda mais cedo")); plus.setAccessibilityLabel(Textos.t("Legenda mais tarde"))
            let smaller = add(PageItem(.round, "\u{2212}", key: "z-"), .size(-1)), bigger = add(PageItem(.round, "+", key: "z+"), .size(1))
            smaller.setAccessibilityLabel(Textos.t("Letra") + " \u{2212}"); bigger.setAccessibilityLabel(Textos.t("Letra") + " +")
            let spacer = NSView(); spacer.setContentHuggingPriority(.init(1), for: .horizontal)
            let foot = NSStackView(views: left + [spacer, label(Textos.t("Letra"), 14, grey), smaller, bigger, label(Textos.t("Tempo"), 14, grey), minus, value, plus])
            foot.spacing = 9
            for v in foot.arrangedSubviews where v is NSTextField { v.setContentCompressionResistancePriority(.defaultHigh, for: .horizontal) }
            for v in [st, foot] as [NSView] { v.translatesAutoresizingMaskIntoConstraints = false; addSubview(v) }
            cs += [foot.leadingAnchor.constraint(equalTo: g.leadingAnchor), foot.trailingAnchor.constraint(equalTo: g.trailingAnchor), foot.bottomAnchor.constraint(equalTo: g.bottomAnchor),
                   st.leadingAnchor.constraint(equalTo: g.leadingAnchor, constant: 16), st.trailingAnchor.constraint(equalTo: g.trailingAnchor), st.bottomAnchor.constraint(equalTo: foot.topAnchor, constant: -14),
                   versions.bottomAnchor.constraint(equalTo: st.topAnchor, constant: -10)]
            corner.append(add(PageItem(.quiet, Textos.t("Reportar um problema…"), key: "r"), .report))
        } else { cs.append(versions.bottomAnchor.constraint(equalTo: g.bottomAnchor)) }
        let x = add(PageItem(.round, "✕", key: "x"), .close)
        x.setAccessibilityLabel(Textos.t("Fechar"))
        corner.append(x)
        let cr = NSStackView(views: corner)
        cr.translatesAutoresizingMaskIntoConstraints = false
        addSubview(cr)
        cs += [cr.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -24), cr.topAnchor.constraint(equalTo: topAnchor, constant: 34)]
        NSLayoutConstraint.activate(cs)
    }

    // ---------- teclas ----------
    func key(_ e: NSEvent) -> Bool {
        let d: (CGFloat, CGFloat)
        switch e.keyCode {
        case 53: onAction?(.close); return true
        case 36, 76, 49: if let f = focused, f < items.count, items[f].enabled { items[f].onTap?() }; return true
        case 123: d = (-1, 0)
        case 124: d = (1, 0)
        case 125: d = (0, -1)   // y cresce para cima
        case 126: d = (0, 1)
        default: return true
        }
        guard let f = focused, f < items.count else {
            focused = items.lastIndex { $0.kind == .row && $0.on } ?? items.indices.first
            paintFocus(); return true
        }
        func mid(_ i: PageItem) -> NSRect { i.convert(i.bounds, to: self) }
        let a = mid(items[f])
        var best: Int?, far = CGFloat.greatestFiniteMagnitude
        for (i, it) in items.enumerated() where i != f && it.enabled {
            let b = mid(it), dx = b.midX - a.midX, dy = b.midY - a.midY, go = dx * d.0 + dy * d.1, side = abs(d.0 != 0 ? dy : dx)
            if d.0 != 0 ? (d.0 > 0 ? b.minX < a.maxX : b.maxX > a.minX) : go < 4 { continue }
            if go + side * 2 < far { far = go + side * 2; best = i }
        }
        if let b = best { focused = b; paintFocus(); if items[b].enclosingScrollView != nil { items[b].scrollToVisible(items[b].bounds) } }
        return true
    }
    private func paintFocus() { for (i, it) in items.enumerated() { it.focusRing = i == focused } }

    // ---------- só nos testes ----------
    var dump: String { items.map { ($0.on ? "[x] " : "") + $0.title + ($0.note.isEmpty ? "" : " (\($0.note))") + ($0.enabled ? "" : " (desativado)") }.joined(separator: " | ") }
    var focusTitle: String { focused.map { $0 < items.count ? items[$0].title : "-" } ?? "-" }
    func click(_ prefix: String) -> Bool { guard let i = items.first(where: { ($0.key == prefix || $0.title.hasPrefix(prefix)) && $0.enabled }) else { return false }; i.onTap?(); return true }
}

/// uma linha ou um botão da página
final class PageItem: NSView {
    enum Kind { case row, pill, quiet, round }
    let kind: Kind, note: String, on: Bool, key: String
    var title: String { didSet { text.stringValue = title } }
    private let text: NSTextField
    var onTap: (() -> Void)?
    var onRepeat: ((Int) -> Void)?      // segurar repete, cada vez mais depressa
    var enabled = true { didSet { alphaValue = enabled ? 1 : 0.45 } }
    var focusRing = false { didSet { paint() } }
    private var hover = false, timer: Timer?, held = false

    init(_ kind: Kind, _ title: String, note: String = "", on: Bool = false, key: String) {
        self.kind = kind; self.title = title; self.note = note; self.on = on; self.key = key
        text = NSTextField(labelWithString: title)
        super.init(frame: .zero)
        translatesAutoresizingMaskIntoConstraints = false
        wantsLayer = true
        layer?.cornerRadius = 20
        let t = text
        t.font = .systemFont(ofSize: kind == .round ? 18 : 16, weight: on ? .semibold : .medium)
        t.textColor = kind == .quiet && !key.hasPrefix("d") ? NSColor(white: 0.62, alpha: 1) : on || kind != .row ? .white : NSColor(white: 0.89, alpha: 1)
        t.lineBreakMode = .byTruncatingTail
        t.translatesAutoresizingMaskIntoConstraints = false
        addSubview(t)
        var cs = [heightAnchor.constraint(equalToConstant: 40), t.centerYAnchor.constraint(equalTo: centerYAnchor)]
        switch kind {
        case .row:
            t.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
            let n = NSTextField(labelWithString: note)
            n.font = .systemFont(ofSize: 14); n.textColor = NSColor(white: 0.62, alpha: 1)
            n.translatesAutoresizingMaskIntoConstraints = false
            addSubview(n)
            cs += [t.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 44), n.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -18), n.centerYAnchor.constraint(equalTo: centerYAnchor),
                   t.trailingAnchor.constraint(lessThanOrEqualTo: n.leadingAnchor, constant: -10)]
            if on {
                let c = CAShapeLayer(), p = CGMutablePath()
                p.addLines(between: [CGPoint(x: 17, y: 20), CGPoint(x: 22, y: 14.5), CGPoint(x: 32, y: 26)])
                c.path = p; c.fillColor = nil; c.strokeColor = NSColor(red: 229 / 255, green: 35 / 255, blue: 58 / 255, alpha: 1).cgColor; c.lineWidth = 2.6; c.lineCap = .round; c.lineJoin = .round
                layer?.addSublayer(c)
            }
        case .round: cs += [widthAnchor.constraint(equalToConstant: 40), t.centerXAnchor.constraint(equalTo: centerXAnchor)]
        case .pill, .quiet: cs += [t.leadingAnchor.constraint(equalTo: leadingAnchor, constant: kind == .pill ? 20 : 12), t.trailingAnchor.constraint(equalTo: trailingAnchor, constant: kind == .pill ? -20 : -12)]
        }
        NSLayoutConstraint.activate(cs)
        setAccessibilityElement(true)
        setAccessibilityRole(.button)
        setAccessibilityLabel(note.isEmpty ? title : title + ", " + note)
        setAccessibilitySelected(on)
        paint()
    }
    required init?(coder: NSCoder) { fatalError("não usado") }

    private func paint() {
        let base: CGFloat = kind == .row ? (on ? 0.15 : 0) : kind == .quiet ? 0 : 0.13
        layer?.backgroundColor = NSColor(white: 1, alpha: hover ? base + 0.1 : base).cgColor
        layer?.borderWidth = focusRing ? 2 : 0
        layer?.borderColor = NSColor.white.cgColor
    }
    override func updateTrackingAreas() {
        super.updateTrackingAreas()
        trackingAreas.forEach(removeTrackingArea)
        addTrackingArea(NSTrackingArea(rect: bounds, options: [.mouseEnteredAndExited, .activeInKeyWindow, .inVisibleRect], owner: self))
    }
    override func mouseEntered(with event: NSEvent) { hover = true; paint() }
    override func mouseExited(with event: NSEvent) { hover = false; paint() }
    override func hitTest(_ point: NSPoint) -> NSView? { super.hitTest(point) == nil ? nil : self }
    override func acceptsFirstMouse(for event: NSEvent?) -> Bool { true }
    override func mouseDown(with event: NSEvent) {
        held = false
        guard enabled, let r = onRepeat else { return }
        let start = Date()
        timer = Timer.scheduledTimer(withTimeInterval: 0.4, repeats: false) { [weak self] _ in
            self?.timer = Timer.scheduledTimer(withTimeInterval: 0.15, repeats: true) { [weak self] _ in
                self?.held = true
                let s = Date().timeIntervalSince(start)
                r(s < 1.5 ? 1 : s < 3 ? 3 : s < 5 ? 10 : 30)
            }
        }
    }
    override func mouseUp(with event: NSEvent) {
        timer?.invalidate(); timer = nil
        if enabled, !held, bounds.contains(convert(event.locationInWindow, from: nil)) { onTap?() }
    }
    override func viewWillMove(toWindow w: NSWindow?) { super.viewWillMove(toWindow: w); if w == nil { timer?.invalidate(); timer = nil } }
    override func accessibilityPerformPress() -> Bool { guard enabled else { return false }; onTap?(); return true }
}
