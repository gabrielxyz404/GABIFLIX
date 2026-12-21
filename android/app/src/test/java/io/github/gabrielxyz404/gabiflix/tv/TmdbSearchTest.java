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

    @Test public void everyLanguageAsksPortugueseAndEnglish() {
        final java.util.Set<String> tags = java.util.Collections.synchronizedSet(new HashSet<String>());
        for (String lg : new String[]{"pt", "en", "es"}) {
            tags.clear();
            Conta.tmdbSearch("beast", lg, url -> { for (String t : new String[]{"pt-PT", "pt-BR", "en-US", "es-ES"}) if (url.contains(t)) tags.add(t); return metas(); });
            assertTrue(lg, tags.contains("en-US"));
            assertTrue(lg, tags.contains("en".equals(lg) ? "pt-PT" : "pt".equals(lg) ? "pt-PT" : "es-ES"));
        }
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
        assertEquals(new HashSet<String>(java.util.Arrays.asList("A Besta (2024)", "A Besta (2022)")), new HashSet<String>(names(r2).subList(0, 2)));
        assertEquals("A Besta (2022)", names(r2).get(0));   // as duas são exatas: a que o TMDB põe no topo (mais popular) vai primeiro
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

    // ---------- bateria de pares português/inglês (sem rede) ----------
    // {código, tipo, pt-PT, pt-BR, inglês, ano, consultas separadas por «;»}
    private static final String[][] PARES = {
        {"tt13223398", "movie", "A Besta", "A Fera", "Beast", "2022", "a besta;beast"},
        {"tt0068646", "movie", "O Padrinho", "O Poderoso Chefão", "The Godfather", "1972", "o padrinho;o poderoso chefão;the godfather"},
        {"tt0317248", "movie", "Cidade de Deus", "Cidade de Deus", "City of God", "2002", "cidade de deus;city of god"},
        {"tt0816692", "movie", "Interstellar", "Interestelar", "Interstellar", "2014", "interestelar;interstellar"},
        {"tt2096673", "movie", "Divertida-Mente", "Divertida Mente", "Inside Out", "2015", "divertida mente;inside out"},
        {"tt0232500", "movie", "Velocidade Furiosa", "Velozes e Furiosos", "The Fast and the Furious", "2001", "velozes e furiosos;velocidade furiosa;the fast and the furious"},
        {"tt0137523", "movie", "Clube de Combate", "Clube da Luta", "Fight Club", "1999", "clube de combate;clube da luta;fight club"},
        {"tt0245429", "movie", "A Viagem de Chihiro", "A Viagem de Chihiro", "Spirited Away", "2001", "a viagem de chihiro;spirited away"},
        {"tt0468569", "movie", "O Cavaleiro das Trevas", "Batman: O Cavaleiro das Trevas", "The Dark Knight", "2008", "o cavaleiro das trevas;the dark knight"},
        {"tt0361748", "movie", "Sacanas Sem Lei", "Bastardos Inglórios", "Inglourious Basterds", "2009", "sacanas sem lei;bastardos inglorios;inglourious basterds"},
        {"tt0133093", "movie", "Matrix", "Matrix", "The Matrix", "1999", "matrix;the matrix"},
        {"tt0944947", "series", "A Guerra dos Tronos", "Game of Thrones", "Game of Thrones", "2011", "a guerra dos tronos;game of thrones"},
        {"tt2560140", "series", "Ataque dos Titãs", "Ataque dos Titãs", "Attack on Titan", "2013", "ataque dos titas;attack on titan"},
        {"tt2861424", "series", "Rick e Morty", "Rick e Morty", "Rick and Morty", "2013", "rick e morty;rick and morty"},
        {"tt0386676", "series", "O Escritório", "The Office", "The Office", "2005", "o escritorio;the office"},
    };

    private static String norm(String s) { return LocalSearch.normalize(s); }

    /** o TMDB de mentira: casa o termo com qualquer dos nomes (pt-PT, pt-BR, inglês) e mostra o nome na língua pedida; em português o sósia vem antes do alvo, em inglês o alvo primeiro */
    private static Conta.Fetch tmdbFake() {
        return url -> {
            String lg = url.contains("pt-PT") ? "pt-PT" : url.contains("pt-BR") ? "pt-BR" : "en-US";
            String type = url.contains("/catalog/series/") || url.contains("/meta/series/") ? "series" : "movie";
            if (url.contains("/meta/")) {
                String id = java.net.URLDecoder.decode(url.substring(url.indexOf("/meta/" + type + "/") + 7 + type.length()).replace(".json", ""), "UTF-8");
                for (int n = 0; n < PARES.length; n++) if (id.equals("tmdb:" + (1000 + n)) || id.equals("tmdb:" + (9000 + n)))
                    return "{\"meta\":{\"id\":\"" + id + "\",\"imdb_id\":\"" + (id.equals("tmdb:" + (1000 + n)) ? PARES[n][0] : "tt99" + (100000 + n)) + "\"}}";
                return "{\"meta\":{}}";
            }
            String q = norm(java.net.URLDecoder.decode(url.substring(url.indexOf("search=") + 7).replace(".json", ""), "UTF-8"));
            List<String[]> hit = new ArrayList<>();   // {alvo|sósia, n}
            for (int n = 0; n < PARES.length; n++) {
                if (!PARES[n][1].equals(type)) continue;
                if (!(norm(PARES[n][2]).contains(q) || norm(PARES[n][3]).contains(q) || norm(PARES[n][4]).contains(q))) continue;
                boolean pt = lg.startsWith("pt");
                if (pt) { hit.add(new String[]{"s", "" + n}); hit.add(new String[]{"a", "" + n}); } else { hit.add(new String[]{"a", "" + n}); hit.add(new String[]{"s", "" + n}); }
            }
            StringBuilder b = new StringBuilder("{\"metas\":[");
            for (int i = 0; i < hit.size(); i++) {
                int n = Integer.parseInt(hit.get(i)[1]); boolean alvo = hit.get(i)[0].equals("a");
                String nm = lg.equals("en-US") ? PARES[n][4] : lg.equals("pt-BR") ? PARES[n][3] : PARES[n][2];
                int y = Integer.parseInt(PARES[n][5]);
                b.append(i > 0 ? "," : "").append("{\"id\":\"tmdb:").append(alvo ? 1000 + n : 9000 + n).append("\",\"name\":\"").append(nm).append("\",\"releaseInfo\":\"").append(alvo ? y : (n % 2 == 1 ? y + 1 : y - 3)).append("\",\"poster\":\"https://x/p.jpg\"}");
            }
            return b.append("]}").toString();
        };
    }

    /** o Cinemeta de mentira: só conhece o nome inglês; os sósias vêm à frente do alvo (como os dois «Beast» de 2022) */
    private static List<JSONObject> cinemeta(String q, String type) throws Exception {
        List<JSONObject> out = new ArrayList<>(); String nq = norm(q);
        for (int pass = 0; pass < 2; pass++) for (int n = 0; n < PARES.length; n++) {
            if (!PARES[n][1].equals(type) || !norm(PARES[n][4]).contains(nq)) continue;
            boolean alvo = pass == 1; int y = Integer.parseInt(PARES[n][5]);
            out.add(m(alvo ? PARES[n][0] : "tt99" + (100000 + n), PARES[n][4], "" + (alvo ? y : (n % 2 == 1 ? y + 1 : y - 3)), "https://x/c.jpg").put("type", type).put("rr", 1.0 / (1 + out.size())));
        }
        return out;
    }

    @Test public void portugueseOrEnglishTitleGivesTheSameFilmInTheTopThree() throws Exception {
        int checked = 0;
        for (String[] p : PARES) for (String q : p[6].split(";")) {
            List<JSONObject> tm = Conta.tmdbSearch(q, "pt", tmdbFake());
            List<JSONObject> cine = new ArrayList<>(cinemeta(q, "movie")); cine.addAll(cinemeta(q, "series"));
            List<JSONObject> merged = LocalSearch.merge(LocalSearch.merge(new ArrayList<JSONObject>(), tm), cine);
            List<String> r = ids(LocalSearch.clean(merged, q, new HashSet<String>(), new HashSet<String>()));
            assertTrue("«" + q + "» -> " + p[4] + " " + p[0] + " em " + r.subList(0, Math.min(5, r.size())), r.subList(0, Math.min(3, r.size())).contains(p[0]));
            checked++;
        }
        assertTrue(checked >= 30);
    }
}
