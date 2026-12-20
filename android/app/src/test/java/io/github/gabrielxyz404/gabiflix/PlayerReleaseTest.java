package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PlayerReleaseTest {
    @Test
    public void soNaTvEQuandoNaoTermina() {
        assertTrue(PlayerRelease.shouldSchedule(true, false, false, false, true));
        assertFalse("telemóvel: nunca", PlayerRelease.shouldSchedule(false, false, false, false, true));
        assertFalse("a terminar: o onDestroy já solta", PlayerRelease.shouldSchedule(true, true, false, false, true));
        assertFalse(PlayerRelease.shouldSchedule(true, false, true, false, true));
        assertFalse("já solto", PlayerRelease.shouldSchedule(true, false, false, true, true));
        assertFalse("sem player", PlayerRelease.shouldSchedule(true, false, false, false, false));
    }

    @Test
    public void naoSoltaSeVoltouAoEcra() {
        assertTrue(PlayerRelease.shouldReleaseNow(true, false, false, false, false, true));
        assertFalse(PlayerRelease.shouldReleaseNow(true, true, false, false, false, true));
        assertFalse(PlayerRelease.shouldReleaseNow(false, false, false, false, false, true));
    }

    @Test
    public void soReabreSeFoiSolto() {
        assertTrue(PlayerRelease.shouldReopen(true));
        assertFalse(PlayerRelease.shouldReopen(false));
        assertEquals(10_000, PlayerRelease.DELAY_MS);
    }
}
