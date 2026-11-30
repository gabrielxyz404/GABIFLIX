package io.github.gabrielxyz404.gabiflix;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Pede as fontes de um vídeo (filme ou episódio) a todos os addons de fontes da conta ("bases": [{"n":nome,"b":endereço-base}]), ao mesmo tempo, e
 * também a ficha da série (para saber qual é o próximo episódio). Usado pelo player para o próximo episódio e para a fonte de reserva; sempre fora
 * da thread da tela. Cada pedido tem prazo próprio; um addon lento não segura os outros além do prazo total.
 */
final class SourceResolver {
    private SourceResolver() {}

    static final String CINEMETA = "https://v3-cinemeta.strem.io";

    /** "n" e "b" de cada addon; vazio se o texto for inválido */
    static List<String[]> parseBases(String json) {
        List<String[]> out = new ArrayList<>();
        if (json == null) return out;
        if (!json.trim().startsWith("[")) {   // só nos testes (evita aspas na linha de comandos do adb): "nome=endereço,nome=endereço" (ou com |)
            for (String part : json.split(",")) { String[] kv = part.split("[|=]", 2); if (kv.length == 2 && kv[1].startsWith("http")) out.add(new String[]{kv[0], kv[1].replaceAll("/+$", "")}); }
            return out;
        }
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                String b = o.optString("b", "");
                if (b.startsWith("http")) out.add(new String[]{o.optString("n", "Addon"), b.replaceAll("/+$", "")});
            }
        } catch (Exception ignored) {}
        return out;
    }

    /** o ":" dos ids ("tt123:1:2") fica como está no caminho: é o que os addons esperam */
    private static String enc(String s) {
        try { return java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20").replace("%3A", ":"); } catch (Exception e) { return s; }
    }

    /** as fontes de videoId; type = "series" ou "movie". Bloqueia até ~totalMs. */
    static List<EpisodeFlow.Src> streams(List<String[]> bases, String type, String videoId, long totalMs) {
        final List<EpisodeFlow.Src> all = Collections.synchronizedList(new ArrayList<>());
        final CountDownLatch done = new CountDownLatch(bases.size());
        for (final String[] b : bases) {
            Thread t = new Thread(() -> {
                try {
                    byte[] raw = HttpFetch.get(b[1] + "/stream/" + enc(type) + "/" + enc(videoId) + ".json", 5000, 6000, totalMs);
                    if (raw != null) {
                        JSONArray arr = new JSONObject(new String(raw, java.nio.charset.StandardCharsets.UTF_8)).optJSONArray("streams");
                        if (arr != null) for (int i = 0; i < arr.length(); i++) {
                            JSONObject s = arr.optJSONObject(i);
                            if (s == null) continue;
                            EpisodeFlow.Src src = EpisodeFlow.srcFrom(s, b[0]);
                            if (!src.url.isEmpty()) all.add(src);
                        }
                    }
                } catch (Throwable ignored) {
                } finally { done.countDown(); }
            }, "gf-fontes");
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            t.start();
        }
        try { done.await(totalMs, TimeUnit.MILLISECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        synchronized (all) { return new ArrayList<>(all); }
    }

    /** a lista de episódios da série (Cinemeta, ou a base de fichas dada); null se não veio */
    static JSONArray videos(String metaBase, String seriesId, long totalMs) {
        String[] tries = metaBase != null && metaBase.startsWith("http") ? new String[]{metaBase.replaceAll("/+$", ""), CINEMETA} : new String[]{CINEMETA};
        for (String base : tries) {
            try {
                byte[] raw = HttpFetch.get(base + "/meta/series/" + enc(seriesId) + ".json", 5000, 6000, totalMs);
                if (raw == null) continue;
                JSONObject m = new JSONObject(new String(raw, java.nio.charset.StandardCharsets.UTF_8)).optJSONObject("meta");
                JSONArray v = m == null ? null : m.optJSONArray("videos");
                if (v != null && v.length() > 0) return v;
            } catch (Throwable ignored) {}
        }
        return null;
    }
}
