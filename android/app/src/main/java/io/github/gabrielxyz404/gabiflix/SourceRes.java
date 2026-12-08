package io.github.gabrielxyz404.gabiflix;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 4K de verdade ou não. Sem Android (testado na JVM).
 *
 * As MESMAS regras existem em ui/js/sources.js (FP.sources.res: janela de fontes do telemóvel e do Mac) e em mac/Sources/SourceRes.swift (o que o
 * leitor do Mac regista); os casos reais de nomes estão em tools/fontes-fixtures/res4k.json e são lidos pelos três testes. Se mudar uma, mude as outras.
 *
 * 1. {@link #upscaled}: o nome ou a descrição da fonte diz que o 4K foi ampliado ("UpScaled 2160p", "AI Upscale", "UHD upscale", "1080p to 4K"...).
 * 2. {@link #claims4k}: a fonte diz 4K (2160p, 4K, UHD).
 * 3. {@link #isNot4k}: o leitor já sabe o tamanho real da imagem: abaixo de 2000 px de altura e de 3000 de largura não é 4K.
 * 4. {@link #key} + {@link Not4kMem}/{@link Not4kStore}: a memória local de "esta fonte disse 4K e não era" (só o nome do ficheiro normalizado, o tamanho e a
 *    altura medida; nunca endereços). Da próxima vez a fonte aparece como "não é 4K".
 */
public final class SourceRes {
    private SourceRes() {}

    private static final String W = "a-z0-9\\u00e0-\\u00ff";
    private static final String SEP = "[ ._\\-]*";
    private static final int FLAGS = Pattern.CASE_INSENSITIVE;

    private static final Pattern Q4K = Pattern.compile("(?<![" + W + "])(2160p|4k|uhd)(?![" + W + "])", FLAGS);
    /** palavras que dizem "ampliado" (sem depender de maiúsculas, com . _ - ou espaço pelo meio) */
    private static final Pattern UPSCALED = Pattern.compile(
            "(?<![" + W + "])(?:"
            + "up" + SEP + "scal(?:e|ed|er|ing)"                                  // upscale, upscaled, up-scaled, upscaling
            + "|up" + SEP + "(?:res|rez)(?:ed|olution)?"                          // upres, up-res
            + "|up" + SEP + "(?:sampl(?:e|ed|ing)|convert(?:ed|ing)?)"            // upsampled, upconverted
            + "|ai" + SEP + "(?:enhanc(?:e|ed|ement)|remaster(?:ed)?|restor(?:ed|ation)|upscal(?:e|ed|ing)|4k|2160p)"   // AI Enhanced, AI Remaster
            + "|(?:fake|faux|pseudo)" + SEP + "(?:4k|uhd|2160p)"                  // fake 4K
            + "|topaz" + SEP + "(?:video" + SEP + ")?ai|gigapixel|esrgan|waifu2x"  // programas de ampliação ("Topaz" sozinho é um filme)
            + ")(?![" + W + "])", FLAGS);
    /** "1080p to 4K", "1080p -> 2160p", "HD to UHD", "720p→4K" */
    private static final Pattern FROM_HD = Pattern.compile(
            "(?<![" + W + "])(?:480p|576p|720p|1080[pi]|f?hd|full" + SEP + "hd|sd)" + SEP + "(?:to|into|upto|up" + SEP + "to|->|=>|\\u2192|\\u2794)" + SEP + "(?:2160p|4k|uhd)(?![" + W + "])", FLAGS);

    /** a fonte (nome, descrição, nome do ficheiro...) diz que o 4K foi ampliado */
    public static boolean upscaled(String... texts) {
        String all = join(texts);
        return UPSCALED.matcher(all).find() || FROM_HD.matcher(all).find();
    }

    /** a fonte diz que é 4K (2160p, 4K, UHD) */
    public static boolean claims4k(String... texts) {
        return Q4K.matcher(join(texts)).find();
    }

    /** o leitor mediu a imagem: não é 4K se tiver menos de 2000 px de altura e menos de 3000 de largura (uma altura ou largura 0 é "não sei": nunca marca) */
    public static boolean isNot4k(int width, int height) {
        return width > 0 && height > 0 && height < 2000 && width < 3000;
    }

    private static String join(String... texts) {
        StringBuilder b = new StringBuilder();
        if (texts != null) for (String t : texts) if (t != null) { if (b.length() > 0) b.append('\n'); b.append(t); }
        return b.toString();
    }

    // ---------- a identidade da fonte (nome do ficheiro + tamanho) ----------

    private static final Pattern EXT = Pattern.compile("\\.(?:mkv|mp4|avi|m4v|mov|ts|webm|wmv|mpg|mpeg)\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern SIZE = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(GiB|GB|MiB|MB)", Pattern.CASE_INSENSITIVE);
    private static final int KEY_MAX = 120;

    /**
     * A chave da fonte: o nome do ficheiro (ou a primeira linha da descrição) só com letras e algarismos, sem extensão, e o tamanho em MB.
     * {@code filename} vazio = usa a primeira linha de {@code title}; {@code sizeBytes} 0 = procura "18.4 GB" no texto da descrição. Nunca leva endereços.
     * Devolve "" se não há nome nenhum (então nada se regista nem se procura).
     */
    public static String key(String filename, String title, long sizeBytes) {
        String f = filename == null ? "" : filename.trim();
        String t = title == null ? "" : title;
        if (f.isEmpty()) {
            int nl = t.indexOf('\n');
            f = (nl >= 0 ? t.substring(0, nl) : t).trim();
        }
        f = EXT.matcher(f).replaceFirst("");
        StringBuilder n = new StringBuilder();
        String low = f.toLowerCase(Locale.ROOT);
        for (int i = 0; i < low.length() && n.length() < KEY_MAX; i++) {
            char c = low.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) n.append(c);
        }
        if (n.length() == 0) return "";
        long mb = 0;
        if (sizeBytes > 0) mb = Math.round(sizeBytes / 1048576.0);
        else {
            Matcher m = SIZE.matcher(t);
            if (m.find()) {
                try {
                    double v = Double.parseDouble(m.group(1).replace(',', '.'));
                    mb = Math.round(m.group(2).toLowerCase(Locale.ROOT).startsWith("g") ? v * 1024.0 : v);
                } catch (NumberFormatException ignored) {}
            }
        }
        return n + "|" + mb;
    }
}
