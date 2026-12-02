package io.github.gabrielxyz404.gabiflix;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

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


    static final String APP_HOST = Site.HOST;

    private WebView web;
    private FrameLayout root;
    private View fullscreenView;
    private WebChromeClient.CustomViewCallback fullscreenCallback;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (duplicateLauncher(this)) { CrashReporter.crumb("MainActivity: ícone tocado com o app já aberto: não abre outra página inicial"); finish(); return; }
        android.util.Log.i("GFUpdate", "MainActivity.onCreate recriada=" + (savedInstanceState != null));
        CrashReporter.testHook(this);
        // na TV abre o app nativo da TV (o celular não muda nada)
        if (isTv(this)) {
            startActivity(new android.content.Intent(this, io.github.gabrielxyz404.gabiflix.tv.TvHomeActivity.class));
            finish();
            return;
        }
        Window w = getWindow();
        w.setStatusBarColor(Color.BLACK);
        w.setNavigationBarColor(Color.BLACK);

        root = new FrameLayout(this);
        // transparentes: enquanto o site não desenha, aparece a tela de abertura da marca (preto + cubo), nunca um flash branco
        root.setBackgroundColor(Color.TRANSPARENT);
        web = new WebView(this);
        web.setBackgroundColor(Color.TRANSPARENT);
        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        // desenha um pouco além da tela enquanto rola: menos falhas ao deslizar listas longas
        if (android.os.Build.VERSION.SDK_INT >= 23) s.setOffscreenPreRaster(true);
        // o site reconhece que está dentro do app e liga o VLC como player
        s.setUserAgentString(s.getUserAgentString() + " GabiFlixApp/" + BuildConfigHelper.versionName(this));
        // na TV o controle remoto mexe no site (setas, OK)
        web.setFocusable(true);
        web.setFocusableInTouchMode(true);
        web.requestFocus();
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return handleUrl(request.getUrl().toString());
            }

            @Override
            @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleUrl(url);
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

        // o site chama window.GabiFlixNative.play(link) para tocar no player embutido (VLC)
        installBridge();

        web.setWebChromeClient(new WebChromeClient() {
            // vídeo em tela cheia no player do próprio site
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (fullscreenView != null) { callback.onCustomViewHidden(); return; }
                fullscreenView = view;
                fullscreenCallback = callback;
                root.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                web.setVisibility(View.GONE);
                hideSystemBars(true);
            }

            @Override
            public void onHideCustomView() {
                if (fullscreenView == null) return;
                root.removeView(fullscreenView);
                fullscreenView = null;
                web.setVisibility(View.VISIBLE);
                hideSystemBars(false);
                if (fullscreenCallback != null) fullscreenCallback.onCustomViewHidden();
                fullscreenCallback = null;
            }
        });

        // aquece o libVLC em segundo plano, uns segundos depois de a página começar a carregar (não disputa o arranque da página): ao tocar em Assistir ele já está pronto
        warmPlayerLater(3000);
        // procura versão nova do app em segundo plano (no máximo de 6 em 6 horas); só aqui, nunca no player nem na TV
        AppUpdate.testRelease(getIntent().getStringExtra("gfTestRelease"));
        if (savedInstanceState == null) AppUpdate.checkAuto(this, () -> resumed && focused);

        if (savedInstanceState != null) web.restoreState(savedInstanceState);
        else {
            // só para os testes automáticos: carrega o site de outro endereço (a cópia da branch, servida pelo runner)
            String testWeb = getIntent().getStringExtra("gfTestWeb");
            if (testWeb != null && testWeb.startsWith("http://10.0.2.2")) { testWebHost = true; web.loadUrl(testWeb); }
            else {
                // o site pode estar em /FramePlay/ ou em /GABIFLIX/ (o GitHub Pages não redireciona): usa o que responder
                final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
                // abre já no último endereço que respondeu (guardado), sem esperar o teste dos dois: poupa a ida e volta à rede antes de a página
                // começar a carregar. O teste corre em paralelo e só muda de endereço se o guardado deixou de ser o certo.
                final android.content.SharedPreferences sp = getSharedPreferences("gf-site", MODE_PRIVATE);
                final String known = sp.getString("url", null);
                final boolean fast = Site.NOVO.equals(known) || Site.ANTIGO.equals(known);
                if (fast) web.loadUrl(known);
                new Thread(() -> {
                    final String u = fast ? Site.probe() : Site.resolve();
                    ui.post(() -> {
                        if (isFinishing() || u == null) return;
                        if (!u.equals(known)) { sp.edit().putString("url", u).apply(); web.loadUrl(u); }
                        else if (!fast) web.loadUrl(u);
                    });
                }).start();
            }
        }
    }

    /**
     * Instala a ponte window.GabiFlixNative só para a página de topo da origem do próprio site (BridgeOrigins).
     * Com addJavascriptInterface a ponte iria para TODOS os quadros (iframes de outras origens também); por isso usa
     * WebMessageListener com regras de origem + um script injetado no início do documento, na mesma origem, que recria o
     * window.GabiFlixNative com os mesmos métodos (o site não muda). Cada mensagem ainda é conferida (origem e quadro de topo).
     * Se o WebView do aparelho é velho demais para isso, cai na ponte antiga (comportamento anterior) em vez de quebrar o player.
     */
    private void installBridge() {
        final NativeBridge bridge = new NativeBridge();
        final Set<String> origins = BridgeOrigins.allowed(getIntent().getStringExtra("gfTestWeb"));
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
                || !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            CrashReporter.crumb("MainActivity: WebView sem WebMessageListener; ponte antiga");
            web.addJavascriptInterface(bridge, "GabiFlixNative");
            return;
        }
        WebViewCompat.addWebMessageListener(web, "GabiFlixBridge", origins, (view, message, sourceOrigin, isMainFrame, reply) -> {
            if (!BridgeOrigins.accepts(origins, sourceOrigin == null ? null : sourceOrigin.toString(), isMainFrame)) return;
            String data = message.getType() == WebMessageCompat.TYPE_STRING ? message.getData() : null;
            if (data != null) bridge.dispatch(data);
        });
        WebViewCompat.addDocumentStartJavaScript(web, BRIDGE_SHIM, origins);
    }

    /** recria window.GabiFlixNative por cima do objeto GabiFlixBridge (que só existe na origem permitida) */
    private static final String BRIDGE_SHIM = "(function(){"
            + "function s(v){return v==null?null:String(v)}"
            + "function send(m,a){var B=window.GabiFlixBridge;if(!B)return;try{B.postMessage(JSON.stringify({m:m,a:a.map(s)}))}catch(e){}}"
            + "window.GabiFlixNative={"
            + "playSession:function(a,b,c,d,e){send('playSession',[a,b,c,d,e])},"
            + "playSessionX:function(a,b,c,d,e,f){send('playSessionX',[a,b,c,d,e,f])},"
            + "checkUpdate:function(){send('checkUpdate',[])},"
            + "version:function(){return 5}};"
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

    private void hideSystemBars(boolean hide) {
        View d = getWindow().getDecorView();
        if (hide) {
            d.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            d.setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    /**
     * O ícone do app foi tocado e já existe uma tarefa do app (com o filme aberto, por exemplo), mas o sistema criou uma tela inicial nova POR CIMA dela
     * (acontece quando a tarefa nasceu de outra intent, como o "Abrir" do instalador). Esta cópia some e a tela de baixo (o filme) volta a aparecer.
     */
    public static boolean duplicateLauncher(Activity a) {
        Intent i = a.getIntent();
        return !a.isTaskRoot() && i != null && Intent.ACTION_MAIN.equals(i.getAction())
                && (i.hasCategory(Intent.CATEGORY_LAUNCHER) || i.hasCategory("android.intent.category.LEANBACK_LAUNCHER"));
    }

    /** TV: Fire TV, Android TV ou qualquer aparelho em modo televisão */
    static boolean isTv(android.content.Context c) {
        android.app.UiModeManager ui = (android.app.UiModeManager) c.getSystemService(UI_MODE_SERVICE);
        if (ui != null && ui.getCurrentModeType() == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION) return true;
        android.content.pm.PackageManager pm = c.getPackageManager();
        return pm.hasSystemFeature("amazon.hardware.fire_tv") || pm.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK);
    }

    @Override
    public void onBackPressed() {
        if (fullscreenView != null) {
            if (fullscreenCallback != null) fullscreenCallback.onCustomViewHidden();
            return;
        }
        // o site decide: fecha a janela aberta, volta de página, ou responde false na tela inicial (o app fecha)
        web.evaluateJavascript("(function(){try{return window.gfBack?String(window.gfBack()):'none'}catch(e){return 'none'}})()", result -> {
            String r = result == null ? "" : result.replace("\"", "");
            if (r.equals("true")) return;
            if (r.equals("false")) { finish(); return; }
            if (web.canGoBack()) web.goBack(); else finish();
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        web.saveState(outState);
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
    private boolean savedWarmOnce;

    private final Runnable warmTask = () -> { if (!isFinishing() && !isDestroyed()) LibVlcWarm.prepare(this, LibVlcWarm.options(PlayerActivity.NET_CACHE_MS)); };
    private void warmPlayerLater(long ms) { if (web != null) { web.removeCallbacks(warmTask); web.postDelayed(warmTask, ms); } }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (savedWarmOnce) warmPlayerLater(4000);   // de volta do player: o seguinte filme já o encontra pronto (o anterior já foi libertado)
        savedWarmOnce = true;
        web.onResume();
        deliverPlayerProgress();
        // atualização do app: continua depois da permissão de instalar; mostra a versão nova achada enquanto o filme tocava
        AppUpdate.resumeWaiting(this);
    }

    /**
     * ao voltar do player, entrega ao site onde o vídeo parou (o site guarda em Continuar a ver). Se o player passou sozinho
     * por vários episódios, entrega primeiro os que acabaram (gf-chain), em ordem, e depois o último; se não achou fonte igual no episódio
     * seguinte, o site abre a janela de fontes dele (gf-next-pick).
     */
    private void deliverPlayerProgress() {
        android.content.SharedPreferences sp = getSharedPreferences(PlayerActivity.LAST_PREFS, MODE_PRIVATE);
        android.content.SharedPreferences chain = getSharedPreferences(PlayerActivity.CHAIN_PREFS, MODE_PRIVATE);
        android.content.SharedPreferences pick = getSharedPreferences(PlayerActivity.PICK_PREFS, MODE_PRIVATE);
        boolean hasLast = sp.contains("time");
        org.json.JSONArray entries = new org.json.JSONArray();
        try { entries = new org.json.JSONArray(chain.getString("list", "[]")); } catch (Exception ignored) {}
        if (!hasLast && entries.length() == 0 && !pick.contains("videoId")) return;
        try {
            if (hasLast) entries.put(new org.json.JSONObject().put("time", sp.getLong("time", 0)).put("length", sp.getLong("length", 0))
                    .put("ended", sp.getBoolean("ended", false)).put("url", sp.getString("url", "")).put("videoId", sp.getString("videoId", "")));
        } catch (Exception ignored) {}
        final String pickId = pick.getString("videoId", "");
        final String js = "(function(){var a=" + entries + ",p=" + org.json.JSONObject.quote(pickId) + ";"
                + "function go(n){if(window.gfNativeProgress){for(var i=0;i<a.length;i++){var e=a[i];window.gfNativeProgress(e.time,e.length,e.ended,e.url,e.videoId||'');}"
                + "if(p&&window.gfOpenEpisodeSources)setTimeout(function(){window.gfOpenEpisodeSources(p);},1500);}else if(n<40){setTimeout(function(){go(n+1)},500);}}go(0);})()";
        web.postDelayed(() -> {
            web.evaluateJavascript(js, null);
            sp.edit().clear().apply();
            chain.edit().clear().apply();
            pick.edit().clear().apply();
        }, 400);
    }

    @Override
    protected void onPause() {
        resumed = false;
        web.onPause();
        CookieManager.getInstance().flush();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        android.util.Log.i("GFUpdate", "MainActivity.onDestroy finishing=" + isFinishing());
        AppUpdate.screenGone();
        if (web != null) {
            root.removeView(web);
            web.destroy();
        }
        super.onDestroy();
    }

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
            if (link == null || !(link.startsWith("http://") || link.startsWith("https://"))) return;
            long now = System.currentTimeMillis();
            if (now - lastOpen < 3000) return; // toques repetidos
            lastOpen = now;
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
                try {
                    org.json.JSONObject x = extraJson == null || extraJson.isEmpty() ? null : new org.json.JSONObject(extraJson);
                    if (x != null) {
                        if (x.optJSONArray("bases") != null) i.putExtra("gfBases", x.optJSONArray("bases").toString());
                        i.putExtra("gfSrcAddon", x.optString("srcAddon", "")).putExtra("gfSrcName", x.optString("srcName", ""))
                                .putExtra("gfSrcTitle", x.optString("srcTitle", "")).putExtra("gfSrcFile", x.optString("srcFile", ""))
                                .putExtra("gfSrcSize", x.optLong("srcSize", 0));
                        if (x.optString("metaBase", "").startsWith("http")) i.putExtra("gfMetaBase", x.optString("metaBase"));
                        if (x.optString("title", "").length() > 0) i.putExtra(PlayerActivity.EXTRA_TITLE, x.optString("title"));
                    }
                } catch (Exception ignored) {}
                startActivity(i);
            });
        }

        /** botão "Atualizar" do site: procura a versão nova do app (release "android") e mostra o diálogo ou um aviso */
        @JavascriptInterface
        public void checkUpdate() {
            runOnUiThread(() -> AppUpdate.checkManual(MainActivity.this, () -> resumed && focused));
        }

        @JavascriptInterface
        public int version() { return 5; }

        /** mensagem do WebMessageListener: {"m":"método","a":[argumentos]}; só os métodos da ponte, nada além */
        void dispatch(String json) {
            try {
                org.json.JSONObject o = new org.json.JSONObject(json);
                org.json.JSONArray a = o.optJSONArray("a");
                String m = o.optString("m", "");
                switch (m) {
                    case "playSession": playSession(arg(a, 0), arg(a, 1), arg(a, 2), arg(a, 3), arg(a, 4)); break;
                    case "playSessionX": playSessionX(arg(a, 0), arg(a, 1), arg(a, 2), arg(a, 3), arg(a, 4), arg(a, 5)); break;
                    case "checkUpdate": checkUpdate(); break;
                    default: break;
                }
            } catch (Exception ignored) {}
        }

        private String arg(org.json.JSONArray a, int i) { return a == null || a.isNull(i) ? null : a.optString(i, null); }
    }
}
