package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;

/** Catálogo de um serviço: abas em cima e fileiras de pôsteres (ou uma grade). */
public class TvCatalogActivity extends TvBase {

    private Services.Service service;

    /** o serviço desta página (para a ficha dos títulos que se abrem daqui) */
    String serviceId() { return service.id; }
    private int color;
    private final List<TextView> tabViews = new ArrayList<>();
    private int tab = 0;
    private FrameLayout content;
    private RecyclerView.RecycledViewPool pool = new RecycledViewPool();
    private RowsAdapter rows;
    private Row contRow;
    private int generation = 0;
    private RecyclerView outer, gridView;
    private TvGenres.Bar genreBar;                                       // título da grade Filmes/Séries com o botão do género (null nas outras)
    private final Map<String, Integer> genreSel = new HashMap<>();       // género escolhido por ficheiro; só enquanto esta página está aberta (ao entrar de novo, "Todos")
    private int pending;         // seções que ainda não responderam
    // página do serviço: a área de cima (fundo à direita, logo/título, informação e botões) fica fixa; só as fileiras rolam por baixo
    private int accent, accent2, ambientRgb = 0x07070A;
    private ImageView spotBg, spotBg2, spotCur;   // dois fundos que se alternam: o novo aparece por cima do antigo (sem corte, mesmo vindo da memória)
    private FrameLayout spotCard;               // o cartão grande do destaque (cantos arredondados, imagem real e o painel de vidro por cima)
    private LinearLayout spotBox, spotBtns;      // spotBox: o painel de vidro (selos, título, informação e botões)
    private TextView spotBadge, spotKicker, spotTitle, spotMeta, spotDesc, spotPlay, spotMore;
    private JSONObject spotPending, featured;     // o que está (ou vai ficar) em cima; a recomendação de entrada
    private String spotUrl = "", spotLoadUrl = "";
    private int spotTok;
    private boolean compact;                      // dentro das fileiras: os botões somem e a área encolhe
    private final Map<String, String> descCache = new HashMap<>(), genreCache = new HashMap<>();
    private static final int CUBE_DP = 24;
    // falhas de rede: cada pedido que falha tem a sua nova tentativa automática (2, 5, 15 s e quando a rede volta); a mensagem tem o botão "Tentar de novo"
    private final List<Retry> retries = new ArrayList<>();
    private View errorBox;
    private TextView errorBtn;

    /** altura (dp) da lista de uma fileira */
    private int listDp() { return Ui.POSTER_H + 14; }
    private static final int SPOT_FULL_DP = 252, SPOT_COMPACT_DP = 176;
    private static final int TITLE_SP = 30, TITLE_LONG_SP = 23;
    private static final int CARD_MARGIN_DP = 28, PANEL_W_DP = 372;

    static final class RecycledViewPool extends RecyclerView.RecycledViewPool {
        RecycledViewPool() { setMaxRecycledViews(0, 40); setMaxRecycledViews(1, 40); setMaxRecycledViews(2, 24); }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        service = Services.find(getIntent().getStringExtra("service"));
        color = Ui.parseColor(service.color, 0xFFFFFFFF);
        accent = color;
        accent2 = Ui.accent2(service.id, color);
        final int ambient = Ui.ambient(service.id, color);   // o tom do serviço, muito escuro, o mesmo em toda a página (nunca preto)
        ambientRgb = ambient & 0xFFFFFF;
        getWindow().getDecorView().setBackgroundColor(ambient);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        // topo (desenho "B"): uma cápsula de vidro leve (sem desfoque: fundo liso semitransparente) com o nome do serviço, na cor do serviço, e os separadores num controlo segmentado
        TextView name = Ui.text(this, service.name, 16, true, color);
        name.setTypeface(Ui.inter(this, true));
        name.setSingleLine(true);
        name.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 14), 0);

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < service.tabs.length; i++) {
            final int idx = i;
            TextView t = Ui.button(this, service.tabs[i], 0x00000000, Ui.TEXT);
            t.setTextSize(14);
            t.setTypeface(Ui.inter(this, false));
            t.setOnClickListener(v -> selectTab(idx));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(Ui.dp(this, 2), 0, Ui.dp(this, 2), 0);
            tabs.addView(t, lp);
            tabViews.add(t);
        }

        LinearLayout capsule = new LinearLayout(this);
        capsule.setOrientation(LinearLayout.HORIZONTAL);
        capsule.setGravity(Gravity.CENTER_VERTICAL);
        capsule.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4));
        GradientDrawable capBg = Ui.round(0x1FFFFFFF, Ui.dp(this, 24)); capBg.setStroke(Ui.dp(this, 1), 0x29FFFFFF);
        capsule.setBackground(capBg);
        capsule.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        capsule.addView(tabs, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(Ui.safeX(this), Ui.safeY(this), Ui.safeX(this), Ui.dp(this, 10));   // zona segura (5 %)
        header.addView(capsule, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(header);

        buildSpot(root);
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // fundo: o tom do serviço, liso do topo ao fundo (nada de degradês para o preto; a imagem do destaque vive só dentro do cartão)
        FrameLayout stage = new FrameLayout(this);
        stage.setBackgroundColor(ambient);
        stage.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(stage);
        // voltar aos botões ou às abas: a área de cima volta à recomendação (um só ouvinte para a tela toda)
        stage.getViewTreeObserver().addOnGlobalFocusChangeListener((oldF, newF) -> {
            if (newF == null || featured == null || gridView != null) return;
            if (newF == spotPlay || newF == spotMore || tabViews.contains(newF)) { spotMode(false); spotlight(featured, false); }
        });
        selectTab(0);
        focusLater(spotPlay); // entra com o foco no "Ver"
    }

    /** controlo segmentado: o separador ativo tem uma pílula suave, o selecionado (com o controle) fica claro */
    private void paintTabs() {
        int padX = Ui.dp(this, 16), padY = Ui.dp(this, 7);
        for (int i = 0; i < tabViews.size(); i++) {
            TextView t = tabViews.get(i);
            boolean on = i == tab;
            android.graphics.drawable.StateListDrawable sd = new android.graphics.drawable.StateListDrawable();
            sd.addState(new int[]{android.R.attr.state_focused}, Ui.round(0xFFF4F1EA, Ui.dp(this, 20)));
            sd.addState(new int[]{}, Ui.round(on ? 0x38FFFFFF : 0x00000000, Ui.dp(this, 20)));
            t.setTextSize(14);
            t.setTypeface(Ui.inter(this, on));
            t.setPadding(padX, padY, padX, padY);
            t.setTextColor(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{0xFF0B0B0E, on ? 0xFFFFFFFF : 0xB3FFFFFF}));
            t.setBackground(sd);
        }
    }

    private void selectTab(int idx) {
        tab = idx;
        paintTabs();
        generation++;
        cancelRetries();
        // as listas da aba antiga devolvem as suas vistas (e os bitmaps das capas ao Glide) antes de saírem: removeAllViews() sozinho deixava-as penduradas
        final int recycledBefore = TvPerf.recycled;
        recycleLists();
        content.removeAllViews();
        errorBox = null; errorBtn = null; loadingView = null;
        if (TvPerf.on) android.util.Log.i("GFPERF", "tab-switch|" + idx + "|recycled=" + (TvPerf.recycled - recycledBefore));
        contRow = null;
        featured = null; spotPending = null; gridView = null; outer = null; genreBar = null;
        spotBox.removeCallbacks(spotApply);
        spotBox.removeCallbacks(prefRun);
        String name = service.tabs[idx];
        List<Services.Section> secs = Services.sections(service, name);
        if (secs.size() == 1 && secs.get(0).grid) showGrid(secs.get(0));
        else showRows(secs);
        // troca de aba com um esmaecer rápido
        content.setAlpha(0f);
        content.animate().alpha(1f).setDuration(150).withLayer().start();
    }

    /** a lista de fora e as das fileiras largam o adaptador: as vistas voltam à reserva e as imagens ao Glide */
    private void recycleLists() {
        try {
            if (outer != null) {
                for (int i = 0; i < outer.getChildCount(); i++) {
                    RecyclerView.ViewHolder vh = outer.getChildViewHolder(outer.getChildAt(i));
                    if (vh instanceof RowsAdapter.RH) ((RowsAdapter.RH) vh).list.setAdapter(null);
                }
                outer.setAdapter(null);
            }
            if (gridView != null) gridView.setAdapter(null);
        } catch (Throwable ignored) {}
    }

    private void cancelRetries() {
        for (Retry r : retries) r.cancel();
        retries.clear();
    }

    @Override
    protected void onDestroy() {
        cancelRetries();
        super.onDestroy();
    }

    /** a rede voltou: refaz o que falhou nesta página */
    @Override
    protected void onNetworkBack() {
        for (Retry r : new ArrayList<>(retries)) r.kick();
    }

    @Override
    public void onBackPressed() {
        View f = getCurrentFocus();
        if (f != null && !tabViews.contains(f)) { tabViews.get(tab).requestFocus(); return; }
        if (tab != 0) { selectTab(0); tabViews.get(0).requestFocus(); return; }
        super.onBackPressed();
    }

    // ---------- controle: cima/baixo vai fileira a fileira, sem procurar pela tela ----------

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        int k = e.getKeyCode();
        if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && outer != null
                && (k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT || k == android.view.KeyEvent.KEYCODE_DPAD_LEFT)) {
            View f = getCurrentFocus();
            if (f != null && !tabViews.contains(f) && edgeOfRow(f, k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT)) return true;
        }
        if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && genreBar != null && getCurrentFocus() == genreBar.pill) {
            // o botão do género: para cima vão as abas, para baixo o primeiro título da grade; para os lados não há nada
            if (k == android.view.KeyEvent.KEYCODE_DPAD_UP) { tabViews.get(tab).requestFocus(); return true; }
            if (k == android.view.KeyEvent.KEYCODE_DPAD_DOWN) { if (gridView != null) PosterAdapter.focusAt(gridView, 0); return true; }
            if (k == android.view.KeyEvent.KEYCODE_DPAD_LEFT || k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) return true;
        }
        if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && (k == android.view.KeyEvent.KEYCODE_DPAD_UP || k == android.view.KeyEvent.KEYCODE_DPAD_DOWN)) {
            View f = getCurrentFocus();
            boolean up = k == android.view.KeyEvent.KEYCODE_DPAD_UP;
            if (f != null && outer != null && !tabViews.contains(f) && moveRow(f, up)) return true;
            if (f != null && gridView != null && !up && !tabViews.contains(f) && PosterAdapter.gridDown(gridView, f)) return true;
            if (f != null && gridView != null && up && !tabViews.contains(f)) {
                View item = gridView.findContainingItemView(f);
                int pos = item != null ? gridView.getChildAdapterPosition(item) : -1;
                int span = ((PosterAdapter.Grid) gridView.getLayoutManager()).getSpanCount();
                if (pos >= 0 && pos < span) { (genreBar != null && genreBar.visible() ? genreBar.pill : tabViews.get(tab)).requestFocus(); return true; }
            }
        }
        return super.dispatchKeyEvent(e);
    }

    /** fim da fileira: à direita volta ao primeiro da mesma fileira; à esquerda do primeiro fica onde está */
    private boolean edgeOfRow(View f, boolean right) {
        View rowView = outer.findContainingItemView(f);
        if (rowView == null) return false;
        if (!(outer.getChildViewHolder(rowView) instanceof RowsAdapter.RH)) return false; // destaque: botões normais
        RowsAdapter.RH h = (RowsAdapter.RH) outer.getChildViewHolder(rowView);
        View cell = h.list.findContainingItemView(f);
        if (cell == null) return false;
        int pos = h.list.getChildAdapterPosition(cell), n = h.adapter.getItemCount();
        if (right && pos == n - 1) {
            if (n > 1) PosterAdapter.focusAt(h.list, 0);   // volta ao primeiro da mesma fileira (rola até lá se preciso)
            return true;
        }
        return !right && pos == 0;
    }

    private boolean moveRow(View f, boolean up) {
        View rowView = outer.findContainingItemView(f);
        if (rowView == null) return false;
        int rowPos = outer.getChildAdapterPosition(rowView);
        if (rowPos < 0 || rowPos >= rows.shown.size()) return false;
        Row cur = rows.shown.get(rowPos);
        RecyclerView.ViewHolder curVh = outer.getChildViewHolder(rowView);
        if (curVh instanceof RowsAdapter.RH) {
            RowsAdapter.RH h = (RowsAdapter.RH) curVh;
            View cell = h.list.findContainingItemView(f);
            if (cell != null) cur.focus = h.list.getChildAdapterPosition(cell);
        }
        int target = rowPos + (up ? -1 : 1);
        if (target < 0) { (spotPlay != null ? spotPlay : tabViews.get(tab)).requestFocus(); return true; }
        if (target >= rows.shown.size()) return true;
        int[] loc = new int[2];
        f.getLocationOnScreen(loc);
        final int x = loc[0];
        // a fileira que perde o foco encolhe (banner + sinopse somem) ANTES de rolar: se encolhesse
        // durante a rolagem, o que está embaixo subiria e a fileira de destino passaria do topo
        // (título cortado, pôsteres sob as abas). O post abaixo só roda depois do layout.
        outer.post(() -> {
            ((PosterAdapter.Linear) outer.getLayoutManager()).glideToTop(outer, target);
            focusRow(target, x, 0);
        });
        return true;
    }

    private void focusRow(int target, int x, int tries) {
        RecyclerView.ViewHolder vh = outer.findViewHolderForAdapterPosition(target);
        if (!(vh instanceof RowsAdapter.RH)) {
            // a fileira de destino ainda não existe (num aparelho lento criar uma fileira demora): empurra a lista até lá e espera mais, em vez de desistir e deixar o controle "preso"
            if (tries == 3) outer.scrollToPosition(target);
            if (tries < 45 && alive()) outer.postDelayed(() -> focusRow(target, x, tries + 1), 20);
            return;
        }
        RowsAdapter.RH h = (RowsAdapter.RH) vh;
        Row r = rows.shown.get(target);
        if (r.focus >= 0) {
            RecyclerView.ViewHolder c = h.list.findViewHolderForAdapterPosition(r.focus);
            if (c != null) { c.itemView.requestFocus(); return; }
            h.list.scrollToPosition(r.focus);
            int want = r.focus;
            h.list.post(() -> {
                RecyclerView.ViewHolder c2 = h.list.findViewHolderForAdapterPosition(want);
                if (c2 != null) c2.itemView.requestFocus(); else h.list.requestFocus();
            });
            return;
        }
        View best = null;
        int bestD = Integer.MAX_VALUE;
        int[] loc = new int[2];
        for (int i = 0; i < h.list.getChildCount(); i++) {
            View c = h.list.getChildAt(i);
            c.getLocationOnScreen(loc);
            int d = Math.abs(loc[0] - x);
            if (d < bestD) { bestD = d; best = c; }
        }
        if (best != null) best.requestFocus();
        else if (tries < 14) outer.postDelayed(() -> focusRow(target, x, tries + 1), 20);
    }

    // ---------- área de cima fixa: sempre mostra o título selecionado ----------

    private void buildSpot(LinearLayout root) {
        // o cartão: cantos arredondados, a imagem real do título e, por cima, o painel de vidro (só semitransparente: sem desfoque, que pesa na TV)
        spotCard = new FrameLayout(this);
        spotCard.setBackground(Ui.round(0x14FFFFFF, Ui.dp(this, 22)));
        final float rad = Ui.dp(this, 22);
        spotCard.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), rad); }
        });
        spotCard.setClipToOutline(true);
        FrameLayout artBox = new FrameLayout(this);   // as duas imagens ficam juntas aqui: o Z delas só ordena dentro desta caixa (o painel fica sempre por cima)
        spotBg = new ImageView(this);
        spotBg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        spotBg.setAlpha(0f);
        artBox.addView(spotBg, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        spotBg2 = new ImageView(this);
        spotBg2.setScaleType(ImageView.ScaleType.CENTER_CROP);
        spotBg2.setAlpha(0f);
        artBox.addView(spotBg2, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        spotCard.addView(artBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        spotBox = new LinearLayout(this);
        spotBox.setOrientation(LinearLayout.VERTICAL);
        spotBox.setPadding(Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 20), Ui.dp(this, 16));
        GradientDrawable glass = Ui.round(0x38FFFFFF, Ui.dp(this, 18)); glass.setStroke(Ui.dp(this, 1), 0x4DFFFFFF);   // claro e transparente
        spotBox.setBackground(glass);

        // selos: «Em destaque» (só no título recomendado, na cor do serviço) e o tipo do título
        LinearLayout badges = new LinearLayout(this);
        badges.setOrientation(LinearLayout.HORIZONTAL);
        badges.setGravity(Gravity.CENTER_VERTICAL);
        spotBadge = Ui.text(this, "EM DESTAQUE", 12, true, 0xFFFFFFFF);
        spotBadge.setTypeface(Ui.inter(this, true));
                spotBadge.setSingleLine(true);
        spotBadge.setBackground(Ui.round(color, Ui.dp(this, 6)));
        spotBadge.setPadding(Ui.dp(this, 8), Ui.dp(this, 3), Ui.dp(this, 8), Ui.dp(this, 3));
        LinearLayout.LayoutParams bgl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bgl.rightMargin = Ui.dp(this, 6);
        badges.addView(spotBadge, bgl);
        spotKicker = Ui.text(this, "", 12, true, 0xFFFFFFFF);
        spotKicker.setTypeface(Ui.inter(this, true));
        spotKicker.setSingleLine(true);
        spotKicker.setBackground(Ui.round(0xCC000000, Ui.dp(this, 6)));   // quase opaca: o «Filme» lia-se mal sobre imagens claras
        spotKicker.setPadding(Ui.dp(this, 8), Ui.dp(this, 3), Ui.dp(this, 8), Ui.dp(this, 3));
        badges.addView(spotKicker, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        spotBox.addView(badges, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 26)));

        // título em Inter ExtraBold (uma ou duas linhas)
        spotTitle = Ui.text(this, "", TITLE_SP, true, 0xFFFFFFFF);
        spotTitle.setTypeface(Ui.interXBold(this));
        spotTitle.setMaxLines(2);
        spotTitle.setLineSpacing(0, 0.98f);
        spotTitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.topMargin = Ui.dp(this, 8);
        spotBox.addView(spotTitle, tl);

        spotMeta = Ui.text(this, "", 15, false, 0xFFFFFFFF);   // 30 px, branco puro: lê-se sobre o véu desenhado na imagem
        spotMeta.setTypeface(Ui.inter(this, false));
        spotMeta.setMinLines(1); spotMeta.setSingleLine(true);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ml.topMargin = Ui.dp(this, 4);
        spotBox.addView(spotMeta, ml);
        // a sinopse não aparece no cartão (o painel fica limpo); o texto continua a ser pedido para o género
        spotDesc = Ui.text(this, "", 14, false, 0xBFFFFFFF);

        spotBtns = new LinearLayout(this);
        spotBtns.setOrientation(LinearLayout.HORIZONTAL);
        spotPlay = Ui.cinemaButton(this, "▶  Ver", true);
        spotMore = Ui.cinemaButton(this, "+  Mais tarde", false);   // põe (ou tira) o título da lista, como na ficha
        spotBtns.addView(spotPlay);
        spotBtns.addView(Ui.space(this, 10, 1));
        spotBtns.addView(spotMore);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bl.topMargin = Ui.dp(this, 12);
        spotBox.addView(spotBtns, bl);
        spotPlay.setOnClickListener(v -> { if (featured != null) openTitle(featured, true); });
        spotMore.setOnClickListener(v -> toggleLater());
        for (View b : new View[]{spotPlay, spotMore}) b.setOnKeyListener((v, code, ev) -> {
            if (ev.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
            if (code == android.view.KeyEvent.KEYCODE_DPAD_DOWN && errorBtn != null) { errorBtn.requestFocus(); return true; }
            if (code == android.view.KeyEvent.KEYCODE_DPAD_DOWN && outer != null) { int[] loc = new int[2]; v.getLocationOnScreen(loc); focusRow(0, loc[0], 0); return true; }
            if (code == android.view.KeyEvent.KEYCODE_DPAD_UP) { tabViews.get(tab).requestFocus(); return true; }
            return false;
        });
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(Ui.dp(this, PANEL_W_DP), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START | Gravity.TOP);   // ancorado em cima: mudar de uma para duas linhas só mexe no que está por baixo
        pl.leftMargin = Ui.dp(this, 16); pl.topMargin = Ui.dp(this, 16);
        spotCard.addView(spotBox, pl);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, SPOT_FULL_DP));
        cl.leftMargin = Ui.safeX(this); cl.rightMargin = Ui.safeX(this);
        root.addView(spotCard, cl);
    }

    /** "Mais tarde" do destaque: põe o título recomendado na lista (ou tira, se já lá está), com os mesmos rótulos e a mesma gravação da ficha */
    private void toggleLater() {
        if (featured == null) return;
        if (!Conta.loggedIn(this)) { startActivity(new Intent(this, TvLoginActivity.class)); return; }
        final String id = PosterAdapter.keyOf(featured);
        final boolean add = !Conta.inLibrary(this, id);
        paintLater(add);
        final Context c = getApplicationContext();
        final JSONObject m = featured;
        Net.async(() -> { Conta.setInLibrary(c, m, add); return true; }, (ok, e) -> {
            if (e != null && alive()) { android.widget.Toast.makeText(this, "Não foi possível guardar.", android.widget.Toast.LENGTH_SHORT).show(); refreshLater(); }
        });
    }

    private void paintLater(boolean in) { spotMore.setText(in ? "✓  Na lista" : "+  Mais tarde"); }

    /** o botão diz «Na lista» quando o título em destaque já está na lista */
    private void refreshLater() {
        if (featured != null && spotMore != null) paintLater(Conta.inLibrary(this, PosterAdapter.keyOf(featured)));
    }

    /** dentro das fileiras (ou da grade) os botões somem num instante e a área encolhe, sem espaço morto; ao voltar aos botões, volta ao tamanho cheio */
    private void spotMode(boolean inRows) {
        if (compact == inRows) return;
        compact = inRows;
        spotBtns.animate().cancel();
        if (inRows) {
            spotBtns.animate().alpha(0f).setDuration(110).withLayer().withEndAction(() -> {
                if (!compact) return;
                spotBtns.setVisibility(View.GONE);
                setSpotHeight(SPOT_COMPACT_DP);
            }).start();
        } else {
            setSpotHeight(SPOT_FULL_DP);
            spotBtns.setVisibility(View.VISIBLE);
            spotBtns.setAlpha(0f);
            spotBtns.animate().alpha(1f).setDuration(140).withLayer().start();
        }
    }

    private void setSpotHeight(int dp) {
        ViewGroup.LayoutParams lp = spotCard.getLayoutParams();
        int px = Ui.dp(this, dp);
        if (lp.height != px) { lp.height = px; spotCard.setLayoutParams(lp); }
    }

    private void spotlight(JSONObject m, boolean now) {
        if (spotBox == null || m == null || m == spotPending) return;
        spotPending = m;
        if (TvPerf.on) android.util.Log.i("GFPERF", "spot-focus|" + m.optString("name"));
        spotBox.removeCallbacks(spotApply);
        if (now) spotApply.run(); else spotBox.postDelayed(spotApply, 120); // segurando o botão do controle só a última troca é desenhada
    }

    /** os selos (tipo; «Em destaque» só no título recomendado) e, por baixo do título, o ano e o género */
    private void setSpotMeta(JSONObject m, String id) {
        spotKicker.setText("series".equals(m.optString("type")) ? "Série" : "Filme");
        spotBadge.setVisibility(m == featured ? View.VISIBLE : View.GONE);
        List<String> parts = new ArrayList<>();
        if (!m.optString("releaseInfo").isEmpty()) parts.add(m.optString("releaseInfo"));
        String g = m.optString("genre", "");
        JSONArray ga = m.optJSONArray("genres");
        if (g.isEmpty() && ga != null && ga.length() > 0) g = ga.optString(0);
        if (g.isEmpty() && genreCache.get(id) != null) g = genreCache.get(id);
        if (!g.isEmpty()) parts.add(g);
        spotMeta.setText(TextUtils.join("  ·  ", parts));
    }

    /** o título numa ou duas linhas (30 sp); os muito compridos descem para 23 sp */
    private void setSpotTitle(String name) {
        float one = Ui.dp(this, PANEL_W_DP - 40);
        spotTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, TITLE_SP);
        spotTitle.setText(name);
        if (spotTitle.getPaint().measureText(name) > one * 1.8f) spotTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, TITLE_LONG_SP);
    }

    private final Runnable spotApply = new Runnable() {
        @Override public void run() {
            final JSONObject m = spotPending;
            if (m == null || !alive()) return;
            final int tok = ++spotTok;
            final String id = m.has("_id") ? m.optString("_id") : m.optString("id");
            setSpotTitle(m.optString("name"));
            setSpotMeta(m, id);
            if (m == featured) refreshLater();
            String known = descCache.get(id);
            spotDesc.setText(known != null ? known : "");
            spotLoadUrl = TvImages.backdropUrl(m);
            loadArt(m.optString("name"));
            if (TvPerf.on) android.util.Log.i("GFPERF", "spot-info|" + m.optString("name"));
            if (known != null) return;
            spotDesc.postDelayed(() -> {
                if (tok != spotTok) return;
                Net.async(() -> {
                    if (tok != spotTok) return null;   // o foco já passou para outro título: não gasta rede nem processador
                    String d = Conta.ptDescription(id), g = "";
                    try {
                        if (d == null || d.isEmpty() || (m.optString("genre").isEmpty() && m.optJSONArray("genres") == null)) {
                            JSONObject f = Conta.meta(m.optString("type"), id);
                            if (d == null || d.isEmpty()) d = f.optString("description", "");
                            JSONArray ga = f.optJSONArray("genres");
                            if (ga != null && ga.length() > 0) g = ga.optString(0);
                        }
                    } catch (Exception e) { if (d == null) d = ""; }
                    return new String[]{d == null ? "" : d, g};
                }, (r, e) -> {
                    if (r == null) return;
                    descCache.put(id, r[0]);
                    if (!r[1].isEmpty()) genreCache.put(id, r[1]);
                    if (tok == spotTok) { spotDesc.setText(r[0]); if (!r[1].isEmpty()) setSpotMeta(m, id); }
                });
            }, 100);
        }
    };

    /** tamanho (px) em que a imagem do cartão é decodificada: o do cartão (no máximo 1600 de largura) */
    private int[] spotSize() {
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        int cw = dm.widthPixels - 2 * Ui.safeX(this), ch = Ui.dp(this, SPOT_FULL_DP);
        int w = Math.min(cw, 1600);
        return new int[]{w, Math.round(w * (float) ch / cw)};
    }

    /** o fundo novo aparece por cima do antigo em 280 ms (mesmo quando já está na memória, onde o Glide não anima) */
    private void loadArt(String name) {
        final String url = spotLoadUrl;
        if (url == null || url.isEmpty()) {
            if (spotCur != null) spotCur.animate().alpha(0f).setDuration(280).start();
            spotUrl = "";
            return;
        }
        if (url.equals(spotUrl)) return;
        spotUrl = url;
        final ImageView front = spotCur, back = front == spotBg ? spotBg2 : spotBg;
        int[] sz = spotSize();
        TvImages.banner(this, url, sz[0], sz[1], ambientRgb).dontAnimate()
                .listener(new com.bumptech.glide.request.RequestListener<android.graphics.drawable.Drawable>() {
                    @Override public boolean onLoadFailed(com.bumptech.glide.load.engine.GlideException e, Object model, com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable> t, boolean first) { return true; }
                    @Override public boolean onResourceReady(android.graphics.drawable.Drawable r, Object model, com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable> t, com.bumptech.glide.load.DataSource ds, boolean first) {
                        if (!url.equals(spotUrl)) return true;
                        if (TvPerf.on) android.util.Log.i("GFPERF", "spot-art|" + name + "|" + ds);
                        if (TvPerf.on && r instanceof android.graphics.drawable.BitmapDrawable) { android.graphics.Bitmap bm = ((android.graphics.drawable.BitmapDrawable) r).getBitmap(); TvPerf.img("spot", bm.getWidth(), bm.getHeight(), String.valueOf(bm.getConfig()), sz[0], sz[1]); }
                        if (front != null) { front.animate().cancel(); front.setAlpha(1f); front.setZ(0f); }
                        back.animate().cancel();
                        back.setZ(1f);
                        back.setAlpha(0f);
                        back.animate().alpha(1f).setDuration(280).start();   // sem withLayer(): numa ImageView o alpha vai direto na pintura (a camada era uma textura de ~5 MB sem ganho)
                        spotCur = back;
                        return false;
                    }
                }).into(back);
    }

    private List<JSONObject> prefMetas;
    private int prefPos, prefSpan;
    private final Runnable prefRun = () -> { if (alive()) prefetchSpotNow(prefMetas, prefPos, prefSpan); };

    /** pede os vizinhos só quando o foco pára um instante (com a tecla segurada passam dezenas de títulos por segundo e cada um pedia 14 imagens) */
    private void prefetchSpot(List<JSONObject> metas, int pos, int span) {
        if (spotBox == null || metas == null) return;
        prefMetas = metas; prefPos = pos; prefSpan = span;
        spotBox.removeCallbacks(prefRun);
        spotBox.postDelayed(prefRun, 180);
    }

    /** os fundos e logos dos vizinhos (3 de cada lado) já vêm para a memória/disco, no mesmo tamanho em que são mostrados */
    private void prefetchSpotNow(List<JSONObject> metas, int pos, int span) {
        if (spotBox == null || metas == null) return;
        final int[] sz = spotSize();
        final Context app = getApplicationContext();
        for (int d = 0; d <= span; d++) for (int sg = 1; sg >= -1; sg -= 2) {
            if (d == 0 && sg < 0) continue;
            int q = pos + sg * d;
            if (q < 0 || q >= metas.size()) continue;
            JSONObject mm = metas.get(q);
            String u = TvImages.backdropUrl(mm);
            if (!u.isEmpty()) TvImages.banner(app, u, sz[0], sz[1], ambientRgb).priority(com.bumptech.glide.Priority.LOW).preload(sz[0], sz[1]);
        }
    }

    // ---------- grade (abas Filmes / Séries) ----------

    private void showGrid(Services.Section sec) {
        final int gen = generation;
        RecyclerView grid = PosterAdapter.list(this);
        gridView = grid;
        outer = null;
        spotMode(true); // na grade não há botões: a área de cima só acompanha o título selecionado
        int pad = Math.round(Ui.safeX(this) / getResources().getDisplayMetrics().density) - 7;   // alinhada com o cartão (zona segura)
        grid.setPadding(Ui.dp(this, pad), Ui.dp(this, 6), Ui.dp(this, pad), Ui.dp(this, 30));
        PosterAdapter.Grid gm = new PosterAdapter.Grid(this, PosterAdapter.span(this, Ui.POSTER_W, pad));
        grid.setLayoutManager(gm);
        PosterAdapter.armExtra(grid, gm, Ui.dp(this, 175));
        PosterAdapter a = new PosterAdapter(Ui.POSTER_W, Ui.POSTER_H);
        a.accent = accent;
        a.cinema = true;   // desenho "Cinema": cantos de 10 dp, contorno claro e o selecionado sobe 6 dp (sem crescer)
        a.onFocusItem = (item, pos, has) -> { if (has) { spotlight(item, false); prefetchSpot(a.items, pos, 3); } };
        grid.setItemViewCacheSize(PosterAdapter.span(this, Ui.POSTER_W, pad) * 2);
        grid.getRecycledViewPool().setMaxRecycledViews(0, 40);
        grid.setAdapter(a);
        TvGenres.Bar bar = null;
        if (sec.byGenre) {
            // o título da grade e, ao lado, o botão do género (a lista filtra-se aqui, na memória; a grade troca de lista sem recarregar nada)
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            final TextView[] empty = new TextView[1];
            bar = new TvGenres.Bar(this, sec.title, accent, pad, (g, list) -> {
                if (gen != generation || !alive()) return;
                if (g < 0) genreSel.remove(sec.file); else genreSel.put(sec.file, g);
                a.set(null);   // sem comparar as duas listas: a troca é uma só, e não pesa com 2000 títulos
                a.set(list);
                grid.scrollToPosition(0);
                if (empty[0] != null) empty[0].setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
                if (!list.isEmpty()) { spotlight(list.get(0), false); prefetchSpotNow(list, 0, 3); }
            });
            genreBar = bar;
            col.addView(bar.view, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            FrameLayout body = new FrameLayout(this);
            body.addView(grid);
            empty[0] = Ui.text(this, "Nenhum título deste género.", 18, false, Ui.MUTED);
            empty[0].setGravity(Gravity.CENTER);
            empty[0].setVisibility(View.GONE);
            body.addView(empty[0], new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            col.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            content.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else content.addView(grid);
        showLoading();
        final Retry[] rt = new Retry[1];
        final TvGenres.Bar fbar = bar;
        rt[0] = new Retry(() -> loadGrid(sec, a, gen, rt[0], fbar));
        retries.add(rt[0]);
        loadGrid(sec, a, gen, rt[0], bar);
    }

    private void loadGrid(Services.Section sec, PosterAdapter a, int gen, Retry rt, TvGenres.Bar bar) {
        Net.async(() -> load(sec), (list, err) -> {
            if (gen != generation || !alive()) return;
            removeLoading();
            if (list == null) {   // falhou: mensagem com o botão "Tentar de novo" e uma nova tentativa sozinha
                showError(true);
                rt.fail();
                return;
            }
            rt.ok();
            hideError();
            if (list.isEmpty()) { showError(false); return; }
            Integer saved = genreSel.get(sec.file);
            if (bar == null || !bar.setData(list, saved == null ? -1 : saved)) a.set(list);   // com um género guardado a grade já abre filtrada
            if (spotPending == null) { spotlight(list.get(0), true); prefetchSpotNow(list, 0, 3); }
        });
    }

    // ---------- fileiras ----------

    static final class Row {
        String title;
        List<JSONObject> metas;
        boolean numbered, cont, loaded;
        boolean answered, failed;   // já respondeu (certo ou errado) uma vez / o último pedido falhou
        boolean genresAdded;        // (só a linha dos géneros) as fileiras de géneros já foram acrescentadas
        boolean prefetched; // os pôsteres desta fileira já foram pedidos ao Glide
        int focus = -1;   // último pôster selecionado nesta fileira
    }

    private void showRows(List<Services.Section> secs) {
        final int gen = generation;
        RecyclerView list = PosterAdapter.list(this);
        outer = list;
        gridView = null;
        spotMode(false);
        list.setPadding(0, 0, 0, Ui.dp(this, 40));
        PosterAdapter.Linear lm = new PosterAdapter.Linear(this, RecyclerView.VERTICAL);
        lm.suppress = true; // a rolagem vertical é feita por moveRow, deslizando
        list.setLayoutManager(lm);
        list.setItemViewCacheSize(4);
        rows = new RowsAdapter();
        list.setAdapter(rows);
        content.addView(list);
        showLoading();
        rows.onFirstRow = this::removeLoading;
        pending = 0;
        for (Services.Section sec : secs) if (!sec.cont) pending++;   // o Continuar a ver não conta: não há "Tentar de novo" para ele (tem as suas tentativas)

        for (Services.Section sec : secs) {
            Row r = new Row();
            r.title = sec.title;
            r.numbered = sec.numbered || sec.top10;
            r.cont = sec.cont;
            rows.slots.add(r);
            if (sec.cont) {
                contRow = r;
                contRetry = new Retry(() -> loadContinue(r, gen));
                retries.add(contRetry);
                loadContinue(r, gen);
                continue;
            }
            final Retry[] rt = new Retry[1];
            rt[0] = new Retry(() -> loadSection(sec, r, gen, rt[0]));
            retries.add(rt[0]);
            loadSection(sec, r, gen, rt[0]);
        }
    }

    /**
     * Uma fileira (ou o conjunto dos géneros). Se o pedido falhar, essa fileira fica de fora e tenta de novo sozinha (2, 5 e 15 s, e quando a rede volta); se não
     * houver nenhuma fileira para mostrar, aparece a mensagem com o botão "Tentar de novo".
     */
    private void loadSection(Services.Section sec, Row r, int gen, Retry rt) {
        Net.<Object>async(() -> { if (sec.genres) return Conta.data(sec.home + "-home"); return load(sec); }, (res, err) -> {
            if (gen != generation || !alive()) return;
            boolean first = !r.answered;
            r.answered = true;
            if (res == null) {                 // falhou
                r.failed = true;
                if (first) { r.loaded = true; r.metas = null; done(); }
                rt.fail();
                updateError();
                return;
            }
            rt.ok();
            r.failed = false;
            if (sec.genres) {
                r.loaded = true;
                JSONArray gs = ((JSONObject) res).optJSONArray("genres");
                if (gs != null && !r.genresAdded) {   // (duas respostas seguidas, por exemplo uma nova tentativa e a rede a voltar: os géneros entram uma só vez)
                    r.genresAdded = true;
                    int at = rows.slots.indexOf(r) + 1;
                    for (int i = 0; i < gs.length(); i++) {
                        JSONObject g = gs.optJSONObject(i);
                        if (g == null) continue;
                        Row gr = new Row();
                        gr.title = g.optString("title");
                        gr.metas = cap(Conta.metas(g.optJSONArray("metas")), 30);
                        gr.loaded = true;
                        rows.slots.add(at++, gr);
                    }
                    rows.sync();
                }
                if (first) done();
                updateError();
                return;
            }
            @SuppressWarnings("unchecked") List<JSONObject> metas = (List<JSONObject>) res;
            r.metas = cap(metas, r.numbered ? (sec.top10 ? 10 : 100) : 30);
            r.loaded = true;
            rows.sync();
            if (first) done();
            updateError();
        });
    }

    private void openTitle(JSONObject m, boolean autoplay) {
        try {
            JSONObject meta = new JSONObject().put("id", m.optString("id")).put("type", m.optString("type"))
                    .put("name", m.optString("name")).put("poster", m.optString("poster", "")).put("background", m.optString("background", ""));
            Intent i = new Intent(this, TvDetailActivity.class);
            i.putExtra("meta", meta.toString());
            i.putExtra("service", service.id);
            if (autoplay) i.putExtra("autoplay", true);
            startActivity(i);
        } catch (Exception ignored) {}
    }

    /** uma seção respondeu (certo ou errado) pela primeira vez; quando todas responderem, o "A carregar…" sai */
    private void done() {
        if (pending > 0) pending--;
        if (pending == 0) removeLoading();
        updateError();
    }

    private boolean anyFailed() {
        if (rows == null) return false;
        for (Row r : rows.slots) if (r.failed) return true;
        return false;
    }

    /** sem nenhuma fileira para mostrar e todos os pedidos respondidos: diz porquê (com "Tentar de novo" se foi uma falha); com fileiras, a mensagem sai */
    private void updateError() {
        if (rows == null || outer == null) return;
        if (!rows.shown.isEmpty()) { hideError(); removeLoading(); return; }
        if (pending > 0) return;
        showError(anyFailed());
    }

    private boolean errorRetryable;

    /** a mensagem de falha (ou de "nada por aqui"), no meio da área; a de falha tem o botão "Tentar de novo", com o foco quando a pessoa ainda não saiu de cima */
    private void showError(boolean retryable) {
        removeLoading();
        if (errorBox != null && errorRetryable == retryable) return;
        hideError();
        errorRetryable = retryable;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TextView t = Ui.text(this, retryable ? "Não foi possível carregar. Verifica a ligação à internet." : "Nada por aqui.", 18, false, Ui.MUTED);
        t.setGravity(Gravity.CENTER);
        box.addView(t);
        if (retryable) {
            TextView b = Ui.button(this, "Tentar de novo", 0xFFFFFFFF, 0xFF000000);
            b.setOnClickListener(v -> retryNow());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 18);
            box.addView(b, lp);
            errorBtn = b;
        }
        errorBox = box;
        content.addView(box);
        if (retryable) {
            View f = getCurrentFocus();
            if (f == null || f == spotPlay || f == spotMore) focusLater(errorBtn);
        }
    }

    private void hideError() {
        if (errorBox != null) content.removeView(errorBox);
        errorBox = null;
        errorBtn = null;
    }

    /** "Tentar de novo": volta ao "A carregar…" e refaz já o que falhou */
    private void retryNow() {
        hideError();
        showLoading();
        for (Retry r : new ArrayList<>(retries)) r.kick();
    }

    private TextView loadingView;

    private void showLoading() {
        removeLoading();
        loadingView = loading();
        content.addView(loadingView);
    }

    private void removeLoading() {
        if (loadingView != null) content.removeView(loadingView);
        loadingView = null;
    }

    private static List<JSONObject> cap(List<JSONObject> l, int n) {
        return l.size() > n ? new ArrayList<>(l.subList(0, n)) : l;
    }

    private static List<JSONObject> load(Services.Section sec) throws Exception {
        if (sec.file != null) {
            List<JSONObject> metas = Conta.metas(Conta.data(sec.file).optJSONArray("metas"));
            // abas Filmes/Séries dos serviços: junta o arquivo -extra (até 2000 títulos, como no celular)
            if (sec.grid && sec.file.matches("(netflix|disney|prime|hbo|appletv|paramount|globoplay|clarovideo)-(movie|series)")) {
                try {
                    Set<String> seen = new HashSet<>();
                    for (JSONObject m : metas) seen.add(m.optString("id"));
                    for (JSONObject m : Conta.metas(Conta.data(sec.file + "-extra").optJSONArray("metas")))
                        if (seen.add(m.optString("id"))) metas.add(m);
                } catch (Exception ignored) {} // sem o arquivo extra, fica a lista de sempre
            }
            return metas;
        }
        JSONObject home = Conta.data(sec.home + "-home");
        return Conta.metas(home.optJSONArray(sec.key));
    }

    // ---------- Continuar assistindo (só os títulos deste serviço) ----------

    private Retry contRetry;

    private void loadContinue(Row r, int gen) {
        if (!Conta.loggedIn(this)) { r.loaded = true; r.metas = null; if (rows != null) rows.sync(); return; }
        Context c = getApplicationContext();
        Net.async(() -> {
            List<JSONObject> all = Conta.continueWatching(c);
            List<JSONObject> out = new ArrayList<>();
            if (all.isEmpty()) return out;
            if (service.id.equals("cinemateca")) {
                Set<String> any = new HashSet<>();
                for (String s : Services.SERVICE_IDS) any.addAll(Conta.ids(s));
                if (any.isEmpty()) throw new java.io.IOException("sem as listas de códigos dos serviços");   // Conta.ids devolve vazio quando a rede falha: não é "nenhum título"
                for (JSONObject it : all) if (!any.contains(it.optString("_id"))) out.add(it);
            } else {
                Set<String> mine = new HashSet<>(Conta.ids(service.id));
                if (mine.isEmpty()) throw new java.io.IOException("sem a lista de códigos do serviço");
                if (service.id.equals("disney")) for (String f : new String[]{"disney-disney", "disney-pixar", "disney-marvel", "disney-starwars", "disney-natgeo"}) {
                    try { for (JSONObject m : Conta.metas(Conta.data(f).optJSONArray("metas"))) mine.add(m.optString("id")); } catch (Exception ignored) {}
                }
                for (JSONObject it : all) if (mine.contains(it.optString("_id"))) out.add(it);
            }
            return out;
        }, (list, err) -> {
            if (gen != generation || !alive()) return;
            if (list == null) {   // o pedido falhou: a fila que está no ecrã fica como está e repete-se sozinho (2, 5 e 15 s, e quando a rede volta)
                if (!r.loaded) { r.loaded = true; rows.sync(); }
                if (contRetry != null) contRetry.fail();
                return;
            }
            if (contRetry != null) contRetry.ok();
            Conta.warmEpisodes(c, list, () -> { if (alive() && gen == generation) loadContinue(r, gen); });
            boolean same = r.loaded && sig(r.metas).equals(sig(list));
            r.metas = list;
            r.loaded = true;
            if (same) return; // nada mudou: não redesenha a fileira (sem piscar)
            rows.sync();
            rows.changed(r);
        });
    }

    /** resumo do Continuar assistindo (títulos e onde parou) para saber se mudou */
    private static String sig(List<JSONObject> l) {
        if (l == null) return "";
        StringBuilder b = new StringBuilder();
        for (JSONObject it : l) {
            JSONObject st = it.optJSONObject("state");
            b.append(it.optString("_id")).append(':').append(st != null ? st.optString("video_id", "") : "").append(':').append(st != null ? st.optLong("timeOffset") / 30000 : 0).append(':').append(Conta.card(it)).append(',');
        }
        return b.toString();
    }

    @Override
    protected void onProgressSaved() {
        if (contRow != null) loadContinue(contRow, generation);
    }

    private boolean resumedOnce;

    @Override
    protected void onResume() {
        super.onResume();
        // ao voltar de um título (pode ter mudado o Continuar assistindo)
        // (se acabou de se ver um vídeo, a fila refaz-se uma só vez, em onProgressSaved: o progresso ainda está a ser gravado)
        if (resumedOnce && contRow != null && !progressPending()) loadContinue(contRow, generation);
        if (resumedOnce) refreshLater();   // a ficha pode ter posto ou tirado o título da lista
        resumedOnce = true;
    }

    /** clique num título do Continuar assistindo: vai direto ao que falta ver (TvBase.openContinueItem) */
    private void openContinue(JSONObject item) { openContinueItem(item); }

    private void removeDialog(JSONObject item, Row r) {
        JSONObject st = item.optJSONObject("state");
        String sub = "";
        if (st != null && st.optLong("duration") > 0) {
            long off = st.optLong("timeOffset") / 60000, dur = st.optLong("duration") / 60000;
            sub = "Parou em " + off + " min de " + dur + " min";
        }
        new TvSheet(this, item, sub)
                .action("✕   Remover do Continuar a ver", () -> {
                    int pos = r.metas.indexOf(item), at = rows.shown.indexOf(r);
                    r.metas.remove(item);
                    r.focus = Math.min(Math.max(pos, 0), r.metas.size() - 1);
                    rows.sync();
                    rows.changed(r);
                    // a seleção fica no título ao lado (ou na fileira de baixo, se esvaziou)
                    int target = Math.min(Math.max(at, 0), rows.shown.size() - 1);
                    if (target >= 0) outer.postDelayed(() -> { if (alive()) focusRow(target, 0, 0); }, 60);
                    Context c = getApplicationContext();
                    Net.async(() -> { Conta.rewind(c, item.optString("_id")); return true; }, (ok, e) -> {});
                })
                .action("Abrir a página (escolher outra fonte)", () -> PosterAdapter.open(this, item))
                .action("Cancelar", null)
                .show();
    }

    // ---------- adaptador das fileiras ----------

    private final class RowsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        final List<Row> slots = new ArrayList<>();
        final List<Row> shown = new ArrayList<>();
        Runnable onFirstRow;

        /** mostra só as fileiras já carregadas e com títulos, sem perder o item selecionado */
        void sync() {
            List<Row> next = new ArrayList<>();
            for (Row r : slots) if (r.loaded && r.metas != null && !r.metas.isEmpty()) next.add(r);
            for (int i = shown.size() - 1; i >= 0; i--) if (!next.contains(shown.get(i))) { shown.remove(i); notifyItemRemoved(i); }
            for (int i = 0; i < next.size(); i++) if (i >= shown.size() || shown.get(i) != next.get(i)) {
                if (!shown.contains(next.get(i))) { shown.add(i, next.get(i)); notifyItemInserted(i); }
            }
            if (!shown.isEmpty() && onFirstRow != null) { onFirstRow.run(); onFirstRow = null; }
            if (featured == null && !shown.isEmpty()) { // a recomendação de entrada: o primeiro título da primeira fileira que não seja o Continuar a ver
                Row pick = null;
                for (Row r : shown) if (!r.cont && r.metas != null && !r.metas.isEmpty()) { pick = r; break; }
                if (pick == null) pick = shown.get(0);
                if (pick.metas != null && !pick.metas.isEmpty()) {
                    featured = pick.metas.get(0);
                    if (!compact) spotlight(featured, true);
                    prefetchSpotNow(pick.metas, 0, 3);
                }
            }
            // ainda não entrou nas fileiras: fica sempre no topo (o que carrega depois não empurra a tela)
            View f = getCurrentFocus();
            if (outer != null && (f == null || tabViews.contains(f) || f == spotPlay || f == spotMore)) outer.scrollToPosition(0);
        }

        void changed(Row r) {
            int i = shown.indexOf(r);
            if (i >= 0) notifyItemChanged(i);
        }

        final class RH extends RecyclerView.ViewHolder {
            final TextView title;
            final RecyclerView list;
            final PosterAdapter adapter;
            RH(LinearLayout v, TextView t, RecyclerView l, PosterAdapter a) { super(v); title = t; list = l; adapter = a; }
        }

        @NonNull @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context c = parent.getContext();
            LinearLayout v = new LinearLayout(c);
            v.setOrientation(LinearLayout.VERTICAL);
            v.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView t = Ui.text(c, "", 20, true, 0xFFFFFFFF);
            t.setTypeface(Ui.inter(c, true));   // títulos das fileiras em Inter
            t.setPadding(Ui.safeX(c), Ui.dp(c, 12), Ui.safeX(c), Ui.dp(c, 2));
            v.addView(t);
            RecyclerView l = PosterAdapter.list(c);
            l.setPadding(Ui.safeX(c) - Ui.dp(c, 7), 0, Ui.safeX(c), 0);
            PosterAdapter.Linear llm = new PosterAdapter.Linear(c, RecyclerView.HORIZONTAL);
            llm.smooth = true; // o pôster selecionado desliza em vez de saltar
            PosterAdapter.armExtra(l, llm, Ui.dp(c, 220)); // dois cartões a mais já montados para lá das pontas (só depois da primeira imagem, para não atrasar a abertura)
            l.setLayoutManager(llm);
            l.setItemViewCacheSize(4);
            l.setRecycledViewPool(pool);
            PosterAdapter a = new PosterAdapter(Ui.POSTER_W, Ui.POSTER_H);
            a.accent = accent;
            a.cinema = true; a.numGradient = true;   // o Top 10 usa números grandes e sólidos, em degradê (sem sombra ao vivo: só o aro e a subida)
            a.numColor1 = 0xFFFFF4E2; a.numColor2 = 0xFF77726D;
            l.setClipChildren(false); v.setClipChildren(false);
            l.setAdapter(a);
            v.addView(l, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, listDp())));
            RH rh = new RH(v, t, l, a);
            a.onFocusItem = (item, pos, has) -> rowFocus(rh, item, pos, has);
            return rh;
        }

        /** o foco chegou a esta fileira: as imagens da fileira de baixo começam a vir já (só as primeiras, as que aparecem sem rolar) */
        private void prefetchBelow(RH h) {
            int pos = h.getBindingAdapterPosition();
            if (pos < 0 || pos + 1 >= shown.size()) return;
            Row next = shown.get(pos + 1);
            if (next.prefetched || next.metas == null) return;
            next.prefetched = true;
            Context c = h.list.getContext();
            for (int i = 0; i < next.metas.size() && i < 8; i++) Ui.preloadPoster(c, next.metas.get(i));
            prefetchSpotNow(next.metas, 0, 2);
        }

        /** o foco entrou num título da fileira: a área de cima passa a mostrar esse título */
        void rowFocus(RH h, JSONObject item, int pos, boolean has) {
            if (!has) return;
            spotMode(true);
            spotlight(item, false);
            prefetchSpot(h.adapter.items, pos, 3);
            prefetchBelow(h);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder vh, int position) {
            Row r = shown.get(position);
            RH h = (RH) vh;
            h.title.setText(r.title);
            h.adapter.mode(r.numbered, r.cont);
            h.adapter.longPress = r.cont ? (item, p) -> removeDialog(item, r) : null;
            h.adapter.opener = r.cont ? TvCatalogActivity.this::openContinue : null;
            h.adapter.set(r.metas);
            h.list.scrollToPosition(Math.max(0, Math.min(r.focus, r.metas.size() - 1)));
        }

        @Override public int getItemCount() { return shown.size(); }
    }

    // ---------- textos de estado ----------

    private TextView loading() { return message("A carregar…"); }

    private TextView message(String s) {
        TextView t = Ui.text(this, s, 18, false, Ui.MUTED);
        t.setGravity(Gravity.CENTER);
        t.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return t;
    }
}
