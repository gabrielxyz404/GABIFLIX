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

    private static final java.util.regex.Pattern YEAR_END = java.util.regex.Pattern.compile("^(.+?)\\s+((?:19|20)\\d\\d)$"), YEAR_START = java.util.regex.Pattern.compile("^((?:19|20)\\d\\d)\\s+(.+)$");

    /** «a besta 2022» / «2022 a besta»: {nome, ano} (ano vazio se o termo não traz um); o ano desambigua, os catálogos por nome não o entendem */
    static String[] splitYear(String q) {
        String t = q == null ? "" : q.trim();
        java.util.regex.Matcher a = YEAR_END.matcher(t);
        if (a.matches()) return new String[]{a.group(1), a.group(2)};
        java.util.regex.Matcher b = YEAR_START.matcher(t);
        if (b.matches()) return new String[]{b.group(2), b.group(1)};
        return new String[]{t, ""};
    }

    /** os melhores resultados; com ano no termo («a besta 2022»), os do termo inteiro e depois os do nome sem o ano */
    static List<JSONObject> search(List<Entry> index, String query, int limit) {
        List<JSONObject> out = search1(index, query, limit);
        String[] sp = splitYear(query);
        if (!sp[1].isEmpty()) {
            Set<String> seen = new HashSet<>();
            for (JSONObject m : out) seen.add(m.optString("id"));
            for (JSONObject m : search1(index, sp[0], limit)) if (out.size() < limit && seen.add(m.optString("id"))) out.add(m);
        }
        return out;
    }

    /** os melhores resultados (filmes e séries misturados; a ordem do índice, que põe os populares primeiro, desempata) */
    private static List<JSONObject> search1(List<Entry> index, String query, int limit) {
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
        int pos = 0;
        for (Entry e : hits) {
            try {
                JSONObject m = new JSONObject().put("rr", 1.0 / (1 + pos++)).put("id", e.id).put("type", e.series ? "series" : "movie").put("name", e.name);
                if (!e.poster.isEmpty()) m.put("poster", e.poster);
                if (!e.year.isEmpty()) m.put("releaseInfo", e.year);
                out.add(m);
            } catch (Exception ignored) {}
        }
        return out;
    }

    /**
     * primeiro o que veio do índice local, depois o do Cinemeta que ainda não está na lista. O código repetido não entra, mas o seu nome fica em «alt» no que já lá estava
     * («Beast» do Cinemeta e «A Besta» do TMDB são o mesmo filme): quem escreve qualquer dos dois encontra-o como nome igual.
     */
    static List<JSONObject> merge(List<JSONObject> local, List<JSONObject> remote) {
        List<JSONObject> out = new ArrayList<>(local);
        java.util.Map<String, Integer> at = new java.util.HashMap<>();
        for (int i = 0; i < out.size(); i++) at.put(out.get(i).optString("id"), i);
        if (remote != null) for (JSONObject m : remote) {
            String id = m.optString("id");
            Integer i = at.get(id);
            if (i == null) { at.put(id, out.size()); out.add(m); continue; }
            String n = m.optString("name"), cur = out.get(i).optString("alt");
            boolean newName = !(n.isEmpty() || n.equals(out.get(i).optString("name")) || ("|" + cur + "|").contains("|" + n + "|"));
            try {
                JSONObject c = new JSONObject(out.get(i).toString());
                c.put("rr", c.optDouble("rr", 0) + m.optDouble("rr", 0));   // a mesma obra em várias fontes: mais popular
                if (newName) c.put("alt", cur.isEmpty() ? n : cur + "|" + n);
                out.set(i, c);
            } catch (Exception ignored) {}
        }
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
        String[] sp = splitYear(query);
        String q = nkey(sp[0]), year = sp[1];
        List<JSONObject> kept = new ArrayList<>();
        java.util.Map<String, Integer> byKey = new java.util.HashMap<>();
        for (JSONObject m : in) {
            String id = m.optString("id");
            if (!localIds.contains(id) && isJunk(m)) continue;
            String y = yearOf(m);
            if (!y.isEmpty()) {
                String key = normalize(baseName(m)) + "|" + y;
                Integer at = byKey.get(key);
                if (at != null) {
                    JSONObject o = kept.get(at);
                    boolean op = !o.optString("poster", "").isEmpty(), mp = !m.optString("poster", "").isEmpty();
                    if (!op && mp) { kept.set(at, m); continue; }
                    if (!(op && mp)) continue;   // com capa nos dois são títulos diferentes (há dois «Beast» de 2022): ficam os dois
                } else byKey.put(key, kept.size());
            }
            kept.add(m);
        }
        // grupos: 0 = nome igual (e do ano pedido, se houver), 1 = do ano pedido, 2 = nome igual, 3 = o resto, 4 = capa falhada
        List<List<JSONObject>> g = new ArrayList<>();
        for (int i = 0; i < 5; i++) g.add(new ArrayList<JSONObject>());
        for (JSONObject m : kept) {
            boolean ex = !q.isEmpty() && named(m, q), ym = !year.isEmpty() && yearOf(m).startsWith(year);
            int n = failed.contains(m.optString("id")) ? 4 : ex && (ym || year.isEmpty()) ? 0 : ym ? 1 : ex ? 2 : 3;
            g.get(n).add(m);
        }
        List<JSONObject> out = new ArrayList<>();
        for (List<JSONObject> l : g) {
            // dentro do grupo, o mais popular primeiro (soma de 1/posição nas listas de cada fonte); a ordem de chegada desempata (a ordenação é estável)
            java.util.Collections.sort(l, (a, b) -> Double.compare(b.optDouble("rr", 0), a.optDouble("rr", 0)));
            out.addAll(l);
        }
        return label(out);
    }

    private static final Set<String> ART = new HashSet<>(java.util.Arrays.asList("a", "o", "as", "os", "um", "uma", "the", "an", "el", "la", "le", "les", "los", "las", "l", "der", "die", "das"));

    /** chave de comparação de títulos: sem acentos, maiúsculas, pontuação nem artigo inicial («A Besta» = «besta», «The Godfather» = «godfather») */
    static String nkey(String s) {
        String n = normalize(s);
        int sp = n.indexOf(' ');
        return sp > 0 && ART.contains(n.substring(0, sp)) ? n.substring(sp + 1) : n;
    }

    /** o nome (ou um dos outros nomes do mesmo código) é exatamente o termo */
    private static boolean named(JSONObject m, String q) {
        if (nkey(baseName(m)).equals(q)) return true;
        String alt = m.optString("alt");
        if (alt.isEmpty()) return false;
        for (String a : alt.split("\\|")) if (nkey(a).equals(q)) return true;
        return false;
    }

    /** o nome sem o ano que o rótulo possa ter acrescentado */
    private static String baseName(JSONObject m) { return m.optString("nameBase", m.optString("name")); }

    /** dois títulos com o mesmo nome («A Besta» 2022 e 2024): o ano vai junto ao nome para se distinguirem; sem repetição volta o nome simples */
    private static List<JSONObject> label(List<JSONObject> in) {
        java.util.Map<String, Integer> cnt = new java.util.HashMap<>();
        for (JSONObject m : in) { String k = normalize(baseName(m)); Integer c = cnt.get(k); cnt.put(k, c == null ? 1 : c + 1); }
        List<JSONObject> out = new ArrayList<>(in.size());
        for (JSONObject m : in) {
            String base = baseName(m), y = yearOf(m);
            y = y.length() >= 4 && y.substring(0, 4).matches("\\d{4}") ? y.substring(0, 4) : "";
            String want = cnt.get(normalize(base)) > 1 && !y.isEmpty() ? base + " (" + y + ")" : base;
            if (want.equals(m.optString("name"))) { out.add(m); continue; }
            try {
                JSONObject c = new JSONObject(m.toString());
                if (want.equals(base)) c.remove("nameBase"); else c.put("nameBase", base);
                c.put("name", want);
                out.add(c);
            } catch (Exception e) { out.add(m); }
        }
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
