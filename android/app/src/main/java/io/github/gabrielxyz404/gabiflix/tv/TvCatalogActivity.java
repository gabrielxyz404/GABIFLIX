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
    // Marvel (linha do tempo + abas Tudo | Filmes | Séries + grade)
    private static final int MARVEL_BG = 0xFF13060A, MARVEL_RED = 0xFF7F0C13;
    private View stageView;
    private TvPalco.Tema tema;                  // as cores e o recorte deste serviço
    private int cardH, artRgb;                  // altura do destaque (px) e a cor do fundo desenhado na imagem
    private LinearLayout brands;                // Disney+: as marcas em cartões no fundo do destaque (são separadores, fora do topo)
    private int lastBrand = 3;                  // a marca que teve o foco por último (índice do separador)
    private int ambientColor;
    private RecyclerView tlView;                 // a linha do tempo (1.ª fila focável)
    private final List<TextView> segViews = new ArrayList<>();
    private int segSel;                          // 0 Tudo, 1 Filmes, 2 Séries
    // página do serviço: a área de cima (fundo à direita, logo/título, informação e botões) fica fixa; só as fileiras rolam por baixo
    private int accent, accent2, ambientRgb = 0x07070A;
    private ImageView spotBg, spotBg2, spotCur;   // dois fundos que se alternam: o novo aparece por cima do antigo (sem corte, mesmo vindo da memória)
    private FrameLayout spotCard;               // o cartão grande do destaque (cantos arredondados, imagem real e o painel de vidro por cima)
    private LinearLayout spotBox, spotBtns;      // spotBox: o painel de vidro (selos, título, informação e botões)
    private TextView spotTitle, spotMeta, spotDesc;
    private Ui.IconBtn spotPlay, spotMore;
    private JSONObject spotPending, featured;     // o que está (ou vai ficar) em cima; a recomendação de entrada
    private String spotUrl = "", spotLoadUrl = "";
    private int spotTok, spotExtra;   // spotExtra: altura (px) do cabeçalho, que fica por cima da imagem
    private View pageRoot;
    private boolean compact; // a página está subida (foco nas filas): o destaque saiu do ecrã
    //                      // dentro das fileiras: os botões somem e a área encolhe
    private final Map<String, String> descCache = new HashMap<>(), genreCache = new HashMap<>();
    private static final int CUBE_DP = 24;
    // falhas de rede: cada pedido que falha tem a sua nova tentativa automática (2, 5, 15 s e quando a rede volta); a mensagem tem o botão "Tentar de novo"
    private final List<Retry> retries = new ArrayList<>();
    private View errorBox;
    private TextView errorBtn;

    /** altura (dp) da lista de uma fileira */
    private int listDp() { return Ui.POSTER_H + 14; }
    private static final int HEADER_TABS = 3;      // Disney+: Início, Filmes e Séries ficam no topo; o resto são as marcas
        private static final int CARD_MARGIN_DP = 28, PANEL_W_DP = 600;

    /** capas das filas em dp (99 x 143; na Disney+, com as marcas por cima, 87 x 125) */
    private int rowW() { return service.id.equals("disney") ? 87 : 99; }
    private int rowH() { return service.id.equals("disney") ? 125 : 143; }

    static final class RecycledViewPool extends RecyclerView.RecycledViewPool {
        RecycledViewPool() { setMaxRecycledViews(0, 40); setMaxRecycledViews(1, 40); setMaxRecycledViews(2, 24); }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        holdSkeleton = io.github.gabrielxyz404.gabiflix.BuildConfig.GF_BENCH && getIntent().getBooleanExtra("gfTestSkeleton", false);   // só nos testes: fica no esqueleto para o capturar
        service = Services.find(getIntent().getStringExtra("service"));
        color = Ui.parseColor(service.color, 0xFFFFFFFF);
        accent = color;
        accent2 = Ui.accent2(service.id, color);
        tema = TvPalco.tema(service.id);
        final int ambient = tema.fundo;   // o tom do serviço, escuro, o mesmo em toda a página
        cardH = Ui.du(this, service.id.equals("disney") ? 716 : 680);   // a Disney+ leva as marcas por cima da 1.ª fila
        ambientRgb = ambient & 0xFFFFFF;
        ambientColor = ambient;
        artRgb = ambient;
        getWindow().getDecorView().setBackgroundColor(ambient);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        // topo: o logótipo do serviço (sem ele, o nome) e os separadores em pílulas; o ativo é a pílula cheia
        View logo = logoView();
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        tabs.setClipChildren(false);
        final boolean disney = service.id.equals("disney");
        if (disney) { brands = new LinearLayout(this); brands.setOrientation(LinearLayout.HORIZONTAL); brands.setClipChildren(false); }
        for (int i = 0; i < service.tabs.length; i++) {
            final int idx = i;
            final boolean brand = disney && i >= HEADER_TABS;
            TextView t = Ui.textPx(this, Tr.t(service.tabs[i]), 28, true, Ui.TEXT);
            t.setTypeface(Ui.interXBold(this));   // a letra escura sobre a pílula clara lê-se fraca na TV com o peso normal
            t.setFocusable(true);
            t.setClickable(true);
            t.setGravity(Gravity.CENTER);
            t.setOnClickListener(v -> selectTab(idx));
            t.setOnFocusChangeListener((v, has) -> {
                if (has && brand) lastBrand = idx;
                v.animate().scaleX(has ? 1.08f : 1f).scaleY(has ? 1.08f : 1f).setDuration(110).start();
            });
            LinearLayout.LayoutParams lp = brand ? new LinearLayout.LayoutParams(Ui.du(this, 210), Ui.du(this, 92))
                    : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.du(this, 64));
            lp.rightMargin = Ui.du(this, brand ? 18 : 12);
            (brand ? brands : tabs).addView(t, lp);
            tabViews.add(t);
            if (brand) t.setOnKeyListener((v, code, ev) -> brandKey(v, idx, code, ev));
            else t.setOnKeyListener((v, code, ev) -> {   // do topo desce-se sempre para o «Ver» (a procura do sistema caía no «Mais Tarde»)
                if (code != android.view.KeyEvent.KEYCODE_DPAD_DOWN || ev.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
                spotPlay.requestFocus();
                return true;
            });
        }

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setClipChildren(false);
        header.setPadding(Ui.safeX(this), Ui.du(this, 56), Ui.safeX(this), Ui.du(this, 8));
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ll.rightMargin = Ui.du(this, 48);
        header.addView(logo, ll);
        header.addView(tabs, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.du(this, 88)));
        // o destaque ocupa o ecrã de lado a lado e desde o topo; o logo do serviço e os separadores ficam por cima da imagem (sombra suave em cima, dentro do bitmap)
        paintTabs();   // as pílulas já com o tamanho final antes de medir o cabeçalho
        header.measure(View.MeasureSpec.makeMeasureSpec(getResources().getDisplayMetrics().widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        spotExtra = header.getMeasuredHeight();
        FrameLayout top = new FrameLayout(this);
        buildSpot(top);
        top.addView(header, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        root.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        content = new FrameLayout(this);
        // o conteúdo tem a altura do ecrã inteiro: a página (destaque + conteúdo) é uma coluna que sobe de uma vez quando o foco desce para as filas
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, getResources().getDisplayMetrics().heightPixels));

        // fundo: o tom do serviço, liso do topo ao fundo (nada de degradês para o preto; a imagem do destaque vive só dentro do cartão)
        FrameLayout stage = new FrameLayout(this);
        stage.setBackgroundColor(ambient);
        stageView = stage;
        pageRoot = root;
        // altura EXATA (destaque + ecrã inteiro) e sem recorte: com WRAP_CONTENT a coluna ficava limitada à altura do ecrã e o que passava dela (as filas de baixo) não se desenhava depois de subir
        root.setClipChildren(false);
        stage.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, cardH + getResources().getDisplayMetrics().heightPixels, Gravity.TOP));
        setContentView(stage);
        // o destaque é a primeira secção da página: com o foco nas filas (ou na grade) a página sobe e ele sai do ecrã; com o foco nos botões ou nos separadores volta (um só ouvinte)
        stage.getViewTreeObserver().addOnGlobalFocusChangeListener((oldF, newF) -> {
            if (newF == null || aCaminho() && !isInside(newF, content)) return;   // o foco vai a caminho de um cartão que ainda não existe: um pouso de passagem no topo não faz a página descer
            spotMode(isInside(newF, content));
            marvelMode(newF);
        });
        selectTab(0);
        if (io.github.gabrielxyz404.gabiflix.BuildConfig.GF_BENCH) { int tt = getIntent().getIntExtra("gfTestTab", 0); if (tt > 0 && tt < service.tabs.length) selectTab(tt); }   // só nos testes de capturas
        if (io.github.gabrielxyz404.gabiflix.BuildConfig.GF_BENCH) TvTeclasTeste.corre(this);
        focusLater(spotPlay); // entra com o foco no "Ver"
    }

    /** o logótipo do serviço; o do Paramount+ (azul sobre azul) e o do Claro video (vermelho sobre castanho) levam uma placa escura atrás. Sem logótipo, o nome */
    private View logoView() {
        android.graphics.Bitmap bm = ServiceLogos.bitmap(this, service.id);
        if (bm == null) {
            TextView t = Ui.textPx(this, service.name, 40, true, 0xFFFFFFFF);
            t.setSingleLine(true);
            return t;
        }
        int hPx = Ui.du(this, service.id.equals("netflix") ? 64 : service.id.equals("cinemateca") ? 56 : 80);
        float asp = ServiceLogos.aspect(bm);
        int wPx = Math.min(Math.round(hPx * asp), Ui.du(this, 260));
        ImageView v = new ImageView(this);
        v.setImageBitmap(bm);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setContentDescription(service.name);
        FrameLayout box = new FrameLayout(this);
        if (service.id.equals("paramount") || service.id.equals("clarovideo")) {
            box.setBackground(Ui.round(0xCC000000, Ui.du(this, 16)));
            box.setPadding(Ui.du(this, 16), Ui.du(this, 4), Ui.du(this, 16), Ui.du(this, 4));
        }
        box.addView(v, new FrameLayout.LayoutParams(wPx, Math.round(wPx / asp)));
        return box;
    }

    /**
     * separadores em pílulas cheias: o ativo na cor do serviço, os outros escuros; o que tem o foco fica branco com um anel (e cresce um pouco, visível ao longe).
     * Disney+: as marcas são cartões com o logótipo (se existir) no lugar do texto
     */
    private void paintTabs() {
        final int claro = 0xFFF4F4F6, escuro = 0xFF14141C;
        final int anel = service.id.equals("appletv") ? 0xFF8E8E96 : color;
        for (int i = 0; i < tabViews.size(); i++) {
            TextView t = tabViews.get(i);
            final boolean on = i == tab, brand = brands != null && i >= HEADER_TABS;
            android.graphics.drawable.Drawable focused, idle;
            if (brand) {
                float r = Ui.du(this, 14);
                android.graphics.drawable.GradientDrawable f = Ui.round(claro, r); f.setStroke(Math.max(3, Ui.du(this, 4)), anel);
                focused = f;
                idle = Ui.round(on ? claro : 0xE6141C30, r);
            } else {
                focused = TvPalco.pilula(this, tema, claro, claro, anel);
                idle = on ? TvPalco.pilula(this, tema, tema.aba, tema.aba2, 0) : TvPalco.pilula(this, tema, 0x73000000, 0x73000000, 0);
            }
            android.graphics.drawable.StateListDrawable sd = new android.graphics.drawable.StateListDrawable();
            sd.addState(new int[]{android.R.attr.state_focused}, focused);
            sd.addState(new int[]{}, idle);
            final int texto = !on ? 0xFFFFFFFF : brand ? escuro : tema.abaTexto;
            t.setTextColor(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{escuro, texto}));
            t.setBackground(sd);
            t.setPadding(brand ? 0 : Ui.du(this, 30), 0, brand ? 0 : Ui.du(this, 30), 0);
            String bid = brand ? brandId(service.tabs[i]) : "";
            if (bid.isEmpty()) continue;
            int logoH = Ui.du(this, 52), maxW = Ui.du(this, 150);
            android.graphics.Bitmap bm = ServiceLogos.brand(this, bid, logoH);
            if (bm == null) continue;
            // peso ótico igual: um wordmark largo (Pixar, National Geographic) fica mais baixo
            float asp = ServiceLogos.aspect(bm);
            int hFit = Math.min(logoH, Math.min(Math.round(logoH * 1.8f / (float) Math.sqrt(asp)), Math.round(maxW / asp)));
            if (hFit < logoH) { android.graphics.Bitmap sm = ServiceLogos.brand(this, bid, Math.max(1, hFit)); if (sm != null) bm = sm; }
            // o desenho é claro para o fundo escuro; sobre o branco (ativo ou foco) vira silhueta escura
            android.graphics.drawable.BitmapDrawable light = new android.graphics.drawable.BitmapDrawable(getResources(), bm);
            android.graphics.drawable.BitmapDrawable dark = new android.graphics.drawable.BitmapDrawable(getResources(), bm);
            dark.setColorFilter(escuro, android.graphics.PorterDuff.Mode.SRC_IN);
            android.graphics.drawable.StateListDrawable ls = new android.graphics.drawable.StateListDrawable();
            ls.addState(new int[]{android.R.attr.state_focused}, dark);
            ls.addState(new int[]{}, on ? dark : light);
            ls.setBounds(0, 0, bm.getWidth(), bm.getHeight());
            t.setText("");
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setPadding(Math.max(0, (Ui.du(this, 210) - bm.getWidth()) / 2), 0, 0, 0);
            t.setCompoundDrawables(ls, null, null, null);
            t.setContentDescription(Tr.t(service.tabs[i]));
        }
    }

    /** cartões das marcas (Disney+): cima volta ao «Ver», baixo entra no conteúdo, nas pontas não sai */
    private boolean brandKey(View v, int idx, int code, android.view.KeyEvent ev) {
        if (ev.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
        if (code == android.view.KeyEvent.KEYCODE_DPAD_LEFT) return idx == HEADER_TABS;
        if (code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) return idx == tabViews.size() - 1;
        if (code == android.view.KeyEvent.KEYCODE_DPAD_UP) { spotPlay.requestFocus(); return true; }
        if (code == android.view.KeyEvent.KEYCODE_DPAD_DOWN) { intoContent(v); return true; }
        return false;
    }

    private void intoContent(View from) {
        if (errorBtn != null) errorBtn.requestFocus();
        else if (outer != null) { int[] loc = new int[2]; from.getLocationOnScreen(loc); focusRow(0, loc[0], 0); }
        else if (!brandSeg.isEmpty()) brandSeg.get(brandSel).requestFocus();
        else if (tlView != null) PosterAdapter.focusAt(tlView, 0);
        else if (gridView != null && gridView.getAdapter() != null && gridView.getAdapter().getItemCount() > 0) PosterAdapter.focusAt(gridView, 0);
    }

    /** o separador do topo que está ativo (numa marca da Disney+, o «Início») */
    private View headerTab() { return tabViews.get(brands != null && tab >= HEADER_TABS ? 0 : tab); }

    private static String brandId(String name) {
        switch (name) {
            case "Disney": return "disney";
            case "Pixar": return "pixar";
            case "Marvel": return "marvel";
            case "Star Wars": return "starwars";
            case "National Geographic": return "natgeo";
            default: return "";
        }
    }

    private void selectTab(int idx) {
        tab = idx;
        paintTabs();
        generation++;
        semRumo();
        cancelRetries();
        // as listas da aba antiga devolvem as suas vistas (e os bitmaps das capas ao Glide) antes de saírem: removeAllViews() sozinho deixava-as penduradas
        final int recycledBefore = TvPerf.recycled;
        recycleLists();
        content.removeAllViews();
        errorBox = null; errorBtn = null; loadingView = null;
        if (TvPerf.on) android.util.Log.i("GFPERF", "tab-switch|" + idx + "|recycled=" + (TvPerf.recycled - recycledBefore));
        contRow = null;
        featured = null; spotPending = null; gridView = null; outer = null; genreBar = null; tlView = null; segViews.clear();
        marvelCol = null; marvelCollapsed = false; content.setClipChildren(true); brandSeg.clear();
        boolean marvel = service.id.equals("disney") && service.tabs[idx].equals("Marvel");   // tema vermelho só na Marvel
        final int marvelBg = MARVEL_BG;
        stageView.setBackgroundColor(marvel ? marvelBg : ambientColor); getWindow().getDecorView().setBackgroundColor(marvel ? marvelBg : ambientColor);
        final int rgb = marvel ? marvelBg : ambientColor;
        if (rgb != artRgb) { artRgb = rgb; spotUrl = ""; }   // o véu vai desenhado na imagem: com outro fundo, refaz-se
        spotBox.removeCallbacks(spotApply);
        String name = service.tabs[idx];
        List<Services.Section> secs = Services.sections(service, name);
        if (secs.size() == 2 && secs.get(0).timeline) showMarvel(secs.get(0), secs.get(1));
        else if (secs.size() == 2 && secs.get(0).grid && secs.get(1).grid) showBrand(secs.get(0), secs.get(1));
        else if (secs.size() == 1 && secs.get(0).grid) showGrid(secs.get(0), content);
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
        semRumo();
        if (f != null && !tabViews.contains(f)) { tabViews.get(tab).requestFocus(); return; }
        if (tab != 0) { selectTab(0); tabViews.get(0).requestFocus(); return; }
        super.onBackPressed();
    }

    // ---------- controle: cima/baixo vai fileira a fileira, sem procurar pela tela ----------

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        int k = e.getKeyCode();
        if (alvo != null && outer != null && teclaACaminho(e)) return true;
        if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && outer != null
                && (k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT || k == android.view.KeyEvent.KEYCODE_DPAD_LEFT)) {
            View f = getCurrentFocus();
            if (f != null && !tabViews.contains(f) && edgeOfRow(f, k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT, e.getRepeatCount() > 0)) return true;
        }
        if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && tlView != null && (k == android.view.KeyEvent.KEYCODE_DPAD_UP || k == android.view.KeyEvent.KEYCODE_DPAD_DOWN)) {
            // Marvel: abas de cima -> linha do tempo -> Tudo | Filmes | Séries -> grade (e ao contrário)
            View f = getCurrentFocus();
            boolean up = k == android.view.KeyEvent.KEYCODE_DPAD_UP;
            if (f != null && tabViews.contains(f) && f.getParent() == brands) { if (!up) { PosterAdapter.focusAt(tlView, 0); return true; } }
            else if (f != null && tlView.findContainingItemView(f) != null) { if (up) tabViews.get(tab).requestFocus(); else segViews.get(segSel).requestFocus(); return true; }
            else if (f != null && segViews.contains(f)) { if (up) PosterAdapter.focusAt(tlView, 0); else if (gridView != null && gridView.getAdapter() != null && gridView.getAdapter().getItemCount() > 0) PosterAdapter.focusAt(gridView, 0); return true; }
            else if (f != null && gridView != null && up && gridView.findContainingItemView(f) != null) {
                int pos = PosterAdapter.destino(gridView, gridView.getChildAdapterPosition(gridView.findContainingItemView(f))), span = ((PosterAdapter.Grid) gridView.getLayoutManager()).getSpanCount();
                if (pos >= 0 && pos < span) { segViews.get(segSel).requestFocus(); return true; }
            }
        }
        if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && !brandSeg.isEmpty() && brandSeg.contains(getCurrentFocus()) && (k == android.view.KeyEvent.KEYCODE_DPAD_UP || k == android.view.KeyEvent.KEYCODE_DPAD_DOWN)) {
            // Disney/Pixar/Star Wars/NatGeo: abas de cima -> Filmes | Séries -> botão do género -> grade
            if (k == android.view.KeyEvent.KEYCODE_DPAD_UP) tabViews.get(tab).requestFocus();
            else if (genreBar != null && genreBar.visible()) genreBar.pill.requestFocus();
            else if (gridView != null && gridView.getAdapter() != null && gridView.getAdapter().getItemCount() > 0) PosterAdapter.focusAt(gridView, 0);
            return true;
        }
        if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && genreBar != null && getCurrentFocus() == genreBar.pill) {
            // o botão do género: para cima vão as abas, para baixo o primeiro título da grade; para os lados não há nada
            if (k == android.view.KeyEvent.KEYCODE_DPAD_UP) { upTarget().requestFocus(); return true; }
            if (k == android.view.KeyEvent.KEYCODE_DPAD_DOWN) { if (gridView != null) PosterAdapter.focusAt(gridView, 0); return true; }
            if (k == android.view.KeyEvent.KEYCODE_DPAD_LEFT || k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) return true;
        }
        if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && (k == android.view.KeyEvent.KEYCODE_DPAD_UP || k == android.view.KeyEvent.KEYCODE_DPAD_DOWN)) {
            View f = getCurrentFocus();
            boolean up = k == android.view.KeyEvent.KEYCODE_DPAD_UP;
            if (f != null && outer != null && !tabViews.contains(f) && moveRow(f, up)) return true;
            if (f != null && gridView != null && up && !tabViews.contains(f)) {
                View item = gridView.findContainingItemView(f);
                int pos = item != null ? PosterAdapter.destino(gridView, gridView.getChildAdapterPosition(item)) : -1;
                int span = ((PosterAdapter.Grid) gridView.getLayoutManager()).getSpanCount();
                if (pos >= 0 && pos < span) { PosterAdapter.desiste(gridView); (genreBar != null && genreBar.visible() ? genreBar.pill : upTarget()).requestFocus(); return true; }
            }
        }
        if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && gridView != null && k >= android.view.KeyEvent.KEYCODE_DPAD_UP && k <= android.view.KeyEvent.KEYCODE_DPAD_RIGHT) {
            View f = getCurrentFocus();
            if (f != null && gridView.findContainingItemView(f) != null && PosterAdapter.gridMove(gridView, f, k)) return true;
        }
        return super.dispatchKeyEvent(e);
    }

    // ---------- comando depressa: a fileira para onde o foco já vai ----------

    private Row alvo;         // fileira para onde o foco está a caminho (a seta seguinte conta a partir dela, não da que ainda tem o foco)
    private int alvoTok, alvoX;

    /** nada fica a caminho: o foco vai para o topo, para outra aba ou para outra página */
    private void semRumo() {
        alvo = null; alvoTok++;
        if (gridView != null) PosterAdapter.desiste(gridView);
        if (tlView != null) PosterAdapter.desiste(tlView);
        if (outer != null) for (int i = 0; i < outer.getChildCount(); i++) {
            RecyclerView.ViewHolder vh = outer.getChildViewHolder(outer.getChildAt(i));
            if (vh instanceof RowsAdapter.RH) PosterAdapter.desiste(((RowsAdapter.RH) vh).list);
        }
    }

    private boolean aCaminho() { return alvo != null || gridView != null && PosterAdapter.destino(gridView, -1) >= 0; }

    /** uma tecla enquanto o foco ainda vai a caminho de outra fileira. true = tratada */
    private boolean teclaACaminho(android.view.KeyEvent e) {
        int k = e.getKeyCode(), at = rows.shown.indexOf(alvo);
        if (at < 0) { alvo = null; return false; }
        boolean down = e.getAction() == android.view.KeyEvent.ACTION_DOWN;
        switch (k) {
            case android.view.KeyEvent.KEYCODE_DPAD_UP: case android.view.KeyEvent.KEYCODE_DPAD_DOWN:
                if (down) irPara(at + (k == android.view.KeyEvent.KEYCODE_DPAD_UP ? -1 : 1), alvoX);
                return true;
            case android.view.KeyEvent.KEYCODE_DPAD_LEFT: case android.view.KeyEvent.KEYCODE_DPAD_RIGHT:
                if (down && alvo.focus >= 0) {
                    alvo.focus = Math.max(0, Math.min(alvo.metas.size() - 1, alvo.focus + (k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1)));
                    irPara(at, alvoX);
                }
                return true;
            case android.view.KeyEvent.KEYCODE_DPAD_CENTER: case android.view.KeyEvent.KEYCODE_ENTER:
                return true;   // OK a meio do caminho abria o título da fileira de onde se saiu
            default: return false;
        }
    }

    /** leva a página e o foco à fileira pedida; pedidos seguidos substituem o anterior */
    private void irPara(int target, int x) {
        if (target < 0) { semRumo(); (brands != null && tab < HEADER_TABS ? tabViews.get(lastBrand) : spotPlay).requestFocus(); return; }
        if (target >= rows.shown.size()) return;
        final Row r = rows.shown.get(target);
        final int tok = ++alvoTok;
        alvo = r; alvoX = x;
        // a rolagem e o foco só depois do layout em curso
        outer.post(() -> {
            if (tok != alvoTok || !alive() || outer == null) return;
            int at = rows.shown.indexOf(r);   // pode ter entrado uma fileira por cima (Continuar a ver)
            if (at < 0) { alvo = null; return; }
            ((PosterAdapter.Linear) outer.getLayoutManager()).glideToTop(outer, at);
            focusRow(r, x, 0, tok);
        });
        outer.postDelayed(() -> { if (tok == alvoTok) alvo = null; }, 1500);   // nunca fica preso
    }

    /** fim da fileira: à direita volta ao primeiro da mesma fileira; à esquerda do primeiro fica onde está */
    private boolean edgeOfRow(View f, boolean right, boolean segura) {
        View rowView = outer.findContainingItemView(f);
        if (rowView == null) return false;
        if (!(outer.getChildViewHolder(rowView) instanceof RowsAdapter.RH)) return false; // destaque: botões normais
        RowsAdapter.RH h = (RowsAdapter.RH) outer.getChildViewHolder(rowView);
        View cell = h.list.findContainingItemView(f);
        if (cell == null) return false;
        int pos = PosterAdapter.destino(h.list, h.list.getChildAdapterPosition(cell)), n = h.adapter.getItemCount();
        if (right && pos == n - 1) {
            if (n > 1 && !segura) PosterAdapter.focusAt(h.list, 0);   // volta ao primeiro da mesma fileira (rola até lá se preciso); com a tecla segurada pára no último, em vez de dar voltas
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
            if (cell != null) cur.focus = PosterAdapter.destino(h.list, h.list.getChildAdapterPosition(cell));
            PosterAdapter.desiste(h.list);   // um cartão que ainda vinha a caminho nesta fileira puxava o foco de volta para ela
        }
        int target = rowPos + (up ? -1 : 1);
        if (target >= rows.shown.size()) return true;
        int[] loc = new int[2];
        f.getLocationOnScreen(loc);
        irPara(target, loc[0]);
        return true;
    }

    /** das pílulas e das marcas para uma fileira */
    private void focusRow(int target, int x, int tries) {
        if (target < 0 || target >= rows.shown.size()) return;
        final int tok = ++alvoTok;
        alvo = rows.shown.get(target); alvoX = x;
        focusRow(alvo, x, tries, tok);
        if (outer != null) outer.postDelayed(() -> { if (tok == alvoTok) alvo = null; }, 1500);
    }

    private void focusRow(Row r, int x, int tries, int tok) {
        if (tok != alvoTok || !alive() || outer == null) return;
        int target = rows.shown.indexOf(r);
        RecyclerView.ViewHolder vh = target < 0 ? null : outer.findViewHolderForAdapterPosition(target);
        if (!(vh instanceof RowsAdapter.RH)) {
            // a fileira de destino ainda não existe (num aparelho lento criar uma fileira demora): empurra a lista até lá e espera mais, em vez de desistir e deixar o controle "preso"
            if (target >= 0 && tries == 15) ((androidx.recyclerview.widget.LinearLayoutManager) outer.getLayoutManager()).scrollToPositionWithOffset(target, 0);   // com o cimo da fileira no cimo (o scrollToPosition deixava-a encostada ao fundo, cortada)
            if (target >= 0 && tries < 60) outer.postDelayed(() -> focusRow(r, x, tries + 1, tok), 16); else alvo = null;
            return;
        }
        RowsAdapter.RH h = (RowsAdapter.RH) vh;
        if (r.focus >= 0) {   // onde se estava nesta fileira; o alvo limpa-se quando o foco lá chega (rowFocus)
            r.focus = Math.min(r.focus, r.metas.size() - 1);
            PosterAdapter.focusAt(h.list, r.focus);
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
        if (best != null) { alvo = null; best.requestFocus(); }
        else if (tries < 60) outer.postDelayed(() -> focusRow(r, x, tries + 1, tok), 16);
        else alvo = null;
    }

    // ---------- área de cima fixa: sempre mostra o título selecionado ----------

    private void buildSpot(FrameLayout root) {
        // o cartão: cantos arredondados, a imagem real do título e, por cima, o painel de vidro (só semitransparente: sem desfoque, que pesa na TV)
        spotCard = new FrameLayout(this);
        // sem cantos arredondados nem margens: a imagem vai de lado a lado e do topo até às filas (o que passa do cartão é cortado, e o cartão encolhe nas filas sem recarregar a imagem)
        FrameLayout artBox = new FrameLayout(this);   // as duas imagens ficam juntas aqui: o Z delas só ordena dentro desta caixa (o painel fica sempre por cima)
        spotBg = new ImageView(this);
        spotBg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        spotBg.setAlpha(0f);
        artBox.addView(spotBg, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        spotBg2 = new ImageView(this);
        spotBg2.setScaleType(ImageView.ScaleType.CENTER_CROP);
        spotBg2.setAlpha(0f);
        artBox.addView(spotBg2, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        spotCard.setClipChildren(false); root.setClipChildren(false);
        spotCard.addView(artBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, cardH, Gravity.TOP));
        // o recorte do serviço, por cima do fim da imagem (o esbatimento até ao fundo vai desenhado na própria imagem)
        if (tema.motivo != TvPalco.LISO) spotCard.addView(new TvPalco.Motivo(this, tema, ambientColor), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.du(this, TvPalco.Motivo.ALTURA), Gravity.BOTTOM));

        spotBox = new LinearLayout(this);
        spotBox.setOrientation(LinearLayout.VERTICAL);
        spotBox.setClipChildren(false);
        spotBox.setClipToPadding(false);
        int bp = Ui.du(this, 12);
        spotBox.setPadding(bp, bp, bp, bp);   // sem caixa nem vidro: o texto assenta direto na imagem (véu desenhado no bitmap)

        // o título grande; por baixo o tipo, o ano e o género, e a sinopse (2 linhas; 1 se o título ocupar 2)
        spotTitle = Ui.textPx(this, "", 96, !service.id.equals("appletv"), 0xFFFFFFFF);
        spotTitle.setMaxLines(2);
        spotTitle.setLineSpacing(0, 0.98f);
        spotTitle.setEllipsize(TextUtils.TruncateAt.END);
        spotTitle.setShadowLayer(14f, 0f, 3f, 0x99000000);
        spotBox.addView(spotTitle, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        spotMeta = Ui.textPx(this, "", 26, false, 0xFFFFFFFF);
        spotMeta.setSingleLine(true);
        spotMeta.setShadowLayer(8f, 0f, 2f, 0x99000000);   // sombra suave: lê-se também sobre imagens claras
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ml.topMargin = Ui.du(this, 8);
        spotBox.addView(spotMeta, ml);
        spotDesc = Ui.textPx(this, "", 26, false, 0xFFDCDCE2);
        spotDesc.setMaxLines(2);
        spotDesc.setEllipsize(TextUtils.TruncateAt.END);
        spotDesc.setShadowLayer(8f, 0f, 2f, 0x99000000);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(Ui.du(this, 800), ViewGroup.LayoutParams.WRAP_CONTENT);
        dl.topMargin = Ui.du(this, 10);
        spotBox.addView(spotDesc, dl);

        spotBtns = new LinearLayout(this);
        spotBtns.setOrientation(LinearLayout.HORIZONTAL);
        spotBtns.setClipChildren(false);
        spotPlay = new Ui.IconBtn(this, "play", Tr.t("Ver"), true);
        spotMore = new Ui.IconBtn(this, "plus", Tr.t("Mais Tarde"), false);   // põe (ou tira) o título da lista, como na ficha
        spotBtns.addView(spotPlay);
        spotBtns.addView(Ui.space(this, 8, 1));
        spotBtns.addView(spotMore);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bl.topMargin = Ui.du(this, 24);
        spotBox.addView(spotBtns, bl);
        spotPlay.setOnClickListener(v -> { if (featured != null) openTitle(featured); });   // abre a ficha; as fontes só se pedem lá
        spotMore.setOnClickListener(v -> toggleLater());
        for (View b : new View[]{spotPlay, spotMore}) b.setOnKeyListener((v, code, ev) -> {
            if (ev.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
            if (code == android.view.KeyEvent.KEYCODE_DPAD_DOWN && brands != null) { tabViews.get(tab >= HEADER_TABS ? tab : lastBrand).requestFocus(); return true; }
            if (code == android.view.KeyEvent.KEYCODE_DPAD_DOWN && errorBtn != null) { errorBtn.requestFocus(); return true; }
            if (code == android.view.KeyEvent.KEYCODE_DPAD_DOWN && outer != null) { intoContent(v); return true; }
            if (code == android.view.KeyEvent.KEYCODE_DPAD_UP) { headerTab().requestFocus(); return true; }
            return false;
        });
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(Ui.du(this, 1100), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START | Gravity.TOP);   // ancorado em cima: mudar de uma para duas linhas só mexe no que está por baixo
        pl.leftMargin = Math.max(0, Ui.safeX(this) - bp); pl.topMargin = Math.max(spotExtra, Ui.du(this, brands != null ? 184 : 214) - bp);
        spotCard.addView(spotBox, pl);
        if (brands != null) {
            FrameLayout.LayoutParams br = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
            br.leftMargin = Ui.safeX(this); br.bottomMargin = Ui.du(this, 16);
            spotCard.addView(brands, br);
        }
        root.addView(spotCard, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, cardH));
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
            if (e != null && alive()) { android.widget.Toast.makeText(this, Tr.t("Não foi possível guardar."), android.widget.Toast.LENGTH_SHORT).show(); refreshLater(); }
        });
    }

    private void paintLater(boolean in) { spotMore.setLabel(in ? Tr.t("Na lista") : Tr.t("Mais Tarde")); spotMore.setIcon(in ? "check" : "plus"); }

    /** o botão diz «Na lista» quando o título em destaque já está na lista */
    private void refreshLater() {
        if (featured != null && spotMore != null) paintLater(Conta.inLibrary(this, PosterAdapter.keyOf(featured)));
    }

    private static boolean isInside(View v, View ancestor) {
        for (android.view.ViewParent p = v.getParent(); p != null; p = p.getParent()) if (p == ancestor) return true;
        return false;
    }

    /** dentro das fileiras (ou da grade) a página sobe até o destaque sair do ecrã (só uma translação, sem novo desenho nem carregamentos); ao voltar aos botões ou aos separadores, desce */
    private void spotMode(boolean inRows) {
        if (compact == inRows) return;
        compact = inRows;
        if (pageRoot == null) return;
        pageRoot.animate().cancel();
        spotCard.animate().cancel(); spotCard.animate().alpha(inRows ? 0f : 1f).setDuration(220).start();   // o prolongamento da imagem (por trás da 1.ª fila) sai com o destaque
        pageRoot.animate().translationY(inRows ? -spotCard.getHeight() : 0f).setDuration(220).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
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
        List<String> parts = new ArrayList<>();
        parts.add("series".equals(m.optString("type")) ? Tr.t("Série") : Tr.t("Filme"));
        if (!m.optString("releaseInfo").isEmpty()) parts.add(m.optString("releaseInfo"));
        String g = m.optString("genre", "");
        JSONArray ga = m.optJSONArray("genres");
        if (g.isEmpty() && ga != null && ga.length() > 0) g = ga.optString(0);
        if (g.isEmpty() && genreCache.get(id) != null) g = genreCache.get(id);
        if (!g.isEmpty()) parts.add(Similar.genrePt(g));   // na língua da app (os catálogos trazem-no em inglês)
        spotMeta.setText(TextUtils.join("  ·  ", parts));
    }

    /** o título a 96 px de desenho (80 na Disney+); se não couber numa linha, desce para 72 px. A sinopse tem 2 linhas; só na Disney+ (marcas por baixo) fica numa quando o título ocupa duas */
    private void setSpotTitle(String name) {
        float one = Ui.du(this, 1100 - 24);
        float sc = Ui.scale(this);
        spotTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, (brands != null ? 80 : 96) * sc);
        spotTitle.setText(name);
        if (spotTitle.getPaint().measureText(name) > one) spotTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 72 * sc);
        spotDesc.setMaxLines(brands != null && spotTitle.getPaint().measureText(name) > one ? 1 : 2);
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
                    String d = Conta.description(m.optString("type"), id), g = "";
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

    /** tamanho (px) em que a imagem do cartão é decodificada: o do cartão (no máximo 1920 de largura; 1600 nos aparelhos com pouca memória) */
    private int[] spotSize() {
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        int cw = dm.widthPixels, ch = cardH;
        int w = Math.min(cw, TvImages.lowRam(this) ? 1600 : 1920);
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
        final boolean marvel = artRgb != ambientColor;
        TvImages.banner(this, url, sz[0], sz[1], new TvScrims.Spot(artRgb, marvel ? artRgb : tema.veu, tema.motivo == TvPalco.MONTANHAS || tema.motivo == TvPalco.CUNHA || tema.motivo == TvPalco.COR)).dontAnimate()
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

    // ---------- grade (abas Filmes / Séries) ----------

    private void showGrid(Services.Section sec, ViewGroup parent) {
        final int gen = generation;
        RecyclerView grid = PosterAdapter.list(this);
        gridView = grid;
        outer = null;
        int pad = Math.round(Ui.safeX(this) / getResources().getDisplayMetrics().density) - 7;   // alinhada com o cartão (zona segura)
        grid.setPadding(Ui.dp(this, pad), Ui.dp(this, 6), Ui.dp(this, pad), Ui.dp(this, 30));
        PosterAdapter.Grid gm = new PosterAdapter.Grid(this, PosterAdapter.span(this, Ui.POSTER_W, pad));
        grid.setLayoutManager(gm);
        PosterAdapter.armExtra(grid, gm, Ui.dp(this, 175));
        PosterAdapter a = new PosterAdapter(Ui.POSTER_W, Ui.POSTER_H);
        a.accent = accent;
        a.cinema = true;   // desenho "Cinema": contorno claro e o selecionado sobe 6 dp (sem crescer)
        a.palco = tema;
        
        grid.setItemViewCacheSize(PosterAdapter.span(this, Ui.POSTER_W, pad) * 2);
        grid.getRecycledViewPool().setMaxRecycledViews(0, 40);
        grid.setAdapter(a);
        TvGenres.Bar bar = null;
        if (sec.byGenre) {
            // o título da grade e, ao lado, o botão do género (a lista filtra-se aqui, na memória; a grade troca de lista sem recarregar nada)
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            final TextView[] empty = new TextView[1];
            bar = new TvGenres.Bar(this, Tr.t(sec.title), accent, pad, (g, list) -> {
                if (gen != generation || !alive()) return;
                if (g < 0) genreSel.remove(sec.file); else genreSel.put(sec.file, g);
                a.set(null);   // sem comparar as duas listas: a troca é uma só, e não pesa com 2000 títulos
                a.set(list);
                grid.scrollToPosition(0);
                if (empty[0] != null) empty[0].setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
            });
            genreBar = bar;
            col.addView(bar.view, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            FrameLayout body = new FrameLayout(this);
            body.addView(grid);
            empty[0] = Ui.text(this, Tr.t("Nenhum título deste género."), 18, false, Ui.MUTED);
            empty[0].setGravity(Gravity.CENTER);
            empty[0].setVisibility(View.GONE);
            body.addView(empty[0], new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            col.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            parent.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else parent.addView(grid);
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
            if (spotPending == null) spotlight(list.get(0), true);
        });
    }

    // ---------- Disney, Pixar, Star Wars, NatGeo: botões Filmes | Séries e, por baixo, a grade de «Todos os filmes» ----------

    private final List<TextView> brandSeg = new ArrayList<>();
    private int brandSel;
    private FrameLayout brandBody;
    private Services.Section brandFilms, brandSeries;

    private View upTarget() { return !brandSeg.isEmpty() ? brandSeg.get(brandSel) : brands != null && tab < HEADER_TABS ? tabViews.get(lastBrand) : tabViews.get(tab); }

    private void showBrand(Services.Section films, Services.Section series) {
        brandFilms = films; brandSeries = series; brandSel = 0;
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackground(Ui.round(0x33FFFFFF, Ui.du(this, 24)));
        seg.setPadding(Ui.du(this, 6), Ui.du(this, 6), Ui.du(this, 6), Ui.du(this, 6));
        String[] names = {Tr.t("Filmes"), Tr.t("Séries")};
        for (int i = 0; i < 2; i++) {
            final int idx = i;
            TextView t = Ui.textPx(this, names[i], 28, true, 0xFFFFFFFF);
            t.setTypeface(Ui.interXBold(this));
            t.setGravity(Gravity.CENTER); t.setFocusable(true); t.setClickable(true);
            t.setPadding(Ui.du(this, 44), Ui.du(this, 12), Ui.du(this, 44), Ui.du(this, 12));
            t.setContentDescription(names[i]);
            t.setOnClickListener(v -> brandSwitch(idx));
            seg.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            brandSeg.add(t);
        }
        paintBrand();
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.setMargins(Ui.safeX(this), Ui.dp(this, 12), 0, Ui.dp(this, 4));
        col.addView(seg, sl);
        brandBody = new FrameLayout(this);
        col.addView(brandBody, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        content.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        showGrid(films, brandBody);
    }

    private void brandSwitch(int idx) {
        if (idx == brandSel || brandBody == null) return;
        brandSel = idx;
        paintBrand();
        generation++;
        cancelRetries();
        recycleLists();
        hideError(); removeLoading();
        brandBody.removeAllViews();
        gridView = null; genreBar = null;
        showGrid(idx == 0 ? brandFilms : brandSeries, brandBody);
    }

    private void paintBrand() {
        int r = Ui.du(this, 18), ring = Math.max(3, Ui.du(this, 4));
        for (int i = 0; i < brandSeg.size(); i++) {
            TextView t = brandSeg.get(i);
            boolean on = i == brandSel;
            android.graphics.drawable.GradientDrawable focused = Ui.round(0xFFFFFFFF, r); focused.setStroke(ring, color);
            android.graphics.drawable.StateListDrawable sd = new android.graphics.drawable.StateListDrawable();
            sd.addState(new int[]{android.R.attr.state_focused}, focused);
            sd.addState(new int[]{}, on ? Ui.round(0xFFFFFFFF, r) : Ui.round(0, r));
            t.setBackground(sd);
            t.setTextColor(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{0xFF14141C, on ? 0xFF14141C : 0xFFFFFFFF}));
        }
    }

    // ---------- Marvel: linha do tempo, abas Tudo | Filmes | Séries e grade ----------

    private void showMarvel(Services.Section tl, Services.Section gs) {
        final int gen = generation;
        int pad = Math.round(Ui.safeX(this) / getResources().getDisplayMetrics().density) - 7;
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        TextView title = Ui.text(this, Tr.t(tl.title), 20, true, 0xFFFFFFFF);
        title.setTypeface(Ui.inter(this, true));
        title.setPadding(Ui.safeX(this), Ui.dp(this, 12), Ui.safeX(this), Ui.dp(this, 2));
        col.addView(title);
        // 1) a linha do tempo: a 1.ª fila focável
        RecyclerView tlv = PosterAdapter.list(this);
        tlView = tlv;
        tlv.setPadding(Ui.safeX(this) - Ui.dp(this, 7), 0, Ui.safeX(this), 0);
        PosterAdapter.Linear llm = new PosterAdapter.Linear(this, RecyclerView.HORIZONTAL);
        llm.smooth = true;
        tlv.setLayoutManager(llm);
        tlv.setItemViewCacheSize(4);
        tlv.setClipChildren(false);
        tlv.addItemDecoration(new RecyclerView.ItemDecoration() {   // a linha fina por trás dos pontos
            final android.graphics.Paint pt = new android.graphics.Paint();
            @Override public void onDraw(@NonNull android.graphics.Canvas c, @NonNull RecyclerView parent, @NonNull RecyclerView.State st) {
                if (parent.getChildCount() == 0) return;
                pt.setColor(0xFF4A2229);
                float y = parent.getChildAt(0).getTop() + Ui.dp(parent.getContext(), 12), h = Ui.dp(parent.getContext(), 1);
                c.drawRect(0, y - h, parent.getWidth(), y + h, pt);
            }
        });
        PosterAdapter ta = new PosterAdapter(Ui.POSTER_W, Ui.POSTER_H);
        ta.accent = accent; ta.cinema = true; ta.timeline = true; ta.numbered = true;
        tlv.setAdapter(ta);
        col.addView(tlv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, listDp() + 50)));
        // 2) as abas Tudo | Filmes | Séries
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackground(Ui.round(0xFF24100F, Ui.du(this, 12)));
        seg.setPadding(Ui.du(this, 6), Ui.du(this, 6), Ui.du(this, 6), Ui.du(this, 6));
        String[] names = {Tr.t("Tudo"), Tr.t("Filmes"), Tr.t("Séries")};
        segSel = 0;
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView t = Ui.textPx(this, names[i], 28, true, 0xFFE6CFD1);
            t.setGravity(Gravity.CENTER); t.setFocusable(true); t.setClickable(true);
            t.setPadding(Ui.du(this, 44), Ui.du(this, 12), Ui.du(this, 44), Ui.du(this, 12));
            t.setContentDescription(names[i]);
            t.setOnClickListener(v -> { segSel = idx; paintSeg(); applyMarvelFilter(); });
            seg.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            segViews.add(t);
        }
        paintSeg();
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.setMargins(Ui.safeX(this), Ui.dp(this, 6), 0, Ui.dp(this, 4));
        col.addView(seg, sl);
        // 3) a grade
        RecyclerView grid = PosterAdapter.list(this);
        gridView = grid;
        grid.setPadding(Ui.dp(this, pad), Ui.dp(this, 6), Ui.dp(this, pad), Ui.dp(this, 30));
        PosterAdapter.Grid gm = new PosterAdapter.Grid(this, PosterAdapter.span(this, Ui.POSTER_W, pad));
        grid.setLayoutManager(gm);
        PosterAdapter.armExtra(grid, gm, Ui.dp(this, 175));
        PosterAdapter a = new PosterAdapter(Ui.POSTER_W, Ui.POSTER_H);
        a.accent = accent; a.cinema = true; a.palco = tema;
        grid.setItemViewCacheSize(PosterAdapter.span(this, Ui.POSTER_W, pad) * 2);
        grid.getRecycledViewPool().setMaxRecycledViews(0, 40);
        grid.setAdapter(a);
        marvelGrid = a; marvelAll = null;
        col.addView(grid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        // a linha do tempo é a parte de cima da página: com o foco na grade a coluna sobe (o título e a linha saem do ecrã) e a grade ganha essa altura; ao subir ao seletor volta
        title.measure(View.MeasureSpec.makeMeasureSpec(getResources().getDisplayMetrics().widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        marvelH = title.getMeasuredHeight() + Ui.dp(this, listDp() + 50);
        marvelCol = col; marvelCollapsed = false;
        content.setClipChildren(false);
        content.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, getResources().getDisplayMetrics().heightPixels + marvelH));
        showLoading();
        pending = 2;
        final Retry[] r1 = new Retry[1], r2 = new Retry[1];
        r1[0] = new Retry(() -> loadMarvel(tl, gen, r1[0], true, ta));
        r2[0] = new Retry(() -> loadMarvel(gs, gen, r2[0], false, null));
        retries.add(r1[0]); retries.add(r2[0]);
        loadMarvel(tl, gen, r1[0], true, ta);
        loadMarvel(gs, gen, r2[0], false, null);
    }

    private PosterAdapter marvelGrid;
    private LinearLayout marvelCol;
    private int marvelH;
    private boolean marvelCollapsed;

    private void marvelMode(View f) {
        if (marvelCol == null || gridView == null) return;
        boolean c = isInside(f, gridView);
        if (c == marvelCollapsed) return;
        marvelCollapsed = c;
        marvelCol.animate().cancel();
        marvelCol.animate().translationY(c ? -marvelH : 0f).setDuration(220).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }
    private List<JSONObject> marvelAll;

    private void loadMarvel(Services.Section sec, int gen, Retry rt, boolean timeline, PosterAdapter ta) {
        Net.async(() -> load(sec), (list, err) -> {
            if (gen != generation || !alive()) return;
            if (list == null) { rt.fail(); return; }
            rt.ok();
            if (timeline) ta.set(cap(list, 100));
            else { marvelAll = list; applyMarvelFilter(); if (spotPending == null && !list.isEmpty()) spotlight(list.get(0), true); }
            if (pending > 0) pending--;
            if (pending == 0) removeLoading();
        });
    }

    private void applyMarvelFilter() {
        if (marvelGrid == null || marvelAll == null) return;
        List<JSONObject> out = new ArrayList<>();
        for (JSONObject m : marvelAll) {
            String t = m.optString("type");
            if (segSel == 0 || (segSel == 1 && "movie".equals(t)) || (segSel == 2 && "series".equals(t))) out.add(m);
        }
        marvelGrid.set(null);   // a troca é uma só (como no filtro de género)
        marvelGrid.set(out);
        if (gridView != null) gridView.scrollToPosition(0);
    }

    /** abas Tudo | Filmes | Séries: a ativa a branco com texto escuro; o foco leva ainda um anel vermelho (visível ao longe) */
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
            t.setTextColor(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{0xFF13060A, on ? 0xFF13060A : 0xFFE6CFD1}));
            t.setSelected(on);
        }
    }

    // ---------- fileiras ----------

    static final class Row {
        String title;
        List<JSONObject> metas;
        boolean numbered, cont, loaded;
        boolean answered, failed;   // já respondeu (certo ou errado) uma vez / o último pedido falhou
        boolean filasAdded;         // (só a linha das filas) as fileiras do ficheiro já foram acrescentadas
        boolean prefetched; // os pôsteres desta fileira já foram pedidos ao Glide
        int focus = -1;   // último pôster selecionado nesta fileira
    }

    private void showRows(List<Services.Section> secs) {
        final int gen = generation;
        RecyclerView list = PosterAdapter.list(this);
        outer = list;
        gridView = null;
        list.setPadding(0, 0, 0, Ui.dp(this, 40));
        PosterAdapter.Linear lm = new PosterAdapter.Linear(this, RecyclerView.VERTICAL);
        lm.suppress = true; // a rolagem vertical é feita por moveRow, deslizando
        list.setLayoutManager(lm);
        list.setItemViewCacheSize(4);
        if (!TvImages.lowRam(this)) PosterAdapter.armExtra(list, lm, Ui.dp(this, 120));   // a fileira a seguir já montada quando a seta chega
        rows = new RowsAdapter();
        list.setAdapter(rows);
        content.addView(list);
        showLoading();
        rows.onFirstRow = this::removeLoading;
        pending = 0;
        for (Services.Section sec : secs) if (!sec.cont) pending++;   // o Continuar a ver não conta: não há "Tentar de novo" para ele (tem as suas tentativas)

        for (Services.Section sec : secs) {
            Row r = new Row();
            r.title = Tr.t(sec.title);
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
        Net.<Object>async(() -> { if (sec.filas) return Services.filas(sec.home); return load(sec); }, (res, err) -> {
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
            if (sec.filas) {
                r.loaded = true;
                JSONArray fs = ((JSONObject) res).optJSONArray("filas");
                if (fs != null && !r.filasAdded) {   // (duas respostas seguidas, por exemplo uma nova tentativa e a rede a voltar: as filas entram uma só vez)
                    r.filasAdded = true;
                    int at = rows.slots.indexOf(r) + 1;
                    for (int i = 0; i < fs.length(); i++) {
                        JSONObject g = fs.optJSONObject(i);
                        if (g == null) continue;
                        Row gr = new Row();
                        gr.title = g.has("a") ? Tr.f("Estreias de %d", g.optInt("a")) : Tr.t(g.optString("title"));
                        gr.numbered = g.optString("id").startsWith("top10");
                        gr.metas = cap(Conta.metas(g.optJSONArray("metas")), gr.numbered ? 10 : Services.FILA_MAX);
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

    private void openTitle(JSONObject m) {
        try {
            JSONObject meta = new JSONObject().put("id", m.optString("id")).put("type", m.optString("type"))
                    .put("name", m.optString("name")).put("poster", m.optString("poster", "")).put("background", m.optString("background", ""));
            Intent i = new Intent(this, TvDetailActivity.class);
            i.putExtra("meta", meta.toString());
            i.putExtra("service", service.id);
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
        if (holdSkeleton) return;
        removeLoading();
        if (errorBox != null && errorRetryable == retryable) return;
        hideError();
        errorRetryable = retryable;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TextView t = Ui.text(this, retryable ? Tr.t("Não foi possível carregar. Verifica a ligação à internet.") : Tr.t("Nada por aqui."), 18, false, Ui.MUTED);
        t.setGravity(Gravity.CENTER);
        box.addView(t);
        if (retryable) {
            TextView b = Ui.button(this, Tr.t("Tentar de novo"), 0xFFFFFFFF, 0xFF000000);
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

    private View loadingView;
    private boolean holdSkeleton;

    /** enquanto as fileiras chegam: três fileiras de cartões-esqueleto (mesmo tamanho e posição dos reais, brilho suave) em vez de «A carregar…» */
    private void showLoading() {
        removeLoading();
        loadingView = Skeleton.rows(this, 3, Ui.POSTER_W, Ui.POSTER_H, 10);
        content.addView(loadingView);
    }

    private void removeLoading() {
        if (holdSkeleton) return;
        if (loadingView != null) content.removeView(loadingView);
        loadingView = null;
    }

    private static List<JSONObject> cap(List<JSONObject> l, int n) {
        return l.size() > n ? new ArrayList<>(l.subList(0, n)) : l;
    }

    /** Marvel: a linha do tempo vem de data/marvel-anos.json (ordem e ano da história, do livro oficial): para cada entrada procura-se o título em todo o catálogo da Marvel, pelo código IMDb e, se faltar, pelo título original (_orig); só entram os que existem, pela ordem do ficheiro; o ano de lançamento vai em «_anoH» */
    private static String ynorm(String t) { return t == null ? "" : t.toLowerCase(java.util.Locale.ROOT).replace("marvel's", "").replace("&", "and").replaceAll("[^a-z0-9]+", ""); }
    private static List<JSONObject> marvelTimeline() throws Exception {
        JSONArray an = Conta.data("marvel-anos").optJSONArray("anos");
        List<JSONObject> all = new ArrayList<>();
        try { all.addAll(Conta.metas(Conta.data("disney-marvel-cronologia").optJSONArray("metas"))); } catch (Exception ignored) {}   // tem o título original (_orig) e a descrição
        all.addAll(Conta.metas(Conta.data("disney-marvel").optJSONArray("metas")));
        Map<String, JSONObject> byId = new HashMap<>(), byName = new HashMap<>();
        for (JSONObject m : all) {
            if (!byId.containsKey(m.optString("id"))) byId.put(m.optString("id"), m);
            String k = ynorm(m.optString("_orig", ""));
            if (!k.isEmpty() && !byName.containsKey(k)) byName.put(k, m);
        }
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; an != null && i < an.length(); i++) {
            JSONArray p = an.optJSONArray(i);
            if (p == null) continue;
            JSONObject m = p.isNull(2) ? null : byId.get(p.optString(2));
            if (m == null) m = byName.get(ynorm(p.optString(0)));
            if (m == null) continue;
            JSONObject c = new JSONObject(m.toString());   // cópia: o conteúdo de Conta.data é partilhado
            String yr = c.optString("_year", c.optString("releaseInfo", ""));   // o ano mostrado é o de lançamento; o do ficheiro só ordena
            if (yr.length() >= 4) c.put("_anoH", yr.substring(0, 4));
            out.add(c);
        }
        return out;
    }

    private static List<JSONObject> load(Services.Section sec) throws Exception {
        if (sec.timeline) return marvelTimeline();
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
            sub = Tr.f("Parou em %d min de %d min", off, dur);
        }
        new TvSheet(this, item, sub)
                .action("✕   " + Tr.t("Remover do Continuar a ver"), () -> {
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
                .action(Tr.t("Abrir a página (escolher outra fonte)"), () -> PosterAdapter.open(this, item))
                .action(Tr.t("Cancelar"), null)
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
                    for (int k = 0; featured.optInt("fr") == 1 && k < Math.min(5, pick.metas.size()); k++) if (pick.metas.get(k).optInt("fr") != 1) featured = pick.metas.get(k);   // fr: nenhuma foto deste título está nítida (tools/fotos-destaque.py)
                    spotlight(featured, true);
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
            Row row;
            RH(LinearLayout v, TextView t, RecyclerView l, PosterAdapter a) { super(v); title = t; list = l; adapter = a; }
        }

        @NonNull @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context c = parent.getContext();
            LinearLayout v = new LinearLayout(c);
            v.setOrientation(LinearLayout.VERTICAL);
            v.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView t = Ui.textPx(c, "", 32, true, 0xFFFFFFFF);
            t.setPadding(Ui.safeX(c), Ui.du(c, 24), Ui.safeX(c), Ui.du(c, 4));
            v.addView(t);
            RecyclerView l = PosterAdapter.list(c);
            l.setPadding(Ui.safeX(c) - Ui.dp(c, 5), 0, Ui.safeX(c), 0);
            PosterAdapter.Linear llm = new PosterAdapter.Linear(c, RecyclerView.HORIZONTAL);
            llm.smooth = true; // o pôster selecionado desliza em vez de saltar
            PosterAdapter.armExtra(l, llm, Ui.dp(c, 220)); // dois cartões a mais já montados para lá das pontas (só depois da primeira imagem, para não atrasar a abertura)
            l.setLayoutManager(llm);
            l.setItemViewCacheSize(4);
            l.setRecycledViewPool(pool);
            PosterAdapter a = new PosterAdapter(rowW(), rowH());
            a.accent = accent;
            a.cinema = true; a.palco = tema;   // Top 10: o número numa etiqueta pequena na cor do serviço
            l.setClipChildren(false); v.setClipChildren(false);
            l.addItemDecoration(new Pontas(artRgb));   // as fileiras vivem no fundo liso do serviço
            l.setAdapter(a);
            v.addView(l, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, rowH() + 14)));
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
            for (int i = 0; i < next.metas.size() && i < 8; i++) Ui.preloadPoster(c, next.metas.get(i), rowW(), rowH());
        }

        /** o foco entrou num título da fileira: a área de cima passa a mostrar esse título */
        void rowFocus(RH h, JSONObject item, int pos, boolean has) {
            if (!has) return;
            int at = h.getBindingAdapterPosition();
            Row r = at >= 0 && at < shown.size() ? shown.get(at) : null;
            if (r != null && r == alvo && pos == r.focus) alvo = null;   // chegou
            if (alvo != null) return;   // de passagem: não conta como o sítio onde se estava
            if (r != null && PosterAdapter.destino(h.list, pos) == pos) r.focus = pos;   // se a fileira se refizer (Continuar a ver atualizado), fica onde se está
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
            if (h.row != r) { PosterAdapter.desiste(h.list); h.row = r; }   // a vista serviu outra fileira
            if (!h.list.hasFocus()) h.list.scrollToPosition(Math.max(0, Math.min(r.focus, r.metas.size() - 1)));
        }

        @Override public int getItemCount() { return shown.size(); }
    }

    // ---------- textos de estado ----------

    private TextView loading() { return message(Tr.t("A carregar…")); }

    private TextView message(String s) {
        TextView t = Ui.text(this, s, 18, false, Ui.MUTED);
        t.setGravity(Gravity.CENTER);
        t.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return t;
    }
}
