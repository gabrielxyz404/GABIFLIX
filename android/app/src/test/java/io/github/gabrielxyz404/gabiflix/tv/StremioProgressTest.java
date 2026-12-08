package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import io.github.gabrielxyz404.gabiflix.EpisodeFlow;

/** Fim de episódio: o Continuar assistindo passa para o episódio seguinte (video_id = o próximo, 1 ms de tempo) e o terminado fica como visto. */
public class StremioProgressTest {
    private static final String NOW = "2026-11-29T20:00:00.000Z", TODAY = "2026-11-29";

    private static JSONArray eps(int seasons, int perSeason) throws Exception {
        JSONArray a = new JSONArray();
        for (int s = 1; s <= seasons; s++) for (int e = 1; e <= perSeason; e++)
            a.put(new JSONObject().put("id", "tt1:" + s + ":" + e).put("season", s).put("episode", e));
        return a;
    }

    private static JSONObject item(String videoId, long off, long dur) throws Exception {
        JSONObject st = new JSONObject().put("lastWatched", "2026-11-01T00:00:00.000Z").put("timeWatched", 0).put("timeOffset", off)
                .put("overallTimeWatched", 0).put("timesWatched", 0).put("flaggedWatched", 0).put("duration", dur)
                .put("video_id", videoId == null ? JSONObject.NULL : videoId).put("watched", JSONObject.NULL).put("noNotif", false);
        return new JSONObject().put("_id", "tt1").put("removed", false).put("temp", false).put("state", st);
    }

    private static JSONObject series() throws Exception { return new JSONObject().put("id", "tt1").put("type", "series").put("name", "Série"); }

    @Test public void endOfEpisodeAdvancesToTheNextOneAndKeepsTheSeriesInContinueWatching() throws Exception {
        JSONObject it = item("tt1:1:3", 2_400_000, 2_700_000);
        JSONArray v = eps(2, 5);
        Stremio.applyProgress(it, series(), v, "tt1:1:3", 2_700_000, 2_700_000, true, NOW, TODAY);
        JSONObject st = it.getJSONObject("state");
        assertEquals("o botão passa a oferecer E4, não E3", "tt1:1:4", st.optString("video_id"));
        assertTrue("fica no Continuar assistindo (só aparecem itens com tempo > 0)", st.optLong("timeOffset") > 0);
        assertTrue("mas conta como 'ainda não começou'", st.optLong("timeOffset") < Stremio.MIN_RESUME_MS);
        assertEquals(0, st.optLong("duration"));
        assertEquals(1, st.optInt("timesWatched"));
        java.util.List<String> ids = Stremio.episodeIds(v);
        assertTrue("E3 marcado como visto", EpisodeFlow.isWatched(st.optString("watched"), ids, "tt1:1:3"));
        assertEquals(NOW, st.optString("lastWatched"));
    }

    @Test public void lastEpisodeOfASeasonGoesToTheNextSeason() throws Exception {
        JSONObject it = item("tt1:1:5", 100, 2_700_000);
        Stremio.applyProgress(it, series(), eps(2, 5), "tt1:1:5", 2_650_000, 2_700_000, false, NOW, TODAY);   // passou de 92%: acabou
        assertEquals("tt1:2:1", it.getJSONObject("state").optString("video_id"));
    }

    @Test public void lastEpisodeOfTheSeriesLeavesContinueWatching() throws Exception {
        JSONObject it = item("tt1:2:5", 100, 2_700_000);
        Stremio.applyProgress(it, series(), eps(2, 5), "tt1:2:5", 2_700_000, 2_700_000, true, NOW, TODAY);
        JSONObject st = it.getJSONObject("state");
        assertEquals("tt1:2:5", st.optString("video_id"));
        assertEquals(0, st.optLong("timeOffset"));
    }

    @Test public void unreleasedNextEpisodeIsNotOffered() throws Exception {
        JSONArray v = eps(1, 3);
        v.getJSONObject(2).put("released", "2026-12-20T00:00:00.000Z");
        JSONObject it = item("tt1:1:2", 100, 2_700_000);
        Stremio.applyProgress(it, series(), v, "tt1:1:2", 2_700_000, 2_700_000, true, NOW, TODAY);
        assertEquals(0, it.getJSONObject("state").optLong("timeOffset"));
    }

    @Test public void midEpisodeKeepsTheEpisodeAndTheTime() throws Exception {
        JSONObject it = item("tt1:1:3", 0, 0);
        Stremio.applyProgress(it, series(), eps(1, 5), "tt1:1:3", 900_000, 2_700_000, false, NOW, TODAY);
        JSONObject st = it.getJSONObject("state");
        assertEquals("tt1:1:3", st.optString("video_id"));
        assertEquals(900_000, st.optLong("timeOffset"));
        assertEquals(2_700_000, st.optLong("duration"));
        assertEquals(900_000, st.optLong("timeWatched"));
    }

    @Test public void anotherDeviceAlreadyOnAnotherEpisodeDoesNotCountItsTimeAsOurs() throws Exception {
        // o item relido da conta está noutro episódio com muito tempo: o tempo assistido aqui conta só o que se viu aqui
        JSONObject it = item("tt1:1:5", 2_000_000, 2_700_000);
        Stremio.applyProgress(it, series(), eps(1, 5), "tt1:1:2", 600_000, 2_700_000, false, NOW, TODAY);
        assertEquals(600_000, it.getJSONObject("state").optLong("timeWatched"));
    }

    @Test public void movieFinishedIsFlaggedWatchedWithNoTime() throws Exception {
        JSONObject it = item(null, 0, 0);
        it.put("_id", "tt9");
        Stremio.applyProgress(it, new JSONObject().put("id", "tt9").put("type", "movie"), null, "tt9", 7_000_000, 7_200_000, false, NOW, TODAY);
        JSONObject st = it.getJSONObject("state");
        assertEquals(0, st.optLong("timeOffset"));
        assertEquals(1, st.optInt("flaggedWatched"));
        assertEquals("tt9", st.optString("video_id"));
        assertTrue("filme visto sai do Mais Tarde", it.optBoolean("removed"));
        assertFalse(it.optBoolean("temp"));
    }

    @Test public void finishedMovieLeavesTheWatchlistButKeepsProgressAndWatchedAndComesBackOnlyWhenReopened() throws Exception {
        JSONObject it = item(null, 0, 0);
        Stremio.applyProgress(it, movie(), null, "tt9", 109 * 60_000L, 120 * 60_000L, true, NOW, TODAY);   // 2 h, genérico de 12 min
        assertTrue(it.optBoolean("removed"));
        JSONObject st = it.getJSONObject("state");
        assertEquals(1, st.optInt("flaggedWatched"));
        assertEquals(1, st.optInt("timesWatched"));
        assertEquals(109 * 60_000L, st.optLong("timeWatched"));
        // a pessoa volta a abrir e para a meio: fica só no Continuar a ver (temp), sem voltar ao Mais Tarde
        Stremio.applyProgress(it, movie(), null, "tt9", 20 * 60_000L, 120 * 60_000L, false, NOW, TODAY);
        assertTrue(it.optBoolean("removed"));
        assertTrue(it.optBoolean("temp"));
        assertEquals(20 * 60_000L, st.optLong("timeOffset"));
    }

    @Test public void movieStoppedInTheMiddleStaysInTheWatchlist() throws Exception {
        JSONObject it = item(null, 0, 0);
        Stremio.applyProgress(it, movie(), null, "tt9", 30 * 60_000L, 120 * 60_000L, false, NOW, TODAY);
        assertFalse(it.optBoolean("removed"));
    }

    @Test public void seriesStaysInTheWatchlistUntilTheLastEpisodeEnds() throws Exception {
        JSONObject it = item("tt1:2:4", 100, 2_700_000);
        Stremio.applyProgress(it, series(), eps(2, 5), "tt1:2:4", 2_700_000, 2_700_000, true, NOW, TODAY);
        assertFalse(it.optBoolean("removed"));
        JSONObject last = item("tt1:2:5", 100, 2_700_000);
        Stremio.applyProgress(last, series(), eps(2, 5), "tt1:2:5", 2_700_000, 2_700_000, true, NOW, TODAY);
        assertTrue(last.optBoolean("removed"));
    }

    @Test public void existingWatchedListIsKept() throws Exception {
        JSONArray v = eps(1, 5);
        java.util.List<String> ids = Stremio.episodeIds(v);
        JSONObject it = item("tt1:1:3", 100, 2_700_000);
        it.getJSONObject("state").put("watched", EpisodeFlow.markWatched(null, ids, "tt1:1:1"));
        Stremio.applyProgress(it, series(), v, "tt1:1:3", 2_700_000, 2_700_000, true, NOW, TODAY);
        String w = it.getJSONObject("state").optString("watched");
        assertTrue(EpisodeFlow.isWatched(w, ids, "tt1:1:1") && EpisodeFlow.isWatched(w, ids, "tt1:1:3"));
        assertEquals(false, EpisodeFlow.isWatched(w, ids, "tt1:1:2"));
    }

    // ---------- «Continuar a ver» como na Netflix ----------

    private static JSONObject movie() throws Exception { return new JSONObject().put("id", "tt9").put("type", "movie").put("name", "Filme"); }

    @Test public void movieClosedInsideALongCreditsRollIsWatchedWhenThePlayerSaysSo() throws Exception {
        // 2 h com 12 min de genérico: fecha aos 109 min (90,8 %); o player detetou o genérico e entrega "ended"
        JSONObject it = item(null, 0, 0);
        Stremio.applyProgress(it, movie(), null, "tt9", 109 * 60_000L, 120 * 60_000L, true, NOW, TODAY);
        JSONObject st = it.getJSONObject("state");
        assertEquals(0, st.optLong("timeOffset"));
        assertEquals(1, st.optInt("flaggedWatched"));
    }

    @Test public void movieWithLessThanEightMinutesLeftIsWatched() throws Exception {
        JSONObject it = item(null, 0, 0);
        Stremio.applyProgress(it, movie(), null, "tt9", 83 * 60_000L, 90 * 60_000L, false, NOW, TODAY);   // 90 min: faltam 7 (92,2 %)
        assertEquals(0, it.getJSONObject("state").optLong("timeOffset"));
        JSONObject it2 = item(null, 0, 0);
        Stremio.applyProgress(it2, movie(), null, "tt9", 81 * 60_000L, 90 * 60_000L, false, NOW, TODAY);   // faltam 9: ainda não
        assertEquals(81 * 60_000L, it2.getJSONObject("state").optLong("timeOffset"));
    }

    @Test public void episodeFinishedWithoutTheEpisodeListStaysFinishedAndTheListSendsItToTheNextOne() throws Exception {
        JSONObject it = item("tt1:1:1", 100, 1_320_000);
        Stremio.applyProgress(it, series(), null, "tt1:1:1", 1_320_000, 1_320_000, true, NOW, TODAY);   // sem lista (sem rede)
        JSONObject st = it.getJSONObject("state");
        assertEquals("tt1:1:1", st.optString("video_id"));
        assertTrue("continua na lista, mas como acabado", st.optLong("timeOffset") >= 1_320_000);
        io.github.gabrielxyz404.gabiflix.ContinueRules.Plan p = io.github.gabrielxyz404.gabiflix.ContinueRules.plan("series", "tt1", st, eps(1, 3), null, TODAY);
        assertEquals("tt1:1:2", p.videoId);
        assertEquals(io.github.gabrielxyz404.gabiflix.ContinueRules.Kind.NEXT, p.kind);
    }

    @Test public void cardsShowTheEpisodeAndTheBarOnlyWhenInTheMiddle() throws Exception {
        Stremio.fakeEpisodes("tt1", eps(1, 3));
        JSONObject mid = item("tt1:1:2", 900_000, 1_800_000).put("type", "series").put("name", "Série");
        io.github.gabrielxyz404.gabiflix.ContinueRules.Card a = Stremio.card(mid);
        assertEquals("T1 E2", a.line2);
        assertEquals(50, a.pct);
        JSONObject next = item("tt1:1:2", 1, 0).put("type", "series").put("name", "Série");
        io.github.gabrielxyz404.gabiflix.ContinueRules.Card b = Stremio.card(next);
        assertEquals("Próximo episódio", b.badge);
        assertEquals(-1, b.pct);
    }

    @Test public void theSameSourceIsPickedForTheNextEpisode() {
        Stremio.Source cur = src("Torrentio", "Torrentio [RD+] 1080p", "Serie.S01E01.1080p.WEB-DL.x265-GRP\n💾 1.4 GB", "https://x/1");
        Stremio.Source same = src("Torrentio", "Torrentio [RD+] 1080p", "Serie.S01E02.1080p.WEB-DL.x265-GRP\n💾 1.5 GB", "https://x/2");
        Stremio.Source k4 = src("Torrentio", "Torrentio [RD+] 4k", "Serie.S01E02.2160p.WEB-DL.x265-GRP\n💾 9 GB", "https://x/4");
        Stremio.Source other = src("Outro", "Outro [RD+] 1080p", "Serie.S01E02.1080p.WEB-DL.x265-GRP\n💾 1.5 GB", "https://x/5");
        assertEquals(same, Stremio.matchSame(cur, java.util.Arrays.asList(k4, other, same)));
        assertEquals(null, Stremio.matchSame(cur, java.util.Arrays.asList(k4, other)));
    }

    private static Stremio.Source src(String addon, String name, String title, String url) {
        Stremio.Source s = new Stremio.Source();
        s.addon = addon; s.name = name; s.title = title; s.url = url;
        return s;
    }

    @Test public void aSavedLinkIsFreshForTwoHoursThenTheSameSourceIsAskedAgainFromTheAddon() {
        long now = 10_000_000_000L;
        Stremio.Source s = new Stremio.Source();
        s.url = "http://x/a.mkv"; s.addon = "Torrentio"; s.name = "[RD+] Torrentio 1080p"; s.title = "Filme.2020.1080p.WEB-DL.x264-GRP\n💾 4 GB";
        s.savedAt = now - 10 * 60_000L;
        assertTrue(Stremio.fresh(s, now));
        s.savedAt = now - 3 * 3600_000L;
        assertFalse("link velho: volta a pedir a fonte ao addon", Stremio.fresh(s, now));
        s.savedAt = 0;
        assertFalse("sem data não se sabe: pede de novo", Stremio.fresh(s, now));
        assertFalse(Stremio.fresh(null, now));
        // o addon devolve a fonte com um link novo (o antigo expirou): é a mesma (addon, ficheiro, tamanho) e escolhe-se essa, não outra
        Stremio.Source other = new Stremio.Source();
        other.url = "http://x/b.mkv"; other.addon = "Torrentio"; other.name = "[RD+] Torrentio 720p"; other.title = "Filme.2020.720p.WEBRip.x264-OUTRO\n💾 1 GB";
        Stremio.Source renewed = new Stremio.Source();
        renewed.url = "http://x/NOVO-LINK.mkv"; renewed.addon = s.addon; renewed.name = s.name; renewed.title = s.title;
        java.util.List<Stremio.Source> all = new java.util.ArrayList<>();
        all.add(other); all.add(renewed);
        assertEquals("http://x/NOVO-LINK.mkv", Stremio.matchSame(s, all).url);
        // só há fontes de outra qualidade: não há fonte igual (abre a janela)
        all.remove(renewed);
        assertEquals(null, Stremio.matchSame(s, all));
    }
}
