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
 * Fonte da inglesa, por ordem: (1) a EMBUTIDA no próprio ficheiro (MKV, lida pelo índice sem baixar o filme: os tempos são os do ficheiro que está a tocar);
 * (2) a do addon que casa com o hash do ficheiro; (3) uma do addon sem hash que outra do addon confirma pelos tempos (consenso). Cache por título + ficheiro + legenda
 * inglesa + modelo: cada título traduz-se uma só vez. Quando a PT que havia foi recusada pelo motor de sincronização em TODAS as candidatas (outra versão do filme),
 * a tradução também é último recurso válido, mas só com (1) ou (2), que provam a versão.
 */
final class TradutorFlow {
    static final String EXTRA = "gfTraducao";
    static final long MAX_AGE_MS = 90L * 86_400_000L;
    static final int MAX_CACHE_FILES = 60, MIN_CUES = TradutorRegras.MIN_CUES;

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
        boolean embeddedPtFull();
        String titleId();
        String fileId();
        String videoUrl();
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
        /** o pedido da pessoa (botão "Traduzir do inglês") acabou sem legenda: motivo em palavras simples */
        void manualFailed(String why);
    }

    static final class Result {
        String srt, engineId = "", modelVersion = "";
        SubTranslate.Source source;
        boolean hashMatch, cached, forced, manual;
        long extractMs, modelMs, loadMs, translateMs, totalMs, peakKb;
        int translated, total, skipped;
        String enName = "", trace = "";
    }

    private final Host h;
    private final List<SubtitleSync.Found> en;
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
        h.report(bodyOf(r == null ? new Result() : r, problem, t0), result);
        // "não é preciso, há PT" só acontece no arranque automático: se a pessoa pediu entretanto, launch volta a correr
        if (manual && !result.equals("nao_precisa")) { manual = false; h.manualFailed(TradutorRegras.plainReason(result)); }
    }

    TradutorFlow(Host host, List<SubtitleSync.Found> english) { this.h = host; this.en = english == null ? new ArrayList<>() : new ArrayList<>(english); }

    // ---------- quando se pode traduzir ----------
    static File modelDir(Context c) { return new File(c.getFilesDir(), "traducao/enpt"); }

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

    /** o motor de sincronização recusou esta candidata PT; se foram TODAS, a tradução da inglesa que prova a versão passa a ser último recurso */
    void ptNotConfirmed(Object cand, int ptCandidates) {
        synchronized (rejected) {
            rejected.add(cand);
            if (ptCandidates > 0 && rejected.size() >= ptCandidates) { h.log("tradução no aparelho: todas as PT foram recusadas pelo sincronizador"); launch(true); }
        }
    }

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
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private boolean gone() { return cancelled || h.dead(); }
    private void nap(long ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { cancelled = true; } }

    private void run(boolean forced) {
        final long t0 = SystemClock.elapsedRealtime();
        step("arrancou" + (forced ? " (forçada: o sincronizador recusou as PT)" : "") + "; inglesas do addon: " + en.size());
        { Result r0 = new Result(); r0.forced = forced; h.report(bodyOf(r0, null, t0), "arrancou"); }
        // as legendas baixadas ainda não estarem ligadas (vídeo por arrancar) não pode travar a tradução: espera-se pouco e segue-se
        for (int i = 0; i < 40 && !h.subsAttached() && !gone() && !manual; i++) nap(500);
        if (gone()) return;
        if (!h.subsAttached()) step("as legendas baixadas ainda não estão ligadas ao leitor; segue mesmo assim");
        if (!forced && !manual) {
            // o addon de IA tem a primeira vez: espera o fim do pedido dele (com paciência) e uma folga para a faixa entrar
            if (h.aiStarted()) { step("o addon de IA tem a primeira vez: a esperar por ele"); for (int i = 0; i < 1200 && h.aiPending() && !gone() && !manual; i++) nap(500); if (!manual) nap(4000); }
            if (gone()) return;
            if (!manual && (h.ptAvailable() || h.embeddedPtFull())) { end("nao_precisa", null, "há legenda PT", t0); return; }
        }
        final Result r = new Result();
        r.forced = forced;
        File cdir = new File(h.ctx().getCacheDir(), "traducao");
        String ver = TradutorModelo.version(modelDir(h.ctx()));
        String engineId = "bergamot-enpt-" + (ver == null ? "?" : ver);
        String title = h.titleId() == null ? "" : h.titleId(), file = h.fileId() == null ? "" : h.fileId();

        // 1) já traduzida antes? (cada título só uma vez)
        if (ver != null) {
            ArrayList<String[]> ids = new ArrayList<>();   // {id da inglesa, fonte}
            ids.add(new String[]{"emb", "embutida"});
            for (SubtitleSync.Found f : en) ids.add(new String[]{(f.hashMatch ? "h:" : "c:") + f.url, f.hashMatch ? "hash" : "consenso"});
            for (String[] id : ids) {
                if (forced && id[1].equals("consenso")) continue;
                String srt = SubTranslate.cacheGet(cdir, SubTranslate.cacheKey(title, file, id[0], engineId), MAX_AGE_MS, System.currentTimeMillis());
                if (srt == null) continue;
                r.srt = srt; r.cached = true; r.engineId = engineId; r.modelVersion = ver;
                r.source = id[1].equals("embutida") ? SubTranslate.Source.EMBEDDED : id[1].equals("hash") ? SubTranslate.Source.HASH : SubTranslate.Source.CONSENSUS;
                r.hashMatch = r.source != SubTranslate.Source.CONSENSUS;
                r.totalMs = SystemClock.elapsedRealtime() - t0;
                step("já estava traduzida (cache, fonte " + r.source.label + ")");
                deliver(r);
                return;
            }
        }

        // 2) escolher a inglesa: embutida > hash > consenso
        String enText = null, enId = null;
        long x0 = SystemClock.elapsedRealtime();
        String why1 = "";
        EmbeddedSubs.Src es = EmbeddedSubs.source(h.videoUrl());
        if (es != null) {
            try {
                // primeiro só o índice do vídeo (poucos pedidos): se a inglesa de um addon bater com ele, usa-se essa, que vem inteira num só pedido
                EmbeddedSubs.Out o = EmbeddedSubs.extractEnglish(es, () -> gone(), SystemClock.uptimeMillis() + 240_000L, m -> h.log("tradução no aparelho: embutida: " + m), idx -> {
                    for (SubtitleSync.Found f : en) {
                        if (gone()) return null;
                        String s = TradutorRegras.fitToIndex(h.fetchText(f.url), idx);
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
        if (enText == null) for (SubtitleSync.Found f : en) {
            if (!f.hashMatch) continue;
            String t = h.fetchText(f.url);
            if (t != null && TradutorRegras.isEnglishSrt(t)) { enText = t; enId = "h:" + f.url; r.source = SubTranslate.Source.HASH; r.hashMatch = true; r.enName = f.origin; break; }
        }
        if (enText == null && !forced) {
            ArrayList<String[]> texts = new ArrayList<>();   // {url, texto}
            ArrayList<long[]> starts = new ArrayList<>();
            for (SubtitleSync.Found f : en) {
                if (f.hashMatch || texts.size() >= 3) continue;
                String t = h.fetchText(f.url);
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
            if (enText == null && manual && !texts.isEmpty()) { enText = texts.get(0)[1]; enId = "c:" + texts.get(0)[0]; r.source = SubTranslate.Source.CONSENSUS; r.hashMatch = false; r.enName = texts.get(0)[2]; step("só há uma inglesa, sem confirmação da versão: usa-se porque foi pedida"); }
        }
        r.extractMs = SystemClock.elapsedRealtime() - x0;
        if (enText == null || gone()) { if (!gone()) end("sem_fonte_en", r, "nenhuma legenda inglesa utilizável (embutida: " + why1 + "; hash/consenso: " + en.size() + " do addon)", t0); return; }

        // 3) o modelo (36 MB, só da primeira vez)
        File md = modelDir(h.ctx());
        long m0 = SystemClock.elapsedRealtime();
        final boolean fake = h.testFake();
        if (fake && ver == null) { ver = "teste"; engineId = "fake"; }
        if (ver == null) {
            int mb = (int) (TradutorModelo.APPROX_BYTES / 1_000_000L);
            if (h.metered()) {
                step("rede com limite de dados: a perguntar antes de descarregar o modelo (" + mb + " MB)");
                if (!h.askDownload(mb)) { if (!gone()) end("modelo_recusado", r, "a pessoa não quis descarregar " + mb + " MB com limite de dados", t0); return; }
            }
            step("a descarregar o modelo de tradução (" + mb + " MB, só desta vez)");
            h.notice("A descarregar o modelo de tradução (" + mb + " MB), só desta vez", 6000);
            final int[] lastPct = {-1};
            try {
                ver = TradutorModelo.download(md, (done, total) -> {
                    int pct = total > 0 ? (int) (done * 100 / total) : 0;
                    if (pct / 20 != lastPct[0] / 20 || lastPct[0] < 0) { lastPct[0] = pct; h.notice("A descarregar o modelo de tradução: " + pct + " %", 2500); }
                }, () -> gone());
            }
            catch (Throwable t) { step("o modelo não descarregou (" + t.getMessage() + ")"); if (!gone()) end("falhou", r, "modelo: " + t.getMessage(), t0); return; }
            step("modelo " + ver + " descarregado em " + (SystemClock.elapsedRealtime() - m0) + " ms");
            engineId = "bergamot-enpt-" + ver;
        }
        r.modelMs = SystemClock.elapsedRealtime() - m0;
        r.modelVersion = ver; r.engineId = engineId;
        if (gone()) return;
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        try { ((ActivityManager) h.ctx().getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(mi); if (!fake && mi.availMem < 500L << 20) { end("adiada", r, "pouca RAM livre agora (" + (mi.availMem >> 20) + " MB); fica para a próxima", t0); return; } } catch (Throwable ignored) {}

        // 4) traduzir no processo à parte
        cdir.mkdirs();
        File in = new File(cdir, "in-" + android.os.Process.myPid() + ".srt"), out = new File(cdir, "out-" + android.os.Process.myPid() + ".srt");
        try {
            Files.write(in.toPath(), enText.getBytes(StandardCharsets.UTF_8));
            out.delete();
            step("a traduzir em segundo plano (fonte " + r.source.label + ", modelo " + ver + ")");
            Bundle b = new Bundle();
            b.putString("in", in.getPath()); b.putString("out", out.getPath()); b.putString("cfg", new File(md, TradutorModelo.CONFIG).getPath()); b.putString("model", "enpt-" + ver); if (fake) b.putBoolean("fake", true);
            Bundle res = runService(b);
            if (gone()) return;
            if (res == null || !res.getBoolean("ok") || !out.isFile()) {
                String err = res == null ? "sem resposta" : res.getString("err", "?");
                fill(r, res);
                end("falhou", r, err, t0);
                return;
            }
            fill(r, res);
            String srt = new String(Files.readAllBytes(out.toPath()), StandardCharsets.UTF_8);
            String bad = TradutorRegras.validate(enText, srt);
            if (bad != null) { end("descartada", r, bad, t0); return; }
            r.srt = srt;
            SubTranslate.cachePut(cdir, SubTranslate.cacheKey(title, file, enId, engineId), srt, true);
            trim(cdir);
            r.totalMs = SystemClock.elapsedRealtime() - t0;
            deliver(r);
        } catch (Throwable t) {
            end("erro", r, t.toString(), t0);
        } finally { in.delete(); out.delete(); new File(out.getPath() + ".tmp").delete(); }
    }

    private void deliver(Result r) {
        if (gone()) return;
        step("pronta: " + r.translated + " falas, " + r.translateMs / 1000 + " s" + (r.cached ? " (cache)" : ""));
        StringBuilder tb = new StringBuilder("passos:\n");
        synchronized (trace) { for (String t : trace) tb.append("  ").append(t).append('\n'); }
        r.trace = tb.toString();
        delivered = true;
        r.manual = manual;
        manual = false;
        h.deliver(r);
    }

    private static void fill(Result r, Bundle res) {
        if (res == null) return;
        r.loadMs = res.getLong("loadMs"); r.translateMs = res.getLong("translateMs"); r.peakKb = res.getLong("peakKb");
        r.translated = res.getInt("translated"); r.total = res.getInt("total"); r.skipped = res.getInt("skipped");
    }

    /** liga ao processo da tradução, pede e espera (até 12 min); null se não houve resposta. Largar a ligação (cancelar, sair do vídeo) mata o processo. */
    private Bundle runService(final Bundle req) {
        final CountDownLatch done = new CountDownLatch(1);
        final AtomicReference<Bundle> res = new AtomicReference<>();
        final Messenger reply = new Messenger(new Handler(Looper.getMainLooper()) {
            @Override public void handleMessage(Message m) {
                if (m.what == TradutorService.MSG_DONE) { res.set(m.getData()); done.countDown(); }
            }
        });
        ServiceConnection c = new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName n, IBinder b) {
                try {
                    Message m = Message.obtain(null, TradutorService.MSG_RUN);
                    m.setData(req);
                    m.replyTo = reply;
                    new Messenger(b).send(m);
                } catch (Throwable t) { Bundle e = new Bundle(); e.putBoolean("ok", false); e.putString("err", "ligação: " + t); res.set(e); done.countDown(); }
            }
            @Override public void onServiceDisconnected(ComponentName n) {
                if (done.getCount() > 0) { Bundle e = new Bundle(); e.putBoolean("ok", false); e.putString("err", "o processo do tradutor parou de repente (memória ou erro nativo)"); res.compareAndSet(null, e); done.countDown(); }
            }
        };
        conn = c;
        try {
            if (!h.ctx().bindService(new Intent(h.ctx(), TradutorService.class), c, Context.BIND_AUTO_CREATE)) return null;
            for (int i = 0; i < 1440 && !gone(); i++) if (done.await(500, TimeUnit.MILLISECONDS)) break;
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
        return String.format(Locale.ROOT, "tradutor=Bergamot en-pt (Firefox) nativo arm64 modelo=%s\nfonte_en=%s hash_ficheiro=%s cache=%s\nfalas=%d traduzidas=%d musica=%d\ntempo_total_s=%.1f tempo_traduzir_s=%.1f carregar_modelo_s=%.1f ler_inglesa_s=%.1f descarregar_modelo_s=%.1f\nram_pico_mb=%d\n%s",
                r.modelVersion.isEmpty() ? "?" : r.modelVersion, r.source == null ? "nenhuma" : r.source.label, r.hashMatch, r.cached, r.total, r.translated, r.skipped,
                total / 1000.0, r.translateMs / 1000.0, r.loadMs / 1000.0, r.extractMs / 1000.0, r.modelMs / 1000.0, r.peakKb / 1024, problem == null ? "" : "problema=" + problem + "\n") + (r.trace == null ? "" : r.trace);
    }
}
