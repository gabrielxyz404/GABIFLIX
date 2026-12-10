package io.github.gabrielxyz404.gabiflix.audiorange;

import java.io.IOException;

/** Matroska/EBML: identificadores, leitura de cabeçalhos de elementos e escrita. */
final class Ebml {
    private Ebml() { }

    static final int EBML = 0x1A45DFA3, DOCTYPE = 0x4282, SEGMENT = 0x18538067, SEEKHEAD = 0x114D9B74, SEEK = 0x4DBB, SEEKID = 0x53AB, SEEKPOS = 0x53AC,
            INFO = 0x1549A966, TIMESCALE = 0x2AD7B1, DURATION = 0x4489, TRACKS = 0x1654AE6B, TRACKENTRY = 0xAE, TRACKNUMBER = 0xD7, TRACKUID = 0x73C5,
            TRACKTYPE = 0x83, CODECID = 0x86, CODECPRIVATE = 0x63A2, LANGUAGE = 0x22B59C, LANGBCP = 0x22B59D, NAME = 0x536E, FLAGDEFAULT = 0x88,
            FLAGFORCED = 0x55AA, FLAGORIGINAL = 0x55AE, FLAGCOMMENTARY = 0x55AF, FLAGHEARING = 0x55AB, FLAGVISUAL = 0x55AC, FLAGENABLED = 0xB9,
            FLAGLACING = 0x9C, DEFAULTDUR = 0x23E383, AUDIO = 0xE1, SAMPFREQ = 0xB5, OUTSAMPFREQ = 0x78B5, CHANNELS = 0x9F, BITDEPTH = 0x6264,
            CODECDELAY = 0x56AA, SEEKPREROLL = 0x56BB, CONTENTENCODINGS = 0x6D80, CONTENTENCODING = 0x6240, CONTENTENCRYPTION = 0x5035,
            CUES = 0x1C53BB6B, CUEPOINT = 0xBB, CUETIME = 0xB3, CUETRACKPOS = 0xB7, CUETRACK = 0xF7, CUECLUSTERPOS = 0xF1, CUEREL = 0xF0,
            CLUSTER = 0x1F43B675, CTS = 0xE7, SIMPLEBLOCK = 0xA3, BLOCKGROUP = 0xA0, BLOCK = 0xA1, TAGS = 0x1254C367, ATTACHMENTS = 0x1941A469,
            CHAPTERS = 0x1043A770, VOID = 0xEC, CRC32 = 0xBF;

    /** ids de nível 1 (filhos do Segment): fecham um Cluster de tamanho desconhecido */
    static boolean level1(int id) {
        return id == CLUSTER || id == CUES || id == TAGS || id == ATTACHMENTS || id == CHAPTERS || id == SEEKHEAD || id == INFO || id == TRACKS;
    }

    static int idLen(int b0) { return b0 >= 0x80 ? 1 : b0 >= 0x40 ? 2 : b0 >= 0x20 ? 3 : b0 >= 0x10 ? 4 : 0; }

    static int sizeLen(int b0) {
        if (b0 == 0) return 0;
        return Integer.numberOfLeadingZeros(b0) - 23;   // b0 em 1..255: 1 + zeros à esquerda no byte
    }

    /** cabeçalho de um elemento */
    static final class Hdr {
        long pos, dataStart, size;   // size = -1: tamanho desconhecido
        int id, hdrLen;
        long end() { return size < 0 ? -1 : dataStart + size; }
        long total() { return size < 0 ? -1 : hdrLen + size; }
    }

    /** lê o cabeçalho em `pos` pela janela (pede ao servidor só se faltar) */
    static Hdr hdr(Win w, long pos, int fetch) throws IOException {
        w.need(pos, 12, fetch);
        return parse(w, pos);
    }

    private static Hdr parse(Win w, long pos) throws IOException {
        int b0 = w.u8(pos);
        int il = idLen(b0);
        if (il == 0) throw new IOException("ID EBML inválido em " + pos);
        long avail = Math.min(w.end(), w.fileLen) - pos;
        if (avail < il + 1) throw new IOException("cabeçalho cortado em " + pos);
        int id = (int) w.uint(pos, il);
        int s0 = w.u8(pos + il);
        int sl = sizeLen(s0);
        if (sl == 0 || avail < il + sl) throw new IOException("tamanho EBML inválido em " + pos);
        long v = s0 & (0xff >> sl);
        boolean allOnes = v == (0xff >> sl);
        for (int i = 1; i < sl; i++) { int c = w.u8(pos + il + i); v = v << 8 | c; if (c != 0xff) allOnes = false; }
        Hdr h = new Hdr();
        h.pos = pos; h.id = id; h.hdrLen = il + sl; h.dataStart = pos + il + sl;
        h.size = allOnes ? -1 : v;
        return h;
    }

    // ---------------------------------------------------------------- em memória (elementos pequenos já lidos)

    /** percorre os filhos de b[from,to): chama v para cada um */
    interface Visit { void child(int id, int off, int size) throws IOException; }

    static void children(byte[] b, int from, int to, Visit v) throws IOException {
        int p = from;
        while (p < to) {
            int il = idLen(b[p] & 0xff);
            if (il == 0 || p + il >= to) return;
            int id = 0;
            for (int i = 0; i < il; i++) id = id << 8 | (b[p + i] & 0xff);
            int s0 = b[p + il] & 0xff, sl = sizeLen(s0);
            if (sl == 0 || p + il + sl > to) return;
            long sz = s0 & (0xff >> sl);
            boolean ones = sz == (0xff >> sl);
            for (int i = 1; i < sl; i++) { int c = b[p + il + i] & 0xff; sz = sz << 8 | c; if (c != 0xff) ones = false; }
            int ds = p + il + sl;
            if (ones) sz = to - ds;
            if (ds + sz > to) sz = to - ds;
            v.child(id, ds, (int) sz);
            p = ds + (int) sz;
        }
    }

    static long uintOf(byte[] b, int off, int n) {
        long v = 0;
        for (int i = 0; i < n && i < 8; i++) v = v << 8 | (b[off + i] & 0xff);
        return v;
    }

    static double floatOf(byte[] b, int off, int n) {
        if (n == 4) return Float.intBitsToFloat((int) uintOf(b, off, 4));
        if (n == 8) return Double.longBitsToDouble(uintOf(b, off, 8));
        return 0;
    }

    static String strOf(byte[] b, int off, int n) {
        int e = off + n;
        while (e > off && b[e - 1] == 0) e--;
        return new String(b, off, e - off, java.nio.charset.StandardCharsets.UTF_8);
    }

    // ---------------------------------------------------------------- escrita

    static int sizeBytes(long v) {   // bytes do vint de tamanho (sem o valor reservado "tudo 1")
        for (int n = 1; n < 8; n++) if (v < (1L << (7 * n)) - 1) return n;
        return 8;
    }

    static void writeId(java.io.ByteArrayOutputStream o, int id) {
        int n = id > 0xFFFFFF ? 4 : id > 0xFFFF ? 3 : id > 0xFF ? 2 : 1;
        for (int i = n - 1; i >= 0; i--) o.write(id >> (8 * i));
    }

    static void writeSize(java.io.ByteArrayOutputStream o, long v) {
        int n = sizeBytes(v);
        o.write((int) ((1L << (8 - n)) >> 0) | (int) (v >> (8 * (n - 1))));
        for (int i = n - 2; i >= 0; i--) o.write((int) (v >> (8 * i)) & 0xff);
    }

    /** tamanho em 8 bytes (útil para reservar) */
    static void writeSize8(java.io.ByteArrayOutputStream o, long v) {
        o.write(0x01);
        for (int i = 6; i >= 0; i--) o.write((int) (v >> (8 * i)) & 0xff);
    }

    static void element(java.io.ByteArrayOutputStream o, int id, byte[] data) {
        writeId(o, id);
        writeSize(o, data.length);
        o.write(data, 0, data.length);
    }

    static byte[] uintBytes(long v) {
        int n = 1;
        while (n < 8 && (v >>> (8 * n)) != 0) n++;
        byte[] b = new byte[n];
        for (int i = 0; i < n; i++) b[i] = (byte) (v >>> (8 * (n - 1 - i)));
        return b;
    }

    static void uintElement(java.io.ByteArrayOutputStream o, int id, long v) { element(o, id, uintBytes(v)); }

    static void floatElement(java.io.ByteArrayOutputStream o, int id, double v) {
        long x = Double.doubleToLongBits(v);
        byte[] b = new byte[8];
        for (int i = 0; i < 8; i++) b[i] = (byte) (x >>> (8 * (7 - i)));
        element(o, id, b);
    }

    static void strElement(java.io.ByteArrayOutputStream o, int id, String s) { element(o, id, s.getBytes(java.nio.charset.StandardCharsets.UTF_8)); }
}
