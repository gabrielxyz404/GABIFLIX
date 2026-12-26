package io.github.gabrielxyz404.gabiflix;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.CornerPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/** ▶ (ou ▶| para saltar) desenhado: o símbolo da letra muda de tamanho e de forma de aparelho para aparelho. Numa grelha de 24. */
final class Glyph extends Drawable {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final boolean skip;

    Glyph(boolean skip, int color) { this.skip = skip; p.setColor(color); p.setStyle(Paint.Style.FILL_AND_STROKE); }

    @Override public void draw(Canvas c) {
        float u = getBounds().width() / 24f, x = getBounds().left, y = getBounds().top;
        p.setStrokeWidth(u);
        p.setPathEffect(new CornerPathEffect(1.5f * u));
        Path t = new Path();
        float l = skip ? 5.5f : 7.5f, r = skip ? 15.5f : 19f;
        t.moveTo(x + l * u, y + 5 * u);
        t.lineTo(x + r * u, y + 12 * u);
        t.lineTo(x + l * u, y + 19 * u);
        t.close();
        c.drawPath(t, p);
        if (skip) { p.setPathEffect(null); c.drawRect(x + 17.5f * u, y + 5.5f * u, x + 18.8f * u, y + 18.5f * u, p); }
    }
    @Override public void setAlpha(int a) { p.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
