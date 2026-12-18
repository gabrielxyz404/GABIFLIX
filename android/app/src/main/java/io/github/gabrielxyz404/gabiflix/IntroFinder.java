package io.github.gabrielxyz404.gabiflix;

import io.github.gabrielxyz404.gabiflix.audiosync.Fft;

/**
 * «Saltar abertura» sem servidor: a abertura é o pedaço de áudio que se REPETE no início dos episódios da mesma série.
 * Impressão digital do áudio (PCM mono 16 kHz) a cada 100 ms: 32 bits, cada um diz se a diferença de energia entre duas bandas vizinhas
 * (300 Hz-3,4 kHz, escala de mel) subiu ou desceu em relação ao quadro anterior (o método de Haitsma-Kalker, o mesmo do Chromaprint):
 * não muda com o volume nem com a compressão. Depois procura-se o trecho comum mais longo (diagonal com quadros parecidos, com pequenas falhas).
 * Java puro (testado no computador).
 */
final class IntroFinder {
    private IntroFinder() {}

    static final int RATE = 16000, HOP = 1600, WIN = 4096, BANDS = 33;
    static final double FRAME_S = HOP / (double) RATE;
    /** quadro em silêncio: não conta nem a favor nem contra (dois silêncios não são a mesma abertura) */
    static final int SILENT = 0;
    /** média de bits diferentes (de 32), em 2 s, até onde o trecho conta como igual (ao acaso dá ~16) */
    static final double MAX_BITS = 10.5;
    static final int SMOOTH = 20;
    /** falha tolerada dentro de um trecho comum (quadros) */
    static final int MAX_GAP = 12;
    static final int MIN_INTRO_FRAMES = 150, MAX_INTRO_FRAMES = 1500;   // 15 s .. 150 s

    /** a impressão; quadros em silêncio ficam com o valor SILENT e a máscara a false */
    static final class Print {
        final int[] bits; final boolean[] valid;
        Print(int n) { bits = new int[n]; valid = new boolean[n]; }
        int size() { return bits.length; }
    }

    static Print print(short[] pcm) {
        int n = pcm.length < WIN ? 0 : (pcm.length - WIN) / HOP + 1;
        Print p = new Print(n);
        Fft fft = new Fft(WIN);
        double[] win = new double[WIN];
        for (int i = 0; i < WIN; i++) win[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / (WIN - 1));
        int[] edge = new int[BANDS + 1];
        double mLo = mel(300), mHi = mel(3400);
        for (int b = 0; b <= BANDS; b++) edge[b] = (int) Math.round(hz(mLo + (mHi - mLo) * b / BANDS) * WIN / RATE);
        double[] re = new double[WIN], im = new double[WIN], prev = new double[BANDS], cur = new double[BANDS];
        boolean havePrev = false;
        for (int f = 0; f < n; f++) {
            int o = f * HOP;
            double energy = 0;
            for (int i = 0; i < WIN; i++) { double v = pcm[o + i] / 32768.0; energy += v * v; re[i] = v * win[i]; im[i] = 0; }
            fft.transform(re, im, false);
            for (int b = 0; b < BANDS; b++) {
                double s = 1e-12;
                for (int k = edge[b]; k < Math.max(edge[b] + 1, edge[b + 1]); k++) s += re[k] * re[k] + im[k] * im[k];
                cur[b] = Math.log(s);
            }
            boolean loud = energy / WIN > 1e-6;   // ~ -60 dBFS
            int bits = 0;
            if (havePrev) for (int b = 0; b < 32; b++) if ((cur[b] - cur[b + 1]) - (prev[b] - prev[b + 1]) > 0) bits |= 1 << b;
            p.bits[f] = loud ? bits : SILENT;
            p.valid[f] = loud && havePrev;
            System.arraycopy(cur, 0, prev, 0, BANDS);
            havePrev = true;
        }
        return p;
    }

    private static double mel(double hz) { return 2595 * Math.log10(1 + hz / 700); }
    private static double hz(double mel) { return 700 * (Math.pow(10, mel / 2595) - 1); }

    /** um trecho comum: começa em aStart (quadros) em A e em bStart em B, com len quadros */
    static final class Match {
        int aStart, bStart, len, hits;
        double aStartS() { return aStart * FRAME_S; }
        double aEndS() { return (aStart + len) * FRAME_S; }
        double bStartS() { return bStart * FRAME_S; }
        double bEndS() { return (bStart + len) * FRAME_S; }
        @Override public String toString() { return String.format(java.util.Locale.ROOT, "A %.1f-%.1f s, B %.1f-%.1f s (%d/%d quadros iguais)", aStartS(), aEndS(), bStartS(), bEndS(), hits, len); }
    }

    /** o trecho comum mais longo (≥ minFrames, com ≥ 60 % de quadros iguais); null = não há */
    static Match common(Print a, Print b, int minFrames) {
        Match best = null;
        int na = a.size(), nb = b.size();
        for (int d = -(na - 1); d < nb; d++) {   // diagonal: j = i + d
            int i0 = Math.max(0, -d), i1 = Math.min(na, nb - d);
            if (i1 - i0 < minFrames) continue;
            int L = i1 - i0;
            // distância média em janelas de 2 s (só quadros com som nos dois lados)
            double[] cnt = new double[L + 1], sum = new double[L + 1];
            for (int k = 0; k < L; k++) {
                int i = i0 + k;
                boolean v = a.valid[i] && b.valid[i + d];
                cnt[k + 1] = cnt[k] + (v ? 1 : 0);
                sum[k + 1] = sum[k] + (v ? Integer.bitCount(a.bits[i] ^ b.bits[i + d]) : 0);
            }
            int runStart = -1, lastHit = -1, hits = 0;
            for (int k = 0; k <= L; k++) {
                boolean hit = false;
                if (k < L) {
                    int lo = Math.max(0, k - SMOOTH / 2), hi = Math.min(L, k + SMOOTH / 2);
                    double c = cnt[hi] - cnt[lo];
                    hit = c >= SMOOTH * 0.5 && (sum[hi] - sum[lo]) / c <= MAX_BITS && a.valid[i0 + k] && b.valid[i0 + k + d];
                }
                if (hit) {
                    if (runStart < 0) { runStart = k; hits = 0; }
                    lastHit = k; hits++;
                } else if (runStart >= 0 && (k == L || k - lastHit > MAX_GAP)) {
                    int len = lastHit - runStart + 1;
                    if (len >= minFrames && hits >= len * 0.6 && (best == null || len > best.len)) {
                        best = new Match(); best.aStart = i0 + runStart; best.bStart = i0 + runStart + d; best.len = len; best.hits = hits;
                    }
                    runStart = -1;
                }
            }
        }
        if (best != null && best.len > MAX_INTRO_FRAMES) return null;   // mais de 2,5 min igual = o mesmo ficheiro/episódio, não uma abertura
        return best;
    }

    /** o pedaço [from, from+len) da impressão (a abertura guardada) */
    static Print slice(Print p, int from, int len) {
        Print s = new Print(len);
        System.arraycopy(p.bits, from, s.bits, 0, len);
        System.arraycopy(p.valid, from, s.valid, 0, len);
        return s;
    }

    /** guarda/lê a impressão (para a abertura da série): bits em hexadecimal, silêncio = "-" */
    static String encode(Print p) {
        StringBuilder sb = new StringBuilder(p.size() * 9);
        for (int i = 0; i < p.size(); i++) { if (i > 0) sb.append(','); sb.append(p.valid[i] ? Integer.toHexString(p.bits[i]) : "-"); }
        return sb.toString();
    }
    static Print decode(String s) {
        String[] t = s.isEmpty() ? new String[0] : s.split(",");
        Print p = new Print(t.length);
        for (int i = 0; i < t.length; i++) if (!t[i].equals("-")) { p.bits[i] = (int) Long.parseLong(t[i], 16); p.valid[i] = true; }
        return p;
    }
}
