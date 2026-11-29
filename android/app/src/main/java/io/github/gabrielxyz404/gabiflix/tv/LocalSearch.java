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
        Entry(String id, boolean series, String name, String year, String poster, int rank) {
            this.id = id; this.series = series; this.name = name; this.year = year; this.poster = poster; this.rank = rank;
            this.norm = " " + normalize(name) + " ";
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
            out.add(new Entry(r.optString(0), "s".equals(r.optString(1)), r.optString(2), r.optString(3, ""), poster, i));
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

    // ---------- carregamento (uma vez por abertura do app) ----------
    private static volatile List<Entry> loaded;
    private static volatile long loadedAt;

    /** baixa e lê o índice (fora da thread da tela). Sem internet ou sem o arquivo: lista vazia, a pesquisa segue só pelo Cinemeta */
    static List<Entry> index() {
        List<Entry> l = loaded;
        if (l != null && System.currentTimeMillis() - loadedAt < 6 * 3600_000L) return l;
        try {
            String url = Stremio.site() + "data/search-index.json?v=" + System.currentTimeMillis() / 3600000L;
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
