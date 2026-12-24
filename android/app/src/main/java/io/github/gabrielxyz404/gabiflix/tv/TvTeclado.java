package io.github.gabrielxyz404.gabiflix.tv;

import android.app.Activity;
import android.app.Dialog;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Teclado da própria app, para a TV não depender do teclado do sistema (no Fire TV há campos em que ele nunca aparece).
 * Ecrã inteiro, com o texto sempre à vista por cima das teclas, no aspeto do teclado do código de convite.
 * O que se escreve vai logo para o campo; Voltar fecha só o teclado; «Concluir» chama o que o ecrã pedir.
 */
final class TvTeclado extends Dialog {

    static final int NOME = 0, EMAIL = 1, PASSE = 2;

    private static final String[] LETRAS = {"abcdefghijklm", "nopqrstuvwxyz", "0123456789-'."};
    /** e-mail e palavra-passe: com @ . _ - à vista */
    private static final String[] LETRAS_CONTA = {"abcdefghijklm", "nopqrstuvwxyz", "0123456789@._", "-+"};
    private static final String[] ACENTOS = {"áàâãäæçéèêëíì", "îïñóòôõöœúùûü", "ÿß¿¡"};
    private static final String[] SINAIS = {"!\"#$%&'()*+,-", "./:;<=>?@[\\]^", "_`{|}~"};

    private final EditText campo;
    private final int tipo, limite;
    private final Runnable feito;
    private final FrameLayout teclas;
    private final TextView visor, conta;
    private String[] pagina;
    private Runnable redesenhar;
    private String texto;
    /** Maiúsculas: no nome vale para a letra seguinte (null = automático); nos outros fica ligado até se carregar outra vez */
    private Boolean maiusculas;

    static TvTeclado abrir(Activity a, EditText campo, String titulo, int tipo, int limite, Runnable feito) {
        if (a.isFinishing() || a.isDestroyed()) return null;
        TvTeclado t = new TvTeclado(a, campo, titulo, tipo, limite, feito);
        t.show();
        return t;
    }

    /** cima e baixo a partir de um campo de texto: passa sempre à peça vizinha. Sem isto, no Android 9 (Fire OS 7) o campo com texto guarda a seta para o
     *  cursor e o foco não sai dele. */
    static boolean sairDoCampo(View campo, int tecla, KeyEvent e) {
        if (tecla != KeyEvent.KEYCODE_DPAD_UP && tecla != KeyEvent.KEYCODE_DPAD_DOWN) return false;
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            View vizinho = campo.focusSearch(tecla == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP : View.FOCUS_DOWN);
            if (vizinho != null && vizinho != campo) vizinho.requestFocus();
        }
        return true;
    }

    private TvTeclado(Activity a, EditText campo, String titulo, int tipo, int limite, Runnable feito) {
        super(a, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        this.campo = campo;
        this.tipo = tipo;
        this.limite = limite;
        this.feito = feito;
        texto = campo.getText().toString();
        FrameLayout p = new FrameLayout(a);
        p.setBackgroundColor(TvPecas.NOITE);
        TvPecas.em(p, TvPecas.marca(a, 48), 96, 56, 0, 0);
        TvPecas.em(p, TvPecas.titulo(a, titulo, 52), 160, 140, 1200, 0);
        conta = TvPecas.em(p, TvPecas.txt(a, "", 28, false, TvPecas.SEC), 1560, 162, 200, 0);
        conta.setGravity(Gravity.END);
        visor = TvPecas.em(p, TvPecas.txt(a, "", 44, true, 0xFFFFFFFF), 160, 220, 1600, 96);
        visor.setGravity(Gravity.CENTER_VERTICAL);
        visor.setSingleLine(true);
        visor.setEllipsize(TextUtils.TruncateAt.START);
        visor.setPadding(Ui.du(a, 30), 0, Ui.du(a, 30), 0);
        visor.setBackground(Ui.round(0xFF26262F, Ui.du(a, 18)));
        teclas = TvPecas.em(p, new FrameLayout(a), 0, 0, 1920, 1080);
        setContentView(p, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        pagina = letras();
        pintar();
        montar(null);
    }

    private String[] letras() { return tipo == NOME ? LETRAS : LETRAS_CONTA; }

    private boolean maiuscula() {
        if (maiusculas != null) return maiusculas;
        return tipo == NOME && TecladoTexto.comecaPalavra(texto);
    }

    private String caso(char c) {
        String s = String.valueOf(c);
        return maiuscula() && c != 'ß' ? s.toUpperCase(Locale.ROOT) : s;
    }

    private TextView tecla(String rotulo, float x, float y, float w, float letra) {
        TextView k = TvPecas.botao(getContext(), rotulo);
        k.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.du(getContext(), letra));
        k.setId(View.generateViewId());
        TvPecas.em(teclas, k, x, y, w, 88);
        return k;
    }

    /** desenha a página atual; {@code foco} = rótulo da tecla de baixo que fica com o foco (null = a primeira letra) */
    private void montar(String foco) {
        teclas.removeAllViews();
        final List<List<View>> linhas = new ArrayList<>();
        final List<float[]> centros = new ArrayList<>();
        final List<TextView> caracteres = new ArrayList<>();
        final List<Character> letraDe = new ArrayList<>();
        for (int r = 0; r < pagina.length; r++) {
            List<View> linha = new ArrayList<>();
            float[] cx = new float[pagina[r].length()];
            for (int i = 0; i < pagina[r].length(); i++) {
                final char c = pagina[r].charAt(i);
                float x = 160 + i * 124;
                final TextView k = tecla(caso(c), x, 344 + r * 100, 112, 38);
                k.setOnClickListener(v -> escrever(caso(c)));
                caracteres.add(k);
                letraDe.add(c);
                linha.add(k);
                cx[i] = x + 56;
            }
            linhas.add(linha);
            centros.add(cx);
        }
        redesenhar = () -> { for (int i = 0; i < caracteres.size(); i++) caracteres.get(i).setText(caso(letraDe.get(i))); };

        List<String> nomes = new ArrayList<>();
        List<Integer> larguras = new ArrayList<>();
        List<Runnable> acoes = new ArrayList<>();
        nomes.add(Tr.t("Maiúsculas")); larguras.add(270); acoes.add(() -> { maiusculas = !maiuscula(); redesenhar.run(); });
        if (pagina != letras()) { nomes.add("ABC"); larguras.add(150); acoes.add(() -> mudar(letras(), "ABC")); }
        if (tipo != EMAIL && pagina != ACENTOS) { nomes.add("áéí"); larguras.add(150); acoes.add(() -> mudar(ACENTOS, "áéí")); }
        if (tipo != NOME && pagina != SINAIS) { nomes.add("#+="); larguras.add(150); acoes.add(() -> mudar(SINAIS, "#+=")); }
        if (tipo != EMAIL) { nomes.add(Tr.t("Espaço")); larguras.add(tipo == NOME ? 420 : 280); acoes.add(() -> escrever(" ")); }
        nomes.add(Tr.t("Apagar")); larguras.add(240); acoes.add(this::apagar);
        nomes.add(Tr.t("Concluir")); larguras.add(270); acoes.add(this::concluir);
        int total = -12;
        for (int w : larguras) total += w + 12;
        List<View> baixo = new ArrayList<>();
        float[] bx = new float[nomes.size()];
        float x = (1920 - total) / 2f;
        View comFoco = null;
        for (int i = 0; i < nomes.size(); i++) {
            TextView k = tecla(nomes.get(i), x, 772, larguras.get(i), 30);
            final Runnable acao = acoes.get(i);
            k.setOnClickListener(v -> acao.run());
            baixo.add(k);
            bx[i] = x + larguras.get(i) / 2f;
            x += larguras.get(i) + 12;
            if (nomes.get(i).equals(foco)) comFoco = k;
        }
        // ao mudar de página o botão carregado pode desaparecer: o foco fica no «ABC», que o substitui
        if (foco != null && comFoco == null) comFoco = baixo.get(1);
        linhas.add(baixo);
        centros.add(bx);

        // o comando anda na grelha sem sair dela; para cima e para baixo vai à tecla mais próxima na horizontal
        for (int r = 0; r < linhas.size(); r++) {
            List<View> linha = linhas.get(r);
            for (int i = 0; i < linha.size(); i++) {
                View k = linha.get(i);
                float cx = centros.get(r)[i];
                k.setNextFocusLeftId(linha.get(Math.max(0, i - 1)).getId());
                k.setNextFocusRightId(linha.get(Math.min(linha.size() - 1, i + 1)).getId());
                k.setNextFocusUpId(r == 0 ? k.getId() : linhas.get(r - 1).get(perto(centros.get(r - 1), cx)).getId());
                k.setNextFocusDownId(r == linhas.size() - 1 ? k.getId() : linhas.get(r + 1).get(perto(centros.get(r + 1), cx)).getId());
            }
        }
        final View alvo = comFoco != null ? comFoco : linhas.get(0).get(0);
        alvo.requestFocus();
        alvo.post(alvo::requestFocus);
    }

    private static int perto(float[] centros, float x) {
        int m = 0;
        for (int i = 1; i < centros.length; i++) if (Math.abs(centros[i] - x) < Math.abs(centros[m] - x)) m = i;
        return m;
    }

    private void mudar(String[] nova, String botao) {
        pagina = nova;
        montar(botao);
    }

    private void escrever(String c) {
        texto = TecladoTexto.juntar(texto, c, limite, tipo == NOME);
        if (tipo == NOME) maiusculas = null;
        mudou();
    }

    private void apagar() {
        texto = TecladoTexto.apagar(texto);
        if (tipo == NOME) maiusculas = null;
        mudou();
    }

    private void mudou() {
        campo.setText(texto);
        campo.setSelection(campo.length());
        pintar();
        if (redesenhar != null) redesenhar.run();
    }

    private void pintar() {
        String v = texto;
        if (tipo == PASSE) v = new String(new char[texto.length()]).replace('\0', '•');
        visor.setText(v + "|");
        visor.setContentDescription(v);
        conta.setText(limite > 0 ? texto.length() + "/" + limite : "");
    }

    private void concluir() {
        dismiss();
        if (feito != null) feito.run();
    }

    /** um teclado físico (ou o do comando pelo telemóvel, que manda teclas) também escreve */
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int key = e.getKeyCode();
        if (e.getAction() == KeyEvent.ACTION_MULTIPLE && key == KeyEvent.KEYCODE_UNKNOWN && e.getCharacters() != null) {
            escrever(e.getCharacters());
            return true;
        }
        if (key == KeyEvent.KEYCODE_DEL) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) apagar();
            return true;
        }
        if (key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            if (e.getAction() == KeyEvent.ACTION_UP) concluir();
            return true;
        }
        int c = e.getUnicodeChar();
        if (c >= 32 && key != KeyEvent.KEYCODE_DPAD_CENTER) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) escrever(new String(Character.toChars(c)));
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
}
