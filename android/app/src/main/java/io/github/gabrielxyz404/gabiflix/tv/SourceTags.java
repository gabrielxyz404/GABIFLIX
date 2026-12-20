package io.github.gabrielxyz404.gabiflix.tv;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * As etiquetas de uma fonte para a janela de fontes: QUALIDADE, ÁUDIO (idiomas), TIPO DE SOM, tamanho e serviço.
 * Tudo vem do texto do stream (nome + título/descrição); o que não se reconhece fica vazio e a etiqueta não aparece (nada se inventa).
 * Sem Android: testado na JVM. Reaproveita SourceItem (qualidade, tamanho, serviço), SourceHdr e SourceLangs.
 */
final class SourceTags {
    String quality = "";                       // "4K", "1080p", "720p", "SD" ou vazio
    String hdr = "";                           // "Dolby Vision", "DV + HDR10", "HDR10+", "HDR10", "HDR", "HLG" ou vazio
    final List<String> langs = new ArrayList<>();   // "PT-BR", "PT", "EN", "ES"... ou "Multi"; vazio: não se sabe
    String sound = "";                         // "Atmos 7.1", "DD+ 5.1", "DTS-HD MA 5.1", "AAC 2.0", "DTS"... ou vazio
    double sizeGb;                             // 0: não se sabe
    String service = "";                       // "RD", "TB", ... ou vazio
    boolean cached;

    private static final String W = "a-z0-9\\u00e0-\\u00ff";
    private static final String LT = "a-z\\u00e0-\\u00ff";   // só letras: um número colado a seguir são os canais ("DDP5.1", "AAC2.0")
    private static final Pattern ATMOS = Pattern.compile("atmos", Pattern.CASE_INSENSITIVE);
    private static final Pattern DTSX = Pattern.compile("dts[-: ._]?x(?![" + W + "])", Pattern.CASE_INSENSITIVE);
    private static final Pattern DTSHD = Pattern.compile("dts[-. ]?hd(?:[-. ]?(ma|hra))?|dts[-. ]?ma", Pattern.CASE_INSENSITIVE);
    private static final Pattern DTS = Pattern.compile("(?<![" + W + "])dts(?![" + LT + "])", Pattern.CASE_INSENSITIVE);
    private static final Pattern TRUEHD = Pattern.compile("true[-. ]?hd", Pattern.CASE_INSENSITIVE);
    private static final Pattern DDP = Pattern.compile("(?<![" + W + "])(?:dd\\+|ddp|e[-. ]?ac[-. ]?3|dolby[ ._-]?digital[ ._-]?plus)(?![" + LT + "])", Pattern.CASE_INSENSITIVE);
    private static final Pattern DD = Pattern.compile("(?<![" + W + "+])(?:dd|ac[-. ]?3|dolby[ ._-]?digital)(?![" + LT + "+])", Pattern.CASE_INSENSITIVE);
    private static final Pattern AAC = Pattern.compile("(?<![" + W + "])aac(?![" + LT + "])", Pattern.CASE_INSENSITIVE);
    private static final Pattern FLAC = Pattern.compile("(?<![" + W + "])flac(?![" + LT + "])", Pattern.CASE_INSENSITIVE);
    private static final Pattern OPUS = Pattern.compile("(?<![" + W + "])opus(?![" + LT + "])", Pattern.CASE_INSENSITIVE);
    private static final Pattern CH = Pattern.compile("(?<![0-9])(7\\.1|5\\.1|2\\.0|1\\.0)(?![0-9])(?!\\s*(?:gb|mb|gib|mib))", Pattern.CASE_INSENSITIVE);   // "5.1 GB" é tamanho, não canais

    private static final Pattern CH_SP = Pattern.compile("(?<![0-9])(7 1|5 1|2 0)(?![0-9])(?!\\s*(?:gb|mb|gib|mib))");   // "DD 5 1": com espaço só vale ao lado de um codec

    static SourceTags of(String name, String title) {
        Conta.Source s = new Conta.Source();
        s.name = name == null ? "" : name;
        s.title = title == null ? "" : title;
        SourceItem it = SourceItem.parse(s);
        SourceTags t = new SourceTags();
        t.quality = it.quality;
        t.hdr = it.hdrFmt == null ? "" : it.hdrFmt;
        t.sizeGb = it.sizeGb;
        t.service = it.service;
        t.cached = it.cached;
        t.langs.addAll(langCodes(it.langs));
        t.sound = sound(s.name + "\n" + s.title);
        return t;
    }

    /** "🇧🇷 🇬🇧 +2" / "Multi" / "" -> ["PT-BR", "EN"] (o "+N" não tem código: fica de fora) */
    static List<String> langCodes(String flags) {
        List<String> out = new ArrayList<>();
        if (flags == null || flags.isEmpty()) return out;
        if (flags.equals("Multi")) { out.add("Multi"); return out; }
        for (String f : flags.split(" ")) {
            String c = flagCode(f);
            if (c != null && !out.contains(c)) out.add(c);
        }
        return out;
    }

    private static String flagCode(String f) {
        switch (f) {
            case "\uD83C\uDDE7\uD83C\uDDF7": return "PT-BR";
            case "\uD83C\uDDF5\uD83C\uDDF9": return "PT";
            case "\uD83C\uDDEC\uD83C\uDDE7":
            case "\uD83C\uDDFA\uD83C\uDDF8": return "EN";
            case "\uD83C\uDDEA\uD83C\uDDF8":
            case "\uD83C\uDDF2\uD83C\uDDFD":
            case "\uD83C\uDDE6\uD83C\uDDF7": return "ES";
            case "\uD83C\uDDEB\uD83C\uDDF7": return "FR";
            case "\uD83C\uDDEE\uD83C\uDDF9": return "IT";
            case "\uD83C\uDDE9\uD83C\uDDEA":
            case "\uD83C\uDDE6\uD83C\uDDF9":
            case "\uD83C\uDDE8\uD83C\uDDED": return "DE";
            case "\uD83C\uDDF3\uD83C\uDDF1": return "NL";
            case "\uD83C\uDDF5\uD83C\uDDF1": return "PL";
            case "\uD83C\uDDF9\uD83C\uDDF7": return "TR";
            case "\uD83C\uDDEF\uD83C\uDDF5": return "JA";
            case "\uD83C\uDDF0\uD83C\uDDF7": return "KO";
            case "\uD83C\uDDEE\uD83C\uDDF3": return "HIN";
            case "\uD83C\uDDF7\uD83C\uDDFA": return "RU";
            default: return null;
        }
    }

    /** o tipo de som: codec (+ Atmos) e canais, ex.: "Atmos 7.1", "DD+ 5.1", "DTS-HD MA 7.1", "TrueHD Atmos 7.1", "AAC 2.0". Sem codec reconhecido: só os canais ("5.1") ou vazio. */
    static String sound(String all) {
        if (all == null) return "";
        Matcher cm = CH.matcher(all);
        String ch = cm.find() ? cm.group(1).replace(' ', '.') : "";
        String codec;
        boolean atmos = ATMOS.matcher(all).find();
        if (TRUEHD.matcher(all).find()) codec = atmos ? "TrueHD Atmos" : "TrueHD";
        else if (DTSX.matcher(all).find()) codec = "DTS:X";
        else if (DTSHD.matcher(all).find()) {
            Matcher m = DTSHD.matcher(all); m.find();
            String g = m.group(1) != null ? m.group(1) : (m.group().toLowerCase(Locale.ROOT).contains("ma") ? "ma" : null);
            codec = g == null ? "DTS-HD" : "DTS-HD " + g.toUpperCase(Locale.ROOT);
        }
        else if (DDP.matcher(all).find()) codec = atmos ? "DD+ Atmos" : "DD+";
        else if (atmos) codec = "Atmos";
        else if (DTS.matcher(all).find()) codec = "DTS";
        else if (DD.matcher(all).find()) codec = "DD";
        else if (AAC.matcher(all).find()) codec = "AAC";
        else if (FLAC.matcher(all).find()) codec = "FLAC";
        else if (OPUS.matcher(all).find()) codec = "Opus";
        else codec = "";
        if (ch.isEmpty() && !codec.isEmpty() && (cm = CH_SP.matcher(all)).find()) ch = cm.group(1).replace(' ', '.');
        if (codec.isEmpty()) return ch;
        return ch.isEmpty() ? codec : codec + " " + ch;
    }
}
