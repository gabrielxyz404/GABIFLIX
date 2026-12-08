package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** As regras da ficha do título na TV (desenho "Faixa inferior"): duração, etiquetas das fontes, texto do botão principal. */
public class TvFichaTest {
    private static Stremio.Source src(String name, String title) {
        Stremio.Source s = new Stremio.Source();
        s.name = name; s.title = title; s.url = "http://x/v";
        return s;
    }

    @Test public void duracaoEmHorasEMinutos() {
        assertEquals("2h 49min", TvFicha.runtime("169 min"));
        assertEquals("1h 38min", TvFicha.runtime("98"));
        assertEquals("2h", TvFicha.runtime("120 min"));
        assertEquals("45 min", TvFicha.runtime("45 min"));
        assertEquals("1h 38min", TvFicha.runtime("1h 38min"));
        assertEquals("", TvFicha.runtime(""));
        assertEquals("", TvFicha.runtime(null));
        assertEquals("sem número", TvFicha.runtime("sem número"));
    }

    @Test public void generosEElenco() throws Exception {
        assertEquals("Ação, Comédia, Suspense", TvFicha.genres(new JSONArray("[\"Ação\",\"Comédia\",\"Suspense\",\"Drama\"]"), 3));
        assertEquals("", TvFicha.genres(null, 3));
        assertEquals(Arrays.asList("A", "B"), TvFicha.castNames(new JSONArray("[\"A\",\"\",\"B\",\"C\"]"), 2));
        assertEquals(Arrays.asList("A", "B"), TvFicha.castNames(new JSONArray("[\"A\",\"A\",\"B\"]"), 3));
        assertTrue(TvFicha.castNames(null, 3).isEmpty());
        assertEquals("Ação", TvFicha.firstGenre(new JSONObject("{\"genres\":[\"\",\"Ação\",\"Drama\"]}")));
        assertEquals("", TvFicha.firstGenre(new JSONObject("{}")));
    }

    @Test public void etiquetasSoVemDasFontes() {
        assertTrue(TvFicha.badges(null).isEmpty());
        assertTrue(TvFicha.badges(new ArrayList<>()).isEmpty());
        assertTrue(TvFicha.badges(Arrays.asList(src("[RD+] 1080p", "Filme.2020.1080p.WEB-DL.x264 AAC 2.0"))).isEmpty());
        assertEquals(Arrays.asList("4K", "HDR", "5.1"), TvFicha.badges(Arrays.asList(src("[RD+] 4K", "Filme.2160p.WEB-DL.HDR10.DDP5.1.x265"))));
        // espalhadas por fontes diferentes
        List<Stremio.Source> l = Arrays.asList(src("1080p", "Filme.1080p.DD+ 5.1"), src("[TB+] 2160p", "Filme.UHD"));
        assertEquals(Arrays.asList("4K", "5.1"), TvFicha.badges(l));
    }

    @Test public void quatroKDeVerdadeOuAmpliado() {
        Stremio.Source up = src("[RD+] Torrentio 4k", "Real Steel (2011) UpScaled 2160p H265 10bit HDR DDP5.1\n💾 18.4 GB");
        // só ampliado: "4K (ampliado)" e o HDR dessa fonte não conta
        assertEquals(Arrays.asList("4K (ampliado)", "5.1"), TvFicha.badges(Arrays.asList(up)));
        // com um 4K de verdade ao lado: "4K" e o HDR dele
        Stremio.Source nat = src("[RD+] Torrentio 4k", "Oppenheimer.2023.2160p.WEB-DL.HDR10.x265\n💾 18.4 GB");
        assertEquals(Arrays.asList("4K", "HDR", "5.1"), TvFicha.badges(Arrays.asList(up, nat)));
        // o leitor já mediu a segunda como 1080p: deixa de ser 4K (e o seu HDR deixa de contar)
        String k = io.github.gabrielxyz404.gabiflix.SourceRes.key("", nat.title, 0);
        assertEquals(Arrays.asList("4K (ampliado)", "5.1"), TvFicha.badges(Arrays.asList(up, nat), key -> key.equals(k) ? 1080 : 0));
        assertTrue(TvFicha.badges(Arrays.asList(nat), key -> key.equals(k) ? 1080 : 0).isEmpty());
    }

    @Test public void semFalsosPositivos() {
        assertTrue(TvFicha.badges(Arrays.asList(src("720p", "Filme.720p.HDRip.x264-GRP"))).isEmpty());          // HDRip não é HDR
        assertTrue(TvFicha.badges(Arrays.asList(src("720p", "Filme.720p.x265.1GB"))).isEmpty());                 // x265.1 não é 5.1
        assertTrue(TvFicha.badges(Arrays.asList(src("720p", "Filme 14k visitas"))).isEmpty());
    }

    @Test public void minutosQueFaltam() {
        assertEquals(37, TvFicha.remainingMin(61 * 60000L, 98 * 60000L));
        assertEquals(1, TvFicha.remainingMin(98 * 60000L - 100, 98 * 60000L));
        assertEquals(0, TvFicha.remainingMin(5000, 0));
        assertEquals(0, TvFicha.remainingMin(0, 100000));
        assertEquals(0.62f, TvFicha.fraction(62, 100), 0.001f);
        assertEquals(0f, TvFicha.fraction(10, 0), 0f);
        assertEquals(1f, TvFicha.fraction(500, 100), 0f);
    }

    @Test public void textoDoBotaoPrincipal() {
        assertEquals("Ver", TvFicha.playLabel(false, 0, null));
        assertEquals("Continuar", TvFicha.playLabel(true, 0, null));
        assertEquals("Continuar · 37 min", TvFicha.playLabel(true, 37, null));
        assertEquals("Ver · T1 E1", TvFicha.playLabel(false, 0, TvFicha.episodeTag(1, 1)));
        assertEquals("Continuar · T2 E5 · 37 min", TvFicha.playLabel(true, 37, TvFicha.episodeTag(2, 5)));
        assertEquals("Especial E3", TvFicha.episodeTag(0, 3));
        assertEquals("DISNEY+ APRESENTA", TvFicha.presents("Disney+"));
        assertEquals("", TvFicha.presents(""));
    }

    private static JSONObject cm(String id, String type, String year, String rating, String... genres) throws Exception {
        JSONObject o = new JSONObject().put("id", id).put("type", type).put("poster", "p").put("releaseInfo", year).put("imdbRating", rating);
        JSONArray g = new JSONArray(); for (String x : genres) g.put(x); o.put("genres", g);
        return o;
    }

    @Test public void semelhantesOrdenadosPorGenerosPartilhados() throws Exception {
        JSONObject src = cm("tt0", "movie", "2010", "8.0", "Action", "Sci-Fi", "Thriller");
        JSONObject all3 = cm("tt1", "movie", "2012", "7.0", "Action", "Sci-Fi", "Thriller");
        JSONObject one = cm("tt2", "movie", "2010", "9.5", "Action", "Comedy");        // popular e bem cotado, mas só 1 género em comum
        JSONObject two = cm("tt3", "movie", "2011", "7.0", "Sci-Fi", "Thriller", "Mystery");
        JSONObject noPoster = cm("tt4", "movie", "2010", "9", "Action", "Sci-Fi", "Thriller"); noPoster.remove("poster");
        JSONObject series = cm("tt5", "series", "2010", "9", "Action", "Sci-Fi", "Thriller");
        JSONObject self = cm("tt0", "movie", "2010", "8.0", "Action");
        List<String> g = Similar.genreList(src);
        JSONArray top = new JSONArray(); top.put(one); top.put(self); top.put(noPoster); top.put(series); top.put(all3); top.put(two);
        JSONArray top2 = new JSONArray(); top2.put(all3); top2.put(two);
        JSONArray top3 = new JSONArray(); top3.put(two); top3.put(all3);
        List<JSONObject> r = Similar.rank(src, g, java.util.Arrays.asList(top, top2, top3));
        assertEquals(3, r.size());
        assertEquals("tt1", r.get(0).getString("id"));   // todos os géneros, ano próximo
        assertEquals("tt3", r.get(1).getString("id"));   // 2 de 3
        assertEquals("tt2", r.get(2).getString("id"));   // 1 de 3, mesmo com nota 9.5
    }

    @Test public void semelhantesAnoEPessoasDesempatam() throws Exception {
        JSONObject src = cm("tt0", "movie", "2010", "7", "Drama").put("director", new JSONArray().put("A B")).put("cast", new JSONArray().put("X").put("Y"));
        JSONObject perto = cm("tt1", "movie", "2011", "7", "Drama");
        JSONObject longe = cm("tt2", "movie", "1950", "7", "Drama");
        JSONObject mesmoDir = cm("tt3", "movie", "1950", "7", "Drama").put("director", new JSONArray().put("a b")).put("cast", new JSONArray().put("x").put("y"));
        List<JSONObject> r = Similar.rank(src, Similar.genreList(src), java.util.Arrays.asList(new JSONArray().put(longe).put(perto).put(mesmoDir)));
        assertEquals("tt3", r.get(0).getString("id"));
        assertEquals("tt1", r.get(1).getString("id"));
        assertEquals("tt2", r.get(2).getString("id"));
    }

    @Test public void generosEmPortuguesParaMostrar() throws Exception {
        assertEquals("Ação, Ficção científica, Suspense", TvFicha.genres(new JSONArray("[\"Action\",\"Sci-Fi\",\"Thriller\"]"), 3));
        assertEquals("Ação, Comédia, Suspense", TvFicha.genres(new JSONArray("[\"Ação\",\"Comédia\",\"Suspense\"]"), 3));   // já em português: fica
        assertEquals("Coisa Rara", TvFicha.genres(new JSONArray("[\"Coisa Rara\"]"), 3));
    }
}
