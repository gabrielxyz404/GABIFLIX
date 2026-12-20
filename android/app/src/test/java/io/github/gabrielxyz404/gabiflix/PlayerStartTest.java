package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PlayerStartTest {
    @Test
    public void soAbreNoPontoNaTvComExo() {
        assertEquals(600_000, PlayerStart.exoOpenAt(true, true, 600_000, false));
        assertEquals("telemóvel: igual a antes", 0, PlayerStart.exoOpenAt(false, true, 600_000, false));
        assertEquals("VLC: igual a antes", 0, PlayerStart.exoOpenAt(true, false, 600_000, false));
        assertEquals("ponto curto: do início", 0, PlayerStart.exoOpenAt(true, true, 30_000, false));
        assertEquals("interruptor de teste", 0, PlayerStart.exoOpenAt(true, true, 600_000, true));
    }

    @Test
    public void retomadaValidaComoSempre() {
        assertEquals(true, PlayerStart.resumeValid(600_000, 0));
        assertEquals(true, PlayerStart.resumeValid(600_000, 7_200_000));
        assertEquals("nos últimos 60 s não retoma", false, PlayerStart.resumeValid(7_150_000, 7_200_000));
        assertEquals(false, PlayerStart.resumeValid(20_000, 7_200_000));
    }

    @Test
    public void depoisDaPrimeiraReproducao() {
        assertEquals(PlayerStart.After.SEEK, PlayerStart.afterFirstPlay(0, 600_000, 7_200_000));
        assertEquals(PlayerStart.After.NOTHING, PlayerStart.afterFirstPlay(600_000, 600_000, 7_200_000));
        assertEquals(PlayerStart.After.BACK_TO_START, PlayerStart.afterFirstPlay(7_150_000, 7_150_000, 7_200_000));
    }
}
