package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** a limpeza que TODO relatório de erros recebe antes de sair do aparelho (ver ReportSanitizer; o Mac tem o teste paralelo em mac/tests/sanitizer) */
public class ReportSanitizerTest {
    // valores falsos, com o formato dos reais
    private static final String RD_KEY = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789ABCDEFGHIJKLMNOP";   // 52 caracteres, como a chave do Real-Debrid
    private static final String AUTHKEY = "3f9a1c7e5b2d48a0c6e1f7d93b5a2c8e4d6f1a07";               // authKey do serviço de origem

    private static void gone(String out, String... secrets) {
        for (String s : secrets) assertFalse("ficou: " + s + " em: " + out, out.contains(s));
    }

    @Test public void urlWithQueryTokenIsRemovedWhole() {
        String out = ReportSanitizer.clean("falhou https://real-debrid.com/d/" + RD_KEY + "?api_key=" + RD_KEY + "&u=bob@x.com ao abrir");
        assertEquals("falhou <url> ao abrir", out);
    }

    @Test public void streamUrlWithUserinfoAndPath() {
        String out = ReportSanitizer.clean("GET http://user:p4ss@192.168.1.20:11470/stream/abc/Filme.2024.1080p.mkv?x=1");
        assertEquals("GET <url>", out);
    }

    @Test public void schemelessUrlAndMagnet() {
        String out = ReportSanitizer.clean("a api.real-debrid.com/rest/1.0/unrestrict/link?auth_token=" + RD_KEY + " e magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567&dn=Filme");
        assertEquals("a <url> e <url>", out);
    }

    @Test public void debridKeysInKeyValueAndJson() {
        String out = ReportSanitizer.clean("config realdebrid=" + RD_KEY + "|sort=quality; {\"apiKey\":\"" + RD_KEY + "\",\"alldebrid\": \"Zz9yX8wV7uT6sR5qP4oN\"}");
        gone(out, RD_KEY, "Zz9yX8wV7uT6sR5qP4oN");
        assertTrue(out, out.contains("realdebrid=<segredo>"));
        assertTrue(out, out.contains("sort=quality"));
    }

    @Test public void stremioAuthKey() {
        String out = ReportSanitizer.clean("addCollectionGet authKey=" + AUTHKEY + " {\"authKey\":\"" + AUTHKEY + "\",\"type\":\"Auth\"} sessão " + AUTHKEY);
        gone(out, AUTHKEY);
        assertTrue(out, out.contains("\"type\":\"Auth\""));
    }

    @Test public void authorizationHeaders() {
        String out = ReportSanitizer.clean("Authorization: Bearer abcDEF123456.ghi_JKL-789 \nauthorization=Basic dXNlcjpwYXNz\nX: Bearer 1234567890abcdef");
        gone(out, "abcDEF123456", "dXNlcjpwYXNz", "1234567890abcdef");
    }

    @Test public void emailsIpsAndMacs() {
        String out = ReportSanitizer.clean("conta gabi.silva+tv@exemplo.com.br ligou de 203.0.113.77 e 10.0.2.2 e fe80::1ff:fe23:4567:890a e 2001:db8:0:0:0:0:2:1 mac 3c:5a:b4:0e:12:9f");
        gone(out, "gabi.silva", "203.0.113.77", "10.0.2.2", "fe80::1ff", "2001:db8", "3c:5a:b4");
        assertTrue(out, out.contains("<email>") && out.contains("<ip>") && out.contains("<mac>"));
    }

    @Test public void homePathsAndFileNames() {
        String out = ReportSanitizer.clean("abrir /Users/gabriela/Movies/Minha.Serie.S01E02.mkv e /home/gabi/legenda.pt.srt em C:\\Users\\Gabi Silva\\x e /storage/1A2B-3C4D/Download/a.mp4 mas /storage/emulated/0/Android");
        gone(out, "gabriela", "Minha.Serie", "/home/gabi/", "legenda.pt", "1A2B-3C4D", "a.mp4");
        assertTrue(out, out.contains("/storage/emulated/0/Android"));
        assertTrue(out, out.contains("<arquivo>"));
    }

    @Test public void longTokensWithoutAKey() {
        String out = ReportSanitizer.clean("sid " + RD_KEY + " uuid 123e4567-e89b-12d3-a456-426614174000 hex 0123456789abcdef0123456789abcdef0123");
        gone(out, RD_KEY, "123e4567-e89b", "0123456789abcdef0123");
    }

    @Test public void usefulDiagnosticTextSurvives() {
        String in = "FramePlay 2.3 (build 412) | CRASH_JAVA | processo main\n"
                + "Aparelho: samsung SM-S942B | Android 16 (API 36) | RAM 11264 MB, livre 5321 MB | tv=false\n"
                + "ABI: arm64-v8a,armeabi-v7a\n"
                + "Thread: main\nExceção: java.lang.IllegalStateException: queda de teste (Java)\n\nRasto:\n"
                + "java.lang.IllegalStateException: queda de teste (Java)\n"
                + "\tat io.github.gabrielxyz404.gabiflix.CrashReporter.lambda$testHook$1(CrashReporter.java:402)\n"
                + "\tat android.os.Handler.handleCallback(Handler.java:958)\n"
                + "\tat android.os.Looper.loop(Looper.java:205)\n"
                + "11-29 12:34:56.789  1234  5678 W libc    : Fatal signal 6 (SIGABRT), code -1 in tid 5678 (gf-vad)\n"
                + "pss=212MB java=48/512MB nativo=90MB livre=2310MB poucaMemoria=false\n"
                + "ComponentInfo{io.github.gabrielxyz404.gabiflix/io.github.gabrielxyz404.gabiflix.PlayerActivity}\n"
                + "escala=1.042710 deslocamento_ms=-340 z=7.3 fluxo=https duracao_s=5532\n";
        assertEquals(in, ReportSanitizer.clean(in));
    }

    @Test public void idempotentAndNullSafe() {
        String in = "https://x.com/a?token=" + RD_KEY + " bob@x.com 8.8.8.8 apiKey=" + RD_KEY + " /Users/ana/f.mkv";
        String once = ReportSanitizer.clean(in);
        assertEquals(once, ReportSanitizer.clean(once));
        assertEquals("", ReportSanitizer.clean(null));
        assertEquals("", ReportSanitizer.clean(""));
    }

    /** os mesmos casos que o teste do Mac (tools/relatorios/sanitizar-casos.tsv): as duas implementações têm de dar exatamente o mesmo resultado */
    @Test public void sharedCasesWithMac() throws Exception {
        java.io.File f = new java.io.File("../../tools/relatorios/sanitizar-casos.tsv");
        if (!f.exists()) f = new java.io.File("tools/relatorios/sanitizar-casos.tsv");
        assertTrue("falta " + f.getAbsolutePath(), f.exists());
        int n = 0;
        for (String l : java.nio.file.Files.readAllLines(f.toPath(), java.nio.charset.StandardCharsets.UTF_8)) {
            if (l.isEmpty() || l.startsWith("#")) continue;
            String[] p = l.split("\t", -1);
            assertEquals("caso: " + p[0], p[1], ReportSanitizer.clean(p[0]));
            n++;
        }
        assertTrue("poucos casos: " + n, n >= 15);
    }

    /** o corpo que o relatório de CRASH e o de logcat montam: tudo o que sai de {@code send} passa por clean() */
    @Test public void crashBodyWithLogcatAndCrumbs() {
        String body = "FramePlay 2.3 (build 412) | CRASH_JAVA | processo main\n\nMigalhas:\n"
                + "12:00:01.100 abrir http://127.0.0.1:11470/hlsv2/" + AUTHKEY + "/master.m3u8?mediaURL=https%3A%2F%2Freal-debrid.com%2Fd%2F" + RD_KEY + "\n"
                + "12:00:02.200 stremio authKey=" + AUTHKEY + "\n"
                + "I/ExoLike( 1234): HTTP 403 for https://download.real-debrid.com/d/" + RD_KEY + "/Filme.mkv\n";
        String out = ReportSanitizer.clean(body);
        gone(out, AUTHKEY, RD_KEY, "real-debrid.com", "Filme.mkv", "11470");
        assertTrue(out, out.contains("CRASH_JAVA"));
    }
}
