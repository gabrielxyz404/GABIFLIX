package io.github.gabrielxyz404.gabiflix;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;


import java.util.ArrayList;
import java.util.Locale;

/** Player embutido com o VLC (libVLC): toca praticamente qualquer formato (MKV, HEVC, DTS, AC3...). */
public class PlayerActivity extends Activity {
    /** o player está à vista (o teste de legendas na TV pausa enquanto o utilizador vê algo) */
    static volatile boolean visible;

    static final String EXTRA_URL = "url";
    /** legendas em português vindas dos addons (links .srt/.vtt) */
    static final String EXTRA_SUBS = "subs";
    /** tipo (movie/series) e código do título, para buscar legendas sozinho se o site não mandar nenhuma */
    static final String EXTRA_TYPE = "type";
    static final String EXTRA_ID = "id";
    /** título mostrado no topo dos controles (se faltar, sai do nome do arquivo) */
    static final String EXTRA_TITLE = "title";
    private String titleText;
    /** onde começar (ms), vindo do Continuar a ver */
    static final String EXTRA_START = "start";
    /** última sessão (tempo/duração), lida pelo app ao voltar para devolver o progresso à biblioteca */
    static final String LAST_PREFS = "gf-last-session";
    private long startMs = 0;
    private String[] subs = new String[0];
    private String metaType, metaId;
    private boolean playing = false;
    private int addedSubs = 0;
    private static final java.util.regex.Pattern PT = java.util.regex.Pattern.compile("portug|brazil|brasil|\\bpt\\b|\\bpor\\b|\\bpob\\b|pt-br|pt_br", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final int HIDE_DELAY_MS = 3500;
    /** ajuste manual da legenda ATIVA (ms; positivo = a legenda aparece mais tarde), lembrado por vídeo + fonte + legenda */
    private int subDelayMs = 0;
    private static final int MAX_DELAY_MS = 600000;
    /** identificação da fonte (hash do OpenSubtitles ou nome do arquivo), preenchida pela thread de legendas */
    private volatile String srcHash, srcName;
    /** última combinação vídeo+fonte+legenda para a qual o atraso foi carregado; "\0" = ainda nenhuma */
    private String lastSyncKey = "\0", announcedKey = "";
    private TextView noticeLabel;
    private final Runnable hideNotice = () -> { if (noticeLabel != null) noticeLabel.setVisibility(View.GONE); };

    /** o player aberto agora (para o pedido de memória do sistema, que chega pelo App) */
    private static volatile java.lang.ref.WeakReference<PlayerActivity> current;
    private MemTelemetry memTel;

    /** o sistema está apertado de memória (RUNNING_LOW / RUNNING_CRITICAL) com o filme aberto: solta o que o player pode soltar sem mexer na reprodução */
    static void onMemoryPressure(int level) {
        memPressureAt = SystemClock.elapsedRealtime();
        java.lang.ref.WeakReference<PlayerActivity> r = current;
        final PlayerActivity a = r == null ? null : r.get();
        if (a == null || a.player == null || a.isFinishing()) return;
        a.ui.post(() -> {
            if (a.bufferPlan != null) a.glog("buffer: o sistema pediu memória (nível " + level + "): o teto fica nos " + a.bufferPlan.mb + " MB e a próxima abertura usa 40 MB (o Exo não muda o teto a meio do filme)");
            a.trimCaches(level);
        });
    }

    private void trimCaches(int level) {
        try {
            // a linha de memória (Debug.getPss lê o smaps inteiro) é medida na thread que já existe para a coleta, não na da tela
            synchronized (barRowSamples) { barRowSamples.clear(); barColSamples.clear(); }   // amostras de barras pretas (bitmaps pequenos já foram soltos; aqui as listas)
            io.github.gabrielxyz404.gabiflix.tv.TvCaches.release(this);                      // JSON do catálogo e bitmaps dos pôsteres que a navegação deixou
            Thread gc = new Thread(() -> {
                glog("memória: o sistema pediu memória (nível " + level + "); soltando caches. " + CrashReporter.memLine());
                Runtime.getRuntime().gc(); System.runFinalization();
            }, "gf-trim-gc");
            gc.setPriority(Thread.MIN_PRIORITY);
            gc.start();
        } catch (Throwable t) { glog("memória: não soltou os caches: " + t); }
    }

    /**
     * Qual decodificador o libVLC está usando. O libVLC 3.6 não diz isso pela API Java, mas quando decodifica por MediaCodec (hardware) o processo ganha as threads
     * do MediaCodec NDK ("CodecLooper", "NDK MediaCodec_"); na decodificação por software (ffmpeg dentro do libVLC, o que acontece no emulador sem codec de hardware aceito)
     * essas threads não existem. Medido no emulador: celular API 30 (MediaCodec) tem "CodecLooper"; TV API 30 (ffmpeg) não tem. Lê só /proc/self/task, sem tocar no player.
     */
    private String decoderKind() {
        try { String di = player == null ? null : player.decoderInfo(); if (di != null) return di; } catch (Throwable ignored) {}
        int n = 0;
        try {
            java.io.File[] ts = new java.io.File("/proc/self/task").listFiles();
            if (ts != null) for (java.io.File t : ts) {
                try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(new java.io.File(t, "comm")))) {
                    String c = r.readLine();
                    if (c != null && (c.startsWith("CodecLooper") || c.startsWith("NDK MediaCodec") || c.startsWith("MediaCodec_loop"))) n++;
                } catch (Throwable ignored) {}
            }
        } catch (Throwable t) { return "?"; }
        return n > 0 ? "hardware (MediaCodec, " + n + " threads)" : "software (ffmpeg no libVLC)";
    }

    private Engine player;   // o motor: VlcEngine (libVLC) ou ExoEngine (Media3); ver pickMotor
    private FrameLayout videoLayout;
    private String url;
    /** filme transferido (extra gfOffline, ou um file://…): nenhum pedido à rede; as legendas são as de gfSubsLocais, JSON [{path, lang, name}] */
    static final String EXTRA_OFFLINE = "gfOffline", EXTRA_LOCAL_SUBS = "gfSubsLocais";
    private boolean offline;
    boolean offline() { return offline; }

    private View controls;
    private boolean controlsShown = false;
    /** carregando o início do vídeo: só a seta, o título e o círculo vermelho aparecem; os botões só depois do primeiro quadro */
    private boolean loading = true;
    private volatile boolean buffering = false;   // lido também pela thread do tradutor
    private View midBox;
    private PlayerUi.Btn playButton;
    private TextView timeLabel, lengthLabel, messageLabel, titleLabel, loadingLabel;
    private PlayerUi.Timeline seek;
    private PlayerUi.Spinner spinner;
    private PlayerUi.TapFx tapFx;
    private boolean userSeeking = false;
    private boolean resumeDone = false;
    private boolean ended = false;
    private long lastSaved = 0;
    private int scaleIndex = 0;
    // 0 = Normal (imagem inteira, com barras pretas se precisar), 1 = Preencher (zoom sem distorcer: corta o excesso até cobrir a tela).
    // O VLC fica sempre em SURFACE_BEST_FIT e sem proporção forçada (nunca estica). O zoom de Preencher é feito na vista do vídeo
    // (TextureView na TV, SurfaceView no celular). A legenda vem desenhada dentro da imagem, perto da borda de baixo; por isso o
    // zoom fica ancorado embaixo (a borda de baixo da imagem = a borda de baixo da tela) e o corte vertical sai todo por cima.
    // O libVLC 3.6 não tem API de recorte (crop) nem SURFACE_FILL/FIT_SCREEN que mantenham a legenda dentro da tela.
    private static final String[] SCALE_NAMES = {"Normal", "Preencher"};
    private int lastScaleW = -1, lastScaleH = -1;
    private boolean vlcFitSet = false;

    /** troca o modo de tela (0 Normal, 1 Preencher) e aplica de uma vez só */
    private void setScaleMode(int mode) {
        scaleIndex = mode % SCALE_NAMES.length;
        if (scaleIndex != 1) endFillPending(false);
        else { fillGaveUp = false; }
        glog("tela: modo " + SCALE_NAMES[scaleIndex] + (scaleIndex == 1 ? (barsReady ? " (barras já medidas)" : " (mede as barras antes de aplicar)") : ""));
        applyScale();
        if (scaleBtn != null) scaleBtn.setLabel("Ecrã: " + SCALE_NAMES[scaleIndex]);
    }
    /** Preencher: no máximo quantas vezes a largura da tela pode ter a imagem ampliada (filmes ultra-largos, como 2,76:1 em 16:9, ficariam com cortes demais nas laterais) */
    private static final float COVER_MAX_WIDTH = 1.45f;
    /**
     * Preencher: zoom máximo (igual em X e em Y, nunca estica). Escolhido pelo usuário: 1,10x (corta no máximo 4,5% de cada lado).
     * Um 1,85:1 num quadro 16:9 (pede 1,04x) fica sem barras; um 2,39:1 (pede 1,34x) fica com as barras bem mais finas do que com 1,05x.
     * UMA constante por plataforma, fácil de mudar (celular e TV aqui; o Mac tem a sua, zoomMax em PlayerWindow.swift).
     */
    private static final float ZOOM_MAX_TV = 1.10f, ZOOM_MAX_PHONE = 1.10f;

    // ---------- cadência do ecrã (só na TV, ligada por omissão) ----------
    // Um filme de 24 quadros num ecrã a 60 Hz treme nas panorâmicas (3:2). Assim que o libVLC diz os quadros/s da faixa (evento ESAdded, antes do primeiro
    // quadro), escolhe-se o modo do ecrã (DisplayRate, testado na JVM) e pede-se à TV com preferredDisplayModeId (Fire OS 7 e 8). Enquanto a TV troca, uma
    // cobertura preta fica por cima do vídeo, por baixo do "A carregar…", e o filme espera em pausa (a Amazon manda esperar pela troca antes de tocar). Se os
    // quadros/s só se souberem depois do primeiro quadro, é o mesmo: cobertura, pausa, troca, retoma. Não troca se o modo atual já serve (episódio seguinte com
    // a mesma cadência) nem se a TV não tem modo melhor com a mesma resolução. Se a troca falha ou passam 3 s, o filme continua no modo atual e o pedido é largado.
    // Ao sair, a cobertura escurece o ecrã e só depois o modo volta ao normal. O interruptor "Ajustar a TV ao filme" está nas Definições do leitor (site).
    // Surface.setFrameRate (Android 11+) só ajuda com SurfaceView; na TV o vídeo vai por TextureView (ver onCreate).
    private static final String RATE_PREFS = "gf-player", RATE_KEY = "matchRate", RATE_VER_KEY = "matchRateVer";
    private static final int RATE_VER = 2;   // versão 2: ligado por omissão; quem tinha o valor antigo (desligado) passa a ligado uma vez
    private static final long RATE_WAIT_MS = 3000, RATE_SETTLE_MS = 500, EXIT_WAIT_MS = 1500;
    private boolean rateEnding = false;
    private boolean rateTried = false, rateHold = false, rateApplied = false, rateResumeAfter = false, rateFrozen = false, exitFading = false;
    private int rateTries = 0, rateBaseId = 0;
    private float videoFps = 0f;
    private long rateT0 = 0;
    private View rateCover;
    private android.hardware.display.DisplayManager.DisplayListener rateListener;
    private DisplayRate.Mode rateWanted;
    // de um episódio para o seguinte (o player abre-se de novo): o modo pedido não se larga, para o ecrã não voltar atrás e trocar outra vez
    private static int keepModeId = 0, keepBaseId = 0;
    private static long keepAt = 0;

    /** o interruptor: ligado por omissão; a primeira leitura com a versão antiga guardada põe-no ligado (uma vez) */
    public static boolean readMatchRate(android.content.Context c) {
        try {
            android.content.SharedPreferences sp = c.getSharedPreferences(RATE_PREFS, MODE_PRIVATE);
            if (sp.getInt(RATE_VER_KEY, 0) < RATE_VER) {
                android.util.Log.i("GabiFlixPlayer", "cadência: valor guardado da versão antiga (" + (sp.getBoolean(RATE_KEY, false) ? "ligado" : "desligado") + ") passa a ligado, uma vez");
                sp.edit().putBoolean(RATE_KEY, true).putInt(RATE_VER_KEY, RATE_VER).apply();
                return true;
            }
            return sp.getBoolean(RATE_KEY, true);
        } catch (Throwable t) { return true; }
    }

    /** chamado pela ponte do site (Definições > Leitor) */
    public static void storeMatchRate(android.content.Context c, boolean on) {
        try { c.getSharedPreferences(RATE_PREFS, MODE_PRIVATE).edit().putBoolean(RATE_KEY, on).putInt(RATE_VER_KEY, RATE_VER).apply(); } catch (Throwable ignored) {}
        android.util.Log.i("GabiFlixPlayer", "cadência: interruptor " + (on ? "ligado" : "desligado"));
    }

    /** extras de teste (gf*): só valem em builds de teste (GF_BENCH, ligado pelos workflows); no APK público são sempre null */
    private String gx(String key) { return BuildConfig.GF_BENCH ? getIntent().getStringExtra(key) : null; }

    private boolean matchRateOn() {
        if (!tv) return false;
        return readMatchRate(this);
    }

    private static DisplayRate.Mode rateMode(android.view.Display.Mode m) {
        return m == null ? null : new DisplayRate.Mode(m.getModeId(), m.getPhysicalWidth(), m.getPhysicalHeight(), m.getRefreshRate());
    }

    private DisplayRate.Mode currentDisplayMode() {
        try {
            return rateMode(getWindowManager().getDefaultDisplay().getMode());
        } catch (Throwable t) { return null; }
    }

    private ArrayList<DisplayRate.Mode> displayModes() {
        ArrayList<DisplayRate.Mode> all = new ArrayList<>();
        android.view.Display.Mode[] sup = getWindowManager().getDefaultDisplay().getSupportedModes();
        if (sup != null) for (android.view.Display.Mode m : sup) all.add(rateMode(m));
        return all;
    }

    /** a cobertura preta por cima do vídeo e por baixo do "A carregar…" */
    private void showRateCover(int ms) {
        if (rateCover == null) return;
        rateCover.animate().cancel();
        rateCover.setVisibility(View.VISIBLE);
        if (ms <= 0) rateCover.setAlpha(1f); else rateCover.animate().alpha(1f).setDuration(ms).start();
    }

    private void hideRateCover(int ms) {
        if (rateCover == null) return;
        rateCover.animate().cancel();
        rateCover.animate().alpha(0f).setDuration(ms).withEndAction(() -> { if (rateCover != null && rateCover.getAlpha() == 0f) rateCover.setVisibility(View.GONE); }).start();
    }

    /** why: "faixa" (o libVLC achou a faixa, antes do 1.º quadro), "play" (já a tocar) ou "quadro" (1.º quadro já saiu) */
    private void maybeMatchRate(String why) {
        if (rateTried || rateHold || player == null || destroyed || !tv || !matchRateOn()) return;
        try {
            Engine.VideoInfo vt = player.getCurrentVideoTrack();
            float fps = vt == null ? 0f : DisplayRate.fps(vt.frameRateNum, vt.frameRateDen);
            if (fps <= 0f) {
                if (!"quadro".equals(why)) return;   // ainda cedo: o próximo evento tenta de novo
                if (++rateTries < 4) { ui.postDelayed(() -> maybeMatchRate("quadro"), 1000); return; }   // a faixa ainda não diz a cadência
            }
            rateTried = true;
            videoFps = fps;
            DisplayRate.Mode cur = currentDisplayMode();
            ArrayList<DisplayRate.Mode> all = displayModes();
            glog("cadência: filme " + DisplayRate.fpsText(fps) + " quadros/s (" + why + (loading ? ", a carregar" : ", a tocar") + "), ecrã " + DisplayRate.describe(cur) + ", modos " + all);
            // Android 11+: com SurfaceView o sistema também escolhe a cadência por aqui (sem efeito na TextureView)
            View vv = videoLayout == null ? null : findVideoView(videoLayout);
            if (fps > 0f && vv instanceof android.view.SurfaceView && android.os.Build.VERSION.SDK_INT >= 30) {
                try { ((android.view.SurfaceView) vv).getHolder().getSurface().setFrameRate(fps, android.view.Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE); glog("cadência: Surface.setFrameRate pedido"); }
                catch (Throwable t) { glog("cadência: Surface.setFrameRate falhou: " + t); }
            }
            DisplayRate.Mode want = DisplayRate.pick(cur, all, fps);
            if (want == null) { glog("cadência: sem troca (" + (fps <= 0f ? "cadência desconhecida" : DisplayRate.serves(cur, fps) ? "o ecrã já serve" : "a TV não tem modo melhor com a mesma resolução") + ")"); return; }
            startRateSwitch(cur, want);
        } catch (Throwable t) { glog("cadência: erro " + t); endRateSwitch("erro"); }
    }

    private void startRateSwitch(DisplayRate.Mode cur, DisplayRate.Mode want) {
        rateT0 = SystemClock.elapsedRealtime();
        rateHold = true;
        rateWanted = want;
        if (!rateApplied) rateBaseId = cur.id;
        rateResumeAfter = !pausedByUser;
        showRateCover(loading ? 0 : 150);
        spinner.setVisibility(View.VISIBLE);
        loadingLabel.setText(Textos.t("A carregar…"));
        loadingLabel.setVisibility(View.VISIBLE);
        if (player != null && player.isPlaying()) { rateFrozen = true; player.pause(); }   // a Amazon: esperar pela troca antes de tocar; se ainda não toca, pára-se no evento Playing
        final android.view.Display d = getWindowManager().getDefaultDisplay();
        final int displayId = d.getDisplayId();
        android.hardware.display.DisplayManager dm = (android.hardware.display.DisplayManager) getSystemService(DISPLAY_SERVICE);
        if (dm != null) {
            rateListener = new android.hardware.display.DisplayManager.DisplayListener() {
                @Override public void onDisplayAdded(int id) {}
                @Override public void onDisplayRemoved(int id) {}
                @Override public void onDisplayChanged(int id) {
                    DisplayRate.Mode now = currentDisplayMode();
                    if (id == displayId && rateWanted != null && now != null && now.id == rateWanted.id) ui.post(() -> endRateSwitch("troca confirmada"));
                }
            };
            dm.registerDisplayListener(rateListener, ui);
        }
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.preferredDisplayModeId = want.id;
        getWindow().setAttributes(lp);
        rateApplied = true;
        glog("cadência: pedido o modo " + DisplayRate.describe(want) + " (id " + want.id + "), " + (loading ? "escondido atrás do A carregar" : "em pausa") + " até a TV mudar (máx. " + RATE_WAIT_MS + " ms)");
        ui.postDelayed(() -> endRateSwitch("tempo-limite"), RATE_WAIT_MS);
    }

    /** a TV mudou (ou o tempo acabou, ou deu erro): um instante para a imagem assentar, o filme continua e a cobertura sai */
    private void endRateSwitch(String why) {
        if (!rateHold || rateEnding) return;   // rateEnding: já confirmou e está a assentar (o tempo-limite não pode largar um pedido que resultou)
        rateEnding = true;
        stopRateListener();
        final boolean confirmed = "troca confirmada".equals(why);
        glog("cadência: " + why + " em " + (SystemClock.elapsedRealtime() - rateT0) + " ms, ecrã agora " + DisplayRate.describe(currentDisplayMode()));
        if (!confirmed && rateApplied) {   // a troca falhou: larga o pedido, para o ecrã não mudar a meio do filme mais tarde
            rateApplied = false;
            try { WindowManager.LayoutParams lp = getWindow().getAttributes(); lp.preferredDisplayModeId = 0; getWindow().setAttributes(lp); } catch (Throwable ignored) {}
            glog("cadência: pedido largado, o filme fica no modo atual");
        }
        ui.postDelayed(() -> {
            if (!rateHold) return;
            rateHold = false; rateEnding = false;
            boolean resume = rateFrozen && rateResumeAfter;
            rateFrozen = false;
            if (player != null && !destroyed && resume && !pausedByUser && !lifecyclePaused) player.play();
            rateResumeAfter = false;
            glog("cadência: filme a continuar");
            ui.postDelayed(() -> hideRateCover(300), 150);
            if (loading) { ui.postDelayed(this::endLoading, 400); ui.postDelayed(this::endLoading, 1500); }
        }, confirmed ? RATE_SETTLE_MS : 0);
    }

    private void stopRateListener() {
        android.hardware.display.DisplayManager.DisplayListener l = rateListener;
        rateListener = null;
        if (l == null) return;
        try { ((android.hardware.display.DisplayManager) getSystemService(DISPLAY_SERVICE)).unregisterDisplayListener(l); } catch (Throwable ignored) {}
    }

    /** largar o pedido: a TV volta ao modo de antes (a Amazon diz que volta também sozinha quando a atividade acaba) */
    private void dropRateRequest() {
        if (!rateApplied) return;
        rateApplied = false;
        try { WindowManager.LayoutParams lp = getWindow().getAttributes(); lp.preferredDisplayModeId = 0; getWindow().setAttributes(lp); } catch (Throwable ignored) {}
        glog("cadência: pedido largado, a TV volta ao modo normal");
    }

    /** ao fechar o player (onDestroy) */
    private void releaseRateMode() {
        stopRateListener();
        rateHold = false;
        if (handedOff && rateApplied) return;   // episódio seguinte (ver handOff): não se larga nada
        keepModeId = 0;
        if (rateApplied) { rateApplied = false; try { WindowManager.LayoutParams lp = getWindow().getAttributes(); lp.preferredDisplayModeId = 0; getWindow().setAttributes(lp); } catch (Throwable ignored) {} glog("cadência: pedido largado ao fechar"); }
    }

    /** o player seguinte (episódio) pede logo o mesmo modo, antes de qualquer imagem, para o ecrã não voltar atrás nem trocar de novo */
    private void inheritRateMode() {
        if (!tv || keepModeId == 0 || SystemClock.elapsedRealtime() - keepAt > 15000 || !matchRateOn()) { keepModeId = 0; return; }
        try {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.preferredDisplayModeId = keepModeId;
            getWindow().setAttributes(lp);
            rateApplied = true; rateBaseId = keepBaseId; rateWanted = new DisplayRate.Mode(keepModeId, 0, 0, 0f);
            glog("cadência: herdado o modo " + keepModeId + " do episódio anterior");
        } catch (Throwable ignored) {}
        keepModeId = 0;
    }

    /** ao sair: a imagem escurece, o modo volta ao normal escondido e só depois a tela fecha (sem salto à vista na página) */
    private void beginExitFade() {
        exitFading = true;
        glog("cadência: a sair, escurece e volta ao modo normal");
        showRateCover(220);
        try { for (View v : new View[]{controls, spinner, loadingLabel}) if (v != null) v.setVisibility(View.GONE); } catch (Throwable ignored) {}
        final long t0 = SystemClock.elapsedRealtime();
        final Runnable done = new Runnable() { boolean ran = false; @Override public void run() { if (ran) return; ran = true; stopRateListener(); glog("cadência: ecrã " + DisplayRate.describe(currentDisplayMode()) + " em " + (SystemClock.elapsedRealtime() - t0) + " ms, a fechar"); finish(); } };
        ui.postDelayed(() -> {
            dropRateRequest();
            android.hardware.display.DisplayManager dm = (android.hardware.display.DisplayManager) getSystemService(DISPLAY_SERVICE);
            if (dm != null) {
                rateListener = new android.hardware.display.DisplayManager.DisplayListener() {
                    @Override public void onDisplayAdded(int id) {}
                    @Override public void onDisplayRemoved(int id) {}
                    @Override public void onDisplayChanged(int id) { DisplayRate.Mode now = currentDisplayMode(); if (now != null && now.id == rateBaseId) ui.postDelayed(done, 150); }
                };
                dm.registerDisplayListener(rateListener, ui);
            }
            ui.postDelayed(done, EXIT_WAIT_MS);
        }, 240);
    }

    /** o que se vê dos quadros e do ecrã (só nos registos, no comando de estatísticas e no relatório de memória): tamanho real da faixa, da vista e modo do ecrã */
    private String videoInfoLine() {
        StringBuilder b = new StringBuilder();
        try {
            Engine.VideoInfo vt = player == null ? null : player.getCurrentVideoTrack();
            float fps = vt == null ? 0f : DisplayRate.fps(vt.frameRateNum, vt.frameRateDen);
            b.append("faixa=").append(vt == null ? "?" : vt.width + "x" + vt.height).append(" ").append(DisplayRate.fpsText(fps)).append("fps");
            View vv = videoLayout == null ? null : findVideoView(videoLayout);
            b.append(" vista=").append(vv == null ? "?" : vv.getClass().getSimpleName() + " " + vv.getWidth() + "x" + vv.getHeight());
            b.append(" ecra=").append(DisplayRate.describe(currentDisplayMode()));
        } catch (Throwable t) { b.append("erro ").append(t); }
        return b.toString();
    }

    private void applyScale() {
        if (player == null || videoLayout == null) return;
        int w = videoLayout.getWidth(), h = videoLayout.getHeight();
        lastScaleW = w; lastScaleH = h;
        if (w <= 0 || h <= 0) return;
        if (!vlcFitSet) {   // o libVLC já começa assim; mexer de novo a cada troca refazia o layout da vista do vídeo no meio da troca
            vlcFitSet = true;
            try {
                player.resetFit();
            } catch (Throwable t) { glog("escala: " + t); }
        }
        beginFillIfNeeded();
        zoomVideo();
        ui.postDelayed(this::zoomVideo, 300);
        ui.postDelayed(this::zoomVideo, 1000);
        startBarSampling();
    }

    /** a vista do vídeo: a TextureView (TV) ou, no celular, a primeira SurfaceView (a segunda é a das legendas) */
    private View findVideoView(View v) {
        ArrayList<View> found = new ArrayList<>();
        collectVideoViews(v, found);
        for (View c : found) if (c instanceof android.view.TextureView) return c;
        return found.isEmpty() ? null : found.get(0);
    }

    private static void collectVideoViews(View v, ArrayList<View> out) {
        if (v instanceof android.view.TextureView || v instanceof android.view.SurfaceView) out.add(v);
        if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) collectVideoViews(g.getChildAt(i), out); }
    }

    /** proporção real da imagem (largura x SAR / altura) da faixa de vídeo atual; 0 se ainda não se sabe */
    private float videoAspect() {
        try {
            Engine.VideoInfo vt = player == null ? null : player.getCurrentVideoTrack();
            if (vt == null || vt.width <= 0 || vt.height <= 0) return 0f;
            float sar = vt.sarNum > 0 && vt.sarDen > 0 ? (float) vt.sarNum / vt.sarDen : 1f;
            return vt.width * sar / vt.height;
        } catch (Throwable t) { glog("proporção: " + t); return 0f; }
    }

    // ---- barras pretas gravadas dentro do vídeo (filme 2,39:1 dentro de um quadro 16:9, ou 4:3 com laterais pretas) ----
    // Fração do quadro ocupada por cada barra (0 = sem barra). Medidas por amostras do que a vista do vídeo mostra, fora da thread da tela.
    private volatile float barT, barB, barL, barR;
    private final ArrayList<boolean[]> barRowSamples = new ArrayList<>(), barColSamples = new ArrayList<>();
    private android.os.HandlerThread barThread;
    private Handler barHandler;
    private int barTicks = 0;
    private static final int BAR_MIN_SAMPLES = 3, BAR_MAX_SAMPLES = 8, BAR_LUMA = 40;
    /** na TV a legenda é desenhada dentro da imagem, a ~8% da borda de baixo do quadro: o zoom pode cortar no máximo isto da borda de baixo */
    private static final float SUB_CUT = 0.055f;
    /**
     * Só na TV, só com legenda EMBUTIDA no arquivo (o libVLC a desenha dentro do quadro e ela cresce junto com o zoom): o zoom só pode cortar isto de cada
     * lado (0,019 = limite de ~1,04x). Com o limite geral de 1,10x a linha mais larga que o libVLC monta (~91% do quadro) ficava cortada na lateral
     * (medido no emulador de TV: 99,4% da tela, encostando na borda), então este caso fica com o limite menor. Legenda baixada (desenhada pelo app) e o
     * celular usam ZOOM_MAX_TV/ZOOM_MAX_PHONE (1,10x).
     */
    private static final float SUB_SAFE_X = 0.019f;
    private final Runnable barTickRun = this::barTick;
    private PlayerUi.Btn scaleBtn;

    // Troca para Preencher sem passo intermediário: enquanto as barras gravadas no vídeo ainda não foram medidas, a imagem fica como
    // está (Normal) e uma rajada rápida de amostras mede as barras; só então o zoom final é aplicado, de uma vez. Se não der para medir
    // (cena escura, vídeo sem quadro) em FILL_WAIT_MS, aplica mesmo assim, como antes, e a medida normal refina depois.
    private volatile boolean barsReady = false, fillPending = false;
    private int diagSamples = 0;
    private boolean fillGaveUp = false;
    private static final long FILL_WAIT_MS = 2500, FILL_BURST_MS = 110;
    private final Runnable fillBurstRun = new Runnable() {
        @Override public void run() {
            if (!fillPending || scaleIndex != 1 || player == null || isFinishing()) return;
            sampleBarsNow();
            ui.postDelayed(this, FILL_BURST_MS);
        }
    };
    private final Runnable fillTimeoutRun = () -> { if (fillPending) { glog("zoom Preencher: não deu para medir as barras a tempo; aplica sem elas"); fillGaveUp = true; endFillPending(true); } };

    private void beginFillIfNeeded() {
        if (scaleIndex != 1 || barsReady || fillPending || fillGaveUp) return;
        fillPending = true;
        ui.removeCallbacks(fillBurstRun); ui.removeCallbacks(fillTimeoutRun);
        ui.post(fillBurstRun);
        ui.postDelayed(fillTimeoutRun, FILL_WAIT_MS);
    }

    private void endFillPending(boolean applyNow) {
        fillPending = false;
        ui.removeCallbacks(fillBurstRun); ui.removeCallbacks(fillTimeoutRun);
        if (applyNow) zoomVideo();
    }

    private void startBarSampling() {
        ui.removeCallbacks(barTickRun);
        if (scaleIndex == 1) ui.postDelayed(barTickRun, 1500);
    }

    private void barTick() {
        if (scaleIndex != 1 || player == null || isFinishing()) return;
        barTicks++;
        ui.postDelayed(barTickRun, barTicks < 10 ? 2000 : 20000);
        try {
            if (!player.isPlaying() || controlsShown) return;  // com os controles na tela a legenda sobe para o meio da imagem e sujaria a medida
            sampleBarsNow();
        } catch (Throwable t) { glog("barras: " + t); }
    }

    /** pede uma amostra do que a vista do vídeo mostra (o resultado chega em analyzeBars, fora da thread da tela) */
    private void sampleBarsNow() {
        try {
            if (player == null) return;
            View v = findVideoView(videoLayout);
            if (v == null || v.getWidth() <= 0 || v.getHeight() <= 0) return;
            final float va = videoAspect();
            final int bw = 192, bh = Math.max(36, Math.round(bw * (float) v.getHeight() / v.getWidth()));
            if (barHandler == null) { barThread = new android.os.HandlerThread("barras"); barThread.start(); barHandler = new Handler(barThread.getLooper()); }
            if (v instanceof android.view.TextureView) {
                android.view.TextureView tv2 = (android.view.TextureView) v;
                if (!tv2.isAvailable()) return;
                final android.graphics.Bitmap bmp = tv2.getBitmap(bw, bh);
                if (bmp != null) barHandler.post(() -> analyzeBars(bmp, va, true));
            } else if (v instanceof android.view.SurfaceView && android.os.Build.VERSION.SDK_INT >= 24) {
                final android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(bw, bh, android.graphics.Bitmap.Config.ARGB_8888);
                android.view.PixelCopy.request((android.view.SurfaceView) v, bmp, res -> {
                    if (res == android.view.PixelCopy.SUCCESS) analyzeBars(bmp, va, false);
                    else glog("barras: a cópia da imagem falhou (código " + res + ")");
                }, barHandler);
            }
        } catch (Throwable t) { glog("barras: " + t); }
    }

    /** thread de fundo: uma amostra (quais linhas/colunas do quadro têm algo que não é preto) e, com amostras suficientes, o resultado */
    private void analyzeBars(android.graphics.Bitmap bmp, float va, boolean inTexture) {
        try {
            int w = bmp.getWidth(), h = bmp.getHeight();
            int[] px = new int[w * h];
            bmp.getPixels(px, 0, w, 0, 0, w, h);
            float fw = w, fh = h;
            if (va > 0) { if ((float) w / h > va) fw = h * va; else fh = w / va; }
            int fW = Math.max(8, Math.round(fw)), fH = Math.max(8, Math.round(fh));
            int fx = (w - fW) / 2, fy = (h - fH) / 2;
            boolean[] rows = new boolean[fH], cols = new boolean[fW];
            int x0 = fx + fW / 5, x1 = fx + fW * 4 / 5, y0 = fy + fH / 5, y1 = fy + fH * 13 / 20, any = 0;  // colunas: só 20%-65% da altura (a legenda fica embaixo)
            for (int y = 0; y < fH; y++) {
                int cnt = 0;
                for (int x = x0; x < x1; x++) if (luma(px[(fy + y) * w + x]) > BAR_LUMA) cnt++;
                rows[y] = cnt * 100 > (x1 - x0) * 2;
                if (rows[y]) any++;
            }
            for (int x = 0; x < fW; x++) {
                int cnt = 0;
                for (int y = y0; y < y1; y++) if (luma(px[y * w + fx + x]) > BAR_LUMA) cnt++;
                cols[x] = cnt * 100 > (y1 - y0) * 2;
            }
            if (diagSamples++ < 60) glog(String.format(Locale.ROOT, "amostra: imagem %dx%d, proporção do vídeo %.3f, quadro %dx%d, linhas com imagem %d, preto em cima %d, embaixo %d", w, h, va, fW, fH, any, lead(rows), trail(rows)));
            // quadro quase todo preto (fade, transição): não conta
            if (any * 100 < fH * 8) return;
            float[] r;
            synchronized (barRowSamples) {
                if (!barRowSamples.isEmpty() && (barRowSamples.get(0).length != fH || barColSamples.get(0).length != fW)) { barRowSamples.clear(); barColSamples.clear(); }
                barRowSamples.add(rows); barColSamples.add(cols);
                while (barRowSamples.size() > BAR_MAX_SAMPLES) { barRowSamples.remove(0); barColSamples.remove(0); }
                if (barRowSamples.size() < BAR_MIN_SAMPLES) return;
                // união das amostras: linha/coluna só é "barra" se foi preta em TODAS (cenas escuras não criam barras falsas)
                boolean[] ur = new boolean[fH], uc = new boolean[fW];
                for (boolean[] a : barRowSamples) for (int i = 0; i < fH; i++) ur[i] |= a[i];
                for (boolean[] a : barColSamples) for (int i = 0; i < fW; i++) uc[i] |= a[i];
                r = new float[]{lead(ur) / (float) fH, trail(ur) / (float) fH, lead(uc) / (float) fW, trail(uc) / (float) fW};
            }
            for (int i = 0; i < 4; i++) if (r[i] < 0.015f) r[i] = 0f;
            // não confiável: sobraria pouco da imagem (ou imagem inteira preta)
            if (1f - r[0] - r[1] < 0.35f || 1f - r[2] - r[3] < 0.35f) r[0] = r[1] = r[2] = r[3] = 0f;
            // barras de cima/baixo vêm sempre em par: sem a de cima não se confia na de baixo (na TV a legenda "suja" a de baixo)
            if (r[0] == 0f && inTexture) r[1] = 0f;
            if (inTexture && r[0] > r[1]) r[1] = r[0];
            barsReady = true;
            boolean changed = Math.abs(r[0] - barT) > 0.004f || Math.abs(r[1] - barB) > 0.004f || Math.abs(r[2] - barL) > 0.004f || Math.abs(r[3] - barR) > 0.004f;
            if (changed) {
                barT = r[0]; barB = r[1]; barL = r[2]; barR = r[3];
                glog(String.format(Locale.ROOT, "barras: cima %.3f baixo %.3f esq %.3f dir %.3f (amostras %d)", r[0], r[1], r[2], r[3], barRowSamples.size()));
            }
            if (fillPending) ui.post(() -> { if (fillPending) endFillPending(true); });   // medida pronta: aplica o zoom final de uma vez
            else if (changed) ui.post(this::zoomVideo);
        } catch (Throwable t) { glog("barras: " + t); }
    }

    private static int luma(int c) { return (((c >> 16) & 255) * 77 + ((c >> 8) & 255) * 150 + (c & 255) * 29) >> 8; }
    private static int lead(boolean[] a) { int n = 0; while (n < a.length && !a[n]) n++; return n == a.length ? 0 : n; }
    private static int trail(boolean[] a) { int n = 0; while (n < a.length && !a[a.length - 1 - n]) n++; return n == a.length ? 0 : n; }

    /**
     * Preencher: amplia a imagem ATIVA (sem as barras pretas gravadas no vídeo) até cobrir a tela; nos outros modos volta a 1.
     * Sem barras gravadas o comportamento é o de sempre (corte por cima, borda de baixo da imagem na borda de baixo da tela).
     * Com barras: a imagem ativa fica centrada; na TV, onde a legenda é desenhada dentro do quadro (dentro da barra de baixo), o zoom
     * deixa visível a faixa da legenda (só corta SUB_CUT do fim do quadro) e o corte de cima é feito só nas barras; no celular a legenda
     * fica numa camada separada, presa à tela, então a imagem ativa pode cobrir a tela inteira.
     */
    private void zoomVideo() {
        try {
            View tex = findVideoView(videoLayout);
            if (tex == null) return;
            if (tex.getTag() == null) {
                tex.setTag("zoom");
                tex.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol || b - t != ob - ot || l != ol || t != ot) ui.post(this::zoomVideo); });
            }
            float f = 1f;
            int tw = tex.getWidth(), th = tex.getHeight(), w = videoLayout.getWidth(), h = videoLayout.getHeight();
            float px = tw / 2f, py = th / 2f;
            if (scaleIndex == 1 && !fillPending && tw > 0 && th > 0 && w > 0 && h > 0) {
                // o quadro do vídeo (proporção real) ajustado dentro da vista (na TV a vista é do tamanho da tela e o VLC desenha o preto em volta)
                float dw = tw, dh = th, va = videoAspect();
                if (va > 0) { if ((float) tw / th > va) dw = th * va; else dh = tw / va; }
                float fx0 = (tw - dw) / 2f, fy0 = (th - dh) / 2f;
                float bT = barT, bB = barB, bL = barL, bR = barR;
                float ax0 = fx0 + dw * bL, ax1 = fx0 + dw * (1f - bR), ay0 = fy0 + dh * bT, ay1 = fy0 + dh * (1f - bB);
                float aw = ax1 - ax0, ah = ay1 - ay0;
                // TV com legenda desenhada pelo app (vista à parte): o zoom não mexe nela, então vale a mesma regra do celular
                boolean subsInside = tex instanceof android.view.TextureView && !appSubs && embSubActive;
                // fim da janela visível (em baixo): sem barra de baixo, o fim da imagem; com ela, na TV, ainda um pedaço da barra para a legenda
                float kb = ay1;
                if (subsInside && bB > 0f) kb = Math.max(ay1, fy0 + dh * (1f - SUB_CUT));
                f = Math.max((float) w / aw, (float) h / ah);
                if (aw * f > COVER_MAX_WIDTH * w) f = COVER_MAX_WIDTH * w / aw;
                f = Math.min(f, tex instanceof android.view.TextureView ? ZOOM_MAX_TV : ZOOM_MAX_PHONE);
                if (subsInside) f = Math.min(f, w / (dw * (1f - 2f * SUB_SAFE_X)));   // TV: legenda nunca cortada nas laterais
                if (kb > ay1 + 0.5f) f = Math.min(f, h / (kb - ay0));
                f = Math.max(1f, f);
                if (f > 1.001f) {
                    float winW = w / f, winH = h / f;
                    float wx0 = (ax0 + ax1) / 2f - winW / 2f;
                    if (winW <= dw) wx0 = Math.max(fx0, Math.min(fx0 + dw - winW, wx0)); else wx0 = fx0 + dw / 2f - winW / 2f;
                    float wy0;
                    if (subsInside && winH >= (kb > ay1 + 0.5f ? kb - ay0 : ah) - 0.5f) {  // TV: janela maior que a imagem ativa: centra (letterbox simétrico)
                        wy0 = (ay0 + ay1) / 2f - winH / 2f;
                        if (kb > ay1 + 0.5f) wy0 = Math.max(wy0, kb - winH);              // sem cortar a faixa da legenda
                    }
                    else if (kb > ay1 + 0.5f) wy0 = kb - winH;                             // TV com barra: janela termina no fim da faixa da legenda
                    else if (!subsInside && (bT > 0f || bB > 0f)) {                       // celular com barras em cima/baixo: imagem ativa centrada
                        wy0 = (ay0 + ay1) / 2f - winH / 2f;
                        if (winH <= dh) wy0 = Math.max(fy0, Math.min(fy0 + dh - winH, wy0));
                    } else if (winH > dh) wy0 = fy0 + dh / 2f - winH / 2f;                // limite de zoom: a imagem não cobre a altura, fica centrada
                    else wy0 = fy0 + dh - winH;                                            // sem barras: borda de baixo do quadro = borda de baixo da tela
                    // a vista pode não começar no canto da tela (celular: vista 2400x1006 centrada numa tela 2400x1080): conta o deslocamento
                    px = (f * wx0 + tex.getLeft()) / (f - 1f);
                    py = (f * wy0 + tex.getTop()) / (f - 1f);
                } else f = 1f;
                glog(String.format(Locale.ROOT, "zoom Preencher: vista %dx%d (%s em %d,%d), tela %dx%d, proporção do vídeo %.3f, barras %.3f/%.3f/%.3f/%.3f, fator %.3f", tw, th, tex.getClass().getSimpleName(), tex.getLeft(), tex.getTop(), w, h, va, bT, bB, bL, bR, f));
            }
            tex.setPivotX(px); tex.setPivotY(py);
            tex.setScaleX(f); tex.setScaleY(f);
        } catch (Throwable t) { glog("escala: " + t); }
    }

    // ---------- legenda desenhada pelo app (TV e celular) ----------
    // Na TV o libVLC (TextureView) desenha a legenda DENTRO da imagem do vídeo: qualquer zoom a amplia junto e a corta nas laterais; e em
    // qualquer tela o libVLC lê o arquivo só para a frente, então depois de mudar o atraso ou pular no filme a legenda some por um tempo.
    // Por isso, para as legendas baixadas (SRT/VTT/ASS), o libVLC recebe um arquivo "em branco" (mesma faixa, mesmo atraso, nada na tela) e as
    // falas são desenhadas aqui, numa vista à parte acima do vídeo. As legendas que vêm DENTRO do arquivo continuam no libVLC.
    private SubtitleOverlay.Text subOverlay;
    private SubtitleSync.Cand ovCand;
    private SubtitleOverlay ovCues;
    private final java.util.Map<SubtitleSync.Cand, SubtitleOverlay> ovCache = java.util.Collections.synchronizedMap(new java.util.IdentityHashMap<>());
    /** a leitura das falas (2-3 mil numa legenda de filme) custa de centenas de ms na Fire TV: roda numa thread à parte, nunca na da tela */
    private java.util.concurrent.ExecutorService ovExec;
    private final java.util.Set<SubtitleSync.Cand> ovParsing = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    /** a legenda ativa está sendo desenhada pelo app (então o zoom do Preencher não precisa guardar folga para a legenda) */
    private volatile boolean appSubs = false, embSubActive = false;
    private int ovTicks = 0;
    private long ovLastGet = Long.MIN_VALUE, ovLastWall = 0, ovLastEst = 0;
    private String ovShown = null;
    private final Runnable ovTickRun = new Runnable() {
        @Override public void run() {
            if (player == null || isFinishing()) return;
            try { overlayTick(); } catch (Throwable t) { glog("legenda do app: " + t); }
            ui.postDelayed(this, 100);
        }
    };

    private void startOverlay(FrameLayout root) {
        int sh = getResources().getDisplayMetrics().heightPixels, sw = getResources().getDisplayMetrics().widthPixels;
        float px = Math.min(sh, sw) * 0.055f;   // igual à legenda do libVLC com sub-text-scale 90 numa tela de 1080 (linhas de ~70 px)
        subOverlay = new SubtitleOverlay.Text(this, px * 0.11f);
        subOverlay.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        subOverlay.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL));   // Roboto, como a legenda do libVLC
        int side = Math.round(Math.max(sw, sh) * 0.03f), bottom = Math.round(Math.min(sh, sw) * 0.045f);
        subOverlay.setPadding(side, 0, side, bottom);
        subOverlay.setVisibility(View.GONE);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        root.addView(subOverlay, lp);
        ui.postDelayed(ovTickRun, 300);
    }

    /** um arquivo de legenda "em branco" para o libVLC (a faixa existe e responde a atraso/seek, mas não desenha nada) */
    private Uri blankSubtitle(int n) {
        try {
            java.io.File dir = new java.io.File(getCacheDir(), "legendas");
            if (!dir.exists()) dir.mkdirs();
            java.io.File f = new java.io.File(dir, "app-" + n + ".srt");
            java.io.FileOutputStream os = new java.io.FileOutputStream(f);
            os.write("1\n00:00:00,000 --> 99:00:00,000\n\u00A0\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            os.close();
            return Uri.fromFile(f);
        } catch (Exception e) { return null; }
    }

    /** só nos testes (am start --es gfOvScript "delay:3000@12000+seek:100@30000"): muda o atraso / pula no filme N ms depois de começar */
    private void ovTestScript() {
        String sc = gx("gfOvScript");
        if (sc == null) return;
        for (String tok : sc.split("\\+")) {
            try {
                String[] a = tok.trim().split("[:@]");
                final String kind = a[0];
                final long val = Long.parseLong(a[1]);
                ui.postDelayed(() -> {
                    if (player == null) return;
                    glog("teste: " + kind + " " + val + " (tempo " + player.getTime() + " ms)");
                    if ("delay".equals(kind)) changeSubDelay((int) val, false, panelValue);
                    else if ("seek".equals(kind)) player.setTime(val * 1000);
                    else if ("tela".equals(kind)) setScaleMode((int) val);   // só nos testes: troca o modo de tela como o botão Tela
                }, Long.parseLong(a[2]));
            } catch (Throwable t) { glog("teste: roteiro inválido " + tok); }
        }
    }

    private void startOvParse(final SubtitleSync.Cand c) {
        synchronized (ovParsing) { if (!ovParsing.add(c)) return; }
        if (ovExec == null) ovExec = java.util.concurrent.Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "gf-legenda"); t.setDaemon(true); t.setPriority(Thread.NORM_PRIORITY - 1); return t; });
        final String text = c.text;
        ovExec.execute(() -> {
            long t0 = SystemClock.uptimeMillis();
            try {
                SubtitleOverlay o = SubtitleOverlay.parse(text);
                ovCache.put(c, o);
                glog("legenda do app: " + o.size() + " falas da faixa ativa (lidas em segundo plano em " + (SystemClock.uptimeMillis() - t0) + " ms)");
            } catch (Throwable t) { glog("legenda do app: não leu as falas: " + t); }
            finally { synchronized (ovParsing) { ovParsing.remove(c); } }
        });
    }

    private void overlayTick() {
        if (subOverlay == null) return;
        if (ovTicks++ % 5 == 0) {
            if (player != null) posSnap = player.getTime();
            if (delayUnsaved && player != null) {
                // o atraso foi posto antes de a legenda ativa ser conhecida: guarda agora (o ajuste manual persiste por fonte+legenda)
                try {
                    String dk = delayKeyFor(player.getSpuTrack(), player.getSpuTracks());
                    if (dk != null) { delayUnsaved = false; lastSyncKey = dk; getSharedPreferences(DELAY_PREFS, MODE_PRIVATE).edit().putInt(dk, subDelayMs).apply(); glog("atraso da legenda guardado depois: " + subDelayMs + " ms (" + dk + ")"); }
                } catch (Throwable ignored) {}
            }
            SubtitleSync.Cand c = null;
            try { c = candForTrack(player.getSpuTrack(), player.getSpuTracks()); } catch (Throwable ignored) {}
            if (c != ovCand) {
                ovCand = c;
                ovCues = null;
                if (ovShown != null) { ovShown = null; subOverlay.setVisibility(View.GONE); glog("legenda do app: a faixa mudou, a fala à vista saiu"); }
            }
            if (ovCues == null && c != null && c.text != null) {
                ovCues = ovCache.get(c);
                if (ovCues == null) startOvParse(c);   // pronta nas próximas leituras (a cada 0,5 s)
            }
            // faixa desenhada pelo app: vale desde já, mesmo que as falas ainda estejam sendo lidas em segundo plano (senão o zoom/atraso oscilariam nesse meio tempo)
            boolean on = c != null && c.text != null && c.uri != null && c.uri.getLastPathSegment() != null && c.uri.getLastPathSegment().startsWith("app-");
            // motor Exo: a legenda embutida de texto também é desenhada pela app (as falas chegam do motor, ver CueLog)
            boolean exoEmb = !on && c == null && player.appDrawsEmbedded();
            if (!on && !exoEmb) ovCues = null;
            boolean drawn = on || exoEmb;
            if (drawn != appSubs) { appSubs = drawn; glog("legenda do app: " + (drawn ? "ligada" + (exoEmb ? " (embutida, falas do motor Exo)" : "") : "desligada (faixa embutida ou nenhuma: o libVLC desenha)")); zoomVideo(); if (!drawn) applySubDelay(); }
            // legenda do libVLC de verdade na tela (faixa embutida ativa): só então o zoom da TV respeita a margem lateral dela; sem legenda nenhuma vale o limite geral
            boolean emb = !drawn && player.getSpuTrack() != -1;
            if (emb != embSubActive) { embSubActive = emb; glog("legenda embutida (libVLC) ativa: " + emb); zoomVideo(); }
        }
        String want = null;
        if (appSubs && ovCand == null) { SubtitleOverlay ec = player.embeddedCues(); if (ec != null) ovCues = ec; }   // falas embutidas do Exo: crescem enquanto o filme toca
        if (ovCues != null) {
            long t = player.getTime(), now = SystemClock.uptimeMillis();
            if (t >= 0) {
                if (t != ovLastGet) { ovLastGet = t; ovLastWall = now; }
                else if (player.isPlaying()) t += Math.min(500, now - ovLastWall);   // o relógio do libVLC anda aos saltos: entre um e outro, estima
                // a estimativa não volta para trás por ruído (< 300 ms): senão a fala some por um instante na borda dela; um salto de verdade (pular para trás) vale na hora
                if (t < ovLastEst && ovLastEst - t < 300) t = ovLastEst;
                ovLastEst = t;
                // atraso positivo = a legenda aparece MAIS TARDE (mesma regra do setSpuDelay e do painel)
                want = ovCues.at(t - subDelayMs, 150);
            } else want = ovShown;
        }
        if (want == null ? ovShown != null : !want.equals(ovShown)) {
            ovShown = want;
            glog("legenda do app: tempo " + player.getTime() + " ms, atraso " + subDelayMs + " ms, est " + ovLastEst + " ms -> " + (want == null ? "(nada)" : "\"" + want.replace('\n', '/') + "\""));
            if (want == null) subOverlay.setVisibility(View.GONE);
            else { subOverlay.setText(want); subOverlay.setVisibility(View.VISIBLE); }
        }
    }

    /** nota breve "Legendas acertadas" (canto superior, sem foco: o D-pad da TV não é afetado): só aparece quando o motor mexeu na legenda, ~2,5 s; nunca há indicador durante a análise */
    private TextView acertarLabel;
    static final long ACERTADAS_MS = 2500;
    private final Runnable hideAcertadas = this::hideAcertadas;
    private void showAcertadas() {
        if (acertarLabel == null || destroyed) return;
        ui.removeCallbacks(hideAcertadas);
        if (acertarLabel.getVisibility() != View.VISIBLE) glog("nota Legendas acertadas: visível");
        acertarLabel.setVisibility(View.VISIBLE);
        ui.postDelayed(hideAcertadas, ACERTADAS_MS);
    }
    private void hideAcertadas() {
        ui.removeCallbacks(hideAcertadas);
        if (acertarLabel != null && acertarLabel.getVisibility() != View.GONE) { acertarLabel.setVisibility(View.GONE); glog("nota Legendas acertadas: escondida"); }
    }
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable hideControls = () -> setControlsVisible(false);

    /** quanto o libVLC enche antes de começar a tocar (ms). Medido no emulador com um servidor limitado: ver tools/otimiza-teste */
    public static final int NET_CACHE_MS = 3000;
    private int netCacheMs = NET_CACHE_MS, prefetchKB = 0;
    /** medição do arranque do player: tempo (ms) desde o início do onCreate até cada passo, no logcat (etiqueta GFPERF) */
    private long perfT0;
    private boolean perfPlaying, perfVout, perfTime, perfPoint;
    private long perfWant = 0;   // o ponto do filme onde se espera começar a andar (retomada); 0 = do início
    private int perfRebuf;
    private void perf(String step) {
        long ms = SystemClock.elapsedRealtime() - perfT0;
        android.util.Log.i("GFPERF", "player +" + ms + " ms: " + step);
        synchronized (perfSteps) { if (perfSteps.size() < 40) perfSteps.add("+" + ms + " ms " + step); }
    }
    /** as fases do arranque (para o relatório ARRANQUE e o «Reportar um problema») */
    private final ArrayList<String> perfSteps = new ArrayList<>();
    private boolean arranqueSent;

    /** do clique ao filme a andar: se passou de 6 s (ou só o leitor de 5 s), manda as fases (ARRANQUE) para se ver onde foi o tempo */
    private void maybeReportStart(long filmMs) {
        if (arranqueSent) return;
        arranqueSent = true;
        long now = SystemClock.elapsedRealtime(), click = getIntent().getLongExtra("gfClickAt", 0);
        long total = click > 0 && click <= perfT0 ? now - click : -1, player = now - perfT0;
        if (total < 6000 && player < 5000) return;
        String how = getIntent().getStringExtra("gfSrcHow");
        StringBuilder b = new StringBuilder();
        b.append("título ").append(metaId == null ? "?" : metaId).append(" (").append(metaType == null ? "?" : metaType).append(")").append(tv ? " | TV" : "").append('\n');
        b.append("do clique ao filme a andar: ").append(total < 0 ? "?" : (total / 1000.0) + " s").append(" | só o leitor: ").append(player / 1000.0).append(" s\n");
        if (click > 0) b.append("do clique ao leitor abrir: ").append((perfT0 - click) / 1000.0).append(" s (escolha da fonte: ").append(how == null ? "?" : how).append(")\n");
        b.append(redeLine()).append('\n');
        b.append(bufferLine()).append('\n');
        b.append("perfil=").append(CrashReporter.perfil).append(" lingua=").append(subLang).append(" audio=").append(CrashReporter.audioLang).append('\n');
        b.append("começou no minuto ").append(startMs / 60000).append(" | o filme estava em ").append(filmMs / 1000).append(" s ao arrancar\n");
        long lk = LinkCache.tookMs(url);
        b.append("serviço da fonte a dar o ficheiro: ").append(lk < 0 ? "?" : lk / 1000.0 + " s").append(" (o resto do tempo é o servidor do ficheiro a enviar)\n");
        synchronized (perfSteps) { b.append("fases do leitor:\n"); for (String s : perfSteps) b.append("  ").append(s).append('\n'); }
        b.append(SubtitleSync.recent(25, "fonte", "SOURCE", "seek", "arranque", "tempo"));
        glog("arranque lento (" + (total < 0 ? player : total) + " ms): enviado o relatório ARRANQUE");
        CrashReporter.arranque(b.toString());
    }

    /** «Reportar um problema» (painel de legendas): o estado do leitor agora e o registo recente; chega na mesma hora ao servidor de relatórios */
    private void reportProblem(TextView btn) {
        StringBuilder b = new StringBuilder();
        long t = player == null ? -1 : player.getTime(), len = player == null ? -1 : player.getLength();
        b.append("PEDIDO PELO UTILIZADOR (botão no painel de legendas)\n");
        b.append("título ").append(metaId == null ? "?" : metaId).append(" (").append(metaType == null ? "?" : metaType).append(") «").append(deriveTitle()).append("»").append(tv ? " | TV" : "").append('\n');
        b.append("posição ").append(format(Math.max(0, t))).append(" de ").append(format(Math.max(0, len))).append(" | a tocar=").append(player != null && player.isPlaying())
                .append(" | a carregar=").append(buffering).append(" | ecrã ").append(SCALE_NAMES[scaleIndex]).append('\n');
        try {
            SubtitleSync.Cand c = activeCand();
            b.append("legenda: ").append(c == null ? (panelTrack == -1 ? "nenhuma" : "do próprio vídeo") : "baixada").append(" | faixa ").append(player == null ? "?" : player.getSpuTrack())
                    .append(" | atraso ").append(delayLabel()).append(" | desenhada pela app=").append(appSubs).append('\n');
            b.append("perfil=").append(CrashReporter.perfil).append(" lingua=").append(subLang).append(" audio=").append(CrashReporter.audioLang).append('\n');
            b.append("áudio: faixa ").append(player == null ? "?" : player.getAudioTrack()).append(" | estado do acerto: ").append(audioStatus == null ? "—" : audioStatus).append('\n');
            if (flow != null) b.append("fonte: ").append(flow.current().name).append(" · ").append(flow.current().title).append('\n');
            b.append(redeLine()).append('\n');
            b.append(bufferLine()).append('\n');
            b.append("fonte_lenta: aviso=").append(slowShownOnce ? "sim" : "nao").append(" trocou=").append(slowSwapped ? "sim" : "nao").append('\n');
        } catch (Throwable ignored) {}
        synchronized (perfSteps) { b.append("arranque:\n"); for (String s : perfSteps) b.append("  ").append(s).append('\n'); }
        b.append("\nregisto recente:\n").append(SubtitleSync.recent(160));
        btn.setText(Textos.t("A enviar…"));
        btn.setEnabled(false);
        glog("REPORTE: o utilizador pediu, a enviar");
        CrashReporter.userReport(b.toString(), ok -> {
            btn.setText(Textos.t(ok ? "Enviado ✓" : "Sem ligação"));
            btn.setEnabled(!ok);
            android.widget.Toast.makeText(this, Textos.t(ok ? "Obrigado! O relatório foi enviado." : "Não foi possível enviar agora. Tenta outra vez."), android.widget.Toast.LENGTH_LONG).show();
        });
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String uiL = getIntent().getStringExtra("gfUiLang");
        if (uiL != null && !uiL.isEmpty()) Textos.lingua(this, uiL);   // a língua da app (a do site); na TV não vem e vale a do perfil (Tr)
        perfT0 = SystemClock.elapsedRealtime();
        android.util.Log.i("GFLIFE", "PlayerActivity.onCreate recriada=" + (savedInstanceState != null));   // a prova de que uma mudança de configuração não recria o player
        url = getIntent().getStringExtra(EXTRA_URL);
        String[] extraSubs = getIntent().getStringArrayExtra(EXTRA_SUBS);
        if (extraSubs != null) subs = extraSubs;
        metaType = getIntent().getStringExtra(EXTRA_TYPE);
        metaId = getIntent().getStringExtra(EXTRA_ID);
        startMs = getIntent().getLongExtra(EXTRA_START, 0);
        // o sistema matou o processo com o filme em segundo plano: volta de onde estava (o ponto do Intent é o de quando abriu)
        if (savedInstanceState != null && savedInstanceState.getLong("gfPos", 0) > 0) { startMs = savedInstanceState.getLong("gfPos"); glog("ciclo: processo recriado pelo sistema, volta do ponto " + startMs + " ms"); }
        titleText = getIntent().getStringExtra(EXTRA_TITLE);
        boolean bgBack = savedInstanceState != null && savedInstanceState.getBoolean("gfBg", false);   // TV: o leitor foi solto em segundo plano e a tela volta a abrir-se (ver releaseInBackground)
        if (bgBack) bgStartPaused = savedInstanceState.getBoolean("gfPaused", false);
        else getSharedPreferences(LAST_PREFS, MODE_PRIVATE).edit().clear().apply();   // na volta de um leitor solto, o ponto guardado ao sair vale (é do mesmo filme)
        if (url == null) { finish(); return; }
        offline = LocalSubs.isOffline(getIntent().getExtras() == null ? null : getIntent().getExtras().get(EXTRA_OFFLINE), url);
        CrashReporter.offline = offline;
        if (offline) { subs = new String[0]; glog("filme transferido: sem pedidos à rede"); }
        subDelayMs = 0; // o atraso guardado só entra quando a legenda ativa é conhecida (syncDelayToTrack)
        initProfile();   // o perfil em uso (id e línguas), que vem no Intent: a web (telemóvel) e a TV mandam-no
        initSubLang();   // língua das legendas: a escolhida neste título por este perfil, senão a do perfil; tem de ser antes da pesquisa
        loadSubtitlesInBackground();

        tv = MainActivity.isTv(this);
        inheritRateMode();
        initRes4k();
        closeSync = gx("gfCloseSync") != null;   // só nos testes: fecha como antes (tudo na thread da tela), para medir
        current = new java.lang.ref.WeakReference<>(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        try { String ps = gx("gfPauseScreenSec"); if (ps != null) pauseScreenMs = Long.parseLong(ps) * 1000L; } catch (Throwable ignored) {}   // só nos testes
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            getWindow().getAttributes().layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        immersive();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        focusSink = root;
        if (tv) { root.setFocusable(true); root.setFocusableInTouchMode(true); }
        pickMotor();
        videoLayout = "exo".equals(motorName) ? new ExoEngine.ExoLayout(this) : VlcEngine.newLayout(this);
        root.addView(videoLayout, match());
        startOverlay(root);

        rateCover = new View(this);   // a cobertura da troca de modo do ecrã (ver "cadência do ecrã"): por cima do vídeo, por baixo do "A carregar…"
        rateCover.setBackgroundColor(Color.BLACK);
        rateCover.setAlpha(0f);
        rateCover.setVisibility(View.GONE);
        root.addView(rateCover, match());
        spinner = new PlayerUi.Spinner(this);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(dp(60), dp(60), Gravity.CENTER);
        root.addView(spinner, sp);
        loadingLabel = text("", 14, false);
        loadingLabel.setTypeface(PlayerUi.font(this, 500));
        loadingLabel.setGravity(Gravity.CENTER);
        loadingLabel.setText(Textos.t("A carregar 0%"));
        FrameLayout.LayoutParams lbp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        lbp.topMargin = dp(52);
        root.addView(loadingLabel, lbp);

        messageLabel = text("", 17, true);
        messageLabel.setGravity(Gravity.CENTER);
        messageLabel.setVisibility(View.GONE);
        messageLabel.setPadding(dp(24), dp(24), dp(24), dp(24));
        root.addView(messageLabel, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        controls = buildControls();
        root.addView(controls, match()); // visível desde o início só com a seta e o título (ver applyChrome)
        applyChrome();
        tapFx = new PlayerUi.TapFx(this);
        root.addView(tapFx, match());
        noticeLabel = text("", 14, false);
        noticeLabel.setVisibility(View.GONE);
        noticeLabel.setPadding(dp(16), dp(8), dp(16), dp(8));
        GradientDrawable nb = new GradientDrawable();
        nb.setColor(0x99141416);
        nb.setCornerRadius(dp(18));
        noticeLabel.setBackground(nb);
        FrameLayout.LayoutParams nlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        nlp.topMargin = dp(28);
        root.addView(noticeLabel, nlp);
        acertarLabel = text("Legendas acertadas", 12, false);
        acertarLabel.setTextColor(0xCCFFFFFF);
        acertarLabel.setVisibility(View.GONE);
        acertarLabel.setFocusable(false);
        acertarLabel.setClickable(false);
        acertarLabel.setPadding(dp(10), dp(4), dp(10), dp(4));
        GradientDrawable ab = new GradientDrawable();
        ab.setColor(0x66000000);
        ab.setCornerRadius(dp(12));
        acertarLabel.setBackground(ab);
        FrameLayout.LayoutParams alp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        alp.topMargin = tv ? tvSafeY() : dp(14); alp.rightMargin = tv ? tvSafeX() : dp(14);
        root.addView(acertarLabel, alp);
        setContentView(root);
        flow = new PlayerFlow(this, root, tv, metaType, metaId);   // cartão do próximo episódio + fonte de reserva
        slowCard = new SlowCard(this, tv);   // «Esta fonte está lenta»
        {
            FrameLayout.LayoutParams slc = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
            slc.topMargin = tv ? tvSafeY() + dp(40) : dp(60); slc.rightMargin = tv ? tvSafeX() : dp(14);
            root.addView(slowCard, slc);
            slowCard.setListener(new SlowCard.Listener() {
                @Override public void onSwap() { slowSwapTapped(); }
                @Override public void onKeep() { hideSlow("continuar"); }
            });
            if (!offline) ui.postDelayed(slowTick, 1000);
        }
        skipIntro = new SkipIntroButton(this, tv);
        {
            FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
            slp.rightMargin = Math.round(Math.max(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels) * 0.04f);
            slp.bottomMargin = Math.round(getResources().getDisplayMetrics().density * (tv ? 96 : 84));
            root.addView(skipIntro, slp);
            skipIntro.setOnClickListener(v -> doSkipIntro());
        }
        if (tv) root.requestFocus();
        setupPip();

        // toque: mostra/esconde os controles; toque duplo nas laterais: volta ou avança 10 s
        GestureDetector gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onSingleTapConfirmed(MotionEvent e) { setControlsVisible(!controlsShown); return true; }
            @Override public boolean onDoubleTap(MotionEvent e) {
                boolean right = e.getX() > root.getWidth() / 2f;
                skip(right ? 10000 : -10000, false);
                tapFx.play(e.getX(), e.getY(), right);
                return true;
            }
            @Override public boolean onDown(MotionEvent e) { return true; }
        });
        root.setOnTouchListener((v, e) -> gestures.onTouchEvent(e));
        controls.setOnTouchListener((v, e) -> gestures.onTouchEvent(e));

        // quanto o libVLC enche antes de começar a tocar (só nos testes o valor vem da intent: gfNetCache, em ms)
        int netCache = NET_CACHE_MS;
        try { String gc = gx("gfNetCache"); if (gc != null) netCache = Integer.parseInt(gc); } catch (Throwable ignored) {}
        // telemóvel (libVLC) com RAM de sobra: lê à frente em fundo e começa mais cedo (BufferPlan.vlcPrefetchKB); a TV usa o Exo (decideBuffer) e o resto fica como estava
        if (!tv && gx("gfNetCache") == null) {
            try {
                android.app.ActivityManager am0 = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
                android.app.ActivityManager.MemoryInfo mi0 = new android.app.ActivityManager.MemoryInfo();
                am0.getMemoryInfo(mi0);
                boolean high = BufferPlan.high(0, claim4k, getIntent().getLongExtra("gfSrcSize", 0), 0);
                long mp = memPressureAt;
                boolean pressure = mp > 0 && SystemClock.elapsedRealtime() - mp < PRESSURE_MS;
                prefetchKB = BufferPlan.vlcPrefetchKB(high, mi0.totalMem >> 20, mi0.lowMemory, pressure);
                netCache = BufferPlan.vlcNetCacheMs(prefetchKB, netCache);
                glog("buffer_ms: " + netCache + ", à frente em fundo " + (prefetchKB >> 10) + " MB (" + (high ? "4K, " : "") + "RAM " + (mi0.totalMem >> 20) + " MB)");
            } catch (Throwable ignored) {}
        }
        try { String gp = gx("gfPrefetchKb"); if (gp != null) prefetchKB = Integer.parseInt(gp); } catch (Throwable ignored) {}   // só nos testes
        netCacheMs = netCache;
        // o player anterior (se acabou de fechar) ainda pode estar a soltar o libVLC na fila: o Fire TV Stick só tem um descodificador 4K, por isso
        // espera por ele (no máximo 3 s; normalmente 0 ms) antes de criar o novo
        if (VlcReaper.pending() > 0) {
            long w0 = SystemClock.elapsedRealtime();
            boolean idle = VlcReaper.awaitIdle(3000);
            glog("libVLC anterior: esperou " + (SystemClock.elapsedRealtime() - w0) + " ms pela libertação" + (idle ? "" : " (passou o limite de 3 s; segue na mesma)"));
        }
        perf("motor " + motorName + " vai ser criado");
        player = newEngine(motorName);
        fixLayoutFor(player);
        perf("motor pronto");
        // na TV (Fire TV) o vídeo começa por TextureView: com SurfaceView a imagem ficava preta (só som) quando os controles sumiam, porque o Fire TV
        // passa o vídeo para outra camada da tela. Só quando a faixa é 4K (ou a fonte diz HDR) passa para SurfaceView, com guarda (ver "4K e HDR na TV")
        final boolean surfaceNow = surfaceFromStart();
        player.attachViews(videoLayout, wantTexture());
        player.setListener(this::onPlayerEvent);
        // rotação / mudança de tamanho da tela: refaz o zoom do modo Preencher e a proporção do Esticar
        watchVideoLayout(videoLayout);

        perf("MediaPlayer pronto");
        // TV com Exo a retomar a meio: abre já no ponto (antes abria do início, esperava o primeiro quadro e só depois saltava, pedindo os dados outra vez à fonte)
        if (gx("gfStartMs") != null) try { prefs().edit().putLong(key(), Long.parseLong(gx("gfStartMs"))).commit(); } catch (Throwable ignored) {}   // só nos testes: o ponto guardado de onde se retoma
        long savedPoint = metaId != null ? startMs : prefs().getLong(key(), 0);
        perfWant = PlayerStart.resumeValid(savedPoint, 0) ? savedPoint : 0;
        exoOpenedAt = PlayerStart.exoOpenAt(tv, "exo".equals(player.name()), savedPoint, "0".equals(gx("gfAbrirNoPonto")));   // com o link resolvido uma só vez (LinkCache) abrir já no ponto é o mais rápido
        ExoEngine.testExact = gx("gfExato") != null;
        glog("arranque: ponto guardado " + savedPoint + " ms, " + player.name() + (exoOpenedAt > 0 ? " abre já nele" : " abre do início"));
        player.open(url, exoOpenedAt, netCacheMs);
        player.play();
        if (surfaceNow) startSurfaceGuard();
        startPeakSampler();
        perf("play() chamado" + (exoOpenedAt > 0 ? " (aberto já em " + exoOpenedAt + " ms)" : ""));
        if (gx("gfPrepararProximo") != null) {   // só nos APK de teste: prepara já um "episódio seguinte" (id~~endereço), como a meio de um episódio
            String[] pp = gx("gfPrepararProximo").split("~~", 2);
            PlayerFlow.Next tn = new PlayerFlow.Next();
            tn.id = pp[0]; tn.src = new EpisodeFlow.Src(); tn.src.url = pp[1];
            ui.postDelayed(() -> prepNext(tn), 3000);
        }
        immersive();
        rec = new PlayerRecovery();
        ui.postDelayed(recoveryTick, 500);
        setupAudioFocus();
    }

    /** botões do meio e barra de baixo: escondidos ao carregar; o do meio some também enquanto o círculo gira no meio do filme */
    private void applyChrome() {
        if (midBox == null || bottomBar == null) return;
        midBox.setVisibility(loading ? View.GONE : buffering ? View.INVISIBLE : View.VISIBLE);
        bottomBar.setVisibility(loading ? View.GONE : View.VISIBLE);
    }

    /** primeiro quadro tocando: mostra os controles uma vez (somem sozinhos como sempre) */
    private void endLoading() {
        if (!loading || rateHold) return;
        loading = false;
        applyChrome();
        for (View v : new View[]{midBox, bottomBar}) { v.setAlpha(0f); v.animate().alpha(1f).setDuration(180).start(); }
        controlsShown = false;
        setControlsVisible(true);
        // sincronização pelo áudio: o botão passa a usar o motor encadeado (referência primeiro, áudio confere) e o modo automático começa a vigiar
        try {
            audioSync = new AudioSyncAuto(this, audioHost);
            audioSync.setProgress((i, n) -> ui.post(() -> autoProgress = n > 1 ? " (janela " + i + " de " + n + ")" : ""));
            autoEngine = audioSync.chain(autoEngine);
            audioSync.start();
        } catch (Throwable t) { glog("AUDIOSYNC não iniciou: " + t); }
        // TV: relatório anônimo MEMORIA a cada 15 min de reprodução (máx. 8 por sessão)
        try {
            if (memTel == null) memTel = MemTelemetry.startIfTv(this, tv, new MemTelemetry.Host() {
                @Override public boolean playing() { return player != null && player.isPlaying() && !buffering; }
                @Override public String decoder() { return decoderKind(); }
                @Override public String motor() { return player == null ? motorName : player.name(); }
                @Override public String surface() { View v = videoLayout == null ? null : findVideoView(videoLayout); return v == null ? "?" : v.getClass().getSimpleName() + " (" + videoInfoLine() + ")"; }
            });
        } catch (Throwable t) { glog("telemetria de memória não iniciou: " + t); }
        // só nos testes: modo de tela, atraso da legenda e registro da posição (para medir quando cada fala aparece)
        if (BuildConfig.GF_BENCH) try {
            String sc = getIntent().getStringExtra("gfScale");
            if (sc != null) { scaleIndex = Integer.parseInt(sc); applyScale(); }
            // só nos testes (gfRx): ações do usuário por "adb shell am broadcast -a ...TEST --es cmd seek|delay|track --es val N", para provar os
            // gatilhos do motor de legendas sem depender de toques na tela (seek = segundo; delay = ajuste manual do atraso em ms; track = id da faixa)
            if (getIntent().getStringExtra("gfRx") != null && testRx == null) {
                testRx = new android.content.BroadcastReceiver() {
                    @Override public void onReceive(android.content.Context c, android.content.Intent in) {
                        try {
                            String cmd = in.getStringExtra("cmd"), val = in.getStringExtra("val");
                            if (player == null || cmd == null || val == null) return;
                            glog("teste: ação do usuário " + cmd + " " + val);
                            if (cmd.equals("seek")) player.setTime(Long.parseLong(val) * 1000L);
                            else if (cmd.equals("delay")) { userEdits++; setSubDelay(Integer.parseInt(val), panelValue); }
                            else if (cmd.equals("painel")) openSubPanel();   // só nos testes: abre o painel de legendas (capturas do ajuste de ±0,1 s)
                            else if (cmd.equals("sync")) startAutoSync(player.getSpuTrack(), false);   // só nos testes: o mesmo toque do botão, sem passar pelo painel
                            else if (cmd.equals("panelstate")) glog("painel do ajuste manual: aberto=" + subPanelOpen + " estado=\"" + (panelStatus == null ? "" : panelStatus.getText()) + "\" atraso=" + subDelayMs + " ms");
                            else if (cmd.equals("embstate")) glog("embutidas lidas: " + embVirtual.keySet() + " faixaAtiva=" + player.getSpuTrack() + " legendaApp=" + (candForTrack(player.getSpuTrack(), player.getSpuTracks()) != null) + " rodando=" + autoRunning);
                            else if (cmd.equals("track")) { userPickedSub = true; player.setSpuTrack(Integer.parseInt(val)); syncDelayToTrack(Integer.parseInt(val)); rememberSubKind(Integer.parseInt(val)); }
                            else if (cmd.equals("audionext")) { Engine.Track[] at = player.getAudioTracks(); if (at != null && at.length > 0) { int cur = player.getAudioTrack(), k = 0; for (int q = 0; q < at.length; q++) if (at[q].id == cur) k = q; int nid = at[(k + 1) % at.length].id; player.setAudioTrack(nid); if (nid != -1) rememberAudio(nid); } }
                            else if (cmd.equals("spunext")) { userPickedSub = true; Engine.Track[] st = player.getSpuTracks(); if (st != null && st.length > 0) { int cur = player.getSpuTrack(), k = 0; for (int q = 0; q < st.length; q++) if (st[q].id == cur) k = q; for (int q = 1; q <= st.length; q++) { int id = st[(k + q) % st.length].id; if (id != -1) { player.setSpuTrack(id); syncDelayToTrack(id); rememberSubKind(id); break; } } } }
                            else if (cmd.equals("pip")) enterPip();   // só nos testes: o botão da janela pequena
                            else if (cmd.equals("tela")) setScaleMode(Integer.parseInt(val));
                            else if (cmd.equals("noisy-direto") && noisyRx != null) noisyRx.onReceive(PlayerActivity.this, new Intent(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY));   // só nos testes, se o sistema recusar o broadcast do adb
                            else if (cmd.equals("videostats")) {   // só nos testes (item 7, TextureView x SurfaceView): vista usada, quadros mostrados e perdidos, decodificador
                                try {
                                    View vv = videoLayout == null ? null : findVideoView(videoLayout);
                                    glog("VIDEOSTATS vista=" + (vv == null ? "?" : vv.getClass().getSimpleName()) + " mostrados=" + player.displayedPictures()
                                        + " perdidos=" + player.lostPictures() + " decodificador=" + decoderKind() + " motor=" + player.name()
                                        + " | " + videoInfoLine());
                                } catch (Throwable t) { glog("VIDEOSTATS erro " + t); }
                            }
                            else if (cmd.equals("foco")) onAudioFocusChange(Integer.parseInt(val));   // só nos testes: a mesma entrada que o sistema usa (1 ganho, -1 perda, -2 perda por instantes)
                            else if (cmd.equals("foco-outro") && android.os.Build.VERSION.SDK_INT >= 26 && audioMgr != null) {   // só nos testes: "outra app" pede/larga o foco (1 = para sempre, 2 = por instantes, 0 = larga)
                                if (val.equals("0")) { if (testFocusReq != null) audioMgr.abandonAudioFocusRequest(testFocusReq); testFocusReq = null; }
                                else {
                                    testFocusReq = new android.media.AudioFocusRequest.Builder(val.equals("2") ? android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT : android.media.AudioManager.AUDIOFOCUS_GAIN)
                                            .setOnAudioFocusChangeListener(fx -> {}, ui).build();
                                    glog("teste: outra app pediu o foco: " + audioMgr.requestAudioFocus(testFocusReq));
                                }
                            }
                            else if (cmd.equals("taps")) runTapsProbe(val);   // só nos testes: N toques em «avançar» e o tempo até aparecer o quadro novo
                            else if (cmd.equals("lenta")) testShowSlow();   // só nos testes: faz aparecer o aviso «Esta fonte está lenta» já
                            else if (cmd.equals("estado")) {   // só nos testes: uma linha com o que está na tela (o teste de estresse confere cada ação por ela)
                                glog("ESTADO tempo=" + player.getTime() + " tocando=" + player.isPlaying() + " fim=" + ended + " spu=" + player.getSpuTrack() + " audio=" + player.getAudioTrack()
                                    + " legenda=" + (subOverlay != null && subOverlay.getVisibility() == View.VISIBLE ? "visivel" : "nada") + " tela=" + SCALE_NAMES[scaleIndex]
                                    + " video=" + player.getVideoTrack() + " mem=" + (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1024 + "k");
                            }
                        } catch (Throwable t) { glog("teste: ação falhou: " + t); }
                    }
                };
                android.content.IntentFilter f = new android.content.IntentFilter("io.github.gabrielxyz404.gabiflix.TEST");
                if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(testRx, f, 2 /* RECEIVER_EXPORTED */); else registerReceiver(testRx, f);
            }
            if (getIntent().getStringExtra("gfTrace") != null) ui.post(new Runnable() { @Override public void run() {
                if (player == null) return;
                glog("pos " + player.getTime() + " spu=" + player.getSpuTrack() + " atraso=" + subDelayMs);
                ui.postDelayed(this, 400);
            } });
        } catch (Throwable ignored) {}
    }

    // ---------- 4K e HDR na TV: SurfaceView (ver Video4k) ----------
    // A TextureView faz parte da tela da app e o Fire TV desenha-a a 1080p: um 4K sai reduzido e o HDR não chega à TV. A SurfaceView é uma camada própria.
    // Como o vídeo já ficou preto (só som) com a SurfaceView no Fire TV, ela só entra quando a faixa é 4K (≥ 2000 px de altura ou 3000 de largura) ou a fonte diz
    // HDR, quando o libVLC diz as faixas (antes do primeiro quadro: a troca não se vê). Os controlos e as legendas continuam por cima: são vistas da janela
    // (a SurfaceView fica atrás da janela). Uma guarda vigia os primeiros segundos: sem quadros (ou com erro do libVLC / a saída de vídeo perdida) volta
    // à TextureView no mesmo ponto do filme e, ao fim de duas falhas, a TV deixa de tentar. Só na TV; o telemóvel e o Mac não mudam.
    private boolean surfaceMode = false, surfaceTried = false, voutSeen = false, real4kDone = false, claim4k = false, hdrClaimed = false;
    private int voutCount = -1, real4kTries = 0;
    private String srcKey = "";
    private Video4k.Guard surfaceGuard;
    private int surfaceGuardTicks = 0;
    private boolean swapCaptured = false;
    private long surfaceGuardLast = 0, surfaceGuardFrames0 = 0, surfaceGuardVoutAt = 0;
    private static final String SURF_PREFS = "gf-player", SURF_FAILS = "surface4kFails";

    /** a fonte que toca (para saber se dizia 4K/HDR e para a memória de "não é 4K") */
    private void initRes4k() {
        try {
            android.content.Intent in = getIntent();
            String name = nz4(in.getStringExtra("gfSrcName")), title = nz4(in.getStringExtra("gfSrcTitle")), file = nz4(in.getStringExtra("gfSrcFile"));
            String c = in.getStringExtra("gfSrcClaim4k"), k = in.getStringExtra("gfSrcKey");   // o site (telemóvel, Mac) já os calculou com as mesmas regras
            claim4k = c != null ? "1".equals(c) : SourceRes.claims4k(name, title, file);
            srcKey = k != null ? k : SourceRes.key(file, title, in.getLongExtra("gfSrcSize", 0));
            hdrClaimed = Video4k.claimsHdr(name, title, file);
        } catch (Throwable t) { glog("4K real: " + t); }
    }

    private static String nz4(String s) { return s == null ? "" : s; }

    /** TextureView ou SurfaceView para as vistas que o libVLC cria agora */
    private boolean wantTexture() {
        String g = gx("gfTexture");   // só nos testes: força TextureView (1) ou SurfaceView (0), qualquer que seja o aparelho
        if (g != null) return "1".equals(g);
        return tv && !surfaceMode;
    }

    private boolean surfaceAllowed() {
        if (!tv || gx("gfTexture") != null) return false;
        try { return getSharedPreferences(SURF_PREFS, MODE_PRIVATE).getInt(SURF_FAILS, 0) < Video4k.MAX_FAILS; } catch (Throwable t) { return true; }
    }

    /**
     * A fonte já diz 4K ou HDR: o filme abre logo na SurfaceView. Antes abria sempre na TextureView e, ao ler as faixas, era fechado e aberto outra vez do zero
     * (o arranque de um 4K custava o dobro: nos relatórios da Fire TV, 7,5 -> 15,6 s, 11 -> 41 s, 24,7 -> 50 s). A guarda é a mesma: sem quadros volta à TextureView.
     */
    private boolean surfaceFromStart() {
        if (surfaceMode || !surfaceAllowed() || !Video4k.surfaceFromStart(claim4k, hdrClaimed)) return false;
        surfaceMode = true; surfaceTried = true;
        glog("vista: a fonte diz " + (claim4k ? "4K" : "") + (claim4k && hdrClaimed ? " e " : "") + (hdrClaimed ? "HDR" : "") + ": abre já na SurfaceView (sem reabrir o filme)");
        return true;
    }

    private void watchVideoLayout(FrameLayout l) {
        l.addOnLayoutChangeListener((v, a, t, r, b, ol, ot, or, ob) -> {
            if (scaleIndex != 0 && (v.getWidth() != lastScaleW || v.getHeight() != lastScaleH)) ui.post(this::applyScale);
        });
    }

    /** decide (uma só vez por filme) se a vista passa a SurfaceView; {@code lastChance}: já houve o primeiro quadro, se a faixa ainda não se sabe fica como está */
    private void maybeSurface(boolean lastChance) {
        if (surfaceTried || player == null || destroyed || isFinishing() || !surfaceAllowed()) return;
        int w = 0, h = 0;
        try { Engine.VideoInfo vt = player.getCurrentVideoTrack(); if (vt != null) { w = vt.width; h = vt.height; } } catch (Throwable ignored) {}
        if ((w <= 0 || h <= 0) && !hdrClaimed) { if (lastChance) { surfaceTried = true; glog("vista: faixa desconhecida, fica TextureView"); } return; }
        surfaceTried = true;
        boolean want = Video4k.wantSurface(w, h, hdrClaimed);
        glog("vista: faixa " + w + "x" + h + (hdrClaimed ? " (a fonte diz HDR)" : "") + " -> " + (want ? "SurfaceView (4K/HDR sem o limite de 1080p da TextureView)" : "fica TextureView"));
        if (want && !surfaceMode) swapVideoView(true, "faixa " + w + "x" + h + (hdrClaimed ? " HDR" : ""));
    }

    /** troca a vista do vídeo (SurfaceView <-> TextureView): solta o libVLC, põe um VLCVideoLayout novo no mesmo lugar (por baixo de tudo o resto) e liga-o outra vez; o filme continua */
    private void swapVideoView(boolean toSurface, String why) {
        if (player == null || videoLayout == null || !(videoLayout.getParent() instanceof ViewGroup)) return;
        long at = -1;
        try { at = player.getTime(); } catch (Throwable ignored) {}
        try {
            ViewGroup parent = (ViewGroup) videoLayout.getParent();
            int idx = parent.indexOfChild(videoLayout);
            if (!rebuilding && !swapCaptured) {   // o estado a repor depois de reabrir (só na 1.ª troca: na 2.ª o player novo ainda não tem faixas) (faixa de legenda, áudio): o mesmo que a recuperação de quedas usa
                try {
                    restoreAudio = player.getAudioTrack();
                    restoreSpu = player.getSpuTrack();
                    restoreSpuPos = restoreSpu != -1 && isDownloaded(restoreSpu) ? downloadedPos(restoreSpu) : -1;
                    if (restoreSpu == -1) restoreSpu = NO_TRACK;   // nenhuma legenda escolhida ainda (as faixas podem não ter carregado): não a desliga ao repor
                    swapCaptured = true;
                } catch (Throwable th) { glog("vista: não leu as faixas: " + th); }
            }
            try { player.stop(); } catch (Throwable ignored) {}   // a saída de vídeo antiga acaba por inteiro antes de haver a vista nova
            player.detachViews();
            parent.removeView(videoLayout);
            FrameLayout nl = player.createVideoLayout(this);
            parent.addView(nl, idx, match());   // a mesma posição: os controlos, as legendas do app e a cobertura continuam por cima
            videoLayout = nl;
            watchVideoLayout(nl);
            surfaceMode = toSurface;
            lastScaleW = -1; lastScaleH = -1;
            player.attachViews(videoLayout, wantTexture());
            refreshFrame = true;
            applySubDelay();
            if (scaleIndex != 0) ui.post(this::applyScale);
            ui.postDelayed(this::refreshFrameNow, 2500);
            glog("vista: " + (toSurface ? "SurfaceView" : "TextureView") + " ligada (" + why + ") no ponto " + at + " ms");
            {   // o libVLC não refaz a saída de vídeo de um filme a tocar numa SurfaceView nova (só a TextureView): reabre o filme no mesmo ponto, já com a SurfaceView, como na abertura
                final long reopenAt = Math.max(0, at);
                ui.postDelayed(() -> {   // dá tempo à SurfaceView nova para ter a sua superfície
                    try {
                        if (player == null || destroyed || isFinishing() || surfaceMode != toSurface) return;
                        rebuilding = true; rebuildArmed = false; rebuildKeep = true; restoreMs = reopenAt;   // ao tocar, a recuperação repõe legendas baixadas, faixa e áudio
                        player.open(url, reopenAt, netCacheMs); player.play();
                        rebuildArmed = true;
                        glog("vista: filme reaberto no ponto " + reopenAt + " ms (" + (toSurface ? "SurfaceView" : "TextureView") + ")");
                    } catch (Throwable t) { glog("vista: não reabriu: " + t); }
                }, 500);
            }
        } catch (Throwable t) { glog("vista: a troca falhou: " + t); surfaceMode = false; surfaceGuard = null; return; }
        if (toSurface) startSurfaceGuard();
    }

    private void startSurfaceGuard() {
        voutSeen = false; voutCount = -1;
        surfaceGuardFrames0 = displayedPictures();
        surfaceGuard = new Video4k.Guard(Math.max(0, surfaceGuardFrames0));
        surfaceGuardLast = SystemClock.elapsedRealtime(); surfaceGuardVoutAt = 0;
        ui.removeCallbacks(surfaceGuardTick);
        ui.postDelayed(surfaceGuardTick, 500);
    }

    private final Runnable surfaceGuardTick = new Runnable() {
        @Override public void run() {
            Video4k.Guard g = surfaceGuard;
            if (g == null || player == null || destroyed || isFinishing()) return;
            try {
                long now = SystemClock.elapsedRealtime(), dt = now - surfaceGuardLast;
                surfaceGuardLast = now;
                boolean active = player.isPlaying() && !buffering && !rateHold && !lifecyclePaused && !pausedByUser && !viewsDetached;
                long frames = displayedPictures();
                if (frames < 0) {   // o libVLC não diz os quadros: com saída de vídeo durante 3 s dá-se por boa
                    if (voutSeen && voutCount > 0) { if (surfaceGuardVoutAt == 0) surfaceGuardVoutAt = now; }
                    else surfaceGuardVoutAt = 0;
                    frames = surfaceGuardVoutAt != 0 && now - surfaceGuardVoutAt >= 3000 ? Math.max(0, surfaceGuardFrames0) + Video4k.Guard.OK_FRAMES : Math.max(0, surfaceGuardFrames0);
                }
                if (++surfaceGuardTicks % 4 == 0) glog("vista: guarda quadros=" + frames + " (base " + surfaceGuardFrames0 + ") ativo=" + active + " vout=" + voutCount + (voutSeen ? " visto" : " por ver"));
                int r = g.step(dt, active, frames, voutSeen ? voutCount : 1);   // antes do primeiro quadro não se conta a falta de saída de vídeo
                if (r == Video4k.Guard.OK) {
                    surfaceGuard = null;
                    glog("vista: o libVLC conta " + (frames - Math.max(0, surfaceGuardFrames0)) + " quadros; confere a superfície");
                    verifySurface(0);
                    return;
                }
                if (r == Video4k.Guard.FALL_BACK) { surfaceGuard = null; surfaceFallBack(); return; }
            } catch (Throwable t) { glog("vista: guarda: " + t); }
            ui.postDelayed(this, 500);
        }
    };

    /** o libVLC conta quadros mas a superfície pode não os ter (a imagem fica preta): pede um pedaço da imagem à SurfaceView; "sem dados" três vezes seguidas = recuo */
    private void verifySurface(final int n) {
        if (player == null || destroyed || isFinishing() || !surfaceMode) return;
        try {
            View v = videoLayout == null ? null : findVideoView(videoLayout);
            if (!(v instanceof android.view.SurfaceView) || android.os.Build.VERSION.SDK_INT < 24 || v.getWidth() <= 0) { surfaceVerified(); return; }
            if (barHandler == null) { barThread = new android.os.HandlerThread("barras"); barThread.start(); barHandler = new Handler(barThread.getLooper()); }
            final android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(48, 27, android.graphics.Bitmap.Config.ARGB_8888);
            android.view.PixelCopy.request((android.view.SurfaceView) v, bmp, res -> ui.post(() -> {
                glog("vista: superfície: cópia da imagem código " + res + " (tentativa " + (n + 1) + ")");
                if (res == android.view.PixelCopy.SUCCESS || res != 3) { surfaceVerified(); return; }   // 3 = ERROR_SOURCE_NO_DATA
                if (n >= 2) { surfaceFallBack(); return; }
                ui.postDelayed(() -> verifySurface(n + 1), 800);
            }), barHandler);
        } catch (Throwable t) { glog("vista: superfície: " + t); surfaceVerified(); }
    }

    private void surfaceVerified() {
        glog("vista: a SurfaceView desenha");
        try { getSharedPreferences(SURF_PREFS, MODE_PRIVATE).edit().putInt(SURF_FAILS, 0).apply(); } catch (Throwable ignored) {}
    }

    /** a SurfaceView não desenhou: volta à TextureView no mesmo ponto do filme e lembra a falha (duas seguidas e a TV deixa de tentar) */
    private void surfaceFallBack() {
        long at = -1;
        try { at = player.getTime(); } catch (Throwable ignored) {}
        glog("vista: a SurfaceView não desenhou nos primeiros segundos: volta à TextureView no ponto " + at + " ms");
        try { android.content.SharedPreferences sp = getSharedPreferences(SURF_PREFS, MODE_PRIVATE); sp.edit().putInt(SURF_FAILS, sp.getInt(SURF_FAILS, 0) + 1).apply(); } catch (Throwable ignored) {}
        swapVideoView(false, "recuo");

    }

    /** a imagem real e a vista, uma linha para o comando (botão ≡ na TV) e para o registo */
    private String videoVerdict() {
        StringBuilder b = new StringBuilder();
        try {
            Engine.VideoInfo vt = player == null ? null : player.getCurrentVideoTrack();
            int w = vt == null ? 0 : vt.width, h = vt == null ? 0 : vt.height;
            View vv = videoLayout == null ? null : findVideoView(videoLayout);
            b.append("Imagem ").append(w > 0 ? w + "x" + h : "?").append(w > 0 ? (SourceRes.isNot4k(w, h) ? " (não é 4K)" : " (4K real)") : "");
            b.append(" · vista ").append(vv instanceof android.view.SurfaceView ? "SurfaceView (sem o limite de 1080p)" : vv instanceof android.view.TextureView ? "TextureView (até 1080p)" : "?");
            b.append(" · ecrã ").append(DisplayRate.describe(currentDisplayMode()));
            if (claim4k && w > 0 && SourceRes.isNot4k(w, h)) b.append(" · a fonte dizia 4K");
        } catch (Throwable t) { b.append("erro ").append(t); }
        return b.toString();
    }

    private void showVideoInfo() {
        String v = videoVerdict();
        glog("INFO4K " + v);
        noticeQuiet(v, 7000);
    }

    /** o leitor já sabe o tamanho da imagem: se a fonte dizia 4K e a imagem tem menos de 2000 px de altura (e 3000 de largura), regista-o (só no aparelho, sem endereços) */
    private void checkReal4k() {
        if (real4kDone || player == null || destroyed || isFinishing()) return;
        int w = 0, h = 0;
        try { Engine.VideoInfo vt = player.getCurrentVideoTrack(); if (vt != null) { w = vt.width; h = vt.height; } } catch (Throwable ignored) {}
        if (w <= 0 || h <= 0) { if (++real4kTries < 6) ui.postDelayed(this::checkReal4k, 1000); return; }
        long len = 0;
        try { len = player.getLength(); } catch (Throwable ignored) {}
        if (len < Video4k.REAL_MIN_MS) {   // vídeo de aviso do debrid (uns segundos) ou duração ainda desconhecida: não diz nada sobre a fonte
            if (len <= 0 && ++real4kTries < 6) { ui.postDelayed(this::checkReal4k, 1000); return; }
            real4kDone = true;
            glog("4K real: não conta (duração " + len + " ms)");
            return;
        }
        real4kDone = true;
        glog("4K real: imagem " + w + "x" + h + (claim4k ? ", a fonte dizia 4K" : ""));
        if (claim4k && SourceRes.isNot4k(w, h) && !srcKey.isEmpty()) {
            boolean changed = Not4kStore.record(this, srcKey, h);
            glog("4K real: não é 4K (" + h + " px de altura); " + (changed ? "registado: da próxima vez a fonte aparece como \"não é 4K\"" : "já estava registado"));
        }
    }

    // ---------- o motor: VLC (libVLC) ou Fire TV (Media3/ExoPlayer) ----------
    // Interruptor de teste: extra gfMotor=exo|vlc (só nos APK de teste) ou a preferência "motor" ("vlc", "exo" ou "auto" = Exo na TV e VLC no telemóvel),
    // que o dono muda no painel de legendas («Motor: Fire TV / VLC»). Por omissão nesta versão de teste: "vlc". O telemóvel usa SEMPRE o VLC.
    // Reserva: se o Exo não der (formato/descodificador, ou erro antes do 1.º quadro) o mesmo filme reabre na mesma posição com o VLC (switchEngine).
    static final String MOTOR_PREFS = "gf-player", MOTOR_KEY = "motor";
    private String motorName = "vlc";
    private boolean motorFellBack = false, engineSwitched = false, switchedRestore = false, motorFromTest = false;
    private String restoreSpuName = null, restoreAudioName = null;

    private void pickMotor() {
        String x = gx("gfMotor");
        String pref = "auto";   // por omissão: o motor da Fire TV na TV (muito menos memória no 4K), o VLC no telemóvel; o botão «Motor» do painel muda
        try { pref = getSharedPreferences(MOTOR_PREFS, MODE_PRIVATE).getString(MOTOR_KEY, "auto"); } catch (Throwable ignored) {}
        String want = x != null ? x : pref;
        if ("auto".equals(want)) want = tv ? "exo" : "vlc";
        if ("exo".equals(want) && !tv && x == null) want = "vlc";   // o telemóvel nunca usa o Exo (só um teste o pede à força)
        motorName = "exo".equals(want) ? "exo" : "vlc";
        motorFromTest = x != null;
        CrashReporter.motor = motorName;
        glog("motor: " + motorName + (x != null ? " (extra gfMotor)" : " (preferência \"" + pref + "\")") + (tv ? " | TV" : " | telemóvel"));
    }

    /** o teto do buffer do Exo nesta fonte (null com o libVLC); ver BufferPlan */
    private BufferPlan.Plan bufferPlan;
    /** o sistema pediu memória (RUNNING_LOW ou pior) em: SystemClock.elapsedRealtime, 0 = nunca. Vale 10 min: as próximas aberturas ficam nos 40 MB */
    private static volatile long memPressureAt = 0;
    private static final long PRESSURE_MS = 10 * 60_000L;

    private BufferPlan.Plan decideBuffer() {
        long avail = 0, thr = 0, total = 0;
        boolean low = false, lowRam = false;
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
            android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            avail = mi.availMem >> 20; thr = mi.threshold >> 20; total = mi.totalMem >> 20; low = mi.lowMemory;
            lowRam = am.isLowRamDevice();
        } catch (Throwable ignored) {}
        Runtime r = Runtime.getRuntime();
        long javaFree = (r.maxMemory() - (r.totalMemory() - r.freeMemory())) >> 20;
        long mp = memPressureAt;
        boolean pressure = mp > 0 && SystemClock.elapsedRealtime() - mp < PRESSURE_MS;
        long size = 0;
        try { size = getIntent().getLongExtra("gfSrcSize", 0); } catch (Throwable ignored) {}
        boolean high = BufferPlan.high(0, claim4k, size, 0);
        BufferPlan.Plan p = BufferPlan.decide(high, avail, thr, total, javaFree, low, lowRam, pressure);
        String force = gx("gfBufferMb");   // só nos testes: força o teto (comparar com os 40 MB de antes)
        if (force != null) try { int mb = Integer.parseInt(force); p = BufferPlan.forced(mb, p); } catch (Throwable ignored) {}
        glog(p.crumb() + " | livre-limiar " + (avail - thr) + " MB, total " + total + " MB, pilha Java livre " + javaFree + " MB, poucaMemoria=" + low + ", baixaRAM=" + lowRam + ", pedido=" + pressure);
        CrashReporter.crumbMem(p.crumb());
        return p;
    }

    private Engine newEngine(String m) {
        if ("exo".equals(m)) {
            try { bufferPlan = decideBuffer(); return new ExoEngine(this, netCacheMs, gx("gfTunnel") != null, gx("gfArranqueAntigo") == null, bufferPlan); }
            catch (Throwable t) { glog("motor da Fire TV não deu: não arrancou (" + t + "); volto ao VLC"); motorFellBack = true; }
        }
        motorName = "vlc";
        CrashReporter.motor = "vlc";
        VlcEngine v = new VlcEngine(this, tv, netCacheMs);
        v.prefetchKB = prefetchKB;
        return v;
    }

    /** o contentor de vídeo não é o do motor (o Exo falhou ao arrancar depois de a vista estar feita): refaz-o */
    private void fixLayoutFor(Engine e) {
        boolean exoLayout = videoLayout instanceof ExoEngine.ExoLayout;
        if (exoLayout == "exo".equals(e.name())) return;
        ViewGroup parent = (ViewGroup) videoLayout.getParent();
        int idx = parent.indexOfChild(videoLayout);
        parent.removeView(videoLayout);
        videoLayout = e.createVideoLayout(this);
        parent.addView(videoLayout, idx, match());
    }

    /** a faixa embutida com a mesma língua (e o mesmo «forçada») que a de antes, noutro motor; senão fica o alvo que havia */
    private int embeddedByName(Engine.Track[] tr, String oldName, int dflt) {
        String lk = TrackMemory.audioKey(oldName);
        boolean forced = oldName.toLowerCase(Locale.ROOT).contains("forced") || oldName.toLowerCase(Locale.ROOT).contains("forçad");
        if (tr != null && lk != null) for (Engine.Track d : tr) {
            if (d.id == -1 || !embeddedSpu.contains(d.id) || d.name == null || !lk.equals(TrackMemory.audioKey(d.name))) continue;
            String ln = d.name.toLowerCase(Locale.ROOT);
            if (forced == (ln.contains("forced") || ln.contains("forçad"))) return d.id;
        }
        return dflt;
    }

    private String trackNameOf(Engine.Track[] t, int id) { if (t != null) for (Engine.Track d : t) if (d.id == id) return d.name; return null; }

    /**
     * Troca de motor a meio do filme (a reserva automática ou o botão «Motor»): o mesmo filme, na mesma posição, com legendas baixadas, legenda e áudio repostos
     * (a recuperação de quedas faz o resto, como ao refazer uma ligação). Tudo na thread da tela; o motor velho larga-se já (o Exo) ou na fila VlcReaper (o VLC),
     * e o Exo só abre quando a fila acabou (o Fire TV Stick só tem um descodificador 4K).
     */
    private void switchEngine(String to, String why, boolean fallback) {
        if (player == null || destroyed || isFinishing() || to.equals(player.name()) || videoLayout == null || !(videoLayout.getParent() instanceof ViewGroup)) return;
        if (fallback) { if (motorFellBack) return; motorFellBack = true; }
        final Engine old = player;
        long at = 0;
        try { at = Math.max(0, old.getTime()); } catch (Throwable ignored) {}
        final boolean wasPlaying = playing;
        glog(fallback ? "motor da Fire TV não deu: " + why + "; volto ao VLC (posição " + at + " ms)" : "motor: troca " + old.name() + " -> " + to + " (" + why + ") na posição " + at + " ms");
        try { CrashReporter.crumb("motor " + old.name() + " -> " + to + ": " + why); } catch (Throwable ignored) {}
        if (wasPlaying && !rebuilding) {   // o estado a repor é o de ANTES da troca (durante a recuperação o motor novo ainda não tem faixas)
            try {
                restoreAudio = old.getAudioTrack();
                restoreSpu = old.getSpuTrack();
                restoreSpuPos = restoreSpu != -1 && isDownloaded(restoreSpu) ? downloadedPos(restoreSpu) : -1;
                restoreAudioName = trackNameOf(old.getAudioTracks(), restoreAudio);
                restoreSpuName = restoreSpuPos < 0 ? trackNameOf(old.getSpuTracks(), restoreSpu) : null;
                if (restoreSpu == -1) restoreSpu = NO_TRACK;
            } catch (Throwable th) { glog("motor: não leu as faixas: " + th); }
        }
        try { old.setListener(null); } catch (Throwable ignored) {}
        try { old.detachViews(); } catch (Throwable ignored) {}
        ViewGroup parent = (ViewGroup) videoLayout.getParent();
        int idx = parent.indexOfChild(videoLayout);
        parent.removeView(videoLayout);
        if (old.name().equals("exo")) { try { old.stop(); } catch (Throwable ignored) {} try { old.release(); } catch (Throwable ignored) {} }   // rápido e na thread da tela
        else VlcReaper.run(() -> { try { old.stop(); } catch (Throwable ignored) {} try { old.release(); } catch (Throwable ignored) {} });
        Engine ne = newEngine(to);
        player = ne;
        videoLayout = ne.createVideoLayout(this);
        parent.addView(videoLayout, idx, match());
        watchVideoLayout(videoLayout);
        surfaceMode = false; surfaceTried = false; surfaceGuard = null; voutSeen = false; voutCount = -1; real4kDone = false; real4kTries = 0;
        vlcFitSet = false; lastScaleW = -1; lastScaleH = -1; swapCaptured = false; refreshFrame = true;
        pendingEnd = null; lastBufPct = 0f;
        final boolean surfaceNow = surfaceFromStart();
        ne.attachViews(videoLayout, wantTexture());
        ne.setListener(this::onPlayerEvent);
        applySubDelay();
        if (scaleIndex != 0) ui.post(this::applyScale);
        if (rec != null) rec.reset(nowSec(), -1);
        rebuilding = wasPlaying; rebuildArmed = false; rebuildKeep = wasPlaying; restoreMs = at; engineSwitched = wasPlaying;
        buffering = true; applyChrome(); spinner.setVisibility(View.VISIBLE);
        loadingLabel.setText(Textos.t("A abrir com o " + (ne.name().equals("exo") ? "motor da Fire TV" : "VLC") + "…"));
        loadingLabel.setVisibility(View.VISIBLE);
        final long fat = at;
        final Runnable open = new Runnable() { int tries = 0; @Override public void run() {
            if (player != ne || destroyed || isFinishing()) return;
            if (VlcReaper.pending() > 0 && tries++ < 30) { ui.postDelayed(this, 100); return; }   // o VLC velho ainda larga o descodificador
            try { ne.open(url, fat, netCacheMs); ne.play(); rebuildArmed = true; if (surfaceNow) startSurfaceGuard(); glog("motor: filme aberto com o " + ne.name() + " em " + fat + " ms"); }
            catch (Throwable t) { glog("motor: não abriu: " + t); }
        } };
        open.run();
    }

    /** botão «Motor: Fire TV / VLC» do painel de legendas (só na TV): alterna, guarda a escolha e reabre o filme na mesma posição */
    private void toggleMotor() {
        if (player == null) return;
        String to = "exo".equals(player.name()) ? "vlc" : "exo";
        try { getSharedPreferences(MOTOR_PREFS, MODE_PRIVATE).edit().putString(MOTOR_KEY, to).apply(); } catch (Throwable ignored) {}
        motorFellBack = false;
        closeSubPanel();
        switchEngine(to, "escolha no painel de legendas", false);
        noticeQuiet("Motor: " + ("exo".equals(to) ? "Fire TV" : "VLC"), 3000);
    }

    // ---------- eventos do motor ----------
    private void onPlayerEvent(Engine.Event event) {
        if (player == null || destroyed) return;   // evento que chegou depois de fechar a tela
        switch (event.type) {
            case Engine.Event.Playing:
                if (!perfPlaying) { perfPlaying = true; perf("evento Playing"); }
                if (rebuilding && rebuildArmed) { rebuilding = false; rebuildArmed = false; rec.rebuilt(nowSec()); ui.post(this::seekAfterRebuild); ui.postDelayed(this::restoreAfterRebuild, 800); }
                pendingEnd = null;
                if (rateHold && !rateFrozen) { rateFrozen = true; try { player.pause(); } catch (Throwable ignored) {} }   // a TV está a trocar de modo: espera em pausa
                if (!rateHold) {
                    spinner.setVisibility(View.GONE);
                    loadingLabel.setVisibility(View.GONE);
                }
                buffering = false;
                if (tv && !rateTried && matchRateOn()) ui.post(() -> maybeMatchRate("play"));
                applyChrome();
                if (loading) ui.postDelayed(this::endLoading, 1500); // se o primeiro quadro não avisar (só áudio), libera mesmo assim
                playButton.setIcon(PlayerUi.Icon.PAUSE);
                if (lifecyclePaused && !rateHold) {   // o filme acabou de (re)abrir com a app já fora do ecrã: não toca em segundo plano; continua ao voltar
                    resumeOnReturn = !pausedByUser;
                    glog("ciclo: começou a tocar com o ecrã em segundo plano: pausa até voltar");
                    try { player.pause(); } catch (Throwable ignored) {}
                } else {
                    pausedByUser = false; focusPaused = false; holdScreen();
                    requestAudioFocus();
                }
                if (!resumeDone) resume();
                if (!playing) { playing = true; ui.postDelayed(this::attachReadySubs, 1500); selectEmbeddedPortugueseLater(); ovTestScript(); ui.postDelayed(this::restoreAudioMemory, 2000); ui.postDelayed(this::restoreAudioMemory, 6000); ui.postDelayed(this::restoreSubKind, 1200); ui.postDelayed(this::audioDeLang, 2800); ui.postDelayed(this::audioDeLang, 6800); }
                scheduleHide();
                break;
            case Engine.Event.ESAdded:
                if (tv && !rateTried && matchRateOn()) ui.post(() -> maybeMatchRate("faixa"));   // os quadros/s da faixa, antes do 1.º quadro
                break;
            case Engine.Event.Vout:
                voutCount = event.getVoutCount();
                if (voutCount > 0) { voutSeen = true; if (!real4kDone) ui.postDelayed(this::checkReal4k, 1200); if (tv && !surfaceTried) ui.postDelayed(() -> maybeSurface(true), 300); }   // 4K ou HDR: a troca de vista só depois do 1.º quadro (a meio da abertura da saída de vídeo o libVLC não a refaz)
                if (!perfVout && event.getVoutCount() > 0) { perfVout = true; perf("primeiro quadro (Vout)"); }
                glog("ciclo: evento Vout, saídas=" + event.getVoutCount());
                if (refreshFrame && event.getVoutCount() > 0) ui.postDelayed(this::refreshFrameNow, 400);
                if (loading && playing && !rateHold) ui.post(this::endLoading);
                if (tv && event.getVoutCount() > 0 && !rateTried && matchRateOn()) ui.post(() -> maybeMatchRate("quadro"));   // só se os quadros/s não se souberam antes do 1.º quadro
                if (scaleIndex != 0) ui.post(this::applyScale);
                if (controlsShown) ui.post(() -> raiseSubs(true));
                break;
            case Engine.Event.Paused:
                playButton.setIcon(PlayerUi.Icon.PLAY);
                savePosition(true);
                holdScreen();
                break;
            case Engine.Event.Buffering:
                boolean buf = event.getBuffering() < 100f;
                if (!buf) lastBufEnd = SystemClock.uptimeMillis();   // só a sonda de testes lê isto
                if (buf && !buffering && perfTime) { perfRebuf++; perf("parou para encher o buffer #" + perfRebuf + " (tempo do filme " + player.getTime() + " ms)"); }
                // a barra do buffer andando para a frente = ligação lenta mas viva (não é queda): o vigia não refaz a ligação por isso
                if (rec != null && event.getBuffering() > lastBufPct) rec.alive(nowSec());
                lastBufPct = event.getBuffering();
                spinner.setVisibility(buf || seekSpinning ? View.VISIBLE : View.GONE);
                loadingLabel.setVisibility(buf ? View.VISIBLE : View.GONE);
                buffering = buf;
                applyChrome();
                if (buf) loadingLabel.setText(Textos.t(String.format(Locale.ROOT, "A carregar %d%%", (int) event.getBuffering())));
                break;
            case Engine.Event.LengthChanged:
                lengthLabel.setText(format(player.getLength()));
                seek.setSeekable(player.getLength() > 0);
                break;
            case Engine.Event.TimeChanged:
                long t = player.getTime(), len = player.getLength();
                if (!perfTime && t > 0) { perfTime = true; slowGraceUntil = SystemClock.uptimeMillis() + 10_000; perf("tempo a andar (" + t + " ms)"); maybeReportStart(t); }
                if (!perfPoint && perfTime && !buffering && t >= (perfWant > 0 ? perfWant + 1000 : 1)) { perfPoint = true; perf("a andar no ponto certo (" + t + " ms)"); }   // numa retomada o motor já diz t=ponto antes de ter os dados do salto: só conta quando o tempo avançou 1 s
                if (gx("gfStartMs") != null && SystemClock.uptimeMillis() - perfT0 < 20_000) perf("t=" + t + (buffering ? " a encher" : ""));
                if (len > 0) seek.setSeekable(true);
                long nowT = SystemClock.uptimeMillis();
                if (seeker.onTime(t, nowT)) seekLanded();
                boolean hold = seeker.holdsUi(nowT) || nowT < seekHoldUntil;
                if (!userSeeking && len > 0 && !hold) seek.setProgress(t / (float) len);
                if (!userSeeking && !hold) timeLabel.setText(format(t));
                if (len > 0) lengthLabel.setText(format(len));
                savePosition(false);
                break;
            case Engine.Event.EndReached:
                // "terminou" a meio do filme = a ligação fechou (debrid/servidor): o vigia refaz a ligação; só o fim de verdade fecha o player
                if (rebuilding || gaveUpShown) break;
                glog("recuperação: EndReached em " + player.getTime() + " ms de " + player.getLength() + " ms");
                pendingEnd = PlayerRecovery.State.ENDED;
                ui.post(recoveryTick);
                break;
            case Engine.Event.EncounteredError:
                if (event.fallbackWorthy && "exo".equals(player.name())) {   // formato/descodificador que o motor da Fire TV não tem: o mesmo filme, na mesma posição, com o VLC
                    final String why = event.why;
                    ui.post(() -> switchEngine("vlc", why, true));
                    break;
                }
                if (surfaceGuard != null) surfaceGuard.error();   // a SurfaceView acabou de entrar: recua para a TextureView (a recuperação segue o seu caminho)
                if (rebuilding || gaveUpShown) break;
                glog("recuperação: erro do " + (player.name().equals("exo") ? "motor Exo (" + event.why + ")" : "libVLC") + " em " + player.getTime() + " ms");
                pendingEnd = PlayerRecovery.State.ERROR;
                ui.post(recoveryTick);
                break;
            default:
                break;
        }
    }

    // ---------- recuperação de quedas (equivalente ao vigia do Mac: PlayerRecovery.swift) ----------
    // O libVLC 3 não tem tempo-limite de leitura no HTTP: com a ligação do debrid/servidor "pendurada" o filme ficava parado (ou o libVLC dizia
    // "terminou" / dava erro e o app FECHAVA o player e marcava o filme como visto). Agora o vigia (PlayerRecovery, testado na JVM) tenta, em escada,
    // play (6 s), pedir de novo a posição (12 s) e refazer o Media na mesma posição (20 s), com limite de tentativas; refazer repõe legendas,
    // faixa de áudio e atraso.
    private PlayerRecovery rec;
    private PlayerFlow flow;
    private volatile boolean destroyed = false;
    private boolean closeSync = false;
    private boolean rebuilding = false, rebuildArmed = false, rebuildKeep = false, gaveUpShown = false, pausedByUser = false, lifecyclePaused = false;
    private PlayerRecovery.State pendingEnd = null;
    private float lastBufPct = 0f;
    private long lastGoodMs = 0, restoreMs = -1, lastEndPos = -1;
    private int restoreAudio = NO_TRACK, restoreSpu = NO_TRACK, restoreSpuPos = -1, rebuildGen = 0;
    // as chamadas do libVLC que podem bloquear (stop com a ligação pendurada, release) correm SEMPRE na fila única do processo (VlcReaper), nunca na
    // thread da tela, e um player novo espera pelo fim das anteriores antes de criar o LibVLC (ver onCreate)

    private static double nowSec() { return SystemClock.elapsedRealtime() / 1000.0; }

    private final Runnable recoveryTick = new Runnable() {
        @Override public void run() {
            ui.removeCallbacks(this);
            if (player == null || destroyed || isFinishing() || rec == null) return;
            try { recoveryStep(); } catch (Throwable t) { glog("recuperação: " + t); }
            if (!destroyed && player != null) ui.postDelayed(this, 500);
        }
    };

    // ---------- «Saltar abertura» (IntroStore, achada ao preparar este episódio no anterior) ----------
    private SkipIntroButton skipIntro;
    private long introLookAt = 0;

    private long[] introHeard;
    private boolean fileChaptersAsked;

    private void introTick(long t) {
        if (metaId == null || !"series".equals(metaType) && metaId.indexOf(':') < 0) return;   // só episódios: num filme a abertura faz parte do filme
        long now = SystemClock.uptimeMillis();
        if (now >= introLookAt) {
            introLookAt = now + 5_000;
            if (introHeard == null) introHeard = IntroStore.range(this, metaId);
            askFileChapters();
            long[][] m = SkipMarks.of(flowChapterNames(), flowChapterStarts(), player.getLength(), introHeard);
            if (!java.util.Arrays.equals(m[0], skipIntro.recap)) { skipIntro.recap = m[0]; if (m[0] != null) glog("resumo deste episódio: " + m[0][0] / 1000 + "-" + m[0][1] / 1000 + " s"); }
            if (!java.util.Arrays.equals(m[1], skipIntro.intro)) { skipIntro.intro = m[1]; if (m[1] != null) glog("abertura deste episódio: " + m[1][0] / 1000 + "-" + m[1][1] / 1000 + " s (" + (m[1] == introHeard ? "som" : "capítulo") + ")"); }
        }
        boolean want = skipIntro.wanted(t) && (flow == null || !flow.cardShown()) && !subPanelOpen;
        if (want != skipIntro.isUp()) {
            skipIntro.setVisibility(want ? View.VISIBLE : View.GONE);
            if (want) glog("botão «" + skipIntro.getText() + "» à vista");
        }
    }

    private void doSkipIntro() {
        if (skipIntro == null || skipIntro.now == null || player == null) return;
        long to = skipIntro.take();
        skipIntro.setVisibility(View.GONE);
        glog("saltar abertura/resumo: " + player.getTime() / 1000 + " s -> " + to / 1000 + " s");
        userSetTime(to);
    }

    /** os capítulos lidos do ficheiro, para o motor que não os dá (Fire TV); uma vez, em segundo plano, com o filme já a andar */
    private volatile Engine.Chapter[] fileChapters;
    private void askFileChapters() {
        if (fileChaptersAsked || !(player instanceof ExoEngine) || buffering || !playing) return;
        fileChaptersAsked = true;
        final String u = url;
        Thread th = new Thread(() -> {
            EmbeddedSubs.Src s = EmbeddedSubs.source(u);
            if (s == null) return;
            try {
                Object[] r = EmbeddedSubs.chapters(s);
                if (r == null) return;
                String[] n = (String[]) r[0]; long[] st = (long[]) r[1];
                Engine.Chapter[] c = new Engine.Chapter[n.length];
                for (int i = 0; i < c.length; i++) { c[i] = new Engine.Chapter(); c[i].name = n[i]; c[i].timeOffset = st[i]; }
                fileChapters = c;
                ui.post(() -> { flowChaptersAt = -1; introLookAt = 0; glog("capítulos lidos do ficheiro: " + n.length); });
            } catch (Throwable ignored) {} finally { s.close(); }
        }, "gf-capitulos");
        th.setDaemon(true);
        th.start();
    }

    private void recoveryStep() {
        long t = player.getTime(), len = player.getLength();
        if (pendingEnd == null && !rebuilding && t > 0) lastGoodMs = t;
        if (flow != null && !rebuilding && !gaveUpShown && pendingEnd == null && t > 0) flow.tick(t, len, pausedByUser || lifecyclePaused || rateHold);
        if (skipIntro != null && t > 0 && !rebuilding) introTick(t);
        long use = (pendingEnd != null || t <= 0) && lastGoodMs > 0 ? lastGoodMs : t;
        PlayerRecovery.State st = pendingEnd != null ? pendingEnd : PlayerRecovery.State.PLAYING;
        PlayerRecovery.Action a = rec.observe(nowSec(), use, len, st, playing, pausedByUser || lifecyclePaused || gaveUpShown || rateHold);
        switch (a.kind) {
            case RESUME:
                glog("recuperação: " + a + " -> play");
                noticeQuiet("Ligação lenta: a tentar de novo…", 5000);
                player.play();
                probeSource(a.posMs);
                break;
            case RESEEK:
                glog("recuperação: " + a + " -> pede a posição de novo");
                player.setTime(a.posMs);
                break;
            case REBUILD:
                // fim "falso" repetido no mesmo ponto, perto do fim: é o fim de verdade (duração do arquivo mal declarada), não uma queda
                if (pendingEnd == PlayerRecovery.State.ENDED && lastEndPos >= 0 && Math.abs(a.posMs - lastEndPos) < 5000 && len > 0 && len - a.posMs < Math.max(180000, len / 25)) {
                    glog("recuperação: o fim repetiu no mesmo ponto (" + a.posMs + " ms de " + len + " ms): fim de verdade");
                    finishFilm();
                    return;
                }
                if (pendingEnd == PlayerRecovery.State.ENDED) lastEndPos = a.posMs;
                probeSource(a.posMs);
                startRebuild(a.posMs, a.why);
                break;
            case FINISH:
                glog("recuperação: fim do filme em " + use + " ms de " + len + " ms");
                finishFilm();
                break;
            case GIVE_UP:
                giveUp(a.why);
                break;
            default: break;
        }
    }

    private void finishFilm() {
        if (ended) return;
        if (flow != null && flow.noticePending()) { glog("fim do vídeo curto: à espera do veredito do ficheiro de aviso"); return; }
        if (flow != null && flow.onEnded()) return;   // série com próximo episódio: passa para ele em vez de fechar
        ended = true;
        long len = player == null ? 0 : player.getLength();
        if (noticeShown || flow != null && flow.shortUndecided(len)) { glog("fim de um vídeo de aviso: o título não fica como visto"); finish(); return; }
        if (metaId == null) clearPosition();
        else reportSession(len, len, true);
        finish();
    }

    private String giveUpWhy = "";
    private boolean noticeShown;

    /** v4/B2: o ficheiro que toca é um vídeo de aviso (mais curto do que o título): a mensagem do fim passa a dizê-lo e o fim do vídeo não o marca como visto */
    void noticeFile() { noticeShown = true; giveUpWhy = "ficheiro de aviso"; }

    // ---- fonte morta de vez: renova o link uma vez e, se não der, passa logo à fonte de reserva (sem esperar a escada inteira) ----
    private boolean probing;
    private long renewedAtGood = -1_000_000;
    private long deadProbeAt;

    /** quando a reprodução pára: pergunta ao servidor (fora da thread da tela) se o link está morto; só vale a pena havendo addons para renovar/trocar */
    private void probeSource(final long posMs) {
        if (probing || destroyed || gaveUpShown || flow == null || !flow.canFallback()) return;
        long nowMs = SystemClock.elapsedRealtime();
        if (nowMs - deadProbeAt < 4000) return;
        deadProbeAt = nowMs;
        probing = true;
        final String u = url, had = flow.current().url;
        final long tAt = player == null ? 0 : player.getTime();
        Thread th = new Thread(() -> {
            final StringBuilder why = new StringBuilder();
            final DeadLinkProbe.R r = DeadLinkProbe.check(u, 3000, why);
            ui.post(() -> {
                probing = false;
                if (destroyed || gaveUpShown || player == null || r != DeadLinkProbe.R.DEAD) return;
                long t2 = player.getTime();
                if (t2 > tAt + 1500 && player.isPlaying()) return;   // voltou a andar sozinho
                if (!had.equals(flow.current().url)) return;   // morto era o link antigo: a ligação refeita já trouxe o novo
                deadSource(posMs, why.toString());
            });
        }, "gf-sonda");
        th.setDaemon(true);
        th.start();
    }

    private void deadSource(final long posMs, String why) {
        glog("recuperação: a fonte está morta (" + why + ") em " + posMs + " ms");
        final boolean mayRenew = lastGoodMs > renewedAtGood + 60_000;
        if (!mayRenew || flow == null) { giveUp("fonte morta (" + why + ")"); return; }
        renewedAtGood = lastGoodMs;
        noticeQuiet("Ligação caída: a renovar…", 2000);
        Thread th = new Thread(() -> {
            String fresh = null;
            try { fresh = flow.renewNow(); } catch (Throwable t) { glog("recuperação: renovar: " + t); }
            if (fresh != null && DeadLinkProbe.check(fresh, 3000, null) == DeadLinkProbe.R.DEAD) fresh = null;
            final String f = fresh;
            ui.post(() -> {
                if (destroyed || gaveUpShown) return;
                if (f == null) { giveUp("fonte morta (" + why + "), sem link novo"); return; }
                if (f.equals(url)) return;   // a ligação refeita já o abriu
                url = f;
                noticeQuiet("Ligação renovada ✓", 2000);
                startRebuild(posMs, "link renovado");
            });
        }, "gf-renova");
        th.setDaemon(true);
        th.start();
    }

    /** o ponto a levar para a outra fonte: o último bom; se o filme ainda não chegou ao ponto da retoma, é esse que vale (senão recomeçava do princípio) */
    private long keepPoint() {
        if (resumeTarget > 0) return resumeTarget;
        return lastGoodMs > 0 ? lastGoodMs : Math.max(0, startMs);
    }

    private void giveUp(String why) {
        glog("recuperação: desistiu: " + why);
        giveUpWhy = why;
        gaveUpShown = true; rebuilding = false; pendingEnd = null;
        // antes de desistir: a próxima fonte da mesma qualidade, na mesma posição (limite de trocas; nunca em ciclo)
        if (flow != null && flow.onGiveUp(keepPoint())) {
            loading = false; buffering = true;
            spinner.setVisibility(View.VISIBLE);
            loadingLabel.setText(Textos.t("A procurar outra fonte…"));
            loadingLabel.setVisibility(View.VISIBLE);
            applyChrome();
            return;
        }
        giveUpFinal(why);
    }

    /** sem fonte de reserva: a mensagem de sempre */
    void flowNoFallback() { giveUpFinal(giveUpWhy); }

    private void giveUpFinal(String why) {
        gaveUpShown = true; rebuilding = false; pendingEnd = null;
        loading = false; buffering = false;
        spinner.setVisibility(View.GONE);
        loadingLabel.setVisibility(View.GONE);
        applyChrome();
        // a posição boa mais recente fica guardada (o Continuar assistindo volta daqui; o filme NÃO é marcado como visto)
        long len = 0;
        try { len = player.getLength(); } catch (Throwable ignored) {}
        if (lastGoodMs > 0 && !noticeShown) { if (metaId == null) prefs().edit().putLong(key(), lastGoodMs).apply(); else reportSession(lastGoodMs, len, false); }
        messageLabel.setText(Textos.t(offline ? "Não foi possível abrir este vídeo transferido.\nApaga-o e transfere-o outra vez." : noticeShown ? "Esta fonte é um vídeo de aviso, não o filme.\nToque em voltar e escolha outra fonte." : "A ligação ao vídeo caiu e não voltou.\nToque em voltar e escolha outra fonte."));
        messageLabel.setVisibility(View.VISIBLE);
        setControlsVisible(true);
        if (!noticeShown) CrashReporter.event("PLAYER_QUEDA_SEM_RECUPERACAO", "A recuperação desistiu: " + why + "\nposição=" + lastGoodMs + " de " + len);
    }

    private int downloadedPos(int trackId) {
        Engine.Track[] all = player.getSpuTracks();
        int n = 0;
        if (all != null) for (Engine.Track d : all) {
            if (d.id == -1 || !isDownloaded(d.id)) continue;
            if (d.id == trackId) return n;
            n++;
        }
        return -1;
    }

    private void startRebuild(long posMs, String why) {
        if (offline) { java.io.File f = LocalSubs.file(url); if (f != null && !f.isFile()) { giveUp("o ficheiro transferido já não existe"); return; } }
        LinkCache.drop(url);   // o destino guardado pode ter expirado
        glog("recuperação: refazendo a ligação na posição " + posMs + " ms: " + why);
        if (playing && !offline) noticeQuiet("Ligação perdida: a reconectar…", 6000);
        final boolean keep = playing;
        if (keep && !rebuilding) {   // o estado a repor é o de ANTES da queda (durante o segundo refazer o player novo ainda não tem faixas)
            try {
                restoreAudio = player.getAudioTrack();
                restoreSpu = player.getSpuTrack();
                restoreSpuPos = restoreSpu != -1 && isDownloaded(restoreSpu) ? downloadedPos(restoreSpu) : -1;
            } catch (Throwable th) { glog("recuperação: não leu as faixas: " + th); }
        }
        rebuilding = true; rebuildArmed = false; rebuildKeep = keep; pendingEnd = null; restoreMs = posMs;
        buffering = true; applyChrome();
        spinner.setVisibility(View.VISIBLE);
        loadingLabel.setText(Textos.t(offline ? "A carregar…" : "A reconectar…"));
        loadingLabel.setVisibility(View.VISIBLE);
        rec.rebuilt(nowSec());
        final Engine p = player;
        final int gen = ++rebuildGen;
        // o stop() espera a thread de leitura do libVLC, que pode estar presa na ligação pendurada: fora da thread da tela
        final int rbCount = rec.rebuildCount();
        VlcReaper.run(() -> {
            try { p.stop(); } catch (Throwable th) { glog("recuperação: stop: " + th); }
            // o link do debrid pode ter expirado: pede o link do mesmo arquivo de novo ao addon em vez de refazer o mesmo link morto
            // (pedido de rede: numa thread à parte, para não prender a fila do libVLC se o addon demorar)
            Thread net = new Thread(() -> {
            String fresh = null;
            try { if (flow != null) fresh = flow.refreshedUrl(rbCount, why); } catch (Throwable th) { glog("recuperação: link novo: " + th); }
            final String freshUrl = fresh;
            ui.post(() -> {
                if (destroyed || player != p || gen != rebuildGen || gaveUpShown) return;
                try {
                    if (freshUrl != null) { url = freshUrl; noticeQuiet("Ligação renovada ✓", 2000); }
                    p.open(url, keep ? posMs : 0, netCacheMs);
                    p.play();
                    rebuildArmed = true;
                    glog("recuperação: Media novo aberto" + (keep ? " em " + posMs + " ms" : " (abertura de novo)"));
                } catch (Throwable th) { glog("recuperação: não abriu o Media novo: " + th); }
            });
            }, "gf-renova");
            net.setDaemon(true);
            net.start();
        });
    }

    /** o Media novo começou a tocar: se ainda não está na posição de antes da queda (o ":start-time" nem sempre vale por HTTP), vai para lá já */
    private void seekAfterRebuild() {
        if (player == null || destroyed || !rebuildKeep) return;
        try {
            long t = player.getTime();
            if (restoreMs > 1000 && Math.abs(t - restoreMs) > 15_000) { glog("recuperação: o Media novo está em " + t + " ms; indo para " + restoreMs + " ms"); player.setTime(restoreMs); }
        } catch (Throwable th) { glog("recuperação: posição: " + th); }
    }

    /** o Media novo tocou: confere a posição, liga de novo as legendas baixadas (na mesma ordem) e repõe legenda ativa, áudio e atraso */
    private void restoreAfterRebuild() {
        if (player == null || destroyed || !rebuildKeep) return;
        try {
            long t = player.getTime();
            if (restoreMs > 1000 && Math.abs(t - restoreMs) > 15_000) { glog("recuperação: posição " + t + " ms; indo para " + restoreMs + " ms"); player.setTime(restoreMs); }
            if (engineSwitched) {   // os ids das faixas embutidas são os do motor novo: lê-os antes de juntar as legendas baixadas
                engineSwitched = false;
                Engine.Track[] t0 = player.getSpuTracks();
                if (embeddedKnown && t0 != null) { embeddedSpu.clear(); for (Engine.Track d : t0) embeddedSpu.add(d.id); embeddedPtId = findEmbeddedPt(t0, attached.isEmpty()); embeddedOtherId = findEmbeddedOther(subLang, t0, attached.isEmpty()); }
                glog("motor trocado: faixas embutidas do " + player.name() + ": " + (t0 == null ? "?" : java.util.Arrays.toString(t0)));
                switchedRestore = true;
            }
            // as legendas baixadas que este filme já tem (o carregamento normal pode tê-las juntado depois de reabrir): só junta as que faltam.
            // Antes juntava sempre todas e, se o carregamento também as juntava, ficavam a dobrar (o VLC não apaga faixas: a memória crescia até a TV fechar a app)
            int have = 0;
            Engine.Track[] now = player.getSpuTracks();
            if (now != null) for (Engine.Track d : now) if (d.id != -1 && d.name != null && d.name.contains("app-")) have++;
            if (have > 0) glog("recuperação: o filme já tem " + have + " legenda(s) baixada(s) de " + attached.size() + ": só junto as que faltam");
            for (int k = have; k < attached.size(); k++) { SubtitleSync.Cand c = attached.get(k); try { if (c.uri != null) player.addSlave(0, c.uri, false); } catch (Throwable th) { glog("recuperação: legenda: " + th); } }
            lastSyncKey = "\0";
            ui.postDelayed(() -> restoreTracks(30), 300);
        } catch (Throwable th) { glog("recuperação: repor: " + th); }
    }

    private void restoreTracks(int tries) {
        if (player == null || destroyed) return;
        try {
            Engine.Track[] tr = player.getSpuTracks();
            ArrayList<Integer> dl = new ArrayList<>();
            if (tr != null) for (Engine.Track d : tr) if (d.id != -1 && !embeddedSpu.contains(d.id)) dl.add(d.id);
            if (dl.size() < attached.size() && tries > 0) { ui.postDelayed(() -> restoreTracks(tries - 1), 250); return; }
            for (Object[] e : embVirtual.values()) { int k = attached.indexOf((SubtitleSync.Cand) e[0]); if (k >= 0 && k < dl.size()) e[1] = dl.get(k); }
            int target = player.getSpuTrack();
            if (restoreSpuPos >= 0 && restoreSpuPos < dl.size()) target = dl.get(restoreSpuPos);
            else if (restoreSpu == -1) target = -1;
            else if (switchedRestore && restoreSpuName != null && restoreSpu != NO_TRACK && restoreSpuPos < 0) target = embeddedByName(tr, restoreSpuName, target);   // outro motor: as faixas embutidas têm ids outros; vale a língua
            else if (restoreSpu != NO_TRACK && restoreSpuPos < 0 && trackExists(restoreSpu)) target = restoreSpu;
            if (target != player.getSpuTrack()) player.setSpuTrack(target);
            panelTrack = target;
            lastSyncKey = "\0";
            syncDelayToTrack(target);
            Engine.Track[] au = player.getAudioTracks();
            if (switchedRestore && restoreAudioName != null && au != null) {   // outro motor: a língua da faixa de áudio de antes
                String lk = TrackMemory.audioKey(restoreAudioName);
                for (Engine.Track d : au) if (d.id != -1 && lk != null && lk.equals(TrackMemory.audioKey(d.name))) { if (player.getAudioTrack() != d.id) player.setAudioTrack(d.id); break; }
                switchedRestore = false; restoreAudioName = null; restoreSpuName = null;
            }
            else if (restoreAudio != NO_TRACK && au != null) for (Engine.Track d : au) if (d.id == restoreAudio) { if (player.getAudioTrack() != restoreAudio) player.setAudioTrack(restoreAudio); break; }
            glog("recuperação: reposto: legenda " + target + " (" + dl.size() + " baixadas), áudio " + player.getAudioTrack() + ", atraso " + subDelayMs + " ms, posição " + player.getTime() + " ms");
        } catch (Throwable th) { glog("recuperação: repor faixas: " + th); }
    }

    // ---------- «Esta fonte está lenta» (a lógica pura está em SlowSource) ----------
    private SlowCard slowCard;
    private final SlowSource.Detector slowDet = new SlowSource.Detector();
    private long slowGraceUntil = 0, bufSinceMs = 0, slowHideAt = 0;
    private SlowSource.Choice slowPick;
    private boolean slowShownOnce = false, slowSwapped = false;
    private int slowN = 0;
    // download medido (Engine.readBytes): total e só durante as paragens, para a linha «rede:»
    private long dlLast = -1, dlLastAt = 0, dlTotalBytes = 0, dlStallBytes = 0;
    private double dlTotalS = 0, dlStallS = 0;
    private int dlStuckSteps = 0;

    private final Runnable slowTick = new Runnable() {
        @Override public void run() {
            if (destroyed || handedOff) return;
            try { slowStep(); } catch (Throwable ignored) {}
            ui.postDelayed(this, 500);
        }
    };

    private void slowStep() {
        if (player == null) return;
        long now = SystemClock.uptimeMillis();
        if (slowCard != null && slowCard.isUp() && now >= slowHideAt) hideSlow("ignorado");
        boolean b = buffering;
        if (b) { if (bufSinceMs == 0) bufSinceMs = now; } else bufSinceMs = 0;
        // parado = a carregar há mais de ~1,2 s (como o Mac); nunca no arranque, logo a seguir a um salto, em pausa ou a refazer a ligação
        boolean stalled = b && bufSinceMs > 0 && now - bufSinceMs >= 1200;
        boolean ignore = !perfTime || loading || seekSpinning || now < slowGraceUntil || pausedByUser || lifecyclePaused || rateHold || rebuilding || resumeTarget >= 0;
        if (stalled && !ignore) dlStuckSteps++;
        if (++slowN % 4 == 0) sampleDownload();
        if (slowDet.tick(now / 1000.0, stalled, ignore)) showSlow();
    }

    /** de 2 em 2 s: bytes lidos desde a última amostra, no total e (se o intervalo foi sobretudo parado) à parte, para medir a ligação */
    private void sampleDownload() {
        long b = -1;
        try { b = player == null ? -1 : player.readBytes(); } catch (Throwable ignored) {}
        long now = SystemClock.uptimeMillis();
        int stuck = dlStuckSteps;
        dlStuckSteps = 0;
        if (b < 0) return;
        if (dlLast >= 0 && now > dlLastAt) {
            long db = b - dlLast;
            if (db < 0) db = dlLast > 3L << 30 ? db + (1L << 32) : b;   // o contador do libVLC é de 32 bits (deu a volta); se estava longe do fim, o filme foi reaberto e contou de novo
            double dt = (now - dlLastAt) / 1000.0;
            dlTotalBytes += db; dlTotalS += dt;
            if (stuck >= 3) { dlStallBytes += db; dlStallS += dt; }
        }
        dlLast = b; dlLastAt = now;
    }

    /** download medido em Mbps: durante as paragens (a ligação a limitar) se houve ≥ 4 s delas; senão a média de tudo; 0 = não se sabe */
    private double downloadMbps() {
        if (dlStallS >= 4) return dlStallBytes * 8.0 / dlStallS / 1_000_000.0;
        if (dlTotalS >= 10) return dlTotalBytes * 8.0 / dlTotalS / 1_000_000.0;
        return 0;
    }

    /** «rede: ficheiro=58,3 GB debito_video=62 Mbps download=35 Mbps paragens=10 parado_s=31 → …»: só números, nada de endereços */
    /** «buffer=96 MB (4K, livre 820 MB) | pico_pss=412 MB …» (Exo) ou «buffer_ms=3000 | pico_pss=…» (libVLC): para ver nos relatórios reais se o teto chegou e se houve memória cheia */
    private String bufferLine() {
        String b = bufferPlan != null && "exo".equals(motorName) ? "buffer=" + bufferPlan.mb + " MB (" + bufferPlan.why + ")" : "buffer_ms=" + netCacheMs;
        return b + " | " + peak.text() + " | " + App.trimSummary();
    }

    private final MemPeak peak = new MemPeak();
    private volatile boolean peakRun = false;

    /** amostra o PSS do processo de 10 em 10 s enquanto o leitor está aberto (thread própria, prioridade mínima; ler o PSS custa uns ms) */
    private void startPeakSampler() {
        if (peakRun) return;
        peakRun = true;
        Thread th = new Thread(() -> {
            long lastLog = 0;
            while (peakRun && !destroyed) {
                try {
                    android.os.Debug.MemoryInfo mi = new android.os.Debug.MemoryInfo();
                    android.os.Debug.getMemoryInfo(mi);
                    long pss = mi.getTotalPss() >> 10, nat = android.os.Debug.getNativeHeapAllocatedSize() >> 20;
                    long at = -1; try { Engine e = player; if (e != null) at = e.getTime(); } catch (Throwable ignored) {}
                    peak.add(pss, nat, at);
                    long now = SystemClock.elapsedRealtime();
                    if (now - lastLog >= 60_000) { lastLog = now; glog("memória do filme: pss=" + pss + " MB nativo=" + nat + " MB | " + peak.text()); }
                } catch (Throwable ignored) {}
                try { Thread.sleep(10_000); } catch (InterruptedException e) { return; }
            }
        }, "gf-mem-pico");
        th.setPriority(Thread.MIN_PRIORITY);
        th.setDaemon(true);
        th.start();
    }

    private String redeLine() {
        long len = 0; int w = 0, h = 0;
        try { len = player == null ? 0 : player.getLength(); Engine.VideoInfo v = player == null ? null : player.getCurrentVideoTrack(); if (v != null) { w = v.width; h = v.height; } } catch (Throwable ignored) {}
        return SlowSource.redeLine(flow == null ? 0 : flow.current().size, len, w, h, downloadMbps(), slowDet.stopsTotal(), slowDet.stalledTotalS());
    }

    private void showSlow() {
        if (destroyed || handedOff || ended || flow == null || slowCard == null || metaId == null || slowCard.isUp()) return;
        int w = 0, h = 0;
        try { Engine.VideoInfo v = player.getCurrentVideoTrack(); if (v != null) { w = v.width; h = v.height; } } catch (Throwable ignored) {}
        glog("FONTE_LENTA paragens=" + slowDet.stopsTotal() + " parado_s=" + slowDet.stalledTotalS() + " video=" + w + "x" + h + " trocou=nao (aviso)");
        slowShownOnce = true;
        flow.findLighter(p -> {
            if (destroyed || handedOff || ended) return;
            slowPick = p;
            slowCard.setSwapText(SlowSource.buttonText(p, flow.current() == null ? 0 : EpisodeFlow.heightOf(flow.current())));
            slowCard.show();
            slowHideAt = SystemClock.uptimeMillis() + SlowSource.SHOW_MS;
        });
    }

    private void hideSlow(String why) {
        if (slowCard == null || !slowCard.isUp()) return;
        slowCard.hide();
        glog("FONTE_LENTA " + why + " trocou=" + (slowSwapped ? "sim" : "nao"));
    }

    private void slowSwapTapped() {
        if (slowCard == null || !slowCard.isUp() || handedOff || ended) return;
        slowCard.hide();
        slowSwapped = true;
        int w = 0, h = 0;
        try { Engine.VideoInfo v = player.getCurrentVideoTrack(); if (v != null) { w = v.width; h = v.height; } } catch (Throwable ignored) {}
        glog("FONTE_LENTA paragens=" + slowDet.stopsTotal() + " parado_s=" + slowDet.stalledTotalS() + " video=" + w + "x" + h + " trocou=sim (" + SlowSource.reportText(slowPick, flow.current() == null ? 0 : EpisodeFlow.heightOf(flow.current())) + ")");
        if (slowPick != null && slowPick.src != null && flow.swapTo(slowPick.src, flowPosMs())) return;
        slowSwapped = true;
        try { savePosition(true); } catch (Throwable ignored) {}   // «Escolher outra fonte» a meio não marca o filme como visto: guarda o ponto
        openSamePicker();
    }

    /** só nos testes (gfRx, cmd lenta): faz aparecer o aviso já, como se a deteção tivesse disparado */
    void testShowSlow() { showSlow(); }

    // ---------- próximo episódio e fonte de reserva (a lógica está em PlayerFlow / EpisodeFlow) ----------
    long flowLastCueEnd() {
        SubtitleSync.Cand on = ovCand;
        long mine = on != null ? on.speechEnd() : 0;
        ArrayList<Long> others = new ArrayList<>();
        for (SubtitleSync.Cand c : new ArrayList<>(attached)) if (c != null && c != on && c != enCand) others.add(c.speechEnd());
        return SubtitleText.agreedEnd(mine > 0 ? mine + subDelayMs : 0, others);
    }
    boolean flowUserPaused() { return pausedByUser || lifecyclePaused; }
    void flowNotice(String s) { noticeQuiet(s, 2000); }
    int flowUserEdits() { return userEdits; }
    long flowPosMs() { try { return player == null ? 0 : Math.max(0, player.getTime()); } catch (Throwable t) { return 0; } }

    /** o fim da última fala de cada legenda baixada (ms) e o fps declarado pelo addon (0 = não declarado); só as que já têm falas lidas. Cópia: qualquer thread */
    long[][] flowSubEnds() {
        ArrayList<SubtitleSync.Cand> l = new ArrayList<>(attached);
        l.remove(enCand);
        long[] e = new long[l.size()], f = new long[l.size()];
        int n = 0;
        for (SubtitleSync.Cand c : l) if (c != null && c.lastMs > 0) { f[n] = c.fpsMilli; e[n++] = c.lastMs; }
        return new long[][]{java.util.Arrays.copyOf(e, n), java.util.Arrays.copyOf(f, n)};
    }

    private long versionPromptUntil;
    /** as legendas deste título não batem com a que o próprio vídeo traz: o vídeo parece ser outro */
    private volatile boolean otherVideo = false;
    private boolean otherVideoTold = false;

    private void otherVideoNotice() {
        glog("VIDEO_OUTRO: sem outra fonte certa; aviso na tela");
        versionPromptUntil = SystemClock.uptimeMillis() + 15_000;
        noticeQuiet(SourceVersion.OTHER + (tv ? " (OK)" : " (toca aqui)"), 15_000);
        if (noticeLabel != null) noticeLabel.setOnClickListener(v -> { if (SystemClock.uptimeMillis() < versionPromptUntil) openSamePicker(); });
    }

    /** a fonte é outra versão e não há outra para onde passar: mensagem curta e discreta; na TV, OK abre a janela de fontes (o toque no aviso, no telemóvel); nunca bloqueia a reprodução */
    void flowVersionNotice() {
        glog("fonte de outra versão: sem outra fonte compatível; aviso na tela");
        versionPromptUntil = SystemClock.uptimeMillis() + 10_000;
        noticeQuiet(PlayerFlow.versionMessage(tv), 10_000);
        if (noticeLabel != null) noticeLabel.setOnClickListener(v -> { if (SystemClock.uptimeMillis() < versionPromptUntil) openSamePicker(); });
    }


    /** "Outra fonte": fecha o player e o site abre a janela de fontes deste mesmo vídeo (o mesmo caminho do próximo episódio sem fonte igual) */
    void openSamePicker() {
        if (metaId == null || ended) return;
        long len = 0;
        try { len = player.getLength(); } catch (Throwable ignored) {}
        ended = true;
        getSharedPreferences(PICK_PREFS, MODE_PRIVATE).edit().putString("videoId", metaId).putString("type", metaType == null ? "movie" : metaType).apply();
        glog("fonte de outra versão: a pessoa pediu outra fonte; o player fecha e abre a janela de fontes");
        finish();
    }

    private Engine.Chapter[] flowChapters;
    private long flowChaptersAt = -1;
    private Engine.Chapter[] chaptersNow() {
        long now = SystemClock.uptimeMillis();
        if (flowChaptersAt >= 0 && now - flowChaptersAt < 4000) return flowChapters;
        flowChaptersAt = now;
        try { flowChapters = player == null ? null : player.getChapters(); } catch (Throwable t) { flowChapters = null; }
        if ((flowChapters == null || flowChapters.length == 0) && fileChapters != null) flowChapters = fileChapters;
        return flowChapters;
    }
    String[] flowChapterNames() {
        Engine.Chapter[] c = chaptersNow();
        if (c == null) return null;
        String[] n = new String[c.length];
        for (int i = 0; i < c.length; i++) n[i] = c[i] == null ? "" : c[i].name;
        return n;
    }
    long[] flowChapterStarts() {
        Engine.Chapter[] c = chaptersNow();
        if (c == null) return null;
        long[] n = new long[c.length];
        for (int i = 0; i < c.length; i++) n[i] = c[i] == null ? 0 : c[i].timeOffset;
        return n;
    }

    /** guarda o episódio terminado: quem abriu o player (TV, site) entrega estes progressos à biblioteca, em ordem, antes do progresso do último vídeo */
    private void appendChain(String videoId, long time, long length, boolean fin, String u) {
        try {
            SharedPreferences cp = getSharedPreferences(CHAIN_PREFS, MODE_PRIVATE);
            org.json.JSONArray arr = new org.json.JSONArray(cp.getString("list", "[]"));
            arr.put(new org.json.JSONObject().put("videoId", videoId == null ? "" : videoId).put("time", time).put("length", length).put("ended", fin).put("at", System.currentTimeMillis()).put("url", u == null ? "" : u)
                    .put("srcAddon", flow == null ? "" : flow.current().addon).put("srcName", flow == null ? "" : flow.current().name).put("srcTitle", flow == null ? "" : flow.current().title));
            cp.edit().putString("list", arr.toString()).apply();
        } catch (Throwable t) { glog("próximo episódio: não guardou o fim do episódio: " + t); }
    }
    static final String CHAIN_PREFS = "gf-chain", PICK_PREFS = "gf-next-pick";

    private String nextTitle(PlayerFlow.Next n) {
        String base = titleText == null ? "" : titleText.trim();
        String tag = "T" + n.season + " E" + n.episode;
        if (base.isEmpty()) return tag;
        String r = base.replaceAll("T\\d+\\s*E\\d+\\s*$", tag);
        return r.equals(base) ? base + "  ·  " + tag : r;
    }

    private Intent copyIntent() {
        Intent in = new Intent(getIntent());
        in.removeExtra("gfSeekSec"); in.removeExtra(PlayerFlow.X_NOTICE); in.removeExtra("gfOvScript");
        in.removeExtra("gfClickAt"); in.removeExtra("gfSrcHow");   // o clique foi o do filme que abriu primeiro: contá-lo outra vez dava relatórios de arranque lento falsos
        // só esta flag: as do pedido original (NEW_TASK de um "am start") fariam o sistema só trazer a tela atual para a frente em vez de abrir a nova
        in.setFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
        return in;
    }

    private static void putSrc(Intent in, EpisodeFlow.Src s) {
        in.removeExtra("gfSrcKey"); in.removeExtra("gfSrcClaim4k");   // eram da fonte anterior (o «não é 4K» medido nesta ficava gravado nela): o leitor calcula-os para a nova
        in.putExtra(PlayerFlow.X_SRC_ADDON, s.addon).putExtra(PlayerFlow.X_SRC_NAME, s.name).putExtra(PlayerFlow.X_SRC_TITLE, s.title)
          .putExtra(PlayerFlow.X_SRC_FILE, s.filename).putExtra(PlayerFlow.X_SRC_SIZE, s.size);
    }

    /** o episódio seguinte com a fonte "igual" já escolhida */
    /** a meio do episódio, com a fonte do seguinte já achada: prepara-o em segundo plano (NextPrep) */
    void prepNext(PlayerFlow.Next n) {
        if (n == null || n.src == null || n.src.url == null || n.src.url.isEmpty()) return;
        final String subsBase = gx("gfSubsBase") != null ? gx("gfSubsBase") : SubtitleSync.SUBS_BASE;
        final java.util.List<SubtitleAddons.Addon> acct = SubtitleAddons.accountAddons(getIntent().getStringExtra(PlayerFlow.X_SUB_BASES));
        final boolean translate = !tv && TradutorRegras.target(subLang) && TradutorRegras.settingOn(getIntent().getStringExtra(TradutorFlow.EXTRA)) && TradutorFlow.unavailable(this, false, true) == null;
        glog("próximo episódio: a preparar " + n.id + " em segundo plano (hash, legendas" + (translate ? ", tradução se faltar" : "") + ")");
        NextPrep.start(this, "series", n.id, n.src.url, metaId, url, subsBase, acct, () -> buffering || seekSpinning, () -> destroyed || handedOff, subLang, translate, m -> glog(m));
    }

    void openNext(PlayerFlow.Next n) {
        long len = 0;
        try { len = player.getLength(); } catch (Throwable ignored) {}
        appendChain(metaId, len, len, true, url);
        ended = true;
        Intent in = copyIntent();
        in.removeExtra(PlayerFlow.X_SWITCHES); in.removeExtra(PlayerFlow.X_TRIED);
        in.putExtra(EXTRA_URL, n.src.url).putExtra(EXTRA_ID, n.id).putExtra(EXTRA_TITLE, nextTitle(n)).putExtra(EXTRA_START, 0L);
        putSrc(in, n.src);
        handOff(in, "A abrir o próximo episódio…");
    }

    /** sem fonte "igual": fecha o player e quem o abriu mostra a janela normal de fontes do episódio seguinte */
    void openPicker(PlayerFlow.Next n) {
        long len = 0;
        try { len = player.getLength(); } catch (Throwable ignored) {}
        appendChain(metaId, len, len, true, url);
        ended = true;
        getSharedPreferences(PICK_PREFS, MODE_PRIVATE).edit().putString("videoId", n.id).putString("type", metaType == null ? "series" : metaType).apply();
        glog("próximo episódio: sem fonte igual; o player fecha e abre a janela de fontes de " + n.id);
        finish();
    }

    /** trocar de fonte (a recuperação desistiu): a mesma posição, outra fonte da mesma qualidade */
    void openSwitch(EpisodeFlow.Src p, long posMs, int switches, String tried) {
        glog("fonte de reserva: trocando para " + p.addon + " | " + p.filename + " em " + posMs + " ms (troca " + switches + " de " + PlayerFlow.MAX_SWITCHES + ")");
        Intent in = copyIntent();
        in.putExtra(EXTRA_URL, p.url).putExtra(EXTRA_START, Math.max(0, posMs)).putExtra(PlayerFlow.X_SWITCHES, switches).putExtra(PlayerFlow.X_TRIED, tried)
          .putExtra(PlayerFlow.X_NOTICE, "Fonte trocada ✓");
        putSrc(in, p);
        handOff(in, "A trocar de fonte…");
    }

    /** fonte de outra versão: a mesma ideia de openSwitch, com a posição já mapeada e a contagem das trocas por versão (nunca mais de MAX_VER_SWITCHES por título) */
    void openVersionSwitch(EpisodeFlow.Src p, long posMs, int switches, int verSwitches, String tried) {
        glog("fonte de outra versão: trocando para " + p.addon + " | " + p.filename + " em " + posMs + " ms (troca de versão " + verSwitches + " de " + PlayerFlow.MAX_VER_SWITCHES + ")");
        Intent in = copyIntent();
        in.putExtra(EXTRA_URL, p.url).putExtra(EXTRA_START, Math.max(0, posMs)).putExtra(PlayerFlow.X_SWITCHES, switches).putExtra(PlayerFlow.X_VERSW, verSwitches)
          .putExtra(PlayerFlow.X_TRIED, tried).putExtra(PlayerFlow.X_NOTICE, "Outra versão do filme: fonte trocada");
        putSrc(in, p);
        handOff(in, "A trocar de fonte…");
    }

    /** este ficheiro era outro vídeo: passa para o que bate com as legendas do título */
    void openOtherSwitch(EpisodeFlow.Src p, long posMs, int switches, int verSwitches, String tried) {
        glog("vídeo errado: trocando para " + p.addon + " | " + p.filename + " em " + posMs + " ms (troca de versão " + verSwitches + " de " + PlayerFlow.MAX_VER_SWITCHES + ")");
        Intent in = copyIntent();
        in.putExtra(EXTRA_URL, p.url).putExtra(EXTRA_START, Math.max(0, posMs)).putExtra(PlayerFlow.X_SWITCHES, switches).putExtra(PlayerFlow.X_VERSW, verSwitches)
          .putExtra(PlayerFlow.X_TRIED, tried).putExtra(PlayerFlow.X_NOTICE, "O ficheiro era de outro vídeo: fonte trocada");
        putSrc(in, p);
        handOff(in, "A trocar de fonte…");
    }

    private boolean handedOff = false;

    /**
     * Solta o libVLC ANTES de abrir a tela seguinte (a Fire TV não tem memória para dois players ao mesmo tempo) e então abre-a; esta tela fecha.
     * A libertação corre fora da thread da tela (o stop() pode esperar numa ligação pendurada); passados 6 s abre de qualquer forma.
     */
    private void handOff(Intent in, String msg) {
        if (handedOff) return;
        handedOff = true;
        if (rateApplied && rateWanted != null) {   // o episódio seguinte herda o modo já agora (o onDestroy desta tela chega depois de a seguinte começar)
            keepModeId = rateWanted.id; keepBaseId = rateBaseId; keepAt = SystemClock.elapsedRealtime();
            glog("cadência: o modo " + keepModeId + " passa para o player seguinte");
        }
        try { loadingLabel.setText(Textos.t(msg)); loadingLabel.setVisibility(View.VISIBLE); spinner.setVisibility(View.VISIBLE); } catch (Throwable ignored) {}
        try { if (subOverlay != null) subOverlay.setVisibility(View.GONE); } catch (Throwable ignored) {}
        final Engine p = player;
        if (audioSync != null) { try { audioSync.stop(); } catch (Throwable ignored) {} }
        final java.util.concurrent.atomic.AtomicBoolean launched = new java.util.concurrent.atomic.AtomicBoolean(false);
        final Runnable go = () -> {
            if (!launched.compareAndSet(false, true) || isFinishing()) return;
            if (inPip) { setIntent(in); recreate(); return; }   // na janela pequena abre outra vez nela mesma: uma tela nova saltava para o ecrã inteiro
            startActivity(in);
            overridePendingTransition(0, 0);
            finish();
            overridePendingTransition(0, 0);
        };
        player = null;
        try { if (p != null) p.setListener(null); } catch (Throwable ignored) {}
        VlcReaper.run(() -> {
            try { if (p != null) p.stop(); } catch (Throwable ignored) {}
            try { if (p != null) p.detachViews(); } catch (Throwable ignored) {}
            try { if (p != null) p.release(); } catch (Throwable ignored) {}
            ui.post(go);
        });
        ui.postDelayed(go, 6000);
    }

    // ---------- foco de áudio e auscultadores (só no telemóvel; a TV mantém o comportamento de sempre) ----------
    // Pede o foco de áudio ao tocar: uma chamada ou outra app com som pausam o filme (e ele continua sozinho se a perda foi só por instantes),
    // e desligar os auscultadores (ACTION_AUDIO_BECOMING_NOISY) pausa em vez de passar o som para o altifalante.
    private android.media.AudioManager audioMgr;
    private android.media.AudioFocusRequest focusReq;
    private boolean hasAudioFocus = false, focusPaused = false;
    private android.content.BroadcastReceiver noisyRx;
    /** só nos testes (gfRx, cmd foco-outro): um segundo "cliente" de foco no próprio processo, para o sistema entregar perdas e ganhos de verdade */
    private android.media.AudioFocusRequest testFocusReq;
    private final android.media.AudioManager.OnAudioFocusChangeListener focusListener = change -> onAudioFocusChange(change);

    private void setupAudioFocus() {
        if (tv) return;
        try {
            audioMgr = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
            noisyRx = new android.content.BroadcastReceiver() {
                @Override public void onReceive(android.content.Context c, Intent in) {
                    if (in != null && android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(in.getAction())) pauseForAudio("auscultadores desligados (BECOMING_NOISY)", true);
                }
            };
            android.content.IntentFilter f = new android.content.IntentFilter(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY);
            if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(noisyRx, f, 4 /* RECEIVER_NOT_EXPORTED */); else registerReceiver(noisyRx, f);
        } catch (Throwable t) { glog("áudio: não preparou o foco/auscultadores: " + t); noisyRx = null; }
    }

    private void requestAudioFocus() {
        if (tv || audioMgr == null || hasAudioFocus) return;
        try {
            int r;
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                if (focusReq == null) focusReq = new android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE).build())
                        .setOnAudioFocusChangeListener(focusListener, ui).build();
                r = audioMgr.requestAudioFocus(focusReq);
            } else {
                r = audioMgr.requestAudioFocus(focusListener, android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.AUDIOFOCUS_GAIN);
            }
            hasAudioFocus = r == android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            glog("áudio: foco " + (hasAudioFocus ? "concedido" : "recusado (segue a tocar)"));
        } catch (Throwable t) { glog("áudio: pedido de foco falhou: " + t); }
    }

    private void abandonAudioFocus() {
        if (audioMgr == null) return;
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) { if (focusReq != null) audioMgr.abandonAudioFocusRequest(focusReq); }
            else audioMgr.abandonAudioFocus(focusListener);
        } catch (Throwable ignored) {}
        hasAudioFocus = false;
    }

    /** pausa por causa do áudio do aparelho; permanente = o utilizador é que volta a tocar (auscultadores, perda definitiva de foco) */
    private void pauseForAudio(String why, boolean permanent) {
        if (player == null || destroyed) return;
        boolean was = player.isPlaying();
        glog("áudio: " + why + (was ? ": pausa" : ": já estava em pausa"));
        if (!was && !focusPaused) { if (permanent) resumeOnReturn = false; return; }
        if (permanent) { focusPaused = false; resumeOnReturn = false; }
        else focusPaused = true;
        pausedByUser = true;   // o vigia de quedas e o ecrã acordado tratam-no como pausa; só volta a andar por GAIN (focusPaused) ou por quem toca em play
        try { player.pause(); } catch (Throwable ignored) {}
        holdScreen();
        setControlsVisible(true);
    }

    private void onAudioFocusChange(int change) {
        if (destroyed) return;
        switch (change) {
            case android.media.AudioManager.AUDIOFOCUS_LOSS:
                hasAudioFocus = false;
                pauseForAudio("perdeu o foco de áudio de vez", true);
                abandonAudioFocus();
                break;
            case android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
                pauseForAudio("perdeu o foco de áudio por instantes (chamada ou outra app)", false);
                break;
            case android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK:
                glog("áudio: outra app pediu para baixar o volume (o sistema trata)");
                break;
            case android.media.AudioManager.AUDIOFOCUS_GAIN:
                hasAudioFocus = true;
                if (focusPaused && player != null) {
                    focusPaused = false;
                    pausedByUser = false;
                    if (lifecyclePaused) { resumeOnReturn = true; glog("áudio: foco de volta com o ecrã em segundo plano: continua ao voltar"); }
                    else { glog("áudio: foco de volta: continua"); try { player.play(); } catch (Throwable ignored) {} holdScreen(); }
                }
                break;
            default: break;
        }
    }

    // ---------- ecrã acordado ----------
    // FLAG_KEEP_SCREEN_ON enquanto toca. Pausado de propósito há muito tempo (a pessoa saiu da sala): solta, para o ecrã/protetor de tela poder dormir
    // (TV: queima de imagem; celular: bateria); volta a prender ao tocar de novo.
    private long pauseScreenMs = 10 * 60_000L;
    private final Runnable releaseScreen = () -> {
        if (destroyed || !pausedByUser) return;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        glog("ecrã: pausado há muito tempo, deixou de prender o ecrã acordado");
    };

    private void holdScreen() {
        ui.removeCallbacks(releaseScreen);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (pausedByUser) ui.postDelayed(releaseScreen, pauseScreenMs);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        try { if (player != null && !ended) { long t = player.getTime(); if (t > 0) out.putLong("gfPos", t); } } catch (Throwable ignored) {}
        if ((bgReleased || bgReopening) && bgPos > 0) { out.putLong("gfPos", bgPos); out.putBoolean("gfBg", true); out.putBoolean("gfPaused", bgPausedByUser); }
    }

    // ---------- continuar de onde parou ----------
    private SharedPreferences prefs() { return getSharedPreferences("positions", MODE_PRIVATE); }
    private String key() { return "p" + url.hashCode(); }

    private void resume() {
        resumeDone = true;
        // aberto pelo FramePlay: o ponto certo é o da biblioteca (se foi removido do Continuar assistindo, começa do zero)
        long saved = metaId != null ? startMs : prefs().getLong(key(), 0);
        long len = player.getLength();
        PlayerStart.After af = PlayerStart.afterFirstPlay(exoOpenedAt, saved, len);
        if (af == PlayerStart.After.NOTHING) glog("retomada: o motor abriu já em " + exoOpenedAt + " ms; sem salto");
        else if (af == PlayerStart.After.BACK_TO_START) { glog("retomada: o ponto " + saved + " ms está no fim; volta ao início"); try { player.setTime(0); } catch (Throwable ignored) {} }
        else if (saved > 30000 && (len <= 0 || saved < len - 60000)) { resumeTarget = saved; resumeTries = 0; resumeWaits = 0; player.resumeAt(saved); ui.postDelayed(resumeCheck, 1500); }
        String sk = gx("gfSeekSec");   // só nos testes: começa depois (onde há fala)
        if (sk != null) try { player.setTime(Long.parseLong(sk) * 1000); } catch (Throwable ignored) {}
        if (bgStartPaused) { bgStartPaused = false; pausedByUser = true; try { player.pause(); } catch (Throwable ignored) {} }   // TV: estava em pausa quando o leitor foi solto
        String so = gx("gfSeekAfterOkSec");   // só nos testes: depois de o motor de áudio confirmar a legenda, salta para aqui (a verificação a meio do filme)
        if (so != null) try { seekAfterOkMs = Long.parseLong(so) * 1000; } catch (Throwable ignored) {}
    }

    private long seekAfterOkMs = -1;
    private long exoOpenedAt = 0;   // TV/Exo: o ponto onde o motor abriu o filme (0 = do início)

    /** retomada: o player pode ignorar o setTime se ainda não está pronto; repete até confirmar e, enquanto isso, não grava progresso (gravava ~0:05 e o filme reabria do começo) */
    private long resumeTarget = -1;
    private int resumeTries = 0, resumeWaits = 0;
    private final Runnable resumeCheck = new Runnable() {
        @Override public void run() {
            if (player == null || destroyed || resumeTarget < 0) return;
            long t = player.getTime();
            if (Math.abs(t - resumeTarget) < 15_000 || t > resumeTarget) { glog("retomada: confirmada em " + t + " ms"); resumeTarget = -1; return; }
            if (buffering && ++resumeWaits <= 40) { ui.postDelayed(this, 1500); return; }   // ainda a carregar o ponto pedido: repetir o salto deitava fora o que já veio e recomeçava
            if (++resumeTries > 12) { glog("retomada: desistiu em " + t + " ms (alvo " + resumeTarget + ")"); resumeTarget = -1; return; }
            glog("retomada: ainda em " + t + " ms, pede " + resumeTarget + " ms de novo (" + resumeTries + ")");
            player.setTime(resumeTarget);
            ui.postDelayed(this, 1500);
        }
    };

    private void savePosition(boolean force) {
        if (resumeTarget >= 0) return;
        if (flow != null && player != null && flow.shortUndecided(player.getLength())) return;   // vídeo de aviso do debrid (ou ainda por decidir): não é progresso do filme
        long now = System.currentTimeMillis();
        if (ended) return;
        if (!force && now - lastSaved < 5000) return;
        lastSaved = now;
        if (player == null) return;
        long t = player.getTime();
        if (t <= 0) return;
        if (metaId == null) prefs().edit().putLong(key(), t).apply();
        else reportSession(t, player.getLength(), false);
    }

    private void clearPosition() { prefs().edit().remove(key()).apply(); }

    private void reportSession(long time, long length, boolean finished) {
        getSharedPreferences(LAST_PREFS, MODE_PRIVATE).edit()
                .putLong("time", time).putLong("length", length).putBoolean("ended", finished || (flow != null && flow.creditsReached(time, length))).putString("url", url).putString("videoId", metaId)
                .putString("srcAddon", flow == null ? "" : flow.current().addon).putString("srcName", flow == null ? "" : flow.current().name).putString("srcTitle", flow == null ? "" : flow.current().title)
                .putLong("credits", flow == null ? 0 : flow.creditsKnown(length)).putLong("at", System.currentTimeMillis()).apply();
    }

    // ---------- controles ----------
    /** título do topo: o que veio do app, ou o nome do arquivo sem extensão, pontos e etiquetas (1080p, WEB-DL...) */
    private String deriveTitle() {
        if (titleText != null && !titleText.trim().isEmpty()) return titleText.trim();
        String n = null;
        try { n = SubtitleSync.fileNameOf(url, null); } catch (Exception ignored) {}
        if (n == null || n.isEmpty()) return "";
        String raw = n;
        int dot = n.lastIndexOf('.');
        if (dot > 0 && n.length() - dot <= 5) n = n.substring(0, dot);
        n = n.replace('.', ' ').replace('_', ' ').trim();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)[ \\[(](?:(?:19|20)\\d{2}|\\d{3,4}p|4k|uhd|web-?dl|webrip|blu-?ray|brrip|hdr|x26[45]|hevc|dual)(?=[ \\])]|$)").matcher(n);
        if (m.find() && m.start() > 0) n = n.substring(0, m.start());
        n = n.trim();
        return n.isEmpty() ? raw : n;
    }

    private View buildControls() {
        FrameLayout box = new FrameLayout(this);
        box.setClipChildren(false);
        // recortes da tela (notch) e barras: os controles ficam dentro da área segura
        box.setOnApplyWindowInsetsListener((v, ins) -> {
            int l = ins.getSystemWindowInsetLeft(), r = ins.getSystemWindowInsetRight();
            if (android.os.Build.VERSION.SDK_INT >= 28 && ins.getDisplayCutout() != null) {
                l = Math.max(l, ins.getDisplayCutout().getSafeInsetLeft());
                r = Math.max(r, ins.getDisplayCutout().getSafeInsetRight());
            }
            v.setPadding(l, 0, r, 0);
            return ins;
        });
        final int idPlay = View.generateViewId(), idSeek = View.generateViewId(), idSubs = View.generateViewId(), idBack = View.generateViewId();

        // faixa de cima: voltar + título, com degradê suave
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(tv ? tvSafeX() : dp(20), tv ? tvSafeY() : dp(14), tv ? tvSafeX() : dp(24), dp(44));   // TV: zona segura de overscan (5 %): o Voltar já não fica cortado
        top.setBackground(gradient(new int[]{0xD9000000, 0x80000000, 0x00000000}, GradientDrawable.Orientation.TOP_BOTTOM));
        PlayerUi.Btn back = new PlayerUi.Btn(this, PlayerUi.Icon.BACK, null, 46, tv);
        back.setId(idBack);
        back.setContentDescription(Textos.t("Voltar"));
        back.setOnClickListener(v -> finish());
        remote(back);
        back.setNextFocusDownId(idPlay);
        backBtn = back;
        top.addView(back, new LinearLayout.LayoutParams(dp(46), dp(46)));
        titleLabel = text("", 19, true);
        titleLabel.setText(deriveTitle());
        titleLabel.setTypeface(PlayerUi.font(this, 600));
        titleLabel.setSingleLine(true);
        titleLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(16);
        top.addView(titleLabel, tlp);
        if (pipOk()) {
            PlayerUi.Btn pip = new PlayerUi.Btn(this, PlayerUi.Icon.PIP, null, 46, false);
            pip.setContentDescription(Textos.t("Janela pequena"));
            pip.setOnClickListener(v -> { if (!loading) enterPip(); });
            top.addView(pip, new LinearLayout.LayoutParams(dp(46), dp(46)));
        }
        box.addView(top, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        // centro: voltar 10 s, play/pausa, avançar 10 s
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.HORIZONTAL);
        mid.setGravity(Gravity.CENTER);
        PlayerUi.Btn rw = new PlayerUi.Btn(this, PlayerUi.Icon.REPLAY, null, 58, tv);
        rw.setContentDescription(Textos.t("Retroceder 10 s"));
        rw.setOnClickListener(v -> skip(-10000));
        playButton = new PlayerUi.Btn(this, PlayerUi.Icon.PAUSE, null, 78, tv);
        playButton.setId(idPlay);
        playButton.setContentDescription(Textos.t("Reproduzir ou pausar"));
        playButton.setOnClickListener(v -> togglePlay());
        PlayerUi.Btn ff = new PlayerUi.Btn(this, PlayerUi.Icon.FORWARD, null, 58, tv);
        ff.setContentDescription(Textos.t("Avançar 10 s"));
        ff.setOnClickListener(v -> skip(10000));
        remote(rw); remote(playButton); remote(ff);
        rwBtn = rw; ffBtn = ff;
        playButton.setNextFocusUpId(idBack);
        for (View b : new View[]{rw, playButton, ff}) b.setNextFocusDownId(idSeek);
        LinearLayout.LayoutParams small = new LinearLayout.LayoutParams(dp(58), dp(58));
        LinearLayout.LayoutParams big = new LinearLayout.LayoutParams(dp(78), dp(78));
        small.setMargins(dp(26), 0, dp(26), 0);
        big.setMargins(dp(26), 0, dp(26), 0);
        mid.addView(rw, small);
        mid.addView(playButton, big);
        mid.addView(ff, new LinearLayout.LayoutParams(small));
        box.addView(mid, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        midBox = mid;

        // faixa de baixo: linha do tempo vermelha e opções
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setClipChildren(false);
        bottom.setPadding(tv ? tvSafeX() : dp(24), dp(48), tv ? tvSafeX() : dp(24), tv ? tvSafeY() - dp(6) : dp(6));   // TV: zona segura (5 %)
        bottom.setBackground(gradient(new int[]{0x00000000, 0x8C000000, 0xE6000000}, GradientDrawable.Orientation.TOP_BOTTOM));
        // estilo «Limpo»: sem painel; tempos e linha vermelha, e por baixo só os ícones das opções, ao centro
        LinearLayout glass = new LinearLayout(this);
        glass.setOrientation(LinearLayout.VERTICAL);
        glass.setClipChildren(false);
        glassPanel = glass;

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setClipChildren(false);
        timeLabel = text("0:00", 14, true);
        lengthLabel = text("0:00", 14, true);
        for (TextView t : new TextView[]{timeLabel, lengthLabel}) {
            t.setTypeface(PlayerUi.font(this, 500));
            t.setMinWidth(dp(44));
            if (tv) tvTimeStyle(t);   // TV: tempos de 32 px a 1080p, Inter 500, algarismos tabulares (não dançam ao contar)
        }
        timeLabel.setGravity(Gravity.START);
        lengthLabel.setGravity(Gravity.END);
        seek = new PlayerUi.Timeline(this, tv);
        seek.setId(idSeek);
        seek.setNextFocusUpId(idPlay);
        seek.setNextFocusDownId(idSubs);
        seek.listener = new PlayerUi.Timeline.Listener() {
            @Override public void onStart() { userSeeking = true; ui.removeCallbacks(hideControls); }
            @Override public String onMove(float frac) {
                long len = player == null ? 0 : player.getLength();
                String s = format((long) (len * (double) frac));
                timeLabel.setText(s);
                return s;
            }
            @Override public void onStop(float frac) {
                userSeeking = false;
                long len = player == null ? 0 : player.getLength();
                if (frac >= 0 && len > 0) {
                    seekHoldUntil = SystemClock.uptimeMillis() + 800;
                    long from = player.getTime(); userSetTime((long) (len * (double) frac));
                    glog("seek pela barra: " + from + " -> " + (long) (len * (double) frac) + " ms, faixa " + player.getSpuTrack() + ", atraso " + subDelayMs);
                }
                scheduleHide();
            }
        };
        if (tv) {
            // na TV: selecione a linha e use esquerda/direita para correr o filme (segurar acelera)
            remote(seek);
            seek.setOnFocusChangeListener((view, has) -> { if (has) setControlsVisible(true); else commitSeek.run(); });
        }
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelLp.gravity = Gravity.BOTTOM;
        labelLp.bottomMargin = dp(12);
        LinearLayout.LayoutParams labelLp2 = new LinearLayout.LayoutParams(labelLp);
        bar.addView(timeLabel, labelLp);
        bar.addView(seek, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(lengthLabel, labelLp2);
        glass.addView(bar);

        LinearLayout opts = new LinearLayout(this);
        opts.setOrientation(LinearLayout.HORIZONTAL);
        opts.setGravity(Gravity.CENTER_HORIZONTAL);
        opts.setPadding(0, dp(tv ? 4 : 2), 0, 0);
        opts.setClipChildren(false); // o botão selecionado cresce sem ser cortado
        top.setClipChildren(false);
        PlayerUi.Btn subsB = new PlayerUi.Btn(this, PlayerUi.Icon.SUBS, "Legendas", tv ? 44 : 34, tv);
        subsB.setId(idSubs);
        subsB.setOnClickListener(v -> openSubPanel());
        subsBtn = subsB;
        PlayerUi.Btn audioB = new PlayerUi.Btn(this, PlayerUi.Icon.AUDIO, "Áudio", tv ? 44 : 34, tv);
        audioB.setOnClickListener(v -> chooseAudio());
        PlayerUi.Btn scaleB = new PlayerUi.Btn(this, PlayerUi.Icon.SCALE, "Ecrã: " + SCALE_NAMES[0], tv ? 44 : 34, tv);
        scaleBtn = scaleB;
        scaleB.setOnClickListener(v -> {
            setScaleMode(scaleIndex + 1);
            scheduleHide();
        });
        ArrayList<PlayerUi.Btn> optList = new ArrayList<>(java.util.Arrays.asList(subsB, audioB, scaleB));
        for (PlayerUi.Btn b : optList) {
            remote(b);
            optBtns.add(b);
            b.setNextFocusUpId(idSeek);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = dp(tv ? 28 : 12);
            lp.rightMargin = dp(tv ? 28 : 12);
            opts.addView(b, lp);
        }
        glass.addView(opts);
        bottom.addView(glass);

        box.addView(bottom, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        bottomBar = bottom;
        return box;
    }

    // ---------- controle remoto da TV ----------
    private boolean tv = false;
    private boolean backEaten = false;
    private View bottomBar;
    /** o painel de vidro dentro da faixa de baixo (a legenda sobe até ao topo dele) */
    private View glassPanel;
    private View focusSink; // recebe o foco quando nenhum botão está selecionado
    private final ArrayList<View> remoteButtons = new ArrayList<>();
    private View backBtn, rwBtn, ffBtn;
    private final ArrayList<View> optBtns = new ArrayList<>();
    /** depois de um salto, o VLC ainda avisa por um instante o tempo antigo: a barra ignora isso até esta hora */
    private long seekHoldUntil = 0;
    /** toques seguidos em avançar/recuar numa só jogada (ver SeekCoalescer) e o indicador de carregamento deste seek */
    private final SeekCoalescer seeker = new SeekCoalescer();
    private boolean seekSpinning = false;

    /** botões que o controle remoto alcança (na TV): o próprio botão desenha o foco (branco, maior) */
    private void remote(View v) {
        remoteButtons.add(v);
        if (!tv) return;
        v.setFocusable(true);
        v.setOnFocusChangeListener((view, has) -> { if (has) setControlsVisible(true); });
    }

    private boolean controlFocused() {
        View f = getCurrentFocus();
        return f != null && remoteButtons.contains(f);
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        if (player == null) return super.dispatchKeyEvent(e);
        int k = e.getKeyCode();
        boolean down = e.getAction() == android.view.KeyEvent.ACTION_DOWN;
        boolean visible = controlsShown;
        // o Voltar que fechou o painel de legendas não pode sair do player quando a tecla sobe
        if (k == android.view.KeyEvent.KEYCODE_BACK && panelBackEat) { if (!down) panelBackEat = false; return true; }
        // cartão do próximo episódio à vista: OK = o botão selecionado (Ver agora já vem selecionado), esquerda/direita trocam, Voltar = cancelar
        if (flow != null && flow.cardShown()) {
            if (k == android.view.KeyEvent.KEYCODE_BACK && down && e.getRepeatCount() == 0) panelBackEat = true;   // o "soltar" do Voltar não pode sair do player
            if (flow.onKey(k, down, e.getRepeatCount())) return true;
        }
        // aviso «Esta fonte está lenta» à vista: OK = o botão selecionado, esquerda/direita trocam, Voltar = Continuar; escondido, não toma nenhuma tecla
        if (slowCard != null && slowCard.isUp()) {
            if (k == android.view.KeyEvent.KEYCODE_BACK && down && e.getRepeatCount() == 0) panelBackEat = true;
            if (slowCard.onKey(k, down, e.getRepeatCount())) return true;
        }
        // «Saltar abertura» à vista na TV, sem os controlos: o OK salta
        if (tv && skipIntro != null && skipIntro.isUp() && !controlsShown && (k == android.view.KeyEvent.KEYCODE_DPAD_CENTER || k == android.view.KeyEvent.KEYCODE_ENTER || k == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER)) {
            if (down && e.getRepeatCount() == 0) doSkipIntro();
            return true;
        }
        if (versionPromptUntil > 0 && SystemClock.uptimeMillis() < versionPromptUntil && (k == android.view.KeyEvent.KEYCODE_DPAD_CENTER || k == android.view.KeyEvent.KEYCODE_ENTER) && tv) {
            if (down && e.getRepeatCount() == 0) { versionPromptUntil = 0; openSamePicker(); }
            return true;
        }
        if (loading) { // carregando: nenhuma tecla traz os controles; só o Voltar (que sai)
            if (k == android.view.KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(e);
            return true;
        }
        if (subPanelOpen) {
            if (k == android.view.KeyEvent.KEYCODE_BACK) {
                if (down && e.getRepeatCount() == 0) { panelBackEat = true; if (detailsView != null) closeDetails(); else closeSubPanel(); }
                return true;
            }
            switch (k) {
                case android.view.KeyEvent.KEYCODE_DPAD_UP:
                case android.view.KeyEvent.KEYCODE_DPAD_DOWN:
                case android.view.KeyEvent.KEYCODE_DPAD_LEFT:
                case android.view.KeyEvent.KEYCODE_DPAD_RIGHT:
                case android.view.KeyEvent.KEYCODE_DPAD_CENTER:
                case android.view.KeyEvent.KEYCODE_ENTER:
                case android.view.KeyEvent.KEYCODE_TAB:
                    return super.dispatchKeyEvent(e); // a navegação normal entre os botões do painel
                default:
                    return true;
            }
        }
        if (down && tv && (k == android.view.KeyEvent.KEYCODE_DPAD_DOWN || k == android.view.KeyEvent.KEYCODE_DPAD_UP))
            android.util.Log.d("GFPlayer", "recebeu tecla " + k + "; foco em " + (getCurrentFocus() == null ? "nada" : getCurrentFocus().getContentDescription()) + "; controlFocused=" + controlFocused() + "; controles=" + controlsShown);
        switch (k) {
            case android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                if (down) { togglePlay(); setControlsVisible(true); }
                return true;
            case android.view.KeyEvent.KEYCODE_MEDIA_PLAY:
            case android.view.KeyEvent.KEYCODE_MEDIA_PAUSE:
                // PLAY só toca e PAUSE só pausa (antes os dois alternavam: PLAY com o vídeo tocando pausava)
                if (down) { if (player.isPlaying() == (k == android.view.KeyEvent.KEYCODE_MEDIA_PAUSE)) togglePlay(); setControlsVisible(true); }
                return true;
            case android.view.KeyEvent.KEYCODE_MENU:   // TV: o botão ≡ do comando mostra durante uns segundos o tamanho real da imagem e a vista usada (para confirmar o 4K sem adb)
                if (tv && down && e.getRepeatCount() == 0) showVideoInfo();
                return true;
            case android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                if (down) skip(30000);
                return true;
            case android.view.KeyEvent.KEYCODE_MEDIA_REWIND:
                if (down) skip(-30000);
                return true;
            case android.view.KeyEvent.KEYCODE_BACK:
                // na TV, com os controles à mostra: o Voltar só os esconde (o segundo Voltar sai)
                if (tv && down && e.getRepeatCount() == 0 && visible && messageLabel.getVisibility() != View.VISIBLE) {
                    setControlsVisible(false);
                    backEaten = true;
                    return true;
                }
                if (tv && backEaten) {
                    if (!down) backEaten = false;
                    return true;
                }
                return super.dispatchKeyEvent(e);
        }
        if (!tv) return super.dispatchKeyEvent(e);
        if (getCurrentFocus() == seek) {
            switch (k) {
                case android.view.KeyEvent.KEYCODE_DPAD_LEFT:
                case android.view.KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (down) scrub(k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1, e.getRepeatCount());
                    return true;
                case android.view.KeyEvent.KEYCODE_DPAD_CENTER:
                case android.view.KeyEvent.KEYCODE_ENTER:
                    if (down && e.getRepeatCount() == 0) { if (pendingSeek >= 0) commitSeek.run(); else togglePlay(); }
                    return true;
            }
        }
        // controles escondidos ou nenhum botão selecionado: OK pausa, esquerda/direita correm 10 s (segurar acelera)
        if (!controlFocused()) {
            switch (k) {
                case android.view.KeyEvent.KEYCODE_DPAD_CENTER:
                case android.view.KeyEvent.KEYCODE_ENTER:
                    if (down && e.getRepeatCount() == 0) { togglePlay(); setControlsVisible(true); }
                    return true;
                case android.view.KeyEvent.KEYCODE_DPAD_LEFT:
                case android.view.KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (down) { setControlsVisible(true); scrub(k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1, e.getRepeatCount()); }
                    return true;
                case android.view.KeyEvent.KEYCODE_DPAD_UP:
                case android.view.KeyEvent.KEYCODE_DPAD_DOWN:
                    // cima/baixo: mostra os controles e seleciona o play (dali chega na linha do tempo, Legendas...)
                    if (down) { setControlsVisible(true); if (!playButton.requestFocus()) playButton.post(playButton::requestFocus); }
                    return true;
            }
        } else if (down) {
            scheduleHide();
            if (k == android.view.KeyEvent.KEYCODE_DPAD_DOWN || k == android.view.KeyEvent.KEYCODE_DPAD_UP) {
                // ordem fixa: voltar / (-10, play, +10) / linha do tempo / opções
                View cur = getCurrentFocus(), nxt = null;
                boolean mid = cur == playButton || cur == rwBtn || cur == ffBtn;
                if (k == android.view.KeyEvent.KEYCODE_DPAD_DOWN) nxt = cur == backBtn ? playButton : mid ? seek : cur == seek ? optBtns.get(0) : null;
                else nxt = mid ? backBtn : cur == seek ? playButton : optBtns.contains(cur) ? seek : null;
                boolean got = nxt != null && nxt.requestFocus();
                android.util.Log.d("GFPlayer", "tecla " + k + ": de " + (cur == null ? "nada" : cur.getContentDescription()) + " para " + (nxt == null ? "nada" : nxt.getContentDescription()) + " -> " + got + "; agora " + (getCurrentFocus() == null ? "nada" : getCurrentFocus().getContentDescription()));
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    // ---------- correr a linha do tempo com o controle (TV) ----------
    private long pendingSeek = -1, scrubBase = 0;
    private final Runnable commitSeek = () -> {
        if (pendingSeek < 0 || player == null) return;
        seekHoldUntil = SystemClock.uptimeMillis() + 800;
        long tgt = pendingSeek, len = player.getLength();
        userSetTime(tgt);
        pendingSeek = -1;
        userSeeking = false;
        if (len > 0) seek.setProgress(tgt / (float) len);   // a barra fica no destino até o libVLC chegar (não volta ao tempo velho)
        timeLabel.setText(format(tgt));
        seek.setScrub(false, 0f, null);
        scheduleHide();
    };

    private static String signedClock(long ms) {
        long s = Math.abs(ms) / 1000;
        String v = s >= 60 ? (s / 60) + " min" + (s % 60 != 0 ? " " + (s % 60) + " s" : "") : s + " s";
        return (ms >= 0 ? "+" : "−") + v;
    }

    private void scrub(int dir, int repeat) {
        if (player == null) return;
        long len = player.getLength();
        if (len <= 0) return;
        long step = repeat < 6 ? 10000 : repeat < 20 ? 30000 : 60000;
        if (pendingSeek < 0) { long sh = seeker.shownTarget(SystemClock.uptimeMillis()); pendingSeek = sh >= 0 ? sh : player.getTime(); scrubBase = pendingSeek; }   // um seek ainda a caminho: parte do destino dele
        pendingSeek = Math.max(0, Math.min(len - 1000, pendingSeek + dir * step));
        userSeeking = true;
        ui.removeCallbacks(hideControls);
        seek.setScrub(true, pendingSeek / (float) len, format(pendingSeek) + "   " + signedClock(pendingSeek - scrubBase));
        timeLabel.setText(format(pendingSeek));
        ui.removeCallbacks(commitSeek);
        ui.postDelayed(commitSeek, SeekCoalescer.WINDOW_MS);
    }

    private void togglePlay() {
        if (player == null) return;
        if (player.isPlaying()) { pausedByUser = true; focusPaused = false; player.pause(); holdScreen(); } else { pausedByUser = false; focusPaused = false; player.play(); holdScreen(); }
        scheduleHide();
    }

    private void skip(long ms) { skip(ms, true); }

    private void skip(long ms, boolean showControls) {
        if (player == null || loading) return;
        long now = SystemClock.uptimeMillis(), len = player.getLength();
        // a barra e o tempo saltam já para o destino; toques seguidos somam-se e seguem como UM seek quando a pessoa pára 300 ms (commitSkip)
        long t = seeker.tap(ms, now, player.getTime(), len);
        if (len > 0) seek.setProgress(t / (float) len);
        timeLabel.setText(format(t));
        ui.removeCallbacks(commitSkip);
        ui.postDelayed(commitSkip, seeker.windowMs());
        if (showControls) setControlsVisible(true);
    }

    private final Runnable commitSkip = () -> {
        if (player == null || destroyed) return;
        long t = seeker.commit();
        if (t < 0) return;
        long from = player.getTime();
        userSetTime(t);
        glog("seek: " + from + " -> " + t + " ms, faixa de legenda " + player.getSpuTrack() + ", atraso " + subDelayMs + " ms");
        ui.postDelayed(() -> { if (player != null) glog("seek: 2 s depois: posição " + player.getTime() + " ms, faixa de legenda " + player.getSpuTrack() + ", atraso " + subDelayMs + " ms, tocando=" + player.isPlaying()); }, 2000);
    };

    // ---------- só nos testes: medição do tempo entre o toque em «avançar/recuar» e o quadro novo ----------
    /** saltos pedidos ao libVLC pelo utilizador (toque, tecla, barra): a sonda conta quantos cada toque gerou */
    private int userSeekCount = 0;

    /** o seek do utilizador (toque, tecla, barra) que segue para o libVLC: regista o voo (barra retida, indicador, sem repetir o mesmo destino) */
    private void userSetTime(long ms) {
        if (player == null) return;
        long now = SystemClock.uptimeMillis(), from = player.getTime();
        if (!seeker.started(from, ms, now, player.isPlaying())) { glog("seek repetido ignorado: " + ms + " ms"); return; }
        userSeekCount++;
        slowGraceUntil = SystemClock.uptimeMillis() + 8000;   // um salto do utilizador não conta como fonte lenta
        if (probeOn) { long pn = SystemClock.uptimeMillis(); if (probeFirstIssue < 0) probeFirstIssue = pn; probeLastIssue = pn; }
        long c0 = SystemClock.uptimeMillis();
        player.setTime(ms);
        long dt = SystemClock.uptimeMillis() - c0;
        if (dt >= 8) glog("seek: setTime demorou " + dt + " ms na thread principal");
        ui.removeCallbacks(seekSpin);
        ui.postDelayed(seekSpin, SeekCoalescer.SPINNER_MS);
    }

    /** 400 ms depois do seek, se o libVLC ainda não chegou: o círculo de carregar (o mesmo do buffer), sem texto */
    private final Runnable seekSpin = () -> {
        if (player == null || destroyed) return;
        if (seeker.spinnerWanted(SystemClock.uptimeMillis())) { seekSpinning = true; spinner.setVisibility(View.VISIBLE); }
    };

    /** o libVLC chegou ao destino do seek: fora o círculo (se foi este seek que o pôs) */
    private void seekLanded() {
        ui.removeCallbacks(seekSpin);
        if (seekSpinning) { seekSpinning = false; if (!buffering) spinner.setVisibility(View.GONE); }
    }

    /** quadros mostrados pelo motor desde o início da mídia (-1 se não der) */
    private long displayedPictures() {
        try { return player == null ? -1 : player.displayedPictures(); } catch (Throwable t) { return -1; }
    }

    /** instantes (uptime) do 1.º e do último seek do utilizador durante a sonda, e do último fim de buffer; só a sonda os lê */
    private long probeFirstIssue = -1, probeLastIssue = -1, lastBufEnd = -1;
    private boolean probeOn = false;

    /** val = "delta_ms,toques,intervalo_ms": faz os toques como o botão (skip) e regista "MEDIDA ..." com os tempos desde o 1.º toque.
        quadro_ms = quando o 1.º quadro novo foi mostrado: o fim da 1.ª pausa (>= 100 ms) na contagem de quadros mostrados que começa no seek e acaba depois do último seek;
        retoma_ms = fim do buffer (evento Buffering 100 %) depois do último seek; visual_ms = barra e relógio já no destino final. */
    private void runTapsProbe(String val) {
        final String[] a = val.split(",");
        final long d = Long.parseLong(a[0].trim());
        final int n = a.length > 1 ? Integer.parseInt(a[1].trim()) : 1;
        final long gap = a.length > 2 ? Long.parseLong(a[2].trim()) : 100;
        final long from = player.getTime(), len = player.getLength();
        final long goal = Math.max(0, Math.min(len > 0 ? len - 1000 : Long.MAX_VALUE, from + d * n));
        final long t0 = SystemClock.uptimeMillis();
        final int seeks0 = userSeekCount;
        final long[] mark = {-1, -1, -1};   // visual, quadro, retoma
        final long[] pic = {displayedPictures(), 0};   // quadros mostrados; instante (desde t0) do último aumento
        final boolean statsOk = pic[0] >= 0;
        probeOn = true; probeFirstIssue = -1; probeLastIssue = -1; lastBufEnd = -1;
        glog("MEDIDA inicio toques=" + n + " delta=" + d + " de=" + from + " alvo=" + goal + " intervalo=" + gap + " estatisticas=" + statsOk);
        for (int i = 0; i < n; i++) {
            if (i == 0) skip(d, false); else ui.postDelayed(() -> { if (player != null) skip(d, false); }, i * gap);
        }
        final String want = format(goal);
        ui.post(new Runnable() { @Override public void run() {
            if (player == null) return;
            long now = SystemClock.uptimeMillis() - t0;
            if (mark[0] < 0 && now >= (n - 1) * gap && timeLabel.getText().toString().equals(want)) mark[0] = now;
            if (statsOk) {
                long c = displayedPictures();
                if (c > pic[0]) {
                    long g = now - pic[1];
                    boolean afterSeek = probeFirstIssue >= 0 && pic[1] + t0 >= probeFirstIssue - 60 && now + t0 > probeLastIssue;
                    if (mark[1] < 0 && afterSeek && g >= 100) mark[1] = now;
                    pic[0] = c; pic[1] = now;
                }
            }
            if (mark[2] < 0 && probeLastIssue >= 0 && lastBufEnd > probeLastIssue) mark[2] = lastBufEnd - t0;
            if (mark[1] >= 0 || (!statsOk && mark[2] >= 0) || now > 25000) {
                probeOn = false;
                glog("MEDIDA fim toques=" + n + " delta=" + d + " visual_ms=" + mark[0] + " quadro_ms=" + mark[1] + " retoma_ms=" + mark[2]
                    + " quadro_desde_ultimo_ms=" + (mark[1] < 0 ? -1 : mark[1] - (n - 1) * gap) + " saltos=" + (userSeekCount - seeks0)
                    + " primeiro_seek_ms=" + (probeFirstIssue < 0 ? -1 : probeFirstIssue - t0) + " tempo_final=" + player.getTime() + " alvo=" + goal);
                return;
            }
            ui.postDelayed(this, 10);
        } });
    }

    private void chooseAudio() {
        if (player == null) return;
        Engine.Track[] tracks = player.getAudioTracks();
        pickTrack("Áudio", tracks, player.getAudioTrack(), id -> { if (player == null) return; player.setAudioTrack(id); rememberAudio(id); ui.postDelayed(this::audioDeLang, 600); });
    }

    // ---------- faixa de áudio lembrada por filme ----------
    // A escolha da pessoa (por exemplo o áudio original em vez do dublado) volta quando ela retoma o filme ou o abre de novo (Continuar assistindo).
    // Guardada pelo NOME da faixa (estável no mesmo arquivo) e pelo título + nome do arquivo (não depende do hash, que chega tarde).
    private static final String TRACK_PREFS = "track-mem-1";
    private boolean audioMemDone = false;

    private String audioKey() {
        String n = null;
        try { n = SubtitleSync.fileNameOf(url, null); } catch (Throwable ignored) {}
        return pk("a:" + (metaId != null ? metaId : "u") + "|" + (n != null ? n : Integer.toHexString(url.hashCode())));
    }

    private void rememberAudio(int id) {
        try {
            Engine.Track[] at = player.getAudioTracks();
            if (at != null) for (Engine.Track d : at) if (d.id == id && d.id != -1 && d.name != null) {
                android.content.SharedPreferences.Editor ed = getSharedPreferences(TRACK_PREFS, MODE_PRIVATE).edit().putString(audioKey(), d.name);
                String lk = TrackMemory.audioKey(d.name);
                if (metaId != null && lk != null) ed.putString(pk("aser:" + EpisodeFlow.seriesIdOf(metaId)), lk);   // a língua vale em todos os episódios da série
                if (lk != null) ed.putString(pk("aglobal"), lk);                                                    // e é a preferida nos títulos novos
                ed.apply();
                glog("áudio: escolha guardada: " + d.name);
            }
        } catch (Throwable t) { glog("áudio: não guardou: " + t); }
    }

    private void restoreAudioMemory() {
        if (audioMemDone || player == null || destroyed) return;
        try {
            Engine.Track[] at = player.getAudioTracks();
            if (at == null || at.length < 3) { if (at != null && at.length > 0 && at.length < 3) audioMemDone = true; return; }   // uma só faixa (além do "Desativado"): nada a escolher
            audioMemDone = true;
            String want = getSharedPreferences(TRACK_PREFS, MODE_PRIVATE).getString(audioKey(), null);
            int cur = player.getAudioTrack();
            if (want != null) for (Engine.Track d : at) if (d.id != -1 && want.equals(d.name)) {
                if (d.id != cur) { player.setAudioTrack(d.id); glog("áudio: voltou à faixa guardada: " + d.name); }
                else glog("áudio: a faixa guardada já era a em uso: " + d.name);
                return;
            }
            // a língua lembrada para a série (ou filme); sem ela, a do perfil; sem ela, a última língua escolhida à mão em qualquer título. Nunca uma língua que o arquivo não tem.
            android.content.SharedPreferences sp = getSharedPreferences(TRACK_PREFS, MODE_PRIVATE);
            String sid = metaId == null ? null : EpisodeFlow.seriesIdOf(metaId);
            String serKey = sid == null ? null : sp.getString(pk("aser:" + sid), null);
            if (serKey == null && sid != null) serKey = TrackMemory.audioKey(sp.getString(pk("s:" + sid), null));   // memória antiga (nome da faixa)
            ArrayList<Engine.Track> real = new ArrayList<>();
            for (Engine.Track d : at) if (d.id != -1) real.add(d);
            String[] names = new String[real.size()];
            int curIdx = -1;
            for (int i = 0; i < names.length; i++) { names[i] = real.get(i).name; if (real.get(i).id == cur) curIdx = i; }
            int k = TrackMemory.decideAudio(serKey, profileAudio, sp.getString(pk("aglobal"), null), names, curIdx);
            if (k >= 0) {
                boolean fromSeries = TrackMemory.pickAudio(serKey, names, curIdx) >= 0, fromProfile = !fromSeries && profileAudio != null && TrackMemory.pickAudio("l:" + profileAudio, names, curIdx) >= 0;
                String why = fromSeries ? "a língua lembrada (da série)" : fromProfile ? "a língua do perfil (" + profileAudio + ")" : "a língua lembrada (preferida)";
                if (real.get(k).id != cur) { player.setAudioTrack(real.get(k).id); glog("áudio: " + why + ": " + real.get(k).name); }
                else if (fromProfile) glog("áudio: " + why + ": já era a faixa em uso");
            }
        } catch (Throwable t) { glog("áudio: não repôs: " + t); }
    }


    // ---------- tipo de legenda lembrado por série ----------
    // Lembra-se o TIPO da escolha (desligada / inglês / traduzida / português), nunca a faixa por número; a automática em português é o padrão (não se mexe).
    private boolean subKindDone = false;
    private int subKindTries = 0;

    private String subLabelOf(int id) {
        if (id == -1) return "Desativado";
        for (Object[] e : subEntries()) if ((Integer) e[0] == id) return (String) e[1];
        return null;
    }

    private void rememberSubKind(int id) {
        try {
            if (metaId == null || player == null) return;
            String label = subLabelOf(id);
            // a legenda da língua que o título está a usar (ex.: «Deutsch 1», «English (do vídeo)») é a escolha automática dela
            String kind = !TrackMemory.LANG_PT.equals(subLang) && label != null && label.startsWith(TrackMemory.langName(subLang)) ? TrackMemory.SUB_PT : TrackMemory.subKind(label);
            if (kind == null) return;
            subKindDone = true;
            getSharedPreferences(TRACK_PREFS, MODE_PRIVATE).edit().putString(pk("ssub:" + EpisodeFlow.seriesIdOf(metaId)), kind).apply();
            glog("legenda: tipo de escolha guardado: " + kind);
        } catch (Throwable t) { glog("legenda: não guardou o tipo: " + t); }
    }

    /** num episódio novo da mesma série repõe o tipo de legenda que a pessoa tinha (desligada / inglês / traduzida); português fica como está (automática) */
    private void restoreSubKind() {
        if (subKindDone || player == null || destroyed || metaId == null) return;
        if (userPickedSub) { subKindDone = true; return; }
        try {
            String kind = getSharedPreferences(TRACK_PREFS, MODE_PRIVATE).getString(pk("ssub:" + EpisodeFlow.seriesIdOf(metaId)), null);
            if (kind == null || TrackMemory.SUB_PT.equals(kind)) { subKindDone = true; return; }
            ArrayList<Object[]> rows = subEntries();
            String[] labels = new String[rows.size()];
            for (int i = 0; i < labels.length; i++) labels[i] = (String) rows.get(i)[1];
            int k = TrackMemory.pickSub(kind, labels);
            if (k >= 0) {
                int id = (Integer) rows.get(k)[0];
                subKindDone = true;
                userPickedSub = true;   // a escolha automática (e a tradução tardia) não a desfaz
                player.setSpuTrack(id);
                panelTrack = id;
                syncDelayToTrack(id);
                glog("legenda: tipo lembrado reposto (" + kind + ")");
                return;
            }
        } catch (Throwable t) { glog("legenda: não repôs o tipo: " + t); }
        if (++subKindTries < 40) ui.postDelayed(this::restoreSubKind, 1500);   // a inglesa/traduzida pode chegar tarde; se não vier, fica a automática
        else subKindDone = true;
    }

    // ---------- legendas em português ----------
    // Baixa as legendas (dos addons, ou direto do OpenSubtitles do serviço de origem) para arquivos .srt
    // no celular e liga no VLC. Arquivo local com extensão é o jeito mais confiável para o VLC.
    private final ArrayList<SubtitleSync.Cand> cands = new ArrayList<>();
    private final ArrayList<SubtitleSync.Cand> attached = new ArrayList<>();
    private final ArrayList<String> subLabels = new ArrayList<>();
    private boolean subsDownloaded = false, subsAttached = false, userPickedSub = false;
    private int attachTries = 0;
    /** diagnóstico mostrado no topo do menu de legendas */
    private String diagId = "A procurar legendas…", diagRef = "", diagHash = "…", diagEmb = "";
    private static final int NO_TRACK = Integer.MIN_VALUE;
    private int embeddedPtId = NO_TRACK, embeddedOtherId = NO_TRACK;   // embeddedOtherId: a embutida da língua que não é o português
    /** a referência de tempo é confiável (outro idioma que casa com o hash, ou PT que casa com o hash) */
    private volatile boolean refTrusted = false;

    static void glog(String s) { SubtitleSync.log(s); }

    private static String shortReason(String s) {
        if (s == null) return "?";
        return s.length() > 48 ? s.substring(0, 48) : s;
    }

    private static String langShort(String lang) {
        if (lang == null || lang.isEmpty()) return "?";
        if (lang.equals("eng") || lang.equals("en")) return "EN";
        return lang.toUpperCase(Locale.ROOT);
    }

    private void loadSubtitlesInBackground() {
        // pré-arranque: a duração do ficheiro pelo cabeçalho (sondagem Range de ~144 KiB), EM PARALELO com o hash e as legendas (nunca bloqueia o arranque)
        final String subsBase = gx("gfSubsBase") != null ? gx("gfSubsBase") : SubtitleSync.SUBS_BASE;   // gfSubsBase: só nos testes (addon de legendas falso)
        // addons de legendas da conta (gfSubBases; o endereço pode levar uma chave pessoal: nunca em logs). Usam-se sempre (não dependem da flag)
        final java.util.List<SubtitleAddons.Addon> subAccount = SubtitleAddons.accountAddons(getIntent().getStringExtra(PlayerFlow.X_SUB_BASES));
        SubtitleAddons.patient = tv;   // a TV é lenta: sem português, espera mais pelos addons da conta
        final String startLang = subLang;   // só se descarregam as legendas dessa língua no arranque
        final boolean otherMain = !TrackMemory.LANG_PT.equals(startLang);   // língua do perfil ou lembrada que não é o português; em português nada muda
        mainLang = startLang;
        final long[] probeBox = {0};
        final java.util.concurrent.CountDownLatch probeDone = new java.util.concurrent.CountDownLatch(1);
        final long preT0 = SystemClock.uptimeMillis();
        Thread probeT = new Thread(() -> {
            try { probeBox[0] = SourceProbe.duration(null, url, 3000); } catch (Throwable ignored) {} finally { probeDone.countDown(); }
        }, "gf-pre-sonda");
        probeT.setDaemon(true);
        probeT.start();
        new Thread(() -> {
            // 1) hash do arquivo (como o desktop do serviço de origem); o link do debrid pode demorar a resolver
            SubtitleSync.VideoHash preVh = NextPrep.hash(url);
            final SubtitleSync.SearchResult preSr = offline ? LocalSubs.parse(getIntent().getStringExtra(EXTRA_LOCAL_SUBS)) : NextPrep.search(url, metaId);
            if (offline) glog("legendas transferidas: PT=" + preSr.pt.size() + " DE=" + preSr.de.size() + " EN=" + preSr.en.size() + " de " + preSr.total);
            else if (preSr != null) glog("legendas deste episódio já preparadas no anterior: sem nova pesquisa");
            SubtitleSync.VideoHash vh = preVh != null ? preVh : SubtitleSync.computeHashTimeboxed(url, 25000);
            String fname = SubtitleSync.fileNameOf(url, vh);
            srcHash = vh.hash;
            srcName = fname;
            if (vh.hash != null) glog("hash=" + vh.hash + " tamanho=" + vh.size + " arquivo=" + fname);
            else glog("hash não calculado: " + vh.error + "; arquivo=" + fname);

            // 2) busca no addon com os extras (hash/tamanho/nome); os resultados do hash vêm primeiro
            SubtitleSync.SearchResult sr = preSr;
            if (sr == null && metaId != null && metaType != null) {
                String extras = SubtitleSync.extras(vh, fname);
                if (!extras.isEmpty()) sr = SubtitleAddons.search(subsBase, metaType, metaId, extras, fname, subAccount);
                if (sr == null || sr.pt.isEmpty() || sr.of(startLang).isEmpty()) {
                    SubtitleSync.SearchResult plain = SubtitleAddons.search(subsBase, metaType, metaId, "", fname, subAccount);
                    if (sr == null) sr = plain;
                    else {
                        if (sr.pt.isEmpty()) sr.pt.addAll(plain.pt);
                        if (sr.refs.isEmpty()) { sr.refs.addAll(plain.refs); sr.refsAssumed = plain.refsAssumed; }
                        if (sr.en.isEmpty()) sr.en.addAll(plain.en);   // inglês para a tradução no aparelho
                        sr.addOthers(plain);   // as outras línguas (só se usam quando a língua das legendas é essa)
                        if (!sr.ok) sr.ok = plain.ok;
                    }
                }
            }
            srAll = sr;   // para ir buscar as legendas da outra língua quando a pessoa a mudar
            int hashHits = 0;
            if (sr != null) {
                for (SubtitleSync.Found f : sr.pt) if (f.hashMatch) hashHits++;
                for (SubtitleSync.Found f : sr.refs) if (f.hashMatch) hashHits++;
            }
            final String hashLine = hashHits > 0 ? "sim" : vh.hash != null ? "calculado, sem casamento" : "não";
            String idLine;
            if (offline) idLine = "Filme transferido";
            else if (vh.hash == null) idLine = "Vídeo não identificado (sem hash: " + shortReason(vh.error) + ")";
            else if (sr == null || !sr.ok) idLine = "Hash calculado, mas a busca de legendas falhou";
            else if (!sr.sawMatchField) idLine = "Hash calculado (o addon não confirma a correspondência)";
            else if (hashHits > 0) idLine = "Vídeo identificado ✓";
            else idLine = "Hash calculado, sem correspondência no OpenSubtitles";
            glog(idLine + (sr != null ? "; addon: " + sr.total + " itens, PT=" + sr.pt.size() + ", referências=" + sr.refs.size()
                    + (sr.refsAssumed ? " (palpite)" : "") + ", hash igual=" + hashHits : ""));
            if (sr != null && !sr.note.isEmpty()) glog(sr.note);   // só com vários addons (flag em SubtitleAddons): quantas PT deu cada um e em quanto tempo

            ArrayList<SubtitleSync.Found> merged = new ArrayList<>();
            java.util.HashSet<String> seen = new java.util.HashSet<>();
            if (otherMain) {   // outra língua: as dela no lugar das PT (no máximo 3); as PT só se descarregam se a pessoa voltar ao português
                if (sr != null) for (SubtitleSync.Found f : sr.of(startLang)) if (seen.add(f.url)) merged.add(f);
                while (merged.size() > SubtitlePre.MAX_DE) merged.remove(merged.size() - 1);
            } else {
            if (sr != null) for (SubtitleSync.Found f : sr.pt) if (seen.add(f.url)) merged.add(f);
            for (String u : subs) if (u != null && u.startsWith("http") && seen.add(u)) merged.add(new SubtitleSync.Found(u, "1".equals(gx("gfTestHash")), "por"));   // gfTestHash: só nos testes (simula o moviehash coincidente)
            while (merged.size() > SubtitlePre.MAX_PT) merged.remove(merged.size() - 1);   // no máximo 5 legendas PT por título
            }
            // addons de tradução por IA (ex.: Auto-Subs): a 1.ª tradução de um título demora minutos, por isso NÃO entram nos downloads curtos de baixo (o filme não espera):
            // só quando não há PT humana (aiAllowed), pedem-se em segundo plano com paciência e a legenda entra no leitor quando chegar (lateAttachAi)
            SubtitleSync.Found aiFound = null;
            for (java.util.Iterator<SubtitleSync.Found> it = merged.iterator(); it.hasNext(); ) {
                SubtitleSync.Found f = it.next();
                if (f.ai) { if (aiFound == null) aiFound = f; it.remove(); }
            }
            if (aiFound != null && SubtitleAddons.aiAllowed(!merged.isEmpty(), false)) startAiSubtitle(aiFound);
            else if (aiFound != null) glog("legenda de IA ignorada: há PT humana");
            glog("candidatas para baixar: " + merged.size() + " (do site: " + subs.length + ")");

            java.io.File dir = new java.io.File(getCacheDir(), "legendas");
            if (!dir.exists()) dir.mkdirs();
            java.io.File[] old = dir.listFiles();
            if (old != null) for (java.io.File f : old) f.delete();
            // baixa várias ao mesmo tempo; cada uma é convertida para UTF-8 e só fica se for mesmo português
            java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(4);
            // referências de tempo (outro idioma, nunca mostradas)
            ArrayList<java.util.concurrent.Future<long[]>> refFut = new ArrayList<>();
            ArrayList<String> refLangs = new ArrayList<>();
            final java.util.List<String> refTextBox = java.util.Collections.synchronizedList(new ArrayList<String>());
            // referência "de palpite" (o addon não diz quem casa com o hash): outra versão do filme daria um tempo errado com cara de certo; na dúvida não usa
            if (sr != null && !sr.refsAssumed) for (SubtitleSync.Found rf : sr.refs) {
                final String ru = rf.url;
                refLangs.add(rf.lang);
                refFut.add(pool.submit((java.util.concurrent.Callable<long[]>) () -> fetchRefStarts(ru, refTextBox)));
            }
            // sem referência do hash: os tempos das falas de uma faixa de texto em OUTRO idioma que o próprio MKV traz (lidos só do índice, sem texto, uma conexão, em paralelo
            // com os downloads). São os tempos do arquivo exato que está tocando: servem de referência como a do hash (SubtitleAlign, as mesmas portas)
            java.util.concurrent.Future<EmbeddedSubs.Out> embFut = null;
            if (refFut.isEmpty() && !merged.isEmpty()) {
                final String eu = url;
                embFut = pool.submit((java.util.concurrent.Callable<EmbeddedSubs.Out>) () -> {
                    EmbeddedSubs.Src es = EmbeddedSubs.source(eu);
                    if (es == null) { EmbeddedSubs.Out o = new EmbeddedSubs.Out(); o.why = "endereço do vídeo não suportado"; return o; }
                    try { return EmbeddedSubs.foreignStarts(es, () -> false, SystemClock.uptimeMillis() + 12_000L, m -> glog(m)); }
                    finally { es.close(); }
                });
            }
            ArrayList<java.util.concurrent.Callable<SubtitleSync.Cand>> jobs = new ArrayList<>();
            for (int i = 0; i < merged.size(); i++) {
                final int n = i;
                final SubtitleSync.Found fo = merged.get(i);
                jobs.add(() -> fetchSubtitle(fo, n, new java.io.File(dir, (n + 1) + ".srt")));
            }
            ArrayList<SubtitleSync.Cand> ok = new ArrayList<>();
            try {
                for (java.util.concurrent.Future<SubtitleSync.Cand> f : pool.invokeAll(jobs, 20, java.util.concurrent.TimeUnit.SECONDS)) {
                    try { if (!f.isCancelled()) { SubtitleSync.Cand c = f.get(); if (c != null) ok.add(c); } } catch (Exception ignored) {}
                }
            } catch (InterruptedException ignored) {}
            ArrayList<long[]> refStarts = new ArrayList<>();
            String refLang = "";
            for (int i = 0; i < refFut.size(); i++) {
                try {
                    long[] st = refFut.get(i).get(8, java.util.concurrent.TimeUnit.SECONDS);
                    if (st != null && st.length >= 20) { refStarts.add(st); if (refLang.isEmpty()) refLang = refLangs.get(i); }
                } catch (Exception ignored) {}
            }
            refTextsAll = new ArrayList<>(refTextBox);   // v5: os textos das referências (no máximo 3), para o consenso por tempos (depois de as transferências acabarem)
            boolean embRef = false;
            if (embFut != null) {
                try {
                    EmbeddedSubs.Out eo = embFut.get(6, java.util.concurrent.TimeUnit.SECONDS);
                    if (eo.starts != null && eo.starts.length >= 20) {
                        refStarts.add(eo.starts);
                        refLang = eo.lang;
                        embRef = true;
                        glog("referência de tempo do próprio arquivo: legenda embutida " + langShort(eo.lang) + " (" + eo.starts.length + " falas lidas do índice em " + eo.ms + " ms)");
                    } else glog("sem referência embutida: " + eo.why);
                } catch (Exception e) { glog("sem referência embutida: " + e); }
            }
            final boolean fEmbRef = embRef;
            pool.shutdownNow();
            String[] testRefs = (BuildConfig.GF_BENCH ? getIntent().getStringArrayExtra("gfTestRefs") : null); // só para os testes: referências de tempo conhecidas (links de legendas)
            if (testRefs != null) { for (String tr : testRefs) { long[] st = fetchRefStarts(tr, refTextBox); if (st != null && st.length >= 20) refStarts.add(st); } refTextsAll = new ArrayList<>(refTextBox); }
            refStartsAll = new ArrayList<>(refStarts);
            glog("legendas " + startLang.toUpperCase(Locale.ROOT) + " válidas: " + ok.size() + " de " + merged.size() + "; referências baixadas: " + refStarts.size());

            // 3) alinha cada legenda PT à referência (escala x deslocamento)
            StringBuilder lg = new StringBuilder("alinhamento com " + refStarts.size() + " referência(s):");
            SubtitleSync.AlignReport ar = SubtitleSync.alignAll(ok, refStarts, lg);
            int nAligned = ar.aligned;
            for (SubtitleSync.Cand c : ok) c.refEmb = fEmbRef && ar.refKind.equals("outro idioma");   // v4 passo 3 / X1
            glog(lg.toString() + "\n  alinhadas: " + nAligned);
            String refLine;
            if (ar.refKind.equals("outro idioma")) refLine = "outro idioma (" + langShort(refLang) + ")" + (fEmbRef ? ", do próprio arquivo" : sr != null && sr.refsAssumed ? ", palpite" : ", do hash") + (nAligned == 0 ? ", nenhuma legenda casou" : "");
            else if (ar.refKind.equals("PT do hash")) refLine = "PT do hash";
            else if (ar.refKind.equals("consenso")) refLine = "nenhuma de tempo; consenso entre " + ar.ptCount + " PT (maior grupo: " + ar.consensusMax + ") escolhe a legenda certa, não alinha";
            else refLine = (sr != null && sr.refsAssumed && !sr.refs.isEmpty()) ? "nenhuma (o addon não confirma o hash: referência de palpite ignorada)"
                    : (sr != null && !sr.refs.isEmpty()) ? "nenhuma (a referência não baixou)" : "nenhuma";

            // pré-arranque: com a duração do ficheiro já à mão (espera no máximo ~600 ms por ela), a legenda mais compatível fica à frente e a escala de fps provada entra ANTES de a
            // legenda ser ligada; sem resposta a tempo, arranca-se como sempre e a mesma conta corre com a duração do leitor (SubtitleSync.rank)
            long preMs = 0;
            long preWait0 = SystemClock.uptimeMillis();
            try { if (probeDone.await(SubtitlePre.PRE_WAIT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)) preMs = probeBox[0]; } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
            final long preWaitedMs = SystemClock.uptimeMillis() - preWait0;
            final long fPreMs = preMs;
            StringBuilder preLg = new StringBuilder();
            if (preMs >= SourceVersion.MIN_REAL_MS) SubtitleSync.prepareByDuration(ok, preMs, fname, preLg);
            glog("pré-arranque: duração do ficheiro pelo cabeçalho " + (preMs > 0 ? preMs / 1000 + " s" : "não chegou a tempo (usa a do leitor)") + "; espera extra " + preWaitedMs + " ms (sonda " + (SystemClock.uptimeMillis() - preT0) + " ms desde o início, " + SourceProbe.lastBytes + " bytes)" + preLg);
            boolean anyHashPre = false;
            ArrayList<Long> endsL = new ArrayList<>();
            ArrayList<Integer> fpsL = new ArrayList<>();
            for (SubtitleSync.Cand c : ok) { if (c.hashMatch) anyHashPre = true; if (c.lastMs > 0) { endsL.add(c.lastMs); fpsL.add(c.fpsMilli); } }
            final long[] preEnds = new long[endsL.size()];
            final int[] preFps = new int[endsL.size()];
            for (int i = 0; i < preEnds.length; i++) { preEnds[i] = endsL.get(i); preFps[i] = fpsL.get(i); }
            final boolean fAnyHashPre = anyHashPre;

            final boolean other = SubtitleSync.otherVideo(ok, fEmbRef, ar);
            final java.util.List<long[]> ptStarts = new ArrayList<>();
            if (other) for (SubtitleSync.Cand c : ok) if (c.text != null) ptStarts.add(SubtitleAlign.alignStarts(c.text));
            if (ar.pieced > 0) refLine += "; " + ar.pieced + " por partes (cortes)";
            if (ar.freeScaled > 0) refLine += "; " + ar.freeScaled + " com escala livre";
            refTrusted = (ar.refKind.equals("outro idioma") && (fEmbRef || sr != null && !sr.refsAssumed)) || ar.refKind.equals("PT do hash");
            final String fIdLine = idLine, fRefLine = refLine;
            final java.util.List<SubtitleSync.Found> enForTr = sr == null ? null : new ArrayList<>(sr.en);
            ui.post(() -> {
                try {
                    candsOf(startLang).addAll(ok);
                    loadedLangs.add(mainLang);
                    candsSnap = new ArrayList<>(ok); diagId = fIdLine; diagRef = fRefLine; diagHash = hashLine; subsDownloaded = true; attachReadySubs();
                } finally {
                    // com 0 candidatas PT e 0 referências também se chega aqui: a decisão da tradução não depende de haver legendas baixadas
                    try { offerEnglish(enForTr); } catch (Throwable th) { glog("legenda em inglês: " + th); }
                    trEnglish = enForTr == null ? new ArrayList<SubtitleSync.Found>() : enForTr;
                    otherVideo = other;
                    tradutorFor(subLang);
                    if (other) {
                        glog("VIDEO_OUTRO: nenhuma legenda do título bate com a do próprio vídeo");
                        if (flow == null) otherVideoNotice(); else flow.swapOther(ptStarts, preEnds, preFps, fPreMs, this::otherVideoNotice);
                    }
                }
                if (flow != null && fPreMs >= SourceVersion.MIN_REAL_MS) flow.preVersion(fPreMs, preEnds, preFps, fAnyHashPre);   // fonte de outra versão ANTES de tocar (só com prova)
            });
        }).start();
    }

    // ---------- o perfil em uso ----------
    /** id do perfil ("" = sem perfil: chaves antigas); profileSub/profileAudio = as línguas dele (null = não pede) */
    private String profileId = "", profileSub = null, profileAudio = null;
    private String[] langChoices = {TrackMemory.LANG_PT, TrackMemory.LANG_EN};

    private void initProfile() {
        String id = getIntent().getStringExtra("gfPerfil");
        profileId = id == null ? "" : id.replaceAll("[^A-Za-z0-9_-]", "");
        profileSub = TrackMemory.normSubLang(getIntent().getStringExtra("gfSubLang"));
        profileAudio = TrackMemory.normSubLang(getIntent().getStringExtra("gfAudioLang"));
        CrashReporter.perfil = TrackMemory.shortProfile(profileId);
        CrashReporter.audioLang = profileAudio == null ? "-" : profileAudio;
        glog("perfil=" + CrashReporter.perfil + " legendas=" + (profileSub == null ? "-" : profileSub) + " áudio=" + CrashReporter.audioLang);
    }

    /** a chave do que se lembra, por perfil */
    private String pk(String k) { return TrackMemory.scoped(profileId, k); }

    // ---------- língua das legendas do título: a do perfil, a escolhida à mão, ou português ----------
    // Lembrada por perfil e por série (os episódios seguintes herdam) ou filme. Sem nada lembrado vale a língua do perfil; sem ela é português, exceto com áudio alemão em uso.
    // Em português o caminho é o de sempre; as das outras línguas só se descarregam quando a língua passa a ser essa (perfil, escolha no painel, lembrada, ou áudio alemão).
    private volatile String subLang = TrackMemory.LANG_PT;
    /** a língua que o arranque descarregou (a lembrada ao abrir) */
    private String mainLang = TrackMemory.LANG_PT;
    /** a pessoa escolheu a língua (ou há uma lembrada): o áudio alemão já não a muda */
    private boolean subLangExplicit = false;
    private String subLangPrev = null;   // o que estava guardado antes de a pessoa escolher agora (para repor se não houver legendas alemãs)
    private boolean subLangJustSaved = false;
    private volatile SubtitleSync.SearchResult srAll;
    private final java.util.HashMap<String, ArrayList<SubtitleSync.Cand>> otherCands = new java.util.HashMap<>();
    /** as candidatas descarregadas de uma língua ("pt" = cands, como sempre) */
    private ArrayList<SubtitleSync.Cand> candsOf(String lang) {
        if (TrackMemory.LANG_PT.equals(lang)) return cands;
        ArrayList<SubtitleSync.Cand> l = otherCands.get(lang);   // get/put: computeIfAbsent só existe a partir do Android 7 (API 24)
        if (l == null) otherCands.put(lang, l = new ArrayList<>());
        return l;
    }
    private final java.util.HashSet<String> loadedLangs = new java.util.HashSet<>();
    private boolean extraLoading = false, focusLangNext = false;
    /** as inglesas dos addons (a fonte da tradução); null = a procura ainda não acabou */
    private java.util.List<SubtitleSync.Found> trEnglish;
    private final ArrayList<TextView> panelLangViews = new ArrayList<>();

    private String subLangKey() { return metaId == null ? null : TrackMemory.subLangKey(EpisodeFlow.seriesIdOf(metaId)); }

    private String savedSubLang() {
        try { String k = subLangKey(); return k == null ? null : TrackMemory.normSubLang(getSharedPreferences(TRACK_PREFS, MODE_PRIVATE).getString(pk(k), null)); } catch (Throwable t) { return null; }
    }

    private void saveSubLang(String lang) {
        try {
            String k = subLangKey();
            if (k == null) return;
            android.content.SharedPreferences.Editor ed = getSharedPreferences(TRACK_PREFS, MODE_PRIVATE).edit();
            if (lang == null) ed.remove(pk(k)); else ed.putString(pk(k), lang);
            ed.apply();
        } catch (Throwable t) { glog("língua das legendas: não guardou: " + t); }
    }

    /** ao abrir: a língua lembrada (deste perfil) para a série/filme; senão a do perfil; senão português (o áudio alemão pode pedir alemão mais tarde, ver audioDeLang) */
    private void initSubLang() {
        String r = savedSubLang();
        subLang = TrackMemory.decideSubLang(r, profileSub, null);
        subLangExplicit = r != null || profileSub != null;
        mainLang = subLang;
        langChoices = TrackMemory.langChoices(profileSub, subLang);
        if (gx("gfLinguas") != null) {   // só nos testes: mais línguas na linha
            java.util.LinkedHashSet<String> l = new java.util.LinkedHashSet<>(java.util.Arrays.asList(langChoices));
            l.addAll(java.util.Arrays.asList(gx("gfLinguas").split(",")));
            langChoices = l.toArray(new String[0]);
        }
        CrashReporter.subLang = subLang;
        glog("língua das legendas: " + subLang + (r != null ? " (lembrada)" : profileSub != null ? " (do perfil)" : " (omissão)"));
    }

    /** sem língua lembrada, áudio alemão em uso pede legendas alemãs (o episódio seguinte repete-o pelo áudio lembrado da série) */
    private void audioDeLang() {
        try {
            if (player == null || destroyed || subLangExplicit || userPickedSub || TrackMemory.LANG_DE.equals(subLang)) return;   // legenda desligada ou escolhida à mão: não se mexe
            Engine.Track[] at = player.getAudioTracks();
            int cur = player.getAudioTrack();
            String key = null;
            if (at != null) for (Engine.Track d : at) if (d.id == cur && d.id != -1) key = TrackMemory.audioKey(d.name);
            if (TrackMemory.LANG_DE.equals(TrackMemory.decideSubLang(null, key))) {
                glog("áudio alemão em uso: as legendas passam a alemão");
                switchSubLang(TrackMemory.LANG_DE, false);
            }
        } catch (Throwable t) { glog("língua das legendas pelo áudio: " + t); }
    }

    /** a legenda baixada é da língua mostrada? (a inglesa vale em todas) */
    private boolean candVisible(SubtitleSync.Cand c) {
        if (c == null || c == enCand) return true;
        return SubtitleSync.otherLangOf(c.lang).equals(subLang);
    }

    private int langIndexOf(SubtitleSync.Cand c) {
        int n = 0;
        String l = SubtitleSync.otherLangOf(c.lang);
        for (SubtitleSync.Cand a : attached) { if (a != enCand && SubtitleSync.otherLangOf(a.lang).equals(l)) n++; if (a == c) return n; }
        return n + 1;
    }

    /** o arranque acabou de ligar as suas legendas: se entretanto a língua mudou, mostra a outra; sem nenhuma da língua avisa */
    private void onMainAttached() {
        if (!subLang.equals(mainLang)) { ui.post(() -> showLang(subLang)); return; }
        if (!TrackMemory.LANG_PT.equals(subLang) && candsOf(subLang).isEmpty() && findEmbeddedOther(subLang, player == null ? null : player.getSpuTracks(), true) == NO_TRACK) ui.post(this::noLang);   // o arranque nessa língua não achou nenhuma
    }

    private void switchSubLang(final String lang, final boolean user) {
        if (player == null || destroyed) return;
        if (lang.equals(subLang)) return;
        trWaiting = false;
        subLang = lang;
        CrashReporter.subLang = lang;
        if (user) {
            subLangExplicit = true;
            userPickedSub = true;   // a escolha automática não a desfaz
            subLangPrev = savedSubLang();
            subLangJustSaved = true;
            saveSubLang(lang);
        }
        glog("língua das legendas: " + lang + (user ? " (escolha da pessoa)" : " (pelo áudio)"));
        showLang(lang);
    }

    private void showLang(final String lang) {
        if (player == null || destroyed || isFinishing() || !subsAttached) return;
        candsSnap = new ArrayList<>(candsOf(lang));
        tradutorFor(lang);
        if (!loadedLangs.contains(lang)) { rebuildPanelForLang(); loadExtraLang(lang); return; }
        selectLangBest(lang, 12);
    }

    /** liga a melhor legenda da língua (a embutida primeiro, como em português; senão a primeira baixada, que é a melhor pela ordem do motor); sem nenhuma noutra língua avisa e volta ao português */
    private void selectLangBest(final String lang, final int tries) {
        if (player == null || destroyed || isFinishing() || !lang.equals(subLang)) return;
        final boolean pt = TrackMemory.LANG_PT.equals(lang);
        Engine.Track[] t = player.getSpuTracks();
        boolean haveDl = false;
        for (SubtitleSync.Cand c : attached) if (c != enCand && SubtitleSync.otherLangOf(c.lang).equals(lang)) haveDl = true;
        int id = pt ? findEmbeddedPt(t, !haveDl) : findEmbeddedOther(lang, t, !haveDl);
        boolean pending = false;
        if (id == NO_TRACK) {
            int idx = -1;
            for (int i = 0; i < attached.size(); i++) { SubtitleSync.Cand c = attached.get(i); if (c != enCand && SubtitleSync.otherLangOf(c.lang).equals(lang)) { idx = i; break; } }
            if (idx >= 0 && t != null) {
                int n = 0;
                for (Engine.Track d : t) { if (d.id == -1 || !isDownloaded(d.id)) continue; if (n++ == idx) { id = d.id; break; } }
                if (id == NO_TRACK) pending = true;   // a faixa ainda não apareceu no leitor
            }
        }
        if (pending && tries > 0) { ui.postDelayed(() -> selectLangBest(lang, tries - 1), 300); return; }
        if (id == NO_TRACK) {
            if (!pt) { noLang(); return; }
            player.setSpuTrack(-1);   // sem legendas portuguesas: nada ligado (como no arranque)
            panelTrack = -1;
            syncDelayToTrack(-1);
            glog("legendas PT: não há para ligar");
            trWaiting = trComing();
            rebuildPanelForLang();
            return;
        }
        if (pt) embeddedPtId = findEmbeddedPt(t, true); else embeddedOtherId = findEmbeddedOther(lang, t, true);
        player.setSpuTrack(id);
        panelTrack = id;
        syncDelayToTrack(id);
        subLangJustSaved = false;
        rememberSubKind(id);
        glog("língua das legendas: ligada a faixa " + id + " (" + TrackMemory.langInPt(lang) + ")");
        rebuildPanelForLang();
    }

    private void noLang() {
        final String name = TrackMemory.langInPt(subLang);
        if (trComing()) {   // não há, mas dá para traduzir: espera-se por ela em vez de voltar ao português
            glog("legendas em " + name + ": não há; a traduzir do inglês");
            notice("Não há legendas em " + name + ". A traduzir do inglês", 4000);
            trWaiting = true;
            subLangJustSaved = false;
            rebuildPanelForLang();
            return;
        }
        glog("legendas em " + name + ": não há (nem baixadas nem embutidas)");
        notice("Não há legendas em " + name + " para este título", 4000);
        if (subLangJustSaved) { saveSubLang(subLangPrev); subLangJustSaved = false; }   // a escolha de agora não fica lembrada: não havia
        subLang = TrackMemory.LANG_PT;
        CrashReporter.subLang = subLang;
        showLang(TrackMemory.LANG_PT);
    }

    /** descarrega, acerta e liga as legendas da língua que o arranque não descarregou (a lista vem da pesquisa dos addons já feita) */
    private void loadExtraLang(final String lang) {
        if (extraLoading) return;
        final boolean pt = TrackMemory.LANG_PT.equals(lang);
        final String code = lang.toUpperCase(Locale.ROOT);
        final SubtitleSync.SearchResult sr = srAll;
        final ArrayList<SubtitleSync.Found> list = new ArrayList<>();
        if (sr != null) for (SubtitleSync.Found f : sr.of(lang)) if (!f.ai && list.size() < (pt ? SubtitlePre.MAX_PT : SubtitlePre.MAX_DE)) list.add(f);
        if (list.isEmpty()) { loadedLangs.add(lang); showLang(lang); return; }
        extraLoading = true;
        final ArrayList<long[]> refs = new ArrayList<>(refStartsAll);
        glog("legendas " + code + ": a descarregar " + list.size() + " (a língua mudou)");
        new Thread(() -> {
            java.io.File dir = new java.io.File(getCacheDir(), "legendas");
            if (!dir.exists()) dir.mkdirs();
            java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(3);
            ArrayList<java.util.concurrent.Callable<SubtitleSync.Cand>> jobs = new ArrayList<>();
            for (int i = 0; i < list.size(); i++) {
                final int n = i;
                final SubtitleSync.Found fo = list.get(i);
                jobs.add(() -> fetchSubtitle(fo, n, new java.io.File(dir, lang + "-" + (n + 1) + ".srt")));
            }
            final ArrayList<SubtitleSync.Cand> ok = new ArrayList<>();
            try {
                for (java.util.concurrent.Future<SubtitleSync.Cand> f : pool.invokeAll(jobs, 20, java.util.concurrent.TimeUnit.SECONDS)) {
                    try { if (!f.isCancelled()) { SubtitleSync.Cand c = f.get(); if (c != null) ok.add(c); } } catch (Exception ignored) {}
                }
            } catch (InterruptedException ignored) {}
            pool.shutdownNow();
            StringBuilder lg = new StringBuilder("alinhamento (" + code + ") com " + refs.size() + " referência(s):");
            try { SubtitleSync.alignAll(ok, refs, lg); } catch (Throwable th) { lg.append(" erro ").append(th); }
            glog(lg.toString() + "\n  válidas: " + ok.size() + " de " + list.size());
            ui.post(() -> attachExtra(lang, ok));
        }, "gf-legendas-" + lang).start();
    }

    private void attachExtra(final String lang, final ArrayList<SubtitleSync.Cand> ok) {
        extraLoading = false;
        loadedLangs.add(lang);
        if (player == null || destroyed || isFinishing()) return;
        final String code = lang.toUpperCase(Locale.ROOT);
        if (!ok.isEmpty()) {
            candsOf(lang).addAll(ok);
            StringBuilder lg = new StringBuilder("ranking das legendas (" + code + "):");
            ArrayList<SubtitleSync.Cand> use = SubtitleSync.rank(ok, Math.max(0, player.getLength()), srcName, lg);
            glog(lg.toString());
            for (int i = 0; i < use.size() && i < 6; i++) {
                SubtitleSync.Cand c = use.get(i);
                { Uri b = blankSubtitle((TrackMemory.LANG_PT.equals(lang) ? 300 : 200 + 10 * java.util.Arrays.asList(SubtitleSync.OTHER_LANGS).indexOf(lang)) + i); if (b != null) c.uri = b; }
                try {
                    player.addSlave(0 /* legenda */, c.uri, false);
                    addedSubs++;
                    attached.add(c);
                    subLabels.add(variantLabel(c, i + 1) + (c.sparse ? " (poucas falas)" : ""));
                } catch (Exception ignored) {}
            }
            glog("legendas " + code + ": " + use.size() + " no menu");
        }
        showLang(subLang);   // se a pessoa mudou outra vez entretanto, mostra a que ficou
    }

    /** o painel aberto passa a mostrar a lista da língua escolhida (também na TV, com o foco na linha «Língua») */
    private void rebuildPanelForLang() {
        if (!subPanelOpen || detailsView != null || subPanel == null) return;
        if (subPanel.getParent() == null) return;
        int y = panelScroll == null ? 0 : panelScroll.getScrollY();
        focusLangNext = true;
        closeSubPanel();
        openSubPanel();
        if (panelScroll != null) { final android.widget.ScrollView s = panelScroll; s.post(() -> s.scrollTo(0, y)); }
    }

    private void stylePill(TextView v, boolean sel) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(14));
        g.setColor(sel ? 0x33E50914 : 0x14FFFFFF);
        boolean foc = v.hasFocus();
        g.setStroke(dp(foc ? 3 : 1), foc ? 0xFFFFFFFF : sel ? PlayerUi.RED : 0x1FFFFFFF);
        v.setBackground(g);
        v.setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }

    /** a linha «Língua: Português · English» no topo da lista do painel (mesmo estilo das linhas; a escolhida destacada) */
    private void addLangRow() {
        panelLangViews.clear();
        // o áudio alemão pode ter mudado a língua depois de abrir: a que está em uso aparece sempre
        if (!java.util.Arrays.asList(langChoices).contains(subLang)) { langChoices = java.util.Arrays.copyOf(langChoices, langChoices.length + 1); langChoices[langChoices.length - 1] = subLang; }
        if (langChoices.length < 2) return;   // só há uma: não há nada para escolher
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView lab = text("Língua:", 13, false);
        lab.setTextColor(0xFFA0A0A0);
        lab.setPadding(dp(2), 0, dp(8), 0);
        row.addView(lab, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        for (int i = 0; i < langChoices.length; i++) {
            final String lg = langChoices[i];
            final TextView v = text("", 13, false);
            v.setText(TrackMemory.langName(lg));
            v.setGravity(Gravity.CENTER);
            v.setSingleLine(true);
            v.setPadding(dp(8), dp(8), dp(8), dp(8));
            v.setMinimumHeight(dp(42));
            v.setFocusable(true);
            v.setClickable(true);
            v.setContentDescription(TrackMemory.langName(lg));
            final boolean sel = lg.equals(subLang);
            v.setSelected(sel);
            stylePill(v, sel);
            v.setOnFocusChangeListener((x, has) -> stylePill(v, lg.equals(subLang)));
            v.setOnClickListener(x -> switchSubLang(lg, true));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = i == 0 ? 0 : dp(6);
            row.addView(v, lp);
            panelLangViews.add(v);
        }
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = dp(6);
        panelList.addView(row, rlp);
    }

    // ---------- legenda de addon de tradução por IA: em segundo plano, entra quando chegar ----------
    private volatile boolean aiSubStarted = false, aiSubPending = false;

    private void startAiSubtitle(final SubtitleSync.Found fo) {
        if (aiSubStarted) return;
        aiSubStarted = true;
        aiSubPending = true;
        final String name = fo.origin.isEmpty() ? "IA" : fo.origin;
        glog("legenda de IA (" + name + "): a pedir em segundo plano (até " + AiSubs.TOTAL_MS / 1000 + " s, repete respostas provisórias); o filme não espera");
        Thread t = new Thread(() -> {
            long t0 = SystemClock.uptimeMillis();
            HttpFetch.Patient p = AiSubs.fetch(fo.url, AiSubs.TOTAL_MS);
            aiSubPending = false;
            if (destroyed) return;
            if (p.broken) {
                // erro de conta/chave do addon (não é tradução em curso): parou já, nada foi mostrado; fica marcado como mal configurado até a app reiniciar (sem endereço nem chave em lado nenhum)
                AiSubs.markBroken(fo.origin, p.why);
                final String wmsg = AiSubs.warningText(name, p.why);
                ui.post(() -> {
                    glog("legenda de IA (" + name + "): " + (AiSubs.PLAN_WHY.equals(p.why) ? AiSubs.PLAN_WHY : AiSubs.BROKEN_WHY) + " (" + p.attempts + " pedido(s), " + (SystemClock.uptimeMillis() - t0) / 1000 + " s); não volta a ser pedida nesta sessão");
                    if (!destroyed && AiSubs.takeWarning()) notice(wmsg, 6000);
                });
                return;
            }
            if (p.body == null) { ui.post(() -> glog("legenda de IA (" + name + "): não chegou (" + p.why + ", " + p.attempts + " tentativas, " + (SystemClock.uptimeMillis() - t0) / 1000 + " s)" + (p.sample != null ? "; a resposta nunca veio em português, falas: " + AiSubs.sampleCues(p.sample) : ""))); return; }
            java.io.File dir = new java.io.File(getCacheDir(), "legendas");
            if (!dir.exists()) dir.mkdirs();
            SubtitleSync.Cand c = candFromText(fo, 900, new java.io.File(dir, "ia-1.srt"), AiSubs.toPortuguese(SubtitleText.decode(p.body)));
            if (c == null) { ui.post(() -> glog("legenda de IA (" + name + "): chegou mas não é português")); return; }
            // espera (no máximo 2 min) pelo fim do arranque das outras legendas para entrar depois delas, sem mexer na ordem das faixas
            for (int i = 0; i < 240 && !subsDownloaded && !destroyed; i++) { try { Thread.sleep(500); } catch (InterruptedException ie) { return; } }
            if (destroyed) return;
            final long ms = SystemClock.uptimeMillis() - t0;
            ui.post(() -> { glog("legenda de IA (" + name + "): chegou em " + ms / 1000 + " s (" + p.attempts + " tentativas)"); lateAttachAi(c, name, 0); });
        }, "gf-ia-legenda");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.start();
    }

    /** a legenda de IA chegou depois do arranque: junta-a como mais uma faixa (a última) e, se não há nenhuma PT melhor nem escolha da pessoa, ativa-a */
    private void lateAttachAi(final SubtitleSync.Cand c, final String name, int tries) {
        if (player == null || destroyed || isFinishing()) return;
        if (!subsAttached) { if (tries < 60) ui.postDelayed(() -> lateAttachAi(c, name, tries + 1), 1000); return; }
        if (!cands.isEmpty()) { glog("legenda de IA ignorada: entretanto há PT humana"); return; }
        Engine.Track[] tr = player.getSpuTracks();
        boolean embFull = embeddedPtId != NO_TRACK && findEmbeddedPt(tr, false) != NO_TRACK;   // PT embutida completa: não precisa de IA (a "forçada" não conta)
        if (embFull) { glog("legenda de IA ignorada: o ficheiro traz PT embutida"); return; }
        Uri b = blankSubtitle(70);
        if (b == null) return;
        c.uri = b;
        final java.util.HashSet<Integer> before = trackIds();
        try { player.addSlave(0 /* legenda */, b, false); }
        catch (Throwable th) { glog("legenda de IA: o libVLC não aceitou a faixa: " + th); return; }
        addedSubs++;
        attached.add(c);
        cands.add(c);
        candsSnap = new ArrayList<>(cands);
        subLabels.add("Português (tradução por IA)");
        awaitNewTrack(before, 24, id -> {
            if (id == null || player == null || destroyed) { glog("legenda de IA: o libVLC não mostrou a faixa nova"); return; }
            if (!TrackMemory.LANG_PT.equals(subLang)) return;   // as legendas estão noutra língua: fica só no menu do português
            if (userPickedSub) { notice("Legenda traduzida por IA disponível no menu de legendas", 4000); return; }
            player.setSpuTrack(id);
            panelTrack = id;
            syncDelayToTrack(id);
            notice("Legenda em português (" + name + ", tradução por IA) pronta", 4000);
        });
    }

    // ---------- tradução no aparelho (só telemóvel; a TV nunca): ver TradutorFlow ----------
    private TradutorFlow tradutor;
    private String trLang;           // a língua para que se está a traduzir (null = ainda nenhuma)
    private boolean trAuto, trFailed;   // arrancou sozinha / acabou sem legenda
    private boolean trWaiting;       // a pessoa mudou para esta língua e só falta a tradução: liga-se quando chegar

    /** a tradução segue a língua das legendas: uma de cada vez; a que já mostra falas acaba primeiro (fica no menu da língua dela) */
    private void tradutorFor(final String lang) {
        if (trEnglish == null || !lang.equals(subLang) || lang.equals(trLang) || !TradutorRegras.target(lang) || player == null || destroyed) return;
        if (trPartial && tradutor != null && tradutor.active()) { ui.postDelayed(() -> tradutorFor(lang), 2000); return; }
        if (tradutor != null) { tradutor.cancel(); tradutor = null; CrashReporter.analiseHook = null; }
        trCand = null; trPartial = false; trFailed = false; trAuto = false;
        trLang = lang;
        try { startTradutor(trEnglish); } catch (Throwable th) { glog("tradução no aparelho: erro ao arrancar: " + th); }
    }

    /** há inglesa e a tradução automática desta língua ainda pode chegar */
    private boolean trComing() { return trAuto && !trFailed && subLang.equals(trLang) && (trCand != null || canTranslate()); }

    /** a tradução automática acabou sem legenda: se não há mais nada nesta língua, faz-se como sempre (avisa e volta ao português) */
    private void trGaveUp(String lang) {
        if (destroyed || isFinishing() || !lang.equals(trLang) || trFailed) return;
        trFailed = true;
        if (!TrackMemory.LANG_PT.equals(lang) && lang.equals(subLang) && trCand == null && subsAttached && loadedLangs.contains(lang)) selectLangBest(lang, 0);
    }
    private volatile SubtitleSync.Cand trCand;
    private boolean trPartial;   // a faixa traduzida ainda está a receber falas
    private int trLines;
    private volatile long posSnap;   // a posição do filme, para as threads de fundo

    // ---------- inglês no painel (só telemóvel): é uma opção para a pessoa escolher; a app nunca o liga sozinha ----------
    private SubtitleSync.Cand enCand;

    private void offerEnglish(final java.util.List<SubtitleSync.Found> en) { offerEnglish(en, 0); }

    private void offerEnglish(final java.util.List<SubtitleSync.Found> en, int tries) {
        if (tv || player == null || destroyed || isFinishing() || TrackMemory.LANG_EN.equals(subLang)) return;   // com as legendas em inglês já são a lista principal
        if (!subsAttached) { if (tries < 60) ui.postDelayed(() -> offerEnglish(en, tries + 1), 1000); return; }   // as faixas do ficheiro só se conhecem depois de o vídeo arrancar
        int emb = SubLang.pickEnglish(trackIdsOf(player.getSpuTracks()), trackNamesOf(player.getSpuTracks()), embeddedSpu);
        if (emb != SubLang.NONE) { glog("inglês no menu: a do vídeo (faixa " + emb + ")"); return; }
        if (en == null || en.isEmpty()) { glog("inglês no menu: não há"); return; }
        final ArrayList<SubtitleSync.Found> list = new ArrayList<>(en);
        Thread t = new Thread(() -> {
            for (SubtitleSync.Found fo : list) {
                final String text = fetchText(fo.url);
                if (destroyed) return;
                if (text == null || !TradutorRegras.isEnglishSrt(text)) continue;
                final SubtitleSync.Cand c = new SubtitleSync.Cand();
                c.url = fo.url; c.text = text; c.rawText = text; c.lastMs = lastCueEnd(text); c.rank = 950; c.hashMatch = fo.hashMatch; c.rel = fo.rel; c.origin = fo.origin; c.lang = "eng"; c.fpsMilli = fo.fpsMilli;
                ui.post(() -> attachEnglish(c));
                return;
            }
            glog("inglês no menu: nenhuma do addon serviu");
        }, "gf-ingles");
        t.setDaemon(true);
        t.start();
    }

    private void attachEnglish(SubtitleSync.Cand c) {
        if (player == null || destroyed || isFinishing() || enCand != null) return;
        Uri b = blankSubtitle(72);
        if (b == null) return;
        c.uri = b;
        final java.util.HashSet<Integer> before = trackIds();
        final int active = player.getSpuTrack();
        try { player.addSlave(0 /* legenda */, b, false); } catch (Throwable th) { glog("legenda em inglês: o libVLC não aceitou a faixa: " + th); return; }
        enCand = c;
        addedSubs++;
        attached.add(c);   // só em attached (a ordem das faixas): em cands contaria como PT
        subLabels.add(SubLang.ENGLISH);
        glog("inglês no menu: a do addon");
        // se o libVLC a ligou por conta própria, volta-se à que estava
        awaitNewTrack(before, 24, id -> { if (id != null && player != null && !destroyed && !userPickedSub && player.getSpuTrack() == id) player.setSpuTrack(active); });
    }

    private static int[] trackIdsOf(Engine.Track[] t) { int[] o = new int[t == null ? 0 : t.length]; for (int i = 0; i < o.length; i++) o[i] = t[i].id; return o; }
    private static String[] trackNamesOf(Engine.Track[] t) { String[] o = new String[t == null ? 0 : t.length]; for (int i = 0; i < o.length; i++) o[i] = t[i].name; return o; }

    private boolean embeddedFull(String lang) {
        if (player == null) return false;
        return !TrackMemory.LANG_PT.equals(lang) ? findEmbeddedOther(lang, player.getSpuTracks(), false) != NO_TRACK : embeddedPtId != NO_TRACK && findEmbeddedPt(player.getSpuTracks(), false) != NO_TRACK;
    }

    // ---------- a tradução guardada na conta: quem traduz envia, a TV vai buscar ----------
    private String cloudBase() { return gx("gfNuvem") != null ? gx("gfNuvem") : NuvemLegendas.BASE; }
    private String cloudKey() {
        String k = gx("gfNuvemChave") != null ? gx("gfNuvemChave") : getIntent().getStringExtra("gfConta");   // a sessão da conta: posta pelo site (telemóvel) ou pelo TvBase (TV)
        return NuvemLegendas.okKey(k) ? k : null;
    }

    /** TV: a tradução que outro aparelho da conta fez deste título. Sem nenhuma legenda na língua, volta a perguntar a cada minuto (pode estar a ser feita agora no telemóvel) */
    private void cloudFetch(final String lang) {
        final String title = metaId, key = cloudKey(), base = cloudBase();
        if (key == null || !NuvemLegendas.okTitle(title)) { glog("legenda da conta: " + (key == null ? "sem sessão" : "título sem código")); return; }
        final ArrayList<SubtitleSync.Cand> mine = candsOf(lang);
        Thread t = new Thread(() -> {
            String said = "";
            for (int i = 0; i < 30 && !destroyed && lang.equals(trLang); i++) {
                String m;
                try {
                    final String[] a = NuvemLegendas.get(base, key, title, lang);
                    final String mineId = srcHash != null ? srcHash : String.valueOf(srcName);
                    if (a != null && a[1].startsWith("!") && !a[1].substring(1).equals(mineId)) m = "a que há é de outro vídeo";
                    else if (a != null) {
                        final TradutorFlow.Result r = new TradutorFlow.Result();
                        r.verified = true; r.lang = lang; r.srt = a[0]; r.engineId = "conta"; r.source = SubTranslate.Source.CONSENSUS;
                        r.sameFile = a[1].equals(mineId) || a[1].equals("!" + mineId); r.hashMatch = r.sameFile;
                        ui.post(() -> { glog("legenda da conta: recebida" + (r.sameFile ? " (mesmo ficheiro)" : "")); lateAttachTr(r); });
                        return;
                    }
                    else m = "ainda não há para este título";
                } catch (NuvemLegendas.Recusa e) { ui.post(() -> glog("legenda da conta: " + e.getMessage())); return; }
                catch (Exception e) { m = "sem ligação (" + e.getClass().getSimpleName() + ")"; }
                if (!m.equals(said)) { final String fm = said = m; ui.post(() -> glog("legenda da conta: " + fm)); }
                if (i > 0 && !mine.isEmpty()) return;   // já há legendas na língua: chega perguntar ao abrir
                SystemClock.sleep(i == 0 ? 15000 : 60000);
            }
        }, "gf-nuvem");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /** a tradução completa vai para a conta, para a TV a ter. Se falhar, tenta outra vez da próxima vez que o título abrir */
    private void cloudSend(final TradutorFlow.Result r) {
        final String title = metaId, key = cloudKey(), base = cloudBase(), what = r.lang + "|" + title;
        // «!»: só serve a quem abrir este mesmo ficheiro (o vídeo parece ser outro, a tradução dele não é a do título)
        final String file = (otherVideo ? "!" : "") + (srcHash != null ? srcHash : String.valueOf(srcName));
        if (tv || r.partial || r.srt == null || key == null || !NuvemLegendas.okTitle(title)) return;
        final android.content.Context app = getApplicationContext();
        Thread t = new Thread(() -> {
            if (NuvemLegendas.alreadySent(app, what, r.srt)) return;
            String m = "";
            for (int i = 0; i < 3; i++) {
                try {
                    if (file.startsWith("!")) {   // a conta guarda uma por título e língua: a de um vídeo errado nunca apaga a certa
                        String[] old = NuvemLegendas.get(base, key, title, r.lang);
                        if (old != null && !old[1].startsWith("!")) { m = "não guardada: já há a do vídeo certo"; break; }
                    }
                    NuvemLegendas.put(base, key, title, r.lang, file, r.srt); NuvemLegendas.markSent(app, what, r.srt); m = "guardada"; break; }
                catch (NuvemLegendas.Recusa e) { m = "não guardada: " + e.getMessage(); break; }
                catch (Exception e) { m = "não guardada: " + e.getClass().getSimpleName(); }
                SystemClock.sleep(5000);
            }
            final String fm = m;
            ui.post(() -> glog("tradução na conta: " + fm));
        }, "gf-nuvem");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private boolean benchSeeded;
    private void startTradutor(java.util.List<SubtitleSync.Found> en) {
        // só nos APK de teste (a TV do emulador não deixa escrever nos ficheiros da app): grava uma legenda verificada de mentira antes de a procurar
        if (gx("gfVerificada") != null && !benchSeeded) {
            benchSeeded = true;
            final String u = gx("gfVerificada"), fid = gx("gfVerificadaFicheiro") == null ? "" : gx("gfVerificadaFicheiro"), title = metaId;
            new Thread(() -> {
                try { TradutorFlow.putVerified(getApplicationContext(), title, fetchText(u), fid); } catch (Throwable th) { glog("teste: verificada não gravada: " + th); }
                ui.post(() -> startTradutor(en));
            }).start();
            return;
        }
        // o teste de legendas já traduziu e conferiu pelo áudio a legenda deste título: entra logo, à frente de qualquer PT (a PT dele estava errada ou faltava)
        final String lang = trLang;
        final String[] vf = TrackMemory.LANG_PT.equals(lang) ? TradutorFlow.getVerified(this, metaId) : null;   // o teste só trata do português
        if (vf != null && SubtitleText.looksPortuguese(vf[0])) {
            TradutorFlow.Result r = new TradutorFlow.Result();
            r.verified = true; r.sameFile = !vf[1].isEmpty() && vf[1].equals(srcHash != null ? srcHash : String.valueOf(srcName));
            r.srt = vf[0]; r.engineId = "verificada"; r.source = SubTranslate.Source.CONSENSUS; r.hashMatch = r.sameFile;
            glog("legenda traduzida verificada: encontrada" + (r.sameFile ? " (mesmo ficheiro)" : " (outro ficheiro: só no menu se houver PT)"));
            lateAttachTr(r);
            return;
        }
        if (tv) { cloudFetch(lang); return; }   // a TV não traduz
        final boolean settingOn = TradutorRegras.settingOn(getIntent().getStringExtra(TradutorFlow.EXTRA));
        final boolean fakeEng = !tv && "1".equals(gx("gfTrFake"));   // só nos APK de teste (emulador x86 sem a biblioteca arm64): motor de mentira
        final String cannot = fakeEng ? null : offline && !TradutorModelo.present(TradutorFlow.modelDir(this, lang)) ? "offline e o modelo não está no aparelho" : TradutorFlow.unavailable(this, tv, true);   // o aparelho não consegue: nem botão
        String off = cannot != null ? cannot : settingOn ? null : "desligada nas definições";
        trHasEnglish = en != null && !en.isEmpty();
        if (off != null) {
            glog("tradução no aparelho: desligada (" + off + ")");
            if (!tv) try { CrashReporter.analise("traducao_aparelho", "desligada", off, 1.0, 0, 0, "traducao", url, player == null ? 0 : Math.max(0, player.getLength()), 1, "tradutor=desligado\nmotivo=" + off + "\n"); } catch (Throwable ignored) {}
            if (cannot != null) return;   // só desligada nas definições: não arranca sozinha, mas o botão do painel funciona
        }
        final ArrayList<SubtitleSync.Cand> mine = candsOf(lang);   // as desta língua (a lista é sempre a mesma: as threads de fundo não mexem no mapa)
        trAuto = off == null;
        tradutor = new TradutorFlow(new TradutorFlow.Host() {
            @Override public android.content.Context ctx() { return PlayerActivity.this; }
            @Override public boolean dead() { return destroyed || isFinishing(); }
            @Override public boolean videoBusy() { return buffering; }
            @Override public boolean subsAttached() { return subsAttached; }
            @Override public boolean aiStarted() { return aiSubStarted; }
            @Override public boolean videoIsOther() { return otherVideo; }
            @Override public boolean aiPending() { return aiSubPending; }
            @Override public boolean ptAvailable() { for (SubtitleSync.Cand c : new ArrayList<>(mine)) if (c != trCand) return true; return false; }
            @Override public boolean embeddedPtFull() { return !TrackMemory.LANG_PT.equals(lang) ? player != null && findEmbeddedOther(lang, player.getSpuTracks(), false) != NO_TRACK : embeddedPtId != NO_TRACK && player != null && findEmbeddedPt(player.getSpuTracks(), false) != NO_TRACK; }
            @Override public String titleId() { return metaId; }
            @Override public String fileId() { return srcHash != null ? srcHash : String.valueOf(srcName); }
            @Override public String videoUrl() { return url; }
            @Override public String fetchText(String u) { return PlayerActivity.fetchText(u); }
            @Override public void log(String m) { ui.post(() -> glog(m)); }
            @Override public void notice(String m, int ms) { ui.post(() -> PlayerActivity.this.notice(m, ms)); }
            @Override public void deliver(TradutorFlow.Result r) { ui.post(() -> { lateAttachTr(r); cloudSend(r); }); }
            @Override public boolean testFake() { return fakeEng; }
            @Override public boolean offline() { return offline; }
            @Override public long testSlowMs() { try { return fakeEng ? Long.parseLong(gx("gfTrLento")) : 0; } catch (Throwable t) { return 0; } }
            @Override public long positionMs() { long p = posSnap; return p > 0 ? p : startMs; }
            @Override public void manualFailed(String why) { ui.post(() -> { if (destroyed || isFinishing()) return; PlayerActivity.this.notice(why, 5000); rebuildSubPanel(); }); }
            @Override public boolean metered() {
                try { android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE); return cm != null && cm.isActiveNetworkMetered(); } catch (Throwable t) { return false; }
            }
            @Override public boolean askDownload(final int mb) {
                final java.util.concurrent.CountDownLatch l = new java.util.concurrent.CountDownLatch(1);
                final boolean[] yes = {false};
                ui.post(() -> {
                    try {
                        if (destroyed || isFinishing()) { l.countDown(); return; }
                        new android.app.AlertDialog.Builder(PlayerActivity.this)
                                .setTitle(Textos.t("Tradução no aparelho"))
                                .setMessage(Textos.t("Esta rede tem limite de dados. Descarregar o modelo de tradução (" + mb + " MB, só desta vez) para ter legenda em " + TrackMemory.langInPt(lang) + " neste título?"))
                                .setPositiveButton(Textos.t("Descarregar"), (d, w) -> { yes[0] = true; l.countDown(); })
                                .setNegativeButton(Textos.t("Agora não"), (d, w) -> l.countDown())
                                .setOnCancelListener(d -> l.countDown())
                                .show();
                    } catch (Throwable t) { l.countDown(); }
                });
                try { l.await(180, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                return yes[0];
            }
            @Override public void report(String body, String result) { if (!result.equals("arrancou") && !result.equals("nao_precisa")) ui.post(() -> trGaveUp(lang)); try { CrashReporter.analise("traducao_aparelho", result, "", 1.0, 0, 0, "traducao", url, player == null ? 0 : Math.max(0, player.getLength()), 1, body); } catch (Throwable ignored) {} }
        }, en, lang);
        // o sincronizador recusou a PT (relatório "sem_confianca"): se foram todas e há inglesa que prova a versão, a tradução é último recurso válido
        CrashReporter.analiseHook = (origin, result) -> {
            if (!"automatico".equals(origin) || !"sem_confianca".equals(result)) return;
            ui.post(() -> {
                SubtitleSync.Cand ac = activeCand();
                int n = 0;
                for (SubtitleSync.Cand c : mine) if (c != trCand) n++;
                if (tradutor != null && ac != null && ac != trCand && ac != enCand) tradutor.ptNotConfirmed(ac, n);
            });
        };
        if (off == null) { if (otherVideo) tradutor.otherVideo(); else tradutor.start(); }
        rebuildSubPanel();
    }

    // ---------- botão "Traduzir do inglês" (só telemóvel) ----------
    private boolean trHasEnglish;      // há inglesas nos addons
    private int trAskedTrack = -2;     // a faixa que estava ligada quando a pessoa pediu

    /** há uma inglesa para traduzir e ainda não há tradução deste título */
    private boolean canTranslate() {
        if (tv || tradutor == null || trCand != null || player == null) return false;
        if (!subLang.equals(trLang)) return false;   // ainda está a acabar a de outra língua
        if (trHasEnglish) return true;
        Engine.Track[] t = player.getSpuTracks();
        return SubLang.pickEnglish(trackIdsOf(t), trackNamesOf(t), embeddedSpu) != SubLang.NONE;
    }

    private void onTranslateClick() {
        if (!canTranslate()) return;
        if (tradutor.busy()) { notice("Já estou a traduzir. O filme pode continuar", 3000); return; }
        trAskedTrack = player.getSpuTrack();
        tradutor.request();
        notice("A traduzir do inglês. O filme pode continuar", 4000);
        rebuildSubPanel();
    }

    /** o painel aberto mostra as faixas e o botão como estão agora */
    private void rebuildSubPanel() {
        if (tv || !subPanelOpen || detailsView != null || subPanel == null) return;
        ViewGroup p = (ViewGroup) subPanel.getParent();
        if (p == null) return;
        int y = panelScroll == null ? 0 : panelScroll.getScrollY();
        closeSubPanel();
        openSubPanel();
        if (panelScroll != null) { final android.widget.ScrollView s = panelScroll; s.post(() -> s.scrollTo(0, y)); }
    }

    /** a tradução ficou pronta: junta-a como mais uma faixa ("PT (tradução no aparelho)") e, se não há melhor nem escolha da pessoa, ativa-a */
    private void lateAttachTr(final TradutorFlow.Result r) {
        if (player == null || destroyed || isFinishing()) return;
        if (!subsAttached) { ui.postDelayed(() -> lateAttachTr(r), 1000); return; }
        final String lang = r.lang;
        if (!lang.equals(trLang)) return;   // entretanto passou-se a traduzir para outra língua
        if (trCand != null) { if (trPartial && (!r.partial || r.translated >= trLines)) growTr(r); return; }
        final ArrayList<SubtitleSync.Cand> mine = candsOf(lang);
        boolean plain = false;
        for (SubtitleSync.Cand c : mine) if (c != trCand) plain = true;
        if (plain && !r.forced && !r.manual && !r.verified) { glog("tradução no aparelho: ignorada, entretanto há PT"); return; }
        // a da conta não passa à frente da que o próprio vídeo traz (a verificada pelo teste, sim: a do vídeo estava errada)
        final boolean hasPt = plain || "conta".equals(r.engineId) && embeddedFull(lang);
        java.io.File dir = new java.io.File(getCacheDir(), "legendas");
        if (!dir.exists()) dir.mkdirs();
        SubtitleSync.Found fo = new SubtitleSync.Found("traducao:" + r.engineId, r.hashMatch, TradutorRegras.code(lang));
        fo.origin = r.verified ? "Legenda traduzida" : "Tradução no aparelho";
        SubtitleSync.Cand c = candFromText(fo, 901, new java.io.File(dir, "tr-" + lang + ".srt"), r.srt);
        if (c == null) { glog("tradução no aparelho: o resultado não passou como legenda em " + TrackMemory.langInPt(lang) + ""); return; }
        Uri b = blankSubtitle(TrackMemory.LANG_PT.equals(lang) ? 71 : 80 + java.util.Arrays.asList(SubtitleSync.OTHER_LANGS).indexOf(lang));
        if (b == null) return;
        c.uri = b;
        trCand = c;
        trPartial = r.partial;
        trLines = r.translated;
        final java.util.HashSet<Integer> before = trackIds();
        try { player.addSlave(0 /* legenda */, b, false); }
        catch (Throwable th) { glog("tradução no aparelho: o libVLC não aceitou a faixa: " + th); return; }
        addedSubs++;
        attached.add(c);
        mine.add(c);
        if (lang.equals(subLang)) candsSnap = new ArrayList<>(mine);
        subLabels.add(r.verified ? "Legenda traduzida" : TradutorRegras.label(lang));
        glog("tradução no aparelho: faixa \"" + TradutorRegras.label(lang) + "\" pronta (fonte " + r.source.label + ", " + (r.partial ? "primeiras " : "") + r.translated + " falas, " + r.translateMs / 1000 + " s" + (r.cached ? ", da cache" : "") + ")");
        if (!r.partial && !r.verified) try { CrashReporter.analise("traducao_aparelho", "ok", r.source.label, 1.0, 0, 0, "traducao", url, Math.max(0, player.getLength()), 1, TradutorFlow.reportBody(r, null, 0)); } catch (Throwable ignored) {}
        awaitNewTrack(before, 24, id -> {
            if (id == null || player == null || destroyed) { glog("tradução no aparelho: o libVLC não mostrou a faixa nova"); return; }
            if (!lang.equals(subLang)) { glog("tradução no aparelho: pronta, mas as legendas estão em " + TrackMemory.langInPt(subLang) + " (fica escondida)"); return; }
            if (r.manual && player.getSpuTrack() == trAskedTrack) { userPickedSub = true; glog("tradução pedida: ligada (faixa " + id + ")"); rememberSubKind(id); }
            else if (r.verified && (userPickedSub || hasPt && !r.sameFile)) { rebuildSubPanel(); return; }
            else if ((userPickedSub || r.manual) && !trWaiting) { rebuildSubPanel(); notice("Legenda traduzida no aparelho disponível no menu de legendas", 4000); return; }
            trWaiting = false;
            player.setSpuTrack(id);
            panelTrack = id;
            syncDelayToTrack(id);
            notice(r.verified ? "Legenda traduzida pronta" : "Legenda em " + TrackMemory.langInPt(lang) + " (tradução no aparelho) pronta", 4000);
            rebuildSubPanel();
        });
    }

    /** mais falas traduzidas para a faixa que já está no leitor: troca o texto sem tocar na faixa nem no que está no ecrã */
    private void growTr(final TradutorFlow.Result r) {
        final SubtitleSync.Cand c = trCand;
        trLines = r.translated;
        c.text = r.srt; c.rawText = r.srt;
        if (ovExec == null) startOvParse(c);
        else ovExec.execute(() -> {
            try {
                final SubtitleOverlay o = SubtitleOverlay.parse(r.srt);
                final long last = lastCueEnd(r.srt);
                ovCache.put(c, o);
                ui.post(() -> { c.lastMs = last; if (ovCand == c) ovCues = o; });
            } catch (Throwable t) { glog("tradução no aparelho: não leu as falas novas: " + t); }
        });
        if (r.partial) return;
        trPartial = false;   // completa: a partir daqui o acerto pelo áudio pode usá-la
        glog("tradução no aparelho: completa (" + r.translated + " falas, " + r.translateMs / 1000 + " s)");
        try { CrashReporter.analise("traducao_aparelho", "ok", r.source.label, 1.0, 0, 0, "traducao", url, Math.max(0, player.getLength()), 1, TradutorFlow.reportBody(r, null, 0)); } catch (Throwable ignored) {}
    }

    /** texto UTF-8 de uma legenda baixada (null se não for legenda): gzip/zip, BOM, UTF-16, cp1252, ASS, fins de linha (ver SubtitleText) */
    private static String fetchText(String u) {
        try { return SubtitleText.decode(httpGet(u)); } catch (Exception e) { return null; }
    }

    /** v5: no máximo 3 referências de outro idioma entram no consenso e cada texto tem um limite de tamanho */
    static final int REF_TEXT_MAX = 3;
    static final int REF_TEXT_MAX_CHARS = 700_000;
    static final long REF_CACHE_TTL_MS = 7L * 86_400_000L;

    /** a referência: texto (com cache em disco por 7 dias, chave = SHA-1 do endereço: o endereço nunca é guardado) e os inícios das falas; o texto fica em box se couber */
    private long[] fetchRefStarts(String u, java.util.List<String> box) {
        String t = null;
        java.io.File cf = null;
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-1").digest(u.getBytes("UTF-8"));
            StringBuilder hx = new StringBuilder();
            for (byte b : h) hx.append(String.format("%02x", b));
            java.io.File dir = new java.io.File(getCacheDir(), "refsub");
            dir.mkdirs();
            cf = new java.io.File(dir, hx + ".srt");
            if (cf.isFile() && System.currentTimeMillis() - cf.lastModified() < REF_CACHE_TTL_MS && cf.length() < REF_TEXT_MAX_CHARS * 3L) {
                t = new String(java.nio.file.Files.readAllBytes(cf.toPath()), java.nio.charset.StandardCharsets.UTF_8);
            }
        } catch (Throwable ignored) { cf = null; }
        if (t == null) {
            t = fetchText(u);
            if (t != null && cf != null && t.length() <= REF_TEXT_MAX_CHARS) {
                try {
                    java.io.File[] all = cf.getParentFile().listFiles();
                    if (all != null && all.length > 24) for (java.io.File f : all) if (System.currentTimeMillis() - f.lastModified() > REF_CACHE_TTL_MS) f.delete();
                    java.nio.file.Files.write(cf.toPath(), t.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                } catch (Throwable ignored) {}
            }
        }
        if (t == null) return null;
        long[] st = SubtitleAlign.alignStarts(t);
        if (st != null && st.length >= 20 && t.length() <= REF_TEXT_MAX_CHARS) { synchronized (box) { if (box.size() < REF_TEXT_MAX) box.add(t); } }
        return st;
    }

    private static long[] fetchStarts(String u) {
        String t = fetchText(u);
        return t == null ? null : SubtitleAlign.alignStarts(t);
    }

    /** baixa uma legenda; devolve null se não for uma legenda válida em português */
    private static SubtitleSync.Cand fetchSubtitle(SubtitleSync.Found fo, int rank, java.io.File f) {
        try { return candFromText(fo, rank, f, fetchText(fo.url)); } catch (Exception e) { return null; }
    }

    /** a legenda já descarregada (texto UTF-8) vira candidata; null se não for português */
    private static SubtitleSync.Cand candFromText(SubtitleSync.Found fo, int rank, java.io.File f, String text) {
        try {
            if (text == null) return null;
            final String foLang = SubtitleSync.otherLangOf(fo.lang);
            if ("pt".equals(foLang) ? !looksPortuguese(text) : !SubtitleText.looks(foLang, text)) return null; // legenda de outro idioma com etiqueta errada
            java.io.File out = text.startsWith("WEBVTT") ? new java.io.File(f.getParentFile(), f.getName().replace(".srt", ".vtt")) : f;
            java.io.FileOutputStream os = new java.io.FileOutputStream(out);
            os.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)); // sempre UTF-8: acentos corretos no VLC
            os.close();
            SubtitleSync.Cand c = new SubtitleSync.Cand();
            c.uri = Uri.fromFile(out);
            c.url = fo.url;
            c.file = out;
            c.text = text;
            c.lastMs = lastCueEnd(text);
            c.rank = rank;
            c.hashMatch = fo.hashMatch;
            c.rel = fo.rel;
            c.origin = fo.origin;
            c.lang = fo.lang;
            c.fpsMilli = fo.fpsMilli;
            c.rawText = text;
            c.ptVariant = !"pt".equals(foLang) ? io.github.gabrielxyz404.gabiflix.audiosync.PtVariant.UNKNOWN : io.github.gabrielxyz404.gabiflix.audiosync.PtVariant.detect(fo.lang, text);   // aqui (thread de download), nunca na da tela
            return c;
        } catch (Exception e) { return null; }
    }

    private static boolean looksPortuguese(String text) { return SubtitleText.looksPortuguese(text); }

    /** fim da última fala da legenda (ms): serve para ver se ela combina com a duração do filme */
    static long lastCueEnd(String text) { return SubtitleText.lastCueEnd(text); }

    /** legendas que já vinham no arquivo (as que forem adicionadas depois são as baixadas, em português) */
    private final java.util.HashSet<Integer> embeddedSpu = new java.util.HashSet<>();
    private boolean embeddedKnown = false;

    /** legenda PT/BR que veio dentro do arquivo (a primeira que não seja "forçada"); NO_TRACK se não houver */
    private int findEmbeddedPt(Engine.Track[] t) { return findEmbeddedPt(t, true); }

    /** allowForced=false: ignora a faixa "forçada" (só traduz falas estrangeiras; escolhê-la no lugar da legenda completa deixaria o filme sem diálogo legendado) */
    private int findEmbeddedPt(Engine.Track[] t, boolean allowForced) {
        if (t == null) return NO_TRACK;
        int first = NO_TRACK;
        for (Engine.Track d : t) {
            if (d.id == -1 || !isPortuguese(d.name)) continue;
            if (embeddedKnown && !embeddedSpu.contains(d.id)) continue;
            String n = d.name.toLowerCase(Locale.ROOT);
            if (n.contains("forced") || n.contains("forçad") || n.contains("forcad") || n.contains("foreign")) { if (first == NO_TRACK) first = d.id; continue; }
            return d.id;
        }
        return allowForced ? first : NO_TRACK;
    }

    /** legenda de outra língua que veio dentro do arquivo (a primeira que não seja "forçada"); NO_TRACK se não houver. Mesma regra da PT, pela língua da faixa */
    private int findEmbeddedOther(String lang, Engine.Track[] t, boolean allowForced) {
        if (t == null || TrackMemory.LANG_PT.equals(lang)) return NO_TRACK;
        int first = NO_TRACK;
        for (Engine.Track d : t) {
            if (d.id == -1 || !isTrackLang(lang, d.name)) continue;
            if (embeddedKnown && !embeddedSpu.contains(d.id)) continue;
            String n = d.name.toLowerCase(Locale.ROOT);
            if (n.contains("forced") || n.contains("forçad") || n.contains("forcad") || n.contains("foreign") || n.contains("erzwungen")) { if (first == NO_TRACK) first = d.id; continue; }
            return d.id;
        }
        return allowForced ? first : NO_TRACK;
    }

    /** liga as legendas baixadas: as alinhadas à referência primeiro; a legenda PT embutida no arquivo (se houver) fica ativa */
    private void attachReadySubs() {
        if (player == null || !playing || !subsDownloaded || subsAttached) return;
        long len = player.getLength();
        if (len <= 0 && attachTries++ < 12) { ui.postDelayed(this::attachReadySubs, 1000); return; }
        subsAttached = true;
        Engine.Track[] t = player.getSpuTracks();
        embeddedKnown = true;
        if (t != null) for (Engine.Track d : t) embeddedSpu.add(d.id);
        // a faixa embutida "forçada" só vale se não houver NENHUMA legenda baixada para mostrar no lugar dela
        embeddedPtId = findEmbeddedPt(t, cands.isEmpty());
        embeddedOtherId = findEmbeddedOther(mainLang, t, candsOf(mainLang).isEmpty());
        final boolean otherMainNow = !TrackMemory.LANG_PT.equals(mainLang);
        final boolean showNow = mainLang.equals(subLang);   // a língua do arranque ainda é a escolhida (senão as baixadas entram sem se ligar)
        final ArrayList<SubtitleSync.Cand> pool = candsOf(mainLang);
        final int embId = !showNow ? NO_TRACK : otherMainNow ? embeddedOtherId : embeddedPtId;
        glog("legenda " + mainLang.toUpperCase(Locale.ROOT) + " embutida: " + (embId == NO_TRACK ? "não há" : "faixa " + embId));
        diagEmb = embId == NO_TRACK ? "" : refTrusted ? "PT embutida mantida (há referência confiável do hash; o texto embutido não é lido)"
                : "PT embutida mantida, sem validação (sem referência de tempo confiável)";
        if (pool.isEmpty()) { onMainAttached(); return; }
        StringBuilder lg = new StringBuilder("ranking das legendas:");
        ArrayList<SubtitleSync.Cand> use = SubtitleSync.rank(pool, len, srcName, lg);
        glog(lg.toString());
        final boolean embeddedFirst = embId != NO_TRACK;
        for (int i = 0; i < use.size() && i < 6; i++) {
            SubtitleSync.Cand c = use.get(i);
            { Uri b = blankSubtitle(i + 1); if (b != null) c.uri = b; }   // o app desenha esta legenda; o libVLC recebe o arquivo em branco (mesma faixa, atraso e seek sem lacuna)
            try {
                player.addSlave(0 /* legenda */, c.uri, i == 0 && !embeddedFirst && !userPickedSub && showNow);   // escolha da pessoa (ou o tipo lembrado, ex. desligada) não é desfeita
                addedSubs++;
                attached.add(c);
                subLabels.add(variantLabel(c, subLabels.size() + 1) + (c.sparse ? " (poucas falas)" : ""));
            } catch (Exception ignored) {}
        }
        if (embeddedFirst && !userPickedSub) player.setSpuTrack(embId);
        if (!use.isEmpty()) {
            SubtitleSync.Cand f = use.get(0);
            glog("escolhida: " + (embeddedFirst ? "embutida (faixa " + embId + ")" : "candidata #" + f.rank)
                    + "; melhor baixada: #" + f.rank + " alinhada=" + f.aligned + " nota=" + String.format(Locale.ROOT, "%.2f", f.alignScore)
                    + " deslocamento=" + f.alignOffsetMs + "ms hash=" + f.hashMatch + " corrigida=" + f.fixed + "; " + addedSubs + " no menu");
        }
        syncDelayToTrack(embeddedFirst && !userPickedSub ? embId : player.getSpuTrack());
        ui.postDelayed(() -> {
            if (player == null) return;
            if (embeddedFirst && !userPickedSub && mainLang.equals(subLang)) player.setSpuTrack(embId);
            syncDelayToTrack(player.getSpuTrack());
        }, 1500);
        // a legenda baixada escolhida por addSlave pode demorar a ficar ativa: confere de novo
        ui.postDelayed(() -> { if (player != null) syncDelayToTrack(player.getSpuTrack()); }, 4000);
        onMainAttached();
    }

    /** "Português (Portugal) 2", "Português (Brasil) 3" ou "Português 4" (variante desconhecida) */
    private static String variantLabel(SubtitleSync.Cand c, int n) {
        String l = SubtitleSync.otherLangOf(c.lang);
        if (!"pt".equals(l)) return TrackMemory.langName(l) + " " + n;
        return "Português" + (c.ptVariant == io.github.gabrielxyz404.gabiflix.audiosync.PtVariant.PT ? " (Portugal)" : c.ptVariant == io.github.gabrielxyz404.gabiflix.audiosync.PtVariant.BR ? " (Brasil)" : "") + " " + n;
    }

    private void selectEmbeddedPortugueseLater() {
        // liga a PT/BR que vier dentro do próprio arquivo (vem perfeitamente sincronizada); se não houver nada em português, desliga
        ui.postDelayed(() -> {
            if (player == null) return;
            Engine.Track[] t = player.getSpuTracks();
            if (t == null) return;
            final boolean otherNow = !TrackMemory.LANG_PT.equals(subLang);
            int id = otherNow ? findEmbeddedOther(subLang, t, candsOf(subLang).isEmpty() && !subsDownloaded) : findEmbeddedPt(t, cands.isEmpty() && !subsDownloaded);
            if (id != NO_TRACK) { if (otherNow) embeddedOtherId = id; else embeddedPtId = id; if (!userPickedSub) { player.setSpuTrack(id); syncDelayToTrack(id); } return; }
            if (addedSubs > (enCand == null ? 0 : 1) || userPickedSub) return;
            player.setSpuTrack(-1);
        }, 2500);
    }

    /** download com tempo-limite total (15 s) e uma nova tentativa para falhas passageiras (ver HttpFetch) */
    static byte[] httpGet(String u) throws java.io.IOException {
        if (u.startsWith("file:")) return LocalSubs.read(u);   // legenda transferida com o filme (os addons só dão http)
        byte[] pre = NextPrep.bytes(u);   // o episódio anterior já a descarregou
        if (pre != null) return pre;
        return HttpFetch.get(u, 8000, 12000, 15000);
    }

    private static boolean isPortuguese(String name) { return name != null && PT.matcher(name).find(); }
    private static final java.util.regex.Pattern DE_NAME = java.util.regex.Pattern.compile("deutsch|german|alem[aã]o|\\bger\\b|\\bdeu\\b|\\bde[-_ ](de|at|ch)\\b", java.util.regex.Pattern.CASE_INSENSITIVE);
    /** o nome que o libVLC dá à faixa diz que é alemã (Deutsch, German, ger, deu, de-DE...) */
    private static boolean isGerman(String name) { return name != null && (DE_NAME.matcher(name).find() || "de".equals(EpisodeFlow.langOfTrackName(name))); }
    private static final java.util.regex.Pattern ES_NAME = java.util.regex.Pattern.compile("spanish|espa[nñ]ol|castellano|\\bspa\\b|\\bes[-_ ](es|419|mx)\\b", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern FR_NAME = java.util.regex.Pattern.compile("french|fran[cç]ais|franc[eê]s|\\bfre\\b|\\bfra\\b|\\bfr[-_ ](fr|ca)\\b", java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern IT_NAME = java.util.regex.Pattern.compile("italian|italiano|\\bita\\b|\\bit[-_ ]it\\b", java.util.regex.Pattern.CASE_INSENSITIVE);
    /** o nome da faixa diz que é desta língua ("de", "en", "es", "fr" ou "it") */
    private static boolean isTrackLang(String lang, String name) {
        if (name == null) return false;
        switch (lang) {
            case "de": return isGerman(name);
            case "en": return SubLang.isEnglish(name);
            case "es": return ES_NAME.matcher(name).find();
            case "fr": return FR_NAME.matcher(name).find();
            case "it": return IT_NAME.matcher(name).find();
            default: return isPortuguese(name);
        }
    }
    private boolean isDownloaded(int id) { return addedSubs > 0 && embeddedKnown && id != -1 && !embeddedSpu.contains(id); }

    private static String signedSecs(long ms) {
        String v = String.format(Locale.ROOT, "%.1f", Math.abs(ms) / 1000.0).replace('.', ',');
        return (ms > 0 ? "+" : ms < 0 ? "−" : "") + v + " s";
    }

    // ---------- painel de legendas: lista + sincronização automática + ajuste manual ----------
    // O botão "Legendas" abre este painel (sobre o vídeo, que continua a tocar). Tudo da legenda fica aqui.
    private FrameLayout subPanel;
    private boolean subPanelOpen = false, panelBackEat = false;
    /** faixa mostrada como atual no painel (id do VLC; -1 = desativada) */
    private int panelTrack = -1;
    private LinearLayout panelList;
    private android.widget.ScrollView panelScroll;
    private TextView panelValue, panelStatus, panelAuto;
    private final ArrayList<PanelRow> panelRows = new ArrayList<>();
    private PlayerUi.Btn subsBtn;
    private boolean autoRunning = false, statusFixed = false;
    /** o estado da sincronização automática pelo áudio, em português simples (null = nada a dizer); mostrado na linha de estado do painel */
    private volatile String audioStatus;
    private volatile int audioTone;

    private static int toneColor(int tone) { return tone == AudioSyncAuto.TONE_GOOD ? 0xFF7BD88F : tone == AudioSyncAuto.TONE_WARN ? 0xFFFFC857 : 0xFFC8C8C8; }
    /** referências de tempo (outro idioma) baixadas pela thread de legendas; o motor automático usa as mesmas */
    private volatile ArrayList<long[]> refStartsAll = new ArrayList<>();
    /** v5: textos das referências de outro idioma (no máximo 3) */
    private volatile ArrayList<String> refTextsAll = new ArrayList<>();
    private volatile ArrayList<SubtitleSync.Cand> candsSnap = new ArrayList<>();
    /** motor da sincronização automática: para ligar outro (ex.: o que ouve o áudio) basta trocar este campo por outro AutoSync.Engine */
    private AutoSync.Engine autoEngine = new AutoSync.RefEngine(() -> refStartsAll, () -> candsSnap);

    // ---------- sincronização pelo áudio (AudioSyncAuto): o que a tela empresta ao controlador ----------
    private AudioSyncAuto audioSync;
    private android.content.BroadcastReceiver testRx;
    private final AudioSyncAuto.Host audioHost = new AudioSyncAuto.Host() {
        @Override public boolean buffering() { return spinner != null && spinner.getVisibility() == View.VISIBLE; }
        @Override public boolean playing() { return player != null && player.isPlaying() && !buffering(); }
        @Override public boolean paused() { return player == null || !player.isPlaying(); }
        @Override public void corrected() { ui.post(PlayerActivity.this::showAcertadas); }
        @Override public long timeMs() { return player == null ? 0 : player.getTime(); }
        @Override public long durationMs() { return player == null ? 0 : player.getLength(); }
        @Override public String url() { return url; }
        @Override public SubtitleSync.Cand activeCand() {
            SubtitleSync.Cand c = player == null ? null : candForTrack(player.getSpuTrack(), player.getSpuTracks());
            if (otherVideo && c != trCand) return null;   // legenda de outro vídeo: não gasta rede a ouvir o que nunca vai bater
            return c != null && c == trCand && trPartial ? null : c;   // com a tradução a meio não se analisa: espera pelo texto completo
        }
        @Override public String delayKey() { return player == null ? null : delayKeyFor(player.getSpuTrack(), player.getSpuTracks()); }
        @Override public int delayMs() { return subDelayMs; }
        @Override public int savedDelay(String key) { return PlayerActivity.this.savedDelay(key); }
        @Override public void applyDelay(int ms, boolean persist) {
            int before = subDelayMs;
            if (persist) setSubDelay(ms, panelValue);
            else {
                subDelayMs = Math.max(-MAX_DELAY_MS, Math.min(MAX_DELAY_MS, ms));
                applySubDelay();
                if (panelValue != null) panelValue.setText(Textos.t(delayLabel()));
            }
            reflushSubs(before, subDelayMs);
        }
        @Override public void notice(String s) { PlayerActivity.this.notice(s, 2000); }   // aviso discreto de 2 s (não recebe foco: o D-pad da TV não é afetado)
        @Override public java.util.List<SubtitleSync.Cand> candidates() {
            ArrayList<SubtitleSync.Cand> l = new ArrayList<>(attached); l.remove(enCand); if (trPartial) l.remove(trCand);
            for (java.util.Iterator<SubtitleSync.Cand> it = l.iterator(); it.hasNext(); ) { SubtitleSync.Cand c = it.next(); if (!SubtitleSync.otherLangOf(c.lang).equals(subLang)) it.remove(); }   // só as da língua mostrada
            return l;
        }   // a inglesa nunca é alternativa a uma PT
        @Override public String keyOfCand(SubtitleSync.Cand c) { return c == null ? null : "d3:" + (metaId != null ? metaId : "u") + "|" + sourceId() + "|" + (c.url != null ? c.url : "cand" + c.rank) + "#" + c.sig; }
        @Override public String labelOf(SubtitleSync.Cand c) { int i = attached.indexOf(c); return variantLabel(c, "pt".equals(SubtitleSync.otherLangOf(c.lang)) ? i + 1 : langIndexOf(c)); }
        @Override public boolean switchTo(SubtitleSync.Cand c) {
            if (player == null || c == null) return false;
            int idx = attached.indexOf(c), n = 0, id = Integer.MIN_VALUE;
            Engine.Track[] t = player.getSpuTracks();
            if (idx < 0 || t == null) return false;
            for (Engine.Track d : t) {
                if (d.id == -1 || !isDownloaded(d.id)) continue;
                if (n++ == idx) { id = d.id; break; }
            }
            if (id == Integer.MIN_VALUE) return false;
            boolean ok = player.setSpuTrack(id);   // não conta como escolha do usuário (userPickedSub fica como está)
            glog("áudio: troquei para a faixa " + id + " (" + variantLabel(c, idx + 1) + ", setSpuTrack=" + ok + ")");
            panelTrack = id;
            syncDelayToTrack(id);
            refreshSubPanel();
            return ok;
        }
        @Override public void applyPieces(SubtitleSync.Cand c, io.github.gabrielxyz404.gabiflix.audiosync.Segment[] sg) {
            if (c == null || sg == null || sg.length < 2) return;
            if (c.rawText == null) c.rawText = c.text;
            long[] cuts = new long[sg.length - 1], offs = new long[sg.length];
            for (int i = 0; i < sg.length; i++) { offs[i] = Math.round(sg[i].offsetMs); if (i > 0) cuts[i - 1] = sg[i].fromSubMs; }
            c.text = SubtitleAlign.transformSegments(c.rawText, sg[0].scale, cuts, offs);   // sempre sobre o texto original: nunca duas vezes
            ovCache.remove(c);
            if (ovCand == c) { ovCues = null; ovShown = null; }   // overlayTick lê de novo as falas (em segundo plano) com os tempos novos
            glog("áudio: ajuste por partes aplicado na legenda (" + sg.length + " trechos)");
        }
        @Override public String debug() {
            if (player == null) return "sem player";
            StringBuilder b = new StringBuilder("tocando=" + player.isPlaying() + " carregando=" + buffering() + " faixa=" + player.getSpuTrack() + " baixadas=" + attached.size() + " addedSubs=" + addedSubs + " embeddedKnown=" + embeddedKnown + " faixas=[");
            Engine.Track[] t = player.getSpuTracks();
            if (t != null) for (Engine.Track d : t) b.append(d.id).append(':').append(d.name).append(isDownloaded(d.id) ? "(baixada)" : "").append("; ");
            return b.append("] cand=").append(candForTrack(player.getSpuTrack(), t) != null).toString();
        }
        @Override public int audioTrackId() {
            if (player == null) return -1;
            try {
                if (player instanceof ExoEngine) { int n = ((ExoEngine) player).audioOrder(); return n < 0 ? -1 : AudioCap.BY_ORDER - n; }
                return player.getAudioTrack();
            } catch (Throwable e) { return -1; }
        }
        @Override public void status(String text, int tone) {
            if (seekAfterOkMs > 0 && SourceVersion.audioAcceptedText(text)) { final long to = seekAfterOkMs; seekAfterOkMs = -1; ui.postDelayed(() -> { try { glog("teste: salto para " + to / 1000 + " s depois de o áudio confirmar a legenda"); player.setTime(to); } catch (Throwable ignored) {} }, 3000); }
            if (flow != null) flow.onAudioStatus(text);   // fonte de outra versão: a recusa "não casa" arma a regra, a confirmação desliga-a
            audioStatus = text;
            audioTone = tone;
            ui.post(() -> {
                if (!subPanelOpen || panelStatus == null) return;
                if (autoRunning) return;   // o botão está rodando: a linha de estado mostra "A sincronizar… N s (janela i de n)" (showAutoProgress)
                if (!statusFixed) refreshSubPanel();
            });
        }
        @Override public java.util.List<String> refTexts() { return refTextsAll; }
        @Override public String videoName() { return srcName == null ? "" : srcName; }
        @Override public String subSource() {
            SubtitleSync.Cand c = player == null ? null : candForTrack(player.getSpuTrack(), player.getSpuTracks());
            return c != null && c.url != null && c.url.startsWith("emb:") ? autoSource : (c != null && c.origin != null && !c.origin.isEmpty() ? "externa addon=" + c.origin.replaceAll("[^\\p{L}\\p{N} ._+-]", "") : "externa");
        }
        @Override public long lostFrames() {
            try { return player == null ? -1 : player.lostPictures(); } catch (Throwable t) { return -1; }
        }
    };

    private static final class PanelRow {
        LinearLayout view;
        View dot;
        TextView label;
        int id;
        boolean sel, foc;
    }

    private void openSubPanel() {
        if (player == null || subPanelOpen) return;
        ui.removeCallbacks(hideControls);
        subPanelOpen = true;
        statusFixed = false;
        panelTrack = player.getSpuTrack();
        buildSubPanel();
        // a sincronização do botão continua por trás do painel fechado: ao reabrir, mostra o andamento ou o último resultado
        if (autoRunning) setAutoStatus(audioStatus != null ? audioStatus : "A sincronizar…", 0xFFFFFFFF);
        else if (lastAutoMsg != null && lastAutoTrack == panelTrack) setAutoStatus(lastAutoMsg, lastAutoColor);
        ((ViewGroup) controls.getParent()).addView(subPanel, match());
        setControlsVisible(false);
        controls.setVisibility(View.GONE); // não deixa os botões de baixo roubarem o foco enquanto o painel está aberto
        refreshSubPanel();
        PanelRow cur = null;
        for (PanelRow r : panelRows) if (r.id == panelTrack) cur = r;
        if (cur == null && !panelRows.isEmpty()) cur = panelRows.get(0);
        if (focusLangNext) {   // depois de mudar a língua o foco fica na linha «Língua» (na TV o comando continua ali)
            focusLangNext = false;
            for (TextView v : panelLangViews) if (v.isSelected()) { v.requestFocus(); cur = null; }
        }
        if (cur != null) {
            final View cv = cur.view;
            cv.requestFocus();
            if (panelScroll != null) panelScroll.post(() -> panelScroll.scrollTo(0, Math.max(0, cv.getTop() - dp(48)))); // a faixa atual fica à vista mesmo com muitas
        }
    }

    private View detailsView;

    /** tela de diagnóstico: versão, aparelho, rede e as últimas linhas do registro do motor; um print dela basta para entender o que aconteceu */
    private void showDetails() {
        if (subPanel == null || detailsView != null) return;
        StringBuilder b = new StringBuilder();
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            b.append("FramePlay ").append(BuildConfigHelper.versionLabel(this)).append(" · ").append(android.os.Build.MANUFACTURER).append(' ').append(android.os.Build.MODEL)
                    .append(" · Android ").append(android.os.Build.VERSION.RELEASE).append(" · ").append(android.os.Build.SUPPORTED_ABIS.length > 0 ? android.os.Build.SUPPORTED_ABIS[0] : "?")
                    .append(" · rede ").append(cm != null && cm.isActiveNetworkMetered() ? "com limite de dados" : "sem limite").append('\n');
        } catch (Throwable ignored) {}
        String u = url == null ? "?" : url;
        try { Uri pu = Uri.parse(u); String path = pu.getLastPathSegment(); b.append("Fonte: ").append(pu.getHost()).append(" · ").append(path == null ? "?" : path.substring(Math.max(0, path.length() - 40))).append(" · duração ").append(player == null ? 0 : player.getLength() / 60000).append(" min\n"); } catch (Throwable ignored) {}
        SubtitleSync.Cand c = activeCand();
        b.append("Legenda: ").append(c == null ? (panelTrack == -1 ? "nenhuma" : "do próprio vídeo (não é analisada)") : "baixada").append(" · atraso ").append(delayLabel()).append('\n');
        b.append("Estado: ").append(audioStatus == null ? "—" : audioStatus).append("\n\n");
        String trl = SubtitleSync.recent(40, "tradução no aparelho");
        b.append("Tradução no aparelho:\n").append(trl.isEmpty() ? "(nenhuma decisão registada: o arranque não correu)\n" : trl).append('\n');
        String log = SubtitleSync.recent(70, "AUDIOSYNC");
        b.append(log.isEmpty() ? "(o motor ainda não registou nada: ele começa ~25 s depois de a legenda baixada ficar ativa)\n" : log);
        FrameLayout box = new FrameLayout(this);
        box.setBackgroundColor(0xF5101012);
        box.setClickable(true);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setFocusable(true);
        sv.setFocusableInTouchMode(false);
        TextView tx = new TextView(this);
        tx.setText(b.toString());
        tx.setTextColor(0xFFE6E6E6);
        tx.setTypeface(Typeface.MONOSPACE);
        tx.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        tx.setPadding(dp(14), dp(46), dp(14), dp(14));
        sv.addView(tx);
        box.addView(sv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TextView x = syncButton("Fechar");
        x.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        x.setPadding(dp(14), dp(5), dp(14), dp(5));
        x.setOnClickListener(v -> closeDetails());
        FrameLayout.LayoutParams xl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        xl.setMargins(dp(10), dp(8), dp(14), 0);
        box.addView(x, xl);
        subPanel.addView(box, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        detailsView = box;
        x.requestFocus();
        sv.post(() -> sv.fullScroll(View.FOCUS_DOWN));   // o fim do registro (o mais recente) primeiro
    }

    private void closeDetails() {
        if (detailsView != null && detailsView.getParent() != null) ((ViewGroup) detailsView.getParent()).removeView(detailsView);
        detailsView = null;
    }

    private void closeSubPanel() {
        if (!subPanelOpen) return;
        detailsView = null;
        subPanelOpen = false;
        if (subPanel != null && subPanel.getParent() != null) ((ViewGroup) subPanel.getParent()).removeView(subPanel);
        subPanel = null;
        panelRows.clear();
        setControlsVisible(true);
        if (tv && subsBtn != null) subsBtn.requestFocus();
    }

    @Override
    public void onBackPressed() {
        if (subPanelOpen) { if (detailsView != null) closeDetails(); else closeSubPanel(); return; }
        super.onBackPressed();
    }

    /** faixas que o painel lista: Desativado, as legendas em português baixadas e as embutidas em português; no telemóvel, também as inglesas (no fim) */
    private int panelPtRows;
    private ArrayList<Object[]> subEntries() {
        ArrayList<Object[]> out = new ArrayList<>(), english = new ArrayList<>();
        Engine.Track[] all = player.getSpuTracks();
        int n = 0, emb = 0, embTotal = 0;
        final String shown = subLang;
        if (all != null) for (Engine.Track d : all) if (d.id != -1 && !isDownloaded(d.id) && isTrackLang(shown, d.name)) embTotal++;
        if (all != null) for (Engine.Track d : all) {
            boolean eng = !tv && d.id != -1 && !TrackMemory.LANG_EN.equals(shown) && !isDownloaded(d.id) && SubLang.isEnglish(d.name);
            if (!(d.id == -1 || isTrackLang(shown, d.name) || isDownloaded(d.id) || eng)) continue;
            String name;
            if (d.id == -1) name = "Desativado";
            else if (isDownloaded(d.id)) {
                n++;
                if (n <= attached.size() && !candVisible(attached.get(n - 1))) continue;   // as da outra língua não aparecem (em português todas as de antes aparecem como sempre)
                name = n <= subLabels.size() ? subLabels.get(n - 1) : "Português " + n;
            }
            else if (eng) { english.add(new Object[]{d.id, SubLang.ENGLISH + " (do vídeo)" + embeddedQualifier(d.name)}); continue; }
            else { emb++; name = TrackMemory.langName(shown) + " (do vídeo)" + (embTotal > 1 ? " " + emb : "") + embeddedQualifier(d.name); }
            if (SubLang.ENGLISH.equals(name)) english.add(new Object[]{d.id, name}); else out.add(new Object[]{d.id, name});
        }
        panelPtRows = out.size() - 1;
        out.addAll(english);   // o português primeiro, o inglês no fim
        return out;
    }

    /** " (PT-BR, forçada)" a partir do nome que o VLC dá à faixa embutida; "" se não houver nada a dizer */
    private static String embeddedQualifier(String raw) {
        String n = raw == null ? "" : raw.toLowerCase(Locale.ROOT);
        ArrayList<String> q = new ArrayList<>();
        if (n.contains("brazil") || n.contains("brasil") || n.contains("pt-br") || n.contains("pt_br") || n.contains("pob")) q.add("PT-BR");
        else if (n.contains("pt-pt") || n.contains("portugal") || n.contains("european") || n.contains("europeu")) q.add("PT-PT");
        if (n.contains("sdh") || n.matches(".*\\bcc\\b.*") || n.contains("closed caption") || n.contains("hearing") || n.contains("deaf") || n.contains("surdos")) q.add("SDH");
        if (n.contains("forced") || n.contains("forçad") || n.contains("forcad") || n.contains("foreign")) q.add("forçada");
        if (q.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(" (");
        for (int i = 0; i < q.size(); i++) sb.append(i > 0 ? ", " : "").append(q.get(i));
        return sb.append(")").toString();
    }

    private void styleRow(PanelRow r) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(14));
        g.setColor(r.sel ? 0x33E50914 : 0x14FFFFFF);
        g.setStroke(dp(r.foc ? 3 : 1), r.foc ? 0xFFFFFFFF : r.sel ? PlayerUi.RED : 0x1FFFFFFF);
        r.view.setBackground(g);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        if (r.sel) d.setColor(PlayerUi.RED); else { d.setColor(0x00000000); d.setStroke(dp(2), 0x80FFFFFF); }
        r.dot.setBackground(d);
        r.label.setTypeface(r.sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }

    private void styleAuto() {
        boolean on = panelAuto.isEnabled();
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(26));
        g.setColor(!on ? 0x26FFFFFF : autoRunning ? 0x99E50914 : PlayerUi.RED);
        boolean f = panelAuto.hasFocus();
        g.setStroke(dp(f ? 3 : 1), f ? 0xFFFFFFFF : 0x2EFFFFFF);
        panelAuto.setBackground(g);
        panelAuto.setTextColor(on ? Color.WHITE : 0x99FFFFFF);
    }

    private void buildSubPanel() {
        final int sw = getResources().getDisplayMetrics().widthPixels, sh = getResources().getDisplayMetrics().heightPixels;
        final int cardW = Math.min(sw - dp(48), dp(820)), cardH = Math.min(dp(tv ? 380 : 340), sh - dp(24));
        final int stepSp = cardW < dp(700) ? 11 : 13;
        subPanel = new FrameLayout(this);
        subPanel.setBackgroundColor(0xB8000000);
        subPanel.setClickable(true);
        subPanel.setOnClickListener(v -> closeSubPanel());

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(12), dp(18), dp(14));
        GradientDrawable cb = new GradientDrawable();
        cb.setColor(0xF2141416);
        cb.setCornerRadius(dp(22));
        cb.setStroke(dp(1), 0x2EFFFFFF);
        card.setBackground(cb);
        card.setClickable(true); // tocar dentro do cartão não fecha
        subPanel.addView(card, new FrameLayout.LayoutParams(cardW, cardH, Gravity.CENTER));

        // cabeçalho
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("Legendas", 19, true);
        title.setTypeface(PlayerUi.font(this, 600));
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (canTranslate()) {
            boolean busy = tradutor.busy();
            TextView tr = syncButton(busy ? "A traduzir…" : "Traduzir do inglês");
            tr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            tr.setPadding(dp(14), dp(5), dp(14), dp(5));
            if (busy) tr.setAlpha(0.6f);
            tr.setOnClickListener(v -> onTranslateClick());
            LinearLayout.LayoutParams trl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            trl.rightMargin = dp(8);
            head.addView(tr, trl);
        }
        TextView report = syncButton("Reportar problema");
        report.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        report.setPadding(dp(14), dp(5), dp(14), dp(5));
        report.setOnClickListener(v -> reportProblem(report));
        LinearLayout.LayoutParams rpl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rpl.rightMargin = dp(8);
        head.addView(report, rpl);
        if (tv) {   // só na TV: o dono compara os dois motores no aparelho real
            TextView mot = syncButton("Motor: Fire TV / VLC (agora: " + ("exo".equals(player.name()) ? "Fire TV" : "VLC") + ")");
            mot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            mot.setPadding(dp(14), dp(5), dp(14), dp(5));
            mot.setOnClickListener(v -> toggleMotor());
            LinearLayout.LayoutParams mtl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mtl.rightMargin = dp(8);
            head.addView(mot, mtl);
        }
        // sem o botão «Detalhes» (pedido do dono); os detalhes do motor continuam no toque longo da linha de estado
        TextView close = syncButton("Fechar");
        close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        close.setPadding(dp(14), dp(5), dp(14), dp(5));
        close.setOnClickListener(v -> closeSubPanel());
        head.addView(close);
        card.addView(head);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        bodyLp.topMargin = dp(8);
        card.addView(body, bodyLp);

        // esquerda: lista das legendas
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        panelScroll = sv;
        sv.setFocusable(false);
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipToPadding(false);
        sv.setPadding(dp(3), dp(3), dp(3), dp(3)); // o contorno de foco (3 dp) não é cortado
        panelList = new LinearLayout(this);
        panelList.setOrientation(LinearLayout.VERTICAL);
        sv.addView(panelList, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        body.addView(sv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.9f));

        addLangRow();   // «Língua: <a do perfil> · English» no topo
        ArrayList<Object[]> entries = subEntries();
        panelRows.clear();
        for (Object[] en : entries) {
            final PanelRow r = new PanelRow();
            r.id = (Integer) en[0];
            r.view = new LinearLayout(this);
            r.view.setOrientation(LinearLayout.HORIZONTAL);
            r.view.setGravity(Gravity.CENTER_VERTICAL);
            r.view.setPadding(dp(12), dp(8), dp(12), dp(8));
            r.view.setMinimumHeight(dp(42));
            r.view.setFocusable(true);
            r.view.setClickable(true);
            r.dot = new View(this);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(11), dp(11));
            dlp.rightMargin = dp(10);
            r.view.addView(r.dot, dlp);
            r.label = text((String) en[1], 14, false);
            r.label.setMaxLines(2);
            r.label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            r.view.addView(r.label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            r.view.setOnFocusChangeListener((v, has) -> { r.foc = has; styleRow(r); });
            r.view.setOnClickListener(v -> pickPanelTrack(r.id));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = dp(6);
            panelList.addView(r.view, rlp);
            panelRows.add(r);
        }
        if (panelPtRows <= 0) {
            boolean otherNone = !TrackMemory.LANG_PT.equals(subLang);
            TextView none = text(aiSubPending && !otherNone ? "A preparar a legenda traduzida por IA… pode demorar alguns minutos; o filme não espera." : trComing() ? "Não há legendas em " + TrackMemory.langInPt(subLang) + ". A traduzir do inglês…" : subsDownloaded && loadedLangs.contains(subLang) ? "Não há legendas em " + TrackMemory.langInPt(subLang) + " para este vídeo." : "A procurar legendas…", 13, false);
            none.setTextColor(0xFFA0A0A0);
            none.setPadding(dp(4), dp(6), dp(4), 0);
            panelList.addView(none);
        }

        // direita: sincronização automática + ajuste manual
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.35f);
        rightLp.leftMargin = dp(16);
        body.addView(right, rightLp);

        panelAuto = new TextView(this);
        panelAuto.setText(Textos.t("Sincronizar automaticamente"));
        panelAuto.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        panelAuto.setTypeface(Typeface.DEFAULT_BOLD);
        panelAuto.setGravity(Gravity.CENTER);
        panelAuto.setSingleLine(true);
        panelAuto.setPadding(dp(14), dp(12), dp(14), dp(12));
        panelAuto.setFocusable(true);
        panelAuto.setClickable(true);
        panelAuto.setOnFocusChangeListener((v, has) -> styleAuto());
        panelAuto.setOnClickListener(v -> onAutoClick());
        right.addView(panelAuto, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        panelStatus = text("", 12, false);
        panelStatus.setTextColor(0xFFC8C8C8);
        panelStatus.setGravity(Gravity.CENTER);
        panelStatus.setMinLines(2);
        panelStatus.setPadding(dp(4), dp(6), dp(4), dp(6));
        panelStatus.setOnLongClickListener(v -> { showDetails(); return true; });   // toque longo na linha de estado = os detalhes do motor (para diagnóstico)
        right.addView(panelStatus, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View line = new View(this);
        line.setBackgroundColor(0x1FFFFFFF);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        llp.topMargin = dp(2); llp.bottomMargin = dp(6);
        right.addView(line, llp);

        FrameLayout manualHead = new FrameLayout(this);
        TextView mt = text("Ajuste manual", 14, true);
        manualHead.addView(mt, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START | Gravity.CENTER_VERTICAL));
        panelValue = text(delayLabel(), 18, true);
        panelValue.setGravity(Gravity.CENTER);
        TextView reset = syncButton("Repor");
        reset.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        reset.setPadding(dp(12), dp(3), dp(12), dp(3));
        reset.setOnClickListener(v -> changeSubDelay(0, true, panelValue));
        manualHead.addView(reset, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.CENTER_VERTICAL));
        right.addView(manualHead, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // atraso positivo = a legenda aparece MAIS TARDE (setSpuDelay do libVLC)
        TextView hint = text("− legenda mais cedo  ·  + legenda mais tarde", 11, false);
        hint.setTextColor(0xFFA0A0A0);
        hint.setPadding(0, dp(2), 0, dp(6));
        right.addView(hint);

        LinearLayout steps = new LinearLayout(this);
        steps.setOrientation(LinearLayout.HORIZONTAL);
        steps.setGravity(Gravity.CENTER_VERTICAL);
        steps.setClipChildren(false);
        TextView[] neg = {stepButton("−5 s", -5000, panelValue), stepButton("−1 s", -1000, panelValue), stepButton("−0,5", -500, panelValue), stepButton("−0,1", -100, panelValue)};
        TextView[] pos = {stepButton("+0,1", 100, panelValue), stepButton("+0,5", 500, panelValue), stepButton("+1 s", 1000, panelValue), stepButton("+5 s", 5000, panelValue)};
        for (TextView b : neg) addStep(steps, b, stepSp);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(dp(cardW < dp(700) ? 62 : 76), ViewGroup.LayoutParams.WRAP_CONTENT);
        steps.addView(panelValue, vlp);
        for (TextView b : pos) addStep(steps, b, stepSp);
        right.addView(steps, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView hold = text("Segure um botão para repetir.", 11, false);
        hold.setTextColor(0xFF8A8A8A);
        hold.setPadding(0, dp(6), 0, 0);
        right.addView(hold);
    }

    private void addStep(LinearLayout row, TextView b, int sp) {
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        b.setPadding(dp(2), dp(10), dp(2), dp(10));
        b.setSingleLine(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(3), dp(2), dp(3), dp(2));
        row.addView(b, lp);
    }

    /** marca a faixa atual, o atraso e o estado do botão automático */
    private void refreshSubPanel() {
        if (!subPanelOpen || panelAuto == null) return;
        for (PanelRow r : panelRows) { r.sel = r.id == panelTrack; styleRow(r); }
        if (panelValue != null) panelValue.setText(Textos.t(delayLabel()));
        SubtitleSync.Cand a = activeCand();
        boolean can = a != null && a.text != null;
        boolean any = panelTrack != -1;
        panelAuto.setEnabled(any); // desligar o botão durante a espera tiraria o foco do controle: o clique é que responde "já estou a sincronizar"
        styleAuto();
        if (!autoRunning && !statusFixed) {
            String as = audioStatus;
            if (can && as != null) { panelStatus.setTextColor(toneColor(audioTone)); panelStatus.setText(Textos.t(as)); }
            else if (can) { panelStatus.setTextColor(0xFFC8C8C8); panelStatus.setText(Textos.t("Acerta o tempo da legenda sozinha, sem parar o filme.")); }
            else if (panelTrack == -1) { panelStatus.setTextColor(0xFFC8C8C8); panelStatus.setText(Textos.t("Escolha uma legenda para a poder sincronizar.")); }
            else { panelStatus.setTextColor(0xFFC8C8C8); panelStatus.setText(Textos.t("Legenda do próprio vídeo: o app lê o texto dela e acerta o tempo pelo áudio. Se não der, usa os botões abaixo.")); }
        }
    }

    /** a legenda baixada da faixa que o painel mostra (null se for embutida ou desativada) */
    private SubtitleSync.Cand activeCand() {
        return player == null || panelTrack == -1 ? null : candForTrack(panelTrack, player.getSpuTracks());
    }

    private void pickPanelTrack(int id) {
        if (player == null) return;
        userPickedSub = true;
        trWaiting = false;
        boolean okSet = player.setSpuTrack(id);
        glog("painel: escolheu a faixa " + id + " (setSpuTrack=" + okSet + ", VLC diz agora faixa " + player.getSpuTrack() + ", tempo " + player.getTime() + " ms)");
        ui.postDelayed(() -> { if (player != null) glog("painel: 2 s depois o VLC está na faixa " + player.getSpuTrack() + ", tempo " + player.getTime() + " ms"); }, 2000);
        panelTrack = id;
        statusFixed = false;
        lastAutoMsg = null;
        syncDelayToTrack(id);
        rememberSubKind(id);
        refreshSubPanel();
    }

    private void setAutoStatus(String s, int color) {
        statusFixed = true;
        if (panelStatus == null) return;
        panelStatus.setTextColor(color);
        panelStatus.setText(Textos.t(s));
    }

    private String lastAutoMsg;
    private int lastAutoColor, lastAutoTrack = -2;

    // ---------- botão "Sincronizar automaticamente" ----------
    // O toque SEMPRE termina numa resposta visível dentro de autoBudgetMs (300 s):
    //   "Legenda sincronizada (+X,X s)" | "Legenda já estava certa" | "Não consegui confirmar pelo áudio — ajusta à mão" (e o painel do ajuste manual abre sozinho com o motivo).
    // Nunca ignora o toque em silêncio (durante uma análise responde "Já estou a sincronizar…"), nunca usa o resultado guardado (sempre analisa de novo)
    // e funciona também com a legenda EMBUTIDA no MKV (o texto dela é lido pelo índice do arquivo, ver EmbeddedSubs.java, e passa a ser desenhado pelo app).
    /** tempo máximo de um toque (leitura da legenda embutida + áudio) */
    private long autoBudgetMs = 300_000L;
    /** geração do toque: o resultado de uma geração antiga (desistida por tempo ou superada) é descartado */
    private int autoGen = 0, autoAttempts = 0, autoTrack = -1, autoEditsAtStart = 0;
    private long autoStartedAt;
    private volatile String autoProgress = "";
    private String autoWhat = "A sincronizar…", autoSource = "externa";
    /** ajustes manuais feitos pelo usuário (botões do painel, segurar, teclado): a sincronização só descarta o resultado se este número mudou durante a análise */
    private int userEdits = 0;
    /** legenda embutida cujo texto foi lido: nome da faixa -> {legenda virtual desenhada pelo app, id da faixa dela no libVLC} */
    private final java.util.HashMap<String, Object[]> embVirtual = new java.util.HashMap<>();
    private Runnable closePanelSoon;
    private final Runnable autoTickRun = new Runnable() {
        @Override public void run() {
            if (!autoRunning || player == null || isFinishing()) return;
            long el = SystemClock.uptimeMillis() - autoStartedAt;
            if (el >= autoBudgetMs) {
                autoGen++;                               // o resultado que chegar depois é descartado
                if (audioSync != null) audioSync.cancelButton();
                glog("sincronização: tempo esgotado (" + el / 1000 + " s): desisto e entrego o ajuste manual");
                concludeAutoSync("tempo_esgotado", "passou de " + autoBudgetMs / 1000 + " s sem terminar (rede lenta, o filme ainda a carregar ou o servidor não responde)", null,
                        "Não consegui confirmar pelo áudio — ajusta à mão",
                        "Demorou demais a ouvir o filme (rede lenta ou o filme ainda a carregar). Ajuste à mão ou toque em Sincronizar de novo mais tarde.");
                return;
            }
            showAutoProgress();
            ui.postDelayed(this, 1000);
        }
    };

    /** o aviso "A sincronizar… N s (janela i de n)" fica na tela enquanto dura a análise (e na linha de estado do painel, se ele estiver aberto) */
    private void showAutoProgress() {
        String t = autoWhat + " " + (SystemClock.uptimeMillis() - autoStartedAt) / 1000 + " s" + autoProgress;
        noticeQuiet(t, 3000);
        if (subPanelOpen && panelStatus != null) setAutoStatus(t, 0xFFFFFFFF);
    }

    private void onAutoClick() { startAutoSync(panelTrack, true); }

    private void startAutoSync(int track, boolean fromPanel) {
        if (player == null || isFinishing()) return;
        if (autoRunning) {
            notice("Já estou a sincronizar… " + (SystemClock.uptimeMillis() - autoStartedAt) / 1000 + " s" + autoProgress, 4000);
            return;
        }
        // o áudio também não as confirmaria: diz logo porquê. Quem insistir (segundo toque) tem a análise completa
        SubtitleSync.Cand pick = candForTrack(track, player.getSpuTracks());
        if (otherVideo && !otherVideoTold && pick != null && pick != trCand) {
            otherVideoTold = true;
            glog("sincronização: não analisa, o vídeo parece ser outro");
            if (subPanelOpen) closeSubPanel();
            otherVideoNotice();
            return;
        }
        if (!playing || buffering) { notice("O vídeo ainda está a carregar. Tenta de novo daqui a pouco.", 5000); return; }
        if (track == -1) { notice("Escolhe uma legenda em português (botão Legendas) e toca em Sincronizar de novo.", 6000); return; }
        if (!subsAttached) { notice("Ainda estou a preparar as legendas. Tenta de novo daqui a pouco.", 5000); return; }
        if (trPartial && candForTrack(track, player.getSpuTracks()) == trCand) { notice("Ainda estou a traduzir o resto da legenda. Tenta de novo daqui a pouco.", 5000); return; }
        autoBudgetMs = 300_000L;
        autoAttempts++;
        autoGen++;
        final int gen = autoGen;
        autoRunning = true;
        autoStartedAt = SystemClock.uptimeMillis();
        autoProgress = "";
        autoWhat = "A sincronizar…";
        autoSource = "externa";
        autoTrack = track;
        autoEditsAtStart = userEdits;
        statusFixed = true;
        glog("sincronização: toque #" + autoAttempts + " faixa=" + track + " atraso=" + subDelayMs + " ms (sempre analisa de novo; limite " + autoBudgetMs / 1000 + " s)");
        ui.removeCallbacks(autoTickRun);
        ui.postDelayed(autoTickRun, 1000);
        if (panelAuto != null) styleAuto();
        showAutoProgress();
        SubtitleSync.Cand a = candForTrack(track, player.getSpuTracks());
        if (a != null && a.text != null) beginAnalysis(a, track, gen);
        else beginEmbedded(track, gen);
        // volta direto ao filme: a análise segue por trás e o resultado aparece como aviso sobre o filme
        if (fromPanel) {
            if (closePanelSoon != null) ui.removeCallbacks(closePanelSoon);
            closePanelSoon = () -> { if (subPanelOpen && autoRunning && gen == autoGen) closeSubPanel(); };
            ui.postDelayed(closePanelSoon, 1000);
        }
    }

    /** o fim de uma tentativa: aviso visível, relatório anônimo (ntfy) e, se não deu para confirmar, o painel do ajuste manual com o motivo */
    private void concludeAutoSync(String label, String reason, AutoSync.Result res, String msg, String manual) {
        ui.removeCallbacks(autoTickRun);
        if (closePanelSoon != null) ui.removeCallbacks(closePanelSoon);
        autoRunning = false;
        glog("sincronização: resultado=" + label + " motivo=" + reason);
        notice(msg, 8000);
        try {
            CrashReporter.analise("botao_sincronizar", label, reason, res == null ? 1.0 : res.scale, res == null ? 0 : res.offsetMs, res == null ? 0 : res.z, autoSource, url,
                    player == null ? 0 : Math.max(0, player.getLength()), autoAttempts, res == null ? "" : res.report);
        } catch (Throwable ignored) {}
        lastAutoMsg = manual != null ? manual : msg;
        lastAutoColor = manual != null ? 0xFFFFC857 : 0xFF7BD88F;
        lastAutoTrack = autoTrack;
        if (player == null || isFinishing()) return;
        if (manual != null) {
            if (!subPanelOpen) { panelTrack = player.getSpuTrack(); openSubPanel(); }
            statusFixed = true;
            setAutoStatus(manual, 0xFFFFC857);
            if (panelAuto != null) styleAuto();
            glog("painel do ajuste manual: aberto=" + subPanelOpen + " motivo=\"" + manual + "\" atraso=" + subDelayMs + " ms");
        } else {
            statusFixed = subPanelOpen;
            if (subPanelOpen) { setAutoStatus(msg, 0xFF7BD88F); if (panelAuto != null) styleAuto(); }
        }
    }

    /** a análise pelo áudio (a referência primeiro, depois o áudio) numa thread à parte; o vídeo continua a tocar */
    private void beginAnalysis(final SubtitleSync.Cand active, int track, final int gen) {
        if (gen != autoGen || !autoRunning || player == null) return;
        autoTrack = track;
        autoWhat = "A sincronizar…";
        autoEditsAtStart = userEdits;
        final int delayAtStart = subDelayMs;
        final long now = player.getTime();
        final AutoSync.Engine eng = autoEngine;
        if (audioSync != null) audioSync.setButtonKey(delayKeyFor(track, player.getSpuTracks()));
        new Thread(() -> {
            AutoSync.Result r;
            try { r = eng.sync(active, now, delayAtStart); }
            catch (Throwable t) { r = AutoSync.Result.failed("erro: " + t); }
            final AutoSync.Result res = r;
            ui.post(() -> finishAutoSync(res, gen));
        }, "gf-autosync").start();
    }

    private void finishAutoSync(AutoSync.Result res, int gen) {
        if (gen != autoGen || !autoRunning) { glog("sincronização: resultado de uma tentativa antiga (já respondida) descartado"); return; }
        if (player == null || isFinishing()) { autoRunning = false; return; }
        glog("sincronização automática: status=" + res.status + " atraso=" + res.delayMs + " ms escala=" + res.scale + " (" + res.note + ")");
        if (player.getSpuTrack() != autoTrack) {
            concludeAutoSync("descartado", "a legenda foi trocada durante a análise", res, "A legenda mudou durante a análise. Toca em Sincronizar de novo.", null);
            return;
        }
        // BUG achado no Mac e igual aqui: o resultado do toque era descartado como "ajuste manual feito" quando o atraso mudava por QUALQUER motivo durante a análise
        // (o acompanhamento da escala mexe no atraso sozinho); agora só vale o que o usuário fez de verdade (userEdits)
        if (userEdits != autoEditsAtStart) {
            concludeAutoSync("descartado", "o usuário mexeu no atraso à mão durante a análise", res, "Ajuste manual feito: não alterei.", null);
            return;
        }
        if (flow != null) flow.onButtonResult(res.status == AutoSync.FIXED || res.status == AutoSync.OK, res.userMsg);
        if (res.status == AutoSync.FIXED) {
            boolean scaled = res.fromAudio && Math.abs(res.scale - 1.0) > 1e-9;
            int dBefore = subDelayMs;
            setSubDelay(res.delayMs, panelValue);   // guardado por fonte+legenda, como o ajuste manual
            int shown = res.delayMs;
            if (scaled) {
                // escala diferente de 1 (legenda de outro fps): o atraso certo AGORA, sem esperar o ciclo (que depois acompanha o modelo)
                shown = Math.max(-MAX_DELAY_MS, Math.min(MAX_DELAY_MS, AudioSyncAuto.delayAt(res.scale, res.offsetMs, player.getTime())));
                subDelayMs = shown;
                applySubDelay();
                if (panelValue != null) panelValue.setText(Textos.t(delayLabel()));
            }
            reflushSubs(dBefore, subDelayMs);
            if (audioSync != null) audioSync.noteExternalDelay();
            String hint = scaled ? " — velocidade corrigida (" + CrashReporter.fpsHint(res.scale) + ")" : "";
            concludeAutoSync("sincronizada", res.note, res, "Legenda sincronizada (" + signedSecs(shown) + ")" + hint, null);
        } else if (res.status == AutoSync.OK) {
            String extra = subDelayMs != 0 ? " (" + signedSecs(subDelayMs) + " confere)" : "";
            if (audioSync != null) audioSync.noteExternalDelay();
            concludeAutoSync("ja_certa", res.note, res, "Legenda já estava certa" + extra, null);
        } else {
            String why = res.userMsg != null ? res.userMsg : "Não consegui acertar esta legenda.";
            concludeAutoSync("nao_confirmou", res.note + " | " + why, res, "Não consegui confirmar pelo áudio — ajusta à mão", why + " Ajuste à mão com os botões abaixo.");
        }
    }

    // ---------- legenda embutida: ler o texto pelo índice do MKV e desenhá-la pelo app (assim o atraso, a escala e a sincronização funcionam) ----------
    private void beginEmbedded(final int track, final int gen) {
        String found = null;
        int ordinal = -1, n = 0;
        Engine.Track[] all = player.getSpuTracks();
        if (all != null) for (Engine.Track d : all) {
            if (d.id == -1 || isDownloaded(d.id)) continue;
            if (d.id == track) { found = d.name == null ? "" : d.name; ordinal = n; }
            n++;
        }
        if (found == null) {
            concludeAutoSync("erro", "faixa de legenda não encontrada", null, "Não consegui confirmar pelo áudio — ajusta à mão", "Não achei a legenda ativa.");
            return;
        }
        final String name = found;
        final int ord = ordinal;
        autoSource = "embutida";
        Object[] known = embVirtual.get(name);
        if (known != null && trackExists((Integer) known[1])) {
            glog("legenda embutida já lida antes: uso o texto guardado");
            switchToVirtual((SubtitleSync.Cand) known[0], (Integer) known[1], name, gen);
            return;
        }
        autoWhat = "A ler a legenda do vídeo…";
        final String u = url;
        final boolean small = tv;   // Fire TV Stick (32 bits, pouca RAM): menos conexões ao mesmo tempo
        new Thread(() -> {
            EmbeddedSubs.Src src = EmbeddedSubs.source(u);
            EmbeddedSubs.Out out;
            if (src == null) { out = new EmbeddedSubs.Out(); out.why = "endereço do vídeo não suportado"; }
            else {
                out = EmbeddedSubs.extract(src, ord, () -> autoGen != gen, SystemClock.uptimeMillis() + 150_000L, small ? 3 : 4, m -> ui.post(() -> glog(m)));
                src.close();
            }
            final EmbeddedSubs.Out o = out;
            ui.post(() -> embeddedRead(o, track, name, gen));
        }, "gf-embsubs-main").start();
    }

    private boolean trackExists(int id) {
        Engine.Track[] all = player == null ? null : player.getSpuTracks();
        if (all != null) for (Engine.Track d : all) if (d.id == id) return true;
        return false;
    }

    private void embeddedRead(EmbeddedSubs.Out out, int track, String name, int gen) {
        if (gen != autoGen || !autoRunning || player == null || isFinishing()) return;
        if (out.srt == null) {
            autoSource = "embutida(sem texto: " + out.why + ")";
            glog("legenda embutida: não deu para ler o texto: " + out.why);
            concludeAutoSync("nao_confirmou", "legenda embutida sem texto: " + out.why, null, "Não consegui confirmar pelo áudio — ajusta à mão",
                    "Não consegui ler o texto da legenda do vídeo (" + out.why + "). Ela costuma já vir certa; se não estiver, ajuste à mão.");
            return;
        }
        autoSource = "embutida(texto lido: " + out.cues + " falas, " + out.codec + ", " + out.ms + " ms)";
        glog("legenda embutida lida: " + out.cues + " falas em " + out.ms + " ms (" + out.codec + "); passa a ser desenhada pelo app");
        int n = embVirtual.size();
        final SubtitleSync.Cand c = new SubtitleSync.Cand();
        c.url = "emb:" + name;
        final String embLang = !TrackMemory.LANG_PT.equals(subLang) && isTrackLang(subLang, name) && !isPortuguese(name) ? subLang : TrackMemory.LANG_PT;
        if (!TrackMemory.LANG_PT.equals(embLang)) c.lang = embLang;   // a faixa de outra língua do vídeo lida pelo app conta como legenda dessa língua (painel, escolha do motor)
        c.text = out.srt;
        c.lastMs = lastCueEnd(out.srt);
        c.rank = 500 + n;
        Uri b = blankSubtitle(101 + n);   // "app-N.srt": o app desenha a legenda e o libVLC recebe a faixa em branco
        if (b == null) { concludeAutoSync("erro", "sem espaço para o arquivo em branco", null, "Não consegui confirmar pelo áudio — ajusta à mão", "Não consegui preparar a legenda lida do vídeo. Ajuste à mão."); return; }
        c.uri = b;
        final java.util.HashSet<Integer> before = trackIds();
        try { player.addSlave(0 /* legenda */, b, false); }
        catch (Throwable t) { concludeAutoSync("erro", "o libVLC não aceitou a legenda lida: " + t, null, "Não consegui confirmar pelo áudio — ajusta à mão", "O player não aceitou a legenda lida do vídeo. Ajuste à mão."); return; }
        addedSubs++;
        attached.add(c);
        subLabels.add(TrackMemory.langName(embLang) + " (do vídeo, sincronizável)");
        awaitNewTrack(before, 24, id -> {
            if (gen != autoGen || !autoRunning || player == null || isFinishing()) return;
            if (id == null) {
                concludeAutoSync("erro", "o libVLC não mostrou a faixa nova", null, "Não consegui confirmar pelo áudio — ajusta à mão", "O player não aceitou a legenda lida do vídeo. Ajuste à mão.");
                return;
            }
            embVirtual.put(name, new Object[]{c, id});
            switchToVirtual(c, id, name, gen);
        });
    }

    private java.util.HashSet<Integer> trackIds() {
        java.util.HashSet<Integer> ids = new java.util.HashSet<>();
        Engine.Track[] all = player == null ? null : player.getSpuTracks();
        if (all != null) for (Engine.Track d : all) ids.add(d.id);
        return ids;
    }

    private interface IdDone { void on(Integer id); }

    private void awaitNewTrack(final java.util.HashSet<Integer> before, final int tries, final IdDone done) {
        Integer found = null;
        Engine.Track[] all = player == null ? null : player.getSpuTracks();
        if (all != null) for (Engine.Track d : all) if (!before.contains(d.id) && (found == null || d.id > found)) found = d.id;
        if (found != null) { done.on(found); return; }
        if (tries <= 0 || player == null) { done.on(null); return; }
        ui.postDelayed(() -> awaitNewTrack(before, tries - 1, done), 250);
    }

    /** passa para a legenda virtual (a embutida com o texto lido, em branco no libVLC e desenhada pelo app), mantém o atraso que a pessoa já tinha e analisa */
    private void switchToVirtual(final SubtitleSync.Cand c, final int tid, String name, final int gen) {
        final int carry = subDelayMs;
        userPickedSub = true;
        player.setSpuTrack(tid);
        panelTrack = tid;
        lastSyncKey = "\u0000";
        syncDelayToTrack(tid);
        if (carry != 0 && subDelayMs == 0) setSubDelay(carry, panelValue);
        glog("legenda embutida \"" + name + "\" agora desenhada pelo app (faixa " + tid + "); atraso mantido: " + subDelayMs + " ms");
        autoWhat = "A sincronizar…";
        ui.postDelayed(() -> {
            if (gen != autoGen || !autoRunning || player == null || isFinishing()) return;
            if (player.getSpuTrack() != tid) player.setSpuTrack(tid);
            lastSyncKey = "\u0000";
            syncDelayToTrack(tid);
            beginAnalysis(c, tid, gen);
        }, 1600);
    }

    // ---------- ajuste manual do atraso da legenda ----------
    // libVLC: setSpuDelay(microssegundos); positivo = a legenda aparece MAIS TARDE (funciona na Fire TV)
    // O atraso é guardado por VÍDEO + FONTE (hash/nome do arquivo) + LEGENDA (url da baixada ou "emb:" + nome da faixa):
    // só volta a ser aplicado quando a mesma fonte E a mesma legenda estão ativas ("sub-delay-3"; o antigo "sub-delay-2", por título, não é mais lido).
    private static final String DELAY_PREFS = "sub-delay-4";

    private String sourceId() {
        String h = srcHash;
        if (h != null) return "h:" + h;
        String n = srcName != null ? srcName : SubtitleSync.fileNameOf(url, null);
        if (n != null) return "f:" + n;
        String u = url;
        int q = u.indexOf('?');
        if (q >= 0) u = u.substring(0, q);
        return "u:" + Integer.toHexString(u.hashCode());
    }

    /** legenda baixada que corresponde à faixa do VLC (as baixadas são as faixas novas, na ordem em que foram adicionadas); null se for embutida/desativada */
    private SubtitleSync.Cand candForTrack(int trackId, Engine.Track[] tracks) {
        if (trackId == -1 || tracks == null) return null;
        int n = 0;
        for (Engine.Track d : tracks) {
            if (d.id == -1 || !isDownloaded(d.id)) continue;
            if (d.id == trackId) return n < attached.size() ? attached.get(n) : null;
            n++;
        }
        return null;
    }

    /** chave do atraso para a faixa; null se não há legenda ativa */
    private String delayKeyFor(int trackId, Engine.Track[] tracks) {
        if (trackId == -1 || tracks == null) return null;
        String sub = null;
        SubtitleSync.Cand c = candForTrack(trackId, tracks);
        // o atraso manual é medido em cima do arquivo JÁ reescrito pelo ajuste automático: se o ajuste for outro (hash resolveu desta vez, outra referência), o atraso guardado não vale
        if (c != null) sub = (c.url != null ? c.url : "cand" + c.rank) + "#" + c.sig;
        else for (Engine.Track d : tracks) if (d.id == trackId) sub = "emb:" + d.name;
        if (sub == null) return null;
        return "d3:" + (metaId != null ? metaId : "u") + "|" + sourceId() + "|" + sub;
    }

    private int savedDelay(String key) {
        if (key == null) return 0;
        try { return getSharedPreferences(DELAY_PREFS, MODE_PRIVATE).getInt(key, 0); } catch (Exception e) { return 0; }
    }

    /** a legenda ativa mudou (ou ficou conhecida): carrega o atraso guardado dela (ou 0) e aplica */
    private void syncDelayToTrack(int trackId) {
        if (player == null) return;
        String k = delayKeyFor(trackId, player.getSpuTracks());
        String tag = k == null ? "" : k;
        if (tag.equals(lastSyncKey)) return;
        lastSyncKey = tag;
        int sv = savedDelay(k);
        if (sv == 0 && k != null && srcHash != null) {   // ajustado antes de o hash do ficheiro ser conhecido: estava guardado pelo nome do ficheiro
            String h = srcHash;
            String old;
            try { srcHash = null; old = delayKeyFor(trackId, player.getSpuTracks()); } finally { srcHash = h; }
            sv = savedDelay(old);
            if (sv != 0) { getSharedPreferences(DELAY_PREFS, MODE_PRIVATE).edit().putInt(k, sv).apply(); glog("atraso da legenda: passa da chave do nome para a do hash"); }
        }
        subDelayMs = Math.max(-MAX_DELAY_MS, Math.min(MAX_DELAY_MS, sv));
        applySubDelay();
        glog("atraso da legenda ativa (" + (k == null ? "nenhuma" : k) + "): " + subDelayMs + " ms");
        if (subDelayMs != 0 && !tag.equals(announcedKey)) {
            announcedKey = tag;
            notice("Legenda: atraso guardado " + signedSecs(subDelayMs));
        }
    }

    private void notice(String s) { notice(s, 3000); }

    private void notice(String s, long ms) {
        glog("AVISO na tela: " + s);
        noticeQuiet(s, ms);
    }

    /** o mesmo aviso, sem linha no registro (o andamento da sincronização se repete a cada segundo) */
    private void noticeQuiet(String s, long ms) {
        if (noticeLabel == null) return;
        noticeLabel.setText(Textos.t(s));
        noticeLabel.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hideNotice);
        ui.postDelayed(hideNotice, ms);
    }

    /**
     * Registo da mudança de atraso feita pelo motor. O VLC lê o arquivo de legenda só para a frente (as falas já enviadas ficam com o tempo antigo),
     * mas as estratégias de religar a faixa que se experimentaram (religar, reselecionar, rampa, readicionar) não deram melhor resultado do que não fazer
     * nada: ficou o atraso simples, sem mexer na faixa.
     */
    private void reflushSubs(int before, int after) {
        if (player == null || before == after) return;
        glog("AUDIOSYNC legenda: atraso " + before + " -> " + after + " ms, faixa " + player.getSpuTrack() + ", posição " + player.getTime() + " ms");
    }

    private void applySubDelay() {
        if (player == null) return;
        // legenda desenhada pelo app: o atraso já é aplicado por overlayTick (tempo - subDelayMs); a faixa do libVLC é um arquivo em branco, então não há
        // por que chamar o código nativo (menos uma chamada nativa no momento em que o automático acerta a legenda)
        if (appSubs) return;
        try { player.setSpuDelay(subDelayMs * 1000L); } catch (Exception ignored) {}
    }

    private String delayLabel() { return subDelayMs == 0 ? "0,0 s" : signedSecs(subDelayMs); }

    /** define o atraso da legenda ativa (limite ±600 s), guarda por fonte+legenda, aplica e atualiza o texto */
    private void setSubDelay(int ms, TextView label) {
        subDelayMs = Math.max(-MAX_DELAY_MS, Math.min(MAX_DELAY_MS, ms));
        String k = player == null ? null : delayKeyFor(player.getSpuTrack(), player.getSpuTracks());
        if (k != null) {
            lastSyncKey = k;
            delayUnsaved = false;
            try { getSharedPreferences(DELAY_PREFS, MODE_PRIVATE).edit().putInt(k, subDelayMs).apply(); } catch (Exception ignored) {}
        } else delayUnsaved = true;
        applySubDelay();
        if (label != null) label.setText(Textos.t(delayLabel()));
        glog("atraso da legenda: " + subDelayMs + " ms (" + (k == null ? "sem legenda ativa, não guardado" : k) + ")");
    }

    /** o atraso foi mexido sem haver chave de legenda (ainda desconhecida): guarda assim que ela ficar conhecida (overlayTick) */
    private boolean delayUnsaved = false;

    private void changeSubDelay(int deltaMs, boolean reset, TextView label) {
        userEdits++;
        int was = subDelayMs;
        setSubDelay(reset ? 0 : subDelayMs + deltaMs, label);
        // o ajuste manual sempre vence e se vê na hora: redesenha a fala já com o atraso novo (sem esperar o próximo ciclo) e deixa o estado no registro (Detalhes)
        try { if (subOverlay != null && player != null) overlayTick(); } catch (Throwable ignored) {}
        glog("ajuste manual: " + was + " -> " + subDelayMs + " ms (legenda do app " + (appSubs ? "ligada" : "desligada: o libVLC desenha") + ", falas=" + (ovCues == null ? 0 : ovCues.size()) + ", tempo " + (player == null ? -1 : player.getTime()) + " ms)");
        if (statusFixed && !autoRunning && subPanelOpen) { statusFixed = false; refreshSubPanel(); }
    }

    /** botão do diálogo de sincronização: selecionável com o controle remoto, com borda branca no foco */
    private TextView syncButton(String s) {
        TextView t = pill(s);
        t.setFocusable(true);
        t.setGravity(Gravity.CENTER);
        ((GradientDrawable) t.getBackground()).setColor(0x40FFFFFF);
        t.setOnFocusChangeListener((view, has) -> {
            GradientDrawable g = (GradientDrawable) view.getBackground();
            g.setStroke(dp(has ? 3 : 1), has ? 0xFFFFFFFF : 0x2EFFFFFF);
        });
        return t;
    }

    /** botão de passo: toque = um passo; segurar (toque longo, ou OK mantido no controle) repete a cada ~150 ms e acelera */
    private TextView stepButton(String label, final int deltaMs, final TextView value) {
        final TextView b = syncButton(label);
        b.setPadding(dp(12), dp(9), dp(12), dp(9));
        b.setOnClickListener(v -> changeSubDelay(deltaMs, false, value));
        final long[] since = {0, 0}; // [início do segurar, último passo do controle]
        final boolean[] held = {false};
        final Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            held[0] = true;
            stepHeld(deltaMs, since[0], value);
            ui.postDelayed(tick[0], 150);
        };
        b.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    held[0] = false;
                    since[0] = SystemClock.uptimeMillis();
                    ui.postDelayed(tick[0], 400);
                    return false;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    ui.removeCallbacks(tick[0]);
                    if (held[0]) { held[0] = false; v.setPressed(false); return true; } // já repetiu: não conta como clique
                    return false;
                default:
                    return false;
            }
        });
        b.setOnKeyListener((v, keyCode, ev) -> {
            if (keyCode != android.view.KeyEvent.KEYCODE_DPAD_CENTER && keyCode != android.view.KeyEvent.KEYCODE_ENTER) return false;
            if (ev.getAction() == android.view.KeyEvent.ACTION_DOWN) {
                if (ev.getRepeatCount() == 0) { held[0] = false; return false; } // primeiro toque: clique normal
                long now = SystemClock.uptimeMillis();
                if (!held[0]) { held[0] = true; since[0] = now; since[1] = 0; }
                if (now - since[1] >= 150) { since[1] = now; stepHeld(deltaMs, since[0], value); }
                return true;
            }
            if (ev.getAction() == android.view.KeyEvent.ACTION_UP && held[0]) { held[0] = false; v.setPressed(false); return true; }
            return false;
        });
        return b;
    }

    /** um passo de quem está segurando o botão: quanto mais tempo, maior o salto */
    private void stepHeld(int deltaMs, long since, TextView value) {
        long el = SystemClock.uptimeMillis() - since;
        int mult = el < 1500 ? 1 : el < 3000 ? 3 : el < 5000 ? 10 : 30;
        changeSubDelay(deltaMs * mult, false, value);
    }

    private interface TrackSetter { void set(int id); }

    private void pickTrack(String title, Engine.Track[] tracks, int current, TrackSetter setter) {
        ui.removeCallbacks(hideControls);
        if (tracks == null || tracks.length == 0) {
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle(Textos.t(title)).setMessage(Textos.t("Este vídeo não tem opções de " + title.toLowerCase(Locale.ROOT) + "."))
                    .setPositiveButton("OK", null).show();
            return;
        }
        String[] names = new String[tracks.length];
        int checked = -1;
        for (int i = 0; i < tracks.length; i++) {
            names[i] = tracks[i].id == -1 ? Textos.t("Desativado") : tracks[i].name;
            if (tracks[i].id == current) checked = i;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(Textos.t(title))
                .setSingleChoiceItems(names, checked, (d, which) -> { setter.set(tracks[which].id); d.dismiss(); scheduleHide(); })
                .setNegativeButton(Textos.t("Cancelar"), null)
                .show();
    }

    private void setControlsVisible(boolean show) {
        if (loading) return; // carregando: os controles não aparecem nem somem
        if (!show && controlFocused() && focusSink != null) focusSink.requestFocus();
        ui.removeCallbacks(hideControls);
        if (show != controlsShown || (show && controls.getAlpha() < 1f)) {
            controlsShown = show;
            raiseSubs(show);
            controls.animate().cancel();
            if (show) {
                if (controls.getVisibility() != View.VISIBLE) { controls.setAlpha(0f); controls.setVisibility(View.VISIBLE); }
                controls.animate().alpha(1f).setDuration(180).setInterpolator(new android.view.animation.DecelerateInterpolator())
                        .start();
            } else {
                controls.animate().alpha(0f).setDuration(240).setInterpolator(new android.view.animation.AccelerateInterpolator())
                        .withEndAction(() -> { if (!controlsShown) controls.setVisibility(View.GONE); }).start();
            }
        }
        if (show) scheduleHide();
        immersive();
    }

    // ---------- legendas acima dos botões ----------
    // Com os controles à mostra a legenda sobe para ficar acima da linha do tempo; ao esconder, volta ao lugar. Só mexe na posição
    // da vista das LEGENDAS (a segunda SurfaceView do VLC): a vista do vídeo, a superfície e a escala não são tocadas.
    private String lastViewsLog = "";

    private View subsView() {
        if (videoLayout == null) return null;
        ArrayList<View> found = new ArrayList<>();
        collectVideoViews(videoLayout, found);
        View vid = findVideoView(videoLayout);
        StringBuilder sb = new StringBuilder("vistas do vídeo:");
        for (View c : found) sb.append(' ').append(c.getClass().getSimpleName()).append(c == vid ? "(vídeo)" : "");
        if (!sb.toString().equals(lastViewsLog)) { lastViewsLog = sb.toString(); glog(lastViewsLog); }
        // a vista das legendas é a outra (SurfaceView no celular; na TV pode ser outra TextureView)
        for (View c : found) if (c != vid) return c;
        return null;
    }

    private void raiseSubs(boolean up) {
        try {
            View sv = subsView();
            if (sv == null && subOverlay == null) return;
            float ty = 0f;
            if (up) {
                // a última linha da legenda fica logo acima do painel de vidro (o topo do painel, não o do degradê)
                int h = ((View) controls).getHeight(), top = bottomBar == null ? 0 : bottomBar.getTop() + (glassPanel == null ? dp(36) : glassPanel.getTop());
                ty = h > 0 && top > 0 ? -(h - top - dp(16)) : -dp(110);
                ty = Math.max(ty, -dp(220));
            }
            if (sv != null) {
                sv.animate().cancel();
                sv.animate().translationY(ty).setDuration(up ? 180 : 240).start();
            }
            if (subOverlay != null) {
                subOverlay.animate().cancel();
                subOverlay.animate().translationY(ty).setDuration(up ? 180 : 240).start();
            }
        } catch (Throwable t) { glog("legenda acima dos botões: " + t); }
    }

    private void scheduleHide() {
        ui.removeCallbacks(hideControls);
        if (player != null && player.isPlaying() && !userSeeking && messageLabel.getVisibility() != View.VISIBLE) {
            ui.postDelayed(hideControls, HIDE_DELAY_MS);
        }
    }

    // ---------- aparência ----------
    private TextView text(String s, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(Textos.t(s));
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        if (!tv) t.setShadowLayer(6, 0, 1, 0x99000000);   // TV: sem sombra de texto ao vivo (os véus de cima e de baixo já escurecem o vídeo)
        return t;
    }

    /** TV: margens da zona segura de overscan (5 % de cada lado) */
    private int tvSafeX() { return Math.round(getResources().getDisplayMetrics().widthPixels * 0.05f); }
    private int tvSafeY() { return Math.round(getResources().getDisplayMetrics().heightPixels * 0.05f); }

    /** TV: os tempos do player legíveis a 3 m */
    private void tvTimeStyle(TextView t) {
        float h = getResources().getDisplayMetrics().heightPixels / 1080f;
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 32f * h);
        try { t.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(this, R.font.inter_medium)); } catch (Exception ignored) {}
        t.setFontFeatureSettings("tnum");
        t.setMinWidth(Math.round(150f * h));
    }

    /** botão em "vidro" arredondado */
    private TextView pill(String s) {
        TextView t = text(s, 15, true);
        t.setPadding(dp(16), dp(9), dp(16), dp(9));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x73141416);
        g.setCornerRadius(dp(22));
        g.setStroke(dp(1), 0x2EFFFFFF);
        t.setBackground(g);
        t.setClickable(true);
        return t;
    }

    private GradientDrawable gradient(int[] colors, GradientDrawable.Orientation o) {
        return new GradientDrawable(o, colors);
    }

    private FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private static String format(long ms) {
        if (ms < 0) ms = 0;
        long s = ms / 1000, h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec) : String.format(Locale.ROOT, "%d:%02d", m, sec);
    }

    @SuppressWarnings("deprecation")
    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) immersive();
    }

    // ---------- ciclo de vida ----------
    private boolean resumeOnReturn = false;

    /** quem fechou a tela: fica nas migalhas; se não foi o usuário (Voltar) nem o fim do filme, manda um relatório (a causa do "voltou para a página inicial") */
    @Override
    public void finish() {
        if (exitFading) { super.finish(); return; }   // segunda volta: o ecrã já voltou ao modo normal
        boolean fade = tv && rateApplied && !handedOff && !destroyed && !isFinishing() && !rateHold;
        try {
            StringBuilder sb = new StringBuilder();
            StackTraceElement[] st = new Throwable().getStackTrace();
            boolean user = false;
            for (int i = 1; i < Math.min(st.length, 14); i++) {
                String m = st[i].getClassName().replaceFirst(".*\\.", "") + "." + st[i].getMethodName() + ":" + st[i].getLineNumber();
                sb.append(m).append(" < ");
                if (m.contains("onBackPressed") || m.contains("performClick") || m.contains("dispatchKeyEvent")
                        || m.contains("BackInvoked") || m.contains("RequestFinishCallback")) user = true;   // Android 12+: o Voltar normal volta ao app por um callback do sistema
            }
            long t = player == null ? -1 : player.getTime(), len = player == null ? -1 : player.getLength();
            boolean fim = ended || (len > 0 && t > len - 60_000);
            glog("ciclo: finish() chamado por " + sb + " tempo=" + t + "/" + len + " usuario=" + user + " fim=" + fim);
            if (!user && !fim && !handedOff && !noticeShown && !isFinishing()) CrashReporter.event("PLAYER_FECHOU_SOZINHO", "A tela do player foi fechada sem o usuário pedir.\nfinish() chamado por: " + sb + "\ntempo=" + t + " de " + len);
        } catch (Throwable ignored) {}
        if (fade) { beginExitFade(); return; }
        super.finish();
    }

    /** diagnóstico do ciclo de vida: estado do player e das vistas de vídeo (aparece no log GabiFlixPlayer) */
    private void lifeLog(String w) {
        try {
            View v = videoLayout == null ? null : findVideoView(videoLayout);
            glog(String.format(Locale.ROOT, "ciclo: %s, tocando=%s, tempo=%d, escala=%d, atraso=%d, vista=%s %dx%d, vout=%s", w,
                    player != null && player.isPlaying(), player == null ? -1 : player.getTime(), scaleIndex, subDelayMs,
                    v == null ? "nenhuma" : v.getClass().getSimpleName(), v == null ? 0 : v.getWidth(), v == null ? 0 : v.getHeight(),
                    player != null && player.viewsAttached()));
        } catch (Throwable t) { glog("ciclo: " + w + " (erro " + t + ")"); }
    }

    /**
     * Sair do app (HOME, seletor de apps, tela apagada) destrói a superfície do vídeo. O libVLC fecha a saída de vídeo e, ao voltar,
     * a superfície nova não recebia imagem (tela toda preta; o som seguia). Por isso, ao parar, as vistas são soltas do player
     * (como faz o VLC para Android) e, ao começar de novo, são ligadas outra vez, o que abre uma saída de vídeo nova; se o filme
     * estava em pausa, um "seek" para o mesmo instante faz aparecer o quadro. O modo Preencher e o atraso da legenda são reaplicados.
     */
    private boolean viewsDetached = false, refreshFrame = false;
    private long returnTime = -1;

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        ui.removeCallbacks(bgRelease);
        if (PlayerRelease.shouldReopen(bgReleased)) {   // o leitor foi solto em segundo plano (TV): recria a tela no mesmo ponto (como depois de o sistema matar o processo)
            glog("leitor solto: a tela voltou, reabre no ponto " + bgPos + " ms");
            bgReleased = false; bgReopening = true;
            recreate();
            return;
        }
        if (player != null && viewsDetached) reattachViews();
        lifeLog("onStart");
        if (pipNow() && lifecyclePaused && !bgReopening) {   // o ecrã apagou e voltou com a janela pequena aberta: não há onResume
            lifecyclePaused = false;
            if (player != null && resumeOnReturn) { resumeOnReturn = false; returnTime = -1; player.play(); }
        }
        if (audioSync != null) audioSync.onReturn("onStart");
    }

    @Override
    protected void onStop() {
        visible = false;
        lifeLog("onStop");
        leavePause();
        if (pipLeft) finish();   // a janela pequena foi fechada (alguns Android avisam antes de parar)
        if (player != null && !viewsDetached && !isFinishing()) {
            try {
                returnTime = player.getTime();
                player.detachViews();
                viewsDetached = true;
            } catch (Throwable t) { glog("ciclo: não soltou as vistas: " + t); }
        }
        if (gx("gfNoBgRelease") == null && PlayerRelease.shouldSchedule(tv, isFinishing(), destroyed, bgReleased, player != null)) ui.postDelayed(bgRelease, PlayerRelease.DELAY_MS);
        super.onStop();
    }

    // ---------- TV: soltar o leitor parado em segundo plano ----------
    private boolean bgReleased = false, bgReopening = false, bgPausedByUser = false, bgStartPaused = false;
    private long bgPos = -1;
    private final Runnable bgRelease = this::releaseInBackground;

    /**
     * Na TV, a tela ficou parada fora de vista (HOME, ecrã apagado) e não vai terminar: solta o motor, as legendas lidas, o AudioSync (e o processo :audiocap),
     * o cartão do próximo episódio, os temporizadores e o tradutor, para a app não ficar horas com ~300 MB nativos até o sistema a matar.
     * O ponto já ficou guardado no onPause (Continuar a ver); as faixas lembradas estão nas preferências (TrackMemory). Ao voltar, o onStart recria a tela.
     */
    private void releaseInBackground() {
        if (!PlayerRelease.shouldReleaseNow(tv, visible, isFinishing(), destroyed, bgReleased, player != null)) return;
        final long t0 = SystemClock.elapsedRealtime();
        try {
            long t = -1;
            try { t = player.getTime(); } catch (Throwable ignored) {}
            bgPos = t > 0 ? t : (returnTime > 0 ? returnTime : Math.max(0, lastGoodMs));
            bgPausedByUser = pausedByUser;
            try { savePosition(true); } catch (Throwable ignored) {}
            if (bgPos <= 0) { glog("leitor: sem ponto para guardar, não solto"); return; }
            glog("leitor solto ao sair: a soltar na posição " + bgPos + " ms. antes: " + CrashReporter.memLine());
            hideAcertadas();
            if (tradutor != null) { tradutor.cancel(); tradutor = null; CrashReporter.analiseHook = null; }
            if (flow != null) flow.destroy();
            ui.removeCallbacksAndMessages(null);
            if (memTel != null) { memTel.stop(); memTel = null; }
            if (barThread != null) { barThread.quit(); barThread = null; }
            autoGen++;
            if (audioSync != null) audioSync.stop();
            if (noisyRx != null) { try { unregisterReceiver(noisyRx); } catch (Throwable ignored) {} noisyRx = null; }
            abandonAudioFocus();
            destroyed = true;   // daqui em diante a tela comporta-se como destruída (todas as guardas já olham para isto); o onStart recria-a
            releaseRateMode();
            if (ovExec != null) { ovExec.shutdownNow(); ovExec = null; }
            ovCues = null; ovCand = null;
            attached.clear();
            synchronized (barRowSamples) { barRowSamples.clear(); barColSamples.clear(); }
            final Engine p = player;
            player = null;
            try { p.setListener(null); } catch (Throwable ignored) {}
            try { if (!viewsDetached) p.detachViews(); } catch (Throwable ignored) {}
            VlcReaper.run(() -> {
                try { p.stop(); } catch (Throwable ignored) {}
                try { p.release(); } catch (Throwable ignored) {}
            });
            bgReleased = true;
            final long took = SystemClock.elapsedRealtime() - t0;
            Thread gc = new Thread(() -> {   // o relatório mostra o efeito: memória uns segundos depois de soltar
                try { Thread.sleep(4000); } catch (InterruptedException ignored) {}
                Runtime.getRuntime().gc(); System.runFinalization();
                glog("leitor solto ao sair: " + CrashReporter.memLine() + " (soltar levou " + took + " ms na tela)");
            }, "gf-bg-gc");
            gc.setPriority(Thread.MIN_PRIORITY);
            gc.start();
        } catch (Throwable th) { glog("leitor: não soltou ao sair: " + th); }
    }

    private void reattachViews() {
        try {
            lastScaleW = -1; lastScaleH = -1;
            player.attachViews(videoLayout, wantTexture());
            viewsDetached = false;
            refreshFrame = true;
            applySubDelay();
            if (scaleIndex != 0) ui.post(this::applyScale);
            // se o evento de saída de vídeo não vier, força o quadro mesmo assim
            ui.postDelayed(this::refreshFrameNow, 2500);
        } catch (Throwable t) { glog("ciclo: não ligou as vistas: " + t); }
    }

    /** filme em pausa depois de voltar: um seek para o mesmo ponto faz a saída de vídeo nova desenhar o quadro */
    private void refreshFrameNow() {
        if (!refreshFrame || player == null || isFinishing()) return;
        refreshFrame = false;
        try {
            if (!player.isPlaying() && !resumeOnReturn) {
                long t = returnTime > 0 ? returnTime : player.getTime();
                if (t > 0) player.setTime(t);
            }
            glog("ciclo: quadro reposto, tempo=" + player.getTime());
        } catch (Throwable t) { glog("ciclo: quadro: " + t); }
    }

    @Override
    protected void onPause() {
        super.onPause();
        lifeLog("onPause");
        hideAcertadas();
        pipResumed = false;
        if (pipNow() || (android.os.Build.VERSION.SDK_INT >= 31 && pipReady())) {   // vai (ou pode ir) para a janela pequena: o filme continua
            savePosition(true);
            ui.removeCallbacks(pipOrPause);
            ui.postDelayed(pipOrPause, 1000);
            return;
        }
        leavePause();
    }

    /** a tela deixou mesmo de estar à vista: pausa e guarda o ponto */
    private void leavePause() {
        ui.removeCallbacks(pipOrPause);
        if (lifecyclePaused) return;
        if (audioSync != null) audioSync.onPause();
        lifecyclePaused = true;
        if (player != null) { resumeOnReturn = !pausedByUser && (player.isPlaying() || playing); savePosition(true); player.pause(); }
    }

    // ---------- janela pequena (picture-in-picture), só no telemóvel e no tablet ----------
    // Sair com o filme a andar (Início) ou o botão do canto: o filme continua numa janela pequena, só com a imagem e as legendas. Fechar a janela fecha o filme.
    private static final String PIP_CMD = "io.github.gabrielxyz404.gabiflix.PIP";
    private boolean inPip = false, pipResumed = false, pipLeft = false;
    private String pipKey = "";
    private android.content.BroadcastReceiver pipRx;
    private final Runnable pipOrPause = () -> { if (!pipResumed && !pipNow() && !destroyed) leavePause(); };
    private final Runnable pipTick = new Runnable() {
        @Override public void run() { if (destroyed) return; refreshPip(); ui.postDelayed(this, 500); }
    };

    private boolean pipOk() {
        return android.os.Build.VERSION.SDK_INT >= 26 && !tv && getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE);
    }
    private boolean pipNow() { return android.os.Build.VERSION.SDK_INT >= 26 && isInPictureInPictureMode(); }
    /** há um filme a andar que valha a pena continuar na janela pequena */
    private boolean pipReady() { return pipRx != null && player != null && playing && !loading && !pausedByUser && !gaveUpShown && !handedOff && !ended && !isFinishing(); }

    /** a janela pequena de um filme ainda está aberta? */
    static boolean pipOpen() { java.lang.ref.WeakReference<PlayerActivity> w = current; PlayerActivity p = w == null ? null : w.get(); return p != null && p.inPip && !p.isFinishing(); }
    /** outro filme vai abrir: fecha a janela pequena; true = havia uma */
    static boolean closePip() {
        if (!pipOpen()) return false;
        PlayerActivity p = current.get();
        p.glog("janela pequena: fecha, vai abrir outro filme");
        p.savePosition(true);
        p.finish();
        return true;
    }

    private void setupPip() {
        if (!pipOk()) return;
        pipRx = new android.content.BroadcastReceiver() {
            @Override public void onReceive(android.content.Context c, Intent in) {
                int k = in.getIntExtra("k", 0);
                if (player == null || !inPip) return;
                if (k == 0) togglePlay(); else skip(k * 10000L, false);
                refreshPip();
            }
        };
        android.content.IntentFilter f = new android.content.IntentFilter(PIP_CMD);
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(pipRx, f, 4 /* RECEIVER_NOT_EXPORTED */); else registerReceiver(pipRx, f);
        ui.postDelayed(pipTick, 500);
        if (pipNow()) { inPip = true; ui.post(() -> pipChrome(true)); }   // reaberta dentro da janela pequena (episódio seguinte, troca de fonte)
    }

    @android.annotation.TargetApi(26)
    private android.app.RemoteAction pipAction(PlayerUi.Icon ic, String name, int k) {
        int n = dp(24);
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.ARGB_8888);
        PlayerUi.drawIcon(new android.graphics.Canvas(b), ic, n / 2f, n / 2f, n, Color.WHITE, new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG));
        android.app.PendingIntent p = android.app.PendingIntent.getBroadcast(this, 40 + k, new Intent(PIP_CMD).setPackage(getPackageName()).putExtra("k", k),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE);
        return new android.app.RemoteAction(android.graphics.drawable.Icon.createWithBitmap(b), Textos.t(name), Textos.t(name), p);
    }

    /** o formato do filme (dentro do que o Android aceita), os três botões e, do Android 12 em diante, se o Início leva à janela pequena */
    @android.annotation.TargetApi(26)
    private android.app.PictureInPictureParams pipParams(boolean auto) {
        float a = videoAspect();
        a = a > 0 ? Math.max(0.45f, Math.min(2.35f, a)) : 16f / 9f;
        ArrayList<android.app.RemoteAction> l = new ArrayList<>();
        l.add(pipAction(PlayerUi.Icon.REPLAY, "Retroceder 10 s", -1));
        l.add(pipAction(pausedByUser ? PlayerUi.Icon.PLAY : PlayerUi.Icon.PAUSE, "Reproduzir ou pausar", 0));
        l.add(pipAction(PlayerUi.Icon.FORWARD, "Avançar 10 s", 1));
        android.app.PictureInPictureParams.Builder b = new android.app.PictureInPictureParams.Builder().setAspectRatio(new android.util.Rational(Math.round(a * 1000), 1000)).setActions(l);
        int w = videoLayout.getWidth(), h = videoLayout.getHeight();
        if (!inPip && w > 0 && h > 0) {   // onde a imagem está no ecrã, para a janela encolher a partir dela
            int iw = Math.min(w, Math.round(h * a)), ih = Math.min(h, Math.round(w / a)), x = (w - iw) / 2, y = (h - ih) / 2;
            b.setSourceRectHint(new android.graphics.Rect(x, y, x + iw, y + ih));
        }
        if (android.os.Build.VERSION.SDK_INT >= 31) b.setAutoEnterEnabled(auto).setSeamlessResizeEnabled(true);
        return b.build();
    }

    private void refreshPip() {
        if (android.os.Build.VERSION.SDK_INT < 26 || pipRx == null || isFinishing() || videoLayout == null) return;
        boolean auto = pipReady();
        String k = auto + "|" + pausedByUser + "|" + Math.round(videoAspect() * 100) + "|" + inPip + "|" + videoLayout.getWidth();
        if (k.equals(pipKey)) return;
        pipKey = k;
        try { setPictureInPictureParams(pipParams(auto)); } catch (Throwable t) { glog("janela pequena: " + t); }
    }

    private void enterPip() {
        if (android.os.Build.VERSION.SDK_INT < 26 || pipRx == null || player == null || inPip) return;
        try { if (!enterPictureInPictureMode(pipParams(pipReady()))) glog("janela pequena: o Android não deixou"); } catch (Throwable t) { glog("janela pequena: " + t); }
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (android.os.Build.VERSION.SDK_INT < 31 && pipReady()) enterPip();   // do 12 em diante é o próprio Android que o faz (setAutoEnterEnabled)
    }

    @Override
    @android.annotation.TargetApi(26)
    public void onPictureInPictureModeChanged(boolean in, android.content.res.Configuration cfg) {
        super.onPictureInPictureModeChanged(in, cfg);
        glog("janela pequena: " + (in ? "aberta" : visible ? "voltou ao ecrã inteiro" : "fechada"));
        if (!in && !visible) { finish(); return; }   // carregou no X da janela
        inPip = in;
        pipLeft = !in && !pipResumed;
        pipChrome(in);
        refreshPip();
    }

    /** na janela pequena só ficam a imagem e as legendas (à escala dela): tudo o resto sai para o lado e volta com o ecrã inteiro */
    private void pipChrome(boolean in) {
        if (in) { if (subPanelOpen) closeSubPanel(); setControlsVisible(false); }
        ViewGroup root = (ViewGroup) controls.getParent();
        for (int i = 0; i < root.getChildCount(); i++) {
            View v = root.getChildAt(i);
            if (v != videoLayout && v != subOverlay && v != spinner && v != rateCover) v.setTranslationX(in ? 100_000 : 0);
        }
        pipSubs();
        root.removeOnLayoutChangeListener(pipSize);
        if (in) root.addOnLayoutChangeListener(pipSize);
        else { immersive(); ui.post(this::applyScale); }
    }
    private final View.OnLayoutChangeListener pipSize = (v, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol || b - t != ob - ot) ui.post(this::pipSubs); };

    /** as legendas na janela pequena: as mesmas, encolhidas com ela mas 1,5 vezes maiores do que a conta certa, para se lerem */
    private void pipSubs() {
        if (subOverlay == null) return;
        View root = (View) subOverlay.getParent();
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) subOverlay.getLayoutParams();
        int w = root.getWidth(), h = root.getHeight();
        boolean small = inPip && w > 0 && h > 0;
        float sc = small ? h * 0.0825f / subOverlay.getTextSize() : 1f;
        lp.width = small ? Math.round(w / sc) : ViewGroup.LayoutParams.MATCH_PARENT;
        subOverlay.setLayoutParams(lp);
        subOverlay.addOnLayoutChangeListener(pipPivot);
        subOverlay.setPivotX(0);
        subOverlay.setPivotY(subOverlay.getHeight());
        subOverlay.setScaleX(sc);
        subOverlay.setScaleY(sc);
    }
    private final View.OnLayoutChangeListener pipPivot = (v, l, t, r, b, ol, ot, or, ob) -> v.setPivotY(b - t);

    @Override
    protected void onResume() {
        super.onResume();
        lifeLog("onResume");
        pipResumed = true;
        pipLeft = false;
        ui.removeCallbacks(pipOrPause);
        if (audioSync != null) audioSync.onReturn("onResume");
        lifecyclePaused = false;
        if (bgReopening) return;   // o onStart já mandou recriar a tela: esta (sem leitor) não faz mais nada
        holdScreen();
        if (player != null && resumeOnReturn) { resumeOnReturn = false; player.play(); }
        if (rec != null) rec.reset(nowSec(), -1);
        if (returnTime >= 0) { returnTime = -1; ui.post(() -> setControlsVisible(true)); } // volta com os controles à mostra
    }

    /**
     * Teclado/comando Bluetooth que liga ou desliga, mudança de tema, de tamanho de letra ou do ecrã: o manifesto diz que a tela trata isto sozinha
     * (configChanges), por isso o filme NÃO é reaberto. Só refaz o que depende do tamanho (zoom do modo Preencher) e volta ao modo imersivo.
     */
    @Override
    public void onConfigurationChanged(android.content.res.Configuration cfg) {
        super.onConfigurationChanged(cfg);
        android.util.Log.i("GFLIFE", "PlayerActivity.onConfigurationChanged (sem recriar) teclado=" + cfg.keyboard + " navegacao=" + cfg.navigation + " ui=" + cfg.uiMode + " fonte=" + cfg.fontScale);
        try { if (scaleIndex != 0) ui.post(this::applyScale); immersive(); } catch (Throwable ignored) {}
    }

    @Override
    protected void onDestroy() {
        android.util.Log.i("GFLIFE", "PlayerActivity.onDestroy finishing=" + isFinishing());
        final long tAll = SystemClock.elapsedRealtime();
        hideAcertadas();
        if (tradutor != null) { tradutor.cancel(); tradutor = null; CrashReporter.analiseHook = null; }   // sair do vídeo cancela a tradução (o processo dela morre)
        if (flow != null) flow.destroy();
        ui.removeCallbacksAndMessages(null);
        if (memTel != null) { memTel.stop(); memTel = null; }
        java.lang.ref.WeakReference<PlayerActivity> cr = current;
        final boolean last = cr != null && cr.get() == this;   // false = outro leitor já abriu (o onCreate dele corre antes deste onDestroy) e as marcas são as dele
        if (last) { current = null; CrashReporter.motor = ""; }
        if (barThread != null) { barThread.quit(); barThread = null; }
        autoGen++;
        if (audioSync != null) audioSync.stop();
        if (testRx != null) { try { unregisterReceiver(testRx); } catch (Throwable ignored) {} testRx = null; }
        if (pipRx != null) { try { unregisterReceiver(pipRx); } catch (Throwable ignored) {} pipRx = null; }
        if (noisyRx != null) { try { unregisterReceiver(noisyRx); } catch (Throwable ignored) {} noisyRx = null; }
        abandonAudioFocus();
        if (testFocusReq != null && audioMgr != null && android.os.Build.VERSION.SDK_INT >= 26) { try { audioMgr.abandonAudioFocusRequest(testFocusReq); } catch (Throwable ignored) {} testFocusReq = null; }
        destroyed = true;
        peakRun = false;
        glog("memória do filme ao fechar: " + peak.text() + (bufferPlan != null ? " | buffer=" + bufferPlan.mb + " MB" : " | buffer_ms=" + netCacheMs));
        releaseRateMode();
        if (ovExec != null) { ovExec.shutdownNow(); ovExec = null; }
        final Engine p = player;
        // o onPause já guardou a posição; guardar outra vez aqui ressuscitava os dados que a página acabara de confirmar (e a ficha apagara)
        if (p != null && !lifecyclePaused) savePosition(true);
        player = null;
        final long t0 = SystemClock.elapsedRealtime();
        if (closeSync) {
            // só nos testes (gfCloseSync=1): o comportamento antigo, tudo na thread da tela, para medir antes e depois no mesmo APK
            try { if (p != null) { p.setListener(null); p.stop(); } } catch (Throwable ignored) {}
            try { if (p != null) p.detachViews(); } catch (Throwable ignored) {}
            try { if (p != null) p.release(); } catch (Throwable ignored) {}
        } else {
            // na thread da tela só o que é imediato (largar o ouvinte e as vistas); o stop() (que pode esperar numa ligação pendurada) e os release()
            // vão para a fila única do libVLC, por ordem, e o player seguinte espera por eles antes de criar o seu LibVLC
            try { if (p != null) p.setListener(null); } catch (Throwable ignored) {}
            try { if (p != null && !viewsDetached) p.detachViews(); } catch (Throwable ignored) {}
            if (p != null) VlcReaper.run(() -> {
                long r0 = SystemClock.elapsedRealtime();
                try { p.stop(); } catch (Throwable ignored) {}
                try { p.release(); } catch (Throwable ignored) {}
                android.util.Log.i("GFPERF", "fechar: " + p.name() + " solto na fila em " + (SystemClock.elapsedRealtime() - r0) + " ms (fora da thread da tela)");
            });
        }
        android.util.Log.i("GFPERF", "fechar: onDestroy bloqueou a thread da tela " + (SystemClock.elapsedRealtime() - t0) + " ms (" + (closeSync ? "antigo, tudo na tela" : "novo, fila") + "); onDestroy inteiro " + (SystemClock.elapsedRealtime() - tAll) + " ms");
        if (last) CrashReporter.offline = false;   // no fim: o que se relata ao fechar um filme transferido ainda não sai
        super.onDestroy();
        if (inPip && isFinishing()) MainActivity.playerGone();
    }
}
