package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** As regras de escrita do teclado próprio da TV. */
public class TecladoTextoTest {
    @Test public void maiusculaNoInicioDeCadaPalavra() {
        assertTrue(TecladoTexto.comecaPalavra(""));
        assertTrue(TecladoTexto.comecaPalavra("Ana "));
        assertTrue(TecladoTexto.comecaPalavra("Jean-"));
        assertFalse(TecladoTexto.comecaPalavra("An"));
    }

    @Test public void limiteEEspacosNoNome() {
        assertEquals("", TecladoTexto.juntar("", " ", 20, true));
        assertEquals("Ana ", TecladoTexto.juntar("Ana ", " ", 20, true));
        assertEquals("abcdefghijklmnopqrst", TecladoTexto.juntar("abcdefghijklmnopqrst", "u", 20, true));
        assertEquals(" ", TecladoTexto.juntar("", " ", 0, false));   // na palavra-passe o espaço conta como outro carácter
    }

    @Test public void apagarUmCaracterInteiro() {
        assertEquals("", TecladoTexto.apagar(""));
        assertEquals("Jos", TecladoTexto.apagar("José"));
        assertEquals("a", TecladoTexto.apagar("a\ud83d\ude00"));
    }
}
