package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.*;
import java.util.concurrent.*;

/**
 * Vetores de paridade do motor de legendas v3 (Java -> Swift). Os cenários 06 a 13 da bancada (V3Bench), 6 sementes, pelos DOIS fluxos (B = o de antes, A = NearFlow: troços,
 * outras legendas também quando suspeita, janela extra de confirmação) e o CaptureFill com capturas guionadas. O áudio das janelas vem do mesmo gerador pseudoaleatório
 * (java.util.Random: LCG de 48 bits e nextGaussian) que o Swift reproduz, na ordem em que o motor PEDE as janelas: por isso a linha confere também o PLANO de janelas
 * (planConfirm, piecesMore, janelas tardias, bisseção do corte), não só o resultado.
 * v4 (passo 2): depois das linhas do v3 (que não mudam: sem "early" nem posição o motor é o do v3), as linhas "v4 ..." (T1/T2: o resultado que saiu cedo e a decisão final; A3: a
 * posição de quem vê), as linhas "fill ..." do ficheiro de aviso (B2) e as linhas "notice ..." (SourceNotice) para o Swift reproduzir.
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

    /** os cenários do fluxo v4: os do v3 com decisão por T1/T2 (01, 02, 06-10) e os de A3 (15-17, com a posição de quem vê) */
    static LinkedHashMap<String, V3Bench.Scenario> scenarios4() {
        LinkedHashMap<String, V3Bench.Scenario> m = new LinkedHashMap<>();
        final double d = DUR;
        m.put("01", sc("01", (s, c) -> c.active = V3Bench.make(c.truth, 1, 0)));
        m.put("02", sc("02", (s, c) -> c.active = V3Bench.make(c.truth, 1, (s % 2 == 0 ? 1 : -1) * 3000)));
        LinkedHashMap<String, V3Bench.Scenario> base = scenarios();
        for (String k : new String[]{"06", "07", "08", "09", "10"}) m.put(k, base.get(k));
        m.put("15", sc("15", (s, c) -> { c.active = V3Bench.cuts(c.truth, new long[]{(long) (d * 0.30), (long) (d * 0.65)}, new long[]{-12_000, 9_000}); c.pos = (long) (d * 0.55) / 10 * 10; c.aheadOnly = true; }));
        m.put("16", sc("16", (s, c) -> { c.active = V3Bench.cuts(c.truth, new long[]{(long) (d * 0.06), (long) (d * 0.62)}, new long[]{-20_000, 14_000}); c.pos = (long) (d * 0.55) / 10 * 10; c.aheadOnly = true; }));
        m.put("17", sc("17", (s, c) -> { c.active = V3Bench.cuts(c.truth, new long[]{(long) (d * 0.06)}, new long[]{-20_000}); c.pos = (long) (d * 0.55) / 10 * 10; c.aheadOnly = true; }));
        m.put("18", sc("18", (s, c) -> { c.active = V3Bench.cuts(c.truth, new long[]{(long) (d * 0.15), (long) (d * 0.70)}, new long[]{-22_000, 16_000}); c.pos = (long) (d * 0.62) / 10 * 10; c.aheadOnly = true; }));
        // passo 3: R1 (banda), N1 (correção grande: janela na 2.ª metade), F1 (inútil continuar); os mesmos da bancada (19 a 22)
        m.put("19", sc("19", (s, c) -> {
            c.active = V3Bench.make(c.truth, 1, 3000);
            final Cue[] t = c.truth;
            c.wf = (st, ln, i, r) -> V3Bench.win(t, st, ln, r, 0.12, 1, i % 2 == 1 ? 450 : 0);
        }));
        m.put("20", sc("20", (s, c) -> c.active = V3Bench.cuts(c.truth, new long[]{0, (long) (d * 0.40)}, new long[]{-26_000, 9_000})));
        m.put("21", sc("21", (s, c) -> { c.active = V3Bench.make(c.truth, 1, 26000); c.pos = (long) (d * 0.55) / 10 * 10; c.aheadOnly = true; }));
        m.put("22", sc("22", (s, c) -> c.active = V3Bench.cuts(c.truth, new long[]{(long) (d * 0.10), (long) (d * 0.30), (long) (d * 0.50), (long) (d * 0.70)}, new long[]{-9_000, 7_000, -8_000, 12_000})));
        m.put("23", sc("23", (s, c) -> {
            c.active = V3Bench.make(c.truth, 25.0 / 24.0, 500);
            final Cue[] t = c.truth;
            c.wf = (st, ln, i, r) -> i % 2 == 1 ? V3Bench.win(t, st, ln, r, 0.30, 0.35, 0) : V3Bench.win(t, st, ln, r, 0.12, 1, 0);
        }));
        m.put("24", sc("24", (s, c) -> {
            c.active = V3Bench.make(c.truth, 25 / 23.976, 500);
            final Cue[] t = c.truth;
            c.wf = (st, ln, i, r) -> i % 2 == 1 ? V3Bench.win(t, st, ln, r, 0.30, 0.35, 0) : V3Bench.win(t, st, ln, r, 0.12, 1, 0);
        }));
        return m;
    }

    static Out runV4(String key, int seed, V3Bench.Ctx c) throws Exception {
        AudioAligner.Params P = new AudioAligner.Params();
        P.posMs = c.pos;
        ArrayList<Window> heard = new ArrayList<>();
        Random r = new Random(seed);
        AudioSyncSession.NearStats ns = new AudioSyncSession.NearStats();
        final Decision[] ed = new Decision[1];
        final int[] ew = {-1};
        final boolean[] two = {false};
        Result res = AudioSyncSession.analyzeNear(c.active.cues, DUR, LEN, c.pos, 300_000, (st, ln, i, tot) -> { Window w = c.wf.at(st, ln, i, r); if (w != null) heard.add(w); return w; }, P, () -> false, null, false,
                (er, n, tw) -> { Decision d = Decision.early(er, c.pos, 0, P, tw); if (d != null) { ed[0] = d; ew[0] = heard.size(); two[0] = tw; } }, null, ns);
        Out o = new Out();
        if (res == null) { o.line = "v4 " + key + " seed=" + seed + " erro"; o.note = "nota v4 " + key + " seed=" + seed; return o; }
        ArrayList<CandidateScan.Cand> oc = new ArrayList<>();
        for (int k = 0; k < c.others.size(); k++) oc.add(new CandidateScan.Cand(k, c.others.get(k).cues, c.others.get(k).variant, k));
        int nNear = heard.size();
        NearFlow.Out f = NearFlow.finish(c.active.cues, res, DUR, c.pos, 0, P, heard.toArray(new Window[0]), oc, LEN, V3Bench.NEAR_SPAN, (st, ln) -> { Window w = c.wf.at(st, ln, 99, r); if (w != null) heard.add(w); return w; }, null);
        long from = c.aheadOnly ? c.pos : 0;
        V3Bench.Run run = new V3Bench.Run();
        V3Bench.finish(run, f.altId >= 0 ? c.others.get(f.altId) : c.active, f.dec, from);
        String early = "-";
        if (ed[0] != null) {
            V3Bench.Run e = new V3Bench.Run();
            V3Bench.finish(e, c.active, ed[0], from);
            boolean same = f.altId < 0 && Decision.same(ed[0], f.dec);
            early = String.format(Locale.ROOT, "%d/%d/ek=%d/etgt=%d/rev=%d/ecls=%s", ew[0], two[0] ? 1 : 0, ed[0].kind, ed[0].targetDelay, same ? 0 : 1, e.cls);
        }
        o.line = String.format(Locale.ROOT, "v4 %s seed=%d pos=%d alt=%d wins=%d near=%d early=%s dem=%d conf=%d cw=%d tried=%d/%d bd=%d %s p3=%d/%d/%d/%d %s w=%s", key, seed, c.pos / 10, f.altId, heard.size(), nNear, early, f.demoted ? 1 : 0, f.confirmed ? 1 : 0,
                f.confirmWins, f.tried, f.triedOf, res.behindDropped, stats(ns), ns.futile ? 1 : 0, ns.futileWins, ns.farFailed, res.bandAccepted ? res.bandWins : 0, dec(f.dec, run.cls, run.fracGood), starts(heard));
        o.note = "nota v4 " + key + " seed=" + seed + " | " + f.note.replaceAll("em \\d+ ms", "em X ms") + " | " + f.dec.note;
        return o;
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
        P.nearCutRounds = 0; P.suspectErrMs = 1e12; P.bigShiftMs = 1e12; P.trim = false; P.tailCheck = false; V3Bench.p3off(P);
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
        AudioAligner.Params P = V3Bench.p3off(new AudioAligner.Params());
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
    static Step SB(long pcmMs, String end, long bytes) { return new Step(pcmMs, end, false, 3.0, bytes); }
    static Step F(String end, double wall) { return new Step(0, end, true, wall, -1); }
    static final Step NULL = null;

    static String fill(String name, long start, long len, double minFrac, int maxParts, int stopAfter, Step... steps) throws Exception { return fillX(name, start, len, minFrac, maxParts, stopAfter, 0, steps); }

    /** v4/B2: com a duração esperada do título (0 = não se sabe) */
    static String fillX(String name, long start, long len, double minFrac, int maxParts, int stopAfter, long expectedMs, Step... steps) throws Exception {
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
        }, minFrac, maxParts, () -> stopAfter >= 0 && call[0] >= stopAfter, expectedMs);
        long sum = 0;
        if (f.pcm != null) for (int j = 0; j < f.pcm.length; j++) sum = (sum + (long) (j + 1) * f.pcm[j]) % 1_000_000_007L;
        return String.format(Locale.ROOT, "fill %s pcm=%d sum=%d complete=%d parts=%d alt=%d fail=[%s] trail=[%s] calls=%s", name, f.pcm == null ? -1 : f.pcm.length, sum, f.complete ? 1 : 0, f.parts, f.usedAlt ? 1 : 0, f.fail, f.trail, calls)
                + (expectedMs > 0 ? String.format(Locale.ROOT, " notice=%d noticeMs=%d", f.notice ? 1 : 0, f.noticeMs) : "");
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

    /** v4/B2: o ficheiro de aviso (SourceNotice) nas capturas guionadas e as três regras sobre uma grelha de casos */
    static void v4fills(StringBuilder out) throws Exception {
        final long T90 = 5_400_000L, MIN = 60_000L;
        out.append(fillX("aviso_10s", 100_000, 90_000, 0.4, 3, -1, T90, SB(10_000, "fim", 450_000))).append('\n');
        out.append(fillX("aviso_sem_duracao", 100_000, 90_000, 0.4, 3, -1, 0, SB(10_000, "fim", 450_000), S(80_000, "fim"))).append('\n');
        out.append(fillX("aviso_bytes_grandes", 100_000, 90_000, 0.4, 3, -1, T90, SB(10_000, "fim", 50L << 20), S(80_000, "fim"))).append('\n');
        out.append(fillX("aviso_bytes_desconhecidos", 100_000, 90_000, 0.4, 3, -1, T90, SB(10_000, "fim", -1), S(80_000, "fim"))).append('\n');
        out.append(fillX("aviso_erro_do_libvlc", 100_000, 90_000, 0.4, 3, -1, T90, SB(10_000, "erro do libVLC", 450_000), S(80_000, "fim"))).append('\n');
        out.append(fillX("aviso_titulo_curto", 100_000, 90_000, 0.4, 3, -1, 10 * MIN, SB(10_000, "fim", 450_000), S(80_000, "fim"))).append('\n');
        out.append(fillX("aviso_depois_de_parte", 100_000, 90_000, 0.4, 3, -1, T90, S(10_000, "erro do libVLC"), SB(3_000, "fim", 96_000))).append('\n');
        out.append(fillX("aviso_parte_grande", 100_000, 90_000, 0.4, 3, -1, T90, S(60_000, "erro do libVLC"), SB(3_000, "fim", 96_000), S(30_000, "fim"))).append('\n');
        out.append(fillX("aviso_metade", 100_000, 90_000, 0.4, 3, -1, T90, SB(44_000, "fim", 450_000), S(46_000, "fim"))).append('\n');
        out.append(fillX("aviso_prazo", 100_000, 90_000, 0.4, 3, -1, T90, SB(10_000, "tempo esgotado", 450_000))).append('\n');
        // as regras puras: duração real, tamanho e captura, sobre uma grelha
        long[] reals = {0, 8_000, 10_000, 60_000, 180_000, 181_000, 540_000};
        long[] exps = {0, 600_000, 900_000, 1_200_000, 1_800_000, 5_400_000, 7_200_000};
        for (long real : reals) for (long exp : exps) out.append(String.format(Locale.ROOT, "notice dur real=%d exp=%d -> %d%n", real, exp, SourceNotice.byDuration(real, exp) ? 1 : 0));
        long[] sizes = {0, 400_000, 6_000_000, 12_582_911, 12_582_912, 80_000_000};
        for (long sz : sizes) for (long exp : exps) out.append(String.format(Locale.ROOT, "notice size bytes=%d exp=%d -> %d%n", sz, exp, SourceNotice.bySize(sz, exp) ? 1 : 0));
        String[] ends = {"fim", "tempo esgotado", "erro do libVLC"};
        long[] gots = {0, 3_000, 10_000, 44_999, 45_000, 180_000};
        long[] bys = {-1, 450_000, 8_388_607, 8_388_608};
        for (String e : ends) for (long g : gots) for (long b : bys) out.append(String.format(Locale.ROOT, "notice cap end=%s got=%d bytes=%d -> %d%n", e, g, b, SourceNotice.byCapture(e, g, 90_000, b, 5_400_000) ? 1 : 0));
        // v4 passo 3 / E1: o erro de cálculo do hash por ficheiro curto
        String[] herr = {"início do arquivo curto (450000 bytes)", "início do arquivo curto (65535 bytes)", "início do arquivo curto (65536 bytes)", "início do arquivo curto (0 bytes)", "início do arquivo curto (abc bytes)",
                "início do arquivo curto (", "tempo esgotado", "", null};
        for (String e : herr) for (long exp : exps) out.append(String.format(Locale.ROOT, "notice hash err=%s exp=%d -> %d%n", e, exp, SourceNotice.byHashError(e, exp) ? 1 : 0));
        // v4 passo 3 / X1: a política do caminho
        for (int emb = 0; emb < 2; emb++) for (int ch = 0; ch < 2; ch++) for (int n = 0; n < 3; n++)
            out.append(String.format(Locale.ROOT, "policy emb=%d chosen=%d aligned=%d -> %d%n", emb, ch, n, PathPolicy.skipFarWindows(emb == 1, ch == 1, n) ? 1 : 0));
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
        fills(sb);
        // v4: depois das linhas do v3 (que não mudaram), os cenários com o resultado cedo (T1/T2) e a posição (A3), e o ficheiro de aviso (B2)
        ArrayList<Future<Out>> f4 = new ArrayList<>();
        for (Map.Entry<String, V3Bench.Scenario> e : scenarios4().entrySet()) {
            for (int s = 1; s <= seeds; s++) {
                final int seed = s;
                f4.add(ex.submit(() -> {
                    V3Bench.Ctx c = new V3Bench.Ctx();
                    c.truth = V3Bench.gen(seed);
                    V3Bench.TRUTH.set(new V3Bench.Sub() {{ cues = c.truth; }});
                    c.wf = V3Bench.normal(c.truth);
                    e.getValue().build(seed, c);
                    if (c.wf == null) c.wf = V3Bench.normal(c.truth);
                    return runV4(e.getKey(), seed, c);
                }));
            }
        }
        for (Future<Out> f : f4) { Out o = f.get(); sb.append(o.line).append('\n').append(o.note).append('\n'); }
        ex.shutdown();
        v4fills(sb);
        // UTF-8 explícito: o texto do motor leva acentos e o ficheiro esperado tem de sair igual em qualquer máquina
        java.io.PrintStream out = new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out), false, "UTF-8");
        out.print(sb);
        out.flush();
    }
}
