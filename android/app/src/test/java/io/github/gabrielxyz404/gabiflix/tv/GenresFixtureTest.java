package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** O filtro por género da TV: os nomes são os do gerador e do site (tools/filtro-genero-test/generos.json) e filtrar, contar e ordenar fazem o que o site faz. */
public class GenresFixtureTest {
    private static JSONObject fixtures() throws Exception {
        File d = new File("").getAbsoluteFile();
        for (int i = 0; i < 6 && d != null; i++, d = d.getParentFile()) {
            File f = new File(d, "tools/filtro-genero-test/generos.json");
            if (f.exists()) return new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        }
        throw new IllegalStateException("tools/filtro-genero-test/generos.json não encontrado");
    }

    private static JSONObject m(String id, Integer... g) throws Exception {
        JSONObject o = new JSONObject().put("id", id).put("name", id);
        if (g.length > 0) o.put("g", new JSONArray(Arrays.asList(g)));
        return o;
    }

    @Test public void osNomesSaoOsDoGeradorEDoSite() throws Exception {
        JSONArray n = fixtures().getJSONArray("nomes");
        assertEquals(n.length(), TvGenres.NAMES.length);
        for (int i = 0; i < n.length(); i++) assertEquals(n.getString(i), TvGenres.NAMES[i]);
    }

    @Test public void contaFiltraEOrdena() throws Exception {
        List<JSONObject> l = new ArrayList<>();
        l.add(m("a", 2, 5)); l.add(m("b", 2)); l.add(m("c")); l.add(m("d", 5, 14)); l.add(m("e", 99));   // 99: número que esta versão não conhece
        int[] c = TvGenres.counts(l);
        assertEquals(2, c[2]); assertEquals(2, c[5]); assertEquals(1, c[14]); assertEquals(0, c[0]);
        assertEquals(2, TvGenres.filter(l, 2).size());
        assertEquals("d", TvGenres.filter(l, 14).get(0).getString("id"));
        assertEquals(0, TvGenres.filter(l, 3).size());
        // só os que existem, por ordem alfabética: Comédia (2), Desporto (14), Drama (5)
        assertEquals(Arrays.asList(2, 14, 5), TvGenres.present(c));
    }

    @Test public void semGenerosNosDadosNaoHaNada() throws Exception {
        List<JSONObject> l = new ArrayList<>();
        l.add(m("a")); l.add(m("b"));
        assertTrue(TvGenres.present(TvGenres.counts(l)).isEmpty());
    }
}
