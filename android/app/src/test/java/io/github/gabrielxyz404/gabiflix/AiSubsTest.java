package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.*;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Test;

/**
 * Legendas de addons de tradução por IA (ex.: Auto-Subs): a 1.ª resposta é provisória ou lenta, depois vem a .srt. Servidor falso na JVM (sem rede, sem chaves).
 */
public class AiSubsTest {
    static final String KEY = "SEGREDOCHAVE0123456789";

    private ServerSocket ss;
    private final AtomicInteger hits = new AtomicInteger();

    /** n = número do pedido (1, 2, ...); path = caminho pedido */
    interface H { void on(int n, String path, OutputStream out) throws Exception; }

    private String serve(H h) throws Exception {
        ss = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(() -> {
            while (!ss.isClosed()) {
                try {
                    final Socket s = ss.accept();
                    final int n = hits.incrementAndGet();
                    Thread w = new Thread(() -> {
                        try {
                            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.ISO_8859_1));
                            String first = r.readLine(), ln;
                            while ((ln = r.readLine()) != null && !ln.isEmpty()) { /* cabeçalhos */ }
                            String path = first == null ? "" : first.split(" ")[1];
                            h.on(n, path, s.getOutputStream());
                        } catch (Exception ignored) {
                        } finally { try { s.close(); } catch (IOException ignored) {} }
                    });
                    w.setDaemon(true);
                    w.start();
                } catch (IOException e) { return; }
            }
        });
        t.setDaemon(true);
        t.start();
        return "http://127.0.0.1:" + ss.getLocalPort() + "/" + KEY + "/sub.srt";
    }

    @After public void down() throws IOException { if (ss != null) ss.close(); }

    static void send(OutputStream o, int code, String body, String... headers) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        StringBuilder h = new StringBuilder("HTTP/1.1 " + code + " X\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n");
        for (String x : headers) h.append(x).append("\r\n");
        o.write(h.append("\r\n").toString().getBytes(StandardCharsets.ISO_8859_1));
        o.write(b);
        o.flush();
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
        String u = serve((n, path, o) -> {
            if (n == 1) send(o, 202, "", "Retry-After: 1");
            else if (n == 2) send(o, 200, PLACEHOLDER);
            else send(o, 200, srt(200));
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
        String u = serve((n, path, o) -> {
            if (n == 1) { Thread.sleep(2500); send(o, 200, srt(100)); }   // o cliente já desistiu desta ligação
            else send(o, 200, srt(100));
        });
        HttpFetch.Patient p = HttpFetch.getPatient(u, 1000, 800, 20_000, AiSubs.READY);
        assertNotNull(p.why, p.body);
        assertEquals(2, p.attempts);
    }

    @Test public void followsRedirectsIncludingRelativeOnes() throws Exception {
        String u = serve((n, path, o) -> {
            if (path.endsWith("/sub.srt")) send(o, 302, "", "Location: /cdn/final.srt");
            else send(o, 200, srt(60));
        });
        HttpFetch.Patient p = AiSubs.fetch(u, 10_000);
        assertNotNull(p.why, p.body);
        assertEquals(1, p.attempts);
    }

    @Test public void serverErrorsAreRetriedButNotFoundGivesUpAtOnce() throws Exception {
        String u = serve((n, path, o) -> { if (n < 3) send(o, 503, "ocupado"); else send(o, 200, srt(80)); });
        assertNotNull(AiSubs.fetch(u, 30_000).body);
        ss.close(); hits.set(0);
        String u2 = serve((n, path, o) -> send(o, 404, "nada"));
        long t0 = System.currentTimeMillis();
        HttpFetch.Patient p = AiSubs.fetch(u2, 30_000);
        assertNull(p.body);
        assertEquals("HTTP 404", p.why);
        assertEquals(1, p.attempts);
        assertTrue(System.currentTimeMillis() - t0 < 3000);
    }

    @Test public void giveUpAtTheDeadlineAndNeverReturnsThePlaceholder() throws Exception {
        String u = serve((n, path, o) -> send(o, 200, PLACEHOLDER));
        long t0 = System.currentTimeMillis();
        HttpFetch.Patient p = AiSubs.fetch(u, 6_000);
        assertNull("o aviso nunca vira legenda", p.body);
        assertTrue(p.attempts >= 2);
        assertTrue("respeita o prazo total", System.currentTimeMillis() - t0 < 9_000);
        assertFalse("o motivo nunca leva o endereço nem a chave", p.why.contains(KEY) || p.why.contains("127.0.0.1"));
    }

    @Test public void plainGetAlsoFollowsHttpRedirects() throws Exception {
        String u = serve((n, path, o) -> {
            if (path.endsWith("/sub.srt")) send(o, 301, "", "Location: /ok.srt");
            else send(o, 200, "ola");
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
