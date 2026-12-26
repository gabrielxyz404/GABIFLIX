import Foundation

/// «Esta fonte está lenta»: lógica pura (sem VLC nem janelas), as MESMAS regras de android/.../SlowSource.java. Se mudar uma, mude a outra.

/// Conta as paragens por falta de dados a meio do filme e decide, uma vez, se vale a pena avisar.
/// Chamado a cada tick (~0,4 s) com «parado» (o tempo não avança) e «ignorar» (arranque, logo a seguir a um salto do utilizador, pausa):
/// o que acontece em «ignorar» nunca conta. Avisa se na janela dos últimos 180 s houve ≥ 3 paragens ou ≥ 10 s parado no total.
struct SlowDetector {
    static let windowS = 180.0, minStops = 3, minStalledS = 10.0
    private(set) var warned = false
    private(set) var stopsTotal = 0
    private(set) var stalledTotalS = 0.0
    private var stops: [(start: Double, end: Double)] = []
    private var open: Double? = nil
    private var last = 0.0

    /// agora em segundos (qualquer origem monótona); devolve true UMA vez, no instante em que o aviso passa a justificar-se
    mutating func tick(now: Double, stalled: Bool, ignore: Bool) -> Bool {
        let dt = last > 0 ? max(0, min(now - last, 2.0)) : 0
        last = now
        if ignore {
            if let o = open { stops.append((o, now)); open = nil }
            return false
        }
        if stalled {
            if open == nil { open = now; stopsTotal += 1 }
            stalledTotalS += dt
        } else if let o = open {
            stops.append((o, now)); open = nil
        }
        stops.removeAll { $0.end < now - SlowDetector.windowS }
        if warned { return false }
        let from = now - SlowDetector.windowS
        var n = 0
        var secs = 0.0
        for s in stops {
            n += 1
            secs += max(0, s.end - max(s.start, from))
        }
        if let o = open { n += 1; secs += max(0, now - max(o, from)) }
        if n >= SlowDetector.minStops || secs >= SlowDetector.minStalledS {
            warned = true
            return true
        }
        return false
    }
}

enum SlowSource {
    /// o rótulo da posição do botão de troca conforme haja ou não fonte mais leve
    static let titleWarn = "Esta fonte está lenta"
    static let btnLighter = "Trocar para uma mais leve"
    static let btnSamePrefix = "Trocar para outra fonte "
    static let btnPicker = "Escolher outra fonte"
    static let btnKeep = "Continuar"
    static let showSeconds = 12.0

    enum StartStep { case wait, search, show, swap }

    /// o filme ainda não abriu: aos 10 s procura outra fonte em segundo plano, aos 15 s mostra o aviso e aos 25 s troca sozinho, só por outra da MESMA resolução
    /// (nunca desce sem a pessoa mandar). waited = segundos à espera do primeiro quadro; found = o que se achou (nil = ainda não respondeu)
    static func startStep(waited: Double, asked: Bool, found: Choice?, shown: Bool) -> StartStep {
        guard asked else { return waited >= 10 ? .search : .wait }
        guard let f = found else { return .wait }
        if waited >= 25, f.src != nil, f.kind == .same { return .swap }
        return !shown && waited >= 15 ? .show : .wait
    }

    /// ordem de preferência por altura: 1080p primeiro, nunca 720p se houver 1080p
    static func heightRank(_ h: Int) -> Int {
        switch h {
        case 1080: return 5
        case 1440: return 4
        case 2160: return 3
        case 720: return 2
        case 0: return 1
        default: return 0
        }
    }

    /// a fonte mais leve do mesmo título/episódio (cands vêm do mesmo videoId). nil = nenhuma mais leve (o botão passa a «Escolher outra fonte»).
    /// Mais leve = com tamanhos conhecidos dos dois lados, pelo menos 20 % menor; sem tamanho, de resolução menor. Entre as mais leves: 1080p primeiro,
    /// o mesmo addon/serviço, e dentro disso a maior que ainda caiba em 60 % da atual (e ≥ 700 MB); se nenhuma, a mais pequena.
    static func lighter(cur: EpisodeFlow.Src, cands: [EpisodeFlow.Src], triedIds: Set<String>, triedUrls: Set<String>) -> EpisodeFlow.Src? {
        let ch = EpisodeFlow.height(cur)
        let curId = EpisodeFlow.identity(cur)
        let minIdeal: Int64 = 700 * 1024 * 1024
        var best: EpisodeFlow.Src? = nil
        var bestKey: [Int64] = []
        for c in cands {
            if c.url.isEmpty || c.url == cur.url || triedUrls.contains(c.url) { continue }
            let id = EpisodeFlow.identity(c)
            if id == curId || triedIds.contains(id) { continue }
            let h = EpisodeFlow.height(c)
            var light = false
            if cur.size > 0 && c.size > 0 { light = c.size * 10 <= cur.size * 8 }
            else if ch > 0 && h > 0 { light = h < ch }
            if !light { continue }
            let ideal = cur.size > 0 && c.size >= minIdeal && c.size * 10 <= cur.size * 6
            let sizeKey: Int64 = ideal ? c.size : (c.size > 0 ? -c.size : 0)
            let key: [Int64] = [Int64(heightRank(h)), c.addon == cur.addon ? 1 : 0, ideal ? 1 : 0, sizeKey]
            if best == nil || bestKey.lexicographicallyPrecedes(key) { best = c; bestKey = key }
        }
        return best
    }

    /// o que o botão vai fazer: same = outra fonte da mesma resolução; lighter = desce (mais leve); none = «Escolher outra fonte»
    enum ChoiceKind { case same, lighter, none }
    struct Choice {
        var src: EpisodeFlow.Src?
        var kind: ChoiceKind
    }

    /// «4K» / «1080p» (o texto do botão e do relatório)
    static func resLabel(_ h: Int) -> String { h >= 2160 ? "4K" : "\(h)p" }

    /// o texto do botão conforme o que vai acontecer; curHeight = altura da fonte atual
    static func buttonText(_ c: Choice?, curHeight: Int) -> String {
        guard let c = c, c.src != nil else { return btnPicker }
        return c.kind == .same ? btnSamePrefix + resLabel(curHeight) : btnLighter
    }

    /// o texto do relatório: «mesma resolucao 2160p» / «mais leve» / «página de fontes»
    static func reportText(_ c: Choice?, curHeight: Int) -> String {
        guard let c = c, c.src != nil else { return "página de fontes" }
        return c.kind == .same ? "mesma resolucao \(curHeight)p" : "mais leve"
    }

    /// «tamanho bom» por resolução (GB), como a página de fontes (ui/js/fontes.js sizeFit): 4K 15–40, 1080p 4–15, 720p 0,6–4
    private static func goodGb(_ h: Int) -> (Double, Double) {
        if h >= 1440 { return (15, 40) }
        if h >= 1080 { return (4, 15) }
        if h >= 720 { return (0.6, 4) }
        return (0, 1e9)
    }

    /// Regra nova: primeiro OUTRA fonte da MESMA resolução (outra identidade, não tentada, outro link); entre elas: já em cache no debrid (a mesma marca
    /// que SourceVersion.debridBonus lê: [RD+]/[TB+]/⚡/cached), outro ficheiro antes do mesmo ficheiro noutro serviço, outro addon antes do mesmo,
    /// e por tamanho: mais leve que a atual dentro do «tamanho bom», depois qualquer menor, depois o resto. Só sem nenhuma assim, cai em `lighter`
    /// (resolução menor); sem nada, .none («Escolher outra fonte»).
    static func choose(cur: EpisodeFlow.Src, cands: [EpisodeFlow.Src], triedIds: Set<String>, triedUrls: Set<String>) -> Choice {
        let ch = EpisodeFlow.height(cur)
        let curId = EpisodeFlow.identity(cur)
        let curFile = cur.filename.trimmingCharacters(in: .whitespaces).lowercased()
        let good = goodGb(ch)
        var best: EpisodeFlow.Src? = nil
        var bestKey: [Int64] = []
        if ch > 0 {
            for c in cands {
                if c.url.isEmpty || c.url == cur.url || triedUrls.contains(c.url) { continue }
                let id = EpisodeFlow.identity(c)
                if id == curId || triedIds.contains(id) { continue }
                if EpisodeFlow.height(c) != ch { continue }
                let cached = SourceVersion.debridBonus(c) >= 60
                let otherFile = c.filename.trimmingCharacters(in: .whitespaces).lowercased() != curFile
                let otherAddon = c.addon != cur.addon
                let gb = Double(c.size) / 1_073_741_824.0
                let lighterSz = cur.size > 0 && c.size > 0 && c.size < cur.size
                let tier: Int64 = lighterSz && gb >= good.0 && gb <= good.1 ? 2 : (lighterSz ? 1 : 0)
                let sizeKey: Int64 = tier > 0 ? c.size : (c.size > 0 ? -c.size : Int64.min / 2)
                let key: [Int64] = [cached ? 1 : 0, otherFile ? 1 : 0, otherAddon ? 1 : 0, tier, sizeKey]
                if best == nil || bestKey.lexicographicallyPrecedes(key) { best = c; bestKey = key }
            }
        }
        if let b = best { return Choice(src: b, kind: .same) }
        if let l = lighter(cur: cur, cands: cands, triedIds: triedIds, triedUrls: triedUrls) { return Choice(src: l, kind: .lighter) }
        return Choice(src: nil, kind: .none)
    }

    // ---------- a linha «rede:» dos relatórios ----------

    /// «58,3 GB» / «700 MB» / «?»
    static func sizeText(_ bytes: Int64) -> String {
        if bytes <= 0 { return "?" }
        let gb = Double(bytes) / 1_073_741_824.0
        if gb >= 1 { return pt(gb) + " GB" }
        return String(Int((Double(bytes) / 1_048_576.0).rounded())) + " MB"
    }

    private static func pt(_ v: Double) -> String { String(format: "%.1f", v).replacingOccurrences(of: ".", with: ",") }

    /// débito médio do vídeo (Mbps) = tamanho × 8 / duração; 0 = não se sabe
    static func videoMbps(sizeBytes: Int64, durationMs: Int64) -> Double {
        if sizeBytes <= 0 || durationMs <= 0 { return 0 }
        return Double(sizeBytes) * 8.0 / (Double(durationMs) / 1000.0) / 1_000_000.0
    }

    /// download medido em Mbps; <= 0 = não se sabe. Nunca leva endereços: só números.
    static func redeLine(sizeBytes: Int64, durationMs: Int64, width: Int, height: Int, downloadMbps: Double, stops: Int, stalledS: Int) -> String {
        let v = videoMbps(sizeBytes: sizeBytes, durationMs: durationMs)
        var s = "rede: ficheiro=\(sizeText(sizeBytes)) video=\(width)x\(height)"
        s += " debito_video=" + (v > 0 ? "\(Int(v.rounded())) Mbps" : "?")
        s += " download=" + (downloadMbps > 0 ? "\(Int(downloadMbps.rounded())) Mbps" : "?")
        s += " paragens=\(stops) parado_s=\(stalledS)"
        if v > 0 && downloadMbps > 0 {
            s += downloadMbps < v * 1.1 ? " → a fonte é mais pesada do que a ligação" : " → a ligação chega para o vídeo"
        } else if stops > 0 {
            s += " → sem dados para comparar a ligação com o vídeo"
        }
        return s
    }
}

/// Decide quando a linha de estado entra no registo do leitor (anel de 300 linhas, vai no REPORTE): só se algo mudou ou passaram 10 s.
struct StatusLogGate {
    static let heartbeatS = 10.0
    private var lastKey = ""
    private var lastAt = -1.0e9
    /// true = escrever agora; `key` é o resumo barato do estado (estado, faixas, legendas), sem o tempo
    mutating func shouldLog(key: String, now: Double) -> Bool {
        if key != lastKey || now - lastAt >= StatusLogGate.heartbeatS {
            lastKey = key
            lastAt = now
            return true
        }
        return false
    }
}
