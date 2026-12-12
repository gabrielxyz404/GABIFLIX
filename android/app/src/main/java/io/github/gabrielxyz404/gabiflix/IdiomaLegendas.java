package io.github.gabrielxyz404.gabiflix;

import java.util.Locale;

/**
 * "Língua de legendas preferida" derivada da língua da interface (Definições > Idioma). FASE 1: só a tabela e a função; o motor de legendas
 * ainda não a usa (fase 2). Os códigos são os que os addons de legendas do Stremio devolvem em {@code lang}: ISO 639-2 de três letras
 * (OpenSubtitles: por, pob, spa, spn, spl, eng, fre, ger) e também as formas curtas e regionais (pt-br, es-419, fr-ca, de...).
 * Cada língua tem uma variante principal (a 1.ª) e uma secundária (a 2.ª): pt-PT antes de pt-BR, es-ES antes de es-419, fr-FR antes de fr-CA.
 * Mesma tabela em ui/js/i18n.js e mac/Sources/Idioma.swift; os três leem os mesmos casos em tools/idiomas/legendas-fixtures.json.
 */
public final class IdiomaLegendas {
    private IdiomaLegendas() {}

    /** etiquetas regionais preferidas, da melhor para a pior: pt→[pt-PT,pt-BR]; es→[es-ES,es-419]; en→[en]; fr→[fr-FR,fr-CA]; de→[de] */
    public static String[] preferidas(String ui) {
        String c = IdiomaCore.normalizar(ui);
        if (c == null) c = IdiomaCore.PT;
        switch (c) {
            case IdiomaCore.EN: return new String[]{"en"};
            case IdiomaCore.ES: return new String[]{"es-ES", "es-419"};
            case IdiomaCore.FR: return new String[]{"fr-FR", "fr-CA"};
            case IdiomaCore.DE: return new String[]{"de"};
            default: return new String[]{"pt-PT", "pt-BR"};
        }
    }

    /** os códigos de addon de cada etiqueta regional (minúsculas): o 1.º é o ISO 639-2 que o OpenSubtitles usa */
    public static String[] codigos(String etiqueta) {
        switch (etiqueta) {
            case "pt-PT": return new String[]{"por", "pt", "pt-pt", "ptpt"};
            case "pt-BR": return new String[]{"pob", "pt-br", "ptbr", "ptb"};
            case "es-ES": return new String[]{"spa", "es", "es-es", "spn"};
            case "es-419": return new String[]{"spl", "es-419", "es-la", "es-mx", "es-ar", "eslatam"};
            case "en": return new String[]{"eng", "en", "en-us", "en-gb", "en-au"};
            case "fr-FR": return new String[]{"fre", "fra", "fr", "fr-fr"};
            case "fr-CA": return new String[]{"fr-ca", "frc", "frca"};
            case "de": return new String[]{"ger", "deu", "de", "de-de", "de-at", "de-ch"};
            default: return new String[0];
        }
    }

    /**
     * 0 = a variante principal da língua, 1 = a secundária, -1 = o código do addon não é desta língua.
     * Ex.: rank("pt","por") = 0, rank("pt","pob") = 1, rank("de","ger") = 0, rank("de","eng") = -1.
     */
    public static int rank(String ui, String langDoAddon) {
        if (langDoAddon == null) return -1;
        String l = langDoAddon.trim().toLowerCase(Locale.ROOT).replace('_', '-');
        if (l.isEmpty()) return -1;
        String[] pref = preferidas(ui);
        for (int i = 0; i < pref.length; i++) for (String c : codigos(pref[i])) if (c.equals(l)) return i;
        return -1;
    }

    /** todos os códigos da língua (principal e secundária), pela ordem de preferência */
    public static String[] todosOsCodigos(String ui) {
        java.util.ArrayList<String> o = new java.util.ArrayList<>();
        for (String e : preferidas(ui)) for (String c : codigos(e)) o.add(c);
        return o.toArray(new String[0]);
    }
}
