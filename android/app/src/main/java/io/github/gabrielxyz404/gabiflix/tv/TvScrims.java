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

    /** véu do destaque da página de serviço: forte à esquerda (atrás do texto, a desaparecer até ~65 % da largura), e mais escuro em baixo */
    static final class Spot extends BitmapTransformation {
        private static final String ID = "io.github.gabrielxyz404.gabiflix.tv.TvScrims.Spot.v1";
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
            p.setShader(new LinearGradient(0, 0, w * 0.68f, 0, new int[]{0xE6 << 24 | k, 0xCC << 24 | k, 0x80 << 24 | k, 0x2E << 24 | k, k},
                    new float[]{0f, 0.30f, 0.58f, 0.84f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w * 0.68f, h, p);
            p.setShader(new LinearGradient(0, h * 0.55f, 0, h, k, 0x99 << 24 | k, Shader.TileMode.CLAMP));
            c.drawRect(0, h * 0.55f, w, h, p);
            return out;
        }
        @Override public boolean equals(Object o) { return o instanceof Spot && ((Spot) o).rgb == rgb; }
        @Override public int hashCode() { return ID.hashCode() * 31 + rgb; }
        @Override public void updateDiskCacheKey(@NonNull MessageDigest md) { md.update((ID + rgb).getBytes(Charset.forName("UTF-8"))); }
    }
}
