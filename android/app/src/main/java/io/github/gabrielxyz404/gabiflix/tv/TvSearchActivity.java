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
    private final List<TextView> segViews = new java.util.ArrayList<>();
    private int segSel;                   // 0 Tudo, 1 Filmes, 2 Séries
    private int phase;                    // o texto de estado: 0 nenhum, 1 «a procurar mais…», 2 final, 3 sem ligação para procurar mais
    private String statusQ = "";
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

        LinearLayout seg = new LinearLayout(this);   // Tudo · Filmes · Séries: filtra os resultados já obtidos (como nas páginas dos serviços)
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackground(Ui.round(0xFF1A1A1E, Ui.du(this, 12)));
        seg.setPadding(Ui.du(this, 6), Ui.du(this, 6), Ui.du(this, 6), Ui.du(this, 6));
        String[] names = {Tr.t("Tudo"), Tr.t("Filmes"), Tr.t("Séries")};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView t = Ui.textPx(this, names[i], 28, true, 0xFFE6E6EA);
            t.setGravity(android.view.Gravity.CENTER); t.setFocusable(true); t.setClickable(true);
            t.setPadding(Ui.du(this, 44), Ui.du(this, 12), Ui.du(this, 44), Ui.du(this, 12));
            t.setContentDescription(names[i]);
            t.setOnClickListener(v -> { segSel = idx; paintSeg(); applyFilter(); });
            seg.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            segViews.add(t);
        }
        paintSeg();
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.topMargin = Ui.dp(this, 10);
        root.addView(seg, sl);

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
        if (testQuery != null && getIntent().getBooleanExtra("gfTestQueryGrid", false)) { focusWhenResults = true; input.postDelayed(this::hideKeyboard, 1500); }   // como carregar em «Procurar»: o foco entra no primeiro resultado quando chega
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
            if (io.github.gabrielxyz404.gabiflix.BuildConfig.GF_BENCH) android.util.Log.i("GFTEST", "foco na grelha: n=" + adapter.getItemCount() + " item0=" + (h != null) + " tentativa=" + tries);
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
        if (q.length() < 2) { shown = new java.util.ArrayList<>(); phase = 0; adapter.set(null); status.setText(""); return; }
        status.setText(Tr.t("A procurar…"));
        final Set<String> lids = new HashSet<>();
        Net.async(() -> {
            // 1) nos catálogos do FramePlay, pelo nome em português (aparece já, sem esperar o Cinemeta); 2) no Cinemeta, para o resto
            List<JSONObject> local = LocalSearch.search(LocalSearch.index(), q, 40);
            for (JSONObject l : local) lids.add(l.optString("id"));
            if (!local.isEmpty()) Net.MAIN.post(() -> {
                if (my != seq || !alive()) return;
                show(local, q);
                phase = 1;
                refreshStatus();
                focusGridIfReady();
            });
            // 3) o addon TMDB pesquisa nos nomes da língua da app («a besta» -> «Beast»), ao mesmo tempo que o Cinemeta; ordem: local, TMDB, Cinemeta
            final java.util.concurrent.atomic.AtomicReference<List<JSONObject>> tm = new java.util.concurrent.atomic.AtomicReference<>();
            Thread tt = new Thread(() -> tm.set(Conta.tmdbSearch(LocalSearch.splitYear(q)[0])), "gf-tmdb");
            tt.setPriority(Thread.NORM_PRIORITY - 1); tt.start();
            List<JSONObject> cine = Conta.search(q);
            try { tt.join(10000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            return LocalSearch.merge(LocalSearch.merge(local, tm.get()), cine);
        }, (list, err) -> {
            if (my != seq || !alive()) return;
            if (list == null) {   // falhou (sem internet, servidor parado): diz isso em vez de "nada encontrado", e mantém o que já apareceu da busca local
                if (!shown.isEmpty()) { phase = 3; refreshStatus(); }
                else { phase = 0; status.setText(Tr.t("Não foi possível pesquisar. Verifica a ligação à internet.")); }
                return;
            }
            list = LocalSearch.clean(list, q, lids, LocalSearch.POSTER_FAILED);
            show(list, q);
            phase = 2;
            refreshStatus();
            if (list.isEmpty()) focusWhenResults = false; else focusGridIfReady();
        });
    }

    private List<JSONObject> shown = new java.util.ArrayList<>();
    private String shownQ = "";
    private final Runnable resort = () -> {
        if (!alive() || shown.isEmpty()) return;
        shown = LocalSearch.clean(shown, shownQ, new HashSet<String>(), LocalSearch.POSTER_FAILED);
        applyFilter();
    };

    /** põe a lista na grelha (nome igual ao termo primeiro, capas falhadas no fim) */
    private void show(List<JSONObject> list, String q) {
        shownQ = q;
        Set<String> all = new HashSet<>();
        for (JSONObject m : list) all.add(m.optString("id"));   // o que já passou pela limpeza não se volta a filtrar
        shown = LocalSearch.clean(list, q, all, LocalSearch.POSTER_FAILED);
        statusQ = q;
        applyFilter();
    }

    /** a grelha mostra só o tipo escolhido dos resultados já obtidos (sem nova pesquisa) e a contagem acompanha */
    private void applyFilter() {
        List<JSONObject> f = LocalSearch.byType(shown, segSel);
        adapter.set(f);
        refreshStatus();
    }

    private void refreshStatus() {
        int n = LocalSearch.byType(shown, segSel).size();
        if (phase == 1) status.setText(Tr.f("%d resultados · a procurar mais…", n));
        else if (phase == 2) status.setText(shown.isEmpty() ? Tr.f("Nada encontrado para \"%s\".", statusQ) : Tr.f("%d resultados", n));
        else if (phase == 3) status.setText(Tr.f("%d resultados · sem ligação para procurar mais", n));
    }

    /** o botão do filtro ativo a branco com texto escuro; o foco leva um anel (visível ao longe) */
    private void paintSeg() {
        int r = Ui.du(this, 8), ring = Math.max(3, Ui.du(this, 4));
        for (int i = 0; i < segViews.size(); i++) {
            TextView t = segViews.get(i);
            boolean on = i == segSel;
            android.graphics.drawable.GradientDrawable focused = Ui.round(0xFFFFFFFF, r); focused.setStroke(ring, 0xFFFFFFFF);
            android.graphics.drawable.StateListDrawable sd = new android.graphics.drawable.StateListDrawable();
            sd.addState(new int[]{android.R.attr.state_focused}, focused);
            sd.addState(new int[]{}, on ? Ui.round(0xFFFFFFFF, r) : Ui.round(0, r));
            t.setBackground(sd);
            t.setTextColor(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{0xFF13060A, on ? 0xFF13060A : 0xFFE6E6EA}));
            t.setSelected(on);
        }
    }

    @Override
    protected void onDestroy() {
        LocalSearch.onPosterFailed = null;
        Net.MAIN.removeCallbacks(resort);
        Net.MAIN.removeCallbacks(run);
        super.onDestroy();
    }
}
