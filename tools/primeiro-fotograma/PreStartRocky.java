package io.github.gabrielxyz404.gabiflix.audiosync;

import io.github.gabrielxyz404.gabiflix.*;


import java.util.*;

/**
 * O caso Rocky IV (legendas REAIS, só tempos: tools/legendas-v5/fixtures/rocky4-tempos.json): o consenso prova 1,04271 entre as de 25 e as de 23,976, o contentor diz 23,976 e a
 * duração (5490 s) bate com o fim da família 23,976. A escolha tem de ser decidida ANTES de tocar, com a escala provada e sem nenhum deslocamento (sem âncora).
 * Uso: PreStartRocky fixture.json
 */
public class PreStartRocky {
    static int bad = 0;
    static void check(boolean ok, String m) { System.out.println((ok ? "OK     " : "FALHA  ") + m); if (!ok) bad++; }

    static Cue[] cues(double[][] rows) {
        Cue[] c = new Cue[rows.length];
        for (int i = 0; i < c.length; i++) c[i] = new Cue(Math.round(rows[i][0] * 1000), Math.round(rows[i][1] * 1000), 30, true);
        return c;
    }

    public static void main(String[] a) throws Exception {
        LinkedHashMap<String, double[][]> d = ConsensusRocky.read(a[0]);
        ArrayList<PreStart.Item> items = new ArrayList<>();
        int rank = 0;
        for (Map.Entry<String, double[][]> e : d.entrySet()) {
            String[] f = e.getKey().split("\\|");
            boolean pt = f[1].equals("por") || f[1].equals("pob");
            PreStart.Item it = new PreStart.Item(f[1] + "/" + f[2], pt);
            it.fps = f[4].isEmpty() ? 0 : Integer.parseInt(f[4]);
            it.rel = f[5];
            it.cues = cues(e.getValue());
            for (Cue c : it.cues) it.lastMs = Math.max(it.lastMs, c.endMs);
            it.rank = rank++;
            it.variant = f[1].equals("por") ? 0 : 1;
            items.add(it);
        }
        // 1) contentor 23,976 (família 24), 5490 s, nome sem pistas
        PreStart.Pick p = PreStart.decide(items, new PreStart.Ctr(5_490_000L, 24, 0, "Rocky.IV.1985.1080p.BluRay.x264.mkv"), null);
        System.out.println(p.groups);
        System.out.println(p.why);
        for (int i = 0; i < items.size(); i++) System.out.printf(Locale.ROOT, "  %-12s classe=%d escala provada=%.5f sub=%d%n", items.get(i).id, p.classOf[i], p.scaleOf[i], p.subOf[i]);
        check(p.item >= 0 && items.get(p.item).pt, "escolheu uma PT: " + (p.item >= 0 ? items.get(p.item).id : "nenhuma"));
        int por = idx(items, "por/34082"), pob1 = idx(items, "pob/3427792"), pob2 = idx(items, "pob/3880839");
        check(Math.abs(p.scaleOf[por] - 25.0 / 23.976) < 0.0008, "por/34082 (25 fps): escala provada 1,04271 para o ficheiro de 23,976 (" + p.scaleOf[por] + ")");
        check(Math.abs(p.scaleOf[pob1] - 25.0 / 23.976) < 0.0008, "pob/3427792 (declara 23,98 mas é PAL pelo consenso): 1,04271 (" + p.scaleOf[pob1] + ")");
        check(Math.abs(p.scaleOf[pob2] - 1.0) < 0.0015, "pob/3880839 (23,976): sem escala (" + p.scaleOf[pob2] + ")");
        check(p.classOf[por] == 25 && p.classOf[pob2] == 24, "classes: por/34082=25, pob/3880839=24");
        check(Math.abs(p.offsetMs) < 1, "nenhum deslocamento aplicado (sem âncora): " + p.offsetMs);
        check(p.level == 2 || p.level == 1, "decidiu pelo nível 1 ou 2 (" + p.level + ")");
        if (p.item >= 0) {
            boolean ok = (p.item == por && Math.abs(p.scale - 25.0 / 23.976) < 0.0008) || (p.item == pob2 && Math.abs(p.scale - 1.0) < 0.0015);
            check(ok, "a escolha é a PT de 25 fps COM 1,04271 ou a PT de 23,976 SEM escala: nunca uma PT PAL sem escala");
        }
        // 2) contentor 25 fps (PAL): inverso
        PreStart.Pick q = PreStart.decide(items, new PreStart.Ctr(5_490_000L - 230_000L, 25, 0, ""), null);
        check(Math.abs(q.scaleOf[por] - 1.0) < 0.0015 && Math.abs(q.scaleOf[pob2] - 23.976 / 25.0) < 0.0008, "ficheiro PAL: por/34082 sem escala, pob/3880839 com 0,95904 (" + q.scaleOf[por] + ", " + q.scaleOf[pob2] + ")");
        // 3) sem contentor (fps desconhecido): nenhuma escala por palpite
        PreStart.Pick r = PreStart.decide(items, new PreStart.Ctr(5_490_000L, 0, 0, ""), null);
        check(r.scale == 1.0 || r.item < 0, "contentor desconhecido: nenhuma escala aplicada (" + r.scale + ")");
        // 4) âncora: a EN CiNEFiLE vira "hash" e a PT é levada ao tempo dela
        items.get(idx(items, "eng/3569509")).hash = true;
        PreStart.Pick h = PreStart.decide(items, new PreStart.Ctr(5_490_000L, 24, 0, ""), null);
        System.out.println(h.why);
        check(h.level == 0 && h.item >= 0, "com âncora (hash EN): nível 0");
        if (h.level == 0 && h.item == por) check(Math.abs(h.scale - 25.0 / 23.976) < 0.0008 && Math.abs(h.offsetMs - 415) < 150, "por/34082 -> âncora: 1,04271 e +415 ms (" + h.scale + ", " + h.offsetMs + ")");
        // 5) âncora com fim incompatível com a duração: não vale
        PreStart.Pick bad2 = PreStart.decide(items, new PreStart.Ctr(5_490_000L + 900_000L, 24, 0, ""), null);
        check(bad2.level != 0, "âncora cujo fim não bate com a duração não decide (nível " + bad2.level + ")");
        // DurScore da auditoria: caso B (1 subfamília) e caso A (2 no mesmo grupo)
        long DD = 6_000_000L;
        double dp = 0.04271 * DD / 1000;
        double[] tests = {-20, 0, 29, 30, 240, 240 + (Math.min(450, dp + 180) - 240) / 2, Math.min(450, dp + 180), Math.max(420, dp + 180) + 1};
        double[] want = {-10, 1.0, 1.0, 2.5, 2.5, 1.25, 0.0, -2.5};
        for (int qq = 0; qq < tests.length; qq++) {
            java.util.ArrayList<int[]> k1 = new java.util.ArrayList<>(); k1.add(new int[]{0, 0});
            double got = PreStart.durScores(DD, 0, k1, new double[]{DD - tests[qq] * 1000})[0];
            check(Math.abs(got - want[qq]) < 0.01, "DurScore B g=" + tests[qq] + "s -> " + got + " (esperado " + want[qq] + ")");
        }
        java.util.ArrayList<int[]> k2 = new java.util.ArrayList<>(); k2.add(new int[]{0, 0}); k2.add(new int[]{0, 1});
        double[] A = PreStart.durScores(DD, 0, k2, new double[]{DD - 60_000, (DD - 60_000) / 1.04271});
        check(A[0] == 3.0 && A[1] == -3.0, "DurScore A: a mais longa +3, a mais curta -3 (" + A[0] + ", " + A[1] + ")");
        A = PreStart.durScores(DD, 0, k2, new double[]{DD + 60_000, DD - 60_000});
        check(A[0] == -10 && A[1] == 0.0, "DurScore A: veto da que passa o ficheiro (" + A[0] + ", " + A[1] + ")");
        long[] ns = new long[30];
        for (int i = 0; i < ns.length; i++) { long t0 = System.nanoTime(); PreStart.decide(items, new PreStart.Ctr(5_490_000L, 24, 0, ""), null); ns[i] = System.nanoTime() - t0; }
        System.out.printf(Locale.ROOT, "CPU decide (11 legendas, 1.ª chamada a frio): %.0f ms%n", ns[0] / 1e6);
        long[] w = java.util.Arrays.copyOfRange(ns, 5, ns.length);
        java.util.Arrays.sort(w);
        System.out.printf(Locale.ROOT, "CPU decide p50=%.1f ms p90=%.1f ms (%s, %d nucleos)%n", w[w.length / 2] / 1e6, w[(int) (w.length * 0.9)] / 1e6, System.getProperty("os.arch"), Runtime.getRuntime().availableProcessors());
        System.out.println(bad == 0 ? "TUDO OK" : "FALHAS=" + bad);
        System.exit(bad == 0 ? 0 : 1);
    }

    static int idx(List<PreStart.Item> l, String id) { for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(id)) return i; return -1; }
}
