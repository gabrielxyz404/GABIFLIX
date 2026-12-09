package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.Locale;

/**
 * A regra de decisão do motor (o que o app faz com um Result), sem Android: aplicar, "já está certa" ou recusar. É a mesma regra do antigo
 * AudioSyncCore.fill; fica aqui para a bancada e os testes usarem exatamente o código do app. Ajuste por partes (cortes): só se a prova por trecho fecha
 * (Result.piecesOk: >= 2 janelas fortes dentro de cada trecho, concordando com o modelo do trecho, corte incerto em menos de pieceMaxSpanMs).
 */
public final class Decision {
    public static final int FIX = 0, OK = 1, REFUSED = 2;
    public int kind = REFUSED;
    public String note = "";
    /** frase pronta (português simples) para mostrar quando nada foi mexido */
    public String msg = "";
    /** modelo: tempo corrigido = scale * tempoDaLegenda + offsetMs */
    public double scale = 1.0, offsetMs;
    /** atraso (ms) que a legenda deve ter AGORA (sem partes) */
    public int targetDelay;
    public boolean drift;
    /** ajuste por partes a aplicar reescrevendo os tempos (atraso 0); null = ajuste global */
    public Segment[] pieces;
    /** erro estimado da correção (ms): o maior desvio de uma janela com fala ao modelo (o que o teste de legendas mostra) */
    public double estErrMs;
    /** correção ACEITE mas suspeita (erro estimado alto, ou deslocamento grande com poucas janelas): só vale com uma janela extra a confirmar; quem decide é NearFlow */
    public boolean suspect;
    public String suspectWhy = "";

    public static Decision of(Result r, long nowMs, int currentDelay, AudioAligner.Params P) {
        Decision o = new Decision();
        o.note = String.format(Locale.ROOT, "%s z=%.1f janelas=%d/%d%s", r.accepted ? "aceita" : "recusada", r.z, r.winsAgree, r.winsValid, r.accepted ? "" : " (" + r.reason.trim() + ")");
        if (!r.accepted && r.cutsWarning && r.piecesOk && r.segments != null && r.segments.length > 1) {
            StringBuilder sb = new StringBuilder();
            for (int k = 0; k < r.pieceStrong.length; k++) sb.append(k > 0 ? "/" : "").append(r.pieceStrong[k]);
            o.kind = FIX;
            o.pieces = r.segments;
            o.scale = r.segments[0].scale;
            o.offsetMs = r.segments[0].offsetMs;
            o.note += " por partes: aplico " + r.segments.length + " trechos (janelas fortes por trecho " + sb + ", corte incerto em " + r.pieceSpanMs / 1000 + " s)"
                    + (r.behindDropped > 0 ? " [" + r.behindDropped + " atrás da posição sem prova]" : "") + " " + java.util.Arrays.toString(r.segments);
            return o;
        }
        if (!r.accepted) {
            o.kind = REFUSED;
            o.msg = r.cutsWarning ? "A legenda parece ter cortes em relação ao filme e não consegui confirmar cada parte: não mexi. Usa o ajuste manual." : "Sem confiança: o áudio não confirma esta legenda (pode ser de outra versão do filme).";
            if (r.cutsWarning) o.note += " por partes sem prova suficiente" + (r.pieceStrong == null ? "" : " (janelas fortes por trecho " + java.util.Arrays.toString(r.pieceStrong) + ", corte incerto em " + r.pieceSpanMs / 1000 + " s)");
            return o;
        }
        if (r.segments != null && r.segments.length > 1) { o.kind = REFUSED; o.note += " por partes: não aplico"; o.msg = "A legenda parece ter cortes em relação ao filme: não mexi. Usa o ajuste manual."; return o; }
        double a = r.scale, off = r.rawOffsetMs;
        o.scale = a;
        o.offsetMs = off;
        o.drift = r.driftScale;
        double cue = (nowMs - off) / a;
        double target = (a - 1.0) * cue + off;
        target = Math.max(-600_000, Math.min(600_000, target));
        o.targetDelay = (int) (Math.round(target / 10.0) * 10);
        boolean scaled = Math.abs(a - 1.0) > 1e-9;
        o.kind = scaled || Math.abs(o.targetDelay - currentDelay) >= P.deadbandMs ? FIX : OK;
        o.note += String.format(Locale.ROOT, " escala=%.5f deslocamento=%.0f ms", a, off) + (r.driftScale ? " (deriva provada pelas janelas)" : "");
        o.estErrMs = r.winMaxDev;
        if (o.kind == FIX) markSuspect(o, r, P);
        return o;
    }

    /**
     * v4/T1-T2: a decisão que já se pode mostrar com o resultado da etapa 1 (a verificação tardia corre depois, como auditoria). null = esperar pelo resultado final (recusada, suspeita,
     * por partes, ou, com 2 janelas, qualquer coisa que não seja "já certa").
     * @param two o resultado vem de 2 janelas (T2: só "já certa" vale)
     */
    public static Decision early(Result r, long nowMs, int currentDelay, AudioAligner.Params P, boolean two) {
        Decision d = of(r, nowMs, currentDelay, P);
        if (d.kind == REFUSED || d.suspect || d.pieces != null) return null;
        if (two && d.kind != OK) return null;
        return d;
    }

    /** a auditoria confirma a decisão que já tinha sido mostrada? (mesmo tipo e, se corrige, o mesmo atraso a menos de 150 ms: nada se volta a mexer por uma diferença que não se vê) */
    public static boolean same(Decision a, Decision b) {
        if (a == null || b == null || a.kind != b.kind || a.suspect != b.suspect) return false;
        if (a.pieces != null || b.pieces != null) return false;
        if (a.kind == OK) return true;
        return Math.abs(a.targetDelay - b.targetDelay) < 150 && Math.abs(a.scale - b.scale) < 1e-9;
    }

    /**
     * Correção aceite mas suspeita: o erro estimado (maior desvio de uma janela ao modelo) passa de suspectErrMs, ou o deslocamento é grande (>= bigShiftMs) e há menos de
     * bigShiftMinWins janelas com fala para o sustentar. Uma correção suspeita não se aplica sem uma janela extra que a confirme (NearFlow); antes estragar menos do que aceitar mal.
     */
    static void markSuspect(Decision o, Result r, AudioAligner.Params P) {
        o.suspect = false;
        o.suspectWhy = "";
        if (r.bandAccepted) { o.suspect = true; o.suspectWhy = "correção por banda de " + r.bandWins + " janelas confiáveis (largura " + Math.round(r.bandSpanMs) + " ms)"; }
        else if (r.winMaxDev > P.suspectErrMs) { o.suspect = true; o.suspectWhy = "erro estimado " + Math.round(r.winMaxDev) + " ms acima de " + Math.round(P.suspectErrMs) + " ms"; }
        else if (Math.abs(r.rawOffsetMs) >= P.bigShiftMs && r.winsValid < P.bigShiftMinWins) { o.suspect = true; o.suspectWhy = "deslocamento de " + Math.round(r.rawOffsetMs / 1000.0) + " s sustentado por só " + r.winsValid + " janelas"; }
    }

    /**
     * Para o que vem da segunda tentativa e das outras candidatas (mais janelas, mais legendas testadas: mais chances de um acaso): uma correção que não muda NADA
     * perceptível em nenhum ponto do filme (|(escala-1)*t + deslocamento| abaixo da zona morta em [0, duração]) vale como "já está certa" e não mexe em nada.
     */
    public static void quiet(Decision d, long durMs, AudioAligner.Params P) {
        if (d == null || d.kind != FIX || d.pieces != null) return;
        double c0 = d.offsetMs, c1 = (d.scale - 1.0) * durMs + d.offsetMs;
        if (Math.max(Math.abs(c0), Math.abs(c1)) < P.deadbandMs) {
            d.kind = OK;
            d.suspect = false;
            d.targetDelay = 0;
            d.note += " (a mudança fica abaixo de " + P.deadbandMs + " ms em todo o filme: não mexo)";
        }
    }

    /** reescreve o tempo de uma fala da legenda pelo ajuste por partes (pieces) */
    public static long retime(Segment[] pieces, long subMs) {
        Segment cur = pieces[0];
        for (int i = 1; i < pieces.length; i++) if (subMs >= pieces[i].fromSubMs) cur = pieces[i];
        return Math.round(cur.scale * subMs + cur.offsetMs);
    }
}
