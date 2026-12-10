package io.github.gabrielxyz404.gabiflix.audiorange;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;

/** WAV s16le mono: conta amostras e corta (o descodificador devolve o mini-ficheiro inteiro; a janela pedida sai daqui, à amostra). */
public final class Wav {
    private Wav() { }

    /** posição e tamanho (bytes) do bloco "data" */
    public static long[] dataChunk(File f) throws IOException {
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            long fl = r.length();
            long p = 12;
            byte[] h = new byte[8];
            while (p + 8 <= fl) {
                r.seek(p);
                r.readFully(h);
                long sz = (h[4] & 0xffL) | (h[5] & 0xffL) << 8 | (h[6] & 0xffL) << 16 | (h[7] & 0xffL) << 24;
                p += 8;
                if (h[0] == 'd' && h[1] == 'a' && h[2] == 't' && h[3] == 'a') {
                    if (sz == 0 || sz == 0xFFFFFFFFL || p + sz > fl) sz = fl - p;   // cabeçalho de fluxo (tamanho desconhecido): vale o ficheiro
                    return new long[]{p, sz};
                }
                p += sz + (sz & 1);
            }
        }
        return new long[]{44, 0};
    }

    public static long samples(File f) throws IOException { return dataChunk(f)[1] / 2; }

    /**
     * grava em `out` as amostras [skip, skip+count) de `in` (16 kHz mono s16). skip < 0 acrescenta silêncio no início; count < 0 = até ao fim.
     * @return quantas amostras ficaram
     */
    public static long cut(File in, File out, long skip, long count) throws IOException {
        long[] d = dataChunk(in);
        long total = d[1] / 2;
        long from = Math.max(0, skip), pad = Math.max(0, -skip);
        long avail = Math.max(0, total - from);
        long n = count < 0 ? avail + pad : Math.min(avail + pad, count);
        long fromData = Math.max(0, n - pad);
        try (FileInputStream fi = new FileInputStream(in); OutputStream os = new java.io.BufferedOutputStream(new FileOutputStream(out), 1 << 16)) {
            writeHeader(os, n);
            for (long i = 0; i < Math.min(pad, n); i++) { os.write(0); os.write(0); }
            long skipBytes = d[0] + from * 2;
            long left = fi.skip(skipBytes);
            while (left < skipBytes) { long k = fi.skip(skipBytes - left); if (k <= 0) break; left += k; }
            byte[] b = new byte[1 << 16];
            long want = fromData * 2;
            while (want > 0) {
                int r = fi.read(b, 0, (int) Math.min(b.length, want));
                if (r <= 0) break;
                os.write(b, 0, r);
                want -= r;
            }
        }
        return n;
    }

    static void writeHeader(OutputStream os, long samples) throws IOException {
        long dl = samples * 2;
        byte[] h = new byte[44];
        put(h, 0, "RIFF"); le32(h, 4, 36 + dl); put(h, 8, "WAVE"); put(h, 12, "fmt "); le32(h, 16, 16);
        h[20] = 1; h[22] = 1; le32(h, 24, 16000); le32(h, 28, 32000); h[32] = 2; h[34] = 16;
        put(h, 36, "data"); le32(h, 40, dl);
        os.write(h);
    }

    private static void put(byte[] b, int o, String s) { for (int i = 0; i < s.length(); i++) b[o + i] = (byte) s.charAt(i); }
    private static void le32(byte[] b, int o, long v) { for (int i = 0; i < 4; i++) b[o + i] = (byte) (v >>> (8 * i)); }

    /** grava amostras s16 16 kHz mono num WAV */
    public static void writeWav(File f, short[] s) throws IOException {
        try (OutputStream os = new java.io.BufferedOutputStream(new FileOutputStream(f))) {
            writeHeader(os, s.length);
            byte[] b = new byte[s.length * 2];
            for (int i = 0; i < s.length; i++) { b[2 * i] = (byte) s[i]; b[2 * i + 1] = (byte) (s[i] >> 8); }
            os.write(b);
        }
    }

    /** lê o WAV (s16 mono) para short[] */
    public static short[] read(File f) throws IOException {
        long[] d = dataChunk(f);
        int n = (int) (d[1] / 2);
        short[] s = new short[n];
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            r.seek(d[0]);
            byte[] b = new byte[n * 2];
            r.readFully(b);
            for (int i = 0; i < n; i++) s[i] = (short) ((b[2 * i] & 0xff) | (b[2 * i + 1] << 8));
        }
        return s;
    }

    /**
     * correlação normalizada entre a e b e o desvio (amostras) que a maximiza dentro de ±maxLag (b[i+lag] ~ a[i]); só para provas e para o registo.
     * @return {correlação em lag 0, melhor correlação, melhor lag}
     */
    public static double[] xcorr(short[] a, short[] b, int maxLag) {
        double best = -2; int bl = 0; double at0 = 0;
        for (int lag = -maxLag; lag <= maxLag; lag++) {
            double sab = 0, saa = 0, sbb = 0;
            int i0 = Math.max(0, -lag), i1 = Math.min(a.length, b.length - lag);
            for (int i = i0; i < i1; i++) { double x = a[i], y = b[i + lag]; sab += x * y; saa += x * x; sbb += y * y; }
            double c = saa > 0 && sbb > 0 ? sab / Math.sqrt(saa * sbb) : 0;
            if (lag == 0) at0 = c;
            if (c > best) { best = c; bl = lag; }
        }
        return new double[]{at0, best, bl};
    }
}
