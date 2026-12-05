package io.github.gabrielxyz404.gabiflix.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Os botões do topo da Início (Mais Tarde, Pesquisar, Atualizar, Perfil) em 3 formas, escolhidas por Dbg.botoes:
 * A = pílulas de vidro (o nome abre ao selecionar), B = um só botão ☰ que abre um painel pela direita, C = barra lateral compacta à esquerda.
 * Tudo desenhado por formas simples (sem desfoque ao vivo): leve no Fire TV.
 */
final class TvTopBar {
    private TvTopBar() {}

    static final int RED = 0xFFE50914;

    interface Acoes { void later(); void search(); void update(); void account(); }

    // ---------- A: pílulas de vidro ----------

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

    // ---------- B: ☰ e painel pela direita ----------

    static View menuButton(Activity a) {
        View b = pill(a, "menu", "Menu");
        return b;
    }

    static void openPanel(Activity a, Acoes acts) {
        Dialog d = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        FrameLayout dim = new FrameLayout(a);
        dim.setBackgroundColor(0xA6000000);
        LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(a, 28), Ui.dp(a, 28), Ui.dp(a, 28), Ui.dp(a, 24));
        float r = Ui.dp(a, 26);
        GradientDrawable pbg = new GradientDrawable(); pbg.setColor(0xFF111116); pbg.setCornerRadii(new float[]{r, r, 0, 0, 0, 0, r, r}); pbg.setStroke(Ui.dp(a, 1), 0x26FFFFFF);
        panel.setBackground(pbg);
        boolean logged = Stremio.loggedIn(a);
        String email = logged ? Stremio.email(a) : null;
        String name = email != null ? email.split("@")[0] : "Visitante";
        // cabeçalho da conta: avatar num anel vermelho, nome e email
        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView av = Ui.text(a, name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(), 30, true, Ui.TEXT);
        TvHomeActivity.outfit(av, 700);
        av.setGravity(Gravity.CENTER);
        GradientDrawable ring = new GradientDrawable(); ring.setShape(GradientDrawable.OVAL); ring.setColor(0xFF2A2A32); ring.setStroke(Ui.dp(a, 4), RED);
        av.setBackground(ring);
        head.addView(av, new LinearLayout.LayoutParams(Ui.dp(a, 76), Ui.dp(a, 76)));
        LinearLayout who = new LinearLayout(a);
        who.setOrientation(LinearLayout.VERTICAL);
        who.setPadding(Ui.dp(a, 18), 0, 0, 0);
        TextView n = Ui.text(a, name, 22, true, Ui.TEXT); TvHomeActivity.outfit(n, 700);
        TextView e = Ui.text(a, logged ? email : "Sem conta iniciada", 14, false, Ui.MUTED); TvHomeActivity.outfit(e, 400);
        who.addView(n); who.addView(e);
        head.addView(who);
        panel.addView(head);
        // contadores
        LinearLayout cnt = new LinearLayout(a);
        cnt.setOrientation(LinearLayout.HORIZONTAL);
        cnt.setPadding(0, Ui.dp(a, 18), 0, Ui.dp(a, 14));
        TextView c1 = counter(a, "—", "Mais Tarde"), c2 = counter(a, "—", "A continuar");
        cnt.addView(c1, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        cnt.addView(c2, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        panel.addView(cnt);
        if (logged) Net.async(() -> {
            int later = 0, cont = 0;
            for (JSONObject it : Stremio.library(a, false).values()) {
                if (it.optBoolean("removed") && !it.optBoolean("temp")) continue;
                JSONObject st = it.optJSONObject("state");
                if (st != null && st.optLong("timeOffset") > 0) cont++; else later++;
            }
            return new int[]{later, cont};
        }, (v, err) -> { if (v != null) { setCounter(c1, String.valueOf(v[0])); setCounter(c2, String.valueOf(v[1])); } });
        View first = null;
        String[][] rows = {{"later", "Mais Tarde"}, {"search", "Pesquisar"}, {"refresh", "Atualizar"}, {"gear", "Definições"}, {"puzzle", "Addons"}};
        for (String[] rw : rows) {
            View row = panelRow(a, rw[0], rw[1], false);
            final String id = rw[1];
            row.setOnClickListener(v -> {
                d.dismiss();
                switch (id) {
                    case "Mais Tarde": acts.later(); break;
                    case "Pesquisar": acts.search(); break;
                    case "Atualizar": acts.update(); break;
                    case "Definições": settings(a); break;
                    default: addons(a);
                }
            });
            panel.addView(row);
            if (first == null) first = row;
        }
        View spacer = new View(a);
        panel.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1f));
        View out = panelRow(a, "account", logged ? "Terminar sessão" : "Iniciar sessão", true);
        out.setOnClickListener(v -> { d.dismiss(); acts.account(); });
        panel.addView(out);
        dim.addView(panel, new FrameLayout.LayoutParams(Ui.dp(a, 440), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));
        d.setContentView(dim);
        panel.setTranslationX(Ui.dp(a, 440));
        dim.setAlpha(0f);
        final View f0 = first;
        d.setOnShowListener(x -> {
            dim.animate().alpha(1f).setDuration(160).start();
            panel.animate().translationX(0).setDuration(220).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
            if (f0 != null) f0.requestFocus();
        });
        d.show();
    }

    private static TextView counter(Activity a, String n, String label) {
        TextView t = Ui.text(a, n + "\n" + label, 13, false, Ui.MUTED);
        TvHomeActivity.outfit(t, 400);
        t.setTag(label);
        setCounter(t, n);
        return t;
    }

    private static void setCounter(TextView t, String n) {
        android.text.SpannableString s = new android.text.SpannableString(n + "\n" + t.getTag());
        s.setSpan(new android.text.style.RelativeSizeSpan(2.0f), 0, n.length(), 0);
        s.setSpan(new android.text.style.ForegroundColorSpan(Ui.TEXT), 0, n.length(), 0);
        t.setText(s);
    }

    private static View panelRow(Activity a, String icon, String label, boolean danger) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), 0);
        row.setFocusable(true);
        row.setClickable(true);
        StateListDrawable bg = new StateListDrawable();
        GradientDrawable on = Ui.round(danger ? 0xFF3A1014 : RED, Ui.dp(a, 16)); on.setStroke(Ui.dp(a, 2), 0xFFFFFFFF);
        bg.addState(new int[]{android.R.attr.state_focused}, on);
        bg.addState(new int[]{}, Ui.round(0xFF1B1B22, Ui.dp(a, 16)));
        row.setBackground(bg);
        ServiceIcon ic = new ServiceIcon(a);
        ic.set(icon, danger ? 0xFFFF6B6B : 0xFFFFFFFF);
        row.addView(ic, new LinearLayout.LayoutParams(Ui.dp(a, 26), Ui.dp(a, 26)));
        TextView t = Ui.text(a, label, 18, true, danger ? 0xFFFF6B6B : Ui.TEXT);
        TvHomeActivity.outfit(t, 600);
        t.setPadding(Ui.dp(a, 16), 0, 0, 0);
        row.addView(t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 58));
        lp.bottomMargin = Ui.dp(a, 8);
        row.setLayoutParams(lp);
        return row;
    }

    private static void settings(Activity a) {
        String v = "";
        try { v = a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName; } catch (Exception ignored) {}
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Definições")
                .setMessage("FramePlay TV " + v + "\nImagem: Preencher / Normal no player.\nLegendas: automáticas em português.").setPositiveButton("OK", null)
                // Avançado: modo escondido de teste de legendas (ecrã nativo; corre em segundo plano)
                .setNeutralButton("Avançado: teste de legendas", (d, w) -> io.github.gabrielxyz404.gabiflix.SubTestActivity.open(a, null)).show();
    }

    private static void addons(Activity a) {
        Net.async(() -> {
            List<String> names = new ArrayList<>();
            for (JSONObject ad : Stremio.addons(a)) { JSONObject m = ad.optJSONObject("manifest"); if (m != null) names.add(m.optString("name")); }
            return names;
        }, (names, err) -> {
            if (a.isFinishing()) return;
            AlertDialog.Builder b = new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Addons").setPositiveButton("OK", null);
            if (names == null || names.isEmpty()) b.setMessage("Nenhum addon (inicie a sessão para ver os seus)."); else b.setItems(names.toArray(new String[0]), null);
            b.show();
        });
    }

    // ---------- C: barra lateral compacta ----------

    static final class Sidebar {
        final LinearLayout bar;
        final List<View> items = new ArrayList<>();
        final List<TextView> labels = new ArrayList<>();
        private final Activity a;
        private final int slim, wide;
        Runnable onLeaveRight;

        Sidebar(Activity a, Acoes acts, Runnable home) {
            this.a = a;
            slim = Ui.dp(a, 68); wide = Ui.dp(a, 250);
            bar = new LinearLayout(a);
            bar.setOrientation(LinearLayout.VERTICAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setPadding(Ui.dp(a, 8), Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 10));
            bar.setClipChildren(false);
            paint(false);
            String[][] it = {{"home", "Início"}, {"search", "Pesquisar"}, {"later", "Mais Tarde"}, {"refresh", "Atualizar"}, {"account", "Perfil"}};
            Runnable[] run = {home, acts::search, acts::later, acts::update, acts::account};
            for (int i = 0; i < it.length; i++) add(it[i][0], it[i][1], run[i], i == 0);
        }

        private void paint(boolean open) {
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, open ? new int[]{0xFA0A0A10, 0xFA0A0A10, 0xF20A0A10, 0x000A0A10} : new int[]{0xCC0A0A10, 0xCC0A0A10, 0x000A0A10});
            bar.setBackground(g);
        }

        private void add(String icon, String label, Runnable click, boolean active) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), 0);
            row.setFocusable(true);
            row.setClickable(true);
            row.setContentDescription(label);
            StateListDrawable bg = new StateListDrawable();
            GradientDrawable on = Ui.round(RED, Ui.dp(a, 16)); on.setStroke(Ui.dp(a, 1), 0xCCFFFFFF);
            bg.addState(new int[]{android.R.attr.state_focused}, on);
            bg.addState(new int[]{}, Ui.round(0x00000000, Ui.dp(a, 16)));
            row.setBackground(bg);
            ServiceIcon ic = new ServiceIcon(a);
            int base = active ? RED : 0xFFFFFFFF;
            ic.set(icon, base);
            row.addView(ic, new LinearLayout.LayoutParams(Ui.dp(a, 26), Ui.dp(a, 26)));
            TextView t = Ui.text(a, label, 17, true, active ? 0xFFFF5A62 : Ui.TEXT);
            TvHomeActivity.outfit(t, 600);
            t.setPadding(Ui.dp(a, 16), 0, 0, 0);
            t.setVisibility(View.GONE);
            row.addView(t);
            row.setOnFocusChangeListener((v, has) -> {
                ic.set(icon, has ? 0xFFFFFFFF : base);
                t.setTextColor(has ? 0xFFFFFFFF : (active ? 0xFFFF5A62 : Ui.TEXT));
                if (has) open(); else bar.post(() -> { if (!bar.hasFocus()) close(); });
            });
            row.setOnClickListener(v -> click.run());
            row.setOnKeyListener((v, code, ev) -> {
                if (ev.getAction() == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_DPAD_RIGHT) { if (onLeaveRight != null) onLeaveRight.run(); return true; }
                if (ev.getAction() == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_DPAD_LEFT) return true;
                return false;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 54));
            lp.topMargin = Ui.dp(a, 4); lp.bottomMargin = Ui.dp(a, 4);
            bar.addView(row, lp);
            items.add(row); labels.add(t);
        }

        void open() {
            ViewGroup.LayoutParams lp = bar.getLayoutParams();
            if (lp.width == wide) return;
            lp.width = wide; bar.setLayoutParams(lp); paint(true);
            for (TextView t : labels) t.setVisibility(View.VISIBLE);
        }

        void close() {
            ViewGroup.LayoutParams lp = bar.getLayoutParams();
            if (lp.width == slim) return;
            lp.width = slim; bar.setLayoutParams(lp); paint(false);
            for (TextView t : labels) t.setVisibility(View.GONE);
        }

        FrameLayout.LayoutParams params() { return new FrameLayout.LayoutParams(slim, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START); }

        boolean hasFocus() { return bar.hasFocus(); }
        void focusFirst() { items.get(0).requestFocus(); }
    }
}
