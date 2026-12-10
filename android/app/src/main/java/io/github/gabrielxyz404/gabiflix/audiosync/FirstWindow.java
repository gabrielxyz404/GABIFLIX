package io.github.gabrielxyz404.gabiflix.audiosync;

/**
 * 1.ª fala certa com UMA janela curta (15-20 s) lida enquanto passam os logótipos.
 * Só usa a API pública do Arbiter (observe/regionize/decide) com uma cópia dos parâmetros: escala do contentor FIXA e atraso a +-45 s.
 * Nunca decide sozinha uma escala: o resultado é "confirma" ou "corrige o atraso de X ms" e quem chama só o aplica se a escolha já tinha prova.
 * Corre numa thread de fundo de baixa prioridade com prazo; nunca bloqueia o player.
 */
public final class FirstWindow {
    private FirstWindow() {}

    public static final long WIN_MS = 18_000, FROM_MS = 60_000, TO_MS = 240_000, LAG_MS = 45_000;

    public static final class Out {
        /** 0 = sem resultado, 1 = confirma (atraso atual certo), 2 = corrige (deltaMs), 3 = contradiz sem hipótese clara */
        public int state;
        public double deltaMs;
        /** Z da melhor hipótese (só para decidir se vale aplicar) */
        public double z;
        public String note = "";
        public long cpuNs;
    }

    /** início da janela (ms) em 01:00-04:00 com mais fala da legenda ativa (já no tempo do ficheiro); -1 se a zona é demasiado vazia (< 6 falas) */
    public static long pickStart(Cue[] cues, long durMs) {
        long hi = Math.min(TO_MS, durMs - WIN_MS - 1000);
        if (cues == null || hi < FROM_MS) return -1;
        long best = -1;
        double bestV = 0;
        for (long s = FROM_MS; s <= hi; s += 2000) {
            double v = 0;
            int n = 0;
            for (Cue c : cues) {
                if (!c.speech || c.endMs <= s || c.startMs >= s + WIN_MS) continue;
                long a = Math.max(s, c.startMs), b = Math.min(s + WIN_MS, c.endMs);
                v += b - a;
                n++;
            }
            if (n >= 6 && v > bestV) { bestV = v; best = s; }
        }
        return best;
    }

    /** parâmetros para uma janela só: lag +-45 s, escala única fixa, uma região basta (a decisão fica só "confirma/corrige", nunca aplica sozinha) */
    public static Arbiter.Params params(double scale) {
        Arbiter.Params P = new Arbiter.Params();
        P.lagFrames = (int) (LAG_MS / P.frameMs);
        P.scales = new double[]{scale};
        P.prior = new double[]{1.0};
        P.curPrior = 1.0;
        P.minRegions = 1;
        P.bigRegions = 1;
        P.thirdsRule = false;
        P.minCoverage = 0;
        P.bigCoverage = 0;
        P.famCoverage = 0;
        P.extraWins = 0;
        return P;
    }

    /**
     * @param mask  as falas da legenda no tempo do ficheiro com o atraso atual aplicado (a escala do contentor já aplicada)
     * @param w     a janela de áudio ouvida
     */
    public static Out check(Cue[] mask, Window w, long durMs, AudioAligner.Params AP, double scale) {
        Out o = new Out();
        long t0 = System.nanoTime();
        try {
            Arbiter.Params P = params(scale);
            int bms = (int) (Math.max(P.frameMs, (w.durationMs() / P.frameMs - 5) * P.frameMs));
            Arbiter.Obs[] ob = Arbiter.observe(mask, new Window[]{w}, AP, P, bms);
            java.util.ArrayList<Arbiter.Obs> l = new java.util.ArrayList<>();
            for (Arbiter.Obs q : ob) { q.win = 0; l.add(q); }
            Arbiter.regionize(l, P);
            Arbiter.Verdict v = Arbiter.decide(new Arbiter.Obs[][]{l.toArray(new Arbiter.Obs[0])}, new double[]{1.0}, new double[]{0.0}, durMs, P, new boolean[]{true});
            o.note = v.describe();
            if (v.best != null) o.z = v.best.z;
            if (v.state == Arbiter.ALREADY_ALIGNED) o.state = 1;
            else if (v.state == Arbiter.APPLY && v.best != null) {
                if (Math.abs(v.best.deltaMs) <= P.noCorrTolMs) o.state = 1;
                else { o.state = 2; o.deltaMs = v.best.deltaMs; }
            } else if (v.state == Arbiter.NEED_MORE || v.state == Arbiter.REJECT) o.state = v.contradicts > 0 ? 3 : 0;
        } catch (Throwable t) {
            o.state = 0;
            o.note = "erro " + t.getClass().getSimpleName();
        }
        o.cpuNs = System.nanoTime() - t0;
        return o;
    }

    /** interface para o canal C (outro agente): recebe o PCM JÁ REDUZIDO (probabilidade de fala a 10 ms por amostra) e a posição no filme, sem ler áudio aqui */
    public static Out checkReduced(Cue[] mask, long startMs, float[] speechP10ms, long durMs, AudioAligner.Params AP, double scale) {
        return check(mask, new Window(startMs, speechP10ms), durMs, AP, scale);
    }

    /** lê e verifica numa thread de fundo (prioridade mínima); cb corre nessa thread, no máximo uma vez; deadlineMs corta a espera da captura */
    public static Thread launch(final Cue[] mask, final long durMs, final V5Flow.Grab grab, final AudioAligner.Params AP, final double scale, final java.util.function.Consumer<Out> cb) {
        Thread t = new Thread(() -> {
            Out o = new Out();
            try {
                long st = pickStart(mask, durMs);
                if (st < 0) { o.note = "zona sem fala"; cb.accept(o); return; }
                Window w = grab.get(st, WIN_MS);
                if (w == null) { o.note = "sem janela"; cb.accept(o); return; }
                o = check(mask, w, durMs, AP, scale);
            } catch (Throwable e) {
                o.note = "erro " + e.getClass().getSimpleName();
            }
            cb.accept(o);
        }, "primeira-fala");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
        return t;
    }
}
