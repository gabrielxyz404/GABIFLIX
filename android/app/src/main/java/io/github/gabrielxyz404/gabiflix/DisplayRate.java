package io.github.gabrielxyz404.gabiflix;

import java.util.List;
import java.util.Locale;

/**
 * Escolha do modo do ecrã (HDMI) para a cadência do filme (Java puro, testado na JVM).
 * Um filme de 23,976 ou 24 quadros por segundo num ecrã a 60 Hz mostra os quadros com repetição irregular (3:2) e treme nas panorâmicas.
 * Aqui só se ESCOLHE o modo; quem o pede à TV (WindowManager.LayoutParams.preferredDisplayModeId) e espera pela troca é o PlayerActivity.
 *
 * Regras:
 *  - só modos com a MESMA resolução do modo atual (nunca se troca 4K por 1080p: isso muda o tamanho da interface e demora mais);
 *  - serve uma taxa que seja um múltiplo inteiro da cadência (24 -> 24, 48, 72; 25 -> 25, 50; 29,97 -> 29,97, 59,94);
 *  - "igual" quer dizer a menos de 0,04 % (23,976 não é 24); "quase igual" a menos de 0,2 % (23,976 com 24 Hz repete um quadro a cada 42 s);
 *  - se o modo atual já serve (igual ou quase igual), não se muda: cada troca custa 1 a 3 s de ecrã preto;
 *  - entre os que servem, o múltiplo mais baixo (24 antes de 48 e de 72) e, no empate, o menor id.
 */
public final class DisplayRate {
    private DisplayRate() {}

    /** um modo do ecrã (cópia dos campos de android.view.Display.Mode, para a lógica não depender do Android) */
    public static final class Mode {
        public final int id, width, height;
        public final float hz;
        public Mode(int id, int width, int height, float hz) { this.id = id; this.width = width; this.height = height; this.hz = hz; }
        @Override public String toString() { return width + "x" + height + "@" + String.format(Locale.ROOT, "%.3f", hz) + "#" + id; }
    }

    static final double EXACT = 0.0004, NEAR = 0.002;
    static final int MAX_MULT = 5;   // 120 Hz para 24 quadros

    /** quadros por segundo a partir do num/den do libVLC; 0 quando não se sabe ou não é plausível (variável, lixo) */
    public static float fps(int num, int den) {
        if (num <= 0 || den <= 0) return 0f;
        float f = (float) num / den;
        return f >= 10f && f <= 120f ? f : 0f;
    }

    /** o erro relativo de {@code hz} contra o múltiplo inteiro mais próximo de {@code fps} (1 = nenhum múltiplo serve) */
    static double error(float hz, float fps) {
        if (hz <= 0 || fps <= 0) return 1;
        double r = hz / (double) fps;
        long k = Math.round(r);
        if (k < 1 || k > MAX_MULT) return 1;
        return Math.abs(r / k - 1);
    }

    static int mult(float hz, float fps) { return (int) Math.max(1, Math.round(hz / (double) fps)); }

    /** o modo atual já serve a esta cadência? (igual ou quase igual) */
    public static boolean serves(Mode current, float fps) {
        return current != null && fps > 0 && error(current.hz, fps) <= NEAR;
    }

    /**
     * O modo a pedir para esta cadência, ou null quando não há que mudar (cadência desconhecida, o modo atual já serve,
     * ou a TV não tem nenhum modo melhor com a mesma resolução).
     */
    public static Mode pick(Mode current, List<Mode> modes, float fps) {
        if (current == null || modes == null || fps <= 0) return null;
        if (serves(current, fps)) return null;
        Mode bestExact = null, bestNear = null;
        for (Mode m : modes) {
            if (m == null || m.id == current.id || m.width != current.width || m.height != current.height) continue;
            double e = error(m.hz, fps);
            if (e <= EXACT) { if (better(m, bestExact, fps, false)) bestExact = m; }
            else if (e <= NEAR) { if (better(m, bestNear, fps, true)) bestNear = m; }
        }
        return bestExact != null ? bestExact : bestNear;
    }

    private static boolean better(Mode m, Mode than, float fps, boolean byError) {
        if (than == null) return true;
        if (byError) {
            double a = error(m.hz, fps), b = error(than.hz, fps);
            if (Math.abs(a - b) > 1e-9) return a < b;
        }
        int ka = mult(m.hz, fps), kb = mult(than.hz, fps);
        if (ka != kb) return ka < kb;
        return m.id < than.id;
    }

    /**
     * Telemóvel (não filmes): o modo com a taxa MAIS ALTA à mesma resolução do atual (um ecrã de 120 Hz que as apps deixam a 60 Hz), ou null quando o atual já é o mais alto.
     * Só a mesma resolução (trocar a resolução mudaria o tamanho da interface); no empate de taxa o menor id; ganhos de menos de 1 Hz não contam.
     */
    public static Mode highest(Mode current, List<Mode> modes) {
        if (current == null || modes == null) return null;
        Mode best = null;
        for (Mode m : modes) {
            if (m == null || m.width != current.width || m.height != current.height || m.hz <= 0) continue;
            if (best == null || m.hz > best.hz + 0.01f || (Math.abs(m.hz - best.hz) <= 0.01f && m.id < best.id)) best = m;
        }
        return best != null && best.hz >= current.hz + 1f ? best : null;
    }

    /** "3840x2160 a 23,976 Hz" para o ecrã de informação */
    public static String describe(Mode m) {
        if (m == null) return "?";
        return m.width + "x" + m.height + " a " + hzText(m.hz) + " Hz";
    }

    public static String hzText(float hz) {
        String s = String.format(Locale.ROOT, "%.3f", hz);
        s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        return s.replace('.', ',');
    }

    public static String fpsText(float fps) { return fps > 0 ? hzText(fps) : "?"; }
}
