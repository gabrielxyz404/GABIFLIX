package io.github.gabrielxyz404.gabiflix;

import java.util.regex.Pattern;

/**
 * Que vista leva o vídeo na TV. Sem Android (testado na JVM).
 *
 * A TV usa a TextureView (o Fire TV já deixou o vídeo preto, só com som, com a SurfaceView quando os controlos desapareciam), mas o Fire TV desenha as
 * vistas normais da app numa tela de 1080p: um 4K por TextureView é reduzido a 1080p e o HDR não chega à TV. A SurfaceView é uma camada própria, que
 * o ecrã mostra na resolução do vídeo. Por isso: SurfaceView SÓ quando a faixa tem 4K ou a fonte diz HDR, e com a guarda abaixo: se nos primeiros
 * segundos não aparecerem quadros (ou o libVLC avisar de um erro de vídeo), volta-se à TextureView no mesmo ponto do filme e a SurfaceView fica de fora.
 */
public final class Video4k {
    private Video4k() {}

    /** a SurfaceView só serve quando a imagem tem 4K (2000 px de altura ou 3000 de largura, como em {@link SourceRes#isNot4k}) ou a fonte diz que é HDR */
    public static boolean wantSurface(int width, int height, boolean hdrClaimed) {
        boolean known = width > 0 && height > 0;
        return (known && !SourceRes.isNot4k(width, height)) || hdrClaimed;
    }

    /** a fonte já diz 4K ou HDR: abre-se logo na SurfaceView, sem esperar pelas faixas (esperar obrigava a reabrir o filme do zero) */
    public static boolean surfaceFromStart(boolean claims4k, boolean hdrClaimed) { return claims4k || hdrClaimed; }

    /** abaixo disto o que toca não é o filme (vídeo de aviso do debrid): a resolução medida não se regista */
    public static final long REAL_MIN_MS = 180_000L;

    private static final String W = "a-z0-9\\u00e0-\\u00ff";
    private static final Pattern HDR = Pattern.compile("(?<![" + W + "])(?:hdr10\\+?|hdr|dv|dovi|dolby[ ._\\-]?vision|hlg)(?![" + W + "])", Pattern.CASE_INSENSITIVE);

    /** a fonte (nome, descrição, ficheiro) diz HDR, Dolby Vision ou HLG; "HDRip" e "HDTV" não são HDR */
    public static boolean claimsHdr(String... texts) {
        StringBuilder b = new StringBuilder();
        if (texts != null) for (String t : texts) if (t != null) { if (b.length() > 0) b.append('\n'); b.append(t); }
        return HDR.matcher(b).find();
    }

    /** depois de quantas falhas seguidas a SurfaceView deixa de ser tentada neste aparelho */
    public static final int MAX_FAILS = 2;

    /** a guarda da troca para SurfaceView */
    public static final class Guard {
        public static final int WAIT = 0, OK = 1, FALL_BACK = 2;
        /** quadros mostrados que provam que a vista desenha; tempo ativo (sem buffering nem pausa) sem eles que a dá como preta; vout a zero que a dá como perdida */
        public static final long OK_FRAMES = 3, GIVE_UP_MS = 6000, VOUT_GONE_MS = 2500;
        private long activeMs = 0, voutGoneMs = 0;
        private final long frames0;
        private boolean errored = false;

        /** frames0: os quadros já mostrados na altura da troca */
        public Guard(long frames0) { this.frames0 = frames0; }

        /** o libVLC avisou de um erro (EncounteredError, ou o vout/superfície perdeu-se) */
        public void error() { errored = true; }

        /**
         * Um passo de {@code dtMs}. {@code active} = o filme está a tocar e sem buffering (senão o tempo não conta: uma ligação lenta não é uma vista preta);
         * {@code frames} = quadros mostrados até agora; {@code vouts} = saídas de vídeo do libVLC (0 = sem imagem).
         */
        public int step(long dtMs, boolean active, long frames, int vouts) {
            if (errored) return FALL_BACK;
            if (frames - frames0 >= OK_FRAMES) return OK;
            if (!active) return WAIT;
            activeMs += dtMs;
            if (vouts <= 0 && activeMs > 1000) voutGoneMs += dtMs; else voutGoneMs = 0;
            if (voutGoneMs >= VOUT_GONE_MS) return FALL_BACK;
            return activeMs >= GIVE_UP_MS ? FALL_BACK : WAIT;
        }
    }
}
