package io.github.gabrielxyz404.gabiflix;

/**
 * Lógica pura (sem libVLC, sem Android) que decide o que fazer quando a reprodução pára de andar. Equivalente ao PlayerRecovery.swift do Mac
 * (mesmos degraus e limites), separada para ter testes unitários na JVM.
 *
 * O libVLC 3 não tem tempo-limite de leitura no HTTP: se a ligação do servidor/debrid fica "pendurada" (o servidor deixa de enviar sem fechar a ligação)
 * o estado fica em "carregando" ou "tocando" com o tempo parado, para sempre. E uma ligação que fecha a meio do filme chega ao app como "terminou"
 * (EndReached) ou como erro. Antes o app fechava o player (e marcava o filme como visto). Agora, em escada:
 *   1) retomar (play)  2) pedir de novo a posição atual (seek, abre um pedido HTTP novo)  3) refazer o Media na mesma posição, com limite de tentativas.
 */
final class PlayerRecovery {

    enum State { PLAYING, BUFFERING, OPENING, PAUSED, STOPPED, ENDED, ERROR, OTHER }

    enum Kind { NONE, RESUME, RESEEK, REBUILD, FINISH, GIVE_UP }

    static final class Action {
        final Kind kind;
        final long posMs;
        final String why;
        Action(Kind k, long p, String w) { kind = k; posMs = p; why = w; }
        static final Action NONE = new Action(Kind.NONE, 0, "");
        @Override public String toString() { return kind + (kind == Kind.REBUILD || kind == Kind.RESEEK ? "@" + posMs : "") + (why.isEmpty() ? "" : " (" + why + ")"); }
    }

    /** segundos parado até cada degrau (resume, seek, refazer) */
    double l1 = 6, l2 = 12, l3 = 20;
    /** refazeres seguidos permitidos sem 45 s de reprodução boa pelo meio */
    int maxRebuilds = 6;
    /** o fim "verdadeiro" é dentro destes ms do fim da duração */
    long endTolMs = 8000;
    /** espera mínima entre dois refazeres (por erro imediato), em segundos */
    double minGap = 3;
    /** abertura (nunca tocou): segundos até refazer a abertura, e quantas vezes */
    double openTimeout = 40;
    int maxOpenRetries = 2;
    /** abaixo disto, sem duração conhecida, um "terminou" é uma fonte que morreu ao abrir */
    long minPlayedMs = 5000;

    private long lastTimeMs = -1;
    private double progressAt = 0;
    private int level = 0;
    private int rebuilds = 0;
    private int openRetries = 0;
    private double lastRebuildAt = -1000;
    private double healthySince = -1;
    private boolean gaveUp = false;
    private double lastObsAt = -1000;
    private double openedAt = -1;

    int rebuildCount() { return rebuilds; }
    boolean isGaveUp() { return gaveUp; }

    /** o tempo andou, o utilizador mexeu, ou acabou de se refazer: recomeça a contagem */
    void reset(double now, long timeMs) {
        progressAt = now;
        level = 0;
        if (timeMs >= 0) lastTimeMs = timeMs;
    }

    /** chamado a cada ~0,5 s. started: já tocou algum quadro/áudio; userPaused: pausado de propósito (pessoa ou app em segundo plano). */
    Action observe(double now, long timeMs, long lengthMs, State state, boolean started, boolean userPaused) {
        if (gaveUp) return Action.NONE;
        if (openedAt < 0) openedAt = now;
        // o relógio ficou parado (aparelho a dormir, app suspenso): o "tempo parado" medido não é da reprodução; recomeça a contagem
        if (now - lastObsAt > 5) { reset(now, timeMs); if (!started) openedAt = now; }
        lastObsAt = now;
        if (userPaused || state == State.PAUSED) { reset(now, timeMs); healthySince = -1; if (!started) openedAt = now; return Action.NONE; }

        if (!started) {
            // abertura: o libVLC não chegou a tocar. Erro/pendurado: refaz a abertura um par de vezes (cada uma com ligação nova)
            reset(now, timeMs);
            boolean ended = state == State.ENDED || state == State.STOPPED;
            if (state == State.ERROR || ended || now - openedAt >= openTimeout) {
                String why = state == State.ERROR ? "erro ao abrir" : ended ? "a fonte fechou sem tocar" : "sem tocar há " + (int) (now - openedAt) + " s";
                if (openRetries >= maxOpenRetries) { gaveUp = true; return new Action(Kind.GIVE_UP, 0, why + "; " + openRetries + " novas tentativas sem sucesso"); }
                openRetries++;
                openedAt = now;
                lastRebuildAt = now;
                return new Action(Kind.REBUILD, Math.max(0, timeMs), why);
            }
            return Action.NONE;
        }

        boolean nearEnd = lengthMs > 0 && timeMs >= lengthMs - Math.max(endTolMs, lengthMs / 200);   // 8 s ou 0,5% da duração (durações mal declaradas no arquivo)
        // "terminou" sem duração e sem ter andado: a fonte morreu ao abrir (o libVLC chega a dizer "a tocar"); não é o fim do filme, não se fecha o leitor
        if ((state == State.ENDED || state == State.STOPPED) && lengthMs <= 0 && timeMs < minPlayedMs) return rebuildOpen(now, timeMs);
        switch (state) {
            case ENDED:
                if (lengthMs <= 0 || nearEnd) return new Action(Kind.FINISH, 0, "");
                return rebuild(now, timeMs, "ligação fechada a meio (o libVLC disse que terminou em " + timeMs / 1000 + " s de " + lengthMs / 1000 + " s)");
            case STOPPED:
                if (lengthMs <= 0 || nearEnd) return new Action(Kind.FINISH, 0, "");
                return rebuild(now, timeMs, "o libVLC parou sozinho a meio (" + timeMs / 1000 + " s de " + lengthMs / 1000 + " s)");
            case ERROR:
                return rebuild(now, timeMs, "erro do libVLC a meio");
            default: break;
        }

        if (timeMs != lastTimeMs) {            // andou (ou saltou: seek da pessoa)
            lastTimeMs = timeMs;
            progressAt = now;
            level = 0;
            if (healthySince < 0) healthySince = now;
            if (now - healthySince >= 45) { rebuilds = 0; openRetries = 0; }
            return Action.NONE;
        }
        double stalled = now - progressAt;
        if (stalled < l1) return Action.NONE;
        healthySince = -1;
        if (nearEnd) return new Action(Kind.FINISH, 0, "");   // parado mesmo no fim: é o fim
        if (stalled >= l3 && level < 3) return rebuild(now, timeMs, "parado há " + (int) stalled + " s");
        if (stalled >= l2 && level < 2) { level = 2; return new Action(Kind.RESEEK, timeMs, "parado há " + (int) stalled + " s"); }
        if (stalled >= l1 && level < 1) { level = 1; return new Action(Kind.RESUME, timeMs, "parado há " + (int) stalled + " s"); }
        return Action.NONE;
    }

    private Action rebuildOpen(double now, long timeMs) {
        if (now - lastRebuildAt < minGap) return Action.NONE;
        String why = "a fonte fechou sem tocar";
        if (openRetries >= maxOpenRetries) { gaveUp = true; return new Action(Kind.GIVE_UP, 0, why + "; " + openRetries + " novas tentativas sem sucesso"); }
        openRetries++;
        lastRebuildAt = now;
        level = 3;
        progressAt = now;
        healthySince = -1;
        return new Action(Kind.REBUILD, Math.max(0, timeMs), why);
    }

    private Action rebuild(double now, long timeMs, String why) {
        if (now - lastRebuildAt < minGap) return Action.NONE;
        if (rebuilds >= maxRebuilds) {
            gaveUp = true;
            return new Action(Kind.GIVE_UP, 0, why + "; " + rebuilds + " tentativas sem sucesso");
        }
        rebuilds++;
        lastRebuildAt = now;
        level = 3;
        progressAt = now;           // o novo item tem l3 inteiros para abrir
        healthySince = -1;
        return new Action(Kind.REBUILD, timeMs, why);
    }

    /** o carregamento avançou (o libVLC avisou um progresso maior do buffer): a ligação é lenta mas está viva, não é queda; a escada recomeça */
    void alive(double now) { if (!gaveUp) { progressAt = now; level = 0; if (openedAt >= 0) openedAt = now; } }

    /** a abertura deu sinal de vida (o carregamento avançou): a contagem do prazo de abertura recomeça */
    void touchOpen(double now) { if (!gaveUp && openedAt >= 0) openedAt = now; }

    /** depois de refazer: a abertura do item novo conta de agora (o libVLC ainda vai voltar a dizer "tocando") */
    void rebuilt(double now) { reset(now, -1); openedAt = now; }
}
