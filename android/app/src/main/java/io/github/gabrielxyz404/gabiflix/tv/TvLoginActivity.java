package io.github.gabrielxyz404.gabiflix.tv;

import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Entrar com a mesma conta usada no telemóvel (os addons e o Continuar a ver vêm dela). */
public class TvLoginActivity extends TvBase {

    private EditText email, password, confirm;
    private TextView status, go, toggle, head, subtitle;
    private boolean creating;
    private View confirmGap2;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        // o teclado do sistema ocupa a parte de baixo: a janela encolhe (adjustResize) e o conteúdo vai dentro de um ScrollView, que leva o campo com foco para a vista.
        // O cartão fica no meio do ecrã; com o teclado aberto a janela encolhe e o ScrollView mantém o campo com foco e o «Entrar» à vista.
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(Ui.safeX(this), Ui.safeY(this), Ui.safeX(this), Ui.safeY(this));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 26), Ui.dp(this, 20), Ui.dp(this, 26), Ui.dp(this, 18));
        box.setBackground(Ui.round(0xFF17171A, Ui.dp(this, 16)));
        head = Ui.text(this, Tr.t("Entrar na tua conta"), 24, true, Ui.TEXT);
        box.addView(head);
        box.addView(Ui.space(this, 1, 4));
        subtitle = Ui.text(this, Tr.t("Usa a mesma conta do telemóvel."), 14, false, Ui.MUTED);
        box.addView(subtitle);
        final View subGap = Ui.space(this, 1, 12);
        box.addView(subGap);
        email = field(Tr.t("E-mail"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        email.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        box.addView(email, fieldLp());
        box.addView(Ui.space(this, 1, 10));
        password = field(Tr.t("Palavra-passe"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setTypeface(Ui.inter(this, false));   // o tipo «palavra-passe» troca a letra por monoespaçada: volta à letra do app
        password.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        password.setOnEditorActionListener((v, id, ev) -> { if (id == EditorInfo.IME_ACTION_NEXT || id == EditorInfo.IME_ACTION_DONE) { (creating ? confirm : go).requestFocus(); return true; } return false; });
        box.addView(password, fieldLp());
        box.addView(Ui.space(this, 1, 10));
        confirm = field(Tr.t("Confirmar palavra-passe"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        confirm.setTypeface(Ui.inter(this, false));
        confirm.setImeOptions(EditorInfo.IME_ACTION_DONE);
        confirm.setOnEditorActionListener((v, id, ev) -> { if (id == EditorInfo.IME_ACTION_DONE) { go.requestFocus(); return true; } return false; });
        box.addView(confirm, fieldLp());
        final View confirmGap = (View) confirm.getParent() == box ? box.getChildAt(box.indexOfChild(confirm) - 1) : null;
        box.addView(Ui.space(this, 1, 14));
        go = Ui.button(this, Tr.t("Entrar"), 0xFFFFFFFF, 0xFF000000);
        go.setOnClickListener(v -> login());
        box.addView(go);
        final View goGap = Ui.space(this, 1, 6);
        box.addView(goGap);
        toggle = Ui.button(this, Tr.t("Criar conta"), 0xFF26262B, Ui.TEXT);
        toggle.setOnClickListener(v -> setCreating(!creating));
        box.addView(toggle);
        final View toggleGap = Ui.space(this, 1, 6);
        box.addView(toggleGap);
        confirmGap2 = confirmGap;
        status = Ui.text(this, "", 14, false, 0xFFFF8A80);
        box.addView(status);
        setCreating(getIntent().getBooleanExtra("gfTestCreate", false));

        root.addView(box, new LinearLayout.LayoutParams(Ui.dp(this, 520), ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.addView(root, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
        // teclado de ecrã: com a janela em ecrã inteiro o adjustResize pode não encolher nada; mede-se a parte tapada e o cartão sobe para o topo (sem o subtítulo) para ficar todo à vista
        final int[] kb = {0};
        final Runnable fit = () -> {
            android.graphics.Rect r = new android.graphics.Rect();
            View decor = getWindow().getDecorView();
            decor.getWindowVisibleDisplayFrame(r);
            int full = getResources().getDisplayMetrics().heightPixels, rootH = decor.getRootView().getHeight();
            boolean resized = rootH < full - full / 20;   // a janela já encolheu (adjustResize a funcionar): nada a compensar à mão
            int covered = Math.max(Math.max(0, rootH - r.bottom), kb[0]);
            int open = resized ? (full - rootH > full / 6 ? full - rootH : 0) : (covered > full / 6 ? covered : 0);
            int pad = resized ? 0 : open;
            boolean up = open > 0 || email.hasFocus() || password.hasFocus() || confirm.hasFocus();   // o teclado da TV pode não dar sinal: com um campo em foco conta-se que está aberto
            if (scroll.getPaddingBottom() != pad) scroll.setPadding(0, 0, 0, pad);
            root.setGravity(up ? (Gravity.TOP | Gravity.CENTER_HORIZONTAL) : Gravity.CENTER);
            root.setPadding(Ui.safeX(this), up ? Ui.du(this, 48) : Ui.safeY(this), Ui.safeX(this), Ui.safeY(this));
            subtitle.setVisibility(up ? View.GONE : View.VISIBLE);
            subGap.setVisibility(up ? View.GONE : View.VISIBLE);
            // com o teclado aberto o cartão tem de caber todo acima dele: margens menores, sem o botão secundário (volta ao sair do campo), sem aviso vazio e (a criar conta, com 3 campos) sem o título
            toggle.setVisibility(up ? View.GONE : View.VISIBLE);
            toggleGap.setVisibility(up ? View.GONE : View.VISIBLE);
            status.setVisibility(up && status.getText().length() == 0 ? View.GONE : View.VISIBLE);
            head.setVisibility(up && creating ? View.GONE : View.VISIBLE);
            box.setPadding(Ui.dp(this, 26), Ui.dp(this, up ? 12 : 20), Ui.dp(this, 26), Ui.dp(this, up ? 10 : 18));
            if (up) { View f = getCurrentFocus(); if (f != null) scroll.post(() -> scroll.requestChildRectangleOnScreen(root, new android.graphics.Rect(0, Math.max(0, box.getTop()), 1, box.getBottom() + Ui.dp(this, 12)), true)); }
        };
        scroll.setOnApplyWindowInsetsListener((v, in) -> {
            kb[0] = android.os.Build.VERSION.SDK_INT >= 30 ? in.getInsets(android.view.WindowInsets.Type.ime()).bottom : in.getSystemWindowInsetBottom();
            fit.run();
            return in;
        });
        scroll.getViewTreeObserver().addOnGlobalLayoutListener(fit::run);
        View.OnFocusChangeListener refit = (v, has) -> scroll.post(fit);
        email.setOnFocusChangeListener(refit);
        password.setOnFocusChangeListener(refit);
        confirm.setOnFocusChangeListener(refit);
        scroll.requestApplyInsets();
        String saved = Conta.email(this);
        if (saved != null) email.setText(saved);
        focusLater(email);
    }

    private EditText field(String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(0x80FFFFFF);
        e.setTextColor(Ui.TEXT);
        e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.max(Ui.dp(this, 18), Ui.bodyFloorPx(this)));
        e.setSingleLine(true);
        e.setInputType(type);
        e.setTypeface(Ui.inter(this, false));
        e.setPadding(Ui.dp(this, 16), Ui.dp(this, 9), Ui.dp(this, 16), Ui.dp(this, 9));
        android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
        android.graphics.drawable.GradientDrawable on = Ui.round(0xFF26262B, Ui.dp(this, 10));
        on.setStroke(Ui.dp(this, 3), 0xFFFFFFFF);
        bg.addState(new int[]{android.R.attr.state_focused}, on);
        bg.addState(new int[]{}, Ui.round(0xFF26262B, Ui.dp(this, 10)));
        e.setBackground(bg);
        return e;
    }

    private LinearLayout.LayoutParams fieldLp() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void setCreating(boolean on) {
        creating = on;
        int vis = on ? View.VISIBLE : View.GONE;
        confirm.setVisibility(vis);
        if (confirmGap2 != null) confirmGap2.setVisibility(vis);
        head.setText(Tr.t(on ? "Criar conta" : "Entrar na tua conta"));
        subtitle.setText(Tr.t(on ? "Só para os e-mails autorizados." : "Usa a mesma conta do telemóvel."));
        go.setText(Tr.t(on ? "Criar conta" : "Entrar"));
        toggle.setText(Tr.t(on ? "Já tenho conta" : "Criar conta"));
        confirm.setText("");
        status.setText("");
    }

    private void login() {
        String e = email.getText().toString().trim(), p = password.getText().toString();
        if (e.isEmpty() || p.isEmpty()) { status.setText(Tr.t("Preenche o e-mail e a palavra-passe.")); return; }
        if (creating) {
            if (p.length() < 8) { status.setTextColor(0xFFFF8A80); status.setText(Tr.t("A palavra-passe tem de ter entre 8 e 200 caracteres.")); return; }
            if (!p.equals(confirm.getText().toString())) { status.setTextColor(0xFFFF8A80); status.setText(Tr.t("As palavras-passe não são iguais.")); return; }
        }
        status.setTextColor(Ui.MUTED);
        status.setText(Tr.t(creating ? "A criar a conta…" : "A entrar…"));
        go.setEnabled(false);
        android.content.Context c = getApplicationContext();
        final boolean mk = creating;
        Net.async(() -> { if (mk) Conta.register(c, e, p); else Conta.login(c, e, p); return true; }, (ok, err) -> {
            go.setEnabled(true);
            if (err != null) {
                status.setTextColor(0xFFFF8A80);
                status.setText(TvMsg.login(err));
                return;
            }
            finish();
        });
    }
}
