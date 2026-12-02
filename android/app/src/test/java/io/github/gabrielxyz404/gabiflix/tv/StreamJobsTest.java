package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** Fontes pedidas ao abrir a página do título (antes de tocar em Assistir): quando o usuário toca, a janela já recebe o que chegou, sem repetir os pedidos de rede. */
public class StreamJobsTest {

    private static Stremio.Source src(String addon, String url) {
        Stremio.Source s = new Stremio.Source();
        s.addon = addon; s.name = addon; s.url = url; s.torrent = url == null;
        return s;
    }

    /** relógio e rede de mentira: guarda o trabalho para a "rede" responder quando o teste quiser */
    private static final class Fake implements StreamJobs.Clock, StreamJobs.Fetcher {
        long now = 1000;
        final List<StreamJobs.Job> started = new ArrayList<>();
        public long now() { return now; }
        public void start(StreamJobs.Job job) { started.add(job); }
    }

    /** o que a janela de fontes vê */
    private static final class Seen implements Stremio.SourcesCb {
        final List<Integer> sizes = new ArrayList<>();
        final List<Boolean> finished = new ArrayList<>();
        public void update(List<Stremio.Source> all, boolean fin) { sizes.add(all.size()); finished.add(fin); }
    }

    @Test public void prefetchThenJoinShowsWhatAlreadyArrivedAndKeepsReceiving() {
        Fake f = new Fake(); StreamJobs j = new StreamJobs(f);
        j.prefetch("movie|tt1", f);
        assertEquals(1, f.started.size());
        StreamJobs.Job job = f.started.get(0);
        job.expect(3);
        List<Stremio.Source> a = new ArrayList<>(); a.add(src("A", "http://a/1")); a.add(src("A", "http://a/2"));
        job.answer(a);                                   // o addon A respondeu antes do toque
        Seen seen = new Seen();
        j.join("movie|tt1", f, seen);
        assertEquals("o toque não repete os pedidos de rede", 1, f.started.size());
        assertEquals("já recebe as 2 fontes que chegaram", 1, seen.sizes.size());
        assertEquals(2, (int) seen.sizes.get(0));
        assertFalse(seen.finished.get(0));
        List<Stremio.Source> b = new ArrayList<>(); b.add(src("B", "http://b/1"));
        job.answer(b); job.answer(null);                 // B responde, C falha
        assertEquals(3, (int) seen.sizes.get(seen.sizes.size() - 1));
        assertTrue(seen.finished.get(seen.finished.size() - 1));
    }

    @Test public void joinBeforeAnyAnswerWaitsAndTorrentsComeLast() {
        Fake f = new Fake(); StreamJobs j = new StreamJobs(f);
        Seen seen = new Seen();
        j.join("series|tt2:1:1", f, seen);               // sem prefetch: começa o pedido
        assertEquals(1, f.started.size());
        assertTrue("nada chegou: nada é mostrado ainda", seen.sizes.isEmpty());
        StreamJobs.Job job = f.started.get(0);
        job.expect(1);
        List<Stremio.Source> l = new ArrayList<>(); l.add(src("A", null)); l.add(src("A", "http://a/1"));
        job.answer(l);
        assertEquals(1, seen.sizes.size());
        assertTrue(seen.finished.get(0));
    }

    @Test public void finishedWithResultsIsReusedFinishedEmptyIsNot() {
        Fake f = new Fake(); StreamJobs j = new StreamJobs(f);
        j.prefetch("movie|ok", f); f.started.get(0).expect(1); List<Stremio.Source> l = new ArrayList<>(); l.add(src("A", "http://a/1")); f.started.get(0).answer(l);
        Seen s1 = new Seen(); j.join("movie|ok", f, s1);
        assertEquals("com fontes: reaproveita", 1, f.started.size());
        assertEquals(1, (int) s1.sizes.get(0)); assertTrue(s1.finished.get(0));
        j.prefetch("movie|vazio", f); f.started.get(1).expect(0);   // nenhum addon serve / todos falharam
        Seen s2 = new Seen(); j.join("movie|vazio", f, s2);
        assertEquals("terminou vazio: o toque pergunta de novo", 3, f.started.size());
    }

    @Test public void expiresAfterTtlAndDuplicatePrefetchDoesNothing() {
        Fake f = new Fake(); StreamJobs j = new StreamJobs(f);
        j.prefetch("movie|tt1", f); j.prefetch("movie|tt1", f);
        assertEquals("pedidos iguais não se repetem", 1, f.started.size());
        f.now += StreamJobs.TTL_MS + 1;
        j.prefetch("movie|tt1", f);
        assertEquals("passou o prazo: pergunta de novo", 2, f.started.size());
    }

    @Test public void keepsAtMostMaxJobsAndDoesNotHoldFinishedCallbacks() {
        Fake f = new Fake(); StreamJobs j = new StreamJobs(f);
        for (int i = 0; i < 20; i++) { j.prefetch("movie|t" + i, f); f.now += 10; }
        assertTrue(j.size() <= StreamJobs.MAX_JOBS);
        Fake g = new Fake(); StreamJobs k = new StreamJobs(g);
        Seen seen = new Seen();
        k.join("movie|x", g, seen);
        StreamJobs.Job job = g.started.get(0);
        job.expect(1); job.answer(new ArrayList<>());
        assertNotNull(job);
        assertTrue("terminado: não guarda mais quem estava à espera", job.cbs.isEmpty());
    }

    @Test public void lateAnswerAfterFinishIsIgnored() {
        Fake f = new Fake(); StreamJobs j = new StreamJobs(f);
        j.prefetch("movie|tt1", f);
        StreamJobs.Job job = f.started.get(0);
        job.expect(1);
        List<Stremio.Source> l = new ArrayList<>(); l.add(src("A", "http://a/1"));
        job.answer(l); job.answer(l);                    // resposta a mais não duplica
        assertEquals(1, job.all.size());
    }
}
