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
    static let btnPicker = "Escolher outra fonte"
    static let btnKeep = "Continuar"
    static let showSeconds = 12.0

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
