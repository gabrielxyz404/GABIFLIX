package io.github.gabrielxyz404.gabiflix.tv;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.List;

/**
 * Perfis na TV. Três ecrãs, todos com o comando (texto a partir de 28 px do desenho de 1080p):
 * «Quem está a ver?» (sempre ao abrir a app: grelha de avatares com nome, sem botão de adicionar), «Cria o primeiro perfil» (só quando a conta não tem perfis) e,
 * com o extra {@code manage}, «Perfis (N de 5)» (Definições): lista com «Em uso», adicionar (até 5), editar (nome, avatar, língua da app, do áudio e das legendas) e apagar com confirmação.
 */
public class TvProfilesActivity extends TvBase {

    private FrameLayout root;
    private boolean manage, switching;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        manage = getIntent().getBooleanExtra("manage", false);
        switching = getIntent().getBooleanExtra("switching", false);
        root = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Ui.bg(this, 0xFF14141A), Ui.bg(this, 0xFF08080B)});
        root.setBackground(bg);
        setContentView(root);
        boolean offline = TvTestHooks.ON && getIntent().getBooleanExtra("gfTestOffline", false);
        if (offline || (Perfis.loaded() && manage)) { route(); return; }
        if (Perfis.loaded() && Perfis.list().size() > 0) route();   // a lista da última vez já está à vista; refaz-se em segundo plano
        else showLoading();
        final android.content.Context c = getApplicationContext();
        Net.async(() -> Perfis.load(c), (l, e) -> {
            if (!alive()) return;
            if (e != null && !Perfis.loaded()) { showError(); return; }
            if (e == null) route();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        // a conta saiu (sessão recusada): volta a entrar
        if (!Conta.loggedIn(this) && !(TvTestHooks.ON && getIntent().getBooleanExtra("gfTestOffline", false))) finish();
    }

    @Override
    public void onBackPressed() {
        if (manage || switching) { super.onBackPressed(); return; }
        finishAffinity();   // «Quem está a ver?» ao abrir: Voltar sai da app
    }

    private void route() {
        if (manage && Perfis.has()) { showManage(); return; }
        if (Perfis.list().isEmpty()) showFirst(); else showPick();
    }

    // ---------- peças ----------
    private int du(float v) { return Ui.du(this, v); }

    private TextView txt(String s, float designPx, boolean semi, int color) {
        TextView t = Ui.textPx(this, s, designPx, semi, color);
        t.setTypeface(Ui.inter(this, semi));
        return t;
    }

    /** título de ecrã, centrado */
    private TextView ttl(String s, float designPx) {
        TextView t = txt(s, designPx, true, 0xFFFFFFFF);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private void screen(View content) {
        root.removeAllViews();
        root.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TextView logo = Ui.textPx(this, "FramePlay", 44, true, 0xFFFFFFFF);
        logo.setTypeface(Ui.interXBold(this));
        logo.setLetterSpacing(-0.02f);
        SpannableString ls = new SpannableString("FramePlay");
        ls.setSpan(new ForegroundColorSpan(TvTopBar.RED), 5, 9, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        logo.setText(ls);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        lp.leftMargin = Ui.safeX(this); lp.topMargin = Ui.safeY(this);
        root.addView(logo, lp);
    }

    private LinearLayout column() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setPadding(Ui.safeX(this), Ui.safeY(this), Ui.safeX(this), Ui.safeY(this));
        return col;
    }

    private LinearLayout.LayoutParams wrap(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = top;
        return lp;
    }

    /** o avatar com um aro branco e um pequeno zoom quando a célula tem o foco */
    private View avatarCell(String avatar, String name, int sizeDu, float nameDu, final Runnable onClick) {
        final LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setFocusable(true);
        cell.setClickable(true);
        cell.setContentDescription(name);
        final int ring = Math.max(3, du(5)), pad = du(10);
        final FrameLayout box = new FrameLayout(this);
        box.setPadding(pad, pad, pad, pad);
        final Avatars.AvatarView av = new Avatars.AvatarView(this, avatar);
        box.addView(av, new FrameLayout.LayoutParams(du(sizeDu), du(sizeDu)));
        cell.addView(box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final TextView nm = txt(name, nameDu, true, 0xFFA0A0AA);
        nm.setMaxLines(1);
        nm.setEllipsize(TextUtils.TruncateAt.END);
        nm.setGravity(Gravity.CENTER);
        nm.setMaxWidth(du(Math.max(sizeDu + 40, 460)));
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nl.topMargin = du(14);
        cell.addView(nm, nl);
        cell.setOnFocusChangeListener((v, has) -> {
            GradientDrawable g = new GradientDrawable();
            g.setColor(Color.TRANSPARENT);
            g.setCornerRadius(du(sizeDu) * 0.22f + pad);
            if (has) g.setStroke(ring, 0xFFFFFFFF);
            box.setBackground(g);
            nm.setTextColor(has ? 0xFFFFFFFF : 0xFFA0A0AA);
            v.animate().scaleX(has ? 1.08f : 1f).scaleY(has ? 1.08f : 1f).setDuration(120).start();
        });
        cell.setOnClickListener(v -> onClick.run());
        return cell;
    }

    private TextView bigButton(String label, boolean primary) {
        TextView t = Ui.textPx(this, label, 32, true, primary ? 0xFF000000 : 0xFFFFFFFF);
        t.setTypeface(Ui.inter(this, true));
        t.setGravity(Gravity.CENTER);
        t.setPadding(du(48), du(20), du(48), du(20));
        android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
        GradientDrawable on = Ui.round(primary ? 0xFFFFFFFF : 0xFF3A3A44, du(60));
        on.setStroke(Math.max(3, du(4)), primary ? 0xFFB0B0B8 : 0xFFFFFFFF);
        s.addState(new int[]{android.R.attr.state_focused}, on);
        s.addState(new int[]{}, Ui.round(primary ? 0xE6FFFFFF : 0xFF24242C, du(60)));
        t.setBackground(s);
        t.setFocusable(true);
        t.setClickable(true);
        t.setOnFocusChangeListener((v, has) -> v.animate().scaleX(has ? 1.05f : 1f).scaleY(has ? 1.05f : 1f).setDuration(110).start());
        return t;
    }

    private EditText field(String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(0x99FFFFFF);
        e.setTextColor(Ui.TEXT);
        e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 36f * Ui.scale(this));
        e.setSingleLine(true);
        e.setShowSoftInputOnFocus(false);   // o teclado só abre com OK: com o foco a passar pelo campo as setas continuam a andar pelo ecrã
        // com o teclado desligado no foco, o Android também não o abre no OK: tem de ser pedido aqui
        e.setOnKeyListener((v, code, ev) -> {
            if (code != KeyEvent.KEYCODE_DPAD_CENTER && code != KeyEvent.KEYCODE_BUTTON_A) return false;
            if (ev.getAction() == KeyEvent.ACTION_UP) openKeyboard(e);
            return true;
        });
        e.setOnClickListener(v -> openKeyboard(e));
        e.setOnFocusChangeListener((v, has) -> { if (!has) closeKeyboard(e); });
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(20)});
        e.setTypeface(Ui.inter(this, false));
        e.setPadding(du(28), du(18), du(28), du(18));
        android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
        GradientDrawable on = Ui.round(0xFF26262B, du(20));
        on.setStroke(Math.max(3, du(4)), 0xFFFFFFFF);
        bg.addState(new int[]{android.R.attr.state_focused}, on);
        bg.addState(new int[]{}, Ui.round(0xFF26262B, du(20)));
        e.setBackground(bg);
        if (value != null) e.setText(value);
        return e;
    }

    private android.view.inputmethod.InputMethodManager ime() {
        return (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
    }

    private void openKeyboard(final EditText e) {
        final android.view.inputmethod.InputMethodManager im = ime();
        if (im == null) return;
        e.requestFocus();
        e.setShowSoftInputOnFocus(true);
        e.setSelection(e.length());
        if (!im.showSoftInput(e, 0)) e.postDelayed(() -> { if (alive() && e.hasFocus()) im.showSoftInput(e, 0); }, 200);
        // há teclados de TV que não dizem ao ecrã que taparam a metade de baixo: o campo sobe para a metade de cima
        e.postDelayed(() -> {
            if (!alive() || !e.hasFocus()) return;
            int[] at = new int[2];
            e.getLocationOnScreen(at);
            int over = at[1] + e.getHeight() - Math.round(getResources().getDisplayMetrics().heightPixels * 0.42f);
            if (over > 0) root.animate().translationY(root.getTranslationY() - over).setDuration(150).start();
        }, 350);
    }

    private void closeKeyboard(EditText e) {
        e.setShowSoftInputOnFocus(false);
        android.view.inputmethod.InputMethodManager im = ime();
        if (im != null) im.hideSoftInputFromWindow(e.getWindowToken(), 0);
        root.animate().translationY(0).setDuration(150).start();
    }

    // ---------- carregar / erro ----------
    private void showLoading() {
        LinearLayout col = column();
        col.addView(txt(Tr.t("A carregar…"), 36, false, 0xFFA0A0AA));
        screen(col);
    }

    private void showError() {
        LinearLayout col = column();
        col.addView(ttl(Tr.t("Quem está a ver?"), 64));
        col.addView(txt(Tr.t("Sem ligação. Tenta outra vez."), 32, false, 0xFFA0A0AA), wrap(du(24)));
        TextView again = bigButton(Tr.t("Tentar de novo"), true);
        again.setOnClickListener(v -> recreate());
        col.addView(again, wrap(du(40)));
        screen(col);
        again.requestFocus();
    }

    // ---------- «Quem está a ver?» ----------
    private void showPick() {
        LinearLayout col = column();
        col.addView(ttl(Tr.t("Quem está a ver?"), 64));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        View first = null;
        List<JSONObject> l = Perfis.list();
        for (int i = 0; i < l.size(); i++) {
            final JSONObject p = l.get(i);
            View cell = avatarCell(p.optString("avatar", "a1"), p.optString("name"), 200, 32, () -> choose(p));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.leftMargin = du(36);
            row.addView(cell, lp);
            if (first == null) first = cell;
            JSONObject cur = Perfis.current();
            if (cur != null && cur.optString("id").equals(p.optString("id"))) first = cell;   // a trocar de perfil o foco começa no que está em uso
        }
        LinearLayout.LayoutParams rp = wrap(du(64));
        col.addView(row, rp);
        col.addView(txt(Tr.t("Gerir perfis em Definições"), 28, false, 0xFF8A8A94), wrap(du(70)));
        screen(col);
        if (first != null) first.requestFocus();
    }

    private void choose(JSONObject p) {
        Perfis.select(getApplicationContext(), p);   // se a língua da app mudou, a tela que volta vê-o (Tr.lang) e refaz-se
        finish();
    }

    // ---------- Cria o primeiro perfil ----------
    private String firstAvatar = "a1";

    private void showFirst() {
        LinearLayout col = column();
        col.addView(ttl(Tr.t("Cria o primeiro perfil"), 64));
        final Avatars.AvatarView[] holder = new Avatars.AvatarView[1];
        final View pick = avatarCell(firstAvatar, Tr.t("Escolher imagem"), 200, 28, null);
        holder[0] = findAvatar(pick);
        pick.setOnClickListener(v -> chooseAvatar(firstAvatar, id -> { firstAvatar = id; holder[0].set(id); }));
        col.addView(pick, wrap(du(40)));
        final EditText name = field(Tr.t("Nome"), "");
        col.addView(name, withWidth(760, 36));
        final TextView status = txt("", 28, false, 0xFFFF8A80);
        col.addView(status, wrap(du(14)));
        final TextView go = bigButton(Tr.t("Criar perfil"), true);
        go.setOnClickListener(v -> {
            String nm = name.getText().toString().replaceAll("\\s+", " ").trim();
            if (nm.isEmpty()) { status.setText(Tr.t("Escreve um nome.")); openKeyboard(name); return; }
            go.setEnabled(false);
            status.setText("");
            final android.content.Context c = getApplicationContext();
            Net.async(() -> {
                JSONObject made = Conta.profileCreate(c, Perfis.make("", nm, firstAvatar, "auto", "", "pt"));
                return made;
            }, (made, e) -> {
                if (!alive()) return;
                go.setEnabled(true);
                if (e != null || made == null) { status.setText(Tr.t("Sem ligação. Tenta outra vez.")); return; }
                Perfis.added(made);
                Perfis.select(c, made);
                finish();
            });
        });
        name.setOnEditorActionListener((v, id, ev) -> { if (id == EditorInfo.IME_ACTION_DONE) { go.requestFocus(); return true; } return false; });
        col.addView(go, wrap(du(24)));
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        screen(sv);
        pick.requestFocus();
    }

    private LinearLayout.LayoutParams withWidth(int widthDu, int topDu) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(du(widthDu), ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = du(topDu);
        return lp;
    }

    private Avatars.AvatarView findAvatar(View cell) {
        FrameLayout box = (FrameLayout) ((LinearLayout) cell).getChildAt(0);
        return (Avatars.AvatarView) box.getChildAt(0);
    }

    // ---------- folha dos avatares ----------
    interface Pick { void on(String id); }

    private void chooseAvatar(String selected, final Pick pick) {
        final Dialog d = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        FrameLayout dim = new FrameLayout(this);
        dim.setBackgroundColor(0xE6000000);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(du(48), du(36), du(48), du(36));
        card.setBackground(Ui.round(0xFF16161A, du(36)));
        card.addView(txt(Tr.t("Escolher imagem"), 44, true, 0xFFFFFFFF));
        View focus = null;
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int k = 0; k < 6; k++) {
                final String id = Avatars.IDS[r * 6 + k];
                final View cell = avatarCell(id, "", 140, 24, () -> { d.dismiss(); pick.on(id); });
                ((LinearLayout) cell).removeViewAt(1);   // sem nome
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.leftMargin = k == 0 ? 0 : du(14);
                row.addView(cell, lp);
                if (id.equals(selected) || focus == null) { if (id.equals(selected) || focus == null) focus = cell; }
            }
            card.addView(row, wrap(du(r == 0 ? 28 : 14)));
        }
        dim.addView(card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        d.setContentView(dim);
        final View f = focus;
        d.setOnShowListener(x -> { if (f != null) f.requestFocus(); });
        d.show();
    }

    // ---------- Perfis (N de 5) ----------
    private TextView rowPill(String label, String right) {
        TextView t = Ui.textPx(this, label + (right == null ? "" : "   " + right), 32, true, 0xFFFFFFFF);
        t.setTypeface(Ui.inter(this, true));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(du(36), du(20), du(36), du(20));
        android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
        GradientDrawable on = Ui.round(0xFF3A3A44, du(26));
        on.setStroke(Math.max(3, du(4)), 0xFFFFFFFF);
        s.addState(new int[]{android.R.attr.state_focused}, on);
        s.addState(new int[]{}, Ui.round(0xFF1C1C22, du(26)));
        t.setBackground(s);
        t.setFocusable(true);
        t.setClickable(true);
        return t;
    }

    private void showManage() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(Ui.safeX(this), Ui.safeY(this) + du(110), Ui.safeX(this), Ui.safeY(this));
        List<JSONObject> l = Perfis.list();
        col.addView(ttl(Tr.f("Perfis (%d de %d)", l.size(), Perfis.MAX), 56));
        View first = null;
        JSONObject cur = Perfis.current();
        for (final JSONObject p : l) {
            boolean inUse = cur != null && cur.optString("id").equals(p.optString("id"));
            View row = profileRow(p.optString("avatar", "a1"), p.optString("name"), (inUse ? Tr.t("Em uso") + " · " : "") + Tr.t("Editar") + " ›", () -> showEdit(p));
            col.addView(row, withWidth(1100, 16));
            if (first == null) first = row;
        }
        if (l.size() < Perfis.MAX) {
            View add = profileRow(null, Tr.t("Adicionar perfil"), "", () -> showEdit(null));
            col.addView(add, withWidth(1100, 16));
            if (first == null) first = add;
        }
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        screen(sv);
        if (first != null) first.requestFocus();
    }

    private View profileRow(String avatar, String name, String right, final Runnable click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(du(24), du(14), du(36), du(14));
        row.setFocusable(true);
        row.setClickable(true);
        row.setContentDescription(name);
        android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
        GradientDrawable on = Ui.round(0xFF2A2A33, du(26));
        on.setStroke(Math.max(3, du(4)), 0xFFFFFFFF);
        s.addState(new int[]{android.R.attr.state_focused}, on);
        s.addState(new int[]{}, Ui.round(0xFF1C1C22, du(26)));
        row.setBackground(s);
        if (avatar != null) row.addView(new Avatars.AvatarView(this, avatar), new LinearLayout.LayoutParams(du(88), du(88)));
        else {
            TextView plus = txt("+", 56, false, 0xFFA0A0AA);
            plus.setGravity(Gravity.CENTER);
            plus.setBackground(Ui.round(0xFF2A2A33, du(20)));
            row.addView(plus, new LinearLayout.LayoutParams(du(88), du(88)));
        }
        TextView nm = txt(name, 36, true, 0xFFFFFFFF);
        nm.setMaxLines(1);
        nm.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nl.leftMargin = du(28);
        row.addView(nm, nl);
        if (!right.isEmpty()) row.addView(txt(right, 28, false, 0xFFA0A0AA));
        row.setOnClickListener(v -> click.run());
        return row;
    }

    // ---------- Novo perfil / Editar perfil ----------
    private String editAvatar, editApp, editAudio, editSub;

    private void showEdit(final JSONObject p) {
        final boolean isNew = p == null;
        editAvatar = isNew ? freeAvatar() : p.optString("avatar", "a1");
        editApp = isNew ? "auto" : p.optString("appLang", "auto");
        editAudio = isNew ? "" : p.optString("audioLang", "");
        editSub = isNew ? "pt" : p.optString("subLang", "pt");
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(Ui.safeX(this), Ui.safeY(this) + du(110), Ui.safeX(this), Ui.safeY(this));
        col.addView(ttl(isNew ? Tr.t("Novo perfil") : Tr.t("Editar perfil"), 56));
        final View pick = avatarCell(editAvatar, Tr.t("Escolher imagem"), 140, 28, null);
        final Avatars.AvatarView av = findAvatar(pick);
        pick.setOnClickListener(v -> chooseAvatar(editAvatar, id -> { editAvatar = id; av.set(id); }));
        col.addView(pick, wrap(du(28)));
        final EditText name = field(Tr.t("Nome"), isNew ? "" : p.optString("name"));
        col.addView(name, withWidth(900, 24));
        final TextView app = rowPill(Tr.t("Língua da app"), Perfis.appLangLabel(editApp) + " ›");
        app.setOnClickListener(v -> chooseLang(Tr.t("Língua da app"), Perfis.APP_LANGS, editApp, true, code -> { editApp = code; app.setText(Tr.t("Língua da app") + "   " + Perfis.appLangLabel(code) + " ›"); }));
        col.addView(app, withWidth(900, 18));
        final TextView aud = rowPill(Tr.t("Língua do áudio"), Perfis.langLabel(editAudio) + " ›");
        aud.setOnClickListener(v -> chooseLang(Tr.t("Língua do áudio"), Perfis.MEDIA_LANGS, editAudio, false, code -> { editAudio = code; aud.setText(Tr.t("Língua do áudio") + "   " + Perfis.langLabel(code) + " ›"); }));
        col.addView(aud, withWidth(900, 12));
        final TextView sub = rowPill(Tr.t("Legendas"), Perfis.langLabel(editSub) + " ›");
        sub.setOnClickListener(v -> chooseLang(Tr.t("Legendas"), Perfis.MEDIA_LANGS, editSub, false, code -> { editSub = code; sub.setText(Tr.t("Legendas") + "   " + Perfis.langLabel(code) + " ›"); }));
        col.addView(sub, withWidth(900, 12));
        final TextView status = txt("", 28, false, 0xFFFF8A80);
        col.addView(status, wrap(du(12)));
        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        acts.setGravity(Gravity.CENTER);
        final TextView save = bigButton(isNew ? Tr.t("Criar perfil") : Tr.t("Guardar"), true);
        final TextView cancel = bigButton(Tr.t("Cancelar"), false);
        acts.addView(save);
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gap.leftMargin = du(24);
        acts.addView(cancel, gap);
        if (!isNew) {
            TextView del = bigButton(Tr.t("Apagar perfil"), false);
            del.setTextColor(0xFFFF8A80);
            del.setOnClickListener(v -> confirmDelete(p));
            LinearLayout.LayoutParams g2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            g2.leftMargin = du(24);
            acts.addView(del, g2);
        }
        col.addView(acts, wrap(du(8)));
        cancel.setOnClickListener(v -> showManage());
        save.setOnClickListener(v -> {
            String nm = name.getText().toString().replaceAll("\\s+", " ").trim();
            if (nm.isEmpty()) { status.setText(Tr.t("Escreve um nome.")); openKeyboard(name); return; }
            save.setEnabled(false);
            status.setText("");
            final JSONObject body = Perfis.make(isNew ? "" : p.optString("id"), nm, editAvatar, editApp, editAudio, editSub);
            final android.content.Context c = getApplicationContext();
            Net.async(() -> isNew ? Conta.profileCreate(c, body) : Conta.profileUpdate(c, body), (res, e) -> {
                if (!alive()) return;
                save.setEnabled(true);
                if (e != null || res == null) { status.setText(e instanceof ContaErro && ((ContaErro) e).code == 10 ? Tr.t("Já tens 5 perfis.") : Tr.t("Sem ligação. Tenta outra vez.")); return; }
                if (isNew) { Perfis.added(res); showManage(); return; }
                boolean langChanged = Perfis.updated(c, res);
                if (langChanged) recreate(); else showManage();
            });
        });
        name.setOnEditorActionListener((v, id, ev) -> { if (id == EditorInfo.IME_ACTION_DONE) { save.requestFocus(); return true; } return false; });
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        screen(sv);
        pick.requestFocus();
    }

    private String freeAvatar() {
        outer:
        for (String id : Avatars.IDS) {
            for (JSONObject p : Perfis.list()) if (id.equals(p.optString("avatar"))) continue outer;
            return id;
        }
        return "a1";
    }

    interface Lang { void on(String code); }

    private void chooseLang(String title, String[] codes, String cur, boolean app, final Lang pick) {
        String[] labels = new String[codes.length];
        Runnable[] acts = new Runnable[codes.length];
        int focus = 0;
        for (int i = 0; i < codes.length; i++) {
            final String code = codes[i];
            labels[i] = (code.equals(cur) ? "✓   " : "") + (app ? Perfis.appLangLabel(code) : Perfis.langLabel(code));
            acts[i] = () -> pick.on(code);
            if (code.equals(cur)) focus = i;
        }
        dialog(title, "", labels, acts, focus);
    }

    private void confirmDelete(final JSONObject p) {
        dialog(Tr.f("Apagar o perfil %s?", p.optString("name")), Tr.t("A lista e o histórico deste perfil perdem-se."), new String[]{Tr.t("Cancelar"), Tr.t("Apagar")},
                new Runnable[]{null, () -> {
                    final android.content.Context c = getApplicationContext();
                    Net.async(() -> { Conta.profileDelete(c, p.optString("id")); return true; }, (ok, e) -> {
                        if (!alive()) return;
                        if (e != null) { android.widget.Toast.makeText(this, Tr.t("Sem ligação. Tenta outra vez."), android.widget.Toast.LENGTH_SHORT).show(); return; }
                        Perfis.removed(p.optString("id"));
                        if (Perfis.has()) showManage();
                        else { manage = false; switching = false; route(); }   // apagou o perfil em uso: «Quem está a ver?» (ou criar o primeiro)
                    });
                }}, 0);
    }

    /** folha de opções (mesmo desenho das da Início): botões grandes em pílula, Voltar fecha */
    private void dialog(String title, String subtitle, String[] labels, Runnable[] acts, int focus) {
        final Dialog d = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        FrameLayout dim = new FrameLayout(this);
        dim.setBackgroundColor(0xCC000000);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(du(44), du(36), du(44), du(28));
        card.setBackground(Ui.round(0xFF16161A, du(32)));
        TextView t = txt(title, 40, true, 0xFFFFFFFF);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(t);
        if (subtitle != null && !subtitle.isEmpty()) card.addView(txt(subtitle, 28, false, 0xFFB0B0BA), wrap(du(10)));
        card.addView(Ui.space(this, 1, 14));
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        final View[] btn = new View[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final Runnable act = acts[i];
            TextView pb = rowPill(labels[i], null);
            pb.setOnClickListener(v -> { d.dismiss(); if (act != null) act.run(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = du(12);
            list.addView(pb, lp);
            btn[i] = pb;
        }
        sv.addView(list);
        card.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(du(820), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        dim.addView(card, lp);
        d.setContentView(dim);
        d.setOnShowListener(x -> btn[Math.max(0, Math.min(focus, btn.length - 1))].requestFocus());
        d.show();
    }
}
