package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.Arrays;

/**
 * Peças de limpeza da probabilidade de fala (atrás da mesma flag do modo "diálogo"), todas em DSP puro e a 100 quadros/s como o resto do motor:
 *  1) {@link #centerWeight}: peso do centro por trama de 40 ms, w = clamp(E_M / (E_M + 2·E_S), 0,2, 1,0), E_M = Σ(L+R)², E_S = Σ(L−R)²;
 *  2) {@link #syllabic}: modulação silábica: PCM 16 kHz -> passa-banda 300–3400 Hz -> log-energia a 50 Hz (tramas de 20 ms) -> passa-banda 3–6 Hz -> retificar -> média de 120 ms;
 *  3) {@link #clean}: p_limpo = silero · w · min(1, m / m_p75), menos a média móvel local de 15 s;
 *  4) {@link #onsets}: max(0, p[n] − p[n−2]) e {@link #onsetMask}: trem de impulsos nos inícios das falas da legenda, suavizado ±120 ms.
 * Sem regex nem bibliotecas: porta 1:1 para Swift (mac/Sources/AudioSync/AudioDialogClean.swift).
 */
public final class DialogClean {
    private DialogClean() {}

    /** peso por quadro de 10 ms (cada trama de 40 ms vale para os 4 quadros dela); l e r a 16 kHz */
    public static float[] centerWeight(short[] l, short[] r, int n) {
        int frames = n / 160;
        float[] w = new float[frames];
        for (int f = 0; f < frames; f += 4) {
            double em = 0, es = 0;
            int a = f * 160, b = Math.min(n, a + 640);
            for (int i = a; i < b; i++) { double s = l[i] + r[i], d = l[i] - r[i]; em += s * s; es += d * d; }
            double v = em + es > 0 ? em / (em + 2.0 * es) : 1.0;
            float x = (float) Math.max(0.2, Math.min(1.0, v));
            for (int k = f; k < Math.min(frames, f + 4); k++) w[k] = x;
        }
        return w;
    }

    /** coeficientes de um biquad passa-banda (RBJ, ganho de pico 0 dB): {b0, b1, b2, a1, a2} já divididos por a0 */
    static double[] bandpass(double fs, double f0, double q) {
        double w0 = 2 * Math.PI * f0 / fs, alpha = Math.sin(w0) / (2 * q), c = Math.cos(w0);
        double a0 = 1 + alpha;
        return new double[]{alpha / a0, 0, -alpha / a0, -2 * c / a0, (1 - alpha) / a0};
    }

    static double[] biquad(double[] x, int n, double[] k) {
        double[] y = new double[n];
        double x1 = 0, x2 = 0, y1 = 0, y2 = 0;
        for (int i = 0; i < n; i++) {
            double v = k[0] * x[i] + k[1] * x1 + k[2] * x2 - k[3] * y1 - k[4] * y2;
            x2 = x1; x1 = x[i]; y2 = y1; y1 = v;
            y[i] = v;
        }
        return y;
    }

    /**
     * envelope silábico m a 100 quadros/s (mesmo comprimento que a probabilidade do VAD: n/160), sem normalizar. Em fluxo: o biquad de 300–3400 Hz corre amostra a amostra
     * e só a energia por trama de 20 ms é guardada (a memória é de n/320 doubles, não de n: 90 s de áudio = 36 KB e não 11 MB).
     */
    public static float[] syllabic(short[] pcm, int n) {
        int fr = n / 320;   // tramas de 20 ms = 50 Hz
        double[] k = bandpass(16000, Math.sqrt(300.0 * 3400.0), Math.sqrt(300.0 * 3400.0) / (3400.0 - 300.0));
        double[] e = new double[fr];
        double x1 = 0, x2 = 0, y1 = 0, y2 = 0;
        for (int t = 0; t < fr; t++) {
            double s = 0;
            for (int i = t * 320; i < t * 320 + 320; i++) {
                double xi = pcm[i] / 32768.0;
                double v = k[0] * xi + k[1] * x1 + k[2] * x2 - k[3] * y1 - k[4] * y2;
                x2 = x1; x1 = xi; y2 = y1; y1 = v;
                s += v * v;
            }
            e[t] = Math.log(1e-9 + s / 320.0);
        }
        double[] f2 = bandpass(50, Math.sqrt(3.0 * 6.0), Math.sqrt(3.0 * 6.0) / (6.0 - 3.0));
        double[] z = biquad(e, fr, f2);
        double[] m50 = new double[fr];
        for (int t = 0; t < fr; t++) m50[t] = Math.abs(z[t]);
        // média de 120 ms (6 amostras a 50 Hz), centrada
        double[] sm = new double[fr];
        for (int t = 0; t < fr; t++) {
            int a = Math.max(0, t - 3), b = Math.min(fr - 1, t + 2);
            double s = 0;
            for (int i = a; i <= b; i++) s += m50[i];
            sm[t] = s / (b - a + 1);
        }
        int n100 = n / 160;
        float[] m = new float[n100];
        for (int i = 0; i < n100; i++) {
            double pos = i * 0.5;   // quadro de 10 ms -> índice (fracionário) a 50 Hz
            int t0 = (int) Math.floor(pos);
            double fr0 = pos - t0;
            double a = sm[Math.min(fr - 1, t0)], b = sm[Math.min(fr - 1, t0 + 1)];
            m[i] = (float) (a * (1 - fr0) + b * fr0);
        }
        return m;
    }

    /** percentil 75 (índice por baixo) */
    static float p75(float[] m) {
        if (m.length == 0) return 0;
        float[] c = Arrays.copyOf(m, m.length);
        Arrays.sort(c);
        return c[(int) Math.min(c.length - 1, Math.floor(0.75 * (c.length - 1)))];
    }

    /**
     * p_limpo = silero · w · min(1, m/m_p75); wc e m podem ser null (peça desligada). Sem a média móvel: serve para o VAD binário e para o solve do motor.
     */
    public static float[] gate(float[] silero, float[] wc, float[] m) {
        int n = silero.length;
        float[] p = new float[n];
        float ref = m != null ? p75(m) : 0;
        for (int i = 0; i < n; i++) {
            double v = silero[i];
            if (wc != null && i < wc.length) v *= wc[i];
            if (m != null && ref > 1e-9f && i < m.length) v *= Math.min(1.0, m[i] / ref);
            p[i] = (float) v;
        }
        return p;
    }

    /** subtrai a média móvel local (centrada, janela de `winFrames` quadros; nas pontas, o que existe) */
    public static float[] subtractLocalMean(float[] p, int winFrames) {
        int n = p.length;
        double[] cs = new double[n + 1];
        for (int i = 0; i < n; i++) cs[i + 1] = cs[i] + p[i];
        float[] o = new float[n];
        int h = winFrames / 2;
        for (int i = 0; i < n; i++) {
            int a = Math.max(0, i - h), b = Math.min(n, i + h + 1);
            o[i] = (float) (p[i] - (cs[b] - cs[a]) / (b - a));
        }
        return o;
    }

    /** a limpeza inteira: gate + média móvel de 15 s */
    public static float[] clean(float[] silero, float[] wc, float[] m) { return subtractLocalMean(gate(silero, wc, m), 1500); }

    /** inícios de fala: max(0, p[n] − p[n−2]) */
    public static float[] onsets(float[] p) {
        float[] o = new float[p.length];
        for (int i = 2; i < p.length; i++) o[i] = Math.max(0f, p[i] - p[i - 2]);
        return o;
    }

    /** trem de impulsos nos inícios das falas da legenda, a 10 ms, suavizado por um triângulo de ±120 ms; `lenFrames` quadros */
    public static float[] onsetMask(Cue[] cues, int lenFrames) {
        float[] m = new float[lenFrames];
        for (Cue c : cues) {
            if (!c.speech) continue;
            int i0 = (int) Math.round(c.startMs / 10.0);
            for (int k = -12; k <= 12; k++) {
                int i = i0 + k;
                if (i >= 0 && i < lenFrames) m[i] += (float) (1.0 - Math.abs(k) / 12.0);
            }
        }
        return m;
    }
}
