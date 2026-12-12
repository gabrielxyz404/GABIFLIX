package io.github.gabrielxyz404.gabiflix;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.util.Locale;

/**
 * Língua da interface: a parte pura (sem Android), provada na JVM. As 5 línguas e a escolha por omissão (a do sistema se for uma das 5, senão
 * português), o nome do recurso de cada texto, os argumentos {0} {1} e o singular/plural. O Android (recursos, definição guardada) está em {@link Idioma}.
 * A CHAVE de cada texto é o texto em português (catálogo i18n/*.txt): se faltar a tradução, aparece o português.
 */
public final class IdiomaCore {
    private IdiomaCore() {}

    public static final String PT = "pt", EN = "en", ES = "es", FR = "fr", DE = "de";
    public static final String[] CODIGOS = {PT, EN, ES, FR, DE};

    /** o código se for uma das 5 línguas ("pt", "pt-PT", "de_DE", "EN"...), senão null */
    public static String normalizar(String c) {
        if (c == null) return null;
        String l = c.trim().toLowerCase(Locale.ROOT);
        int i = 0;
        while (i < l.length() && Character.isLetter(l.charAt(i))) i++;
        l = l.substring(0, i);
        for (String x : CODIGOS) if (x.equals(l)) return x;
        return null;
    }

    /** a língua por omissão: a do sistema se for uma das 5, senão português */
    public static String doSistema(String sistema) {
        String c = normalizar(sistema);
        return c == null ? PT : c;
    }

    /** o nome de cada língua escrito na própria língua (nunca se traduz) */
    public static String nome(String codigo) {
        switch (normalizar(codigo) == null ? PT : normalizar(codigo)) {
            case EN: return "English";
            case ES: return "Español";
            case FR: return "Français";
            case DE: return "Deutsch";
            default: return "Português";
        }
    }

    /** o Locale de cada língua (datas, ordenação alfabética): português de Portugal */
    public static Locale locale(String codigo) {
        switch (normalizar(codigo) == null ? PT : normalizar(codigo)) {
            case EN: return Locale.ENGLISH;
            case ES: return new Locale("es", "ES");
            case FR: return Locale.FRANCE;
            case DE: return Locale.GERMANY;
            default: return new Locale("pt", "PT");
        }
    }

    /** nome do recurso Android do texto: s_<texto sem acentos, até 36>_<5 letras do sha1>; igual ao de tools/idiomas/gerar.py */
    public static String slug(String pt) {
        String n = Normalizer.normalize(pt, Normalizer.Form.NFKD);
        StringBuilder a = new StringBuilder();
        for (int i = 0; i < n.length(); i++) { char ch = n.charAt(i); if (ch < 128) a.append(Character.toLowerCase(ch)); }
        String s = trimUnder(a.toString().replaceAll("[^a-z0-9]+", "_"));
        if (s.length() > 36) s = s.substring(0, 36);
        s = trimUnder(s);
        if (s.isEmpty()) s = "x";
        return "s_" + s + "_" + sha1(pt).substring(0, 5);
    }

    private static String trimUnder(String s) {
        int i = 0, j = s.length();
        while (i < j && s.charAt(i) == '_') i++;
        while (j > i && s.charAt(j - 1) == '_') j--;
        return s.substring(i, j);
    }

    private static String sha1(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (byte x : d) b.append(String.format("%02x", x & 0xff));
            return b.toString();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    /** troca {0}, {1}... pelos argumentos */
    public static String formatar(String texto, Object... args) {
        if (args == null || args.length == 0 || texto == null) return texto;
        String r = texto;
        for (int i = 0; i < args.length; i++) r = r.replace("{" + i + "}", String.valueOf(args[i]));
        return r;
    }

    /** singular? (em francês o 0 também: "0 titre"; nas outras, só o 1) */
    public static boolean singular(String codigo, long n) {
        return n == 1 || (FR.equals(normalizar(codigo)) && n == 0);
    }
}
