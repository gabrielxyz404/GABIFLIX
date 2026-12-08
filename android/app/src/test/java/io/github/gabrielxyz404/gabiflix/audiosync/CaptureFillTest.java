package io.github.gabrielxyz404.gabiflix.audiosync;

import static org.junit.Assert.*;

import org.junit.Test;

/** captura curta (caso real: "o áudio veio curto (10 s de 90 s)"): continuação, configuração alternativa e respeito pelo prazo */
public class CaptureFillTest {
    private static CaptureFill.Part part(int seconds, String end, boolean failed) {
        CaptureFill.Part p = new CaptureFill.Part();
        p.pcm = new short[seconds * 16000];
        p.end = end; p.wallS = 3; p.bytes = 1 << 20; p.failed = failed;
        return p;
    }

    @Test public void continuaDepoisDeFimAntecipado() throws Exception {
        final long[] starts = new long[4];
        final int[] n = {0};
        CaptureFill.Fill f = CaptureFill.fill(100_000, 90_000, (st, ln, cfg) -> {
            starts[n[0]++] = st;
            return n[0] == 1 ? part(10, "fim", false) : part((int) (ln / 1000), "tempo esgotado", false);
        }, 0.4, 3, null);
        assertTrue(f.complete);
        assertNotNull(f.pcm);
        assertEquals(2, f.parts);
        assertEquals(110_000, starts[1]);   // continua de onde parou, não refaz do início
        assertFalse(f.usedAlt);
    }

    @Test public void configuracaoAlternativaQuandoFicaMuitoCurto() throws Exception {
        CaptureFill.Fill f = CaptureFill.fill(0, 90_000, (st, ln, cfg) -> cfg == 1 ? part(90, "tempo esgotado", false) : part(2, "erro do libVLC", false), 0.4, 2, null);
        assertTrue(f.usedAlt);
        assertNotNull(f.pcm);
        assertTrue(f.complete);
    }

    @Test public void prazoNaoSeInsiste() throws Exception {
        final int[] n = {0};
        CaptureFill.Fill f = CaptureFill.fill(0, 90_000, (st, ln, cfg) -> { n[0]++; return part(50, "tempo esgotado", false); }, 0.4, 3, null);
        assertEquals(1, n[0]);
        assertNotNull(f.pcm);       // 50 s >= 40 % serve, mais curta
        assertFalse(f.complete);
    }

    @Test public void semDadosDoServidorNaoTentaAlternativa() throws Exception {
        final int[] n = {0};
        CaptureFill.Fill f = CaptureFill.fill(0, 90_000, (st, ln, cfg) -> { n[0]++; CaptureFill.Part p = part(0, "sem dados do servidor", true); p.wallS = 30; return p; }, 0.4, 3, null);
        assertNull(f.pcm);
        assertEquals(1, n[0]);
        assertFalse(f.usedAlt);
        assertFalse(f.fail.isEmpty());
    }

    @Test public void cancelado() throws Exception {
        CaptureFill.Fill f = CaptureFill.fill(0, 90_000, (st, ln, cfg) -> part(90, "fim", false), 0.4, 3, () -> true);
        assertNull(f.pcm);
        assertEquals("cancelado", f.fail);
    }
}
