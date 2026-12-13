package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** O modo do ecrã que o telemóvel pede (a taxa mais alta à mesma resolução), com listas de modos de mentira. */
public class MainActivityRefreshTest {
    // 1080x2400 a 60/90/120 Hz (ids 1 a 4, o 4 repete 120) e 1440x3200 a 120 Hz (id 5)
    static final int[] IDS = {1, 2, 3, 4, 5}, WS = {1080, 1080, 1080, 1080, 1440}, HS = {2400, 2400, 2400, 2400, 3200};
    static final float[] HZ = {60f, 90f, 120f, 120f, 120f};

    @Test public void picksTopRateSameResolutionLowestIdOnTie() {
        assertEquals(3, MainActivity.pickHighestModeId(1080, 2400, 60f, IDS, WS, HS, HZ));   // nunca o 5 (outra resolução)
    }

    @Test public void alreadyTopOrNothingBetterGivesMinusOne() {
        assertEquals(-1, MainActivity.pickHighestModeId(1080, 2400, 120f, IDS, WS, HS, HZ));
        assertEquals(-1, MainActivity.pickHighestModeId(1080, 2400, 60f, new int[] {1}, new int[] {1080}, new int[] {2400}, new float[] {60f}));
        assertEquals(-1, MainActivity.pickHighestModeId(1080, 1920, 60f, new int[] {1, 2}, new int[] {1080, 1080}, new int[] {1920, 1920}, new float[] {60f, 59.94f}));   // menos de 1 Hz não vale a troca
        assertEquals(-1, MainActivity.pickHighestModeId(720, 1600, 60f, IDS, WS, HS, HZ));   // nenhum modo com a resolução atual
    }

    @Test public void ninetyWhenThatIsTheMax() {
        assertEquals(2, MainActivity.pickHighestModeId(1080, 2400, 60f, new int[] {1, 2}, new int[] {1080, 1080}, new int[] {2400, 2400}, new float[] {60f, 90f}));
    }
}
