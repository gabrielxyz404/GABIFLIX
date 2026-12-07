package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

public class ReleaseVersionTest {
    static final String OLD_NAME = "FramePlay para Android";
    static final String OLD_BODY = "Versão 1.0.110\nBaixe o FramePlay.apk abaixo no celular Android e toque nele para instalar o FramePlay.\n<!-- celular:0123456789abcdef -->";
    // o corpo que o android.yml publica (run 121)
    static final String NEW_BODY = "Versão 2.6\n<!-- build 1.0.121 -->\nBaixe o FramePlay.apk abaixo no celular Android e toque nele para instalar o FramePlay.\n<!-- celular:0123456789abcdef -->";
    static final String TV_BODY = "Versão 2.6\n<!-- build 1.0.121 -->\nApp da TV (Fire TV). Instale pelo Downloader: gabrielxyz404.github.io/GABIFLIX/tv";

    @Test public void oldBody() {
        assertEquals(110, ReleaseVersion.build(OLD_NAME, OLD_BODY));
        assertEquals("1.0.110", ReleaseVersion.marketing(OLD_BODY));
    }

    @Test public void newBody() {
        assertEquals(121, ReleaseVersion.build(OLD_NAME, NEW_BODY));
        assertEquals("2.6", ReleaseVersion.marketing(NEW_BODY));
        assertEquals(121, ReleaseVersion.build("FramePlay para TV", TV_BODY));
        assertEquals("2.6", ReleaseVersion.marketing(TV_BODY));
    }

    /** o código EXATO dos apps já instalados (AppUpdate.fetch até 1.0.N) sobre a release nova */
    @Test public void oldUpdaterFindsNewBuild() {
        String text = OLD_NAME + " " + NEW_BODY;
        Matcher m = Pattern.compile("1\\.0\\.(\\d+)").matcher(text);
        long latest = m.find() ? Long.parseLong(m.group(1)) : -1;
        assertEquals(121, latest);
        assertTrue(latest > 110); // um 1.0.110 instalado vê a 2.6 como nova
    }

    @Test public void missing() {
        assertEquals(-1, ReleaseVersion.build(OLD_NAME, "Versão 2.6"));
        assertNull(ReleaseVersion.marketing(null));
    }

    // ---- a versão mostrada vem do ficheiro VERSAO e não sobe sozinha; só o build sobe ----

    static String body(String shown, int run) {
        return "Versão " + shown + "\n<!-- build 1.0." + run + " -->\nBaixe o FramePlay.apk abaixo no celular Android e toque nele para instalar o FramePlay.";
    }

    /** o que o app faz: oferece se o build da release for maior que o instalado; mostra a versão (ou só "Nova atualização") */
    static String offered(String body, long installedBuild, String installedVersion) {
        long latest = ReleaseVersion.build(OLD_NAME, body);
        if (latest <= installedBuild) return null;
        return ReleaseVersion.offerText(ReleaseVersion.marketing(body), installedVersion);
    }

    @Test public void sameDisplayedVersionHigherBuildIsOffered() {
        String b = body("2.6", 301);
        assertEquals(301, ReleaseVersion.build(OLD_NAME, b));
        assertEquals("2.6", ReleaseVersion.marketing(b));
        assertEquals("Nova atualização disponível.", offered(b, 300, "2.6"));
        // o mesmo build já instalado: nada a oferecer
        assertNull(offered(b, 301, "2.6"));
    }

    @Test public void displayedOneZeroHigherBuildIsOffered() {
        String b = body("1.0", 302);
        assertEquals(302, ReleaseVersion.build(OLD_NAME, b)); // "Versão 1.0" não é o formato antigo 1.0.N
        assertEquals("1.0", ReleaseVersion.marketing(b));
        // de 2.6 para 1.0: oferece e mostra "Versão 1.0"
        assertEquals("Versão 1.0 disponível.", offered(b, 301, "2.6"));
        // já na 1.0 e build maior: texto sem número
        assertEquals("Nova atualização disponível.", offered(b, 301, "1.0"));
        assertNull(offered(b, 302, "1.0"));
    }

    @Test public void versionOneZeroIsNotTheOldBuildFormat() {
        // sem marcador: "Versão 1.0" não tem build (era confundido com "1.0.N" se o regex fosse solto)
        assertEquals(-1, ReleaseVersion.build(OLD_NAME, "Versão 1.0\nBaixe o FramePlay.apk"));
        assertEquals("1.0", ReleaseVersion.marketing("Versão 1.0\nBaixe o FramePlay.apk"));
        // o formato antigo continua a dar o build
        assertEquals(110, ReleaseVersion.build(OLD_NAME, "Versão 1.0.110 teste"));
        assertEquals("1.0.110", ReleaseVersion.marketing("Versão 1.0.110 teste"));
        // com marcador, o marcador manda
        assertEquals(5, ReleaseVersion.build("FramePlay para TV", "Versão 1.0 — x\n<!-- build 1.0.5 -->"));
        // build de vários dígitos depois de 1.0
        assertEquals(1234, ReleaseVersion.build(OLD_NAME, body("1.0", 1234)));
    }

    @Test public void oldInstalledAppsStillSeeNewBuildWhenVersionIsOneZero() {
        // o regex EXATO dos apps antigos (1\.0\.(\d+) sobre name + body) com "Versão 1.0" + marcador
        String text = OLD_NAME + " " + body("1.0", 302);
        Matcher m = Pattern.compile("1\\.0\\.(\\d+)").matcher(text);
        assertTrue(m.find());
        assertEquals(302, Long.parseLong(m.group(1)));
    }

    @Test public void offerTextReadsWell() {
        assertEquals("Nova atualização disponível.", ReleaseVersion.offerText("2.6", "2.6"));
        assertEquals("Nova atualização disponível.", ReleaseVersion.offerText(null, "2.6"));
        assertEquals("Nova atualização disponível.", ReleaseVersion.offerText("", "2.6"));
        assertEquals("Versão 1.0 disponível.", ReleaseVersion.offerText("1.0", "2.6"));
        assertEquals("Versão 2.6 disponível.", ReleaseVersion.offerText("2.6", "1.0.110"));
    }

    /**
     * Cada aparelho só vê a SUA release: uma mudança só da TV publica só a release "tv" (build novo) e deixa a "android" como estava, e o
     * telemóvel, que compara o build da release "android" com o seu, não tem nada para atualizar (e vice-versa).
     */
    @Test public void cadaAparelhoSoVeASuaRelease() {
        String android = "Versão 2.6\n<!-- build 1.0.137 -->\n<!-- src " + "a".repeat(40) + " -->\nBaixe o FramePlay.apk";
        String tvAntes = "Versão 2.6\n<!-- build 1.0.137 -->\n<!-- src " + "a".repeat(40) + " -->\nApp da TV";
        String tvDepois = "Versão 2.6\n<!-- build 1.0.140 -->\n<!-- src " + "b".repeat(40) + " -->\nApp da TV";
        long telemovelInstalado = 137, tvInstalada = 137;
        // depois de uma publicação só da TV
        assertTrue(ReleaseVersion.build("FramePlay para TV", tvDepois) > tvInstalada);                       // a TV avisa
        assertTrue(ReleaseVersion.build("FramePlay para Android", android) <= telemovelInstalado);           // o telemóvel não
        // o marcador src não atrapalha a leitura do build
        assertEquals(137, ReleaseVersion.build("FramePlay para TV", tvAntes));
        assertEquals("2.6", ReleaseVersion.marketing(tvDepois));
        // as apps já instaladas (regex 1\.0\.(\d+) no primeiro 1.0.N do texto) leem o mesmo número
        Matcher m = Pattern.compile("1\\.0\\.(\\d+)").matcher("FramePlay para TV " + tvDepois);
        assertTrue(m.find());
        assertEquals(140, Long.parseLong(m.group(1)));
    }
}
