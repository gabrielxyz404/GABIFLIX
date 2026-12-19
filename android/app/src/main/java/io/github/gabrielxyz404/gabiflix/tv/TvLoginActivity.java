package io.github.gabrielxyz404.gabiflix.tv;

import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Entrar com a mesma conta usada no telemóvel (os addons e o Continuar a ver vêm dela). */
public class TvLoginActivity extends TvBase {

    private EditText email, password;
    private TextView status, go;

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
        TextView head = Ui.text(this, Tr.t("Entrar na tua conta"), 24, true, Ui.TEXT);
        box.addView(head);
        box.addView(Ui.space(this, 1, 4));
        box.addView(Ui.text(this, Tr.t("Usa a mesma conta do telemóvel."), 14, false, Ui.MUTED));
        box.addView(Ui.space(this, 1, 12));
        email = field(Tr.t("E-mail"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        email.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        box.addView(email, fieldLp());
        box.addView(Ui.space(this, 1, 10));
        password = field(Tr.t("Palavra-passe"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setTypeface(Ui.inter(this, false));   // o tipo «palavra-passe» troca a letra por monoespaçada: volta à letra do app
        password.setImeOptions(EditorInfo.IME_ACTION_DONE);
        password.setOnEditorActionListener((v, id, ev) -> { if (id == EditorInfo.IME_ACTION_DONE) { go.requestFocus(); return false; } return false; });
        box.addView(password, fieldLp());
        box.addView(Ui.space(this, 1, 14));
        go = Ui.button(this, Tr.t("Entrar"), 0xFFFFFFFF, 0xFF000000);
        go.setOnClickListener(v -> login());
        box.addView(go);
        box.addView(Ui.space(this, 1, 6));
        status = Ui.text(this, "", 14, false, 0xFFFF8A80);
        box.addView(status);

        root.addView(box, new LinearLayout.LayoutParams(Ui.dp(this, 520), ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.addView(root, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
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

    private void login() {
        String e = email.getText().toString().trim(), p = password.getText().toString();
        if (e.isEmpty() || p.isEmpty()) { status.setText(Tr.t("Preenche o e-mail e a palavra-passe.")); return; }
        status.setTextColor(Ui.MUTED);
        status.setText(Tr.t("A entrar…"));
        go.setEnabled(false);
        android.content.Context c = getApplicationContext();
        Net.async(() -> { Conta.login(c, e, p); return true; }, (ok, err) -> {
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
