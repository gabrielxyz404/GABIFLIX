package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.PathParser;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * Ficha do filme ou da série na TV, no desenho "A3+ · Versão 3 · Faixa inferior": a imagem do título em cima (sem trailer por trás), o bloco centrado em baixo
 * ("SERVIÇO APRESENTA", título, informações, sinopse e elenco), a faixa de vidro com os botões (Continuar/Ver, Mais Tarde, Trailer, Visto) e, por baixo,
 * "Semelhantes". Ao carregar para baixo a vista sobe: filme mostra a fila Semelhantes; série mostra primeiro temporada + episódios e depois Semelhantes.
 *
 * Fluidez (Fire TV fraco): tudo o que é pesado (rede, leitura de JSON, regras das etiquetas) corre fora da thread da tela; as imagens são pedidas no tamanho
 * em que se veem; os fundos são vistas estáticas; as animações são só translação e transparência com camada de hardware durante o movimento; o foco é
 * desenhado pelo estado da vista (instantâneo), sem animar.
 */
public class TvDetailActivity extends TvBase {

    private static final int Z_NONE = 0, Z_BAR = 1, Z_CHIPS = 2, Z_EPS = 3, Z_SIM = 4;
    private static final int FACE = 56;                 // diâmetro das fotos do elenco (no desenho de 1920x1080)
    private static final DecelerateInterpolator DECEL = new DecelerateInterpolator();
    /** desenho da ficha (PROVA, só para aprovar): 0 = o atual; 1 = A "Imagem inteira + sombra"; 2 = B "Estilo cinema, texto à esquerda"; 3 = C "Logótipo oficial do filme" */
    static final int HERO = 2;
    private int hero = HERO;

    private JSONObject meta;
    private float S = 1f;                       // escala do desenho (1920x1080) para o ecrã
    private boolean full, autoDone, faded;
    private String serviceId;                   // serviço de onde se veio (ou onde o título está); null = nenhum

    // fundo e primeira página
    private ImageView backdrop;
    private Shade glow;
    private FrameLayout rootView, pageA;
    private View scrim;
    private TextView presents, title, desc, metaText, imdbBadge, imdbVal, hintText, status;
    private LinearLayout metaRow, badgeBox, hint, bar, castRow;
    private LinearLayout castBlock;            // B e C: o elenco vive na segunda página, junto de Semelhantes
    private FrameLayout titleBox;              // C: caixa fixa do título (logótipo ou, sem ele, texto): nada se mexe quando o logótipo chega
    private LogoView logoView;
    private int logoState;                     // C: 0 à espera, 1 logótipo à vista, 2 texto
    private Act playBtn, listBtn, trailerBtn, seenBtn, srcBtn;
    private String badgeSig = "";

    // segunda página: temporadas e episódios (séries) e Semelhantes
    private FrameLayout lower;
    private LinearLayout epBlock, simBlock, chipsRow;
    private RecyclerView episodes, simList;
    private final EpisodeAdapter epAdapter = new EpisodeAdapter();
    private PosterAdapter simAdapter;
    private final TreeMap<Integer, List<JSONObject>> seasons = new TreeMap<>();
    private int season = -1, lastEp, lastSim;
    private boolean lowerOpen, lowerReady, simReady, simDone, simAskedEarly, simAskedFull, simAskedGenres, simPreloaded;
    private List<JSONObject> similarList, pendingSim;     // pendingSim: lista refinada que chegou com o foco dentro da fila (espera a saída)
    private View lastBar;

    // etiquetas de qualidade (tiradas das fontes já carregadas)
    private boolean badgeBusy;
    private List<Conta.Source> badgeLatest;
    private String badgeKey = "";
    private String castSig = "";

    private void say(String t) { status.setText(t); status.setVisibility(t == null || t.isEmpty() ? View.GONE : View.VISIBLE); }

    private int u(float v) { return Math.round(v * S); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { meta = new JSONObject(getIntent().getStringExtra("meta")); } catch (Exception e) { finish(); return; }
        DisplayMetrics dm = getResources().getDisplayMetrics();
        S = Math.max(0.3f, Math.min(dm.widthPixels / 1920f, dm.heightPixels / 1080f));
        hero = TvTestHooks.ON ? getIntent().getIntExtra("gfHero", HERO) : HERO;   // o extra só existe nos builds de teste

        FrameLayout root = new FrameLayout(this);
        ViewGroup.LayoutParams match = new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        if (hero != 0) root.setBackgroundColor(0xFF000000);
        backdrop = new ImageView(this);
        backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        backdrop.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (hero == 2) backdrop.setTranslationX(u(200));   // B: a imagem inteira, deslocada para a direita (a faixa da esquerda fica coberta pelo degradê)
        root.addView(backdrop, match);
        // vinheta e sombra de baixo (as duas pretas) numa só camada, em vez de duas vistas do tamanho do ecrã uma por cima da outra
        View shade = new View(this);
        shade.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        shade.setBackground(hero != 0 ? heroScrim() : new Scrim(0x000000)
                .radial(0.5f, 0.3f, 1.3f, 1f, new int[]{0x00, 0x00, 0xA6}, new float[]{0f, 0.55f, 1f})   // radial-gradient(130% 100% at 50% 30%, transparente 55%, #000000A6 100%)
                .linear(Scrim.BOTTOM, 0f, u(600), new int[]{0xFF, 0xFF, 0x00}, new float[]{0f, 0.52f, 1f})); // linear-gradient(0deg, #000 52%, transparente 100%) nos 600 de baixo
        root.addView(shade, new FrameLayout.LayoutParams(match));
        glow = new Shade(this, Shade.GLOW);
        glow.setAlpha(0f);
        FrameLayout.LayoutParams gl = new FrameLayout.LayoutParams(u(1200), u(600), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        gl.topMargin = u(350);
        if (hero == 0) root.addView(glow, gl);   // nos desenhos novos o brilho colorido atrás do título sai (suja a leitura)
        scrim = new View(this);
        scrim.setBackgroundColor(0xFF000000);
        scrim.setAlpha(0f);
        root.addView(scrim, new FrameLayout.LayoutParams(match));
        pageA = hero == 0 ? buildPageA() : buildPageHero();
        root.addView(pageA, new FrameLayout.LayoutParams(match));
        rootView = root;
        setContentView(root);

        applyTitle(meta.optString("name"));
        if (hero == 3) startLogo();
        backdropImage();
        focusLater(playBtn);
        updateButtons();
        load();
        loadWhere();
        askSimilar(false);     // já: se este título tem a fila em cache (ou o item da pesquisa já traz os géneros), não espera pela ficha completa
    }

    /** o fundo no tamanho do ecrã (nunca descodificado maior do que se vê) */
    private void backdropImage() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        Ui.imageSized(backdrop, TvImages.backdropUrl(meta), dm.widthPixels, dm.heightPixels, "backdrop");
    }

    // ---------- construção da primeira página ----------

    private TextView tx(String s, float designPx, int color, int weight) {
        TextView t = Ui.text(this, s, 12, false, color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, designPx * S);
        TvHomeActivity.outfit(t, weight);
        return t;
    }

    private FrameLayout buildPageA() {
        FrameLayout a = new FrameLayout(this);

        // bloco centrado, ancorado em baixo (250 acima do fundo)
        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setGravity(Gravity.CENTER_HORIZONTAL);
        presents = tx("", 19, 0xFFE7C07A, 700);
        presents.setLetterSpacing(0.21f);
        presents.setVisibility(View.GONE);
        section.addView(presents, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        title = tx("", 136, 0xFFF4F4F6, 800);
        title.setGravity(Gravity.CENTER);
        title.setLetterSpacing(-0.03f);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(u(1560), ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.topMargin = u(14);
        section.addView(title, tl);

        metaRow = new LinearLayout(this);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        metaText = tx("", 22, 0xFFC4C4CC, 500);
        metaRow.addView(metaText);
        imdbBadge = tx("IMDb", 17, 0xFF0B0B0F, 800);
        imdbBadge.setPadding(u(9), u(3), u(9), u(3));
        imdbBadge.setBackground(Ui.round(0xFFF5C518, u(6)));
        imdbBadge.setVisibility(View.GONE);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        il.leftMargin = u(10);
        metaRow.addView(imdbBadge, il);
        imdbVal = tx("", 22, 0xFFF4F4F6, 600);
        imdbVal.setVisibility(View.GONE);
        LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vl.leftMargin = u(10);
        metaRow.addView(imdbVal, vl);
        badgeBox = new LinearLayout(this);
        badgeBox.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.addView(badgeBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ml.topMargin = u(14);
        section.addView(metaRow, ml);

        desc = tx("", 22, 0xFFD4D4DA, 400);
        desc.setGravity(Gravity.CENTER);
        desc.setLineSpacing(0, 1.3f);
        desc.setMaxLines(3);
        desc.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(u(1000), ViewGroup.LayoutParams.WRAP_CONTENT);
        dl.topMargin = u(14);
        section.addView(desc, dl);

        // elenco: círculos com as iniciais (a foto entra por cima quando chega) e o nome; o espaço fica reservado desde que a linha aparece
        castRow = new LinearLayout(this);
        castRow.setOrientation(LinearLayout.HORIZONTAL);
        castRow.setGravity(Gravity.CENTER_VERTICAL);
        castRow.setVisibility(View.GONE);
        LinearLayout.LayoutParams crl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, u(FACE));
        crl.topMargin = u(18);
        section.addView(castRow, crl);

        status = tx("", 18, 0xFFA1A1AA, 500);
        status.setGravity(Gravity.CENTER);
        status.setVisibility(View.GONE);
        section.addView(status, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        sl.bottomMargin = u(250);
        a.addView(section, sl);

        // faixa de vidro com os botões
        makeBar();
        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        barLp.bottomMargin = u(100);
        a.addView(bar, barLp);

        // dica "Semelhantes ⌄"
        makeHint();
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        hl.bottomMargin = u(26);
        a.addView(hint, hl);
        return a;
    }


    /** a faixa de vidro com os botões (a mesma em todos os desenhos) */
    private void makeBar() {
        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(u(12), u(12), u(12), u(12));
        GradientDrawable glass = Ui.round(hero == 0 ? 0x14FFFFFF : 0x33000000, u(52));
        glass.setStroke(Math.max(1, u(1)), 0x26FFFFFF);
        bar.setBackground(glass);
        playBtn = act("Ver", "M7 4l13 8-13 8z");
        playBtn.setOnClickListener(v -> playMain());
        playBtn.setOnLongClickListener(v -> removeFromContinue());
        listBtn = act("Mais Tarde", "M12 5v14M5 12h14");
        listBtn.setOnClickListener(v -> toggleList());
        trailerBtn = act("Trailer", "M4 6h16v12H4zM10 9.5v5l4-2.5z");
        trailerBtn.setOnClickListener(v -> openTrailer());
        trailerBtn.setVisibility(View.GONE);   // só aparece se o título tiver trailer (chega com o meta completo)
        seenBtn = act("Visto", null);
        seenBtn.setOnClickListener(v -> toggleSeen());
        srcBtn = act("Outra fonte", "M4 6h16M4 12h16M4 18h10");   // só com «Continuar»: o botão toca logo na fonte de sempre; este abre a janela para escolher outra
        srcBtn.setOnClickListener(v -> { String sv = full ? mainVideo() : null; if (sv != null) sources(sv); });
        srcBtn.setVisibility(View.GONE);
        for (Act x : new Act[]{playBtn, listBtn, trailerBtn, seenBtn, srcBtn}) {
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, u(76));
            bl.leftMargin = x == playBtn ? 0 : u(10);
            bar.addView(x, bl);
        }
    }

    /** a dica "Semelhantes ⌄" */
    private void makeHint() {
        hint = new LinearLayout(this);
        hint.setOrientation(LinearLayout.VERTICAL);
        hint.setGravity(Gravity.CENTER_HORIZONTAL);
        hintText = tx("Semelhantes", 17, 0xFF8A8A96, 500);
        hintText.setGravity(Gravity.CENTER);
        hint.addView(hintText);
        hint.addView(new Chev(this, u(22)), new LinearLayout.LayoutParams(u(22), u(22)));
        hint.setVisibility(View.GONE);
    }

    /** sombra de leitura dos textos sobre a imagem */
    private static void shadow(TextView t, float radiusPx, float dyPx, int color) {
        t.setShadowLayer(radiusPx, 0f, dyPx, color);
    }

    // ---------- desenhos novos (PROVA): A imagem inteira + sombra, B estilo cinema, C logótipo oficial ----------

    /** degradês estáticos numa só camada: A e C sombra forte em baixo (e um pouco à esquerda); B sombra forte à esquerda (o texto) e um pouco em baixo */
    private Scrim heroScrim() {
        Scrim sc = new Scrim(0x000000);
        if (hero == 2) {
            sc.linear(Scrim.LEFT, 0.66f, 0, new int[]{0xFF, 0xFF, 0xF0, 0xB0, 0x50, 0x00}, new float[]{0f, 0.17f, 0.35f, 0.58f, 0.80f, 1f});   // opaco até onde a imagem começa: sem costura
            sc.linear(Scrim.BOTTOM, 0.42f, 0, new int[]{0xD8, 0x70, 0x00}, new float[]{0f, 0.5f, 1f});
        } else {
            sc.linear(Scrim.BOTTOM, 0.76f, 0, new int[]{0xF0, 0xE0, 0xA8, 0x00}, new float[]{0f, 0.46f, 0.78f, 1f});
            sc.linear(Scrim.LEFT, 0.40f, 0, new int[]{0x80, 0x00}, null);
        }
        return sc;
    }

    private FrameLayout buildPageHero() {
        final boolean left = hero == 2, logo = hero == 3;
        final int colW = left ? u(760) : u(1560);
        final int ga = left ? Gravity.START : Gravity.CENTER_HORIZONTAL;
        FrameLayout a = new FrameLayout(this);

        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setGravity(ga);

        presents = tx("", 19, 0xFFE7C07A, 700);
        presents.setLetterSpacing(0.21f);
        presents.setVisibility(View.GONE);
        shadow(presents, u(8), u(2), 0xCC000000);
        section.addView(presents, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        title = tx("", 100, 0xFFF4F4F6, 800);
        title.setGravity(left ? Gravity.START : Gravity.CENTER);
        title.setLetterSpacing(-0.03f);
        title.setMaxLines(left ? 3 : 2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        shadow(title, u(18), u(5), 0xE6000000);
        if (logo) {
            // C: caixa de tamanho fixo (o logótipo chega depois e não empurra nada); sem logótipo o texto ocupa o mesmo sítio
            titleBox = new FrameLayout(this);
            logoView = new LogoView(this);
            titleBox.addView(logoView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            title.setAlpha(0f);
            titleBox.addView(title, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(u(900), u(190));
            bl.topMargin = u(12);
            section.addView(titleBox, bl);
        } else {
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(colW, ViewGroup.LayoutParams.WRAP_CONTENT);
            tl.topMargin = u(left ? 10 : 12);
            section.addView(title, tl);
        }

        metaRow = new LinearLayout(this);
        metaRow.setOrientation(left ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        metaRow.setGravity(left ? Gravity.START : Gravity.CENTER_VERTICAL);
        metaText = tx("", 22, 0xFFD2D2D8, 500);
        shadow(metaText, u(8), u(2), 0xCC000000);
        if (left) {
            metaText.setSingleLine(true);
            metaText.setEllipsize(TextUtils.TruncateAt.END);
            metaRow.addView(metaText, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));   // a linha ocupa a coluna toda (com WRAP a largura ficava a da linha da nota)
        } else metaRow.addView(metaText);
        LinearLayout rate = metaRow;
        if (left) {
            rate = new LinearLayout(this);
            rate.setOrientation(LinearLayout.HORIZONTAL);
            rate.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rl.topMargin = u(10);
            metaRow.addView(rate, rl);
        }
        imdbBadge = tx("IMDb", 17, 0xFF0B0B0F, 800);
        imdbBadge.setPadding(u(9), u(3), u(9), u(3));
        imdbBadge.setBackground(Ui.round(0xFFF5C518, u(6)));
        imdbBadge.setVisibility(View.GONE);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        il.leftMargin = left ? 0 : u(10);
        rate.addView(imdbBadge, il);
        imdbVal = tx("", 22, 0xFFF4F4F6, 600);
        imdbVal.setVisibility(View.GONE);
        shadow(imdbVal, u(8), u(2), 0xCC000000);
        LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vl.leftMargin = u(10);
        rate.addView(imdbVal, vl);
        badgeBox = new LinearLayout(this);
        badgeBox.setOrientation(LinearLayout.HORIZONTAL);
        rate.addView(badgeBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(left ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ml.topMargin = u(12);
        section.addView(metaRow, ml);

        desc = tx("", hero == 1 ? 21 : 22, 0xFFDEDEE4, 400);
        desc.setGravity(left ? Gravity.START : Gravity.CENTER);
        desc.setLineSpacing(0, 1.3f);
        desc.setMaxLines(left ? 4 : 3);
        desc.setEllipsize(TextUtils.TruncateAt.END);
        shadow(desc, u(8), u(2), 0xCC000000);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(left ? colW : u(1000), ViewGroup.LayoutParams.WRAP_CONTENT);
        dl.topMargin = u(12);
        section.addView(desc, dl);

        // elenco: em A fica aqui, mais pequeno; em B e C sai da ficha (é montado na segunda página, junto de Semelhantes)
        castRow = new LinearLayout(this);
        castRow.setOrientation(LinearLayout.HORIZONTAL);
        castRow.setGravity(Gravity.CENTER_VERTICAL);
        castRow.setVisibility(View.GONE);
        if (hero == 1) {
            LinearLayout.LayoutParams crl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, u(faceSize()));
            crl.topMargin = u(14);
            section.addView(castRow, crl);
        }

        status = tx("", 18, 0xFFA1A1AA, 500);
        status.setGravity(left ? Gravity.START : Gravity.CENTER);
        status.setVisibility(View.GONE);
        section.addView(status, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(left ? colW : ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | (left ? Gravity.START : 0));
        sl.bottomMargin = u(236);
        if (left) sl.leftMargin = u(110);
        a.addView(section, sl);

        makeBar();
        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | (left ? Gravity.START : Gravity.CENTER_HORIZONTAL));
        barLp.bottomMargin = u(100);
        if (left) barLp.leftMargin = u(98);
        a.addView(bar, barLp);

        makeHint();
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        hl.bottomMargin = u(26);
        a.addView(hint, hl);
        return a;
    }

    /** diâmetro das fotos do elenco: em A mais pequenas */
    private int faceSize() { return hero == 1 ? 44 : FACE; }

    // ---------- C: o logótipo oficial do título ----------

    /**
     * Pede o logótipo (o endereço já vem na ficha do Cinemeta, ou deriva-se do código IMDb: nenhum pedido a mais para o descobrir) em paralelo com tudo o resto.
     * Glide guarda-o em memória e em disco com o tamanho da caixa: da segunda vez abre sem rede. Se não chegar em 1,2 s, ou não existir, o título aparece em texto
     * (com o tamanho adaptado) e o logótipo, se chegar mais tarde, só fica na cache para a próxima vez: nada muda de sítio com a ficha já à vista.
     */
    private void startLogo() {
        final String url = TvImages.logoUrl(meta);
        if (url.isEmpty()) { useTextTitle(); return; }
        final int w = u(900), h = u(190);
        Glide.with(TvImages.safe(this)).asBitmap().load(url).diskCacheStrategy(DiskCacheStrategy.ALL)
                .format(com.bumptech.glide.load.DecodeFormat.PREFER_ARGB_8888).disallowHardwareConfig().override(w, h).fitCenter().dontAnimate()
                .into(new CustomTarget<Bitmap>(w, h) {
                    @Override public void onResourceReady(@NonNull Bitmap r, @Nullable Transition<? super Bitmap> tr) { logoReady(r); }
                    @Override public void onLoadFailed(@Nullable Drawable errorDrawable) { if (logoState == 0) useTextTitle(); }
                    @Override public void onLoadCleared(@Nullable Drawable placeholder) { }
                });
        titleBox.postDelayed(() -> { if (logoState == 0 && !isFinishing()) useTextTitle(); }, 1200);
    }

    private void logoReady(Bitmap b) {
        if (logoState != 0 || isFinishing()) return;
        if (b.getWidth() < 16 || b.getHeight() < 8) { useTextTitle(); return; }
        logoState = 1;
        logoView.set(b, u(14), u(5));
        fadeIn(logoView);
        if (TvPerf.on) android.util.Log.i("GFFICHA", "logotipo: " + b.getWidth() + "x" + b.getHeight());
    }

    private void useTextTitle() {
        if (logoState != 0) return;
        logoState = 2;
        fadeIn(title);
        if (TvPerf.on) android.util.Log.i("GFFICHA", "logotipo: sem logotipo, texto");
    }

    /** o logótipo com sombra suave (a sombra é a transparência do próprio logótipo, desfocada: feita uma vez quando chega) */
    static final class LogoView extends View {
        private Bitmap bmp, sh;
        private float shDx, shDy;
        private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG), sp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);

        LogoView(Context c) {
            super(c);
            sp.setColor(0xFF000000);
            sp.setAlpha(230);
            setAlpha(0f);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void set(Bitmap b, float blur, float dy) {
            bmp = b;
            sh = null;
            try {
                Paint bp = new Paint();
                bp.setMaskFilter(new android.graphics.BlurMaskFilter(Math.max(1f, blur), android.graphics.BlurMaskFilter.Blur.NORMAL));
                int[] off = new int[2];
                sh = b.extractAlpha(bp, off);
                shDx = off[0];
                shDy = off[1] + dy;
            } catch (Throwable ignored) { sh = null; }
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            if (bmp == null) return;
            float x = (getWidth() - bmp.getWidth()) / 2f, y = getHeight() - bmp.getHeight();   // centrado e encostado ao fundo da caixa
            if (sh != null) { c.drawBitmap(sh, x + shDx, y + shDy, sp); c.drawBitmap(sh, x + shDx, y + shDy, sp); }
            c.drawBitmap(bmp, x, y, p);
        }
    }

    private Act act(String label, String path) {
        Act x = new Act(this, S, path, 0xFFE50914);
        x.setText(label);
        x.setTextSize(TypedValue.COMPLEX_UNIT_PX, 23 * S);
        TvHomeActivity.outfit(x, 700);
        return x;
    }

    // ---------- construção da segunda página ----------

    private View buildLower() {
        lower = new FrameLayout(this);
        lower.setVisibility(View.GONE);
        lower.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // temporadas e episódios (só séries)
        epBlock = new LinearLayout(this);
        epBlock.setOrientation(LinearLayout.VERTICAL);
        epBlock.setVisibility(View.GONE);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        chipsRow = new LinearLayout(this);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsRow.setPadding(u(96), u(6), u(96), u(6));
        hs.addView(chipsRow, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        epBlock.addView(hs, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        episodes = PosterAdapter.list(this);
        PosterAdapter.Linear elm = new PosterAdapter.Linear(this, RecyclerView.HORIZONTAL);
        elm.smooth = true;
        episodes.setLayoutManager(elm);
        episodes.setPadding(u(88), u(8), u(88), u(8));
        episodes.setItemViewCacheSize(4);
        PosterAdapter.armExtra(episodes, elm, u(380));
        episodes.setAdapter(epAdapter);
        epBlock.addView(episodes, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, u(Act.EP_H + 160)));
        col.addView(epBlock, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // B e C: o elenco (saiu da primeira página), por cima de Semelhantes
        if (hero >= 2) {
            castBlock = new LinearLayout(this);
            castBlock.setOrientation(LinearLayout.VERTICAL);
            castBlock.setVisibility(castRow.getChildCount() > 0 ? View.VISIBLE : View.GONE);
            TextView ct = tx("Elenco", 30, 0xFFF4F4F6, 700);
            ct.setPadding(u(96), u(10), 0, u(8));
            castBlock.addView(ct);
            if (castRow.getParent() instanceof ViewGroup) ((ViewGroup) castRow.getParent()).removeView(castRow);
            castRow.setPadding(u(96), 0, u(96), u(14));
            castBlock.addView(castRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            col.addView(castBlock, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        // Semelhantes
        simBlock = new LinearLayout(this);
        simBlock.setOrientation(LinearLayout.VERTICAL);
        simBlock.setVisibility(View.GONE);
        TextView st = tx("Semelhantes", 30, 0xFFF4F4F6, 700);
        st.setPadding(u(96), u(10), 0, u(2));
        simBlock.addView(st);
        simList = PosterAdapter.list(this);
        PosterAdapter.Linear slm = new PosterAdapter.Linear(this, RecyclerView.HORIZONTAL);
        slm.smooth = true;
        simList.setLayoutManager(slm);
        simList.setPadding(u(89), 0, u(89), 0);
        simAdapter = new PosterAdapter(Ui.POSTER_W, Ui.POSTER_H);
        simAdapter.onFocusItem = (item, pos, has) -> { if (has) lastSim = pos; };
        simList.setAdapter(simAdapter);
        simBlock.addView(simList, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, Ui.POSTER_H + 30)));
        col.addView(simBlock, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        cl.bottomMargin = u(40);
        lower.addView(col, cl);
        return lower;
    }

    // ---------- em que serviço está ----------

    private static boolean validService(String id) {
        if (id == null) return false;
        for (Services.Service s : Services.ALL) if (s.id.equals(id)) return true;
        return false;
    }

    private void applyService(String id) {
        if (!validService(id)) return;
        serviceId = id;
        presents.setText(TvFicha.presents(Services.find(id).name));
        presents.setVisibility(View.VISIBLE);
        fadeIn(presents);
        glow.setColor((TvHomeActivity.look(id)[0] & 0x00FFFFFF) | 0x3A000000);
        glow.animate().alpha(1f).setDuration(260).start();
    }

    private void loadWhere() {
        // veio de uma página de serviço: é esse; senão procura em que serviços o título está (sem serviço: nada, e sem brilho)
        String from = getIntent().getStringExtra("service");
        if (validService(from)) { applyService(from); return; }
        final String id = meta.optString("id");
        final String[] ids = Services.SERVICE_IDS;
        // os 8 ficheiros de códigos (um por serviço) são pedidos ao mesmo tempo
        final boolean[] has = new boolean[ids.length];
        final int[] left = {ids.length};
        for (int i = 0; i < ids.length; i++) {
            final int k = i;
            Net.async(() -> Conta.ids(ids[k]).contains(id), (yes, err) -> {
                if (yes != null && yes) has[k] = true;
                if (--left[0] > 0 || isFinishing()) return;   // as respostas chegam todas na thread principal: sem corrida
                for (int j = 0; j < ids.length; j++) if (has[j]) { applyService(ids[j]); return; }
            });
        }
    }

    // ---------- dados ----------

    private void load() {
        String type = meta.optString("type"), id = meta.optString("id");
        Context c = getApplicationContext();
        Net.async(() -> {
            // a sinopse em português vem de outro servidor: pede-se ao mesmo tempo que a ficha (antes esperava pela ficha para começar)
            final java.util.concurrent.Future<String> ptF = Net.IO.submit(() -> Conta.ptDescription(id));
            JSONObject m = Conta.meta(type, id);
            String pt = null;
            try { pt = ptF.get(1500, java.util.concurrent.TimeUnit.MILLISECONDS); }
            catch (java.util.concurrent.TimeoutException late) {
                // lenta: a ficha abre já com a sinopse do Cinemeta e a portuguesa entra quando chegar
                Net.async(() -> ptF.get(), (p2, e2) -> { if (p2 != null && !isFinishing()) latePt(p2); });
            } catch (Exception ignored) {}
            if (pt != null) m.put("gfDesc", pt);
            return m;
        }, (m, err) -> {
            if (isFinishing()) return;
            if (m == null) { say("Não foi possível carregar os detalhes."); return; }
            if (!m.has("type")) try { m.put("type", type); } catch (Exception ignored) {}
            meta = m;
            full = true;
            if (TvPerf.on) android.util.Log.i("GFPERF", "detalhe: meta pronta");
            fill();
            prefetchSources();
            askSimilar(true);      // os pedidos correm fora da thread da tela, em segundo plano: não esperam que a ficha esteja desenhada
            // a segunda página monta-se pouco depois de a primeira estar à vista (as imagens dela não competem com as da abertura)
            rootView.postDelayed(() -> { if (!isFinishing()) prepareLower(); }, 450);
            // veio do "Assistir" do destaque: abre logo as fontes
            if (getIntent().getBooleanExtra("autoplay", false) && !autoDone) { autoDone = true; playMain(); }
            // o player fechou sem uma fonte igual no episódio seguinte: abre logo as fontes dele
            String pk = getIntent().getStringExtra("pick");
            if (pk != null && !autoDone) { autoDone = true; sources(pk); }
        });
        Net.async(() -> Conta.library(c, false), (lib, err) -> { if (!isFinishing()) { updateButtons(); prefetchSources(); } });
    }

    /** a sinopse em português chegou depois de a ficha abrir */
    private void latePt(String pt) {
        try { meta.put("gfDesc", pt); } catch (Exception ignored) { return; }
        desc.setText(pt);
        desc.setVisibility(View.VISIBLE);
    }

    /** já pergunta aos addons pelas fontes do que o botão principal vai abrir (filme ou o episódio onde parou): a janela de fontes abre com elas prontas. Repetido quando a biblioteca chega (o episódio pode mudar); pedidos iguais não se repetem */
    private void prefetchSources() {
        try {
            if (!full || isFinishing()) return;
            String vid = mainVideo();
            if (vid != null) {
                Conta.prefetchStreams(getApplicationContext(), meta.optString("type"), vid);
                watchBadges(vid);
            }
        } catch (Throwable ignored) {}
    }

    /** as etiquetas de qualidade (4K, HDR, 5.1) saem das fontes que o pedido adiantado vai trazendo; as regras correm fora da thread da tela */
    private void watchBadges(String vid) {
        String key = meta.optString("type") + "|" + vid;
        if (key.equals(badgeKey)) return;
        badgeKey = key;
        Conta.observeStreams(meta.optString("type"), vid, (all, finished) -> {
            if (isFinishing() || all == null || all.isEmpty()) return;
            badgeLatest = all;
            if (!badgeBusy) runBadges();
        });
    }

    private void runBadges() {
        final List<Conta.Source> copy = badgeLatest;
        badgeLatest = null;
        if (copy == null) return;
        badgeBusy = true;
        Net.async(() -> TvFicha.badges(copy, k -> io.github.gabrielxyz404.gabiflix.Not4kStore.height(this, k)), (b, e) -> {
            badgeBusy = false;
            if (isFinishing()) return;
            if (b != null) showBadges(b);
            if (badgeLatest != null) runBadges();
        });
    }

    private void showBadges(List<String> list) {
        String sig = TextUtils.join("|", list);
        if (sig.equals(badgeSig)) return;
        badgeSig = sig;
        badgeBox.removeAllViews();
        for (String s : list) {
            TextView t = tx(s, 16, 0xFFF4F4F6, 700);
            t.setPadding(u(10), u(3), u(10), u(3));
            GradientDrawable g = Ui.round(0x00000000, u(7));
            g.setStroke(Math.max(1, u(2)), 0x40FFFFFF);
            t.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = u(12);
            badgeBox.addView(t, lp);
        }
        if (!list.isEmpty()) fadeIn(badgeBox);
    }

    /**
     * A fila Semelhantes (ver SimilarLoader e Similar): chamada logo na abertura (com o que a intent trouxe: serve a cache por título e os itens da pesquisa,
     * que já têm géneros) e outra vez quando a ficha completa chega. A lista pode chegar duas vezes (provisória e refinada).
     */
    private void askSimilar(boolean fullMeta) {
        if (simDone || isFinishing()) return;
        if (fullMeta ? simAskedFull : simAskedEarly) return;
        if (fullMeta) { simAskedFull = true; if (simAskedGenres) return; } else simAskedEarly = true;
        if (!Similar.genreList(meta).isEmpty()) simAskedGenres = true;
        if (fullMeta && TvFicha.firstGenre(meta).isEmpty()) return;
        SimilarLoader.load(getApplicationContext(), meta, (list, finished) -> onSimilar(list, finished));
    }

    private void onSimilar(List<JSONObject> list, boolean finished) {
        if (isFinishing() || list == null || list.isEmpty()) return;
        if (finished) simDone = true;
        if (!simPreloaded) {      // as primeiras capas descem já para a memória do Glide (no tamanho em que se veem): a fila monta-se com elas prontas
            simPreloaded = true;
            for (int i = 0; i < list.size() && i < 8; i++) Ui.preloadPoster(this, list.get(i));
        }
        boolean held = simReady && simList != null && simList.hasFocus();
        if (simReady) if (TvPerf.on) android.util.Log.i("GFPERF", "semelhantes: refinada n=" + list.size() + (held ? " (em espera: o foco está na fila)" : ""));
        if (held) { pendingSim = list; return; }   // a fila não muda debaixo do controle
        applySimilar(list);
    }

    private void applySimilar(List<JSONObject> list) {
        pendingSim = null;
        boolean first = !simReady;
        similarList = list;
        simReady = true;
        if (first) if (TvPerf.on) android.util.Log.i("GFPERF", "semelhantes: dados n=" + list.size());
        if (lowerReady) showSimilar();
        updateHint();
    }

    /** a lista refinada que esperava (o foco saiu da fila) */
    private void flushSimilar() {
        if (pendingSim != null && (simList == null || !simList.hasFocus())) applySimilar(pendingSim);
    }

    private String similarIds() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < similarList.size() && i < 8; i++) b.append(i > 0 ? "," : "").append(similarList.get(i).optString("id"));
        return b.toString();
    }

    private void showSimilar() {
        if (similarList == null) return;
        simAdapter.set(similarList);
        simBlock.setVisibility(View.VISIBLE);
        if (TvPerf.on) android.util.Log.i("GFFICHA", "semelhantes n=" + similarList.size() + " ids=" + similarIds());
    }

    private void fill() {
        applyTitle(meta.optString("name"));
        String year = meta.optString("releaseInfo", "");
        String run = TvFicha.runtime(meta.optString("runtime", ""));
        String genres = TvFicha.genres(meta.optJSONArray("genres"), 3);
        List<String> parts = new ArrayList<>();
        if (!year.isEmpty()) parts.add(year);
        if (!run.isEmpty()) parts.add(run);
        if (!genres.isEmpty()) parts.add(genres);
        String rating = meta.optString("imdbRating", "");
        String line = TextUtils.join("  ·  ", parts);
        metaText.setText(rating.isEmpty() || line.isEmpty() || hero == 2 ? line : line + "  ·");   // em B a nota fica na linha de baixo
        imdbBadge.setVisibility(rating.isEmpty() ? View.GONE : View.VISIBLE);
        imdbVal.setVisibility(rating.isEmpty() ? View.GONE : View.VISIBLE);
        imdbVal.setText(rating);

        String d = meta.optString("gfDesc", meta.optString("description", ""));
        final int castMax = hero >= 2 ? 4 : 3;
        List<String> cast = TvFicha.castNames(meta.optJSONArray("cast"), castMax);
        if (cast.isEmpty()) cast = castFromExtras();
        desc.setText(d);
        desc.setVisibility(d.isEmpty() ? View.GONE : View.VISIBLE);
        showCast(cast);
        if (!faded) { faded = true; fadeIn(metaRow); fadeIn(desc); if (hero < 2) fadeIn(castRow); }
        if (backdrop.getDrawable() == null) backdropImage();

        JSONArray vids = meta.optJSONArray("videos");
        if ("series".equals(meta.optString("type")) && vids != null && vids.length() > 0) {
            seasons.clear();
            for (int i = 0; i < vids.length(); i++) {
                JSONObject v = vids.optJSONObject(i);
                if (v == null) continue;
                int s = v.optInt("season", 0);
                List<JSONObject> l = seasons.get(s);
                if (l == null) seasons.put(s, l = new ArrayList<>());
                l.add(v);
            }
            for (List<JSONObject> l : seasons.values()) l.sort((a, b2) -> Integer.compare(a.optInt("episode"), b2.optInt("episode")));
            if (seasons.size() > 1) seasons.remove(0); // especiais só quando não há mais nada
        }
        String yt = Conta.trailerId(meta);
        trailerBtn.setTag(yt);
        trailerBtn.setVisibility(yt != null ? View.VISIBLE : View.GONE);
        android.util.Log.i(TvTrailerActivity.TAG, yt != null ? "botao trailer visivel id=" + yt : "sem trailer: botao ausente");
        updateButtons();
        updateHint();
    }

    /** elenco do Cinemeta na forma alternativa (app_extras.cast[].name) */
    private List<String> castFromExtras() {
        try {
            JSONObject ex = meta.optJSONObject("app_extras");
            JSONArray c = ex == null ? null : ex.optJSONArray("cast");
            if (c == null) return new ArrayList<>();
            JSONArray names = new JSONArray();
            for (int i = 0; i < c.length(); i++) { JSONObject o = c.optJSONObject(i); if (o != null) names.put(o.optString("name")); }
            return TvFicha.castNames(names, hero >= 2 ? 4 : 3);
        } catch (Exception e) { return new ArrayList<>(); }
    }

    /**
     * A linha do elenco (os nomes que se veem, no máximo 3): círculo com as iniciais e o nome. A foto é pedida fora da thread da tela
     * (CastPhotos) e entra em fusão por cima das iniciais quando chega; o tamanho do círculo é fixo, nada se mexe e o foco não passa por aqui.
     */
    private void showCast(List<String> names) {
        String sig = TextUtils.join("|", names);
        if (sig.equals(castSig)) return;
        castSig = sig;
        castRow.removeAllViews();
        if (names.isEmpty()) { castRow.setVisibility(View.GONE); if (castBlock != null) castBlock.setVisibility(View.GONE); return; }
        final int d = u(faceSize());
        final java.util.Map<String, CastFace> faces = new java.util.HashMap<>();
        final List<String> ask = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            final String n = names.get(i);
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            final CastFace face = new CastFace(this, n, d, TvHomeActivity.font(this, 700));
            item.addView(face, new LinearLayout.LayoutParams(d, d));
            TextView t = tx(n, hero == 1 ? 18 : 21, hero == 0 ? 0xFFC4C4CC : 0xFFD2D2D8, 500);
            if (hero == 1) shadow(t, u(8), u(2), 0xCC000000);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setMaxWidth(u(260));
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tl.leftMargin = u(hero == 1 ? 10 : 12);
            item.addView(t, tl);
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, d);
            if (i > 0) il.leftMargin = u(hero == 1 ? 30 : 40);
            castRow.addView(item, il);
            faces.put(n, face);
            String own = extrasPhoto(n);          // a ficha já traz a foto: usa-se essa e não se pede à Wikipédia
            if (own != null) loadFace(face, n, own, d); else ask.add(n);
        }
        if (!ask.isEmpty()) CastPhotos.resolve(this, ask, (name, url) -> {
            if (isFinishing()) return;
            CastFace f = faces.get(name);
            if (f == null) return;
            if (url == null || url.isEmpty()) { if (TvPerf.on) android.util.Log.i("GFFICHA", "elenco sem foto: " + name); return; }
            loadFace(f, name, url, d);
        });
        castRow.setVisibility(View.VISIBLE);
        if (castBlock != null) castBlock.setVisibility(View.VISIBLE);
    }

    /** foto que a própria ficha traz (app_extras.cast[].photo ou directors[].photo, só https) */
    private String extrasPhoto(String name) {
        try {
            JSONObject ex = meta.optJSONObject("app_extras");
            if (ex == null) return null;
            for (String k : new String[]{"cast", "directors"}) {
                JSONArray a = ex.optJSONArray(k);
                if (a != null) for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.optJSONObject(i);
                    if (o != null && name.equalsIgnoreCase(o.optString("name").trim())) { String u = o.optString("photo", ""); if (u.startsWith("https://")) return u; }
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    /** a foto no tamanho exato do círculo, já recortada (Glide: memória + disco); chega ao CastFace como bitmap pronto para a fusão */
    private void loadFace(final CastFace face, final String name, String url, int d) {
        Glide.with(this).asBitmap().load(url).diskCacheStrategy(DiskCacheStrategy.ALL).override(d, d).circleCrop().dontAnimate()
                .into(new CustomTarget<Bitmap>(d, d) {
                    @Override public void onResourceReady(@NonNull Bitmap r, @Nullable Transition<? super Bitmap> tr) {
                        face.setPhoto(r);
                        if (TvPerf.on) android.util.Log.i("GFFICHA", "elenco foto: " + name);
                    }
                    @Override public void onLoadCleared(@Nullable Drawable placeholder) { face.setPhoto(null); }
                });
    }

    /** título grande (136 px no desenho); os compridos encolhem e passam a 2 linhas */
    private String titleDone;

    private void applyTitle(String name) {
        if (name.equals(titleDone)) return;
        titleDone = name;
        if (hero != 0) { fitTitleHero(name); return; }
        final int[] sizes = {136, 120, 104, 92, 80, 72, 64};
        TextPaint tp = new TextPaint(title.getPaint());
        int chosen = 64, lines = 2;
        for (int sz : sizes) {
            tp.setTextSize(u(sz));
            int n = new StaticLayout(name, tp, u(1560), Layout.Alignment.ALIGN_CENTER, 1f, 0f, false).getLineCount();
            if ((sz >= 104 && n <= 1) || (sz < 104 && n <= 2)) { chosen = sz; lines = n; break; }
        }
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, u(chosen));
        title.setLineSpacing(0, lines > 1 ? 0.92f : 1f);
        title.setText(name);
    }

    /**
     * Desenhos novos: o título nunca se corta. Escolhe-se o maior tamanho com que o texto cabe no máximo de linhas (2 em A e C, 3 em B, a coluna estreita),
     * medido com o próprio pincel do título e com 4 % de folga na largura; se nem o mais pequeno couber, o texto acaba em "…" (nunca cortado a meio).
     */
    private void fitTitleHero(String name) {
        final int[] sizes = hero == 2 ? new int[]{84, 76, 68, 60, 54, 48} : hero == 3 ? new int[]{88, 80, 72, 64, 56, 48} : new int[]{104, 96, 88, 80, 72, 64, 56, 48};
        final int maxLines = hero == 2 ? 3 : 2;
        final int width = Math.round((hero == 2 ? u(760) : hero == 3 ? u(900) : u(1560)) * 0.96f);
        TextPaint tp = new TextPaint(title.getPaint());
        int chosen = sizes[sizes.length - 1], lines = maxLines;
        for (int sz : sizes) {
            tp.setTextSize(u(sz));
            int n = new StaticLayout(name, tp, width, Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false).getLineCount();
            if (n <= maxLines) { chosen = sz; lines = n; break; }
        }
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, u(chosen));
        title.setLineSpacing(0, lines > 1 ? 0.92f : 1f);
        title.setText(name);
        if (hero == 1 && lines == 2) {
            // duas linhas equilibradas (sem a última palavra sozinha): a menor largura que ainda dá 2 linhas, ao centro
            tp.setTextSize(u(chosen));
            int w = width;
            for (int t = width; t >= width / 2; t -= Math.max(4, u(8))) {
                if (new StaticLayout(name, tp, t, Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false).getLineCount() > 2) break;
                w = t;
            }
            ViewGroup.LayoutParams lp = title.getLayoutParams();
            if (lp != null) { lp.width = Math.min(u(1560), Math.round(w / 0.96f)); title.setLayoutParams(lp); }
        }
    }

    /** abre o trailer (YouTube) em ecrã inteiro dentro da app */
    private void openTrailer() {
        Object yt = trailerBtn.getTag();
        if (!(yt instanceof String)) return;
        Intent i = new Intent(this, TvTrailerActivity.class);
        i.putExtra("yt", (String) yt);
        i.putExtra("title", meta.optString("name"));
        startActivity(i);
    }

    private int firstSeason() {
        for (int s : seasons.keySet()) if (s > 0) return s;
        return seasons.isEmpty() ? 0 : seasons.firstKey();
    }

    private JSONObject video(String id) {
        for (List<JSONObject> l : seasons.values()) for (JSONObject v : l) if (id.equals(v.optString("id"))) return v;
        return null;
    }

    private boolean isSeries() { return "series".equals(meta.optString("type")); }

    /** qual vídeo o botão principal abre: o episódio onde parou, ou o primeiro */
    private String mainVideo() {
        if (!isSeries()) return meta.optString("id");
        // o episódio certo (ContinueRules.plan): onde parou, ou o seguinte se esse já acabou, mesmo que o estado da conta (de outra app) não tenha passado ao seguinte
        JSONObject lib = Conta.cachedItem(meta.optString("id"));
        if (lib != null) {
            io.github.gabrielxyz404.gabiflix.ContinueRules.Plan p = Conta.plan(lib, meta.optJSONArray("videos"));
            if (p.videoId != null && p.kind != io.github.gabrielxyz404.gabiflix.ContinueRules.Kind.NONE && video(p.videoId) != null) return p.videoId;
        }
        String r = Conta.resumeVideo(this, meta.optString("id"));
        if (r != null && video(r) != null) return r;
        List<JSONObject> l = seasons.get(firstSeason());
        return l != null && !l.isEmpty() ? l.get(0).optString("id") : null;
    }

    private JSONObject libState() {
        JSONObject it = Conta.cachedItem(meta.optString("id"));
        return it != null ? it.optJSONObject("state") : null;
    }

    private void updateButtons() {
        String id = meta.optString("id");
        String vid = full ? mainVideo() : null;
        long resume = vid != null ? Conta.resumeFor(this, id, vid) : 0;
        JSONObject st = libState();
        long dur = st != null ? st.optLong("duration") : 0;
        String ep = null;
        if (isSeries() && vid != null && video(vid) != null) ep = TvFicha.episodeTag(video(vid).optInt("season"), video(vid).optInt("episode"));
        playBtn.setText(TvFicha.playLabel(resume > 0, TvFicha.remainingMin(resume, dur), ep));
        playBtn.setProgress(resume > 0 ? TvFicha.fraction(resume, dur) : 0f);
        srcBtn.setVisibility(resume > 0 ? View.VISIBLE : View.GONE);
        boolean in = Conta.inLibrary(this, id);
        listBtn.setText(in ? "Na lista" : "Mais Tarde");
        listBtn.setIcon(in ? "M5 12.5l4.5 4.5L19 7.5" : "M12 5v14M5 12h14");
        // "Visto": visto = um único ✓ verde (o ícone); por ver = só o texto, sem ícone
        boolean seen = isWatchedMovie();
        seenBtn.setText("Visto");
        seenBtn.setIcon(seen ? "M5 12.5l4.5 4.5L19 7.5" : null);
        seenBtn.setIconGreen(seen);
    }

    private boolean isWatchedMovie() {
        if (isSeries()) return false;
        JSONObject st = libState();
        return st != null && st.optInt("flaggedWatched") > 0 && st.optLong("timeOffset") < Conta.MIN_RESUME_MS;
    }

    private boolean hasProgress() {
        JSONObject st = libState();
        return st != null && st.optLong("timeOffset") > 0;
    }

    @Override
    protected void onNextPick(String videoId, String metaJson) {
        if (full && videoId != null && video(videoId) != null) sources(videoId); else super.onNextPick(videoId, metaJson);
    }

    @Override
    protected void onProgressSaved() { if (full) { updateButtons(); if (lowerReady) epAdapter.refresh(); } }

    private void toggleList() {
        if (!Conta.loggedIn(this)) { startActivity(new Intent(this, TvLoginActivity.class)); return; }
        boolean add = !Conta.inLibrary(this, meta.optString("id"));
        listBtn.setText(add ? "Na lista" : "Mais Tarde");
        listBtn.setIcon(add ? "M5 12.5l4.5 4.5L19 7.5" : "M12 5v14M5 12h14");
        Context c = getApplicationContext();
        JSONObject m = meta;
        Net.async(() -> { Conta.setInLibrary(c, m, add); return true; }, (ok, e) -> {
            if (e != null) { Toast.makeText(this, "Não foi possível guardar.", Toast.LENGTH_SHORT).show(); updateButtons(); }
        });
    }

    /** "Visto": filme alterna visto / por ver; série marca o episódio atual como visto (e passa ao seguinte) */
    private void toggleSeen() {
        if (!Conta.loggedIn(this)) { startActivity(new Intent(this, TvLoginActivity.class)); return; }
        if (!full) { say("A carregar…"); return; }
        final String vid = mainVideo();
        if (vid == null) return;
        final boolean mark = isSeries() || !isWatchedMovie();
        JSONObject st = libState();
        long known = st != null ? st.optLong("duration") : 0;
        if (known <= 0) known = parseRuntimeMs(meta.optString("runtime", ""));
        final long len = known;
        final Context c = getApplicationContext();
        final JSONObject m = meta;
        Net.async(() -> { Conta.setWatched(c, m, vid, len, mark); return true; }, (ok, e) -> {
            if (isFinishing()) return;
            if (e != null) { Toast.makeText(this, "Não foi possível guardar.", Toast.LENGTH_SHORT).show(); return; }
            Toast.makeText(this, mark ? "Marcado como visto." : "Marcado como por ver.", Toast.LENGTH_SHORT).show();
            updateButtons();
            prefetchSources();
            if (lowerReady) epAdapter.refresh();
        });
    }

    private static long parseRuntimeMs(String r) {
        try {
            String d = r.replaceAll("[^0-9]", " ").trim().split(" ")[0];
            return d.isEmpty() ? 0 : Long.parseLong(d) * 60000L;
        } catch (Exception e) { return 0; }
    }

    /** segurar OK no Continuar tira o título do "Continuar a ver" (a linha do tempo volta ao início) */
    private boolean removeFromContinue() {
        if (!full || !hasProgress()) return false;
        Context c = getApplicationContext();
        String id = meta.optString("id");
        Net.async(() -> { Conta.rewind(c, id); return true; }, (ok, e) -> {
            if (e != null) { Toast.makeText(this, "Não foi possível remover.", Toast.LENGTH_SHORT).show(); return; }
            Toast.makeText(this, "Removido do Continuar a ver.", Toast.LENGTH_SHORT).show();
            updateButtons();
        });
        return true;
    }

    private void playMain() {
        if (!full) { say("A carregar…"); return; }
        String vid = mainVideo();
        if (vid == null) { say("Sem episódios disponíveis."); return; }
        // «Continuar» (ou o episódio seguinte de uma série que já se viu): toca já na fonte de sempre, no minuto onde parou; sem fonte igual abre a janela
        String id = meta.optString("id");
        boolean direct = Conta.loggedIn(this) && (Conta.resumeFor(this, id, vid) > 0 || (isSeries() && libState() != null && Conta.latestSourceOfSeries(this, id, vid) != null));
        if (direct) resumeDirect(meta, vid, !isSeries(), () -> sources(vid));
        else sources(vid);
    }

    // ---------- segunda página: temporadas, episódios e Semelhantes ----------

    private boolean hasEpisodes() { return isSeries() && !seasons.isEmpty(); }

    private boolean hasLower() { return full && (hasEpisodes() || simReady); }

    private void updateHint() {
        boolean show = hasLower();
        hintText.setText(hasEpisodes() ? "Episódios" : hero >= 2 ? "Elenco e semelhantes" : "Semelhantes");
        if (show && hint.getVisibility() != View.VISIBLE) { hint.setVisibility(View.VISIBLE); fadeIn(hint); }
        else if (!show) hint.setVisibility(View.GONE);
    }

    /** monta as filas da segunda página (uma vez; escondida) */
    private void prepareLower() {
        if (lowerReady || !full) return;
        lowerReady = true;
        // as filas só se constroem aqui (1,2 s depois da ficha à vista, ou quando o utilizador desce): a abertura da ficha não paga por elas
        rootView.addView(buildLower(), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (hasEpisodes()) {
            epBlock.setVisibility(View.VISIBLE);
            buildSeasons();
            String vid = mainVideo();
            JSONObject v = vid != null ? video(vid) : null;
            int s = v != null ? v.optInt("season") : firstSeason();
            if (!seasons.containsKey(s)) s = firstSeason();
            showSeason(s);
            List<JSONObject> l = seasons.get(s);
            if (l != null && vid != null) for (int i = 0; i < l.size(); i++) if (vid.equals(l.get(i).optString("id"))) lastEp = i;
        }
        if (simReady) showSimilar();
        if (!lowerOpen) lower.setVisibility(View.INVISIBLE);
    }

    private void buildSeasons() {
        chipsRow.removeAllViews();
        for (int s : seasons.keySet()) {
            TextView t = tx(s == 0 ? "Especiais" : "Temporada " + s, 22, 0xFFF4F4F6, 600);
            t.setPadding(u(26), u(11), u(26), u(11));
            StateListDrawable sd = new StateListDrawable();
            sd.addState(new int[]{android.R.attr.state_focused}, Ui.round(0xFFF4F4F6, u(28)));
            sd.addState(new int[]{}, Ui.round(0x00000000, u(28)));
            t.setBackground(sd);
            t.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{0xFF0B0B0F, 0xFFF4F4F6}));
            t.setFocusable(true);
            t.setClickable(true);
            t.setTag(s);
            t.setOnFocusChangeListener((v, has) -> { if (has && season != s) showSeason(s); });
            t.setOnClickListener(v -> focusEpisodes());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = u(8);
            chipsRow.addView(t, lp);
        }
    }

    private void showSeason(int s) {
        season = s;
        for (int i = 0; i < chipsRow.getChildCount(); i++) {
            View v = chipsRow.getChildAt(i);
            if (v.getTag() == null) continue;
            v.setAlpha(Integer.valueOf(s).equals(v.getTag()) ? 1f : 0.6f);
        }
        List<JSONObject> l = seasons.get(s);
        lastEp = 0;
        epAdapter.set(l == null ? new ArrayList<>() : l);
        episodes.scrollToPosition(0);
    }

    private View chipOf(int s) {
        for (int i = 0; i < chipsRow.getChildCount(); i++) if (Integer.valueOf(s).equals(chipsRow.getChildAt(i).getTag())) return chipsRow.getChildAt(i);
        return chipsRow.getChildCount() > 0 ? chipsRow.getChildAt(0) : null;
    }

    private void focusEpisodes() {
        int n = epAdapter.items.size();
        if (n == 0) return;
        PosterAdapter.focusAt(episodes, Math.max(0, Math.min(lastEp, n - 1)));
    }

    private void focusSimilar() {
        int n = simAdapter.items.size();
        if (n == 0) return;
        PosterAdapter.focusAt(simList, Math.max(0, Math.min(lastSim, n - 1)));
    }

    private int zoneOf(View f) {
        for (View v = f; v != null; ) {
            if (v == bar) return Z_BAR;
            if (v == chipsRow) return Z_CHIPS;
            if (v == episodes) return Z_EPS;
            if (v == simList) return Z_SIM;
            if (!(v.getParent() instanceof View)) return Z_NONE;
            v = (View) v.getParent();
        }
        return Z_NONE;
    }

    /** setas para cima/baixo: o movimento entre as duas páginas e entre as filas é decidido aqui (nunca fica à sorte da procura de foco do sistema) */
    private boolean vertical(boolean down, boolean repeat) {
        View f = getCurrentFocus();
        int z = zoneOf(f);
        if (z == Z_EPS) { View it = episodes.findContainingItemView(f); if (it != null) lastEp = Math.max(0, episodes.getChildAdapterPosition(it)); }
        if (z == Z_SIM) { View it = simList.findContainingItemView(f); if (it != null) lastSim = Math.max(0, simList.getChildAdapterPosition(it)); }
        switch (z) {
            case Z_BAR:
                if (down && !repeat) openLower();
                return true;
            case Z_CHIPS:
                if (down) focusEpisodes(); else if (!repeat) closeLower();
                return true;
            case Z_EPS:
                if (down) { if (simReady && simBlock.getVisibility() == View.VISIBLE) focusSimilar(); }
                else { View chip = chipOf(season); if (chip != null) chip.requestFocus(); }
                return true;
            case Z_SIM:
                if (down) return true;
                if (hasEpisodes()) { focusEpisodes(); rootView.post(this::flushSimilar); } else if (!repeat) closeLower();
                return true;
            default:
                // o foco perdeu-se (uma fila ainda a mudar): leva-o para onde faz sentido
                if (lowerOpen) { if (hasEpisodes()) focusEpisodes(); else focusSimilar(); } else playBtn.requestFocus();
                return true;
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (e.getAction() == KeyEvent.ACTION_DOWN && (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) && full) {
            if (vertical(k == KeyEvent.KEYCODE_DPAD_DOWN, e.getRepeatCount() > 0)) return true;
        }
        return super.dispatchKeyEvent(e);
    }

    /**
     * Sem withLayer() nas trocas de página: nas medições do emulador (3 variantes, 2 rondas) as camadas das duas páginas, só a da que entra, ou nenhuma deram os mesmos
     * quadros lentos e o mesmo p95, e cada camada de ecrã inteiro é uma textura de ~8 MB. Uma vista com alpha e filhos sobrepostos já ganha camada própria no motor gráfico.
     */
    private void openLower() {
        if (lowerOpen || !hasLower()) return;
        lowerOpen = true;
        prepareLower();
        View f = getCurrentFocus();
        lastBar = f != null && zoneOf(f) == Z_BAR ? f : playBtn;
        if (TvPerf.on) android.util.Log.i("GFFICHA", "desceu: segunda pagina");
        pageA.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        lower.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        lower.setAlpha(0f);
        lower.setTranslationY(u(150));
        lower.setVisibility(View.VISIBLE);
        pageA.animate().cancel();
        pageA.animate().translationY(-u(120)).alpha(0f).setDuration(240).setInterpolator(DECEL)
                .withEndAction(() -> { if (lowerOpen) pageA.setVisibility(View.INVISIBLE); }).start();
        lower.animate().cancel();
        lower.animate().translationY(0).alpha(1f).setDuration(240).setInterpolator(DECEL).start();
        scrim.animate().cancel();
        scrim.animate().alpha(0.74f).setDuration(240).start();
        if (hasEpisodes()) focusEpisodes(); else focusSimilar();
    }

    private void closeLower() {
        if (!lowerOpen) return;
        lowerOpen = false;
        if (TvPerf.on) android.util.Log.i("GFFICHA", "subiu: primeira pagina");
        lower.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        pageA.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        pageA.setVisibility(View.VISIBLE);
        (lastBar != null ? lastBar : playBtn).requestFocus();
        pageA.animate().cancel();
        pageA.animate().translationY(0).alpha(1f).setDuration(240).setInterpolator(DECEL).start();
        lower.animate().cancel();
        lower.animate().translationY(u(150)).alpha(0f).setDuration(240).setInterpolator(DECEL)
                .withEndAction(() -> { if (!lowerOpen) lower.setVisibility(View.INVISIBLE); }).start();
        scrim.animate().cancel();
        scrim.animate().alpha(0f).setDuration(240).start();
        rootView.post(this::flushSimilar);
    }

    @Override
    public void onBackPressed() {
        if (lowerOpen) { closeLower(); return; }
        super.onBackPressed();
    }

    // ---------- fontes ----------

    private SourcePicker picker;

    /** janela das fontes: provedores em cima, fontes (Real-Debrid / TorBox e qualidade) em baixo */
    private void sources(String videoId) {
        if (!Conta.loggedIn(this)) {
            Toast.makeText(this, "Entra na tua conta para ver as fontes.", Toast.LENGTH_LONG).show();
            startActivity(new Intent(this, TvLoginActivity.class));
            return;
        }
        final JSONObject m = meta;
        String what = meta.optString("name");
        JSONObject v = isSeries() ? video(videoId) : null;
        List<String> sub = new ArrayList<>();
        if (v != null) sub.add("T" + v.optInt("season") + " E" + v.optInt("episode"));
        String year = meta.optString("releaseInfo", ""), run = TvFicha.runtime(meta.optString("runtime", ""));
        if (!year.isEmpty()) sub.add(year);
        if (!run.isEmpty()) sub.add(run);
        final boolean[] done = {false};
        SourcePicker p = new SourcePicker(this, what, src -> { done[0] = true; play(m, videoId, src); });
        p.setInfo(TextUtils.join(" · ", sub), TvImages.backdropUrl(meta));
        p.onDismiss(() -> done[0] = true);
        p.show();
        picker = p;
        if (TvPerf.on) android.util.Log.i("GFPERF", "fontes: janela aberta");
        final boolean[] first = {false};
        Conta.streams(getApplicationContext(), m.optString("type"), videoId, (all, finished) -> {
            if ((!first[0] && !all.isEmpty()) || finished) { first[0] = true; if (TvPerf.on) android.util.Log.i("GFPERF", "fontes: lista n=" + all.size() + " fim=" + finished); }
            if (!done[0]) p.update(all, finished);
        });
    }

    @Override
    protected void onDestroy() {
        if (picker != null) picker.dismiss();
        super.onDestroy();
    }

    // ---------- lista de episódios ----------

    private final class EpisodeAdapter extends RecyclerView.Adapter<EpisodeAdapter.EH> {
        final List<JSONObject> items = new ArrayList<>();
        void set(List<JSONObject> l) { items.clear(); items.addAll(l); notifyDataSetChanged(); }
        /** só refaz os cartões (o foco não se perde, ao contrário de notifyDataSetChanged) */
        void refresh() { if (!items.isEmpty()) notifyItemRangeChanged(0, items.size()); }

        final class EH extends RecyclerView.ViewHolder {
            final ImageView img; final TextView name, overview, mark;
            final View bar, fill;
            EH(View v, ImageView i, TextView n, TextView o, TextView m, View b, View f) { super(v); img = i; name = n; overview = o; mark = m; bar = b; fill = f; }
        }

        @NonNull @Override
        public EH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context c = parent.getContext();
            LinearLayout card = new LinearLayout(c);
            card.setOrientation(LinearLayout.VERTICAL);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(u(Act.EP_W + 20), ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(u(5), u(4), u(5), u(4));
            card.setLayoutParams(lp);
            card.setPadding(u(10), u(10), u(10), u(10));
            StateListDrawable s = new StateListDrawable();
            GradientDrawable on = Ui.round(0xFF26262B, u(14));
            on.setStroke(Math.max(2, u(3)), 0xFFFFFFFF);
            s.addState(new int[]{android.R.attr.state_focused}, on);
            s.addState(new int[]{}, Ui.round(0x00000000, u(14)));
            card.setBackground(s);
            card.setFocusable(true);
            card.setClickable(true);

            FrameLayout thumb = new FrameLayout(c);
            thumb.setBackground(Ui.round(Ui.CARD, u(10)));
            thumb.setClipToOutline(true);
            ImageView img = new ImageView(c);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.addView(img, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            View bar = new View(c);
            bar.setBackgroundColor(0x99000000);
            thumb.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(3, u(5)), Gravity.BOTTOM));
            View fill = new View(c);
            fill.setBackgroundColor(0xFFE50914);
            thumb.addView(fill, new FrameLayout.LayoutParams(0, Math.max(3, u(5)), Gravity.BOTTOM | Gravity.START));
            card.addView(thumb, new LinearLayout.LayoutParams(u(Act.EP_W), u(Act.EP_H)));

            TextView n = tx("", 20, 0xFFF4F4F6, 600);
            n.setMaxLines(1);
            n.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(u(Act.EP_W), ViewGroup.LayoutParams.WRAP_CONTENT);
            nl.topMargin = u(10);
            card.addView(n, nl);
            TextView m = tx("Parou aqui", 14, 0xFFE50914, 700);
            card.addView(m, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView o = tx("", 16, 0xB3FFFFFF, 400);
            o.setMaxLines(2);
            o.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(u(Act.EP_W), ViewGroup.LayoutParams.WRAP_CONTENT);
            ol.topMargin = u(4);
            card.addView(o, ol);

            EH h = new EH(card, img, n, o, m, bar, fill);
            card.setOnClickListener(v -> {
                int p = h.getBindingAdapterPosition();
                if (p >= 0 && p < items.size()) sources(items.get(p).optString("id"));
            });
            // esquerda/direita: o vizinho é sempre o episódio ao lado (rola até lá se ainda não está no ecrã); nas pontas o foco fica
            card.setOnKeyListener((v, code, ev) -> {
                if (code != KeyEvent.KEYCODE_DPAD_LEFT && code != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
                if (ev.getAction() != KeyEvent.ACTION_DOWN) return true;
                int p = h.getBindingAdapterPosition();
                int t = p + (code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
                if (p >= 0 && t >= 0 && t < items.size()) PosterAdapter.focusAt(episodes, t);
                return true;
            });
            return h;
        }

        @Override
        public void onBindViewHolder(@NonNull EH h, int position) {
            JSONObject v = items.get(position);
            String name = v.optString("name", v.optString("title", ""));
            h.name.setText(v.optInt("episode") + ".  " + (name.isEmpty() ? "Episódio " + v.optInt("episode") : name));
            h.overview.setText(v.optString("overview", v.optString("description", "")));
            Ui.imageSized(h.img, v.optString("thumbnail", ""), u(Act.EP_W), u(Act.EP_H), "episodio");
            String id = meta.optString("id");
            String resume = Conta.resumeVideo(TvDetailActivity.this, id);
            long off = v.optString("id").equals(resume) ? Conta.resumeFor(TvDetailActivity.this, id, resume) : 0;
            h.mark.setVisibility(off > 0 ? View.VISIBLE : View.GONE);
            JSONObject st = libState();
            long dur = st != null ? st.optLong("duration") : 0;
            boolean show = off > 0 && dur > 0;
            h.bar.setVisibility(show ? View.VISIBLE : View.GONE);
            h.fill.setVisibility(show ? View.VISIBLE : View.GONE);
            if (show) {
                ViewGroup.LayoutParams lp = h.fill.getLayoutParams();
                lp.width = (int) (u(Act.EP_W) * Math.min(1.0, off / (double) dur));
                h.fill.setLayoutParams(lp);
            }
        }

        @Override public void onViewRecycled(@NonNull EH h) { com.bumptech.glide.Glide.with(h.img.getContext()).clear(h.img); }

        @Override public int getItemCount() { return items.size(); }
    }

    // ---------- vistas próprias ----------

    /** botão da faixa de vidro: ícone + texto; focado fica branco (texto escuro), os outros transparentes; barra fina de progresso na base do Continuar */
    static final class Act extends TextView {
        static final int EP_W = 340, EP_H = 191;   // (guardado aqui só para não espalhar constantes do desenho)
        private Path icon;
        private final Paint ip = new Paint(Paint.ANTI_ALIAS_FLAG), bp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int iconPx, padL, barH;
        private final float s;
        private final float radius;
        private final Path clip = new Path();
        private final RectF rect = new RectF();
        private float prog;

        Act(Context c, float s, String pathData, int accent) {
            super(c);
            this.s = s;
            iconPx = Math.round(26 * s);
            padL = Math.round(34 * s);
            barH = Math.max(3, Math.round(6 * s));
            radius = 38 * s;
            ip.setStyle(Paint.Style.STROKE);
            ip.setStrokeWidth(Math.max(1.5f, 2.2f * iconPx / 24f));
            ip.setStrokeCap(Paint.Cap.ROUND);
            ip.setStrokeJoin(Paint.Join.ROUND);
            bp.setColor(accent);
            setIcon(pathData);
            setPadding(icon != null ? padL + iconPx + Math.round(12 * s) : padL, 0, padL, 0);
            setGravity(Gravity.CENTER_VERTICAL);
            setSingleLine(true);
            setIncludeFontPadding(false);
            StateListDrawable sd = new StateListDrawable();
            sd.addState(new int[]{android.R.attr.state_focused}, Ui.round(0xFFF4F4F6, radius));
            sd.addState(new int[]{}, Ui.round(0x00000000, radius));
            setBackground(sd);
            setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{0xFF0B0B0F, 0xFFF4F4F6}));
            setFocusable(true);
            setClickable(true);
        }

        private boolean green, filled;
        void setIconFilled(boolean f) { if (f != filled) { filled = f; ip.setStyle(f ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE); invalidate(); } }
        void setIconGreen(boolean g) { if (g != green) { green = g; invalidate(); } }

        void setIcon(String d) {
            Path p = d == null ? null : PathParser.createPathFromPathData(d);
            if (p == null) {   // sem ícone: o texto passa a começar na margem esquerda normal
                if (icon != null || d == null) { icon = null; setPadding(padL, 0, padL, 0); invalidate(); }
                return;
            }
            if (icon == null) setPadding(padL + iconPx + Math.round(12 * s), 0, padL, 0);
            Matrix m = new Matrix();
            m.setScale(iconPx / 24f, iconPx / 24f);
            p.transform(m);
            icon = p;
            invalidate();
        }

        void setProgress(float p) { if (p != prog) { prog = p; invalidate(); } }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            if (icon != null) {
                ip.setColor(green ? (isFocused() ? 0xFF15803D : 0xFF4ADE80) : isFocused() ? 0xFF0B0B0F : 0xFFF4F4F6);
                c.save();
                c.translate(padL, (getHeight() - iconPx) / 2f);
                c.drawPath(icon, ip);
                c.restore();
            }
            if (prog > 0f) {
                rect.set(0, 0, getWidth(), getHeight());
                clip.reset();
                clip.addRoundRect(rect, radius, radius, Path.Direction.CW);
                c.save();
                c.clipPath(clip);
                c.drawRect(0, getHeight() - barH, getWidth() * prog, getHeight(), bp);
                c.restore();
            }
        }
    }

    /** seta para baixo da dica */
    static final class Chev extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path;

        Chev(Context c, int px) {
            super(c);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.5f, 2f * px / 24f));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(0xFF8A8A96);
            Path d = PathParser.createPathFromPathData("M6 9l6 6 6-6");
            Matrix m = new Matrix();
            m.setScale(px / 24f, px / 24f);
            if (d != null) d.transform(m);
            path = d;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas c) { if (path != null) c.drawPath(path, p); }
    }

    /** fundos estáticos do desenho: gradiente preto de baixo (52 % sólido), vinheta radial suave e brilho atrás do título */
    static final class Shade extends View {
        static final int BOTTOM = 0, VIGNETTE = 1, GLOW = 2;
        private final int kind;
        private final Paint p = new Paint();
        private int color;

        Shade(Context c, int kind) {
            super(c);
            this.kind = kind;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setColor(int c) { color = c; build(getWidth(), getHeight()); invalidate(); }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) { super.onSizeChanged(w, h, ow, oh); build(w, h); }

        private void build(int w, int h) {
            if (w <= 0 || h <= 0) return;
            if (kind == BOTTOM) {
                // linear-gradient(0deg, #000 52%, transparente 100%): preto sólido nos 52 % de baixo
                p.setShader(new LinearGradient(0, 0, 0, h, new int[]{0x00000000, 0xFF000000, 0xFF000000}, new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
            } else if (kind == VIGNETTE) {
                // radial-gradient(130% 100% at 50% 30%, transparente 55%, #000000A6 100%)
                float cx = w * 0.5f, cy = h * 0.3f, rx = w * 1.3f;
                RadialGradient g = new RadialGradient(cx, cy, rx, new int[]{0x00000000, 0x00000000, 0xA6000000}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
                Matrix m = new Matrix();
                m.setScale(1f, h / rx, cx, cy);
                g.setLocalMatrix(m);
                p.setShader(g);
            } else {
                if (color == 0) { p.setShader(null); return; }
                float cx = w * 0.5f, cy = h * 0.5f, rx = w * 0.5f;
                RadialGradient g = new RadialGradient(cx, cy, rx, new int[]{color, color & 0x00FFFFFF}, null, Shader.TileMode.CLAMP);
                Matrix m = new Matrix();
                m.setScale(1f, 0.5f, cx, cy);
                g.setLocalMatrix(m);
                p.setShader(g);
            }
        }

        @Override protected void onDraw(Canvas c) { if (p.getShader() != null) c.drawRect(0, 0, getWidth(), getHeight(), p); }
    }
}
