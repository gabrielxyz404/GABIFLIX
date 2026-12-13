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

    private static boolean started;

    /** uma só vez por processo, antes do primeiro uso do Glide (Glide.init desmonta o Glide existente: repetir recicla os bitmaps que ainda estão na tela) */
    static synchronized void init(Context c) {
        if (started) return;
        started = true;
        try {
            boolean low = lowRam(c);
            Glide.init(c.getApplicationContext(), new GlideBuilder()
                    .setMemoryCache(new LruResourceCache(low ? LOW_MEM_CACHE_BYTES : MEM_CACHE_BYTES)).setBitmapPool(new LruBitmapPool(low ? LOW_POOL_BYTES : POOL_BYTES)));
        } catch (Throwable ignored) {}
    }

    /**
     * O Context a dar ao Glide. Com o de uma Activity já destruída (sem finish: mudança de configuração, falta de memória) o Glide lança
     * "You cannot start a load for a destroyed activity" e a app fecha; com o da aplicação o pedido só não fica preso à vida dessa tela.
     */
    static Context safe(Context c) {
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
        return bg;
    }

    static String logoUrl(JSONObject m) {
        String lg = m.optString("logo", "");
        String id = idOf(m);
        if (lg.isEmpty() && id.startsWith("tt")) lg = "https://images.metahub.space/logo/medium/" + id + "/img";
        return lg;
    }

    /** a imagem larga (fundo da página do serviço) no tamanho exato em que se vê (sem decodificar a mais), em memória e em disco */
    static RequestBuilder<Drawable> banner(Context c, String url, int wPx, int hPx) { return banner(c, url, wPx, hPx, 0x07070A); }

    /** a mesma, com o véu de leitura (cor do fundo da página) desenhado dentro do bitmap: o texto por cima lê-se sobre qualquer imagem, sem camadas por cima */
    static RequestBuilder<Drawable> banner(Context c, String url, int wPx, int hPx, int scrimRgb) {
        return Glide.with(safe(c)).load(url).diskCacheStrategy(DiskCacheStrategy.ALL)
                .format(DecodeFormat.PREFER_RGB_565).override(wPx, hPx)
                .transform(new com.bumptech.glide.load.resource.bitmap.CenterCrop(), new TvScrims.Spot(scrimRgb));
    }

    /** o logo do título no tamanho exato da caixa (mesma chave para mostrar e para pré-carregar) */
    static RequestBuilder<Drawable> logo(Context c, String url, int wPx, int hPx) {
        return Glide.with(safe(c)).load(url).diskCacheStrategy(DiskCacheStrategy.ALL).override(wPx, hPx).fitCenter().dontAnimate();
    }
}
