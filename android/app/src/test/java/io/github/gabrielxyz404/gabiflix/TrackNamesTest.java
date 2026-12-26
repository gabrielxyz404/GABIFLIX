package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class TrackNamesTest {
    private static String show(String ui, String... raw) {
        int[] ids = new int[raw.length + 1];
        String[] r = new String[raw.length + 1];
        ids[0] = -1; r[0] = "Desativado";
        for (int i = 0; i < raw.length; i++) { ids[i + 1] = i + 1; r[i + 1] = raw[i]; }
        StringBuilder b = new StringBuilder();
        for (TrackNames.Group g : TrackNames.audio(ids, r, ui)) {
            b.append(g.comment ? "Comentários" : g.title).append('=').append(g.note()).append(' ');
            for (TrackNames.Item i : g.items) b.append(i.id).append(i.note.isEmpty() ? "" : ":" + i.note).append(',');
            b.append('\n');
        }
        return b.toString();
    }

    @Test public void oFilmeDaFotografia() {
        assertEquals("Inglês=original 5:original,\nRusso=2 versões 1:dobrado,2,\nUcraniano=dobrado 3:dobrado,\nCazaque=dobrado 4:dobrado,\nComentários=Inglês 6,\n",
                show("pt", "Dub, СинеЛаб СаундМикс - [Russian]", "А. Гаврилов - [Russian]", "Dub, LeDoyen - [Ukrainian]", "Dub, Cinema Tone Production - [Kazakh]", "Track 5 - [English]",
                        "Commentary by Writers Alex Kurtzman and Jeff Pinkner, Producers Matt Tolmach and Avi Arad - [English]"));
    }

    @Test public void umaSoOuSemLingua() {
        assertEquals("Inglês= 1,\n", show("pt", "Track 1 - [English]"));
        assertEquals("Englisch= 1,\n", show("de", "Track 1 - [English]"));
        assertEquals("= 1,\n", show("pt", "Track 1"));
        assertEquals("Inglês=5.1 1:5.1,\n", show("pt", "English 5.1"));
    }

    @Test public void semDobradasNaoAdivinhaAOriginal() {
        assertEquals("Inglês= 1,\nAlemão= 2,\n", show("pt", "Track 1 - [English]", "Track 2 - [German]"));
        assertEquals("Japonês=original 2:original,\nInglês= 1,\n", show("pt", "Track 1 - [English]", "Original - [Japanese]"));
    }

    @Test public void portuguesDizDeOnde() {
        assertEquals("Português (Brasil)=dobrado 1:dobrado,\nPortuguês (Portugal)=dobrado 2:dobrado,\n", show("pt", "Dublado Brasil - [Portuguese]", "Dobrado Portugal - [Portuguese]"));
    }

    @Test public void versoesDasLegendas() {
        List<String> n = Arrays.asList("Português (do vídeo)", "Português (Portugal) 1", "Português (Portugal) 2", "Português (Brasil) 3", "Português 4", "Português 5 (poucas falas)", "Legenda traduzida");
        assertEquals(Arrays.asList("Do vídeo", "Portugal 1", "Portugal 2", "Brasil", "Versão 1", "Poucas falas", "Legenda traduzida"), TrackNames.versions(n, "Português"));
        assertEquals(Arrays.asList("Do vídeo (SDH)", "Versão 1", "Versão 2"), TrackNames.versions(Arrays.asList("English (do vídeo) (SDH)", "English 1", "English 2"), "English"));
    }
}
