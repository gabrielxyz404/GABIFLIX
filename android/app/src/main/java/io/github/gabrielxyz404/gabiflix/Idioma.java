package io.github.gabrielxyz404.gabiflix;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;

import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Língua da interface nas apps nativas (TV e telemóvel): português (PT-PT), English, Español, Français, Deutsch.
 * Por omissão a do sistema se for uma das 5, senão português. A escolha (Definições > Idioma) fica guardada neste aparelho.
 * Os textos vêm de res/values-<língua>/strings.xml (gerados de i18n/*.txt); {@code t("texto em português")} devolve-o na língua ativa e,
 * se não houver tradução, o próprio português. Serve de qualquer thread e não precisa de Context (usa o da aplicação).
 */
public final class Idioma {
    private Idioma() {}

    private static final String PREFS = "frameplay_idioma", KEY = "lang";
    private static volatile Context app;
    private static volatile String code;
    private static volatile Resources res;
    private static final ConcurrentHashMap<String, String> cache = new ConcurrentHashMap<>();

    /** chamado uma vez em App.onCreate (e por segurança por quem precisar antes) */
    public static void init(Context c) {
        if (c == null) return;
        Context a = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        if (app != null && code != null) return;
        app = a;
        code = ler(a);
        carregar();
    }

    private static String ler(Context c) {
        String s = null;
        try { s = IdiomaCore.normalizar(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)); } catch (Exception ignored) {}
        return s != null ? s : IdiomaCore.doSistema(Locale.getDefault().getLanguage());
    }

    private static void carregar() {
        cache.clear();
        Context a = app;
        if (a == null) { res = null; return; }
        try {
            Configuration cfg = new Configuration(a.getResources().getConfiguration());
            cfg.setLocale(IdiomaCore.locale(code));
            res = a.createConfigurationContext(cfg).getResources();
        } catch (Exception e) { res = null; }
    }

    /** a língua ativa ("pt", "en", "es", "fr", "de") */
    public static String codigo() {
        String c = code;
        return c != null ? c : IdiomaCore.PT;
    }

    /** o utilizador já escolheu uma língua? (senão segue a do sistema) */
    public static boolean escolhida(Context c) {
        try { return IdiomaCore.normalizar(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)) != null; } catch (Exception e) { return false; }
    }

    /** muda a língua e guarda-a; true se mudou. As ecrãs abertas têm de ser refeitas por quem chama. */
    public static boolean definir(Context c, String novo) {
        String n = IdiomaCore.normalizar(novo);
        if (n == null) return false;
        init(c);
        boolean mudou = !n.equals(code);
        try { c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, n).apply(); } catch (Exception ignored) {}
        code = n;
        carregar();
        return mudou;
    }

    public static Locale locale() { return IdiomaCore.locale(codigo()); }

    /** o nome da língua escrito nela própria */
    public static String nome(String codigo) { return IdiomaCore.nome(codigo); }

    /** "língua de legendas preferida": etiquetas regionais por ordem (fase 2 liga isto ao motor de legendas) */
    public static String[] legendasPreferidas() { return IdiomaLegendas.preferidas(codigo()); }

    /** o texto na língua ativa (a chave é o português; sem tradução devolve o português) */
    public static String t(String pt) {
        if (pt == null) return null;
        Resources r = res;
        if (r == null || IdiomaCore.PT.equals(code)) return pt;
        String v = cache.get(pt);
        if (v != null) return v;
        v = pt;
        try {
            int id = r.getIdentifier(IdiomaCore.slug(pt), "string", app.getPackageName());
            if (id != 0) v = r.getString(id);
        } catch (Exception ignored) {}
        cache.put(pt, v);
        return v;
    }

    /** como {@link #t(String)}, trocando {0}, {1}... pelos argumentos */
    public static String t(String pt, Object... args) { return IdiomaCore.formatar(t(pt), args); }

    /** singular ou plural conforme n ("{0} título" / "{0} títulos"), com {0} = n */
    public static String n(String singular, String plural, long n) {
        return t(IdiomaCore.singular(codigo(), n) ? singular : plural, n);
    }
}
