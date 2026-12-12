package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.*;

/**
 * Legendas v5 / F4: vetores de paridade do V5Flow (Java -> Swift). Os cenarios da bancada (V3Parity.scenarios + scenarios4), 3 sementes, com as legendas ativa/outras (PT) e duas
 * de referencia (como V5Bench), pelo fluxo completo: consenso, janelas perto, arbitragem, janelas curtas extra e refino. O audio das janelas vem de java.util.Random
 * (o mesmo que o Swift reproduz) na ordem em que o motor PEDE as janelas: a linha confere tambem o PLANO de janelas, nao so o resultado.
 * Uso: V5Parity [sementes=3] [safe] > expected-v5.txt (expected-v5-safe.txt com safe; expected-v5-safeplus.txt com plus)
 */
public class V5Parity {
    static Cue[] ref(Cue[] truth, double k, double off, double drop, double jit, Random r) {
        ArrayList<Cue> o = new ArrayList<>();
        for (Cue c : truth) {
            if (r.nextDouble() < drop) continue;
            double j = (r.nextDouble() * 2 - 1) * jit;
            o.add(new Cue(Math.round((c.startMs - off) / k + j), Math.round((c.endMs - off) / k + j), c.chars, true));
        }
        return o.toArray(new Cue[0]);
    }

    static boolean retryMode = false;
    static Arbiter.Params abParams(boolean safe, boolean plus) { Arbiter.Params p = new Arbiter.Params(); if (retryMode) p.applyRetrySet(); else if (plus) p.applySafePlusSet(); else if (safe) p.applySafeSet(); return p; }

    /** como String.format, mas com os %f/%+f a arredondar como o printf do C (valor binário EXATO, empate ao par): o Formatter do Java arredonda o texto mais curto do double (0,6735 -> 0,674) e o Swift/C dá 0,673 */
    static String f(String fmt, Object... a) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("%(\\+?)(?:\\.(\\d+))?f").matcher(fmt);
        StringBuilder nf = new StringBuilder();
        java.util.ArrayList<Object> out = new java.util.ArrayList<>();
        int ai = 0, last = 0;
        java.util.regex.Matcher any = java.util.regex.Pattern.compile("%[-+# 0,(]*\\d*(?:\\.\\d+)?[a-zA-Z%]").matcher(fmt);
        while (any.find()) {
            String spec = any.group();
            nf.append(fmt, last, any.start());
            last = any.end();
            if (spec.equals("%%") || spec.equals("%n")) { nf.append(spec); continue; }
            Object arg = a[ai++];
            if (spec.endsWith("f") && arg instanceof Double) {
                java.util.regex.Matcher q = m.reset(spec);
                if (q.matches()) {
                    double d = (Double) arg;
                    int prec = q.group(2) == null ? 6 : Integer.parseInt(q.group(2));
                    boolean neg = d < 0 || (d == 0 && 1 / d < 0);
                    String t = new java.math.BigDecimal(Math.abs(d)).setScale(prec, java.math.RoundingMode.HALF_EVEN).toPlainString();
                    nf.append("%s");
                    out.add((neg ? "-" : q.group(1).isEmpty() ? "" : "+") + t);
                    continue;
                }
            }
            nf.append(spec);
            out.add(arg);
        }
        nf.append(fmt.substring(last));
        return String.format(Locale.ROOT, nf.toString(), out.toArray());
    }

    static String dbg(Arbiter.Cand c) {
        if (c == null) return "-";
        StringBuilder b = new StringBuilder(String.format(java.util.Locale.ROOT, "k=%.17g d=%.17g z=%.17g sup=%d cov=%.17g e=[", c.k, c.deltaMs, c.z, c.support, c.coverage));
        for (double e : c.eRegion) b.append(String.format(java.util.Locale.ROOT, "%.17g,", e));
        return b.append(']').toString();
    }
    static String cand(Arbiter.Cand c) { return c == null ? "-" : f("g%d/%.5f/%+.0f/%.1f/%d/%.3f", c.g, c.k, c.deltaMs, c.total, c.support, c.coverage); }

    public static void main(String[] a) throws Exception {
        int seeds = a.length > 0 ? Integer.parseInt(a[0]) : 3;
        retryMode = a.length > 1 && a[1].equals("retry");
        final boolean safe = a.length > 1 && (a[1].equals("safe") || a[1].equals("plus") || retryMode), plus = a.length > 1 && (a[1].equals("plus") || retryMode);   // o conjunto safe (Arbiter.Params.applySafeSet): vetores proprios
        LinkedHashMap<String, V3Bench.Scenario> m = new LinkedHashMap<>(V3Parity.scenarios4());
        for (Map.Entry<String, V3Bench.Scenario> e : V3Parity.scenarios().entrySet()) m.putIfAbsent(e.getKey(), e.getValue());
        String[] keys = {"01", "02", "06", "07", "08", "09", "10", "11", "12", "13", "15", "16", "17", "18", "19", "20", "21", "22", "23", "24"};
        StringBuilder out = new StringBuilder();
        for (String key : keys) {
            for (int seed = 1; seed <= seeds; seed++) {
                V3Bench.Ctx c = new V3Bench.Ctx();
                c.truth = V3Bench.gen(seed);
                c.wf = V3Bench.normal(c.truth);
                m.get(key).build(seed, c);
                if (c.wf == null) c.wf = V3Bench.normal(c.truth);
                ArrayList<V5Flow.SubIn> subs = new ArrayList<>();
                subs.add(new V5Flow.SubIn("ativa", c.active.cues, true, c.active.variant));
                for (int k = 0; k < c.others.size(); k++) subs.add(new V5Flow.SubIn("o" + k, c.others.get(k).cues, true, c.others.get(k).variant));
                Random rr = new Random(seed * 31L + 7);
                subs.add(new V5Flow.SubIn("ref1", ref(c.truth, 1.0, 0, 0.15, 120, rr), false, 0));
                subs.add(new V5Flow.SubIn("ref2", ref(c.truth, 25 / 23.976, 1200, 0.15, 120, rr), false, 0));
                Random wr = new Random(seed);
                ArrayList<Window> heard = new ArrayList<>();
                StringBuilder plan = new StringBuilder();
                final V3Bench.Ctx cc = c;
                final int[] calls = {0};
                V5Flow.Out o = V5Flow.run(subs.toArray(new V5Flow.SubIn[0]), 0, V3Bench.DUR, c.pos, V3Bench.LEN, (st, ln) -> {
                    calls[0]++;
                    // modo retry: falha passageira deterministica (o 2.o pedido de cada 4 falha); sem a repeticao a janela perde-se, com ela o pedido seguinte passa
                    if (retryMode && calls[0] % 4 == 2) { plan.append(plan.length() == 0 ? "" : ",").append(st).append(':').append(ln).append('!'); return null; }
                    Window w = cc.wf.at(st, ln, heard.size(), wr);
                    if (w != null) heard.add(w);
                    plan.append(plan.length() == 0 ? "" : ",").append(st).append(':').append(ln);
                    return w;
                }, new AudioAligner.Params(), abParams(safe, plus), new Consensus.Params(), c.pos);
                Arbiter.Verdict v = o.verdict;
                String kind = o.dec.kind == Decision.FIX ? "fix" : o.dec.kind == Decision.OK ? "ok" : "recusa";
                out.append(f("v5 %s seed=%d nogrupo=%d estado=%s ch=%d jan=%d reg=%d extra=%d bud=%d tipo=%s scale=%.6f off=%.0f tgt=%d pcs=%d ngr=%d", key, seed, o.noGroup ? 1 : 0,
                        v == null ? "-" : Arbiter.STATE[v.state], o.chosen, o.windows, o.regions, o.extraWins, o.budgetStop ? 1 : 0, kind, o.dec.scale, o.dec.offsetMs, o.dec.targetDelay,
                        o.dec.pieces == null ? 0 : o.dec.pieces.length, o.groups == null ? 0 : o.groups.nGroups));
                out.append(" melhor=").append(v == null ? "-" : cand(v.best)).append(" segunda=").append(v == null ? "-" : cand(v.second)).append(" w=").append(plan).append('\n');
                if (System.getenv("V5DBG") != null && v != null) System.err.println("DBG " + key + " seed=" + seed + " melhor " + dbg(v.best) + " segunda " + dbg(v.second));
                // adjustToDelay com um atraso antigo, para a paridade da regra
                V5Flow.adjustToDelay(o, 1500, 350);
                out.append(f("adj %s seed=%d tipo=%s tgt=%d scale=%.6f\n", key, seed, o.dec.kind == Decision.FIX ? "fix" : o.dec.kind == Decision.OK ? "ok" : "recusa", o.dec.targetDelay, o.dec.scale));
            }
        }
        String[][] rel = {{"Rocky.IV.1985.1080p.BluRay.x264-GROUP.mkv", "Rocky IV 1985 BluRay x264 GROUP.srt"}, {"Movie.2020.720p.WEB-DL.mkv", "movie.por.srt"}, {null, "x.srt"}, {"A.Bela.e.o.Monstro.2017.2160p.HDR.mkv", "A Bela e o Monstro 2017 2160p HDR PT.srt"}};
        for (String[] r : rel) out.append(f("rel %d\n", V5Flow.relScore(r[0], r[1])));
        System.out.print(out);
    }
}
