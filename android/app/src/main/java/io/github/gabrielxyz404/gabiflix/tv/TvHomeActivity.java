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
    private static final int RED = 0xFFF2434D;   // «Play» do logo e o toque de vermelho do fundo
    private static final int N = Services.ALL.size();
    private static final int RECS = 5;           // destaques: os cinco primeiros serviços

    private Abertura abertura;   // só no arranque a frio
    RecyclerView list;   // pacote: TvTestHooks (a fila de serviços)
    private ImageView heroA, heroB, heroFront;   // duas imagens que se alternam: a nova aparece por cima da antiga, de uma vez, quando está pronta (sem piscar, sem animar)
    private TextView heroTag, heroTitle, heroMeta, heroPlay, heroLater;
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
            try { com.bumptech.glide.Glide.with(getApplicationContext()).downloadOnly().load(f.image).submit(); } catch (Throwable ignored) {}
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
     * O toque de vermelho FramePlay do fundo, só na parte de baixo (por baixo do destaque não se desenha nada). Um bitmap minúsculo (64 x 16) com o degradê radial,
     * esticado com filtro: a cada quadro é uma textura e não um degradê a calcular em todos os pixéis.
     */
    private static final class Glow extends android.graphics.drawable.Drawable {
        private final android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(64, 16, android.graphics.Bitmap.Config.ARGB_8888);
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
        Glow() {
            for (int y = 0; y < 16; y++) for (int x = 0; x < 64; x++) {
                float dx = (x + 0.5f) / 64f - 0.5f, dy = (16f - y - 0.5f) / 16f;   // centro em baixo, ao meio; a elipse chega a ~70 % da largura e a zero no topo da faixa
                float d = (float) Math.sqrt((dx / 0.7f) * (dx / 0.7f) + (dy / 1.0f) * (dy / 1.0f));
                float a = Math.max(0f, 1f - d);
                int al = (int) (0x40 * a);   // opaco: já misturado com o fundo (sem mistura por quadro)
                int rr = (BG >> 16 & 0xFF) + (((0xF2 - (BG >> 16 & 0xFF)) * al) >> 8), gg = (BG >> 8 & 0xFF) + (((0x43 - (BG >> 8 & 0xFF)) * al) >> 8), bb = (BG & 0xFF) + (((0x4D - (BG & 0xFF)) * al) >> 8);
                bmp.setPixel(x, y, 0xFF000000 | rr << 16 | gg << 8 | bb);
            }
        }
        /** o fundo liso (preencher com uma cor é quase de graça) e a textura do brilho só na faixa de baixo, onde ele se vê: cada pixel com textura custa muito no emulador */
        @Override public void draw(android.graphics.Canvas c) {
            android.graphics.Rect b = getBounds();
            c.save(); c.clipRect(b); c.drawColor(BG);   // drawColor pinta o canvas todo: sem o clip, com setClipChildren(false) cobre o destaque
            c.drawBitmap(bmp, null, new android.graphics.Rect(b.left, b.bottom - Math.round(b.height() * 0.62f), b.right, b.bottom), paint);
            c.restore();
        }
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(android.graphics.ColorFilter f) {}
        @Override public int getOpacity() { return android.graphics.PixelFormat.OPAQUE; }
    }

    /**
     * O esmaecimento do destaque desenhado DENTRO do bitmap (uma vez por imagem, ao carregar): véu escuro suave à esquerda e em baixo (o texto lê-se sobre qualquer
     * imagem, sem caixa) e uma faixa clara de sombra em cima (logo e botões). Em vez de três vistas translúcidas por cima da imagem a cada quadro, a imagem é uma só textura opaca.
     */
    private static final class HeroScrim extends com.bumptech.glide.load.resource.bitmap.BitmapTransformation {
        private static final String ID = "io.github.gabrielxyz404.gabiflix.tv.HeroScrim.v1";
        @Override protected android.graphics.Bitmap transform(@NonNull com.bumptech.glide.load.engine.bitmap_recycle.BitmapPool pool, @NonNull android.graphics.Bitmap src, int ow, int oh) {
            android.graphics.Bitmap out = pool.get(src.getWidth(), src.getHeight(), android.graphics.Bitmap.Config.RGB_565);   // metade da memória (e da textura) de um ARGB_8888; o degradê leva dither
            out.setHasAlpha(false);
            android.graphics.Canvas c = new android.graphics.Canvas(out);
            c.drawBitmap(src, 0, 0, null);
            float w = out.getWidth(), h = out.getHeight();
            android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.DITHER_FLAG);
            final int k = 0x07070A;   // a cor do fundo, sem opacidade
            // esquerda: forte atrás do texto e a desaparecer até ~70 % da largura (degradê com curva suave)
            p.setShader(new android.graphics.LinearGradient(0, 0, w * 0.70f, 0, new int[]{0xDD << 24 | k, 0xB0 << 24 | k, 0x62 << 24 | k, 0x26 << 24 | k, k},
                    new float[]{0f, 0.25f, 0.55f, 0.82f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w * 0.70f, h, p);
            // baixo: do meio da imagem ao fundo
            p.setShader(new android.graphics.LinearGradient(0, h * 0.40f, 0, h, new int[]{k, 0x50 << 24 | k, 0xB0 << 24 | k}, new float[]{0f, 0.55f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, h * 0.40f, w, h, p);
            // cima: só uma faixa fina, para o logo e os botões do topo
            p.setShader(new android.graphics.LinearGradient(0, 0, 0, h * 0.34f, 0xB3 << 24 | k, k, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h * 0.34f, p);
            return out;
        }
        @Override public boolean equals(Object o) { return o instanceof HeroScrim; }
        @Override public int hashCode() { return ID.hashCode(); }
        @Override public void updateDiskCacheKey(@NonNull java.security.MessageDigest md) { md.update(ID.getBytes(java.nio.charset.Charset.forName("UTF-8"))); }
    }

    /** o canto de baixo do destaque, arredondado sem recortar a imagem (recortar a vista toda custa a cada quadro): um quarto de círculo na cor do fundo */
    private static final class Corner extends View {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path = new android.graphics.Path();
        Corner(Context c) { super(c); paint.setColor(BG); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            path.reset();
            path.addRect(0, 0, w, h, android.graphics.Path.Direction.CW);
            android.graphics.Path disc = new android.graphics.Path();
            disc.addCircle(w, 0, w, android.graphics.Path.Direction.CW);
            path.op(disc, android.graphics.Path.Op.DIFFERENCE);
        }
        @Override protected void onDraw(android.graphics.Canvas c) { c.drawPath(path, paint); }
    }

    @Override
    protected void onCreate(Bundle b) {
        Ui.warmFonts(this);   // as fontes (Inter da página de serviço e do logo) lêem-se já, em segundo plano, enquanto a base arranca: a primeira imagem do Início não espera por elas
        super.onCreate(b);
        if (io.github.gabrielxyz404.gabiflix.MainActivity.duplicateLauncher(this)) { finish(); return; }   // ícone tocado com o app (e o filme) já abertos: não cobre a tarefa
        abertura = Abertura.preparar(this, b);   // arranque a frio: lê as imagens da abertura em paralelo com a construção da Início (montar() no fim do onCreate)
        TvTestHooks.init(this);   // só em builds de teste (GF_BENCH): site, API e biblioteca de mentira
        new Thread(io.github.gabrielxyz404.gabiflix.Site::resolve).start(); // descobre já qual endereço do site responde
        getWindow().setBackgroundDrawable(null);   // sem fundo da janela: o destaque (imagem opaca) e a parte de baixo (fundo opaco) cobrem tudo, e não se pinta o ecrã inteiro duas vezes
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setClipChildren(false);

        // ---------- 1) a recomendação: imagem grande até ao topo, o painel translúcido e, por cima, o logo e os botões do topo ----------
        FrameLayout hero = new FrameLayout(this);
        FrameLayout artBox = new FrameLayout(this);   // as duas imagens ficam juntas aqui: o Z delas só ordena dentro desta caixa (o painel e o topo ficam sempre por cima)
        heroA = new ImageView(this);
        heroB = new ImageView(this);
        for (ImageView iv : new ImageView[]{heroA, heroB}) {
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            artBox.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        artBox.setBackgroundColor(BG);   // só até chegar a primeira imagem (depois sai: a imagem é opaca e cobre tudo)
        hero.addView(artBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        heroB.setVisibility(View.INVISIBLE);
        heroFront = heroA;
        // sem vistas de véu por cima da imagem: o esmaecimento (esquerda, baixo, cima) vem desenhado dentro do próprio bitmap do destaque (HeroScrim), uma vez por imagem

        // topo: só o logo à esquerda; à direita os botões pequenos (a mesma função de sempre)
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(this, 48), Ui.dp(this, 20), Ui.dp(this, 48), Ui.dp(this, 6));
        top.setClipChildren(false);
        top.setClipToPadding(false);
        TextView logo = Ui.text(this, "FramePlay", 28, true, 0xFFFFFFFF);
        logo.setTypeface(Ui.interXBold(this));
        logo.setLetterSpacing(-0.02f);
        SpannableString ls = new SpannableString("FramePlay");
        ls.setSpan(new ForegroundColorSpan(RED), 5, 9, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);   // «Frame» a branco, «Play» a vermelho
        logo.setText(ls);
        top.addView(logo, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TvTopBar.Acoes acts = new TvTopBar.Acoes() {
            @Override public void later() { startActivity(new Intent(TvHomeActivity.this, TvSearchActivity.class).putExtra("library", true)); }
            @Override public void search() { startActivity(new Intent(TvHomeActivity.this, TvSearchActivity.class)); }
            @Override public void update() { Updater.run(TvHomeActivity.this); prefetchSoon(); }
            @Override public void account() { onAccount(); }
        };
        String[][] defs = {{"later", "Mais Tarde"}, {"search", "Pesquisar"}, {"refresh", "Atualizar"}, {"account", "Perfil"}};
        Runnable[] runs = {acts::later, acts::search, acts::update, acts::account};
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

        // o painel translúcido (só semitransparente, sem desfoque): a etiqueta do serviço, o título, o ano e o tipo, e os dois botões
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setClipChildren(false);   // o botão selecionado cresce sem ser cortado
        panel.setClipToPadding(false);
        panel.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));   // sem caixa: o texto assenta direto na imagem (alinhado com o logo, pela margem); a folga deixa o botão selecionado crescer sem ser cortado pela vista
        heroTag = Ui.text(this, "", 11, true, 0xFFFFFFFF);
        heroTag.setTypeface(Ui.inter(this, true));
        heroTag.setLetterSpacing(0.06f);
        heroTag.setSingleLine(true);
        heroTag.setPadding(Ui.dp(this, 9), Ui.dp(this, 3), Ui.dp(this, 9), Ui.dp(this, 3));
        panel.addView(heroTag, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        heroTitle = Ui.text(this, "", 32, true, 0xFFFFFFFF);
        heroTitle.setTypeface(Ui.interXBold(this));
        heroTitle.setMaxLines(2);
        heroTitle.setLineSpacing(0, 0.98f);
        heroTitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.topMargin = Ui.dp(this, 10);
        panel.addView(heroTitle, tl);
        heroMeta = Ui.text(this, "", 14, false, 0xE6FFFFFF);
        outfit(heroMeta, 500);   // a Outfit já está carregada (botões do topo): nenhum ficheiro de fonte a mais
        heroMeta.setSingleLine(true);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ml.topMargin = Ui.dp(this, 4);
        panel.addView(heroMeta, ml);
        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setClipChildren(false);
        heroPlay = Ui.cinemaButton(this, "▶  Ver", true);
        heroLater = Ui.cinemaButton(this, "+  Mais tarde", false);
        btns.addView(heroPlay);
        btns.addView(Ui.space(this, 10, 1));
        btns.addView(heroLater);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bl.topMargin = Ui.dp(this, 14);
        panel.addView(btns, bl);
        for (TextView hb : new TextView[]{heroPlay, heroLater}) hb.setOnFocusChangeListener((v, has) -> {   // só a escala (110 ms): sem elevação, a sombra de uma vista elevada refaz-se a cada quadro
            float sc = has ? 1.06f : 1f;
            v.animate().scaleX(sc).scaleY(sc).setDuration(110).start();
        });
        heroPlay.setOnClickListener(v -> openRec());
        heroLater.setOnClickListener(v -> toggleLater());
        heroPlay.setOnKeyListener((v, code, ev) -> heroKey(code, ev, true));
        heroLater.setOnKeyListener((v, code, ev) -> heroKey(code, ev, false));
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(Ui.dp(this, 440), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
        pl.leftMargin = Ui.dp(this, 38); pl.bottomMargin = Ui.dp(this, 12);
        hero.addView(panel, pl);
        // pontos: qual dos 5 destaques está no ecrã (só cor, sem animar nada)
        LinearLayout dots = new LinearLayout(this);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(Gravity.CENTER_VERTICAL);
        dots.setBackground(Ui.round(0x66000000, Ui.dp(this, 10)));
        dots.setPadding(Ui.dp(this, 10), Ui.dp(this, 7), Ui.dp(this, 4), Ui.dp(this, 7));
        for (int i = 0; i < RECS; i++) {
            View d = new View(this);
            d.setBackground(Ui.round(0x59FFFFFF, Ui.dp(this, 4)));
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(Ui.dp(this, 8), Ui.dp(this, 8));
            dl.rightMargin = Ui.dp(this, 6);
            dots.addView(d, dl);
            dotViews[i] = d;
        }
        FrameLayout.LayoutParams dsl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        dsl.rightMargin = Ui.dp(this, 48); dsl.bottomMargin = Ui.dp(this, 26);
        hero.addView(dots, dsl);
        int cr = Ui.dp(this, 24);
        hero.addView(new Corner(this), new FrameLayout.LayoutParams(cr, cr, Gravity.BOTTOM | Gravity.START));
        View cornerR = new Corner(this);
        cornerR.setScaleX(-1f);
        hero.addView(cornerR, new FrameLayout.LayoutParams(cr, cr, Gravity.BOTTOM | Gravity.END));
        root.addView(hero, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout lower = new LinearLayout(this);   // serviços e Continuar a ver: o fundo com o toque de vermelho fica só aqui
        lower.setOrientation(LinearLayout.VERTICAL);
        lower.setClipChildren(false);
        lower.setBackground(new Glow());
        // ---------- 2) Os teus serviços ----------
        LinearLayout shelf = new LinearLayout(this);
        shelf.setOrientation(LinearLayout.VERTICAL);
        shelf.setClipChildren(false);
        shelf.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 2));
        TextView head = Ui.text(this, "Os teus serviços", 16, true, 0xFFE9E9EE);
        outfit(head, 600);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hl.setMargins(Ui.dp(this, 48), 0, 0, 0);
        shelf.addView(head, hl);
        list = PosterAdapter.list(this);
        list.setClipChildren(false);
        list.setPadding(Ui.dp(this, 42), 0, Ui.dp(this, 42), 0);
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
        contBox.setPadding(0, 0, 0, Ui.dp(this, 12));
        contBox.setVisibility(View.GONE);
        TextView ch = Ui.text(this, "Continuar a ver", 16, true, 0xFFE9E9EE);
        outfit(ch, 600);
        LinearLayout.LayoutParams chl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chl.setMargins(Ui.dp(this, 48), 0, 0, Ui.dp(this, 2));
        contBox.addView(ch, chl);
        contList = PosterAdapter.list(this);
        contList.setClipChildren(false);
        contList.setPadding(Ui.dp(this, 41), 0, Ui.dp(this, 41), 0);
        PosterAdapter.Linear clm = new PosterAdapter.Linear(this, RecyclerView.HORIZONTAL);
        PosterAdapter.armExtra(contList, clm, Ui.dp(this, 320));
        contList.setLayoutManager(clm);
        contList.setItemViewCacheSize(4);
        contAdapter = new PosterAdapter(150, 84); // largo (16:9): a imagem de fundo do título
        contAdapter.progress = true;
        contAdapter.opener = this::openContinue;
        contAdapter.longPress = (item, pos) -> removeDialog(item);
        contList.setAdapter(contAdapter);
        contBox.addView(contList, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        lower.addView(contBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(lower, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);
        loadSavedFeatures();
        int first0 = nextRec(-1, 1);
        showRec(first0 >= 0 ? first0 : 0, true);
        focusHero(0);
        prefetch();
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

    /** o primeiro título em alta do serviço (o mesmo critério de sempre: o primeiro com imagem larga). Sem nenhum: um Feature sem ficha */
    private static Feature loadFeature(Services.Service s) throws Exception {
        boolean cine = s.id.equals("cinemateca");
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
            int vw = back.getWidth(), vh = back.getHeight();
            if (vw <= 0 || vh <= 0) { vw = getResources().getDisplayMetrics().widthPixels; vh = Math.round(getResources().getDisplayMetrics().heightPixels * 0.6f); }
            int w = Math.min(vw, 1920);   // 1 para 1 com a vista: a imagem não se redimensiona a cada quadro
            int h = Math.max(1, Math.round(w * (float) vh / vw));
            com.bumptech.glide.Glide.with(TvImages.safe(back.getContext())).load(url)
                    .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.ALL).skipMemoryCache(true)
                    .format(com.bumptech.glide.load.DecodeFormat.PREFER_RGB_565).override(w, h).transform(new com.bumptech.glide.load.resource.bitmap.CenterCrop(), new HeroScrim()).dontAnimate()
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
                                if (front != heroFront && alive()) { front.setVisibility(View.INVISIBLE); com.bumptech.glide.Glide.with(getApplicationContext()).clear(front); }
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
            ((GradientDrawable) dotViews[i].getBackground()).setColor(i == recPos ? 0xFFFFFFFF : 0x59FFFFFF);
        }
    }

    private static boolean darkOn(String id) { return id.equals("appletv") || id.equals("globoplay") || id.equals("cinemateca"); }

    private void paintPanel(Services.Service s, Feature f) {
        int brand = Ui.parseColor(s.color, look(s.id)[0]);
        boolean dark = darkOn(s.id);
        String art = ART.containsKey(s.id) ? ART.get(s.id) : "NO";
        heroTag.setTextColor(dark ? 0xFF0B0B0E : 0xFFFFFFFF);
        heroTag.setBackground(Ui.round(brand, Ui.dp(this, 6)));
        if (f == null) {
            heroTag.setText(s.name.toUpperCase());
            heroTitle.setText(s.name);
            heroMeta.setText("Ver catálogo");
            heroLater.setVisibility(View.GONE);
            return;
        }
        heroTag.setText("EM ALTA " + art + " " + s.name.toUpperCase());
        heroTitle.setText(f.title);
        String kind = "series".equals(f.type) ? "Série" : "Filme";
        heroMeta.setText(f.info.isEmpty() ? kind : f.info + "  ·  " + kind);
        heroLater.setVisibility(View.VISIBLE);
        paintLater(Conta.inLibrary(this, TvImages.idOf(f.meta)));
        if (TvPerf.on) android.util.Log.i("GFPERF", "home-hero|" + s.id + "|" + f.title);
    }

    private void paintLater(boolean in) { heroLater.setText(in ? "✓  Na lista" : "+  Mais tarde"); }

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
                android.widget.Toast.makeText(this, "Não foi possível guardar.", android.widget.Toast.LENGTH_SHORT).show();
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
            sub = "Parou em " + off + " min de " + dur + " min";
        }
        new TvSheet(this, item, sub)
                .action("✕   Remover do Continuar a ver", () -> {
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
                .action("Abrir a página (escolher outra fonte)", () -> PosterAdapter.open(this, item))
                .action("Cancelar", null)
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

    @Override
    protected void onResume() {
        super.onResume();
        list.removeCallbacks(rotate);
        list.postDelayed(rotate, ROTATE_MS);
        if (recReal) { Feature f = current(); if (f != null && f.meta != null) paintLater(Conta.inLibrary(this, TvImages.idOf(f.meta))); }   // a ficha pode ter posto ou tirado o título da lista
        // ao voltar de um título o Continuar a ver pode ter mudado. Se acabou de se ver um vídeo, o progresso está a ser entregue à conta: a fila refaz-se
        // UMA vez, quando ele estiver gravado (onProgressSaved); pedir já a biblioteca era pedir tudo duas vezes (e a primeira trazia o estado de antes da gravação)
        if (!progressPending()) loadContinue();
    }

    @Override
    protected void onDestroy() {
        if (abertura != null) abertura.limpar();
        contRetry.cancel();
        for (Retry r : heroRetry.values()) r.cancel();
        super.onDestroy();
    }

    /** com outro ecrã por cima (ficha, página de serviço) a imagem do destaque sai da memória (bitmap e textura); ao voltar lê-se do disco no mesmo quadro */
    @Override
    protected void onStop() {
        super.onStop();
        for (ImageView iv : new ImageView[]{heroA, heroB}) {
            try { com.bumptech.glide.Glide.with(getApplicationContext()).clear(iv); } catch (Throwable ignored) {}
            iv.setImageDrawable(null);
        }
        heroImageUrl = "";
        ((View) heroA.getParent()).setBackgroundColor(BG);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (recPos >= 0 && recReal && heroImageUrl.isEmpty()) showRec(recPos, true);
    }

    @Override
    protected void onPause() {
        super.onPause();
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
        private static final int W_DP = 156, H_DP = 92;

        final class CH extends RecyclerView.ViewHolder {
            final TextView name;
            final ImageView logo;
            CH(View v, TextView name, ImageView logo) { super(v); this.name = name; this.logo = logo; }
        }

        @NonNull @Override
        public CH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context c = parent.getContext();
            FrameLayout f = new FrameLayout(c);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(Ui.dp(c, W_DP), Ui.dp(c, H_DP));
            lp.setMargins(Ui.dp(c, 6), Ui.dp(c, 10), Ui.dp(c, 6), Ui.dp(c, 12)); // espaço para o cartão subir sem ser cortado
            f.setLayoutParams(lp);
            f.setFocusable(true);
            f.setClickable(true);
            TextView name = Ui.text(c, "", 17, true, Ui.TEXT);
            outfit(name, 700);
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
            final float lift = Ui.dp(c, 4);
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
            // vidro tingido na cor do serviço (22 % de canto, como no telemóvel) com o aro claro do foco por cima
            int brand = Ui.parseColor(s.color, look[0]);
            h.itemView.setBackground(Ui.glassTile(c, 20, brand));
            ((FrameLayout) h.itemView).setForeground(Ui.focusRingGlow(c, 20, brand));
            h.name.setText(s.name);
            h.name.setTextColor(look[0]);
            android.graphics.Bitmap lb = ServiceLogos.bitmap(c, s.id);
            if (lb != null) {
                int[] pad = ServiceLogos.padDp(ServiceLogos.aspect(lb));   // as margens por forma, pensadas para 86 x 84 dp, escaladas ao cartão
                h.logo.setPadding(Ui.dp(c, pad[0] * W_DP / 86f), Ui.dp(c, pad[1] * H_DP / 84f), Ui.dp(c, pad[0] * W_DP / 86f), Ui.dp(c, pad[1] * H_DP / 84f));
                h.logo.setImageBitmap(lb);
                h.logo.setVisibility(View.VISIBLE); h.name.setVisibility(View.GONE);
            } else {
                h.logo.setVisibility(View.GONE); h.name.setVisibility(View.VISIBLE);
            }
            h.itemView.setContentDescription(s.name);
            boolean has = h.itemView.hasFocus();
            h.itemView.setScaleX(has ? 1.06f : 1f);
            h.itemView.setScaleY(has ? 1.06f : 1f);
            h.itemView.setTranslationY(has ? -Ui.dp(c, 4) : 0f);
        }

        @Override public int getItemCount() { return N; }
    }

    private static final android.util.SparseArray<android.graphics.Typeface> FONTS = new android.util.SparseArray<>();
    private static final android.util.SparseArray<String> FONT_VARIATIONS = new android.util.SparseArray<>();

    /** aplica a fonte Outfit com o peso pedido (a fonte é variável: o peso vai por "wght") */
    static void outfit(TextView t, int weight) {
        t.setTypeface(font(t.getContext(), weight));
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            String v = FONT_VARIATIONS.get(weight);
            if (v == null) { v = "'wght' " + weight; FONT_VARIATIONS.put(weight, v); }
            t.setFontVariationSettings(v);
        }
    }

    /** fonte moderna (Outfit, a mesma do celular); cada peso é criado uma vez (antes cada texto de cada cartão lia e criava a fonte de novo) */
    static android.graphics.Typeface font(Context c, int weight) {
        android.graphics.Typeface cached = FONTS.get(weight);
        if (cached != null) return cached;
        android.graphics.Typeface made;
        try {
            android.graphics.Typeface t = androidx.core.content.res.ResourcesCompat.getFont(c, io.github.gabrielxyz404.gabiflix.R.font.outfit);
            if (t == null) return android.graphics.Typeface.DEFAULT_BOLD;
            if (android.os.Build.VERSION.SDK_INT >= 28) made = android.graphics.Typeface.create(t, weight, false);
            else made = android.graphics.Typeface.create(t, weight >= 700 ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        } catch (Exception e) { return weight >= 700 ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT; }
        FONTS.put(weight, made);
        return made;
    }

    private void onAccount() {
        if (!Conta.loggedIn(this)) { startActivity(new Intent(this, TvLoginActivity.class)); return; }
        final boolean rateOn = io.github.gabrielxyz404.gabiflix.PlayerActivity.readMatchRate(this);
        sheet(Conta.email(this), "", new String[]{"Ajustar a TV ao filme: " + (rateOn ? "ligado" : "desligado"), "Sair da conta", "Fechar"},
                new Runnable[]{() -> {   // o interruptor da cadência (a TV passa para os 24 Hz do filme enquanto ele carrega); ligado por omissão
                    io.github.gabrielxyz404.gabiflix.PlayerActivity.storeMatchRate(this, !rateOn);
                    android.widget.Toast.makeText(this, !rateOn ? "A TV vai ajustar-se ao filme" : "A TV deixa de se ajustar ao filme", android.widget.Toast.LENGTH_SHORT).show();
                }, this::confirmLogout, null}, 0);
    }

    /**
     * Sem conta não há fontes nem "Continuar a ver", e voltar a entrar exige escrever o e-mail e a palavra-passe com o comando: um OK sem querer não pode acabar a
     * sessão. Segunda folha, com o foco em "Cancelar".
     */
    private void confirmLogout() {
        if (!alive()) return;
        sheet("Sair da conta?", "Vai ser preciso o e-mail e a palavra-passe para voltar a entrar.", new String[]{"Cancelar", "Sair"},
                new Runnable[]{null, () -> { Conta.logout(this); loadContinue(); }}, 0);
    }

    /**
     * Folha de opções sem pôster, com o mesmo desenho do TvSheet (fundo escurecido, cartão arredondado, botões em pílula, entrada com um pequeno zoom), no lugar
     * da caixa cinzenta do sistema. Voltar fecha. {@code focus} é o botão que fica selecionado.
     */
    private void sheet(String title, String subtitle, String[] labels, Runnable[] actions, int focus) {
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
        card.addView(t);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView st = Ui.text(this, subtitle, 15, false, Ui.MUTED);
            outfit(st, 400);
            st.setPadding(0, Ui.dp(this, 6), 0, 0);
            card.addView(st);
        }
        card.addView(Ui.space(this, 1, 18));
        final TextView[] btn = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final Runnable act = actions[i];
            TextView b = Ui.pill(this, labels[i]);
            outfit(b, 600);
            b.setOnClickListener(v -> { d.dismiss(); if (act != null) act.run(); });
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
