package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.net.Uri;
import android.util.LruCache;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Fotos do elenco, seguindo o contrato partilhado com a web e o Mac (tools/elenco-fotos/CONTRATO.md; os mesmos casos em tools/elenco-fotos/fixtures.json):
 * um pedido em lote à API da Wikipédia (miniatura de 185 px, descrição curta e marca de desambiguação); só vale a página de uma PESSOA (isPerson);
 * se a primeira página não é de uma pessoa, uma segunda tentativa em lote com "Nome (actor)", "(actress)", "(director)" e "(filmmaker)".
 * Cache por nome, LRU de 240 nomes, 30 dias para acertos e 3 dias para falhas (memória e um ficheiro pequeno em disco). Uma falha de rede, HTTP ou JSON
 * nunca é guardada. Tudo fora da thread da tela, com limite de tempo de 7 s. Nunca regista nomes nem endereços no log de erros.
 */
final class CastPhotos {
    private CastPhotos() {}

    /** chamado sempre na thread principal; url vazio = sem foto (resposta definitiva) */
    interface Cb { void on(String name, String url); }

    private static final String WIKI_API = "https://en.wikipedia.org/w/api.php";
    private static String api = WIKI_API;
    private static boolean test;

    /** só nos testes (emulador): um servidor de mentira em http://10.0.2.2:porta/ que imita a API da Wikipédia em /wiki/w/api.php */
    static void useTestBase(String b) {
        if (b == null || !b.startsWith("http://10.0.2.2")) return;
        api = (b.endsWith("/") ? b : b + "/") + "wiki/w/api.php";
        test = true;
    }

    static final int TIMEOUT_MS = 7000, MAX_NAMES = 12, MAX_RETRY_TITLES = 48, MAX_ENTRIES = 240;
    static final long HIT_TTL_MS = 30L * 24 * 3600 * 1000, MISS_TTL_MS = 3L * 24 * 3600 * 1000;
    private static final String FILE = "cast-photos-v1.json";
    private static final String[] SUFFIX = {" (actor)", " (actress)", " (director)", " (filmmaker)"};

    private static final class Entry {
        final String url; final long at;      // url vazio = "não há foto"
        Entry(String url, long at) { this.url = url; this.at = at; }
        boolean fresh() { return System.currentTimeMillis() - at <= (url.isEmpty() ? MISS_TTL_MS : HIT_TTL_MS); }
    }

    private static final LruCache<String, Entry> MEM = new LruCache<>(MAX_ENTRIES);
    private static final Object DISK = new Object();
    private static boolean diskLoaded;

    static String keyOf(String name) { return name == null ? "" : name.trim().toLowerCase(Locale.ROOT); }

    /** só alfabeto latino (letras até U+024F e U+1E00-U+1EFF, mais . ' ’ - e espaço): a Wikipédia em inglês não acharia os outros */
    private static final Pattern NOT_LATIN = Pattern.compile("[^\\u0000-\\u024F\\u1E00-\\u1EFF.'’\\- ]");
    static boolean latin(String n) { return !NOT_LATIN.matcher(n).find(); }

    // ---------- "esta página é de uma pessoa?" (a mesma regra de ui/js/pessoas.js; casos partilhados em fixtures.json) ----------

    private static final Pattern PERSON = Pattern.compile("\\b(actor|actress|actors|director|filmmaker|film[- ]maker|producer|screenwriter|writer|comedian|presenter|host|singer|musician|rapper|model|voice|stunt|stuntman|cinematographer|composer|personality|performer|dancer|athlete|boxer|martial artist|wrestler|footballer|player|born \\d{4})\\b|\\(\\d{4}\\s*[-–]\\s*\\d{0,4}\\)", Pattern.CASE_INSENSITIVE);
    private static final Pattern NOTPERSON = Pattern.compile("\\b(film|movie|series|television series|tv series|album|song|novel|band|episode|disambiguation|topics referred)\\b(?!\\s*(maker|director|producer))", Pattern.CASE_INSENSITIVE);
    private static final Pattern STARTS_YEAR = Pattern.compile("^\\d{4}\\s");
    private static final Pattern WORK_OF = Pattern.compile("\\b(film|movie|series|album|song|novel)\\s+(by|directed|from|starring)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern BORN = Pattern.compile("\\bborn\\b", Pattern.CASE_INSENSITIVE);

    static boolean isPerson(String desc, boolean disambiguation) {
        if (disambiguation) return false;
        if (desc == null || desc.isEmpty()) return false;
        if (STARTS_YEAR.matcher(desc).find() || WORK_OF.matcher(desc).find()) return false;
        return PERSON.matcher(desc).find() || (!NOTPERSON.matcher(desc).find() && BORN.matcher(desc).find());
    }

    // ---------- a resposta da API ----------

    /** o que a resposta diz de um título pedido */
    static final class Page {
        final boolean missing, person; final String url;
        Page(boolean missing, boolean person, String url) { this.missing = missing; this.person = person; this.url = url; }
    }

    /** resolve "normalized" e "redirects" da resposta até à página final de cada título pedido */
    static final class Lookup {
        private final Map<String, String> alias = new HashMap<>(), byTitle = new HashMap<>();
        private final Map<String, JSONObject> pages = new HashMap<>();

        Lookup(JSONObject query) {
            if (query == null) return;
            for (String k : new String[]{"normalized", "redirects"}) {
                JSONArray a = query.optJSONArray(k);
                if (a != null) for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null) alias.put(o.optString("from"), o.optString("to")); }
            }
            JSONObject ps = query.optJSONObject("pages");
            if (ps != null) {
                java.util.Iterator<String> it = ps.keys();
                while (it.hasNext()) { JSONObject p = ps.optJSONObject(it.next()); if (p != null) pages.put(p.optString("title"), p); }
            }
        }

        Page of(String title) {
            String x = title;
            for (int seen = 0; alias.containsKey(x) && seen < 4; seen++) x = alias.get(x);
            JSONObject p = pages.get(x);
            if (p == null || p.has("missing")) return new Page(true, false, "");
            JSONObject t = p.optJSONObject("thumbnail");
            String u = t == null ? "" : t.optString("source", "");
            if (!(u.startsWith("https://") || (test && u.startsWith("http://10.0.2.2")))) u = "";
            JSONObject pp = p.optJSONObject("pageprops");
            return new Page(false, isPerson(p.optString("description", ""), pp != null && pp.has("disambiguation")), u);
        }
    }

    // ---------- pedir ----------

    /**
     * As fotos dos {@code names} (os que se veem na ficha): o que já se sabe responde logo na própria chamada (thread principal); o resto vai, num só pedido
     * em lote, fora da thread da tela. Chamar na thread principal.
     */
    static void resolve(Context c, List<String> names, Cb cb) {
        final List<String> todo = new ArrayList<>();
        for (String n : names) {
            String k = keyOf(n);
            if (k.isEmpty()) continue;
            Entry e = MEM.get(k);
            if (e != null && e.fresh()) { cb.on(n, e.url); continue; }
            if (!latin(n)) { MEM.put(k, new Entry("", System.currentTimeMillis())); cb.on(n, ""); continue; }
            todo.add(n);
        }
        if (todo.isEmpty()) return;
        final Context app = c.getApplicationContext();
        Net.SIDE.execute(() -> { try { work(app, todo, cb); } catch (Throwable ignored) {} });
    }

    private static void done(String name, String url, Cb cb) {
        MEM.put(keyOf(name), new Entry(url, System.currentTimeMillis()));
        Net.MAIN.post(() -> cb.on(name, url));
    }

    private static void work(Context app, List<String> todo, Cb cb) {
        loadDisk(app);
        List<String> run = new ArrayList<>();
        for (String n : todo) {
            Entry e = MEM.get(keyOf(n));
            if (e != null && e.fresh()) { final String u = e.url; Net.MAIN.post(() -> cb.on(n, u)); } else run.add(n);
        }
        if (run.isEmpty()) return;
        if (run.size() > MAX_NAMES) run = new ArrayList<>(run.subList(0, MAX_NAMES));
        JSONObject q = query(run);
        if (q == null) return;                       // falha de rede, HTTP ou JSON: não se grava nada
        Lookup look = new Lookup(q);
        List<String> retry = new ArrayList<>();
        for (String n : run) {
            Page r = look.of(n);
            if (r.person && !r.url.isEmpty()) done(n, r.url, cb);
            else if (r.missing) done(n, "", cb);
            else if (!r.person) retry.add(n);        // desambiguação ou página de outra coisa
            else done(n, "", cb);                    // é uma pessoa, mas a página não tem foto
        }
        if (!retry.isEmpty()) {
            List<String> titles = new ArrayList<>();
            for (String n : retry) for (String s : SUFFIX) titles.add(n + s);
            if (titles.size() > MAX_RETRY_TITLES) titles = titles.subList(0, MAX_RETRY_TITLES);
            JSONObject q2 = query(titles);
            if (q2 != null) {
                Lookup l2 = new Lookup(q2);
                for (String n : retry) {
                    String url = "";
                    for (String s : SUFFIX) { Page r = l2.of(n + s); if (r.person && !r.url.isEmpty()) { url = r.url; break; } }
                    done(n, url, cb);
                }
            }
        }
        saveDisk(app);
    }

    /** o pedido em lote (null se falhou); a resposta sem "query" conta como vazia */
    private static JSONObject query(List<String> titles) {
        try {
            StringBuilder t = new StringBuilder();
            for (String s : titles) { if (t.length() > 0) t.append('|'); t.append(s); }
            String url = api + "?action=query&format=json&origin=*&redirects=1&prop=pageimages%7Cdescription%7Cpageprops&ppprop=disambiguation&piprop=thumbnail&pithumbsize=185&titles=" + Uri.encode(t.toString());
            String body = Net.get(url, TIMEOUT_MS, "FramePlay/" + io.github.gabrielxyz404.gabiflix.BuildConfig.VERSION_NAME);
            JSONObject q = new JSONObject(body).optJSONObject("query");
            return q != null ? q : new JSONObject();
        } catch (Throwable e) { return null; }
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
                for (Map.Entry<String, Entry> en : MEM.snapshot().entrySet()) {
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
