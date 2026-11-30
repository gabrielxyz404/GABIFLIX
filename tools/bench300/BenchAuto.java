import io.github.gabrielxyz404.gabiflix.audiosync.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Bancada do motor automático: o MESMO laço do app (analyze + Decision.of, o código do app) e, quando a legenda ativa é recusada, "ouvir uma vez, testar todas"
 * (CandidateScan sobre as janelas já ouvidas) e a segunda tentativa (planFresh + janelas novas somadas às em cache).
 * Reutiliza o leitor de WAV, o VAD e o cache de janelas do Bench300 (compilados juntos). Mesmo formato de saída (jsonl) para o aggregate.
 *
 * Uso: BenchAuto MODO audio16k.wav silero.bin certa.srt variantes.tsv saida.jsonl TITULO [timeout_s]
 *   MODO: "novo" (legenda ativa + alternativas + segunda tentativa + por partes) | "antigo" (só a ativa, sem por partes: o que o app fazia antes)
 *   variantes.tsv: nome TAB familia TAB tipo TAB g TAB o_ms TAB arquivo ("-" = a certa) [TAB especificacao]
 *     tipo C = ja certa, S = deslocada/deformada/cortada (deve achar), X = outro titulo (deve recusar), M = cenario de varias candidatas (a ativa e a 1a)
 *     especificacao de S: cut:T_ms:delta_ms  (a legenda perde delta ms aos T ms: falas depois de T+delta andam -delta; as de [T, T+delta) somem)
 *     especificacao de M: lista de candidatas separadas por ';' cada uma  tipo,g,o,arquivo(ou -)  ex.: X,1,0,/tmp/outro1.srt;S,1,3000,-;C,1,0,-
 */
public class BenchAuto {
    static Cue[] cutSub(Cue[] base, long T, long delta) {
        ArrayList<Cue> o = new ArrayList<>();
        for (Cue c : base) {
            if (c.startMs < T) o.add(c);
            else if (c.startMs >= T + delta) o.add(new Cue(c.startMs - delta, c.endMs - delta, c.chars, c.speech));
        }
        return o.toArray(new Cue[0]);
    }

    /** a legenda candidata de uma especificacao tipo,g,o,arquivo: cues + "tempo da legenda -> tempo certo" (null para tipo X) */
    static final class CandSpec { String type; double g, o; Cue[] cues; }

    static String js(String s) { return Bench300.js(s); }
    static String num(double d) { return Bench300.num(d); }

    static Window src(long st, long ln) { return Bench300.window(st, ln); }

    public static void main(String[] a) throws Exception {
        final boolean novo = a[0].startsWith("novo");
        final boolean second = a[0].equals("novo2");   // novo2 = tambem tenta uma segunda vez (janelas novas somadas as ouvidas) quando ha uma so legenda e ela foi recusada
        String title = a[6];
        long timeoutS = a.length > 7 ? Long.parseLong(a[7]) : 300;
        Bench300.pcm = Bench300.readWav(a[1]);
        long dur = Bench300.pcm.length / 16L;
        Cue[] ref0 = Cue.parseSrt(new String(Files.readAllBytes(Paths.get(a[3])), StandardCharsets.UTF_8));
        ArrayList<Cue> keep = new ArrayList<>();
        for (Cue c : ref0) if (c.endMs <= dur - 2000) keep.add(c);
        final Cue[] certa = keep.toArray(new Cue[0]);
        Bench300.vad = new JavaSileroVad(Files.readAllBytes(Paths.get(a[2])), Integer.parseInt(System.getenv().getOrDefault("VAD_THREADS", "2")), null);
        List<String> lines = Files.readAllLines(Paths.get(a[4]), StandardCharsets.UTF_8);
        final AudioAligner.Params P = new AudioAligner.Params();
        try (PrintWriter pw = new PrintWriter(new OutputStreamWriter(new FileOutputStream(a[5], true), StandardCharsets.UTF_8))) {
            pw.println("{\"rec\":\"meta\",\"title\":" + js(title) + ",\"engine\":" + js(a[0]) + ",\"dur_s\":" + dur / 1000 + ",\"cues_ref\":" + certa.length + "}");
            for (String ln : lines) {
                if (ln.trim().isEmpty()) continue;
                final String[] f = ln.split("\t", -1);
                final String name = f[0], fam = f[1], type = f[2];
                final double g = Double.parseDouble(f[3]), o = Double.parseDouble(f[4]);
                final String spec = f.length > 6 ? f[6] : "";
                final StringBuilder diag = new StringBuilder();
                final double[] outScale = {1.0}, outOff = {0};
                final int[] attempt = {1};
                final Cue[][] chosenCues = {null};
                final CandSpec[] chosenSpec = {null};
                final Decision[] dec = {null};
                final Result[] res = {null};
                final long[] tms = {0};
                long t0 = System.nanoTime();
                try {
                    if (type.equals("M")) {
                        runMulti(novo, spec, certa, dur, P, diag, dec, res, chosenSpec, attempt, f[5]);
                    } else {
                        Cue[] base = f[5].equals("-") ? certa : Cue.parseSrt(new String(Files.readAllBytes(Paths.get(f[5])), StandardCharsets.UTF_8));
                        Cue[] cues = Bench300.transform(base, g, o);
                        if (spec.startsWith("cut:")) { String[] q = spec.split(":"); cues = cutSub(cues, Long.parseLong(q[1]), Long.parseLong(q[2])); }
                        if (Bench300.countSpeech(cues) < Bench300.MIN_SPEECH_CUES || dur < Bench300.MIN_DURATION_MS) { diag.append("GUARDA"); }
                        else {
                            Window[][] used = new Window[1][];
                            Result r = AudioSyncSession.analyze(cues, dur, 6, 90000, (st, l, i, tot) -> src(st, l), P, true, 3, used);
                            res[0] = r;
                            dec[0] = Decision.of(r, 0, 0, P);
                            if (!novo && dec[0].pieces != null) { dec[0] = new Decision(); dec[0].kind = Decision.REFUSED; dec[0].note = "por partes: o app de antes nao aplica"; }
                            if (second && dec[0].kind == Decision.REFUSED && used[0] != null) {
                                long[] have = new long[used[0].length];
                                for (int i = 0; i < have.length; i++) have[i] = used[0][i].startMs;
                                long[][] plan = AudioSyncSession.planFresh(cues, dur, 3, 90000, have);
                                ArrayList<Window> ws = new ArrayList<>(Arrays.asList(used[0]));
                                for (long[] p : plan) ws.add(src(p[0], p[1]));
                                Result r2 = AudioSyncSession.solveCached(cues, ws.toArray(new Window[0]), dur, P, 3);
                                if (r2 != null) {
                                    Decision d2 = Decision.of(r2, 0, 0, P);
                                    Decision.quiet(d2, dur, P);
                                    diag.append("2a tentativa com ").append(ws.size()).append(" janelas: ").append(d2.note).append("; ");
                                    if (d2.kind != Decision.REFUSED) { res[0] = r2; dec[0] = d2; attempt[0] = 2; }
                                }
                            }
                        }
                    }
                } catch (Throwable t) {
                    StringWriter sw = new StringWriter();
                    t.printStackTrace(new PrintWriter(sw));
                    pw.println("{\"rec\":\"var\",\"title\":" + js(title) + ",\"engine\":" + js(a[0]) + ",\"var\":" + js(name) + ",\"fam\":" + js(fam) + ",\"type\":" + js(type) + ",\"kind\":\"ERROR\",\"exc\":" + js(t + " @ " + sw.toString().split("\n")[1].trim()) + "}");
                    pw.flush();
                    continue;
                }
                long ms = (System.nanoTime() - t0) / 1_000_000;
                Decision d = dec[0];
                Result r = res[0];
                if (d == null) {
                    pw.println("{\"rec\":\"var\",\"title\":" + js(title) + ",\"engine\":" + js(a[0]) + ",\"var\":" + js(name) + ",\"fam\":" + js(fam) + ",\"type\":" + js(type) + ",\"kind\":\"SKIPPED\",\"acc\":0,\"cls\":\"pulado\",\"reason\":" + js(diag.toString()) + "}");
                    pw.flush();
                    continue;
                }
                String kind = d.kind == Decision.FIX ? "FIX" : d.kind == Decision.OK ? "OK" : "REFUSED";
                boolean acc = !kind.equals("REFUSED");
                // ---- erro contra o tempo verdadeiro
                double eMax = -1, eP95 = -1, bad = -1;
                String cls;
                if (type.equals("M")) {
                    CandSpec cs = chosenSpec[0];
                    if (!acc) cls = "recusou";
                    else if (cs == null || cs.type.equals("X")) cls = "FALSO";
                    else {
                        double[] e = err(certa, dur, cs, d, 0);
                        eMax = e[0]; eP95 = e[1];
                        cls = eP95 <= 400 && eMax <= 800 ? "certo" : "ERRADO";
                        if (cs.type.equals("C") && kind.equals("FIX")) cls = "MEXIDA";
                    }
                } else {
                    boolean cut = spec.startsWith("cut:");
                    long T = 0, delta = 0;
                    if (cut) { String[] q = spec.split(":"); T = Long.parseLong(q[1]); delta = Long.parseLong(q[2]); }
                    if (!type.equals("X")) {
                        ArrayList<Double> errs = new ArrayList<>();
                        for (Cue c : certa) {
                            long truth = c.startMs;
                            if (truth < 60_000 || truth > dur - 60_000) continue;
                            if (cut && truth >= T && truth < T + delta) continue;   // a fala nao existe na legenda cortada
                            double sp = g * (cut && truth >= T + delta ? truth - delta : truth) + o;
                            double got = acc ? applied(d, sp) : sp;
                            errs.add(Math.abs(got - truth));
                        }
                        Collections.sort(errs);
                        if (!errs.isEmpty()) { eMax = errs.get(errs.size() - 1); eP95 = errs.get((int) (errs.size() * 0.95)); int nb = 0; for (double e : errs) if (e > 800) nb++; bad = nb / (double) errs.size(); }
                    }
                    if (type.equals("C")) cls = kind.equals("FIX") ? "MEXIDA" : "intacta";
                    else if (type.equals("X")) cls = acc ? (kind.equals("FIX") ? "FALSO" : "FALSO-ok") : "recusou";
                    else if (cut) cls = !acc ? "recusou" : (bad <= 0.03 ? "certo" : "ERRADO");
                    else cls = !acc ? "recusou" : (eP95 <= 400 && eMax <= 800 ? "certo" : "ERRADO");
                }
                StringBuilder j = new StringBuilder();
                j.append("{\"rec\":\"var\",\"title\":").append(js(title)).append(",\"engine\":").append(js(a[0])).append(",\"var\":").append(js(name)).append(",\"fam\":").append(js(fam)).append(",\"type\":").append(js(type))
                        .append(",\"g\":").append(num(g)).append(",\"o\":").append(num(o)).append(",\"kind\":").append(js(kind)).append(",\"acc\":").append(acc ? 1 : 0).append(",\"cls\":").append(js(cls))
                        .append(",\"pieces\":").append(d.pieces == null ? 0 : d.pieces.length).append(",\"attempt\":").append(attempt[0])
                        .append(",\"z\":").append(num(r == null ? 0 : r.z)).append(",\"win\":").append(r == null ? 0 : r.windows).append(",\"target\":").append(d.targetDelay).append(",\"scale\":").append(num(d.scale))
                        .append(",\"eMax\":").append(num(eMax)).append(",\"eP95\":").append(num(eP95)).append(",\"badFrac\":").append(num(bad)).append(",\"ms\":").append(ms)
                        .append(",\"reason\":").append(js(r == null || r.reason == null ? "" : r.reason.trim())).append(",\"diag\":").append(js((diag.toString() + " " + d.note).trim())).append("}");
                pw.println(j);
                pw.flush();
            }
            pw.println("{\"rec\":\"end\",\"title\":" + js(title) + ",\"engine\":" + js(a[0]) + "}");
        }
        ((AutoCloseable) Bench300.vad).close();
    }

    /** o tempo aplicado a uma fala da legenda (tempo da legenda sp) pela decisao */
    static double applied(Decision d, double sp) {
        if (d.kind == Decision.OK) return sp;
        if (d.pieces != null) return Decision.retime(d.pieces, Math.round(sp));
        return d.scale * sp + d.offsetMs;
    }

    static double[] err(Cue[] certa, long dur, CandSpec cs, Decision d, int unused) {
        ArrayList<Double> errs = new ArrayList<>();
        for (Cue c : certa) {
            long truth = c.startMs;
            if (truth < 60_000 || truth > dur - 60_000) continue;
            double sp = cs.g * truth + cs.o;
            errs.add(Math.abs(applied(d, sp) - truth));
        }
        Collections.sort(errs);
        if (errs.isEmpty()) return new double[]{-1, -1};
        return new double[]{errs.get(errs.size() - 1), errs.get((int) (errs.size() * 0.95))};
    }

    /** varias candidatas PT (a primeira e a ativa): antigo = so a ativa; novo = ativa, depois as outras sobre as janelas ja ouvidas, depois a segunda tentativa */
    static void runMulti(boolean novo, String spec, Cue[] certa, long dur, AudioAligner.Params P, StringBuilder diag, Decision[] dec, Result[] res, CandSpec[] chosen, int[] attempt, String unused) throws Exception {
        String[] parts = spec.split(";");
        CandSpec[] cs = new CandSpec[parts.length];
        for (int i = 0; i < parts.length; i++) {
            String[] q = parts[i].split(",", 4);
            CandSpec c = new CandSpec();
            c.type = q[0]; c.g = Double.parseDouble(q[1]); c.o = Double.parseDouble(q[2]);
            Cue[] base = q[3].equals("-") ? certa : Cue.parseSrt(new String(Files.readAllBytes(Paths.get(q[3])), StandardCharsets.UTF_8));
            c.cues = Bench300.transform(base, c.g, c.o);
            cs[i] = c;
        }
        Window[][] used = new Window[1][];
        Result r0 = AudioSyncSession.analyze(cs[0].cues, dur, 6, 90000, (st, l, i, tot) -> src(st, l), P, true, 3, used);
        Decision d0 = Decision.of(r0, 0, 0, P);
        if (!novo && d0.pieces != null) { d0 = new Decision(); d0.kind = Decision.REFUSED; }
        res[0] = r0; dec[0] = d0; chosen[0] = cs[0];
        if (d0.kind != Decision.REFUSED || !novo) return;
        // outras legendas sobre as janelas ja ouvidas
        ArrayList<CandidateScan.Row> rows = new ArrayList<>();
        ArrayList<CandidateScan.Cand> all = new ArrayList<>();
        for (int i = 0; i < cs.length; i++) all.add(new CandidateScan.Cand(i, cs[i].cues, i % 2 == 0 ? PtVariant.PT : PtVariant.BR, i));
        long t0 = System.nanoTime();
        for (int i = 1; i < cs.length; i++) rows.add(CandidateScan.score(all.get(i), used[0], dur, 0, 0, P));
        diag.append("scan ").append(cs.length - 1).append(" cand em ").append((System.nanoTime() - t0) / 1_000_000).append(" ms; ");
        CandidateScan.Row b = CandidateScan.best(rows);
        if (b == null) {
            // segunda tentativa: janelas novas somadas as em cache, testa de novo TODAS (a ativa incluida)
            attempt[0] = 2;
            ArrayList<Cue> merged = new ArrayList<>();
            for (CandSpec c : cs) merged.addAll(Arrays.asList(c.cues));
            long[] have = new long[used[0].length];
            for (int i = 0; i < have.length; i++) have[i] = used[0][i].startMs;
            long[][] plan = AudioSyncSession.planFresh(merged.toArray(new Cue[0]), dur, 3, 90000, have);
            ArrayList<Window> ws = new ArrayList<>(Arrays.asList(used[0]));
            for (long[] p : plan) ws.add(src(p[0], p[1]));
            rows.clear();
            Window[] wa = ws.toArray(new Window[0]);
            for (int i = 0; i < cs.length; i++) rows.add(CandidateScan.score(all.get(i), wa, dur, 0, 0, P));
            b = CandidateScan.best(rows);
            diag.append("2a tentativa com ").append(wa.length).append(" janelas; ");
        }
        if (b != null) { dec[0] = b.decision; res[0] = b.result; chosen[0] = cs[b.cand.id]; }
    }
}
