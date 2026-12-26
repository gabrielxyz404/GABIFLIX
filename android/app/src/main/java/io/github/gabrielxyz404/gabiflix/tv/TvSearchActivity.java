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
    private int segSel;                   // 0 Tudo, 1 Filmes, 2 Séries, 3 «Com …» (a secção da pessoa, só quando o termo é um ator ou realizador)
    private LocalSearch.Person person;
    private List<JSONObject> with = new java.util.ArrayList<>();
    private android.widget.ImageView face;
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
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            TextView t = Ui.textPx(this, i < 3 ? names[i] : "", 28, true, 0xFFE6E6EA);
            if (i == 3) { t.setVisibility(android.view.View.GONE); t.setMaxLines(1); }
            t.setGravity(android.view.Gravity.CENTER); t.setFocusable(true); t.setClickable(true);
            t.setPadding(Ui.du(this, 44), Ui.du(this, 12), Ui.du(this, 44), Ui.du(this, 12));
            if (i < 3) t.setContentDescription(names[i]);
            t.setOnClickListener(v -> { segSel = idx; paintSeg(); applyFilter(); });
            seg.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            segViews.add(t);
        }
        paintSeg();
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.topMargin = Ui.dp(this, 10);
        root.addView(seg, sl);

        status = Ui.text(this, "", 16, false, Ui.MUTED);
        status.setPadding(Ui.dp(this, 4), 0, 0, 0);
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(android.view.Gravity.CENTER_VERTICAL);
        line.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
        face = new android.widget.ImageView(this);   // a foto da pessoa, ao lado da contagem
        face.setVisibility(android.view.View.GONE);
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
        fl.rightMargin = Ui.dp(this, 8);
        line.addView(face, fl);
        line.addView(status);
        root.addView(line);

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
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getKeyCode() >= KeyEvent.KEYCODE_DPAD_UP && e.getKeyCode() <= KeyEvent.KEYCODE_DPAD_RIGHT) {
            android.view.View f = getCurrentFocus();
            if (f != null && f != input && grid.findContainingItemView(f) != null) {
                if (PosterAdapter.gridMove(grid, f, e.getKeyCode())) return true;   // o cartão certo pela conta, mesmo com o comando depressa; por cima sai como sempre
                PosterAdapter.desiste(grid);
            }
        }
        return super.dispatchKeyEvent(e);
    }

    /** com resultados na grelha e a pessoa à espera deles: o foco entra no primeiro título */
    private void focusGridIfReady() {
        if (!focusWhenResults || phase == 0 || adapter.getItemCount() == 0) return;   // phase 0: na grelha ainda estão os resultados da pesquisa anterior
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
        if (q.length() < 2) { shown = new java.util.ArrayList<>(); setPerson(null); phase = 0; grid.setAlpha(1f); adapter.set(null); status.setText(""); return; }
        status.setText(Tr.t("A procurar…"));
        phase = 0;
        grid.setAlpha(adapter.getItemCount() > 0 ? 0.35f : 1f);   // os resultados anteriores ficam apagados até chegarem os novos, todos de uma vez
        final Set<String> lids = new HashSet<>();
        final java.util.concurrent.atomic.AtomicReference<List<JSONObject>> here = new java.util.concurrent.atomic.AtomicReference<>();
        final List<JSONObject> raws = java.util.Collections.synchronizedList(new java.util.ArrayList<>()), cineFound = new java.util.ArrayList<>();
        final java.util.concurrent.atomic.AtomicReference<PesquisaRegra.Termos> termos = new java.util.concurrent.atomic.AtomicReference<>();
        Net.async(() -> {
            // 1) nos catálogos do FramePlay, pelo nome em português; 2) no Cinemeta, para o resto. Aparece tudo junto no fim; só se demorar mais de WAIT_MS é que os do FramePlay aparecem antes
            final List<LocalSearch.Entry> index = LocalSearch.index();
            final String[] sp = LocalSearch.splitYear(q);
            // o que se escreveu -> os mesmos termos em qualquer língua («homem aranha» = «spider man»); sem se reconhecer, tal e qual
            final PesquisaRegra.Termos t = LocalSearch.termos(index, q), ty = sp[1].isEmpty() ? t : LocalSearch.termos(index, sp[0]);
            termos.set(ty);
            List<JSONObject> local = LocalSearch.search(index, q, 60, t);
            for (JSONObject l : local) lids.add(l.optString("id"));
            here.set(local);
            if (!local.isEmpty()) Net.MAIN.postDelayed(() -> {
                if (my != seq || !alive() || phase != 0) return;
                grid.setAlpha(1f);
                setPerson(null);
                show(local, q, termos.get());
                phase = 1;
                refreshStatus();
                focusGridIfReady();
            }, WAIT_MS);
            // 3) o addon TMDB pesquisa nos nomes da língua da app («a besta» -> «Beast»), ao mesmo tempo que o Cinemeta; ordem: local, TMDB, Cinemeta
            final java.util.concurrent.atomic.AtomicReference<List<JSONObject>> tm = new java.util.concurrent.atomic.AtomicReference<>();
            Thread tt = new Thread(() -> tm.set(Conta.tmdbSearch(ty.como.isEmpty() ? java.util.Collections.singletonList(sp[0]) : ty.fora, Tr.lang(), u -> Net.get(u, 8000), raws)), "gf-tmdb");
            tt.setPriority(Thread.NORM_PRIORITY - 1); tt.start();
            List<JSONObject> cine = Conta.search(t.como.isEmpty() ? java.util.Collections.singletonList(q) : t.fora, Net::get);
            try { tt.join(10000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            synchronized (cineFound) { cineFound.addAll(cine); }
            return LocalSearch.merge(LocalSearch.merge(local, tm.get()), cine);
        }, (list, err) -> {
            if (my != seq || !alive()) return;
            grid.setAlpha(1f);
            if (list == null) {   // falhou (sem internet, servidor parado): diz isso em vez de "nada encontrado", e mostra os da busca local
                List<JSONObject> own = here.get();
                if (own != null && !own.isEmpty()) { if (phase == 0) { setPerson(null); show(own, q, termos.get()); } phase = 3; refreshStatus(); focusGridIfReady(); }
                else { phase = 0; shown = new java.util.ArrayList<>(); setPerson(null); adapter.set(null); status.setText(Tr.t("Não foi possível pesquisar. Verifica a ligação à internet.")); }
                return;
            }
            list = LocalSearch.clean(list, q, lids, LocalSearch.POSTER_FAILED, termos.get());
            List<JSONObject> raw, cine;
            synchronized (raws) { raw = new java.util.ArrayList<>(raws); }
            synchronized (cineFound) { cine = new java.util.ArrayList<>(cineFound); }
            PesquisaRegra.Termos tt = termos.get();
            LocalSearch.Person p = tt != null && "saga".equals(tt.como) ? null : LocalSearch.person(raw, LocalSearch.splitYear(q)[0]);
            boolean onGrid = grid.hasFocus();
            setPerson(null);   // a pessoa da pesquisa anterior
            show(list, q, termos.get());
            if (p != null) {
                LocalSearch.Split s = LocalSearch.split(p, shown, cine, lids, q, tt);
                shown = s.titles; with = s.with;
                if (with.isEmpty()) setPerson(null);
                else { setPerson(p); if (s.personFirst) { segSel = 3; paintSeg(); } }
                applyFilter();
                if (onGrid && !grid.hasFocus()) focusGridFirst(0);
            }
            phase = 2;
            refreshStatus();
            if (adapter.getItemCount() == 0) focusWhenResults = false; else focusGridIfReady();
        });
    }

    private static final long WAIT_MS = 6000;
    private List<JSONObject> shown = new java.util.ArrayList<>();
    private String shownQ = "";
    private PesquisaRegra.Termos shownT;
    private final Runnable resort = () -> {
        if (!alive() || shown.isEmpty()) return;
        if (person == null) shown = LocalSearch.clean(shown, shownQ, new HashSet<String>(), LocalSearch.POSTER_FAILED, shownT);
        else java.util.Collections.sort(shown, (a, b) -> Boolean.compare(LocalSearch.POSTER_FAILED.contains(a.optString("id")), LocalSearch.POSTER_FAILED.contains(b.optString("id"))));   // a ordem (títulos primeiro) fica
        applyFilter();
    };

    /** põe a lista na grelha (nome igual ao termo primeiro, capas falhadas no fim) */
    private void show(List<JSONObject> list, String q, PesquisaRegra.Termos t) {
        shownQ = q; shownT = t;
        Set<String> all = new HashSet<>();
        for (JSONObject m : list) all.add(m.optString("id"));   // o que já passou pela limpeza não se volta a filtrar
        shown = LocalSearch.clean(list, q, all, LocalSearch.POSTER_FAILED, t);
        statusQ = q;
        applyFilter();
    }

    /** o 4.º botão («Com Pedro Pascal») e a foto; null esconde-os (e sai da secção) */
    private void setPerson(LocalSearch.Person p) {
        person = p;
        TextView t = segViews.get(3);
        if (p == null) {
            with = new java.util.ArrayList<>();
            face.setVisibility(android.view.View.GONE);
            t.setVisibility(android.view.View.GONE);
            if (segSel == 3) { segSel = 0; paintSeg(); }
            return;
        }
        String label = Tr.f(p.director ? "Realizado por %s" : "Com %s", p.name);
        t.setText(label); t.setContentDescription(label); t.setVisibility(android.view.View.VISIBLE);
    }

    /** a grelha mostra só o tipo escolhido dos resultados já obtidos (sem nova pesquisa) e a contagem acompanha */
    private void applyFilter() {
        adapter.set(current());
        boolean faceOn = segSel == 3 && person != null && !person.photo.isEmpty();
        face.setVisibility(faceOn ? android.view.View.VISIBLE : android.view.View.GONE);
        if (faceOn) com.bumptech.glide.Glide.with(TvImages.safe(this)).load(person.photo).circleCrop().into(face);
        refreshStatus();
    }

    /** «Com …» ou os resultados por título; sem nenhum título (tudo é da pessoa), «Tudo» mostra o que é dela */
    private List<JSONObject> current() {
        if (segSel == 3) return with;
        return LocalSearch.byType(shown.isEmpty() ? with : shown, segSel);
    }

    private void refreshStatus() {
        int n = current().size();
        if (segSel == 3 && person != null) status.setText(Tr.f(person.director ? "%1$d títulos realizados por %2$s" : "%1$d títulos com %2$s", n, person.name));
        else if (phase == 1) status.setText(Tr.f("%d resultados · a procurar mais…", n));
        else if (phase == 2) status.setText(shown.isEmpty() && with.isEmpty() ? Tr.f("Nada encontrado para \"%s\".", statusQ) : Tr.f("%d resultados", n));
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
