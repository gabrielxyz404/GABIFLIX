package io.github.gabrielxyz404.gabiflix.audiosync;

import java.nio.file.*;
import java.util.*;

/**
 * Mostra o que o libVLC pôs num WAV de teste cujos canais têm um tom cada (FL 440, FR 554, FC 660, LFE 60, BL/SL 880, BR/SR 990, SL2 1100, SR2 1200 Hz):
 * cabeçalho (canais, máscara, onde começam os dados), tom dominante por canal e o canal que o DialogReduce escolheria como central.
 * Saída "ORDEM ..." e código 1 se o canal central escolhido não for o do tom de 660 Hz. Uso: ProbeOrder <wav> [canais esperados]
 */
public class ProbeOrder {
    static double goertzel(short[] x, int ch, int idx, double f) {
        double w = 2 * Math.PI * f / 16000.0, c = 2 * Math.cos(w), s1 = 0, s2 = 0;
        int n = Math.min(x.length / ch, 16000 * 8);
        int off = Math.min(x.length / ch / 4, 16000);   // pula o início (transitórios do codificador)
        for (int i = 0; i < n; i++) { double v = x[(off + i) * ch + idx] / 32768.0; double s = v + c * s1 - s2; s2 = s1; s1 = s; }
        return (s1 * s1 + s2 * s2 - c * s1 * s2) / n;
    }

    public static void main(String[] a) throws Exception {
        byte[] b = Files.readAllBytes(Paths.get(a[0]));
        DialogReduce.Fmt f = DialogReduce.parse(b, (int) Math.min(b.length, 4096), b.length);
        StringBuilder hex = new StringBuilder();
        for (int i = 0; i < Math.min(80, b.length); i++) hex.append(String.format("%02x", b[i]));
        System.out.println("CABECALHO " + hex);
        System.out.printf("ORDEM ok=%b tag=%d canais=%d taxa=%d bits=%d mascara=0x%X dados_em=%d bytes_de_dados=%d%n", f.ok, f.tag, f.channels, f.rate, f.bits, f.mask, f.dataOff, f.dataBytes);
        if (!f.ok) { System.out.println("ORDEM FALHOU: cabeçalho ilegível"); System.exit(1); }
        short[] x = DialogoBench.wavData(b, f);
        double[] tones = {440, 554, 660, 60, 880, 990, 1100, 1200};
        int ch = f.channels;
        StringBuilder m = new StringBuilder();
        int[] dom = new int[ch];
        for (int c = 0; c < ch; c++) {
            int best = 0; double bv = -1;
            for (int t = 0; t < tones.length; t++) { double e = goertzel(x, ch, c, tones[t]); if (e > bv) { bv = e; best = t; } }
            dom[c] = (int) tones[best];
            m.append(c).append(':').append(dom[c]).append(' ');
        }
        System.out.println("ORDEM tons_por_canal " + m);
        int ci = DialogReduce.centerIndex(ch, f.mask), li = DialogReduce.leftIndex(ch, f.mask), ri = DialogReduce.rightIndex(ch, f.mask);
        System.out.printf("ORDEM indices_escolhidos C=%d L=%d R=%d%n", ci, li, ri);
        int want = a.length > 1 ? Integer.parseInt(a[1]) : -1;
        boolean bad = false;
        if (want > 0 && ch != want) { System.out.println("ORDEM FALHOU: canais " + ch + " em vez de " + want); bad = true; }
        if (ch >= 3) { if (ci < 0 || dom[ci] != 660) { System.out.println("ORDEM FALHOU: o canal central escolhido tem o tom " + (ci < 0 ? -1 : dom[ci]) + " e não 660 Hz"); bad = true; } }
        if (ch >= 2) { if (li < 0 || dom[li] != 440 || ri < 0 || dom[ri] != 554) { System.out.println("ORDEM FALHOU: L/R escolhidos com os tons " + (li < 0 ? -1 : dom[li]) + "/" + (ri < 0 ? -1 : dom[ri])); bad = true; } }
        System.out.println(bad ? "ORDEM RESULTADO FALHOU" : "ORDEM RESULTADO OK");
        System.exit(bad ? 1 : 0);
    }
}
