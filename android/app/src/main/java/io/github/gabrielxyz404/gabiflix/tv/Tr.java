package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;

import java.util.HashMap;
import java.util.Locale;

/**
 * Textos da interface da TV na língua do aparelho (português é o padrão, em res/values/strings.xml; values-en, -es, -fr e -de têm as outras).
 * {@code Tr.t("texto em português")} devolve o texto traduzido; sem tradução (ou antes de {@link #init}, por exemplo nos testes de JVM) devolve o próprio texto.
 * Cada texto é um recurso chamado "t" + hash hexadecimal do texto em português (String.hashCode, estável); tools/tv-textos/gerar.py gera os XML a partir das chamadas Tr.t/Tr.f e de tools/tv-textos/traducoes.json.
 * Só a interface: títulos, sinopses, legendas e addons não passam por aqui.
 */
public final class Tr {
    private static Context app;
    /** língua do perfil em uso (pt, en, es, fr, de) ou null: a do aparelho. Os textos passam a vir dos recursos nessa língua. */
    private static volatile String forced;
    private static Context localized;
    private static final HashMap<String, Integer> IDS = new HashMap<>();

    private Tr() {}

    /** chamado uma vez, em App.onCreate */
    public static void init(Context c) { app = c == null ? null : (c.getApplicationContext() != null ? c.getApplicationContext() : c); }

    /** língua da interface (a do aparelho entre as que a TV traz): pt, en, es, fr ou de; sem contexto (testes de JVM) ou língua sem tradução: pt */
    public static String lang() {
        Context c = app;
        if (c == null) return "pt";
        String f = forced; if (f != null) return f;
        try {
            android.content.res.Configuration cf = c.getResources().getConfiguration();
            if (android.os.Build.VERSION.SDK_INT >= 24) {
                android.os.LocaleList l = cf.getLocales();
                for (int i = 0; i < l.size(); i++) { String g = ok(l.get(i).getLanguage()); if (g != null) return g; }
            } else if (cf.locale != null) {
                String g = ok(cf.locale.getLanguage()); if (g != null) return g;
            }
        } catch (RuntimeException ignored) {}
        return "pt";
    }

    /** a língua da app do perfil: «auto»/null volta à do aparelho. Devolve true se a língua em uso mudou (quem já desenhou textos tem de se desenhar de novo). */
    public static boolean setLang(String code) {
        String before = lang();
        String f = ok(code);
        synchronized (IDS) {
            IDS.clear();
            forced = f;
            localized = null;
            if (f != null && app != null) {
                try {
                    android.content.res.Configuration cf = new android.content.res.Configuration(app.getResources().getConfiguration());
                    cf.setLocale(new Locale(f));
                    localized = app.createConfigurationContext(cf);
                } catch (RuntimeException e) { localized = null; forced = null; }
            }
        }
        return !before.equals(lang());
    }

    private static String ok(String g) { return "pt".equals(g) || "en".equals(g) || "es".equals(g) || "fr".equals(g) || "de".equals(g) ? g : null; }

    public static String t(String pt) {
        Context c = app;
        if (c == null || pt == null || pt.isEmpty()) return pt;
        Integer id;
        synchronized (IDS) {
            id = IDS.get(pt);
            if (id == null) {
                id = c.getResources().getIdentifier("t" + Integer.toHexString(pt.hashCode()), "string", c.getPackageName());
                IDS.put(pt, id);
            }
        }
        if (id == 0) return pt;
        Context r = localized;
        try { return (r != null ? r : c).getString(id); } catch (RuntimeException e) { return pt; }
    }

    /** texto com %s / %d: o formato é o texto em português (traduzido por {@link #t}) */
    public static String f(String pt, Object... args) {
        String s = t(pt);
        try { return String.format(Locale.getDefault(), s, args); } catch (RuntimeException e) { return String.format(Locale.getDefault(), pt, args); }
    }
}
