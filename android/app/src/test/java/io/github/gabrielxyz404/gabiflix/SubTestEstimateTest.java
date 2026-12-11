package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.*;

import org.junit.Test;

/** Teste de legendas: o custo estimado (GB e tempo, Wi-Fi ou 5G) muda com a escolha de 50/100/300 e o aviso de dados móveis informa sem impedir. */
public class SubTestEstimateTest {
    static final int C = SubTestEngine.MODE_COMPLETE, S = SubTestEngine.MODE_SAVER, W = SubTestEngine.NET_WIFI, M = SubTestEngine.NET_MOBILE;

    @Test public void completeModeCostsAbout0point7GbPerTitleSoItScalesWithTheChoice() {
        double g50 = SubTestEstimate.of(C, 50, 40, W, -1, true).gb, g100 = SubTestEstimate.of(C, 100, 40, W, -1, true).gb, g300 = SubTestEstimate.of(C, 300, 40, W, -1, true).gb;
        assertEquals(35.015, g50, 0.01);
        assertEquals(70.03, g100, 0.01);
        assertEquals(210.09, g300, 0.01);
        assertTrue(g50 < g100 && g100 < g300);
    }

    @Test public void saverModeOnlyPaysAudioForTheSampleAndTheSampleCannotExceedTheTitles() {
        assertEquals(50 * 0.0003 + 40 * 0.18, SubTestEstimate.of(S, 50, 40, W, -1).gb, 1e-9);
        assertEquals("amostra maior que os títulos: só 50", 50 * 0.0003 + 50 * 0.18, SubTestEstimate.of(S, 50, 120, W, -1).gb, 1e-9);
        assertEquals(300 * 0.0003 + 120 * 0.18, SubTestEstimate.of(S, 300, 120, W, -1).gb, 1e-9);
    }

    @Test public void timeGrowsWithTheChoiceAndFiveGIsSlowerThanWifiForTheSameData() {
        long w50 = SubTestEstimate.of(C, 50, 40, W, -1, true).ms, w100 = SubTestEstimate.of(C, 100, 40, W, -1, true).ms, w300 = SubTestEstimate.of(C, 300, 40, W, -1, true).ms;
        long m50 = SubTestEstimate.of(C, 50, 40, M, -1, true).ms, m100 = SubTestEstimate.of(C, 100, 40, M, -1, true).ms, m300 = SubTestEstimate.of(C, 300, 40, M, -1, true).ms;
        assertTrue(w50 < w100 && w100 < w300);
        assertTrue(m50 < m100 && m100 < m300);
        assertTrue(m50 > w50 && m100 > w100 && m300 > w300);
        assertEquals(SubTestEstimate.of(C, 50, 40, W, -1, true).gb, SubTestEstimate.of(C, 50, 40, M, -1, true).gb, 0);   // os dados são os mesmos
        // ordens de grandeza com as velocidades típicas: 50 títulos em Wi-Fi ~ 2 h 30; em 5G ~ 3 h 45
        assertEquals(2.5, w50 / 3600000.0, 0.1);
        assertEquals(3.75, m50 / 3600000.0, 0.1);
    }

    @Test public void textsAreClearAndPortuguese() {
        SubTestEstimate.Cost c = SubTestEstimate.of(C, 50, 40, M, -1, true);
        String line = SubTestEstimate.line(c, M, -1);
        assertEquals("Estimativa: cerca de 35 GB e 3 h 45 min em 5G/dados móveis.", line);
        assertEquals("Estimativa: cerca de 35 GB e 2 h 30 min em Wi-Fi.", SubTestEstimate.line(SubTestEstimate.of(C, 50, 40, W, -1, true), W, -1));
        assertEquals("2,5 GB", SubTestEstimate.gbText(2.5));
        assertEquals("210 GB", SubTestEstimate.gbText(210.09));
        assertEquals("1 min", SubTestEstimate.timeText(60_000));
        assertEquals("10 min", SubTestEstimate.timeText(8 * 60_000));
        assertEquals("1 h", SubTestEstimate.timeText(3_600_000));
        assertEquals("1 h 05 min", SubTestEstimate.timeText(3_900_000));
    }

    @Test public void limitLowerThanTheEstimateIsSaidButNeverBlocks() {
        SubTestEstimate.Cost c = SubTestEstimate.of(C, 50, 40, W, 5L << 30, true);
        assertTrue(c.overLimit);
        assertTrue(SubTestEstimate.line(c, W, 5L << 30).contains("O limite de dados (5 GB) pára o teste antes"));
        assertFalse(SubTestEstimate.of(C, 50, 40, W, -1, true).overLimit);
        assertFalse(SubTestEstimate.of(C, 50, 40, W, 50L << 30, true).overLimit);
    }

    @Test public void mobileWarningNamesTheCostAndStillLetsTheUserGo() {
        assertNull("em Wi-Fi não há aviso", SubTestEstimate.mobileWarning(SubTestEstimate.of(C, 50, 40, W, -1, true), W));
        String w = SubTestEstimate.mobileWarning(SubTestEstimate.of(C, 100, 40, M, -1, true), M);
        assertTrue(w, w.startsWith("Atenção: em dados móveis isto gasta cerca de 70 GB do seu plano."));
        assertTrue(w.contains("Pode cancelar quando quiser"));
        assertTrue("100 títulos em 5G passam as 5 h 30: avisa do teto de 6 h do Android", w.contains("6 h seguidas"));
        String w50 = SubTestEstimate.mobileWarning(SubTestEstimate.of(S, 50, 20, M, -1), M);
        assertFalse(w50.contains("6 h seguidas"));
        assertFalse("o aviso nunca diz que não pode", w.toLowerCase().contains("não pode começar") || w.toLowerCase().contains("bloque"));
    }

    @Test public void oldEngineIsNotCountedByDefault() {
        // por omissão (RUN_OLD_ENGINE=false) o Completo só conta a fase leve + as janelas do produto: cerca de 0,3 GB por título, e não 0,7
        assertEquals(50 * 0.0003 + 50 * 0.3, SubTestEstimate.of(C, 50, 40, W, -1).gb, 1e-9);
        assertEquals(SubTestEstimate.of(C, 50, 40, W, -1, false).gb, SubTestEstimate.of(C, 50, 40, W, -1).gb, 0);
        SubTestEstimate.Cost off = SubTestEstimate.of(C, 50, 40, W, -1), on = SubTestEstimate.of(C, 50, 40, W, -1, true);
        assertTrue(off.gb < on.gb && off.ms < on.ms);
        assertEquals("Estimativa: cerca de 15 GB e 1 h 20 min em Wi-Fi.", SubTestEstimate.line(off, W, -1));
        // a Poupança nunca corre o motor antigo
        assertEquals(SubTestEstimate.of(S, 50, 40, W, -1, false).gb, SubTestEstimate.of(S, 50, 40, W, -1, true).gb, 0);
        assertTrue(SubTestEstimate.mobileWarning(SubTestEstimate.of(C, 50, 40, M, -1), M).contains("cerca de 15 GB"));
    }
}
