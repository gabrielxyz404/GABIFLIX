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

    /** véu do destaque da página de serviço: sombra suave à esquerda (até ~65 %, a desaparecer aos 58 % da largura) e em cima (logo e separadores); a transição de baixo para as filas é uma vista à parte */
    static final class Spot extends BitmapTransformation {
        private static final String ID = "io.github.gabrielxyz404.gabiflix.tv.TvScrims.Spot.v2";
        private final int rgb;
        Spot(int rgb) { this.rgb = rgb & 0xFFFFFF; }

        @Override protected Bitmap transform(@NonNull BitmapPool pool, @NonNull Bitmap src, int ow, int oh) {
            Bitmap out = pool.get(src.getWidth(), src.getHeight(), Bitmap.Config.RGB_565);
            out.setHasAlpha(false);
            Canvas c = new Canvas(out);
            c.drawBitmap(src, 0, 0, null);
            float w = out.getWidth(), h = out.getHeight();
            Paint p = new Paint(Paint.DITHER_FLAG);
            final int k = rgb;
            p.setShader(new LinearGradient(0, 0, w * 0.58f, 0, new int[]{0xA6 << 24 | k, 0x80 << 24 | k, 0x45 << 24 | k, 0x16 << 24 | k, k},
                    new float[]{0f, 0.28f, 0.58f, 0.85f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w * 0.58f, h, p);
            p.setShader(new LinearGradient(0, 0, 0, h * 0.40f, 0x99 << 24 | k, k, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h * 0.40f, p);
            return out;
        }
        @Override public boolean equals(Object o) { return o instanceof Spot && ((Spot) o).rgb == rgb; }
        @Override public int hashCode() { return ID.hashCode() * 31 + rgb; }
        @Override public void updateDiskCacheKey(@NonNull MessageDigest md) { md.update((ID + rgb).getBytes(Charset.forName("UTF-8"))); }
    }
}
