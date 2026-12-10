package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.Arrays;
import java.util.Locale;

/**
 * Legendas v5 / F1: CONSENSO POR TEMPOS. Sem áudio e sem texto: só os tempos das falas de cada legenda (qualquer idioma). Alinha os envelopes de falas de duas legendas
 * por troços (~540 s) sob cada escala de fps conhecida (NÃO confia no fps declarado: o addon mente), com um caminho de Viterbi sobre os troços (a deriva é um passo pequeno,
 * um corte é um salto com custo) e refina o deslocamento de cada troço pelo emparelhamento dos inícios de fala. O resultado de cada par é uma transformação exata (por partes)
 * tempo da legenda -> tempo da outra; as legendas que se alinham com o mesmo pivô formam um GRUPO ("mesma montagem") e cada uma tem a sua transformação para o tempo do pivô.
 *
 * Só inteiros e doubles em operações elementares (sem funções transcendentes): o porte Swift (mac/Sources/AudioSync/AudioConsensus.swift) dá os mesmos resultados à letra.
 * Pensado para correr em JVM sem Android e em segundo plano na TV: envelopes em bits (long) e AND+popcount (poucos milhões de operações por par).
 */
public final class Consensus {
    private Consensus() {}

    public static final class Params {
        /** razões de fps conhecidas (tempo da outra = escala * tempo desta); a 1,0 primeiro */
        /** só escalas que existem fisicamente (o telecine 3:2 preserva a duração: 30/24, 30/25, 29,97/25 e inversas não existem); a família 1,001 (30/29,97) fica */
        public double[] scales = {1.0, 24.0 / 23.976, 23.976 / 24.0, 25.0 / 23.976, 23.976 / 25.0, 25.0 / 24.0, 24.0 / 25.0,
                30.0 / 29.97, 29.97 / 30.0};
        /** custo (em NCC) de preferir uma escala diferente de 1,0 quando as pontuações empatam (a família 1,001 é só deriva de 0,1 %: o caminho por troços já a absorve) */
        public double scalePenalty = 0.03;
        public int coarseMs = 1000, fineMs = 100;
        /** deslocamento máximo pesquisado (ms) */
        public int lagMs = 120_000;
        /** duração alvo de um troço (ms), número de troços entre pieceMin e pieceMax */
        public long pieceMs = 540_000;
        public int pieceMin = 3, pieceMax = 14;
        /** um troço só conta com pelo menos isto de falas */
        public int minCues = 8;
        /** Viterbi: variação de deslocamento entre troços sem custo (em quadros grossos) e custo de um salto (corte) */
        public int driftBins = 3;
        public double jumpCost = 0.25;
        /** busca fina (quadros finos em volta do deslocamento grosso) e tolerâncias do emparelhamento de inícios (ms) */
        public int fineRadius = 14;
        public int matchTolWide = 700, matchTol = 350;
        /** um troço é "bom" com esta fração das suas falas emparelhadas */
        public double okFrac = 0.45;
        /** grupo: troços bons / troços informativos */
        public double sameFrac = 0.6;
        public int minOkPieces = 2;
        /** um membro cobre menos disto do pivô (fração do tempo): é parcial (metade do filme) */
        public double partialCov = 0.7;
        /** transformação: um só deslocamento se os troços bons cabem a constTolMs; uma só reta (deriva) se cabem a lineTolMs; senão por partes; salto >= cutMs = corte */
        public int constTolMs = 150, lineTolMs = 200, cutMs = 1200;
        /** encaixe da escala de uma reta de deriva a uma razão de fps conhecida */
        public double snapTol = 0.0004;
        /** verificação de ciclos: pares de membros de um grupo (no máximo cycleMaxPairs por grupo) alinhados diretamente têm de concordar com a composição via pivô (A->B vs B->pivô inverso)
         *  em pelo menos cycleAgreeFrac das amostras (a menos de cycleTolMs); o membro que discorda mais sai do grupo */
        /** pivô = medoide entre as legendas livres com mais falas (número de candidatos) */
        public int pivotCandidates = 2;
        public boolean verifyCycles = true;
        public int cycleMaxPairs = 6, cycleSamples = 12;
        public double cycleAgreeFrac = 0.7;
        public int cycleTolMs = 500;
        /** legendas com menos falas não entram */
        public int minTrackCues = 60;
        /** duração máxima de uma fala (ms) para o envelope (as legendas que ficam no ecrã muito tempo não contam) e mínima */
        public int maxCueMs = 7000, minCueMs = 300;
    }

    // ------------------------------------------------------------------ legendas (só tempos)
    public static final class Track {
        public final String id;
        public final long[] st, en;
        public final int n;
        public Track(String id, long[] st, long[] en) {
            this.id = id;
            int m = st.length;
            long[] keys = new long[m];
            for (int i = 0; i < m; i++) keys[i] = st[i] * 65536L + i;
            Arrays.sort(keys);
            this.st = new long[m];
            this.en = new long[m];
            for (int i = 0; i < m; i++) {
                int j = (int) (keys[i] & 65535L);
                this.st[i] = st[j];
                this.en[i] = en[j];
            }
            this.n = m;
        }
        public long first() { return n == 0 ? 0 : st[0]; }
        public long lastStart() { return n == 0 ? 0 : st[n - 1]; }
        public long lastEnd() {
            long e = 0;
            for (int i = 0; i < n; i++) if (en[i] > e) e = en[i];
            return e;
        }
    }

    /** as falas de fala (não efeitos sonoros) de uma legenda */
    public static Track track(String id, Cue[] cues) {
        int m = 0;
        for (Cue c : cues) if (c.speech && c.startMs >= 0) m++;
        long[] a = new long[m], b = new long[m];
        int j = 0;
        for (Cue c : cues) if (c.speech && c.startMs >= 0) { a[j] = c.startMs; b[j] = c.endMs; j++; }
        return new Track(id, a, b);
    }

    // ------------------------------------------------------------------ transformação por partes
    /** tempo(destino) = k[i] * tempo + off[i] para o último i com from[i] <= tempo */
    public static final class Xform {
        public final long[] from;
        public final double[] k, off;
        public Xform(long[] from, double[] k, double[] off) { this.from = from; this.k = k; this.off = off; }
        public static Xform affine(double k, double off) { return new Xform(new long[]{Long.MIN_VALUE / 4}, new double[]{k}, new double[]{off}); }
        int seg(double t) {
            int s = 0;
            for (int i = 1; i < from.length; i++) if (t >= from[i]) s = i; else break;
            return s;
        }
        public double map(double t) { int s = seg(t); return k[s] * t + off[s]; }
        public long mapMs(long t) { return (long) Math.floor(map((double) t) + 0.5); }
        /** composta com um ajuste global: x -> kH * x + dH (a hipótese do grupo para o ficheiro) */
        public Xform then(double kH, double dH) {
            double[] k2 = new double[k.length], o2 = new double[k.length];
            for (int i = 0; i < k.length; i++) { k2[i] = kH * k[i]; o2[i] = kH * off[i] + dH; }
            return new Xform(from, k2, o2);
        }
        public int pieces() { return from.length; }
        /** o troço dominante (o mais longo até maxT): escala e deslocamento em t = 0, para os relatórios */
        public double scaleAt(double t) { return k[seg(t)]; }
        public double offsetAt(double t) { return off[seg(t)]; }
        public String describe() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < from.length; i++) {
                if (i > 0) sb.append(' ');
                sb.append(String.format(Locale.ROOT, "[%s k=%.5f off=%+.0fms]", i == 0 ? "0" : String.valueOf(from[i] / 1000) + "s", k[i], off[i]));
            }
            return sb.toString();
        }
    }

    // ------------------------------------------------------------------ resultado de um par
    public static final class Piece {
        public long aFrom, aTo;
        public int cnt, matched;
        public double frac, ncc;
        public long delta;
        public boolean info, ok;
    }

    public static final class Edge {
        /** índices das legendas: a é alinhada a b */
        public int a, b;
        public double scale = 1.0;
        public Piece[] pieces = new Piece[0];
        public int infoPieces, okPieces;
        /** fração das falas de A que, depois da transformação, caem a menos de matchTol de um início de B */
        public double quality;
        /** mediana |resíduo| (ms) dessas falas emparelhadas */
        public double residMs;
        /** fração do tempo do pivô coberta por A */
        public double coverage;
        public boolean same, partial;
        /** pontuação do melhor caminho da escala escolhida e da melhor outra escala que dê um resultado diferente (a margem mede se a escala é inequívoca) */
        public double score, scoreOther;
        public Xform t;
        public String note = "";
    }

    // ------------------------------------------------------------------ bits
    static long get64(long[] a, int pos) {
        if (pos <= -64 || pos >= a.length * 64) return 0L;
        int w = pos >> 6, s = pos & 63;
        long lo = (w >= 0 && w < a.length) ? a[w] : 0L;
        if (s == 0) return lo;
        long hi = (w + 1 >= 0 && w + 1 < a.length) ? a[w + 1] : 0L;
        return (lo >>> s) | (hi << (64 - s));
    }

    static long round(double x) { return (long) Math.floor(x + 0.5); }

    /** envelope binário (bit = a fala cobre >= metade do quadro) da legenda reescalada por k */
    static long[] envelope(Track t, double k, int bin, int nBins, Params P) {
        int[] cov = new int[nBins + 1];
        for (int i = 0; i < t.n; i++) {
            long d = t.en[i] - t.st[i];
            if (d < P.minCueMs) d = P.minCueMs;
            if (d > P.maxCueMs) d = P.maxCueMs;
            long a = round(k * t.st[i]), b = round(k * (t.st[i] + d));
            if (b <= a) b = a + 1;
            if (a < 0) a = 0;
            long q = a / bin;
            while (q < nBins && q * bin < b) {
                long lo = Math.max(a, q * bin), hi = Math.min(b, (q + 1) * bin);
                if (hi > lo) cov[(int) q] += (int) (hi - lo);
                q++;
            }
        }
        long[] w = new long[(nBins + 63) / 64 + 1];
        for (int q = 0; q < nBins; q++) if (cov[q] * 2 >= bin) w[q >> 6] |= 1L << (q & 63);
        return w;
    }

    static int[] prefix(long[] w) {
        int[] p = new int[w.length + 1];
        for (int i = 0; i < w.length; i++) p[i + 1] = p[i] + Long.bitCount(w[i]);
        return p;
    }

    static int ones(long[] w, int[] pf, int pos) {
        if (pos <= 0) return 0;
        if (pos >= w.length * 64) return pf[w.length];
        int q = pos >> 6, r = pos & 63;
        return pf[q] + (r == 0 ? 0 : Long.bitCount(w[q] & ((1L << r) - 1L)));
    }

    /** NCC de um troço de A (palavras aw, a bits, comprimento L) com B deslocado de lag quadros */
    static double ncc(long[] aw, int aOnes, int L, int i0, long[] eB, int[] pfB, int lag) {
        int nw = aw.length;
        int ab = 0;
        for (int w = 0; w < nw; w++) {
            long bw = get64(eB, i0 + lag + 64 * w);
            if (w == nw - 1 && (L & 63) != 0) bw &= (1L << (L & 63)) - 1L;
            ab += Long.bitCount(aw[w] & bw);
        }
        int b = ones(eB, pfB, i0 + lag + L) - ones(eB, pfB, i0 + lag);
        if (b < 4 || aOnes < 4 || b >= L || aOnes >= L) return 0.0;
        double num = (double) L * ab - (double) aOnes * b;
        double den = Math.sqrt((double) aOnes * (L - aOnes) * ((double) b * (L - b)));
        return den <= 0 ? 0.0 : num / den;
    }

    static long[] slice(long[] eA, int i0, int L) {
        int nw = (L + 63) / 64;
        long[] aw = new long[nw];
        for (int w = 0; w < nw; w++) aw[w] = get64(eA, i0 + 64 * w);
        if ((L & 63) != 0) aw[nw - 1] &= (1L << (L & 63)) - 1L;
        return aw;
    }

    static int popcount(long[] w) {
        int c = 0;
        for (long x : w) c += Long.bitCount(x);
        return c;
    }

    static long median(long[] v, int n) {
        long[] c = Arrays.copyOf(v, n);
        Arrays.sort(c);
        if (n == 0) return 0;
        if ((n & 1) == 1) return c[n / 2];
        return (c[n / 2 - 1] + c[n / 2]) / 2;
    }

    static double medianD(double[] v, int n) {
        double[] c = Arrays.copyOf(v, n);
        Arrays.sort(c);
        if (n == 0) return 0;
        if ((n & 1) == 1) return c[n / 2];
        return (c[n / 2 - 1] + c[n / 2]) / 2.0;
    }

    /** o início de B mais próximo de x (índice), -1 se B vazia */
    static int nearest(long[] bs, int n, long x) {
        int lo = 0, hi = n;
        while (lo < hi) { int m = (lo + hi) >>> 1; if (bs[m] < x) lo = m + 1; else hi = m; }
        if (lo == 0) return n == 0 ? -1 : 0;
        if (lo == n) return n - 1;
        return (x - bs[lo - 1] <= bs[lo] - x) ? lo - 1 : lo;
    }

    // ------------------------------------------------------------------ alinhamento de um par
    /** alinha A a B: escala (de P.scales), deslocamento por troço e a transformação tempoDeA -> tempoDeB */
    public static Edge align(Track A, Track B, Params P) {
        Edge E = new Edge();
        if (A.n < P.minTrackCues || B.n < P.minTrackCues) { E.note = "poucas falas"; E.t = Xform.affine(1.0, 0.0); return E; }
        long t0 = A.first(), t1 = A.lastStart() + 1;
        int np = (int) round((double) (t1 - t0) / P.pieceMs);
        if (np < P.pieceMin) np = P.pieceMin;
        if (np > P.pieceMax) np = P.pieceMax;
        long[] bound = new long[np + 1];
        for (int p = 0; p <= np; p++) bound[p] = t0 + (t1 - t0) * p / np;
        // quantas falas de A em cada troço
        int[] cntP = new int[np];
        int[] pOfCue = new int[A.n];
        for (int i = 0, p = 0; i < A.n; i++) {
            while (p < np - 1 && A.st[i] >= bound[p + 1]) p++;
            pOfCue[i] = p;
            cntP[p]++;
        }
        long maxScaled = 0;
        double kmax = 1.0;
        for (double k : P.scales) if (k > kmax) kmax = k;
        maxScaled = round(kmax * (A.lastEnd() + P.maxCueMs));
        long horizon = Math.max(maxScaled, B.lastEnd() + P.maxCueMs) + 2L * P.lagMs + 10_000;
        int nC = (int) (horizon / P.coarseMs) + 2;
        long[] eBc = envelope(B, 1.0, P.coarseMs, nC, P);
        int[] pfBc = prefix(eBc);
        int Rb = P.lagMs / P.coarseMs, NL = 2 * Rb + 1;
        double bestScore = -1e18, secondScore = -1e18;
        double[] kScore = new double[P.scales.length];
        int[][] bestPath = null;
        double bestK = 1.0;
        int bestKi = 0;
        for (int ki = 0; ki < P.scales.length; ki++) {
            double k = P.scales[ki];
            long[] eAc = envelope(A, k, P.coarseMs, nC, P);
            double[][] V = new double[np][NL];
            int[][] pred = new int[np][NL];
            double[] prev = null;
            for (int p = 0; p < np; p++) {
                double[] s = new double[NL];
                if (cntP[p] >= P.minCues) {
                    int i0 = (int) (round(k * bound[p]) / P.coarseMs), i1 = (int) (round(k * bound[p + 1]) / P.coarseMs);
                    int L = i1 - i0;
                    if (L >= 16) {
                        long[] aw = slice(eAc, i0, L);
                        int ao = popcount(aw);
                        for (int j = 0; j < NL; j++) s[j] = ncc(aw, ao, L, i0, eBc, pfBc, j - Rb);
                    }
                }
                double[] cur = V[p];
                if (prev == null) {
                    for (int j = 0; j < NL; j++) { cur[j] = s[j]; pred[p][j] = j; }
                } else {
                    int gi = 0;
                    for (int j = 1; j < NL; j++) if (prev[j] > prev[gi]) gi = j;
                    double gm = prev[gi] - P.jumpCost;
                    for (int j = 0; j < NL; j++) {
                        int lo = Math.max(0, j - P.driftBins), hi = Math.min(NL - 1, j + P.driftBins);
                        int bi = lo;
                        for (int q = lo + 1; q <= hi; q++) if (prev[q] > prev[bi]) bi = q;
                        if (prev[bi] >= gm) { cur[j] = s[j] + prev[bi]; pred[p][j] = bi; }
                        else { cur[j] = s[j] + gm; pred[p][j] = gi; }
                    }
                }
                prev = cur;
            }
            int bj = 0;
            for (int j = 1; j < NL; j++) if (prev[j] > prev[bj]) bj = j;
            double sc = prev[bj] - (k == 1.0 ? 0.0 : P.scalePenalty);
            kScore[ki] = sc;
            if (sc > bestScore) {
                bestScore = sc;
                bestK = k;
                bestKi = ki;
                int[] path = new int[np];
                int j = bj;
                for (int p = np - 1; p >= 0; p--) { path[p] = j - Rb; j = pred[p][j]; }
                bestPath = new int[][]{path};
            }
        }
        for (int ki = 0; ki < P.scales.length; ki++) if (ki != bestKi && kScore[ki] > secondScore && Math.abs(P.scales[ki] - bestK) > 0.0015) secondScore = kScore[ki];
        E.scale = bestK;
        E.score = bestScore;
        E.scoreOther = secondScore;
        int[] path = bestPath[0];
        // ---- fina: 100 ms em volta do deslocamento grosso e refino pelos inícios de fala
        int nF = (int) (horizon / P.fineMs) + 2;
        long[] eBf = envelope(B, 1.0, P.fineMs, nF, P);
        int[] pfBf = prefix(eBf);
        long[] eAf = envelope(A, bestK, P.fineMs, nF, P);
        E.pieces = new Piece[np];
        long[] scaledSt = new long[A.n];
        for (int i = 0; i < A.n; i++) scaledSt[i] = round(bestK * A.st[i]);
        long[] diffs = new long[A.n];
        for (int p = 0; p < np; p++) {
            Piece pc = new Piece();
            pc.aFrom = bound[p];
            pc.aTo = bound[p + 1];
            pc.cnt = cntP[p];
            pc.info = cntP[p] >= P.minCues;
            E.pieces[p] = pc;
            if (!pc.info) continue;
            E.infoPieces++;
            int i0 = (int) (round(bestK * bound[p]) / P.fineMs), i1 = (int) (round(bestK * bound[p + 1]) / P.fineMs);
            int L = i1 - i0;
            long lagMs = (long) path[p] * P.coarseMs;
            long fineLag = lagMs;
            if (L >= 16) {
                long[] aw = slice(eAf, i0, L);
                int ao = popcount(aw);
                int c0 = (int) (lagMs / P.fineMs);
                double bn = -2;
                int bl = c0;
                for (int d = -P.fineRadius; d <= P.fineRadius; d++) {
                    double v = ncc(aw, ao, L, i0, eBf, pfBf, c0 + d);
                    if (v > bn + 1e-12) { bn = v; bl = c0 + d; }
                }
                pc.ncc = bn;
                fineLag = (long) bl * P.fineMs;
            }
            // emparelhamento dos inícios: duas voltas (tolerância larga, depois estreita) em torno da mediana
            long cur = fineLag;
            int mCnt = 0;
            for (int rd = 0; rd < 2; rd++) {
                int tol = rd == 0 ? P.matchTolWide : P.matchTol;
                int m = 0;
                for (int i = 0; i < A.n; i++) {
                    if (pOfCue[i] != p) continue;
                    long pred = scaledSt[i] + cur;
                    int q = nearest(B.st, B.n, pred);
                    if (q < 0) continue;
                    long dd = B.st[q] - scaledSt[i];
                    if (Math.abs(B.st[q] - pred) <= tol) diffs[m++] = dd;
                }
                mCnt = m;
                if (m >= 6) cur = median(diffs, m);
                else break;
            }
            pc.delta = cur;
            pc.matched = mCnt;
            pc.frac = mCnt / (double) cntP[p];
            pc.ok = mCnt >= 6 && pc.frac >= P.okFrac;
            if (pc.ok) E.okPieces++;
        }
        buildXform(E, A, B, bestK, scaledSt, pOfCue, P);
        evaluate(E, A, B, P);
        E.scale = E.t.scaleAt((double) ((A.first() + A.lastStart()) / 2));   // a escala efetiva (a do grosso é só uma etiqueta; a reta de deriva pode tê-la afinado)
        E.same = E.okPieces >= P.minOkPieces && E.okPieces >= (int) Math.ceil(P.sameFrac * E.infoPieces - 1e-9) && E.quality >= P.okFrac * 0.8;
        double span = B.lastStart() - B.first();
        double mapped = E.t.map((double) A.lastStart()) - E.t.map((double) A.first());
        E.coverage = span <= 0 ? 0 : Math.min(1.0, Math.max(0.0, mapped / span));
        E.partial = E.coverage < P.partialCov;
        return E;
    }

    /** a transformação final a partir dos deslocamentos dos troços bons: por corridas (separadas por cortes), cada uma com um só deslocamento, uma reta (deriva) ou interpolação */
    static void buildXform(Edge E, Track A, Track B, double k, long[] scaledSt, int[] pOfCue, Params P) {
        int np = E.pieces.length, m = 0;
        long[] cx = new long[np], dl = new long[np], pf = new long[np], pt = new long[np];
        for (int p = 0; p < np; p++) if (E.pieces[p].ok) {
            cx[m] = (E.pieces[p].aFrom + E.pieces[p].aTo) / 2; dl[m] = E.pieces[p].delta; pf[m] = E.pieces[p].aFrom; pt[m] = E.pieces[p].aTo; m++;
        }
        if (m == 0) { E.t = Xform.affine(k, 0.0); return; }
        long[] from = new long[4 * m + 4];
        double[] kk = new double[4 * m + 4], oo = new double[4 * m + 4];
        int n = 0;
        int r0 = 0;
        long startOfRun = Long.MIN_VALUE / 4;
        while (r0 < m) {
            int r1 = r0;
            while (r1 + 1 < m && Math.abs(dl[r1 + 1] - dl[r1]) < P.cutMs) r1++;
            int len = r1 - r0 + 1;
            long[] rd = Arrays.copyOfRange(dl, r0, r1 + 1);
            long med = median(rd, len);
            boolean constant = true;
            for (int i = 0; i < len; i++) if (Math.abs(rd[i] - med) > P.constTolMs) constant = false;
            if (constant) {
                from[n] = startOfRun; kk[n] = k; oo[n] = (double) med; n++;
            } else {
                boolean line = false;
                double s = 0, b = 0;
                if (len >= 3) {
                    int cnt = len * (len - 1) / 2;
                    double[] sl = new double[cnt];
                    int q = 0;
                    for (int i = r0; i <= r1; i++) for (int j = i + 1; j <= r1; j++) sl[q++] = (double) (dl[j] - dl[i]) / (double) (cx[j] - cx[i]);
                    s = medianD(sl, cnt);
                    double[] bs = new double[len];
                    for (int i = 0; i < len; i++) bs[i] = dl[r0 + i] - s * cx[r0 + i];
                    b = medianD(bs, len);
                    line = true;
                    for (int i = 0; i < len; i++) if (Math.abs(dl[r0 + i] - (s * cx[r0 + i] + b)) > P.lineTolMs) line = false;
                }
                if (line) {
                    // encaixe: a reta com a escala a menos de snapTol de uma razão de fps conhecida (ou da 1,0) vira essa razão, com o deslocamento refeito (a deriva fica explicada pelo fps)
                    double ke = k + s, kb = k + s;
                    double bestD = P.snapTol;
                    for (int q = 0; q < P.scales.length; q++) {
                        double dd = Math.abs(ke - P.scales[q]);
                        if (dd <= bestD) { bestD = dd; kb = P.scales[q]; }
                    }
                    double b2 = b;
                    if (kb != ke) {
                        double[] bv = new double[len];
                        for (int i = 0; i < len; i++) bv[i] = dl[r0 + i] + (k - kb) * cx[r0 + i];
                        b2 = medianD(bv, len);
                        boolean fits = true;
                        for (int i = 0; i < len; i++) if (Math.abs(dl[r0 + i] - ((kb - k) * cx[r0 + i] + b2)) > P.lineTolMs) fits = false;
                        if (!fits) { kb = ke; b2 = b; }
                    }
                    from[n] = startOfRun; kk[n] = kb; oo[n] = b2; n++;
                } else {
                    from[n] = startOfRun; kk[n] = k; oo[n] = (double) dl[r0]; n++;
                    for (int i = r0; i < r1; i++) {
                        double kp = k + (double) (dl[i + 1] - dl[i]) / (double) (cx[i + 1] - cx[i]);
                        from[n] = cx[i]; kk[n] = kp; oo[n] = (k * cx[i] + dl[i]) - kp * cx[i]; n++;
                    }
                    from[n] = cx[r1]; kk[n] = k; oo[n] = (double) dl[r1]; n++;
                }
            }
            if (r1 + 1 < m) startOfRun = cutPoint(A, B, scaledSt, pf[r1], pt[r1 + 1], dl[r1], dl[r1 + 1]);
            r0 = r1 + 1;
        }
        E.t = new Xform(Arrays.copyOf(from, n), Arrays.copyOf(kk, n), Arrays.copyOf(oo, n));
    }

    /** onde (tempo da legenda, entre lo e hi) o deslocamento passa de d0 para d1: o corte que menos falas deixa do lado errado */
    static long cutPoint(Track A, Track B, long[] scaledSt, long tLo, long tHi, long d0, long d1) {
        int lo = -1, hi = -1;
        for (int i = 0; i < A.n; i++) {
            if (A.st[i] >= tLo && lo < 0) lo = i;
            if (A.st[i] < tHi) hi = i + 1;
        }
        if (lo < 0 || hi <= lo) return (tLo + tHi) / 2;
        int cnt = hi - lo;
        int[] cls = new int[cnt];
        for (int i = lo; i < hi; i++) {
            long e0 = errAt(B, scaledSt[i] + d0), e1 = errAt(B, scaledSt[i] + d1);
            cls[i - lo] = e1 + 100 < e0 ? 1 : (e0 + 100 < e1 ? -1 : 0);
        }
        // custo da fronteira b: classe +1 antes de b + classe -1 a partir de b
        int c = 0;
        for (int i = 0; i < cnt; i++) if (cls[i] == -1) c++;
        int best = c, bb = 0;
        for (int b = 1; b <= cnt; b++) {
            if (cls[b - 1] == 1) c++; else if (cls[b - 1] == -1) c--;
            if (c < best) { best = c; bb = b; }
        }
        if (bb >= cnt) return tHi;
        return A.st[lo + bb];
    }

    static long errAt(Track B, long x) {
        int q = nearest(B.st, B.n, x);
        return q < 0 ? Long.MAX_VALUE / 4 : Math.abs(B.st[q] - x);
    }

    static void evaluate(Edge E, Track A, Track B, Params P) {
        long[] res = new long[A.n];
        int m = 0;
        for (int i = 0; i < A.n; i++) {
            long x = E.t.mapMs(A.st[i]);
            int q = nearest(B.st, B.n, x);
            if (q < 0) continue;
            long e = Math.abs(B.st[q] - x);
            if (e <= P.matchTol) res[m++] = e;
        }
        E.quality = A.n == 0 ? 0 : m / (double) A.n;
        E.residMs = m == 0 ? 0 : (double) median(res, m);
    }

    // ------------------------------------------------------------------ grupos
    public static final class Groups {
        public Track[] tracks;
        /** grupo de cada legenda (-1 = nenhum: poucas falas) e o pivô de cada grupo */
        public int[] group;
        public int[] root;
        /** transformação de cada legenda para o tempo do pivô do seu grupo (a do pivô é a identidade); null se não tem grupo */
        public Edge[] toRoot;
        public int nGroups;
        public long cpuNs;
        public int alignments, evicted;
        public int[] membersOf(int g) {
            int c = 0;
            for (int i = 0; i < group.length; i++) if (group[i] == g) c++;
            int[] r = new int[c];
            c = 0;
            for (int i = 0; i < group.length; i++) if (group[i] == g) r[c++] = i;
            return r;
        }
        public String describe() {
            StringBuilder sb = new StringBuilder();
            for (int g = 0; g < nGroups; g++) {
                sb.append("grupo ").append(g).append(" pivô=").append(tracks[root[g]].id).append(":\n");
                for (int i : membersOf(g)) {
                    Edge e = toRoot[i];
                    sb.append("  ").append(tracks[i].id);
                    if (i == root[g]) sb.append(" (pivô)\n");
                    else sb.append(String.format(Locale.ROOT, " escala=%.5f q=%.2f resid=%.0fms troços=%d/%d cob=%.2f%s T=%s\n", e.scale, e.quality, e.residMs, e.okPieces, e.infoPieces, e.coverage, e.partial ? " PARCIAL" : "", e.t.describe()));
                }
            }
            for (int i = 0; i < group.length; i++) if (group[i] < 0) sb.append("  sem grupo: ").append(tracks[i].id).append('\n');
            return sb.toString();
        }
    }

    /**
     * Agrupa as legendas pela "mesma montagem". Pivô = a legenda não atribuída com mais falas; as outras alinham-se a ele (estrela: transformação direta, sem compor);
     * as que não se alinham ficam para o grupo seguinte (outra montagem). Determinístico.
     */
    public static Groups cluster(Track[] tracks, Params P) {
        long t0 = System.nanoTime();
        int n = tracks.length;
        Groups G = new Groups();
        G.tracks = tracks;
        G.group = new int[n];
        G.toRoot = new Edge[n];
        Arrays.fill(G.group, -2);
        int[] roots = new int[n];
        int ng = 0;
        for (int i = 0; i < n; i++) if (tracks[i].n < P.minTrackCues) G.group[i] = -1;
        while (true) {
            // candidatos a pivô: as P.pivotCandidates legendas livres com mais falas; pivô = o medoide (a que liga mais legendas "same": cada aresta vale 1, mais 1 se não parcial, mais a qualidade)
            int[] cand = new int[P.pivotCandidates];
            int nc = 0;
            boolean[] used = new boolean[n];
            while (nc < cand.length) {
                int r = -1;
                for (int i = 0; i < n; i++) if (G.group[i] == -2 && !used[i] && (r < 0 || tracks[i].n > tracks[r].n)) r = i;
                if (r < 0) break;
                used[r] = true;
                cand[nc++] = r;
            }
            if (nc == 0) break;
            int free = 0;
            for (int i = 0; i < n; i++) if (G.group[i] == -2) free++;
            int r = cand[0];
            Edge[] bestEdges = null;
            if (nc == 1 || free < 3) {
                bestEdges = new Edge[n];
                for (int i = 0; i < n; i++) {
                    if (G.group[i] != -2 || i == r) continue;
                    bestEdges[i] = align(tracks[i], tracks[r], P);
                    G.alignments++;
                }
            } else {
                double bestScore = -1;
                for (int ci = 0; ci < nc; ci++) {
                    int rc = cand[ci];
                    Edge[] es = new Edge[n];
                    double sc = 0;
                    for (int i = 0; i < n; i++) {
                        if (G.group[i] != -2 || i == rc) continue;
                        es[i] = align(tracks[i], tracks[rc], P);
                        G.alignments++;
                        if (es[i].same) sc += 1.0 + (es[i].partial ? 0.0 : 1.0) + es[i].quality;
                    }
                    if (sc > bestScore + 1e-9) { bestScore = sc; r = rc; bestEdges = es; }
                    // pivô limpo: todas as outras livres ligadas por arestas "same" não parciais: não há melhor medoide a procurar (poupa CPU no caso comum)
                    boolean clean = true;
                    for (int i = 0; i < n; i++) if (es[i] != null && !(es[i].same && !es[i].partial)) clean = false;
                    if (clean && ci == 0) break;
                }
            }
            roots[ng] = r;
            G.group[r] = ng;
            Edge id = new Edge();
            id.a = r; id.b = r; id.same = true; id.quality = 1.0; id.coverage = 1.0; id.t = Xform.affine(1.0, 0.0);
            G.toRoot[r] = id;
            for (int i = 0; i < n; i++) {
                if (G.group[i] != -2 || bestEdges[i] == null) continue;
                Edge e = bestEdges[i];
                e.a = i; e.b = r;
                if (e.same) { G.group[i] = ng; G.toRoot[i] = e; }
            }
            ng++;
        }
        G.nGroups = ng;
        G.root = Arrays.copyOf(roots, ng);
        // as que ficaram -2 já não existem (cada uma é pivô de si mesma no mais); por segurança
        for (int i = 0; i < n; i++) if (G.group[i] == -2) G.group[i] = -1;
        if (P.verifyCycles) verifyCycles(G, P);
        G.cpuNs = System.nanoTime() - t0;
        return G;
    }

    /** o inverso numérico de uma transformação monótona (bisseção em [lo, hi]); y fora do intervalo devolve o extremo */
    static double invert(Xform t, double y, double lo, double hi) {
        for (int i = 0; i < 40; i++) {
            double mid = (lo + hi) / 2;
            if (t.map(mid) < y) lo = mid; else hi = mid;
        }
        return (lo + hi) / 2;
    }

    /**
     * Consistência de ciclos: para pares de membros (i, j) de um grupo (fora o pivô) alinha-se i a j diretamente e compara-se com T_j^-1(T_i(t)). O membro que mais discorda
     * (com os outros) sai do grupo (fica sem grupo: a mesma montagem não está provada). Poucos pares: o custo é de ~1 alinhamento por par.
     */
    static void verifyCycles(Groups G, Params P) {
        for (int g = 0; g < G.nGroups; g++) {
            int[] mem = G.membersOf(g);
            int cnt = 0;
            int[] bad = new int[G.tracks.length];
            int[] tot = new int[G.tracks.length];
            for (int a = 0; a < mem.length && cnt < P.cycleMaxPairs; a++) {
                for (int b = a + 1; b < mem.length && cnt < P.cycleMaxPairs; b++) {
                    int i = mem[a], j = mem[b];
                    if (i == G.root[g] || j == G.root[g] || G.toRoot[i].partial || G.toRoot[j].partial) continue;
                    cnt++;
                    Edge e = align(G.tracks[i], G.tracks[j], P);
                    G.alignments++;
                    tot[i]++; tot[j]++;
                    boolean ok = e.same;
                    if (ok) {
                        Track A = G.tracks[i];
                        int agree = 0, n = 0;
                        for (int q = 0; q < P.cycleSamples; q++) {
                            long t = A.st[(int) ((long) (A.n - 1) * q / Math.max(1, P.cycleSamples - 1))];
                            double viaRoot = G.toRoot[i].t.map((double) t);
                            double direct = G.toRoot[j].t.map(e.t.map((double) t));
                            n++;
                            if (Math.abs(viaRoot - direct) <= P.cycleTolMs) agree++;
                        }
                        ok = agree >= P.cycleAgreeFrac * n;
                    }
                    if (!ok) { bad[i]++; bad[j]++; }
                }
            }
            // quem tem mais discordâncias sai (uma de cada vez, se discorda em mais de metade dos seus pares)
            int worst = -1;
            for (int i : mem) if (tot[i] > 0 && bad[i] * 2 > tot[i] && (worst < 0 || bad[i] > bad[worst] || (bad[i] == bad[worst] && G.toRoot[i].quality < G.toRoot[worst].quality - 1e-9))) worst = i;
            if (worst >= 0) { G.group[worst] = -1; G.toRoot[worst] = null; G.evicted++; }
        }
    }
}
