package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** O teto do buffer do Exo: 40 MB como sempre em 1080p; até 96 MB só em 4K / débito alto e só com folga de memória. */
public class BufferPlanTest {
    private static final long GB = 1073741824L;

    @Test public void de1080pFicaNos40() {
        assertFalse(BufferPlan.high(1080, false, 6 * GB, 7_200_000));
        BufferPlan.Plan p = BufferPlan.decide(false, 2000, 200, 4000, 400, false, false, false);
        assertEquals(40, p.mb);
        assertEquals(30_000, p.maxBufferMs);
        assertEquals(40 * 1024 * 1024, p.bytes());
    }

    @Test public void em4kComFolgaVaiAos96() {
        // Fire TV Stick 4K Max com a app a meio: livre 820 MB, limiar 150 MB -> folga 670
        BufferPlan.Plan p = BufferPlan.decide(true, 820, 150, 1600, 400, false, false, false);
        assertEquals(96, p.mb);
        assertEquals(50_000, p.maxBufferMs);
        assertEquals("buffer: 96 MB (4K, livre 820 MB)", p.crumb());
    }

    @Test public void em4kComFolgaMediaVaiAos64() {
        BufferPlan.Plan p = BufferPlan.decide(true, 400, 150, 1600, 400, false, false, false);   // folga 250
        assertEquals(64, p.mb);
        assertEquals(40_000, p.maxBufferMs);
    }

    @Test public void em4kSemFolgaFicaNos40() {
        BufferPlan.Plan p = BufferPlan.decide(true, 280, 150, 1600, 400, false, false, false);   // folga 130
        assertEquals(40, p.mb);
        assertEquals(30_000, p.maxBufferMs);
    }

    @Test public void limitesDaFolga() {
        assertEquals(96, BufferPlan.decide(true, 450, 150, 1600, 400, false, false, false).mb);   // folga 300 exata
        assertEquals(64, BufferPlan.decide(true, 449, 150, 1600, 400, false, false, false).mb);
        assertEquals(64, BufferPlan.decide(true, 300, 150, 1600, 400, false, false, false).mb);   // folga 150 exata
        assertEquals(40, BufferPlan.decide(true, 299, 150, 1600, 400, false, false, false).mb);
    }

    @Test public void poucaMemoriaFicaNos40MesmoCom4k() {
        BufferPlan.Plan p = BufferPlan.decide(true, 900, 150, 1600, 400, true, false, false);
        assertEquals(40, p.mb);
        assertTrue(p.why.contains("pouca memória"));
    }

    @Test public void pedidoDoSistemaOuPoucaRamFicaNos40() {
        assertEquals(40, BufferPlan.decide(true, 900, 150, 1600, 400, false, false, true).mb);
        assertEquals(40, BufferPlan.decide(true, 900, 150, 1600, 400, false, true, false).mb);
        assertEquals(40, BufferPlan.decide(true, 900, 150, 800, 400, false, false, false).mb);   // menos de 1 GB de RAM
    }

    @Test public void pilhaJavaApertadaNaoDeixaCrescer() {
        assertEquals(40, BufferPlan.decide(true, 900, 150, 1600, 150, false, false, false).mb);   // 150/3 = 50 < 64
        assertEquals(64, BufferPlan.decide(true, 900, 150, 1600, 200, false, false, false).mb);   // 200/3 = 66: cabe 64 mas não 96
        assertEquals(96, BufferPlan.decide(true, 900, 150, 1600, 300, false, false, false).mb);
    }

    @Test public void quandoEHighBitrate() {
        assertTrue(BufferPlan.high(2160, false, 0, 0));                          // altura 4K
        assertTrue(BufferPlan.high(0, true, 0, 0));                              // a fonte diz 4K
        assertTrue(BufferPlan.high(1080, false, 58 * GB, 8_000_000));            // ~58 Mbps
        assertFalse(BufferPlan.high(1080, false, 8 * GB, 7_200_000));            // ~9 Mbps
        assertFalse(BufferPlan.high(0, false, 6 * GB, 0));                       // sem duração: ficheiro pequeno
        assertTrue(BufferPlan.high(0, false, 45 * GB, 0));                       // sem duração: ficheiro enorme
        assertTrue(BufferPlan.high(0, false, 5 * GB, 600_000));                  // 5 GB em 10 min = 68 Mbps
    }

    @Test public void telemovelSoSobeEm4kComRamDeSobra() {
        assertEquals(3000, BufferPlan.vlcNetCacheMs(true, 7600, false, false, 3000));   // o telemóvel fica nos 3000 (8000 era pior)
        assertEquals(3000, BufferPlan.vlcNetCacheMs(true, 3700, false, false, 3000));
        assertEquals(3000, BufferPlan.vlcNetCacheMs(true, 2800, false, false, 3000));
        assertEquals(3000, BufferPlan.vlcNetCacheMs(false, 7600, false, false, 3000));
        assertEquals(3000, BufferPlan.vlcNetCacheMs(true, 7600, true, false, 3000));
        assertEquals(3000, BufferPlan.vlcNetCacheMs(true, 7600, false, true, 3000));
    }

    @Test public void forcadoNosTestes() {
        assertEquals(131_072, BufferPlan.vlcPrefetchKB(true, 11084, false, false));
        assertEquals(65_536, BufferPlan.vlcPrefetchKB(false, 11084, false, false));
        assertEquals(65_536, BufferPlan.vlcPrefetchKB(true, 3700, false, false));
        assertEquals(0, BufferPlan.vlcPrefetchKB(true, 2800, false, false));
        assertEquals(0, BufferPlan.vlcPrefetchKB(true, 11084, false, true));
        BufferPlan.Plan base = BufferPlan.decide(true, 900, 150, 1600, 400, false, false, false);
        assertEquals(40, BufferPlan.forced(40, base).mb);
        assertEquals(30_000, BufferPlan.forced(40, base).maxBufferMs);
    }
}
