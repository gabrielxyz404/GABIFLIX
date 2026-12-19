package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.util.DisplayMetrics;

import org.json.JSONObject;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Pré-carrega o ecrã seguinte: quando o foco pára ~400 ms num cartão, pede em fundo a ficha do título (Conta.meta fica na memória de {@link Net}) e aquece
 * a imagem de fundo da ficha (cache de memória/disco do Glide, com as mesmas opções da ficha), para a ficha abrir logo ao carregar OK.
 * Sai sem fazer nada se o foco sair antes, se já houver 2 pedidos em voo ou se o título já foi aquecido há pouco.
 */
final class TvPrefetch {
    private TvPrefetch() {}

    private static final long DWELL_MS = 400;
    private static final int MAX_IN_FLIGHT = 2;
    private static final AtomicInteger IN_FLIGHT = new AtomicInteger();
    private static final android.util.LruCache<String, Boolean> DONE = new android.util.LruCache<>(40);
    private static Runnable pending;
    private static volatile int gen;   // cada mudança de foco ou cancelamento aumenta: um pedido antigo que acabe depois já não aquece a imagem

    /** o foco entrou (has) ou saiu de um cartão; só na thread principal */
    static void focus(final Context c, final JSONObject item, boolean has) {
        cancelAll();
        if (!has || item == null) return;
        final String id = PosterAdapter.keyOf(item), type = item.optString("type", "");
        if (id.isEmpty() || !("movie".equals(type) || "series".equals(type))) return;
        final Context app = c.getApplicationContext();
        final int my = gen;
        pending = () -> {
            pending = null;
            if (my != gen) return;
            start(app, item, id, type, my);
        };
        Net.MAIN.postDelayed(pending, DWELL_MS);
    }

    /** o foco saiu (ou a memória aperta): nada pendente */
    static void cancelAll() {
        gen++;
        if (pending != null) { Net.MAIN.removeCallbacks(pending); pending = null; }
    }

    private static void start(final Context app, final JSONObject item, final String id, final String type, final int my) {
        if (DONE.get(type + id) != null) { warmBackdrop(app, TvImages.backdropUrl(item)); return; }   // a ficha já está em memória; a imagem só se for preciso
        if (IN_FLIGHT.get() >= MAX_IN_FLIGHT) return;
        IN_FLIGHT.incrementAndGet();
        warmBackdrop(app, TvImages.backdropUrl(item));   // já, em paralelo com a ficha: a imagem do item (a que a ficha mostra primeiro)
        Net.async(() -> Conta.meta(type, id), (m, e) -> {
            IN_FLIGHT.decrementAndGet();
            if (m == null || e != null) return;
            DONE.put(type + id, Boolean.TRUE);
            if (my == gen) {   // ainda é o título onde o foco está: aquece também o fundo da ficha completa (se for diferente)
                String full = TvImages.backdropUrl(m), first = TvImages.backdropUrl(item);
                if (!full.isEmpty() && !full.equals(first)) warmBackdrop(app, full);
            }
        });
    }

    private static void warmBackdrop(Context app, String url) {
        if (url == null || url.isEmpty()) return;
        try {
            DisplayMetrics dm = app.getResources().getDisplayMetrics();
            Ui.preloadBackdrop(app, url, dm.widthPixels, dm.heightPixels);
        } catch (Throwable ignored) {}
    }
}
