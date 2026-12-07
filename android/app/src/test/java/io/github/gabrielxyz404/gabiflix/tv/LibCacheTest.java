package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Pacote A, achado 17: ao voltar do player a biblioteca inteira era pedida duas vezes (o onResume e o "progresso gravado"), e a primeira podia trazer o estado de
 * antes da gravação. Agora: pedidos em curso juntam-se, a cópia vale 45 s, e o que se gravou aqui já está na cópia local.
 */
public class LibCacheTest {
    private final AtomicLong now = new AtomicLong(1_000_000);
    private final AtomicInteger loads = new AtomicInteger();

    private LibCache<Object> cache() { return new LibCache<>(now::get); }
    private LibCache.Loader<Object> loader() { return () -> { loads.incrementAndGet(); Thread.sleep(60); return new Object(); }; }

    @Test public void tenSimultaneousRequestsLoadOnce() throws Exception {
        final LibCache<Object> c = cache();
        final int n = 10;
        final CyclicBarrier go = new CyclicBarrier(n);
        final Object[] got = new Object[n];
        Thread[] ts = new Thread[n];
        for (int i = 0; i < n; i++) {
            final int k = i;
            ts[i] = new Thread(() -> { try { go.await(); got[k] = c.get(45_000, loader()); } catch (Exception e) { throw new RuntimeException(e); } });
            ts[i].start();
        }
        for (Thread t : ts) t.join(5000);
        assertEquals("a biblioteca inteira pedida uma só vez", 1, loads.get());
        for (Object o : got) assertSame(got[0], o);
    }

    @Test public void theCopyIsReusedForTheValidityAndRefreshedAfterwards() throws Exception {
        LibCache<Object> c = cache();
        Object a = c.get(45_000, loader());
        now.addAndGet(44_000);
        assertSame(a, c.get(45_000, loader()));
        assertEquals(1, loads.get());
        now.addAndGet(2_000);                                    // 46 s depois
        Object b = c.get(45_000, loader());
        assertEquals(2, loads.get());
        assertTrue(a != b);
    }

    @Test public void zeroAlwaysAsksAndAnyUsesWhatThereIs() throws Exception {
        LibCache<Object> c = cache();
        c.get(0, loader()); c.get(0, loader());
        assertEquals(2, loads.get());
        c.get(LibCache.ANY, loader());
        assertEquals("ANY usa a cópia que há", 2, loads.get());
        c.clear();
        c.get(LibCache.ANY, loader());
        assertEquals("sem cópia pede", 3, loads.get());
    }

    @Test public void aChangeMadeHereWhileTheRequestRunsDoesNotCountAsFreshlyLoaded() throws Exception {
        final LibCache<Object> c = cache();
        c.get(45_000, () -> { loads.incrementAndGet(); c.mutated(); return new Object(); });   // gravou-se algo enquanto o pedido corria: a resposta pode ser a de antes
        c.get(45_000, loader());
        assertEquals("a cópia não é de confiança: volta a pedir", 2, loads.get());
        c.get(45_000, loader());
        assertEquals("e agora sim, fica", 2, loads.get());
    }

    @Test public void aFailedRequestKeepsTheOldCopyAndPropagates() throws Exception {
        LibCache<Object> c = cache();
        Object a = c.get(45_000, loader());
        now.addAndGet(60_000);
        try { c.get(45_000, () -> { throw new java.io.IOException("sem rede"); }); throw new AssertionError("devia falhar"); }
        catch (java.io.IOException expected) {}
        assertSame("a cópia antiga continua disponível (o Continuar a ver não perde a fila)", a, c.peek());
    }
}
