package io.github.gabrielxyz404.gabiflix;

import java.util.List;

/** Regras puras da tradução no aparelho (sem Android: provadas na JVM e no Linux ARM do CI, com a tradução a sério). */
final class TradutorRegras {
    private TradutorRegras() {}

    static final int MIN_CUES = 40;

    /** a definição vem do site pelo extra; ausente = ligada (omissão do telemóvel) */
    static boolean settingOn(String extra) { return extra == null || !(extra.equals("0") || extra.equalsIgnoreCase("false")); }

    /** é uma legenda com falas e NÃO é portuguesa (a inglesa que se traduz) */
    static boolean isEnglishSrt(String t) {
        if (t == null) return false;
        try { return SubTranslate.parse(t).size() >= MIN_CUES && !SubtitleText.looksPortuguese(t); } catch (Throwable x) { return false; }
    }

    /** duas listas de inícios "concordam" se 90% das falas de uma têm outra da segunda a menos de 2 s (a mesma versão do filme; outra versão desvia dezenas de segundos) */
    static boolean agree(long[] a, long[] b) {
        if (a == null || b == null || a.length < MIN_CUES || b.length < MIN_CUES) return false;
        int j = 0, ok = 0;
        for (long x : a) {
            while (j + 1 < b.length && b[j + 1] <= x) j++;
            long d = Math.abs(b[j] - x);
            if (j + 1 < b.length) d = Math.min(d, Math.abs(b[j + 1] - x));
            if (d <= 2000) ok++;
        }
        return ok >= 0.9 * a.length;
    }

    /** a saída tem de ser português e cada fala dela tem de ter os tempos de uma fala da inglesa, pela mesma ordem (>= 95% das falas); null = boa */
    static String validate(String enSrt, String ptSrt) {
        List<SubTranslate.Entry> a = SubTranslate.parse(enSrt), b = SubTranslate.parse(ptSrt);
        if (b.size() < MIN_CUES || b.size() < 0.95 * a.size()) return "poucas falas (" + b.size() + " de " + a.size() + ")";
        int i = 0;
        for (SubTranslate.Entry e : b) {
            while (i < a.size() && (a.get(i).startMs != e.startMs || a.get(i).endMs != e.endMs)) i++;
            if (i >= a.size()) return "os tempos não são os da inglesa";
            i++;
        }
        if (!SubtitleText.looksPortuguese(ptSrt)) return "o resultado não parece português";
        return null;
    }
}
