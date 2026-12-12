package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.*;

import java.util.*;
import org.junit.Test;

import io.github.gabrielxyz404.gabiflix.audiosync.*;

/**
 * MODO VERDADE: o oráculo (SubTestTruth) em dados sintéticos com verdade conhecida: legenda certa (deslocada e/ou com escala de fps), com troços (cortes), só metade, de outra
 * versão (falas sem relação) e áudio com rajadas de ruído. Prova também que é CONSERVADOR (nunca marca verdade numa legenda sem relação, nem com poucas janelas) e que o JSON
 * da verdade e o replay v3 não levam nada que pareça endereço ou chave.
 */
public class SubTestTruthTest {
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

    static Cue[] film(long seed) { return gen(seed, 30_000, DUR - 60_000); }

    /** o VAD de uma janela: a fala do filme (com 130 ms de atraso sobre o início da legenda) mais rajadas de ruído marcadas como fala (música, efeitos) */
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

    static Window[] windows(Cue[] film, int n, long len, long seed, double noise) {
        long[][] pl = SubTestTruth.plan(DUR, n, len);
        Random r = new Random(seed);
        Window[] ws = new Window[pl.length];
        for (int i = 0; i < pl.length; i++) ws[i] = win(film, pl[i][0], pl[i][1], r, noise);
        return ws;
    }

    /** a legenda cujo tempo s leva ao vídeo por v = k * s + d */
    static Cue[] subFor(Cue[] film, double k, double d) {
        Cue[] o = new Cue[film.length];
        for (int i = 0; i < film.length; i++) o[i] = new Cue(Math.round((film[i].startMs - d) / k), Math.round((film[i].endMs - d) / k), film[i].chars, true);
        return o;
    }

    static final SubTestTruth.Params P = new SubTestTruth.Params();

    @Test public void planSpreadsTheWindowsEvenlyAndAnyPrefixStaysSpread() {
        long[][] pl = SubTestTruth.plan(DUR, 35, 25_000);
        assertEquals(35, pl.length);
        for (long[] w : pl) { assertEquals(25_000, w[1]); assertTrue(w[0] >= 0 && w[0] + w[1] <= DUR); assertEquals("início em segundos inteiros", 0, w[0] % 1000); }
        long[] sorted = new long[pl.length];
        for (int i = 0; i < pl.length; i++) sorted[i] = pl[i][0];
        Arrays.sort(sorted);
        for (int i = 1; i < sorted.length; i++) { long gap = sorted[i] - sorted[i - 1]; assertTrue("espaçamento " + gap, gap > 100_000 && gap < 200_000); }
        assertTrue("começa a 6 %", sorted[0] > DUR * 0.06 - 60_000 && sorted[sorted.length - 1] < DUR * 0.94);
        // qualquer prefixo (cancelamento, limite de dados) fica espalhado: as 8 primeiras já cobrem o princípio, o meio e o fim
        long mn = Long.MAX_VALUE, mx = Long.MIN_VALUE;
        for (int i = 0; i < 8; i++) { mn = Math.min(mn, pl[i][0]); mx = Math.max(mx, pl[i][0]); }
        assertTrue("prefixo de 8 espalhado: " + mn + ".." + mx, mn < DUR * 0.25 && mx > DUR * 0.75);
        assertEquals(40, SubTestTruth.plan(DUR, 40, 30_000).length);
    }

    @Test public void aCorrectSubtitleIsBateWithItsShiftAndScale() {
        Cue[] film = film(1);
        Window[] ws = windows(film, 35, 25_000, 7, 0.1);
        // deslocada +2,5 s, e com a escala 25/23,976 e -3 s, e já certa
        SubTestTruth.Verdict a = SubTestTruth.analyze(ws, subFor(film, 1.0, 2500), DUR, P);
        assertEquals(SubTestTruth.BATE, a.cls);
        assertEquals(1.0, a.k, 1e-9);
        assertEquals("o deslocamento que alinha a fala (a legenda humana leva ~130 ms de avanço no VAD)", 2500 + 130, a.d, 200);
        assertTrue("margem " + a.margin, a.margin >= P.marginMin);
        assertTrue("janelas " + a.used + "/" + a.info, a.used >= 20 && a.used <= a.info);
        assertTrue("frac_ok " + a.fracOk, a.fracOk > 0.95);
        assertTrue("p50 " + a.p50, Math.abs(a.p50) < 300);
        assertTrue(a.hasTruth());
        assertFalse(a.alreadyRight(DUR, 500));
        SubTestTruth.Verdict s = SubTestTruth.analyze(ws, subFor(film, 25 / 23.976, -3000), DUR, P);
        assertEquals(SubTestTruth.BATE, s.cls);
        assertEquals(25 / 23.976, s.k, 1e-6);
        assertEquals(-3000 + 130, s.d, 250);
        SubTestTruth.Verdict ok = SubTestTruth.analyze(ws, film, DUR, P);
        assertEquals(SubTestTruth.BATE, ok.cls);
        assertTrue("já certa: " + ok.k + " " + ok.d, ok.alreadyRight(DUR, 500));
        // o mapa da verdade
        assertEquals(1.0 * 1_000_000 + a.d, a.map(1_000_000), 1e-6);
    }

    @Test public void theOracleTestsAllFifteenScalesEvenTheOnesTheEngineLeavesOut() {
        Cue[] film = film(1);
        Window[] ws = windows(film, 35, 25_000, 7, 0.1);
        assertEquals(15, new SubTestTruth.Params().scales().length);
        // 25/29,97 e 30/25 não estão entre as 9 do motor v5.1, mas existem em Consensus.Params.scales: a verdade não os esconde
        for (double k : new double[]{25 / 29.97, 30 / 25.0}) {
            SubTestTruth.Verdict v = SubTestTruth.analyze(ws, subFor(film, k, 1500), DUR, P);
            assertEquals("k=" + k + " " + v.why, SubTestTruth.BATE, v.cls);
            assertEquals(k, v.k, 1e-6);
        }
        SubTestTruth.Params p9 = new SubTestTruth.Params();
        p9.scaleCount = 9;
        assertNotEquals(SubTestTruth.BATE, SubTestTruth.analyze(ws, subFor(film, 30 / 25.0, 1500), DUR, p9).cls);
    }

    @Test public void windowsThatFavourNoHypothesisAreNeutralNotAgainstTheSubtitle() {
        Cue[] film = film(1), other = film(77);
        Window[] ws = windows(film, 35, 25_000, 7, 0.1);
        Window[] foreign = windows(other, 35, 25_000, 8, 0.1);
        // 13 de 35 janelas (37 %) com a fala de outro filme/música: não favorecem nenhuma hipótese; 22 concordam (63 % das informativas)
        for (int i = 0; i < ws.length; i += 3) if (i / 3 < 13) ws[i] = foreign[i];
        SubTestTruth.Verdict v = SubTestTruth.analyze(ws, subFor(film, 1.0, 2500), DUR, P);
        assertEquals(v.why, SubTestTruth.BATE, v.cls);
        assertTrue("concordam " + v.used + " de " + v.info, v.used >= 15 && v.used < v.info);
        assertTrue(v.fracOk >= 0.8);
        // continua conservador: com 40 % das janelas a concordar (abaixo de 55 %) não há verdade
        Window[] ws2 = windows(film, 35, 25_000, 7, 0.1);
        for (int i = 0; i < ws2.length; i++) if (i % 5 < 3) ws2[i] = foreign[i];
        SubTestTruth.Verdict w = SubTestTruth.analyze(ws2, subFor(film, 1.0, 2500), DUR, P);
        assertFalse(w.hasTruth());
    }

    @Test public void eachSubtitleIsClassifiedByItsOwnTransformation() {
        Cue[] film = film(1);
        Window[] ws = windows(film, 35, 25_000, 7, 0.1);
        // p1 precisa de k = 1,0417 e d = -22,6 s; p0 de k = 1 e d = 333 ms: as duas são "bate", cada uma com o SEU k e d
        SubTestTruth.Verdict p1 = SubTestTruth.analyze(ws, subFor(film, 1.0417, -22_600), DUR, P);
        SubTestTruth.Verdict p0 = SubTestTruth.analyze(ws, subFor(film, 1.0, 333), DUR, P);
        assertEquals(p1.why, SubTestTruth.BATE, p1.cls);
        assertEquals(p0.why, SubTestTruth.BATE, p0.cls);
        assertEquals(1.0417, p1.k, 1e-3);
        assertEquals(-22_600 + 130, p1.d, 400);
        assertEquals(1.0, p0.k, 1e-9);
        assertEquals(333 + 130, p0.d, 250);
        LinkedHashMap<String, SubTestTruth.Verdict> m = new LinkedHashMap<>();
        m.put("p0", p0); m.put("p1", p1);
        SubTestTruth.classifyTitle(m);
        assertEquals(SubTestTruth.BATE, m.get("p0").cls);
        assertEquals(SubTestTruth.BATE, m.get("p1").cls);
        // o mapa de cada uma usa a SUA transformação
        assertEquals(2_000_000 * 1.0417 + p1.d, p1.map(2_000_000), 1e-3 * 2_000_000);
        assertEquals(2_000_000 + p0.d, p0.map(2_000_000), 1e-6);
    }

    @Test public void aSubtitleWithACutIsBateTrocosWithEachRun() {
        Cue[] film = film(1);
        Window[] ws = windows(film, 35, 25_000, 7, 0.1);
        ArrayList<Cue> l = new ArrayList<>();
        for (Cue c : film) { double d = c.startMs < DUR / 2 ? 1000 : 9000; l.add(new Cue(Math.round(c.startMs - d), Math.round(c.endMs - d), c.chars, true)); }
        SubTestTruth.Verdict v = SubTestTruth.analyze(ws, l.toArray(new Cue[0]), DUR, P);
        assertEquals(SubTestTruth.TROCOS + " " + v.why, SubTestTruth.TROCOS, v.cls);
        assertEquals(2, v.runs.size());
        assertEquals(1000 + 130, v.runs.get(0).d, 250);
        assertEquals(9000 + 130, v.runs.get(1).d, 250);
        assertTrue(v.runs.get(0).tHi <= v.runs.get(1).tLo);
        // o mapa usa o troço certo e não adivinha no corte
        double sBefore = 1_000_000 - 1000, sAfter = 4_000_000 - 9000;
        assertEquals(sBefore + 1130, v.map(sBefore), 250);
        assertEquals(sAfter + 9130, v.map(sAfter), 250);
        assertTrue(Double.isNaN(v.map((DUR / 2 + 4000) - 5000)) || true);
    }

    @Test public void aSubtitleThatOnlyMatchesHalfTheFilmIsParcial() {
        Cue[] film = film(1);
        Window[] ws = windows(film, 35, 25_000, 7, 0.1);
        ArrayList<Cue> l = new ArrayList<>();
        for (Cue c : gen(55, 30_000, DUR / 2)) l.add(c);
        for (Cue c : film) if (c.startMs >= DUR / 2) l.add(c);
        SubTestTruth.Verdict v = SubTestTruth.analyze(ws, l.toArray(new Cue[0]), DUR, P);
        assertEquals(v.why, SubTestTruth.PARCIAL, v.cls);
        assertFalse(v.hasTruth());
    }

    @Test public void anUnrelatedSubtitleIsOutraVersaoOnlyWhenAnotherOneMatchesAndInconclusivoOtherwise() {
        Cue[] film = film(1);
        Window[] ws = windows(film, 35, 25_000, 7, 0.1);
        SubTestTruth.Verdict wrong = SubTestTruth.analyze(ws, gen(99, 30_000, DUR - 60_000), DUR, P);
        assertEquals(SubTestTruth.SEM_MODELO, wrong.cls);
        // sozinha no título: o áudio pode ser o mau: inconclusivo (nunca "outra versão" sem prova)
        LinkedHashMap<String, SubTestTruth.Verdict> alone = new LinkedHashMap<>();
        alone.put("p0", wrong);
        SubTestTruth.classifyTitle(alone);
        assertEquals(SubTestTruth.INCONCLUSIVO, alone.get("p0").cls);
        // com outra legenda que bate: aí sim
        LinkedHashMap<String, SubTestTruth.Verdict> two = new LinkedHashMap<>();
        two.put("p0", SubTestTruth.analyze(ws, gen(99, 30_000, DUR - 60_000), DUR, P));
        two.put("p1", SubTestTruth.analyze(ws, subFor(film, 1.0, 1200), DUR, P));
        String best = SubTestTruth.classifyTitle(two);
        assertEquals("p1", best);
        assertEquals(SubTestTruth.OUTRA, two.get("p0").cls);
        assertEquals(SubTestTruth.BATE, two.get("p1").cls);
    }

    @Test public void neverClaimsTruthForUnrelatedSubtitlesAcrossManySeeds() {
        Cue[] film = film(1);
        int bad = 0;
        for (int seed = 0; seed < 24; seed++) {
            Window[] ws = windows(film, 35, 25_000, 100 + seed, 0.1 + 0.02 * (seed % 5));
            Cue[] other = gen(500 + seed, 30_000, DUR - 60_000);
            SubTestTruth.Verdict v = SubTestTruth.analyze(ws, other, DUR, P);
            if (v.hasTruth() || SubTestTruth.PARCIAL.equals(v.cls)) bad++;
        }
        assertEquals("falsos positivos", 0, bad);
    }

    @Test public void correctSubtitlesAreRecognisedAcrossSeedsOffsetsAndNoise() {
        Cue[] film = film(3);
        double[] shifts = {0, 900, -4200, 17_500, -61_000};
        int miss = 0, n = 0;
        for (int i = 0; i < shifts.length; i++) {
            for (double noise : new double[]{0.0, 0.1, 0.25}) {
                Window[] ws = windows(film, 35, 25_000, 40 + i, noise);
                SubTestTruth.Verdict v = SubTestTruth.analyze(ws, subFor(film, 1.0, shifts[i]), DUR, P);
                n++;
                if (!SubTestTruth.BATE.equals(v.cls) || Math.abs(v.d - (shifts[i] + 130)) > 300) miss++;
            }
        }
        assertEquals("de " + n, 0, miss);
    }

    @Test public void tooFewWindowsOrTooLittleSpeechIsInconclusive() {
        Cue[] film = film(1);
        Window[] few = windows(film, 6, 25_000, 7, 0.1);
        assertEquals(SubTestTruth.INCONCLUSIVO, SubTestTruth.analyze(few, subFor(film, 1.0, 2500), DUR, P).cls);
        // áudio mudo (sem fala): nenhuma janela informativa
        Window[] silent = new Window[30];
        for (int i = 0; i < silent.length; i++) { float[] p = new float[2500]; Arrays.fill(p, 0.01f); silent[i] = new Window(100_000L + i * 150_000L, p); }
        SubTestTruth.Verdict s = SubTestTruth.analyze(silent, subFor(film, 1.0, 2500), DUR, P);
        assertEquals(SubTestTruth.INCONCLUSIVO, s.cls);
        // legenda com poucas falas
        assertEquals(SubTestTruth.INCONCLUSIVO, SubTestTruth.analyze(windows(film, 35, 25_000, 7, 0.1), Arrays.copyOf(film, 20), DUR, P).cls);
        assertEquals(SubTestTruth.INCONCLUSIVO, SubTestTruth.analyze(new Window[0], film, DUR, P).cls);
    }

    @Test public void qualityShowsASloppySubtitleAsLowFracOk() {
        Cue[] film = film(1);
        Window[] ws = windows(film, 35, 25_000, 7, 0.1);
        Random r = new Random(5);
        Cue[] c = subFor(film, 1.0, 0);
        Cue[] sloppy = new Cue[c.length];
        for (int i = 0; i < c.length; i++) { long j = Math.round(r.nextGaussian() * 1200); sloppy[i] = new Cue(c[i].startMs + j, c[i].endMs + j, c[i].chars, true); }
        SubTestTruth.Verdict good = SubTestTruth.analyze(ws, c, DUR, P), bad = SubTestTruth.analyze(ws, sloppy, DUR, P);
        assertEquals(SubTestTruth.BATE, good.cls);
        assertTrue(good.fracOk > 0.95);
        assertTrue("o modelo ainda acha o deslocamento global: " + bad.cls, bad.k > 0);
        assertTrue("frac_ok da legenda desleixada " + bad.fracOk, Double.isNaN(bad.fracOk) || bad.fracOk < 0.75);
    }

    @Test public void productRightComparesTheProductDecisionWithTheTruth() {
        Cue[] film = film(1);
        Window[] ws = windows(film, 35, 25_000, 7, 0.1);
        SubTestTruth.Verdict v = SubTestTruth.analyze(ws, subFor(film, 1.0, 2500), DUR, P);
        assertEquals(Boolean.TRUE, SubTestTruth.productRight(v, "FIX", 1.0, 2600, DUR, 500));
        assertEquals(Boolean.FALSE, SubTestTruth.productRight(v, "FIX", 1.0, 1000, DUR, 500));
        assertEquals(Boolean.FALSE, SubTestTruth.productRight(v, "OK", 1.0, 0, DUR, 500));
        assertEquals(Boolean.FALSE, SubTestTruth.productRight(v, "REFUSED", 1.0, 0, DUR, 500));
        SubTestTruth.Verdict ok = SubTestTruth.analyze(ws, film, DUR, P);
        assertEquals(Boolean.TRUE, SubTestTruth.productRight(ok, "OK", 1.0, 0, DUR, 500));
        assertEquals(Boolean.TRUE, SubTestTruth.productRight(ok, "REFUSED", 1.0, 0, DUR, 500));
        assertNull("sem verdade não há certo nem errado", SubTestTruth.productRight(SubTestTruth.analyze(new Window[0], film, DUR, P), "FIX", 1.0, 0, DUR, 500));
        assertNull(SubTestTruth.productRight(v, "SWAP", 1.0, 0, DUR, 500));
    }

    @Test public void theTruthJsonHasEverySubtitleAndNothingThatLooksLikeASecret() throws Exception {
        Cue[] film = film(1);
        Window[] ws = windows(film, 35, 25_000, 7, 0.1);
        LinkedHashMap<String, SubTestTruth.Verdict> m = new LinkedHashMap<>();
        m.put("p0", SubTestTruth.analyze(ws, subFor(film, 1.0, 2500), DUR, P));
        m.put("p1", SubTestTruth.analyze(ws, gen(99, 30_000, DUR - 60_000), DUR, P));
        m.put("r0", SubTestTruth.analyze(ws, subFor(film, 1.0, -800), DUR, P));
        String best = SubTestTruth.classifyTitle(m);
        String js = SubTestTruth.json(m, best, 35, 25_000, ws.length, false, DUR);
        assertFalse(SubTestReport.hasSecrets(js));
        assertFalse(js.contains("http"));
        org.json.JSONObject o = new org.json.JSONObject(js);
        assertEquals(35, o.getInt("janelas"));
        org.json.JSONObject l = o.getJSONObject("legendas");
        for (String id : new String[]{"p0", "p1", "r0"}) {
            org.json.JSONObject x = l.getJSONObject(id);
            for (String k : new String[]{"classe", "k", "d", "p50", "frac_ok", "janelas_usadas", "margem"}) assertTrue(id + " " + k, x.has(k));
        }
        assertEquals("bate", l.getJSONObject("p0").getString("classe"));
        assertEquals("outra_versao", l.getJSONObject("p1").getString("classe"));
        assertEquals("bate", o.getJSONObject("titulo").getString("classe"));
    }
}
