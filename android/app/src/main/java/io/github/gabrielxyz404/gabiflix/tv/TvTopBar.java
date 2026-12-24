package io.github.gabrielxyz404.gabiflix.tv;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;



/**
 * Os botões do topo da Início (Surpresa, Mais Tarde, Pesquisar, Atualizar, Perfil): pílulas de vidro, o nome abre ao selecionar.
 * Tudo desenhado por formas simples (sem desfoque ao vivo): leve no Fire TV.
 */
final class TvTopBar {
    private TvTopBar() {}

    static final int RED = 0xFFF2434D;   // o vermelho da marca: o único da TV

    interface Acoes { void surprise(); void later(); void search(); void update(); void account(); }

    /** botão redondo de 76 px (ícone desenhado); com o foco fica claro (preenchimento creme, ícone escuro) e abre o nome ao lado. Sem halos nem cores vivas: só uma cor lisa. */
    static View pill(Activity a, String icon, String label) {
        final int h = Ui.du(a, 76);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(Ui.du(a, 20), 0, Ui.du(a, 20), 0);
        box.setFocusable(true);
        box.setClickable(true);
        box.setContentDescription(label);
        StateListDrawable bg = new StateListDrawable();
        GradientDrawable on = Ui.round(0xFFF4F1EA, h / 2f);
        GradientDrawable off = Ui.round(0xB3101014, h / 2f); off.setStroke(Math.max(2, Ui.du(a, 2)), 0x4DFFFFFF);
        bg.addState(new int[]{android.R.attr.state_focused}, on);
        bg.addState(new int[]{}, off);
        box.setBackground(bg);
        final ServiceIcon ic = new ServiceIcon(a);
        ic.set(icon, 0xFFFFFFFF);
        box.addView(ic, new LinearLayout.LayoutParams(Ui.du(a, 36), Ui.du(a, 36)));
        final TextView t = Ui.textPx(a, label, 30, true, 0xFF0B0B0F);
        t.setVisibility(View.GONE);
        t.setPadding(Ui.du(a, 12), 0, Ui.du(a, 4), 0);
        box.addView(t);
        box.setOnFocusChangeListener((v, has) -> {
            t.setVisibility(has ? View.VISIBLE : View.GONE);
            ic.set(icon, has ? 0xFF0B0B0F : 0xFFFFFFFF);
            v.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(110).start();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, h);
        lp.leftMargin = Ui.du(a, 20); lp.rightMargin = 0;
        box.setLayoutParams(lp);
        return box;
    }
}
