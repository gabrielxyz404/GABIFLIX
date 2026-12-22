package io.github.gabrielxyz404.gabiflix.audiosync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import org.junit.Test;

/** a passagem de 48 kHz para 16 kHz não pode encolher nem atrasar o tempo (as fontes TrueHD perdiam 2,5 %) */
public class WavPcmTest {
    private static byte[] wav(int rate, short[] s, long dataSize) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] h = {'R','I','F','F',0,0,0,0,'W','A','V','E','f','m','t',' '};
        o.write(h, 0, h.length);
        le(o, 16, 4); le(o, 1, 2); le(o, 1, 2); le(o, rate, 4); le(o, rate * 2L, 4); le(o, 2, 2); le(o, 16, 2);
        o.write('d'); o.write('a'); o.write('t'); o.write('a'); le(o, dataSize, 4);
        for (short v : s) le(o, v & 0xffff, 2);
        return o.toByteArray();
    }
    private static void le(ByteArrayOutputStream o, long v, int n) { for (int i = 0; i < n; i++) o.write((int) (v >> (8 * i)) & 0xff); }
    private static short[] read(byte[] b) throws Exception { return WavPcm.read(new ByteArrayInputStream(b)); }

    @Test public void osCliquesFicamNoSegundoCerto() throws Exception {
        int secs = 20;
        short[] s = new short[48000 * secs];
        for (int k = 0; k < secs; k++) for (int i = 0; i < 480; i++) s[k * 48000 + i] = (short) (16000 * Math.sin(2 * Math.PI * 1000 * i / 48000.0));
        for (long size : new long[]{s.length * 2L, 0, 0xffffffffL}) {
            short[] r = read(wav(48000, s, size));
            assertEquals(16000 * secs, r.length);
            for (int k = 0; k < secs; k++) {
                int first = -1;
                for (int i = Math.max(0, k * 16000 - 200); i < k * 16000 + 400; i++) if (Math.abs(r[i]) > 4000) { first = i; break; }
                assertTrue("clique " + k + " em " + first, first >= 0 && Math.abs(first - k * 16000) <= 8);   // 0,5 ms
            }
        }
    }

    @Test public void ganhoEfiltro() throws Exception {
        assertEquals(10000, amp(tone(1000)), 150);
        assertEquals(10000, amp(tone(5000)), 400);
        assertTrue("11 kHz dobraria para 5 kHz", amp(tone(11000)) < 200);
    }
    private static short[] tone(double f) throws Exception {
        short[] s = new short[48000];
        for (int i = 0; i < s.length; i++) s[i] = (short) (10000 * Math.sin(2 * Math.PI * f * i / 48000));
        return read(wav(48000, s, s.length * 2L));
    }
    private static double amp(short[] r) { double e = 0; int n = 0; for (int i = 1000; i < r.length - 1000; i++) { e += (double) r[i] * r[i]; n++; } return Math.sqrt(2 * e / n); }

    @Test public void dezasseisKHzFicaIgualEcortadoNaoRebenta() throws Exception {
        short[] s = {1, -2, 3, -32768, 32767};
        org.junit.Assert.assertArrayEquals(s, read(wav(16000, s, 10)));
        assertEquals(0, read(new byte[0]).length);
        assertEquals(0, read(new byte[]{'R', 'I', 'F', 'F'}).length);
        assertEquals(0, read(wav(48000, new short[0], 0)).length);
        assertEquals(1, read(wav(48000, new short[]{5}, 2)).length);
    }
}
