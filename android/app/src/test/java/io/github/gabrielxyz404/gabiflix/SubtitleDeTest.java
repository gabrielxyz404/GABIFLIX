package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;

import org.junit.Test;

/** Legendas alemãs na resposta dos addons: as PT ficam iguais, as DE entram ordenadas (máx. 3) e os códigos alemães são todos aceites. */
public class SubtitleDeTest {
    private static byte[] json(String... items) { return ("{\"subtitles\":[" + String.join(",", items) + "]}").getBytes(StandardCharsets.UTF_8); }

    private static String sub(String url, String lang, String m, String rel) {
        return "{\"id\":\"" + url.hashCode() + "\",\"url\":\"" + url + "\",\"lang\":\"" + lang + "\",\"m\":\"" + m + "\",\"subtitleFileName\":\"" + rel + "\"}";
    }

    private static ArrayList<String> urls(java.util.List<SubtitleSync.Found> l) { ArrayList<String> o = new ArrayList<>(); for (SubtitleSync.Found f : l) o.add(f.url); return o; }

    @Test public void codigosAlemaesTodosAceites() {
        for (String c : new String[]{"ger", "deu", "de", "de-de", "de-at", "de-ch", "GER", "De-AT"}) assertTrue(c, SubtitleSync.isDeLang(c));
        for (String c : new String[]{"por", "eng", "en", "dut", "fre", "", "den", "deb"}) assertFalse(c, SubtitleSync.isDeLang(c));
        assertFalse(SubtitleSync.isDeLang(null));
        for (String c : new String[]{"ger", "deu", "de", "de-de", "de-at", "de-ch"}) {
            SubtitleSync.SearchResult r = SubtitleSync.parse(json(sub("https://x/" + c + ".srt", c, "i", "a.srt")), null);
            assertEquals(c, 1, r.de.size());
            assertEquals(0, r.pt.size());
        }
    }

    @Test public void ptIgualDeAntesEDeOrdenada() {
        String[] pt = {sub("https://x/p1.srt", "por", "i", "Outro.Nome.srt"), sub("https://x/p2.srt", "pob", "i", "Film.2020.BluRay.x264-GRP.srt"), sub("https://x/p3.srt", "pt-pt", "h", "Terceiro.Ficheiro.srt")};
        SubtitleSync.SearchResult soPt = SubtitleSync.parse(json(pt), "Film.2020.BluRay.x264-GRP.mkv");
        String[] all = {pt[0], sub("https://x/d1.srt", "ger", "i", "Outro.Nome.srt"), pt[1], sub("https://x/d2.srt", "deu", "i", "Film.2020.BluRay.x264-GRP.srt"), sub("https://x/en.srt", "eng", "h", "en.srt"),
                pt[2], sub("https://x/d3.srt", "de-AT", "h", "Terceiro.Ficheiro.srt"), sub("https://x/d4.srt", "de", "i", "Outro.Nome.srt")};
        SubtitleSync.SearchResult r = SubtitleSync.parse(json(all), "Film.2020.BluRay.x264-GRP.mkv");
        assertEquals(urls(soPt.pt), urls(r.pt));                       // as PT: mesma lista, mesma ordem
        assertEquals(Arrays.asList("https://x/d3.srt", "https://x/d2.srt", "https://x/d1.srt"), urls(r.de));   // hash > mesma release > ordem do addon; no máximo 3
        assertEquals(1, r.en.size());
        assertEquals(8, r.total);
    }

    @Test public void alemaSeguePodeAindaServirDeReferencia() {
        SubtitleSync.SearchResult r = SubtitleSync.parse(json(sub("https://x/p1.srt", "por", "i", "a"), sub("https://x/d1.srt", "ger", "h", "a")), null);
        assertEquals(1, r.refs.size());   // como até aqui: a de outra língua com hash é referência de tempo
        assertEquals(1, r.de.size());
    }

    @Test public void mergeJuntaAlemaesDeTodosOsAddons() {
        java.util.List<SubtitleAddons.Addon> ad = Arrays.asList(new SubtitleAddons.Addon("A", "https://a.example", false, false), new SubtitleAddons.Addon("B", "https://b.example", true, false));
        SubtitleSync.SearchResult a = SubtitleSync.parse(json(sub("https://a/1.srt", "por", "i", "x"), sub("https://a/d1.srt", "ger", "i", "x.d1")), null);
        SubtitleSync.SearchResult b = SubtitleSync.parse(json(sub("https://b/d2.srt", "deu", "h", "x.d2"), sub("https://a/d1.srt", "ger", "i", "x.d1")), null);
        SubtitleSync.SearchResult m = SubtitleAddons.merge(Arrays.asList(a, b), ad, null);
        assertEquals(Arrays.asList("https://b/d2.srt", "https://a/d1.srt"), urls(m.de));   // dedupe pelo endereço; a do hash primeiro
        assertEquals(1, m.pt.size());
    }

    @Test public void textoAlemaoReconhecido() {
        String de = "Ich bin nicht sicher, ob das eine gute Idee ist. Du weißt, dass wir hier nicht bleiben können. Es ist schon spät und wir sind müde. Was wird er dazu sagen?";
        assertTrue(SubtitleText.looksGerman(de));
        assertFalse(SubtitleText.looksGerman("I am not sure that this is a good idea. You know that we cannot stay here. It is late and we are tired and they are not here."));
        assertFalse(SubtitleText.looksGerman("Não tenho a certeza de que seja uma boa ideia. Você sabe que nós não podemos ficar aqui. Já é tarde e estamos muito cansados."));
    }
}
