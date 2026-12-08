package io.github.gabrielxyz404.gabiflix;

import android.content.Context;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.gabrielxyz404.gabiflix.audiosync.CandidateScan;
import io.github.gabrielxyz404.gabiflix.audiosync.Cue;
import io.github.gabrielxyz404.gabiflix.audiosync.PtVariant;

/**
 * As medições reais do teste de legendas (o motor e o resumo estão em SubTestEngine/SubTestReport). Sem tocar vídeo: catálogos do app, fontes dos addons da
 * conta (preferência RD/TB como o player), moviehash por Range (128 KB), pesquisa e escolha da legenda, e o acerto pelo áudio só com janelas HTTP Range
 * (AudioSyncCore, o mesmo motor do player). Nunca guarda nem escreve endereços de addons/fontes: só "RD 1080p" e contagens.
 */
final class SubTestMeasure implements SubTestEngine.Measurer {
    private static final String[] SERVICES = {"netflix", "disney", "prime", "hbo", "appletv", "paramount", "globoplay", "clarovideo", "cine"};
    private static final String API = "https://api.strem.io/api/";
    private static final String CINEMETA = "https://v3-cinemeta.strem.io";
    private static final long OLD_MAX_BYTES = 400L << 20;

    private final Context ctx;
    private final SubTestEngine.Config cfg;
    private final String authKey;
    private final File dir;
    private final AudioSyncCore core;
    private volatile List<String> bases;   // endereços dos addons de fontes (contêm chaves: só em memória)
    private final Random rnd;
    private int runTok;

    SubTestMeasure(Context c, SubTestEngine.Config cfg, String authKey) {
        this.ctx = c.getApplicationContext();
        this.cfg = cfg;
        this.authKey = authKey;
        this.dir = new File(ctx.getCacheDir(), "subtest");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        this.core = new AudioSyncCore(ctx);
        this.core.sharedCap = true;   // o fim de uma análise do teste não pode cancelar a captura do player (AudioCap.close() é estático)
        this.rnd = new Random(cfg.seed);
    }

    void close() {
        try { core.close(); } catch (Throwable ignored) {}
    }

    void clearCache() {
        File[] fs = dir.listFiles();
        if (fs != null) for (File f : fs) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }

    void cancel() { core.cancel(); }

    // ---------------------------------------------------------------- HTTP (conta os bytes)
    private static final int RATE_BPS = 6_000_000;   // teto da nossa rede (a fase de áudio é do libVLC): não satura a ligação

    private byte[] get(String u, java.util.concurrent.atomic.AtomicLong counter, long timeoutMs) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(u).openConnection();
        try {
            h.setConnectTimeout(8000); h.setReadTimeout((int) Math.min(timeoutMs, 20000));
            h.setRequestProperty("User-Agent", "GabiFlix-teste");
            if (h.getResponseCode() / 100 != 2) return null;
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            try (InputStream in = h.getInputStream()) {
                int n;
                long t0 = System.nanoTime();
                while ((n = in.read(buf)) > 0) {
                    bo.write(buf, 0, n);
                    if (bo.size() > 6_000_000) break;
                    long want = bo.size() * 1_000_000_000L / RATE_BPS, have = System.nanoTime() - t0;
                    if (want > have) Thread.sleep((want - have) / 1_000_000L);
                }
            }
            counter.addAndGet(bo.size() + 600);
            return bo.toByteArray();
        } finally { h.disconnect(); }
    }

    private JSONObject getJson(String u, java.util.concurrent.atomic.AtomicLong counter) throws Exception {
        byte[] b = get(u, counter, 15000);
        return b == null ? null : new JSONObject(new String(b, StandardCharsets.UTF_8));
    }

    // ---------------------------------------------------------------- catálogo
    private final java.util.concurrent.atomic.AtomicLong pickBytes = new java.util.concurrent.atomic.AtomicLong();

    @Override public long takePickBytes() { return pickBytes.getAndSet(0); }

    /**
     * Sorteia os títulos do teste de todo o catálogo disponível (todos os serviços, filmes e séries), com a semente do teste (cfg.seed): primeiro um grupo de candidatos
     * (o dobro, no máximo 400) estratificado por tipo, serviço e década; busca o género de cada candidato à ficha e escolhe os N finais também por género (SubTestSample).
     */
    @Override public List<SubTestEngine.Title> pick(SubTestEngine.Config c) throws Exception {
        java.util.concurrent.atomic.AtomicLong ign = pickBytes;
        String site = c.mockBase != null ? c.mockBase + "/" : Site.resolve();
        ArrayList<SubTestEngine.Title> all = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String svc : SERVICES) for (String type : new String[]{"movie", "series"}) {
            try {
                JSONObject o = getJson(site + "data/" + svc + "-" + type + ".json", ign);
                if (o == null) continue;
                JSONArray ms = o.optJSONArray("metas");
                if (ms == null) continue;
                for (int i = 0; i < ms.length(); i++) {
                    JSONObject m = ms.optJSONObject(i);
                    if (m == null || !m.optString("id").startsWith("tt") || !seen.add(type + m.optString("id"))) continue;
                    SubTestEngine.Title t = new SubTestEngine.Title();
                    t.imdb = m.optString("id"); t.name = m.optString("name"); t.type = type; t.catalog = svc; t.videoId = t.imdb;
                    t.year = SubTestSample.yearOf(m.optString("releaseInfo", ""));
                    all.add(t);
                }
            } catch (Exception ignored) {}
        }
        int cand = Math.min(all.size(), Math.min(2 * c.titles, 400));
        List<SubTestEngine.Title> pool = cand >= all.size() ? all : SubTestSample.pick(all, cand, c.seed);
        fetchGenres(pool, c, ign);
        return SubTestSample.pick(pool, c.titles, c.seed ^ 0x5EEDL);
    }

    /** género principal (e o ano, se faltar) de cada título, pela ficha do Cinemeta (ou do servidor falso); 6 pedidos de cada vez; o que falhar fica sem género */
    private void fetchGenres(List<SubTestEngine.Title> l, SubTestEngine.Config c, java.util.concurrent.atomic.AtomicLong counter) {
        final String base = c.mockBase != null ? c.mockBase + "/meta" : CINEMETA + "/meta";
        java.util.concurrent.ExecutorService ex = java.util.concurrent.Executors.newFixedThreadPool(6);
        try {
            ArrayList<java.util.concurrent.Future<?>> fs = new ArrayList<>();
            for (final SubTestEngine.Title t : l) fs.add(ex.submit(() -> {
                try {
                    JSONObject o = getJson(base + "/" + t.type + "/" + t.imdb + ".json", counter);
                    JSONObject m = o == null ? null : o.optJSONObject("meta");
                    if (m == null) return;
                    JSONArray g = m.optJSONArray("genres");
                    if (g == null) g = m.optJSONArray("genre");
                    if (g != null && g.length() > 0) t.genre = g.optString(0, "");
                    if (t.year == 0) t.year = SubTestSample.yearOf(m.optString("releaseInfo", m.optString("year", "")));
                } catch (Exception ignored) {}
            }));
            long end = System.currentTimeMillis() + 180_000;
            for (java.util.concurrent.Future<?> f : fs) {
                try { f.get(Math.max(1, end - System.currentTimeMillis()), java.util.concurrent.TimeUnit.MILLISECONDS); } catch (Exception ignored) {}
            }
        } finally { ex.shutdownNow(); }
    }

    // ---------------------------------------------------------------- addons e fontes
    private synchronized List<String> bases(java.util.concurrent.atomic.AtomicLong counter) throws Exception {
        if (bases != null) return bases;
        ArrayList<String> out = new ArrayList<>();
        if (cfg.mockBase != null) out.add(cfg.mockBase + "/addon");
        else if (authKey != null && !authKey.isEmpty()) {
            HttpURLConnection h = (HttpURLConnection) new URL(API + "addonCollectionGet").openConnection();
            try {
                h.setRequestMethod("POST"); h.setDoOutput(true); h.setConnectTimeout(8000); h.setReadTimeout(15000);
                h.setRequestProperty("Content-Type", "application/json");
                h.getOutputStream().write(new JSONObject().put("type", "AddonCollectionGet").put("update", true).put("authKey", authKey).toString().getBytes(StandardCharsets.UTF_8));
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                try (InputStream in = h.getInputStream()) { byte[] b = new byte[8192]; int n; while ((n = in.read(b)) > 0) bo.write(b, 0, n); }
                counter.addAndGet(bo.size());
                JSONArray arr = new JSONObject(bo.toString("UTF-8")).getJSONObject("result").optJSONArray("addons");
                if (arr != null) for (int i = 0; i < arr.length(); i++) {
                    JSONObject a = arr.optJSONObject(i);
                    if (a == null || !servesStream(a.optJSONObject("manifest"))) continue;
                    String b = a.optString("transportUrl").replaceAll("/manifest\\.json.*$", "");
                    if (b.startsWith("http")) out.add(b);
                }
            } finally { h.disconnect(); }
        }
        bases = out;
        return out;
    }

    private static boolean servesStream(JSONObject m) {
        if (m == null) return false;
        JSONArray res = m.optJSONArray("resources");
        if (res == null) return false;
        for (int i = 0; i < res.length(); i++) {
            Object r = res.opt(i);
            if ("stream".equals(r) || (r instanceof JSONObject && "stream".equals(((JSONObject) r).optString("name")))) return true;
        }
        return false;
    }

    static final class Src { String url, svc = "", label = ""; int q; double gb; boolean cached; }

    private static final Pattern SVC = Pattern.compile("\\[(RD|TB|AD|PM|DL|OC|ED|PKP)\\s*(\\+|⚡|⬇️|download)?\\]", Pattern.CASE_INSENSITIVE);
    private static final Pattern SIZE = Pattern.compile("([\\d]+[.,]?[\\d]*)\\s*(GB|GiB|MB|MiB)", Pattern.CASE_INSENSITIVE);

    static Src parseSrc(String name, String title, String url) {
        Src s = new Src();
        s.url = url;
        String all = name + " " + title, low = all.toLowerCase(Locale.ROOT);
        Matcher m = SVC.matcher(all);
        if (m.find()) { s.svc = m.group(1).toUpperCase(Locale.ROOT); s.cached = m.group(2) != null && (m.group(2).equals("+") || m.group(2).equals("⚡")); }
        else if (low.contains("real-debrid") || low.contains("realdebrid")) s.svc = "RD";
        else if (low.contains("torbox")) s.svc = "TB";
        s.q = low.contains("2160") || low.contains("4k") || low.contains("uhd") ? 2160 : low.contains("1080") ? 1080 : low.contains("720") ? 720 : low.contains("480") ? 480 : 0;
        Matcher z = SIZE.matcher(all);
        if (z.find()) { double v = Double.parseDouble(z.group(1).replace(',', '.')); s.gb = z.group(2).toLowerCase(Locale.ROOT).startsWith("g") ? v : v / 1024.0; }
        s.label = (s.svc.isEmpty() ? "direto" : s.svc) + " " + (s.q == 0 ? "?" : s.q == 2160 ? "4K" : s.q + "p");
        return s;
    }

    private static int debrid(Src s) { return s.svc.equals("RD") || s.svc.equals("TB") ? 0 : s.svc.isEmpty() ? 1 : 2; }

    /** a fonte que o player escolheria: RD/TB primeiro, já em cache, e a melhor qualidade (4K se for essa) */
    static Src chooseComplete(List<Src> l) {
        Src best = null;
        for (Src s : l) {
            if (best == null) { best = s; continue; }
            if (debrid(s) != debrid(best)) { if (debrid(s) < debrid(best)) best = s; continue; }
            if (s.cached != best.cached) { if (s.cached) best = s; continue; }
            if (s.q != best.q) { if (s.q > best.q) best = s; continue; }
        }
        return best;
    }

    /** Poupança: 1080p o mais leve, RD/TB primeiro; sem 1080p, a mais leve de qualidade <= 1080p; senão a mais leve */
    static Src chooseLight(List<Src> l) {
        Src best = null;
        for (Src s : l) {
            if (best == null) { best = s; continue; }
            if (debrid(s) != debrid(best)) { if (debrid(s) < debrid(best)) best = s; continue; }
            boolean a = s.q == 1080, b = best.q == 1080;
            if (a != b) { if (a) best = s; continue; }
            boolean la = s.q > 0 && s.q <= 1080, lb = best.q > 0 && best.q <= 1080;
            if (la != lb) { if (la) best = s; continue; }
            double ga = s.gb > 0 ? s.gb : 1e9, gb = best.gb > 0 ? best.gb : 1e9;
            if (ga < gb) best = s;
        }
        return best;
    }

    private List<Src> sources(String type, String videoId, java.util.concurrent.atomic.AtomicLong counter) throws Exception {
        ArrayList<Src> out = new ArrayList<>();
        for (String b : bases(counter)) {
            try {
                JSONObject o = getJson(b + "/stream/" + Uri.encode(type) + "/" + Uri.encode(videoId, ":") + ".json", counter);
                JSONArray arr = o == null ? null : o.optJSONArray("streams");
                if (arr == null) continue;
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject s = arr.optJSONObject(i);
                    if (s == null) continue;
                    String url = s.optString("url", "");
                    if (!url.startsWith("http")) continue;
                    out.add(parseSrc(s.optString("name", ""), s.optString("title", s.optString("description", "")), url));
                }
            } catch (Exception ignored) {}
        }
        return out;
    }

    /** os endereços das OUTRAS legendas PT de cada título (só em memória: nunca vão para o relatório nem para o disco); índice do título -> endereços + etiquetas de idioma */
    private final java.util.Map<Integer, List<String[]>> otherSubs = new java.util.concurrent.ConcurrentHashMap<>();
    private static final int MAX_OTHERS = 6;

    // ---------------------------------------------------------------- fase leve
    @Override public SubTestEngine.Row light(SubTestEngine.Title t, int idx, SubTestEngine.Ctl ctl) throws Exception {
        long t0 = System.currentTimeMillis();
        java.util.concurrent.atomic.AtomicLong bytes = new java.util.concurrent.atomic.AtomicLong();
        SubTestEngine.Row r = new SubTestEngine.Row();
        ctl.title = SubTestReport.label(t.name, t.type, t.videoId.isEmpty() ? t.imdb : t.videoId);
        ctl.step = "a procurar fontes";
        // os bytes de rede vão para ctl.light ao vivo (o ecrã lê-os); no fim, settle() troca a leitura ao vivo pelo total da linha
        final LiveRx live = new LiveRx(ctl.light);
        live.start();
        r.idx = idx; r.imdb = t.imdb; r.name = t.name; r.type = t.type; r.catalog = t.catalog;
        try {
            resolveEpisode(t, idx, bytes);
            r.videoId = t.videoId;
            ctl.title = SubTestReport.label(t.name, t.type, t.videoId);
            List<Src> srcs = sources(t.type, t.videoId, bytes);
            if (srcs.isEmpty()) { r.light = "sem_fonte"; return r; }
            // o moviehash e a pesquisa de legendas são feitos no ficheiro que o PLAYER tocaria (RD/TB, em cache, melhor qualidade), com o mesmo pedido do player
            // (videoHash + videoSize + filename, e a pesquisa simples se a do hash não traz PT): o ficheiro mais leve não é o que o player abre
            Src src = chooseComplete(srcs);
            r.fonte = src.label;
            ctl.step = "moviehash";
            SubtitleSync.VideoHash vh = SubtitleSync.computeHashTimeboxed(src.url, 25000);
            bytes.addAndGet(2 * 65536 + 1500);
            String fname = SubtitleSync.fileNameOf(src.url, vh);
            ctl.step = "a procurar legendas";
            final String subsBase = cfg.mockBase != null ? cfg.mockBase : SubtitleSync.SUBS_BASE;
            final SubTestEngine.Title tt = t;
            SubTestHash.Outcome ho = SubTestHash.run(vh, fname, ex -> SubtitleSync.search(subsBase, tt.type, tt.videoId, ex));
            bytes.addAndGet(ho.plainFallback && ho.sent ? 60_000 : 30_000);
            SubTestHash.fill(r, ho, src.label);
            if (ho.sr.pt.isEmpty()) { r.light = "sem_legenda"; return r; }
            SubtitleSync.Found f = ho.chosen();   // as do hash vêm primeiro, como no player
            byte[] sub = HttpFetch.get(f.url, 8000, 12000, 20000);
            if (sub == null || sub.length < 200) { r.light = "falha"; r.fail = "legenda não descarregou"; return r; }
            bytes.addAndGet(sub.length);
            String text = SubtitleText.decode(sub);
            Files.write(new File(dir, idx + ".srt").toPath(), text.getBytes(StandardCharsets.UTF_8));
            ArrayList<String[]> oth = new ArrayList<>();
            for (int i = 1; i < ho.sr.pt.size() && oth.size() < MAX_OTHERS; i++) oth.add(new String[]{ho.sr.pt.get(i).url, ho.sr.pt.get(i).lang == null ? "" : ho.sr.pt.get(i).lang});
            if (!oth.isEmpty()) otherSubs.put(idx, oth);
            r.subTriedOf = ho.sr.pt.size();
            r.subOrigin = f.hashMatch ? "hash" : "titulo";
            r.light = "ok";
            return r;
        } finally {
            r.lightMs = System.currentTimeMillis() - t0;
            r.lightBytes = bytes.get();
            live.settle(bytes.get());
        }
    }

    /** séries: sorteia um episódio (temporada >= 1) e guarda a duração; filmes: a duração do meta */
    private void resolveEpisode(SubTestEngine.Title t, int idx, java.util.concurrent.atomic.AtomicLong bytes) {
        t.runtimeMs = 0;
        try {
            String base = cfg.mockBase != null ? cfg.mockBase + "/meta" : CINEMETA + "/meta";
            JSONObject o = getJson(base + "/" + t.type + "/" + t.imdb + ".json", bytes);
            JSONObject m = o == null ? null : o.optJSONObject("meta");
            if (m != null) {
                Matcher mm = Pattern.compile("(\\d+)").matcher(m.optString("runtime", ""));
                if (mm.find()) t.runtimeMs = Long.parseLong(mm.group(1)) * 60_000L;
                if ("series".equals(t.type)) {
                    JSONArray vs = m.optJSONArray("videos");
                    ArrayList<JSONObject> eps = new ArrayList<>();
                    if (vs != null) for (int i = 0; i < vs.length(); i++) {
                        JSONObject v = vs.optJSONObject(i);
                        if (v != null && v.optInt("season", 0) >= 1 && v.optInt("episode", 0) >= 1) eps.add(v);
                    }
                    if (!eps.isEmpty()) {
                        JSONObject v = eps.get(new Random(cfg.seed + idx).nextInt(eps.size()));
                        t.videoId = t.imdb + ":" + v.optInt("season") + ":" + v.optInt("episode");
                    }
                }
            }
        } catch (Exception ignored) {}
        if (t.videoId.isEmpty()) t.videoId = t.imdb;
        if ("series".equals(t.type) && !t.videoId.contains(":")) t.videoId = t.imdb + ":1:1";
        if (t.runtimeMs <= 0) t.runtimeMs = ("series".equals(t.type) ? 45 : 100) * 60_000L;
    }

    // ---------------------------------------------------------------- fase de áudio
    @Override public void audio(SubTestEngine.Row r, SubTestEngine.Title t, boolean complete, boolean compareOld, SubTestEngine.Ctl ctl) throws Exception {
        java.util.concurrent.atomic.AtomicLong bytes = new java.util.concurrent.atomic.AtomicLong();
        r.audioDone = true;
        ctl.title = SubTestReport.label(t.name, t.type, r.videoId.isEmpty() ? t.videoId : r.videoId);
        ctl.step = "a procurar fontes";
        final LiveRx live = new LiveRx(ctl.audio);
        live.start();
        try {
            File sf = new File(dir, r.idx + ".srt");
            if (!sf.exists()) { r.audio = "ERROR"; r.note = "legenda em falta na cache"; return; }
            String text = new String(Files.readAllBytes(sf.toPath()), StandardCharsets.UTF_8);
            List<Src> srcs = sources(t.type, r.videoId.isEmpty() ? t.videoId : r.videoId, bytes);
            Src src = srcs.isEmpty() ? null : (complete ? chooseComplete(srcs) : chooseLight(srcs));
            if (src == null) { r.audio = "ERROR"; r.note = "sem fonte"; return; }
            r.fonte = src.label;
            core.maxWindows = complete ? 0 : 3;   // Poupança: só a etapa 1 (3 janelas perto); medido: com 2 janelas o motor recusa sempre (as portas pedem 3)
            // se o player abrir (TV ou telemóvel), o título em curso é abandonado: o teste não disputa rede e CPU com o filme
            final boolean[] done = {false};
            Thread watch = new Thread(() -> {
                while (!done[0]) {
                    if (PlayerActivity.visible) { core.cancel(); return; }
                    try { Thread.sleep(500); } catch (InterruptedException e) { return; }
                }
            }, "gf-subtest-watch");
            watch.setDaemon(true);
            watch.start();
            final int tok = ++runTok;
            ctl.step = "áudio janela 1/3";
            core.winProgress = (w, n) -> ctl.step = "áudio janela " + w + "/" + n;
            core.prepare(tok);
            AudioSyncCore.Outcome o;
            ctl.step = "outras legendas PT";
            final List<CandidateScan.Cand> others = loadOthers(r.idx, bytes);
            ctl.step = "áudio janela 1/3";
            try { o = core.runNear(tok, src.url, text, t.runtimeMs, 60_000L, 0, 240_000L, others); }
            finally { done[0] = true; watch.interrupt(); }
            fill(r, o, false);
            r.subVariant = "?";
            for (CandidateScan.Cand c : others) if (c.id == r.subKept) r.subVariant = varName(c.variant);
            bytes.addAndGet(o.st.realBytes > 0 ? o.st.realBytes : o.st.estBytes);
            r.audioBytes = bytes.get();
            core.winProgress = null;
            if (compareOld && !ctl.cancel) {
                ctl.step = "motor antigo";
                AudioSyncCore.Outcome ob = core.run(src.url, text, t.runtimeMs, 60_000L, 0, OLD_MAX_BYTES);
                r.oldDone = true;
                r.oldAudio = kindName(ob.kind);
                r.oldOffsetMs = ob.kind == AudioSyncCore.Outcome.FIX ? ob.offsetMs : 0;
                r.oldMs = ob.st.totalWallMs;
                long ab = ob.st.realBytes > 0 ? ob.st.realBytes : ob.st.estBytes;
                bytes.addAndGet(ab);
                r.audioBytes = bytes.get();
            }
        } finally {
            core.winProgress = null;
            live.settle(bytes.get());   // o total certo (o que o motor diz ter lido) substitui a leitura ao vivo
        }
    }

    /**
     * Bytes ao vivo (fase leve e áudio): o motor só diz quanto leu no fim de cada janela, e o libVLC lê dentro do mesmo processo. Enquanto o áudio corre, a leitura da
     * app (TrafficStats) alimenta o contador (ctl.light ou ctl.audio) duas vezes por segundo; no fim, settle() troca a leitura ao vivo pelo total certo. Sem TrafficStats (-1) fica como antes.
     */
    private static final class LiveRx implements Runnable {
        private final java.util.concurrent.atomic.AtomicLong target;
        private final int uid = android.os.Process.myUid();
        private long base = -2, added;
        private boolean stopped;
        private final Thread th = new Thread(this, "gf-subtest-live");

        LiveRx(java.util.concurrent.atomic.AtomicLong target) { this.target = target; th.setDaemon(true); }

        void start() { pump(); th.start(); }

        private synchronized void pump() {
            if (stopped) return;
            long rx = android.net.TrafficStats.getUidRxBytes(uid);
            if (rx < 0) return;
            if (base == -2) { base = rx; return; }
            long d = rx - base;
            if (d > added) { target.addAndGet(d - added); added = d; }
        }

        @Override public void run() {
            try { while (!Thread.currentThread().isInterrupted()) { Thread.sleep(500); pump(); } } catch (InterruptedException ignored) {}
        }

        synchronized void settle(long finalBytes) {
            stopped = true;
            th.interrupt();
            target.addAndGet(finalBytes - added);
            added = finalBytes;
        }
    }

    static String kindName(int k) {
        switch (k) {
            case AudioSyncCore.Outcome.FIX: return "FIX";
            case AudioSyncCore.Outcome.OK: return "OK";
            case AudioSyncCore.Outcome.REFUSED: return "REFUSED";
            case AudioSyncCore.Outcome.CANCELLED: return "CANCELLED";
            case AudioSyncCore.Outcome.SKIPPED: return "SKIPPED";
            default: return "ERROR";
        }
    }

    /** descarrega (só para o teste, em memória) as outras legendas PT do título; falhas contam como "não havia" */
    private List<CandidateScan.Cand> loadOthers(int idx, java.util.concurrent.atomic.AtomicLong bytes) {
        ArrayList<CandidateScan.Cand> out = new ArrayList<>();
        List<String[]> l = otherSubs.get(idx);
        if (l == null) return out;
        for (int i = 0; i < l.size(); i++) {
            try {
                byte[] b = HttpFetch.get(l.get(i)[0], 8000, 12000, 20000);
                if (b == null || b.length < 200) continue;
                bytes.addAndGet(b.length);
                String tx = SubtitleText.decode(b);
                Cue[] cues = Cue.parseSrt(tx);
                if (cues.length < 20) continue;
                out.add(new CandidateScan.Cand(i + 1, cues, PtVariant.detect(l.get(i)[1], tx), i + 1));
            } catch (Exception ignored) {}
        }
        return out;
    }

    private static String varName(int v) { return v == PtVariant.PT ? "PT" : v == PtVariant.BR ? "BR" : "?"; }

    private static void fill(SubTestEngine.Row r, AudioSyncCore.Outcome o, boolean old) {
        r.capParts = o.st.capParts;
        if (o.near != null) { r.cutRounds = o.near.cutRounds; r.tailWins = o.near.tail; }
        r.suspect = o.estErrMs > 0 && o.kind == AudioSyncCore.Outcome.FIX && o.flow != null && o.flow.activeDec != null && o.flow.activeDec.suspect;
        if (o.flow != null) {
            r.subTried = o.flow.tried; r.confirmWins = o.flow.confirmWins; r.demoted = o.flow.demoted;
            r.flowNote = SubTestReport.clean(o.flow.note);
            r.subKept = o.flow.altId >= 0 ? o.flow.altId : 0;
        }
        r.audio = kindName(o.kind);
        r.offsetMs = o.kind == AudioSyncCore.Outcome.FIX ? o.offsetMs : 0;
        r.scale = o.scale;
        r.windows = o.st.windows;
        r.audioMs = o.st.totalWallMs;
        r.note = SubTestReport.clean(o.note);
        if (o.result != null) {
            r.z = o.result.z; r.winsAgree = o.result.winsAgree; r.winsValid = o.result.winsValid;
            if (o.result.accepted) r.estErrMs = o.result.winMaxDev;
            r.origem = o.kind == AudioSyncCore.Outcome.REFUSED ? "recusa" : o.result.windows <= 2 ? "parcial" : o.result.windows <= 3 ? "near_etapa1" : "near_etapa2";
        } else r.origem = o.kind == AudioSyncCore.Outcome.ERROR ? "erro" : o.kind == AudioSyncCore.Outcome.SKIPPED ? "saltado" : "";
    }
}
