package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.ArrayList;

/**
 * Ouvir uma vez, testar todas: passa TODAS as legendas PT candidatas pelo mesmo alinhador e pelas mesmas portas, sobre as janelas de áudio já capturadas
 * (a fala do áudio não depende da legenda). Sem Android; incremental (o chamador pode parar entre uma legenda e outra); só a ORDEM e a escolha entre as
 * aceitas são daqui: nenhuma porta é relaxada. A que fica é a melhor das aceitas; nenhuma aceita = null (nada muda).
 */
public final class CandidateScan {
    public static final class Cand {
        public final int id;
        public final Cue[] cues;
        /** PtVariant.PT / BR / UNKNOWN */
        public final int variant;
        /** posição na ordem de preferência do app (menor = melhor) */
        public final int prior;
        public Cand(int id, Cue[] cues, int variant, int prior) { this.id = id; this.cues = cues; this.variant = variant; this.prior = prior; }
    }

    public static final class Row {
        public final Cand cand;
        public Result result;
        public Decision decision;
        public long ms;
        Row(Cand c) { cand = c; }
    }

    /** um passo: avalia uma legenda contra as janelas em cache */
    public static Row score(Cand c, Window[] cached, long durMs, long nowMs, int currentDelay, AudioAligner.Params P) {
        Row r = new Row(c);
        long t0 = System.nanoTime();
        r.result = AudioSyncSession.solveCached(c.cues, cached, durMs, P, 3);
        if (r.result != null) { r.decision = Decision.of(r.result, nowMs, currentDelay, P); Decision.quiet(r.decision, durMs, P); }
        r.ms = (System.nanoTime() - t0) / 1_000_000;
        return r;
    }

    /** a melhor linha aceita (FIX ou OK), ou null. Ordem: sem partes antes de por partes; depois PT-PT, PT-BR, desconhecida; depois maior z; depois a ordem do app */
    public static Row best(ArrayList<Row> rows) {
        Row b = null;
        for (Row r : rows) {
            if (r.decision == null || r.decision.kind == Decision.REFUSED) continue;
            if (b == null || better(r, b)) b = r;
        }
        return b;
    }

    private static int tier(int v) { return v == PtVariant.PT ? 0 : v == PtVariant.BR ? 1 : 2; }

    static boolean better(Row a, Row b) {
        int pa = a.decision.pieces != null ? 1 : 0, pb = b.decision.pieces != null ? 1 : 0;
        if (pa != pb) return pa < pb;
        int ta = tier(a.cand.variant), tb = tier(b.cand.variant);
        if (ta != tb) return ta < tb;
        if (Math.abs(a.result.z - b.result.z) > 1.0) return a.result.z > b.result.z;
        return a.cand.prior < b.cand.prior;
    }
}
