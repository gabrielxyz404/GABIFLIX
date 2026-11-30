package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.sun.net.httpserver.HttpServer;

import java.net.InetSocketAddress;
import java.net.ServerSocket;

import org.junit.Test;

public class LinkProbeTest {
    private static HttpServer server(int code) throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/", ex -> { ex.sendResponseHeaders(code, -1); ex.close(); });
        s.start();
        return s;
    }

    private static String url(HttpServer s) { return "http://127.0.0.1:" + s.getAddress().getPort() + "/v.mp4"; }

    @Test public void classifyByStatus() {
        assertEquals("HTTP 403", LinkProbe.classify(403));
        assertEquals("HTTP 404", LinkProbe.classify(404));
        assertEquals("HTTP 503", LinkProbe.classify(503));
        assertNull(LinkProbe.classify(429));   // limite de pedidos: não é link morto
        assertNull(LinkProbe.classify(206));
        assertNull(LinkProbe.classify(200));
    }

    @Test public void forbiddenIsDead() throws Exception {
        HttpServer s = server(403);
        try { StringBuilder why = new StringBuilder(); assertEquals(LinkProbe.R.DEAD, LinkProbe.check(url(s), 2000, why)); assertEquals("HTTP 403", why.toString()); }
        finally { s.stop(0); }
    }

    @Test public void partialContentIsAlive() throws Exception {
        HttpServer s = server(206);
        try { assertEquals(LinkProbe.R.ALIVE, LinkProbe.check(url(s), 2000, null)); } finally { s.stop(0); }
    }

    @Test public void refusedConnectionIsDead() throws Exception {
        int port; try (ServerSocket ss = new ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))) { port = ss.getLocalPort(); }
        assertEquals(LinkProbe.R.DEAD, LinkProbe.check("http://127.0.0.1:" + port + "/v.mp4", 2000, null));
    }

    /** servidor que aceita e nunca responde (pendurado/apagão): NÃO é morto, fica a escada de recuperação de sempre */
    @Test public void hangingServerIsUnknown() throws Exception {
        try (ServerSocket ss = new ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1"))) {
            long t0 = System.currentTimeMillis();
            assertEquals(LinkProbe.R.UNKNOWN, LinkProbe.check("http://127.0.0.1:" + ss.getLocalPort() + "/v.mp4", 600, null));
            assert System.currentTimeMillis() - t0 < 5000;
        }
    }

    @Test public void notHttpIsUnknown() {
        assertEquals(LinkProbe.R.UNKNOWN, LinkProbe.check("file:///x", 500, null));
        assertEquals(LinkProbe.R.UNKNOWN, LinkProbe.check(null, 500, null));
    }
}
