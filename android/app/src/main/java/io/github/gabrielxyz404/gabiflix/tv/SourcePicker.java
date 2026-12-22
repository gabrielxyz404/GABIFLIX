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

    private static final int COLS = 3, CARD_H = 260;   // CARD_H: só até haver cartões; depois a altura é a do cartão mais cheio (CardAdapter.fitHeight)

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
    private int count, total;
    // «em uso» noutro aparelho (EmUso): aviso no topo e fontes marcadas; um Real-Debrid ocupado não abre (o TorBox cheio pede confirmação)
    private final TextView banner;
    private EmUso.State use = EmUso.NONE;
    private List<Conta.Source> lastAll;
    private boolean lastFinished, moved, rebind, asking;
    private static final long USE_EVERY_MS = 25_000L;   // quando o outro aparelho acaba, a janela desbloqueia sozinha
    private final Runnable askUse = new Runnable() {
        @Override public void run() {
            if (!d.isShowing()) return;
            EmUso.fetch(a, s -> { if (d.isShowing()) setUse(s); });
            grid.postDelayed(this, USE_EVERY_MS);
        }
    };

    private int u(float v) { return Math.round(v * S); }

    SourcePicker(Activity a, String title, OnPick onPick) {
        this.a = a;
        this.onPick = onPick;
        SourceItem.setTitle(title);   // desempate por "outra versão"
        SourceItem.setAudioPref(AudioPref.get(a));   // língua do áudio preferida (Definições)
        SourceItem.setBusy(null);   // até a conta responder, nada em uso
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
        root.addView(shade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, u(420)));   // tão alto como a imagem: com menos, a ponta da imagem ficava a descoberto e atravessava a 1.ª fila de cartões numa faixa ciano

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
        bestBtn.setOnClickListener(v -> { if (bestItem != null) choose(bestItem, true); });
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, u(76));
        bl.leftMargin = u(24);
        header.addView(bestBtn, bl);
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        hl.leftMargin = Ui.safeX(a); hl.rightMargin = Ui.safeX(a); hl.topMargin = Math.max(u(60), Ui.safeY(a));   // zona segura (5 %)
        root.addView(header, hl);

        banner = px(a, "", 30, 0xFFFFD45A, 600);
        banner.setGravity(Gravity.CENTER_VERTICAL);
        banner.setMaxLines(2);
        banner.setPadding(u(28), u(16), u(28), u(16));
        GradientDrawable bbg = Ui.round(0xF22B2410, u(18)); bbg.setStroke(Math.max(1, u(2)), 0x99FFD45A);
        banner.setBackground(bbg);
        banner.setVisibility(View.GONE);
        FrameLayout.LayoutParams wl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, u(BANNER_H), Gravity.TOP);
        wl.leftMargin = Ui.safeX(a); wl.rightMargin = Ui.safeX(a); wl.topMargin = u(192);
        root.addView(banner, wl);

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
        GridLayoutManager glm = new GridLayoutManager(a, COLS);
        glm.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() { @Override public int getSpanSize(int position) { return cards.isHeader(position) ? COLS : 1; } });
        grid.setLayoutManager(glm);
        int pad = Math.max(0, Ui.safeX(a) - u(GAP / 2f));
        grid.setPadding(pad, u(16), pad, Math.max(u(80), Ui.safeY(a)));
        grid.setAdapter(cards);
        FrameLayout.LayoutParams gl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        gl.topMargin = u(236);
        root.addView(grid, gl);
        d.setContentView(root);

        // o comando anda por linhas e colunas dos cartões (sem saltos entre secções): baixo da última linha de 4K vai à 1.ª do 1080p (mesma coluna, ou a última da linha);
        // cima da 1.ª linha -> «Tocar a melhor»; baixo do botão -> a fonte recomendada; esquerda/direita param nas pontas da linha
        d.setOnKeyListener((dlg, code, ev) -> {
            if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
            View f = d.getCurrentFocus();
            if (code == KeyEvent.KEYCODE_DPAD_DOWN && f == bestBtn) { moved = true; focusFirstSource(); return true; }
            if (code >= KeyEvent.KEYCODE_DPAD_UP && code <= KeyEvent.KEYCODE_DPAD_RIGHT) moved = true;   // já anda na lista: o aviso que chegue depois não lhe tira o foco
            if (!(f instanceof Card)) return false;
            int p = grid.getChildAdapterPosition(f);
            if (p < 0) return false;
            int dr = code == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : code == KeyEvent.KEYCODE_DPAD_UP ? -1 : 0;
            int dc = code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 0;
            if (dr == 0 && dc == 0) return false;
            int t = cards.move(p, dr, dc);
            if (t == CardAdapter.TOP) { if (bestBtn.getVisibility() == View.VISIBLE) { grid.scrollToPosition(0); bestBtn.requestFocus(); } return true; }
            if (t >= 0) focusPos(t, true);
            return true;
        });
    }

    private static final int GAP = 28, BANNER_H = 84, GRID_SHIFT = 56;   // a grelha já tem folga por cima: desce menos do que o aviso ocupa

    /** o que os outros aparelhos estão a ver: o aviso, as fontes em uso para o fim e a melhor passa a ser a do outro serviço */
    void setUse(EmUso.State s) {
        boolean same = s.busy().equals(use.busy());
        use = s;
        String text = s.banner();
        banner.setText(text);
        boolean show = !text.isEmpty();
        if (show != (banner.getVisibility() == View.VISIBLE)) {
            banner.setVisibility(show ? View.VISIBLE : View.GONE);
            shift(grid, show ? GRID_SHIFT : -GRID_SHIFT);
            shift(head, show ? BANNER_H : -BANNER_H);
        }
        if (same) return;
        SourceItem.setBusy(s.busy());
        rebind = true;
        if (lastAll != null) {
            update(lastAll, lastFinished);
            if (!moved && bestItem != null) grid.post(this::focusFirstSource);
        }
    }

    private void shift(View v, int by) {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
        lp.topMargin += u(by);
        v.setLayoutParams(lp);
    }

    /** escolher uma fonte: um Real-Debrid não abre enquanto outro aparelho o usa (pergunta-se outra vez nesse momento); nada se para do outro lado */
    private void choose(SourceItem it, boolean best) {
        if (asking) return;
        if (!"RD".equals(it.service)) {
            if (it.inUse()) dialog(EmUso.confirmText(), () -> open(it)); else open(it);
            return;
        }
        asking = true;
        EmUso.ask(a, s -> {
            asking = false;
            if (!d.isShowing()) return;
            setUse(s);
            if (!s.busy().contains("RD")) { open(it); return; }
            SourceItem other = best ? bestItem : null;   // «Tocar a melhor»: a informação nova pode ter posto outra à frente
            if (other != null && !"RD".equals(other.service) && !other.inUse()) open(other);
            else dialog(s.banner(), null);
        });
    }

    private void open(SourceItem it) { d.dismiss(); onPick.pick(it.src); }

    /** com {@code yes} é uma confirmação (Cancelar / Continuar); sem ele, só um aviso com «OK» */
    private void dialog(String text, Runnable yes) {
        final Dialog c = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(0xD9000000);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(u(56), u(48), u(56), u(44));
        box.setBackground(Ui.round(0xFF1A1A22, u(28)));
        TextView msg = px(a, text, 36, 0xFFF4F4F6, 600);
        msg.setGravity(Gravity.CENTER);
        msg.setLineSpacing(u(8), 1f);
        box.addView(msg, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER);
        TextView no = confirmButton(yes == null ? Tr.t("OK") : Tr.t("Cancelar"));
        no.setOnClickListener(v -> c.dismiss());
        row.addView(no, new LinearLayout.LayoutParams(u(280), u(80)));
        if (yes != null) {
            TextView ok = confirmButton(Tr.t("Continuar"));
            ok.setOnClickListener(v -> { c.dismiss(); yes.run(); });
            LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(u(280), u(80));
            ol.leftMargin = u(28);
            row.addView(ok, ol);
        }
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rl.topMargin = u(40);
        box.addView(row, rl);
        root.addView(box, new FrameLayout.LayoutParams(u(1000), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        c.setContentView(root);
        c.show();
        no.requestFocus();   // o foco começa em «Cancelar» / «OK»
    }

    private TextView confirmButton(String label) {
        TextView t = px(a, label, 30, 0xFFF4F4F6, 700);
        t.setGravity(Gravity.CENTER);
        t.setFocusable(true);
        t.setClickable(true);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, Ui.round(0xFFF4F4F6, u(40)));
        s.addState(new int[]{}, Ui.round(0x24FFFFFF, u(40)));
        t.setBackground(s);
        t.setTextColor(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{0xFF0B0B0F, 0xFFF4F4F6}));
        return t;
    }

    /** ano/duração e a imagem do filme (desfocada) em cima; ambos opcionais */
    void setInfo(String subText, String backdropUrl) {
        sub = subText == null ? "" : subText;
        paintInfo();
        // decodificada pequena e esticada: sai desfocada, sem pagar um filtro de desfoque (o Fire TV Stick não tem folga)
        if (backdropUrl != null && !backdropUrl.isEmpty()) Ui.imageSized(bg, backdropUrl, 192, 84, "fontes-fundo");
    }

    /** «5 fontes · 1999 · 2h 16min» */
    private void paintInfo() {
        String n = count <= 0 ? "" : countText(count, total);
        String t = n.isEmpty() ? sub : sub.isEmpty() ? n : n + " · " + sub;
        infoTv.setText(t);
        infoTv.setVisibility(t.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** «5 fontes» ou, quando há mais do que as que se mostram, «10 de 185 fontes» */
    private static String countText(int shown, int all) {
        return all > shown ? Tr.f("%d de %d fontes", shown, all) : shown == 1 ? Tr.t("1 fonte") : Tr.f("%d fontes", shown);
    }

    /** «Tentar de novo» (sem fontes): quem abriu a janela volta a pedir as fontes */
    void onRetry(Runnable r) { onRetry = r; }

    void show() { d.show(); grid.post(askUse); }
    void dismiss() { if (d.isShowing()) d.dismiss(); }
    void onDismiss(Runnable r) { d.setOnDismissListener(x -> { grid.removeCallbacks(askUse); r.run(); }); }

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
        lastAll = all; lastFinished = finished;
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
        final List<SourceItem.Section> secs = SourceItem.sections(parsedAll, finished);   // 4K e 1080p, as 5 melhores de cada (720p e abaixo só se não houver mais nada)
        final List<Object> rows = new ArrayList<>();
        List<SourceItem> shown = new ArrayList<>();
        int totalAll = 0;
        for (SourceItem.Section sc : secs) { rows.add(sc); rows.addAll(sc.items); shown.addAll(sc.items); totalAll += sc.total; }
        bestItem = SourceItem.best(shown);   // o mesmo critério que ordena as secções
        count = shown.size(); total = totalAll;
        paintInfo();
        boolean none = shown.isEmpty() && finished;   // acabou e não há nada: mensagem legível no meio + «Tentar de novo», e sem «Tocar a melhor»
        if (shown.isEmpty()) head.setText(Tr.t("A procurar fontes…"));
        head.setVisibility(shown.isEmpty() && !none ? View.VISIBLE : View.GONE);
        bestBtn.setVisibility(none ? View.GONE : View.VISIBLE);
        if (none && emptyBox.getVisibility() != View.VISIBLE) { emptyBox.setVisibility(View.VISIBLE); emptyBtn.requestFocus(); }
        else if (!none) emptyBox.setVisibility(View.GONE);
        final SourceItem best = bestItem;
        if (grid.isComputingLayout()) grid.post(() -> cards.set(rows, best)); else cards.set(rows, best);
        if (!focusedOnce && !shown.isEmpty()) { focusedOnce = true; focusFirstSource(); }
    }

    /** a altura que o leitor já mediu para esta fonte (0 = nunca): a fonte que dizia 4K e não era volta como "não é 4K" */
    private int it0(Conta.Source s) {
        try { String k = io.github.gabrielxyz404.gabiflix.SourceRes.key("", s.title, 0); return k.isEmpty() ? 0 : io.github.gabrielxyz404.gabiflix.Not4kStore.height(a, k); }
        catch (Throwable t) { return 0; }
    }

    /** o foco começa na fonte recomendada («★ MELHOR»; sem preferência de áudio é a 1.ª da secção 4K) */
    private void focusFirstSource() {
        int p = cards.positionOf(bestItem);
        focusPos(p >= 0 ? p : cards.firstCard(), false);
    }

    /** foca o cartão nesta posição (a vista pode ainda não existir: rola até lá); {@code header}: mostra também o cabeçalho da secção quando é a 1.ª linha dela */
    private void focusPos(int pos, boolean header) { focusPos(pos, header, 0); }

    private void focusPos(int pos, boolean header, int tries) {
        if (pos < 0) return;
        if (header && cards.isFirstOfSection(pos) && tries == 0) ((GridLayoutManager) grid.getLayoutManager()).scrollToPositionWithOffset(pos - 1, 0);
        grid.post(() -> {
            RecyclerView.ViewHolder h = grid.findViewHolderForAdapterPosition(pos);
            if (h != null) { h.itemView.requestFocus(); return; }
            if (tries == 0 || tries == 3) grid.scrollToPosition(pos);
            if (tries < 10) grid.postDelayed(() -> focusPos(pos, header, tries + 1), 60);
        });
    }

    // ---------- cartões ----------

    private final class CardAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        static final int TOP = -2, STAY = -1;
        List<Object> items = new ArrayList<>();   // SourceItem.Section (cabeçalho) e SourceItem (cartão), por ordem
        SourceItem best;
        private int cardH = 0;   // 0 = ainda sem medida
        private Card probe;   // cartão só para medir
        private final List<int[]> lines = new ArrayList<>();   // as linhas de cartões (posições no adaptador)
        private int[] lineOf = new int[0], colOf = new int[0];

        boolean isHeader(int p) { return p >= 0 && p < items.size() && items.get(p) instanceof SourceItem.Section; }
        boolean isFirstOfSection(int p) { return p > 0 && isHeader(p - 1); }
        int positionOf(SourceItem it) { return it == null ? -1 : items.indexOf(it); }
        int firstCard() { for (int i = 0; i < items.size(); i++) if (!isHeader(i)) return i; return -1; }

        /** para onde vai o foco: posição do cartão, STAY (fica) ou TOP (sobe para «Tocar a melhor») */
        int move(int p, int dRow, int dCol) {
            if (p < 0 || p >= lineOf.length) return STAY;
            int r = lineOf[p], c = colOf[p];
            if (dRow != 0) {
                int nr = r + dRow;
                if (nr < 0) return TOP;
                if (nr >= lines.size()) return STAY;
                int[] l = lines.get(nr);
                return l[Math.min(c, l.length - 1)];
            }
            int[] l = lines.get(r);
            int nc = c + dCol;
            return nc < 0 || nc >= l.length ? STAY : l[nc];
        }

        private void index() {
            lines.clear();
            lineOf = new int[items.size()];
            colOf = new int[items.size()];
            List<Integer> cur = new ArrayList<>();
            for (int i = 0; i <= items.size(); i++) {
                boolean end = i == items.size() || isHeader(i) || cur.size() == COLS;
                if (end && !cur.isEmpty()) {
                    int[] l = new int[cur.size()];
                    for (int k = 0; k < l.length; k++) { l[k] = cur.get(k); lineOf[l[k]] = lines.size(); colOf[l[k]] = k; }
                    lines.add(l);
                    cur.clear();
                }
                if (i < items.size() && !isHeader(i)) cur.add(i);
            }
        }

        void set(List<Object> next, SourceItem nextBest) {
            final List<Object> old = items;
            final SourceItem oldBest = best;
            DiffUtil.DiffResult r = DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override public int getOldListSize() { return old.size(); }
                @Override public int getNewListSize() { return next.size(); }
                @Override public boolean areItemsTheSame(int o, int n) {
                    Object x = old.get(o), y = next.get(n);
                    if (x instanceof SourceItem.Section && y instanceof SourceItem.Section) return ((SourceItem.Section) x).rank == ((SourceItem.Section) y).rank;
                    return x instanceof SourceItem && y instanceof SourceItem && ((SourceItem) x).src == ((SourceItem) y).src;
                }
                @Override public boolean areContentsTheSame(int o, int n) {
                    Object x = old.get(o), y = next.get(n);
                    if (x instanceof SourceItem.Section) { SourceItem.Section a1 = (SourceItem.Section) x, b1 = (SourceItem.Section) y; return a1.total == b1.total && a1.items.size() == b1.items.size(); }
                    return (x == oldBest) == (y == nextBest);
                }
            });
            items = next;
            best = nextBest;
            index();
            int fit = fitHeight(next);
            if (fit != cardH) { cardH = fit; rebind = false; notifyDataSetChanged(); return; }   // a altura mudou: todos os cartões a refazer
            if (rebind) { rebind = false; notifyDataSetChanged(); return; }
            r.dispatchUpdatesTo(this);
        }

        /** a altura de todos os cartões = a do mais cheio entre os que se mostram (medida a sério com o texto de cada um): iguais entre si e sem espaço vazio a mais */
        private int fitHeight(List<Object> list) {
            int w = cardW();
            int h = 0;
            try {
                if (probe == null) probe = new Card(a);
                for (Object o : list) {
                    if (!(o instanceof SourceItem)) continue;
                    probe.bind((SourceItem) o, true);
                    probe.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                    h = Math.max(h, probe.getMeasuredHeight());
                }
            } catch (RuntimeException e) { TvMsg.log("fontes", e); }
            return h > 0 ? h : u(CARD_H);
        }

        private int cardW() {
            int w = grid.getWidth() - grid.getPaddingLeft() - grid.getPaddingRight();
            if (w <= 0) w = a.getResources().getDisplayMetrics().widthPixels - 2 * Math.max(0, Ui.safeX(a) - u(GAP / 2f));
            return w / COLS - u(GAP);
        }

        final class CH extends RecyclerView.ViewHolder {
            final Card card;
            CH(Card c) { super(c); card = c; }
        }

        final class HH extends RecyclerView.ViewHolder {
            final TextView name, num;
            HH(LinearLayout v, TextView n, TextView c) { super(v); name = n; num = c; }
        }

        @Override public int getItemViewType(int position) { return isHeader(position) ? 0 : 1; }

        @NonNull @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == 0) {
                LinearLayout row = new LinearLayout(parent.getContext());
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.BOTTOM);
                TextView n = px(a, "", 56, 0xFFF4F4F6, 800);
                n.setSingleLine(true);
                TextView c = px(a, "", 32, 0xFFC4C4CE, 500);
                c.setSingleLine(true);
                row.addView(n, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cl.leftMargin = u(24); cl.bottomMargin = u(6);
                row.addView(c, cl);
                RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMargins(u(GAP / 2f), u(18), u(GAP / 2f), u(4));
                row.setLayoutParams(lp);
                row.setFocusable(false);
                return new HH(row, n, c);
            }
            Card c = new Card(parent.getContext());
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(cardW(), cardH > 0 ? cardH : u(CARD_H));
            lp.setMargins(u(GAP / 2f), u(GAP / 2f), u(GAP / 2f), u(GAP / 2f));
            c.setLayoutParams(lp);
            CH h = new CH(c);
            c.setOnClickListener(v -> {
                int p = h.getBindingAdapterPosition();
                if (p >= 0 && p < items.size() && items.get(p) instanceof SourceItem) choose((SourceItem) items.get(p), false);
            });
            return h;
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) {
            Object o = items.get(position);
            if (h instanceof HH && o instanceof SourceItem.Section) {
                SourceItem.Section sc = (SourceItem.Section) o;
                ((HH) h).name.setText(SourceItem.groupOf(sc.rank));
                ((HH) h).num.setText(countText(sc.items.size(), sc.total));
            } else if (h instanceof CH && o instanceof SourceItem) {
                ViewGroup.LayoutParams lp = ((CH) h).card.getLayoutParams();
                if (lp != null && cardH > 0 && lp.height != cardH) lp.height = cardH;
                ((CH) h).card.bind((SourceItem) o, o == best);
            }
        }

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
            setPadding(u(32), u(26), u(32), u(22));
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
            audioRow.addView(audioLabel, new LayoutParams(u(150), ViewGroup.LayoutParams.WRAP_CONTENT));
            audioVal = px(c, "", 32, 0xFFF4F4F6, 500);
            audioVal.setSingleLine(true);
            audioVal.setEllipsize(TextUtils.TruncateAt.END);
            audioRow.addView(audioVal, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LayoutParams ar = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ar.topMargin = u(16);
            addView(audioRow, ar);

            soundRow = new LinearLayout(c);
            soundRow.setOrientation(HORIZONTAL);
            soundRow.setGravity(Gravity.CENTER_VERTICAL);
            soundLabel = label(c, Tr.t("Som"));
            soundRow.addView(soundLabel, new LayoutParams(u(150), ViewGroup.LayoutParams.WRAP_CONTENT));
            soundChips = new LinearLayout(c);
            soundChips.setOrientation(HORIZONTAL);
            soundRow.addView(soundChips);
            soundCodec = px(c, "", 32, 0xFFC4C4CE, 500);
            soundCodec.setSingleLine(true);
            soundRow.addView(soundCodec, wrap(u(14)));
            LayoutParams sr = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sr.topMargin = u(10);
            addView(soundRow, sr);

            addView(new View(c), new LayoutParams(1, 0, 1f));
            foot = new LinearLayout(c);
            foot.setOrientation(HORIZONTAL);
            foot.setGravity(Gravity.CENTER_VERTICAL);
            size = px(c, "", 30, 0xFFD6D6DE, 600);
            size.setSingleLine(true);
            foot.addView(size, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            state = px(c, "", 28, GREEN, 700);
            state.setSingleLine(true);
            state.setLetterSpacing(0.06f);
            foot.addView(state, wrap(u(14)));
            addView(foot, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        private TextView label(Context c, String t) {
            TextView l = px(c, t.toUpperCase(Locale.ROOT), 28, 0xFFC4C4CE, 700);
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
            if (it.upscaled) chips.addView(chip(a, Tr.t("ampliado"), 0xFFC4C4CE, 0x2E, 28), wrap(0));
            if (hdr.startsWith("Dolby") || hdr.startsWith("DV")) chips.addView(chip(a, "Dolby Vision", LILAC, 0x33, 28), wrap(chips.getChildCount() == 0 ? 0 : u(10)));
            String h2 = hdr.startsWith("DV + ") ? hdr.substring(5) : hdr.startsWith("Dolby") ? "" : hdr;
            if (!h2.isEmpty()) chips.addView(chip(a, h2, AMBER, 0x2E, 28), wrap(chips.getChildCount() == 0 ? 0 : u(10)));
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
                soundChips.addView(chip(a, ch.isEmpty() ? "Atmos" : "Atmos " + ch, BLUE, 0x2E, 28), wrap(0));
                codec = codec.replace("Atmos", "").trim();
            } else if (!chLabel.isEmpty()) {
                soundChips.addView(chip(a, chLabel, 0xFFF4F4F6, 0x1F, 28), wrap(0));
            }
            soundCodec.setText(codec);
            soundCodec.setVisibility(codec.isEmpty() ? View.GONE : View.VISIBLE);
            soundRow.setVisibility(sn.isEmpty() ? View.GONE : View.VISIBLE);
            // rodapé: tamanho, serviço, melhor
            size.setText(SourceItem.sizeLabel(it.sizeGb));
            if (svc != null) { foot.removeView(svc); svc = null; }
            String sv = serviceChipLabel(it.service);
            if (!sv.isEmpty()) {
                svc = px(a, sv, 28, 0xFFF4F4F6, 600);
                svc.setSingleLine(true);
                svc.setPadding(u(16), u(6), u(16), u(6));
                GradientDrawable o = Ui.round(0, u(12));
                o.setStroke(Math.max(1, u(2)), 0x99FFFFFF);
                svc.setBackground(o);
                foot.addView(svc, 1, wrap(u(14)));
            }
            boolean used = it.inUse();   // esbatido, mas continua a poder escolher-se (o aro do foco fica inteiro)
            for (int i = 0; i < getChildCount(); i++) if (getChildAt(i) != foot) getChildAt(i).setAlpha(used ? 0.4f : 1f);
            size.setAlpha(used ? 0.4f : 1f);
            if (used) { state.setText(Tr.t("Em uso").toUpperCase(Locale.ROOT)); state.setTextColor(AMBER); }
            else if (isBest) { state.setText("★ " + Tr.t("Melhor").toUpperCase(Locale.ROOT)); state.setTextColor(GREEN); }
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
