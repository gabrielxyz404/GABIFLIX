package io.github.gabrielxyz404.gabiflix;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Fila única (uma só thread, em todo o processo) para as chamadas do libVLC que podem bloquear: stop() com a ligação pendurada,
 * release() do player e do LibVLC. Nunca correm na thread da tela.
 *
 * Garantias:
 *  - ordem: as tarefas correm pela ordem em que entraram, uma de cada vez; um player novo nunca liberta nem para ao mesmo tempo que o
 *    anterior (o Fire TV Stick só tem um descodificador 4K);
 *  - um player novo chama {@link #awaitIdle(long)} antes de criar o LibVLC e espera (no máximo o tempo dado) pelo fim das tarefas já na fila;
 *  - uma tarefa que falha não impede as seguintes.
 * Não guarda nenhum endereço, chave nem dado do utilizador: só corre o que lhe entregam.
 */
final class VlcReaper {
    private VlcReaper() {}

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "gf-vlc");
        t.setDaemon(true);
        return t;
    });
    private static final Object LOCK = new Object();
    private static int pending = 0;

    /** põe a tarefa na fila; devolve logo */
    static void run(Runnable task) {
        synchronized (LOCK) { pending++; }
        try {
            EXEC.execute(() -> {
                try { task.run(); } catch (Throwable ignored) {}
                finally { synchronized (LOCK) { pending--; LOCK.notifyAll(); } }
            });
        } catch (Throwable t) {   // fila recusada (não acontece): corre já numa thread própria, nunca perde a libertação
            Thread th = new Thread(() -> {
                try { task.run(); } catch (Throwable ignored) {}
                finally { synchronized (LOCK) { pending--; LOCK.notifyAll(); } }
            }, "gf-vlc-extra");
            th.setDaemon(true);
            th.start();
        }
    }

    /** quantas tarefas estão à espera ou a correr */
    static int pending() { synchronized (LOCK) { return pending; } }

    /**
     * espera até a fila ficar vazia, no máximo maxMs. Devolve true se ficou vazia.
     * Chamar só quando vai criar um LibVLC novo (a espera normal é 0 ms: a libertação do player anterior costuma já ter acabado).
     */
    static boolean awaitIdle(long maxMs) {
        long end = System.nanoTime() + maxMs * 1_000_000L;
        synchronized (LOCK) {
            while (pending > 0) {
                long left = (end - System.nanoTime()) / 1_000_000L;
                if (left <= 0) return false;
                try { LOCK.wait(left); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return pending == 0; }
            }
            return true;
        }
    }
}
