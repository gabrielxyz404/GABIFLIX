package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.List;
import java.util.Locale;

/**
 * O que se faz com o resultado de uma análise "near" depois de ela acabar (sem Android; o app e a bancada usam este mesmo código):
 * <ol>
 *   <li><b>Recusada ou aceite mas suspeita</b> (erro estimado alto, ou deslocamento grande com poucas janelas): tenta as OUTRAS legendas PT contra as janelas que já foram ouvidas
 *       (o áudio não se descarrega outra vez por cada candidata), por ordem PT-PT, PT-BR, com limite de legendas e de tempo; fica com a primeira que alinha de forma LIMPA.</li>
 *   <li><b>Ainda suspeita</b> (nenhuma outra serviu): ouve uma janela extra, mais tarde no filme, e só mantém a correção se ela a confirma; se a contradiz, ou nada prova, recusa.</li>
 * </ol>
 * Nenhuma porta do alinhador é relaxada: isto só decide entre resultados que o alinhador já deu. Antes estragar menos do que aceitar mal.
 */
public final class NearFlow {
    private NearFlow() {}

    /** o áudio de uma janela (captura + VAD, ou a cache); null = não deu / sem tempo / cancelado */
    public interface Grab { Window get(long startMs, long lenMs) throws Exception; }

    public static final class Out {
        /** o resultado e a decisão FINAIS (da legenda ativa, ou da alternativa se altId >= 0) */
        public Result result;
        public Decision dec;
        /** a decisão da legenda ATIVA (a mesma que dec, a menos que outra legenda tenha sido escolhida: então é a da ativa, recusada ou suspeita) */
        public Decision activeDec;
        /** id (CandidateScan.Cand.id) da outra legenda escolhida; -1 = fica a ativa */
        public int altId = -1;
        /** quantas outras legendas foram testadas (de quantas havia) e em quantos ms */
        public int tried, triedOf;
        public long scanMs;
        /** a ativa era suspeita: foi confirmada / rebaixada a recusa pela janela extra; janelas extras ouvidas */
        public boolean confirmed, demoted;
        public int confirmWins;
        /** o que o fluxo fez, em português (vai para o registo e para a nota do teste) */
        public String note = "";
    }

    /**
     * @param cues     a legenda ATIVA (a que gerou r)
     * @param heard    as janelas já ouvidas (cache)
     * @param others   as outras legendas PT (sem a ativa); vazio/null = não há
     * @param nearSpan até onde, à frente da posição, contam as janelas "perto" ao testar as outras (a etapa 1)
     */
    public static Out finish(Cue[] cues, Result r, long durMs, long nowMs, int currentDelay, AudioAligner.Params P, Window[] heard, List<CandidateScan.Cand> others,
                             long lenMs, long nearSpan, Grab grab, CandidateScan.Stop stop) throws Exception {
        Out o = new Out();
        o.result = r;
        Decision d = Decision.of(r, nowMs, currentDelay, P);
        o.dec = d;
        o.activeDec = d;
        boolean refused = d.kind == Decision.REFUSED;
        // v4 passo 3 / N1: uma correção GRANDE (|desloc| >= bigShiftMs) ou com escala != 1, vista só até onde as janelas de perto chegam, só é final com uma janela confiável na 2.ª metade do filme
        // (antes este ramo nunca corria: a função saía acima dele para tudo o que não era suspeito)
        boolean far = P.farConfirm && d.kind == Decision.FIX && d.pieces == null && (Math.abs(r.rawOffsetMs) >= P.bigShiftMs || Math.abs(r.scale - 1.0) > 1e-9);
        if (!refused && !d.suspect && !far) return o;
        // 1) as outras legendas, contra o que já foi ouvido
        if ((refused || d.suspect) && others != null && !others.isEmpty() && heard != null && heard.length >= Math.max(1, P.altMinWins)) {
            CandidateScan.Scan sc = CandidateScan.scan(others, heard, durMs, nowMs, nearSpan, P, stop);
            o.tried = sc.tested; o.triedOf = sc.total; o.scanMs = sc.ms;
            if (sc.best != null && sc.best.decision != null) {
                o.altId = sc.best.cand.id;
                o.result = sc.best.result;
                o.dec = sc.best.decision;
                o.note = String.format(Locale.ROOT, "outra legenda #%d (%s) alinha de forma limpa; %d de %d testadas em %d ms (a ativa %s)", o.altId, variant(sc.best.cand.variant), sc.tested, sc.total, sc.ms,
                        refused ? "foi recusada" : "tinha " + d.suspectWhy);
                return o;
            }
            o.note = String.format(Locale.ROOT, "outras legendas: %d de %d testadas em %d ms%s, nenhuma alinha de forma limpa", sc.tested, sc.total, sc.ms, sc.limited ? " (limite)" : "");
        }
        if (refused) return o;
        // 2) a correção é suspeita (erro estimado alto, ou poucos pontos para um deslocamento grande) e nenhuma outra legenda serviu, OU é uma correção grande que as janelas
        // de perto (os primeiros minutos) aceitaram: um corte mais à frente passaria despercebido. Primeiro olha para as janelas TARDIAS já ouvidas; se nenhuma decide, ouve uma
        // janela extra, mais tarde no filme. Suspeita só fica com uma confirmação; a grande só cai se for CONTRADITA (sem prova, fica: já tem as portas todas).
        // A grande pede a 2.ª metade do filme (farConfirmFrac); a suspeita só lateFrac.
        final long lateFrom = far ? Math.round(P.farConfirmFrac * durMs) : Math.round(P.lateFrac * durMs);
        int verdict = AudioAligner.CHECK_UNSURE;
        double dev = 0;
        if (heard != null) for (Window w : heard) {
            if (far ? w.startMs + w.durationMs() / 2 < lateFrom : w.startMs < P.lateFrac * durMs) continue;
            AudioAligner.ModelCheck ck = AudioAligner.checkModel(cues, w, r.scale, r.fitOffsetMs, P);
            if (ck.verdict == AudioAligner.CHECK_CONTRADICT) { verdict = ck.verdict; dev = ck.devMs; break; }
            if (ck.verdict == AudioAligner.CHECK_CONFIRM && verdict != AudioAligner.CHECK_CONFIRM) { verdict = ck.verdict; dev = ck.devMs; }
        }
        if (verdict == AudioAligner.CHECK_UNSURE) {
            long[] have = new long[heard == null ? 0 : heard.length];
            for (int i = 0; i < have.length; i++) have[i] = heard[i].startMs;
            long[][] plan = AudioSyncSession.planConfirm(cues, r.scale, r.fitOffsetMs, durMs, P.confirmMaxWindows, lenMs, have, far ? Math.max(0, lateFrom - lenMs / 2) : 0);
            for (long[] p : plan) {
                if (stop != null && stop.now()) break;
                Window w = grab == null ? null : grab.get(p[0], p[1]);
                if (w == null) continue;
                o.confirmWins++;
                AudioAligner.ModelCheck ck = AudioAligner.checkModel(cues, w, r.scale, r.fitOffsetMs, P);
                verdict = ck.verdict; dev = ck.devMs;
                if (verdict != AudioAligner.CHECK_UNSURE) break;
            }
        }
        String why = d.suspect ? d.suspectWhy : Math.abs(r.scale - 1.0) > 1e-9 && Math.abs(r.rawOffsetMs) < P.bigShiftMs ? "escala " + String.format(Locale.ROOT, "%.5f", r.scale) + " vista só nos primeiros minutos" : "deslocamento de " + Math.round(r.rawOffsetMs / 1000.0) + " s visto só nos primeiros minutos";
        if (verdict == AudioAligner.CHECK_CONFIRM) {
            o.confirmed = true;
            o.note = (o.note.isEmpty() ? "" : o.note + "; ") + String.format(Locale.ROOT, "correção (%s) confirmada por uma janela mais tarde no filme (desvio %.0f ms)", why, dev);
            d.note += " [confirmada por janela tardia: " + Math.round(dev) + " ms]";
            return o;
        }
        if (verdict == AudioAligner.CHECK_UNSURE && !d.suspect) {
            o.note = (o.note.isEmpty() ? "" : o.note + "; ") + "correção grande sem janela na 2.ª metade que decida: mantém-se (as portas já passaram)";
            return o;
        }
        o.demoted = true;
        o.note = (o.note.isEmpty() ? "" : o.note + "; ") + String.format(Locale.ROOT, "correção (%s) NÃO confirmada: %s", why,
                verdict == AudioAligner.CHECK_CONTRADICT ? "uma janela mais tarde no filme contradiz-a (desvio " + Math.round(dev) + " ms)" : o.confirmWins == 0 ? "não foi possível ouvir uma janela extra" : "a janela extra não prova nada");
        Decision n = new Decision();
        n.kind = Decision.REFUSED;
        n.estErrMs = d.estErrMs;
        n.suspect = true;
        n.suspectWhy = why;
        n.note = d.note + " [recusada: " + o.note + "]";
        n.msg = "Sem confiança: o áudio não confirma esta correção em todo o filme. Não mexi; usa o ajuste manual.";
        o.dec = n;
        return o;
    }

    private static String variant(int v) { return v == PtVariant.PT ? "PT-PT" : v == PtVariant.BR ? "PT-BR" : "PT"; }
}
