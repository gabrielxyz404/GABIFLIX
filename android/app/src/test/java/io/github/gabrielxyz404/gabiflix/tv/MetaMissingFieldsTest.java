package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.List;
import java.util.TreeMap;

/** A ficha (Cinemeta / addon TMDB) com campos em falta não pode rebentar: temporadas sem «season», vídeos nulos, ficha local sem vídeos, etc. */
public class MetaMissingFieldsTest {

    private static JSONObject v(Integer season, Integer ep) throws Exception {
        JSONObject o = new JSONObject();
        if (season != null) o.put("season", season);
        if (ep != null) o.put("episode", ep);
        return o;
    }

    @Test public void seasonsGroupedAndSortedWithSpecialsDropped() throws Exception {
        JSONArray a = new JSONArray().put(v(2, 3)).put(v(1, 2)).put(v(1, 1)).put(v(0, 1)).put(v(2, 1));
        TreeMap<Integer, List<JSONObject>> s = TvFicha.seasonsOf(a);
        assertEquals("[1, 2]", s.keySet().toString());
        assertEquals(1, s.get(1).get(0).optInt("episode"));
        assertEquals(2, s.get(1).get(1).optInt("episode"));
        assertEquals(1, s.get(2).get(0).optInt("episode"));
    }

    @Test public void onlySpecialsKeepsThem() throws Exception {
        assertEquals("[0]", TvFicha.seasonsOf(new JSONArray().put(v(0, 1))).keySet().toString());
    }

    @Test public void videosWithoutSeasonOrEpisodeOrNullDoNotThrow() throws Exception {
        JSONArray a = new JSONArray().put(v(null, null)).put(JSONObject.NULL).put("texto").put(v(1, null));
        TreeMap<Integer, List<JSONObject>> s = TvFicha.seasonsOf(a);
        assertTrue(s.containsKey(1));
        assertEquals(0, TvFicha.seasonsOf(null).size());
        assertEquals(0, TvFicha.seasonsOf(new JSONArray()).size());
    }

    @Test public void applyLocalToleratesMissingPieces() throws Exception {
        Conta.applyLocal(null, new JSONObject());
        JSONObject m = new JSONObject().put("name", "x");
        Conta.applyLocal(m, null);
        Conta.applyLocal(m, new JSONObject());                       // sem sinopse nem vídeos
        Conta.applyLocal(m, new JSONObject().put("videos", new JSONArray().put(v(1, 1))));   // a ficha do Cinemeta sem vídeos
        assertTrue(!m.has("gfDesc"));
        JSONObject full = new JSONObject().put("videos", new JSONArray().put(JSONObject.NULL).put(v(null, null)).put(v(1, 1)));
        JSONObject loc = new JSONObject().put("description", " Sinopse ").put("videos", new JSONArray()
                .put(JSONObject.NULL).put(v(null, 1)).put(new JSONObject().put("season", 1).put("episode", 1).put("name", "Piloto")));
        Conta.applyLocal(full, loc);
        assertEquals("Sinopse", full.optString("gfDesc"));
        assertEquals("Piloto", full.optJSONArray("videos").optJSONObject(2).optString("name"));
    }

    @Test public void filmeSemTipoNemNomeLeSemErro() throws Exception {
        JSONObject m = new JSONObject();                              // ficha vazia: nada de NPE nas regras da linha de informação
        assertEquals("", TvFicha.runtime(m.optString("runtime", "")));
        assertEquals("", TvFicha.genres(m.optJSONArray("genres"), 3));
        assertTrue(TvFicha.castNames(m.optJSONArray("cast"), 3).isEmpty());
    }
}
