package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** A regra "fonte de outra versão" (caso Rocky IV 1985 x recorte de 2021), a matriz fonte x legenda e a leitura do cabeçalho. Os mesmos números estão nos vetores de paridade com o Mac. */
public class SourceVersionTest {
    static final long ROCKY = 5460_000L, REAL = 5632_000L;
    static final long[] ENDS = {4988_800, 5162_900, 5384_000, 5386_600};
    static final int[] FPS = {25000, 25000, 23976, 0};

    @Test public void rockyRecorteDe2021EOutraVersao() {
        assertTrue(SourceVersion.otherVersion(REAL, ROCKY, ENDS, FPS, false, false));
        assertTrue(SourceVersion.worthAsking(REAL, ENDS, FPS, false, false));
    }

    @Test public void palNaoEOutraVersao() {
        assertFalse(SourceVersion.otherVersion(Math.round(ROCKY * 23.976 / 25.0), ROCKY, ENDS, FPS, false, false));
        assertFalse(SourceVersion.otherVersion(Math.round(ROCKY * 24.0 / 25.0), ROCKY, ENDS, FPS, false, false));
        assertFalse(SourceVersion.otherVersion(ROCKY - 20_000, ROCKY, ENDS, FPS, false, false));
    }

    @Test public void serieNuncaELegendaQueAcertouNunca() {
        assertFalse(SourceVersion.otherVersion(REAL, ROCKY, ENDS, FPS, true, false));
        assertFalse(SourceVersion.otherVersion(REAL, ROCKY, ENDS, FPS, false, true));
        assertFalse(SourceVersion.worthAsking(REAL, ENDS, FPS, true, false));
        assertFalse(SourceVersion.otherVersion(REAL, 0, ENDS, FPS, false, false));   // sem runtime não há com que comparar
    }

    @Test public void extendedComLegendasDoExtendedNaoE() {
        assertFalse(SourceVersion.otherVersion(6480_000, ROCKY, new long[]{6420_000}, new int[]{23976}, false, false));
        assertTrue(SourceVersion.otherVersion(6480_000, ROCKY, ENDS, FPS, false, false));
    }

    @Test public void limiares() {
        assertTrue(SourceVersion.explainedByExpected(ROCKY + 89_000, ROCKY));
        assertTrue(SourceVersion.explainedByExpected(8000_000 + 119_000, 8000_000L));    // 1,49 % de 8 000 s
        assertFalse(SourceVersion.explainedByExpected(8000_000 + 125_000, 8000_000L));
        assertEquals(135_000, SourceVersion.tolMs(9000_000));
    }

    @Test public void matrizEEscolhas() {
        int[][] m = SourceVersion.matrix(new long[]{REAL, ROCKY, 0}, ENDS, FPS, false);
        assertEquals(-1, m[0][2]);   // o recorte de 2021 não bate com a legenda de 1985
        assertEquals(1, m[1][2]);
        assertEquals(0, m[2][2]);    // não sondada
        assertEquals(1, SourceVersion.preferCompatible(m, new long[]{REAL, ROCKY, 0}, ROCKY, new boolean[]{true, true, true}));
        assertEquals(-1, SourceVersion.preferCompatible(m, new long[]{REAL, ROCKY, 0}, ROCKY, new boolean[]{true, false, true}));
        assertEquals(2, SourceVersion.bestSub(m[1], new boolean[]{false, false, true, false}));
        assertEquals(0, SourceVersion.matrix(new long[]{REAL}, ENDS, FPS, true)[0][0]);   // séries: sem pré-validação
    }

    @Test public void textosDoMotor() {
        assertTrue(SourceVersion.audioRefusedText("Sem confiança: o áudio não confirma esta legenda (pode ser de outra versão do filme)."));
        assertFalse(SourceVersion.audioRefusedText("A rede não deu folga para conferir a legenda."));
        assertTrue(SourceVersion.audioAcceptedText("Legenda conferida pelo áudio: já estava certa."));
    }

    @Test public void marcasNoNome() {
        assertEquals("vs", SourceVersion.versionMark("Rocky.IV.Rocky.vs.Drago.2021.1080p", "Rocky IV"));
        assertEquals("", SourceVersion.versionMark("Rocky.IV.1985.1080p", "Rocky IV"));
        assertEquals("", SourceVersion.versionMark("Blade.Runner.Final.Cut.2160p", "Blade Runner: The Final Cut"));
    }

    @Test public void posicaoProporcional() {
        assertEquals(581_676, SourceVersion.mapPosition(600_000, REAL, ROCKY));
        assertEquals(600_000, SourceVersion.mapPosition(600_000, REAL, 9000_000));
    }

    @Test public void cabecalhos() {
        // MKV: Info com escala de 1 ms e duração float64 de 5632000
        byte[] mkv = mkv();
        assertEquals(5632_000, HeaderDuration.parse(mkv, mkv.length));
        assertEquals(0, HeaderDuration.parse(new byte[64], 64));
    }

    /** EBML vazio + Segment de tamanho desconhecido + Info{TimecodeScale 1 ms, Duration float64} */
    private static byte[] mkv() {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        int[] head = {0x1A, 0x45, 0xDF, 0xA3, 0x84, 0x42, 0x86, 0x81, 0x01, 0x18, 0x53, 0x80, 0x67, 0x01, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF};
        for (int b : head) o.write(b);
        java.io.ByteArrayOutputStream info = new java.io.ByteArrayOutputStream();
        int[] sc = {0x2A, 0xD7, 0xB1, 0x83, 0x0F, 0x42, 0x40, 0x44, 0x89, 0x88};
        for (int b : sc) info.write(b);
        long bits = Double.doubleToLongBits(5632000.0);
        for (int i = 7; i >= 0; i--) info.write((int) (bits >> (8 * i)) & 0xFF);
        o.write(0x15); o.write(0x49); o.write(0xA9); o.write(0x66); o.write(0x80 | info.size());
        byte[] ib = info.toByteArray();
        o.write(ib, 0, ib.length);
        return o.toByteArray();
    }
}
