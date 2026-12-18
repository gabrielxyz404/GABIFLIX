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
}
