package io.github.gabrielxyz404.gabiflix.audiorange;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Um contentor lido só pelo índice: dá as faixas de áudio e os pacotes de uma janela. */
interface Demux {
    String name();
    List<Track> audioTracks();
    long durationMs();
    /** nanossegundos por tick dos tempos dos blocos devolvidos */
    long scaleNs();
    /** os blocos da faixa com tempo em [t0-preRoll, t1+postRoll], por ordem de tempo; o primeiro é o instante 0 do ficheiro pequeno */
    List<Mkv.Blk> collect(Track tr, long t0Ms, long t1Ms, AudioOnlyRange.Policy pol, AtomicBoolean cancel, Mkv.Stats st) throws IOException;
    /** o que a faixa do ficheiro pequeno leva */
    MiniMkv.Desc desc(Track tr);
    /** o contentor diz que a faixa tem um atraso de início (ms) que o ffmpeg aplica (MP4: lista de edição); 0 se não */
    long ticksToUs(long ticks);
}
