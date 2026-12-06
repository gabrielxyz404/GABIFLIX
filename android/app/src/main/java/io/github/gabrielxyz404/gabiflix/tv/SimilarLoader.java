package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.net.Uri;
import android.util.LruCache;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Os pedidos e as caches da fila "Semelhantes" (a pontuação está em {@link Similar}). Tudo corre fora da thread da tela, no pool dos "enfeites" da ficha:
 *  1. cache por título (memória + um ficheiro pequeno em disco, 40 títulos, 24 h): se o título já foi aberto, a fila aparece sem rede nenhuma;
 *  2. catálogos de género que já estão em memória (de outra ficha): a fila aparece já, com o que há;
 *  3. os catálogos que faltam são pedidos TODOS AO MESMO TEMPO, cada um com o seu limite de tempo (6 s): a fila aparece com o primeiro que chegar
 *     e é refinada quando chegam os outros (a tela só troca a lista se o foco não estiver nela).
 * Genérico: nada depende de títulos ou géneros concretos.
 */
final class SimilarLoader {
    private SimilarLoader() {}

    /** chamado sempre na thread principal; finished = false para a lista provisória */
    interface Cb { void on(List<JSONObject> list, boolean finished); }

    static final long TTL_MS = 24L * 3600 * 1000;
    static final int MAX_ENTRIES = 40;
    private static final int REQUEST_TIMEOUT_MS = 6000;
    private static final String FILE = "similar-v1.json";

    private static final class Hit {
        final long at; final List<JSONObject> list;
        Hit(long at, List<JSONObject> list) { this.at = at; this.list = list; }
    }

    private static final LruCache<String, Hit> MEM = new LruCache<>(MAX_ENTRIES);
    /** catálogos de género já interpretados (o JSON de cada um tem ~200 KB): só alguns, e só valem enquanto a resposta ainda está na memória do Net */
    private static final LruCache<String, JSONArray> PARSED = new LruCache<>(4);
    private static final Object DISK = new Object();
    private static boolean diskLoaded;

    /** liberta o que se pode refazer (o player abre: memória precisa-se) */
    static void trim() { PARSED.evictAll(); }

    private static boolean fresh(Hit h) { return h != null && System.currentTimeMillis() - h.at <= TTL_MS; }

    private static String catalogUrl(String type, String genre) {
        return Stremio.CINEMETA + "/catalog/" + Uri.encode(type) + "/top/genre=" + Uri.encode(genre) + ".json";
    }

    /**
     * Começa a procurar os semelhantes de {@code meta} (precisa de "type" e "id"; sem géneros só consegue responder pela cache, e pode ser chamado de
     * novo quando a ficha completa chegar). O resultado chega por {@code cb} na thread principal, uma vez com a lista provisória (se houver) e uma
     * com a final.
     */
    static void load(Context c, JSONObject meta, Cb cb) {
        final Context app = c.getApplicationContext();
        final String type = meta.optString("type"), id = meta.optString("id");
        if (type.isEmpty() || id.isEmpty()) return;
        final String key = type + "|" + id;
        Hit h = MEM.get(key);
        if (fresh(h)) { post(cb, h.list, true); return; }
        Net.SIDE.execute(() -> {
            try { work(app, meta, type, key, cb); } catch (Throwable ignored) {}
        });
    }

    private static void post(Cb cb, List<JSONObject> list, boolean finished) {
        Net.MAIN.post(() -> cb.on(list, finished));
    }

    private static void work(Context app, JSONObject meta, String type, String key, Cb cb) {
        loadDisk(app);
        Hit h = MEM.get(key);
        if (fresh(h)) { post(cb, h.list, true); return; }
        final List<String> genres = Similar.genreList(meta);
        if (genres.isEmpty()) return;
        final Job job = new Job(app, meta, type, key, genres, cb);
        // 2) o que já está em memória
        List<Integer> missing = new ArrayList<>();
        for (int k = 0; k < genres.size(); k++) {
            JSONArray a = local(catalogUrl(type, genres.get(k)), type);
            if (a != null) job.got[k] = a; else missing.add(k);
        }
        job.pending = missing.size();
        if (missing.isEmpty()) { job.finish(); return; }
        if (missing.size() < genres.size()) job.provisional();
        // 3) os que faltam, todos ao mesmo tempo
        for (int k : missing) {
            final int idx = k;
            Net.SIDE.execute(() -> {
                JSONArray a = null;
                try {
                    String url = catalogUrl(type, genres.get(idx));
                    a = parse(url, type, Net.getCached(url, Net.TTL_MS, REQUEST_TIMEOUT_MS));
                } catch (Throwable ignored) {}
                job.arrive(idx, a);
            });
        }
    }

    private static JSONArray local(String url, String type) {
        try {
            String body = Net.peek(url, Net.TTL_MS);
            if (body == null) return null;
            JSONArray a = PARSED.get(url);
            return a != null ? a : parse(url, type, body);
        } catch (Throwable e) { return null; }
    }

    /** o JSON do catálogo; o tipo que falta em cada título é posto aqui, uma vez (a pontuação nunca altera as listas partilhadas) */
    private static JSONArray parse(String url, String type, String body) throws Exception {
        JSONArray a = new JSONObject(body).optJSONArray("metas");
        if (a == null) return null;
        for (int i = 0; i < a.length(); i++) {
            JSONObject m = a.optJSONObject(i);
            if (m != null && !m.has("type")) m.put("type", type);
        }
        PARSED.put(url, a);
        return a;
    }

    /** um pedido de Semelhantes em curso: junta as respostas dos catálogos de género */
    private static final class Job {
        final Context app; final JSONObject meta; final String type, key; final List<String> genres; final Cb cb;
        final JSONArray[] got;
        int pending;
        boolean any;

        Job(Context app, JSONObject meta, String type, String key, List<String> genres, Cb cb) {
            this.app = app; this.meta = meta; this.type = type; this.key = key; this.genres = genres; this.cb = cb;
            this.got = new JSONArray[genres.size()];
        }

        synchronized void arrive(int k, JSONArray a) {
            got[k] = a;
            pending--;
            if (pending <= 0) finish(); else if (a != null && !any) provisional();
        }

        /** lista com o que já há (a primeira vez que há alguma coisa) */
        synchronized void provisional() {
            List<JSONObject> l = rank();
            if (l.isEmpty()) return;
            any = true;
            post(cb, l, false);
        }

        synchronized void finish() {
            List<JSONObject> l = rank();
            if (l.isEmpty()) return;
            any = true;
            post(cb, l, true);               // se for igual à provisória, a lista da tela não muda (a comparação é por código do título)
            remember(app, key, l);
        }

        private List<JSONObject> rank() {
            List<JSONArray> cats = new ArrayList<>();
            for (JSONArray a : got) cats.add(a);
            return Similar.rank(meta, genres, cats);
        }
    }

    // ---------- cache por título (memória + disco) ----------

    /** só o que a fila e a ficha seguinte precisam de cada título */
    private static final String[] KEEP = {"id", "type", "name", "poster", "background", "releaseInfo", "imdbRating"};

    private static JSONObject compact(JSONObject m) {
        JSONObject o = new JSONObject();
        try { for (String k : KEEP) if (m.has(k)) o.put(k, m.get(k)); } catch (Exception ignored) {}
        return o;
    }

    private static void remember(Context app, String key, List<JSONObject> list) {
        List<JSONObject> c = new ArrayList<>();
        for (JSONObject m : list) c.add(compact(m));
        MEM.put(key, new Hit(System.currentTimeMillis(), c));
        Net.SIDE.execute(() -> saveDisk(app));
    }

    private static void loadDisk(Context app) {
        synchronized (DISK) {
            if (diskLoaded) return;
            diskLoaded = true;
            try {
                File f = new File(app.getCacheDir(), FILE);
                if (!f.exists()) return;
                byte[] b = new byte[(int) Math.min(f.length(), 2L * 1024 * 1024)];
                try (FileInputStream in = new FileInputStream(f)) { int n = 0, r; while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r; }
                JSONArray e = new JSONObject(new String(b, StandardCharsets.UTF_8)).optJSONArray("e");
                if (e == null) return;
                for (int i = 0; i < e.length(); i++) {      // do mais antigo para o mais recente: a ordem da LRU fica certa
                    JSONObject o = e.optJSONObject(i);
                    JSONArray l = o == null ? null : o.optJSONArray("l");
                    if (l == null || o.optString("k").isEmpty() || MEM.get(o.optString("k")) != null) continue;
                    List<JSONObject> list = new ArrayList<>();
                    for (int j = 0; j < l.length(); j++) { JSONObject m = l.optJSONObject(j); if (m != null) list.add(m); }
                    if (!list.isEmpty()) MEM.put(o.optString("k"), new Hit(o.optLong("t"), list));
                }
            } catch (Throwable ignored) {}
        }
    }

    private static void saveDisk(Context app) {
        synchronized (DISK) {
            try {
                JSONArray e = new JSONArray();
                for (java.util.Map.Entry<String, Hit> en : MEM.snapshot().entrySet()) {     // do menos usado para o mais usado
                    if (!fresh(en.getValue())) continue;
                    JSONArray l = new JSONArray();
                    for (JSONObject m : en.getValue().list) l.put(m);
                    e.put(new JSONObject().put("k", en.getKey()).put("t", en.getValue().at).put("l", l));
                }
                File f = new File(app.getCacheDir(), FILE), tmp = new File(app.getCacheDir(), FILE + ".tmp");
                try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(new JSONObject().put("v", 1).put("e", e).toString().getBytes(StandardCharsets.UTF_8)); }
                if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f); }
            } catch (Throwable ignored) {}
        }
    }
}
