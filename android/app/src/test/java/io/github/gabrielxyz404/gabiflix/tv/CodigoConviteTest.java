package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** o código escrito com o comando na TV (só códigos inventados) */
public class CodigoConviteTest {
    @Test public void tecladoSoComOs32() {
        assertEquals(32, CodigoConvite.ALFABETO.length());
        for (char c : "0O1I".toCharArray()) assertEquals(-1, CodigoConvite.ALFABETO.indexOf(c));
        assertEquals("A", CodigoConvite.juntar("", 'a'));
        assertEquals("A", CodigoConvite.juntar("A", '0'));
        assertEquals("A", CodigoConvite.juntar("A", '-'));
        assertEquals("DEMO2345ABCD", CodigoConvite.juntar("DEMO2345ABCD", 'E'));
    }

    @Test public void escreverApagarEMostrar() {
        String s = "";
        for (char c : "demo2345a".toCharArray()) s = CodigoConvite.juntar(s, c);
        assertEquals("DEMO2345A", s);
        assertEquals("DEMO-2345-A···", CodigoConvite.mostrar(s));
        assertEquals("DEMO2345", CodigoConvite.apagar(s));
        assertEquals("", CodigoConvite.apagar(""));
        assertEquals("····-····-····", CodigoConvite.mostrar(""));
        assertEquals("DEMO2345ABCD", CodigoConvite.limpar(" demo-2345 – abcd "));
    }

    @Test public void mensagemDoCodigoQueNaoServe() {
        ContaErro e = ContaErro.of(13, "Invalid invite code");
        assertEquals("Esse código não serve. Confirma-o ou pede um novo.", e.getMessage());
        assertTrue(TvMsg.login(e).startsWith("Esse código"));
    }
}
