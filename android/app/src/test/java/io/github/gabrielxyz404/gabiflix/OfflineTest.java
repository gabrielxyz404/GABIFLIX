package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.sun.net.httpserver.HttpServer;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

/** Transferências: índice (fila, perfis, estragado, caminhos), HTTP com Range (retoma, recusado, link expirado, espaço) e a cópia da UI. */
public class OfflineTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private HttpServer server;
    private String base;
    private final byte[] data = new byte[300_000];
    private final List<String> ranges = new ArrayList<>();
    private volatile boolean ignoreRange, cutHalf;
    private volatile String etag = "\"v1\"";

    @Before
    public void start() throws Exception {
        new Random(7).nextBytes(data);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", x -> {
            try {
                String path = x.getRequestURI().getPath(), range = x.getRequestHeaders().getFirst("Range");
                ranges.add(path + " " + range);
                if (path.equals("/velho")) { x.sendResponseHeaders(403, -1); return; }
                if (path.equals("/redir")) { x.getResponseHeaders().set("Location", "/video"); x.sendResponseHeaders(302, -1); return; }
                if (path.equals("/cheio")) { x.sendResponseHeaders(503, -1); return; }
                int from = 0;
                if (range != null && !ignoreRange) from = Integer.parseInt(range.substring(6, range.indexOf('-')));
                x.getResponseHeaders().set("ETag", etag);
                if (from > 0) {
                    x.getResponseHeaders().set("Content-Range", "bytes " + from + "-" + (data.length - 1) + "/" + data.length);
                    x.sendResponseHeaders(206, data.length - from);
                } else x.sendResponseHeaders(200, data.length);
                OutputStream o = x.getResponseBody();
                o.write(data, from, cutHalf ? (data.length - from) / 2 : data.length - from);
                o.flush();
            } finally {
                x.close();
            }
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @After
    public void stop() { server.stop(0); }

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
    public void mesmaFonteNoLinkNovo() {
        EpisodeFlow.Src a = EpisodeFlow.srcOf("A", "[TB+] 1080p", "Filme.1080p.mkv\n2 GB", "http://x/novo");
        EpisodeFlow.Src b = EpisodeFlow.srcOf("B", "[TB+] 1080p", "Filme.1080p.mkv\n2 GB", "http://x/outro");
        List<EpisodeFlow.Src> l = Arrays.asList(b, a);
        assertEquals("http://x/novo", OfflineService.sameSource(l, "A", "[TB+] 1080p", "", a.filename));
        assertNull(OfflineService.sameSource(l, "A", "[TB+] 1080p", "", "outro.mkv"));
    }
}
