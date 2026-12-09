package io.github.gabrielxyz404.gabiflix.audiosync;

/**
 * "Ficheiro de aviso" (v4/B2): o vídeo curto que alguns serviços devolvem no lugar do filme quando o ficheiro não está pronto (dura ~10 s, ocupa poucas centenas de KB).
 * No teste real de 100 títulos, 5 dos 6 erros eram "o áudio veio curto (10 s de 90 s)" com 0,4 a 0,5 MB lidos: não era uma falha de captura, era o ficheiro inteiro. Tratado como falha,
 * o CaptureFill continuava a pedir o resto e a configuração alternativa (~20 s perdidos por janela).
 * Regra GENÉRICA, sem nomes de serviços: compara a duração REAL do ficheiro (ou o que a captura provou dele) com a duração ESPERADA do título/episódio. Sem Android; o Mac tem o mesmo
 * código (AudioSourceNotice.swift) e os mesmos vetores de paridade.
 */
public final class SourceNotice {
    private SourceNotice() {}

    /** só se decide com um título de duração esperada >= isto (abaixo disso, um vídeo curto é normal) */
    public static final long MIN_EXPECTED_MS = 15 * 60_000L;
    /** um aviso dura pouco: no máximo isto e no máximo 1/10 do título */
    public static final long MAX_NOTICE_MS = 180_000L;
    /** pelo tamanho (sem duração): um título de >= 20 min em menos de isto não é o filme */
    public static final long MIN_EXPECTED_FOR_SIZE_MS = 20 * 60_000L;
    public static final long TINY_BYTES = 12L << 20;
    /** uma captura que acabou em "fim" depois de ler menos disto da rede: o ficheiro é minúsculo (uma janela inteira de um filme lê dezenas de MB) */
    public static final long SMALL_READ_BYTES = 8L << 20;

    /** a duração real do ficheiro (ms; <= 0 = desconhecida) é muito inferior à esperada */
    public static boolean byDuration(long realMs, long expectedMs) {
        return realMs > 0 && expectedMs >= MIN_EXPECTED_MS && realMs <= MAX_NOTICE_MS && realMs * 10 <= expectedMs;
    }

    /** o tamanho (bytes; <= 0 = desconhecido) é incompatível com a duração esperada */
    public static boolean bySize(long sizeBytes, long expectedMs) {
        return sizeBytes > 0 && expectedMs >= MIN_EXPECTED_FOR_SIZE_MS && sizeBytes < TINY_BYTES;
    }

    /** v4 passo 3 / E1: o início do ficheiro leu menos de 64 KiB ("início do arquivo curto (N bytes)" no cálculo do hash): o ficheiro todo é isso, e o tamanho fica desconhecido (bySize não decide) */
    public static boolean byHashError(String error, long expectedMs) {
        if (error == null || expectedMs < MIN_EXPECTED_FOR_SIZE_MS || !error.startsWith("início do arquivo curto (")) return false;
        try {
            int a = error.indexOf('(') + 1, b = error.indexOf(" bytes)");
            if (b <= a) return false;
            long n = Long.parseLong(error.substring(a, b).trim());
            return n >= 0 && n < 65536;
        } catch (NumberFormatException e) { return false; }
    }

    /**
     * A captura acabou ("fim", o fluxo acabou: não é erro nem prazo) com muito menos áudio do que o pedido, depois de ler muito pouco da rede: o ficheiro todo é isto.
     * @param gotMs   o áudio que já veio para este pedido (as partes juntas)
     * @param wantMs  o que se pedia
     * @param bytes   bytes lidos da rede por esta captura (<= 0 = o leitor não disse: nada se conclui)
     */
    public static boolean byCapture(String end, long gotMs, long wantMs, long bytes, long expectedMs) {
        return "fim".equals(end) && expectedMs >= MIN_EXPECTED_MS && wantMs >= 20_000 && gotMs < wantMs / 2 && gotMs <= MAX_NOTICE_MS && gotMs * 10 <= expectedMs
                && bytes > 0 && bytes < SMALL_READ_BYTES;
    }

    /** frase para o registo e para o relatório (sem endereços) */
    public static String message(long shownMs) {
        return "fonte indisponível: o ficheiro é um vídeo de aviso (" + shownMs / 1000 + " s)";
    }
}
