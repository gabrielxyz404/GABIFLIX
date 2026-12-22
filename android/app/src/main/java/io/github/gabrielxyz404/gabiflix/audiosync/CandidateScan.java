package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.ArrayList;
import java.util.List;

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
        // v4 passo 3 / R1: a aceitação por banda é para a legenda ATIVA; uma legenda que vai TROCAR a escolhida tem de passar nas portas todas
        boolean band0 = P.band;
        P.band = false;
        try { r.result = AudioSyncSession.solveCached(c.cues, cached, durMs, P, 3); } finally { P.band = band0; }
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

    /** quando parar (cancelamento, prazo): chamado entre uma legenda e outra */
    public interface Stop { boolean now(); }

    /** o resultado de uma passagem pelas outras legendas */
    public static final class Scan {
        public final ArrayList<Row> rows = new ArrayList<>();
        public Row best;
        public int tested, total;
        public boolean limited;
        public long ms;
    }

    /**
     * "Limpa": aceite SEM partes, sem ser suspeita (erro estimado <= suspectErrMs; deslocamento grande só com janelas que cheguem). É o que se pede a uma legenda
     * que vai TROCAR a escolhida: a troca nunca pode trazer um erro maior do que o que se queria evitar.
     */
    public static boolean clean(Row r, AudioAligner.Params P) {
        return r != null && r.decision != null && r.decision.kind != Decision.REFUSED && r.decision.pieces == null && !r.decision.suspect && r.result != null
                && r.decision.estErrMs <= P.suspectErrMs;
    }

    /** as legendas por ordem de tentativa: PT-PT, PT-BR, desconhecida; dentro de cada variante, a ordem do app */
    public static ArrayList<Cand> order(List<Cand> others) {
        ArrayList<Cand> o = new ArrayList<>(others);
        java.util.Collections.sort(o, (a, b) -> { int t = Integer.compare(tier(a.variant), tier(b.variant)); return t != 0 ? t : Integer.compare(a.prior, b.prior); });
        return o;
    }

    /** primeiro as janelas PERTO de onde se está (as da etapa 1): as de longe, escolhidas para a legenda errada, discordam por causa da deriva da referência e recusavam a certa */
    public static Row scoreNear(Cand c, Window[] ws, long durMs, long nowMs, long nearSpanMs, AudioAligner.Params P) {
        if (ws.length > 3) {
            ArrayList<Window> near = new ArrayList<>();
            for (Window w : ws) if (w.startMs >= nowMs && w.startMs <= nowMs + nearSpanMs) near.add(w);
            if (near.size() >= 2 && near.size() < ws.length) {
                Row rn = score(c, near.toArray(new Window[0]), durMs, nowMs, 0, P);
                if (rn.decision != null && (rn.decision.kind == Decision.FIX || rn.decision.kind == Decision.OK)) return rn;
            }
        }
        return score(c, ws, durMs, nowMs, 0, P);
    }

    /**
     * Outras legendas PT contra as janelas JÁ capturadas (o áudio não se volta a descarregar por cada candidata): por ordem PT-PT, PT-BR, desconhecida; pára na primeira
     * LIMPA, ao fim de altMaxCands legendas, ao fim de altMaxMs de tempo ou quando stop.now(). Nenhuma porta é relaxada; devolve a melhor limpa (ou, sem nenhuma limpa,
     * a melhor por partes com prova: o ajuste por partes já tem a sua prova por trecho), ou null.
     */
    public static Scan scan(List<Cand> others, Window[] ws, long durMs, long nowMs, long nearSpanMs, AudioAligner.Params P, Stop stop) {
        Scan sc = new Scan();
        sc.total = others == null ? 0 : others.size();
        if (others == null || others.isEmpty() || ws == null || ws.length == 0) return sc;
        long t0 = System.nanoTime();
        for (Cand c : order(others)) {
            if (stop != null && stop.now()) { sc.limited = true; break; }
            if (sc.tested >= P.altMaxCands || (System.nanoTime() - t0) / 1_000_000 > P.altMaxMs) { sc.limited = true; break; }
            Row r = scoreNear(c, ws, durMs, nowMs, nearSpanMs, P);
            sc.tested++;
            sc.rows.add(r);
            if (clean(r, P)) break;
        }
        sc.best = bestClean(sc.rows, P);
        sc.ms = (System.nanoTime() - t0) / 1_000_000;
        return sc;
    }

    /** a melhor entre as limpas (PT-PT antes de PT-BR, depois z, depois a ordem do app); sem limpas, a melhor aceite POR PARTES; senão null */
    public static Row bestClean(ArrayList<Row> rows, AudioAligner.Params P) {
        Row b = null;
        for (Row r : rows) if (clean(r, P) && (b == null || better(r, b))) b = r;
        if (b != null) return b;
        for (Row r : rows) {
            if (r.decision == null || r.decision.kind == Decision.REFUSED || r.decision.pieces == null) continue;
            if (b == null || better(r, b)) b = r;
        }
        return b;
    }
}
