package io.github.gabrielxyz404.gabiflix.tv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

import java.util.Locale;

/**
 * A cara de um elemento do elenco: um círculo de tamanho fixo (o espaço fica reservado desde o primeiro quadro: nada se mexe quando a foto chega) com
 * as iniciais por baixo; quando a foto chega (já recortada em círculo e no tamanho certo pelo Glide) entra em fusão por cima das iniciais.
 * Não recebe foco.
 */
final class CastFace extends View {
    private static final int[] PALETTE = {0xFF3B4466, 0xFF4F3B66, 0xFF3B6657, 0xFF66503B, 0xFF663B4A, 0xFF3B5666};

    private final int px;
    private final String initials;
    private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG), letters = new Paint(Paint.ANTI_ALIAS_FLAG),
            ring = new Paint(Paint.ANTI_ALIAS_FLAG), pic = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private Bitmap photo;
    private ValueAnimator fade;

    CastFace(Context c, String name, int px, Typeface font) {
        super(c);
        this.px = px;
        initials = initialsOf(name);
        disc.setColor(PALETTE[(name.hashCode() & 0x7FFFFFFF) % PALETTE.length]);
        letters.setColor(0xFFF4F4F6);
        letters.setTextAlign(Paint.Align.CENTER);
        letters.setTextSize(px * 0.38f);
        if (font != null) letters.setTypeface(font);
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(0x33FFFFFF);
        ring.setStrokeWidth(Math.max(1f, px / 40f));
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setContentDescription(Tr.f("Foto de %s", name));
    }

    /** "Hugh Jackman" -> "HJ"; "Madonna" -> "M" */
    static String initialsOf(String name) {
        String[] p = name == null ? new String[0] : name.trim().split("\\s+");
        StringBuilder b = new StringBuilder();
        if (p.length > 0 && !p[0].isEmpty()) b.appendCodePoint(p[0].codePointAt(0));
        if (p.length > 1 && !p[p.length - 1].isEmpty()) b.appendCodePoint(p[p.length - 1].codePointAt(0));
        return b.toString().toUpperCase(Locale.ROOT);
    }

    /** a foto chegou (null = o Glide largou-a: deixa de se desenhar já, o bitmap pode ser reutilizado por ele) */
    void setPhoto(Bitmap b) {
        if (fade != null) { fade.cancel(); fade = null; }
        photo = b;
        if (b == null) { pic.setAlpha(255); invalidate(); return; }
        pic.setAlpha(0);
        fade = ValueAnimator.ofInt(0, 255);
        fade.setDuration(240);
        fade.addUpdateListener(a -> { pic.setAlpha((Integer) a.getAnimatedValue()); invalidate(); });
        fade.start();
    }

    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(px, px); }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (fade != null) { fade.cancel(); fade = null; pic.setAlpha(255); }
    }

    @Override protected void onDraw(Canvas c) {
        float r = px / 2f;
        c.drawCircle(r, r, r, disc);
        c.drawText(initials, r, r - (letters.ascent() + letters.descent()) / 2f, letters);
        if (photo != null && !photo.isRecycled()) {
            box.set(0, 0, px, px);
            c.drawBitmap(photo, null, box, pic);
        }
        c.drawCircle(r, r, r - ring.getStrokeWidth() / 2f, ring);
    }
}
