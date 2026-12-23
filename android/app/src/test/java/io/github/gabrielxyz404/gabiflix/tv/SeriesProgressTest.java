package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;

/** O selo de progresso das capas, sobre os mesmos casos do JavaScript (tools/continuar-netflix-test/progresso-casos.json). */
public class SeriesProgressTest {

    private static JSONObject casos() throws Exception {
        String rel = "tools/continuar-netflix-test/progresso-casos.json";
        File f = new File(rel);
        for (String up = "../"; !f.exists() && up.length() < 15; up += "../") f = new File(up + rel);
        return new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
    }

    @Test public void sharedCases() throws Exception {
        JSONObject d = casos();
        JSONArray l = d.getJSONArray("casos");
        for (int i = 0; i < l.length(); i++) {
            JSONObject c = l.getJSONObject(i);
            Set<String> seen = new HashSet<>();
            JSONArray v = c.getJSONArray("vistos");
            for (int k = 0; k < v.length(); k++) seen.add(v.getString(k));
            JSONArray e = c.getJSONArray("esperado");
            int[] p = SeriesProgress.of(d.getJSONArray("videos"), seen, c.isNull("cur") ? null : c.getString("cur"), d.getString("hoje"));
            assertArrayEquals(c.getString("nome"), new int[]{e.getInt(0), e.getInt(1), e.getInt(2)}, p);
        }
        JSONArray sem = d.getJSONArray("sem");
        for (int i = 0; i < sem.length(); i++) assertNull(SeriesProgress.of(sem.getJSONObject(i).getJSONArray("videos"), new HashSet<String>(), null, d.getString("hoje")));
    }
}
