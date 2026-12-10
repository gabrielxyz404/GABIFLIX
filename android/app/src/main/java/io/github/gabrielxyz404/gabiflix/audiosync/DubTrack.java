package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.Locale;

/**
 * Faixa 5.1 de OUTRA língua quando a principal é 2.0: só serve para a ARBITRAGEM do atraso (o refino fino corre na faixa principal). Regras de elegibilidade e
 * verificação cruzada (puras, porta 1:1 para Swift em AudioDubTrack.swift):
 *  - aceita só línguas com dobragem sincronizada com os lábios: eng, spa, fra, deu, ita, por, jpn, kor;
 *  - rejeita rus, pol, ukr, bul, lit, lav (e línguas desconhecidas) e nomes com lektor / voiceover;
 *  - exclui faixas VISUAL_IMPAIRED ou COMMENTARY e nomes com as palavras ad, description, commentary, director;
 *  - a faixa tem de ter 6 canais ou mais (central de verdade).
 */
public final class DubTrack {
    private DubTrack() {}

    /** código de língua (ISO 639-1, 639-2/B ou /T, ou o nome em inglês mais comum) -> código de 3 letras em minúsculas; "" se não conhece */
    public static String norm(String lang) {
        if (lang == null) return "";
        String l = lang.trim().toLowerCase(Locale.ROOT);
        int d = l.indexOf('-'); if (d > 0) l = l.substring(0, d);
        d = l.indexOf('_'); if (d > 0) l = l.substring(0, d);
        switch (l) {
            case "en": case "eng": case "english": return "eng";
            case "es": case "spa": case "spanish": return "spa";
            case "fr": case "fra": case "fre": case "french": return "fra";
            case "de": case "deu": case "ger": case "german": return "deu";
            case "it": case "ita": case "italian": return "ita";
            case "pt": case "por": case "portuguese": return "por";
            case "ja": case "jpn": case "japanese": return "jpn";
            case "ko": case "kor": case "korean": return "kor";
            case "ru": case "rus": case "russian": return "rus";
            case "pl": case "pol": case "polish": return "pol";
            case "uk": case "ukr": case "ukrainian": return "ukr";
            case "bg": case "bul": case "bulgarian": return "bul";
            case "lt": case "lit": case "lithuanian": return "lit";
            case "lv": case "lav": case "latvian": return "lav";
            default: return l.length() == 3 ? l : "";
        }
    }

    static boolean langOk(String code) {
        switch (code) {
            case "eng": case "spa": case "fra": case "deu": case "ita": case "por": case "jpn": case "kor": return true;
            default: return false;
        }
    }

    /** o nome da faixa (título) tem alguma palavra proibida */
    static boolean titleBad(String title) {
        if (title == null) return false;
        String t = title.toLowerCase(Locale.ROOT);
        if (t.contains("lektor") || t.contains("voiceover") || t.contains("voice-over") || t.contains("voice over")) return true;
        StringBuilder w = new StringBuilder();
        for (int i = 0; i <= t.length(); i++) {
            char c = i < t.length() ? t.charAt(i) : ' ';
            if (c >= 'a' && c <= 'z') { w.append(c); continue; }
            if (w.length() > 0) {
                String s = w.toString();
                if (s.equals("ad") || s.equals("description") || s.equals("descriptive") || s.equals("commentary") || s.equals("director")) return true;
                w.setLength(0);
            }
        }
        return false;
    }

    public static boolean eligible(String lang, String title, boolean visualImpaired, boolean commentary, int channels) {
        if (channels < 6) return false;
        if (visualImpaired || commentary) return false;
        if (titleBad(title)) return false;
        return langOk(norm(lang));
    }

    /** verificação cruzada: a hipótese vencedora tem z >= 1,0 na faixa principal, ou nenhuma contradição (pico com z >= 5 noutro atraso) */
    public static boolean crossCheck(double zMainAtHypothesis, int contradictions) {
        return zMainAtHypothesis >= 1.0 || contradictions == 0;
    }
}
