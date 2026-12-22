package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.ArrayList;
import java.util.Arrays;

/**
 * Sessão progressiva de um alinhamento: o app captura as janelas do plano inicial, chama {@link #solve()}; se {@code Result.more} vier preenchido,
 * captura as janelas pedidas, chama {@code addWindow} e {@code solve()} de novo (até {@link #MAX_ROUNDS} rodadas). Aplica só se {@code accepted}.
 * Não guarda nada além das janelas: pode ser refeita do zero a qualquer momento.
 */
public final class AudioSyncSession {
    public static final int MAX_ROUNDS = 6;

    private final Cue[] cues;
    private final long durationMs;
    private final AudioAligner.Params params;
    private final ArrayList<Window> windows = new ArrayList<>();
    private int rounds;

    public AudioSyncSession(Cue[] cues, long mediaDurationMs, AudioAligner.Params params) {
        this.cues = cues;
        this.durationMs = mediaDurationMs;
        this.params = params == null ? new AudioAligner.Params() : params;
    }

    /** plano inicial: n janelas de lenMs espalhadas entre 15% e 85% do filme; devolve {inicioMs, duracaoMs} (múltiplos de 10 ms) */
    public static long[][] plan(long durMs, int n, long lenMs) {
        long[][] w = new long[n][2];
        for (int i = 0; i < n; i++) {
            double fr = n == 1 ? 0.5 : 0.15 + 0.70 * i / (n - 1);
            long st = (long) (durMs * fr - lenMs / 2.0);
            st = Math.max(0, Math.min(st, durMs - lenMs));
            w[i][0] = st / 10 * 10;
            w[i][1] = lenMs;
        }
        return w;
    }

    /**
     * plano inicial guiado pela legenda: n janelas de lenMs nos trechos onde a legenda tem MAIS fala (densidade suavizada em +-2 min, para tolerar
     * deslocamentos de alguns minutos), afastadas entre si, fora dos 4% iniciais e finais. Sem fala suficiente (legenda curta) cai no plano uniforme.
     * Escolher onde ouvir é a maior alavanca de acerto: janelas em cenas sem diálogo (música, ação) não alinham nada.
     */
    public static long[][] planDense(Cue[] cues, long durMs, int n, long lenMs) {
        final int bin = 5000;
        int nb = (int) (durMs / bin) + 1;
        double[] sp = new double[nb];
        for (Cue c : cues) {
            if (!c.speech) continue;
            long e = c.speechEnd(true);
            for (long t = c.startMs; t < e && t < durMs; t += bin) sp[(int) (t / bin)] += Math.min(bin, e - t) / (double) bin;
        }
        int half = 24;   // +-2 min
        double[] pre = new double[nb + 1];
        for (int i = 0; i < nb; i++) pre[i + 1] = pre[i] + sp[i];
        int wb = (int) (lenMs / bin);
        long lo = Math.max(0, durMs / 25), hi = durMs - durMs / 25;
        if (hi - lo < lenMs * n) { lo = 0; hi = durMs; }
        long spacing = Math.min(360000L, Math.max(lenMs, (hi - lo - lenMs) / Math.max(1, n)));
        long[][] w = new long[n][2];
        boolean[] used = new boolean[nb];
        int got = 0;
        for (; got < n; got++) {
            double best = -1;
            int bi = -1;
            for (int i = (int) (lo / bin); (i + wb) * (long) bin <= hi && i + wb <= nb; i++) {
                boolean bad = false;
                for (int k = 0; k < got && !bad; k++) if (Math.abs(i * (long) bin - w[k][0]) < spacing) bad = true;
                if (bad) continue;
                int a = Math.max(0, i - half), b = Math.min(nb, i + wb + half);
                double d = (pre[b] - pre[a]) / (b - a);
                if (d > best) { best = d; bi = i; }
            }
            if (bi < 0 || best < 0.15) break;
            w[got][0] = bi * (long) bin / 10 * 10;
            w[got][1] = lenMs;
        }
        if (got < n) return plan(durMs, n, lenMs);
        Arrays.sort(w, (x, y) -> Long.compare(x[0], y[0]));
        return w;
    }

    /**
     * plano espalhado pelo filme (para ver a deriva da escala): n janelas de lenMs, uma em cada faixa de ~1/n do filme (centros em 10%, 50%, 90% para n = 3;
     * 10%, 30%, 50%, 70%, 90% para n = 5), cada uma no trecho de MAIOR densidade de falas da sua faixa (mesma densidade suavizada do planDense).
     * Faixas dos extremos vão até 4% e 96% do filme. Sem fala suficiente numa faixa cai no planDense inteiro.
     */
    public static long[][] planSpread(Cue[] cues, long durMs, int n, long lenMs) {
        if (n < 2 || durMs < lenMs * n) return planDense(cues, durMs, n, lenMs);
        final int bin = 5000;
        int nb = (int) (durMs / bin) + 1;
        double[] sp = new double[nb];
        for (Cue c : cues) {
            if (!c.speech) continue;
            long e = c.speechEnd(true);
            for (long t = c.startMs; t < e && t < durMs; t += bin) sp[(int) (t / bin)] += Math.min(bin, e - t) / (double) bin;
        }
        int half = 24;
        double[] pre = new double[nb + 1];
        for (int i = 0; i < nb; i++) pre[i + 1] = pre[i] + sp[i];
        int wb = (int) (lenMs / bin);
        double spacing = 0.80 / (n - 1), hw = 0.45 * spacing;
        long[][] w = new long[n][2];
        for (int z = 0; z < n; z++) {
            double fc = 0.10 + spacing * z;
            // o CENTRO da janela fica dentro de +-hw da faixa (faixas vizinhas não se misturam)
            long lo = Math.max((long) (durMs * 0.04), (long) (durMs * (fc - hw)) - lenMs / 2);
            long hi = Math.min(durMs - durMs / 25, (long) (durMs * (fc + hw)) + lenMs / 2);
            double best = -1;
            int bi = -1;
            for (int i = (int) (lo / bin); (i + wb) * (long) bin <= hi && i + wb <= nb; i++) {
                boolean clash = false;
                for (int k = 0; k < z; k++) if (Math.abs(i * (long) bin - w[k][0]) < lenMs + bin) clash = true;   // sem sobrepor uma janela já escolhida
                if (clash) continue;
                int a = Math.max(0, i - half), b = Math.min(nb, i + wb + half);
                double d = (pre[b] - pre[a]) / (b - a);
                if (d > best) { best = d; bi = i; }
            }
            if (bi < 0 || best < 0.05) return planDense(cues, durMs, n, lenMs);
            w[z][0] = bi * (long) bin / 10 * 10;
            w[z][1] = lenMs;
        }
        Arrays.sort(w, (x, y) -> Long.compare(x[0], y[0]));
        return w;
    }

    /**
     * união dos dois planos: as janelas densas (as de mais fala: dão o deslocamento com precisão, como no motor de antes) primeiro e, depois, as espalhadas
     * (que mostram a deriva) que não se sobrepõem a uma já escolhida.
     */
    public static long[][] planUnion(long[][] dense, long[][] spread, long lenMs) {
        ArrayList<long[]> out = new ArrayList<>();
        for (long[] d : dense) out.add(d);
        for (long[] s : spread) {
            boolean clash = false;
            for (long[] o : out) if (Math.abs(s[0] - o[0]) < lenMs) clash = true;
            if (!clash) out.add(s);
        }
        return out.toArray(new long[0][]);
    }

    /**
     * janelas NOVAS para uma segunda tentativa: n janelas de lenMs nos trechos de maior densidade de fala (as falas de todas as candidatas juntas) que não
     * se sobrepõem a nenhuma já ouvida (haveStarts, início de cada uma, mesmo comprimento) nem entre si. Sem lugar suficiente devolve as que couberem.
     */
    public static long[][] planFresh(Cue[] cues, long durMs, int n, long lenMs, long[] haveStarts) {
        final int bin = 5000;
        int nb = (int) (durMs / bin) + 1;
        double[] sp = new double[nb];
        for (Cue c : cues) {
            if (!c.speech) continue;
            long e = c.speechEnd(true);
            for (long t = c.startMs; t < e && t < durMs; t += bin) sp[(int) (t / bin)] += Math.min(bin, e - t) / (double) bin;
        }
        int wb = (int) (lenMs / bin);
        double[] pre = new double[nb + 1];
        for (int i = 0; i < nb; i++) pre[i + 1] = pre[i] + sp[i];
        long lo = Math.max(0, durMs / 25), hi = durMs - durMs / 25;
        ArrayList<long[]> out = new ArrayList<>();
        ArrayList<Long> taken = new ArrayList<>();
        for (long h : haveStarts) taken.add(h);
        for (int got = 0; got < n; got++) {
            double best = -1;
            int bi = -1;
            for (int i = (int) (lo / bin); (i + wb) * (long) bin <= hi && i + wb <= nb; i++) {
                long st = i * (long) bin;
                boolean clash = false;
                for (long t : taken) if (Math.abs(st - t) < lenMs + bin) { clash = true; break; }
                if (clash) continue;
                double d = (pre[i + wb] - pre[i]) / wb;
                if (d > best) { best = d; bi = i; }
            }
            if (bi < 0 || best < 0.15) break;
            long st = bi * (long) bin / 10 * 10;
            out.add(new long[]{st, lenMs});
            taken.add(st);
        }
        java.util.Collections.sort(out, (x, y) -> Long.compare(x[0], y[0]));
        return out.toArray(new long[0][]);
    }

    /** densidade (s de fala por s) em blocos de 5 s de uma lista de falas em tempo de VÍDEO, e as somas acumuladas */
    private static double[] presum(Cue[] cues, long durMs, int bin, int nb) {
        double[] sp = new double[nb];
        for (Cue c : cues) {
            if (!c.speech) continue;
            long e = c.speechEnd(true);
            for (long t = Math.max(0, c.startMs); t < e && t < durMs; t += bin) sp[(int) (t / bin)] += Math.min(bin, e - t) / (double) bin;
        }
        double[] pre = new double[nb + 1];
        for (int i = 0; i < nb; i++) pre[i + 1] = pre[i] + sp[i];
        return pre;
    }

    /** as falas da legenda no tempo do VÍDEO pelo modelo (tempoCorrigido = escala x tempoLegenda + deslocamento) */
    static Cue[] mapCues(Cue[] cues, double scale, double offsetMs) {
        Cue[] m = new Cue[cues.length];
        for (int i = 0; i < cues.length; i++) {
            Cue c = cues[i];
            m[i] = new Cue(Math.round(scale * c.startMs + offsetMs), Math.round(scale * c.endMs + offsetMs), c.chars, c.speech);
        }
        return m;
    }

    /**
     * janelas para CONFIRMAR uma correção suspeita: n janelas de lenMs que ainda não foram ouvidas, de preferência MAIS TARDE no filme do que todas as ouvidas (uma correção
     * que se sustenta no fim do filme não é um acaso do início), no trecho de maior fala (as falas da legenda levadas ao tempo do vídeo pelo modelo). Sem lugar mais tarde,
     * usa o melhor sítio livre.
     */
    public static long[][] planConfirm(Cue[] cues, double scale, double offsetMs, long durMs, int n, long lenMs, long[] haveStarts) { return planConfirm(cues, scale, offsetMs, durMs, n, lenMs, haveStarts, 0); }

    /** v4 passo 3 / N1: como acima, mas só com janelas que COMEÇAM a partir de minStartMs (0 = em qualquer sítio); sem lugar, devolve menos (ou nenhuma) */
    public static long[][] planConfirm(Cue[] cues, double scale, double offsetMs, long durMs, int n, long lenMs, long[] haveStarts, long minStartMs) {
        final int bin = 5000;
        int nb = (int) (durMs / bin) + 1;
        double[] pre = presum(mapCues(cues, scale, offsetMs), durMs, bin, nb);
        int wb = (int) (lenMs / bin);
        long lo = Math.max(0, durMs / 25), hi = durMs - durMs / 25;
        long later = 0;
        for (long h : haveStarts) later = Math.max(later, h + lenMs);
        ArrayList<Long> taken = new ArrayList<>();
        for (long h : haveStarts) taken.add(h);
        ArrayList<long[]> out = new ArrayList<>();
        for (int got = 0; got < n; got++) {
            long pick = -1;
            for (int pass = 0; pass < 2 && pick < 0; pass++) {
                double best = -1;
                for (int i = (int) (lo / bin); (i + wb) * (long) bin <= hi && i + wb <= nb; i++) {
                    long st = i * (long) bin;
                    if (st < minStartMs) continue;
                    if (pass == 0 && st < later) continue;
                    boolean clash = false;
                    for (long t : taken) if (Math.abs(st - t) < lenMs + bin) { clash = true; break; }
                    if (clash) continue;
                    double d = (pre[i + wb] - pre[i]) / wb;
                    if (d > best) { best = d; pick = st; }
                }
                if (best < 0.15) pick = -1;
            }
            if (pick < 0) break;
            out.add(new long[]{pick / 10 * 10, lenMs});
            taken.add(pick);
        }
        return out.toArray(new long[0][]);
    }

    /**
     * janelas que faltam à PROVA POR TROÇO: para cada trecho do ajuste por partes com menos de pieceMinStrong janelas fortes inteiras dentro dele, uma janela de lenMs no
     * sítio de maior fala DESSE trecho (as falas da legenda do trecho levadas ao tempo do vídeo pelo modelo dele), longe das bordas (zona incerta do corte) e das já ouvidas.
     */
    public static long[][] piecesMore(Cue[] cues, Result r, long durMs, long lenMs, long[] haveStarts, AudioAligner.Params P) {
        if (r == null || r.segments == null || r.segments.length < 2 || r.pieceStrong == null || r.pieceStrong.length != r.segments.length) return new long[0][];
        final int bin = 5000;
        int nb = (int) (durMs / bin) + 1;
        int wb = (int) (lenMs / bin);
        Segment[] sg = r.segments;
        int n = sg.length;
        ArrayList<Long> taken = new ArrayList<>();
        for (long h : haveStarts) taken.add(h);
        ArrayList<long[]> out = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            if (r.pieceStrong[k] >= P.pieceMinStrong) continue;
            long fromSub = k == 0 ? Long.MIN_VALUE / 4 : sg[k].fromSubMs, toSub = k == n - 1 ? Long.MAX_VALUE / 4 : sg[k + 1].fromSubMs;
            ArrayList<Cue> mine = new ArrayList<>();
            for (Cue c : cues) if (c.startMs >= fromSub && c.startMs < toSub) mine.add(new Cue(Math.round(sg[k].scale * c.startMs + sg[k].offsetMs), Math.round(sg[k].scale * c.endMs + sg[k].offsetMs), c.chars, c.speech));
            double[] pre = presum(mine.toArray(new Cue[0]), durMs, bin, nb);
            // o trecho no tempo do vídeo: do fim do corte anterior ao início do seguinte, com uma folga nas bordas
            long mlo = k == 0 ? 0 : Math.round(Math.max(sg[k].scale * sg[k].fromSubMs + sg[k].offsetMs, sg[k - 1].scale * sg[k].fromSubMs + sg[k - 1].offsetMs)) + 15_000;
            long mhi = k == n - 1 ? durMs : Math.round(Math.min(sg[k + 1].scale * sg[k + 1].fromSubMs + sg[k + 1].offsetMs, sg[k].scale * sg[k + 1].fromSubMs + sg[k].offsetMs)) - 15_000;
            mlo = Math.max(mlo, durMs / 25); mhi = Math.min(mhi, durMs - durMs / 25);
            double best = -1;
            long pick = -1;
            for (int i = (int) (mlo / bin); (i + wb) * (long) bin <= mhi && i + wb <= nb; i++) {
                long st = i * (long) bin;
                boolean clash = false;
                for (long t : taken) if (Math.abs(st - t) < lenMs + bin) { clash = true; break; }
                if (clash) continue;
                double d = (pre[i + wb] - pre[i]) / wb;
                if (d > best) { best = d; pick = st; }
            }
            if (pick < 0 || best < 0.15) continue;
            out.add(new long[]{pick / 10 * 10, lenMs});
            taken.add(pick);
        }
        return out.toArray(new long[0][]);
    }

    /** de onde vem o áudio de cada janela: o app captura (libVLC) e passa o VAD; os testes leem de um arquivo. null = falhou/cancelado */
    public interface Source {
        Window capture(long startMs, long lenMs, int index, int total) throws Exception;
    }

    /**
     * O laço completo do app: 3 janelas espalhadas pelo filme (planSpread; planDense se spread = false), resolve; se as janelas confiáveis sugerem deriva mas a prova
     * ainda não fecha, captura as janelas extras que o alinhador propõe (até maxDriftWindows janelas no total) e resolve de novo. Devolve null se uma captura falhou.
     * As janelas usadas ficam em usedOut[0] (se não for null).
     */
    public static Result analyze(Cue[] cues, long durMs, int nWin, long lenMs, Source src, AudioAligner.Params P, boolean spread, int dense, Window[][] usedOut) throws Exception {
        long[][] plan = spread ? planSpread(cues, durMs, nWin, lenMs) : planDense(cues, durMs, nWin, lenMs);
        if (dense > 0) plan = planUnion(planDense(cues, durMs, dense, lenMs), plan, lenMs);
        AudioSyncSession ses = new AudioSyncSession(cues, durMs, P);
        int total = plan.length, idx = 0;
        for (long[] p : plan) {
            Window w = src.capture(p[0], p[1], idx++, total);
            if (w == null) return null;
            ses.addWindow(w);
        }
        Result r = ses.solve();
        int extra = 0;
        while (r.driftMore != null && r.driftMore.length > 0 && extra < 2 && ses.windows() < P.maxDriftWindows) {
            extra++;
            total = ses.windows() + r.driftMore.length;
            for (long[] p : r.driftMore) {
                if (ses.windows() >= P.maxDriftWindows) break;
                Window w = src.capture(p[0], p[1], ses.windows(), total);
                if (w == null) return null;
                ses.addWindow(w);
            }
            r = ses.solve();
        }
        // cortes: o alinhador viu trechos com deslocamentos diferentes mas o ponto do corte ainda é incerto (ou falta prova num trecho): captura as janelas curtas que ele
        // pede dentro do intervalo incerto (bisseção) e resolve de novo; poucas rodadas e poucas janelas (só acontece onde antes a legenda era recusada)
        int cutRounds = 0;
        while (r.cutsWarning && !r.piecesOk && r.more != null && r.more.length > 0 && cutRounds < 5 && ses.windows() < P.maxDriftWindows + 6) {
            cutRounds++;
            total = ses.windows() + r.more.length;
            long[][] ask = r.more;
            for (long[] p : ask) {
                Window w = src.capture(p[0], p[1], ses.windows(), total);
                if (w == null) return null;
                ses.addWindow(w);
            }
            r = ses.solve();
        }
        r.windows = ses.windows();
        Window[] all = ses.all();
        // plano B: o motor de ANTES (3 janelas densas, uma resolução, sem prova de deriva) quando o ajuste de todas as janelas não passou, ou quando achou uma escala
        // de fps comum (25/23,976 etc.) sem ser deriva provada: o resultado nunca é pior que o do motor anterior
        if (dense > 0 && all.length >= dense && (!r.accepted || (!r.driftScale && Math.abs(r.scale - 1.0) > 1e-9))) {
            AudioAligner.Params L = new AudioAligner.Params();
            L.legacy = true;
            AudioSyncSession bs = new AudioSyncSession(cues, durMs, L);
            for (int i = 0; i < dense; i++) bs.addWindow(all[i]);
            Result b = bs.solve();
            if (b.accepted && AudioAligner.verifyModel(cues, all, b.scale, b.rawOffsetMs, P)) {
                boolean agree = r.accepted && Math.abs(b.scale - r.scale) < 1e-6 && Math.abs(b.rawOffsetMs - r.rawOffsetMs) < 400;
                if (!agree) {
                    b.planB = true;
                    b.windows = all.length;
                    b.driftNote = "plano B: motor anterior sobre as " + dense + " janelas densas" + (r.accepted ? " (o ajuste de todas as janelas discordou de uma escala de fps comum)" : " (o ajuste de todas as janelas não passou: " + r.reason.trim() + ")");
                    b.wins = r.wins;
                    r = b;
                }
            }
        }
        if (usedOut != null && usedOut.length > 0) usedOut[0] = all;
        return r;
    }


    /**
     * plano "perto de onde se está a ver" (porte exato de AudioSyncSession.planNear do Mac): n janelas de lenMs à frente da posição (a primeira logo depois de
     * posMs + 5 s, as outras espaçadas de gapMs), cada uma no trecho de MAIS fala dentro de +-30 s do seu ponto. Perto do fim do filme o plano recua para caber.
     */
    public static long[][] planNear(Cue[] cues, long durMs, int n, long lenMs, long posMs, long gapMs) {
        final int bin = 5000;
        int nb = (int) (durMs / bin) + 1;
        double[] sp = new double[nb];
        for (Cue c : cues) {
            if (!c.speech) continue;
            long e = c.speechEnd(true);
            for (long t = c.startMs; t < e && t < durMs; t += bin) sp[(int) (t / bin)] += Math.min(bin, e - t) / (double) bin;
        }
        double[] pre = new double[nb + 1];
        for (int i = 0; i < nb; i++) pre[i + 1] = pre[i] + sp[i];
        int wb = (int) (lenMs / bin);
        long hiLimit = durMs - durMs / 25;
        long first = Math.max(posMs + 5000, durMs / 25);
        long over = first + (n - 1) * gapMs + lenMs - hiLimit;
        if (over > 0) first = Math.max(durMs / 25, first - over);
        long[][] w = new long[n][2];
        for (int z = 0; z < n; z++) {
            long anchor = first + z * gapMs;
            long lo = Math.max(z == 0 ? posMs + 5000 : 0, anchor - 30000);
            long hi = Math.min(hiLimit - lenMs, anchor + 30000);
            lo = Math.max(lo, 0);
            double best = -1;
            long bs = Math.max(0, Math.min(anchor, durMs - lenMs));
            for (long s0 = lo / bin * bin; s0 <= hi; s0 += bin) {
                boolean clash = false;
                for (int k = 0; k < z; k++) if (Math.abs(s0 - w[k][0]) < lenMs + bin) clash = true;
                if (clash || s0 < lo) continue;
                int i = (int) (s0 / bin);
                if (i + wb > nb) break;
                double d = (pre[i + wb] - pre[i]) / wb;
                if (d > best) { best = d; bs = s0; }
            }
            w[z][0] = bs / 10 * 10;
            w[z][1] = lenMs;
        }
        return w;
    }

    /** contas da análise por etapas (para o registo e para a bancada) */
    public static final class NearStats {
        public int planned, failed, solves, cutRounds, tail;
        public boolean tailContradicts;
        public boolean stoppedEarly, stage1Accepted, early2;
        /** v4: com quantas janelas o resultado "early" saiu (0 = não saiu) e se foi a de 2 janelas (T2) */
        public int earlyWins;
        public boolean earlyTwo;
        /** v4 passo 3: a etapa 2 parou por ser inútil (F1) e com quantas janelas; janelas longe que falharam e foram saltadas (E1) */
        public boolean futile;
        public int futileWins, farFailed;
    }

    public interface Stop { boolean now(); }
    public interface Prefetch { void on(long[][] plan); }

    /**
     * v4/T1-T2: o resultado da etapa 1 já está tomado e é seguro de mostrar (ver {@link #earlyThree}/{@link #earlyTwo}); chamado na thread da análise, a meio dela: o resto (janela tardia,
     * 3.ª janela) corre depois como AUDITORIA e o resultado final de analyzeNear é exatamente o do v3. Quem chama compara a decisão final com a que mostrou (Decision.same).
     */
    public interface Early { void on(Result r, int windows, boolean two); }

    /** v4/T1: o resultado de 3 janelas é "já certa" ou uma correção pequena, sem sinais de cortes nem de deriva, e não é suspeito (as portas de Decision.markSuspect) */
    public static boolean earlyThree(Result r, AudioAligner.Params P) {
        return r.accepted && (r.driftMore == null || r.driftMore.length == 0) && !r.cutsWarning && !r.driftSuspect && !r.driftScale && !r.planB
                && Math.abs(r.scale - 1.0) < 1e-9 && (r.segments == null || r.segments.length <= 1)
                && Math.abs(r.rawOffsetMs) < P.bigShiftMs && r.winMaxDev <= P.suspectErrMs;
    }

    /** v4/T2: com 2 janelas, "já certa" só se as 2 são FORTES, concordam entre si e com o modelo a early2AgreeMs, e o deslocamento é ~0 (a regra de suspeita de 300 ms continua a valer) */
    public static boolean earlyTwo(Result r, AudioAligner.Params P) {
        if (!earlyThree(r, P)) return false;
        if (r.winsValid < 2 || r.winsAgree < r.winsValid || r.winMaxDev > P.early2AgreeMs || Math.abs(r.rawOffsetMs) > P.early2OffsetMs) return false;
        int strong = 0;
        if (r.winStrong != null) for (boolean b : r.winStrong) if (b) strong++;
        return strong >= 2;
    }

    /**
     * O laço do app com TEMPO LIMITADO (porte de analyzeNear do Mac): 3 janelas perto de onde se está a ver; resolve; se o alinhador aceita (sem pedir prova de
     * deriva) acabou. Senão, janelas longe do ponto, resolvendo a cada uma, até aceitar, até maxDriftWindows ou até stop(). Uma janela que falha ou que não cabe
     * no tempo NÃO deita fora as anteriores: resolve com o que há (>= 2 janelas). Devolve null se não deu para ter 2. Mesmas portas e mesmo plano B de analyze.
     * early2 (desligado por omissão; só com prova da bancada): aceita já com 2 janelas concordantes, escala 1 e sem suspeita de deriva.
     */
    public static Result analyzeNear(Cue[] cues, long durMs, long lenMs, long posMs, long gapMs, Source src, AudioAligner.Params P, Stop stop, Prefetch prefetch,
                                     boolean early2, Window[][] usedOut, NearStats stats) throws Exception {
        return analyzeNear(cues, durMs, lenMs, posMs, gapMs, src, P, stop, prefetch, early2, null, usedOut, stats);
    }

    /** como acima, com o resultado "early" (v4/T1-T2); sem {@code early} é exatamente o v3 */
    public static Result analyzeNear(Cue[] cues, long durMs, long lenMs, long posMs, long gapMs, Source src, AudioAligner.Params P, Stop stop, Prefetch prefetch,
                                     boolean early2, Early early, Window[][] usedOut, NearStats stats) throws Exception {
        long[][] near = planNear(cues, durMs, 3, lenMs, posMs, gapMs);
        if (prefetch != null) prefetch.on(near);
        AudioSyncSession ses = new AudioSyncSession(cues, durMs, P);
        ArrayList<Window> all = new ArrayList<>();
        stats.planned = near.length;
        Result r = null;
        for (long[] p : near) {
            if (stop.now()) { stats.stoppedEarly = true; break; }
            Window w = src.capture(p[0], p[1], all.size(), near.length);
            if (w == null) { stats.failed++; break; }
            ses.addWindow(w);
            all.add(w);
            if (early != null && P.early2Ok && all.size() == 2 && stats.earlyWins == 0) {
                // v4/T2: o resolvedor corre numa sessão à parte (o estado da sessão principal, e por isso o resultado final, ficam como no v3)
                AudioSyncSession two = new AudioSyncSession(cues, durMs, P);
                two.addWindow(all.get(0));
                two.addWindow(all.get(1));
                Result r2 = two.solve();
                stats.solves++;
                if (earlyTwo(r2, P)) {
                    r2.windows = 2;
                    stats.earlyWins = 2; stats.earlyTwo = true;
                    early.on(r2, 2, true);
                }
            }
            if (early2 && all.size() == 2) {
                Result r2 = ses.solve();
                stats.solves++;
                if (r2.accepted && (r2.driftMore == null || r2.driftMore.length == 0) && Math.abs(r2.scale - 1.0) < 1e-9 && !r2.driftSuspect && !r2.cutsWarning && r2.winsAgree >= 2) {
                    stats.early2 = true; stats.stage1Accepted = true; r2.windows = ses.windows();
                    if (usedOut != null && usedOut.length > 0) usedOut[0] = all.toArray(new Window[0]);
                    return r2;
                }
            }
        }
        if (all.size() < 2) { if (usedOut != null && usedOut.length > 0) usedOut[0] = all.toArray(new Window[0]); return null; }
        r = ses.solve();
        stats.solves++;
        stats.stage1Accepted = r.accepted && (r.driftMore == null || r.driftMore.length == 0);
        // v4/T1: a decisão está tomada; a verificação tardia que se segue passa a ser auditoria (só vale a pena avisar se ela vai mesmo correr)
        if (early != null && P.earlyReturn && stats.earlyWins == 0 && stats.stage1Accepted && P.tailCheck && !stats.stoppedEarly && stats.failed == 0 && earlyThree(r, P)) {
            boolean late = false;
            for (Window w : all) if (w.startMs >= P.lateFrac * durMs) late = true;
            if (!late) {
                stats.earlyWins = all.size();
                early.on(r, all.size(), false);
            }
        }
        // verificação tardia (v3): as 3 janelas de perto só vêem os primeiros minutos; uma legenda de OUTRO CORTE que é certa no início e errada depois passava como "certa". Com a etapa 1
        // aceite e nenhuma janela tardia, ouve UMA janela mais tarde no filme: só se for FORTE e CONTRADISSER o modelo (desvio > confirmTolMs) é que entra na sessão e a análise
        // continua como se a etapa 1 não tivesse aceite (janelas longe, depois os troços). Confirmada, incerta ou sem captura: o resultado fica como estava (nunca se recusa por isto).
        if (P.tailCheck && stats.stage1Accepted && !stats.stoppedEarly && stats.failed == 0 && !stop.now()) {
            boolean hasLate = false;
            for (Window w : all) if (w.startMs >= P.lateFrac * durMs) hasLate = true;
            if (!hasLate) {
                long[] have = new long[all.size()];
                for (int i = 0; i < have.length; i++) have[i] = all.get(i).startMs;
                long[][] pl = planConfirm(cues, r.scale, r.fitOffsetMs, durMs, 1, lenMs, have);
                if (pl.length > 0) {
                    Window w = src.capture(pl[0][0], pl[0][1], all.size(), all.size() + 1);
                    if (w != null) {
                        all.add(w);
                        stats.tail++;
                        AudioAligner.ModelCheck ck = AudioAligner.checkModel(cues, w, r.scale, r.fitOffsetMs, P);
                        if (ck.verdict == AudioAligner.CHECK_CONTRADICT) {
                            stats.tailContradicts = true;
                            ses.addWindow(w);
                            r = ses.solve();
                            stats.solves++;
                            stats.stage1Accepted = false;
                        }
                    }
                }
            }
        }
        final boolean allowFar = P.farWindows || (P.farIfStructure && (stats.tailContradicts || r.cutsWarning || r.driftSuspect));
        if (allowFar && !stats.stage1Accepted && !stats.stoppedEarly && stats.failed == 0) {
            long cx = 0;
            for (Window w : all) cx += w.startMs;
            final long cxf = cx / Math.max(1, all.size());
            long[][] far0 = planUnion(planSpread(cues, durMs, 6, lenMs), planDense(cues, durMs, 3, lenMs), lenMs);
            ArrayList<long[]> queue = new ArrayList<>();
            for (long[] f : far0) {
                boolean clash = false;
                for (Window w : all) if (Math.abs(w.startMs - f[0]) < lenMs) clash = true;
                if (!clash) queue.add(f);
            }
            java.util.Collections.sort(queue, (x, y) -> Long.compare(Math.abs(y[0] - cxf), Math.abs(x[0] - cxf)));
            ArrayList<Long> missed = new ArrayList<>();   // E1: os inícios das janelas longe que falharam (não se pedem outra vez)
            while (!(r.accepted && (r.driftMore == null || r.driftMore.length == 0)) && ses.windows() < P.maxDriftWindows) {
                if (stop.now()) { stats.stoppedEarly = true; break; }
                long[] next = null;
                if (r.driftMore != null) for (long[] m : r.driftMore) {
                    boolean have = false;
                    for (Window w : all) if (Math.abs(w.startMs - m[0]) < lenMs / 2) have = true;
                    for (long ms : missed) if (Math.abs(ms - m[0]) < lenMs / 2) have = true;
                    if (!have) { next = m; break; }
                }
                if (next == null && !queue.isEmpty()) next = queue.remove(0);
                if (next == null) break;
                Window w = src.capture(next[0], next[1], all.size(), Math.max(all.size() + 1, 6));
                if (w == null) {
                    // v4 passo 3 / E1: uma janela longe que falha (rede, servidor) não acaba a análise: passa à seguinte da fila, até farFailMax falhas (a seguir a isso é como antes)
                    if (stats.farFailed < P.farFailMax && !stop.now()) { stats.farFailed++; missed.add(next[0]); continue; }
                    stats.failed++;
                    break;
                }
                ses.addWindow(w);
                all.add(w);
                r = ses.solve();
                stats.solves++;
                // v4 passo 3 / F1: continuar é inútil (nenhuma janela confiável, ou confiáveis que não concordam com nenhum atraso): pára, a análise acaba recusada como acabaria
                if (AudioAligner.futile(r, all.size(), P)) { stats.futile = true; stats.futileWins = all.size(); break; }
            }
        }
        // troços (cortes): o alinhador viu trechos com deslocamentos diferentes mas a prova por trecho ainda não fecha (o corte é incerto, ou falta uma janela forte dentro de
        // um trecho): ouve as janelas que ele pede (bisseção do corte) e as que faltam a cada trecho, poucas rodadas e poucas janelas; só se aplica com a prova por trecho
        // (Result.piecesOk, a mesma de analyze): sem ela continua recusada, como antes
        int cutRounds = 0, extraWins = 0;
        if (allowFar && !stats.futile && r.cutsWarning && !r.piecesOk && r.more == null) { ses.resetRounds(); r = ses.solve(); stats.solves++; }   // as rodadas já se gastaram com sugestões que ninguém usou
        while (allowFar && !stats.futile && r.cutsWarning && !r.piecesOk && cutRounds < P.nearCutRounds && extraWins < P.nearCutExtraWins && !stats.stoppedEarly && stats.failed == 0) {
            ArrayList<long[]> ask = new ArrayList<>();
            if (r.more != null) for (long[] m : r.more) ask.add(m);
            long[] have = new long[all.size()];
            for (int i = 0; i < have.length; i++) have[i] = all.get(i).startMs;
            for (long[] m : piecesMore(cues, r, durMs, lenMs, have, P)) ask.add(m);
            if (ask.isEmpty()) break;
            cutRounds++;
            boolean got = false;
            for (long[] m : ask) {
                if (extraWins >= P.nearCutExtraWins) break;
                if (stop.now()) { stats.stoppedEarly = true; break; }
                boolean have2 = false;
                for (Window w : all) if (m[0] < w.startMs + w.durationMs() && m[0] + m[1] > w.startMs) have2 = true;
                if (have2) continue;
                Window w = src.capture(m[0], m[1], all.size(), all.size() + ask.size());
                if (w == null) { stats.failed++; break; }
                ses.addWindow(w);
                all.add(w);
                extraWins++;
                got = true;
            }
            if (!got) break;
            ses.resetRounds();
            r = ses.solve();
            stats.solves++;
            stats.cutRounds = cutRounds;
        }
        r.windows = ses.windows();
        final int dense = 3;
        // v4 passo 3 / F1: parou por ser inútil (janelas confiáveis que não concordam): o plano B (maioria das janelas, verifyModel) NÃO corre; com as janelas que ficaram por ouvir a maioria de 3 contra 2 aceitava um modelo que 2 janelas confiáveis contradizem
        if (!stats.futile && all.size() >= dense && (!r.accepted || (!r.driftScale && Math.abs(r.scale - 1.0) > 1e-9))) {
            AudioAligner.Params L = new AudioAligner.Params();
            L.legacy = true;
            AudioSyncSession bs = new AudioSyncSession(cues, durMs, L);
            for (int i = 0; i < dense; i++) bs.addWindow(all.get(i));
            Result b = bs.solve();
            Window[] arr = all.toArray(new Window[0]);
            if (b.accepted && AudioAligner.verifyModel(cues, arr, b.scale, b.rawOffsetMs, P)) {
                boolean agree = r.accepted && Math.abs(b.scale - r.scale) < 1e-6 && Math.abs(b.rawOffsetMs - r.rawOffsetMs) < 400;
                if (!agree) {
                    b.planB = true;
                    b.windows = all.size();
                    b.driftNote = "plano B: motor anterior sobre as " + dense + " primeiras janelas" + (r.accepted ? " (o ajuste de todas as janelas discordou de uma escala de fps comum)" : " (o ajuste de todas as janelas não passou: " + r.reason.trim() + ")");
                    b.wins = r.wins;
                    r = b;
                }
            }
        }
        if (usedOut != null && usedOut.length > 0) usedOut[0] = all.toArray(new Window[0]);
        return r;
    }

    /** densidade de fala (s de fala da legenda por s de janela) de uma janela do vídeo, contando as falas pelo tempo da legenda como está (sem ajuste) */
    static double density(Cue[] cues, Window w) {
        long a = w.startMs, b = w.startMs + w.durationMs();
        double sp = 0;
        for (Cue c : cues) {
            if (!c.speech) continue;
            long e = c.speechEnd(true);
            long lo = Math.max(a, c.startMs), hi = Math.min(b, e);
            if (hi > lo) sp += hi - lo;
        }
        return sp / Math.max(1, b - a);
    }

    /**
     * "Ouvir uma vez, testar todas": resolve UMA legenda contra janelas já capturadas e passadas pelo VAD (o áudio não depende da legenda), com as mesmas portas
     * de analyze (inclusive o plano B sobre as `dense` janelas de maior densidade de fala DESTA legenda). Não captura nada. Devolve null se não há janelas.
     */
    public static Result solveCached(Cue[] cues, Window[] cached, long durMs, AudioAligner.Params P, int dense) {
        if (cached == null || cached.length == 0) return null;
        AudioSyncSession ses = new AudioSyncSession(cues, durMs, P);
        // as janelas em ordem de densidade desta legenda (as mais densas primeiro: é o que o plano B espera)
        Integer[] ord = new Integer[cached.length];
        for (int i = 0; i < ord.length; i++) ord[i] = i;
        final double[] dn = new double[cached.length];
        for (int i = 0; i < dn.length; i++) dn[i] = density(cues, cached[i]);
        Arrays.sort(ord, (x, y) -> { int c = Double.compare(dn[y], dn[x]); return c != 0 ? c : Integer.compare(x, y); });
        int cap = Math.min(cached.length, Math.max(P.maxDriftWindows, 3));
        for (int i = 0; i < cap; i++) ses.addWindow(cached[ord[i]]);
        Result r = ses.solve();
        r.windows = ses.windows();
        Window[] all = ses.all();
        if (dense > 0 && all.length >= dense && (!r.accepted || (!r.driftScale && Math.abs(r.scale - 1.0) > 1e-9))) {
            AudioAligner.Params L = new AudioAligner.Params();
            L.legacy = true;
            AudioSyncSession bs = new AudioSyncSession(cues, durMs, L);
            for (int i = 0; i < dense; i++) bs.addWindow(all[i]);
            Result b = bs.solve();
            if (b.accepted && AudioAligner.verifyModel(cues, all, b.scale, b.rawOffsetMs, P)) {
                boolean agree = r.accepted && Math.abs(b.scale - r.scale) < 1e-6 && Math.abs(b.rawOffsetMs - r.rawOffsetMs) < 400;
                if (!agree) {
                    b.planB = true;
                    b.windows = all.length;
                    b.driftNote = "plano B: motor anterior sobre as " + dense + " janelas de maior densidade";
                    b.wins = r.wins;
                    r = b;
                }
            }
        }
        return r;
    }

    public Window[] all() { return windows.toArray(new Window[0]); }

    public void addWindow(Window w) { windows.add(w); }

    public int windows() { return windows.size(); }

    public int rounds() { return rounds; }

    /** a análise "near" gasta rodadas com as janelas que o alinhador sugere em cada recusa (suggestMore) sem as usar: antes de pedir as dos troços, recomeça a contagem */
    public void resetRounds() { rounds = 0; }

    /** resolve com as janelas atuais; se pedir mais áudio e ainda há rodadas, a próxima chamada deve vir depois de addWindow */
    public Result solve() {
        Result r = AudioAligner.solve(cues, windows.toArray(new Window[0]), durationMs, params);
        r.rounds = rounds;
        if (r.more != null && r.more.length > 0) {
            if (rounds >= MAX_ROUNDS) r.more = null; else rounds++;
        }
        return r;
    }
}
