package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.*;
import java.util.concurrent.*;

/**
 * Bancada sintética do motor de legendas v3 (antes/depois). Filmes de 90 min com falas aleatórias; o "VAD" é a máscara verdadeira das falas (com a antecedência típica
 * de 250 ms da legenda sobre a fala) mais ruído; janelas fracas (pouca fala, ruído alto, desvio local) onde o cenário o pede. Cada cenário corre com várias sementes pelo
 * fluxo ANTES (o da main: analyzeNear sem troços, decisão, outras legendas só se recusada) e DEPOIS (NearFlow: troços, outras legendas também quando suspeita, confirmação).
 * Saída: uma linha por cenário com acertou / recusou / estragou (aplicou e ficou a mais de 500 ms em > 5% das falas), antes e depois.
 * v4 (passo 2): terceira coluna "V4" = o fluxo do v3 com T1 (resultado da etapa 1 logo que a decisão está tomada, janela tardia como auditoria), T2 ("já certa" com 2 janelas) e
 * A3 (troços atrás da posição sem prova), e as colunas de tempo: quantas janelas se ouviram até ao resultado FINAL ser visível (v3 = todas; v4 = as de quando a decisão saiu, se a
 * auditoria a confirmou). "cedo" = resultados que saíram antes do fim, "rev" = os que a auditoria reviu, "mau" = correções (FIX) que saíram cedo, estavam erradas e foram desfeitas/refeitas
 * depois (uma "já certa" revista não mexe em nada no ecrã: não conta).
 * Os cenários 15+ têm a posição de quem vê ao longo do filme (pos) e só contam as falas à frente dela (aheadOnly).
 * Uso: V3Bench [sementes=6] [filtro]
 */
public class V3Bench {
    static final long DUR = 5_400_000L, LEN = 90_000L, NEAR_SPAN = 3 * 300_000L + 90_000L;
    static final double LEAD = 250;

    /** uma legenda: as falas (tempo da legenda), a que fala da verdade cada uma corresponde (índice na verdade, -1 = nenhuma) */
    static class Sub {
        Cue[] cues; int[] truthIdx; int variant = PtVariant.UNKNOWN; String name = "";
    }

    static Cue[] gen(long seed) {
        Random r = new Random(seed);
        ArrayList<Cue> out = new ArrayList<>();
        long t = 30_000;
        while (t < DUR - 60_000) {
            if (r.nextDouble() < 0.02) t += 60_000 + r.nextInt(120_000);
            long d = 1200 + r.nextInt(3000);
            out.add(new Cue(t, t + d, (int) (d / 70), true));
            t += d + 300 + (long) (-Math.log(1 - r.nextDouble()) * 3500);
        }
        return out.toArray(new Cue[0]);
    }

    /** a legenda da verdade deslocada/escalada: tempoDaLegenda = (tempoVideo - off) / k, ou seja tempoVideo = k * legenda + off */
    static Sub make(Cue[] truth, double k, double off) {
        Sub s = new Sub();
        s.cues = new Cue[truth.length]; s.truthIdx = new int[truth.length];
        for (int i = 0; i < truth.length; i++) {
            Cue c = truth[i];
            s.cues[i] = new Cue(Math.round((c.startMs - off) / k), Math.round((c.endMs - off) / k), c.chars, c.speech);
            s.truthIdx[i] = i;
        }
        return s;
    }

    /** a legenda de OUTRO corte: remove (len < 0 -> corta len ms) ou insere (len > 0 -> deixa um vão) em cada ponto (tempo do vídeo); as falas depois do ponto andam len */
    static Sub cuts(Cue[] truth, long[] at, long[] shift) {
        Sub s = new Sub();
        ArrayList<Cue> cs = new ArrayList<>();
        ArrayList<Integer> ix = new ArrayList<>();
        for (int i = 0; i < truth.length; i++) {
            Cue c = truth[i];
            long sh = 0;
            boolean dropped = false;
            for (int k = 0; k < at.length; k++) {
                if (c.startMs >= at[k]) sh += shift[k];
                if (shift[k] < 0 && c.startMs >= at[k] && c.startMs < at[k] - shift[k]) dropped = true;   // as falas do trecho removido não existem nesta versão
            }
            if (dropped) continue;
            cs.add(new Cue(c.startMs - sh, c.endMs - sh, c.chars, c.speech));
            ix.add(i);
        }
        s.cues = cs.toArray(new Cue[0]);
        s.truthIdx = new int[ix.size()];
        for (int i = 0; i < s.truthIdx.length; i++) s.truthIdx[i] = ix.get(i);
        return s;
    }

    static Sub other(long seed) { Sub s = make(gen(seed), 1, 0); Arrays.fill(s.truthIdx, -1); return s; }

    /** o áudio de uma janela. weak: pouca fala, ruído alto, desvio local de devMs */
    static Window win(Cue[] truth, long st, long len, Random r, double noise, double keep, double devMs) {
        float[] p = new float[(int) (len / 10)];
        for (Cue c : truth) {
            if (keep < 1 && r.nextDouble() > keep) continue;
            long a = Math.round(c.startMs + LEAD + devMs), b = Math.round(c.speechEnd(true) + LEAD + devMs);
            for (long x = Math.max(a, st); x < Math.min(b, st + len); x += 10) p[(int) ((x - st) / 10)] = 0.9f;
        }
        for (int i = 0; i < p.length; i++) p[i] = Math.max(0, Math.min(1, p[i] + (float) (r.nextGaussian() * noise)));
        return new Window(st, p);
    }

    interface WinFn { Window at(long st, long ln, int idx, Random r); }

    static final class Run {
        boolean applied; int kind; String how = ""; int used = -2; boolean demoted; int wins;
        double fracGood;
        String cls;
        Decision dec;
        /** v4: janelas ouvidas até a decisão final ser visível; o resultado cedo (-1 = não houve), se a auditoria o reviu e a classe do estado cedo */
        int decWins; int earlyWins = -1, earlyKind = -1; boolean revised; String earlyCls = "";
    }

    /** o fluxo ANTES (main): analyzeNear sem troços; recusada -> outras legendas pelo critério antigo (melhor aceite, mesmo suspeita); nada de confirmação */
    static Run before(Sub act, List<Sub> others, WinFn wf, long seed, AudioAligner.Params base, long pos, long from) throws Exception {
        AudioAligner.Params P = clone(base);
        P.nearCutRounds = 0; P.suspectErrMs = 1e12; P.bigShiftMs = 1e12; P.trim = false; P.tailCheck = false; p3off(P);
        ArrayList<Window> heard = new ArrayList<>();
        Random r = new Random(seed);
        Result res = AudioSyncSession.analyzeNear(act.cues, DUR, LEN, pos, 300_000, (st, ln, i, tot) -> { Window w = wf.at(st, ln, i, r); if (w != null) heard.add(w); return w; }, P, () -> false, null, false, null, new AudioSyncSession.NearStats());
        Run o = new Run();
        if (res == null) { o.cls = "erro"; return o; }
        Decision d = Decision.of(res, pos, 0, P);
        o.wins = heard.size();
        o.kind = d.kind;
        if (d.kind == Decision.REFUSED && !others.isEmpty()) {
            ArrayList<CandidateScan.Row> rows = new ArrayList<>();
            for (int k = 0; k < others.size(); k++) rows.add(CandidateScan.score(new CandidateScan.Cand(k, others.get(k).cues, others.get(k).variant, k), heard.toArray(new Window[0]), DUR, pos, 0, P));
            CandidateScan.Row b = CandidateScan.best(rows);
            if (b != null) { o.used = b.cand.id; d = b.decision; o.kind = d.kind; }
        }
        o.demoted = false;
        o.decWins = o.wins;
        return finish(o, o.used >= 0 ? others.get(o.used) : act, d, from);
    }

    static Run after(Sub act, List<Sub> others, WinFn wf, long seed, AudioAligner.Params P, long pos, long from) throws Exception {
        p3off(P);
        ArrayList<Window> heard = new ArrayList<>();
        Random r = new Random(seed);
        Result res = AudioSyncSession.analyzeNear(act.cues, DUR, LEN, pos, 300_000, (st, ln, i, tot) -> { Window w = wf.at(st, ln, i, r); if (w != null) heard.add(w); return w; }, P, () -> false, null, false, null, new AudioSyncSession.NearStats());
        Run o = new Run();
        if (res == null) { o.cls = "erro"; return o; }
        ArrayList<CandidateScan.Cand> oc = new ArrayList<>();
        for (int k = 0; k < others.size(); k++) oc.add(new CandidateScan.Cand(k, others.get(k).cues, others.get(k).variant, k));
        NearFlow.Out f = NearFlow.finish(act.cues, res, DUR, pos, 0, P, heard.toArray(new Window[0]), oc, LEN, NEAR_SPAN, (st, ln) -> { Window w = wf.at(st, ln, 99, r); if (w != null) heard.add(w); return w; }, null);
        o.wins = heard.size();
        o.decWins = o.wins;
        o.used = f.altId;
        o.demoted = f.demoted;
        o.kind = f.dec.kind;
        o.dec = f.dec;
        o.how = f.note + " | " + f.dec.note;
        return finish(o, f.altId >= 0 ? others.get(f.altId) : act, f.dec, from);
    }

    /** o fluxo v4 (este ramo): o v3 + T1/T2 (resultado cedo, a auditoria corre a seguir) + A3 (troços atrás da posição). O resultado FINAL é o do v3 (a auditoria é o resto do fluxo do v3) */
    static Run afterV4(Sub act, List<Sub> others, WinFn wf, long seed, AudioAligner.Params P, long pos, long from) throws Exception {
        P.posMs = pos;
        ArrayList<Window> heard = new ArrayList<>();
        Random r = new Random(seed);
        final Decision[] ed = new Decision[1];
        final int[] ew = {-1};
        Result res = AudioSyncSession.analyzeNear(act.cues, DUR, LEN, pos, 300_000, (st, ln, i, tot) -> { Window w = wf.at(st, ln, i, r); if (w != null) heard.add(w); return w; }, P, () -> false, null, false,
                (er, n, two) -> { Decision d = Decision.early(er, pos, 0, P, two); if (d != null) { ed[0] = d; ew[0] = heard.size(); } }, null, new AudioSyncSession.NearStats());
        Run o = new Run();
        if (res == null) { o.cls = "erro"; return o; }
        ArrayList<CandidateScan.Cand> oc = new ArrayList<>();
        for (int k = 0; k < others.size(); k++) oc.add(new CandidateScan.Cand(k, others.get(k).cues, others.get(k).variant, k));
        NearFlow.Out f = NearFlow.finish(act.cues, res, DUR, pos, 0, P, heard.toArray(new Window[0]), oc, LEN, NEAR_SPAN, (st, ln) -> { Window w = wf.at(st, ln, 99, r); if (w != null) heard.add(w); return w; }, null);
        o.wins = heard.size();
        o.used = f.altId;
        o.demoted = f.demoted;
        o.kind = f.dec.kind;
        o.how = f.note + " | " + f.dec.note;
        o.decWins = o.wins;
        o.earlyWins = ew[0];
        if (ed[0] != null) {
            boolean same = f.altId < 0 && Decision.same(ed[0], f.dec);
            o.revised = !same;
            if (same) o.decWins = ew[0];
            Run e = new Run();
            finish(e, act, ed[0], from);
            o.earlyCls = e.cls;
            o.earlyKind = ed[0].kind;
        }
        return finish(o, f.altId >= 0 ? others.get(f.altId) : act, f.dec, from);
    }

    /** classifica contra a verdade */
    static Run finish(Run o, Sub used, Decision d) { return finish(o, used, d, 0); }

    /** @param from só contam as falas (da verdade) a partir daqui (ms): quem já viu o resto do filme não precisa dele certo */
    static Run finish(Run o, Sub used, Decision d, long from) {
        if (d.kind == Decision.REFUSED) { o.cls = "recusou"; return o; }
        int good = 0, n = 0;
        for (int i = 0; i < used.cues.length; i++) {
            if (used.truthIdx[i] < 0) { n++; continue; }   // legenda de outro filme: nenhuma fala corresponde
            long want = TRUTH.get().cues[used.truthIdx[i]].startMs;
            if (want < from) continue;
            long got = d.kind == Decision.OK ? used.cues[i].startMs : d.pieces != null ? Decision.retime(d.pieces, used.cues[i].startMs) : Math.round(d.scale * used.cues[i].startMs + d.offsetMs);
            if (d.kind == Decision.FIX && d.pieces == null && d.scale == 1.0 && false) got = used.cues[i].startMs + d.targetDelay;
            n++;
            if (Math.abs(got - want) <= 500) good++;
        }
        o.fracGood = n == 0 ? 0 : good / (double) n;
        o.applied = true;
        o.cls = o.fracGood >= 0.95 ? "acertou" : d.kind == Decision.OK ? "nao_vi" : "estragou";
        return o;
    }

    static final ThreadLocal<Sub> TRUTH = new ThreadLocal<>();

    static AudioAligner.Params clone(AudioAligner.Params p) { return new AudioAligner.Params(); }

    /** os cenários da bancada (V5Bench reusa-os); extra = também os 23 a 26 */
    static LinkedHashMap<String, Scenario> scenarios(boolean extra) {
        final double[] FPS = {25 / 23.976, 23.976 / 25, 25.0 / 24, 24.0 / 25, 24 / 23.976, 23.976 / 24};
        final String[] FN = {"25->23,976", "23,976->25", "25->24", "24->25", "24->23,976", "23,976->24"};
        LinkedHashMap<String, Scenario> sc = new LinkedHashMap<>();
        reg(sc, "01 certa (controlo)", (s, c) -> { c.active = make(c.truth, 1, 0); c.control = true; });
        reg(sc, "02 deslocada +-3 s", (s, c) -> c.active = make(c.truth, 1, (s % 2 == 0 ? 1 : -1) * 3000));
        reg(sc, "03 deslocamento grande +-26 s", (s, c) -> c.active = make(c.truth, 1, (s % 2 == 0 ? 1 : -1) * 26000));
        for (int k = 0; k < FPS.length; k++) {
            final int kk = k;
            reg(sc, "04." + (k + 1) + " fps " + FN[k] + " +1,8 s", (s, c) -> c.active = make(c.truth, FPS[kk], 1800 * (s % 2 == 0 ? 1 : -1)));
        }
        reg(sc, "05 corte 20 s aos 6%", (s, c) -> c.active = cuts(c.truth, new long[]{(long) (DUR * 0.06)}, new long[]{-20_000}));
        reg(sc, "06 corte 20 s aos 30%", (s, c) -> c.active = cuts(c.truth, new long[]{(long) (DUR * 0.30)}, new long[]{-20_000}));
        reg(sc, "07 corte 20 s aos 55% (depois das janelas de perto)", (s, c) -> c.active = cuts(c.truth, new long[]{(long) (DUR * 0.55)}, new long[]{-20_000}));
        reg(sc, "08 vão 14 s aos 40%", (s, c) -> c.active = cuts(c.truth, new long[]{(long) (DUR * 0.40)}, new long[]{14_000}));
        reg(sc, "09 dois cortes (-12 s aos 30%, +9 s aos 65%)", (s, c) -> c.active = cuts(c.truth, new long[]{(long) (DUR * 0.30), (long) (DUR * 0.65)}, new long[]{-12_000, 9_000}));
        reg(sc, "10 janela fraca com desvio, deslocamento 3 s (suspeita)", (s, c) -> {
            c.active = make(c.truth, 1, 3000);
            final Cue[] t = c.truth;
            c.wf = (st, ln, i, r) -> i == 1 ? win(t, st, ln, r, 0.30, 0.35, 650) : win(t, st, ln, r, 0.12, 1, 0);
        });
        reg(sc, "11 ativa de outro filme + PT-PT certa nas outras", (s, c) -> {
            c.active = other(900 + s);
            Sub o1 = other(950 + s); o1.variant = PtVariant.BR; Sub o2 = make(c.truth, 1, 4000); o2.variant = PtVariant.BR; Sub o3 = make(c.truth, 1, -2500); o3.variant = PtVariant.PT;
            c.others.add(o1); c.others.add(o2); c.others.add(o3);
        });
        reg(sc, "12 ativa de outro corte (-20 s aos 30%) + outras: certa PT-BR", (s, c) -> {
            c.active = cuts(c.truth, new long[]{(long) (DUR * 0.30)}, new long[]{-20_000}); c.active.variant = PtVariant.PT;
            Sub o1 = other(970 + s); Sub o2 = make(c.truth, 1, 2500); o2.variant = PtVariant.BR;
            c.others.add(o1); c.others.add(o2);
        });
        reg(sc, "13 ativa de outro filme, nenhuma outra serve (nunca aceitar)", (s, c) -> {
            c.active = other(980 + s); c.others.add(other(981 + s)); c.others.add(other(982 + s));
        });
        reg(sc, "14 ativa de 25 fps (+3 s), outras: certa", (s, c) -> {
            c.active = make(c.truth, FPS[0], 3000); Sub o2 = make(c.truth, 1, 0); o2.variant = PtVariant.PT; c.others.add(o2);
        });
        reg(sc, "15 dois cortes (-12 s aos 30%, +9 s aos 65%), a ver desde os 55%", (s, c) -> {
            c.active = cuts(c.truth, new long[]{(long) (DUR * 0.30), (long) (DUR * 0.65)}, new long[]{-12_000, 9_000}); c.pos = (long) (DUR * 0.55) / 10 * 10; c.aheadOnly = true;
        });
        reg(sc, "16 cortes (-20 s aos 6%, +14 s aos 62%), a ver desde os 55%", (s, c) -> {
            c.active = cuts(c.truth, new long[]{(long) (DUR * 0.06), (long) (DUR * 0.62)}, new long[]{-20_000, 14_000}); c.pos = (long) (DUR * 0.55) / 10 * 10; c.aheadOnly = true;
        });
        reg(sc, "17 corte -20 s aos 6% e a ver desde os 55% (um só corte, já passado)", (s, c) -> {
            c.active = cuts(c.truth, new long[]{(long) (DUR * 0.06)}, new long[]{-20_000}); c.pos = (long) (DUR * 0.55) / 10 * 10; c.aheadOnly = true;
        });
        reg(sc, "18 cortes (-22 s aos 15%, +16 s aos 70%), a ver desde os 62% (trecho de trás sem prova)", (s, c) -> {
            c.active = cuts(c.truth, new long[]{(long) (DUR * 0.15), (long) (DUR * 0.70)}, new long[]{-22_000, 16_000}); c.pos = (long) (DUR * 0.62) / 10 * 10; c.aheadOnly = true;
        });
        // passo 3
        reg(sc, "19 janelas discordam 450 ms, deslocamento 3 s (R1: banda)", (s, c) -> {
            c.active = make(c.truth, 1, 3000);
            final Cue[] t = c.truth;
            c.wf = (st, ln, i, r) -> win(t, st, ln, r, 0.12, 1, i % 2 == 1 ? 450 : 0);
        });
        reg(sc, "20 deslocamento 26 s e corte +9 s aos 40% (N1: janela tardia contradiz)", (s, c) -> {
            c.active = cuts(c.truth, new long[]{0, (long) (DUR * 0.40)}, new long[]{-26_000, 9_000});
        });
        reg(sc, "21 deslocamento 26 s, a ver desde os 55% (N1: janela na 2.a metade)", (s, c) -> {
            c.active = make(c.truth, 1, 26000); c.pos = (long) (DUR * 0.55) / 10 * 10; c.aheadOnly = true;
        });
        reg(sc, "22 ativa de outra versao (atrasos todos diferentes), nenhuma outra (F1)", (s, c) -> {
            c.active = cuts(c.truth, new long[]{(long) (DUR * 0.10), (long) (DUR * 0.30), (long) (DUR * 0.50), (long) (DUR * 0.70)}, new long[]{-9_000, 7_000, -8_000, 12_000});
        });
        // v5 (razoes vizinhas): cenarios 23 a 26 so correm com filtro (V3Bench 6 23) ou -Dv3.extra=1, para a bancada por omissao ficar byte a byte igual a da main
        if (extra) {
        reg(sc, "23 fps 25->24 +0,5 s, janelas intercaladas fracas (razoes vizinhas)", (s, c) -> {
            c.active = make(c.truth, 25.0 / 24.0, 500);
            final Cue[] t = c.truth;
            c.wf = (st, ln, i, r) -> i % 2 == 1 ? win(t, st, ln, r, 0.30, 0.35, 0) : win(t, st, ln, r, 0.12, 1, 0);
        });
        reg(sc, "24 fps 25->23,976 +0,5 s, janelas intercaladas fracas (razoes vizinhas)", (s, c) -> {
            c.active = make(c.truth, 25 / 23.976, 500);
            final Cue[] t = c.truth;
            c.wf = (st, ln, i, r) -> i % 2 == 1 ? win(t, st, ln, r, 0.30, 0.35, 0) : win(t, st, ln, r, 0.12, 1, 0);
        });
        // as duas únicas janelas boas (a 1.ª e a 4.ª) e as outras muito fracas (ruído alto, pouca fala): o caso do relatório do Rocky IV (só 2 janelas confiáveis)
        reg(sc, "25 fps 25->23,976 +0,5 s, so 2 janelas boas (as outras muito fracas)", (s, c) -> {
            c.active = make(c.truth, 25 / 23.976, 500);
            final Cue[] t = c.truth;
            c.wf = (st, ln, i, r) -> i == 0 || i == 3 ? win(t, st, ln, r, 0.12, 1, 0) : win(t, st, ln, r, 0.35, 0.30, 0);
        });
        reg(sc, "26 fps 25->24 +0,5 s, so 2 janelas boas (as outras muito fracas)", (s, c) -> {
            c.active = make(c.truth, 25.0 / 24.0, 500);
            final Cue[] t = c.truth;
            c.wf = (st, ln, i, r) -> i == 0 || i == 3 ? win(t, st, ln, r, 0.12, 1, 0) : win(t, st, ln, r, 0.35, 0.30, 0);
        });
        }
        return sc;
    }

    /** v4 passo 3: os interruptores novos desligados = o comportamento do v3 (origin/main antes do passo 3), para as colunas ANTES e DEPOIS (v3) continuarem a ser o que eram */
    static AudioAligner.Params p3off(AudioAligner.Params P) {
        P.band = false; P.futileStop = false; P.farConfirm = false; P.farFailMax = 0; P.altMinWins = 0;
        return P;
    }

    interface Scenario { String name(); void build(long seed, Ctx c); }
    static final class Ctx { Sub active; List<Sub> others = new ArrayList<>(); WinFn wf; Cue[] truth; boolean control; long pos = 60_000; boolean aheadOnly; }

    static WinFn normal(Cue[] truth) { return (st, ln, i, r) -> win(truth, st, ln, r, 0.12, 1, 0); }

    public static void main(String[] a) throws Exception {
        int seeds = a.length > 0 ? Integer.parseInt(a[0]) : 6;
        String filt = a.length > 1 ? a[1] : "";
        LinkedHashMap<String, Scenario> sc = scenarios(!filt.isEmpty() || Boolean.getBoolean("v3.extra"));
        int fin = 0;
        ExecutorService ex = Executors.newFixedThreadPool(Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors())));
        StringBuilder csv = new StringBuilder();
        System.out.printf("%-62s | %-17s | %-17s | %-17s | %-13s | %-11s%n", "cenário (" + seeds + " sementes)  [acertou/recusou/estragou/não viu]", "ANTES (v2)", "DEPOIS (v3 main)", "V4", "janelas v3>v4", "cedo/rev/mau");
        int[] totB = new int[4], totA = new int[4], totV = new int[4];
        double jv3 = 0, jv4 = 0; int jn = 0, tCedo = 0, tRev = 0, tMau = 0;
        for (Map.Entry<String, Scenario> e : sc.entrySet()) {
            if (!filt.isEmpty() && !e.getKey().contains(filt)) continue;
            ArrayList<Future<Run[]>> fs = new ArrayList<>();
            for (int s = 1; s <= seeds; s++) {
                final int seed = s;
                fs.add(ex.submit(() -> {
                    Ctx c = new Ctx();
                    c.truth = gen(seed);
                    TRUTH.set(new Sub() {{ cues = c.truth; }});
                    c.wf = normal(c.truth);
                    e.getValue().build(seed, c);
                    if (c.wf == null) c.wf = normal(c.truth);
                    long from = c.aheadOnly ? c.pos : 0;
                    return new Run[]{before(c.active, c.others, c.wf, seed, new AudioAligner.Params(), c.pos, from), after(c.active, c.others, c.wf, seed, new AudioAligner.Params(), c.pos, from),
                            afterV4(c.active, c.others, c.wf, seed, new AudioAligner.Params(), c.pos, from)};
                }));
            }
            int[] b = new int[4], af = new int[4], v4 = new int[4];
            ArrayList<String> notes = new ArrayList<>();
            double s3 = 0, s4 = 0; int n3 = 0, cedo = 0, rev = 0, mau = 0;
            for (Future<Run[]> f : fs) {
                Run[] rr = f.get();
                b[idx(rr[0].cls)]++; af[idx(rr[1].cls)]++; v4[idx(rr[2].cls)]++;
                if (!rr[2].how.isEmpty()) notes.add(rr[2].how);
                if ("acertou".equals(rr[1].cls) && "acertou".equals(rr[2].cls)) { s3 += rr[1].decWins; s4 += rr[2].decWins; n3++; }
                if (rr[2].earlyWins >= 0) { cedo++; if (rr[2].revised) rev++; if (rr[2].earlyKind == Decision.FIX && !"acertou".equals(rr[2].earlyCls)) mau++; }
            }
            for (int i = 0; i < 4; i++) { totB[i] += b[i]; totA[i] += af[i]; totV[i] += v4[i]; }
            jv3 += s3; jv4 += s4; jn += n3; tCedo += cedo; tRev += rev; tMau += mau;
            System.out.printf(Locale.ROOT, "%-62s | %2d / %2d / %2d / %2d | %2d / %2d / %2d / %2d | %2d / %2d / %2d / %2d | %-13s | %d/%d/%d%n", e.getKey(), b[0], b[1], b[2], b[3], af[0], af[1], af[2], af[3], v4[0], v4[1], v4[2], v4[3],
                    n3 == 0 ? "-" : String.format(Locale.ROOT, "%.1f>%.1f", s3 / n3, s4 / n3), cedo, rev, mau);
            if (System.getProperty("v") != null) for (String n : notes) System.out.println("      " + n);
        }
        System.out.printf(Locale.ROOT, "%-62s | %2d / %2d / %2d / %2d | %2d / %2d / %2d / %2d | %2d / %2d / %2d / %2d | %-13s | %d/%d/%d%n", "TOTAL", totB[0], totB[1], totB[2], totB[3], totA[0], totA[1], totA[2], totA[3], totV[0], totV[1], totV[2], totV[3],
                jn == 0 ? "-" : String.format(Locale.ROOT, "%.1f>%.1f", jv3 / jn, jv4 / jn), tCedo, tRev, tMau);
        ex.shutdown();
    }

    static int idx(String c) { return "acertou".equals(c) ? 0 : "estragou".equals(c) ? 2 : "nao_vi".equals(c) ? 3 : 1; }
    static void reg(Map<String, Scenario> m, String name, java.util.function.BiConsumer<Integer, Ctx> f) {
        m.put(name, new Scenario() { public String name() { return name; } public void build(long seed, Ctx c) { f.accept((int) seed, c); } });
    }
}
