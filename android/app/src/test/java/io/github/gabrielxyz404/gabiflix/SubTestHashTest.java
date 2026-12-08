package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.*;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.After;
import org.junit.Test;

/**
 * "Legenda casada por hash" deu 0/18 num teste real. Aqui prova-se, só com ficheiros sintéticos e servidores locais (sem rede, sem endereços nem chaves reais):
 * 1) o moviehash do motor (SubtitleSync.computeHash) dá os valores certos (vetores calculados à parte com o algoritmo do OpenSubtitles) por Range, com redirecionamento
 *    de debrid e com os erros todos explicados;  2) o pedido ao addon leva videoHash e videoSize;  3) "m":"h" do addon (a marca REAL do addon público, medida a 08/12/2026: "h" = casa com o hash, "i" = só o id) vira legenda do hash, primeiro na lista;
 * 4) o teste conta a correspondência com a regra do player (PT e referências), e distingue hash não calculado / sem casamento / ficheiro identificado sem PT do hash;
 * 5) o hash passa a ser calculado na fonte que o player tocaria (não na mais leve).
 */
public class SubTestHashTest {
    private java.net.ServerSocket server;

    @After public void stop() throws IOException { if (server != null) server.close(); }

    // ---- vetores (calculados à parte, em Python, com o algoritmo do OpenSubtitles: tamanho + soma de palavras de 64 bits little-endian dos primeiros e últimos 64 KiB, módulo 2^64)
    static byte[] pattern(int size) { byte[] b = new byte[size]; for (int i = 0; i < size; i++) b[i] = (byte) ((i * 7 + 3) & 0xFF); return b; }
    static byte[] fill(int size, int v) { byte[] b = new byte[size]; Arrays.fill(b, (byte) v); return b; }

    static final class Srv {
        final List<String> ranges = Collections.synchronizedList(new ArrayList<String>());
        byte[] file; boolean honourRange = true;
    }

    /** servidor HTTP mínimo (ServerSocket: o com.sun.net.httpserver não existe no classpath dos testes do Android) */
    private String start(final Srv s) throws IOException {
        final java.net.ServerSocket ss = new java.net.ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1"));
        server = ss;
        Thread acc = new Thread(() -> {
            while (!ss.isClosed()) {
                try {
                    final java.net.Socket c = ss.accept();
                    new Thread(() -> { try { handle(s, c); } catch (Exception ignored) {} finally { try { c.close(); } catch (IOException ignored) {} } }).start();
                } catch (IOException e) { return; }
            }
        });
        acc.setDaemon(true); acc.start();
        return "http://127.0.0.1:" + ss.getLocalPort();
    }

    private static void handle(Srv s, java.net.Socket c) throws IOException {
        java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(c.getInputStream(), StandardCharsets.ISO_8859_1));
        String line = in.readLine();
        if (line == null) return;
        String path = line.split(" ")[1], rg = null, h;
        while ((h = in.readLine()) != null && !h.isEmpty()) if (h.toLowerCase(Locale.ROOT).startsWith("range:")) rg = h.substring(6).trim();
        OutputStream o = c.getOutputStream();
        if (path.equals("/resolve/x/y.mkv")) { o.write("HTTP/1.1 302 Found\r\nLocation: /f.mkv\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1)); o.flush(); return; }
        if (path.equals("/negado")) { o.write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1)); o.flush(); return; }
        s.ranges.add(rg == null ? "-" : rg);
        byte[] f = s.file;
        if (rg != null && s.honourRange && rg.startsWith("bytes=")) {
            String[] p = rg.substring(6).split("-");
            int a = Integer.parseInt(p[0]), b = Math.min(f.length - 1, Integer.parseInt(p[1]));
            o.write(("HTTP/1.1 206 Partial Content\r\nContent-Range: bytes " + a + "-" + b + "/" + f.length + "\r\nContent-Length: " + (b - a + 1) + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
            o.write(f, a, b - a + 1);
        } else {
            o.write(("HTTP/1.1 200 OK\r\nContent-Length: " + f.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
            o.write(f);
        }
        o.flush();
    }

    @Test public void moviehashMatchesKnownVectors() throws Exception {
        Object[][] v = {
                {pattern(200000), "60a0df1f5fa2cd40"},
                {pattern(131072), "60a0df1f5fa1c000"},     // exatamente dois blocos
                {pattern(70000), "60a0df1f5fa0d170"},      // os dois blocos sobrepõem-se
                {pattern(1000003), "00407fc0004ea243"},    // tamanho que não é múltiplo de 8
                {pattern(5000000), "60a0df1f5fec0b40"},
                {fill(1000000, 0), "00000000000f4240"},    // ficheiro de zeros: o hash é o tamanho (identidade do algoritmo)
                {fill(300000, 0xFF), "00000000000453e0"},  // soma que passa os 64 bits: módulo 2^64
        };
        for (Object[] c : v) {
            Srv s = new Srv(); s.file = (byte[]) c[0];
            String base = start(s);
            SubtitleSync.VideoHash h = SubtitleSync.computeHash(base + "/f.mkv");
            assertEquals("tamanho " + s.file.length + " erro=" + h.error, c[1], h.hash);
            assertEquals(s.file.length, h.size);
            assertEquals("pede o início e o fim do ficheiro", Arrays.asList("bytes=0-65535", "bytes=" + (s.file.length - 65536) + "-" + (s.file.length - 1)), s.ranges);
            server.close(); server = null;
        }
    }

    @Test public void followsTheDebridRedirectAndGivesTheSameHash() throws Exception {
        Srv s = new Srv(); s.file = pattern(200000);
        String base = start(s);
        SubtitleSync.VideoHash h = SubtitleSync.computeHash(base + "/resolve/x/y.mkv");
        assertEquals("60a0df1f5fa2cd40", h.hash);
        assertEquals(base + "/f.mkv", h.finalUrl);
    }

    @Test public void everyFailureHasAShortReasonAndNoAddress() throws Exception {
        Srv s = new Srv(); s.file = pattern(200000); s.honourRange = false;
        String base = start(s);
        SubtitleSync.VideoHash a = SubtitleSync.computeHash(base + "/f.mkv");
        assertNull(a.hash);
        assertEquals("servidor sem suporte a Range", SubTestReport.hashReason(a.error));
        SubtitleSync.VideoHash b = SubtitleSync.computeHash(base + "/negado");
        assertNull(b.hash);
        assertEquals("HTTP 403", SubTestReport.hashReason(b.error));
        SubtitleSync.VideoHash c = SubtitleSync.computeHash("ftp://x/y");
        assertEquals("link não é http", SubTestReport.hashReason(c.error));
        Srv tiny = new Srv(); tiny.file = pattern(1000);
        server.close(); String base2 = start(tiny);
        assertEquals("ficheiro curto", SubTestReport.hashReason(SubtitleSync.computeHash(base2 + "/f.mkv").error));
        assertEquals("tempo esgotado", SubTestReport.hashReason("tempo esgotado (25 s)"));
        assertEquals("ligação falhou", SubTestReport.hashReason("início do arquivo: ConnectException http://10.1.2.3/x?key=SEGREDO"));
        assertEquals("motivo desconhecido", SubTestReport.hashReason(null));
        assertFalse(SubTestReport.hasSecrets(SubTestReport.hashReason("ConnectException https://x.com/a?token=abc")));
    }

    @Test public void theRequestToTheAddonCarriesHashAndSize() {
        SubtitleSync.VideoHash vh = new SubtitleSync.VideoHash(); vh.hash = "60a0df1f5fa2cd40"; vh.size = 200000;
        assertEquals("videoHash=60a0df1f5fa2cd40&videoSize=200000", SubtitleSync.extras(vh, null));
        assertEquals("", SubtitleSync.extras(new SubtitleSync.VideoHash(), null));
    }

    static byte[] addon(String... items) { return ("{\"subtitles\":[" + String.join(",", items) + "]}").getBytes(StandardCharsets.UTF_8); }
    static String item(String lang, String m, int n) { return "{\"id\":\"" + n + "\",\"lang\":\"" + lang + "\",\"url\":\"http://127.0.0.1/s" + n + ".srt\"" + (m == null ? "" : ",\"m\":\"" + m + "\"") + "}"; }

    @Test public void addonMarkHBecomesTheHashSubtitleAndComesFirst() {
        SubtitleSync.SearchResult r = SubtitleSync.parse(addon(item("por", "i", 1), item("pob", "i", 2), item("por", "h", 3), item("eng", "h", 4), item("eng", "i", 5)));
        assertTrue(r.ok); assertTrue(r.sawMatchField);
        assertEquals(3, r.pt.size());
        assertTrue("a do hash vai para a frente", r.pt.get(0).hashMatch);
        assertTrue(r.pt.get(0).url.endsWith("s3.srt"));
        assertFalse(r.pt.get(1).hashMatch);
        assertEquals(1, r.refs.size());
        assertTrue(r.refs.get(0).hashMatch);
    }

    // ---- a marca REAL do addon público (sonda de 08/12/2026; respostas reais, sem endereços, em tools/legendas-v4/fixtures)
    private static byte[] fixture(String name) throws IOException {
        java.io.File f = new java.io.File("../../tools/legendas-v4/fixtures/" + name + ".json");
        if (!f.exists()) f = new java.io.File("tools/legendas-v4/fixtures/" + name + ".json");
        return java.nio.file.Files.readAllBytes(f.toPath());
    }

    @Test public void realAddonMarkHIsTheHashAndIIsOnlyTheTitle() throws IOException {
        // pedido com hash de um ficheiro real: o addon devolveu 3 legendas m="h" (spa, srp, ron) no meio de 89 m="i"
        SubtitleSync.SearchResult r = SubtitleSync.parse(fixture("movie_tt0032599_ia_his_girl_friday_0_hash"));
        assertTrue(r.ok); assertTrue(r.sawMatchField); assertFalse(r.refsAssumed);
        assertEquals(92, r.total);
        assertEquals("sem hits PT nesta resposta: nenhuma PT é do hash", 0, countHash(r.pt));
        assertEquals("as 3 do hash entram como referência (nenhuma é inglês)", 3, r.refs.size());
        for (SubtitleSync.Found f : r.refs) assertTrue(f.hashMatch);
        // o mesmo título sem hash: todas m="i", nada casa, e não se inventa referência de palpite (o addon manda o campo m)
        SubtitleSync.SearchResult plain = SubtitleSync.parse(fixture("movie_tt0032599_ia_his_girl_friday_0_semhash"));
        assertEquals(95, plain.total);
        assertEquals(0, countHash(plain.pt)); assertTrue(plain.refs.isEmpty()); assertFalse(plain.refsAssumed);
        // PT do hash: White Zombie (pob, m="h") vai para a frente da lista
        SubtitleSync.SearchResult wz = SubtitleSync.parse(fixture("movie_tt0023694_ia_white_zombie_0_hash"));
        assertTrue(wz.pt.get(0).hashMatch); assertEquals("pob", wz.pt.get(0).lang);
        assertEquals(1, countHash(wz.pt));
    }

    private static int countHash(List<SubtitleSync.Found> l) { int n = 0; for (SubtitleSync.Found f : l) if (f.hashMatch) n++; return n; }

    @Test public void hashMarkIsGenericAndNeverTakesFreeTextAsHash() {
        for (String m : new String[]{"h", "H", " h ", "hash", "moviehash", "MovieHash"}) assertTrue(m, SubtitleSync.isHashMark(m));
        for (String m : new String[]{"i", "f", "t", "", "x", "hh", "imdbid", "tag", "fulltext", "true"}) assertFalse(m, SubtitleSync.isHashMark(m));
        assertFalse(SubtitleSync.isHashMark(null));
        // m = "f" (texto livre) já não vira "legenda do hash"
        SubtitleSync.SearchResult r = SubtitleSync.parse(addon(item("por", "f", 1), item("por", "i", 2)));
        assertEquals(0, countHash(r.pt));
        // m numérico/booleano/sem campo não rebenta
        SubtitleSync.SearchResult odd = SubtitleSync.parse("{\"subtitles\":[{\"id\":\"1\",\"lang\":\"por\",\"url\":\"http://x/1.srt\",\"m\":true},{\"id\":\"2\",\"lang\":\"por\",\"url\":\"http://x/2.srt\"}]}".getBytes(StandardCharsets.UTF_8));
        assertTrue(odd.ok); assertEquals(2, odd.pt.size()); assertEquals(0, countHash(odd.pt));
    }

    private static SubTestHash.Searcher fake(final List<String> asked, final SubtitleSync.SearchResult withHash, final SubtitleSync.SearchResult plain) {
        return extras -> { asked.add(extras); return extras.isEmpty() ? plain : withHash; };
    }

    private static SubtitleSync.VideoHash hashed() { SubtitleSync.VideoHash v = new SubtitleSync.VideoHash(); v.hash = "60a0df1f5fa2cd40"; v.size = 200000; return v; }

    @Test public void theTestCountsPtHashMatchesIdentifiedFilesAndMissingHashesWithThePlayerRule() {
        List<String> asked = new ArrayList<>();
        SubtitleSync.SearchResult pt = SubtitleSync.parse(addon(item("por", "i", 1), item("por", "h", 2)));
        SubTestHash.Outcome o = SubTestHash.run(hashed(), "Filme.2020.mkv", fake(asked, pt, pt));
        assertEquals(1, asked.size());
        assertTrue(asked.get(0).startsWith("videoHash=60a0df1f5fa2cd40&videoSize=200000&filename="));
        assertEquals(1, o.hitsPt); assertEquals(0, o.hitsRef);
        assertTrue(o.chosen().hashMatch);
        SubTestEngine.Row r = new SubTestEngine.Row();
        SubTestHash.fill(r, o, "RD 4K");
        assertTrue(r.hashTried && r.hashOk && r.hashSent);
        assertEquals("RD 4K", r.hashSrc);
        assertEquals(1, r.hashHitsPt);
        assertTrue(r.addonMatchField);
        assertEquals("pt", SubTestReport.hashCell(r));

        // ficheiro identificado só por legenda de outro idioma (o caso que o teste contava como 0)
        SubtitleSync.SearchResult idOnly = SubtitleSync.parse(addon(item("por", "i", 1), item("eng", "h", 2)));
        o = SubTestHash.run(hashed(), null, fake(new ArrayList<String>(), idOnly, idOnly));
        assertEquals(0, o.hitsPt); assertEquals(1, o.hitsRef);
        assertFalse("a escolhida não é do hash", o.chosen().hashMatch);
        SubTestEngine.Row r2 = new SubTestEngine.Row(); SubTestHash.fill(r2, o, "RD 1080p");
        assertEquals("id", SubTestReport.hashCell(r2));

        // hash não calculado: nada de videoHash, só a pesquisa simples, e o motivo fica dito
        SubtitleSync.VideoHash bad = new SubtitleSync.VideoHash(); bad.error = "início do arquivo: HTTP 403";
        List<String> asked3 = new ArrayList<>();
        o = SubTestHash.run(bad, null, fake(asked3, pt, pt));
        assertEquals(Collections.singletonList(""), asked3);
        assertFalse(o.hashOk); assertFalse(o.sent);
        assertEquals("HTTP 403", o.reason);
        SubTestEngine.Row r3 = new SubTestEngine.Row(); SubTestHash.fill(r3, o, "RD 1080p");
        assertEquals("não", SubTestReport.hashCell(r3));
    }

    @Test public void fallsBackToThePlainSearchWhenTheHashSearchHasNoPt() {
        List<String> asked = new ArrayList<>();
        SubtitleSync.SearchResult empty = SubtitleSync.parse(addon(item("eng", "i", 9)));
        SubtitleSync.SearchResult plain = SubtitleSync.parse(addon(item("por", "i", 1)));
        SubTestHash.Outcome o = SubTestHash.run(hashed(), "a.mkv", fake(asked, empty, plain));
        assertEquals(2, asked.size());
        assertEquals("", asked.get(1));
        assertTrue(o.plainFallback);
        assertEquals(1, o.sr.pt.size());
        assertNotNull(o.chosen());
    }

    @Test public void thePlayersFileIsHashedNotTheLightestOne() {
        List<SubTestMeasure.Src> l = new ArrayList<>();
        l.add(SubTestMeasure.parseSrc("Torrentio\n[RD download] 1080p", "Filme.1080p.x265.mkv\n1.1 GB", "http://x/leve"));
        l.add(SubTestMeasure.parseSrc("Torrentio\n[RD+] 4K", "Filme.2160p.REMUX.mkv\n38 GB", "http://x/pesado"));
        l.add(SubTestMeasure.parseSrc("Torrentio\n[RD+] 1080p", "Filme.1080p.BluRay.mkv\n9 GB", "http://x/medio"));
        assertEquals("o teste hasheava o mais leve (e sem cache)", "http://x/leve", SubTestMeasure.chooseLight(l).url);
        assertEquals("o player toca o melhor em cache", "http://x/pesado", SubTestMeasure.chooseComplete(l).url);
    }
}
