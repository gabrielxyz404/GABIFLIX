package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.content.SharedPreferences;

import io.github.gabrielxyz404.gabiflix.AppUpdate;
import io.github.gabrielxyz404.gabiflix.BuildConfig;

/** A versão nova da TV: procura em segundo plano (sem rede ou com erro, silêncio) e lembra o «Mais tarde». Quem decide quando aparece é o Início. */
final class AvisoTv {
    private AvisoTv() {}

    private static final String PREFS = "gf_update", ADIADA = "tv_adiada", ATE = "tv_adiada_ate";

    /** a última publicação lida (null: ainda nenhuma) */
    static volatile AppUpdate.Release found;
    private static long last;
    /** de quanto em quanto tempo se procura (os testes encurtam-no para não esperar meia hora) */
    static long cada = AvisoRegra.DE_QUANTO_EM_QUANTO;
    private static boolean running;
    private static Runnable aoLer;   // o último Início que pediu (se o ecrã for recriado a meio da procura, avisa-se o novo)

    /** ao abrir, ao voltar à app e com ela aberta, no máximo de 30 em 30 minutos; {@code done} corre na thread principal quando há publicação lida */
    static void check(Context c, Runnable done) {
        aoLer = done;
        // nos APK de teste (versão 1) a publicação verdadeira seria sempre «nova»: só se procura com uma de mentira montada
        if (BuildConfig.GF_BENCH && !AppUpdate.testing()) return;
        long now = System.currentTimeMillis();
        if (running || !AvisoRegra.procurar(last, now, cada)) return;
        running = true;
        last = now;
        Net.async(() -> AppUpdate.fetch(AppUpdate.TAG_TV), (r, e) -> {
            running = false;
            android.util.Log.i("GFUpdate", "TV aviso: " + (r == null ? "sem resposta" : "build " + r.latest));
            if (r == null || r.url == null) { last = 0; return; }   // falhou: tenta na próxima vez que o Início abrir
            found = r;
            aoLer.run();
        });
    }

    /** a publicação a avisar, ou null */
    static AppUpdate.Release pending(Context c) {
        AppUpdate.Release r = found;
        if (r == null || r.url == null) return null;
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return AvisoRegra.mostrar(r.latest, AppUpdate.versionCode(c), p.getLong(ADIADA, 0), p.getLong(ATE, 0), System.currentTimeMillis()) ? r : null;
    }

    static void later(Context c) {
        AppUpdate.Release r = found;
        if (r == null) return;
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(ADIADA, r.latest).putLong(ATE, AvisoRegra.adiar(System.currentTimeMillis())).apply();
    }
}
