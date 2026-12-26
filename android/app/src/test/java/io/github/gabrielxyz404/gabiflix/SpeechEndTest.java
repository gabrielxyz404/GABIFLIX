package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

/** a última fala a sério: é ela que diz onde começam os créditos (e quando aparece a cápsula «A seguir») */
public class SpeechEndTest {
    private static final String TALK = "1\n00:40:00,000 --> 00:40:02,000\nAdeus, Luke.\n\n2\n00:41:58,000 --> 00:42:00,000\nAté amanhã.\n\n";
    private static final long END = 42 * 60_000L;

    @Test public void linhasDeQuemFezNaoContam() {
        for (String s : new String[]{"Legendas: equipa X", "Legendado por Fulano", "Tradução e sincronia: Fulano", "Subtitles by someone", "Synced and corrected by someone\nwww.exemplo.com", "<font color=\"#fff\">Sync by X</font>",
                "Untertitel von X", "Sous-titres : X", "Subtítulos por X", "♪ ♪", "♪♪♪", "{\\an8}...", "Support us at OpenSubtitles.org"})
            assertEquals(s, END, SubtitleText.speechEnd(TALK + "3\n00:46:10,000 --> 00:46:14,000\n" + s + "\n\n"));
    }

    @Test public void falasNormaisContam() {
        for (String s : new String[]{"A tradução está errada.", "Sync the clocks.", "- Quem é?\n- Sou eu.", "1984", "Vi as legendas do filme."})
            assertEquals(s, s.equals("1984") ? END : END + 60_000, SubtitleText.speechEnd(TALK + "3\n00:42:58,000 --> 00:43:00,000\n" + s + "\n\n"));
        assertEquals(END, SubtitleText.speechEnd(TALK));
        assertEquals(END, SubtitleText.speechEnd(TALK.replace("\n", "\r\n")));
    }

    @Test public void soLinhasDeQuemFezFicaOFimDoFicheiro() {
        assertEquals(5000, SubtitleText.speechEnd("1\n00:00:01,000 --> 00:00:05,000\nwww.exemplo.com\n"));
    }

    @Test public void asOutrasLegendasCorrigemUmaComLinhasAMais() {
        assertEquals(END + 2000, SubtitleText.agreedEnd(END + 250_000, Arrays.asList(END, END + 2000, END + 240_000)));   // letras de música nos créditos
        assertEquals(END + 9000, SubtitleText.agreedEnd(END + 9000, Arrays.asList(END, END + 2000)));    // diferença pequena: vale a que está em uso
        assertEquals(END, SubtitleText.agreedEnd(END, Arrays.asList(END + 250_000, END + 251_000)));     // nunca para mais tarde
        assertEquals(END + 250_000, SubtitleText.agreedEnd(END + 250_000, Collections.singletonList(END)));   // uma sozinha não chega
        assertEquals(END + 2000, SubtitleText.agreedEnd(0, Arrays.asList(END, END + 2000)));
        assertEquals(0, SubtitleText.agreedEnd(0, Collections.<Long>emptyList()));
    }
}
