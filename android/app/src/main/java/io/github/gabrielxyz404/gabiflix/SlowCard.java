package io.github.gabrielxyz404.gabiflix;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Aviso «Esta fonte está lenta» (canto de cima à direita), no mesmo estilo do cartão do próximo episódio: título e dois botões, «Trocar para uma mais leve»
 * (ou «Escolher outra fonte») e «Continuar». Na TV o foco é gerido à mão (sel: 0 = Continuar, 1 = Trocar): o player só manda as teclas para onKey enquanto o
 * cartão está à vista (OK = botão selecionado, esquerda/direita trocam, Voltar = Continuar); escondido, não rouba nenhuma tecla. Só vistas simples.
 */
final class SlowCard extends FrameLayout {
    interface Listener { void onSwap(); void onKeep(); }

    private final TextView head, bKeep, bSwap;
    private final boolean tv;
    private int sel = 1;
    private Listener listener;

    SlowCard(Context c, boolean tv) {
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

        head = label(c, SlowSource.TITLE, tv ? 22 : 16, true);
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        bKeep = button(c, SlowSource.BTN_KEEP);
        bSwap = button(c, SlowSource.BTN_LIGHTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(c, tv ? 52 : 44), 1f);
        lp.rightMargin = dp(c, 10);
        row.addView(bKeep, lp);
        row.addView(bSwap, new LinearLayout.LayoutParams(0, dp(c, tv ? 52 : 44), 2f));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = dp(c, 14);
        box.addView(head);
        box.addView(row, rp);
        addView(box, new FrameLayout.LayoutParams(dp(c, tv ? 520 : 330), -2));
        bKeep.setOnClickListener(v -> { if (listener != null) listener.onKeep(); });
        bSwap.setOnClickListener(v -> { if (listener != null) listener.onSwap(); });
        paint();
    }

    private static int dp(Context c, int v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    private static TextView label(Context c, String s, int sp, boolean bold) {
        TextView t = new TextView(c);
        t.setText(Textos.t(s));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(Color.WHITE);
        t.setTypeface(bold ? PlayerUi.font(c, 600) : PlayerUi.font(c, 500));
        t.setIncludeFontPadding(false);
        return t;
    }

    private TextView button(Context c, String s) {
        TextView t = label(c, s, tv ? 18 : 14, true);
        t.setGravity(Gravity.CENTER);
        t.setClickable(true);
        return t;
    }

    void setListener(Listener l) { listener = l; }

    /** o texto do botão de trocar: «Trocar para uma mais leve» ou «Escolher outra fonte» */
    void setSwapText(String s) { bSwap.setText(Textos.t(s)); }

    String swapText() { return String.valueOf(bSwap.getText()); }

    boolean isUp() { return getVisibility() == VISIBLE; }

    void show() { sel = 1; paint(); setVisibility(VISIBLE); }

    void hide() { setVisibility(GONE); }

    private void paint() {
        for (int i = 0; i < 2; i++) {
            TextView t = i == 0 ? bKeep : bSwap;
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
                if (down && repeat == 0 && listener != null) { if (sel == 0) listener.onKeep(); else listener.onSwap(); }
                return true;
            case android.view.KeyEvent.KEYCODE_BACK:
            case android.view.KeyEvent.KEYCODE_ESCAPE:
                if (down && repeat == 0 && listener != null) listener.onKeep();
                return true;
            default:
                return false;   // cima/baixo, volume, play/pausa... seguem o caminho normal do player
        }
    }
}
