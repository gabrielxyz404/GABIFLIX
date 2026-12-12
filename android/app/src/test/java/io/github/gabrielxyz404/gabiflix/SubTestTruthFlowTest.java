package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.*;

import java.util.*;
import org.junit.Test;

import io.github.gabrielxyz404.gabiflix.audiosync.*;

/** Modo verdade: o fluxo no motor do teste (pausa, limite de dados e cancelamento ENTRE janelas), o replay v3 com todas as janelas e a estimativa de dados e tempo. Tudo na JVM. */
public class SubTestTruthFlowTest {
    static final long DUR = SubTestTruthTest.DUR;

    // ------------------------------------------------------------------------------------------------------------------ o motor
    static class TruthMeasurer extends SubTestEngineTest.FakeMeasurer {
        int truths, gateStops;
        int windowsPerTitle = 6;
        long perWindowBytes = 40L << 20;
        public void truth(SubTestEngine.Row r, SubTestEngine.Title t, SubTestEngine.Ctl ctl) throws Exception {
            truths++;
            int read = 0;
            for (int i = 0; i < windowsPerTitle; i++) {
                if (ctl.gate != null && !ctl.gate.pass()) { gateStops++; break; }
                if (ctl.cancel) break;
                ctl.step = "verdade: janela " + (i + 1) + "/" + windowsPerTitle;
                ctl.audio.addAndGet(perWindowBytes);
                read++;
            }
            r.truthWinsRead = read; r.truthWinsInfo = read; r.truthBytes = read * perWindowBytes; r.truthMs = 1000L * read;
            r.truthPartial = read < windowsPerTitle;
            if (ctl.cancel) return;
            r.truthClass = "bate"; r.truthClassP0 = "bate"; r.productRight = Boolean.TRUE;
            r.truth = "{\"v\":1,\"janelas\":" + windowsPerTitle + ",\"lidas\":" + read + ",\"titulo\":{\"classe\":\"bate\",\"legenda\":\"p0\"},\"legendas\":{\"p0\":{\"classe\":\"bate\",\"k\":1.000000,\"d\":0,\"p50\":-120,\"frac_ok\":0.95,\"janelas_usadas\":5,\"margem\":80.0}}}";
        }
    }

    static SubTestEngine.Config truthCfg(int titles, long limit) {
        SubTestEngine.Config c = SubTestEngineTest.cfg(SubTestEngine.MODE_COMPLETE, titles, limit);
        c.truth = true; c.truthWins = 6; c.truthWinSec = 25;
        return c;
    }

    @Test public void truthRunsAfterTheAudioOnlyOnTitlesThatHaveASubtitle() {
        TruthMeasurer m = new TruthMeasurer();
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(truthCfg(20, -1)), m, new SubTestEngineTest.FakeEnv(), null);
        e.run();
        assertTrue(e.st.finished);
        assertEquals(20, e.st.rows.size());
        assertEquals(18, m.audios);   // 2 sem legenda (idx 9 e 19)
        assertEquals("a verdade corre onde o áudio correu", m.audios, m.truths);
        for (SubTestEngine.Row r : e.st.rows) assertEquals("ok".equals(r.light), !r.truth.isEmpty());
        assertEquals("os bytes da verdade contam nos dados do teste", 18 * (60L << 20) + 18 * 6 * (40L << 20), e.st.bytesAudio);
    }

    @Test public void withoutTheTruthSwitchNothingChanges() {
        TruthMeasurer m = new TruthMeasurer();
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(SubTestEngineTest.cfg(SubTestEngine.MODE_COMPLETE, 12, -1)), m, new SubTestEngineTest.FakeEnv(), null);
        e.run();
        assertEquals(0, m.truths);
        assertEquals(12, e.st.rows.size());
        assertFalse(SubTestReport.json(e.st).contains("\"verdade\""));
        assertFalse(SubTestReport.summary(e.st).contains("MODO VERDADE"));
    }

    @Test public void pauseWorksBetweenWindowsInsideATitle() {
        TruthMeasurer m = new TruthMeasurer();
        SubTestEngineTest.FakeEnv env = new SubTestEngineTest.FakeEnv();
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(truthCfg(3, -1)), m, env, null);
        final int[] calls = {0};
        // no 2.º título, a meio das janelas, o utilizador começa a ver algo (TV): o teste espera e retoma no mesmo título
        SubTestEngineTest.FakeMeasurer base = m;
        base.beforeTitle = () -> { };
        env.onSleep.add(() -> { calls[0]++; env.busy = false; });
        m.perWindowBytes = 1;
        SubTestEngine.Measurer wrap = new SubTestEngine.Measurer() {
            public SubTestEngine.Row light(SubTestEngine.Title t, int idx, SubTestEngine.Ctl ctl) { return m.light(t, idx, ctl); }
            public void audio(SubTestEngine.Row r, SubTestEngine.Title t, boolean c, boolean o, SubTestEngine.Ctl ctl) { m.audio(r, t, c, o, ctl); }
            public List<SubTestEngine.Title> pick(SubTestEngine.Config c) { return m.pick(c); }
            public void truth(SubTestEngine.Row r, SubTestEngine.Title t, SubTestEngine.Ctl ctl) throws Exception {
                if (r.idx == 1) env.busy = true;   // a meio do título 2 chega o "a ver outra coisa"
                m.truth(r, t, ctl);
            }
        };
        e = new SubTestEngine(SubTestEngine.fresh(truthCfg(3, -1)), wrap, env, null);
        e.run();
        assertEquals(1, calls[0]);
        assertTrue("pausou", e.st.pauseCount >= 1);
        assertEquals("", e.st.pausedReason);
        assertEquals(3, e.st.rows.size());
        assertEquals("nenhuma janela perdida: o título completou-se", 6, e.st.rows.get(1).truthWinsRead);
        assertFalse(e.st.rows.get(1).truthPartial);
    }

    @Test public void dataLimitStopsInsideATitleAndKeepsTheWindowsAlreadyRead() {
        TruthMeasurer m = new TruthMeasurer();
        m.perWindowBytes = 100L << 20;
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(truthCfg(10, 1L << 30)), m, new SubTestEngineTest.FakeEnv(), null);
        e.run();
        assertTrue(e.st.limitHit);
        assertTrue(e.st.finished);
        assertTrue("parou antes de todos os títulos: " + e.st.rows.size(), e.st.rows.size() < 10);
        SubTestEngine.Row last = e.st.rows.get(e.st.rows.size() - 1);
        assertTrue("o último título guarda o que leu (parcial)", last.truthPartial || last.truthWinsRead == 6);
        assertTrue(e.st.bytesLight + e.st.bytesAudio >= 1L << 30);
        assertTrue(e.st.bytesLight + e.st.bytesAudio < (1L << 30) + 2 * (600L << 20));
    }

    @Test public void cancelInsideATitleDropsThatTitleSoItIsRedoneOnResume() {
        final SubTestEngine[] h = new SubTestEngine[1];
        TruthMeasurer m = new TruthMeasurer() {
            public void truth(SubTestEngine.Row r, SubTestEngine.Title t, SubTestEngine.Ctl ctl) throws Exception {
                if (truths == 2) h[0].cancel();
                super.truth(r, t, ctl);
            }
        };
        h[0] = new SubTestEngine(SubTestEngine.fresh(truthCfg(10, -1)), m, new SubTestEngineTest.FakeEnv(), null);
        h[0].run();
        assertTrue(h[0].st.cancelled);
        assertEquals("o título interrompido sai e volta a fazer-se", 2, h[0].st.rows.size());
        assertEquals(2, h[0].st.next);
    }

    @Test public void resultsCarryTheTruthWithoutSecretsAndTheSummaryComparesWithTheProduct() throws Exception {
        TruthMeasurer m = new TruthMeasurer();
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(truthCfg(10, -1)), m, new SubTestEngineTest.FakeEnv(), null);
        e.run();
        String js = SubTestReport.json(e.st);
        assertTrue(js.contains("\"modo\":\"verdade\"") && js.contains("\"verdade_janelas\":6") && js.contains("\"verdade\":{\"v\":1"));
        assertTrue(js.contains("\"produto_certo\":true"));
        org.json.JSONObject root = new org.json.JSONObject(SubTestReport.scrub(js));
        org.json.JSONObject t0 = root.getJSONArray("titulos").getJSONObject(0);
        assertEquals("bate", t0.getJSONObject("verdade").getJSONObject("titulo").getString("classe"));
        assertFalse(SubTestReport.hasSecrets(js));
        String sum = SubTestReport.summary(e.st);
        assertTrue(sum, sum.contains("MODO VERDADE") && sum.contains("o produto contra a verdade") && sum.contains("bate 9") && sum.contains("Verdade (6 janelas de 25 s por título)"));
        assertFalse(SubTestReport.hasSecrets(sum));
        assertEquals("verdade (janela 3/6)", SubTestReport.stepText("verdade: janela 3/6"));
    }

    // ------------------------------------------------------------------------------------------------------------------ replay v3
    @Test public void replayV3KeepsEveryWindowWithItsSourceAndTheReferences() throws Exception {
        Cue[] film = SubTestTruthTest.film(1);
        Random r = new Random(3);
        Window[] prod = {SubTestTruthTest.win(film, 70_000, 90_000, r, 0.1), SubTestTruthTest.win(film, 400_000, 90_000, r, 0.1)};
        Window[] truth = SubTestTruthTest.windows(film, 35, 25_000, 9, 0.1);
        ArrayList<CandidateScan.Cand> others = new ArrayList<>();
        for (int k = 0; k < 3; k++) others.add(new CandidateScan.Cand(k + 1, SubTestTruthTest.gen(10 + k, 30_000, DUR - 60_000), PtVariant.PT, k + 1));
        ArrayList<Cue[]> refs = new ArrayList<>();
        refs.add(SubTestTruthTest.subFor(film, 1.0, 500));
        String js = SubTestReplay.buildFull(DUR, 60_000, prod, truth, film, others, refs, 120, 1.0, false);
        assertFalse(js.isEmpty());
        assertTrue("limite por título: " + js.length(), js.length() <= SubTestReplay.MAX_CHARS_FULL);
        assertFalse(SubTestReport.hasSecrets(js));
        assertFalse(js.contains("http"));
        SubTestReplay.Data d = SubTestReplay.parse(js);
        assertEquals(3, d.version);
        assertEquals("TODAS as janelas lidas: as 2 do produto e as 35 da verdade", 37, d.windows.length);
        int p = 0, v = 0;
        for (char c : d.winSrc) { if (c == 'p') p++; if (c == 'v') v++; }
        assertEquals(2, p);
        assertEquals(35, v);
        assertEquals(film.length, d.chosen.length);
        assertEquals(3, d.others.size());
        assertEquals(1, d.refs.size());
        assertEquals(film.length, d.refs.get(0).length);
        assertEquals(120, d.textOffMs);
        // as janelas voltam com o mesmo início e comprimento
        assertEquals(70_000, d.windows[0].startMs);
        assertEquals(9000, d.windows[0].p.length);
    }

    @Test public void replayV3DeduplicatesAndStillReadsTheOldFormat() throws Exception {
        Cue[] film = SubTestTruthTest.film(1);
        Random r = new Random(3);
        Window w = SubTestTruthTest.win(film, 100_000, 25_000, r, 0.1);
        String js = SubTestReplay.buildFull(DUR, 60_000, new Window[]{w}, new Window[]{w, SubTestTruthTest.win(film, 300_000, 25_000, r, 0.1)}, film, null, null, 0, 1.0, false);
        SubTestReplay.Data d = SubTestReplay.parse(js);
        assertEquals("a janela igual não se grava duas vezes", 2, d.windows.length);
        assertEquals(0, d.refs.size());
        String old = SubTestReplay.build(DUR, 60_000, new Window[]{w}, film, null);
        SubTestReplay.Data o = SubTestReplay.parse(old);
        assertEquals(2, o.version);
        assertEquals('p', o.winSrc[0]);
        assertEquals("", SubTestReplay.buildFull(DUR, 60_000, null, null, film, null, null, 0, 1.0, false));
        assertEquals("", SubTestReplay.buildFull(DUR, 60_000, new Window[]{w}, null, new Cue[0], null, null, 0, 1.0, false));
    }

    // ------------------------------------------------------------------------------------------------------------------ estimativa
    @Test public void truthCostIsOneToTwoGbPerTitleAndAlwaysSaysUseWifi() {
        double per = SubTestEstimate.ofTruth(1, 35, 25, SubTestEngine.NET_WIFI, -1).gb;
        assertTrue("por título " + per, per >= 1.0 && per <= 2.0);
        assertTrue(SubTestEstimate.ofTruth(1, 40, 30, SubTestEngine.NET_WIFI, -1).gb <= 2.0);
        assertTrue(SubTestEstimate.ofTruth(1, 24, 20, SubTestEngine.NET_WIFI, -1).gb < per);
        assertEquals(10 * per, SubTestEstimate.ofTruth(10, 35, 25, SubTestEngine.NET_WIFI, -1).gb, 1e-9);
        SubTestEstimate.Cost w = SubTestEstimate.ofTruth(25, 35, 25, SubTestEngine.NET_WIFI, -1), m = SubTestEstimate.ofTruth(25, 35, 25, SubTestEngine.NET_MOBILE, -1);
        assertTrue(m.ms > w.ms);
        assertEquals(w.gb, m.gb, 0);
        String line = SubTestEstimate.truthLine(25, 35, 25, SubTestEngine.NET_WIFI, -1);
        assertTrue(line, line.startsWith("Modo verdade: cerca de ") && line.contains("por título") && line.contains("25 títulos") && line.contains("em Wi-Fi."));
        assertTrue(SubTestEstimate.truthWarning(25, 35, 25, SubTestEngine.NET_WIFI).startsWith("Use Wi-Fi"));
        String mob = SubTestEstimate.truthWarning(25, 35, 25, SubTestEngine.NET_MOBILE);
        assertTrue(mob, mob.startsWith("ATENÇÃO") && mob.contains("use Wi-Fi") && mob.contains("cancelar"));
        assertTrue(SubTestEstimate.ofTruth(25, 35, 25, SubTestEngine.NET_WIFI, 5L << 30).overLimit);
        assertTrue("100 títulos passam as 5 h 30 em 5G", SubTestEstimate.ofTruth(100, 40, 30, SubTestEngine.NET_MOBILE, -1).longRun);
        assertEquals(SubTestEngine.TRUTH_TITLE_CHOICES.length, 4);
    }

    @Test public void mobileDataConfirmationStatesTheGigabytes() {
        String m = SubTestEstimate.mobileConfirm(25, 35, 25);
        assertTrue(m, m.startsWith("O modo verdade vai gastar cerca de ") && m.contains("em dados móveis") && m.contains("25 títulos") && m.endsWith("Continuar?"));
        double gb = SubTestEstimate.ofTruth(25, 35, 25, SubTestEngine.NET_MOBILE, -1).gb;
        assertTrue("o aviso mostra o total, na ordem das dezenas de GB: " + gb, gb > 25 && m.contains(SubTestEstimate.gbText(gb)));
        assertTrue(SubTestEstimate.mobileConfirm(1, 35, 25).contains("(1 título,"));
    }

    @Test public void repeatingTheLastListWithATruthLimitUsesTheFirstN() {
        ArrayList<SubTestEngine.Title> l = new ArrayList<>();
        for (int i = 0; i < 40; i++) { SubTestEngine.Title t = new SubTestEngine.Title(); t.imdb = "tt" + (1000000 + i); t.name = "F" + i; l.add(t); }
        SubTestRepeat.Source src = new SubTestRepeat.Source();
        src.titles.addAll(SubTestRepeat.copy(l));
        SubTestEngine.Config c = truthCfg(10, -1);
        SubTestRepeat.apply(c, src);
        c.titles = Math.min(src.titles.size(), 10);   // o que o ecrã faz com a escolha de N títulos
        TruthMeasurer m = new TruthMeasurer();
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(c), m, new SubTestEngineTest.FakeEnv(), null);
        e.run();
        assertEquals(10, e.st.titles.size());
        for (int i = 0; i < 10; i++) assertEquals("tt" + (1000000 + i), e.st.titles.get(i).imdb);
    }
}
