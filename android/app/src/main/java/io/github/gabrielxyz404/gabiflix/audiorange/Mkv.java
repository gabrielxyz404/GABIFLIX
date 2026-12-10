package io.github.gabrielxyz404.gabiflix.audiorange;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Matroska/WebM: lê o índice (EBML, SeekHead, Info, Tracks, Cues) e depois, para uma janela [t0, t1], percorre os Clusters lendo só
 * cabeçalhos (ID + tamanho + número da faixa) e fica só com os blocos da faixa de áudio escolhida. Os blocos de vídeo ficam por
 * transferir quando são grandes (ver {@link AudioOnlyRange.Policy#gapBytes}); os pequenos lêem-se de passagem para não fazer um pedido por quadro.
 */
final class Mkv implements Demux {
    /** um bloco de áudio tal como está no ficheiro (lacing incluído), sem o número da faixa */
    static final class Blk {
        long ticks;          // tempo absoluto do bloco em unidades de TimestampScale
        int flags;           // byte de flags do bloco (lacing nos bits 1-2)
        byte[] payload;      // o que vem depois das flags (cabeçalho de lacing + quadros)
        byte[] groupExtra;   // BlockGroup: os outros filhos (BlockDuration, DiscardPadding...) já codificados; null = SimpleBlock
    }

    final RangeSource src;
    final long len;
    long segStart, segEnd;
    long scaleNs = 1_000_000;
    double durTicks = -1;
    final List<Track> audio = new ArrayList<>();
    /** números das faixas de vídeo: os blocos delas são os grandes que se saltam; os das outras faixas (áudio, legendas) são pequenos e vêm juntos */
    final java.util.Set<Long> video = new java.util.HashSet<>();
    long cuesAbs = -1, firstCluster = -1;
    boolean webm;
    // índice dos Cues: tempo (ticks), posição absoluta do Cluster e posição relativa do bloco (-1 = não diz)
    long[] cueT = new long[0], cueCl = new long[0], cueRel = new long[0];
    int nCues;
    boolean cuesLoaded;
    private final Map<Integer, Long> seek = new HashMap<>();

    private Mkv(RangeSource src, long len) { this.src = src; this.len = len; }

    long msToTicks(long ms) { return ms * 1_000_000L / scaleNs; }
    @Override public long ticksToUs(long t) { return t * scaleNs / 1000L; }
    @Override public long durationMs() { return durTicks < 0 ? -1 : (long) (durTicks * scaleNs / 1e6); }
    @Override public String name() { return webm ? "webm" : "mkv"; }
    @Override public List<Track> audioTracks() { return audio; }
    @Override public long scaleNs() { return scaleNs; }

    @Override public MiniMkv.Desc desc(Track t) {
        MiniMkv.Desc d = new MiniMkv.Desc();
        d.codecId = t.codecId;
        d.codecPrivate = t.codecPrivate;
        d.extra = t.mkvExtra;
        d.channels = t.channels;
        d.rate = t.rate;
        d.scaleNs = scaleNs;
        if ("opus".equals(t.codec)) {   // o contentor pequeno começa a meio do fluxo: nada de deitar fora o pre-skip (senão o início deslocava-se 6,5 ms)
            if (d.codecPrivate != null && d.codecPrivate.length >= 12 && d.codecPrivate[0] == 'O') { d.codecPrivate = d.codecPrivate.clone(); d.codecPrivate[10] = 0; d.codecPrivate[11] = 0; }
            d.extra = dropElements(d.extra, Ebml.CODECDELAY);
        }
        return d;
    }

    static byte[] dropElements(byte[] extra, final int drop) {
        if (extra == null) return null;
        final ByteArrayOutputStream o = new ByteArrayOutputStream();
        try { Ebml.children(extra, 0, extra.length, (id, off, sz) -> { if (id != drop) Ebml.element(o, id, Arrays.copyOfRange(extra, off, off + sz)); }); } catch (IOException e) { return extra; }
        return o.toByteArray();
    }

    // ------------------------------------------------------------------------------------------------------------ índice

    static Mkv open(RangeSource src, long len) throws IOException {
        Mkv m = new Mkv(src, len);
        Win w = new Win(src, len);
        Ebml.Hdr e = Ebml.hdr(w, 0, 32768);
        if (e.id != Ebml.EBML || e.size < 0) throw new AudioOnlyRange.Unsupported("não é Matroska/WebM");
        byte[] eh = readAll(w, e);
        final String[] doc = {""};
        Ebml.children(eh, 0, eh.length, (id, off, sz) -> { if (id == Ebml.DOCTYPE) doc[0] = Ebml.strOf(eh, off, sz); });
        m.webm = doc[0].equals("webm");
        long pos = e.end();
        Ebml.Hdr s = Ebml.hdr(w, pos, 4096);
        if (s.id != Ebml.SEGMENT) throw new AudioOnlyRange.Unsupported("sem Segment");
        m.segStart = s.dataStart;
        m.segEnd = s.size < 0 ? len : Math.min(len, s.end());
        pos = m.segStart;
        boolean haveTracks = false, haveInfo = false;
        while (pos < m.segEnd) {
            Ebml.Hdr h = Ebml.hdr(w, pos, 4096);
            if (h.size < 0 && h.id != Ebml.CLUSTER) break;
            if (h.id == Ebml.CLUSTER) { m.firstCluster = h.pos; break; }
            switch (h.id) {
                case Ebml.SEEKHEAD: m.parseSeekHead(readAll(w, h)); break;
                case Ebml.INFO: m.parseInfo(readAll(w, h)); haveInfo = true; break;
                case Ebml.TRACKS: m.parseTracks(readAll(w, h)); haveTracks = true; break;
                case Ebml.CUES: if (m.cuesAbs < 0) m.cuesAbs = h.pos; break;
                default: break;
            }
            pos = h.end();
        }
        // Tracks/Info/Cues que ficaram depois do primeiro Cluster: o SeekHead diz onde
        if (!haveTracks) {
            Long p = m.seek.get(Ebml.TRACKS);
            if (p != null) { Ebml.Hdr h = Ebml.hdr(w, m.segStart + p, 4096); if (h.id == Ebml.TRACKS && h.size >= 0) { m.parseTracks(readAll(w, h)); haveTracks = true; } }
        }
        if (!haveInfo) {
            Long p = m.seek.get(Ebml.INFO);
            if (p != null) { Ebml.Hdr h = Ebml.hdr(w, m.segStart + p, 4096); if (h.id == Ebml.INFO && h.size >= 0) m.parseInfo(readAll(w, h)); }
        }
        if (m.cuesAbs < 0) { Long p = m.seek.get(Ebml.CUES); if (p != null) m.cuesAbs = m.segStart + p; }
        if (!haveTracks) throw new AudioOnlyRange.Unsupported("sem Tracks");
        if (m.firstCluster < 0) {
            Long p = m.seek.get(Ebml.CLUSTER);
            m.firstCluster = p != null ? m.segStart + p : m.segStart;
        }
        return m;
    }

    private static byte[] readAll(Win w, Ebml.Hdr h) throws IOException {
        if (h.size < 0 || h.size > (64L << 20)) throw new AudioOnlyRange.Unsupported("elemento grande demais (" + h.size + ")");
        if (h.size == 0) return new byte[0];
        w.need(h.dataStart, (int) h.size, (int) h.size);
        return w.copy(h.dataStart, (int) h.size);
    }

    private void parseSeekHead(byte[] b) throws IOException {
        Ebml.children(b, 0, b.length, (id, off, sz) -> {
            if (id != Ebml.SEEK) return;
            final long[] v = {-1, -1};
            Ebml.children(b, off, off + sz, (i2, o2, s2) -> {
                if (i2 == Ebml.SEEKID) v[0] = Ebml.uintOf(b, o2, s2);
                else if (i2 == Ebml.SEEKPOS) v[1] = Ebml.uintOf(b, o2, s2);
            });
            if (v[0] >= 0 && v[1] >= 0) seek.putIfAbsent((int) v[0], v[1]);
        });
    }

    private void parseInfo(byte[] b) throws IOException {
        Ebml.children(b, 0, b.length, (id, off, sz) -> {
            if (id == Ebml.TIMESCALE) scaleNs = Math.max(1, Ebml.uintOf(b, off, sz));
            else if (id == Ebml.DURATION) durTicks = Ebml.floatOf(b, off, sz);
        });
    }

    private void parseTracks(byte[] b) throws IOException {
        Ebml.children(b, 0, b.length, (id, off, sz) -> {
            if (id != Ebml.TRACKENTRY) return;
            final Track t = new Track();
            final int[] type = {0};
            final ByteArrayOutputStream extra = new ByteArrayOutputStream();
            final boolean[] hasDefaultFlag = {false};
            Ebml.children(b, off, off + sz, (i2, o2, s2) -> {
                switch (i2) {
                    case Ebml.TRACKNUMBER: t.id = (int) Ebml.uintOf(b, o2, s2); break;
                    case Ebml.TRACKTYPE: type[0] = (int) Ebml.uintOf(b, o2, s2); break;
                    case Ebml.CODECID: t.codecId = Ebml.strOf(b, o2, s2); break;
                    case Ebml.CODECPRIVATE: t.codecPrivate = Arrays.copyOfRange(b, o2, o2 + s2); break;
                    case Ebml.LANGUAGE: if (t.lang.isEmpty()) t.lang = Ebml.strOf(b, o2, s2); break;
                    case Ebml.LANGBCP: t.lang = Ebml.strOf(b, o2, s2); break;
                    case Ebml.NAME: t.name = Ebml.strOf(b, o2, s2); break;
                    case Ebml.FLAGDEFAULT: t.def = Ebml.uintOf(b, o2, s2) != 0; break;
                    case Ebml.FLAGFORCED: t.forced = Ebml.uintOf(b, o2, s2) != 0; break;
                    case Ebml.FLAGORIGINAL: t.original = Ebml.uintOf(b, o2, s2) != 0; break;
                    case Ebml.FLAGCOMMENTARY: t.commentary = Ebml.uintOf(b, o2, s2) != 0; break;
                    case Ebml.FLAGHEARING: case Ebml.FLAGVISUAL: if (Ebml.uintOf(b, o2, s2) != 0) t.impaired = true; break;
                    case Ebml.FLAGENABLED: t.enabled = Ebml.uintOf(b, o2, s2) != 0; break;
                    case Ebml.DEFAULTDUR: t.defaultDurNs = Ebml.uintOf(b, o2, s2); break;
                    case Ebml.AUDIO:
                        Ebml.children(b, o2, o2 + s2, (i3, o3, s3) -> {
                            if (i3 == Ebml.SAMPFREQ) t.rate = Ebml.floatOf(b, o3, s3);
                            else if (i3 == Ebml.CHANNELS) t.channels = (int) Ebml.uintOf(b, o3, s3);
                        });
                        Ebml.element(extra, Ebml.AUDIO, Arrays.copyOfRange(b, o2, o2 + s2));
                        break;
                    case Ebml.CODECDELAY: case Ebml.SEEKPREROLL:
                        if (i2 == Ebml.CODECDELAY) t.codecDelayNs = Ebml.uintOf(b, o2, s2);
                        Ebml.element(extra, i2, Arrays.copyOfRange(b, o2, o2 + s2));
                        break;
                    case Ebml.CONTENTENCODINGS:
                        if (containsId(b, o2, o2 + s2, Ebml.CONTENTENCRYPTION)) t.encrypted = true;
                        Ebml.element(extra, i2, Arrays.copyOfRange(b, o2, o2 + s2));
                        break;
                    default: break;
                }
            });
            if (type[0] == 1) video.add((long) t.id);
            if (type[0] != 2) return;
            t.codec = Codecs.fromMkv(t.codecId);
            t.mkvExtra = extra.toByteArray();
            t.estKbps = Codecs.estKbps(t.codec, t.channels, t.rate);
            audio.add(t);
        });
    }

    private static boolean containsId(byte[] b, int from, int to, int want) throws IOException {
        final boolean[] r = {false};
        Ebml.children(b, from, to, (id, off, sz) -> {
            if (id == want) r[0] = true;
            else if (id == Ebml.CONTENTENCODING) { try { if (containsId(b, off, off + sz, want)) r[0] = true; } catch (IOException ignored) { } }
        });
        return r[0];
    }

    /** carrega os Cues (uma vez por ficheiro). false = o ficheiro não os tem (ou estão partidos): usa a bisseção */
    synchronized boolean loadCues() {
        if (cuesLoaded) return nCues > 0;
        cuesLoaded = true;
        if (cuesAbs < 0) return false;
        try {
            Win w = new Win(src, len);
            Ebml.Hdr h = Ebml.hdr(w, cuesAbs, 64);
            if (h.id != Ebml.CUES || h.size <= 0 || h.size > (64L << 20)) return false;
            byte[] b = readAll(w, h);
            final long[][] a = {new long[1024], new long[1024], new long[1024]};
            final int[] n = {0};
            Ebml.children(b, 0, b.length, (id, off, sz) -> {
                if (id != Ebml.CUEPOINT) return;
                final long[] v = {-1, -1, -1};   // tempo, cluster, rel
                Ebml.children(b, off, off + sz, (i2, o2, s2) -> {
                    if (i2 == Ebml.CUETIME) v[0] = Ebml.uintOf(b, o2, s2);
                    else if (i2 == Ebml.CUETRACKPOS && v[1] < 0) {
                        Ebml.children(b, o2, o2 + s2, (i3, o3, s3) -> {
                            if (i3 == Ebml.CUECLUSTERPOS) v[1] = Ebml.uintOf(b, o3, s3);
                            else if (i3 == Ebml.CUEREL) v[2] = Ebml.uintOf(b, o3, s3);
                        });
                    }
                });
                if (v[0] < 0 || v[1] < 0) return;
                if (n[0] == a[0].length) for (int k = 0; k < 3; k++) a[k] = Arrays.copyOf(a[k], n[0] * 2);
                a[0][n[0]] = v[0]; a[1][n[0]] = segStart + v[1]; a[2][n[0]] = v[2];
                n[0]++;
            });
            if (n[0] == 0) return false;
            // ordena por tempo (os muxers escrevem por ordem, mas não custa)
            Integer[] idx = new Integer[n[0]];
            for (int i = 0; i < idx.length; i++) idx[i] = i;
            Arrays.sort(idx, Comparator.comparingLong((Integer i) -> a[0][i]).thenComparingLong(i -> a[1][i]).thenComparingLong(i -> a[2][i]));
            cueT = new long[n[0]]; cueCl = new long[n[0]]; cueRel = new long[n[0]];
            for (int i = 0; i < idx.length; i++) { cueT[i] = a[0][idx[i]]; cueCl[i] = a[1][idx[i]]; cueRel[i] = a[2][idx[i]]; }
            nCues = n[0];
            return true;
        } catch (IOException | RuntimeException e) {
            nCues = 0;
            return false;
        }
    }

    // ------------------------------------------------------------------------------------------------------------ percurso

    private static final class Cl { long abs, dataStart, end = -1, ts = -1; }
    private static final class Seg { Cl cl; long start; long end = -1; }

    private Cl readCluster(Win w, long abs) throws IOException {
        Ebml.Hdr h = Ebml.hdr(w, abs, 96);
        if (h.id != Ebml.CLUSTER) throw new IOException("sem Cluster em " + abs);
        Cl c = new Cl();
        c.abs = abs; c.dataStart = h.dataStart; c.end = h.end();
        long p = h.dataStart;
        for (int i = 0; i < 6 && p < len; i++) {   // o Timestamp costuma ser o primeiro filho (depois de um Void/CRC, no máximo)
            Ebml.Hdr k = Ebml.hdr(w, p, 96);
            if (k.id == Ebml.CTS) { w.need(k.dataStart, (int) k.size, 96); c.ts = w.uint(k.dataStart, (int) k.size); break; }
            if (k.id != Ebml.VOID && k.id != Ebml.CRC32 && k.id != 0xA7 && k.id != 0xAB) break;
            p = k.end();
        }
        if (c.ts < 0) throw new IOException("Cluster sem Timestamp em " + abs);
        return c;
    }

    /** o Cluster mais próximo (para trás) cujo tempo é <= tTicks, procurado sem Cues: bisseção por posição interpolada (custa umas centenas de KB por passo) */
    private Cl bisect(Win w, long tTicks, AtomicBoolean cancel) throws IOException {
        long loPos = firstCluster, hiPos = segEnd;
        Cl best = readCluster(w, firstCluster);
        if (best.ts >= tTicks) return best;
        double hiT = durTicks > 0 ? durTicks : -1;
        for (int it = 0; it < 14 && hiPos - loPos > (768 << 10); it++) {
            if (cancel.get()) throw new IOException("cancelado");
            long mid;
            if (hiT > best.ts) mid = loPos + (long) ((hiPos - loPos) * Math.min(0.98, Math.max(0.02, (tTicks - best.ts) / (hiT - best.ts))));
            else mid = loPos + (hiPos - loPos) / 2;
            Cl c = findClusterFrom(w, mid, hiPos);
            if (c == null) { hiPos = mid; continue; }
            if (c.ts <= tTicks) { best = c; loPos = c.abs + 1; } else { hiPos = c.abs; hiT = c.ts; }
        }
        // acerta de Cluster em Cluster (um pedido pequeno cada)
        for (int i = 0; i < 64 && best.end > 0 && best.end + 16 < len; i++) {
            if (cancel.get()) throw new IOException("cancelado");
            Ebml.Hdr nx = Ebml.hdr(w, best.end, 96);
            if (nx.id != Ebml.CLUSTER) break;
            Cl c = readCluster(w, best.end);
            if (c.ts > tTicks) break;
            best = c;
        }
        return best;
    }

    /** procura um Cluster válido a partir de `from` (lendo até ~2 MB); null se não houver antes de `limit` */
    private Cl findClusterFrom(Win w, long from, long limit) throws IOException {
        long pos = from;
        for (int round = 0; round < 6 && pos < limit; round++) {
            int n = (int) Math.min(384 * 1024, limit - pos);
            if (n < 16) return null;
            w.need(pos, n, n);
            for (long p = pos; p + 16 < pos + n; p++) {
                if (w.u8(p) == 0x1F && w.u8(p + 1) == 0x43 && w.u8(p + 2) == 0xB6 && w.u8(p + 3) == 0x75) {
                    try {
                        Cl c = readCluster(w, p);
                        // confirma: o que vem depois do Cluster tem de ser outro Cluster (ou um elemento de nível 1)
                        if (c.end > 0 && c.end + 8 < len) {
                            Ebml.Hdr nx = Ebml.hdr(new Win(src, len), c.end, 32);   // janela à parte: a de varrimento não pode mexer
                            if (!Ebml.level1(nx.id)) continue;
                        }
                        return c;
                    } catch (IOException ignored) { }
                }
            }
            pos += n - 16;
        }
        return null;
    }

    private List<Seg> plan(Win w, long tLo, long tHi, AudioOnlyRange.Policy pol, AtomicBoolean cancel) throws IOException {
        List<Seg> segs = new ArrayList<>();
        if (loadCues()) {
            int i0 = 0;
            long want = tLo - msToTicks(pol.cueSlackMs);
            // último cue com tempo <= want
            int lo = 0, hi = nCues - 1;
            while (lo <= hi) { int mid = (lo + hi) >>> 1; if (cueT[mid] <= want) { i0 = mid; lo = mid + 1; } else hi = mid - 1; }
            // pontos de partida distintos (cluster, bloco)
            List<long[]> pts = new ArrayList<>();
            for (int i = i0; i < nCues && cueT[i] <= tHi; i++) {
                long[] last = pts.isEmpty() ? null : pts.get(pts.size() - 1);
                if (last != null && last[0] == cueCl[i] && last[1] == cueRel[i]) continue;
                pts.add(new long[]{cueCl[i], cueRel[i]});
            }
            if (pts.isEmpty()) pts.add(new long[]{cueCl[i0], cueRel[i0]});
            Map<Long, Cl> cls = new HashMap<>();
            for (long[] p : pts) {
                Cl c = cls.get(p[0]);
                if (c == null) { c = readCluster(w, p[0]); cls.put(p[0], c); }
                long start = p[1] >= 0 ? c.dataStart + p[1] : c.dataStart;
                if (!segs.isEmpty() && start <= segs.get(segs.size() - 1).start) continue;   // só posições a crescer
                Seg s = new Seg();
                s.cl = c; s.start = start;
                if (!segs.isEmpty()) segs.get(segs.size() - 1).end = start;
                segs.add(s);
            }
            // os Cues dizem tempos de quadros-chave do vídeo; confere que o primeiro ponto cai antes do começo pedido
            if (segs.get(0).cl.ts > tLo && i0 > 0) throw new IOException("Cues incoerentes");
            return segs;
        }
        Cl c = bisect(w, tLo - msToTicks(1500), cancel);
        Seg s = new Seg();
        s.cl = c; s.start = c.dataStart;
        segs.add(s);
        return segs;
    }

    /** estatísticas da última recolha */
    static final class Stats { int segments, blocksSeen, audioBlocks; boolean viaCues; }

    @Override public List<Blk> collect(final Track tr, long t0Ms, long t1Ms, final AudioOnlyRange.Policy pol, final AtomicBoolean cancel, final Stats st) throws IOException {
        final long tLo = msToTicks(Math.max(0, t0Ms - pol.preRollMs)), tHi = msToTicks(t1Ms + pol.postRollMs);
        Win pw = new Win(src, len);
        List<Seg> segs = plan(pw, tLo, tHi, pol, cancel);
        st.segments = segs.size();
        st.viaCues = nCues > 0;
        int th = Math.max(1, Math.min(pol.threads, segs.size()));
        final List<List<Blk>> outs = new ArrayList<>();
        if (th == 1) {
            for (Seg s : segs) outs.add(walk(s, tr, tLo, tHi, pol, cancel, st));
        } else {
            ExecutorService ex = Executors.newFixedThreadPool(th, r -> { Thread t = new Thread(r, "audiorange"); t.setDaemon(true); return t; });
            try {
                List<Future<List<Blk>>> fs = new ArrayList<>();
                for (final Seg s : segs) fs.add(ex.submit((Callable<List<Blk>>) () -> walk(s, tr, tLo, tHi, pol, cancel, st)));
                for (Future<List<Blk>> f : fs) {
                    try { outs.add(f.get()); }
                    catch (ExecutionException e) {
                        cancel.set(true);
                        Throwable c = e.getCause();
                        if (c instanceof IOException) throw (IOException) c;
                        throw new IOException(String.valueOf(c), c);
                    } catch (InterruptedException e) { cancel.set(true); Thread.currentThread().interrupt(); throw new IOException("interrompido"); }
                }
            } finally { ex.shutdownNow(); }
        }
        List<Blk> all = new ArrayList<>();
        for (List<Blk> l : outs) all.addAll(l);
        all.sort(Comparator.comparingLong(b -> b.ticks));
        // blocos repetidos (dois segmentos a tocar-se no mesmo bloco): fica um só
        List<Blk> r = new ArrayList<>(all.size());
        for (Blk b : all) {
            Blk p = r.isEmpty() ? null : r.get(r.size() - 1);
            if (p != null && p.ticks == b.ticks && Arrays.equals(p.payload, b.payload)) continue;
            r.add(b);
        }
        return r;
    }

    private List<Blk> walk(Seg seg, Track tr, long tLo, long tHi, AudioOnlyRange.Policy pol, AtomicBoolean cancel, Stats st) throws IOException {
        final List<Blk> out = new ArrayList<>();
        Win w = new Win(src, len);
        long pos = seg.start;
        long clTs = seg.cl.ts, clEnd = seg.cl.end;
        boolean inCl = true;
        int probe = Math.max(256, pol.readAhead);
        // o áudio que vem de seguida a cada bloco de vídeo saltado: aprende-se o tamanho típico do grupo e o pedido já o leva todo (+ o cabeçalho do bloco seguinte)
        double grpEw = -1;
        long aud = 0;
        int seen = 0;
        while (!cancel.get()) {
            if (seg.end >= 0 && pos >= seg.end) break;
            if (pos >= segEnd) break;
            w.dropBefore(pos);
            Ebml.Hdr h = Ebml.hdr(w, pos, probe);
            if (inCl && Ebml.level1(h.id)) inCl = false;   // fim de um Cluster de tamanho desconhecido
            if (!inCl) {
                if (h.id == Ebml.CLUSTER) { inCl = true; clTs = -1; clEnd = h.end(); pos = h.dataStart; continue; }
                if (h.size < 0) break;
                pos = h.end();
                continue;
            }
            if (h.size < 0) throw new IOException("elemento de tamanho desconhecido dentro do Cluster em " + pos);
            if (h.id == Ebml.CTS) {
                w.need(h.dataStart, (int) h.size, probe);
                clTs = w.uint(h.dataStart, (int) h.size);
                pos = h.end();
            } else if (h.id == Ebml.SIMPLEBLOCK || h.id == Ebml.BLOCKGROUP) {
                seen++;
                boolean grp = h.id == Ebml.BLOCKGROUP;
                long bd = h.dataStart, be = h.end();       // onde está o Block e onde acaba
                long[] hdr = new long[3];                  // faixa, tempo relativo, flags
                if (grp) {
                    int peek = (int) Math.min(h.size, 64);
                    w.need(h.dataStart, peek, probe);
                    long q = h.dataStart;
                    long lim = h.dataStart + peek;
                    boolean found = false;
                    while (q < lim) {
                        Ebml.Hdr k;
                        try { k = Ebml.hdr(w, q, 16); } catch (IOException e) { break; }
                        if (k.id == Ebml.BLOCK && k.size >= 0) { bd = k.dataStart; be = k.end(); found = true; break; }
                        if (k.size < 0) break;
                        q = k.end();
                    }
                    if (!found) {
                        if (h.size > 65536) { pos = h.end(); continue; }
                        w.need(h.dataStart, (int) h.size, (int) h.size);
                        long q2 = h.dataStart;
                        while (q2 < h.end()) {
                            Ebml.Hdr k = Ebml.hdr(w, q2, 16);
                            if (k.id == Ebml.BLOCK && k.size >= 0) { bd = k.dataStart; be = k.end(); found = true; break; }
                            q2 = k.end();
                        }
                        if (!found) { pos = h.end(); continue; }
                    }
                }
                w.need(bd, (int) Math.min(be - bd, 12), probe);
                int tl = Ebml.sizeLen(w.u8(bd));
                if (tl == 0) throw new IOException("faixa inválida no bloco em " + bd);
                w.need(bd, tl + 3, probe);
                long trk = w.u8(bd) & (0xff >> tl);
                for (int i = 1; i < tl; i++) trk = trk << 8 | w.u8(bd + i);
                int rel = (short) ((w.u8(bd + tl) << 8) | w.u8(bd + tl + 1));
                int flags = w.u8(bd + tl + 2);
                long ticks = (clTs < 0 ? 0 : clTs) + rel;
                if (trk == tr.id) {
                    if (ticks > tHi) break;
                    if (ticks >= tLo) {
                        // o bloco inteiro (e, se for BlockGroup, o grupo todo)
                        long fs = grp ? h.pos : bd, fe = grp ? h.end() : be;
                        w.need(fs, (int) (fe - fs), (int) (fe - fs) + probe);
                        Blk b = new Blk();
                        b.ticks = ticks; b.flags = flags;
                        b.payload = w.copy(bd + tl + 3, (int) (be - (bd + tl + 3)));
                        if (grp) {
                            ByteArrayOutputStream ex = new ByteArrayOutputStream();
                            long q = h.dataStart;
                            while (q < h.end()) {
                                Ebml.Hdr k = Ebml.hdr(w, q, 16);
                                if (k.id != Ebml.BLOCK && k.size >= 0) Ebml.element(ex, k.id, w.copy(k.dataStart, (int) k.size));
                                if (k.size < 0) break;
                                q = k.end();
                            }
                            b.groupExtra = ex.toByteArray();
                        }
                        out.add(b);
                        aud += h.total();
                        pos = h.end();
                        if (clEnd >= 0 && pos >= clEnd) inCl = false;
                        continue;
                    }
                }
                if (video.contains(trk)) {
                    // vídeo: aprende quanto "não-vídeo" (todas as faixas de áudio, legendas) vem entre dois blocos de vídeo; o pedido que segue um salto já o leva todo
                    if (aud > 0) { grpEw = grpEw < 0 ? aud : 0.7 * grpEw + 0.3 * aud; probe = (int) Math.max(pol.readAhead, Math.min(32768, pol.aheadFactor * grpEw + 48)); }
                    aud = 0;
                } else aud += h.total();
                pos = h.end();
            } else {
                pos = h.end();
            }
            if (clEnd >= 0 && pos >= clEnd) inCl = false;
        }
        synchronized (st) { st.blocksSeen += seen; st.audioBlocks += out.size(); }
        return out;
    }
}
