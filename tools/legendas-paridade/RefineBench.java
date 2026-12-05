import io.github.gabrielxyz404.gabiflix.audiosync.*;
import java.nio.file.*;
import java.util.*;

/**
 * Bancada de PRECISÃO do alinhador (só JVM, áudio real de um filme): para cada caso (legenda certa / deslocada / 25 fps / 24 sobre 23,976 / de outro filme) e
 * cada posição, corre o laço do motor v2 (analyzeNear: 3 janelas perto + etapa 2) e imprime uma linha por caso:
 *   CASO nome pos_s verdade_ms aceita escala deslocamento erro_ms z janelas concordam motivo
 * erro_ms = deslocamento medido - verdade (a verdade de uma legenda deslocada de +S é -S; 25 fps: verdade = escala e deslocamento da transformação inversa, ver mkdrift).
 * Uso: RefineBench audio16k.wav certa.srt SUBS_DIR pesos.bin   (SUBS_DIR com certa.srt, sub3.srt (+3 s), sub25.srt (25 fps +4 s), sub24.srt (24/23,976 -14 s), wrong1.srt)
 * Variáveis: REFINE=0|1 (refinamento fino), MARGIN=0|1 (escolha de escala com margem), POS=lista de segundos.
 */
public class RefineBench {
    static short[] pcm;
    static Vad vad;
    static final Map<String, Window> memo = new HashMap<>();

    static Window win(long st, long ln) {
        return memo.computeIfAbsent(st + "/" + ln, k -> {
            int s0 = (int) Math.min(pcm.length, st * 16), n = (int) (ln * 16);
            short[] sl = Arrays.copyOfRange(pcm, s0, Math.min(pcm.length, s0 + n));
            return new Window(st, vad.speechProb(sl, sl.length, 16000));
        });
    }

    static short[] readWav(String f) throws Exception {
        byte[] b = Files.readAllBytes(Paths.get(f));
        int p = 12;
        while (p + 8 <= b.length) {
            long sz = (b[p + 4] & 0xffL) | (b[p + 5] & 0xffL) << 8 | (b[p + 6] & 0xffL) << 16 | (b[p + 7] & 0xffL) << 24;
            boolean data = b[p] == 'd' && b[p + 1] == 'a' && b[p + 2] == 't' && b[p + 3] == 'a';
            p += 8;
            if (data) { int n = (int) Math.min((b.length - p) / 2, sz / 2); short[] s = new short[n]; for (int i = 0; i < n; i++) s[i] = (short) ((b[p + 2 * i] & 0xff) | (b[p + 2 * i + 1] << 8)); return s; }
            p += (int) sz;
        }
        return new short[0];
    }

    static String f(double v) { return String.format(Locale.ROOT, "%.0f", v); }

    public static void main(String[] a) throws Exception {
        pcm = readWav(a[0]);
        long dur = pcm.length / 16L;
        vad = new JavaSileroVad(Files.readAllBytes(Paths.get(a[3])), 2, null);
        String dir = a[2], film = a.length > 4 ? a[4] : "f";
        AudioAligner.Params P = new AudioAligner.Params();
        for (String kv : System.getenv().getOrDefault("PARAMS", "").split(",")) {   // PARAMS="driftSafeResMs=250,minZ=7"
            if (kv.isEmpty()) continue;
            String[] q = kv.split("=");
            java.lang.reflect.Field fl = AudioAligner.Params.class.getField(q[0]);
            if (fl.getType() == boolean.class) fl.setBoolean(P, q[1].equals("1")); else if (fl.getType() == int.class) fl.setInt(P, Integer.parseInt(q[1])); else fl.setDouble(P, Double.parseDouble(q[1]));
        }
        String[] posS = System.getenv().getOrDefault("POS", "0,600,1500,2400,3300,4200").split(",");
        // nome, arquivo, g e o do mkdrift (tempo_legenda = g * tempo_certo + o; verdade: tempo_certo = (tempo_legenda - o) / g); NaN = legenda de outro filme
        Object[][] cases = {
            {"certa", "certa.srt", 1.0, 0.0}, {"mais3s", "mais3.srt", 1.0, 3000.0}, {"menos2s5", "menos25.srt", 1.0, -2500.0},
            {"fps25", "sub25.srt", 23.976 / 25.0, 4000.0}, {"fps24", "sub24.srt", 24.0 / 23.976, -10000.0}, {"fps24b", "sub24b.srt", 23.976 / 24.0, 5000.0},
            {"outro", "outro.srt", Double.NaN, 0.0}};
        for (Object[] c : cases) {
            Path fp = Paths.get(dir, (String) c[1]);
            if (!Files.exists(fp)) continue;
            Cue[] all = Cue.parseSrt(new String(Files.readAllBytes(fp), "UTF-8"));
            ArrayList<Cue> keep = new ArrayList<>();
            for (Cue q : all) if (q.endMs <= dur + 60_000) keep.add(q);
            Cue[] cues = keep.toArray(new Cue[0]);
            double g = (Double) c[2], o = (Double) c[3];
            for (String ps : posS) {
                long pos = Long.parseLong(ps.trim()) * 1000L;
                if (pos > dur - 300_000) continue;
                {   // hash coincidente (confirmação com UMA janela, como AudioSyncCore.runConfirm): a legenda só pode ser dada como certa se confirmOk
                    long[][] plan = AudioSyncSession.planNear(cues, dur, 3, 90000, pos, 300000);
                    AudioSyncSession cs = new AudioSyncSession(cues, dur, P);
                    cs.addWindow(win(plan[0][0], plan[0][1]));
                    Result cr = cs.solve();
                    System.out.printf(Locale.ROOT, "CONF %s %s %d confirma=%d aceita=%d inSync=%d ncc=%.2f desl=%s%n", film, c[0], pos / 1000, AudioAligner.confirmOk(cr, P) ? 1 : 0, cr.accepted ? 1 : 0, cr.inSync ? 1 : 0, cr.nccMean, f(cr.rawOffsetMs));
                }
                AudioSyncSession.NearStats st = new AudioSyncSession.NearStats();
                Window[][] used = new Window[1][];
                long t0 = System.nanoTime();
                Result r = AudioSyncSession.analyzeNear(cues, dur, 90000, pos, 300000, (s, l, i, t) -> win(s, l), P, () -> false, null, false, used, st);
                long ms = (System.nanoTime() - t0) / 1_000_000;
                if (r == null) { System.out.printf(Locale.ROOT, "CASO %s %s %d sem_resultado ms=%d%n", film, c[0], pos / 1000, ms); continue; }
                // erro: diferença (ms) entre o tempo que o modelo dá e o certo, medida em 4 pontos do filme (tempos da legenda); só tem sentido com aceita=1 e fora da banda morta
                double sc = r.accepted ? r.scale : 1.0, of = r.accepted ? r.offsetMs : 0.0, worst = 0, mid = 0;
                if (!Double.isNaN(g)) {
                    double[] ts = {300_000, dur * 0.35, dur * 0.65, dur - 300_000};
                    for (double t : ts) {
                        double truth = (t - o) / g;               // tempo certo da fala que a legenda marca em t... (legenda em t -> certo)
                        // a legenda tem a fala no tempo t; o motor leva t -> sc*t+of; o certo leva t -> (t - o)/g
                        double e = (sc * t + of) - truth;
                        if (Math.abs(e) > Math.abs(worst)) worst = e;
                        if (t == ts[1]) mid = e;
                    }
                }
                double loc = Double.NaN;
                if (!Double.isNaN(g) && used[0] != null && used[0].length > 0) {
                    double u = 0; int nn = Math.min(3, used[0].length);
                    for (int i = 0; i < nn; i++) u += used[0][i].startMs + used[0][i].p.length * 5.0;
                    u /= nn;
                    double t = (u - of) / sc;
                    loc = u - (t - o) / g;
                }
                StringBuilder w = new StringBuilder();
                if (r.wins != null) for (Result.Win x : r.wins) w.append(String.format(Locale.ROOT, "[%d:%.0f/%.1f]", x.startMs / 1000, x.delayMs, x.z));
                System.out.printf(Locale.ROOT, "CASO %s %s %d aceita=%d inSync=%d escala=%.5f desl=%s erro_pior=%s erro_meio=%s erro_local=%s raw=%s onset=%d/%s/%s aplicado=%s z=%.1f janelas=%d concordam=%d/%d motivo=%s jan=%s ms=%d%n",
                        film, c[0], pos / 1000, r.accepted ? 1 : 0, r.inSync ? 1 : 0, r.scale, f(r.offsetMs), f(worst), f(mid), f(loc), f(r.rawOffsetMs), r.onsetN, f(r.onsetMed), String.format(Locale.ROOT, "%.1f", r.onsetMad), f(r.onsetApplied), r.z, r.windows, r.winsAgree, r.winsValid,
                        r.reason.trim().replace(' ', '_'), w, ms);
            }
        }
    }
}
