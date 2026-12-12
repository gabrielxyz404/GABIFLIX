package io.github.gabrielxyz404.gabiflix;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Cartão "Próximo episódio em 10 s" (canto de baixo à direita), com Cancelar e Ver agora. Na TV o foco é gerido à mão (sel: 0 = Cancelar,
 * 1 = Ver agora): o player manda as teclas para onKey (OK = botão selecionado, esquerda/direita trocam, Voltar = cancelar). Só vistas simples:
 * nada de animação contínua nem imagens, para não pesar na Fire TV.
 */
final class NextUpCard extends FrameLayout {
    interface Listener { void onWatchNow(); void onCancel(); }

    private final TextView head, episode, bCancel, bNow;
    private final boolean tv;
    private int sel = 1;
    private Listener listener;

    NextUpCard(Context c, boolean tv) {
        super(c);
        this.tv = tv;
        setVisibility(GONE);
        setFocusable(false);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = dp(c, tv ? 22 : 16);
        box.setPadding(p, p, p, p);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xE6141416);
        bg.setCornerRadius(dp(c, 16));
        bg.setStroke(dp(c, 1), 0x33FFFFFF);
        box.setBackground(bg);

        head = label(c, Idioma.t("Próximo episódio em {0} s", 10), tv ? 20 : 15, false);
        head.setTextColor(0xFFE50914);
        episode = label(c, "", tv ? 24 : 17, true);
        episode.setMaxLines(2);
        episode.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(-2, -2);
        ep.topMargin = dp(c, 4);

        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        bCancel = button(c, Idioma.t("Cancelar"));
        bNow = button(c, Idioma.t("▶  Ver agora"));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(c, tv ? 52 : 44), 1f);
        lp.rightMargin = dp(c, 10);
        row.addView(bCancel, lp);
        row.addView(bNow, new LinearLayout.LayoutParams(0, dp(c, tv ? 52 : 44), 1f));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = dp(c, 14);

        box.addView(head);
        box.addView(episode, ep);
        box.addView(row, rp);
        addView(box, new FrameLayout.LayoutParams(dp(c, tv ? 420 : 300), -2));
        bCancel.setOnClickListener(v -> { if (listener != null) listener.onCancel(); });
        bNow.setOnClickListener(v -> { if (listener != null) listener.onWatchNow(); });
        paint();
    }

    private static int dp(Context c, int v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    private static TextView label(Context c, String s, int sp, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(Color.WHITE);
        t.setTypeface(bold ? PlayerUi.font(c, 600) : PlayerUi.font(c, 500));
        t.setIncludeFontPadding(false);
        return t;
    }

    private TextView button(Context c, String s) {
        TextView t = label(c, s, tv ? 19 : 15, true);
        t.setGravity(Gravity.CENTER);
        t.setClickable(true);
        return t;
    }

    void setListener(Listener l) { listener = l; }

    void setEpisode(String s) { episode.setText(s); }

    /** texto de cima: o tempo que falta, ou outra frase (quando é preciso escolher a fonte) */
    void setHead(String s) { head.setText(s); }

    boolean isUp() { return getVisibility() == VISIBLE; }

    void show() { sel = 1; paint(); setVisibility(VISIBLE); }

    void hide() { setVisibility(GONE); }

    private void paint() {
        for (int i = 0; i < 2; i++) {
            TextView t = i == 0 ? bCancel : bNow;
            GradientDrawable d = new GradientDrawable();
            d.setCornerRadius(dp(getContext(), 12));
            boolean on = tv && sel == i;
            d.setColor(i == 1 ? (on ? 0xFFFFFFFF : 0xFFE50914) : (on ? 0xFFFFFFFF : 0x33FFFFFF));
            t.setTextColor(on ? 0xFF000000 : Color.WHITE);
            t.setBackground(d);
        }
    }

    /** teclas do controle remoto enquanto o cartão está à vista; true = a tecla foi usada */
    boolean onKey(int keyCode, boolean down, int repeat) {
        switch (keyCode) {
            case android.view.KeyEvent.KEYCODE_DPAD_LEFT:
                if (down) { sel = 0; paint(); }
                return true;
            case android.view.KeyEvent.KEYCODE_DPAD_RIGHT:
                if (down) { sel = 1; paint(); }
                return true;
            case android.view.KeyEvent.KEYCODE_DPAD_CENTER:
            case android.view.KeyEvent.KEYCODE_ENTER:
            case android.view.KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (down && repeat == 0 && listener != null) { if (sel == 0) listener.onCancel(); else listener.onWatchNow(); }
                return true;
            case android.view.KeyEvent.KEYCODE_BACK:
            case android.view.KeyEvent.KEYCODE_ESCAPE:
                if (down && repeat == 0 && listener != null) listener.onCancel();
                return true;
            default:
                return false;   // cima/baixo, volume, play/pausa... seguem o caminho normal do player
        }
    }
}
