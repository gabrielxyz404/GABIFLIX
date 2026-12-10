package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;


import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

/** Vários addons de legendas (flag desligada): junção, deduplicação, máximo de 5 PT, PT-PT primeiro, origem por nome, IA à parte, addons da conta com chave (scrub) e prazo curto, com servidores de addon falsos. */
public class SubtitleAddonsTest {
    private static byte[] json(String... items) { return ("{\"subtitles\":[" + String.join(",", items) + "]}").getBytes(StandardCharsets.UTF_8); }

    private static String sub(String url, String lang, String m, String rel) {
        return "{\"url\":\"" + url + "\",\"lang\":\"" + lang + "\",\"m\":\"" + m + "\",\"subtitleFileName\":\"" + rel + "\"}";
    }

    private static SubtitleAddons.Addon ad(String name, String base, boolean account, boolean ai) { return new SubtitleAddons.Addon(name, base, account, ai); }

    private static List<SubtitleAddons.Addon> two() { return Arrays.asList(SubtitleAddons.OS_V3, SubtitleAddons.OS_PRO); }

    @Test public void flagDesligadaPorOmissao() {
        assertFalse(SubtitleAddons.ENABLED);
        assertFalse(SubtitleAddons.enabled());
        assertEquals("OpenSubtitles", SubtitleAddons.included().get(0).name);
        assertEquals("TugaSubs", SubtitleAddons.included().get(1).name);
    }

    @Test public void deduplicaPeloEnderecoESemParametros() {
        SubtitleSync.SearchResult a = SubtitleSync.parse(json(sub("https://dl.example/a/1.srt?x=1", "por", "i", "Film.1950.DVDRip.srt")), "Film.1950.DVDRip.mkv");
        SubtitleSync.SearchResult b = SubtitleSync.parse(json(sub("https://dl.example/a/1.srt?x=2", "por", "i", "Film.1950.DVDRip.srt"), sub("https://pro.example/b/2.srt", "pob", "i", "Film.1950.BluRay.srt")), "Film.1950.DVDRip.mkv");
        SubtitleSync.SearchResult m = SubtitleAddons.merge(Arrays.asList(a, b), two(), "Film.1950.DVDRip.mkv");
        assertEquals(2, m.pt.size());
        assertEquals("a origem é o NOME do addon", "OpenSubtitles", m.pt.get(0).origin);
        assertEquals("OpenSubtitles PRO", m.pt.get(1).origin);
    }

    @Test public void maximoDeCincoPtNoTotalComPtPtPrimeiroEmEmpate() {
        ArrayList<String> v3 = new ArrayList<>(), pro = new ArrayList<>();
        for (int i = 0; i < 4; i++) v3.add(sub("https://v3/" + i + ".srt", "pob", "i", "BR.release." + i + ".srt"));
        for (int i = 0; i < 4; i++) pro.add(sub("https://pro/" + i + ".srt", i == 3 ? "por" : "pob", "i", "Outra.release." + i + ".srt"));
        SubtitleSync.SearchResult m = SubtitleAddons.merge(Arrays.asList(SubtitleSync.parse(json(v3.toArray(new String[0])), null), SubtitleSync.parse(json(pro.toArray(new String[0])), null)), two(), null);
        assertEquals(SubtitlePre.MAX_PT, m.pt.size());
        assertEquals("a PT-PT do 2.º addon entra à frente das PT-BR em empate", "https://pro/3.srt", m.pt.get(0).url);
    }

    @Test public void aDoHashDeQualquerAddonVemPrimeiro() {
        SubtitleSync.SearchResult a = SubtitleSync.parse(json(sub("https://v3/1.srt", "por", "i", "x.release.1.srt")), null);
        SubtitleSync.SearchResult b = SubtitleSync.parse(json(sub("https://pro/9.srt", "pob", "h", "y.release.9.srt")), null);
        SubtitleSync.SearchResult m = SubtitleAddons.merge(Arrays.asList(a, b), two(), null);
        assertTrue(m.pt.get(0).hashMatch);
        assertEquals("OpenSubtitles PRO", m.pt.get(0).origin);
    }

    @Test public void umAddonSemRespostaNaoEstragaOOutro() {
        SubtitleSync.SearchResult a = SubtitleSync.parse(json(sub("https://v3/1.srt", "por", "i", "x.release.1.srt")), null);
        SubtitleSync.SearchResult m = SubtitleAddons.merge(Arrays.asList(a, new SubtitleSync.SearchResult()), two(), null);
        assertTrue(m.ok);
        assertEquals(1, m.pt.size());
    }

    @Test public void iaFicaAPartePorLinguaEFiltraOutrasLinguas() {
        // o addon da conta devolve inglês + PT; o parse manda o inglês para as referências, que os addons da conta NÃO fornecem
        SubtitleSync.SearchResult v3 = SubtitleSync.parse(json(sub("https://v3/1.srt", "por", "i", "x.release.1.srt")), null);
        SubtitleSync.SearchResult auto = SubtitleSync.parse(json(sub("https://auto.example/KEY/en.srt", "eng", "h", "en.release.srt"), sub("https://auto.example/KEY/pt.srt", "por", "i", "Traduzida.release.srt")), null);
        SubtitleAddons.Addon aa = ad("Auto-Subs", "https://auto.example/KEY", true, true);
        SubtitleSync.SearchResult m = SubtitleAddons.merge(Arrays.asList(v3, auto), Arrays.asList(SubtitleAddons.OS_V3, aa), null);
        assertEquals("a PT por IA não entra no lote humano", 1, m.pt.size());
        assertEquals(1, m.ai.size());
        assertEquals("Auto-Subs", m.ai.get(0).origin);
        assertTrue("o inglês de um addon da conta não serve de referência", m.refs.isEmpty());
    }

    @Test public void regraDoUltimoRecurso() {
        assertTrue(SubtitleAddons.aiAllowed(false, false));   // nenhuma PT humana
        assertTrue(SubtitleAddons.aiAllowed(true, true));     // há PT mas o motor recusou todas
        assertFalse(SubtitleAddons.aiAllowed(true, false));   // nunca substitui uma PT utilizável
    }

    @Test public void contaDetetaIAeNaoRepeteOsIncluidos() {
        String j = "[{\"n\":\"Auto-Subs\",\"b\":\"https://auto.example/SEGREDOLONGODACHAVE123/\"},{\"n\":\"Outro\",\"b\":\"https://outro.example\"},{\"n\":\"TugaSubs\",\"b\":\"https://tugasubs.pt-pt.workers.dev\"}]";
        List<SubtitleAddons.Addon> l = SubtitleAddons.accountAddons(j);
        assertEquals("o TugaSubs já está incluído: não repete", 2, l.size());
        assertTrue(l.get(0).ai);
        assertFalse(l.get(1).ai);
        assertTrue(l.get(0).account);
    }

    @Test public void scrubTiraEnderecosEChavesDosAddonsDaConta() {
        SubtitleAddons.accountAddons("[{\"n\":\"Auto-Subs\",\"b\":\"https://auto.example/SEGREDOLONGODACHAVE123\"}]");
        String linha = "erro em https://auto.example/SEGREDOLONGODACHAVE123/subtitles/movie/tt1.json e noutro https://v3.example/x.json; chave SEGREDOLONGODACHAVE123";
        String limpa = SubtitleAddons.scrub(linha);
        assertFalse(limpa, limpa.contains("SEGREDOLONGODACHAVE123"));
        assertFalse(limpa, limpa.contains("auto.example"));
        assertTrue("os outros endereços ficam", limpa.contains("https://v3.example/x.json"));
        assertEquals("idempotente", limpa, SubtitleAddons.scrub(limpa));
    }

    /** servidor HTTP minimo (java.net, sem com.sun: o android.jar das provas JVM nao o tem): responde a tudo com o corpo JSON, apos o atraso */
    static final class Srv {
        final java.net.ServerSocket ss;
        Srv(String body, long delayMs) throws Exception {
            ss = new java.net.ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1"));
            Thread t = new Thread(() -> {
                while (!ss.isClosed()) {
                    try {
                        final java.net.Socket c = ss.accept();
                        Thread h = new Thread(() -> {
                            try (java.net.Socket cc = c) {
                                java.io.InputStream in = cc.getInputStream();
                                byte[] buf = new byte[4096]; int n = 0, k;
                                while (n < buf.length && (k = in.read(buf, n, buf.length - n)) > 0) { n += k; if (new String(buf, 0, n, StandardCharsets.ISO_8859_1).contains("\r\n\r\n")) break; }
                                try { Thread.sleep(delayMs); } catch (InterruptedException ignored) {}
                                byte[] b = body.getBytes(StandardCharsets.UTF_8);
                                String head = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n";
                                java.io.OutputStream o = cc.getOutputStream();
                                o.write(head.getBytes(StandardCharsets.ISO_8859_1)); o.write(b); o.flush();
                            } catch (Exception ignored) {}
                        });
                        h.setDaemon(true); h.start();
                    } catch (Exception e) { return; }
                }
            });
            t.setDaemon(true); t.start();
        }
        int port() { return ss.getLocalPort(); }
        void stop() { try { ss.close(); } catch (Exception ignored) {} }
    }

    private static Srv addon(String body, long delayMs) throws Exception { return new Srv(body, delayMs); }

    @Test public void emParaleloComPrazoCurtoUmAddonLentoNaoSegraANinguem() throws Exception {
        Srv v3 = addon(new String(json(sub("http://x/v3.srt", "por", "i", "a.release.v3.srt")), StandardCharsets.UTF_8), 50);
        Srv lento = addon(new String(json(sub("http://x/lento.srt", "por", "i", "a.release.lento.srt")), StandardCharsets.UTF_8), 4000);
        Srv conta = addon(new String(json(sub("http://x/conta.srt", "pob", "i", "a.release.conta.srt"), sub("http://x/en.srt", "eng", "h", "en.srt")), StandardCharsets.UTF_8), 50);
        try {
            List<SubtitleAddons.Addon> as = Arrays.asList(
                    ad("Principal", "http://127.0.0.1:" + v3.port(), false, false),
                    ad("Lento", "http://127.0.0.1:" + lento.port(), true, false),
                    ad("Conta", "http://127.0.0.1:" + conta.port(), true, false));
            SubtitleAddons.Fetch fetch = (a, primary, type, id, extras, name, ms) -> SubtitleSync.searchShort(a.base, type, id, extras, name, primary ? 8000 : ms);
            long t0 = System.currentTimeMillis();
            SubtitleSync.SearchResult r = SubtitleAddons.searchAll(as, "movie", "tt0000001", "videoHash=0123456789abcdef&videoSize=1&filename=a.mkv", "a.mkv", 1500, fetch);
            long dt = System.currentTimeMillis() - t0;
            assertTrue("o prazo curto corta o lento (" + dt + " ms)", dt < 3000);
            assertEquals(2, r.pt.size());
            assertEquals("Principal", r.pt.get(0).origin);
            assertEquals("Conta", r.pt.get(1).origin);
            assertTrue(r.note, r.note.contains("Lento=0 PT/0 (tempo esgotado)"));
            assertFalse("o registo só tem nomes, nunca endereços", r.note.contains("127.0.0.1"));
        } finally { v3.stop(); lento.stop(); conta.stop(); }
    }

    @Test public void comAFlagLigadaUmEnderecoDeTesteNuncaVaiAosOutros() {
        SubtitleAddons.testOverride = Boolean.TRUE;
        try {
            SubtitleSync.SearchResult r = SubtitleAddons.search("http://127.0.0.1:9", "movie", "tt0000001", "", null, null);
            assertEquals("", r.note);   // sem addons da conta: só o endereço de teste
        } finally { SubtitleAddons.testOverride = null; }
    }

    @Test public void activeComFlagDesligadaSoOPrincipal_eAContaEntraSempre() {
        assertEquals(1, SubtitleAddons.active().size());
        assertEquals("OpenSubtitles", SubtitleAddons.active().get(0).name);
        SubtitleAddons.testOverride = Boolean.TRUE;
        try { assertEquals(3, SubtitleAddons.active().size()); } finally { SubtitleAddons.testOverride = null; }
        java.util.List<SubtitleAddons.Addon> acc = SubtitleAddons.accountAddons("[{\"n\":\"Conta X\",\"b\":\"http://127.0.0.1:9/chavechavechave123\"}]");
        assertEquals(1, acc.size());
        assertTrue(acc.get(0).account);
    }
}
