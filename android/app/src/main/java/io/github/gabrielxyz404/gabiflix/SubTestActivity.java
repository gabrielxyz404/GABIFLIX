package io.github.gabrielxyz404.gabiflix;

import android.Manifest;
import android.app.Activity;
import android.app.UiModeManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.ConnectivityManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Teste de legendas (modo escondido; telemóvel e TV): início (modo, rede, limite de dados, amostra), progresso, e resumo final com "Partilhar resultados".
 * Ecrã nativo simples e navegável com o comando da TV (botões que mudam de valor ao carregar). Em segundo plano corre o SubTestService.
 */
public class SubTestActivity extends Activity {
    /** abre o ecrã (da TV: nas Definições > Avançado; do telemóvel: pela ponte do site) */
    public static void open(Context c, String authKey) {
        Intent i = new Intent(c, SubTestActivity.class);
        if (authKey != null) i.putExtra("authKey", authKey);
        if (!(c instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
    }

    private static final long[] LIMITS = {2L << 30, 5L << 30, 10L << 30, 20L << 30, 50L << 30, -1};
    private static final int[] SAMPLES = {20, 40, 80, 120};
    private static final int ORANGE = 0xFFFFB74D, RED = 0xFFE50914;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private LinearLayout root;
    private ScrollView scroll;
    private boolean tv;
    private String authKey;
    // escolhas do ecrã inicial
    private int mode = SubTestEngine.MODE_COMPLETE, net = SubTestEngine.NET_WIFI, limitIdx = 5, sampleIdx = 1;
    private boolean limitTouched;
    /** MODO VERDADE: lê muito mais áudio por título (janelas espalhadas pelo filme) e calcula se a legenda ficou certa; escolhas: janelas por título e duração de cada uma */
    private boolean truth;
    /** corrigir: ligado por omissão */
    private boolean fixOn = true;
    private int tWinsIdx = 2, tSecIdx = 1;
    private String mockBase, mockSubBases;
    /** quantos títulos medir (50, 100 ou 300; por omissão 50): a amostra sai dos 300 do catálogo */
    private int titles = SubTestEngine.DEFAULT_TITLES;
    private int shownKey = -1;
    private TextView status;
    private final Runnable tick = new Runnable() {
        @Override public void run() { refresh(); ui.postDelayed(this, 1000); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        UiModeManager um = (UiModeManager) getSystemService(Context.UI_MODE_SERVICE);
        tv = um != null && um.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION;
        authKey = getIntent().getStringExtra("authKey");
        if (authKey == null || authKey.isEmpty()) authKey = getSharedPreferences("gf-tv", MODE_PRIVATE).getString("authKey2", null);
        if (authKey == null || authKey.isEmpty()) authKey = getSharedPreferences("subtest", MODE_PRIVATE).getString("auth", "");
        // só nos testes automáticos: servidor falso e arranque sem toques
        // os extras gf* só valem em builds de teste (FLAG_DEBUGGABLE ou GF_BENCH, só nos workflows); no APK público a atividade nem é exportada
        boolean hooks = hooksAllowed(this);
        mockBase = hooks ? getIntent().getStringExtra("gfMockBase") : null;
        if (mockBase != null && !isEmulatorHost(mockBase)) mockBase = null;   // só o servidor falso do emulador
        if (hooks && "1".equals(getIntent().getStringExtra("gfCancel"))) SubTestService.cancel(this);
        String v;
        if (hooks && (v = getIntent().getStringExtra("gfMode")) != null) mode = "saver".equals(v) ? SubTestEngine.MODE_SAVER : SubTestEngine.MODE_COMPLETE;
        if (hooks && (v = getIntent().getStringExtra("gfNet")) != null) net = "mobile".equals(v) ? SubTestEngine.NET_MOBILE : SubTestEngine.NET_WIFI;
        if (hooks && (v = getIntent().getStringExtra("gfLimitGb")) != null) { limitIdx = idxOfLimit(v); limitTouched = true; }
        if (hooks && (v = getIntent().getStringExtra("gfTitles")) != null) { try { titles = Math.max(1, Math.min(300, Integer.parseInt(v))); } catch (Exception ignored) {} }
        if (hooks && "1".equals(getIntent().getStringExtra("gfMotorAntigo"))) runOld = true;
        if (hooks && "0".equals(getIntent().getStringExtra("gfCorrigir"))) fixOn = false;
        if (hooks && "1".equals(getIntent().getStringExtra("gfVerdade"))) { truth = true; mode = SubTestEngine.MODE_COMPLETE; if (getIntent().getStringExtra("gfTitles") == null) titles = SubTestEngine.DEFAULT_TRUTH_TITLES; }
        if (hooks && (v = getIntent().getStringExtra("gfVerdadeJanelas")) != null) { try { int n = Integer.parseInt(v); for (int i = 0; i < SubTestEngine.TRUTH_WINS_CHOICES.length; i++) if (SubTestEngine.TRUTH_WINS_CHOICES[i] == n) tWinsIdx = i; } catch (Exception ignored) {} }
        if (hooks && (v = getIntent().getStringExtra("gfVerdadeSeg")) != null) { try { int n = Integer.parseInt(v); for (int i = 0; i < SubTestEngine.TRUTH_SEC_CHOICES.length; i++) if (SubTestEngine.TRUTH_SEC_CHOICES[i] == n) tSecIdx = i; } catch (Exception ignored) {} }
        if (hooks && mockBase != null) mockSubBases = getIntent().getStringExtra("gfSubBases");   // só com o servidor falso: addons de legendas da conta falsos "nome=endereço,..."; na conta a sério vêm do addonCollectionGet
        if (hooks && (v = getIntent().getStringExtra("gfSample")) != null) { try { customSample = Integer.parseInt(v); } catch (Exception ignored) {} }
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF0A0A10);
        scroll.setFillViewport(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = dp(tv ? 48 : 20);
        root.setPadding(p, p, p, p);
        scroll.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
        if (Build.VERSION.SDK_INT >= 33) {
            try { requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1); } catch (Throwable ignored) {}
        }
        restoreFinished();
        if (hooks && mockBase != null && "1".equals(getIntent().getStringExtra("gfAutoStart")) && !SubTestService.running) startRun();
    }

    /**
     * O processo pode ter morrido depois do fim do teste (atualização da app, o Android a matar a app, abrir pela notificação "concluído"):
     * o estado em memória perde-se mas o terminado continua gravado no disco. Ao abrir o ecrã sem teste em memória, repõe-se esse estado
     * para mostrar os resultados (e o botão "Descarregar resultados"). Só lê: nunca apaga nem reescreve o ficheiro; só "Começar" o substitui.
     * "Novo teste" põe current a null e como isto só corre ao criar o ecrã, não volta a carregar o terminado nessa sessão.
     */
    private void restoreFinished() {
        if (SubTestService.running || SubTestService.current != null) return;
        SubTestEngine.State saved = SubTestService.load(this);
        if (saved != null && saved.finished && !saved.rows.isEmpty()) SubTestService.current = saved;
    }

    private int customSample = -1;

    /** build de teste: depurável ou compilado pelos workflows com FRAMEPLAY_BENCH=1 (BuildConfig.GF_BENCH); o APK público é false nos dois */
    static boolean hooksAllowed(Context c) {
        return BuildConfig.GF_BENCH || (c.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0;
    }

    /** o anfitrião TEM de ser exatamente 10.0.2.2 (nada de 10.0.2.2.exemplo.tld nem 10.0.2.2@outro) */
    static boolean isEmulatorHost(String m) {
        try {
            Uri u = Uri.parse(m);
            return "http".equals(u.getScheme()) && "10.0.2.2".equals(u.getHost()) && u.getUserInfo() == null;
        } catch (Throwable t) { return false; }
    }

    private static int idxOfLimit(String gb) {
        if (gb.equals("-1") || gb.equals("sem")) return 5;
        for (int i = 0; i < LIMITS.length - 1; i++) if (String.valueOf(LIMITS[i] >> 30).equals(gb)) return i;
        return 1;
    }

    @Override protected void onNewIntent(android.content.Intent in) {
        super.onNewIntent(in); setIntent(in);
        if (hooksAllowed(this) && "1".equals(in.getStringExtra("gfCancel"))) SubTestService.cancel(this);
    }

    @Override protected void onResume() { super.onResume(); shownKey = -1; ui.post(tick); }
    @Override protected void onPause() { super.onPause(); ui.removeCallbacks(tick); }

    private int dp(int v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    private TextView text(String s, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextColor(Color.WHITE); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, tv ? sp + 4 : sp);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(6), 0, dp(6));
        return t;
    }

    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label); b.setAllCaps(false); b.setTextSize(TypedValue.COMPLEX_UNIT_SP, tv ? 20 : 16);
        b.setFocusable(true); b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        b.setLayoutParams(lp);
        return b;
    }

    /** o que o ecrã mostra depende do estado: 0 início, 1 a correr, 2 resultados */
    private int key() {
        SubTestEngine.State s = SubTestService.current;
        if (SubTestService.running) return 1;
        if (s != null && s.finished) return 2;
        return 0;
    }

    private void refresh() {
        int k = key();
        if (k != shownKey) { shownKey = k; build(k); }
        if (k == 1 && status != null) {
            SubTestEngine.State s = SubTestService.current;
            if (s != null) status.setText(runningText(s));
        }
    }

    private String runningText(SubTestEngine.State s) {
        StringBuilder b = new StringBuilder(SubTestReport.statusLine(s));
        String now = SubTestReport.nowLine(s);
        b.append('\n').append(s.pausedReason.isEmpty() ? (now.isEmpty() ? "A preparar…" : now) : "A medir: em pausa");
        b.append('\n').append(SubTestReport.timeLine(s));
        b.append("\nModo: ").append(SubTestReport.modeName(s.cfg)).append(" · limite: ").append(SubTestReport.limitName(s.cfg.limitBytes))
                .append(" · ").append(s.cfg.titles).append(" títulos").append(s.cfg.net == SubTestEngine.NET_MOBILE ? " · Wi-Fi ou dados móveis" : " · só Wi-Fi");
        b.append("\nFase leve: ").append(SubTestReport.bytes(s.bytesLight)).append(" · áudio: ").append(SubTestReport.bytes(s.bytesAudio));
        if (s.cfg.truth && !s.rows.isEmpty()) {
            long all = s.bytesLight + s.bytesAudio, per = all / s.rows.size();
            b.append("\nModo verdade: média de ").append(SubTestReport.bytes(per)).append(" por título; ao ritmo atual, cerca de ").append(SubTestReport.bytes(per * s.cfg.titles)).append(" no total. Use Wi-Fi.");
        }
        if (!s.pausedReason.isEmpty()) b.append("\nEm pausa: ").append(s.pausedReason).append(" (retoma sozinho)");
        b.append("\n\nPode bloquear o ecrã ou sair da app: o teste continua em segundo plano.");
        return b.toString();
    }

    private void build(int k) {
        root.removeAllViews();
        status = null;
        savedBox = null; dlButton = null; mainBox = null; mainBtn = null;
        root.addView(text("Teste de legendas", 26, true));
        if (k == 0) buildSetup(); else if (k == 1) buildRunning(); else buildResults();
        scroll.scrollTo(0, 0);
    }

    private SubTestEngine.Config config() {
        SubTestEngine.Config c = new SubTestEngine.Config();
        c.mode = mode; c.net = net; c.limitBytes = LIMITS[limitIdx]; c.titles = titles; c.seed = SubTestEngine.newSeed();
        c.sampleN = customSample > 0 ? customSample : SAMPLES[sampleIdx];
        c.mockBase = mockBase;
        c.mockSubBases = mockSubBases;
        c.compareOld = mode == SubTestEngine.MODE_COMPLETE && runOld && !truth;
        c.fix = fixOn && !truth;
        if (truth) {
            c.truth = true; c.mode = SubTestEngine.MODE_COMPLETE; c.compareOld = false;
            c.truthWins = SubTestEngine.TRUTH_WINS_CHOICES[tWinsIdx]; c.truthWinSec = SubTestEngine.TRUTH_SEC_CHOICES[tSecIdx];
        }
        return c;
    }

    /** o passo "motor antigo" só corre se RUN_OLD_ENGINE ou o extra de teste gfMotorAntigo=1; a estimativa e o texto do ecrã seguem o mesmo valor */
    private boolean runOld = SubTestEngine.RUN_OLD_ENGINE;

    private int[] titleChoices() { return truth ? SubTestEngine.TRUTH_TITLE_CHOICES : SubTestEngine.TITLE_CHOICES; }

    private SubTestEstimate.Cost costOf(int n) {
        return truth ? SubTestEstimate.ofTruth(n, SubTestEngine.TRUTH_WINS_CHOICES[tWinsIdx], SubTestEngine.TRUTH_SEC_CHOICES[tSecIdx], net, LIMITS[limitIdx])
                : SubTestEstimate.of(mode, n, sampleN(), net, LIMITS[limitIdx], runOld);
    }

    private int sampleN() { return customSample > 0 ? customSample : SAMPLES[sampleIdx]; }

    /** as amostras de áudio da Poupança que fazem sentido para os títulos escolhidos (nunca mais do que os títulos) */
    private void clampSample() { while (sampleIdx > 0 && SAMPLES[sampleIdx] > titles) sampleIdx--; }

    private static final class Seg { Button b; int n; }

    /** fundo de um botão do seletor: cheio (vermelho) se escolhido, e contorno branco grosso quando tem o foco do comando da TV */
    private android.graphics.drawable.Drawable segBg(boolean selected) {
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_focused}, seg(selected, true));
        sl.addState(new int[]{android.R.attr.state_pressed}, seg(selected, true));
        sl.addState(new int[]{}, seg(selected, false));
        return sl;
    }

    private GradientDrawable seg(boolean selected, boolean focused) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(10));
        g.setColor(selected ? RED : 0xFF23232E);
        g.setStroke(dp(focused ? 4 : 1), focused ? Color.WHITE : selected ? RED : 0xFF55556A);
        return g;
    }

    private void buildSetup() {
        final SubTestEngine.State saved = SubTestService.load(this);
        final TextView intro = text("", 15, false);
        root.addView(intro);
        if (saved != null && !saved.finished) {
            root.addView(text("Há um teste a meio (" + SubTestReport.statusLine(saved).replace("Teste de legendas: ", "") + ", " + saved.cfg.titles + " títulos).", 15, false));
            root.addView(button("Retomar o teste", v -> { SubTestService.current = saved; SubTestService.resume(this); delayRefresh(); }));
            savedBox = new LinearLayout(this);
            savedBox.setOrientation(LinearLayout.VERTICAL);
            final Button pd = button("Descarregar resultados (até agora)", v -> download(saved));
            dlButton = pd;
            root.addView(pd);
            root.addView(savedBox);
        }
        addPrevious();
        clampSample();
        final Button bm = button("", null), bn = button("", null), bl = button("", null), bs = button("", null);
        final Button bv = button("", null), bw = button("", null), bq = button("", null), bf = button("", null);
        final TextView est = text("", 14, false), warn = text("", 14, false), saver = text("", 14, false);
        warn.setTextColor(ORANGE); saver.setTextColor(ORANGE);
        // o seletor 50 / 100 / 300: três botões lado a lado (toque, ou esquerda/direita + OK no comando da TV), ao lado do modo e da rede
        final TextView segLabel = text("Títulos a medir", 15, true);
        final LinearLayout segRow = new LinearLayout(this);
        segRow.setOrientation(LinearLayout.HORIZONTAL);
        final Seg[] segs = new Seg[Math.max(SubTestEngine.TITLE_CHOICES.length, SubTestEngine.TRUTH_TITLE_CHOICES.length)];
        final Runnable[] updRef = new Runnable[1];
        for (int i = 0; i < segs.length; i++) {
            final Seg sg = new Seg();
            sg.n = SubTestEngine.TITLE_CHOICES[Math.min(i, SubTestEngine.TITLE_CHOICES.length - 1)];
            sg.b = new Button(this);
            sg.b.setAllCaps(false); sg.b.setTextColor(Color.WHITE); sg.b.setTextSize(TypedValue.COMPLEX_UNIT_SP, tv ? 20 : 15);
            sg.b.setFocusable(true); sg.b.setMinHeight(dp(tv ? 84 : 72)); sg.b.setPadding(dp(4), dp(6), dp(4), dp(6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(i == 0 ? 0 : dp(6), dp(4), 0, dp(4));
            sg.b.setLayoutParams(lp);
            sg.b.setOnClickListener(v -> { titles = sg.n; clampSample(); updRef[0].run(); });
            segs[i] = sg;
            segRow.addView(sg.b);
        }
        // repetir: a mesma lista de títulos (e semente) do último teste guardado no aparelho; usa o modo, a rede e o limite escolhidos acima
        final SubTestRepeat.Source last = SubTestRepeat.last(saved, SubTestService.loadPrevious(this));
        final Button rep = button("", v -> startRepeat(last));
        final Button repFile = button("Repetir a partir de um ficheiro (JSON de um teste)", v -> pickFile());
        repMsg = text("", 14, false);
        repMsg.setTextColor(ORANGE);
        repMsg.setVisibility(View.GONE);
        final Runnable upd = () -> {
            SubTestEngine.Config cc = config();
            cc.sampleN = Math.min(sampleN(), titles);
            intro.setText(truth
                    ? "MODO VERDADE: além do teste normal, lê MUITO mais áudio de cada filme (janelas espalhadas do princípio ao fim) para saber se a legenda ficou mesmo certa, sem ver vídeo. Serve para medir o motor com verdade. Gasta muitos dados e demora: use Wi-Fi. Corre em segundo plano."
                    : "Mede, sem ver vídeo, quão bem as legendas são acertadas pelo áudio em " + titles + " títulos sorteados de todo o catálogo (filmes e séries de vários serviços, anos e géneros; cada teste novo sorteia outros). Corre em segundo plano.");
            bf.setText(fixOn ? "Corrigir legendas erradas: LIGADO (traduz a inglesa e guarda-a para o filme)" : "Corrigir legendas erradas: desligado");
            bf.setVisibility(!truth && mode == SubTestEngine.MODE_COMPLETE ? View.VISIBLE : View.GONE);
            bv.setText(truth ? "Modo verdade: LIGADO (toque para desligar)" : "Modo verdade: desligado (toque para ligar)");
            bw.setText("Janelas por título: " + SubTestEngine.TRUTH_WINS_CHOICES[tWinsIdx]);
            bq.setText("Duração de cada janela: " + SubTestEngine.TRUTH_SEC_CHOICES[tSecIdx] + " s");
            bw.setVisibility(truth ? View.VISIBLE : View.GONE);
            bq.setVisibility(truth ? View.VISIBLE : View.GONE);
            bm.setVisibility(truth ? View.GONE : View.VISIBLE);
            bm.setText(mode == SubTestEngine.MODE_COMPLETE ? "Modo: Completo (áudio em todos os títulos)" : "Modo: Poupança (áudio só numa amostra)");
            bn.setText(net == SubTestEngine.NET_WIFI ? "Rede: só Wi-Fi" : "Rede: Wi-Fi ou dados móveis (5G)");
            bl.setText("Limite de dados: " + SubTestReport.limitName(LIMITS[limitIdx]).replace("sem limite", "Sem limite"));
            bs.setText("Amostra de áudio: " + cc.sampleN + " títulos");
            bs.setVisibility(!truth && mode == SubTestEngine.MODE_SAVER ? View.VISIBLE : View.GONE);
            segLabel.setText(truth ? "Títulos a medir (cada um gasta cerca de " + SubTestEstimate.gbText(SubTestEstimate.ofTruth(1, SubTestEngine.TRUTH_WINS_CHOICES[tWinsIdx], SubTestEngine.TRUTH_SEC_CHOICES[tSecIdx], net, -1).gb) + ")" : "Títulos a medir");
            int[] ch = titleChoices();
            for (int i = 0; i < segs.length; i++) {
                Seg sg = segs[i];
                if (i >= ch.length) { sg.b.setVisibility(View.GONE); continue; }
                sg.b.setVisibility(View.VISIBLE);
                sg.n = ch[i];
                boolean on = sg.n == titles;
                SubTestEstimate.Cost c = costOf(sg.n);
                sg.b.setText((on ? "✓ " : "") + sg.n + " títulos\n≈ " + SubTestEstimate.gbText(c.gb));
                sg.b.setBackground(segBg(on));
                sg.b.setSelected(on);
                sg.b.setContentDescription(sg.n + " títulos, cerca de " + SubTestEstimate.gbText(c.gb) + (on ? ", escolhido" : ""));
            }
            SubTestEstimate.Cost cost = costOf(titles);
            est.setText(truth ? SubTestEstimate.truthLine(titles, SubTestEngine.TRUTH_WINS_CHOICES[tWinsIdx], SubTestEngine.TRUTH_SEC_CHOICES[tSecIdx], net, LIMITS[limitIdx]) : SubTestEstimate.line(cost, net, LIMITS[limitIdx]));
            if (last != null) {
                int ln = truth ? Math.min(last.titles.size(), titles) : last.titles.size();
                SubTestEstimate.Cost rc = truth ? costOf(ln) : SubTestEstimate.of(mode, ln, Math.min(sampleN(), ln), net, LIMITS[limitIdx], runOld);
                rep.setText("Repetir o último teste (mesmos títulos" + (truth && ln < last.titles.size() ? ", só os primeiros " + ln : "") + ")\n" + ln + " títulos de " + new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", new java.util.Locale("pt", "PT")).format(new java.util.Date(last.when)) + " · ≈ " + SubTestEstimate.gbText(rc.gb));
            }
            String w = truth ? SubTestEstimate.truthWarning(titles, SubTestEngine.TRUTH_WINS_CHOICES[tWinsIdx], SubTestEngine.TRUTH_SEC_CHOICES[tSecIdx], net) : SubTestEstimate.mobileWarning(cost, net);
            warn.setVisibility(w == null ? View.GONE : View.VISIBLE);
            if (w != null) warn.setText(w);
            boolean dataSaver = net == SubTestEngine.NET_MOBILE && dataSaverOn();
            saver.setVisibility(dataSaver ? View.VISIBLE : View.GONE);
            if (dataSaver) saver.setText("A Poupança de dados do Android está ligada: pode travar o teste em segundo plano. Em Definições > Apps > FramePlay > Dados móveis, ative \"Dados sem restrições\".");
        };
        updRef[0] = upd;
        bm.setOnClickListener(v -> {
            mode = mode == SubTestEngine.MODE_COMPLETE ? SubTestEngine.MODE_SAVER : SubTestEngine.MODE_COMPLETE;
            if (!limitTouched) limitIdx = mode == SubTestEngine.MODE_COMPLETE ? 5 : 1;   // Completo: sem limite; Poupança: 5 GB
            upd.run();
        });
        bn.setOnClickListener(v -> { net = net == SubTestEngine.NET_WIFI ? SubTestEngine.NET_MOBILE : SubTestEngine.NET_WIFI; upd.run(); });
        bv.setOnClickListener(v -> {
            truth = !truth;
            if (truth) { mode = SubTestEngine.MODE_COMPLETE; titles = SubTestEngine.DEFAULT_TRUTH_TITLES; net = SubTestEngine.NET_WIFI; if (!limitTouched) limitIdx = LIMITS.length - 1; }
            else titles = SubTestEngine.DEFAULT_TITLES;
            upd.run();
        });
        bf.setOnClickListener(v -> { fixOn = !fixOn; upd.run(); });
        bw.setOnClickListener(v -> { tWinsIdx = (tWinsIdx + 1) % SubTestEngine.TRUTH_WINS_CHOICES.length; upd.run(); });
        bq.setOnClickListener(v -> { tSecIdx = (tSecIdx + 1) % SubTestEngine.TRUTH_SEC_CHOICES.length; upd.run(); });
        bl.setOnClickListener(v -> { limitIdx = (limitIdx + 1) % LIMITS.length; limitTouched = true; upd.run(); });
        bs.setOnClickListener(v -> {
            customSample = -1;
            int k = sampleIdx;
            do { k = (k + 1) % SAMPLES.length; } while (SAMPLES[k] > titles && k != 0);   // só amostras que cabem nos títulos escolhidos
            sampleIdx = k; upd.run();
        });
        root.addView(bv); root.addView(bw); root.addView(bq);
        root.addView(bm); root.addView(bf); root.addView(bn);
        root.addView(segLabel); root.addView(segRow);
        root.addView(bl); root.addView(bs); root.addView(est); root.addView(warn); root.addView(saver);
        root.addView(text("Pausa sozinho com bateria abaixo de 20 % (sem carregar)" + (tv ? ", quando começar a ver algo" : "") + " e quando a rede não é a escolhida.", 13, false));
        upd.run();
        root.addView(button("Começar", v -> startRun()));
        if (last != null) root.addView(rep);
        else root.addView(text("Repetir o último teste: ainda não há nenhum teste guardado neste aparelho.", 13, false));
        if (!tv) root.addView(repFile);   // o seletor de ficheiros do sistema não é fiável com o comando da TV: lá basta repetir o último
        root.addView(repMsg);
        root.addView(button("Fechar", v -> finish()));
        bv.requestFocus();
    }

    /** a Poupança de dados do sistema está ligada para esta app (pode travar a rede em segundo plano) */
    private boolean dataSaverOn() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            return Build.VERSION.SDK_INT >= 24 && cm != null && cm.getRestrictBackgroundStatus() == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED;
        } catch (Throwable t) { return false; }
    }

    private TextView repMsg;
    private static final int REQ_PICK = 7;
    private static final int MAX_FILE_BYTES = 8 << 20;

    /** repete o último teste: mesma lista e mesma semente, com o modo/rede/limite escolhidos no ecrã */
    private void startRepeat(SubTestRepeat.Source src) {
        if (src == null || src.titles.isEmpty()) return;
        SubTestEngine.Config c = config();
        SubTestRepeat.apply(c, src);
        if (truth) c.titles = Math.max(1, Math.min(src.titles.size(), titles));   // modo verdade: a escolha de títulos limita a repetição (os primeiros N da lista)
        launch(c);
    }

    /**
     * Arranca o teste. No modo verdade com dados móveis permitidos pede confirmação explícita ("vai gastar ~N GB em dados móveis, continuar?"): o modo lê GB por título.
     * Só o extra de teste gfConfirmaOk=1 (emulador) a dispensa.
     */
    private void launch(final SubTestEngine.Config c) {
        if (c.truth && c.net == SubTestEngine.NET_MOBILE && !(hooksAllowed(this) && "1".equals(getIntent().getStringExtra("gfConfirmaOk")))) {
            android.app.AlertDialog d = new android.app.AlertDialog.Builder(this)
                    .setTitle("Dados móveis")
                    .setMessage(SubTestEstimate.mobileConfirm(c.titles, c.truthWins, c.truthWinSec))
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Continuar", (dlg, w) -> { SubTestService.start(this, c, authKey); delayRefresh(); })
                    .create();
            d.show();
            try { d.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).requestFocus(); } catch (Throwable ignored) {}   // no comando, o foco começa no "Cancelar"
            return;
        }
        SubTestService.start(this, c, authKey);
        delayRefresh();
    }

    private void pickFile() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain", "application/octet-stream"});
            startActivityForResult(i, REQ_PICK);
        } catch (Throwable t) { showRepMsg("Não consegui abrir o seletor de ficheiros neste aparelho."); }
    }

    private void showRepMsg(String m) { if (repMsg != null) { repMsg.setText(m); repMsg.setVisibility(View.VISIBLE); } }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PICK || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        showRepMsg("A ler o ficheiro…");
        new Thread(() -> {
            String txt = null;
            try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[16384]; int n;
                while (in != null && (n = in.read(buf)) > 0 && bo.size() <= MAX_FILE_BYTES) bo.write(buf, 0, n);
                if (bo.size() <= MAX_FILE_BYTES) txt = new String(bo.toByteArray(), StandardCharsets.UTF_8);
            } catch (Throwable ignored) {}
            final SubTestRepeat.Source src = txt == null ? null : SubTestRepeat.fromJson(txt);
            ui.post(() -> {
                if (isFinishing()) return;
                if (src == null) showRepMsg("Não consegui ler o ficheiro.");
                else if (!src.error.isEmpty()) showRepMsg(src.error);
                else if (SubTestService.running) showRepMsg("Já há um teste a correr.");
                else startRepeat(src);
            });
        }).start();
    }

    private void startRun() {
        launch(config());
    }

    private void delayRefresh() { shownKey = -1; ui.postDelayed(this::refresh, 400); }

    private void buildRunning() {
        status = text("", 16, false);
        root.addView(status);
        root.addView(button("Cancelar o teste", v -> { SubTestService.cancel(this); delayRefresh(); }));
        // os resultados até ao último título medido também se descarregam durante o teste
        savedBox = new LinearLayout(this);
        savedBox.setOrientation(LinearLayout.VERTICAL);
        dlButton = button("Descarregar resultados (até agora)", v -> download(SubTestService.partial()));
        root.addView(dlButton);
        root.addView(savedBox);
        root.addView(button("Fechar (continua em segundo plano)", v -> finish()));
        refresh();
    }

    private void buildResults() {
        final SubTestEngine.State s = SubTestService.current;
        String summary = SubTestReport.summary(s);
        TextView t = text(summary, 12, false);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextIsSelectable(false);
        root.addView(t);
        final Button dl = button("Descarregar resultados", v -> download(SubTestService.current));
        dlButton = dl;
        root.addView(dl);
        savedBox = new LinearLayout(this);
        savedBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(savedBox);
        if (!tv) root.addView(button("Partilhar resultados", v -> share()));
        else root.addView(text("(Também ficam guardados na app: ficheiro resultados.json.)", 12, false));
        addPrevious();
        root.addView(button("Novo teste", v -> { SubTestService.current = null; shownKey = -1; refresh(); }));
        root.addView(button("Fechar", v -> finish()));
        dl.requestFocus();   // TV: o comando começa no botão novo
    }

    /** se há um teste anterior guardado (substituído por um novo ou protegido de um cancelamento): botão para o descarregar, com a sua própria mensagem */
    private void addPrevious() {
        final SubTestEngine.State prev = SubTestService.loadPrevious(this);
        if (prev == null) return;
        long when = prev.finishedAt > 0 ? prev.finishedAt : prev.startedAt;
        String date = new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", new java.util.Locale("pt", "PT")).format(new java.util.Date(when));
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Button b = button("Descarregar o teste anterior (" + prev.rows.size() + " títulos, " + date + ")", null);
        if (mainBox == null) { mainBox = savedBox; mainBtn = dlButton; }
        b.setOnClickListener(v -> { savedBox = box; dlButton = b; downloadAt(prev, when > 0 ? when : System.currentTimeMillis()); });
        root.addView(b);
        root.addView(box);
    }

    private SubTestEngine.State pendingDownload;
    private long pendingAt;
    private LinearLayout mainBox;
    private Button mainBtn;
    private LinearLayout savedBox;
    private Button dlButton;
    private static final int REQ_STORAGE = 2;

    /** texto dos ficheiros sem endereços, chaves nem a authKey desta sessão */
    private String jsonText(SubTestEngine.State s) { return SubTestReport.scrub(SubTestReport.json(s), authKey); }
    private String txtText(SubTestEngine.State s) { return SubTestReport.scrub(SubTestReport.txt(s), authKey); }

    private void download(final SubTestEngine.State s) {   // os botões principais: mensagem na caixa principal (o botão do anterior tem a sua)
        if (mainBox != null) { savedBox = mainBox; dlButton = mainBtn; }
        downloadAt(s, System.currentTimeMillis());
    }

    private void downloadAt(final SubTestEngine.State s, final long at) {
        if (savedBox == null) return;
        if (s == null || s.rows.isEmpty()) {
            savedBox.removeAllViews();
            savedBox.addView(text("Ainda não há resultados para guardar: o primeiro título ainda não acabou.", 14, false));
            return;
        }
        pendingDownload = s; pendingAt = at;
        if (SubTestDownload.needsLegacyPermission(this)) {   // só Android 9 ou anterior
            try { requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE); } catch (Throwable ignored) {}
            return;
        }
        savedBox.removeAllViews();
        try {
            final SubTestDownload.Saved sv = SubTestDownload.save(this, at, jsonText(s), txtText(s));
            savedBox.addView(text("Guardado em Transferências: " + sv.txtName + "\nGuardado em Transferências: " + sv.jsonName, 14, false));
            if (!tv) savedBox.addView(button("Abrir", v -> openTxt(sv)));
        } catch (Throwable t) {
            savedBox.addView(text("Não foi possível guardar em Transferências (" + t.getClass().getSimpleName() + ").", 14, false));
        }
        showSaved();
    }

    /** o ecrã de resultados é comprido: leva o botão e a mensagem de "Guardado em Transferências" para a zona visível (na TV o botão está no fundo) */
    private void showSaved() {
        savedBox.post(() -> {
            int up = dlButton == null ? 0 : dlButton.getHeight() + dp(8);
            savedBox.requestRectangleOnScreen(new android.graphics.Rect(0, -up, savedBox.getWidth(), savedBox.getHeight()), false);
        });
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == REQ_STORAGE && res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) downloadAt(pendingDownload, pendingAt);
        else if (code == REQ_STORAGE && savedBox != null) { savedBox.removeAllViews(); savedBox.addView(text("Sem autorização para guardar em Transferências.", 14, false)); }
    }

    private void openTxt(SubTestDownload.Saved sv) {
        try {
            Intent v = new Intent(Intent.ACTION_VIEW);
            v.setDataAndType(sv.txtUri, "text/plain");
            v.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(v);
        } catch (Throwable t) {
            savedBox.addView(text("Não há nenhuma app para abrir o ficheiro.", 14, false));
        }
    }

    private void share() {
        try {
            File json = SubTestService.jsonFile(this), txt = SubTestService.txtFile(this);
            SubTestEngine.State cur = SubTestService.current;
            if (cur != null) {   // os mesmos textos limpos do botão Descarregar
                try (FileOutputStream o = new FileOutputStream(json)) { o.write(jsonText(cur).getBytes(StandardCharsets.UTF_8)); }
                try (FileOutputStream o = new FileOutputStream(txt)) { o.write(txtText(cur).getBytes(StandardCharsets.UTF_8)); }
            }
            java.util.ArrayList<Uri> uris = new java.util.ArrayList<>();
            if (json.exists()) uris.add(FileProvider.getUriForFile(this, getPackageName() + ".files", json));
            if (txt.exists()) uris.add(FileProvider.getUriForFile(this, getPackageName() + ".files", txt));
            Intent send = new Intent(Intent.ACTION_SEND_MULTIPLE);
            send.setType("*/*");
            send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            send.putExtra(Intent.EXTRA_SUBJECT, "Teste de legendas - resultados");
            if (cur != null) send.putExtra(Intent.EXTRA_TEXT, SubTestReport.scrub(SubTestReport.summary(cur), authKey));
            if (!uris.isEmpty()) {
                android.content.ClipData cd = android.content.ClipData.newRawUri("resultados", uris.get(0));
                for (int i = 1; i < uris.size(); i++) cd.addItem(new android.content.ClipData.Item(uris.get(i)));
                send.setClipData(cd);
            }
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, "Partilhar resultados"));
        } catch (Throwable t) {
            root.addView(text("Não foi possível partilhar.", 14, false));
        }
    }
}
