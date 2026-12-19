package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;

/** Caches da navegação da TV que o player pode soltar quando o sistema pede memória no meio do filme. */
public final class TvCaches {
    private TvCaches() {}

    /** respostas JSON do catálogo (Net) e bitmaps de pôsteres (Glide): voltam a ser baixados/decodificados se o usuário voltar à navegação. Só na thread principal. */
    public static void release(Context c) {
        try { Net.clearCache(); } catch (Throwable ignored) {}
        try { SimilarLoader.trim(); } catch (Throwable ignored) {}
        TvImages.lowMemory(c);
    }

    /**
     * O sistema pede memória (Application.onTrimMemory): em segundo plano ou com o sistema apertado solta o que a navegação pode voltar a fazer.
     * RUNNING_MODERATE/LOW: só metade das imagens; RUNNING_CRITICAL e níveis de fundo: tudo (imagens, respostas JSON, semelhantes, vidros desenhados).
     */
    public static void trim(Context c, int level) {
        try {
            TvImages.trim(c, level);
            if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
                Net.clearCache();
                SimilarLoader.trim();
                Ui.BakedDrawable.clearCache();
                TvPrefetch.cancelAll();
            }
        } catch (Throwable ignored) {}
    }

    /** onLowMemory: o aparelho está mesmo sem memória */
    public static void lowMemory(Context c) { trim(c, android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE); }
}
