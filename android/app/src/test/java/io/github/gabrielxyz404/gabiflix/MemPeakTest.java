package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class MemPeakTest {
    @Test public void guardaOMaximo() {
        MemPeak p = new MemPeak();
        assertEquals("pico_pss=? (sem amostras)", p.text());
        p.add(300, 120, 1000);
        p.add(412, 133, 20000);
        p.add(380, 150, 30000);
        assertEquals(412, p.maxPssMb());
        assertEquals("pico_pss=412 MB pico_nativo=150 MB (amostras=3)", p.text());
    }

    @Test public void ignoraLeituraInvalida() {
        MemPeak p = new MemPeak();
        p.add(-1, 5, 0);
        assertEquals(0, p.samples());
    }
}
