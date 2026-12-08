package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.Arrays;
import java.util.Locale;

/**
 * Completa uma janela de áudio que a captura entregou CURTA (sem Android; o app e a bancada usam o mesmo código).
 * No teste real de 100 títulos, 5 de 6 erros foram "o áudio veio curto (10 s de 90 s)": o libVLC acabou cedo (fim do fluxo, erro, ligação cortada) e a janela inteira
 * era deitada fora. Agora, quando a captura acaba ANTES do tempo por um motivo anormal (não o prazo), pede-se só o RESTO a partir de onde parou (a mesma ligação não
 * é refeita desde o início) e junta-se; se o conjunto ainda fica abaixo do mínimo útil, tenta-se a janela inteira com a configuração alternativa (decodificação por
 * software). Uma janela cortada pelo prazo/engasgo nunca é completada aqui (o prazo manda). Cada parte fica registada para o relatório saber a causa.
 */
public final class CaptureFill {
    private CaptureFill() {}

    /** uma tentativa de captura: o PCM (16 kHz mono) que veio e porquê acabou */
    public static final class Part {
        public short[] pcm = new short[0];
        /** "fim", "erro do libVLC", "parou", "tempo esgotado", "a leitura parou", "sem dados do servidor", "cancelado"... */
        public String end = "?";
        public double wallS;
        public long bytes = -1;
        /** a captura em si falhou (sem PCM, cancelada, processo caiu) */
        public boolean failed;
    }

    /** captura [startMs, startMs + lenMs) com a configuração cfg (-1 = a normal do aparelho, 1 = alternativa por software); null = cancelado / sem tempo */
    public interface Cap { Part capture(long startMs, long lenMs, int cfg) throws Exception; }

    public interface Stop { boolean now(); }

    public static final class Fill {
        /** o PCM junto (null = não serviu) e se tem o comprimento pedido */
        public short[] pcm;
        public boolean complete;
        /** as partes pedidas e o resumo delas (sem endereços): "1: 10,0 s (erro do libVLC, 8,1 s, 0 MB); 2: ..." */
        public int parts;
        public String trail = "";
        public String fail = "";
        public boolean usedAlt;
        /** v4/B2: o ficheiro é um vídeo de aviso (muito mais curto do que o título): a fonte não serve, não é falha de captura; nada mais se pede */
        public boolean notice;
        /** o áudio que o ficheiro de aviso trouxe (ms) */
        public long noticeMs;
    }

    private static boolean abnormalEnd(String end) {
        return !("tempo esgotado".equals(end) || "cancelado".equals(end) || "interrompido".equals(end));
    }

    /**
     * @param minFrac    fração mínima do pedido que ainda serve (a janela cortada com isto ou mais é válida, mais curta)
     * @param maxParts   no máximo tantas capturas para o mesmo pedido (a 1.ª e as continuações); a tentativa com a configuração alternativa vem a mais
     */
    public static Fill fill(long startMs, long lenMs, Cap cap, double minFrac, int maxParts, Stop stop) throws Exception {
        return fill(startMs, lenMs, cap, minFrac, maxParts, stop, 0);
    }

    /**
     * @param expectedMs duração esperada do título/episódio (ms; 0 = não se sabe): com ela, uma captura que acaba em "fim" depois de poucos segundos e de poucos bytes é o ficheiro
     *                   de aviso inteiro (SourceNotice.byCapture): devolve já {@code notice}, sem pedir o resto nem a configuração alternativa
     */
    public static Fill fill(long startMs, long lenMs, Cap cap, double minFrac, int maxParts, Stop stop, long expectedMs) throws Exception {
        Fill f = new Fill();
        final int want = (int) (16L * lenMs);
        short[] acc = new short[0];
        boolean timedOut = false, network = false;
        int failedParts = 0;
        for (int i = 0; i < maxParts; i++) {
            if (stop != null && stop.now()) { f.fail = "cancelado"; break; }
            long have = acc.length / 16;
            long rem = lenMs - have;
            if (rem < 1000) break;
            long from = (startMs + have) / 10 * 10;
            Part p = cap.capture(from, rem, -1);
            f.parts++;
            if (p == null) { f.trail += (f.trail.isEmpty() ? "" : "; ") + f.parts + ": sem resposta"; f.fail = "cancelado"; break; }
            f.trail += (f.trail.isEmpty() ? "" : "; ") + f.parts + ": " + String.format(Locale.ROOT, "%.1f s (%s, %.1f s, %s)", p.pcm.length / 16000.0, p.end, p.wallS, p.bytes > 0 ? (p.bytes >> 20) + " MB" : "? MB");
            if (p.failed || p.pcm.length == 0) {
                f.fail = p.end;
                if ("sem dados do servidor".equals(p.end) || "a leitura parou".equals(p.end)) network = true;   // a rede é que parou: outra configuração do libVLC não ajuda
                // uma falha rápida pode ser passageira: tenta o mesmo pedido mais uma vez; uma lenta (minutos à espera do servidor) não se repete
                if (!abnormalEnd(p.end) || failedParts++ >= 1 || p.wallS >= 20) break;
                continue;
            }
            if (expectedMs > 0 && SourceNotice.byCapture(p.end, (acc.length + (long) p.pcm.length) / 16, lenMs, p.bytes, expectedMs)) {
                f.notice = true;
                f.noticeMs = (acc.length + (long) p.pcm.length) / 16;
                f.fail = SourceNotice.message(f.noticeMs);
                f.pcm = null;
                return f;
            }
            int take = (int) Math.min(p.pcm.length, 16L * rem + 16L * 150);   // o excesso (> 150 ms) já foi cortado por quem captura; aqui só não passa do pedido
            short[] n = Arrays.copyOf(acc, acc.length + take);
            System.arraycopy(p.pcm, 0, n, acc.length, take);
            acc = n;
            f.fail = "";
            if (acc.length >= 0.97 * want) { f.complete = true; break; }
            if (!abnormalEnd(p.end)) { timedOut = true; break; }   // prazo: a janela fica cortada (serve com >= minFrac), não se insiste
        }
        // o conjunto ficou abaixo do mínimo útil e o motivo foi anormal (não o prazo): a janela inteira com a configuração alternativa (por software)
        if (!f.complete && !timedOut && !network && acc.length < minFrac * want && !(stop != null && stop.now()) && !"cancelado".equals(f.fail)) {
            Part p = cap.capture(startMs, lenMs, 1);
            f.parts++;
            f.usedAlt = true;
            if (p != null) {
                f.trail += "; alt: " + String.format(Locale.ROOT, "%.1f s (%s, %.1f s, %s)", p.pcm.length / 16000.0, p.end, p.wallS, p.bytes > 0 ? (p.bytes >> 20) + " MB" : "? MB");
                if (!p.failed && p.pcm.length > acc.length) { acc = p.pcm.length > want ? Arrays.copyOf(p.pcm, want) : p.pcm; f.fail = ""; if (acc.length >= 0.97 * want) f.complete = true; }
            } else f.trail += "; alt: sem resposta";
        }
        if (acc.length >= minFrac * want) { f.pcm = acc; f.fail = ""; }
        else if (f.fail.isEmpty()) f.fail = "o áudio veio curto (" + acc.length / 16000 + " s de " + lenMs / 1000 + " s)";
        return f;
    }
}
