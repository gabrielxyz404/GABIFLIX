package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SeekCoalescerTest {
    private static final long LEN = 7_200_000;

    @Test
    public void tresToquesSaoUmSoSaltoDeTrintaSegundos() {
        SeekCoalescer c = new SeekCoalescer();
        assertEquals(110_000, c.tap(10_000, 0, 100_000, LEN));
        assertEquals(120_000, c.tap(10_000, 100, 100_000, LEN));
        assertEquals(130_000, c.tap(10_000, 200, 100_000, LEN));
        assertFalse("a janela só conta depois do último toque", c.due(400));
        assertTrue(c.due(500));
        assertEquals(130_000, c.commit());
        assertEquals("nada mais por enviar", -1, c.commit());
    }

    @Test
    public void umToqueSoEnviaDepoisDaJanela() {
        SeekCoalescer c = new SeekCoalescer();
        c.tap(10_000, 1000, 50_000, LEN);
        assertFalse(c.due(1149));
        assertTrue("um toque isolado espera só 150 ms", c.due(1150));
        c.commit();
        c.tap(10_000, 2000, 50_000, LEN);
        c.tap(10_000, 2100, 50_000, LEN);
        assertFalse("com 2 toques a janela volta a 300 ms", c.due(2399));
        assertTrue(c.due(2400));
    }

    @Test
    public void tapDevolveOTempoAMostrarLogoEARetemABarra() {
        SeekCoalescer c = new SeekCoalescer();
        c.tap(10_000, 0, 100_000, LEN);
        assertTrue(c.holdsUi(10));
        assertEquals(110_000, c.shownTarget(10));
    }

    @Test
    public void recuarNaoFicaAbaixoDeZeroNemAvancarPassaDoFim() {
        SeekCoalescer c = new SeekCoalescer();
        assertEquals(0, c.tap(-10_000, 0, 4_000, LEN));
        c.commit();
        assertEquals(LEN - 1000, c.tap(10_000, 10, LEN - 3000, LEN));
    }

    @Test
    public void depoisDeEnviarOsToquesSeguintesPartemDoDestinoENaoDoTempoVelho() {
        SeekCoalescer c = new SeekCoalescer();
        c.tap(10_000, 0, 100_000, LEN);
        long t = c.commit();
        assertTrue(c.started(100_000, t, 300, true));
        // o libVLC ainda diz 100,2 s: o 2.º toque parte de 110 s, não de 100 s
        assertEquals(120_000, c.tap(10_000, 700, 100_400, LEN));
    }

    @Test
    public void chegaQuandoOTempoPassaParaPertoDoDestino() {
        SeekCoalescer c = new SeekCoalescer();
        c.started(100_000, 110_000, 0, true);
        assertFalse(c.onTime(100_300, 300));
        assertTrue(c.holdsUi(300));
        assertTrue(c.onTime(110_100, 900));
        assertFalse(c.holdsUi(900));
        assertFalse("depois de chegar já não está em voo", c.flying());
    }

    @Test
    public void seekRapidoQueAterraNumaChaveAntesDoDestinoTambemChega() {
        SeekCoalescer c = new SeekCoalescer();
        c.started(100_000, 110_000, 0, true);
        // aterrou 4 s antes do destino (chave do vídeo): mais perto do destino do que da origem
        assertTrue(c.onTime(106_000, 800));
    }

    @Test
    public void aterrarForaDaTrajetoriaVelhaTambemContaMesmoSePertoDaOrigem() {
        SeekCoalescer c = new SeekCoalescer();
        c.started(100_000, 110_000, 0, true);
        // chave 3,5 s depois da origem (mais longe do destino que... 6,5 s), mas bem fora da trajetória velha (100,5 s) e dentro do salto pedido
        assertTrue(c.onTime(103_500, 500));
    }

    @Test
    public void tempoVelhoNaoConta() {
        SeekCoalescer c = new SeekCoalescer();
        c.started(100_000, 110_000, 0, true);
        assertFalse(c.onTime(100_000, 100));
        assertFalse(c.onTime(100_450, 450));   // continuou a tocar 0,45 s: é a trajetória velha
        assertFalse(c.onTime(101_200, 1200));  // ainda dentro da tolerância da trajetória (tocando, 1,2 s depois)
    }

    @Test
    public void pausadoOTempoVelhoNaoSeMexe() {
        SeekCoalescer c = new SeekCoalescer();
        c.started(100_000, 70_000, 0, false);
        assertFalse(c.onTime(100_000, 2000));
        assertTrue(c.onTime(70_020, 2500));
    }

    @Test
    public void indicadorSoDepoisDe400msESoEnquantoNaoChegou() {
        SeekCoalescer c = new SeekCoalescer();
        c.started(0, 60_000, 1000, true);
        assertFalse(c.spinnerWanted(1399));
        assertTrue(c.spinnerWanted(1400));
        assertTrue(c.onTime(60_100, 1500));
        assertFalse(c.spinnerWanted(1600));
    }

    @Test
    public void seekQueNuncaChegaLargaABarraEOIndicador() {
        SeekCoalescer c = new SeekCoalescer();
        c.started(0, 60_000, 0, true);
        assertTrue(c.holdsUi(9999));
        assertFalse(c.holdsUi(10_000));
        assertFalse(c.spinnerWanted(10_000));
        assertTrue("a próxima leitura fecha o voo", c.onTime(1000, 10_001));
    }

    @Test
    public void ummesmoDestinoJaEmVooNaoSeRepete() {
        SeekCoalescer c = new SeekCoalescer();
        assertTrue(c.started(0, 60_000, 0, true));
        assertFalse(c.started(100, 60_000, 200, true));
        assertTrue(c.started(100, 70_000, 300, true));
    }

    @Test
    public void saltoPequenoNaoEsperaPorNada() {
        SeekCoalescer c = new SeekCoalescer();
        c.started(100_000, 100_800, 0, true);
        assertTrue(c.onTime(100_200, 100));
    }

    @Test
    public void cancelarLimpaTudo() {
        SeekCoalescer c = new SeekCoalescer();
        c.tap(10_000, 0, 1000, LEN);
        c.started(1000, 11_000, 0, true);
        c.cancel();
        assertFalse(c.holdsUi(10));
        assertEquals(-1, c.shownTarget(10));
    }
}
