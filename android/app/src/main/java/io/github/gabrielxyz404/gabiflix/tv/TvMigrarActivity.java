package io.github.gabrielxyz404.gabiflix.tv;

import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Passar a conta do Stremio para o FramePlay. Dois passos, no estilo do ecrã de entrar (comando e teclado do ecrã):
 * «stremio» (sem sessão guardada: e-mail + palavra-passe do Stremio, só para ler; nunca se guarda) e
 * «nova» (e-mail da conta Stremio + palavra-passe nova 2 vezes, mín. 8 → copia addons, Mais tarde, Continuar a ver e histórico → entra).
 */
public class TvMigrarActivity extends TvBase {
    private EditText email, pass, pass2;
    private TextView status, go;
    private boolean busy, done;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if ("stremio".equals(getIntent().getStringExtra("modo")) && !Conta.migrationReady(this)) stepStremio(); else stepNova();
    }

    private LinearLayout shell(String title, String sub) {
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.setFillViewport(true); scroll.setVerticalScrollBarEnabled(false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL); root.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        root.setPadding(Ui.safeX(this), Ui.safeY(this), Ui.safeX(this), Ui.safeY(this));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 26), Ui.dp(this, 20), Ui.dp(this, 26), Ui.dp(this, 18));
        box.setBackground(Ui.round(0xFF17171A, Ui.dp(this, 16)));
        box.addView(Ui.text(this, title, 24, true, Ui.TEXT));
        box.addView(Ui.space(this, 1, 4));
        box.addView(Ui.text(this, sub, 14, false, Ui.MUTED));
        box.addView(Ui.space(this, 1, 12));
        root.addView(box, new LinearLayout.LayoutParams(Ui.dp(this, 560), ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.addView(root, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
        return box;
    }

    private EditText pw(String hint, int ime) {
        EditText e = TvLoginActivity.field(this, hint, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        e.setTypeface(Ui.inter(this, false)); e.setImeOptions(ime); return e;
    }

    private void tail(LinearLayout box, String goLabel, Runnable action) {
        box.addView(Ui.space(this, 1, 14));
        go = Ui.button(this, goLabel, 0xFFFFFFFF, 0xFF000000);
        go.setOnClickListener(v -> { if (!busy) action.run(); });
        box.addView(go);
        box.addView(Ui.space(this, 1, 6));
        TextView other = Ui.button(this, "Entrar com outra conta", 0xFF26262B, Ui.TEXT);
        other.setOnClickListener(v -> { Conta.migrationSkipped = true; finish(); if (!Conta.loggedIn(this)) startActivity(new android.content.Intent(this, TvLoginActivity.class)); });
        box.addView(other);
        box.addView(Ui.space(this, 1, 6));
        status = Ui.text(this, "", 14, false, 0xFFFF8A80);
        box.addView(status);
    }

    private void stepStremio() {
        LinearLayout box = shell("Entrar com o Stremio", "Só para copiar os teus dados. A palavra-passe do Stremio não fica guardada.");
        email = TvLoginActivity.field(this, "E-mail do Stremio", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        email.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        box.addView(email, TvLoginActivity.fieldLp()); box.addView(Ui.space(this, 1, 10));
        pass = pw("Palavra-passe do Stremio", EditorInfo.IME_ACTION_DONE);
        box.addView(pass, TvLoginActivity.fieldLp());
        tail(box, "Continuar", () -> {
            String e = email.getText().toString().trim(), p = pass.getText().toString();
            if (e.isEmpty() || p.isEmpty()) { err("Escreve o e-mail e a palavra-passe do Stremio."); return; }
            busy(true, "A entrar…");
            android.content.Context c = getApplicationContext();
            Net.async(() -> { Conta.stremioLogin(c, e, p); return true; }, (ok, ex) -> {
                busy(false, null);
                if (ex != null) { err(TvMsg.login(ex)); return; }
                pass.setText(""); stepNova();
            });
        });
        focusLater(email);
    }

    private void stepNova() {
        LinearLayout box = shell("Passar a tua conta para o FramePlay", "Copiamos os teus addons, o Mais tarde, o Continuar a ver e o histórico. Escolhe uma palavra-passe nova.");
        email = TvLoginActivity.field(this, "E-mail da conta", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        email.setEnabled(false);
        box.addView(email, TvLoginActivity.fieldLp()); box.addView(Ui.space(this, 1, 10));
        pass = pw("Palavra-passe nova (mínimo 8)", EditorInfo.IME_ACTION_NEXT);
        box.addView(pass, TvLoginActivity.fieldLp()); box.addView(Ui.space(this, 1, 10));
        pass2 = pw("Repete a palavra-passe", EditorInfo.IME_ACTION_DONE);
        box.addView(pass2, TvLoginActivity.fieldLp());
        tail(box, "Passar a conta", () -> {
            String m = email.getText().toString(), p = pass.getText().toString();
            if (m.isEmpty()) { err("Ainda estou a ler a conta do Stremio. Espera um momento."); return; }
            if (p.length() < 8) { err("A palavra-passe tem de ter pelo menos 8 caracteres."); return; }
            if (!p.equals(pass2.getText().toString())) { err("As duas palavras-passe não são iguais."); return; }
            busy(true, "A começar…");
            android.content.Context c = getApplicationContext();
            Net.async(() -> { Conta.migrate(c, m, p, t -> runOnUiThread(() -> { if (busy) status.setText(t); })); return true; }, (ok, ex) -> {
                busy(false, null);
                if (ex != null) { TvMsg.log("migrar", ex); err(TvMsg.login(ex)); go.setText("Tentar outra vez"); return; }
                done = true; status.setTextColor(Ui.MUTED); status.setText("Pronto."); Conta.forget(); finish();
            });
        });
        Net.async(() -> Conta.stremioEmail(getApplicationContext()), (m, ex) -> {
            if (ex != null) { err(ex instanceof ContaErro ? ex.getMessage() : "Não consegui ler a conta do Stremio. Verifica a ligação e tenta de novo."); return; }
            email.setText(m); focusLater(pass);
        });
    }

    private void err(String t) { status.setTextColor(0xFFFF8A80); status.setText(t); }

    private void busy(boolean on, String t) {
        busy = on; go.setEnabled(!on);
        if (on) { status.setTextColor(Ui.MUTED); status.setText(t); }
    }

    @Override
    protected void onDestroy() {
        if (!done && !Conta.loggedIn(this)) Conta.migrationSkipped = true;   // Voltar sem terminar: não reabrir sozinho nesta sessão
        super.onDestroy();
    }
}
