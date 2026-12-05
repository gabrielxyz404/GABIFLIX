package io.github.gabrielxyz404.gabiflix.audiosync;

import static org.junit.Assert.*;

import java.util.Random;
import org.junit.Test;

/** analyzeNear (motor v2): 3 janelas perto da posição, para cedo quando aceita, resultado parcial, e nunca mexe numa legenda certa. */
public class NearTest {
    static final long DUR = MotorAutoTest.DUR;

    static Result run(Cue[] sub, Cue[] truth, long pos, int failAfter, AudioSyncSession.NearStats st, boolean early2) throws Exception {
        Random r = new Random(5);
        int[] n = {0};
        AudioSyncSession.Source src = (s, l, i, t) -> { if (failAfter >= 0 && n[0] >= failAfter) return null; n[0]++; return MotorAutoTest.win(truth, s, l, r); };
        return AudioSyncSession.analyzeNear(sub, DUR, 90000, pos, 300000, src, new AudioAligner.Params(), () -> false, null, early2, new Window[1][], st);
    }

    @Test public void planNearIsNearAndDeterministic() {
        Cue[] t = MotorAutoTest.gen(7);
        long[][] a = AudioSyncSession.planNear(t, DUR, 3, 90000, 60000, 300000), b = AudioSyncSession.planNear(t, DUR, 3, 90000, 60000, 300000);
        assertArrayEquals(a[0], b[0]);
        assertTrue(a[0][0] >= 65000 && a[0][0] <= 5400000 / 25 + 30000);
        assertTrue(a[1][0] - a[0][0] > 90000);
        long[][] end = AudioSyncSession.planNear(t, DUR, 3, 90000, DUR - 100000, 300000);
        for (long[] w : end) assertTrue(w[0] + w[1] <= DUR);
    }

    @Test public void shiftedSubIsFoundWithThreeWindowsNearThePosition() throws Exception {
        Cue[] t = MotorAutoTest.gen(7);
        AudioSyncSession.NearStats st = new AudioSyncSession.NearStats();
        Result r = run(MotorAutoTest.shift(t, 3000), t, 60000, -1, st, false);
        assertTrue(r.accepted);
        assertEquals(3, r.windows);
        assertTrue(st.stage1Accepted);
        assertEquals(-3000 - new AudioAligner.Params().onsetLeadMs, r.rawOffsetMs, 150);
    }

    @Test public void correctSubIsNeverMoved() throws Exception {
        for (long seed = 1; seed <= 6; seed++) {
            Cue[] t = MotorAutoTest.gen(seed);
            AudioSyncSession.NearStats st = new AudioSyncSession.NearStats();
            Result r = run(t, t, 120000, -1, st, false);
            if (r != null && r.accepted) assertTrue("seed " + seed, Math.abs(r.rawOffsetMs) < 400);
        }
    }

    @Test public void partialResultWithTwoWindows() throws Exception {
        Cue[] t = MotorAutoTest.gen(7);
        AudioSyncSession.NearStats st = new AudioSyncSession.NearStats();
        Result r = run(MotorAutoTest.shift(t, 3000), t, 60000, 2, st, false);
        assertNotNull(r);
        assertEquals(2, r.windows);
    }

    @Test public void oneWindowGivesNoResult() throws Exception {
        Cue[] t = MotorAutoTest.gen(7);
        assertNull(run(t, t, 60000, 1, new AudioSyncSession.NearStats(), false));
    }
}
