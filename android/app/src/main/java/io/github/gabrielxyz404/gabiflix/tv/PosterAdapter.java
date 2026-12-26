package io.github.gabrielxyz404.gabiflix.tv;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;

import androidx.recyclerview.widget.DiffUtil;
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

    final List<JSONObject> items = new ArrayList<>();
    boolean numbered, progress;
    boolean seals;           // selo de progresso das séries (os «Continuar a ver» têm-no sempre; o Mais Tarde liga-o)
    private static final Object SEAL = new Object();   // só o selo se redesenha (nem a capa nem o foco mexem)
    boolean timeline;        // linha do tempo da Marvel: ponto (vermelho filme, azul série) e ano da história por cima do cartão, número no canto (1, 2, 3… pela ordem) e «Filme»/«Série» por baixo
    FocusItem onFocusItem;
    /** se definido, o clique chama isto em vez de abrir a página do título */
    interface Opener { void on(JSONObject item); }
    Opener opener;
    LongPress longPress;
    private final int w, h;

    int accent;              // cor do anel de seleção (0 = branco)
    float focusScale;        // 0 = o de sempre
    boolean bigNum;          // numeral grande (Top 10)
    TvPalco.Tema palco;      // página de serviço: cantos, moldura e o número do Top 10 numa etiqueta pequena na cor do serviço (em vez do numeral grande)
    boolean textBase;        // Continuar a ver do Início: o texto numa base lisa por baixo da imagem (letra grande, 28 px de desenho), sem degradê
    boolean numGradient;     // numeral cheio com degradê vertical na cor do serviço
    int numColor1, numColor2;
    int glow;                // cor do brilho suave ao redor do selecionado (0 = nenhum)
    boolean cinema;          // desenho "Cinema" (página do serviço): cantos de 10 dp, contorno claro e o selecionado sobe 6 dp em vez de crescer; Top 10 com números em contorno fino

    private static final DecelerateInterpolator DECEL = new DecelerateInterpolator();
    /** o gestor de pedidos de imagem da tela onde a lista está (obtido uma vez, não a cada título que aparece) */
    private com.bumptech.glide.RequestManager rm;
    private int wPx, hPx;

    PosterAdapter(int wDp, int hDp) { w = wDp; h = hDp; setHasStableIds(false); }

    float scaleFor() { return cinema ? 1f : (focusScale > 0 ? focusScale : 1.07f); }
    private static final int LIFT_DP = 6;
    private static long abriu;   // quando se abriu o último título

    @Override public int getItemViewType(int position) { return bigNum ? (numGradient ? (cinema && position == 9 ? 3 : 2) : 1) : 0; }   // 3: o «10» (dois dígitos) pede mais largura

    @Override public void onAttachedToRecyclerView(@NonNull RecyclerView rv) {
        super.onAttachedToRecyclerView(rv);
        try { rm = com.bumptech.glide.Glide.with(TvImages.safe(rv.getContext())); } catch (Throwable ignored) {}
        wPx = Ui.dp(rv.getContext(), w); hPx = Ui.dp(rv.getContext(), h);
    }

    /** o código do título, qualquer que seja a origem (catálogo, biblioteca, pesquisa) */
    static String keyOf(JSONObject m) { return m.has("_id") ? m.optString("_id") : m.optString("id"); }

    /** o que mostra o cartão mudou? (o Continuar a ver mostra o minuto e o episódio; os outros só o título e a capa) */
    private boolean sameContent(JSONObject a, JSONObject b) {
        if (!a.optString("name").equals(b.optString("name")) || !a.optString("poster").equals(b.optString("poster"))) return false;
        if (!progress) return true;
        JSONObject x = a.optJSONObject("state"), y = b.optJSONObject("state");
        if (x == null || y == null) return x == y;
        return x.optLong("timeOffset") == y.optLong("timeOffset") && x.optLong("duration") == y.optLong("duration")
                && x.optString("video_id", "").equals(y.optString("video_id", ""));
    }

    /**
     * Troca a lista: só mexe nos cartões que mudaram (antes era notifyDataSetChanged: refazia todos os cartões e levava o foco embora).
     * Listas muito diferentes ou vazias dos dois lados trocam de uma vez (comparar 2000 títulos com 2000 outros não compensa).
     */
    private boolean modeDirty;
    private List<String> shown = new ArrayList<>();   // o texto de cada cartão do Continuar a ver como ficou desenhado

    /**
     * Como os cartões desta fileira se desenham (numeral grande do Top 10, barra de progresso do Continuar a ver). A mesma fileira de cartões é
     * reaproveitada por outras listas: se o modo mudou, os cartões que já estão na tela têm de ser refeitos mesmo que o título seja o mesmo.
     */
    void mode(boolean numbered, boolean progress) {
        final boolean big = numbered && palco == null;
        if (this.numbered != numbered || this.bigNum != big || this.progress != progress) modeDirty = true;
        this.numbered = numbered; this.bigNum = big; this.progress = progress;
    }

    void set(List<JSONObject> list) {
        final List<JSONObject> old = new ArrayList<>(items);
        final List<JSONObject> now = list == null ? new ArrayList<JSONObject>() : new ArrayList<>(list);
        items.clear();
        items.addAll(now);
        // o texto do cartão do Continuar a ver (episódio, nome do episódio, selo) muda sem mudar o estado (chega a lista de episódios): compara-se o que ficou desenhado
        final List<String> oldL = new ArrayList<>(shown), newL = new ArrayList<>();
        if (progress) for (JSONObject m : now) newL.add(continueLabel(m));
        shown = newL;
        if (modeDirty) { modeDirty = false; notifyDataSetChanged(); return; }
        if (old.isEmpty() || now.isEmpty() || (now.size() > 300 && !keyOf(old.get(0)).equals(keyOf(now.get(0))))) { notifyDataSetChanged(); return; }
        DiffUtil.DiffResult r = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override public int getOldListSize() { return old.size(); }
            @Override public int getNewListSize() { return now.size(); }
            @Override public boolean areItemsTheSame(int o, int n) { return keyOf(old.get(o)).equals(keyOf(now.get(n))); }
            @Override public boolean areContentsTheSame(int o, int n) { return sameContent(old.get(o), now.get(n)) && (!progress || (o < oldL.size() && n < newL.size() && oldL.get(o).equals(newL.get(n)))); }
        }, false);
        r.dispatchUpdatesTo(this);
        if (progress || seals) notifyItemRangeChanged(0, items.size(), SEAL);   // viu-se um episódio: o número muda sem mudar o cartão
    }

    @Override
    public void onBindViewHolder(@NonNull H holder, int position, @NonNull List<Object> payloads) {
        if (payloads.contains(SEAL) && payloads.size() == 1 && holder.a == this && position < items.size()) { bindSeal(holder, items.get(position)); return; }
        super.onBindViewHolder(holder, position, payloads);
    }

    /** anel + «4/10», ou «✓ Vista» com a temporada toda vista; filmes e séries sem lista de episódios ficam sem nada */
    void bindSeal(@NonNull H h, JSONObject m) {
        final String id = keyOf(m);
        int[] p = null;
        if ((progress || seals) && "series".equals(m.optString("type"))) {
            p = Conta.progressOf(id);
            if (p == null) Conta.wantEpisodes(id, () -> {
                for (int i = 0; i < items.size(); i++) if (id.equals(keyOf(items.get(i)))) { notifyItemChanged(i, SEAL); break; }
            });
        }
        if (p == null) { if (h.seal != null) h.seal.setVisibility(View.GONE); return; }
        Context c = h.poster.getContext();
        if (h.seal == null) {
            h.seal = Ui.textPx(c, "", 22, true, Ui.TEXT);
            h.seal.setFontFeatureSettings("tnum");
            h.seal.setGravity(Gravity.CENTER_VERTICAL);
            h.seal.setPadding(Ui.du(c, 10), Ui.du(c, 4), Ui.du(c, 14), Ui.du(c, 4));
            h.seal.setCompoundDrawablePadding(Ui.du(c, 8));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
            lp.setMargins(Ui.dp(c, 6), Ui.dp(c, 6), 0, 0);
            h.poster.addView(h.seal, Math.min(3, h.poster.getChildCount()), lp);   // por cima da capa, sem tirar lugar ao que vem depois (barra, nome, marca de seleção)
        }
        boolean all = p[1] >= p[2];
        h.seal.setText(all ? "\u2713 " + Tr.t("Vista") : p[1] + "/" + p[2]);
        h.seal.setTextColor(all ? 0xFF0B0B0F : 0xFFFFFFFF);
        h.seal.setBackground(Ui.round(all ? 0xFFF4F4F6 : 0xD108080A, Ui.du(c, 30)));
        h.seal.setCompoundDrawables(all ? null : new SealRing(Ui.du(c, 24), p[1] / (float) p[2]), null, null, null);
        h.seal.setVisibility(View.VISIBLE);
    }

    static final class H extends RecyclerView.ViewHolder {
        final FrameLayout poster;
        final TextView num;
        final View bar, fill;
        TextView name;
        TextView label;      // "Continuar a ver": nome do título (e "T1 E3" nas séries) por cima da imagem, acima da linha de progresso
        ImageView img;
        View dot;            // (linha do tempo) o ponto
        TextView t1, t2;     // Continuar a ver do Início: o título (1 linha) e o episódio (mais pequeno, esbatido) POR BAIXO da imagem, fora do cartão
        boolean animating;
        View glowView;
        PosterAdapter a;     // o adaptador a que está ligado AGORA (o pool de vistas é partilhado entre fileiras)
        TextView seal;
        H(View root, FrameLayout p, TextView n, View b, View f) { super(root); poster = p; num = n; bar = b; fill = f; }
    }

    @NonNull @Override
    public H onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        Context c = parent.getContext();
        FrameLayout p = Ui.poster(c, w, h);
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(Ui.dp(c, w), Ui.dp(c, h));
        int m = Ui.dp(c, palco != null ? 5 : 7);
        lp.setMargins(m, m, m, m);
        p.setLayoutParams(lp);
        TextView num = bigNum ? (numGradient ? new GradientText(c, numColor1, numColor2) : Ui.text(c, "", 15, true, Ui.TEXT)) : Ui.text(c, "", 15, true, Ui.TEXT);
        num.setGravity(Gravity.CENTER);
        num.setFontFeatureSettings("tnum");
        if (!bigNum) { num.setBackground(Ui.round(0xE6000000, Ui.dp(c, 6))); num.setPadding(Ui.dp(c, 8), Ui.dp(c, 4), Ui.dp(c, 8), Ui.dp(c, 4)); }
        FrameLayout.LayoutParams nl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        nl.setMargins(Ui.dp(c, 6), Ui.dp(c, 6), 0, 0);
        if (bigNum) { nl.gravity = Gravity.BOTTOM | Gravity.START; nl.setMargins(0, 0, 0, Ui.dp(c, 2)); }
        p.addView(num, nl);
        View bar = new View(c);
        bar.setBackgroundColor(0x99000000);
        final int barH = textBase ? Ui.du(c, 8) : Ui.dp(c, 5), barM = textBase ? 0 : Ui.dp(c, 8);
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, barH, Gravity.BOTTOM);
        bl.setMargins(barM, 0, barM, barM);
        p.addView(bar, bl);
        View fill = new View(c);
        fill.setBackgroundColor(TvTopBar.RED);
        FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(0, barH, Gravity.BOTTOM | Gravity.START);
        fl.setMargins(barM, 0, 0, barM);
        p.addView(fill, fl);
        TextView lab = textBase ? Ui.textPx(c, "", 28, true, Ui.TEXT) : Ui.text(c, "", 12, true, Ui.TEXT);
        TvHomeActivity.outfit(lab, 600);
        lab.setMaxLines(textBase ? 2 : 3);
        lab.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if (textBase) {
            lab.setPadding(Ui.du(c, 14), Ui.du(c, 8), Ui.du(c, 14), Ui.du(c, 24));   // por baixo fica a barra de progresso (8 px)
            lab.setBackgroundColor(0xFF16161C);
        } else {
            lab.setPadding(Ui.dp(c, 8), Ui.dp(c, 16), Ui.dp(c, 8), Ui.dp(c, 16));
            lab.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xE6000000, 0x00000000}));
        }
        lab.setVisibility(View.GONE);
        p.addView(lab, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        if (cinema) { p.setBackground(Ui.round(Ui.CARD, Ui.dp(c, 10))); p.setForeground(Ui.focusRingSolid(c, 10, 3, Ui.INK)); }
        else if (accent != 0) p.setForeground(Ui.focusRing(c, 8, accent));
        if (palco != null) palco(c, p, num);
        View glowView = p;
        if (bigNum) { // numeral grande ao lado (contornado) ou por trás do pôster (degradê, o pôster cobre parte dele)
            int side = numGradient ? (cinema ? (viewType == 3 ? 122 : 64) : 44) : 62;
            lp.width = Ui.dp(c, w + side);
            p.setLayoutParams(lp);
            p.setBackground(null); p.setClipToOutline(false); p.setForeground(null);
            for (int k = 0; k < 2; k++) {
                FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(k == 1 ? Ui.dp(c, w) : ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
                ml.leftMargin = Ui.dp(c, side);
                p.getChildAt(k).setLayoutParams(ml);
            }
            View im = p.getChildAt(1);
            im.setBackground(Ui.round(Ui.CARD, Ui.dp(c, cinema ? 10 : 8))); im.setClipToOutline(true);
            // View.setForeground só existe no Android 6 em diante; antes disso o numeral grande fica sem o anel de foco no pôster (o resto do cartão mantém o realce)
            // O aro vai no estado «ativado»: o filho não herda o foco do cartão (duplicateParentState ligado depois de a vista já estar no pai não avisa o pai, e o aro nunca aparecia: bug do Top 10)
            if (android.os.Build.VERSION.SDK_INT >= 23) im.setForeground(Ui.focusRingActivated(c, cinema ? 10 : 8, 3, cinema ? Ui.INK : accent != 0 ? accent : 0xFFFFFFFF));
            if (p instanceof Ui.PosterFrame) ((Ui.PosterFrame) p).numBehind(numGradient);   // o pôster fica por cima do numeral pela ordem de desenho (sem elevação nem sombra)
            glowView = im;
        }
        View root = p;
        TextView t1 = null, t2 = null;
        if (textBase) {   // a coluna do cartão: a imagem (com o anel de foco, só à volta dela) e por baixo o texto, sem caixa nem fundo
            LinearLayout col = new LinearLayout(c);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setClipChildren(false);
            RecyclerView.LayoutParams cl = new RecyclerView.LayoutParams(lp.width, lp.height + Ui.du(c, 84));
            cl.setMargins(lp.leftMargin, lp.topMargin, lp.rightMargin, lp.bottomMargin);
            col.setLayoutParams(cl);
            p.setLayoutParams(new LinearLayout.LayoutParams(lp.width, lp.height));
            col.addView(p);
            t1 = Ui.textPx(c, "", 28, true, 0xFFF2F2F5);
            TvHomeActivity.outfit(t1, 600);
            t2 = Ui.textPx(c, "", 22, false, 0x99FFFFFF);
            for (TextView t : new TextView[]{t1, t2}) { t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END); }
            LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            l1.topMargin = Ui.du(c, 12);
            col.addView(t1, l1);
            col.addView(t2, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            root = col;
        }
        View dotV = null;
        if (timeline && !textBase) {   // a coluna: ano com ponto por cima, o cartão (com o anel de foco) e o tipo por baixo
            LinearLayout col = new LinearLayout(c);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setClipChildren(false);
            int headH = Ui.dp(c, 24), kindH = Ui.dp(c, 22);
            RecyclerView.LayoutParams cl = new RecyclerView.LayoutParams(lp.width, lp.height + headH + kindH);
            cl.setMargins(lp.leftMargin, lp.topMargin, lp.rightMargin, lp.bottomMargin);
            col.setLayoutParams(cl);
            p.setLayoutParams(new LinearLayout.LayoutParams(lp.width, lp.height));
            LinearLayout head = new LinearLayout(c);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            dotV = new View(c);
            dotV.setBackground(Ui.round(0xFFE23B3B, Ui.dp(c, 6)));
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(Ui.dp(c, 12), Ui.dp(c, 12));
            dl.setMargins(Ui.dp(c, 2), 0, Ui.dp(c, 6), 0);
            head.addView(dotV, dl);
            t1 = Ui.text(c, "", 15, false, 0xFFB99EA1);   // ano: cor secundária, sem negrito
            t1.setFontFeatureSettings("tnum");
            t1.setSingleLine(true);
            head.addView(t1, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            col.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, headH));
            col.addView(p);
            t2 = Ui.text(c, "", 14, false, 0xFFE6CFD1);
            t2.setPadding(Ui.dp(c, 2), Ui.dp(c, 4), 0, 0);
            col.addView(t2, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, kindH));
            root = col;
        }
        H holder = new H(root, p, num, bar, fill);
        holder.t1 = t1; holder.t2 = t2; holder.dot = dotV;
        holder.a = this;
        holder.glowView = glowView;
        holder.label = lab;
        holder.name = (TextView) p.getChildAt(0);
        holder.img = (ImageView) p.getChildAt(1);
        p.setOnFocusChangeListener((x, has) -> {
            float sc = has ? holder.a.scaleFor() : 1f;
            if (holder.a.cinema) {
                // o selecionado sobe 6 dp (a capa, não o número do Top 10); o aro claro e a sombra vêm do foco e da elevação
                View lifted = holder.a.bigNum ? holder.glowView : x;
                lifted.animate().translationY(has ? -Ui.dp(x.getContext(), LIFT_DP) : 0f).setDuration(110).setInterpolator(DECEL).withEndAction(() -> holder.animating = false).start();
            } else x.animate().scaleX(sc).scaleY(sc).setDuration(110).setInterpolator(DECEL).withEndAction(() -> holder.animating = false).start();
            holder.animating = true;
            if (holder.a.bigNum && holder.glowView != null) holder.glowView.setActivated(has);   // o aro do cartaz do Top 10
            int pos = holder.getBindingAdapterPosition();
            if (pos < 0 || pos >= holder.a.items.size()) return;
            if (has) {
                Rumo ru = rumo(rvOf(x));
                if (ru != null && ru.want == pos) ru.want = -1;   // só quando chegou ao destino: a meio do caminho a lista pode pousar o foco noutro cartão, e a conta não pode recomeçar daí
                TvPerf.nav(holder.a, pos, holder.a.items.size(), holder.a.items.get(pos).optString("name"));
            }
            if (holder.a.onFocusItem != null) holder.a.onFocusItem.on(holder.a.items.get(pos), pos, has);
            if (holder.a.opener == null) TvPrefetch.focus(c, holder.a.items.get(pos), has);   // o foco parou 400 ms num título: a ficha dele aquece em fundo (só cartões que abrem a ficha)
        });
        p.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            pos = destino(rvOf(v), pos);   // seta e OK de seguida: abre o título para onde se ia, não o anterior
            if (pos < 0 || pos >= holder.a.items.size()) return;
            long agora = android.os.SystemClock.uptimeMillis();
            if (agora - abriu < 700) return;   // dois OK seguidos abriam a ficha duas vezes (e era preciso voltar duas vezes)
            abriu = agora;
            if (holder.a.opener != null) holder.a.opener.on(holder.a.items.get(pos)); else open((Activity) c, holder.a.items.get(pos));
        });
        // segurar OK (meio segundo) (ou o botão ☰) num "Continuar assistindo": opção de remover
        p.setLongClickable(false);
        final boolean[] held = {false};
        final Runnable[] timer = {null};
        p.setOnKeyListener((v, code, ev) -> {
            int pos = holder.getBindingAdapterPosition();
            // esquerda/direita dentro de uma fileira: o vizinho é sempre o título ao lado (não depende de o sistema o encontrar pela posição no ecrã)
            if ((code == android.view.KeyEvent.KEYCODE_DPAD_LEFT || code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) && pos >= 0) {
                if (ev.getAction() != android.view.KeyEvent.ACTION_DOWN) return false;
                ViewGroup par = rvOf(v);
                if (par == null) return false;
                if (par instanceof RecyclerView && ((RecyclerView) par).getLayoutManager() instanceof Linear
                        && ((LinearLayoutManager) ((RecyclerView) par).getLayoutManager()).getOrientation() == LinearLayoutManager.HORIZONTAL) {
                    RecyclerView rv = (RecyclerView) par;
                    int base = destino(rv, pos);
                    int t = base + (code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
                    if (t < 0 || t >= holder.a.items.size()) return base != pos;   // nas pontas decide a tela (mas não com o foco ainda a caminho: a procura do sistema levava-o para outra fileira)
                    focusAt(rv, t);
                    return true;
                }
                return false;
            }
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

    /** cartão da página de serviço: os cantos do serviço, a moldura clara do CineTime e a etiqueta do número */
    private void palco(Context c, FrameLayout p, TextView num) {
        final int r = Ui.du(c, palco.raio);
        p.setBackground(Ui.round(palco.moldura ? 0xFFE8DCC0 : Ui.CARD, r));
        if (palco.moldura) { int m = Ui.du(c, 5); p.setPadding(m, m, m, m); }
        p.setForeground(Ui.focusRingSolid(c, palco.raio / 2f, 3, palco.moldura ? palco.numero : Ui.INK));
        if (bigNum) return;
        num.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 32 * Ui.scale(c));
        num.setTypeface(Ui.inter(c, true));
        num.setTextColor(palco.numero);
        num.setBackground(Ui.round(0xDD000000, Ui.du(c, Math.min(palco.raio, 12))));
        num.setMinWidth(Ui.du(c, 48)); num.setMinHeight(Ui.du(c, 48));
        num.setPadding(Ui.du(c, 8), 0, Ui.du(c, 8), 0);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) num.getLayoutParams();
        lp.setMargins(Ui.du(c, 10), Ui.du(c, 10), 0, 0);
    }

    @Override
    public void onBindViewHolder(@NonNull H holder, int position) {
        JSONObject m = items.get(position);
        holder.a = this;
        float sc = holder.poster.hasFocus() ? scaleFor() : 1f; // reaproveitado: tira o realce que ficou
        if (holder.animating) { holder.poster.animate().cancel(); if (holder.glowView != null) holder.glowView.animate().cancel(); holder.animating = false; }
        if (bigNum && holder.glowView != null) holder.glowView.setActivated(holder.poster.hasFocus());
        if (holder.poster.getScaleX() != sc) { holder.poster.setScaleX(sc); holder.poster.setScaleY(sc); }
        if (cinema) {   // reaproveitado: a altura do realce também se repõe
            View lifted = bigNum ? holder.glowView : holder.poster;
            float ty = holder.poster.hasFocus() ? -Ui.dp(holder.poster.getContext(), LIFT_DP) : 0f;
            if (lifted != null && lifted.getTranslationY() != ty) lifted.setTranslationY(ty);
        }
        Ui.bindPoster(holder.poster, m, rm, wPx, hPx);
        if (numbered) { holder.num.setVisibility(View.VISIBLE); holder.num.setText(String.valueOf(position + 1)); }
        else holder.num.setVisibility(View.GONE);
        bindBar(holder, m);
        bindSeal(holder, m);
        if (timeline && holder.dot != null) {
            boolean sr = "series".equals(m.optString("type"));
            String yr = m.optString("_anoH", ""), kind = sr ? Tr.t("Série") : Tr.t("Filme");
            ((GradientDrawable) holder.dot.getBackground()).setColor(0xFFE23B3B);   // filmes e séries: o mesmo vermelho
            holder.t1.setText(yr); holder.t2.setText(kind);
            holder.poster.setContentDescription((position + 1) + ", " + m.optString("name") + (yr.isEmpty() ? "" : ", " + yr) + ", " + kind);
        }
        if (progress && textBase && holder.t1 != null) {
            String[] ln = continueLabel(m).split("\n");
            holder.t1.setText(ln[0]);
            StringBuilder ep = new StringBuilder();
            for (int i = 1; i < ln.length; i++) { if (ep.length() > 0) ep.append("  ·  "); ep.append(ln[i]); }
            holder.t2.setText(ep);
            holder.t2.setVisibility(ep.length() > 0 ? View.VISIBLE : View.GONE);
            holder.label.setVisibility(View.GONE);
        } else if (progress && !textBase) { holder.label.setText(continueLabel(m)); holder.label.setVisibility(View.VISIBLE); }   // Continuar a ver do Início (textBase): só a imagem e a barra de progresso, sem título nem caixa escura
        else holder.label.setVisibility(View.GONE);
    }

    /** o cartão saiu da vista: cancela a imagem que ainda vinha a caminho (e liberta o bitmap), em vez de a descarregar para um cartão que já não se vê */
    @Override
    public void onViewRecycled(@NonNull H holder) {
        super.onViewRecycled(holder);
        TvPerf.recycled++;
        try { if (rm != null) rm.clear(holder.img); } catch (Throwable ignored) {}
        holder.name.setVisibility(View.VISIBLE);
    }

    /** o cartão saiu da tela (pode voltar sem ser refeito): não fica levantado nem com o aro de quem tinha o foco */
    @Override
    public void onViewDetachedFromWindow(@NonNull H h) {
        super.onViewDetachedFromWindow(h);
        for (View v : new View[]{h.poster, h.glowView}) if (v != null) { v.animate().cancel(); v.setTranslationY(0f); v.setScaleX(1f); v.setScaleY(1f); }
        h.animating = false;
        if (bigNum && h.glowView != null) h.glowView.setActivated(false);
    }

    /** o cartão do Continuar a ver: nome, e por baixo «faltam X min» (filme) ou «T1 E2 · nome do episódio» (série), com «Próximo episódio» se o episódio ainda não começou */
    static String continueLabel(JSONObject m) {
        String n = m.optString("name", "");
        if ("other".equals(m.optString("type"))) return n;
        io.github.gabrielxyz404.gabiflix.ContinueRules.Card k = Conta.card(m);
        StringBuilder b = new StringBuilder(n);
        if (!k.line2.isEmpty()) b.append('\n').append(k.line2);
        if (!k.line2.isEmpty() && !k.badge.isEmpty()) b.append('\n').append(k.badge);
        if (b.indexOf("faltam ") >= 0) { java.util.regex.Matcher mm = java.util.regex.Pattern.compile("faltam (\\d+) min").matcher(b.toString()); StringBuffer sb = new StringBuffer(); while (mm.find()) mm.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(Tr.f("%d min restantes", Integer.parseInt(mm.group(1))))); mm.appendTail(sb); return sb.toString(); }
        return b.toString();
    }

    /** a lista a que o cartão pertence (o cartão do Continuar a ver tem uma coluna a envolvê-lo) */
    private static RecyclerView rvOf(View v) {
        android.view.ViewParent q = v.getParent();
        if (q instanceof RecyclerView) return (RecyclerView) q;
        if (q != null && q.getParent() instanceof RecyclerView) return (RecyclerView) q.getParent();
        return null;
    }

    @Override public int getItemCount() { return items.size(); }

    private void bindBar(H holder, JSONObject m) {
        io.github.gabrielxyz404.gabiflix.ContinueRules.Card k = progress ? Conta.card(m) : null;
        long off = k != null ? k.pct : -1, dur = 100;
        if (k != null && k.pct >= 0) {
            holder.bar.setVisibility(View.VISIBLE);
            holder.fill.setVisibility(View.VISIBLE);
            int full = wPx - (textBase ? 0 : Ui.dp(holder.poster.getContext(), 16));
            ViewGroup.LayoutParams lp = holder.fill.getLayoutParams();
            int want = Math.max(Ui.dp(holder.poster.getContext(), 4),  (int) (full * Math.min(1.0, off / (double) dur)));
            if (lp.width != want) { lp.width = want; holder.fill.setLayoutParams(lp); }
        } else {
            holder.bar.setVisibility(View.GONE);
            holder.fill.setVisibility(View.GONE);
        }
    }

    /** abre a página do título; um item do Continuar assistindo leva o episódio onde parou */
    static void open(Activity a, JSONObject m) { open(a, m, null); }

    /** como open, mas com a janela de fontes deste episódio (ou filme) a abrir logo por cima da ficha (pick = código do vídeo) */
    static void open(Activity a, JSONObject m, String pick) {
        try {
            JSONObject meta = new JSONObject();
            meta.put("id", keyOf(m));
            meta.put("type", m.optString("type"));
            meta.put("name", m.optString("name"));
            meta.put("poster", m.optString("poster", ""));
            if (m.has("background")) meta.put("background", m.optString("background"));
            Intent i = new Intent(a, TvDetailActivity.class);
            i.putExtra("meta", meta.toString());
            if (a instanceof TvCatalogActivity) i.putExtra("service", ((TvCatalogActivity) a).serviceId());   // a ficha mostra "<SERVIÇO> APRESENTA" do serviço de onde se veio
            if (pick != null) i.putExtra("pick", pick);
            a.startActivity(i);
        } catch (Exception ignored) {}
    }

    // ---------- navegação com o controle ----------

    /**
     * Leva o foco à posição pedida da lista, rolando se o cartão ainda não está na tela. Pedidos seguidos (tecla segurada) substituem o anterior:
     * só o último conta, então o foco não "volta atrás" quando chega um cartão de um pedido antigo.
     */
    static void focusAt(RecyclerView rv, int pos) { focusAt(rv, pos, 0, -1); }

    /** para onde o foco de uma lista está a caminho (com o comando depressa, a tecla seguinte chega antes de o cartão anterior existir) */
    static final class Rumo {
        int want = -1;       // cartão para onde o foco está a caminho (ainda não chegou à tela)
        int token;           // número do último pedido de foco (os pedidos antigos desistem)
    }

    static Rumo rumo(RecyclerView rv) {
        RecyclerView.LayoutManager lm = rv == null ? null : rv.getLayoutManager();
        return lm instanceof Linear ? ((Linear) lm).rumo : lm instanceof Grid ? ((Grid) lm).rumo : null;
    }

    /** o cartão onde o foco vai ficar: o que está a caminho ou, se não há nenhum, o que tem o foco (pos) */
    static int destino(RecyclerView rv, int pos) { Rumo r = rumo(rv); return r != null && r.want >= 0 ? r.want : pos; }

    /** o foco vai para outro sítio: um pedido que ainda vinha a caminho nesta lista já não o pode puxar de volta */
    static void desiste(RecyclerView rv) { Rumo r = rumo(rv); if (r != null) { r.token++; r.want = -1; } }

    private static void focusAt(RecyclerView rv, int pos, int tries, int token) {
        Rumo r = rumo(rv);
        if (tries == 0 && r != null) token = ++r.token;
        if (r != null && token != r.token) return;            // um pedido mais novo tomou o lugar
        RecyclerView.ViewHolder vh = rv.findViewHolderForAdapterPosition(pos);
        if (vh != null && vh.itemView.getParent() == rv) {
            if (r != null) r.want = -1;
            vh.itemView.requestFocus();
            return;
        }
        if (r != null) r.want = pos;
        if (tries == 0) rv.scrollToPosition(pos);
        if (tries > 60) { if (r != null) r.want = -1; return; }   // ~1 s: num aparelho lento e ocupado montar o cartão demora
        final int fp = pos, ft = tries + 1, tk = token;
        rv.postDelayed(() -> focusAt(rv, fp, ft, tk), tries == 0 ? 0 : 16);
    }

    /**
     * Grade: as setas vão sempre ao cartão certo pela conta (posição e colunas), a partir de para onde o foco já vai; a procura do sistema só vê o que está montado e, com a tecla
     * segurada, saltava ou parava. Devolve false quando a tecla sai da grade por cima (decide a tela).
     */
    static boolean gridMove(RecyclerView grid, View focused, int key) {
        if (!(grid.getLayoutManager() instanceof Grid) || grid.getAdapter() == null) return false;
        View item = grid.findContainingItemView(focused);
        if (item == null) return false;
        int n = grid.getAdapter().getItemCount(), span = ((Grid) grid.getLayoutManager()).getSpanCount(), pos = destino(grid, grid.getChildAdapterPosition(item));
        if (pos < 0 || n == 0) return false;
        int t = gridTarget(pos, n, span, key);
        if (t == -1) return false;
        if (t != pos) focusAt(grid, t);
        return true;
    }

    /** o cartão a que a seta leva: o próprio se não há para onde ir; -1 = sai por cima. Para baixo numa coluna sem cartão na última linha (curta) vai ao último */
    static int gridTarget(int pos, int n, int span, int key) {
        switch (key) {
            case android.view.KeyEvent.KEYCODE_DPAD_LEFT: return pos % span == 0 ? pos : pos - 1;
            case android.view.KeyEvent.KEYCODE_DPAD_RIGHT: return pos % span == span - 1 || pos + 1 >= n ? pos : pos + 1;
            case android.view.KeyEvent.KEYCODE_DPAD_UP: return pos < span ? -1 : pos - span;
            case android.view.KeyEvent.KEYCODE_DPAD_DOWN: return pos + span < n ? pos + span : pos / span < (n - 1) / span ? n - 1 : pos;
            default: return pos;
        }
    }

    /**
     * Grade: "para baixo" numa coluna que não tem cartão na última linha (curta) vai ao último cartão em vez de não fazer nada.
     * Devolve true se tratou a tecla.
     */
    static boolean gridDown(RecyclerView grid, View focused) {
        if (!(grid.getLayoutManager() instanceof GridLayoutManager) || grid.getAdapter() == null) return false;
        View item = grid.findContainingItemView(focused);
        if (item == null) return false;
        int pos = grid.getChildAdapterPosition(item), n = grid.getAdapter().getItemCount();
        int span = ((GridLayoutManager) grid.getLayoutManager()).getSpanCount();
        if (pos < 0 || span <= 0 || pos + span < n || pos / span >= (n - 1) / span) return false;
        focusAt(grid, n - 1);
        return true;
    }

    /** liga o espaço extra montado meio segundo depois de a lista aparecer: na abertura só se cria o que se vê */
    static void armExtra(RecyclerView rv, Linear lm, int px) {
        rv.postDelayed(() -> { lm.extraPx = px; rv.requestLayout(); }, 600);
    }

    static void armExtra(RecyclerView rv, Grid gm, int px) {
        rv.postDelayed(() -> { gm.extraPx = px; rv.requestLayout(); }, 600);
    }

    // ---------- listas: rolagem suave ao mudar o foco (leve no Fire TV) ----------

    static final class Linear extends LinearLayoutManager {
        boolean smooth;      // o foco arrasta a lista suavemente em vez de saltar
        boolean suppress;    // a tela está a rolar por conta própria: ignora o pedido do foco
        static boolean hold; // botão do controle mantido premido: salta em vez de deslizar (acompanha o ritmo da repetição)
        final Rumo rumo = new Rumo();
        int extraPx;         // espaço a mais já montado para lá das pontas: o cartão seguinte já existe quando a tecla chega

        Linear(Context c, int orientation) { super(c, orientation, false); setInitialPrefetchItemCount(8); }

        @Override
        protected void calculateExtraLayoutSpace(@NonNull RecyclerView.State state, @NonNull int[] extra) {
            if (extraPx <= 0) { super.calculateExtraLayoutSpace(state, extra); return; }
            extra[0] = extraPx;
            extra[1] = extraPx;
        }

        @Override
        public boolean requestChildRectangleOnScreen(@NonNull RecyclerView parent, @NonNull View child, @NonNull Rect rect, boolean immediate, boolean focusedChildVisible) {
            if (suppress) return false;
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

    /** numeral cheio com degradê vertical (de cima para baixo) */
    static final class GradientText extends TextView {
        private final int c1, c2;
        GradientText(Context c, int c1, int c2) {
            super(c);
            this.c1 = c1; this.c2 = c2;
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 140);
            TvHomeActivity.outfit(this, 800);   // a fonte é variável: o peso vai por «wght» (só o setTypeface deixava-a no peso mais fino)
            setLetterSpacing(-0.06f);
            setIncludeFontPadding(false);
            setTextColor(0xFFFFFFFF);
        }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            getPaint().setShader(new android.graphics.LinearGradient(0, 0, 0, h, c1, c2, android.graphics.Shader.TileMode.CLAMP));
        }
    }

    static final class Grid extends GridLayoutManager {
        final Rumo rumo = new Rumo();
        int extraPx;
        Grid(Context c, int span) { super(c, span); }
        @Override
        protected void calculateExtraLayoutSpace(@NonNull RecyclerView.State state, @NonNull int[] extra) {
            extra[0] = extraPx; extra[1] = extraPx;   // uma linha a mais para cada lado já montada (ligado por armExtra)
        }
        @Override
        public boolean requestChildRectangleOnScreen(@NonNull RecyclerView parent, @NonNull View child, @NonNull Rect rect, boolean immediate, boolean focusedChildVisible) {
            return super.requestChildRectangleOnScreen(parent, child, rect, Linear.hold, focusedChildVisible);   // com a tecla segurada a grade acompanha o foco em vez de ficar para trás a deslizar
        }
    }

    static RecyclerView list(Context c) {
        RecyclerView r = new RecyclerView(c);
        r.setItemAnimator(null);
        r.setHasFixedSize(true);
        r.setClipToPadding(false);
        r.setOverScrollMode(View.OVER_SCROLL_NEVER);
        r.setNestedScrollingEnabled(false);   // só se usa o controle: sem a conversa de rolagem aninhada entre a fileira e a lista de fileiras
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
