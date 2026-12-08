package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Intent;
import android.util.Log;

/**
 * Medições da TV, só ligadas pelo extra gfPerf=true da intent de arranque (os testes do emulador): sem ele nada disto faz nada e não custa nada.
 * Escreve no logcat (etiquetas GFNAV, GFIMG) para o teste ler: onde o foco foi parar em cada tecla e que tamanho têm as imagens descodificadas
 * em comparação com o espaço que ocupam no ecrã. Com gfStrict=true liga também o StrictMode (trabalho na thread da tela) só com avisos no log.
 */
final class TvPerf {
    private TvPerf() {}

    static volatile boolean on;

    /** quantas vistas as listas devolveram à reserva (PosterAdapter.onViewRecycled): serve para medir o que cada troca de aba recicla */
    static volatile int recycled;
    private static boolean strict;

    static void init(Intent i) {
        if (!io.github.gabrielxyz404.gabiflix.BuildConfig.GF_BENCH || i == null || !i.getBooleanExtra("gfPerf", false)) return;
        on = true;
        if (i.getBooleanExtra("gfStrict", false) && !strict) {
            strict = true;
            try {
                android.os.StrictMode.setThreadPolicy(new android.os.StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build());
                android.os.StrictMode.setVmPolicy(new android.os.StrictMode.VmPolicy.Builder().detectLeakedClosableObjects().detectActivityLeaks().penaltyLog().build());
            } catch (Throwable ignored) {}
        }
    }

    /** o foco entrou num título: fileira (identificador do adaptador), posição, tamanho da fileira e nome */
    static void nav(Object row, int pos, int n, String name) {
        if (on) Log.i("GFNAV", "nav|" + Integer.toHexString(System.identityHashCode(row)) + "|" + pos + "|" + n + "|" + name);
    }

    /** uma imagem chegou: tamanho do bitmap descodificado e da vista onde vai */
    static void img(String kind, int bw, int bh, String config, int vw, int vh) {
        if (on) Log.i("GFIMG", "img|" + kind + "|" + bw + "x" + bh + "|" + config + "|" + vw + "x" + vh);
    }

    /** um catálogo do site foi interpretado (para contar interpretações repetidas do mesmo ficheiro) */
    static void parse(String file) {
        if (on) Log.i("GFPARSE", "parse|" + file);
    }

    /**
     * um pedido de rede de verdade (para contar repetidos). Só o servidor e o caminho dos catálogos e das fichas; o resto (addons, que levam chaves
     * pessoais no endereço, e a conta) nunca vai para o log.
     */
    static void net(String kind, String url) {
        if (!on || url == null) return;
        try {
            java.net.URL u = new java.net.URL(url);
            String h = u.getHost();
            if (!(h.endsWith(".github.io") || h.contains("cinemeta"))) return;
            Log.i("GFNET", kind + "|" + h + u.getPath());
        } catch (Exception ignored) {}
    }
}
