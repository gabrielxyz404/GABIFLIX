package io.github.gabrielxyz404.gabiflix;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Legendas em inglês no painel: reconhecer a faixa pelo nome que o libVLC lhe dá e escolher a melhor (sem Android: testado na JVM). */
final class SubLang {
    private SubLang() {}

    static final int NONE = Integer.MIN_VALUE;
    static final String ENGLISH = "Inglês";
    private static final Pattern EN = Pattern.compile("(?i)(?<![\\p{L}])(en|eng|english|ingl[eê]s)(?![\\p{L}])");
    private static final Pattern SDH = Pattern.compile("(?i)sdh|\\bcc\\b|closed caption|hearing|deaf");

    static boolean isEnglish(String name) { return name != null && EN.matcher(name).find(); }

    static boolean isForced(String name) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        return n.contains("forced") || n.contains("foreign") || n.contains("signs");
    }

    /** a inglesa do ficheiro a mostrar: completa antes de SDH; a "forçada" nunca (só tem as falas estrangeiras). NONE se não houver */
    static int pickEnglish(int[] ids, String[] names, Set<Integer> embedded) {
        int sdh = NONE;
        for (int i = 0; i < ids.length; i++) {
            if (ids[i] == -1 || !embedded.contains(ids[i]) || !isEnglish(names[i]) || isForced(names[i])) continue;
            if (!SDH.matcher(names[i]).find()) return ids[i];
            if (sdh == NONE) sdh = ids[i];
        }
        return sdh;
    }
}
