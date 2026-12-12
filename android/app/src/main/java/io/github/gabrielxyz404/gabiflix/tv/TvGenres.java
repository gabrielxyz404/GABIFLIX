package io.github.gabrielxyz404.gabiflix.tv;

import io.github.gabrielxyz404.gabiflix.Idioma;
import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Filtro por género das grades Filmes e Séries da TV.
 * Cada título dos catálogos completos traz "g": [números] (tools/build-catalogs.mjs, GENRE_IDS); os números e os nomes são os mesmos do site (v-service.js)
 * e estão em tools/filtro-genero-test/generos.json (o teste GenresFixtureTest confere). Filtra-se aqui, na memória: não pede nada à rede.
 * Os dois blocos de baixo são a interface: {@link Bar} (título e botão ao lado) e a folha com os géneros.
 */
final class TvGenres {
    private TvGenres() {}

    /** o índice é o número gravado nos ficheiros; só se acrescenta ao fim (como GENRE_IDS no gerador) */
    static final String[] NAMES = {
            "Ação e aventura", "Animação", "Comédia", "Crime", "Documentário", "Drama", "Família", "Fantasia", "História", "Terror",
            "Música e musical", "Reality show", "Romance", "Ficção científica", "Desporto", "Thriller e mistério", "Guerra", "Western"};

    /** o nome do género na língua ativa (NAMES guarda o português: é a chave dos textos e a ordem dos números do catálogo) */
    static String nome(int g) { return Idioma.t(NAMES[g]); }

    // ---------- lógica (sem ecrã, testada na JVM) ----------

    /** quantos títulos tem cada género (o índice é o número do género) */
    static int[] counts(List<JSONObject> list) {
        int[] c = new int[NAMES.length];
        for (JSONObject m : list) {
            JSONArray g = m.optJSONArray("g");
            if (g == null) continue;
            for (int i = 0; i < g.length(); i++) { int k = g.optInt(i, -1); if (k >= 0 && k < c.length) c[k]++; }
        }
        return c;
    }

    static boolean has(JSONObject m, int genre) {
        JSONArray g = m.optJSONArray("g");
        if (g == null) return false;
        for (int i = 0; i < g.length(); i++) if (g.optInt(i, -1) == genre) return true;
        return false;
    }

    static List<JSONObject> filter(List<JSONObject> list, int genre) {
        List<JSONObject> out = new ArrayList<>();
        for (JSONObject m : list) if (has(m, genre)) out.add(m);
        return out;
    }

    /** os géneros que existem nesta lista, por ordem alfabética (a mesma ordem em todos os serviços) */
    static List<Integer> present(int[] counts) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < counts.length; i++) if (counts[i] > 0) out.add(i);
        final Collator col = Collator.getInstance(Idioma.locale());
        Collections.sort(out, (a, b) -> col.compare(nome(a), nome(b)));
        return out;
    }

    // ---------- desenho: setas e visto que mudam de cor com o foco ----------

    private static final class Glyph extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean check;
        private final int idle;
        private boolean focused;
        Glyph(boolean check, int idle, float strokePx) {
            this.check = check; this.idle = idle;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(strokePx); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(idle);
        }
        @Override public boolean isStateful() { return true; }
        @Override protected boolean onStateChange(int[] s) {
            boolean f = false;
            for (int a : s) if (a == android.R.attr.state_focused) f = true;
            if (f == focused) return false;
            focused = f; p.setColor(f ? 0xFF000000 : idle); invalidateSelf(); return true;
        }
        @Override public void draw(Canvas c) {
            Rect b = getBounds(); float w = b.width(), h = b.height(); Path path = new Path();
            if (check) { path.moveTo(b.left + w * 0.08f, b.top + h * 0.55f); path.lineTo(b.left + w * 0.38f, b.top + h * 0.85f); path.lineTo(b.left + w * 0.92f, b.top + h * 0.18f); }
            else { path.moveTo(b.left + w * 0.1f, b.top + h * 0.32f); path.lineTo(b.left + w * 0.5f, b.top + h * 0.72f); path.lineTo(b.left + w * 0.9f, b.top + h * 0.32f); }
            c.drawPath(path, p);
        }
        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    // ---------- o título da grade e o botão ao lado ----------

    interface Listener { void onFilter(int genre, List<JSONObject> list); }

    static final class Bar {
        final LinearLayout view;
        final TextView pill;
        private final TextView title;
        private final Activity a;
        private final String allTitle;
        private final int accent;
        private final Listener listener;
        private List<JSONObject> all = new ArrayList<>();
        private int[] counts = new int[NAMES.length];
        private List<Integer> present = new ArrayList<>();
        private int sel = -1;
        private Dialog sheet;

        Bar(Activity a, String allTitle, int accent, int padDp, Listener l) {
            this.a = a; this.allTitle = Idioma.t(allTitle); this.accent = accent; this.listener = l;
            view = new LinearLayout(a);
            view.setOrientation(LinearLayout.HORIZONTAL);
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setPadding(Ui.dp(a, padDp), Ui.dp(a, 4), Ui.dp(a, padDp), Ui.dp(a, 4));
            title = Ui.text(a, allTitle, 17, true, Ui.TEXT);
            TvHomeActivity.outfit(title, 600);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            view.addView(title, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            pill = Ui.pill(a, Idioma.t("Género"));
            pill.setTextSize(15);
            TvHomeActivity.outfit(pill, 600);
            pill.setPadding(Ui.dp(a, 18), Ui.dp(a, 8), Ui.dp(a, 14), Ui.dp(a, 8));
            pill.setSingleLine(true);
            pill.setEllipsize(TextUtils.TruncateAt.END);
            pill.setMaxWidth(Ui.dp(a, 260));
            Glyph g = new Glyph(false, 0xFFFFFFFF, Ui.dp(a, 2));
            g.setBounds(0, 0, Ui.dp(a, 13), Ui.dp(a, 13));
            pill.setCompoundDrawablesRelative(null, null, g, null);
            pill.setCompoundDrawablePadding(Ui.dp(a, 8));
            pill.setVisibility(View.INVISIBLE);   // ocupa o sítio desde o início (a grade não mexe quando os géneros chegam), mas só se vê e só tem foco quando há géneros
            pill.setOnClickListener(v -> openSheet());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = Ui.dp(a, 16);
            view.addView(pill, lp);
            paintPill();
        }

        boolean visible() { return pill.getVisibility() == View.VISIBLE; }
        int selected() { return sel; }

        /**
         * A lista completa chegou. Sem géneros nos ficheiros o botão não aparece. Se havia uma escolha guardada (ao voltar de uma ficha) e ainda existe,
         * aplica-a (avisa o ouvinte) e devolve true; senão devolve false e a grade mostra a lista completa.
         */
        boolean setData(List<JSONObject> list, int saved) {
            all = list; counts = counts(list); present = present(counts);
            if (present.isEmpty()) { pill.setVisibility(View.INVISIBLE); return false; }
            pill.setVisibility(View.VISIBLE);
            if (saved >= 0 && saved < counts.length && counts[saved] > 0) { select(saved); return true; }
            sel = -1; paintPill();
            return false;
        }

        void select(int g) {
            sel = g;
            title.setText(g < 0 ? allTitle : allTitle + " › " + nome(g));
            pill.setText(g < 0 ? Idioma.t("Género") : nome(g));
            paintPill();
            if (listener != null) listener.onFilter(g, g < 0 ? all : filter(all, g));
        }

        private void paintPill() {
            StateListDrawable s = new StateListDrawable();
            s.addState(new int[]{android.R.attr.state_focused}, Ui.round(0xFFFFFFFF, Ui.dp(a, 26)));
            GradientDrawable idle = Ui.round(0x40FFFFFF, Ui.dp(a, 26));
            if (sel >= 0) idle.setStroke(Ui.dp(a, 2), accent);
            s.addState(new int[]{}, idle);
            pill.setBackground(s);
            pill.setContentDescription(sel < 0 ? Idioma.t("Filtrar por género") : Idioma.t("Filtrar por género: {0}", nome(sel)));
        }

        // ---------- a folha com os géneros ----------
        void openSheet() {
            if (sheet != null && sheet.isShowing()) return;
            final Dialog d = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
            sheet = d;
            FrameLayout dim = new FrameLayout(a);
            dim.setBackgroundColor(0xCC000000);

            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(Ui.dp(a, 26), Ui.dp(a, 22), Ui.dp(a, 26), Ui.dp(a, 18));
            card.setBackground(Ui.round(0xFF16161A, Ui.dp(a, 22)));
            TextView head = Ui.text(a, Idioma.t("Género"), 22, false, Ui.TEXT);
            TvHomeActivity.outfit(head, 600);
            head.setPadding(Ui.dp(a, 4), 0, 0, Ui.dp(a, 12));
            card.addView(head);

            ScrollView sv = new ScrollView(a);
            sv.setVerticalScrollBarEnabled(false);
            sv.setFillViewport(false);
            LinearLayout list = new LinearLayout(a);
            list.setOrientation(LinearLayout.VERTICAL);
            sv.addView(list, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            View first = null, current = null;
            List<Integer> rows = new ArrayList<>();
            rows.add(-1);
            rows.addAll(present);
            for (int g : rows) {
                TextView b = row(g);
                list.addView(b, rowParams());
                if (first == null) first = b;
                if (g == sel) current = b;
            }
            int heightPx = Math.min((int) (a.getResources().getDisplayMetrics().heightPixels * 0.88f), Ui.dp(a, 22 + 18 + 44 + 56 * rows.size()));
            card.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            dim.addView(card, new FrameLayout.LayoutParams(Ui.dp(a, 440), heightPx, Gravity.CENTER));
            d.setContentView(dim);
            d.setOnDismissListener(x -> { sheet = null; pill.requestFocus(); });
            final View focusFirst = current != null ? current : first;
            dim.setAlpha(0f);
            card.setScaleX(0.94f);
            card.setScaleY(0.94f);
            d.setOnShowListener(x -> {
                dim.animate().alpha(1f).setDuration(160).start();
                card.animate().scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(new DecelerateInterpolator()).start();
                if (focusFirst != null) focusFirst.requestFocus();
            });
            d.show();
        }

        private LinearLayout.LayoutParams rowParams() {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Ui.dp(a, 8);
            return lp;
        }

        /** uma linha: o nome, quantos títulos tem e, se for a escolhida, o visto */
        private TextView row(final int g) {
            String name = g < 0 ? allTitle : nome(g);
            int n = g < 0 ? all.size() : counts[g];
            SpannableStringBuilder sb = new SpannableStringBuilder(name);
            int from = sb.length();
            sb.append("   ").append(String.valueOf(n));
            sb.setSpan(new RelativeSizeSpan(0.78f), from, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            TextView b = Ui.pill(a, "");
            b.setText(sb);
            TvHomeActivity.outfit(b, g == sel ? 700 : 500);
            b.setSingleLine(true);
            b.setEllipsize(TextUtils.TruncateAt.END);
            b.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{0xFF000000, g == sel ? 0xFFFFFFFF : 0xE6FFFFFF}));
            if (g == sel) {
                Glyph ck = new Glyph(true, accent, Ui.dp(a, 2.4f));
                ck.setBounds(0, 0, Ui.dp(a, 18), Ui.dp(a, 18));
                b.setCompoundDrawablesRelative(null, null, ck, null);
            }
            b.setContentDescription(name + ", " + Idioma.n("{0} título", "{0} títulos", n) + (g == sel ? ", " + Idioma.t("escolhido") : ""));
            b.setOnClickListener(v -> { if (sheet != null) sheet.dismiss(); if (g != sel) select(g); });
            return b;
        }
    }
}
