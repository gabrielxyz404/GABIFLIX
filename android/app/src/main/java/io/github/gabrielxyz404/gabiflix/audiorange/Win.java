package io.github.gabrielxyz404.gabiflix.audiorange;

import java.io.IOException;
import java.util.Arrays;

/**
 * Janela de leitura sobre uma {@link RangeSource}: uma região contígua do ficheiro em memória. Cada thread tem a sua. Os pedidos só saem
 * quando falta um byte (e vão um pouco além, para apanhar o cabeçalho seguinte no mesmo pedido). Saltar para longe deita a janela fora e
 * recomeça lá: é assim que os blocos de vídeo ficam por transferir.
 */
final class Win {
    final RangeSource src;
    final long fileLen;
    private byte[] buf = new byte[4096];
    private int bo, bl;     // bytes válidos: buf[bo .. bo+bl)
    private long ws;        // posição no ficheiro de buf[bo]

    Win(RangeSource src, long fileLen) { this.src = src; this.fileLen = fileLen; }

    long start() { return ws; }
    long end() { return ws + bl; }
    boolean has(long off, int n) { return bl > 0 && off >= ws && off + n <= ws + bl; }

    /** garante [off, off+n); se for preciso pedir, pede até off+max(n, fetch) (cortado no fim do ficheiro) */
    void need(long off, int n, int fetch) throws IOException {
        if (off + n > fileLen) n = (int) Math.max(0, fileLen - off);
        if (n <= 0) throw new IOException("fim do ficheiro em " + off);
        if (has(off, n)) return;
        long to = Math.min(fileLen, off + Math.max(n, fetch));
        if (bl > 0 && off >= ws && off <= end()) {
            long from = end();
            append(src.read(from, (int) (to - from)));
            if (!has(off, n)) throw new IOException("leitura curta em " + from);
        } else {
            bo = 0; bl = 0; ws = off;
            append(src.read(off, (int) (to - off)));
            if (!has(off, n)) throw new IOException("leitura curta em " + off);
        }
    }

    /** absorve: pede [end, to) e junta à janela (só se a janela já termina perto) */
    void extendTo(long to) throws IOException {
        to = Math.min(to, fileLen);
        if (bl == 0 || to <= end()) return;
        append(src.read(end(), (int) (to - end())));
    }

    private void append(byte[] d) {
        if (bo > 0 && bo + bl + d.length > buf.length) {   // compacta
            System.arraycopy(buf, bo, buf, 0, bl);
            bo = 0;
        }
        if (bo + bl + d.length > buf.length) buf = Arrays.copyOf(buf, Math.max(buf.length * 2, bo + bl + d.length));
        System.arraycopy(d, 0, buf, bo + bl, d.length);
        bl += d.length;
    }

    /** esquece o que está antes de `off` (já consumido) */
    void dropBefore(long off) {
        if (bl == 0 || off <= ws) return;
        long cut = Math.min(off, end()) - ws;
        bo += (int) cut; bl -= (int) cut; ws += cut;
        if (bl == 0) bo = 0;
    }

    int u8(long off) { return buf[bo + (int) (off - ws)] & 0xff; }

    byte[] copy(long off, int n) { return Arrays.copyOfRange(buf, bo + (int) (off - ws), bo + (int) (off - ws) + n); }

    long uint(long off, int n) {
        long v = 0;
        for (int i = 0; i < n; i++) v = v << 8 | u8(off + i);
        return v;
    }
}
