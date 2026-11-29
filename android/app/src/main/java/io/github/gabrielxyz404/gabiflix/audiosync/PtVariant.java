package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.Locale;

/**
 * Português de Portugal ou do Brasil de uma legenda, sem Android e sem regex (porta 1:1 para Swift). Só serve para DESEMPATAR entre legendas que o áudio
 * já confirmou: nunca decide, sozinho, qual legenda é a certa.
 * Resultado: 0 = PT-PT, 1 = PT-BR, 2 = não se sabe.
 */
public final class PtVariant {
    public static final int PT = 0, BR = 1, UNKNOWN = 2;

    /** palavras (com espaço em volta) típicas de cada variante */
    private static final String[] PT_WORDS = {" tu ", " estás ", " ecrã ", " autocarro ", " telemóvel ", " pequeno-almoço ", " comboio ", " miúdo ", " rapariga ", " gajo ", " facto ", " equipa ", " fixe ", " pá ", " vocês ", " contigo ", " ficheiro ", " casa de banho ", " camião ", " frigorífico ", " bué ", " mesmo ", " a fazer ", " a dizer ", " a ver ", " a falar ", " a fugir ", " a tentar "};
    private static final String[] BR_WORDS = {" você ", " ônibus ", " celular ", " café da manhã ", " cara ", " garota ", " garoto ", " time ", " fazendo ", " dizendo ", " trem ", " legal ", " gente ", " pra ", " a gente ", " banheiro ", " geladeira ", " caminhão ", " tá ", " né ", " vc ", " tô ", " moça ", " mano ", " falando ", " tentando "};

    /** a etiqueta de idioma do addon (por, pob, pt-br, ptbr, ptb, pt-pt, pt) e o texto da legenda */
    public static int detect(String lang, String text) {
        String l = lang == null ? "" : lang.toLowerCase(Locale.ROOT);
        int tag = UNKNOWN;
        if (l.equals("pt-pt") || l.equals("ptpt")) tag = PT;
        else if (l.equals("pob") || l.equals("pt-br") || l.equals("ptb") || l.equals("ptbr")) tag = BR;
        int tx = fromText(text);
        // a etiqueta pode mentir (muitas legendas PT-BR vêm como "por"): o texto, quando tem sinal claro, vale mais
        if (tx != UNKNOWN) return tx;
        return tag;
    }

    /** pelo texto: conta palavras típicas de cada variante; só diz quando uma lado tem >= 6 e pelo menos 2x o outro */
    public static int fromText(String text) {
        if (text == null || text.isEmpty()) return UNKNOWN;
        StringBuilder sb = new StringBuilder(Math.min(text.length(), 400_000) + 2);
        sb.append(' ');
        int n = Math.min(text.length(), 400_000);
        for (int i = 0; i < n; i++) {
            char c = Character.toLowerCase(text.charAt(i));
            if (Character.isLetter(c) || c == '-') sb.append(c); else if (sb.charAt(sb.length() - 1) != ' ') sb.append(' ');
        }
        sb.append(' ');
        String t = sb.toString();
        int p = 0, b = 0;
        for (String w : PT_WORDS) p += count(t, w);
        for (String w : BR_WORDS) b += count(t, w);
        // "a fazer"/"a ver" etc. e "você(s)" pesam como as demais; "mesmo" é comum nas duas: tirado do conjunto abaixo
        p -= count(t, " mesmo ");
        if (p >= 6 && p >= 2 * b) return PT;
        if (b >= 6 && b >= 2 * p) return BR;
        return UNKNOWN;
    }

    private static int count(String t, String w) {
        int n = 0, i = 0;
        while ((i = t.indexOf(w, i)) >= 0) { n++; i += w.length() - 1; }
        return n;
    }
}
