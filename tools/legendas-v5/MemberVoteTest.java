package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.ArrayList;

/**
 * Prova do voto entre membros (V5Flow.chooseMember com Params.memberVote): 4 membros PT no mesmo grupo, identidade ao pivô.
 *  A) o caso mclintock: 3 membros fracos (cobertura 0,48) que concordam entre si e 1 forte (0,89) que discorda -> com o voto escolhe um dos 3; sem o voto, nenhum.
 *  B) o grupo errado: 1 forte isolado e 2 fracos que concordam (2 de 4 = empate, não é maioria estrita) -> não escolhe os fracos; o forte isolado nunca se aceita contra o acordo (agrees falso).
 *  C) 2 membros fracos que concordam e mais nenhum -> maioria (2 de 2) mas agree=1 < 2: não escolhe.
 * Saída: uma linha por caso, "OK" ou "FALHA".
 */
public final class MemberVoteTest {
    static Cue[] cues() {
        Cue[] c = new Cue[40];
        for (int i = 0; i < c.length; i++) c[i] = new Cue(20_000L + i * 4_000L, 22_000L + i * 4_000L, 20, true);
        return c;
    }

    static Arbiter.Cand cand(double delta, double total, double cov) {
        Arbiter.Cand c = new Arbiter.Cand();
        c.k = 1.0; c.deltaMs = delta; c.total = total; c.coverage = cov; c.support = 5;
        return c;
    }

    /** deltas/Z/cobertura de cada membro (todos APPLY com a sua máscara); devolve o índice escolhido ou -1 */
    static int run(double[] delta, double[] total, double[] cov, boolean vote) {
        int n = delta.length;
        V5Flow.SubIn[] subs = new V5Flow.SubIn[n];
        Consensus.Groups G = new Consensus.Groups();
        G.group = new int[n]; G.root = new int[]{0}; G.toRoot = new Consensus.Edge[n]; G.nGroups = 1;
        ArrayList<V5Flow.Member> mem = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            subs[i] = new V5Flow.SubIn("p" + i, cues(), true, 0);
            Consensus.Edge e = new Consensus.Edge();
            e.t = Consensus.Xform.affine(1.0, 0.0);
            G.toRoot[i] = e;
            V5Flow.Member m = new V5Flow.Member();
            m.i = i;
            m.v = new Arbiter.Verdict();
            m.v.state = Arbiter.APPLY;
            m.v.best = cand(delta[i], total[i], cov[i]);
            m.v.regions = 9;
            mem.add(m);
        }
        Arbiter.Verdict main = new Arbiter.Verdict();
        main.state = Arbiter.REJECT;
        main.best = cand(7600, 8.1, 0.08);
        Arbiter.Params AB = new Arbiter.Params();
        AB.memberVote = vote;
        V5Flow.Out o = new V5Flow.Out();
        V5Flow.Member sel = V5Flow.chooseMember(mem, subs, G, main, 7_000_000L, AB, o);
        return sel == null ? -1 : sel.i;
    }

    static boolean check(String nome, int obtido, boolean esperaAlgum, int... validos) {
        boolean ok;
        if (!esperaAlgum) ok = obtido == -1;
        else { ok = false; for (int v : validos) if (v == obtido) ok = true; }
        System.out.println((ok ? "OK    " : "FALHA ") + nome + " -> escolheu " + obtido);
        return ok;
    }

    public static void main(String[] a) {
        boolean ok = true;
        // A) mclintock: p0,p1,p3 fracos e de acordo (delta ~ -95300), p2 forte mas com outro delta
        double[] dA = {-95_300, -95_290, -90_000, -95_310};
        double[] zA = {24.6, 24.6, 21.3, 23.2};
        double[] cA = {0.48, 0.48, 0.89, 0.48};
        ok &= check("A sem voto (como hoje: nenhum serve)", run(dA, zA, cA, false), false);
        ok &= check("A com voto (um dos 3 que concordam, nunca o p2)", run(dA, zA, cA, true), true, 0, 1, 3);
        // B) 2 fracos de acordo contra 2 (um forte isolado e outro): empate, sem maioria estrita -> não escolhe os fracos
        double[] dB = {-95_300, -95_290, -90_000, -50_000};
        double[] zB = {24.6, 24.6, 21.3, 22.0};
        double[] cB = {0.48, 0.48, 0.89, 0.70};
        int rb = run(dB, zB, cB, true);
        ok &= check("B empate 2 de 4: os fracos nao ganham ao forte (nao escolhe 0/1)", rb == 0 || rb == 1 ? 0 : -1, false);
        // C) só 2 membros, os dois fracos e de acordo: agree=1 < 2
        double[] dC = {-95_300, -95_290};
        double[] zC = {24.6, 24.6};
        double[] cC = {0.48, 0.48};
        ok &= check("C so 2 membros fracos (agree 1 < 2): nao escolhe", run(dC, zC, cC, true), false);
        // D) fracos mas com Z baixo (< 20): não serve mesmo em maioria
        double[] zD = {18.0, 18.5, 21.3, 17.0};
        ok &= check("D Z < 20: nao escolhe", run(dA, zD, cA, true), false);
        // E) 3 fracos de acordo (Z maior) contra 3 fortes de acordo noutro delta: empate 3-3, o voto fraco nao ganha; nenhum e escolhido (a regra de hoje tambem recusa: concordam 2 < discordam 3)
        double[] dE = {-95_300, -95_290, -95_310, -50_000, -50_020, -49_990};
        double[] zE = {26.0, 25.5, 25.0, 22.0, 21.5, 21.0};
        double[] cE = {0.48, 0.48, 0.48, 0.90, 0.88, 0.86};
        ok &= check("E empate 3-3: o voto fraco nao ganha (nenhum escolhido, seguro)", run(dE, zE, cE, true), false);
        System.out.println(ok ? "TUDO OK" : "HA FALHAS");
        if (!ok) System.exit(1);
    }
}
