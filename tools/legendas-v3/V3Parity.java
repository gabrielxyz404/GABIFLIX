package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.*;
import java.util.concurrent.*;

/**
 * Vetores de paridade do motor de legendas v3 (Java -> Swift). Os cenários 06 a 13 da bancada (V3Bench), 6 sementes, pelos DOIS fluxos (B = o de antes, A = NearFlow: troços,
 * outras legendas também quando suspeita, janela extra de confirmação) e o CaptureFill com capturas guionadas. O áudio das janelas vem do mesmo gerador pseudoaleatório
 * (java.util.Random: LCG de 48 bits e nextGaussian) que o Swift reproduz, na ordem em que o motor PEDE as janelas: por isso a linha confere também o PLANO de janelas
 * (planConfirm, piecesMore, janelas tardias, bisseção do corte), não só o resultado.
 * Uso: V3Parity [sementes=6] > expected-v3.txt     (uma linha "v3 ..." por corrida, uma linha "nota ..." com o texto do fluxo, e as linhas "fill ...")
 */
public class V3Parity {
    static final long DUR = V3Bench.DUR, LEN = V3Bench.LEN, NEAR_SPAN = V3Bench.NEAR_SPAN;

    static final class Out { String line, note; }

    static V3Bench.Scenario sc(String name, java.util.function.BiConsumer<Integer, V3Bench.Ctx> f) {
        return new V3Bench.Scenario() { public String name() { return name; } public void build(long seed, V3Bench.Ctx c) { f.accept((int) seed, c); } };
    }

    static LinkedHashMap<String, V3Bench.Scenario> scenarios() {
        LinkedHashMap<String, V3Bench.Scenario> m = new LinkedHashMap<>();
        m.put("06", sc("06", (s, c) -> c.active = V3Bench.cuts(c.truth, new long[]{(long) (DUR * 0.30)}, new long[]{-20_000})));
        m.put("07", sc("07", (s, c) -> c.active = V3Bench.cuts(c.truth, new long[]{(long) (DUR * 0.55)}, new long[]{-20_000})));
        m.put("08", sc("08", (s, c) -> c.active = V3Bench.cuts(c.truth, new long[]{(long) (DUR * 0.40)}, new long[]{14_000})));
        m.put("09", sc("09", (s, c) -> c.active = V3Bench.cuts(c.truth, new long[]{(long) (DUR * 0.30), (long) (DUR * 0.65)}, new long[]{-12_000, 9_000})));
        m.put("10", sc("10", (s, c) -> {
            c.active = V3Bench.make(c.truth, 1, 3000);
            final Cue[] t = c.truth;
            c.wf = (st, ln, i, r) -> i == 1 ? V3Bench.win(t, st, ln, r, 0.30, 0.35, 650) : V3Bench.win(t, st, ln, r, 0.12, 1, 0);
        }));
        m.put("11", sc("11", (s, c) -> {
            c.active = V3Bench.other(900 + s);
            V3Bench.Sub o1 = V3Bench.other(950 + s); o1.variant = PtVariant.BR; V3Bench.Sub o2 = V3Bench.make(c.truth, 1, 4000); o2.variant = PtVariant.BR; V3Bench.Sub o3 = V3Bench.make(c.truth, 1, -2500); o3.variant = PtVariant.PT;
            c.others.add(o1); c.others.add(o2); c.others.add(o3);
        }));
        m.put("12", sc("12", (s, c) -> {
            c.active = V3Bench.cuts(c.truth, new long[]{(long) (DUR * 0.30)}, new long[]{-20_000}); c.active.variant = PtVariant.PT;
            V3Bench.Sub o1 = V3Bench.other(970 + s); V3Bench.Sub o2 = V3Bench.make(c.truth, 1, 2500); o2.variant = PtVariant.BR;
            c.others.add(o1); c.others.add(o2);
        }));
        m.put("13", sc("13", (s, c) -> {
            c.active = V3Bench.other(980 + s); c.others.add(V3Bench.other(981 + s)); c.others.add(V3Bench.other(982 + s));
        }));
        return m;
    }

    static String starts(List<Window> ws) {
        StringBuilder sb = new StringBuilder();
        for (Window w : ws) sb.append(sb.length() == 0 ? "" : ",").append(w.startMs / 10);
        return sb.toString();
    }

    static String dec(Decision d, String cls, double good) {
        StringBuilder offs = new StringBuilder();
        if (d.pieces != null) for (Segment s : d.pieces) offs.append(offs.length() == 0 ? "" : ",").append(s.fromSubMs).append('/').append(Math.round(s.offsetMs));
        return String.format(Locale.ROOT, "dk=%d sus=%d err=%d scale=%.6f off=%d tgt=%d pcs=%d[%s] cls=%s good=%.3f", d.kind, d.suspect ? 1 : 0, Math.round(d.estErrMs), d.scale, Math.round(d.offsetMs), d.targetDelay,
                d.pieces == null ? 0 : d.pieces.length, offs, cls, good);
    }

    static String stats(AudioSyncSession.NearStats n) {
        return String.format(Locale.ROOT, "ns=%d/%d/%d/%d/%d/%d/%d/%d", n.planned, n.failed, n.solves, n.cutRounds, n.tail, n.tailContradicts ? 1 : 0, n.stage1Accepted ? 1 : 0, n.stoppedEarly ? 1 : 0);
    }

    static Out runBefore(String key, int seed, V3Bench.Ctx c) throws Exception {
        AudioAligner.Params P = new AudioAligner.Params();
        P.nearCutRounds = 0; P.suspectErrMs = 1e12; P.bigShiftMs = 1e12; P.trim = false; P.tailCheck = false;
        ArrayList<Window> heard = new ArrayList<>();
        Random r = new Random(seed);
        AudioSyncSession.NearStats ns = new AudioSyncSession.NearStats();
        Result res = AudioSyncSession.analyzeNear(c.active.cues, DUR, LEN, 60_000, 300_000, (st, ln, i, tot) -> { Window w = c.wf.at(st, ln, i, r); if (w != null) heard.add(w); return w; }, P, () -> false, null, false, null, ns);
        Out o = new Out();
        if (res == null) { o.line = "v3 " + key + " seed=" + seed + " flow=B erro"; o.note = "nota " + key + " seed=" + seed + " flow=B"; return o; }
        Decision d = Decision.of(res, 60_000, 0, P);
        int used = -2;
        V3Bench.Sub usedSub = c.active;
        int tried = 0;
        if (d.kind == Decision.REFUSED && !c.others.isEmpty()) {
            ArrayList<CandidateScan.Row> rows = new ArrayList<>();
            for (int k = 0; k < c.others.size(); k++) rows.add(CandidateScan.score(new CandidateScan.Cand(k, c.others.get(k).cues, c.others.get(k).variant, k), heard.toArray(new Window[0]), DUR, 60_000, 0, P));
            tried = rows.size();
            CandidateScan.Row b = CandidateScan.best(rows);
            if (b != null) { used = b.cand.id; d = b.decision; usedSub = c.others.get(used); }
        }
        V3Bench.Run run = new V3Bench.Run();
        V3Bench.finish(run, usedSub, d);
        o.line = String.format(Locale.ROOT, "v3 %s seed=%d flow=B alt=%d wins=%d tried=%d %s %s w=%s", key, seed, used, heard.size(), tried, stats(ns), dec(d, run.cls, run.fracGood), starts(heard));
        o.note = "nota " + key + " seed=" + seed + " flow=B | " + d.note;
        return o;
    }

    static Out runAfter(String key, int seed, V3Bench.Ctx c) throws Exception {
        AudioAligner.Params P = new AudioAligner.Params();
        ArrayList<Window> heard = new ArrayList<>();
        Random r = new Random(seed);
        AudioSyncSession.NearStats ns = new AudioSyncSession.NearStats();
        Result res = AudioSyncSession.analyzeNear(c.active.cues, DUR, LEN, 60_000, 300_000, (st, ln, i, tot) -> { Window w = c.wf.at(st, ln, i, r); if (w != null) heard.add(w); return w; }, P, () -> false, null, false, null, ns);
        Out o = new Out();
        if (res == null) { o.line = "v3 " + key + " seed=" + seed + " flow=A erro"; o.note = "nota " + key + " seed=" + seed + " flow=A"; return o; }
        ArrayList<CandidateScan.Cand> oc = new ArrayList<>();
        for (int k = 0; k < c.others.size(); k++) oc.add(new CandidateScan.Cand(k, c.others.get(k).cues, c.others.get(k).variant, k));
        int nNear = heard.size();
        NearFlow.Out f = NearFlow.finish(c.active.cues, res, DUR, 60_000, 0, P, heard.toArray(new Window[0]), oc, LEN, V3Bench.NEAR_SPAN, (st, ln) -> { Window w = c.wf.at(st, ln, 99, r); if (w != null) heard.add(w); return w; }, null);
        V3Bench.Run run = new V3Bench.Run();
        V3Bench.finish(run, f.altId >= 0 ? c.others.get(f.altId) : c.active, f.dec);
        o.line = String.format(Locale.ROOT, "v3 %s seed=%d flow=A alt=%d wins=%d near=%d dem=%d conf=%d cw=%d tried=%d/%d adk=%d %s %s w=%s", key, seed, f.altId, heard.size(), nNear, f.demoted ? 1 : 0, f.confirmed ? 1 : 0, f.confirmWins, f.tried, f.triedOf,
                f.activeDec.kind, stats(ns), dec(f.dec, run.cls, run.fracGood), starts(heard));
        o.note = "nota " + key + " seed=" + seed + " flow=A | " + f.note.replaceAll("em \\d+ ms", "em X ms") + " | " + f.dec.note;   // o tempo gasto nas outras legendas muda de corrida para corrida
        return o;
    }

    // ------------------------------------------------------------------ CaptureFill com capturas guionadas
    /** uma resposta da captura: segundos de PCM, motivo, falhou?, tempo de parede, bytes */
    static final class Step { final long pcmMs; final String end; final boolean failed; final double wall; final long bytes;
        Step(long pcmMs, String end, boolean failed, double wall, long bytes) { this.pcmMs = pcmMs; this.end = end; this.failed = failed; this.wall = wall; this.bytes = bytes; } }

    static Step S(long pcmMs, String end) { return new Step(pcmMs, end, false, 3.0, pcmMs * 32); }
    static Step F(String end, double wall) { return new Step(0, end, true, wall, -1); }
    static final Step NULL = null;

    static String fill(String name, long start, long len, double minFrac, int maxParts, int stopAfter, Step... steps) throws Exception {
        final int[] call = {0};
        final StringBuilder calls = new StringBuilder();
        CaptureFill.Fill f = CaptureFill.fill(start, len, (s, l, cfg) -> {
            int k = call[0]++;
            calls.append(calls.length() == 0 ? "" : ",").append(s).append('+').append(l).append('@').append(cfg);
            if (k >= steps.length || steps[k] == null) return null;
            Step st = steps[k];
            CaptureFill.Part p = new CaptureFill.Part();
            p.pcm = new short[(int) (16 * st.pcmMs)];
            for (int j = 0; j < p.pcm.length; j++) p.pcm[j] = (short) ((s / 10 + j) % 20011);
            p.end = st.end; p.wallS = st.wall; p.bytes = st.bytes; p.failed = st.failed;
            return p;
        }, minFrac, maxParts, () -> stopAfter >= 0 && call[0] >= stopAfter);
        long sum = 0;
        if (f.pcm != null) for (int j = 0; j < f.pcm.length; j++) sum = (sum + (long) (j + 1) * f.pcm[j]) % 1_000_000_007L;
        return String.format(Locale.ROOT, "fill %s pcm=%d sum=%d complete=%d parts=%d alt=%d fail=[%s] trail=[%s] calls=%s", name, f.pcm == null ? -1 : f.pcm.length, sum, f.complete ? 1 : 0, f.parts, f.usedAlt ? 1 : 0, f.fail, f.trail, calls);
    }

    static void fills(StringBuilder out) throws Exception {
        out.append(fill("inteira", 100_000, 90_000, 0.4, 3, -1, S(90_000, "fim"))).append('\n');
        out.append(fill("resto", 100_000, 90_000, 0.4, 3, -1, S(10_000, "erro do libVLC"), S(80_000, "fim"))).append('\n');
        out.append(fill("tres_partes", 100_000, 90_000, 0.4, 3, -1, S(10_000, "erro do libVLC"), S(30_000, "parou"), S(50_000, "fim"))).append('\n');
        out.append(fill("prazo", 100_000, 90_000, 0.4, 3, -1, S(60_000, "tempo esgotado"))).append('\n');
        out.append(fill("prazo_curto", 100_000, 90_000, 0.4, 3, -1, S(20_000, "tempo esgotado"))).append('\n');
        out.append(fill("falha_rapida_depois_ok", 100_000, 90_000, 0.4, 3, -1, F("erro do libVLC", 2.0), S(90_000, "fim"))).append('\n');
        out.append(fill("falha_lenta", 100_000, 90_000, 0.4, 3, -1, F("erro do libVLC", 25.0), S(90_000, "fim"))).append('\n');
        out.append(fill("rede", 100_000, 90_000, 0.4, 3, -1, F("sem dados do servidor", 5.0), S(90_000, "fim"))).append('\n');
        out.append(fill("alternativa", 100_000, 90_000, 0.4, 2, -1, S(5_000, "erro do libVLC"), S(4_000, "erro do libVLC"), S(90_000, "fim"))).append('\n');
        out.append(fill("alternativa_falha", 100_000, 90_000, 0.4, 2, -1, S(5_000, "erro do libVLC"), S(4_000, "erro do libVLC"), F("erro do libVLC", 1.0))).append('\n');
        out.append(fill("alternativa_sem_resposta", 100_000, 90_000, 0.4, 2, -1, S(5_000, "erro do libVLC"), S(4_000, "erro do libVLC"), NULL)).append('\n');
        out.append(fill("sem_resposta", 100_000, 90_000, 0.4, 3, -1, NULL)).append('\n');
        out.append(fill("cancelado", 100_000, 90_000, 0.4, 3, 1, S(10_000, "erro do libVLC"), S(80_000, "fim"))).append('\n');
        out.append(fill("abaixo_do_minimo", 100_000, 90_000, 0.9, 3, -1, S(30_000, "erro do libVLC"), S(30_000, "erro do libVLC"), S(20_000, "erro do libVLC"), S(20_000, "erro do libVLC"))).append('\n');
        out.append(fill("sobra", 100_000, 90_000, 0.4, 3, -1, S(95_000, "fim"))).append('\n');
        out.append(fill("quase", 100_000, 90_000, 0.4, 3, -1, S(88_000, "fim"))).append('\n');
        out.append(fill("curta_vinte", 100_000, 20_000, 0.4, 3, -1, S(8_000, "erro do libVLC"), S(11_500, "fim"))).append('\n');
    }

    public static void main(String[] a) throws Exception {
        int seeds = a.length > 0 ? Integer.parseInt(a[0]) : 6;
        ExecutorService ex = Executors.newFixedThreadPool(Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors())));
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, V3Bench.Scenario> e : scenarios().entrySet()) {
            ArrayList<Future<Out[]>> fs = new ArrayList<>();
            for (int s = 1; s <= seeds; s++) {
                final int seed = s;
                fs.add(ex.submit(() -> {
                    V3Bench.Ctx c = new V3Bench.Ctx();
                    c.truth = V3Bench.gen(seed);
                    V3Bench.TRUTH.set(new V3Bench.Sub() {{ cues = c.truth; }});
                    c.wf = V3Bench.normal(c.truth);
                    e.getValue().build(seed, c);
                    if (c.wf == null) c.wf = V3Bench.normal(c.truth);
                    return new Out[]{runBefore(e.getKey(), seed, c), runAfter(e.getKey(), seed, c)};
                }));
            }
            for (Future<Out[]> f : fs) for (Out o : f.get()) { sb.append(o.line).append('\n').append(o.note).append('\n'); }
        }
        ex.shutdown();
        fills(sb);
        // UTF-8 explícito: o texto do motor leva acentos e o ficheiro esperado tem de sair igual em qualquer máquina
        java.io.PrintStream out = new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out), false, "UTF-8");
        out.print(sb);
        out.flush();
    }
}
