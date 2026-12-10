package io.github.gabrielxyz404.gabiflix;

import java.util.ArrayList;
import java.util.Locale;

/**
 * O que se sabe de um ficheiro de vídeo só pelo CABEÇALHO (o mesmo pedido Range de 128 KiB que dá a duração, ver {@link HeaderDuration}): a duração, o fps REAL do vídeo
 * (o do contentor, não o que o nome ou o addon dizem) e as faixas de legendas EMBUTIDAS (qualquer idioma). Pura (bytes -> números), sem Android; o Mac tem o mesmo
 * código (mac/Sources/HeaderInfo.swift) e os mesmos ficheiros de prova (gerados com ffmpeg no CI, tools/container-info).
 *
 * MKV/WebM: Segment > Tracks > TrackEntry (TrackType 1 = vídeo, DefaultDuration em ns; 17 = legenda, Language/CodecID). MP4/MOV: moov > trak > mdia (mdhd timescale/duração,
 * hdlr = vide/sbtl/text/subt, minf > stbl > stts: amostras/duração). Tudo o que não estiver nos bytes lidos fica "não se sabe" (0): nunca se adivinha.
 */
public final class HeaderInfo {
    /** duração em ms (0 = não se sabe) */
    public long durationMs;
    /** fps real do vídeo em milésimos (23976, 25000, 29970...); 0 = não se sabe */
    public int fpsMilli;
    /** MKV: início do último capítulo (ms; 0 = sem capítulos) e quantos há */
    public long lastChapterStartMs;
    public int chapters;
    /** nome do contentor: "mkv", "mp4" ou "" */
    public String container = "";
    /** faixas de legendas embutidas, por ordem de aparição (qualquer idioma) */
    public final ArrayList<Sub> subs = new ArrayList<>();

    /** uma faixa de legendas embutida */
    public static final class Sub {
        public String lang = "";     // ISO 639-2 ("eng", "por"...) ou "und"
        public String codec = "";    // "S_TEXT/UTF8", "S_HDMV/PGS", "tx3g"...
        public boolean text;         // texto (SRT/ASS/WebVTT/tx3g) e não imagem (PGS/VobSub)
        public boolean forced;
    }

    public int embeddedSubs() { return subs.size(); }

    /** quantas faixas de legendas de TEXTO (as únicas de que se podem ler tempos) */
    public int embeddedTextSubs() { int n = 0; for (Sub s : subs) if (s.text) n++; return n; }

    /** a lista de idiomas das legendas embutidas, para o registo ("eng,por,und"); nunca nomes de ficheiros nem endereços */
    public String subLangs() {
        StringBuilder b = new StringBuilder();
        for (Sub s : subs) { if (b.length() > 0) b.append(','); b.append(s.lang.isEmpty() ? "und" : s.lang); }
        return b.toString();
    }

    public int fpsClass() { return fpsClassOf(fpsMilli); }

    // ---------- a família de fps ----------

    /** a família de fps que decide a razão de uma legenda: 24 = ritmo do filme (23,976 / 24 e o telecine NTSC 29,97 / 30 / 47,95 / 59,94 / 60, que PRESERVA a duração: razão 1,0),
     *  25 = PAL (25 / 50: o filme acelerado 4,27 %), 0 = desconhecida ou outra */
    public static int fpsClassOf(int milli) {
        if (milli <= 0) return 0;
        if (near(milli, 23976) || near(milli, 24000) || near(milli, 29970) || near(milli, 30000) || near(milli, 47952) || near(milli, 48000) || near(milli, 59940) || near(milli, 60000)) return 24;
        if (near(milli, 25000) || near(milli, 50000)) return 25;
        return 0;
    }

    private static boolean near(int v, int ref) { return Math.abs(v - ref) <= Math.max(25, ref / 600); }

    /** fps em milésimos a partir de uma duração de quadro em ns (MKV DefaultDuration); 0 se absurda */
    static int fpsFromFrameNs(long ns) {
        if (ns <= 0) return 0;
        double f = 1e9 / ns;
        if (f < 5 || f > 241) return 0;
        return (int) Math.round(f * 1000);
    }

    // ---------- entrada ----------

    public static HeaderInfo parse(byte[] d, int len) {
        HeaderInfo h = new HeaderInfo();
        if (d == null || len < 12) return h;
        h.durationMs = HeaderDuration.parse(d, len);
        try {
            if ((d[0] & 0xFF) == 0x1A && (d[1] & 0xFF) == 0x45 && (d[2] & 0xFF) == 0xDF && (d[3] & 0xFF) == 0xA3) { h.container = "mkv"; mkv(d, len, h); }
            else { mp4(d, len, h); if (h.durationMs > 0 || h.fpsMilli > 0 || !h.subs.isEmpty()) h.container = "mp4"; }
        } catch (RuntimeException e) { /* o que já se leu fica; o resto é "não se sabe" */ }
        return h;
    }

    /** junta a leitura de um segundo bocado (o moov de um MP4, que estava no fim): só preenche o que ainda não se sabe */
    public void merge(HeaderInfo o) {
        if (o == null) return;
        if (durationMs == 0) durationMs = o.durationMs;
        if (fpsMilli == 0) fpsMilli = o.fpsMilli;
        if (container.isEmpty()) container = o.container;
        if (subs.isEmpty()) subs.addAll(o.subs);
    }

    // ---------- EBML ----------
    private static int idLen(byte b) { int v = b & 0xFF; for (int i = 0; i < 4; i++) if ((v & (0x80 >> i)) != 0) return i + 1; return 0; }

    private static long readId(byte[] d, int p, int len) {
        if (p >= len) return -1;
        int n = idLen(d[p]);
        if (n == 0 || p + n > len) return -1;
        long v = 0;
        for (int i = 0; i < n; i++) v = (v << 8) | (d[p + i] & 0xFF);
        return v;
    }

    /** {tamanho (-1 = desconhecido), bytes do campo} */
    private static long[] readSize(byte[] d, int p, int len) {
        if (p >= len) return null;
        int b = d[p] & 0xFF, n = 1;
        while (n <= 8 && (b & (0x80 >> (n - 1))) == 0) n++;
        if (n > 8 || p + n > len) return null;
        long v = b & ((0x80 >> (n - 1)) - 1);
        boolean allOnes = v == ((0x80 >> (n - 1)) - 1);
        for (int i = 1; i < n; i++) { int x = d[p + i] & 0xFF; v = (v << 8) | x; if (x != 0xFF) allOnes = false; }
        return new long[]{allOnes ? -1 : v, n};
    }

    private static long uint(byte[] d, int p, int n) { long v = 0; for (int i = 0; i < n && i < 8; i++) v = (v << 8) | (d[p + i] & 0xFF); return v; }

    private static String str(byte[] d, int p, int n) {
        int e = p + n;
        while (e > p && d[e - 1] == 0) e--;
        return new String(d, p, e - p, java.nio.charset.StandardCharsets.UTF_8);
    }

    private static void mkv(byte[] d, int len, HeaderInfo h) {
        int p = 0;
        while (p < len) {
            long id = readId(d, p, len);
            if (id < 0) return;
            int il = idLen(d[p]);
            long[] sz = readSize(d, p + il, len);
            if (sz == null) return;
            int body = p + il + (int) sz[1];
            if (id == 0x1A45DFA3L) { if (sz[0] < 0) return; p = (int) Math.min(Integer.MAX_VALUE, body + sz[0]); continue; }   // cabeçalho EBML: salta
            if (id == 0x18538067L) { p = body; continue; }                                                                 // Segment: entra
            if (id == 0x1F43B675L) return;                                                                                 // Cluster: já passou tudo o que interessa
            if (sz[0] < 0) return;
            long end = body + sz[0];
            if (id == 0x1654AE6BL) { tracks(d, body, (int) Math.min(len, end), h); if (end > len) return; p = (int) end; continue; }   // Tracks (os Chapters podem vir a seguir)
            if (id == 0x1043A770L) { if (end <= len) chapters(d, body, (int) end, h, 0); else chapters(d, body, len, h, 0); if (end > len) return; p = (int) end; continue; }   // Chapters
            if (end > len) return;                                                                                         // o elemento passa do que lemos
            p = (int) end;
        }
    }

    /** início (ms) do último capítulo: o maior ChapterTimeStart (0x91, ns) dentro de EditionEntry/ChapterAtom */
    private static void chapters(byte[] d, int p, int end, HeaderInfo h, int depth) {
        while (p < end && depth < 6) {
            long id = readId(d, p, end);
            if (id < 0) return;
            int il = idLen(d[p]);
            long[] sz = readSize(d, p + il, end);
            if (sz == null || sz[0] < 0) return;
            int body = p + il + (int) sz[1];
            int e = (int) Math.min(end, body + sz[0]);
            if (id == 0x45B9L || id == 0xB6L) chapters(d, body, e, h, depth + 1);
            else if (id == 0x91L && body + sz[0] <= end) { long ms = uint(d, body, (int) sz[0]) / 1_000_000L; if (ms > h.lastChapterStartMs) h.lastChapterStartMs = ms; h.chapters++; }
            if (body + sz[0] > end) return;
            p = body + (int) sz[0];
        }
    }

    private static void tracks(byte[] d, int p, int end, HeaderInfo h) {
        while (p < end) {
            long id = readId(d, p, end);
            if (id < 0) return;
            int il = idLen(d[p]);
            long[] sz = readSize(d, p + il, end);
            if (sz == null || sz[0] < 0) return;
            int body = p + il + (int) sz[1];
            int e = (int) Math.min(end, body + sz[0]);
            if (id == 0xAEL) trackEntry(d, body, e, h);
            if (body + sz[0] > end) return;
            p = body + (int) sz[0];
        }
    }

    private static void trackEntry(byte[] d, int p, int end, HeaderInfo h) {
        long type = 0, defDur = 0;
        String lang = "", lang2 = "", codec = "";
        boolean forced = false;
        while (p < end) {
            long id = readId(d, p, end);
            if (id < 0) break;
            int il = idLen(d[p]);
            long[] sz = readSize(d, p + il, end);
            if (sz == null || sz[0] < 0) break;
            int body = p + il + (int) sz[1], n = (int) sz[0];
            if (body + n > end) break;
            if (id == 0x83L) type = uint(d, body, n);
            else if (id == 0x23E383L) defDur = uint(d, body, n);
            else if (id == 0x22B59CL) lang = str(d, body, n);
            else if (id == 0x22B59DL) lang2 = str(d, body, n);
            else if (id == 0x86L) codec = str(d, body, n);
            else if (id == 0x55AAL) forced = uint(d, body, n) != 0;
            p = body + n;
        }
        if (type == 1) { if (h.fpsMilli == 0) h.fpsMilli = fpsFromFrameNs(defDur); }
        else if (type == 17) {
            Sub s = new Sub();
            s.lang = !lang.isEmpty() ? lang : !lang2.isEmpty() ? lang2.split("-")[0] : "eng";   // sem o elemento, o Matroska assume "eng"
            s.codec = codec;
            String c = codec.toUpperCase(Locale.ROOT);
            s.text = c.startsWith("S_TEXT") || c.equals("S_VTT") || c.startsWith("D_WEBVTT");
            s.forced = forced;
            h.subs.add(s);
        }
    }

    // ---------- MP4 ----------
    private static long be32(byte[] d, int p) { return ((d[p] & 0xFFL) << 24) | ((d[p + 1] & 0xFFL) << 16) | ((d[p + 2] & 0xFFL) << 8) | (d[p + 3] & 0xFFL); }
    private static long be64(byte[] d, int p) { return (be32(d, p) << 32) | be32(d, p + 4); }
    private static boolean is(byte[] d, int p, String t) { return d[p] == t.charAt(0) && d[p + 1] == t.charAt(1) && d[p + 2] == t.charAt(2) && d[p + 3] == t.charAt(3); }

    private static void mp4(byte[] d, int len, HeaderInfo h) {
        int p = 0;
        while (p + 8 <= len) {
            long sz = be32(d, p);
            int hdr = 8;
            if (sz == 1) { if (p + 16 > len) return; sz = be64(d, p + 8); hdr = 16; }
            if (is(d, p + 4, "moov")) { moov(d, p + hdr, (int) Math.min(len, sz == 0 ? len : p + sz), h); return; }
            if (sz < hdr) return;
            p = (int) Math.min(Integer.MAX_VALUE, p + sz);
        }
    }

    private static void moov(byte[] d, int p, int end, HeaderInfo h) {
        while (p + 8 <= end) {
            long sz = be32(d, p);
            if (sz < 8) return;
            int e = (int) Math.min(end, p + sz);
            if (is(d, p + 4, "trak")) trak(d, p + 8, e, h);
            p += (int) Math.min(Integer.MAX_VALUE, sz);
            if (p < 0) return;
        }
    }

    /** dentro de um trak: mdia > (mdhd, hdlr, minf > stbl > (stsd, stts)) */
    private static void trak(byte[] d, int p, int end, HeaderInfo h) {
        long[] md = {0, 0};      // timescale, duração
        String handler = "", codec = "";
        long samples = 0, ticks = 0;
        int[] stsdCodec = {0};
        // mdia
        int q = p;
        while (q + 8 <= end) {
            long sz = be32(d, q);
            if (sz < 8) break;
            int e = (int) Math.min(end, q + sz);
            if (is(d, q + 4, "mdia")) {
                int r = q + 8;
                while (r + 8 <= e) {
                    long s2 = be32(d, r);
                    if (s2 < 8) break;
                    int e2 = (int) Math.min(e, r + s2);
                    if (is(d, r + 4, "mdhd") && r + 8 + 24 <= e2) {
                        int b = r + 8, ver = d[b] & 0xFF;
                        if (ver == 1 && b + 32 <= e2) { md[0] = be32(d, b + 20); md[1] = be64(d, b + 24); }
                        else if (b + 20 <= e2) { md[0] = be32(d, b + 12); md[1] = be32(d, b + 16); }
                    } else if (is(d, r + 4, "hdlr") && r + 8 + 12 <= e2) {
                        handler = new String(d, r + 8 + 8, 4, java.nio.charset.StandardCharsets.ISO_8859_1);
                    } else if (is(d, r + 4, "minf")) {
                        long[] st = stbl(d, r + 8, e2, stsdCodec);
                        samples = st[0]; ticks = st[1];
                    }
                    r += (int) Math.min(Integer.MAX_VALUE, s2);
                    if (r < 0) break;
                }
            }
            q += (int) Math.min(Integer.MAX_VALUE, sz);
            if (q < 0) break;
        }
        if (stsdCodec[0] != 0) codec = new String(new byte[]{(byte) (stsdCodec[0] >> 24), (byte) (stsdCodec[0] >> 16), (byte) (stsdCodec[0] >> 8), (byte) stsdCodec[0]}, java.nio.charset.StandardCharsets.ISO_8859_1);
        if (handler.equals("vide")) {
            if (h.fpsMilli == 0 && samples > 1 && ticks > 0 && md[0] > 0) {
                double f = samples * (double) md[0] / ticks;   // amostras por segundo = amostras * timescale / soma das durações
                if (f >= 5 && f <= 241) h.fpsMilli = (int) Math.round(f * 1000);
            }
        } else if (handler.equals("sbtl") || handler.equals("subt") || handler.equals("text") || handler.equals("clcp")) {
            Sub s = new Sub();
            s.lang = "und";
            s.codec = codec;
            s.text = codec.equals("tx3g") || codec.equals("wvtt") || codec.equals("stpp") || handler.equals("text");
            if (!handler.equals("clcp")) h.subs.add(s);   // "clcp" = closed caption (CEA-608): não é uma faixa de legendas utilizável
        }
    }

    /** minf > stbl > stts: {amostras, soma das durações em ticks}; stsd: o 4CC da primeira entrada */
    private static long[] stbl(byte[] d, int p, int end, int[] stsdCodec) {
        long samples = 0, ticks = 0;
        while (p + 8 <= end) {
            long sz = be32(d, p);
            if (sz < 8) break;
            int e = (int) Math.min(end, p + sz);
            if (is(d, p + 4, "stbl")) {
                int r = p + 8;
                while (r + 8 <= e) {
                    long s2 = be32(d, r);
                    if (s2 < 8) break;
                    int e2 = (int) Math.min(e, r + s2);
                    if (is(d, r + 4, "stsd") && r + 8 + 8 + 8 <= e2) stsdCodec[0] = (int) be32(d, r + 8 + 8 + 4);
                    else if (is(d, r + 4, "stts") && r + 8 + 8 <= e2) {
                        long n = be32(d, r + 8 + 4);
                        int q = r + 8 + 8;
                        for (long i = 0; i < n && q + 8 <= e2; i++, q += 8) { long c = be32(d, q), dl = be32(d, q + 4); samples += c; ticks += c * dl; }
                    }
                    r += (int) Math.min(Integer.MAX_VALUE, s2);
                    if (r < 0) break;
                }
            }
            p += (int) Math.min(Integer.MAX_VALUE, sz);
            if (p < 0) break;
        }
        return new long[]{samples, ticks};
    }

    @Override public String toString() {
        return container + " " + (durationMs / 1000) + " s, fps " + fpsMilli + " (família " + fpsClass() + "), legendas embutidas " + subs.size() + (subs.isEmpty() ? "" : " [" + subLangs() + "]");
    }
}
