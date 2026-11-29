package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.sun.net.httpserver.HttpServer;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;

/** Download de legendas/buscas: uma nova tentativa para falhas passageiras e prazo total (servidor que pinga bytes não prende a thread). */
public class HttpFetchTest {
    private HttpServer srv;
    private String base;

    @Before public void up() throws IOException {
        srv = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        srv.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        srv.start();
        base = "http://127.0.0.1:" + srv.getAddress().getPort();
    }

    @After public void down() { srv.stop(0); }

    private static void send(com.sun.net.httpserver.HttpExchange x, int code, byte[] body) throws IOException {
        x.sendResponseHeaders(code, body.length == 0 ? -1 : body.length);
        if (body.length > 0) x.getResponseBody().write(body);
        x.close();
    }

    @Test public void okFirstTime() throws Exception {
        srv.createContext("/a", x -> send(x, 200, "olá".getBytes("UTF-8")));
        assertArrayEquals("olá".getBytes("UTF-8"), HttpFetch.get(base + "/a", 2000, 2000, 5000));
    }

    @Test public void retriesOnceAfter503() throws Exception {
        AtomicInteger n = new AtomicInteger();
        srv.createContext("/a", x -> { if (n.incrementAndGet() == 1) send(x, 503, new byte[0]); else send(x, 200, "ok".getBytes()); });
        assertArrayEquals("ok".getBytes(), HttpFetch.get(base + "/a", 2000, 2000, 5000));
        assertEquals(2, n.get());
    }

    @Test public void retriesOnceAfterConnectionCutMidBody() throws Exception {
        AtomicInteger n = new AtomicInteger();
        srv.createContext("/a", x -> {
            if (n.incrementAndGet() == 1) { x.sendResponseHeaders(200, 1000); x.getResponseBody().write(new byte[10]); x.getResponseBody().flush(); x.getHttpContext(); x.close(); }
            else send(x, 200, "inteiro".getBytes());
        });
        assertArrayEquals("inteiro".getBytes(), HttpFetch.get(base + "/a", 2000, 2000, 5000));
        assertEquals(2, n.get());
    }

    @Test public void retriesOnceAfterReadTimeout() throws Exception {
        AtomicInteger n = new AtomicInteger();
        srv.createContext("/a", x -> { if (n.incrementAndGet() == 1) { try { Thread.sleep(1500); } catch (InterruptedException ignored) {} x.close(); } else send(x, 200, "ok".getBytes()); });
        assertArrayEquals("ok".getBytes(), HttpFetch.get(base + "/a", 500, 500, 5000));
        assertEquals(2, n.get());
    }

    @Test public void notFoundIsNotRetried() throws Exception {
        AtomicInteger n = new AtomicInteger();
        srv.createContext("/a", x -> { n.incrementAndGet(); send(x, 404, new byte[0]); });
        assertNull(HttpFetch.get(base + "/a", 2000, 2000, 5000));
        assertEquals(1, n.get());
    }

    @Test public void failsAfterTwoAttempts() {
        AtomicInteger n = new AtomicInteger();
        srv.createContext("/a", x -> { n.incrementAndGet(); send(x, 500, new byte[0]); });
        try { HttpFetch.get(base + "/a", 2000, 2000, 5000); fail("devia falhar"); } catch (IOException expected) {}
        assertEquals(2, n.get());
    }

    @Test public void totalDeadlineStopsADrippingServer() throws Exception {
        // pinga um byte a cada 200 ms (nenhuma leitura passa do tempo-limite de leitura): o prazo TOTAL é que corta
        srv.createContext("/a", x -> {
            x.sendResponseHeaders(200, 0);
            try { for (int i = 0; i < 100; i++) { x.getResponseBody().write('x'); x.getResponseBody().flush(); Thread.sleep(200); } } catch (Exception ignored) {}
            x.close();
        });
        long t0 = System.nanoTime();
        try { HttpFetch.get(base + "/a", 2000, 2000, 1500); fail("devia estourar o prazo"); } catch (IOException expected) {}
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertTrue("levou " + ms + " ms", ms < 3500);
    }
}
