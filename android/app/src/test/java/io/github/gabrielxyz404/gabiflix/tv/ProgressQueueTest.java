package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class ProgressQueueTest {
    private static final long NOW = 1_800_000_000_000L;
    private static JSONObject o(String vid, String profile, long at) throws Exception {
        return ProgressQueue.item(vid, 600_000, 2_400_000, false, at, 0).put("meta", new JSONObject().put("id", "tt1")).put("profile", profile);
    }

    @Test public void semRedeFicaTudoPelaMesmaOrdem() throws Exception {
        JSONArray l = new JSONArray().put(o("a", "p", NOW - 3)).put(o("b", "p", NOW - 2)).put(o("c", "p", NOW - 1));
        List<String> got = new ArrayList<>();
        JSONArray left = ProgressQueue.drain(l, "p", NOW, (m, v, t, len, e, at, cr) -> { if (v.equals("b")) throw new java.io.IOException("sem rede"); got.add(v); });
        assertEquals("[a]", got.toString());
        assertEquals(2, left.length());
        assertEquals("b", left.getJSONObject(0).getString("videoId"));
        assertEquals(NOW - 2, left.getJSONObject(0).getLong("at"));
        got.clear();
        assertEquals(0, ProgressQueue.drain(left, "p", NOW, (m, v, t, len, e, at, cr) -> got.add(v)).length());
        assertEquals("[b, c]", got.toString());
    }

    @Test public void outroPerfilEspera_eOMuitoAntigoSai() throws Exception {
        JSONArray l = new JSONArray().put(o("velho", "p", NOW - ProgressQueue.MAX_AGE_MS - 1)).put(o("dela", "q", NOW - 2)).put(o("meu", "p", NOW - 1));
        List<String> got = new ArrayList<>();
        JSONArray left = ProgressQueue.drain(l, "p", NOW, (m, v, t, len, e, at, cr) -> got.add(v));
        assertEquals("[meu]", got.toString());
        assertEquals(1, left.length());
        assertEquals("dela", left.getJSONObject(0).getString("videoId"));
    }

    @Test public void vistoDepoisNoutroAparelho() throws Exception {
        JSONObject st = new JSONObject().put("lastWatched", Conta.isoOf(NOW)).put("video_id", "tt1");
        assertTrue(Conta.seenLater(new JSONObject().put("state", st), Conta.isoOf(NOW - 1000)));
        assertFalse(Conta.seenLater(new JSONObject().put("state", st), Conta.isoOf(NOW)));
        st.put("video_id", JSONObject.NULL);   // só na lista, nunca visto
        assertFalse(Conta.seenLater(new JSONObject().put("state", st), Conta.isoOf(NOW - 1000)));
    }
}
