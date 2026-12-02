package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.graphics.drawable.Drawable;

import com.bumptech.glide.Glide;
import com.bumptech.glide.GlideBuilder;
import com.bumptech.glide.Priority;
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

    private static boolean started;

    /** uma só vez por processo, antes do primeiro uso do Glide (Glide.init desmonta o Glide existente: repetir recicla os bitmaps que ainda estão na tela) */
    static synchronized void init(Context c) {
        if (started) return;
        started = true;
        try {
            Glide.init(c.getApplicationContext(), new GlideBuilder()
                    .setMemoryCache(new LruResourceCache(MEM_CACHE_BYTES)).setBitmapPool(new LruBitmapPool(POOL_BYTES)));
        } catch (Throwable ignored) {}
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

    /** a imagem do banner no tamanho exato do cartão aberto (sem decodificar a mais), em memória e em disco */
    static RequestBuilder<Drawable> banner(Context c, String url, int wPx, int hPx) {
        return Glide.with(c).load(url).diskCacheStrategy(DiskCacheStrategy.ALL)
                .format(DecodeFormat.PREFER_RGB_565).override(wPx, hPx).centerCrop();
    }

    /** o logo do título no tamanho exato da caixa (mesma chave para mostrar e para pré-carregar) */
    static RequestBuilder<Drawable> logo(Context c, String url, int wPx, int hPx) {
        return Glide.with(c).load(url).diskCacheStrategy(DiskCacheStrategy.ALL).override(wPx, hPx).fitCenter().dontAnimate();
    }

    /** baixa já (prioridade baixa) o fundo do título para o banner abrir sem espera */
    static void preloadBanner(Context c, JSONObject m, int wPx, int hPx) {
        String u = backdropUrl(m);
        if (u.isEmpty()) return;
        banner(c.getApplicationContext(), u, wPx, hPx).priority(Priority.LOW).preload(wPx, hPx);
    }
}
