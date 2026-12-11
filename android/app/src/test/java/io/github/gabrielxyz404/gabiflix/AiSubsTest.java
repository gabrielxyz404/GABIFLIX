package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.*;

import com.sun.net.httpserver.HttpServer;

import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Test;

/**
 * Legendas de addons de tradução por IA (ex.: Auto-Subs): a 1.ª resposta é provisória ou lenta, depois vem a .srt. Servidor falso na JVM (sem rede, sem chaves).
 */
public class AiSubsTest {
    static final String KEY = "SEGREDOCHAVE0123456789";

    private HttpServer srv;
    private final AtomicInteger hits = new AtomicInteger();

    @After public void down() { if (srv != null) srv.stop(0); }

    interface H { void on(int n, com.sun.net.httpserver.HttpExchange ex) throws Exception; }

    private String serve(H h) throws Exception {
        srv = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        srv.setExecutor(java.util.concurrent.Executors.newCachedThreadPool(r -> { Thread t = new Thread(r); t.setDaemon(true); return t; }));
        srv.createContext("/", ex -> { try { h.on(hits.incrementAndGet(), ex); } catch (Exception e) { ex.close(); } });
        srv.start();
        return "http://127.0.0.1:" + srv.getAddress().getPort() + "/" + KEY + "/sub.srt";
    }

    static void send(com.sun.net.httpserver.HttpExchange ex, int code, String body) throws Exception {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(code, b.length == 0 ? -1 : b.length);
        if (b.length > 0) try (OutputStream o = ex.getResponseBody()) { o.write(b); }
        ex.close();
    }

    static String srt(int cues) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < cues; i++) {
            int s = 5 + i * 3;
            b.append(i + 1).append('\n').append(String.format("00:%02d:%02d,000 --> 00:%02d:%02d,500\n", s / 60, s % 60, (s + 2) / 60, (s + 2) % 60))
                    .append("Não sei o que você está a dizer, mas é isso que eu quero.\n\n");
        }
        return b.toString();
    }

    static final String PLACEHOLDER = "1\n00:00:01,000 --> 00:00:09,000\nA traduzir a legenda, aguarde um momento...\n\n";

    @Test public void realVersusPlaceholder() {
        assertTrue(AiSubs.isReal(srt(300)));
        assertFalse("aviso de uma fala", AiSubs.isReal(PLACEHOLDER));
        assertFalse("sem texto", AiSubs.isReal(""));
        assertFalse(AiSubs.isReal(null));
        assertTrue("legenda curta verdadeira (sem palavras de aviso) vale", AiSubs.isReal(srt(8)));
        assertFalse("poucas falas com palavras de aviso", AiSubs.isReal(PLACEHOLDER + PLACEHOLDER.replace("1\n", "2\n") + PLACEHOLDER.replace("1\n", "3\n") + PLACEHOLDER.replace("1\n", "4\n")));
    }

    @Test public void waitsThroughProvisional202ThenPlaceholderThenTheRealSrt() throws Exception {
        String u = serve((n, ex) -> {
            if (n == 1) { ex.getResponseHeaders().add("Retry-After", "1"); send(ex, 202, ""); }
            else if (n == 2) send(ex, 200, PLACEHOLDER);
            else send(ex, 200, srt(200));
        });
        long t0 = System.currentTimeMillis();
        HttpFetch.Patient p = AiSubs.fetch(u, 30_000);
        assertNotNull(p.why, p.body);
        assertEquals("ok", p.why);
        assertEquals(3, p.attempts);
        assertTrue(SubtitleText.cueCount(SubtitleText.decode(p.body)) >= 200);
        assertTrue("esperou entre tentativas, sem ficar parado", System.currentTimeMillis() - t0 < 20_000);
    }

    @Test public void slowFirstResponseBeyondTheReadTimeoutIsRetriedUntilTheSrtComes() throws Exception {
        String u = serve((n, ex) -> {
            if (n == 1) { Thread.sleep(2500); send(ex, 200, srt(100)); }   // o cliente já desistiu desta ligação
            else send(ex, 200, srt(100));
        });
        HttpFetch.Patient p = HttpFetch.getPatient(u, 1000, 800, 20_000, AiSubs.READY);
        assertNotNull(p.why, p.body);
        assertEquals(2, p.attempts);
    }

    @Test public void followsRedirectsIncludingRelativeOnes() throws Exception {
        String u = serve((n, ex) -> {
            String path = ex.getRequestURI().getPath();
            if (path.endsWith("/sub.srt")) { ex.getResponseHeaders().add("Location", "/cdn/final.srt"); send(ex, 302, ""); }
            else send(ex, 200, srt(60));
        });
        HttpFetch.Patient p = AiSubs.fetch(u, 10_000);
        assertNotNull(p.why, p.body);
        assertEquals(1, p.attempts);
    }

    @Test public void serverErrorsAreRetriedButNotFoundGivesUpAtOnce() throws Exception {
        String u = serve((n, ex) -> { if (n < 3) send(ex, 503, "ocupado"); else send(ex, 200, srt(80)); });
        assertNotNull(AiSubs.fetch(u, 30_000).body);
        srv.stop(0); hits.set(0);
        String u2 = serve((n, ex) -> send(ex, 404, "nada"));
        long t0 = System.currentTimeMillis();
        HttpFetch.Patient p = AiSubs.fetch(u2, 30_000);
        assertNull(p.body);
        assertEquals("HTTP 404", p.why);
        assertEquals(1, p.attempts);
        assertTrue(System.currentTimeMillis() - t0 < 3000);
    }

    @Test public void giveUpAtTheDeadlineAndNeverReturnsThePlaceholder() throws Exception {
        String u = serve((n, ex) -> send(ex, 200, PLACEHOLDER));
        long t0 = System.currentTimeMillis();
        HttpFetch.Patient p = AiSubs.fetch(u, 6_000);
        assertNull("o aviso nunca vira legenda", p.body);
        assertTrue(p.attempts >= 2);
        assertTrue("respeita o prazo total", System.currentTimeMillis() - t0 < 9_000);
        assertFalse("o motivo nunca leva o endereço nem a chave", p.why.contains(KEY) || p.why.contains("127.0.0.1"));
    }

    @Test public void plainGetAlsoFollowsHttpRedirects() throws Exception {
        String u = serve((n, ex) -> {
            if (ex.getRequestURI().getPath().endsWith("/sub.srt")) { ex.getResponseHeaders().add("Location", "/ok.srt"); send(ex, 301, ""); }
            else send(ex, 200, "ola");
        });
        assertArrayEquals("ola".getBytes(), HttpFetch.get(u, 2000, 2000, 5000));
    }

    @Test public void backoffGrowsAndHonoursRetryAfter() {
        assertTrue(HttpFetch.backoffMs(0, 0) < HttpFetch.backoffMs(2, 0));
        assertTrue(HttpFetch.backoffMs(10, 0) <= 8000);
        assertEquals(5000, HttpFetch.backoffMs(0, 5000));
        assertEquals(15000, HttpFetch.backoffMs(0, 120_000));
    }
}
