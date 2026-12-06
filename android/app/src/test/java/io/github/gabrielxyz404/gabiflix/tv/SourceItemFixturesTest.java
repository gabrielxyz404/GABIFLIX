package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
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

/**
 * Os MESMOS casos que o JS (ui/js/fontes.js, janela de fontes do telemóvel e do Mac) lê em tools/fontes-fixtures/fixtures.json:
 * se esta classe e tools/fontes-fixtures/fontes.test.js passam, a TV e as outras apps interpretam, agrupam e escolhem a melhor fonte da mesma forma.
 * (O ficheiro é gerado a partir de SourceItem.java por tools/fontes-fixtures/gerar.py.)
 */
public class SourceItemFixturesTest {
    private static JSONObject fixtures() throws Exception {
        File d = new File("").getAbsoluteFile();
        for (int i = 0; i < 6 && d != null; i++, d = d.getParentFile()) {
            File f = new File(d, "tools/fontes-fixtures/fixtures.json");
            if (f.exists()) return new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        }
        throw new IllegalStateException("tools/fontes-fixtures/fixtures.json não encontrado");
    }

    private static SourceItem parse(JSONObject s) throws Exception {
        Stremio.Source src = new Stremio.Source();
        src.addon = "A"; src.name = s.getString("name"); src.title = s.getString("title"); src.url = "http://x/" + s.getString("id");
        return SourceItem.parse(src);
    }

    @Test public void fontesInterpretadasComoNoJs() throws Exception {
        JSONArray a = fixtures().getJSONArray("streams");
        assertTrue(a.length() > 20);
        for (int n = 0; n < a.length(); n++) {
            JSONObject s = a.getJSONObject(n), e = s.getJSONObject("expect");
            String id = s.getString("id");
            SourceItem i = parse(s);
            assertEquals(id, e.getString("service"), i.service);
            assertEquals(id, e.getBoolean("cached"), i.cached);
            assertEquals(id, e.getString("quality"), i.quality);
            assertEquals(id, e.getInt("qRank"), i.qRank);
            assertEquals(id, e.getDouble("sizeGb"), i.sizeGb, 1e-9);
            assertEquals(id, e.getBoolean("pt"), i.pt);
            assertEquals(id, e.getString("hdrFmt"), i.hdrFmt);
            assertEquals(id, e.getString("audio"), i.audio);
            assertEquals(id, e.getBoolean("subsPt"), i.subsPt);
            assertEquals(id, e.getString("type"), i.type);
            assertEquals(id, e.getString("kindLine"), i.kindLine());
            assertEquals(id, e.getString("metaLine"), i.metaLine());
            assertEquals(id, e.getString("stateLabel"), i.stateLabel());
            assertEquals(id, e.getInt("sizeTier"), i.sizeTier());
            assertEquals(id, e.getString("group"), SourceItem.groupOf(i.qRank));
        }
    }

    @Test public void melhorEGruposComoNoJs() throws Exception {
        JSONObject fx = fixtures();
        Map<String, SourceItem> by = new HashMap<>();
        JSONArray a = fx.getJSONArray("streams");
        for (int n = 0; n < a.length(); n++) by.put(a.getJSONObject(n).getString("id"), parse(a.getJSONObject(n)));
        JSONArray bl = fx.getJSONArray("best");
        for (int n = 0; n < bl.length(); n++) {
            JSONObject b = bl.getJSONObject(n);
            List<SourceItem> list = new ArrayList<>();
            JSONArray ids = b.getJSONArray("ids");
            for (int k = 0; k < ids.length(); k++) list.add(by.get(ids.getString(k)));
            SourceItem best = SourceItem.best(list);
            if (b.isNull("best")) assertNull(best); else assertSame(by.get(b.getString("best")), best);
            JSONArray gs = b.getJSONArray("groups");
            int gi = 0;
            for (int rk : new int[]{4, 3, 2, 0}) {
                List<SourceItem> gl = new ArrayList<>();
                for (SourceItem it : list) if (SourceItem.groupRank(it.qRank) == rk) gl.add(it);
                if (gl.isEmpty()) continue;
                Collections.sort(gl, (x, y) -> SourceItem.compareBest(y, x));
                JSONObject g = gs.getJSONObject(gi++);
                assertEquals(g.getString("label"), SourceItem.groupOf(rk));
                JSONArray gids = g.getJSONArray("ids");
                assertEquals(gids.length(), gl.size());
                for (int k = 0; k < gl.size(); k++) assertSame(by.get(gids.getString(k)), gl.get(k));
            }
            assertEquals(gs.length(), gi);
        }
    }

    @Test public void tamanhosComoNoJs() throws Exception {
        JSONArray z = fixtures().getJSONArray("sizeLabel");
        for (int n = 0; n < z.length(); n++) assertEquals(String.valueOf(z.getJSONArray(n).getDouble(0)), z.getJSONArray(n).getString(1), SourceItem.sizeLabel(z.getJSONArray(n).getDouble(0)));
    }
}
