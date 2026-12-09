package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.Locale;

/** Resultado do motor. Mapeamento: tempoCorrigido = scale * tempoLegenda + offsetMs (ms). */
public final class Result {
    public boolean accepted;
    /** aceito e a correção estimada é < deadbandMs com escala 1: a legenda já está sincronizada (offset zerado: não mexer) */
    public boolean inSync;
    /** o motor viu sinais de cortes (a legenda tem pedaços com deslocamentos diferentes): só aviso, nunca aplicado automaticamente (accepted = false) */
    public boolean cutsWarning;
    public double scale = 1.0, offsetMs = 0.0;
    /** deslocamento estimado antes da banda morta (só diagnóstico/avaliação) */
    public double rawOffsetMs;
    /** o deslocamento que as janelas mediram (antes do refino por inícios de fala): o modelo contra o qual uma janela extra confirma (AudioAligner.checkModel) */
    public double fitOffsetMs;
    /** evidência por janela: janelas com fala, as que concordam com o modelo dentro de 150 ms e o maior desvio (ms) */
    public int winsValid, winsAgree;
    public double winMaxDev;
    /** por janela com fala: o desvio ao modelo final (busca de +-150 ms) e se a janela é forte (confiável sozinha); aceite pela maioria robusta (as outras janelas ficam fora): trimmed */
    public double[] winDev;
    public boolean[] winStrong;
    public boolean trimmed;
    /** a escala é uma razão de fps conhecida (a resposta confiável: escalas livres exigem evidência bem maior) */
    public boolean scaleKnown;
    /** 0..1: confiança composta (só informativa; a decisão está em accepted) */
    public double confidence;
    public String reason = "";
    // evidências
    public double z, margin, nccMean, nccMin, f1, support;
    public int blocksValid, blocksAgree, windows;
    /** ajuste por partes (null = um só ajuste global); em ordem de fromMediaMs */
    public Segment[] segments;
    /** ajuste por partes: janelas fortes por trecho (dentro do trecho e a menos de pieceAgreeMs do modelo dele), maior incerteza de corte (ms) e se a prova por trecho fecha (ver AudioAligner.pieceEvidence) */
    public int[] pieceStrong;
    public long pieceSpanMs;
    public boolean piecesOk;
    /** v4/A3: incerteza do corte que abre cada trecho (ms; o do 1.º trecho é 0) e quantos trechos iniciais (atrás da posição) foram deitados fora da prova: o 1.º que ficou vale também para a parte de trás */
    public long[] cutSpans;
    public int behindDropped;
    /** o motor pede mais áudio: janelas {inicioMs, duracaoMs} (null/vazio = não precisa) */
    public long[][] more;
    /** só há dúvida de corte: o ajuste global vale por enquanto */
    public boolean pieceSuspect;
    /** milissegundos de áudio usados */
    public long audioMs;
    /** rodadas de janelas extras já usadas (preenchido pela sessão) */
    public int rounds;
    /** início de fala (diagnóstico): n, mediana e MAD de (início de fala do VAD - início da cue) com o modelo final; onsetApplied = correção somada (refino fino) */
    public int onsetN;
    public double onsetMed, onsetMad, onsetApplied;

    // ---- deriva (escala de fps: 1,001 e afins). Cada janela mede o atraso SEM escala; a escala só vale se a reta atraso(t) = a + b*t explica todas as janelas
    /** medida de cada janela (tempo do vídeo no centro, atraso local sem escala, NCC e z do pico, se é confiável sozinha) */
    public static final class Win {
        public long startMs;
        public double centerMs, delayMs, ncc, z, second;
        public boolean speech, confident;
    }
    public Win[] wins = new Win[0];
    /** v4 passo 3 / R1: aceite por BANDA (as janelas confiáveis cabem numa banda estreita; o modelo é a mediana): largura da banda (ms) e quantas janelas */
    public boolean bandAccepted;
    public double bandSpanMs;
    public int bandWins;
    /** a escala (1,001 ou outra razão de fps) foi aceita pela evidência das janelas (não por chute) */
    /** índice da janela confiável que ficou fora da reta de deriva (descartada na prova e na porta de desvio); -1 = nenhuma */
    public int driftDropWin = -1;
    /** as janelas de z alto concordam em torno da mediana (porta robusta, ver finalEvidence) */
    public boolean winConsensus = true;
    /** com a deriva provada: as janelas concordam com a reta (fortes <= driftGateDevMs, fracas <= driftWeakTolMs, maioria clara), ver AudioAligner.driftAgree */
    public boolean driftAgree = true;
    /** janelas com fala que cabem na reta (com a tolerância de cada uma) */
    public int winsFit;
    /** o resultado é o do plano B (motor de antes sobre as 3 janelas densas): o ajuste com 9 janelas não passou, ou discordou de uma escala de fps comum */
    public boolean planB;
    public boolean driftScale;
    /** invariante: o deslocamento aplicado contradiz em mais de shiftContraMs o que as janelas medem com busca larga (consenso das janelas fortes) */
    public boolean shiftContra;
    /** diagnóstico por janela no modelo final: posição, desvio estreito (±150 ms), desvio largo (±3 s), z */
    public String finDetail = "";
    /** inclinação ajustada livremente (ms de atraso por ms de filme), resíduos máximos (ms) com a escala escolhida e com escala 1,0, deriva medida nas janelas e no filme todo (ms) */
    public double driftSlope, driftResMs, unitResMs, driftMeasMs, driftContentMs;
    public int driftConfident;
    /** as janelas confiáveis discordam de uma reta de escala 1,0 (ou sugerem deriva sem prova ainda): vale pedir mais janelas, espalhadas pelo filme */
    public boolean driftSuspect;
    public long[][] driftMore;
    /** frase curta (diagnóstico): por que a deriva foi aceita ou não */
    public String driftNote = "";

    /** aplica o mapeamento global a um tempo da legenda */
    public double apply(double subMs) { return scale * subMs + offsetMs; }

    /** aplica o ajuste (por partes se houver) a um tempo da legenda */
    public double applySegments(double subMs) {
        if (segments == null || segments.length == 0) return apply(subMs);
        Segment cur = segments[0];
        for (int i = 1; i < segments.length; i++) if (subMs >= segments[i].fromSubMs) cur = segments[i];
        return cur.scale * subMs + cur.offsetMs;
    }

    @Override public String toString() {
        return String.format(Locale.ROOT, "%s k=%.5f off=%+.0fms conf=%.2f z=%.1f marg=%.2f ncc=%.2f/%.2f agree=%d/%d f1=%.2f seg=%s %s",
                accepted ? "ACEITA" : "recusada", scale, offsetMs, confidence, z, margin, nccMean, nccMin, blocksAgree, blocksValid, f1,
                segments == null ? "-" : java.util.Arrays.toString(segments), reason);
    }
}
