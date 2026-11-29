package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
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
}
