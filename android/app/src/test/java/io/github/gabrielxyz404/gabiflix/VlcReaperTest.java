package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class VlcReaperTest {
    @Test
    public void tarefasCorremPorOrdemEUmaDeCadaVez() throws Exception {
        final List<Integer> ordem = Collections.synchronizedList(new ArrayList<>());
        final java.util.concurrent.atomic.AtomicInteger simultaneas = new java.util.concurrent.atomic.AtomicInteger();
        final java.util.concurrent.atomic.AtomicInteger max = new java.util.concurrent.atomic.AtomicInteger();
        for (int i = 0; i < 20; i++) {
            final int k = i;
            VlcReaper.run(() -> {
                int n = simultaneas.incrementAndGet();
                max.accumulateAndGet(n, Math::max);
                try { Thread.sleep(3); } catch (InterruptedException ignored) {}
                ordem.add(k);
                simultaneas.decrementAndGet();
            });
        }
        assertTrue(VlcReaper.awaitIdle(5000));
        assertEquals(20, ordem.size());
        for (int i = 0; i < 20; i++) assertEquals(Integer.valueOf(i), ordem.get(i));
        assertEquals(1, max.get());
    }

    @Test
    public void umPlayerNovoEsperaPeloAnteriorMasSoAteOLimite() throws Exception {
        final CountDownLatch solta = new CountDownLatch(1);
        VlcReaper.run(() -> { try { solta.await(10, TimeUnit.SECONDS); } catch (InterruptedException ignored) {} });   // um stop() pendurado
        long t0 = System.nanoTime();
        assertFalse(VlcReaper.awaitIdle(300));                                  // não espera para sempre
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        assertTrue("esperou " + ms + " ms", ms >= 250 && ms < 2000);
        solta.countDown();
        assertTrue(VlcReaper.awaitIdle(5000));                                  // e quando acaba, liberta logo
        assertEquals(0, VlcReaper.pending());
    }

    @Test
    public void umaTarefaQueFalhaNaoPraAsSeguintes() throws Exception {
        final CountDownLatch feito = new CountDownLatch(1);
        VlcReaper.run(() -> { throw new IllegalStateException("falhou"); });
        VlcReaper.run(feito::countDown);
        assertTrue(feito.await(5, TimeUnit.SECONDS));
        assertTrue(VlcReaper.awaitIdle(5000));
    }

    @Test
    public void semNadaNaFilaNaoEspera() {
        assertTrue(VlcReaper.awaitIdle(5000));
        long t0 = System.nanoTime();
        assertTrue(VlcReaper.awaitIdle(3000));
        assertTrue((System.nanoTime() - t0) / 1_000_000L < 50);
    }
}
