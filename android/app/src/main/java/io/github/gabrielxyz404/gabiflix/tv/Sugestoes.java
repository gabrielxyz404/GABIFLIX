package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.content.SharedPreferences;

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
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * As cinco sugestões do dia para o perfil em uso, a partir do que viu, do que tem a meio e do que guardou em «Mais tarde» (a mesma regra e o mesmo data/sugestoes.json do
 * telemóvel: ver ui/js/sugestoes.js). A conta faz-se aqui; o histórico não sai do aparelho. Guarda a escolha do dia, para o Início pintar logo.
 */
final class Sugestoes {
    private Sugestoes() {}

    private static final int V = 1, POR_TIPO = 14, META_MAX = 80;
    private static final String PREFS = "gf-sug", META = "gf-sug-meta";

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }
    private static String perfil() { return Perfis.id() == null ? "" : Perfis.id(); }

    /** as guardadas (de hoje ou, sem rede, as últimas); null se não há nenhumas */
    static List<JSONObject> guardadas(Context c, boolean soHoje) {
        try {
            JSONObject o = new JSONObject(prefs(c).getString(perfil(), ""));
            if (o.optInt("v") != V || soHoje && o.optLong("dia") != SugestoesRegra.hoje() || !Tr.lang().equals(o.optString("lang"))) return null;
            JSONArray a = o.getJSONArray("l");
            List<JSONObject> l = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) l.add(a.getJSONObject(i));
            return l.isEmpty() ? null : l;
        } catch (Exception e) { return null; }
    }

    /** thread de rede: as de hoje (calcula-as se ainda não há) */
    static List<JSONObject> hoje(Context c) throws Exception {
        List<JSONObject> g = guardadas(c, true);
        if (g != null) return g;
        final String p = perfil();
        final JSONArray cands = Conta.data("sugestoes").getJSONArray("t");
        Map<String, JSONObject> lib = Conta.loggedIn(c) ? Conta.library(c, Conta.LIBRARY_TTL_MS) : new HashMap<>();
        Map<String, JSONObject> por = new HashMap<>();
        for (int i = 0; i < cands.length(); i++) por.put(cands.getJSONObject(i).optString("id"), cands.getJSONObject(i));
        List<JSONObject> vistos = new ArrayList<>(), depois = new ArrayList<>();
        Set<String> fora = new HashSet<>();
        for (JSONObject it : lib.values()) {
            String id = it.optString("_id"), type = it.optString("type");
            if (!"movie".equals(type) && !"series".equals(type)) continue;
            boolean visto = SurpresaRegra.seen(it.optJSONObject("state")), guardado = !it.optBoolean("removed") && !it.optBoolean("temp");
            if (visto || guardado) fora.add(id);
            if (!id.matches("tt\\d+")) continue;
            if (visto) vistos.add(it); else if (guardado) depois.add(it);
        }
        List<JSONObject> sem = new ArrayList<>(ultimos(vistos, true));
        final Set<JSONObject> dosVistos = Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        dosVistos.addAll(sem);
        sem.addAll(ultimos(depois, false));
        Collections.sort(sem, (a, b) -> quando(b, dosVistos.contains(b)).compareTo(quando(a, dosVistos.contains(a))));
        final SharedPreferences mp = c.getSharedPreferences(META, Context.MODE_PRIVATE);
        List<Future<JSONObject>> fs = new ArrayList<>();
        for (final JSONObject it : sem) {
            final JSONObject cand = por.get(it.optString("_id"));
            fs.add(cand != null ? null : Net.SIDE.submit((Callable<JSONObject>) () -> ficha(mp, it.optString("type"), it.optString("_id"))));
        }
        JSONArray se = new JSONArray();
        for (int i = 0; i < sem.size(); i++) {
            JSONObject it = sem.get(i), m = por.get(it.optString("_id"));
            boolean nossa = m != null;
            if (m == null) try { m = fs.get(i).get(6, TimeUnit.SECONDS); } catch (Exception ignored) {}
            JSONObject s = new JSONObject().put("id", it.optString("_id")).put("type", it.optString("type")).put("kind", dosVistos.contains(it) ? "seen" : "later")
                    .put("name", nossa ? m.optString("name") : it.optString("name"));
            if (m != null) s.put("g", m.optJSONArray("g")).put("d", m.optJSONArray("d")).put("c", m.optJSONArray("c"));
            se.put(s);
        }
        JSONObject hist;   // o que já saiu neste perfil, para não se repetir
        try { hist = new JSONObject(prefs(c).getString("h-" + p, "{}")); } catch (Exception e) { hist = new JSONObject(); }
        fora.addAll(SugestoesRegra.jaSairam(hist, SugestoesRegra.hoje(), cands.length()));
        List<JSONObject> l = new ArrayList<>();
        JSONArray a = new JSONArray();
        for (JSONObject r : SugestoesRegra.escolhe(cands, se, fora, p, SugestoesRegra.hoje())) {
            JSONObject m = new JSONObject();
            for (String k : new String[]{"id", "type", "name", "npt", "poster", "background", "releaseInfo", "g", "ty"}) if (r.getJSONObject("m").has(k)) m.put(k, r.getJSONObject("m").get(k));
            if (r.has("porque")) m.put("porque", r.get("porque"));
            m.put("novo", se.length() == 0);
            l.add(m); a.put(m); hist.put(m.optString("id"), SugestoesRegra.hoje());
        }
        if (l.isEmpty()) throw new java.io.IOException("sem sugestões");
        prefs(c).edit().putString(p, new JSONObject().put("v", V).put("dia", SugestoesRegra.hoje()).put("lang", Tr.lang()).put("l", a).toString()).putString("h-" + p, hist.toString()).apply();
        return l;
    }

    private static String quando(JSONObject it, boolean visto) {
        JSONObject st = it.optJSONObject("state");
        String t = visto ? (st == null ? "" : st.optString("lastWatched")) : it.optString("_ctime");
        return t.isEmpty() ? it.optString("_mtime") : t;
    }

    private static List<JSONObject> ultimos(List<JSONObject> l, final boolean visto) {
        Collections.sort(l, (a, b) -> quando(b, visto).compareTo(quando(a, visto)));
        return l.subList(0, Math.min(POR_TIPO, l.size()));
    }

    // os géneros do Cinemeta nos números do nosso catálogo (GENRE_IDS em tools/build-catalogs.mjs)
    private static final Map<String, Integer> GEN = new HashMap<>();
    static {
        Object[][] a = {{"action", 0}, {"adventure", 0}, {"animation", 1}, {"comedy", 2}, {"crime", 3}, {"documentary", 4}, {"drama", 5}, {"family", 6}, {"fantasy", 7}, {"history", 8}, {"biography", 8},
                {"horror", 9}, {"music", 10}, {"musical", 10}, {"reality-tv", 11}, {"romance", 12}, {"sci-fi", 13}, {"science fiction", 13}, {"sport", 14}, {"thriller", 15}, {"mystery", 15}, {"war", 16}, {"western", 17}};
        for (Object[] x : a) GEN.put((String) x[0], (Integer) x[1]);
    }

    private static JSONArray lista(Object v, int max) throws Exception {
        JSONArray a = v instanceof JSONArray ? (JSONArray) v : v == null || v == JSONObject.NULL ? new JSONArray() : new JSONArray().put(v), out = new JSONArray();
        for (int i = 0; i < a.length() && i < max; i++) out.put(a.get(i));
        return out;
    }

    /** géneros e pessoas de um título que não está no nosso ficheiro (guardados no aparelho); null sem rede */
    private static JSONObject ficha(SharedPreferences mp, String type, String id) {
        try {
            String raw = mp.getString(id, null);
            if (raw != null) return new JSONObject(raw);
            JSONObject m = Conta.meta(type, id);
            JSONArray g = new JSONArray(), gs = lista(m.opt("genres") != null ? m.opt("genres") : m.opt("genre"), 20);
            Set<Integer> ja = new HashSet<>();
            for (int i = 0; i < gs.length(); i++) { Integer k = GEN.get(gs.optString(i).trim().toLowerCase(Locale.ROOT)); if (k != null && ja.add(k)) g.put(k.intValue()); }
            JSONObject s = new JSONObject().put("g", g).put("d", lista(m.opt("director"), 2)).put("c", lista(m.opt("cast"), 4));
            if (mp.getAll().size() >= META_MAX) mp.edit().clear().apply();
            mp.edit().putString(id, s.toString()).apply();
            return s;
        } catch (Exception e) { return null; }
    }
}
