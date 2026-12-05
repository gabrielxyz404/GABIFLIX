package io.github.gabrielxyz404.gabiflix.audiosync;

import static org.junit.Assert.*;

import org.junit.Test;

/** evidência do refino por inícios de fala (revisão independente, achado 7): pico, segundo máximo e concordância entre janelas. O mesmo cálculo em Swift (mac-audio-paridade). */
public class OnsetGateTest {
    /** janela de 90 s sem fala, com um início de fala a `d` ms depois de cada cue (800 ms de fala) */
    static Window win(long startMs, Cue[] cues, long d) {
        float[] p = new float[9000];
        for (Cue c : cues) {
            long t = c.startMs + d - startMs;
            if (t < 0) continue;
            for (long i = t / 10; i < Math.min(9000, (t + 800) / 10); i++) p[(int) i] = 0.9f;
        }
        return new Window(startMs, p);
    }

    static Cue[] cues(long first, int n) {
        Cue[] c = new Cue[n];
        for (int k = 0; k < n; k++) c[k] = new Cue(first + 3000L * k, first + 3000L * k + 1500, 20, true);
        return c;
    }

    static Cue[] both() {
        Cue[] a = cues(10_000, 4), b = cues(110_000, 4), r = new Cue[8];
        System.arraycopy(a, 0, r, 0, 4); System.arraycopy(b, 0, r, 4, 4);
        return r;
    }

    @Test public void agreeingWindowsGiveEvidence() {
        Cue[] c = both();
        double[] on = AudioAligner.onsetCorr(c, new Window[]{win(0, c, 300), win(100_000, c, 300)}, 1.0, 0, new AudioAligner.Params());
        assertEquals(8, (int) on[0]);
        assertEquals(300, on[1], 20);
        assertTrue("pico " + on[3], on[3] >= Math.max(4, 0.35 * on[0]));
        assertTrue("pico " + on[3] + " segundo " + on[4], on[3] >= 2 * on[4]);
        assertEquals(2, (int) on[5]);
        assertTrue("dispersão " + on[6], on[6] <= 120);
    }

    @Test public void windowsThatDisagreeAreDetected() {
        Cue[] c = both();
        double[] on = AudioAligner.onsetCorr(c, new Window[]{win(0, c, 100), win(100_000, c, 500)}, 1.0, 0, new AudioAligner.Params());
        assertEquals(2, (int) on[5]);
        assertTrue("dispersão " + on[6], on[6] > 120);
    }

    @Test public void oneWindowHasNothingToCompare() {
        Cue[] c = both();
        double[] on = AudioAligner.onsetCorr(c, new Window[]{win(0, c, 300)}, 1.0, 0, new AudioAligner.Params());
        assertTrue((int) on[5] < 2);
        assertEquals(0, on[6], 1e-9);   // uma só janela: nada para comparar (a exigência de 2 janelas é onsetMinWins)
    }

    @Test public void noOnsetsMeansNoPeak() {
        Cue[] c = both();
        double[] on = AudioAligner.onsetCorr(c, new Window[]{new Window(0, new float[9000]), new Window(100_000, new float[9000])}, 1.0, 0, new AudioAligner.Params());
        assertEquals(0, on[3], 1e-9);
    }
}
