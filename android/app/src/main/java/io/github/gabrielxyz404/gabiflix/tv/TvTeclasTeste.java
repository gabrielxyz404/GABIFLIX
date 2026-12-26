package io.github.gabrielxyz404.gabiflix.tv;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;

/**
 * Só nos APK de emulador (GF_BENCH): carrega nas teclas ao ritmo de uma pessoa com pressa, coisa que o «adb input» não faz. O ficheiro files/gf-teclas da app tem uma linha por prova:
 * «nome TECLA*n@ms[h] …» (h = tecla segurada, com repetição). Escreve no logcat (GFTECLAS) por onde o foco passou e onde ficou.
 */
final class TvTeclasTeste {
    private TvTeclasTeste() {}

    private static volatile Activity a;
    private static boolean corre;
    private static volatile String agora = "";

    private static String nome(Activity x) { View f = x == null ? null : x.getCurrentFocus(); return f == null ? "" : String.valueOf(f.getContentDescription()); }

    private static String onde(Activity x) {
        View f = x == null ? null : x.getCurrentFocus();
        if (f == null) return "nada";
        String out = "fora";
        int coluna = -1;
        for (View v = f; v.getParent() instanceof View; v = (View) v.getParent()) {
            if (!(v.getParent() instanceof androidx.recyclerview.widget.RecyclerView)) continue;
            int p = ((androidx.recyclerview.widget.RecyclerView) v.getParent()).getChildAdapterPosition(v);
            if (coluna < 0) { coluna = p; out = "g" + p; } else out = "f" + p + "c" + coluna;
        }
        int[] l = new int[2];
        f.getLocationOnScreen(l);
        int w = x.getResources().getDisplayMetrics().widthPixels, h = x.getResources().getDisplayMetrics().heightPixels;
        boolean dentro = l[0] >= 0 && l[1] >= 0 && l[0] + f.getWidth() <= w && l[1] + f.getHeight() <= h;
        return out + (out.equals("fora") ? ":" + f.getContentDescription() : "") + (dentro ? "" : "!cortado(" + l[0] + "," + l[1] + ")");
    }

    static void corre(final Activity x) {
        a = x;
        x.getWindow().getDecorView().getViewTreeObserver().addOnGlobalFocusChangeListener((o, n) -> { if (!agora.isEmpty()) Log.i("GFTECLAS", "foco|" + agora + "|" + onde(x) + "|" + nome(x)); });
        if (corre) return;
        final java.io.File f = new java.io.File(x.getFilesDir(), "gf-teclas");
        if (!f.canRead()) return;
        corre = true;
        x.getApplication().registerActivityLifecycleCallbacks(new android.app.Application.ActivityLifecycleCallbacks() {   // que ficha se abriu, e quantas
            @Override public void onActivityCreated(Activity y, android.os.Bundle b) {
                String m = y.getIntent() == null ? null : y.getIntent().getStringExtra("meta");
                try { if (m != null) Log.i("GFTECLAS", "ficha|" + agora + "|" + new org.json.JSONObject(m).optString("name")); } catch (Exception ignored) {}
            }
            @Override public void onActivityStarted(Activity y) {}
            @Override public void onActivityResumed(Activity y) {}
            @Override public void onActivityPaused(Activity y) {}
            @Override public void onActivityStopped(Activity y) {}
            @Override public void onActivitySaveInstanceState(Activity y, android.os.Bundle b) {}
            @Override public void onActivityDestroyed(Activity y) {}
        });
        new Thread(() -> {
            try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(f))) {
                SystemClock.sleep(9000);
                Instrumentation in = new Instrumentation();
                for (String l; (l = r.readLine()) != null; ) {
                    String[] t = l.trim().split("\\s+");
                    if (t.length < 2) continue;
                    agora = t[0];
                    for (int i = 1; i < t.length; i++) {
                        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\w+)\\*(\\d+)@(\\d+)(h?)").matcher(t[i]);
                        if (!m.matches()) continue;
                        int code = KeyEvent.keyCodeFromString("KEYCODE_" + m.group(1)), n = Integer.parseInt(m.group(2)), ms = Integer.parseInt(m.group(3));
                        boolean hold = !m.group(4).isEmpty();
                        long d = SystemClock.uptimeMillis();
                        for (int k = 0; k < n; k++) {
                            long now = SystemClock.uptimeMillis();
                            in.sendKeySync(new KeyEvent(hold ? d : now, now, KeyEvent.ACTION_DOWN, code, hold ? k : 0));
                            if (!hold || k == n - 1) in.sendKeySync(new KeyEvent(hold ? d : now, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0));
                            long falta = ms - (SystemClock.uptimeMillis() - now);
                            if (falta > 0) SystemClock.sleep(falta);
                        }
                    }
                    SystemClock.sleep(1800);
                    final String prova = agora;
                    final Activity x2 = a;
                    x2.runOnUiThread(() -> Log.i("GFTECLAS", "fim|" + prova + "|" + onde(x2) + "|" + nome(x2)));
                    SystemClock.sleep(200);
                    agora = "";
                }
                Log.i("GFTECLAS", "acabou");
            } catch (Throwable e) { Log.i("GFTECLAS", "erro|" + e); Log.i("GFTECLAS", "acabou"); }
        }, "gf-teclas").start();
    }
}
