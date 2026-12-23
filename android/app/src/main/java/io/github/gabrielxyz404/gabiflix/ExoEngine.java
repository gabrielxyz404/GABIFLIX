package io.github.gabrielxyz404.gabiflix;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.text.Cue;
import androidx.media3.common.text.CueGroup;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * O «motor da Fire TV»: AndroidX Media3 / ExoPlayer com descodificação de hardware (MediaCodec) e passagem direta de AC3/E-AC3 quando o aparelho a tem
 * (o DefaultAudioSink do Media3 consulta as AudioCapabilities sozinho). Só se usa na TV e só quando escolhido (ver PlayerActivity.pickMotor); o libVLC
 * fica como reserva automática.
 *
 * Tudo o que toca no ExoPlayer corre na thread da tela. Os getters que outras threads usam (o acerto de legendas pelo áudio, a telemetria) leem uma
 * cópia atualizada a cada evento e a cada 250 ms, por isso nunca falham por thread errada. O Exo não tem «TimeChanged»: um relógio emite-o de 250 em
 * 250 ms enquanto toca.
 *
 * Legendas: as baixadas são desenhadas pela app (o libVLC recebia um ficheiro em branco; aqui é uma faixa «virtual» sem texto, com o mesmo id novo no fim
 * da lista). As embutidas de texto (SRT/ASS/WebVTT) chegam como falas (onCues) e vão para o {@link CueLog}, que a app desenha. As de imagem (PGS,
 * VobSub, DVB) ficam fora da lista: ainda não são desenhadas.
 */
final class ExoEngine implements Engine {
    private static final String UA = "VLC/3.0.21 LibVLC/3.0.21";   // o mesmo agente que o libVLC põe nos pedidos HTTP
    private static final long CLOCK_MS = 250;
    private static final int SLAVE_BASE = 1000;

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final boolean tunnel;
    private ExoPlayer player;
    private final DefaultTrackSelector selector;
    private Listener listener;
    private ExoLayout layout;
    private volatile boolean released = false;

    // cópias para qualquer thread
    private volatile boolean cPlaying = false;
    private volatile long cPos = 0, cPosAt = 0, cLen = 0;
    private volatile Track[] cAudio = new Track[]{new Track(-1, "Desativado")}, cSpu = new Track[]{new Track(-1, "Desativado")};
    private volatile int cAudioSel = -1;
    private volatile VideoInfo cVideo;
    private volatile long dropped = 0;
    private volatile String decoderName = "?", audioMime = "?", videoMime = "?";

    // faixas
    private static final class Ref { int id, order; Tracks.Group group; int idx; }
    private final ArrayList<Ref> audioRefs = new ArrayList<>(), textRefs = new ArrayList<>();
    private final ArrayList<String> slaveNames = new ArrayList<>();
    private int audioWanted = Integer.MIN_VALUE;   // MIN_VALUE = a escolha automática do Exo
    private int spuWanted = -1;
    private final java.util.concurrent.atomic.AtomicLong netBytes = new java.util.concurrent.atomic.AtomicLong();
    private final CueLog cues = new CueLog();
    private volatile boolean embeddedText = false;

    private boolean firstFrame = false, failedSent = false, endedSent = false, tracksChecked = false;
    private int lastState = Player.STATE_IDLE;

    private final BufferPlan.Plan plan;
    /** o teto de memória decidido para esta fonte (ver {@link BufferPlan}) */
    BufferPlan.Plan bufferPlan() { return plan; }

    ExoEngine(Context c, int netCacheMs, boolean tunnel, boolean fastStart, BufferPlan.Plan plan) {
        this.plan = plan;
        this.app = c.getApplicationContext();
        this.tunnel = tunnel;
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent(UA)
                .setAllowCrossProtocolRedirects(true)   // links do debrid: http -> https
                .setConnectTimeoutMs(15_000)
                .setReadTimeoutMs(20_000)
                .setTransferListener(new androidx.media3.datasource.TransferListener() {   // só conta os bytes que vêm da rede (a velocidade de download dos relatórios)
                    @Override public void onTransferInitializing(androidx.media3.datasource.DataSource s, androidx.media3.datasource.DataSpec d, boolean network) {}
                    @Override public void onTransferStart(androidx.media3.datasource.DataSource s, androidx.media3.datasource.DataSpec d, boolean network) {}
                    @Override public void onBytesTransferred(androidx.media3.datasource.DataSource s, androidx.media3.datasource.DataSpec d, boolean network, int bytes) { if (network) netBytes.addAndGet(bytes); }
                    @Override public void onTransferEnd(androidx.media3.datasource.DataSource s, androidx.media3.datasource.DataSpec d, boolean network) {}
                });
        // o armazenamento do Exo fica na memória Java (byte[]): sem teto, um 4K de muitos Mbit/s juntava ~130 MB. 40 MB chegam para 1080p; num 4K de ~76 Mbps
        // dão só ~4 s à frente, por isso o teto é adaptativo (BufferPlan: 40/64/96 MB conforme o vídeo e a memória livre ao abrir a fonte)
        DefaultLoadControl load = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(Math.max(10_000, netCacheMs), Math.max(30_000, plan.maxBufferMs), fastStart ? Math.max(1_000, Math.min(netCacheMs, 1_500)) : Math.max(1_500, Math.min(netCacheMs, 3_000)), 4_000)   // arranque: começa a tocar com 1,5 s à frente (antes 3 s); depois de uma falta de buffer continua a esperar 4 s, por isso os engasgos não pioram
                .setTargetBufferBytes(plan.bytes())
                .setPrioritizeTimeOverSizeThresholds(false)
                .build();
        DefaultRenderersFactory rf = new DefaultRenderersFactory(app)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
                .setEnableDecoderFallback(true);
        selector = new DefaultTrackSelector(app);
        player = new ExoPlayer.Builder(app, rf)
                .setTrackSelector(selector)
                .setLoadControl(load)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(new DefaultDataSource.Factory(app, () -> new ResolvedSource(http.createDataSource()))))
                .setSeekBackIncrementMs(10_000).setSeekForwardIncrementMs(10_000)
                .build();
        player.setSeekParameters(SeekParameters.CLOSEST_SYNC);   // saltos rápidos (o ponto de sincronismo mais perto), como o libVLC
        DefaultTrackSelector.Parameters.Builder tp = selector.buildUponParameters().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true);   // as legendas escolhe-as a app
        if (tunnel) tp.setTunnelingEnabled(true);
        selector.setParameters(tp);
        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) { stateChanged(state); }
            @Override public void onIsPlayingChanged(boolean isPlaying) { playingChanged(isPlaying); }
            @Override public void onPlayerError(PlaybackException e) { errorSeen(e); }
            @Override public void onTracksChanged(Tracks t) { tracksSeen(t); }
            @Override public void onCues(CueGroup g) { cuesSeen(g); }
            @Override public void onRenderedFirstFrame() { firstFrameSeen(); }
            @Override public void onVideoSizeChanged(VideoSize vs) { sizeSeen(vs); }
            @Override public void onPositionDiscontinuity(Player.PositionInfo o, Player.PositionInfo n, int reason) { snap(); emit(new Event(Event.TimeChanged)); }
            @Override public void onTimelineChanged(androidx.media3.common.Timeline tl, int reason) { lengthMaybe(); snapToKeyframe(tl); }
        });
        // sem @Override de propósito: se uma versão do Media3 mudar a assinatura, o método fica sem uso em vez de impedir a compilação
        player.addAnalyticsListener(new AnalyticsListener() {
            public void onDroppedVideoFrames(AnalyticsListener.EventTime t, int n, long ms) { dropped += n; }
            public void onVideoDecoderInitialized(AnalyticsListener.EventTime t, String name, long a, long b) { decoderName = name; }
            public void onVideoDecoderInitialized(AnalyticsListener.EventTime t, String name, long b) { decoderName = name; }
        });
        main.postDelayed(clock, CLOCK_MS);
    }

    /** abre sempre o destino final (LinkCache) e não o link do serviço, que o motor pedia de novo a cada salto; se o destino já não servir, volta ao original */
    private static final class ResolvedSource implements androidx.media3.datasource.DataSource {
        private final androidx.media3.datasource.DataSource up;
        ResolvedSource(androidx.media3.datasource.DataSource up) { this.up = up; }
        @Override public void addTransferListener(androidx.media3.datasource.TransferListener l) { up.addTransferListener(l); }
        @Override public long open(androidx.media3.datasource.DataSpec spec) throws java.io.IOException {
            String orig = spec.uri.toString(), fin = LinkCache.resolve(orig);
            if (fin.equals(orig)) return up.open(spec);
            try { return up.open(spec.withUri(Uri.parse(fin))); }
            catch (androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException e) {
                if (e.responseCode == 416) throw e;
                try { up.close(); } catch (java.io.IOException ignored) {}
                LinkCache.drop(orig);
                return up.open(spec);
            }
        }
        @Override public int read(byte[] b, int off, int len) throws java.io.IOException { return up.read(b, off, len); }
        @Override public Uri getUri() { return up.getUri(); }
        @Override public java.util.Map<String, List<String>> getResponseHeaders() { return up.getResponseHeaders(); }
        @Override public void close() throws java.io.IOException { up.close(); }
    }

    @Override public String name() { return "exo"; }
    @Override public void setListener(Listener l) { listener = l; }

    private void emit(Event e) { Listener l = listener; if (l != null && !released) l.onEvent(e); }

    private void onMain(Runnable r) { if (Looper.myLooper() == Looper.getMainLooper()) r.run(); else main.post(r); }

    // ---------------- relógio e cópias ----------------
    private final Runnable clock = new Runnable() {
        @Override public void run() {
            if (released) return;
            try {
                snap();
                if (player.getPlaybackState() == Player.STATE_READY && player.getPlayWhenReady()) emit(new Event(Event.TimeChanged));
                else if (player.getPlaybackState() == Player.STATE_BUFFERING) emit(bufferingEvent());
            } catch (Throwable ignored) {}
            main.postDelayed(this, CLOCK_MS);
        }
    };

    private void snap() {
        cPos = Math.max(0, player.getCurrentPosition());
        cPosAt = SystemClock.elapsedRealtime();
        long d = player.getDuration();
        cLen = d == C.TIME_UNSET || d < 0 ? 0 : d;
        cPlaying = player.isPlaying();
    }

    private Event bufferingEvent() {
        long ahead = Math.max(0, player.getBufferedPosition() - player.getCurrentPosition());
        float pct = Math.min(99f, 100f * ahead / 2500f);
        return new Event(Event.Buffering, pct, 0, null, false);
    }

    private long lastLen = -1;
    private void lengthMaybe() {
        long d = player.getDuration();
        long len = d == C.TIME_UNSET || d < 0 ? 0 : d;
        cLen = len;
        if (len != lastLen) { lastLen = len; emit(new Event(Event.LengthChanged)); }
    }

    // ---------------- eventos do Exo ----------------
    private void stateChanged(int state) {
        snap();
        if (state == lastState) return;
        lastState = state;
        if (state == Player.STATE_BUFFERING) emit(bufferingEvent());
        else if (state == Player.STATE_READY) { lengthMaybe(); emit(new Event(Event.Buffering, 100f, 0, null, false)); }
        else if (state == Player.STATE_ENDED && !endedSent) { endedSent = true; emit(new Event(Event.EndReached)); }
    }

    private void playingChanged(boolean playing) {
        snap();
        if (playing) { endedSent = false; emit(new Event(Event.Playing)); }
        else if (!player.getPlayWhenReady() && player.getPlaybackState() != Player.STATE_ENDED) emit(new Event(Event.Paused));   // uma falta de buffer não é pausa
    }

    private void firstFrameSeen() {
        firstFrame = true;
        emit(new Event(Event.Vout, 0f, 1, null, false));
    }

    private void sizeSeen(VideoSize vs) {
        VideoInfo v = cVideo != null ? cVideo : new VideoInfo();
        v.width = vs.width; v.height = vs.height;
        float par = vs.pixelWidthHeightRatio <= 0 ? 1f : vs.pixelWidthHeightRatio;
        v.sarNum = Math.round(par * 1000); v.sarDen = 1000;
        cVideo = v;
        ExoLayout l = layout;
        if (l != null) l.setVideoSize(vs.width, vs.height, par);
    }

    private void cuesSeen(CueGroup g) {
        StringBuilder b = new StringBuilder();
        for (Cue c : g.cues) {
            if (c.text == null) continue;
            if (b.length() > 0) b.append('\n');
            b.append(c.text.toString());
        }
        if (embeddedText) cues.onCues(g.presentationTimeUs / 1000L, b.toString());
    }

    private static String langName(String code) {
        if (code == null || code.isEmpty() || "und".equals(code)) return "";
        try { String n = new Locale(code).getDisplayName(Locale.ENGLISH); return n == null || n.isEmpty() ? code : n; } catch (Throwable t) { return code; }
    }

    private static boolean imageSubtitle(String mime) {
        return "application/pgs".equals(mime) || "application/vobsub".equals(mime) || "application/dvbsubs".equals(mime) || "application/x-quicktime-tx3g-image".equals(mime);
    }

    private String trackName(Format f, String kind, int n, boolean forcedFlag) {
        String label = f.label == null || f.label.trim().isEmpty() ? kind + " " + n : f.label.trim();
        String lang = langName(f.language);
        String forced = forcedFlag && !label.toLowerCase(Locale.ROOT).contains("forced") ? " (forced)" : "";
        return label + (lang.isEmpty() ? "" : " - [" + lang + "]") + forced;
    }

    private void tracksSeen(Tracks tracks) {
        ArrayList<Ref> a = new ArrayList<>(), t = new ArrayList<>();
        ArrayList<Track> at = new ArrayList<>(), st = new ArrayList<>();
        at.add(new Track(-1, "Desativado")); st.add(new Track(-1, "Desativado"));
        int an = 0, tn = 0, skippedImage = 0, autoAudio = -1, audioN = 0;
        boolean anyAudio = false, anyAudioOk = false, anyVideo = false, anyVideoOk = false;
        String audioWhy = "", videoWhy = "";
        List<Tracks.Group> groups = tracks.getGroups();
        for (Tracks.Group g : groups) {
            int type = g.getType();
            for (int i = 0; i < g.length; i++) {
                Format f = g.getTrackFormat(i);
                boolean ok = g.isTrackSupported(i);
                if (type == C.TRACK_TYPE_AUDIO) {
                    int order = audioN++;   // conta também as que o aparelho não toca (TrueHD...): é a ordem no ficheiro
                    anyAudio = true; anyAudioOk |= ok;
                    if (!ok) audioWhy += (audioWhy.isEmpty() ? "" : ",") + f.sampleMimeType;
                    if (!ok) continue;
                    Ref r = new Ref(); r.id = ++an; r.order = order; r.group = g; r.idx = i; a.add(r);
                    at.add(new Track(r.id, trackName(f, "Track", r.id, false)));
                    if (g.isTrackSelected(i)) { autoAudio = r.id; audioMime = String.valueOf(f.sampleMimeType); }
                } else if (type == C.TRACK_TYPE_VIDEO) {
                    anyVideo = true; anyVideoOk |= ok;
                    if (!ok) videoWhy += (videoWhy.isEmpty() ? "" : ",") + f.sampleMimeType + " " + f.width + "x" + f.height;
                    if (g.isTrackSelected(i)) {
                        videoMime = String.valueOf(f.sampleMimeType);
                        VideoInfo v = cVideo != null ? cVideo : new VideoInfo();
                        if (f.width > 0) { v.width = f.width; v.height = f.height; }
                        if (f.frameRate > 0) { v.frameRateNum = Math.round(f.frameRate * 1000f); v.frameRateDen = 1000; }
                        if (v.sarDen == 0) { v.sarNum = Math.round((f.pixelWidthHeightRatio <= 0 ? 1f : f.pixelWidthHeightRatio) * 1000); v.sarDen = 1000; }
                        cVideo = v;
                    }
                } else if (type == C.TRACK_TYPE_TEXT) {
                    if (imageSubtitle(f.sampleMimeType)) { skippedImage++; continue; }
                    if (!ok) continue;
                    Ref r = new Ref(); r.id = ++tn; r.group = g; r.idx = i; t.add(r);
                    st.add(new Track(r.id, trackName(f, "Track", r.id, (f.selectionFlags & C.SELECTION_FLAG_FORCED) != 0)));
                }
            }
        }
        // durante um salto ou a troca da superfície (SurfaceView do 4K) o Exo manda às vezes uma lista sem áudio nem legendas, e logo a seguir a
        // completa: não deixamos o leitor ver a lista vazia (a legenda embutida apagava-se e voltava). Num filme novo (open) a lista começa do zero.
        if (a.isEmpty() && t.isEmpty() && cAudio != null && cAudio.length > 1) return;
        for (int k = 0; k < slaveNames.size(); k++) st.add(new Track(SLAVE_BASE + k, slaveNames.get(k)));
        audioRefs.clear(); audioRefs.addAll(a); textRefs.clear(); textRefs.addAll(t);
        cAudio = at.toArray(new Track[0]); cSpu = st.toArray(new Track[0]);
        cAudioSel = autoAudio;
        if (skippedImage > 0) PlayerActivity.glog("motor Exo: " + skippedImage + " legenda(s) de imagem (PGS/VobSub/DVB) não entram na lista: ainda não são desenhadas");
        PlayerActivity.glog("motor Exo: faixas lidas: vídeo " + videoMime + ", áudio " + at.size() + " (a tocar " + audioMime + "), legendas embutidas de texto " + t.size());
        emit(new Event(Event.ESAdded));
        if (!tracksChecked && !groups.isEmpty()) {
            tracksChecked = true;
            // sem descodificador para o vídeo, ou para TODO o áudio (DTS/TrueHD sem passagem): o Exo tocaria mudo ou sem imagem; é o caso da reserva (VLC)
            if (anyVideo && !anyVideoOk) fail("vídeo sem descodificador neste aparelho (" + videoWhy + ")", true);
            else if (anyAudio && !anyAudioOk) fail("áudio sem descodificador nem passagem direta neste aparelho (" + audioWhy + ")", true);
        }
    }

    private void fail(String why, boolean worth) {
        if (failedSent) return;
        failedSent = true;
        emit(new Event(Event.EncounteredError, 0f, 0, why, worth));
    }

    private void errorSeen(PlaybackException e) {
        int c = e.errorCode;
        boolean network = c == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED || c == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
                || c == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS || c == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND
                || c == PlaybackException.ERROR_CODE_IO_NO_PERMISSION || c == PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED
                || c == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE || c == PlaybackException.ERROR_CODE_TIMEOUT;
        boolean format = c == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED || c == PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED
                || c == PlaybackException.ERROR_CODE_DECODING_FAILED || c == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES
                || c == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED || c == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
                || c == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED || c == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED
                || c == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED || c == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED
                || c == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED;
        boolean worth = format || (!network && !firstFrame);
        String cause = e.getCause() == null ? "" : " / " + e.getCause().getClass().getSimpleName();
        failedSent = false;   // cada erro conta (depois de uma recuperação de rede pode haver outro)
        fail(e.getErrorCodeName() + cause + (e.getMessage() == null ? "" : ": " + e.getMessage()), worth);
    }

    // ---------------- vista ----------------
    /** a vista do vídeo, do tamanho da imagem inteira dentro da área (sem esticar), centrada: é o que o libVLC faz em SURFACE_BEST_FIT */
    static final class ExoLayout extends FrameLayout {
        private View video;
        private float aspect = 0f;
        ExoLayout(Context c) { super(c); setBackgroundColor(0xFF000000); }
        void setVideo(View v) {
            if (video != null) removeView(video);
            video = v;
            if (v != null) addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        void setVideoSize(int w, int h, float par) {
            float a = w > 0 && h > 0 ? w * par / h : 0f;
            if (Math.abs(a - aspect) > 0.0005f) { aspect = a; requestLayout(); }
        }
        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            if (video == null) return;
            int w = r - l, h = b - t, cw = w, ch = h;
            if (aspect > 0 && w > 0 && h > 0) { if ((float) w / h > aspect) cw = Math.round(h * aspect); else ch = Math.round(w / aspect); }
            int x = (w - cw) / 2, y = (h - ch) / 2;
            video.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY));
            video.layout(x, y, x + cw, y + ch);
        }
    }

    @Override public FrameLayout createVideoLayout(Context c) { return new ExoLayout(c); }

    @Override public void attachViews(FrameLayout l, boolean texture) {
        onMain(() -> {
            layout = (ExoLayout) l;
            if (texture) { TextureView tv = new TextureView(layout.getContext()); layout.setVideo(tv); player.setVideoTextureView(tv); }
            else { SurfaceView sv = new SurfaceView(layout.getContext()); layout.setVideo(sv); player.setVideoSurfaceView(sv); }
            VideoInfo v = cVideo;
            if (v != null && v.width > 0) layout.setVideoSize(v.width, v.height, v.sarDen > 0 ? (float) v.sarNum / v.sarDen : 1f);
        });
    }

    @Override public void detachViews() {
        onMain(() -> { try { player.clearVideoSurface(); } catch (Throwable ignored) {} if (layout != null) layout.setVideo(null); });
    }

    @Override public boolean viewsAttached() { return layout != null && layout.video != null; }

    @Override public void resetFit() {}   // a vista já é desenhada inteira e sem esticar (ExoLayout)

    // ---------------- controlo ----------------
    @Override public void open(String url, long startAtMs, int netCacheMs) {
        cAudio = null;   // filme novo: a lista de faixas começa do zero (ver tracksSeen)
        onMain(() -> {
            slaveNames.clear(); cues.clear(); embeddedText = false; spuWanted = -1; audioWanted = Integer.MIN_VALUE;
            firstFrame = false; failedSent = false; endedSent = false; tracksChecked = false; lastState = Player.STATE_IDLE; lastLen = -1;
            cSpu = new Track[]{new Track(-1, "Desativado")}; cAudio = new Track[]{new Track(-1, "Desativado")};
            DefaultTrackSelector.Parameters.Builder tp = selector.buildUponParameters().clearOverrides()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false);
            selector.setParameters(tp);
            keyframeAt = startAtMs > 1000 ? startAtMs : 0;
            player.setMediaItem(MediaItem.fromUri(Uri.parse(url)), keyframeAt);
            player.prepare();
        });
    }

    /** aberto a meio: o motor carrega desde o quadro-chave anterior e descodificava tudo até ao ponto exato antes de mostrar imagem (segundos, em 4K). Assim que se sabe
        o índice, começa logo nesse quadro-chave, que já está carregado: não há pedido novo à fonte */
    private long keyframeAt = 0;
    static boolean testExact;   // só nos testes (gfExato): retomar no ponto exato, para comparar
    private void snapToKeyframe(androidx.media3.common.Timeline tl) {
        if (testExact || keyframeAt <= 0 || tl.isEmpty() || firstFrame) return;
        androidx.media3.common.Timeline.Window w = tl.getWindow(0, new androidx.media3.common.Timeline.Window());
        if (w.isPlaceholder || !w.isSeekable) return;
        long at = keyframeAt; keyframeAt = 0;
        player.setSeekParameters(SeekParameters.PREVIOUS_SYNC);
        player.seekTo(at);
        player.setSeekParameters(SeekParameters.CLOSEST_SYNC);
    }

    @Override public void play() { onMain(() -> { player.setPlayWhenReady(true); if (player.getPlaybackState() == Player.STATE_ENDED) player.seekToDefaultPosition(); }); }
    @Override public void pause() { onMain(() -> { player.setPlayWhenReady(false); emit(new Event(Event.Paused)); }); }
    @Override public void stop() { onMain(() -> { try { player.stop(); } catch (Throwable ignored) {} cPlaying = false; }); }
    @Override public boolean isPlaying() { return cPlaying; }

    @Override public long getTime() {
        if (Looper.myLooper() == Looper.getMainLooper() && !released) return Math.max(0, player.getCurrentPosition());
        return cPos + (cPlaying ? Math.max(0, SystemClock.elapsedRealtime() - cPosAt) : 0);
    }
    @Override public long getLength() { return cLen; }
    @Override public void setTime(long ms) { onMain(() -> { player.seekTo(Math.max(0, ms)); snap(); }); }

    // ---------------- faixas ----------------
    @Override public Track[] getAudioTracks() { return cAudio; }
    @Override public int getAudioTrack() { return audioWanted == Integer.MIN_VALUE ? cAudioSel : audioWanted; }

    /** a posição no ficheiro (a partir de 0) da faixa de áudio em uso; -1 = não se sabe */
    int audioOrder() { Ref r = find(audioRefs, getAudioTrack()); return r == null ? -1 : r.order; }

    @Override public boolean setAudioTrack(int id) {
        onMain(() -> {
            DefaultTrackSelector.Parameters.Builder b = selector.buildUponParameters();
            if (id == -1) b.setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true);
            else {
                Ref r = find(audioRefs, id);
                if (r == null) return;
                b.setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false).clearOverridesOfType(C.TRACK_TYPE_AUDIO).addOverride(new TrackSelectionOverride(r.group.getMediaTrackGroup(), r.idx));
            }
            audioWanted = id;
            selector.setParameters(b);
        });
        return true;
    }

    private static Ref find(ArrayList<Ref> l, int id) { for (Ref r : l) if (r.id == id) return r; return null; }

    @Override public Track[] getSpuTracks() { return cSpu; }
    @Override public int getSpuTrack() { return spuWanted; }

    @Override public boolean setSpuTrack(int id) {
        spuWanted = id;
        onMain(() -> {
            DefaultTrackSelector.Parameters.Builder b = selector.buildUponParameters();
            Ref r = id >= 0 && id < SLAVE_BASE ? find(textRefs, id) : null;
            if (r == null) { embeddedText = false; b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).clearOverridesOfType(C.TRACK_TYPE_TEXT); }
            else {
                cues.clear(); embeddedText = true;
                b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).clearOverridesOfType(C.TRACK_TYPE_TEXT).addOverride(new TrackSelectionOverride(r.group.getMediaTrackGroup(), r.idx));
            }
            selector.setParameters(b);
        });
        return true;
    }

    @Override public boolean addSlave(int type, Uri uri, boolean select) {
        // a app desenha as legendas baixadas: a faixa é só um lugar na lista (mesmo id novo no fim, mesmo atraso e escolha); nada vai para o Exo
        String n = uri == null || uri.getLastPathSegment() == null ? "externa" : uri.getLastPathSegment();
        int id = SLAVE_BASE + slaveNames.size();
        slaveNames.add(n);
        ArrayList<Track> l = new ArrayList<>(java.util.Arrays.asList(cSpu));
        l.add(new Track(id, n));
        cSpu = l.toArray(new Track[0]);
        if (select) setSpuTrack(id);
        return true;
    }

    @Override public void setSpuDelay(long us) {}   // o atraso das legendas do Exo (baixadas e embutidas) aplica-o a app ao desenhar

    @Override public int getVideoTrack() { return cVideo == null ? -1 : 0; }
    @Override public VideoInfo getCurrentVideoTrack() { return cVideo; }
    @Override public Chapter[] getChapters() { return null; }   // o Media3 não expõe os capítulos do MKV

    @Override public long displayedPictures() { return -1; }
    @Override public long lostPictures() { return dropped; }
    @Override public long readBytes() { return netBytes.get(); }

    @Override public String decoderInfo() {
        String d = decoderName;
        boolean sw = d != null && (d.startsWith("OMX.google") || d.startsWith("c2.android") || d.contains("ffmpeg") || d.contains("sw"));
        return (sw ? "software" : "hardware") + " (Exo/MediaCodec: " + d + " | vídeo " + videoMime + " | áudio " + audioMime + (tunnel ? " | túnel" : "") + ")";
    }

    @Override public boolean appDrawsEmbedded() { return embeddedText; }
    @Override public SubtitleOverlay embeddedCues() { return embeddedText ? cues.snapshot() : null; }

    @Override public void release() {
        released = true;
        onMain(() -> {
            main.removeCallbacksAndMessages(null);
            listener = null;
            try { player.clearVideoSurface(); } catch (Throwable ignored) {}
            try { player.release(); } catch (Throwable ignored) {}
        });
    }
}
