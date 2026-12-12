package io.github.gabrielxyz404.gabiflix.tv;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Pedidos de fontes (streams) que podem começar ANTES de o usuário tocar em Assistir: ao abrir a página de um título a TV já pergunta aos addons e,
 * quando o usuário abre a janela de fontes, ela mostra o que já chegou (e continua a receber o resto). Antes só se perguntava no toque, e a janela ficava
 * "A procurar fontes…" durante a resposta do addon mais lento (até 15 s). O mesmo comportamento do site e do app do Mac, onde o motor carrega as fontes ao abrir o título.
 *
 * Tudo corre na thread da tela (as respostas de rede já chegam por ela). Um pedido vale 3 minutos; um pedido que terminou sem nenhuma fonte NÃO é reaproveitado
 * (o toque seguinte pergunta de novo, para um addon que falhou ter outra hipótese); no máximo 8 pedidos guardados.
 */
final class StreamJobs {
    static final long TTL_MS = 3 * 60 * 1000L;
    static final int MAX_JOBS = 8;

    interface Clock { long now(); }
    /** começa os pedidos de rede de um trabalho: chama job.expect(n) e depois job.answer(lista) uma vez por addon (ou expect(0) se não há nenhum) */
    interface Fetcher { void start(Job job); }

    /** os pedidos de um título/episódio */
    static final class Job {
        final List<Conta.Source> all = new ArrayList<>();
        final List<Conta.SourcesCb> cbs = new ArrayList<>();
        final long started;
        int left = -1;            // -1: ainda não se sabe quantos addons respondem (a lista de addons está a chegar)
        boolean finished;
        int starts;               // quantas vezes os pedidos de rede foram iniciados (para os testes)
        Job(long started) { this.started = started; }

        void expect(int n) {
            left = n;
            if (n <= 0) { finished = true; push(); }
        }
        void answer(List<Conta.Source> got) {
            if (finished) return;
            if (got != null) all.addAll(got);
            if (left > 0) left--;
            if (left == 0) finished = true;
            push();
        }
        List<Conta.Source> sorted() {
            List<Conta.Source> s = new ArrayList<>(all);
            java.util.Collections.sort(s, (x, y) -> Boolean.compare(x.torrent, y.torrent));   // links diretos primeiro
            return s;
        }
        private void push() {
            List<Conta.Source> s = sorted();
            for (Conta.SourcesCb cb : new ArrayList<>(cbs)) cb.update(s, finished);
            if (finished) cbs.clear();   // nada mais vai chegar: não segura as janelas (e a tela) que já fecharam
        }
    }

    private final Map<String, Job> jobs = new HashMap<>();
    private final Clock clock;

    StreamJobs(Clock clock) { this.clock = clock; }

    private Job fresh(String key, Fetcher f) {
        evict();
        Job j = new Job(clock.now());
        jobs.put(key, j);
        j.starts++;
        f.start(j);
        return j;
    }

    private boolean reusable(Job j) {
        if (j == null || clock.now() - j.started > TTL_MS) return false;
        return !j.finished || !j.all.isEmpty();   // terminou vazio: pergunta de novo
    }

    private void evict() {
        long now = clock.now();
        for (Iterator<Map.Entry<String, Job>> it = jobs.entrySet().iterator(); it.hasNext(); ) {
            if (now - it.next().getValue().started > TTL_MS) it.remove();
        }
        while (jobs.size() >= MAX_JOBS) {
            String oldest = null; long t = Long.MAX_VALUE;
            for (Map.Entry<String, Job> e : jobs.entrySet()) if (e.getValue().started < t) { t = e.getValue().started; oldest = e.getKey(); }
            if (oldest == null) break;
            jobs.remove(oldest);
        }
    }

    /** começa a perguntar já, sem ninguém à espera (se já há um pedido válido, não faz nada) */
    void prefetch(String key, Fetcher f) {
        if (!reusable(jobs.get(key))) fresh(key, f);
    }

    /** quem quer as fontes: recebe já o que chegou (se chegou algo) e depois cada resposta nova; sem pedido válido começa um */
    void join(String key, Fetcher f, Conta.SourcesCb cb) {
        Job j = jobs.get(key);
        if (!reusable(j)) j = fresh(key, f);
        if (!j.finished) j.cbs.add(cb);
        if (j.finished || !j.all.isEmpty()) cb.update(j.sorted(), j.finished);
    }

    /** só quer ver o que chega: junta-se a um pedido válido (em curso, ou terminado com fontes) sem começar nenhum. false se não há */
    boolean observe(String key, Conta.SourcesCb cb) {
        Job j = jobs.get(key);
        if (!reusable(j)) return false;
        if (!j.finished) j.cbs.add(cb);
        if (j.finished || !j.all.isEmpty()) cb.update(j.sorted(), j.finished);
        return true;
    }

    int size() { return jobs.size(); }
}
