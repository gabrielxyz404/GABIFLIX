package io.github.gabrielxyz404.gabiflix;

import android.content.Context;
import android.net.Uri;

import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.MediaPlayer;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Captura de áudio para a sincronização pelo áudio: PCM mono 16 kHz de uma janela [início, início+duração) do MESMO endereço do vídeo,
 * numa SEGUNDA instância do libVLC (o player de reprodução não é tocado). A mídia vai para uma cadeia de saída "transcode -> WAV em arquivo":
 * sem saída de áudio o VLC não segue o relógio e lê/decodifica o mais rápido que a rede e a CPU deixam, com o corte exato (:start-time / :stop-time).
 * Uma captura por vez. Sempre chamada fora da thread principal.
 */
final class AudioCapEngine {
    static final class Out {
        boolean ok;
        String end = "?";
        double wallS, pcmS;
        /** bytes lidos da rede pelo libVLC nesta janela (-1 = o libVLC não disse) */
        long bytes = -1;
        /** qual faixa de áudio a segunda instância usou (para o registro) */
        String track = "?";
    }

    private final Context ctx;
    /** UM libVLC para todas as capturas (cada captura é uma mídia/player próprio nele) */
    private static LibVLC vlc;
    /** configuração com que o libVLC acima foi criado (ver {@link #NCFG}) */
    private static int vlcCfg = -1;
    private static int users;
    /** quantas configurações de captura existem: 0 = padrão; 1 = alternativa só com código de software (sem MediaCodec, 1 thread, reamostrador simples) */
    static final int NCFG = 2;
    private volatile CountDownLatch curLatch;
    private volatile boolean cancelled;

    AudioCapEngine(Context ctx) { this.ctx = ctx.getApplicationContext(); }

    /** interrompe a captura em andamento (e as seguintes até {@link #reset()}) */
    void cancel() {
        cancelled = true;
        CountDownLatch l = curLatch;
        if (l != null) l.countDown();
    }

    void reset() { cancelled = false; }

    boolean isCancelled() { return cancelled; }

    private LibVLC instance(int cfg) {
        synchronized (AudioCapEngine.class) {
            if (vlc != null && vlcCfg != cfg) { try { vlc.release(); } catch (Throwable ignored) {} vlc = null; }
            if (vlc == null) {
                ArrayList<String> o = new ArrayList<>();
                o.add("--no-lua");
                o.add("--no-osd");
                o.add("--no-spu");
                o.add("--no-video");   // só o áudio: nenhum decodificador de vídeo nem saída de vídeo neste processo
                o.add("--no-sub-autodetect-file");
                if (cfg == 1) {
                    // alternativa: tudo por software (sem MediaCodec nem decodificação por hardware), uma só thread de decodificação e o reamostrador mais simples;
                    // evita os caminhos nativos que mais variam de aparelho para aparelho (usada quando a configuração padrão derrubou o processo)
                    o.add("--codec=avcodec,all");
                    o.add("--avcodec-hw=none");
                    o.add("--avcodec-threads=1");
                    o.add("--audio-resampler=ugly");
                    o.add("--no-audio-time-stretch");
                }
                CrashReporter.stage("captura cfg=" + cfg + " criando o libVLC (nativo)");
                vlc = new LibVLC(ctx, o);
                vlcCfg = cfg;
            }
            return vlc;
        }
    }

    static void close() {
        synchronized (AudioCapEngine.class) {
            if (vlc != null) { try { vlc.release(); } catch (Throwable ignored) {} vlc = null; vlcCfg = -1; }
        }
    }

    private static void log(String m) { SubtitleSync.log("AUDIOSYNC " + m); }

    /** bytes que o libVLC leu da rede para esta mídia (reflexão: o nome do campo muda entre versões); -1 se não sabe */
    private static long bytesRead(Media m) {
        try {
            Object st = m.getClass().getMethod("getStats").invoke(m);
            if (st == null) return -1;
            for (String f : new String[]{"readBytes", "demuxReadBytes"}) {
                try {
                    long v = ((Number) st.getClass().getField(f).get(st)).longValue();
                    if (v > 0) return v;
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        return -1;
    }

    private static String trackInfo(MediaPlayer mp, int wanted) {
        try {
            int cur = mp.getAudioTrack();
            MediaPlayer.TrackDescription[] t = mp.getAudioTracks();
            StringBuilder b = new StringBuilder("usou a faixa " + cur + (wanted >= 0 ? " (pedida " + wanted + ")" : " (a do arquivo)") + " de [");
            if (t != null) for (MediaPlayer.TrackDescription d : t) if (d.id != -1) b.append(d.id).append(':').append(d.name).append("; ");
            return b.append(']').toString();
        } catch (Throwable e) { return "faixa ?"; }
    }

    /**
     * Bloqueia até terminar (ou cancelar). Não há mais um tempo fixo por janela: vale enquanto o arquivo de PCM CRESCE (uma busca lenta num
     * MKV remoto ou uma rede lenta não derrubam a captura); falha só se ficar parado por muito tempo ou passar do limite total.
     * @param audioTrackId faixa de áudio a ouvir (a que está tocando no player); -1 = a que o arquivo marca como padrão
     * @param cfg          configuração de captura (0 = padrão, 1 = alternativa de software)
     * @param crashTest    só nos testes: derruba este processo (SIGSEGV) 2 s depois de começar a tocar, para provar a recuperação
     */
    Out capture(String url, long startMs, long durMs, File out, long timeoutMs, int audioTrackId, int cfg, boolean crashTest) {
        Out r = new Out();
        if (out.exists()) out.delete();
        if (cancelled) { r.end = "cancelado"; return r; }
        LibVLC v = instance(cfg);
        Media media = new Media(v, Uri.parse(url));
        media.addOption(":no-video");
        // sem :input-fast-seek: começa no quadro-chave anterior, a janela sai 5-10 s mais longa e deslocada (recusava legenda certa)
        media.addOption(":no-spu");
        media.addOption(":network-caching=600");
        if (cfg == 1) { media.addOption(":avcodec-hw=none"); media.addOption(":avcodec-threads=1"); }
        media.addOption(":http-reconnect");
        // sem isto o libVLC grava TODAS as faixas de áudio e fica a que chegar primeiro: medido, a certa só saiu em 3 de 10 capturas (comentários, dobragens...)
        media.addOption(":no-sout-all");
        if (audioTrackId >= 0) media.addOption(":audio-track-id=" + audioTrackId);
        else if (audioTrackId <= AudioCap.BY_ORDER) media.addOption(":audio-track=" + (AudioCap.BY_ORDER - audioTrackId));
        media.addOption(":start-time=" + (startMs / 1000.0));
        media.addOption(":stop-time=" + ((startMs + durMs) / 1000.0));
        media.addOption(":sout=#transcode{acodec=s16l,channels=1,samplerate=" + io.github.gabrielxyz404.gabiflix.audiosync.WavPcm.FILE_RATE + "}:std{access=file,mux=wav,dst=" + out.getAbsolutePath() + "}");
        MediaPlayer mp = new MediaPlayer(v);
        final CountDownLatch done = new CountDownLatch(1);
        curLatch = done;
        final String[] why = {"tempo esgotado"}, fin = {null};
        mp.setEventListener(ev -> {
            switch (ev.type) {
                case MediaPlayer.Event.EndReached: why[0] = "fim"; done.countDown(); break;
                case MediaPlayer.Event.EncounteredError: why[0] = "erro do libVLC"; done.countDown(); break;
                case MediaPlayer.Event.Stopped: if (!"fim".equals(why[0])) why[0] = "parou"; done.countDown(); break;
                default: break;
            }
        });
        mp.setMedia(media);
        long t0 = System.nanoTime();
        try {
            CrashReporter.stage("captura cfg=" + cfg + " tocando a janela " + startMs / 1000 + " s (nativo: demux, decodificador, transcode)");
            mp.play();
            if (crashTest) {   // só nos testes: o libVLC já está tocando (demux/decodificador/transcode em andamento) quando o processo cai
                Thread.sleep(400);
                CrashReporter.stage("TESTE: queda nativa forçada durante a captura (cfg=" + cfg + ")");
                android.os.Process.sendSignal(android.os.Process.myPid(), 11);
                Thread.sleep(10_000);
            }
            long lastGrow = t0, lastLen = 0;
            boolean tracked = false;
            while (!cancelled) {
                if (done.await(1000, TimeUnit.MILLISECONDS)) break;
                long now = System.nanoTime();
                long len = out.exists() ? out.length() : 0;
                if (len > lastLen) { lastLen = len; lastGrow = now; }
                if (!tracked && now - t0 > 3_000_000_000L) { tracked = true; r.track = trackInfo(mp, audioTrackId); }
                // antes do primeiro dado: a busca no arquivo remoto pode demorar (60 s); depois, 30 s parado = rede ou servidor travou
                long idleLimit = (lastLen > 44 ? 30_000L : 60_000L) * 1_000_000L;
                if (now - lastGrow > idleLimit) { why[0] = lastLen > 44 ? "a leitura parou" : "sem dados do servidor"; break; }
                if (now - t0 > timeoutMs * 1_000_000L) { why[0] = "tempo esgotado"; break; }
            }
            fin[0] = why[0];   // o Stopped que o stop() dispara a seguir não pode trocar o motivo
            if (!tracked) r.track = trackInfo(mp, audioTrackId);
            r.bytes = bytesRead(media);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            r.wallS = (System.nanoTime() - t0) / 1e9;
            r.end = cancelled ? "cancelado" : fin[0] != null ? fin[0] : why[0];
            try { mp.stop(); } catch (Throwable ignored) {}
            mp.setEventListener(null);
            try { mp.release(); } catch (Throwable ignored) {}
            try { media.release(); } catch (Throwable ignored) {}
            curLatch = null;
        }
        CrashReporter.stage("captura cfg=" + cfg + " terminou (" + r.end + ")");
        // o arquivo só fecha direito depois do stop
        try { Thread.sleep(300); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
        if (out.exists()) {
            r.pcmS = Math.max(0, out.length() - 44) / (double) io.github.gabrielxyz404.gabiflix.audiosync.WavPcm.FILE_BYTES_PER_S;
            r.ok = r.pcmS > 0 && !cancelled;
        }
        return r;
    }

    /** lê o WAV da captura (mono s16, 48 kHz) já passado a 16 kHz (ver WavPcm) */
    static short[] readWav(File f) throws IOException {
        try (java.io.InputStream in = new java.io.BufferedInputStream(new FileInputStream(f), 65536)) { return io.github.gabrielxyz404.gabiflix.audiosync.WavPcm.read(in); }
    }
}
