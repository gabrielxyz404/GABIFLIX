package io.github.gabrielxyz404.gabiflix.tv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.Collator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * As regras do Mais Tarde (a lista de desejos), sem ecrã e sem rede, para a prova na JVM. São as mesmas da página web (ui/js/v-library.js):
 * só filmes e séries que não foram removidos; "visto" = filme com contador ou marca, série só quando foi marcada como vista (ter um episódio visto não faz a série "vista");
 * filtros por tipo e por estado; três ordens; "Novo episódio" = um episódio que saiu nos últimos 21 dias e que ainda não chegaste a ver.
 */
final class LibraryModel {
    private LibraryModel() {}

    static final int SORT_RECENT = 0, SORT_AZ = 1, SORT_YEAR = 2;
    static final String[] SORT_LABELS = {"Adicionados há pouco", "A–Z", "Ano"};
    static final int ALL = 0, MOVIE = 1, SERIES = 2;      // tipo
    static final int ANY = 0, TODO = 1, SEEN = 2;         // estado
    static final long DAY_MS = 86_400_000L;
    static final int NEW_DAYS = 21;

    /** o título em português, o ano e a capa do índice de títulos (data/search-index.json); null se o código não está lá */
    interface Titles { String[] lookup(String id); }
    /** os episódios recentes de uma série ([[temporada, episódio, "aaaa-mm-dd"], ...]); null se ainda não se sabe */
    interface NewEps { JSONArray recent(String id); }

    static final class Row {
        final JSONObject item;
        final String id, type, title, year, poster;
        final boolean seen, newEp;
        final long added;
        Row(JSONObject item, String title, String year, String poster, boolean seen, boolean newEp) {
            this.item = item; this.id = item.optString("_id"); this.type = item.optString("type");
            this.title = title; this.year = year; this.poster = poster; this.seen = seen; this.newEp = newEp;
            this.added = parseIso(item.optString("_ctime", item.optString("_mtime", "")));
        }
        /** o que o cartão mostra mudou? */
        boolean same(Row o) {
            return o != null && id.equals(o.id) && title.equals(o.title) && year.equals(o.year) && poster.equals(o.poster) && seen == o.seen && newEp == o.newEp;
        }
        /** "2022 · Filme" */
        String meta() { return (year.isEmpty() ? "" : year + " · ") + ("series".equals(type) ? "Série" : "Filme"); }
    }

    static boolean listable(JSONObject it) {
        if (it == null || it.optBoolean("removed")) return false;
        String t = it.optString("type");
        return "movie".equals(t) || "series".equals(t);
    }

    static boolean isSeen(JSONObject it) {
        JSONObject s = it.optJSONObject("state");
        if (s == null) return false;
        if ("series".equals(it.optString("type"))) return s.optInt("flaggedWatched") > 0;
        return s.optInt("timesWatched") > 0 || s.optInt("flaggedWatched") > 0;
    }

    /** "tt123:2:5" -> {2, 5}; null se não for um episódio */
    static int[] parseVid(String v) {
        if (v == null || v.isEmpty() || "null".equals(v)) return null;
        String[] p = v.split(":");
        if (p.length < 3) return null;
        try { return new int[]{Integer.parseInt(p[p.length - 2]), Integer.parseInt(p[p.length - 1])}; } catch (NumberFormatException e) { return null; }
    }

    /** só se pede a ficha das séries que já começaste ou marcaste */
    static boolean started(JSONObject it) {
        JSONObject s = it.optJSONObject("state");
        if (s == null) return false;
        return parseVid(s.optString("video_id", "")) != null || s.optInt("timesWatched") > 0 || s.optInt("flaggedWatched") > 0;
    }

    static String isoDay(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(ms));
    }

    static String nowIso() {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date());
    }

    static long parseIso(String s) {
        if (s == null || s.length() < 10) return 0;
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date d = f.parse(s.substring(0, 10));
            long base = d == null ? 0 : d.getTime();
            if (s.length() >= 19 && s.charAt(10) == 'T') {   // hh:mm:ss, para ordenar os do mesmo dia
                base += Integer.parseInt(s.substring(11, 13)) * 3_600_000L + Integer.parseInt(s.substring(14, 16)) * 60_000L + Integer.parseInt(s.substring(17, 19)) * 1000L;
            }
            return base;
        } catch (Exception e) { return 0; }
    }

    /** dos vídeos da ficha, os episódios (temporada > 0) que saíram nos últimos 30 dias: [[s, e, "aaaa-mm-dd"], ...] */
    static JSONArray recentEps(JSONArray videos, long nowMs) {
        JSONArray out = new JSONArray();
        if (videos == null) return out;
        String today = isoDay(nowMs), from = isoDay(nowMs - 30 * DAY_MS);
        for (int i = 0; i < videos.length(); i++) {
            JSONObject v = videos.optJSONObject(i);
            if (v == null) continue;
            int s = v.optInt("season", 0), e = v.has("episode") ? v.optInt("episode", -1) : v.optInt("number", -1);
            String rel = v.optString("released", v.optString("firstAired", ""));
            rel = rel.length() >= 10 ? rel.substring(0, 10) : "";
            if (s > 0 && e >= 0 && !rel.isEmpty() && rel.compareTo(today) <= 0 && rel.compareTo(from) >= 0) {
                try { out.put(new JSONArray().put(s).put(e).put(rel)); } catch (JSONException ignored) {}
            }
        }
        return out;
    }

    static boolean hasNew(JSONObject it, JSONArray recent, long nowMs) {
        if (!"series".equals(it.optString("type")) || recent == null || !started(it)) return false;
        JSONObject s = it.optJSONObject("state");
        int[] ptr = parseVid(s.optString("video_id", ""));
        String lw = s.optString("lastWatched", ""), lwDay = lw.length() >= 10 ? lw.substring(0, 10) : "", lim = isoDay(nowMs - NEW_DAYS * DAY_MS);
        boolean flagged = s.optInt("flaggedWatched") > 0, played = s.optInt("timesWatched") > 0 || flagged;
        long off = s.optLong("timeOffset");
        for (int i = 0; i < recent.length(); i++) {
            JSONArray x = recent.optJSONArray(i);
            if (x == null || x.length() < 3) continue;
            int es = x.optInt(0), ee = x.optInt(1);
            String rel = x.optString(2);
            if (rel.compareTo(lim) < 0) continue;
            if (flagged && !lwDay.isEmpty() && rel.compareTo(lwDay) <= 0) continue;   // já marcaste a série como vista depois de ele sair
            if (ptr != null) {
                int c = es != ptr[0] ? es - ptr[0] : ee - ptr[1];
                if (c > 0 || (c == 0 && off > 0 && off < 5000)) return true;
            } else if (played && (lwDay.isEmpty() || rel.compareTo(lwDay) > 0)) return true;
        }
        return false;
    }

    private static String strip(String s) {
        int i = 0;
        while (i < s.length() && !Character.isLetterOrDigit(s.charAt(i))) i++;
        return s.substring(i);
    }

    /** as linhas para o ecrã: filtradas por tipo e estado e ordenadas */
    static List<Row> rows(Collection<JSONObject> lib, Titles titles, NewEps ne, int type, int status, int sort, long nowMs) {
        List<Row> out = new ArrayList<>();
        for (JSONObject it : lib) {
            if (!listable(it)) continue;
            boolean seen = isSeen(it);
            if (type == MOVIE && !"movie".equals(it.optString("type"))) continue;
            if (type == SERIES && !"series".equals(it.optString("type"))) continue;
            if (status == TODO && seen) continue;
            if (status == SEEN && !seen) continue;
            out.add(row(it, titles, ne, nowMs));
        }
        final Collator coll = Collator.getInstance(new Locale("pt", "PT"));
        coll.setStrength(Collator.PRIMARY);
        final int[] pos = {0};
        final java.util.IdentityHashMap<Row, Integer> order = new java.util.IdentityHashMap<>();
        for (Row r : out) order.put(r, pos[0]++);
        Comparator<Row> cmp;
        if (sort == SORT_AZ) cmp = (a, b) -> coll.compare(strip(a.title), strip(b.title));
        else if (sort == SORT_YEAR) cmp = (a, b) -> {
            int ya = year(a), yb = year(b);
            if ((ya == 0) != (yb == 0)) return ya == 0 ? 1 : -1;
            if (ya != yb) return yb - ya;
            return coll.compare(strip(a.title), strip(b.title));
        };
        else cmp = (a, b) -> Long.compare(b.added, a.added);
        Collections.sort(out, (a, b) -> { int c = cmp.compare(a, b); return c != 0 ? c : order.get(a) - order.get(b); });
        return out;
    }

    private static int year(Row r) { try { return r.year.length() >= 4 ? Integer.parseInt(r.year.substring(0, 4)) : 0; } catch (NumberFormatException e) { return 0; } }

    static Row row(JSONObject it, Titles titles, NewEps ne, long nowMs) {
        String[] t = titles == null ? null : titles.lookup(it.optString("_id"));
        String title = t != null && t[0] != null && !t[0].isEmpty() ? t[0] : it.optString("name", it.optString("_id"));
        String year = t != null && t[1] != null && t[1].matches("\\d{4}.*") ? t[1].substring(0, 4) : "";
        String poster = !it.optString("poster", "").isEmpty() ? it.optString("poster") : (t != null && t[2] != null ? t[2] : "");
        boolean nw = ne != null && hasNew(it, ne.recent(it.optString("_id")), nowMs);
        return new Row(it, title, year, poster, isSeen(it), nw);
    }

    /** {tudo, filmes, séries, por ver, vistos}: os de tipo contam dentro do estado escolhido e os de estado dentro do tipo escolhido */
    static int[] counts(Collection<JSONObject> lib, int type, int status) {
        int[] c = new int[5];
        for (JSONObject it : lib) {
            if (!listable(it)) continue;
            boolean seen = isSeen(it), movie = "movie".equals(it.optString("type"));
            if (status == ANY || (status == SEEN) == seen) { c[0]++; c[movie ? 1 : 2]++; }
            if (type == ALL || (type == MOVIE) == movie) c[seen ? 4 : 3]++;
        }
        return c;
    }

    /** marcar como visto (filme: contador; série: marca de vista) ou como por ver */
    static void setSeen(JSONObject it, boolean on, String now) throws JSONException {
        JSONObject st = it.optJSONObject("state");
        if (st == null) { st = new JSONObject(); it.put("state", st); }
        if (on) { st.put("lastWatched", now).put("timeOffset", 0).put("timesWatched", Math.max(1, st.optInt("timesWatched"))).put("flaggedWatched", 1); }
        else { st.put("timesWatched", 0).put("flaggedWatched", 0); }
    }

    /** tirar da lista (o que já tem tempo parado continua no Continuar a ver) ou repor */
    static void setRemoved(JSONObject it, boolean removed) throws JSONException {
        JSONObject st = it.optJSONObject("state");
        it.put("removed", removed);
        it.put("temp", removed && st != null && st.optLong("timeOffset") > 0);
    }
}
