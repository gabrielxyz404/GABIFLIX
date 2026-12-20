package io.github.gabrielxyz404.gabiflix;

/**
 * Soltar o leitor quando a TV o deixa parado em segundo plano (HOME, ecrã apagado, outra app): o Fire TV Stick tem 1,6 GB e o filme parado
 * continuava a segurar o motor, as legendas e o AudioSync (~300 MB nativos) até o sistema matar a app inteira.
 * Só a TV. A decisão é uma função pura (testada na JVM); PlayerActivity faz o trabalho e, ao voltar, recria-se no mesmo ponto.
 */
final class PlayerRelease {
    private PlayerRelease() {}

    /** quanto espera, parado e fora de vista, antes de soltar (uma ida rápida ao menu da TV e volta não reabre nada) */
    static final long DELAY_MS = 10_000;

    /** vale a pena agendar (no onStop) a libertação? */
    static boolean shouldSchedule(boolean tv, boolean finishing, boolean destroyed, boolean released, boolean hasPlayer) {
        return tv && !finishing && !destroyed && !released && hasPlayer;
    }

    /** quando o prazo chega: continua parado, fora de vista e ainda com player? (se voltou ao ecrã, não solta) */
    static boolean shouldReleaseNow(boolean tv, boolean visible, boolean finishing, boolean destroyed, boolean released, boolean hasPlayer) {
        return shouldSchedule(tv, finishing, destroyed, released, hasPlayer) && !visible;
    }

    /** na volta, reabre-se (recriando a tela no ponto guardado) só se foi mesmo solto */
    static boolean shouldReopen(boolean released) { return released; }
}
