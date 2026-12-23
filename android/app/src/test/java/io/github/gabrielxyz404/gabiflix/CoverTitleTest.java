package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.Arrays;

public class CoverTitleTest {
    private static CoverTitle.Line l(String t, int x, int y, int w, int h) { return new CoverTitle.Line(t, x, y, x + w, y + h); }

    private static String pick(CoverTitle.Line... lines) { return CoverTitle.pick(Arrays.asList(lines), 0, 0, 600, 900); }

    @Test
    public void escolheALinhaMaiorENaoOsNomesNemAFrase() {
        assertEquals("O ÚLTIMO FAROL", pick(l("JOÃO SILVA   MARIA COSTA", 80, 40, 440, 26), l("A luz que ninguém apaga", 120, 620, 360, 24),
                l("O ÚLTIMO FAROL", 60, 700, 480, 72), l("REALIZADO POR ANA REIS", 150, 850, 300, 14)));
    }

    @Test
    public void juntaTituloEmDuasLinhas() {
        assertEquals("A CASA DO VALE", pick(l("PEDRO NUNES", 200, 60, 200, 28), l("DO VALE", 150, 700, 300, 80), l("A CASA", 160, 610, 280, 76), l("Em breve", 250, 860, 100, 22)));
    }

    @Test
    public void ignoraRotulosDaCaixaEOQueEstaForaDaMira() {
        assertEquals("SAL E CINZA", pick(l("NETFLIX", 100, 20, 400, 90), l("Blu-ray Disc", 100, 130, 300, 80), l("SAL E CINZA", 100, 600, 400, 60), l("MENU", 700, 100, 300, 200)));
    }

    @Test
    public void soLetraMiudaNaoETitulo() {
        assertNull(pick(l("um filme de produção independente", 100, 800, 400, 14)));
        assertNull(pick());
        assertNull(pick(l("A", 100, 100, 80, 120)));
    }

    @Test
    public void soHaCertezaComOMesmoTextoTresVezesSeguidas() {
        CoverTitle.Stable s = new CoverTitle.Stable();
        assertNull(s.push("Sal e Cinza"));
        assertNull(s.push("SAL E CINZA"));
        assertNull(s.push("Sal e Cinz"));
        assertNull(s.push("Sal e Cinza"));
        assertNull(s.push("Sal e Cinza"));
        assertEquals("Sál e Cinza", s.push("Sál e Cinza"));
        assertNull(s.push(null));
        assertNull(s.push(null));
        assertNull(s.push(null));
    }
}
