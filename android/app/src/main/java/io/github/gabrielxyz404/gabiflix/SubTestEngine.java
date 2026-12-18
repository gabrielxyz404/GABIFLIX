package io.github.gabrielxyz404.gabiflix;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Teste de legendas (modo escondido): a lógica toda, sem Android, para ser provada na JVM. Mede, por título, sem tocar vídeo: pesquisa de legendas PT,
 * moviehash (128 KB + tamanho), escolha da legenda e, na fase de áudio, o acerto pelo áudio só com janelas HTTP Range.
 *
 * Modos: COMPLETO (por título: fase leve + áudio com a fonte que o player escolheria e as janelas do motor de produção, e, só se RUN_OLD_ENGINE estiver ligado, o motor antigo para comparar; desligado por omissão)
 * e POUPANÇA (fase leve em todos os títulos; áudio só numa amostra de N, com a fonte 1080p mais leve e só a etapa 1 do motor (3 janelas perto)).
 * Limite de dados em bytes (-1 = sem limite): pára sozinho e fica com os resultados do que já fez. Pausa por rede errada, bateria < 20 % sem carregar
 * e (na TV) quando o utilizador começa a ver algo; retoma onde ficou. O estado é Serializable: sobrevive a o processo morrer.
 */
final class SubTestEngine {
    static final int MODE_COMPLETE = 0, MODE_SAVER = 1;
    static final int NET_WIFI = 0, NET_MOBILE = 1;
    static final long GB = 1L << 30;
    static final int NETK_NONE = 0, NETK_WIFI = 1, NETK_MOBILE = 2;
    /** o teste por omissão e as escolhas do ecrã: quantos títulos medir (sorteados de todo o catálogo) */
    /** o passo "motor antigo" (corre o motor antigo só para comparar) está desligado por omissão: o teste é mais rápido e gasta menos dados. Para o voltar a ligar: true aqui ou, em builds de teste, extra de intent gfMotorAntigo=1 */
    static final boolean RUN_OLD_ENGINE = false;

    static final int DEFAULT_TITLES = 50;
    static final int[] TITLE_CHOICES = {50, 100, 300};
    /** modo verdade: poucos títulos (cada um custa 1-2 GB), janelas por título e duração de cada uma (s) */
    static final int DEFAULT_TRUTH_TITLES = 25;
    static final int[] TRUTH_TITLE_CHOICES = {10, 25, 50, 100};
    static final int[] TRUTH_WINS_CHOICES = {24, 30, 35, 40};
    static final int[] TRUTH_SEC_CHOICES = {20, 25, 30};

    static final class Config implements Serializable {
        private static final long serialVersionUID = 1L;
        int mode = MODE_COMPLETE, net = NET_WIFI, titles = DEFAULT_TITLES, sampleN = 40;
        /** limite total em bytes; -1 = sem limite */
        long limitBytes = -1;
        /** semente do sorteio dos títulos: gerada no início de cada teste e guardada com o estado (retomar mantém a lista) */
        long seed = newSeed();
        /** só nos testes automáticos: servidor falso (catálogos, fontes, legendas) em vez da conta */
        String mockBase;
        boolean compareOld = RUN_OLD_ENGINE;
        /** só nos testes automáticos: addons de legendas da conta falsos, "nome=endereço,nome=endereço" (na conta a sério vêm do addonCollectionGet; nunca se guardam endereços reais) */
        String mockSubBases;
        /** repetição: a lista EXATA de títulos de um teste anterior (em vez de sortear) e de onde veio (ultimo | ficheiro); seed passa a ser a do original. Campos novos: estados antigos ficam null/0 */
        ArrayList<Title> repeatList;
        String repeatDe = "";
        long repeatSeed;
        /** MODO VERDADE (campos novos: estados guardados antes ficam a false/0): além do teste normal, por título com legenda PT e fonte lê truthWins janelas de truthWinSec segundos
         *  espalhadas pelo filme e calcula, para cada legenda (PT e referências), a verdade (SubTestTruth). Implica o modo Completo. */
        boolean truth;
        /** corrigir (campo novo: estados antigos ficam a false): nos títulos com a legenda PT recusada pelo áudio, ou sem PT, traduz a inglesa, confere-a pelo áudio e guarda-a para o leitor */
        boolean fix;
        int truthWins = 35, truthWinSec = 25;
    }

    static long newSeed() { return new java.security.SecureRandom().nextLong(); }

    static final class Title implements Serializable {
        private static final long serialVersionUID = 1L;
        String imdb = "", name = "", type = "movie", catalog = "";
        /** movie: o próprio código; série: código:temporada:episódio (preenchido na fase leve) */
        String videoId = "";
        long runtimeMs;
        /** só para escolher a amostra de 50/100 (campos novos: estados guardados antes ficam com 0 e null) */
        int year;
        String genre = "";
    }

    static final class Row implements Serializable {
        private static final long serialVersionUID = 1L;
        int idx;
        String imdb = "", name = "", type = "", catalog = "";
        /** movie ou série (id:S:E) */
        String videoId = "";
        /** ok | sem_fonte | sem_legenda | falha */
        String light = "";
        /** origem da legenda escolhida: hash | titulo | nenhuma */
        String subOrigin = "nenhuma";
        int ptCount;
        boolean hashTried, hashOk;
        /** diagnóstico do moviehash (campos novos: linhas guardadas antes ficam a zero/null): motivo se falhou (categoria curta, sem endereços), enviado ao addon,
         *  itens que o addon devolveu, quantas legendas PT e quantas referências de outro idioma o addon marcou como "casa com o hash", se o addon manda o campo "m",
         *  e a fonte onde o hash foi calculado (a que o player tocaria) */
        String hashErr = "", hashSrc = "";
        boolean hashSent, addonMatchField, plainFallback;
        int addonItems, hashHitsPt, hashHitsRef;
        String fonte = "";
        long lightMs, lightBytes;
        /** addons de legendas (só NOMES, nunca endereços; linhas guardadas antes ficam a null): PT que cada um deu, o tempo (ms, "timeout" ou "erro") e o que deu a legenda escolhida */
        java.util.LinkedHashMap<String, Integer> addonPt;
        java.util.LinkedHashMap<String, String> addonMs;
        String addonChosen = "";
        /** quando a legenda PT existia mas não descarregou: o addon (só o NOME) a que se foi buscar e o motivo curto (sem endereços); campos novos: linhas antigas ficam vazias */
        String addonTried = "", subWhy = "";
        /** só nas falhas com legenda de IA: as 2 primeiras falas da resposta recebida (só texto da legenda, 80 caracteres cada, sem endereços); null = sem amostra */
        java.util.ArrayList<String> subSample;
        // áudio
        boolean audioDone;
        /** FIX | OK | REFUSED | ERROR | CANCELLED | SKIPPED */
        String audio = "";
        /** corrigir (campos novos): guardada | recusada | sem_inglesa | erro | "" (não tentou) */
        String fix = "", fixNote = "";
        long fixMs, fixBytes;
        double offsetMs, scale = 1.0, z, estErrMs = -1;
        int winsAgree, winsValid, windows;
        long audioMs, audioBytes;
        /** de onde veio o resultado: near_etapa1, near_etapa2, parcial, recusa... */
        String origem = "";
        /** v3 (campos novos: linhas antigas ficam a zero): quantas legendas PT havia, quantas outras foram testadas, qual ficou (0 = a 1.ª; n = a n-ésima PT do addon),
         *  a variante dela (PT/BR/?), janelas de confirmação extra, rondas de corte, janelas do controlo do fim e partes extra de captura (captura curta continuada) */
        int subTried, subTriedOf, subKept, confirmWins, cutRounds, tailWins, capParts;
        String subVariant = "", flowNote = "";
        boolean suspect, demoted;
        /** v4/M2: os dados para repetir a análise de áudio offline (SubTestReplay: janelas de fala quantizadas + falas das legendas, sem endereços); "" = não gravado.
         *  No modo verdade é o replay v3 com TODAS as janelas (as do produto e as da verdade) e as referências */
        String replay = "";
        /** modo verdade (campos novos: linhas antigas ficam vazias/zero): o objeto JSON "verdade" (SubTestTruth.json), a classe do título, janelas lidas e com fala, tempo e dados da leitura, e se parou antes de ler todas */
        String truth = "", truthClass = "", truthClassP0 = "", truthNote = "";
        int truthWinsRead, truthWinsInfo;
        long truthMs, truthBytes;
        boolean truthPartial;
        /** modo verdade: o resultado do oráculo para a legenda ativa (p0), em estruturas leves, para o resumo comparar com o que o produto fez (null = sem verdade) */
        Boolean productRight;
        /** v4/B2: fontes que eram um vídeo de aviso (muito mais curto do que o título; poucas centenas de KB) e foram saltadas, na fase leve (pelo tamanho) e na de áudio (pela captura); campo novo: linhas antigas ficam a zero */
        int noticeSkips;
        /** v4/M1: o caminho do player na escolha da legenda (campos novos: linhas antigas ficam vazias/zero). embPt: 0 = não vi, 1 = o ficheiro não tem PT embutida, 2 = só forçada,
         *  3 = tem PT embutida completa (o player usa-a); pathRef = referência de tempo usada (hash, embutida, nenhuma); pathKind = como a legenda foi escolhida (alinhada, PT do hash,
         *  consenso, lista); pathAligned = quantas PT alinharam; textShiftMs = deslocamento que o texto aplicou à legenda escolhida (o áudio mede o que sobra) */
        int embPt, pathAligned, pathCands, pathRank;
        String pathRef = "", pathKind = "";
        long textShiftMs;
        /** v4 passo 3 / M5: também a escala e se foi por partes (o replay precisa deles para DESFAZER o que o texto fez à legenda) */
        double textScale = 1.0;
        boolean textPieced;
        /** v4 passo 3 / M5 (campos novos: linhas antigas ficam a zero/vazio): a legenda escolhida foi alinhada por texto; a referência de tempo foi a embutida (X1) */
        boolean pathChosenAligned;
        /** o resultado cedo (T1/T2) que o produto mostra antes do fim: instante (ms desde o início da análise), janelas ouvidas, o que era (OK/FIX), e se a auditoria o confirmou; earlyMs = 0 = não houve */
        long earlyMs;
        int earlyWins;
        String earlyKind = "";
        boolean earlySame;
        /** o que o produto faz no ecrã: a legenda trocada por outra PT (a ativa recusada e outra limpa) conta como acerto (audio = SWAP); o tempo até acertar é o do resultado cedo, se a auditoria o confirmou */
        boolean swapped;
        long productMs;
        /** regras do passo 3 que atuaram nesta análise (texto curto: banda, futil@N, longe-falhadas=N, x1, n1) e quantas vezes se tentou outra fonte por erro do libVLC */
        String rules = "";
        int srcRetries;
        /** legendas v5 (F3; campos novos: linhas antigas ficam vazias/zero): estado do árbitro, melhor e segunda hipótese (só números), margem, regiões, grupos, janelas curtas extra, leitura estimada (MB) e se o v4 contou (NEED_MORE + hipótese coincidente) */
        String v5Estado = "", v5Melhor = "", v5Segunda = "";
        double v5Margem;
        int v5Regioes, v5Grupos, v5Extra, v5Mb;
        boolean v5V4;
        // motor antigo
        boolean oldDone;
        String oldAudio = "";
        double oldOffsetMs;
        long oldMs, oldBytes;
        String note = "";
        String fail = "";
    }

    static final class State implements Serializable {
        private static final long serialVersionUID = 1L;
        Config cfg;
        ArrayList<Title> titles = new ArrayList<>();
        ArrayList<Row> rows = new ArrayList<>();
        /** fase 1 (leve, ou completo) e fase 2 (áudio da amostra, só na Poupança) */
        int phase = 1;
        /** próximo título a medir (fase 1) ou próximo da amostra (fase 2) */
        int next;
        ArrayList<Integer> sample = new ArrayList<>();
        long bytesLight, bytesAudio;
        /** v4 passo 3 / M5: dos bytesAudio, os do motor antigo (só para comparar: não são custo do produto) */
        long bytesOld;
        long startedAt, finishedAt, pausedMs, activeMs;
        boolean limitHit, cancelled, finished;
        /** por que rede passaram os dados (campos novos: estados guardados antes ficam a false) */
        boolean sawWifi, sawMobile;
        /** "" = a correr */
        String pausedReason = "";
        int pauseCount;
        String phaseNote = "";
        // progresso ao vivo (campos novos, compatíveis com estados guardados antes: ficam a zero/vazio)
        /** título em curso (com SxEy nas séries) e passo em curso: "a escolher títulos", "a procurar fontes", "moviehash", "a procurar legendas", "áudio janela k/n", "motor antigo" */
        volatile String curTitle = "", curStep = "";
        /** tempo ativo total (desta execução e das anteriores) e estimativa do que falta (-1 = ainda sem títulos acabados); atualizados a cada segundo */
        volatile long elapsedMs, etaMs = -1;
        /** tempo e contagem dos títulos já acabados na fase em curso (sem pausas): a média que dá a estimativa */
        long workMs;
        int workTitles;
    }

    interface Measurer {
        /** fase leve: pesquisa, fonte, moviehash, escolha da legenda. Preenche a linha e devolve-a; os bytes vão para ctl.light */
        Row light(Title t, int idx, Ctl ctl) throws Exception;
        /** fase de áudio da linha (a legenda escolhida e a fonte são refeitas por ela); os bytes vão para ctl.audio */
        void audio(Row r, Title t, boolean complete, boolean compareOld, Ctl ctl) throws Exception;
        /** escolhe os títulos (fonte do catálogo): os cfg.titles da amostra, já na ordem de teste; chamado uma vez */
        List<Title> pick(Config c) throws Exception;
        /** bytes de rede gastos na última escolha de títulos (catálogos e fichas): contam nos dados do teste */
        default long takePickBytes() { return 0; }
        /** modo verdade: depois do áudio do produto, lê as janelas da verdade e preenche r.truth e r.replay (v3); os bytes vão para ctl.audio. Por omissão não faz nada */
        default void truth(Row r, Title t, Ctl ctl) throws Exception {}
        /** corrigir: traduz a inglesa, confere-a pelo áudio e guarda-a para o leitor (preenche r.fix); os bytes vão para ctl.audio. Por omissão não faz nada */
        default void fix(Row r, Title t, Ctl ctl) throws Exception {}
    }

    interface Env {
        boolean networkOk(int net);
        int batteryPct();
        boolean charging();
        /** a rede em uso agora: NETK_NONE, NETK_WIFI ou NETK_MOBILE (só para dizer no resultado por onde passaram os dados) */
        default int netKind() { return NETK_NONE; }
        /** na TV: o utilizador está a ver algo (ou noutra app em primeiro plano) */
        boolean userBusy();
        void sleep(long ms) throws InterruptedException;
        long now();
    }

    interface Listener { void on(State s); }

    static final class Ctl {
        volatile boolean cancel;
        final AtomicLong light = new AtomicLong(), audio = new AtomicLong();
        /** o que está a ser medido (a medição escreve; o motor copia para o State a cada segundo) */
        volatile String title = "", step = "";
        /** modo verdade: chamado pela medição ENTRE janelas; espera enquanto o teste está em pausa e devolve false se foi cancelado ou chegou ao limite de dados */
        volatile Gate gate;
    }

    interface Gate { boolean pass() throws InterruptedException; }

    private final Config cfg;
    final State st;
    private final Measurer m;
    private final Env env;
    private final Listener listener;
    private volatile Listener tickListener;
    private volatile boolean tickOn;
    private Thread ticker;
    private long runT0;
    final Ctl ctl = new Ctl();

    SubTestEngine(State st, Measurer m, Env env, Listener l) {
        this.st = st; this.cfg = st.cfg; this.m = m; this.env = env; this.listener = l;
    }

    static State fresh(Config c) {
        State s = new State();
        s.cfg = c;
        s.startedAt = System.currentTimeMillis();
        return s;
    }

    void cancel() { ctl.cancel = true; st.cancelled = true; }

    private void publish() { try { refreshLive(); } catch (Throwable ignored) {} try { if (listener != null) listener.on(st); } catch (Throwable ignored) {} }

    /** o motivo pelo qual não se deve medir agora, ou null */
    String pauseReason() {
        int nk = env.netKind();
        if (nk == NETK_WIFI) st.sawWifi = true; else if (nk == NETK_MOBILE) st.sawMobile = true;
        if (!env.networkOk(cfg.net)) return cfg.net == NET_WIFI ? "sem Wi-Fi" : "sem ligação";
        if (env.batteryPct() >= 0 && env.batteryPct() < 20 && !env.charging()) return "bateria abaixo de 20 %";
        if (env.userBusy()) return "a ver outra coisa";
        return null;
    }

    boolean overLimit() { return cfg.limitBytes >= 0 && st.bytesLight + st.bytesAudio >= cfg.limitBytes; }

    private synchronized void syncBytes() { st.bytesLight += ctl.light.getAndSet(0); st.bytesAudio += ctl.audio.getAndSet(0); }

    /** chamado a cada segundo (thread própria) com o estado já atualizado; só para refrescar a notificação: não guarda nada */
    void onTick(Listener l) { tickListener = l; }

    /** passa para o State o que está ao vivo: bytes (os contadores atómicos), título, passo, tempo e estimativa. Barato e seguro de qualquer thread */
    synchronized void refreshLive() {
        syncBytes();
        st.curTitle = ctl.title; st.curStep = ctl.step;
        st.elapsedMs = st.finished ? st.activeMs : st.activeMs + Math.max(0, env.now() - runT0);
        int total = st.phase == 2 ? st.sample.size() : (st.titles.isEmpty() ? cfg.titles : st.titles.size());
        int left = Math.max(0, total - st.next);
        st.etaMs = st.workTitles >= 1 ? (st.workMs / st.workTitles) * left : -1;
    }

    private void startTicker() {
        tickOn = true;
        ticker = new Thread(() -> {
            while (tickOn) {
                try { Thread.sleep(1000); } catch (InterruptedException e) { return; }
                if (!tickOn) return;
                try {
                    refreshLive();
                    Listener l = tickListener;
                    if (l != null) l.on(st);
                } catch (Throwable ignored) {}
            }
        }, "gf-subtest-tick");
        ticker.setDaemon(true);
        ticker.start();
    }

    private void stopTicker() {
        tickOn = false;
        Thread t = ticker;
        if (t != null) { t.interrupt(); try { t.join(1500); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); } }
    }

    private void titleDone(long t0) { st.workMs += Math.max(0, env.now() - t0); st.workTitles++; }

    /** espera enquanto há motivo de pausa; false = foi cancelado */
    private boolean waitIfPaused() throws InterruptedException {
        String why = pauseReason();
        if (why == null) { if (!st.pausedReason.isEmpty()) { st.pausedReason = ""; publish(); } return !ctl.cancel; }
        long t0 = env.now();
        st.pauseCount++;
        while (why != null && !ctl.cancel) {
            st.pausedReason = why;
            publish();
            env.sleep(3000);
            why = pauseReason();
        }
        st.pausedMs += env.now() - t0;
        st.pausedReason = "";
        publish();
        return !ctl.cancel;
    }

    /** corre (ou retoma) até acabar, ao limite ou ao cancelamento; só no thread de trabalho */
    void run() {
        long t0 = env.now();
        runT0 = t0;
        ctl.gate = () -> {
            if (!waitIfPaused()) return false;
            syncBytes();
            if (overLimit()) { st.limitHit = true; return false; }
            return true;
        };
        startTicker();
        try {
            if (st.titles.isEmpty()) {
                if (!waitIfPaused()) { finish(t0); return; }
                ctl.title = ""; ctl.step = "a escolher títulos";
                st.phaseNote = "a escolher títulos";
                publish();
                if (SubTestRepeat.isRepeat(cfg)) st.titles.addAll(SubTestRepeat.copy(cfg.repeatList));   // repetição: a mesma lista, sem sortear nem gastar dados
                else {
                    st.titles.addAll(m.pick(cfg));
                    ctl.light.addAndGet(m.takePickBytes());
                }
                if (st.titles.size() > cfg.titles) { st.titles.subList(cfg.titles, st.titles.size()).clear(); }
            }
            boolean complete = cfg.mode == MODE_COMPLETE;
            if (st.phase == 1) {
                while (st.next < st.titles.size()) {
                    if (!step1(complete)) { finish(t0); return; }
                }
                if (complete) { st.phase = 3; }
                else {
                    st.phase = 2; st.next = 0; st.workMs = 0; st.workTitles = 0;
                    buildSample();
                }
            }
            if (st.phase == 2) {
                while (st.next < st.sample.size()) {
                    if (!step2()) { finish(t0); return; }
                }
                st.phase = 3;
            }
        } catch (InterruptedException ie) {
            st.cancelled = true;
        } catch (Throwable t) {
            st.phaseNote = "erro: " + SubTestReport.clean(String.valueOf(t));
        }
        finish(t0);
    }

    private void finish(long t0) {
        stopTicker();
        syncBytes();
        ctl.title = ""; ctl.step = "";
        st.curTitle = ""; st.curStep = "";
        st.activeMs += env.now() - t0;
        st.elapsedMs = st.activeMs; st.etaMs = -1;
        st.finished = true;
        st.finishedAt = System.currentTimeMillis();
        publish();
    }

    /** um título da fase 1; false = parar (limite ou cancelado) */
    private boolean step1(boolean complete) throws Exception {
        if (!waitIfPaused()) return false;
        if (overLimit()) { st.limitHit = true; return false; }
        Title t = st.titles.get(st.next);
        int idx = st.next;
        long tStart = env.now();
        ctl.title = SubTestReport.label(t.name, t.type, t.videoId.isEmpty() ? t.imdb : t.videoId); ctl.step = "a procurar fontes";
        Row r;
        try {
            r = m.light(t, idx, ctl);
        } catch (Exception e) {
            r = new Row(); r.idx = idx; r.imdb = t.imdb; r.name = t.name; r.type = t.type; r.catalog = t.catalog;
            r.light = "falha"; r.fail = SubTestReport.clean(e.getClass().getSimpleName() + " " + e.getMessage());
        }
        syncBytes();
        if (ctl.cancel) return false;
        r.idx = idx;
        st.rows.add(r);
        if (complete && "ok".equals(r.light)) {
            if (overLimit()) { st.limitHit = true; st.next = idx + 1; publish(); return false; }
            try {
                m.audio(r, t, true, cfg.compareOld, ctl);
            } catch (Exception e) {
                r.audio = "ERROR"; r.audioDone = true; r.note = SubTestReport.clean("audio: " + e.getClass().getSimpleName() + " " + e.getMessage());
            }
            syncBytes();
            if (cfg.truth && !ctl.cancel && !"sem_fonte".equals(r.audio)) {
                // modo verdade: muito mais áudio do que o produto lê, para saber se a legenda ficou certa; a pausa e o limite de dados valem também dentro do título
                try {
                    m.truth(r, t, ctl);
                } catch (Exception e) {
                    if (!(e instanceof InterruptedException)) r.truthNote = SubTestReport.clean("verdade: " + e.getClass().getSimpleName() + " " + e.getMessage());
                    else throw e;
                }
                syncBytes();
            }
            if (ctl.cancel) { st.next = idx; st.rows.remove(st.rows.size() - 1); return false; }   // título interrompido: volta a fazê-lo ao retomar
            st.bytesOld += r.oldBytes;
        }
        if (complete && cfg.fix && needsFix(r) && !ctl.cancel) {
            if (overLimit()) { st.limitHit = true; st.next = idx + 1; publish(); return false; }
            ctl.step = "a corrigir";
            try { m.fix(r, t, ctl); }
            catch (Exception e) {
                if (e instanceof InterruptedException) throw e;
                r.fix = "erro"; r.fixNote = SubTestReport.clean(e.getClass().getSimpleName() + " " + e.getMessage());
            }
            syncBytes();
            if (ctl.cancel) { st.next = idx; st.rows.remove(st.rows.size() - 1); return false; }
        }
        st.next = idx + 1;
        titleDone(tStart);
        publish();
        return true;
    }

    /** a corrigir: a PT que o áudio recusou, ou nenhuma PT (nem no addon nem embutida completa) */
    static boolean needsFix(Row r) {
        if ("ok".equals(r.light)) return "REFUSED".equals(r.audio);
        return "sem_legenda".equals(r.light) && r.embPt != 3;
    }

    private void buildSample() {
        ArrayList<Integer> ok = new ArrayList<>();
        for (Row r : st.rows) if ("ok".equals(r.light)) ok.add(r.idx);
        Collections.shuffle(ok, new Random(cfg.seed ^ 0x5EED));
        int n = Math.min(cfg.sampleN, ok.size());
        st.sample.clear();
        st.sample.addAll(ok.subList(0, n));
        Collections.sort(st.sample);
    }

    private boolean step2() throws Exception {
        if (!waitIfPaused()) return false;
        if (overLimit()) { st.limitHit = true; return false; }
        int idx = st.sample.get(st.next);
        Row r = null;
        for (Row x : st.rows) if (x.idx == idx) { r = x; break; }
        if (r == null) { st.next++; return true; }
        long tStart = env.now();
        ctl.title = SubTestReport.label(r.name, r.type, r.videoId.isEmpty() ? r.imdb : r.videoId); ctl.step = "a procurar fontes";
        try {
            m.audio(r, st.titles.get(idx), false, false, ctl);
        } catch (Exception e) {
            r.audio = "ERROR"; r.audioDone = true; r.note = SubTestReport.clean("audio: " + e.getClass().getSimpleName() + " " + e.getMessage());
        }
        syncBytes();
        if (ctl.cancel) return false;
        st.next++;
        titleDone(tStart);
        publish();
        return true;
    }
}
