package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

/** Download de legendas/buscas: uma nova tentativa para falhas passageiras e prazo total (servidor que pinga bytes não prende a thread). */
public class HttpFetchTest {
    /** servidor HTTP mínimo: cada ligação lê o pedido e chama o tratador com o número do pedido (1, 2, ...) */
    private interface Handler { void on(int n, OutputStream out) throws Exception; }

    private ServerSocket ss;
    private String url;
    private final AtomicInteger hits = new AtomicInteger();

    private void serve(Handler h) throws IOException {
        ss = new ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1"));
        url = "http://127.0.0.1:" + ss.getLocalPort() + "/a";
        Thread t = new Thread(() -> {
            while (!ss.isClosed()) {
                try {
                    final Socket s = ss.accept();
                    final int n = hits.incrementAndGet();
                    new Thread(() -> {
                        try {
                            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.ISO_8859_1));
                            String ln;
                            while ((ln = r.readLine()) != null && !ln.isEmpty()) { /* cabeçalhos */ }
                            h.on(n, s.getOutputStream());
                        } catch (Exception ignored) {
                        } finally { try { s.close(); } catch (IOException ignored) {} }
                    }).start();
                } catch (IOException e) { return; }
            }
        });
        t.setDaemon(true);
        t.start();
    }

    @After public void down() throws IOException { if (ss != null) ss.close(); }

    private static void reply(OutputStream o, int code, byte[] body) throws IOException {
        o.write(("HTTP/1.1 " + code + " X\r\nContent-Length: " + body.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
        o.write(body);
        o.flush();
    }

    @Test public void okFirstTime() throws Exception {
        serve((n, o) -> reply(o, 200, "olá".getBytes("UTF-8")));
        assertArrayEquals("olá".getBytes("UTF-8"), HttpFetch.get(url, 2000, 2000, 5000));
        assertEquals(1, hits.get());
    }

    @Test public void retriesOnceAfter503() throws Exception {
        serve((n, o) -> { if (n == 1) reply(o, 503, new byte[0]); else reply(o, 200, "ok".getBytes()); });
        assertArrayEquals("ok".getBytes(), HttpFetch.get(url, 2000, 2000, 5000));
        assertEquals(2, hits.get());
    }

    @Test public void retriesOnceAfterConnectionCutMidBody() throws Exception {
        serve((n, o) -> {
            if (n == 1) { o.write("HTTP/1.1 200 OK\r\nContent-Length: 1000\r\nConnection: close\r\n\r\n".getBytes()); o.write(new byte[10]); o.flush(); }   // fecha com 10 de 1000 bytes
            else reply(o, 200, "inteiro".getBytes());
        });
        assertArrayEquals("inteiro".getBytes(), HttpFetch.get(url, 2000, 2000, 5000));
        assertEquals(2, hits.get());
    }

    @Test public void retriesOnceAfterReadTimeout() throws Exception {
        serve((n, o) -> { if (n == 1) Thread.sleep(1500); else reply(o, 200, "ok".getBytes()); });
        assertArrayEquals("ok".getBytes(), HttpFetch.get(url, 500, 500, 5000));
        assertEquals(2, hits.get());
    }

    @Test public void notFoundIsNotRetried() throws Exception {
        serve((n, o) -> reply(o, 404, new byte[0]));
        assertNull(HttpFetch.get(url, 2000, 2000, 5000));
        assertEquals(1, hits.get());
    }

    @Test public void failsAfterTwoAttempts() throws Exception {
        serve((n, o) -> reply(o, 500, new byte[0]));
        try { HttpFetch.get(url, 2000, 2000, 5000); fail("devia falhar"); } catch (IOException expected) {}
        assertEquals(2, hits.get());
    }

    @Test public void totalDeadlineStopsADrippingServer() throws Exception {
        // pinga um byte a cada 200 ms (nenhuma leitura passa do tempo-limite de leitura): o prazo TOTAL é que corta
        serve((n, o) -> {
            o.write("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n".getBytes());
            for (int i = 0; i < 100; i++) { o.write('x'); o.flush(); Thread.sleep(200); }
        });
        long t0 = System.nanoTime();
        try { HttpFetch.get(url, 2000, 2000, 1500); fail("devia estourar o prazo"); } catch (IOException expected) {}
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertTrue("levou " + ms + " ms", ms < 3500);
    }
}
