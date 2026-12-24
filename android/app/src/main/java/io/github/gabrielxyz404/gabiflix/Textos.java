package io.github.gabrielxyz404.gabiflix;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Os textos do leitor e das janelas nativas na língua da app. O código continua todo em português: traduz-se só no momento de mostrar ({@code Textos.t(s)}), por isso
 * nada do que o leitor decide pelos nomes (faixas, estados) muda. A tabela é tools/textos/leitor.txt (a mesma no telemóvel, na TV, no Mac e no Windows).
 * Um texto com bocados que mudam casa com o modelo da tabela ("Próximo episódio em {} s") e os bocados também se traduzem. Sem tradução fica o próprio texto.
 */
public final class Textos {
    private Textos() {}

    private static Context app;
    private static volatile String lingua;             // a que a app do site pediu; null = a do aparelho
    private static Map<String, String> exatos = new HashMap<>();
    private static List<String[][]> modelos = new ArrayList<>();   // {pedaços em português, pedaços traduzidos}
    private static String carregada = "pt";
    private static final Map<String, String> cache = new HashMap<>();

    /** a língua que o site pediu ("" ou null = a do aparelho). Os APK de teste ficam em português se ninguém pedir outra (os emuladores estão em inglês) */
    static void lingua(Context c, String l) {
        if (c != null) app = c.getApplicationContext();
        lingua = l == null || l.isEmpty() ? null : l;
    }

    static String lingua() { String l = lingua; return l != null ? l : BuildConfig.GF_BENCH ? "pt" : io.github.gabrielxyz404.gabiflix.tv.Tr.lang(); }

    public static String t(String s) {
        if (s == null || s.isEmpty()) return s;
        String l = lingua();
        if (l.equals("pt")) return s;
        synchronized (cache) {
            if (!l.equals(carregada)) carregar(l);
            String r = cache.get(s);
            if (r == null) {
                r = traduzir(s, 0);
                if (r == null) { r = s; if (BuildConfig.GF_BENCH && s.matches("(?s).*\\p{L}{3}.*")) android.util.Log.i("GABIFLIX", "TEXTO SEM TRADUÇÃO: " + s); }
                if (l.equals("en")) r = r.replaceAll("(\\d),(\\d)", "$1.$2");
                if (cache.size() > 500) cache.clear();
                cache.put(s, r);
            }
            return r;
        }
    }

    private static void carregar(String l) {
        carregada = l;
        cache.clear();
        if (app == null) return;
        try (java.io.InputStream in = app.getAssets().open("leitor-textos.json"); java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream()) {
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
            tabela(new org.json.JSONObject(b.toString("UTF-8")), l);
        } catch (Exception e) { exatos = new HashMap<>(); modelos = new ArrayList<>(); }
    }

    /** à parte, para se provar na JVM */
    static void tabela(org.json.JSONObject o, String l) throws org.json.JSONException {
        carregada = l;
        int k = -1;
        for (int i = 0; i < o.getJSONArray("linguas").length(); i++) if (l.equals(o.getJSONArray("linguas").getString(i))) k = i;
        exatos = new HashMap<>(); modelos = new ArrayList<>();
        if (k < 0) return;
        org.json.JSONObject ts = o.getJSONObject("textos");
        for (java.util.Iterator<String> it = ts.keys(); it.hasNext(); ) {
            String pt = it.next(), tr = ts.getJSONArray(pt).getString(k);
            if (pt.contains("{}")) modelos.add(new String[][]{pt.split("\\{\\}", -1), tr.split("\\{\\}", -1)}); else exatos.put(pt, tr);
        }
        // o modelo com mais texto fixo primeiro: é o mais certo
        Collections.sort(modelos, (a, b) -> fixo(b[0]) - fixo(a[0]));
    }

    private static int fixo(String[] p) { int n = 0; for (String x : p) n += x.length(); return n; }

    /** null = a tabela não o tem */
    static String traduzir(String s, int fundo) {
        String c = s.trim();
        if (c.isEmpty()) return null;
        int i = s.indexOf(c);
        String r = exatos.get(c);
        if (r == null) r = exatos.get(s);   // ", velocidade corrigida"
        for (int m = 0; r == null && fundo < 4 && m < modelos.size(); m++) r = casar(c, modelos.get(m), fundo);
        // várias linhas, ou colunas separadas por espaços (a lista de atalhos): bocado a bocado
        if (r == null && fundo < 4) r = c.indexOf('\n') >= 0 ? aosBocados(c, "\n", fundo) : aosBocados(c, "  ", fundo);
        // o tempo que se junta ao fim ("A ouvir o filme… 12 s") e a frase a meio de outra, com a primeira letra pequena
        if (r == null && fundo < 4 && c.matches("(?s).+ \\d+ s")) {
            int f = c.lastIndexOf(' ', c.length() - 3);
            String x = traduzir(c.substring(0, f), fundo + 1);
            if (x != null) r = x + c.substring(f);
        }
        if (r == null && fundo < 4 && Character.isLowerCase(c.charAt(0))) {
            r = traduzir(Character.toUpperCase(c.charAt(0)) + c.substring(1), fundo + 1);
            if (r != null && !"de".equals(carregada)) r = Character.toLowerCase(r.charAt(0)) + r.substring(1);
        }
        return r == null ? null : s.substring(0, i) + r + s.substring(i + c.length());
    }

    private static String aosBocados(String s, String sep, int fundo) {
        if (!s.contains(sep)) return null;
        StringBuilder b = new StringBuilder();
        boolean algum = false;
        int de = 0;
        while (true) {
            int a = s.indexOf(sep, de);
            String p = a < 0 ? s.substring(de) : s.substring(de, a), t = traduzir(p, fundo + 1);
            algum |= t != null;
            b.append(t == null ? p : t);
            if (a < 0) break;
            b.append(sep);
            de = a + sep.length();
        }
        return algum ? b.toString() : null;
    }

    private static String casar(String s, String[][] m, int fundo) {
        String[] p = m[0], t = m[1];
        int fim = p.length - 1;
        if (!s.startsWith(p[0]) || !s.endsWith(p[fim]) || s.length() < fixo(p)) return null;
        int at = p[0].length(), ate = s.length() - p[fim].length();
        StringBuilder b = new StringBuilder(t[0]);
        for (int i = 1; i <= fim; i++) {
            int n = i == fim ? ate : s.indexOf(p[i], at);
            if (n < at || n > ate) return null;
            String x = s.substring(at, n), y = traduzir(x, fundo + 1);
            b.append(y == null ? x : y).append(t[i]);
            at = n + p[i].length();
        }
        return b.toString();
    }
}
