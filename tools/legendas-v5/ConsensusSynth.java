package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.*;

/**
 * Legendas v5 / F1: o consenso por tempos em casos sintéticos sobre o ritmo REAL de falas do Rocky IV (a legenda eng CiNEFiLE como "verdade"):
 * escala + deslocamento conhecidos com ruído e falas a menos, deriva, cortes, outra montagem (não deve agrupar), legendas sem relação, poucas falas.
 * Uso: ConsensusSynth fixture.json
 */
public class ConsensusSynth {
    static int bad = 0;
    static void check(boolean ok, String msg) { System.out.println((ok ? "OK     " : "FALHA  ") + msg); if (!ok) bad++; }

    /** deriva a legenda: tempoA = (tempoB - off)/k, ruído de início gaussiano (sd ms), cada fala some com probabilidade drop; remove [cutFrom,cutTo) de B e fecha o vão */
    static Consensus.Track derive(String id, long[] bs, long[] be, double k, double off, double sd, double drop, long cutFrom, long cutTo, Random r) {
        ArrayList<long[]> out = new ArrayList<>();
        long gap = cutTo - cutFrom;
        for (int i = 0; i < bs.length; i++) {
            if (bs[i] >= cutFrom && bs[i] < cutTo) continue;
            if (r.nextDouble() < drop) continue;
            long s = bs[i], e = be[i];
            if (gap > 0 && s >= cutTo) { s -= gap; e -= gap; }
            double j = r.nextGaussian() * sd;
            long a = Math.round((s - off) / k + j), b = Math.round((e - off) / k + j);
            if (a < 0) continue;
            out.add(new long[]{a, Math.max(b, a + 500)});
        }
        long[] x = new long[out.size()], y = new long[out.size()];
        for (int i = 0; i < x.length; i++) { x[i] = out.get(i)[0]; y[i] = out.get(i)[1]; }
        return new Consensus.Track(id, x, y);
    }

    static Consensus.Track random(String id, long end, Random r) {
        ArrayList<long[]> out = new ArrayList<>();
        long t = 30_000;
        while (t < end) {
            long d = 1200 + r.nextInt(3000);
            out.add(new long[]{t, t + d});
            t += d + 300 + (long) (-Math.log(1 - r.nextDouble()) * 3500);
        }
        long[] x = new long[out.size()], y = new long[out.size()];
        for (int i = 0; i < x.length; i++) { x[i] = out.get(i)[0]; y[i] = out.get(i)[1]; }
        return new Consensus.Track(id, x, y);
    }

    public static void main(String[] args) throws Exception {
        LinkedHashMap<String, double[][]> d = ConsensusRocky.read(args[0]);
        double[][] rows = null;
        for (Map.Entry<String, double[][]> e : d.entrySet()) if (e.getKey().contains("|3569509|")) rows = e.getValue();
        long[] bs = new long[rows.length], be = new long[rows.length];
        for (int i = 0; i < rows.length; i++) { bs[i] = Math.round(rows[i][0] * 1000); be[i] = Math.round(rows[i][1] * 1000); }
        Consensus.Params P = new Consensus.Params();
        Consensus.Track truth = new Consensus.Track("verdade", bs, be);
        Random r = new Random(7);

        // 1) escalas e deslocamentos conhecidos, ruído de 120 ms, 25 % das falas a menos
        double[][] cases = {{1.0, 0}, {1.0, 1500}, {1.0, -2200}, {25.0 / 23.976, -400}, {23.976 / 25.0, 800}, {25.0 / 24.0, 3000}, {24.0 / 23.976, 600}, {1.0, 45_000}, {1.0, -60_000}, {24.0 / 25.0, 1700}};
        for (double[] c : cases) {
            Consensus.Track a = derive("a", bs, be, c[0], c[1], 120, 0.25, 0, 0, r);
            Consensus.Edge e = Consensus.align(a, truth, P);
            double worst = 0;
            for (long t = 120_000; t < 5_200_000; t += 200_000) {
                double want = c[0] * (t) + c[1];   // tempo da verdade = k * tempoA + off (a menos do ruído)
                worst = Math.max(worst, Math.abs(e.t.map(t) - want));
            }
            // tempoA = (tB - off)/k  =>  tB = k*tA + off
            check(e.same && worst < 250 && Math.abs(e.scale - c[0]) < 0.0015, String.format(Locale.ROOT, "k=%.5f off=%+.0f: same=%s escala=%.5f erro máx %.0f ms q=%.2f troços %d/%d", c[0], c[1], e.same, e.scale, worst, e.quality, e.okPieces, e.infoPieces));
        }
        // 2) deriva lenta (1,00015: 0,8 s no filme): transformação segue a deriva
        {
            Consensus.Track a = derive("a", bs, be, 1.0 / 1.00015, 300, 100, 0.2, 0, 0, r);
            Consensus.Edge e = Consensus.align(a, truth, P);
            double worst = 0;
            for (long t = 100_000; t < 5_200_000; t += 200_000) worst = Math.max(worst, Math.abs(e.t.map(t) - (t / 1.00015 + 300)));
            check(e.same && worst < 250, String.format(Locale.ROOT, "deriva 1,00015: same=%s erro máx %.0f ms %s", e.same, worst, e.t.describe()));
        }
        // 3) corte: 90 s retirados aos 2400 s (a legenda é de uma montagem mais curta): a transformação salta
        {
            Consensus.Track a = derive("a", bs, be, 1.0, 0, 100, 0.2, 2_400_000, 2_490_000, r);
            Consensus.Edge e = Consensus.align(a, truth, P);
            double e1 = Math.abs(e.t.map(1_200_000) - 1_200_000), e2 = Math.abs(e.t.map(3_600_000) - (3_600_000 + 90_000));
            check(e.same && e1 < 250 && e2 < 250, String.format(Locale.ROOT, "corte de 90 s: same=%s antes %.0f ms depois %.0f ms %s", e.same, e1, e2, e.t.describe()));
        }
        // 4) legenda sem relação (mesma densidade de falas, outro ritmo): nunca agrupa
        int falsos = 0, maxOk = 0; double maxQ = 0;
        for (int s = 0; s < 12; s++) {
            Consensus.Track a = random("r" + s, 5_300_000, r);
            Consensus.Edge e = Consensus.align(a, truth, P);
            if (e.same) falsos++;
            maxQ = Math.max(maxQ, e.quality); maxOk = Math.max(maxOk, e.okPieces);
        }
        check(falsos == 0, String.format(Locale.ROOT, "12 legendas sem relação: %d agrupadas por engano (qualidade máx %.2f, troços bons máx %d)", falsos, maxQ, maxOk));
        // 5) filme diferente com as mesmas pessoas a falar: metade das falas trocadas de sítio (outra montagem) não agrupa
        {
            Consensus.Track a = derive("a", bs, be, 1.0, 0, 100, 0.0, 0, 0, r);
            long[] x = new long[a.n], y = new long[a.n];
            for (int i = 0; i < a.n; i++) {
                long jit = (i % 4 == 0) ? 0 : 1500 + (i * 37L) % 4000;   // 75 % das falas fora do sítio
                x[i] = a.st[i] + jit; y[i] = a.en[i] + jit;
            }
            Consensus.Edge e = Consensus.align(new Consensus.Track("m", x, y), truth, P);
            check(!e.same, String.format(Locale.ROOT, "75 %% das falas fora do sítio: same=%s troços %d/%d q=%.2f", e.same, e.okPieces, e.infoPieces, e.quality));
        }
        // 6) poucas falas: não entra
        {
            long[] x = Arrays.copyOf(bs, 20), y = Arrays.copyOf(be, 20);
            Consensus.Groups G = Consensus.cluster(new Consensus.Track[]{truth, new Consensus.Track("curta", x, y)}, P);
            check(G.group[1] == -1 && G.nGroups == 1, "legenda com 20 falas fica fora");
        }
        // 7) duas montagens: 4 legendas da montagem A (escalas diferentes) e 3 da montagem B (cortes de 3 min e 2 min noutros sítios) -> 2 grupos
        {
            ArrayList<Consensus.Track> ts = new ArrayList<>();
            ts.add(derive("A1", bs, be, 1.0, 500, 100, 0.2, 0, 0, r));
            ts.add(derive("A2", bs, be, 25.0 / 23.976, -300, 100, 0.25, 0, 0, r));
            ts.add(derive("A3", bs, be, 1.0, -1800, 100, 0.2, 0, 0, r));
            ts.add(derive("A4", bs, be, 1.0, 0, 100, 0.3, 0, 0, r));
            // montagem B: outro filme "estendido": mesmas falas mas com 3 minutos inseridos aos 1500 s e 2 aos 3300 s (nas falas, deixa vãos)
            long[] ps = new long[bs.length], pe = new long[bs.length];
            for (int i = 0; i < bs.length; i++) {
                long sh = (bs[i] >= 1_500_000 ? 180_000 : 0) + (bs[i] >= 3_300_000 ? 120_000 : 0);
                ps[i] = bs[i] + sh; pe[i] = be[i] + sh;
            }
            ts.add(derive("B1", ps, pe, 1.0, 0, 100, 0.2, 0, 0, r));
            ts.add(derive("B2", ps, pe, 25.0 / 23.976, 700, 100, 0.2, 0, 0, r));
            ts.add(derive("B3", ps, pe, 1.0, 900, 100, 0.25, 0, 0, r));
            Consensus.Track[] arr = ts.toArray(new Consensus.Track[0]);
            Consensus.Groups G = Consensus.cluster(arr, P);
            System.out.print(G.describe());
            boolean ok = G.nGroups >= 2;
            for (int i = 1; i < 4; i++) ok &= G.group[i] == G.group[0];
            for (int i = 5; i < 7; i++) ok &= G.group[i] == G.group[4];
            ok &= G.group[0] != G.group[4];
            check(ok, "duas montagens: " + Arrays.toString(G.group));
        }
        if (bad > 0) { System.out.println(bad + " verificações falharam"); System.exit(1); }
        System.out.println("tudo certo");
    }
}
