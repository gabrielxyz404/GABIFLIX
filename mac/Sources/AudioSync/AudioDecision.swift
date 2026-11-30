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
            o.note += " por partes: aplico \(sg.count) trechos (janelas fortes por trecho " + r.pieceStrong.map { String($0) }.joined(separator: "/") + ", corte incerto em \(r.pieceSpanMs / 1000) s) " + segString(sg)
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
        return o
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
        r.result = AudioSyncSession.solveCached(c.cues, cached, durMs, P, 3)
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

    private static func tier(_ v: Int) -> Int { return v == AudioPtVariant.pt ? 0 : v == AudioPtVariant.br ? 1 : 2 }

    static func better(_ a: Row, _ b: Row) -> Bool {
        let pa = a.decision!.pieces != nil ? 1 : 0, pb = b.decision!.pieces != nil ? 1 : 0
        if pa != pb { return pa < pb }
        let ta = tier(a.cand.variant), tb = tier(b.cand.variant)
        if ta != tb { return ta < tb }
        let za = a.result!.z, zb = b.result!.z
        if abs(za - zb) > 1.0 { return za > zb }
        return a.cand.prior < b.cand.prior
    }
}
