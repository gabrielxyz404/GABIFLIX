package io.github.gabrielxyz404.gabiflix;

/**
 * Saltos do utilizador («avançar 10 s», «recuar 10 s», seta, toque duplo): junta os toques seguidos num só seek e diz o que mostrar enquanto o
 * libVLC ainda não chegou. Lógica pura (sem Android), igual à do Mac (mac/Sources/SeekCoalescer.swift) e testada na JVM.
 *
 * Fluxo: tap() soma ao destino e devolve o tempo a mostrar JÁ (barra e relógio); due() diz quando a janela de 300 ms sem toques acabou;
 * commit() entrega o destino acumulado (um só seek, «+10 +10 +10» = +30 s); started() regista o seek que seguiu para o libVLC; onTime() deteta
 * a chegada (o tempo do player passa a perto do destino) e spinnerWanted() pede o indicador se passaram mais de 400 ms sem chegar.
 * Enquanto há toques por enviar ou um seek por chegar, holdsUi() pede que a barra ignore o tempo velho do player (senão voltava para trás).
 */
final class SeekCoalescer {
    /** sem toques durante este tempo = o seek acumulado segue */
    static final long WINDOW_MS = 300;
    /** o 1.º toque de uma rajada só espera isto (um toque isolado é o caso comum: 150 ms a menos até o salto); se vier um 2.º toque a janela volta aos 300 ms */
    static final long FIRST_WINDOW_MS = 150;
    /** o indicador de carregamento só aparece se o seek demorar mais do que isto */
    static final long SPINNER_MS = 400;
    /** um seek que nunca «chega» (fonte morta, fim do ficheiro): a barra volta a seguir o player ao fim deste tempo */
    static final long GIVE_UP_MS = 10000;
    /** o tempo do player a mais de isto da trajetória antiga conta como «já saltou» */
    private static final long JUMPED_MS = 1500;

    private long pending = -1, lastTapAt = 0;
    private int burstTaps = 0;
    private long flyFrom = -1, flyTarget = -1, flyAt = 0;
    private boolean flyPlaying = true;
    private boolean flying = false;

    /** soma delta ao destino em curso (ou ao tempo do player se não há nenhum) e devolve o tempo a mostrar já; length <= 0 = desconhecido */
    long tap(long delta, long now, long playerTime, long length) {
        long base = pending >= 0 ? pending : flying && now - flyAt < GIVE_UP_MS ? flyTarget : playerTime;
        long t = Math.max(0, base + delta);
        if (length > 0) t = Math.min(t, Math.max(0, length - 1000));
        pending = t;
        lastTapAt = now;
        burstTaps++;
        return t;
    }

    /** quanto esperar depois do último toque: curto se for o único da rajada, 300 ms se a pessoa está a carregar várias vezes */
    long windowMs() { return burstTaps == 1 ? FIRST_WINDOW_MS : WINDOW_MS; }

    /** há toques por enviar e a janela já acabou */
    boolean due(long now) { return pending >= 0 && now - lastTapAt >= windowMs(); }

    /** o destino acumulado a enviar (ou -1) e fecha a rajada */
    long commit() {
        long t = pending;
        pending = -1;
        burstTaps = 0;
        return t;
    }

    /** um seek seguiu para o libVLC. Devolve false se for igual ao que já vai a caminho (não o repetir) */
    boolean started(long from, long target, long now, boolean playing) {
        if (flying && target == flyTarget && now - flyAt < GIVE_UP_MS) return false;
        flying = true; flyFrom = from; flyTarget = target; flyAt = now; flyPlaying = playing;
        return true;
    }

    /** o tempo do player; devolve true no instante em que o seek em voo chegou */
    boolean onTime(long t, long now) {
        if (!flying) return false;
        if (now - flyAt >= GIVE_UP_MS) { flying = false; return true; }
        // chegou se: o salto era pequeno; ou o tempo está mais perto do destino do que da origem (inclui o seek rápido, que aterra numa chave antes do destino);
        // ou saiu da trajetória do tempo velho (o player continuava a tocar a partir da origem) = o salto aconteceu, mesmo que tenha aterrado longe do pedido
        boolean small = Math.abs(flyTarget - flyFrom) <= JUMPED_MS;
        boolean closeToTarget = Math.abs(t - flyTarget) < Math.abs(t - flyFrom);
        long oldTrajectory = flyPlaying ? flyFrom + (now - flyAt) : flyFrom;
        boolean jumped = Math.abs(t - oldTrajectory) > JUMPED_MS;
        if (small || closeToTarget || jumped) { flying = false; return true; }
        return false;
    }

    /** o seek em voo já passou o limite de 400 ms sem chegar: mostrar o indicador */
    boolean spinnerWanted(long now) { return flying && now - flyAt >= SPINNER_MS && now - flyAt < GIVE_UP_MS; }

    boolean flying() { return flying; }

    /** a barra e o relógio ignoram o tempo do player: há toques por enviar ou um seek por chegar */
    boolean holdsUi(long now) { return pending >= 0 || flying && now - flyAt < GIVE_UP_MS; }

    /** o destino a mostrar na barra, ou -1 */
    long shownTarget(long now) { return pending >= 0 ? pending : flying && now - flyAt < GIVE_UP_MS ? flyTarget : -1; }

    void cancel() { pending = -1; burstTaps = 0; flying = false; }
}
