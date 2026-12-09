package io.github.gabrielxyz404.gabiflix;

/**
 * A duração de um ficheiro de vídeo lida só do CABEÇALHO (sem o descarregar): MKV/WebM (EBML: Segment > Info > Duration) e MP4/MOV (caixa moov > mvhd).
 * Pura (bytes -> milissegundos; 0 = não se sabe), sem Android. O Mac tem o mesmo código (mac/Sources/HeaderDuration.swift) e os mesmos vetores.
 * Em MP4 o moov pode estar no fim: {@link #mp4MoovOffset} diz onde o pedir (Range) quando o início só tem o mdat.
 */
public final class HeaderDuration {
    private HeaderDuration() {}

    /** quantos bytes ler do início e (MP4 com moov no fim) a partir do moov: o suficiente para o mvhd; nunca mais */
    public static final int HEAD_BYTES = 128 * 1024, MOOV_BYTES = 16 * 1024;

    public static long parse(byte[] d, int len) {
        if (d == null || len < 12) return 0;
        long ms = 0;
        try {
            if ((d[0] & 0xFF) == 0x1A && (d[1] & 0xFF) == 0x45 && (d[2] & 0xFF) == 0xDF && (d[3] & 0xFF) == 0xA3) ms = mkv(d, len);
            else ms = mp4(d, len);
        } catch (RuntimeException e) { ms = 0; }
        return ms > 0 && ms < 24L * 3600_000L ? ms : 0;
    }

    // ---------- MKV ----------
    private static long mkv(byte[] d, int len) {
        int p = 0;
        while (p < len) {
            long id = readId(d, p, len); if (id < 0) return 0;
            int il = idLen(d[p]);
            long[] sz = readSize(d, p + il, len); if (sz == null) return 0;
            int body = p + il + (int) sz[1];
            if (id == 0x1A45DFA3L) { p = clamp(body + sz[0]); continue; }          // cabeçalho EBML: salta
            if (id == 0x18538067L) { p = body; continue; }                          // Segment: entra
            if (id == 0x1549A966L) return info(d, body, (int) Math.min(len, body + Math.max(0, sz[0])));   // Info
            if (id == 0x1F43B675L) return 0;                                        // Cluster: já passou o Info
            if (sz[0] < 0 || body + sz[0] > len) { if (id == 0x114D9B74L || id == 0xEC) return 0; return 0; }
            p = (int) (body + sz[0]);
        }
        return 0;
    }

    private static int clamp(long v) { return (int) Math.min(Integer.MAX_VALUE, v); }

    private static long info(byte[] d, int p, int end) {
        long scale = 1_000_000L;
        double dur = -1;
        while (p < end) {
            long id = readId(d, p, end); if (id < 0) break;
            int il = idLen(d[p]);
            long[] sz = readSize(d, p + il, end); if (sz == null || sz[0] < 0) break;
            int body = p + il + (int) sz[1], n = (int) sz[0];
            if (body + n > end) break;
            if (id == 0x2AD7B1L) { long v = 0; for (int i = 0; i < n; i++) v = (v << 8) | (d[body + i] & 0xFF); if (v > 0) scale = v; }
            else if (id == 0x4489L) {
                if (n == 4) dur = Float.intBitsToFloat(((d[body] & 0xFF) << 24) | ((d[body + 1] & 0xFF) << 16) | ((d[body + 2] & 0xFF) << 8) | (d[body + 3] & 0xFF));
                else if (n == 8) { long v = 0; for (int i = 0; i < 8; i++) v = (v << 8) | (d[body + i] & 0xFF); dur = Double.longBitsToDouble(v); }
            }
            p = body + n;
        }
        return dur > 0 ? Math.round(dur * scale / 1_000_000.0) : 0;
    }

    private static int idLen(byte b) { int v = b & 0xFF; for (int i = 0; i < 4; i++) if ((v & (0x80 >> i)) != 0) return i + 1; return 0; }

    private static long readId(byte[] d, int p, int len) {
        if (p >= len) return -1;
        int n = idLen(d[p]);
        if (n == 0 || p + n > len) return -1;
        long v = 0; for (int i = 0; i < n; i++) v = (v << 8) | (d[p + i] & 0xFF);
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

    // ---------- MP4 ----------
    private static long be32(byte[] d, int p) { return ((d[p] & 0xFFL) << 24) | ((d[p + 1] & 0xFFL) << 16) | ((d[p + 2] & 0xFFL) << 8) | (d[p + 3] & 0xFFL); }
    private static long be64(byte[] d, int p) { return (be32(d, p) << 32) | be32(d, p + 4); }
    private static boolean is(byte[] d, int p, String t) { return d[p] == t.charAt(0) && d[p + 1] == t.charAt(1) && d[p + 2] == t.charAt(2) && d[p + 3] == t.charAt(3); }

    private static long mp4(byte[] d, int len) {
        int p = 0;
        while (p + 8 <= len) {
            long sz = be32(d, p);
            int hdr = 8;
            if (sz == 1) { if (p + 16 > len) return 0; sz = be64(d, p + 8); hdr = 16; }
            if (is(d, p + 4, "moov")) return mvhdIn(d, p + hdr, (int) Math.min(len, sz == 0 ? len : p + sz));
            if (sz < hdr) return 0;
            p = (int) Math.min(Integer.MAX_VALUE, p + sz);
        }
        return 0;
    }

    private static long mvhdIn(byte[] d, int p, int end) {
        while (p + 8 <= end) {
            long sz = be32(d, p);
            if (sz < 8) return 0;
            if (is(d, p + 4, "mvhd")) {
                int b = p + 8;
                if (b + 4 > end) return 0;
                int ver = d[b] & 0xFF;
                long ts, du;
                if (ver == 1) { if (b + 32 > end) return 0; ts = be32(d, b + 20); du = be64(d, b + 24); }
                else { if (b + 20 > end) return 0; ts = be32(d, b + 12); du = be32(d, b + 16); }
                return ts > 0 ? Math.round(du * 1000.0 / ts) : 0;
            }
            p += (int) Math.min(Integer.MAX_VALUE, sz);
        }
        return 0;
    }

    /**
     * MP4 sem moov no início: o deslocamento onde o moov deve estar (a caixa a seguir ao mdat, pelas medidas das caixas), ou -1 se não é MP4 / não se sabe
     * (quem chama pode então pedir o fim do ficheiro). A leitura do início tem de cobrir o cabeçalho do mdat.
     */
    public static long mp4MoovOffset(byte[] d, int len) {
        if (d == null || len < 16 || !is(d, 4, "ftyp")) return -1;
        long p = 0;
        while (p + 8 <= len) {
            int q = (int) p;
            long sz = be32(d, q);
            int hdr = 8;
            if (sz == 1) { if (q + 16 > len) return -1; sz = be64(d, q + 8); hdr = 16; }
            if (is(d, q + 4, "moov")) return -1;   // já está no início: parse() resolve
            if (sz < hdr) return -1;
            if (is(d, q + 4, "mdat")) return sz == 0 ? -1 : p + sz;
            p += sz;
        }
        return -1;
    }
}
