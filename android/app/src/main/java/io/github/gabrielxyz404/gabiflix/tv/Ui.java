package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.DecodeFormat;

import org.json.JSONObject;

/** Visual da TV: simples e leve. O item selecionado ganha só uma borda branca. */
final class Ui {
    private Ui() {}

    static final int BG = 0xFF000000;
    /** «Fundo preto puro» (Início, folha da conta): é do ecrã desta TV, não do perfil */
    static boolean amoled(android.content.Context c) { return c.getSharedPreferences("gf-tv-ui", android.content.Context.MODE_PRIVATE).getBoolean("amoled", false); }
    static void setAmoled(android.content.Context c, boolean on) { c.getSharedPreferences("gf-tv-ui", android.content.Context.MODE_PRIVATE).edit().putBoolean("amoled", on).apply(); }
    /** a cor de fundo de um ecrã: preto se a opção está ligada */
    static int bg(android.content.Context c, int normal) { return amoled(c) ? 0xFF000000 : normal; }
    static final int CARD = 0xFF17171A;
    static final int TEXT = 0xFFFFFFFF;
    static final int MUTED = 0xB3FFFFFF;

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    /** zona segura de overscan (5 % de cada lado): margem horizontal em px do ecrã (96 px a 1080p) */
    static int safeX(Context c) { return Math.round(c.getResources().getDisplayMetrics().widthPixels * 0.05f); }
    /** zona segura de overscan: margem vertical em px (54 px a 1080p) */
    static int safeY(Context c) { return Math.round(c.getResources().getDisplayMetrics().heightPixels * 0.05f); }

    /** piso de leitura a 3 m: rótulos de pelo menos 24 px a 1080p (a escala segue a altura do ecrã, por isso vale com qualquer densidade) */
    static float labelFloorPx(Context c) { return 24f * c.getResources().getDisplayMetrics().heightPixels / 1080f; }
    /** corpo de texto: pelo menos 28 px a 1080p */
    static float bodyFloorPx(Context c) { return 28f * c.getResources().getDisplayMetrics().heightPixels / 1080f; }

    /** tamanho em px de um valor em sp, nunca abaixo do piso dos rótulos */
    static float spFloored(Context c, float sp) {
        return Math.max(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, c.getResources().getDisplayMetrics()), labelFloorPx(c));
    }

    static TextView text(Context c, String s, float sp, boolean bold, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, spFloored(c, sp));
        t.setTypeface(inter(c, bold));
        t.setIncludeFontPadding(false);
        return t;
    }

    static GradientDrawable round(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    /** borda branca só quando selecionado (desenhada por cima do conteúdo) */
    static Drawable focusRing(Context c, float radiusDp) {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable on = new GradientDrawable();
        on.setColor(Color.TRANSPARENT);
        on.setCornerRadius(dp(c, radiusDp));
        on.setStroke(dp(c, 3), Color.WHITE);
        s.addState(new int[]{android.R.attr.state_focused}, on);
        s.addState(new int[]{}, new GradientDrawable());
        return s;
    }

    /** realce: anel na cor (e um halo mais claro por dentro), só quando selecionado */
    static Drawable focusRing(Context c, float radiusDp, int color) {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable halo = new GradientDrawable(); halo.setColor(Color.TRANSPARENT); halo.setCornerRadius(dp(c, radiusDp)); halo.setStroke(dp(c, 7), (color & 0x00FFFFFF) | 0x4D000000);
        GradientDrawable ring = new GradientDrawable(); ring.setColor(Color.TRANSPARENT); ring.setCornerRadius(dp(c, radiusDp)); ring.setStroke(dp(c, 3), color);
        s.addState(new int[]{android.R.attr.state_focused}, new android.graphics.drawable.LayerDrawable(new Drawable[]{halo, ring}));
        s.addState(new int[]{}, new GradientDrawable());
        return s;
    }

    /** foco dos cartões de serviço: só o aro branco (sem halo colorido) */
    static Drawable focusRingGlow(Context c, float radiusDp, int brand) {
        // só o aro branco (o foco do comando); a cor do serviço fica toda por dentro do mosaico, sem halo por fora
        StateListDrawable s = new StateListDrawable();
        GradientDrawable ring = new GradientDrawable(); ring.setColor(Color.TRANSPARENT); ring.setCornerRadius(dp(c, radiusDp)); ring.setStroke(dp(c, 3), Color.WHITE);
        s.addState(new int[]{android.R.attr.state_focused}, ring);
        s.addState(new int[]{}, new GradientDrawable());
        return s;
    }

    private static int mix(int brand, int base, float f) {
        int r = Math.round(Color.red(brand) * f + Color.red(base) * (1 - f)), g = Math.round(Color.green(brand) * f + Color.green(base) * (1 - f)), b = Math.round(Color.blue(brand) * f + Color.blue(base) * (1 - f));
        return Color.rgb(r, g, b);
    }

    /** vidro tingido na cor do serviço: película da cor (degradê vertical), cor forte a subir de baixo, reflexo claro em cima e aro na cor; só gradientes desenhados uma vez, sem desfoque */
    static Drawable glassTile(Context c, float radiusDp, int brand) {
        float r = dp(c, radiusDp);
        int dark = 0xFF0D0E14;
        GradientDrawable film = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{mix(brand, dark, 0.26f), mix(brand, dark, 0.12f)});
        film.setCornerRadius(r);
        GradientDrawable tint = new GradientDrawable();
        tint.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        tint.setGradientCenter(0.5f, 1.12f);
        tint.setGradientRadius(dp(c, 84));
        tint.setColors(new int[]{(brand & 0x00FFFFFF) | 0xC7000000, 0x00000000});
        tint.setCornerRadius(r);
        GradientDrawable shine = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x33FFFFFF, 0x08FFFFFF, 0x00FFFFFF});
        shine.setCornerRadius(r);
        GradientDrawable edge = new GradientDrawable();
        edge.setColor(Color.TRANSPARENT); edge.setCornerRadius(r); edge.setStroke(Math.max(1, dp(c, 1)), mix(brand, 0xFFFFFFFF, 0.52f) & 0x00FFFFFF | 0xB0000000);
        return new BakedDrawable(new android.graphics.drawable.LayerDrawable(new Drawable[]{film, tint, shine, edge}), "glass-" + Integer.toHexString(brand) + "-" + radiusDp);
    }

    /** desenha uma vez o drawable (vários degradês) para um bitmap do tamanho do cartão e depois só põe esse bitmap: cada quadro custa uma textura em vez de quatro degradês (o Fire TV e o emulador agradecem) */
    static final class BakedDrawable extends Drawable {
        /** por bytes (não por número): no máximo 3 MB de vidros desenhados (antes, 24 bitmaps ARGB de qualquer tamanho). Tem de ser ARGB: o vidro tem cantos transparentes. */
        private static final android.util.LruCache<String, android.graphics.Bitmap> CACHE = new android.util.LruCache<String, android.graphics.Bitmap>(3 * 1024 * 1024) {
            @Override protected int sizeOf(String k, android.graphics.Bitmap b) { return b.getByteCount(); }
        };
        static void clearCache() { CACHE.evictAll(); }
        private final Drawable src; private final String key; private android.graphics.Bitmap bmp;
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
        BakedDrawable(Drawable src, String key) { this.src = src; this.key = key; }
        @Override protected void onBoundsChange(android.graphics.Rect b) {
            if (b.width() <= 0 || b.height() <= 0) { bmp = null; return; }
            String k = key + "-" + b.width() + "x" + b.height();
            bmp = CACHE.get(k);
            if (bmp == null) {
                try {
                    bmp = android.graphics.Bitmap.createBitmap(b.width(), b.height(), android.graphics.Bitmap.Config.ARGB_8888);
                    src.setBounds(0, 0, b.width(), b.height());
                    src.draw(new android.graphics.Canvas(bmp));
                    CACHE.put(k, bmp);
                } catch (Throwable t) { bmp = null; }   // sem memória: desenha os degradês como antes
            }
        }
        @Override public void draw(android.graphics.Canvas c) {
            if (bmp != null) c.drawBitmap(bmp, null, getBounds(), paint);
            else { src.setBounds(getBounds()); src.draw(c); }
        }
        @Override public void setAlpha(int a) { paint.setAlpha(a); src.setAlpha(a); }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { paint.setColorFilter(f); src.setColorFilter(f); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /** cor de apoio de cada serviço (Globoplay tem degradê: amarelo para laranja) */
    static int accent2(String id, int accent) { return "globoplay".equals(id) ? 0xFFFF6A1F : accent; }

    /** botão de vidro (Ver / Mais informações): escuro translúcido com borda fina; selecionado fica na cor do serviço */
    static TextView glass(Context c, String label, int accent, boolean primary) {
        TextView t = text(c, label, 17, true, Color.WHITE);
        TvHomeActivity.outfit(t, 600);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(c, 24), dp(c, 11), dp(c, 24), dp(c, 11));
        StateListDrawable s = new StateListDrawable();
        GradientDrawable on = round(accent, dp(c, 26)); on.setStroke(dp(c, 2), 0xFFFFFFFF);
        GradientDrawable off = round(primary ? 0x8C1A1A22 : 0x661A1A22, dp(c, 26)); off.setStroke(dp(c, 1), 0x40FFFFFF);
        s.addState(new int[]{android.R.attr.state_focused}, on);
        s.addState(new int[]{}, off);
        t.setBackground(s);
        t.setFocusable(true);
        t.setClickable(true);
        return t;
    }

    // ---------- desenho "Cinema" da página de cada serviço ----------
    static final int INK = 0xFFF4F1EA, NIGHT = 0xFF07070A;   // NIGHT: texto escuro sobre os botões claros

    private static android.graphics.Typeface interMedium, interSemi, interXBold;

    /** Inter (o resto do texto da página): 500 normal, 600 para botões e nomes */
    static android.graphics.Typeface inter(Context c, boolean semi) {
        if (semi ? interSemi == null : interMedium == null) {
            android.graphics.Typeface t = null;
            try { t = androidx.core.content.res.ResourcesCompat.getFont(c, semi ? io.github.gabrielxyz404.gabiflix.R.font.inter_semibold : io.github.gabrielxyz404.gabiflix.R.font.inter_medium); } catch (Exception ignored) {}
            if (t == null) t = semi ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
            if (semi) interSemi = t; else interMedium = t;
        }
        return semi ? interSemi : interMedium;
    }

    /** Inter ExtraBold (800): o título do destaque */
    static android.graphics.Typeface interXBold(Context c) {
        if (interXBold == null) {
            try { interXBold = androidx.core.content.res.ResourcesCompat.getFont(c, io.github.gabrielxyz404.gabiflix.R.font.inter_extrabold); } catch (Exception ignored) {}
            if (interXBold == null) interXBold = Typeface.DEFAULT_BOLD;
        }
        return interXBold;
    }

    /** lê as fontes da página de serviço numa thread de fundo (antes de a página abrir): abrir a página não gasta tempo a decodificá-las */
    static void warmFonts(final Context c) {
        final Context app = c.getApplicationContext();
        new Thread(() -> { try { inter(app, false); inter(app, true); interXBold(app); } catch (Throwable ignored) {} }, "gf-fonts").start();
    }

    /** o tom (muito escuro, com cor) do fundo da página de cada serviço: o mesmo do topo ao fundo, nunca preto */
    static int ambient(String id, int brand) {
        switch (id) {
            case "netflix": return 0xFF1A0709;
            case "disney": return 0xFF07102A;
            case "prime": return 0xFF061A24;
            case "hbo": return 0xFF120A26;
            case "appletv": return 0xFF121214;
            case "paramount": return 0xFF071433;
            case "globoplay": return 0xFF150F04;
            case "cinemateca": return 0xFF140F0A;
            default: {   // os restantes: a cor do serviço, bem escurecida e com pouca saturação
                float[] hsv = new float[3]; Color.colorToHSV(brand, hsv);
                hsv[1] = Math.min(0.75f, Math.max(0.45f, hsv[1])); hsv[2] = 0.15f;
                return Color.HSVToColor(hsv);
            }
        }
    }

    /** aro claro só quando selecionado (cor e espessura à escolha), desenhado por cima do conteúdo */
    static Drawable focusRingSolid(Context c, float radiusDp, float widthDp, int color) {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable ring = new GradientDrawable(); ring.setColor(Color.TRANSPARENT); ring.setCornerRadius(dp(c, radiusDp)); ring.setStroke(dp(c, widthDp), color);
        s.addState(new int[]{android.R.attr.state_focused}, ring);
        s.addState(new int[]{}, new GradientDrawable());
        return s;
    }

    /**
     * botão do destaque: pílula clara (principal) ou de contorno (secundário); selecionado cresce um pouco (só escala: sem desfoque, sem sombra).
     * A cor do texto e o fundo vêm dos estados do desenho; o texto é o rótulo que já existia.
     */
    static TextView cinemaButton(Context c, String label, boolean primary) {
        TextView t = text(c, label, 16, true, primary ? 0xFF0B0B0E : 0xFFFFFFFF);
        t.setTypeface(inter(c, true));
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, primary ? 24 : 20), dp(c, 10), dp(c, primary ? 24 : 20), dp(c, 10));
        StateListDrawable s = new StateListDrawable();
        GradientDrawable on = round(primary ? 0xFFFFFFFF : 0x8C000000, dp(c, 28));
        on.setStroke(dp(c, primary ? 3 : 2), primary ? 0x80FFFFFF : 0xE6FFFFFF);
        GradientDrawable off = round(primary ? 0xF2FFFFFF : 0x66000000, dp(c, 28));   // o secundário: vidro escurecido leve (sem desfoque) para o texto branco se ler sobre qualquer imagem
        s.addState(new int[]{android.R.attr.state_focused}, on);
        s.addState(new int[]{}, off);
        t.setBackground(s);
        t.setFocusable(true);
        t.setClickable(true);
        t.setOnFocusChangeListener((v, has) -> {   // só a escala: sem elevação (a sombra de uma vista elevada refaz-se a cada quadro)
            float sc = has ? 1.06f : 1f;
            v.animate().scaleX(sc).scaleY(sc).setDuration(110).start();
        });
        return t;
    }

    /** botão de texto com fundo sólido (fica mais claro e com borda branca quando selecionado) */
    static TextView button(Context c, String label, int bg, int fg) {
        TextView b = text(c, label, 17, true, fg);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(c, 22), dp(c, 12), dp(c, 22), dp(c, 12));
        StateListDrawable s = new StateListDrawable();
        GradientDrawable on = round(bg, dp(c, 10));
        on.setStroke(dp(c, 3), Color.WHITE);
        s.addState(new int[]{android.R.attr.state_focused}, on);
        s.addState(new int[]{}, round(bg, dp(c, 10)));
        b.setBackground(s);
        b.setFocusable(true);
        b.setClickable(true);
        return b;
    }

    static final int POSTER_W = 106, POSTER_H = 159;
    /** duração do fade-in das imagens que chegam da rede ou do disco */
    static final int FADE_MS = 150;

    /** pôster: imagem com cantos arredondados (feita uma vez e guardada) e nome por baixo se não houver imagem */
    static FrameLayout poster(Context c, int wDp, int hDp) {
        FrameLayout f = new PosterFrame(c);
        f.setLayoutParams(new ViewGroup.MarginLayoutParams(dp(c, wDp), dp(c, hDp)));
        f.setBackground(round(CARD, dp(c, 8)));
        f.setFocusable(true);
        f.setClickable(true);
        f.setForeground(focusRing(c, 8));
        f.setClipToOutline(true); // cantos arredondados pela placa de vídeo (sem recortar cada imagem)
        TextView name = text(c, "", 13, true, MUTED);
        name.setGravity(Gravity.CENTER);
        name.setPadding(dp(c, 8), 0, dp(c, 8), 0);
        name.setMaxLines(3);
        name.setEllipsize(TextUtils.TruncateAt.END);
        f.addView(name, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ImageView img = new ImageView(c);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        f.addView(img, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return f;
    }

    /** a imagem do pôster chegou: o nome por baixo já não se vê (a imagem tapa-o), então deixa de ser desenhado; um único ouvinte para todos os cartões */
    private static final com.bumptech.glide.request.RequestListener<Drawable> POSTER_LISTENER = new com.bumptech.glide.request.RequestListener<Drawable>() {
        @Override public boolean onLoadFailed(com.bumptech.glide.load.engine.GlideException e, Object model, com.bumptech.glide.request.target.Target<Drawable> t, boolean first) { return false; }
        @Override public boolean onResourceReady(Drawable r, Object model, com.bumptech.glide.request.target.Target<Drawable> t, com.bumptech.glide.load.DataSource ds, boolean first) {
            if (t instanceof com.bumptech.glide.request.target.ViewTarget) {
                View v = ((com.bumptech.glide.request.target.ViewTarget<?, ?>) t).getView();
                if (v.getParent() instanceof FrameLayout) {
                    View name = ((FrameLayout) v.getParent()).getChildAt(0);
                    if (name != null && name != v) name.setVisibility(View.INVISIBLE);
                }
                if (TvPerf.on && r instanceof android.graphics.drawable.BitmapDrawable) {
                    android.graphics.Bitmap b = ((android.graphics.drawable.BitmapDrawable) r).getBitmap();
                    ViewGroup.LayoutParams lp = v.getWidth() > 0 ? null : v.getLayoutParams();
                    int vw = v.getWidth() > 0 ? v.getWidth() : (lp != null && lp.width > 0 ? lp.width : ((View) v.getParent()).getLayoutParams().width);
                    int vh = v.getHeight() > 0 ? v.getHeight() : (lp != null && lp.height > 0 ? lp.height : ((View) v.getParent()).getLayoutParams().height);
                    TvPerf.img("poster", b.getWidth(), b.getHeight(), String.valueOf(b.getConfig()), vw, vh);
                }
            }
            return false;
        }
    };

    /** pôster (ou imagem larga no Início): no tamanho exato do cartão desde o primeiro quadro, sem esperar pela medida da vista */
    static void bindPoster(FrameLayout f, JSONObject meta, com.bumptech.glide.RequestManager rm, int wPx, int hPx) {
        TextView name = (TextView) f.getChildAt(0);
        ImageView img = (ImageView) f.getChildAt(1);
        CharSequence old = name.getText();
        String nm = meta.optString("name");
        if (old == null || !nm.contentEquals(old)) { name.setText(nm); f.setContentDescription(nm); }   // o nome por baixo da imagem deixa de se desenhar: o leitor de ecrã lê-o do cartão
        name.setVisibility(View.VISIBLE);
        String url = meta.optString("poster", "");
        if (url.isEmpty()) url = "https://images.metahub.space/poster/medium/" + PosterAdapter.keyOf(meta) + "/img";
        if (rm == null) rm = Glide.with(TvImages.safe(f.getContext()));
        // recuo da capa: a do catálogo (metahub pequena dá 404 em ~35%), depois a média do metahub, depois a do índice local (mesmo código); sem nenhuma, fica o nome e o cartão vai para o fim da pesquisa
        String id = PosterAdapter.keyOf(meta);
        java.util.List<String> chain = new java.util.ArrayList<>(TvImages.sizedChain(url, wPx, false));   // a variante de tamanho certo primeiro (TMDB w342…), o endereço original se ela falhar
        if (id.matches("tt\\d+")) { String med = "https://images.metahub.space/poster/medium/" + id + "/img"; if (!chain.contains(med)) chain.add(med); }
        String ip = LocalSearch.indexPoster(id);
        if (ip != null && !chain.contains(ip)) chain.add(ip);
        com.bumptech.glide.RequestBuilder<Drawable> next = null;
        for (int i = chain.size() - 1; i >= 0; i--) {
            com.bumptech.glide.RequestBuilder<Drawable> r = rm.load(chain.get(i)).diskCacheStrategy(DiskCacheStrategy.ALL)
                    .format(DecodeFormat.PREFER_RGB_565).override(wPx, hPx).centerCrop()
                    .transition(com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(FADE_MS))   // entra com um fade curto sobre o esqueleto (da memória aparece logo, sem fade)
                    .listener(i == chain.size() - 1 ? lastListener(id) : POSTER_LISTENER);
            if (next != null) r = r.error(next);
            next = r;
        }
        next.into(img);
    }

    /** a última capa possível também falhou: guarda o código (a pesquisa põe-no no fim) */
    private static com.bumptech.glide.request.RequestListener<Drawable> lastListener(final String id) {
        return new com.bumptech.glide.request.RequestListener<Drawable>() {
            @Override public boolean onLoadFailed(com.bumptech.glide.load.engine.GlideException e, Object model, com.bumptech.glide.request.target.Target<Drawable> t, boolean first) {
                if (!id.isEmpty()) LocalSearch.posterFailed(id);
                return false;
            }
            @Override public boolean onResourceReady(Drawable r, Object model, com.bumptech.glide.request.target.Target<Drawable> t, com.bumptech.glide.load.DataSource ds, boolean first) {
                return POSTER_LISTENER.onResourceReady(r, model, t, ds, first);
            }
        };
    }

    /**
     * Baixa já (com prioridade baixa, para o disco e a memória do Glide) os primeiros pôsteres de uma fileira que ainda não está na tela:
     * quando o controle desce, as capas já estão lá em vez de aparecerem uma a uma. Mesmas opções do bindPoster, para a memória reconhecer a imagem.
     */
    static void preloadPoster(Context c, JSONObject meta) {
        preloadPoster(c, meta, POSTER_W, POSTER_H);
    }

    /** a mesma, para capas de outro tamanho (as filas da página de serviço) */
    static void preloadPoster(Context c, JSONObject meta, int wDp, int hDp) {
        String url = meta.optString("poster", "");
        if (url.isEmpty()) {
            String id = PosterAdapter.keyOf(meta);
            if (id.isEmpty()) return;
            url = "https://images.metahub.space/poster/medium/" + id + "/img";
        }
        int w = dp(c, wDp), h = dp(c, hDp);
        url = TvImages.sized(url, w, false);   // a mesma variante que o cartão pede (mesma chave na memória)
        Glide.with(TvImages.safe(c)).load(url).diskCacheStrategy(DiskCacheStrategy.ALL)
                .format(DecodeFormat.PREFER_RGB_565).override(w, h).centerCrop()
                .priority(com.bumptech.glide.Priority.LOW)
                .preload(w, h);
    }

    /** aquece o fundo da ficha (prioridade baixa) com as mesmas opções de {@link #imageSized} (variante de tamanho, 565, corte central): mesma chave, a ficha abre da memória */
    static void preloadBackdrop(Context c, String url, int wPx, int hPx) {
        if (url == null || url.isEmpty()) return;
        Glide.with(TvImages.safe(c)).load(TvImages.sized(url, wPx, true)).diskCacheStrategy(DiskCacheStrategy.ALL)
                .format(DecodeFormat.PREFER_RGB_565).override(wPx, hPx).centerCrop()
                .priority(com.bumptech.glide.Priority.LOW)
                .preload(wPx, hPx);
    }

    /** imagem com tamanho fixo (o do espaço que ocupa no ecrã): descodificada nesse tamanho, nunca maior; o corte central é feito na proporção certa mesmo que a vista ainda esteja pequena */
    static void imageSized(ImageView v, String url, int wPx, int hPx) {
        imageSized(v, url, wPx, hPx, "img");
    }

    static void imageSized(ImageView v, String url, int wPx, int hPx, String kind) {
        if (url == null || url.isEmpty()) { Glide.with(TvImages.safe(v.getContext())).clear(v); v.setImageDrawable(null); return; }
        java.util.List<String> chain = TvImages.sizedChain(url, wPx, "backdrop".equals(kind));
        com.bumptech.glide.RequestManager rm = Glide.with(TvImages.safe(v.getContext()));
        com.bumptech.glide.RequestBuilder<Drawable> rb = null;
        for (int i = chain.size() - 1; i >= 0; i--) {   // do recuo (endereço original) para a frente: se a variante de tamanho falhar, vem o original
            com.bumptech.glide.RequestBuilder<Drawable> r = rm.load(chain.get(i)).diskCacheStrategy(DiskCacheStrategy.ALL)
                    .format(DecodeFormat.PREFER_RGB_565).override(wPx, hPx).centerCrop()
                    .transition(com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(FADE_MS));
            if (rb != null) r = r.error(rb);
            rb = r;
        }
        if (TvPerf.on) rb = rb.listener(new com.bumptech.glide.request.RequestListener<Drawable>() {
            @Override public boolean onLoadFailed(com.bumptech.glide.load.engine.GlideException e, Object model, com.bumptech.glide.request.target.Target<Drawable> t, boolean first) { return false; }
            @Override public boolean onResourceReady(Drawable r, Object model, com.bumptech.glide.request.target.Target<Drawable> t, com.bumptech.glide.load.DataSource ds, boolean first) {
                if (r instanceof android.graphics.drawable.BitmapDrawable) {
                    android.graphics.Bitmap b = ((android.graphics.drawable.BitmapDrawable) r).getBitmap();
                    TvPerf.img(kind, b.getWidth(), b.getHeight(), String.valueOf(b.getConfig()), wPx, hPx);
                }
                return false;
            }
        });
        rb.into(v);
    }

    /** botão principal (pílula): branco quando selecionado, cinza transparente quando não */
    static TextView pill(Context c, String label) {
        TextView t = text(c, label, 17, true, Color.WHITE);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(c, 24), dp(c, 11), dp(c, 24), dp(c, 11));
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, round(0xFFFFFFFF, dp(c, 26)));
        s.addState(new int[]{}, round(0x40FFFFFF, dp(c, 26)));
        t.setBackground(s);
        t.setTextColor(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{0xFF000000, 0xFFFFFFFF}));
        t.setFocusable(true);
        t.setClickable(true);
        return t;
    }

    static int parseColor(String s, int def) {
        try { return Color.parseColor(s); } catch (Exception e) { return def; }
    }

    /** mistura a cor do serviço com o fundo escuro (para as barras e o fundo do catálogo) */
    static int tint(int color, float amount) {
        int r = Math.round(Color.red(color) * amount + 11 * (1 - amount));
        int g = Math.round(Color.green(color) * amount + 11 * (1 - amount));
        int b = Math.round(Color.blue(color) * amount + 13 * (1 - amount));
        return Color.rgb(r, g, b);
    }

    static View space(Context c, int wDp, int hDp) {
        View v = new View(c);
        v.setLayoutParams(new ViewGroup.LayoutParams(dp(c, wDp), dp(c, hDp)));
        return v;
    }

    /**
     * Cartaz com a ordem de desenho a escolher: o numeral grande do Top 10 (filho 2) desenha-se ANTES do cartaz (filhos 0 e 1), para o cartaz ficar por cima dele.
     * Antes isto fazia-se com elevação (o que arrasta uma sombra viva refeita a cada quadro); a ordem de desenho não custa nada.
     */
    static final class PosterFrame extends FrameLayout {
        boolean numBehind;
        PosterFrame(Context c) { super(c); }
        void numBehind(boolean b) { numBehind = b; setChildrenDrawingOrderEnabled(b); }
        @Override protected int getChildDrawingOrder(int childCount, int i) {
            if (!numBehind || childCount < 3) return i;
            return i == 0 ? 2 : i <= 2 ? i - 1 : i;
        }
    }

    /** aro claro para quem usa o estado «ativado» (quando o estado «com foco» não chega à vista: um filho do cartaz que não duplica o estado do pai) */
    static Drawable focusRingActivated(Context c, float radiusDp, float widthDp, int color) {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable ring = new GradientDrawable(); ring.setColor(Color.TRANSPARENT); ring.setCornerRadius(dp(c, radiusDp)); ring.setStroke(dp(c, widthDp), color);
        s.addState(new int[]{android.R.attr.state_activated}, ring);
        s.addState(new int[]{}, new GradientDrawable());
        return s;
    }

    /** interruptor desenhado (pista e botão): ligado = verde claro com o botão à direita; desligado = cinzento com o botão à esquerda. Só se desenha ao mudar. */
    static final class Toggle extends View {
        private boolean on;
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF r = new android.graphics.RectF();
        Toggle(Context c, boolean on) { super(c); this.on = on; setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }
        void set(boolean v) { if (on != v) { on = v; invalidate(); } }
        boolean isOn() { return on; }
        @Override protected void onDraw(android.graphics.Canvas c) {
            float w = getWidth(), h = getHeight();
            p.setColor(on ? 0xFF4ADE80 : 0xFF5A5A66);
            r.set(0, 0, w, h);
            c.drawRoundRect(r, h / 2f, h / 2f, p);
            float pad = h * 0.12f, d = h - 2 * pad;
            p.setColor(0xFFFFFFFF);
            float cx = on ? w - pad - d / 2f : pad + d / 2f;
            c.drawCircle(cx, h / 2f, d / 2f, p);
        }
    }

    /** linha com o texto à esquerda e um interruptor à direita; o texto diz o estado («Ligado»/«Desligado») para não depender só da cor */
    static LinearLayout switchRow(Context c, String label, boolean on) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(c, 24), dp(c, 11), dp(c, 20), dp(c, 11));
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, round(0xFFFFFFFF, dp(c, 26)));
        s.addState(new int[]{}, round(0x40FFFFFF, dp(c, 26)));
        row.setBackground(s);
        row.setFocusable(true);
        row.setClickable(true);
        TextView t = text(c, label, 17, true, Color.WHITE);
        t.setTextColor(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{0xFF000000, 0xFFFFFFFF}));
        t.setDuplicateParentStateEnabled(true);   // a cor segue o foco da linha (o texto em si nunca tem foco)
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView st = text(c, on ? Tr.t("Ligado") : Tr.t("Desligado"), 15, true, 0xFFB8B8C2);
        st.setTextColor(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{0xFF3F3F4A, 0xFFB8B8C2}));
        st.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.rightMargin = dp(c, 12);
        row.addView(st, sl);
        row.addView(new Toggle(c, on), new LinearLayout.LayoutParams(dp(c, 48), dp(c, 26)));
        return row;
    }

    /** o estado novo do interruptor de uma linha de {@link #switchRow} */
    static void setSwitchRow(LinearLayout row, boolean on) {
        ((Toggle) row.getChildAt(2)).set(on);
        ((TextView) row.getChildAt(1)).setText(on ? Tr.t("Ligado") : Tr.t("Desligado"));
    }

    /** escala do desenho de 1920x1080 para este ecrã (pela altura): os tamanhos «em px a 1080p» dos desenhos valem com qualquer densidade */
    static float scale(Context c) { return c.getResources().getDisplayMetrics().heightPixels / 1080f; }

    /** px do desenho de 1080p → px deste ecrã */
    static int du(Context c, float designPx) { return Math.round(designPx * scale(c)); }

    /** tamanho em dp equivalente a {@code designPx} (para as listas que recebem dp) */
    static int duDp(Context c, float designPx) { return Math.round(designPx * scale(c) / c.getResources().getDisplayMetrics().density); }

    /** texto em px do desenho de 1080p (com o piso de 24 px) em Inter 500 ({@code semi}: 600) */
    static TextView textPx(Context c, String s, float designPx, boolean semi, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.max(designPx, 24f) * scale(c));
        t.setTypeface(inter(c, semi));
        t.setIncludeFontPadding(false);
        return t;
    }

    /** a linha de 4 px sob o separador ativo: desenhada na base da vista (sem camadas) */
    static final class Underline extends Drawable {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final int h, inset;
        Underline(int color, int h, int inset) { p.setColor(color); this.h = h; this.inset = inset; }
        @Override public void draw(android.graphics.Canvas c) {
            android.graphics.Rect b = getBounds();
            c.drawRoundRect(b.left + inset, b.bottom - h, b.right - inset, b.bottom, h / 2f, h / 2f, p);
        }
        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /**
     * Botão com ícone desenhado + texto (Ver, Mais Tarde): 76 px de altura, texto de 34 px, raio 36.
     * Principal: claro. Secundário: contorno sobre vidro escuro. Com foco ficam os dois claros, com o aro branco e a escala de 1,06 (só transform).
     */
    static final class IconBtn extends LinearLayout {
        private final ServiceIcon icon;
        private final TextView label;
        private String iconId;
        private static final int DARK = 0xFF0B0B0F, LIGHT = 0xFFFFFFFF;

        IconBtn(Context c, String iconId, String text, boolean primary) {
            super(c);
            this.iconId = iconId;
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            int pad = du(c, 32);
            setPadding(pad, 0, pad + du(c, 4), 0);
            icon = new ServiceIcon(c);
            icon.set(iconId, primary ? DARK : LIGHT);
            addView(icon, new LayoutParams(du(c, 30), du(c, 30)));
            label = textPx(c, text, 34, true, primary ? DARK : LIGHT);
            LayoutParams ll = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ll.leftMargin = du(c, 14);
            addView(label, ll);
            final int r = du(c, 38), ring = Math.max(2, du(c, 4)), gap = Math.max(2, du(c, 5));
            GradientDrawable off = round(primary ? 0xFFF4F1EA : 0x73000000, r);
            if (!primary) off.setStroke(Math.max(2, du(c, 2)), 0xB3FFFFFF);
            GradientDrawable outer = new GradientDrawable(); outer.setColor(Color.TRANSPARENT); outer.setCornerRadius(r); outer.setStroke(ring, 0xFFFFFFFF);
            android.graphics.drawable.LayerDrawable on = new android.graphics.drawable.LayerDrawable(new Drawable[]{outer, round(0xFFF4F1EA, r - gap)});
            on.setLayerInset(1, gap + ring / 2, gap + ring / 2, gap + ring / 2, gap + ring / 2);
            StateListDrawable s = new StateListDrawable();
            s.addState(new int[]{android.R.attr.state_focused}, on);
            s.addState(new int[]{}, off);
            setBackground(s);
            setFocusable(true);
            setClickable(true);
            this.primary = primary;
            setMinimumHeight(du(c, 76));
        }
        private final boolean primary;

        @Override protected void onMeasure(int w, int h) {
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(du(getContext(), 76), MeasureSpec.EXACTLY));
        }

        void setLabel(String t) { if (!t.contentEquals(label.getText())) label.setText(t); }
        void setIcon(String id) { if (!id.equals(iconId)) { iconId = id; icon.set(id, isFocused() || primary ? DARK : LIGHT); } }
        CharSequence text() { return label.getText(); }

        @Override protected void onFocusChanged(boolean gain, int dir, android.graphics.Rect prev) {
            super.onFocusChanged(gain, dir, prev);
            int fg = gain || primary ? DARK : LIGHT;
            icon.set(iconId, fg);
            label.setTextColor(fg);
            float sc = gain ? 1.06f : 1f;
            animate().scaleX(sc).scaleY(sc).setDuration(110).start();
        }
    }
}
