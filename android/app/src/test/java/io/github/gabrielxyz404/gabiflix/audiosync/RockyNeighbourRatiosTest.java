package io.github.gabrielxyz404.gabiflix.audiosync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Razões vizinhas (25/23,976 x 25/24, que diferem 0,1 %: ~5 s no fim do filme). Vetor SINTÉTICO com os números das janelas de um relatório (ficheiro de 5490 s):
 * a convenção do motor é atraso(t) = beta + alfa*t com alfa = 1 - 1/escala (t = tempo do vídeo), e nela as janelas com z alto ficam na reta de 25/23,976 (deslocamento ~0,5 s),
 * não na de 25/24 (que deixaria 2 a 4 s de resíduo). Prova que a candidata certa tem apoio e a vizinha não, e que o resíduo do relatório já é o da escala escolhida.
 */
public class RockyNeighbourRatiosTest {
    static final long DUR = 5_490_000L;

    static Result.Win win(double centerS, double delayMs, double z, boolean confident) {
        Result.Win w = new Result.Win();
        w.centerMs = centerS * 1000;
        w.startMs = (long) ((centerS - 45) * 1000);
        w.delayMs = delayMs;
        w.z = z;
        w.speech = true;
        w.confident = confident;
        w.ncc = confident ? 0.40 : 0.20;
        w.second = confident ? 0.20 : 0.15;
        return w;
    }

    static Result.Win[] rocky() {
        return new Result.Win[]{win(585, 24449, 4.7, true), win(1090, 44987, 2.4, false), win(2190, 90230, 3.2, false), win(2825, 116173, 6.1, true), win(4240, 181281, 1.8, false),
                win(4790, 197358, 2.7, false), win(3700, 155592, 4.7, false), win(1680, 69739, 3.0, false), win(2290, 101955, 1.5, false)};
    }

    @Test public void theStrongWindowsSupportTheNearestRatioAndNotItsNeighbour() {
        AudioAligner.Params P = new AudioAligner.Params();
        Result.Win[] ws = rocky();
        double[] cands = AudioAligner.candidateScales(ws, P);
        boolean has2523976 = false, has2524 = false;
        for (double c : cands) { if (Math.abs(c - 25.0 / 23.976) < 1e-9) has2523976 = true; if (Math.abs(c - 25.0 / 24.0) < 1e-9) has2524 = true; }
        assertTrue("25/23,976 é candidata", has2523976);
        assertTrue("25/24 é candidata (vizinha)", has2524);
        double[] s1 = AudioAligner.candidateSupport(ws, 25.0 / 23.976, DUR, P, new boolean[ws.length]);
        assertNotNull("25/23,976 tem apoio nas janelas medidas em busca larga", s1);
        assertEquals(6, s1[1], 0);
        assertEquals("deslocamento ~0,5 s (o do ajuste grosso: 503 ms)", 507, s1[0], 60);
        assertNull("25/24 não tem apoio: as janelas fortes ficariam a 2-4 s da reta", AudioAligner.candidateSupport(ws, 25.0 / 24.0, DUR, P, new boolean[ws.length]));
    }

    @Test public void the25over24LineIsChosenWhenThatIsWhatTheWindowsMeasure() {
        // o mesmo desenho de janelas (2 fortes, o resto fraco e com ruído de vários segundos), mas sobre a reta de 25/24 com deslocamento 0
        AudioAligner.Params P = new AudioAligner.Params();
        double al = AudioAligner.alphaOf(25.0 / 24.0);
        double[] c = {585, 1090, 2190, 2825, 4240, 4790, 3700, 1680, 2290};
        double[] z = {4.7, 2.4, 3.2, 6.1, 1.8, 2.7, 4.7, 3.0, 1.5};
        double[] noise = {40, -300, 200, -60, 6500, -250, 3100, 150, 7000};
        Result.Win[] ws = new Result.Win[c.length];
        for (int i = 0; i < c.length; i++) ws[i] = win(c[i], al * c[i] * 1000 + noise[i], z[i], i == 0 || i == 3);
        double[] s24 = AudioAligner.candidateSupport(ws, 25.0 / 24.0, DUR, P, new boolean[ws.length]);
        assertNotNull(s24);
        assertEquals(0, s24[0], 400);
        // a vizinha pode ter algum apoio (os trechos do meio coincidem), mas nunca tanto, e com um deslocamento absurdo (> 1 s): a re-medição em volta dela é que decide
        double[] s23 = AudioAligner.candidateSupport(ws, 25.0 / 23.976, DUR, P, new boolean[ws.length]);
        assertTrue(s23 == null || (s23[1] < s24[1] && Math.abs(s23[0]) > 1000));
    }

    @Test public void reportedResidualIsTheOneOfTheChosenScale() {
        AudioAligner.Params P = new AudioAligner.Params();
        Result R = new Result();
        R.scale = 1.042709; R.offsetMs = 503; R.scaleKnown = true;
        AudioAligner.driftFromWins(R, null, null, rocky(), DUR, P);
        assertFalse("só 2 janelas confiáveis: sem prova", R.driftScale);
        assertTrue("residuo_sem_escala continua enorme", R.unitResMs > 30_000);
        assertTrue("residuo_ms é o da escala escolhida (antes saía igual ao sem escala): " + R.driftResMs, R.driftResMs < 1000);
    }

    @Test public void noRatioIsSupportedByRandomWindows() {
        AudioAligner.Params P = new AudioAligner.Params();
        java.util.Random rnd = new java.util.Random(3);
        for (int t = 0; t < 300; t++) {
            Result.Win[] ws = new Result.Win[9];
            for (int i = 0; i < ws.length; i++) ws[i] = win(300 + i * 550, (rnd.nextDouble() * 2 - 1) * 200_000, 2.5 + rnd.nextDouble() * 3, false);
            for (double k : AudioAligner.candidateScales(ws, P)) assertNull("janelas aleatórias #" + t, AudioAligner.candidateSupport(ws, k, DUR, P, new boolean[ws.length]));
        }
    }
}
