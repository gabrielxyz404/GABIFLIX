package io.github.gabrielxyz404.gabiflix;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;

import io.github.gabrielxyz404.gabiflix.audiosync.AudioAligner;
import io.github.gabrielxyz404.gabiflix.audiosync.CandidateScan;
import io.github.gabrielxyz404.gabiflix.audiosync.Cue;
import io.github.gabrielxyz404.gabiflix.audiosync.PathPolicy;
import io.github.gabrielxyz404.gabiflix.audiosync.PtVariant;
import io.github.gabrielxyz404.gabiflix.audiosync.Segment;
import io.github.gabrielxyz404.gabiflix.audiosync.ManualDrift;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Sincronização da legenda pelo áudio, totalmente automática: quando o vídeo está tocando e há uma legenda baixada ativa, ouve o filme
 * (3 janelas de 90 s numa segunda instância do libVLC, thread de prioridade baixa) e, se o alinhador tem certeza, acerta o atraso da legenda.
 * O mesmo motor atende o botão "Sincronizar automaticamente" do painel de legendas ({@link #chain}).
 *
 * Quantas vezes se analisa (pedido do usuário: o motor verificava a legenda vezes demais):
 *  - depois de um resultado CONFIANTE (acertou ou "já estava certa") a legenda NÃO é analisada de novo nesta sessão, e o resultado fica guardado
 *    por filme+legenda durante 30 dias (reabrir o mesmo filme não analisa de novo). Só volta a analisar quando o usuário troca de faixa de legenda
 *    (outra legenda), quando há um salto de mais de 10 min na linha do tempo JUNTO com um ajuste manual do atraso, ou quando ele toca em
 *    "Sincronizar automaticamente";
 *  - depois de um resultado SEM CONFIANÇA (recusada, erro de captura, reprodução engasgando) tenta mais UMA vez, 20 min depois, e para;
 *  - as quedas do processo de captura (que a captura já recupera na hora, com outra configuração) contam como UMA tentativa só;
 *  - só aparece aviso na tela quando o atraso muda de verdade; confirmação silenciosa só na primeira conferência de um filme.
 * Toda decisão de iniciar (ou não) uma análise sai no registro, com o motivo: "AUDIOSYNC GATILHO motivo=… decisão=…".
 *
 * Deriva (legenda que se afasta aos poucos: escala de fps, 1,001 e afins): a análise usa janelas ESPALHADAS pelo filme e só aceita uma escala com prova
 * (ver AudioAligner.driftCheck). Com atraso manual já guardado, a análise ainda roda: o deslocamento manual vence, mas a ESCALA achada é aplicada em volta do
 * ponto de alinhamento do usuário (a legenda não "pula" no instante em que a escala entra). Dois ajustes manuais com mais de 10 min de diferença no filme
 * valem como dica de deriva (ManualDrift): a inclinação entre eles, se bate com uma razão de fps conhecida, vira escala (aviso na tela).
 * Cada análise manda um relatório anônimo ANALISE para o ntfy (sem título, endereço ou nome de arquivo).
 *
 * Regras: o atraso manual do usuário sempre vence (atraso guardado que não foi posto por aqui, ou mexido depois, nunca é alterado); na dúvida não
 * mexe; nada disto toca o player (só setSpuDelay pelo mesmo caminho do ajuste manual).
 */
final class AudioSyncAuto {
    static final boolean CONFIRM_FIRST = false;
    /** o que a tela do player empresta a este controlador (tudo chamado na thread da interface, salvo quando dito) */
    interface Host {
        /** tocando agora: não pausado e sem "carregando" */
        boolean playing();
        boolean buffering();
        /** o utilizador pausou (não é engasgo) */
        boolean paused();
        /** o motor ACABOU de mexer na legenda (atraso, escala, partes ou troca de legenda): a tela mostra a nota breve "Legendas acertadas" (~2,5 s) e esconde-a sozinha. Nunca há indicador durante a análise */
        void corrected();
        long timeMs();
        long durationMs();
        String url();
        /** a legenda baixada ativa (null se for embutida, desativada ou ainda desconhecida) */
        SubtitleSync.Cand activeCand();
        /** chave do atraso guardado dessa legenda (a mesma do ajuste manual) */
        String delayKey();
        int delayMs();
        int savedDelay(String key);
        /** muda o atraso (guardando por legenda se persist) pelo mesmo caminho do ajuste manual */
        void applyDelay(int ms, boolean persist);
        void notice(String s);
        /** as legendas PT baixadas e ligadas ao player, na ordem do menu (cópia: pode ser lida em qualquer thread) */
        java.util.List<SubtitleSync.Cand> candidates();
        /** chave do atraso guardado de uma legenda baixada (a mesma que delayKey() dá quando ela é a ativa) */
        String keyOfCand(SubtitleSync.Cand c);
        /** "Português (Portugal) 2": o nome dela no menu */
        String labelOf(SubtitleSync.Cand c);
        /** liga a faixa desta legenda (como se o usuário a escolhesse, sem marcar que foi ele) e carrega o atraso guardado dela; thread da interface */
        boolean switchTo(SubtitleSync.Cand c);
        /** reescreve os tempos da legenda por partes (cortes) e redesenha; thread da interface */
        void applyPieces(SubtitleSync.Cand c, Segment[] pieces);
        /** quadros de vídeo perdidos até agora (diagnóstico; -1 se não sabe) */
        long lostFrames();
        /** texto de diagnóstico (faixa ativa, faixas, legendas ligadas) */
        String debug();
        /** faixa de áudio que está tocando (-1 = não sabe): a segunda instância ouve a mesma */
        int audioTrackId();
        /** o estado da análise, em português simples, para a linha de estado do painel de legendas (null = nada a dizer); tom: 0 neutro, 1 bom, 2 aviso */
        void status(String text, int tone);
        /** v5: os textos das legendas de referência de outro idioma (no máximo 3; vazio se não há) */
        default java.util.List<String> refTexts() { return java.util.Collections.emptyList(); }
        /** nome do ficheiro de vídeo (só o nome, sem endereço): desempata a PT dentro do grupo pelos termos de release */
        default String videoName() { return ""; }
        /** de onde vem o texto da legenda analisada: "externa" (baixada) ou "embutida(...)" (lida do próprio arquivo); só para o relatório */
        String subSource();
    }

    static final int TONE_NEUTRAL = 0, TONE_GOOD = 1, TONE_WARN = 2;

    private static final String PREFS = "audio-sync-1";
    /** os trechos do ajuste por partes de cada legenda (as marcas de PREFS só têm 6 campos) */
    private static final String PREFS_PC = "audio-sync-pc-1";
    /** NEW = ainda não analisada; DONE = resultado confiante (não se analisa de novo); HOLD = DONE mas o usuário mexeu no atraso à mão; OFF = parou */
    private static final int NEW = 0, DONE = 2, OFF = 3, HOLD = 4;
    private static final long TICK_MS = 1000;
    /** com escala diferente de 1 o atraso acompanha o modelo a cada tanto (ms): com 15 s a legenda de 25 fps num filme de 23,976 fps errava até 0,6 s entre dois passos */
    private static final long FOLLOW_MS = 2_000;
    /** quanto vale um resultado confiante guardado (fix/ok) */
    private static final long CONFIDENT_TTL_MS = 30L * 86_400_000L;
    /** "sem confiança" guardado vale por 3 dias */
    private static final long NO_TTL_MS = 3L * 86_400_000L;

    private final Activity act;
    private final Host h;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final AudioSyncCore core;
    private final ExecutorService ex;
    private final AtomicInteger token = new AtomicInteger();
    private boolean started, stopped;

    // configuração (os extras só existem nos testes)
    private final boolean autoOn;
    private long startAfterMs = 0;   // v2: sem espera (a legenda é conferida logo que fica ativa)
    /** depois de um resultado sem confiança: uma segunda e última tentativa daqui a tanto (teste: gfAudioRetrySec encurta) */
    private long retryMs = 45_000L;   // v2: nova tentativa em ~45 s, depois 4x e 13x isto (nunca definitiva)
    /** salto na linha do tempo que conta como "salto grande" (teste: gfAudioFarSeekSec) */
    private long farSeekMs = 600_000L;
    /** o filme tem de estar tocando sem parar por este tempo antes de o automático abrir a captura (só nos testes, com gfAudioStartSec, vale 0) */
    private long needPlayMs = 2_500;   // v2: bastam 2,5 s de reprodução estável (o filme já arrancou); sem os 30 s
    private long playingSince;
    /** prazo total da análise e vigia duro (ms) */
    private static final long RUN_DEADLINE_MS = 240_000, WATCHDOG_MS = 300_000;
    /** memória baixa: espera no máximo isto; duração desconhecida: idem */
    private static final long MEM_WAIT_MS = 60_000, DUR_WAIT_MS = 60_000;
    private long memWaitSince, durWaitSince;
    // engasgo real: o tempo do vídeo pára com o filme a andar (saltos do utilizador e pausas não contam)
    private long lastAdvanceAt, lastTickT = -1, lastSeekAt, stallEps;
    private boolean gateState;
    // prioridade da análise: sobe enquanto o vídeo não perde quadros, desce se perder
    private long lostPrev = -1, calmSince;
    private boolean boosted;
    /** relógio (uptime) do primeiro quadro: o tempo das metas conta daqui (t_play_ms no registo e no relatório) */
    private long firstFrameAt;
    /** v5 ligado (só os testes o desligam, com gfV5=false) */
    private boolean v5On = true;

    /** estado de UMA legenda (por filme+fonte+legenda) nesta sessão do player; fica guardado se a faixa for religada ou trocada e voltar */
    private static final class Sub {
        int st = NEW;
        /** análises começadas para esta legenda nesta sessão (para o registro/provas) */
        int analyses;
        /** análises que terminaram sem confiança (recusada, erro, engasgo): no máximo 2 */
        int attempts;
        boolean retryPending, retryFromRefusal, interrupted;
        long retryAt, keySince;
        double mScale = 1.0, mOffset;
        int lastWritten;
        long nextFollowAt;
        /** gatilho "ajuste manual + salto grande": os dois têm de acontecer depois do resultado confiante */
        boolean manualEdited, farSeek;
        int stallAborts;
        /** a análise corrente começou com um atraso manual (só a escala pode mudar) */
        boolean manualRun;
        /** a confirmação com 1 janela (referência fiável) já foi tentada nesta sessão */
        boolean confirmTried;
        /** a janela curta da 1.ª fala (durante os logótipos) já foi lançada para esta legenda */
        boolean firstTried;
        /** verificação a meio (SubtitlePre.midDue): feita (uma vez por legenda e sessão), ou a legenda não a admite (por partes) */
        boolean midDone, pcs;
        /** a correção a meio: a partir deste instante do vídeo vale o deslocamento midOff (antes dele o antigo); midOn = ligada */
        boolean midOn;
        double midOff;
        long midFrom;
        /** ajustes manuais do atraso: {tempo do vídeo (ms), atraso (ms), relógio (ms)}; os últimos 4 ficam guardados por legenda */
        final ArrayList<long[]> pts = new ArrayList<>();
    }

    private final Map<String, Sub> subs = new HashMap<>();
    private Sub cur;
    private String key;
    private boolean running;
    /** token da análise automática em andamento (para o resultado atrasado de uma análise cancelada soltar o "running") */
    private int runTok = -1;
    /** o botão acabou de terminar e o ciclo vai ler a marca que ele guardou: não espera o tempo de início nem o "tocando há 30 s" (não há captura nenhuma) */
    private boolean adopting;
    private long runStartedAt;
    private volatile long rescanAt;
    private volatile String keyNow;
    private long lastPosMs = -1, lastPosWall;
    /** vigia dos ajustes manuais: o atraso que ESPERAMOS (o último que nós ou o player pusemos); qualquer outro valor é do usuário */
    private int expectDelay;
    private boolean expectInit;
    private long baseSince, editSeenAt;

    // saúde da reprodução (para medir que a análise não trava o filme)
    private long lastWall, lastT, hN, hStalls, hBuf, lostAtStart, lastStallAt;
    private double hMinRatio = 9;
    private boolean lastPl, lastBuf;

    AudioSyncAuto(Activity act, Host h) {
        this.act = act;
        this.h = h;
        this.core = new AudioSyncCore(act);
        this.ex = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(() -> { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND); r.run(); }, "gf-audiosync");
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });
        // só nos testes (am start --es gfAudio...): automático desligado, tempos mais curtos, VAD por DSP
        android.content.Intent in = act.getIntent();
        autoOn = !"false".equals(extra(in, "gfAudioAuto"));
        v5On = !"false".equals(extra(in, "gfV5"));
        String v = extra(in, "gfAudioStartSec");
        if (v != null) try { startAfterMs = Integer.parseInt(v) * 1000L; needPlayMs = 0; } catch (NumberFormatException ignored) {}
        v = extra(in, "gfAudioRetrySec");
        if (v != null) try { retryMs = Integer.parseInt(v) * 1000L; } catch (NumberFormatException ignored) {}
        v = extra(in, "gfAudioFarSeekSec");
        if (v != null) try { farSeekMs = Integer.parseInt(v) * 1000L; } catch (NumberFormatException ignored) {}
        if ("true".equals(extra(in, "gfAudioDsp"))) core.forceDsp = true;
        if ("true".equals(extra(in, "gfNoReport"))) CrashReporter.analiseOff = true;   // só nos testes: o relatório ANALISE vai só para o registro, não para o ntfy
        AudioCap.testHook = extra(in, "gfAudioCrash");   // só nos testes: vad | capture | capture-all (derruba o processo de captura de propósito)
        core.progress = s2 -> ui.post(() -> { if (!stopped) h.status(s2, TONE_NEUTRAL); });
    }

    private static String extra(android.content.Intent in, String k) {
        try {
            Object o = in == null || in.getExtras() == null ? null : in.getExtras().get(k);
            return o == null ? null : String.valueOf(o);
        } catch (Throwable t) { return null; }
    }

    private static void log(String s) { SubtitleSync.log("AUDIOSYNC " + s); }

    private static String shortKey(String k) { return k == null ? "-" : k.substring(Math.max(0, k.length() - 48)); }

    /** o registro de cada gatilho (iniciar ou não uma análise) e a razão: o log do CI conta as linhas "decisão=análise" */
    private void trigger(String why, String k, String decision) {
        Sub s = k == null ? null : subs.get(k);
        log("GATILHO motivo=" + why + " legenda=" + shortKey(k) + " decisão=" + decision + (s == null ? "" : " [análises=" + s.analyses + " sem_confiança=" + s.attempts + " estado=" + stName(s.st) + "]"));
    }

    private static String stName(int st) { return st == NEW ? "nova" : st == DONE ? "confiante" : st == HOLD ? "manual" : "parada"; }

    /** sem limite de dados: a sincronização automática roda sempre, qualquer que seja o tamanho do arquivo e o tipo de rede (decisão do usuário) */
    private long autoBudget() { return AudioSyncCore.NO_LIMIT; }

    private void status(String s, int tone) { h.status(s, tone); }

    void start() {
        if (started || stopped) return;
        started = true;
        firstFrameAt = SystemClock.uptimeMillis();
        log("T0 primeiro_quadro");
        purgeOldMarks();
        log("pronto (sem limite de dados; automático=" + autoOn + ", começa " + startAfterMs / 1000 + " s depois de a legenda ficar ativa; resultado confiante vale " + CONFIDENT_TTL_MS / 86_400_000L
                + " dias e não se reverifica; sem confiança: 1 nova tentativa em " + retryMs / 1000 + " s; salto grande = " + farSeekMs / 1000 + " s)");
        ui.postDelayed(tick, TICK_MS);
    }

    /** a tela vai fechar: cancela tudo e solta o libVLC de captura e o ONNX Runtime */
    void stop() {
        stopped = true;
        token.incrementAndGet();
        ui.removeCallbacksAndMessages(null);
        core.close();
        ex.shutdown();
    }

    /** o app foi para segundo plano: não deixa captura nem análise rodando */
    void onPause() {
        if (running) {
            log("pausa da tela: análise em andamento cancelada (não conta como tentativa; recomeça uma vez ao voltar)");
            if (cur != null) cur.interrupted = true;
        }
        token.incrementAndGet();
        core.cancel();
        running = false;
    }

    /** voltou ao app (onStart/onResume): só registra; nenhuma análise nasce daqui */
    void onReturn(String what) {
        Sub s = cur;
        trigger("voltou-ao-app(" + what + ")", key, s == null ? "ignorado: sem legenda ativa" : s.st == DONE || s.st == HOLD ? "ignorado: resultado confiante já guardado" : "ignorado: o ciclo decide sozinho (sem gatilho próprio)");
    }

    // ------------------------------------------------------------ botão (o painel de legendas)

    /** a chave (legenda) que o botão está analisando, posta pela tela na thread da interface; vale mais que a do ciclo (que pode ainda não ter visto a legenda recém-trocada) */
    private volatile String buttonKey;
    void setButtonKey(String k) { buttonKey = k; }

    /** o botão desistiu (tempo esgotado) ou a tela fechou: derruba a captura em andamento; o resultado atrasado é descartado por quem chamou */
    void cancelButton() {
        token.incrementAndGet();
        core.cancel();
    }

    /** andamento (janela atual, total) da análise do botão; chamado fora da thread principal */
    void setProgress(AudioSyncCore.WinProgress f) { core.winProgress = f; }

    /** o botão aplicou o atraso por conta própria: o vigia dos ajustes manuais não deve tomá-lo por um ajuste do usuário (chamar na thread da interface) */
    void noteExternalDelay() {
        expectDelay = h.delayMs();
        expectInit = true;
        editSeenAt = 0;
    }

    /**
     * Motor do botão: a referência/consenso de sempre primeiro; depois o áudio confere e, se tem certeza, corrige (ele manda no atraso).
     * Se o áudio recusa, vale o resultado de antes. Corre na thread própria do painel (fora da interface). Sempre analisa de novo: nunca usa a marca guardada.
     */
    AutoSync.Engine chain(final AutoSync.Engine ref) {
        return (active, videoTimeMs, currentDelayMs) -> {
            AutoSync.Result r1;
            try { r1 = ref.sync(active, videoTimeMs, currentDelayMs); }
            catch (Throwable t) { r1 = AutoSync.Result.failed("erro: " + t); }
            if (stopped) return r1;
            final int d1 = r1.status == AutoSync.FIXED ? r1.delayMs : currentDelayMs;
            token.incrementAndGet();   // a execução automática em andamento (se houver) é descartada
            core.cancel();
            final String k = buttonKey != null ? buttonKey : keyNow;
            ui.post(() -> { Sub s = k == null ? null : subs.get(k); if (s != null) s.analyses++; trigger("botão-sincronizar", k, "análise (o botão ignora o resultado guardado: sempre analisa de novo)"); });
            core.audioTrackId = h.audioTrackId();
            // v5 (F3): o botão usa o mesmo motor do automático (consenso entre as legendas + arbitragem pelo áudio, janelas curtas extra se faltar prova); sem o v5 (uma legenda só, ou
            // sem grupo) o caminho v4 de sempre. Nunca há duas análises ao mesmo tempo: a execução automática foi cancelada acima (token + core.cancel)
            ArrayList<AudioSyncCore.V5Sub> v5in = new ArrayList<>();
            int v5Act = buildV5(h.candidates(), active, h.refTexts(), h.videoName(), v5in);
            AudioSyncCore.Outcome o;
            if (v5On && v5Act >= 0 && v5in.size() >= 2) {
                ArrayList<CandidateScan.Cand> oth = new ArrayList<>();
                final int tokB = token.get();
                core.prepare(tokB);   // repõe as bandeiras de cancelamento (o cancel() de cima era para a execução automática) e fixa o token do botão
                o = core.runAuto(tokB, h.url(), v5in, v5Act, active.text, h.durationMs(), videoTimeMs, d1, 240_000, oth, null, false);
            } else o = core.run(h.url(), active.text, h.durationMs(), videoTimeMs, d1, AudioSyncCore.NO_LIMIT);
            // o botão só aplica um atraso/escala global: o ajuste por partes é do automático (que reescreve os tempos); aqui continua como antes: avisa e não mexe
            if (o.kind == AudioSyncCore.Outcome.FIX && o.pieces != null) { o.kind = AudioSyncCore.Outcome.REFUSED; o.pieces = null; o.msg = "A legenda parece ter cortes em relação ao filme: não mexi. Usa o ajuste manual."; }
            log("botão: " + o.note + " | " + o.st.summary());
            final String body = AudioSyncCore.reportBody(o, h.durationMs(), "origem=botao_sincronizar\natraso_ao_iniciar_ms=" + d1 + "\n");
            switch (o.kind) {
                case AudioSyncCore.Outcome.FIX: {
                    if (k != null) mark(k, "fix", o.scale, o.offsetMs, o.targetDelay); // o painel guarda este atraso como qualquer outro
                    rescanAt = SystemClock.uptimeMillis() + 1500;
                    AutoSync.Result r = AutoSync.Result.fixed(o.targetDelay, "áudio " + o.note);
                    r.scale = o.scale; r.offsetMs = o.offsetMs;
                    return tag(r, o, body);
                }
                case AudioSyncCore.Outcome.OK:
                    if (k != null) mark(k, "ok", 1.0, o.offsetMs, d1);
                    rescanAt = SystemClock.uptimeMillis() + 1500;
                    return tag(r1.status == AutoSync.FIXED ? r1 : AutoSync.Result.ok("já estava certa (o áudio confirma)"), o, body);
                case AudioSyncCore.Outcome.REFUSED:
                    if (k != null) mark(k, "no", 1.0, 0, 0);
                    rescanAt = SystemClock.uptimeMillis() + 1500;
                    // com o v5 quem decide é o árbitro: uma recusa dele não se desfaz com o resultado da referência (só texto)
                    return tag(r1.status == AutoSync.FAILED || (o.v5 != null && !o.v5Fallback) ? AutoSync.Result.failedMsg(r1.note + " | áudio: " + o.note, o.msg) : r1, o, body);
                case AudioSyncCore.Outcome.CANCELLED:
                    return r1;
                default: // erro de captura, pulado: diz o motivo em vez de um "não consegui" genérico (se a referência já acertou, vale a referência)
                    return tag(r1.status == AutoSync.FAILED ? AutoSync.Result.failedMsg(r1.note + " | áudio: " + o.note, o.msg.isEmpty() ? "Não consegui ouvir o áudio do filme." : o.msg) : r1, o, body);
            }
        };
    }

    /** monta a lista do v5 (a ativa, as outras PT e as referências) e devolve a posição da ativa (-1 = não está na lista) */
    private static int buildV5(java.util.List<SubtitleSync.Cand> pool, SubtitleSync.Cand cand, java.util.List<String> refs, String video, ArrayList<AudioSyncCore.V5Sub> in) {
        int act = -1;
        for (int i = 0; i < pool.size(); i++) {
            SubtitleSync.Cand c = pool.get(i);
            if (c == null || c.text == null) continue;
            if (c == cand) act = in.size();
            int var = c.ptVariant >= 0 ? c.ptVariant : PtVariant.detect(c.lang, c.text);
            AudioSyncCore.V5Sub sb = new AudioSyncCore.V5Sub(i, "p" + i, c.text, true, var);
            sb.rel = io.github.gabrielxyz404.gabiflix.audiosync.V5Flow.relScore(video, c.rel);
            in.add(sb);
        }
        int nr = 0;
        for (String rt : refs) if (rt != null) in.add(new AudioSyncCore.V5Sub(-1, "r" + nr++, rt, false, 0));
        return act;
    }

    private static AutoSync.Result tag(AutoSync.Result r, AudioSyncCore.Outcome o, String body) {
        r.z = o.result == null ? 0 : o.result.z;
        r.report = body;
        r.fromAudio = true;
        return r;
    }

    // ------------------------------------------------------------ marcas guardadas (cache por filme+legenda)

    private void mark(String k, String kind, double scale, double off, int delay) {
        try {
            SharedPreferences p = act.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
            p.edit().putString(k, AudioSyncCore.VERSION + "|" + kind + "|" + scale + "|" + off + "|" + delay + "|" + System.currentTimeMillis()).apply();
        } catch (Throwable ignored) {}
    }

    private void unmark(String k) {
        try { act.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).edit().remove(k).apply(); } catch (Throwable ignored) {}
    }

    private static boolean expired(String[] a) {
        long age = System.currentTimeMillis() - Long.parseLong(a[5]);
        // "sem confiança" vale por 3 dias (a causa pode ter sido passageira: rede, faixa errada, versão do app); o confiante por 30 dias
        return age > (a[1].equals("no") ? NO_TTL_MS : CONFIDENT_TTL_MS);
    }

    private String[] readMark(String k) {
        try {
            String v = act.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).getString(k, null);
            if (v == null) return null;
            String[] a = v.split("\\|");
            if (a.length != 6 || !a[0].equals(AudioSyncCore.VERSION)) return null;
            if (expired(a)) return null;
            return a;
        } catch (Throwable t) { return null; }
    }

    /** apaga as marcas vencidas (30 dias; "sem confiança" 3 dias) e as de versões antigas do motor */
    private void purgeOldMarks() {
        try {
            SharedPreferences p = act.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
            SharedPreferences.Editor e = p.edit();
            int n = 0;
            for (Map.Entry<String, ?> en : p.getAll().entrySet()) {
                if (!(en.getValue() instanceof String)) continue;
                String[] a = ((String) en.getValue()).split("\\|");
                boolean drop;
                try { drop = a.length != 6 || !a[0].equals(AudioSyncCore.VERSION) || expired(a); } catch (Throwable t) { drop = true; }
                if (drop) { e.remove(en.getKey()); n++; }
            }
            if (n > 0) { e.apply(); log("marcas vencidas apagadas: " + n); }
        } catch (Throwable ignored) {}
    }

    /** a primeira conferência deste filme (nenhuma outra marca dele guardada antes): só nela a confirmação silenciosa mostra um aviso */
    private boolean firstCheckOfFilm(String k) {
        try {
            int cut = k.indexOf('|');
            String film = "filme:" + (cut > 0 ? k.substring(0, cut) : k);
            SharedPreferences p = act.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
            String v = p.getString(film, null);
            if (v != null && System.currentTimeMillis() - Long.parseLong(v) < CONFIDENT_TTL_MS) return false;
            p.edit().putString(film, String.valueOf(System.currentTimeMillis())).apply();
            return true;
        } catch (Throwable t) { return false; }
    }

    // ------------------------------------------------------------ o ciclo (1 vez por segundo, na thread da interface)

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (stopped) return;
            try { onTick(); } catch (Throwable t) { log("erro no ciclo: " + t); }
            if (!stopped) ui.postDelayed(this, TICK_MS);
        }
    };

    private void resetHealth() {
        hN = hStalls = hBuf = 0;
        hMinRatio = 9;
        lostAtStart = h.lostFrames();
    }

    private String healthLine() {
        long lost = h.lostFrames();
        return String.format(Locale.ROOT, "saúde da reprodução: amostras=%d paradas=%d razão_mínima=%.2f carregando=%d quadros_perdidos=%s",
                hN, hStalls, hN == 0 ? 0.0 : hMinRatio, hBuf, lost < 0 || lostAtStart < 0 ? "?" : String.valueOf(lost - lostAtStart));
    }

    private void sampleHealth(long now, boolean pl) {
        long t = h.timeMs();
        boolean buf = h.buffering();
        if (buf && !lastBuf) hBuf++;
        if (lastWall > 0 && pl && lastPl && now - lastWall >= 700) {
            double ratio = (t - lastT) / (double) (now - lastWall);
            if (ratio >= 0 && ratio < 3) {
                hN++;
                if (ratio < hMinRatio) hMinRatio = ratio;
                if (ratio < 0.5) { hStalls++; lastStallAt = now; }
            }
        }
        lastWall = now; lastT = t; lastPl = pl; lastBuf = buf;
    }

    /** salto na linha do tempo (para frente ou para trás) maior que o limite: guarda para o gatilho "ajuste manual + salto grande" */
    private void watchSeek(long now, boolean pl) {
        long t = h.timeMs();
        if (lastPosMs >= 0 && t > 0) {
            long expected = lastPosMs + (pl ? now - lastPosWall : 0);
            long jump = Math.abs(t - expected);
            // escala diferente de 1: depois de qualquer salto o atraso certo é outro (a deriva muda com a posição): acompanha o modelo já, sem esperar o próximo passo
            if (jump > 2500) lastSeekAt = now;
            if (jump > 2500 && cur != null && cur.st == DONE && Math.abs(cur.mScale - 1.0) > 1e-9) cur.nextFollowAt = 0;
            if (jump > farSeekMs && cur != null) {
                log("salto na linha do tempo de " + jump / 1000 + " s (de " + lastPosMs / 1000 + " s para " + t / 1000 + " s): só conta se o usuário também mexer no atraso à mão; sozinho não dispara análise");
                cur.farSeek = true;
            }
        }
        if (t > 0) { lastPosMs = t; lastPosWall = now; }
    }

    /** a legenda ativa mudou: o estado de cada legenda fica guardado (religar a faixa ou voltar a ela não recomeça do zero) */
    private void switchSub(String k, long now) {
        adopting = false;
        if (running && k != null && key != null && !k.equals(key)) {
            token.incrementAndGet();
            core.cancel();
            running = false;
            log("legenda trocada: análise em andamento cancelada");
        }
        key = k;
        keyNow = k;
        if (k == null) { cur = null; return; }
        Sub s = subs.get(k);
        boolean fresh = s == null;
        if (fresh) {
            s = new Sub();
            s.keySince = now;
            subs.put(k, s);
        }
        cur = s;
        expectInit = false;
        editSeenAt = 0;
        baseSince = now;
        if (fresh) loadPts(s, k);
        status(null, TONE_NEUTRAL);
        log("legenda ativa: " + shortKey(k) + (fresh ? " (nova nesta sessão)" : " (já vista nesta sessão: " + stName(s.st) + ", análises=" + s.analyses + ")"));
        if (fresh) trigger("troca-de-legenda", k, "avaliar (espera " + startAfterMs / 1000 + " s tocando; se há resultado guardado, não analisa)");
    }

    private long lastDiag;

    /** a janela curta da 1.ª fala só vale nos primeiros 90 s do filme (logótipos) e com o motor livre */
    private static final long FIRST_MAX_POS_MS = 90_000;
    private static final double FIRST_APPLY_Z = 12.0;

    /** v5 "1.ª fala certa": 1 janela de 18 s em 01:00-04:00 numa thread de fundo; nunca bloqueia o player nem a análise normal (se o motor está ocupado, desiste) */
    private void maybeFirstWindow(final Sub s, SubtitleSync.Cand cand, final String k, long now, boolean pl) {
        if (!v5On || cand == null || cand.text == null || running || core.busy() || !pl) return;
        long dur = h.durationMs(), pos = h.timeMs();
        if (dur <= 0 || playingSince == 0 || now - playingSince < 1_000 || pos > FIRST_MAX_POS_MS || !memOk()) return;
        s.firstTried = true;
        final io.github.gabrielxyz404.gabiflix.audiosync.Cue[] mask;
        try {
            io.github.gabrielxyz404.gabiflix.audiosync.Cue[] c0 = io.github.gabrielxyz404.gabiflix.audiosync.Cue.parseSrt(cand.text);
            long dly = h.delayMs();
            mask = new io.github.gabrielxyz404.gabiflix.audiosync.Cue[c0.length];
            for (int i = 0; i < c0.length; i++) mask[i] = new io.github.gabrielxyz404.gabiflix.audiosync.Cue(c0[i].startMs + dly, c0[i].endMs + dly, c0[i].chars, c0[i].speech);
        } catch (Throwable t) { return; }
        final int tok = token.get();
        final String url = h.url();
        final int audioTrack = h.audioTrackId();
        final int dly0 = h.delayMs();
        Thread t = new Thread(() -> {
            long t0 = SystemClock.uptimeMillis();
            io.github.gabrielxyz404.gabiflix.audiosync.FirstWindow.Out o = null;
            try { core.audioTrackId = audioTrack; core.prepare(tok); o = core.runFirst(tok, url, mask, dur, 25_000); } catch (Throwable e) { log("1.ª fala: erro " + e); }
            final io.github.gabrielxyz404.gabiflix.audiosync.FirstWindow.Out r = o;
            final long ms = SystemClock.uptimeMillis() - t0;
            ui.post(() -> {
                if (stopped || r == null) { log("1.ª fala: sem resultado (" + ms + " ms)"); return; }
                log("1.ª fala: estado=" + r.state + " delta=" + (int) r.deltaMs + " z=" + (int) r.z + " cpu=" + r.cpuNs / 1_000_000 + " ms total=" + ms + " ms | " + r.note);
                // só corrige com prova forte, se nada mudou entretanto (a mesma legenda, o mesmo atraso, nada a correr) e dentro de +-45 s
                if (r.state == 2 && r.z >= FIRST_APPLY_Z && Math.abs(r.deltaMs) <= io.github.gabrielxyz404.gabiflix.audiosync.FirstWindow.LAG_MS
                        && k.equals(key) && h.delayMs() == dly0 && !running && s.st == NEW && !s.manualEdited) {
                    writeDelay(dly0 + (int) Math.round(r.deltaMs), false);
                    log("1.ª fala: atraso corrigido em " + (int) r.deltaMs + " ms (a análise completa confirma depois)");
                }
            });
        }, "primeira-fala");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private void onTick() {
        long now = SystemClock.uptimeMillis();
        if (now - lastDiag >= 20_000) { lastDiag = now; log("estado: st=" + (cur == null ? "-" : stName(cur.st)) + " executando=" + running + " " + h.debug() + " | " + CrashReporter.memLine()); }
        boolean pl = h.playing();
        if (!pl) playingSince = 0; else if (playingSince == 0) playingSince = now;
        sampleHealth(now, pl);
        watchSeek(now, pl);
        { long tt = h.timeMs(); if (tt != lastTickT || lastAdvanceAt == 0 || h.paused()) { lastAdvanceAt = now; lastTickT = tt; } }   // em pausa do utilizador o relógio "anda": retomar nunca conta como engasgo
        SubtitleSync.Cand cand = h.activeCand();
        String k = cand == null || cand.text == null ? null : h.delayKey();
        if ((k == null ? key != null : !k.equals(key))) switchSub(k, now);
        if (k != null && cur != null) { try { watchManual(cur, k, now); } catch (Throwable t) { log("erro no vigia do ajuste manual: " + t); } }
        // com o automático desligado o modelo com escala (achado pelos ajustes manuais) continua valendo: o atraso acompanha o filme
        if (k != null && cur != null && !autoOn && cur.st == DONE && Math.abs(cur.mScale - 1.0) > 1e-9 && now >= cur.nextFollowAt && pl && h.delayMs() == cur.lastWritten) follow(cur, now);
        if (k == null || !autoOn || cur == null) return;
        Sub s = cur;
        stallWatch(s, k, now);
        if (rescanAt > 0 && now >= rescanAt && !running) {
            // o botão acabou de terminar: adota o resultado que ele guardou (sem nova captura)
            // (keySince muito antigo, não 0: "agora - 0" é o tempo desde o boot do aparelho e bloqueava a adoção nos primeiros 25 s, ou por horas com gfAudioStartSec grande)
            rescanAt = 0;
            if (readMark(k) != null) {
                s.st = NEW; s.keySince = Long.MIN_VALUE / 4; s.attempts = 0; s.retryPending = false; s.retryFromRefusal = false; adopting = true;
                trigger("botão-adotar-resultado", k, "sem análise (só lê a marca que o botão guardou)");
            }
        }
        if (s.st == NEW && !s.firstTried) { try { maybeFirstWindow(s, cand, k, now, pl); } catch (Throwable t) { s.firstTried = true; log("1.ª fala: erro " + t); } }
        switch (s.st) {
            case NEW:
                if (running || !pl || (s.retryPending && now < s.retryAt)) return;
                if (!adopting && (now - s.keySince < startAfterMs || now - playingSince < needPlayMs)) return;
                if (!adopting && now - lastStallAt < 8_000 && lastStallAt > 0) return;
                if (!adopting && !memOk()) {
                    if (memWaitSince == 0) memWaitSince = now;
                    if (now - memWaitSince < MEM_WAIT_MS) { if (now - lastDiag < 1500) log("memória baixa: espero para conferir a legenda"); return; }
                    log("memória baixa há " + MEM_WAIT_MS / 1000 + " s (" + CrashReporter.memLine() + "): corro mesmo assim, em prioridade de fundo, em vez de esperar para sempre");
                }
                memWaitSince = 0;
                // duração ainda desconhecida (TS/HLS, alguns MP4): espera no ciclo, nunca desliga o motor para este filme
                if (!adopting && h.durationMs() <= 0) {
                    if (durWaitSince == 0) { durWaitSince = now; log("a duração do filme ainda é desconhecida: espero até " + DUR_WAIT_MS / 1000 + " s"); }
                    if (now - durWaitSince < DUR_WAIT_MS) return;
                    durWaitSince = 0;
                    s.retryPending = true; s.retryAt = now + 60_000;
                    log("duração desconhecida há " + DUR_WAIT_MS / 1000 + " s: adio 60 s (nunca desligo o motor por isto)");
                    return;
                }
                durWaitSince = 0;
                adopting = false;
                decideStart(s, cand, k, now);
                break;
            case DONE:
                if (h.delayMs() != s.lastWritten && Math.abs(s.mScale - 1.0) > 1e-9) return;   // modelo com escala: o ajuste manual em andamento é tratado em watchManual (reancora o modelo no ponto)
                if (h.delayMs() != s.lastWritten) {
                    s.st = HOLD;
                    s.manualEdited = true;
                    s.midOn = false;
                    log("atraso mexido à mão: não mexo no atraso; só uma nova análise se também houver um salto de mais de " + farSeekMs / 1000 + " s na linha do tempo");
                    return;
                }
                if (running || core.busy()) return;
                if (s.midOn && now >= s.nextFollowAt && pl) midFollow(s, now);
                else if (Math.abs(s.mScale - 1.0) > 1e-9 && now >= s.nextFollowAt && pl) follow(s, now);
                if (pl && !s.midDone && midReady(s, k, now)) startMid(s, cand, k, now);
                break;
            case HOLD:
                if (running || core.busy() || !pl) return;
                if (s.manualEdited && s.farSeek && h.durationMs() > 0) {
                    s.manualEdited = false;
                    s.farSeek = false;
                    startRun(s, cand, k, "ajuste-manual+salto-grande", now);
                }
                break;
            default:
                break;
        }
    }

    /** a legenda tem de ser uma que o motor ainda não viu; atraso manual guardado vence */
    private void decideStart(Sub s, SubtitleSync.Cand cand, String k, long now) {
        int saved = h.savedDelay(k);
        String[] m = readMark(k);
        if (m != null && m[1].equals("no")) { log("marca antiga de recusa ignorada: a recusa já não bloqueia a legenda (v2)"); m = null; }
        boolean second = s.retryFromRefusal;
        if (m != null && !second) {
            if (m[1].equals("no")) {
                s.st = OFF;
                trigger("início", k, "ignorado: já vista pelo áudio e recusada (vale 3 dias)");
                log("esta legenda já foi vista pelo áudio e recusada: não tento de novo (por 3 dias)");
                status("Já conferida pelo áudio: sem confiança nesta legenda (pode ser de outra versão do filme). Se estiver fora, usa os botões.", TONE_WARN);
                return;
            }
            if (m[1].equals("pc")) {
                try {
                    String sg = act.getSharedPreferences(PREFS_PC, Activity.MODE_PRIVATE).getString(k, null);
                    if (sg != null && saved == 0 && h.delayMs() == 0) {
                        h.applyPieces(cand, segsFromString(sg));
                        s.pcs = true;
                        s.mScale = 1.0; s.mOffset = 0; s.lastWritten = 0; s.st = DONE; s.nextFollowAt = 0;
                        trigger("início", k, "ignorado: ajuste por partes confiante guardado: reaplicado sem captura");
                        status("Legenda acertada pelo áudio antes (por partes).", TONE_GOOD);
                        return;
                    }
                } catch (Throwable t) { log("por partes guardado inválido: " + t); }
                s.st = OFF;
                trigger("início", k, "ignorado: ajuste por partes guardado, mas há atraso manual ou ele se perdeu");
                return;
            }
            int markDelay = Integer.parseInt(m[4]);
            if (saved != markDelay) {
                s.st = OFF;
                trigger("início", k, "ignorado: atraso guardado (" + saved + " ms) não é o do áudio (" + markDelay + " ms): é manual");
                status("Há um ajuste manual guardado para esta legenda: não mexi.", TONE_NEUTRAL);
                return;
            }
            s.mScale = Double.parseDouble(m[2]);
            s.mOffset = Double.parseDouble(m[3]);
            if (m[1].equals("ok")) s.mOffset = h.delayMs();
            s.lastWritten = h.delayMs();
            s.st = DONE;
            s.nextFollowAt = 0;
            trigger("início", k, "ignorado: resultado confiante guardado (" + m[1] + ", há " + (System.currentTimeMillis() - Long.parseLong(m[5])) / 86_400_000L + " dias): sem captura e sem reverificação");
            status(m[1].equals("ok") ? "Legenda conferida pelo áudio: já estava certa." : "Legenda acertada pelo áudio antes (" + secs(markDelay) + ").", TONE_GOOD);
            return;
        }
        if (saved != 0 || h.delayMs() != 0) {
            // atraso manual guardado: o deslocamento dele vence sempre, mas a legenda pode estar DESVIANDO (escala): a análise roda assim mesmo, com janelas espalhadas,
            // e só a escala pode entrar (ancorada no ponto de alinhamento do usuário)
            status("A conferir a legenda pelo áudio (o seu ajuste manual de " + secs(saved != 0 ? saved : h.delayMs()) + " fica)…", TONE_NEUTRAL);
            startRun(s, cand, k, (second ? "segunda-tentativa" : "início") + "-com-atraso-manual(" + (saved != 0 ? saved : h.delayMs()) + " ms)", now);
            return;
        }
        startRun(s, cand, k, second ? "segunda-tentativa-após-" + (s.attempts > 0 ? "sem-confiança" : "erro") : s.interrupted ? "retomada-após-sair-do-app" : "início", now);
    }

    private void startRun(Sub s, SubtitleSync.Cand cand, String k, String why, long now) {
        if (running || core.busy()) { trigger(why, k, "ignorado: já há uma análise em andamento (nunca duas ao mesmo tempo)"); return; }
        final int tok = token.incrementAndGet();
        running = true;
        runTok = tok;
        s.analyses++;
        s.retryPending = false;
        s.retryFromRefusal = false;
        s.interrupted = false;
        trigger(why, k, "análise");
        final int d0 = h.delayMs();
        s.manualRun = d0 != 0 || h.savedDelay(k) != 0;
        final long pos = h.timeMs(), dur = h.durationMs();
        final String url = h.url(), text = cand.text;
        log("antes da análise: " + healthLine());
        resetHealth();
        runStartedAt = SystemClock.uptimeMillis();
        final long budget = autoBudget();
        final int trackId = h.audioTrackId();
        log("começando: posição " + pos / 1000 + " s, duração " + dur / 1000 + " s, atraso atual " + d0 + " ms, faixa de áudio " + trackId + "");
        status("A verificar a legenda pelo áudio…", TONE_NEUTRAL);
        // ouvir uma vez, testar todas: as outras legendas PT (cópia tirada aqui; lidas e testadas na thread de trabalho, sem tocar a da tela)
        final java.util.List<SubtitleSync.Cand> pool = h.candidates();
        final java.util.List<String> refsNow = new ArrayList<>(h.refTexts());
        final String videoNameNow = h.videoName();
        final boolean more = s.attempts > 0 && !s.manualRun;
        /** a confirmação por 1 janela quase nunca confirma (ncc >= 0,40 em 1/18 certas): desligada; a legenda do hash entra direto na análise "near" (decisão do coordenador) */
        // v4 passo 3 / X1: legenda validada por texto contra a embutida do ficheiro (ou, havendo embutida, nenhuma PT validada): só a etapa 1 e a janela tardia
        boolean anyRefEmb = false;
        int nAlignedPool = 0;
        for (SubtitleSync.Cand c : pool) if (c != null) { if (c.refEmb) anyRefEmb = true; if (c.aligned) nAlignedPool++; }
        final boolean skipFar = !s.manualRun && PathPolicy.skipFarWindows(anyRefEmb, cand.refEmb && cand.aligned, nAlignedPool);
        final boolean confirmFirst = CONFIRM_FIRST && (cand.hashMatch || cand.refSelf) && !s.manualRun && s.attempts == 0 && !s.confirmTried;
        s.confirmTried = true;
        stallEps = 0; gateState = false; lostPrev = -1; calmSince = 0; boosted = false;
        core.prepare(tok);   // na thread da interface, ANTES de entregar à thread de trabalho: repõe as bandeiras de cancelamento e fixa o token (um cancelamento no prelúdio não se perde)
        exec(() -> {
            core.audioTrackId = trackId;
            ArrayList<CandidateScan.Cand> others = new ArrayList<>(), all = new ArrayList<>();
            int activeId = -1;
            for (int i = 0; i < pool.size(); i++) {
                SubtitleSync.Cand c = pool.get(i);
                if (c == null || c.text == null) continue;
                boolean isActive = c == cand;
                if (isActive) activeId = i;
                if (isActive && !more) continue;
                if (s.manualRun) continue;   // com atraso manual só a escala pode entrar na ativa: não se troca de legenda
                Cue[] cues;
                try { cues = Cue.parseSrt(c.text); } catch (Throwable t) { continue; }
                int var = c.ptVariant >= 0 ? c.ptVariant : PtVariant.detect(c.lang, c.text);
                CandidateScan.Cand cc = new CandidateScan.Cand(i, cues, var, i);
                all.add(cc);
                if (!isActive) others.add(cc);
            }
            // v5 (F3): o conjunto para o consenso: a ativa e as outras PT (as cópias já tiradas) e os textos das referências de outro idioma
            final String vname = videoNameNow;
            ArrayList<AudioSyncCore.V5Sub> v5in = new ArrayList<>();
            int v5Act = -1;
            for (int i = 0; i < pool.size(); i++) {
                SubtitleSync.Cand c = pool.get(i);
                if (c == null || c.text == null) continue;
                if (c == cand) v5Act = v5in.size();
                int var = c.ptVariant >= 0 ? c.ptVariant : PtVariant.detect(c.lang, c.text);
                AudioSyncCore.V5Sub sb = new AudioSyncCore.V5Sub(i, "p" + i, c.text, true, var);
                sb.rel = io.github.gabrielxyz404.gabiflix.audiosync.V5Flow.relScore(vname, c.rel);
                v5in.add(sb);
            }
            int nr = 0;
            for (String rt : refsNow) if (rt != null) v5in.add(new AudioSyncCore.V5Sub(-1, "r" + nr++, rt, false, 0));
            AudioSyncCore.Outcome o;
            if (confirmFirst) {
                AudioSyncCore.Outcome oc = core.runConfirm(tok, url, text, dur, pos, d0, 90_000);
                log("referência fiável (hash): " + oc.note);
                if (oc.kind == AudioSyncCore.Outcome.OK) { final AudioSyncCore.Outcome ocf = oc; ui.post(() -> finishRun(tok, k, d0, ocf, pool)); return; }
            }
            if (more && activeId >= 0) o = core.runMore(tok, url, dur, pos, d0, all, activeId, RUN_DEADLINE_MS);
            else if (useV5(s, v5in, v5Act)) o = core.runAuto(tok, url, v5in, v5Act, text, dur, pos, d0, RUN_DEADLINE_MS, others, eo -> ui.post(() -> finishEarly(tok, k, d0, eo)), skipFar);
            else o = core.runNear(tok, url, text, dur, pos, d0, RUN_DEADLINE_MS, others, eo -> ui.post(() -> finishEarly(tok, k, d0, eo)), skipFar);
            final java.util.List<SubtitleSync.Cand> poolF = pool;
            ui.post(() -> finishRun(tok, k, d0, o, poolF));
        });
    }

    /** v5 (F3): consenso + arbitragem em vez do v4 quando há a ativa e pelo menos mais uma legenda (outra PT ou uma referência) e nenhum atraso manual; gfV5=false (só nos testes) desliga */
    private boolean useV5(Sub s, java.util.List<AudioSyncCore.V5Sub> in, int act) {
        return v5On && !s.manualRun && act >= 0 && in.size() >= 2;
    }

    /** nada do que roda aqui pode derrubar o app: uma exceção vira registro + relatório, e a análise desta legenda para */
    private void fail(String what, Throwable t) {
        log("ERRO em " + what + ": " + t);
        try {
            java.io.StringWriter sw = new java.io.StringWriter();
            t.printStackTrace(new java.io.PrintWriter(sw));
            String trace = sw.toString();
            CrashReporter.event("ERRO_ANALISE", what + ": " + (trace.length() > 3000 ? trace.substring(0, 3000) : trace));
        } catch (Throwable ignored) {}
        running = false;
        if (cur != null) cur.st = OFF;
    }

    private void exec(Runnable r) {
        ex.execute(() -> { try { r.run(); } catch (Throwable t) { final Throwable e = t; ui.post(() -> fail("thread de análise", e)); } });
    }

    private boolean memOk() {
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) act.getSystemService(android.content.Context.ACTIVITY_SERVICE);
            android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            return !mi.lowMemory && mi.availMem > 250L * 1024 * 1024;
        } catch (Throwable t) { return true; }
    }

    /**
     * Vigia da análise (a cada segundo, thread da interface): engasgo REAL = o tempo do vídeo pára com o filme a tocar (pausa do utilizador, saltos e "a carregar" depois de um salto
     * não contam). Num engasgo a captura faz pausa e retoma sozinha quando o filme anda de novo; só 4 engasgos seguidos adiam a análise (nunca a cancelam de vez).
     * Também sobe a prioridade da análise enquanto o vídeo não perde quadros (desce se perder) e tem o vigia duro de tempo.
     */
    private void stallWatch(Sub s, String k, long now) {
        if (!running) { gateState = false; return; }
        boolean stalledNow = !h.paused() && now - lastAdvanceAt > 1500 && now - lastSeekAt > 6000 && now - runStartedAt > 1500;
        if (stalledNow != gateState) {
            gateState = stalledNow;
            core.stall(stalledNow);
            if (stalledNow) { stallEps++; hStalls++; lastStallAt = now; log("engasgo real do filme (o tempo parou): pausa da captura, retoma quando andar (episódio " + stallEps + " nesta análise)"); }
            else log("o filme voltou a andar: a captura retoma");
            if (stalledNow) { core.setPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); boosted = false; calmSince = now + 20_000; }
        }
        long lost = h.lostFrames();
        if (lost >= 0) {
            if (lostPrev >= 0 && lost > lostPrev) { if (boosted) log("o vídeo perdeu quadros: a análise volta à prioridade de fundo"); core.setPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); boosted = false; calmSince = now + 20_000; }
            lostPrev = lost;
            if (!boosted && !gateState && calmSince > 0 && now >= calmSince + 5_000) { boosted = true; core.setPriority(BOOST_PRIO); log("sem quadros perdidos há 5 s: a análise sobe para a prioridade abaixo do normal"); }
            if (calmSince == 0) calmSince = now;
        }
        if (stallEps >= 4 && stalledNow) { abortForStall(s, k, now); return; }
        if (now - runStartedAt > WATCHDOG_MS) { log("vigia duro: a análise passou de " + WATCHDOG_MS / 1000 + " s"); abortForStall(s, k, now); }
    }

    /** prioridade "abaixo do normal" (fora do cgroup de fundo, abaixo da interface e do vídeo) */
    private static final int BOOST_PRIO = 5;

    /** adia a análise: tenta de novo mais tarde, sem contar como tentativa sem confiança */
    private void abortForStall(Sub s, String k, long now) {
        log("análise adiada: " + stallEps + " engasgos ou tempo esgotado; tento de novo mais tarde");
        token.incrementAndGet();
        core.cancel();
        running = false;
        gateState = false;
        boolean duringCapture = stallEps > 0;
        stallEps = 0;
        postpone(s, k, duringCapture);
    }

    /**
     * Adiamento com teto: 3 adiamentos com recuo crescente (2, 3, 4 min; o dobro se o engasgo foi durante a captura), depois UMA tentativa tardia (25 min) e para
     * (o botão Sincronizar automaticamente continua disponível). Evita repetir uma análise de 5 min o filme inteiro numa rede fraca.
     */
    private void postpone(Sub s, String k, boolean doubled) {
        s.stallAborts++;
        long wait;
        if (s.stallAborts <= 3) wait = 60_000L * (1 + s.stallAborts) * (doubled ? 2 : 1);
        else if (s.stallAborts == 4) wait = 25L * 60_000L;
        else {
            s.st = OFF; s.retryPending = false;
            trigger("adiado-demais", k, "parar: " + s.stallAborts + " adiamentos por rede lenta/engasgos (incluindo a tentativa tardia)");
            status("A rede não deu folga para conferir a legenda. Parei de tentar sozinho: usa Sincronizar automaticamente no painel.", TONE_WARN);
            return;
        }
        s.st = NEW;
        s.retryPending = true;
        s.retryAt = SystemClock.uptimeMillis() + wait;
        log("adiamento " + s.stallAborts + ": nova tentativa em " + wait / 1000 + " s");
        status("A rede não deu folga para conferir a legenda. Tento de novo daqui a pouco.", TONE_WARN);
    }

    /** resultado sem confiança (recusada, erro de captura, engasgo): uma segunda tentativa, 20 min depois, e para */
    private void inconclusive(Sub s, String k, String why, String userMsg) {
        s.attempts++;
        if (s.attempts >= 4) {
            s.st = OFF;
            s.retryPending = false;
            trigger("sem-confiança", k, "parar: " + why + " (4 tentativas feitas)");
            status(userMsg + " Parei de tentar sozinho: usa Sincronizar automaticamente no painel.", TONE_WARN);
        } else {
            s.st = NEW;
            s.retryPending = true;
            s.retryFromRefusal = true;
            s.retryAt = SystemClock.uptimeMillis() + (s.attempts <= 1 ? retryMs : s.attempts == 2 ? retryMs * 4 : retryMs * 13);
            trigger("sem-confiança", k, "agendar UMA segunda tentativa em " + retryMs / 1000 + " s: " + why);
            status(userMsg + " Tento de novo daqui a " + (s.retryAt - SystemClock.uptimeMillis() + 500) / 1000 + " s.", TONE_WARN);
        }
    }

    private java.util.List<SubtitleSync.Cand> curPool = java.util.Collections.emptyList();

    private void finishRun(int tok, String k, int d0, AudioSyncCore.Outcome o, java.util.List<SubtitleSync.Cand> pool) {
        curPool = pool;
        try { finishRun0(tok, k, d0, o); } catch (Throwable t) { fail("resultado", t); }
    }

    private void finishRun(int tok, String k, int d0, AudioSyncCore.Outcome o) { finishRun(tok, k, d0, o, curPool); }

    /**
     * A legenda ativa foi recusada mas o áudio (já ouvido) confirmou OUTRA legenda PT pelas mesmas portas: liga essa, aplica o ajuste dela e guarda o resultado.
     * Tudo na thread da interface; nada de captura nova (o resultado já está pronto).
     */
    private boolean adoptAlt(Sub sOld, String kOld, int d0, AudioSyncCore.Outcome o) {
        AudioSyncCore.Alt alt = o.alt;
        if (alt == null || alt.id < 0 || alt.id >= curPool.size()) return false;
        SubtitleSync.Cand c = curPool.get(alt.id);
        String k2 = h.keyOfCand(c);
        if (c == null || k2 == null || k2.equals(kOld)) return false;
        if (h.savedDelay(k2) != 0) { log("alternativa #" + alt.id + " confirmada, mas tem um atraso manual guardado: não troco"); return false; }
        if (!h.switchTo(c)) return false;
        h.corrected();
        sOld.st = OFF;
        mark(kOld, "no", 1.0, 0, 0);
        Sub s2 = subs.get(k2);
        if (s2 == null) { s2 = new Sub(); s2.keySince = SystemClock.uptimeMillis(); subs.put(k2, s2); }
        AudioSyncCore.Outcome o2 = new AudioSyncCore.Outcome();
        o2.kind = alt.dec.kind == io.github.gabrielxyz404.gabiflix.audiosync.Decision.FIX ? AudioSyncCore.Outcome.FIX : AudioSyncCore.Outcome.OK;
        o2.scale = alt.dec.scale; o2.offsetMs = alt.dec.offsetMs; o2.targetDelay = alt.dec.targetDelay; o2.drift = alt.dec.drift; o2.pieces = alt.dec.pieces;
        o2.result = alt.result; o2.note = alt.dec.note; o2.windows = o.windows;
        key = k2; keyNow = k2; cur = s2; expectInit = false; editSeenAt = 0; baseSince = SystemClock.uptimeMillis();
        int d2 = h.delayMs();
        log("legenda trocada pelo áudio: #" + alt.id + " (" + h.labelOf(c) + ") passa nas portas com as janelas já ouvidas (" + alt.tested + " testadas em " + alt.scanMs + " ms); a anterior foi recusada");
        trigger("alternativa-confirmada", k2, "aplicar sem nova captura");
        applyOutcome(k2, s2, c, d2, o2, true);
        return true;
    }

    // ---- v4/T1-T2: o resultado cedo (a decisão da etapa 1) aplica-se logo; a auditoria que vem a seguir só o confirma (nada a fazer) ou o revê (corrige, sem piscar a legenda)
    private int earlyTok = -1, earlyD0, earlyDelayAfter;
    private int earlyKind = -1;
    private boolean earlyApplied;

    private void finishEarly(int tok, String k, int d0, AudioSyncCore.Outcome eo) {
        try {
            if (stopped || tok != token.get() || tok != runTok) { log("resultado cedo descartado (outra execução/legenda/tela)"); return; }
            Sub s = subs.get(k);
            if (s == null || (key != null && !k.equals(key))) return;
            if (h.delayMs() != d0) { log("resultado cedo: o usuário mexeu no atraso durante a análise: descartado"); return; }
            log("resultado cedo: " + eo.note + " | t_play_ms=" + (SystemClock.uptimeMillis() - firstFrameAt) + " origem=audio");
            earlyTok = tok; earlyD0 = d0; earlyKind = eo.kind;
            applyOutcome(k, s, null, d0, eo, false);
            earlyDelayAfter = h.delayMs();
            earlyApplied = true;
        } catch (Throwable t) { fail("resultado cedo", t); }
    }

    private void finishRun0(int tok, String k, int d0, AudioSyncCore.Outcome o) {
        // BUG achado no teste do botão Sincronizar (Mac, mesmo código aqui): o botão cancela a análise automática em andamento (token + 1); o resultado atrasado dela
        // caía aqui e saía SEM soltar "running": o ciclo ficava parado para sempre e a adoção do resultado do botão (escala/acompanhamento) nunca acontecia
        if (tok == runTok) { running = false; runTok = -1; core.setPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); boosted = false; }
        if (stopped || tok != token.get()) { log("resultado descartado (outra execução/legenda/tela): " + o.note); return; }
        log("t_play_ms=" + (SystemClock.uptimeMillis() - firstFrameAt) + " origem=audio");
        log("resultado: " + o.note + (o.cuts ? " [aviso: a legenda parece ter cortes]" : "") + " | " + o.st.summary());
        log(healthLine());
        Sub s = subs.get(k);
        if (s == null || (key != null && !k.equals(key))) { earlyApplied = false; return; }
        if (earlyApplied && earlyTok == tok) {
            earlyApplied = false;
            boolean usable = o.kind == AudioSyncCore.Outcome.FIX || o.kind == AudioSyncCore.Outcome.OK || o.kind == AudioSyncCore.Outcome.REFUSED;
            if (o.auditSame || !usable) {
                log("auditoria: o resultado que já se mostrou fica" + (o.auditSame ? " (confirmado)" : " (a auditoria não deu veredito: " + o.note + ")"));
                if (!o.auditSame) unmark(k);   // sem veredito da auditoria a marca (que evita reanalisar) não se guarda: da próxima vez volta a conferir
                return;
            }
            if (h.delayMs() != earlyDelayAfter) { log("auditoria: o usuário mexeu no atraso depois do resultado cedo: não reviso"); return; }
            // a auditoria discorda: o que já se mostrou é revisto pelo caminho de sempre. Se o novo resultado não corrige (recusa / já certa) desfaz-se a correção antiga primeiro
            if (earlyKind == AudioSyncCore.Outcome.FIX && o.kind != AudioSyncCore.Outcome.FIX) {
                writeDelay(earlyD0, true);   // com persistência: a correção que se desfaz também tinha sido guardada
                s.mScale = 1.0; s.mOffset = earlyD0; s.lastWritten = earlyD0;
            }
            d0 = h.delayMs();
            log("auditoria: revejo o resultado que já se mostrou (atraso agora " + d0 + " ms)");
        }
        if (h.delayMs() != d0) { s.st = OFF; log("o usuário mexeu no atraso durante a análise: descartado"); sendReport(o, s, d0, "descartado: o usuário mexeu no atraso durante a análise"); return; }
        // as quedas do processo de captura que a captura recuperou sozinha (outra configuração, na hora) fazem parte desta mesma tentativa
        if (o.note != null && (o.note.contains("recuper") || o.note.contains("caiu"))) log("tentativa " + (s.attempts + 1) + ": houve queda(s) do processo de captura, tratadas dentro desta mesma tentativa (a captura troca de configuração na hora); contam como UMA tentativa só");
        applyOutcome(k, s, null, d0, o, false);
    }

    /** aplica um resultado (da análise da ativa, ou de uma alternativa já confirmada, alt=true) à legenda de chave k */
    private void applyOutcome(String k, Sub s, SubtitleSync.Cand candAlt, int d0, AudioSyncCore.Outcome o, boolean alt) {
        switch (o.kind) {
            case AudioSyncCore.Outcome.FIX: {
                if (o.pieces != null && !s.manualRun) { applyPieced(k, s, candAlt != null ? candAlt : h.activeCand(), d0, o); break; }
                final boolean scaled = Math.abs(o.scale - 1.0) > 1e-9;
                final long tNow = h.timeMs();
                if (s.manualRun) {
                    // atraso manual presente: o deslocamento do usuário vence; só a escala (deriva) pode entrar, ancorada no ponto de alinhamento dele (agora)
                    if (!scaled) {
                        s.mScale = 1.0; s.mOffset = d0; s.lastWritten = d0;
                        mark(k, "ok", 1.0, o.offsetMs, d0);
                        s.st = DONE; s.attempts = 0; s.manualEdited = false; s.farSeek = false;
                        log("o áudio sugere atraso " + o.targetDelay + " ms, mas o ajuste manual de " + d0 + " ms vence: não mexi");
                        status("Mantive o seu ajuste manual (" + secs(d0) + ").", TONE_NEUTRAL);
                        sendReport(o, s, d0, "manteve_manual: o áudio sugere " + o.targetDelay + " ms (sem escala)");
                        break;
                    }
                    double engineNow = ManualDrift.delayAt(o.scale, o.offsetMs, tNow);
                    if (Math.abs(engineNow - d0) > MANUAL_AGREE_MS) {
                        s.mScale = 1.0; s.mOffset = d0; s.lastWritten = d0;
                        mark(k, "ok", 1.0, o.offsetMs, d0);
                        s.st = DONE; s.attempts = 0;
                        log("escala " + o.scale + " achada, mas o atraso do áudio agora (" + Math.round(engineNow) + " ms) e o manual (" + d0 + " ms) discordam por mais de " + MANUAL_AGREE_MS + " ms: não mexi");
                        status("O áudio e o seu ajuste manual discordam: não mexi.", TONE_WARN);
                        sendReport(o, s, d0, "manteve_manual: escala " + o.scale + " mas áudio e manual discordam em " + Math.round(Math.abs(engineNow - d0)) + " ms");
                        break;
                    }
                    s.mScale = o.scale;
                    s.mOffset = ManualDrift.anchorOffset(o.scale, d0, tNow);
                    s.lastWritten = d0;
                    h.corrected();
                    mark(k, "fix", o.scale, s.mOffset, d0);
                    s.st = DONE; s.attempts = 0; s.manualEdited = false; s.farSeek = false;
                    s.nextFollowAt = SystemClock.uptimeMillis() + FOLLOW_MS;
                    status(DRIFT_MSG + ".", TONE_GOOD);
                    log("aplicado em volta do ponto manual: escala " + o.scale + ", atraso " + d0 + " ms em " + tNow / 1000 + " s (o áudio daria " + Math.round(engineNow) + " ms ali); não pula");
                    sendReport(o, s, d0, "aplicou_escala_ancorada_no_manual: escala " + o.scale + " ancora=" + d0 + " ms em " + tNow / 1000 + " s");
                    break;
                }
                boolean persist = !scaled;
                boolean changed = o.targetDelay != d0 || !persist;
                if (changed) { writeDelay(o.targetDelay, persist); h.corrected(); }
                s.mScale = o.scale;
                s.mOffset = o.offsetMs;
                s.lastWritten = changed ? o.targetDelay : d0;
                mark(k, "fix", o.scale, o.offsetMs, persist ? o.targetDelay : 0);
                s.st = DONE;
                s.attempts = 0;
                s.manualEdited = false;
                s.farSeek = false;
                s.nextFollowAt = SystemClock.uptimeMillis() + FOLLOW_MS;
                String fixMsg = !persist ? (o.drift ? DRIFT_MSG : "Legenda acertada pelo áudio (velocidade e atraso)") : "Legenda acertada pelo áudio (" + secs(o.targetDelay) + ")";
                status(fixMsg + ".", TONE_GOOD);
                log("aplicado: atraso " + o.targetDelay + " ms, escala " + o.scale + " (resultado confiante: não será reverificado)");
                sendReport(o, s, d0, !persist ? "aplicou_escala" + (o.drift ? "_por_deriva" : "") + ": " + o.scale + " desl=" + Math.round(o.offsetMs) : "aplicou_atraso: " + o.targetDelay + " ms");
                break;
            }
            case AudioSyncCore.Outcome.OK:
                s.mScale = 1.0;
                s.mOffset = h.delayMs();
                s.lastWritten = h.delayMs();
                mark(k, "ok", 1.0, o.offsetMs, h.delayMs());
                s.st = DONE;
                s.attempts = 0;
                s.manualEdited = false;
                s.farSeek = false;
                log("a legenda já estava certa (deslocamento medido " + Math.round(o.offsetMs) + " ms): não mexi (resultado confiante: não será reverificado)");
                status("Legenda conferida pelo áudio: já estava certa.", TONE_GOOD);
                sendReport(o, s, d0, "ja_certa: nao_mexeu");
                break;
            case AudioSyncCore.Outcome.REFUSED:
                if (!alt && o.alt != null && adoptAlt(s, k, d0, o)) break;
                mark(k, "no", 1.0, 0, 0);
                log("o áudio não tem certeza: legenda deixada como estava");
                sendReport(o, s, d0, "recusou: manteve" + (s.manualRun ? "_o_manual" : ""));
                inconclusive(s, k, "o áudio não tem certeza", o.msg.isEmpty() ? "Sem confiança: o áudio não confirma esta legenda." : o.msg);
                break;
            default: // erro, cancelado, pulado
                sendReport(o, s, d0, o.kind == AudioSyncCore.Outcome.CANCELLED ? "cancelado" : o.kind == AudioSyncCore.Outcome.SKIPPED ? "pulado" : "erro");
                if (o.kind == AudioSyncCore.Outcome.CANCELLED) {
                    s.interrupted = true;
                    log("análise cancelada (" + o.note + "): conta para o recuo crescente dos adiamentos (não conta como tentativa sem confiança)");
                    postpone(s, k, false);
                } else if (o.kind == AudioSyncCore.Outcome.SKIPPED && "duração desconhecida".equals(o.note)) {
                    s.st = NEW; s.retryPending = true; s.retryAt = SystemClock.uptimeMillis() + 60_000;
                    log("duração ainda desconhecida: adio 60 s (nunca desligo o motor por isto)");
                } else if (o.kind == AudioSyncCore.Outcome.SKIPPED) {
                    s.st = OFF;
                    trigger("pulado", k, "parar: " + o.note);
                    status(o.msg.isEmpty() ? "Não consegui conferir pelo áudio (" + o.note + ")." : o.msg, TONE_WARN);
                } else inconclusive(s, k, "erro: " + o.note, o.msg.isEmpty() ? "Não consegui conferir pelo áudio (" + o.note + ")." : o.msg);
                break;
        }
    }

    private static String segsToString(Segment[] sg) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < sg.length; i++) b.append(i > 0 ? ";" : "").append(sg[i].fromSubMs).append(':').append(sg[i].scale).append(':').append(sg[i].offsetMs);
        return b.toString();
    }

    private static Segment[] segsFromString(String v) {
        String[] p = v.split(";");
        Segment[] out = new Segment[p.length];
        for (int i = 0; i < p.length; i++) { String[] q = p[i].split(":"); out[i] = new Segment(Long.parseLong(q[0]), Double.parseDouble(q[1]), Double.parseDouble(q[2])); }
        return out;
    }

    /** ajuste por partes (cortes): reescreve os tempos da legenda e deixa o atraso em 0; guardado como "pc" (+ os trechos) para não reanalisar na próxima abertura */
    private void applyPieced(String k, Sub s, SubtitleSync.Cand c, int d0, AudioSyncCore.Outcome o) {
        if (c == null) { log("por partes: sem legenda ativa para reescrever"); return; }
        h.applyPieces(c, o.pieces);
        s.pcs = true;
        h.corrected();
        if (d0 != 0) writeDelay(0, false);
        s.mScale = 1.0; s.mOffset = 0; s.lastWritten = h.delayMs();
        try { act.getSharedPreferences(PREFS_PC, Activity.MODE_PRIVATE).edit().putString(k, segsToString(o.pieces)).apply(); } catch (Throwable ignored) {}
        mark(k, "pc", 1.0, 0, 0);
        s.st = DONE; s.attempts = 0; s.manualEdited = false; s.farSeek = false;
        status("Legenda acertada pelo áudio por partes (" + o.pieces.length + " trechos).", TONE_GOOD);
        log("aplicado por partes: " + segsToString(o.pieces) + " (resultado confiante: não será reverificado)");
        sendReport(o, s, d0, "aplicou_por_partes: " + o.pieces.length + " trechos");
    }

    /** o áudio e o ajuste manual do usuário podem discordar até isto (ms) no instante da análise para a escala entrar em volta do ponto manual */
    private static final int MANUAL_AGREE_MS = 1500;
    private static final String DRIFT_MSG = "Legenda a desviar — corrigi a velocidade";

    /** põe um atraso pelo caminho do ajuste manual e anota que fomos nós (o vigia dos ajustes manuais não confunde com o usuário) */
    private void writeDelay(int ms, boolean persist) {
        h.applyDelay(ms, persist);
        expectDelay = h.delayMs();
        expectInit = true;
    }

    // ------------------------------------------------------------ ajustes manuais do atraso (dica de deriva)

    private static final String PTS_PREFIX = "pts|";

    private void loadPts(Sub s, String k) {
        try {
            String v = act.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).getString(PTS_PREFIX + k, null);
            if (v == null || v.isEmpty()) return;
            for (String it : v.split(";")) {
                String[] a = it.split(",");
                if (a.length == 3 && System.currentTimeMillis() - Long.parseLong(a[2]) < CONFIDENT_TTL_MS) s.pts.add(new long[]{Long.parseLong(a[0]), Long.parseLong(a[1]), Long.parseLong(a[2])});
            }
        } catch (Throwable ignored) {}
    }

    private void savePts(Sub s, String k) {
        try {
            StringBuilder b = new StringBuilder();
            for (long[] p : s.pts) b.append(b.length() > 0 ? ";" : "").append(p[0]).append(',').append(p[1]).append(',').append(p[2]);
            act.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).edit().putString(PTS_PREFIX + k, b.toString()).apply();
        } catch (Throwable ignored) {}
    }

    /** vigia o atraso: qualquer valor que não foi posto por nós (nem carregado pelo player ao abrir a legenda) é do usuário; quando assenta (4 s sem mexer) vira um ponto manual */
    private void watchManual(Sub s, String k, long now) {
        int d = h.delayMs();
        if (!expectInit || now - baseSince < 4000) { expectDelay = d; expectInit = true; return; }
        if (d != expectDelay) { expectDelay = d; editSeenAt = now; return; }
        if (editSeenAt > 0 && now - editSeenAt >= 4000) {
            editSeenAt = 0;
            onManualPoint(s, k, now, d);
        }
    }

    private void onManualPoint(Sub s, String k, long now, int d) {
        final long t = h.timeMs();
        final long wall = System.currentTimeMillis();
        log("ajuste manual registrado: posição " + t / 1000 + " s, atraso " + d + " ms");
        // guarda no máximo 4 pontos por legenda (também entre sessões)
        s.pts.add(new long[]{t, d, wall});
        while (s.pts.size() > 4) s.pts.remove(0);
        savePts(s, k);
        if (s.st == DONE && Math.abs(s.mScale - 1.0) > 1e-9) {
            // o modelo com escala está ativo e o usuário reajustou: o modelo passa por este novo ponto (mesma escala)
            s.mOffset = ManualDrift.anchorOffset(s.mScale, d, t);
            s.lastWritten = d;
            s.nextFollowAt = SystemClock.uptimeMillis() + FOLLOW_MS;
            mark(k, "fix", s.mScale, s.mOffset, h.savedDelay(k));
            log("modelo com escala " + s.mScale + " reancorado no ajuste manual (" + d + " ms em " + t / 1000 + " s)");
            return;
        }
        // dica de deriva: outro ponto manual a mais de 10 min de distância no filme, com mudança de atraso que bate com uma razão de fps conhecida
        ManualDrift.Fit best = null;
        long[] with = null;
        for (int i = s.pts.size() - 2; i >= 0; i--) {
            long[] q = s.pts.get(i);
            ManualDrift.Fit f = ManualDrift.fit(q[0], q[1], t, d, new AudioAligner.Params().knownScales);
            if (f != null && (best == null || f.errMs < best.errMs)) { best = f; with = q; }
        }
        if (best == null) {
            log("ajuste manual: " + s.pts.size() + " ponto(s); nenhum par com mais de 10 min e mudança que bata com uma razão de fps conhecida");
            if (s.st == DONE && Math.abs(s.mScale - 1.0) < 1e-9 && d != s.lastWritten) { s.st = HOLD; s.manualEdited = true; s.midOn = false; }
            return;
        }
        s.mScale = best.scale;
        s.mOffset = best.offsetMs;
        s.lastWritten = d;
        s.st = DONE;
        s.attempts = 0;
        s.retryPending = false;
        s.nextFollowAt = SystemClock.uptimeMillis() + FOLLOW_MS;
        mark(k, "fix", best.scale, best.offsetMs, h.savedDelay(k));
        h.corrected();
        status(DRIFT_MSG + ".", TONE_GOOD);
        log("deriva pelos ajustes manuais: " + with[1] + " ms em " + with[0] / 1000 + " s e " + d + " ms em " + t / 1000 + " s => escala " + best.scale + " (inclinação " + String.format(Locale.ROOT, "%.6f", best.slope) + ", erro " + Math.round(best.errMs) + " ms); modelo ancorado no último ponto");
        try {
            CrashReporter.analise("origem=ajustes_manuais\ndecisao=aplicou_escala_dos_ajustes_manuais escala=" + best.scale + " inclinacao=" + String.format(Locale.ROOT, "%.6f", best.slope) + " erro_ms=" + Math.round(best.errMs)
                    + "\nduracao_s=" + h.durationMs() / 1000 + "\n" + manualLine(s));
        } catch (Throwable ignored) {}
    }

    private String manualLine(Sub s) {
        StringBuilder b = new StringBuilder("manual pontos=[");
        long nowW = System.currentTimeMillis();
        for (long[] p : s.pts) b.append("(t_s=").append(p[0] / 1000).append(",atraso_ms=").append(p[1]).append(",ha_s=").append((nowW - p[2]) / 1000).append(")");
        return b.append("]").toString();
    }

    private void sendReport(AudioSyncCore.Outcome o, Sub s, int d0, String decision) {
        try {
            String extra = "t_play_ms=" + (SystemClock.uptimeMillis() - firstFrameAt) + " origem=audio\ndecisao=" + decision + "\natraso_ao_iniciar_ms=" + d0 + " atraso_manual_guardado=" + (s.manualRun ? 1 : 0) + " tentativa=" + (s.attempts + 1) + "\n" + manualLine(s) + "\n";
            String body = AudioSyncCore.reportBody(o, h.durationMs(), extra);
            CrashReporter.analise("automatico", o.kind == AudioSyncCore.Outcome.FIX ? "corrigir" : o.kind == AudioSyncCore.Outcome.OK ? "ja_certa" : o.kind == AudioSyncCore.Outcome.REFUSED ? "sem_confianca"
                    : o.kind == AudioSyncCore.Outcome.CANCELLED ? "cancelado" : o.kind == AudioSyncCore.Outcome.SKIPPED ? "pulado" : "erro", decision, o.scale, o.offsetMs, o.result == null ? 0 : o.result.z,
                    h.subSource(), h.url(), h.durationMs(), s.attempts + 1, body);
        } catch (Throwable ignored) {}
    }


    // ------------------------------------------------------------ verificação a meio do filme (uma vez, 1-2 janelas, origem=meio)

    /** o limite de leitura por janela da verificação a meio (a estimativa é o tamanho do ficheiro repartido pela duração): remuxes enormes não se reverificam */
    private static final long MID_MAX_BYTES = 160L * 1024 * 1024;
    private long midLogAt;

    /** pronta: a legenda ativa está confirmada (DONE), sem ajuste manual nem por partes, o filme toca há um bocado sem engasgos e a posição está em 45-55 % */
    private boolean midReady(Sub s, String k, long now) {
        if (running || core.busy() || s.manualRun || s.manualEdited || s.pcs) return false;
        if (!SubtitlePre.midDue(h.timeMs(), h.durationMs(), false)) return false;
        if (now - playingSince < 5_000 || (lastStallAt > 0 && now - lastStallAt < 8_000) || now - lastSeekAt < 6_000) return false;
        if (!memOk()) return false;
        return true;
    }

    private void startMid(final Sub s, final SubtitleSync.Cand cand, final String k, long now) {
        s.midDone = true;
        if (cand == null || cand.text == null) return;
        final int tok = token.incrementAndGet();
        running = true;
        runTok = tok;
        s.analyses++;
        trigger("meio-do-filme", k, "reverificação (1-2 janelas, origem=meio)");
        final int d0 = h.delayMs();
        final long pos = h.timeMs(), dur = h.durationMs();
        final String url = h.url(), text = cand.text;
        final double scale = s.mScale, off = s.mOffset;
        final int trackId = h.audioTrackId();
        final long t0 = SystemClock.uptimeMillis();
        log("meio do filme: posição " + pos / 1000 + " s de " + dur / 1000 + " s (" + Math.round(100.0 * pos / dur) + " %), modelo escala " + scale + " desl " + Math.round(off) + " ms");
        resetHealth();
        runStartedAt = t0;
        stallEps = 0; gateState = false; lostPrev = -1; calmSince = 0; boosted = false;
        core.prepare(tok);
        // v5 (F3): a verificação a meio usa a MESMA arbitragem do início, sobre a legenda já levada ao modelo aplicado: "já certa" confirma; qualquer outra coisa (salto, outra montagem,
        // sem prova) só se regista: cortes e saltos a meio nunca se corrigem sozinhos (decisão do coordenador); o v4 (Recheck) só corre sem v5 (uma legenda sozinha, ou v5 desligado)
        final java.util.List<SubtitleSync.Cand> poolM = h.candidates();
        final java.util.List<String> refsM = new ArrayList<>(h.refTexts());
        if (v5On && (poolM.size() + refsM.size()) >= 2) {
            exec(() -> {
                core.audioTrackId = trackId;
                ArrayList<AudioSyncCore.V5Sub> in = new ArrayList<>();
                int act = buildV5(poolM, cand, refsM, h.videoName(), in);
                AudioSyncCore.Outcome o;
                if (act < 0) { o = new AudioSyncCore.Outcome(); o.kind = AudioSyncCore.Outcome.ERROR; o.note = "legenda ativa fora da lista"; }
                else {
                    // a ativa já no modelo aplicado (tempo do ficheiro): o árbitro vê o estado atual da legenda
                    try {
                        io.github.gabrielxyz404.gabiflix.audiosync.Cue[] src = io.github.gabrielxyz404.gabiflix.audiosync.Cue.parseSrt(in.get(act).text);
                        io.github.gabrielxyz404.gabiflix.audiosync.Cue[] mp = new io.github.gabrielxyz404.gabiflix.audiosync.Cue[src.length];
                        for (int i = 0; i < src.length; i++) mp[i] = new io.github.gabrielxyz404.gabiflix.audiosync.Cue(Math.round(scale * src[i].startMs + off), Math.round(scale * src[i].endMs + off), src[i].chars, src[i].speech);
                        AudioSyncCore.V5Sub a = in.get(act);
                        in.set(act, new AudioSyncCore.V5Sub(a.poolIdx, a.id, mp, true, a.variant));
                        o = core.runV5(tok, url, in, act, dur, pos, 0, RUN_DEADLINE_MS);
                    } catch (Throwable t) { o = new AudioSyncCore.Outcome(); o.kind = AudioSyncCore.Outcome.ERROR; o.note = "erro: " + t; }
                }
                final AudioSyncCore.Outcome of = o;
                ui.post(() -> finishMidV5(tok, k, s, pos, dur, scale, off, of, SystemClock.uptimeMillis() - t0));
            });
            return;
        }
        exec(() -> {
            core.audioTrackId = trackId;
            AudioSyncCore.Check c1 = core.recheck(url, text, dur, pos, scale, off, null, new ArrayList<>(), MID_MAX_BYTES);
            AudioSyncCore.Check c2 = null;
            // 2.ª janela quando a 1.ª propôs um salto OU quando o modelo não explica o áudio e a busca ficou sem prova com UMA só janela (o Recheck exige 2 blocos para provar)
            if (c1.kind == AudioSyncCore.Outcome.OK && c1.out != null && c1.window != null && !c1.explained
                    && (c1.out.verdict != io.github.gabrielxyz404.gabiflix.audiosync.Recheck.Verdict.KEEP || (c1.out.z > 0 && c1.out.reason != null && c1.out.reason.startsWith("sem evidência")))) {
                long second = SubtitlePre.midSecondWindow(pos, dur);
                if (second > 0) {
                    ArrayList<io.github.gabrielxyz404.gabiflix.audiosync.Window> failing = new ArrayList<>();
                    failing.add(c1.window);
                    c2 = core.recheck(url, text, dur, second, pos, scale, off, c1.out, failing, MID_MAX_BYTES);
                }
            }
            final AudioSyncCore.Check f1 = c1, f2 = c2;
            ui.post(() -> finishMid(tok, k, s, d0, pos, dur, scale, off, f1, f2, SystemClock.uptimeMillis() - t0));
        });
    }

    /** o fim da verificação a meio pelo v5: só confirma ou regista (nunca mexe na legenda) */
    private void finishMidV5(int tok, String k, Sub s, long pos, long dur, double scale, double off, AudioSyncCore.Outcome o, long tookMs) {
        try {
            if (tok == runTok) { running = false; runTok = -1; core.setPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); boosted = false; }
            if (stopped || tok != token.get()) { log("meio do filme (v5): resultado descartado (outra execução/legenda/tela)"); return; }
            String decision;
            if (o.kind == AudioSyncCore.Outcome.OK) decision = "confirmada: o áudio a meio confirma o modelo aplicado";
            else if (o.kind == AudioSyncCore.Outcome.FIX) decision = "mantida: o áudio a meio pede outra correção (" + Math.round(o.offsetMs) + " ms, escala " + o.scale + "); saltos a meio não se corrigem sozinhos";
            else if (o.kind == AudioSyncCore.Outcome.REFUSED) decision = "mantida: " + (o.v5State == io.github.gabrielxyz404.gabiflix.audiosync.Arbiter.SEGMENT_MISMATCH ? "o áudio a meio indica outra montagem; não mexo" : "sem prova suficiente a meio");
            else decision = "nada: " + o.note;
            log("meio do filme (v5): " + decision + " | " + o.v5Line + " | análise=" + tookMs + " ms | origem=meio");
            try {
                String body = "origem=meio_v5\nduracao_s=" + dur / 1000 + " posicao_s=" + pos / 1000 + " motor=" + AudioSyncCore.VERSION + "\ndecisao=" + decision + "\nmodelo escala=" + scale + " deslocamento_ms=" + Math.round(off) + "\n" + o.v5Line + "\n";
                CrashReporter.analise("automatico", o.kind == AudioSyncCore.Outcome.OK ? "ja_certa" : "sem_confianca", decision, scale, off, 0, h.subSource(), h.url(), dur, 1, body);
            } catch (Throwable ignored) {}
        } catch (Throwable t) { fail("verificação a meio (v5)", t); }
    }

    private void finishMid(int tok, String k, Sub s, int d0, long pos, long dur, double scale, double off, AudioSyncCore.Check c1, AudioSyncCore.Check c2, long tookMs) {
        try {
            if (tok == runTok) { running = false; runTok = -1; core.setPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); boosted = false; }
            if (stopped || tok != token.get()) { log("meio do filme: resultado descartado (outra execução/legenda/tela)"); return; }
            AudioSyncCore.Check last = c2 != null ? c2 : c1;
            int windows = (c1.window != null ? 1 : 0) + (c2 != null && c2.window != null ? 1 : 0);
            io.github.gabrielxyz404.gabiflix.audiosync.Recheck.Out ro = last.out;
            String decision;
            boolean apply = false;
            if (last.kind != AudioSyncCore.Outcome.OK || ro == null) decision = "nada: " + last.note;
            else if (c1.explained) decision = "mantida: o modelo atual explica o áudio a meio";
            else if (ro.verdict == io.github.gabrielxyz404.gabiflix.audiosync.Recheck.Verdict.KEEP) decision = "mantida: " + ro.reason;
            else if (ro.verdict == io.github.gabrielxyz404.gabiflix.audiosync.Recheck.Verdict.PROPOSED) decision = "mantida: salto proposto de " + Math.round(ro.newOffsetMs - off) + " ms, sem confirmação (" + ro.reason + ")";
            else {
                double jump = ro.newOffsetMs - off;
                if (!SubtitlePre.midApply(true, windows, jump, ro.applyFromSubMs != Long.MAX_VALUE)) decision = "mantida: salto de " + Math.round(jump) + " ms sem prova suficiente (janelas=" + windows + ", pausa para aplicar=" + (ro.applyFromSubMs != Long.MAX_VALUE) + ")";
                else if (h.delayMs() != d0 || s.st != DONE || s.manualEdited) decision = "mantida: o utilizador mexeu no atraso";
                else if (key == null || !key.equals(k)) decision = "mantida: a legenda ativa mudou";
                else {
                    apply = true;
                    s.midOn = true;
                    s.midOff = ro.newOffsetMs;
                    s.midFrom = Math.round(scale * ro.applyFromSubMs + off);
                    s.nextFollowAt = 0;
                    decision = "corrigida: salto de " + Math.round(jump) + " ms a partir de " + s.midFrom / 1000 + " s (" + ro.reason + ")";
                }
            }
            log("meio do filme: " + decision + " | janelas=" + windows + " análise=" + tookMs + " ms | " + last.note + " | origem=meio");
            if (apply) {
                h.corrected();
                status("Legenda acertada a meio do filme (" + secs(Math.round(s.midOff - off)) + ").", TONE_GOOD);
            }
            try {
                String body = "origem=meio\nduracao_s=" + dur / 1000 + " posicao_s=" + pos / 1000 + " janelas=" + windows + " motor=" + AudioSyncCore.VERSION + "\ndecisao=" + decision + "\nmodelo escala=" + scale + " deslocamento_ms=" + Math.round(off)
                        + "\ntempos total_ms=" + tookMs + " captura_ms=" + c1.tookMs + (c2 != null ? "+" + c2.tookMs : "") + "\nnota=" + last.note + "\n";
                CrashReporter.analise("automatico", apply ? "corrigir" : "ja_certa", decision, scale, apply ? s.midOff : off, ro == null ? 0 : ro.z, h.subSource(), h.url(), dur, 1, body);
            } catch (Throwable ignored) {}
        } catch (Throwable t) { fail("verificação a meio", t); }
    }

    /** a correção a meio vale a partir de midFrom (instante do vídeo): antes, o deslocamento antigo; depois, o novo (acompanha saltos para trás e para a frente) */
    private void midFollow(Sub s, long now) {
        s.nextFollowAt = now + 1_000;
        long t = h.timeMs();
        int d = delayAt(s.mScale, t >= s.midFrom ? s.midOff : s.mOffset, t);
        if (Math.abs(d - h.delayMs()) < 100) return;
        writeDelay(d, false);
        s.lastWritten = d;
    }

    // ------------------------------------------------------------ escala diferente de 1: o atraso acompanha o modelo (sem nova análise)

    static int delayAt(double a, double off, long t) {
        double cue = (t - off) / a;
        return (int) Math.max(-600_000, Math.min(600_000, Math.round(((a - 1.0) * cue + off) / 10.0) * 10));
    }

    private void follow(Sub s, long now) {
        s.nextFollowAt = now + FOLLOW_MS;
        int d = delayAt(s.mScale, s.mOffset, h.timeMs());
        if (Math.abs(d - h.delayMs()) < 100) return;
        writeDelay(d, false);
        s.lastWritten = d;
    }

    private static String secs(long ms) {
        String v = String.format(Locale.ROOT, "%.1f", Math.abs(ms) / 1000.0).replace('.', ',');
        return (ms > 0 ? "+" : ms < 0 ? "−" : "") + v + " s";
    }
}
