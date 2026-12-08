package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** As filas "4K", "4K (ampliado)", "1080p"... e a melhor fonte da TV com os nomes reais de tools/fontes-fixtures/res4k.json (os mesmos casos que o JS lê). */
public class SourceItemRes4kTest {
    private static JSONObject fixtures() throws Exception {
        File d = new File("").getAbsoluteFile();
        for (int i = 0; i < 6 && d != null; i++, d = d.getParentFile()) {
            File f = new File(d, "tools/fontes-fixtures/res4k.json");
            if (f.exists()) return new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        }
        throw new IllegalStateException("tools/fontes-fixtures/res4k.json não encontrado");
    }

    private static Map<String, JSONObject> streams(JSONObject fx) throws Exception {
        Map<String, JSONObject> m = new HashMap<>();
        JSONArray a = fx.getJSONArray("streams");
        for (int i = 0; i < a.length(); i++) m.put(a.getJSONObject(i).getString("id"), a.getJSONObject(i));
        return m;
    }

    private static SourceItem item(JSONObject s, int measured) throws Exception {
        Stremio.Source src = new Stremio.Source();
        src.addon = "A"; src.name = s.getString("name"); src.title = s.getString("title"); src.url = "http://x/" + s.getString("id");
        return SourceItem.parse(src).applyMeasured(measured);
    }

    private static void confere(String what, List<String> ids, Map<String, JSONObject> by, Map<String, Integer> measured, JSONArray groups, String best, JSONArray not4k) throws Exception {
        Map<SourceItem, String> idOf = new HashMap<>();
        List<SourceItem> list = new ArrayList<>();
        for (String id : ids) { SourceItem it = item(by.get(id), measured.containsKey(id) ? measured.get(id) : 0); idOf.put(it, id); list.add(it); }
        assertEquals(what + " / melhor", best, idOf.get(SourceItem.best(list)));
        int gi = 0;
        for (int rk : new int[]{4, SourceItem.G_UPSCALED, 3, 2, 0}) {
            List<SourceItem> gl = new ArrayList<>();
            for (SourceItem it : list) if (it.gRank == rk) gl.add(it);
            if (gl.isEmpty()) continue;
            Collections.sort(gl, (x, y) -> SourceItem.compareBest(y, x));
            JSONArray g = groups.getJSONArray(gi++);
            assertEquals(what + " / fila", g.getString(0), SourceItem.groupOf(rk));
            JSONArray gids = g.getJSONArray(1);
            assertEquals(what + " / " + g.getString(0), gids.length(), gl.size());
            for (int k = 0; k < gl.size(); k++) assertEquals(what + " / " + g.getString(0) + " #" + k, gids.getString(k), idOf.get(gl.get(k)));
        }
        assertEquals(what + " / nº de filas", groups.length(), gi);
        if (not4k != null) for (SourceItem it : list) {
            boolean want = false;
            for (int k = 0; k < not4k.length(); k++) if (not4k.getString(k).equals(idOf.get(it))) want = true;
            assertEquals(what + " / não é 4K: " + idOf.get(it), want, it.not4k);
            if (want) assertTrue(it.kindLine().contains("não é 4K"));
        }
    }

    @Test public void filasEMelhorComoNoJs() throws Exception {
        JSONObject fx = fixtures();
        Map<String, JSONObject> by = streams(fx);
        JSONArray o = fx.getJSONArray("order");
        for (int n = 0; n < o.length(); n++) {
            JSONObject c = o.getJSONObject(n);
            List<String> ids = new ArrayList<>();
            for (int k = 0; k < c.getJSONArray("ids").length(); k++) ids.add(c.getJSONArray("ids").getString(k));
            confere("ordem #" + n, ids, by, new HashMap<>(), c.getJSONArray("groups"), c.getString("best"), null);
        }
    }

    @Test public void fonteMedidaVoltaComoNaoE4k() throws Exception {
        JSONObject fx = fixtures();
        Map<String, JSONObject> by = streams(fx);
        JSONArray m = fx.getJSONArray("memory");
        for (int n = 0; n < m.length(); n++) {
            JSONObject c = m.getJSONObject(n);
            List<String> ids = new ArrayList<>();
            for (int k = 0; k < c.getJSONArray("ids").length(); k++) ids.add(c.getJSONArray("ids").getString(k));
            Map<String, Integer> measured = new HashMap<>();
            JSONObject mo = c.getJSONObject("measured");
            for (java.util.Iterator<String> it = mo.keys(); it.hasNext(); ) { String k = it.next(); measured.put(k, mo.getInt(k)); }
            confere("medida #" + n, ids, by, measured, c.getJSONArray("groups"), c.getString("best"), c.getJSONArray("not4k"));
        }
    }

    @Test public void umaFonteNaoMedidaNaoMuda() throws Exception {
        Map<String, JSONObject> by = streams(fixtures());
        SourceItem a = item(by.get("native-web-dl"), 0);
        assertFalse(a.not4k); assertFalse(a.upscaled); assertEquals(4, a.gRank);
        SourceItem up = item(by.get("real-steel-upscaled"), 0);
        assertTrue(up.upscaled); assertEquals(SourceItem.G_UPSCALED, up.gRank); assertEquals("4K (ampliado)", SourceItem.groupOf(up.gRank));
        SourceItem low = item(by.get("real-steel-1080"), 0);
        assertFalse(low.upscaled); assertEquals(3, low.gRank);
        assertSame(up, SourceItem.best(java.util.Arrays.asList(low, up)));                    // o 4K ampliado ainda vai antes do 1080p (a prioridade 4K primeiro)
        assertSame(a, SourceItem.best(java.util.Arrays.asList(up, a)));                       // mas o nativo vai antes do ampliado
        SourceItem measuredUp = item(by.get("real-steel-upscaled"), 1080);                    // medida: a imagem tem 1080 px
        assertTrue(measuredUp.not4k); assertEquals(3, measuredUp.gRank); assertFalse(measuredUp.upscaled);
    }
}
