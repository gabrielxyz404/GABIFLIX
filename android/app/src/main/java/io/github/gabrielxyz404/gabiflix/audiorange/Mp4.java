package io.github.gabrielxyz404.gabiflix.audiorange;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * MP4/MOV: lê o moov (que pode estar no fim do ficheiro) só nas partes da faixa de áudio (mdhd, stsd, stts, stsc e os CABEÇALHOS de stsz/stco/co64: as tabelas
 * grandes lêem-se por intervalo, só as entradas da janela) e depois pede só os bytes das amostras de áudio da janela, juntando intervalos próximos.
 * Os pacotes seguem para o mesmo contentor mínimo que o Matroska. MP4 fragmentado (moof) não: cai no caminho antigo.
 */
final class Mp4 implements Demux {
    private static final int FTYP = fcc("ftyp"), MOOV = fcc("moov"), MVHD = fcc("mvhd"), TRAK = fcc("trak"), TKHD = fcc("tkhd"), EDTS = fcc("edts"), ELST = fcc("elst"),
            MDIA = fcc("mdia"), MDHD = fcc("mdhd"), HDLR = fcc("hdlr"), MINF = fcc("minf"), STBL = fcc("stbl"), STSD = fcc("stsd"), STTS = fcc("stts"),
            STSC = fcc("stsc"), STSZ = fcc("stsz"), STZ2 = fcc("stz2"), STCO = fcc("stco"), CO64 = fcc("co64"), MVEX = fcc("mvex"), SOUN = fcc("soun"),
            ESDS = fcc("esds"), DAC3 = fcc("dac3"), DEC3 = fcc("dec3"), DOPS = fcc("dOps"), DFLA = fcc("dfLa"), MOOF = fcc("moof");

    static int fcc(String s) { return s.charAt(0) << 24 | s.charAt(1) << 16 | s.charAt(2) << 8 | s.charAt(3); }

    private static final class Box { long pos, dataStart, end; int type, hdr; }

    /** a faixa de áudio com as posições das tabelas */
    private static final class A {
        Track t = new Track();
        long mediaTs = 48000, movieTs = 1000;
        long mediaTime = 0, emptyMovie = 0;       // lista de edição: início da média usada e atraso vazio (unidades do filme)
        int[] sttsCount = new int[0], sttsDelta = new int[0];
        long[] sttsCum = new long[0];             // amostras acumuladas antes de cada entrada
        long[] sttsTime = new long[0];            // tempo (dts) acumulado antes de cada entrada
        long totalSamples;
        int[] stscFirst = new int[0], stscN = new int[0];
        long szEntries, szCount; int szFixed; int szField = 32;
        long coEntries, coCount; boolean co64;
        byte[] cp; String mkvCodecId; byte[] extra; int fourcc;
    }

    private final RangeSource src;
    private final long len;
    private final List<A> as = new ArrayList<>();
    private final List<Track> tracks = new ArrayList<>();
    private long movieTs = 1000, movieDur = -1;
    /** porque é que faixas de áudio ficaram de fora (para o registo) */
    final List<String> skipped = new ArrayList<>();

    private Mp4(RangeSource src, long len) { this.src = src; this.len = len; }

    @Override public String name() { return "mp4"; }
    @Override public List<Track> audioTracks() { return tracks; }
    @Override public long durationMs() { return movieDur < 0 ? -1 : movieDur * 1000 / Math.max(1, movieTs); }
    @Override public long scaleNs() { return 10_000; }
    @Override public long ticksToUs(long ticks) { return ticks * 10; }

    // ------------------------------------------------------------------------------------------------------------ índice

    private static Box box(Win w, long pos, long limit, int fetch) throws IOException {
        w.need(pos, 16, fetch);
        long avail = Math.min(w.end(), w.fileLen) - pos;
        if (avail < 8) throw new IOException("caixa cortada em " + pos);
        long sz = w.uint(pos, 4);
        int type = (int) w.uint(pos + 4, 4);
        Box b = new Box();
        b.pos = pos; b.type = type; b.hdr = 8;
        if (sz == 1) {
            if (avail < 16) throw new IOException("caixa cortada em " + pos);
            sz = w.uint(pos + 8, 8); b.hdr = 16;
        } else if (sz == 0) sz = limit - pos;
        if (sz < b.hdr || pos + sz > limit + 8) throw new IOException("caixa inválida em " + pos);
        b.dataStart = pos + b.hdr;
        b.end = Math.min(limit, pos + sz);
        return b;
    }

    static Mp4 open(RangeSource src, long len) throws IOException {
        Mp4 m = new Mp4(src, len);
        Win w = new Win(src, len);
        long pos = 0;
        boolean found = false;
        while (pos + 8 <= len) {
            Box b = box(w, pos, len, 16384);
            if (b.type == MOOV) { m.parseMoov(w, b); found = true; break; }
            if (b.type == MOOF) throw new AudioOnlyRange.Unsupported("MP4 fragmentado");
            pos = b.end;
        }
        if (!found) throw new AudioOnlyRange.Unsupported("sem moov");
        if (m.as.isEmpty()) throw new AudioOnlyRange.Unsupported("sem faixa de áudio compatível");
        m.tracks.get(0).def = true;   // MP4 não marca a faixa padrão: a primeira
        return m;
    }

    private void parseMoov(Win w, Box moov) throws IOException {
        long p = moov.dataStart;
        int id = 0;
        while (p + 8 <= moov.end) {
            Box b = box(w, p, moov.end, 8192);
            if (b.type == MVEX) throw new AudioOnlyRange.Unsupported("MP4 fragmentado (mvex)");
            if (b.type == MVHD) {
                w.need(b.dataStart, 32, 64);
                int v = w.u8(b.dataStart);
                if (v == 1) { movieTs = w.uint(b.dataStart + 20, 4); movieDur = w.uint(b.dataStart + 24, 8); }
                else { movieTs = w.uint(b.dataStart + 12, 4); movieDur = w.uint(b.dataStart + 16, 4); }
            } else if (b.type == TRAK) {
                A a = new A();
                a.movieTs = movieTs;
                try { if (parseTrak(w, b, a)) { a.t.id = a.t.id == 0 ? ++id : a.t.id; as.add(a); tracks.add(a.t); } }
                catch (AudioOnlyRange.Unsupported e) { skipped.add(e.getMessage()); /* esta faixa não serve; as outras podem servir */ }
            }
            p = b.end;
        }
    }

    private boolean parseTrak(Win w, Box trak, A a) throws IOException {
        long p = trak.dataStart;
        boolean audio = false;
        while (p + 8 <= trak.end) {
            Box b = box(w, p, trak.end, 4096);
            if (b.type == TKHD) {
                w.need(b.dataStart, 24, 128);
                int v = w.u8(b.dataStart);
                a.t.id = (int) w.uint(b.dataStart + (v == 1 ? 20 : 12), 4);
                a.t.enabled = true;   // o bit "enabled" do tkhd só separa alternativas (ffmpeg desliga as outras línguas): todas servem
            } else if (b.type == EDTS) {
                parseEdts(w, b, a);
            } else if (b.type == MDIA) {
                audio = parseMdia(w, b, a);
            }
            p = b.end;
        }
        if (!audio) return false;
        if (a.sttsCount.length == 0 || a.stscFirst.length == 0 || a.coCount == 0 || (a.szCount == 0)) throw new AudioOnlyRange.Unsupported("tabelas de amostras em falta");
        if (a.mkvCodecId == null) throw new AudioOnlyRange.Unsupported("codec de áudio não suportado em MP4");
        a.t.codecId = a.mkvCodecId;
        a.t.codecPrivate = a.cp;
        a.t.mkvExtra = a.extra;
        a.t.estKbps = Codecs.estKbps(a.t.codec, a.t.channels, a.t.rate);
        return true;
    }

    private void parseEdts(Win w, Box edts, A a) throws IOException {
        long p = edts.dataStart;
        while (p + 8 <= edts.end) {
            Box b = box(w, p, edts.end, 512);
            if (b.type == ELST) {
                w.need(b.dataStart, (int) Math.min(b.end - b.dataStart, 4096), 4096);
                int v = w.u8(b.dataStart);
                int n = (int) w.uint(b.dataStart + 4, 4);
                long q = b.dataStart + 8;
                boolean first = true;
                for (int i = 0; i < n && q + (v == 1 ? 20 : 12) <= b.end; i++) {
                    long dur, mt;
                    if (v == 1) { dur = w.uint(q, 8); mt = (long) w.uint(q + 8, 8); q += 20; }
                    else { dur = w.uint(q, 4); mt = (int) w.uint(q + 4, 4); q += 12; }
                    if (mt == -1 || mt == 0xFFFFFFFFL) { if (first) a.emptyMovie += dur; }
                    else { a.mediaTime = mt; break; }
                    first = false;
                }
            }
            p = b.end;
        }
    }

    private boolean parseMdia(Win w, Box mdia, A a) throws IOException {
        long p = mdia.dataStart;
        boolean soun = false;
        while (p + 8 <= mdia.end) {
            Box b = box(w, p, mdia.end, 2048);
            if (b.type == MDHD) {
                w.need(b.dataStart, 36, 64);
                int v = w.u8(b.dataStart);
                if (v == 1) { a.mediaTs = w.uint(b.dataStart + 20, 4); a.t.lang = lang(w.uint(b.dataStart + 32, 2)); }
                else { a.mediaTs = w.uint(b.dataStart + 12, 4); a.t.lang = lang(w.uint(b.dataStart + 20, 2)); }
            } else if (b.type == HDLR) {
                w.need(b.dataStart, 12, 64);
                soun = (int) w.uint(b.dataStart + 8, 4) == SOUN;
                if (!soun) return false;
                int nl = (int) Math.min(b.end - b.dataStart - 24, 200);
                if (nl > 0) { w.need(b.dataStart + 24, nl, 256); a.t.name = Ebml.strOf(w.copy(b.dataStart + 24, nl), 0, nl).replaceAll("[^\\p{Print}]", ""); }
                if (a.t.name.equalsIgnoreCase("SoundHandler") || a.t.name.startsWith("Core Media Audio") || a.t.name.equals("Sound Media Handler")) a.t.name = "";
            } else if (b.type == MINF) {
                if (!soun) return false;
                parseMinf(w, b, a);
            }
            p = b.end;
        }
        return soun;
    }

    private static String lang(long packed) {
        if (packed == 0) return "";
        char c1 = (char) (((packed >> 10) & 0x1f) + 0x60), c2 = (char) (((packed >> 5) & 0x1f) + 0x60), c3 = (char) ((packed & 0x1f) + 0x60);
        String s = "" + c1 + c2 + c3;
        return s.equals("und") ? "" : s;
    }

    private void parseMinf(Win w, Box minf, A a) throws IOException {
        long p = minf.dataStart;
        while (p + 8 <= minf.end) {
            Box b = box(w, p, minf.end, 1024);
            if (b.type == STBL) parseStbl(w, b, a);
            p = b.end;
        }
    }

    private void parseStbl(Win w, Box stbl, A a) throws IOException {
        long p = stbl.dataStart;
        while (p + 8 <= stbl.end) {
            Box b = box(w, p, stbl.end, 4096);
            long size = b.end - b.dataStart;
            if (b.type == STSD) {
                w.need(b.dataStart, (int) Math.min(size, 4096), 4096);
                parseStsd(w, b, a);
            } else if (b.type == STTS) {
                if (size > (32 << 20)) throw new AudioOnlyRange.Unsupported("stts enorme");
                w.need(b.dataStart, (int) size, (int) size);
                int n = (int) w.uint(b.dataStart + 4, 4);
                a.sttsCount = new int[n]; a.sttsDelta = new int[n]; a.sttsCum = new long[n]; a.sttsTime = new long[n];
                long cum = 0, tm = 0;
                for (int i = 0; i < n; i++) {
                    long c = w.uint(b.dataStart + 8 + 8L * i, 4), d = w.uint(b.dataStart + 12 + 8L * i, 4);
                    a.sttsCount[i] = (int) c; a.sttsDelta[i] = (int) d; a.sttsCum[i] = cum; a.sttsTime[i] = tm;
                    cum += c; tm += c * d;
                }
                a.totalSamples = cum;
            } else if (b.type == STSC) {
                if (size > (32 << 20)) throw new AudioOnlyRange.Unsupported("stsc enorme");
                w.need(b.dataStart, (int) size, (int) size);
                int n = (int) w.uint(b.dataStart + 4, 4);
                a.stscFirst = new int[n]; a.stscN = new int[n];
                for (int i = 0; i < n; i++) { a.stscFirst[i] = (int) w.uint(b.dataStart + 8 + 12L * i, 4); a.stscN[i] = (int) w.uint(b.dataStart + 12 + 12L * i, 4); }
            } else if (b.type == STSZ) {
                w.need(b.dataStart, 12, 64);
                a.szFixed = (int) w.uint(b.dataStart + 4, 4);
                a.szCount = w.uint(b.dataStart + 8, 4);
                a.szEntries = b.dataStart + 12; a.szField = 32;
            } else if (b.type == STZ2) {
                w.need(b.dataStart, 12, 64);
                a.szField = w.u8(b.dataStart + 7);
                a.szCount = w.uint(b.dataStart + 8, 4);
                a.szEntries = b.dataStart + 12; a.szFixed = 0;
                if (a.szField != 16 && a.szField != 8) throw new AudioOnlyRange.Unsupported("stz2 de " + a.szField + " bits");
            } else if (b.type == STCO || b.type == CO64) {
                w.need(b.dataStart, 8, 64);
                a.coCount = w.uint(b.dataStart + 4, 4);
                a.coEntries = b.dataStart + 8; a.co64 = b.type == CO64;
            }
            p = b.end;
        }
    }

    private void parseStsd(Win w, Box stsd, A a) throws IOException {
        long e = stsd.dataStart + 8;       // primeira entrada
        long esz = w.uint(e, 4);
        int type = (int) w.uint(e + 4, 4);
        a.fourcc = type;
        long d = e + 8 + 6 + 2;            // depois de reservado[6] e data_reference_index
        int ver = (int) w.uint(d, 2);
        int ch = (int) w.uint(d + 8, 2);
        double rate = w.uint(d + 16, 4) / 65536.0;
        long hdrLen = 28;
        if (ver == 1) hdrLen += 16; else if (ver == 2) hdrLen += 36;
        a.t.channels = ch <= 0 ? 2 : ch;
        a.t.rate = rate <= 0 ? a.mediaTs : rate;
        long cs = e + 8 + hdrLen, ce = e + esz;
        String ts = new String(new byte[]{(byte) (type >> 24), (byte) (type >> 16), (byte) (type >> 8), (byte) type}, java.nio.charset.StandardCharsets.ISO_8859_1);
        a.t.codecId = ts;
        if (ce > stsd.end) ce = stsd.end;
        // filhos do formato de áudio (esds, dac3, dec3, dOps, dfLa...)
        long p = cs;
        while (p + 8 <= ce) {
            w.need(p, 8, 512);
            long sz = w.uint(p, 4);
            int bt = (int) w.uint(p + 4, 4);
            if (sz < 8 || p + sz > ce + 1) break;
            int dl = (int) (sz - 8);
            w.need(p + 8, dl, dl);
            byte[] body = w.copy(p + 8, dl);
            if (bt == ESDS) esds(a, body);
            else if (bt == DAC3) { a.t.codec = "ac3"; a.mkvCodecId = "A_AC3"; }
            else if (bt == DEC3) { a.t.codec = "eac3"; a.mkvCodecId = "A_EAC3"; }
            else if (bt == DOPS) dops(a, body);
            else if (bt == DFLA && body.length > 4) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                o.write('f'); o.write('L'); o.write('a'); o.write('C');
                o.write(body, 4, body.length - 4);
                a.cp = o.toByteArray(); a.t.codec = "flac"; a.mkvCodecId = "A_FLAC";
            }
            p += sz;
        }
        if (a.mkvCodecId == null) {
            if (type == fcc("ac-3")) { a.t.codec = "ac3"; a.mkvCodecId = "A_AC3"; }
            else if (type == fcc("ec-3")) { a.t.codec = "eac3"; a.mkvCodecId = "A_EAC3"; }
            else if (type == fcc(".mp3") || type == fcc("mp3 ")) { a.t.codec = "mp3"; a.mkvCodecId = "A_MPEG/L3"; }
            else if (type == fcc("dtsc") || type == fcc("dtsh") || type == fcc("dtsl") || type == fcc("dtse")) { a.t.codec = "dts"; a.mkvCodecId = "A_DTS"; }
        }
        if (a.mkvCodecId != null) {
            ByteArrayOutputStream ex = new ByteArrayOutputStream();
            ByteArrayOutputStream au = new ByteArrayOutputStream();
            Ebml.floatElement(au, Ebml.SAMPFREQ, a.t.rate);
            Ebml.uintElement(au, Ebml.CHANNELS, a.t.channels);
            Ebml.element(ex, Ebml.AUDIO, au.toByteArray());
            a.extra = ex.toByteArray();
        }
    }

    private void esds(A a, byte[] b) {
        // ES_Descriptor (0x03) > DecoderConfigDescriptor (0x04: oti, ...) > DecSpecificInfo (0x05)
        int p = 4;
        int oti = -1;
        byte[] dsi = null;
        while (p < b.length) {
            int tag = b[p++] & 0xff;
            int l = 0, k = 0;
            while (p < b.length && k < 4) { int c = b[p++] & 0xff; l = l << 7 | (c & 0x7f); k++; if ((c & 0x80) == 0) break; }
            if (tag == 0x03) { p += 3; }                       // ES_ID + flags (sem dependsOn/URL/OCR: o caso comum)
            else if (tag == 0x04) { oti = b[p] & 0xff; p += 13; }
            else if (tag == 0x05) { dsi = Arrays.copyOfRange(b, p, Math.min(b.length, p + l)); break; }
            else p += l;
        }
        if (oti == 0x40 || oti == 0x66 || oti == 0x67 || oti == 0x68) { a.t.codec = "aac"; a.mkvCodecId = "A_AAC"; a.cp = dsi; }
        else if (oti == 0x69 || oti == 0x6B) { a.t.codec = "mp3"; a.mkvCodecId = "A_MPEG/L3"; }
        else if (oti == 0xA5) { a.t.codec = "ac3"; a.mkvCodecId = "A_AC3"; }
        else if (oti == 0xA6) { a.t.codec = "eac3"; a.mkvCodecId = "A_EAC3"; }
        else if (oti == 0xA9 || oti == 0xAA || oti == 0xAB || oti == 0xAC) { a.t.codec = "dts"; a.mkvCodecId = "A_DTS"; }
    }

    private void dops(A a, byte[] b) {
        if (b.length < 11) return;
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (char c : "OpusHead".toCharArray()) o.write(c);
        o.write(1);
        o.write(b[1]);                       // canais
        o.write(0); o.write(0);              // pre-skip a 0 (o contentor pequeno começa a meio do fluxo)
        o.write(b[5]); o.write(b[4]); o.write(b[3]); o.write(b[2]);   // taxa de entrada (BE -> LE)
        o.write(b[9]); o.write(b[8]);        // ganho (BE -> LE)
        o.write(b[10]);                      // família de mapeamento
        if (b.length > 11) o.write(b, 11, b.length - 11);
        a.cp = o.toByteArray(); a.t.codec = "opus"; a.mkvCodecId = "A_OPUS";
        a.t.rate = 48000;
    }

    // ------------------------------------------------------------------------------------------------------------ janela

    @Override public MiniMkv.Desc desc(Track t) {
        A a = of(t);
        MiniMkv.Desc d = new MiniMkv.Desc();
        d.codecId = a.mkvCodecId; d.codecPrivate = a.cp; d.extra = a.extra; d.channels = a.t.channels; d.rate = a.t.rate; d.scaleNs = scaleNs();
        return d;
    }

    private A of(Track t) {
        for (A a : as) if (a.t == t) return a;
        throw new IllegalArgumentException();
    }

    /** índice da amostra que contém o tempo dts (unidades da média) */
    private static long sampleAt(A a, long dts) {
        if (dts <= 0) return 0;
        int lo = 0, hi = a.sttsCount.length - 1, e = 0;
        while (lo <= hi) { int mid = (lo + hi) >>> 1; if (a.sttsTime[mid] <= dts) { e = mid; lo = mid + 1; } else hi = mid - 1; }
        long d = Math.max(1, a.sttsDelta[e]);
        long k = (dts - a.sttsTime[e]) / d;
        return Math.min(a.totalSamples - 1, a.sttsCum[e] + Math.min(k, a.sttsCount[e] - 1));
    }

    /** dts da amostra s */
    private static long dtsOf(A a, long s) {
        int lo = 0, hi = a.sttsCount.length - 1, e = 0;
        while (lo <= hi) { int mid = (lo + hi) >>> 1; if (a.sttsCum[mid] <= s) { e = mid; lo = mid + 1; } else hi = mid - 1; }
        return a.sttsTime[e] + (s - a.sttsCum[e]) * a.sttsDelta[e];
    }

    @Override public List<Mkv.Blk> collect(Track tr, long t0Ms, long t1Ms, AudioOnlyRange.Policy pol, AtomicBoolean cancel, Mkv.Stats st) throws IOException {
        final A a = of(tr);
        long emptyMedia = a.emptyMovie * a.mediaTs / Math.max(1, a.movieTs);
        long lo = (Math.max(0, t0Ms - pol.preRollMs)) * a.mediaTs / 1000 + a.mediaTime - emptyMedia;
        long hi = (t1Ms + pol.postRollMs) * a.mediaTs / 1000 + a.mediaTime - emptyMedia;
        if (hi < 0) throw new AudioOnlyRange.Unsupported("janela antes do início da faixa");
        long s0 = sampleAt(a, Math.max(0, lo)), s1 = sampleAt(a, Math.max(0, hi));
        if (s1 < s0) throw new AudioOnlyRange.Unsupported("janela sem amostras");
        int n = (int) (s1 - s0 + 1);
        // chunk de cada amostra (stsc expandido por corridas)
        long[] chunkOfSample = new long[n];          // índice do chunk (0-based)
        long[] firstOfChunkSample = new long[n];     // primeira amostra desse chunk
        {
            long sample = 0;
            int ri = 0;
            long chunk = 0;
            // percorre as corridas do stsc até chegar a s0, depois preenche
            int runs = a.stscFirst.length;
            for (int r = 0; r < runs; r++) {
                long firstChunk = a.stscFirst[r] - 1L;
                long nextFirst = r + 1 < runs ? a.stscFirst[r + 1] - 1L : a.coCount;
                long spc = a.stscN[r];
                long runChunks = Math.max(0, nextFirst - firstChunk);
                long runSamples = runChunks * spc;
                if (sample + runSamples <= s0) { sample += runSamples; continue; }
                // alguma amostra da janela cai nesta corrida
                long k = Math.max(0, (s0 - sample) / Math.max(1, spc));
                long c = firstChunk + k;
                long sc = sample + k * spc;
                while (c < nextFirst && sc <= s1) {
                    for (long j = 0; j < spc; j++) {
                        long si = sc + j;
                        if (si >= s0 && si <= s1) { chunkOfSample[(int) (si - s0)] = c; firstOfChunkSample[(int) (si - s0)] = sc; }
                    }
                    sc += spc; c++;
                }
                if (sc > s1) break;
                sample += runSamples;
            }
        }
        long cMin = chunkOfSample[0], cMax = chunkOfSample[n - 1];
        // stco: só as entradas dos chunks da janela
        int w = a.co64 ? 8 : 4;
        byte[] co = src.read(a.coEntries + cMin * w, (int) ((cMax - cMin + 1) * w));
        if (co.length < (cMax - cMin + 1) * w) throw new IOException("stco curto");
        // stsz: do primeiro sample do primeiro chunk até s1
        long sz0 = firstOfChunkSample[0];
        int[] sizes = new int[(int) (s1 - sz0 + 1)];
        if (a.szFixed != 0) Arrays.fill(sizes, a.szFixed);
        else {
            int fw = a.szField / 8;
            byte[] sb = src.read(a.szEntries + sz0 * fw, sizes.length * fw);
            if (sb.length < sizes.length * fw) throw new IOException("stsz curto");
            for (int i = 0; i < sizes.length; i++) sizes[i] = (int) Ebml.uintOf(sb, i * fw, fw);
        }
        // posição e tamanho de cada amostra da janela
        final long[] off = new long[n];
        final int[] sz = new int[n];
        for (int i = 0; i < n; i++) {
            long si = s0 + i, c = chunkOfSample[i];
            long cs = firstOfChunkSample[i];
            long o = Ebml.uintOf(co, (int) ((c - cMin) * w), w);
            for (long k = cs; k < si; k++) o += sizes[(int) (k - sz0)];
            off[i] = o; sz[i] = sizes[(int) (si - sz0)];
        }
        // intervalos a pedir: amostras seguidas juntam-se; um intervalo curto entre elas também (< mergeGapBytes): lê-se de passagem
        List<long[]> rng = new ArrayList<>();   // [início, fim, primeira amostra, última amostra]
        for (int i = 0; i < n; i++) {
            long[] last = rng.isEmpty() ? null : rng.get(rng.size() - 1);
            if (last != null && off[i] >= last[0] && off[i] - last[1] <= pol.mergeGapBytes && off[i] + sz[i] - last[0] <= (8 << 20)) { last[1] = Math.max(last[1], off[i] + sz[i]); last[3] = i; }
            else rng.add(new long[]{off[i], off[i] + sz[i], i, i});
        }
        final byte[][] data = new byte[rng.size()][];
        int th = Math.max(1, Math.min(pol.threads, rng.size()));
        if (th == 1) for (int i = 0; i < rng.size(); i++) { data[i] = src.read(rng.get(i)[0], (int) (rng.get(i)[1] - rng.get(i)[0])); }
        else {
            ExecutorService ex = Executors.newFixedThreadPool(th, r -> { Thread t = new Thread(r, "audiorange"); t.setDaemon(true); return t; });
            try {
                List<Future<byte[]>> fs = new ArrayList<>();
                for (final long[] r : rng) fs.add(ex.submit((Callable<byte[]>) () -> src.read(r[0], (int) (r[1] - r[0]))));
                for (int i = 0; i < fs.size(); i++) {
                    try { data[i] = fs.get(i).get(); }
                    catch (ExecutionException e) { Throwable c = e.getCause(); if (c instanceof IOException) throw (IOException) c; throw new IOException(String.valueOf(c), c); }
                    catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IOException("interrompido"); }
                }
            } finally { ex.shutdownNow(); }
        }
        List<Mkv.Blk> out = new ArrayList<>(n);
        for (int g = 0; g < rng.size(); g++) {
            long[] r = rng.get(g);
            for (int i = (int) r[2]; i <= r[3]; i++) {
                int rel = (int) (off[i] - r[0]);
                if (data[g].length < rel + sz[i]) throw new IOException("leitura curta de amostra");
                Mkv.Blk b = new Mkv.Blk();
                long pts = dtsOf(a, s0 + i) - a.mediaTime + emptyMedia;          // unidades da média
                b.ticks = Math.round(pts * 100000.0 / a.mediaTs);                // 10 µs
                b.flags = 0x80;
                b.payload = Arrays.copyOfRange(data[g], rel, rel + sz[i]);
                out.add(b);
            }
        }
        st.segments = rng.size(); st.viaCues = true; st.audioBlocks = n;
        Collections.sort(out, (x, y) -> Long.compare(x.ticks, y.ticks));
        return out;
    }
}
