package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.*;

import java.io.*;
import java.util.*;
import org.junit.Test;

/** Teste de legendas: repetir EXATAMENTE a mesma lista de títulos (do último teste guardado ou de um JSON) e marcar o resultado como repetição. Tudo na JVM. */
public class SubTestRepeatTest {
    static SubTestEngine.Config cfg(int titles, long seed) {
        SubTestEngine.Config c = new SubTestEngine.Config();
        c.mode = SubTestEngine.MODE_COMPLETE; c.titles = titles; c.limitBytes = -1; c.sampleN = 5; c.seed = seed;
        return c;
    }

    static SubTestEngine.State run(SubTestEngine.Config c, SubTestEngineTest.FakeMeasurer m) {
        SubTestEngine e = new SubTestEngine(SubTestEngine.fresh(c), m, new SubTestEngineTest.FakeEnv(), null);
        e.run();
        return e.st;
    }

    /** medidor que sorteia "à sério" (depende da semente) para provar que a repetição NÃO sorteia */
    static class SeedMeasurer extends SubTestEngineTest.FakeMeasurer {
        int picks;
        @Override public List<SubTestEngine.Title> pick(SubTestEngine.Config c) {
            picks++;
            Random r = new Random(c.seed);
            ArrayList<SubTestEngine.Title> l = new ArrayList<>();
            for (int i = 0; i < c.titles; i++) {
                SubTestEngine.Title t = new SubTestEngine.Title();
                t.imdb = "tt" + (1000000 + r.nextInt(900000)); t.name = "T" + i; t.type = r.nextBoolean() ? "series" : "movie"; t.catalog = r.nextBoolean() ? "netflix" : "hbo"; l.add(t);
            }
            return l;
        }
    }

    static List<String> ids(List<SubTestEngine.Title> l) {
        ArrayList<String> o = new ArrayList<>();
        for (SubTestEngine.Title t : l) o.add(t.type + ":" + t.imdb + ":" + t.name + ":" + t.catalog);
        return o;
    }

    @Test public void repeatingTheLastTestUsesTheSameTitlesInTheSameOrderAndNeverPicks() {
        SeedMeasurer m1 = new SeedMeasurer();
        SubTestEngine.State first = run(cfg(30, 777), m1);
        assertEquals(1, m1.picks);
        SubTestRepeat.Source src = SubTestRepeat.fromState(first);
        assertNotNull(src);
        SubTestEngine.Config c = cfg(100, 999);   // o ecrã tinha outra escolha e outra semente: a repetição manda
        SubTestRepeat.apply(c, src);
        assertEquals(30, c.titles);
        assertEquals(777, c.seed);
        SeedMeasurer m2 = new SeedMeasurer();
        SubTestEngine.State again = run(c, m2);
        assertEquals("repetir não sorteia", 0, m2.picks);
        assertEquals(ids(first.titles), ids(again.titles));
        assertEquals(30, again.rows.size());
        for (int i = 0; i < 30; i++) { assertEquals(first.rows.get(i).imdb, again.rows.get(i).imdb); assertEquals(first.rows.get(i).type, again.rows.get(i).type); }
        assertEquals(777, again.cfg.seed);
    }

    @Test public void aNewTestStillPicksAndHasNoRepeatMarks() {
        SeedMeasurer m = new SeedMeasurer();
        SubTestEngine.State s = run(cfg(10, 5), m);
        assertEquals(1, m.picks);
        assertFalse(SubTestRepeat.isRepeat(s.cfg));
        String j = SubTestReport.json(s);
        assertFalse(j.contains("repete_de"));
        assertFalse(j.contains("repete_semente"));
    }

    @Test public void theJsonOfARepeatSaysSoAndKeepsTheSeedAndList() throws Exception {
        SubTestEngine.State first = run(cfg(12, 424242), new SeedMeasurer());
        SubTestEngine.Config c = cfg(50, 1);
        SubTestRepeat.apply(c, SubTestRepeat.fromState(first));
        SubTestEngine.State again = run(c, new SeedMeasurer());
        org.json.JSONObject o = new org.json.JSONObject(SubTestReport.json(again));
        assertEquals("ultimo", o.getString("repete_de"));
        assertEquals(424242L, o.getLong("repete_semente"));
        assertEquals(424242L, o.getLong("semente"));
        assertEquals(12, o.getJSONArray("lista").length());
        assertTrue(SubTestReport.summary(again).contains("REPETIÇÃO"));
        // a lista do JSON da repetição é igual à do original
        org.json.JSONObject o1 = new org.json.JSONObject(SubTestReport.json(first));
        for (int i = 0; i < 12; i++) assertEquals(o1.getJSONArray("lista").getJSONObject(i).getString("imdb"), o.getJSONArray("lista").getJSONObject(i).getString("imdb"));
    }

    @Test public void repeatFromAFileUsesItsListAndSeedAndSaysFicheiro() throws Exception {
        SubTestEngine.State first = run(cfg(15, -8123456789L), new SeedMeasurer());
        String file = SubTestReport.json(first);
        SubTestRepeat.Source src = SubTestRepeat.fromJson(file);
        assertEquals("", src.error);
        assertEquals(-8123456789L, src.seed);
        assertEquals(15, src.titles.size());
        SubTestEngine.Config c = cfg(50, 3);
        SubTestRepeat.apply(c, src);
        SubTestEngine.State again = run(c, new SeedMeasurer());
        assertEquals(ids(first.titles), ids(again.titles));
        org.json.JSONObject o = new org.json.JSONObject(SubTestReport.json(again));
        assertEquals("ficheiro", o.getString("repete_de"));
        assertEquals(-8123456789L, o.getLong("repete_semente"));
    }

    @Test public void aRepeatOfARepeatKeepsTheSameList() throws Exception {
        SubTestEngine.State first = run(cfg(8, 11), new SeedMeasurer());
        SubTestEngine.Config c = cfg(8, 0); SubTestRepeat.apply(c, SubTestRepeat.fromState(first));
        SubTestEngine.State second = run(c, new SeedMeasurer());
        SubTestEngine.Config c2 = cfg(8, 0); SubTestRepeat.apply(c2, SubTestRepeat.fromState(second));
        SubTestEngine.State third = run(c2, new SeedMeasurer());
        assertEquals(ids(first.titles), ids(third.titles));
    }

    @Test public void badFilesGiveAMessageAndNoTitles() {
        assertFalse(SubTestRepeat.fromJson("isto nao e json").error.isEmpty());
        assertFalse(SubTestRepeat.fromJson("{\"versao\":1}").error.isEmpty());
        assertFalse(SubTestRepeat.fromJson("{\"lista\":[{\"imdb\":\"xx\"},{\"nome\":\"sem codigo\"}]}").error.isEmpty());
        assertTrue(SubTestRepeat.fromJson("{\"lista\":[{\"imdb\":\"xx\"}]}").titles.isEmpty());
        assertFalse(SubTestRepeat.fromJson(null).error.isEmpty());
    }

    @Test public void fileParsingSkipsInvalidAndDuplicatesAndCapsAt300() {
        StringBuilder b = new StringBuilder("{\"semente\":5,\"lista\":[{\"imdb\":\"tt0111161\",\"tipo\":\"movie\",\"nome\":\"A\"},{\"imdb\":\"tt0111161\",\"tipo\":\"movie\",\"nome\":\"A de novo\"},{\"imdb\":\"lixo\"},{\"imdb\":\"tt0903747\",\"tipo\":\"series\",\"catalogo\":\"hbo\"}");
        for (int i = 0; i < 400; i++) b.append(",{\"imdb\":\"tt").append(2000000 + i).append("\",\"tipo\":\"movie\"}");
        b.append("]}");
        SubTestRepeat.Source s = SubTestRepeat.fromJson(b.toString());
        assertEquals("", s.error);
        assertEquals(300, s.titles.size());
        assertEquals("tt0111161", s.titles.get(0).imdb);
        assertEquals("tt0903747", s.titles.get(1).imdb);
        assertEquals("series", s.titles.get(1).type);
        assertEquals("hbo", s.titles.get(1).catalog);
        assertEquals(5L, s.seed);
    }

    @Test public void lastSavedPrefersTheCurrentStateWithTitlesThenThePrevious() {
        SubTestEngine.State cur = run(cfg(6, 1), new SeedMeasurer());
        SubTestEngine.State prev = run(cfg(9, 2), new SeedMeasurer());
        assertEquals(6, SubTestRepeat.last(cur, prev).titles.size());
        SubTestEngine.State empty = SubTestEngine.fresh(cfg(6, 3));   // cancelado antes de escolher títulos
        assertEquals(9, SubTestRepeat.last(empty, prev).titles.size());
        assertEquals(9, SubTestRepeat.last(null, prev).titles.size());
        assertNull(SubTestRepeat.last(null, null));
        assertNull(SubTestRepeat.last(empty, null));
    }

    @Test public void theRepeatSurvivesSavingAndResumingTheState() throws Exception {
        SubTestEngine.Config c = cfg(7, 9);
        SubTestRepeat.apply(c, SubTestRepeat.fromState(run(cfg(7, 9), new SeedMeasurer())));
        SubTestEngine.State fresh = SubTestEngine.fresh(c);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try (ObjectOutputStream o = new ObjectOutputStream(bo)) { o.writeObject(fresh); }
        SubTestEngine.State back = (SubTestEngine.State) new ObjectInputStream(new ByteArrayInputStream(bo.toByteArray())).readObject();
        assertTrue(SubTestRepeat.isRepeat(back.cfg));
        SeedMeasurer m = new SeedMeasurer();
        SubTestEngine e = new SubTestEngine(back, m, new SubTestEngineTest.FakeEnv(), null);
        e.run();
        assertEquals(0, m.picks);
        assertEquals(7, e.st.rows.size());
    }

    @Test public void theFileHasNoAddressesOrKeys() {
        SubTestEngine.State s = run(cfg(5, 1), new SeedMeasurer());
        SubTestEngine.Config c = cfg(5, 1); SubTestRepeat.apply(c, SubTestRepeat.fromState(s));
        String j = SubTestReport.json(run(c, new SeedMeasurer()));
        assertFalse(j.contains("http"));
    }
}
