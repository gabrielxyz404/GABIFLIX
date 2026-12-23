package io.github.gabrielxyz404.gabiflix;

import android.content.Context;
import android.os.Debug;
import android.os.Process;
import android.os.SystemClock;

import io.github.gabrielxyz404.gabiflix.audiosync.AudioAligner;
import io.github.gabrielxyz404.gabiflix.audiosync.AudioSyncSession;
import io.github.gabrielxyz404.gabiflix.audiosync.CaptureFill;
import io.github.gabrielxyz404.gabiflix.audiosync.CandidateScan;
import io.github.gabrielxyz404.gabiflix.audiosync.Cue;
import io.github.gabrielxyz404.gabiflix.audiosync.Decision;
import io.github.gabrielxyz404.gabiflix.audiosync.NearFlow;
import io.github.gabrielxyz404.gabiflix.audiosync.Segment;
import io.github.gabrielxyz404.gabiflix.audiosync.SourceNotice;
import io.github.gabrielxyz404.gabiflix.audiosync.DspVad;
import io.github.gabrielxyz404.gabiflix.audiosync.Recheck;
import io.github.gabrielxyz404.gabiflix.audiosync.Result;
import io.github.gabrielxyz404.gabiflix.audiosync.Vad;
import io.github.gabrielxyz404.gabiflix.audiosync.Window;
import io.github.gabrielxyz404.gabiflix.audiosync.Arbiter;
import io.github.gabrielxyz404.gabiflix.audiosync.Consensus;
import io.github.gabrielxyz404.gabiflix.audiosync.V5Flow;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.Locale;

/**
 * Motor de sincronização pelo áudio (a parte pesada, sem interface): captura 3 janelas de 90 s ESPALHADAS pelo filme (10%, 50%, 90%; até 5 se há suspeita de
 * deriva de escala, ver AudioSyncSession.analyze) numa segunda instância do libVLC,
 * passa o VAD (Silero; DSP de reserva se o ONNX Runtime não carregar) e resolve com o alinhador validado (z >= 9, porta de concordância de 150 ms
 * entre as janelas, banda morta de 1100 ms, só escalas de fps conhecidas, cortes só como aviso). Corre numa thread de prioridade baixa,
 * uma execução por vez, com memória limitada (16 kHz mono, uma janela de PCM por vez) e cancelável.
 */
final class AudioSyncCore {
    /** versão do motor + política: muda o que está guardado (cache) sobre cada legenda */
    static final String VERSION = "a4";   // a4: captura a 48 kHz (a de 16 kHz encolhia o tempo nas fontes TrueHD): os resultados guardados antes não valem
    static final long WIN_MS = 90_000;
    static final int N_WIN = 3;
    /** janelas espalhadas pelo filme na análise (sem limite de dados: a deriva só aparece com janelas em todo o filme); até maxDriftWindows com as extras */
    static final int DRIFT_WIN = 6;
    /** a leitura estimada das 3 janelas: o automático só roda se couber no orçamento da rede (ver AudioSyncAuto); o botão nunca pula */
    static final long NO_LIMIT = Long.MAX_VALUE;
    private static final long MIN_DURATION_MS = 8 * 60_000L;
    private static final int MIN_SPEECH_CUES = 40;

    static final class Stats {
        String vad = "?";
        int windows;
        long captureWallMs, vadMs, vadCpuMs, solveMs, solveCpuMs, totalCpuMs, totalWallMs;
        long estBytes, realBytes;
        /** capturas a mais para completar janelas que vieram curtas (CaptureFill) */
        int capParts;
        long pssStartKb, pssEndKb, javaUsedStartKb, javaUsedEndKb;
        String summary() {
            return String.format(Locale.ROOT, "vad=%s janelas=%d captura=%d ms vad=%d ms (cpu %d) solve=%d ms (cpu %d) cpu_thread=%d ms total=%d ms leitura_estimada=%d MB leitura_real=%s pss=%d->%d MB java=%d->%d MB",
                    vad, windows, captureWallMs, vadMs, vadCpuMs, solveMs, solveCpuMs, totalCpuMs, totalWallMs, estBytes >> 20, realBytes > 0 ? (realBytes >> 20) + " MB" : "?", pssStartKb >> 10, pssEndKb >> 10, javaUsedStartKb >> 10, javaUsedEndKb >> 10);
        }
    }

    static final class Outcome {
        static final int FIX = 0, OK = 1, REFUSED = 2, ERROR = 3, CANCELLED = 4, SKIPPED = 5;
        int kind = ERROR;
        String note = "";
        /** modelo achado: tempo corrigido = scale * tempoDaLegenda + offsetMs (offset sem a banda morta) */
        double scale = 1.0, offsetMs;
        /** atraso (ms) que a legenda deve ter AGORA para ficar certa (igual a offsetMs com escala 1) */
        int targetDelay;
        boolean cuts;
        /** a escala (1,001 ou outra razão de fps) foi aceita pela prova de deriva das janelas */
        boolean drift;
        /** frase pronta, em português simples, para mostrar ao usuário quando nada foi mudado ("" = não há) */
        String msg = "";
        Result result;
        Window[] windows;
        final Stats st = new Stats();
        /** ajuste por partes (cortes) a aplicar reescrevendo os tempos; null = ajuste global */
        Segment[] pieces;
        /** outra legenda PT que o áudio confirmou quando a ativa foi recusada (ouvir uma vez, testar todas); null = nenhuma */
        Alt alt;
        /** o que se fez depois da análise (v3): outras legendas testadas, janela extra de confirmação, troços; null = não correu (ver NearFlow.Out) */
        NearFlow.Out flow;
        AudioSyncSession.NearStats near;
        /** erro estimado da correção final (ms) e se foi preciso confirmá-la (ver Decision) */
        double estErrMs;
        /** v4/B2: o ficheiro é um vídeo de aviso (muito mais curto do que o título): a FONTE não serve (não é falha de captura); quem chama passa à fonte seguinte */
        boolean unavailable;
        /** v4/T1-T2: este resultado já tinha sido entregue antes (early) e a auditoria o confirmou (igual) ou o reviu (revised) */
        boolean earlyDelivered, auditSame;
        /** v5 (F3): o resultado do fluxo consenso + arbitragem (null = não correu) e a linha de números dele; v5Fallback = não havia grupo: quem chama usa o caminho v4 */
        V5Flow.Out v5;
        String v5Line = "";
        /** só números: fases do motor (espera das janelas, consenso, árbitro por ronda, CPU do fio do motor, VAD) para medir o limite de 300 ms no aparelho real */
        String v5Phases = "";
        boolean v5Fallback;
        /** v5: estado do árbitro depois do último pedido (NEED_MORE = o v4 pode ser consultado, com a regra de V5Flow.v4Agrees) */
        int v5State = -1;
        V5Flow.SubIn[] v5Subs;
        ArrayList<V5Sub> v5Kept;
        /** o v4 foi consultado e a hipótese dele coincide com a melhor ou a segunda do v5 (decisão do coordenador: só assim o v4 conta) */
        boolean v4Counted;
    }

    /** a melhor outra legenda confirmada pelas janelas já capturadas */
    static final class Alt {
        int id;
        Decision dec;
        Result result;
        int tested;
        long scanMs;
    }

    // ---- janelas já capturadas e passadas pelo VAD (não dependem da legenda): servem a todas as legendas candidatas e às tentativas seguintes
    private final ArrayList<Window> wcache = new ArrayList<>();
    private String wcacheKey = "";

    /** o áudio é o mesmo enquanto o filme e a faixa de áudio forem os mesmos */
    synchronized void cacheKey(String url, int audioTrack, long durMs) {
        expectedMs = durMs;
        noticeSeen = false;
        noticeMs = 0;
        String k = url + "|" + audioTrack + "|" + durMs;
        if (!k.equals(wcacheKey)) { wcache.clear(); wcacheKey = k; }
    }

    private synchronized Window cachedExact(long st, long ln) {
        for (Window w : wcache) if (w.startMs == st && w.durationMs() == ln) return w;
        return null;
    }

    private synchronized void cachePut(Window w) {
        if (wcache.size() >= 24) return;
        for (Window q : wcache) if (q.startMs == w.startMs && q.durationMs() == w.durationMs()) return;   // nunca duas vezes a mesma janela (contaria a evidência em dobro)
        wcache.add(w);
    }

    synchronized Window[] cachedWindows() { return wcache.toArray(new Window[0]); }

    private boolean cancelled() { AudioCap c = cap; return Thread.currentThread().isInterrupted() || (c != null && c.isCancelled()); }

    /** testa as outras legendas contra as janelas em cache, uma de cada vez (incremental: pára se cancelado); só devolve uma que passa nas MESMAS portas */
    private Alt scanOthers(List<CandidateScan.Cand> others, long durMs, long nowMs, AudioAligner.Params P, Outcome o) {
        Window[] ws = cachedWindows();
        if (others == null || others.isEmpty() || ws.length == 0) return null;
        long t0 = System.nanoTime();
        ArrayList<CandidateScan.Row> rows = new ArrayList<>();
        int tested = 0;
        for (CandidateScan.Cand c : others) {
            if (cancelled()) break;
            // primeiro só as janelas PERTO de onde se está (as 3 da etapa 1, como na análise da ativa): as de longe, escolhidas para a legenda errada, discordam
            // por causa da deriva da referência e recusavam a alternativa certa; sem aceitação perto, vale o conjunto todo (mesmas portas)
            CandidateScan.Row r = null;
            if (ws.length > 3) {
                ArrayList<Window> near = new ArrayList<>();
                for (Window w : ws) if (w.startMs >= nowMs && w.startMs <= nowMs + 3L * NEAR_GAP_MS + WIN_MS) near.add(w);
                if (near.size() >= 2 && near.size() < ws.length) {
                    CandidateScan.Row rn = CandidateScan.score(c, near.toArray(new Window[0]), durMs, nowMs, 0, P);
                    if (rn.decision != null && (rn.decision.kind == Decision.FIX || rn.decision.kind == Decision.OK)) r = rn;
                }
            }
            if (r == null) r = CandidateScan.score(c, ws, durMs, nowMs, 0, P);
            tested++;
            rows.add(r);
            log("legenda alternativa #" + c.id + ": " + (r.decision == null ? "sem resultado" : r.decision.note) + " (" + r.ms + " ms)");
            try { Thread.sleep(20); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }   // cede a CPU ao filme entre uma legenda e outra
        }
        CandidateScan.Row b = CandidateScan.best(rows);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        log("alternativas: " + tested + " de " + others.size() + " testadas em " + ms + " ms sobre " + ws.length + " janelas já capturadas; escolhida=" + (b == null ? "nenhuma" : "#" + b.cand.id));
        if (b == null) return null;
        Alt a = new Alt();
        a.id = b.cand.id; a.dec = b.decision; a.result = b.result; a.tested = tested; a.scanMs = ms;
        return a;
    }

    private final Context ctx;
    private final File dir;
    private volatile AudioCap cap;
    /** capturas em paralelo (instâncias 1 e 2; a 0 é a `cap`) */
    private final AudioCap[] extraCaps = new AudioCap[2];
    private final Object vadLock = new Object();
    private volatile boolean peerCancel;
    private Vad vad;
    private String vadName = "?";
    private volatile boolean busy;
    /** só nos testes: força o VAD por DSP (reserva) em vez do Silero */
    volatile boolean forceDsp;
    /** faixa de áudio que está tocando no player (a segunda instância ouve a mesma); -1 = a padrão do arquivo */
    volatile int audioTrackId = -1;

    interface Progress { void on(String s); }
    /** chamado da thread de trabalho: diz em que ponto a análise está (o painel mostra) */
    volatile Progress progress;
    /** teste de legendas (modo Poupança): no máximo tantas janelas (0 = as do motor de produção) */
    volatile int maxWindows = 0;
    private void say(String s) { Progress p = progress; if (p != null) { try { p.on(s); } catch (Throwable ignored) {} } }
    interface WinProgress { void on(int window, int total); }
    /** chamado da thread de trabalho a cada janela capturada (janela atual, total): o botão mostra "janela i de n" */
    volatile WinProgress winProgress;
    private final Object lock = new Object();

    AudioSyncCore(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.dir = new File(this.ctx.getCacheDir(), "audiosync");
    }

    boolean busy() { return busy; }

    /** cancela o que estiver rodando (pode ser chamado de qualquer thread) */
    void cancel() {
        hardCancel = true;
        AudioCap c = cap;
        if (c != null) c.cancel();
        for (AudioCap e : extraCaps) if (e != null) e.cancel();
    }

    private void resetCaps() {
        if (cap != null) cap.reset();
        for (AudioCap e : extraCaps) if (e != null) e.reset();
    }

    private AudioCap capAt(int i) {
        synchronized (this) {
            if (cap == null) cap = new AudioCap(ctx);
            if (i == 0) return cap;
            if (extraCaps[i - 1] == null) extraCaps[i - 1] = new AudioCap(ctx);
            return extraCaps[i - 1];
        }
    }

    /** cancela e libera o libVLC de captura e o ONNX Runtime sem prender quem chama (a thread da interface): a liberação espera a execução acabar */
    void close() {
        cancel();
        Thread t = new Thread(() -> {
            synchronized (lock) {
                AudioCap c = cap;
                cap = null;
                for (int i = 0; i < extraCaps.length; i++) extraCaps[i] = null;
                if (c != null) AudioCap.close();   // libera o libVLC compartilhado por todas as capturas
                vad = null;
            }
        }, "gf-audiosync-close");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private static void log(String s) { SubtitleSync.log("AUDIOSYNC " + s); }

    /**
     * O Silero (ONNX Runtime) roda no processo de captura (:audiocap), nunca neste: uma queda nativa ou falta de memória dele não fecha o player.
     * Se o serviço não responder, o VAD por DSP (Java puro, sem biblioteca nativa) faz o trabalho aqui.
     */
    private final class RemoteVad implements Vad {
        private Vad dsp;
        private volatile String last = "silero";
        @Override public String name() { return last; }
        @Override public float[] speechProb(short[] pcm, int n, int rate) {
            if (!forceDsp && AudioCap.sileroAllowed(ctx)) {
                File in = new File(dir, "vad-in.raw"), out = new File(dir, "vad-out.raw");
                try {
                    java.nio.ByteBuffer bb = java.nio.ByteBuffer.allocate(n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN);
                    bb.asShortBuffer().put(pcm, 0, n);
                    try (java.io.FileOutputStream fo = new java.io.FileOutputStream(in)) { fo.write(bb.array()); }
                    if (capAt(0).vad(in, out)) {
                        byte[] raw = new byte[(int) out.length()];
                        try (java.io.FileInputStream fi = new java.io.FileInputStream(out)) { int o = 0, k; while (o < raw.length && (k = fi.read(raw, o, raw.length - o)) > 0) o += k; }
                        float[] p = new float[raw.length / 4];
                        java.nio.ByteBuffer.wrap(raw).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(p);
                        last = "silero";
                        return p;
                    }
                } catch (Throwable t) {
                    log("VAD remoto falhou (" + t + ")");
                } finally {
                    in.delete();
                    out.delete();
                }
                if (cap != null && cap.isCancelled()) throw new java.util.concurrent.CancellationException("VAD cancelado");   // nunca devolver "sem fala": a janela não pode entrar na cache
            }
            if (dsp == null) dsp = DspVad.forName("dsp");
            last = dsp.name();
            log("Silero indisponível" + (forceDsp ? " (teste: DSP forçado)" : AudioCap.sileroAllowed(ctx) ? "" : " (" + AudioCap.sileroWhyNot(ctx) + ")") + ": usando o VAD por DSP");
            return dsp.speechProb(pcm, n, rate);
        }
    }

    private Vad vad() {
        if (vad == null) vad = new RemoteVad();
        return vad;
    }

    /**
     * O tamanho do arquivo (bytes) pelo servidor, ou -1. Muitos servidores de links diretos recusam o HEAD (403/405): então pede só o
     * primeiro byte (Range: bytes=0-0) e lê o total em Content-Range. Segue redirecionamentos (o endereço de download costuma redirecionar).
     */
    static long contentLength(String url) {
        if (!url.startsWith("http")) return -1;
        long n = probe(url, true);
        if (n <= 0) n = probe(url, false);
        return n;
    }

    private static long probe(String url, boolean head) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(LinkCache.resolve(url)).openConnection();
            c.setConnectTimeout(6000);
            c.setReadTimeout(8000);
            c.setInstanceFollowRedirects(true);
            c.setRequestMethod(head ? "HEAD" : "GET");
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) FramePlay");
            if (!head) c.setRequestProperty("Range", "bytes=0-0");
            int code = c.getResponseCode();
            if (code >= 400) return -1;
            String cr = c.getHeaderField("Content-Range");   // "bytes 0-0/123456"
            if (cr != null && cr.contains("/")) {
                try { return Long.parseLong(cr.substring(cr.indexOf('/') + 1).trim()); } catch (NumberFormatException ignored) {}
            }
            return code == 200 ? (android.os.Build.VERSION.SDK_INT >= 24 ? c.getContentLengthLong() : c.getContentLength()) : -1;
        } catch (Throwable t) {
            return -1;
        } finally {
            if (c != null) { try { c.disconnect(); } catch (Throwable ignored) {} }
        }
    }

    /** leitura estimada (bytes) para `seconds` s de filme: o tamanho do arquivo repartido pela duração; -1 se não deu para saber */
    static long estimateBytes(String url, long durMs, long seconds) {
        long len = contentLength(url);
        return len > 0 && durMs > 0 ? (long) (len / (double) durMs * 1000.0 * seconds) : -1;
    }

    private static int countSpeech(Cue[] cues) {
        int n = 0;
        for (Cue c : cues) if (c.speech) n++;
        return n;
    }

    /** por que a última captura falhou (frase curta, para o registro e para o painel) */
    private volatile String lastCapFail = "";
    /** v4/B2: a duração esperada do título (a que quem chama deu) e se uma captura provou que o ficheiro é um vídeo de aviso */
    private volatile long expectedMs;
    private volatile boolean noticeSeen;
    private volatile long noticeMs;

    private Window captureWindow(String url, long startMs, long lenMs, Outcome o) throws Exception {
        return captureWindow(url, startMs, lenMs, o, capAt(0));
    }

    private Window captureWindow(String url, long startMs, long lenMs, Outcome o, AudioCap c) throws Exception {
        File wav = new File(dir, "w" + startMs + ".wav");
        AudioCap.Out co = null;
        for (int attempt = 1; attempt <= 2; attempt++) {
            long t0 = System.nanoTime();
            co = c.capture(url, startMs, lenMs, wav, 420_000, audioTrackId);
            synchronized (o.st) {
                o.st.captureWallMs += (System.nanoTime() - t0) / 1_000_000;
                if (co.bytes > 0) o.st.realBytes += co.bytes;
            }
            if (co.ok || c.isCancelled()) break;
            if (co.end.startsWith("captura desligada")) { log("captura falhou em " + startMs / 1000 + " s: " + co.end + " (todas as configurações já foram tentadas)"); break; }
            log("captura falhou em " + startMs / 1000 + " s (tentativa " + attempt + "): " + co.end + " em " + String.format(Locale.ROOT, "%.1f", co.wallS) + " s; " + co.track);
            if (attempt == 1) Thread.sleep(2000);
        }
        try {
            if (!co.ok) { if (!peerCancel) lastCapFail = co.end; return null; }
            log(String.format(Locale.ROOT, "captura %d s +%d s: %.2f s de PCM em %.2f s (%s) leitura=%s | %s", startMs / 1000, lenMs / 1000, co.pcmS, co.wallS, co.end,
                    co.bytes > 0 ? (co.bytes >> 20) + " MB" : "?", co.track));
            log(String.format(Locale.ROOT, "janela_pcm inicio_s=%d esperado_s=%.2f pcm_s=%.2f excesso_ms=%d", startMs / 1000, lenMs / 1000.0, co.pcmS, Math.round((co.pcmS - lenMs / 1000.0) * 1000)));
            short[] pcm = AudioCap.readWav(wav);
            if (pcm.length < 16000L * (lenMs / 1000) / 3) { lastCapFail = "o áudio veio curto (" + pcm.length / 16000 + " s de " + lenMs / 1000 + " s)"; log("captura curta: " + lastCapFail); return null; }
            long c0 = Debug.threadCpuTimeNanos(), w0 = System.nanoTime();
            float[] p;
            try { synchronized (vadLock) { p = vad().speechProb(pcm, pcm.length, 16000); } }   // o VAD guarda estado: uma janela por vez
            catch (java.util.concurrent.CancellationException ce) { return null; }
            synchronized (o.st) {
                o.st.vadCpuMs += (Debug.threadCpuTimeNanos() - c0) / 1_000_000;
                o.st.vadMs += (System.nanoTime() - w0) / 1_000_000;
                o.st.vad = vad.name();
            }
            return new Window(startMs, p);
        } finally {
            wav.delete();
        }
    }

    private Outcome captureFailed(Outcome o, int idx) {
        o.kind = cap != null && cap.isCancelled() ? Outcome.CANCELLED : Outcome.ERROR;
        o.note = "captura da janela " + idx + " falhou: " + lastCapFail;
        o.msg = "Não consegui ouvir o áudio do filme (" + lastCapFail + ").";
        if (noticeSeen) markUnavailable(o);
        return o;
    }

    /** v4/B2: não é uma falha de captura: a fonte é um vídeo de aviso */
    private void markUnavailable(Outcome o) {
        o.kind = Outcome.ERROR;
        o.unavailable = true;
        o.note = SourceNotice.message(noticeMs);
        o.msg = "Esta fonte é um vídeo de aviso, não o filme. Tenta outra fonte.";
    }

    private Outcome cancelledOut(Outcome o) { o.kind = Outcome.CANCELLED; o.note = "cancelado"; return o; }

    static String mb(long bytes) {
        return bytes >= 1L << 30 ? String.format(Locale.ROOT, "%.1f GB", bytes / 1073741824.0).replace('.', ',') : (bytes >> 20) + " MB";
    }

    private static long usedJavaKb() { Runtime r = Runtime.getRuntime(); return (r.totalMemory() - r.freeMemory()) >> 10; }

    private static long pssKb() { try { return Debug.getPss(); } catch (Throwable t) { return 0; } }

    private void begin(Outcome o) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        o.st.pssStartKb = pssKb();
        o.st.javaUsedStartKb = usedJavaKb();
        dir.mkdirs();
    }

    private void end(Outcome o, long cpu0, long wall0) {
        o.st.totalCpuMs = (Debug.threadCpuTimeNanos() - cpu0) / 1_000_000;
        o.st.totalWallMs = (System.nanoTime() - wall0) / 1_000_000;
        o.st.pssEndKb = pssKb();
        o.st.javaUsedEndKb = usedJavaKb();
    }

    /**
     * Sincronização completa (3 janelas de 90 s no plano por densidade de falas).
     * @param nowMs        posição do vídeo agora (só para o atraso de escalas diferentes de 1)
     * @param currentDelay atraso aplicado agora (a decisão de mexer compara com ele)
     * @param maxBytes     pula (SKIPPED) se a leitura estimada das 3 janelas passar disto; NO_LIMIT = botão do usuário (nunca pula)
     */
    Outcome run(String url, String subText, long durMs, long nowMs, int currentDelay, long maxBytes) {
        return run(url, subText, durMs, nowMs, currentDelay, maxBytes, null);
    }

    Outcome run(String url, String subText, long durMs, long nowMs, int currentDelay, long maxBytes, List<CandidateScan.Cand> others) {
        synchronized (lock) {
            busy = true;
            Outcome o = new Outcome();
            long cpu0 = Debug.threadCpuTimeNanos(), wall0 = System.nanoTime();
            try {
                resetCaps();
                begin(o);
                cacheKey(url, audioTrackId, durMs);
                Cue[] cues = subText == null ? new Cue[0] : Cue.parseSrt(subText);
                if (countSpeech(cues) < MIN_SPEECH_CUES) { o.kind = Outcome.REFUSED; o.note = "poucas falas na legenda"; o.msg = "A legenda tem poucas falas para conferir pelo áudio."; return o; }
                if (durMs < MIN_DURATION_MS) { o.kind = Outcome.SKIPPED; o.note = "vídeo curto ou duração desconhecida"; o.msg = "O vídeo é curto (ou a duração ainda é desconhecida) para conferir pelo áudio."; return o; }
                final boolean unlimited = maxBytes == NO_LIMIT;
                Thread estThread = null;
                if (unlimited) {
                    // o botão não espera a sonda de tamanho: a primeira captura começa já (a estimativa só alimenta o registro e a mensagem)
                    estThread = new Thread(() -> o.st.estBytes = estimateBytes(url, durMs, WIN_MS * N_WIN / 1000), "gf-audiosync-est");
                    estThread.start();
                } else {
                    o.st.estBytes = estimateBytes(url, durMs, WIN_MS * N_WIN / 1000);
                    if (o.st.estBytes < 0) log("tamanho do arquivo desconhecido (o servidor não diz): sem estimativa de leitura");
                    if (o.st.estBytes > maxBytes) {
                        o.kind = Outcome.SKIPPED;
                        o.note = "leitura estimada de " + (o.st.estBytes >> 20) + " MB passa do limite de " + (maxBytes >> 20) + " MB: só pelo botão";
                        o.msg = "Ficheiro muito pesado para analisar sozinho (≈ " + mb(o.st.estBytes) + " a ler). Toca em Sincronizar automaticamente para analisar.";
                        return o;
                    }
                }
                say(o.st.estBytes > 0 ? "A ouvir o filme… (≈ " + mb(o.st.estBytes) + " a ler)" : "A ouvir o filme…");
                AudioAligner.Params P = new AudioAligner.Params();
                // 3 janelas espalhadas pelo filme (o que mostra a deriva da escala) e, se as janelas confiáveis sugerem deriva sem prova ainda, até 2 extras.
                // Capturas em fila, uma janela por vez: capturar ao mesmo tempo (testado no emulador) fez o corte do libVLC perder a exatidão
                // (janelas de 92-98 s em vez de 90 s) e a análise recusou uma legenda que a captura em fila aceita; por isso não se faz em paralelo
                final int[] failedAt = {0};
                final boolean[] first = {true};
                long cw0 = System.nanoTime();
                Window[][] used = new Window[1][];
                Result r = AudioSyncSession.analyze(cues, durMs, DRIFT_WIN, WIN_MS, (st, ln, i, total) -> {
                    if (cap != null && cap.isCancelled()) throw new InterruptedException();
                    Window hit = cachedExact(st, ln);
                    if (hit != null) { o.st.windows++; return hit; }   // já ouvida (outra tentativa/legenda): sem captura nem VAD
                    if (!first[0]) Thread.sleep(300);
                    first[0] = false;
                    WinProgress wp = winProgress;
                    if (wp != null) { try { wp.on(i + 1, total); } catch (Throwable ignored) {} }
                    say(total > DRIFT_WIN && i >= DRIFT_WIN ? "A ouvir mais um trecho do filme (a legenda parece desviar)… " + (i + 1) + " de " + total : "A ouvir o filme… trecho " + (i + 1) + " de " + total);
                    Window w = captureWindow(url, st, ln, o);
                    if (w == null) { failedAt[0] = i + 1; return null; }
                    o.st.windows++;
                    cachePut(w);
                    return w;
                }, P, true, N_WIN, used);
                if (r == null) { return captureFailed(o, failedAt[0]); }
                o.st.captureWallMs = (System.nanoTime() - cw0) / 1_000_000;
                if (estThread != null) { estThread.join(1500); }
                o.windows = used[0];
                o.st.solveCpuMs = 0;
                o.st.solveMs = 0;
                o.result = r;
                o.cuts = r.cutsWarning;
                fill(o, r, nowMs, currentDelay, P);
                if (o.kind == Outcome.REFUSED && others != null) o.alt = scanOthers(others, durMs, nowMs, P, o);
                return o;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                o.kind = Outcome.CANCELLED; o.note = "interrompido";
                return o;
            } catch (Throwable t) {
                o.kind = Outcome.ERROR; o.note = "erro: " + t;
                return o;
            } finally {
                end(o, cpu0, wall0);
                busy = false;
                AudioCap.close();   // solta o processo de captura logo depois da análise: não fica ocupando memória
            }
        }
    }

    /** transforma o resultado do alinhador em decisão (a regra está em audiosync.Decision, a mesma da bancada): mexer só se aceito e se o atraso certo difere do atual por mais que a banda morta */
    static void fill(Outcome o, Result r, long nowMs, int currentDelay, AudioAligner.Params P) {
        applyDecision(o, Decision.of(r, nowMs, currentDelay, P));
    }

    static void applyDecision(Outcome o, Decision d) {
        o.note = d.note;
        o.msg = d.msg;
        o.kind = d.kind == Decision.FIX ? Outcome.FIX : d.kind == Decision.OK ? Outcome.OK : Outcome.REFUSED;
        o.scale = d.scale;
        o.offsetMs = d.offsetMs;
        o.targetDelay = d.targetDelay;
        o.drift = d.drift;
        o.pieces = d.pieces;
    }

    /**
     * Segunda tentativa sem recomeçar do zero: ouve mais trechos NOVOS (fora dos já em cache) e testa de novo TODAS as legendas (a ativa e as outras) contra
     * todas as janelas já ouvidas. Mesmas portas; a melhor legenda aceita (preferindo a ativa se ela passar) vira o resultado.
     * @param all todas as candidatas (a ativa incluída); activeId = id da ativa
     */
    Outcome runMore(int tok, String url, long durMs, long nowMs, int currentDelay, List<CandidateScan.Cand> all, int activeId, long deadlineMs) {
        synchronized (lock) {
            busy = true;
            Outcome o = new Outcome();
            long cpu0 = Debug.threadCpuTimeNanos(), wall0 = System.nanoTime();
            final long dl = SystemClock.uptimeMillis() + deadlineMs;
            NearPipe pipe = null;
            int myTid = Process.myTid();
            try {
                runTok = tok;
                if (hardCancelled()) return cancelledOut(o);
                tids.add(myTid);
                begin(o);
                if (durMs <= 0) { o.kind = Outcome.SKIPPED; o.note = "duração desconhecida"; return o; }
                if (durMs < MIN_DURATION_MS) { o.kind = Outcome.SKIPPED; o.note = "vídeo curto"; return o; }
                cacheKey(url, audioTrackId, durMs);
                say("A ouvir mais trechos do filme…");
                // trechos novos: onde TODAS as candidatas têm fala (a densidade média), longe do que já foi ouvido
                ArrayList<Cue> merged = new ArrayList<>();
                for (CandidateScan.Cand c : all) for (Cue q : c.cues) merged.add(q);
                Window[] have = cachedWindows();
                long[] starts = new long[have.length];
                for (int i = 0; i < have.length; i++) starts[i] = have[i].startMs;
                long[][] plan = AudioSyncSession.planFresh(merged.toArray(new Cue[0]), durMs, N_WIN, WIN_MS, starts);
                // o mesmo caminho da análise "near": porta de engasgo (pausa e repete), prazo total, captura numa fila e VAD noutra
                pipe = new NearPipe(url, o, dl);
                pipe.prefetch(plan);
                int i = 0;
                for (long[] p : plan) {
                    if (hardCancelled()) return cancelledOut(o);
                    i++;
                    say("A ouvir mais um trecho do filme… " + i + " de " + plan.length);
                    Window w = pipe.get(p[0], p[1]);
                    if (w == null) {
                        if (hardCancelled()) return cancelledOut(o);
                        if (SystemClock.uptimeMillis() >= dl) {
                            o.kind = Outcome.ERROR; o.note = "sem tempo: o prazo de " + deadlineMs / 1000 + " s acabou na janela " + i;
                            o.msg = "A rede está lenta para conferir a legenda.";
                            return o;
                        }
                        return captureFailed(o, i);
                    }
                    o.st.windows++;
                }
                AudioAligner.Params P = new AudioAligner.Params();
                ArrayList<CandidateScan.Row> rows = new ArrayList<>();
                Window[] ws = cachedWindows();
                for (CandidateScan.Cand c : all) {
                    if (hardCancelled()) return cancelledOut(o);
                    CandidateScan.Row r = CandidateScan.score(c, ws, durMs, nowMs, c.id == activeId ? currentDelay : 0, P);
                    rows.add(r);
                    log("segunda tentativa, legenda #" + c.id + (c.id == activeId ? " (ativa)" : "") + ": " + (r.decision == null ? "sem resultado" : r.decision.note) + " (" + r.ms + " ms)");
                    Thread.sleep(20);
                }
                o.windows = ws;
                CandidateScan.Row act = null;
                for (CandidateScan.Row r : rows) if (r.cand.id == activeId) act = r;
                CandidateScan.Row b = act != null && act.decision != null && act.decision.kind != Decision.REFUSED ? act : CandidateScan.best(rows);
                if (b == null) {
                    o.kind = Outcome.REFUSED;
                    o.result = act == null ? null : act.result;
                    o.note = "nenhuma das " + all.size() + " legendas PT passou nas portas com " + ws.length + " janelas";
                    o.msg = "Sem confiança: o áudio não confirma nenhuma das legendas.";
                    return o;
                }
                o.result = b.result;
                Outcome tmp = new Outcome();
                fill(tmp, b.result, nowMs, b.cand.id == activeId ? currentDelay : 0, P);
                o.kind = tmp.kind; o.note = tmp.note; o.msg = tmp.msg; o.scale = tmp.scale; o.offsetMs = tmp.offsetMs; o.targetDelay = tmp.targetDelay; o.drift = tmp.drift; o.pieces = tmp.pieces;
                if (b.cand.id != activeId) {
                    Alt a = new Alt();
                    a.id = b.cand.id; a.dec = b.decision; a.result = b.result; a.tested = rows.size();
                    o.alt = a;
                    o.kind = Outcome.REFUSED;   // para a ativa continua recusada; quem chama troca para a alternativa
                }
                return o;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                o.kind = Outcome.CANCELLED; o.note = "interrompido";
                return o;
            } catch (Throwable t) {
                o.kind = Outcome.ERROR; o.note = "erro: " + t;
                return o;
            } finally {
                if (pipe != null) pipe.close();
                tids.remove(myTid);
                end(o, cpu0, wall0);
                busy = false;
                gateClosed = false;
                closeCap();
            }
        }
    }


    // ------------------------------------------------------------ motor v2: 3 janelas perto, prazo, resultado parcial, VAD em paralelo com a captura seguinte

    /** pedido de cancelamento DEFINITIVO (tela, troca de legenda, botão): diferente da pausa por engasgo */
    private volatile boolean hardCancel;
    /** execução autorizada: quem arranca uma análise (thread da interface, {@link #prepare}) põe o seu token aqui; uma thread de trabalho ainda no prelúdio com outro token sai logo (um cancelamento nunca se perde) */
    private volatile int activeToken;
    private volatile int runTok;
    /** tids das threads de análise (registados quando as threads arrancam: setPriority não lê /proc na thread da interface) */
    private final java.util.Set<Integer> tids = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());
    /** teste de legendas: o núcleo não solta a captura partilhada com o player (AudioCap.close() é estático) enquanto o player está aberto */
    volatile boolean sharedCap;
    /** engasgo do filme: a captura em curso é interrompida e nenhuma outra começa até a porta abrir (a análise não se cancela: retoma) */
    private volatile boolean gateClosed, stallCut;
    /** prioridade das threads de análise (Process.THREAD_PRIORITY_*): BACKGROUND por omissão; a TV sobe um degrau enquanto não perde quadros */
    private volatile int prio = Process.THREAD_PRIORITY_BACKGROUND;
    /** decisão com 2 janelas: DESLIGADA até a bancada provar que não estraga legendas certas (item 12 da especificação) */
    static final boolean EARLY2 = false;
    static final long NEAR_GAP_MS = 300_000;
    /** janela cortada por prazo/engasgo só serve com pelo menos esta fração do áudio pedido */
    static final double MIN_PARTIAL = 0.40;
    /** tolerância do guarda de comprimento (ms): acima disto o excesso é registado e cortado do fim */
    static final long LEN_GUARD_MS = 150;

    /**
     * Chamado na thread da INTERFACE antes de entregar a análise à thread de trabalho: repõe as bandeiras de cancelamento e da porta e fixa o token desta execução.
     * (Antes isto era feito dentro do motor: um cancelamento que chegasse durante o prelúdio perdia-se.)
     */
    void prepare(int tok) {
        activeToken = tok;
        hardCancel = false;
        gateClosed = false;
        stallCut = false;
        resetCaps();
    }

    private void closeCap() { if (!sharedCap || !PlayerActivity.visible) AudioCap.close(); }

    /** o controlador (interface) diz que o filme engasgou (true) ou voltou a andar (false): interrompe SÓ a captura (o VAD em curso acaba e a janela fica válida) */
    void stall(boolean on) {
        gateClosed = on;
        if (on) { stallCut = true; AudioCap c = cap; if (c != null) c.cancelCapture(); }
    }

    void setPriority(int p) {
        if (p == prio) return;
        prio = p;
        AudioCap.setPrio(p);
        for (int tid : tids) { try { Process.setThreadPriority(tid, p); } catch (Throwable ignored) {} }
    }

    private boolean hardCancelled() { return hardCancel || runTok != activeToken || Thread.currentThread().isInterrupted(); }

    private void waitGate(long dl) throws InterruptedException {
        while (gateClosed && !hardCancelled() && SystemClock.uptimeMillis() < dl) Thread.sleep(300);
    }

    /**
     * captura crua de uma janela (sem VAD): null = falhou/cancelado/sem tempo. Interrompida por engasgo, espera a porta abrir e repete a janela (até 3 vezes).
     * Se a captura acaba CEDO por um motivo anormal (o libVLC parou, erro, ligação cortada: "o áudio veio curto (10 s de 90 s)"), pede o RESTO a partir de onde parou
     * e junta; se ainda ficar abaixo do mínimo útil, tenta a janela inteira com a configuração alternativa (ver CaptureFill).
     */
    private short[] captureRaw(String url, long st, long ln, Outcome o, long dl) throws Exception {
        CaptureFill.Fill f = CaptureFill.fill(st, ln, (s, l, cfg) -> capturePart(url, s, l, o, dl, cfg), MIN_PARTIAL, 3, () -> hardCancelled() || SystemClock.uptimeMillis() >= dl, expectedMs);
        if (f.notice) {
            noticeSeen = true; noticeMs = f.noticeMs; lastCapFail = f.fail;
            log("janela de " + st / 1000 + " s: " + f.fail + " [" + f.trail + "]: a fonte não serve (não é falha de captura), sem mais tentativas");
            return null;
        }
        if (f.parts > 1 || f.pcm == null) log("janela de " + st / 1000 + " s: " + f.parts + (f.parts == 1 ? " captura" : " capturas") + " [" + f.trail + "]" + (f.pcm == null ? " -> não serviu: " + f.fail : f.complete ? " -> completa" : " -> cortada (serve)"));
        if (f.pcm == null) {
            if (!f.fail.equals("cancelado") && !hardCancel) lastCapFail = f.fail.startsWith("o áudio veio curto") ? f.fail + " [" + f.trail + "]" : f.fail;
            return null;
        }
        o.st.capParts += f.parts - 1;
        return f.pcm;
    }

    /** UMA captura (com a porta de engasgo): o PCM que veio e porquê acabou; null = cancelado / sem tempo */
    private CaptureFill.Part capturePart(String url, long st, long ln, Outcome o, long dl, int cfg) throws Exception {
        File wav = new File(dir, "w" + st + ".wav");
        for (int tries = 0; tries < 4; tries++) {
            waitGate(dl);
            if (hardCancelled() || SystemClock.uptimeMillis() >= dl) return null;
            if (stallCut) { stallCut = false; AudioCap c0 = cap; if (c0 != null) c0.reset(); }
            AudioCap c = capAt(0);
            long left = Math.max(10_000, Math.min(420_000, dl - SystemClock.uptimeMillis()));
            long t0 = System.nanoTime();
            AudioCap.Out co = c.capture(url, st, ln, wav, left, audioTrackId, cfg);
            synchronized (o.st) {
                o.st.captureWallMs += (System.nanoTime() - t0) / 1_000_000;
                if (co.bytes > 0) o.st.realBytes += co.bytes;
            }
            if (stallCut && !hardCancel) { log("captura de " + st / 1000 + " s interrompida por engasgo do filme: espera e repete"); continue; }
            if (hardCancel) return null;
            CaptureFill.Part p = new CaptureFill.Part();
            p.end = co.end; p.wallS = co.wallS; p.bytes = co.bytes;
            if (!co.ok) { log("captura falhou em " + st / 1000 + " s: " + co.end); p.failed = true; return p; }
            try {
                short[] pcm = AudioCap.readWav(wav);
                double pcmS = pcm.length / 16000.0, wantS = ln / 1000.0;
                long excess = Math.round((pcmS - wantS) * 1000);
                log(String.format(Locale.ROOT, "captura %d s +%d s: %.2f s de PCM em %.2f s (%s) excesso_ms=%d leitura=%s%s", st / 1000, ln / 1000, pcmS, co.wallS, co.end, excess, co.bytes > 0 ? (co.bytes >> 20) + " MB" : "?", cfg >= 0 ? " cfg=" + cfg : ""));
                if (excess > LEN_GUARD_MS && !"tempo esgotado".equals(co.end)) {
                    // guarda de comprimento: mais áudio do que o pedido. O excesso fica do lado do FIM (o corte de início do libVLC é o exato; ver docs/legendas-v2-paridade.md)
                    int keep = (int) (16L * ln);
                    log("guarda de comprimento: excesso de " + excess + " ms cortado do fim da janela");
                    pcm = java.util.Arrays.copyOf(pcm, keep);
                }
                p.pcm = pcm;
                if (pcm.length < 16000L * ln / 1000 * 0.97) log("captura curta: " + pcm.length / 16000 + " s de " + ln / 1000 + " s (" + co.end + ")");
                return p;
            } finally { wav.delete(); }
        }
        return null;
    }

    private Window vadWindow(long st, short[] pcm, Outcome o) {
        Process.setThreadPriority(prio);
        long c0 = Debug.threadCpuTimeNanos(), w0 = System.nanoTime();
        float[] p;
        try { synchronized (vadLock) { p = vad().speechProb(pcm, pcm.length, 16000); } }
        catch (java.util.concurrent.CancellationException ce) { return null; }
        synchronized (o.st) {
            o.st.vadCpuMs += (Debug.threadCpuTimeNanos() - c0) / 1_000_000;
            o.st.vadMs += (System.nanoTime() - w0) / 1_000_000;
            o.st.vad = vad.name();
        }
        return new Window(st, p);
    }

    /** um valor que chega mais tarde (o CompletableFuture só existe a partir do Android 7) */
    private static final class Later<T> {
        private final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        private volatile T v;
        void complete(T x) { synchronized (this) { if (done.getCount() == 0) return; v = x; done.countDown(); } }
        T get(long n, TimeUnit u) throws InterruptedException, java.util.concurrent.TimeoutException { if (!done.await(n, u)) throw new java.util.concurrent.TimeoutException(); return v; }
    }

    /** captura numa fila e VAD noutra: o VAD da janela N corre enquanto a janela N+1 é capturada */
    private final class NearPipe {
        final String url; final Outcome o; final long dl;
        final ExecutorService capEx = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(() -> { int tid = Process.myTid(); tids.add(tid); try { Process.setThreadPriority(prio); r.run(); } finally { tids.remove(tid); } }, "gf-near-cap"); t.setPriority(Thread.MIN_PRIORITY); t.setDaemon(true); return t; });
        final ExecutorService vadEx = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(() -> { int tid = Process.myTid(); tids.add(tid); try { Process.setThreadPriority(prio); r.run(); } finally { tids.remove(tid); } }, "gf-near-vad"); t.setPriority(Thread.MIN_PRIORITY); t.setDaemon(true); return t; });
        final java.util.HashMap<String, Later<Window>> jobs = new java.util.HashMap<>();
        NearPipe(String url, Outcome o, long dl) { this.url = url; this.o = o; this.dl = dl; }

        synchronized Later<Window> job(long st, long ln) {
            String k = st + "/" + ln;
            Later<Window> f = jobs.get(k);
            if (f != null) return f;
            f = new Later<>();
            jobs.put(k, f);
            final Later<Window> cf = f;
            Window hit = cachedExact(st, ln);
            if (hit != null) { cf.complete(hit); return cf; }
            capEx.execute(() -> {
                try {
                    short[] pcm = captureRaw(url, st, ln, o, dl);
                    if (pcm == null) { cf.complete(null); return; }
                    vadEx.execute(() -> { try { Window w = vadWindow(st, pcm, o); if (w != null) cachePut(w); cf.complete(w); } catch (Throwable t) { cf.complete(null); } });   // VAD interrompido: sem janela e sem cache
                } catch (Throwable t) { cf.complete(null); }
            });
            return cf;
        }

        void prefetch(long[][] plan) { for (long[] p : plan) job(p[0], p[1]); }

        Window get(long st, long ln) throws Exception {
            Later<Window> f = job(st, ln);
            try { return f.get(Math.max(1000, dl - SystemClock.uptimeMillis() + 15_000), TimeUnit.MILLISECONDS); } catch (java.util.concurrent.TimeoutException e) { return null; }
        }

        void close() { capEx.shutdownNow(); vadEx.shutdownNow(); }
    }

    /**
     * Referência fiável (moviehash coincide): UMA janela perto da posição, sem bloquear nada. Só CONFIRMA: devolve OK se o alinhador aceita com essa janela e a
     * legenda está dentro da banda morta; qualquer outra coisa devolve REFUSED (quem chama segue para a análise normal, que reaproveita esta janela). Nunca move a legenda.
     */
    Outcome runConfirm(int tok, String url, String subText, long durMs, long posMs, int currentDelay, long deadlineMs) {
        synchronized (lock) {
            busy = true;
            Outcome o = new Outcome();
            long cpu0 = Debug.threadCpuTimeNanos(), wall0 = System.nanoTime();
            final long dl = SystemClock.uptimeMillis() + deadlineMs;
            NearPipe pipe = null;
            int myTid = Process.myTid();
            try {
                runTok = tok;
                if (hardCancelled()) { o.kind = Outcome.REFUSED; o.note = "cancelado antes de começar"; return o; }
                tids.add(myTid);
                begin(o);
                Process.setThreadPriority(prio);
                cacheKey(url, audioTrackId, durMs);
                Cue[] cues = subText == null ? new Cue[0] : Cue.parseSrt(subText);
                o.kind = Outcome.REFUSED;
                if (countSpeech(cues) < MIN_SPEECH_CUES || durMs < MIN_DURATION_MS) { o.note = "sem condições para confirmar"; return o; }
                long[][] plan = AudioSyncSession.planNear(cues, durMs, 3, WIN_MS, posMs, NEAR_GAP_MS);
                pipe = new NearPipe(url, o, dl);
                Window w = pipe.get(plan[0][0], plan[0][1]);
                if (w == null) { o.note = "confirmação: janela não veio"; return o; }
                o.st.windows = 1;
                AudioAligner.Params P = new AudioAligner.Params();
                AudioSyncSession ses = new AudioSyncSession(cues, durMs, P);
                ses.addWindow(w);
                Result r = ses.solve();
                o.windows = new Window[]{w};
                o.result = r;
                Outcome tmp = new Outcome();
                fill(tmp, r, posMs, currentDelay, P);
                if (tmp.kind == Outcome.OK && r.accepted && AudioAligner.confirmOk(r, P)) { o.kind = Outcome.OK; o.note = "confirmada por 1 janela: " + tmp.note; o.offsetMs = tmp.offsetMs; o.scale = 1.0; }
                else o.note = "1 janela não bastou para confirmar (" + tmp.note + String.format(java.util.Locale.ROOT, ", ncc %.2f", r.nccMean) + ")";
                return o;
            } catch (Throwable t) {
                o.kind = Outcome.REFUSED; o.note = "confirmação: " + t;
                return o;
            } finally {
                if (pipe != null) pipe.close();
                tids.remove(myTid);
                end(o, cpu0, wall0);
                busy = false;
                gateClosed = false;
                closeCap();
            }
        }
    }

    /**
     * Análise v2 do automático: 3 janelas perto da posição (planNear), decisão ao fim delas (mesmas portas), janelas longe só se não aceitar, prazo total
     * (deadlineMs) com resultado parcial (>= 2 janelas), captura em fila e VAD em paralelo. Nunca depende de o filme estar parado.
     */
    Outcome runNear(int tok, String url, String subText, long durMs, long posMs, int currentDelay, long deadlineMs, List<CandidateScan.Cand> others) {
        return runNear(tok, url, subText, durMs, posMs, currentDelay, deadlineMs, others, null);
    }

    /** v4/T1-T2: chamado na thread da análise com o resultado que já se pode mostrar (a auditoria corre depois); a Outcome final volta marcada earlyDelivered/auditSame */
    interface EarlyHook { void on(Outcome early); }

    /**
     * @param earlyHook v4/T1-T2 (null = como no v3: um só resultado, no fim): recebe, logo que a etapa 1 decide (já certa, ou correção pequena), o resultado a mostrar já; a janela tardia e a
     *                  3.ª janela correm depois como auditoria e a Outcome devolvida é a final (earlyDelivered; auditSame = a auditoria confirmou o que já se mostrou)
     */
    Outcome runNear(int tok, String url, String subText, long durMs, long posMs, int currentDelay, long deadlineMs, List<CandidateScan.Cand> others, EarlyHook earlyHook) {
        return runNear(tok, url, subText, durMs, posMs, currentDelay, deadlineMs, others, earlyHook, false);
    }

    /**
     * @param skipFar v4 passo 3 / X1: a legenda já foi validada por texto contra a legenda EMBUTIDA do ficheiro (PathPolicy.skipFarWindows): só a etapa 1 e a janela tardia; a etapa 2 (janelas longe, troços)
     *                só corre se a etapa 1 mostrar estrutura por provar (deriva, cortes, janela tardia a contradizer)
     */
    Outcome runNear(int tok, String url, String subText, long durMs, long posMs, int currentDelay, long deadlineMs, List<CandidateScan.Cand> others, EarlyHook earlyHook, boolean skipFar) {
        synchronized (lock) {
            busy = true;
            Outcome o = new Outcome();
            long cpu0 = Debug.threadCpuTimeNanos(), wall0 = System.nanoTime();
            final long dl = SystemClock.uptimeMillis() + deadlineMs;
            NearPipe pipe = null;
            int myTid = Process.myTid();
            try {
                runTok = tok;
                if (hardCancelled()) return cancelledOut(o);   // cancelado (ou substituído por outra execução) durante o prelúdio
                tids.add(myTid);
                begin(o);
                Process.setThreadPriority(prio);
                cacheKey(url, audioTrackId, durMs);
                Cue[] cues = subText == null ? new Cue[0] : Cue.parseSrt(subText);
                if (countSpeech(cues) < MIN_SPEECH_CUES) { o.kind = Outcome.REFUSED; o.note = "poucas falas na legenda"; o.msg = "A legenda tem poucas falas para conferir pelo áudio."; return o; }
                if (durMs <= 0) { o.kind = Outcome.SKIPPED; o.note = "duração desconhecida"; o.msg = "A duração do filme ainda não é conhecida."; return o; }
                if (durMs < MIN_DURATION_MS) { o.kind = Outcome.SKIPPED; o.note = "vídeo curto"; o.msg = "O vídeo é curto demais para conferir pelo áudio."; return o; }
                say("A acertar legendas…");
                final AudioAligner.Params P = new AudioAligner.Params();
                P.posMs = posMs;   // v4/A3: os trechos já vistos (atrás da posição) não exigem prova
                P.farWindows = !skipFar;   // v4 passo 3 / X1
                pipe = new NearPipe(url, o, dl);
                final NearPipe pp = pipe;
                Window[][] used = new Window[1][];
                AudioSyncSession.NearStats ns = new AudioSyncSession.NearStats();
                final Decision[] earlyDec = new Decision[1];
                AudioSyncSession.Early ec = earlyHook == null ? null : (er, n, two) -> {
                    Decision d = Decision.early(er, posMs, currentDelay, P, two);
                    if (d == null) return;   // nada seguro para mostrar já: espera pelo resultado final
                    earlyDec[0] = d;
                    Outcome eo = new Outcome();
                    applyDecision(eo, d);
                    eo.result = er;
                    eo.estErrMs = d.estErrMs;
                    eo.earlyDelivered = true;
                    eo.st.windows = n;
                    eo.note = "[cedo, com " + n + " janelas" + (two ? ", já certa" : "") + "] " + d.note;
                    log("resultado cedo (" + n + " janelas): " + d.note + " (a auditoria corre a seguir)");
                    try { earlyHook.on(eo); } catch (Throwable t) { log("resultado cedo: " + t); }
                };
                long cw0 = System.nanoTime();
                Result r = AudioSyncSession.analyzeNear(cues, durMs, WIN_MS, posMs, NEAR_GAP_MS, (st, ln, i, total) -> {
                    WinProgress wp = winProgress;
                    if (wp != null) { try { wp.on(i + 1, total); } catch (Throwable ignored) {} }
                    if (maxWindows > 0 && o.st.windows >= maxWindows) return null;
                    Window w = pp.get(st, ln);
                    if (w != null) o.st.windows++;
                    return w;
                }, P, () -> hardCancelled() || SystemClock.uptimeMillis() >= dl, pipe::prefetch, EARLY2, ec, used, ns);
                o.st.captureWallMs = (System.nanoTime() - cw0) / 1_000_000;
                log("análise v2: planeadas=" + ns.planned + " falhadas=" + ns.failed + " resoluções=" + ns.solves + " etapa1_aceite=" + ns.stage1Accepted + " prazo=" + ns.stoppedEarly + " janelas=" + (used[0] == null ? 0 : used[0].length)
                        + (skipFar ? " etapa2=só-se-houver-estrutura" : "") + (ns.futile ? " inútil-às=" + ns.futileWins : "") + (ns.farFailed > 0 ? " longe-falhadas=" + ns.farFailed : ""));
                if (hardCancelled()) { o.kind = Outcome.CANCELLED; o.note = "cancelado"; return o; }
                if (r == null) {
                    o.kind = Outcome.ERROR;
                    o.note = ns.stoppedEarly ? "sem tempo: menos de 2 janelas dentro do prazo de " + deadlineMs / 1000 + " s" : "captura falhou: " + lastCapFail;
                    o.msg = ns.stoppedEarly ? "A rede está lenta para conferir a legenda." : "Não consegui ouvir o áudio do filme (" + lastCapFail + ").";
                    if (noticeSeen) markUnavailable(o);
                    return o;
                }
                o.windows = used[0];
                o.near = ns;
                o.result = r;
                o.cuts = r.cutsWarning;
                if (others != null && !others.isEmpty()) { AudioCap c9 = cap; if (c9 != null && !hardCancel) c9.reset(); }
                // o que se faz com o resultado (v3): recusada ou suspeita -> as outras legendas PT contra as janelas JÁ ouvidas; suspeita -> janela extra mais tarde no filme
                final NearPipe pf = pipe;
                final long tNow = System.nanoTime();
                NearFlow.Out nf = NearFlow.finish(cues, r, durMs, posMs, currentDelay, P, cachedWindows(), others, WIN_MS, 3L * NEAR_GAP_MS + WIN_MS,
                        (st, ln) -> {
                            if (hardCancelled() || SystemClock.uptimeMillis() >= dl) return null;
                            Window w = pf.get(st, ln);
                            if (w != null) { synchronized (o.st) { o.st.windows++; } }
                            return w;
                        },
                        () -> hardCancelled() || SystemClock.uptimeMillis() >= dl + 60_000);
                o.flow = nf;
                o.windows = cachedWindows();
                if (earlyDec[0] != null) { o.earlyDelivered = true; o.auditSame = nf.altId < 0 && Decision.same(earlyDec[0], nf.dec); log("auditoria: " + (o.auditSame ? "confirma o resultado que já se mostrou" : "REVÊ o resultado que já se mostrou")); }
                applyDecision(o, nf.altId >= 0 ? nf.activeDec : nf.dec);
                o.estErrMs = nf.dec.estErrMs;
                if (nf.altId >= 0) {
                    // a ativa fica recusada (ou rebaixada) e quem chama troca para a outra, já confirmada pelas janelas ouvidas
                    Alt a = new Alt();
                    a.id = nf.altId; a.dec = nf.dec; a.result = nf.result; a.tested = nf.tried; a.scanMs = nf.scanMs;
                    o.alt = a;
                    o.kind = Outcome.REFUSED;
                }
                if (!nf.note.isEmpty()) { o.note = o.note + " | " + nf.note; log(nf.note); }
                if (nf.tried > 0) log("outras legendas: " + nf.tried + " de " + nf.triedOf + " testadas em " + nf.scanMs + " ms sobre " + cachedWindows().length + " janelas já ouvidas; escolhida=" + (nf.altId >= 0 ? "#" + nf.altId : "nenhuma"));
                return o;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                o.kind = Outcome.CANCELLED; o.note = "interrompido";
                return o;
            } catch (Throwable t) {
                o.kind = Outcome.ERROR; o.note = "erro: " + t;
                return o;
            } finally {
                if (pipe != null) pipe.close();
                tids.remove(myTid);
                end(o, cpu0, wall0);
                busy = false;
                gateClosed = false;
                closeCap();
            }
        }
    }

    /** uma legenda para o v5: índice no conjunto de candidatas do app (-1 = referência de outro idioma), texto, se é PT (pode ser mostrada) e a variante PT-PT/PT-BR */
    static final class V5Sub {
        final int poolIdx; final String id; final String text; final boolean pt; final int variant;
        /** já lidas (a bancada de testes do app tem as falas e não o texto); null = ler de text */
        final Cue[] cues;
        /** termos de release em comum com o nome do ficheiro (só desempata) */
        int rel;
        V5Sub(int poolIdx, String id, String text, boolean pt, int variant) { this.poolIdx = poolIdx; this.id = id; this.text = text; this.pt = pt; this.variant = variant; this.cues = null; }
        V5Sub(int poolIdx, String id, Cue[] cues, boolean pt, int variant) { this.poolIdx = poolIdx; this.id = id; this.text = null; this.pt = pt; this.variant = variant; this.cues = cues; }
    }

    /** o consenso corre no máximo com este número de legendas (CPU da Fire TV): a ativa, as outras PT e depois as referências */
    static final int V5_MAX_SUBS = 8;
    /** limite de leitura (bytes) das janelas curtas EXTRA; 0 = sem limite */
    static volatile long v5ExtraBudget = 256L << 20;

    /**
     * Legendas v5 (F3): consenso por tempos entre todas as legendas (a ativa, as outras PT, as referências), arbitragem pelo áudio com janelas 3 de 90 s perto da posição e,
     * se faltar prova, até 6 janelas curtas (12 s) longe delas (V5Flow). O resultado vem no mesmo Outcome do v4 (a ativa pode ser trocada por outra do grupo: Outcome.alt).
     * Sem grupo (poucas falas) devolve Outcome.v5Fallback para quem chama usar o v4. Corre em segundo plano; nunca mexe no player.
     * @param actPos posição da legenda ativa em {@code in}
     */
    Outcome runV5(int tok, String url, List<V5Sub> inAll, int actPos, long durMs, long posMs, int currentDelay, long deadlineMs) {
        synchronized (lock) {
            busy = true;
            Outcome o = new Outcome();
            long cpu0 = Debug.threadCpuTimeNanos(), wall0 = System.nanoTime();
            final long dl = SystemClock.uptimeMillis() + deadlineMs;
            NearPipe pipe = null;
            int myTid = Process.myTid();
            try {
                runTok = tok;
                if (hardCancelled()) return cancelledOut(o);
                tids.add(myTid);
                begin(o);
                Process.setThreadPriority(prio);
                cacheKey(url, audioTrackId, durMs);
                if (durMs <= 0) { o.kind = Outcome.SKIPPED; o.note = "duração desconhecida"; o.msg = "A duração do filme ainda não é conhecida."; return o; }
                if (durMs < MIN_DURATION_MS) { o.kind = Outcome.SKIPPED; o.note = "vídeo curto"; o.msg = "O vídeo é curto demais para conferir pelo áudio."; return o; }
                // no máximo V5_MAX_SUBS: a ativa primeiro, depois as PT, depois as referências
                ArrayList<V5Sub> in = new ArrayList<>();
                in.add(inAll.get(actPos));
                for (int i = 0; i < inAll.size(); i++) if (i != actPos && inAll.get(i).pt && in.size() < V5_MAX_SUBS) in.add(inAll.get(i));
                for (int i = 0; i < inAll.size(); i++) if (i != actPos && !inAll.get(i).pt && in.size() < V5_MAX_SUBS) in.add(inAll.get(i));
                ArrayList<V5Flow.SubIn> subs = new ArrayList<>();
                ArrayList<V5Sub> kept = new ArrayList<>();
                for (V5Sub x : in) {
                    Cue[] cs;
                    try { cs = x.cues != null ? x.cues : x.text == null ? new Cue[0] : Cue.parseSrt(x.text); } catch (Throwable t) { continue; }
                    if (x == in.get(0) && countSpeech(cs) < MIN_SPEECH_CUES) { o.kind = Outcome.REFUSED; o.note = "poucas falas na legenda"; o.msg = "A legenda tem poucas falas para conferir pelo áudio."; return o; }
                    subs.add(new V5Flow.SubIn(x.id, cs, x.pt, x.variant, x.rel));
                    kept.add(x);
                }
                say("A acertar legendas…");
                final AudioAligner.Params AP = new AudioAligner.Params();
                AP.posMs = posMs;
                final Arbiter.Params AB = new Arbiter.Params();
                final Consensus.Params CP = new Consensus.Params();
                long len = v5ExtraBudget > 0 ? contentLength(url) : -1;
                if (len > 0) { AB.bytesPerSec = len / (durMs / 1000.0); AB.byteBudget = v5ExtraBudget; }
                pipe = new NearPipe(url, o, dl);
                final NearPipe pp = pipe;
                long[][] near = AudioSyncSession.planNear(subs.get(0).cues, durMs, 3, WIN_MS, posMs, NEAR_GAP_MS);
                pp.prefetch(near);   // as 3 janelas perto da posição começam já (o consenso corre enquanto elas chegam)
                final int[] done = {0};
                V5Flow.Grab grab = (st, ln) -> {
                    if (hardCancelled() || SystemClock.uptimeMillis() >= dl) return null;
                    WinProgress wp = winProgress;
                    if (wp != null) { try { wp.on(done[0] + 1, 3 + AB.extraWins); } catch (Throwable ignored) {} }
                    if (maxWindows > 0 && o.st.windows >= maxWindows) return null;
                    Window w = pp.get(st, ln);
                    if (w != null) { o.st.windows++; done[0]++; }
                    return w;
                };
                long cw0 = System.nanoTime(), cpuFio0 = Debug.threadCpuTimeNanos();
                V5Flow.Out out = V5Flow.run(subs.toArray(new V5Flow.SubIn[0]), 0, durMs, posMs, WIN_MS, grab, AP, AB, CP, posMs);
                o.st.captureWallMs = (System.nanoTime() - cw0) / 1_000_000;
                o.st.solveCpuMs = (out.consensusNs + out.arbiterNs) / 1_000_000;
                o.v5 = out;
                o.v5Subs = subs.toArray(new V5Flow.SubIn[0]);
                o.v5Kept = kept;
                o.v5Line = V5Flow.summary(out);
                o.v5State = out.verdict == null ? -1 : out.verdict.state;
                o.v5Phases = out.phases() + " cpu_fio_motor_ms=" + (Debug.threadCpuTimeNanos() - cpuFio0) / 1_000_000 + " vad_wall_ms=" + o.st.vadMs + " vad_cpu_ms=" + o.st.vadCpuMs;
                log("v5: " + o.v5Line + " consenso_ms=" + out.consensusNs / 1_000_000 + " arbitro_ms=" + out.arbiterNs / 1_000_000 + " | " + o.v5Phases);
                if (hardCancelled()) { o.kind = Outcome.CANCELLED; o.note = "cancelado"; return o; }
                o.windows = cachedWindows();
                if (out.noGroup) { o.v5Fallback = true; o.kind = Outcome.REFUSED; o.note = out.note + " | " + o.v5Line; return o; }
                V5Flow.adjustToDelay(out, currentDelay, AB.noCorrTolMs);
                Decision d = out.dec;
                if (out.verdict != null && out.windows < 2 && out.verdict.state == Arbiter.NEED_MORE && grabFailed(o, done[0])) {
                    o.kind = Outcome.ERROR; o.note = "captura falhou: " + lastCapFail + " | " + o.v5Line;
                    o.msg = "Não consegui ouvir o áudio do filme (" + lastCapFail + ").";
                    if (noticeSeen) markUnavailable(o);
                    return o;
                }
                if (out.chosen >= 0 && out.chosen != 0 && (d.kind == Decision.FIX || d.kind == Decision.OK)) {
                    // outra legenda PT do grupo é a que o áudio confirma: a ativa fica recusada e quem chama troca para a outra
                    Alt a = new Alt();
                    a.id = kept.get(out.chosen).poolIdx; a.dec = d; a.result = null; a.tested = kept.size(); a.scanMs = (out.consensusNs + out.arbiterNs) / 1_000_000;
                    o.alt = a;
                    o.kind = Outcome.REFUSED;
                    o.note = d.note + " | " + o.v5Line;
                    o.msg = "Sem confiança: o áudio não confirma esta legenda.";
                    return o;
                }
                applyDecision(o, d);
                o.note = d.note + " | " + o.v5Line;
                o.cuts = out.verdict != null && out.verdict.state == Arbiter.SEGMENT_MISMATCH;
                return o;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                o.kind = Outcome.CANCELLED; o.note = "interrompido";
                return o;
            } catch (Throwable t) {
                o.kind = Outcome.ERROR; o.note = "erro: " + t;
                return o;
            } finally {
                if (pipe != null) pipe.close();
                tids.remove(myTid);
                end(o, cpu0, wall0);
                busy = false;
                gateClosed = false;
                closeCap();
            }
        }
    }

    // ---- modo verdade do teste de legendas (SubTestMeasure.truth): só LÊ janelas, com a mesma captura e o mesmo VAD do produto (NearPipe). Não decide nada nem toca no resto do motor.
    interface TruthSink {
        /** antes de ler a janela i de n: false = parar (cancelado ou limite de dados); pode esperar (pausa) */
        boolean before(int i, int n) throws InterruptedException;
        /** depois de ler: w = a janela (null = a captura falhou) */
        void after(int i, int n, Window w);
    }

    /** lê as janelas do plano ({início, duração} em ms) uma a uma, a seguinte já em captura enquanto a atual acaba; o.kind = OK se correu até ao fim ou ao pedido de parar */
    Outcome truthWindows(int tok, String url, long durMs, long[][] plan, TruthSink sink) {
        synchronized (lock) {
            busy = true;
            Outcome o = new Outcome();
            long cpu0 = Debug.threadCpuTimeNanos(), wall0 = System.nanoTime();
            final long dl = SystemClock.uptimeMillis() + 6L * 3600_000L;   // o prazo de cada captura é o do AudioCap (420 s); as pausas do teste não contam
            NearPipe pipe = null;
            int myTid = Process.myTid();
            try {
                runTok = tok;
                if (hardCancelled()) return cancelledOut(o);
                tids.add(myTid);
                begin(o);
                Process.setThreadPriority(prio);
                cacheKey(url, audioTrackId, durMs);
                pipe = new NearPipe(url, o, dl);
                for (int i = 0; i < plan.length; i++) {
                    if (hardCancelled()) { o.kind = Outcome.CANCELLED; o.note = "cancelado"; return o; }
                    if (!sink.before(i, plan.length)) break;
                    pipe.job(plan[i][0], plan[i][1]);
                    if (i + 1 < plan.length) pipe.job(plan[i + 1][0], plan[i + 1][1]);
                    Window w = pipe.get(plan[i][0], plan[i][1]);
                    if (w != null) o.st.windows++;
                    sink.after(i, plan.length, w);
                }
                o.kind = Outcome.OK;
                return o;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                o.kind = Outcome.CANCELLED; o.note = "interrompido";
                return o;
            } catch (Throwable t) {
                o.kind = Outcome.ERROR; o.note = "erro: " + t;
                return o;
            } finally {
                if (pipe != null) pipe.close();
                tids.remove(myTid);
                end(o, cpu0, wall0);
                busy = false;
                gateClosed = false;
                closeCap();
            }
        }
    }

    /**
     * O caminho completo do produto: v5; sem grupo, o v4 como até aqui; v5 em NEED_MORE (nunca REJECT/SEGMENT_MISMATCH/APPLY) e o v4 propõe uma correção global que é a melhor ou a
     * segunda hipótese do árbitro: vale a do v4 (as janelas já ouvidas vêm da cache). Em qualquer outro caso o v5 decide sozinho.
     */
    Outcome runAuto(int tok, String url, List<V5Sub> in, int actPos, String activeText, long durMs, long posMs, int currentDelay, long deadlineMs, List<CandidateScan.Cand> others, EarlyHook earlyHook, boolean skipFar) {
        Outcome o = runV5(tok, url, in, actPos, durMs, posMs, currentDelay, deadlineMs);
        if (o.v5Fallback) {
            log("v5: sem grupo de consenso: caminho v4");
            Outcome o4 = runNear(tok, url, activeText, durMs, posMs, currentDelay, deadlineMs, others, earlyHook, skipFar);
            o4.v5Line = o.v5Line + " (v4)";
            return o4;
        }
        if (o.kind == Outcome.REFUSED && o.v5State == Arbiter.NEED_MORE && o.alt == null && !hardCancelled()) {
            Outcome o4 = runNear(tok, url, activeText, durMs, posMs, currentDelay, deadlineMs, null, null, skipFar);
            if (o4.kind == Outcome.FIX && o4.pieces == null && o4.alt == null && V5Flow.v4Agrees(o.v5, o.v5Subs, 0, o4.scale, o4.offsetMs, 700)) {
                o4.v5 = o.v5; o4.v5Line = o.v5Line; o4.v5State = o.v5State; o4.v4Counted = true;
                o4.note = "v4 confirmado por uma das duas melhores hipóteses do v5 | " + o4.note + " | " + o.v5Line;
                log("v5 NEED_MORE + v4 coincide com a melhor/segunda hipótese: vale o v4");
                return o4;
            }
            log("v5 NEED_MORE e o v4 " + (o4.kind == Outcome.FIX ? "propõe outra coisa" : "não propõe nada") + ": sem alteração");
        }
        return o;
    }

    private boolean grabFailed(Outcome o, int got) { return got < 2 && lastCapFail != null && !lastCapFail.isEmpty(); }

    /**
     * Corpo do relatório anônimo ANALISE (vai para o ntfy como o CrashReporter): só números do motor. Sem título, sem endereço, sem nome de arquivo.
     * @param durMs duração do conteúdo; o resto (decisão final, atrasos manuais) vem de quem decide, em extra
     */
    static String reportBody(Outcome o, long durMs, String extra) {
        StringBuilder b = new StringBuilder();
        Result r = o.result;
        b.append("duracao_s=").append(durMs / 1000).append(" janelas=").append(o.windows == null ? 0 : o.windows.length).append(" rodadas=").append(r == null ? 0 : r.rounds)
                .append(" vad=").append(o.st.vad).append(" motor=").append(VERSION).append('\n');
        if (r != null && r.wins != null) {
            for (int i = 0; i < r.wins.length; i++) {
                Result.Win w = r.wins[i];
                b.append(String.format(Locale.ROOT, "j%d inicio_s=%d centro_s=%d atraso_ms=%.0f ncc=%.2f segundo=%.2f z=%.1f confiavel=%d%n", i + 1, w.startMs / 1000, Math.round(w.centerMs / 1000), w.delayMs, w.ncc, w.second, w.z, w.confident ? 1 : 0));
            }
            b.append(String.format(Locale.ROOT, "ajuste escala=%.6f deslocamento_ms=%.0f inclinacao=%.6f residuo_ms=%.0f residuo_sem_escala_ms=%.0f deriva_janelas_ms=%.0f deriva_filme_ms=%.0f confiaveis=%d deriva_provada=%d%n",
                    r.scale, r.rawOffsetMs, r.driftSlope, r.driftResMs, r.unitResMs, r.driftMeasMs, r.driftContentMs, r.driftConfident, r.driftScale ? 1 : 0));
            b.append(String.format(Locale.ROOT, "motor aceita=%d inSync=%d z=%.1f margem=%.2f ncc=%.2f janelas_concordam=%d/%d desvio_max_ms=%.0f escala_conhecida=%d suspeita_deriva=%d cortes=%d plano_b=%d consenso=%d%n",
                    r.accepted ? 1 : 0, r.inSync ? 1 : 0, r.z, r.margin, r.nccMean, r.winsAgree, r.winsValid, r.winMaxDev, r.scaleKnown ? 1 : 0, r.driftSuspect ? 1 : 0, r.cutsWarning ? 1 : 0, r.planB ? 1 : 0, r.winConsensus ? 1 : 0));
            b.append("motivo=").append(r.reason == null ? "" : r.reason.trim()).append(" | ").append(r.driftNote).append('\n');
        }
        if (!o.v5Line.isEmpty()) b.append(o.v5Line).append('\n');
        if (!o.v5Phases.isEmpty()) b.append(o.v5Phases).append('\n');
        b.append("resultado=").append(o.kind == Outcome.FIX ? "corrigir" : o.kind == Outcome.OK ? "ja_certa" : o.kind == Outcome.REFUSED ? "sem_confianca" : o.kind == Outcome.ERROR ? "erro" : o.kind == Outcome.CANCELLED ? "cancelado" : "pulado")
                .append(" nota=").append(o.note).append('\n');
        b.append(String.format(Locale.ROOT, "tempos captura_ms=%d vad_ms=%d total_ms=%d leitura_mb=%d%n", o.st.captureWallMs, o.st.vadMs, o.st.totalWallMs, o.st.realBytes >> 20));
        if (extra != null && !extra.isEmpty()) b.append(extra);
        return b.toString();
    }

    // ------------------------------------------------------------ reverificação

    static final class Check {
        Recheck.Out out;
        Window window;
        /** o modelo atual explica o áudio desta janela */
        boolean explained;
        int kind = Outcome.ERROR;
        String note = "";
        long tookMs, cpuMs;
        /** CHANGE confirmado por uma sessão completa (3 janelas em volta da posição) com as mesmas portas */
        Outcome confirm;
    }

    /**
     * Reverificação (monitor): captura 90 s a partir da posição atual e chama Recheck. Nunca muda nada sozinha; devolve o veredito.
     * @param model (scale, offsetMs) em uso;  failing = janelas recentes que o modelo não explicava (até 2)
     */
    Check recheck(String url, String subText, long durMs, long posMs, double scale, double offsetMs, Recheck.Out prev, List<Window> failing, long maxBytes) {
        return recheck(url, subText, durMs, posMs, posMs, scale, offsetMs, prev, failing, maxBytes);
    }

    /** captura em captureMs; applyMs = a posição de reprodução de que se parte para "a próxima pausa entre falas" (a verificação a meio captura 2 janelas seguidas e aplica a partir da 1.ª) */
    Check recheck(String url, String subText, long durMs, long captureMs, long applyMs, double scale, double offsetMs, Recheck.Out prev, List<Window> failing, long maxBytes) {
        final long posMs = captureMs;
        synchronized (lock) {
            busy = true;
            Check ck = new Check();
            Outcome tmp = new Outcome();
            long cpu0 = Debug.threadCpuTimeNanos(), wall0 = System.nanoTime();
            try {
                resetCaps();
                begin(tmp);
                Cue[] cues = Cue.parseSrt(subText);
                if (countSpeech(cues) < MIN_SPEECH_CUES || durMs < MIN_DURATION_MS) { ck.kind = Outcome.SKIPPED; ck.note = "sem condições"; return ck; }
                tmp.st.estBytes = estimateBytes(url, durMs, WIN_MS / 1000);
                if (maxBytes != NO_LIMIT && tmp.st.estBytes > maxBytes) {
                    ck.kind = Outcome.SKIPPED;
                    ck.note = "cada janela leria ≈ " + mb(tmp.st.estBytes) + ", acima do limite de " + mb(maxBytes) + ": não reverifico";
                    return ck;
                }
                long st = Math.max(0, Math.min(posMs, durMs - WIN_MS)) / 10 * 10;
                Window w = captureWindow(url, st, WIN_MS, tmp);
                if (w == null) { ck.kind = Outcome.ERROR; ck.note = "captura falhou: " + lastCapFail; return ck; }
                ck.window = w;
                Result cur = new Result();
                cur.accepted = true;
                cur.scale = scale;
                cur.offsetMs = offsetMs;
                Window[] wins = new Window[1 + failing.size()];
                wins[0] = w;
                for (int i = 0; i < failing.size(); i++) wins[1 + i] = failing.get(i);
                Recheck.Out ro = Recheck.check(cues, wins, cur, applyMs, durMs, false, prev, new AudioAligner.Params(), new Recheck.Params());
                ck.out = ro;
                ck.explained = ro.verdict == Recheck.Verdict.KEEP && "ok".equals(ro.reason);
                ck.kind = Outcome.OK;
                ck.note = ro.verdict + " (" + ro.reason + ") ncc=" + String.format(Locale.ROOT, "%.2f", ro.nccAtCurrent) + " z=" + String.format(Locale.ROOT, "%.1f", ro.z) + " análise=" + ro.tookMs + " ms";
                return ck;
            } catch (Throwable t) {
                ck.kind = Outcome.ERROR; ck.note = "erro: " + t;
                return ck;
            } finally {
                end(tmp, cpu0, wall0);
                ck.tookMs = tmp.st.totalWallMs;
                ck.cpuMs = tmp.st.totalCpuMs;
                tmp.st.windows = ck.window == null ? 0 : 1;
                log("reverificação: " + tmp.st.summary());
                busy = false;
                AudioCap.close();
            }
        }
    }

    /**
     * Um CHANGE da reverificação só vale depois de uma sessão completa em volta da posição com as mesmas portas do alinhamento inicial:
     * a janela já capturada + 2 à frente. Devolve o resultado (kind FIX/OK/REFUSED...).
     */
    Outcome confirmChange(String url, String subText, long durMs, long posMs, double scale, double offsetMs, Window have) {
        synchronized (lock) {
            busy = true;
            Outcome o = new Outcome();
            long cpu0 = Debug.threadCpuTimeNanos(), wall0 = System.nanoTime();
            try {
                resetCaps();
                begin(o);
                Cue[] cues = Cue.parseSrt(subText);
                AudioAligner.Params P = new AudioAligner.Params();
                AudioSyncSession ses = new AudioSyncSession(cues, durMs, P);
                ses.addWindow(have);
                o.st.windows = 1;
                long[] starts = {have.startMs + 150_000, have.startMs + 300_000};
                for (long s0 : starts) {
                    long s = Math.min(s0, durMs - WIN_MS) / 10 * 10;
                    if (s < have.startMs + 100_000) s = Math.max(0, have.startMs - (s0 - have.startMs)) / 10 * 10;
                    if (cap != null && cap.isCancelled()) { o.kind = Outcome.CANCELLED; return o; }
                    Window w = captureWindow(url, s, WIN_MS, o);
                    if (w == null) { o.kind = Outcome.ERROR; o.note = "captura falhou"; return o; }
                    ses.addWindow(w);
                    o.st.windows++;
                    Thread.sleep(1000);
                }
                Result r = ses.solve();
                o.result = r;
                // o modelo atual, em tempo de legenda, na posição: o atraso certo agora vem do novo deslocamento
                fill(o, r, posMs, (int) Math.round((scale - 1.0) * ((posMs - offsetMs) / scale) + offsetMs), P);
                if (o.kind == Outcome.FIX && o.pieces != null) { o.kind = Outcome.REFUSED; o.pieces = null; }   // a reverificação nunca aplica por partes
                return o;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                o.kind = Outcome.CANCELLED;
                return o;
            } catch (Throwable t) {
                o.kind = Outcome.ERROR; o.note = "erro: " + t;
                return o;
            } finally {
                end(o, cpu0, wall0);
                log("confirmação do reajuste: " + o.st.summary());
                busy = false;
                AudioCap.close();
            }
        }
    }
}
