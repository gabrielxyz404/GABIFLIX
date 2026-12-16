package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import org.junit.Test;

/** Tradução de legendas (protótipo desligado): tempos intactos, marcações repostas, ordem a partir da posição, paragem por orçamento/falhas, cache e escolha das inglesas. Motor falso: nada de rede. */
public class SubTranslateTest {
    static final String SRT = "1\n00:00:01,000 --> 00:00:03,000\nHello there.\n\n"
            + "2\n00:00:04,000 --> 00:00:06,500\n<i>I am not sure</i>\n\n"
            + "3\n00:00:07,000 --> 00:00:09,000\n- Where are you going?\n- Home.\n\n"
            + "4\n00:00:10,000 --> 00:00:12,000\n♪ ♪\n\n"
            + "5\n00:01:10,000 --> 00:01:12,000\n{\\an8}Last line here\n";

    /** motor falso: "PT:" + texto em maiúsculas; regista as chamadas */
    static final class Fake implements SubTranslate.Engine {
        final java.util.ArrayList<String> seen = new java.util.ArrayList<>();
        int failFrom = -1, calls = 0;
        public String id() { return "fake-1"; }
        public String[] translate(String[] s) {
            calls++;
            if (failFrom >= 0 && calls >= failFrom) throw new RuntimeException("falhou");
            String[] o = new String[s.length];
            for (int i = 0; i < s.length; i++) { seen.add(s[i]); o[i] = "PT:" + s[i].toUpperCase(java.util.Locale.ROOT); }
            return o;
        }
    }

    @Test public void parseTiraMarcacoesEMarcaMusica() {
        List<SubTranslate.Entry> es = SubTranslate.parse(SRT);
        assertEquals(5, es.size());
        assertEquals("Hello there.", es.get(0).plain);
        assertTrue(es.get(1).italic);
        assertEquals("I am not sure", es.get(1).plain);
        assertEquals("- Where are you going?\n- Home.", es.get(2).plain);   // diálogo: linhas separadas
        assertTrue(es.get(3).music);
        assertEquals("Last line here", es.get(4).plain);
        assertEquals(70_000L, es.get(4).startMs);
    }

    @Test public void temposIdenticosAosDaInglesa() {
        List<SubTranslate.Entry> es = SubTranslate.parse(SRT);
        SubTranslate.Stats st = SubTranslate.translate(es, new Fake(), 0, 2, 0, null, null);
        assertEquals(4, st.translated);
        assertEquals(1, st.skippedMusic);
        List<SubTranslate.Entry> back = SubTranslate.parse(SubTranslate.toSrt(es));
        assertEquals(es.size(), back.size());
        for (int i = 0; i < es.size(); i++) { assertEquals(es.get(i).startMs, back.get(i).startMs); assertEquals(es.get(i).endMs, back.get(i).endMs); }
        assertTrue(SubTranslate.toSrt(es).contains("<i>PT:I AM NOT SURE</i>"));   // itálico reposto
        assertTrue(SubTranslate.toSrt(es).contains("♪ ♪"));                        // música intocada
        assertFalse(SubTranslate.toSrt(es).contains("{\\an8}"));
    }

    @Test public void comecaPelaPosicaoDeRetomaEDepoisOInicio() {
        List<SubTranslate.Entry> es = SubTranslate.parse(SRT);
        Fake f = new Fake();
        SubTranslate.translate(es, f, 65_000, 1, 0, null, null);   // retoma ao 1:05: a última fala primeiro
        assertEquals("Last line here", f.seen.get(0));
        assertEquals("Hello there.", f.seen.get(1));
    }

    @Test public void primeirosLotesPequenosDepoisGrandes() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 100; i++) b.append(i + 1).append('\n').append(SubTranslate.fmt(i * 3000L)).append(" --> ").append(SubTranslate.fmt(i * 3000L + 2000)).append("\nLine number ").append(i).append("\n\n");
        List<SubTranslate.Entry> es = SubTranslate.parse(b.toString());
        final java.util.ArrayList<Integer> done = new java.util.ArrayList<>();
        SubTranslate.Stats st = SubTranslate.translate(es, new Fake(), 150_000, 12, 48, 0, null, (d, t) -> done.add(d));
        assertEquals(java.util.Arrays.asList(12, 36, 84, 100), done);
        assertEquals(100, st.translated);
        assertEquals(100, SubTranslate.parse(SubTranslate.toSrt(es)).size());
    }

    @Test public void parcialSoTemAsTraduzidas() {
        List<SubTranslate.Entry> es = SubTranslate.parse(SRT);
        final int[] n = {0};
        SubTranslate.Stats st = SubTranslate.translate(es, new Fake(), 0, 1, 0, () -> n[0]++ >= 2, null);   // para antes do 3.º lote
        assertTrue(st.stopped);
        assertEquals(2, st.translated);
        assertTrue(SubTranslate.toSrt(es).contains("PT:HELLO THERE."));
        assertFalse(SubTranslate.toSrt(es).contains("LAST LINE"));
    }

    @Test public void tresFalhasSeguidasParam() {
        List<SubTranslate.Entry> es = SubTranslate.parse(SRT);
        Fake f = new Fake(); f.failFrom = 1;
        SubTranslate.Stats st = SubTranslate.translate(es, f, 0, 1, 0, null, null);
        assertEquals(0, st.translated);
        assertEquals(3, st.failedBatches);
        assertTrue(st.stopped);
    }

    @Test public void orcamentoDeTempoPara() {
        List<SubTranslate.Entry> es = SubTranslate.parse(SRT);
        SubTranslate.Engine slow = new SubTranslate.Engine() {
            public String id() { return "slow"; }
            public String[] translate(String[] s) throws Exception { Thread.sleep(30); return s.clone(); }
        };
        SubTranslate.Stats st = SubTranslate.translate(es, slow, 0, 1, 40, null, null);
        assertTrue(st.stopped);
        assertTrue(st.translated >= 1 && st.translated < 4);
    }

    @Test public void cacheSoGuardaCompletasENuncaTemOEndereco() throws Exception {
        File d = Files.createTempDirectory("trad").toFile();
        String k = SubTranslate.cacheKey("tt1", "http://exemplo.invalido/segredo.srt", "fake-1");
        assertEquals(40, k.length());
        assertFalse(k.contains("segredo"));
        assertEquals(k, SubTranslate.cacheKey("tt1", "http://exemplo.invalido/segredo.srt", "fake-1"));
        assertTrue(!k.equals(SubTranslate.cacheKey("tt1", "http://exemplo.invalido/segredo.srt", "fake-2")));   // mudar de modelo invalida
        SubTranslate.cachePut(d, k, "x", false);
        assertNull(SubTranslate.cacheGet(d, k, 1000, System.currentTimeMillis()));
        SubTranslate.cachePut(d, k, "1\n00:00:01,000 --> 00:00:02,000\nOlá\n", true);
        assertNotNull(SubTranslate.cacheGet(d, k, 60_000, System.currentTimeMillis()));
        assertNull(SubTranslate.cacheGet(d, k, 60_000, System.currentTimeMillis() + 120_000));   // expirada
    }

    @Test public void escolheInglesasComHashPrimeiro() {
        String j = "{\"subtitles\":[{\"lang\":\"por\",\"url\":\"http://a/1\"},{\"lang\":\"eng\",\"url\":\"http://a/2\",\"m\":\"i\"},{\"lang\":\"eng\",\"url\":\"http://a/3\",\"m\":\"h\"},{\"lang\":\"spa\",\"url\":\"http://a/4\"},{\"lang\":\"en\",\"url\":\"http://a/5\"}]}";
        List<String[]> r = SubTranslate.pickEnglish(j.getBytes(StandardCharsets.UTF_8));
        assertEquals(3, r.size());
        assertEquals("http://a/3", r.get(0)[0]); assertEquals("h", r.get(0)[1]);
        assertEquals("n", r.get(1)[1]);
    }

    @Test public void regraDeProdutoUltimoRecurso() {
        SubTranslate.enabled = true;
        try {
            assertEquals(SubTranslate.Reason.NO_PT, SubTranslate.decide(false, false, true, false));            // (a) sem nenhuma PT, há EN
            assertEquals(SubTranslate.Reason.NONE, SubTranslate.decide(false, false, false, false));           // sem PT e sem EN: nada a traduzir
            assertEquals(SubTranslate.Reason.NO_PT_MATCHES, SubTranslate.decide(true, true, true, true));      // (b) todas as PT recusadas e EN que bate
            assertEquals(SubTranslate.Reason.NONE, SubTranslate.decide(true, true, true, false));              // EN não bate: não traduz
            assertEquals(SubTranslate.Reason.NONE, SubTranslate.decide(true, false, true, true));              // há uma PT utilizável: nunca
        } finally { SubTranslate.enabled = true; }
        assertEquals(SubTranslate.Reason.NONE, SubTranslate.decide(false, false, false, true, true));          // desligado: nada
    }

    @Test public void cacheDistingueOFicheiro() {
        String a = SubTranslate.cacheKey("tt1", "hashA", "http://x/1", "m"), b = SubTranslate.cacheKey("tt1", "hashB", "http://x/1", "m");
        assertTrue(!a.equals(b));
        assertEquals(a, SubTranslate.cacheKey("tt1", "hashA", "http://x/1", "m"));
    }

    @Test public void ligadoPorOmissaoMasDecidePeloInterruptorDado() { assertTrue(SubTranslate.enabled); assertEquals(SubTranslate.Reason.NONE, SubTranslate.decide(false, false, false, true, true)); assertEquals(SubTranslate.Reason.NO_PT, SubTranslate.decide(true, false, false, true, false)); }

    @Test public void legendaDeDominioPublicoDoRepositorio() throws Exception {
        File f = new File(System.getProperty("user.dir"), "../../tools/legendas-traducao/fixtures/alice-pd.en.srt");
        if (!f.isFile()) return;   // fora do repositório completo
        List<SubTranslate.Entry> es = SubTranslate.parse(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        assertTrue(es.size() >= 100);
        SubTranslate.Stats st = SubTranslate.translate(es, new Fake(), 0, 25, 0, null, null);
        assertEquals(es.size(), st.translated);
        assertEquals(es.size(), SubTranslate.parse(SubTranslate.toSrt(es)).size());
    }
}
