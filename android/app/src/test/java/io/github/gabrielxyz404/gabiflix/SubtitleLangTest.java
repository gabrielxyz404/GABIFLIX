package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** As outras línguas que um perfil pode pedir: códigos dos addons, listas do parse e validação do texto. */
public class SubtitleLangTest {
    @Test public void codigosDosAddons() {
        String[][] c = {{"en", "eng", "en", "en-US"}, {"es", "spa", "es", "es-419", "spl"}, {"fr", "fre", "fra", "fr", "fr-CA"}, {"it", "ita", "it", "it-IT"}, {"de", "ger", "deu", "de-AT"},
                {"pt", "por", "pob", "pt-br", "", "jpn", "dut"}};
        for (String[] l : c) for (int i = 1; i < l.length; i++) assertEquals(l[i], l[0], SubtitleSync.otherLangOf(l[i]));
    }

    @Test public void parseSeparaCadaLinguaNoMaximoTres() {
        StringBuilder b = new StringBuilder("{\"subtitles\":[");
        int n = 0;
        for (String lang : new String[]{"eng", "en", "eng", "eng", "spa", "es-419", "fre", "ita", "ger", "por"})
            b.append(n++ == 0 ? "" : ",").append("{\"lang\":\"").append(lang).append("\",\"url\":\"https://x/").append(n).append(".srt\"}");
        SubtitleSync.SearchResult r = SubtitleSync.parse(b.append("]}").toString().getBytes());
        assertEquals(3, r.of("en").size());
        assertEquals(2, r.of("es").size());
        assertEquals(1, r.of("fr").size());
        assertEquals(1, r.of("it").size());
        assertEquals(1, r.of("de").size());
        assertEquals(1, r.of("pt").size());
    }

    @Test public void oTextoTemDeSerDaLingua() {
        String en = "I do not know what she did for us, but I am here and it is all right. You know that they are not there with us.";
        String es = "No sé qué hizo ella por nosotros, pero yo estoy aquí y esto está muy bien. Usted tiene los libros y las llaves.";
        String fr = "Je ne sais pas ce que vous avez fait pour nous, mais je suis là avec toi et ça va. C'est une des choses que tu dois voir.";
        String it = "Non so che cosa hai fatto per noi, ma io sono qui con lui e questo è molto bello. Anche gli altri sono della famiglia.";
        String pt = "Você não sabe o que ela fez para nós, mas eu também estou aqui. Isso é muito bom porque você está com ele.";
        String[] codes = {"en", "es", "fr", "it", "pt"}, texts = {en, es, fr, it, pt};
        for (int i = 0; i < codes.length; i++) for (int j = 0; j < texts.length; j++) {
            boolean ok = SubtitleText.looks(codes[i], texts[j]);
            if (i == j) assertTrue(codes[i], ok); else assertFalse(codes[i] + " aceitou " + codes[j], ok);
        }
    }
}
