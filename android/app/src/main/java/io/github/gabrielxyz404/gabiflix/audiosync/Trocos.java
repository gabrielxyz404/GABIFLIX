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
        /** um bloco que no atraso de outro troço tem z >= crossZ (mais zSupportShort se curto), mais crossGap acima do seu, e não apoia o seu: contradição cruzada */
        public double crossZ = 2.5, crossGap = 2.5;
    }

    /** um ponto de corte proposto pelo consenso, no tempo do PIVÔ: [pb, pa] é a zona do pivô que a outra legenda não tem (pa = pb se não há) */
    public static final class Cut {
        public double pb, pa, jumpS;
        public int nConf = 1;
        public double gapS, gapP;
        public String srcs = "";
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

    // ------------------------------------------------------------------ (b) o ajuste por troços
    static final class Fit {
        int J;
        double k;
        double[] d, z, sc, mu, sd;
        int[] sup, nblk, nreg;
        double[] zl, zh;      // zona (tempo do ficheiro) de cada fronteira
        ArrayList<Arbiter.Obs> kept = new ArrayList<>();
        double zSum;
        boolean full;         // todos os troços têm blocos
        Arbiter.Obs[][] parts;
        int contra, cross;
        double[] edgeL, edgeR;
    }

    /** {índice do pico, valor, média do fundo, desvio do fundo, z} */
    static double[] peakStat(double[] S, Arbiter.Params P) {
        int M = S.length, bi = 0;
        for (int i = 1; i < M; i++) if (S[i] > S[bi]) bi = i;
        double mu = 0, s2 = 0;
        int c = 0;
        for (int i = 0; i < M; i++) if (Math.abs(i - bi) > P.bgExcl) { mu += S[i]; s2 += S[i] * S[i]; c++; }
        mu /= Math.max(1, c);
        double sd = Math.sqrt(Math.max(1e-12, s2 / Math.max(1, c) - mu * mu));
        return new double[]{bi, S[bi], mu, sd, (S[bi] - mu) / sd};
    }

    static double[] bgOf(double[] S, int bi, Arbiter.Params P) {
        double mu = 0, s2 = 0;
        int c = 0;
        for (int i = 0; i < S.length; i++) if (Math.abs(i - bi) > P.bgExcl) { mu += S[i]; s2 += S[i] * S[i]; c++; }
        mu /= Math.max(1, c);
        return new double[]{mu, Math.sqrt(Math.max(1e-12, s2 / Math.max(1, c) - mu * mu))};
    }

    static double zAt(Arbiter.Obs o, double k, double d, Arbiter.Params AB) {
        int p0 = AB.lagFrames + (int) Math.floor((1.0 - 1.0 / k) * o.uMs / AB.frameMs + 0.5) + (int) Math.round(d / (AB.frameMs * k));
        return p0 >= 0 && p0 < o.z.length ? o.z[p0] : 0;
    }

    static boolean[] shortRegions(Arbiter.Obs[] obs, int R) {
        boolean[] sr = new boolean[R];
        Arrays.fill(sr, true);
        for (Arbiter.Obs o : obs) if (!o.shortBlock) sr[o.region] = false;
        return sr;
    }

    static Fit fit(Arbiter.Obs[] obs, int R, double k, ArrayList<Cut> sel, double dInit, Arbiter.Params AB, Params P, long durMs) {
        int J = sel.size() + 1;
        Fit F = new Fit();
        F.J = J; F.k = k;
        F.d = new double[J];
        Arrays.fill(F.d, dInit);
        F.z = new double[J]; F.sc = new double[J]; F.mu = new double[J]; F.sd = new double[J];
        F.sup = new int[J]; F.nblk = new int[J]; F.nreg = new int[J];
        F.zl = new double[Math.max(0, J - 1)]; F.zh = new double[Math.max(0, J - 1)];
        final double slack = 2000;
        for (int it = 0; it < 5; it++) {
            for (int c = 0; c < J - 1; c++) {
                double lo = k * sel.get(c).pb + F.d[c], hi = k * sel.get(c).pa + F.d[c + 1];
                F.zl[c] = Math.min(lo, hi); F.zh[c] = Math.max(lo, hi);
            }
            ArrayList<ArrayList<Arbiter.Obs>> sub = new ArrayList<>();
            for (int j = 0; j < J; j++) sub.add(new ArrayList<>());
            F.kept.clear();
            for (Arbiter.Obs o : obs) {
                double hw = o.shortBlock ? 10_000 : AB.blockMs / 2.0;
                for (int j = 0; j < J; j++) {
                    boolean afterPrev = j == 0 || o.uMs - hw - slack >= F.zh[j - 1];
                    boolean beforeNext = j == J - 1 || o.uMs + hw + slack <= F.zl[j];
                    if (afterPrev && beforeNext) { sub.get(j).add(o); F.kept.add(o); break; }
                }
            }
            boolean full = true;
            F.parts = new Arbiter.Obs[J][];
            for (int j = 0; j < J; j++) F.parts[j] = sub.get(j).toArray(new Arbiter.Obs[0]);
            double[] nd = F.d.clone();
            boolean[] sr = shortRegions(obs, R);
            for (int j = 0; j < J; j++) {
                Arbiter.Obs[] so = sub.get(j).toArray(new Arbiter.Obs[0]);
                F.nblk[j] = so.length;
                if (so.length == 0) { full = false; F.sup[j] = 0; F.nreg[j] = 0; F.z[j] = 0; continue; }
                double[][] e = new double[R][2 * AB.lagFrames + 1];
                double[] S = Arbiter.sumCurve(so, R, k, AB, e);
                double[] ps = peakStat(S, AB);
                int bi = (int) ps[0];
                nd[j] = (bi - AB.lagFrames) * (double) AB.frameMs * k;
                F.sc[j] = ps[1]; F.mu[j] = ps[2]; F.sd[j] = ps[3]; F.z[j] = ps[4];
                boolean[] has = new boolean[R];
                for (Arbiter.Obs o : so) has[o.region] = true;
                int sup = 0, nr = 0;
                for (int r = 0; r < R; r++) {
                    if (!has[r]) continue;
                    nr++;
                    if (e[r][bi] >= AB.zSupport + (sr[r] ? AB.zSupportShort : 0)) sup++;
                }
                F.sup[j] = sup; F.nreg[j] = nr;
            }
            F.full = full;
            boolean same = true;
            for (int j = 0; j < J; j++) if (Math.abs(nd[j] - F.d[j]) > 2.0 * AB.frameMs * k) same = false;
            F.d = nd;
            if (same || !full) break;
        }
        // as zonas finais com os d finais
        for (int c = 0; c < J - 1; c++) {
            double lo = k * sel.get(c).pb + F.d[c], hi = k * sel.get(c).pa + F.d[c + 1];
            F.zl[c] = Math.min(lo, hi); F.zh[c] = Math.max(lo, hi);
        }
        double num = 0, den = 0;
        for (int j = 0; j < J; j++) { num += F.sc[j] - F.mu[j]; den += F.sd[j] * F.sd[j]; }
        F.zSum = den > 0 ? num / Math.sqrt(den) : 0;
        // contradições e distância dos blocos às fronteiras
        F.contra = 0; F.cross = 0;
        F.edgeL = new double[Math.max(0, J - 1)]; F.edgeR = new double[Math.max(0, J - 1)];
        Arrays.fill(F.edgeL, 1e12); Arrays.fill(F.edgeR, 1e12);
        for (int j = 0; j < J; j++) {
            Arbiter.Cand cc = new Arbiter.Cand();
            cc.k = k; cc.m = (int) Math.round(F.d[j] / (AB.frameMs * k));
            if (F.parts[j].length > 0) F.contra += Arbiter.contradictions(F.parts[j], cc, AB);
            for (Arbiter.Obs o : F.parts[j]) {
                // um bloco que se ajusta ao deslocamento de OUTRO troço (z claro) e não ao do seu: o corte está no sítio errado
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
        return F;
    }

    /** o melhor modelo de UM só deslocamento (cada escala) nos mesmos blocos: {total, z, k, d} do melhor, e o total da hipótese "sem correção" (NaN se não há) */
    static double[] singleAlt(Arbiter.Obs[] kept, int R, double[] kSet, double curK, double curD, Arbiter.Params AB) {
        double best = -1e18, bz = 0, bk = 1, bd = 0, cur = Double.NaN;
        boolean hasCur = !Double.isNaN(curK) && !Double.isNaN(curD);
        for (double k : kSet) {
            double[] S = Arbiter.sumCurve(kept, R, k, AB, null);
            double[] ps = peakStat(S, AB);
            double lp = Math.log(Arbiter.priorOf(AB, k, hasCur ? curK : Double.NaN, hasCur));
            double tot = ps[4] + lp;
            if (tot > best) { best = tot; bz = ps[4]; bk = k; bd = (ps[0] - AB.lagFrames) * (double) AB.frameMs * k; }
            if (hasCur && Math.abs(k - curK) < 1e-9) {
                int ci = (int) Math.floor(curD / (AB.frameMs * k) + 0.5) + AB.lagFrames;
                if (ci >= 0 && ci < S.length) {
                    double[] bg = bgOf(S, (int) ps[0], AB);
                    double zc = (S[ci] - bg[0]) / bg[1];
                    cur = zc + lp;
                }
            }
        }
        return new double[]{best, bz, bk, bd, cur};
    }

    static String f0(double x) { return String.format(Locale.ROOT, "%.0f", x); }

    /**
     * Avalia os modelos por troços (1 ou 2 cortes entre os propostos) para as escalas de kSet e devolve o veredicto.
     * @param obs observações do grupo (já com regiões); @param mask as falas do pivô (para a zona sem prova)
     */
    public static Result evaluate(Arbiter.Obs[] obs, int g, Cue[] mask, ArrayList<Cut> cuts, double[] kSet, double curK, double curD, long durMs, Arbiter.Params AB, Params P) {
        Result res = new Result();
        res.g = g;
        res.nCuts = cuts.size();
        if (cuts.isEmpty() && P.requireConsensus) { res.state = NONE; res.why = "sem pontos de corte do consenso"; return res; }
        if (obs.length == 0) { res.state = NONE; res.why = "sem blocos"; return res; }
        int R = 0;
        for (Arbiter.Obs o : obs) R = Math.max(R, o.region + 1);
        boolean hasCur = !Double.isNaN(curK) && !Double.isNaN(curD);
        int nSpeech = 0;
        for (Cue c : mask) if (c.speech) nSpeech++;
        // candidatos de d inicial: os 3 melhores picos globais de cada escala
        ArrayList<ArrayList<Cut>> subsets = new ArrayList<>();
        for (int i = 0; i < cuts.size(); i++) { ArrayList<Cut> s = new ArrayList<>(); s.add(cuts.get(i)); subsets.add(s); }
        if (P.maxPieces >= 3) for (int i = 0; i < cuts.size(); i++) for (int j = i + 1; j < cuts.size(); j++) {
            ArrayList<Cut> s = new ArrayList<>(); s.add(cuts.get(i)); s.add(cuts.get(j)); subsets.add(s);
        }
        class Cand { Fit f; ArrayList<Cut> sel; double total, alt, altZ, curTot; boolean valid; String why = ""; double[] sa; }
        ArrayList<Cand> cands = new ArrayList<>();
        for (double k : kSet) {
            double[] Sall = Arbiter.sumCurve(obs, R, k, AB, null);
            ArrayList<Double> inits = new ArrayList<>();
            Arbiter.Cand[] pk = Arbiter.peaks(Sall, 3, AB);
            for (Arbiter.Cand c : pk) inits.add(c.m * (double) AB.frameMs * k);
            double lp = Math.log(Arbiter.priorOf(AB, k, hasCur ? curK : Double.NaN, hasCur));
            for (ArrayList<Cut> sel : subsets) {
                Cand best = null;
                for (double d0 : inits) {
                    Fit f = fit(obs, R, k, sel, d0, AB, P, durMs);
                    Cand c = new Cand();
                    c.f = f; c.sel = sel;
                    c.total = f.zSum - P.penPerPiece * (f.J - 1) + lp;
                    if (best == null || (f.full && (!best.f.full || c.total > best.total))) best = c;
                }
                cands.add(best);
            }
        }
        res.nModels = cands.size();
        // validade estrutural de cada modelo
        for (Cand c : cands) {
            Fit f = c.f;
            c.valid = f.full;
            if (!f.full) { c.why = "troço sem blocos"; continue; }
            for (int j = 0; j + 1 < f.J; j++) if (Math.abs(f.d[j + 1] - f.d[j]) < P.minJumpMs) { c.valid = false; c.why = "salto do áudio < " + f0(P.minJumpMs) + " ms"; }
            if (!c.valid) continue;
            // troços com pelo menos minPieceFrac do filme (tempo do ficheiro)
            for (int j = 0; j < f.J; j++) {
                double lo = j == 0 ? 0 : f.zh[j - 1], hi = j == f.J - 1 ? durMs : f.zl[j];
                if (hi - lo < P.minPieceFrac * durMs) { c.valid = false; c.why = "troço " + j + " com menos de " + f0(100 * P.minPieceFrac) + "% do filme"; }
            }
            if (!c.valid) continue;
            if (f.cross > P.maxContra) { c.valid = false; c.why = f.cross + " bloco(s) ajustam-se melhor ao deslocamento de outro troço"; continue; }
            if (f.contra > P.maxContra) { c.valid = false; c.why = f.contra + " bloco(s) com pico forte noutro atraso dentro de um troço"; continue; }
            // falas do pivô na zona sem prova
            int zone = 0;
            for (int q = 0; q < f.J - 1; q++) {
                double a = c.sel.get(q).pb, b = c.sel.get(q).pa;
                for (Cue cu : mask) if (cu.speech && cu.startMs > a && cu.startMs < b) zone++;
            }
            if (zone > Math.max(P.zoneFalasMin, P.zoneFalasFrac * nSpeech)) { c.valid = false; c.why = zone + " falas do pivô numa zona sem prova"; }
        }
        // alternativas nos MESMOS blocos de cada modelo
        for (Cand c : cands) {
            if (!c.valid) continue;
            double[] sa = singleAlt(c.f.kept.toArray(new Arbiter.Obs[0]), R, kSet, curK, curD, AB);
            c.sa = sa;
            c.alt = sa[0];
            if (!Double.isNaN(sa[4])) c.alt = Math.max(c.alt, sa[4]);
        }
        // o melhor modelo e a melhor alternativa distinta
        Cand best = null;
        for (Cand c : cands) if (c.valid && (best == null || c.total > best.total)) best = c;
        res.consensusProof = !cuts.isEmpty();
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
                res.need = needFor(res, durMs, P);
                if (!res.need.isEmpty()) res.state = NEED_MORE;
            }
            return res;
        }
        double altBest = best.alt;
        Cand second = null;
        for (Cand c : cands) {
            if (!c.valid || c == best) continue;
            boolean sameStruct = c.sel.equals(best.sel) && Math.abs(c.f.k - best.f.k) <= 0.0015;
            if (sameStruct) continue;
            if (second == null || c.total > second.total) second = c;
        }
        if (second != null) altBest = Math.max(altBest, second.total);
        Fit f = best.f;
        fill(res, f, best.sel, g);
        res.zSum = f.zSum; res.total = best.total; res.alt = altBest; res.margin = best.total - altBest;
        if (f.J >= 2) {
            res.jumpAudioMs = f.d[1] - f.d[0];
            res.jumpConsMs = -best.sel.get(0).jumpS;     // se a outra legenda é inteira em relação ao filme, o salto do áudio é o simétrico do salto do consenso
        }
        StringBuilder dg = new StringBuilder();
        dg.append(String.format(Locale.ROOT, "J=%d k=%.5f d=%s cortes_pivo_s=%s pz=%s apoio=%s blocos=%s zsum=%.1f total=%.1f alt=%.1f margem=%.1f saltoAudio=%s saltoCons=%s",
                f.J, f.k, Arrays.toString(Arrays.stream(f.d).mapToLong(Math::round).toArray()), Arrays.toString(Arrays.stream(res.cutPivot).mapToLong(x -> Math.round(x / 1000)).toArray()),
                fmtArr(f.z), Arrays.toString(f.sup), Arrays.toString(f.nblk), f.zSum, best.total, altBest, res.margin, f0(res.jumpAudioMs), f0(res.jumpConsMs)));
        res.best = dg.toString();
        {
            StringBuilder bb = new StringBuilder();
            for (int j = 0; j < f.J; j++) {
                double alpha = 1.0 - 1.0 / f.k;
                int m = (int) Math.round(f.d[j] / (AB.frameMs * f.k));
                for (Arbiter.Obs o : f.parts[j]) {
                    int p0 = AB.lagFrames + (int) Math.floor(alpha * o.uMs / AB.frameMs + 0.5) + m;
                    double at = p0 >= 0 && p0 < o.z.length ? o.z[p0] : 0, alt = -1e9;
                    for (int q = 0; q < o.z.length; q++) if (Math.abs(q - p0) > AB.jumpTolFrames && o.z[q] > alt) alt = o.z[q];
                    bb.append(j).append(':').append(o.uMs / 1000).append(':').append(String.format(Locale.ROOT, "%.1f:%.1f", at, alt)).append(o.shortBlock ? "s " : " ");
                }
            }
            res.blocks = bb.toString().trim();
        }
        // as condições de aplicação
        StringBuilder why = new StringBuilder();
        boolean ok = true, needMore = false;
        for (int j = 0; j < f.J; j++) {
            if (f.sup[j] < P.minRegionsPerPiece) { ok = false; needMore = true; why.append(" troço ").append(j).append(" com apoio ").append(f.sup[j]).append(" < ").append(P.minRegionsPerPiece).append(';'); }
            if (f.z[j] < P.pieceZMin) { ok = false; why.append(String.format(Locale.ROOT, " troço %d com z %.1f < %.1f;", j, f.z[j], P.pieceZMin)); }
        }
        for (int j = 0; j + 1 < f.J; j++) {
            if (f.edgeL[j] > P.maxEdgeMs || f.edgeR[j] > P.maxEdgeMs) { ok = false; needMore = true; why.append(String.format(Locale.ROOT, " fronteira %d sem blocos a menos de %.0f s (esq %.0f dir %.0f s);", j, P.maxEdgeMs / 1000, Math.min(f.edgeL[j], 9e9) / 1000, Math.min(f.edgeR[j], 9e9) / 1000)); }
        }
        if (best.total < P.zApply) { ok = false; why.append(String.format(Locale.ROOT, " Z %.1f < %.1f;", best.total, P.zApply)); }
        if (res.margin < P.margin) { ok = false; why.append(String.format(Locale.ROOT, " margem %.1f < %.1f;", res.margin, P.margin)); }
        res.agreeAll = true;
        for (int j = 0; j + 1 < f.J; j++) {
            double ja = f.d[j + 1] - f.d[j], jc = -best.sel.get(j).jumpS;
            if (Math.abs(ja - jc) > P.agreeTolMs) res.agreeAll = false;
        }
        if (P.requireAgree && !res.agreeAll) { ok = false; why.append(" o salto do áudio não concorda com o do consenso;"); }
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
        for (int j = 0; j < J; j++) {
            int s = j < r.support.length ? r.support[j] : 0;
            if (s >= P.minRegionsPerPiece) continue;
            double a = Math.max(0, lo[j]), b = Math.min(durMs, hi[j]);
            if (b - a < 0.08 * durMs) continue;
            for (double q : new double[]{0.5, 0.25, 0.75}) out.add(new double[]{(a + q * (b - a)) / durMs, r.d[j], r.k, a, b, 0.05});
        }
        return out;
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
