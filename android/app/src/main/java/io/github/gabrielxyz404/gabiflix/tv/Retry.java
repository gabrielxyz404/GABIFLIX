package io.github.gabrielxyz404.gabiflix.tv;

/**
 * Novas tentativas automáticas depois de um pedido que falhou (rede a ligar quando o Fire TV acorda, servidor a falhar um instante):
 * ao fim de 2, 5 e 15 s, e logo que a rede volta ({@link #kick}). Depois da última tentativa fica à espera da rede ou do botão "Tentar de novo".
 * Só mexe numa thread (a da tela). O agendador é trocável para a prova na JVM.
 */
final class Retry {
    /** os intervalos entre a falha e cada nova tentativa */
    static final long[] STEPS_MS = {2_000, 5_000, 15_000};

    interface Sched { void postDelayed(Runnable r, long ms); void remove(Runnable r); }

    /** o agendador da thread da tela */
    static final Sched MAIN = new Sched() {
        @Override public void postDelayed(Runnable r, long ms) { Net.MAIN.postDelayed(r, ms); }
        @Override public void remove(Runnable r) { Net.MAIN.removeCallbacks(r); }
    };

    private final Sched sched;
    private final Runnable task;
    private int used;            // quantas tentativas automáticas já se gastaram nesta ronda
    private boolean failed;      // o último pedido falhou e ainda ninguém teve sucesso
    private boolean waiting;     // há uma tentativa agendada
    private boolean cancelled;

    private final Runnable fire = new Runnable() {
        @Override public void run() {
            waiting = false;
            if (!cancelled && failed) task.run();
        }
    };

    /** {@code task} refaz o pedido e diz o resultado com {@link #ok} ou {@link #fail} */
    Retry(Runnable task) { this(MAIN, task); }

    Retry(Sched sched, Runnable task) { this.sched = sched; this.task = task; }

    /** o pedido falhou: agenda a próxima tentativa (duas falhas seguidas antes de a tentativa correr contam como uma) */
    void fail() {
        if (cancelled) return;
        failed = true;
        if (waiting || used >= STEPS_MS.length) return;
        waiting = true;
        sched.postDelayed(fire, STEPS_MS[used++]);
    }

    /** o pedido resultou: recomeça a contagem */
    void ok() {
        failed = false;
        used = 0;
        if (waiting) { waiting = false; sched.remove(fire); }
    }

    boolean failed() { return failed; }

    /** a rede voltou ou a pessoa carregou em "Tentar de novo": tenta já (só se ainda há uma falha por resolver) e recomeça a contagem */
    void kick() {
        if (cancelled || !failed) return;
        used = 0;
        if (waiting) { waiting = false; sched.remove(fire); }
        task.run();
    }

    /** a tela fechou: nada mais é agendado */
    void cancel() {
        cancelled = true;
        waiting = false;
        sched.remove(fire);
    }
}
