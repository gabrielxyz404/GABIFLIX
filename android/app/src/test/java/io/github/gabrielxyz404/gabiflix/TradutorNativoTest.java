package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import org.junit.Assume;
import org.junit.Test;

/**
 * A prova a sério, com o Bergamot nativo (só corre onde existem GF_BERGAMOT_SO e GF_FIXTURE: o runner Linux ARM do CI; no resto fica ignorado).
 * Descarrega o modelo da Mozilla pelo MESMO código do app (TradutorModelo), traduz uma legenda inglesa e confirma a língua + os mesmos tempos;
 * depois traduz uma legenda do tamanho de um filme (~1500 falas) e regista tempo e RAM de pico em GF_OUT.
 */
public class TradutorNativoTest {
    private static String env(String k) { String v = System.getenv(k); return v == null || v.isEmpty() ? null : v; }

    /** a língua de destino: um modelo por processo, por isso cada uma corre à parte (GF_LANG) */
    private static final String LINGUA = env("GF_LANG") == null ? "pt" : env("GF_LANG");

    private static NativeBergamot abrir(File md) throws Exception {
        if (TradutorModelo.version(md) == null) TradutorModelo.download(md, LINGUA, null, null);
        String ver = TradutorModelo.version(md);
        assertTrue("modelo descarregado e verificado", ver != null);
        return new NativeBergamot(new File(md, TradutorModelo.CONFIG).getPath(), "en" + LINGUA + "-" + ver);
    }

    @Test public void traduzALegendaDeFixtureParaPortuguesComOsMesmosTempos() throws Exception {
        String so = env("GF_BERGAMOT_SO"), fx = env("GF_FIXTURE");
        Assume.assumeTrue(so != null && fx != null);
        assertTrue(NativeBergamot.loadFrom(so));
        File md = new File(env("GF_MODEL_DIR") != null ? env("GF_MODEL_DIR") : Files.createTempDirectory("enpt").toString());
        String en = new String(Files.readAllBytes(new File(fx).toPath()), StandardCharsets.UTF_8);
        List<SubTranslate.Entry> es = SubTranslate.parse(en);
        assertTrue(es.size() >= 100);
        long t0 = System.nanoTime();
        NativeBergamot eng = abrir(md);
        long loadMs = (System.nanoTime() - t0) / 1_000_000;
        try {
            SubTranslate.Stats st = SubTranslate.translate(es, eng, 0, 48, 0, null, null);
            String pt = SubTranslate.toSrt(es);
            System.out.println("GFTR fixture falas=" + st.total + " traduzidas=" + st.translated + " ms=" + st.ms + " carregar_ms=" + loadMs + " pico_kb=" + NativeBergamot.peakRssKb());
            assertEquals(0, st.failedBatches);
            assertNull("a língua pedida, os mesmos tempos e quase todas as falas", TradutorRegras.validate(en, pt, LINGUA));
            assertTrue(TradutorRegras.looks(LINGUA, pt));
            assertTrue(SubTranslate.sameTimes(SubTranslate.parse(en), SubTranslate.parse(pt)));
            // um exemplo visível no registo do CI
            List<SubTranslate.Entry> back = SubTranslate.parse(pt);
            for (int i = 0; i < 4; i++) System.out.println("GFTR " + SubTranslate.fmt(es.get(i).startMs) + " | " + es.get(i).plain.replace('\n', ' ') + "  =>  " + back.get(i).plain.replace('\n', ' '));
            // o inglês não pode ter sobrado em todas as falas
            assertTrue(!pt.contains("Alice was beginning to get very tired"));
            filme(eng, en);
            ok = true;
        } finally { eng.close(); }
    }

    private static volatile boolean ok = false;

    /** o Marian aborta ao destruir os seus estáticos quando a JVM sai (no telemóvel o processo :traducao é morto com killProcess, por isso nunca chega lá): no CI sai-se sem passar por aí */
    @org.junit.AfterClass public static void fim() {
        System.out.println("GFTR fim ok=" + ok);
        System.out.flush();
        if (ok && env("GF_HALT") != null) Runtime.getRuntime().halt(0);
    }

    /** uma legenda do tamanho de um filme (~1500 falas), com o MESMO modelo (um por processo) */
    private static void filme(NativeBergamot eng, String base) throws Exception {
        List<SubTranslate.Entry> one = SubTranslate.parse(base);
        // 14 cópias da fixture, cada uma deslocada: 1512 falas (um filme de ~2 h)
        long span = one.get(one.size() - 1).endMs + 5000;
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (int copy = 0; copy < 14; copy++) for (SubTranslate.Entry e : one) {
            sb.append(++n).append('\n').append(SubTranslate.fmt(e.startMs + copy * span)).append(" --> ").append(SubTranslate.fmt(e.endMs + copy * span)).append('\n').append(e.raw).append("\n\n");
        }
        String en = sb.toString();
        List<SubTranslate.Entry> es = SubTranslate.parse(en);
        {
            // como no telemóvel: lotes pequenos primeiro; "primeiras" = quando o leitor já tem falas para mostrar (24)
            final long t0 = System.nanoTime();
            final long[] first = {0};
            SubTranslate.Stats st = SubTranslate.translate(es, eng, 0, 12, 48, 0, null, (d, t) -> { if (first[0] == 0 && d >= 24) { first[0] = (System.nanoTime() - t0) / 1_000_000; System.out.println("GFTR primeiras falas=" + d + " ms=" + first[0]); } });
            String pt = SubTranslate.toSrt(es);
            long peak = NativeBergamot.peakRssKb();
            String line = "GFTR filme falas=" + st.total + " traduzidas=" + st.translated + " musica=" + st.skippedMusic + " ms=" + st.ms + " pico_mb=" + peak / 1024 + " falhas=" + st.failedBatches;
            System.out.println(line);
            String out = env("GF_OUT");
            if (out != null) Files.write(new File(out).toPath(), (line + "\n").getBytes(StandardCharsets.UTF_8));
            assertTrue(st.total >= 1500);
            assertNull(TradutorRegras.validate(en, pt, LINGUA));
        }
    }
}
