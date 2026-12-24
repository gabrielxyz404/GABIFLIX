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
import io.github.gabrielxyz404.gabiflix.audiosync.PathPolicy;
import io.github.gabrielxyz404.gabiflix.audiosync.PtVariant;
import io.github.gabrielxyz404.gabiflix.audiosync.SourceNotice;
import io.github.gabrielxyz404.gabiflix.audiosync.Window;

/**
 * As medições reais do teste de legendas (o motor e o resumo estão em SubTestEngine/SubTestReport). Sem tocar vídeo: catálogos do app, fontes dos addons da
 * conta (preferência RD/TB como o player), moviehash por Range (128 KB), pesquisa e escolha da legenda, e o acerto pelo áudio só com janelas HTTP Range
 * (AudioSyncCore, o mesmo motor do player). Nunca guarda nem escreve endereços de addons/fontes: só "RD 1080p" e contagens.
 */
final class SubTestMeasure implements SubTestEngine.Measurer {
    private static final String[] SERVICES = {"netflix", "disney", "prime", "hbo", "appletv", "paramount", "globoplay", "clarovideo", "cine"};
    private static final String API = "https://frameplay-contas.frameplay-casa.workers.dev/api/";
    private static final String CINEMETA = "https://v3-cinemeta.strem.io";
    private static final long OLD_MAX_BYTES = 400L << 20;

    private final Context ctx;
    private final SubTestEngine.Config cfg;
    private final String authKey;
    private final File dir;
    private final AudioSyncCore core;
    private volatile List<String> bases;   // endereços dos addons de fontes (contêm chaves: só em memória)
    private volatile List<JSONObject> subAddons = new ArrayList<>();   // addons da conta que dão legendas (o endereço pode ter uma chave: só em memória)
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
        ArrayList<JSONObject> subs = new ArrayList<>();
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
                    if (a == null) continue;
                    String b = a.optString("transportUrl").replaceAll("/manifest\\.json.*$", "");
                    if (!b.startsWith("http")) continue;
                    if (servesStream(a.optJSONObject("manifest"))) out.add(b);
                    if (a.optJSONObject("manifest") != null) subs.add(a);
                }
            } finally { h.disconnect(); }
        }
        subAddons = subs;
        bases = out;
        return out;
    }

    /** os addons de legendas da conta para este título, como o player os recebe: [{"n":nome,"b":endereço}] (a mesma regra de tv.Conta.subtitleBases; sem o OpenSubtitles v3, que é fixo).
     *  Só em memória: o endereço pode levar uma chave pessoal. */
    private String subBasesFor(String type, String videoId) {
        if (cfg.mockBase != null) return cfg.mockSubBases == null ? "" : cfg.mockSubBases;
        return subBasesJson(subAddons, type, videoId);
    }

    static String subBasesJson(List<JSONObject> addons, String type, String videoId) {
        JSONArray out = new JSONArray();
        if (!"movie".equals(type) && !"series".equals(type)) return out.toString();
        for (JSONObject a : addons) {
            try {
                String b = a.optString("transportUrl").replaceAll("/manifest\\.json.*$", "");
                JSONObject m = a.optJSONObject("manifest");
                if (!b.startsWith("http") || b.startsWith("https://opensubtitles-v3.strem.io") || m == null || !serves(m, "subtitles", type, videoId == null ? "" : videoId)) continue;
                out.put(new JSONObject().put("n", m.optString("name", "Addon")).put("b", b));
            } catch (Exception ignored) {}
        }
        return out.toString();
    }

    /** o addon dá este recurso para este tipo/código (a mesma regra de tv.Conta.serves) */
    static boolean serves(JSONObject m, String resource, String type, String id) {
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
            if (types != null) { boolean ok = false; for (int k = 0; k < types.length(); k++) if (type.equals(types.optString(k))) { ok = true; break; } if (!ok) continue; }
            if (prefixes != null && prefixes.length() > 0) {
                boolean ok = false;
                for (int k = 0; k < prefixes.length(); k++) if (id.startsWith(prefixes.optString(k))) { ok = true; break; }
                if (!ok) continue;
            }
            return true;
        }
        return false;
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
    /** v5: as referências de outro idioma por título (só em memória: os endereços nunca vão para o relatório), no máximo 3 */
    /** prazo total do download paciente das legendas de addons de IA (AiSubs); mais curto só nos testes automáticos */
    static volatile long aiTotalMs = 150_000L;
    /** porque é que a legenda de um addon de IA não chegou, por título (só o motivo curto, sem endereços) */
    private final java.util.Map<Integer, java.util.List<String>> aiSample = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<Integer, String> aiWhy = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<Integer, List<String>> refUrls = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<Integer, List<String[]>> otherSubs = new java.util.concurrent.ConcurrentHashMap<>();
    private static final int MAX_OTHERS = 8;   // v4 passo 3 / M5: todas as outras PT que o player tem (até 10 PT no total)
    /** v4/B2: os endereços das fontes que eram um vídeo de aviso, por título (só em memória: nunca vão para o relatório nem para o disco) */
    private final java.util.Map<Integer, java.util.Set<String>> noticeSkips = new java.util.concurrent.ConcurrentHashMap<>();
    private void noticeSkipped(int idx, String url) {
        java.util.Set<String> s = noticeSkips.get(idx);
        if (s == null) { s = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>()); noticeSkips.put(idx, s); }
        s.add(url);
    }

    // ---------------------------------------------------------------- fase leve
    @Override public SubTestEngine.Row light(SubTestEngine.Title t, int idx, SubTestEngine.Ctl ctl) throws Exception {
        long t0 = System.currentTimeMillis();
        java.util.concurrent.atomic.AtomicLong bytes = new java.util.concurrent.atomic.AtomicLong();
        SubTestEngine.Row r = new SubTestEngine.Row();
        ctl.title = SubTestReport.label(t.name, t.type, t.videoId.isEmpty() ? t.imdb : t.videoId);
        aiWhy.remove(idx); aiSample.remove(idx);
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
            // v4/B2: um ficheiro de aviso (poucas centenas de KB para um título de dezenas de minutos) não é o filme: passa à fonte seguinte (até 3), sem tratar como falha
            Src src = null;
            SubtitleSync.VideoHash vh = null;
            ArrayList<Src> pool = new ArrayList<>(srcs);
            for (int tries = 0; tries < 3 && !pool.isEmpty(); tries++) {
                Src cand = chooseComplete(pool);
                pool.remove(cand);
                ctl.step = "moviehash";
                SubtitleSync.VideoHash h = SubtitleSync.computeHashTimeboxed(cand.url, 25000);
                bytes.addAndGet(2 * 65536 + 1500);
                if (SourceNotice.bySize(h.size, t.runtimeMs) || SourceNotice.byHashError(h.error, t.runtimeMs)) { r.noticeSkips++; noticeSkipped(idx, cand.url); continue; }
                src = cand; vh = h;
                break;
            }
            if (src == null) { r.light = "sem_fonte"; r.fail = "todas as fontes tentadas eram ficheiros de aviso"; return r; }
            r.fonte = src.label;
            String fname = SubtitleSync.fileNameOf(src.url, vh);
            fileOf.put(idx, new String[]{src.url, vh.hash != null ? vh.hash : String.valueOf(fname)});
            ctl.step = "a procurar legendas";
            final String subsBase = cfg.mockBase != null ? cfg.mockBase : SubtitleSync.SUBS_BASE;
            final SubTestEngine.Title tt = t;
            // os addons de legendas da CONTA entram como no player (PlayerActivity.loadSubtitlesInBackground: SubtitleAddons.accountAddons + SubtitleAddons.search); só se mede cada addon
            AiSubs.skipBroken = false;   // o teste em lote pergunta ao addon em cada título (e conta os "mal configurado"); só o player o salta durante a sessão
            final List<SubtitleAddons.Addon> acct = SubTestAddons.account(subBasesFor(tt.type, tt.videoId));
            final SubTestAddons.Stats stats = new SubTestAddons.Stats(SubtitleAddons.addonsFor(subsBase, acct));
            SubTestHash.Outcome ho = SubTestHash.run(vh, fname, ex -> {
                SubTestAddons.Stats one = new SubTestAddons.Stats(SubtitleAddons.addonsFor(subsBase, acct));
                SubtitleSync.SearchResult res = SubtitleAddons.search(subsBase, tt.type, tt.videoId, ex, fname, acct, one.wrap(SubtitleAddons.NET));
                one.finish();
                stats.mergeFrom(one);
                return res;
            });
            bytes.addAndGet((ho.plainFallback && ho.sent ? 60_000 : 30_000) + (long) acct.size() * (ho.plainFallback && ho.sent ? 40_000 : 20_000));
            r.addonPt = new java.util.LinkedHashMap<>(stats.pt);
            r.addonMs = new java.util.LinkedHashMap<>(stats.ms);
            SubTestHash.fill(r, ho, src.label);
            if (cfg.fix) {   // as inglesas do addon (as que casam com o ficheiro primeiro): só em memória, os endereços podem ter chaves
                ArrayList<String> en = new ArrayList<>();
                for (int pass = 0; pass < 2; pass++) for (SubtitleSync.Found f : ho.sr.refs) if ((pass == 0) == f.hashMatch && SubLang.isEnglish(f.lang) && en.size() < 4) en.add(f.url);
                enOf.put(idx, en);
            }
            if (ho.sr.pt.isEmpty()) {
                // v4 passo 3 / M5: sem legenda no addon, mas o ficheiro pode trazer PT embutida (o player usa-a): o teste passa a olhar para as faixas
                ctl.step = "legenda embutida";
                r.embPt = embPtOf(src.url, bytes);
                r.light = "sem_legenda";
                return r;
            }
            // v4/M1: a escolha segue o caminho do player (PlayerActivity.loadSubtitlesInBackground): descarrega as PT, usa a referência de tempo (a do hash ou os tempos de uma
            // legenda embutida de outro idioma), alinha por texto, ranking/consenso e PT embutida. O motor de áudio não muda: confere depois o que o texto escolheu.
            ctl.step = "a escolher a legenda";
            Pick pk = playerPick(src, ho, fname, t.runtimeMs, idx, bytes);
            r.embPt = pk.embPt; r.pathRef = pk.refWhy; r.pathCands = pk.ranked.size();
            if (pk.ranked.isEmpty()) {
                r.light = "falha"; r.fail = "legenda não descarregou";
                if (!ho.sr.pt.isEmpty()) { r.addonTried = stats.keyOfOrigin(ho.sr.pt.get(0).origin); if (aiSample.containsKey(idx)) r.subSample = new ArrayList<>(aiSample.get(idx)); r.subWhy = aiWhy.containsKey(idx) ? aiWhy.get(idx) : ho.sr.pt.get(0).ai ? "IA: sem resposta" : "descarga falhou ou não era português"; }
                return r;
            }
            SubtitleSync.Cand f = pk.ranked.get(0);
            Files.write(new File(dir, idx + ".srt").toPath(), f.text.getBytes(StandardCharsets.UTF_8));
            ArrayList<String[]> oth = new ArrayList<>();
            for (int i = 1; i < pk.ranked.size() && oth.size() < MAX_OTHERS; i++) oth.add(new String[]{pk.ranked.get(i).url, pk.ranked.get(i).lang == null ? "" : pk.ranked.get(i).lang});
            if (!oth.isEmpty()) otherSubs.put(idx, oth);
            r.subTriedOf = pk.ranked.size();
            r.subOrigin = f.hashMatch ? "hash" : "titulo";
            r.addonChosen = SubTestAddons.chosenName(ho.sr, f.url, stats);
            if (cfg.truth) captureMeta(idx, ho.sr, pk, stats);
            r.pathKind = pk.kind; r.pathAligned = pk.aligned; r.pathRank = f.rank + 1; r.pathChosenAligned = f.aligned;
            r.textShiftMs = f.aligned ? f.alignOffsetMs : 0;
            r.textScale = f.aligned ? f.alignScale : 1.0; r.textPieced = f.aligned && f.pieced;
            r.light = "ok";
            return r;
        } finally {
            r.lightMs = System.currentTimeMillis() - t0;
            r.lightBytes = bytes.get();
            live.settle(bytes.get());
        }
    }

    // ---------------------------------------------------------------- corrigir: traduz a inglesa e guarda a que o áudio confirmar
    /** {endereço da fonte, identidade do ficheiro (moviehash ou nome, igual à do leitor)} e as inglesas do addon: só em memória */
    private final java.util.Map<Integer, String[]> fileOf = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<Integer, List<String>> enOf = new java.util.concurrent.ConcurrentHashMap<>();

    @Override public void fix(SubTestEngine.Row r, SubTestEngine.Title t, SubTestEngine.Ctl ctl) throws Exception {
        long t0 = System.currentTimeMillis();
        java.util.concurrent.atomic.AtomicLong bytes = new java.util.concurrent.atomic.AtomicLong();
        final LiveRx live = new LiveRx(ctl.audio);
        live.start();
        try {
            String[] fo = fileOf.get(r.idx);
            List<String> en = enOf.get(r.idx);
            if (fo == null) { r.fix = "erro"; r.fixNote = "sem fonte"; return; }
            ctl.step = "a corrigir: legenda inglesa";
            String enText = null;
            if (en != null) for (String u : en) {
                if (ctl.cancel) return;
                try {
                    byte[] b = HttpFetch.get(u, 8000, 12000, 20000);
                    if (b == null || b.length > 2_000_000) continue;
                    bytes.addAndGet(b.length);
                    String tx = SubtitleText.decode(b);
                    if (TradutorRegras.isEnglishSrt(tx)) { enText = tx; break; }
                } catch (Exception ignored) {}
            }
            if (enText == null) { r.fix = "sem_inglesa"; return; }
            ctl.step = "a corrigir: a traduzir";
            String pt = TradutorFlow.translateNow(ctx, enText, "pt", cfg.mockBase != null, () -> ctl.cancel || PlayerActivity.visible);
            if (pt == null) { if (!ctl.cancel) { r.fix = "erro"; r.fixNote = "o leitor abriu"; } return; }
            ctl.step = "a corrigir: a conferir pelo áudio";
            final int tok = ++runTok;
            core.maxWindows = 0;
            core.prepare(tok);
            final boolean[] done = {false};
            Thread watch = new Thread(() -> {   // o filme tem prioridade: se o leitor abrir, pára
                while (!done[0]) { if (PlayerActivity.visible) { core.cancel(); return; } try { Thread.sleep(500); } catch (InterruptedException e) { return; } }
            }, "gf-subtest-watch");
            watch.setDaemon(true);
            watch.start();
            AudioSyncCore.Outcome o;
            try {
                ArrayList<AudioSyncCore.V5Sub> in = new ArrayList<>();
                in.add(new AudioSyncCore.V5Sub(0, "p0", pt, true, PtVariant.detect("", pt)));
                o = core.runAuto(tok, fo[0], in, 0, pt, t.runtimeMs, 60_000L, 0, 240_000L, new ArrayList<>(), eo -> {}, false);
            } finally { done[0] = true; watch.interrupt(); }
            bytes.addAndGet(o.st.realBytes > 0 ? o.st.realBytes : o.st.estBytes);
            if (o.kind == AudioSyncCore.Outcome.FIX && o.pieces == null) pt = SubtitleAlign.transform(pt, o.scale, Math.round(o.offsetMs));
            else if (o.kind != AudioSyncCore.Outcome.OK) { r.fix = "recusada"; r.fixNote = kindName(o.kind); return; }
            TradutorFlow.putVerified(ctx, r.videoId.isEmpty() ? t.videoId : r.videoId, pt, fo[1]);
            r.fix = "guardada";
            r.fixNote = o.kind == AudioSyncCore.Outcome.FIX ? "acertada" : "já certa";
        } finally {
            r.fixMs = System.currentTimeMillis() - t0;
            r.fixBytes = bytes.get();
            live.settle(bytes.get());
        }
    }

    // ---------------------------------------------------------------- modo verdade: metadados das candidatas (sem endereços nem texto)
    private final java.util.Map<Integer, List<SubTestReplay.Meta>> candMeta = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<Integer, List<SubTestReplay.Meta>> refMeta = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<Integer, SubTestReplay.Choice> choiceOf = new java.util.concurrent.ConcurrentHashMap<>();
    /** as referências que o produto TINHA (até 3, as do addon marcadas com o hash), por ordem do addon; o modo verdade carrega todas */
    private final java.util.Map<Integer, List<String>> refUrlsAll = new java.util.concurrent.ConcurrentHashMap<>();

    private static String markOf(SubtitleSync.SearchResult sr, boolean hash) { return hash ? "h" : sr.sawMatchField ? "i" : ""; }

    /**
     * v4: guarda (em memória, sem endereços) o que o produto tinha à saída da escolha: para cada PT do ranking e cada referência, de onde veio (nome do addon), língua, variante,
     * marca (h = hash; i = o addon trouxe o campo m sem ser hash, visto ao nível da resposta; vazio = nada), fps declarado e a posição; e a ordem do ranking e a que ficou ativa.
     */
    private void captureMeta(int idx, SubtitleSync.SearchResult sr, Pick pk, SubTestAddons.Stats stats) {
        try {
            ArrayList<SubTestReplay.Meta> ms = new ArrayList<>();
            SubTestReplay.Choice ch = new SubTestReplay.Choice();
            for (int i = 0; i < pk.ranked.size(); i++) {
                SubtitleSync.Cand c = pk.ranked.get(i);
                SubTestReplay.Meta m = new SubTestReplay.Meta("p" + i);
                SubtitleSync.Found fo = null;
                for (SubtitleSync.Found q : sr.pt) if (q.url.equals(c.url)) { fo = q; break; }
                m.origin = fo == null ? "" : stats.keyOfOrigin(fo.origin);
                m.lang = c.lang == null ? "" : c.lang;
                m.variant = varName(c.ptVariant);
                m.mark = markOf(sr, c.hashMatch);
                m.fpsMilli = c.fpsMilli;
                m.pos = i;
                m.kind = fo != null && fo.ai ? "ia" : "srt";
                ms.add(m);
                ch.order.add(m.id);
            }
            ch.first = ch.order.isEmpty() ? "" : ch.order.get(0);
            ch.embPt = pk.embPt;
            candMeta.put(idx, ms);
            choiceOf.put(idx, ch);
            ArrayList<SubTestReplay.Meta> rm = new ArrayList<>();
            ArrayList<String> ru = new ArrayList<>();
            if (!sr.refsAssumed || !sr.refs.isEmpty()) for (SubtitleSync.Found rf : sr.refs) {
                if (ru.size() >= SubTestReplay.MAX_REFS_FULL) break;
                SubTestReplay.Meta m = new SubTestReplay.Meta("");
                m.origin = stats.keyOfOrigin(rf.origin);
                m.lang = rf.lang == null ? "" : rf.lang;
                m.mark = markOf(sr, rf.hashMatch);
                m.fpsMilli = rf.fpsMilli;
                m.urlIdx = ru.size();
                m.product = !sr.refsAssumed && ru.size() < 3;   // as que o produto carregou para o consenso
                m.kind = "srt";
                rm.add(m);
                ru.add(rf.url);
            }
            refMeta.put(idx, rm);
            refUrlsAll.put(idx, ru);
        } catch (Throwable ignored) {}
    }

    // ---------------------------------------------------------------- escolha da legenda (o caminho do player)
    private static final class Pick {
        /** as PT válidas, na ordem do ranking do player: a primeira é a que o player poria ativa */
        ArrayList<SubtitleSync.Cand> ranked = new ArrayList<>();
        /** como foi escolhida: o que o alinhamento usou (outro idioma, PT do hash, consenso, nenhuma) e, no ranking, se "lista" (sem nada de tempo nem consenso) */
        String kind = "", refWhy = "nenhuma";
        int aligned, embPt;
    }

    /** a PT embutida do ficheiro (como o player a procura): 0 = não vi, 1 = não tem, 2 = só forçada, 3 = tem PT embutida completa (ver EmbeddedSubs.Out.ptEmb); 12 s no máximo, ~0,4 MB */
    private int embPtOf(String url, java.util.concurrent.atomic.AtomicLong bytes) {
        try {
            EmbeddedSubs.Src es = EmbeddedSubs.source(url);
            if (es == null) return 0;
            try {
                EmbeddedSubs.Out eo = EmbeddedSubs.foreignStarts(es, () -> false, android.os.SystemClock.uptimeMillis() + 12_000L, m -> {});
                bytes.addAndGet(400_000);
                return eo.ptEmb;
            } finally { es.close(); }
        } catch (Throwable t) { return 0; }
    }

    /** uma legenda PT como o player a descarrega (PlayerActivity.fetchSubtitle), mas sem a pôr no leitor; null se não for legenda em português */
    private SubtitleSync.Cand fetchCand(SubtitleSync.Found fo, int rank, File f, java.util.concurrent.atomic.AtomicLong bytes, int idx) {
        try {
            byte[] b;
            if (fo.ai) {
                // addon de tradução por IA: a 1.ª tradução demora minutos; descarga paciente (segue redirects, repete respostas provisórias), como o player
                HttpFetch.Patient p = AiSubs.fetch(fo.url, aiTotalMs);
                b = p.body;
                if (p.broken) {
                    // erro de conta/chave do addon dito numa legenda: parou à primeira, nada guardado (nem o texto, nem a amostra); só o motivo fixo, sem endereço nem chave
                    aiWhy.put(idx, AiSubs.PLAN_WHY.equals(p.why) ? AiSubs.PLAN_WHY : AiSubs.BROKEN_WHY);
                    return null;
                }
                if (b == null) {
                    aiWhy.put(idx, "IA: " + p.why + " (" + p.attempts + " tentativas)" + (p.sample != null ? "; a resposta nunca veio em português" : ""));
                    if (p.sample != null) aiSample.put(idx, AiSubs.sampleCues(p.sample));
                }
            } else b = HttpFetch.get(fo.url, 8000, 12000, 20000);
            if (b == null || b.length < 200) return null;
            bytes.addAndGet(b.length);
            String text = SubtitleText.decode(b);
            if (fo.ai) text = AiSubs.toPortuguese(text);   // legenda dupla (original + tradução): só as linhas em português
            if (text == null || !SubtitleText.looksPortuguese(text)) { if (fo.ai) { aiWhy.put(idx, "IA: chegou mas não era português"); aiSample.put(idx, AiSubs.sampleCues(b)); } return null; }
            Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
            SubtitleSync.Cand c = new SubtitleSync.Cand();
            c.url = fo.url; c.file = f; c.text = text; c.rawText = text; c.lastMs = SubtitleText.lastCueEnd(text);
            c.rank = rank; c.hashMatch = fo.hashMatch; c.rel = fo.rel; c.lang = fo.lang; c.fpsMilli = fo.fpsMilli;
            c.ptVariant = PtVariant.detect(fo.lang, text);
            return c;
        } catch (Exception e) { return null; }
    }

    private long[] fetchStarts(String u, java.util.concurrent.atomic.AtomicLong bytes) {
        try {
            byte[] b = HttpFetch.get(u, 8000, 12000, 20000);
            if (b == null) return null;
            bytes.addAndGet(b.length);
            String tx = SubtitleText.decode(b);
            return tx == null ? null : SubtitleAlign.alignStarts(tx);
        } catch (Exception e) { return null; }
    }

    /**
     * O que o player faria com as legendas deste ficheiro (mesmo código: SubtitleSync.alignAll e SubtitleSync.rank, mesmas portas), para o teste medir o produto e não
     * só o piso "primeira PT do addon + áudio". Mede também se o ficheiro traz PT embutida (o player usa-a). Limites iguais aos do player: até 5 PT (SubtitlePre.MAX_PT), 4 ligações,
     * 20 s para descarregar, referência de tempo do hash (as que o addon marca m=h) ou, se não houver nenhuma, os tempos de uma legenda embutida de outro idioma (12 s).
     */
    private Pick playerPick(Src src, SubTestHash.Outcome ho, String fname, long runtimeMs, int idx, java.util.concurrent.atomic.AtomicLong bytes) {
        Pick pk = new Pick();
        SubtitleSync.SearchResult sr = ho.sr;
        ArrayList<SubtitleSync.Found> merged = new ArrayList<>(sr.pt);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(4);
        java.util.concurrent.ExecutorService aiPool = java.util.concurrent.Executors.newFixedThreadPool(2, r -> { Thread t = new Thread(r, "gf-ia-legenda"); t.setDaemon(true); return t; });
        try {
            ArrayList<java.util.concurrent.Future<long[]>> refFut = new ArrayList<>();
            if (!sr.refsAssumed) { ArrayList<String> ru3 = new ArrayList<>(); for (SubtitleSync.Found rf : sr.refs) if (ru3.size() < 3) ru3.add(rf.url); refUrls.put(idx, ru3); }
            if (!sr.refsAssumed) for (SubtitleSync.Found rf : sr.refs) { final String ru = rf.url; refFut.add(pool.submit(() -> fetchStarts(ru, bytes))); }
            final String eu = src.url;
            java.util.concurrent.Future<EmbeddedSubs.Out> embFut = pool.submit(() -> {
                EmbeddedSubs.Src es = EmbeddedSubs.source(eu);
                if (es == null) return new EmbeddedSubs.Out();
                try { return EmbeddedSubs.foreignStarts(es, () -> false, android.os.SystemClock.uptimeMillis() + 12_000L, m -> {}); }
                finally { es.close(); }
            });
            ArrayList<java.util.concurrent.Callable<SubtitleSync.Cand>> jobs = new ArrayList<>();
            // as de addons de IA têm o prazo paciente delas, à parte (não seguram nem são cortadas pelos 20 s das humanas)
            ArrayList<java.util.concurrent.Future<SubtitleSync.Cand>> aiFut = new ArrayList<>();
            final long aiT0 = System.currentTimeMillis();
            for (int i = 0; i < merged.size(); i++) {
                final int n = i;
                final SubtitleSync.Found fo = merged.get(i);
                final File cf = new File(dir, idx + "_c" + n + ".srt");
                if (fo.ai) aiFut.add(aiPool.submit(() -> fetchCand(fo, n, cf, bytes, idx)));
                else jobs.add(() -> fetchCand(fo, n, cf, bytes, idx));
            }
            ArrayList<SubtitleSync.Cand> ok = new ArrayList<>();
            for (java.util.concurrent.Future<SubtitleSync.Cand> f : pool.invokeAll(jobs, 20, java.util.concurrent.TimeUnit.SECONDS)) {
                try { if (!f.isCancelled()) { SubtitleSync.Cand c = f.get(); if (c != null) ok.add(c); } } catch (Exception ignored) {}
            }
            for (java.util.concurrent.Future<SubtitleSync.Cand> f : aiFut) {
                try { SubtitleSync.Cand c = f.get(Math.max(1000L, aiTotalMs + 15_000L - (System.currentTimeMillis() - aiT0)), java.util.concurrent.TimeUnit.MILLISECONDS); if (c != null) ok.add(c); }
                catch (java.util.concurrent.TimeoutException te) { f.cancel(true); aiWhy.putIfAbsent(idx, "IA: prazo"); }
                catch (Exception ignored) {}
            }
            ArrayList<long[]> refStarts = new ArrayList<>();
            boolean hashRef = false;
            for (java.util.concurrent.Future<long[]> rf : refFut) {
                try { long[] st = rf.get(8, java.util.concurrent.TimeUnit.SECONDS); if (st != null && st.length >= 20) { refStarts.add(st); hashRef = true; } } catch (Exception ignored) {}
            }
            boolean embRef = false;
            try {
                EmbeddedSubs.Out eo = embFut.get(14, java.util.concurrent.TimeUnit.SECONDS);
                pk.embPt = eo.ptEmb;
                bytes.addAndGet(400_000);   // a leitura do índice do MKV: cerca de 0,3-1 MB (o motor não diz quanto)
                if (refFut.isEmpty() && eo.starts != null && eo.starts.length >= 20) { refStarts.add(eo.starts); embRef = true; }   // como o player: só quando não há referência do hash
            } catch (Exception ignored) {}
            pk.refWhy = hashRef ? "hash" : embRef ? "embutida" : "nenhuma";
            if (ok.isEmpty()) return pk;
            StringBuilder lg = new StringBuilder();
            SubtitleSync.AlignReport ar = SubtitleSync.alignAll(ok, refStarts, lg);
            pk.aligned = ar.aligned;
            // pré-arranque: a duração REAL do ficheiro (cabeçalho, 1-2 pedidos Range de ~144 KiB) manda, como no player; sem ela o runtime do catálogo
            long fileMs = SourceProbe.duration(null, src.url, 2500);
            if (fileMs > 0) bytes.addAndGet(SourceProbe.lastBytes);
            long len = fileMs >= SourceVersion.MIN_REAL_MS ? fileMs : runtimeMs > 0 ? runtimeMs : 100 * 60_000L;
            pk.ranked = SubtitleSync.rank(ok, len, fname, lg);
            pk.kind = ar.refKind.equals("nenhuma") ? "lista" : ar.refKind;
            return pk;
        } catch (Exception e) {
            return pk;
        } finally {
            pool.shutdownNow();
            aiPool.shutdownNow();
            File[] fs = dir.listFiles((d, n) -> n.startsWith(idx + "_c"));
            if (fs != null) for (File x : fs) //noinspection ResultOfMethodCallIgnored
                x.delete();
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
                        JSONObject v = eps.get(SubTestSample.episodeIndex(cfg.seed, idx, eps.size()));   // v4 passo 3 / M5: sem o defeito das sementes seguidas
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
            // v4/B2: sem os ficheiros de aviso já vistos (só em memória: os endereços nunca vão para o relatório)
            java.util.Set<String> skipped = noticeSkips.get(r.idx);
            if (skipped != null) srcs.removeIf(x -> skipped.contains(x.url));
            Src src = srcs.isEmpty() ? null : (complete ? chooseComplete(srcs) : chooseLight(srcs));
            if (src == null) { r.audio = "ERROR"; r.note = skipped != null && !skipped.isEmpty() ? "só havia ficheiros de aviso" : "sem fonte"; return; }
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
            // v5 (F3): as mesmas legendas que o player junta no consenso (a ativa, as outras PT e as referências de outro idioma)
            final ArrayList<AudioSyncCore.V5Sub> v5in = new ArrayList<>();
            v5in.add(new AudioSyncCore.V5Sub(0, "p0", text, true, PtVariant.detect("", text)));
            for (CandidateScan.Cand c : others) v5in.add(new AudioSyncCore.V5Sub(c.id, "p" + c.id, c.cues, true, c.variant));
            int nrf = 0;
            final List<Cue[]> refsLoaded = loadRefs(r.idx, bytes);
            if (cfg.truth) { othersCache.put(r.idx, others); refsCache.put(r.idx, refsLoaded); }   // o modo verdade usa as mesmas legendas, sem as descarregar outra vez
            for (Cue[] rc : refsLoaded) v5in.add(new AudioSyncCore.V5Sub(-1, "r" + nrf++, rc, false, 0));
            ctl.step = "áudio janela 1/3";
            // v4 passo 3 / X1: o mesmo que o player faz com uma legenda validada por texto contra a embutida do ficheiro
            final boolean skipFar = PathPolicy.skipFarWindows("embutida".equals(r.pathRef) && "outro idioma".equals(r.pathKind), r.pathChosenAligned, r.pathAligned);
            // v4 passo 3 / M5: o resultado cedo (T1/T2) é o que os pais veem primeiro: regista-se o instante e o que era
            final long[] earlyAt = {0};
            final AudioSyncCore.Outcome[] earlyOut = {null};
            long[] t0 = {System.nanoTime()};
            AudioSyncCore.EarlyHook hook = eo -> { if (earlyOut[0] == null) { earlyAt[0] = Math.max(1, (System.nanoTime() - t0[0]) / 1_000_000L); earlyOut[0] = eo; } };
            try {
                o = core.runAuto(tok, src.url, v5in, 0, text, t.runtimeMs, 60_000L, 0, 240_000L, others, hook, skipFar);
                // v4/B2: a fonte era um vídeo de aviso: passa à fonte seguinte (até 2 vezes), sem contar como falha de captura
                // v4 passo 3 / E1: um erro do libVLC na captura (a fonte direta não abre) também tenta a fonte seguinte
                for (int again = 0; again < 2 && !ctl.cancel && (o.unavailable || libvlcError(o)); again++) {
                    if (o.unavailable) { r.noticeSkips++; noticeSkipped(r.idx, src.url); } else r.srcRetries++;
                    srcs.remove(src);
                    Src nx = srcs.isEmpty() ? null : (complete ? chooseComplete(srcs) : chooseLight(srcs));
                    if (nx == null) break;
                    src = nx; r.fonte = src.label;
                    ctl.step = "outra fonte";
                    earlyOut[0] = null; earlyAt[0] = 0; t0[0] = System.nanoTime();
                    o = core.runAuto(tok, src.url, v5in, 0, text, t.runtimeMs, 60_000L, 0, 240_000L, others, hook, skipFar);
                }
                if (o.unavailable) { r.noticeSkips++; noticeSkipped(r.idx, src.url); }
            }
            finally { done[0] = true; watch.interrupt(); }
            fill(r, o, false);
            fillEarly(r, o, earlyOut[0], earlyAt[0]);
            r.rules = rulesOf(o, skipFar);
            if (o.unavailable) r.origem = "fonte_aviso";
            // v4/M2: os dados para repetir esta análise offline (janelas de fala quantizadas e falas das legendas; sem áudio, texto, endereços nem chaves)
            try { r.replay = SubTestReplay.build(t.runtimeMs, 60_000L, o.windows, Cue.parseSrt(text), others, r.textShiftMs, r.textScale, r.textPieced); } catch (Throwable ignored) { r.replay = ""; }
            if (cfg.truth) productWins.put(r.idx, o.windows == null ? new Window[0] : o.windows);
            r.subVariant = "?";
            for (CandidateScan.Cand c : others) if (c.id == r.subKept) r.subVariant = varName(c.variant);
            bytes.addAndGet(o.st.realBytes > 0 ? o.st.realBytes : o.st.estBytes);
            r.audioBytes = bytes.get();   // v4 passo 3 / M5: sem o motor antigo (os bytes dele ficam em oldBytes)
            core.winProgress = null;
            if (compareOld && !ctl.cancel) {   // desligado por omissão (SubTestEngine.RUN_OLD_ENGINE)
                ctl.step = "motor antigo";
                AudioSyncCore.Outcome ob = core.run(src.url, text, t.runtimeMs, 60_000L, 0, OLD_MAX_BYTES);
                r.oldDone = true;
                r.oldAudio = kindName(ob.kind);
                r.oldOffsetMs = ob.kind == AudioSyncCore.Outcome.FIX ? ob.offsetMs : 0;
                r.oldMs = ob.st.totalWallMs;
                long ab = ob.st.realBytes > 0 ? ob.st.realBytes : ob.st.estBytes;
                r.oldBytes = ab;   // à parte: é só para comparar, não é custo do produto
                bytes.addAndGet(ab);
            }
        } finally {
            core.winProgress = null;
            live.settle(bytes.get());   // o total certo (o que o motor diz ter lido) substitui a leitura ao vivo
        }
    }

    // ---------------------------------------------------------------- modo verdade
    private final java.util.Map<Integer, Window[]> productWins = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<Integer, List<CandidateScan.Cand>> othersCache = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<Integer, List<Cue[]>> refsCache = new java.util.concurrent.ConcurrentHashMap<>();
    /** capturas falhadas seguidas a partir das quais se desiste do título (a fonte morreu) */
    private static final int TRUTH_MAX_FAILS = 6;

    /**
     * MODO VERDADE: depois do áudio do produto, lê cfg.truthWins janelas de cfg.truthWinSec s espalhadas por igual pelo filme (ordem que deixa qualquer prefixo bem espalhado),
     * com a mesma captura e o mesmo VAD do produto, e calcula o oráculo (SubTestTruth) para a legenda usada, as outras PT e as referências. Guarda em r.truth o "verdade" e em
     * r.replay o replay v3 com TODAS as janelas. Pausa e limite de dados valem entre janelas (ctl.gate). Nunca guarda endereços: só números e ids de legenda (p0, p<n>, r<n>).
     */
    @Override public void truth(SubTestEngine.Row r, SubTestEngine.Title t, SubTestEngine.Ctl ctl) throws Exception {
        long tStart = System.currentTimeMillis();
        java.util.concurrent.atomic.AtomicLong bytes = new java.util.concurrent.atomic.AtomicLong();
        final LiveRx live = new LiveRx(ctl.audio);
        live.start();
        try {
            File sf = new File(dir, r.idx + ".srt");
            if (!sf.exists()) { r.truthNote = "legenda em falta na cache"; return; }
            final long durMs = t.runtimeMs;
            if (durMs < 8 * 60_000L) { r.truthNote = "duração curta ou desconhecida"; return; }
            String text = new String(Files.readAllBytes(sf.toPath()), StandardCharsets.UTF_8);
            final Cue[] chosen = Cue.parseSrt(text);
            ctl.step = "verdade: a procurar a fonte";
            List<Src> srcs = sources(t.type, r.videoId.isEmpty() ? t.videoId : r.videoId, bytes);
            java.util.Set<String> skipped = noticeSkips.get(r.idx);
            if (skipped != null) srcs.removeIf(x -> skipped.contains(x.url));
            Src src = srcs.isEmpty() ? null : chooseComplete(srcs);
            if (src == null) { r.truthNote = "sem fonte"; return; }
            final SubTestTruth.Params P = new SubTestTruth.Params();
            P.wins = Math.max(8, cfg.truthWins);
            P.winMs = Math.max(10, cfg.truthWinSec) * 1000L;
            final long[][] plan = SubTestTruth.plan(durMs, P.wins, P.winMs);
            final ArrayList<Window> got = new ArrayList<>();
            final int[] fails = {0, 0};   // falhadas seguidas, falhadas no total
            final boolean[] stopped = {false};
            final int tok = ++runTok;
            ctl.step = "verdade: janela 1/" + plan.length;
            core.winProgress = null;
            core.prepare(tok);
            AudioSyncCore.Outcome o = core.truthWindows(tok, src.url, durMs, plan, new AudioSyncCore.TruthSink() {
                @Override public boolean before(int i, int n) throws InterruptedException {
                    if (ctl.cancel) { stopped[0] = true; return false; }
                    SubTestEngine.Gate g = ctl.gate;
                    if (g != null && !g.pass()) { stopped[0] = true; return false; }
                    if (fails[0] >= TRUTH_MAX_FAILS) return false;
                    ctl.step = "verdade: janela " + (i + 1) + "/" + n;
                    return true;
                }
                @Override public void after(int i, int n, Window w) {
                    if (w == null) { fails[0]++; fails[1]++; } else { fails[0] = 0; got.add(w); }
                }
            });
            bytes.addAndGet(o.st.realBytes > 0 ? o.st.realBytes : 0);
            if (ctl.cancel) return;   // o motor refaz o título ao retomar
            r.truthWinsRead = got.size();
            r.truthPartial = got.size() < plan.length;
            if (got.size() < 8) { r.truthNote = "só " + got.size() + " janelas lidas" + (fails[1] > 0 ? " (" + fails[1] + " capturas falharam)" : ""); return; }
            // o oráculo (CPU): em segundo plano, sem disputar o ecrã
            ctl.step = "verdade: a calcular";
            try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); } catch (Throwable ignored) {}
            final Window[] tw = got.toArray(new Window[0]);
            List<CandidateScan.Cand> others = othersCache.get(r.idx);
            if (others == null) others = loadOthers(r.idx, bytes);
            // v4: TODAS as referências que o produto tinha (não só as 3 do consenso) e TODAS as faixas embutidas de texto do ficheiro, todas classificadas pelo oráculo
            ArrayList<SubTestReplay.Meta> refMetas = new ArrayList<>();
            List<Cue[]> refs = loadRefsAll(r.idx, bytes, refMetas);
            ctl.step = "verdade: faixas embutidas";
            List<SubTestReplay.Emb> embs = loadEmbedded(src.url, bytes);
            ctl.step = "verdade: a calcular";
            java.util.LinkedHashMap<String, SubTestTruth.Verdict> vs = new java.util.LinkedHashMap<>();
            vs.put("p0", SubTestTruth.analyze(tw, chosen, durMs, P));
            for (CandidateScan.Cand c : others) vs.put("p" + c.id, SubTestTruth.analyze(tw, c.cues, durMs, P));
            for (int i = 0; i < refs.size(); i++) vs.put("r" + i, SubTestTruth.analyze(tw, refs.get(i), durMs, P));
            for (SubTestReplay.Emb e : embs) vs.put(e.meta.id, SubTestTruth.analyze(tw, e.cues, durMs, P));
            String best = SubTestTruth.classifyTitle(vs);
            r.truth = SubTestTruth.json(vs, best, plan.length, P.winMs, tw.length, r.truthPartial, durMs);
            r.truthClass = best == null ? SubTestTruth.INCONCLUSIVO : vs.get(best).cls;
            r.truthWinsInfo = vs.get("p0").info;
            r.truthClassP0 = vs.get("p0").cls;
            r.productRight = SubTestTruth.productRight(vs.get("p0"), r.audio, r.scale, r.offsetMs, durMs, 500);
            ArrayList<SubTestReplay.Meta> metas = new ArrayList<>();
            List<SubTestReplay.Meta> pm = candMeta.get(r.idx);
            if (pm != null) metas.addAll(pm);
            metas.addAll(refMetas);
            String full = SubTestReplay.buildFull(durMs, 60_000L, productWins.get(r.idx), tw, chosen, others, refs, r.textShiftMs, r.textScale, r.textPieced, metas, embs, choiceOf.get(r.idx));
            if (!full.isEmpty()) r.replay = full;
            else r.truthNote = "replay maior do que o limite: só o do produto";
        } finally {
            r.truthMs = System.currentTimeMillis() - tStart;
            r.truthBytes = bytes.get();
            live.settle(bytes.get());
            productWins.remove(r.idx); othersCache.remove(r.idx); refsCache.remove(r.idx); candMeta.remove(r.idx); refMeta.remove(r.idx); choiceOf.remove(r.idx); refUrlsAll.remove(r.idx);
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
    /** v5: as falas das referências de outro idioma (no máximo 3, até 700 000 caracteres cada) */
    private List<Cue[]> loadRefs(int idx, java.util.concurrent.atomic.AtomicLong bytes) {
        ArrayList<Cue[]> out = new ArrayList<>();
        List<String> l = refUrls.get(idx);
        if (l == null) return out;
        for (String u : l) {
            try {
                byte[] b = HttpFetch.get(u, 8000, 12000, 20000);
                if (b == null || b.length < 200 || b.length > 2_000_000) continue;
                bytes.addAndGet(b.length);
                String tx = SubtitleText.decode(b);
                if (tx == null || tx.length() > 700_000) continue;
                Cue[] cues = Cue.parseSrt(tx);
                if (cues.length >= 20) out.add(cues);
            } catch (Exception ignored) {}
        }
        return out;
    }

    /** modo verdade: TODAS as referências que o produto tinha (até MAX_REFS_FULL), com os metadados das que carregaram (ids r0, r1... pela ordem de carga) */
    private List<Cue[]> loadRefsAll(int idx, java.util.concurrent.atomic.AtomicLong bytes, List<SubTestReplay.Meta> metaOut) {
        ArrayList<Cue[]> out = new ArrayList<>();
        List<String> l = refUrlsAll.get(idx);
        List<SubTestReplay.Meta> rm = refMeta.get(idx);
        if (l == null) return out;
        for (int u = 0; u < l.size(); u++) {
            try {
                byte[] b = HttpFetch.get(l.get(u), 8000, 12000, 20000);
                if (b == null || b.length < 200 || b.length > 2_000_000) continue;
                bytes.addAndGet(b.length);
                String tx = SubtitleText.decode(b);
                if (tx == null || tx.length() > 700_000) continue;
                Cue[] cues = Cue.parseSrt(tx);
                if (cues.length < 20) continue;
                SubTestReplay.Meta m = new SubTestReplay.Meta("r" + out.size());
                SubTestReplay.Meta src = rm != null && u < rm.size() ? rm.get(u) : null;
                if (src != null) { m.origin = src.origin; m.lang = src.lang; m.mark = src.mark; m.fpsMilli = src.fpsMilli; m.urlIdx = src.urlIdx; m.product = src.product; m.kind = src.kind; }
                metaOut.add(m);
                out.add(cues);
            } catch (Exception ignored) {}
        }
        return out;
    }

    /** modo verdade: as faixas de texto embutidas (todas, também PT e forçadas) como falas só com início (a duração é estimada pelo intervalo até à seguinte); ids e0, e1... */
    private List<SubTestReplay.Emb> loadEmbedded(String url, java.util.concurrent.atomic.AtomicLong bytes) {
        ArrayList<SubTestReplay.Emb> out = new ArrayList<>();
        try {
            EmbeddedSubs.Src es = EmbeddedSubs.source(url);
            if (es == null) return out;
            try {
                EmbeddedSubs.Out eo = EmbeddedSubs.foreignStarts(es, () -> false, android.os.SystemClock.uptimeMillis() + 20_000L, m -> {}, true);
                bytes.addAndGet(400_000);
                for (EmbeddedSubs.Trk k : eo.tracks) {
                    if (out.size() >= SubTestReplay.MAX_EMB_FULL) break;
                    Cue[] cues = SubTestReplay.cuesFromStarts(k.starts);
                    if (cues.length < 20) continue;
                    SubTestReplay.Meta m = new SubTestReplay.Meta("e" + out.size());
                    m.origin = "embutida"; m.lang = k.lang == null ? "" : k.lang; m.variant = k.pt ? (m.lang.toLowerCase(java.util.Locale.ROOT).startsWith("pob") ? "BR" : "PT") : "";
                    m.kind = "inicios"; m.forced = k.forced;
                    out.add(new SubTestReplay.Emb(m, cues));
                }
            } finally { es.close(); }
        } catch (Throwable ignored) {}
        return out;
    }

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

    /** erro do libVLC ao capturar (a fonte não abre): vale tentar a fonte seguinte */
    static boolean libvlcError(AudioSyncCore.Outcome o) {
        return o != null && o.kind == AudioSyncCore.Outcome.ERROR && o.note != null && o.note.contains("erro do libVLC");
    }

    /** o resultado cedo e o tempo do produto: se o resultado cedo foi confirmado pela auditoria, é o instante dele; senão, o do fim */
    static void fillEarly(SubTestEngine.Row r, AudioSyncCore.Outcome o, AudioSyncCore.Outcome early, long earlyMs) {
        r.productMs = r.audioMs;
        if (early == null || !o.earlyDelivered) return;
        r.earlyMs = earlyMs;
        r.earlyWins = early.st.windows;
        r.earlyKind = kindName(early.kind);
        r.earlySame = o.auditSame;
        if (o.auditSame && earlyMs > 0 && earlyMs < r.audioMs) r.productMs = earlyMs;
    }

    static String rulesOf(AudioSyncCore.Outcome o, boolean skipFar) {
        StringBuilder b = new StringBuilder();
        if (o.result != null && o.result.bandAccepted) b.append("banda ").append(o.result.bandWins).append(' ');
        if (o.near != null && o.near.futile) b.append("futil@").append(o.near.futileWins).append(' ');
        if (o.near != null && o.near.farFailed > 0) b.append("longe-falhadas=").append(o.near.farFailed).append(' ');
        if (skipFar) b.append("x1 ");
        if (o.flow != null && o.flow.confirmWins > 0) b.append("confirma=").append(o.flow.confirmWins).append(' ');
        return b.toString().trim();
    }

    private static void fill(SubTestEngine.Row r, AudioSyncCore.Outcome o, boolean old) {
        r.capParts = o.st.capParts;
        if (o.near != null) { r.cutRounds = o.near.cutRounds; r.tailWins = o.near.tail; }
        r.suspect = o.estErrMs > 0 && o.kind == AudioSyncCore.Outcome.FIX && o.flow != null && o.flow.activeDec != null && o.flow.activeDec.suspect;
        if (o.flow != null) {
            r.subTried = o.flow.tried; r.confirmWins = o.flow.confirmWins; r.demoted = o.flow.demoted;
            r.flowNote = SubTestReport.clean(o.flow.note);
            r.subKept = o.flow.altId >= 0 ? o.flow.altId : 0;
        }
        if (o.v5 != null && !o.v5Fallback) {
            io.github.gabrielxyz404.gabiflix.audiosync.Arbiter.Verdict v = o.v5.verdict;
            r.v5Estado = v == null ? "?" : io.github.gabrielxyz404.gabiflix.audiosync.Arbiter.STATE[v.state];
            if (v != null && v.best != null) r.v5Melhor = v.best.label();
            if (v != null && v.second != null) r.v5Segunda = v.second.label();
            if (v != null && v.best != null && v.second != null) r.v5Margem = v.best.total - v.second.total;
            r.v5Regioes = o.v5.regions; r.v5Grupos = o.v5.groups == null ? 0 : o.v5.groups.nGroups; r.v5Extra = o.v5.extraWins; r.v5Mb = (int) (o.v5.bytesEst >> 20); r.v5V4 = o.v4Counted;
            if (v != null && v.best != null) r.z = v.best.total;
        } else if (o.v5Fallback) r.v5Estado = "SEM_GRUPO";
        if (o.alt != null && o.v5 != null) r.subKept = o.alt.id;
        r.audio = kindName(o.kind);
        // v4 passo 3 / M5: a ativa foi recusada e o player troca para outra PT que o áudio confirmou: é um acerto do produto (antes contava como recusa)
        r.swapped = o.alt != null && o.kind == AudioSyncCore.Outcome.REFUSED;
        if (r.swapped) r.audio = "SWAP";
        r.offsetMs = o.kind == AudioSyncCore.Outcome.FIX ? o.offsetMs : r.swapped && o.alt.dec != null && o.alt.dec.kind == io.github.gabrielxyz404.gabiflix.audiosync.Decision.FIX ? o.alt.dec.offsetMs : 0;
        r.scale = o.scale;
        r.windows = o.st.windows;
        r.audioMs = o.st.totalWallMs;
        r.note = SubTestReport.clean(o.note);
        if (o.result != null) {
            r.z = o.result.z; r.winsAgree = o.result.winsAgree; r.winsValid = o.result.winsValid;
            if (o.result.accepted) r.estErrMs = o.result.winMaxDev;
            r.origem = r.swapped ? "troca" : o.kind == AudioSyncCore.Outcome.REFUSED ? "recusa" : o.result.windows <= 2 ? "parcial" : o.result.windows <= 3 ? "near_etapa1" : "near_etapa2";
        } else r.origem = o.kind == AudioSyncCore.Outcome.ERROR ? "erro" : o.kind == AudioSyncCore.Outcome.SKIPPED ? "saltado" : "";
    }
}
