package io.github.gabrielxyz404.gabiflix;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

/**
 * Botão «Saltar abertura» (canto de baixo à direita, acima da barra), à vista enquanto a abertura toca. Mesmo estilo do «Ver agora» do cartão
 * do próximo episódio. Na TV aparece já selecionado (branco): o OK salta, sem abrir os controlos. Só uma vista simples, sem animação.
 */
final class SkipIntroButton extends TextView {
    private final boolean tv;
    /** {início, fim} do resumo e da abertura deste episódio (ms); null = não há ou não se sabe */
    long[] recap, intro;
    /** o utilizador já saltou: não volta a aparecer nesse trecho */
    boolean recapDone, introDone;
    /** o trecho que o botão salta agora */
    long[] now;

    SkipIntroButton(Context c, boolean tv) {
        super(c);
        this.tv = tv;
        setText(Textos.t("Saltar abertura  ⏭"));
        setTextSize(TypedValue.COMPLEX_UNIT_SP, tv ? 19 : 15);
        setTypeface(PlayerUi.font(c, 600));
        setIncludeFontPadding(false);
        setGravity(Gravity.CENTER);
        int h = Math.round(c.getResources().getDisplayMetrics().density * (tv ? 22 : 18));
        int v = Math.round(c.getResources().getDisplayMetrics().density * (tv ? 14 : 11));
        setPadding(h, v, h, v);
        setClickable(true);
        setFocusable(false);
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(c.getResources().getDisplayMetrics().density * 12);
        d.setColor(tv ? 0xFFFFFFFF : 0xE6141416);
        d.setStroke(Math.round(c.getResources().getDisplayMetrics().density), tv ? 0xFFFFFFFF : 0x66FFFFFF);
        setBackground(d);
        setTextColor(tv ? 0xFF000000 : Color.WHITE);
        setVisibility(GONE);
    }

    private static boolean inside(long[] r, long t) { return r != null && t >= r[0] && t < r[1] - 1500; }

    /** a cada tick: deve estar à vista neste momento? (até 1,5 s antes do fim do trecho) Põe também o texto certo */
    boolean wanted(long t) {
        long[] r = !recapDone && inside(recap, t) ? recap : !introDone && inside(intro, t) ? intro : null;
        if (r != null && r != now) setText(Textos.t(r == recap ? "Saltar resumo  ⏭" : "Saltar abertura  ⏭"));
        now = r;
        return r != null;
    }

    /** salta o trecho à vista: devolve onde ele acaba */
    long take() { if (now == recap) recapDone = true; else introDone = true; return now[1]; }

    boolean isUp() { return getVisibility() == VISIBLE; }
}
