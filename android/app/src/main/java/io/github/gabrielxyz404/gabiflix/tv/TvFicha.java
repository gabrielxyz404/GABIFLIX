package io.github.gabrielxyz404.gabiflix.tv;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** As regras (sem ecrã) da ficha do título na TV: textos da linha de informação, etiquetas de qualidade tiradas das fontes e o texto do botão principal. */
final class TvFicha {
    private TvFicha() {}

    /** as temporadas de uma série (número -> episódios por ordem); vídeos nulos ou sem «season»/«episode» não rebentam (temporada 0); os especiais saem se há mais temporadas */
    static java.util.TreeMap<Integer, List<JSONObject>> seasonsOf(JSONArray vids) {
        java.util.TreeMap<Integer, List<JSONObject>> out = new java.util.TreeMap<>();
        if (vids == null) return out;
        for (int i = 0; i < vids.length(); i++) {
            JSONObject v = vids.optJSONObject(i);
            if (v == null) continue;
            int s = v.optInt("season", 0);
            List<JSONObject> l = out.get(s);
            if (l == null) out.put(s, l = new ArrayList<>());
            l.add(v);
        }
        for (List<JSONObject> l : out.values()) java.util.Collections.sort(l, (a, b) -> Integer.compare(a.optInt("episode"), b.optInt("episode")));
        if (out.size() > 1) out.remove(0);
        return out;
    }

    /** "169 min" -> "2h 49min"; "98" -> "1h 38min"; "45 min" -> "45 min"; o que não tiver número fica como veio */
    static String runtime(String raw) {
        if (raw == null) return "";
        String r = raw.trim();
        if (r.isEmpty()) return "";
        int i = 0;
        while (i < r.length() && !Character.isDigit(r.charAt(i))) i++;
        int j = i;
        while (j < r.length() && Character.isDigit(r.charAt(j))) j++;
        if (j == i || j - i > 4) return r;
        int min = Integer.parseInt(r.substring(i, j));
        if (min <= 0) return r;
        if (r.contains("h") && j < r.length() && r.charAt(j) == 'h') return r;   // já vem como "1h 38min"
        if (min < 60) return min + " min";
        int h = min / 60, m = min % 60;
        return m == 0 ? h + "h" : h + "h " + m + "min";
    }

    /** os primeiros {@code max} géneros, separados por vírgula */
    static String genres(JSONArray g, int max) {
        if (g == null) return "";
        JSONArray t = new JSONArray();
        for (int i = 0; i < g.length(); i++) t.put(Similar.genrePt(g.optString(i, "")));   // só para mostrar: os pedidos usam o nome original
        return join(t, max);
    }

    /** os primeiros {@code max} nomes do elenco (sem vazios nem repetidos) */
    static List<String> castNames(JSONArray c, int max) {
        List<String> out = new ArrayList<>();
        if (c == null) return out;
        for (int i = 0; i < c.length() && out.size() < max; i++) {
            String s = c.optString(i, "").trim();
            if (!s.isEmpty() && !out.contains(s)) out.add(s);
        }
        return out;
    }

    private static String join(JSONArray a, int max) {
        if (a == null) return "";
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (int i = 0; i < a.length() && n < max; i++) {
            String s = a.optString(i, "").trim();
            if (s.isEmpty()) continue;
            if (n++ > 0) b.append(", ");
            b.append(s);
        }
        return b.toString();
    }

    /** o primeiro género (para a fila Semelhantes); vazio se não há */
    static String firstGenre(JSONObject meta) {
        JSONArray g = meta == null ? null : meta.optJSONArray("genres");
        if (g == null) return "";
        for (int i = 0; i < g.length(); i++) {
            String s = g.optString(i, "").trim();
            if (!s.isEmpty()) return s;
        }
        return "";
    }

    private static final Pattern Q4K = Pattern.compile("(?<![a-z0-9])(2160p|4k|uhd)(?![a-z0-9])", Pattern.CASE_INSENSITIVE);
    private static final Pattern A51 = Pattern.compile("(?<![0-9.])[57][. ]1(?![0-9])|atmos|truehd|dd\\+?[ ._-]?[57][. ]1|ddp[ ._-]?[57][. ]1|e-?ac-?3", Pattern.CASE_INSENSITIVE);

    /** etiquetas de qualidade da ficha, na ordem "4K", "HDR", "5.1", só as que alguma das fontes já carregadas tem (nada vem escrito à mão) */
    static List<String> badges(List<Conta.Source> sources) { return badges(sources, k -> 0); }

    /**
     * Com a memória do leitor: "4K" só se alguma fonte é 4K de verdade; se as que dizem 4K são todas ampliadas ("UpScaled", "AI Upscale"...), "4K (ampliado)";
     * uma que o leitor já mediu como "não é 4K" não conta. O HDR dessas também não conta. {@code measured}: chave da fonte -> altura medida (0 = nunca).
     */
    /** altura medida de um vídeo pela chave dele, ou 0 (interface própria: java.util.function.ToIntFunction só existe a partir do Android 7) */
    interface Measured { int of(String key); }

    static List<String> badges(List<Conta.Source> sources, Measured measured) {
        boolean k4 = false, k4up = false, hdr = false, a51 = false;
        if (sources != null) for (Conta.Source s : sources) {
            if (s == null) continue;
            String name = s.name == null ? "" : s.name, title = s.title == null ? "" : s.title;
            String all = name + " " + title;
            boolean fake = false;
            if (Q4K.matcher(all).find()) {
                int mh = 0;
                try { String key = io.github.gabrielxyz404.gabiflix.SourceRes.key("", title, 0); mh = key.isEmpty() ? 0 : measured.of(key); } catch (Throwable ignored) {}
                if (mh > 0 && mh < 2000) fake = true;
                else if (io.github.gabrielxyz404.gabiflix.SourceRes.upscaled(name, title)) { fake = true; k4up = true; }
                else k4 = true;
            }
            if (!hdr && !fake && !SourceHdr.detect(name, title).isEmpty()) hdr = true;
            if (!a51 && A51.matcher(all).find()) a51 = true;
            if (k4 && hdr && a51) break;
        }
        List<String> out = new ArrayList<>();
        if (k4) out.add("4K"); else if (k4up) out.add("4K (ampliado)");
        if (hdr) out.add("HDR");
        if (a51) out.add("5.1");
        return out;
    }

    /** minutos que faltam (arredondados para cima, pelo menos 1); 0 se não se sabe a duração */
    static int remainingMin(long offsetMs, long durationMs) {
        if (durationMs <= 0 || offsetMs <= 0) return 0;
        long left = Math.max(0, durationMs - offsetMs);
        return (int) Math.max(1, (left + 59999) / 60000);
    }

    /** a parte já vista (0..1); 0 se não se sabe a duração */
    static float fraction(long offsetMs, long durationMs) {
        if (durationMs <= 0 || offsetMs <= 0) return 0f;
        return (float) Math.max(0.0, Math.min(1.0, offsetMs / (double) durationMs));
    }

    /**
     * Texto do botão principal: "Ver" (sem progresso), "Continuar" ou "Continuar · 37 min" (minutos que faltam). Nas séries leva o episódio:
     * "Ver · T1 E1", "Continuar · T2 E5 · 37 min".
     */
    static String playLabel(boolean resume, int remainMin, String episode) {
        StringBuilder b = new StringBuilder(resume ? Tr.t("Continuar") : Tr.t("Ver"));
        if (episode != null && !episode.isEmpty()) b.append(" · ").append(episode);
        if (resume && remainMin > 0) b.append(" · ").append(remainMin).append(" min");
        return b.toString();
    }

    /** "T2 E5" (ou "Especial E3") */
    static String episodeTag(int season, int episode) {
        return (season == 0 ? Tr.t("Especial") : "T" + season) + " E" + episode;
    }

    /** nome do serviço em maiúsculas para "NETFLIX APRESENTA" */
    static String presents(String serviceName) {
        return serviceName == null || serviceName.isEmpty() ? "" : Tr.f("%s APRESENTA", serviceName.toUpperCase(Locale.ROOT));
    }
}
