package io.github.gabrielxyz404.gabiflix;

import java.util.Locale;

/**
 * Lembrar áudio e legenda como a Netflix (lógica pura, sem Android; igual ao TrackMemory.swift do Mac).
 *  - Áudio: lembra-se a LÍNGUA da faixa escolhida (ou o nome normalizado, se não se lê a língua), nunca o número da faixa.
 *    Numa série vale para todos os episódios (chave pela série); a última língua escolhida à mão vale também como preferência
 *    global para títulos novos. Nunca se troca para uma língua que o arquivo não tem.
 *  - Legenda: lembra-se o TIPO de escolha (desligada / inglês / traduzida / português), nunca uma faixa por número.
 */
public final class TrackMemory {
    private TrackMemory() {}

    /** língua das legendas de um título: "pt" (omissão), "de" ou outra das que um perfil pode pedir */
    public static final String LANG_PT = "pt", LANG_DE = "de", LANG_EN = "en";
    public static final String[] LANGS = {"pt", "en", "de", "es", "fr", "it"};

    public static final String SUB_OFF = "off", SUB_EN = "en", SUB_TR = "tr", SUB_PT = "pt";

    /** "Track 2 - [Português]" e "Track 1 - [Português]" são a mesma faixa: tira o "Track N - ", os parênteses retos e o excesso de espaços */
    static String normName(String n) {
        if (n == null) return "";
        String t = n.toLowerCase(Locale.ROOT).trim();
        if (t.startsWith("track ")) { int i = t.indexOf('-'); if (i >= 0) t = t.substring(i + 1).trim(); }
        return t.replace("[", "").replace("]", "").replaceAll("\\s+", " ").trim();
    }

    /** o que se guarda para uma faixa de áudio: "l:ja" (língua) ou "n:nome normalizado"; null se a faixa não diz nada */
    public static String audioKey(String trackName) {
        if (trackName == null) return null;
        String lang = EpisodeFlow.langOfTrackName(trackName);
        if (!lang.isEmpty()) return "l:" + lang;
        String n = normName(trackName);
        return n.isEmpty() ? null : "n:" + n;
    }

    /** a posição (em names) da faixa que corresponde à chave; se a faixa atual (cur, -1 se nenhuma) já corresponde, é ela; -1 se o arquivo não tem */
    public static int pickAudio(String key, String[] names, int cur) {
        if (key == null || names == null) return -1;
        if (cur >= 0 && cur < names.length && key.equals(audioKey(names[cur]))) return cur;
        for (int i = 0; i < names.length; i++) if (key.equals(audioKey(names[i]))) return i;
        return -1;
    }

    /**
     * Que faixa de áudio pôr num arquivo novo. seriesKey = o que se lembra para esta série (ou filme); globalKey = a última escolha à mão em qualquer título.
     * Com memória da série manda ela (se a língua não existe neste arquivo, -1 = fica a escolha automática); sem ela vale a global.
     * Devolve -1 quando não há nada a mudar ou a língua não existe no arquivo.
     */
    public static int decideAudio(String seriesKey, String globalKey, String[] names, int cur) {
        if (seriesKey != null) return pickAudio(seriesKey, names, cur);
        return pickAudio(globalKey, names, cur);
    }

    /** o tipo de legenda que um nome do menu representa; null se não é para lembrar (outra língua, desconhecida) */
    public static String subKind(String label) {
        if (label == null) return null;
        String t = label.toLowerCase(Locale.ROOT).trim();
        if (t.isEmpty()) return null;
        if (t.equals("desativado") || t.equals("desativada") || t.equals("off")) return SUB_OFF;
        if (t.startsWith("inglês") || t.startsWith("ingles") || t.startsWith("english")) return SUB_EN;
        if (t.contains("tradu")) return SUB_TR;
        if (t.startsWith("português") || t.startsWith("portugues") || t.startsWith("pt")) return SUB_PT;
        return null;
    }

    /** a legenda que cumpre o tipo lembrado: a posição em labels do primeiro nome desse tipo; -1 se o arquivo (ainda) não a tem. SUB_PT (a escolha automática) devolve -1 de propósito */
    public static int pickSub(String kind, String[] labels) {
        if (kind == null || SUB_PT.equals(kind) || labels == null) return -1;
        for (int i = 0; i < labels.length; i++) if (kind.equals(subKind(labels[i]))) return i;
        return -1;
    }

    /** só as línguas de LANGS valem; o resto (ou nada, ou "") = null (nada lembrado / o perfil não pede língua) */
    public static String normSubLang(String v) {
        if (v == null) return null;
        String t = v.trim().toLowerCase(Locale.ROOT);
        for (String l : LANGS) if (l.equals(t)) return l;
        return null;
    }

    /**
     * Que língua de legendas usar num título. remembered = o que ESTE PERFIL escolheu à mão nesta série (ou filme; null = nada); profileLang = a língua das legendas do perfil
     * ("" ou null = não pede); audioKey = a chave (audioKey) da faixa de áudio em uso. Escolha do título > perfil > áudio alemão > português.
     */
    public static String decideSubLang(String remembered, String profileLang, String audioKey) {
        String r = normSubLang(remembered);
        if (r != null) return r;
        String p = normSubLang(profileLang);
        if (p != null) return p;
        return "l:de".equals(audioKey) ? LANG_DE : LANG_PT;
    }

    public static String decideSubLang(String remembered, String audioKey) { return decideSubLang(remembered, null, audioKey); }

    /** as línguas da linha «Língua»: a do perfil (sem ela, português), inglês como segunda opção e, se for ainda outra, a que o título está a usar */
    public static String[] langChoices(String profileLang, String current) {
        String p = normSubLang(profileLang);
        java.util.LinkedHashSet<String> l = new java.util.LinkedHashSet<>();
        l.add(p == null ? LANG_PT : p);
        l.add(LANG_EN);
        String c = normSubLang(current);
        if (c != null) l.add(c);
        return l.toArray(new String[0]);
    }

    /** o nome da língua nela própria (menus) */
    public static String langName(String lang) {
        switch (lang == null ? "" : lang) {
            case "en": return "English";
            case "de": return "Deutsch";
            case "es": return "Español";
            case "fr": return "Français";
            case "it": return "Italiano";
            default: return "Português";
        }
    }

    /** o nome da língua em português (avisos: «legendas em alemão») */
    public static String langInPt(String lang) {
        switch (lang == null ? "" : lang) {
            case "en": return "inglês";
            case "de": return "alemão";
            case "es": return "espanhol";
            case "fr": return "francês";
            case "it": return "italiano";
            default: return "português";
        }
    }

    /** a chave do que se lembra, por perfil. Sem id de perfil ficam as chaves de sempre (o que já estava lembrado não se perde) */
    public static String scoped(String profileId, String key) {
        return key == null || profileId == null || profileId.isEmpty() ? key : "p:" + profileId + "|" + key;
    }

    /** o id curto para relatórios (nunca o nome nem o email); "-" sem perfil */
    public static String shortProfile(String profileId) {
        if (profileId == null) return "-";
        String t = profileId.replaceAll("[^A-Za-z0-9]", "");
        return t.isEmpty() ? "-" : t.substring(0, Math.min(6, t.length()));
    }

    /**
     * Áudio com a língua do perfil: a escolha à mão desta série (deste perfil) > a língua do perfil > a última escolhida à mão (deste perfil).
     * Nunca uma língua que o arquivo não tem; -1 = nada a mudar.
     */
    public static int decideAudio(String seriesKey, String profileLang, String globalKey, String[] names, int cur) {
        if (seriesKey != null) { int k = pickAudio(seriesKey, names, cur); if (k >= 0) return k; }
        String p = normSubLang(profileLang);
        if (p != null) { int k = pickAudio("l:" + p, names, cur); if (k >= 0) return k; }
        return seriesKey != null ? -1 : pickAudio(globalKey, names, cur);
    }

    /** a chave para guardar a língua das legendas: por série (os episódios seguintes herdam) ou por filme; null se não há título */
    public static String subLangKey(String seriesOrMovieId) { return seriesOrMovieId == null ? null : "slang:" + seriesOrMovieId; }
}
