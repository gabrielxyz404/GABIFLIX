package io.github.gabrielxyz404.gabiflix.tv;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import io.github.gabrielxyz404.gabiflix.ContinueRules;
import io.github.gabrielxyz404.gabiflix.EpisodeFlow;

/**
 * «Marcar temporada como vista» (ou desmarcar) num item da biblioteca, sem rede nem Android (testado na JVM). A mesma regra de ui/js/store.js setSeasonWatched:
 * uma só alteração para a temporada toda, «Continuar a ver» fica no episódio certo a seguir, um episódio a meio fora do que se marca não se mexe.
 */
final class SeasonMark {
    private SeasonMark() {}

    /** os episódios já estreados da temporada (os por estrear não se marcam) */
    static List<String> aired(JSONArray videos, int season, String today) {
        List<String> out = new ArrayList<>();
        for (int i = 0; videos != null && i < videos.length(); i++) {
            JSONObject v = videos.optJSONObject(i);
            if (v == null || v.optString("id").isEmpty() || v.optInt("season", 1) != season) continue;
            String rel = v.optString("released", "");
            if (rel.isEmpty()) rel = v.optString("firstAired", "");
            if (rel.length() >= 10 && rel.substring(0, 10).compareTo(today) > 0) continue;
            out.add(v.optString("id"));
        }
        return out;
    }

    /** o que foi mudado, para «Anular» */
    static final class Change {
        boolean on, removed, temp;
        List<String> changed = new ArrayList<>();
        JSONObject before, after;
    }

    private static String watched(JSONObject st) { return st.isNull("watched") ? null : st.optString("watched", null); }

    /** o texto dos vistos com estes marcados ou desmarcados; lança se o que lá está não se lê sem dúvida (nunca se estraga) */
    static String rewrite(String w, List<String> ids, List<String> change, boolean on) throws Exception {
        if (change.isEmpty()) return w;
        if (w != null && !w.isEmpty() && !"null".equals(w)) {
            int c2 = w.lastIndexOf(':'), c1 = c2 > 0 ? w.lastIndexOf(':', c2 - 1) : -1;
            if (c1 <= 0 || ids.indexOf(w.substring(0, c1)) + 1 != Integer.parseInt(w.substring(c1 + 1, c2))) throw new Exception("lista de vistos ilegível");
        }
        if (on) { for (String id : change) w = EpisodeFlow.markWatched(w, ids, id); return w; }
        Set<String> keep = EpisodeFlow.watchedSet(w, ids);
        keep.removeAll(change);
        String out = null;
        for (String id : ids) if (keep.contains(id)) out = EpisodeFlow.markWatched(out, ids, id);
        return out;
    }

    private static void putWatched(JSONObject st, String w) throws Exception { st.put("watched", w == null ? JSONObject.NULL : w); }

    static Change apply(JSONObject it, JSONArray videos, List<String> ids, List<String> list, boolean on, String today, String now) throws Exception {
        JSONObject st = it.getJSONObject("state");
        Change c = new Change();
        c.on = on; c.removed = it.optBoolean("removed"); c.temp = it.optBoolean("temp");
        c.before = new JSONObject(st.toString());
        Set<String> seen = EpisodeFlow.watchedSet(watched(st), ids);
        for (String id : list) if (seen.contains(id) != on) c.changed.add(id);
        if (!c.changed.isEmpty()) putWatched(st, rewrite(watched(st), ids, c.changed, on));
        if (on) seen.addAll(c.changed); else seen.removeAll(c.changed);
        String cur = st.isNull("video_id") ? "" : st.optString("video_id", "");
        if ("null".equals(cur)) cur = "";
        boolean mid = st.optLong("timeOffset") >= ContinueRules.MIN_RESUME_MS && !ContinueRules.isFinished(st.optLong("timeOffset"), st.optLong("duration"), false);
        if (on && (list.contains(cur) || cur.isEmpty() || !mid) && !list.isEmpty()) {
            // o seguinte por ver: depois do que se marcou (ou de onde se estava, se já ia mais à frente)
            String last = list.get(list.size() - 1), from = !cur.isEmpty() && ids.indexOf(cur) > ids.indexOf(last) ? cur : last;
            String next = from.equals(cur) && !seen.contains(cur) ? cur : EpisodeFlow.nextEpisodeId(videos, from, today);
            while (next != null && seen.contains(next)) next = EpisodeFlow.nextEpisodeId(videos, next, today);
            if (next != null) { st.put("video_id", next).put("timeOffset", 1).put("duration", 0); if (c.removed) it.put("temp", true); }
            else { st.put("video_id", last).put("timeOffset", 0).put("duration", 0); Conta.leaveList(it); }
            st.put("timesWatched", Math.max(1, st.optInt("timesWatched")));
        } else if (!on && !mid) {
            List<String> order = EpisodeFlow.orderedIds(videos, false, today);
            int last = -1;
            for (int i = 0; i < order.size(); i++) if (seen.contains(order.get(i))) last = i;
            String back = null;
            for (int i = last + 1; last >= 0 && i < order.size(); i++) if (!seen.contains(order.get(i))) { back = order.get(i); break; }
            if (last < 0) st.put("video_id", JSONObject.NULL).put("timeOffset", 0).put("duration", 0);   // nada visto: sai do Continuar a ver
            else if (back != null) st.put("video_id", back).put("timeOffset", 1).put("duration", 0);
        }
        st.put("lastWatched", now);
        c.after = new JSONObject(st.toString());
        return c;
    }

    /** anula: os vistos que esta mudou voltam ao que eram; o ponto de «Continuar a ver» só se ninguém o mexeu entretanto */
    static void undo(JSONObject it, List<String> ids, Change c) throws Exception {
        JSONObject st = it.getJSONObject("state");
        if (!c.changed.isEmpty()) putWatched(st, rewrite(watched(st), ids, c.changed, !c.on));
        boolean untouched = true;
        for (String k : new String[]{"video_id", "timeOffset", "duration"}) if (!st.optString(k).equals(c.after.optString(k))) untouched = false;
        if (untouched) {
            for (String k : new String[]{"video_id", "timeOffset", "duration", "timesWatched"}) if (c.before.has(k)) st.put(k, c.before.get(k));
            it.put("removed", c.removed).put("temp", c.temp);
        }
        if (c.before.has("lastWatched")) st.put("lastWatched", c.before.get("lastWatched"));
    }
}
