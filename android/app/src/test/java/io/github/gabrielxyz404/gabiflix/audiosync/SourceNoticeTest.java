package io.github.gabrielxyz404.gabiflix.audiosync;

import static org.junit.Assert.*;

import org.junit.Test;

/** v4/B2: o "ficheiro de aviso" (vídeo de ~10 s no lugar do filme) é reconhecido pela duração, pelo tamanho ou pela captura, e nunca insiste com o CaptureFill */
public class SourceNoticeTest {
    private static final long T90 = 90 * 60_000L;

    private static CaptureFill.Part part(int ms, String end, long bytes) {
        CaptureFill.Part p = new CaptureFill.Part();
        p.pcm = new short[(int) (ms * 16L)];
        p.end = end; p.wallS = 3; p.bytes = bytes; p.failed = false;
        return p;
    }

    @Test public void porDuracao() {
        assertTrue(SourceNotice.byDuration(10_000, T90));
        assertTrue(SourceNotice.byDuration(180_000, 30 * 60_000L));
        assertFalse(SourceNotice.byDuration(181_000, T90));        // passa do máximo de um aviso
        assertFalse(SourceNotice.byDuration(0, T90));              // duração desconhecida
        assertFalse(SourceNotice.byDuration(10_000, 0));           // título sem duração
        assertFalse(SourceNotice.byDuration(10_000, 10 * 60_000L)); // título curto: um vídeo curto é normal
        assertFalse(SourceNotice.byDuration(600_000, T90));         // 10 min de 90: não é um aviso
    }

    @Test public void porTamanho() {
        assertTrue(SourceNotice.bySize(400_000, T90));
        assertFalse(SourceNotice.bySize(12L << 20, T90));
        assertFalse(SourceNotice.bySize(0, T90));
        assertFalse(SourceNotice.bySize(400_000, 10 * 60_000L));
    }

    @Test public void porCapturaSoComFimEPoucosBytes() {
        assertTrue(SourceNotice.byCapture("fim", 10_000, 90_000, 450_000, T90));
        assertFalse(SourceNotice.byCapture("tempo esgotado", 10_000, 90_000, 450_000, T90));   // o prazo não prova nada
        assertFalse(SourceNotice.byCapture("erro do libVLC", 10_000, 90_000, 450_000, T90));
        assertFalse(SourceNotice.byCapture("fim", 10_000, 90_000, 50L << 20, T90));            // leu muito: é um filme que parou
        assertFalse(SourceNotice.byCapture("fim", 10_000, 90_000, -1, T90));                    // sem bytes: nada se conclui
        assertFalse(SourceNotice.byCapture("fim", 10_000, 90_000, 450_000, 0));                 // sem duração esperada
        assertFalse(SourceNotice.byCapture("fim", 60_000, 90_000, 450_000, T90));               // veio mais de metade
    }

    @Test public void fillParaNaoInsisteNemTentaAlternativa() throws Exception {
        final int[] n = {0};
        CaptureFill.Fill f = CaptureFill.fill(100_000, 90_000, (st, ln, cfg) -> { n[0]++; return part(10_000, "fim", 450_000); }, 0.4, 3, null, T90);
        assertEquals(1, n[0]);
        assertTrue(f.notice);
        assertNull(f.pcm);
        assertFalse(f.usedAlt);
        assertEquals(10_000, f.noticeMs);
        assertTrue(f.fail.startsWith("fonte indisponível"));
    }

    @Test public void semDuracaoEsperadaEComoAntes() throws Exception {
        final int[] n = {0};
        CaptureFill.Fill f = CaptureFill.fill(100_000, 90_000, (st, ln, cfg) -> n[0]++ == 0 ? part(10_000, "fim", 450_000) : part((int) ln, "fim", 3L << 20), 0.4, 3, null);
        assertFalse(f.notice);
        assertEquals(2, f.parts);
        assertTrue(f.complete);
    }
}
