package io.github.gabrielxyz404.gabiflix.tv;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;



/**
 * Os botões do topo da Início (Mais Tarde, Pesquisar, Atualizar, Perfil): pílulas de vidro, o nome abre ao selecionar.
 * Tudo desenhado por formas simples (sem desfoque ao vivo): leve no Fire TV.
 */
final class TvTopBar {
    private TvTopBar() {}

    static final int RED = 0xFFE50914;

    interface Acoes { void later(); void search(); void update(); void settings(); void account(); }

    static View pill(Activity a, String icon, String label) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(Ui.dp(a, 11), 0, Ui.dp(a, 11), 0);
        box.setFocusable(true);
        box.setClickable(true);
        box.setContentDescription(label);
        StateListDrawable bg = new StateListDrawable();
        GradientDrawable halo = new GradientDrawable(); halo.setCornerRadius(Ui.dp(a, 30)); halo.setColor(0x33E50914);
        GradientDrawable on = Ui.round(RED, Ui.dp(a, 24)); on.setStroke(Ui.dp(a, 1), 0xCCFFFFFF);
        LayerDrawable lon = new LayerDrawable(new android.graphics.drawable.Drawable[]{halo, on});
        lon.setLayerInset(1, Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4));
        GradientDrawable off = Ui.round(0xB3101014, Ui.dp(a, 24)); off.setStroke(Ui.dp(a, 1), 0x40FFFFFF);
        LayerDrawable loff = new LayerDrawable(new android.graphics.drawable.Drawable[]{new GradientDrawable(), off});
        loff.setLayerInset(1, Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4));
        bg.addState(new int[]{android.R.attr.state_focused}, lon);
        bg.addState(new int[]{}, loff);
        box.setBackground(bg);
        ServiceIcon ic = new ServiceIcon(a);
        ic.set(icon, 0xFFFFFFFF);
        box.addView(ic, new LinearLayout.LayoutParams(Ui.dp(a, 24), Ui.dp(a, 24)));
        TextView t = Ui.text(a, label, 15, true, Ui.TEXT);
        TvHomeActivity.outfit(t, 600);
        t.setVisibility(View.GONE);
        t.setPadding(Ui.dp(a, 8), 0, Ui.dp(a, 4), 0);
        box.addView(t);
        box.setOnFocusChangeListener((v, has) -> {
            t.setVisibility(has ? View.VISIBLE : View.GONE);
            v.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(140).start();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(a, 52));
        lp.leftMargin = Ui.dp(a, 6); lp.rightMargin = Ui.dp(a, 6);
        box.setLayoutParams(lp);
        return box;
    }
}
