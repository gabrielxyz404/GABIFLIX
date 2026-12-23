package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import io.github.gabrielxyz404.gabiflix.EpisodeFlow;

/** «Marcar temporada como vista» na TV: os mesmos casos de tools/ui-propria-test/ronda_dez23.py. */
public class SeasonMarkTest {
    private static final String S = "tt0944947:", TODAY = "2026-12-23", NOW = "2026-12-23T10:00:00.000Z";

    private static JSONArray videos() throws Exception {
        JSONArray v = new JSONArray();
        for (int s = 1; s <= 2; s++) for (int e = 1; e <= 3; e++) v.put(new JSONObject().put("id", S + s + ":" + e).put("season", s).put("episode", e).put("released", "2024-01-0" + e + "T00:00:00.000Z"));
        v.put(new JSONObject().put("id", S + "2:4").put("season", 2).put("episode", 4).put("released", "2099-01-01T00:00:00.000Z"));
        return v;
    }

    private static JSONObject item() throws Exception {
        return new JSONObject().put("removed", false).put("temp", false).put("state", new JSONObject().put("video_id", S + "1:2").put("timeOffset", 600000).put("duration", 3000000)
                .put("timesWatched", 0).put("lastWatched", "2026-01-01T00:00:00.000Z").put("watched", JSONObject.NULL));
    }

    private static int seen(JSONObject it) throws Exception {
        JSONObject st = it.getJSONObject("state");
        return EpisodeFlow.watchedSet(st.isNull("watched") ? null : st.getString("watched"), Conta.episodeIds(videos())).size();
    }

    @Test public void markUndoAndUnmark() throws Exception {
        JSONArray v = videos();
        List<String> ids = Conta.episodeIds(v), s1 = SeasonMark.aired(v, 1, TODAY);
        assertEquals(3, s1.size());
        JSONObject it = item(), st = it.getJSONObject("state");
        SeasonMark.Change c = SeasonMark.apply(it, v, ids, s1, true, TODAY, NOW);
        assertEquals(3, seen(it));
        assertEquals(S + "2:1", st.getString("video_id"));
        assertEquals(1, st.getLong("timeOffset"));
        SeasonMark.undo(it, ids, c);
        assertEquals(0, seen(it));
        assertEquals(S + "1:2", st.getString("video_id"));
        assertEquals(600000, st.getLong("timeOffset"));
        SeasonMark.apply(it, v, ids, s1, true, TODAY, NOW);
        SeasonMark.apply(it, v, ids, s1, false, TODAY, NOW);
        assertEquals(0, seen(it));
    }

    @Test public void unairedStaysAndOtherSeasonPointUntouched() throws Exception {
        JSONArray v = videos();
        List<String> ids = Conta.episodeIds(v), s2 = SeasonMark.aired(v, 2, TODAY);
        assertEquals(3, s2.size());
        JSONObject it = item(), st = it.getJSONObject("state");
        SeasonMark.apply(it, v, ids, s2, true, TODAY, NOW);
        assertEquals(3, seen(it));
        assertEquals(S + "1:2", st.getString("video_id"));
        assertEquals(600000, st.getLong("timeOffset"));
    }

    @Test(expected = Exception.class) public void unreadableListIsNeverOverwritten() throws Exception {
        JSONObject it = item();
        it.getJSONObject("state").put("watched", "outra:99:abc");
        List<String> l = new ArrayList<>(SeasonMark.aired(videos(), 1, TODAY));
        SeasonMark.apply(it, videos(), Conta.episodeIds(videos()), l, true, TODAY, NOW);
    }
}
