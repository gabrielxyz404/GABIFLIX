package io.github.gabrielxyz404.gabiflix;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceResponse;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.webkit.ScriptHandler;
import androidx.webkit.WebMessageCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.util.ArrayList;
import java.util.Set;

/**
 * Tela principal: abre o FramePlay (site) dentro do app.
 * Os vídeos abrem no player embutido (PlayerActivity, com VLC) pela ponte window.GabiFlixNative.playSession.
 */
public class MainActivity extends Activity {
    /** horas (relógio desde o arranque) das últimas reaberturas da página depois de o processo da WebView morrer */
    private static final long[] RENDER_RESTARTS = new long[3];
    private static int renderRestartSlot = 0;
    private static boolean processoJaAbriu = false;   // true depois do primeiro MainActivity deste processo


    static final String APP_HOST = Site.HOST;

    private WebView web;
    private FrameLayout root;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (duplicateLauncher(this)) { CrashReporter.crumb("MainActivity: ícone tocado com o app já aberto: não abre outra página inicial"); finish(); return; }
        android.util.Log.i("GFUpdate", "MainActivity.onCreate recriada=" + (savedInstanceState != null));
        CrashReporter.testHook(this);
        // só nos testes: aponta o AppUpdate para a release de mentira (também na TV, onde esta tela passa logo para a TvHomeActivity no mesmo processo)
        if (BuildConfig.GF_BENCH) AppUpdate.testRelease(getIntent().getStringExtra("gfTestRelease"));
        // na TV abre o app nativo da TV (o celular não muda nada)
        if (isTv(this)) {
            startActivity(new android.content.Intent(this, io.github.gabrielxyz404.gabiflix.tv.TvHomeActivity.class));
            finish();
            return;
        }
        Window w = getWindow();
        // telemóvel (a TV já saiu acima): a página desenha por trás da barra de estado (hora/bateria), que fica transparente com ícones claros;
        // e por trás da barra de navegação / faixa de gestos (transparente), com a pílula da app a flutuar acima dela
        bordaAoEcra();
        insetTopCss = insetEstimadoCss();
        insetBottomCss = insetBaixoEstimadoCss();   // palpite até o sistema dar o valor real (primeiro layout): a página nunca começa com 0 nem com um valor muito errado
        // telemóvel (a TV já saiu acima): pede a taxa de atualização mais alta do ecrã (120 Hz); sem isto muitos aparelhos deixam a app a 60 Hz
        android.util.Log.i("GFUpdate", "taxa do ecrã: " + requestHighestRefreshRate());

        root = new FrameLayout(this);
        root.setOnApplyWindowInsetsListener((v, ins) -> { lerInsets(ins); return ins; });
        // transparentes: enquanto o site não desenha, aparece a tela de abertura da marca (preto + cubo), nunca um flash branco
        root.setBackgroundColor(Color.TRANSPARENT);
        setContentView(root);
        buildWebView();
        buildErrorView();

        // procura versão nova do app em segundo plano (no máximo de 6 em 6 horas); só aqui, nunca no player nem na TV
        if (savedInstanceState == null) AppUpdate.checkAuto(this, () -> resumed && focused);

        android.webkit.WebBackForwardList antes = savedInstanceState != null ? web.restoreState(savedInstanceState) : null;
        String onde = antes == null || antes.getCurrentItem() == null ? null : antes.getCurrentItem().getUrl();
        // recriada antes de a página chegar (ficava no ecrã de abertura) ou a partir da cópia sem internet: carrega como num arranque
        if (onde == null || onde.startsWith("about:") || onde.contains("gfoff=1")) startLoading();
    }

    /** texto da página = tamanho da letra do sistema (115 %, 130 %...), limitado a 130 %; televisão sempre a 100 %. */
    private void aplicarLetraDoSistema(WebSettings s) {
        android.content.res.Configuration cfg = getResources().getConfiguration();
        boolean tv = (cfg.uiMode & android.content.res.Configuration.UI_MODE_TYPE_MASK) == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION;
        int zoom = tv ? 100 : Math.max(100, Math.min(130, Math.round(cfg.fontScale * 100f)));
        if (s.getTextZoom() != zoom) s.setTextZoom(zoom);
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration novo) {
        super.onConfigurationChanged(novo);   // a atividade não é recriada (configChanges tem fontScale): a letra muda logo
        if (web != null) aplicarLetraDoSistema(web.getSettings());
    }

    /** cria a WebView (e a põe por baixo do ecrã de erro). Também é usada para a refazer quando a anterior morreu em segundo plano. */
    @SuppressLint("SetJavaScriptEnabled")
    private void buildWebView() {
        if (BuildConfig.GF_BENCH) WebView.setWebContentsDebuggingEnabled(true);   // só nos APK de teste (o emulador lê a página)
        web = new WebView(this);
        web.setBackgroundColor(Color.TRANSPARENT);
        root.addView(web, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        // o trailer do YouTube (iframe dentro da página) começa sozinho; o site não tem mais nenhum vídeo próprio, por isso não há mais nada afetado
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        // telemóvel: a página acompanha o «Tamanho da letra» do Android (até 130 %, o que o desenho aguenta); na TV fica a 100 %
        aplicarLetraDoSistema(s);
        // o site reconhece que está dentro do app e liga o VLC como player
        // a abertura animada («Montagem», ui/) só aparece no arranque a frio: com o processo já vivo (ícone tocado outra vez depois de sair) ou nos testes, o site recebe GfSemAbertura
        boolean arranqueFrio = !processoJaAbriu;
        processoJaAbriu = true;
        boolean teste = BuildConfig.GF_BENCH && (getIntent().getStringExtra("gfTestWeb") != null || getIntent().getStringExtra("gfTestSite") != null);
        s.setUserAgentString(s.getUserAgentString() + " GabiFlixApp/" + BuildConfigHelper.versionName(this) + (arranqueFrio && !teste ? "" : " GfSemAbertura"));
        // na TV o controle remoto mexe no site (setas, OK)
        web.setFocusable(true);
        web.setFocusableInTouchMode(true);
        web.requestFocus();
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            /** cartazes das transferências; sem rede, a cópia da UI que vai na APK (mesmo endereço, mesma origem) */
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return OfflineBridge.intercept(MainActivity.this, request.getUrl().toString(), offlineMode, testBase);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return handleUrl(request.getUrl().toString());
            }

            @Override
            @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleUrl(url);
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                if (view == web) { loadFailedNow = false; injetarInset(view); }
            }

            /** a página nova já é visível: reaplica o inset (cobre o caso de o script de início de documento não existir neste WebView) */
            @Override
            public void onPageCommitVisible(WebView view, String url) {
                if (view == web) { pageShown = true; injetarInset(view); }
            }

            /** o quadro principal não abriu (sem rede, DNS, ligação recusada, tempo esgotado): ecrã de erro nativo com "Tentar de novo" */
            /** Android 5: só existe esta forma (a de baixo é do Android 6 em diante) e só avisa do quadro principal */
            @SuppressWarnings("deprecation")
            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                if (android.os.Build.VERSION.SDK_INT >= 23 || view != web) return;
                String d = description == null ? "" : description;
                if (d.contains("ERR_ABORTED")) return;
                if (goOffline()) return;
                showLoadError("erro " + errorCode + " " + d);
            }

            @android.annotation.TargetApi(23)
            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (view != web || request == null || !request.isForMainFrame()) return;
                String d = error == null || error.getDescription() == null ? "" : error.getDescription().toString();
                if (d.contains("ERR_ABORTED")) return;   // uma abertura trocada por outra (o teste dos dois endereços): não é falha
                if (goOffline()) return;
                showLoadError("erro " + (error == null ? 0 : error.getErrorCode()) + " " + d);
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                if (view != web || request == null || !request.isForMainFrame() || response == null) return;
                if (response.getStatusCode() >= 500 && !goOffline()) showLoadError("HTTP " + response.getStatusCode());
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (view == web) { injetarInset(view); lerLingua(view); }
                if (view != web || !errorShown || loadFailedNow) return;
                if (android.os.SystemClock.elapsedRealtime() - lastErrorAt < 1500) return;   // o fim da página de erro do próprio WebView: não conta como "abriu"
                if (url == null || url.startsWith("chrome-error:") || url.startsWith("data:") || url.equals("about:blank")) return;
                hideLoadError();   // abriu mesmo
            }

            /**
             * O processo da página (WebView) morreu: o sistema fechou-o por falta de memória ou falhou. Sem isto o Android fecha o app inteiro.
             * Tira a WebView morta e abre a página de novo (no máximo 3 vezes por minuto; depois disso deixa o sistema tratar, como antes).
             */
            @Override
            public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail detail) {
                boolean crashed = android.os.Build.VERSION.SDK_INT >= 26 && detail != null && detail.didCrash();
                long now = android.os.SystemClock.elapsedRealtime();
                int recent = 0;
                for (int i = 0; i < RENDER_RESTARTS.length; i++) if (RENDER_RESTARTS[i] != 0 && now - RENDER_RESTARTS[i] < 60_000) recent++;
                CrashReporter.crumb("MainActivity: a página " + (crashed ? "falhou" : "foi fechada pelo sistema (memória)") + "; reaberturas no último minuto=" + recent);
                // com o filme (ou outra tela) à frente: nada de abrir outra página inicial POR CIMA dele. Só larga a WebView morta e marca para a refazer
                // quando esta tela voltar ao primeiro plano (onResume). Não conta para o limite de reaberturas (não há ciclo de falhas à vista).
                if (!resumed && view != null && view == web) {
                    android.util.Log.i("GFUpdate", "MainActivity: página morta em segundo plano: só larga a WebView, refaz ao voltar");
                    discardWebView();
                    rebuildOnResume = true;
                    return true;
                }
                if (recent >= RENDER_RESTARTS.length) return false;
                RENDER_RESTARTS[renderRestartSlot++ % RENDER_RESTARTS.length] = now;
                if (view != null) {
                    if (view.getParent() == root) root.removeView(view);
                    view.destroy();
                }
                if (!isFinishing()) {
                    Intent again = new Intent(MainActivity.this, MainActivity.class);
                    again.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
                    finish();
                    startActivity(again);
                }
                return true;
            }
        });

        // a ponte para o código nativo (ver installBridge)
        installBridge();
        insetScript = null;
        registarInsetNoInicio();

        web.setWebChromeClient(new WebChromeClient() {
            // ecrã inteiro do leitor do trailer (botão do YouTube): a vista do vídeo cobre a página e o ecrã roda para horizontal
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) { showFullscreenVideo(view, callback); }

            @Override
            public void onHideCustomView() { hideFullscreenVideo(); }
        });

    }

    /** só para os testes automáticos: o endereço do site da branch (http://10.0.2.2:PORTA/) */
    private String testWebUrl;

    /** abre o site: no último endereço que respondeu (guardado) e, em paralelo, confere qual dos dois está certo */
    /**
     * O site abre direto na UI própria ({@code ui/}), sem passar pela raiz: a raiz é só um desvio para {@code ui/}, e passar por ela dava um salto a mais
     * em cada abertura (medido: -279 ms no telemóvel). {@code ui/} existe nos dois casos.
     */
    static String uiUrl(String base) {
        if (base == null) return null;
        return (base.endsWith("/") ? base : base + "/") + "ui/";
    }

    private void startLoading() {
        // só para os testes automáticos: o site da branch como se fosse o endereço do app (segue o caminho de produção, com o ui/ direto)
        String testSite = BuildConfig.GF_BENCH ? getIntent().getStringExtra("gfTestSite") : null;
        if (testSite != null && testSite.startsWith("http://10.0.2.2")) { Site.useTestBase(testSite); testWebHost = true; }
        // só para os testes automáticos: carrega o site de outro endereço (a cópia da branch, servida pelo runner)
        String testWeb = BuildConfig.GF_BENCH ? getIntent().getStringExtra("gfTestWeb") : null;
        if (testWeb != null && testWeb.startsWith("http://10.0.2.2")) {
            testWebHost = true; testWebUrl = testWeb;
            testBase = BridgeOrigins.originOf(testWeb) + "/";
            if (!networkUp() && goOffline()) return;
            web.loadUrl(testWeb); armPageTimeout(); return;
        }
        // sem rede: a cópia que vai na APK, já, sem esperas
        if (!networkUp() && goOffline()) return;
        armPageTimeout();
        // o site pode estar em /FramePlay/ ou em /GABIFLIX/ (o GitHub Pages não redireciona): usa o que responder
        final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
        // abre já no último endereço que respondeu (guardado), sem esperar o teste dos dois: poupa a ida e volta à rede antes de a página
        // começar a carregar. O teste corre em paralelo e só muda de endereço se o guardado deixou de ser o certo.
        final android.content.SharedPreferences sp = getSharedPreferences("gf-site", MODE_PRIVATE);
        final String known = sp.getString("url", null);
        final boolean fast = Site.NOVO.equals(known) || Site.ANTIGO.equals(known);
        final WebView target = web;
        if (fast) web.loadUrl(uiUrl(known));
        new Thread(() -> {
            final String u = fast ? Site.probe() : Site.resolve();
            ui.post(() -> {
                if (isFinishing() || web != target || u == null || offlineMode) return;
                if (!u.equals(known)) { sp.edit().putString("url", u).apply(); web.loadUrl(uiUrl(u)); }
                else if (!fast) web.loadUrl(uiUrl(u));
            });
        }).start();
    }

    // ---------- sem rede (só telemóvel): a cópia da UI que vai na APK ----------
    /** tudo o que a página pede ao site vem da cópia da APK (nunca se misturam versões) */
    private volatile boolean offlineMode = false;
    private volatile String testBase;
    private boolean pageShown = false, probing = false;
    private final Runnable pageTimeout = () -> { if (!pageShown && !offlineMode) goOffline(); };
    private final Runnable backProbe = this::tryOnline;
    private ConnectivityManager.NetworkCallback backCb;

    private boolean networkUp() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        android.net.NetworkInfo n = cm == null ? null : cm.getActiveNetworkInfo();
        return n != null && n.isConnected();
    }

    private void armPageTimeout() {
        pageShown = false;
        uiH.removeCallbacks(pageTimeout);
        uiH.postDelayed(pageTimeout, 12_000L);
    }

    private String offlineUrl() {
        String known = testWebUrl != null ? testWebUrl : uiUrl(getSharedPreferences("gf-site", MODE_PRIVATE).getString("url", Site.NOVO));
        if (known.indexOf('#') >= 0) known = known.substring(0, known.indexOf('#'));
        return known + (known.indexOf('?') >= 0 ? "&" : "?") + "gfoff=1";
    }

    /** passa a servir a cópia da APK; false se não há cópia (fica o ecrã de erro de sempre) */
    private boolean goOffline() {
        if (offlineMode) return true;
        if (web == null || !OfflineBridge.hasBundle(this)) return false;
        offlineMode = true;
        uiH.removeCallbacks(pageTimeout);
        android.util.Log.i("GFUpdate", "MainActivity: sem rede: abre a cópia da app");
        hideLoadError();
        final WebView target = web;
        // depois do aviso de erro da WebView acabar (um loadUrl dentro dele pode perder-se)
        uiH.post(() -> { if (web == target) web.loadUrl(offlineUrl()); });
        watchReturn(true);
        return true;
    }

    private void watchReturn(boolean on) {
        uiH.removeCallbacks(backProbe);
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (on) {
                uiH.postDelayed(backProbe, 20_000L);
                if (backCb != null) return;
                backCb = new ConnectivityManager.NetworkCallback() {
                    @Override public void onAvailable(Network network) { uiH.removeCallbacks(backProbe); uiH.postDelayed(backProbe, 1200); }
                };
                cm.registerNetworkCallback(new android.net.NetworkRequest.Builder().addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), backCb);
            } else if (backCb != null) {
                cm.unregisterNetworkCallback(backCb);
                backCb = null;
            }
        } catch (Throwable t) {
            backCb = null;
        }
    }

    /** a rede voltou: quando o site responder, volta ao normal (só com a app à frente) */
    private void tryOnline() {
        if (!offlineMode || probing || isFinishing()) return;
        if (!resumed || !networkUp()) { uiH.postDelayed(backProbe, 10_000L); return; }
        probing = true;
        final String test = testWebUrl;
        new Thread(() -> {
            String ok = null;
            if (test != null) {
                try {
                    java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(test).openConnection();
                    c.setConnectTimeout(3000); c.setReadTimeout(3000);
                    if (c.getResponseCode() == 200) ok = test;
                    c.disconnect();
                } catch (Exception ignored) {}
            } else {
                String u = Site.probe();
                if (u != null) ok = uiUrl(u);
            }
            final String url = ok;
            uiH.post(() -> {
                probing = false;
                if (!offlineMode || web == null || isFinishing()) return;
                if (url == null || !resumed) { uiH.removeCallbacks(backProbe); uiH.postDelayed(backProbe, 15_000L); return; }
                offlineMode = false;
                watchReturn(false);
                android.util.Log.i("GFUpdate", "MainActivity: a rede voltou");
                // o mesmo sítio da página (#/...), agora do site
                String at = web.getUrl();
                int h = at == null ? -1 : at.indexOf('#');
                web.loadUrl(h < 0 ? url : url.split("#")[0] + at.substring(h));   // nunca dois «#»
                armPageTimeout();
            });
        }, "gf-volta").start();
    }

    // ---------- transferências ----------
    private boolean dlPushQueued = false;
    private final Runnable dlPush = () -> {
        dlPushQueued = false;
        if (!BuildConfig.TRANSFERENCIAS || web == null || !MainActivity.this.resumed) return;   // «this.»: o campo é declarado mais abaixo
        web.evaluateJavascript("window.gfDownloads&&window.gfDownloads(" + OfflineBridge.state(this) + ")", null);
    };
    private void queueDownloadsPush() {
        uiH.post(() -> { if (!dlPushQueued) { dlPushQueued = true; uiH.postDelayed(dlPush, 250); } });
    }

    // ---------- ecrã de erro (o site não abre) ----------
    private FrameLayout errorView;
    private Button errorButton;
    private boolean errorShown = false, loadFailedNow = false, retrying = false;
    private int autoTries = 0;
    private ConnectivityManager.NetworkCallback netCb;
    private final android.os.Handler uiH = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable autoRetry = () -> retryLoad("temporizador");

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private void buildErrorView() {
        errorView = new FrameLayout(this);
        errorView.setBackgroundColor(0xFF0B0B0D);
        errorView.setVisibility(View.GONE);
        errorView.setClickable(true);   // não deixa toques passarem para a WebView por baixo
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        col.setPadding(dp(32), dp(32), dp(32), dp(32));
        TextView title = new TextView(this);
        title.setText(Textos.t("Sem ligação ao FramePlay"));
        title.setTextColor(Color.WHITE);
        title.setTextSize(22);
        title.setGravity(android.view.Gravity.CENTER);
        title.setTypeface(PlayerUi.font(this, 700));
        TextView sub = new TextView(this);
        sub.setText(Textos.t("Não foi possível abrir o site. Verifique a ligação à internet: tentamos outra vez sozinhos assim que ela voltar."));
        sub.setTextColor(0xB3FFFFFF);
        sub.setTextSize(15);
        sub.setGravity(android.view.Gravity.CENTER);
        sub.setLineSpacing(0, 1.15f);
        sub.setTypeface(PlayerUi.font(this, 400));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = dp(10);
        errorButton = new Button(this);
        errorButton.setText(Textos.t("Tentar de novo"));
        errorButton.setAllCaps(false);
        errorButton.setTextColor(Color.WHITE);
        errorButton.setTextSize(16);
        errorButton.setTypeface(PlayerUi.font(this, 600));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(PlayerUi.RED);
        bg.setCornerRadius(dp(26));
        errorButton.setBackground(bg);
        errorButton.setStateListAnimator(null);
        errorButton.setPadding(dp(32), 0, dp(32), 0);
        errorButton.setOnClickListener(v -> retryLoad("botão"));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(52));
        bp.topMargin = dp(28);
        col.addView(title);
        col.addView(sub, sp);
        col.addView(errorButton, bp);
        errorView.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.CENTER));
        root.addView(errorView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private long lastErrorAt = 0;

    private void showLoadError(String why) {
        loadFailedNow = true;
        lastErrorAt = android.os.SystemClock.elapsedRealtime();
        retrying = false;
        android.util.Log.i("GFUpdate", "MainActivity: o site não abriu (" + why + "): ecrã de erro");
        if (errorView == null) return;
        errorView.setVisibility(View.VISIBLE);
        errorView.bringToFront();
        errorShown = true;
        if (errorButton != null) { errorButton.setText(Textos.t("Tentar de novo")); errorButton.setEnabled(true); }
        watchNetwork(true);
        // se a rede já está de pé mas o site ainda não responde, volta a tentar com espera crescente (8, 16, 30, 30… s); nunca em ciclo apertado
        uiH.removeCallbacks(autoRetry);
        uiH.postDelayed(autoRetry, Math.min(30_000L, 8_000L << Math.min(autoTries, 2)));
    }

    private void hideLoadError() {
        errorShown = false;
        retrying = false;
        autoTries = 0;
        uiH.removeCallbacks(autoRetry);
        watchNetwork(false);
        if (errorView != null) errorView.setVisibility(View.GONE);
        android.util.Log.i("GFUpdate", "MainActivity: o site abriu: ecrã de erro fora");
    }

    /** tenta abrir outra vez (botão, rede de volta ou temporizador); o ecrã de erro fica à vista até a página abrir de facto */
    private void retryLoad(String why) {
        if (web == null || !errorShown || retrying || isFinishing()) return;
        if (!resumed && "temporizador".equals(why)) { uiH.postDelayed(autoRetry, 8_000L); return; }   // em segundo plano espera; ao voltar tenta
        retrying = true;
        autoTries++;
        android.util.Log.i("GFUpdate", "MainActivity: tenta abrir o site outra vez (" + why + ", tentativa " + autoTries + ")");
        if (errorButton != null) { errorButton.setText(Textos.t("A tentar…")); errorButton.setEnabled(false); }
        uiH.removeCallbacks(autoRetry);
        final WebView target = web;
        if (testWebHost && testWebUrl != null) { loadFailedNow = false; web.loadUrl(testWebUrl); scheduleGiveUp(); return; }
        new Thread(() -> {
            final String u = Site.resolve();
            uiH.post(() -> {
                if (isFinishing() || web != target) return;
                loadFailedNow = false;
                web.loadUrl(uiUrl(u));
                scheduleGiveUp();
            });
        }, "gf-retry").start();
    }

    /** se nem sucesso nem erro chegarem (ligação pendurada), volta a mostrar o botão e tenta de novo mais tarde */
    private void scheduleGiveUp() {
        uiH.postDelayed(() -> {
            if (!errorShown || !retrying || loadFailedNow) return;
            if (web != null && web.getProgress() >= 100) return;
            retrying = false;
            if (errorButton != null) { errorButton.setText(Textos.t("Tentar de novo")); errorButton.setEnabled(true); }
            uiH.postDelayed(autoRetry, 8_000L);
        }, 25_000L);
    }

    /** enquanto o ecrã de erro está à vista, tenta sozinho quando a rede volta */
    private void watchNetwork(boolean on) {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null) return;
            if (on && netCb == null) {
                final long armedAt = android.os.SystemClock.elapsedRealtime();
                netCb = new ConnectivityManager.NetworkCallback() {
                    @Override public void onAvailable(Network network) {
                        // ao registar, o sistema chama logo onAvailable se já há rede (não é "a rede voltou"): essa chamada inicial não conta
                        if (android.os.SystemClock.elapsedRealtime() - armedAt < 400) return;
                        // dá um instante à rede para assentar (DNS) e tenta
                        uiH.postDelayed(() -> retryLoad("rede de volta"), 700);
                    }
                };
                if (android.os.Build.VERSION.SDK_INT >= 24) cm.registerDefaultNetworkCallback(netCb);
                else cm.registerNetworkCallback(new android.net.NetworkRequest.Builder().addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), netCb);
            } else if (!on && netCb != null) {
                try { cm.unregisterNetworkCallback(netCb); } catch (Throwable ignored) {}
                netCb = null;
            }
        } catch (Throwable t) { android.util.Log.i("GFUpdate", "MainActivity: não vigiou a rede: " + t); netCb = null; }
    }

    // ---------- WebView morta em segundo plano ----------
    private boolean rebuildOnResume = false;

    private void discardWebView() {
        hideFullscreenVideo();
        WebView w = web;
        web = null;
        if (w == null) return;
        try { if (w.getParent() == root) root.removeView(w); } catch (Throwable ignored) {}
        try { w.destroy(); } catch (Throwable ignored) {}
    }

    // ---------- «ecrã todo» (telemóvel): a página desenha por trás da barra de estado ----------
    /** distância do topo (CSS px) ocupada pela barra de estado / recorte do ecrã; -1 = ainda não se sabe */
    private float insetTopCss = -1f;
    /** distância de baixo (CSS px) ocupada pela barra de navegação / faixa de gestos (sem o teclado); -1 = ainda não se sabe */
    private float insetBottomCss = -1f;
    private ScriptHandler insetScript;

    /** barras de estado e de navegação transparentes, ícones claros (fundo escuro) e a janela a desenhar por baixo delas */
    @SuppressWarnings("deprecation")
    private void bordaAoEcra() {
        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            // sem isto o sistema põe um véu translúcido atrás dos botões da barra de 3 botões
            try { w.setNavigationBarContrastEnforced(false); w.setStatusBarContrastEnforced(false); } catch (Throwable ignored) {}
        }
        // LAYOUT_FULLSCREEN + LAYOUT_HIDE_NAVIGATION (a barra continua visível): a janela ocupa o ecrã todo e desenha por trás das duas barras; sem LIGHT_*_BAR = ícones claros
        w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        if (root != null) root.requestApplyInsets();
    }

    /** palpite inicial: a altura da barra de estado dada pelo sistema, em CSS px (o valor real chega com os insets) */
    private float insetEstimadoCss() {
        try {
            int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (id > 0) return arredondar(getResources().getDimensionPixelSize(id) / getResources().getDisplayMetrics().density);
        } catch (Throwable ignored) {}
        return 24f;
    }

    /** palpite inicial da faixa de baixo: a altura da barra de navegação dada pelo sistema (0 se não houver) */
    private float insetBaixoEstimadoCss() {
        try {
            int id = getResources().getIdentifier("navigation_bar_height", "dimen", "android");
            if (id > 0) return arredondar(getResources().getDimensionPixelSize(id) / getResources().getDisplayMetrics().density);
        } catch (Throwable ignored) {}
        return 0f;
    }

    private static float arredondar(float v) { return Math.round(v * 100f) / 100f; }

    /** o valor real: barra de estado ou recorte do ecrã (o maior), em px físicos -> CSS px pela densidade; reaplica quando muda (rotação, recorte, barra escondida) */
    @SuppressWarnings("deprecation")
    private void lerInsets(android.view.WindowInsets ins) {
        try {
            int top = ins.getSystemWindowInsetTop();
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                android.view.DisplayCutout dc = ins.getDisplayCutout();
                if (dc != null) top = Math.max(top, dc.getSafeInsetTop());
            }
            // baixo: a barra de navegação (estável, sem teclado). Com o teclado aberto o inset do sistema cresce: a janela já não encolhe sozinha
            // (desenha por trás das barras), por isso a raiz ganha esse espaço como margem e a faixa da página fica a 0 (o teclado já cobre a faixa de gestos)
            int estavel = Math.max(0, ins.getStableInsetBottom());
            int sistema = Math.max(0, ins.getSystemWindowInsetBottom());
            int teclado = sistema > estavel ? sistema : 0;
            if (root != null && root.getPaddingBottom() != teclado) root.setPadding(0, 0, 0, teclado);
            float dens = getResources().getDisplayMetrics().density;
            float css = arredondar(top / dens);
            float baixo = teclado > 0 ? 0f : arredondar(estavel / dens);
            if (css == insetTopCss && baixo == insetBottomCss) return;
            insetTopCss = css;
            insetBottomCss = baixo;
            registarInsetNoInicio();
            if (web != null) injetarInset(web);
        } catch (Throwable t) {
            CrashReporter.crumb("MainActivity: inset do topo falhou: " + t);
        }
    }

    /** JS que põe o inset na variável da página; se o elemento raiz ainda não existe (início do documento), espera por ele sem custo */
    private String insetJs() {
        String px = (insetTopCss < 0 ? 0f : insetTopCss) + "px";
        String pb = (insetBottomCss < 0 ? 0f : insetBottomCss) + "px";
        return "(function(){var v='" + px + "',b='" + pb + "';function a(){var d=document.documentElement;if(!d)return false;d.style.setProperty('--gf-inset-top',v);d.style.setProperty('--gf-inset-bottom',b);return true}"
                + "if(!a()){var o=new MutationObserver(function(){if(a())o.disconnect()});o.observe(document,{childList:true})}})();";
    }

    /** os avisos nativos (sem ligação, atualizações) na língua da app: pergunta-a à página e guarda-a para o próximo arranque */
    private void lerLingua(WebView v) {
        try { v.evaluateJavascript("(function(){try{return FP.lang()}catch(e){return ''}})()", r -> guardarLingua(r == null ? "" : r.replace("\"", ""))); } catch (Throwable ignored) {}
    }

    private void guardarLingua(String l) {
        if (!l.matches("pt|en|es|fr|de") || BuildConfig.GF_BENCH) return;   // os testes ficam em português, a não ser que peçam outra
        Textos.lingua(this, l);
        getSharedPreferences("gf-site", MODE_PRIVATE).edit().putString("lingua", l).apply();
    }

    private void injetarInset(WebView v) {
        if (v == null || insetTopCss < 0) return;
        try { v.evaluateJavascript(insetJs(), null); } catch (Throwable ignored) {}
    }

    /** o mesmo JS no início de cada documento (antes de qualquer desenho), só na origem do site: a página nova abre já com o valor certo, sem salto */
    private void registarInsetNoInicio() {
        if (web == null || insetTopCss < 0) return;
        try {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return;
            if (insetScript != null) insetScript.remove();
            insetScript = WebViewCompat.addDocumentStartJavaScript(web, insetJs(), BridgeOrigins.allowed(BuildConfig.GF_BENCH ? getIntent().getStringExtra("gfTestWeb") : null));
        } catch (Throwable t) {
            insetScript = null;
        }
    }

    /**
     * Instala a ponte window.GabiFlixNative só para a página de topo da origem do próprio site (BridgeOrigins).
     * Com addJavascriptInterface a ponte iria para TODOS os quadros (iframes de outras origens também); por isso usa
     * WebMessageListener com regras de origem + um script injetado no início do documento, na mesma origem, que recria o
     * window.FramePlayNative (e o nome antigo GabiFlixNative, o mesmo objeto) com os mesmos métodos (o site não muda). Cada mensagem ainda é conferida (origem e quadro de topo).
     * Se o WebView do aparelho é velho demais para isso, cai na ponte antiga (comportamento anterior) em vez de quebrar o player.
     */
    private void installBridge() {
        final NativeBridge bridge = new NativeBridge();
        final Set<String> origins = BridgeOrigins.allowed(BuildConfig.GF_BENCH ? getIntent().getStringExtra("gfTestWeb") : null);
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
                || !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            CrashReporter.crumb("MainActivity: WebView sem WebMessageListener; ponte antiga");
            web.addJavascriptInterface(bridge, "GabiFlixNative");   // nome antigo (sites/apps de transição)
            web.addJavascriptInterface(bridge, "FramePlayNative");
            return;
        }
        WebViewCompat.addWebMessageListener(web, "GabiFlixBridge", origins, (view, message, sourceOrigin, isMainFrame, reply) -> {
            if (!BridgeOrigins.accepts(origins, sourceOrigin == null ? null : sourceOrigin.toString(), isMainFrame)) return;
            String data = message.getType() == WebMessageCompat.TYPE_STRING ? message.getData() : null;
            if (data != null) bridge.dispatch(data);
        });
        WebViewCompat.addDocumentStartJavaScript(web, BRIDGE_SHIM, origins);
    }

    /** recria window.FramePlayNative e window.GabiFlixNative (o mesmo objeto) por cima do objeto GabiFlixBridge (que só existe na origem permitida) */
    private static final String BRIDGE_SHIM = "(function(){"
            + "function s(v){return v==null?null:String(v)}"
            + "function send(m,a){var B=window.GabiFlixBridge;if(!B)return;try{B.postMessage(JSON.stringify({m:m,a:a.map(s)}))}catch(e){}}"
            + "window.FramePlayNative=window.GabiFlixNative={"
            + "playSession:function(a,b,c,d,e){send('playSession',[a,b,c,d,e])},"
            + "playSessionX:function(a,b,c,d,e,f){send('playSessionX',[a,b,c,d,e,f])},"
            + "checkUpdate:function(){send('checkUpdate',[])},"
            + "updateCheck:function(l){send('updateCheck',[l])},"
            + "updateStart:function(){send('updateStart',[])},"
            + "progressAck:function(a){send('progressAck',[a])},"
            + "warm:function(u){send('warm',[u])},"
            + "openSubtitleTest:function(a){send('openSubtitleTest',[a])},"
            + "dl:function(a){send('dl',[a])},"
            + "transferencias:function(){return " + BuildConfig.TRANSFERENCIAS + "},"
            + "version:function(){return 6}};"
            + "})();";

    /** Decide o que fazer com cada link aberto pelo site. true = o app cuidou do link. */
    private boolean handleUrl(String url) {
        if (url == null) return false;
        Uri uri = Uri.parse(url);
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();

        // 1) páginas do próprio FramePlay continuam dentro do app
        // (só nos testes automáticos, com o site servido pelo runner em 10.0.2.2, o site da branch também fica dentro do app)
        if ((scheme.equals("http") || scheme.equals("https")) && (APP_HOST.equalsIgnoreCase(uri.getHost()) || (testWebHost && "10.0.2.2".equals(uri.getHost())))) {
            return false;
        }

        // 2) qualquer outro link (YouTube, sites, outros apps) abre fora
        try {
            Intent i;
            if (scheme.equals("intent")) i = Intent.parseUri(url, Intent.URI_INTENT_SCHEME);
            else i = new Intent(Intent.ACTION_VIEW, uri);
            i.addCategory(Intent.CATEGORY_BROWSABLE);
            i.setComponent(null);   // link de página não escolhe a Activity (nem de outro app, nem nossa)
            i.setSelector(null);
            startActivity(i);
        } catch (Exception e) {
            // sem app para abrir: ignora
        }
        return true;
    }

    /**
     * O ícone do app foi tocado e já existe uma tarefa do app (com o filme aberto, por exemplo), mas o sistema criou uma tela inicial nova POR CIMA dela
     * (acontece quando a tarefa nasceu de outra intent, como o "Abrir" do instalador). Esta cópia some e a tela de baixo (o filme) volta a aparecer.
     */
    public static boolean duplicateLauncher(Activity a) {
        Intent i = a.getIntent();
        return !a.isTaskRoot() && i != null && Intent.ACTION_MAIN.equals(i.getAction())
                && (i.hasCategory(Intent.CATEGORY_LAUNCHER) || i.hasCategory("android.intent.category.LEANBACK_LAUNCHER")) && !sobreOutraApp(a);
    }

    /**
     * Por baixo desta tela só está outra app: é o «Abrir» do instalador depois de atualizar. A atualização fechou as nossas telas e na tarefa ficou só o instalador; se esta também
     * se fechasse, não sobrava nada e a pessoa ia parar ao ecrã inicial do aparelho.
     */
    @SuppressWarnings("deprecation")
    private static boolean sobreOutraApp(Activity a) {
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) a.getSystemService(ACTIVITY_SERVICE);
            for (android.app.ActivityManager.RunningTaskInfo t : am.getRunningTasks(20))   // desde o Android 5 só devolve as tarefas da própria app (e o ecrã inicial)
                if (t.id == a.getTaskId()) return t.baseActivity != null && !a.getPackageName().equals(t.baseActivity.getPackageName());
        } catch (Exception e) { /* sem resposta do sistema: fica como estava */ }
        return false;
    }

    /**
     * Telemóvel: pede ao sistema o modo do ecrã com a taxa de atualização mais alta (120 Hz, 90 Hz...) à mesma resolução. Muitos telemóveis (Xiaomi, OnePlus, alguns Samsung)
     * deixam as apps a 60 Hz quando a app não pede nada. Só mexe na janela desta atividade (o leitor, PlayerActivity, tem a sua e a sua cadência; a TV nunca chega aqui).
     * À prova de falhas (qualquer erro = não faz nada) e barata: uma leitura da lista de modos, sem escutas nem temporizadores. Devolve o texto para o registo.
     */
    @SuppressWarnings("deprecation")
    private String requestHighestRefreshRate() {
        try {
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.M) return "Android < 6: sem modos de ecrã";
            android.view.Display d = getWindowManager().getDefaultDisplay();
            android.view.Display.Mode cur = d.getMode();
            android.view.Display.Mode[] sup = d.getSupportedModes();
            if (cur == null || sup == null || sup.length < 2) return "sem modos";
            int[] ids = new int[sup.length], ws = new int[sup.length], hs = new int[sup.length];
            float[] hz = new float[sup.length];
            for (int i = 0; i < sup.length; i++) { ids[i] = sup[i].getModeId(); ws[i] = sup[i].getPhysicalWidth(); hs[i] = sup[i].getPhysicalHeight(); hz[i] = sup[i].getRefreshRate(); }
            int id = pickHighestModeId(cur.getPhysicalWidth(), cur.getPhysicalHeight(), cur.getRefreshRate(), ids, ws, hs, hz);
            if (id < 0) return "já no máximo (" + cur.getRefreshRate() + " Hz)";
            android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.preferredDisplayModeId = id;
            getWindow().setAttributes(lp);
            return "pedido o modo " + id + " (eram " + cur.getRefreshRate() + " Hz)";
        } catch (Throwable t) {
            return "falhou: " + t;
        }
    }

    /**
     * O id do modo com a taxa mais alta à MESMA resolução do atual (trocar a resolução mudaria o tamanho da interface); no empate de taxa o menor id.
     * -1 quando não há nenhum com pelo menos 1 Hz a mais do que o atual. Lógica pura (testada na JVM, MainActivityRefreshTest).
     */
    static int pickHighestModeId(int curW, int curH, float curHz, int[] ids, int[] ws, int[] hs, float[] hz) {
        int best = -1;
        float bestHz = 0f;
        for (int i = 0; i < ids.length; i++) {
            if (ws[i] != curW || hs[i] != curH || hz[i] <= 0f) continue;
            if (best < 0 || hz[i] > bestHz + 0.01f || (Math.abs(hz[i] - bestHz) <= 0.01f && ids[i] < best)) { best = ids[i]; bestHz = hz[i]; }
        }
        return best >= 0 && bestHz >= curHz + 1f ? best : -1;
    }

    /** TV: Fire TV, Android TV ou qualquer aparelho em modo televisão */
    static boolean isTv(android.content.Context c) {
        android.app.UiModeManager ui = (android.app.UiModeManager) c.getSystemService(UI_MODE_SERVICE);
        if (ui != null && ui.getCurrentModeType() == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION) return true;
        android.content.pm.PackageManager pm = c.getPackageManager();
        if (pm.hasSystemFeature("amazon.hardware.fire_tv") || pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)) return true;
        // boxes Android genéricas (sem a funcionalidade leanback nem o modo televisão): o aparelho diz que é televisão, ou não tem ecrã de toque nem telefone
        // (nenhum telemóvel ou tablet é assim) e o seu ecrã é largo. O controle vai a escolher a interface da TV em vez do site de telemóvel, que só se usa a tocar.
        if (pm.hasSystemFeature("android.hardware.type.television")) return true;
        return !pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_TOUCHSCREEN) && !pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_TELEPHONY)
                && !pm.hasSystemFeature("android.hardware.type.watch") && !pm.hasSystemFeature("android.hardware.type.automotive")
                && c.getResources().getConfiguration().smallestScreenWidthDp >= 480;
    }

    // ---------- ecrã inteiro do vídeo (trailer) ----------
    private View customView;
    private WebChromeClient.CustomViewCallback customCallback;
    private int orientationBefore = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;

    private void showFullscreenVideo(View view, WebChromeClient.CustomViewCallback cb) {
        if (customView != null) { try { cb.onCustomViewHidden(); } catch (Throwable ignored) {} return; }
        customView = view;
        customCallback = cb;
        view.setBackgroundColor(Color.BLACK);
        root.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (web != null) web.setVisibility(View.INVISIBLE);
        orientationBefore = getRequestedOrientation();
        setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);   // horizontal (qualquer dos dois lados)
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private void hideFullscreenVideo() {
        if (customView == null) return;
        View v = customView;
        WebChromeClient.CustomViewCallback cb = customCallback;
        customView = null;
        customCallback = null;
        try { if (v.getParent() == root) root.removeView(v); } catch (Throwable ignored) {}
        if (web != null) web.setVisibility(View.VISIBLE);
        setRequestedOrientation(orientationBefore);   // volta ao que era (sem fixar o ecrã)
        bordaAoEcra();   // volta a desenhar por trás das barras de estado e de navegação
        try { if (cb != null) cb.onCustomViewHidden(); } catch (Throwable ignored) {}
    }

    @Override
    public void onBackPressed() {
        // Voltar no ecrã inteiro do trailer: sai do ecrã inteiro e, logo a seguir, o site fecha o trailer (gfBack) e volta à ficha
        if (customView != null) hideFullscreenVideo();
        if (web == null || errorShown) { finish(); return; }
        // o site decide: fecha a janela aberta, volta de página, ou responde false na tela inicial (o app fecha)
        web.evaluateJavascript("(function(){try{return window.gfBack?String(window.gfBack()):'none'}catch(e){return 'none'}})()", result -> {
            String r = result == null ? "" : result.replace("\"", "");
            if (r.equals("true")) return;
            if (r.equals("false")) { finish(); return; }
            if (web != null && web.canGoBack()) web.goBack(); else finish();
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (web != null) web.saveState(outState);
    }

    private boolean resumed;
    private boolean focused;

    /** o diálogo de atualização só aparece com a janela já à frente e com foco (na abertura a frio, mais cedo ele ficava invisível) */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        focused = hasFocus;
        if (hasFocus && resumed) AppUpdate.showPendingOffer(this);
    }
    private boolean testWebHost;

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        front = new java.lang.ref.WeakReference<>(this);
        // a página morreu enquanto o filme estava à frente (ver onRenderProcessGone): refaz a WebView agora que o ecrã voltou
        if (rebuildOnResume && web == null && root != null) {
            rebuildOnResume = false;
            android.util.Log.i("GFUpdate", "MainActivity: refaz a página que morreu em segundo plano");
            buildWebView();
            startLoading();
        }
        if (web != null) web.onResume();
        afterPlayer();
        OfflineService.listener = this::queueDownloadsPush;
        if (web != null) {   // só telemóvel (a TV nunca tem página): continua o que ficou por transferir
            OfflineService.kick(this);
            queueDownloadsPush();
        }
        if (offlineMode) tryOnline();
        // havia um erro à vista e a rede pode ter voltado enquanto estava fora
        if (errorShown) retryLoad("voltou ao primeiro plano");
        // atualização do app: continua depois da permissão de instalar; mostra a versão nova achada enquanto o filme tocava
        AppUpdate.resumeWaiting(this);
    }

    /** o leitor já não está à frente: solta as transferências (se o filme não ficou na janela pequena) e entrega ao site onde ele parou */
    private void afterPlayer() {
        if (!PlayerActivity.pipOpen()) { OfflineService.holdRd = false; OfflineService.playerOpen = false; }
        deliverPlayerProgress();
        pushNot4k();
    }
    private static java.lang.ref.WeakReference<MainActivity> front;
    /** a janela pequena fechou-se: com a app à frente não há onResume que trate disto */
    static void playerGone() {
        MainActivity a = front == null ? null : front.get();
        if (a == null || !a.resumed) return;
        a.afterPlayer();
        OfflineService.kick(a);
    }

    /**
     * ao voltar do player, entrega ao site onde o vídeo parou (o site guarda em Continuar a ver). Se o player passou sozinho
     * por vários episódios, entrega primeiro os que acabaram (gf-chain), em ordem, e depois o último; se não achou fonte igual no episódio
     * seguinte, o site abre a janela de fontes dele (gf-next-pick).
     */
    private void deliverPlayerProgress() {
        if (web == null) return;
        android.content.SharedPreferences sp = getSharedPreferences(PlayerActivity.LAST_PREFS, MODE_PRIVATE);
        android.content.SharedPreferences chain = getSharedPreferences(PlayerActivity.CHAIN_PREFS, MODE_PRIVATE);
        android.content.SharedPreferences pick = getSharedPreferences(PlayerActivity.PICK_PREFS, MODE_PRIVATE);
        boolean hasLast = sp.contains("time");
        org.json.JSONArray entries = new org.json.JSONArray();
        try { entries = new org.json.JSONArray(chain.getString("list", "[]")); } catch (Exception ignored) {}
        if (!hasLast && entries.length() == 0 && !pick.contains("videoId")) return;
        try {
            if (hasLast) entries.put(new org.json.JSONObject().put("time", sp.getLong("time", 0)).put("length", sp.getLong("length", 0))
                    .put("ended", sp.getBoolean("ended", false)).put("url", sp.getString("url", "")).put("videoId", sp.getString("videoId", ""))
                    .put("at", sp.getLong("at", 0)).put("credits", sp.getLong("credits", 0))
                    .put("srcAddon", sp.getString("srcAddon", "")).put("srcName", sp.getString("srcName", "")).put("srcTitle", sp.getString("srcTitle", "")));
        } catch (Exception ignored) {}
        final String pickId = pick.getString("videoId", "");
        // só apaga o que guardou DEPOIS de a página confirmar que recebeu (progressAck): se a página ainda não abriu, ou foi recarregada a meio,
        // os dados ficam e seguem na próxima vez (a entrega é idempotente). O "retrato" garante que nunca apaga dados mais novos.
        final int gen = ++deliverGen;
        deliverSnapshot = snapshot(sp, chain, pick);
        final String js = "(function(){var a=" + entries + ",p=" + org.json.JSONObject.quote(pickId) + ";"
                + "function go(n){if(window.gfNativeProgress){for(var i=0;i<a.length;i++){var e=a[i];window.gfNativeProgress(e.time,e.length,e.ended,e.url,e.videoId||'',e.at||0,e.credits||0,e.srcAddon||e.srcName?{addon:e.srcAddon,name:e.srcName,title:e.srcTitle}:null);}"
                + "try{if(window.GabiFlixNative&&window.GabiFlixNative.progressAck)window.GabiFlixNative.progressAck('" + gen + "')}catch(x){}"
                + "if(p&&window.gfOpenEpisodeSources)setTimeout(function(){window.gfOpenEpisodeSources(p);},1500);}else if(n<40){setTimeout(function(){go(n+1)},500);}}go(0);})()";
        final WebView target = web;
        web.postDelayed(() -> {
            if (web != target) return;
            web.evaluateJavascript(js, null);
        }, 400);
    }

    /**
     * O leitor registou fontes que diziam 4K e não eram (Not4kStore): a página guarda a sua cópia e passa a mostrá-las como "não é 4K" na janela de fontes.
     * Só o que mudou desde a última entrega; sem endereços (só o nome do ficheiro normalizado, o tamanho e a altura medida).
     */
    private String lastNot4kPush = "[]";
    private void pushNot4k() {
        try {
            final String json = Not4kStore.all(this);
            if (web == null || json == null || json.equals("[]") || json.equals(lastNot4kPush)) return;
            lastNot4kPush = json;
            final String js = "(function(){var a=" + json + ";function go(n){if(window.gfNot4k){window.gfNot4k(a)}else if(n<40){setTimeout(function(){go(n+1)},500)}}go(0)})()";
            final WebView target = web;
            web.postDelayed(() -> { if (web == target) web.evaluateJavascript(js, null); }, 600);
        } catch (Throwable ignored) {}
    }

    private volatile int deliverGen = 0;
    private volatile String deliverSnapshot = "";

    private String snapshot(android.content.SharedPreferences a, android.content.SharedPreferences b, android.content.SharedPreferences c) {
        return a.getAll() + "|" + b.getAll() + "|" + c.getAll();
    }

    /** a página confirmou que recebeu o progresso: agora sim apaga o que foi entregue (se entretanto não mudou) */
    private void progressAcked(String genStr) {
        try {
            if (Integer.parseInt(genStr == null ? "-1" : genStr) != deliverGen) return;
            android.content.SharedPreferences sp = getSharedPreferences(PlayerActivity.LAST_PREFS, MODE_PRIVATE);
            android.content.SharedPreferences chain = getSharedPreferences(PlayerActivity.CHAIN_PREFS, MODE_PRIVATE);
            android.content.SharedPreferences pick = getSharedPreferences(PlayerActivity.PICK_PREFS, MODE_PRIVATE);
            if (!snapshot(sp, chain, pick).equals(deliverSnapshot)) return;
            sp.edit().clear().apply();
            chain.edit().clear().apply();
            pick.edit().clear().apply();
            android.util.Log.i("GFUpdate", "MainActivity: progresso do player entregue e confirmado pela página");
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onPause() {
        resumed = false;
        if (web != null) web.onPause();
        CookieManager.getInstance().flush();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        AppUpdate.webGone();
        android.util.Log.i("GFUpdate", "MainActivity.onDestroy finishing=" + isFinishing());
        AppUpdate.screenGone();
        uiH.removeCallbacksAndMessages(null);
        watchNetwork(false);
        watchReturn(false);
        OfflineService.listener = null;
        if (web != null) {
            root.removeView(web);
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    /** as respostas do aviso de versão nova para a página aberta */
    private final AppUpdate.Web updateWeb = new AppUpdate.Web() {
        @Override
        public void send(String json) {
            if (web != null) web.evaluateJavascript("window.gfUpdate&&window.gfUpdate(" + json + ")", null);
        }

        @Override
        public void ifNoTrailer(Runnable yes, Runnable no) {
            if (web == null) { yes.run(); return; }
            web.evaluateJavascript("!!(window.FP&&FP.trailer&&FP.trailer.isOpen())", r -> ("true".equals(r) ? no : yes).run());
        }
    };

    /** Ponte chamada pelo site: abre o vídeo no player embutido. */
    /** Ponte chamada pelo site: abre o vídeo no player embutido (VLC). */
    private final class NativeBridge {
        private long lastOpen = 0;

        /** player principal: link, legendas PT, tipo/código do título e onde começar (ms) */
        @JavascriptInterface
        public void playSession(String link, String subsJson, String type, String id, String startMs) { playSessionX(link, subsJson, type, id, startMs, null); }

        /** como playSession, com os dados para o próximo episódio e a fonte de reserva: {bases:[{n,b}], srcAddon, srcName, srcTitle, srcFile, srcSize, metaBase} */
        @JavascriptInterface
        public void playSessionX(String link, String subsJson, String type, String id, String startMs, String extraJson) {
            // um ficheiro só se toca se for um vídeo transferido (dentro da pasta das transferências)
            final boolean local = OfflineBridge.markedOffline(extraJson) && OfflineBridge.isLocalVideo(MainActivity.this, link);
            if (link == null || !(local || link.startsWith("http://") || link.startsWith("https://"))) return;
            long now = System.currentTimeMillis();
            if (now - lastOpen < 3000) return; // toques repetidos
            lastOpen = now;
            final long openAt = android.os.SystemClock.elapsedRealtime();
            ArrayList<String> list = new ArrayList<>();
            try {
                org.json.JSONArray arr = new org.json.JSONArray(subsJson == null ? "[]" : subsJson);
                for (int k = 0; k < arr.length() && k < 8; k++) {
                    String u = arr.optString(k, "");
                    if (u.startsWith("http://") || u.startsWith("https://")) list.add(u);
                }
            } catch (Exception ignored) {}
            long start = 0;
            try { start = Long.parseLong(startMs == null ? "0" : startMs); } catch (Exception ignored) {}
            final long startFinal = start;
            runOnUiThread(() -> {
                Intent i = new Intent(MainActivity.this, PlayerActivity.class);
                i.putExtra(PlayerActivity.EXTRA_URL, link);
                i.putExtra(PlayerActivity.EXTRA_SUBS, list.toArray(new String[0]));
                i.putExtra(PlayerActivity.EXTRA_TYPE, type);
                i.putExtra(PlayerActivity.EXTRA_ID, id);
                i.putExtra(PlayerActivity.EXTRA_START, startFinal);
                i.putExtra("gfClickAt", openAt);   // para o relatório ARRANQUE: do toque ao filme a andar
                try {
                    org.json.JSONObject x = extraJson == null || extraJson.isEmpty() ? null : new org.json.JSONObject(extraJson);
                    if (x != null) {
                        long wait = x.optLong("clickMs", 0);   // «Continuar»: o que a página levou a procurar a fonte antes de chamar a ponte
                        if (wait > 0 && wait < 120000) i.putExtra("gfClickAt", openAt - wait);
                        i.putExtra("gfSrcHow", x.has("clickMs") ? "continuar" : "lista");
                        if (x.optJSONArray("bases") != null) i.putExtra("gfBases", x.optJSONArray("bases").toString());
                        if (x.optJSONArray("subBases") != null) i.putExtra("gfSubBases", x.optJSONArray("subBases").toString());   // addons de legendas da conta
                        if (x.optString("perfil", "").length() > 0) i.putExtra("gfPerfil", x.optString("perfil"));   // o perfil em uso no site e as línguas dele
                        guardarLingua(x.optString("uiLang", ""));
                        i.putExtra("gfConta", x.optString("conta", "")).putExtra("gfUiLang", x.optString("uiLang", "")).putExtra("gfSubLang", x.optString("subLang", "")).putExtra("gfAudioLang", x.optString("audioLang", ""));
                        if (x.has("traducao")) i.putExtra("gfTraducao", x.optBoolean("traducao", true) ? "1" : "0");   // definição "Tradução no aparelho" (ligada por omissão)
                        i.putExtra("gfSrcAddon", x.optString("srcAddon", "")).putExtra("gfSrcName", x.optString("srcName", ""))
                                .putExtra("gfSrcTitle", x.optString("srcTitle", "")).putExtra("gfSrcFile", x.optString("srcFile", ""))
                                .putExtra("gfSrcSize", x.optLong("srcSize", 0));
                        if (x.has("srcKey")) i.putExtra("gfSrcKey", x.optString("srcKey", "")).putExtra("gfSrcClaim4k", x.optInt("srcClaim4k", 0) == 1 ? "1" : "0");   // 4K de verdade: a chave e o que a fonte dizia, já calculados pelo site
                        if (x.optString("metaBase", "").startsWith("http")) i.putExtra("gfMetaBase", x.optString("metaBase"));
                        if (x.optString("title", "").length() > 0) i.putExtra(PlayerActivity.EXTRA_TITLE, x.optString("title"));
                        if (local) {
                            i.putExtra("gfOffline", 1);
                            if (x.optJSONArray("subsLocais") != null) i.putExtra("gfSubsLocais", OfflineBridge.localSubs(MainActivity.this, x.optJSONArray("subsLocais")));
                        }
                        // ver por Real-Debrid: a transferência por ele espera até voltar do leitor
                        else if ("rd".equals(x.optString("provider"))) OfflineService.holdRd = true;
                    }
                } catch (Exception ignored) {}
                // «em uso»: quem é este aparelho (a página manda-o com o vídeo); o leitor não vê isto, o App regista o início e o fim por fora
                org.json.JSONObject em = null;
                try { if (extraJson != null && !extraJson.isEmpty()) em = new org.json.JSONObject(extraJson).optJSONObject("emUso"); } catch (Exception ignored) {}
                io.github.gabrielxyz404.gabiflix.tv.EmUso.web(em);
                OfflineService.playerOpen = true;
                // com outro filme na janela pequena: essa fecha e entrega o ponto primeiro
                if (PlayerActivity.closePip()) root.postDelayed(() -> { OfflineService.playerOpen = true; startActivity(i); }, 900);
                else startActivity(i);
            });
        }

        /** botão "Atualizar" do site: procura a versão nova do app (release "android") e mostra o diálogo ou um aviso */
        @JavascriptInterface
        public void checkUpdate() {
            runOnUiThread(() -> AppUpdate.checkManual(MainActivity.this, () -> resumed && focused));
        }

        /** o aviso de versão nova desenhado pela página (ui/js/aviso.js): procurar e, se a pessoa carregar, transferir e instalar */
        @JavascriptInterface
        public void updateCheck(String lang) {
            runOnUiThread(() -> {
                // testes do emulador com uma publicação de mentira e o site verdadeiro: ficam com o diálogo nativo de sempre
                if (BuildConfig.GF_BENCH && getIntent().getStringExtra("gfTestRelease") != null && getIntent().getStringExtra("gfTestWeb") == null) return;
                AppUpdate.webCheck(MainActivity.this, lang == null ? "pt" : lang, updateWeb);
            });
        }

        @JavascriptInterface
        public void updateStart() {
            runOnUiThread(() -> AppUpdate.webStart(MainActivity.this, () -> resumed, updateWeb));
        }

        /** modo escondido das Definições (7 toques na versão): abre o teste de legendas; a chave da conta vem do site (só para pedir os addons) */
        @JavascriptInterface
        public void openSubtitleTest(String authKey) {
            runOnUiThread(() -> SubTestActivity.open(MainActivity.this, authKey));
        }

        /** a página recebeu o progresso entregue no onResume (ver deliverPlayerProgress) */
        @JavascriptInterface
        public void progressAck(String gen) { runOnUiThread(() -> progressAcked(gen)); }

        /** a página mostra «Continuar» para esta fonte: resolve já o link, para o filme abrir sem essa espera (LinkCache) */
        @JavascriptInterface
        public void warm(String link) { if (link != null && (link.startsWith("http://") || link.startsWith("https://"))) LinkCache.warm(link); }

        @JavascriptInterface
        public int version() { return 6; }

        @JavascriptInterface
        public boolean transferencias() { return BuildConfig.TRANSFERENCIAS; }

        /** transferências (ui/js/offline.js) */
        @JavascriptInterface
        public void dl(String json) { runOnUiThread(() -> OfflineBridge.command(MainActivity.this, json)); }

        /** mensagem do WebMessageListener: {"m":"método","a":[argumentos]}; só os métodos da ponte, nada além */
        void dispatch(String json) {
            try {
                org.json.JSONObject o = new org.json.JSONObject(json);
                org.json.JSONArray a = o.optJSONArray("a");
                String m = o.optString("m", "");
                switch (m) {
                    case "dl": dl(arg(a, 0)); break;
                    case "playSession": playSession(arg(a, 0), arg(a, 1), arg(a, 2), arg(a, 3), arg(a, 4)); break;
                    case "playSessionX": playSessionX(arg(a, 0), arg(a, 1), arg(a, 2), arg(a, 3), arg(a, 4), arg(a, 5)); break;
                    case "checkUpdate": checkUpdate(); break;
                    case "updateCheck": updateCheck(arg(a, 0)); break;
                    case "updateStart": updateStart(); break;
                    case "warm": warm(arg(a, 0)); break;
                    case "progressAck": progressAck(arg(a, 0)); break;
                    case "openSubtitleTest": openSubtitleTest(arg(a, 0)); break;
                    default: break;
                }
            } catch (Exception ignored) {}
        }

        private String arg(org.json.JSONArray a, int i) { return a == null || a.isNull(i) ? null : a.optString(i, null); }
    }
}
