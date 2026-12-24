package io.github.gabrielxyz404.gabiflix.tv;

import android.app.Activity;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;



/** Os botões do topo da Início (Pesquisar, Mais Tarde, Surpresa, o perfil) e o vermelho da marca. Só formas simples: leve no Fire TV. */
final class TvTopBar {
    private TvTopBar() {}

    static final int RED = 0xFFF2434D;   // o vermelho da marca: o único da TV

    /** botão do topo: ícone e nome sempre à vista, sem caixa; com o foco fica creme, com a letra escura */
    static View button(Activity a, String icon, String label) {
        final int h = Ui.du(a, 68);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(Ui.du(a, 22), 0, Ui.du(a, 22), 0);
        box.setFocusable(true);
        box.setClickable(true);
        box.setContentDescription(label);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, Ui.round(0xFFF4F1EA, h / 2f));
        bg.addState(new int[]{}, Ui.round(0x00000000, h / 2f));
        box.setBackground(bg);
        final ServiceIcon ic = new ServiceIcon(a);
        ic.set(icon, 0xFFFFFFFF);
        box.addView(ic, new LinearLayout.LayoutParams(Ui.du(a, 30), Ui.du(a, 30)));
        final TextView t = Ui.textPx(a, label, 28, true, 0xFFFFFFFF);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setMaxWidth(Ui.du(a, 260));
        t.setPadding(Ui.du(a, 12), 0, 0, 0);
        t.setShadowLayer(8f, 0f, 2f, 0x99000000);
        box.addView(t);
        box.setOnFocusChangeListener((v, has) -> {
            ic.set(icon, has ? 0xFF0B0B0F : 0xFFFFFFFF);
            t.setTextColor(has ? 0xFF0B0B0F : 0xFFFFFFFF);
            if (has) t.setShadowLayer(0f, 0f, 0f, 0); else t.setShadowLayer(8f, 0f, 2f, 0x99000000);
            v.animate().scaleX(has ? 1.05f : 1f).scaleY(has ? 1.05f : 1f).setDuration(110).start();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, h);
        lp.leftMargin = Ui.du(a, 8);
        box.setLayoutParams(lp);
        return box;
    }
}
