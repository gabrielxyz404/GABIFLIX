package io.github.gabrielxyz404.gabiflix;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;

/** Um ficheiro por HTTP com Range: continua de onde parou, confere o tamanho e volta a pedir a mesma fonte quando o link expira. Sem Android (provado na JVM). */
final class OfflineDownload {
    private OfflineDownload() {}

    enum Result { DONE, STOPPED, NET_ERROR, NO_SPACE, SOURCE_GONE }

    /** margem que tem de ficar livre ao começar e durante */
    static final long START_MARGIN = 500L << 20, RUN_MARGIN = 200L << 20;
    private static final int CHECK_EVERY = 8 << 20;

    interface Env {
        boolean stopRequested();
        long freeBytes();
        /** total e etag confirmados pelo servidor, e quanto já está em disco */
        void progress(long done, long total, String etag);
        /** o link expirou: o mesmo ficheiro num link novo, ou null se a fonte já não o tem */
        String refreshUrl();
        /** a transferência teve de recomeçar do zero (fonte mudou ou o servidor recusou continuar) */
        void restarted();
    }

    /**
     * @param total    o tamanho que o servidor deu da primeira vez (0 = ainda não se sabe)
     * @param etag     o ETag da primeira vez ("" = nenhum)
     * @param expected o tamanho que o addon disse (0 = não disse): um ficheiro muito diferente é o vídeo de aviso do serviço, não o filme
     */
    static Result run(String url, File part, long total, String etag, long expected, Env env) {
        boolean refreshed = false, retried416 = false, sameUrl = true;
        for (;;) {
            if (env.stopRequested()) return Result.STOPPED;
            long have = part.length();
            if (total > 0 && have == total) return Result.DONE;
            if (total > 0 && have > total) { part.delete(); have = 0; env.restarted(); }
            long need = total > 0 ? total - have : Math.max(0, expected - have);
            if (env.freeBytes() < need + START_MARGIN) return Result.NO_SPACE;
            HttpURLConnection c = null;
            try {
                c = open(url, have, sameUrl && etag != null && !etag.startsWith("W/") ? etag : "");
                int code = c.getResponseCode();
                if (code == 401 || code == 403 || code == 404 || code == 410) {
                    if (refreshed) return Result.SOURCE_GONE;
                    refreshed = true;
                    String u = env.refreshUrl();
                    if (u == null) return Result.SOURCE_GONE;
                    sameUrl = u.equals(url);
                    url = u;
                    continue;
                }
                if (code == 416) {
                    if (totalOf(c.getHeaderField("Content-Range")) == have && have > 0) { env.progress(have, have, etag); return Result.DONE; }
                    if (retried416) return Result.SOURCE_GONE;
                    retried416 = true;
                    part.delete();
                    env.restarted();
                    continue;
                }
                if (code != 200 && code != 206) return Result.NET_ERROR;   // 429, 5xx...: tenta mais tarde
                long now;
                if (code == 206) {
                    String cr = c.getHeaderField("Content-Range");
                    now = totalOf(cr);
                    if (startOf(cr) != have || now <= 0 || (total > 0 && now != total)) {   // outro ficheiro: recomeça
                        part.delete();
                        env.restarted();
                        total = 0;
                        etag = "";
                        continue;
                    }
                } else {
                    now = header(c, "Content-Length");
                    if (now <= 0) return Result.SOURCE_GONE;   // sem tamanho não há como saber se veio inteiro
                }
                if (expected > 0 && (now < expected / 10 * 8 || now > expected / 10 * 12)) return Result.SOURCE_GONE;
                if (code == 200 && have > 0) {   // o servidor recusou o Range (ou o ficheiro mudou): do zero
                    part.delete();
                    have = 0;
                    env.restarted();
                }
                if (env.freeBytes() < now - have + START_MARGIN) return Result.NO_SPACE;
                total = now;
                String e = c.getHeaderField("ETag");
                etag = e == null ? "" : e;
                env.progress(have, total, etag);
                Result r = copy(c, part, have, total, etag, env);
                if (r != null) return r;
                return part.length() == total ? Result.DONE : Result.NET_ERROR;
            } catch (IOException ex) {
                return Result.NET_ERROR;
            } finally {
                if (c != null) c.disconnect();
            }
        }
    }

    /** null = a ligação acabou (quem chama confere o tamanho) */
    private static Result copy(HttpURLConnection c, File part, long have, long total, String etag, Env env) throws IOException {
        byte[] b = new byte[64 * 1024];
        long done = have, sinceCheck = 0, lastTell = System.currentTimeMillis();
        try (InputStream in = c.getInputStream(); RandomAccessFile f = new RandomAccessFile(part, "rw")) {
            f.seek(have);
            f.setLength(have);
            int n;
            while (done < total && (n = in.read(b, 0, (int) Math.min(b.length, total - done))) > 0) {
                if (env.stopRequested()) return Result.STOPPED;
                try { f.write(b, 0, n); } catch (IOException full) { return env.freeBytes() < RUN_MARGIN ? Result.NO_SPACE : Result.NET_ERROR; }
                done += n;
                sinceCheck += n;
                if (sinceCheck >= CHECK_EVERY) {
                    sinceCheck = 0;
                    if (env.freeBytes() < RUN_MARGIN) return Result.NO_SPACE;
                }
                long now = System.currentTimeMillis();
                if (now - lastTell >= 700) { lastTell = now; env.progress(done, total, etag); }
            }
        }
        env.progress(done, total, etag);
        return null;
    }

    private static HttpURLConnection open(String url, long from, String etag) throws IOException {
        String cur = url;
        for (int hop = 0; ; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(cur).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", "GabiFlix");
            c.setRequestProperty("Accept-Encoding", "identity");
            if (from > 0) {
                c.setRequestProperty("Range", "bytes=" + from + "-");
                if (!etag.isEmpty()) c.setRequestProperty("If-Range", etag);
            }
            int code = c.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null || hop >= 8) throw new IOException("redirect");
                cur = new URL(new URL(cur), loc).toString();
                continue;
            }
            return c;
        }
    }

    private static long header(HttpURLConnection c, String name) {
        try { return Long.parseLong(c.getHeaderField(name).trim()); } catch (Exception e) { return -1; }
    }

    /** "bytes 10-99/100" (ou "bytes *\/100"): o 100 */
    static long totalOf(String contentRange) {
        if (contentRange == null) return -1;
        try { return Long.parseLong(contentRange.substring(contentRange.lastIndexOf('/') + 1).trim()); } catch (Exception e) { return -1; }
    }

    static long startOf(String contentRange) {
        if (contentRange == null) return -1;
        try { return Long.parseLong(contentRange.substring(contentRange.indexOf(' ') + 1, contentRange.indexOf('-')).trim()); } catch (Exception e) { return -1; }
    }
}
