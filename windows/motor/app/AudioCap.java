package io.github.gabrielxyz404.gabiflix;

import android.content.Context;
import io.github.gabrielxyz404.gabiflix.audiosync.JavaSileroVad;
import java.io.*;
import java.nio.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** A captura de áudio no Windows: quem a faz é o C# (segunda instância do libVLC, para um WAV temporário); aqui pede-se e espera-se. O Silero (Java puro) corre neste processo. */
final class AudioCap {
    static final class Out {
        boolean ok, crashed;
        String end = "?", track = "?";
        double wallS, pcmS;
        long bytes = -1;
    }
    static final int BY_ORDER = -100;
    static volatile String testHook;
    /** os pesos do Silero, ao lado do motor.jar */
    static volatile File pesos;

    private static final class Pedido { final Out out = new Out(); final CountDownLatch fim = new CountDownLatch(1); }
    private static final ConcurrentHashMap<Integer, Pedido> PEDIDOS = new ConcurrentHashMap<>();
    private static final AtomicInteger IDS = new AtomicInteger();
    private static JavaSileroVad vad;

    private volatile boolean cancelled, stallCancelled;

    AudioCap(Context c) {}

    /** a resposta do C# */
    static void resposta(int id, boolean ok, String fim, double pcmS, double wallS, String faixa) {
        Pedido p = PEDIDOS.remove(id);
        if (p == null) return;
        p.out.ok = ok; p.out.end = fim; p.out.pcmS = pcmS; p.out.wallS = wallS; p.out.track = faixa;
        p.fim.countDown();
    }

    void cancel() { cancelled = true; parar(); }
    void cancelCapture() { stallCancelled = true; parar(); }
    void reset() { cancelled = false; stallCancelled = false; }
    boolean isCancelled() { return cancelled; }
    private static void parar() { if (!PEDIDOS.isEmpty()) Motor.enviar("m", "capparar"); }
    static boolean setPrio(int p) { return true; }

    /** devolve a memória do Silero e do libVLC de captura (volta a abrir-se se for preciso) */
    static void close() {
        parar();
        synchronized (AudioCap.class) { if (vad != null) { vad.close(); vad = null; System.gc(); } }   // devolve já a memória ao Windows
        Motor.enviar("m", "capfechar");
    }

    Out capture(String url, long de, long dur, File wav, long prazoMs, int faixa) { return capture(url, de, dur, wav, prazoMs, faixa, -1); }
    Out capture(String url, long de, long dur, File wav, long prazoMs, int faixa, int cfg) {
        String u = LinkCache.resolve(url);
        Out o = pedir(u, de, dur, wav, prazoMs, faixa, cfg);
        if (!o.ok && !u.equals(url) && !cancelled && !stallCancelled) { LinkCache.drop(url); o = pedir(url, de, dur, wav, prazoMs, faixa, cfg); }   // o destino guardado expirou
        return o;
    }
    private Out pedir(String url, long de, long dur, File wav, long prazoMs, int faixa, int cfg) {
        Pedido p = new Pedido();
        if (cancelled || stallCancelled) { p.out.end = "cancelado"; return p.out; }
        int id = IDS.incrementAndGet();
        wav.getParentFile().mkdirs();
        PEDIDOS.put(id, p);
        Motor.enviar("m", "cap", "id", id, "url", url, "de", de, "dur", dur, "wav", wav.getAbsolutePath(), "prazo", prazoMs, "faixa", faixa, "cfg", Math.max(0, cfg));
        try { if (!p.fim.await(prazoMs + 20_000, TimeUnit.MILLISECONDS)) { parar(); p.out.end = "tempo esgotado"; } }
        catch (InterruptedException e) { parar(); p.out.end = "interrompido"; Thread.currentThread().interrupt(); }
        PEDIDOS.remove(id);
        if (cancelled || stallCancelled) { p.out.ok = false; p.out.end = "cancelado"; }
        return p.out;
    }

    static short[] readWav(File f) throws IOException {
        try (InputStream in = new BufferedInputStream(new FileInputStream(f), 65536)) { return io.github.gabrielxyz404.gabiflix.audiosync.WavPcm.read(in); }
    }

    static boolean sileroAllowed(Context c) { return pesos != null && pesos.isFile(); }
    static String sileroWhyNot(Context c) { return "faltam os pesos do Silero"; }

    /** o VAD por ficheiros, como o serviço do Android: s16 a 16 kHz -> probabilidades em float */
    boolean vad(File in, File out) {
        try {
            byte[] b = java.nio.file.Files.readAllBytes(in.toPath());
            short[] pcm = new short[b.length / 2];
            ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
            float[] p;
            synchronized (AudioCap.class) {
                if (vad == null) try (InputStream is = new FileInputStream(pesos)) { vad = JavaSileroVad.load(is, Math.min(2, Runtime.getRuntime().availableProcessors()), null); }
                p = vad.speechProb(pcm, pcm.length, 16000);
            }
            if (cancelled) return false;
            ByteBuffer o = ByteBuffer.allocate(p.length * 4).order(ByteOrder.LITTLE_ENDIAN);
            o.asFloatBuffer().put(p);
            java.nio.file.Files.write(out.toPath(), o.array());
            return true;
        } catch (IOException | RuntimeException e) { Motor.registo("AUDIOSYNC Silero: " + e); return false; }
    }
}
