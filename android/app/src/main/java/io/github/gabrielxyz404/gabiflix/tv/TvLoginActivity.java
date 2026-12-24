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

/** Entrar com a mesma conta usada no telemóvel (os addons e o Continuar a ver vêm dela): e-mail e palavra-passe, ou o código de convite com um teclado só de 32 teclas. */
public class TvLoginActivity extends TvBase {

    private EditText email, password, confirm;
    private TextView status, go, toggle, head, subtitle;
    private boolean creating;
    private View confirmGap2;
    // «Tenho um código»
    private LinearLayout mailPane, codePane;
    private TextView codeMode, codeView, firstKey, codeGo;
    private boolean byCode;
    private String code = "";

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
        final LinearLayout outer = box;
        mailPane = new LinearLayout(this);
        mailPane.setOrientation(LinearLayout.VERTICAL);
        outer.addView(mailPane, fieldLp());
        email = field(Tr.t("E-mail"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        email.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        mailPane.addView(email, fieldLp());
        mailPane.addView(Ui.space(this, 1, 10));
        password = field(Tr.t("Palavra-passe"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setTypeface(Ui.inter(this, false));   // o tipo «palavra-passe» troca a letra por monoespaçada: volta à letra do app
        password.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        password.setOnEditorActionListener((v, id, ev) -> { if (id == EditorInfo.IME_ACTION_NEXT || id == EditorInfo.IME_ACTION_DONE) { (creating ? confirm : go).requestFocus(); return true; } return false; });
        mailPane.addView(password, fieldLp());
        mailPane.addView(Ui.space(this, 1, 10));
        confirm = field(Tr.t("Confirmar palavra-passe"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        confirm.setTypeface(Ui.inter(this, false));
        confirm.setImeOptions(EditorInfo.IME_ACTION_DONE);
        confirm.setOnEditorActionListener((v, id, ev) -> { if (id == EditorInfo.IME_ACTION_DONE) { go.requestFocus(); return true; } return false; });
        mailPane.addView(confirm, fieldLp());
        final View confirmGap = (View) confirm.getParent() == mailPane ? mailPane.getChildAt(mailPane.indexOfChild(confirm) - 1) : null;
        mailPane.addView(Ui.space(this, 1, 14));
        go = Ui.button(this, Tr.t("Entrar"), 0xFFFFFFFF, 0xFF000000);
        go.setOnClickListener(v -> login());
        mailPane.addView(go);
        final View goGap = Ui.space(this, 1, 6);
        mailPane.addView(goGap);
        codeMode = Ui.button(this, Tr.t("Tenho um código"), 0xFF26262B, Ui.TEXT);
        codeMode.setOnClickListener(v -> setByCode(true));
        mailPane.addView(codeMode);
        final View codeGap = Ui.space(this, 1, 6);
        mailPane.addView(codeGap);
        toggle = Ui.button(this, Tr.t("Criar conta"), 0xFF26262B, Ui.TEXT);
        toggle.setOnClickListener(v -> setCreating(!creating));
        mailPane.addView(toggle);
        final View toggleGap = Ui.space(this, 1, 6);
        mailPane.addView(toggleGap);
        confirmGap2 = confirmGap;
        codePane = codeKeyboard();
        outer.addView(codePane, fieldLp());
        outer.addView(Ui.space(this, 1, 4));
        status = Ui.text(this, "", 14, false, 0xFFFF8A80);
        box.addView(status);
        setCreating(getIntent().getBooleanExtra("gfTestCreate", false));
        codePane.setVisibility(View.GONE);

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
            codeMode.setVisibility(up || creating ? View.GONE : View.VISIBLE);
            codeGap.setVisibility(up || creating ? View.GONE : View.VISIBLE);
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
        // o foco começa em «Tenho um código»: num campo, o teclado do sistema abre logo e escondia o botão a quem só tem o código
        if (getIntent().getBooleanExtra("gfTestCodeMode", false)) setByCode(true);
        else focusLater(creating ? email : codeMode);
    }

    /** o código (XXXX-XXXX-XXXX), as 32 teclas e «Apagar», «Entrar», «Entrar com e-mail» */
    private LinearLayout codeKeyboard() {
        LinearLayout pane = new LinearLayout(this);
        pane.setOrientation(LinearLayout.VERTICAL);
        codeView = Ui.text(this, CodigoConvite.mostrar(""), 30, true, Ui.TEXT);
        codeView.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
        codeView.setGravity(Gravity.CENTER);
        pane.addView(codeView, fieldLp());
        pane.addView(Ui.space(this, 1, 10));
        final int perRow = 8;
        for (int r = 0; r * perRow < CodigoConvite.ALFABETO.length(); r++) {
            LinearLayout row = new LinearLayout(this);
            for (int i = r * perRow; i < (r + 1) * perRow; i++) {
                final char ch = CodigoConvite.ALFABETO.charAt(i);
                TextView k = key(String.valueOf(ch), v -> type(CodigoConvite.juntar(code, ch)));
                if (i == 0) firstKey = k;
                row.addView(k, keyLp(1));
            }
            pane.addView(row, fieldLp());
        }
        pane.addView(Ui.space(this, 1, 8));
        LinearLayout acts = new LinearLayout(this);
        acts.addView(key(Tr.t("Apagar"), v -> type(CodigoConvite.apagar(code))), keyLp(2));
        codeGo = key(Tr.t("Entrar"), v -> enterCode());
        acts.addView(codeGo, keyLp(2));
        acts.addView(key(Tr.t("Entrar com e-mail"), v -> setByCode(false)), keyLp(3));
        pane.addView(acts, fieldLp());
        return pane;
    }

    private TextView key(String label, View.OnClickListener click) {
        TextView k = Ui.button(this, label, 0xFF26262B, Ui.TEXT);
        k.setPadding(Ui.dp(this, 4), Ui.dp(this, 9), Ui.dp(this, 4), Ui.dp(this, 9));
        k.setSingleLine(true);
        k.setOnClickListener(click);
        return k;
    }

    private LinearLayout.LayoutParams keyLp(float weight) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        lp.setMargins(Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2));
        return lp;
    }

    private void type(String now) {
        boolean completed = now.length() == CodigoConvite.TAMANHO && code.length() < CodigoConvite.TAMANHO;
        code = now;
        codeView.setText(CodigoConvite.mostrar(code));
        status.setText("");
        if (completed) codeGo.requestFocus();   // com os 12 escritos, o OK seguinte entra
    }

    private void setByCode(boolean on) {
        byCode = on;
        View f = getCurrentFocus();
        if (on && f != null) ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(f.getWindowToken(), 0);
        codePane.setVisibility(on ? View.VISIBLE : View.GONE);
        mailPane.setVisibility(on ? View.GONE : View.VISIBLE);
        head.setText(on ? Tr.t("Entrar com código") : Tr.t("Entrar na tua conta"));
        subtitle.setText(on ? Tr.t("Escreve o código que te deram.") : Tr.t("Usa a mesma conta do telemóvel."));
        status.setText("");
        focusLater(on ? firstKey : codeMode);
    }

    /** um teclado físico (ou os números do comando) também escreve o código */
    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        if (byCode && e.getAction() == android.view.KeyEvent.ACTION_DOWN) {
            if (e.getKeyCode() == android.view.KeyEvent.KEYCODE_DEL) { type(CodigoConvite.apagar(code)); return true; }
            char ch = (char) e.getUnicodeChar();
            if (CodigoConvite.ALFABETO.indexOf(Character.toUpperCase(ch)) >= 0) { type(CodigoConvite.juntar(code, ch)); return true; }
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    public void onBackPressed() {
        if (byCode) { setByCode(false); return; }
        super.onBackPressed();
    }

    private void enterCode() {
        status.setTextColor(0xFFFF8A80);
        if (code.length() != CodigoConvite.TAMANHO) { status.setText(Tr.t("O código tem 12 letras e números.")); return; }
        status.setTextColor(Ui.MUTED);
        status.setText(Tr.t("A entrar…"));
        codeGo.setEnabled(false);
        final android.content.Context c = getApplicationContext();
        final String typed = code;
        Net.async(() -> { Conta.codeLogin(c, typed); return true; }, (ok, err) -> {
            codeGo.setEnabled(true);
            if (err != null) {
                status.setTextColor(0xFFFF8A80);
                status.setText(TvMsg.login(err));
                return;
            }
            finish();
        });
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
        head.setText(on ? Tr.t("Criar conta") : Tr.t("Entrar na tua conta"));
        subtitle.setText(on ? Tr.t("Só para os e-mails autorizados.") : Tr.t("Usa a mesma conta do telemóvel."));
        go.setText(on ? Tr.t("Criar conta") : Tr.t("Entrar"));
        toggle.setText(on ? Tr.t("Já tenho conta") : Tr.t("Criar conta"));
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
        status.setText(creating ? Tr.t("A criar a conta…") : Tr.t("A entrar…"));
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
