package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Set;
import org.junit.Test;

public class BridgeOriginsTest {
    @Test public void soAOrigemDoSiteEmProducao() {
        Set<String> a = BridgeOrigins.allowed(null);
        assertEquals(1, a.size());
        assertTrue(a.contains("https://gabrielxyz404.github.io"));
        // um endereço de teste que não é o do runner nunca entra
        assertEquals(1, BridgeOrigins.allowed("http://evil.example:8000/").size());
        assertEquals(1, BridgeOrigins.allowed("https://10.0.2.2.evil.example/").size());
    }

    @Test public void origemDeTesteDoRunner() {
        Set<String> a = BridgeOrigins.allowed("http://10.0.2.2:8000/index.html");
        assertTrue(a.contains("http://10.0.2.2:8000"));
        assertEquals(2, a.size());
    }

    @Test public void aceitaSoPaginaDeTopoDaOrigemPermitida() {
        Set<String> a = BridgeOrigins.allowed(null);
        assertTrue(BridgeOrigins.accepts(a, "https://gabrielxyz404.github.io", true));
        assertFalse("iframe da mesma origem", BridgeOrigins.accepts(a, "https://gabrielxyz404.github.io", false));
        assertFalse("outra origem", BridgeOrigins.accepts(a, "https://www.youtube.com", true));
        assertFalse("http no lugar de https", BridgeOrigins.accepts(a, "http://gabrielxyz404.github.io", true));
        assertFalse("subdomínio", BridgeOrigins.accepts(a, "https://x.gabrielxyz404.github.io", true));
        assertFalse("origem opaca", BridgeOrigins.accepts(a, "null", true));
        assertFalse(BridgeOrigins.accepts(a, null, true));
    }

    @Test public void originOf() {
        assertEquals("https://gabrielxyz404.github.io", BridgeOrigins.originOf("https://GabrielXYZ404.github.io/FramePlay/#/"));
        assertEquals("http://10.0.2.2:8000", BridgeOrigins.originOf("http://10.0.2.2:8000/x"));
        assertNull(BridgeOrigins.originOf("javascript:alert(1)"));
        assertNull(BridgeOrigins.originOf("not a url"));
    }
}
