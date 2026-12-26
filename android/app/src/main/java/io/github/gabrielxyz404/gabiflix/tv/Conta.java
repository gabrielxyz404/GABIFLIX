package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import io.github.gabrielxyz404.gabiflix.EpisodeFlow;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Conta do serviço de origem e dados do FramePlay:
 * login, addons da conta, biblioteca (Mais Tarde / Continuar assistindo), títulos, fontes e os catálogos do FramePlay.
 */
final class Conta {
    private Conta() {}

    static String API = "https://frameplay-contas.frameplay-casa.workers.dev/api/";
    /** só nos testes: a API da conta e o Cinemeta de mentira numa máquina de teste (emulador: http://10.0.2.2:porta/) */
    static void useTestApi(String base) {
        if (base == null || !base.startsWith("http://10.0.2.2")) return;
        if (!base.endsWith("/")) base += "/";
        API = base + "api/"; CINEMETA = base + "cinemeta"; TMDB = base + "tmdb/";
        CastPhotos.useTestBase(base);   // a Wikipédia de mentira (fotos do elenco) está no mesmo servidor de teste
    }

    /** só nos testes: a API é a máquina de teste do emulador (http://10.0.2.2:porta/) */
    static boolean testApi() { return API.startsWith("http://10.0.2.2"); }

    /** só nos testes: entra com uma conta de mentira, SEM biblioteca de mentira (a biblioteca vem da API de teste, pelo caminho de verdade) */
    static void testLogin(Context c) {
        if (testApi() && authKey(c) == null) prefs(c).edit().putString("authKey2", "teste").putString("email2", "teste@frameplay.test").apply();
    }

    /** só nos testes (capturas, com a biblioteca de mentira): parece ter sessão iniciada, para os botões que a pedem */
    static void testLoginLocal(Context c) {
        if (authKey(c) == null) prefs(c).edit().putString("authKey2", "teste").putString("email2", "teste@frameplay.test").apply();
    }

    /** só nos testes: a conta de mentira passa a parecer a de um convidado (entrou por código: sem e-mail, com o nome que o dono lhe deu) */
    static void testGuest(Context c) { if (isTestLogin(c)) prefs(c).edit().putString("email2", "").putString("name2", "Marta").apply(); }

    /** só nos testes: avança o relógio dos endereços com hora/dia (para simular "abrir uma hora depois" sem mexer no relógio do aparelho) */
    private static volatile long shiftMs;
    static void testShiftHours(int h) { if (testApi()) shiftMs = h * 3600_000L; }
    private static long clock() { return System.currentTimeMillis() + shiftMs; }

    static String site() { return io.github.gabrielxyz404.gabiflix.Site.resolve(); }
    static String CINEMETA = "https://v3-cinemeta.strem.io";
    /** o addon público TMDB (sem chave): pesquisa pelo nome na língua da app e fichas localizadas */
    static String TMDB = "https://tmdb.elfhosted.com/";

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("gf-tv", Context.MODE_PRIVATE); }
    static String authKey(Context c) { return prefs(c).getString("authKey2", null); }
    static String email(Context c) { return prefs(c).getString("email2", null); }
    /** o que se mostra como conta: o e-mail; nas contas por código (sem e-mail), o nome que o dono lhes deu */
    static String label(Context c) {
        String e = email(c);
        if (e == null) return "";
        if (!e.isEmpty()) return e;
        String n = prefs(c).getString("name2", "");
        return n.isEmpty() ? Tr.t("Convidado") : n;
    }
    /** o nome que o convite deu a quem entrou por código; vazio nas contas com e-mail */
    static String guestName(Context c) {
        return "".equals(email(c)) ? prefs(c).getString("name2", "").replaceAll("\\s+", " ").trim() : "";
    }
    static boolean loggedIn(Context c) { return authKey(c) != null; }
    /** só nos testes: a conta de mentira de testLogin (não passa por «Quem está a ver?») */
    static boolean isTestLogin(Context c) { return "teste".equals(authKey(c)); }

    /** esquece addons e biblioteca guardados (vêm de novo no próximo pedido) */
    static void forget() { addons = null; LIB.clear(); }

    static void logout(Context c) {
        prefs(c).edit().clear().apply();
        addons = null;
        LIB.clear();
        Perfis.clear();
    }

    // ---------- perfis da conta (até 5; a biblioteca é por perfil, os addons são da conta) ----------
    static JSONObject profilesGet(Context c) throws Exception { return api(c, "profilesGet", new JSONObject().put("type", "ProfilesGet")).getJSONObject("result"); }
    static JSONObject profileCreate(Context c, JSONObject p) throws Exception { return api(c, "profileCreate", new JSONObject(p.toString()).put("type", "ProfileCreate")).getJSONObject("result"); }
    static JSONObject profileUpdate(Context c, JSONObject p) throws Exception { return api(c, "profileUpdate", new JSONObject(p.toString()).put("type", "ProfileUpdate")).getJSONObject("result"); }
    static void profileDelete(Context c, String id) throws Exception { api(c, "profileDelete", new JSONObject().put("type", "ProfileDelete").put("id", id)); }

    /** pedido da biblioteca DO PERFIL em uso; sem perfil escolhido nunca se toca na biblioteca (a antiga, sem perfil, fica como está). Nos testes sem perfil o corpo segue como era. */
    private static JSONObject libApi(Context c, String method, JSONObject body) throws Exception {
        String pid = Perfis.id();
        if (pid != null) body.put("profileId", pid);
        else if (!testApi()) throw new IllegalStateException("sem perfil");
        return api(c, method, body);
    }

    // ---------- conta ----------
    static void login(Context c, String email, String password) throws Exception {
        saveSession(c, postTo("login", new JSONObject().put("type", "Login").put("email", email).put("password", password).put("facebook", false)), email);
    }

    /** cria a conta no servidor próprio (só e-mails autorizados) e entra */
    static void register(Context c, String email, String password) throws Exception {
        saveSession(c, postTo("register", new JSONObject().put("type", "Register").put("email", email).put("password", password)), email);
    }

    /** conta por código de convite (sem e-mail nem palavra-passe): a 1.ª vez cria-a, depois entra nela */
    static void codeLogin(Context c, String code) throws Exception {
        JSONObject res = postTo("codeLogin", new JSONObject().put("type", "CodeLogin").put("code", code));
        saveSession(c, res, "");
        JSONObject user = res.getJSONObject("result").optJSONObject("user");
        if (user != null) prefs(c).edit().putString("name2", user.optString("name", "")).apply();
    }

    private static void saveSession(Context c, JSONObject res, String email) throws Exception {
        prefs(c).edit().clear().putString("authKey2", res.getJSONObject("result").getString("authKey")).putString("email2", email).apply();   // clear: apaga também a sessão antiga do Stremio
        addons = null;
        LIB.clear();
    }

    /** pedido à API; erros da conta (JSON com error, ou HTTP 429) viram ContaErro com a frase pronta */
    private static JSONObject postTo(String method, JSONObject body) throws Exception {
        String txt;
        try { txt = Net.post(API + method, body.toString()); }
        catch (java.io.IOException io) {
            String m = io.getMessage() == null ? "" : io.getMessage();
            if (m.startsWith("HTTP 429")) throw ContaErro.of(429, null);
            throw io;
        }
        JSONObject res = new JSONObject(txt);
        if (res.has("error")) {
            Object e = res.opt("error");
            int code = e instanceof JSONObject ? ((JSONObject) e).optInt("code", 0) : 0;
            throw ContaErro.of(code, e instanceof JSONObject ? ((JSONObject) e).optString("message", "") : String.valueOf(e));
        }
        return res;
    }

    private static JSONObject api(Context c, String method, JSONObject body) throws Exception {
        body.put("authKey", authKey(c));
        try { return postTo(method, body); }
        catch (ContaErro e) { if (e.code == 1) logout(c); throw e; }   // sessão recusada: sai (voltam os ecrãs de entrar)
    }

    // ---------- addons da conta ----------
    // Cada dado tem a sua trava: antes os dois métodos eram "static synchronized" na MESMA trava (a classe), então o pedido da biblioteca
    // inteira (vários segundos) segurava o pedido dos addons, e o "Assistir" do destaque só mostrava as fontes depois de a biblioteca chegar.
    // Os campos são volatile porque a tela os lê (cachedItem, inLibrary, resumeFor) sem trava.
    private static final Object ADDONS_LOCK = new Object();
    private static volatile List<JSONObject> addons;

    static List<JSONObject> addons(Context c) throws Exception {
        List<JSONObject> have = addons;
        if (have != null) return have;
        synchronized (ADDONS_LOCK) {
            if (addons != null) return addons;
            List<JSONObject> out = new ArrayList<>();
            if (loggedIn(c)) {
                JSONArray arr = api(c, "addonCollectionGet", new JSONObject().put("type", "AddonCollectionGet").put("update", true))
                        .getJSONObject("result").optJSONArray("addons");
                if (arr != null) for (int i = 0; i < arr.length(); i++) out.add(arr.getJSONObject(i));
            }
            addons = out;
            return out;
        }
    }

    /** o addon dá fontes para este tipo/código? */
    static boolean servesStreams(JSONObject addon, String type, String id) { return serves(addon, "stream", type, id); }

    /** o addon dá legendas para este tipo/código (movie/series)? */
    static boolean servesSubtitles(JSONObject addon, String type, String id) { return serves(addon, "subtitles", type, id); }

    static boolean serves(JSONObject addon, String resource, String type, String id) {
        JSONObject m = addon.optJSONObject("manifest");
        if (m == null) return false;
        JSONArray res = m.optJSONArray("resources");
        if (res == null) return false;
        for (int i = 0; i < res.length(); i++) {
            Object r = res.opt(i);
            JSONArray types = m.optJSONArray("types"), prefixes = m.optJSONArray("idPrefixes");
            if (r instanceof String) { if (!resource.equals(r)) continue; }
            else if (r instanceof JSONObject) {
                JSONObject o = (JSONObject) r;
                if (!resource.equals(o.optString("name"))) continue;
                if (o.has("types")) types = o.optJSONArray("types");
                if (o.has("idPrefixes")) prefixes = o.optJSONArray("idPrefixes");
            } else continue;
            if (types != null && !contains(types, type)) continue;
            if (prefixes != null && prefixes.length() > 0) {
                boolean ok = false;
                for (int k = 0; k < prefixes.length(); k++) if (id.startsWith(prefixes.optString(k))) { ok = true; break; }
                if (!ok) continue;
            }
            return true;
        }
        return false;
    }

    private static boolean contains(JSONArray a, String v) {
        for (int i = 0; i < a.length(); i++) if (v.equals(a.optString(i))) return true;
        return false;
    }

    /** os addons que dão fontes para este vídeo, no formato que o player lê: [{"n":nome,"b":endereço}] ("[]" se ainda não carregaram) */
    static String streamBases(String type, String videoId) {
        JSONArray out = new JSONArray();
        List<JSONObject> list = addons;
        if (list != null) for (JSONObject a : list) {
            try {
                if (!servesStreams(a, type, videoId)) continue;
                JSONObject m = a.optJSONObject("manifest");
                out.put(new JSONObject().put("n", m != null ? m.optString("name", "Addon") : "Addon").put("b", base(a)));
            } catch (JSONException ignored) {}
        }
        return out.toString();
    }

    /** os addons da conta que dão legendas para este vídeo, como o player lê: [{"n":nome,"b":endereço}]. O OpenSubtitles v3 fica de fora (é fixo no player).
     *  O endereço pode levar uma chave pessoal: só vai no extra do player, nunca em logs nem relatórios. */
    static String subtitleBases(String type, String videoId) {
        JSONArray out = new JSONArray();
        if (!"movie".equals(type) && !"series".equals(type)) return out.toString();
        List<JSONObject> list = addons;
        if (list != null) for (JSONObject a : list) {
            try {
                String b = base(a);
                if (!b.startsWith("http") || b.startsWith("https://opensubtitles-v3.strem.io") || !servesSubtitles(a, type, videoId)) continue;
                JSONObject m = a.optJSONObject("manifest");
                out.put(new JSONObject().put("n", m != null ? m.optString("name", "Addon") : "Addon").put("b", b));
            } catch (JSONException ignored) {}
        }
        return out.toString();
    }

    static String base(JSONObject addon) {
        return addon.optString("transportUrl").replaceAll("/manifest\\.json.*$", "");
    }

    /** uma fonte de vídeo */
    static final class Source {
        String addon, name, title, url;
        long savedAt;   // quando foi tocada (só nas fontes guardadas); 0 = não se sabe
        boolean torrent;
        String hdrFmt; // formato HDR (calculado uma vez em SourcePicker.parse)
        String langs; // bandeiras dos áudios (calculado uma vez em SourcePicker.parse)
        long videoSize; // behaviorHints.videoSize (bytes), 0 se não veio: só serve quando o texto não traz o tamanho
        String file;  // behaviorHints.filename do stream (só ajuda a descobrir o idioma do áudio); null: não veio
    }

    interface SourcesCb { void update(List<Source> all, boolean finished); }

    private static final StreamJobs JOBS = new StreamJobs(System::currentTimeMillis);

    /** pergunta a todos os addons ao mesmo tempo; avisa a cada resposta (links diretos primeiro). Se a página do título já começou a perguntar (prefetchStreams), mostra já o que chegou */
    static void streams(Context c, String type, String videoId, SourcesCb cb) {
        JOBS.join(type + "|" + videoId, job -> startStreams(c, type, videoId, job), cb);
    }

    /** quem só quer ver o que chega (as etiquetas de qualidade da ficha): junta-se ao pedido já em curso, sem começar nenhum. false se não há pedido válido */
    static boolean observeStreams(String type, String videoId, SourcesCb cb) {
        return type != null && videoId != null && JOBS.observe(type + "|" + videoId, cb);
    }

    /** a página de um título começa a perguntar aos addons antes de o usuário tocar em Assistir (só com conta: sem conta não há addons) */
    static void prefetchStreams(Context c, String type, String videoId) {
        if (type == null || videoId == null || videoId.isEmpty() || !loggedIn(c)) return;
        JOBS.prefetch(type + "|" + videoId, job -> startStreams(c, type, videoId, job));
    }

    private static void startStreams(Context c, String type, String videoId, StreamJobs.Job job) {
        Net.async(() -> addons(c), (list, err) -> {
            if (list == null) { job.expect(0); return; }
            List<JSONObject> serving = new ArrayList<>();
            for (JSONObject a : list) if (servesStreams(a, type, videoId)) serving.add(a);
            if (serving.isEmpty()) { job.expect(0); return; }
            job.expect(serving.size());
            for (JSONObject a : serving) {
                String name = a.optJSONObject("manifest") != null ? a.optJSONObject("manifest").optString("name", "Addon") : "Addon";
                String url = base(a) + "/stream/" + Uri.encode(type) + "/" + Uri.encode(videoId) + ".json";
                Net.asyncAddon(() -> parseStreams(Net.get(url), name), (got, e) -> job.answer(got));
            }
        });
    }

    /** stream que só abre uma página/vídeo no navegador: externalUrl, ytId ou sem link http(s) direto. O torrent (infoHash) e o link direto não são. */
    static boolean isWebLink(JSONObject s) {
        if (s == null) return true;
        if (!s.optString("infoHash", "").isEmpty()) return false;
        if (!s.optString("ytId", "").isEmpty()) return true;
        String u = s.optString("url", "");
        return !(u.startsWith("http://") || u.startsWith("https://"));
    }

    static List<Source> parseStreams(String json, String addon) throws JSONException {
        List<Source> out = new ArrayList<>();
        JSONArray arr = new JSONObject(json).optJSONArray("streams");
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject s = arr.optJSONObject(i);
            if (s == null) continue;
            if (isWebLink(s)) continue;   // link da internet (externalUrl, YouTube, página): abriria o navegador, não é uma fonte
            Source src = new Source();
            src.addon = addon;
            src.name = s.optString("name", addon).replace('\n', ' ').trim();
            src.title = s.optString("title", s.optString("description", "")).trim();
            JSONObject hints = s.optJSONObject("behaviorHints");
            if (hints != null) { String fn = hints.optString("filename", "").trim(); if (!fn.isEmpty()) src.file = fn; src.videoSize = hints.optLong("videoSize", 0); }
            src.url = s.optString("url", null);
            if (src.url != null && !src.url.startsWith("http")) src.url = null;
            src.torrent = src.url == null;
            if (src.url == null && !s.has("infoHash")) continue; // YouTube e outros: não servem aqui
            out.add(src);
        }
        return out;
    }

    /** o código do vídeo do YouTube do trailer de um meta do Cinemeta: trailerStreams[0].ytId (ou .yt) e, em reserva, trailers[0].source. null se não houver (ou se não parecer um código) */
    static String trailerId(JSONObject meta) {
        if (meta == null) return null;
        try {
            String id = null;
            JSONArray ts = meta.optJSONArray("trailerStreams");
            JSONObject t0 = ts != null ? ts.optJSONObject(0) : null;
            if (t0 != null) { id = t0.optString("ytId", ""); if (id.isEmpty()) id = t0.optString("yt", ""); }
            if (id == null || id.isEmpty()) {
                JSONArray tr = meta.optJSONArray("trailers");
                JSONObject r0 = tr != null ? tr.optJSONObject(0) : null;
                if (r0 != null) id = r0.optString("source", "");
            }
            return id != null && id.matches("[A-Za-z0-9_-]{6,20}") ? id : null;
        } catch (Exception e) { return null; }
    }

    // ---------- títulos ----------
    static JSONObject meta(String type, String id) throws Exception {
        String other = "movie".equals(type) ? "series" : "series".equals(type) ? "movie" : null;
        JSONObject m;
        try { m = metaOf(type, id); }
        catch (Exception first) {
            // o Cinemeta põe nos catálogos itens cuja ficha só existe no outro tipo (devolve {} com 200): tenta o outro e fica com o que funcionou
            if (other == null) throw first;
            try { m = metaOf(other, id); } catch (Exception second) { throw first; }
        }
        // pedida como filme, a ficha de uma série pode vir pobre (sem episódios, 1 min): tenta também «series» e fica com a que tem temporadas
        if ("movie".equals(type) && !hasSeasons(m) && runtimeMin(m) < 5) {
            try { JSONObject o = metaOf("series", id); if (hasSeasons(o)) m = o; } catch (Exception ignored) { }
        }
        try { if (hasSeasons(m) && !"series".equals(m.optString("type"))) m.put("type", "series"); } catch (Exception ignored) { }
        return m;
    }

    private static boolean hasSeasons(JSONObject m) {
        JSONArray v = m == null ? null : m.optJSONArray("videos");
        if (v == null) return false;
        for (int i = 0; i < v.length(); i++) { JSONObject o = v.optJSONObject(i); if (o != null && o.optInt("season", 0) > 0 && o.optInt("episode", 0) > 0) return true; }
        return false;
    }

    private static int runtimeMin(JSONObject m) {
        java.util.regex.Matcher r = java.util.regex.Pattern.compile("^\\s*(\\d+)").matcher(m.optString("runtime", ""));
        return r.find() ? Integer.parseInt(r.group(1)) : 0;
    }

    private static JSONObject metaOf(String type, String id) throws Exception {
        JSONObject m = new JSONObject(Net.getCached(CINEMETA + "/meta/" + Uri.encode(type) + "/" + Uri.encode(id) + ".json")).getJSONObject("meta");
        if (!m.has("type")) m.put("type", type);
        return m;
    }

    /** os ficheiros de sinopses já lidos (um por final do código): ler e interpretar cada um só uma vez, não a cada título */
    private static final android.util.LruCache<String, JSONObject> DESC_SHARDS = new android.util.LruCache<>(6);

    /** sinopse em português (gerada todo dia pelo FramePlay) */
    static String ptDescription(String id) {
        try {
            String shard = id.length() >= 2 ? id.substring(id.length() - 2) : "00";
            if (shard.length() != 2 || !Character.isDigit(shard.charAt(0)) || !Character.isDigit(shard.charAt(1))) return null;
            // sem "?v=dia": o endereço muda de dia para dia e a cache de disco com ETag (Net.init) nunca devolvia 304; o GitHub Pages já diz max-age=600 + ETag
            String url = site() + "data/desc/" + shard + ".json";
            JSONObject d = DESC_SHARDS.get(url);
            if (d == null) { d = new JSONObject(Net.getCached(url)); DESC_SHARDS.put(url, d); }
            String s = d.optString(id, null);
            return s == null || s.isEmpty() ? null : s;
        } catch (Exception e) { return null; }
    }

    private static final android.util.LruCache<String, JSONObject> LOCAL_META = new android.util.LruCache<>(8);
    private static volatile long localBadUntil;

    /**
     * A ficha na língua da interface (es/fr/de) pelo addon público TMDB (sem chave): sinopse e nomes/sinopses dos episódios. null: língua portuguesa ou inglesa
     * (o Cinemeta já é inglês), erro, tempo esgotado ou a fonte falhou há menos de um minuto: quem chama fica com o inglês do Cinemeta.
     */
    static JSONObject localMeta(String type, String id) {
        String lg = Tr.lang(), tag = "es".equals(lg) ? "es-ES" : "fr".equals(lg) ? "fr-FR" : "de".equals(lg) ? "de-DE" : null;
        if (tag == null || id == null || !id.matches("tt\\d+") || !("movie".equals(type) || "series".equals(type))) return null;
        if (System.currentTimeMillis() < localBadUntil) return null;
        String url = "https://tmdb.elfhosted.com/" + Uri.encode("{\"language\":\"" + tag + "\"}") + "/meta/" + type + "/" + id + ".json";
        JSONObject hit = LOCAL_META.get(url);
        if (hit != null) return hit;
        try {
            JSONObject m = new JSONObject(Net.get(url, 6000)).optJSONObject("meta");
            if (m == null) return null;
            LOCAL_META.put(url, m);
            return m;
        } catch (Exception e) { localBadUntil = System.currentTimeMillis() + 60_000L; return null; }
    }

    /** sinopse na língua da interface: a portuguesa (data/desc), a do addon TMDB em es/fr/de; null em inglês (usa-se a do Cinemeta) ou sem resultado */
    static String description(String type, String id) {
        if ("pt".equals(Tr.lang())) return ptDescription(id);
        JSONObject l = localMeta(type, id);
        String d = l == null ? "" : l.optString("description", "").trim();
        return d.isEmpty() ? null : d;
    }

    /** põe na ficha do Cinemeta a sinopse («gfDesc») e os nomes/sinopses dos episódios da ficha local (por temporada:episódio) */
    static void applyLocal(JSONObject m, JSONObject loc) {
        if (m == null || loc == null) return;
        try {
            String d = loc.optString("description", "").trim();
            if (!d.isEmpty()) m.put("gfDesc", d);
            JSONArray lv = loc.optJSONArray("videos"), mv = m.optJSONArray("videos");
            if (lv == null || mv == null) return;
            java.util.HashMap<String, JSONObject> by = new java.util.HashMap<>();
            for (int i = 0; i < lv.length(); i++) { JSONObject v = lv.optJSONObject(i); if (v != null && v.has("season") && v.has("episode")) by.put(v.optInt("season") + ":" + v.optInt("episode"), v); }
            for (int i = 0; i < mv.length(); i++) {
                JSONObject v = mv.optJSONObject(i), e = v == null ? null : by.get(v.optInt("season") + ":" + v.optInt("episode"));
                if (e == null) continue;
                String n = e.optString("name", e.optString("title", "")).trim(), o = e.optString("overview", e.optString("description", "")).trim();
                if (!n.isEmpty()) { v.put("name", n); v.put("title", n); }
                if (!o.isEmpty()) { v.put("overview", o); v.put("description", o); }
            }
        } catch (JSONException ignored) {}
    }

    static List<JSONObject> search(String q) {
        return search(q, Net::get);
    }

    /** vários termos ao mesmo tempo (o nome inglês e o que se escreveu); o Cinemeta só sabe inglês */
    static List<JSONObject> search(List<String> terms, Fetch fetch) {
        if (terms.size() == 1) return search(terms.get(0), fetch);
        final List<List<JSONObject>> got = new ArrayList<>();
        List<Thread> ts = new ArrayList<>();
        for (int i = 0; i < terms.size(); i++) got.add(new ArrayList<JSONObject>());
        for (int i = 0; i < terms.size(); i++) {
            final int at = i;
            Thread t = new Thread(() -> { List<JSONObject> l = search(terms.get(at), fetch); synchronized (got) { got.set(at, l); } }, "gf-search-term");
            t.setPriority(Thread.NORM_PRIORITY - 1); t.start(); ts.add(t);
        }
        for (Thread t : ts) try { t.join(25000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        List<JSONObject> out = new ArrayList<>();
        synchronized (got) { for (List<JSONObject> l : got) out = LocalSearch.merge(out, l); }
        return out;
    }

    /** busca de um tipo no Cinemeta: o texto da resposta (ou erro) */
    interface Fetch { String get(String url) throws Exception; }

    /**
     * Filmes e séries são pedidos AO MESMO TEMPO (antes um depois do outro: a busca demorava a soma dos dois pedidos).
     * Os resultados saem na mesma ordem de antes: primeiro os filmes, depois as séries. Separado de {@link #search(String)} para o teste da JVM
     * trocar a rede por um pedido simulado.
     */
    static List<JSONObject> search(String q, Fetch fetch) {
        final String[] types = {"movie", "series"};
        final JSONArray[] got = new JSONArray[types.length];
        Thread other = new Thread(() -> got[1] = searchType(q, types[1], fetch), "gf-search-series");
        other.setPriority(Thread.NORM_PRIORITY - 1);
        other.start();
        got[0] = searchType(q, types[0], fetch);
        try { other.join(25000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        List<JSONObject> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int t = 0; t < types.length; t++) {
            JSONArray arr = got[t];   // got[1] foi escrito pela outra thread antes do join(): visível aqui
            if (arr != null) for (int i = 0; i < arr.length() && i < 80; i++) {
                JSONObject m = arr.optJSONObject(i);
                try { if (m != null && seen.add(m.optString("id"))) { if (!m.has("type")) m.put("type", types[t]); m.put("rr", 1.0 / (1 + i)); out.add(m); } } catch (JSONException ignored) {}
            }
        }
        return out;
    }

    private static JSONArray searchType(String q, String type, Fetch fetch) {
        JSONArray first = null;
        try { first = new JSONObject(fetch.get(CINEMETA + "/catalog/" + type + "/top/search=" + Uri.encode(q) + ".json")).optJSONArray("metas"); }
        catch (Exception e) { return null; }
        // 2.ª página (o Cinemeta dá ~20 por pedido): só se a 1.ª veio cheia; se falhar, ficam os da 1.ª
        if (first == null || first.length() < 15) return first;
        try {
            JSONArray more = new JSONObject(fetch.get(CINEMETA + "/catalog/" + type + "/top/search=" + Uri.encode(q) + "&skip=" + first.length() + ".json")).optJSONArray("metas");
            for (int i = 0; more != null && i < more.length() && first.length() < 80; i++) first.put(more.get(i));
        } catch (Exception ignored) {}
        return first;
    }

    // ---------- pesquisa pelo nome na língua da app (addon TMDB) ----------
    // O Cinemeta só conhece nomes em inglês («a besta» não dá «Beast»). O addon TMDB pesquisa nos nomes da língua pedida e devolve o título localizado com o código IMDb
    // (ou «tmdb:123», que se converte em «tt…» pela ficha do próprio addon; sem conversão o item fica de fora). Falha ou língua inglesa: lista vazia.
    private static final String TMDB_SEARCH_ID = "tmdb.search";
    private static final int TMDB_MAX = 6, TMDB_ALL = 20;   // os que precisam da ficha para saber o código; os que já o trazem
    /** «tmdb:123» -> «tt…»: não depende da língua, pede-se uma vez só */
    private static final java.util.Map<String, String> TMDB_IMDB = new ConcurrentHashMap<>();

    private static String enc(String s) {
        try { return java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20"); } catch (Exception e) { return s; }
    }

    static List<JSONObject> tmdbSearch(String q) { return tmdbSearch(q, Tr.lang(), u -> Net.get(u, 8000)); }

    /** separado de {@link #tmdbSearch(String)} para o teste da JVM trocar a rede por pedidos simulados (e a língua) */
    static List<JSONObject> tmdbSearch(String q, String lang, Fetch fetch) { return tmdbSearch(q, lang, fetch, null); }

    /** com «raw», junta lá as respostas inteiras (com elenco e realização), para a secção da pessoa (LocalSearch.person) */
    static List<JSONObject> tmdbSearch(String q, String lang, Fetch fetch, List<JSONObject> raw) { return tmdbSearch(java.util.Collections.singletonList(q == null ? "" : q), lang, fetch, raw); }

    /** o 1.º termo em todas as línguas; os outros só na 1.ª, que chega (o TMDB procura em todos os nomes que conhece) */
    static List<JSONObject> tmdbSearch(List<String> terms, String lang, Fetch fetch, List<JSONObject> raw) {
        // sempre em português E em inglês, seja qual for a língua da app: «a besta» e «beast» dão o mesmo filme (o TMDB também casa os títulos alternativos)
        final String[] langs = "en".equals(lang) ? new String[]{"en-US", "pt-PT"} : "es".equals(lang) ? new String[]{"es-ES", "en-US"} : "fr".equals(lang) ? new String[]{"fr-FR", "en-US"}
                : "de".equals(lang) ? new String[]{"de-DE", "en-US"} : new String[]{"pt-PT", "pt-BR", "en-US"};
        List<JSONObject> out = new ArrayList<>();
        final List<String[]> jobs = new ArrayList<>();
        for (int i = 0; i < terms.size(); i++) if (terms.get(i).trim().length() >= 2) for (int g = 0; g < (i == 0 ? langs.length : 1); g++) jobs.add(new String[]{langs[g], terms.get(i).trim()});
        if (jobs.isEmpty()) return out;
        final String[] types = {"movie", "series"};
        final List<List<JSONObject>> got = new ArrayList<>();
        final List<Thread> ts = new ArrayList<>();
        final List<List<JSONObject>> raws = new ArrayList<>();
        for (int i = 0; i < jobs.size() * types.length; i++) got.add(null);
        for (int i = 0; i < jobs.size() * types.length; i++) {
            final int at = i; final String tag = jobs.get(i / types.length)[0], q = jobs.get(i / types.length)[1], type = types[i % types.length];
            final List<JSONObject> all = new ArrayList<>();
            raws.add(all);
            Thread t = new Thread(() -> { List<JSONObject> l = tmdbOne(tag, type, q, fetch, all); synchronized (got) { got.set(at, l); } }, "gf-tmdb-search");
            t.setPriority(Thread.NORM_PRIORITY - 1); t.start(); ts.add(t);
        }
        long end = System.currentTimeMillis() + 9000;
        for (Thread t : ts) { try { t.join(Math.max(1, end - System.currentTimeMillis())); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; } }
        java.util.Map<String, JSONObject> seen = new java.util.HashMap<>();
        if (raw != null) for (List<JSONObject> l : raws) synchronized (l) { raw.addAll(l); }   // pela ordem das línguas, não pela de chegada
        synchronized (got) {
            // 1.ª língua primeiro (filmes e séries intercalados), depois as outras
            for (int g = 0; g < jobs.size(); g++) {
                List<JSONObject> a = got.get(g * 2), b = got.get(g * 2 + 1);
                int n = Math.max(a == null ? 0 : a.size(), b == null ? 0 : b.size());
                for (int i = 0; i < n; i++) for (List<JSONObject> l : java.util.Arrays.asList(a, b)) {
                    if (l == null || i >= l.size()) continue;
                    JSONObject m = l.get(i), first = seen.get(m.optString("id"));
                    try {
                        if (first == null) { JSONObject c = new JSONObject(m.toString()); seen.put(c.optString("id"), c); out.add(c); }
                        else {
                            first.put("rr", first.optDouble("rr", 0) + m.optDouble("rr", 0));   // várias listas com o título: mais popular
                            String nm = m.optString("name"), cur = first.optString("alt");   // e o nome nessa língua (pt, br, en) também conta como nome igual
                            if (!nm.isEmpty() && !nm.equals(first.optString("name")) && !("|" + cur + "|").contains("|" + nm + "|")) first.put("alt", cur.isEmpty() ? nm : cur + "|" + nm);
                        }
                    } catch (Exception ignored) {}
                }
            }
        }
        return out;
    }

    private static List<JSONObject> tmdbOne(String tag, String type, String q, Fetch fetch, List<JSONObject> all) {
        final String root = TMDB + enc("{\"language\":\"" + tag + "\"}");
        final List<JSONObject> cand = new ArrayList<>();
        try {
            JSONArray metas = new JSONObject(fetch.get(root + "/catalog/" + type + "/" + TMDB_SEARCH_ID + "/search=" + enc(q) + ".json")).optJSONArray("metas");
            int fichas = 0;
            for (int i = 0; metas != null && i < metas.length(); i++) {
                JSONObject m = metas.optJSONObject(i);
                if (m != null && !m.optString("name").isEmpty()) synchronized (all) { all.add(new JSONObject(m.toString()).put("type", type)); }
                if (cand.size() >= TMDB_ALL) continue;
                if (m == null || m.optString("name").isEmpty()) continue;
                String id = m.optString("id");
                if (!id.matches("tt\\d+") && !id.matches("tmdb:\\d+")) continue;
                JSONObject o = new JSONObject(m.toString()); o.put("type", type);
                if (LocalSearch.isJunk(o)) continue;
                if (!id.startsWith("tt") && !o.optString("imdb_id").matches("tt\\d+") && ++fichas > TMDB_MAX) continue;
                cand.add(o);
            }
        } catch (Exception e) { return new ArrayList<>(); }
        // «tmdb:123» -> «tt…» pela ficha do addon, todos ao mesmo tempo (um depois do outro eram ~1-2 s cada); o que não converte fica de fora
        final String[] tt = new String[cand.size()];
        List<Thread> ts = new ArrayList<>();
        for (int i = 0; i < cand.size(); i++) {
            final int at = i; final String id = cand.get(i).optString("id");
            if (id.startsWith("tt")) { tt[at] = id; continue; }
            String own = cand.get(i).optString("imdb_id");   // o resultado já traz o código IMDb: sem pedir a ficha
            if (own.matches("tt\\d+")) { tt[at] = own; continue; }
            String known = TMDB_IMDB.get(type + "/" + id);
            if (known != null) { tt[at] = known; continue; }
            Thread t = new Thread(() -> {
                try {
                    JSONObject meta = new JSONObject(fetch.get(root + "/meta/" + type + "/" + enc(id) + ".json")).optJSONObject("meta");
                    String x = meta == null ? "" : meta.optString("imdb_id");
                    if (!x.matches("tt\\d+")) x = meta == null ? "" : meta.optString("id");
                    if (x.matches("tt\\d+")) { tt[at] = x; TMDB_IMDB.put(type + "/" + id, x); }
                } catch (Exception ignored) {}
            }, "gf-tmdb-meta");
            t.setPriority(Thread.NORM_PRIORITY - 1); t.start(); ts.add(t);
        }
        long end = System.currentTimeMillis() + 7000;
        for (Thread t : ts) { try { t.join(Math.max(1, end - System.currentTimeMillis())); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; } }
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; i < cand.size(); i++) {
            String x = tt[i];   // escrito por outra thread antes do join: visível aqui (o que não acabou a tempo fica de fora)
            if (x == null) continue;
            try { cand.get(i).put("id", x).put("rr", 1.0 / (1 + i)); out.add(cand.get(i)); } catch (JSONException ignored) {}
        }
        return out;
    }

    // ---------- catálogos do FramePlay (os mesmos do celular) ----------
    private static String hour() { return String.valueOf(clock() / 3600000L); }

    /** catálogos já interpretados (só os pequenos, por pouco tempo): as 5 fileiras de uma página pedem o mesmo "-home" ao mesmo tempo e antes cada uma o interpretava de novo */
    private static final android.util.LruCache<String, Object[]> PARSED = new android.util.LruCache<>(4);
    private static final long PARSED_TTL_MS = 60 * 1000L;
    private static final int PARSED_MAX_CHARS = 400 * 1024;

    /**
     * O conteúdo devolvido é partilhado: quem o usa não o altera (as telas só leem e copiam).
     * Sem "?v=hora" no endereço: ele mudava de hora a hora, por isso a cache de disco com ETag (Net.init) nunca devolvia "304 não modificado" entre horas e os
     * 20 MB enchiam de cópias iguais; o GitHub Pages já diz max-age=600 + ETag, e é isso que decide quando se volta a perguntar.
     */
    static JSONObject data(String file) throws Exception {
        String base = site();
        try { return dataAt(base, file); }
        catch (java.io.IOException e) {
            // "não existe" no endereço que estava guardado: o repositório pode ter mudado de nome; testa os dois de novo e repete uma vez
            String m = e.getMessage();
            if (m != null && m.startsWith("HTTP 404")) {
                String again = io.github.gabrielxyz404.gabiflix.Site.recheck(base);
                if (!again.equals(base)) return dataAt(again, file);
            }
            throw e;
        }
    }

    /** fora do português o catálogo mostra o nome internacional (inglês): cada título que traz «en» passa a ter esse nome (o português fica em «npt») */
    static void useEnglishNames(Object o) {
        if (o instanceof JSONArray) { JSONArray a = (JSONArray) o; for (int i = 0; i < a.length(); i++) useEnglishNames(a.opt(i)); return; }
        if (!(o instanceof JSONObject)) return;
        JSONObject j = (JSONObject) o;
        String en = j.optString("en", "");
        if (!en.isEmpty() && j.has("name")) { try { j.put("npt", j.optString("name")); j.put("name", en); } catch (JSONException ignored) {} }
        java.util.Iterator<String> k = j.keys();
        while (k.hasNext()) { Object v = j.opt(k.next()); if (v instanceof JSONArray || v instanceof JSONObject) useEnglishNames(v); }
    }

    private static JSONObject dataAt(String base, String file) throws Exception {
        final String url = base + "data/" + file + ".json";
        Object[] hit = PARSED.get(url);
        if (hit != null && System.currentTimeMillis() - (Long) hit[1] <= PARSED_TTL_MS) return (JSONObject) hit[0];
        return parseOnce(url, () -> {
            String raw = Net.getCached(url);
            TvPerf.parse(file);
            JSONObject o = new JSONObject(raw);
            if (raw.contains("\"en\":") && !"pt".equals(Tr.lang())) useEnglishNames(o);
            if (raw.length() <= PARSED_MAX_CHARS) PARSED.put(url, new Object[]{o, System.currentTimeMillis()});
            return o;
        });
    }

    private static final ConcurrentHashMap<String, java.util.concurrent.FutureTask<JSONObject>> PARSING = new ConcurrentHashMap<>();

    /**
     * Um só trabalho por endereço: as 5-6 fileiras de um serviço pedem o mesmo "-home.json" ao mesmo tempo, e antes cada uma o descarregava (já em
     * conjunto, pela rede) e INTERPRETAVA por conta própria, porque a memória só guardava depois de interpretar. Agora quem chega depois espera pelo resultado de quem
     * chegou primeiro (e herda o erro, se houver).
     */
    static JSONObject parseOnce(String key, java.util.concurrent.Callable<JSONObject> job) throws Exception {
        java.util.concurrent.FutureTask<JSONObject> mine = new java.util.concurrent.FutureTask<>(job);
        java.util.concurrent.FutureTask<JSONObject> other = PARSING.putIfAbsent(key, mine);
        if (other == null) {
            try { mine.run(); } finally { PARSING.remove(key, mine); }
            other = mine;
        }
        try { return other.get(40, java.util.concurrent.TimeUnit.SECONDS); }
        catch (java.util.concurrent.ExecutionException e) {
            Throwable c = e.getCause();
            if (c instanceof Exception) throw (Exception) c;
            throw e;
        }
    }

    static List<JSONObject> metas(JSONArray arr) {
        List<JSONObject> out = new ArrayList<>();
        if (arr != null) for (int i = 0; i < arr.length(); i++) { JSONObject m = arr.optJSONObject(i); if (m != null) out.add(m); }
        return out;
    }

    private static final java.util.concurrent.ConcurrentHashMap<String, Object[]> IDS = new java.util.concurrent.ConcurrentHashMap<>();

    /** os códigos de um serviço (a lista não muda; quem precisa de a alterar faz uma cópia). Interpretada uma vez por hora, não a cada título aberto */
    static Set<String> ids(String service) {
        String h = hour();
        Object[] hit = IDS.get(service);
        if (hit != null && h.equals(hit[0])) { @SuppressWarnings("unchecked") Set<String> s = (Set<String>) hit[1]; return s; }
        Set<String> s = new HashSet<>();
        try {
            JSONArray a = new JSONArray(Net.getCached(site() + "data/" + service + "-ids.json"));
            for (int i = 0; i < a.length(); i++) s.add(a.optString(i));
        } catch (Exception e) { return s; }   // sem rede: não guarda o vazio
        Set<String> ro = java.util.Collections.unmodifiableSet(s);
        IDS.put(service, new Object[]{h, ro});
        return ro;
    }

    // ---------- biblioteca (Mais Tarde e Continuar assistindo) ----------
    // ConcurrentHashMap: a thread de rede acrescenta itens (itemFor) enquanto a tela os lê (cachedItem, resumeFor)
    private static final LibCache<Map<String, JSONObject>> LIB = new LibCache<>();

    private static volatile boolean fakeLib; // só nos testes automáticos

    /** biblioteca de mentira para os testes (não usa internet) */
    static void fakeLibrary(Context c, Map<String, JSONObject> items) {
        prefs(c).edit().putString("authKey2", "teste").putString("email2", "teste@gabiflix").apply();
        LIB.set(items);
        fakeLib = true;
    }

    /** quanto tempo a biblioteca já pedida vale para o Continuar a ver e o Mais Tarde (o que se grava aqui entra na cópia local logo, ver {@link #put}) */
    static final long LIBRARY_TTL_MS = 45_000;

    static Map<String, JSONObject> library(Context c, boolean refresh) throws Exception {
        return library(c, refresh ? 0L : LibCache.ANY);
    }

    /**
     * A biblioteca da conta, pedida no máximo uma vez por {@code maxAgeMs}: quem chega enquanto outro pedido corre espera por esse e fica com o resultado
     * dele, em vez de pedir tudo de novo. {@code 0} pede sempre; {@link LibCache#ANY} usa a cópia que houver.
     */
    static Map<String, JSONObject> library(Context c, long maxAgeMs) throws Exception {
        if (fakeLib) return LIB.peek();
        return LIB.get(maxAgeMs, () -> {
            Map<String, JSONObject> map = new ConcurrentHashMap<>();
            if (loggedIn(c) && (Perfis.id() != null || testApi())) {
                Object r = libApi(c, "datastoreGet", new JSONObject().put("collection", "libraryItem").put("ids", new JSONArray()).put("all", true)).opt("result");
                JSONArray arr = r instanceof JSONArray ? (JSONArray) r : null;
                if (arr != null) for (int i = 0; i < arr.length(); i++) {
                    JSONObject it = arr.optJSONObject(i);
                    if (it != null) map.put(it.optString("_id"), it);
                }
            }
            return map;
        });
    }

    /**
     * Continuar assistindo: itens com tempo parado, do mais recente para o mais antigo. Um filme que já cumpre a regra de acabado (ContinueRules.isFinished:
     * preso na conta por outro cliente, ou fechado a meio do genérico) não aparece e fica marcado como visto na conta. Uma série cujo episódio já acabou
     * passa ao seguinte quando a lista de episódios chega (warmEpisodes); sem seguinte, sai.
     */
    static List<JSONObject> continueWatching(Context c) throws Exception {
        List<JSONObject> out = new ArrayList<>();
        List<String> stuck = new ArrayList<>();
        for (JSONObject it : library(c, LIBRARY_TTL_MS).values()) {
            JSONObject st = it.optJSONObject("state");
            if (st == null || "other".equals(it.optString("type"))) continue;
            boolean visible = !it.optBoolean("removed") || it.optBoolean("temp");
            if (!visible || st.optLong("timeOffset") <= 0) continue;
            if ("movie".equals(it.optString("type")) && io.github.gabrielxyz404.gabiflix.ContinueRules.stuckMovie(st)) { stuck.add(it.optString("_id")); continue; }
            if (!"movie".equals(it.optString("type")) && EPS.containsKey(it.optString("_id"))
                    && plan(it).kind == io.github.gabrielxyz404.gabiflix.ContinueRules.Kind.NONE) continue;   // último episódio acabado, ou o seguinte ainda não estreou: sai
            out.add(it);
        }
        java.util.Collections.sort(out, (a, b) -> b.optJSONObject("state").optString("lastWatched").compareTo(a.optJSONObject("state").optString("lastWatched")));
        if (!stuck.isEmpty()) cleanStuck(c, stuck);
        return out;
    }

    // ---------- Continuar assistindo: episódio certo, cartão e limpeza ----------

    /** listas de episódios das séries do Continuar assistindo (uma ida à rede por série e por processo) */
    private static final Map<String, JSONArray> EPS = new ConcurrentHashMap<>();
    private static final java.util.Set<String> EPS_ASKED = java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());

    /** só nos testes: a lista de episódios de uma série, sem rede */
    static void fakeEpisodes(String seriesId, JSONArray videos) { EPS.put(seriesId, videos); }

    /** o que fazer com um item do Continuar assistindo (com a lista de episódios, se já a temos) */
    static io.github.gabrielxyz404.gabiflix.ContinueRules.Plan plan(JSONObject item) { return plan(item, null); }

    /** idem, com a lista de episódios da ficha (se a tem em mãos; senão a que ficou guardada) */
    static io.github.gabrielxyz404.gabiflix.ContinueRules.Plan plan(JSONObject item, JSONArray videos) {
        JSONObject st = item.optJSONObject("state");
        String type = item.optString("type"), id = item.optString("_id");
        JSONArray v = "movie".equals(type) ? null : (videos != null && videos.length() > 0 ? videos : EPS.get(id));
        java.util.Set<String> w = null;
        if (v != null && st != null && !st.isNull("watched")) w = EpisodeFlow.watchedSet(st.optString("watched", null), episodeIds(v));
        return io.github.gabrielxyz404.gabiflix.ContinueRules.plan(type, id, st, v, w, today());
    }

    /** o cartão do item: linha do episódio, selo «Próximo episódio», barra */
    static io.github.gabrielxyz404.gabiflix.ContinueRules.Card card(JSONObject item) {
        return io.github.gabrielxyz404.gabiflix.ContinueRules.card(item.optString("type"), item.optJSONObject("state"), plan(item), "movie".equals(item.optString("type")) ? null : EPS.get(item.optString("_id")));
    }

    /**
     * Lê (fora da thread da tela) as listas de episódios das séries que ainda não as têm, põe a conta em dia nas séries cujo episódio já acabou
     * (passa ao seguinte) e chama done na thread da tela se algo mudou. Cada série pergunta uma só vez.
     */
    static void warmEpisodes(Context c, List<JSONObject> items, Runnable done) {
        List<JSONObject> todo = new ArrayList<>();
        for (JSONObject it : items) {
            if ("movie".equals(it.optString("type"))) continue;
            String id = it.optString("_id");
            if (EPS.containsKey(id) || !EPS_ASKED.add(id)) continue;
            todo.add(it);
            if (todo.size() >= 24) break;
        }
        if (todo.isEmpty()) return;
        Net.async(() -> {
            boolean any = false;
            for (JSONObject it : todo) {
                String id = it.optString("_id");
                for (int tentativa = 0; tentativa < 3; tentativa++) {   // o Wi-Fi da TV acorda devagar: 3 tentativas (0, 2 e 5 s)
                    try {
                        if (tentativa > 0) Thread.sleep(tentativa == 1 ? 2000 : 3000);
                        JSONArray v = meta(it.optString("type", "series"), id).optJSONArray("videos");
                        if (v != null && v.length() > 0) {
                            EPS.put(id, v);
                            any = true;
                            io.github.gabrielxyz404.gabiflix.ContinueRules.Plan p = plan(it);
                            if (p.advancedFrom != null) { heal(c, it, v); }
                            break;
                        }
                        android.util.Log.i("GFCONT", "sem episódios em " + id + " (tentativa " + tentativa + ")");
                    } catch (Exception e) { android.util.Log.i("GFCONT", "lista de episódios falhou em " + id + ": " + e); }
                }
                if (!EPS.containsKey(id)) EPS_ASKED.remove(id);   // sem rede: volta a tentar da próxima vez
            }
            return any;
        }, (any, e) -> { if (done != null && Boolean.TRUE.equals(any)) done.run(); });
    }

    /** o selo de progresso de uma série ({temporada, vistos, total}), pelo que há em memória; null enquanto a lista de episódios não chegou */
    static int[] progressOf(String id) {
        JSONArray videos = EPS.get(id);
        if (videos == null) return null;
        JSONObject it = cachedItem(id), st = it == null ? null : it.optJSONObject("state");
        java.util.Set<String> seen = watchedIds(id, videos);
        String cur = null;
        if (st != null && !st.isNull("video_id") && !st.optString("video_id").isEmpty() && !"null".equals(st.optString("video_id"))) {
            io.github.gabrielxyz404.gabiflix.ContinueRules.Plan p = plan(it, videos);
            if (p.advancedFrom != null) seen.add(p.advancedFrom);
            cur = p.videoId;
        }
        return SeriesProgress.of(videos, seen, cur, today());
    }

    private static final java.util.ArrayDeque<String> WANT = new java.util.ArrayDeque<>();
    private static final Map<String, List<Runnable>> WANTED = new java.util.HashMap<>();   // só na thread da tela
    private static int wantBusy;

    /** pede a lista de episódios de uma capa que está à vista (duas idas à rede de cada vez); done corre na thread da tela quando chega */
    static void wantEpisodes(String id, Runnable done) {
        if (EPS.containsKey(id)) return;
        List<Runnable> l = WANTED.get(id);
        if (l == null) { WANTED.put(id, l = new ArrayList<>()); WANT.add(id); }
        if (l.size() < 4) l.add(done);
        nextWanted();
    }

    private static void nextWanted() {
        while (wantBusy < 2 && !WANT.isEmpty()) {
            final String id = WANT.poll();
            wantBusy++;
            Net.async(() -> {
                JSONArray v = meta("series", id).optJSONArray("videos");
                if (v != null && v.length() > 0) { EPS.put(id, v); return true; }
                return false;
            }, (ok, e) -> {
                wantBusy--;
                List<Runnable> l = WANTED.remove(id);
                if (l != null && Boolean.TRUE.equals(ok)) for (Runnable r : l) r.run();
                nextWanted();
            });
        }
    }

    /** (fora da thread da tela) a lista de episódios deste item, agora; falha em silêncio */
    static void warmEpisodesNow(Context c, JSONObject it) {
        String id = it.optString("_id");
        try {
            JSONArray v = meta(it.optString("type", "series"), id).optJSONArray("videos");
            if (v != null && v.length() > 0) { EPS.put(id, v); if (plan(it).advancedFrom != null) heal(c, it, v); }
        } catch (Exception ignored) {}
    }

    /** a conta ainda tem o episódio acabado como «onde parou»: marca-o visto e passa ao seguinte (ou tira a série da lista se não há seguinte) */
    private static void heal(Context c, JSONObject item, JSONArray videos) throws Exception {
        JSONObject meta = new JSONObject().put("id", item.optString("_id")).put("type", item.optString("type")).put("name", item.optString("name")).put("poster", item.optString("poster", ""));
        JSONObject it = freshItem(c, meta);
        JSONObject st = it.getJSONObject("state");
        io.github.gabrielxyz404.gabiflix.ContinueRules.Plan p = plan(it);
        if (p.advancedFrom == null) return;   // entretanto outro aparelho já andou: não se mexe
        String from = p.advancedFrom, next = io.github.gabrielxyz404.gabiflix.EpisodeFlow.nextEpisodeId(videos, from, today());
        String w = st.isNull("watched") ? null : st.optString("watched", null);
        String nw = io.github.gabrielxyz404.gabiflix.EpisodeFlow.markWatched(w, episodeIds(videos), from);
        if (nw != null) st.put("watched", nw);
        st.put("timesWatched", Math.max(1, st.optInt("timesWatched")));
        if (next != null) { st.put("video_id", next).put("timeOffset", 1).put("duration", 0); }
        else { st.put("video_id", from).put("timeOffset", 0); leaveList(it); }
        put(c, it);
    }

    private static final java.util.Set<String> CLEANED = java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());

    /** filmes presos na conta com o tempo já no fim: marcados como vistos e sem tempo (uma vez por filme e por processo; relê a conta primeiro) */
    private static void cleanStuck(Context c, List<String> ids) {
        List<String> todo = new ArrayList<>();
        for (String id : ids) if (!id.isEmpty() && CLEANED.add(id)) todo.add(id);
        if (todo.isEmpty()) return;
        Net.async(() -> {
            for (String id : todo) {
                try {
                    JSONObject mine = library(c, LibCache.ANY).get(id);
                    if (mine == null || !"movie".equals(mine.optString("type"))) continue;
                    JSONObject meta = new JSONObject().put("id", id).put("type", "movie").put("name", mine.optString("name")).put("poster", mine.optString("poster", ""));
                    JSONObject it = freshItem(c, meta);
                    JSONObject st = it.getJSONObject("state");
                    if (!io.github.gabrielxyz404.gabiflix.ContinueRules.stuckMovie(st)) continue;   // entretanto voltou a abrir: fica
                    st.put("flaggedWatched", 1).put("timeOffset", 0);
                    st.put("timesWatched", Math.max(1, st.optInt("timesWatched")));
                    leaveList(it);
                    put(c, it);
                } catch (Exception e) { CLEANED.remove(id); }
            }
            return true;
        }, (ok, e) -> {});
    }

    /** item da biblioteca já guardado (sem ir à internet; null se ainda não carregou) */
    static JSONObject cachedItem(String id) {
        Map<String, JSONObject> l = LIB.peek();
        return l != null ? l.get(id) : null;
    }

    static boolean inLibrary(Context c, String id) {
        Map<String, JSONObject> l = LIB.peek();
        JSONObject it = l != null ? l.get(id) : null;
        return it != null && !it.optBoolean("removed") && !it.optBoolean("temp");
    }

    private static String now() { return isoOf(System.currentTimeMillis()); }
    static String isoOf(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(ms));
    }

    private static JSONObject itemFor(Context c, JSONObject meta) throws Exception {
        LIB.mutated();
        Map<String, JSONObject> lib = library(c, false);
        String id = meta.optString("id");
        JSONObject it = lib.get(id);
        if (it == null) {
            it = new JSONObject();
            it.put("_id", id).put("removed", true).put("temp", true).put("_ctime", now());
            JSONObject st = new JSONObject();
            st.put("lastWatched", now()).put("timeWatched", 0).put("timeOffset", 0).put("overallTimeWatched", 0)
                    .put("timesWatched", 0).put("flaggedWatched", 0).put("duration", 0).put("video_id", JSONObject.NULL)
                    .put("watched", JSONObject.NULL).put("noNotif", false);
            it.put("state", st);
            it.put("behaviorHints", new JSONObject().put("defaultVideoId", "movie".equals(meta.optString("type")) ? id : JSONObject.NULL)
                    .put("featuredVideoId", JSONObject.NULL).put("hasScheduledVideos", false));
            lib.put(id, it);
        }
        it.put("name", meta.optString("name"));
        it.put("type", meta.optString("type"));
        it.put("poster", meta.optString("poster", ""));
        it.put("posterShape", "poster");
        return it;
    }

    private static void put(Context c, JSONObject it) throws Exception {
        LIB.mutated();
        it.put("_mtime", now());
        libApi(c, "datastorePut", new JSONObject().put("collection", "libraryItem").put("changes", new JSONArray().put(it)));
    }

    /** várias alterações da biblioteca num só pedido (Mais Tarde: remover ou marcar vários de uma vez); os itens são os da cópia local, já alterados */
    static void putMany(Context c, List<JSONObject> items) throws Exception {
        if (items == null || items.isEmpty()) return;
        LIB.mutated();
        String t = now();
        JSONArray changes = new JSONArray();
        for (JSONObject it : items) { it.put("_mtime", t); changes.put(it); }
        libApi(c, "datastorePut", new JSONObject().put("collection", "libraryItem").put("changes", changes));
    }

    /** menos que isto parado num episódio = ainda não começou (o episódio seguinte fica com 1 ms para continuar no "Continuar assistindo") */
    static final long MIN_RESUME_MS = 5000;

    /**
     * Relê o item da biblioteca na conta antes de gravar: se outro aparelho andou entretanto (visto mais recentemente, outro episódio), parte do que
     * está lá em vez da cópia antiga da memória, e não apaga esse progresso. Sem rede, usa a cópia que há.
     */
    private static JSONObject freshItem(Context c, JSONObject meta) throws Exception { return freshItem(c, meta, new boolean[1]); }
    private static JSONObject freshItem(Context c, JSONObject meta, boolean[] offline) throws Exception {
        JSONObject mine = itemFor(c, meta);
        if (fakeLib) return mine;
        try {
            Object r = libApi(c, "datastoreGet", new JSONObject().put("collection", "libraryItem").put("ids", new JSONArray().put(meta.optString("id"))).put("all", false)).opt("result");
            JSONArray arr = r instanceof JSONArray ? (JSONArray) r : null;
            JSONObject remote = arr != null && arr.length() > 0 ? arr.optJSONObject(0) : null;
            if (remote != null && meta.optString("id").equals(remote.optString("_id"))) {
                library(c, false).put(meta.optString("id"), remote);
                remote.put("name", meta.optString("name", remote.optString("name")));
                remote.put("type", meta.optString("type", remote.optString("type")));
                if (!meta.optString("poster", "").isEmpty()) remote.put("poster", meta.optString("poster"));
                return remote;
            }
        } catch (Exception e) { offline[0] = true; /* sem rede: segue com a cópia da memória */ }
        return mine;
    }

    /** os códigos dos episódios na ordem do serviço de origem (temporada, episódio); vazio se a ficha não traz */
    static List<String> episodeIds(JSONArray videos) {
        List<int[]> o = new ArrayList<>();
        if (videos != null) for (int i = 0; i < videos.length(); i++) {
            JSONObject v = videos.optJSONObject(i);
            if (v != null && !v.optString("id").isEmpty()) o.add(new int[]{v.optInt("season", 0), v.optInt("episode", v.optInt("number", 0)), i});
        }
        java.util.Collections.sort(o, (a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0]) : Integer.compare(a[1], b[1]));
        List<String> ids = new ArrayList<>();
        for (int[] x : o) ids.add(videos.optJSONObject(x[2]).optString("id"));
        return ids;
    }

    private static String today() {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date());
    }

    /** guarda onde o vídeo parou (vindo do VLC) */
    static void saveProgress(Context c, JSONObject meta, String videoId, long time, long length, boolean ended) throws Exception { saveProgress(c, meta, videoId, time, length, ended, 0, 0); }

    /**
     * at = quando se viu (ms; 0 = agora): a entrega pode vir depois (sem rede, a app fechou) e nunca passa por cima do que outro aparelho viu entretanto.
     * credits = onde começa o genérico (ms; 0 = não se sabe). Lança se não gravou na conta: quem chama guarda e tenta outra vez.
     */
    static void saveProgress(Context c, JSONObject meta, String videoId, long time, long length, boolean ended, long at, long credits) throws Exception {
        if (!loggedIn(c)) return;
        boolean[] offline = {false};
        JSONObject it = freshItem(c, meta, offline);
        final String when = at > 0 && at < System.currentTimeMillis() ? isoOf(at) : now();
        if (!offline[0] && seenLater(it, when)) {
            if (!ended || "movie".equals(meta.optString("type"))) return;
            JSONArray vs = meta.optJSONArray("videos");
            if (vs == null || vs.length() == 0) vs = meta(meta.optString("type", "series"), meta.optString("id")).optJSONArray("videos");
            JSONObject st = it.getJSONObject("state");
            String nw = io.github.gabrielxyz404.gabiflix.EpisodeFlow.markWatched(st.isNull("watched") ? null : st.optString("watched", null), episodeIds(vs), videoId);
            if (nw != null) { st.put("watched", nw); put(c, it); }
            return;
        }
        JSONArray videos = null;
        boolean movie = "movie".equals(meta.optString("type"));
        if (!movie) {
            videos = meta.optJSONArray("videos");
            if ((videos == null || videos.length() == 0) && (ended || io.github.gabrielxyz404.gabiflix.ContinueRules.isFinished(time, length, false))) {
                try { videos = meta(meta.optString("type", "series"), meta.optString("id")).optJSONArray("videos"); } catch (Exception ignored) {}
            }
        }
        applyProgress(it, meta, videos, videoId, time, length, ended, when, today(), credits);
        if (offline[0]) throw new java.io.IOException("sem ler a conta: o progresso fica guardado para a próxima");   // às cegas podia apagar o ponto de outro aparelho
        put(c, it);
    }

    /** a conta tem algo visto depois de when (outro aparelho)? Um título ainda sem vídeo (acabado de juntar à lista) não conta */
    static boolean seenLater(JSONObject it, String when) {
        JSONObject st = it.optJSONObject("state");
        return st != null && !st.isNull("video_id") && !st.optString("video_id", "").isEmpty() && st.optString("lastWatched", "").compareTo(when) > 0;
    }

    /**
     * A regra de guardar o progresso, sem rede (testada na JVM). Filme: terminado = tempo 0 e visto. Episódio terminado (ended, ou além de 92%):
     * como o serviço de origem, o item passa para o episódio SEGUINTE (video_id = o próximo, sem tempo) e o episódio terminado fica na lista de vistos. O
     * tempo fica em 1 ms (e não 0) para a série continuar no "Continuar assistindo" (que só mostra itens com tempo parado, como o site e o
     * serviço de origem); MIN_RESUME_MS faz esse 1 ms contar como "ainda não começou". Sem episódio seguinte (última temporada/ainda não estreou): fica o
     * episódio terminado, sem tempo, e a série sai do Continuar assistindo.
     */
    static void applyProgress(JSONObject it, JSONObject meta, JSONArray videos, String videoId, long time, long length, boolean ended, String now, String today) throws Exception {
        applyProgress(it, meta, videos, videoId, time, length, ended, now, today, 0);
    }
    static void applyProgress(JSONObject it, JSONObject meta, JSONArray videos, String videoId, long time, long length, boolean ended, String now, String today, long credits) throws Exception {
        JSONObject st = it.getJSONObject("state");
        boolean movie = "movie".equals(meta.optString("type"));
        // o que o item tinha para ESTE vídeo (se outro aparelho estava noutro episódio, o tempo antigo não vale)
        String was = st.optString("video_id", "");
        long before = videoId != null && videoId.equals(was) ? st.optLong("timeOffset") : 0;
        st.put("lastWatched", now);
        st.put("video_id", videoId);
        st.put("duration", length);
        long watched = Math.max(0, Math.min(time - before, length));
        st.put("timeWatched", st.optLong("timeWatched") + watched);
        st.put("overallTimeWatched", st.optLong("overallTimeWatched") + watched);
        // acabado: o player diz que acabou (fim, ou o genérico final detetado), passou dos 92 %, ou faltam poucos minutos (ContinueRules.isFinished)
        if (it.optBoolean("removed")) it.put("temp", true);   // fora da lista mas a ver: só no Continuar a ver (se acabar, leaveList desfaz)
        st.remove("credits");
        JSONObject probe = new JSONObject().put("timeOffset", time).put("duration", length).put("video_id", videoId);
        if (credits > 0) probe.put("credits", new JSONObject().put("v", videoId).put("ms", credits));
        boolean finished = ended || io.github.gabrielxyz404.gabiflix.ContinueRules.isDone(probe, movie);
        if (!finished && credits > 0) st.put("credits", probe.getJSONObject("credits"));
        if (!finished) st.put("timeOffset", time);
        else {
            st.put("timesWatched", st.optInt("timesWatched") + 1);
            if (movie) { st.put("flaggedWatched", 1); st.put("timeOffset", 0); leaveList(it); }   // filme visto: sai do Mais Tarde (como no serviço de origem); o visto e o progresso ficam
            else if (!io.github.gabrielxyz404.gabiflix.EpisodeFlow.hasEpisode(videos, videoId)) {
                // sem a lista de episódios (sem rede, ou a ficha não veio): não se sabe qual é o seguinte. O episódio fica acabado (tempo = duração) e o
                // «Continuar a ver» passa ao seguinte, e põe a conta em dia, quando a lista chegar (ContinueRules.plan)
                st.put("timeOffset", Math.max(time, length));
            } else {
                String next = io.github.gabrielxyz404.gabiflix.EpisodeFlow.nextEpisodeId(videos, videoId, today);
                List<String> ids = episodeIds(videos);
                String w = st.isNull("watched") ? null : st.optString("watched", null);
                String nw = io.github.gabrielxyz404.gabiflix.EpisodeFlow.markWatched(w, ids, videoId);
                if (nw != null) st.put("watched", nw);
                if (next != null) { st.put("video_id", next); st.put("timeOffset", 1); st.put("duration", 0); }
                else { st.put("timeOffset", 0); leaveList(it); }   // último episódio e nada a seguir: a série sai do Mais Tarde
            }
        }
    }

    /** tira o título da lista (Mais Tarde) como o serviço de origem: removed=true, sem passar a «só no Continuar a ver» (o temp volta se a pessoa o reabrir) */
    static void leaveList(JSONObject it) throws Exception { it.put("removed", true).put("temp", false); }

    static void setInLibrary(Context c, JSONObject meta, boolean add) throws Exception {
        JSONObject it = itemFor(c, meta);
        it.put("removed", !add);
        it.put("temp", false);
        put(c, it);
    }

    /**
     * "Visto" da ficha. Marcar: como se o vídeo tivesse acabado (filme: visto e sem tempo parado; episódio: passa para o seguinte). Desmarcar (só filmes): volta a "por ver".
     * {@code length} é a duração conhecida (0 se não se sabe).
     */
    static void setWatched(Context c, JSONObject meta, String videoId, long length, boolean watched) throws Exception {
        if (!loggedIn(c)) return;
        if (watched) { long len = Math.max(1, length); saveProgress(c, meta, videoId, len, len, true); return; }
        JSONObject it = freshItem(c, meta);
        JSONObject st = it.getJSONObject("state");
        st.put("flaggedWatched", 0).put("timeOffset", 0);
        st.put("timesWatched", Math.max(0, st.optInt("timesWatched") - 1));
        put(c, it);
    }

    /** «Marcar temporada como vista» (ou desmarcar): relê a conta e grava uma só vez (SeasonMark); devolve o que mudou, para «Anular» */
    static SeasonMark.Change setSeasonWatched(Context c, JSONObject meta, JSONArray videos, List<String> list, boolean on) throws Exception {
        JSONObject it = freshItem(c, meta);
        SeasonMark.Change ch = SeasonMark.apply(it, videos, episodeIds(videos), list, on, today(), now());
        if (!fakeLib) put(c, it);   // nos testes (biblioteca de mentira) fica só na cópia em memória
        return ch;
    }

    static void undoSeason(Context c, JSONObject meta, JSONArray videos, SeasonMark.Change ch) throws Exception {
        JSONObject it = freshItem(c, meta);
        SeasonMark.undo(it, episodeIds(videos), ch);
        if (!fakeLib) put(c, it);
    }

    /** os episódios já estreados desta temporada */
    static List<String> airedOfSeason(JSONArray videos, int season) { return SeasonMark.aired(videos, season, today()); }

    /** os episódios vistos deste título, pela cópia da conta que há em memória */
    static java.util.Set<String> watchedIds(String id, JSONArray videos) {
        JSONObject it = cachedItem(id), st = it == null ? null : it.optJSONObject("state");
        if (st == null || st.isNull("watched")) return new java.util.HashSet<>();
        return EpisodeFlow.watchedSet(st.optString("watched", null), episodeIds(videos));
    }

    /** "Remover" do Continuar assistindo: a linha do tempo volta ao início */
    static void rewind(Context c, String id) throws Exception {
        JSONObject it = library(c, false).get(id);
        if (it == null) return;
        it.getJSONObject("state").put("timeOffset", 0);
        put(c, it);
    }

    // ---------- fonte escolhida: o Continuar assistindo abre direto no player ----------

    /** guarda a fonte usada neste vídeo (filme ou episódio), com limite para não crescer sem fim */
    static void rememberSource(Context c, String videoId, Source s) {
        if (videoId == null || videoId.isEmpty() || s == null || s.url == null) return;
        try {
            SharedPreferences p = c.getSharedPreferences("gf-tv-src", Context.MODE_PRIVATE);
            JSONObject all = new JSONObject(p.getString("all", "{}"));
            all.put(videoId, new JSONObject().put("url", s.url).put("addon", s.addon == null ? "" : s.addon)
                    .put("name", s.name == null ? "" : s.name).put("title", s.title == null ? "" : s.title)
                    .put("t", System.currentTimeMillis()));
            while (all.length() > 80) {
                String oldest = null;
                long ot = Long.MAX_VALUE;
                java.util.Iterator<String> it = all.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    long t = all.optJSONObject(k) != null ? all.optJSONObject(k).optLong("t") : 0;
                    if (t < ot) { ot = t; oldest = k; }
                }
                if (oldest == null) break;
                all.remove(oldest);
            }
            p.edit().putString("all", all.toString()).apply();
        } catch (Exception ignored) {}
    }

    /** a fonte guardada deste vídeo, ou null */
    static Source savedSource(Context c, String videoId) {
        try {
            JSONObject all = new JSONObject(c.getSharedPreferences("gf-tv-src", Context.MODE_PRIVATE).getString("all", "{}"));
            JSONObject e = all.optJSONObject(videoId);
            if (e == null || e.optString("url").isEmpty()) return null;
            Source s = new Source();
            s.url = e.optString("url");
            s.addon = e.optString("addon");
            s.name = e.optString("name");
            s.title = e.optString("title");
            s.savedAt = e.optLong("t");
            return s;
        } catch (Exception ex) { return null; }
    }

    /** os links dos debrids expiram: uma fonte guardada há mais disto volta a pedir-se ao addon (a mesma fonte, em silêncio) antes de tocar */
    static final long SRC_FRESH_MS = 2 * 3600_000L;

    static boolean fresh(Source s, long now) { return s != null && s.url != null && s.savedAt > 0 && now - s.savedAt < SRC_FRESH_MS; }

    /** a fonte de all que é «a mesma» que cur (EpisodeFlow.matchNext); null se nenhuma serve */
    static Source matchSame(Source cur, List<Source> all) {
        if (cur == null || all == null || all.isEmpty()) return null;
        io.github.gabrielxyz404.gabiflix.EpisodeFlow.Src c = io.github.gabrielxyz404.gabiflix.EpisodeFlow.srcOf(cur.addon, cur.name, cur.title, cur.url);
        List<io.github.gabrielxyz404.gabiflix.EpisodeFlow.Src> cands = new ArrayList<>();
        List<Source> back = new ArrayList<>();
        for (Source s : new ArrayList<>(all)) {
            if (s == null || s.url == null) continue;
            cands.add(io.github.gabrielxyz404.gabiflix.EpisodeFlow.srcOf(s.addon, s.name, s.title, s.url));
            back.add(s);
        }
        io.github.gabrielxyz404.gabiflix.EpisodeFlow.Src m = io.github.gabrielxyz404.gabiflix.EpisodeFlow.matchNext(c, cands);
        return m == null ? null : back.get(cands.indexOf(m));
    }

    /** a fonte mais recente que se tocou noutro episódio desta série (para escolher a «igual» no episódio que vem); null se não há */
    static Source latestSourceOfSeries(Context c, String seriesId, String exceptVideoId) {
        try {
            JSONObject all = new JSONObject(c.getSharedPreferences("gf-tv-src", Context.MODE_PRIVATE).getString("all", "{}"));
            String best = null;
            long bt = -1;
            java.util.Iterator<String> it = all.keys();
            while (it.hasNext()) {
                String k = it.next();
                if (!k.startsWith(seriesId + ":") || k.equals(exceptVideoId)) continue;
                JSONObject e = all.optJSONObject(k);
                if (e == null || e.optString("url").isEmpty()) continue;
                if (e.optLong("t") > bt) { bt = e.optLong("t"); best = k; }
            }
            return best == null ? null : savedSource(c, best);
        } catch (Exception ex) { return null; }
    }

    static long resumeFor(Context c, String id, String videoId) {
        Map<String, JSONObject> l = LIB.peek();
        JSONObject it = l != null ? l.get(id) : null;
        JSONObject st = it != null ? it.optJSONObject("state") : null;
        if (st == null) return 0;
        String v = st.optString("video_id", "");
        if (videoId != null && !v.isEmpty() && !"null".equals(v) && !v.equals(videoId)) return 0;
        long off = st.optLong("timeOffset"), len = st.optLong("duration");
        if (off < MIN_RESUME_MS) return 0;   // 1 ms = "episódio seguinte, ainda não começou"
        if (len > 0 && io.github.gabrielxyz404.gabiflix.ContinueRules.isDone(st, it != null && "movie".equals(it.optString("type")))) return 0;   // já acabado: do início
        return off;
    }

    static String resumeVideo(Context c, String id) {
        Map<String, JSONObject> l = LIB.peek();
        JSONObject it = l != null ? l.get(id) : null;
        JSONObject st = it != null ? it.optJSONObject("state") : null;
        String v = st != null ? st.optString("video_id", null) : null;
        return v == null || v.isEmpty() || "null".equals(v) ? null : v;
    }

}
