package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;

import org.junit.Test;

/** Vários addons de legendas (flag desligada): junção, deduplicação, máximo de 5 PT no total, PT-PT antes de PT-BR e origem de cada legenda. Sem rede. */
public class SubtitleAddonsTest {
    private static byte[] json(String... items) {
        return ("{\"subtitles\":[" + String.join(",", items) + "]}").getBytes(StandardCharsets.UTF_8);
    }

    private static String sub(String url, String lang, String m, String rel) {
        return "{\"url\":\"" + url + "\",\"lang\":\"" + lang + "\",\"m\":\"" + m + "\",\"subtitleFileName\":\"" + rel + "\"}";
    }

    @Test public void flagDesligadaPorOmissao() {
        assertFalse(SubtitleAddons.ENABLED);
        assertFalse(SubtitleAddons.enabled());
        assertEquals(Arrays.asList("os_v3", "tugasubs", "os_pro"), Arrays.asList(SubtitleAddons.included().get(0).id, SubtitleAddons.included().get(1).id, SubtitleAddons.included().get(2).id));
    }

    @Test public void deduplicaPeloEnderecoESemParametros() {
        SubtitleSync.SearchResult a = SubtitleSync.parse(json(sub("https://dl.example/a/1.srt?x=1", "por", "i", "Film.1950.DVDRip.srt")), "Film.1950.DVDRip.mkv");
        SubtitleSync.SearchResult b = SubtitleSync.parse(json(sub("https://dl.example/a/1.srt?x=2", "por", "i", "Film.1950.DVDRip.srt"), sub("https://pro.example/b/2.srt", "pob", "i", "Film.1950.BluRay.srt")), "Film.1950.DVDRip.mkv");
        SubtitleSync.SearchResult m = SubtitleAddons.merge(Arrays.asList(a, b), Arrays.asList("os_v3", "os_pro"), "Film.1950.DVDRip.mkv");
        assertEquals(2, m.pt.size());
        assertEquals("os_v3", m.pt.get(0).origin);
        assertEquals("os_pro", m.pt.get(1).origin);
    }

    @Test public void maximoDeCincoPtNoTotalComPtPtPrimeiroEmEmpate() {
        ArrayList<String> v3 = new ArrayList<>(), pro = new ArrayList<>();
        for (int i = 0; i < 4; i++) v3.add(sub("https://v3/" + i + ".srt", "pob", "i", "BR.release." + i + ".srt"));
        for (int i = 0; i < 4; i++) pro.add(sub("https://pro/" + i + ".srt", i == 3 ? "por" : "pob", "i", "Outra.release." + i + ".srt"));
        SubtitleSync.SearchResult a = SubtitleSync.parse(json(v3.toArray(new String[0])), null);
        SubtitleSync.SearchResult b = SubtitleSync.parse(json(pro.toArray(new String[0])), null);
        SubtitleSync.SearchResult m = SubtitleAddons.merge(Arrays.asList(a, b), Arrays.asList("os_v3", "os_pro"), null);
        assertEquals(SubtitlePre.MAX_PT, m.pt.size());
        assertEquals("a PT-PT do 2.º addon entra à frente das PT-BR em empate", "https://pro/3.srt", m.pt.get(0).url);
    }

    @Test public void aDoHashDeQualquerAddonVemPrimeiro() {
        SubtitleSync.SearchResult a = SubtitleSync.parse(json(sub("https://v3/1.srt", "por", "i", "x.release.1.srt")), null);
        SubtitleSync.SearchResult b = SubtitleSync.parse(json(sub("https://pro/9.srt", "pob", "h", "y.release.9.srt")), null);
        SubtitleSync.SearchResult m = SubtitleAddons.merge(Arrays.asList(a, b), Arrays.asList("os_v3", "os_pro"), null);
        assertTrue(m.pt.get(0).hashMatch);
        assertEquals("os_pro", m.pt.get(0).origin);
    }

    @Test public void umAddonSemRespostaNaoEstragaOOutro() {
        SubtitleSync.SearchResult a = SubtitleSync.parse(json(sub("https://v3/1.srt", "por", "i", "x.release.1.srt")), null);
        SubtitleSync.SearchResult vazio = new SubtitleSync.SearchResult();
        SubtitleSync.SearchResult m = SubtitleAddons.merge(Arrays.asList(a, vazio), Arrays.asList("os_v3", "os_pro"), null);
        assertTrue(m.ok);
        assertEquals(1, m.pt.size());
    }

    @Test public void comAFlagDesligadaUmEnderecoDeTesteNuncaVaiAosOutros() {
        SubtitleAddons.testOverride = Boolean.TRUE;
        try {
            // endereço de teste (addon falso): ignora a lista incluída e fala só com ele (aqui inalcançável: resultado vazio, sem nota)
            SubtitleSync.SearchResult r = SubtitleAddons.search("http://127.0.0.1:9", "movie", "tt0000001", "", null);
            assertEquals("", r.note);
        } finally { SubtitleAddons.testOverride = null; }
    }
}
