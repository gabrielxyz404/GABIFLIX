import io.github.gabrielxyz404.gabiflix.audiosync.*;
import java.util.*;

/** Gera as linhas esperadas da paridade do motor automático (ouvir uma vez/testar todas, por partes, motivo): o Swift tem de imprimir EXATAMENTE as mesmas. */
public class MotorAutoParity {
    static final long DUR = 5_400_000L;

    static Cue[] gen(long seed) {
        Random r = new Random(seed);
        ArrayList<Cue> out = new ArrayList<>();
        long t = 30_000;
        while (t < DUR - 60_000) {
            if (r.nextDouble() < 0.02) t += 60_000 + r.nextInt(120_000);
            long d = 1200 + r.nextInt(3000);
            out.add(new Cue(t, t + d, (int) (d / 70), true));
            t += d + 300 + r.nextInt(7000);
        }
        return out.toArray(new Cue[0]);
    }

    static Window win(Cue[] truth, long st, long len, Random r) {
        float[] p = new float[(int) (len / 10)];
        for (Cue c : truth) {
            long b = c.speechEnd(true);
            for (long x = Math.max(c.startMs, st); x < Math.min(b, st + len); x += 10) p[(int) ((x - st) / 10)] = 0.9f;
        }
        for (int i = 0; i < p.length; i++) p[i] = Math.max(0f, Math.min(1f, p[i] + (float) ((r.nextDouble() - 0.5) * 0.4)));
        return new Window(st, p);
    }

    static Cue[] shift(Cue[] c, long o) {
        Cue[] x = new Cue[c.length];
        for (int i = 0; i < c.length; i++) x[i] = new Cue(c[i].startMs + o, c[i].endMs + o, c[i].chars, c[i].speech);
        return x;
    }

    public static void main(String[] a) throws Exception {
        AudioAligner.Params P = new AudioAligner.Params();
        int lo = a.length > 0 ? Integer.parseInt(a[0]) : 4, hi = a.length > 1 ? Integer.parseInt(a[1]) : 6;
        for (int seed = lo; seed <= hi; seed++) {
            Cue[] truth = gen(seed);
            Random r = new Random(seed * 31L);
            Cue[] s3 = shift(truth, 3000);
            long[][] plan = AudioSyncSession.planUnion(AudioSyncSession.planDense(s3, DUR, 3, 90000), AudioSyncSession.planSpread(s3, DUR, 6, 90000), 90000);
            Window[] ws = new Window[plan.length];
            for (int i = 0; i < ws.length; i++) ws[i] = win(truth, plan[i][0], plan[i][1], r);
            Cue[][] cs = {gen(900 + seed), s3, gen(950 + seed), shift(truth, -2500), truth};
            int[] vr = {PtVariant.PT, PtVariant.BR, PtVariant.BR, PtVariant.PT, PtVariant.UNKNOWN};
            ArrayList<CandidateScan.Row> rows = new ArrayList<>();
            for (int i = 0; i < cs.length; i++) {
                CandidateScan.Row row = CandidateScan.score(new CandidateScan.Cand(i, cs[i], vr[i], i), ws, DUR, 0, 0, P);
                rows.add(row);
                System.out.println(String.format(Locale.ROOT, "scan seed=%d row=%d kind=%d target=%d z=%.1f acc=%d reasonEmpty=%d", seed, i, row.decision.kind, row.decision.targetDelay, row.result.z, row.result.accepted ? 1 : 0, row.result.accepted || !row.result.reason.trim().isEmpty() ? 0 : 1));
            }
            CandidateScan.Row b = CandidateScan.best(rows);
            System.out.println("scan seed=" + seed + " best=" + (b == null ? -1 : b.cand.id));
            // cortes: legenda de uma versão com 20 s a menos aos 45 min
            ArrayList<Cue> o = new ArrayList<>();
            for (Cue q : truth) {
                if (q.startMs < 2_700_000) o.add(q);
                else if (q.startMs >= 2_720_000) o.add(new Cue(q.startMs - 20_000, q.endMs - 20_000, q.chars, true));
            }
            final Cue[] sc = o.toArray(new Cue[0]);
            final Random rr = new Random(seed * 77L);
            Result res = AudioSyncSession.analyze(sc, DUR, 6, 90000, (st, ln, i, tot) -> win(truth, st, ln, rr), P, true, 3, null);
            Decision d = Decision.of(res, 0, 0, P);
            StringBuilder sb = new StringBuilder();
            if (d.pieces != null) for (Segment s : d.pieces) sb.append(Math.round(s.offsetMs)).append(',');
            System.out.println(String.format(Locale.ROOT, "cut seed=%d kind=%d pieces=%d offs=%s strong=%s span=%d ok=%d windows=%d", seed, d.kind, d.pieces == null ? 0 : d.pieces.length, sb,
                    res.pieceStrong == null ? "-" : Arrays.toString(res.pieceStrong), res.pieceSpanMs, res.piecesOk ? 1 : 0, res.windows));
        }
        String pt = "Tu estás a fazer isto no ecrã do telemóvel. Tu vais ao autocarro? Estás a ver o miúdo e a rapariga? O gajo é fixe. A equipa vai ao comboio. Tu estás bem? Pá, o facto é esse. ";
        String br = "Você está fazendo isso no celular. Você vai de ônibus? O cara e a garota estão no trem. Legal, a gente vai pra casa. Você tá bem? O time está falando. ";
        System.out.println("variant " + PtVariant.detect("por", pt + pt) + " " + PtVariant.detect("por", br + br) + " " + PtVariant.detect("pt-pt", br + br) + " " + PtVariant.detect("pob", "Olá.") + " " + PtVariant.detect("pt-pt", "Olá.") + " " + PtVariant.detect("por", "Olá."));
        long[][] pf = AudioSyncSession.planFresh(gen(3), DUR, 3, 90000, new long[]{1000000, 2000000});
        StringBuilder sb = new StringBuilder("fresh");
        for (long[] x : pf) sb.append(' ').append(x[0]);
        System.out.println(sb);
        // segunda tentativa com UMA só legenda candidata: a mesma legenda pontuada nas janelas da 1a tentativa e depois com janelas novas somadas as ouvidas
        for (int seed = lo; seed <= hi; seed++) {
            Cue[] truth = gen(seed);
            Random r = new Random(seed * 53L);
            Cue[] s3 = shift(truth, 3000);
            long[][] p1 = AudioSyncSession.planDense(s3, DUR, 3, 90000);
            ArrayList<Window> w = new ArrayList<>();
            for (long[] q : p1) w.add(win(truth, q[0], q[1], r));
            CandidateScan.Cand c1 = new CandidateScan.Cand(0, s3, PtVariant.PT, 0);
            CandidateScan.Row r1 = CandidateScan.score(c1, w.toArray(new Window[0]), DUR, 0, 0, P);
            long[] have = new long[w.size()];
            for (int i = 0; i < have.length; i++) have[i] = w.get(i).startMs;
            long[][] pl = AudioSyncSession.planFresh(s3, DUR, 3, 90000, have);
            for (long[] q : pl) w.add(win(truth, q[0], q[1], r));
            CandidateScan.Row r2 = CandidateScan.score(c1, w.toArray(new Window[0]), DUR, 0, 0, P);
            System.out.println(String.format(Locale.ROOT, "single seed=%d first=%d/%d z=%.1f second=%d/%d z=%.1f windows=%d", seed, r1.decision.kind, r1.decision.targetDelay, r1.result.z, r2.decision.kind, r2.decision.targetDelay, r2.result.z, w.size()));
        }
    }
}
