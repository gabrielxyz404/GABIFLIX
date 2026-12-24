package io.github.gabrielxyz404.gabiflix.tv;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Peças da entrada e das Definições (medidas em px do desenho de 1080p): o foco é o mesmo nas duas (fundo creme, letra escura e aro branco). */
final class TvPecas {
    private TvPecas() {}

    static final int CREME = 0xFFF6F4EE, ESCURO = 0xFF0B0B0F, SEC = 0xFFB9B9C2, NOITE = 0xFF07070A, ERRO = 0xFFFF8A80;

    /** fundo de uma peça selecionável: com o foco, aro branco (por fora), um fio escuro e o fundo creme */
    static Drawable foco(Context c, int off, float raio) {
        int r = Ui.du(c, raio), branco = Math.max(3, Ui.du(c, 5)), fio = Math.max(2, Ui.du(c, 4));
        LayerDrawable on = new LayerDrawable(new Drawable[]{Ui.round(0xFFFFFFFF, r), Ui.round(NOITE, r - branco / 2f), Ui.round(CREME, r - branco)});
        on.setLayerInset(1, branco, branco, branco, branco);
        on.setLayerInset(2, branco + fio, branco + fio, branco + fio, branco + fio);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, on);
        s.addState(new int[]{}, Ui.round(off, r));
        return s;
    }

    /** cor que segue o foco (o texto de dentro usa duplicateParentState) */
    static ColorStateList cor(int off, int on) {
        return new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{on, off});
    }

    static TextView txt(Context c, String s, float px, boolean semi, int color) {
        return Ui.textPx(c, s, px, semi, color);
    }

    static TextView titulo(Context c, String s, float px) {
        TextView t = Ui.textPx(c, s, px, true, 0xFFFFFFFF);
        t.setTypeface(Ui.interXBold(c));
        t.setLetterSpacing(-0.02f);
        return t;
    }

    /** «FramePlay» com o «Play» a vermelho */
    static TextView marca(Context c, float px) {
        TextView logo = titulo(c, "FramePlay", px);
        SpannableString ls = new SpannableString("FramePlay");
        ls.setSpan(new ForegroundColorSpan(TvTopBar.RED), 5, 9, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        logo.setText(ls);
        return logo;
    }

    /** botão com o texto ao centro */
    static TextView botao(Context c, String label) {
        TextView t = Ui.textPx(c, label, 32, true, 0xFFFFFFFF);
        t.setTextColor(cor(0xFFFFFFFF, ESCURO));
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setBackground(foco(c, 0xFF1F1F27, 18));
        t.setFocusable(true);
        t.setClickable(true);
        return t;
    }

    /** texto dentro de uma linha selecionável */
    static TextView dentro(Context c, String s, float px, boolean semi, int off, int on) {
        TextView t = Ui.textPx(c, s, px, semi, off);
        t.setTextColor(cor(off, on));
        t.setDuplicateParentStateEnabled(true);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    /** põe a vista num ponto do desenho (x, y, largura, altura em px de 1080p; 0 = a do conteúdo) */
    static <V extends View> V em(FrameLayout pai, V v, float x, float y, float w, float h) {
        Context c = pai.getContext();
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w > 0 ? Ui.du(c, w) : ViewGroup.LayoutParams.WRAP_CONTENT, h > 0 ? Ui.du(c, h) : ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Ui.du(c, x);
        lp.topMargin = Ui.du(c, y);
        pai.addView(v, lp);
        return v;
    }

    /** liga as setas cima/baixo de uma lista de linhas; nas pontas e para os lados o foco fica onde está */
    static void coluna(View... v) {
        for (View x : v) if (x.getId() == View.NO_ID) x.setId(View.generateViewId());
        for (int i = 0; i < v.length; i++) {
            v[i].setNextFocusUpId(v[Math.max(0, i - 1)].getId());
            v[i].setNextFocusDownId(v[Math.min(v.length - 1, i + 1)].getId());
            v[i].setNextFocusLeftId(v[i].getId());
            v[i].setNextFocusRightId(v[i].getId());
        }
    }

    /** escolha numa lista curta (línguas, confirmações): botões grandes, Voltar fecha */
    static void escolha(Activity a, String title, String subtitle, String[] labels, final Runnable[] acts, final int focus) {
        if (a.isFinishing() || a.isDestroyed()) return;
        final Dialog d = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        FrameLayout dim = new FrameLayout(a);
        dim.setBackgroundColor(0xE0000000);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.du(a, 44), Ui.du(a, 36), Ui.du(a, 44), Ui.du(a, 28));
        card.setBackground(Ui.round(0xFF16161A, Ui.du(a, 32)));
        TextView t = txt(a, title, 40, true, 0xFFFFFFFF);
        card.addView(t);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView s = txt(a, subtitle, 28, false, SEC);
            s.setPadding(0, Ui.du(a, 10), 0, 0);
            card.addView(s);
        }
        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, Ui.du(a, 14), 0, 0);
        final View[] btn = new View[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final Runnable act = acts[i];
            TextView b = botao(a, labels[i]);
            b.setOnClickListener(v -> { d.dismiss(); if (act != null) act.run(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.du(a, 80));
            lp.bottomMargin = Ui.du(a, 8);
            list.addView(b, lp);
            btn[i] = b;
        }
        coluna(btn);
        sv.addView(list);
        card.addView(sv);
        dim.addView(card, new FrameLayout.LayoutParams(Ui.du(a, 820), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        d.setContentView(dim);
        d.setOnShowListener(x -> btn[Math.max(0, Math.min(focus, btn.length - 1))].requestFocus());
        d.show();
    }
}
