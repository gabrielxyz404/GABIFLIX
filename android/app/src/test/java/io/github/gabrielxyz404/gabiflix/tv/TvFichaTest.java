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
        assertEquals("A, B", TvFicha.cast(new JSONArray("[\"A\",\"\",\"B\",\"C\"]"), 2));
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

    @Test public void semelhantesSemOProprioTituloENemSemCapa() throws Exception {
        JSONArray a = new JSONArray("[{\"id\":\"tt1\",\"name\":\"Eu\",\"poster\":\"p\"},{\"id\":\"tt2\",\"name\":\"B\",\"poster\":\"p\"},{\"id\":\"tt3\",\"name\":\"SemCapa\"},{\"id\":\"tt4\",\"name\":\"C\",\"poster\":\"p\",\"type\":\"series\"},{\"name\":\"SemId\",\"poster\":\"p\"}]");
        List<JSONObject> r = Stremio.similarFrom(a, "movie", "tt1");
        assertEquals(2, r.size());
        assertEquals("tt2", r.get(0).getString("id"));
        assertEquals("movie", r.get(0).getString("type"));      // o tipo que faltava é o do título
        assertEquals("series", r.get(1).getString("type"));
        assertTrue(Stremio.similarFrom(null, "movie", "x").isEmpty());
    }
    @Test public void semelhantesNoMaximo20() throws Exception {
        JSONArray a = new JSONArray();
        for (int i = 0; i < 40; i++) a.put(new JSONObject().put("id", "tt" + i).put("poster", "p"));
        assertEquals(20, Stremio.similarFrom(a, "movie", "nenhum").size());
    }
}
