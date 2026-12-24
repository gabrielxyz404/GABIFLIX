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

/** Tradução no aparelho: partes puras (escolha da inglesa, consenso, validação da saída, modelo em disco, relatório). A tradução a sério corre em TradutorNativoTest (Linux ARM no CI). */
public class TradutorFlowTest {
    static String srt(int n, long offsetMs, String text) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            long a = offsetMs + i * 4000L;
            sb.append(i + 1).append('\n').append(SubTranslate.fmt(a)).append(" --> ").append(SubTranslate.fmt(a + 2500)).append('\n').append(text).append(' ').append(i).append("\n\n");
        }
        return sb.toString();
    }

    @Test public void ordemDeFontes() {
        assertEquals(SubTranslate.Source.EMBEDDED, SubTranslate.pickSource(true, true, true));
        assertEquals(SubTranslate.Source.HASH, SubTranslate.pickSource(false, true, true));
        assertEquals(SubTranslate.Source.CONSENSUS, SubTranslate.pickSource(false, false, true));
        assertNull(SubTranslate.pickSource(false, false, false));
        assertEquals("embutida", SubTranslate.Source.EMBEDDED.label);
    }

    @Test public void consensoPorTempos() {
        long[] a = new long[100], b = new long[100], c = new long[100];
        for (int i = 0; i < 100; i++) { a[i] = i * 4000L; b[i] = i * 4000L + 800; c[i] = i * 4000L + 30_000L * (i % 2 == 0 ? 1 : 2); }
        assertTrue(TradutorRegras.agree(a, b));        // mesma versão: 0,8 s de diferença
        assertFalse(TradutorRegras.agree(a, c));       // outra versão: dezenas de segundos
        assertFalse(TradutorRegras.agree(a, new long[10]));
        assertFalse(TradutorRegras.agree(null, b));
    }

    /** falas a intervalos irregulares, como num filme */
    static long[] film(long seed, int n) {
        java.util.Random r = new java.util.Random(seed);
        long[] o = new long[n];
        long t = 20_000;
        for (int i = 0; i < n; i++) { o[i] = t; t += 1800 + r.nextInt(9000); }
        return o;
    }
    static String srtAt(long[] st, double k, long off) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < st.length; i++) { long a = Math.round(st[i] * k) + off; sb.append(i + 1).append('\n').append(SubTranslate.fmt(a)).append(" --> ").append(SubTranslate.fmt(a + 1500)).append("\nI do not know what you want to do with that ").append(i).append("\n\n"); }
        return sb.toString();
    }

    @Test public void inglesaDoAddonConfirmadaPeloIndice() {
        long[] idx = film(1, 381);   // 381 falas: o caso real de 16/12/2026
        String same = srtAt(idx, 1, 0);
        assertEquals(same, TradutorRegras.fitToIndex(same, idx));
        // outra fonte, 3 s mais tarde: usa-se, já com os tempos deste ficheiro
        String late = TradutorRegras.fitToIndex(srtAt(idx, 1, 3000), idx);
        assertNotNull(late);
        long[] st = SubtitleAlign.cueStarts(late);
        for (int i = 0; i < idx.length; i++) assertTrue(Math.abs(st[i] - idx[i]) <= 300);
        // outro filme, cortada a meio, quase vazia, ou já em português: não
        assertNull(TradutorRegras.fitToIndex(srtAt(film(2, 381), 1, 0), idx));
        assertNull(TradutorRegras.fitToIndex(srtAt(java.util.Arrays.copyOf(idx, 150), 1, 0), idx));
        long[] cut = idx.clone();
        for (int i = 190; i < cut.length; i++) cut[i] += 25_000;
        assertNull(TradutorRegras.fitToIndex(srtAt(cut, 1, 0), idx));
        assertNull(TradutorRegras.fitToIndex(null, idx));
    }

    @Test public void servidorQueRecusaParaALeitura() {
        for (String f : new String[]{"HTTP 403", "HTTP 429", "HTTP 503"}) assertTrue(f, EmbeddedSubs.refused(f));
        for (String f : new String[]{"", null, "HTTP 416", "SocketTimeoutException", "resposta vazia"}) assertFalse(String.valueOf(f), EmbeddedSubs.refused(f));
    }

    @Test public void validaPortuguesComOsMesmosTempos() {
        String en = srt(60, 1000, "I am going home now");
        String pt = srt(60, 1000, "Eu estou indo para casa agora, não é que você seja");
        // o português de verdade tem de passar o detetor de idioma do leitor
        String bom = srt(60, 1000, "Eu não sei o que você quer fazer com isso, mas também está tudo bem porque foi muito bom");
        assertNull(TradutorRegras.validate(en, bom));
        assertNotNull(TradutorRegras.validate(en, srt(60, 1500, "Eu não sei o que você quer fazer com isso, mas também está tudo bem porque foi muito bom")));   // tempos deslocados
        assertNotNull(TradutorRegras.validate(en, srt(30, 1000, "Eu não sei o que você quer fazer com isso, mas também está tudo bem porque foi muito bom")));   // faltam falas
        assertNotNull(TradutorRegras.validate(en, srt(60, 1000, "I do not know what you want to do with that, but it is fine")));    // ainda inglês
        assertNotNull(pt);
    }

    @Test public void inglesaReconhecida() {
        assertTrue(TradutorRegras.isEnglishSrt(srt(60, 0, "I do not know what you want to do with that, but it is all right")));
        assertFalse(TradutorRegras.isEnglishSrt(srt(60, 0, "Eu não sei o que você quer fazer com isso, mas também está tudo bem porque foi muito bom")));
        assertFalse(TradutorRegras.isEnglishSrt(srt(10, 0, "too short")));
    }

    @Test public void definicaoLigadaPorOmissao() {
        assertTrue(TradutorRegras.settingOn(null));
        assertTrue(TradutorRegras.settingOn("1"));
        assertFalse(TradutorRegras.settingOn("0"));
        assertFalse(TradutorRegras.settingOn("false"));
    }

    @Test public void modeloEmDiscoSoValeCompleto() throws Exception {
        File d = Files.createTempDirectory("modelo").toFile();
        assertNull(TradutorModelo.version(d));
        File m = new File(d, "model.bin"), l = new File(d, "lex.bin"), v = new File(d, "vocab.spm");
        Files.write(m.toPath(), new byte[100]); Files.write(l.toPath(), new byte[20]); Files.write(v.toPath(), new byte[5]);
        TradutorModelo.writeConfig(d, new String[]{"model.bin", "lex.bin", "vocab.spm"});
        String man = "model.bin\tmodel\t100\nlex.bin\tlex\t20\nvocab.spm\tvocab\t5\nversao\t2.1\n";
        Files.write(new File(d, TradutorModelo.MANIFEST).toPath(), man.getBytes(StandardCharsets.UTF_8));
        assertEquals("2.1", TradutorModelo.version(d));
        assertTrue(TradutorModelo.present(d));
        String cfg = new String(Files.readAllBytes(new File(d, TradutorModelo.CONFIG).toPath()), StandardCharsets.UTF_8);
        assertTrue(cfg.contains("relative-paths: true") && cfg.contains("- model.bin") && cfg.contains("gemm-precision: int8shiftAlphaAll") && cfg.contains("ssplit-prefix-file: " + d.getAbsolutePath()));
        assertTrue(new File(d, "nonbreaking_prefix.en").length() > 50);
        Files.write(v.toPath(), new byte[4]);        // ficheiro truncado: o modelo deixa de valer
        assertNull(TradutorModelo.version(d));
    }

    @Test public void cacheGuardaAPrimeiraVezEUsaTudoNaSegunda() throws Exception {
        File d = Files.createTempDirectory("cache").toFile();
        String k = SubTranslate.cacheKey("tt0111161", "abc123", "emb", "bergamot-enpt-2.1");
        assertNull(SubTranslate.cacheGet(d, k, TradutorFlow.MAX_AGE_MS, System.currentTimeMillis()));
        SubTranslate.cachePut(d, k, "x", true);
        assertEquals("x", SubTranslate.cacheGet(d, k, TradutorFlow.MAX_AGE_MS, System.currentTimeMillis()));
        assertFalse(k.equals(SubTranslate.cacheKey("tt0111161", "abc123", "h:http://a/b", "bergamot-enpt-2.1")));   // outra inglesa = outra entrada
        assertFalse(k.equals(SubTranslate.cacheKey("tt0111161", "abc123", "emb", "bergamot-enpt-2.2")));            // outro modelo invalida
        assertFalse(k.contains("tt0111161"));   // a chave é um SHA-1: nunca o endereço nem o título em claro
    }

    @Test public void relatorioTemOQueSePede() {
        TradutorFlow.Result r = new TradutorFlow.Result();
        r.source = SubTranslate.Source.EMBEDDED; r.hashMatch = true; r.modelVersion = "2.1"; r.total = 1512; r.translated = 1490; r.skipped = 22;
        r.translateMs = 41_300; r.loadMs = 900; r.peakKb = 340_000; r.totalMs = 44_000;
        String b = TradutorFlow.reportBody(r, null, 0);
        assertTrue(b, b.contains("tradutor=Bergamot en-pt") && b.contains("fonte_en=embutida") && b.contains("tempo_traduzir_s=41.3") && b.contains("falas=1512 traduzidas=1490") && b.contains("ram_pico_mb=332"));
        assertFalse(b.contains("http"));
    }

    /** espanhol, francês, alemão e italiano: a tradução só passa se for mesmo dessa língua; para inglês não se traduz */
    @Test public void traduzParaTodasAsLinguasDosPerfis() {
        String[] ls = {"pt", "es", "fr", "de", "it"};
        String en = srt(60, 1000, "I do not know what you want to do with that, but it is fine");
        for (String l : ls) {
            assertTrue(l, TradutorRegras.target(l));
            assertEquals(l, SubtitleSync.otherLangOf(TradutorRegras.code(l)));
            assertNotNull(l, TradutorRegras.validate(en, en, l));
            for (String o : ls) assertEquals(l + " por " + o, l.equals(o), TradutorRegras.validate(en, srt(60, 1000, TradutorRegras.fakeLine(l)), o) == null);
        }
        assertFalse(TradutorRegras.target("en"));
        assertEquals("PT (tradução no aparelho)", TradutorRegras.label("pt"));
        assertEquals("Deutsch (tradução no aparelho)", TradutorRegras.label("de"));
    }
}
