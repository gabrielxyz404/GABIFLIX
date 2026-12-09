// A regra de decisão do motor (porte de audiosync/Decision.java), PT-PT x PT-BR (PtVariant.java) e "ouvir uma vez, testar todas" (CandidateScan.java).
import Foundation

/** O que o app faz com um AudioResult: aplicar, "já está certa" ou recusar. Ajuste por partes só com a prova por trecho (AudioResult.piecesOk). */
struct AudioDecision {
    enum Kind { case fix, ok, refused }
    var kind: Kind = .refused
    var note = ""
    /** frase pronta (português simples) para mostrar quando nada foi mexido */
    var msg = ""
    var scale = 1.0, offsetMs = 0.0
    var targetDelay = 0
    var drift = false
    /** ajuste por partes a aplicar reescrevendo os tempos (atraso 0); nil = ajuste global */
    var pieces: [AudioSegment]? = nil
    /** erro estimado da correção (ms): o maior desvio de uma janela com fala ao modelo (o que o teste de legendas mostra) */
    var estErrMs = 0.0
    /** correção ACEITE mas suspeita (erro estimado alto, ou deslocamento grande com poucas janelas): só vale com uma janela extra a confirmar; quem decide é AudioNearFlow */
    var suspect = false
    var suspectWhy = ""

    private static func segString(_ sg: [AudioSegment]) -> String {
        return "[" + sg.map { String(format: "[legenda>=%.1fs: k=%.5f off=%+.0fms]", Double($0.fromSubMs) / 1000.0, $0.scale, $0.offsetMs) }.joined(separator: ", ") + "]"
    }

    /// Para o que vem da segunda tentativa e das outras candidatas (mais janelas, mais legendas testadas: mais chances de um acaso): uma correção que não muda NADA
    /// perceptível em nenhum ponto do filme (|(escala-1)*t + deslocamento| abaixo da zona morta em [0, duração]) vale como "já está certa" e não mexe em nada.
    static func quiet(_ d: inout AudioDecision, _ durMs: Int, _ P: AudioAligner.Params) {
        guard d.kind == .fix, d.pieces == nil else { return }
        let c0 = d.offsetMs, c1 = (d.scale - 1.0) * Double(durMs) + d.offsetMs
        if max(abs(c0), abs(c1)) < P.deadbandMs {
            d.kind = .ok
            d.suspect = false
            d.targetDelay = 0
            d.note += " (a mudança fica abaixo de \(Int(P.deadbandMs)) ms em todo o filme: não mexo)"
        }
    }

    static func of(_ r: AudioResult, _ nowMs: Int, _ currentDelay: Int, _ P: AudioAligner.Params) -> AudioDecision {
        var o = AudioDecision()
        o.note = String(format: "%@ z=%.1f janelas=%d/%d%@", r.accepted ? "aceita" : "recusada", r.z, r.winsAgree, r.winsValid,
                        r.accepted ? "" : " (" + r.reason.trimmingCharacters(in: .whitespaces) + ")")
        if !r.accepted, r.cutsWarning, r.piecesOk, let sg = r.segments, sg.count > 1 {
            o.kind = .fix
            o.pieces = sg
            o.scale = sg[0].scale
            o.offsetMs = sg[0].offsetMs
            let strongTxt: String = r.pieceStrong.map { String($0) }.joined(separator: "/")
            let behindTxt: String = r.behindDropped > 0 ? " [\(r.behindDropped) atrás da posição sem prova]" : ""
            var piecesNote: String = " por partes: aplico \(sg.count) trechos (janelas fortes por trecho " + strongTxt
            piecesNote += ", corte incerto em \(r.pieceSpanMs / 1000) s)" + behindTxt
            piecesNote += " " + segString(sg)
            o.note += piecesNote
            return o
        }
        if !r.accepted {
            o.kind = .refused
            o.msg = r.cutsWarning ? "A legenda parece ter cortes em relação ao filme e não consegui confirmar cada parte: não mexi. Usa o ajuste manual." : "Sem confiança: o áudio não confirma esta legenda (pode ser de outra versão do filme)."
            if r.cutsWarning { o.note += " por partes sem prova suficiente (janelas fortes por trecho " + r.pieceStrong.description + ", corte incerto em \(r.pieceSpanMs / 1000) s)" }
            return o
        }
        if let sg = r.segments, sg.count > 1 { o.kind = .refused; o.note += " por partes: não aplico"; o.msg = "A legenda parece ter cortes em relação ao filme: não mexi. Usa o ajuste manual."; return o }
        let a = r.scale, off = r.rawOffsetMs
        o.scale = a
        o.offsetMs = off
        o.drift = r.driftScale
        let cue = (Double(nowMs) - off) / a
        var target = (a - 1.0) * cue + off
        target = max(-600_000, min(600_000, target))
        o.targetDelay = jround(target / 10.0) * 10
        let scaled = abs(a - 1.0) > 1e-9
        o.kind = (scaled || abs(Double(o.targetDelay - currentDelay)) >= P.deadbandMs) ? .fix : .ok
        o.note += String(format: " escala=%.5f deslocamento=%.0f ms", a, off) + (r.driftScale ? " (deriva provada pelas janelas)" : "")
        o.estErrMs = r.winMaxDev
        if o.kind == .fix { markSuspect(&o, r, P) }
        return o
    }

    /**
     * v4/T1-T2: a decisão que já se pode mostrar com o resultado da etapa 1 (a verificação tardia corre depois, como auditoria). nil = esperar pelo resultado final (recusada, suspeita,
     * por partes, ou, com 2 janelas, qualquer coisa que não seja "já certa").
     */
    static func early(_ r: AudioResult, _ nowMs: Int, _ currentDelay: Int, _ P: AudioAligner.Params, two: Bool) -> AudioDecision? {
        let d = of(r, nowMs, currentDelay, P)
        if d.kind == .refused || d.suspect || d.pieces != nil { return nil }
        if two && d.kind != .ok { return nil }
        return d
    }

    /** a auditoria confirma a decisão que já tinha sido mostrada? (mesmo tipo e, se corrige, o mesmo atraso a menos de 150 ms: nada se volta a mexer por uma diferença que não se vê) */
    static func same(_ a: AudioDecision?, _ b: AudioDecision?) -> Bool {
        guard let a = a, let b = b, a.kind == b.kind, a.suspect == b.suspect else { return false }
        if a.pieces != nil || b.pieces != nil { return false }
        if a.kind == .ok { return true }
        return abs(a.targetDelay - b.targetDelay) < 150 && abs(a.scale - b.scale) < 1e-9
    }

    /**
     * Correção aceite mas suspeita: o erro estimado (maior desvio de uma janela ao modelo) passa de suspectErrMs, ou o deslocamento é grande (>= bigShiftMs) e há menos de
     * bigShiftMinWins janelas com fala para o sustentar. Uma correção suspeita não se aplica sem uma janela extra que a confirme (AudioNearFlow); antes estragar menos do que aceitar mal.
     */
    static func markSuspect(_ o: inout AudioDecision, _ r: AudioResult, _ P: AudioAligner.Params) {
        o.suspect = false
        o.suspectWhy = ""
        if r.bandAccepted { o.suspect = true; o.suspectWhy = "correção por banda de \(r.bandWins) janelas confiáveis (largura \(jround(r.bandSpanMs)) ms)" }
        else if r.winMaxDev > P.suspectErrMs { o.suspect = true; o.suspectWhy = "erro estimado \(jround(r.winMaxDev)) ms acima de \(jround(P.suspectErrMs)) ms" }
        else if abs(r.rawOffsetMs) >= P.bigShiftMs && r.winsValid < P.bigShiftMinWins { o.suspect = true; o.suspectWhy = "deslocamento de \(jround(r.rawOffsetMs / 1000.0)) s sustentado por só \(r.winsValid) janelas" }
    }

    /** novo tempo de uma fala da legenda pelo ajuste por partes */
    static func retime(_ pieces: [AudioSegment], _ subMs: Int) -> Int {
        var cur = pieces[0]
        for i in 1..<max(1, pieces.count) where subMs >= pieces[i].fromSubMs { cur = pieces[i] }
        return jround(cur.scale * Double(subMs) + cur.offsetMs)
    }
}

/** Português de Portugal ou do Brasil de uma legenda (porte de PtVariant.java): só desempata entre legendas que o áudio já confirmou. 0 = PT-PT, 1 = PT-BR, 2 = não se sabe. */
enum AudioPtVariant {
    static let pt = 0, br = 1, unknown = 2
    private static let ptWords = [" tu ", " estás ", " ecrã ", " autocarro ", " telemóvel ", " pequeno-almoço ", " comboio ", " miúdo ", " rapariga ", " gajo ", " facto ", " equipa ", " fixe ", " pá ", " vocês ", " contigo ", " ficheiro ", " casa de banho ", " camião ", " frigorífico ", " bué ", " mesmo ", " a fazer ", " a dizer ", " a ver ", " a falar ", " a fugir ", " a tentar "]
    private static let brWords = [" você ", " ônibus ", " celular ", " café da manhã ", " cara ", " garota ", " garoto ", " time ", " fazendo ", " dizendo ", " trem ", " legal ", " gente ", " pra ", " a gente ", " banheiro ", " geladeira ", " caminhão ", " tá ", " né ", " vc ", " tô ", " moça ", " mano ", " falando ", " tentando "]

    static func detect(_ lang: String?, _ text: String?) -> Int {
        let l = (lang ?? "").lowercased()
        var tag = unknown
        if l == "pt-pt" || l == "ptpt" { tag = pt }
        else if l == "pob" || l == "pt-br" || l == "ptb" || l == "ptbr" { tag = br }
        let tx = fromText(text)
        if tx != unknown { return tx }
        return tag
    }

    static func fromText(_ text: String?) -> Int {
        guard let text = text, !text.isEmpty else { return unknown }
        var sb = " "
        var n = 0
        for ch in text.lowercased() {
            if n >= 400_000 { break }
            n += 1
            if ch.isLetter || ch == "-" { sb.append(ch) } else if sb.last != " " { sb.append(" ") }
        }
        sb += " "
        var p = 0, b = 0
        for w in ptWords { p += count(sb, w) }
        for w in brWords { b += count(sb, w) }
        p -= count(sb, " mesmo ")
        if p >= 6 && p >= 2 * b { return pt }
        if b >= 6 && b >= 2 * p { return br }
        return unknown
    }

    private static func count(_ t: String, _ w: String) -> Int {
        var n = 0
        var from = t.startIndex
        while let r = t.range(of: w, range: from..<t.endIndex) {
            n += 1
            from = t.index(r.upperBound, offsetBy: -1)
        }
        return n
    }
}

/** Ouvir uma vez, testar todas (porte de CandidateScan.java): todas as legendas PT passam pelo mesmo alinhador e pelas mesmas portas sobre as janelas já ouvidas. */
enum AudioCandidateScan {
    struct Cand {
        let id: Int
        let cues: [AudioCue]
        /** AudioPtVariant */
        let variant: Int
        /** posição na ordem de preferência do app (menor = melhor) */
        let prior: Int
    }

    struct Row {
        let cand: Cand
        var result: AudioResult?
        var decision: AudioDecision?
        var ms = 0
    }

    static func score(_ c: Cand, _ cached: [AudioWindow], _ durMs: Int, _ nowMs: Int, _ currentDelay: Int, _ P: AudioAligner.Params) -> Row {
        var r = Row(cand: c)
        let t0 = Int(DispatchTime.now().uptimeNanoseconds / 1_000_000)
        // v4 passo 3 / R1: a aceitação por banda é para a legenda ATIVA; uma legenda que vai TROCAR a escolhida tem de passar nas portas todas
        var Pn = P
        Pn.band = false
        r.result = AudioSyncSession.solveCached(c.cues, cached, durMs, Pn, 3)
        if let res = r.result { var d = AudioDecision.of(res, nowMs, currentDelay, P); AudioDecision.quiet(&d, durMs, P); r.decision = d }
        r.ms = Int(DispatchTime.now().uptimeNanoseconds / 1_000_000) - t0
        return r
    }

    static func best(_ rows: [Row]) -> Row? {
        var b: Row? = nil
        for r in rows {
            guard let d = r.decision, d.kind != .refused else { continue }
            if b == nil || better(r, b!) { b = r }
        }
        return b
    }

    static func tier(_ v: Int) -> Int { return v == AudioPtVariant.pt ? 0 : v == AudioPtVariant.br ? 1 : 2 }

    static func better(_ a: Row, _ b: Row) -> Bool {
        let pa = a.decision!.pieces != nil ? 1 : 0, pb = b.decision!.pieces != nil ? 1 : 0
        if pa != pb { return pa < pb }
        let ta = tier(a.cand.variant), tb = tier(b.cand.variant)
        if ta != tb { return ta < tb }
        let za = a.result!.z, zb = b.result!.z
        if abs(za - zb) > 1.0 { return za > zb }
        return a.cand.prior < b.cand.prior
    }

    /** quando parar (cancelamento, prazo): chamado entre uma legenda e outra */
    typealias Stop = () -> Bool

    /** o resultado de uma passagem pelas outras legendas */
    struct Scan {
        var rows: [Row] = []
        var best: Row? = nil
        var tested = 0, total = 0
        var limited = false
        var ms = 0
    }

    /**
     * "Limpa": aceite SEM partes, sem ser suspeita (erro estimado <= suspectErrMs; deslocamento grande só com janelas que cheguem). É o que se pede a uma legenda
     * que vai TROCAR a escolhida: a troca nunca pode trazer um erro maior do que o que se queria evitar.
     */
    static func clean(_ r: Row?, _ P: AudioAligner.Params) -> Bool {
        guard let r = r, let d = r.decision, r.result != nil else { return false }
        return d.kind != .refused && d.pieces == nil && !d.suspect && d.estErrMs <= P.suspectErrMs
    }

    /** as legendas por ordem de tentativa: PT-PT, PT-BR, desconhecida; dentro de cada variante, a ordem do app (ordenação estável como a do Java) */
    static func order(_ others: [Cand]) -> [Cand] {
        let idx = others.enumerated().sorted { a, b in
            let t = tier(a.element.variant) - tier(b.element.variant)
            if t != 0 { return t < 0 }
            if a.element.prior != b.element.prior { return a.element.prior < b.element.prior }
            return a.offset < b.offset
        }
        return idx.map { $0.element }
    }

    /** primeiro as janelas PERTO de onde se está (as da etapa 1): as de longe, escolhidas para a legenda errada, discordam por causa da deriva da referência e recusavam a certa */
    static func scoreNear(_ c: Cand, _ ws: [AudioWindow], _ durMs: Int, _ nowMs: Int, _ nearSpanMs: Int, _ P: AudioAligner.Params) -> Row {
        if ws.count > 3 {
            let near = ws.filter { $0.startMs >= nowMs && $0.startMs <= nowMs + nearSpanMs }
            if near.count >= 2 && near.count < ws.count {
                let rn = score(c, near, durMs, nowMs, 0, P)
                if let d = rn.decision, d.kind == .fix || d.kind == .ok { return rn }
            }
        }
        return score(c, ws, durMs, nowMs, 0, P)
    }

    /**
     * Outras legendas PT contra as janelas JÁ capturadas (o áudio não se volta a descarregar por cada candidata): por ordem PT-PT, PT-BR, desconhecida; pára na primeira
     * LIMPA, ao fim de altMaxCands legendas, ao fim de altMaxMs de tempo ou quando stop(). Nenhuma porta é relaxada; devolve a melhor limpa (ou, sem nenhuma limpa,
     * a melhor por partes com prova: o ajuste por partes já tem a sua prova por trecho), ou nil.
     */
    static func scan(_ others: [Cand]?, _ ws: [AudioWindow], _ durMs: Int, _ nowMs: Int, _ nearSpanMs: Int, _ P: AudioAligner.Params, _ stop: Stop?) -> Scan {
        var sc = Scan()
        sc.total = others?.count ?? 0
        guard let others = others, !others.isEmpty, !ws.isEmpty else { return sc }
        let t0 = DispatchTime.now().uptimeNanoseconds
        for c in order(others) {
            if let s = stop, s() { sc.limited = true; break }
            if sc.tested >= P.altMaxCands || Int((DispatchTime.now().uptimeNanoseconds - t0) / 1_000_000) > P.altMaxMs { sc.limited = true; break }
            let r = scoreNear(c, ws, durMs, nowMs, nearSpanMs, P)
            sc.tested += 1
            sc.rows.append(r)
            if clean(r, P) { break }
        }
        sc.best = bestClean(sc.rows, P)
        sc.ms = Int((DispatchTime.now().uptimeNanoseconds - t0) / 1_000_000)
        return sc
    }

    /** a melhor entre as limpas (PT-PT antes de PT-BR, depois z, depois a ordem do app); sem limpas, a melhor aceite POR PARTES; senão nil */
    static func bestClean(_ rows: [Row], _ P: AudioAligner.Params) -> Row? {
        var b: Row? = nil
        for r in rows where clean(r, P) && (b == nil || better(r, b!)) { b = r }
        if b != nil { return b }
        for r in rows {
            guard let d = r.decision, d.kind != .refused, d.pieces != nil else { continue }
            if b == nil || better(r, b!) { b = r }
        }
        return b
    }
}
