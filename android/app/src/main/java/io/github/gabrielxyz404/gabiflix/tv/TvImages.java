package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.graphics.drawable.Drawable;

import com.bumptech.glide.Glide;
import com.bumptech.glide.GlideBuilder;
import com.bumptech.glide.RequestBuilder;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.engine.cache.LruResourceCache;
import com.bumptech.glide.load.engine.bitmap_recycle.LruBitmapPool;

import org.json.JSONObject;

/** Imagens da TV: endereços de cada título, limites de memória do Glide e os pedidos do banner (os mesmos em todo o lado, para a memória reconhecer a imagem). */
final class TvImages {
    private TvImages() {}

    /** Limites fixos para o Fire TV Stick 4K Max (2 GB, o app com pouco mais de 200 MB de heap): 24 MB de imagens decodificadas em memória, 16 MB de reserva de bitmaps. */
    static final int MEM_CACHE_BYTES = 24 * 1024 * 1024, POOL_BYTES = 16 * 1024 * 1024;
    /** TVs e boxes de 1 GB de RAM (ou o sistema a marcar o aparelho como de pouca memória): menos de metade, para o heap, o decodificador de vídeo e o resto do sistema caberem */
    static final int LOW_MEM_CACHE_BYTES = 10 * 1024 * 1024, LOW_POOL_BYTES = 6 * 1024 * 1024;
    /** abaixo disto de RAM total conta como pouca (uma TV de "1 GB" diz ~0,9 GB; aparelhos de 1,5 GB e de 2 GB, como o Fire TV Stick 4K Max, ficam bem acima e mantêm os valores medidos) */
    static final long LOW_RAM_TOTAL_BYTES = 1200L * 1024 * 1024;

    /** pouca memória? Fire TV Stick 4K Max (2 GB) e acima: não; boxes de 1 GB e aparelhos com isLowRamDevice: sim */
    static boolean lowRam(Context c) {
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return false;
            if (am.isLowRamDevice()) return true;
            android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            return android.os.Build.VERSION.SDK_INT >= 16 && mi.totalMem > 0 && mi.totalMem < LOW_RAM_TOTAL_BYTES;
        } catch (Throwable t) { return false; }
    }

    /** imagens guardadas no aparelho: por omissão o Glide vai até 250 MB. Cheio, saem as que não se veem há mais tempo. */
    private static final long DISK_CACHE_BYTES = 120L * 1024 * 1024;

    private static boolean started;
    private static volatile boolean ready;
    private static final java.util.concurrent.CountDownLatch READY = new java.util.concurrent.CountDownLatch(1);

    /**
     * Arranca o Glide numa thread de fundo (Glide.init monta o registo de descodificadores e custa uns bons ms na thread da tela, antes do primeiro quadro).
     * Quem usar o Glide TEM de passar por {@link #safe}/{@link #ready}: esperam por esta thread, para o Glide.get() de outra thread nunca criar um Glide
     * por omissão que o init depois desmonta (isso reciclava os bitmaps ainda no ecrã). Uma só vez por processo.
     */
    static synchronized void init(final Context c) {
        if (started) return;
        started = true;
        final Context app = c.getApplicationContext();
        Thread t = new Thread(() -> {
            try {
                boolean low = lowRam(app);
                Glide.init(app, new GlideBuilder()
                        .setDiskCache(new com.bumptech.glide.load.engine.cache.InternalCacheDiskCacheFactory(app, DISK_CACHE_BYTES))
                        .setMemoryCache(new LruResourceCache(low ? LOW_MEM_CACHE_BYTES : MEM_CACHE_BYTES)).setBitmapPool(new LruBitmapPool(low ? LOW_POOL_BYTES : POOL_BYTES)));
            } catch (Throwable ignored) {
            } finally { ready = true; READY.countDown(); }
        }, "gf-glide-init");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.start();
    }

    /** espera (só se ainda não acabou) pelo arranque do Glide; chamar antes de qualquer Glide.with/get */
    static void ready() {
        if (ready || !started) return;
        try { READY.await(5, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    /** o sistema pede memória: o Glide já se regista sozinho, mas só se existir; não o criamos aqui só para o limpar */
    static void trim(Context c, int level) {
        if (!ready) return;
        try {
            Glide g = Glide.get(c.getApplicationContext());
            if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND || level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) g.clearMemory();
            else if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN || level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) g.trimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN);   // metade da cache
        } catch (Throwable ignored) {}
    }

    static void lowMemory(Context c) {
        if (!ready) return;
        try { Glide.get(c.getApplicationContext()).clearMemory(); } catch (Throwable ignored) {}
    }

    // ---------- tamanho certo do ficheiro (variantes de tamanho dos serviços de imagens) ----------

    private static final java.util.regex.Pattern TMDB = java.util.regex.Pattern.compile("^(https?://image\\.tmdb\\.org/t/p/)(original|w\\d+)(/.*)$");

    /**
     * O mesmo endereço, mas na variante de tamanho que chega para {@code wPx} pixels de largura (menos bytes a baixar e a descodificar).
     * TMDB: pôsteres w185/w342/w500/w780, fundos w780/w1280; metahub: «large» passa a «medium» quando a vista é pequena. Outros endereços ficam iguais.
     * Se a variante falhar, quem chama recua para o endereço original ({@link #sizedChain}).
     */
    static String sized(String url, int wPx, boolean backdrop) {
        if (url == null || url.isEmpty()) return url;
        java.util.regex.Matcher m = TMDB.matcher(url);
        if (m.matches()) {
            String size;
            if (backdrop) size = wPx <= 780 ? "w780" : wPx <= 1280 ? "w1280" : "original";
            else size = wPx <= 185 ? "w185" : wPx <= 342 ? "w342" : wPx <= 500 ? "w500" : wPx <= 780 ? "w780" : "original";
            return m.group(1) + size + m.group(3);
        }
        // JustWatch: o mesmo endereço também dá WebP, com cerca de metade do peso do JPEG (o AVIF só abre a partir do Android 12, por isso não se usa na TV)
        if (url.startsWith("https://images.justwatch.com/") && url.endsWith("/img")) return url + ".webp";
        if (url.startsWith("https://images.metahub.space/") && url.contains("/large/")) {
            if (backdrop ? wPx <= 1300 : wPx <= 450) return url.replace("/large/", "/medium/");
        }
        return url;
    }

    /** a variante ajustada primeiro e, se for diferente, o endereço original a seguir (para o caso de a variante não existir) */
    static java.util.List<String> sizedChain(String url, int wPx, boolean backdrop) {
        java.util.List<String> l = new java.util.ArrayList<>(2);
        String s = sized(url, wPx, backdrop);
        l.add(s);
        if (url != null && !url.equals(s)) l.add(url);
        return l;
    }

    /**
     * O Context a dar ao Glide. Com o de uma Activity já destruída (sem finish: mudança de configuração, falta de memória) o Glide lança
     * "You cannot start a load for a destroyed activity" e a app fecha; com o da aplicação o pedido só não fica preso à vida dessa tela.
     */
    static Context safe(Context c) {
        ready();
        if (c instanceof android.app.Activity) {
            android.app.Activity a = (android.app.Activity) c;
            if (a.isDestroyed() || a.isFinishing()) return a.getApplicationContext();
        }
        return c;
    }

    static String idOf(JSONObject m) { return m.has("_id") ? m.optString("_id") : m.optString("id"); }

    /** imagem larga (fundo) do título */
    static String backdropUrl(JSONObject m) {
        String bg = m.optString("background", "");
        String id = idOf(m);
        if (bg.isEmpty() && id.startsWith("tt")) bg = "https://images.metahub.space/background/medium/" + id + "/img";
        // o JustWatch dá 1440 de origem e também tem 1920 (as fotos já medidas por tools/fotos-destaque.py vêm no tamanho certo)
        return bg.replaceFirst("^(https://images\\.justwatch\\.com/backdrop/\\d+/)s\\d+(/img)", "$1s1920$2");
    }

    static String logoUrl(JSONObject m) {
        String lg = m.optString("logo", "");
        String id = idOf(m);
        if (lg.isEmpty() && id.startsWith("tt")) lg = "https://images.metahub.space/logo/medium/" + id + "/img";
        return lg;
    }

    /** o fundo do destaque da página de serviço, com o véu de leitura desenhado dentro do bitmap: o texto por cima lê-se sobre qualquer imagem, sem camadas por cima */
    static RequestBuilder<Drawable> banner(Context c, String url, int wPx, int hPx, TvScrims.Spot veu) {
        return Glide.with(safe(c)).load(sized(url, wPx, true)).diskCacheStrategy(DiskCacheStrategy.ALL)
                .format(DecodeFormat.PREFER_RGB_565).override(wPx, hPx)
                .transform(new TvScrims.TopCrop(0.1f), veu);
    }

    /** o logo do título no tamanho exato da caixa (mesma chave para mostrar e para pré-carregar) */
    static RequestBuilder<Drawable> logo(Context c, String url, int wPx, int hPx) {
        return Glide.with(safe(c)).load(url).diskCacheStrategy(DiskCacheStrategy.ALL).override(wPx, hPx).fitCenter().dontAnimate();
    }
}
