package io.github.gabrielxyz404.gabiflix.tv;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Sugestões do Início: a regra da escolha (pura). Espelho de ui/js/sugestoes-regra.js: os dois lados leem os mesmos casos em tools/sugestoes-test/casos.json. */
final class SugestoesRegra {
    private SugestoesRegra() {}

    static final int N = 5, RESERVA = 200;
    private static final int POOL = 140, POOL_MIN = 60;
    private static final long DIA_MS = 86_400_000L;

    /** 0 < x < 1, sempre o mesmo para o mesmo texto (FNV-1a baralhado) */
    static double hash(String s) {
        int h = (int) 2166136261L;
        for (int i = 0; i < s.length(); i++) { h ^= s.charAt(i); h *= 16777619; }
        h ^= h >>> 15; h *= (int) 2246822507L; h ^= h >>> 13; h *= (int) 3266489909L; h ^= h >>> 16;
        return ((h & 0xFFFFFFFFL) + 0.5) / 4294967296.0;
    }

    private static List<String> nomes(JSONObject o, String k) {
        List<String> out = new ArrayList<>();
        JSONArray a = o.optJSONArray(k);
        if (a != null) for (int i = 0; i < a.length(); i++) { String x = a.optString(i, "").trim().toLowerCase(Locale.ROOT); if (!x.isEmpty()) out.add(x); }
        return out;
    }

    private static int comum(List<String> a, List<String> b) { int n = 0; for (String x : a) if (b.contains(x)) n++; return n; }

    private static int[] gen(JSONObject o) {
        JSONArray a = o.optJSONArray("g");
        int[] r = new int[a == null ? 0 : a.length()];
        for (int i = 0; i < r.length; i++) r[i] = a.optInt(i, -1);
        return r;
    }

    private static boolean tem(int[] a, int x) { for (int y : a) if (y == x) return true; return false; }

    /** uma semente ou um candidato já lido do JSON (as contas repetem-se centenas de vezes) */
    private static final class T {
        final JSONObject m; final String id, name, type, kind; final int[] g; final List<String> d, c; double v;
        T(JSONObject m) { this.m = m; id = m.optString("id"); name = m.optString("name"); type = m.optString("type"); kind = m.optString("kind"); g = gen(m); d = nomes(m, "d"); c = nomes(m, "c"); }
    }

    private static double soma(Map<?, Double> m, Object k) { Double v = m.get(k); return v == null ? 0 : v; }

    /** a semente que melhor explica a sugestão ({name, kind}), ou null */
    private static JSONObject porque(List<T> sementes, T m) throws org.json.JSONException {
        T best = null;
        double top = 0;
        for (T s : sementes) {
            if (s.name.isEmpty() || s.id.equals(m.id)) continue;
            int d = comum(s.d, m.d), c = comum(s.c, m.c), g = 0;
            for (int x : s.g) if (tem(m.g, x)) g++;
            if (d == 0 && c == 0 && g < 2 && g < m.g.length) continue;
            double v = 4 * d + 2 * c + g + (s.type.equals(m.type) ? 0.5 : 0);
            if (v > top) { top = v; best = s; }
        }
        return best == null ? null : new JSONObject().put("name", best.name).put("kind", best.kind);
    }

    private static int prim(T x) { return x.g.length > 0 ? x.g[0] : -1; }

    private static List<T> sorteia(List<T> l, String dia, String perfil) {
        final List<T> livres = l;
        int n0 = Math.max(POOL_MIN, Math.min(POOL, (int) Math.floor(l.size() * 0.12)));
        List<T> perto = new ArrayList<>(livres.subList(0, Math.min(n0, livres.size())));
        for (String t : new String[]{"movie", "series"}) {
            int n = 0;
            for (T x : perto) if (x.type.equals(t)) n++;
            for (int i = n0; i < livres.size() && n < 20; i++) if (livres.get(i).type.equals(t)) { n++; perto.add(livres.get(i)); }
        }
        // e alguns com outro género principal, para quem só vê terror não receber cinco de terror
        Map<Integer, Integer> c = new HashMap<>();
        Integer pr = null;
        for (T x : perto) { int g = prim(x); c.put(g, (c.containsKey(g) ? c.get(g) : 0) + 1); if (pr == null || c.get(g) > c.get(pr)) pr = g; }
        int outros = 0;
        for (T x : perto) if (pr != null && prim(x) != pr) outros++;
        for (T x : livres) if (outros < 20 && pr != null && prim(x) != pr && !perto.contains(x)) { outros++; perto.add(x); }
        final Map<T, Double> k = new HashMap<>();
        for (T x : perto) k.put(x, -Math.log(hash(dia + "|" + perfil + "|" + x.id)) / Math.pow(x.v, 3));
        Collections.sort(perto, (a, b) -> Double.compare(k.get(a), k.get(b)));
        List<T> out = new ArrayList<>();
        Map<Integer, Integer> conta = new HashMap<>();
        Map<String, Integer> tipo = new HashMap<>();
        for (int[] max : new int[][]{{3, 3}, {9, 3}, {9, 9}}) for (T x : perto) {
            int g = x.g.length > 0 ? x.g[0] : -1, cg = conta.containsKey(g) ? conta.get(g) : 0, ct = tipo.containsKey(x.type) ? tipo.get(x.type) : 0;
            if (out.size() < N && !out.contains(x) && cg < max[0] && ct < max[1]) { conta.put(g, cg + 1); tipo.put(x.type, ct + 1); out.add(x); }
        }
        return out;
    }

    /** o que já foi sugerido a este perfil não volta (hist = { id: dia }); só quando a lista está quase gasta voltam os mais antigos. Devolve os ids a deixar de fora hoje */
    static List<String> jaSairam(final JSONObject hist, long hoje, int total) {
        List<String> l = new ArrayList<>();
        for (java.util.Iterator<String> i = hist.keys(); i.hasNext(); ) { String id = i.next(); if (hist.optLong(id) < hoje) l.add(id); }
        Collections.sort(l, (a, b) -> { int c = Long.compare(hist.optLong(b), hist.optLong(a)); return c != 0 ? c : a.compareTo(b); });
        return l.subList(0, Math.min(l.size(), Math.max(0, total - RESERVA)));
    }

    /** os títulos de hoje, por ordem: [{ m: candidato, porque: { name, kind } ou ausente }] */
    static List<JSONObject> escolhe(JSONArray cands, JSONArray sementes, Set<String> vistos, String perfil, long epochDia) throws org.json.JSONException {
        Set<String> fora = new HashSet<>(vistos);
        List<T> se = new ArrayList<>(), l = new ArrayList<>();
        for (int i = 0; i < sementes.length(); i++) { T s = new T(sementes.getJSONObject(i)); se.add(s); fora.add(s.id); }
        Map<Integer, Integer> freq = new HashMap<>();
        for (int i = 0; i < cands.length(); i++) {
            JSONObject o = cands.optJSONObject(i);
            if (o == null) continue;
            T t = new T(o);
            for (int g : t.g) freq.put(g, (freq.containsKey(g) ? freq.get(g) : 0) + 1);
            if (!t.id.isEmpty() && !t.name.isEmpty() && !fora.contains(t.id)) l.add(t);
        }
        int n = Math.max(1, cands.length());
        // o gosto do perfil: géneros e tipos do que viu e guardou, a mais recente com mais peso
        Map<Integer, Double> pg = new HashMap<>();
        Map<String, Double> tipos = new HashMap<>();
        tipos.put("movie", 1.0); tipos.put("series", 1.0);
        double tot = 0;
        for (int i = 0; i < se.size(); i++) {
            T s = se.get(i);
            double p = 1 / (1 + i * 0.12) * ("later".equals(s.kind) ? 1.15 : 1);
            tot += p;
            tipos.put(s.type, soma(tipos, s.type) + p);
            for (int g : s.g) pg.put(g, soma(pg, g) + p);
        }
        for (T m : l) {
            double nota = m.m.optDouble("n", 7);
            double base = 0.35 * Math.max(0, (nota == 0 || Double.isNaN(nota) ? 7 : nota) - 6.5);
            if (tot == 0) { m.v = 1 + base; continue; }
            double s = 0, pess = 0;
            for (int g : m.g) s += soma(pg, g) / tot * Math.log(1 + n / (1.0 + (freq.containsKey(g) ? freq.get(g) : 0)));
            for (T o : se) { if (comum(o.d, m.d) > 0) pess += 0.9; pess += 0.35 * Math.min(2, comum(o.c, m.c)); }
            m.v = 0.05 + s / Math.sqrt(Math.max(1, m.g.length)) + Math.min(1.8, pess) + base + 0.3 * soma(tipos, m.type) / (tipos.get("movie") + tipos.get("series"));
        }
        Collections.sort(l, (a, b) -> { int c = Double.compare(b.v, a.v); return c != 0 ? c : a.id.compareTo(b.id); });
        List<T> res = sorteia(l, dia(epochDia), perfil);
        List<JSONObject> out = new ArrayList<>();
        for (T t : res) { JSONObject o = new JSONObject().put("m", t.m), p = porque(se, t); if (p != null) o.put("porque", p); out.add(o); }
        return out;
    }

    /** o dia (UTC, como no telemóvel) em AAAA-MM-DD */
    static String dia(long epochDia) {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        return f.format(new java.util.Date(epochDia * DIA_MS));
    }

    static long hoje() { return System.currentTimeMillis() / DIA_MS; }
}
