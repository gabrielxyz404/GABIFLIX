package io.github.gabrielxyz404.gabiflix.audiosync;

/** Prova de V5Flow.snapScale (snapK): a escala contínua em família 1,001 passa à física mantendo o mapa no centro das janelas; escalas fora da tolerância ou já físicas não mexem. */
public final class SnapKTest {
    static boolean ok = true;

    static void check(String nome, boolean c) { System.out.println((c ? "OK    " : "FALHA ") + nome); ok &= c; }

    public static void main(String[] a) {
        double[] sc = new Consensus.Params().scales;
        double phys = 24.0 / 23.976;
        double tc = 3_600_000;
        double k = 1.00121, d = -9411;
        double[] r = V5Flow.snapScale(k, d, tc, sc, 0.0004);
        check("1,00121 passa a 24/23,976", r != null && Math.abs(r[0] - phys) < 1e-12);
        double t = (tc - d) / k;
        check("o mapa no centro das janelas mantem-se", r != null && Math.abs((r[0] * t + r[1]) - (k * t + d)) < 1e-6);
        check("k=1 (fisica) nao mexe", V5Flow.snapScale(1.0, 100, tc, sc, 0.0004) == null);
        check("k=1,0450 (a mais de 0,0004 de qualquer escala fisica) nao mexe", V5Flow.snapScale(1.0450, 100, tc, sc, 0.0004) == null);
        check("k=1,0431 (a 0,0004 de 25/23,976) snapa", V5Flow.snapScale(1.0431, 100, tc, sc, 0.0004) != null);
        check("k exatamente fisico nao mexe", V5Flow.snapScale(phys, 0, tc, sc, 0.0004) == null);
        System.out.println(ok ? "TUDO OK" : "HA FALHAS");
        if (!ok) System.exit(1);
    }
}
