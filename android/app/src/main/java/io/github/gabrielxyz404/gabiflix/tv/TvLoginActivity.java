package io.github.gabrielxyz404.gabiflix.tv;

import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.bumptech.glide.Glide;

import io.github.gabrielxyz404.gabiflix.R;

/**
 * A entrada: três caminhos (Entrar, Criar conta, Código de convite). Entrar e Criar conta usam a conta do telemóvel (e-mail e palavra-passe); o código
 * escreve-se num teclado de 32 teclas, só com o comando. Voltar num caminho leva aos três; nos três, fecha o ecrã.
 */
public class TvLoginActivity extends TvBase {

    private static final int CAMINHOS = 0, ENTRAR = 1, CRIAR = 2, CODIGO = 3;

    private int mode = -1;
    private FrameLayout caminhos, form, codigo;
    private final View[] rows = new View[3];
    private EditText email, password, confirm;
    private TextView confirmLabel, formTitle, sideTitle, sideText, go, status, codeStatus;
    private final TextView[] slots = new TextView[CodigoConvite.TAMANHO];
    private View slotBox;
    private TextView hint, firstKey, codeGo;
    private String code = "";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        // o teclado do sistema ocupa a parte de baixo: a janela encolhe (adjustResize), o ScrollView leva o campo com foco para a vista, e os campos ficam todos na metade de cima
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(TvPecas.NOITE);
        ImageView art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.addView(art, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        Glide.with(TvImages.safe(this)).load(R.drawable.entrada_fundo).into(art);   // o Glide lê e descodifica fora da linha principal
        View veil = new View(this);
        veil.setBackground(veil());
        root.addView(veil, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        FrameLayout content = new FrameLayout(this);
        caminhos = paths();
        form = form();
        codigo = codeScreen();
        for (FrameLayout p : new FrameLayout[]{caminhos, form, codigo}) content.addView(p, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);

        String saved = Conta.email(this);
        if (saved != null) email.setText(saved);
        if (getIntent().getBooleanExtra("gfTestCodeMode", false)) show(CODIGO);
        else if (getIntent().getBooleanExtra("gfTestCreate", false)) show(CRIAR);
        else if (getIntent().getBooleanExtra("gfTestEmail", false)) show(ENTRAR);
        else show(CAMINHOS);
    }

    /** escuro à esquerda (o texto lê-se) e a imagem a aparecer à direita */
    private static android.graphics.drawable.Drawable veil() {
        android.graphics.drawable.ShapeDrawable d = new android.graphics.drawable.ShapeDrawable(new android.graphics.drawable.shapes.RectShape());   // sem forma o ShaderFactory nunca corre (ficava um véu preto)
        d.setShaderFactory(new android.graphics.drawable.ShapeDrawable.ShaderFactory() {
            @Override public android.graphics.Shader resize(int w, int h) {
                return new android.graphics.LinearGradient(0, 0, w, 0, new int[]{0xFF07070A, 0xF507070A, 0x8007070A, 0x1007070A},
                        new float[]{0f, 0.40f, 0.68f, 1f}, android.graphics.Shader.TileMode.CLAMP);
            }
        });
        return d;
    }

    // ---------- os três caminhos ----------
    private FrameLayout paths() {
        FrameLayout p = new FrameLayout(this);
        TvPecas.em(p, TvPecas.marca(this, 100), 96, 96, 0, 0);
        TvPecas.em(p, TvPecas.txt(this, Tr.t("Os teus filmes e séries, em casa."), 32, false, TvPecas.SEC), 96, 224, 0, 0);
        rows[0] = path(p, 380, "account", Tr.t("Entrar"), Tr.t("Com o teu e-mail e palavra-passe"), () -> show(ENTRAR));
        rows[1] = path(p, 540, "plus", Tr.t("Criar conta"), Tr.t("Só para os e-mails autorizados"), () -> show(CRIAR));
        rows[2] = path(p, 700, "key", Tr.t("Código de convite"), Tr.t("12 letras e números que te deram"), () -> show(CODIGO));
        TvPecas.coluna(rows);
        TvPecas.em(p, TvPecas.txt(this, Tr.t("Voltar fecha este ecrã"), 24, false, TvPecas.SEC), 96, 960, 0, 0);
        return p;
    }

    private View path(FrameLayout p, int y, final String iconId, String title, String sub, final Runnable click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.du(this, 40), 0, Ui.du(this, 36), 0);
        row.setBackground(TvPecas.foco(this, 0xFF1B1B22, 24));
        row.setFocusable(true);
        row.setClickable(true);
        final ServiceIcon icon = new ServiceIcon(this);
        icon.set(iconId, 0xFFFFFFFF);
        row.addView(icon, new LinearLayout.LayoutParams(Ui.du(this, 48), Ui.du(this, 48)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setDuplicateParentStateEnabled(true);
        texts.addView(TvPecas.dentro(this, title, 40, true, 0xFFFFFFFF, TvPecas.ESCURO));
        TextView s = TvPecas.dentro(this, sub, 26, false, TvPecas.SEC, 0xFF44444C);
        s.setPadding(0, Ui.du(this, 10), 0, 0);
        texts.addView(s);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tl.leftMargin = Ui.du(this, 30);
        row.addView(texts, tl);
        row.addView(TvPecas.dentro(this, "›", 48, false, TvPecas.SEC, 0xFF44444C));
        row.setOnFocusChangeListener((v, has) -> icon.set(iconId, has ? TvPecas.ESCURO : 0xFFFFFFFF));
        row.setOnClickListener(v -> click.run());
        return TvPecas.em(p, row, 96, y, 760, 136);
    }

    // ---------- entrar e criar conta ----------
    private FrameLayout form() {
        FrameLayout p = new FrameLayout(this);
        TvPecas.em(p, TvPecas.marca(this, 48), 96, 56, 0, 0);
        formTitle = TvPecas.em(p, TvPecas.titulo(this, "", 60), 96, 132, 0, 0);
        TvPecas.em(p, TvPecas.txt(this, Tr.t("E-mail"), 24, false, TvPecas.SEC), 96, 224, 800, 0);
        email = TvPecas.em(p, field(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, Tr.t("E-mail")), 96, 258, 800, 76);
        email.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        TextView pl = TvPecas.em(p, TvPecas.txt(this, Tr.t("Palavra-passe (8 ou mais caracteres)"), 24, false, TvPecas.SEC), 96, 352, 800, 0);
        pl.setTag("passLabel");
        password = TvPecas.em(p, field(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, Tr.t("Palavra-passe")), 96, 386, 800, 76);
        password.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        confirmLabel = TvPecas.em(p, TvPecas.txt(this, Tr.t("Repete a palavra-passe"), 24, false, TvPecas.SEC), 96, 480, 800, 0);
        confirm = TvPecas.em(p, field(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, Tr.t("Confirmar palavra-passe")), 96, 514, 800, 76);
        confirm.setImeOptions(EditorInfo.IME_ACTION_DONE);

        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        sideTitle = TvPecas.txt(this, "", 34, true, 0xFFFFFFFF);
        side.addView(sideTitle);
        sideText = TvPecas.txt(this, "", 26, false, TvPecas.SEC);
        sideText.setLineSpacing(0, 1.25f);
        sideText.setPadding(0, Ui.du(this, 14), 0, 0);
        side.addView(sideText);
        go = TvPecas.botao(this, "");
        go.setOnClickListener(v -> login());
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(Ui.du(this, 420), Ui.du(this, 92));
        gl.topMargin = Ui.du(this, 36);
        side.addView(go, gl);
        status = TvPecas.txt(this, "", 28, false, TvPecas.ERRO);
        status.setPadding(0, Ui.du(this, 20), 0, 0);
        side.addView(status);
        TvPecas.em(p, side, 1000, 258, 720, 0);

        for (View v : new View[]{email, password, confirm, go}) v.setId(View.generateViewId());
        email.setOnEditorActionListener((v, id, ev) -> { if (id == EditorInfo.IME_ACTION_NEXT || id == EditorInfo.IME_ACTION_DONE) { openKeyboard(password); return true; } return false; });
        password.setOnEditorActionListener((v, id, ev) -> { if (id == EditorInfo.IME_ACTION_NEXT || id == EditorInfo.IME_ACTION_DONE) { if (mode == CRIAR) openKeyboard(confirm); else go.requestFocus(); return true; } return false; });
        confirm.setOnEditorActionListener((v, id, ev) -> { if (id == EditorInfo.IME_ACTION_DONE || id == EditorInfo.IME_ACTION_NEXT) { go.requestFocus(); return true; } return false; });
        return p;
    }

    private EditText field(int type, String description) {
        EditText e = new EditText(this);
        e.setContentDescription(description);
        e.setTextColor(0xFFFFFFFF);
        e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.du(this, 30));
        e.setSingleLine(true);
        e.setInputType(type);
        e.setTypeface(Ui.inter(this, false));   // o tipo «palavra-passe» troca a letra por monoespaçada: volta à letra do app
        e.setGravity(Gravity.CENTER_VERTICAL);
        e.setPadding(Ui.du(this, 26), 0, Ui.du(this, 26), 0);
        StateListDrawable bg = new StateListDrawable();
        GradientDrawable on = Ui.round(0xFF26262F, Ui.du(this, 16));
        on.setStroke(Math.max(3, Ui.du(this, 5)), 0xFFFFFFFF);
        bg.addState(new int[]{android.R.attr.state_focused}, on);
        bg.addState(new int[]{}, Ui.round(0xFF1F1F27, Ui.du(this, 16)));
        e.setBackground(bg);
        e.setShowSoftInputOnFocus(false);   // o teclado do sistema não se usa: no Fire TV há campos em que nunca aparece
        e.setOnKeyListener((v, key, ev) -> {
            if (key != android.view.KeyEvent.KEYCODE_DPAD_CENTER && key != android.view.KeyEvent.KEYCODE_BUTTON_A) return TvTeclado.sairDoCampo(v, key, ev);
            if (ev.getAction() == android.view.KeyEvent.ACTION_UP) openKeyboard(e);
            return true;
        });
        e.setOnClickListener(v -> openKeyboard(e));
        return e;
    }

    /** o teclado da app; «Concluir» segue a ordem do formulário (e-mail, palavra-passe, repetir, botão) */
    private void openKeyboard(final EditText e) {
        e.requestFocus();
        if (e == email) TvTeclado.abrir(this, e, Tr.t("E-mail"), TvTeclado.EMAIL, 0, () -> openKeyboard(password));
        else if (e == password) TvTeclado.abrir(this, e, Tr.t("Palavra-passe"), TvTeclado.PASSE, 0, () -> { if (mode == CRIAR) openKeyboard(confirm); else go.requestFocus(); });
        else TvTeclado.abrir(this, e, Tr.t("Repete a palavra-passe"), TvTeclado.PASSE, 0, go::requestFocus);
    }

    /** o caminho do foco: e-mail ↓ palavra-passe ↓ (repetir) ↓ botão; à direita dos campos está o botão, e a partir dele volta-se ao último campo */
    private void formFocus() {
        View last = mode == CRIAR ? confirm : password;
        email.setNextFocusUpId(email.getId()); email.setNextFocusDownId(password.getId()); email.setNextFocusLeftId(email.getId());
        password.setNextFocusUpId(email.getId()); password.setNextFocusDownId(mode == CRIAR ? confirm.getId() : go.getId()); password.setNextFocusLeftId(password.getId());
        confirm.setNextFocusUpId(password.getId()); confirm.setNextFocusDownId(go.getId()); confirm.setNextFocusLeftId(confirm.getId());
        for (EditText e : new EditText[]{email, password, confirm}) e.setNextFocusRightId(go.getId());
        go.setNextFocusLeftId(last.getId()); go.setNextFocusUpId(last.getId()); go.setNextFocusDownId(go.getId()); go.setNextFocusRightId(go.getId());
    }

    // ---------- código de convite ----------
    private FrameLayout codeScreen() {
        FrameLayout p = new FrameLayout(this);
        TvPecas.em(p, TvPecas.marca(this, 48), 96, 64, 0, 0);
        TvPecas.em(p, TvPecas.titulo(this, Tr.t("Código de convite"), 72), 96, 188, 860, 0);
        LinearLayout box = new LinearLayout(this);
        int x = 0;
        for (int i = 0; i < slots.length; i++) {
            if (i > 0 && i % 4 == 0) {
                TextView dash = TvPecas.txt(this, "–", 48, false, TvPecas.SEC);
                dash.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(Ui.du(this, 34), Ui.du(this, 88));
                sp.rightMargin = Ui.du(this, 6);
                box.addView(dash, sp);
            }
            slots[i] = TvPecas.txt(this, "", 46, true, 0xFFFFFFFF);
            slots[i].setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.du(this, 54), Ui.du(this, 88));
            lp.rightMargin = Ui.du(this, 6);
            box.addView(slots[i], lp);
        }
        box.setFocusable(false);
        slotBox = box;
        TvPecas.em(p, box, 96, 340, 0, 0);
        hint = TvPecas.txt(this, "", 28, false, TvPecas.SEC);
        TvPecas.em(p, hint, 96, 458, 800, 0);
        codeStatus = TvPecas.txt(this, "", 28, false, TvPecas.ERRO);
        TvPecas.em(p, codeStatus, 96, 560, 800, 0);

        final int perRow = 8;
        final TextView[] keys = new TextView[CodigoConvite.ALFABETO.length()];
        for (int i = 0; i < keys.length; i++) {
            final char ch = CodigoConvite.ALFABETO.charAt(i);
            keys[i] = TvPecas.botao(this, String.valueOf(ch));
            keys[i].setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.du(this, 38));
            keys[i].setId(View.generateViewId());
            keys[i].setOnClickListener(v -> type(CodigoConvite.juntar(code, ch)));
            TvPecas.em(p, keys[i], 980 + (i % perRow) * 108, 252 + (i / perRow) * 108, 92, 92);
        }
        firstKey = keys[0];
        final TextView erase = TvPecas.botao(this, Tr.t("Apagar"));
        erase.setOnClickListener(v -> type(CodigoConvite.apagar(code)));
        erase.setId(View.generateViewId());
        TvPecas.em(p, erase, 980, 708, 416, 92);
        codeGo = TvPecas.botao(this, Tr.t("Entrar"));
        codeGo.setOnClickListener(v -> enterCode());
        codeGo.setId(View.generateViewId());
        TvPecas.em(p, codeGo, 1412, 708, 416, 92);

        // o comando anda na grelha sem sair dela: para os lados e para cima pára na borda; para baixo, das colunas da esquerda vai a «Apagar» e das da direita a «Entrar»
        for (int i = 0; i < keys.length; i++) {
            int col = i % perRow;
            keys[i].setNextFocusLeftId(keys[col > 0 ? i - 1 : i].getId());
            keys[i].setNextFocusRightId(keys[col < perRow - 1 ? i + 1 : i].getId());
            keys[i].setNextFocusUpId(keys[i >= perRow ? i - perRow : i].getId());
            keys[i].setNextFocusDownId(i + perRow < keys.length ? keys[i + perRow].getId() : col < perRow / 2 ? erase.getId() : codeGo.getId());
        }
        erase.setNextFocusLeftId(erase.getId()); erase.setNextFocusRightId(codeGo.getId()); erase.setNextFocusDownId(erase.getId());
        erase.setNextFocusUpId(keys[keys.length - perRow + 1].getId());
        codeGo.setNextFocusLeftId(erase.getId()); codeGo.setNextFocusRightId(codeGo.getId()); codeGo.setNextFocusDownId(codeGo.getId());
        codeGo.setNextFocusUpId(keys[keys.length - perRow + 5].getId());

        TvPecas.em(p, TvPecas.txt(this, "‹  " + Tr.t("Voltar: outras formas de entrar"), 26, false, TvPecas.SEC), 96, 960, 0, 0);
        paintCode();
        return p;
    }

    private void paintCode() {
        for (int i = 0; i < slots.length; i++) {
            boolean filled = i < code.length();
            slots[i].setText(filled ? String.valueOf(code.charAt(i)) : "");
            android.graphics.drawable.LayerDrawable d = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                    Ui.round(i == code.length() ? 0xFFFFFFFF : filled ? TvTopBar.RED : 0x30FFFFFF, Ui.du(this, 12)), Ui.round(0xFF17171D, Ui.du(this, 12))});
            d.setLayerInset(1, 0, 0, 0, Math.max(3, Ui.du(this, 5)));
            slots[i].setBackground(d);
        }
        slotBox.setContentDescription(CodigoConvite.mostrar(code));
        int left = CodigoConvite.TAMANHO - code.length();
        String rule = Tr.t("Os hífenes entram sozinhos e não há 0, O, 1 nem I.");
        hint.setText(left == 0 ? Tr.t("Carrega em «Entrar».") : (left == 1 ? Tr.t("Falta 1.") : Tr.f("Faltam %d.", left)) + " " + rule);
        codeGo.setTextColor(TvPecas.cor(left == 0 ? 0xFFFFFFFF : 0xFF77777F, TvPecas.ESCURO));
    }

    private void type(String now) {
        boolean completed = now.length() == CodigoConvite.TAMANHO && code.length() < CodigoConvite.TAMANHO;
        code = now;
        codeStatus.setText("");
        paintCode();
        if (completed) codeGo.requestFocus();   // com os 12 escritos, o OK seguinte entra
    }

    // ---------- mudar de caminho ----------
    private void show(int m) {
        int before = mode;
        mode = m;
        View f = getCurrentFocus();
        if (f != null) ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(f.getWindowToken(), 0);
        caminhos.setVisibility(m == CAMINHOS ? View.VISIBLE : View.GONE);
        form.setVisibility(m == ENTRAR || m == CRIAR ? View.VISIBLE : View.GONE);
        codigo.setVisibility(m == CODIGO ? View.VISIBLE : View.GONE);
        status.setText("");
        codeStatus.setText("");
        View target;
        if (m == CAMINHOS) target = rows[before == CRIAR ? 1 : before == CODIGO ? 2 : 0];
        else if (m == CODIGO) target = firstKey;
        else {
            boolean mk = m == CRIAR;
            formTitle.setText(mk ? Tr.t("Criar conta") : Tr.t("Entrar"));
            sideTitle.setText(mk ? Tr.t("Quem pode criar conta") : Tr.t("A mesma conta do telemóvel"));
            sideText.setText(mk ? Tr.t("Só entram os e-mails autorizados pelo dono. Se o teu ainda não está, pede um código de convite.")
                    : Tr.t("Usa o e-mail e a palavra-passe com que entras no telemóvel."));
            go.setText(mk ? Tr.t("Criar conta") : Tr.t("Entrar"));
            ((TextView) form.findViewWithTag("passLabel")).setText(mk ? Tr.t("Palavra-passe (8 ou mais caracteres)") : Tr.t("Palavra-passe"));
            confirm.setVisibility(mk ? View.VISIBLE : View.GONE);
            confirmLabel.setVisibility(mk ? View.VISIBLE : View.GONE);
            confirm.setText("");
            password.setImeOptions(mk ? EditorInfo.IME_ACTION_NEXT : EditorInfo.IME_ACTION_DONE);
            formFocus();
            target = !mk && email.length() > 0 ? password : email;
        }
        focusLater(target);
    }

    /** um teclado físico (ou os números do comando) também escreve o código */
    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        if (mode == CODIGO && e.getAction() == android.view.KeyEvent.ACTION_DOWN) {
            if (e.getKeyCode() == android.view.KeyEvent.KEYCODE_DEL) { type(CodigoConvite.apagar(code)); return true; }
            char ch = (char) e.getUnicodeChar();
            if (CodigoConvite.ALFABETO.indexOf(Character.toUpperCase(ch)) >= 0) { type(CodigoConvite.juntar(code, ch)); return true; }
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    public void onBackPressed() {
        if (mode != CAMINHOS) { show(CAMINHOS); return; }
        super.onBackPressed();
    }

    private void enterCode() {
        codeStatus.setTextColor(TvPecas.ERRO);
        if (code.length() != CodigoConvite.TAMANHO) { codeStatus.setText(Tr.t("O código tem 12 letras e números.")); return; }
        codeStatus.setTextColor(TvPecas.SEC);
        codeStatus.setText(Tr.t("A entrar…"));
        codeGo.setEnabled(false);
        final android.content.Context c = getApplicationContext();
        final String typed = code;
        Net.async(() -> { Conta.codeLogin(c, typed); return true; }, (ok, err) -> {
            codeGo.setEnabled(true);
            if (err != null) {
                codeStatus.setTextColor(TvPecas.ERRO);
                codeStatus.setText(TvMsg.login(err));
                return;
            }
            finish();
        });
    }

    private void login() {
        String e = email.getText().toString().trim(), p = password.getText().toString();
        status.setTextColor(TvPecas.ERRO);
        if (e.isEmpty() || p.isEmpty()) { status.setText(Tr.t("Preenche o e-mail e a palavra-passe.")); return; }
        final boolean mk = mode == CRIAR;
        if (mk) {
            if (p.length() < 8 || p.length() > 200) { status.setText(Tr.t("A palavra-passe tem de ter entre 8 e 200 caracteres.")); return; }
            if (!p.equals(confirm.getText().toString())) { status.setText(Tr.t("As palavras-passe não são iguais.")); return; }
        }
        status.setTextColor(TvPecas.SEC);
        status.setText(mk ? Tr.t("A criar a conta…") : Tr.t("A entrar…"));
        go.setEnabled(false);
        final android.content.Context c = getApplicationContext();
        Net.async(() -> { if (mk) Conta.register(c, e, p); else Conta.login(c, e, p); return true; }, (ok, err) -> {
            go.setEnabled(true);
            if (err != null) {
                status.setTextColor(TvPecas.ERRO);
                status.setText(TvMsg.login(err));
                return;
            }
            finish();
        });
    }
}
