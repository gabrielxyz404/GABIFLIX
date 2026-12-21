package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Os MESMOS casos que o JS (ui/js/sources.js + fontes.js, telemóvel e Mac) lê em tools/fontes-fixtures/audio.json (tools/fontes-fixtures/audio.test.js):
 * línguas do áudio (bandeiras, siglas, palavras, nome do ficheiro; sem informação, sem etiqueta), filtro «só 4K e 1080p» e a língua do áudio preferida.
 */
public class SourceAudioTest {
    @After public void limpa() { SourceItem.setAudioPref(""); }

    private static JSONObject fixtures() throws Exception {
        File d = new File("").getAbsoluteFile();
        for (int i = 0; i < 6 && d != null; i++, d = d.getParentFile()) {
            File f = new File(d, "tools/fontes-fixtures/audio.json");
            if (f.exists()) return new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        }
        throw new IllegalStateException("tools/fontes-fixtures/audio.json não encontrado");
    }

    private static List<String> list(JSONArray a) throws Exception {
        List<String> o = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) o.add(a.getString(i));
        return o;
    }

    private static Conta.Source src(JSONObject s) {
        Conta.Source c = new Conta.Source();
        c.addon = "A"; c.name = s.optString("name"); c.title = s.optString("title"); c.url = "http://x/" + s.optString("id");
        String f = s.isNull("file") ? "" : s.optString("file", "");
        if (!f.isEmpty()) c.file = f;
        c.videoSize = s.optLong("videoSize", 0);
        return c;
    }

    @Test public void linguasDoAudio() throws Exception {
        JSONArray cs = fixtures().getJSONArray("langs");
        for (int i = 0; i < cs.length(); i++) {
            JSONObject c = cs.getJSONObject(i);
            Conta.Source s = src(c);
            assertEquals(c.getString("id"), list(c.getJSONArray("expect")), SourceTags.langCodes(SourceLangs.detect(s.name, s.title, s.file)));
            assertEquals(c.getString("id") + " (SourceItem)", list(c.getJSONArray("expect")), SourceTags.langCodes(SourceItem.parse(src(c)).langs));
        }
    }

    @Test public void soQuatroKe1080() throws Exception {
        JSONArray cs = fixtures().getJSONArray("filter");
        for (int i = 0; i < cs.length(); i++) {
            JSONObject c = cs.getJSONObject(i);
            JSONArray ss = c.getJSONArray("streams");
            List<SourceItem> all = new ArrayList<>();
            List<String> ids = new ArrayList<>();
            for (int k = 0; k < ss.length(); k++) { all.add(SourceItem.parse(src(ss.getJSONObject(k)))); ids.add(ss.getJSONObject(k).getString("id")); }
            List<String> got = new ArrayList<>();
            for (SourceItem it : SourceItem.visible(all, c.getBoolean("done"))) got.add(ids.get(all.indexOf(it)));
            assertEquals(c.getString("id"), list(c.getJSONArray("expect")), got);
        }
    }

    @Test public void linguaPreferida() throws Exception {
        JSONArray cs = fixtures().getJSONArray("pref");
        for (int i = 0; i < cs.length(); i++) {
            JSONObject c = cs.getJSONObject(i);
            SourceItem.setAudioPref(c.getString("pref"));
            JSONArray ss = c.getJSONArray("streams");
            List<SourceItem> all = new ArrayList<>();
            List<String> ids = new ArrayList<>();
            for (int k = 0; k < ss.length(); k++) { all.add(SourceItem.parse(src(ss.getJSONObject(k)))); ids.add(ss.getJSONObject(k).getString("id")); }
            List<SourceItem> vis = SourceItem.visible(all, true);
            assertEquals(c.getString("id") + " / melhor", c.getString("best"), ids.get(all.indexOf(SourceItem.best(vis))));
            Collections.sort(vis, (x, y) -> SourceItem.compareBest(y, x));
            List<String> got = new ArrayList<>();
            for (SourceItem it : vis) got.add(ids.get(all.indexOf(it)));
            assertEquals(c.getString("id") + " / ordem", list(c.getJSONArray("order")), got);
        }
    }

    @Test public void tamanho() throws Exception {
        JSONArray cs = fixtures().getJSONArray("size");
        for (int i = 0; i < cs.length(); i++) {
            JSONObject c = cs.getJSONObject(i);
            assertEquals(c.getString("id"), c.getDouble("expectGb"), SourceItem.parse(src(c)).sizeGb, 0.01);
        }
    }

    @Test public void seccoes4kE1080() throws Exception {
        JSONArray cs = fixtures().getJSONArray("sections");
        for (int i = 0; i < cs.length(); i++) {
            JSONObject c = cs.getJSONObject(i);
            SourceItem.setAudioPref(c.getString("pref"));
            JSONArray ss = c.getJSONArray("streams");
            List<SourceItem> all = new ArrayList<>();
            List<String> ids = new ArrayList<>();
            for (int k = 0; k < ss.length(); k++) { all.add(SourceItem.parse(src(ss.getJSONObject(k)))); ids.add(ss.getJSONObject(k).getString("id")); }
            List<SourceItem.Section> got = SourceItem.sections(all, c.getBoolean("done"));
            JSONArray exp = c.getJSONArray("expect");
            assertEquals(c.getString("id") + " / secções", exp.length(), got.size());
            for (int k = 0; k < exp.length(); k++) {
                JSONObject e = exp.getJSONObject(k);
                assertEquals(c.getString("id"), e.getInt("rank"), got.get(k).rank);
                assertEquals(c.getString("id"), e.getInt("total"), got.get(k).total);
                List<String> g = new ArrayList<>();
                for (SourceItem it : got.get(k).items) g.add(ids.get(all.indexOf(it)));
                assertEquals(c.getString("id"), list(e.getJSONArray("ids")), g);
            }
        }
    }
}
