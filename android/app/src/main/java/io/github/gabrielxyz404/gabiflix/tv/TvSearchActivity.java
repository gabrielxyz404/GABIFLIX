package io.github.gabrielxyz404.gabiflix.tv;

import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONObject;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Pesquisa de filmes e séries. */
public class TvSearchActivity extends TvBase {

    private EditText input;
    private TextView status;
    private PosterAdapter adapter;
    private RecyclerView grid;
    private int seq = 0;
    private final Runnable run = this::search;
    private boolean focusWhenResults;     // a pessoa carregou em "Procurar" e ainda espera pelos resultados para entrar na grelha

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (getIntent().getBooleanExtra("library", false)) {   // o Mais Tarde já não é a pesquisa com o campo escondido: tem o seu ecrã
            android.content.Intent i = new android.content.Intent(this, TvLibraryActivity.class);
            if (getIntent().getExtras() != null) i.putExtras(getIntent().getExtras());
            startActivity(i);
            finish();
            overridePendingTransition(io.github.gabrielxyz404.gabiflix.R.anim.gf_in, io.github.gabrielxyz404.gabiflix.R.anim.gf_stay);
            return;
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.safeX(this), Ui.safeY(this), Ui.safeX(this), 0);   // zona segura (5 %)

        input = new EditText(this);
        input.setHint(Tr.t("Pesquisar filmes e séries"));
        input.setHintTextColor(0x80FFFFFF);
        input.setTextColor(Ui.TEXT);
        input.setTextSize(20);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setPadding(Ui.dp(this, 18), Ui.dp(this, 12), Ui.dp(this, 18), Ui.dp(this, 12));
        android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
        android.graphics.drawable.GradientDrawable on = Ui.round(0xFF232327, Ui.dp(this, 10));
        on.setStroke(Ui.dp(this, 3), 0xFFFFFFFF);
        bg.addState(new int[]{android.R.attr.state_focused}, on);
        bg.addState(new int[]{}, Ui.round(0xFF232327, Ui.dp(this, 10)));
        input.setBackground(bg);
        input.setOnEditorActionListener((v, id, ev) -> {
            if (id == EditorInfo.IME_ACTION_SEARCH || id == EditorInfo.IME_ACTION_DONE || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                Net.MAIN.removeCallbacks(run);
                search();
                hideKeyboard();
                // o foco vai para a grelha quando o PRIMEIRO resultado chega (os resultados ainda não estão lá no instante do "Procurar")
                focusWhenResults = true;
                focusGridIfReady();
                return true;
            }
            return false;
        });
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            @Override public void onTextChanged(CharSequence s, int a, int c, int d) {}
            @Override public void afterTextChanged(Editable s) { focusWhenResults = false; Net.MAIN.removeCallbacks(run); Net.MAIN.postDelayed(run, 700); }
        });
        root.addView(input, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        status = Ui.text(this, "", 16, false, Ui.MUTED);
        status.setPadding(Ui.dp(this, 4), Ui.dp(this, 12), 0, Ui.dp(this, 4));
        root.addView(status);

        FrameLayout box = new FrameLayout(this);
        grid = PosterAdapter.list(this);
        grid.setPadding(0, 0, 0, Ui.safeY(this));
        PosterAdapter.Grid gm = new PosterAdapter.Grid(this, PosterAdapter.span(this, Ui.POSTER_W, Math.round(Ui.safeX(this) / getResources().getDisplayMetrics().density)));
        grid.setLayoutManager(gm);
        PosterAdapter.armExtra(grid, gm, Ui.dp(this, 175));
        adapter = new PosterAdapter(Ui.POSTER_W, Ui.POSTER_H);
        grid.setItemViewCacheSize(PosterAdapter.span(this, Ui.POSTER_W, Math.round(Ui.safeX(this) / getResources().getDisplayMetrics().density)) * 2);
        grid.getRecycledViewPool().setMaxRecycledViews(0, 40);
        grid.setAdapter(adapter);
        box.addView(grid);
        root.addView(box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        LocalSearch.warm();
        LocalSearch.onPosterFailed = () -> { Net.MAIN.removeCallbacks(resort); Net.MAIN.postDelayed(resort, 600); };   // uma capa falhou de vez: reordena (sem repetir a cada uma)
        String testQuery = io.github.gabrielxyz404.gabiflix.BuildConfig.GF_BENCH ? getIntent().getStringExtra("gfTestQuery") : null; // só nos testes automáticos
        if (testQuery != null) input.setText(testQuery);
        input.requestFocus();
        input.postDelayed(() -> {
            InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (im != null) im.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
        }, 250);
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN) {
            android.view.View f = getCurrentFocus();
            if (f != null && f != input && PosterAdapter.gridDown(grid, f)) return true;   // última linha mais curta: vai ao último título
        }
        return super.dispatchKeyEvent(e);
    }

    /** com resultados na grelha e a pessoa à espera deles: o foco entra no primeiro título */
    private void focusGridIfReady() {
        if (!focusWhenResults || adapter.getItemCount() == 0) return;
        focusWhenResults = false;
        focusGridFirst(0);
    }

    private void focusGridFirst(int tries) {
        grid.post(() -> {
            if (!alive()) return;
            RecyclerView.ViewHolder h = grid.findViewHolderForAdapterPosition(0);
            if (h != null) h.itemView.requestFocus();
            else if (tries < 15) grid.postDelayed(() -> focusGridFirst(tries + 1), 30);
            else grid.requestFocus();
        });
    }

    private void hideKeyboard() {
        InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(input.getWindowToken(), 0);
    }

    private void search() {
        String q = input.getText().toString().trim();
        final int my = ++seq;
        if (q.length() < 2) { adapter.set(null); status.setText(""); return; }
        status.setText(Tr.t("A procurar…"));
        final Set<String> lids = new HashSet<>();
        Net.async(() -> {
            // 1) nos catálogos do FramePlay, pelo nome em português (aparece já, sem esperar o Cinemeta); 2) no Cinemeta, para o resto
            List<JSONObject> local = LocalSearch.search(LocalSearch.index(), q, 40);
            for (JSONObject l : local) lids.add(l.optString("id"));
            if (!local.isEmpty()) Net.MAIN.post(() -> {
                if (my != seq || !alive()) return;
                show(local, q);
                status.setText(Tr.f("%d resultados · a procurar mais…", local.size()));
                focusGridIfReady();
            });
            return LocalSearch.merge(local, Conta.search(q));
        }, (list, err) -> {
            if (my != seq || !alive()) return;
            if (list == null) {   // falhou (sem internet, servidor parado): diz isso em vez de "nada encontrado", e mantém o que já apareceu da busca local
                status.setText(adapter.getItemCount() > 0 ? Tr.f("%d resultados · sem ligação para procurar mais", adapter.getItemCount()) : Tr.t("Não foi possível pesquisar. Verifica a ligação à internet."));
                return;
            }
            list = LocalSearch.clean(list, q, lids, LocalSearch.POSTER_FAILED);
            show(list, q);
            status.setText(list.isEmpty() ? Tr.f("Nada encontrado para \"%s\".", q) : Tr.f("%d resultados", list.size()));
            if (list.isEmpty()) focusWhenResults = false; else focusGridIfReady();
        });
    }

    private List<JSONObject> shown = new java.util.ArrayList<>();
    private String shownQ = "";
    private final Runnable resort = () -> {
        if (!alive() || shown.isEmpty()) return;
        shown = LocalSearch.clean(shown, shownQ, new HashSet<String>(), LocalSearch.POSTER_FAILED);
        adapter.set(shown);
    };

    /** põe a lista na grelha (nome igual ao termo primeiro, capas falhadas no fim) */
    private void show(List<JSONObject> list, String q) {
        shownQ = q;
        Set<String> all = new HashSet<>();
        for (JSONObject m : list) all.add(m.optString("id"));   // o que já passou pela limpeza não se volta a filtrar
        shown = LocalSearch.clean(list, q, all, LocalSearch.POSTER_FAILED);
        adapter.set(shown);
    }

    @Override
    protected void onDestroy() {
        LocalSearch.onPosterFailed = null;
        Net.MAIN.removeCallbacks(resort);
        Net.MAIN.removeCallbacks(run);
        super.onDestroy();
    }
}
