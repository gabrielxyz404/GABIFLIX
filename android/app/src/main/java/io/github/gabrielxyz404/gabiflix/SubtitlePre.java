package io.github.gabrielxyz404.gabiflix;

import java.util.Locale;

/**
 * Escolha da legenda ANTES de o filme tocar (pré-arranque) e a verificação única a meio. Lógica PURA e GENÉRICA (sem Android): o Mac tem o mesmo código
 * (mac/Sources/SubtitlePre.swift) e os mesmos vetores (tools/legenda-pre/vectors.txt).
 *
 * 1) No máximo {@link #MAX_PT} legendas PT por título, ordenadas pela compatibilidade com o ficheiro: hash 'h' > mesma release > fps compatível > resto
 *    (PT-PT antes de PT-BR em empate, depois a ordem do addon).
 * 2) Com a duração do ficheiro: a legenda cujo fim bate com ela fica à frente; uma legenda de OUTRO fps (declarado pelo addon) só é reescalada com PROVA
 *    (a duração só se explica por uma razão de fps, nunca por 1; legenda do hash nunca é mexida).
 * 3) A meio do filme (45 a 55 %) corre UMA reverificação pelo áudio.
 */
public final class SubtitlePre {
    private SubtitlePre() {}

    public static final int MAX_PT = 5;
    /** a espera máxima pelo resultado do pré-arranque; depois arranca-se como sempre e aplica-se quando chegar */
    public static final long PRE_WAIT_MS = 600;
    /** o pré-arranque (troca de fonte) só vale nos primeiros segundos de reprodução: depois disso quem decide é o motor de áudio */
    public static final long PRE_SWAP_MAX_POS_MS = 120_000;
    /** a verificação a meio: janela da posição (fração da duração) e duração mínima do conteúdo */
    public static final double MID_FROM = 0.45, MID_TO = 0.55;
    public static final long MID_MIN_DURATION_MS = 20 * 60_000L;
    public static final int MID_MAX_WINDOWS = 2;

    // ---------- 1) ordem pelos metadados (antes de descarregar) ----------

    /** a taxa de quadros que o nome do ficheiro sugere: 23976 (BluRay/WEB/remux), 25000 (HDTV/PAL/25fps), 0 = não se sabe */
    public static int fileFpsHint(String name) {
        if (name == null) return 0;
        String v = name.toLowerCase(Locale.ROOT);
        boolean f25 = v.contains("25fps") || v.contains("hdtv") || v.contains(".pal") || v.contains(" pal") || v.contains("-pal");
        boolean f23 = v.contains("bluray") || v.contains("blu-ray") || v.contains("brrip") || v.contains("bdrip") || v.contains("web") || v.contains("23.976") || v.contains("remux");
        if (f25 == f23) return 0;
        return f25 ? 25000 : 23976;
    }

    /** 23,976 e 24 são a mesma família (0,1 %: nenhuma duração as distingue) */
    static boolean sameFps(int a, int b) {
        if (a == b) return true;
        return a > 0 && b > 0 && Math.abs(a - b) <= 30;   // 23976, 23980 e 24000 são a mesma família; 25000 nunca
    }

    /** a família de fps de uma legenda: 24 (23,976/24), 25, o próprio valor, ou 0 = desconhecida */
    static int fpsFamily(int f) {
        if (f <= 0) return 0;
        if (sameFps(f, 24000) || sameFps(f, 23976)) return 24;
        if (Math.abs(f - 25000) <= 30) return 25;
        return f;
    }

    /** 0 = hash 'h'; 1 = mesma release que o ficheiro; 2 = fps compatível (ou desconhecido); 3 = fps incompatível */
    public static int tier(boolean hash, double nameSim, int subFps, int fileFpsHint) {
        if (hash) return 0;
        if (nameSim >= 0.6) return 1;
        if (subFps > 0 && fileFpsHint > 0 && !sameFps(subFps, fileFpsHint)) return 3;
        return 2;
    }

    /**
     * Os índices das legendas pela ordem de preferência, no máximo {@code max}. Estável: dentro do mesmo nível PT-PT antes de PT-BR (variant 0 = PT-PT, 1 = resto),
     * depois a ordem em que o addon as trouxe. Todos os arrays têm o mesmo tamanho.
     */
    public static int[] order(boolean[] hash, double[] nameSim, int[] subFps, int[] variant, int fileFpsHint, int max) {
        int n = hash.length;
        Integer[] idx = new Integer[n];
        int[] key = new int[n];
        for (int i = 0; i < n; i++) { idx[i] = i; key[i] = tier(hash[i], nameSim[i], subFps[i], fileFpsHint) * 4 + (variant[i] == 0 ? 0 : 1); }
        java.util.Arrays.sort(idx, (a, b) -> key[a] != key[b] ? Integer.compare(key[a], key[b]) : Integer.compare(a, b));
        int m = Math.min(n, max);
        int[] sel = new int[m];
        for (int i = 0; i < m; i++) sel[i] = idx[i];
        // diversidade de fps (v1.0.191, Rocky IV): o nome do ficheiro sugere o fps mas não o prova; uma família de fps com legendas fora das m primeiras (no máximo 2 famílias)
        // fica representada pela sua melhor, no lugar da última legenda que não é do hash nem a única da sua família. Só depois, com a duração, se sabe qual serve.
        if (n > m && m >= 3) {
            int added = 0;
            for (int j = m; j < n && added < 2; j++) {
                int fam = fpsFamily(subFps[idx[j]]);
                if (fam == 0) continue;
                boolean present = false;
                for (int k = 0; k < m; k++) if (fpsFamily(subFps[sel[k]]) == fam) { present = true; break; }
                if (present) continue;
                int evict = -1;
                for (int k = m - 1; k >= 0; k--) {
                    if (hash[sel[k]]) continue;
                    int fk = fpsFamily(subFps[sel[k]]);
                    int same = 0;
                    for (int q = 0; q < m; q++) if (fpsFamily(subFps[sel[q]]) == fk) same++;
                    if (fk != 0 && same <= 1) continue;
                    evict = k; break;
                }
                if (evict < 0) continue;
                sel[evict] = idx[j];
                added++;
            }
            // a ordem final volta a ser a da chave (estável)
            Integer[] fin = new Integer[m];
            for (int i = 0; i < m; i++) fin[i] = sel[i];
            java.util.Arrays.sort(fin, (a, b) -> key[a] != key[b] ? Integer.compare(key[a], key[b]) : Integer.compare(a, b));
            for (int i = 0; i < m; i++) sel[i] = fin[i];
        }
        return sel;
    }

    /** a variante PT pelo código do idioma do addon (antes de ler o texto): "por" = PT-PT (0), "pob" e afins = PT-BR (1) */
    public static int variantOfLang(String lang) {
        if (lang == null) return 1;
        String l = lang.toLowerCase(Locale.ROOT);
        return l.equals("por") || l.equals("pt") || l.equals("pt-pt") ? 0 : 1;
    }

    // ---------- 2) com a duração do ficheiro ----------

    /** 1 = o fim da legenda bate com a duração do ficheiro (sob alguma razão de fps conhecida); -1 = não bate; 0 = não se sabe (a mesma regra da matriz de fontes) */
    public static int durFit(long realMs, long subEndMs, int subFps) { return SourceVersion.fit(realMs, subEndMs, subFps); }

    /** o fim da legenda (sem escala nenhuma) é compatível com a duração do ficheiro: acaba um pouco antes (créditos) ou, no máximo, a tolerância depois */
    public static boolean endsAt(long realMs, long subEndMs) {
        if (realMs < SourceVersion.MIN_REAL_MS || subEndMs <= 0) return false;
        double d = realMs - subEndMs;
        return d >= -SourceVersion.tolMs(realMs) && d <= SourceVersion.CREDITS_TAIL_MS;
    }

    private static final int[] STD_FPS = {23976, 24000, 25000};

    /**
     * A razão a multiplicar nos tempos da legenda (fps_legenda / fps_ficheiro) quando a duração a PROVA; 0 = sem prova (não mexer).
     * Prova: fps declarado padrão; a razão 1 NÃO explica a duração; alguma razão para outro fps do ficheiro explica (a que explica melhor ganha; 23,976 e 24 contam como um só);
     * o nome do ficheiro, se sugere um fps, não a contradiz. Nunca se aplica a legenda do hash (quem chama exclui).
     */
    public static double scaleProof(long realMs, long subEndMs, int subFps, int fileFpsHint) {
        if (realMs < SourceVersion.MIN_REAL_MS || subEndMs <= 0 || subFps <= 0) return 0;
        boolean std = false;
        for (int f : STD_FPS) if (f == subFps) std = true;
        if (!std) return 0;
        long tol = SourceVersion.tolMs(realMs);
        if (endsAt(realMs, subEndMs)) return 0;   // já bate sem escala
        double best = 0, bestAbs = Double.MAX_VALUE;
        for (int f : STD_FPS) {
            if (sameFps(f, subFps)) continue;
            if (fileFpsHint > 0 && !sameFps(f, fileFpsHint)) continue;
            double r = subFps / (double) f;
            double diff = realMs - subEndMs * r;
            if (diff >= -tol && diff <= SourceVersion.CREDITS_TAIL_MS && Math.abs(diff) < bestAbs) { best = r; bestAbs = Math.abs(diff); }
        }
        return best;
    }

    /**
     * Com o fps REAL do contentor (ctrClass: 24 = ritmo do filme e telecine NTSC, 25 = PAL, 0 = não se sabe; ver HeaderInfo.fpsClassOf). Duas explicações podem competir: a escala
     * conhecida (o fim, já escalado, bate com créditos normais) e o "genérico longo" (o fim bate SEM escala com até LOOSE_TAIL_MS de créditos). Uma legenda PAL (25 fps) num
     * filme de 23,976 fps de 90 a 120 min acaba 230 a 300 s antes do fim: cabe no genérico longo! Quando competem decide o contentor: só se aplica a escala se o fps declarado da
     * legenda é de OUTRA família que o do contentor; sem contentor, não se aplica (sem prova). Se só a escala explica, a duração prova-a, como sempre.
     */
    public static double scaleProof(long realMs, long subEndMs, int subFps, int fileFpsHint, int ctrClass) {
        if (realMs < SourceVersion.MIN_REAL_MS || subEndMs <= 0 || subFps <= 0) return 0;
        boolean std = false;
        for (int f : STD_FPS) if (f == subFps) std = true;
        if (!std) return 0;
        long tol = SourceVersion.tolMs(realMs);
        if (endsAt(realMs, subEndMs)) return 0;   // já bate sem escala
        double dl = realMs - (double) subEndMs;
        boolean looseUnscaled = dl >= -tol && dl <= LOOSE_TAIL_MS;
        int dc = HeaderInfo.fpsClassOf(subFps);
        if (ctrClass > 0) {
            fileFpsHint = ctrClass == 25 ? 25000 : 23976;   // o contentor manda no nome do ficheiro
            if (dc == ctrClass) return 0;                    // o fps declarado já é o do contentor: a escala não tem de onde vir
        }
        double best = 0, bestAbs = Double.MAX_VALUE;
        for (int f : STD_FPS) {
            if (sameFps(f, subFps)) continue;
            if (fileFpsHint > 0 && !sameFps(f, fileFpsHint)) continue;
            double r = subFps / (double) f;
            double diff = realMs - subEndMs * r;
            if (diff >= -tol && diff <= SourceVersion.CREDITS_TAIL_MS && Math.abs(diff) < bestAbs) { best = r; bestAbs = Math.abs(diff); }
        }
        if (best > 0 && looseUnscaled && ctrClass <= 0) return 0;   // as duas explicações competem e nada as desempata: sem prova, não se aplica
        return best;
    }

    /** depois do fim da última fala os créditos podem durar mais do que CREDITS_TAIL_MS (Rocky IV: ~290 s): só para ORDENAR (nunca para aplicar escala), vale até aqui */
    public static final long LOOSE_TAIL_MS = 330_000L;

    /**
     * Quão bem o fim da legenda explica a duração do ficheiro, a ESCALA SÓ COMO ÚLTIMO RECURSO: 0 = bate sem escala (créditos normais); 1 = bate sem escala com créditos longos
     * (até LOOSE_TAIL_MS); 2 = só bate com uma razão de fps (escala); 3 = só bate com escala e créditos longos; 4 = não bate; -1 = não se sabe. Razões a menos de 0,15 % de 1
     * (24 x 23,976) contam como sem escala.
     */
    public static int endTier(long realMs, long subEndMs, int subFps) { return endTier(realMs, subEndMs, subFps, 0, 0); }

    /**
     * Como endTier, mas com o fps real do contentor (ctrClass) e a escala PROVADA pelo consenso (proven: a razão exata para o ficheiro; 0 = sem prova). O erro que isto corrige:
     * LOOSE_TAIL_MS (5,5 min) é maior do que a diferença de fim de uma legenda de 25 fps num filme de 23,976 fps de 90 a 120 min (230 a 300 s), por isso uma legenda PAL era
     * classificada "bate sem escala, com genérico longo" (nível 1) em vez de "só bate com escala" (nível 2). Quando as duas explicações competem decide, por esta ordem:
     * a escala provada pelo consenso; o fps do contentor contra o fps declarado da legenda; sem nenhuma das duas, fica o nível 1 mas NUNCA se aplica escala (quem aplica é scaleProof).
     */
    public static int endTier(long realMs, long subEndMs, int subFps, int ctrClass, double proven) {
        if (realMs < SourceVersion.MIN_REAL_MS || subEndMs <= 0) return -1;
        long tol = SourceVersion.tolMs(realMs);
        if (proven > 0) {
            double d = realMs - subEndMs * proven;
            boolean strict = d >= -tol && d <= SourceVersion.CREDITS_TAIL_MS, loose = d >= -tol && d <= LOOSE_TAIL_MS;
            boolean unity = Math.abs(proven - 1.0) < 0.0015;
            return unity ? (strict ? 0 : loose ? 1 : 4) : (strict ? 2 : loose ? 3 : 4);
        }
        boolean us = false, ul = false, ss = false, sl = false;
        for (double r : SourceVersion.subRatios(subFps)) {
            double d = realMs - subEndMs * r;
            boolean strict = d >= -tol && d <= SourceVersion.CREDITS_TAIL_MS, loose = d >= -tol && d <= LOOSE_TAIL_MS;
            if (Math.abs(r - 1.0) < 0.0015) { us |= strict; ul |= loose; } else { ss |= strict; sl |= loose; }
        }
        if (!us && ul && ss && ctrClass > 0) {
            int dc = HeaderInfo.fpsClassOf(subFps);
            if (dc != 0 && dc != ctrClass) return 2;   // o contentor diz que o fps declarado não é o do ficheiro: é a escala que explica
        }
        return us ? 0 : ul ? 1 : ss ? 2 : sl ? 3 : 4;
    }

    /** o ajuste da nota (menor = melhor) pelo nível de endTier: sem escala vale mais do que com escala; -1 = nada */
    public static double tierAdj(int tier) {
        switch (tier) { case 0: return -0.05; case 1: return -0.03; case 2: return -0.01; case 3: return 0.01; case 4: return 0.04; default: return 0; }
    }

    /** o peso de uma legenda como referência de fim (a escolha da referência no ranking): sem escala pesa mais do que um grupo de 2 */
    public static double refBonus(int tier) {
        switch (tier) { case 0: return 2.0; case 1: return 1.5; case 2: return 0.5; default: return 0; }
    }

    /** o ajuste da nota (menor = melhor) por a duração: bate = bónus; não bate = penalização; a legenda do hash fica sempre à frente das outras (ver {@link #hashFirst}) */
    public static double scoreAdj(int fit) { return fit > 0 ? -0.04 : fit < 0 ? 0.04 : 0; }

    /** a legenda do hash fica à frente, a não ser que o fim dela prove que NÃO é deste ficheiro (fit -1) */
    public static boolean hashFirst(boolean hash, int fit) { return hash && fit >= 0; }

    /** o índice da legenda mais compatível com a duração (fit 1; a do hash primeiro, depois a de menor posição); -1 = nenhuma é de confiança */
    public static int bestIndex(long realMs, long[] ends, int[] fps, boolean[] hash) {
        int[] row = new int[ends.length];
        for (int j = 0; j < ends.length; j++) row[j] = durFit(realMs, ends[j], fps != null && j < fps.length ? fps[j] : 0);
        return SourceVersion.bestSub(row, hash);
    }

    // ---------- fonte de outra versão ANTES de tocar ----------

    /**
     * Vale a pena o pré-arranque pedir o runtime do catálogo? Só se nenhuma legenda do hash existe (o hash prova que o ficheiro é aquele) e a duração do ficheiro não
     * é explicada por nenhuma legenda (pelo menos 2 com fim conhecido: com uma só não há prova). Filmes apenas.
     */
    public static boolean preVersionWorth(long realMs, long[] ends, int[] fps, boolean anyHash, boolean series) {
        if (series || anyHash || ends == null || ends.length < 2) return false;
        return SourceVersion.worthAsking(realMs, ends, fps, false, false);
    }

    /** a troca antes de tocar só aceita uma fonte cuja duração BATE com o catálogo (fit > 0): desconhecida não chega (ao contrário da troca depois da recusa do áudio) */
    public static boolean swapTargetOk(int fitExpected) { return fitExpected > 0; }

    // ---------- 3) verificação a meio ----------

    /** é a hora da verificação a meio (uma vez): posição entre 45 e 55 % da duração, conteúdo com 20 min ou mais */
    public static boolean midDue(long posMs, long durMs, boolean done) {
        if (done || durMs < MID_MIN_DURATION_MS || posMs <= 0) return false;
        double f = posMs / (double) durMs;
        return f >= MID_FROM && f <= MID_TO;
    }

    /** a posição (ms) onde captura a 2.ª janela, se houver: 150 s depois da primeira, sem passar dos 60 % (só vale mexer com as DUAS janelas a concordar) */
    public static long midSecondWindow(long firstMs, long durMs) {
        long p = firstMs + 150_000L;
        return p <= durMs * 0.60 ? p : -1;
    }

    /** corrige-se a meio só com prova: o veredito final é CHANGE (forte, ou a mesma proposta nas duas janelas) e as duas janelas foram lidas; salto até 120 s e com pausa onde aplicar */
    public static boolean midApply(boolean change, int windows, double jumpMs, boolean hasGap) {
        return change && windows >= 2 && hasGap && Math.abs(jumpMs) <= 120_000;
    }
}
