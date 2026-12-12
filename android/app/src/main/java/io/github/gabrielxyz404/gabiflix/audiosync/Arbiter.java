package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;

/**
 * Legendas v5 / F2: ARBITRAGEM POR HIPÓTESES no áudio. Em vez de ajustar escala + deslocamento livres a poucas janelas, testa um conjunto pequeno de hipóteses
 * H = {grupo g, escala k (razão de fps conhecida), deslocamento global d} (mais a hipótese "SEM CORREÇÃO": o estado atual). Cada bloco de áudio dá uma curva de correlação
 * (z) em função do atraso, contra a máscara de falas do PIVÔ do grupo (qualquer idioma: o consenso por tempos já relaciona as legendas); a hipótese (k, d) prevê, para cada bloco,
 * um atraso (1 - 1/k) * u + d / k. A evidência é a soma de Stouffer das curvas nesses atrasos (blocos da mesma região do filme contam como UM: não são independentes; cada região
 * é limitada), padronizada pelo FUNDO empírico (a mesma soma noutros deslocamentos), mais ln P(k) (a escala 1 é a mais provável).
 * Estados finais: ALREADY_ALIGNED / APPLY / NEED_MORE / REJECT / SEGMENT_MISMATCH. Aplicar mal é pior do que recusar: sem >= 3 regiões independentes e margem sobre a 2.ª hipótese
 * distinta, não se aplica. Cortes (montagem diferente) NÃO se aplicam: detetam-se (SEGMENT_MISMATCH) para recusar ou escolher outra legenda/grupo.
 * Núcleo puro (sem Android): corre em JVM com janelas injetadas.
 */
public final class Arbiter {
    private Arbiter() {}

    public static final int ALREADY_ALIGNED = 0, APPLY = 1, NEED_MORE = 2, REJECT = 3, SEGMENT_MISMATCH = 4;
    public static final String[] STATE = {"ALREADY_ALIGNED", "APPLY", "NEED_MORE", "REJECT", "SEGMENT_MISMATCH"};

    public static final class Params {
        public int frameMs = 40, blockMs = 30_000, lagFrames = 15_000, poolFrames = 1;
        /** blocos de janelas cujos centros distam menos disto (ms) são a MESMA região do filme (não independentes) */
        public double regionGapMs = 150_000;
        /** cada região conta no máximo zCap (e no mínimo zFloor): nenhuma domina */
        public double zCap = 6.0, zFloor = -3.0, capSlope = 0.1;
        /** agregação por região: 0 = soma de Stouffer (z), 1 = razão de verosimilhança de uma mistura (uma região "informativa" tem o pico no atraso previsto com prob. llrPi e z ~ N(llrMu,1);
         *  senão é fundo N(0,1)): uma região que contradiz (música, outro sítio) custa no máximo ln(1-pi), não arrasta as outras */
        public int agg = 1;
        public double llrMu = 2.5, llrPi = 0.6;
        /** razões de fps e o prior de cada uma (a escala do estado atual entra com curPrior) */
        public double[] scales = new Consensus.Params().scales;
        public double[] prior = {0.537634, 0.043011, 0.043011, 0.150538, 0.086022, 0.075269, 0.043011, 0.010753, 0.010753};   // 9 escalas, renormalizado
        public double curPrior = 0.50;
        /** decisão */
        public double zApply = 7.5, margin = 2.5, zSupport = 1.8;
        /** uma região só de janelas curtas (12 s) precisa de mais z para contar como apoio (o acaso passa 1,8 muito mais vezes com tão poucos quadros) */
        public double zSupportShort = 1.2;
        public int minRegions = 3;
        public double minCoverage = 0.25;
        /** correção grande (escala diferente da atual ou deslocamento >= bigShiftMs): evidência mais distribuída */
        public double bigShiftMs = 5000;
        public int bigRegions = 4;
        public double bigCoverage = 0.40;
        /** "sem correção": hipótese a esta distância do estado atual (ms) e escala */
        public double noCorrTolMs = 350, noCorrKEps = 0.0005;
        /** "já certa" não exige cobertura do filme (se está errada, ficar como está não piora nada) */
        public double alreadyCoverage = 0.0;
        /** ALREADY_ALIGNED: com evidência dos inícios de fala e uma correção medida >= isto (ms), aplica-se em vez de deixar (0 = desligado) */
        public double alreadyOnsetTolMs = 0;
        /** antecedência típica de uma legenda humana certa sobre o início da fala, medida com o MESMO VAD: mediana do erro com sinal de -133 ms (9 legendas certas, bancada real, desenvolvimento);
         *  o v4 mantém 250 ms (AudioAligner.onsetLeadMs). O refino por inícios do v5 desconta esta */
        public double leadMs = 130;
        /** o refino (Huber + inícios) só vale se somar no máximo isto à hipótese do árbitro; senão fica a hipótese sem refino */
        public double refineMaxMs = 400;
        /** quando o pivô não passa: testar os outros membros do grupo com a sua máscara (Z e cobertura fortes, a concordar dentro de memberAgreeMs com o referencial do grupo) */
        public boolean memberRetry = true;
        public double memberMinZ = 15, memberMinCov = 0.6, memberAgreeMs = 500;
        /** EXPERIMENTAL (bancada, desligado): voto entre membros. Um membro com cobertura entre memberVoteMinCov e memberMinCov também serve se Z >= memberVoteMinZ e concorda (memberAgreeMs) com pelo menos memberVoteMinAgree outros membros aceites que sejam MAIORIA ESTRITA dos aceites (um membro forte isolado nunca é vencido por uma minoria fraca, nem é aceite sozinho contra a maioria) */
        public boolean memberVote = false;
        /** EXPERIMENTAL (bancada, desligado): escolha de membro. No APPLY, se a legenda ativa só liga ao pivô por um troço parcial ou partido, mostra outro membro PT do grupo com ligação inteira de troço único e qualidade >= */
        public boolean pickWhole = false;
        /** EXPERIMENTAL (bancada, desligado): escolha de membro por prova. No APPLY com a legenda ativa no grupo, cada membro PT é avaliado com a SUA máscara; se a ativa não tem prova própria (ou tem menos de 1/pickEvRatio do Z de outro membro FORTE, memberMinZ/memberMinCov) e esse membro concorda com a hipótese do pivô (memberAgreeMs), mostra-se esse membro */
        public boolean pickEvid = false;
        public double pickEvRatio = 1.5;
        /** pickEvid também quando o membro já escolhido (por rel/variante/n) NÃO é a ativa: avalia-se a escolhida contra os outros */
        public boolean pickEvAny = false;
        /** EXPERIMENTAL (bancada, desligado): `lowcov`. Quando SO a cobertura do bigShift (40 %) bloqueia (cobertura >= lowCovMin), aceita se passam as 3 provas (IQR dos inícios <= lowCovIqrMs com >= lowCovFrac a <= 200 ms da mediana; rho = apoio/regiões com fala >= lowCovRho com 0 contradições e >= 3 regiões de apoio) E a prova leave-one-region-out (loroMargin) */
        public boolean lowCov = false;
        public double lowCovMin = 0.28, lowCovIqrMs = 180, lowCovFrac = 0.60, lowCovRho = 0.75, loroMargin = 1.5;
        /** EXPERIMENTAL (bancada, desligado): `lever`. Escala 1,001/0,999 (|k-1| de 0,0004 a 0,0025) só com braço (1.ª a última região de apoio) >= leverArmFrac da duração e >= leverMinArmMs; 1,0 vs 1,001 a menos de leverMargin pede janelas nos extremos (~10 % e ~88 %); confirmação pelo declive de Huber dos desfasamentos por região (|declive-(k-1)| <= leverSlopeTol e reduz o erro mediano >= leverGainMs) */
        public boolean lever = false;
        public double leverArmFrac = 0.45, leverMargin = 4.0, leverSlopeTol = 0.0003, leverGainMs = 150;
        public long leverMinArmMs = 35L * 60000;
        /** EXPERIMENTAL (bancada, desligado): `determ`. Ordem canónica das legendas antes do consenso (SubIn.key), 1 repetição por janela falhada e a prova LORO como trava de todo o APPLY */
        public boolean determ = false;
        /** EXPERIMENTAL (bancada, desligado): `loro` sozinho: a trava LORO em todo o APPLY */
        public boolean loroGate = false;
        /** EXPERIMENTAL (bancada, desligado): `mscore`. Escolha do membro do grupo vencedor por pontuação (LLR do áudio - 3 contradições - 2 se por partes + 1,5 bordas + 0,5 PT-PT), com preferência pela ativa/PT-PT a menos de mscoreTol nats e 0 contradições */
        public boolean mscore = false;
        public double mscoreTol = 1.5;
        /** mscore em modo sombra (so regista a escolha que faria, nunca troca) e margem de pontuacao para trocar de facto */
        public boolean mscoreShadow = false;
        public double mscoreMargin = 2.0;
        /** lowcov so como VETO (APPLY -> REJECT se falha uma prova; nunca baixa limiares) e o teste de permutacao (K=200, semente fixa, p < 0,01) */
        public boolean lowCovVeto = false, lowCovPerm = false;
        /** determ: politica de janela falhada depois da repeticao: false = saltar a posicao (conta no orcamento); true = usar a proxima posicao pre-definida da lista */
        public boolean detNext = false;
        /** determ sem a trava LORO (so a ordem canonica e a repeticao por janela falhada) */
        public boolean detNoLoro = false;
        /** so a ordem canonica das legendas (sem repeticao) / so a repeticao por janela falhada (sem ordem canonica): para separar os efeitos */
        public boolean detOrder = false, detRetry = false;
        /** estabilidade por subamostras (sem 1/3 do filme de cada vez): se o APPLY so aparece em alguns, NEED_MORE */
        public boolean detStab = false;
        public double memberVoteMinCov = 0.45, memberVoteMinZ = 20;
        public int memberVoteMinAgree = 2;
        /** um APPLY com cobertura < thirdsCoverage só passa com janelas nos 3 terços do filme (pelo menos uma em cada) OU se o consenso diz que a legenda é inteira (sem troços em relação ao pivô); senão NEED_MORE e pede o terço em falta */
        public boolean thirdsRule = true;
        public double thirdsCoverage = 0.60;
        /** troca de membro: nunca se o estado ATUAL da legenda ativa tem apoio (>= swapBlockSupport regiões com e >= zSupport no seu atraso) ou é a 2.ª hipótese a menos de 2*margin da melhor: só se troca quando o estado atual é claramente contrariado */
        public int swapBlockSupport = 2;
        /** a melhor hipótese tem contradições por região: passa à seguinte que cumpra todas as regras com 0 contradições */
        public boolean contraFallthrough = true;
        /** uma região CONTRADIZ a hipótese se tem um pico forte (>= zContra) noutro atraso (a mais de jumpTolFrames) e no atraso previsto não chega a zSupport: música (z baixo) não conta, outro patamar sim */
        public double zContra = 5.0, zContraShort = 1.5;
        public int maxContra = 0;
        /** família 1,001 (24 x 23,976, 30 x 29,97: |k - k'| <= kFamily): se a melhor hipótese tem uma colega da família a menos de famMargin no total, só se aplica com cobertura >= famCoverage (a deriva só se vê com braço longo) */
        public double famMargin = 4.0, famCoverage = 0.55;
        /** EXPERIMENTAL (bancada, desligado): quando Z e margem chegam e NÃO há contradições mas só falta cobertura/apoio/prova da família 1,001, em vez de recusar pede mais janelas (NEED_MORE) enquanto houver regiões livres */
        public boolean coverRetry = false;
        /** EXPERIMENTAL (bancada, desligado): contradição precoce. Se a única coisa que impede é UMA região que contradiz (contradições <= earlyContraMax) e há poucas regiões (< earlyContraRegions), pede mais janelas (NEED_MORE) em vez de dar SEGMENT_MISMATCH logo */
        public boolean earlyContra = false;
        public int earlyContraMax = 1, earlyContraRegions = 6;
        /** EXPERIMENTAL (bancada, desligado): refino fino extra mesmo quando a hipótese está a menos de noCorrTolMs da atual (e no ALREADY): 1 = pico dos inícios sobre TODAS as janelas, 2 = pico dos inícios sobre as janelas longas (o refino de hoje), 3 = mediana dos resíduos por fala sobre todas as janelas; só mexe com |desvio| >= fineMinMs */
        public int fineMode = 0;
        /** EXPERIMENTAL (bancada, desligado = -1: igual a noCorrTolMs): tolerância SÓ da verificação final (depois do refino) a partir da qual uma correção pequena já não se aplica; a hipótese e o ALREADY_ALIGNED continuam com noCorrTolMs */
        public double postTolMs = -1;
        /** EXPERIMENTAL (bancada, desligado): planeamento adaptativo das janelas extra: a janela seguinte escolhe-se onde a melhor e a 2.ª hipótese mais diferem (inícios só da melhor), e quando já não há sítio relaxa o intervalo mínimo (adaptGapMs) e alarga a faixa (±15 %), e continua com frações novas até ao orçamento */
        public boolean adaptPlan = false;
        public double adaptGapMs = 90_000;
        /** EXPERIMENTAL (bancada, desligado): o planeamento NORMAL das janelas extra manda; só quando já não há sítio (planSpread = -1) se relaxa o intervalo (adaptGapMs) e a faixa, e se continua com frações novas. Não escolhe janelas pela 2.ª hipótese, por isso não muda o que já funcionava */
        public boolean adaptFallback = false;
        /** EXPERIMENTAL (bancada, desligado): num APPLY com correção real e cobertura < refineMoreCov, até refineMoreWins janelas extra SÓ para afinar o deslocamento: só valem se a hipótese continua a ser a mesma (mesmo grupo, a menos de refineMoreMaxMs) e APPLY; senão fica a anterior */
        public boolean refineMore = false;
        public double refineMoreCov = 0.60, refineMoreMaxMs = 1000;
        public int refineMoreWins = 3;
        /** EXPERIMENTAL (bancada, desligado): com adaptPlan, um APPLY só vale se a hipótese final coincide com a que LIDERAVA ao entrar na fase das janelas extra (mesmo grupo e, aos tempos 0, 1/2 e fim do pivô, a menos de adaptConfirmMs): as janelas adaptativas nunca viram a decisão, só a confirmam; senão REJECT */
        public boolean adaptConfirm = false;
        public double adaptConfirmMs = 500;
        /** EXPERIMENTAL (bancada, desligado): as janelas alem do orcamento da base v5.1 (capWins = 9 janelas = 3 + 6 extra) so podem CONFIRMAR a hipotese que liderava ao chegar a capWins, nunca virar a decisao: um APPLY final so vale se for o mesmo grupo e a menos de postTolMs (a tolerancia da verificacao final, ja existente) da lider; senao REJECT */
        public boolean capConfirm = false;
        public int capWins = 9;
        /** EXPERIMENTAL (bancada, desligado): num APPLY, uma escala a menos de snapKTol de uma escala física (a mesma família 1,001: 1,00121 em vez de 1,001001) passa à escala física e o deslocamento refaz-se para manter o mesmo mapa no centro das janelas ouvidas (a escala contínua mal medida dá erro de 0,0002 x duração, ~1,5 s ao fim de 2 h) */
        public boolean snapK = false;
        public double snapKTol = 0.0004;
        public double fineMinMs = 60;
        /** F3: janelas CURTAS longe das ouvidas quando o resultado é NEED_MORE (falta de regiões ou de cobertura): até extraWins, de extraLenMs, perto destas frações do filme (0 = desligado: o v5 de F2, 2 janelas longas de cada vez) */
        public int extraWins = 6;
        public long extraLenMs = 20_000;
        /** o refino fino só usa janelas com pelo menos esta duração */
        public long refineMinMs = 30_000;
        public double[] extraFracs = {0.20, 0.50, 0.80, 0.35, 0.65, 0.92};
        /** orçamento de bytes lidos do ficheiro (0 = sem limite) e bytes por segundo de áudio capturado (estimativa; 0 = não conta) */
        public long byteBudget = 0;
        public double bytesPerSec = 0;
        /** NEED_MORE: algum sinal (Z) e ainda há espaço (regiões) */
        public double needMoreZ = 3.5;
        public int maxRegions = 9;
        /** hipóteses da mesma família de escala (|k - k'| <= kFamily) e deslocamento a menos de distinctSepMs são a mesma hipótese; fundo exclui +-bgExcl quadros do pico */
        public double kFamily = 0.0015, distinctSepMs = 2000;
        public int bgExcl = 50;
        /** cortes (SEGMENT_MISMATCH): penalização de salto (em z), tolerância de "mesmo patamar" (quadros), ganho mínimo e apoio mínimo por patamar */
        public double jumpLambda = 4.5;
        public int jumpTolFrames = 8;
        public double mismatchGain = 2.0, mismatchStrongZ = 3.0;
        public int mismatchSupport = 2;
        /** refino robusto na vizinhança (Huber): limite (ms) e c do Huber */
        public double refineClampMs = 250, huberMs = 100;
    }

    /** um bloco de áudio: a curva de z por atraso (índice = lag/frameMs + lagFrames), o centro (ms de vídeo) e a região do filme */
    public static final class Obs {
        public long uMs, winCenterMs;
        public int region, win;
        public float[] z;
        /** bloco de janela curta (menos quadros: o máximo do fundo sobre todos os atrasos é mais alto) */
        public boolean shortBlock;
    }

    /** atribui a região de cada observação (as janelas cujos centros distam < regionGapMs são a mesma região): chamar sempre que chegam janelas novas */
    public static void regionize(java.util.List<Obs> obs, Params P) {
        int n = obs.size();
        Integer[] ord = new Integer[n];
        for (int i = 0; i < n; i++) ord[i] = i;
        Arrays.sort(ord, (a, b) -> obs.get(a).winCenterMs != obs.get(b).winCenterMs ? Long.compare(obs.get(a).winCenterMs, obs.get(b).winCenterMs) : Integer.compare(a, b));
        int r = -1;
        double prev = -1e18;
        for (int k = 0; k < n; k++) {
            Obs o = obs.get(ord[k]);
            if (o.winCenterMs - prev > P.regionGapMs) r++;
            o.region = r;
            prev = o.winCenterMs;
        }
    }

    // ------------------------------------------------------------------ observações
    /** as curvas de um grupo: máscara = falas do pivô (tempo do pivô); janelas = o áudio (VAD) */
    public static Obs[] observe(Cue[] mask, Window[] ws, AudioAligner.Params AP, Params P) { return observe(mask, ws, AP, P, P.blockMs); }

    /** como acima, com blocos de blockMs (janelas curtas de 8-15 s: um bloco por janela) */
    public static Obs[] observe(Cue[] mask, Window[] ws, AudioAligner.Params AP, Params P, int blockMs) {
        AudioAligner.Params Q = new AudioAligner.Params();
        Q.frameMs = P.frameMs; Q.blockMs = blockMs; Q.lagFrames = P.lagFrames; Q.trimCues = AP.trimCues; Q.smoothMs = AP.smoothMs; Q.minSpeechFrac = AP.minSpeechFrac; Q.topK = 1;
        float[] fine = AudioAligner.fineMask(mask, Q.trimCues);
        float[] coarse = AudioAligner.coarseMask(fine, Q.frameMs);
        AudioAligner.Block[] bl = AudioAligner.makeBlocks(ws, Q);
        int N = Fft.nextPow2(2 * Q.lagFrames + Q.blockMs / Q.frameMs);
        Fft fft = new Fft(N);
        double[] xr = new double[N], xi = new double[N], yr = new double[N], yi = new double[N];
        int[] region = regionsOf(ws, P);
        ArrayList<Obs> out = new ArrayList<>();
        for (AudioAligner.Block b : bl) {
            if (!b.valid) continue;
            AudioAligner.correlate(b, coarse, Q, fft, xr, xi, yr, yi);
            float[] c = b.c;
            double mu = 0, s2 = 0;
            for (float v : c) { mu += v; s2 += (double) v * v; }
            mu /= c.length;
            double sd = Math.sqrt(Math.max(1e-12, s2 / c.length - mu * mu));
            float[] z = new float[c.length];
            for (int i = 0; i < c.length; i++) z[i] = (float) ((c[i] - mu) / sd);
            Obs o = new Obs();
            o.uMs = b.centerMs; o.win = b.win; o.region = region[b.win];
            o.winCenterMs = ws[b.win].startMs + ws[b.win].durationMs() / 2;
            o.z = pool(z, P.poolFrames);
            o.shortBlock = blockMs < P.blockMs * 3 / 4;
            out.add(o);
            b.c = null;
        }
        return out.toArray(new Obs[0]);
    }

    static float[] pool(float[] z, int r) {
        if (r <= 0) return z;
        float[] o = new float[z.length];
        for (int i = 0; i < z.length; i++) {
            float m = z[i];
            for (int j = Math.max(0, i - r); j <= Math.min(z.length - 1, i + r); j++) if (z[j] > m) m = z[j];
            o[i] = m;
        }
        return o;
    }

    /** a região de cada janela (índice na lista): as janelas cujos centros distam < regionGapMs ficam na mesma região */
    static int[] regionsOf(Window[] ws, Params P) {
        int n = ws.length;
        Integer[] ord = new Integer[n];
        for (int i = 0; i < n; i++) ord[i] = i;
        Arrays.sort(ord, (a, b) -> Long.compare(ws[a].startMs + ws[a].durationMs() / 2, ws[b].startMs + ws[b].durationMs() / 2));
        int[] reg = new int[n];
        int r = -1;
        double prev = -1e18;
        for (int k = 0; k < n; k++) {
            int i = ord[k];
            double c = ws[i].startMs + ws[i].durationMs() / 2.0;
            if (c - prev > P.regionGapMs) r++;
            reg[i] = r;
            prev = c;
        }
        return reg;
    }

    // ------------------------------------------------------------------ evidência
    /** uma hipótese avaliada */
    public static final class Cand {
        public int g;
        public double k, deltaMs;
        public int m;
        /** Z padronizado pelo fundo, ln P(k) e o total */
        public double z, lnP, total;
        public int support, contra;
        public double coverage;
        public double[] eRegion;
        public boolean cur;
        public String label() { return String.format(Locale.ROOT, "g%d k=%.5f d=%+.0fms Z=%.1f%+.1f=%.1f apoio=%d cob=%.0f%%", g, k, deltaMs, z, lnP, total, support, coverage * 100); }
    }

    static int nRegions(Obs[] obs) {
        int m = -1;
        for (Obs o : obs) m = Math.max(m, o.region);
        return m + 1;
    }

    /** e_r(m) por região para a escala k: Stouffer dos blocos da região, limitado; m em quadros */
    static double[] sumCurve(Obs[] obs, int R, double k, Params P, double[][] eOut) {
        int Q = P.lagFrames, M = 2 * Q + 1;
        double alpha = 1.0 - 1.0 / k;
        int nb = obs.length;
        int[] shift = new int[nb];
        for (int b = 0; b < nb; b++) shift[b] = (int) Math.floor(alpha * obs[b].uMs / P.frameMs + 0.5);
        int[] cnt = new int[R];
        for (Obs o : obs) cnt[o.region]++;
        double[] inv = new double[R];
        for (int r = 0; r < R; r++) inv[r] = cnt[r] == 0 ? 0 : 1.0 / Math.sqrt(cnt[r]);
        double[] S = new double[M];
        double[] acc = new double[R];
        for (int mi = 0; mi < M; mi++) {
            int m = mi - Q;
            Arrays.fill(acc, 0);
            for (int b = 0; b < nb; b++) {
                int idx = Q + shift[b] + m;
                if (idx >= 0 && idx < M) acc[obs[b].region] += obs[b].z[idx];
            }
            double s = 0;
            for (int r = 0; r < R; r++) {
                double e = acc[r] * inv[r];
                if (eOut != null) eOut[r][mi] = e > P.zCap ? P.zCap : e;
                // limite suave: acima de zCap a região quase não pesa mais (nenhuma domina) mas o pico não fica plano (o deslocamento certo é o do máximo, não o primeiro empate)
                if (e > P.zCap) e = P.zCap + P.capSlope * (e - P.zCap); else if (e < P.zFloor) e = P.zFloor;
                s += P.agg == 1 ? llr(e, P) : e;
            }
            S[mi] = s;
        }
        return S;
    }

    static double llr(double z, Params P) {
        return Math.log(P.llrPi * Math.exp(P.llrMu * z - 0.5 * P.llrMu * P.llrMu) + (1.0 - P.llrPi));
    }

    /** os melhores picos (até n, separados por >= bgExcl quadros) de S padronizados pelo fundo */
    static Cand[] peaks(double[] S, int n, Params P) {
        int M = S.length;
        double[] used = S.clone();
        ArrayList<Cand> out = new ArrayList<>();
        for (int t = 0; t < n; t++) {
            int bi = 0;
            for (int i = 1; i < M; i++) if (used[i] > used[bi]) bi = i;
            if (used[bi] <= -1e17) break;
            // fundo: média e desvio de S fora de +-bgExcl do pico
            double mu = 0, s2 = 0;
            int c = 0;
            for (int i = 0; i < M; i++) if (Math.abs(i - bi) > P.bgExcl) { mu += S[i]; s2 += S[i] * S[i]; c++; }
            mu /= Math.max(1, c);
            double sd = Math.sqrt(Math.max(1e-12, s2 / Math.max(1, c) - mu * mu));
            Cand cd = new Cand();
            cd.m = bi - P.lagFrames;
            cd.z = (S[bi] - mu) / sd;
            out.add(cd);
            for (int i = Math.max(0, bi - P.bgExcl); i <= Math.min(M - 1, bi + P.bgExcl); i++) used[i] = -1e18;
        }
        return out.toArray(new Cand[0]);
    }

    static double priorOf(Params P, double k, double curK, boolean hasCur) {
        double p = 0.001;
        for (int i = 0; i < P.scales.length; i++) if (Math.abs(P.scales[i] - k) < 1e-9) p = P.prior[i];
        if (hasCur && Math.abs(k - curK) < 1e-9) p = Math.max(p, P.curPrior);
        return p;
    }

    // ------------------------------------------------------------------ decisão
    public static final class Verdict {
        public int state = REJECT;
        public Cand best, second;
        public int regions, blocks;
        public String note = "";
        /** SEGMENT_MISMATCH: os patamares de deslocamento (ms) e a região onde cada um começa (ms de vídeo) */
        public double[] levelDelta = new double[0];
        public long[] levelFromMs = new long[0];
        public boolean noCorr;
        public int contradicts;
        /** só diagnóstico (numeros): evidência por região da hipótese "sem correção" e da melhor, e o centro de cada região (minutos de filme) */
        public String diag = "";
        /** regiões que apoiam o estado atual da ativa (e >= zSupport no atraso cur); só o grupo da ativa tem estado atual */
        public int curSupport;
        /** a 2.ª hipótese é o estado atual e está a menos de 2*margin da melhor */
        public boolean curNearBest;
        /** NEED_MORE por falta de janelas nalgum terço do filme: máscara de bits (1 = 1.º terço, 2 = 2.º, 4 = 3.º) dos terços SEM janela */
        public int missingThirds;
        /** só a cobertura do bigShift bloqueou (Z, margem, apoio, família OK, sem contradições a mais): candidata do lowcov */
        public boolean coverOnly;
        /** NEED_MORE por falta de janelas nos extremos do braço (lever): pede ~10 % e ~88 % */
        public boolean extremeNeed;
        public String describe() {
            return STATE[state] + " " + note + (best == null ? "" : " | melhor " + best.label()) + (second == null ? "" : " | 2.ª " + second.label());
        }
    }

    /**
     * @param obs   as observações por grupo (obs[g]); um grupo sem observações (sem blocos válidos) fica de fora
     * @param curK  por grupo, a escala (pivô -> ficheiro) do ESTADO ATUAL da legenda e curD o deslocamento (ms); NaN = não se sabe (sem hipótese "sem correção" nesse grupo)
     */
    public static Verdict decide(Obs[][] obs, double[] curK, double[] curD, long durMs, Params P) { return decide(obs, curK, curD, durMs, P, null); }

    /** terços do filme (bits) em que há pelo menos uma observação (centro da janela) */
    /** terços do filme com pelo menos uma janela cuja região APOIA a hipótese (eRegion >= zSupport): uma janela que não confirma (corte, outra montagem) não prova o terço */
    static int thirdsMask(Obs[] obs, long durMs, Cand b, Params P) {
        int m = 0;
        for (Obs o : obs) if (b.eRegion != null && o.region < b.eRegion.length && b.eRegion[o.region] >= P.zSupport) m |= 1 << (int) Math.max(0, Math.min(2, 3L * o.winCenterMs / Math.max(1, durMs)));
        return m;
    }

    /** @param whole por grupo: o consenso diz que as legendas do grupo são inteiras (sem troços nem diferenças em relação ao pivô); null = não se sabe */
    public static Verdict decide(Obs[][] obs, double[] curK, double[] curD, long durMs, Params P, boolean[] whole) {
        Verdict V = new Verdict();
        ArrayList<Cand> all = new ArrayList<>();
        int regions = 0, blocks = 0;
        int diagG = -1;
        java.util.HashMap<Integer, double[]> curEg = new java.util.HashMap<>();
        java.util.HashMap<Integer, Double> curSg = new java.util.HashMap<>();
        for (int g = 0; g < obs.length; g++) {
            if (obs[g] == null || obs[g].length == 0) continue;
            int R = nRegions(obs[g]);
            regions = Math.max(regions, R);
            blocks = Math.max(blocks, obs[g].length);
            boolean hasCur = curK != null && g < curK.length && !Double.isNaN(curK[g]);
            ArrayList<Double> ks = new ArrayList<>();
            for (double k : P.scales) ks.add(k);
            if (hasCur) {
                boolean have = false;
                for (double k : P.scales) if (Math.abs(k - curK[g]) < 1e-9) have = true;
                if (!have) ks.add(curK[g]);
            }
            double[] curE = null; double curS = Double.NaN;
            boolean[] shortReg = new boolean[R];
            java.util.Arrays.fill(shortReg, true);
            for (Obs o : obs[g]) if (!o.shortBlock) shortReg[o.region] = false;
            for (double k : ks) {
                double[][] e = new double[R][2 * P.lagFrames + 1];
                double[] S = sumCurve(obs[g], R, k, P, e);
                if (hasCur && Math.abs(k - curK[g]) < 1e-9 && !Double.isNaN(curD[g])) {
                    int ci = (int) Math.floor(curD[g] / (P.frameMs * k) + 0.5) + P.lagFrames;
                    if (ci >= 0 && ci < S.length) { curS = S[ci]; curE = new double[R]; for (int r = 0; r < R; r++) curE[r] = e[r][ci]; }
                    if (g == 0 || diagG < 0) diagG = g;
                    curEg.put(g, curE); curSg.put(g, curS);
                }
                Cand[] pk = peaks(S, 2, P);
                double lp = Math.log(priorOf(P, k, hasCur ? curK[g] : Double.NaN, hasCur));
                for (Cand c : pk) {
                    c.g = g; c.k = k; c.lnP = lp; c.total = c.z + lp;
                    c.deltaMs = c.m * (double) P.frameMs * k;
                    c.eRegion = new double[R];
                    long lo = Long.MAX_VALUE, hi = Long.MIN_VALUE;
                    for (int r = 0; r < R; r++) {
                        c.eRegion[r] = e[r][c.m + P.lagFrames];
                        if (c.eRegion[r] >= P.zSupport + (shortReg[r] ? P.zSupportShort : 0)) {
                            c.support++;
                            for (Obs o : obs[g]) if (o.region == r) { lo = Math.min(lo, o.uMs); hi = Math.max(hi, o.uMs); }
                        }
                    }
                    c.coverage = c.support == 0 || durMs <= 0 ? 0 : (hi - lo) / (double) durMs;
                    c.cur = hasCur && Math.abs(k - curK[g]) <= P.noCorrKEps && Math.abs(c.deltaMs - curD[g]) <= P.noCorrTolMs;
                    all.add(c);
                }
            }
        }
        V.regions = regions; V.blocks = blocks;
        return evaluate(V, all, obs, curK, curD, durMs, P, whole, regions, curEg, curSg, diagG, 0);
    }

    /** a avaliação das hipóteses candidatas (ordenadas por total); depth > 0 = repetição sem a hipótese anterior que tinha contradições */
    static Verdict evaluate(Verdict V, ArrayList<Cand> all, Obs[][] obs, double[] curK, double[] curD, long durMs, Params P, boolean[] whole, int regions,
                            java.util.HashMap<Integer, double[]> curEg, java.util.HashMap<Integer, Double> curSg, int diagG, int depth) {
        if (all.isEmpty()) { V.state = regions < P.maxRegions ? NEED_MORE : REJECT; V.note = "sem blocos válidos"; return V; }
        all.sort((a, b) -> Double.compare(b.total, a.total));
        Cand b = all.get(0), s = null;
        for (int i = 1; i < all.size(); i++) {
            Cand c = all.get(i);
            boolean sameFamily = c.g == b.g && Math.abs(c.k - b.k) <= P.kFamily;
            if (sameFamily && Math.abs(c.deltaMs - b.deltaMs) <= Math.max(P.distinctSepMs, 0.0015 * durMs)) continue;
            s = c; break;
        }
        V.best = b; V.second = s;
        {
            StringBuilder dg = new StringBuilder();
            double[] ce = curEg.get(b.g);
            dg.append(String.format(Locale.ROOT, "cur_k=%.5f cur_d=%.0f melhor_menos_cur_d=%.0f ", hasCurG(curK, b.g) ? curK[b.g] : 0, hasCurG(curK, b.g) ? curD[b.g] : 0, hasCurG(curK, b.g) ? b.deltaMs - curD[b.g] : 0));
            dg.append(String.format(Locale.ROOT, "cur_z=%s cur_e=[", curSg.get(b.g) == null ? "-" : String.format(Locale.ROOT, "%.1f", curSg.get(b.g))));
            if (ce != null) for (int r = 0; r < ce.length; r++) dg.append(r > 0 ? "," : "").append(String.format(Locale.ROOT, "%.1f", ce[r]));
            dg.append("] best_e=[");
            if (b.eRegion != null) for (int r = 0; r < b.eRegion.length; r++) dg.append(r > 0 ? "," : "").append(String.format(Locale.ROOT, "%.1f", b.eRegion[r]));
            dg.append("] centros_min=[");
            int R = nRegions(obs[b.g]);
            long[] cs = new long[R]; int[] cn = new int[R];
            for (Obs o : obs[b.g]) { cs[o.region] += o.winCenterMs; cn[o.region]++; }
            for (int r = 0; r < R; r++) dg.append(r > 0 ? "," : "").append(cn[r] == 0 ? 0 : cs[r] / cn[r] / 60000);
            dg.append(']');
            V.diag = dg.toString();
        }
        for (double[] ce2 : curEg.values()) {
            if (ce2 == null) continue;
            int n = 0;
            for (double x : ce2) if (x >= P.zSupport) n++;
            V.curSupport = Math.max(V.curSupport, n);
        }
        V.curNearBest = s != null && s.cur && b.total - s.total < 2 * P.margin;
        Cand mate = null;
        for (Cand c : all) if (c != b && c.g == b.g && Math.abs(c.k - b.k) <= P.kFamily && Math.abs(c.k - b.k) > 1e-9 && (mate == null || c.total > mate.total)) mate = c;
        boolean famAmbiguous = mate != null && !b.cur && b.total - mate.total < P.famMargin;
        b.contra = contradictions(obs[b.g], b, P);
        V.contradicts = b.contra;
        double margin = s == null ? 99 : b.total - s.total;
        boolean big = !b.cur && (hasBigK(b, curK) || Math.abs(b.deltaMs - curDelta(b, curD)) >= P.bigShiftMs);
        int needReg = big ? P.bigRegions : P.minRegions;
        double needCov = big ? P.bigCoverage : P.minCoverage;
        String why = "";
        boolean ok = true, failZ = false, failMargin = false, failCover = false;
        if (b.total < P.zApply) { ok = false; failZ = true; why += String.format(Locale.ROOT, " Z %.1f < %.1f;", b.total, P.zApply); }
        if (margin < P.margin) { ok = false; failMargin = true; why += String.format(Locale.ROOT, " margem %.1f < %.1f;", margin, P.margin); }
        if (b.support < needReg) { ok = false; failCover = true; why += " apoio " + b.support + " < " + needReg + " regiões" + (big ? " (grande)" : "") + ";"; }
        if (famAmbiguous && b.coverage < P.famCoverage) { ok = false; failCover = true; why += String.format(Locale.ROOT, " família 1,001 por provar (cobertura %.0f%% < %.0f%%);", b.coverage * 100, P.famCoverage * 100); }
        if (b.coverage < (b.cur ? P.alreadyCoverage : needCov)) { ok = false; failCover = true; why += String.format(Locale.ROOT, " cobertura %.0f%% < %.0f%%%s;", b.coverage * 100, needCov * 100, big ? " (grande)" : ""); }
        boolean famFail = famAmbiguous && b.coverage < P.famCoverage;
        boolean covFail = b.coverage < (b.cur ? P.alreadyCoverage : needCov);
        V.coverOnly = big && !b.cur && covFail && !failZ && !failMargin && b.support >= needReg && !famFail && b.contra <= P.maxContra && b.coverage >= P.lowCovMin;
        if (P.lever && !b.cur && isFamilyScale(b.k)) {
            // lever-arm: o braço entre a 1.ª e a última região de apoio (a cobertura) e a confirmação do declive
            long arm = (long) (b.coverage * durMs);
            boolean hasLow = false, hasHigh = false;
            for (Obs o : obs[b.g]) { if (o.winCenterMs < 0.14 * durMs) hasLow = true; if (o.winCenterMs > 0.84 * durMs) hasHigh = true; }
            if (mate != null && Math.abs(b.total - mate.total) < P.leverMargin && regions < P.maxRegions && !(hasLow && hasHigh)) {
                V.state = NEED_MORE; V.extremeNeed = true;
                V.note = "lever: 1,0 vs 1,001 a menos de " + P.leverMargin + " nats sem janelas nos extremos: mais janelas (~10 % e ~88 %);";
                return V;
            }
            if (b.coverage < P.leverArmFrac || arm < P.leverMinArmMs) { ok = false; failCover = true; why += String.format(Locale.ROOT, " lever: braço %.0f%% < %.0f%% (ou < %d min);", b.coverage * 100, P.leverArmFrac * 100, P.leverMinArmMs / 60000); }
            else {
                String lv = leverSlope(obs[b.g], b, P);
                if (lv != null) { ok = false; failCover = true; why += " lever: " + lv + ";"; }
            }
        } else if (P.lever && mate != null && b.cur == false && Math.abs(b.k - 1.0) < 1e-9 && isFamilyScale(mate.k) && Math.abs(b.total - mate.total) < P.leverMargin && regions < P.maxRegions) {
            boolean hasLow = false, hasHigh = false;
            for (Obs o : obs[b.g]) { if (o.winCenterMs < 0.14 * durMs) hasLow = true; if (o.winCenterMs > 0.84 * durMs) hasHigh = true; }
            if (!(hasLow && hasHigh)) { V.state = NEED_MORE; V.extremeNeed = true; V.note = "lever: 1,0 vs 1,001 a menos de " + P.leverMargin + " nats sem janelas nos extremos: mais janelas;"; return V; }
        }
        if (!ok && b.contra > 0) why += " [contradições=" + b.contra + "]";
        if (ok && b.contra > P.maxContra) {
            ok = false;
            why += " " + b.contra + " região(ões) com pico forte noutro atraso;";
            V.contradicts = b.contra;
            // a melhor tem contradições: passa a outra hipótese (de outro grupo ou outro patamar) que cumpra TODAS as regras com 0 contradições
            if (P.contraFallthrough && depth < 2) {
                ArrayList<Cand> rest = new ArrayList<>();
                for (Cand c : all) if (!(c.g == b.g && Math.abs(c.k - b.k) <= P.kFamily && Math.abs(c.deltaMs - b.deltaMs) <= Math.max(P.distinctSepMs, 0.0015 * durMs))) rest.add(c);
                if (!rest.isEmpty()) {
                    Verdict V2 = new Verdict();
                    V2.regions = V.regions; V2.blocks = V.blocks;
                    Verdict r = evaluate(V2, rest, obs, curK, curD, durMs, P, whole, regions, curEg, curSg, diagG, depth + 1);
                    if ((r.state == APPLY || r.state == ALREADY_ALIGNED) && r.best != null && r.best.contra == 0) {
                        r.note = "(a 1.ª hipótese tinha contradições; passou a seguinte) " + r.note;
                        return r;
                    }
                }
            }
        }
        if (ok && !b.cur && P.thirdsRule && b.coverage < P.thirdsCoverage && !(whole != null && b.g < whole.length && whole[b.g])) {
            int tm = thirdsMask(obs[b.g], durMs, b, P);
            if (tm != 7) {
                V.missingThirds = 7 & ~tm;
                V.state = regions < P.maxRegions ? NEED_MORE : REJECT;
                V.note = String.format(Locale.ROOT, "cobertura %.0f%% < %.0f%% sem janelas em todos os terços (faltam máscara %d) e o consenso não garante a legenda inteira", b.coverage * 100, P.thirdsCoverage * 100, V.missingThirds);
                return V;
            }
        }
        if (b.cur && !ok && b.total >= P.zApply && margin >= P.margin && b.support >= needReg && b.contra <= P.maxContra) ok = true;   // já certa: sem cobertura
        if (ok) {
            V.state = b.cur ? ALREADY_ALIGNED : APPLY;
            V.noCorr = b.cur;
            V.note = b.cur ? "a legenda já está certa" : (big ? "correção grande com evidência distribuída" : "correção");
            return V;
        }
        // EXPERIMENTAL: só a cobertura bloqueia (Z e margem chegam, sem contradições): mais janelas em vez de recusar
        if (P.coverRetry && !failZ && !failMargin && failCover && b.contra <= P.maxContra && regions < P.maxRegions) {
            V.state = NEED_MORE; V.note = "só falta cobertura (Z e margem chegam): mais janelas:" + why; return V;
        }
        if (P.earlyContra && V.contradicts > 0 && b.contra <= P.earlyContraMax && regions < P.earlyContraRegions && regions < P.maxRegions) {
            V.state = NEED_MORE; V.note = "contradição precoce (poucas regiões): mais janelas:" + why; return V;
        }
        // cortes: o melhor modelo único não explica as regiões mas patamares de deslocamento sim
        if (V.contradicts > 0 && b.support >= 2 && b.total >= P.needMoreZ) { V.state = SEGMENT_MISMATCH; V.note = "montagem diferente (uma região contradiz):" + why; return V; }
        if (regions >= 3 && mismatch(V, obs[b.g], b, durMs, P)) { V.state = SEGMENT_MISMATCH; V.note = "montagem diferente:" + why; return V; }
        if (regions < P.maxRegions && (regions < P.minRegions || b.total >= P.needMoreZ)) { V.state = NEED_MORE; V.note = "falta evidência:" + why; return V; }
        V.state = REJECT;
        V.note = "sem prova:" + why;
        return V;
    }

    /**
     * blocos que CONTRADIZEM a hipótese: no atraso previsto não chegam a zSupport e têm noutro atraso (a mais de jumpTolFrames) um pico forte (>= zContra): outro patamar de
     * deslocamento (corte, outra montagem). Música/ruído (picos fracos) não contam.
     */
    static int contradictions(Obs[] obs, Cand b, Params P) {
        int Q = P.lagFrames, R = nRegions(obs), n = 0;
        double[][] e = new double[R][2 * Q + 1];
        sumCurve(obs, R, b.k, P, e);
        boolean[] shortReg = new boolean[R];
        java.util.Arrays.fill(shortReg, true);
        for (Obs o : obs) if (!o.shortBlock) shortReg[o.region] = false;
        int p0 = Q + b.m;
        double alpha = 1.0 - 1.0 / b.k;
        boolean[] bad = new boolean[R];
        for (int r = 0; r < R; r++) {
            double at = p0 >= 0 && p0 < e[r].length ? e[r][p0] : 0;
            if (at >= P.zSupport + (shortReg[r] ? P.zSupportShort : 0)) continue;
            double alt = -1e18;
            for (int q = 0; q < e[r].length; q++) if (Math.abs(q - p0) > P.jumpTolFrames && e[r][q] > alt) alt = e[r][q];
            if (alt >= P.zContra + (shortReg[r] ? P.zContraShort : 0)) bad[r] = true;
        }
        // a soma da região pode diluir o pico de UMA janela que contradiz (outro patamar): uma janela que, no atraso previsto, não chega a zSupport e noutro atraso tem pico forte também marca a região
        for (Obs o : obs) {
            if (bad[o.region]) continue;
            int pw = Q + (int) Math.floor(alpha * o.uMs / P.frameMs + 0.5) + b.m;
            double at = (pw >= 0 && pw < o.z.length) ? o.z[pw] : 0;
            if (at >= P.zSupport) continue;
            double alt = -1e18;
            for (int q = 0; q < o.z.length; q++) if (Math.abs(q - pw) > P.jumpTolFrames && o.z[q] > alt) alt = o.z[q];
            if (alt >= P.zContra + (o.shortBlock ? P.zContraShort : 0)) bad[o.region] = true;
        }
        for (int r = 0; r < R; r++) if (bad[r]) n++;
        return n;
    }

    static boolean isFamilyScale(double k) { double d = Math.abs(k - 1.0); return d > 0.0004 && d <= 0.0025; }

    /** declive de Huber dos desfasamentos por região (pico da curva e_r a k=1) contra o tempo: null se confirma a escala b.k, senão o motivo */
    static String leverSlope(Obs[] obs, Cand b, Params P) {
        int Q = P.lagFrames, R = nRegions(obs);
        double[][] e = new double[R][2 * Q + 1];
        sumCurve(obs, R, 1.0, P, e);
        double[] ts = new double[R], ds = new double[R];
        long[] ct = new long[R]; int[] cn = new int[R];
        for (Obs o : obs) { ct[o.region] += o.winCenterMs; cn[o.region]++; }
        int n = 0;
        for (int r = 0; r < R; r++) {
            if (cn[r] == 0) continue;
            int bi = 0;
            for (int q = 1; q < e[r].length; q++) if (e[r][q] > e[r][bi]) bi = q;
            if (e[r][bi] < P.zSupport) continue;
            ts[n] = ct[r] / (double) cn[r]; ds[n] = (bi - Q) * (double) P.frameMs; n++;
        }
        if (n < 3) return "declive: menos de 3 regiões com pico";
        // Huber (IRLS) de d = a + s t
        double a = 0, sl = 0;
        double[] w = new double[n];
        java.util.Arrays.fill(w, 1.0);
        for (int it = 0; it < 20; it++) {
            double sw = 0, st = 0, sd = 0, stt = 0, std = 0;
            for (int i = 0; i < n; i++) { sw += w[i]; st += w[i] * ts[i]; sd += w[i] * ds[i]; stt += w[i] * ts[i] * ts[i]; std += w[i] * ts[i] * ds[i]; }
            double den = sw * stt - st * st;
            if (Math.abs(den) < 1e-9) break;
            sl = (sw * std - st * sd) / den; a = (sd - sl * st) / sw;
            double[] r = new double[n];
            for (int i = 0; i < n; i++) r[i] = Math.abs(ds[i] - a - sl * ts[i]);
            double[] sr = r.clone(); java.util.Arrays.sort(sr);
            double c = Math.max(60.0, 1.345 * 1.4826 * sr[n / 2]);
            for (int i = 0; i < n; i++) w[i] = r[i] <= c ? 1.0 : c / r[i];
        }
        double[] dd = ds.clone(); java.util.Arrays.sort(dd);
        double medD = dd[n / 2];
        double[] r1 = new double[n], r2 = new double[n];
        double want = b.k - 1.0;
        double[] off = new double[n];
        for (int i = 0; i < n; i++) off[i] = ds[i] - want * ts[i];
        double[] os = off.clone(); java.util.Arrays.sort(os);
        double medO = os[n / 2];
        for (int i = 0; i < n; i++) { r1[i] = Math.abs(ds[i] - medD); r2[i] = Math.abs(off[i] - medO); }
        java.util.Arrays.sort(r1); java.util.Arrays.sort(r2);
        double gain = r1[n / 2] - r2[n / 2];
        // fora da amostra: ajusta sem a ultima regiao (a de maior t) e prevê o desfasamento dela com o declive da hipotese; o IC (95 %) do declive tem de excluir 0 (k=1)
        {
            int hold = 0;
            for (int i = 1; i < n; i++) if (ts[i] > ts[hold]) hold = i;
            double mt = 0, md = 0; int c = 0;
            for (int i = 0; i < n; i++) if (i != hold) { mt += ts[i]; md += ds[i] - want * ts[i]; c++; }
            mt /= c; md /= c;
            double pred = md + want * ts[hold];
            double errOut = Math.abs(ds[hold] - pred);
            double sxx = 0, sse = 0;
            for (int i = 0; i < n; i++) { sxx += (ts[i] - (mt * c + ts[hold]) / n) * (ts[i] - (mt * c + ts[hold]) / n); double ri = ds[i] - a - sl * ts[i]; sse += ri * ri; }
            double se = n > 2 && sxx > 0 ? Math.sqrt(sse / (n - 2) / sxx) : 1.0;
            if (errOut > 250) return String.format(Locale.ROOT, "fora da amostra: a regiao retida erra %.0f ms (> 250)", errOut);
            if (Math.abs(sl) - 1.96 * se <= 0) return String.format(Locale.ROOT, "o IC do declive (%.5f +- %.5f) nao exclui k=1", sl, 1.96 * se);
        }
        if (Math.abs(sl - want) > P.leverSlopeTol) return String.format(Locale.ROOT, "declive de Huber %.5f longe de %.5f (> %.4f)", sl, want, P.leverSlopeTol);
        if (gain < P.leverGainMs) return String.format(Locale.ROOT, "o declive só reduz o erro mediano %.0f ms (< %.0f)", gain, P.leverGainMs);
        return null;
    }

    /** a prova do áudio para uma legenda já levada ao tempo do vídeo: LLR em (k=1, d=0) somado pelas regiões e as contradições nesse ponto; {llr, contradições} */
    public static double[] llrAtZero(Obs[] obs, Params P) {
        int Q = P.lagFrames, R = nRegions(obs);
        if (R == 0) return new double[]{0, 0};
        double[][] e = new double[R][2 * Q + 1];
        double[] S = sumCurve(obs, R, 1.0, P, e);
        Cand c = new Cand();
        c.g = 0; c.k = 1.0; c.deltaMs = 0; c.m = 0;
        c.eRegion = new double[R];
        for (int r = 0; r < R; r++) c.eRegion[r] = e[r][Q];
        return new double[]{S[Q], contradictions(obs, c, P)};
    }

    static boolean hasCurG(double[] curK, int g) { return curK != null && g < curK.length && !Double.isNaN(curK[g]); }

    static boolean hasBigK(Cand b, double[] curK) { return curK == null || b.g >= curK.length || Double.isNaN(curK[b.g]) || Math.abs(b.k - curK[b.g]) > 0.0005; }
    static double curDelta(Cand b, double[] curD) { return curD == null || b.g >= curD.length || Double.isNaN(curD[b.g]) ? 0 : curD[b.g]; }

    /** programação dinâmica sobre as regiões ordenadas: patamares de deslocamento com penalização de salto; true se >= 2 patamares apoiados explicam melhor que um só */
    static boolean mismatch(Verdict V, Obs[] obs, Cand b, long durMs, Params P) {
        int R = nRegions(obs);
        double[][] e = new double[R][2 * P.lagFrames + 1];
        sumCurve(obs, R, b.k, P, e);
        long[] ru = new long[R];
        int[] rc = new int[R];
        for (Obs o : obs) { ru[o.region] += o.uMs; rc[o.region]++; }
        for (int r = 0; r < R; r++) ru[r] = rc[r] == 0 ? 0 : ru[r] / rc[r];
        // níveis candidatos: os picos de cada região (>= 1.0) e o do melhor global
        ArrayList<Integer> lv = new ArrayList<>();
        lv.add(b.m + P.lagFrames);
        for (int r = 0; r < R; r++) {
            double[] x = e[r].clone();
            for (int t = 0; t < 3; t++) {
                int bi = 0;
                for (int i = 1; i < x.length; i++) if (x[i] > x[bi]) bi = i;
                if (x[bi] < 1.0) break;
                boolean dup = false;
                for (int l : lv) if (Math.abs(l - bi) <= P.jumpTolFrames) dup = true;
                if (!dup) lv.add(bi);
                for (int i = Math.max(0, bi - 50); i <= Math.min(x.length - 1, bi + 50); i++) x[i] = -1e9;
            }
        }
        int L = lv.size();
        double[][] dp = new double[R][L];
        int[][] from = new int[R][L];
        for (int r = 0; r < R; r++) {
            for (int l = 0; l < L; l++) {
                double sc = localMax(e[r], lv.get(l), 2);
                if (r == 0) { dp[r][l] = sc; continue; }
                double bestPrev = -1e18;
                int bp = 0;
                for (int q = 0; q < L; q++) {
                    double v = dp[r - 1][q] - (Math.abs(lv.get(q) - lv.get(l)) <= P.jumpTolFrames ? 0 : P.jumpLambda);
                    if (v > bestPrev) { bestPrev = v; bp = q; }
                }
                dp[r][l] = sc + bestPrev;
                from[r][l] = bp;
            }
        }
        int bl = 0;
        for (int l = 1; l < L; l++) if (dp[R - 1][l] > dp[R - 1][bl]) bl = l;
        int[] path = new int[R];
        int cur = bl;
        for (int r = R - 1; r >= 0; r--) { path[r] = cur; cur = from[r][cur]; }
        double single = 0;
        for (int r = 0; r < R; r++) single += e[r][b.m + P.lagFrames];
        double gain = dp[R - 1][bl] - single;
        // patamares: corridas de níveis a menos de jumpTol
        ArrayList<int[]> runs = new ArrayList<>();
        int start = 0;
        for (int r = 1; r <= R; r++) {
            if (r == R || Math.abs(lv.get(path[r]) - lv.get(path[start])) > P.jumpTolFrames) { runs.add(new int[]{start, r - 1}); start = r; }
        }
        if (runs.size() < 2 || gain < P.mismatchGain) return false;
        int strongRuns = 0;
        double[] lvl = new double[runs.size()];
        long[] frm = new long[runs.size()];
        for (int q = 0; q < runs.size(); q++) {
            int[] ru2 = runs.get(q);
            int sup = 0;
            for (int r = ru2[0]; r <= ru2[1]; r++) if (localMax(e[r], lv.get(path[r]), 2) >= P.mismatchStrongZ) sup++;
            if (sup >= P.mismatchSupport) strongRuns++;
            lvl[q] = (lv.get(path[ru2[0]]) - P.lagFrames) * (double) P.frameMs * b.k;
            frm[q] = ru[ru2[0]];
        }
        if (strongRuns < 2) return false;
        V.levelDelta = lvl; V.levelFromMs = frm;
        return true;
    }

    static double localMax(double[] a, int i, int r) {
        double m = -1e18;
        for (int j = Math.max(0, i - r); j <= Math.min(a.length - 1, i + r); j++) if (a[j] > m) m = a[j];
        return m;
    }

    // ------------------------------------------------------------------ refino robusto (vizinhança)
    /**
     * Depois de a hipótese discreta ganhar: refina o deslocamento (ms) numa vizinhança limitada (+-refineClampMs) pelas janelas, a 10 ms, com média de Huber dos desvios das janelas
     * com z >= zSupport. Nunca salta para outra transformação. Devolve o deslocamento refinado (no mesmo sistema de d).
     */
    public static double refine(Cue[] mask, Window[] ws, double k, double deltaMs, AudioAligner.Params AP, Params P) {
        float[] fine = AudioAligner.fineMask(mask, AP.trimCues);
        int R = (int) (P.refineClampMs / 10) + 8;
        double[] d = new double[ws.length];
        double[] w = new double[ws.length];
        int n = 0;
        for (Window win : ws) {
            float[] p = AudioAligner.smooth(win.p, AP.smoothMs);
            AudioAligner.Fine f = AudioAligner.fineWindow(p, win.startMs, fine, k, deltaMs, R);
            if (f.speechFrac < AP.minSpeechFrac || f.z < P.zSupport) continue;
            d[n] = f.bestDelta;
            w[n] = Math.min(1.0, f.ncc);
            n++;
        }
        if (n == 0) return deltaMs;
        double c = 0;
        double[] sorted = Arrays.copyOf(d, n);
        Arrays.sort(sorted);
        c = sorted[n / 2];
        for (int it = 0; it < 6; it++) {
            double sw = 0, sx = 0;
            for (int i = 0; i < n; i++) {
                double r = Math.abs(d[i] - c);
                double h = r <= P.huberMs ? 1.0 : P.huberMs / r;
                sw += w[i] * h; sx += w[i] * h * d[i];
            }
            if (sw <= 0) break;
            c = sx / sw;
        }
        c = Math.max(-P.refineClampMs, Math.min(P.refineClampMs, c));
        return deltaMs + c;
    }
}
