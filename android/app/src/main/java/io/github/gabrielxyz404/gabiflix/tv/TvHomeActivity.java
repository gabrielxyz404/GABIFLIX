package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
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
 * Tela inicial da TV, desenho "Prateleira": em cima o título em destaque do serviço selecionado (imagem, nome e sinopse);
 * embaixo a fila de serviços, com o selecionado maior e com contorno branco. Navega-se só com as setas e o OK.
 * Leve para a TV de 32 bits: uma só imagem grande de cada vez (só depois de o foco parar um instante), sem camadas de placa de vídeo
 * e só o aumento do cartão selecionado como animação.
 */
public class TvHomeActivity extends TvBase {

    private static final int BG = 0xFF07070A;
    private static final int N = Services.ALL.size();

    private RecyclerView list;
    private ImageView heroImg;
    private TextView heroTag, heroTitle, heroText;
    private LinearLayout heroTagRow;
    private ImageView heroTagLogo;
    private int lastFocused = 0;          // serviço selecionado por último (o foco volta a ele depois dos ícones do topo)
    private Runnable heroImageTask;
    private String heroImageUrl = "";
    private int heroPos = 0;              // serviço cujo destaque está na tela (roda sozinho; com o foco num serviço, mostra esse)
    private LinearLayout dots;            // pontos do destaque (um por serviço)
    private int dotOn = -1;               // qual ponto está aceso
    private LinearLayout contBox;         // "Continuar a ver" (só com histórico)
    private RecyclerView contList;
    private PosterAdapter contAdapter;
    private static final long ROTATE_MS = 8000;
    private final Runnable rotate = new Runnable() {
        @Override public void run() {
            if (!alive()) return;
            View f = getCurrentFocus();
            boolean onService = f != null && f.getParent() == list; // com o foco num serviço, o destaque fica nesse serviço
            if (!onService) showHero((heroPos + 1) % N, false);
            list.postDelayed(this, ROTATE_MS);
        }
    };

    /** só nos testes: a biblioteca de mentira pedida em gfTestLib ({"tt123": {"type":..,"name":..,"state":{..}}}); sem ela, vazia */
    private static java.util.Map<String, org.json.JSONObject> testLibrary(String json) {
        java.util.Map<String, org.json.JSONObject> m = new java.util.concurrent.ConcurrentHashMap<>();
        if (json == null) return m;
        try {
            org.json.JSONObject o = new org.json.JSONObject(json);
            java.util.Iterator<String> k = o.keys();
            while (k.hasNext()) { String id = k.next(); org.json.JSONObject it = o.getJSONObject(id); it.put("_id", id); m.put(id, it); }
        } catch (Exception ignored) {}
        return m;
    }

    /** o título em destaque de um serviço */
    private static final class Feature { String title = "", text = "", image = "", info = ""; }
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

    /** o último destaque de cada serviço, guardado: o Início pinta já na abertura e atualiza quando o de agora chega */
    private void loadSavedFeatures() {
        try {
            android.content.SharedPreferences p = getApplicationContext().getSharedPreferences(HERO_PREFS, MODE_PRIVATE);
            for (Services.Service s : Services.ALL) {
                String j = p.getString("hero-" + s.id, null);
                if (j == null) continue;
                JSONObject o = new JSONObject(j);
                Feature f = new Feature();
                f.title = o.optString("t"); f.text = o.optString("x"); f.image = o.optString("i"); f.info = o.optString("n");
                if (!f.title.isEmpty() && !f.image.isEmpty()) features.put(s.id, f);
            }
        } catch (Exception ignored) {}
    }

    private void saveFeature(String serviceId, Feature f) {
        if (f == null || f.title.isEmpty() || f.image.isEmpty()) return;
        try {
            JSONObject o = new JSONObject().put("t", f.title).put("x", f.text).put("i", f.image).put("n", f.info);
            getApplicationContext().getSharedPreferences(HERO_PREFS, MODE_PRIVATE).edit().putString("hero-" + serviceId, o.toString()).apply();
        } catch (Exception ignored) {}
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

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (io.github.gabrielxyz404.gabiflix.MainActivity.duplicateLauncher(this)) { finish(); return; }   // ícone tocado com o app (e o filme) já abertos: não cobre a tarefa
        io.github.gabrielxyz404.gabiflix.Site.useTestBase(getIntent().getStringExtra("gfTestSite")); // só nos testes: o site da branch
        // só nos testes: os dois endereços do site (novo,antigo) a testar, em vez dos do GitHub Pages
        String testHosts = getIntent().getStringExtra("gfTestSiteHosts");
        if (testHosts != null && testHosts.contains(",")) io.github.gabrielxyz404.gabiflix.Site.useTestHosts(testHosts.split(",")[0], testHosts.split(",")[1]);
        if (getIntent().getStringExtra("gfTestApi") != null) {   // só nos testes (gfTestLib: biblioteca de mentira, {"codigo": {item}})
            Stremio.useTestApi(getIntent().getStringExtra("gfTestApi"));
            if (getIntent().getBooleanExtra("gfTestApiLive", false)) Stremio.testLogin(getApplicationContext());   // conta de mentira, mas a biblioteca vem da API de teste (caminho de verdade)
            else Stremio.fakeLibrary(getApplicationContext(), testLibrary(getIntent().getStringExtra("gfTestLib")));
            Stremio.testShiftHours(getIntent().getIntExtra("gfTestHourShift", 0));
        }
        new Thread(io.github.gabrielxyz404.gabiflix.Site::resolve).start(); // descobre já qual endereço do site responde
        getWindow().getDecorView().setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setClipChildren(false);

        // ---------- metade de cima: o destaque do serviço selecionado ----------
        FrameLayout hero = new FrameLayout(this);
        hero.setClipChildren(true); // a imagem (CENTER_CROP) maior que a vista não pode vazar para baixo, por cima dos serviços
        heroImg = new ImageView(this);
        heroImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        heroImg.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        hero.addView(heroImg, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // esmaecimentos do destaque numa só camada (Scrim): escurece a esquerda (onde está o texto), esmaece para o preto nos ~55 % de baixo (a fila de serviços fica
        // sempre sobre fundo escuro, seja qual for a imagem ou a cor do serviço) e sombreia o topo; antes eram três degradês translúcidos um por cima do outro
        View shade = new View(this);
        shade.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        shade.setBackground(new Scrim(BG)
                .linear(Scrim.LEFT, 1f, 0, new int[]{0xFF, 0xD9, 0x00}, null)
                .linear(Scrim.BOTTOM, 0.55f, Ui.dp(this, 150), new int[]{0xFF, 0xFA, 0xD9, 0x99, 0x4D, 0x1A, 0x00}, null)
                .linear(Scrim.TOP, 0f, Ui.dp(this, 100), new int[]{0xB3, 0x00}, null));
        hero.addView(shade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // topo: logo e nome à esquerda, ícones à direita
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(this, 48), Ui.dp(this, 22), Ui.dp(this, 48), Ui.dp(this, 6));
        top.setClipChildren(false); // o ícone selecionado cresce sem ser cortado
        top.setClipToPadding(false);
        ImageView logo = new ImageView(this);
        logo.setImageResource(io.github.gabrielxyz404.gabiflix.R.mipmap.ic_frameplay);
        top.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
        top.addView(Ui.space(this, 12, 1));
        TextView home = Ui.text(this, "FramePlay", 22, true, Ui.TEXT);
        outfit(home, 700);
        top.addView(home, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TvTopBar.Acoes acts = new TvTopBar.Acoes() {
            @Override public void later() { startActivity(new Intent(TvHomeActivity.this, TvSearchActivity.class).putExtra("library", true)); }
            @Override public void search() { startActivity(new Intent(TvHomeActivity.this, TvSearchActivity.class)); }
            @Override public void update() { Updater.run(TvHomeActivity.this); prefetchSoon(); }
            @Override public void account() { onAccount(); }
        };
        java.util.List<View> topBtns = new java.util.ArrayList<>();
        String[][] defs = {{"later", "Mais Tarde"}, {"search", "Pesquisar"}, {"refresh", "Atualizar"}, {"account", "Perfil"}};
        Runnable[] runs = {acts::later, acts::search, acts::update, acts::account};
        for (int i = 0; i < defs.length; i++) {
            View v = TvTopBar.pill(this, defs[i][0], defs[i][1]);
            final Runnable r = runs[i];
            v.setOnClickListener(x -> r.run());
            top.addView(v);
            topBtns.add(v);
        }
        if (!topBtns.isEmpty()) {
            View first = topBtns.get(0);
            first.setId(View.generateViewId());
            first.setNextFocusLeftId(first.getId()); // à esquerda do primeiro ícone não salta para os cartões
            View last = topBtns.get(topBtns.size() - 1);
            last.setId(View.generateViewId());
            last.setNextFocusRightId(last.getId());
        }
        for (View v : topBtns) { // para baixo, o foco volta ao serviço onde estava
            v.setOnKeyListener((x, code, ev) -> {
                if (code == KeyEvent.KEYCODE_DPAD_DOWN && ev.getAction() == KeyEvent.ACTION_DOWN) { focusCard(lastFocused, 0); return true; }
                return false;
            });
        }
        hero.addView(top, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        // texto do destaque
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        heroTag = Ui.text(this, "", 11, true, 0xFFFF4D55);
        outfit(heroTag, 600);
        heroTag.setLetterSpacing(0.12f);
        // «EM ALTA NO» + logótipo do serviço (sem logótipo, o texto de sempre); a linha tem sempre a mesma altura
        heroTagRow = new LinearLayout(this);
        heroTagRow.setOrientation(LinearLayout.HORIZONTAL);
        heroTagRow.setGravity(Gravity.CENTER_VERTICAL);
        heroTagRow.setMinimumHeight(Ui.dp(this, 22));
        heroTagRow.addView(heroTag);
        heroTagLogo = new ImageView(this);
        heroTagLogo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        heroTagLogo.setVisibility(View.GONE);
        heroTagRow.addView(heroTagLogo, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 16)));
        heroTitle = Ui.text(this, "", 32, true, Ui.TEXT);
        outfit(heroTitle, 700);
        heroTitle.setMaxLines(2);
        heroTitle.setEllipsize(TextUtils.TruncateAt.END);
        heroText = Ui.text(this, "", 13, false, 0xFFC4C4CC);
        outfit(heroText, 400);
        heroText.setMaxLines(2);
        heroText.setEllipsize(TextUtils.TruncateAt.END);
        heroText.setLineSpacing(0, 1.25f);
        info.addView(heroTagRow);
        info.addView(Ui.space(this, 1, 8));
        info.addView(heroTitle);
        info.addView(Ui.space(this, 1, 10));
        info.addView(heroText);
        // pontos: qual dos serviços está no destaque
        dots = new LinearLayout(this);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < N; i++) {
            View d = new View(this);
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(Ui.dp(this, 5), Ui.dp(this, 5));
            dl.setMargins(0, 0, Ui.dp(this, 6), 0);
            dots.addView(d, dl);
        }
        LinearLayout.LayoutParams dsl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dsl.setMargins(0, Ui.dp(this, 12), 0, 0);
        info.addView(dots, dsl);
        FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(Ui.dp(this, 470), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
        il.setMargins(Ui.dp(this, 48), 0, 0, Ui.dp(this, 14));
        hero.addView(info, il);
        root.addView(hero, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---------- metade de baixo: os serviços ----------
        LinearLayout shelf = new LinearLayout(this);
        shelf.setOrientation(LinearLayout.VERTICAL);
        shelf.setClipChildren(false);
        shelf.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 6));
        TextView head = Ui.text(this, "Serviços", 14, true, 0xFFC4C4CC);
        outfit(head, 600);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hl.setMargins(Ui.dp(this, 48), 0, 0, 0);
        shelf.addView(head, hl);
        list = PosterAdapter.list(this);
        list.setClipChildren(false);
        list.setPadding(Ui.dp(this, 43), 0, Ui.dp(this, 43), 0);
        PosterAdapter.Linear hlm = new PosterAdapter.Linear(this, RecyclerView.HORIZONTAL);
        hlm.smooth = false;
        list.setLayoutManager(hlm);
        list.setHasFixedSize(true);
        list.setItemViewCacheSize(N + 2);
        list.setAdapter(new Cards());
        shelf.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(shelf, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---------- "Continuar a ver" (por baixo dos serviços; só aparece com histórico) ----------
        contBox = new LinearLayout(this);
        contBox.setOrientation(LinearLayout.VERTICAL);
        contBox.setClipChildren(false);
        contBox.setPadding(0, 0, 0, Ui.dp(this, 14));
        contBox.setVisibility(View.GONE);
        TextView ch = Ui.text(this, "Continuar a ver", 14, true, 0xFFC4C4CC);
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
        root.addView(contBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);
        loadSavedFeatures();
        showHero(0, true);
        focusCard(0, 0);
        prefetch();
        // Um fecho com erro NÃO mostra nada aos pais (era uma janela com o rasto técnico): o CrashReporter já guardou o erro (java-*.txt) e envia-o sozinho
        // no arranque seguinte. Aqui só se apaga o ficheiro antigo da TV, que ficava à espera de ser mostrado.
        String crash = takeCrash(this);
        if (crash != null) android.util.Log.w("GFCRASH", "o app tinha fechado com um erro (enviado pelo CrashReporter): " + crash.split("\n")[0]);
        testPlay(getIntent());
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
                if (s.id.equals("cinemateca")) Stremio.data("cine-classicos");
                if (s.id.equals("netflix")) { Stremio.data("netflix-top10-br-series"); Stremio.data("netflix-top10-br-movie"); }
            } catch (Exception ignored) {}
            return f;
        }, (f, e) -> {
            loading.remove(s.id);
            if (!alive()) return;
            Retry r = retryFor(s.id);
            if (f == null) { r.fail(); return; }
            r.ok();
            features.put(s.id, f);
            saveFeature(s.id, f);
            if (idx == heroPos) showHero(idx, false);
        });
    }

    /** o primeiro título em alta do serviço, com a sinopse em português */
    private static Feature loadFeature(Services.Service s) throws Exception {
        boolean cine = s.id.equals("cinemateca");
        JSONArray arr = cine ? Stremio.data("cine-cinemas").optJSONArray("metas") : Stremio.data(s.id + "-home").optJSONArray("top10");
        if ((arr == null || arr.length() == 0) && !cine) arr = Stremio.data(s.id + "-home").optJSONArray("movie");
        Feature f = new Feature();
        if (arr == null) return f;
        for (int i = 0; i < arr.length() && i < 10; i++) {
            JSONObject m = arr.optJSONObject(i);
            if (m == null || m.optString("name").isEmpty()) continue;
            String id = m.optString("id");
            String bg = m.optString("background", "");
            if (bg.isEmpty() && id.startsWith("tt")) bg = "https://images.metahub.space/background/medium/" + id + "/img";
            if (bg.isEmpty()) continue;
            f.title = m.optString("name");
            f.image = bg;
            f.info = m.optString("releaseInfo", "");
            String d = Stremio.ptDescription(id);
            f.text = d != null ? d : "";
            break;
        }
        return f;
    }

    /** mostra o destaque do serviço (o texto já; a imagem só depois de o foco parar um instante) */
    private void showHero(int pos, boolean now) {
        heroPos = pos;
        if (dotOn != pos) { // só os dois pontos que mudam (o que sai e o que entra), não os 9 a cada troca de serviço
            int before = dotOn;
            dotOn = pos;
            for (int i = 0; i < dots.getChildCount(); i++) {
                if (before >= 0 && i != before && i != pos) continue;
                View d = dots.getChildAt(i);
                d.setBackground(Ui.round(i == pos ? 0xFFFFFFFF : 0x59FFFFFF, Ui.dp(this, 3)));
                ViewGroup.LayoutParams dl = d.getLayoutParams();
                int w = Ui.dp(this, i == pos ? 16 : 5);
                if (dl.width != w) { dl.width = w; d.setLayoutParams(dl); }
            }
        }
        Services.Service s = Services.ALL.get(pos);
        int[] look = look(s.id);
        Feature f = features.get(s.id);
        boolean cine = s.id.equals("cinemateca");
        String art = ART.containsKey(s.id) ? ART.get(s.id) : "NO";
        android.graphics.Bitmap tagLogo = ServiceLogos.bitmap(this, s.id);
        if (tagLogo != null) {
            float a = ServiceLogos.aspect(tagLogo);
            int h = a < 1.2f ? 22 : 16;   // desenhos altos um pouco maiores, os largos mais baixos
            LinearLayout.LayoutParams ll = (LinearLayout.LayoutParams) heroTagLogo.getLayoutParams();
            ll.height = Ui.dp(this, h); ll.width = Math.round(Ui.dp(this, h) * a); ll.leftMargin = Ui.dp(this, 8);
            heroTagLogo.setImageBitmap(tagLogo); heroTagLogo.setVisibility(View.VISIBLE);
            heroTag.setText("EM ALTA " + art);
            heroTag.setContentDescription("EM ALTA " + art + " " + s.name.toUpperCase());
        } else {
            heroTagLogo.setVisibility(View.GONE);
            heroTag.setText("EM ALTA " + art + " " + s.name.toUpperCase());
            heroTag.setContentDescription(null);
        }
        heroTag.setTextColor(look[0]);
        if (f != null && !f.title.isEmpty()) {
            heroTitle.setText(f.title);
            heroText.setText(f.text.isEmpty() ? f.info : f.text);
            if (TvPerf.on) android.util.Log.i("GFPERF", "home-hero|" + s.id + "|" + f.title);
        } else {
            heroTitle.setText(s.name);
            heroText.setText(cine ? "Cinema, clássicos e o que não está nos streamings" : "Ver catálogo");
            if (f == null) prefetchOne(s);
        }
        if (heroImageTask != null) list.removeCallbacks(heroImageTask);
        final String url = f != null ? f.image : "";
        if (url.isEmpty() || url.equals(heroImageUrl)) return;
        heroImageTask = () -> {
            if (!alive() || heroPos != pos) return;
            heroImageUrl = url;
            // no tamanho da vista (no máximo 800 px de largura, ~0,4 MB em RGB565) e fora da memória do Glide: só a imagem visível fica na memória
            int vw = heroImg.getWidth(), vh = heroImg.getHeight();
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            if (vw <= 0 || vh <= 0) { vw = dm.widthPixels; vh = Math.round(dm.heightPixels * 0.55f); }
            int w = Math.min(vw, 800);
            int h = Math.max(1, Math.round(w * (float) vh / vw));
            com.bumptech.glide.Glide.with(TvImages.safe(heroImg.getContext())).load(url)
                    .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.ALL).skipMemoryCache(true)
                    .format(com.bumptech.glide.load.DecodeFormat.PREFER_RGB_565).override(w, h).centerCrop()
                    .transition(com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(150))
                    .into(heroImg);
        };
        list.postDelayed(heroImageTask, now ? 0 : 150);
    }

    /** só para os testes automáticos: abre um vídeo direto no player */
    private void testPlay(Intent i) {
        // só nos testes (com a API de teste): como se o player tivesse fechado a meio de um vídeo: o próximo onResume entrega o progresso à biblioteca
        // {"meta": {id,type,name,poster}, "videoId": "...", "time": ms, "length": ms}
        String played = i != null ? i.getStringExtra("gfTestPlayed") : null;
        if (played != null && Stremio.testApi()) {
            try {
                JSONObject p = new JSONObject(played);
                String vid = p.getString("videoId");
                getSharedPreferences("gf-tv-play", MODE_PRIVATE).edit().putString("meta", p.getJSONObject("meta").toString()).putString("videoId", vid).putString("url", "http://x/e1").commit();
                getSharedPreferences("gf-last-session", MODE_PRIVATE).edit().putLong("time", p.getLong("time")).putLong("length", p.getLong("length")).putBoolean("ended", false)
                        .putString("url", "http://x/e1").putString("videoId", vid).commit();
            } catch (Exception e) { android.util.Log.e("GFTest", "gfTestPlayed: " + e); }
            return;
        }
        if (i != null && i.getBooleanExtra("gfTestPicker", false)) {
            java.util.List<Stremio.Source> l = new java.util.ArrayList<>();
            String[][] f = {
                    {"Torrentio", "[RD+] Torrentio\n1080p", "Filme.2024.1080p.WEB-DL.DUAL.mkv\n👤 120 💾 2.4 GB ⚙️ TPB"},
                    {"Torrentio", "[TB+] Torrentio\n4k", "Filme.2024.2160p.HDR.mkv\n👤 80 💾 14.2 GB ⚙️ RARBG"},
                    {"Torrentio", "[RD download] Torrentio\n720p", "Filme.2024.720p.mkv\n👤 5 💾 900 MB"},
                    {"Torrentio", "[TB+] Torrentio\n1080p", "Filme.2024.1080p.Dublado.PT-BR.mkv\n💾 3.1 GB"},
                    {"TorrentsDB", "[RD+] TorrentsDB 1080p", "Filme 2024 1080p BluRay\n💾 8.7 GB"},
                    {"TorrentsDB", "[TB⚡] TorrentsDB 720p", "Filme 2024 720p\n💾 1.2 GB"}};
            if (i.getBooleanExtra("gfTest4k", false)) f = new String[][]{   // só nos testes do 4K de verdade: nativo, ampliado, um que o leitor vai medir e 1080p
                    {"Torrentio", "[RD+] Torrentio\n4k DV | HDR", "Oppenheimer.2023.2160p.WEB-DL.DV.HDR10.DDP5.1.Atmos.x265-GRP\n👤 80 💾 18.4 GB ⚙️ RARBG"},
                    {"Torrentio", "[RD+] Torrentio\n4k", "Real Steel (2011) UpScaled 2160p H265 10bit HDR DDP5.1 Atmos\n👤 12 💾 18.4 GB ⚙️ YTS"},
                    {"Torrentio", "[TB+] Torrentio\n4k", "Filme.2024.NaoE4K.2160p.WEB-DL.x265-GRP.mkv\n👤 30 💾 7.5 GB ⚙️ TPB"},
                    {"Torrentio", "[RD+] Torrentio\n1080p", "Filme.2024.1080p.WEB-DL.mkv\n👤 120 💾 2.4 GB ⚙️ TPB"}};
            for (String[] x : f) { Stremio.Source s = new Stremio.Source(); s.addon = x[0]; s.name = x[1]; s.title = x[2]; s.url = "http://x/" + l.size(); l.add(s); }
            SourcePicker p = new SourcePicker(this, "Filme de teste", src -> {});
            p.show();
            if (i.getBooleanExtra("gfTestPickerLate", false)) {
                // só para os testes: os addons respondem um a um. O 1º traz as fontes que o teste vai percorrer com o controle; os outros chegam
                // 5 s e 9 s depois (como um addon lento) e a seleção do teste NÃO pode ser mexida por eles.
                java.util.List<Stremio.Source> first = new java.util.ArrayList<>();
                for (Stremio.Source s : l) if ("Torrentio".equals(s.addon)) first.add(s);
                java.util.List<Stremio.Source> second = new java.util.ArrayList<>(first);
                java.util.List<Stremio.Source> third = new java.util.ArrayList<>(first);
                for (Stremio.Source s : l) if ("TorrentsDB".equals(s.addon)) { second.add(s); third.add(s); }
                Stremio.Source extra = new Stremio.Source(); extra.addon = "Outro"; extra.name = "[RD+] Outro 1080p"; extra.title = "Filme 2024 1080p\n💾 1 GB"; extra.url = "http://x/9";
                third.add(extra);
                list.postDelayed(() -> p.update(first, false), 500);
                list.postDelayed(() -> p.update(second, false), 5000);
                list.postDelayed(() -> p.update(third, true), 9000);
                return;
            }
            list.postDelayed(() -> p.update(l, true), 500);
            return;
        }
        if (i != null && i.getBooleanExtra("gfTestContinue", false)) {
            Net.async(() -> {
                java.util.Map<String, org.json.JSONObject> m = new java.util.LinkedHashMap<>();
                int n = 0;
                for (String id : Stremio.ids("netflix")) {
                    org.json.JSONObject meta = null;
                    String type = "movie";
                    for (String t : new String[]{"movie", "series"}) {
                        try { meta = Stremio.meta(t, id); type = t; break; } catch (Exception ignored) {}
                    }
                    if (meta == null) continue;
                    org.json.JSONObject st = new org.json.JSONObject().put("timeOffset", 900000L).put("duration", 2700000L)
                            .put("lastWatched", "2026-10-26T20:00:0" + n + ".000Z").put("video_id", org.json.JSONObject.NULL);
                    m.put(id, new org.json.JSONObject().put("_id", id).put("type", type).put("name", meta.optString("name"))
                            .put("poster", meta.optString("poster", "")).put("state", st));
                    if (++n >= 3) break;
                }
                return m;
            }, (m, e) -> {
                if (m != null) Stremio.fakeLibrary(getApplicationContext(), m);
                startActivity(new Intent(this, TvCatalogActivity.class).putExtra("service", "netflix"));
            });
            return;
        }
        if (i != null && i.getBooleanExtra("gfTestHomeContinue", false)) {
            // só para os testes: histórico de mentira com 3 títulos da Netflix a meio, mostrado na Início
            Net.async(() -> {
                java.util.Map<String, org.json.JSONObject> m = new java.util.LinkedHashMap<>();
                int n = 0;
                for (String id : Stremio.ids("netflix")) {
                    org.json.JSONObject meta = null;
                    String type = "movie";
                    for (String t : new String[]{"movie", "series"}) {
                        try { meta = Stremio.meta(t, id); type = t; break; } catch (Exception ignored) {}
                    }
                    if (meta == null) continue;
                    org.json.JSONObject st = new org.json.JSONObject().put("timeOffset", 900000L).put("duration", 2700000L)
                            .put("lastWatched", "2026-10-26T20:00:0" + n + ".000Z").put("video_id", type.equals("series") ? id + ":2:5" : org.json.JSONObject.NULL);
                    m.put(id, new org.json.JSONObject().put("_id", id).put("type", type).put("name", meta.optString("name"))
                            .put("poster", meta.optString("poster", "")).put("state", st));
                    if (++n >= 3) break;
                }
                return m;
            }, (m, e) -> {
                if (m != null) Stremio.fakeLibrary(getApplicationContext(), m);
                loadContinue();
            });
            return;
        }
        if (i != null && i.getStringExtra("gfTestQuery") != null) { // só para os testes: abre a pesquisa já com este texto
            startActivity(new Intent(this, TvSearchActivity.class).putExtra("gfTestQuery", i.getStringExtra("gfTestQuery")));
            return;
        }
        if (i != null && i.getBooleanExtra("gfTestLibrary", false)) {
            startActivity(new Intent(this, TvSearchActivity.class).putExtra("library", true));
            return;
        }
        // só nos testes: o player acabou o episódio 1 de uma série (como se tivesse passado sozinho para o 2): o progresso é entregue à biblioteca (de mentira)
        // e a página da série tem de oferecer o episódio 2 (e a série continuar no Continuar a ver)
        if (i != null && i.getStringExtra("gfTestEpisodeEnd") != null) {
            try {
                String sid = i.getStringExtra("gfTestEpisodeEnd");   // por exemplo tt0903747
                org.json.JSONObject st = new org.json.JSONObject().put("timeOffset", 600000L).put("duration", 2700000L).put("lastWatched", "2026-11-28T20:00:00.000Z")
                        .put("video_id", sid + ":1:1").put("timeWatched", 0).put("overallTimeWatched", 0).put("timesWatched", 0).put("flaggedWatched", 0).put("watched", org.json.JSONObject.NULL);
                org.json.JSONObject item = new org.json.JSONObject().put("_id", sid).put("type", "series").put("name", "Série de teste").put("poster", "")
                        .put("removed", false).put("temp", false).put("state", st);
                java.util.Map<String, org.json.JSONObject> m = new java.util.concurrent.ConcurrentHashMap<>();
                m.put(sid, item);
                Stremio.fakeLibrary(getApplicationContext(), m);
                org.json.JSONObject meta = new org.json.JSONObject().put("id", sid).put("type", "series").put("name", "Série de teste");
                org.json.JSONArray vids = new org.json.JSONArray();
                for (int e = 1; e <= 3; e++) vids.put(new org.json.JSONObject().put("id", sid + ":1:" + e).put("season", 1).put("episode", e).put("name", "Episódio " + e));
                meta.put("videos", vids);
                getSharedPreferences("gf-tv-play", MODE_PRIVATE).edit().putString("meta", meta.toString()).putString("videoId", sid + ":1:1").putString("url", "http://x/e1").apply();
                getSharedPreferences("gf-chain", MODE_PRIVATE).edit().putString("list", new org.json.JSONArray().put(new org.json.JSONObject()
                        .put("videoId", sid + ":1:1").put("time", 2700000L).put("length", 2700000L).put("ended", true).put("url", "http://x/e1")).toString()).apply();
                startActivity(new Intent(this, TvDetailActivity.class).putExtra("meta", meta.toString()));
            } catch (Exception e) { android.util.Log.e("GFTest", "gfTestEpisodeEnd: " + e); }
            return;
        }
        String testMeta = i != null ? i.getStringExtra("gfTestMeta") : null;
        if (testMeta != null) {
            Intent d = new Intent(this, TvDetailActivity.class);
            d.putExtra("meta", testMeta);
            if (i.getStringExtra("gfTestService") != null) d.putExtra("service", i.getStringExtra("gfTestService")); // só nos testes: de que serviço se "veio"
            startActivity(d);
            return;
        }
        String url = i != null ? i.getStringExtra("gfTestUrl") : null;
        if (url == null) return;
        String testSubs = i.getStringExtra("gfTestSubs"); // só para os testes: abre o player direto com legendas conhecidas (separadas por vírgula)
        if (testSubs != null) {
            String testRefs = i.getStringExtra("gfTestRefs"); // só para os testes: referências de tempo conhecidas (links, separados por vírgula)
            Intent pi = new Intent(this, io.github.gabrielxyz404.gabiflix.PlayerActivity.class).putExtra("url", url).putExtra("subs", testSubs.split(","));
            if (testRefs != null) pi.putExtra("gfTestRefs", testRefs.split(","));
            if (i.getExtras() != null) for (String k : i.getExtras().keySet()) if (k.startsWith("gf") && !k.startsWith("gfTest")) pi.putExtra(k, String.valueOf(i.getExtras().get(k))); // só para os testes da sincronização pelo áudio
            // só nos testes do próximo episódio: o player aberto como a TV o abre (tipo, código do vídeo e título)
            if (i.getStringExtra("gfTestId") != null) pi.putExtra("type", i.getStringExtra("gfTestType")).putExtra("id", i.getStringExtra("gfTestId")).putExtra("title", i.getStringExtra("gfTestTitle"));
            startActivity(pi);
            return;
        }
        try {
            org.json.JSONObject meta = new org.json.JSONObject().put("id", "tt1254207").put("type", "movie").put("name", "Big Buck Bunny");
            Stremio.Source src = new Stremio.Source();
            src.url = url;
            play(meta, "tt1254207", src);
        } catch (Exception ignored) {}
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        testPlay(intent);
    }

    // ---------- Continuar a ver ----------

    /**
     * Busca o histórico (só com conta) e mostra a fila; sem nada em andamento a fila some. Se o PEDIDO falhar (o Fire TV acorda e o Wi-Fi ainda está a ligar,
     * o servidor falha um instante) a fila que está no ecrã fica como está (antes uma falha era tratada como "lista vazia" e a fila desaparecia sem aviso) e o
     * pedido repete-se sozinho, ao fim de 2, 5 e 15 s e quando a rede volta.
     */
    private void loadContinue() {
        if (!Stremio.loggedIn(this)) { contRetry.ok(); showContinue(null); return; }
        Context c = getApplicationContext();
        Net.async(() -> Stremio.continueWatching(c), (l, e) -> {
            if (!alive()) return;
            if (l == null) { contRetry.fail(); return; }
            contRetry.ok();
            showContinue(l);
            // as listas de episódios (nome do episódio no cartão, passar ao seguinte): se chegaram coisas novas, a fila refaz-se uma vez
            Stremio.warmEpisodes(c, l, () -> { if (alive()) loadContinue(); });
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
                    .append(st != null ? st.optLong("timeOffset") / 30000 : 0).append('|').append(Stremio.card(it)).append(',');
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
                    Net.async(() -> { Stremio.rewind(c, item.optString("_id")); return true; }, (ok, e) -> {});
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

    /** setas: serviços ↓ Continuar a ver ↑ serviços (volta ao mesmo serviço); nas pontas das filas o foco não salta */
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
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
        // ao voltar de um título o Continuar a ver pode ter mudado. Se acabou de se ver um vídeo, o progresso está a ser entregue à conta: a fila refaz-se
        // UMA vez, quando ele estiver gravado (onProgressSaved); pedir já a biblioteca era pedir tudo duas vezes (e a primeira trazia o estado de antes da gravação)
        if (!progressPending()) loadContinue();
    }

    @Override
    protected void onDestroy() {
        contRetry.cancel();
        for (Retry r : heroRetry.values()) r.cancel();
        super.onDestroy();
    }

    @Override
    protected void onPause() {
        super.onPause();
        list.removeCallbacks(rotate);
    }

    @Override
    protected void onProgressSaved() { loadContinue(); }

    private void focusCard(int pos, int tries) {
        list.post(() -> {
            RecyclerView.ViewHolder h = list.findViewHolderForAdapterPosition(pos);
            if (h != null) {
                h.itemView.requestFocus();
                if (!drawn) { drawn = true; reportFullyDrawn(); }   // o Início já se pode usar: o foco está num serviço
            }
            else if (tries < 10) list.postDelayed(() -> focusCard(pos, tries + 1), 30);
        });
    }

    private boolean drawn;

    private final class Cards extends RecyclerView.Adapter<Cards.CH> {
        final class CH extends RecyclerView.ViewHolder {
            final TextView name;
            final ImageView logo;
            CH(View v, TextView name, ImageView logo) { super(v); this.name = name; this.logo = logo; }
        }

        @NonNull @Override
        public CH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context c = parent.getContext();
            FrameLayout f = new FrameLayout(c);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(Ui.dp(c, 86), Ui.dp(c, 84));
            lp.setMargins(Ui.dp(c, 5), Ui.dp(c, 12), Ui.dp(c, 5), Ui.dp(c, 12)); // espaço para o cartão crescer sem ser cortado
            f.setLayoutParams(lp);
            f.setFocusable(true);
            f.setClickable(true);
            TextView name = Ui.text(c, "", 13, true, Ui.TEXT);
            outfit(name, 700);
            name.setGravity(Gravity.CENTER);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setPadding(Ui.dp(c, 4), 0, Ui.dp(c, 4), 0);
            f.addView(name, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
            // logótipo do serviço por cima do nome (o nome só aparece se não houver logótipo)
            ImageView logo = new ImageView(c);
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            logo.setVisibility(View.GONE);
            f.addView(logo, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            CH h = new CH(f, name, logo);
            // selecionado: cresce (só escala, sem refazer o desenho) e o destaque de cima muda para o serviço
            f.setOnFocusChangeListener((v, has) -> {
                float sc = has ? 1.2f : 1f;
                v.animate().scaleX(sc).scaleY(sc).setDuration(110).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
                int p = h.getBindingAdapterPosition();
                if (has && p >= 0) { lastFocused = p; showHero(p, false); }
            });
            // nas pontas da fila o foco fica no cartão (não salta para os ícones do topo)
            f.setOnKeyListener((v, code, ev) -> {
                if (ev.getAction() != KeyEvent.ACTION_DOWN) return false;
                int p = h.getBindingAdapterPosition();
                return (code == KeyEvent.KEYCODE_DPAD_LEFT && p == 0) || (code == KeyEvent.KEYCODE_DPAD_RIGHT && p == N - 1);
            });
            f.setOnClickListener(v -> {
                int p = h.getBindingAdapterPosition();
                if (p < 0) return;
                Intent i = new Intent(TvHomeActivity.this, TvCatalogActivity.class);
                i.putExtra("service", Services.ALL.get(p).id);
                startActivity(i);
            });
            return h;
        }

        @Override
        public void onBindViewHolder(@NonNull CH h, int position) {
            Services.Service s = Services.ALL.get(position);
            int[] look = look(s.id);
            Context c = h.itemView.getContext();
            // mosaico de vidro (22 % de canto, como na web) com aro de foco branco (a cor da marca fica por dentro, sem halo por fora)
            int brand = Ui.parseColor(s.color, look[0]);
            h.itemView.setBackground(Ui.glassTile(c, 19, brand));
            ((FrameLayout) h.itemView).setForeground(Ui.focusRingGlow(c, 19, brand));
            h.name.setText(s.name);
            h.name.setTextColor(look[0]);
            android.graphics.Bitmap lb = ServiceLogos.bitmap(c, s.id);
            if (lb != null) {
                int[] pad = ServiceLogos.padDp(ServiceLogos.aspect(lb));
                h.logo.setPadding(Ui.dp(c, pad[0]), Ui.dp(c, pad[1]), Ui.dp(c, pad[0]), Ui.dp(c, pad[1]));
                h.logo.setImageBitmap(lb);
                h.logo.setVisibility(View.VISIBLE); h.name.setVisibility(View.GONE);
            } else {
                h.logo.setVisibility(View.GONE); h.name.setVisibility(View.VISIBLE);
            }
            h.itemView.setContentDescription(s.name);
            float sc = h.itemView.hasFocus() ? 1.2f : 1f;
            h.itemView.setScaleX(sc);
            h.itemView.setScaleY(sc);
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
        if (!Stremio.loggedIn(this)) { startActivity(new Intent(this, TvLoginActivity.class)); return; }
        final boolean rateOn = io.github.gabrielxyz404.gabiflix.PlayerActivity.readMatchRate(this);
        sheet(Stremio.email(this), "", new String[]{"Ajustar a TV ao filme: " + (rateOn ? "ligado" : "desligado"), "Sair da conta", "Fechar"},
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
                new Runnable[]{null, () -> { Stremio.logout(this); loadContinue(); }}, 0);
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
