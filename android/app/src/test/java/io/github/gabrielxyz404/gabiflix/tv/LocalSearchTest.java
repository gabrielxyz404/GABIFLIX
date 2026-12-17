package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** Pesquisa pelo nome em português nos catálogos locais (sem rede): sem acentos, por palavras, melhores primeiro. */
public class LocalSearchTest {

    private static final String INDEX = "{\"v\":1,\"t\":["
            + "[\"tt1\",\"m\",\"Homem-Aranha: Longe de Casa\",\"2019\",\"jw111\"],"
            + "[\"tt2\",\"m\",\"Aranha\",\"2000\",\"\"],"
            + "[\"tt3\",\"s\",\"Ataque dos Titãs\",\"2013\",\"jw333\"],"
            + "[\"tt4\",\"m\",\"A Aranha Vermelha\",\"2010\",\"https://x/p.jpg\"],"
            + "[\"tt5\",\"m\",\"Ação Máxima\",\"\",\"\"]"
            + "]}";

    private static List<LocalSearch.Entry> idx() throws Exception { return LocalSearch.parse(INDEX); }

    private static List<String> ids(List<JSONObject> l) { List<String> o = new ArrayList<>(); for (JSONObject m : l) o.add(m.optString("id")); return o; }

    @Test public void normalizeRemovesAccentsAndPunctuation() {
        assertEquals("ataque dos titas", LocalSearch.normalize("  Ataque dos Titãs! "));
        assertEquals("homem aranha longe de casa", LocalSearch.normalize("Homem-Aranha: Longe de Casa"));
        assertEquals("acao", LocalSearch.normalize("AÇÃO"));
    }

    @Test public void findsPortugueseTitleWithoutAccents() throws Exception {
        List<JSONObject> r = LocalSearch.search(idx(), "ataque titas", 40);
        assertEquals(1, r.size());
        assertEquals("tt3", r.get(0).optString("id"));
        assertEquals("series", r.get(0).optString("type"));
        assertEquals("https://images.justwatch.com/poster/333/s332/img", r.get(0).optString("poster"));
        assertEquals("2013", r.get(0).optString("releaseInfo"));
    }

    @Test public void exactAndPrefixComeFirst() throws Exception {
        List<String> r = ids(LocalSearch.search(idx(), "aranha", 40));
        assertEquals("tt2", r.get(0));              // nome exatamente igual
        assertTrue(r.contains("tt1") && r.contains("tt4"));
        assertEquals(3, r.size());
    }

    @Test public void usesFullPosterUrlWhenNotJustWatch() throws Exception {
        assertEquals("https://x/p.jpg", LocalSearch.search(idx(), "vermelha", 40).get(0).optString("poster"));
    }

    @Test public void tooShortOrUnknownGivesNothingAndLimitIsKept() throws Exception {
        assertTrue(LocalSearch.search(idx(), "a", 40).isEmpty());
        assertTrue(LocalSearch.search(idx(), "zzzz", 40).isEmpty());
        assertEquals(1, LocalSearch.search(idx(), "aranha", 1).size());
    }

    @Test public void mergePutsLocalFirstWithoutDuplicates() throws Exception {
        List<JSONObject> local = LocalSearch.search(idx(), "titas", 40);
        List<JSONObject> remote = new ArrayList<>();
        remote.add(new JSONObject().put("id", "tt3").put("name", "Attack on Titan"));
        remote.add(new JSONObject().put("id", "tt9").put("name", "Outro"));
        List<String> r = ids(LocalSearch.merge(local, remote));
        assertEquals(2, r.size());
        assertEquals("tt3", r.get(0));
        assertEquals("tt9", r.get(1));
    }

    @Test public void cleanHidesJunkPutsExactFirstAndFailedLast() throws Exception {
        List<JSONObject> in = new ArrayList<>();
        in.add(new JSONObject().put("id", "tt1").put("name", "Pokémon Dead").put("releaseInfo", "2001").put("poster", "x"));
        in.add(new JSONObject().put("id", "tt2").put("name", "Blind Wave: Pokémon Reaction").put("releaseInfo", "2021").put("poster", "x"));
        in.add(new JSONObject().put("id", "tt3").put("name", "Pokémon").put("releaseInfo", "1997").put("poster", "x"));
        in.add(new JSONObject().put("id", "tt4").put("name", "Pokémon Sem Nada"));
        in.add(new JSONObject().put("id", "tt5").put("name", "Pokémon Trailer Oficial").put("releaseInfo", "2022").put("poster", "x"));
        in.add(new JSONObject().put("id", "tt6").put("name", "Pokémon").put("releaseInfo", "1997"));
        java.util.Set<String> failed = new java.util.HashSet<>(); failed.add("tt1");
        List<String> r = ids(LocalSearch.clean(in, "pokemon", new java.util.HashSet<String>(), failed));
        assertEquals(java.util.Arrays.asList("tt3", "tt1"), r);
    }
}
