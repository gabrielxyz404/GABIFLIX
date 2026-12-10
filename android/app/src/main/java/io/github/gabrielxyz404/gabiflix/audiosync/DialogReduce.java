package io.github.gabrielxyz404.gabiflix.audiosync;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/**
 * Redução do áudio capturado para o canal de diálogo (modo "diálogo" da captura; desligado por omissão). Em vez do mono que o libVLC faz (mistura todos os
 * canais com ganhos fixos: música e efeitos entram com o mesmo peso que a voz), a captura traz o layout nativo da faixa e a redução faz-se aqui:
 *  - 1 canal: igual;
 *  - 3 ou mais canais COM central (5.1, 5.0, 7.1, 3.0): fica com o C (menos {@link Params#centerLR} de (L+R)/2); se o C estiver mudo em relação a L/R
 *    ({@link Params#silentCenterDb}: mistura sem diálogo no central) cai na extração de centro de L/R;
 *  - 2 canais (ou 3+ sem central): extração de centro (a voz está centrada; a música larga tem diferença L-R forte), ver {@link Params#stereoMode}.
 * Só Java e aritmética de double, sem regex nem bibliotecas: porta 1:1 para Swift (mac/Sources/AudioSync/AudioDialogReduce.swift).
 */
public final class DialogReduce {
    public static final int STEREO_MID = 0, STEREO_GATE = 1, STEREO_BANDS = 2, STEREO_MS = 3;

    public static final class Params {
        /** fração de (L+R)/2 subtraída do C (0 = só o C) */
        public double centerLR = 0.0;
        /** o C com energia menor que isto (dB) em relação a (L+R)/2 conta como mudo: usa a extração de centro de L/R */
        public double silentCenterDb = -20.0;
        public int stereoMode = STEREO_MID;   // a extração de centro estéreo (GATE, BANDS, MS) foi medida e não ganhou: por omissão fica a média (L+R)/2 = o mono de hoje
        /** memória no tempo das estatísticas por banda (por salto de 16 ms): 0..1 */
        public double timeAlpha = 0.7;
        /** vizinhos de cada lado, em frequência, somados às estatísticas por banda */
        public int freqSpan = 2;
        /** expoente da semelhança L/R (1 = suave, 2 = mais seletivo) */
        public double power = 2.0;
        // STEREO_MS (média/diferença por bin, com rejeição tonal estável): banda útil, peso da diferença, EMA da base tonal, quadros de 16 ms da janela do mínimo (25 = 400 ms)
        public double msLowHz = 220, msHighHz = 3800, msSide = 0.8, msTonal = 0.75, msFloor = 0.15, msEma = 0.9;
        public int msHist = 25;
    }

    /** o que o cabeçalho do WAV diz */
    public static final class Fmt {
        public boolean ok;
        public int tag, channels, rate, bits, mask;
        public long dataOff, dataBytes;
        public long frames() { return channels > 0 && bits == 16 ? dataBytes / (2L * channels) : 0; }
    }

    // ------------------------------------------------------------------ cabeçalho do WAV

    /** lê o cabeçalho (RIFF/WAVE, bloco fmt com PCM ou EXTENSIBLE, início do bloco data) de `b[0..len)`; o tamanho do bloco data é limitado ao que existe */
    public static Fmt parse(byte[] b, int len, long fileLen) {
        Fmt f = new Fmt();
        int p = 12;
        if (len < 20 || b[0] != 'R' || b[1] != 'I' || b[2] != 'F' || b[3] != 'F') return f;
        boolean haveFmt = false;
        while (p + 8 <= len) {
            long sz = u32(b, p + 4);
            boolean isFmt = b[p] == 'f' && b[p + 1] == 'm' && b[p + 2] == 't' && b[p + 3] == ' ';
            boolean isData = b[p] == 'd' && b[p + 1] == 'a' && b[p + 2] == 't' && b[p + 3] == 'a';
            int q = p + 8;
            if (isFmt && q + 16 <= len) {
                f.tag = u16(b, q);
                f.channels = u16(b, q + 2);
                f.rate = (int) u32(b, q + 4);
                f.bits = u16(b, q + 14);
                if (f.tag == 0xFFFE && sz >= 40 && q + 28 <= len) {
                    f.mask = (int) u32(b, q + 20);
                    f.tag = u16(b, q + 24);   // o formato de verdade (1 = PCM) vem nos 2 primeiros bytes do GUID
                }
                haveFmt = true;
            } else if (isData) {
                f.dataOff = q;
                long avail = Math.max(0, fileLen - q);
                f.dataBytes = (sz == 0 || sz > avail) ? avail : sz;   // o libVLC fecha o cabeçalho só no fim: tamanho 0 ou absurdo = "até ao fim do ficheiro"
                f.ok = haveFmt && f.tag == 1 && f.bits == 16 && f.channels >= 1;
                return f;
            }
            p = q + (int) sz + (int) (sz & 1);
            if (sz > Integer.MAX_VALUE) break;
        }
        return f;
    }

    private static int u16(byte[] b, int i) { return (b[i] & 0xff) | (b[i + 1] & 0xff) << 8; }

    private static long u32(byte[] b, int i) { return (b[i] & 0xffL) | (b[i + 1] & 0xffL) << 8 | (b[i + 2] & 0xffL) << 16 | (b[i + 3] & 0xffL) << 24; }

    private static boolean maskOk(int channels, int mask) { return mask != 0 && Integer.bitCount(mask) == channels; }

    /**
     * posição (no quadro intercalado) de um canal da máscara WAVE (bit 0 = FL, 1 = FR, 2 = FC, 3 = LFE, 4/5 = BL/BR, 9/10 = SL/SR), ou -1.
     * Com máscara coerente (nº de bits = nº de canais, como a dos WAV do ffmpeg) vale a ordem WAVE da máscara. O libVLC 3 (medido na CI com AC3, E-AC3 e AAC, 5.0 e 5.1)
     * escreve uma máscara INCOERENTE (0x33, 4 bits para 6 canais) e deixa os canais na ordem interna dele: L R RL RR C LFE (C = índice 4, não 2); por isso, sem máscara
     * coerente, vale a ordem do libVLC. 7 e 8 canais sem máscara coerente: ordem não confirmada, nenhum índice (a redução faz a média de todos os canais).
     */
    static int indexOf(int channels, int mask, int bit) {
        if (!maskOk(channels, mask)) {
            if (channels == 2) return bit == 0 ? 0 : bit == 1 ? 1 : -1;
            switch (channels) {
                case 3: return bit == 0 ? 0 : bit == 1 ? 1 : bit == 2 ? 2 : -1;
                case 4: return bit == 0 ? 0 : bit == 1 ? 1 : bit == 4 || bit == 9 ? 2 : bit == 5 || bit == 10 ? 3 : -1;
                case 5: case 6:
                    switch (bit) {
                        case 0: return 0;
                        case 1: return 1;
                        case 4: case 9: return 2;
                        case 5: case 10: return 3;
                        case 2: return 4;
                        case 3: return channels == 6 ? 5 : -1;
                        default: return -1;
                    }
                default: return -1;
            }
        }
        if ((mask & (1 << bit)) == 0) return -1;
        return Integer.bitCount(mask & ((1 << bit) - 1));
    }

    public static int centerIndex(int channels, int mask) { return indexOf(channels, mask, 2); }
    public static int leftIndex(int channels, int mask) { return indexOf(channels, mask, 0); }
    public static int rightIndex(int channels, int mask) { return indexOf(channels, mask, 1); }

    // ------------------------------------------------------------------ redução em memória

    /** `x` intercalado (n quadros de `channels` canais) -> mono. Com 1 canal devolve o próprio `x`. */
    public static short[] reduce(short[] x, int channels, int mask, Params P) {
        if (channels <= 1) return x;
        int n = x.length / channels;
        int ci = centerIndex(channels, mask), li = leftIndex(channels, mask), ri = rightIndex(channels, mask);
        if (ci >= 0 && !centerSilent(x, channels, n, ci, li, ri, P)) return centerOnly(x, channels, n, ci, li, ri, P);
        if (li >= 0 && ri >= 0) {
            short[] l = new short[n], r = new short[n];
            for (int i = 0; i < n; i++) { l[i] = x[i * channels + li]; r[i] = x[i * channels + ri]; }
            return stereo(l, r, n, P);
        }
        // layout que não se reconhece: média de todos os canais
        short[] o = new short[n];
        for (int i = 0; i < n; i++) { int s = 0; for (int c = 0; c < channels; c++) s += x[i * channels + c]; o[i] = (short) (s / channels); }
        return o;
    }

    private static boolean centerSilent(short[] x, int channels, int n, int ci, int li, int ri, Params P) {
        if (li < 0 || ri < 0) return false;
        double ec = 0, em = 0;
        for (int i = 0; i < n; i++) {
            double c = x[i * channels + ci], m = 0.5 * (x[i * channels + li] + x[i * channels + ri]);
            ec += c * c; em += m * m;
        }
        return silent(ec, em, P);
    }

    static boolean silent(double ec, double em, Params P) {
        if (em <= 0) return false;
        if (ec <= 0) return true;
        return 10.0 * Math.log10(ec / em) < P.silentCenterDb;
    }

    private static short[] centerOnly(short[] x, int channels, int n, int ci, int li, int ri, Params P) {
        short[] o = new short[n];
        double k = li >= 0 && ri >= 0 ? P.centerLR : 0.0;
        for (int i = 0; i < n; i++) {
            double v = x[i * channels + ci];
            if (k != 0) v -= k * 0.5 * (x[i * channels + li] + x[i * channels + ri]);
            o[i] = clip(v);
        }
        return o;
    }

    static short clip(double v) {
        long r = Math.round(v);
        return (short) (r > 32767 ? 32767 : r < -32768 ? -32768 : r);
    }

    /** extração de centro de um par L/R (n amostras cada) */
    public static short[] stereo(short[] l, short[] r, int n, Params P) {
        short[] o = new short[n];
        if (P.stereoMode == STEREO_MID) {
            for (int i = 0; i < n; i++) o[i] = clip(0.5 * (l[i] + r[i]));
            return o;
        }
        StereoCenter sc = new StereoCenter(P);
        final int[] w = {0};
        StereoCenter.Sink sink = (a, m) -> { int c = Math.min(m, n - w[0]); if (c > 0) { System.arraycopy(a, 0, o, w[0], c); w[0] += c; } };
        sc.push(l, r, n, sink);
        sc.finish(n, sink);
        return o;
    }

    // ------------------------------------------------------------------ extração de centro (em fluxo)

    /**
     * Quadros de 512 amostras (32 ms) com janela de seno e salto de 256 (soma de sen² = 1: reconstrução perfeita), um por vez, para poder correr sobre ficheiros longos sem
     * guardar tudo. STEREO_GATE: ganho único por quadro = max(0, 2·ΣLR/(ΣL²+ΣR²))^p suavizado no tempo, aplicado a (L+R)/2.
     * STEREO_BANDS: o mesmo por bin de frequência (ΣLR e (ΣL²+ΣR²)/2 por bin, com memória no tempo e somados com os vizinhos), aplicado ao espetro de (L+R)/2.
     */
    public static final class StereoCenter {
        public interface Sink { void put(short[] a, int n); }

        static final int N = 512, H = 256, BINS = N / 2 + 1;
        private final Params P;
        private final Fft fft = new Fft(N);
        private final double[] win = new double[N];
        private final double[] inL = new double[N], inR = new double[N], acc = new double[N];
        private final double[] re = new double[N], im = new double[N];
        private final double[] num = new double[BINS], den = new double[BINS];
        private final double[] lr = new double[BINS], li = new double[BINS], rr = new double[BINS], ri = new double[BINS];
        private double gNum, gDen;
        // STEREO_MS: histórico circular de A por bin (mínimo deslizante de msHist quadros) e a base tonal B (EMA do mínimo)
        private double[][] hist;
        private double[] base;
        private int histN, histPos;
        private int have;          // amostras novas acumuladas na metade alta do buffer de entrada
        private long frames;       // quadros processados
        private long emitted;      // amostras de saída já entregues (posição 0 = primeira amostra de entrada)
        private final short[] outBuf = new short[H];

        public StereoCenter(Params P) {
            this.P = P;
            for (int i = 0; i < N; i++) win[i] = Math.sin(Math.PI * (i + 0.5) / N);
        }

        /** entrega n amostras (L e R); a saída sai por `sink` em blocos (com atraso de um salto: o resto sai em finish) */
        public void push(short[] l, short[] r, int n, Sink sink) {
            int i = 0;
            while (i < n) {
                int take = Math.min(H - have, n - i);
                for (int j = 0; j < take; j++) { inL[H + have + j] = l[i + j]; inR[H + have + j] = r[i + j]; }
                have += take;
                i += take;
                if (have == H) { frame(sink); have = 0; }
            }
        }

        /** completa a saída até `total` amostras de saída no total (alimenta zeros até ao fim) */
        public void finish(long total, Sink sink) {
            short[] z = new short[H];
            while (emitted < total) push(z, z, H, sink);
        }

        private void frame(Sink sink) {
            int bins = BINS;
            if (P.stereoMode == STEREO_MS) {
                for (int i = 0; i < N; i++) { re[i] = inL[i] * win[i]; im[i] = inR[i] * win[i]; }
                fft.transform(re, im, false);
                if (hist == null) { hist = new double[P.msHist][BINS]; base = new double[BINS]; }
                int kLo = (int) Math.ceil(P.msLowHz * N / 16000.0), kHi = (int) Math.floor(P.msHighHz * N / 16000.0);
                double[] cur = hist[histPos];
                double[] mre = lr, mim = li;   // reaproveita os vetores: média M = (L+R)/2
                for (int k = 0; k < bins; k++) {
                    int nk = (N - k) & (N - 1);
                    double ar = re[k], ai = im[k], br = re[nk], bi = im[nk];
                    double l_r = 0.5 * (ar + br), l_i = 0.5 * (ai - bi), r_r = 0.5 * (ai + bi), r_i = -0.5 * (ar - br);
                    double m_r = 0.5 * (l_r + r_r), m_i = 0.5 * (l_i + r_i), s_r = 0.5 * (l_r - r_r), s_i = 0.5 * (l_i - r_i);
                    mre[k] = m_r; mim[k] = m_i;
                    double mm = Math.sqrt(m_r * m_r + m_i * m_i), ss = Math.sqrt(s_r * s_r + s_i * s_i);
                    cur[k] = (k >= kLo && k <= kHi) ? Math.max(0.0, mm - P.msSide * ss) : 0.0;
                }
                histPos = (histPos + 1) % P.msHist;
                if (histN < P.msHist) histN++;
                for (int k = 0; k < bins; k++) {
                    double mn = Double.MAX_VALUE;
                    for (int h = 0; h < histN; h++) { double v = hist[h][k]; if (v < mn) mn = v; }
                    base[k] = P.msEma * base[k] + (1 - P.msEma) * mn;
                    double A = cur[k];
                    double Ac = Math.max(P.msFloor * A, A - P.msTonal * base[k]);
                    double mm = Math.sqrt(mre[k] * mre[k] + mim[k] * mim[k]);
                    double g = mm > 1e-12 ? Ac / mm : 0.0;
                    re[k] = mre[k] * g; im[k] = mim[k] * g;
                    if (k > 0 && k < bins - 1) { re[N - k] = re[k]; im[N - k] = -im[k]; }
                }
                im[0] = 0; im[bins - 1] = 0;
                fft.transform(re, im, true);
                double inv = 1.0 / N;
                for (int i = 0; i < N; i++) acc[i] += re[i] * inv * win[i];
            } else if (P.stereoMode == STEREO_GATE) {
                double sumLR = 0, sumPow = 0;
                for (int i = 0; i < N; i++) { double a = inL[i] * win[i], b = inR[i] * win[i]; sumLR += a * b; sumPow += 0.5 * (a * a + b * b); }
                gNum = P.timeAlpha * gNum + (1 - P.timeAlpha) * sumLR;
                gDen = P.timeAlpha * gDen + (1 - P.timeAlpha) * sumPow;
                double psi = gDen > 1e-9 ? gNum / gDen : 0;
                double g = psi > 0 ? Math.pow(psi, P.power) : 0;
                for (int i = 0; i < N; i++) acc[i] += g * 0.5 * (inL[i] + inR[i]) * win[i] * win[i];
            } else {
                for (int i = 0; i < N; i++) { re[i] = inL[i] * win[i]; im[i] = inR[i] * win[i]; }
                fft.transform(re, im, false);
                // separa os espetros de L e R do FFT complexo de (L + jR)
                for (int k = 0; k < bins; k++) {
                    int nk = (N - k) & (N - 1);
                    double ar = re[k], ai = im[k], br = re[nk], bi = im[nk];
                    lr[k] = 0.5 * (ar + br); li[k] = 0.5 * (ai - bi);
                    rr[k] = 0.5 * (ai + bi); ri[k] = -0.5 * (ar - br);
                }
                double a = P.timeAlpha;
                for (int k = 0; k < bins; k++) {
                    double cross = lr[k] * rr[k] + li[k] * ri[k];
                    double pw = 0.5 * (lr[k] * lr[k] + li[k] * li[k] + rr[k] * rr[k] + ri[k] * ri[k]);
                    num[k] = a * num[k] + (1 - a) * cross;
                    den[k] = a * den[k] + (1 - a) * pw;
                }
                int span = P.freqSpan;
                for (int k = 0; k < bins; k++) {
                    double sn = 0, sd = 0;
                    int k0 = Math.max(0, k - span), k1 = Math.min(bins - 1, k + span);
                    for (int j = k0; j <= k1; j++) { sn += num[j]; sd += den[j]; }
                    double psi = sd > 1e-9 ? sn / sd : 0;
                    double g = psi > 0 ? (P.power == 2.0 ? psi * psi : Math.pow(psi, P.power)) : 0;
                    double mr = 0.5 * (lr[k] + rr[k]) * g, mi = 0.5 * (li[k] + ri[k]) * g;
                    re[k] = mr; im[k] = mi;
                    if (k > 0 && k < bins - 1) { re[N - k] = mr; im[N - k] = -mi; }
                }
                im[0] = 0; im[bins - 1] = 0;
                fft.transform(re, im, true);
                double inv = 1.0 / N;
                for (int i = 0; i < N; i++) acc[i] += re[i] * inv * win[i];
            }
            // as H primeiras posições do acumulador estão completas: entrega e desliza
            long pos0 = (frames - 1) * (long) H;   // posição (em amostras de entrada) da 1.ª amostra do acumulador
            frames++;
            int from = 0;
            if (pos0 < 0) from = (int) Math.min(H, -pos0);   // antes do início do sinal (só no 1.º quadro)
            int cnt = H - from;
            if (cnt > 0) {
                for (int i = 0; i < cnt; i++) outBuf[i] = clip(acc[from + i]);
                emitted += cnt;
                sink.put(outBuf, cnt);
            }
            System.arraycopy(acc, H, acc, 0, N - H);
            java.util.Arrays.fill(acc, N - H, N, 0.0);
            System.arraycopy(inL, H, inL, 0, N - H);
            System.arraycopy(inR, H, inR, 0, N - H);
            // a metade alta vai ser reescrita pelas próximas H amostras
        }
    }

    // ------------------------------------------------------------------ redução de um ficheiro WAV (em fluxo)

    /**
     * Lê um WAV multicanal (16 bits) e grava o mesmo som reduzido a mono (cabeçalho PCM de 44 bytes, como o do libVLC com channels=1, para o resto do motor
     * não notar a diferença). Em fluxo: não carrega o ficheiro. `out` pode ser o próprio `in` (grava num temporário e troca no fim).
     * @return número de canais do original (1 = já era mono, `out` não foi tocado), 0 = não deu para ler o cabeçalho
     */
    public static int reduceFile(File in, File out, Params P) throws IOException {
        Fmt f;
        try (RandomAccessFile raf = new RandomAccessFile(in, "r")) {
            byte[] head = new byte[(int) Math.min(raf.length(), 4096)];
            raf.readFully(head);
            f = parse(head, head.length, raf.length());
        }
        if (!f.ok) return 0;
        if (f.channels == 1) return 1;
        int ch = f.channels, ci = centerIndex(ch, f.mask), li = leftIndex(ch, f.mask), ri = rightIndex(ch, f.mask);
        long frames = f.frames();
        boolean useCenter = false;
        if (ci >= 0) {
            useCenter = true;
            if (li >= 0 && ri >= 0) {   // 1.ª passagem: o C está mudo em relação a L/R?
                double ec = 0, em = 0;
                short[] blk = new short[ch * 4000];
                Reader rd = new Reader(in, f);
                int got;
                while ((got = rd.read(blk)) > 0) for (int i = 0; i < got; i++) { double c = blk[i * ch + ci], m = 0.5 * (blk[i * ch + li] + blk[i * ch + ri]); ec += c * c; em += m * m; }
                rd.close();
                useCenter = !silent(ec, em, P);
            }
        }
        boolean inPlace = in.getAbsoluteFile().equals(out.getAbsoluteFile());
        File tmp = inPlace ? new File(out.getPath() + ".mono") : out;
        try (RandomAccessFile w = new RandomAccessFile(tmp, "rw")) {
            w.setLength(0);
            w.write(new byte[44]);
            final long[] written = {0}, cap = {Long.MAX_VALUE};
            final byte[] ob = new byte[4096 * 2];
            StereoCenter.Sink wr = (a, m0) -> {
                int m = (int) Math.min(m0, cap[0] - written[0]);
                if (m <= 0) return;
                try {
                    int o = 0;
                    for (int i = 0; i < m; i++) { ob[o++] = (byte) a[i]; ob[o++] = (byte) (a[i] >> 8); if (o == ob.length) { w.write(ob, 0, o); o = 0; } }
                    if (o > 0) w.write(ob, 0, o);
                } catch (IOException e) { throw new RuntimeException(e); }
                written[0] += m;
            };
            StereoCenter sc = !useCenter && li >= 0 && ri >= 0 && P.stereoMode != STEREO_MID ? new StereoCenter(P) : null;
            Reader rd = new Reader(in, f);
            short[] blk = new short[ch * 4000];
            short[] l = new short[4000], r = new short[4000], mono = new short[4000];
            long got = 0;
            try {
                int g;
                while ((g = rd.read(blk)) > 0) {
                    got += g;
                    if (useCenter) {
                        double k = li >= 0 && ri >= 0 ? P.centerLR : 0.0;
                        for (int i = 0; i < g; i++) {
                            double v = blk[i * ch + ci];
                            if (k != 0) v -= k * 0.5 * (blk[i * ch + li] + blk[i * ch + ri]);
                            mono[i] = clip(v);
                        }
                        wr.put(mono, g);
                    } else if (li >= 0 && ri >= 0) {
                        for (int i = 0; i < g; i++) { l[i] = blk[i * ch + li]; r[i] = blk[i * ch + ri]; }
                        if (sc != null) sc.push(l, r, g, wr);
                        else { for (int i = 0; i < g; i++) mono[i] = clip(0.5 * (l[i] + r[i])); wr.put(mono, g); }
                    } else {
                        for (int i = 0; i < g; i++) { int s = 0; for (int c = 0; c < ch; c++) s += blk[i * ch + c]; mono[i] = (short) (s / ch); }
                        wr.put(mono, g);
                    }
                }
            } finally { rd.close(); }
            cap[0] = got;
            if (sc != null) sc.finish(got, wr);
            long dataLen = written[0] * 2;
            byte[] h = header(dataLen, f.rate > 0 ? f.rate : 16000);
            w.seek(0);
            w.write(h);
        }
        if (inPlace) {
            if (!in.delete() || !tmp.renameTo(out)) throw new IOException("não consegui trocar o WAV reduzido");
        }
        return ch;
    }

    static byte[] header(long dataLen, int rate) {
        byte[] h = new byte[44];
        put(h, 0, "RIFF"); le32(h, 4, 36 + dataLen); put(h, 8, "WAVE"); put(h, 12, "fmt "); le32(h, 16, 16);
        h[20] = 1; h[22] = 1; le32(h, 24, rate); le32(h, 28, rate * 2L); h[32] = 2; h[34] = 16;
        put(h, 36, "data"); le32(h, 40, dataLen);
        return h;
    }

    private static void put(byte[] h, int o, String s) { for (int i = 0; i < s.length(); i++) h[o + i] = (byte) s.charAt(i); }

    private static void le32(byte[] h, int o, long v) { for (int i = 0; i < 4; i++) h[o + i] = (byte) (v >> (8 * i)); }

    /** leitor em blocos de quadros intercalados */
    private static final class Reader {
        private final RandomAccessFile raf;
        private final int ch;
        private long left;
        private final byte[] buf;
        Reader(File f, Fmt fmt) throws IOException {
            raf = new RandomAccessFile(f, "r");
            raf.seek(fmt.dataOff);
            ch = fmt.channels;
            left = fmt.frames();
            buf = new byte[4000 * 2 * ch];
        }
        /** preenche `out` com até out.length/ch quadros; devolve quantos */
        int read(short[] out) throws IOException {
            int want = (int) Math.min(left, out.length / ch);
            if (want <= 0) return 0;
            int bytes = want * 2 * ch, o = 0;
            while (o < bytes) { int n = raf.read(buf, o, bytes - o); if (n <= 0) break; o += n; }
            int got = o / (2 * ch);
            for (int i = 0; i < got * ch; i++) out[i] = (short) ((buf[2 * i] & 0xff) | (buf[2 * i + 1] << 8));
            left -= got;
            if (got < want) left = 0;
            return got;
        }
        void close() { try { raf.close(); } catch (IOException ignored) {} }
    }
}
