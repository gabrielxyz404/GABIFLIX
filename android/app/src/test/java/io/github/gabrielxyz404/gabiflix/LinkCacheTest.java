package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicInteger;

public class LinkCacheTest {
    @Test public void perguntaUmaVezParaTodos() throws Exception {
        AtomicInteger n = new AtomicInteger(), certos = new AtomicInteger();
        LinkCache.ask = u -> { n.incrementAndGet(); Thread.sleep(200); return "https://cdn/f.mkv"; };
        Thread[] t = new Thread[6];
        for (int i = 0; i < t.length; i++) (t[i] = new Thread(() -> { if ("https://cdn/f.mkv".equals(LinkCache.resolve("https://a/1"))) certos.incrementAndGet(); })).start();
        for (Thread x : t) x.join();
        assertEquals(1, n.get());
        assertEquals(6, certos.get());
        assertEquals("https://cdn/f.mkv", LinkCache.known("https://a/1"));
        LinkCache.drop("https://a/1");
        assertNull(LinkCache.known("https://a/1"));
        LinkCache.resolve("https://a/1");
        assertEquals(2, n.get());
    }

    @Test public void seFalharSegueOLinkOriginal() {
        AtomicInteger n = new AtomicInteger();
        LinkCache.ask = u -> { n.incrementAndGet(); throw new java.io.IOException("sem rede"); };
        assertEquals("https://a/2", LinkCache.resolve("https://a/2"));
        assertNull(LinkCache.known("https://a/2"));
        LinkCache.resolve("https://a/2");
        assertEquals(2, n.get());   // não fica guardado
        assertEquals("file:///x.mkv", LinkCache.resolve("file:///x.mkv"));
        assertEquals(2, n.get());
    }
}
