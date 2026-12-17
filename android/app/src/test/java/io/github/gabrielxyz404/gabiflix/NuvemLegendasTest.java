package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.*;
import org.junit.Test;

public class NuvemLegendasTest {
    @Test public void titulosQueVaoNoEndereco() {
        assertTrue(NuvemLegendas.okTitle("tt0111161"));
        assertTrue(NuvemLegendas.okTitle("tt0903747:1:2"));
        for (String t : new String[]{null, "", "../conta", "tt1/..", "tt1?x=1", "tt 1", "tt1:1:2:3"}) assertFalse(String.valueOf(t), NuvemLegendas.okTitle(t));
    }
    @Test public void soAceitaUmTokenInteiro() {
        assertTrue(NuvemLegendas.okToken("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"));
        for (String t : new String[]{null, "", "abc", "0123456789ABCDEF0123456789abcdef0123456789abcdef0123456789abcdef"}) assertFalse(NuvemLegendas.okToken(t));
    }
}
