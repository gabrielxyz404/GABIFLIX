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
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.List;
import java.util.Map;

/**
 * Janela de fontes da TV, desenho «Cartões» (1920x1080): em cima o título, «N fontes · ano · duração» e o botão «Tocar a melhor»; por baixo uma grelha de
 * cartões, 3 por linha, com rolagem vertical (a melhor fonte primeiro). Cada cartão: qualidade (4K, 1080p, 720p) com os selos HDR / Dolby Vision, o ÁUDIO
 * (idiomas), o SOM (Atmos, canais, codec), o tamanho, o serviço (RD / TorBox) e «MELHOR» na recomendada. Só o que o addon disse: sem dado, a linha não aparece.
 * As fontes chegam aos poucos (um addon de cada vez): entram por diferença de listas, por isso o foco não salta. Torrents sem link direto não aparecem: não tocam.
 */
final class SourcePicker {

    interface OnPick { void pick(Conta.Source s); }

    private static final int COLS = 3, CARD_H = 330;

    private final Activity a;
    private final Dialog d;
    private final float S;
    private final OnPick onPick;
    private final ImageView bg;
    private final TextView titleTv, infoTv, head;
    private final TvDetailActivity.Act bestBtn;
    private final LinearLayout emptyBox;   // sem fontes: mensagem e «Tentar de novo», no meio da área da lista
    private final TextView emptyBtn;
    private Runnable onRetry;
    private final RecyclerView grid;
    private final CardAdapter cards = new CardAdapter();
    private final Map<Conta.Source, SourceItem> parsed = new HashMap<>();
    private SourceItem bestItem;
    private boolean focusedOnce;
    private String sub = "";
    private int count;

    private int u(float v) { return Math.round(v * S); }

    SourcePicker(Activity a, String title, OnPick onPick) {
        this.a = a;
        this.onPick = onPick;
        SourceItem.setTitle(title);   // desempate por "outra versão"
        SourceItem.setAudioPref(AudioPref.get(a));   // língua do áudio preferida (Definições)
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

        // cabeçalho: título grande e «N fontes · ano · duração» à esquerda; «Tocar a melhor» à direita
        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout left = new LinearLayout(a);
        left.setOrientation(LinearLayout.VERTICAL);
        titleTv = px(a, title, 56, 0xFFF4F4F6, 800);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setLetterSpacing(-0.03f);
        left.addView(titleTv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        infoTv = px(a, "", 30, 0xFF8A8A96, 500);
        infoTv.setSingleLine(true);
        infoTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        il.topMargin = u(10);
        left.addView(infoTv, il);
        header.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        bestBtn = new TvDetailActivity.Act(a, S, "M7 4l13 8-13 8z", 0xFFE2323A);
        bestBtn.setIconFilled(true);   // como no desenho: triângulo cheio
        bestBtn.setText(Tr.t("Tocar a melhor"));
        bestBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 28 * S);
        TvHomeActivity.outfit(bestBtn, 700);
        // botão claro (texto escuro, 15:1); com o foco ganha o aro branco e cresce um pouco
        bestBtn.setIconColors(0xFF0B0B0F, 0xFF0B0B0F);
        bestBtn.setTextColor(0xFF0B0B0F);
        GradientDrawable bon = Ui.round(0xFFFFFFFF, u(34)); bon.setStroke(Math.max(2, u(4)), 0xFFE2323A);
        StateListDrawable bs = new StateListDrawable();
        bs.addState(new int[]{android.R.attr.state_focused}, bon);
        bs.addState(new int[]{}, Ui.round(0xFFF0EDE6, u(34)));
        bestBtn.setBackground(bs);
        bestBtn.setOnFocusChangeListener((v, has) -> { v.setScaleX(has ? 1.05f : 1f); v.setScaleY(has ? 1.05f : 1f); });
        bestBtn.setOnClickListener(v -> { if (bestItem != null) { d.dismiss(); onPick.pick(bestItem.src); } });
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, u(76));
        bl.leftMargin = u(24);
        header.addView(bestBtn, bl);
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        hl.leftMargin = Ui.safeX(a); hl.rightMargin = Ui.safeX(a); hl.topMargin = Math.max(u(60), Ui.safeY(a));   // zona segura (5 %)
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

        // a grelha: 3 cartões por linha, rolagem vertical (o comando anda por ela; o fim da lista continua para baixo)
        grid = PosterAdapter.list(a);
        grid.setClipChildren(false);
        grid.setLayoutManager(new GridLayoutManager(a, COLS));
        int pad = Math.max(0, Ui.safeX(a) - u(GAP / 2f));
        grid.setPadding(pad, u(16), pad, Math.max(u(80), Ui.safeY(a)));
        grid.setAdapter(cards);
        FrameLayout.LayoutParams gl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        gl.topMargin = u(236);
        root.addView(grid, gl);
        d.setContentView(root);

        // cima da primeira linha -> botão; baixo do botão -> primeiro cartão (o resto é a procura de foco normal)
        d.setOnKeyListener((dlg, code, ev) -> {
            if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
            View f = d.getCurrentFocus();
            if (code == KeyEvent.KEYCODE_DPAD_UP && f instanceof Card && grid.getChildAdapterPosition(f) < COLS && bestBtn.getVisibility() == View.VISIBLE) { bestBtn.requestFocus(); return true; }
            if (code == KeyEvent.KEYCODE_DPAD_DOWN && f == bestBtn) { focusFirstSource(); return true; }
            return false;
        });
    }

    private static final int GAP = 28;

    /** ano/duração e a imagem do filme (desfocada) em cima; ambos opcionais */
    void setInfo(String subText, String backdropUrl) {
        sub = subText == null ? "" : subText;
        paintInfo();
        // decodificada pequena e esticada: sai desfocada, sem pagar um filtro de desfoque (o Fire TV Stick não tem folga)
        if (backdropUrl != null && !backdropUrl.isEmpty()) Ui.imageSized(bg, backdropUrl, 192, 84, "fontes-fundo");
    }

    /** «5 fontes · 1999 · 2h 16min» */
    private void paintInfo() {
        String n = count <= 0 ? "" : count == 1 ? Tr.t("1 fonte") : Tr.f("%d fontes", count);
        String t = n.isEmpty() ? sub : sub.isEmpty() ? n : n + " · " + sub;
        infoTv.setText(t);
        infoTv.setVisibility(t.isEmpty() ? View.GONE : View.VISIBLE);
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
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.max(px, 22f) * S);
        t.setIncludeFontPadding(false);
        TvHomeActivity.outfit(t, weight);
        return t;
    }

    // ---------- fontes que chegam ----------

    /** chegaram mais fontes (os addons respondem um a um) */
    void update(List<Conta.Source> all, boolean finished) {
        try { doUpdate(all, finished); }
        catch (Exception e) { TvMsg.log("fontes", e); head.setText(TvMsg.sources(e)); head.setVisibility(View.VISIBLE); }   // o erro técnico vai só para o log
    }

    private void doUpdate(List<Conta.Source> all, boolean finished) {
        List<SourceItem> parsedAll = new ArrayList<>();
        for (Conta.Source s : all) {
            if (s.torrent || s.url == null) continue;   // sem Real-Debrid/TorBox não toca
            SourceItem it = parsed.get(s);
            if (it == null) parsed.put(s, it = SourceItem.parse(s).applyMeasured(it0(s)));
            parsedAll.add(it);
        }
        final List<SourceItem> items = SourceItem.visible(parsedAll, finished);   // só 4K e 1080p (720p e abaixo só se não houver mais nada)
        bestItem = SourceItem.best(items);
        java.util.Collections.sort(items, (x, y) -> SourceItem.compareBest(y, x));   // melhor primeiro; estável: a ordem do addon mantém-se nos empates
        count = items.size();
        paintInfo();
        boolean none = items.isEmpty() && finished;   // acabou e não há nada: mensagem legível no meio + «Tentar de novo», e sem «Tocar a melhor»
        if (items.isEmpty()) head.setText(Tr.t("A procurar fontes…"));
        head.setVisibility(items.isEmpty() && !none ? View.VISIBLE : View.GONE);
        bestBtn.setVisibility(none ? View.GONE : View.VISIBLE);
        if (none && emptyBox.getVisibility() != View.VISIBLE) { emptyBox.setVisibility(View.VISIBLE); emptyBtn.requestFocus(); }
        else if (!none) emptyBox.setVisibility(View.GONE);
        final SourceItem best = bestItem;
        if (grid.isComputingLayout()) grid.post(() -> cards.set(items, best)); else cards.set(items, best);
        if (!focusedOnce && !items.isEmpty()) { focusedOnce = true; focusFirstSource(); }
    }

    /** a altura que o leitor já mediu para esta fonte (0 = nunca): a fonte que dizia 4K e não era volta como "não é 4K" */
    private int it0(Conta.Source s) {
        try { String k = io.github.gabrielxyz404.gabiflix.SourceRes.key("", s.title, 0); return k.isEmpty() ? 0 : io.github.gabrielxyz404.gabiflix.Not4kStore.height(a, k); }
        catch (Throwable t) { return 0; }
    }

    private void focusFirstSource() { focusFirst(0); }

    private void focusFirst(int tries) {
        grid.post(() -> {
            RecyclerView.ViewHolder h = grid.findViewHolderForAdapterPosition(0);
            if (h != null) { h.itemView.requestFocus(); return; }
            if (tries < 8) grid.postDelayed(() -> focusFirst(tries + 1), 60);
        });
    }

    // ---------- cartões ----------

    private final class CardAdapter extends RecyclerView.Adapter<CardAdapter.CH> {
        List<SourceItem> items = new ArrayList<>();
        SourceItem best;

        void set(List<SourceItem> next, SourceItem nextBest) {
            final List<SourceItem> old = items;
            final SourceItem oldBest = best;
            DiffUtil.DiffResult r = DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override public int getOldListSize() { return old.size(); }
                @Override public int getNewListSize() { return next.size(); }
                @Override public boolean areItemsTheSame(int o, int n) { return old.get(o).src == next.get(n).src; }
                @Override public boolean areContentsTheSame(int o, int n) { return (old.get(o) == oldBest) == (next.get(n) == nextBest); }
            });
            items = next;
            best = nextBest;
            r.dispatchUpdatesTo(this);
        }

        final class CH extends RecyclerView.ViewHolder {
            final Card card;
            CH(Card c) { super(c); card = c; }
        }

        @NonNull @Override
        public CH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Card c = new Card(parent.getContext());
            int w = parent.getWidth() - parent.getPaddingLeft() - parent.getPaddingRight();
            if (w <= 0) w = a.getResources().getDisplayMetrics().widthPixels - 2 * Math.max(0, Ui.safeX(a) - u(GAP / 2f));
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(w / COLS - u(GAP), u(CARD_H));
            lp.setMargins(u(GAP / 2f), u(GAP / 2f), u(GAP / 2f), u(GAP / 2f));
            c.setLayoutParams(lp);
            CH h = new CH(c);
            c.setOnClickListener(v -> {
                int p = h.getBindingAdapterPosition();
                if (p >= 0 && p < items.size()) { d.dismiss(); onPick.pick(items.get(p).src); }
            });
            return h;
        }

        @Override
        public void onBindViewHolder(@NonNull CH h, int position) { h.card.bind(items.get(position), items.get(position) == best); }

        @Override public int getItemCount() { return items.size(); }
    }

    private static final int AMBER = 0xFFFFD45A, LILAC = 0xFFC9B5FF, BLUE = 0xFF7FD3FF, GREEN = 0xFF46D369, GREY = 0xFF8D8D96;

    /** um selo (chip): texto na cor, fundo da mesma cor a ~18 % */
    private TextView chip(Context c, String text, int color, int bgAlpha, float sizePx) {
        TextView t = px(c, text, sizePx, color, 600);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(u(16), u(7), u(16), u(7));
        t.setBackground(Ui.round((bgAlpha << 24) | (color & 0xFFFFFF), u(12)));
        return t;
    }

    private LinearLayout.LayoutParams wrap(int left) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = left;
        return lp;
    }

    /** o cartão: fundo branco a 7 %; com o foco 16 %, aro branco e cresce um pouco (110 ms, como o resto da TV) */
    private final class Card extends LinearLayout {
        final TextView quality, audioLabel, audioVal, soundLabel, soundCodec, size, state;
        final LinearLayout chips, audioRow, soundRow, soundChips, foot;
        TextView svc;

        Card(Context c) {
            super(c);
            setOrientation(VERTICAL);
            setClipChildren(false);
            setPadding(u(32), u(30), u(32), u(26));
            setFocusable(true);
            setClickable(true);
            if (android.os.Build.VERSION.SDK_INT >= 26) setDefaultFocusHighlightEnabled(false);   // sem o realce claro do sistema por cima
            GradientDrawable off = Ui.round(0x12FFFFFF, u(24));
            GradientDrawable on = Ui.round(0x29FFFFFF, u(24));
            on.setStroke(Math.max(2, u(3)), 0xFFFFFFFF);
            StateListDrawable sd = new StateListDrawable();
            sd.addState(new int[]{android.R.attr.state_focused}, on);
            sd.addState(new int[]{}, off);
            setBackground(sd);

            LinearLayout top = new LinearLayout(c);
            top.setOrientation(HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            quality = px(c, "", 60, 0xFFF4F4F6, 800);
            quality.setSingleLine(true);
            quality.setLetterSpacing(-0.02f);
            top.addView(quality, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            chips = new LinearLayout(c);
            chips.setOrientation(HORIZONTAL);
            top.addView(chips, wrap(u(16)));
            addView(top, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            audioRow = new LinearLayout(c);
            audioRow.setOrientation(HORIZONTAL);
            audioRow.setGravity(Gravity.CENTER_VERTICAL);
            audioLabel = label(c, Tr.t("Áudio"));
            audioRow.addView(audioLabel, new LayoutParams(u(124), ViewGroup.LayoutParams.WRAP_CONTENT));
            audioVal = px(c, "", 32, 0xFFF4F4F6, 500);
            audioVal.setSingleLine(true);
            audioVal.setEllipsize(TextUtils.TruncateAt.END);
            audioRow.addView(audioVal, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LayoutParams ar = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ar.topMargin = u(22);
            addView(audioRow, ar);

            soundRow = new LinearLayout(c);
            soundRow.setOrientation(HORIZONTAL);
            soundRow.setGravity(Gravity.CENTER_VERTICAL);
            soundLabel = label(c, Tr.t("Som"));
            soundRow.addView(soundLabel, new LayoutParams(u(124), ViewGroup.LayoutParams.WRAP_CONTENT));
            soundChips = new LinearLayout(c);
            soundChips.setOrientation(HORIZONTAL);
            soundRow.addView(soundChips);
            soundCodec = px(c, "", 32, GREY, 500);
            soundCodec.setSingleLine(true);
            soundRow.addView(soundCodec, wrap(u(14)));
            LayoutParams sr = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sr.topMargin = u(14);
            addView(soundRow, sr);

            addView(new View(c), new LayoutParams(1, 0, 1f));
            foot = new LinearLayout(c);
            foot.setOrientation(HORIZONTAL);
            foot.setGravity(Gravity.CENTER_VERTICAL);
            size = px(c, "", 28, 0xFFB8B8C2, 500);
            size.setSingleLine(true);
            foot.addView(size, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            state = px(c, "", 26, GREEN, 700);
            state.setSingleLine(true);
            state.setLetterSpacing(0.06f);
            foot.addView(state, wrap(u(14)));
            addView(foot, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        private TextView label(Context c, String t) {
            TextView l = px(c, t.toUpperCase(Locale.ROOT), 22, GREY, 700);
            l.setLetterSpacing(0.14f);
            l.setSingleLine(true);
            return l;
        }

        void bind(SourceItem it, boolean isBest) {
            SourceTags g = SourceTags.of(it.src.name, it.src.title);
            // qualidade (a medida pelo leitor manda: «não é 4K»)
            String q = it.not4k ? Tr.t("não é 4K") : it.quality;
            quality.setText(q.isEmpty() ? Tr.t("Fonte") : q);
            quality.setTextSize(TypedValue.COMPLEX_UNIT_PX, (q.length() > 6 ? 40 : 60) * S);
            chips.removeAllViews();
            String hdr = it.hdrFmt == null ? "" : it.hdrFmt;
            if (it.upscaled) chips.addView(chip(a, Tr.t("ampliado"), 0xFFB8B8C2, 0x2E, 24), wrap(0));
            if (hdr.startsWith("Dolby") || hdr.startsWith("DV")) chips.addView(chip(a, "Dolby Vision", LILAC, 0x33, 26), wrap(chips.getChildCount() == 0 ? 0 : u(10)));
            String h2 = hdr.startsWith("DV + ") ? hdr.substring(5) : hdr.startsWith("Dolby") ? "" : hdr;
            if (!h2.isEmpty()) chips.addView(chip(a, h2, AMBER, 0x2E, 26), wrap(chips.getChildCount() == 0 ? 0 : u(10)));
            // áudio (idiomas)
            java.util.List<String> lc = SourceTags.langCodes(it.langs);   // o idioma já descoberto (inclui o nome do ficheiro do addon)
            String langs = lc.isEmpty() ? (it.pt ? "PT" : "") : (lc.size() == 1 && lc.get(0).equals("Multi") ? "Multi" : join(lc));
            audioVal.setText(langs);
            audioRow.setVisibility(langs.isEmpty() ? View.GONE : View.VISIBLE);
            // som: «Atmos 7.1» em azul + codec em cinza; sem Atmos: canais num selo neutro + codec
            soundChips.removeAllViews();
            String sn = g.sound, ch = "", codec = sn;
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\s?(\\d\\.\\d)$").matcher(sn);
            if (m.find()) { ch = m.group(1); codec = sn.substring(0, m.start()); }
            String chLabel = ch.equals("2.0") ? Tr.t("Estéreo") : ch.equals("1.0") ? Tr.t("Mono") : ch;
            boolean atmos = codec.contains("Atmos");
            if (atmos) {
                soundChips.addView(chip(a, ch.isEmpty() ? "Atmos" : "Atmos " + ch, BLUE, 0x2E, 26), wrap(0));
                codec = codec.replace("Atmos", "").trim();
            } else if (!chLabel.isEmpty()) {
                soundChips.addView(chip(a, chLabel, 0xFFF4F4F6, 0x1F, 26), wrap(0));
            }
            soundCodec.setText(codec);
            soundCodec.setVisibility(codec.isEmpty() ? View.GONE : View.VISIBLE);
            soundRow.setVisibility(sn.isEmpty() ? View.GONE : View.VISIBLE);
            // rodapé: tamanho, serviço, melhor
            size.setText(SourceItem.sizeLabel(it.sizeGb));
            if (svc != null) { foot.removeView(svc); svc = null; }
            String sv = serviceChipLabel(it.service);
            if (!sv.isEmpty()) {
                svc = px(a, sv, 26, 0xFFF4F4F6, 600);
                svc.setSingleLine(true);
                svc.setPadding(u(16), u(6), u(16), u(6));
                GradientDrawable o = Ui.round(0, u(12));
                o.setStroke(Math.max(1, u(2)), 0x99FFFFFF);
                svc.setBackground(o);
                foot.addView(svc, 1, wrap(u(14)));
            }
            if (isBest) { state.setText("★ " + Tr.t("Melhor").toUpperCase(Locale.ROOT)); state.setTextColor(GREEN); }
            else if (!it.cached) { state.setText(Tr.t("A preparar")); state.setTextColor(GREY); }
            else state.setText("");
            state.setVisibility(state.length() == 0 ? View.GONE : View.VISIBLE);
            setScaleX(isFocused() ? 1.04f : 1f); setScaleY(isFocused() ? 1.04f : 1f);
        }

        @Override
        protected void onFocusChanged(boolean gained, int direction, android.graphics.Rect prev) {
            super.onFocusChanged(gained, direction, prev);
            float sc = gained ? 1.04f : 1f;
            animate().scaleX(sc).scaleY(sc).setDuration(110).start();
            setElevation(gained ? u(12) : 0);   // sombra suave por baixo
            if (android.os.Build.VERSION.SDK_INT >= 21) setTranslationZ(gained ? u(8) : 0);
        }
    }

    private static String join(List<String> l) {
        StringBuilder b = new StringBuilder();
        for (String s : l) { if (b.length() > 0) b.append(" · "); b.append(s); }
        return b.toString();
    }

    private static String serviceChipLabel(String code) {
        if (code == null || code.isEmpty()) return "";
        return code.equals("RD") ? "RD" : code.equals("TB") ? "TorBox" : SourceItem.serviceName(code).isEmpty() ? code : SourceItem.serviceName(code);
    }
}
