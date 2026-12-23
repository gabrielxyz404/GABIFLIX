package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Arrays;

public class SkipMarksTest {
    private static final long LEN = 45 * 60_000L;
    private static String of(String[] n, long[] s, long len, long[] audio) { long[][] m = SkipMarks.of(n, s, len, audio); return Arrays.toString(m[0]) + " " + Arrays.toString(m[1]); }

    @Test public void capitulosComNome() {
        assertEquals("[0, 60000] [60000, 130000]", of(new String[]{"Recap", "Intro", "Part 1"}, new long[]{0, 60_000, 130_000}, LEN, null));
        assertEquals("[0, 60000] [200000, 260000]", of(new String[]{"Previously on Lost", "Prologue", "Opening Credits", "A"}, new long[]{0, 60_000, 200_000, 260_000}, LEN, null));   // a cena do meio não se salta
        assertEquals("null [30000, 90000]", of(new String[]{"A", "Abertura", "B"}, new long[]{0, 30_000, 90_000}, LEN, null));
    }

    @Test public void oCapituloMandaNoSom_eSemCapituloValeOSom() {
        long[] som = {31_000, 88_000};
        assertEquals("null [30000, 90000]", of(new String[]{"A", "OP", "B"}, new long[]{0, 30_000, 90_000}, LEN, som));
        assertEquals("null [31000, 88000]", of(new String[]{"Chapter 1", "Chapter 2"}, new long[]{0, 300_000}, LEN, som));
        assertEquals("null [31000, 88000]", of(null, null, LEN, som));
    }

    @Test public void naoSaltaOQuePodeSerHistoria() {
        assertEquals("null null", of(new String[]{"Intro", "B"}, new long[]{0, 400_000}, LEN, null));              // 6 min 40 s: é o prólogo
        assertEquals("null null", of(new String[]{"A", "Intro", "B"}, new long[]{0, 30 * 60_000, 31 * 60_000}, LEN, null));   // a meio do episódio
        assertEquals("null null", of(new String[]{"Introducing Joe", "Operation", "The Recapture", "Z"}, new long[]{0, 60_000, 120_000, 180_000}, LEN, null));
        assertEquals("null null", of(new String[]{"Intro"}, new long[]{0}, LEN, null));                            // sem fim conhecido
        assertEquals("null null", of(new String[]{"Intro", "B"}, new long[]{0, 60_000}, 3 * 60_000, null));
    }

    @Test public void capitulosLidosDoMkv() {
        final byte[] f = java.util.Base64.getDecoder().decode(MKV);
        Object[] r = EmbeddedSubs.chapters(new EmbeddedSubs.Src() {
            @Override public byte[] read(long pos, int len) { return pos >= f.length ? null : Arrays.copyOfRange(f, (int) pos, (int) Math.min(f.length, pos + len)); }
            @Override public String failure() { return ""; }
            @Override public void close() {}
        });
        assertArrayEquals(new String[]{"Recap", "Intro", "Episódio", "End Credits"}, (String[]) r[0]);
        assertArrayEquals(new long[]{0, 62_500, 150_000, 2_400_000}, (long[]) r[1]);
        assertNull(EmbeddedSubs.chapters(new EmbeddedSubs.Src() {
            @Override public byte[] read(long pos, int len) { return new byte[]{0, 0, 0, 32, 'f', 't', 'y', 'p', 0, 0, 0, 0, 0, 0, 0, 0}; }   // MP4
            @Override public String failure() { return ""; }
            @Override public void close() {}
        }));
    }

    /** 1 imagem preta com 4 capítulos (ffmpeg) */
    private static final String MKV = "GkXfo6NChoEBQveBAULygQRC84EIQoKIbWF0cm9za2FCh4EEQoWBAhhTgGcBAAAAAAADDRFNm3TPv4SZepyTTbuLU6uEFUmpZlOsgaFNu4tTq4QWVK5rU6yB8U27jFOrhBBDp3BTrIIBgk27jFOrhB" +
            "JUw2dTrIICMU27jFOrhBxTu2tTrIIC8ewBAAAAAAAARAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAFUmpZsu/hK/xtckq" +
            "17GDD0JATYCNTGF2ZjYwLjE2LjEwMFdBjUxhdmY2MC4xNi4xMDBzpJBURf+Bt78GIOBKc6RV3OgCRImIQI9AAAAAAAAWVK5rQIu/hHkfdziuAQAAAAAAAHzXgQFzxYh0gHipG5V9XpyBACK1nIN1bm" +
            "SIgQCDgQEj44OEO5rKAIaPVl9NUy9WRlcvRk9VUkND4ImwgRC6gRCagQJV7oEA7AEAAAAAAAACAABjoqgoAAAAEAAAABAAAAABABgARkZWMQADAAAAAAAAAAAAAAAAAAAAAAAAEEOncECpv4SvGMK/" +
            "RbkBAAAAAAAAmUXbgQG2nXPEgQGRgQCShQ6NSlEAgI2FhVJlY2FwQ3yDdW5ktqFzxIECkYUOjUpRAJKFIuyyXACAjYWFSW50cm9DfIN1bmS2pnPEgQORhSLsslwAkoYCLsslwACAkYWJRXBpc8OzZG" +
            "lvQ3yDdW5ktqlzxIEEkYYCLsslwACShgJGE5yoAICThYtFbmQgQ3JlZGl0c0N8g3VuZBJUw2dAgL+Ef3hlqnNzoGPAgGfImkWjh0VOQ09ERVJEh41MYXZmNjAuMTYuMTAwc3PUY8CLY8WIdIB4qRuV" +
            "fV5nyJ9Fo4dFTkNPREVSRIeSTGF2YzYwLjMxLjEwMiBmZnYxZ8ihRaOIRFVSQVRJT05Eh5MwMDowMDowMS4wMDAwMDAwMDAAH0O2dbW/hLhwdbrngQCjqoEAAID0x1cxqejpdxABfHD9oghrtWptAN" +
            "K//n////gAPSV8//+fv+//+BxTu2uXv4QAp5X/u4+zgQC3iveBAfGCArfwgQk=";
}
