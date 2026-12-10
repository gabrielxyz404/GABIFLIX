package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;

/**
 * Legendas v5 / trocos: correção POR TROÇOS (cortes) com duas provas independentes. Só corre quando o árbitro de um só troço não aplicou (REJECT / NEED_MORE / SEGMENT_MISMATCH).
 * <p>
 * Prova (a), consenso por tempos: outra legenda (qualquer grupo, ou o próprio grupo do pivô) alinha-se ao pivô com um deslocamento antes de um ponto e com outro depois (salto >= consJumpMs),
 * e o ponto cai numa pausa entre falas (da outra legenda ou do pivô). Isto só PROPÕE pontos de corte.
 * Prova (b), áudio: com as fronteiras de (a), cada troço tem o seu deslocamento medido nas janelas desse troço (blocos que tocam uma fronteira não contam); cada troço precisa de pelo menos
 * minRegionsPerPiece regiões independentes que apoiem o deslocamento do troço (z da região >= zSupport), e o modelo por troços tem de ganhar contra TODAS as alternativas com os mesmos blocos
 * (um só deslocamento global em cada escala, "sem correção", outros modelos por troços): Z >= zApply (depois de uma penalização por troço a mais) e margem >= margin.
 * No máximo maxPieces troços, cada um com pelo menos minPieceFrac do filme; falas num troço sem prova (na zona entre fronteiras) recusam. Sem prova: não aplica.
 * Núcleo puro (sem Android).
 */
public final class Trocos {
    private Trocos() {}

    public static final class Params {
        public int maxPieces = 3;
        public double minPieceFrac = 0.10;
        public int minRegionsPerPiece = 2;
        public double zApply = 7.5, margin = 2.5;
        /** cada troço, sozinho, tem de ter um pico com este z (padronizado pelo fundo do próprio troço) */
        public double pieceZMin = 4.5;
        /** penalização (em z) por troço além do primeiro: um modelo com mais parâmetros ganha sempre algum z ao acaso */
        public double penPerPiece = 1.5;
        /** salto mínimo (ms) entre troços vizinhos no áudio; e no consenso */
        public double minJumpMs = 1000, consJumpMs = 1200;
        /** pausa (ms) mínima entre falas no ponto de corte (da outra legenda ou do pivô) */
        public double pauseMs = 700;
        /** a prova (a) é obrigatória; false = SÓ PARA MEDIR (a bancada regista o que aconteceria sem ela; o produto nunca o liga) */
        public boolean requireConsensus = true;
        /** exigir que o salto do áudio concorde com o do consenso (a outra legenda inteira em relação ao filme) a menos de agreeTolMs */
        public boolean requireAgree = true;
        public double agreeTolMs = 600;
        public int maxCuts = 4;
        public double cutMergeMs = 30_000;
        /** falas do pivô na zona sem prova entre duas fronteiras: no máximo isto (o maior de zoneFalasMin e zoneFalasFrac das falas) */
        public int zoneFalasMin = 2;
        public double zoneFalasFrac = 0.01;
        /** janelas curtas extra pedidas para provar os troços */
        public int extraWins = 8;
        /** o refino por troço só soma até isto (ms) */
        public double refineMaxMs = 400;
        /** o bloco que apoia cada lado de uma fronteira tem de estar a menos disto (ms) da zona do corte; senão pedem-se janelas junto à fronteira (a sonda a edgeProbeMs da zona) */
        public double maxEdgeMs = 300_000, edgeProbeMs = 100_000;
        /** nenhum bloco de um troço pode ter um pico forte noutro atraso e não apoiar o do troço (como o árbitro, maxContra) */
        public int maxContra = 0;
        // ---- especificação da auditoria externa (nats = a unidade do LLR do Arbiter: se ele mudar a definição, mudam estes limiares)
        /** ganho (nats) do modelo por troços sobre o modelo único nos mesmos blocos: modo A (corte visto no consenso) total; modo B (corte só pelo áudio) por corte */
        public double gainA = 6.0, gainB = 12.0;
        /** modo B ligado (corte só pelo áudio, localizado por busca binária): nas medições da bancada o modo A é o do produto até haver prova */
        public boolean modeB = false;
        /** DP sobre as regiões: custo (nats) de um corte e saltos permitidos (ms); duas tramas ou menos = o mesmo patamar */
        public double lambdaCut = 6.0, cutMinMs = 1500, cutMaxMs = 180_000;
        public int sameFrames = 2;
        /** modo B: troço >= 15 % do filme ou >= 10 min */
        public double minPieceFracB = 0.15, minPieceMsB = 600_000;
        /** modo A: uma região forte basta num troço com menos de cleanPieceFrac do filme se o consenso está limpo (os saltos concordam com o áudio) */
        public double strongRegionZ = 4.0, cleanPieceFrac = 0.20;
        /** localização do corte: sondas curtas em busca binária (s1 - s2 >= probeDecide decide), pára com incerteza <= locMaxUncertMs; encaixa na maior pausa >= snapPauseMs */
        public int probes = 3;
        public long probeLenMs = 15_000;
        public double probeDecide = 2.0, locMaxUncertMs = 120_000, snapPauseMs = 4000;
        /** segurança do modo B (2.ª ronda da auditoria): salto mínimo, sonda fora da amostra (nats), veto de fim, escala vizinha da família 1,001 */
        public int dpScales = 1;   // escalas do DP do modo B (a melhor do árbitro; mais custa uma tabela cada)
        public double bMinJumpMs = 2500, oosNats = 3.0, endVetoMs = 15_000, driftNeighbour = 1.001;
        /** depois das sondas, uma incerteza maior que isto (ms) recusa: as falas dessa zona ficariam sem prova */
        public double locAcceptMs = 240_000;
        /** bordas sem áudio ouvido (< edgeLo ou > edgeHi do filme): pede 1 sonda a 5 % / 95 % (o patamar vizinho estende-se sem contradição) */
        public double edgeLo = 0.15, edgeHi = 0.85;
        /** um bloco que no atraso de outro troço tem z >= crossZ (mais zSupportShort se curto), mais crossGap acima do seu, e não apoia o seu: contradição cruzada */
        public double crossZ = 2.5, crossGap = 2.5;
    }

    /** um ponto de corte proposto pelo consenso, no tempo do PIVÔ: [pb, pa] é a zona do pivô que a outra legenda não tem (pa = pb se não há) */
    public static final class Cut {
        public double pb, pa, jumpS;
        public int nConf = 1;
        public double gapS, gapP;
        public String srcs = "";
        /** corte localizado só pelo áudio (modo B) */
        public boolean audioOnly;
        public double mid() { return pb; }
    }

    public static final int NONE = 0, APPLY = 1, NEED_MORE = 2, REJECT = 3;
    public static final String[] STATE = {"NONE", "APPLY", "NEED_MORE", "REJECT"};

    public static final class Result {
        public int state = NONE;
        public int g = -1;
        public double k = 1.0;
        /** fronteiras no tempo do pivô e deslocamento (pivô -> ficheiro: t_ficheiro = k * t_pivô + d) de cada troço */
        public double[] cutPivot = new double[0], d = new double[0], pieceZ = new double[0];
        public int[] support = new int[0];
        public double zSum, total, alt, margin;
        public String why = "", diag = "";
        /** fraçõs do filme onde pôr janelas curtas (troço com apoio a menos) e o deslocamento do troço a usar para escolher a fala */
        public ArrayList<double[]> need = new ArrayList<>();
        public int nCuts, nModels;
        /** zona de cada fronteira no tempo do ficheiro e a distância (ms) do bloco mais próximo de cada lado; contradições nos troços */
        public double[] zl = new double[0], zh = new double[0], edgeL = new double[0], edgeR = new double[0];
        public int contra;
        public double gainNats = Double.NaN;
        public boolean edgeLoNeed, edgeHiNeed, audioOnly;
        /** por bloco de cada troço: "troço:segundo do filme:z no atraso do troço:maior z noutro atraso" (só números) */
        public String blocks = "";
        /** o resultado melhor, mesmo sem aplicar (para registo) */
        public String best = "";
        public double jumpAudioMs = Double.NaN, jumpConsMs = Double.NaN;
        public boolean consensusProof, agreeAll;
    }

    // ------------------------------------------------------------------ (a) pontos de corte propostos pelo consenso
    public static ArrayList<Cut> consensusCuts(Consensus.Track[] tr, Consensus.Groups G, int g, Consensus.Params CP, Params P) {
        ArrayList<Cut> out = new ArrayList<>();
        int piv = G.root[g];
        Consensus.Track pt = tr[piv];
        int aligns = 0;
        for (int i = 0; i < tr.length; i++) {
            if (i == piv || tr[i].n < CP.minTrackCues) continue;
            Consensus.Edge e;
            if (G.group[i] == g && G.toRoot[i] != null) e = G.toRoot[i];
            else {
                if (aligns >= 8) continue;
                aligns++;
                e = Consensus.align(tr[i], pt, CP);
            }
            if (e == null || e.t == null || e.t.from.length < 2 || e.okPieces < 2) continue;
            for (int q = 1; q < e.t.from.length; q++) {
                double f = e.t.from[q];
                double pb = e.t.k[q - 1] * f + e.t.off[q - 1], pa = e.t.k[q] * f + e.t.off[q];
                double jump = pa - pb;
                if (Math.abs(jump) < P.consJumpMs) continue;
                Cut c = new Cut();
                c.pb = pb;
                c.pa = Math.max(pa, pb);
                c.jumpS = jump;
                c.gapS = gapAt(tr[i], (long) f);
                c.gapP = gapAround(pt, (long) (pb - 2000), (long) (c.pa + 2000));
                c.srcs = tr[i].id.startsWith("p") ? "p" : "r";
                if (!(c.gapS >= P.pauseMs || c.gapP >= P.pauseMs)) continue;
                out.add(c);
            }
        }
        // junta os cortes do mesmo sítio e do mesmo tamanho (várias legendas a confirmar o mesmo salto)
        out.sort((a, b) -> Double.compare(a.pb, b.pb));
        ArrayList<Cut> m = new ArrayList<>();
        for (Cut c : out) {
            Cut last = m.isEmpty() ? null : m.get(m.size() - 1);
            if (last != null && Math.abs(c.pb - last.pb) <= P.cutMergeMs && Math.abs(c.jumpS - last.jumpS) <= 600) { last.nConf++; if (!last.srcs.contains(c.srcs)) last.srcs += c.srcs; }
            else m.add(c);
        }
        m.sort((a, b) -> a.nConf != b.nConf ? Integer.compare(b.nConf, a.nConf) : Double.compare(Math.abs(b.jumpS), Math.abs(a.jumpS)));
        while (m.size() > P.maxCuts) m.remove(m.size() - 1);
        m.sort((a, b) -> Double.compare(a.pb, b.pb));
        return m;
    }

    /** pausa antes da primeira fala que começa em t ou depois (ms) */
    static double gapAt(Consensus.Track t, long x) {
        int q = 0;
        while (q < t.n && t.st[q] < x) q++;
        if (q >= t.n || q == 0) return 0;
        long prevEnd = 0;
        for (int j = Math.max(0, q - 5); j < q; j++) prevEnd = Math.max(prevEnd, Math.min(t.en[j], t.st[j] + 7000));
        return t.st[q] - prevEnd;
    }

    /** a maior pausa entre falas consecutivas que toca [lo, hi] */
    static double gapAround(Consensus.Track t, long lo, long hi) {
        double best = 0;
        for (int j = 1; j < t.n; j++) {
            long a = Math.min(t.en[j - 1], t.st[j - 1] + 7000), b = t.st[j];
            if (b < lo) continue;
            if (a > hi) break;
            best = Math.max(best, b - a);
        }
        return best;
    }

    // ------------------------------------------------------------------ tabelas por região (rápidas)
    /** a região: blocos, centro e extensão no tempo do ficheiro */
    static final class Reg {
        int n;
        double c, t0 = 1e18, t1 = -1e18;
        boolean shortOnly = true;
        ArrayList<Arbiter.Obs> blocks = new ArrayList<>();
    }

    /** por escala k: o LLR (milésimos de nat) e o e (z da região, limitado a zCap) de cada região em cada atraso; short para caber em poucos MB */
    static final class Tab {
        double k;
        int R, M;
        short[][] ell, e;
    }

    static Reg[] regionsOfObs(Arbiter.Obs[] obs, int R, Arbiter.Params AB) {
        Reg[] reg = new Reg[R];
        for (int r = 0; r < R; r++) reg[r] = new Reg();
        for (Arbiter.Obs o : obs) {
            Reg g = reg[o.region];
            double hw = o.shortBlock ? 10_000 : AB.blockMs / 2.0;
            g.n++; g.c += o.uMs; g.t0 = Math.min(g.t0, o.uMs - hw); g.t1 = Math.max(g.t1, o.uMs + hw);
            if (!o.shortBlock) g.shortOnly = false;
            g.blocks.add(o);
        }
        for (Reg g : reg) if (g.n > 0) g.c /= g.n;
        return reg;
    }

    /** tabela do LLR por z (passo 0,01) para não chamar exp nos 30 mil atrasos de cada região */
    static double[] lut(Arbiter.Params AB) {
        int n = (int) ((20.0 - AB.zFloor) / 0.01) + 2;
        double[] t = new double[n];
        for (int i = 0; i < n; i++) t[i] = Arbiter.llr(AB.zFloor + i * 0.01, AB);
        return t;
    }

    static Tab buildTab(Arbiter.Obs[] obs, int R, double k, boolean withE, Arbiter.Params AB, double[] lut) {
        int Q = AB.lagFrames, M = 2 * Q + 1;
        Tab T = new Tab();
        T.k = k; T.R = R; T.M = M;
        T.ell = new short[R][M];
        if (withE) T.e = new short[R][M];
        int nb = obs.length;
        double alpha = 1.0 - 1.0 / k;
        int[] cnt = new int[R];
        for (Arbiter.Obs o : obs) cnt[o.region]++;
        // por região, em varrimento sequencial: uma linha de soma (reutilizada) e a conversão para as tabelas curtas
        double[] row = new double[M];
        for (int r = 0; r < R; r++) {
            if (cnt[r] == 0) continue;
            Arrays.fill(row, 0);
            for (Arbiter.Obs o : obs) {
                if (o.region != r) continue;
                int sh = (int) Math.floor(alpha * o.uMs / AB.frameMs + 0.5);
                float[] z = o.z;
                int lo = Math.max(0, -sh), hi = Math.min(M, z.length - sh);
                for (int mi = lo; mi < hi; mi++) row[mi] += z[mi + sh];
            }
            double inv = 1.0 / Math.sqrt(cnt[r]);
            short[] el = T.ell[r], ee = withE ? T.e[r] : null;
            for (int mi = 0; mi < M; mi++) {
                double e = row[mi] * inv;
                double x;
                if (e > AB.zCap) { x = AB.zCap + AB.capSlope * (e - AB.zCap); if (ee != null) ee[mi] = (short) Math.round(AB.zCap * 1000.0); }
                else { x = e < AB.zFloor ? AB.zFloor : e; if (ee != null) ee[mi] = (short) Math.round(e * 1000.0); }
                int li = (int) ((x - AB.zFloor) / 0.01 + 0.5);
                if (li >= lut.length) li = lut.length - 1;
                el[mi] = (short) Math.round(lut[li] * 1000.0);
            }
        }
        return T;
    }

    // ------------------------------------------------------------------ (b) o ajuste por troços
    static final class Fit {
        int J;
        double k;
        double[] d, z, sc, mu, sd, maxE;
        int[] sup, nreg, pieceOf;
        double[] zl, zh;      // zona (tempo do ficheiro) de cada fronteira
        double zSum;
        boolean full;         // todos os troços têm regiões
        ArrayList<Arbiter.Obs>[] parts;
        int contra, cross;
        double[] edgeL, edgeR;
        double[] S1;          // soma dos LLR das regiões mantidas (um só deslocamento, a mesma escala)
    }

    /** {índice do pico, valor, média do fundo, desvio do fundo, z} */
    static double[] peakStat(double[] S, Arbiter.Params P) {
        int M = S.length, bi = 0;
        for (int i = 1; i < M; i++) if (S[i] > S[bi]) bi = i;
        double[] bg = bgOf(S, bi, P);
        return new double[]{bi, S[bi], bg[0], bg[1], (S[bi] - bg[0]) / bg[1]};
    }

    static double[] bgOf(double[] S, int bi, Arbiter.Params P) {
        double mu = 0, s2 = 0;
        int c = 0;
        for (int i = 0; i < S.length; i++) if (Math.abs(i - bi) > P.bgExcl) { mu += S[i]; s2 += S[i] * S[i]; c++; }
        mu /= Math.max(1, c);
        return new double[]{mu, Math.sqrt(Math.max(1e-12, s2 / Math.max(1, c) - mu * mu))};
    }

    public static double zAt(Arbiter.Obs o, double k, double d, Arbiter.Params AB) {
        int p0 = AB.lagFrames + (int) Math.floor((1.0 - 1.0 / k) * o.uMs / AB.frameMs + 0.5) + (int) Math.round(d / (AB.frameMs * k));
        return p0 >= 0 && p0 < o.z.length ? o.z[p0] : 0;
    }

    static double[] sumRows(Tab T, java.util.List<Integer> rows) {
        double[] S = new double[T.M];
        for (int r : rows) { short[] a = T.ell[r]; for (int m = 0; m < T.M; m++) S[m] += a[m]; }
        for (int m = 0; m < T.M; m++) S[m] /= 1000.0;
        return S;
    }

    @SuppressWarnings("unchecked")
    static Fit fit(Tab T, Reg[] reg, ArrayList<Cut> sel, double dInit, Arbiter.Params AB, Params P) {
        int J = sel.size() + 1, R = T.R;
        double k = T.k;
        Fit F = new Fit();
        F.J = J; F.k = k;
        F.d = new double[J];
        Arrays.fill(F.d, dInit);
        F.z = new double[J]; F.sc = new double[J]; F.mu = new double[J]; F.sd = new double[J]; F.maxE = new double[J];
        F.sup = new int[J]; F.nreg = new int[J];
        F.zl = new double[Math.max(0, J - 1)]; F.zh = new double[Math.max(0, J - 1)];
        F.pieceOf = new int[R];
        final double slack = 2000;
        for (int it = 0; it < 4; it++) {
            for (int c = 0; c < J - 1; c++) {
                double lo = k * sel.get(c).pb + F.d[c], hi = k * sel.get(c).pa + F.d[c + 1];
                F.zl[c] = Math.min(lo, hi); F.zh[c] = Math.max(lo, hi);
            }
            ArrayList<ArrayList<Integer>> rows = new ArrayList<>();
            for (int j = 0; j < J; j++) rows.add(new ArrayList<>());
            for (int r = 0; r < R; r++) {
                F.pieceOf[r] = -1;
                if (reg[r].n == 0) continue;
                for (int j = 0; j < J; j++) {
                    boolean afterPrev = j == 0 || reg[r].t0 - slack >= F.zh[j - 1];
                    boolean beforeNext = j == J - 1 || reg[r].t1 + slack <= F.zl[j];
                    if (afterPrev && beforeNext) { rows.get(j).add(r); F.pieceOf[r] = j; break; }
                }
            }
            boolean full = true;
            double[] nd = F.d.clone();
            for (int j = 0; j < J; j++) {
                if (rows.get(j).isEmpty()) { full = false; F.sup[j] = 0; F.nreg[j] = 0; F.z[j] = 0; continue; }
                double[] S = sumRows(T, rows.get(j));
                double[] ps = peakStat(S, AB);
                int bi = (int) ps[0];
                nd[j] = (bi - AB.lagFrames) * (double) AB.frameMs * k;
                F.sc[j] = ps[1]; F.mu[j] = ps[2]; F.sd[j] = ps[3]; F.z[j] = ps[4];
                int sup = 0;
                F.maxE[j] = 0;
                for (int r : rows.get(j)) {
                    double e = T.e[r][bi] / 1000.0;
                    if (e >= AB.zSupport + (reg[r].shortOnly ? AB.zSupportShort : 0)) sup++;
                    F.maxE[j] = Math.max(F.maxE[j], e);
                }
                F.sup[j] = sup; F.nreg[j] = rows.get(j).size();
            }
            F.full = full;
            boolean same = true;
            for (int j = 0; j < J; j++) if (Math.abs(nd[j] - F.d[j]) > 2.0 * AB.frameMs * k) same = false;
            F.d = nd;
            if (same || !full) break;
        }
        for (int c = 0; c < J - 1; c++) {
            double lo = k * sel.get(c).pb + F.d[c], hi = k * sel.get(c).pa + F.d[c + 1];
            F.zl[c] = Math.min(lo, hi); F.zh[c] = Math.max(lo, hi);
        }
        double num = 0, den = 0;
        for (int j = 0; j < J; j++) { num += F.sc[j] - F.mu[j]; den += F.sd[j] * F.sd[j]; }
        F.zSum = den > 0 ? num / Math.sqrt(den) : 0;
        return F;
    }

    /** contradições, blocos que se ajustam ao deslocamento de outro troço e distância das fronteiras: só para os modelos que ainda podem ganhar (custa um varrimento dos blocos) */
    @SuppressWarnings("unchecked")
    static void checks(Fit F, Reg[] reg, Arbiter.Params AB, Params P) {
        int J = F.J;
        double k = F.k;
        F.parts = new ArrayList[J];
        for (int j = 0; j < J; j++) F.parts[j] = new ArrayList<>();
        for (int r = 0; r < reg.length; r++) if (F.pieceOf[r] >= 0) F.parts[F.pieceOf[r]].addAll(reg[r].blocks);
        F.contra = 0; F.cross = 0;
        F.edgeL = new double[Math.max(0, J - 1)]; F.edgeR = new double[Math.max(0, J - 1)];
        Arrays.fill(F.edgeL, 1e12); Arrays.fill(F.edgeR, 1e12);
        for (int j = 0; j < J; j++) {
            Arbiter.Cand cc = new Arbiter.Cand();
            cc.k = k; cc.m = (int) Math.round(F.d[j] / (AB.frameMs * k));
            if (!F.parts[j].isEmpty()) F.contra += Arbiter.contradictions(F.parts[j].toArray(new Arbiter.Obs[0]), cc, AB);
            for (Arbiter.Obs o : F.parts[j]) {
                double own = zAt(o, k, F.d[j], AB);
                for (int i = 0; i < J; i++) {
                    if (i == j) continue;
                    double oth = zAt(o, k, F.d[i], AB);
                    if (own < AB.zSupport && oth >= P.crossZ + (o.shortBlock ? AB.zSupportShort : 0) && oth - own >= P.crossGap) { F.cross++; break; }
                }
                double hw = o.shortBlock ? 10_000 : AB.blockMs / 2.0;
                if (j < J - 1) F.edgeL[j] = Math.min(F.edgeL[j], F.zl[j] - (o.uMs + hw));
                if (j > 0) F.edgeR[j - 1] = Math.min(F.edgeR[j - 1], (o.uMs - hw) - F.zh[j - 1]);
            }
        }
    }

    static String f0(double x) { return String.format(Locale.ROOT, "%.0f", x); }

    /**
     * Avalia os modelos por troços (1 ou 2 cortes entre os propostos) e devolve o veredicto. A escala dos modelos é a das primeiras (no máximo 2) de kSet; as alternativas
     * de um só deslocamento usam todas as de kSet. CPU: uma tabela por escala (a única parte cara) e depois só somas de linhas.
     * @param obs observações do grupo (já com regiões); @param mask as falas do pivô (para a zona sem prova)
     */
    public static Result evaluate(Arbiter.Obs[] obs, int g, Cue[] mask, ArrayList<Cut> cuts, double[] kSet, double curK, double curD, long durMs, Arbiter.Params AB, Params P) {
        Result res = new Result();
        res.g = g;
        res.nCuts = cuts.size();
        if (cuts.isEmpty()) { res.state = NONE; res.why = "sem pontos de corte"; return res; }
        if (obs.length == 0) { res.state = NONE; res.why = "sem blocos"; return res; }
        int R = 0;
        for (Arbiter.Obs o : obs) R = Math.max(R, o.region + 1);
        Reg[] reg = regionsOfObs(obs, R, AB);
        boolean hasCur = !Double.isNaN(curK) && !Double.isNaN(curD);
        int nSpeech = 0;
        for (Cue c : mask) if (c.speech) nSpeech++;
        double[] lut = lut(AB);
        int nModelK = Math.min(2, kSet.length);
        Tab[] tabs = new Tab[kSet.length];
        for (int i = 0; i < kSet.length; i++) tabs[i] = buildTab(obs, R, kSet[i], i < nModelK, AB, lut);
        ArrayList<ArrayList<Cut>> subsets = new ArrayList<>();
        for (int i = 0; i < cuts.size(); i++) { ArrayList<Cut> s = new ArrayList<>(); s.add(cuts.get(i)); subsets.add(s); }
        if (P.maxPieces >= 3) for (int i = 0; i < cuts.size(); i++) for (int j = i + 1; j < cuts.size(); j++) {
            ArrayList<Cut> s = new ArrayList<>(); s.add(cuts.get(i)); s.add(cuts.get(j)); subsets.add(s);
        }
        class Cand { Fit f; ArrayList<Cut> sel; double total, alt; boolean valid; String why = ""; }
        ArrayList<Cand> cands = new ArrayList<>();
        ArrayList<Integer> allRows = new ArrayList<>();
        for (int r = 0; r < R; r++) if (reg[r].n > 0) allRows.add(r);
        for (int ki = 0; ki < nModelK; ki++) {
            Tab T = tabs[ki];
            double k = T.k;
            double[] Sall = sumRows(T, allRows);
            ArrayList<Double> inits = new ArrayList<>();
            ArrayList<Integer> pk = new ArrayList<>();
            double[] tmp = Sall.clone();
            for (int t = 0; t < 2; t++) {
                int bi = 0;
                for (int i = 1; i < tmp.length; i++) if (tmp[i] > tmp[bi]) bi = i;
                inits.add((bi - AB.lagFrames) * (double) AB.frameMs * k);
                for (int i = Math.max(0, bi - AB.bgExcl); i <= Math.min(tmp.length - 1, bi + AB.bgExcl); i++) tmp[i] = -1e18;
            }
            double lp = Math.log(Arbiter.priorOf(AB, k, hasCur ? curK : Double.NaN, hasCur));
            for (ArrayList<Cut> sel : subsets) {
                Cand best = null;
                for (double d0 : inits) {
                    Fit f = fit(T, reg, sel, d0, AB, P);
                    Cand c = new Cand();
                    c.f = f; c.sel = sel;
                    c.total = f.zSum - P.penPerPiece * (f.J - 1) + lp;
                    if (best == null || (f.full && (!best.f.full || c.total > best.total))) best = c;
                }
                cands.add(best);
            }
        }
        res.nModels = cands.size();
        // validade estrutural barata
        for (Cand c : cands) {
            Fit f = c.f;
            c.valid = f.full;
            if (!f.full) { c.why = "troço sem regiões"; continue; }
            for (int j = 0; j + 1 < f.J; j++) if (Math.abs(f.d[j + 1] - f.d[j]) < P.minJumpMs) { c.valid = false; c.why = "salto do áudio < " + f0(P.minJumpMs) + " ms"; }
            if (!c.valid) continue;
            boolean audioOnlyM = c.sel.get(0).audioOnly;
            if (audioOnlyM) {
                for (int j = 0; j + 1 < f.J; j++) if (Math.abs(f.d[j + 1] - f.d[j]) < P.bMinJumpMs) { c.valid = false; c.why = "modo B: salto " + f0(Math.abs(f.d[j + 1] - f.d[j])) + " ms < " + f0(P.bMinJumpMs); }
                if (!c.valid) continue;
                // veto de fim: o último troço projetado não pode passar da duração do ficheiro
                double endP = 0;
                for (Cue cu : mask) if (cu.speech) endP = Math.max(endP, cu.endMs);
                double lastEnd = f.k * endP + f.d[f.J - 1];
                if (lastEnd > durMs + P.endVetoMs) { c.valid = false; c.why = String.format(Locale.ROOT, "modo B: fim da legenda projetado em %.0f s > duração %.0f s + %.0f s", lastEnd / 1000, durMs / 1000.0, P.endVetoMs / 1000); }
                if (!c.valid) continue;
            }
            for (int j = 0; j < f.J; j++) {
                double lo = j == 0 ? 0 : f.zh[j - 1], hi = j == f.J - 1 ? durMs : f.zl[j];
                boolean sizeOk = audioOnlyM ? (hi - lo >= P.minPieceFracB * durMs || hi - lo >= P.minPieceMsB) : hi - lo >= P.minPieceFrac * durMs;
                if (!sizeOk) { c.valid = false; c.why = "troço " + j + " pequeno demais (" + f0((hi - lo) / 1000) + " s)"; }
            }
            if (!c.valid) continue;
            int zone = 0;
            for (int q = 0; q < f.J - 1; q++) {
                double a = c.sel.get(q).pb, b = c.sel.get(q).pa;
                for (Cue cu : mask) if (cu.speech && cu.startMs > a && cu.startMs < b) zone++;
            }
            if (zone > Math.max(P.zoneFalasMin, P.zoneFalasFrac * nSpeech)) { c.valid = false; c.why = zone + " falas do pivô numa zona sem prova"; }
        }
        // do melhor para o pior: o primeiro que passa as contradições é o melhor modelo
        ArrayList<Cand> order = new ArrayList<>();
        for (Cand c : cands) if (c.valid) order.add(c);
        order.sort((x, y) -> Double.compare(y.total, x.total));
        Cand best = null;
        String firstWhy = "";
        for (Cand c : order) {
            checks(c.f, reg, AB, P);
            if (c.f.cross > P.maxContra) { c.valid = false; c.why = c.f.cross + " bloco(s) ajustam-se melhor ao deslocamento de outro troço"; }
            else if (c.f.contra > P.maxContra) { c.valid = false; c.why = c.f.contra + " bloco(s) com pico forte noutro atraso dentro de um troço"; }
            if (c.valid) { best = c; break; }
            if (firstWhy.isEmpty()) firstWhy = c.why;
        }
        res.consensusProof = !cuts.isEmpty() && !cuts.get(0).audioOnly;
        if (best == null) {
            res.state = REJECT;
            StringBuilder w = new StringBuilder("nenhum modelo válido:");
            int shown = 0;
            Cand sparse = null;
            for (Cand c : cands) {
                if (shown++ < 4) w.append(" [J=").append(c.f.J).append(" k=").append(String.format(Locale.ROOT, "%.5f", c.f.k)).append(" d=").append(Arrays.toString(Arrays.stream(c.f.d).mapToLong(Math::round).toArray())).append(' ').append(c.why).append(']');
                if (!c.f.full && (sparse == null || c.total > sparse.total)) sparse = c;
            }
            res.why = w.toString();
            if (sparse != null) {
                fill(res, sparse.f, sparse.sel, g);
                res.edgeL = new double[0]; res.edgeR = new double[0];
                res.need = needFor(res, durMs, P);
                if (!res.need.isEmpty()) res.state = NEED_MORE;
            }
            return res;
        }
        Fit f = best.f;
        // alternativas nos MESMOS blocos: um só deslocamento em cada escala (e "sem correção"), e os outros modelos distintos
        ArrayList<Integer> keptRows = new ArrayList<>();
        for (int r = 0; r < R; r++) if (f.pieceOf[r] >= 0) keptRows.add(r);
        double altBest = -1e18, singleSc = 0;
        for (int i = 0; i < kSet.length; i++) {
            double k = kSet[i];
            double[] S = sumRows(tabs[i], keptRows);
            double[] ps = peakStat(S, AB);
            double lp = Math.log(Arbiter.priorOf(AB, k, hasCur ? curK : Double.NaN, hasCur));
            altBest = Math.max(altBest, ps[4] + lp);
            if (Math.abs(k - f.k) < 1e-9) singleSc = ps[1];
            if (hasCur && Math.abs(k - curK) < 1e-9) {
                int ci = (int) Math.floor(curD / (AB.frameMs * k) + 0.5) + AB.lagFrames;
                if (ci >= 0 && ci < S.length) {
                    double[] bg = bgOf(S, (int) ps[0], AB);
                    altBest = Math.max(altBest, (S[ci] - bg[0]) / bg[1] + lp);
                }
            }
        }
        Cand second = null;
        for (Cand c : cands) {
            if (!c.valid || c == best) continue;
            boolean sameStruct = c.sel.equals(best.sel) && Math.abs(c.f.k - best.f.k) <= 0.0015;
            if (sameStruct) continue;
            if (second == null || c.total > second.total) second = c;
        }
        if (second != null) altBest = Math.max(altBest, second.total);
        fill(res, f, best.sel, g);
        res.zSum = f.zSum; res.total = best.total; res.alt = altBest; res.margin = best.total - altBest;
        double multi = 0;
        for (int j = 0; j < f.J; j++) multi += f.sc[j];
        double singleBest = singleSc;
        // saída cedo: se o ganho bruto sobre o modelo único (esta escala) já não chega, as escalas vizinhas não mudam o veredicto (só podem baixar o ganho)
        if (best.sel.get(0).audioOnly && multi - singleSc >= P.gainB * (f.J - 1)) {
            // o ganho tem de ser sobre o MELHOR modelo único de qualquer escala, incluindo as vizinhas da família 1,001
            ArrayList<Double> sc = new ArrayList<>();
            for (double kk : kSet) { sc.add(kk); }
            sc.add(f.k * P.driftNeighbour); sc.add(f.k / P.driftNeighbour);
            for (double kk : sc) {
                Tab tn = null;
                for (Tab tt : tabs) if (tt != null && Math.abs(tt.k - kk) < 1e-12) tn = tt;
                if (tn == null) tn = buildTab(obs, R, kk, false, AB, lut);
                double[] ps2 = peakStat(sumRows(tn, keptRows), AB);
                singleBest = Math.max(singleBest, ps2[1]);
            }
        }
        res.gainNats = multi - singleBest;
        if (f.J >= 2) {
            res.jumpAudioMs = f.d[1] - f.d[0];
            res.jumpConsMs = -best.sel.get(0).jumpS;
        }
        res.best = String.format(Locale.ROOT, "J=%d k=%.5f d=%s cortes_pivo_s=%s pz=%s apoio=%s regioes=%s zsum=%.1f total=%.1f alt=%.1f margem=%.1f ganho=%.1f saltoAudio=%s saltoCons=%s",
                f.J, f.k, Arrays.toString(Arrays.stream(f.d).mapToLong(Math::round).toArray()), Arrays.toString(Arrays.stream(res.cutPivot).mapToLong(x -> Math.round(x / 1000)).toArray()),
                fmtArr(f.z), Arrays.toString(f.sup), Arrays.toString(f.nreg), f.zSum, best.total, altBest, res.margin, res.gainNats, f0(res.jumpAudioMs), f0(res.jumpConsMs));
        {
            StringBuilder bb = new StringBuilder();
            for (int j = 0; j < f.J; j++) {
                double alpha = 1.0 - 1.0 / f.k;
                int m = (int) Math.round(f.d[j] / (AB.frameMs * f.k));
                for (Arbiter.Obs o : f.parts[j]) {
                    int p0 = AB.lagFrames + (int) Math.floor(alpha * o.uMs / AB.frameMs + 0.5) + m;
                    double at = p0 >= 0 && p0 < o.z.length ? o.z[p0] : 0;
                    bb.append(j).append(':').append(o.uMs / 1000).append(':').append(String.format(Locale.ROOT, "%.1f", at)).append(o.shortBlock ? "s " : " ");
                }
            }
            res.blocks = bb.toString().trim();
        }
        // as condições de aplicação
        StringBuilder why = new StringBuilder();
        boolean ok = true, needMore = false;
        res.audioOnly = best.sel.get(0).audioOnly;
        res.agreeAll = true;
        for (int j = 0; j + 1 < f.J; j++) {
            double ja = f.d[j + 1] - f.d[j], jc = -best.sel.get(j).jumpS;
            if (Math.abs(ja - jc) > P.agreeTolMs) res.agreeAll = false;
        }
        for (int j = 0; j < f.J; j++) {
            double spanLo = j == 0 ? 0 : f.zh[j - 1], spanHi = j == f.J - 1 ? durMs : f.zl[j];
            boolean cleanStrong = !res.audioOnly && res.agreeAll && f.sup[j] == 1 && f.maxE[j] >= P.strongRegionZ && (spanHi - spanLo) < P.cleanPieceFrac * durMs;
            if (f.sup[j] < P.minRegionsPerPiece && !cleanStrong) { ok = false; needMore = true; why.append(" troço ").append(j).append(" com apoio ").append(f.sup[j]).append(" < ").append(P.minRegionsPerPiece).append(';'); }
            if (f.z[j] < P.pieceZMin) { ok = false; why.append(String.format(Locale.ROOT, " troço %d com z %.1f < %.1f;", j, f.z[j], P.pieceZMin)); }
        }
        for (int j = 0; j + 1 < f.J; j++) {
            if (f.edgeL[j] > P.maxEdgeMs || f.edgeR[j] > P.maxEdgeMs) { ok = false; needMore = true; why.append(String.format(Locale.ROOT, " fronteira %d sem blocos a menos de %.0f s (esq %.0f dir %.0f s);", j, P.maxEdgeMs / 1000, Math.min(f.edgeL[j], 9e9) / 1000, Math.min(f.edgeR[j], 9e9) / 1000)); }
        }
        double needGain = res.audioOnly ? P.gainB * (f.J - 1) : P.gainA;
        if (res.gainNats < needGain) { ok = false; why.append(String.format(Locale.ROOT, " ganho %.1f nats < %.1f;", res.gainNats, needGain)); }
        if (best.total < P.zApply) { ok = false; why.append(String.format(Locale.ROOT, " Z %.1f < %.1f;", best.total, P.zApply)); }
        if (res.margin < P.margin) { ok = false; why.append(String.format(Locale.ROOT, " margem %.1f < %.1f;", res.margin, P.margin)); }
        if (P.requireAgree && !res.audioOnly && !res.agreeAll) { ok = false; why.append(" o salto do áudio não concorda com o do consenso;"); }
        {
            double mn = 1e18, mx = -1e18;
            for (int r : keptRows) { mn = Math.min(mn, reg[r].c); mx = Math.max(mx, reg[r].c); }
            res.edgeLoNeed = mn > P.edgeLo * durMs;
            res.edgeHiNeed = mx < P.edgeHi * durMs;
            if (ok && (res.edgeLoNeed || res.edgeHiNeed)) { ok = false; needMore = true; why.append(" sem áudio ouvido numa borda do filme;"); }
        }
        res.why = why.toString();
        if (ok) { res.state = APPLY; return res; }
        res.state = REJECT;
        if (needMore && f.zSum >= 5.0) {
            res.need = needFor(res, durMs, P);
            if (!res.need.isEmpty()) res.state = NEED_MORE;
        }
        return res;
    }

    static void fill(Result res, Fit f, ArrayList<Cut> sel, int g) {
        res.zl = f.zl.clone(); res.zh = f.zh.clone(); res.edgeL = f.edgeL == null ? new double[0] : f.edgeL.clone(); res.edgeR = f.edgeR == null ? new double[0] : f.edgeR.clone(); res.contra = f.contra + f.cross;
        res.g = g; res.k = f.k; res.d = f.d.clone(); res.pieceZ = f.z.clone(); res.support = f.sup.clone();
        res.cutPivot = new double[f.J - 1];
        for (int j = 0; j < f.J - 1; j++) res.cutPivot[j] = sel.get(j).pb;
    }

    static String fmtArr(double[] a) {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < a.length; i++) b.append(i > 0 ? "," : "").append(String.format(Locale.ROOT, "%.1f", a[i]));
        return b.append(']').toString();
    }

    /** janelas a pedir: {fração central, d do troço, k, início, fim, banda (fração do filme)}: no meio dos troços com apoio a menos e junto das fronteiras sem blocos perto */
    public static ArrayList<double[]> needFor(Result r, long durMs, Params P) {
        ArrayList<double[]> out = new ArrayList<>();
        if (r == null || r.d.length == 0) return out;
        int J = r.d.length;
        double[] lo = new double[J], hi = new double[J];
        for (int j = 0; j < J; j++) {
            lo[j] = j == 0 ? 0 : r.k * r.cutPivot[j - 1] + r.d[j];
            hi[j] = j == J - 1 ? durMs : r.k * r.cutPivot[j] + r.d[j];
        }
        double band = 60_000.0 / durMs;
        for (int j = 0; j + 1 < J && j < r.zl.length; j++) {
            if (j < r.edgeL.length && r.edgeL[j] > P.maxEdgeMs) out.add(new double[]{(r.zl[j] - P.edgeProbeMs) / durMs, r.d[j], r.k, 0, 0, band});
            if (j < r.edgeR.length && r.edgeR[j] > P.maxEdgeMs) out.add(new double[]{(r.zh[j] + P.edgeProbeMs) / durMs, r.d[j + 1], r.k, 0, 0, band});
        }
        if (r.edgeLoNeed) out.add(new double[]{0.05, r.d[0], r.k, 0, 0, 0.02});
        if (r.edgeHiNeed) out.add(new double[]{0.95, r.d[J - 1], r.k, 0, 0, 0.02});
        for (int j = 0; j < J; j++) {
            int s = j < r.support.length ? r.support[j] : 0;
            if (s >= P.minRegionsPerPiece) continue;
            double a = Math.max(0, lo[j]), b = Math.min(durMs, hi[j]);
            if (b - a < 0.08 * durMs) continue;
            for (double q : new double[]{0.5, 0.25, 0.75}) out.add(new double[]{(a + q * (b - a)) / durMs, r.d[j], r.k, a, b, 0.05});
        }
        return out;
    }

    // ------------------------------------------------------------------ modo B: cortes só pelo áudio (DP sobre as regiões)
    /** um modelo de c cortes encontrado pela DP: níveis d (ms, pivô -> ficheiro) por troço e, por corte, o intervalo de tempo do ficheiro [tA, tB] entre o fim da última região do patamar anterior e o início da primeira do seguinte */
    public static final class AudioCand {
        public double k, gain;
        public double[] d, tA, tB;
        public int cuts;
        public int[] supportPerPiece;
        public String note = "";
    }

    /**
     * DP sobre as regiões (por ordem de tempo): V[r,m,c] = l_r(m) + max_m' (V[r-1,m',c'] - C(m',m)); C = 0 se |m-m'| <= sameFrames, lambdaCut se o salto está entre cutMinMs e cutMaxMs (c' = c-1), proibido fora disso.
     * Uma só escala k por modelo, no máximo 2 cortes (3 troços). Só devolve os caminhos cujo ganho sobre o melhor nível único é >= gainB por corte e em que cada troço tem pelo menos minRegionsPerPiece regiões de apoio.
     */
    public static ArrayList<AudioCand> audioCandidates(Arbiter.Obs[] obs, double[] kSet, Arbiter.Params AB, Params P) {
        ArrayList<AudioCand> out = new ArrayList<>();
        int R = 0;
        for (Arbiter.Obs o : obs) R = Math.max(R, o.region + 1);
        if (R < 2 * P.minRegionsPerPiece) return out;
        Reg[] reg = regionsOfObs(obs, R, AB);
        double[] lut = lut(AB);
        ArrayList<Integer> act = new ArrayList<>();
        for (int r = 0; r < R; r++) if (reg[r].n > 0) act.add(r);
        act.sort((x, y) -> Double.compare(reg[x].c, reg[y].c));
        int A = act.size();
        if (A < 2 * P.minRegionsPerPiece) return out;
        for (int ki = 0; ki < Math.min(P.dpScales, kSet.length); ki++) {
            double k = kSet[ki];
            Tab T = buildTab(obs, R, k, true, AB, lut);
            double[] Sall = sumRows(T, act);
            ArrayList<Integer> lv = new ArrayList<>();
            double[] tmp = Sall.clone();
            for (int t = 0; t < 3; t++) {
                int bi = 0;
                for (int i = 1; i < tmp.length; i++) if (tmp[i] > tmp[bi]) bi = i;
                addLevel(lv, bi, P.sameFrames);
                for (int i = Math.max(0, bi - AB.bgExcl); i <= Math.min(tmp.length - 1, bi + AB.bgExcl); i++) tmp[i] = -1e18;
            }
            for (int r : act) {
                double[] x = new double[T.M];
                for (int i = 0; i < T.M; i++) x[i] = T.e[r][i] / 1000.0;
                for (int t = 0; t < 3; t++) {
                    int bi = 0;
                    for (int i = 1; i < x.length; i++) if (x[i] > x[bi]) bi = i;
                    if (x[bi] < 1.0) break;
                    addLevel(lv, bi, P.sameFrames);
                    for (int i = Math.max(0, bi - 50); i <= Math.min(x.length - 1, bi + 50); i++) x[i] = -1e9;
                }
            }
            lv.sort(null);
            int L = lv.size();
            double[][] ell = new double[A][L], raw = new double[A][L];
            for (int a = 0; a < A; a++) for (int l = 0; l < L; l++) {
                int mi = lv.get(l);
                double mxl = -1e18, mxe = -1e18;
                for (int q = Math.max(0, mi - P.sameFrames); q <= Math.min(T.M - 1, mi + P.sameFrames); q++) { mxl = Math.max(mxl, T.ell[act.get(a)][q] / 1000.0); mxe = Math.max(mxe, T.e[act.get(a)][q] / 1000.0); }
                ell[a][l] = mxl; raw[a][l] = mxe;
            }
            int C = 3;
            double NEG = -1e18;
            double[][][] V = new double[A][L][C];
            int[][][] fl = new int[A][L][C];
            for (double[][] a2 : V) for (double[] b2 : a2) Arrays.fill(b2, NEG);
            for (int l = 0; l < L; l++) V[0][l][0] = ell[0][l];
            for (int a = 1; a < A; a++) for (int l = 0; l < L; l++) for (int c = 0; c < C; c++) {
                double bestPrev = NEG; int bp = -1;
                for (int q = 0; q < L; q++) {
                    int dm = Math.abs(lv.get(q) - lv.get(l));
                    double cost; int pc;
                    if (dm <= P.sameFrames) { cost = 0; pc = c; }
                    else {
                        double jump = dm * (double) AB.frameMs * k;
                        if (jump < P.cutMinMs || jump > P.cutMaxMs || c == 0) continue;
                        cost = P.lambdaCut; pc = c - 1;
                    }
                    double v = V[a - 1][q][pc];
                    if (v <= NEG / 2) continue;
                    v -= cost;
                    if (v > bestPrev) { bestPrev = v; bp = q * C + pc; }
                }
                if (bp >= 0) { V[a][l][c] = bestPrev + ell[a][l]; fl[a][l][c] = bp; }
            }
            double single = NEG;
            for (int l = 0; l < L; l++) single = Math.max(single, V[A - 1][l][0]);
            for (int c = 1; c < C; c++) {
                int bl = -1; double bv = NEG;
                for (int l = 0; l < L; l++) if (V[A - 1][l][c] > bv) { bv = V[A - 1][l][c]; bl = l; }
                if (bl < 0) continue;
                double gain = bv + P.lambdaCut * c - single;
                if (gain < P.gainB * c) continue;
                int[] path = new int[A];
                int cl = bl, cc = c;
                for (int a = A - 1; a >= 0; a--) {
                    path[a] = cl;
                    int bp = fl[a][cl][cc];
                    if (a > 0) { cc = bp % C; cl = bp / C; }
                }
                ArrayList<int[]> runs = new ArrayList<>();
                int st = 0;
                for (int a = 1; a <= A; a++) if (a == A || Math.abs(lv.get(path[a]) - lv.get(path[st])) > P.sameFrames) { runs.add(new int[]{st, a - 1}); st = a; }
                if (runs.size() != c + 1) continue;
                AudioCand ac = new AudioCand();
                ac.k = k; ac.gain = gain; ac.cuts = c;
                ac.d = new double[runs.size()]; ac.tA = new double[c]; ac.tB = new double[c]; ac.supportPerPiece = new int[runs.size()];
                boolean ok = true;
                for (int q = 0; q < runs.size(); q++) {
                    int[] rn = runs.get(q);
                    ac.d[q] = (lv.get(path[rn[0]]) - AB.lagFrames) * (double) AB.frameMs * k;
                    int sup = 0;
                    for (int a = rn[0]; a <= rn[1]; a++) if (raw[a][path[a]] >= AB.zSupport + (reg[act.get(a)].shortOnly ? AB.zSupportShort : 0)) sup++;
                    ac.supportPerPiece[q] = sup;
                    if (sup < P.minRegionsPerPiece) ok = false;
                    if (q < c) { ac.tA[q] = reg[act.get(rn[1])].t1; ac.tB[q] = reg[act.get(runs.get(q + 1)[0])].t0; }
                }
                ac.note = "k=" + String.format(Locale.ROOT, "%.5f", k) + " cortes=" + c + " ganho=" + String.format(Locale.ROOT, "%.1f", gain) + " d=" + Arrays.toString(Arrays.stream(ac.d).mapToLong(Math::round).toArray()) + " apoio=" + Arrays.toString(ac.supportPerPiece);
                if (!ok) { ac.note += " (apoio curto)"; ac.cuts = -ac.cuts; }
                out.add(ac);
            }
        }
        out.sort((x, y) -> Double.compare(y.gain, x.gain));
        return out;
    }

    static void addLevel(ArrayList<Integer> lv, int m, int tol) {
        for (int q : lv) if (Math.abs(q - m) <= tol) return;
        lv.add(m);
    }

    /** a maior pausa entre falas (>= snapPauseMs) cujo centro cai em [loP, hiP] (tempo do pivô): o centro dessa pausa; NaN se não há */
    public static double snapToPause(Cue[] mask, double loP, double hiP, Params P) {
        return snapToPause(mask, loP, hiP, P.snapPauseMs);
    }

    /** a pausa serve só para POSICIONAR o corte, nunca para recusar: sem pausa >= snapPauseMs usa a maior que houver e, sem nenhuma, o meio do intervalo */
    public static double snapPositioned(Cue[] mask, double loP, double hiP, Params P) {
        double a = snapToPause(mask, loP, hiP, P.snapPauseMs);
        if (Double.isNaN(a)) a = snapToPause(mask, loP, hiP, 1.0);
        return Double.isNaN(a) ? (loP + hiP) / 2 : a;
    }

    public static double snapToPause(Cue[] mask, double loP, double hiP, double minGap) {
        double bestGap = 0, bestAt = Double.NaN;
        Cue prev = null;
        for (Cue c : mask) {
            if (!c.speech) continue;
            if (prev != null) {
                double a = Math.min(prev.endMs, prev.startMs + 7000), b = c.startMs;
                double gap = b - a, mid = (a + b) / 2;
                if (gap >= minGap && mid >= loP && mid <= hiP && gap > bestGap) { bestGap = gap; bestAt = mid; }
            }
            if (prev == null || c.startMs >= prev.startMs) prev = c;
        }
        return bestAt;
    }

    // ------------------------------------------------------------------ a transformação final
    /** compõe: tempo da legenda -> tempo do pivô (T, por partes) -> ficheiro (k * t + d[j] com a fronteira j no tempo do pivô) */
    public static Consensus.Xform compose(Consensus.Xform T, double[] cutPivot, double k, double[] d) {
        ArrayList<Double> bp = new ArrayList<>();
        for (int i = 1; i < T.from.length; i++) bp.add((double) T.from[i]);
        for (double c : cutPivot) bp.add(V5Flow.invert(T, c));
        java.util.Collections.sort(bp);
        int n = bp.size() + 1;
        long[] from = new long[n];
        double[] kk = new double[n], oo = new double[n];
        from[0] = Long.MIN_VALUE / 4;
        for (int i = 1; i < n; i++) from[i] = Math.round(bp.get(i - 1));
        for (int i = 0; i < n; i++) {
            double tm;
            if (n == 1) tm = 0;
            else if (i == 0) tm = from[1] - 1e6;
            else if (i == n - 1) tm = from[n - 1] + 1e6;
            else tm = (from[i] + from[i + 1]) / 2.0;
            int s = T.seg(tm);
            double pv = T.map(tm);
            int j = 0;
            for (double c : cutPivot) if (pv >= c) j++;
            kk[i] = k * T.k[s];
            oo[i] = k * T.off[s] + d[Math.min(j, d.length - 1)];
        }
        ArrayList<Integer> keep = new ArrayList<>();
        for (int i = 0; i < n; i++) if (i == 0 || Math.abs(kk[i] - kk[i - 1]) > 1e-12 || Math.abs(oo[i] - oo[i - 1]) > 1e-6) keep.add(i);
        long[] f2 = new long[keep.size()];
        double[] k2 = new double[keep.size()], o2 = new double[keep.size()];
        for (int q = 0; q < keep.size(); q++) { f2[q] = from[keep.get(q)]; k2[q] = kk[keep.get(q)]; o2[q] = oo[keep.get(q)]; }
        return new Consensus.Xform(f2, k2, o2);
    }
}
