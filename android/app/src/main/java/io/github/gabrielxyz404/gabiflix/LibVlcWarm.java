package io.github.gabrielxyz404.gabiflix;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;

import org.videolan.libvlc.LibVLC;

import java.util.ArrayList;

/**
 * Aquece o libVLC antes de o filme abrir. Criar o LibVLC (carregar as bibliotecas nativas e montar o índice de módulos) custa um bom pedaço do tempo
 * entre tocar em "Assistir" e aparecer a imagem; fazendo-o em segundo plano, logo que o app está parado a olhar para o catálogo, o player já o encontra pronto.
 *
 * Regras de segurança: uma só instância guardada de cada vez; quem a leva (take) fica com ela e a liberta como sempre; se ninguém a levar em 4 minutos ela
 * é libertada (não fica memória parada); aparelhos de pouca memória não aquecem; qualquer falha deixa tudo como antes (o player cria o seu).
 */
public final class LibVlcWarm {
    private LibVlcWarm() {}

    private static final long KEEP_MS = 4 * 60 * 1000L;
    private static LibVLC warm;
    private static ArrayList<String> warmOpts;
    private static boolean building;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable DROP = LibVlcWarm::drop;

    /** as opções de sempre do player; netCacheMs = quanto o libVLC enche antes de começar a tocar */
    public static ArrayList<String> options(int netCacheMs) {
        ArrayList<String> o = new ArrayList<>();
        o.add("--http-reconnect");
        o.add("--network-caching=" + netCacheMs);
        o.add("--audio-time-stretch");
        o.add("--sub-text-scale=90");
        return o;
    }

    /** começa a criar o LibVLC em segundo plano (não faz nada se já há um, se já está a ser criado ou se o aparelho tem pouca memória) */
    public static void prepare(Context c, ArrayList<String> opts) {
        final Context app = c.getApplicationContext();
        synchronized (LibVlcWarm.class) {
            if (warm != null || building) return;
            try { ActivityManager am = (ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE); if (am != null && am.isLowRamDevice()) return; } catch (Throwable ignored) {}
            building = true;
        }
        final ArrayList<String> o = new ArrayList<>(opts);
        Thread t = new Thread(() -> {
            try { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND); } catch (Throwable ignored) {}
            LibVLC lv = null;
            long t0 = android.os.SystemClock.elapsedRealtime();
            try { lv = new LibVLC(app, o); } catch (Throwable e) { android.util.Log.w("GFPERF", "aquecimento do libVLC falhou: " + e); }
            synchronized (LibVlcWarm.class) {
                building = false;
                if (lv != null) { warm = lv; warmOpts = o; MAIN.removeCallbacks(DROP); MAIN.postDelayed(DROP, KEEP_MS); }
                LibVlcWarm.class.notifyAll();
            }
            android.util.Log.i("GFPERF", "libvlc aquecido em " + (android.os.SystemClock.elapsedRealtime() - t0) + " ms");
        }, "gf-vlc-warm");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Entrega o LibVLC aquecido se as opções forem as mesmas (quem o leva passa a ser dono dele). Se ainda está a ser criado, espera por ele (no máximo 2 s):
     * criar outro ao lado só gastaria o dobro. Sem nenhum, devolve null e o chamador cria o seu.
     */
    public static LibVLC take(ArrayList<String> opts) {
        synchronized (LibVlcWarm.class) {
            long limit = android.os.SystemClock.elapsedRealtime() + 2000;
            while (building) {
                long left = limit - android.os.SystemClock.elapsedRealtime();
                if (left <= 0) break;
                try { LibVlcWarm.class.wait(left); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
            }
            if (warm == null || warmOpts == null || !warmOpts.equals(opts)) return null;
            LibVLC lv = warm;
            warm = null; warmOpts = null;
            MAIN.removeCallbacks(DROP);
            return lv;
        }
    }

    /** liberta o aquecido que ninguém levou (e é chamado pelo relógio de 4 minutos) */
    public static void drop() {
        LibVLC lv;
        synchronized (LibVlcWarm.class) { lv = warm; warm = null; warmOpts = null; MAIN.removeCallbacks(DROP); }
        if (lv != null) { try { lv.release(); } catch (Throwable ignored) {} }
    }
}
