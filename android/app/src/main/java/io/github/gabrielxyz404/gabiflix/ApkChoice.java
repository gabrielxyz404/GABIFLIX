package io.github.gabrielxyz404.gabiflix;

import java.util.List;

/**
 * Que APK da release descarregar (Java puro, testado na JVM).
 * Cada release ("android" e "tv") leva: FramePlay.apk (universal, com os dois processadores: serve a todos e é o que as apps já instaladas procuram),
 * GabiFlix.apk (cópia dele, para as apps ainda mais antigas) e um APK leve por processador, FramePlay-<abi>.apk (só as bibliotecas desse processador,
 * cerca de metade do tamanho). A app nova escolhe o leve do primeiro processador da sua lista (Build.SUPPORTED_ABIS, por ordem de preferência);
 * sem nenhum leve para o aparelho, cai no universal, e só sem esse, em qualquer .apk (como sempre fez).
 */
public final class ApkChoice {
    private ApkChoice() {}

    public static final String UNIVERSAL = "FramePlay.apk";

    /** nome antigo (cópia do universal); só se a release não traz FramePlay.apk */
    public static final String LEGACY = "GabiFlix.apk";

    public static String lightName(String abi) { return "FramePlay-" + abi + ".apk"; }

    /** o endereço do APK a descarregar, ou null se a release não traz nenhum; names e urls em paralelo, abis do preferido para o menos */
    public static String pick(List<String> names, List<String> urls, List<String> abis) {
        if (names == null || urls == null || names.size() != urls.size()) return null;
        if (abis != null) for (String abi : abis) {
            if (abi == null || abi.isEmpty()) continue;
            int i = names.indexOf(lightName(abi));
            if (i >= 0 && !isEmpty(urls.get(i))) return urls.get(i);
        }
        int u = names.indexOf(UNIVERSAL);
        if (u >= 0 && !isEmpty(urls.get(u))) return urls.get(u);
        int g = names.indexOf(LEGACY);
        if (g >= 0 && !isEmpty(urls.get(g))) return urls.get(g);
        for (int i = 0; i < names.size(); i++) {
            String n = names.get(i);
            if (n != null && n.endsWith(".apk") && !isEmpty(urls.get(i))) return urls.get(i);
        }
        return null;
    }

    private static boolean isEmpty(String s) { return s == null || s.isEmpty(); }
}
