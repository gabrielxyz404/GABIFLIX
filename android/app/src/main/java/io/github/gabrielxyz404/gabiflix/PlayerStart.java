package io.github.gabrielxyz404.gabiflix;

/**
 * Arranque do Exo na TV: quando o filme se retoma a meio («Continuar a ver»), o motor abre já nesse ponto em vez de abrir do início (5 s a carregar
 * o começo do ficheiro) e só depois saltar para lá (mais uns segundos a pedir outra vez os dados à fonte). Funções puras, testadas na JVM.
 */
final class PlayerStart {
    private PlayerStart() {}

    /** abaixo disto (e perto do fim) o leitor nunca retomou: o filme começa do zero */
    static final long MIN_RESUME_MS = 30_000, END_MARGIN_MS = 60_000;

    /** o ponto onde abrir o Exo (0 = do início). Só na TV e só com o Exo: o VLC por HTTP não respeita o ponto de início. */
    static long exoOpenAt(boolean tv, boolean exo, long saved, boolean disabledForTest) {
        return tv && exo && !disabledForTest && saved > MIN_RESUME_MS ? saved : 0;
    }

    /** a retomada normal (a que o leitor sempre fez): o ponto guardado vale se há ponto e não está nos últimos 60 s (comprimento 0 = ainda não se sabe) */
    static boolean resumeValid(long saved, long len) {
        return saved > MIN_RESUME_MS && (len <= 0 || saved < len - END_MARGIN_MS);
    }

    /** a primeira reprodução já está no ponto certo (o motor abriu aí): o que falta é só voltar ao início se o ponto afinal estava no fim */
    enum After { SEEK, NOTHING, BACK_TO_START }

    static After afterFirstPlay(long openedAt, long saved, long len) {
        if (openedAt <= 0) return After.SEEK;
        return resumeValid(saved, len) ? After.NOTHING : After.BACK_TO_START;
    }
}
