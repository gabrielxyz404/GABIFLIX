package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.net.InetSocketAddress;
import java.net.ServerSocket;

import org.junit.Test;

public class DeadLinkProbeTest {
    /** servidor HTTP mínimo em socket: responde sempre com o código dado e fecha (sem com.sun.net, que o classpath dos testes do Android não tem) */
    private static ServerSocket server(final int code) throws Exception {
        final ServerSocket ss = new ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(() -> {
            try {
                while (true) {
                    java.net.Socket c = ss.accept();
                    try {
                        java.io.InputStream in = c.getInputStream();
                        byte[] buf = new byte[4096];
                        in.read(buf);
                        c.getOutputStream().write(("HTTP/1.1 " + code + " X\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").getBytes());
                        c.getOutputStream().flush();
                    } catch (Exception ignored) {}
                    c.close();
                }
            } catch (Exception ignored) {}
        });
        t.setDaemon(true);
        t.start();
        return ss;
    }

    private static String url(ServerSocket s) { return "http://127.0.0.1:" + s.getLocalPort() + "/v.mp4"; }

    @Test public void classifyByStatus() {
        assertEquals("HTTP 403", DeadLinkProbe.classify(403));
        assertEquals("HTTP 404", DeadLinkProbe.classify(404));
        assertEquals("HTTP 503", DeadLinkProbe.classify(503));
        assertNull(DeadLinkProbe.classify(429));   // limite de pedidos: não é link morto
        assertNull(DeadLinkProbe.classify(206));
        assertNull(DeadLinkProbe.classify(200));
    }

    @Test public void forbiddenIsDead() throws Exception {
        ServerSocket s = server(403);
        try { StringBuilder why = new StringBuilder(); assertEquals(DeadLinkProbe.R.DEAD, DeadLinkProbe.check(url(s), 2000, why)); assertEquals("HTTP 403", why.toString()); }
        finally { s.close(); }
    }

    @Test public void partialContentIsAlive() throws Exception {
        ServerSocket s = server(206);
        try { assertEquals(DeadLinkProbe.R.ALIVE, DeadLinkProbe.check(url(s), 2000, null)); } finally { s.close(); }
    }

    @Test public void refusedConnectionIsDead() throws Exception {
        int port; try (ServerSocket ss = new ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))) { port = ss.getLocalPort(); }
        assertEquals(DeadLinkProbe.R.DEAD, DeadLinkProbe.check("http://127.0.0.1:" + port + "/v.mp4", 2000, null));
    }

    /** servidor que aceita e nunca responde (pendurado/apagão): NÃO é morto, fica a escada de recuperação de sempre */
    @Test public void hangingServerIsUnknown() throws Exception {
        try (ServerSocket ss = new ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1"))) {
            long t0 = System.currentTimeMillis();
            assertEquals(DeadLinkProbe.R.UNKNOWN, DeadLinkProbe.check("http://127.0.0.1:" + ss.getLocalPort() + "/v.mp4", 600, null));
            assert System.currentTimeMillis() - t0 < 5000;
        }
    }

    @Test public void notHttpIsUnknown() {
        assertEquals(DeadLinkProbe.R.UNKNOWN, DeadLinkProbe.check("file:///x", 500, null));
        assertEquals(DeadLinkProbe.R.UNKNOWN, DeadLinkProbe.check(null, 500, null));
    }
}
