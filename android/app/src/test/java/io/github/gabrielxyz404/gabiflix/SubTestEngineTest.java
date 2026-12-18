package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.*;

import java.io.*;
import java.util.*;
import org.junit.Test;

/** Teste de legendas: limite de dados, pausas, retoma, cancelamento, amostra da Poupança e resultados sem segredos (tudo na JVM, sem Android). */
public class SubTestEngineTest {
    static final String SECRET_URL = "https://torrentio.strem.fun/realdebrid=ABCDEF0123456789ABCDEF0123456789ABCDEF/stream/movie/tt1.json";

    static class FakeMeasurer implements SubTestEngine.Measurer {
        int lights, audios, oldRuns;
        long lightBytes = 200_000, audioBytes = 60L << 20;
        Runnable beforeTitle;
        public List<SubTestEngine.Title> pick(SubTestEngine.Config c) {
            ArrayList<SubTestEngine.Title> l = new ArrayList<>();
            for (int i = 0; i < c.titles; i++) {
                SubTestEngine.Title t = new SubTestEngine.Title();
                t.imdb = "tt" + (1000 + i); t.name = "Titulo " + i; t.type = i % 3 == 0 ? "series" : "movie"; t.catalog = i % 2 == 0 ? "netflix" : "hbo"; l.add(t);
            }
            return l;
        }
        public SubTestEngine.Row light(SubTestEngine.Title t, int idx, SubTestEngine.Ctl ctl) {
            lights++;
            if (beforeTitle != null) beforeTitle.run();
            ctl.light.addAndGet(lightBytes);
            SubTestEngine.Row r = new SubTestEngine.Row();
            r.imdb = t.imdb; r.name = t.name; r.type = t.type; r.catalog = t.catalog;
            r.light = idx % 10 == 9 ? "sem_legenda" : "ok";
            r.subOrigin = idx % 4 == 0 ? "hash" : "titulo"; r.fonte = "RD 1080p";
            return r;
        }
        public void audio(SubTestEngine.Row r, SubTestEngine.Title t, boolean complete, boolean old, SubTestEngine.Ctl ctl) {
            audios++;
            ctl.audio.addAndGet(audioBytes);
            r.audioDone = true; r.audio = r.idx % 5 == 0 ? "FIX" : r.idx % 7 == 0 ? "REFUSED" : "OK";
            r.offsetMs = r.idx % 5 == 0 ? -3000 : 0; r.audioMs = 8000 + r.idx * 10L; r.estErrMs = 90; r.windows = 3; r.winsAgree = 3; r.winsValid = 3; r.origem = "near_etapa1";
            r.note = "veio de " + SECRET_URL + " token=SEGREDOSEGREDOSEGREDOSEGREDO123456";
            if (old) oldRuns++;
            if (old) { r.oldDone = true; r.oldAudio = "OK"; r.oldOffsetMs = r.offsetMs + 40; r.oldMs = 20000; }
        }
    }

    static class FakeEnv implements SubTestEngine.Env {
        boolean net = true, charging = false, busy = false; int battery = 80; long now = 0;
        List<Runnable> onSleep = new ArrayList<>();
        public boolean networkOk(int n) { return net; }
        public int batteryPct() { return battery; }
        public boolean charging() { return charging; }
        public boolean userBusy() { return busy; }
        public void sleep(long ms) { now += ms; if (!onSleep.isEmpty()) onSleep.remove(0).run(); }
        public long now() { return now; }
    }

    static SubTestEngine.Config cfg(int mode, int titles, long limit) {
        SubTestEngine.Config c = new SubTestEngine.Config();
        c.mode = mode; c.titles = titles; c.limitBytes = limit; c.sampleN = 5; c.seed = 42;
        return c;
    }

    /** corrigir: só os títulos com a PT recusada pelo áudio ou sem PT (e sem PT embutida completa), só no modo Completo, e os bytes contam */
    @Test public void fixRunsOnlyOnRefusedOrMissingSubtitles() {
        final ArrayList<Integer> fixed = new ArrayList<>();
        FakeMeasurer m = new FakeMeasurer() {
            @Override public void fix(SubTestEngine.Row r, SubTestEngine.Title t, SubTestEngine.Ctl ctl) { fixed.add(r.idx); ctl.audio.addAndGet(1000); r.fix = r.idx == 9 ? "sem_inglesa" : "guardada"; }
        };
        SubTestEngine.Config c = cfg(SubTestEngine.MODE_COMPLETE, 30, -1);
        c.fix = true;
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(c), m, new FakeEnv(), null);
        e.run();
        // REFUSED: idx % 7 == 0 e não % 5 (7, 14, 21, 28); sem legenda: 9, 19, 29
        assertEquals(Arrays.asList(7, 9, 14, 19, 21, 28, 29), fixed);
        assertEquals(27 * (60L << 20) + 7 * 1000L, e.st.bytesAudio);
        String rep = SubTestReport.summary(e.st);
        assertTrue(rep, rep.contains("CORRIGIR (legenda recusada ou sem PT): 7 títulos · traduzida e guardada: 6"));

        fixed.clear();
        c = cfg(SubTestEngine.MODE_COMPLETE, 30, -1);   // desligado: nada
        new SubTestEngine(SubTestEngine.fresh(c), m, new FakeEnv(), null).run();
        assertTrue(fixed.isEmpty());
        c = cfg(SubTestEngine.MODE_SAVER, 30, -1); c.fix = true;   // Poupança: nada
        new SubTestEngine(SubTestEngine.fresh(c), m, new FakeEnv(), null).run();
        assertTrue(fixed.isEmpty());

        SubTestEngine.Row r = new SubTestEngine.Row();
        r.light = "sem_legenda"; r.embPt = 3;
        assertFalse("PT embutida completa: o leitor usa-a", SubTestEngine.needsFix(r));
    }

    @Test public void completeModeDoesAudioOnEveryTitleWithSubtitle() {
        FakeMeasurer m = new FakeMeasurer();
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(cfg(SubTestEngine.MODE_COMPLETE, 30, -1)), m, new FakeEnv(), null);
        e.run();
        assertTrue(e.st.finished);
        assertEquals(30, e.st.rows.size());
        assertEquals(27, m.audios);   // 3 sem legenda
        assertFalse(e.st.limitHit);
        assertEquals(30 * 200_000L, e.st.bytesLight);
        assertEquals(27 * (60L << 20), e.st.bytesAudio);
    }

    @Test public void saverModeRunsLightOnAllAndAudioOnlyOnTheSample() {
        FakeMeasurer m = new FakeMeasurer();
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(cfg(SubTestEngine.MODE_SAVER, 30, -1)), m, new FakeEnv(), null);
        e.run();
        assertEquals(30, m.lights);
        assertEquals(5, m.audios);
        int withAudio = 0;
        for (SubTestEngine.Row r : e.st.rows) if (r.audioDone) { withAudio++; assertEquals("ok", r.light); }
        assertEquals(5, withAudio);
    }

    @Test public void stopsAloneAtTheLimitAndKeepsTheResults() {
        FakeMeasurer m = new FakeMeasurer();
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(cfg(SubTestEngine.MODE_COMPLETE, 100, 300L << 20)), m, new FakeEnv(), null);
        e.run();
        assertTrue(e.st.limitHit);
        assertTrue(e.st.finished);
        assertTrue(e.st.rows.size() >= 4 && e.st.rows.size() < 20);
        assertTrue(e.st.bytesLight + e.st.bytesAudio >= 300L << 20);
        assertTrue(SubTestReport.summary(e.st).contains("parou no limite de dados"));
    }

    @Test public void noLimitNeverStopsForData() {
        FakeMeasurer m = new FakeMeasurer(); m.audioBytes = 5L << 30;
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(cfg(SubTestEngine.MODE_COMPLETE, 12, -1)), m, new FakeEnv(), null);
        e.run();
        assertFalse(e.st.limitHit);
        assertEquals(12, e.st.rows.size());
    }

    @Test public void pausesOnLowBatteryWithoutChargerAndResumesWhereItStopped() {
        FakeMeasurer m = new FakeMeasurer();
        FakeEnv env = new FakeEnv();
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(cfg(SubTestEngine.MODE_COMPLETE, 10, -1)), m, env, null);
        m.beforeTitle = () -> { if (m.lights == 4) env.battery = 15; };
        final int[] seenPaused = {0};
        env.onSleep.add(() -> { seenPaused[0] = e.st.rows.size(); });
        env.onSleep.add(() -> env.charging = true);   // ligou o carregador: pode continuar
        e.run();
        assertEquals(4, seenPaused[0] == 0 ? 4 : seenPaused[0]);
        assertTrue(e.st.pauseCount >= 1);
        assertEquals(10, e.st.rows.size());
        assertEquals("", e.st.pausedReason);
    }

    @Test public void pausesWhileUserWatchesOnTvAndOnWrongNetwork() {
        FakeMeasurer m = new FakeMeasurer();
        FakeEnv env = new FakeEnv();
        env.busy = true; env.net = false;
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(cfg(SubTestEngine.MODE_COMPLETE, 3, -1)), m, env, null);
        assertEquals("sem Wi-Fi", e.pauseReason());
        env.net = true;
        assertEquals("a ver outra coisa", e.pauseReason());
        env.busy = false; env.battery = 10;
        assertEquals("bateria abaixo de 20 %", e.pauseReason());
        env.charging = true;
        assertNull(e.pauseReason());
        SubTestEngine.Config mob = cfg(0, 3, -1); mob.net = SubTestEngine.NET_MOBILE;
        env.net = false;
        assertEquals("sem ligação", new SubTestEngine(SubTestEngine.fresh(mob), m, env, null).pauseReason());
    }

    @Test public void cancelKeepsWhatWasDoneAndProducesResults() {
        FakeMeasurer m = new FakeMeasurer();
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(cfg(SubTestEngine.MODE_COMPLETE, 50, -1)), m, new FakeEnv(), null);
        m.beforeTitle = () -> { if (m.lights == 6) e.cancel(); };
        e.run();
        assertTrue(e.st.cancelled);
        assertTrue(e.st.finished);
        assertEquals(5, e.st.rows.size());
        assertTrue(SubTestReport.summary(e.st).contains("cancelado"));
        assertTrue(SubTestReport.json(e.st).contains("\"cancelado\":true"));
    }

    @Test public void resumesFromASerializedStateAfterTheProcessDied() throws Exception {
        FakeMeasurer m = new FakeMeasurer();
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(cfg(SubTestEngine.MODE_COMPLETE, 20, -1)), m, new FakeEnv(), null);
        m.beforeTitle = () -> { if (m.lights == 9) e.cancel(); };
        e.run();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        new ObjectOutputStream(bo).writeObject(e.st);
        SubTestEngine.State back = (SubTestEngine.State) new ObjectInputStream(new ByteArrayInputStream(bo.toByteArray())).readObject();
        back.cancelled = false; back.finished = false;
        FakeMeasurer m2 = new FakeMeasurer();
        SubTestEngine e2 = new SubTestEngine(back, m2, new FakeEnv(), null);
        e2.run();
        assertEquals(20, back.rows.size());
        assertEquals(12, m2.lights);   // retomou no título 9 (índice 8 ficou por fazer)
        Set<Integer> idx = new HashSet<>();
        for (SubTestEngine.Row r : back.rows) assertTrue("repetido " + r.idx, idx.add(r.idx));
    }

    @Test public void resultsNeverContainUrlsKeysOrTokens() {
        FakeMeasurer m = new FakeMeasurer();
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(cfg(SubTestEngine.MODE_COMPLETE, 20, -1)), m, new FakeEnv(), null);
        e.run();
        String j = SubTestReport.json(e.st), s = SubTestReport.summary(e.st);
        assertFalse(j, SubTestReport.hasSecrets(j));
        assertFalse(s, SubTestReport.hasSecrets(s));
        assertFalse(j.contains("ABCDEF0123"));
        assertFalse(j.contains("SEGREDOSEGREDO"));
        assertTrue(j.contains("\"imdb\":\"tt1000\""));
        assertTrue(j.contains("Titulo 0"));
        assertTrue(s.contains("mediana"));
        assertTrue(s.contains("POR CATÁLOGO"));
        assertTrue(s.contains("POR TIPO"));
    }

    @Test public void statusLineShowsProgressAndData() {
        SubTestEngine.State s = SubTestEngine.fresh(cfg(0, 300, -1));
        s.next = 37; s.bytesLight = 1L << 30;
        assertEquals("Teste de legendas: 37/300 · 1,00 GB", SubTestReport.statusLine(s));
    }

    @Test public void statsMedianAndP90() {
        List<Double> v = Arrays.asList(1.0, 2.0, 3.0, 4.0, 10.0);
        assertEquals(3.0, SubTestReport.median(v), 1e-9);
        assertEquals(10.0, SubTestReport.pct(v, 0.9), 1e-9);
    }

    // ---- progresso ao vivo: contadores, título e passo, tempo e estimativa

    /** o título só acaba quando o teste manda; antes disso o ecrã (o State) já tem de mostrar bytes, título e passo */
    @Test public void liveCountersTitleAndStepBeforeFirstTitleEnds() throws Exception {
        final java.util.concurrent.CountDownLatch inside = new java.util.concurrent.CountDownLatch(1), release = new java.util.concurrent.CountDownLatch(1);
        FakeMeasurer m = new FakeMeasurer() {
            @Override public void audio(SubTestEngine.Row r, SubTestEngine.Title t, boolean complete, boolean old, SubTestEngine.Ctl ctl) {
                ctl.title = SubTestReport.label(t.name, "series", "tt1:2:5");
                ctl.step = "áudio janela 2/3";
                ctl.audio.addAndGet(5L << 20);
                inside.countDown();
                try { release.await(10, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
            }
        };
        final SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(cfg(SubTestEngine.MODE_COMPLETE, 3, -1)), m, new FakeEnv(), null);
        Thread th = new Thread(e::run);
        th.start();
        assertTrue(inside.await(10, java.util.concurrent.TimeUnit.SECONDS));
        // sem esperar pelo fim do título: o relógio de 1 s do motor tem de passar os bytes e o texto para o State
        long end = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < end && e.st.bytesAudio == 0) Thread.sleep(50);
        assertEquals(0, e.st.next);                                   // nenhum título acabou
        assertEquals(5L << 20, e.st.bytesAudio);
        assertEquals(200_000L, e.st.bytesLight);
        assertEquals("Titulo 0 S2E5", e.st.curTitle);
        assertEquals("áudio janela 2/3", e.st.curStep);
        assertEquals("A medir: Titulo 0 S2E5 · áudio (janela 2/3)", SubTestReport.nowLine(e.st));
        assertEquals(-1, e.st.etaMs);                                 // sem títulos acabados: sem estimativa
        assertTrue(SubTestReport.timeLine(e.st).contains("estimativa depois do 1.º título"));
        release.countDown();
        th.join(10000);
        assertTrue(e.st.finished);
        assertEquals("", e.st.curStep);
    }

    @Test public void etaFromAverageOfFinishedTitles() {
        FakeEnv env = new FakeEnv();
        FakeMeasurer m = new FakeMeasurer() {
            @Override public void audio(SubTestEngine.Row r, SubTestEngine.Title t, boolean complete, boolean old, SubTestEngine.Ctl ctl) {
                env.now += 60_000;   // cada título leva 1 min
            }
        };
        final java.util.List<Long> etas = new ArrayList<>();
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(cfg(SubTestEngine.MODE_COMPLETE, 4, -1)), m, env, s -> etas.add(s.etaMs));
        e.run();
        assertEquals(-1L, (long) etas.get(0));                        // o primeiro publish (a escolher títulos) ainda sem estimativa
        assertTrue(etas.contains(180_000L));                          // 1 acabado, faltam 3 -> 3 min
        assertTrue(etas.contains(60_000L));                           // 3 acabados, falta 1
        assertEquals(240_000L, e.st.elapsedMs);
    }

    @Test public void stateWithLiveFieldsStaysSerializableAndResumes() throws Exception {
        FakeMeasurer m = new FakeMeasurer();
        SubTestEngine.State st = SubTestEngine.fresh(cfg(SubTestEngine.MODE_COMPLETE, 6, -1));
        FakeEnv env = new FakeEnv();
        final SubTestEngine[] holder = new SubTestEngine[1];
        m.beforeTitle = () -> { if (m.lights == 3) holder[0].cancel(); };
        SubTestEngine e = new SubTestEngine(st, m, env, null);
        holder[0] = e;
        e.run();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try (ObjectOutputStream o = new ObjectOutputStream(bo)) { o.writeObject(st); }
        SubTestEngine.State back;
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bo.toByteArray()))) { back = (SubTestEngine.State) in.readObject(); }
        assertEquals(st.next, back.next);
        assertEquals(st.workTitles, back.workTitles);
        back.finished = false; back.cancelled = false;
        FakeMeasurer m2 = new FakeMeasurer();
        new SubTestEngine(back, m2, new FakeEnv(), null).run();
        assertTrue(back.finished);
        assertEquals(6, back.rows.size());
    }

    @Test public void labelAndDurations() {
        assertEquals("Gigantes de Aço", SubTestReport.label("Gigantes de Aço", "movie", "tt1"));
        assertEquals("Dark S1E3", SubTestReport.label("Dark", "series", "tt2:1:3"));
        assertEquals("45 s", SubTestReport.dur(45_000));
        assertEquals("12 min 03 s", SubTestReport.dur(723_000));
        assertEquals("1 h 05 min", SubTestReport.dur(3_900_000));
        assertEquals("áudio (janela 2/3)", SubTestReport.stepText("áudio janela 2/3"));
        assertEquals("moviehash", SubTestReport.stepText("moviehash"));
    }

    // ---- escolha de 50/100/300, sorteio com semente, relatório ----
    static List<SubTestEngine.Title> ids(SubTestEngine.State st) { return st.titles; }

    @Test public void defaultIs50AndEachNewTestGetsItsOwnSeed() {
        assertEquals(50, new SubTestEngine.Config().titles);
        assertNotEquals(new SubTestEngine.Config().seed, new SubTestEngine.Config().seed);
    }

    @Test public void statusLineShowsKOverTheChosenNumberForEveryChoice() {
        for (int n : SubTestEngine.TITLE_CHOICES) {
            SubTestEngine.State st = SubTestEngine.fresh(cfg(SubTestEngine.MODE_COMPLETE, n, -1));
            assertTrue(SubTestReport.statusLine(st), SubTestReport.statusLine(st).startsWith("Teste de legendas: 0/" + n + " · "));
            FakeMeasurer m = new FakeMeasurer();
            SubTestEngine e = new SubTestEngine(st, m, new FakeEnv(), null);
            m.beforeTitle = () -> { if (m.lights == 3) e.cancel(); };
            e.run();
            assertTrue(SubTestReport.statusLine(st), SubTestReport.statusLine(st).startsWith("Teste de legendas: 2/" + n + " · "));
        }
    }

    @Test public void resumeKeepsTheChoiceTheSeedAndTheDrawnList() throws Exception {
        SubTestEngine.Config c = cfg(SubTestEngine.MODE_COMPLETE, 100, -1);
        c.seed = 777;
        final FakeMeasurer m = new FakeMeasurer();
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(c), m, new FakeEnv(), null);
        m.beforeTitle = () -> { if (m.lights == 8) throw new RuntimeException("morreu"); };
        e.run();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try (ObjectOutputStream o = new ObjectOutputStream(bo)) { o.writeObject(e.st); }
        SubTestEngine.State back = (SubTestEngine.State) new ObjectInputStream(new ByteArrayInputStream(bo.toByteArray())).readObject();
        List<String> before = new ArrayList<>(); for (SubTestEngine.Title t : back.titles) before.add(t.type + t.imdb);
        assertEquals(100, back.cfg.titles);
        assertEquals(777, back.cfg.seed);
        FakeMeasurer m2 = new FakeMeasurer() { @Override public List<SubTestEngine.Title> pick(SubTestEngine.Config cc) { throw new AssertionError("não devia voltar a sortear"); } };
        back.finished = false;
        SubTestEngine e2 = new SubTestEngine(back, m2, new FakeEnv(), null);
        e2.run();
        List<String> after = new ArrayList<>(); for (SubTestEngine.Title t : e2.st.titles) after.add(t.type + t.imdb);
        assertEquals("a retoma continua com a mesma lista", before, after);
        assertEquals(100, e2.st.cfg.titles);
        assertTrue(SubTestReport.statusLine(e2.st).contains("/100 · "));
    }

    @Test public void reportsCarryTheSeedAndTheWholeDrawnListWithoutSecrets() {
        SubTestEngine.Config c = cfg(SubTestEngine.MODE_COMPLETE, 12, -1);
        c.seed = 424242;
        FakeMeasurer m = new FakeMeasurer();
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(c), m, new FakeEnv(), null);
        m.beforeTitle = () -> { if (m.lights == 5) e.cancel(); };
        e.run();   // cancelado: 4 medidos, 12 sorteados
        String json = SubTestReport.json(e.st), txt = SubTestReport.txt(e.st);
        assertTrue(json.contains("\"semente\":424242"));
        assertTrue(txt.contains("Semente do sorteio: 424242"));
        assertTrue(txt.contains("LISTA DE TÍTULOS SORTEADOS (semente 424242)"));
        int listed = 0; for (String l : txt.split("\n")) if (l.matches("\\d+ \\| tt\\d+ \\| (filme|série) \\| \\w+ \\| .*")) listed++;
        assertEquals("a lista traz os 12 sorteados, não só os 4 medidos", 12, listed);
        assertEquals(12, json.substring(json.indexOf("\"lista\"")).split("\"imdb\"", -1).length - 1);
        assertFalse(SubTestReport.hasSecrets(json));
        assertFalse(SubTestReport.hasSecrets(txt));
    }

    @Test public void hashLinesTellApartNotComputedUnidentifiedAndIdentifiedWithoutPtHash() {
        SubTestEngine.State st = SubTestEngine.fresh(cfg(SubTestEngine.MODE_SAVER, 4, -1));
        st.cfg.titles = 4;
        String[] why = {null, null, null, "início do arquivo: HTTP 403"};
        for (int i = 0; i < 4; i++) {
            SubTestEngine.Row r = new SubTestEngine.Row();
            r.idx = i; r.imdb = "tt" + i; r.name = "T" + i; r.type = "movie"; r.catalog = "netflix"; r.light = "ok"; r.hashTried = true; r.hashOk = why[i] == null;
            if (!r.hashOk) r.hashErr = SubTestReport.hashReason(why[i]);
            r.hashSent = r.hashOk; r.addonMatchField = true; r.addonItems = 5;
            if (i == 0) { r.hashHitsPt = 1; r.subOrigin = "hash"; }
            if (i == 1) r.hashHitsRef = 1;
            st.rows.add(r);
        }
        st.finished = true;
        String s = SubTestReport.summary(st);
        assertTrue(s, s.contains("moviehash calculado (no ficheiro que o player tocaria): 3/4"));
        assertTrue(s, s.contains("ficheiro identificado pelo hash (legenda de qualquer idioma casa): 2/3"));
        assertTrue(s, s.contains("com legenda PT que casa com o hash: 1/3"));
        assertTrue(s, s.contains("moviehash não calculado por: 1x HTTP 403"));
        assertTrue(s, s.contains("legenda escolhida do hash (casa com o ficheiro): 1/4"));
        String t = SubTestReport.table(st);
        assertTrue(t.contains("| pt "));
        assertTrue(t.contains("| id "));
        assertTrue(t.contains("| calc "));
        assertTrue(t.contains("| não "));
    }

    @Test public void reportSaysWhichNetworkTheDataUsed() {
        SubTestEngine.Config mob = cfg(0, 3, -1); mob.net = SubTestEngine.NET_MOBILE;
        FakeEnv env = new FakeEnv() { @Override public int netKind() { return SubTestEngine.NETK_MOBILE; } };
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(mob), new FakeMeasurer(), env, null);
        e.run();
        assertTrue(e.st.sawMobile);
        assertFalse(e.st.sawWifi);
        assertTrue(SubTestReport.summary(e.st).contains("Rede em que os dados passaram: dados móveis"));
        assertTrue(SubTestReport.json(e.st).contains("\"rede_usada\":\"movel\""));
    }

    @Test public void pickBytesCountAsData() {
        FakeMeasurer m = new FakeMeasurer() { @Override public long takePickBytes() { return 5_000_000; } };
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(cfg(SubTestEngine.MODE_COMPLETE, 3, -1)), m, new FakeEnv(), null);
        e.run();
        assertTrue(e.st.bytesLight >= 5_000_000L + 3 * 200_000L);
    }

    @Test public void partialAndCancelledResultsAreReportedAsSuch() {
        FakeMeasurer m = new FakeMeasurer();
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(cfg(SubTestEngine.MODE_COMPLETE, 20, -1)), m, new FakeEnv(), null);
        m.beforeTitle = () -> { if (m.lights == 4) e.cancel(); };
        e.run();
        assertTrue(SubTestReport.txt(e.st).contains("cancelado (resultados do que foi feito)"));
        e.st.finished = false; e.st.cancelled = false;   // teste ainda a correr (descarga parcial)
        assertTrue(SubTestReport.summary(e.st).contains("parcial (o teste não acabou"));
        assertTrue(SubTestReport.json(e.st).contains("\"concluido\":false"));
    }

    @Test public void oldEngineStepDoesNotRunByDefaultAndTheReportStaysCoherent() {
        assertFalse("RUN_OLD_ENGINE desligado por omissão", SubTestEngine.RUN_OLD_ENGINE);
        assertFalse(new SubTestEngine.Config().compareOld);
        SubTestEngine.Config c = cfg(SubTestEngine.MODE_COMPLETE, 12, -1);   // cfg() não mexe em compareOld: fica o valor por omissão
        FakeMeasurer m = new FakeMeasurer();
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(c), m, new FakeEnv(), null);
        e.run();
        assertTrue(e.st.finished);
        assertTrue(m.audios > 0);
        assertEquals("o motor antigo não corre", 0, m.oldRuns);
        assertEquals(0L, e.st.bytesOld);
        String all = SubTestReport.summary(e.st) + SubTestReport.txt(e.st) + SubTestReport.json(e.st);
        assertFalse(all, all.contains("motor antigo"));
        assertFalse(all, all.contains("bytes_motor_antigo"));
        assertFalse(all, all.contains("\"antigo"));
        assertFalse(all, all.contains("0/0"));
        assertFalse(all, all.contains("NaN"));
    }

    @Test public void oldEngineStepStillRunsWhenSwitchedOnAndTheReportComparesIt() {
        SubTestEngine.Config c = cfg(SubTestEngine.MODE_COMPLETE, 12, -1);
        c.compareOld = true;
        FakeMeasurer m = new FakeMeasurer();
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(c), m, new FakeEnv(), null);
        e.run();
        assertEquals(m.audios, m.oldRuns);
        assertTrue(SubTestReport.txt(e.st).contains("motor antigo: concorda com o novo em"));
        assertTrue(SubTestReport.json(e.st).contains("\"antigo\":\"OK\""));
    }
}
