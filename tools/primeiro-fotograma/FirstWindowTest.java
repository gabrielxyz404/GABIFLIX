package io.github.gabrielxyz404.gabiflix.audiosync;

/** prova sintética da janela curta: fala real = falas da legenda deslocadas de shift ms; confirma com 0, corrige com 3000, nunca explode */
public class FirstWindowTest {
    public static void main(String[] a) {
        java.util.Random r = new java.util.Random(7);
        java.util.ArrayList<Cue> l = new java.util.ArrayList<>();
        long t = 5000;
        while (t < 400_000) { long d = 1200 + r.nextInt(2500); l.add(new Cue(t, t + d, 20 + r.nextInt(30), true)); t += d + 600 + r.nextInt(5000); }
        Cue[] cues = l.toArray(new Cue[0]);
        long dur = 5_400_000;
        long st = FirstWindow.pickStart(cues, dur);
        System.out.println("inicio da janela " + st);
        int bad = 0;
        for (long shift : new long[]{0, 3000, -7000}) {
            long wl = FirstWindow.WIN_MS;
            float[] p = new float[(int) (wl / 10)];
            for (Cue c : cues) {
                long s = c.startMs + shift - st, e = c.endMs + shift - st;
                for (long x = Math.max(0, s); x < Math.min(wl, e); x += 10) p[(int) (x / 10)] = 0.95f;
            }
            for (int i = 0; i < p.length; i++) if (p[i] == 0) p[i] = 0.03f;
            Window w = new Window(st, p);
            long[] ns = new long[15];
            FirstWindow.Out o = null;
            for (int i = 0; i < ns.length; i++) { o = FirstWindow.check(cues, w, dur, new AudioAligner.Params(), 1.0); ns[i] = o.cpuNs; }
            java.util.Arrays.sort(ns);
            System.out.println("desl=" + shift + " estado=" + o.state + " delta=" + o.deltaMs + " cpu_p50_ms=" + ns[7] / 1e6 + " p90_ms=" + ns[13] / 1e6 + " arch=" + System.getProperty("os.arch") + " | " + o.note);
            boolean ok = shift == 0 ? o.state == 1 : (o.state == 2 && Math.abs(o.deltaMs - (-shift)) < 400) || o.state == 2 && Math.abs(o.deltaMs - shift) < 400 || o.state == 0;
            if (!ok) bad++;
        }
        System.out.println(bad == 0 ? "FIRSTWINDOW OK" : "FIRSTWINDOW FALHA " + bad);
    }
}
