package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Mais Tarde da TV: a lista de desejos (filmes e séries guardados para ver depois), navegável só com o comando.
 * Filtros no topo (Tudo, Filmes, Séries e a ordem) e uma grelha de cartazes igual à das páginas de serviço (mesmo cartão, mesmo aro branco de foco, mais de 12 títulos por ecrã).
 * O título e o ano do cartão com foco aparecem no cabeçalho. OK abre a ficha e OK longo (ou a tecla Menu) abre a folha de opções
 * (abrir, marcar como visto, selecionar vários, remover), como no Continuar a ver. As regras estão em {@link LibraryModel}.
 */
public class TvLibraryActivity extends TvBase {

    private static final String NE_PREFS = "gf-tv-newep";

    // dados
    private List<JSONObject> all = new ArrayList<>();
    private volatile Map<String, LocalSearch.Entry> idx;
    private boolean idxGaveUp, loaded;
    private JSONObject ne = new JSONObject();
    private boolean neRunning;

    // estado
    private int fType = LibraryModel.ALL, sort = LibraryModel.SORT_RECENT;
    private boolean selecting;
    private final Set<String> picked = new LinkedHashSet<>();
    private List<LibraryModel.Row> rows = new ArrayList<>();
    private boolean resumedOnce, firstFocus = true;
    private String lastFocusId;

    // vistas
    private View skel;
    private TextView statusView, hintText, focusInfo, loginBtn, exploreBtn;
    private final TextView[] chip = new TextView[4];
    private LinearLayout chipsRow, hintBar;
    private RecyclerView list;
    private Cells adapter;
    private LinearLayout emptyBox;
    private FrameLayout body;
    private LinearLayout filterEmpty;
    private TextView filterEmptyTitle;

    private final Retry libRetry = new Retry(this::load);

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ne = readNe();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.safeX(this), Ui.safeY(this), Ui.safeX(this), Ui.safeY(this));   // zona segura (5 %): nada de texto ou botões na borda do televisor

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.BOTTOM);
        TextView title = Ui.text(this, Tr.t("Mais Tarde"), 26, true, Ui.TEXT);
        TvHomeActivity.outfit(title, 700);
        head.addView(title);
        focusInfo = Ui.text(this, "", 15, true, Ui.TEXT);   // o título (e o ano) do cartão com foco: os cartazes não trazem texto
        TvHomeActivity.outfit(focusInfo, 600);
        focusInfo.setSingleLine(true);
        focusInfo.setEllipsize(TextUtils.TruncateAt.END);
        focusInfo.setGravity(Gravity.END);
        focusInfo.setPadding(Ui.dp(this, 24), 0, Ui.dp(this, 4), Ui.dp(this, 3));
        head.addView(focusInfo, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        chipsRow = new LinearLayout(this);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsRow.setGravity(Gravity.CENTER_VERTICAL);
        chipsRow.setClipChildren(false);
        chipsRow.setClipToPadding(false);
        chipsRow.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        for (int i = 0; i < chip.length; i++) {
            final int k = i;
            chip[i] = chipView();
            chip[i].setOnClickListener(v -> onChip(k));
            chip[i].setOnKeyListener((v, code, ev) -> {
                if (ev.getAction() != KeyEvent.ACTION_DOWN) return code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN;
                if (code == KeyEvent.KEYCODE_DPAD_DOWN) { focusList(); return true; }
                if (code == KeyEvent.KEYCODE_DPAD_UP) return true;   // nada por cima
                return false;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, i == 2 ? 20 : 10);   // um espaço entre os filtros de tipo e a ordem
            chipsRow.addView(chip[i], lp);
        }
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cl.topMargin = Ui.dp(this, 8);
        root.addView(chipsRow, cl);

        body = new FrameLayout(this);
        body.setClipChildren(false);
        list = PosterAdapter.list(this);
        int span = PosterAdapter.span(this, Ui.POSTER_W, Math.round(Ui.safeX(this) / getResources().getDisplayMetrics().density) + 4);   // as mesmas colunas das grades dos serviços
        PosterAdapter.Grid gm = new PosterAdapter.Grid(this, span);
        list.setLayoutManager(gm);
        list.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 12));
        list.setItemViewCacheSize(span * 2);
        list.getRecycledViewPool().setMaxRecycledViews(0, 40);
        adapter = new Cells();
        list.setAdapter(adapter);
        body.addView(list, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        PosterAdapter.armExtra(list, gm, Ui.dp(this, 175));

        statusView = Ui.text(this, Tr.t("A carregar…"), 18, false, Ui.MUTED);
        TvHomeActivity.outfit(statusView, 500);
        statusView.setGravity(Gravity.CENTER);
        body.addView(statusView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // enquanto a biblioteca carrega: a grelha de cartões-esqueleto nas mesmas colunas e margens da lista real (em vez do texto «A carregar…»)
        skel = Skeleton.grid(this, span, 3, Ui.POSTER_W, Ui.POSTER_H, 10, Ui.dp(this, 4), Ui.dp(this, 8));
        body.addView(skel);
        // sem conta: um botão «Entrar» em vez de uma frase cinzenta sem saída
        loginBtn = Ui.button(this, Tr.t("Entrar"), 0xFFFFFFFF, 0xFF000000);
        loginBtn.setOnClickListener(v -> startActivity(new android.content.Intent(this, TvLoginActivity.class)));
        loginBtn.setVisibility(View.GONE);
        FrameLayout.LayoutParams ll = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        ll.topMargin = Ui.dp(this, 70);
        body.addView(loginBtn, ll);

        filterEmpty = new LinearLayout(this);
        filterEmpty.setOrientation(LinearLayout.VERTICAL);
        filterEmpty.setGravity(Gravity.CENTER);
        filterEmptyTitle = Ui.text(this, "", 22, true, Ui.TEXT);
        TvHomeActivity.outfit(filterEmptyTitle, 700);
        filterEmptyTitle.setGravity(Gravity.CENTER);
        filterEmpty.addView(filterEmptyTitle);
        TextView fe2 = Ui.text(this, Tr.t("Nenhum título corresponde a estes filtros. Carrega em cima para escolher outro."), 15, false, Ui.MUTED);
        fe2.setGravity(Gravity.CENTER);
        fe2.setPadding(0, Ui.dp(this, 8), 0, 0);
        filterEmpty.addView(fe2);
        filterEmpty.setVisibility(View.GONE);
        body.addView(filterEmpty, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        emptyBox = buildEmpty();
        emptyBox.setVisibility(View.GONE);
        body.addView(emptyBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        hintBar = new LinearLayout(this);
        hintBar.setOrientation(LinearLayout.HORIZONTAL);
        hintBar.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(hintBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 40)));
        setContentView(root);
        paintHint();
        paintChips();
        showStatus(Tr.t("A carregar…"));
        load();
    }

    // ---------- dados ----------

    private void load() {
        if (!Conta.loggedIn(this)) {
            chipsRow.setVisibility(View.INVISIBLE);
            showStatus(Tr.t("Entra na tua conta para ver o Mais Tarde."));
            loginBtn.setVisibility(View.VISIBLE);
            focusLater(loginBtn);
            return;
        }
        loginBtn.setVisibility(View.GONE);
        final Context c = getApplicationContext();
        Net.async(() -> new ArrayList<>(Conta.library(c, Conta.LIBRARY_TTL_MS).values()), (l, err) -> {
            if (!alive()) return;
            if (l == null) {
                if (!loaded) showStatus(Tr.t("Não foi possível carregar. A tentar de novo…"));
                libRetry.fail();   // repete-se sozinho (2, 5 e 15 s, e quando a rede volta)
                return;
            }
            libRetry.ok();
            all = l;
            boolean first = !loaded;
            loaded = true;
            if (first) {
                loadIndex();
                Net.MAIN.postDelayed(() -> { if (alive() && idx == null) { idxGaveUp = true; rebuild(); } }, 1500);   // sem o índice: mostra os nomes da conta e troca quando ele chegar
            }
            rebuild();
            refreshNewEps();
        });
    }

    @Override protected void onNetworkBack() { if (!loaded) libRetry.kick(); }

    private void loadIndex() {
        Net.async(() -> {
            Map<String, LocalSearch.Entry> m = new HashMap<>();
            for (LocalSearch.Entry e : LocalSearch.index()) m.put(e.id, e);
            return m;
        }, (m, err) -> {
            if (!alive()) return;
            idxGaveUp = true;
            if (m != null && !m.isEmpty()) idx = m;
            rebuild();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (resumedOnce && loaded) load();   // tirou ou pôs algo na lista (na ficha) ou acabou de ver algo
        else if (resumedOnce && !loaded && Conta.loggedIn(this)) { loginBtn.setVisibility(View.GONE); showStatus(Tr.t("A carregar…")); load(); }   // acabou de entrar na conta
        resumedOnce = true;
    }

    @Override protected void onDestroy() { libRetry.cancel(); super.onDestroy(); }

    @Override protected void onProgressSaved() { if (loaded) load(); }

    private final LibraryModel.Titles titles = id -> {
        Map<String, LocalSearch.Entry> m = idx;
        LocalSearch.Entry e = m == null ? null : m.get(id);
        return e == null ? null : new String[]{e.name, e.year, e.poster};
    };
    private final LibraryModel.NewEps newEps = id -> { JSONObject r = ne.optJSONObject(id); return r == null ? null : r.optJSONArray("r"); };

    // ---------- "Novo episódio": uma ficha por série (só as que já começaste ou marcaste), guardada um dia no aparelho ----------

    private JSONObject readNe() {
        try { return new JSONObject(getSharedPreferences(NE_PREFS, MODE_PRIVATE).getString("all", "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    private void refreshNewEps() {
        if (neRunning) return;
        final long now = System.currentTimeMillis();
        final List<String> todo = new ArrayList<>();
        for (JSONObject it : all) {
            if (!LibraryModel.listable(it) || !"series".equals(it.optString("type")) || !LibraryModel.started(it)) continue;
            JSONObject r = ne.optJSONObject(it.optString("_id"));
            if (r == null || now - r.optLong("t") > (r.optBoolean("f") ? 3_600_000L : LibraryModel.DAY_MS)) todo.add(it.optString("_id"));
            if (todo.size() >= 40) break;
        }
        if (todo.isEmpty()) return;
        neRunning = true;
        final Context c = getApplicationContext();
        Net.async(() -> {
            for (String id : todo) {
                JSONObject rec = new JSONObject().put("t", System.currentTimeMillis());
                try { rec.put("r", LibraryModel.recentEps(Conta.meta("series", id).optJSONArray("videos"), System.currentTimeMillis())); }
                catch (Exception e) { rec.put("f", true).put("r", new JSONArray()); }
                Net.MAIN.post(() -> {   // o resultado entra na cópia só na thread da tela (a lista lê-a lá)
                    if (!alive()) return;
                    try { ne.put(id, rec); } catch (Exception ignored) {}
                    c.getSharedPreferences(NE_PREFS, MODE_PRIVATE).edit().putString("all", ne.toString()).apply();
                    rebuild();
                });
            }
            return true;
        }, (ok, err) -> neRunning = false);
    }

    // ---------- desenhar ----------

    private void rebuild() {
        if (!loaded) return;
        if (idx == null && !idxGaveUp) return;   // espera (até 1,5 s) pelos títulos em português
        int[] c = LibraryModel.counts(all);
        int total = 0;
        for (JSONObject it : all) if (LibraryModel.listable(it)) total++;
        if (total == 0) {
            selecting = false; picked.clear();
            chipsRow.setVisibility(View.GONE); list.setVisibility(View.GONE); statusView.setVisibility(View.GONE); skel.setVisibility(View.GONE); filterEmpty.setVisibility(View.GONE);
            emptyBox.setVisibility(View.VISIBLE); rows = new ArrayList<>(); adapter.setRows(rows); paintHint();
            focusLater(exploreBtn);
            return;
        }
        chipsRow.setVisibility(View.VISIBLE); emptyBox.setVisibility(View.GONE); statusView.setVisibility(View.GONE); skel.setVisibility(View.GONE);
        String[] labels = {Tr.t("Tudo"), Tr.t("Filmes"), Tr.t("Séries")};
        for (int i = 0; i < 3; i++) chip[i].setText(labels[i] + "  " + c[i]);
        chip[3].setText(Tr.t("Ordenar:") + " " + Tr.t(LibraryModel.SORT_LABELS[sort]));
        List<LibraryModel.Row> next = LibraryModel.rows(all, titles, newEps, fType, sort, System.currentTimeMillis());
        if (selecting) { Set<String> have = new LinkedHashSet<>(); for (LibraryModel.Row r : next) have.add(r.id); picked.retainAll(have); }
        View f = getCurrentFocus();
        boolean listHadFocus = f != null && list.findContainingItemView(f) != null;
        int focusPos = lastFocusId == null ? -1 : indexOf(next, lastFocusId);
        int oldFocusPos = lastFocusId == null ? -1 : indexOf(rows, lastFocusId);
        rows = next;
        adapter.setRows(rows);
        paintChips();
        paintHint();
        boolean none = rows.isEmpty();
        list.setVisibility(none ? View.GONE : View.VISIBLE);
        filterEmpty.setVisibility(none ? View.VISIBLE : View.GONE);
        if (none) filterEmptyTitle.setText(fType == LibraryModel.SERIES ? Tr.t("Sem séries na lista") : Tr.t("Sem filmes na lista"));
        if (none) return;
        if (firstFocus) { firstFocus = false; focusRow(0); return; }
        if (listHadFocus && (focusPos < 0 || focusPos != oldFocusPos)) {   // a linha onde estava o foco saiu ou mudou de sítio: o foco fica no vizinho
            int p = focusPos >= 0 ? focusPos : Math.min(Math.max(oldFocusPos, 0), rows.size() - 1);
            focusRow(p);
        }
    }

    private static int indexOf(List<LibraryModel.Row> l, String id) {
        for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(id)) return i;
        return -1;
    }

    private void showStatus(String s) {
        boolean loadingMsg = s.equals(Tr.t("A carregar…"));
        skel.setVisibility(loadingMsg ? View.VISIBLE : View.GONE);
        statusView.setText(s);
        statusView.setVisibility(loadingMsg ? View.GONE : View.VISIBLE);
        emptyBox.setVisibility(View.GONE);
        filterEmpty.setVisibility(View.GONE);
    }

    private void focusRow(int pos) {
        if (pos < 0 || pos >= rows.size()) return;
        PosterAdapter.focusAt(list, pos);
    }

    private void focusList() {
        if (rows.isEmpty()) return;
        int p = lastFocusId == null ? -1 : indexOf(rows, lastFocusId);
        focusRow(p >= 0 ? p : 0);
    }

    // ---------- filtros ----------

    private TextView chipView() {
        TextView t = Ui.text(this, "", 14, true, Ui.TEXT);
        TvHomeActivity.outfit(t, 600);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(this, 16), Ui.dp(this, 9), Ui.dp(this, 16), Ui.dp(this, 9));
        t.setFocusable(true);
        t.setClickable(true);
        int r = Ui.dp(this, 22);
        StateListDrawable s = new StateListDrawable();
        GradientDrawable fa = Ui.round(0xFFFFFFFF, r); fa.setStroke(Ui.dp(this, 3), 0xFFFFFFFF);        // com o foco e escolhido
        GradientDrawable ff = Ui.round(0xFF33333B, r); ff.setStroke(Ui.dp(this, 3), 0xFFFFFFFF);        // com o foco
        s.addState(new int[]{android.R.attr.state_focused, android.R.attr.state_selected}, fa);
        s.addState(new int[]{android.R.attr.state_focused}, ff);
        s.addState(new int[]{android.R.attr.state_selected}, Ui.round(0xFFF4F4F6, r));
        s.addState(new int[]{}, Ui.round(0x24FFFFFF, r));
        t.setBackground(s);
        return t;
    }

    private void paintChips() {
        boolean[] on = {fType == LibraryModel.ALL, fType == LibraryModel.MOVIE, fType == LibraryModel.SERIES, false};
        for (int i = 0; i < chip.length; i++) {
            chip[i].setSelected(on[i]);
            chip[i].setTextColor(on[i] ? Color.BLACK : Color.WHITE);
        }
    }

    private void onChip(int k) {
        switch (k) {
            case 0: fType = LibraryModel.ALL; break;
            case 1: fType = fType == LibraryModel.MOVIE ? LibraryModel.ALL : LibraryModel.MOVIE; break;
            case 2: fType = fType == LibraryModel.SERIES ? LibraryModel.ALL : LibraryModel.SERIES; break;
            default: sort = (sort + 1) % LibraryModel.SORT_LABELS.length; break;
        }
        lastFocusId = null;
        rebuild();
        list.scrollToPosition(0);
    }

    // ---------- dicas de teclas ----------

    private void paintHint() {
        hintBar.removeAllViews();
        if (selecting) {
            TextView n = Ui.text(this, picked.size() + (picked.size() == 1 ? " escolhido" : " escolhidos"), 15, true, Ui.TEXT);
            TvHomeActivity.outfit(n, 700);
            n.setPadding(0, 0, Ui.dp(this, 22), 0);
            hintBar.addView(n);
            hint(Tr.t("OK"), Tr.t("Escolher"));
            hint(Tr.t("Manter OK"), Tr.t("Ações dos escolhidos"));
            hint(Tr.t("Voltar"), Tr.t("Sair da seleção"));
        } else {
            if (undoJson != null) hint(Tr.t("Menu"), Tr.t("Anular:") + " " + (undoCount == 1 ? Tr.f("%d título visto", 1) : Tr.f("%d títulos vistos", undoCount)));
            hint(Tr.t("OK"), Tr.t("Abrir a ficha"));
            hint(Tr.t("Manter OK"), Tr.t("Remover ou marcar como visto"));
            hint(Tr.t("Cima"), Tr.t("Filtros e ordem"));
        }
    }

    private void hint(String key, String label) {
        TextView k = Ui.text(this, key, 12, true, Ui.TEXT);   // (o piso de 24 px entra em Ui.text)
        TvHomeActivity.outfit(k, 700);
        k.setPadding(Ui.dp(this, 8), Ui.dp(this, 2), Ui.dp(this, 8), Ui.dp(this, 2));
        k.setBackground(Ui.round(0x33FFFFFF, Ui.dp(this, 6)));
        hintBar.addView(k);
        TextView l = Ui.text(this, label, 13, false, Ui.MUTED);
        TvHomeActivity.outfit(l, 400);
        l.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 24), 0);
        hintBar.addView(l);
    }

    // ---------- estado vazio ----------

    private LinearLayout buildEmpty() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        FrameLayout art = new FrameLayout(this);
        art.addView(card(0xFF3B3F6B, 0xFF15162B, -9f, -34, 10), cardLp(-34, 10));
        art.addView(card(0xFF6B3B4D, 0xFF2B1520, 9f, 34, 10), cardLp(34, 10));
        FrameLayout mid = card(0xFFEF4444, 0xFF7F1D1D, 0f, 0, 0);
        ServiceIcon clock = new ServiceIcon(this);   // o relógio é desenhado (o caractere ◷ não existe em todas as letras)
        clock.set("later", Ui.TEXT);
        FrameLayout.LayoutParams ck = new FrameLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40), Gravity.CENTER);
        mid.addView(clock, ck);
        art.addView(mid, cardLp(0, 0));
        box.addView(art, new LinearLayout.LayoutParams(Ui.dp(this, 190), Ui.dp(this, 118)));
        TextView t = Ui.text(this, Tr.t("O teu Mais Tarde está vazio"), 26, true, Ui.TEXT);
        TvHomeActivity.outfit(t, 700);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(this, 18), 0, 0);
        box.addView(t);
        TextView d = Ui.text(this, Tr.t("Guarda aqui os filmes e as séries que queres ver depois. Na página de um título, escolhe «Mais Tarde»: fica nesta lista, à espera de ti."), 16, false, Ui.MUTED);
        TvHomeActivity.outfit(d, 400);
        d.setGravity(Gravity.CENTER);
        d.setPadding(Ui.dp(this, 100), Ui.dp(this, 10), Ui.dp(this, 100), 0);
        d.setLineSpacing(0, 1.15f);
        box.addView(d);
        // lista vazia: «Explorar» leva de volta ao Início (os serviços e as recomendações)
        exploreBtn = Ui.button(this, Tr.t("Explorar"), 0xFFFFFFFF, 0xFF000000);
        exploreBtn.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        el.topMargin = Ui.dp(this, 22);
        box.addView(exploreBtn, el);
        return box;
    }

    private FrameLayout card(int c1, int c2, float rot, int dx, int dy) {
        FrameLayout f = new FrameLayout(this);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c1, c2});
        g.setCornerRadius(Ui.dp(this, 12));
        f.setBackground(g);
        f.setRotation(rot);
        return f;
    }

    private FrameLayout.LayoutParams cardLp(int dx, int dy) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(this, 62), Ui.dp(this, 94), Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        lp.leftMargin = dx > 0 ? Ui.dp(this, dx * 2) : 0;
        lp.rightMargin = dx < 0 ? Ui.dp(this, -dx * 2) : 0;
        lp.topMargin = Ui.dp(this, 8 + dy);
        return lp;
    }

    // ---------- ações ----------

    private List<JSONObject> itemsOf(Set<String> ids) {
        List<JSONObject> out = new ArrayList<>();
        for (JSONObject it : all) if (ids.contains(it.optString("_id"))) out.add(it);
        return out;
    }

    private void save(List<JSONObject> its) {
        final Context c = getApplicationContext();
        Net.async(() -> { Conta.putMany(c, its); return true; }, (ok, err) -> { if (err != null && alive()) { android.widget.Toast.makeText(this, Tr.t("Não foi possível guardar. A voltar a ler a lista."), android.widget.Toast.LENGTH_LONG).show(); load(); } });
    }

    // marcar como visto tira da lista (e grava removed); durante 12 s a tecla Menu anula
    private List<String> undoJson;
    private int undoCount;
    private final Runnable undoExpire = () -> { undoJson = null; if (alive()) paintHint(); };

    private void applySeenOut(Set<String> ids) {
        List<JSONObject> its = itemsOf(ids);
        if (its.isEmpty()) return;
        List<String> snap = new ArrayList<>();
        for (JSONObject it : its) snap.add(it.toString());
        String now = LibraryModel.nowIso();
        try { for (JSONObject it : its) LibraryModel.setSeenOut(it, now); } catch (Exception ignored) {}
        picked.removeAll(ids);
        undoJson = snap; undoCount = snap.size();
        Net.MAIN.removeCallbacks(undoExpire);
        Net.MAIN.postDelayed(undoExpire, 12000);
        rebuild();
        save(its);
    }

    private void undoSeen() {
        List<String> snap = undoJson;
        if (snap == null) return;
        undoJson = null;
        Net.MAIN.removeCallbacks(undoExpire);
        List<JSONObject> back = new ArrayList<>();
        try {
            for (String js : snap) {
                JSONObject o = new JSONObject(js);
                for (int i = 0; i < all.size(); i++) if (all.get(i).optString("_id").equals(o.optString("_id"))) { all.set(i, o); break; }
                back.add(o);
            }
        } catch (Exception ignored) {}
        rebuild();
        if (!back.isEmpty()) { int p = indexOf(rows, back.get(0).optString("_id")); if (p >= 0) { lastFocusId = rows.get(p).id; focusRow(p); } }   // o foco volta ao título anulado
        save(back);
    }

    private void applyRemove(Set<String> ids) {
        List<JSONObject> its = itemsOf(ids);
        try { for (JSONObject it : its) LibraryModel.setRemoved(it, true); } catch (Exception ignored) {}
        picked.removeAll(ids);
        rebuild();
        save(its);
    }

    private static Set<String> one(String id) { Set<String> s = new LinkedHashSet<>(); s.add(id); return s; }

    private JSONObject sheetItem(LibraryModel.Row r, String name) {
        try { return new JSONObject().put("_id", r.id).put("name", name).put("poster", r.poster); } catch (Exception e) { return r.item; }
    }

    /** OK longo numa linha */
    private void onLong(LibraryModel.Row r) {
        if (selecting) { bulkSheet(r); return; }
        new TvSheet(this, sheetItem(r, r.title), r.meta())
                .action(Tr.t("Abrir a ficha"), () -> PosterAdapter.open(this, r.item))
                .action(Tr.t("Marcar como visto"), () -> applySeenOut(one(r.id)))
                .action(Tr.t("Selecionar vários"), () -> enterSelect(r.id))
                .action(Tr.t("Remover do Mais Tarde"), () -> applyRemove(one(r.id)))
                .action(Tr.t("Cancelar"), null)
                .show();
    }

    private void bulkSheet(LibraryModel.Row r) {
        final Set<String> ids = new LinkedHashSet<>(picked);
        int n = ids.size();
        TvSheet s = new TvSheet(this, sheetItem(r, n == 0 ? Tr.t("Nenhum escolhido") : Tr.f(n == 1 ? "%d título escolhido" : "%d títulos escolhidos", n)), "");
        if (n > 0) {
            s.action(Tr.t("Marcar como vistos"), () -> { applySeenOut(ids); exitSelect(); });
            s.action(Tr.t("Remover do Mais Tarde"), () -> confirmRemove(ids));
        }
        s.action(Tr.t("Escolher todos os que estão no ecrã"), () -> { for (LibraryModel.Row x : rows) picked.add(x.id); rebuild(); })
                .action(Tr.t("Sair da seleção"), this::exitSelect)
                .action(Tr.t("Cancelar"), null)
                .show();
    }

    private void confirmRemove(Set<String> ids) {
        int n = ids.size();
        LibraryModel.Row any = null;
        for (LibraryModel.Row x : rows) if (ids.contains(x.id)) { any = x; break; }
        if (any == null) return;
        new TvSheet(this, sheetItem(any, Tr.f(n == 1 ? "Remover %d título?" : "Remover %d títulos?", n)), Tr.t("Podes voltar a guardá-los na ficha de cada um."))
                .action(Tr.t("Cancelar"), null)
                .action(Tr.t("Remover"), () -> { applyRemove(ids); exitSelect(); })
                .show();
    }

    private void enterSelect(String id) {
        selecting = true;
        picked.clear();
        picked.add(id);
        rebuild();
    }

    private void exitSelect() {
        selecting = false;
        picked.clear();
        rebuild();
    }

    private void onClickRow(LibraryModel.Row r) {
        if (selecting) {
            if (!picked.remove(r.id)) picked.add(r.id);
            rebuild();
            return;
        }
        PosterAdapter.open(this, r.item);
    }

    @Override
    public void onBackPressed() {
        if (selecting) { exitSelect(); return; }
        super.onBackPressed();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (k == KeyEvent.KEYCODE_MENU && undoJson != null) { if (e.getAction() == KeyEvent.ACTION_UP) undoSeen(); return true; }
        if (e.getAction() == KeyEvent.ACTION_DOWN && k >= KeyEvent.KEYCODE_DPAD_UP && k <= KeyEvent.KEYCODE_DPAD_RIGHT) {
            View f = getCurrentFocus();
            View item = f == null ? null : list.findContainingItemView(f);
            if (item != null) {
                int pos = PosterAdapter.destino(list, list.getChildAdapterPosition(item)), span = ((PosterAdapter.Grid) list.getLayoutManager()).getSpanCount();
                if (k == KeyEvent.KEYCODE_DPAD_UP && pos >= 0 && pos < span) { PosterAdapter.desiste(list); chip[firstActiveChip()].requestFocus(); return true; }
                if (PosterAdapter.gridMove(list, f, k)) return true;   // o cartão certo pela conta, mesmo com o comando depressa
            }
        }
        return super.dispatchKeyEvent(e);
    }

    // ---------- a lista ----------

    private LibraryModel.Row rowById(String id) {
        int p = id == null ? -1 : indexOf(rows, id);
        return p < 0 ? null : rows.get(p);
    }

    private void paintFocusInfo(String id) {
        LibraryModel.Row r = rowById(id);
        focusInfo.setText(r == null ? "" : r.title + "   " + r.meta() + (r.newEp ? " · " + Tr.t("Novo episódio") : ""));
    }

    /** a grelha: o mesmo cartão de cartaz das páginas de serviço (foco com aro branco e um pouco maior); em cima à esquerda o tipo ou «Novo ep.», em cima à direita a marca da seleção */
    private final class Cells extends PosterAdapter {
        Cells() {
            super(Ui.POSTER_W, Ui.POSTER_H);
            seals = true;
            focusScale = 1.08f;
            opener = item -> { LibraryModel.Row r = rowById(PosterAdapter.keyOf(item)); if (r != null) onClickRow(r); };
            longPress = (item, pos) -> { LibraryModel.Row r = rowById(PosterAdapter.keyOf(item)); if (r != null) onLong(r); };   // OK longo ou Menu
            onFocusItem = (item, pos, has) -> { if (has) { lastFocusId = PosterAdapter.keyOf(item); paintFocusInfo(lastFocusId); } };
        }

        void setRows(List<LibraryModel.Row> next) {
            List<JSONObject> l = new ArrayList<>();
            for (LibraryModel.Row r : next) {
                try { l.add(new JSONObject().put("_id", r.id).put("id", r.id).put("type", r.type).put("name", r.title).put("poster", r.poster)); } catch (Exception ignored) {}
            }
            set(l);
            notifyItemRangeChanged(0, getItemCount());   // etiquetas e marcas de seleção também contam (o cartaz e o nome iguais não bastam para a comparação)
            if (lastFocusId != null) paintFocusInfo(lastFocusId);
        }

        @NonNull @Override
        public H onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            H h = super.onCreateViewHolder(parent, viewType);
            Context c = parent.getContext();
            TextView ck = Ui.text(c, "✓", 14, true, Ui.TEXT);
            ck.setGravity(Gravity.CENTER);
            ck.setVisibility(View.GONE);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(c, 26), Ui.dp(c, 26), Gravity.TOP | Gravity.END);
            lp.setMargins(0, Ui.dp(c, 6), Ui.dp(c, 6), 0);
            h.poster.addView(ck, lp);   // fica sempre o último filho do cartão
            return h;
        }

        /** o selo de progresso fica em cima à esquerda: substitui o «Série» (já o diz) e desce para baixo do «Novo ep.» */
        @Override
        void bindSeal(@NonNull H h, JSONObject m) {
            super.bindSeal(h, m);
            if (h.seal == null || h.seal.getVisibility() != View.VISIBLE) return;
            Context c = h.poster.getContext();
            boolean nw = h.num.getText().toString().equals(Tr.t("Novo ep."));
            h.num.setVisibility(nw ? View.VISIBLE : View.GONE);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) h.seal.getLayoutParams();
            int top = Ui.dp(c, nw ? 34 : 6);
            if (lp.topMargin != top) { lp.topMargin = top; h.seal.setLayoutParams(lp); }
        }

        @Override
        public void onBindViewHolder(@NonNull H h, int position) {
            super.onBindViewHolder(h, position);
            if (position < 0 || position >= rows.size()) return;
            LibraryModel.Row r = rows.get(position);
            Context c = h.poster.getContext();
            h.num.setVisibility(View.VISIBLE);
            h.num.setTextSize(11);
            h.num.setText(r.newEp ? Tr.t("Novo ep.") : ("series".equals(r.type) ? Tr.t("Série") : Tr.t("Filme")));
            h.num.setBackground(Ui.round(r.newEp ? 0xFFD32F2F : 0xCC000000, Ui.dp(c, 6)));
            h.poster.setContentDescription(r.title + ", " + r.meta() + (r.newEp ? ", " + Tr.t("novo episódio") : ""));
            bindSeal(h, items.get(position));
            View last = h.poster.getChildAt(h.poster.getChildCount() - 1);
            if (last instanceof TextView) {
                boolean on = selecting && picked.contains(r.id);
                GradientDrawable g = Ui.round(on ? TvTopBar.RED : 0x99000000, Ui.dp(c, 13));
                if (!on) g.setStroke(Ui.dp(c, 2), 0x99FFFFFF);
                last.setBackground(g);
                ((TextView) last).setText(on ? "✓" : "");
                last.setVisibility(selecting ? View.VISIBLE : View.GONE);
            }
        }
    }

    private int firstActiveChip() {
        return fType == LibraryModel.MOVIE ? 1 : fType == LibraryModel.SERIES ? 2 : 0;
    }
}
