import Foundation

var fails = 0
func check<T: Equatable>(_ what: String, _ got: T, _ want: T) {
    if got == want { print("ok    \(what): \(got)") } else { print("FALHA \(what): obtido \(got), esperado \(want)"); fails += 1 }
}
let LEN: Int64 = 5_400_000

/// avança o relógio de 0,4 em 0,4 s com o tempo do vídeo parado em `t`; devolve as ações que não são .none, com o segundo em que saíram
func stall(_ w: inout StallWatchdog, from: Double, seconds: Double, t: Int64, state: PlayState = .buffering, paused: Bool = false) -> [(Int, RecoveryAction)] {
    var out: [(Int, RecoveryAction)] = []
    var now = from
    while now < from + seconds {
        let a = w.observe(now: now, timeMs: t, lengthMs: LEN, state: state, started: true, userPaused: paused)
        if a != .none { out.append((Int(now - from), a)) }
        now += 0.4
    }
    return out
}
func play(_ w: inout StallWatchdog, from: Double, seconds: Double, startMs: Int64) -> Int64 {
    var now = from, t = startMs
    while now < from + seconds { _ = w.observe(now: now, timeMs: t, lengthMs: LEN, state: .playing, started: true, userPaused: false); now += 0.4; t += 400 }
    return t
}

// (a) a escada: parado em buffering -> play aos 6 s, seek aos 12 s, refazer aos 20 s
do {
    var w = StallWatchdog()
    let t = play(&w, from: 0, seconds: 10, startMs: 100_000)
    let r = stall(&w, from: 10, seconds: 40, t: t)
    check("escada: 3 degraus", r.count, 3)
    if r.count == 3 {
        check("degrau 1 = retomar", r[0].1, .resume)
        check("degrau 2 = seek na mesma posição", r[1].1, .reseek(t))
        if case .rebuild(_, let at) = r[2].1 { check("degrau 3 = refazer na mesma posição", at, t) } else { check("degrau 3 = refazer", false, true) }
        check("degrau 1 aos ~6 s", r[0].0 >= 5 && r[0].0 <= 7, true)
        check("degrau 2 aos ~12 s", r[1].0 >= 11 && r[1].0 <= 13, true)
        check("degrau 3 aos ~20 s", r[2].0 >= 19 && r[2].0 <= 21, true)
    }
}

// (b) pausa de propósito: nunca age, mesmo parado muito tempo
do {
    var w = StallWatchdog()
    _ = play(&w, from: 0, seconds: 5, startMs: 50_000)
    check("pausado pelo utilizador: nada", stall(&w, from: 5, seconds: 600, t: 52_000, state: .paused, paused: true).count, 0)
    check("estado pausado sem a flag: nada", stall(&w, from: 700, seconds: 300, t: 52_000, state: .paused).count, 0)
    // ao retomar, a contagem recomeça do zero (não herda os 600 s)
    let r = stall(&w, from: 1100, seconds: 5, t: 52_000, state: .playing)
    check("depois de retomar: ainda nada aos 5 s", r.count, 0)
}

// (c) progresso normal e buffering curto (rede lenta) não disparam
do {
    var w = StallWatchdog()
    var t = play(&w, from: 0, seconds: 20, startMs: 0)
    check("buffering de 4 s: nada", stall(&w, from: 20, seconds: 4, t: t).count, 0)
    t = play(&w, from: 24, seconds: 20, startMs: t)
    check("tocando: nada", stall(&w, from: 44, seconds: 5, t: t).count, 0)
}

// (d) fim verdadeiro vs. ligação fechada a meio
do {
    var w = StallWatchdog()
    check("terminou no fim = finish", w.observe(now: 1, timeMs: LEN - 1000, lengthMs: LEN, state: .ended, started: true, userPaused: false), .finish)
    var w2 = StallWatchdog()
    if case .rebuild(_, let at) = w2.observe(now: 1, timeMs: 1_234_000, lengthMs: LEN, state: .ended, started: true, userPaused: false) {
        check("'terminou' a meio = refazer na mesma posição", at, 1_234_000)
    } else { check("'terminou' a meio = refazer", false, true) }
    var w3 = StallWatchdog()
    check("parou a meio = refazer", { if case .rebuild = w3.observe(now: 1, timeMs: 600_000, lengthMs: LEN, state: .stopped, started: true, userPaused: false) { return true } else { return false } }(), true)
    var w4 = StallWatchdog()
    check("duração desconhecida e terminou = finish", w4.observe(now: 1, timeMs: 50_000, lengthMs: 0, state: .ended, started: true, userPaused: false), .finish)
    // a fonte morre ao abrir ("terminou" sem duração e sem ter tocado): refaz e depois desiste, nunca fecha o leitor
    var wd = StallWatchdog()
    var refez = 0, fechou = false, desistiu = false, agora = 0.0
    while agora < 60 && !desistiu {
        switch wd.observe(now: agora, timeMs: 0, lengthMs: 0, state: .ended, started: true, userPaused: false) {
        case .finish: fechou = true
        case .rebuild: refez += 1
        case .giveUp: desistiu = true
        default: break
        }
        agora += 0.5
    }
    check("fonte morta ao abrir: nunca finish", fechou, false)
    check("fonte morta ao abrir: refaz e depois desiste", refez > 0 && desistiu, true)
    var w5 = StallWatchdog()
    _ = play(&w5, from: 0, seconds: 3, startMs: LEN - 6000)
    let r5 = stall(&w5, from: 3, seconds: 12, t: LEN - 3000, state: .playing)
    check("parado mesmo no fim = finish (não tenta recuperar)", r5.first?.1 ?? .none, .finish)
}

// (e) erro a meio: refaz, mas com intervalo mínimo e limite de tentativas
do {
    var w = StallWatchdog()
    var n = 0, gaveUp = false
    var now = 0.0
    while now < 300 {
        let a = w.observe(now: now, timeMs: 700_000, lengthMs: LEN, state: .error, started: true, userPaused: false)
        if case .rebuild = a { n += 1 }
        if case .giveUp = a { gaveUp = true }
        now += 0.4
    }
    check("erro contínuo: no máximo 6 refazeres", n, 6)
    check("erro contínuo: acaba por desistir", gaveUp, true)
    check("depois de desistir: silêncio", w.observe(now: 400, timeMs: 700_000, lengthMs: LEN, state: .error, started: true, userPaused: false), .none)
}

// (f) boa reprodução por 45 s zera as tentativas
do {
    var w = StallWatchdog()
    _ = w.observe(now: 0, timeMs: 1000, lengthMs: LEN, state: .error, started: true, userPaused: false)
    check("1 refazer contado", w.rebuilds, 1)
    _ = play(&w, from: 5, seconds: 50, startMs: 2000)
    check("50 s a tocar: tentativas a zero", w.rebuilds, 0)
}

// (g) um seek do utilizador (o tempo salta) conta como progresso
do {
    var w = StallWatchdog()
    _ = stall(&w, from: 0, seconds: 5, t: 10_000)
    _ = w.observe(now: 5.2, timeMs: 900_000, lengthMs: LEN, state: .buffering, started: true, userPaused: false)
    check("seek recomeça a contagem (5 s depois ainda nada)", stall(&w, from: 5.6, seconds: 5, t: 900_000).count, 0)
}

// (g2) o relógio parou (Mac a dormir) e voltou: não conta como parado
do {
    var w = StallWatchdog()
    let t = play(&w, from: 0, seconds: 5, startMs: 0)
    check("depois de 1 h de sono: nada de imediato", w.observe(now: 3600, timeMs: t, lengthMs: LEN, state: .playing, started: true, userPaused: false), .none)
}

// (h) antes de tocar o vigia não age
do {
    var w = StallWatchdog()
    check("não começou: nada", w.observe(now: 100, timeMs: 0, lengthMs: 0, state: .opening, started: false, userPaused: false), .none)
}

// (i) continuar de onde parou: o seek perdido (VLC ainda sem aceitar) é repetido; o progresso fica retido até chegar
do {
    var r = ResumeGuard()
    r.begin(target: 600_000, now: 0)
    check("retoma ativa retém o progresso", r.active, true)
    check("não seekable: espera (sem gastar tentativas)", r.observe(now: 0.4, timeMs: 1_000, seekable: false), .none)
    check("1.º seek", r.observe(now: 0.8, timeMs: 1_000, seekable: true), .seek(600_000))
    check("seek perdido: ainda a 3 s, espera o intervalo", r.observe(now: 1.6, timeMs: 3_000, seekable: true), .none)
    check("2.º seek 2,5 s depois", r.observe(now: 3.4, timeMs: 5_000, seekable: true), .seek(600_000))
    check("chegou ao ponto", r.observe(now: 4.0, timeMs: 601_000, seekable: true), .landed)
    check("retoma terminada: já não retém", r.active, false)
    check("depois não manda mais nada", r.observe(now: 9, timeMs: 700_000, seekable: true), .none)
}
do {
    var r = ResumeGuard()
    r.begin(target: 600_000, now: 0)
    var seeks = 0, gave = false, now = 0.0
    while now < 60 { let s = r.observe(now: now, timeMs: 2_000, seekable: true); if case .seek = s { seeks += 1 }; if s == .gaveUp { gave = true; break }; now += 0.4 }
    check("seek que nunca pega: no máximo 4 tentativas", seeks, 4)
    check("e desiste (volta a gravar progresso)", gave && !r.active, true)
}
do {
    var r = ResumeGuard()
    r.begin(target: 600_000, now: 0)
    r.cancel()
    let after: ResumeGuard.Step = r.observe(now: 1, timeMs: 5_000, seekable: true)
    check("o utilizador mexe no tempo: a retoma cancela-se", after, ResumeGuard.Step.none)
    check("a retoma cancelada não retém", r.active, false)
}
do {
    var r = ResumeGuard()
    r.begin(target: 600_000, now: 0)
    check("seek que aterra um pouco antes (dentro de 20 s) conta", r.observe(now: 1, timeMs: 585_000, seekable: true), .landed)
}
do {
    var r = ResumeGuard()
    r.begin(target: 600_000, now: 0)
    var out: ResumeGuard.Step = ResumeGuard.Step.none
    var n = 0.0
    while n < 30 { out = r.observe(now: n, timeMs: 0, seekable: false); if out != ResumeGuard.Step.none { break }; n += 0.4 }
    check("nunca seekable: desiste aos 25 s", out, ResumeGuard.Step.gaveUp)
    check("ao desistir, o ponto guardado continua a valer", r.failed && r.target == 600_000, true)
    r.cancel()
    check("até a pessoa mexer no tempo", r.failed, false)
}

print(fails == 0 ? "TUDO OK" : "\(fails) FALHAS")
exit(fails == 0 ? 0 : 1)
