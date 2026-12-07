package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Pacote A, achado 3: cada pedido de dados esperava pelo teste dos DOIS endereços do site (até 5 s cada), e no arranque a frio eram ~14 testes em paralelo.
 * Agora: um só teste partilhado, decidido logo que o preferido responde, e o último endereço bom usa-se logo (confirmado em segundo plano).
 */
public class SiteTest {

    private final AtomicInteger heads = new AtomicInteger();
    private final List<String> asked = Collections.synchronizedList(new ArrayList<>());

    /** um "HEAD" de mentira: responde ok ao endereço dado, depois de {@code delayMs} */
    private Site.Alive fake(final String okUrl, final long okDelayMs, final long otherDelayMs) {
        return base -> {
            heads.incrementAndGet();
            asked.add(base);
            boolean ok = base.equals(okUrl);
            try { Thread.sleep(ok ? okDelayMs : otherDelayMs); } catch (InterruptedException ignored) {}
            return ok;
        };
    }

    @Before public void before() { heads.set(0); asked.clear(); }
    @After public void after() { Site.resetForTest(null); }

    @Test public void tenSimultaneousResolvesTestEachAddressOnce() throws Exception {
        Site.resetForTest(fake(Site.NOVO, 80, 20));
        final int n = 10;
        final CyclicBarrier go = new CyclicBarrier(n);
        final String[] got = new String[n];
        Thread[] ts = new Thread[n];
        for (int i = 0; i < n; i++) {
            final int k = i;
            ts[i] = new Thread(() -> {
                try { go.await(); } catch (Exception ignored) {}
                got[k] = Site.resolve();
            });
            ts[i].start();
        }
        for (Thread t : ts) t.join(10000);
        for (String g : got) assertEquals(Site.NOVO, g);
        assertEquals("cada endereço testado uma só vez (antes: até 2 por pedido)", 2, heads.get());
        // e com o endereço já confirmado, mais pedidos não testam nada
        for (int i = 0; i < 20; i++) assertEquals(Site.NOVO, Site.resolve());
        assertEquals(2, heads.get());
    }

    @Test public void preferredAddressDecidesWithoutWaitingForTheOther() {
        Site.resetForTest(fake(Site.NOVO, 30, 3000));    // o antigo demora 3 s a dizer que não
        long t0 = System.nanoTime();
        String r = Site.resolve();
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertEquals(Site.NOVO, r);
        assertTrue("decidiu em " + ms + " ms (antes esperava pelos dois)", ms < 500);
    }

    @Test public void oldAddressWinsRightAwayWhenTheNewOneAnswersNo() {
        Site.resetForTest(fake(Site.ANTIGO, 20, 40));
        long t0 = System.nanoTime();
        assertEquals(Site.ANTIGO, Site.resolve());
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 400);
    }

    @Test public void slowNewAddressDoesNotHoldBackAWorkingOldOne() {
        Site.resetForTest(base -> {   // o novo responde ok só passados 4 s; o antigo responde ok já
            heads.incrementAndGet();
            if (base.equals(Site.NOVO)) { try { Thread.sleep(4000); } catch (InterruptedException ignored) {} return true; }
            return true;
        });
        long t0 = System.nanoTime();
        String r = Site.resolve();
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertEquals(Site.ANTIGO, r);
        assertTrue("esperou " + ms + " ms pelo novo (limite ~" + Site.GRACE_MS + " ms)", ms >= Site.GRACE_MS - 50 && ms < Site.GRACE_MS + 900);
    }

    @Test public void savedAddressIsUsedWithoutWaitingForTheNetwork() {
        Site.resetForTest(fake(Site.NOVO, 2000, 2000));   // a rede está lenta (2 s por pedido)
        Site.seedForTest(Site.NOVO, System.currentTimeMillis() - 60_000);   // confirmado há 1 min
        long t0 = System.nanoTime();
        for (int i = 0; i < 50; i++) assertEquals(Site.NOVO, Site.resolve());
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertTrue("50 resolve() demoraram " + ms + " ms", ms < 200);
        assertEquals("confirmado há pouco: nenhum teste de rede", 0, heads.get());
    }

    @Test public void oldConfirmationIsRevalidatedInTheBackgroundOnce() throws Exception {
        Site.resetForTest(fake(Site.NOVO, 100, 100));
        Site.seedForTest(Site.NOVO, System.currentTimeMillis() - 3 * 3600_000L);   // confirmado há 3 h
        long t0 = System.nanoTime();
        for (int i = 0; i < 30; i++) assertEquals(Site.NOVO, Site.resolve());     // responde logo
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 200);
        Thread.sleep(600);
        assertEquals("um só teste em segundo plano (2 endereços)", 2, heads.get());
        for (int i = 0; i < 30; i++) Site.resolve();
        Thread.sleep(300);
        assertEquals("já confirmado outra vez: sem mais testes", 2, heads.get());
    }

    @Test public void renamedRepositoryIsFoundAfterA404() {
        // o endereço guardado era o antigo e o repositório mudou de nome: só o novo responde
        Site.resetForTest(fake(Site.NOVO, 20, 20));
        Site.seedForTest(Site.ANTIGO, System.currentTimeMillis() - 5_000);
        assertEquals(Site.ANTIGO, Site.resolve());                // confia no guardado (é o que se quer: sem espera)
        assertEquals(Site.NOVO, Site.recheck(Site.ANTIGO));       // o 404 dispara o novo teste
        assertEquals(Site.NOVO, Site.resolve());
    }

    @Test public void noAddressAnsweringGivesNullFromProbeAndTheOldOneFromResolve() {
        Site.resetForTest(base -> false);
        assertNull(Site.probe());
        assertEquals(Site.ANTIGO, Site.resolve());
        Site.resetForTest(base -> false);
        Site.seedForTest(Site.NOVO, 1);                           // sem internet: continua com o último que funcionou
        assertEquals(Site.NOVO, Site.resolve());
    }

    @Test public void testBaseOverridesEverything() {
        Site.resetForTest(base -> { throw new AssertionError("não devia testar nada"); });
        Site.useTestBase("http://10.0.2.2:8300/site/");
        assertEquals("http://10.0.2.2:8300/site/", Site.resolve());
        assertEquals("http://10.0.2.2:8300/site/", Site.last());
    }
}
