package io.github.gabrielxyz404.gabiflix;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Set;

/**
 * As regras do «Continuar a ver» (lógica pura, sem Android; testada na JVM). O espelho em JavaScript é ui/js/continuar.js e os dois leem os mesmos
 * casos (tools/continuar-netflix-test/casos.json).
 *
 *  - quando um filme ou episódio conta como acabado (isFinished): passou dos 92 %, ou falta menos de max(7 % da duração, 8 min) num filme
 *    (max(5 %, 2 min) num episódio). O genérico final detetado pelo player conta também, mas isso decide-se no player (vem como "ended");
 *  - o que a pessoa vê ao clicar num título (plan): o filme no minuto onde parou; a série no episódio onde parou, ou no seguinte se aquele já acabou
 *    (mesmo que quem escreveu o estado, outra app, não o tenha passado para o seguinte); quando não há seguinte, o título sai da lista.
 */
public final class ContinueRules {
    private ContinueRules() {}

    /** menos que isto parado num episódio = ainda não começou (o episódio seguinte fica com 1 ms para continuar na lista) */
    public static final long MIN_RESUME_MS = 5000;
    public static final double DONE_FRAC = 0.92;

    /** parou em off ms de dur ms: já viu o essencial? (duração desconhecida: nunca) */
    public static boolean isFinished(long off, long dur, boolean movie) {
        if (dur <= 0 || off <= 0) return false;
        if (off > dur * DONE_FRAC) return true;
        double frac = movie ? 0.07 : 0.05;
        long min = movie ? 8 * 60_000L : 2 * 60_000L;
        long left = dur - off;
        return left < Math.max((long) (dur * frac), min);
    }

    /** o filme guardado na conta já está acabado (preso na lista): conta como visto */
    public static boolean stuckMovie(JSONObject st) {
        return isDone(st, true);
    }

    /** o estado guardado já acabou? Se o leitor sabia onde começa o genérico deste vídeo (state.credits = {v, ms}), só conta a partir daí; senão, os números */
    public static boolean isDone(JSONObject st, boolean movie) {
        if (st == null) return false;
        long off = st.optLong("timeOffset"), dur = st.optLong("duration");
        JSONObject c = st.optJSONObject("credits");
        if (c != null) {
            long ms = c.optLong("ms");
            String v = c.optString("v", "");
            if (!v.isEmpty() && v.equals(st.optString("video_id", "")) && ms >= dur / 2 && ms > 0 && ms <= dur) return off >= ms;
        }
        return isFinished(off, dur, movie);
    }

    public enum Kind {
        /** tocar este vídeo no minuto startMs */
        RESUME,
        /** tocar este episódio do início (ainda não começou) */
        NEXT,
        /** nada a continuar: o título sai da lista */
        NONE,
        /** falta a lista de episódios para saber */
        NEED_VIDEOS
    }

    public static final class Plan {
        public final Kind kind;
        public final String videoId;
        public final long startMs;
        /** episódio já acabado que o estado ainda não deixou para trás (para a conta ser posta em dia); null se nada a corrigir */
        public final String advancedFrom;
        Plan(Kind kind, String videoId, long startMs, String advancedFrom) { this.kind = kind; this.videoId = videoId; this.startMs = startMs; this.advancedFrom = advancedFrom; }
        @Override public String toString() { return kind + "|" + videoId + "|" + startMs + "|" + advancedFrom; }
    }

    private static String normId(String v) { return v == null || v.isEmpty() || "null".equals(v) ? null : v; }

    /**
     * O que fazer com um item da biblioteca. type = "movie" ou outro (série). videos = lista de episódios da ficha (null = ainda não se sabe);
     * watched = ids dos episódios vistos (null = não se sabe). today = "yyyy-MM-dd" (UTC).
     */
    public static Plan plan(String type, String id, JSONObject st, JSONArray videos, Set<String> watched, String today) {
        long off = st == null ? 0 : st.optLong("timeOffset");
        if ("movie".equals(type)) {
            if (isDone(st, true)) return new Plan(Kind.NONE, id, 0, null);
            return new Plan(Kind.RESUME, id, off >= MIN_RESUME_MS ? off : 0, null);
        }
        String vid = normId(st == null ? null : st.optString("video_id", null));
        boolean known = videos != null && videos.length() > 0;
        if (vid == null || (known && !EpisodeFlow.hasEpisode(videos, vid))) {
            // estado de outra app sem episódio (ou com um código que não é desta lista): o tempo não se sabe de que episódio é; começa no primeiro por ver
            if (!known) return new Plan(Kind.NEED_VIDEOS, null, 0, null);
            String f = firstUnwatched(videos, watched, today);
            return f == null ? new Plan(Kind.NONE, null, 0, null) : new Plan(Kind.NEXT, f, 0, null);
        }
        if (off > 0 && isDone(st, false)) return advance(videos, known, vid, today);
        if (off >= MIN_RESUME_MS) return new Plan(Kind.RESUME, vid, off, null);
        if (watched != null && watched.contains(vid)) return advance(videos, known, vid, today);   // já visto e o estado não passou ao seguinte
        return new Plan(Kind.NEXT, vid, 0, null);
    }

    private static Plan advance(JSONArray videos, boolean known, String vid, String today) {
        if (!known) return new Plan(Kind.NEED_VIDEOS, vid, 0, null);
        String nx = EpisodeFlow.nextEpisodeId(videos, vid, today);
        return nx == null ? new Plan(Kind.NONE, vid, 0, vid) : new Plan(Kind.NEXT, nx, 0, vid);
    }

    /** o primeiro episódio já estreado que ainda não está nos vistos (as "Especiais" só se não houver outros); null se todos vistos */
    static String firstUnwatched(JSONArray videos, Set<String> watched, String today) {
        List<String> ids = EpisodeFlow.orderedIds(videos, false, today);
        if (ids.isEmpty()) ids = EpisodeFlow.orderedIds(videos, true, today);
        for (String i : ids) if (watched == null || !watched.contains(i)) return i;
        return null;
    }

    /** "T1 E2" a partir de tt123:1:2; "" se não for um episódio */
    public static String episodeTag(String videoId) {
        String[] p = EpisodeFlow.parseEpisodeId(videoId);
        return p == null ? "" : "T" + p[1] + " E" + p[2];
    }

    /** o nome do episódio na lista (name, senão title); "" se não há */
    public static String episodeName(JSONArray videos, String videoId) {
        if (videos == null || videoId == null) return "";
        for (int i = 0; i < videos.length(); i++) {
            JSONObject v = videos.optJSONObject(i);
            if (v != null && videoId.equals(v.optString("id"))) {
                String n = v.optString("name", v.optString("title", "")).trim();
                return "null".equals(n) ? "" : n;
            }
        }
        return "";
    }

    /** o que o cartão mostra: linha 2 (episódio, ou «faltam X min» num filme), selo («Próximo episódio» quando o episódio ainda não começou), percentagem da barra (-1 = sem barra) */
    public static final class Card {
        public final String line2, badge;
        public final int pct, leftMin;
        Card(String line2, String badge, int pct, int leftMin) { this.line2 = line2; this.badge = badge; this.pct = pct; this.leftMin = leftMin; }
        @Override public String toString() { return line2 + "|" + badge + "|" + pct + "|" + leftMin; }
    }

    /** o cartão de um item do «Continuar a ver», dado o que plan() decidiu. videos pode ser null (então a linha 2 leva só T1 E2). */
    public static Card card(String type, JSONObject st, Plan p, JSONArray videos) {
        long off = st == null ? 0 : st.optLong("timeOffset"), dur = st == null ? 0 : st.optLong("duration");
        if ("movie".equals(type)) {
            int left = dur > off && off > 0 ? (int) Math.ceil((dur - off) / 60000.0) : -1;
            int pct = dur > 0 && off > 0 ? (int) Math.max(0, Math.min(100, Math.round(off * 100.0 / dur))) : -1;
            return new Card(left > 0 ? "faltam " + left + " min" : "", "", pct, left);
        }
        String vid = p == null ? null : p.videoId;
        if (vid == null) vid = normId(st == null ? null : st.optString("video_id", null));
        String tag = vid == null ? "" : episodeTag(vid), name = episodeName(videos, vid);
        String l2 = tag.isEmpty() ? name : (name.isEmpty() ? tag : tag + " · " + name);
        boolean mid = p != null && p.kind == Kind.RESUME && p.startMs > 0 && vid != null && vid.equals(normId(st == null ? null : st.optString("video_id", null)));
        if (mid) {
            int pct = dur > 0 ? (int) Math.max(0, Math.min(100, Math.round(off * 100.0 / dur))) : -1;
            int left = dur > off ? (int) Math.ceil((dur - off) / 60000.0) : -1;
            return new Card(l2, "", pct, left);
        }
        return new Card(l2, "Próximo episódio", -1, -1);
    }
}
