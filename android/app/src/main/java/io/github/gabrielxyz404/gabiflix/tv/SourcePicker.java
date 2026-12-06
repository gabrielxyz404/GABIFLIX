package io.github.gabrielxyz404.gabiflix.tv;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Janela de fontes da TV, desenho "Fontes 2 · Cartões por qualidade" (1920x1080): em cima o título e o botão "Tocar a melhor"; por baixo uma fila
 * horizontal de cartões por qualidade (4K, 1080p, 720p e "Outras"; grupos vazios não aparecem). Cada cartão: selo do serviço (Real-Debrid / TorBox) e
 * addon, se está pronto, o que mais pesa (HDR, áudio, legendas PT) e origem + tamanho. Esquerda/direita dentro da fila, cima/baixo entre filas
 * (e cima da primeira fila vai ao botão). As fontes chegam aos poucos (um addon de cada vez): cada uma entra no grupo certo por diferença de listas,
 * sem recriar os cartões, por isso o foco não salta. Torrents sem Real-Debrid/TorBox (sem link direto) não aparecem: não tocam.
 */
final class SourcePicker {

    interface OnPick { void pick(Stremio.Source s); }

    private static final int GAP_ROW = 18;

    private final Activity a;
    private final Dialog d;
    private final float S;
    private final OnPick onPick;
    private final ImageView bg;
    private final LinearLayout titleRow;
    private final TextView titleTv, subTv, head;
    private final TvDetailActivity.Act bestBtn;
    private final RecyclerView groupsRv;
    private final GroupAdapter groupAdapter = new GroupAdapter();
    private final RecyclerView.RecycledViewPool cardPool = new RecyclerView.RecycledViewPool();
    private final Map<Stremio.Source, SourceItem> parsed = new HashMap<>();
    private SourceItem bestItem;
    private boolean focusedOnce;

    /** um grupo de qualidade já ordenado */
    private static final class Group {
        final int rank;           // 4, 3, 2, 0 (outras)
        final List<SourceItem> items;
        Group(int rank, List<SourceItem> items) { this.rank = rank; this.items = items; }
        String label() { return SourceItem.groupOf(rank); }
    }

    private int u(float v) { return Math.round(v * S); }

    /** EXPERIÊNCIA DE FLUIDEZ (temporária): variantes lidas de files/pv.txt */
    static int V;
    static void readVariant(Context c) {
        V = 0;
        try {
            Process pr = Runtime.getRuntime().exec(new String[]{"getprop", "debug.gf.pv"});
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(pr.getInputStream()));
            String l = r.readLine(); r.close();
            if (l != null && !l.trim().isEmpty()) V = Integer.parseInt(l.trim());
        } catch (Throwable ignored) {}
    }

    SourcePicker(Activity a, String title, OnPick onPick) {
        this.a = a;
        this.onPick = onPick;
        readVariant(a);
        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        S = Math.max(0.3f, Math.min(dm.widthPixels / 1920f, dm.heightPixels / 1080f));
        d = new Dialog(a, (V & 8192) != 0 ? android.R.style.Theme_Black_NoTitleBar_Fullscreen : android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);

        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(0xFF0B0B0F);
        bg = new ImageView(a);
        bg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        bg.setAlpha(0.55f);
        if ((V & 4) == 0) root.addView(bg, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, u(420)));
        View shade = new View(a);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x991A1A22, 0xFF0B0B0F}));
        if ((V & 4) == 0) root.addView(shade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, u(367)));

        // cabeçalho: "ESCOLHER FONTE" + título e ano/duração à esquerda; "Tocar a melhor" à direita
        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.BOTTOM);
        LinearLayout left = new LinearLayout(a);
        left.setOrientation(LinearLayout.VERTICAL);
        TextView kicker = px(a, "ESCOLHER FONTE", 18, 0xFFE7C07A, 700);
        kicker.setLetterSpacing(0.17f);
        left.addView(kicker);
        titleRow = new LinearLayout(a);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setBaselineAligned(true);
        titleTv = px(a, title, 64, 0xFFF4F4F6, 800);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setLetterSpacing(-0.03f);
        titleRow.addView(titleTv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        subTv = px(a, "", 34, 0xFF8A8A96, 500);
        subTv.setSingleLine(true);
        subTv.setPadding(u(18), 0, 0, 0);
        titleRow.addView(subTv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.topMargin = u(8);
        left.addView(titleRow, tl);
        header.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        bestBtn = new TvDetailActivity.Act(a, S, "M7 4l13 8-13 8z", 0xFFE2323A);
        bestBtn.setIconFilled(true);   // como no desenho: triângulo cheio
        bestBtn.setText("Tocar a melhor");
        bestBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 21 * S);
        TvHomeActivity.outfit(bestBtn, 700);
        StateListDrawable bs = new StateListDrawable();
        bs.addState(new int[]{android.R.attr.state_focused}, Ui.round(0xFFF4F4F6, u(30)));
        bs.addState(new int[]{}, Ui.round(0xFFE2323A, u(30)));
        bestBtn.setBackground(bs);
        bestBtn.setOnClickListener(v -> { if (bestItem != null) { d.dismiss(); onPick.pick(bestItem.src); } });
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, u(60));
        bl.leftMargin = u(24);
        header.addView(bestBtn, bl);
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        hl.leftMargin = u(90); hl.rightMargin = u(90); hl.topMargin = u(70);
        root.addView(header, hl);

        head = px(a, "A procurar fontes…", 24, 0xFF8A8A96, 500);
        FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        ml.leftMargin = u(90); ml.topMargin = u(280);
        root.addView(head, ml);

        groupsRv = PosterAdapter.list(a);
        if ((V & 512) == 0) groupsRv.setClipChildren(false);
        PosterAdapter.Linear lm = new PosterAdapter.Linear(a, RecyclerView.VERTICAL);
        lm.smooth = (V & 8) == 0;
        groupsRv.setLayoutManager(lm);
        groupsRv.setPadding(u(90), u(4), 0, u(80));
        groupsRv.setAdapter(groupAdapter);
        if ((V & 32) == 0) PosterAdapter.armExtra(groupsRv, lm, u(400));
        FrameLayout.LayoutParams gl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        gl.topMargin = u(246);
        root.addView(groupsRv, gl);
        d.setContentView(root);
        if ((V & 262144) != 0) {   // experiência: janela mínima (um só botão focável)
            FrameLayout r2 = new FrameLayout(a);
            r2.setBackgroundColor((V & 524288) != 0 ? 0xCC000000 : (V & 1048576) != 0 ? 0x00000000 : 0xFF0B0B0F);
            if ((V & 1048576) != 0) d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF0B0B0F));
            TextView only = new TextView(a); only.setText("x"); only.setFocusable(true); only.setBackgroundColor(0xFF17171F);
            r2.addView(only, new FrameLayout.LayoutParams(u(300), u(100)));
            d.setContentView(r2);
        }

        // cima da primeira fila -> botão; baixo do botão -> primeira fila (o resto é a procura de foco normal)
        if ((V & 4194304) == 0) d.setOnKeyListener((dlg, code, ev) -> {
            if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
            View f = d.getCurrentFocus();
            if (code == KeyEvent.KEYCODE_DPAD_UP && f instanceof Card && groupOfCard(f) == 0) { bestBtn.requestFocus(); return true; }
            if (code == KeyEvent.KEYCODE_DPAD_DOWN && f == bestBtn) { focusFirstSource(); return true; }
            return false;
        });
    }

    /** ano/duração ao lado do título e a imagem do filme (desfocada) em cima; ambos opcionais */
    void setInfo(String sub, String backdropUrl) {
        subTv.setText(sub == null ? "" : sub);
        subTv.setVisibility(sub == null || sub.isEmpty() ? View.GONE : View.VISIBLE);
        // decodificada pequena e esticada: sai desfocada, sem pagar um filtro de desfoque (o Fire TV Stick não tem folga)
        if ((V & 2097152) == 0 && backdropUrl != null && !backdropUrl.isEmpty()) Ui.imageSized(bg, backdropUrl, 192, 84, "fontes-fundo");
    }

    void show() { d.show(); }
    void dismiss() { if (d.isShowing()) d.dismiss(); }
    void onDismiss(Runnable r) { d.setOnDismissListener(x -> r.run()); }

    private TextView px(Context c, String s, float px, int color, int weight) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px * S);
        t.setIncludeFontPadding(false);
        TvHomeActivity.outfit(t, weight);
        return t;
    }

    /** a posição do grupo (fila) a que este cartão pertence */
    private int groupOfCard(View card) {
        View rv = (View) card.getParent();
        View row = rv == null ? null : (View) rv.getParent();
        return row == null ? -1 : groupsRv.getChildAdapterPosition(row);
    }

    // ---------- fontes que chegam ----------

    /** chegaram mais fontes (os addons respondem um a um) */
    void update(List<Stremio.Source> all, boolean finished) {
        try { doUpdate(all, finished); }
        catch (Exception e) { head.setText("Erro ao mostrar as fontes: " + e); head.setVisibility(View.VISIBLE); }
    }

    private void doUpdate(List<Stremio.Source> all, boolean finished) {
        List<SourceItem> items = new ArrayList<>();
        for (Stremio.Source s : all) {
            if (s.torrent || s.url == null) continue;   // sem Real-Debrid/TorBox não toca
            SourceItem it = parsed.get(s);
            if (it == null) parsed.put(s, it = SourceItem.parse(s));
            items.add(it);
        }
        bestItem = SourceItem.best(items);
        int[] ranks = {4, 3, 2, 0};
        List<Group> next = new ArrayList<>();
        for (int r : ranks) {
            List<SourceItem> l = new ArrayList<>();
            for (SourceItem it : items) if (SourceItem.groupRank(it.qRank) == r) l.add(it);
            if (l.isEmpty()) continue;
            java.util.Collections.sort(l, (x, y) -> SourceItem.compareBest(y, x));   // melhor primeiro; estável: a ordem do addon mantém-se nos empates
            next.add(new Group(r, l));
        }
        if (items.isEmpty()) head.setText(finished ? "Nenhuma fonte disponível. Verifica o Real-Debrid/TorBox nos addons." : "A procurar fontes…");
        head.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        if (groupsRv.isComputingLayout()) groupsRv.post(() -> groupAdapter.set(next)); else groupAdapter.set(next);
        if (!focusedOnce && !items.isEmpty()) { focusedOnce = true; focusFirstSource(); }
    }

    private void focusFirstSource() { focusFirst(0); }

    private void focusFirst(int tries) {
        groupsRv.post(() -> {
            RecyclerView.ViewHolder h = groupsRv.findViewHolderForAdapterPosition(0);
            if (h instanceof GroupAdapter.GH) {
                RecyclerView.ViewHolder c = ((GroupAdapter.GH) h).rv.findViewHolderForAdapterPosition(0);
                if (c != null) { c.itemView.requestFocus(); return; }
            }
            if (tries < 8) groupsRv.postDelayed(() -> focusFirst(tries + 1), 60);
        });
    }

    // ---------- filas (uma por qualidade) ----------

    private final class GroupAdapter extends RecyclerView.Adapter<GroupAdapter.GH> {
        List<Group> groups = new ArrayList<>();

        void set(List<Group> next) {
            final List<Group> old = groups;
            DiffUtil.DiffResult r = DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override public int getOldListSize() { return old.size(); }
                @Override public int getNewListSize() { return next.size(); }
                @Override public boolean areItemsTheSame(int o, int n) { return old.get(o).rank == next.get(n).rank; }
                @Override public boolean areContentsTheSame(int o, int n) { return sameSources(old.get(o).items, next.get(n).items); }
            });
            groups = next;
            r.dispatchUpdatesTo(this);
        }

        final class GH extends RecyclerView.ViewHolder {
            final TextView label, count; final RecyclerView rv; final CardAdapter cards;
            GH(View v, TextView l, TextView c, RecyclerView r, CardAdapter ca) { super(v); label = l; count = c; rv = r; cards = ca; }
        }

        @NonNull @Override
        public GH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context c = parent.getContext();
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setClipChildren(false);
            row.setClipToPadding(false);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = u(GAP_ROW);
            row.setLayoutParams(lp);
            LinearLayout hd = new LinearLayout(c);
            hd.setOrientation(LinearLayout.HORIZONTAL);
            TextView label = px(c, "", 30, 0xFFF4F4F6, 700);
            TextView count = px(c, "", 18, 0xFF8A8A96, 500);
            count.setPadding(u(14), 0, 0, 0);
            hd.addView(label);
            hd.addView(count);
            row.addView(hd);
            RecyclerView rv = PosterAdapter.list(c);
            if ((V & 512) == 0) rv.setClipChildren(false);
            rv.setRecycledViewPool(cardPool);
            PosterAdapter.Linear lm = new PosterAdapter.Linear(c, RecyclerView.HORIZONTAL);
            lm.smooth = (V & 16) == 0;
            rv.setLayoutManager(lm);
            rv.setPadding(0, u(16), u(90), u(16));
            CardAdapter ca = new CardAdapter();
            rv.setAdapter(ca);
            if ((V & 32) == 0) PosterAdapter.armExtra(rv, lm, u(420));
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, u(168 + 32));
            row.addView(rv, rl);
            return new GH(row, label, count, rv, ca);
        }

        @Override
        public void onBindViewHolder(@NonNull GH h, int position) {
            Group g = groups.get(position);
            h.label.setText(g.label());
            h.label.setTextColor(g.rank == 4 ? 0xFFE7C07A : g.rank == 3 ? 0xFFF4F4F6 : 0xFFA1A1AA);
            int n = g.items.size();
            h.count.setText(n == 1 ? "1 fonte" : n + " fontes");
            h.cards.submit(g.items);
        }

        @Override public int getItemCount() { return groups.size(); }
    }

    private static boolean sameSources(List<SourceItem> x, List<SourceItem> y) {
        if (x.size() != y.size()) return false;
        for (int i = 0; i < x.size(); i++) if (x.get(i).src != y.get(i).src) return false;
        return true;
    }

    // ---------- cartões ----------

    private final class CardAdapter extends RecyclerView.Adapter<CardAdapter.CH> {
        List<SourceItem> items = new ArrayList<>();

        void submit(List<SourceItem> next) {
            if (sameSources(items, next)) { items = next; return; }
            final List<SourceItem> old = items;
            DiffUtil.DiffResult r = DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override public int getOldListSize() { return old.size(); }
                @Override public int getNewListSize() { return next.size(); }
                @Override public boolean areItemsTheSame(int o, int n) { return old.get(o).src == next.get(n).src; }
                @Override public boolean areContentsTheSame(int o, int n) { return true; }
            });
            items = next;
            r.dispatchUpdatesTo(this);
        }

        final class CH extends RecyclerView.ViewHolder {
            final Card card;
            CH(Card c) { super(c); card = c; }
        }

        @NonNull @Override
        public CH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Card c = new Card(parent.getContext());
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(u(400), u(168));
            lp.rightMargin = u(20);
            c.setLayoutParams(lp);
            CH h = new CH(c);
            c.setOnClickListener(v -> {
                int p = h.getBindingAdapterPosition();
                if (p >= 0 && p < items.size()) { d.dismiss(); onPick.pick(items.get(p).src); }
            });
            return h;
        }

        @Override
        public void onBindViewHolder(@NonNull CH h, int position) { h.card.bind(items.get(position)); }

        @Override public int getItemCount() { return items.size(); }
    }

    /** o cartão 400x168: claro e com contorno quando focado (texto escuro), escuro quando não */
    private final class Card extends LinearLayout {
        TextView badge, addon, state, kind, meta;
        private boolean cached;
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rr = new RectF();

        Card(Context c) {
            super(c);
            setOrientation(VERTICAL);
            setClipChildren(false);
            setPadding(u(24), u(20), u(24), u(20));
            setFocusable(true);
            setClickable(true);
            if (android.os.Build.VERSION.SDK_INT >= 26) setDefaultFocusHighlightEnabled(false);   // sem o realce claro do sistema por cima
            GradientDrawable off = Ui.round(0xFF17171F, u(20));
            if ((V & 64) == 0) off.setStroke(Math.max(1, u(1)), 0x1AFFFFFF);
            GradientDrawable on = Ui.round(0xFFF4F4F6, u(20));
            if ((V & 64) == 0) on.setStroke(Math.max(1, u(1)), 0x1AFFFFFF);
            StateListDrawable sd = new StateListDrawable();
            sd.addState(new int[]{android.R.attr.state_focused}, on);
            sd.addState(new int[]{}, off);
            setBackground((V & 4096) != 0 ? new android.graphics.drawable.ColorDrawable(0xFF17171F) : sd);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(Math.max(2, u(4)));
            ring.setColor(0xFFFFFFFF);
            if ((V & 65536) != 0) { badge = addon = state = kind = meta = new TextView(c); return; }

            LinearLayout top = new LinearLayout(c);
            top.setOrientation(HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            badge = px(c, "", 14, 0xFF000000, 700);
            badge.setPadding(u(12), u(4), u(12), u(4));
            badge.setSingleLine(true);
            top.addView(badge);
            addon = px(c, "", 17, 0xFFF4F4F6, 700);
            addon.setSingleLine(true);
            addon.setEllipsize(TextUtils.TruncateAt.END);
            addon.setPadding(u(10), 0, u(8), 0);
            top.addView(addon, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            state = px(c, "", 17, 0xFF4ADE80, 700);
            state.setSingleLine(true);
            top.addView(state);
            addView(top, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            addView(new View(c), new LayoutParams(1, 0, 1f));
            kind = px(c, "", 27, 0xFFF4F4F6, 700);
            kind.setSingleLine(true);
            kind.setEllipsize(TextUtils.TruncateAt.END);
            addView(kind, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            addView(new View(c), new LayoutParams(1, 0, 1f));
            meta = px(c, "", 17, 0xFFF4F4F6, 500);
            meta.setSingleLine(true);
            meta.setEllipsize(TextUtils.TruncateAt.END);
            meta.setAlpha(0.75f);
            addView(meta, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        void bind(SourceItem it) {
            if ((V & 65536) != 0) return;
            cached = it.cached;
            if ((V & 128) != 0) { badge.setVisibility(View.GONE); addon.setVisibility(View.GONE); state.setVisibility(View.GONE); kind.setVisibility(View.GONE); meta.setVisibility(View.GONE); return; }
            String svc = SourceItem.serviceName(it.service);
            if (svc.isEmpty()) badge.setVisibility(View.GONE);
            else {
                badge.setVisibility(View.VISIBLE);
                badge.setText(svc);
                boolean tb = it.service.equals("TB");
                int bgc = tb ? 0xFFA7F3D0 : it.service.equals("RD") ? 0xFFFDE68A : 0xFFE4E4E7;
                badge.setTextColor(tb ? 0xFF064E3B : it.service.equals("RD") ? 0xFF713F12 : 0xFF27272A);
                badge.setBackground(Ui.round(bgc, u(8)));
            }
            addon.setText(it.src.addon == null ? "" : it.src.addon);
            addon.setPadding(svc.isEmpty() ? 0 : u(10), 0, u(8), 0);
            state.setText(it.stateLabel());
            kind.setText(it.kindLine());
            meta.setText(it.metaLine());
            paintFocus(isFocused(), false);
        }

        @Override
        protected void onFocusChanged(boolean gained, int direction, android.graphics.Rect prev) {
            super.onFocusChanged(gained, direction, prev);
            if ((V & 131072) == 0) paintFocus(gained, true);
        }

        private void paintFocus(boolean on, boolean animate) {
            if ((V & 256) != 0) return;
            int fg = on ? 0xFF0B0B0F : 0xFFF4F4F6;
            if ((V & 33554432) == 0) {
                addon.setTextColor(fg); kind.setTextColor(fg); meta.setTextColor(fg);
                state.setTextColor(cached ? (on ? 0xFF16A34A : 0xFF4ADE80) : (on ? 0xFF6B6B78 : 0xFFA1A1AA));
            }
            float sc = on ? 1.05f : 1f;
            if (animate && (V & 16777216) == 0) {
                if ((V & 67108864) != 0) { setLayerType(View.LAYER_TYPE_HARDWARE, null); animate().scaleX(sc).scaleY(sc).setDuration(110).withEndAction(() -> setLayerType(View.LAYER_TYPE_NONE, null)).start(); }
                else animate().scaleX(sc).scaleY(sc).setDuration(110).start();
            }
            else if (animate) { setScaleX(sc); setScaleY(sc); }
            else { animate().cancel(); setScaleX(sc); setScaleY(sc); }
            invalidate();
        }

        @Override
        protected void dispatchDraw(Canvas c) {
            super.dispatchDraw(c);
            if (isFocused() && (V & 2) == 0) {   // contorno branco afastado 5 do cartão (desenhado por fora: a lista não corta os filhos)
                float o = u(5) + ring.getStrokeWidth() / 2f, r = u(20) + u(5);
                rr.set(-o, -o, getWidth() + o, getHeight() + o);
                c.drawRoundRect(rr, r, r, ring);
            }
        }
    }
}
