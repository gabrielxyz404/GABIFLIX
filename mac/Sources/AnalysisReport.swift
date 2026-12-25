// Relatório anônimo de CADA tentativa de sincronização da legenda (botão Sincronizar e análise automática), igual ao ANALISE do Android
// (CrashReporter.analise): vai para o mesmo tópico do ntfy. Leva só números e rótulos: resultado, motivo, escala, deslocamento, z, origem da legenda
// (embutida/externa), pistas de fps, tipo de fluxo (http/local/arquivo, nunca o endereço), duração e a versão do app.
// Nada de título, endereço completo, nome de arquivo, nome do usuário ou do computador: endereços e nomes de arquivo que apareçam num texto viram "<url>" / "<arquivo>".
import Foundation

enum AnalysisReport {
    /// tópico público antigo: continua a ser usado enquanto o dono não configurar um destino privado (FRAMEPLAY_REPORT_URL na montagem, ver tools/relatorios/LEIAME.md)
    static let legacyTopic = "https://frameplay-relatorios.frameplay-casa.workers.dev"   // servidor de relatórios do dono (Cloudflare, só escreve)
    static var topic: String {
        if let v = Bundle.main.infoDictionary?["FPReportURL"] as? String, v.hasPrefix("https://") { return v }
        return legacyTopic
    }
    /// token só de escrita do destino privado (opcional)
    private static var reportToken: String { (Bundle.main.infoDictionary?["FPReportToken"] as? String) ?? "" }
    /** registro do app (só nos testes vai a algum lugar) */
    static var log: ((String) -> Void)?
    /// língua das legendas do título aberto (pt|de|en|es|fr|it): vai no relatório ANALISE como lingua=...
    static var subLang = "pt"
    /// o perfil em uso no leitor: id curto (nunca o nome nem o email) e a língua do áudio dele; "-" = sem perfil/sem língua
    static var perfil = "-", audioLang = "-"
    /** só nos testes (FP_NO_REPORT=1): o relatório vai só para o registro, não para o ntfy */
    /// compilações de teste (versão 0.x ou aberta com --gf-test…) também não enviam: enchiam o servidor do dono. Com FP_REPORT_URL (servidor local da prova) enviam sempre
    private static let offline: Bool = {
        let env = ProcessInfo.processInfo.environment
        if let u = env["FP_REPORT_URL"], !u.isEmpty { return false }
        let v = env["FP_NO_REPORT"] ?? ""
        return v == "1" || v == "true" || displayVersion().hasPrefix("0.") || CommandLine.arguments.contains { $0.hasPrefix("--gf-test") }
    }()
    /** só nos testes: o resultado do último envio ("HTTP 200"), para a prova ver que chegou */
    private(set) static var lastStatus = ""

    /// para diagnóstico (relatórios, logs): "2.0 (build 46)"
    static func appVersion() -> String {
        let v = (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String) ?? "?"
        let b = (Bundle.main.infoDictionary?["CFBundleVersion"] as? String) ?? ""
        return b.isEmpty ? v : "\(v) (build \(b))"
    }
    /// o que o utilizador vê: "2.0"
    static func displayVersion() -> String {
        return (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String) ?? "?"
    }

    /** http / local (servidor de streaming na própria máquina) / arquivo: nunca o endereço */
    static func streamType(_ u: URL) -> String {
        if u.isFileURL { return "arquivo" }
        let host = (u.host ?? "").lowercased()
        let scheme = (u.scheme ?? "http").lowercased()
        if host == "127.0.0.1" || host == "localhost" || host == "::1" || host == "[::1]" || host.hasSuffix(".local") { return "local(" + scheme + ")" }
        return scheme == "https" ? "https" : "http"
    }

    /** a razão de fps que a escala lembra (a legenda de 25 fps num filme de 23,976 fps é a mais comum) */
    static func fpsHint(_ scale: Double) -> String {
        if abs(scale - 1.0) < 1e-6 { return "sem escala" }
        let known: [(Double, String)] = [(25.0 / 23.976, "25/23.976"), (23.976 / 25.0, "23.976/25"), (24.0 / 23.976, "24/23.976"), (23.976 / 24.0, "23.976/24"),
                                         (25.0 / 24.0, "25/24"), (24.0 / 25.0, "24/25")]
        for (v, n) in known where abs(scale - v) < 0.0008 { return n }
        return String(format: "outra(%.5f)", scale)
    }

    /// a limpeza é a de ReportSanitizer (a mesma do Android), aplicada aqui e outra vez no envio (post): nada sai sem passar por ela
    static func clean(_ s: String) -> String { ReportSanitizer.clean(SubtitleAddons.scrub(s)) }   // + as chaves dos addons da conta (SubtitleAddons.scrub)

    private static func osLine() -> String {
        let v = ProcessInfo.processInfo.operatingSystemVersion
        #if arch(arm64)
        let arch = "arm64"
        #else
        let arch = "x86_64"
        #endif
        return "Mac | macOS \(v.majorVersion).\(v.minorVersion).\(v.patchVersion) | \(arch)"
    }

    /** quem quiser saber o veredito de cada análise (fonte de outra versão): (origem, resultado, motivo, corpo do motor). Chamado na thread de quem envia; o ouvinte passa para a principal */
    static var onVerdict: ((String, String, String, String) -> Void)?

    /** o texto do relatório, já limpo (nada com endereço ou chave sai daqui); addonInfo = AnalysisAddons.section (pt_disponiveis, candidatas, nota por addon) */
    static func buildText(origin: String, result: String, reason: String, scale: Double, offsetMs: Double, z: Double, subSource: String, fpsHint: String,
                          url: URL, durationMs: Int, attempt: Int, engineBody: String, addonInfo: String = "") -> String {
        var b = "FramePlay \(appVersion()) | ANALISE | processo main\n"
        b += "Aparelho: \(osLine())\n"
        b += "origem=\(origin) tentativa=\(attempt)\n"
        b += "resultado=\(result)\n"
        b += "motivo=\(reason)\n"
        b += String(format: "escala=%.6f deslocamento_ms=%.0f z=%.1f\n", scale, offsetMs, z)
        b += "legenda=\(subSource) fps_dica=\(fpsHint)\n"
        b += "lingua=\(subLang)\n"
        b += "perfil=\(perfil) audio=\(audioLang)\n"
        b += addonInfo
        b += "fluxo=\(streamType(url)) duracao_s=\(durationMs / 1000)\n"
        if !engineBody.isEmpty { b += "\n" + engineBody }
        return clean(b)
    }

    /** monta e envia (numa fila de fundo); nunca bloqueia nem falha para quem chama */
    static func send(origin: String, result: String, reason: String, scale: Double, offsetMs: Double, z: Double, subSource: String, fpsHint: String,
                     url: URL, durationMs: Int, attempt: Int, engineBody: String, addonInfo: String = "") {
        onVerdict?(origin, result, reason, engineBody)
        let text = buildText(origin: origin, result: result, reason: reason, scale: scale, offsetMs: offsetMs, z: z, subSource: subSource, fpsHint: fpsHint,
                             url: url, durationMs: durationMs, attempt: attempt, engineBody: engineBody, addonInfo: addonInfo)
        if result == "arrancou" { log?("ANALISE: \(origin) arrancou (só no registo)"); return }   // só diz que começou; o que interessa é o fim
        if offline {
            log?("ANALISE (teste: não enviada)\n" + text)
            lastStatus = "offline"
            return
        }
        log?("ANALISE enfileirada (\(text.utf8.count) bytes)")
        enqueue(text)
        drain()
    }

    // ---- envio robusto: cada relatório fica guardado (UserDefaults) até o ntfy confirmar; 3 tentativas (0, 4 e 15 s) e, se a rede falhar, volta a tentar na próxima
    // vez que o app abre o player. Antes uma falha de rede perdia o relatório em silêncio (sem uma linha no registro).
    private static let pendingKey = "analysis-pending-1"
    private static let sendQueue = DispatchQueue(label: "frameplay.analysis-report", qos: .utility)
    private static let lock = NSLock()
    private static var draining = false

    /** endereço do ntfy; nos testes (FP_REPORT_URL) aponta para um servidor local que guarda o que recebe */
    private static var endpoint: URL {
        if let v = ProcessInfo.processInfo.environment["FP_REPORT_URL"], let u = URL(string: v), !v.isEmpty { return u }
        return URL(string: topic)!
    }

    private static func enqueue(_ text: String) {
        lock.lock(); defer { lock.unlock() }
        var a = UserDefaults.standard.stringArray(forKey: pendingKey) ?? []
        a.append(text)
        if a.count > 20 { a.removeFirst(a.count - 20) }
        UserDefaults.standard.set(a, forKey: pendingKey)
    }

    private static func pendingFirst() -> String? {
        lock.lock(); defer { lock.unlock() }
        return (UserDefaults.standard.stringArray(forKey: pendingKey) ?? []).first
    }

    private static func dropFirst() {
        lock.lock(); defer { lock.unlock() }
        var a = UserDefaults.standard.stringArray(forKey: pendingKey) ?? []
        if !a.isEmpty { a.removeFirst() }
        UserDefaults.standard.set(a, forKey: pendingKey)
    }

    /** relatórios que ficaram por enviar (rede em baixo): tenta de novo; chamado quando o player abre */
    static func flushPending() {
        if offline { return }
        drain()
    }

    private static func drain() {
        lock.lock()
        if draining { lock.unlock(); return }
        draining = true
        lock.unlock()
        sendQueue.async {
            defer { lock.lock(); draining = false; lock.unlock() }
            while let text = pendingFirst() {
                var ok = false
                for (i, wait) in [0.0, 4.0, 15.0].enumerated() {
                    if wait > 0 { Thread.sleep(forTimeInterval: wait) }
                    ok = post(text, attempt: i + 1)
                    if ok { break }
                }
                if !ok { log?("ANALISE ntfy: sem rede ou recusado; fica guardado e tento de novo quando o player abrir"); return }
                dropFirst()
            }
        }
    }

    /** POST de texto simples ao tópico; o ntfy transforma mensagens maiores que ~4 KB em anexo: divide em partes de ~3,6 KB (no máximo 4). true = todas as partes aceitas */
    /** resumo de fluidez de um filme (paragens, imagens perdidas, memória): para o relatório diário */
    static func arranque(_ body: String) {
        let text = "FramePlay \(appVersion()) | ARRANQUE | processo main\nAparelho: \(osLine())\n" + body
        if offline { log?("ARRANQUE (teste: não enviado)\n" + text); return }
        sendQueue.async { _ = post(text, attempt: 1, kind: "ARRANQUE", tag: "hourglass") }
    }

    static func fluidez(_ body: String) {
        let text = "FramePlay \(appVersion()) | FLUIDEZ | processo main\nAparelho: \(osLine())\n" + body
        if offline { log?("FLUIDEZ (teste: não enviada)\n" + text); return }
        sendQueue.async { _ = post(text, attempt: 1, kind: "FLUIDEZ", tag: "chart_with_downwards_trend") }
    }

    /** «Reportar um problema» (menu de legendas): envia já, sem fila; done(true) = chegou (na thread principal) */
    static func userReport(_ body: String, done: @escaping (Bool) -> Void) {
        let text = "FramePlay \(appVersion()) | REPORTE | processo main\nAparelho: \(osLine())\n" + body
        sendQueue.async {
            let ok = post(text, attempt: 1, kind: "REPORTE", tag: "rotating_light")
            DispatchQueue.main.async { done(ok) }
        }
    }

    private static func post(_ text: String, attempt: Int, kind: String = "ANALISE", tag: String = "warning") -> Bool {
        let all = Array(clean(text).utf8)   // ponto único de saída: o que ficou em fila de versões antigas também passa pela limpeza
        let part = 3600
        let parts = min(4, max(1, (all.count + part - 1) / part))
        for p in 0..<parts {
            let chunk = Array(all[(p * part)..<min(all.count, (p + 1) * part)])
            var req = URLRequest(url: endpoint, timeoutInterval: 15)
            req.httpMethod = "POST"
            req.httpBody = Data(chunk)
            req.setValue("text/plain; charset=utf-8", forHTTPHeaderField: "Content-Type")
            req.setValue("FramePlay-crash", forHTTPHeaderField: "User-Agent")
            req.setValue("FramePlay \(appVersion()) \(kind)" + (parts > 1 ? " (\(p + 1)/\(parts))" : ""), forHTTPHeaderField: "Title")
            req.setValue(tag, forHTTPHeaderField: "Tags")
            if !reportToken.isEmpty { req.setValue("Bearer " + reportToken, forHTTPHeaderField: "Authorization") }
            let sem = DispatchSemaphore(value: 0)
            var code = -1
            var why = ""
            let task = URLSession.shared.dataTask(with: req) { _, resp, err in
                code = (resp as? HTTPURLResponse)?.statusCode ?? -1
                if let e = err { why = " (\((e as NSError).domain) \((e as NSError).code): \(e.localizedDescription))" }
                sem.signal()
            }
            task.resume()
            if sem.wait(timeout: .now() + 20) == .timedOut { task.cancel(); code = -2; why = " (sem resposta em 20 s)" }
            lastStatus = "HTTP \(code)"
            log?("ANALISE ntfy parte \(p + 1)/\(parts) tentativa \(attempt): HTTP \(code)\(why)")
            if code < 200 || code >= 300 { return false }
        }
        return true
    }
}
