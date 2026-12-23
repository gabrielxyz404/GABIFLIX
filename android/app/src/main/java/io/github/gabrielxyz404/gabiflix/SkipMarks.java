package io.github.gabrielxyz404.gabiflix;

import java.util.regex.Pattern;

/**
 * O que se pode saltar no início de um episódio, só com o que o próprio vídeo traz (sem serviços externos). Igual ao SkipMarks.swift do Mac.
 *  - resumo («anteriormente em…»): só pelo capítulo com esse nome. Pelas legendas sabe-se onde começa mas não onde acaba, e entre o resumo e a abertura
 *    há muitas vezes uma cena nova: saltar até à abertura fazia perder história;
 *  - abertura: o capítulo com esse nome (serve logo no primeiro episódio), senão a que se achou pelo som (IntroStore).
 */
final class SkipMarks {
    private SkipMarks() {}

    private static final Pattern INTRO = Pattern.compile("(?iu)^(intro(duction)?|intro start|opening( (credits|titles?|theme|sequence))?|op|main titles?|title (sequence|credits)|titles|theme( song)?|abertura|introdu[cç][aã]o|vorspann|g[eé]n[eé]rique( de d[eé]but)?|cabecera|sigla)$");
    private static final Pattern RECAP = Pattern.compile("(?iu)^(recap|previously( on\\b.*)?|last time( on\\b.*)?|resumo|anteriormente\\b.*|r[uü]ckblick|was bisher geschah|r[eé]sum[eé]|pr[eé]c[eé]demment\\b.*|resumen)$");
    static final long MIN_MS = 8_000, MAX_INTRO_MS = 150_000, MAX_RECAP_MS = 300_000, MIN_LEN_MS = 4 * 60_000L;

    /** {resumo, abertura}, cada um {início, fim} em ms ou null; audioIntro = a abertura achada pelo som (ou null) */
    static long[][] of(String[] names, long[] starts, long lenMs, long[] audioIntro) {
        long[] recap = null, intro = null;
        if (names != null && starts != null && lenMs >= MIN_LEN_MS) for (int i = 0; i + 1 < Math.min(names.length, starts.length); i++) {
            String n = names[i] == null ? "" : names[i].trim();
            long a = starts[i], b = starts[i + 1], d = b - a;
            if (d < MIN_MS || a > lenMs * 2 / 5) continue;
            if (recap == null && d <= MAX_RECAP_MS && RECAP.matcher(n).matches()) recap = new long[]{a, b};
            else if (intro == null && d <= MAX_INTRO_MS && INTRO.matcher(n).matches()) intro = new long[]{a, b};
        }
        return new long[][]{recap, intro != null ? intro : audioIntro};
    }
}
