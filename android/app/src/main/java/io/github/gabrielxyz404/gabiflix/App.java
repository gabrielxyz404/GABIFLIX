package io.github.gabrielxyz404.gabiflix;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

/** Liga o relatório de erros em cada processo (principal e ":audiocap") e deixa migalhas do ciclo de vida de todas as telas. */
public final class App extends Application {
    private static final java.util.concurrent.atomic.AtomicInteger trimLow = new java.util.concurrent.atomic.AtomicInteger(),
            trimCritical = new java.util.concurrent.atomic.AtomicInteger(), trimOther = new java.util.concurrent.atomic.AtomicInteger();

    /** quantos pedidos de memória o sistema fez nesta sessão (vai no relatório MEMORIA da TV) */
    static String trimSummary() { return "RUNNING_LOW=" + trimLow.get() + " RUNNING_CRITICAL=" + trimCritical.get() + " outros=" + trimOther.get(); }

    /**
     * o sistema pede memória de volta (a morte do processo por falta de memória não deixa rasto no Android 9): fica nas migalhas.
     * Com o filme tocando e o sistema apertado (RUNNING_LOW ou RUNNING_CRITICAL), o player solta o que pode (amostras de barras, caches da navegação, coleta de lixo).
     */
    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        CrashReporter.crumbMem("onTrimMemory nível " + level);
        if (level == TRIM_MEMORY_RUNNING_CRITICAL) trimCritical.incrementAndGet();
        else if (level == TRIM_MEMORY_RUNNING_LOW) trimLow.incrementAndGet();
        else trimOther.incrementAndGet();
        if (level == TRIM_MEMORY_RUNNING_LOW || level == TRIM_MEMORY_RUNNING_CRITICAL) PlayerActivity.onMemoryPressure(level);
        io.github.gabrielxyz404.gabiflix.tv.TvCaches.trim(this, level);   // imagens (Glide), respostas em memória e vidros desenhados da TV
    }

    @Override public void onLowMemory() {
        super.onLowMemory();
        CrashReporter.crumbMem("onLowMemory");
        io.github.gabrielxyz404.gabiflix.tv.TvCaches.lowMemory(this);
    }

    @Override public void onCreate() {
        super.onCreate();
        io.github.gabrielxyz404.gabiflix.tv.Tr.init(this);   // textos da TV na língua do aparelho
        Textos.lingua(this, getSharedPreferences("gf-site", MODE_PRIVATE).getString("lingua", null));   // a última que o site pediu
        OldTls.install();   // Android anterior ao 7.1.1: confiar também nas raízes ISRG do Let's Encrypt (ver OldTls)
        CrashReporter.install(this);
        Thread limpa = new Thread(() -> {   // o APK da última atualização (27 a 50 MB) ficava na cache para sempre
            try { UpdateFile.sweep(new java.io.File(getCacheDir(), "update"), getPackageManager().getPackageInfo(getPackageName(), 0).lastUpdateTime); } catch (Throwable ignored) {}
        }, "gf-limpa-apk");
        limpa.setPriority(Thread.MIN_PRIORITY);
        limpa.start();
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            private String n(Activity a) { return a.getClass().getSimpleName(); }
            @Override public void onActivityCreated(Activity a, Bundle b) { if (a instanceof PlayerActivity) io.github.gabrielxyz404.gabiflix.tv.EmUso.playerCreated(a); CrashReporter.crumb(n(a) + " criada" + (b != null ? " (restaurada)" : "") + " intent=" + (a.getIntent() == null ? "-" : a.getIntent().getFlags())); }
            @Override public void onActivityStarted(Activity a) { if (a instanceof PlayerActivity) io.github.gabrielxyz404.gabiflix.tv.EmUso.playerStarted(a); CrashReporter.crumb(n(a) + " iniciada"); }
            @Override public void onActivityResumed(Activity a) { CrashReporter.crumb(n(a) + " retomada"); }
            @Override public void onActivityPaused(Activity a) { CrashReporter.crumb(n(a) + " pausada"); }
            @Override public void onActivityStopped(Activity a) { if (a instanceof PlayerActivity) io.github.gabrielxyz404.gabiflix.tv.EmUso.playerStopped(a); CrashReporter.crumb(n(a) + " parada"); }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) { if (a instanceof PlayerActivity) io.github.gabrielxyz404.gabiflix.tv.EmUso.playerDestroyed(a); CrashReporter.crumb(n(a) + " destruída (terminando=" + a.isFinishing() + ")"); }
        });
    }
}
