package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** «The Chosen» que era outra série: as legendas do título não se parecem em nada com a do próprio vídeo */
public class OtherVideoTest {
    /** falas com intervalos de filme (uma a cada ~7 s) */
    private static long[] film(int seed) {
        Random r = new Random(seed);
        ArrayList<Long> l = new ArrayList<>();
        long t = 20000;
        while (t < 3_300_000) { l.add(t); t += 1500 + (long) (-Math.log(1 - r.nextDouble()) * 5500); }
        long[] o = new long[l.size()];
        for (int i = 0; i < o.length; i++) o[i] = l.get(i);
        return o;
    }

    private static String ts(long ms) { return String.format(java.util.Locale.ROOT, "%02d:%02d:%02d,%03d", ms / 3600000, ms / 60000 % 60, ms / 1000 % 60, ms % 1000); }

    /** a mesma versão contada por outra pessoa (inícios a tremer), com deslocamento a partir de cada ponto */
    private static SubtitleSync.Cand cand(long[] st, int seed, long from, long shift, long cut) {
        Random r = new Random(seed);
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (long s : st) {
            if (r.nextInt(10) == 0) continue;
            long a = s + r.nextInt(300) + shift + (s > from ? cut : 0);
            if (a < 0) continue;
            b.append(++n).append('\n').append(ts(a)).append(" --> ").append(ts(a + 1400)).append("\nVocê não sabe o que é isso ").append(n).append("\n\n");
        }
        SubtitleSync.Cand c = new SubtitleSync.Cand();
        c.text = b.toString(); c.rank = seed;
        try { c.file = java.io.File.createTempFile("outro", ".srt"); c.file.deleteOnExit(); } catch (java.io.IOException e) { throw new RuntimeException(e); }
        return c;
    }

    private static boolean run(long[] ref, List<SubtitleSync.Cand> pt) {
        List<long[]> refs = new ArrayList<>();
        refs.add(ref);
        return SubtitleSync.otherVideo(pt, true, SubtitleSync.alignAll(pt, refs, new StringBuilder()));
    }

    @Test public void outroVideo() {
        for (int k = 0; k < 6; k++) {
            List<SubtitleSync.Cand> pt = new ArrayList<>();
            for (int i = 0; i < 5; i++) pt.add(cand(film(100 + k), i, 0, i * 700, 0));   // cinco cópias da mesma série certa
            assertTrue("vídeo " + k, run(film(k), pt));
        }
    }

    @Test public void oMesmoVideoNuncaAvisa() {
        long[] ref = film(7);
        long[][] casos = {{0, 0, 0}, {0, 3000, 0}, {0, -95000, 0}, {1_500_000, 0, 60000}, {900_000, 5000, -40000}};
        for (long[] c : casos) {
            List<SubtitleSync.Cand> pt = new ArrayList<>();
            for (int i = 0; i < 4; i++) pt.add(cand(ref, i, c[0], c[1], c[2]));
            assertFalse("de " + c[0] + " desvio " + c[1] + " corte " + c[2], run(ref, pt));
        }
    }

    /** outra montagem do mesmo episódio (cenas trocadas de sítio a meio): pode não alinhar, mas não é «outro vídeo» */
    @Test public void outraMontagemNaoEOutroVideo() {
        long[] ref = film(11);
        List<SubtitleSync.Cand> pt = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            SubtitleSync.Cand c = cand(ref, i, 1_000_000, 0, 0);
            c.text += cand(film(77), 50 + i, 0, 1_700_000, 0).text;   // metade das falas são de cenas que este ficheiro não tem
            pt.add(c);
        }
        assertFalse(run(ref, pt));
    }

    private static EpisodeFlow.Src src(String name, String file, long size) {
        EpisodeFlow.Src s = new EpisodeFlow.Src();
        s.addon = "a"; s.name = name; s.title = file; s.filename = file; s.size = size; s.url = "http://x/" + file + size;
        return s;
    }

    @Test public void ordemDasFontesAExperimentar() {
        EpisodeFlow.Src cur = src("[TB⚡] 2160p", "S.S01E01.2160p.mkv", 7L << 30);
        List<EpisodeFlow.Src> l = new ArrayList<>();
        l.add(src("[TB⚡] 1080p", "S.S01E01.1080p.mkv", 3L << 30));
        l.add(src("[TB⚡] 2160p", "S.S01E01.2160p.outro.addon.mkv", 7L << 30));   // o mesmo tamanho: é o mesmo ficheiro errado
        l.add(src("[TB] 2160p", "S.S01E01.2160p.por.descarregar.mkv", 8L << 30));
        l.add(src("[TB⚡] 2160p", "S.S01E01.2160p.B.mkv", 9L << 30));
        List<EpisodeFlow.Src> o = SourceSwap.otherVideo(cur, l, new java.util.HashSet<>(), new java.util.HashSet<>(), "S", 12);
        org.junit.Assert.assertEquals(2, o.size());
        org.junit.Assert.assertEquals("S.S01E01.2160p.B.mkv", o.get(0).filename);
        org.junit.Assert.assertEquals("S.S01E01.1080p.mkv", o.get(1).filename);
    }

    @Test public void reconheceOFicheiroCerto() {
        List<long[]> pt = new ArrayList<>();
        for (int i = 0; i < 3; i++) pt.add(SubtitleAlign.alignStarts(cand(film(5), i, 0, 4000, 0).text));
        assertTrue(SourceSwap.sameVideo(film(5), pt));
        for (int k = 20; k < 40; k++) assertFalse("vídeo " + k, SourceSwap.sameVideo(film(k), pt));
    }

    @Test public void poucasLegendasNaoProvam() {
        List<SubtitleSync.Cand> pt = new ArrayList<>();
        for (int i = 0; i < 2; i++) pt.add(cand(film(200), i, 0, 0, 0));
        assertFalse(run(film(3), pt));
    }
}
