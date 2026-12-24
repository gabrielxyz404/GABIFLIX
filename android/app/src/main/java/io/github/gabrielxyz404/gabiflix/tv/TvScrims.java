package io.github.gabrielxyz404.gabiflix.tv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;

import androidx.annotation.NonNull;

import com.bumptech.glide.load.engine.bitmap_recycle.BitmapPool;
import com.bumptech.glide.load.resource.bitmap.BitmapTransformation;

import java.nio.charset.Charset;
import java.security.MessageDigest;

/**
 * Véus desenhados DENTRO do bitmap, uma vez por imagem (ao carregar): o texto lê-se sobre qualquer imagem, sem caixas translúcidas nem sombras de texto por cima
 * (cada uma dessas refaz-se a cada quadro). A imagem sai opaca em RGB_565, metade da memória de um ARGB_8888 (o degradê leva dither).
 */
final class TvScrims {
    private TvScrims() {}

    /** recorte «cobrir» com o foco vertical mais para cima (0 = topo, 0,5 = centro): num banner largo e baixo as cabeças não ficam cortadas no topo */
    static final class TopCrop extends BitmapTransformation {
        private static final String ID = "io.github.gabrielxyz404.gabiflix.tv.TvScrims.TopCrop.v1";
        private final float bias;
        TopCrop(float bias) { this.bias = bias; }
        @Override protected Bitmap transform(@NonNull BitmapPool pool, @NonNull Bitmap src, int ow, int oh) {
            if (src.getWidth() == ow && src.getHeight() == oh) return src;
            float sc = Math.max(ow / (float) src.getWidth(), oh / (float) src.getHeight());
            Bitmap.Config cfg = src.getConfig() != null ? src.getConfig() : Bitmap.Config.RGB_565;
            Bitmap out = pool.get(ow, oh, cfg);
            out.setHasAlpha(false);
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setScale(sc, sc);
            m.postTranslate((ow - src.getWidth() * sc) * 0.5f, (oh - src.getHeight() * sc) * bias);
            new Canvas(out).drawBitmap(src, m, new Paint(Paint.FILTER_BITMAP_FLAG));
            return out;
        }
        @Override public boolean equals(Object o) { return o instanceof TopCrop && ((TopCrop) o).bias == bias; }
        @Override public int hashCode() { return ID.hashCode() * 31 + Float.floatToIntBits(bias); }
        @Override public void updateDiskCacheKey(@NonNull MessageDigest md) { md.update((ID + bias).getBytes(Charset.forName("UTF-8"))); }
    }

    /**
     * véu do destaque da página de serviço: a cor do serviço à esquerda (a desaparecer aos 62 % da largura) e em cima (logo e separadores); em baixo a imagem esbate-se
     * até à cor do fundo, sem aresta (onde há um recorte do serviço por cima, fica um resto de imagem para o recorte se ver)
     */
    static final class Spot extends BitmapTransformation {
        private static final String ID = "io.github.gabrielxyz404.gabiflix.tv.TvScrims.Spot.v3";
        private final int rgb, veu;
        private final boolean recorte;
        Spot(int rgb, int veu, boolean recorte) { this.rgb = rgb & 0xFFFFFF; this.veu = veu & 0xFFFFFF; this.recorte = recorte; }

        @Override protected Bitmap transform(@NonNull BitmapPool pool, @NonNull Bitmap src, int ow, int oh) {
            Bitmap out = pool.get(src.getWidth(), src.getHeight(), Bitmap.Config.RGB_565);
            out.setHasAlpha(false);
            Canvas c = new Canvas(out);
            c.drawBitmap(src, 0, 0, null);
            float w = out.getWidth(), h = out.getHeight();
            Paint p = new Paint(Paint.DITHER_FLAG);
            final int k = rgb, v = veu;
            p.setShader(new LinearGradient(0, 0, w * 0.62f, 0, new int[]{0xF2 << 24 | v, 0x99 << 24 | v, v}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w * 0.62f, h, p);
            p.setShader(new LinearGradient(0, 0, 0, h * 0.30f, 0xCC << 24 | v, v, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h * 0.30f, p);
            float y = h * (recorte ? 0.60f : 0.45f);
            int[] cores = recorte ? new int[]{k, 0x66 << 24 | k} : new int[]{k, 0x40 << 24 | k, 0x99 << 24 | k, 0xDD << 24 | k, 0xFF << 24 | k};
            float[] em = recorte ? new float[]{0f, 1f} : new float[]{0f, 0.30f, 0.58f, 0.80f, 0.97f};
            p.setShader(new LinearGradient(0, y, 0, h, cores, em, Shader.TileMode.CLAMP));
            c.drawRect(0, y, w, h, p);
            return out;
        }
        @Override public boolean equals(Object o) { return o instanceof Spot && ((Spot) o).rgb == rgb && ((Spot) o).veu == veu && ((Spot) o).recorte == recorte; }
        @Override public int hashCode() { return ((ID.hashCode() * 31 + rgb) * 31 + veu) * 2 + (recorte ? 1 : 0); }
        @Override public void updateDiskCacheKey(@NonNull MessageDigest md) { md.update((ID + rgb + "." + veu + "." + recorte).getBytes(Charset.forName("UTF-8"))); }
    }
}
