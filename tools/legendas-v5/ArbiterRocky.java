package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.*;

/**
 * Legendas v5 / F2: a arbitragem sobre as 9 janelas REAIS do relatório do Rocky IV (build 191; atraso por janela medido contra a legenda ativa "por 34082", e o z do pico).
 * Cada janela vira uma curva de z (fundo gaussiano determinístico + pico de altura z no atraso medido): é o que o motor de áudio tinha, e recusou (2 janelas "confiáveis").
 * Dois quadros: (1) a legenda ativa sozinha (sem consenso): as 15 escalas de fps competem; (2) com o consenso por tempos: o pivô (eng CiNEFiLE = tempo do ficheiro),
 * e a escala pré-arranque determinada pelo grupo. Tem de aceitar a escala 1,04271 (quadro 1) / 1 (quadro 2) com o deslocamento certo, e de recusar com as janelas baralhadas.
 */
public class ArbiterRocky {
    static int bad = 0;
    static void check(boolean ok, String msg) { System.out.println((ok ? "OK     " : "FALHA  ") + msg); if (!ok) bad++; }

    // posição (s), atraso (ms) medido contra a por 34082 sem escala, z
    static final double[][] W = {{585, 24449, 4.7}, {1090, 44987, 2.4}, {2190, 90230, 3.2}, {2825, 116173, 6.1}, {4240, 181281, 1.8}, {4790, 197358, 2.7}, {3700, 155592, 4.7}, {1680, 69739, 3.0}, {2290, 101955, 1.5}};
    static final long DUR = 5_490_000L;

    static Arbiter.Obs[] curves(double[][] w, double[] lagMs, long seed, Arbiter.Params P) {
        Random r = new Random(seed);
        Arbiter.Obs[] out = new Arbiter.Obs[w.length];
        int M = 2 * P.lagFrames + 1;
        for (int i = 0; i < w.length; i++) {
            float[] z = new float[M];
            double mu = 0, s2 = 0;
            for (int j = 0; j < M; j++) { z[j] = (float) r.nextGaussian(); mu += z[j]; s2 += z[j] * z[j]; }
            // suaviza como uma curva de correlação (3 quadros) e renormaliza
            float[] y = new float[M];
            for (int j = 0; j < M; j++) { float s = 0; int c = 0; for (int q = Math.max(0, j - 1); q <= Math.min(M - 1, j + 1); q++) { s += z[q]; c++; } y[j] = s / c; }
            mu = 0; s2 = 0;
            for (float v : y) { mu += v; s2 += v * v; }
            mu /= M; double sd = Math.sqrt(s2 / M - mu * mu);
            for (int j = 0; j < M; j++) y[j] = (float) ((y[j] - mu) / sd);
            int c = P.lagFrames + (int) Math.round(lagMs[i] / P.frameMs);
            for (int j = -6; j <= 6; j++) if (c + j >= 0 && c + j < M) y[c + j] = (float) Math.max(y[c + j], w[i][2] * Math.exp(-0.5 * j * j / 9.0));
            Arbiter.Obs o = new Arbiter.Obs();
            o.uMs = Math.round(w[i][0] * 1000); o.win = i; o.region = i;
            o.z = Arbiter.pool(y, P.poolFrames);
            out[i] = o;
        }
        return out;
    }

    public static void main(String[] a) throws Exception {
        Arbiter.Params P = new Arbiter.Params();
        double[] lag = new double[W.length];
        for (int i = 0; i < W.length; i++) lag[i] = W[i][1];
        // ---- quadro 1: a legenda ativa sozinha. Estado atual = sem correção (k=1, d=0)
        long t0 = System.nanoTime();
        Arbiter.Verdict v = Arbiter.decide(new Arbiter.Obs[][]{curves(W, lag, 3, P)}, new double[]{1.0}, new double[]{0.0}, DUR, P);
        System.out.println("quadro 1 (ativa sozinha): " + v.describe() + String.format(Locale.ROOT, "   [%.0f ms]", (System.nanoTime() - t0) / 1e6));
        // sozinha (sem grupo) as 15 escalas competem com prior baixo para 25/23,976 e a margem para o melhor "fundo" é curta (2,3 < 2,5): a melhor hipótese tem de ser a certa; aplicar é com o consenso
        check(Math.abs(v.best.k - 25.0 / 23.976) < 1e-6 && v.best.deltaMs > -500 && v.best.deltaMs < 700 && v.state != Arbiter.SEGMENT_MISMATCH, "ativa sozinha: a melhor hipótese é escala 25/23,976 com deslocamento entre -0,5 e +0,7 s (estado " + Arbiter.STATE[v.state] + ")");
        // ---- quadro 2: com o consenso. Pivô = eng CiNEFiLE; T da por 34082 para o pivô
        LinkedHashMap<String, double[][]> d = ConsensusRocky.read(a[0]);
        Consensus.Track[] tr = new Consensus.Track[d.size()];
        int n = 0;
        for (Map.Entry<String, double[][]> e : d.entrySet()) tr[n++] = ConsensusRocky.track(e.getKey(), e.getValue());
        Consensus.Params CP = new Consensus.Params();
        Consensus.Groups G = Consensus.cluster(tr, CP);
        int act = ConsensusRocky.idx(tr, "por/34082");
        Consensus.Xform T = G.toRoot[act].t;
        double[] lagRoot = new double[W.length];
        for (int i = 0; i < W.length; i++) {
            double u = W[i][0] * 1000, s = u - W[i][1];
            lagRoot[i] = u - T.map(s);
        }
        System.out.println("atrasos no quadro do pivô (ms): " + Arrays.toString(Arrays.stream(lagRoot).mapToLong(Math::round).toArray()));
        // estado atual da ativa (sem escala): tempo no ficheiro = tempo da legenda = (t_pivô - dT)/kT  ->  k = 1/kT, d = -dT/kT em função do tempo do pivô
        double kT = T.scaleAt(2_000_000), dT = T.offsetAt(2_000_000);
        v = Arbiter.decide(new Arbiter.Obs[][]{curves(W, lagRoot, 3, P)}, new double[]{1.0 / kT}, new double[]{-dT / kT}, DUR, P);
        System.out.println("quadro 2 (com consenso): " + v.describe());
        check(v.state == Arbiter.APPLY && Math.abs(v.best.k - 1.0) < 1e-9 && Math.abs(v.best.deltaMs) < 400, "com consenso: APPLY com escala 1 (o pivô é o tempo do ficheiro) e deslocamento pequeno");
        double kTot = v.best.k * kT, dTot = v.best.k * dT + v.best.deltaMs;
        System.out.println(String.format(Locale.ROOT, "transformação final da por 34082: escala %.5f deslocamento %+.0f ms", kTot, dTot));
        check(Math.abs(kTot - 25.0 / 23.976) < 0.001 && dTot > -500 && dTot < 700, "por 34082: escala 1,04271 e deslocamento entre -0,5 e +0,7 s");
        // ---- negativos: as mesmas janelas com os atrasos baralhados (outro filme): nunca aceitar
        int falsos = 0, tot = 0;
        Random r = new Random(9);
        for (int s = 0; s < 40; s++) {
            double[] sh = new double[W.length];
            for (int i = 0; i < W.length; i++) sh[i] = (r.nextDouble() * 2 - 1) * 300_000;
            Arbiter.Verdict nv = Arbiter.decide(new Arbiter.Obs[][]{curves(W, sh, 100 + s, P)}, new double[]{1.0}, new double[]{0.0}, DUR, P);
            tot++;
            if (nv.state == Arbiter.APPLY || nv.state == Arbiter.ALREADY_ALIGNED) falsos++;
        }
        check(falsos == 0, "atrasos aleatórios (40x): " + falsos + " aceites por engano");
        // só 2 janelas boas: não aplica (pede mais)
        double[][] W2 = {W[0], W[3]};
        v = Arbiter.decide(new Arbiter.Obs[][]{curves(W2, new double[]{lag[0], lag[3]}, 3, P)}, new double[]{1.0}, new double[]{0.0}, DUR, P);
        check(v.state == Arbiter.NEED_MORE, "só 2 janelas: " + Arbiter.STATE[v.state] + " (NEED_MORE)");
        // montagem diferente: as 4 primeiras janelas num patamar e as 5 últimas noutro (corte de 9 s)
        double[] cut = new double[W.length];
        for (int i = 0; i < W.length; i++) cut[i] = lag[i] + (W[i][0] > 2500 ? 9000 : 0);
        v = Arbiter.decide(new Arbiter.Obs[][]{curves(W, cut, 3, P)}, new double[]{1.0}, new double[]{0.0}, DUR, P);
        System.out.println("corte de 9 s a meio: " + v.describe());
        check(v.state == Arbiter.SEGMENT_MISMATCH || v.state == Arbiter.REJECT, "corte de 9 s a meio: " + Arbiter.STATE[v.state] + " (nunca APPLY)");
        if (bad > 0) { System.out.println(bad + " verificações falharam"); System.exit(1); }
        System.out.println("tudo certo");
    }
}
