package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/**
 * Esqueletos: enquanto as filas e as grelhas carregam, cartões cinzentos do mesmo tamanho e posição dos reais, com um brilho suave a passar.
 * Barato: cada cartão são dois retângulos arredondados (a base e um degradê que desliza); a animação é só um novo desenho a ~30 por segundo e PARA
 * sozinha quando o cartão sai do ecrã, a janela não está visível ou a vista deixa de estar no ecrã (nada de Animator, nada a correr em segundo plano).
 */
final class Skeleton {
    private Skeleton() {}

    static final int BASE = Ui.CARD;
    private static final long PERIOD_MS = 1500, FRAME_MS = 33;

    /** um cartão-esqueleto */
    static final class Card extends View {
        private final Paint base = new Paint(Paint.ANTI_ALIAS_FLAG), shine = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Matrix m = new Matrix();
        private final float radius;
        private LinearGradient grad;
        private int gradW;

        Card(Context c, int radiusPx) {
            super(c);
            radius = radiusPx;
            base.setColor(BASE);
            setWillNotDraw(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        private boolean visibleNow() { return isShown() && getWindowVisibility() == VISIBLE; }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            rect.set(0, 0, w, h);
            c.drawRoundRect(rect, radius, radius, base);
            if (grad == null || gradW != w) {   // faixa clara inclinada: transparente - branco 8 % - transparente (feita uma vez por largura)
                grad = new LinearGradient(0, 0, w * 0.6f, 0, new int[]{0x00FFFFFF, 0x14FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
                shine.setShader(grad);
                gradW = w;
            }
            float phase = (SystemClock.uptimeMillis() % PERIOD_MS) / (float) PERIOD_MS;
            m.setTranslate(-w * 0.6f + phase * w * 1.6f, 0);
            grad.setLocalMatrix(m);
            c.drawRoundRect(rect, radius, radius, shine);
            if (visibleNow()) postInvalidateDelayed(FRAME_MS);
        }

        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); invalidate(); }
        @Override protected void onWindowVisibilityChanged(int v) { super.onWindowVisibilityChanged(v); if (v == VISIBLE) invalidate(); }
        @Override protected void onVisibilityChanged(View changed, int v) { super.onVisibilityChanged(changed, v); if (v == VISIBLE) invalidate(); }
    }

    private static int cols(Context c, int leftPx, int cardWdp) {
        int cell = Ui.dp(c, cardWdp + 14);
        return Math.max(1, (int) Math.ceil((c.getResources().getDisplayMetrics().widthPixels - leftPx) / (double) cell));
    }

    private static Card card(Context c, int wDp, int hDp, int radiusDp) {
        Card k = new Card(c, Ui.dp(c, radiusDp));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(c, wDp), Ui.dp(c, hDp));
        int mg = Ui.dp(c, 7);
        lp.setMargins(mg, mg, mg, mg);   // as mesmas margens de 7 dp dos cartões reais (PosterAdapter)
        k.setLayoutParams(lp);
        return k;
    }

    /**
     * Fileiras como as das páginas dos serviços: título (20 sp, 12 dp por cima e 2 por baixo, na zona segura) e, por baixo, uma fila de cartões
     * {@code wDp x hDp} (a lista tem hDp + 14 de altura e começa 7 dp antes da zona segura, como a real).
     */
    static View rows(Context c, int nRows, int wDp, int hDp, int radiusDp) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        int sx = Ui.safeX(c);
        for (int r = 0; r < nRows; r++) {
            FrameLayout t = new FrameLayout(c);
            t.setPadding(sx, Ui.dp(c, 12), sx, Ui.dp(c, 2));
            Card bar = new Card(c, Ui.dp(c, 5));
            t.addView(bar, new FrameLayout.LayoutParams(Ui.dp(c, 150 + (r % 2) * 40), Ui.dp(c, 18), android.view.Gravity.CENTER_VERTICAL | android.view.Gravity.START));
            col.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, 36)));
            LinearLayout line = new LinearLayout(c);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setClipChildren(false);
            line.setPadding(sx - Ui.dp(c, 7), 0, 0, 0);
            int n = cols(c, sx - Ui.dp(c, 7), wDp);
            for (int i = 0; i < n; i++) line.addView(card(c, wDp, hDp, radiusDp));
            col.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, hDp + 14)));
        }
        col.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        col.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        return col;
    }

    /** grelha de {@code cols} colunas e {@code nRows} linhas, com {@code padLeftPx} de margem à esquerda e {@code padTopPx} por cima */
    static View grid(Context c, int cols, int nRows, int wDp, int hDp, int radiusDp, int padLeftPx, int padTopPx) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        col.setPadding(padLeftPx, padTopPx, 0, 0);
        for (int r = 0; r < nRows; r++) {
            LinearLayout line = new LinearLayout(c);
            line.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < cols; i++) line.addView(card(c, wDp, hDp, radiusDp));
            col.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        col.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        col.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        return col;
    }
}
