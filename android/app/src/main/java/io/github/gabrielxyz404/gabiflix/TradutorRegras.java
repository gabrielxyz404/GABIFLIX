package io.github.gabrielxyz404.gabiflix;

import java.util.List;

/** Regras puras da tradução no aparelho (sem Android: provadas na JVM e no Linux ARM do CI, com a tradução a sério). */
final class TradutorRegras {
    private TradutorRegras() {}

    static final int MIN_CUES = 40;

    /** as línguas para que se traduz (a de partida é sempre a inglesa): as dos perfis menos o inglês */
    private static final String[] TARGETS = {"pt", "es", "fr", "de", "it"}, CODES = {"por", "spa", "fre", "ger", "ita"};
    static boolean target(String lang) { return code(lang) != null; }
    /** o código com que os addons marcam a língua ("spa"); null = não se traduz para ela */
    static String code(String lang) { for (int i = 0; i < TARGETS.length; i++) if (TARGETS[i].equals(lang)) return CODES[i]; return null; }
    /** o texto é mesmo da língua pedida */
    static boolean looks(String lang, String t) { return "pt".equals(lang) ? SubtitleText.looksPortuguese(t) : SubtitleText.looks(lang, t); }
    /** o nome da faixa traduzida no menu */
    static String label(String lang) { return "pt".equals(lang) ? SubTranslate.LABEL : TrackMemory.langName(lang) + " (tradução no aparelho)"; }
    /** a fala do motor de mentira dos testes, na língua pedida */
    static String fakeLine(String lang) {
        switch (lang == null ? "pt" : lang) {
            case "es": return "Usted no sabe lo que ella hizo por nosotros, pero también está todo muy bien";
            case "fr": return "Vous ne savez pas ce qu'elle a fait pour nous, mais tout va très bien avec elle";
            case "de": return "Sie wissen nicht, was sie für uns getan hat, aber es ist auch alles gut mit ihr";
            case "it": return "Lei non sa che cosa ha fatto per noi, ma anche questo va molto bene con lei";
            default: return "Você não sabe o que ela fez para nós, mas também está tudo bem";
        }
    }

    /** o fim de um pedido da pessoa, em palavras simples */
    static String plainReason(String result) {
        switch (result) {
            case "sem_fonte_en": return "Não encontrei uma legenda em inglês que dê para traduzir";
            case "modelo_recusado": return "Tradução cancelada: falta descarregar o tradutor";
            case "outro_video": return "Este vídeo parece ser outro episódio ou outra série: não há legenda certa para traduzir";
            case "adiada": return "O telemóvel está com pouca memória livre. Tenta mais tarde";
            default: return "Não consegui traduzir a legenda. Tenta outra vez";
        }
    }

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

    /**
     * A inglesa do addon (um ficheiro, um pedido) com os tempos DESTE vídeo, provados contra o índice da inglesa embutida (só horas, sem texto); null = não é a mesma versão.
     * Exigente: um só deslocamento/escala para o filme todo, 85 % das falas a menos de 0,5 s e bem acima do acaso.
     */
    static String fitToIndex(String en, long[] index) {
        if (en == null || index == null || index.length < MIN_CUES || !isEnglishSrt(en)) return null;
        long[] st = SubtitleAlign.alignStarts(en);
        if (st.length < MIN_CUES || st.length < 0.6 * index.length || st.length > 1.7 * index.length) return null;
        if (SubtitleAlign.sameTiming(st, index) && hits(st, index) >= 0.85) return en;
        SubtitleAlign.Fit f = SubtitleAlign.align(index, st);
        if (f.cuts != null || f.sparse || f.sparseRef || f.coverage < 0.9) return null;
        String moved = SubtitleAlign.transform(en, f.scale, f.offsetMs);
        long[] ms = SubtitleAlign.alignStarts(moved);
        return hits(ms, index) >= 0.85 && SubtitleAlign.sameTiming(ms, index) ? moved : null;
    }

    private static double hits(long[] a, long[] b) { return SubtitleAlign.matchesTol(b, a, 0, 500) / (double) Math.min(a.length, b.length); }

    static String validate(String enSrt, String ptSrt) { return validate(enSrt, ptSrt, "pt"); }

    /** a saída tem de ser da língua pedida e cada fala dela tem de ter os tempos de uma fala da inglesa, pela mesma ordem (>= 95% das falas); null = boa */
    static String validate(String enSrt, String ptSrt, String lang) {
        List<SubTranslate.Entry> a = SubTranslate.parse(enSrt), b = SubTranslate.parse(ptSrt);
        if (b.size() < MIN_CUES || b.size() < 0.95 * a.size()) return "poucas falas (" + b.size() + " de " + a.size() + ")";
        int i = 0;
        for (SubTranslate.Entry e : b) {
            while (i < a.size() && (a.get(i).startMs != e.startMs || a.get(i).endMs != e.endMs)) i++;
            if (i >= a.size()) return "os tempos não são os da inglesa";
            i++;
        }
        if (!looks(lang, ptSrt)) return "o resultado não parece " + TrackMemory.langInPt(lang);
        return null;
    }
}
