import Foundation

/// Lógica pura (sem VLC, sem janela) que decide o que fazer quando a reprodução pára de andar. Fica separada para ter testes unitários
/// (mac/tests/recovery). O VLC (libvlc 3) não tem tempo-limite de leitura no HTTP: se a ligação do servidor/debrid fica "pendurada"
/// (o servidor deixa de enviar sem fechar a ligação) o estado fica em "carregando" ou "tocando" com o tempo parado, para sempre.
/// Antes o app não fazia nada (só o utilizador, recuando 10 s ou reabrindo o filme). Agora, em escada:
///   1) retomar (play)  2) pedir de novo a posição atual (seek, abre um pedido HTTP novo)  3) refazer o VLCMedia na mesma posição.
/// Também trata o fim "falso" (ligação que fecha a meio do filme: o VLC diz "terminou") e o erro a meio como queda a recuperar.
enum PlayState { case playing, buffering, opening, paused, stopped, ended, error, other }

enum RecoveryAction: Equatable {
    case none
    case resume                       // nível 1: play
    case reseek(Int64)                // nível 2: voltar a pedir esta posição (ms)
    case rebuild(String, Int64)       // nível 3: refazer o item/ligação nesta posição (ms); texto = motivo
    case finish                       // fim verdadeiro do filme
    case giveUp(String)               // tentativas esgotadas
}

struct StallWatchdog {
    /// segundos parado até cada degrau (resume, seek, refazer)
    var l1: Double = 6, l2: Double = 12, l3: Double = 20
    /// refazeres seguidos permitidos sem 45 s de reprodução boa pelo meio
    var maxRebuilds = 6
    /// o fim "verdadeiro" é dentro destes ms do fim da duração
    var endTolMs: Int64 = 8000
    /// espera mínima entre dois refazeres (por erro imediato), em segundos
    var minGap: Double = 3
    /// abaixo disto, sem duração conhecida, um "terminou" é uma fonte que morreu ao abrir
    var minPlayedMs: Int64 = 5000

    private(set) var lastTimeMs: Int64 = -1
    private(set) var progressAt: Double = 0
    private(set) var level = 0
    private(set) var rebuilds = 0
    private(set) var lastRebuildAt: Double = -1000
    private(set) var healthySince: Double? = nil
    private(set) var gaveUp = false
    private var lastObsAt: Double = -1000

    /// o tempo andou, o utilizador mexeu, ou acabou de se refazer: recomeça a contagem
    mutating func reset(now: Double, timeMs: Int64? = nil) {
        progressAt = now
        level = 0
        if let t = timeMs { lastTimeMs = t }
    }

    /// segundos sem andar (0 se pausado/ainda não começou)
    func stalledSeconds(now: Double) -> Double { lastTimeMs < 0 ? 0 : max(0, now - progressAt) }

    /// chamado a cada ~0,4 s. userPaused: o utilizador (ou o app, p. ex. painel de falas) pausou de propósito.
    mutating func observe(now: Double, timeMs: Int64, lengthMs: Int64, state: PlayState, started: Bool, userPaused: Bool) -> RecoveryAction {
        if gaveUp { return .none }
        // o relógio ficou parado (Mac a dormir, app suspenso, janela bloqueada): o "tempo parado" medido não é da reprodução; recomeça a contagem
        if now - lastObsAt > 5 { reset(now: now, timeMs: timeMs) }
        lastObsAt = now
        guard started else { reset(now: now, timeMs: timeMs); return .none }
        if userPaused || state == .paused { reset(now: now, timeMs: timeMs); healthySince = nil; return .none }

        let nearEnd = lengthMs > 0 && timeMs >= lengthMs - endTolMs
        // "terminou" sem duração e sem ter andado: a fonte morreu ao abrir; não é o fim do filme, não se fecha o leitor (igual ao PlayerRecovery.java)
        if (state == .ended || state == .stopped) && lengthMs <= 0 && timeMs < minPlayedMs {
            return rebuild(now: now, timeMs: max(0, timeMs), why: "a fonte fechou sem tocar")
        }
        switch state {
        case .ended:
            if lengthMs <= 0 || nearEnd { return .finish }
            return rebuild(now: now, timeMs: timeMs, why: "ligação fechada a meio (o VLC disse que terminou em \(timeMs / 1000) s de \(lengthMs / 1000) s)")
        case .stopped:
            if lengthMs <= 0 || nearEnd { return .finish }
            return rebuild(now: now, timeMs: timeMs, why: "o VLC parou sozinho a meio (\(timeMs / 1000) s de \(lengthMs / 1000) s)")
        case .error:
            return rebuild(now: now, timeMs: timeMs, why: "erro do VLC a meio")
        default: break
        }

        if timeMs != lastTimeMs {            // andou (ou saltou: seek do utilizador)
            lastTimeMs = timeMs
            progressAt = now
            level = 0
            if healthySince == nil { healthySince = now }
            if let h = healthySince, now - h >= 45 { rebuilds = 0 }
            return .none
        }
        let stalled = now - progressAt
        if stalled < l1 { return .none }
        healthySince = nil
        if nearEnd && stalled >= l1 { return .finish }   // parado mesmo no fim: é o fim
        if stalled >= l3 && level < 3 { return rebuild(now: now, timeMs: timeMs, why: "parado há \(Int(stalled)) s") }
        if stalled >= l2 && level < 2 { level = 2; return .reseek(timeMs) }
        if stalled >= l1 && level < 1 { level = 1; return .resume }
        return .none
    }

    private mutating func rebuild(now: Double, timeMs: Int64, why: String) -> RecoveryAction {
        if now - lastRebuildAt < minGap { return .none }
        if rebuilds >= maxRebuilds {
            gaveUp = true
            return .giveUp("\(why); \(rebuilds) tentativas sem sucesso")
        }
        rebuilds += 1
        lastRebuildAt = now
        level = 3
        progressAt = now           // o novo item tem l3 inteiros para abrir
        healthySince = nil
        return .rebuild(why, timeMs)
    }
}

/// Continuar de onde parou, com confirmação. Antes: o app mandava UM seek logo ao primeiro "a tocar" e esquecia. Se o VLC ainda não aceitava seeks (o
/// HTTP ainda não era "seekable", o demux ainda a abrir) o seek perdia-se em silêncio e, 5 s depois, o progresso guardado era SOBRESCRITO com 0:05
/// (no Mac e no serviço de origem): o filme passava a abrir sempre do início. Agora: tenta de novo (de 2,5 em 2,5 s, até 4 vezes) enquanto o tempo não chegar
/// perto do ponto guardado, NÃO grava progresso enquanto a retoma está pendente, e o utilizador que mexe no tempo cancela-a.
struct ResumeGuard {
    enum Step: Equatable { case none, seek(Int64), landed, gaveUp }
    var tolMs: Int64 = 20_000
    var retryEvery: Double = 2.5
    var maxTries = 4
    var giveUpAfter: Double = 25

    private(set) var active = false
    /// a retoma falhou e a pessoa ainda não mexeu no tempo: o ponto guardado (target) continua a valer
    private(set) var failed = false
    private(set) var target: Int64 = 0
    private(set) var tries = 0
    private var startedAt: Double = 0
    private var lastTryAt: Double = -1000

    mutating func begin(target: Int64, now: Double) {
        self.target = target; active = true; failed = false; tries = 0; startedAt = now; lastTryAt = -1000
    }
    /// o utilizador mexeu no tempo (seta, barra, painel): a retoma deixa de mandar
    mutating func cancel() { active = false; failed = false }

    /// chamado a cada ~0,4 s com o tempo atual do leitor; seekable = o VLC já aceita seeks
    mutating func observe(now: Double, timeMs: Int64, seekable: Bool) -> Step {
        if failed && timeMs >= target - tolMs { failed = false }   // chegou lá a ver
        guard active else { return .none }
        if timeMs >= target - tolMs { active = false; return .landed }
        if now - startedAt > giveUpAfter || tries >= maxTries && now - lastTryAt >= retryEvery {
            active = false; failed = true; return .gaveUp
        }
        if seekable && now - lastTryAt >= retryEvery { tries += 1; lastTryAt = now; return .seek(target) }
        return .none
    }
}
