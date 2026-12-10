package io.github.gabrielxyz404.gabiflix;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sondagem barata de uma fonte ANTES de tocar: a duração do ficheiro pelo cabeçalho, com pedidos Range (128 KiB do início e, num MP4 com o moov no fim, 16 KiB dele),
 * tempo-limite curto e cache por fonte. Nunca bloqueia o arranque (quem chama corre numa thread de fundo) e nunca descarrega mais do que {@link #MAX_BYTES} por fonte.
 * Sem Range suportado (resposta 200) lê só os primeiros bytes e fecha a ligação. O link nunca vai para o registo.
 */
final class SourceProbe {
    private SourceProbe() {}

    static final int MAX_BYTES = HeaderDuration.HEAD_BYTES + HeaderDuration.MOOV_BYTES;
    private static final ConcurrentHashMap<String, Long> CACHE = new ConcurrentHashMap<>();
    /** bytes realmente lidos pela última sondagem (para medir o custo; só diagnóstico) */
    static volatile int lastBytes;

    private static final ConcurrentHashMap<String, HeaderInfo> ICACHE = new ConcurrentHashMap<>();

    /** a duração em ms (0 = não se sabe); chave = identidade da fonte (não o link: expira) */
    static long duration(String key, String url, long totalMs) {
        Long c = key == null ? null : CACHE.get(key);
        if (c != null) return c;
        return info(key, url, totalMs).durationMs;
    }

    /** duração + fps real + legendas embutidas, dos MESMOS pedidos Range (128 KiB do início e, num MP4 com o moov no fim, 16 KiB dele); nunca null */
    static HeaderInfo info(String key, String url, long totalMs) {
        HeaderInfo ci = key == null ? null : ICACHE.get(key);
        if (ci != null) return ci;
        long deadline = System.currentTimeMillis() + totalMs;
        int bytes = 0;
        HeaderInfo h = new HeaderInfo();
        try {
            byte[] head = new byte[HeaderDuration.HEAD_BYTES];
            int n = range(url, 0, head, deadline);
            bytes += Math.max(0, n);
            if (n > 0) {
                h = HeaderInfo.parse(head, n);
                if (h.durationMs == 0) {
                    long off = HeaderDuration.mp4MoovOffset(head, n);
                    if (off > 0) {
                        byte[] tail = new byte[HeaderDuration.MOOV_BYTES];
                        int m = range(url, off, tail, deadline);
                        bytes += Math.max(0, m);
                        if (m > 0) h.merge(HeaderInfo.parse(tail, m));
                    }
                }
            }
        } catch (Throwable ignored) {}
        lastBytes = bytes;
        if (key != null && System.currentTimeMillis() <= deadline) { CACHE.put(key, h.durationMs); ICACHE.put(key, h); }
        return h;
    }

    private static int range(String u, long from, byte[] buf, long deadline) throws java.io.IOException {
        long left = deadline - System.currentTimeMillis();
        if (left < 300) return -1;
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout((int) Math.min(3000, left));
        c.setReadTimeout((int) Math.min(3000, left));
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "GabiFlix");
        c.setRequestProperty("Range", "bytes=" + from + "-" + (from + buf.length - 1));
        try {
            int code = c.getResponseCode();
            if (code != 206 && code != 200) return -1;
            if (code == 200 && from > 0) return -1;   // sem Range: não vale a pena ir até ao fim
            InputStream in = c.getInputStream();
            int got = 0, r;
            while (got < buf.length && (r = in.read(buf, got, buf.length - got)) > 0) {
                got += r;
                if (System.currentTimeMillis() > deadline) break;
            }
            return got;
        } finally { c.disconnect(); }
    }
}
