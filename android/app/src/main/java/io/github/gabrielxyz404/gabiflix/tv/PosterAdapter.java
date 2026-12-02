package io.github.gabrielxyz404.gabiflix.tv;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Lista de pôsteres (fileira ou grade). Clique abre o título; segurar OK num "Continuar" mostra Remover. */
class PosterAdapter extends RecyclerView.Adapter<PosterAdapter.H> {

    interface LongPress { void on(JSONObject item, int position); }
    /** o foco entrou (has = true) ou saiu de um título */
    interface FocusItem { void on(JSONObject item, int position, boolean has); }

    /** tamanho (dp) do título selecionado quando abre em banner 16:9: maior que os pôsteres vizinhos */
    static final int BANNER_W = 340, BANNER_H = 191;

    final List<JSONObject> items = new ArrayList<>();
    boolean numbered, progress;
    boolean expandable;      // fileiras: o título selecionado abre em banner
    FocusItem onFocusItem;
    /** se definido, o clique chama isto em vez de abrir a página do título */
    interface Opener { void on(JSONObject item); }
    Opener opener;
    LongPress longPress;
    private final int w, h;

    int accent;              // cor do anel de seleção (0 = branco)
    float focusScale;        // 0 = o de sempre
    boolean bigNum;          // numeral grande (Top 10 do modelo Spotlight)
    boolean numGradient;     // numeral cheio com degradê vertical na cor do serviço (modelo 4), em vez de só contorno
    int numColor1, numColor2;
    boolean landscape;       // cartões 16:9 com a imagem larga e o título por cima (modelo 5)
    int glow;                // cor do brilho suave ao redor do selecionado (0 = nenhum)

    PosterAdapter(int wDp, int hDp) { w = wDp; h = hDp; setHasStableIds(false); }

    float scaleFor() { return focusScale > 0 ? focusScale : (expandable ? 1.04f : 1.07f); }

    @Override public int getItemViewType(int position) { return bigNum ? (numGradient ? 2 : 1) : 0; }

    void set(List<JSONObject> list) {
        items.clear();
        if (list != null) items.addAll(list);
        notifyDataSetChanged();
    }

    static final class H extends RecyclerView.ViewHolder {
        final FrameLayout poster;
        final TextView num;
        final View bar, fill;
        FrameLayout banner;
        ImageView bannerImg, logoImg;
        TextView bannerTitle, name;
        TextView label;      // "Continuar a ver": nome do título (e "T1 E3" nas séries) por cima da imagem, acima da linha de progresso
        ImageView img;
        ValueAnimator anim;
        Runnable pending;
        boolean expanded, artDone;
        View glowView;
        PosterAdapter a;     // o adaptador a que está ligado AGORA (o pool de vistas é partilhado entre fileiras)
        H(FrameLayout p, TextView n, View b, View f) { super(p); poster = p; num = n; bar = b; fill = f; }
    }

    @NonNull @Override
    public H onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        Context c = parent.getContext();
        FrameLayout p = Ui.poster(c, w, h);
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(Ui.dp(c, w), Ui.dp(c, h));
        int m = Ui.dp(c, 7);
        lp.setMargins(m, m, m, m);
        p.setLayoutParams(lp);
        TextView num = bigNum ? (numGradient ? new GradientText(c, numColor1, numColor2) : new OutlineText(c, accent != 0 ? accent : 0xFFFFFFFF)) : Ui.text(c, "", landscape ? 13 : 15, true, Ui.TEXT);
        num.setGravity(Gravity.CENTER);
        if (!bigNum) { num.setBackground(Ui.round(landscape && accent != 0 ? accent : 0xE6000000, Ui.dp(c, landscape ? 5 : 6)));
            if (landscape && accent != 0) num.setTextColor(((android.graphics.Color.red(accent) * 299 + android.graphics.Color.green(accent) * 587 + android.graphics.Color.blue(accent) * 114) / 1000 > 150) ? 0xFF000000 : 0xFFFFFFFF); num.setPadding(Ui.dp(c, 8), Ui.dp(c, 4), Ui.dp(c, 8), Ui.dp(c, 4)); }
        FrameLayout.LayoutParams nl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        nl.setMargins(Ui.dp(c, 6), Ui.dp(c, 6), 0, 0);
        if (bigNum) { nl.gravity = Gravity.BOTTOM | Gravity.START; nl.setMargins(0, 0, 0, Ui.dp(c, 2)); }
        p.addView(num, nl);
        View bar = new View(c);
        bar.setBackgroundColor(0x99000000);
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, 5), Gravity.BOTTOM);
        bl.setMargins(Ui.dp(c, 8), 0, Ui.dp(c, 8), Ui.dp(c, 8));
        p.addView(bar, bl);
        View fill = new View(c);
        fill.setBackgroundColor(0xFFE50914);
        FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(0, Ui.dp(c, 5), Gravity.BOTTOM | Gravity.START);
        fl.setMargins(Ui.dp(c, 8), 0, 0, Ui.dp(c, 8));
        p.addView(fill, fl);
        TextView lab = Ui.text(c, "", 11, true, Ui.TEXT);
        TvHomeActivity.outfit(lab, 600);
        lab.setMaxLines(1);
        lab.setEllipsize(android.text.TextUtils.TruncateAt.END);
        lab.setPadding(Ui.dp(c, 8), Ui.dp(c, 16), Ui.dp(c, 8), Ui.dp(c, 16));
        lab.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xE6000000, 0x00000000}));
        lab.setVisibility(View.GONE);
        p.addView(lab, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        if (accent != 0) p.setForeground(Ui.focusRing(c, 8, accent));
        View glowView = p;
        if (bigNum) { // numeral grande ao lado (contornado) ou por trás do pôster (degradê, o pôster cobre parte dele)
            int side = numGradient ? 44 : 62;
            lp.width = Ui.dp(c, w + side);
            p.setLayoutParams(lp);
            p.setBackground(null); p.setClipToOutline(false); p.setForeground(null);
            for (int k = 0; k < 2; k++) {
                FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(k == 1 ? Ui.dp(c, w) : ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
                ml.leftMargin = Ui.dp(c, side);
                p.getChildAt(k).setLayoutParams(ml);
            }
            View im = p.getChildAt(1);
            im.setBackground(Ui.round(Ui.CARD, Ui.dp(c, 8))); im.setClipToOutline(true);
            im.setForeground(Ui.focusRing(c, 8, accent != 0 ? accent : 0xFFFFFFFF)); im.setDuplicateParentStateEnabled(true);
            if (numGradient) im.setElevation(Ui.dp(c, 3)); // o pôster fica por cima do numeral
            glowView = im;
        }
        if (glow != 0 && android.os.Build.VERSION.SDK_INT >= 28) { glowView.setOutlineSpotShadowColor(glow); glowView.setOutlineAmbientShadowColor(glow); }
        H holder = new H(p, num, bar, fill);
        holder.a = this;
        holder.glowView = glowView;
        holder.label = lab;
        holder.name = (TextView) p.getChildAt(0);
        holder.img = (ImageView) p.getChildAt(1);
        // banner (só nas fileiras): imagem horizontal com o logo ou o nome do título embaixo
        FrameLayout banner = new FrameLayout(c);
        banner.setVisibility(View.GONE);
        ImageView bimg = new ImageView(c);
        bimg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        banner.addView(bimg, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        View shade = new View(c);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xD9000000, 0x00000000}));
        banner.addView(shade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, 90), Gravity.BOTTOM));
        TextView bt = Ui.text(c, "", 15, false, Ui.TEXT);
        TvHomeActivity.outfit(bt, 600);
        bt.setMaxLines(2);
        bt.setEllipsize(android.text.TextUtils.TruncateAt.END);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(Ui.dp(c, BANNER_W - 24), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
        tl.setMargins(Ui.dp(c, 12), 0, 0, Ui.dp(c, 12));
        banner.addView(bt, tl);
        ImageView logo = new ImageView(c);
        logo.setAdjustViewBounds(true);
        logo.setScaleType(ImageView.ScaleType.FIT_START);
        FrameLayout.LayoutParams ll = new FrameLayout.LayoutParams(Ui.dp(c, 150), Ui.dp(c, 46), Gravity.BOTTOM | Gravity.START);
        ll.setMargins(Ui.dp(c, 12), 0, 0, Ui.dp(c, 12));
        banner.addView(logo, ll);
        p.addView(banner, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        bimg.setTag(holder);
        holder.banner = banner; holder.bannerImg = bimg; holder.logoImg = logo; holder.bannerTitle = bt;
        p.setOnFocusChangeListener((x, has) -> {
            float sc = has ? holder.a.scaleFor() : 1f;
            x.animate().scaleX(sc).scaleY(sc).setDuration(110).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
            if (holder.a.glow != 0 && holder.glowView != null) holder.glowView.animate().translationZ(has ? Ui.dp(x.getContext(), 18) : 0f).setDuration(140).start();
            int pos = holder.getBindingAdapterPosition();
            if (pos < 0 || pos >= holder.a.items.size()) return;
            if (holder.a.expandable) { holder.a.setExpanded(holder, holder.a.items.get(pos), has); if (has) holder.a.schedulePrefetch(holder.poster, pos); }
            if (holder.a.onFocusItem != null) holder.a.onFocusItem.on(holder.a.items.get(pos), pos, has);
        });
        p.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos < 0 || pos >= holder.a.items.size()) return;
            if (holder.a.opener != null) holder.a.opener.on(holder.a.items.get(pos)); else open((Activity) c, holder.a.items.get(pos));
        });
        // segurar OK (meio segundo) (ou o botão ☰) num "Continuar assistindo": opção de remover
        p.setLongClickable(false);
        final boolean[] held = {false};
        final Runnable[] timer = {null};
        p.setOnKeyListener((v, code, ev) -> {
            int pos = holder.getBindingAdapterPosition();
            boolean can = holder.a.longPress != null && pos >= 0 && pos < holder.a.items.size();
            if (code == android.view.KeyEvent.KEYCODE_MENU) {
                if (can && ev.getAction() == android.view.KeyEvent.ACTION_UP) holder.a.longPress.on(holder.a.items.get(pos), pos);
                return can;
            }
            if (code != android.view.KeyEvent.KEYCODE_DPAD_CENTER && code != android.view.KeyEvent.KEYCODE_ENTER) return false;
            if (ev.getAction() == android.view.KeyEvent.ACTION_DOWN) {
                // alguns controles avisam sozinhos que o botão ficou apertado
                if (can && ev.isLongPress() && !held[0]) {
                    held[0] = true;
                    if (timer[0] != null) { v.removeCallbacks(timer[0]); timer[0] = null; }
                    v.setPressed(false);
                    holder.a.longPress.on(holder.a.items.get(pos), pos);
                    return true;
                }
                if (ev.getRepeatCount() > 0) {
                    // a primeira repetição do controle chega ~0,4 s depois de apertar: já conta como "segurar"
                    if (can && !held[0]) {
                        held[0] = true;
                        if (timer[0] != null) { v.removeCallbacks(timer[0]); timer[0] = null; }
                        v.setPressed(false);
                        holder.a.longPress.on(holder.a.items.get(pos), pos);
                    }
                    return true;
                }
                held[0] = false;
                if (can) {
                    // relógio próprio: exatamente 2 s depois de apertar, se ainda estiver apertado
                    timer[0] = () -> {
                        int p2 = holder.getBindingAdapterPosition();
                        if (holder.a.longPress == null || p2 < 0 || p2 >= holder.a.items.size()) return;
                        held[0] = true;
                        v.setPressed(false);
                        holder.a.longPress.on(holder.a.items.get(p2), p2);
                    };
                    v.postDelayed(timer[0], 450);
                }
                return false;
            }
            if (timer[0] != null) { v.removeCallbacks(timer[0]); timer[0] = null; }
            if (held[0]) { held[0] = false; v.setPressed(false); return true; } // não abre o título
            return false;
        });
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull H holder, int position) {
        JSONObject m = items.get(position);
        resetBanner(holder);
        holder.a = this;
        float sc = holder.poster.hasFocus() ? scaleFor() : 1f; // reaproveitado: tira o realce que ficou
        holder.poster.setScaleX(sc);
        holder.poster.setScaleY(sc);
        if (landscape) Ui.bindLandscape(holder.poster, m, Ui.dp(holder.poster.getContext(), w), Ui.dp(holder.poster.getContext(), h)); else Ui.bindPoster(holder.poster, m);
        if (numbered) { holder.num.setVisibility(View.VISIBLE); holder.num.setText(String.valueOf(position + 1)); }
        else holder.num.setVisibility(View.GONE);
        bindBar(holder, m);
        if (progress) { holder.label.setText(continueLabel(m)); holder.label.setVisibility(View.VISIBLE); }
        else if (landscape) { holder.label.setText(m.optString("name")); holder.label.setVisibility(View.VISIBLE); }
        else holder.label.setVisibility(View.GONE);
        if (expandable && holder.poster.hasFocus()) setExpanded(holder, m, true);
    }

    /** "Nome" nos filmes; "Nome  ·  T2 E5" nas séries (o episódio onde parou vem em state.video_id, no formato tt123:2:5) */
    static String continueLabel(JSONObject m) {
        String n = m.optString("name", "");
        JSONObject st = m.optJSONObject("state");
        String vid = st != null ? st.optString("video_id", "") : "";
        String[] p = vid.isEmpty() || "null".equals(vid) ? new String[0] : vid.split(":");
        if (p.length == 3 && p[1].matches("\\d+") && p[2].matches("\\d+") && !"other".equals(m.optString("type")) && !"movie".equals(m.optString("type")))
            return n + "  ·  T" + p[1] + " E" + p[2];
        return n;
    }

    @Override public int getItemCount() { return items.size(); }

    // ---------- título selecionado abre em banner (estilo Netflix) ----------

    /** volta o título ao formato de pôster, sem animação */
    private void resetBanner(H h) {
        if (h.anim != null) { h.anim.cancel(); h.anim = null; }
        if (h.pending != null) { h.poster.removeCallbacks(h.pending); h.pending = null; }
        if (h.expanded) { // cancela imagens do banner que ainda vinham chegando
            com.bumptech.glide.Glide.with(h.poster.getContext()).clear(h.bannerImg);
            com.bumptech.glide.Glide.with(h.poster.getContext()).clear(h.logoImg);
        }
        h.expanded = false;
        ViewGroup.LayoutParams lp = h.poster.getLayoutParams();
        int base = Ui.dp(h.poster.getContext(), bigNum ? w + (numGradient ? 44 : 62) : w), baseH = Ui.dp(h.poster.getContext(), this.h);
        if (lp.width != base || lp.height != baseH) { lp.width = base; lp.height = baseH; h.poster.setLayoutParams(lp); }
        h.banner.setVisibility(View.GONE);
        h.img.setVisibility(View.VISIBLE);
        h.name.setVisibility(View.VISIBLE);
    }

    private void setExpanded(H h, JSONObject m, boolean on) {
        if (h.expanded == on) return;
        if (!on) {
            resetBanner(h);
            if (numbered) h.num.setVisibility(View.VISIBLE);
            bindBar(h, m);
            return;
        }
        h.expanded = true;
        Context c = h.poster.getContext();
        android.util.Log.i("GFPERF", "banner-open|" + m.optString("name"));
        h.img.setVisibility(View.INVISIBLE);
        h.name.setVisibility(View.INVISIBLE);
        h.num.setVisibility(View.GONE);
        h.bar.setVisibility(View.GONE);
        h.fill.setVisibility(View.GONE);
        h.banner.setVisibility(View.VISIBLE);
        final String bgUrl = TvImages.backdropUrl(m), lgUrl = TvImages.logoUrl(m);
        h.bannerTitle.setText(progress ? continueLabel(m) : m.optString("name"));
        final int wPx = Ui.dp(c, BANNER_W), hPx = Ui.dp(c, BANNER_H);
        // 1) já: o pôster (que já está na tela) esticado e escurecido no lugar do preto, até a imagem larga chegar
        Drawable pd = h.img.getDrawable();
        Drawable.ConstantState cs = pd != null ? pd.getConstantState() : null;
        if (cs != null) {
            Drawable soft = cs.newDrawable().mutate();
            soft.setColorFilter(0x66000000, android.graphics.PorterDuff.Mode.SRC_ATOP);
            h.bannerImg.setImageDrawable(soft);
            android.util.Log.i("GFPERF", "banner-art|" + m.optString("name") + "|placeholder|poster");
        } else h.bannerImg.setImageDrawable(null);
        // 2) logo e imagem larga: primeiro só do que já está em memória/disco (instantâneo); o que falta vem da rede se o foco ficar parado um instante
        h.logoImg.setVisibility(View.GONE);
        h.bannerTitle.setVisibility(View.VISIBLE);
        if (!bgUrl.isEmpty()) loadBanner(h.bannerImg, bgUrl, wPx, hPx, true, m.optString("name"));
        h.pending = () -> {
            if (!h.expanded) return;
            if (!bgUrl.isEmpty() && !h.artDone) loadBanner(h.bannerImg, bgUrl, wPx, hPx, false, m.optString("name"));
            Ui.logo(h.logoImg, h.bannerTitle, lgUrl);
        };
        h.artDone = false;
        h.poster.postDelayed(h.pending, 140);
        ViewGroup.LayoutParams lp = h.poster.getLayoutParams();
        lp.width = wPx;
        lp.height = hPx;
        h.poster.setLayoutParams(lp);
    }

    /** imagem larga no banner; se falhar, fica o pôster esticado (nunca volta ao preto) */
    private void loadBanner(ImageView v, String url, int wPx, int hPx, boolean cacheOnly, String name) {
        com.bumptech.glide.RequestBuilder<Drawable> rb = TvImages.banner(v.getContext(), url, wPx, hPx)
                .transition(com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(180))
                .listener(new com.bumptech.glide.request.RequestListener<Drawable>() {
                    @Override public boolean onLoadFailed(com.bumptech.glide.load.engine.GlideException e, Object model, com.bumptech.glide.request.target.Target<Drawable> t, boolean first) { return true; }
                    @Override public boolean onResourceReady(Drawable r, Object model, com.bumptech.glide.request.target.Target<Drawable> t, com.bumptech.glide.load.DataSource ds, boolean first) {
                        android.util.Log.i("GFPERF", "banner-art|" + name + "|backdrop|" + ds);
                        Object tag = v.getTag();
                        if (tag instanceof H) ((H) tag).artDone = true;
                        return false;
                    }
                });
        if (cacheOnly) rb = rb.onlyRetrieveFromCache(true);
        rb.into(v);
    }

    private Runnable prefetchTask;
    private View prefetchHost;

    /** o foco parou num título: os fundos dos vizinhos (3 de cada lado, os mais próximos primeiro) já vêm para a memória e o disco */
    void schedulePrefetch(View host, int pos) {
        if (prefetchHost != null && prefetchTask != null) prefetchHost.removeCallbacks(prefetchTask);
        final Context c = host.getContext();
        final int wPx = Ui.dp(c, BANNER_W), hPx = Ui.dp(c, BANNER_H);
        prefetchHost = host;
        prefetchTask = () -> {
            for (int d = 1; d <= 3; d++) for (int sgn = 1; sgn >= -1; sgn -= 2) {
                int q = pos + sgn * d;
                if (q >= 0 && q < items.size()) TvImages.preloadBanner(c, items.get(q), wPx, hPx);
            }
        };
        host.postDelayed(prefetchTask, 90);
    }

    /** os primeiros fundos de uma fileira (a fileira apareceu: o primeiro título que ganhar o foco já tem o banner pronto) */
    static void preloadHead(Context c, java.util.List<JSONObject> metas, int n) {
        final int wPx = Ui.dp(c, BANNER_W), hPx = Ui.dp(c, BANNER_H);
        for (int i = 0; i < metas.size() && i < n; i++) TvImages.preloadBanner(c, metas.get(i), wPx, hPx);
    }

    private void bindBar(H holder, JSONObject m) {
        JSONObject st = progress ? m.optJSONObject("state") : null;
        long off = st != null ? st.optLong("timeOffset") : 0, dur = st != null ? st.optLong("duration") : 0;
        if (off > 0 && dur > 0) {
            holder.bar.setVisibility(View.VISIBLE);
            holder.fill.setVisibility(View.VISIBLE);
            int full = Ui.dp(holder.poster.getContext(), w - 16);
            ViewGroup.LayoutParams lp = holder.fill.getLayoutParams();
            lp.width = Math.max(Ui.dp(holder.poster.getContext(), 4), (int) (full * Math.min(1.0, off / (double) dur)));
            holder.fill.setLayoutParams(lp);
        } else {
            holder.bar.setVisibility(View.GONE);
            holder.fill.setVisibility(View.GONE);
        }
    }

    /** abre a página do título; um item do Continuar assistindo leva o episódio onde parou */
    static void open(Activity a, JSONObject m) {
        try {
            JSONObject meta = new JSONObject();
            meta.put("id", m.has("_id") ? m.optString("_id") : m.optString("id"));
            meta.put("type", m.optString("type"));
            meta.put("name", m.optString("name"));
            meta.put("poster", m.optString("poster", ""));
            if (m.has("background")) meta.put("background", m.optString("background"));
            Intent i = new Intent(a, TvDetailActivity.class);
            i.putExtra("meta", meta.toString());
            a.startActivity(i);
        } catch (Exception ignored) {}
    }

    // ---------- listas: rolagem suave ao mudar o foco (leve no Fire TV) ----------

    static final class Linear extends LinearLayoutManager {
        boolean smooth;      // o foco arrasta a lista suavemente em vez de saltar
        boolean suppress;    // a tela está a rolar por conta própria: ignora o pedido do foco
        static boolean hold; // botão do controle mantido premido: salta em vez de deslizar (acompanha o ritmo da repetição)
        int expandPx;        // fileira com banner: o título selecionado vai ficar desta largura, então a vista já o conta inteiro

        Linear(Context c, int orientation) { super(c, orientation, false); setInitialPrefetchItemCount(8); }

        @Override
        public boolean requestChildRectangleOnScreen(@NonNull RecyclerView parent, @NonNull View child, @NonNull Rect rect, boolean immediate, boolean focusedChildVisible) {
            if (suppress) return false;
            if (expandPx > 0 && getOrientation() == HORIZONTAL && rect.right - rect.left < expandPx) {
                rect = new Rect(rect.left, rect.top, rect.left + expandPx, rect.bottom);
            }
            return super.requestChildRectangleOnScreen(parent, child, rect, !smooth || hold, focusedChildVisible);
        }

        /** leva a posição para o topo da lista, deslizando */
        void glideToTop(RecyclerView rv, int position) {
            androidx.recyclerview.widget.LinearSmoothScroller s = new androidx.recyclerview.widget.LinearSmoothScroller(rv.getContext()) {
                @Override protected int getVerticalSnapPreference() { return SNAP_TO_START; }
                @Override protected int getHorizontalSnapPreference() { return SNAP_TO_START; }
                @Override protected float calculateSpeedPerPixel(android.util.DisplayMetrics dm) { return 42f / dm.densityDpi; }
            };
            s.setTargetPosition(position);
            startSmoothScroll(s);
        }
    }

    /** numeral grande só com contorno (sem preenchimento): Top 10 do modelo Spotlight */
    static final class OutlineText extends TextView {
        private final int stroke;
        OutlineText(Context c, int stroke) {
            super(c);
            this.stroke = stroke;
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 84);
            setTypeface(TvHomeActivity.font(c, 800));
            setIncludeFontPadding(false);
            setTextColor(stroke);
        }
        @Override protected void onDraw(android.graphics.Canvas cv) {
            android.text.TextPaint tp = getPaint();
            tp.setStyle(android.graphics.Paint.Style.STROKE);
            tp.setStrokeWidth(Ui.dp(getContext(), 3));
            tp.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            super.onDraw(cv);
            tp.setStyle(android.graphics.Paint.Style.FILL);
        }
    }

    /** numeral cheio com degradê vertical (de cima para baixo) */
    static final class GradientText extends TextView {
        private final int c1, c2;
        GradientText(Context c, int c1, int c2) {
            super(c);
            this.c1 = c1; this.c2 = c2;
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 118);
            setTypeface(TvHomeActivity.font(c, 800));
            setIncludeFontPadding(false);
            setTextColor(0xFFFFFFFF);
        }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            getPaint().setShader(new android.graphics.LinearGradient(0, 0, 0, h, c1, c2, android.graphics.Shader.TileMode.CLAMP));
        }
    }

    static final class Grid extends GridLayoutManager {
        Grid(Context c, int span) { super(c, span); }
        @Override
        public boolean requestChildRectangleOnScreen(@NonNull RecyclerView parent, @NonNull View child, @NonNull Rect rect, boolean immediate, boolean focusedChildVisible) {
            return super.requestChildRectangleOnScreen(parent, child, rect, false, focusedChildVisible);
        }
    }

    static RecyclerView list(Context c) {
        RecyclerView r = new RecyclerView(c);
        r.setItemAnimator(null);
        r.setHasFixedSize(true);
        r.setClipToPadding(false);
        r.setOverScrollMode(View.OVER_SCROLL_NEVER);
        r.setFocusable(false);
        r.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        return r;
    }

    /** quantas colunas cabem na largura da tela */
    static int span(Context c, int wDp, int sidePaddingDp) {
        float widthDp = c.getResources().getDisplayMetrics().widthPixels / c.getResources().getDisplayMetrics().density;
        return Math.max(3, (int) ((widthDp - sidePaddingDp * 2) / (wDp + 14)));
    }
}
