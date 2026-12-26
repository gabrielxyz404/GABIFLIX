package io.github.gabrielxyz404.gabiflix.tv;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Regra da pesquisa em qualquer língua: o que se escreveu -> os termos que se procuram. «homem aranha», «spider man», «uomo ragno» e «homen aranha» (com gralha)
 * dão os mesmos termos, e por isso os mesmos resultados. É a mesma regra de ui/js/pesquisa-regra.js (casos partilhados em tools/pesquisa-test/casos.json).
 */
final class PesquisaRegra {
    private PesquisaRegra() {}

    static final class Grupo {
        final List<String> t; final List<String> ids;
        Grupo(List<String> t, List<String> ids) { this.t = t; this.ids = ids; }
    }

    static final class Grupos {
        final Map<String, Grupo> por = new HashMap<>();
        final List<String> ks = new ArrayList<>();
        final Map<String, Grupo> de = new HashMap<>();   // código do título -> a (primeira) saga dele
        void junta(List<String> t, List<String> alcunhas, List<String> ids) {
            if (t.isEmpty()) return;
            Grupo o = new Grupo(t, ids);
            for (String x : ids) if (!de.containsKey(x)) de.put(x, o);
            for (List<String> l : Arrays.asList(t, alcunhas)) for (String x : l) { String k = chave(x); if (!k.isEmpty() && !por.containsKey(k)) { por.put(k, o); ks.add(k); } }
        }
    }

    static final class Termos {
        /** local: os nomes a procurar no índice, inteiros; solto: o que se procura palavra a palavra; fora: os que se pedem aos serviços; ids: entram sempre */
        final List<String> local, fora, ids; final String solto, como;
        Termos(List<String> local, String solto, List<String> fora, List<String> ids, String como) { this.local = local; this.solto = solto; this.fora = fora; this.ids = ids; this.como = como; }
    }

    private static final Set<String> ART = new HashSet<>(Arrays.asList("a o as os um uma the an el la le les los las l der die das il lo gli i".split(" ")));

    static String semArtigo(String n) { int i = n.indexOf(' '); return i > 0 && ART.contains(n.substring(0, i)) ? n.substring(i + 1) : n; }
    static String chave(String n) { return semArtigo(n).replace(" ", ""); }

    /** distância com trocas de letras vizinhas; passa de max: devolve max + 1 */
    static int dist(String a, String b, int max) {
        int n = a.length(), m = b.length();
        if (Math.abs(n - m) > max) return max + 1;
        int[] p2 = new int[m + 1], p = new int[m + 1];
        for (int j = 0; j <= m; j++) p[j] = j;
        for (int i = 1; i <= n; i++) {
            int[] c = new int[m + 1];
            c[0] = i;
            int low = i;
            for (int j = 1; j <= m; j++) {
                int v = Math.min(Math.min(p[j] + 1, c[j - 1] + 1), p[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) v = Math.min(v, p2[j - 2] + 1);
                c[j] = v;
                if (v < low) low = v;
            }
            if (low > max) return max + 1;
            p2 = p; p = c;
        }
        return p[m];
    }

    private static int folga(int len) { return len >= 11 ? 2 : len >= 6 ? 1 : 0; }

    /** 0 = nome igual, 1 = começa assim, 2 = cada palavra começa uma palavra do nome, 3 = está dentro do nome, -1 = não serve */
    static int nota(LocalSearch.Entry e, String q, String[] tokens) {
        int s = LocalSearch.score(e, q, tokens);
        if (s == 0 || ("|" + e.names + "|").contains("|" + q + "|")) return 0;
        String x = e.extra;
        if (x.isEmpty()) return s;
        if (x.contains("|" + q + "|")) return 0;
        if (s == 1 || x.contains("|" + q)) return 1;
        if (s == 2) return 2;
        if (x.contains(tokens[0])) for (int a = 0, b; a < x.length(); a = b + 1) {
            b = x.indexOf('|', a);
            if (b < 0) b = x.length();
            if (b == a) continue;
            String seg = " " + x.substring(a, b);
            boolean ok = true;
            for (String t : tokens) if (!seg.contains(" " + t)) { ok = false; break; }
            if (ok) return 2;
        }
        return s;
    }

    /** «t» aparece em «s» como palavras inteiras seguidas */
    static boolean inteiro(String s, String t) {
        for (int i = s.indexOf(t); i >= 0; i = s.indexOf(t, i + 1)) {
            char a = i > 0 ? s.charAt(i - 1) : ' ', b = i + t.length() < s.length() ? s.charAt(i + t.length()) : ' ';
            if ((a == ' ' || a == '|') && (b == ' ' || b == '|')) return true;
        }
        return false;
    }

    /** para um nome reconhecido: 0 = nome igual, 1 = começa por ele, 2 = tem-no inteiro, -1 = não serve */
    private static int notaNome(LocalSearch.Entry e, String t, String st, boolean todas) {
        String n = e.norm, x = todas ? e.extra : "";
        if (("|" + e.names + "|").contains("|" + t + "|") || x.contains("|" + t + "|")) return 0;
        if (n.startsWith(" " + t + " ") || x.contains("|" + t + " ")) return 1;
        return inteiro(n, st) || inteiro(x, st) ? 2 : -1;
    }

    private static LocalSearch.Entry titulo(List<LocalSearch.Entry> idx, String k, int max) {
        LocalSearch.Entry best = null;
        int bd = max + 1;
        for (LocalSearch.Entry e : idx) {
            for (int j = 0; j < 2; j++) {
                String todos = j == 0 ? e.names : e.extra;
                for (int a = 0, b; a < todos.length(); a = b + 1) {
                    b = todos.indexOf('|', a);
                    if (b < 0) b = todos.length();
                    if (b == a || Math.abs(b - a - k.length()) > max + 12) continue;
                    String c = chave(todos.substring(a, b));
                    if (c.equals(k) && (j == 0 || k.length() >= 8 || semArtigo(todos.substring(a, b)).indexOf(' ') > 0)) return e;
                    if (max > 0 && c.length() >= 6) { int d = dist(k, c, bd - 1); if (d < bd) { bd = d; best = e; } }
                }
            }
        }
        return best;
    }

    private static List<String> uniq(List<String> l) { LinkedHashSet<String> s = new LinkedHashSet<>(l); s.remove(""); return new ArrayList<>(s); }

    private static Termos saga(Grupo o, String q, boolean fica) {
        List<String> local = new ArrayList<>(), fora = new ArrayList<>();
        for (int i = 0; i < o.t.size(); i++) { String x = semArtigo(o.t.get(i)); if (i == 0 || x.indexOf(' ') > 0 || x.length() >= 6) local.add(o.t.get(i)); }
        fora.add(o.t.get(0));
        if (fica) fora.add(q);
        return new Termos(uniq(local), fica ? q : "", uniq(fora), o.ids, "saga");
    }

    private static Termos umTitulo(LocalSearch.Entry e, String q, Grupos g, boolean fica) {
        Grupo o = g.por.get(chave(e.en));
        if (o != null) return saga(o, q, false);
        List<String> l = uniq(Arrays.asList(e.en, e.pt));
        String k = chave(q);
        boolean outro = fica;
        for (String x : l) if (chave(x).equals(k)) outro = false;
        List<String> fora = new ArrayList<>(), local = new ArrayList<>();
        boolean uma = semArtigo(q).indexOf(' ') < 0;   // uma palavra só: primeiro os títulos com ela, depois os do outro nome
        for (String x : l) { boolean meu = !outro && chave(x).equals(k); String y = meu ? q : x; fora.add(y); if (meu && uma) local.add(0, y); else local.add(y); }
        if (outro) fora.add(q);
        return new Termos(uniq(local), outro ? q : "", uniq(fora), Collections.singletonList(e.id), uma ? "palavra" : "titulo");
    }

    private static boolean alheio(LocalSearch.Entry x, Grupo o, String en) { return !o.ids.contains(x.id) && !inteiro(x.norm, en); }

    /** q: o que se escreveu, já normalizado. Ver pesquisa-regra.js */
    static Termos termos(String q, List<LocalSearch.Entry> idx, Grupos g) {
        Termos nada = new Termos(Collections.<String>emptyList(), q, Collections.singletonList(q), Collections.<String>emptyList(), "");
        String k = chave(q);
        if (k.length() < 2) return nada;
        Grupo o = g.por.get(k);
        LocalSearch.Entry e = titulo(idx, k, 0);
        boolean solta = o != null && semArtigo(q).indexOf(' ') < 0 && !k.equals(chave(o.t.get(0))) && !k.matches("\\d+");
        if (solta) {
            String sq = " " + semArtigo(q) + " ", en = semArtigo(o.t.get(0));
            Grupo dela = o;
            if (e != null && alheio(e, dela, en)) o = null;
            else { int n = 0; for (LocalSearch.Entry x : idx) if (x.norm.startsWith(sq) && alheio(x, dela, en) && ++n >= (sq.length() < 8 ? 1 : 4)) { o = null; break; } }
        }
        if (o != null) return saga(o, q, false);
        if (e != null) return umTitulo(e, q, g, true);
        java.util.regex.Matcher m = NUM.matcher(q);
        if (m.matches() && (o = g.por.get(chave(m.group(1)))) != null) { e = titulo(idx, chave(o.t.get(0) + " " + m.group(2)), 0); if (e != null) return umTitulo(e, q, g, false); }
        if (semArtigo(q).indexOf(' ') > 0) for (LocalSearch.Entry x : idx) {
            o = g.de.get(x.id);
            if (o != null) for (String n : (x.names + "|" + x.extra).split("\\|")) if (n.startsWith(q + " ") && n.substring(q.length() + 1).matches("\\d{1,2}")) return saga(o, q, false);
        }
        Set<Grupo> donos = new HashSet<>();
        if (k.length() >= 6) for (String x : g.ks) if (x.startsWith(k) && k.length() >= x.length() * 0.7) donos.add(g.por.get(x));
        if (donos.size() == 1) return saga(donos.iterator().next(), q, true);
        int f = folga(k.length());
        if (f == 0) return nada;
        String[] tk = q.split(" ");
        for (LocalSearch.Entry x : idx) { int s = nota(x, q, tk); if (s >= 0 && s <= 2) return nada; }
        int bd = f + 1;
        o = null;
        for (String x : g.ks) if (x.length() >= 6) { int d = dist(k, x, bd - 1); if (d < bd) { bd = d; o = g.por.get(x); } }
        if (o != null) return saga(o, q, false);
        e = titulo(idx, k, f);
        return e != null ? umTitulo(e, q, g, false) : nada;
    }

    private static final java.util.regex.Pattern NUM = java.util.regex.Pattern.compile("^(.+) (\\d{1,2})$");

    /** os títulos do índice para estes termos, os melhores primeiro (a ordem do índice desempata) */
    static List<LocalSearch.Entry> procurar(List<LocalSearch.Entry> idx, Termos t, int limite) {
        List<List<LocalSearch.Entry>> b = new ArrayList<>();
        for (int i = 0; i < 4; i++) b.add(new ArrayList<LocalSearch.Entry>());
        List<LocalSearch.Entry> out = new ArrayList<>();
        String q = t.solto.length() >= 2 ? t.solto : "";
        if (q.isEmpty() && t.local.isEmpty()) return out;
        String[] tk = q.split(" "), st = new String[t.local.size()];
        for (int i = 0; i < st.length; i++) st[i] = semArtigo(t.local.get(i));
        Set<String> ids = new HashSet<>(t.ids);
        boolean titulo = !"saga".equals(t.como), palavra = "palavra".equals(t.como);
        for (LocalSearch.Entry e : idx) {
            int best = ids.contains(e.id) ? 2 : 9;
            for (int i = 0; i < st.length && best > 0; i++) { int s = notaNome(e, t.local.get(i), st[i], i == 0 || titulo); if (s == 0 && i > 0 && palavra) s = 1; if (s >= 0 && s < best) best = s; }
            if (!q.isEmpty() && best > 0) { int s = nota(e, q, tk); if (s >= 0 && s < best) best = s; }
            if (best < 9 && b.get(best).size() < limite) b.get(best).add(e);
        }
        for (List<LocalSearch.Entry> l : b) for (LocalSearch.Entry e : l) if (out.size() < limite) out.add(e);
        return out;
    }
}
