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
    /** {início, fim} da abertura deste episódio (ms) */
    long[] range;
    /** o utilizador saltou ou fechou: não volta a aparecer nesta abertura */
    boolean done;

    SkipIntroButton(Context c, boolean tv) {
        super(c);
        this.tv = tv;
        setText("Saltar abertura  ⏭");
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

    /** a cada tick: deve estar à vista neste momento? (até 1,5 s antes do fim da abertura) */
    boolean wanted(long t) { return range != null && !done && t >= range[0] && t < range[1] - 1500; }

    boolean isUp() { return getVisibility() == VISIBLE; }
}
