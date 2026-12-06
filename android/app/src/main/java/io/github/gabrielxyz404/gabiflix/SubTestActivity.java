package io.github.gabrielxyz404.gabiflix;

import android.Manifest;
import android.app.Activity;
import android.app.UiModeManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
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

    private final Handler ui = new Handler(Looper.getMainLooper());
    private LinearLayout root;
    private ScrollView scroll;
    private boolean tv;
    private String authKey;
    // escolhas do ecrã inicial
    private int mode = SubTestEngine.MODE_COMPLETE, net = SubTestEngine.NET_WIFI, limitIdx = 5, sampleIdx = 1;
    private boolean limitTouched;
    private String mockBase;
    private int titles = 300;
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
        if (authKey == null || authKey.isEmpty()) authKey = getSharedPreferences("gf-tv", MODE_PRIVATE).getString("authKey", null);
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
        if (hooks && mockBase != null && "1".equals(getIntent().getStringExtra("gfAutoStart")) && !SubTestService.running) startRun();
    }

    private int customSample = -1;

    /** build de teste: depurável ou compilado pelos workflows com GABIFLIX_BENCH=1 (BuildConfig.GF_BENCH); o APK público é false nos dois */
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
        b.append("\nModo: ").append(SubTestReport.modeName(s.cfg)).append(" · limite: ").append(SubTestReport.limitName(s.cfg.limitBytes));
        b.append("\nFase leve: ").append(SubTestReport.bytes(s.bytesLight)).append(" · áudio: ").append(SubTestReport.bytes(s.bytesAudio));
        if (!s.pausedReason.isEmpty()) b.append("\nEm pausa: ").append(s.pausedReason).append(" (retoma sozinho)");
        b.append("\n\nPode bloquear o ecrã ou sair da app: o teste continua em segundo plano.");
        return b.toString();
    }

    private void build(int k) {
        root.removeAllViews();
        status = null;
        root.addView(text("Teste de legendas", 26, true));
        if (k == 0) buildSetup(); else if (k == 1) buildRunning(); else buildResults();
        scroll.scrollTo(0, 0);
    }

    private SubTestEngine.Config config() {
        SubTestEngine.Config c = new SubTestEngine.Config();
        c.mode = mode; c.net = net; c.limitBytes = LIMITS[limitIdx]; c.titles = titles;
        c.sampleN = customSample > 0 ? customSample : SAMPLES[sampleIdx];
        c.mockBase = mockBase;
        c.compareOld = mode == SubTestEngine.MODE_COMPLETE;
        return c;
    }

    private String estimate(SubTestEngine.Config c) {
        double gb;
        if (c.mode == SubTestEngine.MODE_COMPLETE) gb = c.titles * (0.0003 + 0.7);       // 3 janelas de 90 s da fonte do player + o motor antigo
        else gb = c.titles * 0.0003 + c.sampleN * 0.18;                                    // fase leve + 2 janelas da fonte 1080p mais leve
        String g = gb >= 10 ? String.valueOf(Math.round(gb)) : String.format(java.util.Locale.ROOT, "%.1f", gb).replace('.', ',');
        return "Estimativa de dados: cerca de " + g + " GB" + (c.limitBytes >= 0 && gb * SubTestEngine.GB > c.limitBytes ? " (o limite pára o teste antes)" : "") + ".";
    }

    private void buildSetup() {
        final SubTestEngine.State saved = SubTestService.load(this);
        root.addView(text("Mede, sem ver vídeo, quão bem as legendas são acertadas pelo áudio em " + titles + " títulos ao acaso (filmes e séries de vários serviços). "
                + "Corre em segundo plano.", 15, false));
        if (saved != null && !saved.finished) {
            root.addView(text("Há um teste a meio (" + SubTestReport.statusLine(saved).replace("Teste de legendas: ", "") + ").", 15, false));
            root.addView(button("Retomar o teste", v -> { SubTestService.current = saved; SubTestService.resume(this); delayRefresh(); }));
        }
        final SubTestEngine.Config c = config();
        final Button bm = button("", null), bn = button("", null), bl = button("", null), bs = button("", null);
        final TextView est = text(estimate(c), 14, false);
        final Runnable upd = () -> {
            SubTestEngine.Config cc = config();
            bm.setText(mode == SubTestEngine.MODE_COMPLETE ? "Modo: Completo (áudio em todos os títulos)" : "Modo: Poupança (áudio só numa amostra)");
            bn.setText(net == SubTestEngine.NET_WIFI ? "Rede: só Wi-Fi" : "Rede: Wi-Fi ou dados móveis");
            bl.setText("Limite de dados: " + SubTestReport.limitName(LIMITS[limitIdx]).replace("sem limite", "Sem limite"));
            bs.setText("Amostra de áudio: " + cc.sampleN + " títulos");
            bs.setVisibility(mode == SubTestEngine.MODE_SAVER ? View.VISIBLE : View.GONE);
            est.setText(estimate(cc));
        };
        bm.setOnClickListener(v -> {
            mode = mode == SubTestEngine.MODE_COMPLETE ? SubTestEngine.MODE_SAVER : SubTestEngine.MODE_COMPLETE;
            if (!limitTouched) limitIdx = mode == SubTestEngine.MODE_COMPLETE ? 5 : 1;   // Completo: sem limite; Poupança: 5 GB
            upd.run();
        });
        bn.setOnClickListener(v -> { net = net == SubTestEngine.NET_WIFI ? SubTestEngine.NET_MOBILE : SubTestEngine.NET_WIFI; upd.run(); });
        bl.setOnClickListener(v -> { limitIdx = (limitIdx + 1) % LIMITS.length; limitTouched = true; upd.run(); });
        bs.setOnClickListener(v -> { customSample = -1; sampleIdx = (sampleIdx + 1) % SAMPLES.length; upd.run(); });
        root.addView(bm); root.addView(bn); root.addView(bl); root.addView(bs); root.addView(est);
        root.addView(text("Pausa sozinho com bateria abaixo de 20 % (sem carregar)" + (tv ? ", quando começar a ver algo" : "") + " e quando a rede não é a escolhida.", 13, false));
        upd.run();
        root.addView(button("Começar", v -> startRun()));
        root.addView(button("Fechar", v -> finish()));
        bm.requestFocus();
    }

    private void startRun() {
        SubTestService.start(this, config(), authKey);
        delayRefresh();
    }

    private void delayRefresh() { shownKey = -1; ui.postDelayed(this::refresh, 400); }

    private void buildRunning() {
        status = text("", 16, false);
        root.addView(status);
        root.addView(button("Cancelar o teste", v -> { SubTestService.cancel(this); delayRefresh(); }));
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
        final Button dl = button("Descarregar resultados", v -> download());
        dlButton = dl;
        root.addView(dl);
        savedBox = new LinearLayout(this);
        savedBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(savedBox);
        if (!tv) root.addView(button("Partilhar resultados", v -> share()));
        else root.addView(text("(Também ficam guardados na app: ficheiro resultados.json.)", 12, false));
        root.addView(button("Novo teste", v -> { SubTestService.current = null; shownKey = -1; refresh(); }));
        root.addView(button("Fechar", v -> finish()));
        dl.requestFocus();   // TV: o comando começa no botão novo
    }

    private LinearLayout savedBox;
    private Button dlButton;
    private static final int REQ_STORAGE = 2;

    /** texto dos ficheiros sem endereços, chaves nem a authKey desta sessão */
    private String jsonText(SubTestEngine.State s) { return SubTestReport.scrub(SubTestReport.json(s), authKey); }
    private String txtText(SubTestEngine.State s) { return SubTestReport.scrub(SubTestReport.txt(s), authKey); }

    private void download() {
        final SubTestEngine.State s = SubTestService.current;
        if (s == null || savedBox == null) return;
        if (SubTestDownload.needsLegacyPermission(this)) {   // só Android 9 ou anterior
            try { requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE); } catch (Throwable ignored) {}
            return;
        }
        savedBox.removeAllViews();
        try {
            final SubTestDownload.Saved sv = SubTestDownload.save(this, System.currentTimeMillis(), jsonText(s), txtText(s));
            savedBox.addView(text("Guardado em Transferências: " + sv.txtName + "\nGuardado em Transferências: " + sv.jsonName, 14, false));
            if (!tv) savedBox.addView(button("Abrir", v -> openTxt(sv)));
        } catch (Throwable t) {
            savedBox.addView(text("Não foi possível guardar em Transferências.", 14, false));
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
        if (code == REQ_STORAGE && res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) download();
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
