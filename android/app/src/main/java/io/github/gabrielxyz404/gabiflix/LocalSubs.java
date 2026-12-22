package io.github.gabrielxyz404.gabiflix;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.List;
import java.util.Locale;

/**
 * Filmes transferidos (ver offline): as legendas que vieram com o filme, em [{path, lang, name}], na forma da resposta de um addon, para o resto do leitor
 * (escolha da língua, acerto, menu) funcionar como sempre, sem rede. Java puro, provado na JVM.
 */
final class LocalSubs {
    private LocalSubs() {}

    private static final int MAX_BYTES = 8 << 20;

    /** a app do filme diz «offline»: 1, "1" ou true; um ficheiro do aparelho nunca precisa de rede, mesmo sem a marca */
    static boolean isOffline(Object extra, String url) {
        String s = String.valueOf(extra);
        return "1".equals(s) || "true".equals(s) || (url != null && url.regionMatches(true, 0, "file:", 0, 5));
    }

    /** caminho simples ou file://… -> ficheiro; null se não se percebe */
    static File file(String path) {
        if (path == null || path.isEmpty()) return null;
        if (path.startsWith("/")) return new File(path);
        if (!path.regionMatches(true, 0, "file:", 0, 5)) return null;
        try { return new File(new URI(path).getPath()); }
        catch (Exception e) { return new File(path.replaceFirst("(?i)^file:/*", "/")); }   // file:// sem codificar (espaços, acentos)
    }

    /** os ficheiros que já não existem e as línguas que o leitor não conhece ficam de fora; a ordem é a de quem transferiu */
    static SubtitleSync.SearchResult parse(String json) {
        SubtitleSync.SearchResult r = new SubtitleSync.SearchResult();
        r.ok = true;
        try {
            JSONArray a = new JSONArray(json == null || json.isEmpty() ? "[]" : json);
            r.total = a.length();
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                File f = o == null ? null : file(o.optString("path", ""));
                if (f == null || !f.isFile()) continue;
                String lang = o.optString("lang", "").trim().toLowerCase(Locale.ROOT), l = SubtitleSync.otherLangOf(lang);
                if ("pt".equals(l) && !SubtitleSync.isPtLang(lang)) continue;
                SubtitleSync.Found fo = new SubtitleSync.Found(f.toURI().toString(), false, lang);
                fo.rel = o.optString("name", "");
                List<SubtitleSync.Found> to = r.of(l);
                if (to.size() < ("pt".equals(l) ? SubtitlePre.MAX_PT : SubtitlePre.MAX_DE)) to.add(fo);
            }
            r.en.addAll(r.enMain);
        } catch (Exception ignored) {}
        return r;
    }

    static byte[] read(String fileUrl) throws IOException {
        File f = file(fileUrl);
        if (f == null || f.length() > MAX_BYTES) throw new IOException("legenda local inválida");
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return o.toByteArray();
        }
    }
}
