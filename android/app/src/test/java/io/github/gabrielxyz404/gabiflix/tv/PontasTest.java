package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** O degradê das pontas aparece aos poucos com o que já passou da margem, e nunca quando a fila está encostada. */
public class PontasTest {
    @Test public void cresceComOQuePassou() {
        assertEquals(0, Pontas.alfa(0, 90));
        assertEquals(0, Pontas.alfa(-30, 90));
        assertEquals(127, Pontas.alfa(45, 90));
        assertEquals(255, Pontas.alfa(90, 90));
        assertEquals(255, Pontas.alfa(4000, 90));
        assertEquals(0, Pontas.alfa(10, 0));
    }
}
