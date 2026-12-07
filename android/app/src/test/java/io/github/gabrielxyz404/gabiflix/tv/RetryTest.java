package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** Pacote A, achados 1 e 6: depois de uma falha de rede o pedido repete-se sozinho ao fim de 2, 5 e 15 s, e logo que a rede volta. */
public class RetryTest {

    /** agendador de mentira: guarda o que foi agendado, com o atraso pedido */
    private static final class Fake implements Retry.Sched {
        final List<Runnable> queue = new ArrayList<>();
        final List<Long> delays = new ArrayList<>();
        @Override public void postDelayed(Runnable r, long ms) { queue.add(r); delays.add(ms); }
        @Override public void remove(Runnable r) { queue.remove(r); }
        /** deixa passar o tempo até à próxima tentativa agendada */
        boolean fireNext() { if (queue.isEmpty()) return false; Runnable r = queue.remove(0); r.run(); return true; }
    }

    private int runs;
    private Retry make(Fake f) { runs = 0; return new Retry(f, () -> runs++); }

    @Test public void retriesAfter2Then5Then15SecondsAndThenWaitsForTheNetwork() {
        Fake f = new Fake();
        Retry r = make(f);
        r.fail();
        assertEquals(1, f.delays.size());
        assertEquals(2000L, (long) f.delays.get(0));
        assertTrue(f.fireNext()); assertEquals(1, runs);
        r.fail();                                   // a 1.ª tentativa também falhou
        assertEquals(5000L, (long) f.delays.get(1));
        assertTrue(f.fireNext()); assertEquals(2, runs);
        r.fail();
        assertEquals(15000L, (long) f.delays.get(2));
        assertTrue(f.fireNext()); assertEquals(3, runs);
        r.fail();                                   // gastou as três: não agenda mais (não martela o servidor)
        assertEquals(3, f.delays.size());
        assertFalse(f.fireNext());
        assertTrue(r.failed());
    }

    @Test public void twoFailuresBeforeTheAttemptCountAsOne() {
        Fake f = new Fake();
        Retry r = make(f);
        r.fail(); r.fail(); r.fail();               // o destaque e o "agora" falham ao mesmo tempo
        assertEquals(1, f.queue.size());
        assertEquals(2000L, (long) f.delays.get(0));
    }

    @Test public void successStopsTheRetriesAndResetsTheCount() {
        Fake f = new Fake();
        Retry r = make(f);
        r.fail();
        r.ok();
        assertFalse("a nova tentativa agendada foi cancelada", f.fireNext());
        assertEquals(0, runs);
        assertFalse(r.failed());
        r.fail();                                   // uma falha nova começa outra vez nos 2 s
        assertEquals(2000L, (long) f.delays.get(1));
    }

    @Test public void networkBackRunsNowAndRestartsTheSchedule() {
        Fake f = new Fake();
        Retry r = make(f);
        r.fail();
        assertTrue(f.fireNext()); r.fail();
        assertTrue(f.fireNext()); r.fail();
        assertTrue(f.fireNext()); r.fail();         // tudo gasto
        assertFalse(f.fireNext());
        int before = runs;
        r.kick();                                   // a rede voltou
        assertEquals(before + 1, runs);
        r.fail();                                   // falhou outra vez: nova ronda a partir dos 2 s
        assertEquals(2000L, (long) f.delays.get(f.delays.size() - 1));
    }

    @Test public void kickDoesNothingWhenThereIsNoFailure() {
        Fake f = new Fake();
        Retry r = make(f);
        r.kick();
        assertEquals("a rede voltou mas nada tinha falhado: não se pede nada", 0, runs);
        r.fail(); r.ok();
        r.kick();
        assertEquals(0, runs);
    }

    @Test public void cancelledRetryNeverRuns() {
        Fake f = new Fake();
        Retry r = make(f);
        r.fail();
        r.cancel();                                 // a tela fechou
        assertFalse(f.fireNext());
        r.kick(); r.fail();
        assertEquals(0, runs);
        assertEquals(1, f.delays.size());
    }
}
