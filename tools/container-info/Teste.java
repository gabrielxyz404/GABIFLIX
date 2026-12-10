package io.github.gabrielxyz404.gabiflix;

import java.nio.file.*;
import java.util.*;

/** Lê os ficheiros gerados por mk-media.sh como a app (128 KiB do início; num MP4 sem moov no início, 16 KiB a partir do moov) e confere com o ffprobe (esperado.txt). Uso: Teste DIR */
public final class Teste {
    public static void main(String[] a) throws Exception {
        Path dir = Paths.get(a[0]);
        int bad = 0;
        for (String ln : Files.readAllLines(dir.resolve("esperado.txt"))) {
            String[] p = ln.split("\\|");
            byte[] all = Files.readAllBytes(dir.resolve(p[0]));
            byte[] head = Arrays.copyOf(all, Math.min(all.length, HeaderDuration.HEAD_BYTES));
            HeaderInfo h = HeaderInfo.parse(head, head.length);
            if (h.fpsMilli == 0 && h.durationMs == 0) {   // moov no fim
                long off = HeaderDuration.mp4MoovOffset(head, head.length);
                if (off > 0 && off < all.length) { byte[] t = Arrays.copyOfRange(all, (int) off, (int) Math.min(all.length, off + HeaderDuration.MOOV_BYTES)); h.merge(HeaderInfo.parse(t, t.length)); }
            }
            int expFps = Integer.parseInt(p[1]), expSubs = Integer.parseInt(p[2]);
            boolean ok = Math.abs(h.fpsMilli - expFps) <= 2 && h.embeddedSubs() == expSubs && h.durationMs > 3000 && h.durationMs < 7000;
            System.out.println((ok ? "OK    " : "FALHA ") + p[0] + " -> " + h);
            if (!ok) bad++;
        }
        // capítulos MKV: o último começa em 2500 ms
        if (Files.exists(dir.resolve("mkv_cap.mkv"))) {
            byte[] all = Files.readAllBytes(dir.resolve("mkv_cap.mkv"));
            HeaderInfo h = HeaderInfo.parse(all, Math.min(all.length, HeaderDuration.HEAD_BYTES));
            boolean ok = Math.abs(h.lastChapterStartMs - 2500) <= 5 && h.chapters == 2 && Math.abs(h.fpsMilli - 23976) <= 2;
            System.out.println((ok ? "OK    " : "FALHA ") + "mkv_cap.mkv capítulos=" + h.chapters + " último=" + h.lastChapterStartMs + " fps=" + h.fpsMilli);
            if (!ok) bad++;
        }
        // famílias
        int[][] fam = {{23976, 24}, {24000, 24}, {29970, 24}, {30000, 24}, {59940, 24}, {25000, 25}, {50000, 25}, {19200, 0}, {0, 0}};
        for (int[] f : fam) if (HeaderInfo.fpsClassOf(f[0]) != f[1]) { System.out.println("FALHA família " + f[0]); bad++; }
        // lixo e truncado nunca rebentam
        for (int n : new int[]{0, 5, 40, 200}) HeaderInfo.parse(new byte[n], n);
        System.out.println(bad == 0 ? "TUDO OK" : "FALHAS=" + bad);
        System.exit(bad == 0 ? 0 : 1);
    }
}
