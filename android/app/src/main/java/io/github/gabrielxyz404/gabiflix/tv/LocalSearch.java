package io.github.gabrielxyz404.gabiflix.tv;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Pesquisa pelo nome em português nos catálogos do próprio FramePlay (data/search-index.json, ~17 mil títulos, 1 MB).
 * O Cinemeta só conhece nomes em inglês ("Homem-Aranha", "Ataque dos Titãs" não davam nada), então a TV procura aqui primeiro e só
 * depois no Cinemeta. Sem acentos nem maiúsculas: "acao", "AÇÃO" e "ação" são a mesma coisa.
 */
final class LocalSearch {
    private LocalSearch() {}

    static final class Entry {
        final String id, name, norm, year, poster;
        final boolean series;
        final int rank;
        Entry(String id, boolean series, String name, String year, String poster, int rank) { this(id, series, name, year, poster, rank, ""); }
        /** alt: o outro nome do título (fora do português, o nome em português); a pesquisa acha por qualquer um dos dois */
        Entry(String id, boolean series, String name, String year, String poster, int rank, String alt) {
            this.id = id; this.series = series; this.name = name; this.year = year; this.poster = poster; this.rank = rank;
            this.norm = " " + normalize(name) + " " + (alt == null || alt.isEmpty() ? "" : normalize(alt) + " ");
        }
    }

    /** minúsculas, sem acentos, só letras e números separados por um espaço */
    static String normalize(String s) {
        if (s == null) return "";
        String d = Normalizer.normalize(s, Normalizer.Form.NFD);
        StringBuilder b = new StringBuilder(d.length());
        boolean space = true;
        for (int i = 0; i < d.length(); i++) {
            char c = d.charAt(i);
            if (Character.getType(c) == Character.NON_SPACING_MARK) continue;
            if (Character.isLetterOrDigit(c)) { b.append(Character.toLowerCase(c)); space = false; }
            else if (!space) { b.append(' '); space = true; }
        }
        int n = b.length();
        return n > 0 && b.charAt(n - 1) == ' ' ? b.substring(0, n - 1) : b.toString();
    }

    /** lê o arquivo do índice: {"v":1,"t":[[id,"m|s",nome,ano,capa],...]} */
    static List<Entry> parse(String json) throws Exception {
        JSONArray t = new JSONObject(json).getJSONArray("t");
        List<Entry> out = new ArrayList<>(t.length());
        for (int i = 0; i < t.length(); i++) {
            JSONArray r = t.optJSONArray(i);
            if (r == null || r.length() < 3) continue;
            String poster = r.optString(4, "");
            if (poster.startsWith("jw")) poster = "https://images.justwatch.com/poster/" + poster.substring(2) + "/s332/img";
            String en = r.optString(5, "");   // 6.º campo: nome internacional (inglês), só quando difere do português
            boolean intl = !en.isEmpty() && !"pt".equals(Tr.lang());
            out.add(new Entry(r.optString(0), "s".equals(r.optString(1)), intl ? en : r.optString(2), r.optString(3, ""), poster, i, intl ? r.optString(2) : ""));
        }
        return out;
    }

    /** 0 = o nome é exatamente isto, 1 = começa assim, 2 = cada palavra pedida começa uma palavra do nome, 3 = estão dentro do nome, -1 = não serve */
    static int score(Entry e, String q, String[] tokens) {
        String n = e.norm; // com um espaço antes e depois
        if (n.equals(" " + q + " ")) return 0;
        if (n.startsWith(" " + q)) return 1;
        boolean prefix = true, inside = true;
        for (String t : tokens) {
            if (!n.contains(" " + t)) prefix = false;
            if (!n.contains(t)) inside = false;
        }
        if (prefix) return 2;
        if (inside && q.length() >= 3) return 3;
        return -1;
    }

    /** os melhores resultados (filmes e séries misturados; a ordem do índice, que põe os populares primeiro, desempata) */
    static List<JSONObject> search(List<Entry> index, String query, int limit) {
        String q = normalize(query);
        List<JSONObject> out = new ArrayList<>();
        if (index == null || q.length() < 2) return out;
        String[] tokens = q.split(" ");
        // uma passagem: cada título vai para o balde da sua pontuação (a ordem do índice fica dentro de cada balde)
        List<List<Entry>> buckets = new ArrayList<>();
        for (int i = 0; i < 4; i++) buckets.add(new ArrayList<>());
        for (Entry e : index) {
            int sc = score(e, q, tokens);
            if (sc >= 0 && buckets.get(sc).size() < limit) buckets.get(sc).add(e);
        }
        List<Entry> hits = new ArrayList<>();
        for (List<Entry> b : buckets) for (Entry e : b) if (hits.size() < limit) hits.add(e);
        for (Entry e : hits) {
            try {
                JSONObject m = new JSONObject().put("id", e.id).put("type", e.series ? "series" : "movie").put("name", e.name);
                if (!e.poster.isEmpty()) m.put("poster", e.poster);
                if (!e.year.isEmpty()) m.put("releaseInfo", e.year);
                out.add(m);
            } catch (Exception ignored) {}
        }
        return out;
    }

    /** primeiro o que veio do índice local, depois o do Cinemeta que ainda não está na lista */
    static List<JSONObject> merge(List<JSONObject> local, List<JSONObject> remote) {
        List<JSONObject> out = new ArrayList<>(local);
        Set<String> seen = new HashSet<>();
        for (JSONObject m : local) seen.add(m.optString("id"));
        if (remote != null) for (JSONObject m : remote) if (seen.add(m.optString("id"))) out.add(m);
        return out;
    }

    // ---------- limpeza e ordem (igual ao telemóvel/Mac) ----------
    private static final java.util.regex.Pattern JUNK = java.util.regex.Pattern.compile("\\b(reactions?|reacts?|blind wave|abridged|fan film|fan edit|trailers?|teasers?|making of|behind the scenes)\\b");
    /** ids cujas capas falharam em todos os endereços: vão para o fim da pesquisa */
    static final Set<String> POSTER_FAILED = java.util.Collections.synchronizedSet(new HashSet<String>());

    /** quem mostra a pesquisa quer saber quando uma capa falha de vez (para reordenar) */
    static volatile Runnable onPosterFailed;
    static void posterFailed(String id) {
        if (POSTER_FAILED.add(id)) { Runnable r = onPosterFailed; if (r != null) r.run(); }
    }

    /** capa do índice local para este código (lista já carregada; senão nada) */
    static String indexPoster(String id) {
        List<Entry> l = loaded;
        if (l == null || id == null || id.isEmpty()) return null;
        for (Entry e : l) if (e.id.equals(id)) return e.poster.isEmpty() ? null : e.poster;
        return null;
    }

    /** lixo óbvio (Reaction, Trailer...) ou item sem ano e sem capa */
    /** filtro «Tudo · Filmes · Séries» sobre os resultados já obtidos: 0 = tudo, 1 = filmes, 2 = séries (tipo em falta conta como filme, como na ficha) */
    static List<JSONObject> byType(List<JSONObject> in, int sel) {
        if (in == null) return new ArrayList<>();
        if (sel != 1 && sel != 2) return new ArrayList<>(in);
        List<JSONObject> out = new ArrayList<>();
        for (JSONObject m : in) {
            if (m == null) continue;
            boolean series = "series".equals(m.optString("type"));
            if (sel == 2 ? series : !series) out.add(m);
        }
        return out;
    }

    static boolean isJunk(JSONObject m) {
        if (JUNK.matcher(normalize(m.optString("name"))).find()) return true;
        return yearOf(m).isEmpty() && m.optString("poster", "").isEmpty();
    }

    private static String yearOf(JSONObject m) {
        String y = m.optString("releaseInfo", "");
        if (y.isEmpty()) y = m.optString("year", "");
        return y.trim();
    }

    /**
     * Esconde o lixo (menos o que veio do índice local, que já é curado), tira repetidos (mesmo nome e ano: fica o que tem capa) e ordena:
     * nome igual ao termo primeiro, depois o resto pela ordem em que chegou, e no fim as capas que falharam.
     */
    static List<JSONObject> clean(List<JSONObject> in, String query, Set<String> localIds, Set<String> failed) {
        String q = normalize(query);
        List<JSONObject> kept = new ArrayList<>();
        java.util.Map<String, Integer> byKey = new java.util.HashMap<>();
        for (JSONObject m : in) {
            String id = m.optString("id");
            if (!localIds.contains(id) && isJunk(m)) continue;
            String y = yearOf(m);
            if (!y.isEmpty()) {
                String key = normalize(m.optString("name")) + "|" + y;
                Integer at = byKey.get(key);
                if (at != null) {
                    JSONObject o = kept.get(at);
                    if (o.optString("poster", "").isEmpty() && !m.optString("poster", "").isEmpty()) kept.set(at, m);
                    continue;
                }
                byKey.put(key, kept.size());
            }
            kept.add(m);
        }
        List<JSONObject> g0 = new ArrayList<>(), g1 = new ArrayList<>(), g2 = new ArrayList<>();
        for (JSONObject m : kept) {
            if (failed.contains(m.optString("id"))) g2.add(m);
            else if (!q.isEmpty() && normalize(m.optString("name")).equals(q)) g0.add(m);
            else g1.add(m);
        }
        g0.addAll(g1); g0.addAll(g2);
        return g0;
    }

    // ---------- carregamento (uma vez por abertura do app) ----------
    private static volatile List<Entry> loaded;
    private static volatile long loadedAt;

    /** baixa e lê o índice (fora da thread da tela). Sem internet ou sem o arquivo: lista vazia, a pesquisa segue só pelo Cinemeta */
    static List<Entry> index() {
        List<Entry> l = loaded;
        if (l != null && System.currentTimeMillis() - loadedAt < 6 * 3600_000L) return l;
        try {
            String url = Conta.site() + "data/search-index.json?v=" + System.currentTimeMillis() / 3600000L;
            l = parse(Net.get(url)); // fora do cache de texto (1 MB): o índice já fica guardado em listas
            loaded = l;
            loadedAt = System.currentTimeMillis();
            return l;
        } catch (Exception e) {
            return l != null ? l : new ArrayList<>();
        }
    }

    /** a TV abre a tela de pesquisa: aquece o índice enquanto a pessoa ainda escreve */
    static void warm() { Net.async(LocalSearch::index, (l, e) -> {}); }
}
