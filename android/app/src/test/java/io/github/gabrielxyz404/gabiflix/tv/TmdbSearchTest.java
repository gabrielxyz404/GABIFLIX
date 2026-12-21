package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Pesquisa pelo nome em português no addon TMDB (servidor de mentira, sem rede): «a besta» acha a Besta de 2022, o ano desambigua, «tmdb:» converte-se. */
public class TmdbSearchTest {

    private static String metas(String... items) {   // cada item: id|nome|ano
        StringBuilder b = new StringBuilder("{\"metas\":[");
        for (int i = 0; i < items.length; i++) {
            String[] p = items[i].split("\\|");
            b.append(i > 0 ? "," : "").append("{\"id\":\"").append(p[0]).append("\",\"name\":\"").append(p[1]).append("\",\"releaseInfo\":\"").append(p[2]).append("\",\"poster\":\"https://x/").append(i).append(".jpg\"}");
        }
        return b.append("]}").toString();
    }

    private static final Conta.Fetch FAKE = url -> {
        boolean br = url.contains("pt-BR");
        if (url.contains("/meta/")) return url.contains("tmdb%3A555") ? "{\"meta\":{\"id\":\"tmdb:555\",\"imdb_id\":\"tt0000555\"}}" : "{\"meta\":{\"id\":\"tmdb:999\"}}";
        if (url.contains("/catalog/movie/")) return br ? metas("tt13223398|A Fera|2022") : metas("tt13223398|A Besta|2022", "tmdb:555|A Besta Humana|1938");
        return metas("tmdb:999|A Besta Sem Ficha|2020");
    };

    private static List<String> ids(List<JSONObject> l) { List<String> o = new ArrayList<>(); for (JSONObject m : l) o.add(m.optString("id")); return o; }
    private static List<String> names(List<JSONObject> l) { List<String> o = new ArrayList<>(); for (JSONObject m : l) o.add(m.optString("name")); return o; }
    private static JSONObject m(String id, String name, String year, String poster) throws Exception {
        return new JSONObject().put("id", id).put("type", "movie").put("name", name).put("releaseInfo", year).put("poster", poster);
    }

    @Test public void portugueseNameFindsBeast() {
        List<JSONObject> r = Conta.tmdbSearch("a besta", "pt", FAKE);
        // 1.ª língua (pt-PT) primeiro; o título brasileiro do mesmo código não repete; «tmdb:555» virou tt0000555; sem ficha IMDb fica de fora
        assertEquals(java.util.Arrays.asList("tt13223398", "tt0000555"), ids(r));
        assertEquals("A Besta", r.get(0).optString("name"));
        assertEquals("movie", r.get(0).optString("type"));
    }

    @Test public void englishAsksNothing() {
        final AtomicInteger calls = new AtomicInteger();
        assertTrue(Conta.tmdbSearch("beast", "en", url -> { calls.incrementAndGet(); return metas(); }).isEmpty());
        assertEquals(0, calls.get());
    }

    @Test public void failureGivesEmptyList() {
        assertTrue(Conta.tmdbSearch("a besta", "pt", url -> { throw new java.io.IOException("HTTP 500"); }).isEmpty());
    }

    @Test public void yearSplit() {
        assertEquals("a besta", LocalSearch.splitYear("a besta 2022")[0]);
        assertEquals("2022", LocalSearch.splitYear("a besta 2022")[1]);
        assertEquals("a besta", LocalSearch.splitYear("2022 a besta")[0]);
        assertEquals("", LocalSearch.splitYear("2012")[1]);
        assertEquals("a besta", LocalSearch.splitYear("a besta")[0]);
    }

    @Test public void yearPutsTheRightOneFirstAndNamesAreTold() throws Exception {
        List<JSONObject> merged = LocalSearch.merge(LocalSearch.merge(
                java.util.Arrays.asList(m("tt14407336", "A Besta", "2024", "https://x/a.jpg"), m("tt15006566", "As Bestas", "2022", "https://x/b.jpg")),
                Conta.tmdbSearch("a besta", "pt", FAKE)), null);
        List<JSONObject> r = LocalSearch.clean(merged, "a besta 2022", new HashSet<String>(), new HashSet<String>());
        assertEquals("tt13223398", r.get(0).optString("id"));
        assertEquals("A Besta (2022)", r.get(0).optString("name"));
        assertEquals("A Besta", r.get(0).optString("nameBase"));
        assertTrue(names(r).contains("A Besta (2024)"));
        assertTrue(names(r).contains("As Bestas"));
        // sem ano no termo: as duas «A Besta» vêm primeiro, ainda com o ano; voltar a limpar a lista já limpa dá o mesmo
        List<JSONObject> r2 = LocalSearch.clean(merged, "a besta", new HashSet<String>(), new HashSet<String>());
        assertEquals(java.util.Arrays.asList("A Besta (2024)", "A Besta (2022)"), names(r2).subList(0, 2));
        assertEquals(names(r2), names(LocalSearch.clean(r2, "a besta", new HashSet<String>(), new HashSet<String>())));
    }

    @Test public void uniqueNameKeepsPlainName() throws Exception {
        List<JSONObject> r = LocalSearch.clean(java.util.Arrays.asList(m("tt1", "Matrix", "1999", "https://x/a.jpg")), "matrix", new HashSet<String>(), new HashSet<String>());
        assertEquals("Matrix", r.get(0).optString("name"));
        assertTrue(!r.get(0).has("nameBase"));
    }

    /** «beast»: o Cinemeta devolve dois «Beast» de 2022 (tt11301946 e tt13223398, o do Idris Elba), os dois com capa: nenhum pode desaparecer, em qualquer ordem */
    @Test public void twoDifferentTitlesWithSameNameAndYearBothStay() throws Exception {
        for (boolean swap : new boolean[]{false, true}) {
            JSONObject a = m("tt13223398", "Beast", "2022", "https://x/a.jpg"), b = m("tt11301946", "Beast", "2022", "https://x/b.jpg");
            List<JSONObject> in = swap ? java.util.Arrays.asList(b, a, m("tt7708226", "Beast", "2026", "https://x/c.jpg")) : java.util.Arrays.asList(a, b, m("tt7708226", "Beast", "2026", "https://x/c.jpg"));
            List<String> r = ids(LocalSearch.clean(in, "beast", new HashSet<String>(), new HashSet<String>()));
            assertTrue(r.contains("tt13223398") && r.contains("tt11301946") && r.contains("tt7708226"));
        }
        // o mesmo título repetido, um sem capa: fica o que tem capa
        List<String> r = ids(LocalSearch.clean(java.util.Arrays.asList(m("tt1", "Beast", "2022", ""), m("tt2", "Beast", "2022", "https://x/b.jpg")), "beast", new HashSet<String>(), new HashSet<String>()));
        assertEquals(java.util.Arrays.asList("tt2"), r);
    }

    /** «beast»: o TMDB (pt) chama «A Besta» ao filme que o Cinemeta chama «Beast»: pesquisar «beast» tem de o pôr entre os nomes iguais, e «a besta» também */
    @Test public void sameCodeUnderTwoNamesMatchesEither() throws Exception {
        List<JSONObject> tmdb = java.util.Arrays.asList(m("tt13223398", "A Besta", "2022", "https://x/t.jpg"));
        List<JSONObject> cine = java.util.Arrays.asList(m("tt7526136", "Heart of the Beast", "2026", "https://x/h.jpg"), m("tt13223398", "Beast", "2022", "https://x/c.jpg"), m("tt7708226", "Beast", "2026", "https://x/d.jpg"));
        List<JSONObject> merged = LocalSearch.merge(LocalSearch.merge(new ArrayList<JSONObject>(), tmdb), cine);
        assertEquals(3, merged.size());
        assertEquals("A Besta", merged.get(0).optString("name"));
        List<String> r = ids(LocalSearch.clean(merged, "beast", new HashSet<String>(), new HashSet<String>()));
        assertEquals("tt13223398", r.get(0));
        assertEquals("tt7708226", r.get(1));
        assertEquals("tt13223398", ids(LocalSearch.clean(merged, "a besta", new HashSet<String>(), new HashSet<String>())).get(0));
    }
}
