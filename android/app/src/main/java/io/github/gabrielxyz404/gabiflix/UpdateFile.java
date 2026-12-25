package io.github.gabrielxyz404.gabiflix;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Transferir o APK com percentagem, Cancelar e verificação (tamanho e SHA-256 que a release publica). Um ficheiro já transferido e certo não se transfere
 * outra vez; um transferido a meio nunca fica com o nome final. Java puro (testado na JVM).
 */
public final class UpdateFile {
    private UpdateFile() {}

    public interface Progress { void at(long got, long total); }

    public static final class Cancelled extends IOException { Cancelled() { super("cancelado"); } }
    /** a ligação acabou antes do fim */
    public static final class Truncated extends IOException { Truncated(long got, long total) { super("incompleto: " + got + " de " + total); } }
    /** chegou inteiro mas não é o que a release diz */
    public static final class Wrong extends IOException { Wrong() { super("ficheiro diferente do publicado"); } }

    /** size &lt;= 0 ou digest vazio: não há com que comparar essa parte (quem chama confere o pacote); sem nenhum dos dois um ficheiro antigo não se reaproveita */
    public static boolean matches(File f, long size, String digest) {
        if (!f.isFile() || f.length() == 0) return false;
        if (size > 0 && f.length() != size) return false;
        if (digest == null || !digest.startsWith("sha256:")) return size > 0;
        try { return digest.substring(7).equalsIgnoreCase(sha256(f)); }
        catch (Exception e) { return false; }
    }

    /** apaga o APK (e o que ficou a meio) que já serviu: transferido antes da instalação atual. Um mais novo ainda está por instalar e fica. */
    static void sweep(File dir, long installedAt) {
        File[] l = dir.listFiles();
        if (l == null || installedAt <= 0) return;
        for (File f : l) if (f.isFile() && f.lastModified() < installedAt) f.delete();
    }

    static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[65536];
            int r;
            while ((r = in.read(b)) > 0) md.update(b, 0, r);
        }
        StringBuilder s = new StringBuilder();
        for (byte x : md.digest()) s.append(String.format(java.util.Locale.ROOT, "%02x", x & 0xFF));
        return s.toString();
    }

    public static void fetch(String url, File out, long size, String digest, Progress p, AtomicBoolean cancel) throws IOException {
        if (matches(out, size, digest)) { p.at(out.length(), out.length()); return; }
        File part = new File(out.getPath() + ".part");
        File dir = out.getParentFile();
        if (dir != null) dir.mkdirs();
        out.delete();
        part.delete();
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setInstanceFollowRedirects(true);
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                c = (HttpURLConnection) new URL(loc).openConnection();
                code = c.getResponseCode();
            }
            if (code != 200) throw new IOException("HTTP " + code);
            long total = size > 0 ? size : c.getContentLength();
            long got = 0;
            try (InputStream in = c.getInputStream(); FileOutputStream fo = new FileOutputStream(part)) {
                byte[] b = new byte[65536];
                int r;
                while ((r = in.read(b)) > 0) {
                    if (cancel.get()) throw new Cancelled();
                    fo.write(b, 0, r);
                    got += r;
                    p.at(got, total);
                }
            } catch (java.net.ProtocolException e) {   // o Android avisa assim quando a ligação fecha antes do fim
                throw new Truncated(got, total);
            }
            if (cancel.get()) throw new Cancelled();
            if (total > 0 && got < total) throw new Truncated(got, total);
            if ((size > 0 || (digest != null && digest.startsWith("sha256:"))) && !matches(part, size, digest)) throw new Wrong();
            if (!part.renameTo(out)) throw new IOException("não foi possível guardar");
        } finally {
            c.disconnect();
            part.delete();
        }
    }
}
