package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** Lembrar áudio e legenda (mesmos casos do mac/tests/trackmemory). */
public class TrackMemoryTest {
    private static final String[] JA_EN = {"Track 1 - [Japanese]", "Track 2 - [English]"};

    @Test public void chaveDoAudioPelaLingua() {
        assertEquals("l:ja", TrackMemory.audioKey("Track 2 - [Japanese]"));
        assertEquals("l:ja", TrackMemory.audioKey("Japanese - AC3 5.1"));
        assertEquals("l:pt", TrackMemory.audioKey("Português (Brasil)"));
        assertEquals("n:comentário do diretor", TrackMemory.audioKey("Track 3 - [Comentário do diretor]"));
        assertNull(TrackMemory.audioKey(null));
        assertNull(TrackMemory.audioKey("   "));
    }

    @Test public void episodioNovoOutraOrdemDasFaixas() {
        String key = TrackMemory.audioKey("Track 1 - [Japanese]");
        assertEquals(1, TrackMemory.decideAudio(key, null, new String[]{"Track 1 - [English]", "Track 2 - [Japanese]"}, 0));
    }

    @Test public void jaEstaNaFaixaCerta() {
        assertEquals(1, TrackMemory.decideAudio("l:en", null, new String[]{"English commentary", "English"}, 1));
    }

    @Test public void linguaQueNaoExisteFicaAutomatico() {
        assertEquals(-1, TrackMemory.decideAudio("l:ja", "l:en", new String[]{"Track 1 - [English]", "Track 2 - [Portuguese]"}, 0));
    }

    @Test public void globalSoSemMemoriaDaSerie() {
        assertEquals(1, TrackMemory.decideAudio(null, "l:en", JA_EN, 0));
        assertEquals(0, TrackMemory.decideAudio("l:ja", "l:en", JA_EN, 1));
        assertEquals(-1, TrackMemory.decideAudio(null, "l:fr", JA_EN, 0));
        assertEquals(-1, TrackMemory.decideAudio(null, null, JA_EN, 0));
    }

    @Test public void tipoDeLegenda() {
        assertEquals("off", TrackMemory.subKind("Desativado"));
        assertEquals("en", TrackMemory.subKind("Inglês (do vídeo) (SDH)"));
        assertEquals("en", TrackMemory.subKind("Inglês"));
        assertEquals("tr", TrackMemory.subKind("Legenda traduzida"));
        assertEquals("tr", TrackMemory.subKind("PT (tradução no aparelho)"));
        assertEquals("tr", TrackMemory.subKind("Português do Brasil (tradução no aparelho)"));
        assertEquals("pt", TrackMemory.subKind("Português 2"));
        assertEquals("pt", TrackMemory.subKind("Português (do vídeo) 1 (PT-BR)"));
        assertNull(TrackMemory.subKind("Japanese"));
        assertNull(TrackMemory.subKind(null));
    }

    @Test public void repoeOTipoNuncaPorNumero() {
        String[] menu = {"Desativado", "Português 1", "Português (do vídeo)", "Inglês", "Legenda traduzida"};
        assertEquals(0, TrackMemory.pickSub("off", menu));
        assertEquals(3, TrackMemory.pickSub("en", menu));
        assertEquals(4, TrackMemory.pickSub("tr", menu));
        assertEquals(-1, TrackMemory.pickSub("pt", menu));
        assertEquals(-1, TrackMemory.pickSub("en", new String[]{"Desativado", "Português 1"}));
        assertEquals(-1, TrackMemory.pickSub(null, menu));
    }

    // ---------- língua das legendas (pt | de) ----------
    private static final java.util.HashMap<String, String> MEM = new java.util.HashMap<>();
    private static void lembrar(String videoId, String lang) { MEM.put(TrackMemory.subLangKey(EpisodeFlow.seriesIdOf(videoId)), lang); }
    private static String lembrado(String videoId) { return MEM.get(TrackMemory.subLangKey(EpisodeFlow.seriesIdOf(videoId))); }

    @Test public void linguaLembradaPorSerieEEpisodioSeguinteHerda() {
        MEM.clear();
        lembrar("tt0944947:1:1", "de");
        assertEquals("de", TrackMemory.decideSubLang(lembrado("tt0944947:1:2"), null));
        assertEquals("de", TrackMemory.decideSubLang(lembrado("tt0944947:2:7"), "l:pt"));
        assertEquals("pt", TrackMemory.decideSubLang(lembrado("tt9999999:1:1"), null));   // outra série: nada lembrado
    }

    @Test public void filmeNovoSemMemoriaEPortugues() {
        MEM.clear();
        assertEquals("pt", TrackMemory.decideSubLang(lembrado("tt1375666"), null));
        assertEquals("pt", TrackMemory.decideSubLang(lembrado("tt1375666"), "l:en"));
        assertEquals("pt", TrackMemory.decideSubLang(null, "n:comentário do diretor"));
        lembrar("tt1375666", "de");
        assertEquals("de", TrackMemory.decideSubLang(lembrado("tt1375666"), null));
    }

    @Test public void audioAlemaoSemMemoriaDaAlemao() {
        assertEquals("de", TrackMemory.decideSubLang(null, TrackMemory.audioKey("Track 2 - [Deutsch]")));
        assertEquals("de", TrackMemory.decideSubLang(null, TrackMemory.audioKey("German - AC3 5.1")));
        assertEquals("pt", TrackMemory.decideSubLang(null, TrackMemory.audioKey("English")));
    }

    @Test public void memoriaDaLinguaGanhaAoAudio() {
        assertEquals("pt", TrackMemory.decideSubLang("pt", "l:de"));   // a pessoa escolheu português mesmo com áudio alemão
        assertEquals("de", TrackMemory.decideSubLang("de", "l:en"));
        assertEquals("pt", TrackMemory.decideSubLang("xx", null));     // lixo guardado = nada lembrado
        assertNull(TrackMemory.subLangKey(null));
    }

    @Test public void rotuloAlemaoNaoViraTipoDeLegenda() {
        assertNull(TrackMemory.subKind("Deutsch 1"));
        assertNull(TrackMemory.subKind("Deutsch (do vídeo)"));
    }

    // ---------- perfis ----------
    @Test public void escolhaDoTituloGanhaAoPerfilEPerfilAoAudio() {
        assertEquals("pt", TrackMemory.decideSubLang("pt", "de", "l:de"));   // escolhido à mão neste título por este perfil
        assertEquals("de", TrackMemory.decideSubLang(null, "de", null));     // perfil
        assertEquals("pt", TrackMemory.decideSubLang(null, "pt", "l:de"));   // o perfil ganha ao áudio alemão
        assertEquals("fr", TrackMemory.decideSubLang(null, "fr", "l:de"));
        assertEquals("de", TrackMemory.decideSubLang(null, "", "l:de"));     // "" = como antes
        assertEquals("pt", TrackMemory.decideSubLang(null, "", "l:en"));
        assertEquals("pt", TrackMemory.decideSubLang(null, null, null));
        assertEquals("it", TrackMemory.decideSubLang("it", "en", null));
    }

    @Test public void chavesPorPerfilSemMisturarEAsAntigasSemPerfil() {
        String k = TrackMemory.subLangKey("tt1");
        assertEquals(k, TrackMemory.scoped("", k));
        assertEquals(k, TrackMemory.scoped(null, k));
        assertEquals("p:a1|slang:tt1", TrackMemory.scoped("a1", k));
        assertEquals("p:b2|aglobal", TrackMemory.scoped("b2", "aglobal"));
        assertNull(TrackMemory.scoped("a1", null));
        assertEquals("-", TrackMemory.shortProfile(""));
        assertEquals("abcdef", TrackMemory.shortProfile("abcdef012345"));
    }

    @Test public void audioDoPerfil() {
        String[] n = {"Track 1 - [Japanese]", "Track 2 - [English]", "Track 3 - [German]"};
        assertEquals(1, TrackMemory.decideAudio(null, "en", "l:de", n, 0));       // o perfil antes da última escolha global
        assertEquals(2, TrackMemory.decideAudio("l:de", "en", null, n, 0));       // a escolha desta série antes do perfil
        assertEquals(1, TrackMemory.decideAudio("l:fr", "en", null, n, 0));       // a da série não existe aqui: a do perfil
        assertEquals(2, TrackMemory.decideAudio(null, "fr", "l:de", n, 0));       // o perfil não existe aqui: a global
        assertEquals(2, TrackMemory.decideAudio(null, "", "l:de", n, 0));
        assertEquals(-1, TrackMemory.decideAudio("l:fr", "", "l:de", n, 0));      // como antes
        assertEquals(-1, TrackMemory.decideAudio(null, null, null, n, 0));
    }

    @Test public void linhaLingua() {
        assertArrayEquals(new String[]{"pt", "en"}, TrackMemory.langChoices(null, "pt"));
        assertArrayEquals(new String[]{"pt", "en"}, TrackMemory.langChoices("pt", "pt"));
        assertArrayEquals(new String[]{"en"}, TrackMemory.langChoices("en", "en"));
        assertArrayEquals(new String[]{"de", "en"}, TrackMemory.langChoices("de", "de"));
        assertArrayEquals(new String[]{"pt", "en", "de"}, TrackMemory.langChoices("pt", "de"));
        assertEquals("English", TrackMemory.langName("en"));
        assertEquals("francês", TrackMemory.langInPt("fr"));
    }
}
