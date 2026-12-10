package io.github.gabrielxyz404.gabiflix.audiosync;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Legendas v5 / F1: o consenso por tempos sobre as legendas REAIS do Rocky IV (só tempos; fixture tools/legendas-v5/fixtures/rocky4-tempos.json).
 * Uso: ConsensusRocky fixture.json [repeticoes]   -> escreve o resultado e termina com código 1 se alguma verificação falha.
 */
public class ConsensusRocky {
    static int bad = 0;
    static void check(boolean ok, String msg) { System.out.println((ok ? "OK     " : "FALHA  ") + msg); if (!ok) bad++; }

    /** leitor mínimo de {"chave": [[a,b],...], ...} (tempos em segundos) */
    static LinkedHashMap<String, double[][]> read(String path) throws Exception {
        String s = new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
        LinkedHashMap<String, double[][]> out = new LinkedHashMap<>();
        int i = 0;
        while (true) {
            int q = s.indexOf('"', i);
            if (q < 0) break;
            int q2 = s.indexOf('"', q + 1);
            String key = s.substring(q + 1, q2);
            int b = s.indexOf('[', q2), depth = 0, j = b;
            ArrayList<double[]> rows = new ArrayList<>();
            for (; j < s.length(); j++) {
                char c = s.charAt(j);
                if (c == '[') depth++;
                else if (c == ']') { depth--; if (depth == 0) break; }
            }
            String body = s.substring(b + 1, j);
            int p = 0;
            while (true) {
                int a = body.indexOf('[', p);
                if (a < 0) break;
                int z = body.indexOf(']', a);
                String[] f = body.substring(a + 1, z).split(",");
                rows.add(new double[]{Double.parseDouble(f[0].trim()), Double.parseDouble(f[1].trim())});
                p = z + 1;
            }
            out.put(key, rows.toArray(new double[0][]));
            i = j + 1;
        }
        return out;
    }

    static Consensus.Track track(String key, double[][] rows) {
        long[] a = new long[rows.length], b = new long[rows.length];
        for (int i = 0; i < rows.length; i++) { a[i] = Math.round(rows[i][0] * 1000); b[i] = Math.round(rows[i][1] * 1000); }
        String[] f = key.split("\\|");
        return new Consensus.Track(f[1] + "/" + f[2], a, b);
    }

    public static void main(String[] args) throws Exception {
        LinkedHashMap<String, double[][]> d = read(args[0]);
        int reps = args.length > 1 ? Integer.parseInt(args[1]) : 1;
        Consensus.Track[] tr = new Consensus.Track[d.size()];
        int n = 0;
        for (Map.Entry<String, double[][]> e : d.entrySet()) tr[n++] = track(e.getKey(), e.getValue());
        Consensus.Params P = new Consensus.Params();
        Consensus.Groups G = Consensus.cluster(tr, P);
        System.out.print(G.describe());
        long best = Long.MAX_VALUE;
        for (int r = 0; r < reps; r++) best = Math.min(best, Consensus.cluster(tr, P).cpuNs);
        System.out.println(String.format(Locale.ROOT, "CPU: %d legendas, %d alinhamentos, melhor de %d = %.1f ms", n, G.alignments, reps, best / 1e6));
        int cine = idx(tr, "eng/3569509");
        check(G.nGroups >= 1 && G.root[0] == cine, "pivô = eng CiNEFiLE 3569509 (a mais completa)");
        int g = G.group[cine];
        for (String id : new String[]{"eng/3569512", "eng/3302720", "eng/101205", "eng/3302461", "eng/101204", "eng/114537", "por/34082", "pob/3427792", "pob/3880839"}) {
            int i = idx(tr, id);
            check(G.group[i] == g, id + " no grupo do pivô");
        }
        check(G.group[idx(tr, "eng/83439")] == g && G.toRoot[idx(tr, "eng/83439")].partial, "eng/83439 (metade do filme) no grupo mas marcada PARCIAL");
        double k25 = 25.0 / 23.976;
        // convenção do motor de áudio: tempo do pivô = escala * tempo da legenda + deslocamento (o diagnóstico do coordenador escreve o sinal contrário)
        expect(G, tr, "por/34082", k25, 450, 300);
        expect(G, tr, "pob/3427792", k25, 700, 300);
        expect(G, tr, "pob/3880839", 1.0, 1950, 400);
        expect(G, tr, "eng/3569512", 1.0, 0, 150);
        expect(G, tr, "eng/3302461", k25, 700, 300);
        expect(G, tr, "eng/101205", k25, 700, 300);
        if (bad > 0) { System.out.println(bad + " verificações falharam"); System.exit(1); }
        System.out.println("tudo certo");
    }

    static int idx(Consensus.Track[] tr, String id) { for (int i = 0; i < tr.length; i++) if (tr[i].id.equals(id)) return i; return -1; }

    /** a escala deve ser k e o deslocamento (a meio do filme, ms) estar a tolMs do esperado */
    static void expect(Consensus.Groups G, Consensus.Track[] tr, String id, double k, double off, double tol) {
        int i = idx(tr, id);
        Consensus.Edge e = G.toRoot[i];
        if (e == null || G.group[i] < 0) { check(false, id + " sem transformação"); return; }
        double t = 2_000_000;
        double sc = e.t.scaleAt(t), mid = e.t.map(t) - sc * t;   // deslocamento a 2000 s
        check(Math.abs(sc - k) < 0.0008 && Math.abs(mid - off) <= tol, String.format(Locale.ROOT, "%s escala %.5f (esperada %.5f) deslocamento %+.0f ms (esperado %+.0f ± %.0f)", id, sc, k, mid, off, tol));
    }
}
