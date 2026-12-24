package io.github.gabrielxyz404.gabiflix;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * "Fonte de outra versão": a duração REAL do ficheiro (lida do cabeçalho antes de tocar, ou do leitor depois) não é explicada pela duração do título
 * (runtime do catálogo) nem pelo fim das legendas candidatas, sob nenhuma razão de fps conhecida. Caso real: "Rocky IV" (1985, 91 min) servido com o
 * recorte de 2021 "Rocky vs Drago" (5632 s); as legendas de 1985 acabam entre 4988 s e 5386 s e nunca poderiam acertar.
 * Lógica PURA e GENÉRICA (sem Android, sem nomes de filmes/serviços). O Mac tem o mesmo código (mac/Sources/SourceVersion.swift) e os mesmos vetores
 * (tools/versao-fonte/vectors.txt). Nunca decide sozinha uma troca: quem chama junta a recusa do áudio e as regras de segurança (otherVersion).
 */
public final class SourceVersion {
    private SourceVersion() {}

    /** só se decide com um título de duração esperada >= isto (curtas-metragens e extras variam) e um ficheiro >= MIN_REAL (abaixo é o "ficheiro de aviso") */
    public static final long MIN_EXPECTED_MS = 30 * 60_000L, MIN_REAL_MS = 10 * 60_000L;
    /** tolerância depois da melhor razão: só é "diferente" se passar de AMBAS (90 s e 1,5 %) */
    public static final long ABS_TOL_MS = 90_000L;
    public static final double REL_TOL = 0.015;
    /** depois da última fala de uma legenda o ficheiro ainda pode ter créditos: no máximo isto (o runtime do catálogo já inclui os créditos; isto só vale para ele estar errado) */
    public static final long CREDITS_TAIL_MS = 150_000L;
    /** fps de ficheiros comuns (milésimos) */
    static final int[] FILE_FPS = {23976, 24000, 25000};
    /** ficheiro / runtime nominal: ao ritmo do filme (1) ou acelerado para PAL (23,976/25 e 24/25). O sentido contrário (ficheiro 4 % MAIS LONGO) é justamente a assinatura de outro recorte */
    static final double[] EXPECTED_RATIOS = {1.0, 23.976 / 25.0, 24.0 / 25.0};
    static final double[] UNKNOWN_SUB_RATIOS = {1.0, 23.976 / 25.0, 24.0 / 25.0};

    public static long tolMs(long realMs) { return Math.max(ABS_TOL_MS, Math.round(REL_TOL * realMs)); }

    /** a duração do ficheiro é explicada pelo runtime do catálogo (com a razão de fps que melhor serve)? */
    public static boolean explainedByExpected(long realMs, long expectedMs) {
        if (realMs <= 0 || expectedMs <= 0) return false;
        long tol = tolMs(realMs);
        for (double r : EXPECTED_RATIOS) if (Math.abs(realMs - expectedMs * r) <= tol) return true;
        return false;
    }

    /** razões ficheiro/legenda possíveis para uma legenda de fps declarado (0 = desconhecido) */
    static double[] subRatios(int subFpsMilli) {
        if (subFpsMilli <= 0) return UNKNOWN_SUB_RATIOS;
        double[] out = new double[FILE_FPS.length + 1];
        for (int i = 0; i < FILE_FPS.length; i++) out[i] = subFpsMilli / (double) FILE_FPS[i];
        out[FILE_FPS.length] = 1.0;
        return out;
    }

    /** o ficheiro acaba pouco depois da última fala da legenda (sob alguma razão de fps)? */
    public static boolean explainedBySub(long realMs, long subEndMs, int subFpsMilli) {
        if (realMs <= 0 || subEndMs <= 0) return false;
        long tol = tolMs(realMs);
        for (double r : subRatios(subFpsMilli)) {
            double end = subEndMs * r, diff = realMs - end;
            if (diff >= -tol && diff <= CREDITS_TAIL_MS) return true;
        }
        return false;
    }

    public static boolean explainedByAnySub(long realMs, long[] subEndMs, int[] subFps) {
        if (subEndMs == null) return false;
        for (int i = 0; i < subEndMs.length; i++) if (explainedBySub(realMs, subEndMs[i], subFps != null && i < subFps.length ? subFps[i] : 0)) return true;
        return false;
    }

    /** verificação local (sem rede): vale a pena pedir o runtime do catálogo? Só se nenhuma legenda explica a duração */
    public static boolean worthAsking(long realMs, long[] subEndMs, int[] subFps, boolean series, boolean subOk) {
        if (series || subOk || realMs < MIN_REAL_MS) return false;
        if (subEndMs == null || subEndMs.length == 0) return false;
        return !explainedByAnySub(realMs, subEndMs, subFps);
    }

    /**
     * O veredito: o ficheiro é provavelmente OUTRA VERSÃO do filme. Séries: nunca (os episódios variam). Legenda que acertou (ou que o utilizador mexeu): nunca.
     * Sem runtime do catálogo: nunca (não há com que comparar). Só vale juntando a recusa do áudio (audioRefused) em quem chama.
     */
    public static boolean otherVersion(long realMs, long expectedMs, long[] subEndMs, int[] subFps, boolean series, boolean subOk) {
        if (series || subOk || realMs < MIN_REAL_MS || expectedMs < MIN_EXPECTED_MS) return false;
        if (explainedByExpected(realMs, expectedMs)) return false;
        return !explainedByAnySub(realMs, subEndMs, subFps);
    }

    // ---------- o texto de estado do motor de áudio ----------

    /** o motor recusou a legenda por "não casa" (e não por rede lenta, cortes, poucas falas...). O texto vem de Decision.java e do motor; só estes dois começos contam */
    public static boolean audioRefusedText(String status) {
        if (status == null) return false;
        return status.startsWith("Sem confiança: o áudio não confirma") || status.startsWith("Já conferida pelo áudio: sem confiança nesta legenda");
    }

    /** o motor confirmou a legenda (certa, acertada, por partes): desliga a regra para sempre nesta sessão */
    public static boolean audioAcceptedText(String status) {
        if (status == null) return false;
        return status.startsWith("Legenda conferida pelo áudio") || status.startsWith("Legenda acertada pelo áudio") || status.startsWith("Mantive o seu ajuste manual");
    }

    // ---------- marcas de outra versão no nome ----------

    private static final Pattern MARK = Pattern.compile("(?<![a-z0-9])(director'?s?[ ._-]?cut|extended|unrated|uncut|final[ ._-]?cut|redux|ultimate[ ._-]?(cut|edition)|special[ ._-]?edition|vs\\.?|versus|remaster(ed)?|imax)(?![a-z0-9])");

    /** a marca de outra versão que o nome da fonte traz e o título do catálogo não ("" = nenhuma) */
    public static String versionMark(String srcText, String catalogTitle) {
        String s = norm(srcText), t = norm(catalogTitle);
        java.util.regex.Matcher m = MARK.matcher(s);
        while (m.find()) {
            String g = m.group(1);
            if (g.equals("vs.") ) g = "vs";
            if (!t.contains(g.replace('.', ' ').trim())) return g;
        }
        return "";
    }

    private static String norm(String x) { return x == null ? "" : x.toLowerCase(Locale.ROOT).replace('’', '\'').replace('_', ' '); }

    /** a posição nova ao trocar para uma fonte do tamanho do catálogo: proporcional (a cena fica no mesmo sítio); sem razoável, o mesmo tempo */
    public static long mapPosition(long posMs, long realMs, long expectedMs) {
        if (posMs <= 0 || realMs <= 0 || expectedMs <= 0) return Math.max(0, posMs);
        double k = expectedMs / (double) realMs;
        if (k < 0.85 || k > 1.15) return posMs;
        return Math.round(posMs * k);
    }


    // ---------- matriz fonte x legenda (pré-validação antes de tocar) ----------

    /** 1 = a duração do ficheiro bate com a legenda; -1 = não bate (fim da legenda depois do fim do ficheiro, ou créditos impossíveis); 0 = não se sabe */
    public static int fit(long realMs, long subEndMs, int subFpsMilli) {
        if (realMs < MIN_REAL_MS || subEndMs <= 0) return 0;
        return explainedBySub(realMs, subEndMs, subFpsMilli) ? 1 : -1;
    }

    /** 1 = a duração bate com o runtime do catálogo; -1 = não bate; 0 = não se sabe (sem runtime ou título curto) */
    public static int fitExpected(long realMs, long expectedMs) {
        if (realMs < MIN_REAL_MS || expectedMs < MIN_EXPECTED_MS) return 0;
        return explainedByExpected(realMs, expectedMs) ? 1 : -1;
    }

    /**
     * A matriz: m[i][j] = fit da fonte i (duração em realMs[i]; <= 0 = não sondada) com a legenda j. Séries: tudo 0 (os episódios variam; só vale a regra pós-arranque, com a recusa do áudio).
     */
    public static int[][] matrix(long[] realMs, long[] subEndMs, int[] subFps, boolean series) {
        int[][] m = new int[realMs.length][subEndMs.length];
        if (series) return m;
        for (int i = 0; i < realMs.length; i++) for (int j = 0; j < subEndMs.length; j++) m[i][j] = fit(realMs[i], subEndMs[j], subFps == null || j >= subFps.length ? 0 : subFps[j]);
        return m;
    }

    /**
     * A fonte (índice) com legendas compatíveis para o desempate da ordenação: entre as fontes que a lista já põe a par (mesmo grupo de qualidade, em ordem de preferência),
     * a primeira que tenha pelo menos uma legenda com fit 1 e cuja duração não destoe do catálogo; -1 = a preferência atual manda (nenhuma sondada, ou a primeira já serve).
     * A primeira da lista só é trocada se for provadamente incompatível (nenhuma legenda com fit 1 e nenhuma com 0) ou tiver a duração fora do catálogo.
     */
    public static int preferCompatible(int[][] m, long[] realMs, long expectedMs, boolean[] samePool) {
        if (m == null || m.length == 0) return -1;
        boolean firstBad = bad(m[0], realMs[0], expectedMs);
        if (!firstBad) return -1;
        for (int i = 1; i < m.length; i++) {
            if (samePool != null && !samePool[i]) continue;
            if (hasFit(m[i]) && fitExpected(realMs[i], expectedMs) >= 0) return i;
        }
        return -1;
    }

    private static boolean hasFit(int[] row) { for (int v : row) if (v > 0) return true; return false; }
    private static boolean bad(int[] row, long real, long expected) {
        if (real <= 0) return false;
        boolean allNo = row.length > 0;
        for (int v : row) { if (v > 0) return false; if (v != -1) allNo = false; }
        return allNo || fitExpected(real, expected) < 0;
    }

    /** as legendas (índices) a testar pelo motor com esta fonte: as de fit >= 0; se nenhuma serve devolve todas (nunca deixa o motor sem candidatas) */
    public static int[] compatibleSubs(int[] row) {
        int n = 0;
        for (int v : row) if (v >= 0) n++;
        if (n == 0) { int[] all = new int[row.length]; for (int i = 0; i < all.length; i++) all[i] = i; return all; }
        int[] out = new int[n];
        int k = 0;
        for (int i = 0; i < row.length; i++) if (row[i] >= 0) out[k++] = i;
        return out;
    }

    /** a legenda mais compatível: fit 1 primeiro (a do hash, depois a de menor posição); -1 = nenhuma é de confiança */
    public static int bestSub(int[] row, boolean[] hash) {
        int best = -1;
        for (int j = 0; j < row.length; j++) {
            if (row[j] <= 0) continue;
            if (best < 0 || (hash != null && hash[j] && !hash[best])) best = j;
        }
        return best;
    }

    public static final String MESSAGE = "Esta fonte parece ser outra versão do filme; as legendas podem não acertar. Outra fonte";
    /** nenhuma legenda do título bate com a do próprio vídeo (SubtitleSync.otherVideo) */
    public static final String OTHER = "As legendas não batem com este vídeo: pode ser outro episódio ou outra série. Outra fonte";
}
