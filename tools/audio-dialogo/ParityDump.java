package io.github.gabrielxyz404.gabiflix.audiosync;

import java.io.File;
import java.nio.file.*;
import java.util.*;

/** Gera sinais determinísticos (sem ficheiros) e imprime a saída do modo diálogo, para o Swift (swift/main.swift) ter de coincidir. Linhas: "NOME i valor". */
public class ParityDump {
    static long st = 12345;
    static double rnd() { st = (st * 1103515245L + 12345L) & 0x7fffffffL; return st / 1073741824.0 - 1.0; }

    static short[] signal(int ch, int secs) {
        int n = 16000 * secs;
        short[] x = new short[n * ch];
        st = 12345;
        for (int i = 0; i < n; i++) {
            double t = i / 16000.0;
            double env = 0.5 + 0.5 * Math.sin(2 * Math.PI * 4.0 * t);
            double voice = 0;
            for (int k = 1; k <= 6; k++) voice += Math.sin(2 * Math.PI * 130.0 * k * t) / k;
            voice *= 5000 * env;
            double mus = 2500 * Math.sin(2 * Math.PI * 440.0 * t) + 1500 * Math.sin(2 * Math.PI * 660.0 * t + 1.0);
            double[] v = new double[ch];
            if (ch == 6) {
                v[0] = mus + 1500 * rnd(); v[1] = 0.7 * mus + 1500 * rnd(); v[2] = voice + 300 * rnd(); v[3] = 800 * rnd(); v[4] = 1200 * rnd(); v[5] = 1200 * rnd();
            } else {
                v[0] = 0.5 * voice + mus + 800 * rnd(); v[1] = 0.5 * voice - 0.8 * mus + 800 * rnd();
            }
            for (int c = 0; c < ch; c++) x[i * ch + c] = DialogReduce.clip(v[c]);
        }
        return x;
    }

    static void dump(String name, short[] y) { for (int i = 0; i < y.length; i += 37) System.out.println(name + " " + i + " " + y[i]); }
    static void dumpF(String name, float[] y) { for (int i = 0; i < y.length; i += 7) System.out.printf(Locale.ROOT, "%s %d %.6f%n", name, i, y[i]); }

    public static void main(String[] a) throws Exception {
        DialogReduce.Params P = new DialogReduce.Params();
        short[] x6 = signal(6, 12), x2 = signal(2, 12);
        dump("c51", DialogReduce.reduce(x6, 6, 0x3F, P));
        DialogReduce.Params q = new DialogReduce.Params(); q.centerLR = 0.25;
        dump("c51k", DialogReduce.reduce(x6, 6, 0x60F, q));
        for (int mode = 0; mode < 4; mode++) { DialogReduce.Params m = new DialogReduce.Params(); m.stereoMode = mode; dump("st" + mode, DialogReduce.reduce(x2, 2, 0x3, m)); }
        String[][] tr = {{"pt", "Portuguese 5.1", "0"}, {"por", "Commentary", "0"}, {"ru", "Lektor", "0"}, {"eng", "Audio Description", "0"}, {"ja", "", "0"}, {"pl", "", "0"}, {"fr", "Director cut", "0"}, {"xx", "", "0"}, {"de-DE", "Voice Over", "0"}, {"kor", "Dolby", "0"}};
        for (int i = 0; i < tr.length; i++) System.out.println("dub " + i + " " + (DubTrack.eligible(tr[i][0], tr[i][1], false, false, 6) ? 1 : 0) + (DubTrack.eligible(tr[i][0], tr[i][1], false, true, 6) ? 1 : 0) + (DubTrack.eligible(tr[i][0], tr[i][1], false, false, 2) ? 1 : 0) + (DubTrack.crossCheck(i * 0.3, i % 3) ? 1 : 0));
        for (int ch = 2; ch <= 8; ch++) { StringBuilder sb = new StringBuilder(); for (int bit : new int[]{0, 1, 2, 3, 4, 5, 9, 10}) sb.append(DialogReduce.indexOf(ch, 0x33, bit) + 2).append(DialogReduce.indexOf(ch, 0x3F, bit) + 2); System.out.println("idx " + ch + " " + sb); }
        // C mudo -> cai no centro de L/R
        short[] xs = x6.clone();
        for (int i = 0; i < xs.length / 6; i++) xs[i * 6 + 2] = 0;
        dump("c51mudo", DialogReduce.reduce(xs, 6, 0x3F, P));
        // ficheiro: reduz em fluxo e compara com a versão em memória
        File w = new File(a.length > 0 ? a[0] : "/tmp/pd6.wav"), o = new File(w.getPath() + ".mono.wav");
        writeWav(w, x6, 6, 0x3F);
        DialogReduce.reduceFile(w, o, P);
        byte[] ob = Files.readAllBytes(o.toPath());
        DialogReduce.Fmt f = DialogReduce.parse(ob, Math.min(ob.length, 4096), ob.length);
        short[] fr = new short[(int) (f.dataBytes / 2)];
        for (int i = 0; i < fr.length; i++) fr[i] = (short) ((ob[(int) f.dataOff + 2 * i] & 0xff) | (ob[(int) f.dataOff + 2 * i + 1] << 8));
        dump("file51", fr);
        File w2 = new File(w.getPath() + ".st.wav"), o2 = new File(w.getPath() + ".st.mono.wav");
        writeWav(w2, x2, 2, 0x3);
        DialogReduce.reduceFile(w2, o2, P);
        ob = Files.readAllBytes(o2.toPath());
        f = DialogReduce.parse(ob, Math.min(ob.length, 4096), ob.length);
        fr = new short[(int) (f.dataBytes / 2)];
        for (int i = 0; i < fr.length; i++) fr[i] = (short) ((ob[(int) f.dataOff + 2 * i] & 0xff) | (ob[(int) f.dataOff + 2 * i + 1] << 8));
        dump("filest", fr);
        // limpeza
        int n = 16000 * 12;
        short[] l = new short[n], r = new short[n], mono = new short[n];
        for (int i = 0; i < n; i++) { l[i] = x2[i * 2]; r[i] = x2[i * 2 + 1]; mono[i] = DialogReduce.clip(0.5 * (l[i] + r[i])); }
        float[] wc = DialogClean.centerWeight(l, r, n);
        float[] m = DialogClean.syllabic(mono, n);
        dumpF("wc", wc); dumpF("syl", m);
        float[] sil = new float[n / 160];
        st = 777;
        for (int i = 0; i < sil.length; i++) sil[i] = (float) (0.5 + 0.5 * Math.sin(i * 0.05) * 0.8 + 0.1 * rnd());
        dumpF("gate", DialogClean.gate(sil, wc, m));
        float[] cl = DialogClean.clean(sil, wc, m);
        dumpF("clean", cl);
        dumpF("ons", DialogClean.onsets(cl));
        Cue[] cues = {new Cue(1000, 3000, 20, true), new Cue(5230, 7000, 20, true), new Cue(9100, 9900, 5, false), new Cue(10000, 11500, 12, true)};
        dumpF("onsmask", DialogClean.onsetMask(cues, 1300));
    }

    static void writeWav(File f, short[] x, int ch, int mask) throws Exception {
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        java.io.DataOutputStream d = new java.io.DataOutputStream(b);
        long dl = x.length * 2L;
        boolean ext = ch > 2;
        int fmtLen = ext ? 40 : 16;
        d.writeBytes("RIFF"); le32(d, 4 + 8 + fmtLen + 8 + dl); d.writeBytes("WAVE"); d.writeBytes("fmt "); le32(d, fmtLen);
        le16(d, ext ? 0xFFFE : 1); le16(d, ch); le32(d, 16000); le32(d, 16000L * 2 * ch); le16(d, 2 * ch); le16(d, 16);
        if (ext) { le16(d, 22); le16(d, 16); le32(d, mask); le32(d, 1); le16(d, 0); le16(d, 0x10); d.write(new byte[]{(byte) 0x80, 0, 0, (byte) 0xAA, 0, 0x38, (byte) 0x9B, 0x71}); }
        d.writeBytes("data"); le32(d, dl);
        for (short s : x) le16(d, s & 0xffff);
        Files.write(f.toPath(), b.toByteArray());
    }
    static void le16(java.io.DataOutputStream d, int v) throws Exception { d.write(v & 0xff); d.write((v >> 8) & 0xff); }
    static void le32(java.io.DataOutputStream d, long v) throws Exception { for (int i = 0; i < 4; i++) d.write((int) ((v >> (8 * i)) & 0xff)); }
}
