package io.github.gabrielxyz404.gabiflix;

import java.util.ArrayList;
import java.util.List;

/**
 * As novidades de uma publicação, escondidas no corpo da release (tools/publicar/novidades.py põe-nas lá a partir de novidades/tv/&lt;versão&gt;.txt):
 * <pre>
 * &lt;!-- novidades
 * pt: Entrada nova, com código de convite.
 * en: New sign-in screen.
 * --&gt;
 * </pre>
 * No máximo 3 linhas, na língua pedida; es, fr e de sem texto próprio usam o inglês. Sem bloco (ou sem a língua): lista vazia. Java puro.
 */
public final class ReleaseNotes {
    private ReleaseNotes() {}

    public static final int MAX = 3;

    public static List<String> parse(String body, String lang) {
        List<String> own = lines(body, lang);
        return own.isEmpty() && !"pt".equals(lang) ? lines(body, "en") : own;
    }

    private static List<String> lines(String body, String lang) {
        List<String> out = new ArrayList<>();
        if (body == null) return out;
        int a = body.indexOf("<!-- novidades");
        int b = a < 0 ? -1 : body.indexOf("-->", a);
        if (b < 0) return out;
        String prefix = lang + ":";
        for (String l : body.substring(a, b).split("\n")) {
            String t = l.trim();
            if (!t.startsWith(prefix)) continue;
            String text = t.substring(prefix.length()).trim();
            if (!text.isEmpty() && out.size() < MAX) out.add(text);
        }
        return out;
    }
}
