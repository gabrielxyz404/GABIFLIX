package io.github.gabrielxyz404.gabiflix;

import java.util.ArrayList;
import java.util.Collections;

/**
 * As falas da legenda EMBUTIDA que o motor Exo vai entregando enquanto o filme toca (uma fala chega no instante em que começa e é «fechada» quando
 * chega o grupo seguinte, vazio ou não). A app desenha-as no SubtitleOverlay, como as legendas baixadas, e aplica o atraso: «tempo - atraso».
 * Atraso positivo (a legenda mais tarde) vale sempre; negativo só para falas que já passaram (o Exo só entrega a fala quando chega a hora dela).
 * Sem Android: testada na JVM.
 */
final class CueLog {
    /** uma fala ainda aberta (sem fim conhecido) conta como esta duração até chegar o grupo seguinte */
    static final long OPEN_MS = 30_000, SEEK_BACK_MS = 2_000;

    private static final class E { long start, end; String text; }
    private final ArrayList<E> list = new ArrayList<>();
    private SubtitleOverlay cached;
    private boolean dirty = true;

    /** chegou o grupo de falas do instante tMs (texto vazio ou null = nada na tela a partir daí) */
    synchronized void onCues(long tMs, String text) {
        for (E e : list) if (e.end == Long.MAX_VALUE) { e.end = tMs > e.start ? tMs : e.start + SEEK_BACK_MS; dirty = true; }
        if (text == null || text.trim().isEmpty()) return;
        for (E e : list) if (e.start == tMs && e.text.equals(text)) return;   // a mesma fala outra vez (voltou atrás no filme)
        E n = new E();
        n.start = tMs; n.end = Long.MAX_VALUE; n.text = text;
        list.add(n);
        Collections.sort(list, (a, b) -> Long.compare(a.start, b.start));
        dirty = true;
    }

    synchronized void clear() { list.clear(); cached = null; dirty = true; }
    synchronized int size() { return list.size(); }

    /** as falas até agora (nova cópia só quando mudaram) */
    synchronized SubtitleOverlay snapshot() {
        if (cached != null && !dirty) return cached;
        int n = list.size();
        long[] s = new long[n], e = new long[n];
        String[] t = new String[n];
        for (int i = 0; i < n; i++) { E x = list.get(i); s[i] = x.start; e[i] = x.end == Long.MAX_VALUE ? x.start + OPEN_MS : x.end; t[i] = x.text; }
        cached = SubtitleOverlay.of(s, e, t);
        dirty = false;
        return cached;
    }
}
