package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.*;
import java.util.concurrent.*;

/**
 * Legendas v5 / F2: a bancada sintética do V3Bench (os mesmos 22 cenários + 23 a 26) com três colunas: V4 (o fluxo da main), V5 (consenso + arbitragem, sem recurso) e V5+v4
 * (V5 e, se não decide, o caminho v4 como recurso). Cada título vem com 2 legendas de REFERÊNCIA (outro idioma: a verdade no tempo do ficheiro com 15 % de falas a menos e ruído, e a
 * versão a 25 fps) como as que o pré-arranque descarrega. -Dv5.refs=0 tira as referências. Parâmetros do árbitro: -Dab.<campo>=valor (ex. -Dab.zApply=7).
 * Uso: V5Bench [sementes=6] [filtro]
 */
public class V5Bench {
    static void override(Object p, String prefix) throws Exception {
        for (java.lang.reflect.Field f : p.getClass().getFields()) {
            String v = System.getProperty(prefix + f.getName());
            if (v == null) continue;
            if (f.getType() == double.class) f.setDouble(p, Double.parseDouble(v));
            else if (f.getType() == int.class) f.setInt(p, Integer.parseInt(v));
            else if (f.getType() == long.class) f.setLong(p, Long.parseLong(v));
            else if (f.getType() == boolean.class) f.setBoolean(p, Boolean.parseBoolean(v));
        }
    }

    static Cue[] ref(Cue[] truth, double k, double off, double drop, double jit, Random r) {
        ArrayList<Cue> o = new ArrayList<>();
        for (Cue c : truth) {
            if (r.nextDouble() < drop) continue;
            double j = (r.nextDouble() * 2 - 1) * jit;
            o.add(new Cue(Math.round((c.startMs - off) / k + j), Math.round((c.endMs - off) / k + j), c.chars, true));
        }
        return o.toArray(new Cue[0]);
    }

    static final class Res { V3Bench.Run v4, v5, both, gated; boolean gateUsed; String state = "-"; int extra; int wins5; double cpuMs; String note = ""; }

    public static void main(String[] a) throws Exception {
        int seeds = a.length > 0 ? Integer.parseInt(a[0]) : 6;
        String filt = a.length > 1 ? a[1] : "";
        int firstSeed = Integer.getInteger("v5.first", 1);
        boolean refs = !"0".equals(System.getProperty("v5.refs"));
        LinkedHashMap<String, V3Bench.Scenario> sc = V3Bench.scenarios(true);
        ExecutorService ex = Executors.newFixedThreadPool(Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors())));
        int[] t4 = new int[4], t5 = new int[4], tb = new int[4], tg = new int[4]; int tgu = 0; int xw = 0; java.util.TreeMap<String,Integer> states = new java.util.TreeMap<>();
        double w4 = 0, w5 = 0; int wn = 0;
        System.out.printf("%-62s | %-17s | %-17s | %-17s | jan v4>v5 | ms%n", "cenário (" + seeds + " sementes)  [acertou/recusou/estragou/não viu]", "V4", "V5", "V5+v4");
        for (Map.Entry<String, V3Bench.Scenario> e : sc.entrySet()) {
            if (!filt.isEmpty() && !e.getKey().contains(filt)) continue;
            ArrayList<Future<Res>> fs = new ArrayList<>();
            for (int s = firstSeed; s < firstSeed + seeds; s++) {
                final int seed = s;
                fs.add(ex.submit(() -> {
                    V3Bench.Ctx c = new V3Bench.Ctx();
                    c.truth = V3Bench.gen(seed);
                    V3Bench.TRUTH.set(new V3Bench.Sub() {{ cues = c.truth; }});
                    c.wf = V3Bench.normal(c.truth);
                    e.getValue().build(seed, c);
                    if (c.wf == null) c.wf = V3Bench.normal(c.truth);
                    long from = c.aheadOnly ? c.pos : 0;
                    Res r = new Res();
                    r.v4 = V3Bench.afterV4(c.active, c.others, c.wf, seed, new AudioAligner.Params(), c.pos, from);
                    // V5
                    ArrayList<V5Flow.SubIn> subs = new ArrayList<>();
                    ArrayList<V3Bench.Sub> pts = new ArrayList<>();
                    subs.add(new V5Flow.SubIn("ativa", c.active.cues, true, c.active.variant)); pts.add(c.active);
                    for (int k = 0; k < c.others.size(); k++) { subs.add(new V5Flow.SubIn("o" + k, c.others.get(k).cues, true, c.others.get(k).variant)); pts.add(c.others.get(k)); }
                    if (refs) {
                        Random rr = new Random(seed * 31L + 7);
                        subs.add(new V5Flow.SubIn("ref1", ref(c.truth, 1.0, 0, 0.15, 120, rr), false, 0));
                        subs.add(new V5Flow.SubIn("ref2", ref(c.truth, 25 / 23.976, 1200, 0.15, 120, rr), false, 0));
                    }
                    Random wr = new Random(seed);
                    ArrayList<Window> heard = new ArrayList<>();
                    Arbiter.Params AB = new Arbiter.Params();
                    Consensus.Params CP = new Consensus.Params();
                    AudioAligner.Params AP = new AudioAligner.Params();
                    // as janelas sintéticas põem a fala 250 ms depois da cue (V3Bench.LEAD): o refino da bancada sintética desconta essa antecedência (a real, medida, é 130 ms: Arbiter.Params.leadMs)
                    AB.leadMs = V3Bench.LEAD; AB.refineMaxMs = 700;
                    override(AB, "ab."); override(CP, "cs."); override(AP, "ap.");
                    long t0 = System.nanoTime();
                    V5Flow.Out out = V5Flow.run(subs.toArray(new V5Flow.SubIn[0]), 0, V3Bench.DUR, c.pos, V3Bench.LEN, (st, ln) -> { Window w = c.wf.at(st, ln, heard.size(), wr); if (w != null) heard.add(w); return w; }, AP, AB, CP, c.pos);
                    r.cpuMs = (System.nanoTime() - t0) / 1e6;
                    V3Bench.Run o = new V3Bench.Run();
                    o.wins = out.windows;
                    r.wins5 = out.windows;
                    if (out.noGroup || out.dec.kind == Decision.REFUSED) { o.cls = "recusou"; o.kind = Decision.REFUSED; }
                    else V3Bench.finish(o, out.chosen >= 0 && out.chosen < pts.size() ? pts.get(out.chosen) : c.active, out.dec, from);
                    o.how = out.dec.note;
                    r.v5 = o;
                    r.both = o.kind == Decision.REFUSED ? r.v4 : o;
                    // reserva v4 com a regra de F3: so se o v5 ficou em NEED_MORE e a proposta do v4 e a melhor ou a segunda hipotese do v5 (sem grupo: o v4 como no produto atual)
                    r.gated = o;
                    if (o.kind == Decision.REFUSED) {
                        if (out.noGroup) r.gated = r.v4;
                        else if (r.v4.dec != null && r.v4.dec.kind == Decision.FIX && r.v4.dec.pieces == null) {
                            int si = r.v4.used >= 0 ? r.v4.used + 1 : 0;
                            if (V5Flow.v4Agrees(out, subs.toArray(new V5Flow.SubIn[0]), si, r.v4.dec.scale, r.v4.dec.offsetMs, 700)) { r.gated = r.v4; r.gateUsed = true; }
                        }
                    }
                    r.note = out.dec.note;
                    r.state = out.verdict == null ? "semgrupo" : Arbiter.STATE[out.verdict.state]; r.extra = out.extraWins;
                    return r;
                }));
            }
            int[] b4 = new int[4], b5 = new int[4], bb = new int[4], bg = new int[4]; int gu = 0;
            double s4 = 0, s5 = 0, ms = 0; int n = 0;
            ArrayList<String> notes = new ArrayList<>();
            for (Future<Res> f : fs) {
                Res r = f.get();
                b4[V3Bench.idx(r.v4.cls)]++; b5[V3Bench.idx(r.v5.cls)]++; bb[V3Bench.idx(r.both.cls)]++; bg[V3Bench.idx(r.gated.cls)]++; if (r.gateUsed) gu++; states.merge(r.state + ("acertou".equals(r.v5.cls) ? "/acertou" : ""), 1, Integer::sum); xw += r.extra;
                s4 += r.v4.wins; s5 += r.wins5; ms += r.cpuMs; n++;
                if ("estragou".equals(r.v5.cls)) notes.add("ESTRAGOU V5: " + r.note);
                if ("estragou".equals(r.gated.cls) && !"estragou".equals(r.v5.cls)) notes.add("ESTRAGOU V5+v4(regra): " + r.note + " | v4: " + r.v4.how);
            }
            for (int i = 0; i < 4; i++) { t4[i] += b4[i]; t5[i] += b5[i]; tb[i] += bb[i]; tg[i] += bg[i]; } tgu += gu;
            w4 += s4; w5 += s5; wn += n;
            System.out.printf(Locale.ROOT, "%-62s | %2d / %2d / %2d / %2d | %2d / %2d / %2d / %2d | %2d / %2d / %2d / %2d | %.1f>%.1f | %.0f%n", e.getKey(), b4[0], b4[1], b4[2], b4[3], b5[0], b5[1], b5[2], b5[3], bb[0], bb[1], bb[2], bb[3], s4 / n, s5 / n, ms / n);
            for (String nt : notes) System.out.println("      " + nt);
            if (System.getProperty("v") != null) for (Future<Res> f : fs) System.out.println("      " + f.get().v5.cls + " " + f.get().note);
        }
        System.out.printf(Locale.ROOT, "%-62s | %2d / %2d / %2d / %2d | %2d / %2d / %2d / %2d | %2d / %2d / %2d / %2d | %.1f>%.1f |%n", "TOTAL", t4[0], t4[1], t4[2], t4[3], t5[0], t5[1], t5[2], t5[3], tb[0], tb[1], tb[2], tb[3], w4 / wn, w5 / wn);
        System.out.printf(Locale.ROOT, "%-62s | %2d / %2d / %2d / %2d | v4 contou em %d casos%n", "V5+v4 so com a regra (NEED_MORE e hipotese melhor/segunda)", tg[0], tg[1], tg[2], tg[3], tgu);
        System.out.println("estados finais do V5: " + states + " | janelas curtas extra: " + xw);
        ex.shutdown();
    }
}
