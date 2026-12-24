package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

/** Transferências: índice (fila, perfis, estragado, caminhos), HTTP com Range (retoma, recusado, link expirado, espaço) e a cópia da UI. */
public class OfflineTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private ServerSocket server;
    private String base;
    private final byte[] data = new byte[300_000];
    private final List<String> ranges = new ArrayList<>();
    private volatile boolean ignoreRange, cutHalf;
    private volatile String etag = "\"v1\"";

    // servidor mínimo em ServerSocket: os testes compilam contra o android.jar, que não tem com.sun.net.httpserver
    @Before
    public void start() throws Exception {
        new Random(7).nextBytes(data);
        server = new ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(() -> {
            while (!server.isClosed()) {
                try (Socket s = server.accept()) { serve(s); } catch (Exception ignored) {}
            }
        });
        t.setDaemon(true);
        t.start();
        base = "http://127.0.0.1:" + server.getLocalPort();
    }

    private void serve(Socket s) throws Exception {
        BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), "US-ASCII"));
        String first = in.readLine();
        if (first == null) return;
        String path = first.split(" ")[1], range = null, line;
        while ((line = in.readLine()) != null && !line.isEmpty())
            if (line.regionMatches(true, 0, "Range:", 0, 6)) range = line.substring(6).trim();
        ranges.add(path + " " + range);
        OutputStream o = s.getOutputStream();
        if (path.equals("/velho")) { head(o, "403 Forbidden", "", 0); return; }
        if (path.equals("/redir")) { head(o, "302 Found", "Location: /video\r\n", 0); return; }
        if (path.equals("/cheio")) { head(o, "503 Service Unavailable", "", 0); return; }
        int from = 0;
        if (range != null && !ignoreRange) from = Integer.parseInt(range.substring(6, range.indexOf('-')));
        String extra = "ETag: " + etag + "\r\n";
        if (from > 0) extra += "Content-Range: bytes " + from + "-" + (data.length - 1) + "/" + data.length + "\r\n";
        head(o, from > 0 ? "206 Partial Content" : "200 OK", extra, data.length - from);
        o.write(data, from, cutHalf ? (data.length - from) / 2 : data.length - from);
        o.flush();
    }

    private static void head(OutputStream o, String status, String extra, int length) throws Exception {
        o.write(("HTTP/1.1 " + status + "\r\n" + extra + "Content-Length: " + length + "\r\nConnection: close\r\n\r\n").getBytes("US-ASCII"));
        o.flush();
    }

    @After
    public void stop() throws Exception { server.close(); }

    private static class Env implements OfflineDownload.Env {
        long free = 10L << 30;
        boolean stop;
        String fresh;
        int refreshed, restarted;
        long done, total;
        public boolean stopRequested() { return stop; }
        public long freeBytes() { return free; }
        public void progress(long d, long t, String e) { done = d; total = t; }
        public String refreshUrl() { refreshed++; return fresh; }
        public void restarted() { restarted++; }
    }

    private File part(int already, boolean garbage) throws Exception {
        File f = tmp.newFile();
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(garbage ? new byte[already] : Arrays.copyOf(data, already)); }
        return f;
    }

    @Test
    public void completaERetomaComRange() throws Exception {
        File f = part(1000, false);
        Env env = new Env();
        assertEquals(OfflineDownload.Result.DONE, OfflineDownload.run(base + "/redir", f, data.length, "\"v1\"", data.length, env));
        assertArrayEquals(data, Files.readAllBytes(f.toPath()));
        assertTrue(ranges.contains("/video bytes=1000-"));
        assertEquals(0, env.restarted);
    }

    @Test
    public void ligacaoCortadaContinua() throws Exception {
        File f = part(0, false);
        cutHalf = true;
        Env env = new Env();
        assertEquals(OfflineDownload.Result.NET_ERROR, OfflineDownload.run(base + "/video", f, 0, "", 0, env));
        assertTrue(f.length() > 0 && f.length() < data.length);
        cutHalf = false;
        assertEquals(OfflineDownload.Result.DONE, OfflineDownload.run(base + "/video", f, env.total, etag, 0, env));
        assertArrayEquals(data, Files.readAllBytes(f.toPath()));
    }

    @Test
    public void rangeRecusadoRecomecaDoZero() throws Exception {
        File f = part(1000, true);
        ignoreRange = true;
        Env env = new Env();
        assertEquals(OfflineDownload.Result.DONE, OfflineDownload.run(base + "/video", f, data.length, "", 0, env));
        assertArrayEquals(data, Files.readAllBytes(f.toPath()));
        assertEquals(1, env.restarted);
    }

    @Test
    public void tamanhoDiferenteRecomeca() throws Exception {
        File f = part(1000, true);
        Env env = new Env();
        assertEquals(OfflineDownload.Result.DONE, OfflineDownload.run(base + "/video", f, data.length + 5, "", 0, env));
        assertArrayEquals(data, Files.readAllBytes(f.toPath()));
        assertEquals(1, env.restarted);
    }

    @Test
    public void linkExpiradoPedeAMesmaFonte() throws Exception {
        File f = part(2000, false);
        Env env = new Env();
        env.fresh = base + "/video";
        assertEquals(OfflineDownload.Result.DONE, OfflineDownload.run(base + "/velho", f, data.length, "\"v1\"", 0, env));
        assertEquals(1, env.refreshed);
        assertArrayEquals(data, Files.readAllBytes(f.toPath()));
        env.fresh = null;
        assertEquals(OfflineDownload.Result.SOURCE_GONE, OfflineDownload.run(base + "/velho", part(0, false), 0, "", 0, env));
    }

    @Test
    public void semEspacoVideoDeAvisoEServidorOcupado() throws Exception {
        Env env = new Env();
        env.free = OfflineDownload.START_MARGIN;
        assertEquals(OfflineDownload.Result.NO_SPACE, OfflineDownload.run(base + "/video", part(0, false), 0, "", 0, env));
        env.free = 10L << 30;
        assertEquals(OfflineDownload.Result.SOURCE_GONE, OfflineDownload.run(base + "/video", part(0, false), 0, "", data.length * 40L, env));
        assertEquals(OfflineDownload.Result.NET_ERROR, OfflineDownload.run(base + "/cheio", part(0, false), 0, "", 0, env));
        env.stop = true;
        assertEquals(OfflineDownload.Result.STOPPED, OfflineDownload.run(base + "/video", part(0, false), 0, "", 0, env));
    }

    private static JSONObject item(String profile, String video) throws Exception {
        return new JSONObject().put("profile", profile).put("videoId", video).put("fileName", "a.mp4");
    }

    @Test
    public void filaPorOrdemEPorPerfil() throws Exception {
        OfflineStore s = new OfflineStore(tmp.newFolder("m"), tmp.newFolder("v"));
        assertTrue(s.add(item("p1", "tt1"), new JSONObject().put("url", "u1"), 10));
        assertTrue(s.add(item("p2", "tt1"), new JSONObject(), 20));
        assertFalse("repetido", s.add(item("p1", "tt1"), new JSONObject(), 30));
        assertEquals(2, s.all().size());
        String a = s.find("p1", "tt1"), b = s.find("p2", "tt1");
        assertTrue(a.matches("[0-9a-f]{24}"));
        assertEquals("sem título nem extensão", a, s.video(s.get(a)).getName());
        assertFalse(a.equals(b));
        assertEquals(a, s.next(new HashSet<>()).getString("id"));
        assertEquals(b, s.next(new HashSet<>(Arrays.asList(a))).getString("id"));
        s.pause(a);
        assertEquals(b, s.next(new HashSet<>()).getString("id"));
        assertFalse("pausado não volta a ativo", s.move(a, OfflineStore.ACTIVE, OfflineStore.QUEUED, ""));
        s.resume(a);
        assertEquals(a, s.next(new HashSet<>()).getString("id"));
        // reabrir: o que estava a meio continua
        s.update(a, "state", OfflineStore.ACTIVE, "done", 5);
        OfflineStore again = new OfflineStore(s.meta, s.media);
        assertEquals(a, again.next(new HashSet<>()).getString("id"));
        assertEquals("u1", again.secret(a).getString("url"));
        again.remove(a);
        assertNull(again.get(a));
        again.update(a, "done", 9);
        assertNull("apagado não volta", again.get(a));
        for (File f : again.meta.listFiles()) assertFalse(f.getName(), new String(Files.readAllBytes(f.toPath()), "UTF-8").contains("u1"));
        assertNotNull(again.get(b));
    }

    @Test
    public void indiceEstragadoValeACopiaENuncaApagaVideos() throws Exception {
        OfflineStore s = new OfflineStore(tmp.newFolder("m"), tmp.newFolder("v"));
        s.add(item("p1", "tt1"), new JSONObject(), 1);
        s.add(item("p1", "tt2"), new JSONObject(), 2);
        File video = new File(s.media, "x.mkv");
        Files.write(video.toPath(), new byte[]{1});
        Files.write(new File(s.meta, "index.json").toPath(), "{estragado".getBytes("UTF-8"));
        OfflineStore again = new OfflineStore(s.meta, s.media);
        assertFalse(again.all().isEmpty());
        assertTrue(new File(s.meta, "index.json.corrupt").isFile());
        assertTrue(video.isFile());
    }

    @Test
    public void soCaminhosDentroDaPasta() throws Exception {
        File dir = tmp.newFolder("t");
        assertTrue(OfflineStore.inside(dir, new File(dir, "a.mkv").getPath()));
        assertFalse(OfflineStore.inside(dir, dir.getPath() + "/../a.mkv"));
        assertFalse(OfflineStore.inside(dir, dir.getPath() + "x/a.mkv"));
        assertFalse(OfflineStore.inside(dir, "/etc/passwd"));
        assertFalse(OfflineStore.inside(dir, null));
    }

    @Test
    public void copiaDaUiSoParaOSite() {
        assertEquals("offline/ui/index.html", OfflineSite.asset(Site.NOVO + "ui/?gfoff=1", null));
        assertEquals("offline/ui/js/app.js", OfflineSite.asset(Site.ANTIGO + "ui/js/app.js?v=1", null));
        assertEquals("servicos/mapa.json", OfflineSite.asset(Site.NOVO + "privado/servicos/mapa.json", null));
        assertNull(OfflineSite.asset(Site.NOVO + "data/destaques.json", null));
        assertNull(OfflineSite.asset(Site.NOVO + "ui/../x", null));
        assertNull(OfflineSite.asset("https://exemplo.test/ui/index.html", null));
        assertEquals("offline/ui/index.html", OfflineSite.asset("http://10.0.2.2:8099/ui/index.html", "http://10.0.2.2:8099/"));
    }

    @Test
    public void soFicheirosPedidosComoTransferidosELinguasDoLeitor() {
        assertTrue(OfflineBridge.markedOffline("{\"offline\":1}"));
        assertFalse(OfflineBridge.markedOffline("{\"offline\":0}"));
        assertFalse(OfflineBridge.markedOffline(null));
        assertEquals("pob", OfflineService.ptLang("pt-BR"));
        assertEquals("pob", OfflineService.ptLang("pob"));
        assertEquals("por", OfflineService.ptLang("pt-PT"));
        assertEquals("por", OfflineService.ptLang("Portuguese"));
    }

    private static SubtitleSync.SearchResult found(String... langs) {
        StringBuilder b = new StringBuilder("{\"subtitles\":[");
        for (int i = 0; i < langs.length; i++) b.append(i > 0 ? "," : "").append("{\"lang\":\"").append(langs[i]).append("\",\"url\":\"http://x/").append(i).append("\"}");
        return SubtitleSync.parse(b.append("]}").toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private OfflineStore one(String subLang) throws Exception {
        OfflineStore s = new OfflineStore(tmp.newFolder(), tmp.newFolder());
        JSONObject it = item("p1", "tt1");
        if (subLang != null) it.put("subLang", subLang);
        s.add(it, new JSONObject(), 1);
        return s;
    }

    private static List<String> saved(OfflineStore s) {
        org.json.JSONArray a = s.subs(s.get(s.find("p1", "tt1")));
        List<String> l = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) l.add(a.optJSONObject(i).optString("lang"));
        return l;
    }

    @Test
    public void legendasNaLinguaDoPerfilComInglesDeReserva() throws Exception {
        OfflineStore s = one("de");
        assertTrue(OfflineService.saveSubs(s, s.find("p1", "tt1"), found("por", "ger", "eng", "ger", "eng", "eng", "ger", "ger", "ger"), u -> "1"));
        List<String> l = saved(s);
        assertEquals(2, java.util.Collections.frequency(l, "eng"));
        // ao lado do vídeo o libVLC carregava-as sozinho e caía ao retomar
        File[] beside = s.media.listFiles((d, n) -> n.endsWith(".srt"));
        assertEquals(0, beside.length);
        assertEquals(l.size(), new File(s.media, OfflineStore.SUB_DIR).listFiles().length);
        assertTrue(java.util.Collections.frequency(l, "ger") >= 1 && java.util.Collections.frequency(l, "ger") <= 4);
        assertFalse(l.contains("por"));
        assertFalse(s.get(s.find("p1", "tt1")).optBoolean("subsNone"));
    }

    @Test
    public void apagarLevaAsLegendas() throws Exception {
        OfflineStore s = one("pt");
        String id = s.find("p1", "tt1");
        OfflineService.saveSubs(s, id, found("por", "eng"), u -> "1");
        s.remove(id);
        assertEquals(0, new File(s.media, OfflineStore.SUB_DIR).listFiles().length);
    }

    @Test
    public void semEscolhaGuardaPortugues() throws Exception {
        for (String pref : new String[]{null, ""}) {
            OfflineStore s = one(pref);
            assertTrue(OfflineService.saveSubs(s, s.find("p1", "tt1"), found("pob", "por", "ger", "eng"), u -> "1"));
            List<String> l = saved(s);
            assertTrue(l.contains("por") && l.contains("pob") && l.contains("eng"));
            assertFalse(l.contains("ger"));
        }
    }

    @Test
    public void nenhumaEPesquisaFalhadaRepetida() throws Exception {
        OfflineStore s = one("pt");
        String id = s.find("p1", "tt1");
        assertFalse("pesquisa falhada", OfflineService.saveSubs(s, id, new SubtitleSync.SearchResult(), u -> "1"));
        assertNull(s.get(id).optJSONArray("subs"));
        assertFalse(s.get(id).optBoolean("subsNone"));
        assertFalse("há, mas não descarregam", OfflineService.saveSubs(s, id, found("por"), u -> null));
        assertNull(s.get(id).optJSONArray("subs"));
        assertTrue("à segunda", OfflineService.saveSubs(s, id, found("eng", "ger"), u -> "1"));
        assertTrue(s.get(id).optBoolean("subsNone"));
        assertEquals(Arrays.asList("eng"), saved(s));
    }

    @Test
    public void modeloSoQuandoServe() throws Exception {
        OfflineStore s = one("pt");
        String id = s.find("p1", "tt1");
        OfflineService.saveSubs(s, id, found("eng"), u -> "1");
        JSONObject it = s.get(id);
        assertTrue(OfflineService.wantsModel(it, null, false));
        assertFalse("já está", OfflineService.wantsModel(it, null, true));
        assertFalse("aparelho", OfflineService.wantsModel(it, "aparelho sem arm64", false));
        assertFalse("desligada", OfflineService.wantsModel(new JSONObject(it.toString()).put("traducao", false), null, false));
        assertTrue("perfil alemão", OfflineService.wantsModel(new JSONObject(it.toString()).put("subLang", "de"), null, false));
        assertFalse("perfil inglês", OfflineService.wantsModel(new JSONObject(it.toString()).put("subLang", "en"), null, false));
        assertFalse("há português", OfflineService.wantsModel(new JSONObject(it.toString()).put("subsNone", false), null, false));
        assertFalse("sem inglês", OfflineService.wantsModel(new JSONObject(it.toString()).put("subs", new org.json.JSONArray()), null, false));
    }

    @Test
    public void mesmaFonteNoLinkNovo() {
        EpisodeFlow.Src a = EpisodeFlow.srcOf("A", "[TB+] 1080p", "Filme.1080p.mkv\n2 GB", "http://x/novo");
        EpisodeFlow.Src b = EpisodeFlow.srcOf("B", "[TB+] 1080p", "Filme.1080p.mkv\n2 GB", "http://x/outro");
        List<EpisodeFlow.Src> l = Arrays.asList(b, a);
        assertEquals("http://x/novo", OfflineService.sameSource(l, "A", "[TB+] 1080p", "", a.filename));
        assertNull(OfflineService.sameSource(l, "A", "[TB+] 1080p", "", "outro.mkv"));
    }
}
