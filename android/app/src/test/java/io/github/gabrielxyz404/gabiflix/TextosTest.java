package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

public class TextosTest {
    private static void lingua(String l) throws Exception {
        Textos.tabela(new org.json.JSONObject(new String(Files.readAllBytes(Paths.get("src/main/assets/leitor-textos.json")), StandardCharsets.UTF_8)), l);
    }

    @Test public void exatosModelosEBocados() throws Exception {
        lingua("en");
        assertEquals("Subtitles", Textos.traduzir("Legendas", 0));
        assertEquals("Next episode in 7 s", Textos.traduzir("Próximo episódio em 7 s", 0));
        assertEquals("Skip intro  ⏭", Textos.traduzir("Saltar abertura  ⏭", 0));
        assertEquals("Screen: Fill", Textos.traduzir("Ecrã: Preencher", 0));
        // o motivo dentro da frase e a frase dentro de outra
        assertEquals("The film's length isn't known yet. Trying again in 40 s.", Textos.traduzir("A duração do filme ainda não é conhecida. Tento de novo daqui a 40 s.", 0));
        assertEquals("There are no Spanish subtitles for this video.", Textos.traduzir("Não há legendas em espanhol para este vídeo.", 0));
        assertEquals("Subtitles synced (+1,2 s), speed corrected", Textos.traduzir("Legenda sincronizada (+1,2 s), velocidade corrigida", 0));
        assertEquals("Automatic sync: listening to the film… 12 s", Textos.traduzir("Sincronização automática: a ouvir o filme… 12 s", 0));
        lingua("de");
        assertEquals("Spanisch (auf dem Gerät übersetzt)", Textos.traduzir("Espanhol (tradução no aparelho)", 0));
        assertEquals("Nächste Folge in 3 s", Textos.traduzir("Próximo episódio em 3 s", 0));
    }

    @Test public void oQueNaoEstaNaTabelaFicaComoEsta() throws Exception {
        lingua("fr");
        assertNull(Textos.traduzir("Big Buck Bunny", 0));
        assertNull(Textos.traduzir("1080p WEB-DL", 0));
        assertEquals("Legendas", Textos.t("Legendas"));   // sem contexto (testes) a língua é o português
    }
}
