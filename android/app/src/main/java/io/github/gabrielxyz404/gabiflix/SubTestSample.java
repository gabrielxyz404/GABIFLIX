package io.github.gabrielxyz404.gabiflix;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Sorteio estratificado dos títulos do teste de legendas (Java puro, provado na JVM). De todo o catálogo disponível sorteia N (50, 100 ou 300) com a SEMENTE do teste
 * (gerada no início e guardada no estado: retomar mantém a lista, um teste novo sorteia outra) e que reproduzem as proporções do catálogo em quatro eixos ao mesmo tempo:
 * filmes/séries, catálogo (serviço), década e género principal. Nunca são os "primeiros N".
 *
 * Método: guloso por défice. Em cada passo entra o título que mais falta ao que já foi escolhido, somando nos quatro eixos (quota ideal da prefixo atual menos
 * o já escolhido). Como a quota é a do prefixo, a ORDEM de saída também é equilibrada: um teste cancelado a meio (k títulos) continua representativo.
 * Reproduzível: o resultado só depende do conjunto, de N e da semente (a ordem de entrada não conta); o acaso entra na ordem de desempate (mistura com a semente).
 */
final class SubTestSample {
    private SubTestSample() {}

    /**
     * O episódio sorteado de uma série: o índice (0..n-1) de um título. Antes: new Random(semente + idx).nextInt(n); com sementes SEGUIDAS e n potência de 2 isso dá quase sempre o mesmo valor
     * (o primeiro número de um java.util.Random depende sobretudo dos bits altos da semente), por isso séries de 8 ou 16 episódios saíam sempre com o mesmo episódio. Agora a semente passa
     * primeiro por uma mistura (splitmix64).
     */
    static int episodeIndex(long seed, int idx, int n) {
        if (n <= 1) return 0;
        long z = seed + (idx + 1) * 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z ^= z >>> 31;
        return new java.util.Random(z).nextInt(n);
    }

    /** os N títulos da amostra, na ordem equilibrada; se N >= tamanho do conjunto devolve todos (na mesma regra de ordem) */
    static List<SubTestEngine.Title> pick(List<SubTestEngine.Title> pool, int n, long seed) {
        ArrayList<SubTestEngine.Title> all = new ArrayList<>(pool);
        // ordem canónica (não depende da ordem em que o catálogo chegou) e depois mistura com a semente: é ela que decide os desempates
        Collections.sort(all, new Comparator<SubTestEngine.Title>() {
            @Override public int compare(SubTestEngine.Title a, SubTestEngine.Title b) {
                int c = a.imdb.compareTo(b.imdb);
                return c != 0 ? c : a.type.compareTo(b.type);
            }
        });
        Collections.shuffle(all, new java.util.Random(seed));
        int total = all.size();
        int want = Math.max(0, Math.min(n, total));
        String[][] keys = new String[total][];
        List<Map<String, Integer>> count = new ArrayList<>();   // quantos de cada valor há no conjunto, por eixo
        for (int d = 0; d < DIMS; d++) count.add(new HashMap<String, Integer>());
        for (int i = 0; i < total; i++) {
            keys[i] = keysOf(all.get(i));
            for (int d = 0; d < DIMS; d++) { Map<String, Integer> m = count.get(d); Integer c = m.get(keys[i][d]); m.put(keys[i][d], c == null ? 1 : c + 1); }
        }
        List<Map<String, Integer>> got = new ArrayList<>();
        for (int d = 0; d < DIMS; d++) got.add(new HashMap<String, Integer>());
        boolean[] used = new boolean[total];
        ArrayList<SubTestEngine.Title> out = new ArrayList<>();
        for (int step = 0; step < want; step++) {
            int best = -1;
            double bestScore = -1e18;
            for (int i = 0; i < total; i++) {
                if (used[i]) continue;
                double score = 0;
                for (int d = 0; d < DIMS; d++) {
                    double share = count.get(d).get(keys[i][d]) / (double) total;
                    Integer g = got.get(d).get(keys[i][d]);
                    score += share * (step + 1) - (g == null ? 0 : g);
                }
                if (score > bestScore + 1e-9) { bestScore = score; best = i; }   // empate: fica o primeiro na ordem canónica
            }
            used[best] = true;
            out.add(all.get(best));
            for (int d = 0; d < DIMS; d++) { Map<String, Integer> m = got.get(d); Integer c = m.get(keys[best][d]); m.put(keys[best][d], c == null ? 1 : c + 1); }
        }
        return out;
    }

    static final int DIMS = 4;
    static final String[] DIM_NAMES = {"tipo", "catálogo", "década", "género"};

    /** os valores de um título nos quatro eixos: tipo, catálogo, década, género principal ("?" = desconhecido) */
    static String[] keysOf(SubTestEngine.Title t) {
        String type = "series".equals(t.type) ? "série" : "filme";
        String cat = t.catalog == null || t.catalog.isEmpty() ? "?" : t.catalog;
        String dec = t.year >= 1880 ? String.valueOf(t.year / 10 * 10) : "?";
        String genre = t.genre == null || t.genre.isEmpty() ? "?" : t.genre;
        return new String[]{type, cat, dec, genre};
    }

    /** ano a partir do texto do catálogo: "2011", "2019–2023", "2020-" -> 2011, 2019, 2020; 0 = sem ano */
    static int yearOf(String releaseInfo) {
        if (releaseInfo == null) return 0;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(1[89]\\d\\d|20\\d\\d)").matcher(releaseInfo);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    /** para as provas: quantos títulos de cada valor, num eixo (0 tipo, 1 catálogo, 2 década, 3 género) */
    static Map<String, Integer> distribution(List<SubTestEngine.Title> l, int dim) {
        Map<String, Integer> m = new java.util.TreeMap<>();
        for (SubTestEngine.Title t : l) { String k = keysOf(t)[dim]; Integer c = m.get(k); m.put(k, c == null ? 1 : c + 1); }
        return m;
    }
}
