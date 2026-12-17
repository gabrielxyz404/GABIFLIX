package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

/** as mensagens para a pessoa: simples, em português de Portugal, sem o texto técnico do erro */
public class TvMsgTest {
    @Test public void redeEmbrulhada() {
        assertEquals(TvMsg.OFFLINE, TvMsg.friendly(new RuntimeException("x", new UnknownHostException("api.exemplo"))));
        assertEquals(TvMsg.SLOW, TvMsg.friendly(new IOException("wrapper", new SocketTimeoutException("timeout"))));
        assertEquals(TvMsg.SERVER, TvMsg.friendly(new IOException("HTTP 503")));
        assertEquals(TvMsg.GENERIC, TvMsg.friendly(new IllegalStateException("java.lang.NullPointerException em Foo.bar")));
    }

    @Test public void nuncaMostraTextoTecnico() {
        for (Throwable t : new Throwable[]{new IllegalStateException("java.lang.X"), new IOException("HTTP 404 https://x"), new RuntimeException((String) null)}) {
            String m = TvMsg.sources(t);
            assertFalse(m, m.contains("java") || m.contains("Exception") || m.contains("HTTP") || m.contains("://"));
            String l = TvMsg.login(t);
            assertFalse(l, l.contains("java") || l.contains("Exception") || l.contains("HTTP") || l.contains("://"));
        }
    }

    @Test public void entrarGuardaOErroDaPalavraPasse() {
        assertEquals(TvMsg.WRONG, TvMsg.login(new Exception("E-mail ou palavra-passe incorretos.")));
        assertTrue(TvMsg.login(new Exception("java.net.UnknownHostException: x")).length() > 10);
        assertEquals(TvMsg.OFFLINE, TvMsg.login(new UnknownHostException("x")));
    }

    @Test public void errosDaContaTemFrasesEmPortugues() {
        assertEquals("E-mail ou palavra-passe errados.", TvMsg.login(ContaErro.of(2, "Invalid user or password")));
        assertEquals("Esta conta não está autorizada no FramePlay.", TvMsg.login(ContaErro.of(3, "Registration is closed")));
        assertEquals("Demasiadas tentativas. Tenta daqui a 15 minutos.", TvMsg.login(ContaErro.of(429, "x")));
        assertEquals(1, ContaErro.of(1, "Session does not exist").code);
        assertTrue(ContaErro.of(4, "x").getMessage().contains("8"));
    }
}
