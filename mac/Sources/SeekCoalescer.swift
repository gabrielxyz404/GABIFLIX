import Foundation

/// Saltos do utilizador (seta, «avançar 10 s», «recuar 10 s»): junta os toques seguidos num só seek e diz o que mostrar enquanto o VLC ainda não
/// chegou. Lógica pura, igual à do Android (SeekCoalescer.java) e testada em mac/tests/seekcoalesce.
///
/// Fluxo: tap() soma ao destino e devolve o tempo a mostrar JÁ (barra e relógio); due() diz quando a janela de 300 ms sem toques acabou;
/// commit() entrega o destino acumulado (um só seek, «+10 +10 +10» = +30 s); started() regista o seek que seguiu para o VLC; onTime() deteta
/// a chegada e spinnerWanted() pede o indicador se passaram mais de 400 ms sem chegar. Enquanto há toques por enviar ou um seek por chegar,
/// holdsUi() pede que a barra ignore o tempo velho do player (senão voltava para trás).
struct SeekCoalescer {
    /// FP_SEEK_WIN (ms) só existe nos testes: muda a janela de junção dos toques para a prova de arranque e saltos
    static var windowMs: Int64 = Int64(ProcessInfo.processInfo.environment["FP_SEEK_WIN"] ?? "") ?? 300
    /// o 1.º toque de uma rajada só espera isto (um toque isolado é o caso comum); com um 2.º toque a janela volta a windowMs
    static let firstWindowMs: Int64 = 150
    static let spinnerMs: Int64 = 400
    static let giveUpMs: Int64 = 10000
    private static let jumpedMs: Int64 = 1500

    private var pending: Int64 = -1, lastTapAt: Int64 = 0
    private var burstTaps = 0
    private var flyFrom: Int64 = -1, flyTarget: Int64 = -1, flyAt: Int64 = 0
    private var flyPlaying = true
    private(set) var flying = false

    /// soma delta ao destino em curso (ou ao tempo do player se não há nenhum) e devolve o tempo a mostrar já; length <= 0 = desconhecido
    mutating func tap(_ delta: Int64, now: Int64, playerTime: Int64, length: Int64) -> Int64 {
        let base = pending >= 0 ? pending : (flying && now - flyAt < SeekCoalescer.giveUpMs ? flyTarget : playerTime)
        var t = max(0, base + delta)
        if length > 0 { t = min(t, max(0, length - 1000)) }
        pending = t
        lastTapAt = now
        burstTaps += 1
        return t
    }

    /// quanto esperar depois do último toque (ms)
    var currentWindowMs: Int64 { burstTaps == 1 ? SeekCoalescer.firstWindowMs : SeekCoalescer.windowMs }

    /// destino absoluto (barra arrastada): fica por enviar até a janela acabar
    mutating func setAbsolute(_ t: Int64, now: Int64) { pending = max(0, t); lastTapAt = now }

    func due(now: Int64) -> Bool { pending >= 0 && now - lastTapAt >= currentWindowMs }

    /// o destino acumulado a enviar (ou -1) e fecha a rajada
    mutating func commit() -> Int64 {
        let t = pending
        pending = -1
        burstTaps = 0
        return t
    }

    /// um seek seguiu para o VLC. Devolve false se for igual ao que já vai a caminho (não o repetir)
    mutating func started(from: Int64, target: Int64, now: Int64, playing: Bool) -> Bool {
        if flying && target == flyTarget && now - flyAt < SeekCoalescer.giveUpMs { return false }
        flying = true; flyFrom = from; flyTarget = target; flyAt = now; flyPlaying = playing
        return true
    }

    /// o tempo do player; devolve true no instante em que o seek em voo chegou
    mutating func onTime(_ t: Int64, now: Int64) -> Bool {
        if !flying { return false }
        if now - flyAt >= SeekCoalescer.giveUpMs { flying = false; return true }
        // chegou se: o salto era pequeno; ou o tempo está mais perto do destino do que da origem (inclui o seek rápido, que aterra numa chave antes do destino);
        // ou saiu da trajetória do tempo velho (o player continuava a tocar a partir da origem) = o salto aconteceu, mesmo que tenha aterrado longe do pedido
        let small = abs(flyTarget - flyFrom) <= SeekCoalescer.jumpedMs
        let closeToTarget = abs(t - flyTarget) < abs(t - flyFrom)
        let oldTrajectory = flyPlaying ? flyFrom + (now - flyAt) : flyFrom
        let jumped = abs(t - oldTrajectory) > SeekCoalescer.jumpedMs
        if small || closeToTarget || jumped { flying = false; return true }
        return false
    }

    /// o seek em voo já passou o limite de 400 ms sem chegar: mostrar o indicador
    func spinnerWanted(now: Int64) -> Bool { flying && now - flyAt >= SeekCoalescer.spinnerMs && now - flyAt < SeekCoalescer.giveUpMs }

    /// a barra e o relógio ignoram o tempo do player: há toques por enviar ou um seek por chegar
    func holdsUi(now: Int64) -> Bool { pending >= 0 || (flying && now - flyAt < SeekCoalescer.giveUpMs) }

    /// o destino a mostrar na barra, ou -1
    func shownTarget(now: Int64) -> Int64 { pending >= 0 ? pending : (flying && now - flyAt < SeekCoalescer.giveUpMs ? flyTarget : -1) }

    mutating func cancel() { pending = -1; burstTaps = 0; flying = false }
}
