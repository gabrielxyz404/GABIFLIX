package io.github.gabrielxyz404.gabiflix;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.gabrielxyz404.gabiflix.audiosync.Consensus;
import io.github.gabrielxyz404.gabiflix.audiosync.Cue;
import io.github.gabrielxyz404.gabiflix.audiosync.Window;

/**
 * MODO VERDADE do teste de legendas: o ORÁCULO. Java puro (sem Android), provado na JVM e reutilizado pela ferramenta offline (tools/modo-verdade).
 *
 * Dado o áudio de MUITAS janelas espalhadas pelo filme (30-40 janelas de 20-30 s, já passadas pelo VAD do produto) e UMA legenda (PT candidata ou referência EN),
 * diz, de forma independente do árbitro do produto, se a legenda bate com o filme e como:
 *  - por janela e por escala, a correlação normalizada (NCC) entre a fala do áudio e a fala da legenda, com procura larga de deslocamento (+-lagMs), z robusto (mediana/MAD);
 *  - hipótese global (escala, deslocamento): a que soma mais evidência (soma de z limitado) com um pequeno custo por escala diferente de 1; margem = diferença para a melhor
 *    hipótese que não seja da mesma família/deslocamento; janelas que concordam = com pico forte (z, NCC) perto do deslocamento;
 *  - deteção de troços: repetido sobre as janelas que o modelo anterior não explica (até maxModels), com troços contíguos no tempo;
 *  - qualidade: fração das falas isoladas cujo início cai dentro de [-900, +500] ms do início de fala do VAD (erro = início da legenda levado ao vídeo menos início da fala) e p50 do erro.
 * Classes: bate | bate_trocos | outra_versao | parcial | inconclusivo. CONSERVADOR: só há verdade com muitas janelas concordantes E margem grande; senão "inconclusivo".
 * "outra_versao" só se decide ao nível do título ({@link #classifyTitle}): a legenda não tem modelo nenhum E outra legenda do mesmo título bate de forma inequívoca.
 *
 * ESCALAS: o ORÁCULO testa TODAS as escalas físicas de Consensus.Params.scales (as 15: 1, 24/23,976 e inversa, 25/23,976 e inversa, 25/24 e inversa, 30/29,97 e inversa e as
 * conversões 25/29,97, 30/25, 30/24 e inversas), para não esconder casos. É diferente do motor de produção (v5.1), que restringe a hipótese a 9 escalas físicas: a verdade tem de
 * poder dizer "esta legenda tem uma escala que o motor nem sequer considera". Params.scaleCount = 9 restringe-o às 9 primeiras (só para comparação).
 */
final class SubTestTruth {
    private SubTestTruth() {}

    static final int VERSION = 1;
    static final String BATE = "bate", TROCOS = "bate_trocos", OUTRA = "outra_versao", PARCIAL = "parcial", INCONCLUSIVO = "inconclusivo", SEM_MODELO = "sem_modelo";
    /** a janela de erro aceite (ms): o início da legenda pode estar até 900 ms antes e 500 ms depois do início da fala */
    static final double OK_LO = -900, OK_HI = 500;
    /** o início de fala do VAD procura-se a +-SEARCH_MS do início da legenda levado ao vídeo; só contam falas isoladas (pelo menos ISOLATION_MS depois da fala anterior), para o primeiro início ser o dela */
    static final double SEARCH_MS = 1500, ISOLATION_MS = 2000;

    static final class Params {
        /** leitura (no aparelho) */
        int wins = 35;
        long winMs = 25_000;
        /** oráculo */
        int scaleCount = 15;   // TODAS as escalas físicas do motor (ver o cabeçalho): o oráculo não esconde casos
        int binMs = 250, fineMs = 50, lagMs = 300_000;
        double zPass = 3.0, nccPass = 0.15, topFrac = 0.90, zClip = 6.0, zFloor = -3.0;
        /** custo (em z por janela informativa) de preferir uma escala diferente de 1 */
        double scalePenalty = 0.15;
        /** tolerância (em quadros grossos) do pico de uma janela à hipótese */
        int tolBins = 2;
        int minInfo = 10, minAgree = 8, minTroco = 3, maxModels = 4;
        /** bate (um só modelo): concordam >= max(minAgree, agreeFrac das janelas INFORMATIVAS); as que não favorecem nenhuma hipótese são neutras (não contam contra); no máximo maxOther a favor de outra hipótese; margem >= marginMin; frac_ok >= fracOkMin */
        double agreeFrac = 0.55, fracOkMin = 0.80;
        int maxOther = 1;
        /** abaixo disto a legenda é sempre inconclusiva */
        double marginFloor = 20.0;
        double fracBate = 0.85, fracParcial = 0.30, marginMin = 30.0, trocoStrength = 18.0, secondAgreeMax = 0.25, spanMin = 0.5;
        int minCues = 40;
        double familyK = 0.0015;
        /** a segunda melhor hipótese ignora o que está a menos disto (ms) da melhor na mesma escala: os lóbulos laterais da correlação de máscaras de fala (falas de 1-4 s) */
        int sidelobeMs = 8000;
        /** uma janela só conta contra a legenda se esta tem fala nela (fração da janela coberta pela legenda levada ao vídeo pelo modelo) */
        double minSubCoverage = 0.10;
        double[] scales() {
            double[] all = new Consensus.Params().scales;
            return Arrays.copyOf(all, Math.max(1, Math.min(scaleCount, all.length)));
        }
    }

    /** um troço do modelo: tempo da legenda -> tempo do vídeo: v = k * s + d, válido nas janelas de tLo a tHi (tempo do vídeo) */
    static final class Run {
        double k = 1, d;
        long tLo, tHi;
        int n;
        double strength;
    }

    static final class Verdict {
        String cls = INCONCLUSIVO, why = "";
        /** o modelo principal (maior número de janelas): v = k * s + d */
        double k = 1, d;
        double p50 = Double.NaN, fracOk = Double.NaN, fracNoOnset = Double.NaN, margin;
        int read, info, used, secondUsed, nCues, nEval;
        boolean hasModel;
        /** só diagnóstico (nunca vai para o ficheiro de resultados) */
        String dbg = "";
        ArrayList<Run> runs = new ArrayList<>();

        boolean hasTruth() { return BATE.equals(cls) || TROCOS.equals(cls); }

        /** tempo do vídeo (ms) onde a fala da legenda no tempo s deve cair; NaN sem verdade ou numa zona de corte incerta (entre dois troços) */
        double map(double subMs) {
            if (!hasTruth() || runs.isEmpty()) return Double.NaN;
            if (runs.size() == 1) return runs.get(0).k * subMs + runs.get(0).d;
            int best = -1;
            double bestDist = Double.MAX_VALUE;
            for (int i = 0; i < runs.size(); i++) {
                Run r = runs.get(i);
                double m = r.k * subMs + r.d;
                double dist = m < r.tLo ? r.tLo - m : m > r.tHi ? m - r.tHi : 0;
                if (dist < bestDist) { bestDist = dist; best = i; }
            }
            if (bestDist > 0) {   // fora dos limites de todos os troços: só vale o mais perto se não for uma zona entre dois troços
                Run r = runs.get(best);
                double m = r.k * subMs + r.d;
                boolean beyondEnds = (best == 0 && m < r.tLo) || (best == runs.size() - 1 && m > r.tHi);
                return beyondEnds ? m : Double.NaN;
            }
            Run r = runs.get(best);
            return r.k * subMs + r.d;
        }

        /** o modelo principal diz que a legenda está certa tal como está (escala 1 e deslocamento pequeno em todo o filme) */
        boolean alreadyRight(long durMs, double tolMs) {
            if (!hasTruth()) return false;
            for (Run r : runs) {
                double e0 = Math.abs(r.d), e1 = Math.abs((r.k - 1) * durMs + r.d);
                if (Math.max(e0, e1) > tolMs) return false;
            }
            return true;
        }
    }

    // ------------------------------------------------------------------------------------------------------------------ o plano de leitura
    /** as janelas a ler: n janelas de lenMs espalhadas por igual entre 6 % e 94 % do filme, por uma ordem que deixa qualquer prefixo bem espalhado ({início, duração}) */
    static long[][] plan(long durMs, int n, long lenMs) {
        n = Math.max(1, n);
        long lo = Math.round(durMs * 0.06), hi = Math.round(durMs * 0.94);
        if (hi - lo < lenMs * 2L) { lo = 0; hi = durMs; }
        double step = (hi - lo) / (double) n;
        long[] st = new long[n];
        for (int i = 0; i < n; i++) {
            long c = Math.round(lo + (i + 0.5) * step);
            long s = Math.round((c - lenMs / 2.0) / 1000.0) * 1000L;
            st[i] = Math.max(0, Math.min(s, Math.max(0, durMs - lenMs - 1000)));
        }
        int bits = 1;
        while ((1 << bits) < n) bits++;
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        final int b = bits;
        Arrays.sort(order, (x, y) -> Integer.compare(Integer.reverse(x) >>> (32 - b), Integer.reverse(y) >>> (32 - b)));
        long[][] out = new long[n][];
        int m = 0;
        for (int i = 0; i < n; i++) {
            long s = st[order[i]];
            boolean dup = false;
            for (int q = 0; q < m; q++) if (out[q][0] == s) { dup = true; break; }
            if (!dup) out[m++] = new long[]{s, lenMs};
        }
        return Arrays.copyOf(out, m);
    }

    // ------------------------------------------------------------------------------------------------------------------ o oráculo
    private static final class W {
        long start;
        int nv;
        double[] vz;
        double normV;
        float[] p;
        boolean info;
        int idx;
    }

    private static W prep(Window w, Params P) {
        W x = new W();
        x.start = w.startMs;
        x.p = w.p;
        int f = Math.max(1, P.binMs / 10);
        int nv = w.p.length / f;
        x.nv = nv;
        if (nv < 20) return x;
        double[] v = new double[nv];
        double mean = 0;
        for (int i = 0; i < nv; i++) {
            double s = 0;
            for (int q = 0; q < f; q++) s += w.p[i * f + q];
            v[i] = s / f;
            mean += v[i];
        }
        mean /= nv;
        double ss = 0;
        for (int i = 0; i < nv; i++) { v[i] -= mean; ss += v[i] * v[i]; }
        x.vz = v;
        x.normV = Math.sqrt(ss);
        int sp = 0;
        for (float q : w.p) if (q > 0.5f) sp++;
        double frac = sp / (double) w.p.length;
        x.info = Math.sqrt(ss / nv) >= 0.05 && frac >= 0.08 && frac <= 0.95;
        return x;
    }

    /** x[i]: fração do quadro i (tempo tau = i*bin - lag, tau = a * tempo da legenda) coberta por fala da legenda */
    private static double[] raster(Cue[] cues, double a, int bin, int lag, int m) {
        double[] x = new double[m];
        for (Cue c : cues) {
            if (!c.speech) continue;
            double s = a * c.startMs + lag, e = a * c.speechEnd(true) + lag;
            if (e <= 0 || s >= (double) m * bin) continue;
            int i0 = (int) Math.max(0, Math.floor(s / bin)), i1 = (int) Math.min(m - 1, Math.floor(e / bin));
            for (int i = i0; i <= i1; i++) {
                double lo = Math.max(s, i * (double) bin), hi = Math.min(e, (i + 1) * (double) bin);
                if (hi > lo) x[i] = Math.min(1.0, x[i] + (hi - lo) / bin);
            }
        }
        return x;
    }

    private static final class Curves {
        /** [escala][janela] -> z e NCC por atraso (null nas janelas sem informação) */
        float[][][] z, ncc;
        /** [escala][janela]: o maior NCC da curva (o pico próprio da janela) */
        float[][] max;
    }

    private static void curveAt(W w, int base, double[] x, double[] s1, double[] s2, int nl, float[] zOut, float[] nOut) {
        int nv = w.nv;
        double[] vz = w.vz;
        double[] tmp = new double[(nl + 1) / 2];
        float[] raw = nOut;
        for (int j = 0; j < nl; j++) {
            int a = base + j;
            double m1 = s1[a + nv] - s1[a];
            double mean = m1 / nv;
            if (mean < 0.04 || mean > 0.97) { raw[j] = 0; continue; }
            double var = (s2[a + nv] - s2[a]) / nv - mean * mean;
            if (var < 1e-4) { raw[j] = 0; continue; }
            double dot = 0;
            for (int m = 0; m < nv; m++) dot += vz[m] * x[a + m];
            raw[j] = (float) (dot / (w.normV * Math.sqrt(var * nv)));
        }
        for (int j = 0, n = 0; j < nl; j += 2) tmp[n++] = raw[j];
        Arrays.sort(tmp);
        double med = tmp[tmp.length / 2];
        double[] dev = new double[tmp.length];
        for (int i = 0; i < tmp.length; i++) dev[i] = Math.abs(tmp[i] - med);
        Arrays.sort(dev);
        double mad = Math.max(0.02, 1.4826 * dev[dev.length / 2]);
        for (int j = 0; j < nl; j++) zOut[j] = (float) ((raw[j] - med) / mad);
    }

    private static final class Hyp {
        int k, j;
        double score;
    }

    /**
     * O oráculo de UMA legenda. ws = as janelas lidas (qualquer número, com o VAD do produto), cues = as falas da legenda no tempo dela, durMs = duração do filme.
     * Devolve sempre um veredicto; "sem_modelo" é interno (ver classifyTitle).
     */
    static Verdict analyze(Window[] ws, Cue[] cues, long durMs, Params P) {
        Verdict v = new Verdict();
        v.read = ws == null ? 0 : ws.length;
        int sp = 0;
        if (cues != null) for (Cue c : cues) if (c.speech) sp++;
        v.nCues = sp;
        if (ws == null || ws.length == 0) { v.why = "sem janelas"; return v; }
        if (sp < P.minCues) { v.why = "legenda com poucas falas"; return v; }
        double[] sc = P.scales();
        int nk = sc.length, nl = 2 * P.lagMs / P.binMs + 1;
        W[] pw = new W[ws.length];
        int nInfo = 0;
        long maxLen = 0;
        for (int i = 0; i < ws.length; i++) {
            pw[i] = prep(ws[i], P);
            pw[i].idx = i;
            if (pw[i].info) nInfo++;
            maxLen = Math.max(maxLen, ws[i].durationMs());
        }
        v.info = nInfo;
        if (nInfo < P.minInfo) { v.why = "só " + nInfo + " janelas com fala no áudio"; return v; }
        int m = (int) ((durMs + maxLen) / P.binMs) + nl + 64;
        Curves C = new Curves();
        C.z = new float[nk][ws.length][];
        C.ncc = new float[nk][ws.length][];
        C.max = new float[nk][ws.length];
        for (int k = 0; k < nk; k++) {
            double[] x = raster(cues, sc[k], P.binMs, P.lagMs, m);
            double[] s1 = new double[m + 1], s2 = new double[m + 1];
            for (int i = 0; i < m; i++) { s1[i + 1] = s1[i] + x[i]; s2[i + 1] = s2[i] + x[i] * x[i]; }
            for (int w = 0; w < ws.length; w++) {
                if (!pw[w].info) continue;
                int base = (int) (pw[w].start / P.binMs);
                if (base + nl - 1 + pw[w].nv >= m) continue;
                C.z[k][w] = new float[nl];
                C.ncc[k][w] = new float[nl];
                curveAt(pw[w], base, x, s1, s2, nl, C.z[k][w], C.ncc[k][w]);
                float mx = -1;
                for (float q : C.ncc[k][w]) if (q > mx) mx = q;
                C.max[k][w] = mx;
            }
        }
        // ---- os modelos (guloso): o melhor global, depois o melhor sobre as janelas que ficaram por explicar
        ArrayList<Integer> remaining = new ArrayList<>();
        for (int w = 0; w < ws.length; w++) if (pw[w].info && C.z[0][w] != null) remaining.add(w);
        int usable = remaining.size();
        v.info = usable;
        if (usable < P.minInfo) { v.why = "só " + usable + " janelas utilizáveis"; return v; }
        int[] assigned = new int[ws.length];
        Arrays.fill(assigned, -1);
        ArrayList<double[]> models = new ArrayList<>();   // k, offset grosso (j), refinado d, janelas, força
        double firstMargin = 0;
        int firstSecondAgree = 0;
        for (int it = 0; it < P.maxModels && remaining.size() >= (it == 0 ? P.minAgree : P.minTroco); it++) {
            Hyp[] two = bestTwo(C, sc, remaining, P, nl);
            Hyp b = two[0];
            if (b == null) break;
            ArrayList<Integer> agree = agreeing(C, remaining, b.k, b.j, P);
            if (agree.size() < (it == 0 ? 3 : P.minTroco)) { if (it == 0) { v.hasModel = false; } break; }
            if (it == 0) {
                firstMargin = two[1] == null ? b.score : b.score - two[1].score;
                if (two[1] != null) {
                    ArrayList<Integer> sec = agreeing(C, usableList(pw, C), two[1].k, two[1].j, P);
                    sec.removeAll(agree);   // as janelas que também concordam com o modelo principal são lóbulos laterais, não uma segunda hipótese
                    firstSecondAgree = sec.size();
                }
            }
            // refino (50 ms) e deslocamento do modelo = mediana dos deslocamentos refinados das janelas que concordam
            double[] offs = new double[agree.size()];
            for (int q = 0; q < offs.length; q++) offs[q] = refine(pw[agree.get(q)], cues, sc[b.k], P, localPeak(C.z[b.k][agree.get(q)], b.j, P.tolBins), nl);
            Arrays.sort(offs);
            double d = offs[offs.length / 2];
            double strength = 0;
            for (int w : agree) strength += clip(C.z[b.k][w][localPeak(C.z[b.k][w], b.j, P.tolBins)], P);
            models.add(new double[]{b.k, b.j, d, agree.size(), strength, it});
            for (int w : agree) assigned[w] = it;
            remaining.removeAll(agree);
        }
        if (models.isEmpty()) { v.why = "nenhuma hipótese com janelas concordantes"; v.cls = SEM_MODELO; return v; }
        // um troço a mais com pouca força (poucas janelas, z baixo) é acaso: as suas janelas voltam a ficar por explicar
        for (int i = 1; i < models.size(); i++) {
            if (models.get(i)[4] >= P.trocoStrength) continue;
            for (int w = 0; w < ws.length; w++) if (assigned[w] == i) assigned[w] = -1;
            models.get(i)[3] = 0;
        }
        // ---- contiguidade: uma janela isolada de outro modelo entre duas do mesmo (A B A) não conta como troço
        ArrayList<Integer> seq = new ArrayList<>();
        for (int w = 0; w < ws.length; w++) if (assigned[w] >= 0) seq.add(w);
        seq.sort((a, b2) -> Long.compare(pw[a].start, pw[b2].start));
        for (int i = 1; i + 1 < seq.size(); i++) {
            int pa = assigned[seq.get(i - 1)], me = assigned[seq.get(i)], nx = assigned[seq.get(i + 1)];
            if (pa == nx && me != pa) assigned[seq.get(i)] = -2;
        }
        int[] cnt = new int[models.size()];
        long[] tLo = new long[models.size()], tHi = new long[models.size()];
        Arrays.fill(tLo, Long.MAX_VALUE);
        Arrays.fill(tHi, Long.MIN_VALUE);
        int explained = 0, changes = 0, prevId = -1;
        for (int w : seq) {
            int id = assigned[w];
            if (id < 0) continue;
            cnt[id]++;
            explained++;
            tLo[id] = Math.min(tLo[id], pw[w].start);
            tHi[id] = Math.max(tHi[id], pw[w].start + ws[w].durationMs());
            if (prevId >= 0 && prevId != id) changes++;
            prevId = id;
        }
        // modelo principal = o de mais janelas
        int main = 0;
        for (int i = 1; i < cnt.length; i++) if (cnt[i] > cnt[main]) main = i;
        double[] mm = models.get(main);
        v.hasModel = true;
        v.k = sc[(int) mm[0]];
        v.d = mm[2];
        v.used = cnt[main];
        v.secondUsed = firstSecondAgree;
        v.margin = firstMargin;
        int modelsUsed = 0;
        for (int i = 0; i < cnt.length; i++) if (cnt[i] >= (i == main ? 1 : P.minTroco)) modelsUsed++;
        // ---- janelas "esperadas": com fala no áudio E com fala da legenda (levada ao vídeo por algum modelo): só estas contam contra a legenda
        ArrayList<Cue> spc = new ArrayList<>();
        for (Cue c : cues) if (c.speech) spc.add(c);
        spc.sort((a, b2) -> Long.compare(a.startMs, b2.startMs));
        boolean[] isExp = new boolean[ws.length];
        int expected = 0;
        for (int w = 0; w < ws.length; w++) {
            if (!pw[w].info || C.z[0][w] == null) continue;
            boolean e = assigned[w] >= 0;
            if (!e) {   // o modelo da região: o da janela explicada mais perto antes e depois; se diferem, a janela está numa zona de corte e não conta
                int before = -1, after = -1;
                for (int q = 0; q < ws.length; q++) {
                    if (assigned[q] < 0) continue;
                    if (pw[q].start < pw[w].start && (before < 0 || pw[q].start > pw[before].start)) before = q;
                    if (pw[q].start > pw[w].start && (after < 0 || pw[q].start < pw[after].start)) after = q;
                }
                int mb = before < 0 ? -1 : assigned[before], ma = after < 0 ? -1 : assigned[after];
                int use = mb >= 0 && ma >= 0 ? (mb == ma ? mb : -1) : mb >= 0 ? mb : ma;
                if (use >= 0) { double[] mi = models.get(use); e = subCoverage(spc, sc[(int) mi[0]], mi[2], pw[w].start, ws[w].durationMs()) >= P.minSubCoverage; }
            }
            isExp[w] = e;
            if (e) expected++;
        }
        int denom = Math.max(1, expected);
        StringBuilder dg = new StringBuilder();
        for (int i = 0; i < models.size(); i++) dg.append(String.format(Locale.ROOT, "[m%d k=%.4f d=%.0f n=%d força=%.1f] ", i, sc[(int) models.get(i)[0]], models.get(i)[2], cnt[i], models.get(i)[4]));
        ArrayList<Integer> allInfo = new ArrayList<>();
        for (int w = 0; w < ws.length; w++) if (pw[w].info) allInfo.add(w);
        allInfo.sort((a, b2) -> Long.compare(pw[a].start, pw[b2].start));
        for (int w : allInfo) dg.append(pw[w].start / 1000).append(':').append(assigned[w]).append(isExp[w] ? "" : "!").append(' ');
        v.dbg = dg.toString();
        // ---- classes
        double frac = cnt[main] / (double) denom, fracAll = explained / (double) denom;
        long spanLo = Long.MAX_VALUE, spanHi = Long.MIN_VALUE;
        for (int w : seq) if (assigned[w] >= 0) { spanLo = Math.min(spanLo, pw[w].start); spanHi = Math.max(spanHi, pw[w].start + ws[w].durationMs()); }
        double span = explained == 0 ? 0 : (spanHi - spanLo) / (double) durMs;
        boolean secondOk = v.secondUsed <= P.secondAgreeMax * Math.max(1, v.used);
        if (models.size() == 1 || modelsUsed == 1) {
            Run r = new Run();
            r.k = v.k; r.d = v.d; r.n = cnt[main]; r.strength = mm[4];
            r.tLo = tLo[main] == Long.MAX_VALUE ? 0 : tLo[main]; r.tHi = tHi[main] == Long.MIN_VALUE ? durMs : tHi[main];
            boolean byCount = cnt[main] >= Math.max(P.minAgree, (int) Math.ceil(P.agreeFrac * usable)) && v.margin >= P.marginMin && v.secondUsed <= P.maxOther && span >= P.spanMin;
            if (byCount) {   // a confirmação com frac_ok vem depois da qualidade (mais abaixo)
                v.cls = BATE;
                r.tLo = 0; r.tHi = durMs;
                v.runs.add(r);
            } else if (cnt[main] >= P.minAgree && frac >= P.fracParcial && frac < P.fracBate && v.margin >= P.marginMin && secondOk && unexplainedBlocks(pw, assigned, isExp) <= 2 && expected - cnt[main] >= 4) {
                v.cls = PARCIAL;
                v.runs.add(r);
                v.why = String.format(Locale.ROOT, "o modelo explica %d de %d janelas com fala na legenda e no áudio", cnt[main], expected);
            } else if (cnt[main] <= Math.max(2, (int) Math.floor(0.10 * usable))) {
                v.cls = SEM_MODELO;
                v.why = String.format(Locale.ROOT, "nenhum modelo explica as janelas (%d de %d)", cnt[main], usable);
            } else {
                v.cls = INCONCLUSIVO;
                v.why = String.format(Locale.ROOT, "%d de %d janelas concordam, margem %.0f, %d concordam com outra hipótese", cnt[main], expected, v.margin, v.secondUsed);
                v.runs.add(r);
            }
        } else {
            // vários modelos: troços contíguos (cortes na legenda)
            boolean strong = true;
            ArrayList<Run> rs = new ArrayList<>();
            for (int i = 0; i < models.size(); i++) {
                if (cnt[i] < P.minTroco) continue;
                double[] mi = models.get(i);
                Run r = new Run();
                r.k = sc[(int) mi[0]]; r.d = mi[2]; r.n = cnt[i]; r.strength = mi[4]; r.tLo = tLo[i]; r.tHi = tHi[i];
                if (mi[4] < P.trocoStrength) strong = false;
                rs.add(r);
            }
            rs.sort((a, b2) -> Long.compare(a.tLo, b2.tLo));
            boolean contiguous = changes <= rs.size() - 1;
            for (int i = 0; i + 1 < rs.size(); i++) if (rs.get(i).tHi > rs.get(i + 1).tLo) contiguous = false;
            double minStrength = Double.MAX_VALUE;
            for (Run r : rs) minStrength = Math.min(minStrength, r.strength);
            if (rs.size() >= 2 && rs.size() <= P.maxModels && contiguous && strong && fracAll >= P.fracBate && explained >= P.minAgree) {
                v.cls = TROCOS;
                v.runs = rs;
                v.margin = minStrength;
                v.used = explained;
                // o modelo principal é o do troço mais longo em janelas
                Run mn = rs.get(0);
                for (Run r : rs) if (r.n > mn.n) mn = r;
                v.k = mn.k; v.d = mn.d;
            } else {
                v.cls = fracAll < P.fracParcial && cnt[main] <= Math.max(2, (int) Math.floor(0.10 * usable)) ? SEM_MODELO : INCONCLUSIVO;
                v.why = String.format(Locale.ROOT, "%d modelos, %d de %d janelas explicadas%s", modelsUsed, explained, expected, contiguous ? "" : ", não contíguos");
                Run r = new Run();
                r.k = v.k; r.d = v.d; r.n = cnt[main]; r.strength = mm[4]; r.tLo = tLo[main]; r.tHi = tHi[main];
                v.runs.add(r);
            }
        }
        // ---- qualidade (p50 e fração dentro de [-900,+500]) com o modelo de cada janela
        if (v.runs.isEmpty()) { Run r = new Run(); r.k = v.k; r.d = v.d; r.n = cnt[main]; r.tLo = 0; r.tHi = durMs; v.runs.add(r); }
        quality(v, pw, assigned, models, sc, cues, P);
        if (BATE.equals(v.cls) && !(v.fracOk >= P.fracOkMin)) {   // sem frac_ok medido (poucas falas isoladas) ou baixo: não há prova
            v.cls = INCONCLUSIVO;
            v.why = String.format(Locale.ROOT, "%d de %d janelas concordam mas frac_ok %s", cnt[main], usable, Double.isNaN(v.fracOk) ? "não medido" : String.format(Locale.ROOT, "%.2f", v.fracOk));
        }
        if (v.margin < P.marginFloor && (BATE.equals(v.cls) || PARCIAL.equals(v.cls))) { v.cls = INCONCLUSIVO; v.why = "margem " + Math.round(v.margin) + " < " + Math.round(P.marginFloor); }
        return v;
    }

    private static ArrayList<Integer> usableList(W[] pw, Curves C) {
        ArrayList<Integer> l = new ArrayList<>();
        for (int w = 0; w < pw.length; w++) if (pw[w].info && C.z[0][w] != null) l.add(w);
        return l;
    }

    private static int unexplainedBlocks(W[] pw, int[] assigned, boolean[] isExp) {
        ArrayList<Integer> seq = new ArrayList<>();
        for (int w = 0; w < pw.length; w++) if (isExp[w]) seq.add(w);
        seq.sort((a, b) -> Long.compare(pw[a].start, pw[b].start));
        int blocks = 0;
        boolean inBlock = false;
        for (int w : seq) {
            boolean un = assigned[w] < 0;
            if (un && !inBlock) blocks++;
            inBlock = un;
        }
        return blocks;
    }

    /** a fração da janela [startMs, startMs+lenMs] coberta por fala da legenda levada ao vídeo por v = k * s + d */
    private static double subCoverage(List<Cue> sp, double k, double d, long startMs, long lenMs) {
        double a = startMs, b = startMs + lenMs, covered = 0, runEnd = a;
        int i = lowerBound(sp, (a - d) / k - 12_000);
        for (; i < sp.size(); i++) {
            Cue c = sp.get(i);
            double s = k * c.startMs + d;
            if (s >= b) break;
            double e = k * c.speechEnd(true) + d;
            if (e <= a) continue;
            double lo = Math.max(Math.max(s, a), runEnd), hi = Math.min(e, b);
            if (hi > lo) { covered += hi - lo; runEnd = hi; }
        }
        return covered / Math.max(1.0, b - a);
    }

    private static double clip(double z, Params P) { return Math.max(P.zFloor, Math.min(P.zClip, z)); }

    /** o melhor atraso perto de j (+-tol quadros) pelo z */
    private static int localPeak(float[] z, int j, int tol) {
        int best = Math.max(0, j - tol);
        for (int q = Math.max(0, j - tol); q <= Math.min(z.length - 1, j + tol); q++) if (z[q] > z[best]) best = q;
        return best;
    }

    /** as duas melhores hipóteses (escala, atraso) sobre as janelas dadas; a segunda fora da família de escala e a menos de 2 s da melhor */
    private static Hyp[] bestTwo(Curves C, double[] sc, List<Integer> idxs, Params P, int nl) {
        int nk = sc.length;
        double[][] S = new double[nk][nl];
        for (int k = 0; k < nk; k++) {
            double[] s = S[k];
            for (int w : idxs) {
                float[] z = C.z[k][w];
                if (z == null) continue;
                for (int j = 0; j < nl; j++) s[j] += clip(z[j], P);
            }
            if (k > 0) { double pen = P.scalePenalty * idxs.size(); for (int j = 0; j < nl; j++) s[j] -= pen; }
        }
        Hyp b = null;
        for (int k = 0; k < nk; k++) for (int j = 0; j < nl; j++) if (b == null || S[k][j] > b.score) { if (b == null) b = new Hyp(); b.k = k; b.j = j; b.score = S[k][j]; }
        if (b == null) return new Hyp[]{null, null};
        Hyp s2 = null;
        int excl = P.sidelobeMs / P.binMs;
        for (int k = 0; k < nk; k++) {
            boolean fam = Math.abs(sc[k] - sc[b.k]) <= P.familyK;
            for (int j = 0; j < nl; j++) {
                if (fam && Math.abs(j - b.j) <= excl) continue;
                if (s2 == null || S[k][j] > s2.score) { if (s2 == null) s2 = new Hyp(); s2.k = k; s2.j = j; s2.score = S[k][j]; }
            }
        }
        return new Hyp[]{b, s2};
    }

    /** as janelas com pico forte (z e NCC) perto do atraso j na escala k */
    private static ArrayList<Integer> agreeing(Curves C, List<Integer> idxs, int k, int j, Params P) {
        ArrayList<Integer> out = new ArrayList<>();
        for (int w : idxs) {
            float[] z = C.z[k][w];
            if (z == null) continue;
            int q = localPeak(z, j, P.tolBins);
            // o pico da janela tem de ser MESMO o dela (>= 90 % do maior NCC da sua curva): a coerência entre janelas (todas no mesmo atraso) é o que prova, não o z de cada uma
            if (z[q] >= P.zPass && C.ncc[k][w][q] >= P.nccPass && C.ncc[k][w][q] >= P.topFrac * C.max[k][w]) out.add(w);
        }
        return out;
    }

    /** o deslocamento (ms) da janela com o pico perto do atraso jCoarse, refinado a fineMs (interpolação parabólica) */
    private static double refine(W w, Cue[] cues, double a, Params P, int jCoarse, int nl) {
        int f = Math.max(1, P.fineMs / 10), nv = w.p.length / f;
        double[] v = new double[nv];
        double mean = 0;
        for (int i = 0; i < nv; i++) {
            double s = 0;
            for (int q = 0; q < f; q++) s += w.p[i * f + q];
            v[i] = s / f;
            mean += v[i];
        }
        mean /= nv;
        double ss = 0;
        for (int i = 0; i < nv; i++) { v[i] -= mean; ss += v[i] * v[i]; }
        double coarseOff = P.lagMs - jCoarse * (double) P.binMs;
        int span = P.binMs / P.fineMs + 2;
        int base0 = (int) (w.start / P.fineMs);
        int c0 = (int) Math.round((P.lagMs - coarseOff) / P.fineMs);   // índice de atraso fino do pico grosso
        int m = base0 + c0 + span + nv + 8;
        double[] x = raster(cues, a, P.fineMs, P.lagMs, Math.max(m, 16));
        double bestV = -2;
        int bestJ = c0;
        double[] vals = new double[2 * span + 1];
        for (int dj = -span; dj <= span; dj++) {
            int jj = c0 + dj;
            int aa = base0 + jj;
            double r = -2;
            if (aa >= 0 && aa + nv <= x.length) {
                double s1 = 0, s2 = 0, dot = 0;
                for (int i = 0; i < nv; i++) { double xv = x[aa + i]; s1 += xv; s2 += xv * xv; dot += v[i] * xv; }
                double mx = s1 / nv, var = s2 / nv - mx * mx;
                r = var < 1e-6 || ss < 1e-9 ? -2 : dot / (Math.sqrt(ss) * Math.sqrt(var * nv));
            }
            vals[dj + span] = r;
            if (r > bestV) { bestV = r; bestJ = jj; }
        }
        double fj = bestJ;
        int bi = bestJ - c0 + span;
        if (bi > 0 && bi < vals.length - 1 && vals[bi - 1] > -1.5 && vals[bi + 1] > -1.5) {
            double l = vals[bi - 1], c = vals[bi], rr = vals[bi + 1], dd = l - 2 * c + rr;
            if (dd < -1e-12) fj += 0.5 * (l - rr) / dd;
        }
        return P.lagMs - fj * (double) P.fineMs;
    }

    // ------------------------------------------------------------------------------------------------------------------ qualidade: p50 e fração dentro de [-900,+500] ms
    private static void quality(Verdict v, W[] pw, int[] assigned, ArrayList<double[]> models, double[] sc, Cue[] cues, Params P) {
        ArrayList<Cue> sp = new ArrayList<>();
        for (Cue c : cues) if (c.speech) sp.add(c);
        sp.sort((a, b) -> Long.compare(a.startMs, b.startMs));
        ArrayList<Double> errs = new ArrayList<>();
        int noOnset = 0;
        for (int w = 0; w < pw.length; w++) {
            if (assigned[w] < 0 || pw[w].p == null) continue;
            double[] md = models.get(assigned[w]);
            double k = sc[(int) md[0]], d = md[2];
            Run own = null;
            for (Run r : v.runs) if (Math.abs(r.k - k) < 1e-9 && Math.abs(r.d - d) < 1e-6) own = r;
            double wStart = pw[w].start, wEnd = wStart + pw[w].p.length * 10.0;
            // as falas da legenda cujo início cai dentro da janela, com 1 s de folga no início e 1,5 s no fim
            double sLo = (wStart + 1000 - d) / k, sHi = (wEnd - 1500 - d) / k;
            int lo = lowerBound(sp, sLo);
            for (int i = lo; i < sp.size() && sp.get(i).startMs <= sHi; i++) {
                Cue c = sp.get(i);
                double mapped = k * c.startMs + d;
                if (i > 0) {
                    double prevEnd = k * sp.get(i - 1).speechEnd(true) + d;
                    for (int q = i - 1; q >= Math.max(0, i - 4); q--) prevEnd = Math.max(prevEnd, k * sp.get(q).speechEnd(true) + d);
                    if (mapped - prevEnd < ISOLATION_MS) continue;
                }
                int a0 = (int) Math.max(30, (mapped - wStart - SEARCH_MS) / 10), b0 = (int) Math.min(pw[w].p.length - 1, (mapped - wStart + SEARCH_MS) / 10);
                double onset = Double.NaN;
                for (int q = a0; q <= b0; q++) {
                    if (pw[w].p[q] < 0.5f) continue;
                    double before = 0;
                    for (int r = q - 30; r < q; r++) before += pw[w].p[r];
                    if (before / 30 < 0.3) onset = wStart + q * 10.0;
                    break;
                }
                if (Double.isNaN(onset)) { noOnset++; continue; }
                errs.add(mapped - onset);
            }
        }
        v.nEval = errs.size();
        if (errs.size() >= 10) {
            Collections.sort(errs);
            v.p50 = errs.get(errs.size() / 2);
            int ok = 0;
            for (double e : errs) if (e >= OK_LO && e <= OK_HI) ok++;
            v.fracOk = ok / (double) errs.size();
        }
        v.fracNoOnset = errs.size() + noOnset == 0 ? Double.NaN : noOnset / (double) (errs.size() + noOnset);
    }

    private static int lowerBound(List<Cue> l, double s) {
        int lo = 0, hi = l.size();
        while (lo < hi) { int mid = (lo + hi) >>> 1; if (l.get(mid).startMs < s) lo = mid + 1; else hi = mid; }
        return lo;
    }

    // ------------------------------------------------------------------------------------------------------------------ o título
    /**
     * Fecha as classes ao nível do título: "sem_modelo" vira "outra_versao" só se outra legenda do MESMO título bate de forma inequívoca (então o áudio tem o filme e esta legenda
     * é de outra versão); sem essa prova fica "inconclusivo" (o áudio pode ser mau). Devolve a legenda de melhor classe (ou null).
     */
    static String classifyTitle(Map<String, Verdict> m) {
        boolean anyMatch = false;
        for (Verdict v : m.values()) if (v.hasTruth()) anyMatch = true;
        for (Verdict v : m.values()) {
            if (SEM_MODELO.equals(v.cls)) {
                v.cls = anyMatch ? OUTRA : INCONCLUSIVO;
                if (!anyMatch) v.why = (v.why.isEmpty() ? "" : v.why + "; ") + "nenhuma outra legenda bate: o áudio pode não servir";
                if (anyMatch) { v.hasModel = false; v.runs.clear(); v.p50 = Double.NaN; v.fracOk = Double.NaN; }
            }
        }
        String best = null;
        int bestRank = -1;
        for (Map.Entry<String, Verdict> e : m.entrySet()) {
            int r = rank(e.getValue().cls);
            if (r > bestRank) { bestRank = r; best = e.getKey(); }
        }
        return best;
    }

    static int rank(String cls) {
        switch (cls) { case BATE: return 5; case TROCOS: return 4; case PARCIAL: return 3; case OUTRA: return 2; case INCONCLUSIVO: return 1; default: return 0; }
    }

    // ------------------------------------------------------------------------------------------------------------------ JSON ("verdade" por título)
    static String num(double v, int dec) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "null";
        return String.format(Locale.ROOT, "%." + dec + "f", v);
    }

    static String json(Map<String, Verdict> m, String best, int wins, long winMs, int read, boolean partial, long durMs) {
        StringBuilder b = new StringBuilder("{\"v\":").append(VERSION).append(",\"janelas\":").append(wins).append(",\"janela_ms\":").append(winMs).append(",\"lidas\":").append(read)
                .append(",\"parcial\":").append(partial).append(",\"dur_ms\":").append(durMs);
        Verdict bv = best == null ? null : m.get(best);
        b.append(",\"titulo\":{\"classe\":\"").append(bv == null ? INCONCLUSIVO : bv.cls).append("\",\"legenda\":\"").append(best == null ? "" : best).append("\"}");
        b.append(",\"legendas\":{");
        boolean first = true;
        for (Map.Entry<String, Verdict> e : m.entrySet()) {
            Verdict v = e.getValue();
            if (!first) b.append(',');
            first = false;
            b.append('"').append(e.getKey()).append("\":{\"classe\":\"").append(v.cls).append("\",\"k\":").append(v.hasModel ? num(v.k, 6) : "null").append(",\"d\":").append(v.hasModel ? num(v.d, 0) : "null")
                    .append(",\"p50\":").append(num(v.p50, 0)).append(",\"frac_ok\":").append(num(v.fracOk, 3)).append(",\"janelas_usadas\":").append(v.used).append(",\"janelas_info\":").append(v.info)
                    .append(",\"margem\":").append(num(v.margin, 1)).append(",\"falas\":").append(v.nCues).append(",\"avaliadas\":").append(v.nEval).append(",\"sem_inicio\":").append(num(v.fracNoOnset, 3));
            if (v.hasModel && v.runs.size() > 1) {
                b.append(",\"trocos\":[");
                for (int i = 0; i < v.runs.size(); i++) {
                    Run r = v.runs.get(i);
                    b.append(i == 0 ? "" : ",").append("{\"t0\":").append(r.tLo).append(",\"t1\":").append(r.tHi).append(",\"k\":").append(num(r.k, 6)).append(",\"d\":").append(num(r.d, 0)).append(",\"n\":").append(r.n).append('}');
                }
                b.append(']');
            }
            if (!v.why.isEmpty()) b.append(",\"motivo\":\"").append(v.why.replace('"', '\'').replace('\\', '/')).append('"');
            b.append('}');
        }
        return b.append("}}").toString();
    }

    /** o produto acertou? (só com verdade): OK = a legenda já estava certa; FIX = a correção (escala, deslocamento) fica a menos de tolMs do modelo em 9 pontos do filme; recusa = acerto só se a legenda já estava certa; null = sem verdade */
    static Boolean productRight(Verdict v, String audio, double scale, double offsetMs, long durMs, double tolMs) {
        if (v == null || !v.hasTruth()) return null;
        boolean already = v.alreadyRight(durMs, tolMs);
        switch (audio) {
            case "OK": return already;
            case "REFUSED": return already;   // não mexeu: certo se não era preciso
            case "FIX": {
                for (int q = 1; q <= 9; q++) {
                    double s = durMs * q / 10.0 / Math.max(0.5, scale);   // tempo da legenda ao qual a correção leva o ponto do filme
                    double truth = v.map(s);
                    if (Double.isNaN(truth)) continue;
                    if (Math.abs(scale * s + offsetMs - truth) > tolMs) return false;
                }
                return true;
            }
            default: return null;
        }
    }
}
