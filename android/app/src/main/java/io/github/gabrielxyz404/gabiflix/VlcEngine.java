package io.github.gabrielxyz404.gabiflix;

import android.content.Context;
import android.net.Uri;
import android.widget.FrameLayout;

import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.interfaces.IMedia;
import org.videolan.libvlc.util.VLCVideoLayout;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Invólucro fino do libVLC 3.6: cada método chama exatamente o que o PlayerActivity chamava antes (mesmas opções, mesma ordem), só mudam os tipos.
 * É o motor do telemóvel e a reserva automática da TV.
 */
final class VlcEngine implements Engine {
    private LibVLC libVLC;
    private MediaPlayer player;
    private int netCacheMs = PlayerActivity.NET_CACHE_MS;
    /** quanto lê à frente em fundo (BufferPlan.vlcPrefetchKB); 0 = o do libVLC */
    int prefetchKB = 0;

    /** as opções são as de sempre (ver o onCreate do leitor): reconexão HTTP, cache de rede e, na TV, o filtro de laço saltado */
    VlcEngine(Context c, boolean tv, int netCacheMs) {
        this.netCacheMs = netCacheMs;
        ArrayList<String> options = new ArrayList<>();
        options.add("--http-reconnect");
        options.add("--network-caching=" + netCacheMs);
        // sem mudança de velocidade na app, o time-stretch só gasta CPU; fica no celular como estava. Na TV: salta o filtro de laço só no recurso a software (a descodificação por hardware não muda)
        if (tv) options.add("--avcodec-skiploopfilter=1"); else options.add("--audio-time-stretch");
        options.add("--sub-text-scale=90");
        libVLC = new LibVLC(c, options);
        player = new MediaPlayer(libVLC);
    }

    static FrameLayout newLayout(Context c) { return new VLCVideoLayout(c); }

    @Override public String name() { return "vlc"; }

    @Override public void setListener(Listener l) {
        if (l == null) { player.setEventListener(null); return; }
        player.setEventListener(ev -> {
            int t;
            switch (ev.type) {
                case MediaPlayer.Event.Playing: t = Event.Playing; break;
                case MediaPlayer.Event.ESAdded: t = Event.ESAdded; break;
                case MediaPlayer.Event.Vout: t = Event.Vout; break;
                case MediaPlayer.Event.Paused: t = Event.Paused; break;
                case MediaPlayer.Event.Buffering: t = Event.Buffering; break;
                case MediaPlayer.Event.LengthChanged: t = Event.LengthChanged; break;
                case MediaPlayer.Event.TimeChanged: t = Event.TimeChanged; break;
                case MediaPlayer.Event.EndReached: t = Event.EndReached; break;
                case MediaPlayer.Event.EncounteredError: t = Event.EncounteredError; break;
                default: return;
            }
            float buf = t == Event.Buffering ? ev.getBuffering() : 0f;
            int vout = t == Event.Vout ? ev.getVoutCount() : 0;
            l.onEvent(new Event(t, buf, vout, null, false));
        });
    }

    @Override public FrameLayout createVideoLayout(Context c) { return newLayout(c); }
    @Override public void attachViews(FrameLayout layout, boolean texture) { player.attachViews((VLCVideoLayout) layout, null, true, texture); }
    /**
     * Sempre na thread da tela: a libVLC ajusta a imagem nessa thread (VideoHelper.onNewVideoLayout) e, desligada a meio por outra, a app caía com um NullPointerException
     * ao trocar de fonte ou de episódio. Quem chama de fora espera (no máximo 2 s) para só depois soltar o leitor.
     */
    @Override public void detachViews() {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) { player.detachViews(); return; }
        final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> { try { player.detachViews(); } catch (Throwable ignored) {} finally { done.countDown(); } });
        try { done.await(2, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
    @Override public boolean viewsAttached() { return player.getVLCVout().areViewsAttached(); }
    @Override public void resetFit() {
        player.setVideoScale(MediaPlayer.ScaleType.SURFACE_BEST_FIT);
        player.setScale(0f);
        player.setAspectRatio(null);
    }

    @Override public void open(String url, long startAtMs, int netCacheMs) {
        this.netCacheMs = netCacheMs;
        Media media = new Media(libVLC, Uri.parse(LinkCache.known(url) != null ? LinkCache.known(url) : url));
        media.setHWDecoderEnabled(true, false);
        media.addOption(":network-caching=" + netCacheMs);
        if (prefetchKB > 0 && !url.startsWith("file:")) media.addOption(":prefetch-buffer-size=" + prefetchKB);
        // filme transferido: o libVLC carregava sozinho as legendas ao lado do vídeo e, com duas, caía ao retomar (SIGSEGV em demux_vaControl); quem as junta é o leitor
        if (url.startsWith("file:")) media.addOption(":no-sub-autodetect-file");
        if (startAtMs > 1000) media.addOption(String.format(Locale.ROOT, ":start-time=%.3f", startAtMs / 1000.0));
        player.setMedia(media);
        media.release();
    }

    @Override public void play() { player.play(); }
    @Override public void pause() { player.pause(); }
    @Override public void stop() { player.stop(); }
    @Override public boolean isPlaying() { return player.isPlaying(); }
    @Override public long getTime() { return player.getTime(); }
    @Override public long getLength() { return player.getLength(); }
    @Override public void setTime(long ms) { player.setTime(ms); }
    @Override public void resumeAt(long ms) { player.setTime(ms, !ExoEngine.testExact); }

    private static Track[] conv(MediaPlayer.TrackDescription[] t) {
        if (t == null) return null;
        Track[] o = new Track[t.length];
        for (int i = 0; i < o.length; i++) o[i] = new Track(t[i].id, t[i].name);
        return o;
    }

    @Override public Track[] getAudioTracks() { return conv(player.getAudioTracks()); }
    @Override public int getAudioTrack() { return player.getAudioTrack(); }
    @Override public boolean setAudioTrack(int id) { return player.setAudioTrack(id); }
    @Override public Track[] getSpuTracks() { return conv(player.getSpuTracks()); }
    @Override public int getSpuTrack() { return player.getSpuTrack(); }
    @Override public boolean setSpuTrack(int id) { return player.setSpuTrack(id); }
    @Override public boolean addSlave(int type, Uri uri, boolean select) { return player.addSlave(type, uri, select); }
    @Override public void setSpuDelay(long us) { player.setSpuDelay(us); }
    @Override public int getVideoTrack() { return player.getVideoTrack(); }

    @Override public VideoInfo getCurrentVideoTrack() {
        IMedia.VideoTrack vt = player.getCurrentVideoTrack();
        if (vt == null) return null;
        VideoInfo v = new VideoInfo();
        v.width = vt.width; v.height = vt.height; v.sarNum = vt.sarNum; v.sarDen = vt.sarDen; v.frameRateNum = vt.frameRateNum; v.frameRateDen = vt.frameRateDen;
        return v;
    }

    @Override public Chapter[] getChapters() {
        MediaPlayer.Chapter[] c = player.getChapters(-1);
        if (c == null) return null;
        Chapter[] o = new Chapter[c.length];
        for (int i = 0; i < o.length; i++) { o[i] = new Chapter(); o[i].timeOffset = c[i].timeOffset; o[i].duration = c[i].duration; o[i].name = c[i].name; }
        return o;
    }

    /** MediaPlayer.getMedia() faz retain() no Media (confirmado no bytecode do libVLC 3.6): quem chama tem de dar release() */
    private long stat(String field) {
        IMedia m = null;
        try {
            m = player.getMedia();
            Object st = m == null ? null : m.getClass().getMethod("getStats").invoke(m);
            return st == null ? -1 : ((Number) st.getClass().getField(field).get(st)).longValue();
        } catch (Throwable t) { return -1; }
        finally { if (m != null) { try { m.release(); } catch (Throwable ignored) {} } }
    }

    @Override public long displayedPictures() { return stat("displayedPictures"); }
    @Override public long lostPictures() { return stat("lostPictures"); }
    @Override public long readBytes() { return stat("readBytes"); }
    @Override public String decoderInfo() { return null; }
    @Override public boolean appDrawsEmbedded() { return false; }
    @Override public SubtitleOverlay embeddedCues() { return null; }

    /** na fila VlcReaper (fora da thread da tela) o player e depois o LibVLC são soltos pela mesma ordem de sempre */
    @Override public void release() {
        try { player.release(); } catch (Throwable ignored) {}
        try { libVLC.release(); } catch (Throwable ignored) {}
    }
}
