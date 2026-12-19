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

    interface OnPick { void pick(Conta.Source s); }

    private static final int GAP_ROW = 18, CARD_W = 460, CARD_H = 204;

    private final Activity a;
    private final Dialog d;
    private final float S;
    private final OnPick onPick;
    private final ImageView bg;
    private final LinearLayout titleRow;
    private final TextView titleTv, subTv, head;
    private final TvDetailActivity.Act bestBtn;
    private final LinearLayout emptyBox;   // sem fontes: mensagem e «Tentar de novo», no meio da área da lista
    private final TextView emptyBtn;
    private Runnable onRetry;
    private final RecyclerView groupsRv;
    private final GroupAdapter groupAdapter = new GroupAdapter();
    private final RecyclerView.RecycledViewPool cardPool = new RecyclerView.RecycledViewPool();
    private final Map<Conta.Source, SourceItem> parsed = new HashMap<>();
    private SourceItem bestItem;
    private boolean focusedOnce;

    /** um grupo de qualidade já ordenado */
    private static final class Group {
        final int rank;           // 4, G_UPSCALED (4K ampliado), 3, 2, 0 (outras)
        final List<SourceItem> items;
        Group(int rank, List<SourceItem> items) { this.rank = rank; this.items = items; }
        String label() { return SourceItem.groupOf(rank); }
    }

    private int u(float v) { return Math.round(v * S); }

    SourcePicker(Activity a, String title, OnPick onPick) {
        this.a = a;
        this.onPick = onPick;
        SourceItem.setTitle(title);   // desempate por "outra versão"
        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        S = Math.max(0.3f, Math.min(dm.widthPixels / 1920f, dm.heightPixels / 1080f));
        d = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);

        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(0xFF0B0B0F);
        bg = new ImageView(a);
        bg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        bg.setAlpha(0.55f);
        root.addView(bg, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, u(420)));
        View shade = new View(a);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x991A1A22, 0xFF0B0B0F}));
        root.addView(shade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, u(367)));

        // cabeçalho: "ESCOLHER FONTE" + título e ano/duração à esquerda; "Tocar a melhor" à direita
        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.BOTTOM);
        LinearLayout left = new LinearLayout(a);
        left.setOrientation(LinearLayout.VERTICAL);
        TextView kicker = px(a, Tr.t("Escolher fonte"), 26, 0xFFE7C07A, 600);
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
        bestBtn.setText(Tr.t("Tocar a melhor"));
        bestBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 28 * S);
        TvHomeActivity.outfit(bestBtn, 700);
        // botão claro (texto escuro, 15:1): o branco sobre o vermelho dava 4,3:1; com o foco ganha o aro branco e cresce um pouco
        bestBtn.setIconColors(0xFF0B0B0F, 0xFF0B0B0F);
        bestBtn.setTextColor(0xFF0B0B0F);
        GradientDrawable bon = Ui.round(0xFFFFFFFF, u(34)); bon.setStroke(Math.max(2, u(4)), 0xFFE2323A);
        StateListDrawable bs = new StateListDrawable();
        bs.addState(new int[]{android.R.attr.state_focused}, bon);
        bs.addState(new int[]{}, Ui.round(0xFFF0EDE6, u(34)));
        bestBtn.setBackground(bs);
        bestBtn.setOnFocusChangeListener((v, has) -> { v.setScaleX(has ? 1.05f : 1f); v.setScaleY(has ? 1.05f : 1f); });
        bestBtn.setOnClickListener(v -> { if (bestItem != null) { d.dismiss(); onPick.pick(bestItem.src); } });
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, u(68));
        bl.leftMargin = u(24);
        header.addView(bestBtn, bl);
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        hl.leftMargin = Ui.safeX(a); hl.rightMargin = Ui.safeX(a); hl.topMargin = Math.max(u(70), Ui.safeY(a));   // zona segura (5 %)
        root.addView(header, hl);

        head = px(a, Tr.t("A procurar fontes…"), 24, 0xFF8A8A96, 500);
        FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        ml.leftMargin = Ui.safeX(a); ml.topMargin = u(300);
        root.addView(head, ml);

        emptyBox = new LinearLayout(a);
        emptyBox.setOrientation(LinearLayout.VERTICAL);
        emptyBox.setGravity(Gravity.CENTER);
        emptyBox.setVisibility(View.GONE);
        TextView emptyTv = px(a, Tr.t("Nenhuma fonte disponível. Verifica o Real-Debrid/TorBox nos addons."), 32, 0xFFB8B8C2, 500);
        emptyTv.setGravity(Gravity.CENTER);
        emptyBox.addView(emptyTv, new LinearLayout.LayoutParams(u(1200), ViewGroup.LayoutParams.WRAP_CONTENT));
        emptyBtn = Ui.button(a, Tr.t("Tentar de novo"), 0xFFFFFFFF, 0xFF000000);
        emptyBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 28 * S);
        emptyBtn.setPadding(u(40), u(18), u(40), u(18));
        emptyBtn.setOnClickListener(v -> { if (onRetry != null) onRetry.run(); });
        LinearLayout.LayoutParams ebl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ebl.topMargin = u(32);
        emptyBox.addView(emptyBtn, ebl);
        FrameLayout.LayoutParams el = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        el.topMargin = u(262);
        root.addView(emptyBox, el);

        groupsRv = PosterAdapter.list(a);
        groupsRv.setClipChildren(false);
        PosterAdapter.Linear lm = new PosterAdapter.Linear(a, RecyclerView.VERTICAL);
        lm.smooth = true;
        groupsRv.setLayoutManager(lm);
        groupsRv.setPadding(Ui.safeX(a), u(4), 0, Math.max(u(80), Ui.safeY(a)));
        groupsRv.setAdapter(groupAdapter);
        PosterAdapter.armExtra(groupsRv, lm, u(400));
        FrameLayout.LayoutParams gl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        gl.topMargin = u(262);
        root.addView(groupsRv, gl);
        d.setContentView(root);

        // cima da primeira fila -> botão; baixo do botão -> primeira fila (o resto é a procura de foco normal)
        d.setOnKeyListener((dlg, code, ev) -> {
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
        if (backdropUrl != null && !backdropUrl.isEmpty()) Ui.imageSized(bg, backdropUrl, 192, 84, "fontes-fundo");
    }

    /** «Tentar de novo» (sem fontes): quem abriu a janela volta a pedir as fontes */
    void onRetry(Runnable r) { onRetry = r; }

    void show() { d.show(); }
    void dismiss() { if (d.isShowing()) d.dismiss(); }
    void onDismiss(Runnable r) { d.setOnDismissListener(x -> r.run()); }

    private TextView px(Context c, String s, float px, int color, int weight) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.max(px, 24f) * S);   // piso de 24 px a 1080p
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
    void update(List<Conta.Source> all, boolean finished) {
        try { doUpdate(all, finished); }
        catch (Exception e) { TvMsg.log("fontes", e); head.setText(TvMsg.sources(e)); head.setVisibility(View.VISIBLE); }   // o erro técnico vai só para o log
    }

    private void doUpdate(List<Conta.Source> all, boolean finished) {
        List<SourceItem> items = new ArrayList<>();
        for (Conta.Source s : all) {
            if (s.torrent || s.url == null) continue;   // sem Real-Debrid/TorBox não toca
            SourceItem it = parsed.get(s);
            if (it == null) parsed.put(s, it = SourceItem.parse(s).applyMeasured(it0(s)));
            items.add(it);
        }
        bestItem = SourceItem.best(items);
        int[] ranks = {4, SourceItem.G_UPSCALED, 3, 2, 0};
        List<Group> next = new ArrayList<>();
        for (int r : ranks) {
            List<SourceItem> l = new ArrayList<>();
            for (SourceItem it : items) if (it.gRank == r) l.add(it);
            if (l.isEmpty()) continue;
            java.util.Collections.sort(l, (x, y) -> SourceItem.compareBest(y, x));   // melhor primeiro; estável: a ordem do addon mantém-se nos empates
            next.add(new Group(r, l));
        }
        boolean none = items.isEmpty() && finished;   // acabou e não há nada: mensagem legível no meio + «Tentar de novo», e sem «Tocar a melhor»
        if (items.isEmpty()) head.setText(Tr.t("A procurar fontes…"));
        head.setVisibility(items.isEmpty() && !none ? View.VISIBLE : View.GONE);
        bestBtn.setVisibility(none ? View.GONE : View.VISIBLE);
        if (none && emptyBox.getVisibility() != View.VISIBLE) { emptyBox.setVisibility(View.VISIBLE); emptyBtn.requestFocus(); }
        else if (!none) emptyBox.setVisibility(View.GONE);
        if (groupsRv.isComputingLayout()) groupsRv.post(() -> groupAdapter.set(next)); else groupAdapter.set(next);
        if (!focusedOnce && !items.isEmpty()) { focusedOnce = true; focusFirstSource(); }
    }

    /** a altura que o leitor já mediu para esta fonte (0 = nunca): a fonte que dizia 4K e não era volta como "não é 4K" */
    private int it0(Conta.Source s) {
        try { String k = io.github.gabrielxyz404.gabiflix.SourceRes.key("", s.title, 0); return k.isEmpty() ? 0 : io.github.gabrielxyz404.gabiflix.Not4kStore.height(a, k); }
        catch (Throwable t) { return 0; }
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
            TextView label = px(c, "", 36, 0xFFF4F4F6, 700);
            TextView count = px(c, "", 26, 0xFF9A9AA6, 500);
            count.setPadding(u(14), 0, 0, 0);
            hd.addView(label);
            hd.addView(count);
            row.addView(hd);
            RecyclerView rv = PosterAdapter.list(c);
            rv.setClipChildren(false);
            rv.setRecycledViewPool(cardPool);
            PosterAdapter.Linear lm = new PosterAdapter.Linear(c, RecyclerView.HORIZONTAL);
            lm.smooth = true;
            rv.setLayoutManager(lm);
            rv.setPadding(0, u(16), Ui.safeX(c), u(16));
            CardAdapter ca = new CardAdapter();
            rv.setAdapter(ca);
            PosterAdapter.armExtra(rv, lm, u(420));
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, u(CARD_H + 32));
            row.addView(rv, rl);
            return new GH(row, label, count, rv, ca);
        }

        @Override
        public void onBindViewHolder(@NonNull GH h, int position) {
            Group g = groups.get(position);
            h.label.setText(g.label());
            h.label.setTextColor(g.rank == 4 ? 0xFFE7C07A : g.rank == SourceItem.G_UPSCALED ? 0xFFB8A07A : g.rank == 3 ? 0xFFF4F4F6 : 0xFFA1A1AA);
            int n = g.items.size();
            h.count.setText(n == 1 ? Tr.t("1 fonte") : Tr.f("%d fontes", n));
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
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(u(CARD_W), u(CARD_H));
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

    /** o cartão: claro e com contorno quando focado (texto escuro), escuro quando não. Três linhas: o que mais pesa (qualidade e HDR), o tamanho e os áudios, e a origem */
    private final class Card extends LinearLayout {
        TextView headline, state, detail, origin;
        private boolean cached;
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rr = new RectF();

        Card(Context c) {
            super(c);
            setOrientation(VERTICAL);
            setClipChildren(false);
            setPadding(u(26), u(20), u(26), u(20));
            setFocusable(true);
            setClickable(true);
            if (android.os.Build.VERSION.SDK_INT >= 26) setDefaultFocusHighlightEnabled(false);   // sem o realce claro do sistema por cima
            GradientDrawable off = Ui.round(0xFF17171F, u(20));
            off.setStroke(Math.max(1, u(1)), 0x1AFFFFFF);
            GradientDrawable on = Ui.round(0xFFF4F4F6, u(20));
            on.setStroke(Math.max(1, u(1)), 0x1AFFFFFF);
            StateListDrawable sd = new StateListDrawable();
            sd.addState(new int[]{android.R.attr.state_focused}, on);
            sd.addState(new int[]{}, off);
            setBackground(sd);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(Math.max(2, u(4)));
            ring.setColor(0xFFFFFFFF);

            LinearLayout top = new LinearLayout(c);
            top.setOrientation(HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            headline = px(c, "", 34, 0xFFF4F4F6, 700);
            headline.setSingleLine(true);
            headline.setEllipsize(TextUtils.TruncateAt.END);
            top.addView(headline, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            state = px(c, "", 24, 0xFF4ADE80, 700);
            state.setSingleLine(true);
            state.setPadding(u(10), 0, 0, 0);
            top.addView(state);
            addView(top, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            addView(new View(c), new LayoutParams(1, 0, 1f));
            detail = px(c, "", 28, 0xFFF4F4F6, 500);
            detail.setSingleLine(true);
            detail.setEllipsize(TextUtils.TruncateAt.END);
            addView(detail, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            addView(new View(c), new LayoutParams(1, 0, 1f));
            origin = px(c, "", 24, 0xFFF4F4F6, 500);
            origin.setSingleLine(true);
            origin.setEllipsize(TextUtils.TruncateAt.END);
            origin.setAlpha(0.8f);
            addView(origin, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        void bind(SourceItem it) {
            cached = it.cached;
            headline.setText(it.headline());
            detail.setText(it.detailLine());
            detail.setVisibility(detail.length() == 0 ? View.GONE : View.VISIBLE);
            origin.setText(it.originLine());
            origin.setVisibility(origin.length() == 0 ? View.GONE : View.VISIBLE);
            state.setText("● " + it.cacheLabel());
            paintFocus(isFocused(), false);
        }

        @Override
        protected void onFocusChanged(boolean gained, int direction, android.graphics.Rect prev) {
            super.onFocusChanged(gained, direction, prev);
            paintFocus(gained, true);
        }

        private void paintFocus(boolean on, boolean animate) {
            int fg = on ? 0xFF0B0B0F : 0xFFF4F4F6;
            headline.setTextColor(fg); detail.setTextColor(fg); origin.setTextColor(fg);
            state.setTextColor(cached ? (on ? 0xFF16A34A : 0xFF4ADE80) : (on ? 0xFF6B6B78 : 0xFFA1A1AA));
            // sem animação de escala: no emulador cada quadro da animação custava ~30 ms (86% de quadros lentos); a escala 1.05 aplica-se de uma vez
            float sc = on ? 1.05f : 1f;
            setScaleX(sc); setScaleY(sc);
            invalidate();
        }

        @Override
        protected void dispatchDraw(Canvas c) {
            super.dispatchDraw(c);
            if (isFocused()) {   // contorno branco afastado 5 do cartão (desenhado por fora: a lista não corta os filhos)
                float o = u(5) + ring.getStrokeWidth() / 2f, r = u(20) + u(5);
                rr.set(-o, -o, getWidth() + o, getHeight() + o);
                c.drawRoundRect(rr, r, r, ring);
            }
        }
    }
}
