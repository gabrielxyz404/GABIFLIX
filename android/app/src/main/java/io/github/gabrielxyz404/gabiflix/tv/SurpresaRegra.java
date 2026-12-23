package io.github.gabrielxyz404.gabiflix.tv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** «Surpresa»: a regra da escolha (pura). Espelho de ui/js/surpresa-regra.js: os dois lados leem os mesmos casos em tools/surpresa-test/casos.json. */
final class SurpresaRegra {
    private SurpresaRegra() {}

    static final double LATER_CHANCE = 0.2;
    private static final String[] KEYS = {"genres", "cast", "director"};

    /** já visto (nem que seja um bocado): nunca volta a sair */
    static boolean seen(JSONObject st) {
        if (st == null) return false;
        String w = st.isNull("watched") ? "" : st.optString("watched", "");
        return st.optLong("timesWatched") > 0 || st.optLong("flaggedWatched") > 0 || st.optLong("timeWatched") > 0 || st.optLong("timeOffset") > 0
                || st.optLong("overallTimeWatched") > 0 || (!w.isEmpty() && !w.equals("null"));
    }

    private static Set<String> names(JSONObject m, String key) {
        Set<String> out = new LinkedHashSet<>();
        JSONArray a = m.optJSONArray(key);
        if (a != null) for (int i = 0; i < a.length(); i++) add(out, a.optString(i, ""));
        else if (!m.isNull(key)) add(out, m.optString(key, ""));
        return out;
    }

    private static void add(Set<String> s, String x) {
        String n = x.trim().toLowerCase(Locale.ROOT);
        if (!n.isEmpty()) s.add(n);
    }

    private static int shared(JSONObject a, JSONObject b, String key) {
        Set<String> other = names(b, key);
        int n = 0;
        for (String x : names(a, key)) if (other.contains(x)) n++;
        return n;
    }

    static boolean released(JSONObject m, String today) {
        String d = m.optString("released", "");
        if (d.length() >= 10) return d.substring(0, 10).compareTo(today) <= 0;
        int y = Similar.year(m), now = Integer.parseInt(today.substring(0, 4));
        if (y > 0 && y < now) return true;
        if (y > now) return false;
        return m.optDouble("imdbRating", 0) > 0;
    }

    private static double weight(Map<String, Integer> p, int n, JSONObject m) {
        double g = 0;
        int c = 0, d = 0;
        for (String x : names(m, "genres")) g += (double) count(p, "genres", x) / n;
        for (String x : names(m, "cast")) if (count(p, "cast", x) > 0) c++;
        for (String x : names(m, "director")) if (count(p, "director", x) > 0) d = 1;
        double w = 0.05 + g + 1.5 * d + 0.5 * Math.min(3, c);
        return w * w;
    }

    private static int count(Map<String, Integer> p, String key, String name) {
        Integer v = p.get(key + "|" + name);
        return v == null ? 0 : v;
    }

    private static String because(JSONArray seeds, String kind, JSONObject m) {
        String best = null;
        int top = 0;
        for (int i = 0; i < seeds.length(); i++) {
            JSONObject s = seeds.optJSONObject(i);
            if (s == null || !kind.equals(s.optString("kind")) || s.optString("id").equals(m.optString("id")) || s.optString("name").isEmpty()) continue;
            int d = shared(s, m, "director"), c = shared(s, m, "cast"), g = shared(s, m, "genres");
            if (d == 0 && c == 0 && g < 2) continue;
            int sc = 3 * d + 2 * c + g;
            if (sc > top) { top = sc; best = s.optString("name"); }
        }
        return best;
    }

    /** q = {seeds, cands, exclude, today, r1, r2} -> {id, from, seen, later}; null se não há o que escolher */
    static JSONObject pick(JSONObject q) throws JSONException {
        JSONArray seeds = q.optJSONArray("seeds"), cands = q.optJSONArray("cands"), ex = q.optJSONArray("exclude");
        if (seeds == null) seeds = new JSONArray();
        String today = q.optString("today");
        Set<String> no = new HashSet<>();
        if (ex != null) for (int i = 0; i < ex.length(); i++) no.add(ex.optString(i));
        List<JSONObject> later = new ArrayList<>(), other = new ArrayList<>();
        for (int i = 0; cands != null && i < cands.length(); i++) {
            JSONObject m = cands.optJSONObject(i);
            if (m == null || m.optString("id").isEmpty() || m.optString("name").isEmpty() || no.contains(m.optString("id")) || !released(m, today)) continue;
            no.add(m.optString("id"));
            (m.optBoolean("later") ? later : other).add(m);
        }
        boolean fromLater = !later.isEmpty() && (q.optDouble("r1") < LATER_CHANCE || other.isEmpty());
        List<JSONObject> pool = fromLater ? later : other;
        if (pool.isEmpty()) return null;
        Map<String, Integer> p = new HashMap<>();
        for (int i = 0; i < seeds.length(); i++) {
            JSONObject s = seeds.optJSONObject(i);
            if (s == null) continue;
            for (String k : KEYS) for (String x : names(s, k)) p.put(k + "|" + x, count(p, k, x) + 1);
        }
        int n = Math.max(1, seeds.length());
        double[] ws = new double[pool.size()];
        double sum = 0, acc = 0;
        for (int i = 0; i < ws.length; i++) { ws[i] = weight(p, n, pool.get(i)); sum += ws[i]; }
        int i;
        for (i = 0; i < ws.length - 1; i++) { acc += ws[i]; if (q.optDouble("r2") * sum < acc) break; }
        JSONObject m = pool.get(i);
        String seenName = because(seeds, "seen", m), laterName = fromLater ? null : because(seeds, "later", m);
        return new JSONObject().put("id", m.optString("id")).put("from", fromLater ? "later" : seeds.length() > 0 ? "history" : "popular")
                .put("seen", seenName == null ? JSONObject.NULL : seenName).put("later", laterName == null ? JSONObject.NULL : laterName);
    }
}
