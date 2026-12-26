package io.github.gabrielxyz404.gabiflix.tv;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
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
 * Janela de fontes da TV (1920x1080), desenho A do dono (26/12), igual ao do telemóvel (ui/js/v-fontes.js): cartaz, título e «Tocar a melhor» em cima; a língua do áudio
 * («Todos» e as que estas fontes têm); por baixo uma grelha, 3 por linha, com rolagem vertical (a melhor fonte primeiro). Cada cartão: o tamanho, a imagem e o som, as línguas,
 * o serviço e o estado. Só o que o addon disse. A língua escolhida fica para o perfil, e o leitor abre nela.
 * As fontes chegam aos poucos (um addon de cada vez): entram por diferença de listas, por isso o foco não salta. Torrents sem link direto não aparecem: não tocam.
 */
final class SourcePicker {

    interface OnPick { void pick(Conta.Source s); }

    private static final int COLS = 3, CARD_H = 124;   // CARD_H: só até haver cartões; depois a altura é a do cartão mais cheio (CardAdapter.fitHeight)

    private final Activity a;
    private final Dialog d;
    private final float S;
    private final OnPick onPick;
    private final ImageView poster;
    private final LinearLayout audRow;
    private final android.widget.HorizontalScrollView audBox;
    private final Map<String, TextView> audChips = new java.util.LinkedHashMap<>();   // código ("" = Todos) -> botão, pela ordem em que chegaram
    private final TextView audNote;
    private String aud = "";   // a língua escolhida (PT, EN…); vazio = todas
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
        SourceItem.setAudioPref(AudioPref.current(a));   // língua do áudio do perfil em uso
        SourceItem.setBusy(null);   // até a conta responder, nada em uso
        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        S = Math.max(0.3f, Math.min(dm.widthPixels / 1920f, dm.heightPixels / 1080f));
        d = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);

        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(0xFF000000);
        // cabeçalho: título grande e «N fontes · ano · duração» à esquerda; «Tocar a melhor» à direita
        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        poster = new ImageView(a);
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setBackground(Ui.round(0xFF17171C, u(14)));
        poster.setClipToOutline(true);
        poster.setVisibility(View.GONE);
        LinearLayout.LayoutParams pol = new LinearLayout.LayoutParams(u(100), u(150));
        pol.rightMargin = u(32);
        header.addView(poster, pol);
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
        bestBtn.setSingleLine(false);
        bestBtn.setMaxLines(2);
        paintBest();
        bestBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, 28 * S);
        TvHomeActivity.outfit(bestBtn, 700);
        // vermelho com letras brancas; com o foco fica branco com aro vermelho e cresce um pouco
        bestBtn.setIconColors(0xFFFFFFFF, 0xFF0B0B0F);
        bestBtn.setTextColor(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{0xFF0B0B0F, 0xFFFFFFFF}));
        GradientDrawable bon = Ui.round(0xFFFFFFFF, u(30)); bon.setStroke(Math.max(2, u(4)), 0xFFE2323A);
        StateListDrawable bs = new StateListDrawable();
        bs.addState(new int[]{android.R.attr.state_focused}, bon);
        bs.addState(new int[]{}, Ui.round(0xFFD92D35, u(30)));
        bestBtn.setBackground(bs);
        bestBtn.setOnFocusChangeListener((v, has) -> { v.setScaleX(has ? 1.05f : 1f); v.setScaleY(has ? 1.05f : 1f); });
        bestBtn.setOnClickListener(v -> { if (bestItem != null) choose(bestItem, true); });
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, u(104));
        bl.leftMargin = u(24);
        header.addView(bestBtn, bl);
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        hl.leftMargin = Ui.safeX(a); hl.rightMargin = Ui.safeX(a); hl.topMargin = Math.max(u(54), Ui.safeY(a));   // zona segura (5 %)
        root.addView(header, hl);

        // a língua do áudio
        audRow = new LinearLayout(a);
        audRow.setOrientation(LinearLayout.HORIZONTAL);
        audRow.setGravity(Gravity.CENTER_VERTICAL);
        audRow.setClipChildren(false);
        audRow.setClipToPadding(false);
        audRow.setPadding(Ui.safeX(a), u(10), Ui.safeX(a), u(10));
        audNote = px(a, "", 26, 0xFFE9C46A, 500);
        audNote.setSingleLine(true);
        audNote.setVisibility(View.GONE);
        audRow.addView(audNote, wrap(u(12)));
        audBox = new android.widget.HorizontalScrollView(a);
        audBox.setHorizontalScrollBarEnabled(false);
        audBox.setClipChildren(false);
        audBox.setFocusable(false);
        audBox.addView(audRow);
        FrameLayout.LayoutParams al = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, u(92), Gravity.TOP);
        al.topMargin = Math.max(u(54), Ui.safeY(a)) + u(158);
        root.addView(audBox, al);
        aud = audPrefs().getString(audKey(), "");
        paintAud(new java.util.LinkedHashMap<>(), false);

        banner = px(a, "", 30, 0xFFFFD45A, 600);
        banner.setGravity(Gravity.CENTER_VERTICAL);
        banner.setMaxLines(2);
        banner.setPadding(u(28), u(16), u(28), u(16));
        GradientDrawable bbg = Ui.round(0xF22B2410, u(18)); bbg.setStroke(Math.max(1, u(2)), 0x99FFD45A);
        banner.setBackground(bbg);
        banner.setVisibility(View.GONE);
        FrameLayout.LayoutParams wl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, u(BANNER_H), Gravity.TOP);
        wl.leftMargin = Ui.safeX(a); wl.rightMargin = Ui.safeX(a); wl.topMargin = al.topMargin + u(96);
        root.addView(banner, wl);

        head = px(a, Tr.t("A procurar fontes…"), 24, 0xFF8A8A96, 500);
        FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        ml.leftMargin = Ui.safeX(a); ml.topMargin = al.topMargin + u(140);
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
        el.topMargin = al.topMargin + u(100);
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
        gl.topMargin = al.topMargin + u(92);
        root.addView(grid, gl);
        d.setContentView(root);

        // o comando anda por linhas e colunas dos cartões (sem saltos entre secções): baixo da última linha de 4K vai à 1.ª do 1080p (mesma coluna, ou a última da linha);
        // cima da 1.ª linha -> as línguas -> «Tocar a melhor»; baixo faz o caminho contrário, até à fonte recomendada; esquerda/direita param nas pontas da linha
        d.setOnKeyListener((dlg, code, ev) -> {
            if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
            View f = d.getCurrentFocus();
            if (code == KeyEvent.KEYCODE_DPAD_DOWN && f == bestBtn) { moved = true; if (!focusAud()) focusFirstSource(); return true; }
            if (f != null && f.getParent() == audRow) {   // línguas: esquerda e direita entre elas, baixo para as fontes, cima para «Tocar a melhor»
                moved = true;
                int i = audRow.indexOfChild(f);
                if (code == KeyEvent.KEYCODE_DPAD_LEFT) { if (i > 0) audRow.getChildAt(i - 1).requestFocus(); return true; }
                if (code == KeyEvent.KEYCODE_DPAD_RIGHT) { View n = audRow.getChildAt(i + 1); if (n != null && n.isFocusable()) n.requestFocus(); return true; }
                if (code == KeyEvent.KEYCODE_DPAD_DOWN) { focusFirstSource(); return true; }
                if (code == KeyEvent.KEYCODE_DPAD_UP) { if (bestBtn.getVisibility() == View.VISIBLE) bestBtn.requestFocus(); return true; }
                return false;
            }
            if (code >= KeyEvent.KEYCODE_DPAD_UP && code <= KeyEvent.KEYCODE_DPAD_RIGHT) moved = true;   // já anda na lista: o aviso que chegue depois não lhe tira o foco
            if (!(f instanceof Card)) return false;
            int p = grid.getChildAdapterPosition(f);
            if (p < 0) return false;
            int dr = code == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : code == KeyEvent.KEYCODE_DPAD_UP ? -1 : 0;
            int dc = code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 0;
            if (dr == 0 && dc == 0) return false;
            int t = cards.move(p, dr, dc);
            if (t == CardAdapter.TOP) { grid.scrollToPosition(0); if (focusAud()) return true; if (bestBtn.getVisibility() == View.VISIBLE) { grid.scrollToPosition(0); bestBtn.requestFocus(); } return true; }
            if (t >= 0) focusPos(t, true);
            return true;
        });
    }

    private static final int GAP = 28, BANNER_H = 84, GRID_SHIFT = 92;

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

    private void open(SourceItem it) { TvBase.audioFiltro = aud.equals("Multi") || aud.length() < 2 ? "" : aud.substring(0, 2).toLowerCase(Locale.ROOT); d.dismiss(); onPick.pick(it.src); }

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

    /** ano/duração e o cartaz; ambos opcionais */
    void setInfo(String subText, String posterUrl) {
        sub = subText == null ? "" : subText;
        paintInfo();
        if (posterUrl != null && !posterUrl.isEmpty()) { poster.setVisibility(View.VISIBLE); Ui.imageSized(poster, posterUrl, u(100), u(150), "fontes-cartaz"); }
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
        Map<String, Integer> have = new java.util.LinkedHashMap<>();
        for (SourceItem it : SourceItem.visible(parsedAll, finished)) for (String c : SourceTags.langCodes(it.langs)) have.put(c, (have.containsKey(c) ? have.get(c) : 0) + 1);
        if (finished && !aud.isEmpty() && !have.containsKey(aud)) {   // a língua guardada não existe neste título: mostram-se todas, e diz-se (a preferência fica)
            audNote.setText(Tr.f("Sem fontes em %s: mostram-se todas", audName(aud)));
            audNote.setVisibility(View.VISIBLE);
            aud = "";
        }
        paintAud(have, finished);
        if (!aud.isEmpty()) {
            List<SourceItem> so = new ArrayList<>();
            for (SourceItem it : parsedAll) if (SourceTags.langCodes(it.langs).contains(aud)) so.add(it);
            parsedAll = so;
        }
        final List<SourceItem.Section> secs = SourceItem.sections(parsedAll, finished);   // 4K e 1080p, as 5 melhores de cada (720p e abaixo só se não houver mais nada)
        final List<Object> rows = new ArrayList<>();
        List<SourceItem> shown = new ArrayList<>();
        int totalAll = 0;
        for (SourceItem.Section sc : secs) { rows.add(sc); rows.addAll(sc.items); shown.addAll(sc.items); totalAll += sc.total; }
        bestItem = SourceItem.best(shown);   // o mesmo critério que ordena as secções
        count = shown.size(); total = totalAll;
        paintInfo();
        paintBest();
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

    // ---------- a língua do áudio ----------

    private android.content.SharedPreferences audPrefs() { return a.getSharedPreferences("gf-fontes-aud", Context.MODE_PRIVATE); }
    private static String audKey() { return "p-" + (Perfis.id() == null ? "" : Perfis.id()); }

    private static String audName(String c) {
        switch (c) {
            case "": return Tr.t("Todos");
            case "PT": return Tr.t("Português");
            case "PT-BR": return Tr.t("Português (Brasil)");
            case "EN": return Tr.t("Inglês");
            case "DE": return Tr.t("Alemão");
            case "FR": return Tr.t("Francês");
            case "ES": return Tr.t("Espanhol");
            case "IT": return Tr.t("Italiano");
            case "JA": return Tr.t("Japonês");
            case "KO": return Tr.t("Coreano");
            case "RU": return Tr.t("Russo");
            case "Multi": return Tr.t("Várias línguas");
            default: return c;
        }
    }

    /** os botões das línguas: os que já lá estão não mudam de sítio (nada foge debaixo do foco); os novos entram no fim, primeiro a língua do perfil e as que têm mais fontes */
    private void paintAud(Map<String, Integer> have, boolean finished) {
        final String pref = SourceItem.audioPref();
        List<String> novos = new ArrayList<>(have.keySet());
        if (!aud.isEmpty() && !novos.contains(aud)) novos.add(aud);
        java.util.Collections.sort(novos, (x, y) -> {
            int px = x.equals(aud) ? 0 : !pref.isEmpty() && x.toLowerCase(Locale.ROOT).startsWith(pref) ? 1 : x.equals("Multi") ? 3 : 2, py = y.equals(aud) ? 0 : !pref.isEmpty() && y.toLowerCase(Locale.ROOT).startsWith(pref) ? 1 : y.equals("Multi") ? 3 : 2;
            return px != py ? px - py : (have.containsKey(y) ? have.get(y) : 0) - (have.containsKey(x) ? have.get(x) : 0);
        });
        novos.add(0, "");
        for (java.util.Iterator<Map.Entry<String, TextView>> i = audChips.entrySet().iterator(); i.hasNext(); ) {
            Map.Entry<String, TextView> e = i.next();
            if (!novos.contains(e.getKey()) && !e.getValue().isFocused()) { audRow.removeView(e.getValue()); i.remove(); }
        }
        for (final String c : novos) {
            TextView t = audChips.get(c);
            if (t == null) {
                t = px(a, "", 28, 0xFFF4F4F6, 600);
                t.setSingleLine(true);
                t.setGravity(Gravity.CENTER);
                t.setPadding(u(32), 0, u(32), 0);
                t.setFocusable(true);
                t.setClickable(true);
                t.setOnFocusChangeListener((v, has) -> { v.setScaleX(has ? 1.06f : 1f); v.setScaleY(has ? 1.06f : 1f); });
                t.setOnClickListener(v -> setAud(c));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, u(68));
                lp.rightMargin = u(14);
                audRow.addView(t, audRow.getChildCount() - 1, lp);   // antes do aviso, que é sempre o último
                audChips.put(c, t);
            }
            boolean on = c.equals(aud);
            int n = have.containsKey(c) ? have.get(c) : 0;
            android.text.SpannableString txt = new android.text.SpannableString(audName(c) + (n > 0 ? "  " + n : ""));
            if (n > 0) txt.setSpan(new android.text.style.ForegroundColorSpan(on ? 0xFF55555F : 0xFFA1A1AA), audName(c).length(), txt.length(), 0);
            if (!txt.toString().equals(t.getText().toString()) || t.isSelected() != on || t.getBackground() == null) {
                t.setText(txt);
                t.setSelected(on);
                t.setTextColor(on ? 0xFF000000 : 0xFFF4F4F6);
                GradientDrawable foc = Ui.round(on ? 0xFFFFFFFF : 0xFF34343E, u(34));
                foc.setStroke(Math.max(2, u(4)), on ? 0xFFE2323A : 0xFFFFFFFF);
                StateListDrawable sd = new StateListDrawable();
                sd.addState(new int[]{android.R.attr.state_focused}, foc);
                sd.addState(new int[]{}, Ui.round(on ? 0xFFF4F4F6 : 0xFF1C1C22, u(34)));
                t.setBackground(sd);
                t.setContentDescription(Tr.t("Áudio") + ": " + audName(c));
            }
        }
        boolean show = !finished || have.size() > 1 || !aud.isEmpty() || audNote.getVisibility() == View.VISIBLE;
        audBox.setVisibility(show ? View.VISIBLE : View.INVISIBLE);
    }

    private void setAud(String c) {
        if (c.equals(aud)) { if (c.isEmpty()) return; c = ""; }   // carregar outra vez na escolhida volta a «Todos»
        aud = c;
        audNote.setVisibility(View.GONE);
        audPrefs().edit().putString(audKey(), c).apply();
        moved = true;
        if (lastAll != null) { update(lastAll, lastFinished); grid.scrollToPosition(0); }
        else paintAud(new java.util.LinkedHashMap<>(), false);
    }

    private boolean focusAud() {
        TextView t = audBox.getVisibility() == View.VISIBLE ? audChips.get(aud) : null;
        return t != null && t.requestFocus();
    }

    /** «Tocar a melhor» e, por baixo em letra pequena, qual é */
    private void paintBest() {
        String t = Tr.t("Tocar a melhor"), sub = "";
        if (bestItem != null) {
            List<String> p = new ArrayList<>();
            if (!aud.isEmpty()) p.add(audName(aud));
            if (!bestItem.quality.isEmpty()) p.add(bestItem.quality);
            if (!bestItem.hdrFmt.isEmpty() && aud.isEmpty()) p.add(bestItem.hdrFmt);
            String z = SourceItem.sizeLabel(bestItem.sizeGb);
            if (!z.isEmpty()) p.add(z);
            sub = join(p);
        }
        android.text.SpannableString x = new android.text.SpannableString(sub.isEmpty() ? t : t + "\n" + sub);
        if (!sub.isEmpty()) x.setSpan(new android.text.style.RelativeSizeSpan(0.82f), t.length() + 1, x.length(), 0);
        bestBtn.setText(x);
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
                TextView n = px(a, "", 42, 0xFFF4F4F6, 800);
                n.setSingleLine(true);
                TextView c = px(a, "", 28, 0xFFA1A1AA, 500);
                c.setSingleLine(true);
                row.addView(n, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cl.leftMargin = u(20); cl.bottomMargin = u(4);
                row.addView(c, cl);
                RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMargins(u(GAP / 2f), u(8), u(GAP / 2f), u(2));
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

    private static final int AMBER = 0xFFFFD45A, GREEN = 0xFF4ADE80, GREY = 0xFFA1A1AA;

    private LinearLayout.LayoutParams wrap(int left) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = left;
        return lp;
    }

    /** o raio: esta fonte abre logo */
    private final class Raio extends View {
        private final android.graphics.Path p = new android.graphics.Path();
        private final Paint k = new Paint(Paint.ANTI_ALIAS_FLAG);
        Raio(Context c) {
            super(c);
            float e = u(32) / 24f;
            float[] v = {13, 3, 5, 13.5f, 11, 13.5f, 10, 21, 18, 10.5f, 12, 10.5f};
            for (int i = 0; i < v.length; i += 2) if (i == 0) p.moveTo(v[0] * e, v[1] * e); else p.lineTo(v[i] * e, v[i + 1] * e);
            p.close();
            k.setStyle(Paint.Style.STROKE);
            k.setStrokeWidth(2 * e);
            k.setStrokeJoin(Paint.Join.ROUND);
            k.setColor(GREEN);
        }
        @Override protected void onDraw(Canvas c) { c.drawPath(p, k); }
    }

    /** o cartão: tamanho à esquerda, imagem e som por cima de línguas e serviço, e o estado à direita; com o foco clareia, ganha aro branco e cresce um pouco (110 ms) */
    private final class Card extends LinearLayout {
        final TextView size, kind, meta, state;
        final View raio;

        Card(Context c) {
            super(c);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(u(28), u(20), u(26), u(20));
            setFocusable(true);
            setClickable(true);
            if (android.os.Build.VERSION.SDK_INT >= 26) setDefaultFocusHighlightEnabled(false);   // sem o realce claro do sistema por cima
            GradientDrawable on = Ui.round(0xFF2C2C35, u(22));
            on.setStroke(Math.max(2, u(4)), 0xFFFFFFFF);
            StateListDrawable sd = new StateListDrawable();
            sd.addState(new int[]{android.R.attr.state_focused}, on);
            sd.addState(new int[]{}, Ui.round(0xFF131318, u(22)));
            setBackground(sd);
            size = px(c, "", 36, 0xFFF4F4F6, 700);
            size.setSingleLine(true);
            addView(size, new LayoutParams(u(136), ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout info = new LinearLayout(c);
            info.setOrientation(VERTICAL);
            kind = px(c, "", 28, 0xFFF4F4F6, 600);
            kind.setSingleLine(true);
            kind.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(kind);
            meta = px(c, "", 25, 0xFFA1A1AA, 500);
            meta.setSingleLine(true);
            meta.setEllipsize(TextUtils.TruncateAt.END);
            LayoutParams ml = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ml.topMargin = u(10);
            info.addView(meta, ml);
            LayoutParams il = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            il.leftMargin = u(14);
            addView(info, il);
            state = px(c, "", 26, GREY, 600);
            state.setSingleLine(true);
            addView(state, wrap(u(12)));
            raio = new Raio(c);
            LayoutParams rl = new LayoutParams(u(32), u(32));
            rl.leftMargin = u(12);
            addView(raio, rl);
        }

        void bind(SourceItem it, boolean isBest) {
            SourceTags g = SourceTags.of(it.src.name, it.src.title);
            String z = SourceItem.sizeLabel(it.sizeGb);
            int sp = z.lastIndexOf(' ');
            android.text.SpannableString zs = new android.text.SpannableString(z.isEmpty() ? "–" : z);
            if (sp > 0) { zs.setSpan(new android.text.style.RelativeSizeSpan(0.62f), sp, z.length(), 0); zs.setSpan(new android.text.style.ForegroundColorSpan(GREY), sp, z.length(), 0); }
            size.setText(zs);
            // imagem e som
            List<String> p = new ArrayList<>();
            if (it.not4k) p.add(Tr.t("não é 4K"));
            if (it.upscaled) p.add(Tr.t("ampliado"));
            String hdr = it.hdrFmt == null ? "" : it.hdrFmt;
            if (!hdr.isEmpty()) p.add(!hdr.startsWith("DV + ") && !hdr.startsWith("Dolby") ? hdr : g.sound.isEmpty() ? "Dolby Vision" : "DV");   // com o som ao lado, «DV»: o nome inteiro cortava o som
            if (!g.sound.isEmpty()) p.add(p.isEmpty() && Character.isDigit(g.sound.charAt(0)) ? Tr.t("Som") + " " + g.sound : g.sound);
            kind.setText(p.isEmpty() ? (it.type.isEmpty() ? Tr.t("Fonte") : it.type) : join(p));
            // línguas (as que se procuram: a branco) e serviço
            List<String> lc = SourceTags.langCodes(it.langs);
            String langs = lc.size() == 1 && lc.get(0).equals("Multi") ? Tr.t("Várias línguas") : join(lc), sv = serviceChipLabel(it.service);
            List<String> r = new ArrayList<>();
            if (!langs.isEmpty()) r.add(langs);
            if (!sv.isEmpty()) r.add(sv);
            if (!p.isEmpty() && !it.type.isEmpty()) r.add(it.type);
            android.text.SpannableString ms = new android.text.SpannableString(join(r));
            if (!langs.isEmpty()) ms.setSpan(new android.text.style.ForegroundColorSpan(0xFFF4F4F6), 0, langs.length(), 0);
            meta.setText(ms);
            boolean used = it.inUse();   // esbatido, mas continua a poder escolher-se (o aro do foco fica inteiro)
            for (int i = 0; i < getChildCount(); i++) if (getChildAt(i) != state) getChildAt(i).setAlpha(used ? 0.45f : 1f);
            state.setText(used ? Tr.t("Em uso") : isBest ? "★" : it.cached ? "" : Tr.t("A preparar"));
            state.setTextColor(used ? AMBER : isBest ? GREEN : GREY);
            state.setVisibility(state.length() == 0 ? View.GONE : View.VISIBLE);
            raio.setVisibility(state.length() == 0 ? View.VISIBLE : View.GONE);
            setScaleX(isFocused() ? 1.03f : 1f); setScaleY(isFocused() ? 1.03f : 1f);
        }

        @Override
        protected void onFocusChanged(boolean gained, int direction, android.graphics.Rect prev) {
            super.onFocusChanged(gained, direction, prev);
            float sc = gained ? 1.03f : 1f;
            animate().scaleX(sc).scaleY(sc).setDuration(110).start();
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
