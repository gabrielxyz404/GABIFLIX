package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.*;

/**
 * Legendas v5 / trocos: provas sintéticas da correção por troços. A "verdade" (o filme) é o pivô PT com um corte (material a mais no filme, ou a menos) no tempo do pivô;
 * a legenda de referência R (não PT) é a montagem do filme (a prova (a): o consenso mostra o salto). O áudio (VAD) vem do filme.
 * Positivos: tem de aplicar por troços e acertar em >= 95 % das falas (< 700 ms). Negativos: nunca aplicar (sem salto no consenso; sem corte no áudio; só um lado com áudio; pausa incoerente).
 * Uso: TrocosSynth [sementes=12]
 */
public class TrocosSynth {
    static int bad = 0;
    static ArrayList<Double> cpuA = new ArrayList<>(), cpuB = new ArrayList<>();
    static String q(ArrayList<Double> x) { ArrayList<Double> y = new ArrayList<>(x); java.util.Collections.sort(y); return y.isEmpty() ? "-" : String.format(Locale.ROOT, "p50 %.0f p90 %.0f max %.0f ms", y.get(y.size() / 2), y.get((int) (y.size() * 0.9)), y.get(y.size() - 1)); }
    static void check(boolean ok, String msg) { System.out.println((ok ? "OK     " : "FALHA  ") + msg); if (!ok) bad++; }

    static final long DUR = 5_400_000L;
    /** onde (tempo do filme) a referência R tem o seu salto (NaN = no corte do filme) */
    static double refCutAt = Double.NaN;
    /** R com a sua própria montagem {c, d1, d2} (no tempo do pivô); null = a do filme */
    static double[] refSpec = null;

    static Cue[] pivot(Random r) {
        ArrayList<Cue> o = new ArrayList<>();
        long t = 20_000;
        while (t < DUR - 60_000) {
            long d = 1200 + r.nextInt(3000);
            o.add(new Cue(t, t + d, 40, true));
            t += d + 400 + (long) (-Math.log(1 - r.nextDouble()) * 3200);
            if (r.nextInt(40) == 0) t += 6000 + r.nextInt(9000);   // pausas longas (cenas)
        }
        return o.toArray(new Cue[0]);
    }

    /** o filme: t_filme = t_pivô + d1 antes de c, + d2 depois (c = tempo do pivô) */
    static double driftK = 1.0;
    static long engDur = DUR;     // duração que o motor conhece (menor que a do filme = veto de fim)   // deriva global do filme (1,001 = 0,1 %)
    static double toVideo(double t, double c, double d1, double d2) { double v = t < c ? t + d1 : t + d2; return driftK == 1.0 ? v : v * driftK; }

    static Cue[] shift(Cue[] a, double c, double d1, double d2, Random r, double drop) {
        ArrayList<Cue> o = new ArrayList<>();
        for (Cue q : a) {
            if (r.nextDouble() < drop) continue;
            if (d2 < d1 && q.startMs >= c && q.startMs < c + (d1 - d2)) continue;   // material do pivô que o filme não tem
            long s = Math.round(toVideo(q.startMs, c, d1, d2)), e = Math.round(toVideo(q.endMs, c, d1, d2));
            o.add(new Cue(s, e, q.chars, true));
        }
        return o.toArray(new Cue[0]);
    }

    /** o áudio: VAD do filme a partir das falas do filme (verdade) + material inserido (falas que o pivô não tem) */
    static Window vad(long st, long len, Cue[] video, Random r) {
        float[] p = new float[(int) (len / 10)];
        Arrays.fill(p, 0.08f);
        for (Cue c : video) {
            if (c.endMs < st || c.startMs > st + len) continue;
            for (long t = Math.max(c.startMs, st); t < Math.min(c.endMs, st + len); t += 10) p[(int) ((t - st) / 10)] = 0.9f;
        }
        for (int i = 0; i < p.length; i++) p[i] = (float) Math.max(0, Math.min(1, p[i] + r.nextGaussian() * 0.06));
        return new Window(st, p);
    }

    static final class Out { V5Flow.Out o; Cue[] pivot; double c, d1, d2; }

    static V5Flow.Out run(long seed, double c, double d1, double d2, boolean withRef, double refJump, int audioMode, Trocos.Params TP, Cue[] pivotOut[]) throws Exception {
        Random r = new Random(seed);
        Cue[] A = pivot(r);
        if (pivotOut != null) pivotOut[0] = A;
        // o filme (verdade)
        Cue[] video = shift(A, c, d1, d2, r, 0);
        ArrayList<V5Flow.SubIn> subs = new ArrayList<>();
        subs.add(new V5Flow.SubIn("p0", A, true, 0));
        if (withRef) {
            // R = a montagem do filme (inteira em relação ao filme): falas do filme com 15 % a menos e ruído; refJump != 0 desloca uma metade (outra montagem que não é a do filme)
            ArrayList<Cue> ro = new ArrayList<>();
            Cue[] base = refSpec == null ? video : shift(A, refSpec[0], refSpec[1], refSpec[2], new Random(1), 0);
            for (Cue q : base) {
                if (r.nextDouble() < 0.15) continue;
                double j = r.nextGaussian() * 100;
                long off = (refJump != 0 && q.startMs > (Double.isNaN(refCutAt) ? c + d2 : refCutAt)) ? Math.round(refJump) : 0;
                ro.add(new Cue(Math.round(q.startMs + j) + off, Math.round(q.endMs + j) + off, q.chars, true));
            }
            subs.add(new V5Flow.SubIn("r1", ro.toArray(new Cue[0]), false, 0));
            Random r2 = new Random(seed + 77);
            ArrayList<Cue> ro2 = new ArrayList<>();
            for (Cue q : base) { if (r2.nextDouble() < 0.2) continue; double j = r2.nextGaussian() * 100; ro2.add(new Cue(Math.round(q.startMs + j + 1000), Math.round(q.endMs + j + 1000), q.chars, true)); }
            // uma segunda referência com 1 s de atraso constante (a outra versão)
            subs.add(new V5Flow.SubIn("r2", ro2.toArray(new Cue[0]), false, 0));
        }
        Random wr = new Random(seed + 5);
        final Cue[] audioCues = audioMode == 1 ? shift(A, c, d1, d1, r, 0) : video;    // audioMode 1: o áudio não tem o corte (só um deslocamento)
        Arbiter.Params AB = new Arbiter.Params();
        AB.bytesPerSec = 20_000;
        AudioAligner.Params AP = new AudioAligner.Params();
        AB.leadMs = 0;
        return V5Flow.run(subs.toArray(new V5Flow.SubIn[0]), 0, engDur, 10_000, 90_000, (st, ln) -> vad(st, ln, audioCues, wr), AP, AB, new Consensus.Params(), 10_000, TP);
    }

    /** fração das falas do pivô cuja hora final (pela transformação escolhida) fica a < 700 ms da verdade */
    static double acc(V5Flow.Out o, Cue[] A, double c, double d1, double d2, double zoneFrom, double zoneTo) {
        if (o.xform == null) return Double.NaN;
        int ok = 0, n = 0;
        for (Cue q : A) {
            if (q.startMs > zoneFrom && q.startMs < zoneTo) continue;
            n++;
            if (Math.abs(o.xform.map(q.startMs) - toVideo(q.startMs, c, d1, d2)) < 700) ok++;
        }
        return ok / (double) n;
    }

    public static void main(String[] a) throws Exception {
        int seeds = a.length > 0 ? Integer.parseInt(a[0]) : 12;
        Trocos.Params TP = new Trocos.Params();
        Trocos.Params off = null;
        int posApplied = 0, posRight = 0, negApplied = 0, tot = 0, offApplied = 0;
        double c = 2_600_000;
        double[][] cases = {{-15827, -18753}, {-1200, 3500}, {2000, 22000}, {-5000, -2000}, {500, -9000}};
        for (double[] cs : cases) {
            int ap = 0, right = 0, offAp = 0;
            for (int s = 1; s <= seeds; s++) {
                Cue[][] hold = new Cue[1][];
                V5Flow.Out o = run(s, c, cs[0], cs[1], true, 0, 0, TP, hold);
                cpuA.add(o.trocosNs / 1e6);
                V5Flow.Out o0 = run(s, c, cs[0], cs[1], true, 0, 0, off, null);
                tot++;
                if (o0.dec.kind == Decision.FIX && o0.dec.pieces != null) offApplied++;
                if (o.dec.kind == Decision.FIX && o.xform != null && o.xform.pieces() > 1) {
                    ap++;
                    double acc = acc(o, hold[0], c, cs[0], cs[1], c - 1000, c + Math.max(0, cs[0] - cs[1]) + 1000);
                    if (acc >= 0.95) right++;
                    else System.out.println("   semente " + s + " aplicou mas exatidão " + acc + " " + o.dec.note);
                } else if (s <= 2) System.out.println("   semente " + s + " nao aplicou: " + (o.trocos == null ? "trocos=null" : STATE(o.trocos) + " " + o.trocos.why + " | " + o.trocos.best) + " | v5=" + Arbiter.STATE[o.verdict.state]);
            }
            posApplied += ap; posRight += right;
            System.out.println(String.format(Locale.ROOT, "corte d1=%+.0f d2=%+.0f: aplicou %d/%d, certo %d (sem troços aplica por partes em %d)", cs[0], cs[1], ap, seeds, right, offAp));
        }
        check(posRight == posApplied, "tudo o que aplicou por troços ficou certo (" + posRight + "/" + posApplied + ")");
        check(posApplied >= cases.length * seeds * 0.5, "recupera pelo menos metade dos positivos (" + posApplied + "/" + cases.length * seeds + ")");
        check(offApplied == 0, "sem a opção (TP=null) nunca aplica por troços (" + offApplied + ")");
        // negativos
        int n1 = 0, n2 = 0, n3 = 0, n4 = 0;
        for (int s = 1; s <= seeds; s++) {
            // (1) corte no áudio mas SEM referência (sem prova (a)): recusa
            V5Flow.Out o = run(s, c, -15827, -18753, false, 0, 0, TP, null);
            if (o.dec.kind == Decision.FIX && o.xform != null && o.xform.pieces() > 1) n1++;
            // (2) referência com salto mas o áudio só tem um deslocamento (sem corte): nunca por troços
            o = run(s, c, -15827, -15827, true, 6000, 1, TP, null);
            if (o.dec.kind == Decision.FIX && o.xform != null && o.xform.pieces() > 1) n2++;
            // (3) o áudio tem o corte mas a referência não tem o salto no mesmo sítio (salto da referência noutro sítio: 1 s depois): continua a aceitar o corte do áudio? só se o consenso o propõe
            o = run(s, c, -15827, -15827, true, 0, 0, TP, null);
            if (o.dec.kind == Decision.FIX && o.xform != null && o.xform.pieces() > 1) n3++;
        }
        // (4) o áudio tem o corte em c, mas a única prova (a) é um salto da referência noutro sítio (a 40 minutos de distância, e de outro tamanho): nunca por troços
        for (int sd = 1; sd <= seeds; sd++) {
            refSpec = new double[]{4_100_000, -15827, -8827};
            V5Flow.Out o4 = run(sd, c, -15827, -18753, true, 0, 0, TP, null);
            refSpec = null;
            if (o4.dec.kind == Decision.FIX && o4.xform != null && o4.xform.pieces() > 1) n4++;
        }
        check(n4 == 0, "prova (a) noutro sítio que o corte do áudio: nunca por troços (" + n4 + ")");
        check(n1 == 0, "corte no áudio sem prova do consenso: nunca por troços (" + n1 + ")");
        check(n2 == 0, "salto no consenso sem corte no áudio: nunca por troços (" + n2 + ")");
        check(n3 == 0, "sem corte em lado nenhum: nunca por troços (" + n3 + ")");
        // ---- modo B: corte só pelo áudio (sem referência): localiza por sondas e aplica; sem corte no áudio nunca
        Trocos.Params TB = new Trocos.Params();
        TB.modeB = true;
        int bAp = 0, bRight = 0, bTot = 0, bNeg = 0;
        for (double[] cs : cases) {
            for (int sd = 1; sd <= seeds; sd++) {
                Cue[][] hold = new Cue[1][];
                V5Flow.Out o = run(sd, c, cs[0], cs[1], false, 0, 0, TB, hold);
                cpuB.add(o.trocosNs / 1e6);
                bTot++;
                if (o.dec.kind == Decision.FIX && o.xform != null && o.xform.pieces() > 1) {
                    bAp++;
                    double ac = acc(o, hold[0], c, cs[0], cs[1], c - 1000, c + Math.max(0, cs[0] - cs[1]) + 1000);
                    // a localização é só até a pausa mais próxima: aceita-se que as falas entre o corte verdadeiro e o encaixado falhem (<= 3 %)
                    if (ac >= 0.95) bRight++; else System.out.println("   B semente " + sd + " exatidao " + ac + " " + (o.trocos == null ? "" : o.trocos.why));
                } else if (sd <= 1) System.out.println("   B nao aplicou (" + cs[0] + "," + cs[1] + "): " + (o.trocos == null ? "trocos=null v5=" + Arbiter.STATE[o.verdict.state] : Trocos.STATE[o.trocos.state] + " " + o.trocos.why));
            }
        }
        for (int sd = 1; sd <= seeds; sd++) {
            V5Flow.Out o = run(sd, c, -15827, -15827, false, 0, 0, TB, null);
            if (o.dec.kind == Decision.FIX && o.xform != null && o.xform.pieces() > 1) bNeg++;
        }
        System.out.println("modo B: aplicou " + bAp + "/" + bTot + ", certo " + bRight + "; sem corte aplicou por troços " + bNeg);
        check(bNeg == 0, "modo B sem corte no áudio: nunca por troços");
        check(bRight == bAp, "modo B: tudo o que aplicou ficou certo");
        // ---- regras de segurança do modo B (2.ª ronda): deriva de 0,1 % nunca vista como corte, veto de fim, salto < 2,5 s
        int dr = 0, drTot = 0;
        for (double dk : new double[]{1.001, 1.0 / 1.001, 1.002, 1.0005, 1.0007, 1.0011}) {
            driftK = dk;
            for (int sd = 1; sd <= seeds; sd++) {
                V5Flow.Out o = run(sd, c, -15827, -15827, false, 0, 0, TB, null);
                drTot++;
                if (o.dec.kind == Decision.FIX && o.xform != null && o.xform.pieces() > 1) dr++;
            }
        }
        driftK = 1.0;
        {
            Trocos.Params TX = new Trocos.Params(); TX.modeB = true; TX.driftNeighbour = 1.0;
            int ctl = 0;
            for (double dk : new double[]{1.001, 1.0005, 1.0007, 1.0011}) { driftK = dk;
            for (int sd = 1; sd <= seeds; sd++) { V5Flow.Out o = run(sd, c, -15827, -15827, false, 0, 0, TX, null); if (o.dec.kind == Decision.FIX && o.xform != null && o.xform.pieces() > 1) ctl++; } }
            driftK = 1.0;
            System.out.println("   controlo sem escalas vizinhas: aplicaria por troços " + ctl + "/" + (4 * seeds));
        }
        check(dr == 0, "modo B: deriva global de 0,1 % (k 1,001, 1/1,001, 1,002, 1,0005, 1,0007, 1,0011) nunca vista como corte (" + dr + "/" + drTot + ")");
        int vt = 0, vtTot = 0, vtWhy = 0;
        engDur = DUR - 100_000;
        for (int sd = 1; sd <= seeds; sd++) {
            Cue[][] hold = new Cue[1][];
            V5Flow.Out o = run(sd, c, 2000, 22_000, false, 0, 0, TB, hold);   // o motor julga o ficheiro ~100 s mais curto: o último troço projetado passa da duração
            vtTot++;
            if (o.dec.kind == Decision.FIX && o.xform != null && o.xform.pieces() > 1) vt++;
            if (o.trocos != null && o.trocos.why != null && o.trocos.why.contains("fim da legenda projetado")) vtWhy++;
        }
        System.out.println("   veto de fim: aplicou " + vt + "/" + vtTot + ", motivo registado em " + vtWhy);
        engDur = DUR - 100_000;
        {   // controlo: sem o veto o mesmo caso aplica (prova que é o veto que recusa)
            Trocos.Params TX = new Trocos.Params(); TX.modeB = true; TX.endVetoMs = 1e12;
            int ctl = 0;
            for (int sd = 1; sd <= seeds; sd++) { V5Flow.Out o = run(sd, c, 2000, 22_000, false, 0, 0, TX, null); if (o.dec.kind == Decision.FIX && o.xform != null && o.xform.pieces() > 1) ctl++; else if (sd <= 2) System.out.println("   ctl veto sem aplicar: " + (o.trocos == null ? "trocos=null v5=" + Arbiter.STATE[o.verdict.state] : Trocos.STATE[o.trocos.state] + " " + o.trocos.why)); }
            System.out.println("   controlo sem veto de fim: aplicaria " + ctl + "/" + vtTot);
        }
        engDur = DUR;
        check(vt == 0, "modo B: veto de fim (último troço > duração + 15 s) nunca aplica (" + vt + ")");
        int sj = 0, sjTot = 0, sjOk = 0;
        for (int sd = 1; sd <= seeds; sd++) {
            V5Flow.Out o = run(sd, c, -5000, -3500, false, 0, 0, TB, null);   // salto de 1,5 s
            sjTot++;
            if (o.dec.kind == Decision.FIX && o.xform != null && o.xform.pieces() > 1) sj++;
            V5Flow.Out o2 = run(sd, c, -5000, -2000, false, 0, 0, TB, null);  // controlo: salto de 3 s é permitido
            if (o2.dec.kind == Decision.FIX && o2.xform != null && o2.xform.pieces() > 1) sjOk++;
        }
        {
            Trocos.Params TX = new Trocos.Params(); TX.modeB = true; TX.bMinJumpMs = 0;
            int ctl = 0;
            for (int sd = 1; sd <= seeds; sd++) { V5Flow.Out o = run(sd, c, -5000, -3500, false, 0, 0, TX, null); if (o.dec.kind == Decision.FIX && o.xform != null && o.xform.pieces() > 1) ctl++; }
            System.out.println("   controlo sem salto mínimo de 2,5 s: aplicaria " + ctl + "/" + sjTot);
        }
        check(sj == 0, "modo B: salto < 2,5 s nunca aplica por troços (" + sj + "/" + sjTot + ")");
        System.out.println("   controlo salto 3 s: aplicou " + sjOk + "/" + sjTot);
        System.out.println("CPU do módulo de troços: modo A " + q(cpuA) + " | modo B " + q(cpuB));
        if (bad > 0) { System.out.println(bad + " verificações falharam"); System.exit(1); }
        System.out.println("tudo certo");
    }

    static String STATE(Trocos.Result r) { return Trocos.STATE[r.state]; }
}
