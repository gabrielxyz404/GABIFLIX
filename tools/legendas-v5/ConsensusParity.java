package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.*;

/**
 * Legendas v5 / F1: vetores de paridade do consenso por tempos. Gera linhas de texto que o porte Swift (tools/legendas-v5/swift/ConsensusParity.swift) tem de reproduzir
 * à letra: o Rocky IV real (fixture) e casos sintéticos com java.util.Random (só nextInt/nextDouble, que o Swift reproduz).
 * Uso: ConsensusParity fixture.json > expected-consensus.txt
 */
public class ConsensusParity {
    static String f(String fmt, Object... a) { return String.format(Locale.ROOT, fmt, a); }

    static void edge(ArrayList<String> out, String name, Consensus.Edge e) {
        StringBuilder sb = new StringBuilder();
        sb.append(f("E %s same=%d scale=%.9f ok=%d/%d q=%.6f resid=%.1f cov=%.6f partial=%d score=%.6f other=%.6f", name, e.same ? 1 : 0, e.scale, e.okPieces, e.infoPieces, e.quality, e.residMs, e.coverage, e.partial ? 1 : 0, e.score, e.scoreOther));
        out.add(sb.toString());
        for (int p = 0; p < e.pieces.length; p++) {
            Consensus.Piece c = e.pieces[p];
            out.add(f("  P %d %d %d cnt=%d matched=%d delta=%d ncc=%.6f ok=%d", p, c.aFrom, c.aTo, c.cnt, c.matched, c.delta, c.ncc, c.ok ? 1 : 0));
        }
        StringBuilder x = new StringBuilder("  X");
        for (int i = 0; i < e.t.from.length; i++) x.append(f(" [%d k=%.9f off=%.4f]", e.t.from[i], e.t.k[i], e.t.off[i]));
        out.add(x.toString());
    }

    static void groups(ArrayList<String> out, String name, Consensus.Groups G) {
        out.add(f("G %s grupos=%d alinhamentos=%d group=%s root=%s", name, G.nGroups, G.alignments, Arrays.toString(G.group), Arrays.toString(G.root)));
        for (int i = 0; i < G.tracks.length; i++) if (G.toRoot[i] != null && G.toRoot[i].t != null && i != G.root[G.group[i]]) edge(out, G.tracks[i].id, G.toRoot[i]);
    }

    static long[][] gen(long seed) {
        Random r = new Random(seed);
        ArrayList<long[]> o = new ArrayList<>();
        long t = 30_000;
        while (t < 5_340_000) {
            if (r.nextDouble() < 0.02) t += 60_000 + r.nextInt(120_000);
            long d = 1200 + r.nextInt(3000);
            o.add(new long[]{t, t + d});
            t += d + 300 + r.nextInt(7000);
        }
        return o.toArray(new long[0][]);
    }

    static Consensus.Track derive(String id, long[][] base, double k, double off, int jit, double drop, long cutFrom, long cutTo, Random r) {
        ArrayList<long[]> o = new ArrayList<>();
        long gap = cutTo - cutFrom;
        for (long[] c : base) {
            if (c[0] >= cutFrom && c[0] < cutTo) continue;
            if (r.nextDouble() < drop) continue;
            long s = c[0], e = c[1];
            if (gap > 0 && s >= cutTo) { s -= gap; e -= gap; }
            int j = jit == 0 ? 0 : r.nextInt(2 * jit + 1) - jit;
            long a = Math.round((s - off) / k + j), b = Math.round((e - off) / k + j);
            if (a < 0) continue;
            o.add(new long[]{a, Math.max(b, a + 500)});
        }
        long[] x = new long[o.size()], y = new long[o.size()];
        for (int i = 0; i < x.length; i++) { x[i] = o.get(i)[0]; y[i] = o.get(i)[1]; }
        return new Consensus.Track(id, x, y);
    }

    public static ArrayList<String> lines(String fixture) throws Exception {
        ArrayList<String> out = new ArrayList<>();
        Consensus.Params P = new Consensus.Params();
        TreeMap<String, double[][]> d = new TreeMap<>(ConsensusRocky.read(fixture));
        Consensus.Track[] tr = new Consensus.Track[d.size()];
        int n = 0;
        for (Map.Entry<String, double[][]> e : d.entrySet()) tr[n++] = ConsensusRocky.track(e.getKey(), e.getValue());
        groups(out, "rocky", Consensus.cluster(tr, P));
        long[][] base = gen(11);
        Random r = new Random(5);
        double[][] cs = {{1.0, 0, 0}, {25.0 / 23.976, -400, 0}, {23.976 / 25.0, 800, 0}, {1.0, 2300, 0}, {1.0, -45_000, 0}, {24.0 / 23.976, 600, 0}, {1.0, 0, 1}};
        Consensus.Track truth = derive("verdade", base, 1.0, 0, 0, 0.0, 0, 0, r);
        for (int i = 0; i < cs.length; i++) {
            long cf = cs[i][2] == 1 ? 2_400_000 : 0, ct = cs[i][2] == 1 ? 2_490_000 : 0;
            Consensus.Track a = derive("c" + i, base, cs[i][0], cs[i][1], 150, 0.25, cf, ct, r);
            edge(out, "caso" + i, Consensus.align(a, truth, P));
        }
        // um grupo de duas montagens e uma sem relação
        long[][] ext = new long[base.length][];
        for (int i = 0; i < base.length; i++) { long sh = (base[i][0] >= 1_500_000 ? 180_000 : 0) + (base[i][0] >= 3_300_000 ? 120_000 : 0); ext[i] = new long[]{base[i][0] + sh, base[i][1] + sh}; }
        long[][] other = gen(12);
        Consensus.Track[] ts = {
            derive("A1", base, 1.0, 500, 150, 0.2, 0, 0, r), derive("A2", base, 25.0 / 23.976, -300, 150, 0.25, 0, 0, r),
            derive("B1", ext, 1.0, 0, 150, 0.2, 0, 0, r), derive("B2", ext, 25.0 / 23.976, 700, 150, 0.2, 0, 0, r),
            derive("Z", other, 1.0, 0, 0, 0.0, 0, 0, r)};
        groups(out, "montagens", Consensus.cluster(ts, P));
        return out;
    }

    public static void main(String[] a) throws Exception {
        for (String l : lines(a[0])) System.out.println(l);
    }
}
