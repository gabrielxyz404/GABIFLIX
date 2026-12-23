package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Início da TV, a mesma de telemóvel e Mac adaptada à TV. Só três coisas, por esta ordem: a recomendação (um destaque grande com o texto direto sobre a imagem, Ver e Mais
 * tarde; até 5, um por cada um dos primeiros serviços), «Os teus serviços» (cartões com o logo sobre a cor do serviço) e «Continuar a ver».
 * No topo só o logo; Mais Tarde, Pesquisar, Atualizar e Perfil continuam em botões pequenos à direita.
 * Leve para o Fire TV: nada de desfoque, nada de entradas animadas (só o foco, 110 ms), uma só imagem grande em memória (a do destaque, sem a guardar no Glide)
 * e o destaque só roda sozinho enquanto o foco está nele (com o foco nas filas de baixo não há troca de imagem a custar quadros).
 */
public class TvHomeActivity extends TvBase {

    private static final int BG = 0xFF07070A;
    private int fundo = BG;   // o BG, ou preto com «Fundo preto puro» (lido ao abrir)
    private static final int RED = 0xFFF2434D;   // «Play» do logo e o toque de vermelho do fundo
    private static final int N = Services.ALL.size();
    private static final int RECS = 5;           // destaques: os cinco primeiros serviços

    private Abertura abertura;   // só no arranque a frio
    RecyclerView list;   // pacote: TvTestHooks (a fila de serviços)
    private ImageView heroA, heroB, heroFront;   // duas imagens que se alternam: a nova aparece por cima da antiga, de uma vez, quando está pronta (sem piscar, sem animar)
    private TextView heroTag, heroTitle, heroMeta;
    private boolean heroCompact;   // painel compactado (com o Continuar a ver o destaque encolhe): o título fica menor também nos destaques seguintes
    private Ui.IconBtn heroPlay, heroLater;
    private int heroPanelW;
    private FrameLayout.LayoutParams heroArtLp;   // a caixa da imagem do destaque: altura do destaque + a cauda que desvanece por trás dos serviços
    private final View[] dotViews = new View[RECS];
    private final java.util.List<View> topBtns = new java.util.ArrayList<>();
    private View topLast;                 // o botão do topo onde o foco esteve por último
    private int lastFocused = 0;          // serviço selecionado por último (o foco volta a ele depois do destaque)
    private int recPos = -1;              // o destaque que está no painel
    private boolean recReal;              // o painel mostra um título de verdade (e não o aviso de "a carregar")
    private String heroImageUrl = "";
    private int heroSeq;                  // número do último pedido de destaque (os antigos desistem)
    private LinearLayout contBox;         // "Continuar a ver" (só com histórico)
    private RecyclerView contList;
    private PosterAdapter contAdapter;
    private static final long ROTATE_MS = 8000;
    private final Runnable rotate = new Runnable() {
        @Override public void run() {
            if (!alive()) return;
            if (onHero()) stepRec(1, false);   // só com o foco no destaque: com o foco em baixo não há troca de imagem durante a navegação
            list.postDelayed(this, ROTATE_MS);
        }
    };
    private final Runnable warmNext = () -> {   // a imagem do destaque seguinte vai para o disco enquanto o foco descansa no destaque (nada novo no arranque)
        if (!alive() || !onHero()) return;
        int n = nextRec(recPos, 1);
        Feature f = n >= 0 ? this.features.get(Services.ALL.get(n).id) : null;
        if (f != null && !f.image.equals(heroImageUrl)) {
            try { com.bumptech.glide.Glide.with(TvImages.safe(getApplicationContext())).downloadOnly().load(f.image).submit(); } catch (Throwable ignored) {}
        }
    };

    private boolean onHero() {
        View f = getCurrentFocus();
        return f != null && (f == heroPlay || f == heroLater);
    }

    /** o título em destaque de um serviço */
    private static final class Feature { String title = "", image = "", info = "", type = "movie", service = ""; JSONObject meta; }
    private final ConcurrentHashMap<String, Feature> features = new ConcurrentHashMap<>();
    private final java.util.Set<String> loading = java.util.Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    /** uma nova tentativa por serviço quando o destaque não chegou (2, 5 e 15 s, e quando a rede volta) */
    private final java.util.Map<String, Retry> heroRetry = new java.util.HashMap<>();
    /** a fila "Continuar a ver": o mesmo, quando o pedido da biblioteca falhou (a fila que está no ecrã fica como está) */
    private final Retry contRetry = new Retry(this::loadContinue);
    private static final String HERO_PREFS = "gf-home";

    private Retry retryFor(String serviceId) {
        Retry r = heroRetry.get(serviceId);
        if (r == null) {
            final Services.Service s = Services.find(serviceId);
            r = new Retry(() -> prefetchOne(s));
            heroRetry.put(serviceId, r);
        }
        return r;
    }

    /** o último destaque de cada um dos primeiros serviços, guardado: o Início pinta já na abertura e atualiza quando o de agora chega */
    private void loadSavedFeatures() {
        try {
            android.content.SharedPreferences p = getApplicationContext().getSharedPreferences(HERO_PREFS, MODE_PRIVATE);
            for (int i = 0; i < RECS; i++) {
                Services.Service s = Services.ALL.get(i);
                String j = p.getString("rec-" + s.id, null);
                if (j == null) continue;
                Feature f = fromMeta(s, new JSONObject(j));
                if (f != null) features.put(s.id, f);
            }
        } catch (Exception ignored) {}
    }

    private void saveFeature(String serviceId, Feature f) {
        if (f == null || f.meta == null) return;
        try {
            getApplicationContext().getSharedPreferences(HERO_PREFS, MODE_PRIVATE).edit().putString("rec-" + serviceId, f.meta.toString()).apply();
        } catch (Exception ignored) {}
    }

    /** o título em destaque a partir da ficha do catálogo (só os campos de que o Início precisa); sem nome ou sem imagem larga: nada */
    private static Feature fromMeta(Services.Service s, JSONObject m) {
        if (m == null || m.optString("name").isEmpty()) return null;
        String id = m.optString("id");
        String bg = m.optString("background", "");
        if (bg.isEmpty() && id.startsWith("tt")) bg = "https://images.metahub.space/background/medium/" + id + "/img";
        if (bg.isEmpty()) return null;
        Feature f = new Feature();
        f.title = m.optString("name");
        f.image = bg;
        f.info = m.optString("releaseInfo", "");
        f.type = "series".equals(m.optString("type")) ? "series" : "movie";
        f.service = s.id;
        try {
            f.meta = new JSONObject().put("id", id).put("type", f.type).put("name", f.title).put("poster", m.optString("poster", "")).put("background", bg)
                    .put("releaseInfo", f.info);
        } catch (Exception e) { return null; }
        return f;
    }

    /** "EM ALTA NA NETFLIX", "EM ALTA NO DISNEY+"... */
    private static final java.util.Map<String, String> ART = new java.util.HashMap<>();
    static {
        String[][] a = {{"netflix", "NA"}, {"disney", "NO"}, {"prime", "NO"}, {"hbo", "NA"}, {"appletv", "NA"}, {"paramount", "NO"}, {"globoplay", "NO"}, {"clarovideo", "NA"}, {"cinemateca", "NO"}};
        for (String[] x : a) ART.put(x[0], x[1]);
    }

    /** cores de cada serviço: {texto, fundo do cartão} (as mesmas do desenho aprovado) */
    static int[] look(String id) {
        switch (id) {
            case "netflix": return new int[]{0xFFFF4D55, 0xFF2A0D10};
            case "disney": return new int[]{0xFF7DB4FF, 0xFF0D1A33};
            case "prime": return new int[]{0xFF4FD1E8, 0xFF0A2329};
            case "hbo": return new int[]{0xFFB98CFF, 0xFF1E1233};
            case "appletv": return new int[]{0xFFF4F4F6, 0xFF202027};
            case "paramount": return new int[]{0xFF6FA0FF, 0xFF0E1A38};
            case "globoplay": return new int[]{0xFFE3D25A, 0xFF26240C};
            case "clarovideo": return new int[]{0xFFFF6B5E, 0xFF2C110E};
            default: return new int[]{0xFFE7C07A, 0xFF2A2213};
        }
    }

    /**
     * O esmaecimento do destaque desenhado DENTRO do bitmap (uma vez por imagem, ao carregar): véu escuro suave à esquerda e em baixo (o texto lê-se sobre qualquer
     * imagem, sem caixa) e uma faixa clara de sombra em cima (logo e botões). Em vez de três vistas translúcidas por cima da imagem a cada quadro, a imagem é uma só textura opaca.
     */
    private static final class HeroScrim extends com.bumptech.glide.load.resource.bitmap.BitmapTransformation {
        private static final String ID = "io.github.gabrielxyz404.gabiflix.tv.HeroScrim.v5";
        private final int rgb;   // a cor do fundo (muda com «Fundo preto puro»): entra na chave da cache
        HeroScrim(int rgb) { this.rgb = rgb; }
        @Override protected android.graphics.Bitmap transform(@NonNull com.bumptech.glide.load.engine.bitmap_recycle.BitmapPool pool, @NonNull android.graphics.Bitmap src, int ow, int oh) {
            android.graphics.Bitmap out = pool.get(src.getWidth(), src.getHeight(), android.graphics.Bitmap.Config.RGB_565);   // metade da memória (e da textura) de um ARGB_8888; o degradê leva dither
            out.setHasAlpha(false);
            android.graphics.Canvas c = new android.graphics.Canvas(out);
            c.drawBitmap(src, 0, 0, null);
            float w = out.getWidth(), h = out.getHeight();
            android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.DITHER_FLAG);
            final int k = rgb;   // a cor do fundo, sem opacidade
            // esquerda: sombra suave só no canto do texto (~65 % no máximo) e a desaparecer até ~58 % da largura; a imagem vê-se inteira, também atrás do título
            p.setShader(new android.graphics.LinearGradient(0, 0, w * 0.58f, 0, new int[]{0xA6 << 24 | k, 0x80 << 24 | k, 0x45 << 24 | k, 0x16 << 24 | k, k},
                    new float[]{0f, 0.28f, 0.58f, 0.85f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w * 0.58f, h, p);
            // baixo: a imagem desce por trás de «Os teus serviços» (FADE) e escurece devagar até à cor do fundo, sem aresta nem faixa entre os dois
            p.setShader(new android.graphics.LinearGradient(0, h * 0.40f, 0, h, new int[]{k, 0x30 << 24 | k, 0x70 << 24 | k, 0xB8 << 24 | k, 0xE8 << 24 | k, 0xFF << 24 | k},
                    new float[]{0f, 0.25f, 0.5f, 0.72f, 0.88f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, h * 0.40f, w, h, p);
            // cima: só uma faixa fina, para o logo e os botões do topo
            p.setShader(new android.graphics.LinearGradient(0, 0, 0, h * 0.34f, 0x8C << 24 | k, k, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h * 0.34f, p);
            return out;
        }
        @Override public boolean equals(Object o) { return o instanceof HeroScrim && ((HeroScrim) o).rgb == rgb; }
        @Override public int hashCode() { return ID.hashCode() + rgb; }
        @Override public void updateDiskCacheKey(@NonNull java.security.MessageDigest md) { md.update((ID + (rgb == 0x07070A ? "" : "." + rgb)).getBytes(java.nio.charset.Charset.forName("UTF-8"))); }
    }

    @Override
    protected void onCreate(Bundle b) {
        Ui.warmFonts(this);   // as fontes (Inter da página de serviço e do logo) lêem-se já, em segundo plano, enquanto a base arranca: a primeira imagem do Início não espera por elas
        super.onCreate(b);
        if (io.github.gabrielxyz404.gabiflix.MainActivity.duplicateLauncher(this)) { finish(); return; }   // ícone tocado com o app (e o filme) já abertos: não cobre a tarefa
        abertura = Abertura.preparar(this, b);   // arranque a frio: lê as imagens da abertura em paralelo com a construção da Início (montar() no fim do onCreate)
        TvTestHooks.init(this);   // só em builds de teste (GF_BENCH): site, API e biblioteca de mentira
        fundo = Ui.bg(this, BG);
        new Thread(io.github.gabrielxyz404.gabiflix.Site::resolve).start(); // descobre já qual endereço do site responde
        getWindow().setBackgroundDrawable(null);   // sem fundo da janela: o destaque (imagem opaca) e a parte de baixo (fundo opaco) cobrem tudo, e não se pinta o ecrã inteiro duas vezes
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setClipChildren(false);

        // ---------- 1) a recomendação: imagem grande até ao topo, o texto direto sobre ela (véu dentro do bitmap) e, por cima, o logo e os botões do topo ----------
        FrameLayout hero = new FrameLayout(this);
        FrameLayout artBox = new FrameLayout(this);   // as duas imagens ficam juntas aqui: o Z delas só ordena dentro desta caixa (o painel e o topo ficam sempre por cima)
        heroA = new ImageView(this);
        heroB = new ImageView(this);
        for (ImageView iv : new ImageView[]{heroA, heroB}) {
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            artBox.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        artBox.setBackgroundColor(fundo);   // só até chegar a primeira imagem (depois sai: a imagem é opaca e cobre tudo)
        // a imagem fica FORA do destaque, por trás da página inteira: tem a altura do destaque + FADE, e desce por trás de «Os teus serviços» a desvanecer (o véu de baixo leva-a ao fundo)
        final int fade = Ui.du(this, 170);
        final FrameLayout.LayoutParams artLp = heroArtLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(getResources().getDisplayMetrics().heightPixels * 0.6f) + fade, Gravity.TOP);
        heroB.setVisibility(View.INVISIBLE);
        heroFront = heroA;
        // sem vistas de véu por cima da imagem: o esmaecimento (esquerda, baixo, cima) vem desenhado dentro do próprio bitmap do destaque (HeroScrim), uma vez por imagem

        final int sx = Ui.safeX(this), sy = Ui.safeY(this);
        // topo: só o logo à esquerda; à direita os botões redondos (a mesma função de sempre), tudo dentro da zona segura
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(sx, sy, sx, Ui.du(this, 6));
        top.setClipChildren(false);
        top.setClipToPadding(false);
        TextView logo = Ui.textPx(this, "FramePlay", 56, true, 0xFFFFFFFF);
        logo.setTypeface(Ui.interXBold(this));
        logo.setLetterSpacing(-0.02f);
        logo.setShadowLayer(12f, 0f, 2f, 0x99000000);   // sombra suave: o logo lê-se também sobre imagens claras
        SpannableString ls = new SpannableString("FramePlay");
        ls.setSpan(new ForegroundColorSpan(RED), 5, 9, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);   // «Frame» a branco, «Play» a vermelho
        logo.setText(ls);
        top.addView(logo, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TvTopBar.Acoes acts = new TvTopBar.Acoes() {
            @Override public void surprise() { startActivity(new Intent(TvHomeActivity.this, TvSurpresaActivity.class)); }
            @Override public void later() { startActivity(new Intent(TvHomeActivity.this, TvSearchActivity.class).putExtra("library", true)); }
            @Override public void search() { startActivity(new Intent(TvHomeActivity.this, TvSearchActivity.class)); }
            @Override public void update() { Updater.run(TvHomeActivity.this); prefetchSoon(); }
            @Override public void account() { onAccount(); }
        };
        String[][] defs = {{"shuffle", Tr.t("Surpresa")}, {"later", Tr.t("Mais Tarde")}, {"search", Tr.t("Pesquisar")}, {"refresh", Tr.t("Atualizar")}, {"account", Tr.t("Perfil")}};
        Runnable[] runs = {acts::surprise, acts::later, acts::search, acts::update, acts::account};
        for (int i = 0; i < defs.length; i++) {
            View v = TvTopBar.pill(this, defs[i][0], defs[i][1]);
            final Runnable r = runs[i];
            v.setOnClickListener(x -> r.run());
            top.addView(v);
            topBtns.add(v);
        }
        View first = topBtns.get(0);
        first.setId(View.generateViewId());
        first.setNextFocusLeftId(first.getId()); // à esquerda do primeiro botão não salta para o painel
        View last = topBtns.get(topBtns.size() - 1);
        last.setId(View.generateViewId());
        last.setNextFocusRightId(last.getId());
        topLast = first;
        for (View v : topBtns) {
            v.setOnFocusChangeListener(chain(v.getOnFocusChangeListener(), (x, has) -> { if (has) topLast = x; }));
            v.setOnKeyListener((x, code, ev) -> {   // para baixo, o foco vai ao «Ver» do destaque
                if (code == KeyEvent.KEYCODE_DPAD_DOWN && ev.getAction() == KeyEvent.ACTION_DOWN) { heroPlay.requestFocus(); return true; }
                if (code == KeyEvent.KEYCODE_DPAD_UP && ev.getAction() == KeyEvent.ACTION_DOWN) return true;
                return false;
            });
        }
        hero.addView(top, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        // o texto direto sobre a imagem (sem caixa nem vidro): a linha do serviço, o título, o ano e o tipo, e os dois botões
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setClipChildren(false);   // o botão selecionado cresce sem ser cortado
        panel.setClipToPadding(false);
        int pp = Ui.du(this, 12);
        panel.setPadding(pp, pp, pp, pp);   // a folga deixa o botão selecionado crescer sem ser cortado pela vista
        heroTag = Ui.textPx(this, "", 30, false, 0xE6FFFFFF);   // «● Em alta na HBO Max»: frase, com um ponto na cor do serviço
        heroTag.setSingleLine(true);
        heroTag.setShadowLayer(8f, 0f, 2f, 0x99000000);
        panel.addView(heroTag, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        heroTitle = Ui.textPx(this, "", 96, true, 0xFFFFFFFF);
        heroTitle.setMaxLines(2);
        heroTitle.setLineSpacing(0, 0.98f);
        heroTitle.setEllipsize(TextUtils.TruncateAt.END);
        heroTitle.setShadowLayer(14f, 0f, 3f, 0x99000000);   // sombra suave do texto: lê-se também sobre imagens claras (estática, não custa por quadro)
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.topMargin = Ui.du(this, 8);
        panel.addView(heroTitle, tl);
        heroMeta = Ui.textPx(this, "", 32, false, 0xE6FFFFFF);
        heroMeta.setSingleLine(true);
        heroMeta.setShadowLayer(8f, 0f, 2f, 0x99000000);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ml.topMargin = Ui.du(this, 8);
        panel.addView(heroMeta, ml);
        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setClipChildren(false);
        heroPlay = new Ui.IconBtn(this, "play", Tr.t("Ver"), true);
        heroLater = new Ui.IconBtn(this, "plus", Tr.t("Mais Tarde"), false);
        btns.addView(heroPlay);
        btns.addView(Ui.space(this, 8, 1));
        btns.addView(heroLater);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bl.topMargin = Ui.du(this, 20);
        panel.addView(btns, bl);
        heroPlay.setOnClickListener(v -> openRec());
        heroLater.setOnClickListener(v -> toggleLater());
        heroPlay.setOnKeyListener((v, code, ev) -> heroKey(code, ev, true));
        heroLater.setOnKeyListener((v, code, ev) -> heroKey(code, ev, false));
        heroPanelW = Math.round(getResources().getDisplayMetrics().widthPixels * 0.58f);
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(heroPanelW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
        pl.leftMargin = sx - pp; pl.bottomMargin = Ui.du(this, 24) - pp;
        hero.addView(panel, pl);
        // pontos: qual dos 5 destaques está no ecrã (só cor, 14 px, sem cápsula)
        LinearLayout dots = new LinearLayout(this);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < RECS; i++) {
            View d = new View(this);
            d.setBackground(Ui.round(0x80FFFFFF, Ui.du(this, 7)));
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(Ui.du(this, 14), Ui.du(this, 14));
            dl.leftMargin = Ui.du(this, 10);
            dots.addView(d, dl);
            dotViews[i] = d;
        }
        FrameLayout.LayoutParams dsl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        dsl.rightMargin = sx; dsl.bottomMargin = Ui.du(this, 34);
        hero.addView(dots, dsl);
        // sem cantos arredondados em baixo: o destaque vai de lado a lado e do topo, e desvanece para o fundo das filas
        // o destaque ocupa o espaço que sobra e a página fica estática (tudo cabe no ecrã); o painel nunca sobe por cima do logo (ver o ajuste abaixo)
        root.addView(hero, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout lower = new LinearLayout(this);   // serviços e Continuar a ver
        lower.setOrientation(LinearLayout.VERTICAL);
        lower.setClipChildren(false);
        // sem fundo próprio: em cima, a cauda da imagem do destaque desvanece por trás do título e dos cartões; abaixo dela fica o fundo liso do palco
        lower.setPadding(0, 0, 0, Math.max(0, sy - Ui.du(this, 12)));   // zona segura: a última fila termina a pelo menos 5 % da borda de baixo
        // ---------- 2) Os teus serviços ----------
        LinearLayout shelf = new LinearLayout(this);
        shelf.setOrientation(LinearLayout.VERTICAL);
        shelf.setClipChildren(false);
        shelf.setPadding(0, Ui.du(this, 28), 0, 0);
        TextView head = Ui.textPx(this, Tr.t("Os teus serviços"), 40, true, 0xFFE9E9EE);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hl.setMargins(sx, 0, 0, Ui.du(this, 4));
        shelf.addView(head, hl);
        list = PosterAdapter.list(this);
        list.setClipChildren(false);
        list.setPadding(sx - Ui.du(this, 12), 0, sx, 0);
        PosterAdapter.Linear hlm = new PosterAdapter.Linear(this, RecyclerView.HORIZONTAL);
        hlm.smooth = false;
        list.setLayoutManager(hlm);
        list.setHasFixedSize(true);
        list.setItemViewCacheSize(N + 2);
        list.setAdapter(new Cards());
        shelf.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        lower.addView(shelf, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---------- 3) Continuar a ver (só aparece com histórico) ----------
        contBox = new LinearLayout(this);
        contBox.setOrientation(LinearLayout.VERTICAL);
        contBox.setClipChildren(false);
        contBox.setPadding(0, Ui.du(this, 24), 0, 0);
        contBox.setVisibility(View.GONE);
        TextView ch = Ui.textPx(this, Tr.t("Continuar a ver"), 40, true, 0xFFE9E9EE);
        LinearLayout.LayoutParams chl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chl.setMargins(sx, 0, 0, Ui.du(this, 2));
        contBox.addView(ch, chl);
        contList = PosterAdapter.list(this);
        contList.setClipChildren(false);
        contList.setPadding(sx - Ui.du(this, 14), 0, sx, 0);
        PosterAdapter.Linear clm = new PosterAdapter.Linear(this, RecyclerView.HORIZONTAL);
        PosterAdapter.armExtra(contList, clm, Ui.dp(this, 320));
        contList.setLayoutManager(clm);
        contList.setItemViewCacheSize(4);
        contAdapter = new PosterAdapter(Ui.duDp(this, 300), Ui.duDp(this, 168)); // largo (16:9): a imagem de fundo do título; o texto fica numa base lisa por baixo
        contAdapter.progress = true;
        contAdapter.textBase = true;
        contAdapter.opener = this::openContinue;
        contAdapter.longPress = (item, pos) -> removeDialog(item);
        contList.setAdapter(contAdapter);
        contBox.addView(contList, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        lower.addView(contBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(lower, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // o destaque é a primeira secção da página: com o foco nos serviços ou no Continuar a ver, a página sobe e ele sai do ecrã; com o foco nos botões (ou no topo) volta.
        // Só uma translação da coluna (sem novo desenho nem carregamentos); o fundo liso cobre o que fica a descoberto em baixo.
        FrameLayout stage = new FrameLayout(this);
        stage.setBackgroundColor(fundo);
        final FrameLayout page = new FrameLayout(this);   // a imagem (atrás) e a coluna (à frente) sobem juntas
        page.setClipChildren(false);
        page.addView(artBox, artLp);
        page.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        stage.addView(page, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final boolean[] up = new boolean[1];
        // página estática: sem translação ao mover o foco; se o painel chegar ao logo, compacta-se (título numa linha mais pequeno, sem a linha do ano)
        final int[] step = new int[1];
        final View.OnLayoutChangeListener gap = (v, l1, t1, r1, b1, ol, ot, or2, ob) -> {
            // folga de 24 px (de desenho) entre o logo e o painel: 1) título numa linha, mais pequeno e sem a linha do ano; 2) menos ar acima das filas
            if (step[0] >= 2 || b1 <= t1 || panel.getHeight() == 0 || panel.getTop() + Ui.du(this, 12) >= top.getBottom() + Ui.du(this, 24)) return;
            if (step[0]++ == 0) {
                heroCompact = true;
                heroTitle.setMaxLines(1);
                heroTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, heroTitle.getTextSize() * 0.7f);
                heroMeta.setVisibility(View.GONE);
            } else {
                shelf.setPadding(0, Ui.du(this, 12), 0, 0);
                contBox.setPadding(0, Ui.du(this, 12), 0, 0);
            }
            hero.post(hero::requestLayout);
        };
        hero.addOnLayoutChangeListener(gap);
        panel.addOnLayoutChangeListener(gap);
        hero.addOnLayoutChangeListener((v, l1, t1, r1, b1, ol, ot, or2, ob) -> {
            if (up[0] && b1 - t1 != ob - ot) page.setTranslationY(-(b1 - t1));
            int want = (b1 - t1) + fade;   // a imagem acompanha a altura do destaque, mais a cauda que desvanece
            if (b1 > t1 && artLp.height != want) {
                artLp.height = want;
                artBox.post(() -> {
                    artBox.requestLayout();
                    if (recPos >= 0 && alive()) { heroImageUrl = ""; showRec(recPos, true); }   // a imagem refaz-se no tamanho certo (do disco), para o véu de baixo acabar mesmo no fim da caixa
                });
            }
        });
        setContentView(stage);
        loadSavedFeatures();
        int first0 = nextRec(-1, 1);
        showRec(first0 >= 0 ? first0 : 0, true);
        focusHero(0);
        prefetch();
        builtLang = Tr.lang();
        if (abertura != null) abertura.montar();   // por cima da Início, que continua a carregar por baixo
        // Um fecho com erro NÃO mostra nada aos pais (era uma janela com o rasto técnico): o CrashReporter já guardou o erro (java-*.txt) e envia-o sozinho
        // no arranque seguinte. Aqui só se apaga o ficheiro antigo da TV, que ficava à espera de ser mostrado.
        String crash = takeCrash(this);
        if (crash != null) android.util.Log.w("GFCRASH", "o app tinha fechado com um erro (enviado pelo CrashReporter): " + crash.split("\n")[0]);
        TvTestHooks.play(this, getIntent());
    }

    private static View.OnFocusChangeListener chain(final View.OnFocusChangeListener a, final View.OnFocusChangeListener b) {
        return (v, has) -> { if (a != null) a.onFocusChange(v, has); b.onFocusChange(v, has); };
    }

    private void prefetchSoon() { list.postDelayed(this::prefetch, 1500); }

    /** baixa já os dados do Início de cada catálogo (ao entrar, abre na hora) e o título em destaque de cada serviço */
    private void prefetch() {
        for (Services.Service s : new java.util.ArrayList<>(Services.ALL)) prefetchOne(s);
    }

    /**
     * O destaque de UM serviço, pedido já (todos ao mesmo tempo, em vez de um depois do outro numa só thread). Se falhar (rede a ligar, servidor): mantém o que
     * está no ecrã e tenta de novo sozinho, ao fim de 2, 5 e 15 s e quando a rede volta.
     */
    private void prefetchOne(Services.Service s) {
        if (!loading.add(s.id)) return;      // já está a ser pedido
        final int idx = Services.ALL.indexOf(s);
        Net.async(() -> {
            Feature f = loadFeature(s);      // os dados do serviço (o erro sobe: é ele que dispara a nova tentativa)
            try {                            // o resto do Início do serviço fica já em memória; se isto falhar o destaque vale na mesma
                if (s.id.equals("cinemateca")) Conta.data("cine-classicos");
                if (s.id.equals("netflix")) { Conta.data("netflix-top10-br-series"); Conta.data("netflix-top10-br-movie"); }
            } catch (Exception ignored) {}
            return f;
        }, (f, e) -> {
            loading.remove(s.id);
            if (!alive()) return;
            Retry r = retryFor(s.id);
            if (f == null) { r.fail(); return; }
            r.ok();
            if (f.meta == null) return;      // este serviço não tem título com imagem: não há destaque (nem nova tentativa)
            Feature old = features.put(s.id, f);
            if (idx >= RECS) return;         // só os cinco primeiros são destaques
            saveFeature(s.id, f);
            paintDots();
            if (!recReal || idx == recPos && (old == null || !old.title.equals(f.title) || !old.image.equals(f.image))) showRec(idx, true);   // o primeiro que chega; ou o que está no ecrã mudou
        });
    }

    /** o destaque de hoje do serviço (data/destaques.json); sem ele, o primeiro título em alta com imagem larga. Sem nenhum: um Feature sem ficha */
    private static Feature loadFeature(Services.Service s) throws Exception {
        boolean cine = s.id.equals("cinemateca");
        if (!cine) try {   // o destaque de hoje, o mesmo do telemóvel e do Mac (muda todos os dias)
            Feature d = fromMeta(s, Conta.data("destaques").optJSONObject(s.id));
            if (d != null) return d;
        } catch (Exception ignored) {}
        JSONArray arr = cine ? Conta.data("cine-cinemas").optJSONArray("metas") : Conta.data(s.id + "-home").optJSONArray("top10");
        if ((arr == null || arr.length() == 0) && !cine) arr = Conta.data(s.id + "-home").optJSONArray("movie");
        if (arr != null) for (int i = 0; i < arr.length() && i < 10; i++) {
            Feature f = fromMeta(s, arr.optJSONObject(i));
            if (f != null) return f;
        }
        return new Feature();
    }

    // ---------- o destaque ----------

    /** o destaque seguinte (dir = 1) ou anterior (-1) que tem título, a partir de `from`; -1 se não há nenhum */
    private int nextRec(int from, int dir) {
        for (int k = 1; k <= RECS; k++) {
            int p = ((from + dir * k) % RECS + RECS) % RECS;
            Feature f = features.get(Services.ALL.get(p).id);
            if (f != null && f.meta != null) return p;
        }
        return -1;
    }

    private void stepRec(int dir, boolean fromKey) {
        int p = nextRec(recPos, dir);
        if (p >= 0 && p != recPos) showRec(p, false);
    }

    /** setas no painel: esquerda no «Ver» e direita no «Mais tarde» passam ao destaque anterior e seguinte; para baixo vai aos serviços e para cima aos botões do topo */
    private boolean heroKey(int code, KeyEvent ev, boolean play) {
        if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
        if (code == KeyEvent.KEYCODE_DPAD_LEFT && play) { stepRec(-1, true); return true; }
        if (code == KeyEvent.KEYCODE_DPAD_RIGHT && (!play || heroLater.getVisibility() != View.VISIBLE)) { stepRec(1, true); return true; }
        if (code == KeyEvent.KEYCODE_DPAD_DOWN) { focusCard(lastFocused, 0); return true; }
        if (code == KeyEvent.KEYCODE_DPAD_UP) { (topLast != null ? topLast : topBtns.get(0)).requestFocus(); return true; }
        return false;
    }

    /** mostra o destaque `pos`: o painel e a imagem mudam juntos, quando a imagem está pronta (com a tecla segurada só o último pedido é desenhado) */
    private void showRec(int pos, boolean now) {
        recPos = pos;
        paintDots();
        final int seq = ++heroSeq;
        Services.Service s = Services.ALL.get(pos);
        final Feature f = features.get(s.id);
        list.removeCallbacks(warmNext);
        if (f == null || f.meta == null) {   // ainda sem título deste serviço: o aviso, e o «Ver» abre o catálogo
            recReal = false;
            paintPanel(s, null);
            return;
        }
        final String url = f.image;
        final Runnable go = () -> {
            if (!alive() || seq != heroSeq) return;
            if (url.equals(heroImageUrl)) { recReal = true; paintPanel(s, f); return; }
            // no tamanho da vista (no máximo 1280 px de largura) e fora da memória do Glide: só a imagem visível fica em memória. Texto e imagem trocam no mesmo quadro.
            final ImageView front = heroFront, back = front == heroA ? heroB : heroA;
            int vw = back.getWidth(), vh = heroArtLp != null && heroArtLp.height > 0 ? heroArtLp.height : back.getHeight();   // a altura pedida (a vista pode ainda não ter sido medida de novo)
            if (vw <= 0) vw = getResources().getDisplayMetrics().widthPixels;
            if (vh <= 0) vh = Math.round(getResources().getDisplayMetrics().heightPixels * 0.6f);
            int w = Math.min(vw, 1920);   // 1 para 1 com a vista: a imagem não se redimensiona a cada quadro
            int h = Math.max(1, Math.round(w * (float) vh / vw));
            com.bumptech.glide.Glide.with(TvImages.safe(back.getContext())).load(url)
                    .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.ALL).skipMemoryCache(true)
                    .format(com.bumptech.glide.load.DecodeFormat.PREFER_RGB_565).override(w, h).transform(new TvScrims.TopCrop(0.1f), new HeroScrim(fundo & 0xFFFFFF)).dontAnimate()
                    .listener(new com.bumptech.glide.request.RequestListener<android.graphics.drawable.Drawable>() {
                        @Override public boolean onLoadFailed(com.bumptech.glide.load.engine.GlideException e, Object model, com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable> t, boolean first) {
                            if (alive() && seq == heroSeq) { recReal = true; paintPanel(s, f); }   // sem a imagem nova: fica a anterior
                            return true;
                        }
                        @Override public boolean onResourceReady(android.graphics.drawable.Drawable r, Object model, com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable> t, com.bumptech.glide.load.DataSource ds, boolean first) {
                            if (!alive() || seq != heroSeq) return true;   // já foi pedido outro: esta não se desenha
                            heroImageUrl = url;
                            recReal = true;
                            ((View) back.getParent()).setBackground(null);
                            front.setZ(0f); back.setZ(1f); back.setVisibility(View.VISIBLE);
                            heroFront = back;
                            paintPanel(s, f);   // painel e imagem no mesmo quadro
                            back.post(() -> {   // a antiga sai (e liberta o bitmap) só depois de a nova estar no ecrã
                                if (front != heroFront && alive()) { front.setVisibility(View.INVISIBLE); com.bumptech.glide.Glide.with(TvImages.safe(getApplicationContext())).clear(front); }
                            });
                            return false;
                        }
                    }).into(back);
        };
        if (now) go.run(); else list.postDelayed(go, 110);
        list.postDelayed(warmNext, 3500);
    }

    private void paintDots() {
        for (int i = 0; i < RECS; i++) {
            Feature f = features.get(Services.ALL.get(i).id);
            dotViews[i].setVisibility(f != null && f.meta != null || i == recPos ? View.VISIBLE : View.GONE);
            ((GradientDrawable) dotViews[i].getBackground()).setColor(i == recPos ? 0xFFFFFFFF : 0x66FFFFFF);
        }
    }

    /** o título: numa linha a 96 px; se não couber, em duas linhas a 72 px */
    private void setHeroTitle(String t) {
        float w = heroPanelW - 2 * Ui.du(this, 12);
        heroTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 96 * Ui.scale(this));
        heroTitle.setText(t);
        if (heroTitle.getPaint().measureText(t) > w) heroTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 72 * Ui.scale(this));
        if (heroCompact) heroTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, heroTitle.getTextSize() * 0.7f);   // o setTextSize acima desfazia a compactação a cada destaque
    }

    private void paintPanel(Services.Service s, Feature f) {
        int brand = Ui.parseColor(s.color, look(s.id)[0]);
        String art = ART.containsKey(s.id) ? ART.get(s.id).toLowerCase(java.util.Locale.ROOT) : "no";
        String tag = f == null ? s.name : (java.util.Locale.getDefault().getLanguage().equals("pt") ? "Em alta " + art : Tr.t("Em alta em")) + " " + s.name;
        SpannableString ts = new SpannableString("●  " + tag);
        ts.setSpan(new ForegroundColorSpan(brand), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);   // o ponto na cor do serviço
        heroTag.setText(ts);
        if (f == null) {
            setHeroTitle(s.name);
            heroMeta.setText(Tr.t("Ver catálogo"));
            heroLater.setVisibility(View.GONE);
            return;
        }
        setHeroTitle(f.title);
        String kind = "series".equals(f.type) ? Tr.t("Série") : Tr.t("Filme");
        heroMeta.setText(f.info.isEmpty() ? kind : f.info + "  ·  " + kind);
        heroLater.setVisibility(View.VISIBLE);
        paintLater(Conta.inLibrary(this, TvImages.idOf(f.meta)));
        if (TvPerf.on) android.util.Log.i("GFPERF", "home-hero|" + s.id + "|" + f.title);
    }

    private void paintLater(boolean in) { heroLater.setLabel(in ? Tr.t("Na lista") : Tr.t("Mais Tarde")); heroLater.setIcon(in ? "check" : "plus"); }

    private Feature current() { return recPos < 0 ? null : features.get(Services.ALL.get(recPos).id); }

    /** «Ver»: abre o título e começa a ver (como na página de serviço); sem título, abre o catálogo do serviço */
    private void openRec() {
        if (recPos < 0) return;
        Feature f = current();
        Services.Service s = Services.ALL.get(recPos);
        if (f == null || f.meta == null) { openService(s.id); return; }
        Intent i = new Intent(this, TvDetailActivity.class);
        i.putExtra("meta", f.meta.toString());
        i.putExtra("service", s.id);
        i.putExtra("autoplay", true);
        i.putExtra("gfClickAt", android.os.SystemClock.elapsedRealtime());   // para o relatório ARRANQUE: do clique ao filme a andar
        startActivity(i);
    }

    private void openService(String id) {
        Intent i = new Intent(this, TvCatalogActivity.class);
        i.putExtra("service", id);
        startActivity(i);
    }

    /** «Mais tarde»: põe o título na lista (ou tira, se já lá está), com os mesmos rótulos e a mesma gravação da ficha */
    private void toggleLater() {
        final Feature f = current();
        if (f == null || f.meta == null) return;
        if (!Conta.loggedIn(this)) { startActivity(new Intent(this, TvLoginActivity.class)); return; }
        final boolean add = !Conta.inLibrary(this, TvImages.idOf(f.meta));
        paintLater(add);
        final Context c = getApplicationContext();
        Net.async(() -> { Conta.setInLibrary(c, f.meta, add); return true; }, (ok, e) -> {
            if (e != null && alive()) {
                android.widget.Toast.makeText(this, Tr.t("Não foi possível guardar."), android.widget.Toast.LENGTH_SHORT).show();
                if (current() == f) paintLater(Conta.inLibrary(this, TvImages.idOf(f.meta)));
            }
        });
    }

    private void focusHero(int tries) {
        heroPlay.post(() -> {
            if (!alive()) return;
            heroPlay.requestFocus();
            if (!drawn) { drawn = true; reportFullyDrawn(); }   // o Início já se pode usar: o foco está no destaque
        });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        TvTestHooks.play(this, intent);
    }

    // ---------- Continuar a ver ----------

    /**
     * Busca o histórico (só com conta) e mostra a fila; sem nada em andamento a fila some. Se o PEDIDO falhar (o Fire TV acorda e o Wi-Fi ainda está a ligar,
     * o servidor falha um instante) a fila que está no ecrã fica como está (antes uma falha era tratada como "lista vazia" e a fila desaparecia sem aviso) e o
     * pedido repete-se sozinho, ao fim de 2, 5 e 15 s e quando a rede volta.
     */
    void loadContinue() {
        if (!Conta.loggedIn(this)) { contRetry.ok(); showContinue(null); return; }
        Context c = getApplicationContext();
        Net.async(() -> Conta.continueWatching(c), (l, e) -> {
            if (!alive()) return;
            if (l == null) { contRetry.fail(); return; }
            contRetry.ok();
            showContinue(l);
            // as listas de episódios (nome do episódio no cartão, passar ao seguinte): se chegaram coisas novas, a fila refaz-se uma vez
            Conta.warmEpisodes(c, l, () -> { if (alive()) loadContinue(); });
        });
    }

    @Override
    protected void onNetworkBack() {
        contRetry.kick();
        for (Retry r : heroRetry.values()) r.kick();
    }

    private void showContinue(java.util.List<JSONObject> items) {
        java.util.List<JSONObject> out = new java.util.ArrayList<>();
        if (items != null) for (JSONObject it : items) {
            try {
                // cópia com a imagem larga (fundo do título) no lugar do pôster; o resto (id, tipo, onde parou) é o mesmo
                JSONObject d = new JSONObject(it.toString());
                String id = it.optString("_id");
                if (id.startsWith("tt")) d.put("poster", "https://images.metahub.space/background/small/" + id + "/img");
                out.add(d);
            } catch (Exception ignored) {}
            if (out.size() >= 20) break;
        }
        boolean had = contBox.getVisibility() == View.VISIBLE;
        // nada mudou (título, episódio e minuto): não refaz a fila. Cada volta do player/ecrã chamava isto e o notifyDataSetChanged
        // refazia os cartões (piscava) e podia levar o foco embora do cartão selecionado.
        String sig = contSig(out);
        if (had && sig.equals(lastContSig)) return;
        lastContSig = sig;
        if (TvPerf.on) android.util.Log.i("GFPERF", "cont-show|" + out.size() + "|" + sig);
        View f = getCurrentFocus();
        boolean focusInside = f != null && contList.findContainingItemView(f) != null;
        contAdapter.set(out);
        contBox.setVisibility(out.isEmpty() ? View.GONE : View.VISIBLE);
        if (had && out.isEmpty() && focusInside) focusCard(lastFocused, 0);
    }

    private String lastContSig = "";

    private static String contSig(java.util.List<JSONObject> l) {
        StringBuilder b = new StringBuilder();
        for (JSONObject it : l) {
            JSONObject st = it.optJSONObject("state");
            b.append(it.optString("_id")).append('|').append(st != null ? st.optString("video_id", "") : "").append('|')
                    .append(st != null ? st.optLong("timeOffset") / 30000 : 0).append('|').append(Conta.card(it)).append(',');
        }
        return b.toString();
    }

    /** clique num título do Continuar a ver: vai direto ao que falta ver (TvBase.openContinueItem) */
    private void openContinue(JSONObject item) { openContinueItem(item); }

    /** segurar OK num título do Continuar a ver: as mesmas opções do catálogo */
    private void removeDialog(JSONObject item) {
        JSONObject st = item.optJSONObject("state");
        String sub = "";
        if (st != null && st.optLong("duration") > 0) {
            long off = st.optLong("timeOffset") / 60000, dur = st.optLong("duration") / 60000;
            sub = Tr.f("Parou em %d min de %d min", off, dur);
        }
        new TvSheet(this, item, sub)
                .action("✕   " + Tr.t("Remover do Continuar a ver"), () -> {
                    int pos = contAdapter.items.indexOf(item);
                    java.util.List<JSONObject> rest = new java.util.ArrayList<>(contAdapter.items);
                    rest.remove(item);
                    contAdapter.set(rest);
                    lastContSig = contSig(rest);
                    if (rest.isEmpty()) { contBox.setVisibility(View.GONE); focusCard(lastFocused, 0); }
                    else focusCont(Math.min(Math.max(pos, 0), rest.size() - 1), 0);
                    Context c = getApplicationContext();
                    Net.async(() -> { Conta.rewind(c, item.optString("_id")); return true; }, (ok, e) -> {});
                })
                .action(Tr.t("Abrir a página (escolher outra fonte)"), () -> PosterAdapter.open(this, item))
                .action(Tr.t("Cancelar"), null)
                .show();
    }

    private int contFocus = 0;

    private void focusCont(int pos, int tries) {
        contList.post(() -> {
            RecyclerView.ViewHolder h = contList.findViewHolderForAdapterPosition(pos);
            if (h != null) h.itemView.requestFocus();
            else if (tries < 10) { contList.scrollToPosition(pos); contList.postDelayed(() -> focusCont(pos, tries + 1), 30); }
        });
    }

    /** setas: destaque ↓ serviços ↓ Continuar a ver (↑ volta ao mesmo serviço, ↑ outra vez ao destaque); nas pontas das filas o foco não salta */
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (abertura != null && abertura.ativa()) {   // qualquer tecla (OK, Voltar...) salta a abertura e não chega à Início
            if (e.getAction() == KeyEvent.ACTION_DOWN) abertura.salta();
            return true;
        }
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            int k = e.getKeyCode();
            View f = getCurrentFocus();
            View inCont = f != null && contBox.getVisibility() == View.VISIBLE ? contList.findContainingItemView(f) : null;
            if (inCont != null) {
                int p = contList.getChildAdapterPosition(inCont);
                if (p >= 0) contFocus = p;
                if (k == KeyEvent.KEYCODE_DPAD_UP) { focusCard(lastFocused, 0); return true; }
                if (k == KeyEvent.KEYCODE_DPAD_DOWN) return true;
                if (k == KeyEvent.KEYCODE_DPAD_LEFT && p == 0) return true;
                if (k == KeyEvent.KEYCODE_DPAD_RIGHT && p == contAdapter.getItemCount() - 1) return true;
            } else if (f != null && f.getParent() == list) {
                if (k == KeyEvent.KEYCODE_DPAD_UP) { heroPlay.requestFocus(); return true; }
                if (k == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (contBox.getVisibility() == View.VISIBLE && contAdapter.getItemCount() > 0) focusCont(Math.min(contFocus, contAdapter.getItemCount() - 1), 0);
                    return true;
                }
            }
        }
        return super.dispatchKeyEvent(e);
    }

    private long lastBack;

    /**
     * Voltar no Início (como na Netflix): o primeiro leva ao destaque («Ver»), no topo; o segundo avisa que mais um sai da app (e só sai se vier dentro de 2,5 s).
     * Antes, com o foco nas filas de baixo, o primeiro Voltar já fechava a app.
     */
    @Override
    public void onBackPressed() {
        if (abertura != null && abertura.ativa()) { abertura.salta(); return; }
        View f = getCurrentFocus();
        if (f != null && f != heroPlay && heroPlay.getVisibility() == View.VISIBLE) {
            list.scrollToPosition(Math.max(0, lastFocused));
            heroPlay.requestFocus();
            return;
        }
        long now = android.os.SystemClock.uptimeMillis();
        if (lastBack != 0 && now - lastBack < 2500) { super.onBackPressed(); return; }
        lastBack = now;
        android.widget.Toast.makeText(this, Tr.t("Carrega outra vez em Voltar para sair."), android.widget.Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // «Quem está a ver?» sempre ao abrir (e depois de entrar na conta): sem perfil escolhido nada se lê da biblioteca
        if (Conta.loggedIn(this) && !Conta.isTestLogin(this) && !Perfis.has()) { startActivity(new Intent(this, TvProfilesActivity.class)); return; }
        if (builtLang != null && !builtLang.equals(Tr.lang())) { recreate(); return; }   // o perfil escolhido tem outra língua da app: a Início desenha-se de novo
        list.removeCallbacks(rotate);
        list.postDelayed(rotate, ROTATE_MS);
        if (recReal) { Feature f = current(); if (f != null && f.meta != null) paintLater(Conta.inLibrary(this, TvImages.idOf(f.meta))); }   // a ficha pode ter posto ou tirado o título da lista
        // ao voltar de um título o Continuar a ver pode ter mudado. Se acabou de se ver um vídeo, o progresso está a ser entregue à conta: a fila refaz-se
        // UMA vez, quando ele estiver gravado (onProgressSaved); pedir já a biblioteca era pedir tudo duas vezes (e a primeira trazia o estado de antes da gravação)
        if (!progressPending()) loadContinue();
    }

    @Override
    protected void onDestroy() {
        if (isFinishing()) Perfis.forgetCurrent();   // a app fechou: a próxima abertura volta a perguntar quem está a ver
        if (abertura != null) abertura.limpar();
        contRetry.cancel();
        for (Retry r : heroRetry.values()) r.cancel();
        super.onDestroy();
    }

    /** com outro ecrã por cima (ficha, página de serviço) a imagem do destaque sai da memória (bitmap e textura); ao voltar lê-se do disco no mesmo quadro */
    @Override
    protected void onStop() {
        super.onStop();
        if (abertura != null) { abertura.limpar(); abertura = null; }
        for (ImageView iv : new ImageView[]{heroA, heroB}) {
            try { com.bumptech.glide.Glide.with(TvImages.safe(getApplicationContext())).clear(iv); } catch (Throwable ignored) {}
            iv.setImageDrawable(null);
        }
        heroImageUrl = "";
        ((View) heroA.getParent()).setBackgroundColor(fundo);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (recPos >= 0 && recReal && heroImageUrl.isEmpty()) showRec(recPos, true);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (abertura != null) { abertura.limpar(); abertura = null; }
        list.removeCallbacks(rotate);
        list.removeCallbacks(warmNext);
    }

    @Override
    protected void onProgressSaved() { loadContinue(); }

    private void focusCard(int pos, int tries) {
        list.post(() -> {
            RecyclerView.ViewHolder h = list.findViewHolderForAdapterPosition(pos);
            if (h != null) h.itemView.requestFocus();
            else if (tries < 10) list.postDelayed(() -> focusCard(pos, tries + 1), 30);
        });
    }

    private boolean drawn;

    /** cartões de serviço: o logo grande sobre a cor do serviço (vidro tingido, desenhado uma vez); selecionado sobe um pouco e ganha o contorno claro (110 ms) */
    private final class Cards extends RecyclerView.Adapter<Cards.CH> {
        private static final int W_PX = 280, H_PX = 168;   // px de desenho (1080p), escalados à altura do ecrã

        final class CH extends RecyclerView.ViewHolder {
            final TextView name;
            final ImageView logo;
            CH(View v, TextView name, ImageView logo) { super(v); this.name = name; this.logo = logo; }
        }

        @NonNull @Override
        public CH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context c = parent.getContext();
            FrameLayout f = new FrameLayout(c);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(Ui.du(c, W_PX), Ui.du(c, H_PX));
            lp.setMargins(Ui.du(c, 12), Ui.du(c, 14), Ui.du(c, 12), Ui.du(c, 18)); // espaço para o cartão subir sem ser cortado
            f.setLayoutParams(lp);
            f.setFocusable(true);
            f.setClickable(true);
            TextView name = Ui.textPx(c, "", 32, true, Ui.TEXT);
            name.setGravity(Gravity.CENTER);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setPadding(Ui.dp(c, 8), 0, Ui.dp(c, 8), 0);
            f.addView(name, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
            // logótipo do serviço por cima do nome (o nome só aparece se não houver logótipo)
            ImageView logo = new ImageView(c);
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            logo.setVisibility(View.GONE);
            f.addView(logo, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            CH h = new CH(f, name, logo);
            final float lift = Ui.du(c, 8);
            f.setOnFocusChangeListener((v, has) -> {
                float sc = has ? 1.06f : 1f;
                v.animate().scaleX(sc).scaleY(sc).translationY(has ? -lift : 0f).setDuration(110).start();
                int p = h.getBindingAdapterPosition();
                if (has && p >= 0) lastFocused = p;
            });
            // nas pontas da fila o foco fica no cartão (não salta para os botões do topo)
            f.setOnKeyListener((v, code, ev) -> {
                if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
                int p = h.getBindingAdapterPosition();
                return (code == KeyEvent.KEYCODE_DPAD_LEFT && p == 0) || (code == KeyEvent.KEYCODE_DPAD_RIGHT && p == N - 1);
            });
            f.setOnClickListener(v -> {
                int p = h.getBindingAdapterPosition();
                if (p >= 0) openService(Services.ALL.get(p).id);
            });
            return h;
        }

        @Override
        public void onBindViewHolder(@NonNull CH h, int position) {
            Services.Service s = Services.ALL.get(position);
            int[] look = look(s.id);
            Context c = h.itemView.getContext();
            // cartão liso numa só cor do serviço (sem degradês nem reflexos: uma só cor é quase de graça a cada quadro) com o aro claro do foco por cima
            int brand = Ui.parseColor(s.color, look[0]);
            h.itemView.setBackground(Ui.round(look[1], Ui.du(c, 24)));
            ((FrameLayout) h.itemView).setForeground(Ui.focusRingGlow(c, Ui.duDp(c, 24), brand));
            h.name.setText(s.name);
            h.name.setTextColor(look[0]);
            android.graphics.Bitmap lb = ServiceLogos.bitmap(c, s.id);
            if (lb != null) {
                int[] pad = ServiceLogos.padDp(ServiceLogos.aspect(lb));   // as margens por forma, pensadas para 86 x 84 dp, escaladas ao cartão
                h.logo.setPadding(Ui.dp(c, pad[0] * (W_PX / 2f) / 86f), Ui.dp(c, pad[1] * (H_PX / 2f) / 84f), Ui.dp(c, pad[0] * (W_PX / 2f) / 86f), Ui.dp(c, pad[1] * (H_PX / 2f) / 84f));
                h.logo.setImageBitmap(lb);
                h.logo.setVisibility(View.VISIBLE); h.name.setVisibility(View.GONE);
            } else {
                h.logo.setVisibility(View.GONE); h.name.setVisibility(View.VISIBLE);
            }
            h.itemView.setContentDescription(s.name);
            boolean has = h.itemView.hasFocus();
            h.itemView.setScaleX(has ? 1.06f : 1f);
            h.itemView.setScaleY(has ? 1.06f : 1f);
            h.itemView.setTranslationY(has ? -Ui.du(c, 8) : 0f);
        }

        @Override public int getItemCount() { return N; }
    }

    /**
     * Uma só família de letra no app da TV: Inter (500 normal, 600 semi, 800 extra negrito). O nome ficou («outfit») para não mexer em cada chamada, mas já não
     * se lê o ficheiro da Outfit: menos uma fonte a ler no arranque.
     */
    static void outfit(TextView t, int weight) {
        t.setTypeface(font(t.getContext(), weight));
    }

    static android.graphics.Typeface font(Context c, int weight) {
        return weight >= 800 ? Ui.interXBold(c) : Ui.inter(c, weight >= 600);
    }

    private String sheetAvatar;   // só enquanto a folha da conta se desenha
    private String builtLang;     // língua em que esta Início desenhou os textos

    void onAccount() {
        if (!Conta.loggedIn(this)) { startActivity(new Intent(this, TvLoginActivity.class)); return; }
        final boolean rateOn = io.github.gabrielxyz404.gabiflix.PlayerActivity.readMatchRate(this);
        // o interruptor da cadência (a TV passa para os 24 Hz do filme enquanto ele carrega); ligado por omissão. É um interruptor desenhado (ligado/desligado à vista) e não fecha a folha.
        // O perfil em uso (avatar e nome) vem em cima; «Trocar de perfil» e «Perfis (N de 5)» (Definições dos perfis) logo a seguir.
        final org.json.JSONObject pr = Perfis.current();
        if (pr != null) sheetAvatar = pr.optString("avatar", "a1");
        final String title = pr != null ? pr.optString("name") : Conta.email(this);
        final String sub = pr != null ? Conta.email(this) : "";
        sheet(title, sub, new String[]{Tr.t("Ajustar a TV ao filme"), Tr.t("Trocar de perfil"), Tr.f("Perfis (%d de %d)", Perfis.list().size(), Perfis.MAX), Tr.t("Língua do áudio") + ": " + AudioPref.label(AudioPref.current(this)), Tr.t("Fundo preto puro") + ": " + (Ui.amoled(this) ? Tr.t("Ligado") : Tr.t("Desligado")), Tr.t("Sair da conta"), Tr.t("Fechar")},
                new Runnable[]{null, () -> startActivity(new Intent(this, TvProfilesActivity.class).putExtra("switching", true)), () -> startActivity(new Intent(this, TvProfilesActivity.class).putExtra("manage", true)), this::chooseAudioLang, () -> { Ui.setAmoled(this, !Ui.amoled(this)); recreate(); }, this::confirmLogout, null}, 0, rateOn);
        sheetAvatar = null;
    }

    /** «Língua do áudio preferida»: as fontes com esta língua aparecem primeiro e «Tocar a melhor» prefere-as. É a do perfil em uso, gravada na conta (o leitor usa a mesma). A atual leva «✓». */
    private void chooseAudioLang() {
        if (!alive()) return;
        final String cur = AudioPref.current(this);
        final int n = AudioPref.CODES.length;
        String[] labels = new String[n + 1];
        Runnable[] acts = new Runnable[n + 1];
        int focus = 0;
        for (int i = 0; i < n; i++) {
            final String code = AudioPref.CODES[i];
            labels[i] = (code.equals(cur) ? "✓   " : "") + AudioPref.label(code);
            acts[i] = () -> { saveAudioLang(code); onAccount(); };
            if (code.equals(cur)) focus = i;
        }
        labels[n] = Tr.t("Cancelar");
        sheet(Tr.t("Língua do áudio preferida"), Tr.t("As fontes com esta língua aparecem primeiro."), labels, acts, focus);
    }

    /** vale já (fontes e leitor) e grava no perfil em uso; se a gravação falhar volta o valor antigo e diz porquê. Só vai o id e o áudio: o resto do perfil fica como está. */
    private void saveAudioLang(final String code) {
        final android.content.Context c = getApplicationContext();
        final String id = Perfis.id();
        final String old = id == null ? null : Perfis.putAudio(id, code, null);
        AudioPref.set(c, code);
        if (old == null || old.equals(code)) return;
        Net.async(() -> Conta.profileUpdate(c, new org.json.JSONObject().put("id", id).put("audioLang", code)), (res, e) -> {
            if (e == null && res != null) return;
            if (Perfis.putAudio(id, old, code) != null && id.equals(Perfis.id())) AudioPref.set(c, old);
            android.widget.Toast.makeText(c, Tr.t("Sem ligação. Tenta outra vez."), android.widget.Toast.LENGTH_LONG).show();
        });
    }

    /**
     * Sem conta não há fontes nem "Continuar a ver", e voltar a entrar exige escrever o e-mail e a palavra-passe com o comando: um OK sem querer não pode acabar a
     * sessão. Segunda folha, com o foco em "Cancelar".
     */
    private void confirmLogout() {
        if (!alive()) return;
        sheet(Tr.t("Sair da conta?"), Tr.t("Vai ser preciso o e-mail e a palavra-passe para voltar a entrar."), new String[]{Tr.t("Cancelar"), Tr.t("Sair")},
                new Runnable[]{null, () -> { Conta.logout(this); loadContinue(); }}, 0);
    }

    /**
     * Folha de opções sem pôster, com o mesmo desenho do TvSheet (fundo escurecido, cartão arredondado, botões em pílula, entrada com um pequeno zoom), no lugar
     * da caixa cinzenta do sistema. Voltar fecha. {@code focus} é o botão que fica selecionado.
     */
    private void sheet(String title, String subtitle, String[] labels, Runnable[] actions, int focus) { sheet(title, subtitle, labels, actions, focus, null); }

    /** {@code toggle != null}: a primeira linha é um interruptor com esse estado (carregar OK troca, grava e a folha fica aberta) */
    private void sheet(String title, String subtitle, String[] labels, Runnable[] actions, int focus, final Boolean toggle) {
        if (!alive()) return;
        final android.app.Dialog d = new android.app.Dialog(this, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        FrameLayout dim = new FrameLayout(this);
        dim.setBackgroundColor(0xCC000000);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(this, 30), Ui.dp(this, 28), Ui.dp(this, 30), Ui.dp(this, 20));
        card.setBackground(Ui.round(0xFF16161A, Ui.dp(this, 22)));
        TextView t = Ui.text(this, title, 24, false, Ui.TEXT);
        outfit(t, 600);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(t);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView st = Ui.text(this, subtitle, 15, false, Ui.MUTED);
            outfit(st, 400);
            st.setPadding(0, Ui.dp(this, 6), 0, 0);
            titles.addView(st);
        }
        if (sheetAvatar != null) {   // o avatar do perfil em uso ao lado do nome
            LinearLayout head = new LinearLayout(this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(new Avatars.AvatarView(this, sheetAvatar), new LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 64)));
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tl.leftMargin = Ui.dp(this, 16);
            head.addView(titles, tl);
            card.addView(head);
        } else card.addView(titles);
        card.addView(Ui.space(this, 1, 18));
        final View[] btn = new View[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final Runnable act = actions[i];
            final View b;
            if (i == 0 && toggle != null) {
                final LinearLayout row = Ui.switchRow(this, labels[i], toggle);
                row.setOnClickListener(v -> {
                    boolean now = !io.github.gabrielxyz404.gabiflix.PlayerActivity.readMatchRate(this);
                    io.github.gabrielxyz404.gabiflix.PlayerActivity.storeMatchRate(this, now);
                    Ui.setSwitchRow(row, now);
                });
                b = row;
            } else {
                TextView pb = Ui.pill(this, labels[i]);
                outfit(pb, 600);
                pb.setOnClickListener(v -> { d.dismiss(); if (act != null) act.run(); });
                b = pb;
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Ui.dp(this, 10);
            card.addView(b, lp);
            btn[i] = b;
        }
        dim.addView(card, new FrameLayout.LayoutParams(Ui.dp(this, 440), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        d.setContentView(dim);
        dim.setAlpha(0f);
        card.setScaleX(0.94f);
        card.setScaleY(0.94f);
        d.setOnShowListener(x -> {
            dim.animate().alpha(1f).setDuration(160).start();
            card.animate().scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
            btn[Math.max(0, Math.min(focus, btn.length - 1))].requestFocus();
        });
        d.show();
    }
}
