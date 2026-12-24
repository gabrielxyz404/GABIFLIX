package io.github.gabrielxyz404.gabiflix;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.SystemClock;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * "Tradução no aparelho" (só telemóvel Android; a TV nunca traduz): quando, depois da procura nos addons, não há nenhuma legenda PT utilizável
 * (nem humana nem de IA, nem PT embutida), traduz EM SEGUNDO PLANO a melhor legenda inglesa para português com o Bergamot (processo à parte, TradutorService)
 * e entrega-a ao leitor como mais uma faixa "PT (tradução no aparelho)". O vídeo nunca espera. A traduzida tem EXATAMENTE os tempos da inglesa; o motor de
 * sincronização (que não se toca) trata-a como qualquer outra PT. Último recurso: nunca substitui uma PT utilizável.
 *
 * O mesmo vale para as outras línguas dos perfis (espanhol, francês, alemão, italiano): onde aqui se lê PT, é a língua das legendas do título ({@link #lang}).
 *
 * Rapidez: começa logo que os addons dizem que não há PT (não espera pelo vídeo nem pelo addon de IA), a partir da posição do filme, e entrega as primeiras falas em
 * segundos; o resto junta-se à mesma faixa. Se afinal o ficheiro traz PT, pára sem mostrar nada.
 *
 * Fonte da inglesa, por ordem: (1) a do addon que casa com o hash do ficheiro (prova a versão e vem num só pedido); (2) a embutida no próprio ficheiro (MKV, pelo
 * índice), ou a do addon que bate com esse índice; (3) uma do addon que outra confirma pelos tempos (consenso). Guardadas para sempre (storeDir) por título + ficheiro + legenda
 * inglesa + modelo: cada título traduz-se uma só vez. Quando a PT que havia foi recusada pelo motor de sincronização em TODAS as candidatas (outra versão do filme),
 * a tradução também é último recurso válido, mas só com (1) ou (2), que provam a versão.
 */
final class TradutorFlow {
    static final String EXTRA = "gfTraducao";
    /** as traduções ficam guardadas na app (não na cache do sistema) e não caducam; só saem as mais antigas se passarem de MAX_CACHE_FILES (~80 KB cada) */
    static final long MAX_AGE_MS = Long.MAX_VALUE;
    static final int MAX_CACHE_FILES = 1500, MIN_CUES = TradutorRegras.MIN_CUES;

    interface Host {
        Context ctx();
        boolean dead();
        /** o filme está a encher o buffer (a rede é dele) */
        boolean videoBusy();
        /** o leitor já ligou as legendas baixadas (a partir daqui sabe-se se há PT embutida) */
        boolean subsAttached();
        boolean aiStarted();
        boolean aiPending();
        /** há PT candidata a tocar (humana ou de IA) */
        boolean ptAvailable();
        /** as legendas do título não batem com a do próprio vídeo: só a inglesa do ficheiro serve */
        boolean videoIsOther();
        boolean embeddedPtFull();
        String titleId();
        String fileId();
        String videoUrl();
        /** onde o filme está (ms): a tradução começa por aí */
        long positionMs();
        /** texto UTF-8 de uma legenda do addon (null se falhou); o endereço nunca vai para o registo */
        String fetchText(String url);
        void log(String s);
        void notice(String s, int ms);
        /** entrega na thread da interface; false = já não vale (entretanto apareceu PT) */
        void deliver(Result r);
        void report(String body, String result);
        /** a rede ativa tem limite de dados (pergunta-se antes de descarregar o modelo) */
        boolean metered();
        /** pergunta à pessoa (bloqueia a thread do tradutor, não a interface): true = pode descarregar */
        boolean askDownload(int mb);
        /** só nos APK de teste: salta o modelo e usa o motor de mentira */
        boolean testFake();
        /** filme transferido: não há onde ir buscar uma segunda inglesa que confirme a primeira */
        boolean offline();
        /** só nos APK de teste: atraso por lote do motor de mentira (ms) */
        long testSlowMs();
        /** o pedido da pessoa (botão "Traduzir do inglês") acabou sem legenda: motivo em palavras simples */
        void manualFailed(String why);
    }

    static final class Result {
        String srt, engineId = "", modelVersion = "", lang = "pt";
        SubTranslate.Source source;
        boolean hashMatch, cached, forced, manual;
        /** ainda só as primeiras falas: o resto chega em entregas seguintes */
        boolean partial;
        /** a que o teste de legendas traduziu e o áudio confirmou; sameFile = conferida neste mesmo ficheiro */
        boolean verified, sameFile;
        long firstMs;
        long extractMs, modelMs, loadMs, translateMs, totalMs, peakKb;
        int translated, total, skipped;
        String enName = "", trace = "";
    }

    private final Host h;
    private final List<SubtitleSync.Found> en;
    /** a língua para que se traduz */
    final String lang;
    private volatile boolean cancelled = false, running = false, delivered = false;
    private volatile ServiceConnection conn;
    private final HashSet<Object> rejected = new HashSet<>();
    private final ArrayList<String> trace = new ArrayList<>();
    private volatile boolean reported = false;

    /** UMA linha de decisão: vai para o painel Detalhes (prefixo fixo) e para o relatório "traducao_aparelho" (só texto e números, nunca endereços) */
    private void step(String s) {
        synchronized (trace) { trace.add(String.format(Locale.ROOT, "%.1fs %s", (SystemClock.elapsedRealtime() - born) / 1000.0, s)); }
        h.log("tradução no aparelho: " + s);
    }
    private final long born = SystemClock.elapsedRealtime();

    private String bodyOf(Result r, String problem, long t0) {
        StringBuilder b = new StringBuilder(reportBody(r, problem, t0));
        b.append("passos:\n");
        synchronized (trace) { for (String t : trace) b.append("  ").append(t).append('\n'); }
        return b.toString();
    }

    /** o fim de uma decisão: regista a linha e envia o relatório "traducao_aparelho" (uma vez por arranque), mesmo quando falha */
    private void end(String result, Result r, String problem, long t0) {
        step("fim: " + result + (problem == null || problem.isEmpty() ? "" : " (" + problem + ")"));
        reported = true;
        if (r == null) r = new Result();
        r.lang = lang;
        h.report(bodyOf(r, problem, t0), result);
        // "não é preciso, há PT" só acontece no arranque automático: se a pessoa pediu entretanto, launch volta a correr
        if (manual && !result.equals("nao_precisa")) { manual = false; h.manualFailed(TradutorRegras.plainReason(result)); }
    }

    TradutorFlow(Host host, List<SubtitleSync.Found> english, String lang) { this.h = host; this.lang = lang; this.en = english == null ? new ArrayList<>() : new ArrayList<>(english); }

    // ---------- quando se pode traduzir ----------
    static File storeDir(Context c) { return new File(c.getNoBackupFilesDir(), "traducoes"); }

    /** as traduções feitas antes desta versão estavam na cache do sistema: passam para o sítio definitivo */
    private static void adopt(File old, File store) {
        File[] fs = old.listFiles((d, n) -> n.length() == 44 && n.endsWith(".srt"));
        if (fs == null || fs.length == 0) return;
        store.mkdirs();
        for (File f : fs) { File to = new File(store, f.getName()); if (to.exists() || !f.renameTo(to)) f.delete(); }
    }

    // ---------------------------------------------------------------- traduções verificadas pelo teste de legendas
    /** a legenda de um título que o teste traduziu e o áudio confirmou: o leitor usa-a logo, mesmo havendo PT (a PT desse título estava errada ou faltava) */
    static File verifiedDir(Context c) { return new File(storeDir(c), "verificadas"); }
    private static String verifiedKey(String title) { return SubTranslate.cacheKey(title, "", "verificada", ""); }

    static void putVerified(Context c, String title, String srt, String fileId) throws java.io.IOException {
        File d = verifiedDir(c);
        d.mkdirs();
        String k = verifiedKey(title);
        File tmp = new File(d, k + ".tmp");
        Files.write(tmp.toPath(), srt.getBytes(StandardCharsets.UTF_8));
        Files.write(new File(d, k + ".id").toPath(), (fileId == null ? "" : fileId).getBytes(StandardCharsets.UTF_8));
        if (!tmp.renameTo(new File(d, k + ".srt"))) throw new java.io.IOException("não gravou");
    }

    /** uma tradução feita fora do leitor (o episódio seguinte), guardada pelo TEXTO inglês: o leitor acha-a quando escolher essa mesma inglesa */
    static void storeTranslation(Context c, String title, String enText, String engineId, String pt) throws java.io.IOException {
        File store = storeDir(c);
        store.mkdirs();
        String textId = "t:" + SubTranslate.cacheKey("", enText, "");
        SubTranslate.cachePut(store, SubTranslate.cacheKey(title, textId, engineId), pt, true);
        trim(store);
    }

    /** {srt, ficheiro em que foi conferida}; null = não há */
    static String[] getVerified(Context c, String title) {
        if (title == null || title.isEmpty()) return null;
        File d = verifiedDir(c);
        String k = verifiedKey(title);
        try {
            String srt = new String(Files.readAllBytes(new File(d, k + ".srt").toPath()), StandardCharsets.UTF_8);
            File idf = new File(d, k + ".id");
            String id = idf.exists() ? new String(Files.readAllBytes(idf.toPath()), StandardCharsets.UTF_8) : "";
            return new String[]{srt, id};
        } catch (Throwable t) { return null; }
    }

    /** traduz uma legenda inteira de uma vez, fora do leitor (o teste de legendas); descarrega o modelo se faltar. null = cancelado */
    static String translateNow(Context c, String enSrt, String lang, boolean fake, java.util.function.BooleanSupplier stop) throws Exception {
        File md = modelDir(c, lang);
        String ver = fake ? "teste" : TradutorModelo.version(md);
        if (ver == null) ver = TradutorModelo.download(md, lang, (d, t) -> {}, stop);
        if (ver == null || stop.getAsBoolean()) return null;
        File dir = new File(c.getCacheDir(), "traducao");
        dir.mkdirs();
        File in = new File(dir, "teste-in.srt"), out = new File(dir, "teste-out.srt");
        try {
            Files.write(in.toPath(), enSrt.getBytes(StandardCharsets.UTF_8));
            out.delete();
            Bundle b = new Bundle();
            b.putString("in", in.getPath()); b.putString("out", out.getPath()); b.putString("cfg", new File(md, TradutorModelo.CONFIG).getPath()); b.putString("model", "en" + lang + "-" + ver); b.putString("lang", lang);
            if (fake) b.putBoolean("fake", true);
            final CountDownLatch done = new CountDownLatch(1);
            final AtomicReference<Bundle> res = new AtomicReference<>();
            final android.os.HandlerThread ht = new android.os.HandlerThread("gf-tradutor-teste");
            ht.start();
            final Messenger reply = new Messenger(new Handler(ht.getLooper()) {
                @Override public void handleMessage(Message m) { if (m.what == TradutorService.MSG_DONE) { res.set(m.getData()); done.countDown(); } }
            });
            ServiceConnection sc = new ServiceConnection() {
                @Override public void onServiceConnected(ComponentName n, IBinder ib) {
                    try { Message m = Message.obtain(null, TradutorService.MSG_RUN); m.setData(b); m.replyTo = reply; new Messenger(ib).send(m); }
                    catch (Throwable t) { done.countDown(); }
                }
                @Override public void onServiceDisconnected(ComponentName n) { done.countDown(); }
            };
            if (!c.bindService(new Intent(c, TradutorService.class), sc, Context.BIND_AUTO_CREATE)) throw new Exception("o processo do tradutor não arrancou");
            try { for (int i = 0; i < 9000 && !stop.getAsBoolean(); i++) if (done.await(200, TimeUnit.MILLISECONDS)) break; }
            finally { try { c.unbindService(sc); } catch (Throwable ignored) {} ht.quitSafely(); }
            if (stop.getAsBoolean()) return null;
            Bundle r = res.get();
            if (r == null || !r.getBoolean("ok")) throw new Exception(r == null ? "o processo do tradutor parou" : String.valueOf(r.getString("err")));
            String pt = new String(Files.readAllBytes(out.toPath()), StandardCharsets.UTF_8);
            String bad = TradutorRegras.validate(enSrt, pt, lang);
            if (bad != null) throw new Exception("tradução descartada: " + bad);
            return pt;
        } finally { in.delete(); out.delete(); }
    }

    static File modelDir(Context c, String lang) { return new File(c.getFilesDir(), "traducao/en" + lang); }
    /** motor + modelo (entra na chave da cache) */
    static String engineId(String lang, String ver) { return "bergamot-en" + lang + "-" + ver; }

    /** só no telemóvel de 64 bits com a biblioteca no APK e RAM que chegue; a TV nunca (nem tenta carregar a biblioteca) */
    static String unavailable(Context c, boolean tv, boolean settingOn) {
        if (tv) return "TV";
        if (!settingOn) return "desligada nas definições";
        boolean arm64 = false;
        for (String a : Build.SUPPORTED_ABIS) if (a.equals("arm64-v8a")) arm64 = true;
        if (!arm64) return "aparelho sem arm64";
        if (!new File(c.getApplicationInfo().nativeLibraryDir, "libgfbergamot.so").isFile()) return "este APK não traz o tradutor";
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        try { ((ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(mi); } catch (Throwable t) { return null; }
        if (mi.totalMem < 3L << 30) return "pouca RAM (" + (mi.totalMem >> 20) + " MB)";
        return null;
    }

    // ---------- arranque ----------
    /** depois da procura nos addons: espera (sem bloquear nada) que se perceba se há PT e, se não houver, traduz */
    void start() { launch(false); }

    /** a pessoa pediu: traduz mesmo que haja PT, sem esperar por ninguém */
    private volatile boolean manual = false;
    void request() { manual = true; step("pedida pela pessoa (botão)"); launch(false); }
    boolean busy() { return manual && running; }
    /** a trabalhar agora (pedida ou não) */
    boolean active() { return running; }

    /** o motor de sincronização recusou esta candidata PT; se foram TODAS, a tradução da inglesa que prova a versão passa a ser último recurso */
    void ptNotConfirmed(Object cand, int ptCandidates) {
        synchronized (rejected) {
            rejected.add(cand);
            if (ptCandidates > 0 && rejected.size() >= ptCandidates) { h.log("tradução no aparelho: todas as PT foram recusadas pelo sincronizador"); launch(true); }
        }
    }

    /** as PT do título são de outro vídeo: traduz já a inglesa que vem no ficheiro (forçada = só aceita a do próprio vídeo ou a do hash) */
    void otherVideo() { h.log("tradução no aparelho: as PT não batem com o vídeo"); launch(true); }

    void cancel() {
        cancelled = true;
        ServiceConnection c = conn;
        if (c != null) { try { h.ctx().unbindService(c); } catch (Throwable ignored) {} conn = null; }
    }

    private void launch(final boolean forced) {
        if (running || delivered || cancelled) return;
        running = true;
        Thread t = new Thread(() -> { try { run(forced); } catch (Throwable x) { end("erro", new Result(), x.toString(), SystemClock.elapsedRealtime()); } finally { running = false; if (manual && !delivered && !gone()) launch(false); } }, "gf-traducao");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.start();
    }

    private boolean gone() { return cancelled || h.dead(); }
    /** já se sabe que a tradução não faz falta (há PT e ninguém a pediu) */
    private boolean needless(boolean forced) {
        if (forced || manual || shown) return false;
        if (h.ptAvailable()) return true;
        if (embSeen) return false;   // as faixas do ficheiro não mudam: pergunta-se uma só vez ao leitor (cada pergunta disputa o cadeado do libVLC com o filme)
        boolean known = h.subsAttached(), full = h.embeddedPtFull();
        if (known && !full) embSeen = true;
        return full;
    }
    private volatile boolean embSeen = false;

    /** o filme primeiro: só se carrega o tradutor depois de o vídeo tocar 3 s seguidos sem encher o buffer (no máximo 40 s à espera) */
    private void awaitSteady(boolean forced) {
        awaitAttached();
        int calm = 0;
        for (int i = 0; i < 200 && calm < 15 && !stop(forced); i++) { calm = h.videoBusy() ? 0 : calm + 1; nap(200); }
    }
    private boolean stop(boolean forced) { return gone() || needless(forced); }
    /** o leitor já mostra as primeiras falas */
    private volatile boolean shown = false;

    /** espera que o leitor conheça as faixas do ficheiro (só aí se sabe se ele traz PT); no máximo 20 s */
    private void awaitAttached() { for (int i = 0; i < 100 && !h.subsAttached() && !gone(); i++) nap(200); }

    /** textos das inglesas do addon, pedidos todos ao mesmo tempo e uma só vez */
    private final java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.FutureTask<String>> texts = new java.util.concurrent.ConcurrentHashMap<>();
    private java.util.concurrent.FutureTask<String> ask(String url) {
        java.util.concurrent.FutureTask<String> f = new java.util.concurrent.FutureTask<>(() -> h.fetchText(url)), old = texts.putIfAbsent(url, f);
        if (old != null) return old;
        Thread t = new Thread(f, "gf-tradutor-en");
        t.setDaemon(true);
        t.start();
        return f;
    }
    private String textOf(String url) { try { return ask(url).get(30, TimeUnit.SECONDS); } catch (Throwable t) { return null; } }

    private void nap(long ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { cancelled = true; } }

    private void run(boolean forced) {
        final long t0 = SystemClock.elapsedRealtime();
        step("arrancou" + (forced ? " (forçada: o sincronizador recusou as PT)" : "") + "; inglesas do addon: " + en.size());
        { Result r0 = new Result(); r0.forced = forced; r0.lang = lang; h.report(bodyOf(r0, null, t0), "arrancou"); }
        // não se espera por ninguém: sem PT nos addons começa-se já; se o vídeo afinal trouxer PT (só se sabe quando arranca), pára-se
        if (needless(forced)) { end("nao_precisa", null, "há legenda PT", t0); return; }
        final Result r = new Result();
        r.forced = forced;
        File cdir = new File(h.ctx().getCacheDir(), "traducao"), store = storeDir(h.ctx());
        adopt(cdir, store);
        String ver = TradutorModelo.version(modelDir(h.ctx(), lang));
        final boolean fake = h.testFake();
        if (fake && ver == null) ver = "teste";
        String engineId = fake ? "pt".equals(lang) ? "fake" : "fake-" + lang : engineId(lang, ver == null ? "?" : ver);
        String title = h.titleId() == null ? "" : h.titleId(), file = h.fileId() == null ? "" : h.fileId();

        // 1) já traduzida antes? (cada título só uma vez)
        if (ver != null) {
            ArrayList<String[]> ids = new ArrayList<>();   // {id da inglesa, fonte}
            ids.add(new String[]{"emb", "embutida"});
            for (SubtitleSync.Found f : en) ids.add(new String[]{(f.hashMatch ? "h:" : "c:") + f.url, f.hashMatch ? "hash" : "consenso"});
            for (String[] id : ids) {
                if (forced && id[1].equals("consenso")) continue;
                String srt = SubTranslate.cacheGet(store, SubTranslate.cacheKey(title, file, id[0], engineId), MAX_AGE_MS, System.currentTimeMillis());
                if (srt == null) continue;
                r.srt = srt; r.cached = true; r.engineId = engineId; r.modelVersion = ver;
                r.source = id[1].equals("embutida") ? SubTranslate.Source.EMBEDDED : id[1].equals("hash") ? SubTranslate.Source.HASH : SubTranslate.Source.CONSENSUS;
                r.hashMatch = r.source != SubTranslate.Source.CONSENSUS;
                r.totalMs = SystemClock.elapsedRealtime() - t0;
                touch(store, SubTranslate.cacheKey(title, file, id[0], engineId));
                awaitAttached();
                if (gone()) return;
                if (needless(forced)) { end("nao_precisa", null, "há legenda PT no vídeo", t0); return; }
                step("já estava traduzida (cache, fonte " + r.source.label + ")");
                deliver(r);
                return;
            }
        }

        // 2) escolher a inglesa: embutida > hash > consenso
        String enText = null, enId = null;
        long x0 = SystemClock.elapsedRealtime();
        String why1 = "";
        for (int i = 0; i < en.size() && i < 4; i++) ask(en.get(i).url);
        // a que casa com o ficheiro pelo hash já prova a versão: não se espera pelo vídeo
        for (SubtitleSync.Found f : en) {
            if (!f.hashMatch) continue;
            String t = textOf(f.url);
            if (stop(forced)) break;
            if (t != null && TradutorRegras.isEnglishSrt(t)) { enText = t; enId = "h:" + f.url; r.source = SubTranslate.Source.HASH; r.hashMatch = true; r.enName = f.origin; step("inglesa do addon que casa com o ficheiro"); break; }
        }
        if (enText == null && !gone()) awaitAttached();   // o vídeo abre primeiro: só depois se lê o índice dele
        if (!gone() && needless(forced)) { end("nao_precisa", null, "há legenda PT", t0); return; }
        EmbeddedSubs.Src es = enText != null ? null : EmbeddedSubs.source(h.videoUrl());
        if (enText != null) why1 = "não foi preciso";
        else if (es != null) {
            try {
                // primeiro só o índice do vídeo (poucos pedidos): se a inglesa de um addon bater com ele, usa-se essa, que vem inteira num só pedido
                EmbeddedSubs.Out o = EmbeddedSubs.extractEnglish(es, () -> stop(forced), SystemClock.uptimeMillis() + 240_000L, m -> h.log("tradução no aparelho: embutida: " + m), idx -> {
                    for (SubtitleSync.Found f : en) {
                        if (gone()) return null;
                        String s = TradutorRegras.fitToIndex(textOf(f.url), idx);
                        if (s != null) return s;
                    }
                    step("nenhuma inglesa do addon bate com o índice do vídeo (" + en.size() + "); lê a do vídeo devagar");
                    return null;
                }, () -> h.videoBusy());
                if (o.srt != null && o.cues >= MIN_CUES) { enText = o.srt; enId = "emb"; r.source = SubTranslate.Source.EMBEDDED; r.hashMatch = true; r.enName = o.track; step((o.whole ? "inglesa do addon confirmada pelo índice do vídeo (" : "inglesa embutida lida (") + o.cues + " falas em " + o.ms + " ms, faixa \"" + o.track + "\")"); }
                else why1 = o.why;
            } finally { es.close(); }
        } else why1 = "endereço do vídeo não suportado";
        if (enText == null) step("sem inglesa embutida (" + why1 + ")");
        if (gone()) return;
        if (needless(forced)) { end("nao_precisa", null, "há legenda PT", t0); return; }
        if (enText == null && h.videoIsOther()) { if (!gone()) end("outro_video", r, "as legendas do título não são deste vídeo e a inglesa do ficheiro não se lê (" + why1 + ")", t0); return; }
        if (enText == null && !forced) {
            ArrayList<String[]> texts = new ArrayList<>();   // {url, texto}
            ArrayList<long[]> starts = new ArrayList<>();
            for (SubtitleSync.Found f : en) {
                if (f.hashMatch || texts.size() >= 3) continue;
                String t = textOf(f.url);
                if (t == null || !TradutorRegras.isEnglishSrt(t)) continue;
                long[] st = SubtitleAlign.alignStarts(t);
                if (st == null || st.length < MIN_CUES) continue;
                texts.add(new String[]{f.url, t, f.origin}); starts.add(st);
            }
            outer:
            for (int i = 0; i < texts.size(); i++) for (int j = i + 1; j < texts.size(); j++) {
                if (TradutorRegras.agree(starts.get(i), starts.get(j))) { enText = texts.get(i)[1]; enId = "c:" + texts.get(i)[0]; r.source = SubTranslate.Source.CONSENSUS; r.hashMatch = false; r.enName = texts.get(i)[2]; break outer; }
            }
            // a pessoa pediu e só há uma inglesa sem prova de versão: serve na mesma (o acerto pelo áudio trata dos tempos)
            // filme transferido: também serve sozinha, porque não há rede para a confirmar com outra
            if (enText == null && (manual || h.offline()) && !texts.isEmpty()) { enText = texts.get(0)[1]; enId = "c:" + texts.get(0)[0]; r.source = SubTranslate.Source.CONSENSUS; r.hashMatch = false; r.enName = texts.get(0)[2]; step("só há uma inglesa, sem confirmação da versão: usa-se porque " + (manual ? "foi pedida" : "o filme é transferido")); }
        }
        r.extractMs = SystemClock.elapsedRealtime() - x0;
        if (enText == null || gone()) { if (!gone()) end("sem_fonte_en", r, "nenhuma legenda inglesa utilizável (embutida: " + why1 + "; hash/consenso: " + en.size() + " do addon)", t0); return; }

        // o mesmo texto inglês já foi traduzido para outra cópia deste título: serve tal e qual
        String textId = "t:" + SubTranslate.cacheKey("", enText, "");
        if (ver != null) {
            String srt = SubTranslate.cacheGet(store, SubTranslate.cacheKey(title, textId, engineId), MAX_AGE_MS, System.currentTimeMillis());
            if (srt != null) {
                r.srt = srt; r.cached = true; r.engineId = engineId; r.modelVersion = ver;
                try { SubTranslate.cachePut(store, SubTranslate.cacheKey(title, file, enId, engineId), srt, true); } catch (Throwable ignored) {}
                r.totalMs = SystemClock.elapsedRealtime() - t0;
                awaitAttached();
                if (gone()) return;
                if (needless(forced)) { end("nao_precisa", null, "há legenda PT no vídeo", t0); return; }
                step("este texto já estava traduzido (outra cópia do título)");
                deliver(r);
                return;
            }
        }

        // 3) o modelo (36 MB, só da primeira vez)
        File md = modelDir(h.ctx(), lang);
        long m0 = SystemClock.elapsedRealtime();
        if (ver == null) {
            awaitAttached();   // não se descarrega nem se pergunta nada antes de saber que faz falta
            if (gone()) return;
            if (needless(forced)) { end("nao_precisa", null, "há legenda PT", t0); return; }
            int mb = (int) (TradutorModelo.APPROX_BYTES / 1_000_000L);
            if (h.metered()) {
                step("rede com limite de dados: a perguntar antes de descarregar o modelo (" + mb + " MB)");
                if (!h.askDownload(mb)) { if (!gone()) end("modelo_recusado", r, "a pessoa não quis descarregar " + mb + " MB com limite de dados", t0); return; }
            }
            step("a descarregar o modelo de tradução (" + mb + " MB, só desta vez)");
            h.notice("A descarregar o modelo de tradução (" + mb + " MB), só desta vez", 6000);
            final int[] lastPct = {-1};
            try {
                ver = TradutorModelo.download(md, lang, (done, total) -> {
                    int pct = total > 0 ? (int) (done * 100 / total) : 0;
                    if (pct / 20 != lastPct[0] / 20 || lastPct[0] < 0) { lastPct[0] = pct; h.notice("A descarregar o modelo de tradução: " + pct + " %", 2500); }
                }, () -> gone());
            }
            catch (Throwable t) { step("o modelo não descarregou (" + t.getMessage() + ")"); if (!gone()) end("falhou", r, "modelo: " + t.getMessage(), t0); return; }
            step("modelo " + ver + " descarregado em " + (SystemClock.elapsedRealtime() - m0) + " ms");
            engineId = engineId(lang, ver);
        }
        r.modelMs = SystemClock.elapsedRealtime() - m0;
        r.modelVersion = ver; r.engineId = engineId;
        if (gone()) return;
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        try { ((ActivityManager) h.ctx().getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(mi); if (!fake && mi.availMem < 500L << 20) { end("adiada", r, "pouca RAM livre agora (" + (mi.availMem >> 20) + " MB); fica para a próxima", t0); return; } } catch (Throwable ignored) {}

        // 4) traduzir no processo à parte
        cdir.mkdirs();
        File in = new File(cdir, "in-" + android.os.Process.myPid() + ".srt"), out = new File(cdir, "out-" + android.os.Process.myPid() + ".srt"), part = new File(cdir, "part-" + android.os.Process.myPid() + ".srt");
        try {
            Files.write(in.toPath(), enText.getBytes(StandardCharsets.UTF_8));
            out.delete(); part.delete();
            awaitSteady(forced);
            if (gone()) return;
            if (needless(forced)) { end("nao_precisa", null, "o vídeo traz legenda PT", t0); return; }
            final long from = Math.max(0, h.positionMs() - 10_000);
            step("a traduzir em segundo plano (fonte " + r.source.label + ", modelo " + lang + " " + ver + ", a partir de " + from / 1000 + " s)");
            Bundle b = new Bundle();
            b.putString("in", in.getPath()); b.putString("out", out.getPath()); b.putString("cfg", new File(md, TradutorModelo.CONFIG).getPath()); b.putString("model", "en" + lang + "-" + ver); b.putString("lang", lang); b.putString("part", part.getPath()); b.putLong("startMs", from); if (fake) { b.putBoolean("fake", true); b.putLong("fakeSlowMs", h.testSlowMs()); }
            final String fEn = engineId, fVer = ver;
            Bundle res = runService(b, (done, total) -> first(r, part, done, total, fEn, fVer, t0), () -> stop(forced));
            if (gone()) return;
            if (res == null && needless(forced)) { end("nao_precisa", null, "o vídeo traz legenda PT", t0); return; }
            if (res == null || !res.getBoolean("ok") || !out.isFile()) {
                String err = res == null ? "sem resposta" : res.getString("err", "?");
                fill(r, res);
                end("falhou", r, err, t0);
                return;
            }
            fill(r, res);
            String srt = new String(Files.readAllBytes(out.toPath()), StandardCharsets.UTF_8);
            String bad = TradutorRegras.validate(enText, srt, lang);
            if (bad != null) { end("descartada", r, bad, t0); return; }
            r.srt = srt;
            SubTranslate.cachePut(store, SubTranslate.cacheKey(title, file, enId, engineId), srt, true);
            SubTranslate.cachePut(store, SubTranslate.cacheKey(title, textId, engineId), srt, true);
            trim(store);
            r.totalMs = SystemClock.elapsedRealtime() - t0;
            if (!shown) awaitAttached();
            if (gone()) return;
            if (needless(forced)) { end("nao_precisa", null, "há legenda PT no vídeo", t0); return; }
            deliver(r);
        } catch (Throwable t) {
            end("erro", r, t.toString(), t0);
        } finally { in.delete(); out.delete(); part.delete(); new File(part.getPath() + ".tmp").delete(); new File(out.getPath() + ".tmp").delete(); }
    }

    /** as falas já traduzidas vão logo para o leitor (a partir da posição do filme); o resto junta-se à mesma faixa à medida que fica pronto */
    private void first(Result base, File part, int done, int total, String engineId, String ver, long t0) {
        if (gone() || !h.subsAttached() || needless(base.forced)) return;
        String srt;
        try { srt = new String(Files.readAllBytes(part.toPath()), StandardCharsets.UTF_8); } catch (Throwable t) { return; }
        if (!shown && !TradutorRegras.looks(lang, srt)) return;
        Result p = new Result();
        p.lang = lang; p.partial = true; p.srt = srt; p.engineId = engineId; p.modelVersion = ver; p.source = base.source; p.hashMatch = base.hashMatch; p.forced = base.forced; p.manual = manual;
        p.translated = done; p.total = total;
        if (!shown) { shown = true; base.firstMs = SystemClock.elapsedRealtime() - t0; step("primeiras " + done + " falas prontas em " + String.format(Locale.ROOT, "%.1f", base.firstMs / 1000.0) + " s; o resto vai chegando"); }
        h.deliver(p);
    }

    private static void touch(File dir, String key) { try { new File(dir, key + ".srt").setLastModified(System.currentTimeMillis()); } catch (Throwable ignored) {} }

    private void deliver(Result r) {
        if (gone()) return;
        step("pronta: " + r.translated + " falas, " + r.translateMs / 1000 + " s" + (r.cached ? " (cache)" : "; parou " + holds + " vez(es) para o filme encher"));
        StringBuilder tb = new StringBuilder((r.firstMs > 0 ? String.format(Locale.ROOT, "primeiras_falas_s=%.1f\n", r.firstMs / 1000.0) : "") + "passos:\n");
        synchronized (trace) { for (String t : trace) tb.append("  ").append(t).append('\n'); }
        r.trace = tb.toString();
        delivered = true;
        r.lang = lang;
        r.manual = manual;
        manual = false;
        h.deliver(r);
    }

    private static void fill(Result r, Bundle res) {
        if (res == null) return;
        r.loadMs = res.getLong("loadMs"); r.translateMs = res.getLong("translateMs"); r.peakKb = res.getLong("peakKb");
        r.translated = res.getInt("translated"); r.total = res.getInt("total"); r.skipped = res.getInt("skipped");
    }

    /** liga ao processo da tradução, pede e espera (até 30 min), entregando as partes; null se não houve resposta. Largar a ligação (cancelar, sair do vídeo) mata o processo. */
    private interface Part { void on(int done, int total); }
    private volatile int holds = 0;
    private Bundle runService(final Bundle req, final Part onPart, final java.util.function.BooleanSupplier stop) {
        final AtomicReference<int[]> news = new AtomicReference<>();
        final AtomicReference<Messenger> svc = new AtomicReference<>();
        final CountDownLatch done = new CountDownLatch(1);
        final AtomicReference<Bundle> res = new AtomicReference<>();
        final Messenger reply = new Messenger(new Handler(Looper.getMainLooper()) {
            @Override public void handleMessage(Message m) {
                if (m.what == TradutorService.MSG_PROGRESS) news.set(new int[]{m.getData().getInt("done"), m.getData().getInt("total")});
                if (m.what == TradutorService.MSG_DONE) { res.set(m.getData()); done.countDown(); }
            }
        });
        ServiceConnection c = new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName n, IBinder b) {
                try {
                    Message m = Message.obtain(null, TradutorService.MSG_RUN);
                    m.setData(req);
                    m.replyTo = reply;
                    Messenger to = new Messenger(b);
                    to.send(m);
                    svc.set(to);
                } catch (Throwable t) { Bundle e = new Bundle(); e.putBoolean("ok", false); e.putString("err", "ligação: " + t); res.set(e); done.countDown(); }
            }
            @Override public void onServiceDisconnected(ComponentName n) {
                if (done.getCount() > 0) { Bundle e = new Bundle(); e.putBoolean("ok", false); e.putString("err", "o processo do tradutor parou de repente (memória ou erro nativo)"); res.compareAndSet(null, e); done.countDown(); }
            }
        };
        conn = c;
        try {
            if (!h.ctx().bindService(new Intent(h.ctx(), TradutorService.class), c, Context.BIND_AUTO_CREATE)) return null;
            boolean held = false;
            int[] last = null;   // a última parte é repetida enquanto não servir (o leitor ainda não conhecia as faixas)
            for (int i = 0; i < 9000 && !stop.getAsBoolean(); i++) {
                boolean busy = h.videoBusy();
                Messenger to = svc.get();
                if (to != null && busy != held) {
                    held = busy;
                    if (busy) holds++;
                    try { to.send(Message.obtain(null, TradutorService.MSG_HOLD, busy ? 1 : 0, 0)); } catch (Throwable ignored) {}
                }
                if (done.await(200, TimeUnit.MILLISECONDS)) break;
                int[] n = news.getAndSet(null);
                if (n != null) last = n;
                if (last != null && (n != null || !shown)) onPart.on(last[0], last[1]);
            }
        } catch (InterruptedException ignored) {
        } finally {
            ServiceConnection cc = conn;
            conn = null;
            if (cc != null) { try { h.ctx().unbindService(cc); } catch (Throwable ignored) {} }
        }
        return res.get();
    }

    static void trim(File dir) {
        File[] fs = dir.listFiles((d, n) -> n.endsWith(".srt") && !n.startsWith("in-") && !n.startsWith("out-"));
        if (fs == null) return;
        java.util.Arrays.sort(fs, (x, y) -> Long.compare(y.lastModified(), x.lastModified()));
        for (int i = MAX_CACHE_FILES; i < fs.length; i++) fs[i].delete();
    }

    /** linhas do relatório ANALISE: o que se traduziu, com quê, quanto demorou e a RAM de pico (só números e rótulos; nunca títulos nem endereços) */
    static String reportBody(Result r, String problem, long t0) {
        long total = r.totalMs > 0 ? r.totalMs : SystemClock.elapsedRealtime() - t0;
        return String.format(Locale.ROOT, "tradutor=Bergamot en-%s (Firefox) nativo arm64 modelo=%s\nfonte_en=%s hash_ficheiro=%s cache=%s\nfalas=%d traduzidas=%d musica=%d\ntempo_total_s=%.1f tempo_traduzir_s=%.1f carregar_modelo_s=%.1f ler_inglesa_s=%.1f descarregar_modelo_s=%.1f\nram_pico_mb=%d\n%s",
                r.lang, r.modelVersion.isEmpty() ? "?" : r.modelVersion, r.source == null ? "nenhuma" : r.source.label, r.hashMatch, r.cached, r.total, r.translated, r.skipped,
                total / 1000.0, r.translateMs / 1000.0, r.loadMs / 1000.0, r.extractMs / 1000.0, r.modelMs / 1000.0, r.peakKb / 1024, problem == null ? "" : "problema=" + problem + "\n") + (r.trace == null ? "" : r.trace);
    }
}
