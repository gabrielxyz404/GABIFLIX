package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** As regras do Mais Tarde (lista de desejos) da TV: o que aparece, "visto", filtros com contagem, ordens e "Novo episódio". Iguais às da página web. */
public class LibraryModelTest {
    private static final long NOW = LibraryModel.parseIso("2026-12-07T12:00:00.000Z");

    private static JSONObject item(String id, String type, String name, String added) throws Exception {
        return new JSONObject().put("_id", id).put("type", type).put("name", name).put("removed", false).put("temp", false).put("_ctime", added).put("_mtime", added)
                .put("poster", "").put("state", new JSONObject().put("timesWatched", 0).put("flaggedWatched", 0).put("timeOffset", 0).put("lastWatched", added).put("video_id", JSONObject.NULL));
    }

    private static final LibraryModel.Titles PT = id -> {
        switch (id) {
            case "tt1": return new String[]{"Ruptura", "2022", "p1"};
            case "tt2": return new String[]{"A Fonte da Juventude", "2025", "p2"};
            case "tt3": return new String[]{"Bad Monkey", "2024", ""};
            default: return null;
        }
    };

    private List<JSONObject> lib() throws Exception {
        List<JSONObject> l = new ArrayList<>();
        l.add(item("tt1", "series", "Severance", "2026-11-01T10:00:00.000Z"));
        l.add(item("tt2", "movie", "Fountain of Youth", "2026-11-03T10:00:00.000Z"));
        l.add(item("tt3", "series", "Bad Monkey", "2026-11-02T10:00:00.000Z"));
        l.add(item("tt4", "movie", "Fora do indice", "2026-11-04T10:00:00.000Z"));
        l.add(item("kitsu:9", "channel", "Canal", "2026-11-05T10:00:00.000Z"));
        l.add(item("tt5", "movie", "Removido", "2026-11-06T10:00:00.000Z").put("removed", true));
        return l;
    }

    @Test public void onlyMoviesAndSeriesThatWereNotRemovedAreListed() throws Exception {
        List<LibraryModel.Row> r = LibraryModel.rows(lib(), PT, null, LibraryModel.ALL, LibraryModel.SORT_RECENT, NOW);
        assertEquals(4, r.size());
        assertEquals("o mais recente primeiro", "tt4", r.get(0).id);
        assertEquals("tt2", r.get(1).id);
        assertEquals("tt3", r.get(2).id);
        assertEquals("tt1", r.get(3).id);
    }

    @Test public void titlesComeFromTheIndexAndFallBackToTheAccountName() throws Exception {
        List<LibraryModel.Row> r = LibraryModel.rows(lib(), PT, null, LibraryModel.ALL, LibraryModel.SORT_RECENT, NOW);
        assertEquals("Fora do indice", r.get(0).title);
        assertEquals("", r.get(0).year);
        assertEquals("Filme", r.get(0).meta());
        assertEquals("A Fonte da Juventude", r.get(1).title);
        assertEquals("2025 · Filme", r.get(1).meta());
        assertEquals("Ruptura", r.get(3).title);
        assertEquals("2022 · Série", r.get(3).meta());
        assertEquals("sem índice: os nomes da conta", "Severance", LibraryModel.rows(lib(), null, null, LibraryModel.SERIES, LibraryModel.SORT_AZ, NOW).get(1).title);
    }

    @Test public void alphabeticalIgnoresAccentsAndLeadingArticlesStay() throws Exception {
        List<LibraryModel.Row> r = LibraryModel.rows(lib(), PT, null, LibraryModel.ALL, LibraryModel.SORT_AZ, NOW);
        assertEquals("A Fonte da Juventude", r.get(0).title);
        assertEquals("Bad Monkey", r.get(1).title);
        assertEquals("Fora do indice", r.get(2).title);
        assertEquals("Ruptura", r.get(3).title);
    }

    @Test public void yearOrderIsNewestFirstAndUnknownLast() throws Exception {
        List<LibraryModel.Row> r = LibraryModel.rows(lib(), PT, null, LibraryModel.ALL, LibraryModel.SORT_YEAR, NOW);
        assertEquals("tt2", r.get(0).id);   // 2025
        assertEquals("tt3", r.get(1).id);   // 2024
        assertEquals("tt1", r.get(2).id);   // 2022
        assertEquals("tt4", r.get(3).id);   // sem ano
    }

    @Test public void aMovieIsSeenWithAFlagOrACounterWithoutProgressButASeriesOnlyWhenFlagged() throws Exception {
        JSONObject movie = item("tt2", "movie", "x", "2026-11-03T10:00:00.000Z");
        movie.getJSONObject("state").put("timesWatched", 1);
        assertTrue(LibraryModel.isSeen(movie));
        movie.getJSONObject("state").put("timeOffset", 600000);
        assertFalse("voltou a vê-lo e parou a meio: continua na lista", LibraryModel.isSeen(movie));
        movie.getJSONObject("state").put("flaggedWatched", 1);
        assertTrue("marcado como visto é visto, haja o progresso que houver", LibraryModel.isSeen(movie));
        JSONObject series = item("tt1", "series", "x", "2026-11-03T10:00:00.000Z");
        series.getJSONObject("state").put("timesWatched", 4).put("video_id", "tt1:1:5");
        assertFalse("ter episódios vistos não faz a série vista", LibraryModel.isSeen(series));
        series.getJSONObject("state").put("flaggedWatched", 1);
        assertTrue(LibraryModel.isSeen(series));
    }

    @Test public void seenTitlesAreHiddenAndNotCounted() throws Exception {
        List<JSONObject> l = lib();
        assertArrayEquals(new int[]{4, 2, 2}, LibraryModel.counts(l));
        l.get(1).getJSONObject("state").put("flaggedWatched", 1);   // tt2 (filme) visto: esconde-se, mas a conta não muda
        assertFalse(LibraryModel.listable(l.get(1)));
        assertFalse(l.get(1).optBoolean("removed"));
        assertArrayEquals(new int[]{3, 1, 2}, LibraryModel.counts(l));
        assertEquals(3, LibraryModel.rows(l, PT, null, LibraryModel.ALL, LibraryModel.SORT_RECENT, NOW).size());
        assertEquals(1, LibraryModel.rows(l, PT, null, LibraryModel.MOVIE, LibraryModel.SORT_RECENT, NOW).size());
    }

    @Test public void markingSeenTakesItOutOfTheListAndZeroesTheStoppedTime() throws Exception {
        JSONObject it = item("tt2", "movie", "x", "2026-11-03T10:00:00.000Z");
        it.getJSONObject("state").put("timeOffset", 600000);
        LibraryModel.setSeenOut(it, "2026-12-01T00:00:00.000Z");
        assertEquals(0, it.getJSONObject("state").getLong("timeOffset"));
        assertEquals(1, it.getJSONObject("state").getInt("timesWatched"));
        assertEquals(1, it.getJSONObject("state").getInt("flaggedWatched"));
        assertTrue(it.getBoolean("removed"));
        assertFalse("sem tempo parado: não fica em Continuar a ver", it.getBoolean("temp"));
        assertTrue(LibraryModel.isSeen(it));
        assertFalse(LibraryModel.listable(it));
    }

    @Test public void removingKeepsAStartedTitleInContinueWatching() throws Exception {
        JSONObject it = item("tt2", "movie", "x", "2026-11-03T10:00:00.000Z");
        it.getJSONObject("state").put("timeOffset", 600000);
        LibraryModel.setRemoved(it, true);
        assertTrue(it.getBoolean("removed"));
        assertTrue("com tempo parado fica temporário (continua no Continuar a ver)", it.getBoolean("temp"));
        assertFalse(LibraryModel.listable(it));
        LibraryModel.setRemoved(it, false);
        assertTrue(LibraryModel.listable(it));
        assertFalse(it.getBoolean("temp"));
        JSONObject fresh = item("tt3", "movie", "y", "2026-11-03T10:00:00.000Z");
        LibraryModel.setRemoved(fresh, true);
        assertFalse(fresh.getBoolean("temp"));
    }

    // ---------- Novo episódio ----------

    private static JSONObject started(String video, long off) throws Exception {
        JSONObject it = item("tt1", "series", "x", "2026-11-01T10:00:00.000Z");
        it.getJSONObject("state").put("video_id", video).put("timeOffset", off).put("timesWatched", 2);
        return it;
    }

    private static JSONArray recent(Object... eps) {
        JSONArray a = new JSONArray();
        for (int i = 0; i < eps.length; i += 3) a.put(new JSONArray().put(eps[i]).put(eps[i + 1]).put(eps[i + 2]));
        return a;
    }

    @Test public void recentEpisodesKeepOnlyAiredOnesFromTheLast30DaysAndSkipSpecials() throws Exception {
        JSONArray v = new JSONArray()
                .put(new JSONObject().put("season", 1).put("episode", 1).put("released", "2025-01-01T00:00:00.000Z"))
                .put(new JSONObject().put("season", 2).put("episode", 1).put("released", "2026-12-04T00:00:00.000Z"))
                .put(new JSONObject().put("season", 2).put("episode", 2).put("released", "2026-12-20T00:00:00.000Z"))
                .put(new JSONObject().put("season", 0).put("episode", 1).put("released", "2026-12-04T00:00:00.000Z"))
                .put(new JSONObject().put("season", 2).put("number", 3).put("firstAired", "2026-12-05T00:00:00.000Z"));
        JSONArray r = LibraryModel.recentEps(v, NOW);
        assertEquals(2, r.length());
        assertEquals("[2,1,\"2026-12-04\"]", r.getJSONArray(0).toString());
        assertEquals("[2,3,\"2026-12-05\"]", r.getJSONArray(1).toString());
    }

    @Test public void aNewEpisodeAfterTheOneYouAreOnIsNew() throws Exception {
        assertTrue(LibraryModel.hasNew(started("tt1:1:8", 0), recent(2, 1, "2026-12-04"), NOW));
        assertFalse("episódio já visto (antes do ponto onde estás)", LibraryModel.hasNew(started("tt1:2:3", 0), recent(2, 1, "2026-12-04"), NOW));
        assertFalse("mais antigo que 21 dias", LibraryModel.hasNew(started("tt1:1:8", 0), recent(2, 1, "2026-11-10"), NOW));
    }

    @Test public void theEpisodeYouAreWaitingOnCountsButOneInProgressDoesNot() throws Exception {
        assertTrue("o episódio seguinte espera por ti (1 ms)", LibraryModel.hasNew(started("tt1:2:1", 1), recent(2, 1, "2026-12-04"), NOW));
        assertFalse("já começaste a vê-lo", LibraryModel.hasNew(started("tt1:2:1", 900000), recent(2, 1, "2026-12-04"), NOW));
        assertFalse("acabado, sem tempo parado", LibraryModel.hasNew(started("tt1:2:1", 0), recent(2, 1, "2026-12-04"), NOW));
    }

    @Test public void aSeriesYouNeverStartedHasNoNewEpisodeTagAndMoviesNeverDo() throws Exception {
        JSONObject never = item("tt1", "series", "x", "2026-11-01T10:00:00.000Z");
        assertFalse(LibraryModel.hasNew(never, recent(2, 1, "2026-12-04"), NOW));
        assertFalse(LibraryModel.hasNew(item("tt2", "movie", "x", "2026-11-01T10:00:00.000Z"), recent(2, 1, "2026-12-04"), NOW));
        assertFalse("sem a ficha ainda: sem etiqueta", LibraryModel.hasNew(started("tt1:1:8", 0), null, NOW));
    }

    @Test public void aSeriesMarkedAsSeenAfterTheEpisodeAiredIsNotNew() throws Exception {
        JSONObject it = item("tt1", "series", "x", "2026-11-01T10:00:00.000Z");
        it.getJSONObject("state").put("flaggedWatched", 1).put("timesWatched", 1).put("lastWatched", "2026-12-06T10:00:00.000Z");
        assertFalse(LibraryModel.hasNew(it, recent(2, 1, "2026-12-04"), NOW));
        assertTrue("saiu depois de a marcares como vista", LibraryModel.hasNew(it, recent(2, 2, "2026-12-07"), NOW));
    }
}
