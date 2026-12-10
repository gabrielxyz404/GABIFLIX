package io.github.gabrielxyz404.gabiflix.audiosync;

import java.io.*;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.file.*;
import java.util.*;

/**
 * Mede mono x diálogo (e as peças de limpeza) com o MESMO motor do app: Silero em Java puro (JavaSileroVad) e a correlação do AudioAligner
 * (suavização de 60 ms, máscara fina das legendas, busca de ±10 s, z do pico fora de ±500 ms, margem para o 2.º pico).
 * Uso: DialogoBench <rotulo> <wav multicanal 16 kHz> <legenda.srt> <silero_v5_16k.bin> [truth=<ms>|auto] [mono=<wav mono do libVLC>] [tri=<n>]
 * Saída (uma linha por registo; o resumo.py junta):
 *   W  rotulo variante janela_s inicio_ms z margem ncc hit conf delta     (uma por janela)
 *   V  rotulo variante precisao recall fpr f1                            (VAD binário contra a máscara da legenda)
 *   A  rotulo variante aceita erro_ms                                    (solve do motor sobre trios de janelas de 90 s, legenda deslocada)
 *   C  rotulo item ms_por_s_de_audio                                     (CPU)
 */
public class DialogoBench {
    static final ThreadMXBean TM = ManagementFactory.getThreadMXBean();

    static long cpu() { return TM.getCurrentThreadCpuTime(); }

    // ------------------------------------------------------------------ WAV
    static short[] wavData(byte[] b, DialogReduce.Fmt f) {
        int n = (int) (f.dataBytes / 2);
        short[] s = new short[n];
        for (int i = 0; i < n; i++) s[i] = (short) ((b[(int) f.dataOff + 2 * i] & 0xff) | (b[(int) f.dataOff + 2 * i + 1] << 8));
        return s;
    }

    static short[] chan(short[] x, int ch, int idx) {
        int n = x.length / ch;
        short[] o = new short[n];
        for (int i = 0; i < n; i++) o[i] = x[i * ch + idx];
        return o;
    }

    /** o que o libVLC faria com channels=1 (emulado, sem LFE): 0,5(L+R) + 0,7071 C + 0,3536 (SL+SR); com 2 canais (L+R)/2 */
    static short[] monoItu(short[] x, int ch, int mask) {
        if (ch == 1) return x;
        int n = x.length / ch;
        int li = DialogReduce.leftIndex(ch, mask), ri = DialogReduce.rightIndex(ch, mask), ci = DialogReduce.centerIndex(ch, mask);
        int s1 = -1, s2 = -1;
        if (ch >= 5) {
            if (mask != 0) {
                s1 = DialogReduce.indexOf(ch, mask, 4); s2 = DialogReduce.indexOf(ch, mask, 5);
                if (s1 < 0) { s1 = DialogReduce.indexOf(ch, mask, 9); s2 = DialogReduce.indexOf(ch, mask, 10); }
            } else { s1 = ch == 6 ? 4 : 3; s2 = s1 + 1; }
        }
        short[] o = new short[n];
        for (int i = 0; i < n; i++) {
            double v = 0.5 * (x[i * ch + li] + x[i * ch + ri]);
            if (ci >= 0) v += 0.7071 * x[i * ch + ci];
            if (s1 >= 0 && s2 >= 0) v += 0.3536 * (x[i * ch + s1] + x[i * ch + s2]);
            o[i] = DialogReduce.clip(v);
        }
        return o;
    }

    // ------------------------------------------------------------------ correlação (a do AudioAligner.fineWindow, mas devolvendo a curva)
    static double[] ncc(float[] x0, long startMs, float[] fine, int R, double floorFrac) {
        int n = x0.length;
        double mean = 0;
        for (float v : x0) mean += v;
        mean /= n;
        float[] x = new float[n];
        double nn = 0;
        for (int i = 0; i < n; i++) { x[i] = (float) (x0[i] - mean); nn += (double) x[i] * x[i]; }
        double xnorm = Math.sqrt(nn);
        double[] out = new double[2 * R + 1];
        if (xnorm < 1e-6) return out;
        int L = n + 2 * R;
        float[] M = new float[L];
        double[] p1 = new double[L + 1], p2 = new double[L + 1];
        for (int j = 0; j < L; j++) {
            double u = startMs + 10.0 * (j - R) + 5.0;
            float v = AudioAligner.cov(fine, u);
            M[j] = v; p1[j + 1] = p1[j] + v; p2[j + 1] = p2[j] + (double) v * v;
        }
        double floorVar;
        if (floorFrac < 0) floorVar = 0.03 * n;
        else {
            double gm = 0, gv = 0;
            for (float v : fine) gm += v;
            gm /= fine.length;
            for (float v : fine) gv += (v - gm) * (v - gm);
            gv /= fine.length;
            floorVar = floorFrac * n * gv;
        }
        for (int D = -R; D <= R; D++) {
            int o = R - D;
            double num = 0;
            for (int j = 0; j < n; j++) num += x[j] * M[j + o];
            double s1 = p1[o + n] - p1[o], s2 = p2[o + n] - p2[o];
            double var = s2 - s1 * s1 / n;
            if (var < floorVar) var = floorVar;
            out[D + R] = num / (xnorm * Math.sqrt(var));
        }
        return out;
    }

    static int argmax(double[] c) { int b = 0; for (int i = 1; i < c.length; i++) if (c[i] > c[b]) b = i; return b; }

    /** {z, segundo pico} fora de ±500 ms do pico */
    static double[] zOf(double[] c, int bi) {
        double mu = 0, s2 = 0, sec = -1e9;
        int cn = 0;
        for (int i = 0; i < c.length; i++) if (Math.abs(i - bi) > 50) { mu += c[i]; s2 += c[i] * c[i]; cn++; if (c[i] > sec) sec = c[i]; }
        if (cn <= 10) return new double[]{0, sec, 0, 1};
        mu /= cn;
        double sd = Math.sqrt(Math.max(1e-12, s2 / cn - mu * mu));
        return new double[]{(c[bi] - mu) / sd, sec, mu, sd};
    }

    // ------------------------------------------------------------------ variantes
    static final class Sig {
        final String name; final short[] pcm;
        Sig(String n, short[] p) { name = n; pcm = p; }
    }

    /** bloco por janela: probabilidades base e peças */
    static final class Blk {
        float[] silero, wc, m;
        long startMs;
    }

    interface Win { }

    public static void main(String[] a) throws Exception {
        String label = a[0];
        byte[] wb = Files.readAllBytes(Paths.get(a[1]));
        DialogReduce.Fmt f = DialogReduce.parse(wb, (int) Math.min(wb.length, 4096), wb.length);
        if (!f.ok) throw new IOException("WAV ilegível");
        short[] x = wavData(wb, f);
        wb = null;
        int ch = f.channels, mask = f.mask;
        Cue[] cues = Cue.parseSrt(new String(Files.readAllBytes(Paths.get(a[2])), "UTF-8"));
        byte[] weights = Files.readAllBytes(Paths.get(a[3]));
        String truthArg = "0", monoPath = null;
        int tri = 30;
        for (int i = 4; i < a.length; i++) {
            if (a[i].startsWith("truth=")) truthArg = a[i].substring(6);
            else if (a[i].startsWith("mono=")) monoPath = a[i].substring(5);
            else if (a[i].startsWith("tri=")) tri = Integer.parseInt(a[i].substring(4));
        }
        int n = x.length / ch;
        double secs = n / 16000.0;

        // ---- sinais
        long t0 = cpu();
        short[] mono = monoPath != null ? wavData(readAll(monoPath), parseFile(monoPath)) : monoItu(x, ch, mask);
        long tMono = cpu() - t0;
        DialogReduce.Params P = new DialogReduce.Params();
        t0 = cpu();
        short[] dial = DialogReduce.reduce(x, ch, mask, P);
        long tDial = cpu() - t0;
        System.out.printf(Locale.ROOT, "C %s reduce_dialogo %.2f%n", label, tDial / 1e6 / secs);
        System.out.printf(Locale.ROOT, "C %s mono_emulado %.2f%n", label, tMono / 1e6 / secs);
        if (ch == 2) {
            // variantes do centro em estéreo (só informativas): média, porta de banda larga, bandas
            for (int mode : new int[]{DialogReduce.STEREO_MID, DialogReduce.STEREO_GATE, DialogReduce.STEREO_BANDS}) {
                DialogReduce.Params q = new DialogReduce.Params(); q.stereoMode = mode;
                t0 = cpu(); DialogReduce.reduce(x, ch, mask, q); long tt = cpu() - t0;
                System.out.printf(Locale.ROOT, "C %s estereo_modo%d %.2f%n", label, mode, tt / 1e6 / secs);
            }
        }
        short[] left = null, right = null;
        {
            int li = DialogReduce.leftIndex(ch, mask), ri = DialogReduce.rightIndex(ch, mask);
            if (li >= 0 && ri >= 0) { left = chan(x, ch, li); right = chan(x, ch, ri); }
        }
        Sig[] sigs = new Sig[]{new Sig("mono", mono), new Sig("dialogo", dial)};
        if (ch >= 3 && left != null) {   // 5.1: também o centro "fantasma" de L/R (o que se faria se o C estivesse mudo)
            DialogReduce.Params q = new DialogReduce.Params(); q.stereoMode = DialogReduce.STEREO_BANDS;
            short[] ph = DialogReduce.stereo(left, right, n, q);
            sigs = new Sig[]{sigs[0], sigs[1], new Sig("fantasmaLR", ph)};
        }
        if (ch == 2) {   // variantes do centro estéreo (só medição): porta de banda larga e bandas mais seletivas
            DialogReduce.Params g1 = new DialogReduce.Params(); g1.stereoMode = DialogReduce.STEREO_GATE;
            DialogReduce.Params g2 = new DialogReduce.Params(); g2.timeAlpha = 0.85; g2.freqSpan = 3; g2.power = 3.0;
            DialogReduce.Params g3 = new DialogReduce.Params(); g3.stereoMode = DialogReduce.STEREO_MS;
            long cm = cpu(); short[] msOut = DialogReduce.reduce(x, ch, mask, g3); cm = cpu() - cm;
            System.out.printf(Locale.ROOT, "C %s estereo_ms %.2f%n", label, cm / 1e6 / secs);
            sigs = new Sig[]{sigs[0], sigs[1], new Sig("estereo_porta", DialogReduce.reduce(x, ch, mask, g1)), new Sig("estereo_bandas_seletivas", DialogReduce.reduce(x, ch, mask, g2)), new Sig("estereo_ms", msOut)};
        }
        x = null;

        VadHolder vad = new VadHolder(weights);
        float[] fine = AudioAligner.fineMask(cues, true);
        AudioAligner.Params AP = new AudioAligner.Params();
        float[] onsMask = DialogClean.onsetMask(cues, fine.length);

        // ---- verdade (atraso real da legenda): 0 nos sintéticos; "auto" = consenso das janelas de 90 s com o canal de diálogo
        double truth = 0;
        if (truthArg.equals("auto")) {
            ArrayList<Double> ds = new ArrayList<>();
            for (long st = 0; st + 90000 <= n / 16; st += 90000) {
                if (cover(fine, st, 90000) < 0.15) continue;
                float[] p = vad.p(slice(dial, st, 90000));
                double[] c = ncc(AudioAligner.smooth(p, AP.smoothMs), st, fine, 1500, -1);
                int bi = argmax(c);
                if (zOf(c, bi)[0] >= 5) ds.add((bi - 1500) * 10.0);
            }
            Collections.sort(ds);
            truth = ds.isEmpty() ? 0 : ds.get(ds.size() / 2);
            System.out.printf(Locale.ROOT, "T %s truth_auto_ms=%.0f janelas=%d%n", label, truth, ds.size());
        } else truth = Double.parseDouble(truthArg);

        // variantes: sinal, wc, syl, ons
        String[][] V = {
                {"mono", "mono", "0", "0", "0"}, {"dialogo", "dialogo", "0", "0", "0"},
                {"mono+centro", "mono", "1", "0", "0"}, {"mono+silabica", "mono", "0", "1", "0"}, {"mono+onsets", "mono", "0", "0", "1"},
                {"dialogo+centro", "dialogo", "1", "0", "0"}, {"dialogo+silabica", "dialogo", "0", "1", "0"}, {"dialogo+onsets", "dialogo", "0", "0", "1"},
                {"mono+tudo", "mono", "1", "1", "1"}, {"dialogo+tudo", "dialogo", "1", "1", "1"},
        };
        HashMap<String, short[]> byName = new HashMap<>();
        for (Sig s : sigs) byName.put(s.name, s.pcm);
for (String extraName : new String[]{"estereo_porta", "estereo_bandas_seletivas", "estereo_ms"}) if (byName.containsKey(extraName)) {
            String[][] nv = new String[V.length + 1][];
            System.arraycopy(V, 0, nv, 0, V.length); nv[V.length] = new String[]{extraName, extraName, "0", "0", "0"}; V = nv;
        }
        if (byName.containsKey("estereo_ms")) {
            String[][] nv = new String[V.length + 1][];
            System.arraycopy(V, 0, nv, 0, V.length); nv[V.length] = new String[]{"estereo_ms+onsets", "estereo_ms", "0", "0", "1"}; V = nv;
        }
        if (byName.containsKey("fantasmaLR")) {
            String[][] extra = {{"fantasmaLR", "fantasmaLR", "0", "0", "0"}};
            String[][] nv = new String[V.length + 1][];
            System.arraycopy(V, 0, nv, 0, V.length); nv[V.length] = extra[0]; V = nv;
        }
        if (left == null) {   // sem par L/R (mono): as peças do centro não existem
            ArrayList<String[]> keep = new ArrayList<>();
            for (String[] v : V) if (v[2].equals("0")) keep.add(v);
            V = keep.toArray(new String[0][]);
        }

        // ---- janelas de 20 s e de 90 s
        long[] lens = {20000, 90000};
        long cpuVad = 0, cpuSyl = 0, cpuWc = 0, cpuClean = 0, cpuOns = 0, cpuHyb = 0, audioMs = 0;
        // para o solve: p (sem média móvel) por variante e janela de 90 s
        HashMap<String, ArrayList<Window>> solveWins = new HashMap<>();
        for (long len : lens) {
            for (long st = 0; st + len <= n / 16; st += len) {
                if (cover(fine, st, len) < 0.15) continue;   // as mesmas janelas para todas as variantes
                // blocos base por sinal
                HashMap<String, float[]> pS = new HashMap<>(), mS = new HashMap<>();
                for (Sig s : sigs) {
                    short[] sl = slice(s.pcm, st, len);
                    long c0 = cpu(); float[] p = vad.p(sl); cpuVad += cpu() - c0;
                    c0 = cpu(); float[] m = DialogClean.syllabic(sl, sl.length); cpuSyl += cpu() - c0;
                    pS.put(s.name, p); mS.put(s.name, m);
                    if (s.name.equals("mono")) audioMs += len;
                }
                float[] wc = null;
                if (left != null) { long c0 = cpu(); wc = DialogClean.centerWeight(slice(left, st, len), slice(right, st, len), (int) (len * 16)); cpuWc += cpu() - c0; }
                for (String[] v : V) {
                    String base = v[1];
                    boolean uWc = v[2].equals("1"), uSyl = v[3].equals("1"), uOns = v[4].equals("1");
                    float[] p0 = pS.get(base);
                    long c0 = cpu();
                    float[] pg = DialogClean.gate(p0, uWc ? wc : null, uSyl ? mS.get(base) : null);
                    float[] pc = (uWc || uSyl) ? DialogClean.subtractLocalMean(pg, 1500) : pg;
                    cpuClean += cpu() - c0;
                    double[] env = ncc(AudioAligner.smooth(pc, AP.smoothMs), st, fine, 1000, -1);
                    int bi = argmax(env);
                    double[] ze = zOf(env, bi);
                    double z = ze[0], sec = ze[1], bestD = (bi - 1000) * 10.0;
                    double nccBest = env[bi], marg = nccBest > 0 ? (nccBest - sec) / nccBest : 0;
                    if (uOns) {
                        c0 = cpu();
                        float[] on = DialogClean.onsets(pc);
                        double[] co = ncc(AudioAligner.smooth(on, 30), st, onsMask, 1000, 0.12);
                        int bo = argmax(co);
                        double[] zo = zOf(co, bo);
                        double[] comb = new double[env.length];
                        for (int i = 0; i < comb.length; i++) comb[i] = 0.65 * (env[i] - ze[2]) / ze[3] + 0.35 * (co[i] - zo[2]) / zo[3];
                        int bc = argmax(comb);
                        double sc = -1e9;
                        for (int i = 0; i < comb.length; i++) if (Math.abs(i - bc) > 50 && comb[i] > sc) sc = comb[i];
                        z = comb[bc]; marg = z > 0 ? (z - sc) / z : 0; bestD = (bc - 1000) * 10.0; nccBest = env[bc];
                        cpuHyb += cpu() - c0;
                    }
                    boolean hit = Math.abs(bestD - truth) <= 150;
                    boolean conf = nccBest >= AP.winMinNcc && (marg >= AP.winMinMargin || z >= AP.winMinZ);
                    System.out.printf(Locale.ROOT, "W %s %s %d %d %.3f %.4f %.4f %d %d %.0f%n", label, v[0], len / 1000, st, z, marg, nccBest, hit ? 1 : 0, conf ? 1 : 0, bestD);
                    if (len == 90000 && !uOns) {
                        solveWins.computeIfAbsent(v[0], k -> new ArrayList<>()).add(new Window(st, pg));
                    }
                    // VAD binário (só uma vez por janela de 20 s e por variante sem onsets)
                    if (len == 20000 && !uOns) vadAcc(v[0], pg, st, fine, 0.5f);
                }
            }
        }
        for (Map.Entry<String, long[]> e : VACC.entrySet()) {
            long[] q = e.getValue();   // tp, fp, fn, tn
            double pr = q[0] + q[1] > 0 ? q[0] / (double) (q[0] + q[1]) : 0, rc = q[0] + q[2] > 0 ? q[0] / (double) (q[0] + q[2]) : 0, fpr = q[1] + q[3] > 0 ? q[1] / (double) (q[1] + q[3]) : 0;
            double f1 = pr + rc > 0 ? 2 * pr * rc / (pr + rc) : 0;
            System.out.printf(Locale.ROOT, "V %s %s %.4f %.4f %.4f %.4f%n", label, e.getKey(), pr, rc, fpr, f1);
        }
        double as = Math.max(1e-9, audioMs / 1000.0);   // segundos de áudio por sinal (soma das duas durações)
        double nsig = sigs.length;
        System.out.printf(Locale.ROOT, "C %s silero %.2f%n", label, cpuVad / 1e6 / (as * nsig));
        System.out.printf(Locale.ROOT, "C %s silabica %.2f%n", label, cpuSyl / 1e6 / (as * nsig));
        if (left != null) System.out.printf(Locale.ROOT, "C %s peso_centro %.2f%n", label, cpuWc / 1e6 / as);
        System.out.printf(Locale.ROOT, "C %s limpeza_gate_media %.2f%n", label, cpuClean / 1e6 / (as * V.length));
        System.out.printf(Locale.ROOT, "C %s onsets_hibrido %.2f%n", label, cpuHyb / 1e6 / (as * 2));

        // ---- solve: trios de janelas de 90 s, legenda deslocada 2400 ms
        Cue[] sh = new Cue[cues.length];
        long shift = 2400;
        for (int i = 0; i < cues.length; i++) sh[i] = new Cue(cues[i].startMs + shift, cues[i].endMs + shift, cues[i].chars, cues[i].speech);
        Random rnd = new Random(7);
        long durMs = n / 16;
        int W0 = solveWins.isEmpty() ? 0 : solveWins.values().iterator().next().size();
        if (W0 >= 3) {
            ArrayList<int[]> triples = new ArrayList<>();
            for (int i = 0; i < W0; i++) for (int j = i + 1; j < W0; j++) for (int k = j + 1; k < W0; k++) triples.add(new int[]{i, j, k});
            Collections.shuffle(triples, rnd);
            for (String[] v : V) {
                if (v[4].equals("1")) continue;
                ArrayList<Window> ws = solveWins.get(v[0]);
                if (ws == null) continue;
                for (int t = 0; t < Math.min(tri, triples.size()); t++) {
                    int[] tr = triples.get(t);
                    Window[] w3 = {ws.get(tr[0]), ws.get(tr[1]), ws.get(tr[2])};
                    Result r;
                    try { r = AudioAligner.solve(sh, w3, durMs, new AudioAligner.Params()); } catch (Throwable e) { continue; }
                    double err = Math.abs((r.offsetMs + shift) - truth);
                    System.out.printf(Locale.ROOT, "A %s %s %d %.0f %.1f%n", label, v[0], r.accepted ? 1 : 0, err, r.z);
                }
            }
        }
    }

    // ------------------------------------------------------------------ util
    static final HashMap<String, long[]> VACC = new HashMap<>();

    static void vadAcc(String variant, float[] p, long st, float[] fine, float thr) {
        long[] q = VACC.computeIfAbsent(variant, k -> new long[4]);
        int i0 = (int) (st / 10);
        for (int i = 0; i < p.length; i++) {
            int k = i0 + i;
            // verdade: dentro de uma fala; a folga de ±300 ms nas bordas fica de fora (a legenda não tem o instante exato)
            boolean in = false, near = false;
            for (int d = -30; d <= 30; d += 10) { int kk = k + d; float v = kk >= 0 && kk < fine.length ? fine[kk] : 0; if (v > 0.5f) near = true; if (v < 0.5f && d == 0) { /* fora */ } }
            float v0 = k >= 0 && k < fine.length ? fine[k] : 0;
            in = v0 > 0.5f;
            boolean edge = near && !in;
            boolean ins = true;
            if (in) { for (int d = -30; d <= 30; d += 10) { int kk = k + d; float v = kk >= 0 && kk < fine.length ? fine[kk] : 0; if (v <= 0.5f) ins = false; } if (!ins) continue; }
            if (edge) continue;
            boolean pred = p[i] > thr;
            if (in) { if (pred) q[0]++; else q[2]++; } else { if (pred) q[1]++; else q[3]++; }
        }
    }

    static double cover(float[] fine, long st, long len) {
        int a = (int) (st / 10), b = (int) ((st + len) / 10);
        double s = 0;
        for (int i = a; i < b && i < fine.length; i++) s += fine[i] > 0.5f ? 1 : 0;
        return s / (b - a);
    }

    static short[] slice(short[] x, long stMs, long lenMs) {
        int a = (int) (stMs * 16), b = (int) Math.min(x.length, a + lenMs * 16);
        return Arrays.copyOfRange(x, a, b);
    }

    static byte[] readAll(String p) throws IOException { return Files.readAllBytes(Paths.get(p)); }

    static DialogReduce.Fmt parseFile(String p) throws IOException {
        byte[] b = readAll(p);
        DialogReduce.Fmt f = DialogReduce.parse(b, (int) Math.min(b.length, 4096), b.length);
        if (!f.ok || f.channels != 1) throw new IOException("o WAV mono não é mono: " + p);
        return f;
    }

    /** o VAD é do app (Java puro); uma instância */
    static final class VadHolder {
        final JavaSileroVad v;
        VadHolder(byte[] w) { v = new JavaSileroVad(w, 1, null); }
        float[] p(short[] pcm) { return v.speechProb(pcm, pcm.length, 16000); }
    }
}
