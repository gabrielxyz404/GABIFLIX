package io.github.gabrielxyz404.gabiflix.tv;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Pesquisa pelo nome, em qualquer língua, nos catálogos do próprio FramePlay (data/search-index.json, ~17 mil títulos; data/pesquisa-nomes.json, os nomes nas outras línguas).
 * O Cinemeta só conhece nomes em inglês ("Homem-Aranha", "Ataque dos Titãs" não davam nada), então a TV procura aqui primeiro e só
 * depois no Cinemeta. Sem acentos nem maiúsculas: "acao", "AÇÃO" e "ação" são a mesma coisa.
 */
final class LocalSearch {
    private LocalSearch() {}

    static final class Entry {
        final String id, name, norm, year, poster;
        final boolean series;
        final int rank;
        /** normalizados: o nome português, o inglês (o mesmo, se não há outro) e «português|inglês|brasileiro»; extra: «|nome|nome|» nas outras línguas */
        final String pt, en, names;
        volatile String extra = "";
        Entry(String id, boolean series, String name, String year, String poster, int rank) { this(id, series, name, year, poster, rank, "", "", ""); }
        /** name: o que se mostra; pt, en, br: os três nomes do índice (a pesquisa acha por qualquer um) */
        Entry(String id, boolean series, String name, String year, String poster, int rank, String pt, String en, String br) {
            this.id = id; this.series = series; this.name = name; this.year = year; this.poster = poster; this.rank = rank;
            String p = normalize(pt.isEmpty() ? name : pt), e = normalize(en), b = normalize(br);
            this.pt = p; this.en = e.isEmpty() ? p : e;
            this.norm = " " + p + " " + (e.isEmpty() ? "" : e + " ") + (b.isEmpty() ? "" : b + " ");
            this.names = p + "|" + e + "|" + b;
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
            out.add(new Entry(r.optString(0), "s".equals(r.optString(1)), intl ? en : r.optString(2), r.optString(3, ""), poster, i, r.optString(2), en, r.optString(6, "")));   // 7.º campo: o nome do Brasil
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

    /** os termos do que se escreveu, os mesmos em qualquer língua */
    static PesquisaRegra.Termos termos(List<Entry> index, String query) { return PesquisaRegra.termos(normalize(query), index == null ? new ArrayList<Entry>() : index, grupos); }

    static List<JSONObject> search(List<Entry> index, String query, int limit) { return search(index, query, limit, termos(index, query)); }

    /** os melhores resultados; com ano no termo («a besta 2022»), os do termo inteiro e depois os do nome sem o ano */
    static List<JSONObject> search(List<Entry> index, String query, int limit, PesquisaRegra.Termos t) {
        List<JSONObject> out = search1(index, t, limit);
        String[] sp = splitYear(query);
        if (!sp[1].isEmpty()) {
            Set<String> seen = new HashSet<>();
            for (JSONObject m : out) seen.add(m.optString("id"));
            for (JSONObject m : search1(index, termos(index, sp[0]), limit)) if (out.size() < limit && seen.add(m.optString("id"))) out.add(m);
        }
        return out;
    }

    /** filmes e séries misturados; todos os nomes de cada um vão em «alt», para o nome igual contar em qualquer língua */
    private static List<JSONObject> search1(List<Entry> index, PesquisaRegra.Termos t, int limit) {
        List<JSONObject> out = new ArrayList<>();
        if (index == null) return out;
        int pos = 0;
        for (Entry e : PesquisaRegra.procurar(index, t, limit)) {
            try {
                JSONObject m = new JSONObject().put("rr", 1.0 / (1 + pos++)).put("id", e.id).put("type", e.series ? "series" : "movie").put("name", e.name);
                StringBuilder alt = new StringBuilder();
                for (String x : (e.names + "|" + e.extra).split("\\|")) if (!x.isEmpty()) alt.append(alt.length() > 0 ? "|" : "").append(x);
                m.put("alt", alt.toString());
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
    static List<JSONObject> clean(List<JSONObject> in, String query, Set<String> localIds, Set<String> failed) { return clean(in, query, localIds, failed, null); }

    /** os nomes que contam como iguais ao que se escreveu: ele próprio e os termos nas outras línguas */
    private static Set<String> keys(String name, PesquisaRegra.Termos t) {
        Set<String> k = new HashSet<>();
        k.add(nkey(name));
        if (t != null) for (String x : t.local) k.add(nkey(x));
        k.remove("");
        return k;
    }

    static List<JSONObject> clean(List<JSONObject> in, String query, Set<String> localIds, Set<String> failed, PesquisaRegra.Termos t) {
        String[] sp = splitYear(query);
        String year = sp[1];
        Set<String> q = keys(sp[0], t);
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
            boolean ex = named(m, q), ym = !year.isEmpty() && yearOf(m).startsWith(year);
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
    private static boolean named(JSONObject m, Set<String> q) {
        if (q.contains(nkey(baseName(m)))) return true;
        String alt = m.optString("alt");
        if (alt.isEmpty()) return false;
        for (String a : alt.split("\\|")) if (q.contains(nkey(a))) return true;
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

    // ---------- pesquisa por ator ou realizador (a mesma regra de ui/js/v-search.js: personIn e a secção em collect) ----------
    static final class Person {
        String name, photo = "";
        boolean director, clear, full;
        final List<JSONObject> items = new ArrayList<>();
    }

    private static final class Who {
        String name, photo = "";
        int n, dirs;
        final Set<String> ids = new HashSet<>();
        final List<JSONObject> items = new ArrayList<>();
    }

    private static final java.util.regex.Pattern SELF = java.util.regex.Pattern.compile("^(self|himself|herself)\\b|\\(self\\)", java.util.regex.Pattern.CASE_INSENSITIVE);

    private static String imdbOf(JSONObject m) {
        String a = m.optString("imdb_id"), b = m.optString("id");
        return a.matches("tt\\d+") ? a : b.matches("tt\\d+") ? b : "";
    }

    private static boolean nameHas(String name, String[] tokens) {
        String[] w = normalize(name).split(" ");
        for (int i = 0; i < tokens.length; i++) {
            boolean ok = false;
            for (String x : w) if (x.equals(tokens[i]) || (i == tokens.length - 1 && tokens[i].length() >= 4 && x.startsWith(tokens[i]))) ok = true;
            if (!ok) return false;
        }
        return true;
    }

    /** o título tem alguma das palavras do termo (ou começa por ela, com 4+ letras: «Pascale») */
    static boolean titleHas(String name, String[] tokens) {
        for (String x : normalize(name).split(" ")) for (String t : tokens) if (x.equals(t) || (t.length() >= 4 && x.startsWith(t))) return true;
        return false;
    }

    private static JSONObject item(String id, JSONObject m) {
        try {
            String year = m.optString("releaseInfo", "");
            return new JSONObject().put("id", id).put("type", m.optString("type")).put("name", m.optString("name")).put("poster", m.optString("poster", ""))
                    .put("releaseInfo", year.isEmpty() ? m.optString("year", "") : year);
        } catch (Exception e) { return new JSONObject(); }
    }

    private static void credit(java.util.Map<String, Who> who, JSONObject m, String id, String[] tokens, Object p, boolean dir) {
        JSONObject o = p instanceof JSONObject ? (JSONObject) p : null;
        String name = (o != null ? o.optString("name") : p instanceof String ? (String) p : "").trim();
        if (name.isEmpty() || !nameHas(name, tokens)) return;
        String k = normalize(name);
        Who e = who.get(k);
        if (e == null) { e = new Who(); e.name = name; who.put(k, e); }
        if (e.photo.isEmpty() && o != null && o.optString("photo").startsWith("https://")) e.photo = o.optString("photo");
        if (!e.ids.add(id)) return;
        e.n++; if (dir) e.dirs++;
        JSONObject it = item(id, m);
        if (o != null && SELF.matcher(o.optString("character")).find()) try { it.put("self", true); } catch (Exception ignored) {}
        e.items.add(it);
    }

    /** a pessoa do termo, pelas respostas inteiras do addon TMDB; null se o termo não é o nome de ninguém (ou não há certeza) */
    static Person person(List<JSONObject> raws, String q) {
        String nq = normalize(q);
        if (nq.length() < 3 || raws == null) return null;
        String[] tokens = nq.split(" ");
        java.util.Map<String, Who> who = new java.util.LinkedHashMap<>();
        for (JSONObject m : raws) {
            String id = imdbOf(m);
            if (id.isEmpty() || isJunk(m)) continue;
            JSONObject ex = m.optJSONObject("app_extras");
            JSONArray cast = ex == null ? null : ex.optJSONArray("cast"), dirs = ex == null ? null : ex.optJSONArray("directors");
            for (int i = 0; cast != null && i < cast.length(); i++) credit(who, m, id, tokens, cast.opt(i), false);
            for (int i = 0; dirs != null && i < dirs.length(); i++) credit(who, m, id, tokens, dirs.opt(i), true);
            Object d = m.opt("director");
            if (d instanceof JSONArray) for (int i = 0; i < ((JSONArray) d).length(); i++) credit(who, m, id, tokens, ((JSONArray) d).opt(i), true);
            else credit(who, m, id, tokens, d, true);
        }
        Who best = null;
        for (java.util.Map.Entry<String, Who> x : who.entrySet()) {
            Who e = x.getValue();
            if (e.n >= 3 || (x.getKey().equals(nq) && tokens.length > 1)) if (best == null || e.n > best.n) best = e;
        }
        if (best == null) return null;
        Person p = new Person();
        p.name = best.name; p.photo = best.photo; p.director = best.dirs * 2 > best.n;
        p.full = tokens.length > 1 && normalize(best.name).equals(nq);
        p.clear = best.n >= 3;
        for (Who e : who.values()) if (e != best && e.n * 2 > best.n) p.clear = false;
        p.items.addAll(best.items);
        if (p.clear) {   // filmografia sem a pessoa no elenco do resultado: o que não tem nenhuma das palavras no título, em nenhuma língua
            Set<String> named = new HashSet<>();
            for (JSONObject m : raws) if (titleHas(m.optString("name"), tokens)) named.add(imdbOf(m));
            for (JSONObject m : raws) {
                String id = imdbOf(m);
                if (!id.isEmpty() && !named.contains(id) && !isJunk(m) && best.ids.add(id)) p.items.add(item(id, m));
            }
        }
        return p;
    }

    /** o que vai para os resultados por título e o que vai para a secção da pessoa */
    static final class Split {
        List<JSONObject> titles, with = new ArrayList<>();
        boolean personFirst;
    }

    private static boolean byTitle(JSONObject m, String[] tokens) {
        if (titleHas(baseName(m), tokens)) return true;
        for (String a : m.optString("alt").split("\\|")) if (!a.isEmpty() && titleHas(a, tokens)) return true;
        return false;
    }

    /** {@code list}: os resultados já limpos ({@link #clean}); {@code cine}: os do Cinemeta (pode ser null) */
    static Split split(Person p, List<JSONObject> list, List<JSONObject> cine, Set<String> localIds, String q) { return split(p, list, cine, localIds, q, null); }

    static Split split(Person p, List<JSONObject> list, List<JSONObject> cine, Set<String> localIds, String q, PesquisaRegra.Termos t) {
        Split s = new Split();
        s.titles = new ArrayList<>(list);
        if (p == null) return s;
        String name = splitYear(q)[0];
        Set<String> key = keys(name, t);
        String[] tokens = normalize(name).split(" ");
        java.util.Map<String, JSONObject> byId = new java.util.HashMap<>();
        for (JSONObject m : list) byId.put(m.optString("id"), m);
        List<JSONObject> with = new ArrayList<>();
        Set<String> in = new HashSet<>();
        for (JSONObject m : p.items) {
            JSONObject have = byId.get(m.optString("id"));
            JSONObject use = have != null ? have : m;
            if (have != null && m.optBoolean("self")) try { use = new JSONObject(have.toString()).put("self", true); } catch (Exception ignored) {}
            with.add(use); in.add(m.optString("id"));
        }
        // ordenação estável: «no próprio papel» no fim, os mais populares primeiro, depois a ordem do TMDB
        java.util.Collections.sort(with, (a, b) -> a.optBoolean("self") != b.optBoolean("self") ? (a.optBoolean("self") ? 1 : -1) : Double.compare(b.optDouble("rr", 0), a.optDouble("rr", 0)));
        if (p.clear && cine != null) for (JSONObject c : cine) {
            JSONObject m = byId.get(c.optString("id"));
            if (m != null && !in.contains(m.optString("id")) && !localIds.contains(m.optString("id")) && !byTitle(m, tokens)) { in.add(m.optString("id")); with.add(m); }
        }
        boolean titleFirst = false;
        for (JSONObject m : list) if (named(m, key) || (!p.full && byTitle(m, tokens))) titleFirst = true;
        List<JSONObject> first = new ArrayList<>(), rest = new ArrayList<>();
        Set<String> shown = new HashSet<>();
        for (JSONObject m : list) {
            if (in.contains(m.optString("id")) && !named(m, key)) continue;
            (byTitle(m, tokens) ? first : rest).add(m);
            shown.add(m.optString("id"));
        }
        first.addAll(rest);
        s.titles = first;
        for (JSONObject m : with) if (!shown.contains(m.optString("id"))) s.with.add(m);
        s.personFirst = !s.with.isEmpty() && (!titleFirst || s.titles.isEmpty());
        return s;
    }

    // ---------- carregamento (uma vez por abertura do app) ----------
    private static volatile PesquisaRegra.Grupos grupos = new PesquisaRegra.Grupos();

    private static List<String> lista(JSONArray a) {
        List<String> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) if (!a.optString(i).isEmpty()) out.add(a.optString(i));
        return out;
    }

    /** data/pesquisa-nomes.json: os nomes nas outras línguas (para cada título do índice) e as sagas */
    static void nomes(List<Entry> index, String json) throws Exception {
        JSONObject d = new JSONObject(json), n = d.getJSONObject("n");
        for (Entry e : index) { String x = n.optString(e.id, ""); if (!x.isEmpty()) e.extra = "|" + x + "|"; }
        PesquisaRegra.Grupos g = new PesquisaRegra.Grupos();
        JSONArray a = d.getJSONArray("g");
        for (int i = 0; i < a.length(); i++) { JSONArray r = a.optJSONArray(i); if (r != null) g.junta(lista(r.optJSONArray(0)), lista(r.optJSONArray(1)), lista(r.optJSONArray(2))); }
        grupos = g;
    }

    private static volatile List<Entry> loaded;
    private static volatile long loadedAt;

    /** baixa e lê o índice (fora da thread da tela). Sem internet ou sem o arquivo: lista vazia, a pesquisa segue só pelo Cinemeta */
    static List<Entry> index() {
        List<Entry> l = loaded;
        if (l != null && System.currentTimeMillis() - loadedAt < 6 * 3600_000L) return l;
        try {
            String url = Conta.site() + "data/search-index.json?v=" + System.currentTimeMillis() / 3600000L;
            l = parse(Net.get(url)); // fora do cache de texto (1 MB): o índice já fica guardado em listas
            try { nomes(l, Net.get(Conta.site() + "data/pesquisa-nomes.json?v=" + System.currentTimeMillis() / 3600000L)); } catch (Exception ignored) {}   // sem ele pesquisa-se só em português e inglês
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
