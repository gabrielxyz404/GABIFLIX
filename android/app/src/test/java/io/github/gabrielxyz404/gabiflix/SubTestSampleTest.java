package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.*;

import java.util.*;
import org.junit.Test;

/** Teste de legendas: a amostra de 50 e 100 títulos tem de ser representativa dos 300 (filmes/séries, catálogos, décadas e géneros) e determinística; não pode ser "os primeiros N". */
public class SubTestSampleTest {
    static final long SEED = 123456789L;
    static final String[] CATS = {"netflix", "disney", "prime", "hbo", "appletv", "paramount", "globoplay", "clarovideo", "cine"};
    static final String[] GENRES = {"Drama", "Comédia", "Ação", "Terror", "Animação", "Documentário", "Ficção científica", "Romance", "Crime", "Aventura", "Fantasia", "Guerra"};

    /** 300 títulos sintéticos, com proporções desiguais de propósito (62 % filmes, catálogos e géneros com pesos diferentes, mais títulos recentes) e AGRUPADOS por catálogo,
     *  como num catálogo que chega por serviço: assim os "primeiros N" ficam todos nos primeiros serviços */
    static List<SubTestEngine.Title> pool300() {
        Random r = new Random(7);
        double[] catW = {5, 1, 3, 3, 1, 1, 2, 1, 0.5}, genW = {6, 5, 5, 2, 2, 1, 2, 2, 3, 3, 1, 0.5};
        ArrayList<SubTestEngine.Title> l = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            SubTestEngine.Title t = new SubTestEngine.Title();
            t.imdb = "tt" + (2000000 + i * 37);
            t.type = r.nextDouble() < 0.62 ? "movie" : "series";
            t.catalog = CATS[pick(r, catW)];
            t.genre = GENRES[pick(r, genW)];
            double u = r.nextDouble();
            t.year = 2026 - (int) (u * u * 60);   // muitos recentes, poucos antigos
            t.name = "Titulo " + i;
            l.add(t);
        }
        Collections.sort(l, (a, b) -> a.catalog.compareTo(b.catalog));   // chega por serviço
        return l;
    }

    static int pick(Random r, double[] w) {
        double s = 0; for (double x : w) s += x;
        double u = r.nextDouble() * s;
        for (int i = 0; i < w.length; i++) { u -= w[i]; if (u < 0) return i; }
        return w.length - 1;
    }

    /** o maior desvio, em títulos, entre o que a amostra tem e o que teria se seguisse exatamente as proporções do conjunto */
    static double maxDev(List<SubTestEngine.Title> pool, List<SubTestEngine.Title> sample, int dim) {
        Map<String, Integer> all = SubTestSample.distribution(pool, dim), got = SubTestSample.distribution(sample, dim);
        double worst = 0;
        for (Map.Entry<String, Integer> e : all.entrySet()) {
            double want = sample.size() * e.getValue() / (double) pool.size();
            int have = got.containsKey(e.getKey()) ? got.get(e.getKey()) : 0;
            worst = Math.max(worst, Math.abs(have - want));
        }
        return worst;
    }

    @Test public void sampleOf50And100FollowsTheProportionsOfThe300OnEveryAxis() {
        List<SubTestEngine.Title> pool = pool300();
        for (int n : new int[]{50, 100}) {
            List<SubTestEngine.Title> s = SubTestSample.pick(pool, n, SEED);
            assertEquals(n, s.size());
            assertEquals("sem repetidos", n, new HashSet<>(s).size());
            assertTrue(pool.containsAll(s));
            for (int d = 0; d < SubTestSample.DIMS; d++) {
                double dev = maxDev(pool, s, d);
                assertTrue("n=" + n + " eixo " + SubTestSample.DIM_NAMES[d] + " desvio " + dev, dev <= 1.0);
            }
        }
    }

    @Test public void theFirstNOfTheCatalogAreNotARepresentativeSampleButOursIs() {
        List<SubTestEngine.Title> pool = pool300();
        List<SubTestEngine.Title> firstN = new ArrayList<>(pool.subList(0, 50));
        double worstFirst = 0, worstOurs = 0;
        List<SubTestEngine.Title> ours = SubTestSample.pick(pool, 50, SEED);
        for (int d = 0; d < SubTestSample.DIMS; d++) { worstFirst = Math.max(worstFirst, maxDev(pool, firstN, d)); worstOurs = Math.max(worstOurs, maxDev(pool, ours, d)); }
        assertTrue("os primeiros 50 deviam estar longe das proporções (desvio " + worstFirst + ")", worstFirst > 5);
        assertTrue(worstOurs <= 1.0);
        assertNotEquals(new HashSet<>(firstN), new HashSet<>(ours));
        int overlap = 0; for (SubTestEngine.Title t : ours) if (firstN.contains(t)) overlap++;
        assertTrue("a amostra vem do conjunto todo, não do princípio (" + overlap + " em comum)", overlap < 40);
    }

    @Test public void mixesMoviesAndSeriesDecadesAndGenresLikeThe300() {
        List<SubTestEngine.Title> pool = pool300();
        for (int n : new int[]{50, 100}) {
            List<SubTestEngine.Title> s = SubTestSample.pick(pool, n, SEED);
            Map<String, Integer> all = SubTestSample.distribution(pool, 0), got = SubTestSample.distribution(s, 0);
            assertTrue("filmes e séries", got.get("filme") > 0 && got.get("série") > 0);
            assertEquals(n * all.get("filme") / 300.0, got.get("filme"), 1.0);
            // todos os valores que pesam pelo menos 1 título na amostra aparecem
            for (int d = 1; d < SubTestSample.DIMS; d++) {
                Map<String, Integer> a = SubTestSample.distribution(pool, d), g = SubTestSample.distribution(s, d);
                for (Map.Entry<String, Integer> e : a.entrySet())
                    if (n * e.getValue() / 300.0 >= 1.5) assertTrue(SubTestSample.DIM_NAMES[d] + " '" + e.getKey() + "' falta na amostra de " + n, g.containsKey(e.getKey()));
            }
            assertTrue("mais de uma década e mais de 5 géneros", SubTestSample.distribution(s, 2).size() > 3 && SubTestSample.distribution(s, 3).size() > 5);
        }
    }

    @Test public void sameSeedGivesTheSameListAndTheOrderTheCatalogsArriveDoesNotMatter() {
        List<SubTestEngine.Title> pool = pool300();
        List<SubTestEngine.Title> a = SubTestSample.pick(pool, 100, SEED), b = SubTestSample.pick(pool, 100, SEED);
        assertEquals(ids(a), ids(b));
        ArrayList<SubTestEngine.Title> shuffled = new ArrayList<>(pool);
        Collections.shuffle(shuffled, new Random(99));
        assertEquals("a ordem de chegada não conta", ids(a), ids(SubTestSample.pick(shuffled, 100, SEED)));
    }

    @Test public void differentSeedsGiveDifferentListsButBothRepresentative() {
        List<SubTestEngine.Title> pool = bigCatalog();
        for (int n : new int[]{50, 100, 300}) {
            List<SubTestEngine.Title> a = SubTestSample.pick(pool, n, 1L), b = SubTestSample.pick(pool, n, 2L);
            assertNotEquals("n=" + n, ids(a), ids(b));
            assertNotEquals(new HashSet<>(ids(a)), new HashSet<>(ids(b)));
            for (List<SubTestEngine.Title> l : Arrays.asList(a, b)) {
                assertEquals(n, l.size());
                assertEquals("sem repetidos", n, new HashSet<>(ids(l)).size());
                for (int d = 0; d < 3; d++) assertTrue("n=" + n + " eixo " + d, maxDev(pool, l, d) <= 1.0);
            }
        }
    }

    /** o catálogo todo (milhares de títulos, não só 300) */
    static List<SubTestEngine.Title> bigCatalog() {
        Random r = new Random(11);
        ArrayList<SubTestEngine.Title> l = new ArrayList<>();
        for (int i = 0; i < 4000; i++) {
            SubTestEngine.Title t = new SubTestEngine.Title();
            t.imdb = "tt" + (3000000 + i * 13); t.type = r.nextDouble() < 0.55 ? "movie" : "series";
            t.catalog = CATS[r.nextInt(CATS.length)]; t.genre = GENRES[r.nextInt(GENRES.length)]; t.year = 1960 + r.nextInt(66); t.name = "T" + i;
            l.add(t);
        }
        return l;
    }

    @Test public void theOrderIsBalancedSoACancelledTestIsStillRepresentative() {
        List<SubTestEngine.Title> pool = pool300();
        List<SubTestEngine.Title> s = SubTestSample.pick(pool, 100, SEED);
        List<SubTestEngine.Title> prefix = s.subList(0, 25);
        assertTrue("tipo no prefixo de 25", maxDev(pool, prefix, 0) <= 1.5);
        assertTrue("catálogo no prefixo de 25", maxDev(pool, prefix, 1) <= 2.5);
        // e o de 50 é do mesmo estilo que os 50 do pedido direto: ambos equilibrados
        assertTrue(maxDev(pool, s.subList(0, 50), 0) <= 1.5);
    }

    @Test public void smallOrDegeneratePoolsStillWork() {
        List<SubTestEngine.Title> pool = pool300();
        assertEquals(300, SubTestSample.pick(pool, 300, SEED).size());
        assertEquals(300, SubTestSample.pick(pool, 500, SEED).size());
        assertEquals(0, SubTestSample.pick(pool, 0, SEED).size());
        assertEquals(0, SubTestSample.pick(new ArrayList<SubTestEngine.Title>(), 50, SEED).size());
        // sem género nem ano (catálogo sem fichas): continua a repartir por tipo e catálogo
        ArrayList<SubTestEngine.Title> bare = new ArrayList<>();
        for (SubTestEngine.Title t : pool) { SubTestEngine.Title c = new SubTestEngine.Title(); c.imdb = t.imdb; c.type = t.type; c.catalog = t.catalog; c.genre = null; bare.add(c); }
        List<SubTestEngine.Title> s = SubTestSample.pick(bare, 50, SEED);
        assertEquals(50, s.size());
        assertTrue(maxDev(bare, s, 0) <= 1.5 && maxDev(bare, s, 1) <= 1.5);
    }

    @Test public void yearComesFromTheCatalogText() {
        assertEquals(2011, SubTestSample.yearOf("2011"));
        assertEquals(2019, SubTestSample.yearOf("2019–2023"));
        assertEquals(2020, SubTestSample.yearOf("2020-"));
        assertEquals(1994, SubTestSample.yearOf("1994"));
        assertEquals(0, SubTestSample.yearOf(""));
        assertEquals(0, SubTestSample.yearOf(null));
        assertEquals(0, SubTestSample.yearOf("em breve"));
    }

    @Test public void episodeIndexSpreadsAcrossEpisodesEvenWithConsecutiveSeedsAndPowerOfTwoSizes() {
        for (int n : new int[]{8, 16}) {
            HashSet<Integer> seen = new HashSet<>();
            for (int idx = 0; idx < 40; idx++) {
                int e = SubTestSample.episodeIndex(1_000_000L + idx, idx, n);
                assertTrue(e >= 0 && e < n);
                seen.add(e);
                assertEquals(e, SubTestSample.episodeIndex(1_000_000L + idx, idx, n));   // determinístico
            }
            assertTrue("só " + seen.size() + " episódios de " + n, seen.size() >= n / 2);
        }
        assertEquals(0, SubTestSample.episodeIndex(5, 0, 1));
    }

    static List<String> ids(List<SubTestEngine.Title> l) { ArrayList<String> o = new ArrayList<>(); for (SubTestEngine.Title t : l) o.add(t.type + t.imdb); return o; }
}
