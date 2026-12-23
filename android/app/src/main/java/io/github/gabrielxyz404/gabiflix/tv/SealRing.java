package io.github.gabrielxyz404.gabiflix.tv;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** O anel do selo de progresso: branco até à fração vista, esbatido no resto. */
final class SealRing extends Drawable {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final float sweep;

    SealRing(int sizePx, float part) {
        sweep = 360f * Math.max(0f, Math.min(1f, part));
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(2f, sizePx * 0.18f));
        setBounds(0, 0, sizePx, sizePx);
    }

    @Override public void draw(Canvas c) {
        float in = p.getStrokeWidth() / 2f;
        r.set(getBounds().left + in, getBounds().top + in, getBounds().right - in, getBounds().bottom - in);
        p.setColor(0x47FFFFFF);
        c.drawOval(r, p);
        p.setColor(0xFFFFFFFF);
        c.drawArc(r, -90f, sweep, false, p);
    }

    @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
