package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.*;

import org.junit.Test;

/** As falas embutidas que o motor Exo entrega à app (CueLog): fecham-se com o grupo seguinte, o atraso vale, voltar atrás não duplica. */
public class CueLogTest {
    @Test public void faladaAbreEFechaComOGrupoSeguinte() {
        CueLog l = new CueLog();
        l.onCues(10_000, "Olá");
        assertEquals("Olá", l.snapshot().at(10_500));
        l.onCues(12_000, "");
        assertEquals("Olá", l.snapshot().at(11_900));
        assertNull(l.snapshot().at(12_100));
    }

    @Test public void atrasoPositivoVeSeComTempoMenosAtraso() {
        CueLog l = new CueLog();
        l.onCues(10_000, "A");
        l.onCues(12_000, null);
        long delay = 3_000;   // a legenda aparece mais tarde: a app consulta «tempo - atraso»
        assertNull(l.snapshot().at(10_500 - delay + 0 - 1_000));
        assertEquals("A", l.snapshot().at(13_500 - delay));
    }

    @Test public void voltarAtrasNaoDuplica() {
        CueLog l = new CueLog();
        l.onCues(5_000, "X");
        l.onCues(7_000, "");
        l.onCues(5_000, "X");   // saltou para trás e a mesma fala chegou outra vez
        assertEquals(1, l.size());
        assertEquals("X", l.snapshot().at(6_000));
    }

    @Test public void falaSemFimNaoFicaParaSempre() {
        CueLog l = new CueLog();
        l.onCues(1_000, "Longa");
        assertEquals("Longa", l.snapshot().at(20_000));
        assertNull(l.snapshot().at(1_000 + CueLog.OPEN_MS + 1));
    }

    @Test public void snapshotSoMudaQuandoHaFalaNova() {
        CueLog l = new CueLog();
        l.onCues(1_000, "A");
        SubtitleOverlay a = l.snapshot();
        assertSame(a, l.snapshot());
        l.onCues(2_000, "B");
        assertNotSame(a, l.snapshot());
        l.clear();
        assertEquals(0, l.snapshot().size());
    }
}
