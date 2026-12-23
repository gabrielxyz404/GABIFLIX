package io.github.gabrielxyz404.gabiflix;

import android.content.Context;
import android.net.Uri;
import android.widget.FrameLayout;

/**
 * O motor de reprodução do leitor (PlayerActivity): só o que o leitor usa, com tipos próprios. Há dois:
 *  - {@link VlcEngine}: invólucro fino do libVLC (o que sempre correu; é o do telemóvel e a reserva da TV);
 *  - {@link ExoEngine}: AndroidX Media3 / ExoPlayer com descodificação de hardware (MediaCodec), só na TV e só quando escolhido.
 * Os significados dos métodos e dos eventos são os do libVLC (é o que o leitor já esperava): ids de faixa com -1 = «desativada» (que vem
 * na lista com esse id), tempos em ms, atraso da legenda em microssegundos (positivo = a legenda aparece MAIS TARDE).
 * Chamar sempre da thread da tela (stop/release podem vir da fila VlcReaper: cada motor trata disso).
 */
interface Engine {
    /** "vlc" ou "exo" (vai nos relatórios como motor=...) */
    String name();

    /** faixa de áudio ou de legenda; id -1 = «desativada» */
    final class Track {
        final int id;
        final String name;
        Track(int id, String name) { this.id = id; this.name = name; }
        @Override public String toString() { return id + ":" + name; }
    }

    /** a faixa de vídeo que toca (0 em tudo o que não se sabe) */
    final class VideoInfo {
        int width, height, sarNum, sarDen, frameRateNum, frameRateDen;
    }

    final class Chapter {
        long timeOffset, duration;
        String name;
    }

    /** o mesmo desenho dos eventos do libVLC (MediaPlayer.Event) */
    final class Event {
        static final int Playing = 1, ESAdded = 2, Vout = 3, Paused = 4, Buffering = 5, LengthChanged = 6, TimeChanged = 7, EndReached = 8, EncounteredError = 9;
        final int type;
        private final float buffering;
        private final int vout;
        /** só no erro: o motivo (para o registo) e se é erro de formato/descodificador (o leitor passa para o VLC) em vez de erro de rede (a recuperação de quedas trata) */
        final String why;
        final boolean fallbackWorthy;
        Event(int type, float buffering, int vout, String why, boolean fallbackWorthy) { this.type = type; this.buffering = buffering; this.vout = vout; this.why = why; this.fallbackWorthy = fallbackWorthy; }
        Event(int type) { this(type, 0f, 0, null, false); }
        float getBuffering() { return buffering; }
        int getVoutCount() { return vout; }
    }

    interface Listener { void onEvent(Event e); }

    void setListener(Listener l);

    // ---- vista do vídeo ----
    /** o contentor que o leitor põe na tela e onde o motor desenha o vídeo (VLCVideoLayout ou um FrameLayout próprio) */
    FrameLayout createVideoLayout(Context c);
    void attachViews(FrameLayout layout, boolean texture);
    void detachViews();
    boolean viewsAttached();
    /** o enquadramento de «Normal» (imagem inteira, sem esticar): o libVLC já começa assim; o Exo desenha a vista com a proporção da imagem */
    void resetFit();

    // ---- ligação e controlo ----
    /** prepara o filme (sem tocar): startAtMs > 0 começa já nessa posição; as legendas adicionadas antes perdem-se (como num Media novo) */
    void open(String url, long startAtMs, int netCacheMs);
    void play();
    void pause();
    void stop();
    boolean isPlaying();
    long getTime();
    long getLength();
    void setTime(long ms);
    /** retomar um filme: chega ao quadro-chave mais próximo (uns segundos antes) em vez de descodificar até ao ponto exato antes de mostrar imagem */
    default void resumeAt(long ms) { setTime(ms); }

    // ---- faixas ----
    Track[] getAudioTracks();
    int getAudioTrack();
    boolean setAudioTrack(int id);
    Track[] getSpuTracks();
    int getSpuTrack();
    boolean setSpuTrack(int id);
    /** adiciona uma legenda de fora (type 0): vira uma faixa nova no fim da lista */
    boolean addSlave(int type, Uri uri, boolean select);
    void setSpuDelay(long us);
    int getVideoTrack();
    VideoInfo getCurrentVideoTrack();
    Chapter[] getChapters();

    // ---- estatísticas e estado ----
    /** quadros mostrados desde o início do filme (-1 se o motor não diz) */
    long displayedPictures();
    long lostPictures();
    /** bytes lidos da rede desde o início do filme (-1 se o motor não diz): serve para medir a velocidade de download dos relatórios */
    default long readBytes() { return -1; }
    /** o descodificador usado, para o registo e a telemetria; null = o leitor deduz (VLC: pelas threads do MediaCodec) */
    String decoderInfo();

    // ---- legendas embutidas desenhadas pela app (só o Exo: o VLC desenha as suas) ----
    /** true se a legenda embutida ativa é de texto e o motor entrega as falas à app (a app desenha-as, com o atraso dela) */
    boolean appDrawsEmbedded();
    /** as falas da legenda embutida ativa, já lidas (cresce enquanto o filme toca); null se não há */
    SubtitleOverlay embeddedCues();

    /** stop() e release() podem ser chamados de qualquer thread (a fila VlcReaper): cada motor trata disso */
    /** solta tudo (o player e o que o criou). Depois disto o motor não se usa mais */
    void release();
}
