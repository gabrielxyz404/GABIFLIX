package io.github.gabrielxyz404.gabiflix.audiosync;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

/**
 * Lê o WAV da captura (mono, s16) e devolve sempre 16 kHz. Sem Android (testado na JVM); gémeo de mac/Sources/AudioSync/AudioWavPcm.swift.
 *
 * Porquê 48 kHz no ficheiro: o libVLC converte a frequência bloco a bloco e arredonda cada bloco para baixo. Um bloco de TrueHD tem 40 amostras: a 16 kHz são
 * 13,33 e saem 13, ou seja, 2,5 % do tempo desaparece (medido: um som aos 50 s do filme ficava aos 48,75 s da janela) e o acerto das legendas comparava a
 * legenda com um áudio encolhido. A 48 kHz o libVLC não converte nada nessas fontes; a passagem a 16 kHz (3:1, com filtro) faz-se aqui, sobre o áudio seguido.
 */
public final class WavPcm {
    private WavPcm() {}

    /** a frequência pedida ao libVLC e os bytes por segundo do ficheiro (mono, 16 bits) */
    public static final int FILE_RATE = 48000, FILE_BYTES_PER_S = FILE_RATE * 2;

    private static final int HALF = 24, TAPS = 2 * HALF + 1;
    private static final float[] FIR = fir();

    /** passa-baixo (sinc com janela de Hamming) cortado a 7,2 kHz, com ganho 1 */
    private static float[] fir() {
        double fc = 7200.0 / FILE_RATE, sum = 0;
        double[] h = new double[TAPS];
        for (int i = 0; i < TAPS; i++) {
            int k = i - HALF;
            double s = k == 0 ? 2 * fc : Math.sin(2 * Math.PI * fc * k) / (Math.PI * k);
            h[i] = s * (0.54 + 0.46 * Math.cos(Math.PI * k / HALF));
            sum += h[i];
        }
        float[] f = new float[TAPS];
        for (int i = 0; i < TAPS; i++) f[i] = (float) (h[i] / sum);
        return f;
    }

    private static long le32(byte[] b, int p) { return (b[p] & 0xffL) | (b[p + 1] & 0xffL) << 8 | (b[p + 2] & 0xffL) << 16 | (b[p + 3] & 0xffL) << 24; }

    private static int readSome(InputStream in, byte[] b, int off, int len) throws IOException {
        int o = 0, n;
        while (o < len && (n = in.read(b, off + o, len - o)) > 0) o += n;
        return o;
    }

    private static void skip(InputStream in, long n) throws IOException {
        byte[] t = new byte[512];
        while (n > 0) { int r = in.read(t, 0, (int) Math.min(n, t.length)); if (r <= 0) throw new EOFException(); n -= r; }
    }

    /** o PCM a 16 kHz (vazio se não for um WAV com dados); lê aos bocados: nunca junta o ficheiro inteiro na memória */
    public static short[] read(InputStream in) throws IOException {
        byte[] h = new byte[12];
        if (readSome(in, h, 0, 12) < 12) return new short[0];
        int rate = 16000;
        byte[] c = new byte[8];
        try {
            while (readSome(in, c, 0, 8) == 8) {
                long sz = le32(c, 4);
                if (c[0] == 'd' && c[1] == 'a' && c[2] == 't' && c[3] == 'a') return data(in, rate, sz);
                if (c[0] == 'f' && c[1] == 'm' && c[2] == 't' && sz >= 16 && sz < 4096) {
                    byte[] f = new byte[(int) sz];
                    if (readSome(in, f, 0, f.length) < f.length) break;
                    rate = (int) le32(f, 4);
                    if ((sz & 1) == 1) skip(in, 1);
                } else skip(in, sz + (sz & 1));
            }
        } catch (EOFException e) { return new short[0]; }
        return new short[0];
    }

    /** size: o tamanho escrito no cabeçalho; 0 ou enorme = o ficheiro não foi fechado (vai até ao fim) */
    private static short[] data(InputStream in, int rate, long size) throws IOException {
        long left = size <= 0 || size >= 0x7fffff00L ? Long.MAX_VALUE : size;
        Out out = new Out();
        Decimator d = rate == FILE_RATE ? new Decimator(out) : null;
        byte[] b = new byte[32768];
        while (left > 1) {
            int n = readSome(in, b, 0, (int) Math.min(left, b.length)) & ~1;
            if (n <= 0) break;
            left -= n;
            for (int i = 0; i < n; i += 2) {
                short v = (short) ((b[i] & 0xff) | (b[i + 1] << 8));
                if (d != null) d.put(v); else out.add(v);
            }
        }
        if (d != null) d.finish();
        return Arrays.copyOf(out.s, out.n);
    }

    private static final class Out {
        short[] s = new short[65536];
        int n = 0;
        void add(short v) { if (n == s.length) s = Arrays.copyOf(s, n + n / 2); s[n++] = v; }
    }

    /** 3:1 com o filtro centrado: a amostra k da saída cai exatamente em cima da amostra 3k da entrada (sem atraso) */
    private static final class Decimator {
        private final Out out;
        private final float[] ring = new float[TAPS * 2];   // duplicado, para o filtro ler sempre seguido
        private int w = 0;
        private long in = 0;
        Decimator(Out out) { this.out = out; }
        void put(float v) {
            ring[w] = v; ring[w + TAPS] = v;
            w = w + 1 == TAPS ? 0 : w + 1;
            long center = in - HALF;
            in++;
            if (center >= 0 && center % 3 == 0) emit();
        }
        void finish() { long n = in; for (int i = 0; i < HALF && n > 0; i++) put(0f); }
        private void emit() {
            float a = 0f;
            for (int i = 0; i < TAPS; i++) a += FIR[i] * ring[w + i];
            int r = Math.round(a);
            out.add((short) (r > 32767 ? 32767 : r < -32768 ? -32768 : r));
        }
    }
}
