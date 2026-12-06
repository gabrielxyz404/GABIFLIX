package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.net.Uri;
import android.util.LruCache;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Fotos do elenco. O Cinemeta não traz fotos: o endereço da foto de cada nome vem do resumo da página da Wikipédia
 * (https://en.wikipedia.org/api/rest_v1/page/summary/Nome_Com_Sublinhados), só quando é uma página normal ("standard") cuja descrição diz que é
 * ator, atriz, realizador, etc. (nunca uma foto de um homónimo) e a imagem está no servidor de imagens da Wikimedia.
 *
 * Tudo fora da thread da tela, com limite de tempo curto; o resultado (também o "não há foto") fica em memória e em disco (um ficheiro pequeno), e
 * só se pergunta pelos nomes que se veem na ficha. Uma falha de rede nunca é guardada como "não há foto".
 * Quando o primeiro resultado é uma página de desambiguação ou de outra pessoa, tenta-se uma vez "Nome_(actor)" e "Nome_(actress)".
 * Genérico: nada depende de nomes concretos.
 */
final class CastPhotos {
    private CastPhotos() {}

    /** chamado sempre na thread principal; url vazio ou null = sem foto */
    interface Cb { void on(String name, String url); }

    private static final String WIKI = "https://en.wikipedia.org/api/rest_v1/page/summary/";
    private static String base = WIKI;
    private static boolean test;

    /** só nos testes (emulador): um servidor de mentira em http://10.0.2.2:porta/ que imita a API da Wikipédia em /wiki/ */
    static void useTestBase(String b) {
        if (b == null || !b.startsWith("http://10.0.2.2")) return;
        base = b.endsWith("/") ? b + "wiki/api/rest_v1/page/summary/" : b + "/wiki/api/rest_v1/page/summary/";
        test = true;
    }

    static final int TIMEOUT_MS = 4000;
    static final long POSITIVE_TTL_MS = 30L * 24 * 3600 * 1000, NEGATIVE_TTL_MS = 7L * 24 * 3600 * 1000;
    static final int MAX_ENTRIES = 400;
    private static final String FILE = "cast-photos-v1.json";

    private static final class Entry {
        final String url; final long at;      // url vazio = "não há foto" (resposta definitiva)
        Entry(String url, long at) { this.url = url; this.at = at; }
        boolean fresh() { return System.currentTimeMillis() - at <= (url.isEmpty() ? NEGATIVE_TTL_MS : POSITIVE_TTL_MS); }
    }

    private static final LruCache<String, Entry> MEM = new LruCache<>(MAX_ENTRIES);
    private static final Object DISK = new Object();
    private static boolean diskLoaded;

    static String keyOf(String name) { return name == null ? "" : name.trim().toLowerCase(Locale.ROOT); }

    /** "Hugh Jackman" -> "Hugh_Jackman" */
    static String pageTitle(String name) { return name.trim().replaceAll("\\s+", "_"); }

    // ---------- a regra de aceitar uma foto (testada na JVM) ----------

    private static final Pattern ROLE = Pattern.compile("\\b(actor|actress|director|filmmaker|film maker|producer|screenwriter|comedian|performer|presenter)\\b");

    /** o que uma página da Wikipédia diz: a foto (ou null) e se vale a pena tentar outra página ("Nome_(actor)") */
    static final class Verdict {
        final String url; final boolean retry;
        Verdict(String url, boolean retry) { this.url = url; this.retry = retry; }
    }

    static Verdict judge(JSONObject page) {
        if (page == null || !"standard".equals(page.optString("type"))) return new Verdict(null, true);       // desambiguação e afins
        String d = page.optString("description", "").toLowerCase(Locale.ROOT);
        if (!ROLE.matcher(d).find()) return new Verdict(null, true);                                           // outra pessoa (ou coisa) com o mesmo nome
        JSONObject t = page.optJSONObject("thumbnail");
        String u = t == null ? "" : t.optString("source", "");
        boolean okHost = u.startsWith("https://upload.wikimedia.org/") || (test && u.startsWith("http://10.0.2.2"));
        return new Verdict(okHost ? u : null, false);
    }

    // ---------- pedir ----------

    /**
     * A foto de {@code name}: se já se sabe (memória), responde logo na própria chamada; senão procura no disco e, por fim, na Wikipédia, fora da thread
     * da tela. Chamar na thread principal.
     */
    static void get(Context c, String name, Cb cb) {
        final String key = keyOf(name);
        if (key.isEmpty()) return;
        Entry e = MEM.get(key);
        if (e != null && e.fresh()) { cb.on(name, e.url); return; }
        final Context app = c.getApplicationContext();
        Net.SIDE.execute(() -> {
            String url = null;
            try {
                loadDisk(app);
                Entry d = MEM.get(key);
                if (d != null && d.fresh()) url = d.url;
                else {
                    url = lookup(name);
                    if (url != null) { MEM.put(key, new Entry(url, System.currentTimeMillis())); saveDisk(app); }
                }
            } catch (Throwable ignored) {}
            final String result = url;
            Net.MAIN.post(() -> cb.on(name, result));
        });
    }

    /** null = falhou (rede, limite de pedidos): não se guarda; "" = não há foto; senão o endereço da imagem */
    private static String lookup(String name) {
        String title = pageTitle(name);
        String[] tries = {title, title + "_(actor)", title + "_(actress)"};
        for (int i = 0; i < tries.length; i++) {
            String body;
            try {
                body = Net.get(base + Uri.encode(tries[i]), TIMEOUT_MS);
            } catch (IOException ex) {
                String m = String.valueOf(ex.getMessage());
                if (m.startsWith("HTTP 404")) { if (i == 0) return ""; continue; }      // não existe uma página com esse nome
                return null;
            }
            try {
                Verdict v = judge(new JSONObject(body));
                if (v.url != null) return v.url;
                if (!v.retry) return "";
            } catch (Exception ex) { return null; }
        }
        return "";
    }

    // ---------- cache em disco ----------

    private static void loadDisk(Context app) {
        synchronized (DISK) {
            if (diskLoaded) return;
            diskLoaded = true;
            try {
                File f = new File(app.getCacheDir(), FILE);
                if (!f.exists()) return;
                byte[] b = new byte[(int) Math.min(f.length(), 1024L * 1024)];
                try (FileInputStream in = new FileInputStream(f)) { int n = 0, r; while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r; }
                JSONArray a = new JSONObject(new String(b, StandardCharsets.UTF_8)).optJSONArray("e");
                if (a == null) return;
                for (int i = 0; i < a.length(); i++) {     // do mais antigo para o mais recente
                    JSONObject o = a.optJSONObject(i);
                    if (o == null || o.optString("n").isEmpty() || MEM.get(o.optString("n")) != null) continue;
                    Entry en = new Entry(o.optString("u", ""), o.optLong("t"));
                    if (en.fresh()) MEM.put(o.optString("n"), en);
                }
            } catch (Throwable ignored) {}
        }
    }

    private static void saveDisk(Context app) {
        synchronized (DISK) {
            try {
                JSONArray a = new JSONArray();
                for (java.util.Map.Entry<String, Entry> en : MEM.snapshot().entrySet()) {
                    if (!en.getValue().fresh()) continue;
                    a.put(new JSONObject().put("n", en.getKey()).put("u", en.getValue().url).put("t", en.getValue().at));
                }
                File f = new File(app.getCacheDir(), FILE), tmp = new File(app.getCacheDir(), FILE + ".tmp");
                try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(new JSONObject().put("v", 1).put("e", a).toString().getBytes(StandardCharsets.UTF_8)); }
                if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f); }
            } catch (Throwable ignored) {}
        }
    }
}
