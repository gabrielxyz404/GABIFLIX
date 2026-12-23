package io.github.gabrielxyz404.gabiflix.tv;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * O selo das capas: os episódios vistos da temporada em que a pessoa vai (a de «cur», o próximo a ver; sem isso a do último visto, ou a 1.ª). Só estreados, sem especiais.
 * A mesma regra de ui/js/continuar.js seasonProgress (casos partilhados em tools/continuar-netflix-test/progresso-casos.json).
 */
final class SeriesProgress {
    private SeriesProgress() {}

    /** {temporada, vistos, total}, ou null se não há nada a mostrar */
    static int[] of(JSONArray videos, Set<String> seen, String cur, String today) {
        List<String> ids = new ArrayList<>();
        List<int[]> eps = new ArrayList<>();   // {temporada, episódio, posição em ids}
        for (int i = 0; videos != null && i < videos.length(); i++) {
            JSONObject v = videos.optJSONObject(i);
            if (v == null || v.optString("id").isEmpty() || v.optInt("season", 1) <= 0) continue;
            String rel = v.optString("released", "");
            if (rel.isEmpty()) rel = v.optString("firstAired", "");
            if (rel.length() >= 10 && rel.substring(0, 10).compareTo(today) > 0) continue;
            eps.add(new int[]{v.optInt("season", 1), v.optInt("episode", v.optInt("number", 0)), ids.size()});
            ids.add(v.optString("id"));
        }
        if (eps.isEmpty()) return null;
        java.util.Collections.sort(eps, (a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0]) : a[1] != b[1] ? Integer.compare(a[1], b[1]) : Integer.compare(a[2], b[2]));
        int at = -1, last = -1;
        for (int i = 0; i < eps.size(); i++) {
            String id = ids.get(eps.get(i)[2]);
            if (id.equals(cur)) at = i;
            if (seen.contains(id)) last = i;
        }
        if (at < 0) at = last < 0 ? 0 : last;
        boolean noCur = cur == null || cur.isEmpty();
        if (at == last && at >= 0 && seen.contains(ids.get(eps.get(at)[2])) && at + 1 < eps.size() && !seen.contains(ids.get(eps.get(at + 1)[2])) && noCur) at++;
        int season = eps.get(at)[0], done = 0, total = 0;
        for (int[] e : eps) if (e[0] == season) { total++; if (seen.contains(ids.get(e[2]))) done++; }
        return new int[]{season, done, total};
    }
}
