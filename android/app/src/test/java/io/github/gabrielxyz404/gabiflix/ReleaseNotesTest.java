package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** As novidades escondidas no corpo da release. */
public class ReleaseNotesTest {
    private static final String CORPO = "Versão 2.6\n<!-- build 1.0.9 -->\n<!-- novidades\npt: Um.\npt: Dois.\nen: One.\npt: Três.\npt: Quatro.\n-->\nTexto";

    @Test public void ateTresLinhasNaLingua() {
        assertEquals(Arrays.asList("Um.", "Dois.", "Três."), ReleaseNotes.parse(CORPO, "pt"));
        assertEquals(Arrays.asList("One."), ReleaseNotes.parse(CORPO, "en"));
    }

    @Test public void semALinguaUsaOInglesESemBlocoNada() {
        assertEquals(Arrays.asList("One."), ReleaseNotes.parse(CORPO, "de"));
        assertEquals(Collections.emptyList(), ReleaseNotes.parse("Versão 2.6\npt: fora do bloco", "pt"));
        assertEquals(Collections.emptyList(), ReleaseNotes.parse(null, "pt"));
        assertEquals(Collections.emptyList(), ReleaseNotes.parse("<!-- novidades\npt: sem fim", "pt"));
    }
}
