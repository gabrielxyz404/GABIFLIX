// O que se faz com o resultado de uma análise "near" depois de ela acabar (porte de audiosync/NearFlow.java; o app e a bancada usam este mesmo código):
//  1) Recusada ou aceite mas suspeita (erro estimado alto, ou deslocamento grande com poucas janelas): tenta as OUTRAS legendas PT contra as janelas que já foram ouvidas
//     (o áudio não se descarrega outra vez por cada candidata), por ordem PT-PT, PT-BR, com limite de legendas e de tempo; fica com a primeira que alinha de forma LIMPA.
//  2) Ainda suspeita (nenhuma outra serviu): ouve uma janela extra, mais tarde no filme, e só mantém a correção se ela a confirma; se a contradiz, ou nada prova, recusa.
// Nenhuma porta do alinhador é relaxada: isto só decide entre resultados que o alinhador já deu. Antes estragar menos do que aceitar mal.
import Foundation

enum AudioNearFlow {
    /** o áudio de uma janela (captura + VAD, ou a cache); nil = não deu / sem tempo / cancelado */
    typealias Grab = (_ startMs: Int, _ lenMs: Int) -> AudioWindow?

    final class Out {
        /** o resultado e a decisão FINAIS (da legenda ativa, ou da alternativa se altId >= 0) */
        var result: AudioResult?
        var dec = AudioDecision()
        /** a decisão da legenda ATIVA (a mesma que dec, a menos que outra legenda tenha sido escolhida: então é a da ativa, recusada ou suspeita) */
        var activeDec = AudioDecision()
        /** id (AudioCandidateScan.Cand.id) da outra legenda escolhida; -1 = fica a ativa */
        var altId = -1
        /** quantas outras legendas foram testadas (de quantas havia) e em quantos ms */
        var tried = 0, triedOf = 0
        var scanMs = 0
        /** a ativa era suspeita: foi confirmada / rebaixada a recusa pela janela extra; janelas extras ouvidas */
        var confirmed = false, demoted = false
        var confirmWins = 0
        /** o que o fluxo fez, em português (vai para o registo e para a nota do teste) */
        var note = ""
    }

    private static func variant(_ v: Int) -> String { return v == AudioPtVariant.pt ? "PT-PT" : v == AudioPtVariant.br ? "PT-BR" : "PT" }

    /**
     - cues: a legenda ATIVA (a que gerou r); heard: as janelas já ouvidas (cache); others: as outras legendas PT (sem a ativa); vazio/nil = não há
     - nearSpan: até onde, à frente da posição, contam as janelas "perto" ao testar as outras (a etapa 1)
     */
    static func finish(_ cues: [AudioCue], _ r: AudioResult, _ durMs: Int, _ nowMs: Int, _ currentDelay: Int, _ P: AudioAligner.Params, _ heard: [AudioWindow],
                       _ others: [AudioCandidateScan.Cand]?, _ lenMs: Int, _ nearSpan: Int, _ grab: Grab?, _ stop: AudioCandidateScan.Stop?) -> Out {
        let o = Out()
        o.result = r
        var d = AudioDecision.of(r, nowMs, currentDelay, P)
        o.dec = d
        o.activeDec = d
        let refused = d.kind == .refused
        // v4 passo 3 / N1: uma correção GRANDE (|desloc| >= bigShiftMs) ou com escala != 1, vista só até onde as janelas de perto chegam, só é final com uma janela confiável na 2.ª metade do filme
        // (antes este ramo nunca corria: a função saía acima dele para tudo o que não era suspeito)
        let far = P.farConfirm && d.kind == .fix && d.pieces == nil && (abs(r.rawOffsetMs) >= P.bigShiftMs || abs(r.scale - 1.0) > 1e-9)
        if !refused && !d.suspect && !far { return o }
        // 1) as outras legendas, contra o que já foi ouvido
        if let others = others, !others.isEmpty, (refused || d.suspect), heard.count >= max(1, P.altMinWins) {
            let sc = AudioCandidateScan.scan(others, heard, durMs, nowMs, nearSpan, P, stop)
            o.tried = sc.tested; o.triedOf = sc.total; o.scanMs = sc.ms
            if let b = sc.best, let bd = b.decision {
                o.altId = b.cand.id
                o.result = b.result
                o.dec = bd
                o.note = String(format: "outra legenda #%d (%@) alinha de forma limpa; %d de %d testadas em %d ms (a ativa %@)", o.altId, variant(b.cand.variant), sc.tested, sc.total, sc.ms,
                                refused ? "foi recusada" : "tinha " + d.suspectWhy)
                return o
            }
            o.note = String(format: "outras legendas: %d de %d testadas em %d ms%@, nenhuma alinha de forma limpa", sc.tested, sc.total, sc.ms, sc.limited ? " (limite)" : "")
        }
        if refused { return o }
        // 2) a correção é suspeita (erro estimado alto, ou poucos pontos para um deslocamento grande) e nenhuma outra legenda serviu, OU é uma correção grande que as janelas
        // de perto (os primeiros minutos) aceitaram: um corte mais à frente passaria despercebido. Primeiro olha para as janelas TARDIAS já ouvidas; se nenhuma decide, ouve uma
        // janela extra, mais tarde no filme. Suspeita só fica com uma confirmação; a grande só cai se for CONTRADITA (sem prova, fica: já tem as portas todas).
        // A grande pede a 2.ª metade do filme (farConfirmFrac); a suspeita só lateFrac.
        let lateFrom = far ? jround(P.farConfirmFrac * Double(durMs)) : jround(P.lateFrac * Double(durMs))
        var verdict = AudioAligner.checkUnsure
        var dev = 0.0
        for w in heard {
            let beforeLate = far ? (w.startMs + w.durationMs / 2 < lateFrom) : (Double(w.startMs) < P.lateFrac * Double(durMs))
            if beforeLate { continue }
            let ck = AudioAligner.checkModel(cues, w, r.scale, r.fitOffsetMs, P)
            if ck.verdict == AudioAligner.checkContradict { verdict = ck.verdict; dev = ck.devMs; break }
            if ck.verdict == AudioAligner.checkConfirm && verdict != AudioAligner.checkConfirm { verdict = ck.verdict; dev = ck.devMs }
        }
        if verdict == AudioAligner.checkUnsure {
            let have = heard.map { $0.startMs }
            let plan = AudioSyncSession.planConfirm(cues, r.scale, r.fitOffsetMs, durMs, P.confirmMaxWindows, lenMs, have, far ? max(0, lateFrom - lenMs / 2) : 0)
            for p in plan {
                if let s = stop, s() { break }
                guard let g = grab, let w = g(p[0], p[1]) else { continue }
                o.confirmWins += 1
                let ck = AudioAligner.checkModel(cues, w, r.scale, r.fitOffsetMs, P)
                verdict = ck.verdict; dev = ck.devMs
                if verdict != AudioAligner.checkUnsure { break }
            }
        }
        let why = d.suspect ? d.suspectWhy : abs(r.scale - 1.0) > 1e-9 && abs(r.rawOffsetMs) < P.bigShiftMs ? "escala " + String(format: "%.5f", r.scale) + " vista só nos primeiros minutos" : "deslocamento de \(jround(r.rawOffsetMs / 1000.0)) s visto só nos primeiros minutos"
        if verdict == AudioAligner.checkConfirm {
            o.confirmed = true
            o.note = (o.note.isEmpty ? "" : o.note + "; ") + String(format: "correção (%@) confirmada por uma janela mais tarde no filme (desvio %.0f ms)", why, dev)
            d.note += " [confirmada por janela tardia: \(jround(dev)) ms]"
            o.dec = d
            o.activeDec = d   // no Java a decisão é o mesmo objeto nos dois campos
            return o
        }
        if verdict == AudioAligner.checkUnsure && !d.suspect {
            o.note = (o.note.isEmpty ? "" : o.note + "; ") + "correção grande sem janela na 2.ª metade que decida: mantém-se (as portas já passaram)"
            return o
        }
        o.demoted = true
        let why2 = verdict == AudioAligner.checkContradict ? "uma janela mais tarde no filme contradiz-a (desvio \(jround(dev)) ms)" : o.confirmWins == 0 ? "não foi possível ouvir uma janela extra" : "a janela extra não prova nada"
        o.note = (o.note.isEmpty ? "" : o.note + "; ") + "correção (\(why)) NÃO confirmada: " + why2
        var n = AudioDecision()
        n.kind = .refused
        n.estErrMs = d.estErrMs
        n.suspect = true
        n.suspectWhy = why
        n.note = d.note + " [recusada: " + o.note + "]"
        n.msg = "Sem confiança: o áudio não confirma esta correção em todo o filme. Não mexi; usa o ajuste manual."
        o.dec = n
        return o
    }
}
