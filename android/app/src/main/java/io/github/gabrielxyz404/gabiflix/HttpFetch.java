package io.github.gabrielxyz404.gabiflix;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Download pequeno (legendas, buscas de legendas) com tempo-limite TOTAL e uma nova tentativa para falhas passageiras (ligação que cai, tempo esgotado,
 * resposta 5xx/429). Uma legenda ou a busca que falha por um soluço da rede deixava o filme inteiro sem legendas; o tempo-limite de leitura sozinho
 * (por leitura) também deixava um servidor que pinga um byte de vez em quando prender a thread para sempre.
 * Erros 4xx (404, 403...) não são repetidos: devolve null como antes.
 */
final class HttpFetch {
    private HttpFetch() {}

    static final int MAX_BYTES = 5_000_000;

    /** uma tentativa de verdade + 1 nova, no máximo; totalMs = prazo somado das duas */
    static byte[] get(String u, int connectMs, int readMs, long totalMs) throws IOException {
        long deadline = System.currentTimeMillis() + totalMs;
        IOException last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            long left = deadline - System.currentTimeMillis();
            if (left <= 300) break;
            try {
                return once(u, (int) Math.min(connectMs, left), (int) Math.min(readMs, left), deadline);
            } catch (Retry r) {
                last = new IOException(r.getMessage());
            } catch (IOException e) {
                last = e;
            }
            if (attempt == 0) { try { Thread.sleep(300); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; } }
        }
        if (last != null) throw last;
        throw new IOException("sem tempo");
    }

    private static final class Retry extends IOException { Retry(String m) { super(m); } }

    private static byte[] once(String u, int connectMs, int readMs, long deadline) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(connectMs);
        c.setReadTimeout(readMs);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "GabiFlix");
        try {
            int code = c.getResponseCode();
            if (code >= 500 || code == 429 || code == 408) throw new Retry("HTTP " + code);
            if (code >= 400) return null;
            InputStream in = c.getInputStream();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int r;
            while ((r = in.read(b)) > 0) {
                buf.write(b, 0, r);
                if (buf.size() > MAX_BYTES) break;
                if (System.currentTimeMillis() > deadline) throw new Retry("prazo total esgotado");
            }
            in.close();
            long promised = c.getContentLengthLong();
            if (promised >= 0 && buf.size() < promised && buf.size() <= MAX_BYTES) throw new Retry("corpo truncado: " + buf.size() + " de " + promised + " bytes");
            return buf.toByteArray();
        } finally { c.disconnect(); }
    }
}
