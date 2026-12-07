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
 * Filtros no topo (Tudo, Filmes, Séries e a ordem), linhas de cerca de 5 por ecrã, OK abre a ficha e OK longo abre a folha de opções
 * (abrir, marcar como visto, selecionar vários, remover), como no Continuar a ver. As regras estão em {@link LibraryModel}.
 */
public class TvLibraryActivity extends TvBase {

    private static final String NE_PREFS = "gf-tv-newep";
    private static final int ROW_H = 68, ROW_GAP = 8;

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
    private TextView countView, statusView, hintText;
    private final TextView[] chip = new TextView[4];
    private LinearLayout chipsRow, hintBar;
    private RecyclerView list;
    private RowAdapter adapter;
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
        root.setPadding(Ui.dp(this, 32), Ui.dp(this, 16), Ui.dp(this, 32), 0);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.BOTTOM);
        TextView title = Ui.text(this, "Mais Tarde", 26, true, Ui.TEXT);
        TvHomeActivity.outfit(title, 700);
        head.addView(title);
        countView = Ui.text(this, "", 14, false, Ui.MUTED);
        TvHomeActivity.outfit(countView, 400);
        countView.setPadding(Ui.dp(this, 14), 0, 0, Ui.dp(this, 3));
        head.addView(countView);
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
        PosterAdapter.Linear lm = new PosterAdapter.Linear(this, androidx.recyclerview.widget.LinearLayoutManager.VERTICAL);
        lm.smooth = true;
        list.setLayoutManager(lm);
        list.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 24));
        list.setItemViewCacheSize(4);
        adapter = new RowAdapter();
        list.setAdapter(adapter);
        body.addView(list, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        PosterAdapter.armExtra(list, lm, Ui.dp(this, 160));

        statusView = Ui.text(this, "A carregar…", 18, false, Ui.MUTED);
        TvHomeActivity.outfit(statusView, 500);
        statusView.setGravity(Gravity.CENTER);
        body.addView(statusView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        filterEmpty = new LinearLayout(this);
        filterEmpty.setOrientation(LinearLayout.VERTICAL);
        filterEmpty.setGravity(Gravity.CENTER);
        filterEmptyTitle = Ui.text(this, "", 22, true, Ui.TEXT);
        TvHomeActivity.outfit(filterEmptyTitle, 700);
        filterEmptyTitle.setGravity(Gravity.CENTER);
        filterEmpty.addView(filterEmptyTitle);
        TextView fe2 = Ui.text(this, "Nenhum título corresponde a estes filtros. Carrega em cima para escolher outro.", 15, false, Ui.MUTED);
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
        root.addView(hintBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 36)));
        setContentView(root);
        paintHint();
        paintChips();
        showStatus("A carregar…");
        load();
    }

    // ---------- dados ----------

    private void load() {
        if (!Stremio.loggedIn(this)) { chipsRow.setVisibility(View.INVISIBLE); showStatus("Entra na tua conta para ver o Mais Tarde."); return; }
        final Context c = getApplicationContext();
        Net.async(() -> new ArrayList<>(Stremio.library(c, Stremio.LIBRARY_TTL_MS).values()), (l, err) -> {
            if (!alive()) return;
            if (l == null) {
                if (!loaded) showStatus("Não foi possível carregar. A tentar de novo…");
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
                try { rec.put("r", LibraryModel.recentEps(Stremio.meta("series", id).optJSONArray("videos"), System.currentTimeMillis())); }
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
            chipsRow.setVisibility(View.GONE); countView.setText(""); list.setVisibility(View.GONE); statusView.setVisibility(View.GONE); filterEmpty.setVisibility(View.GONE);
            emptyBox.setVisibility(View.VISIBLE); rows = new ArrayList<>(); adapter.set(rows); paintHint();
            return;
        }
        chipsRow.setVisibility(View.VISIBLE); emptyBox.setVisibility(View.GONE); statusView.setVisibility(View.GONE);
        String[] labels = {"Tudo", "Filmes", "Séries"};
        for (int i = 0; i < 3; i++) chip[i].setText(labels[i] + "  " + c[i]);
        chip[3].setText("Ordenar: " + LibraryModel.SORT_LABELS[sort]);
        List<LibraryModel.Row> next = LibraryModel.rows(all, titles, newEps, fType, sort, System.currentTimeMillis());
        if (selecting) { Set<String> have = new LinkedHashSet<>(); for (LibraryModel.Row r : next) have.add(r.id); picked.retainAll(have); }
        View f = getCurrentFocus();
        boolean listHadFocus = f != null && list.findContainingItemView(f) != null;
        int focusPos = lastFocusId == null ? -1 : indexOf(next, lastFocusId);
        int oldFocusPos = lastFocusId == null ? -1 : indexOf(rows, lastFocusId);
        rows = next;
        adapter.set(rows);
        countView.setText(rows.size() + (rows.size() == 1 ? " título" : " títulos"));
        paintChips();
        paintHint();
        boolean none = rows.isEmpty();
        list.setVisibility(none ? View.GONE : View.VISIBLE);
        filterEmpty.setVisibility(none ? View.VISIBLE : View.GONE);
        if (none) filterEmptyTitle.setText(fType == LibraryModel.SERIES ? "Sem séries na lista" : "Sem filmes na lista");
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
        statusView.setText(s);
        statusView.setVisibility(View.VISIBLE);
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
        GradientDrawable fa = Ui.round(0xFFFFFFFF, r); fa.setStroke(Ui.dp(this, 3), 0xFFE50914);        // com o foco e escolhido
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
            hint("OK", "Escolher");
            hint("OK longo", "Ações dos escolhidos");
            hint("Voltar", "Sair da seleção");
        } else {
            if (undoJson != null) hint("Menu", "Anular: " + (undoCount == 1 ? "título visto" : undoCount + " títulos vistos"));
            hint("OK", "Abrir a ficha");
            hint("OK longo", "Opções");
            hint("Cima", "Filtros e ordem");
        }
    }

    private void hint(String key, String label) {
        TextView k = Ui.text(this, key, 12, true, Ui.TEXT);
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
        TextView clock = Ui.text(this, "◷", 34, true, Ui.TEXT);   // relógio
        clock.setGravity(Gravity.CENTER);
        mid.addView(clock, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        art.addView(mid, cardLp(0, 0));
        box.addView(art, new LinearLayout.LayoutParams(Ui.dp(this, 190), Ui.dp(this, 118)));
        TextView t = Ui.text(this, "O teu Mais Tarde está vazio", 26, true, Ui.TEXT);
        TvHomeActivity.outfit(t, 700);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(this, 18), 0, 0);
        box.addView(t);
        TextView d = Ui.text(this, "Guarda aqui os filmes e as séries que queres ver depois. Na página de um título, escolhe «Mais Tarde»: fica nesta lista, à espera de ti.", 16, false, Ui.MUTED);
        TvHomeActivity.outfit(d, 400);
        d.setGravity(Gravity.CENTER);
        d.setPadding(Ui.dp(this, 120), Ui.dp(this, 10), Ui.dp(this, 120), 0);
        d.setLineSpacing(0, 1.15f);
        box.addView(d);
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
        Net.async(() -> { Stremio.putMany(c, its); return true; }, (ok, err) -> { if (err != null && alive()) { android.widget.Toast.makeText(this, "Não foi possível guardar. A voltar a ler a lista.", android.widget.Toast.LENGTH_LONG).show(); load(); } });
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
                .action("Abrir a ficha", () -> PosterAdapter.open(this, r.item))
                .action("Marcar como visto", () -> applySeenOut(one(r.id)))
                .action("Selecionar vários", () -> enterSelect(r.id))
                .action("Remover do Mais Tarde", () -> applyRemove(one(r.id)))
                .action("Cancelar", null)
                .show();
    }

    private void bulkSheet(LibraryModel.Row r) {
        final Set<String> ids = new LinkedHashSet<>(picked);
        int n = ids.size();
        TvSheet s = new TvSheet(this, sheetItem(r, n == 0 ? "Nenhum escolhido" : n + (n == 1 ? " título escolhido" : " títulos escolhidos")), "");
        if (n > 0) {
            s.action("Marcar como vistos", () -> { applySeenOut(ids); exitSelect(); });
            s.action("Remover do Mais Tarde", () -> confirmRemove(ids));
        }
        s.action("Escolher todos os que estão no ecrã", () -> { for (LibraryModel.Row x : rows) picked.add(x.id); rebuild(); })
                .action("Sair da seleção", this::exitSelect)
                .action("Cancelar", null)
                .show();
    }

    private void confirmRemove(Set<String> ids) {
        int n = ids.size();
        LibraryModel.Row any = null;
        for (LibraryModel.Row x : rows) if (ids.contains(x.id)) { any = x; break; }
        if (any == null) return;
        new TvSheet(this, sheetItem(any, "Remover " + n + (n == 1 ? " título?" : " títulos?")), "Podes voltar a guardá-los na ficha de cada um.")
                .action("Cancelar", null)
                .action("Remover", () -> { applyRemove(ids); exitSelect(); })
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
        if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN)
            PosterAdapter.Linear.hold = e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() > 0;
        return super.dispatchKeyEvent(e);
    }

    // ---------- a lista ----------

    private final class RowAdapter extends RecyclerView.Adapter<RowAdapter.H> {
        private List<LibraryModel.Row> cur = new ArrayList<>();

        void set(List<LibraryModel.Row> next) {
            final List<LibraryModel.Row> old = cur;
            final List<LibraryModel.Row> now = new ArrayList<>(next);
            final boolean selMode = selecting;
            if (old.isEmpty() || now.isEmpty()) { cur = now; notifyDataSetChanged(); return; }
            DiffUtil.DiffResult r = DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override public int getOldListSize() { return old.size(); }
                @Override public int getNewListSize() { return now.size(); }
                @Override public boolean areItemsTheSame(int o, int n) { return old.get(o).id.equals(now.get(n).id); }
                @Override public boolean areContentsTheSame(int o, int n) { return false; }   // as marcas de seleção também contam: refaz as linhas que já estão (barato: cabem 5 no ecrã)
            }, false);
            cur = now;
            r.dispatchUpdatesTo(this);
        }

        final class H extends RecyclerView.ViewHolder {
            final FrameLayout row;
            final View ck;
            final TextView ckMark, title, meta, tagSeen, tagNew;
            final ImageView poster;
            boolean held;
            Runnable timer;
            H(FrameLayout v, View ck, TextView ckMark, ImageView poster, TextView title, TextView meta, TextView tagSeen, TextView tagNew) {
                super(v); row = v; this.ck = ck; this.ckMark = ckMark; this.poster = poster; this.title = title; this.meta = meta; this.tagSeen = tagSeen; this.tagNew = tagNew;
            }
        }

        @NonNull @Override
        public H onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context c = parent.getContext();
            FrameLayout row = new FrameLayout(c);
            RecyclerView.LayoutParams rlp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, ROW_H));
            rlp.bottomMargin = Ui.dp(c, ROW_GAP);
            row.setLayoutParams(rlp);
            row.setFocusable(true);
            row.setClickable(true);
            StateListDrawable bg = new StateListDrawable();
            GradientDrawable on = Ui.round(0xFF2C2C34, Ui.dp(c, 16)); on.setStroke(Ui.dp(c, 3), 0xFFFFFFFF);
            bg.addState(new int[]{android.R.attr.state_focused}, on);
            bg.addState(new int[]{}, Ui.round(0xFF141418, Ui.dp(c, 16)));
            row.setBackground(bg);

            LinearLayout in = new LinearLayout(c);
            in.setOrientation(LinearLayout.HORIZONTAL);
            in.setGravity(Gravity.CENTER_VERTICAL);
            in.setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 20), 0);

            FrameLayout ckBox = new FrameLayout(c);
            ckBox.setVisibility(View.GONE);
            TextView mark = Ui.text(c, "✓", 15, true, Ui.TEXT);
            mark.setGravity(Gravity.CENTER);
            ckBox.addView(mark, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            LinearLayout.LayoutParams ckl = new LinearLayout.LayoutParams(Ui.dp(c, 26), Ui.dp(c, 26));
            ckl.rightMargin = Ui.dp(c, 14);
            in.addView(ckBox, ckl);

            ImageView img = new ImageView(c);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setBackground(Ui.round(Ui.CARD, Ui.dp(c, 8)));
            img.setClipToOutline(true);
            in.addView(img, new LinearLayout.LayoutParams(Ui.dp(c, 40), Ui.dp(c, 58)));

            LinearLayout col = new LinearLayout(c);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = Ui.text(c, "", 18, true, Ui.TEXT);
            TvHomeActivity.outfit(title, 600);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.MARQUEE);
            title.setMarqueeRepeatLimit(-1);
            col.addView(title, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout mrow = new LinearLayout(c);
            mrow.setOrientation(LinearLayout.HORIZONTAL);
            mrow.setGravity(Gravity.CENTER_VERTICAL);
            TextView meta = Ui.text(c, "", 14, false, Ui.MUTED);
            TvHomeActivity.outfit(meta, 400);
            mrow.addView(meta);
            TextView tSeen = tag(c, "Visto", 0x2EFFFFFF, 0xFFE6E6EA);
            TextView tNew = tag(c, "Novo episódio", 0xFFD32F2F, Color.WHITE);
            mrow.addView(tSeen);
            mrow.addView(tNew);
            LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ml.topMargin = Ui.dp(c, 5);
            col.addView(mrow, ml);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            cl.leftMargin = Ui.dp(c, 16);
            in.addView(col, cl);
            row.addView(in, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            final H h = new H(row, ckBox, mark, img, title, meta, tSeen, tNew);
            row.setOnFocusChangeListener((v, has) -> {
                h.title.setSelected(has);   // o título comprido desliza quando a linha está selecionada
                int p = h.getBindingAdapterPosition();
                if (has && p >= 0 && p < cur.size()) lastFocusId = cur.get(p).id;
                if (has) { RecyclerView.LayoutManager lm = list.getLayoutManager(); if (lm instanceof PosterAdapter.Linear) ((PosterAdapter.Linear) lm).want = -1; }
            });
            row.setOnClickListener(v -> { int p = h.getBindingAdapterPosition(); if (p >= 0 && p < cur.size()) onClickRow(cur.get(p)); });
            row.setOnKeyListener((v, code, ev) -> onRowKey(h, v, code, ev));
            return h;
        }

        private TextView tag(Context c, String text, int bg, int fg) {
            TextView t = Ui.text(c, text, 12, true, fg);
            TvHomeActivity.outfit(t, 700);
            t.setPadding(Ui.dp(c, 9), Ui.dp(c, 3), Ui.dp(c, 9), Ui.dp(c, 3));
            t.setBackground(Ui.round(bg, Ui.dp(c, 12)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = Ui.dp(c, 10);
            t.setLayoutParams(lp);
            t.setVisibility(View.GONE);
            return t;
        }

        /** setas: o vizinho é sempre a linha ao lado (rolando se for preciso); OK longo (ou o botão ☰) abre a folha */
        private boolean onRowKey(H h, View v, int code, KeyEvent ev) {
            int pos = h.getBindingAdapterPosition();
            if (pos < 0 || pos >= cur.size()) return false;
            if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) return true;   // a lista não tem nada ao lado
            if (code == KeyEvent.KEYCODE_DPAD_UP) {
                if (ev.getAction() == KeyEvent.ACTION_DOWN) { if (pos == 0) chip[firstActiveChip()].requestFocus(); else PosterAdapter.focusAt(list, pos - 1); }
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (ev.getAction() == KeyEvent.ACTION_DOWN && pos < cur.size() - 1) PosterAdapter.focusAt(list, pos + 1);
                return true;
            }
            if (code == KeyEvent.KEYCODE_MENU) {
                if (ev.getAction() == KeyEvent.ACTION_UP) onLong(cur.get(pos));
                return true;
            }
            if (code != KeyEvent.KEYCODE_DPAD_CENTER && code != KeyEvent.KEYCODE_ENTER) return false;
            if (ev.getAction() == KeyEvent.ACTION_DOWN) {
                if (ev.isLongPress() && !h.held) { fire(h, v, pos); return true; }
                if (ev.getRepeatCount() > 0) { if (!h.held) fire(h, v, pos); return true; }   // a primeira repetição do comando já conta como "segurar"
                h.held = false;
                h.timer = () -> { int p2 = h.getBindingAdapterPosition(); if (p2 >= 0 && p2 < cur.size()) fire(h, v, p2); };
                v.postDelayed(h.timer, 450);
                return false;
            }
            if (h.timer != null) { v.removeCallbacks(h.timer); h.timer = null; }
            if (h.held) { h.held = false; v.setPressed(false); return true; }   // não abre a ficha
            return false;
        }

        private void fire(H h, View v, int pos) {
            h.held = true;
            if (h.timer != null) { v.removeCallbacks(h.timer); h.timer = null; }
            v.setPressed(false);
            onLong(cur.get(pos));
        }

        @Override
        public void onBindViewHolder(@NonNull H h, int position) {
            LibraryModel.Row r = cur.get(position);
            Context c = h.row.getContext();
            h.title.setText(r.title);
            h.meta.setText(r.meta());
            h.tagSeen.setVisibility(View.GONE);
            h.tagNew.setVisibility(r.newEp ? View.VISIBLE : View.GONE);
            h.title.setTextColor(Ui.TEXT);
            h.poster.setAlpha(1f);
            h.row.setContentDescription(r.title + ", " + r.meta() + (r.newEp ? ", novo episódio" : ""));
            h.ck.setVisibility(selecting ? View.VISIBLE : View.GONE);
            boolean on = selecting && picked.contains(r.id);
            GradientDrawable g = Ui.round(on ? 0xFFE53935 : 0x00000000, Ui.dp(c, 13));
            if (!on) g.setStroke(Ui.dp(c, 2), 0x66FFFFFF);
            h.ck.setBackground(g);
            h.ckMark.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
            h.held = false;
            Ui.imageSized(h.poster, r.poster.isEmpty() ? "https://images.metahub.space/poster/medium/" + r.id + "/img" : r.poster, Ui.dp(c, 40), Ui.dp(c, 58), "lib");
        }

        @Override
        public void onViewRecycled(@NonNull H h) {
            super.onViewRecycled(h);
            try { com.bumptech.glide.Glide.with(TvImages.safe(h.row.getContext())).clear(h.poster); } catch (Throwable ignored) {}
            if (h.timer != null) { h.row.removeCallbacks(h.timer); h.timer = null; }
        }

        @Override public int getItemCount() { return cur.size(); }
    }

    private int firstActiveChip() {
        return fType == LibraryModel.MOVIE ? 1 : fType == LibraryModel.SERIES ? 2 : 0;
    }
}
