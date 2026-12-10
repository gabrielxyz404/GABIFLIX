package io.github.gabrielxyz404.gabiflix.audiosync;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.nio.file.*;
import java.util.*;

/**
 * CPU (e memória alocada) de cada peça extra por janela, em ms de CPU por segundo de áudio (0,05x tempo real = 50 ms/s), com p50/p90 sobre as janelas.
 * Uso: CpuBench <wav multicanal> <legenda.srt> <silero.bin> <saída.txt> [reps]. Cada peça corre `reps` vezes por janela (a 1.ª é aquecimento e não conta).
 * Linhas: "CPU <arch> <canais> <janela_s> <peça> p50_ms_s p90_ms_s max_alloc_kb"
 */
public class CpuBench {
    static final com.sun.management.ThreadMXBean TM = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    static long id = Thread.currentThread().getId();

    interface Job { void run() throws Exception; }

    static double[] measure(Job j) throws Exception {
        long a0 = TM.getThreadAllocatedBytes(id), c0 = TM.getCurrentThreadCpuTime();
        j.run();
        return new double[]{TM.getCurrentThreadCpuTime() - c0, TM.getThreadAllocatedBytes(id) - a0};
    }

    static double pct(List<Double> v, double p) { List<Double> s = new ArrayList<>(v); Collections.sort(s); return s.isEmpty() ? 0 : s.get((int) Math.min(s.size() - 1, Math.floor(p * (s.size() - 1) + 0.5))); }

    public static void main(String[] a) throws Exception {
        byte[] wb = Files.readAllBytes(Paths.get(a[0]));
        DialogReduce.Fmt f = DialogReduce.parse(wb, Math.min(wb.length, 4096), wb.length);
        int ch = f.channels;
        short[] x = DialogoBench.wavData(wb, f);
        wb = null;
        Cue[] cues = Cue.parseSrt(new String(Files.readAllBytes(Paths.get(a[1])), "UTF-8"));
        byte[] weights = Files.readAllBytes(Paths.get(a[2]));
        int reps = a.length > 4 ? Integer.parseInt(a[4]) : 3;
        String arch = System.getProperty("os.arch");
        JavaSileroVad vad = new JavaSileroVad(weights, 1, null);
        DialogReduce.Params P = new DialogReduce.Params();
        float[] fine = AudioAligner.fineMask(cues, true);
        float[] onsMask = DialogClean.onsetMask(cues, fine.length);
        int li = DialogReduce.leftIndex(ch, f.mask), ri = DialogReduce.rightIndex(ch, f.mask);
        StringBuilder out = new StringBuilder();
        for (int lenS : new int[]{20, 90}) {
            String[] items = {"reduce_ficheiro", "silabica", "peso_centro", "gate+media15s", "onsets+correlacao", "silero(referencia)"};
            Map<String, List<Double>> ms = new LinkedHashMap<>(), al = new LinkedHashMap<>();
            for (String it : items) { ms.put(it, new ArrayList<>()); al.put(it, new ArrayList<>()); }
            int nWin = (x.length / ch) / (16000 * lenS);
            for (int w = 1; w < Math.min(nWin, 9); w++) {
                int n = 16000 * lenS;
                short[] seg = Arrays.copyOfRange(x, w * n * ch, (w + 1) * n * ch);
                File wav = File.createTempFile("cpub", ".wav"), mono = File.createTempFile("cpub", ".mono.wav");
                ParityDump.writeWav(wav, seg, ch, f.mask);
                short[] ml = new short[n], mr = new short[n], mm = new short[n];
                for (int i = 0; i < n; i++) { ml[i] = seg[i * ch + li]; mr[i] = seg[i * ch + ri]; mm[i] = DialogReduce.clip(0.5 * (ml[i] + mr[i])); }
                float[] pv = vad.speechProb(mm, n, 16000);
                float[] wc = DialogClean.centerWeight(ml, mr, n), m = DialogClean.syllabic(mm, n);
                for (int r = 0; r <= reps; r++) {
                    final float[] pvf = pv;
                    double[][] res = new double[items.length][];
                    res[0] = measure(() -> DialogReduce.reduceFile(wav, mono, P));
                    res[1] = measure(() -> DialogClean.syllabic(mm, n));
                    res[2] = measure(() -> DialogClean.centerWeight(ml, mr, n));
                    res[3] = measure(() -> DialogClean.clean(pvf, wc, m));
                    final long st0 = (long) w * lenS * 1000;
                    res[4] = measure(() -> {
                        float[] cl = DialogClean.clean(pvf, wc, m);
                        float[] on = DialogClean.onsets(cl);
                        DialogoBench.ncc(AudioAligner.smooth(on, 30), st0, onsMask, 1000, 0.12);
                    });
                    res[5] = r == 0 || r == reps ? measure(() -> vad.speechProb(mm, n, 16000)) : new double[]{0, 0};
                    if (r == 0) continue;
                    for (int k = 0; k < items.length; k++) {
                        if (k == 5 && r != reps) continue;
                        ms.get(items[k]).add(res[k][0] / 1e6 / lenS);
                        al.get(items[k]).add(res[k][1] / 1024.0);
                    }
                }
                wav.delete(); mono.delete();
            }
            for (String it : items) {
                List<Double> v = ms.get(it);
                double mx = 0;
                for (double d : al.get(it)) mx = Math.max(mx, d);
                out.append(String.format(Locale.ROOT, "CPU %s %d %d %s %.3f %.3f %.0f%n", arch, ch, lenS, it, pct(v, 0.5), pct(v, 0.9), mx));
            }
        }
        Files.write(Paths.get(a[3]), out.toString().getBytes("UTF-8"), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        System.out.print(out);
    }
}
