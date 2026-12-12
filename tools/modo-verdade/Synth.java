package io.github.gabrielxyz404.gabiflix;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

import io.github.gabrielxyz404.gabiflix.audiosync.*;

/**
 * Gera um JSON do modo verdade SINTÉTICO (para o CI e para experimentar a ferramenta sem dados do utilizador): filmes inventados com falas aleatórias, legendas com atrasos,
 * escala de fps e um corte, janelas de VAD simuladas (130 ms de atraso, ruído), as 3+6 janelas do produto e as janelas da verdade, a verdade calculada pelo oráculo a sério.
 *   Synth saida.json [n_titulos=8]
 */
public class Synth {
    static final long DUR = 5_400_000L;

    static Cue[] gen(long seed, long from, long to) {
        Random r = new Random(seed);
        ArrayList<Cue> out = new ArrayList<>();
        long t = from;
        while (t < to) {
            if (r.nextDouble() < 0.02) t += 60_000 + r.nextInt(120_000);
            long d = 1200 + r.nextInt(3000);
            out.add(new Cue(t, t + d, (int) (d / 70), true));
            t += d + 300 + (long) (-Math.log(1 - r.nextDouble()) * 3500);
        }
        return out.toArray(new Cue[0]);
    }

    static Window win(Cue[] truth, long st, long len, Random r, double noise) {
        float[] p = new float[(int) (len / 10)];
        Arrays.fill(p, 0.02f);
        for (Cue c : truth) {
            long a = Math.round(c.startMs + 130), b = Math.round(c.speechEnd(true) + 130);
            for (long x = Math.max(a, st); x < Math.min(b, st + len); x += 10) p[(int) ((x - st) / 10)] = 0.92f;
        }
        int nb = (int) (p.length * noise / 150);
        for (int i = 0; i < nb; i++) { int s = r.nextInt(p.length), l = 50 + r.nextInt(200); for (int q = s; q < Math.min(p.length, s + l); q++) p[q] = 0.8f; }
        float v = 0;
        for (int i = 0; i < p.length; i++) { v = 0.9f * v + (float) (r.nextGaussian() * 0.01); p[i] = Math.max(0, Math.min(1, p[i] + v)); }
        return new Window(st, p);
    }

    /** a legenda cujo tempo s leva ao vídeo por v = k * s + d */
    static Cue[] subFor(Cue[] film, double k, double d) {
        Cue[] o = new Cue[film.length];
        for (int i = 0; i < film.length; i++) o[i] = new Cue(Math.round((film[i].startMs - d) / k), Math.round((film[i].endMs - d) / k), film[i].chars, true);
        return o;
    }

    public static void main(String[] a) throws Exception {
        int n = a.length > 1 ? Integer.parseInt(a[1]) : 8;
        StringBuilder b = new StringBuilder("{\"modo\":\"verdade\",\"titulos\":[");
        SubTestTruth.Params P = new SubTestTruth.Params();
        for (int i = 0; i < n; i++) {
            Cue[] film = gen(100 + i, 30_000, DUR - 60_000);
            Random r = new Random(7 + i);
            // casos: 0 deslocada 2,5 s; 1 já certa; 2 escala 25/23,976; 3 deslocada -4 s; 4 corte (dois troços); 5 deslocada 1,8 s com outra versão por perto; ...
            double k = 1, d = 0;
            Cue[] chosen;
            switch (i % 6) {
                case 0: d = 2500; chosen = subFor(film, k, d); break;
                case 1: chosen = film; break;
                case 2: k = 25 / 23.976; d = -3000; chosen = subFor(film, k, d); break;
                case 3: d = -4000; chosen = subFor(film, k, d); break;
                case 4: {
                    ArrayList<Cue> l = new ArrayList<>();
                    for (Cue c : film) { double dd = c.startMs < DUR / 2 ? 1000 : 9000; l.add(new Cue(Math.round(c.startMs - dd), Math.round(c.endMs - dd), c.chars, true)); }
                    chosen = l.toArray(new Cue[0]);
                    break;
                }
                default: d = 1800; chosen = subFor(film, k, d); break;
            }
            ArrayList<CandidateScan.Cand> others = new ArrayList<>();
            others.add(new CandidateScan.Cand(1, subFor(film, 1.0, 800 + 500 * (i % 3)), PtVariant.PT, 1));
            others.add(new CandidateScan.Cand(2, gen(900 + i, 30_000, DUR - 60_000), PtVariant.PT, 2));
            // janelas do produto: 3 de 90 s perto do início e 6 curtas de 20 s
            ArrayList<Window> prod = new ArrayList<>();
            for (long[] pn : AudioSyncSession.planNear(chosen, DUR, 3, 90_000L, 60_000L, 300_000L)) prod.add(win(film, pn[0], pn[1], r, 0.1));   // as janelas que o produto pede à primeira
            for (double f : new double[]{0.20, 0.50, 0.80, 0.35, 0.65, 0.92}) prod.add(win(film, Math.round(DUR * f / 1000) * 1000, 20_000, r, 0.1));
            long[][] pl = SubTestTruth.plan(DUR, 35, 25_000);
            Window[] tw = new Window[pl.length];
            for (int w = 0; w < pl.length; w++) tw[w] = win(film, pl[w][0], pl[w][1], r, 0.1);
            LinkedHashMap<String, SubTestTruth.Verdict> vs = new LinkedHashMap<>();
            vs.put("p0", SubTestTruth.analyze(tw, chosen, DUR, P));
            for (CandidateScan.Cand c : others) vs.put("p" + c.id, SubTestTruth.analyze(tw, c.cues, DUR, P));
            String best = SubTestTruth.classifyTitle(vs);
            String truth = SubTestTruth.json(vs, best, 35, 25_000, tw.length, false, DUR);
            // v4: uma referência EN (marca h, produto) e outra de outra língua (fora do consenso), uma faixa embutida EN e uma PT (só inícios), mais metadados e a escolha do produto
            ArrayList<Cue[]> refs = new ArrayList<>();
            refs.add(subFor(film, 1.0, 130 + 0));
            refs.add(subFor(film, 1.0, 130 + 40));
            vs.put("r0", SubTestTruth.analyze(tw, refs.get(0), DUR, P));
            vs.put("r1", SubTestTruth.analyze(tw, refs.get(1), DUR, P));
            ArrayList<SubTestReplay.Emb> embs = new ArrayList<>();
            long[] st = new long[film.length];
            for (int q = 0; q < st.length; q++) st[q] = film[q].startMs + 130;
            SubTestReplay.Meta me = new SubTestReplay.Meta("e0"); me.origin = "embutida"; me.lang = "eng"; me.kind = "inicios";
            embs.add(new SubTestReplay.Emb(me, SubTestReplay.cuesFromStarts(st)));
            vs.put("e0", SubTestTruth.analyze(tw, embs.get(0).cues, DUR, P));
            best = SubTestTruth.classifyTitle(vs);
            truth = SubTestTruth.json(vs, best, 35, 25_000, tw.length, false, DUR);
            ArrayList<SubTestReplay.Meta> metas = new ArrayList<>();
            String[] orig = {"addonA", "addonB", "addonA"};
            int[] posn = {0, 1, 2};
            for (int q = 0; q < 3; q++) { SubTestReplay.Meta m = new SubTestReplay.Meta("p" + q); m.origin = orig[q]; m.lang = "pt"; m.variant = q == 1 ? "BR" : "PT"; m.mark = q == 0 ? "h" : "i"; m.fpsMilli = q == 2 ? 25000 : 23976; m.pos = q; m.kind = "srt"; metas.add(m); }
            for (int q = 0; q < 2; q++) { SubTestReplay.Meta m = new SubTestReplay.Meta("r" + q); m.origin = "addonA"; m.lang = q == 0 ? "eng" : "spa"; m.mark = "h"; m.urlIdx = q; m.product = q == 0; m.kind = "srt"; metas.add(m); }
            SubTestReplay.Choice ch = new SubTestReplay.Choice();
            ch.order.addAll(Arrays.asList("p0", "p1", "p2")); ch.first = "p0"; ch.embPt = 1;
            String replay = SubTestReplay.buildFull(DUR, 60_000, prod.toArray(new Window[0]), tw, chosen, others, refs, 0, 1.0, false, metas, embs, ch);
            if (i > 0) b.append(',');
            b.append("{\"n\":").append(i + 1).append(",\"audio\":\"?\",\"verdade\":").append(truth).append(",\"replay\":").append(replay).append('}');
        }
        b.append("]}");
        Files.write(Paths.get(a[0]), b.toString().getBytes(StandardCharsets.UTF_8));
        System.out.println("fixture sintetica: " + n + " titulos, " + b.length() / 1024 + " KB");
    }
}
