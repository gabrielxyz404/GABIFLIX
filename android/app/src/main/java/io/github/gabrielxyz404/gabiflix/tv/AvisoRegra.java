package io.github.gabrielxyz404.gabiflix.tv;

/** Quando procurar e quando mostrar o aviso de versão nova (sem Android: testado na JVM). */
final class AvisoRegra {
    private AvisoRegra() {}

    static final long DE_QUANTO_EM_QUANTO = 6L * 60 * 60 * 1000;
    static final long CALADO = 24L * 60 * 60 * 1000;

    /** com a app aberta, no máximo de 6 em 6 horas (um relógio atrasado conta como vencido) */
    static boolean procurar(long ultima, long agora) { return ultima <= 0 || ultima > agora || agora - ultima >= DE_QUANTO_EM_QUANTO; }

    static long adiar(long agora) { return agora + CALADO; }

    /** há versão mais nova e não foi adiada («Mais tarde» cala essa versão 24 h; uma mais nova volta a avisar) */
    static boolean mostrar(long nova, long minha, long adiada, long ate, long agora) {
        if (nova <= minha) return false;
        return !(nova <= adiada && agora < ate && ate - agora <= CALADO);
    }
}
