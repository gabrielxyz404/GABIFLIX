package io.github.gabrielxyz404.gabiflix.audiorange;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Descarrega SÓ os pacotes de áudio de uma janela [t0, t1] de um filme remoto (MKV/WebM ou MP4/MOV por HTTP Range) e devolve-os num
 * Matroska mínimo de uma faixa, que o descodificador da app (libVLC/VLCKit) transforma em PCM mono 16 kHz como antes. Em vez dos ~100 MB
 * de vídeo intercalado de uma janela de 90 s, vêm os poucos MB do áudio mais leve (na língua original).
 *
 * Java puro (nada de Android). API: {@link #open} lê o índice uma vez por ficheiro (Cues/moov); {@link Handle#extract} faz uma janela.
 * Qualquer coisa estranha vira {@link Unsupported} (ou IOException): quem chama usa o caminho antigo, sem regressões.
 */
public final class AudioOnlyRange {
    private AudioOnlyRange() { }

    /** formato que este módulo não sabe ler (quem chama cai no caminho antigo) */
    public static final class Unsupported extends IOException {
        public Unsupported(String m) { super(m); }
    }

    public static final class Policy {
        /** quanto antes de t0 e depois de t1 se ficam pacotes (o descodificador precisa de pré-rolo; o pós-rolo fecha o último quadro) */
        public long preRollMs = 600, postRollMs = 150;
        /**
         * em MKV: bytes pedidos de cada vez a partir de um cabeçalho de bloco (o que vem logo a seguir ao vídeo saltado: normalmente os 2-3 pacotes de
         * áudio e o cabeçalho do bloco seguinte). Blocos que cabem nesta janela já estão pagos e lêem-se de passagem; o resto salta-se (um pedido novo
         * depois dele). Maior = menos pedidos e mais bytes: é o botão "bytes x pedidos".
         */
        public int readAhead = 512;
        /** o pedido que se segue a um salto leva aheadFactor x o áudio típico que vem a seguir (+ o cabeçalho do bloco seguinte) */
        public double aheadFactor = 1.5;
        /** em MP4: junta intervalos de chunks de áudio separados por menos que isto (lê o intervalo todo num só pedido) */
        public int mergeGapBytes = 4096;
        /** em MKV: começa no Cue que fica pelo menos tanto antes do início pedido (o áudio vem, no ficheiro, um pouco à frente do vídeo) */
        public long cueSlackMs = 1000;
        /** segmentos (entre dois Cues) percorridos ao mesmo tempo */
        public int threads = 4;
        /** só estes codecs (aac ac3 eac3 dts truehd opus flac vorbis mp3 mp2 pcm alac); null = todos os que o descodificador sabe */
        public Set<String> codecs = null;
        /** língua pedida (639-1/2); null = a original (marcada como original, senão a padrão, senão a primeira) */
        public String preferLang = null;
        /** orçamento: passado isto o caminho novo desiste (caminho antigo) */
        public long maxRequests = 6000;
        public long maxAudioBytes = 64L << 20;
        /** uma lacuna maior que isto entre pacotes seguidos (ms) invalida o resultado (falha de percurso): caminho antigo */
        public long maxHoleMs = 1500;

        public Policy copy() {
            Policy p = new Policy();
            p.preRollMs = preRollMs; p.postRollMs = postRollMs; p.readAhead = readAhead; p.aheadFactor = aheadFactor; p.mergeGapBytes = mergeGapBytes; p.cueSlackMs = cueSlackMs; p.threads = threads;
            p.codecs = codecs == null ? null : new HashSet<>(codecs); p.preferLang = preferLang;
            p.maxRequests = maxRequests; p.maxAudioBytes = maxAudioBytes; p.maxHoleMs = maxHoleMs;
            return p;
        }
    }

    public static final class Result {
        public File file;                 // o Matroska mínimo
        public String container, codec, lang, trackName;
        public int trackId, channels;
        public double estKbps;
        /** instante (µs, na linha do tempo do filme) do primeiro pacote = o instante 0 de `file` */
        public long baseUs;
        /**
         * o mesmo instante com os tempos alisados: os tempos do MKV vêm arredondados ao milissegundo (±0,5 ms = ±8 amostras a 16 kHz); como os pacotes
         * são consecutivos e de duração fixa, uma recta ajustada a todos dá o início real do primeiro pacote. Igual a baseUs se os tempos não forem regulares.
         */
        public double baseUsF;
        /** a recta ajustada serviu (resíduo máximo em µs; -1 = não serviu) */
        public double fitMaxResUs = -1;
        /** a janela pedida (ms) */
        public long t0Ms, t1Ms;
        /** fim (µs) do último pacote, estimado */
        public double endUs;
        public int packets;
        /** bytes e pedidos desta janela (sem o índice) e do índice (só a primeira janela de um ficheiro) */
        public long bytes, requests, indexBytes, indexRequests;
        public long audioPayloadBytes;
        public int segments;
        public boolean viaCues;
        public long wallMs;

        /**
         * Quantas amostras (16 kHz) tirar do início do PCM descodificado de `file` para ele começar em t0 (negativo = acrescentar silêncio).
         * `decoded` = amostras que o descodificador devolveu: se for menos do que a duração dos pacotes (TrueHD/DTS-HD só arrancam num quadro de
         * sincronismo), a diferença foi perdida no início e compensa-se.
         */
        public long skipSamples16k(long decoded) {
            long want = Math.round((t0Ms * 1000.0 - baseUsF) * 16.0 / 1000.0);
            long expected = Math.round((endUs - baseUsF) * 16.0 / 1000.0);
            long lost = expected - decoded;
            if (decoded > 0 && lost > 16 * 15 && lost < 16 * 4000) want -= lost;   // >= 15 ms perdidos no início
            return want;
        }

        /** quantas amostras (16 kHz) tem a janela pedida */
        public long windowSamples16k() { return (t1Ms - t0Ms) * 16; }

        @Override public String toString() {
            return container + " faixa " + trackId + " " + codec + " " + channels + "ch " + lang + " ~" + (int) estKbps + "kbps: " + packets + " pacotes, "
                    + bytes + " B em " + requests + " pedidos (índice " + indexBytes + " B em " + indexRequests + "), " + wallMs + " ms";
        }
    }

    public static final class Handle {
        private final RangeSource.Counting ctr;
        private final Demux dx;
        private final Track chosen;
        private final Policy pol;
        private final AtomicBoolean cancel = new AtomicBoolean();
        private boolean indexCharged;
        public final long openBytes, openRequests;

        Handle(RangeSource.Counting ctr, Demux dx, Policy pol, long ob, long orq) throws IOException {
            this.ctr = ctr; this.dx = dx; this.pol = pol; this.openBytes = ob; this.openRequests = orq;
            this.chosen = Codecs.choose(dx.audioTracks(), pol);
            if (chosen == null) throw new Unsupported("nenhuma faixa de áudio utilizável (" + dx.audioTracks().size() + " faixas)");
        }

        public String container() { return dx.name(); }
        public Track track() { return chosen; }
        public List<Track> tracks() { return Collections.unmodifiableList(dx.audioTracks()); }
        public long durationMs() { return dx.durationMs(); }
        public long totalBytes() { return ctr.bytes(); }
        public long totalRequests() { return ctr.requests(); }
        public void cancel() { cancel.set(true); }

        /** escreve em `out` o Matroska mínimo com os pacotes de [t0, t1]; uma janela de cada vez por Handle */
        public synchronized Result extract(long t0Ms, long t1Ms, File out) throws IOException {
            cancel.set(false);
            long t0 = System.nanoTime();
            long b0 = ctr.bytes(), r0 = ctr.requests();
            ctr.setMaxRequests(r0 + pol.maxRequests);
            Mkv.Stats st = new Mkv.Stats();
            List<Mkv.Blk> blocks = dx.collect(chosen, t0Ms, t1Ms, pol, cancel, st);
            if (cancel.get()) throw new IOException("cancelado");
            if (blocks.isEmpty()) throw new Unsupported("nenhum pacote de áudio em [" + t0Ms + ", " + t1Ms + "] ms");
            long payload = 0;
            for (Mkv.Blk b : blocks) payload += b.payload.length;
            if (payload > pol.maxAudioBytes) throw new Unsupported("áudio demasiado pesado para a janela (" + payload / 1024 + " KB)");
            // a janela tem de estar coberta e sem buracos
            long scale = dx.scaleNs();
            long firstMs = blocks.get(0).ticks * scale / 1_000_000L, lastMs = blocks.get(blocks.size() - 1).ticks * scale / 1_000_000L;
            if (firstMs > t0Ms + 400 && firstMs > 0) throw new Unsupported("os pacotes só começam em " + firstMs + " ms (pedido " + t0Ms + ")");
            if (lastMs < t1Ms - 400) throw new Unsupported("os pacotes acabam em " + lastMs + " ms (pedido " + t1Ms + ")");
            long maxHole = 0, prev = -1;
            for (Mkv.Blk b : blocks) {
                long ms = b.ticks * scale / 1_000_000L;
                if (prev >= 0) maxHole = Math.max(maxHole, ms - prev);
                prev = ms;
            }
            if (maxHole > pol.maxHoleMs) throw new Unsupported("lacuna de " + maxHole + " ms entre pacotes");
            long base = MiniMkv.write(out, dx.desc(chosen), blocks);
            // duração do último pacote: a mediana dos intervalos
            long[] ds = new long[Math.max(0, blocks.size() - 1)];
            for (int i = 0; i < ds.length; i++) ds[i] = blocks.get(i + 1).ticks - blocks.get(i).ticks;
            Arrays.sort(ds);
            long lastDur = ds.length == 0 ? dx.scaleNs() > 0 ? 21_000_000L / dx.scaleNs() : 21 : ds[ds.length / 2];
            Result r = new Result();
            r.file = out;
            r.container = dx.name(); r.codec = chosen.codec; r.lang = chosen.lang; r.trackName = chosen.name;
            r.trackId = chosen.id; r.channels = chosen.channels; r.estKbps = chosen.estKbps;
            r.baseUs = dx.ticksToUs(base);
            r.t0Ms = t0Ms; r.t1Ms = t1Ms;
            r.baseUsF = r.baseUs;
            r.endUs = dx.ticksToUs(blocks.get(blocks.size() - 1).ticks + lastDur);
            fit(r, blocks, dx);
            if (chosen.codecDelayNs > 0 && "opus".equals(chosen.codec)) { r.baseUsF -= chosen.codecDelayNs / 1000.0; r.endUs -= chosen.codecDelayNs / 1000.0; }   // só Opus: é o que o ffmpeg e o descodificador fazem; o MKV do ffmpeg também põe CodecDelay em AAC/MP3/AC3 (+22 ms) e esses ninguém desconta
            r.packets = blocks.size();
            r.bytes = ctr.bytes() - b0; r.requests = ctr.requests() - r0;
            if (!indexCharged) { r.indexBytes = openBytes; r.indexRequests = openRequests; indexCharged = true; }
            r.audioPayloadBytes = payload;
            r.segments = st.segments; r.viaCues = st.viaCues;
            r.wallMs = (System.nanoTime() - t0) / 1_000_000L;
            return r;
        }
    }

    /** ajusta tempo = a + i*d aos blocos (mínimos quadrados); se o resíduo couber no arredondamento do contentor, usa a recta como início e fim reais */
    static void fit(Result r, List<Mkv.Blk> blocks, Demux dx) {
        int n = blocks.size();
        if (n < 8) return;
        double sx = 0, sy = 0, sxx = 0, sxy = 0;
        double[] y = new double[n];
        for (int i = 0; i < n; i++) {
            y[i] = blocks.get(i).ticks * (dx.scaleNs() / 1000.0);
            sx += i; sy += y[i]; sxx += (double) i * i; sxy += i * y[i];
        }
        double den = n * sxx - sx * sx;
        if (den == 0) return;
        double d = (n * sxy - sx * sy) / den, a = (sy - d * sx) / n;
        double max = 0;
        for (int i = 0; i < n; i++) max = Math.max(max, Math.abs(y[i] - (a + d * i)));
        double tol = 0.75 * dx.scaleNs() / 1000.0 + 20;
        r.fitMaxResUs = max;
        if (max > tol || d <= 0) { r.fitMaxResUs = -max; return; }
        r.baseUsF = a;
        r.endUs = a + d * n;
    }

    /** abre o ficheiro (lê só o índice). Unsupported/IOException = usar o caminho antigo */
    public static Handle open(RangeSource raw, Policy pol) throws IOException {
        RangeSource.Counting c = raw instanceof RangeSource.Counting ? (RangeSource.Counting) raw : new RangeSource.Counting(raw);
        long b0 = c.bytes(), r0 = c.requests();
        long len = c.length();
        if (len < 1024) throw new Unsupported("ficheiro pequeno demais");
        byte[] head = c.read(0, 16);
        Demux dx;
        if (head.length >= 4 && (head[0] & 0xff) == 0x1A && (head[1] & 0xff) == 0x45 && (head[2] & 0xff) == 0xDF && (head[3] & 0xff) == 0xA3) dx = Mkv.open(c, len);
        else if (head.length >= 12 && isBoxType(head)) dx = Mp4.open(c, len);
        else throw new Unsupported("contentor desconhecido");
        return new Handle(c, dx, pol, c.bytes() - b0, c.requests() - r0);
    }

    private static boolean isBoxType(byte[] h) {
        String t = new String(h, 4, 4, java.nio.charset.StandardCharsets.ISO_8859_1);
        return t.equals("ftyp") || t.equals("moov") || t.equals("mdat") || t.equals("free") || t.equals("wide") || t.equals("skip") || t.equals("pnot");
    }

    /** só para a tabela do relatório: faixas legíveis */
    public static String describe(List<Track> ts) {
        List<String> l = new ArrayList<>();
        for (Track t : ts) l.add(t.toString());
        return String.join(" | ", l);
    }
}
