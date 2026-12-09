// Sessão de um alinhamento e plano de janelas (porte 1:1 de AudioSyncSession.java).
import Foundation

final class AudioSyncSession {
    static let maxRounds = 6

    private let cues: [AudioCue]
    private let durationMs: Int
    private let params: AudioAligner.Params
    private var windows: [AudioWindow] = []
    private(set) var rounds = 0

    init(cues: [AudioCue], mediaDurationMs: Int, params: AudioAligner.Params = AudioAligner.Params()) {
        self.cues = cues
        self.durationMs = mediaDurationMs
        self.params = params
    }

    /** plano inicial: n janelas de lenMs espalhadas entre 15% e 85% do filme; devolve [inicioMs, duracaoMs] (múltiplos de 10 ms) */
    static func plan(_ durMs: Int, _ n: Int, _ lenMs: Int) -> [[Int]] {
        var w = [[Int]](repeating: [0, 0], count: n)
        for i in 0..<n {
            let fr = n == 1 ? 0.5 : 0.15 + 0.70 * Double(i) / Double(n - 1)
            var st = jlong(Double(durMs) * fr - Double(lenMs) / 2.0)
            st = max(0, min(st, durMs - lenMs))
            w[i][0] = st / 10 * 10
            w[i][1] = lenMs
        }
        return w
    }

    /**
     * plano inicial guiado pela legenda: n janelas de lenMs nos trechos onde a legenda tem MAIS fala (densidade suavizada em +-2 min),
     * afastadas entre si, fora dos 4% iniciais e finais. Sem fala suficiente (legenda curta) cai no plano uniforme.
     */
    static func planDense(_ cues: [AudioCue], _ durMs: Int, _ n: Int, _ lenMs: Int) -> [[Int]] {
        let bin = 5000
        let nb = durMs / bin + 1
        var sp = [Double](repeating: 0, count: nb)
        for c in cues {
            if !c.speech { continue }
            let e = c.speechEnd(true)
            var t = c.startMs
            while t < e && t < durMs {
                sp[t / bin] += Double(min(bin, e - t)) / Double(bin)
                t += bin
            }
        }
        let half = 24   // +-2 min
        var pre = [Double](repeating: 0, count: nb + 1)
        for i in 0..<nb { pre[i + 1] = pre[i] + sp[i] }
        let wb = lenMs / bin
        var lo = max(0, durMs / 25), hi = durMs - durMs / 25
        if hi - lo < lenMs * n { lo = 0; hi = durMs }
        let spacing = min(360_000, max(lenMs, (hi - lo - lenMs) / max(1, n)))
        var w = [[Int]](repeating: [0, 0], count: n)
        var got = 0
        while got < n {
            var best = -1.0
            var bi = -1
            var i = lo / bin
            while (i + wb) * bin <= hi && i + wb <= nb {
                defer { i += 1 }
                var bad = false
                var k = 0
                while k < got && !bad {
                    if abs(i * bin - w[k][0]) < spacing { bad = true }
                    k += 1
                }
                if bad { continue }
                let a = max(0, i - half), b = min(nb, i + wb + half)
                let d = (pre[b] - pre[a]) / Double(b - a)
                if d > best { best = d; bi = i }
            }
            if bi < 0 || best < 0.15 { break }
            w[got][0] = bi * bin / 10 * 10
            w[got][1] = lenMs
            got += 1
        }
        if got < n { return plan(durMs, n, lenMs) }
        w.sort { $0[0] < $1[0] }
        return w
    }

    /**
     * plano espalhado pelo filme (para ver a deriva da escala): n janelas de lenMs, uma em cada faixa de ~1/n do filme (centros em 10%, 50%, 90% para n = 3;
     * 10%, 30%, 50%, 70%, 90% para n = 5), cada uma no trecho de MAIOR densidade de falas da sua faixa. Porte de planSpread.
     */
    static func planSpread(_ cues: [AudioCue], _ durMs: Int, _ n: Int, _ lenMs: Int) -> [[Int]] {
        if n < 2 || durMs < lenMs * n { return planDense(cues, durMs, n, lenMs) }
        let bin = 5000
        let nb = durMs / bin + 1
        var sp = [Double](repeating: 0, count: nb)
        for c in cues {
            if !c.speech { continue }
            let e = c.speechEnd(true)
            var t = c.startMs
            while t < e && t < durMs {
                sp[t / bin] += Double(min(bin, e - t)) / Double(bin)
                t += bin
            }
        }
        let half = 24
        var pre = [Double](repeating: 0, count: nb + 1)
        for i in 0..<nb { pre[i + 1] = pre[i] + sp[i] }
        let wb = lenMs / bin
        let spacing = 0.80 / Double(n - 1), hw = 0.45 * spacing
        var w = [[Int]](repeating: [0, 0], count: n)
        for z in 0..<n {
            let fc = 0.10 + spacing * Double(z)
            let lo = max(jlong(Double(durMs) * 0.04), jlong(Double(durMs) * (fc - hw)) - lenMs / 2)
            let hi = min(durMs - durMs / 25, jlong(Double(durMs) * (fc + hw)) + lenMs / 2)
            var best = -1.0
            var bi = -1
            var i = lo / bin
            while (i + wb) * bin <= hi && i + wb <= nb {
                var clash = false
                for k in 0..<z where abs(i * bin - w[k][0]) < lenMs + bin { clash = true }   // sem sobrepor uma janela já escolhida
                if !clash {
                    let a = max(0, i - half), b = min(nb, i + wb + half)
                    let d = (pre[b] - pre[a]) / Double(b - a)
                    if d > best { best = d; bi = i }
                }
                i += 1
            }
            if bi < 0 || best < 0.05 { return planDense(cues, durMs, n, lenMs) }
            w[z][0] = bi * bin / 10 * 10
            w[z][1] = lenMs
        }
        w.sort { $0[0] < $1[0] }
        return w
    }

    /** união dos dois planos: as janelas densas primeiro e, depois, as espalhadas que não se sobrepõem a uma já escolhida. Porte de planUnion. */
    static func planUnion(_ dense: [[Int]], _ spread: [[Int]], _ lenMs: Int) -> [[Int]] {
        var out = dense
        for s in spread {
            var clash = false
            for o in out where abs(s[0] - o[0]) < lenMs { clash = true }
            if !clash { out.append(s) }
        }
        return out
    }

    /**
     * plano "perto de onde se está a ver" (rede lenta ou não): n janelas de lenMs à frente da posição do filme (a primeira logo depois de posMs + 5 s, as outras
     * espaçadas de gapMs), cada uma no trecho de MAIS fala dentro de +-45 s do seu ponto. É o áudio mais barato de obter: o que o player está a baixar agora
     * (servidor de torrent, debrid) e sem saltos para o fim do arquivo. Perto do fim do filme o plano recua para caber.
     */
    static func planNear(_ cues: [AudioCue], _ durMs: Int, _ n: Int, _ lenMs: Int, _ posMs: Int, _ gapMs: Int) -> [[Int]] {
        let bin = 5000
        let nb = durMs / bin + 1
        var sp = [Double](repeating: 0, count: nb)
        for c in cues {
            if !c.speech { continue }
            let e = c.speechEnd(true)
            var t = c.startMs
            while t < e && t < durMs {
                sp[t / bin] += Double(min(bin, e - t)) / Double(bin)
                t += bin
            }
        }
        var pre = [Double](repeating: 0, count: nb + 1)
        for i in 0..<nb { pre[i + 1] = pre[i] + sp[i] }
        let wb = lenMs / bin
        let hiLimit = durMs - durMs / 25
        var first = max(posMs + 5000, durMs / 25)
        let over = first + (n - 1) * gapMs + lenMs - hiLimit
        if over > 0 { first = max(durMs / 25, first - over) }
        var w = [[Int]](repeating: [0, 0], count: n)
        for z in 0..<n {
            let anchor = first + z * gapMs
            var lo = max(z == 0 ? posMs + 5000 : 0, anchor - 30000)
            let hi = min(hiLimit - lenMs, anchor + 30000)
            lo = max(lo, 0)
            var best = -1.0
            var bs = max(0, min(anchor, durMs - lenMs))
            var s0 = lo / bin * bin
            while s0 <= hi {
                defer { s0 += bin }
                var clash = false
                for k in 0..<z where abs(s0 - w[k][0]) < lenMs + bin { clash = true }
                if clash || s0 < lo { continue }
                let i = s0 / bin
                if i + wb > nb { break }
                let d = (pre[i + wb] - pre[i]) / Double(wb)
                if d > best { best = d; bs = s0 }
            }
            w[z][0] = bs / 10 * 10
            w[z][1] = lenMs
        }
        return w
    }

    /**
     * O laço do app com TEMPO LIMITADO e saída antecipada (rede lenta): primeiro as 3 janelas "perto de onde se está a ver" (planNear); resolve; se o alinhador
     * aceita, acabou (3 janelas bastam: é o que o plano antigo, "denso", já fazia). Se não aceita (ou pede prova de deriva), captura as janelas extras longe
     * do ponto (as mais afastadas primeiro), resolvendo de novo a cada uma, até aceitar ou até stop() mandar parar (o tempo acabou). Uma janela que falha ou
     * que não cabe no tempo NÃO deita fora as que já vieram: resolve com o que há (se houver pelo menos 2). Devolve nil só se não deu para ter 2 janelas.
     * Plano B igual ao de analyze (motor de antes sobre as 3 primeiras janelas).
     */
    static func analyzeNear(_ cues: [AudioCue], _ durMs: Int, _ lenMs: Int, _ posMs: Int, _ gapMs: Int, _ src: Source, _ P: AudioAligner.Params,
                            stop: () -> Bool, prefetch: ([[Int]]) -> Void = { _ in }, early: Early? = nil, used: inout [AudioWindow], stats: inout NearStats) -> AudioResult? {
        let near = planNear(cues, durMs, 3, lenMs, posMs, gapMs)
        prefetch(near)
        let ses = AudioSyncSession(cues: cues, mediaDurationMs: durMs, params: P)
        var all: [AudioWindow] = []
        stats.planned = near.count
        for p in near {
            if stop() { stats.stoppedEarly = true; break }
            guard let w = src(p[0], p[1], all.count, near.count) else { stats.failed += 1; break }
            ses.addWindow(w)
            all.append(w)
            if let e = early, P.early2Ok, all.count == 2, stats.earlyWins == 0 {
                // v4/T2: o resolvedor corre numa sessão à parte (o estado da sessão principal, e por isso o resultado final, ficam como no v3)
                let two = AudioSyncSession(cues: cues, mediaDurationMs: durMs, params: P)
                two.addWindow(all[0])
                two.addWindow(all[1])
                let r2 = two.solve()
                stats.solves += 1
                if earlyTwo(r2, P) {
                    r2.windows = 2
                    stats.earlyWins = 2; stats.earlyTwo = true
                    e(r2, 2, true)
                }
            }
        }
        if all.count < 2 { used = all; return nil }
        var r = ses.solve()
        stats.solves += 1
        stats.stage1Accepted = r.accepted && (r.driftMore ?? []).isEmpty
        // v4/T1: a decisão está tomada; a verificação tardia que se segue passa a ser auditoria (só vale a pena avisar se ela vai mesmo correr)
        if let e = early, P.earlyReturn, stats.earlyWins == 0, stats.stage1Accepted, P.tailCheck, !stats.stoppedEarly, stats.failed == 0, earlyThree(r, P) {
            var late = false
            for w in all where Double(w.startMs) >= P.lateFrac * Double(durMs) { late = true }
            if !late {
                stats.earlyWins = all.count
                e(r, all.count, false)
            }
        }
        // verificação tardia (v3): as 3 janelas de perto só vêem os primeiros minutos; uma legenda de OUTRO CORTE que é certa no início e errada depois passava como "certa". Com a etapa 1
        // aceite e nenhuma janela tardia, ouve UMA janela mais tarde no filme: só se for FORTE e CONTRADISSER o modelo (desvio > confirmTolMs) é que entra na sessão e a análise
        // continua como se a etapa 1 não tivesse aceite (janelas longe, depois os troços). Confirmada, incerta ou sem captura: o resultado fica como estava (nunca se recusa por isto).
        if P.tailCheck && stats.stage1Accepted && !stats.stoppedEarly && stats.failed == 0 && !stop() {
            var hasLate = false
            for w in all where Double(w.startMs) >= P.lateFrac * Double(durMs) { hasLate = true }
            if !hasLate {
                let have = all.map { $0.startMs }
                let pl = planConfirm(cues, r.scale, r.fitOffsetMs, durMs, 1, lenMs, have)
                if !pl.isEmpty, let w = src(pl[0][0], pl[0][1], all.count, all.count + 1) {
                    all.append(w)
                    stats.tail += 1
                    let ck = AudioAligner.checkModel(cues, w, r.scale, r.fitOffsetMs, P)
                    if ck.verdict == AudioAligner.checkContradict {
                        stats.tailContradicts = true
                        ses.addWindow(w)
                        r = ses.solve()
                        stats.solves += 1
                        stats.stage1Accepted = false
                    }
                }
            }
        }
        // etapa 2: janelas longe do ponto (as pedidas pela prova de deriva, senão as espalhadas), da mais afastada para a mais próxima
        let allowFar = P.farWindows || (P.farIfStructure && (stats.tailContradicts || r.cutsWarning || r.driftSuspect))
        if allowFar && !stats.stage1Accepted && !stats.stoppedEarly && stats.failed == 0 {
            let cx = all.map { $0.startMs }.reduce(0, +) / max(1, all.count)
            var far = planUnion(planSpread(cues, durMs, 6, lenMs), planDense(cues, durMs, 3, lenMs), lenMs)
            far = far.filter { f in !all.contains(where: { abs($0.startMs - f[0]) < lenMs }) }
            far.sort { abs($0[0] - cx) > abs($1[0] - cx) }
            var queue = far
            var missed: [Int] = []   // E1: os inícios das janelas longe que falharam (não se pedem outra vez)
            while !(r.accepted && (r.driftMore ?? []).isEmpty), ses.windowCount < P.maxDriftWindows {
                if stop() { stats.stoppedEarly = true; break }
                var next: [Int]? = nil
                if let more = r.driftMore, let m = more.first(where: { f in !all.contains(where: { abs($0.startMs - f[0]) < lenMs / 2 }) && !missed.contains(where: { abs($0 - f[0]) < lenMs / 2 }) }) { next = m }
                else if !queue.isEmpty { next = queue.removeFirst() }
                guard let p = next else { break }
                guard let w = src(p[0], p[1], all.count, max(all.count + 1, 6)) else {
                    // v4 passo 3 / E1: uma janela longe que falha (rede, servidor) não acaba a análise: passa à seguinte da fila, até farFailMax falhas (a seguir a isso é como antes)
                    if stats.farFailed < P.farFailMax && !stop() { stats.farFailed += 1; missed.append(p[0]); continue }
                    stats.failed += 1
                    break
                }
                ses.addWindow(w)
                all.append(w)
                r = ses.solve()
                stats.solves += 1
                // v4 passo 3 / F1: continuar é inútil: pára, a análise acaba recusada como acabaria
                if AudioAligner.futile(r, all.count, P) { stats.futile = true; stats.futileWins = all.count; break }
            }
        }
        // troços (cortes): o alinhador viu trechos com deslocamentos diferentes mas a prova por trecho ainda não fecha (o corte é incerto, ou falta uma janela forte dentro de
        // um trecho): ouve as janelas que ele pede (bisseção do corte) e as que faltam a cada trecho, poucas rodadas e poucas janelas; só se aplica com a prova por trecho
        // (AudioResult.piecesOk, a mesma de analyze): sem ela continua recusada, como antes
        var cutRounds = 0, extraWins = 0
        if allowFar && !stats.futile && r.cutsWarning && !r.piecesOk && r.more == nil { ses.resetRounds(); r = ses.solve(); stats.solves += 1 }   // as rodadas já se gastaram com sugestões que ninguém usou
        while allowFar && !stats.futile && r.cutsWarning && !r.piecesOk && cutRounds < P.nearCutRounds && extraWins < P.nearCutExtraWins && !stats.stoppedEarly && stats.failed == 0 {
            var ask: [[Int]] = []
            if let m = r.more { ask.append(contentsOf: m) }
            let have = all.map { $0.startMs }
            ask.append(contentsOf: piecesMore(cues, r, durMs, lenMs, have, P))
            if ask.isEmpty { break }
            cutRounds += 1
            var got = false
            for m in ask {
                if extraWins >= P.nearCutExtraWins { break }
                if stop() { stats.stoppedEarly = true; break }
                var have2 = false
                for w in all where m[0] < w.startMs + w.durationMs && m[0] + m[1] > w.startMs { have2 = true }
                if have2 { continue }
                guard let w = src(m[0], m[1], all.count, all.count + ask.count) else { stats.failed += 1; break }
                ses.addWindow(w)
                all.append(w)
                extraWins += 1
                got = true
            }
            if !got { break }
            ses.resetRounds()
            r = ses.solve()
            stats.solves += 1
            stats.cutRounds = cutRounds
        }
        r.windows = ses.windowCount
        let dense = 3
        // v4 passo 3 / F1: parou por ser inútil (janelas confiáveis que não concordam): o plano B (maioria das janelas, verifyModel) NÃO corre; com as janelas que ficaram por ouvir a maioria de 3 contra 2 aceitava um modelo que 2 janelas confiáveis contradizem
        if !stats.futile && all.count >= dense && (!r.accepted || (!r.driftScale && abs(r.scale - 1.0) > 1e-9)) {
            var L = AudioAligner.Params()
            L.legacy = true
            let bs = AudioSyncSession(cues: cues, mediaDurationMs: durMs, params: L)
            for i in 0..<dense { bs.addWindow(all[i]) }
            let b = bs.solve()
            if b.accepted && AudioAligner.verifyModel(cues, all, b.scale, b.rawOffsetMs, P) {
                let agree = r.accepted && abs(b.scale - r.scale) < 1e-6 && abs(b.rawOffsetMs - r.rawOffsetMs) < 400
                if !agree {
                    b.planB = true
                    b.windows = all.count
                    b.driftNote = "plano B: motor anterior sobre as \(dense) primeiras janelas" + (r.accepted ? " (o ajuste de todas as janelas discordou de uma escala de fps comum)" : " (o ajuste de todas as janelas não passou: " + r.reason.trimmingCharacters(in: .whitespaces) + ")")
                    b.wins = r.wins
                    r = b
                }
            }
        }
        used = all
        return r
    }

    struct NearStats {
        var planned = 0, failed = 0, solves = 0, cutRounds = 0, tail = 0
        var tailContradicts = false
        var stoppedEarly = false
        var stage1Accepted = false
        /** v4: com quantas janelas o resultado "early" saiu (0 = não saiu) e se foi a de 2 janelas (T2) */
        var earlyWins = 0
        var earlyTwo = false
        /** v4 passo 3: a etapa 2 parou por ser inútil (F1) e com quantas janelas; janelas longe que falharam e foram saltadas (E1) */
        var futile = false
        var futileWins = 0, farFailed = 0
    }

    /** v4/T1-T2: o resultado da etapa 1 já está tomado e é seguro de mostrar (ver earlyThree/earlyTwo); chamado a meio da análise: o resto (janela tardia, 3.ª janela) corre depois como AUDITORIA e o resultado final é exatamente o do v3 */
    typealias Early = (_ r: AudioResult, _ windows: Int, _ two: Bool) -> Void

    /** v4/T1: o resultado de 3 janelas é "já certa" ou uma correção pequena, sem sinais de cortes nem de deriva, e não é suspeito */
    static func earlyThree(_ r: AudioResult, _ P: AudioAligner.Params) -> Bool {
        return r.accepted && (r.driftMore ?? []).isEmpty && !r.cutsWarning && !r.driftSuspect && !r.driftScale && !r.planB
            && abs(r.scale - 1.0) < 1e-9 && (r.segments?.count ?? 0) <= 1
            && abs(r.rawOffsetMs) < P.bigShiftMs && r.winMaxDev <= P.suspectErrMs
    }

    /** v4/T2: com 2 janelas, "já certa" só se as 2 são FORTES, concordam entre si e com o modelo a early2AgreeMs, e o deslocamento é ~0 */
    static func earlyTwo(_ r: AudioResult, _ P: AudioAligner.Params) -> Bool {
        if !earlyThree(r, P) { return false }
        if r.winsValid < 2 || r.winsAgree < r.winsValid || r.winMaxDev > P.early2AgreeMs || abs(r.rawOffsetMs) > P.early2OffsetMs { return false }
        var strong = 0
        for b in r.winStrong where b { strong += 1 }
        return strong >= 2
    }

    /** de onde vem o áudio de cada janela: o app captura (VLCKit) e passa o VAD; os testes leem de um arquivo. nil = falhou/cancelado */
    typealias Source = (_ startMs: Int, _ lenMs: Int, _ index: Int, _ total: Int) -> AudioWindow?

    /**
     * O laço completo do app (porte de AudioSyncSession.analyze): 3 janelas espalhadas pelo filme (planSpread; planDense se spread = false), resolve; se as janelas
     * confiáveis sugerem deriva mas a prova ainda não fecha, captura as janelas extras que o alinhador propõe (até maxDriftWindows no total) e resolve de novo.
     * Devolve nil se uma captura falhou. As janelas usadas voltam em used.
     */
    static func analyze(_ cues: [AudioCue], _ durMs: Int, _ nWin: Int, _ lenMs: Int, _ src: Source, _ P: AudioAligner.Params, spread: Bool, dense: Int, used: inout [AudioWindow]) -> AudioResult? {
        var plan = spread ? planSpread(cues, durMs, nWin, lenMs) : planDense(cues, durMs, nWin, lenMs)
        if dense > 0 { plan = planUnion(planDense(cues, durMs, dense, lenMs), plan, lenMs) }
        let ses = AudioSyncSession(cues: cues, mediaDurationMs: durMs, params: P)
        var all: [AudioWindow] = []
        var idx = 0
        for p in plan {
            guard let w = src(p[0], p[1], idx, plan.count) else { return nil }
            idx += 1
            ses.addWindow(w)
            all.append(w)
        }
        var r = ses.solve()
        var extra = 0
        while let more = r.driftMore, !more.isEmpty, extra < 2, ses.windowCount < P.maxDriftWindows {
            extra += 1
            let total = ses.windowCount + more.count
            for p in more {
                if ses.windowCount >= P.maxDriftWindows { break }
                guard let w = src(p[0], p[1], ses.windowCount, total) else { return nil }
                ses.addWindow(w)
                all.append(w)
            }
            r = ses.solve()
        }
        // cortes: o alinhador viu trechos com deslocamentos diferentes mas o ponto do corte ainda é incerto (ou falta prova num trecho): captura as janelas curtas que ele
        // pede dentro do intervalo incerto (bisseção) e resolve de novo; poucas rodadas e poucas janelas
        var cutRounds = 0
        while r.cutsWarning && !r.piecesOk, let more = r.more, !more.isEmpty, cutRounds < 5, ses.windowCount < P.maxDriftWindows + 6 {
            cutRounds += 1
            let total = ses.windowCount + more.count
            for p in more {
                guard let w = src(p[0], p[1], ses.windowCount, total) else { return nil }
                ses.addWindow(w)
                all.append(w)
            }
            r = ses.solve()
        }
        r.windows = ses.windowCount
        // plano B: o motor de ANTES (3 janelas densas, uma resolução, sem prova de deriva) quando o ajuste de todas as janelas não passou, ou quando achou uma escala
        // de fps comum (25/23,976 etc.) sem ser deriva provada: o resultado nunca é pior que o do motor anterior
        if dense > 0 && all.count >= dense && (!r.accepted || (!r.driftScale && abs(r.scale - 1.0) > 1e-9)) {
            var L = AudioAligner.Params()
            L.legacy = true
            let bs = AudioSyncSession(cues: cues, mediaDurationMs: durMs, params: L)
            for i in 0..<dense { bs.addWindow(all[i]) }
            let b = bs.solve()
            if b.accepted && AudioAligner.verifyModel(cues, all, b.scale, b.rawOffsetMs, P) {
                let agree = r.accepted && abs(b.scale - r.scale) < 1e-6 && abs(b.rawOffsetMs - r.rawOffsetMs) < 400
                if !agree {
                    b.planB = true
                    b.windows = all.count
                    b.driftNote = "plano B: motor anterior sobre as \(dense) janelas densas" + (r.accepted ? " (o ajuste de todas as janelas discordou de uma escala de fps comum)" : " (o ajuste de todas as janelas não passou: " + r.reason.trimmingCharacters(in: .whitespaces) + ")")
                    b.wins = r.wins
                    r = b
                }
            }
        }
        used = all
        return r
    }

    /** densidade de fala (s de fala da legenda por s de janela) de uma janela, contando as falas pelo tempo da legenda como está */
    static func density(_ cues: [AudioCue], _ w: AudioWindow) -> Double {
        let a = w.startMs, b = w.startMs + w.durationMs
        var sp = 0.0
        for c in cues where c.speech {
            let e = c.speechEnd(true)
            let lo = max(a, c.startMs), hi = min(b, e)
            if hi > lo { sp += Double(hi - lo) }
        }
        return sp / Double(max(1, b - a))
    }

    /** "Ouvir uma vez, testar todas": resolve UMA legenda contra janelas já capturadas (porte de solveCached); nil se não há janelas */
    static func solveCached(_ cues: [AudioCue], _ cached: [AudioWindow], _ durMs: Int, _ P: AudioAligner.Params, _ dense: Int) -> AudioResult? {
        if cached.isEmpty { return nil }
        let ses = AudioSyncSession(cues: cues, mediaDurationMs: durMs, params: P)
        let dn = cached.map { density(cues, $0) }
        var ord = Array(0..<cached.count)
        // ordem estável por densidade decrescente (o sort do Java é estável)
        ord = ord.enumerated().sorted { (x, y) -> Bool in
            if dn[x.element] != dn[y.element] { return dn[x.element] > dn[y.element] }
            return x.element < y.element
        }.map { $0.element }
        let cap = min(cached.count, max(P.maxDriftWindows, 3))
        for i in 0..<cap { ses.addWindow(cached[ord[i]]) }
        var r = ses.solve()
        r.windows = ses.windowCount
        let all = ses.allWindows
        if dense > 0 && all.count >= dense && (!r.accepted || (!r.driftScale && abs(r.scale - 1.0) > 1e-9)) {
            var L = AudioAligner.Params()
            L.legacy = true
            let bs = AudioSyncSession(cues: cues, mediaDurationMs: durMs, params: L)
            for i in 0..<dense { bs.addWindow(all[i]) }
            let b = bs.solve()
            if b.accepted && AudioAligner.verifyModel(cues, all, b.scale, b.rawOffsetMs, P) {
                let agree = r.accepted && abs(b.scale - r.scale) < 1e-6 && abs(b.rawOffsetMs - r.rawOffsetMs) < 400
                if !agree {
                    b.planB = true
                    b.windows = all.count
                    b.driftNote = "plano B: motor anterior sobre as \(dense) janelas de maior densidade"
                    b.wins = r.wins
                    r = b
                }
            }
        }
        return r
    }

    /** janelas NOVAS para uma segunda tentativa (porte de planFresh): maior densidade de fala, longe das já ouvidas e entre si */
    static func planFresh(_ cues: [AudioCue], _ durMs: Int, _ n: Int, _ lenMs: Int, _ haveStarts: [Int]) -> [[Int]] {
        let bin = 5000
        let nb = durMs / bin + 1
        var sp = [Double](repeating: 0, count: nb)
        for c in cues where c.speech {
            let e = c.speechEnd(true)
            var t = c.startMs
            while t < e && t < durMs { sp[t / bin] += Double(min(bin, e - t)) / Double(bin); t += bin }
        }
        let wb = lenMs / bin
        var pre = [Double](repeating: 0, count: nb + 1)
        for i in 0..<nb { pre[i + 1] = pre[i] + sp[i] }
        let lo = max(0, durMs / 25), hi = durMs - durMs / 25
        var out: [[Int]] = []
        var taken = haveStarts
        for _ in 0..<n {
            var best = -1.0
            var bi = -1
            var i = lo / bin
            while (i + wb) * bin <= hi && i + wb <= nb {
                let st = i * bin
                var clash = false
                for t in taken where abs(st - t) < lenMs + bin { clash = true; break }
                if !clash {
                    let d = (pre[i + wb] - pre[i]) / Double(wb)
                    if d > best { best = d; bi = i }
                }
                i += 1
            }
            if bi < 0 || best < 0.15 { break }
            let st = bi * bin / 10 * 10
            out.append([st, lenMs])
            taken.append(st)
        }
        out.sort { $0[0] < $1[0] }
        return out
    }

    /** densidade (s de fala por s) em blocos de 5 s de uma lista de falas em tempo de VÍDEO, e as somas acumuladas */
    private static func presum(_ cues: [AudioCue], _ durMs: Int, _ bin: Int, _ nb: Int) -> [Double] {
        var sp = [Double](repeating: 0, count: nb)
        for c in cues where c.speech {
            let e = c.speechEnd(true)
            var t = max(0, c.startMs)
            while t < e && t < durMs {
                sp[t / bin] += Double(min(bin, e - t)) / Double(bin)
                t += bin
            }
        }
        var pre = [Double](repeating: 0, count: nb + 1)
        for i in 0..<nb { pre[i + 1] = pre[i] + sp[i] }
        return pre
    }

    /** as falas da legenda no tempo do VÍDEO pelo modelo (tempoCorrigido = escala x tempoLegenda + deslocamento) */
    static func mapCues(_ cues: [AudioCue], _ scale: Double, _ offsetMs: Double) -> [AudioCue] {
        return cues.map { AudioCue(startMs: jround(scale * Double($0.startMs) + offsetMs), endMs: jround(scale * Double($0.endMs) + offsetMs), chars: $0.chars, speech: $0.speech) }
    }

    /**
     * janelas para CONFIRMAR uma correção suspeita: n janelas de lenMs que ainda não foram ouvidas, de preferência MAIS TARDE no filme do que todas as ouvidas (uma correção
     * que se sustenta no fim do filme não é um acaso do início), no trecho de maior fala (as falas da legenda levadas ao tempo do vídeo pelo modelo). Sem lugar mais tarde,
     * usa o melhor sítio livre.
     */
    static func planConfirm(_ cues: [AudioCue], _ scale: Double, _ offsetMs: Double, _ durMs: Int, _ n: Int, _ lenMs: Int, _ haveStarts: [Int]) -> [[Int]] { return planConfirm(cues, scale, offsetMs, durMs, n, lenMs, haveStarts, 0) }

    /** v4 passo 3 / N1: como acima, mas só com janelas que COMEÇAM a partir de minStartMs (0 = em qualquer sítio); sem lugar, devolve menos (ou nenhuma) */
    static func planConfirm(_ cues: [AudioCue], _ scale: Double, _ offsetMs: Double, _ durMs: Int, _ n: Int, _ lenMs: Int, _ haveStarts: [Int], _ minStartMs: Int) -> [[Int]] {
        let bin = 5000
        let nb = durMs / bin + 1
        let pre = presum(mapCues(cues, scale, offsetMs), durMs, bin, nb)
        let wb = lenMs / bin
        let lo = max(0, durMs / 25), hi = durMs - durMs / 25
        var later = 0
        for h in haveStarts { later = max(later, h + lenMs) }
        var taken = haveStarts
        var out: [[Int]] = []
        for _ in 0..<max(0, n) {
            var pick = -1
            var pass = 0
            while pass < 2 && pick < 0 {
                var best = -1.0
                var i = lo / bin
                while (i + wb) * bin <= hi && i + wb <= nb {
                    let st = i * bin
                    i += 1
                    if st < minStartMs { continue }
                    if pass == 0 && st < later { continue }
                    var clash = false
                    for t in taken where abs(st - t) < lenMs + bin { clash = true; break }
                    if clash { continue }
                    let d = (pre[st / bin + wb] - pre[st / bin]) / Double(wb)
                    if d > best { best = d; pick = st }
                }
                if best < 0.15 { pick = -1 }
                pass += 1
            }
            if pick < 0 { break }
            out.append([pick / 10 * 10, lenMs])
            taken.append(pick)
        }
        return out
    }

    /**
     * janelas que faltam à PROVA POR TROÇO: para cada trecho do ajuste por partes com menos de pieceMinStrong janelas fortes inteiras dentro dele, uma janela de lenMs no
     * sítio de maior fala DESSE trecho (as falas da legenda do trecho levadas ao tempo do vídeo pelo modelo dele), longe das bordas (zona incerta do corte) e das já ouvidas.
     */
    static func piecesMore(_ cues: [AudioCue], _ r: AudioResult, _ durMs: Int, _ lenMs: Int, _ haveStarts: [Int], _ P: AudioAligner.Params) -> [[Int]] {
        guard let sg = r.segments, sg.count >= 2, r.pieceStrong.count == sg.count else { return [] }
        let bin = 5000
        let nb = durMs / bin + 1
        let wb = lenMs / bin
        let n = sg.count
        var taken = haveStarts
        var out: [[Int]] = []
        for k in 0..<n {
            if r.pieceStrong[k] >= P.pieceMinStrong { continue }
            let fromSub = k == 0 ? Int.min / 4 : sg[k].fromSubMs, toSub = k == n - 1 ? Int.max / 4 : sg[k + 1].fromSubMs
            var mine: [AudioCue] = []
            for c in cues where c.startMs >= fromSub && c.startMs < toSub {
                mine.append(AudioCue(startMs: jround(sg[k].scale * Double(c.startMs) + sg[k].offsetMs), endMs: jround(sg[k].scale * Double(c.endMs) + sg[k].offsetMs), chars: c.chars, speech: c.speech))
            }
            let pre = presum(mine, durMs, bin, nb)
            // o trecho no tempo do vídeo: do fim do corte anterior ao início do seguinte, com uma folga nas bordas
            var mlo = k == 0 ? 0 : jround(max(sg[k].scale * Double(sg[k].fromSubMs) + sg[k].offsetMs, sg[k - 1].scale * Double(sg[k].fromSubMs) + sg[k - 1].offsetMs)) + 15_000
            var mhi = k == n - 1 ? durMs : jround(min(sg[k + 1].scale * Double(sg[k + 1].fromSubMs) + sg[k + 1].offsetMs, sg[k].scale * Double(sg[k + 1].fromSubMs) + sg[k].offsetMs)) - 15_000
            mlo = max(mlo, durMs / 25); mhi = min(mhi, durMs - durMs / 25)
            var best = -1.0
            var pick = -1
            var i = mlo / bin
            while (i + wb) * bin <= mhi && i + wb <= nb {
                let st = i * bin
                i += 1
                var clash = false
                for t in taken where abs(st - t) < lenMs + bin { clash = true; break }
                if clash { continue }
                let d = (pre[st / bin + wb] - pre[st / bin]) / Double(wb)
                if d > best { best = d; pick = st }
            }
            if pick < 0 || best < 0.15 { continue }
            out.append([pick / 10 * 10, lenMs])
            taken.append(pick)
        }
        return out
    }

    var allWindows: [AudioWindow] { return windows }

    func addWindow(_ w: AudioWindow) { windows.append(w) }

    /** a análise "near" gasta rodadas com as janelas que o alinhador sugere em cada recusa (suggestMore) sem as usar: antes de pedir as dos troços, recomeça a contagem */
    func resetRounds() { rounds = 0 }

    var windowCount: Int { return windows.count }

    /** resolve com as janelas atuais; se pedir mais áudio e ainda há rodadas, a próxima chamada deve vir depois de addWindow */
    func solve() -> AudioResult {
        let r = AudioAligner.solve(cues, windows, durationMs, params)
        r.rounds = rounds
        if let m = r.more, !m.isEmpty {
            if rounds >= AudioSyncSession.maxRounds { r.more = nil } else { rounds += 1 }
        }
        return r
    }
}
