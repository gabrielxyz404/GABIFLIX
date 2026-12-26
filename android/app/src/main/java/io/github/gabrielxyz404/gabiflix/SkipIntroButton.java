package io.github.gabrielxyz404.gabiflix;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

/**
 * Botão «Saltar abertura» (canto de baixo à direita, acima da barra), à vista enquanto a abertura toca: uma pílula escura que enche à medida que a abertura
 * passa. Na TV o OK salta, sem abrir os controlos. Só uma vista simples; redesenha-se quando o player avisa do tempo.
 */
final class SkipIntroButton extends TextView {
    /** {início, fim} do resumo e da abertura deste episódio (ms); null = não há ou não se sabe */
    long[] recap, intro;
    /** o utilizador já saltou: não volta a aparecer nesse trecho */
    boolean recapDone, introDone;
    /** o trecho que o botão salta agora */
    long[] now;
    private float filled = 0;
    private final Path pill = new Path();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    SkipIntroButton(Context c, boolean tv) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        setText(Textos.t("Saltar abertura"));
        setTextSize(TypedValue.COMPLEX_UNIT_SP, tv ? 19 : 15);
        setTypeface(PlayerUi.font(c, 600));
        setIncludeFontPadding(false);
        setGravity(Gravity.CENTER);
        setPadding(Math.round(d * (tv ? 26 : 20)), 0, Math.round(d * (tv ? 22 : 17)), 0);
        setMinHeight(Math.round(d * (tv ? 52 : 44)));
        Glyph g = new Glyph(true, Color.WHITE);
        int s = Math.round(d * (tv ? 23 : 19));
        g.setBounds(0, 0, s, s);
        setCompoundDrawables(null, null, g, null);
        setCompoundDrawablePadding(Math.round(d * (tv ? 10 : 8)));
        setClickable(true);
        setFocusable(false);
        GradientDrawable b = new GradientDrawable();
        b.setCornerRadius(d * 40);
        b.setColor(0xD9101014);
        b.setStroke(Math.max(1, Math.round(d * 1.5f)), 0xE6FFFFFF);
        setBackground(b);
        setTextColor(Color.WHITE);
        paint.setColor(0x42FFFFFF);
        setVisibility(GONE);
    }

    @Override protected void onDraw(Canvas c) {
        if (filled > 0) {
            pill.reset();
            pill.addRoundRect(new RectF(0, 0, getWidth(), getHeight()), getHeight() / 2f, getHeight() / 2f, Path.Direction.CW);
            c.save();
            c.clipPath(pill);
            c.drawRect(0, 0, getWidth() * filled, getHeight(), paint);
            c.restore();
        }
        super.onDraw(c);
    }

    private static boolean inside(long[] r, long t) { return r != null && t >= r[0] && t < r[1] - 1500; }

    /** a cada tick: deve estar à vista neste momento? (até 1,5 s antes do fim do trecho) Põe também o texto certo e o que já passou */
    boolean wanted(long t) {
        long[] r = !recapDone && inside(recap, t) ? recap : !introDone && inside(intro, t) ? intro : null;
        if (r != null && r != now) setText(Textos.t(r == recap ? "Saltar resumo" : "Saltar abertura"));
        now = r;
        if (r != null) { filled = (t - r[0]) / (float) Math.max(1, r[1] - 1500 - r[0]); invalidate(); }
        return r != null;
    }

    /** salta o trecho à vista: devolve onde ele acaba */
    long take() { if (now == recap) recapDone = true; else introDone = true; return now[1]; }

    boolean isUp() { return getVisibility() == VISIBLE; }
}
