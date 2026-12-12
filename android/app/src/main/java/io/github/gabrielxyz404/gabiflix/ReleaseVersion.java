package io.github.gabrielxyz404.gabiflix;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Versões das releases "android" e "tv" (Java puro, testado na JVM).
 * Corpo: "Versão 2.6" + marcador escondido "<!-- build 1.0.<run> -->".
 * A versão X.Y mostrada vem do ficheiro VERSAO do repositório e NÃO sobe sozinha (pode até "descer", de 2.6 para 1.0).
 * O que faz o app detetar a atualização é só o número do build (= versionCode = run), que sobe em cada publicação.
 * O marcador mantém o "1.0.<run>" que os apps já instalados (até 1.0.N) procuram com o regex 1\.0\.(\d+).
 * Formato antigo: "Versão 1.0.110" (o build é o último número). "Versão 1.0" (sem terceiro número) é a versão mostrada 1.0, nunca um build.
 */
public final class ReleaseVersion {
    private ReleaseVersion() {}

    // o build vem do marcador "build 1.0.N"; só sem marcador vale o formato antigo "Versão 1.0.N". Nunca de um "Versão 1.0" solto.
    private static final Pattern BUILD_MARK = Pattern.compile("build\\s+1\\.0\\.(\\d+)");
    private static final Pattern BUILD_OLD = Pattern.compile("Vers[ãa]o\\s+1\\.0\\.(\\d+)");
    private static final Pattern MARKETING = Pattern.compile("Vers[ãa]o\\s+(\\d+(?:\\.\\d+)+)");

    /** número do build (o run) a partir de name + " " + body, ou -1 */
    public static long build(String name, String body) {
        String text = (name == null ? "" : name) + " " + (body == null ? "" : body);
        Matcher m = BUILD_MARK.matcher(text);
        if (m.find()) return Long.parseLong(m.group(1));
        m = BUILD_OLD.matcher(text);
        return m.find() ? Long.parseLong(m.group(1)) : -1;
    }

    /** "2.6", "1.0" (ou "1.0.110" no corpo antigo), ou null */
    public static String marketing(String body) {
        if (body == null) return null;
        Matcher m = MARKETING.matcher(body);
        return m.find() ? m.group(1) : null;
    }

    /**
     * texto do aviso de atualização: com a versão mostrada igual à instalada (é o normal, a versão não sobe sozinha)
     * ou desconhecida, "Nova atualização disponível."; com outra versão, "Versão 1.0 disponível."
     */
    public static String offerText(String shown, String installed) {
        if (shown == null || shown.isEmpty() || shown.equals(installed)) return Idioma.t("Nova atualização disponível.");
        return Idioma.t("Versão {0} disponível.", shown);
    }
}
