package io.github.gabrielxyz404.gabiflix;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * O modelo en→pt do Firefox Translations (Mozilla; ~36 MB): descarregado da primeira vez que é preciso, do Remote Settings da Mozilla (sem chaves),
 * verificado pelo tamanho e pelo SHA-256 que a Mozilla publica, e guardado na pasta de ficheiros da app (não na cache: o sistema podia apagá-lo).
 * Também escreve o config.yml do Marian (caminhos relativos ao ficheiro) e a lista de abreviaturas do separador de frases.
 */
final class TradutorModelo {
    private TradutorModelo() {}

    static final String RS = "https://firefox.settings.services.mozilla.com/v1";
    /** tamanho anunciado ao utilizador antes de descarregar (os 3 ficheiros: 31,6 + 4,0 + 0,8 MB) */
    static final long APPROX_BYTES = 36_349_000L;
    static final String[] TYPES = {"model", "lex", "vocab"};
    static final String CONFIG = "config.yml", MANIFEST = "modelo.txt";

    interface Progress { void on(long done, long total); }

    static File dir(android.content.Context c) { return new File(c.getFilesDir(), "traducao/enpt"); }

    /** o modelo está completo (manifesto + os 3 ficheiros com o tamanho certo + config) */
    static boolean present(File d) { return version(d) != null; }

    /** a versão do modelo guardado ("2.1"), ou null se falta algo */
    static String version(File d) {
        try {
            File m = new File(d, MANIFEST);
            if (!m.isFile() || !new File(d, CONFIG).isFile()) return null;
            String[] ls = new String(java.nio.file.Files.readAllBytes(m.toPath()), StandardCharsets.UTF_8).split("\n");
            String ver = null;
            int ok = 0;
            for (String l : ls) {
                String[] p = l.trim().split("\t");
                if (p.length == 2 && p[0].equals("versao")) { ver = p[1]; continue; }
                if (p.length != 3) continue;
                File f = new File(d, p[0]);
                if (f.isFile() && f.length() == Long.parseLong(p[2])) ok++;
            }
            return ok == TYPES.length ? ver : null;
        } catch (Throwable t) { return null; }
    }

    /** descarrega o modelo para d (bloqueante; chamar numa thread de fundo). Lança com a razão se falhar. */
    static String download(File d, Progress pr, java.util.function.BooleanSupplier cancel) throws Exception {
        d.mkdirs();
        String root = new String(get(RS + "/", 1 << 20), StandardCharsets.UTF_8);
        String base = new org.json.JSONObject(root).getJSONObject("capabilities").getJSONObject("attachments").getString("base_url");
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        org.json.JSONArray recs = new org.json.JSONObject(new String(get(RS + "/buckets/main/collections/translations-models/records", 32 << 20), StandardCharsets.UTF_8)).getJSONArray("data");
        org.json.JSONObject[] best = new org.json.JSONObject[TYPES.length];
        int[][] bestV = new int[TYPES.length][];
        for (int i = 0; i < recs.length(); i++) {
            org.json.JSONObject r = recs.getJSONObject(i);
            if (!"en".equals(r.optString("fromLang")) || !"pt".equals(r.optString("toLang")) || r.optString("variant", "").length() > 0) continue;
            for (int t = 0; t < TYPES.length; t++) {
                if (!TYPES[t].equals(r.optString("fileType"))) continue;
                int[] v = parseVersion(r.optString("version", "0"));
                if (best[t] == null || cmp(v, bestV[t]) > 0) { best[t] = r; bestV[t] = v; }
            }
        }
        long total = 0;
        for (int t = 0; t < TYPES.length; t++) {
            if (best[t] == null) throw new IllegalStateException("o catálogo da Mozilla não tem o ficheiro '" + TYPES[t] + "' do modelo en→pt");
            total += best[t].getJSONObject("attachment").optLong("size");
        }
        long done = 0;
        StringBuilder man = new StringBuilder();
        String ver = version(bestV[0]);
        for (int t = 0; t < TYPES.length; t++) {
            org.json.JSONObject r = best[t], a = r.getJSONObject("attachment");
            String name = r.getString("name");
            File dst = new File(d, name), tmp = new File(d, name + ".tmp");
            long want = a.optLong("size");
            if (!(dst.isFile() && dst.length() == want)) {
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                HttpURLConnection c = (HttpURLConnection) new URL(base + "/" + a.getString("location")).openConnection();
                c.setConnectTimeout(15000); c.setReadTimeout(30000);
                try (InputStream in = c.getInputStream(); FileOutputStream os = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        if (cancel != null && cancel.getAsBoolean()) throw new IllegalStateException("cancelado");
                        os.write(buf, 0, n); md.update(buf, 0, n); done += n;
                        if (pr != null) pr.on(done, total);
                    }
                } finally { c.disconnect(); }
                String sha = hex(md.digest()), wantSha = a.optString("hash", "");
                if (tmp.length() != want || !wantSha.isEmpty() && !sha.equalsIgnoreCase(wantSha)) { tmp.delete(); throw new IllegalStateException("o ficheiro '" + TYPES[t] + "' do modelo veio corrompido"); }
                if (!tmp.renameTo(dst)) { dst.delete(); if (!tmp.renameTo(dst)) throw new IllegalStateException("não gravou o modelo"); }
            } else done += want;
            man.append(name).append('\t').append(TYPES[t]).append('\t').append(want).append('\n');
        }
        // o manifesto lê-se por (nome, tipo, tamanho); a versão vai numa linha à parte
        man.append("versao\t").append(ver).append('\n');
        writeConfig(d, names(man.toString()));
        java.nio.file.Files.write(new File(d, MANIFEST).toPath(), man.toString().getBytes(StandardCharsets.UTF_8));
        return ver;
    }

    private static String[] names(String man) {
        String[] out = new String[TYPES.length];
        for (String l : man.split("\n")) { String[] p = l.split("\t"); if (p.length == 3) for (int t = 0; t < TYPES.length; t++) if (p[1].equals(TYPES[t])) out[t] = p[0]; }
        return out;
    }

    /** o config.yml do Marian para um aparelho com pouca RAM: 1 fio, beam 1, int8, lotes pequenos (medido no CI: ~330 MB de pico) */
    static void writeConfig(File d, String[] names) throws Exception {
        File pref = new File(d, "nonbreaking_prefix.en");
        java.nio.file.Files.write(pref.toPath(), PREFIXES.getBytes(StandardCharsets.UTF_8));
        String y = "relative-paths: true\nmodels:\n  - " + names[0] + "\nvocabs:\n  - " + names[2] + "\n  - " + names[2] + "\nshortlist:\n  - " + names[1] + "\n  - false\n"
                + "beam-size: 1\nnormalize: 1.0\nword-penalty: 0\nmax-length-break: 128\nmini-batch-words: 256\nworkspace: 128\nmax-length-factor: 2.0\nskip-cost: true\nquiet: true\nquiet-translation: true\n"
                + "gemm-precision: int8shiftAlphaAll\nalignment: soft\nssplit-mode: paragraph\nssplit-prefix-file: " + pref.getAbsolutePath() + "\n";
        java.nio.file.Files.write(new File(d, CONFIG).toPath(), y.getBytes(StandardCharsets.UTF_8));
    }

    /** abreviaturas inglesas que não terminam frase (títulos e iniciais): evita partir "Mr. Smith" em duas frases */
    static final String PREFIXES = "A\nB\nC\nD\nE\nF\nG\nH\nI\nJ\nK\nL\nM\nN\nO\nP\nQ\nR\nS\nT\nU\nV\nW\nX\nY\nZ\nAdm\nCapt\nCmdr\nCol\nDr\nGen\nGov\nHon\nJr\nLt\nMaj\nMr\nMrs\nMs\nMessrs\nMlle\nMme\nMt\nProf\nRep\nRev\nSen\nSgt\nSr\nSt\nVs\nvs\netc\ni.e\ne.g\n";

    private static int[] parseVersion(String v) {
        String[] p = v.split("\\.");
        int[] r = new int[p.length];
        for (int i = 0; i < p.length; i++) { try { r[i] = Integer.parseInt(p[i].trim()); } catch (NumberFormatException e) { r[i] = 0; } }
        return r;
    }
    private static int cmp(int[] a, int[] b) { for (int i = 0; i < Math.max(a.length, b.length); i++) { int x = i < a.length ? a[i] : 0, y = i < b.length ? b[i] : 0; if (x != y) return Integer.compare(x, y); } return 0; }
    private static String version(int[] v) { StringBuilder s = new StringBuilder(); for (int i = 0; i < v.length; i++) { if (i > 0) s.append('.'); s.append(v[i]); } return s.toString(); }
    private static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format(Locale.ROOT, "%02x", x)); return s.toString(); }

    private static byte[] get(String u, int max) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "FramePlay-tradutor/1.0");
        try (InputStream in = c.getInputStream(); java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream()) {
            byte[] buf = new byte[32 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) { bo.write(buf, 0, n); if (bo.size() > max) throw new IllegalStateException("resposta grande demais"); }
            return bo.toByteArray();
        } finally { c.disconnect(); }
    }
}
