package io.github.gabrielxyz404.gabiflix.tv;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;


import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Trailer em ecrã inteiro DENTRO da app: um WebView com a YouTube IFrame Player API (sem controlos do YouTube, sem legendas, autoplay).
 * Comandos: OK / Play-Pause = pausa e retoma; esquerda e direita = menos / mais 10 s; Voltar fecha. Uma barra própria (título e progresso) aparece
 * ao carregar numa tecla e desaparece 3 s depois. Se o player der erro (100, 101, 150, 152, 153...) ou não começar em ~8 s, tenta abrir a app do YouTube
 * por Intent (vnd.youtube:ID; no Fire TV o pacote com.amazon.firetv.youtube) e, se não houver, mostra "Trailer indisponível" e fecha. Nunca deve fechar a app com erro.
 * O WebView nasce depois do primeiro quadro (ecrã de carregamento escuro) e é libertado em onDestroy. Marcadores no logcat: etiqueta GFTRAILER.
 */
public class TvTrailerActivity extends Activity {

    static final String TAG = "GFTRAILER";
    /** endereço base da página: tem de ser um https válido e NÃO o do próprio YouTube (sem isso o YouTube responde com os erros 152/153 de "configuração do player"); por omissão o site da app */
    private static final String BASE = "https://" + io.github.gabrielxyz404.gabiflix.Site.HOST + "/";
    private static final Pattern YT_ID = Pattern.compile("^[A-Za-z0-9_-]{6,20}$");
    private static final long START_TIMEOUT_MS = 8000, START_TIMEOUT_BUFFERING_MS = 15000, BAR_MS = 3000, SEEK_MS = 10000;
    private static final int RED = TvTopBar.RED;

    private final Handler h = new Handler(Looper.getMainLooper());
    private WebView web;
    private FrameLayout root;
    private View loading, bar, fill;
    private TextView titleTv, timeTv, stateTv, msg;
    private String yt, title;
    private boolean started, finishing, gaveUp, paused, ready, extended;
    private int state = -2;
    private double cur, dur;
    private long lastLog;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED);
            getWindow().getDecorView().setBackgroundColor(Color.BLACK);
            yt = getIntent().getStringExtra("yt");
            title = getIntent().getStringExtra("title");
            if (title == null) title = "";
            if (yt == null || !YT_ID.matcher(yt).matches()) { Log.i(TAG, "id invalido"); finish(); return; }

            root = new FrameLayout(this);
            root.setBackgroundColor(Color.BLACK);
            buildOverlay();
            setContentView(root);
            hideSystemBars();
            Log.i(TAG, "aberto id=" + yt);
            // o ecrã de carregamento desenha primeiro; só depois se cria o WebView (a parte pesada), sem prender a abertura
            root.post(() -> h.post(this::startWeb));
        } catch (Throwable t) {
            Log.w(TAG, "onCreate: " + t);
            giveUp("onCreate");
        }
    }

    private void hideSystemBars() {
        try {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        } catch (Throwable ignored) {}
    }

    // ---------- interface ----------

    private void buildOverlay() {
        // carregamento: preto, com o nome do título e uma mensagem discreta (nunca branco)
        FrameLayout ld = new FrameLayout(this);
        ld.setBackgroundColor(Color.BLACK);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView t1 = Ui.text(this, title, 26, false, Ui.TEXT);
        TvHomeActivity.outfit(t1, 600);
        t1.setGravity(Gravity.CENTER);
        t1.setMaxLines(2);
        c.addView(t1, new LinearLayout.LayoutParams(Ui.dp(this, 700), ViewGroup.LayoutParams.WRAP_CONTENT));
        c.addView(Ui.space(this, 1, 10));
        msg = Ui.text(this, Tr.t("A carregar o trailer…"), 16, false, Ui.MUTED);
        msg.setGravity(Gravity.CENTER);
        c.addView(msg);
        ld.addView(c, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        loading = ld;
        root.addView(ld, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // barra de baixo: sombra, título, estado e tempo, linha do progresso
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xE6000000, 0x00000000}));
        wrap.setPadding(Ui.dp(this, 56), Ui.dp(this, 60), Ui.dp(this, 56), Ui.dp(this, 34));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        stateTv = Ui.text(this, "▶", 22, true, Ui.TEXT);
        stateTv.setPadding(0, 0, Ui.dp(this, 14), 0);
        row.addView(stateTv);
        titleTv = Ui.text(this, title.isEmpty() ? Tr.t("Trailer") : title + "  ·  " + Tr.t("Trailer"), 20, true, Ui.TEXT);
        TvHomeActivity.outfit(titleTv, 600);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        timeTv = Ui.text(this, "0:00 / 0:00", 16, false, Ui.MUTED);
        row.addView(timeTv);
        col.addView(row);
        col.addView(Ui.space(this, 1, 12));
        FrameLayout track = new FrameLayout(this);
        track.setBackground(Ui.round(0x40FFFFFF, Ui.dp(this, 3)));
        fill = new View(this);
        fill.setBackground(Ui.round(RED, Ui.dp(this, 3)));
        track.addView(fill, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));
        col.addView(track, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 5)));
        wrap.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        wrap.setVisibility(View.GONE);
        bar = wrap;
        root.addView(wrap, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        track.addOnLayoutChangeListener((v, l, tp, r, bt, ol, ot, or, ob) -> updateBar());
    }

    // ---------- WebView ----------

    private void startWeb() {
        if (finishing || isFinishing()) return;
        try {
            web = new WebView(this);
            web.setBackgroundColor(Color.BLACK);
            web.setFocusable(false);                       // as teclas ficam na Activity (o WebView não as come)
            web.setFocusableInTouchMode(false);
            // fica por baixo do ecrã de carregamento (opaco) até o vídeo tocar: nunca um flash branco; visível para o YouTube começar sozinho
            WebSettings s = web.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setMediaPlaybackRequiresUserGesture(false);
            s.setLoadWithOverviewMode(true);
            s.setUseWideViewPort(true);
            s.setCacheMode(WebSettings.LOAD_DEFAULT);
            s.setAllowFileAccess(false);
            s.setAllowContentAccess(false);
            s.setSupportMultipleWindows(false);
            web.addJavascriptInterface(new Bridge(), "GFT");
            web.setWebChromeClient(new WebChromeClient() {
                @Override public boolean onConsoleMessage(ConsoleMessage m) {
                    String t = m.message();
                    if (t != null && t.length() > 160) t = t.substring(0, 160);
                    Log.i(TAG, "console: " + t);
                    return true;
                }
            });
            web.setWebViewClient(new WebViewClient() {
                // Android 5: só existem as formas antigas destes dois avisos (as de baixo são do Android 6 e 7 em diante)
                @SuppressWarnings("deprecation")
                @Override public void onReceivedError(WebView v, int code, String description, String failingUrl) {
                    if (android.os.Build.VERSION.SDK_INT < 23) post(() -> fail("rede " + code));
                }
                @SuppressWarnings("deprecation")
                @Override public boolean shouldOverrideUrlLoading(WebView v, String url) { return false; }
                @android.annotation.TargetApi(23)
                @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                    if (r != null && r.isForMainFrame()) post(() -> fail("rede " + (e != null ? e.getErrorCode() : "?")));
                }
                @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return r != null && r.isForMainFrame(); }   // a página do player nunca navega para fora
                @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                    post(() -> fail("render-gone"));
                    return true;                                                                                       // o processo do WebView caiu: não derruba a app
                }
            });
            root.addView(web, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            String base = TvTestHooks.trailer(this, "gfTrailerBase"), host = TvTestHooks.trailer(this, "gfTrailerHost"), api = TvTestHooks.trailer(this, "gfTrailerApi");
            if (base.isEmpty()) base = BASE;
            Log.i(TAG, "base=" + base + " host=" + (host.isEmpty() ? "(youtube.com)" : host) + (api.isEmpty() ? "" : " api=" + api));
            web.loadDataWithBaseURL(base, page(yt, base, host, api.isEmpty() ? "https://www.youtube.com/iframe_api" : api), "text/html", "utf-8", null);
            h.postDelayed(timeout, START_TIMEOUT_MS);
            Log.i(TAG, "webview criado, a carregar o player");
        } catch (Throwable t) {
            Log.w(TAG, "startWeb: " + t);
            fail("webview " + t.getClass().getSimpleName());
        }
    }

    private void post(Runnable r) { h.post(r); }

    private final Runnable timeout = () -> { if (!started) fail("timeout"); };

    private static String page(String id, String base, String host, String api) {
        String origin = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        return "<!doctype html><html><head><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'>"
                + "<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}iframe,#p{position:fixed;left:0;top:0;width:100%;height:100%;border:0;background:#000}</style></head>"
                + "<body><div id=p></div><script>"
                + "var P,T=0;"
                + "window.addEventListener('message',function(m){try{var s=typeof m.data==='string'?m.data:JSON.stringify(m.data);if(s&&/rror/.test(s))console.log('msg '+s.slice(0,140))}catch(x){}});"
                + "function gfErr(c){try{GFT.error(c)}catch(e){}}"
                + "function onYouTubeIframeAPIReady(){try{P=new YT.Player('p',{" + (host.isEmpty() ? "" : "host:'" + host + "',") + "width:'100%',height:'100%',videoId:'" + id + "',"
                + "playerVars:{autoplay:1,controls:0,disablekb:1,fs:0,iv_load_policy:3,cc_load_policy:0,rel:0,modestbranding:1,playsinline:1,enablejsapi:1,origin:'" + origin + "'},"
                + "events:{onReady:function(e){try{e.target.unloadModule('captions');e.target.unloadModule('cc')}catch(x){}try{e.target.setPlaybackQuality('hd1080')}catch(x){}GFT.ready();e.target.playVideo()},"
                + "onStateChange:function(e){GFT.state(e.data)},onError:function(e){gfErr(e.data)}}});"
                + "T=setInterval(function(){try{if(P&&P.getCurrentTime){GFT.time(P.getCurrentTime()||0,P.getDuration()||0)}}catch(x){}},500)}catch(x){gfErr(-2)}}"
                + "function gfSeek(d){try{var t=P.getCurrentTime()+d,m=P.getDuration();if(m>1)t=Math.min(t,m-1);P.seekTo(Math.max(0,t),true)}catch(x){}}"
                + "function gfToggle(){try{var s=P.getPlayerState();if(s==1||s==3)P.pauseVideo();else P.playVideo()}catch(x){}}"
                + "</script><script src='" + api + "' onerror='gfErr(-1)'></script></body></html>";
    }

    /** o que o JavaScript do player conta à Activity (chamado numa thread do WebView: tudo passa para a thread principal) */
    private final class Bridge {
        @JavascriptInterface public void ready() { h.post(() -> { ready = true; Log.i(TAG, "player pronto"); }); }
        @JavascriptInterface public void state(int s) { h.post(() -> onState(s)); }
        @JavascriptInterface public void error(int c) { h.post(() -> { Log.i(TAG, "erro do player codigo=" + c); fail("yt" + c); }); }
        @JavascriptInterface public void time(double c, double d) { h.post(() -> onTime(c, d)); }
    }

    private static String stateName(int s) {
        switch (s) { case -1: return "UNSTARTED"; case 0: return "ENDED"; case 1: return "PLAYING"; case 2: return "PAUSED"; case 3: return "BUFFERING"; case 5: return "CUED"; default: return "S" + s; }
    }

    private void onState(int s) {
        if (finishing) return;
        state = s;
        Log.i(TAG, "state=" + stateName(s) + " t=" + String.format(Locale.US, "%.1f", cur));
        if (s == 3 && !started && !extended) { extended = true; h.removeCallbacks(timeout); h.postDelayed(timeout, START_TIMEOUT_BUFFERING_MS - START_TIMEOUT_MS); }
        if (s == 1) {
            boolean was = paused;
            paused = false;
            if (started && was) showBar();   // retomou: a barra (que ficava com o vídeo parado) desaparece em 3 s
            if (!started) {
                started = true;
                h.removeCallbacks(timeout);
                loading.animate().alpha(0f).setDuration(220).withEndAction(() -> loading.setVisibility(View.GONE)).start();
                showBar();   // a barra aparece um instante ao começar
            }
        } else if (s == 2) {
            paused = true;
        } else if (s == 0) {
            finish();        // acabou o trailer: volta à ficha
            return;
        }
        updateBar();
    }

    private void onTime(double c, double d) {
        if (finishing) return;
        cur = c; dur = d;
        long now = android.os.SystemClock.uptimeMillis();
        if (state == 1 && now - lastLog >= 2000) { lastLog = now; Log.i(TAG, "time=" + String.format(Locale.US, "%.1f", c) + " dur=" + String.format(Locale.US, "%.0f", d) + " state=PLAYING"); }
        if (bar.getVisibility() == View.VISIBLE) updateBar();
    }

    // ---------- barra ----------

    private final Runnable hideBar = () -> { if (!paused) { bar.setVisibility(View.GONE); Log.i(TAG, "barra escondida"); } };

    private void showBar() {
        bar.setVisibility(View.VISIBLE);
        Log.i(TAG, "barra visivel");
        updateBar();
        h.removeCallbacks(hideBar);
        h.postDelayed(hideBar, BAR_MS);
    }

    private static String fmt(double sec) {
        int s = (int) Math.max(0, sec);
        return s >= 3600 ? String.format(Locale.US, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60) : String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    private void updateBar() {
        if (bar == null || bar.getVisibility() != View.VISIBLE) return;
        timeTv.setText(fmt(cur) + " / " + fmt(dur));
        stateTv.setText(paused ? "❚❚" : "▶");
        View track = (View) fill.getParent();
        int w = track.getWidth();
        if (w > 0) {
            int fw = dur > 0 ? (int) Math.min(w, Math.max(0, w * (cur / dur))) : 0;
            ViewGroup.LayoutParams lp = fill.getLayoutParams();
            if (lp.width != fw) { lp.width = fw; fill.setLayoutParams(lp); }
        }
    }

    // ---------- teclas ----------

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) Log.i(TAG, "tecla " + KeyEvent.keyCodeToString(k));
        if (k == KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(e);   // Voltar: o comportamento normal (fecha)
        if (finishing || gaveUp) return true;
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        boolean handled = true;
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: case KeyEvent.KEYCODE_SPACE:
                if (down && e.getRepeatCount() == 0) { if (started) js("gfToggle()"); showBar(); }
                break;
            case KeyEvent.KEYCODE_MEDIA_PLAY: if (down && e.getRepeatCount() == 0) { if (started) js("if(P)P.playVideo()"); showBar(); } break;
            case KeyEvent.KEYCODE_MEDIA_PAUSE: if (down && e.getRepeatCount() == 0) { if (started) js("if(P)P.pauseVideo()"); showBar(); } break;
            case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_MEDIA_REWIND: if (down) seek(-1); break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: if (down) seek(1); break;
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: if (down) showBar(); break;
            default: handled = false;
        }
        return handled || super.dispatchKeyEvent(e);
    }

    private void seek(int dir) {
        if (started) {
            double t = cur + dir * SEEK_MS / 1000.0;
            if (dur > 1) t = Math.min(t, dur - 1);
            cur = Math.max(0, t);                      // a barra já mostra o destino; o próximo valor do player confirma
            Log.i(TAG, "seek " + (dir > 0 ? "+10" : "-10") + " -> " + String.format(Locale.US, "%.1f", cur));
            js("gfSeek(" + (dir * SEEK_MS / 1000) + ")");
        }
        showBar();
    }

    private void js(String code) {
        try { if (web != null) web.evaluateJavascript(code, null); } catch (Throwable ignored) {}
    }

    // ---------- falhas e reserva ----------

    private void fail(String why) {
        if (gaveUp || finishing) return;
        gaveUp = true;
        h.removeCallbacks(timeout);
        Log.i(TAG, "falhou: " + why + " -> a tentar a app do YouTube");
        if (openExternal()) { finish(); return; }
        Log.i(TAG, "fallback=nenhum (Trailer indisponivel)");
        giveUp(why);
    }

    private void giveUp(String why) {
        gaveUp = true;
        try {
            if (web != null) web.setVisibility(View.INVISIBLE);
            if (loading != null) { loading.animate().cancel(); loading.setAlpha(1f); loading.setVisibility(View.VISIBLE); }
            if (msg != null) { msg.setText(Tr.t("Trailer indisponível")); msg.setTextSize(22); msg.setTextColor(Ui.TEXT); }
            if (bar != null) bar.setVisibility(View.GONE);
        } catch (Throwable ignored) {}
        h.postDelayed(() -> { if (!finishing) finish(); }, 2200);
    }

    /** abre o vídeo na app do YouTube instalada (Fire TV, YouTube da Android TV ou do telemóvel); true se alguma aceitou */
    private boolean openExternal() {
        if ("1".equals(TvTestHooks.trailer(this, "gfTrailerNoExternal"))) return false;   // só nos testes: simula um aparelho sem a app do YouTube
        String[] pkgs = {"com.amazon.firetv.youtube", "com.google.android.youtube.tv", "com.google.android.youtube", null};
        for (String p : pkgs) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:" + yt));
                if (p != null) i.setPackage(p);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                Log.i(TAG, "fallback=app do YouTube pkg=" + p);
                return true;
            } catch (ActivityNotFoundException ignored) {
            } catch (Throwable t) { Log.w(TAG, "externo " + p + ": " + t); }
        }
        return false;
    }

    // ---------- ciclo de vida ----------

    @Override
    protected void onPause() {
        super.onPause();
        try { if (web != null) { js("if(P&&P.pauseVideo)P.pauseVideo()"); web.onPause(); } } catch (Throwable ignored) {}
    }

    @Override
    protected void onResume() {
        super.onResume();
        try { if (web != null) web.onResume(); } catch (Throwable ignored) {}
        hideSystemBars();
    }

    @Override
    public void finish() {
        finishing = true;
        super.finish();
        overridePendingTransition(io.github.gabrielxyz404.gabiflix.R.anim.gf_stay, io.github.gabrielxyz404.gabiflix.R.anim.gf_out);
    }

    @Override
    protected void onDestroy() {
        finishing = true;
        h.removeCallbacksAndMessages(null);
        try {
            if (web != null) {
                WebView w = web;
                web = null;
                w.stopLoading();
                w.removeJavascriptInterface("GFT");
                w.setWebChromeClient(null);
                w.setWebViewClient(new WebViewClient());
                w.loadUrl("about:blank");
                if (w.getParent() instanceof ViewGroup) ((ViewGroup) w.getParent()).removeView(w);
                w.destroy();
                Log.i(TAG, "webview libertado");
            }
        } catch (Throwable t) { Log.w(TAG, "onDestroy: " + t); }
        super.onDestroy();
    }
}
