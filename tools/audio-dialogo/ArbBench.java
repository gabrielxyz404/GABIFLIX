package io.github.gabrielxyz404.gabiflix.audiosync;

import java.nio.file.*;
import java.util.*;

/**
 * Arbitragem com a faixa 5.1 dobrada: o atraso da legenda vem do canal C da faixa 5.1 de outra língua (dobragem com durações diferentes) e é verificado na faixa
 * principal 2.0 (DubTrack.crossCheck). Compara com a faixa principal sozinha.
 * Uso: ArbBench <rotulo> <principal 2.0 wav> <dobrada 5.1 wav> <legenda.srt> <silero.bin>
 * Linhas: "R rotulo janela_s inicio hit_principal z_principal hit_dobrada z_dobrada verificada(0/1) z_principal_na_hipotese contradicoes"
 */
public class ArbBench {
    public static void main(String[] a) throws Exception {
        byte[] b1 = Files.readAllBytes(Paths.get(a[1])), b2 = Files.readAllBytes(Paths.get(a[2]));
        DialogReduce.Fmt f1 = DialogReduce.parse(b1, Math.min(b1.length, 4096), b1.length), f2 = DialogReduce.parse(b2, Math.min(b2.length, 4096), b2.length);
        short[] x1 = DialogoBench.wavData(b1, f1), x2 = DialogoBench.wavData(b2, f2);
        short[] main = DialogReduce.reduce(x1, f1.channels, f1.mask, new DialogReduce.Params());
        // a principal 2.0 entra pelo caminho de hoje (mono = (L+R)/2); a dobrada pelo canal C
        short[] mainMono = new short[x1.length / 2];
        for (int i = 0; i < mainMono.length; i++) mainMono[i] = DialogReduce.clip(0.5 * (x1[2 * i] + x1[2 * i + 1]));
        short[] dub = DialogReduce.reduce(x2, f2.channels, f2.mask, new DialogReduce.Params());
        Cue[] cues = Cue.parseSrt(new String(Files.readAllBytes(Paths.get(a[3])), "UTF-8"));
        DialogoBench.VadHolder vad = new DialogoBench.VadHolder(Files.readAllBytes(Paths.get(a[4])));
        float[] fine = AudioAligner.fineMask(cues, true);
        AudioAligner.Params AP = new AudioAligner.Params();
        int n = Math.min(mainMono.length, dub.length);
        for (long len : new long[]{20000, 90000}) {
            for (long st = 0; st + len <= n / 16; st += len) {
                if (DialogoBench.cover(fine, st, len) < 0.15) continue;
                double[] cm = DialogoBench.ncc(AudioAligner.smooth(vad.p(DialogoBench.slice(mainMono, st, len)), AP.smoothMs), st, fine, 1000, -1);
                double[] cd = DialogoBench.ncc(AudioAligner.smooth(vad.p(DialogoBench.slice(dub, st, len)), AP.smoothMs), st, fine, 1000, -1);
                int bm = DialogoBench.argmax(cm), bd = DialogoBench.argmax(cd);
                double[] zm = DialogoBench.zOf(cm, bm), zd = DialogoBench.zOf(cd, bd);
                // z da principal no atraso da hipótese (curva da principal normalizada com a média/desvio fora do pico dela)
                double zHyp = (cm[bd] - zm[2]) / zm[3];
                // contradição: o pico da principal fica noutro atraso (> 300 ms) e é forte (z >= 5)
                int contra = (Math.abs(bm - bd) > 30 && zm[0] >= 5.0) ? 1 : 0;
                boolean ver = DubTrack.crossCheck(zHyp, contra);
                System.out.printf(Locale.ROOT, "R %s %d %d %d %.2f %d %.2f %d %.2f %d%n", a[0], len / 1000, st, Math.abs((bm - 1000) * 10.0) <= 150 ? 1 : 0, zm[0],
                        Math.abs((bd - 1000) * 10.0) <= 150 ? 1 : 0, zd[0], ver ? 1 : 0, zHyp, contra);
            }
        }
    }
}
