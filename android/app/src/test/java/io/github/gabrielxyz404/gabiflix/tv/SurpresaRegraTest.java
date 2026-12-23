package io.github.gabrielxyz404.gabiflix.tv;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

/** A regra da «Surpresa»: os mesmos casos que o JavaScript (tools/surpresa-test/casos.json). */
public class SurpresaRegraTest {
    private static JSONObject casos() throws Exception {
        File f = new File("tools/surpresa-test/casos.json");
        for (File d = new File("").getAbsoluteFile(); d != null && !f.isFile(); d = d.getParentFile()) f = new File(d, "tools/surpresa-test/casos.json");
        return new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
    }

    @Test public void mesmosCasosQueAWeb() throws Exception {
        JSONArray l = casos().getJSONArray("casos");
        for (int i = 0; i < l.length(); i++) {
            JSONObject c = l.getJSONObject(i), r = SurpresaRegra.pick(c.getJSONObject("q"));
            String nome = c.getString("nome");
            if (c.isNull("espera")) { assertNull(nome, r); continue; }
            assertNotNull(nome, r);
            JSONObject e = c.getJSONObject("espera");
            for (String k : new String[]{"id", "from", "seen", "later"}) assertEquals(nome + " / " + k, String.valueOf(e.opt(k)), String.valueOf(r.opt(k)));
        }
    }

    @Test public void jaVisto() throws Exception {
        JSONArray l = casos().getJSONArray("vistos");
        for (int i = 0; i < l.length(); i++) {
            JSONArray c = l.getJSONArray(i);
            assertEquals(c.toString(), c.getBoolean(1), SurpresaRegra.seen(c.getJSONObject(0)));
        }
    }
}
