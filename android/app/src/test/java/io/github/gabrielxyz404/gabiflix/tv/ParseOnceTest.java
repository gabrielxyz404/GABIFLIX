package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.json.JSONObject;
import org.junit.Test;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.atomic.AtomicInteger;

/** Pacote A, achado 19: as 5-6 fileiras de um serviço pediam e interpretavam o mesmo "-home.json" ao mesmo tempo, cada uma por si. Agora há um só trabalho por endereço. */
public class ParseOnceTest {

    @Test public void sixRowsAskingTheSameFileParseItOnce() throws Exception {
        final AtomicInteger parses = new AtomicInteger();
        final int n = 6;
        final CyclicBarrier go = new CyclicBarrier(n);
        final JSONObject[] got = new JSONObject[n];
        Thread[] ts = new Thread[n];
        for (int i = 0; i < n; i++) {
            final int k = i;
            ts[i] = new Thread(() -> {
                try {
                    go.await();
                    got[k] = Stremio.parseOnce("site/data/netflix-home.json", () -> { parses.incrementAndGet(); Thread.sleep(150); return new JSONObject("{\"top10\":[1,2,3]}"); });
                } catch (Exception e) { throw new RuntimeException(e); }
            });
            ts[i].start();
        }
        for (Thread t : ts) t.join(5000);
        assertEquals("interpretado uma só vez (antes: uma por fileira)", 1, parses.get());
        for (JSONObject o : got) assertSame(got[0], o);
    }

    @Test public void differentFilesAreIndependent() throws Exception {
        AtomicInteger parses = new AtomicInteger();
        Stremio.parseOnce("a", () -> { parses.incrementAndGet(); return new JSONObject("{}"); });
        Stremio.parseOnce("b", () -> { parses.incrementAndGet(); return new JSONObject("{}"); });
        assertEquals(2, parses.get());
    }

    @Test public void theErrorReachesEveryoneWhoWaitedAndTheNextCallTriesAgain() throws Exception {
        final AtomicInteger calls = new AtomicInteger();
        final int n = 4;
        final CyclicBarrier go = new CyclicBarrier(n);
        final boolean[] failed = new boolean[n];
        Thread[] ts = new Thread[n];
        for (int i = 0; i < n; i++) {
            final int k = i;
            ts[i] = new Thread(() -> {
                try { go.await(); Stremio.parseOnce("x", () -> { calls.incrementAndGet(); Thread.sleep(100); throw new java.io.IOException("HTTP 503"); }); }
                catch (java.io.IOException e) { failed[k] = true; }
                catch (Exception e) { throw new RuntimeException(e); }
            });
            ts[i].start();
        }
        for (Thread t : ts) t.join(5000);
        for (boolean f : failed) assertTrue("todos recebem o erro", f);
        assertEquals(1, calls.get());
        // a falha não fica guardada: a tentativa seguinte (a nova tentativa automática) corre outra vez
        JSONObject ok = Stremio.parseOnce("x", () -> new JSONObject("{\"ok\":true}"));
        assertTrue(ok.optBoolean("ok"));
        try { Stremio.parseOnce("y", () -> { throw new java.io.IOException("HTTP 404: x"); }); fail(); }
        catch (java.io.IOException e) { assertTrue(e.getMessage().startsWith("HTTP 404")); }
    }
}
