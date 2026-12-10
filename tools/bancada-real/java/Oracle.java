package io.github.gabrielxyz404.gabiflix;

import io.github.gabrielxyz404.gabiflix.audiosync.Cue;
import io.github.gabrielxyz404.gabiflix.audiosync.Fft;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Locale;

/**
 * ORÁCULO da bancada real: alinhamento DENSO de uma legenda contra o áudio de TODO o filme, independente da lógica de decisão do motor.
 *
 * - O áudio entra como a probabilidade de fala (Silero, 100 quadros/s) do filme inteiro, passada a 20 quadros/s (50 ms).
 * - A cada STEP_MS (150 s) uma janela de WIN_MS (75 s); em cada uma, a correlação normalizada (FFT) entre a fala do áudio e a fala da legenda (intervalos início..fim de fala)
 *   com procura LARGA de +-10 min, para cada escala de fps conhecida (a legenda é esticada pela razão antes de correlacionar: 25 vs 23,976 desloca 3 s numa janela de 75 s).
 *   Em cada janela e escala ficam os 3 melhores picos (z robusto e NCC).
 * - Ajuste ROBUSTO por troços: hipóteses = retas atraso(t) = c0 + c1*t por escala (c1 = escala livre pequena); escolhe-se a que explica mais janelas, tira-se, repete-se
 *   (até 5). Cada troço (corrida de janelas consecutivas da mesma hipótese) vira um modelo  vídeo = a*legenda + off. Janelas isoladas ficam por explicar.
 * - Classe: bate (1 troço), bate_trocos (2..4 troços), parcial, outra_versao, sem_prova.
 */
final class Oracle {
    static final double[] DOMAIN = {1.0, 25000 / 23976.0, 23976 / 25000.0, 25.0 / 24, 24.0 / 25, 24000 / 23976.0, 23976 / 24000.0};
    static final String[] DOMAIN_NAME = {"1", "25/23,976", "23,976/25", "25/24", "24/25", "24/23,976", "23,976/24"};
    static final int BIN_MS = 50, WIN_MS = 75_000, STEP_MS = 150_000, LAG_MS = 600_000, NFFT = 32768;
    static final double MIN_Z = 4.0, MIN_NCC = 0.10, STRONG_Z = 6.0, STRONG_NCC = 0.20, MIN_MEANX = 0.06, TOL_MS = 250, MAX_SLOPE = 0.012;
    static final int NL = 2 * LAG_MS / BIN_MS + 1;                 // 24001 atrasos
    static final int NV = WIN_MS / BIN_MS;                           // 1500 quadros por janela
    static final int LX = NL - 1 + NV;                               // 25500 quadros da legenda por janela

    static final class Peak { double offMs, ncc, z; boolean pass, strong; }

    static final class Win {
        int w; long startMs; double centerMs; boolean ok;
        double[] re, im;                  // FFT da janela de áudio (média zero)
        double normV;
        List<List<Peak>> pk = new ArrayList<>();   // por domínio: picos que passam (z e NCC)
        List<List<Peak>> rx = new ArrayList<>();   // por domínio: picos com z >= 3,5 (diagnóstico)
        boolean informative, pot, strong;
        int assigned = -1;                // troço (hipótese) a que ficou atribuída
    }

    static final class Hyp {
        int k; double c0, c1; double score;
        double a() { return DOMAIN[k] / (1 - c1); }
        double off() { return c0 / (1 - c1); }
        double offAt(double tMs) { return c0 + c1 * tMs; }
    }

    static final class Run {
        Hyp h; int firstW, lastW, nWin; long tLo, tHi; double a, off, sigLo, sigHi;
        @Override public String toString() { return String.format(Locale.ROOT, "[t=%d..%ds a=%.5f off=%+.0fms janelas=%d]", tLo / 1000, tHi / 1000, a, off, nWin); }
    }

    static final class Out {
        String cls = "sem_prova", why = "";
        List<Run> runs = new ArrayList<>();
        int nWin, nInf, nExpl, nRuns;
        double cover, medResMs, maxResMs, spanFrac;
        /** viés de início de fala: mediana (início do VAD - início da fala da legenda levada ao vídeo pelo modelo) e quantas falas a deram */
        double leadMed = Double.NaN; int leadN;
        String dbg = "";
        double[] boundLo = new double[0], boundHi = new double[0];   // por fronteira entre troços: intervalo incerto em tempo de legenda
        /** a classe tem verdade por fala (bate, bate_trocos) */
        boolean hasTruth() { return cls.equals("bate") || cls.equals("bate_trocos"); }

        private int runAt(double sigMs) {
            int r = 0;
            while (r < boundLo.length && sigMs >= (boundLo[r] + boundHi[r]) / 2) r++;
            return r;
        }
        /** o tempo do vídeo (ms) em que a fala da legenda a sigMs deve cair; NaN sem verdade */
        double map(double sigMs) {
            if (!hasTruth() || runs.isEmpty()) return Double.NaN;
            Run r = runs.get(runAt(sigMs));
            return r.a * sigMs + r.off;
        }
        /** a fala está na zona incerta de um corte (entre a última janela de um troço e a primeira do seguinte) */
        boolean uncertain(double sigMs) {
            for (int i = 0; i < boundLo.length; i++) if (sigMs > boundLo[i] && sigMs < boundHi[i]) return true;
            return false;
        }
        String modelStr() {
            StringBuilder b = new StringBuilder();
            for (Run r : runs) b.append(r.toString());
            return b.toString();
        }
    }

    final long durMs;
    final float[] v100;
    final Fft fft = new Fft(NFFT);
    final List<Win> wins = new ArrayList<>();

    Oracle(float[] vad100, long durMs) {
        this.durMs = durMs;
        this.v100 = vad100;
        int n = vad100.length / 5;
        double[] v = new double[n];
        for (int i = 0; i < n; i++) { double s = 0; for (int k = 0; k < 5; k++) s += vad100[i * 5 + k]; v[i] = s / 5; }
        int w = 0;
        for (long st = 30_000; st + WIN_MS <= durMs - 5_000 && (st + WIN_MS) / BIN_MS <= n; st += STEP_MS, w++) {
            Win W = new Win();
            W.w = w; W.startMs = st; W.centerMs = st + WIN_MS / 2.0;
            int i0 = (int) (st / BIN_MS);
            double mean = 0;
            for (int i = 0; i < NV; i++) mean += v[i0 + i];
            mean /= NV;
            double ss = 0;
            W.re = new double[NFFT]; W.im = new double[NFFT];
            for (int i = 0; i < NV; i++) { double d = v[i0 + i] - mean; W.re[i] = d; ss += d * d; }
            W.normV = Math.sqrt(ss);
            int vs = 0;
            for (int i = 0; i < NV; i++) if (v[i0 + i] > 0.5) vs++;
            W.pot = vs >= 0.10 * NV;
            W.ok = Math.sqrt(ss / NV) >= 0.05;          // áudio sem variação (só silêncio, ou fala contínua): não informa
            if (W.ok) fft.transform(W.re, W.im, false);
            wins.add(W);
        }
    }

    int windows() { return wins.size(); }

    /** x[i]: fração do quadro i (tempo tau = i*BIN - LAG, tau = a * tempo da legenda) coberta por fala da legenda */
    private double[] raster(Cue[] cues, double a) {
        int m = (int) (durMs / BIN_MS) + LX + 64;
        double[] x = new double[m];
        for (Cue c : cues) {
            if (!c.speech) continue;
            double s = a * c.startMs + LAG_MS, e = a * c.speechEnd(true) + LAG_MS;
            if (e <= 0 || s >= (double) m * BIN_MS) continue;
            int i0 = (int) Math.max(0, Math.floor(s / BIN_MS)), i1 = (int) Math.min(m - 1, Math.floor(e / BIN_MS));
            for (int i = i0; i <= i1; i++) {
                double lo = Math.max(s, i * (double) BIN_MS), hi = Math.min(e, (i + 1) * (double) BIN_MS);
                if (hi > lo) x[i] = Math.min(1.0, x[i] + (hi - lo) / BIN_MS);
            }
        }
        return x;
    }

    /** a curva de NCC por atraso de uma janela contra x (domínio já esticado); picos que passam */
    private List<Peak> peaks(Win W, double[] x, double[] ncc, double[] re, double[] im, double[] sx, double[] sx2) {
        int base = (int) (W.startMs / BIN_MS);
        Arrays.fill(re, 0); Arrays.fill(im, 0);
        sx[0] = 0; sx2[0] = 0;
        for (int i = 0; i < LX; i++) {
            int k = base + i;
            double v = k < x.length ? x[k] : 0;
            re[i] = v;
            sx[i + 1] = sx[i] + v; sx2[i + 1] = sx2[i] + v * v;
        }
        fft.transform(re, im, false);
        for (int i = 0; i < NFFT; i++) {               // X * conj(V)
            double xr = re[i], xi = im[i], vr = W.re[i], vi = -W.im[i];
            re[i] = xr * vr - xi * vi; im[i] = xr * vi + xi * vr;
        }
        fft.transform(re, im, true);
        for (int j = 0; j < NL; j++) {
            double s1 = sx[j + NV] - sx[j], s2 = sx2[j + NV] - sx2[j];
            double mean = s1 / NV, var = s2 / NV - mean * mean;
            if (mean < 0.04 || mean > 0.97 || var < 1e-4) { ncc[j] = 0; continue; }
            ncc[j] = (re[j] / NFFT) / (W.normV * Math.sqrt(var * NV));
        }
        // mediana e MAD (amostra de metade dos atrasos)
        double[] smp = new double[(NL + 1) / 2];
        for (int j = 0, n = 0; j < NL; j += 2) smp[n++] = ncc[j];
        Arrays.sort(smp);
        double med = smp[smp.length / 2];
        double[] dev = new double[smp.length];
        for (int i = 0; i < smp.length; i++) dev[i] = Math.abs(smp[i] - med);
        Arrays.sort(dev);
        double mad = Math.max(0.02, 1.4826 * dev[dev.length / 2]);
        List<Peak> out = new ArrayList<>();
        boolean[] dead = new boolean[NL];
        for (int r = 0; r < 3; r++) {
            int bj = -1;
            double bv = -2;
            for (int j = 0; j < NL; j++) if (!dead[j] && ncc[j] > bv) { bv = ncc[j]; bj = j; }
            if (bj < 0) break;
            for (int j = Math.max(0, bj - 20); j <= Math.min(NL - 1, bj + 20); j++) dead[j] = true;
            double z = (bv - med) / mad;
            if (z < 3.5) break;
            double fj = bj;
            if (bj > 0 && bj < NL - 1) {                // refino parabólico
                double l = ncc[bj - 1], c = ncc[bj], rr = ncc[bj + 1], d = l - 2 * c + rr;
                if (d < -1e-12) fj = bj + 0.5 * (l - rr) / d;
            }
            Peak p = new Peak();
            double mx = (sx[bj + NV] - sx[bj]) / NV;
            p.offMs = LAG_MS - fj * BIN_MS; p.ncc = bv; p.z = z; p.pass = z >= MIN_Z && bv >= MIN_NCC && mx >= MIN_MEANX && mx <= 0.95; p.strong = p.pass && z >= STRONG_Z && bv >= STRONG_NCC;
            out.add(p);
        }
        return out;
    }

    Out analyze(Cue[] cues) {
        Out o = new Out();
        for (Win W : wins) { W.pk.clear(); W.rx.clear(); W.informative = false; W.strong = false; W.assigned = -1; }
        int nOk = 0;
        for (Win W : wins) if (W.ok) nOk++;
        o.nWin = wins.size();
        int sp = 0;
        for (Cue c : cues) if (c.speech) sp++;
        if (sp < 40 || nOk < 8) { o.why = sp < 40 ? "legenda com poucas falas" : "áudio sem janelas úteis"; return o; }
        double[] ncc = new double[NL], re = new double[NFFT], im = new double[NFFT], sx = new double[LX + 1], sx2 = new double[LX + 1];
        for (Win W : wins) for (int k = 0; k < DOMAIN.length; k++) { W.pk.add(new ArrayList<>()); W.rx.add(new ArrayList<>()); }
        for (int k = 0; k < DOMAIN.length; k++) {
            double[] x = raster(cues, DOMAIN[k]);
            for (Win W : wins) {
                if (!W.ok) continue;
                List<Peak> p = peaks(W, x, ncc, re, im, sx, sx2);
                W.rx.get(k).addAll(p);
                for (Peak q : p) if (q.pass) { W.pk.get(k).add(q); W.informative = true; if (q.strong) W.strong = true; }
            }
        }
        int nInf = 0;
        for (Win W : wins) if (W.pot) nInf++;
        o.nInf = nInf;
        o.dbg = debug();
        if (nInf < 8) { o.why = "só " + nInf + " janelas com fala no áudio"; return o; }
        // ---- hipóteses
        ArrayList<Hyp> hyps = new ArrayList<>();
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        for (int k = 0; k < DOMAIN.length; k++) {
            ArrayList<double[]> pts = new ArrayList<>();   // w, t, off, z
            for (Win W : wins) for (Peak p : W.pk.get(k)) pts.add(new double[]{W.w, W.centerMs, p.offMs, p.z});
            pts.sort((a, b) -> Double.compare(b[3], a[3]));
            while (pts.size() > 300) pts.remove(pts.size() - 1);
            for (int i = 0; i < pts.size(); i++) {
                double[] p = pts.get(i);
                addHyp(hyps, seen, k, p[2], 0);
                for (int j = i + 1; j < pts.size(); j++) {
                    double[] q = pts.get(j);
                    int dw = (int) Math.abs(q[0] - p[0]);
                    if (dw < 1 || dw > 24) continue;
                    double c1 = (q[2] - p[2]) / (q[1] - p[1]);
                    if (Math.abs(c1) > MAX_SLOPE || Math.abs(c1) < 1e-6) continue;
                    addHyp(hyps, seen, k, p[2] - c1 * p[1], c1);
                }
            }
        }
        // ---- segmentação gulosa
        ArrayList<Win> remaining = new ArrayList<>();
        for (Win W : wins) if (W.informative && W.pot) remaining.add(W);
        ArrayList<Hyp> chosen = new ArrayList<>();
        for (int it = 0; it < 5 && !remaining.isEmpty(); it++) {
            Hyp best = null;
            double bs = 0;
            for (Hyp h : hyps) {
                double s = 0;
                for (Win W : remaining) s += weight(h, W);
                s -= h.c1 == 0 ? 0 : 0.3 + 100 * Math.abs(h.c1);
                if (s > bs + 1e-9) { bs = s; best = h; }
            }
            if (best == null) break;
            ArrayList<Win> got = new ArrayList<>();
            for (Win W : remaining) if (weight(best, W) > 0) got.add(W);
            if (got.size() < (chosen.isEmpty() ? 3 : 2)) break;
            int id = chosen.size();
            chosen.add(best);
            for (Win W : got) W.assigned = id;
            remaining.removeAll(got);
        }
        // ---- corridas (troços) em ordem de tempo, depois de tirar atribuições isoladas
        ArrayList<Win> seq = new ArrayList<>();
        for (Win W : wins) if (W.assigned >= 0) seq.add(W);
        boolean changed = true;
        while (changed) {                                       // uma corrida de 1 janela (vizinhas de outro troço, ou na ponta) não prova nada: cai
            changed = false;
            for (int i = 0; i < seq.size(); i++) {
                int prev = i > 0 ? seq.get(i - 1).assigned : -1, next = i + 1 < seq.size() ? seq.get(i + 1).assigned : -1, me = seq.get(i).assigned;
                if (me != prev && me != next) { seq.get(i).assigned = -1; seq.remove(i); changed = true; break; }
            }
        }
        ArrayList<Run> runs = new ArrayList<>();
        for (Win W : seq) {
            Run last = runs.isEmpty() ? null : runs.get(runs.size() - 1);
            if (last != null && last.h == chosen.get(W.assigned)) { last.lastW = W.w; last.nWin++; last.tHi = W.startMs + WIN_MS; }
            else {
                Run r = new Run();
                r.h = chosen.get(W.assigned); r.firstW = r.lastW = W.w; r.nWin = 1; r.tLo = W.startMs; r.tHi = W.startMs + WIN_MS;
                runs.add(r);
            }
        }
        // fundir troços vizinhos cujos modelos concordam (< 500 ms em todo o intervalo): a fragmentação por deriva minúscula não é corte
        boolean merged = true;
        while (merged && runs.size() > 1) {
            merged = false;
            for (int i = 0; i + 1 < runs.size(); i++) {
                Run p = runs.get(i), q = runs.get(i + 1);
                double a1 = p.h.a(), o1 = p.h.off(), a2 = q.h.a(), o2 = q.h.off();
                double s0 = (p.tLo - o1) / a1, s1 = (q.tHi - o2) / a2, worst = 0;
                for (int k = 0; k <= 8; k++) {
                    double s = s0 + (s1 - s0) * k / 8.0;
                    worst = Math.max(worst, Math.abs((a1 * s + o1) - (a2 * s + o2)));
                }
                if (worst >= 500) continue;
                Run keep = p.nWin >= q.nWin ? p : q, drop = keep == p ? q : p;
                int keepId = chosen.indexOf(keep.h);
                for (Win W : seq) if (W.assigned >= 0 && chosen.get(W.assigned) == drop.h) W.assigned = keepId;
                keep.nWin = p.nWin + q.nWin; keep.firstW = p.firstW; keep.lastW = q.lastW; keep.tLo = p.tLo; keep.tHi = q.tHi;
                runs.set(i, keep); runs.remove(i + 1);
                merged = true; break;
            }
        }
        int expl = 0;
        for (Run r : runs) { expl += r.nWin; r.a = r.h.a(); r.off = r.h.off(); r.sigLo = (r.tLo - r.off) / r.a; r.sigHi = (r.tHi - r.off) / r.a; }
        o.runs = runs; o.nExpl = expl; o.nRuns = runs.size();
        o.nExpl = expl;
        // resíduos
        ArrayList<Double> res = new ArrayList<>();
        for (Win W : seq) {
            Hyp h = chosen.get(W.assigned);
            double bd = 1e18;
            for (Peak p : W.pk.get(h.k)) bd = Math.min(bd, Math.abs(p.offMs - h.offAt(W.centerMs)));
            if (bd < 1e17) res.add(bd);
        }
        Collections.sort(res);
        o.medResMs = res.isEmpty() ? 0 : res.get(res.size() / 2);
        o.maxResMs = res.isEmpty() ? 0 : res.get(res.size() - 1);
        if (!runs.isEmpty()) o.spanFrac = (runs.get(runs.size() - 1).tHi - runs.get(0).tLo) / (double) durMs;
        // fronteiras
        int nb = Math.max(0, runs.size() - 1);
        o.boundLo = new double[nb]; o.boundHi = new double[nb];
        for (int i = 0; i < nb; i++) {
            double lo = runs.get(i).sigHi, hi = runs.get(i + 1).sigLo;
            if (lo > hi) { double m = (lo + hi) / 2; lo = m; hi = m; }
            o.boundLo[i] = lo; o.boundHi[i] = hi;
        }
        // classe: janelas explicadas (E) contra janelas FORTES que nenhum troço explica (conflito); janelas sem pico forte não pesam
        int conf = 0;
        for (Win W : wins) if (W.pot && W.strong && W.assigned < 0) conf++;
        o.cover = expl / (double) Math.max(1, expl + conf);
        if (expl < 6) { o.cls = "sem_prova"; o.why = "só " + expl + " janelas explicadas por um modelo (" + conf + " janelas fortes sem modelo)"; }
        else if (o.cover >= 0.8 && o.spanFrac >= 0.5 && runs.size() == 1) { o.cls = "bate"; }
        else if (o.cover >= 0.8 && o.spanFrac >= 0.5 && runs.size() <= 4) { o.cls = "bate_trocos"; }
        else { o.cls = "parcial"; o.why = String.format(Locale.ROOT, "explica %d janelas, %d fortes sem modelo (cobertura %.0f%%), %d troços, abrange %.0f%% do filme", expl, conf, 100 * o.cover, runs.size(), 100 * o.spanFrac); }
        if (o.hasTruth()) lead(o, cues);
        return o;
    }

    /** diagnóstico (só números): por janela o melhor pico em qualquer domínio e os aglomerados de atraso (domínio, atraso a 400 ms, janelas, z mediano) com picos relaxados */
    String debug() {
        StringBuilder b = new StringBuilder();
        double vf = 0; int n = 0;
        for (Win W : wins) if (W.ok) { n++; }
        for (float x : v100) if (x > 0.5f) vf++;
        b.append(String.format(Locale.ROOT, "vadfala=%.2f janelas_ok=%d/%d;", vf / Math.max(1, v100.length), n, wins.size()));
        StringBuilder per = new StringBuilder();
        java.util.HashMap<String, ArrayList<Double>> cl = new java.util.HashMap<>();
        for (Win W : wins) {
            Peak bp = null; int bk = -1;
            for (int k = 0; k < DOMAIN.length; k++) for (Peak p : W.rx.get(k)) {
                if (bp == null || p.z > bp.z) { bp = p; bk = k; }
                cl.computeIfAbsent(k + ":" + Math.round(p.offMs / 400.0), x -> new ArrayList<>()).add(p.z);
            }
            per.append(bp == null ? "-" : String.format(Locale.ROOT, "%d/%.0f/%.2f/%.0f", bk, bp.z, bp.ncc, bp.offMs / 1000)).append(' ');
        }
        b.append(" melhor_por_janela(dom/z/ncc/off_s)=").append(per);
        ArrayList<Map.Entry<String, ArrayList<Double>>> es = new ArrayList<>(cl.entrySet());
        es.sort((x, y) -> y.getValue().size() - x.getValue().size());
        b.append(" aglomerados:");
        for (int i = 0; i < Math.min(4, es.size()); i++) {
            ArrayList<Double> zs = es.get(i).getValue();
            Collections.sort(zs);
            String[] kk = es.get(i).getKey().split(":");
            b.append(String.format(Locale.ROOT, " [dom %s off %.1fs n=%d zmed=%.1f]", kk[0], Long.parseLong(kk[1]) * 0.4, zs.size(), zs.get(zs.size() / 2)));
        }
        return b.toString();
    }

    /** o início de fala do VAD (p >= 0,5 depois de 300 ms abaixo de 0,3) perto do início de cada fala isolada da legenda levada ao vídeo; mediana da diferença */
    private void lead(Out o, Cue[] cues) {
        ArrayList<Double> d = new ArrayList<>();
        double prevEnd = -1e12;
        for (Cue c : cues) {
            if (!c.speech) continue;
            double m = o.map(c.startMs), me = o.map(c.speechEnd(true));
            double pe = prevEnd;
            prevEnd = Math.max(prevEnd, me);
            if (Double.isNaN(m) || o.uncertain(c.startMs) || m < 1000 || m > durMs - 4000 || m - pe < 900) continue;
            int a = (int) Math.max(30, (m - 400) / 10), b = (int) Math.min(v100.length - 1, (m + 1500) / 10);
            for (int i = a; i <= b; i++) {
                if (v100[i] < 0.5f) continue;
                double before = 0;
                for (int k = i - 30; k < i; k++) before += v100[k];
                if (before / 30 < 0.3) { d.add(i * 10.0 - m); }
                break;
            }
        }
        o.leadN = d.size();
        if (d.size() >= 20) { Collections.sort(d); o.leadMed = d.get(d.size() / 2); }
    }

    private static void addHyp(ArrayList<Hyp> hyps, java.util.HashSet<String> seen, int k, double c0, double c1) {
        String key = k + ":" + Math.round(c0 / 100.0) + ":" + Math.round(c1 * 1e5);
        if (!seen.add(key)) return;
        Hyp h = new Hyp();
        h.k = k; h.c0 = c0; h.c1 = c1;
        hyps.add(h);
    }

    /** peso da janela W para a hipótese h: 0 se nenhum pico do domínio cai a menos de TOL_MS da reta */
    private static double weight(Hyp h, Win W) {
        double best = 0, line = h.offAt(W.centerMs);
        for (Peak p : W.pk.get(h.k)) {
            if (Math.abs(p.offMs - line) <= TOL_MS) best = Math.max(best, 0.5 + 0.5 * Math.min(p.z, 15) / 15);
        }
        return best;
    }

}
