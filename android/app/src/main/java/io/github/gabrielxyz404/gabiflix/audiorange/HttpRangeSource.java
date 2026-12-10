package io.github.gabrielxyz404.gabiflix.audiorange;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * {@link RangeSource} por HTTP(S) Range. Segue redirecionamentos (o endereço de download costuma redirecionar) e guarda o endereço final.
 * Nunca escreve o endereço em registos: as ligações dos addons levam a chave dentro do caminho.
 */
public final class HttpRangeSource implements RangeSource {
    private final String url0;
    private volatile String url;
    private volatile long len = -1;
    private final int connectMs, readMs;

    public HttpRangeSource(String url) { this(url, 15_000, 30_000); }

    public HttpRangeSource(String url, int connectMs, int readMs) {
        this.url0 = url; this.url = url; this.connectMs = connectMs; this.readMs = readMs;
    }

    private HttpURLConnection open(String u, String range) throws IOException {
        String cur = u;
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(cur).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(connectMs);
            c.setReadTimeout(readMs);
            c.setRequestProperty("Range", range);
            c.setRequestProperty("Accept-Encoding", "identity");
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux) AudioRange");
            int code = c.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null) throw new IOException("redirecionamento sem destino");
                cur = new URL(new URL(cur), loc).toString();
                url = cur;
                continue;
            }
            return c;
        }
        throw new IOException("redirecionamentos a mais");
    }

    @Override public long length() throws IOException {
        if (len >= 0) return len;
        IOException last = null;
        for (int a = 0; a < 3; a++) {
            try {
                HttpURLConnection c = open(url, "bytes=0-0");
                try {
                    int code = c.getResponseCode();
                    if (code == 200) {
                        long cl = c.getContentLengthLong();
                        c.disconnect();
                        throw new NoRange("o servidor ignorou o Range (200)" + (cl > 0 ? "" : ""));
                    }
                    if (code != 206) throw new IOException("HTTP " + code);
                    String cr = c.getHeaderField("Content-Range");   // "bytes 0-0/123456"
                    int i = cr == null ? -1 : cr.lastIndexOf('/');
                    if (i < 0) throw new IOException("sem Content-Range");
                    len = Long.parseLong(cr.substring(i + 1).trim());
                    drain(c);   // lido até ao fim: a ligação volta ao conjunto (keep-alive) em vez de fechar
                    return len;
                } catch (IOException e) { try { c.disconnect(); } catch (Throwable ignored) {} throw e; }
            } catch (NoRange e) { throw e; }
            catch (IOException e) { last = e; }
        }
        throw last;
    }

    private static void drain(HttpURLConnection c) {
        try (InputStream in = c.getInputStream()) { byte[] b = new byte[512]; while (in.read(b) > 0) { } } catch (Throwable ignored) {}
    }

    @Override public byte[] read(long off, int n) throws IOException {
        if (n <= 0) return new byte[0];
        IOException last = null;
        for (int a = 0; a < 3; a++) {
            try {
                HttpURLConnection c = open(url, "bytes=" + off + "-" + (off + n - 1));
                try {
                    int code = c.getResponseCode();
                    if (code == 416) return new byte[0];
                    if (code == 200 && off > 0) throw new NoRange("o servidor ignorou o Range (200)");
                    if (code != 206 && code != 200) {
                        if (code >= 500 || code == 429) throw new IOException("HTTP " + code);
                        throw new NoRange("HTTP " + code);
                    }
                    ByteArrayOutputStream bo = new ByteArrayOutputStream(Math.min(n, 1 << 20));
                    try (InputStream in = c.getInputStream()) {
                        byte[] b = new byte[Math.min(Math.max(n, 512), 65536)];
                        int r;
                        while (bo.size() < n && (r = in.read(b, 0, Math.min(b.length, n - bo.size()))) > 0) bo.write(b, 0, r);
                    }
                    return bo.toByteArray();   // corpo lido por inteiro: a ligação volta ao conjunto (keep-alive)
                } catch (IOException e) { try { c.disconnect(); } catch (Throwable ignored) {} throw e; }
            } catch (NoRange e) { throw e; }
            catch (IOException e) { last = e; try { Thread.sleep(250L * (a + 1)); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); throw e; } }
        }
        throw last;
    }

    /** só para os testes: o endereço original (não o guarda em lado nenhum) */
    String original() { return url0; }
}
