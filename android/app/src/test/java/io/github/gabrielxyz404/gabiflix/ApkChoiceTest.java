package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

/** A escolha do APK numa release, com as listas de ficheiros que o android.yml publica (e as das releases de antes). */
public class ApkChoiceTest {
    static List<String> urls(List<String> names) {
        List<String> u = new ArrayList<>();
        for (String n : names) u.add("https://x/" + n);
        return u;
    }
    static String pick(List<String> names, String... abis) { return ApkChoice.pick(names, urls(names), Arrays.asList(abis)); }

    // o que o android.yml publica
    static final List<String> TEL = Arrays.asList("FramePlay.apk", "GabiFlix.apk", "FramePlay-arm64-v8a.apk");
    static final List<String> TV = Arrays.asList("FramePlay.apk", "GabiFlix.apk", "FramePlay-armeabi-v7a.apk");
    // o que as releases de hoje têm (só os dois universais)
    static final List<String> ANTIGA = Arrays.asList("FramePlay.apk", "GabiFlix.apk");

    @Test public void telemovel64BitsLevaOLeve() {
        assertEquals("https://x/FramePlay-arm64-v8a.apk", pick(TEL, "arm64-v8a", "armeabi-v7a", "armeabi"));
    }

    @Test public void tvDe32BitsLevaOLeve() {
        assertEquals("https://x/FramePlay-armeabi-v7a.apk", pick(TV, "armeabi-v7a", "armeabi"));
    }

    @Test public void aTvDe64BitsComApkSoDe32LevaOLeveDe32() {
        // um Android TV de 64 bits (lista arm64 primeiro) numa release que só traz o de 32: o universal, não um leve que não é dele
        assertEquals("https://x/FramePlay-armeabi-v7a.apk", pick(TV, "arm64-v8a", "armeabi-v7a", "armeabi"));
    }

    @Test public void telemovelDe32BitsNumaReleaseSoComArm64CaiNoUniversal() {
        assertEquals("https://x/FramePlay.apk", pick(TEL, "armeabi-v7a", "armeabi"));
    }

    @Test public void aparelhoDeOutroProcessadorCaiNoUniversal() {
        assertEquals("https://x/FramePlay.apk", pick(TEL, "x86_64", "x86"));
    }

    @Test public void releaseAntigaSemLeves() {
        assertEquals("https://x/FramePlay.apk", pick(ANTIGA, "arm64-v8a", "armeabi-v7a"));
    }

    @Test public void semUniversalQualquerApk() {
        assertEquals("https://x/outro.apk", pick(Arrays.asList("notas.txt", "outro.apk"), "arm64-v8a"));
        assertEquals("https://x/GabiFlix.apk", pick(Arrays.asList("GabiFlix.apk"), "arm64-v8a"));
    }

    @Test public void semApkNenhum() {
        assertNull(pick(Arrays.asList("notas.txt"), "arm64-v8a"));
        assertNull(pick(Arrays.asList(), "arm64-v8a"));
        assertNull(ApkChoice.pick(null, null, null));
    }

    @Test public void semListaDeProcessadoresVaiAoUniversal() {
        assertEquals("https://x/FramePlay.apk", ApkChoice.pick(TEL, urls(TEL), null));
        assertEquals("https://x/FramePlay.apk", ApkChoice.pick(TEL, urls(TEL), new ArrayList<String>()));
    }

    @Test public void ordemDaListaDeProcessadoresManda() {
        List<String> ambos = Arrays.asList("FramePlay.apk", "FramePlay-armeabi-v7a.apk", "FramePlay-arm64-v8a.apk");
        assertEquals("https://x/FramePlay-arm64-v8a.apk", pick(ambos, "arm64-v8a", "armeabi-v7a"));
        assertEquals("https://x/FramePlay-armeabi-v7a.apk", pick(ambos, "armeabi-v7a", "arm64-v8a"));
    }

    @Test public void urlVazioNaoServe() {
        List<String> n = Arrays.asList("FramePlay.apk", "FramePlay-arm64-v8a.apk");
        assertEquals("https://x/FramePlay.apk", ApkChoice.pick(n, Arrays.asList("https://x/FramePlay.apk", ""), Arrays.asList("arm64-v8a")));
    }

    /** o código EXATO das apps já instaladas (AppUpdate.fetch até esta versão) sobre as releases novas: acha o FramePlay.apk universal */
    @Test public void appsAntigasContinuamAAcharOUniversal() {
        for (List<String> names : Arrays.asList(TEL, TV, ANTIGA)) {
            String url = null;
            for (String n : names) {
                if (n.equals("FramePlay.apk")) { url = "https://x/" + n; break; }
                if (n.endsWith(".apk") && url == null) url = "https://x/" + n;
            }
            assertEquals("https://x/FramePlay.apk", url);
        }
        // e as ainda mais antigas, que só sabem o GabiFlix.apk
        assertEquals(true, TEL.contains("GabiFlix.apk") && TV.contains("GabiFlix.apk"));
    }
}
