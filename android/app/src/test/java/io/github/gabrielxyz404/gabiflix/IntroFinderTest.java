package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.*;

import java.util.Random;
import org.junit.Test;

public class IntroFinderTest {
    /** "música": acordes que mudam a cada 0,4 s, com volume a variar */
    static void music(short[] out, int from, int len, long seed, double gain) {
        Random r = new Random(seed);
        double f1 = 0, f2 = 0, f3 = 0;
        double[] drum = new double[6400];   // bateria: um golpe de ruído que cai depressa no início de cada acorde
        for (int i = 0; i < 1600; i++) drum[i] = r.nextGaussian() * Math.exp(-i / 300.0);
        for (int i = 0; i < len; i++) {
            if (i % 6400 == 0) { f1 = 200 + r.nextInt(800); f2 = f1 * (1.2 + r.nextDouble()); f3 = 1500 + r.nextInt(1500); }
            double t = i / 16000.0;
            double v = 0;
            for (int h = 1; h <= 8; h++) v += (0.3 * Math.sin(2 * Math.PI * f1 * h * t) + 0.2 * Math.sin(2 * Math.PI * f2 * h * t)) / h;   // instrumentos com harmónicos
            v = v * 0.5 + 0.1 * Math.sin(2 * Math.PI * f3 * t) + 0.15 * drum[i % 6400];
            out[from + i] = (short) Math.max(-32767, Math.min(32767, v * gain * 32767));
        }
    }
    static void noise(short[] out, int from, int len, long seed) {   // "fala"/cena: ruído com envolvente
        Random r = new Random(seed);
        for (int i = 0; i < len; i++) out[from + i] = (short) (r.nextGaussian() * 3000 * (0.5 + 0.5 * Math.sin(i / 3000.0)));
    }
    static void hiss(short[] pcm, long seed) { Random r = new Random(seed); for (int i = 0; i < pcm.length; i++) pcm[i] = (short) Math.max(-32767, Math.min(32767, pcm[i] + r.nextGaussian() * 300)); }

    /** episódio: cena inicial (coldS) + abertura (introS, a mesma música) + resto */
    static short[] episode(double coldS, double introS, double totalS, long seed, double gain) {
        short[] p = new short[(int) (totalS * 16000)];
        int c = (int) (coldS * 16000), in = (int) (introS * 16000);
        noise(p, 0, c, seed * 100);
        music(p, c, in, 42, gain);
        noise(p, c + in, p.length - c - in, seed * 100 + 1);
        hiss(p, seed + 7);
        return p;
    }

    @Test public void findsSharedOpeningAtDifferentPlaces() {
        short[] e1 = episode(95, 40, 240, 1, 1.0), e2 = episode(20, 40, 240, 2, 0.6);   // outra posição e outro volume
        IntroFinder.Match m = IntroFinder.common(IntroFinder.print(e1), IntroFinder.print(e2), IntroFinder.MIN_INTRO_FRAMES);
        assertNotNull(m);
        assertEquals(95, m.aStartS(), 1.5); assertEquals(135, m.aEndS(), 1.5);
        assertEquals(20, m.bStartS(), 1.5); assertEquals(60, m.bEndS(), 1.5);
    }

    @Test public void storedOpeningIsFoundInAThirdEpisode() {
        short[] e1 = episode(95, 40, 240, 1, 1.0), e2 = episode(20, 40, 240, 2, 1.0), e3 = episode(0, 40, 200, 3, 0.8);
        IntroFinder.Print p1 = IntroFinder.print(e1);
        IntroFinder.Match m = IntroFinder.common(p1, IntroFinder.print(e2), IntroFinder.MIN_INTRO_FRAMES);
        IntroFinder.Print intro = IntroFinder.decode(IntroFinder.encode(IntroFinder.slice(p1, m.aStart, m.len)));
        IntroFinder.Match m3 = IntroFinder.common(IntroFinder.print(e3), intro, IntroFinder.MIN_INTRO_FRAMES);
        assertNotNull(m3);
        assertEquals(0, m3.aStartS(), 1.5); assertEquals(40, m3.aEndS(), 1.5);
    }

    @Test public void openingOffTheFrameGridIsStillFound() {   // 95,037 s e 20,061 s: não cai certo nos quadros de 100 ms
        short[] e1 = episode(95.037, 40, 240, 1, 1.0), e2 = episode(20.061, 40, 240, 2, 0.7);
        IntroFinder.Match m = IntroFinder.common(IntroFinder.print(e1), IntroFinder.print(e2), IntroFinder.MIN_INTRO_FRAMES);
        assertNotNull(m);
        assertEquals(95, m.aStartS(), 1.5); assertEquals(135, m.aEndS(), 1.5);
        assertEquals(20, m.bStartS(), 1.5);
    }

    @Test public void differentEpisodesWithoutOpeningGiveNothing() {
        short[] e1 = new short[240 * 16000], e2 = new short[240 * 16000];
        noise(e1, 0, e1.length, 11); noise(e2, 0, e2.length, 12);
        music(e1, 50 * 16000, 30 * 16000, 5, 1); music(e2, 90 * 16000, 30 * 16000, 6, 1);   // músicas diferentes
        assertNull(IntroFinder.common(IntroFinder.print(e1), IntroFinder.print(e2), IntroFinder.MIN_INTRO_FRAMES));
    }

    @Test public void silenceIsNotAnOpening() {
        short[] e1 = new short[120 * 16000], e2 = new short[120 * 16000];
        noise(e1, 0, 20 * 16000, 1); noise(e2, 100 * 16000, 20 * 16000, 2);
        assertNull(IntroFinder.common(IntroFinder.print(e1), IntroFinder.print(e2), IntroFinder.MIN_INTRO_FRAMES));
    }
}
