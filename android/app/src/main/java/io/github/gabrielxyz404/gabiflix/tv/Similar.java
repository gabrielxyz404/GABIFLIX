package io.github.gabrielxyz404.gabiflix.tv;

import io.github.gabrielxyz404.gabiflix.Idioma;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * "Semelhantes" da ficha. Não há fonte de recomendações no projeto (nem chave TMDB), por isso o conjunto de candidatos sai do Cinemeta:
 * o catálogo "top" de CADA género do título (pedidos ao mesmo tempo, em cache) e cada candidato recebe uma pontuação:
 *   géneros   (até 85): 55 x cobertura (géneros do título que o candidato também tem / géneros do título)
 *                       + 20 x Jaccard (penaliza candidatos com muitos géneros a mais) + 10 se tem TODOS os géneros do título
 *   ano       (até 10): 10 x e^(-|diferença de anos| / 8)
 *   pessoas   (até 12): 8 se partilha realizador, + até 4 pelo elenco partilhado (só se os metas trazem essa informação)
 *   nota IMDb (até  6): 6 x nota / 10
 *   popular   (até  4): posição no catálogo "top" (quanto mais acima, mais pontos)
 * Fora: o próprio título, sem capa, de outro tipo. Ordem: pontuação (maior primeiro), empate pela posição no catálogo. Genérico: nada depende de títulos ou géneros concretos.
 */
final class Similar {
    private Similar() {}

    static final int MAX = 20;
    static final int MAX_GENRES = 5;

    /** os géneros do meta (sem vazios nem repetidos), no máximo {@link #MAX_GENRES} */
    static List<String> genreList(JSONObject meta) {
        List<String> out = new ArrayList<>();
        JSONArray g = meta == null ? null : meta.optJSONArray("genres");
        if (g == null) return out;
        for (int i = 0; i < g.length() && out.size() < MAX_GENRES; i++) {
            String s = g.optString(i, "").trim();
            if (!s.isEmpty() && !out.contains(s)) out.add(s);
        }
        return out;
    }

    /** ano de "2022", "2022–2024", "2019-" ou do campo "year"; 0 se não há */
    static int year(JSONObject m) {
        String r = m.optString("releaseInfo", "");
        if (r.isEmpty()) r = m.optString("year", "");
        if (r.length() >= 4) {
            try { return Integer.parseInt(r.substring(0, 4)); } catch (NumberFormatException ignored) {}
        }
        return 0;
    }

    private static Set<String> names(JSONObject m, String key) {
        Set<String> s = new HashSet<>();
        JSONArray a = m.optJSONArray(key);
        if (a != null) for (int i = 0; i < a.length(); i++) { String n = a.optString(i, "").trim().toLowerCase(Locale.ROOT); if (!n.isEmpty()) s.add(n); }
        else { String one = m.optString(key, "").trim().toLowerCase(Locale.ROOT); if (!one.isEmpty() && !one.equals("null")) s.add(one); }
        return s;
    }

    private static int overlap(Set<String> a, Set<String> b) {
        int n = 0;
        for (String x : a) if (b.contains(x)) n++;
        return n;
    }

    private static final class Cand {
        JSONObject m;
        int hits;        // em quantos catálogos de género apareceu
        double bestPos = 1;   // melhor posição relativa (0 = topo)
        double score;
    }

    /** a pontuação de um candidato (pública para a prova mostrar o cálculo) */
    static double score(JSONObject src, List<String> genres, JSONObject m, int hits, double bestPos) {
        Set<String> cg = new HashSet<>();
        JSONArray ga = m.optJSONArray("genres");
        if (ga != null) for (int i = 0; i < ga.length(); i++) cg.add(ga.optString(i, "").trim());
        int shared = 0;
        for (String g : genres) if (cg.contains(g)) shared++;
        if (cg.isEmpty()) shared = Math.min(hits, genres.size());   // metas sem a lista de géneros: vale o número de catálogos em que apareceu
        double cover = genres.isEmpty() ? 0 : (double) shared / genres.size();
        int union = cg.isEmpty() ? genres.size() : genres.size() + cg.size() - shared;
        double jac = union <= 0 ? 0 : (double) shared / union;
        double s = 55 * cover + 20 * jac + (shared == genres.size() ? 10 : 0);
        int y0 = year(src), y1 = year(m);
        if (y0 > 0 && y1 > 0) s += 10 * Math.exp(-Math.abs(y0 - y1) / 8.0);
        double people = 0;
        if (overlap(names(src, "director"), names(m, "director")) > 0) people += 8;
        people += 4 * Math.min(3, overlap(names(src, "cast"), names(m, "cast"))) / 3.0;
        s += people;
        try { s += 6 * Math.max(0, Math.min(10, Double.parseDouble(m.optString("imdbRating", "0")))) / 10; } catch (NumberFormatException ignored) {}
        s += 4 * (1 - bestPos);
        return s;
    }

    /** ordena os candidatos dos catálogos (um array por género de {@code genres}, null se o pedido falhou) */
    static List<JSONObject> rank(JSONObject src, List<String> genres, List<JSONArray> catalogs) {
        String type = src.optString("type"), self = src.optString("id");
        Map<String, Cand> by = new LinkedHashMap<>();
        for (JSONArray arr : catalogs) {
            if (arr == null) continue;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject m = arr.optJSONObject(i);
                if (m == null) continue;
                String id = m.optString("id");
                if (id.isEmpty() || id.equals(self) || m.optString("poster").isEmpty()) continue;
                String t = m.optString("type", "");
                if (!t.isEmpty() && !type.isEmpty() && !t.equals(type)) continue;
                Cand c = by.get(id);
                if (c == null) { c = new Cand(); c.m = m; by.put(id, c); }
                c.hits++;
                c.bestPos = Math.min(c.bestPos, (double) i / Math.max(1, arr.length()));
            }
        }
        List<Cand> l = new ArrayList<>(by.values());
        for (Cand c : l) c.score = score(src, genres, c.m, c.hits, c.bestPos);
        Collections.sort(l, (a, b) -> Double.compare(b.score, a.score));   // ordenação estável: empate fica pela ordem de chegada
        List<JSONObject> out = new ArrayList<>();
        try {
            for (Cand c : l) {
                if (out.size() >= MAX) break;
                if (!c.m.has("type")) c.m.put("type", type);
                out.add(c.m);
            }
        } catch (Exception ignored) {}
        return out;
    }

    /** nomes dos géneros em português para mostrar (os que já vêm noutra língua ficam como estão) */
    private static final Map<String, String> PT = new HashMap<>();
    static {
        String[] kv = {"Action", "Ação", "Adventure", "Aventura", "Animation", "Animação", "Biography", "Biografia", "Comedy", "Comédia", "Crime", "Crime",
            "Documentary", "Documentário", "Drama", "Drama", "Family", "Família", "Fantasy", "Fantasia", "Film-Noir", "Film-noir", "Game-Show", "Concursos",
            "History", "História", "Horror", "Terror", "Music", "Música", "Musical", "Musical", "Mystery", "Mistério", "News", "Notícias",
            "Reality-TV", "Reality show", "Romance", "Romance", "Sci-Fi", "Ficção científica", "Science Fiction", "Ficção científica", "Short", "Curta-metragem",
            "Sport", "Desporto", "Sports", "Desporto", "Talk-Show", "Talk-show", "Thriller", "Suspense", "War", "Guerra", "Western", "Western",
            "Adult", "Adulto", "Superhero", "Super-heróis", "Kids", "Infantil", "Teen", "Adolescentes", "Anime", "Anime", "Soap", "Novela", "War & Politics", "Guerra e política",
            "Action & Adventure", "Ação e aventura", "Sci-Fi & Fantasy", "Ficção científica e fantasia", "TV Movie", "Telefilme"};
        for (int i = 0; i + 1 < kv.length; i += 2) PT.put(kv[i].toLowerCase(Locale.ROOT), kv[i + 1]);
    }

    static String genrePt(String g) {
        if (g == null) return "";
        String r = PT.get(g.trim().toLowerCase(Locale.ROOT));
        return r != null ? Idioma.t(r) : g.trim();
    }
}
