package io.github.gabrielxyz404.gabiflix;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Onde fica a abertura de cada série (para o «Saltar abertura»): o trecho do episódio em ms (preferências, uma linha por episódio) e a impressão
 * do áudio da abertura da temporada (ficheiro pequeno), para achar a abertura nos episódios seguintes sem voltar a comparar dois episódios.
 * Também guarda a impressão dos primeiros minutos do último episódio capturado, se ainda não houve par: o seguinte compara-se com ela.
 */
final class IntroStore {
    private IntroStore() {}
    private static final String PREFS = "aberturas";
    static final int MAX_EPISODES = 400;

    /** "tt123:2:5" → "tt123:2" (série e temporada); null se não for episódio */
    static String seasonKey(String episodeId) {
        if (episodeId == null) return null;
        String[] p = episodeId.split(":");
        if (p.length < 3) return null;
        return p[0] + ":" + p[1];
    }

    private static SharedPreferences sp(Context c) { return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    /** {inícioMs, fimMs} da abertura deste episódio; null = não se sabe */
    static long[] range(Context c, String episodeId) {
        String v = sp(c).getString("ep:" + episodeId, null);
        if (v == null) return null;
        try { String[] p = v.split(","); return new long[]{Long.parseLong(p[0]), Long.parseLong(p[1])}; } catch (Exception e) { return null; }
    }

    static void putRange(Context c, String episodeId, long startMs, long endMs) {
        SharedPreferences s = sp(c);
        if (s.getAll().size() > MAX_EPISODES) s.edit().clear().apply();   // nunca cresce sem fim (recalcula-se ao ver)
        s.edit().putString("ep:" + episodeId, startMs + "," + endMs).apply();
    }

    private static File dir(Context c) { File d = new File(c.getApplicationContext().getFilesDir(), "aberturas"); d.mkdirs(); return d; }
    private static String safe(String k) { return k.replaceAll("[^A-Za-z0-9_-]", "_"); }

    static IntroFinder.Print intro(Context c, String seasonKey) { return read(new File(dir(c), safe(seasonKey) + ".abertura")); }
    static void putIntro(Context c, String seasonKey, IntroFinder.Print p) { write(new File(dir(c), safe(seasonKey) + ".abertura"), IntroFinder.encode(p)); }

    /** a impressão dos primeiros minutos do último episódio desta temporada (enquanto não há abertura): {episodeId, impressão} */
    static Object[] last(Context c, String seasonKey) {
        File f = new File(dir(c), safe(seasonKey) + ".ultimo");
        String s = readText(f);
        if (s == null) return null;
        int nl = s.indexOf('\n');
        if (nl < 0) return null;
        return new Object[]{s.substring(0, nl), IntroFinder.decode(s.substring(nl + 1))};
    }
    static void putLast(Context c, String seasonKey, String episodeId, IntroFinder.Print p) { write(new File(dir(c), safe(seasonKey) + ".ultimo"), episodeId + "\n" + IntroFinder.encode(p)); }
    static void dropLast(Context c, String seasonKey) { new File(dir(c), safe(seasonKey) + ".ultimo").delete(); }

    private static IntroFinder.Print read(File f) { String s = readText(f); return s == null ? null : IntroFinder.decode(s); }
    private static String readText(File f) {
        try { return f.exists() ? new String(readAll(f), StandardCharsets.UTF_8) : null; } catch (Exception e) { return null; }
    }
    private static byte[] readAll(File f) throws java.io.IOException {   // Files.readAllBytes só existe a partir da API 26
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toByteArray();
        }
    }
    private static void write(File f, String s) {
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(s.getBytes(StandardCharsets.UTF_8)); } catch (Exception e) { return; }
        tmp.renameTo(f);
    }
}
