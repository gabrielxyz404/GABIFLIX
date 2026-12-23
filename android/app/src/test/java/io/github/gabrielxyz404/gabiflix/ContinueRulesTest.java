package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;

/** As regras do «Continuar a ver»: os mesmos casos que o JavaScript (tools/continuar-netflix-test/casos.json), mais o genérico final. */
public class ContinueRulesTest {
    private static JSONObject casos() throws Exception {
        File f = new File("../../tools/continuar-netflix-test/casos.json");
        if (!f.exists()) f = new File("tools/continuar-netflix-test/casos.json");
        assertTrue("casos.json: " + f.getAbsolutePath(), f.exists());
        return new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
    }

    private static JSONArray videos(JSONArray spec, String sid) throws Exception {
        if (spec == null) return null;
        JSONArray out = new JSONArray();
        for (int i = 0; i < spec.length(); i++) {
            String[] a = spec.getString(i).split(":");
            String[] b = a[1].split("@");
            out.put(new JSONObject().put("id", sid + ":" + a[0] + ":" + b[0]).put("season", Integer.parseInt(a[0])).put("episode", Integer.parseInt(b[0]))
                    .put("released", (b.length > 1 ? b[1] : "2020-01-01") + "T00:00:00.000Z").put("name", "Episódio " + b[0]));
        }
        return out;
    }

    private static Set<String> watched(JSONArray spec, String sid) throws Exception {
        if (spec == null) return null;
        Set<String> s = new HashSet<>();
        for (int i = 0; i < spec.length(); i++) { String[] a = spec.getString(i).split(":"); s.add(sid + ":" + a[0] + ":" + a[1]); }
        return s;
    }

    @Test public void finishedRule() throws Exception {
        JSONArray l = casos().getJSONArray("acabado");
        for (int i = 0; i < l.length(); i++) {
            JSONObject c = l.getJSONObject(i);
            assertEquals(c.getString("nome"), c.getBoolean("esperado"), ContinueRules.isFinished(c.getLong("off"), c.getLong("dur"), c.getBoolean("filme")));
        }
    }

    @Test public void savedStateWithCredits() throws Exception {
        JSONArray l = casos().getJSONArray("guardado");
        for (int i = 0; i < l.length(); i++) {
            JSONObject c = l.getJSONObject(i);
            assertEquals(c.getString("nome"), c.getBoolean("esperado"), ContinueRules.isDone(c.getJSONObject("estado"), c.getBoolean("filme")));
        }
    }

    @Test public void plans() throws Exception {
        JSONObject all = casos();
        String sid = all.getString("seriesId");
        JSONArray l = all.getJSONArray("planos");
        for (int i = 0; i < l.length(); i++) {
            JSONObject c = l.getJSONObject(i);
            boolean movie = "movie".equals(c.getString("tipo"));
            ContinueRules.Plan p = ContinueRules.plan(movie ? "movie" : "series", movie ? "tt9" : sid, c.getJSONObject("estado"), videos(c.optJSONArray("videos"), sid),
                    watched(c.optJSONArray("vistos"), sid), c.getString("hoje"));
            JSONObject e = c.getJSONObject("esperado");
            String n = c.getString("nome");
            assertEquals(n, e.getString("tipo"), p.kind.name());
            assertEquals(n, e.isNull("video") ? null : e.getString("video"), p.videoId);
            assertEquals(n, e.getLong("inicio"), p.startMs);
            assertEquals(n, e.isNull("de") ? null : e.getString("de"), p.advancedFrom);
        }
    }

    @Test public void cards() throws Exception {
        JSONObject all = casos();
        String sid = all.getString("seriesId");
        JSONArray l = all.getJSONArray("cartoes");
        for (int i = 0; i < l.length(); i++) {
            JSONObject c = l.getJSONObject(i);
            boolean movie = "movie".equals(c.getString("tipo"));
            JSONArray v = videos(c.optJSONArray("videos"), sid);
            String type = movie ? "movie" : "series";
            ContinueRules.Plan p = ContinueRules.plan(type, movie ? "tt9" : sid, c.getJSONObject("estado"), v, null, c.getString("hoje"));
            ContinueRules.Card k = ContinueRules.card(type, c.getJSONObject("estado"), p, v);
            JSONObject e = c.getJSONObject("esperado");
            String n = c.getString("nome");
            assertEquals(n, e.getString("linha2"), k.line2);
            assertEquals(n, e.getString("selo"), k.badge);
            assertEquals(n, e.getInt("pct"), k.pct);
            assertEquals(n, e.getInt("faltam"), k.leftMin);
        }
    }

    // ---------- o genérico final detetado conta como acabado, mesmo antes dos 92 % ----------

    @Test public void creditsChapterOfALongMovieCountsAsFinished() {
        long len = 120 * 60_000L;   // 2 h com 12 min de genérico (Marvel)
        EpisodeFlow.CreditsAt c = EpisodeFlow.creditsStart(len, new String[]{"Início", "Fim", "Credits"}, new long[]{0, 100 * 60_000L, 108 * 60_000L}, 0);
        assertNotNull(c);
        assertEquals(108 * 60_000L, c.ms);
        assertFalse("ainda no filme", EpisodeFlow.creditsReached(107 * 60_000L, len, c));
        assertTrue("a fechar já no genérico, aos 109 min (90,8 %)", EpisodeFlow.creditsReached(109 * 60_000L, len, c));
        assertFalse("os números sozinhos não chegavam", ContinueRules.isFinished(109 * 60_000L, len, true));
    }

    @Test public void creditsNeverCountForVeryShortVideos() {
        long len = 3 * 60_000L;
        EpisodeFlow.CreditsAt c = EpisodeFlow.creditsStart(len, null, null, 0);
        assertFalse(EpisodeFlow.creditsReached(len - 10_000, len, c));
    }

    @Test public void watchedSetReadsWhatMarkWatchedWrote() throws Exception {
        java.util.List<String> ids = java.util.Arrays.asList("tt1:1:1", "tt1:1:2", "tt1:1:3");
        String w = EpisodeFlow.markWatched(null, ids, "tt1:1:2");
        Set<String> s = EpisodeFlow.watchedSet(w, ids);
        assertTrue(s.contains("tt1:1:2"));
        assertFalse(s.contains("tt1:1:1"));
        assertTrue(EpisodeFlow.watchedSet(null, ids).isEmpty());
        assertTrue(EpisodeFlow.watchedSet("lixo", ids).isEmpty());
    }
}
