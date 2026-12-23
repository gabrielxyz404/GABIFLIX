package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** Pesquisa por ator na TV: a mesma regra do telemóvel e do Mac, com os mesmos dados (tools/ui-propria-test/fixtures-pessoa.json, respostas reais do addon TMDB encurtadas). */
public class PesquisaPessoaTest {

    private static JSONObject fixtures() throws Exception {
        File f = new File("tools/ui-propria-test/fixtures-pessoa.json");
        for (String up = "../"; !f.exists() && up.length() < 15; up += "../") f = new File(up + "tools/ui-propria-test/fixtures-pessoa.json");
        return new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
    }

    private static List<JSONObject> raws(String... keys) throws Exception {
        JSONObject fx = fixtures();
        List<JSONObject> out = new ArrayList<>();
        for (String k : keys) {
            JSONArray a = fx.getJSONArray(k);
            for (int i = 0; i < a.length(); i++) out.add(new JSONObject(a.getJSONObject(i).toString()).put("type", k.equals("series") ? "series" : "movie"));
        }
        return out;
    }

    private static List<String> names(List<JSONObject> l) { List<String> o = new ArrayList<>(); for (JSONObject m : l) o.add(m.optString("name")); return o; }

    @Test public void fullNameBringsTheWholeFilmography() throws Exception {
        LocalSearch.Person p = LocalSearch.person(raws("movie", "series"), "pedro pascal");
        assertNotNull(p);
        assertEquals("Pedro Pascal", p.name);
        assertTrue(p.clear && p.full);
        assertTrue(names(p.items).contains("Gladiador II"));
        assertTrue("série sem o ator no elenco do resultado", names(p.items).contains("The Last of Us"));
    }

    @Test public void surnameKeepsTitlesFirstAndApart() throws Exception {
        List<JSONObject> raw = raws("pascal_titulos", "movie", "series");
        LocalSearch.Person p = LocalSearch.person(raw, "pascal");
        assertNotNull(p);
        for (JSONObject m : raw) if (m.has("imdb_id")) m.put("id", m.optString("imdb_id"));   // como a lista que a app mostra: já com o código IMDb
        LocalSearch.Split s = LocalSearch.split(p, raw, null, new HashSet<String>(), "pascal");
        for (String n : names(s.titles)) assertTrue(n, n.contains("Pascal"));
        assertTrue(names(s.with).contains("The Last of Us"));
        assertTrue(!s.personFirst);
    }

    @Test public void notAPersonNoSection() throws Exception {
        assertNull(LocalSearch.person(raws("besta"), "a besta"));
        assertNull(LocalSearch.person(raws("movie"), "gladiador"));
        assertNull(LocalSearch.person(raws("movie"), "pe"));
    }
}
