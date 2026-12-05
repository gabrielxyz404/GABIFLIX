import io.github.gabrielxyz404.gabiflix.audiosync.*;
import java.util.*;

/**
 * Vetores de paridade do plano "perto" (AudioSyncSession.planNear) e da regra de decisão por etapas (analyzeNear) para o Swift reproduzir.
 * Legendas sintéticas determinísticas (LCG de 32 bits, sem java.util.Random para o Swift o repetir). Saída: uma linha por caso:
 *   plano dur_ms n len_ms pos_ms gap_ms -> inicio0,len0;inicio1,len1;...
 * Uso: java NearVectors > expected-near.txt   (o agente Mac compara a saída do planNear em Swift, linha a linha)
 */
public class NearVectors {
    static long st;
    static int next() { st = (st * 1103515245L + 12345L) & 0x7fffffffL; return (int) st; }
    static Cue[] gen(long seed, long dur) {
        st = seed;
        ArrayList<Cue> out = new ArrayList<>();
        long t = 30000;
        while (t < dur - 60000) {
            if (next() % 100 < 2) t += 60000 + next() % 120000;
            long d = 1200 + next() % 3000;
            out.add(new Cue(t, t + d, (int) (d / 70), true));
            t += d + 300 + next() % 7000;
        }
        return out.toArray(new Cue[0]);
    }
    public static void main(String[] a) {
        long[] durs = {5_400_000L, 7_200_000L, 2_700_000L};
        long[] poss = {0, 60_000, 600_000, 3_000_000, 5_300_000};
        for (int di = 0; di < durs.length; di++) {
            Cue[] c = gen(100 + di, durs[di]);
            for (long pos : poss) {
                if (pos > durs[di]) continue;
                for (long len : new long[]{60_000, 90_000}) {
                    long[][] w = AudioSyncSession.planNear(c, durs[di], 3, len, pos, 300_000);
                    StringBuilder b = new StringBuilder("plano " + durs[di] + " 3 " + len + " " + pos + " 300000 ->");
                    for (int i = 0; i < w.length; i++) b.append(i > 0 ? ";" : " ").append(w[i][0]).append(',').append(w[i][1]);
                    System.out.println(b);
                }
            }
        }
    }
}
