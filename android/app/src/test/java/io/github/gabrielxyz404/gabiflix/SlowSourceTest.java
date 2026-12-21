package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import org.junit.Test;

/** «Esta fonte está lenta»: os mesmos casos de mac/tests/lenta/main.swift */
public class SlowSourceTest {
    /** segmentos {de, até, parado(0/1), ignorar(0/1)}, ticks de 0,4 s; devolve o segundo do aviso (-1 = nunca) */
    private static double run(double total, double[]... segs) {
        SlowSource.Detector d = new SlowSource.Detector();
        for (double t = 1.0; t <= total; t += 0.4) {
            boolean st = false, ig = false;
            for (double[] s : segs) if (t >= s[0] && t < s[1]) { st = s[2] == 1; ig = s[3] == 1; }
            if (d.tick(t, st, ig)) return t;
        }
        return -1;
    }

    private static double[] seg(double a, double b, boolean stalled, boolean ignore) { return new double[]{a, b, stalled ? 1 : 0, ignore ? 1 : 0}; }

    @Test
    public void semParagensNuncaAvisa() { assertEquals(-1, run(600), 0); }

    @Test
    public void duasParagensCurtasNaoAvisam() { assertEquals(-1, run(300, seg(10, 12, true, false), seg(60, 62, true, false)), 0); }

    @Test
    public void tresParagensEmTresMinutosAvisam() {
        assertTrue(run(300, seg(10, 12, true, false), seg(60, 62, true, false), seg(120, 122, true, false)) > 0);
    }

    @Test
    public void tresParagensEspalhadasPorMaisDeTresMinutosNaoAvisam() {
        assertEquals(-1, run(400, seg(10, 12, true, false), seg(100, 102, true, false), seg(250, 252, true, false)), 0);
    }

    @Test
    public void onzeSegundosSeguidosParadoAvisa() {
        double t = run(100, seg(20, 31, true, false));
        assertTrue("avisou em " + t, t > 29 && t < 32);
    }

    @Test
    public void oitoSegundosParadoNaoAvisa() { assertEquals(-1, run(100, seg(20, 28, true, false)), 0); }

    @Test
    public void arranqueESaltoNaoContam() {
        assertEquals(-1, run(100, seg(1, 40, true, true)), 0);
        assertEquals(-1, run(100, seg(30, 45, true, true)), 0);
        assertEquals("a pausa fecha a paragem aberta sem a prolongar", -1, run(100, seg(10, 14, true, false), seg(14, 100, true, true)), 0);
    }

    @Test
    public void soAvisaUmaVez() {
        SlowSource.Detector d = new SlowSource.Detector();
        int n = 0;
        for (double t = 1.0; t < 200; t += 0.4) if (d.tick(t, t > 20 && t < 60, false)) n++;
        assertEquals(1, n);
        assertEquals(1, d.stopsTotal());
    }

    private static EpisodeFlow.Src src(String addon, String file, double gb) {
        EpisodeFlow.Src s = new EpisodeFlow.Src();
        s.addon = addon; s.filename = file;
        s.size = (long) (gb * 1073741824.0);
        s.url = "https://x.invalid/" + addon + "/" + file;
        return s;
    }

    @Test
    public void escolheAFonteMaisLeve() {
        EpisodeFlow.Src cur = src("torbox", "Hulk.2008.2160p.UHD.BluRay.REMUX.DTS-X.7.1.mkv", 58.3);
        List<EpisodeFlow.Src> pool = Arrays.asList(cur,
                src("torbox", "Hulk.2008.1080p.BluRay.x264-GRP.mkv", 12.0),
                src("torbox", "Hulk.2008.1080p.WEB-DL.x265.mkv", 3.5),
                src("rd", "Hulk.2008.1080p.BluRay.x265.mkv", 3.0),
                src("torbox", "Hulk.2008.720p.BluRay.x264.mkv", 1.4),
                src("torbox", "Hulk.2008.2160p.HEVC.WEB.mkv", 40.0),
                src("torbox", "Hulk.2008.1080p.CAM.mkv", 0.3));
        EpisodeFlow.Src p = SlowSource.lighter(cur, pool, new HashSet<>(), new HashSet<>());
        assertEquals("1080p do mesmo addon, a maior que cabe em 60 % (≥ 700 MB)", "Hulk.2008.1080p.BluRay.x264-GRP.mkv", p.filename);
        HashSet<String> ids = new HashSet<>(Collections.singleton(EpisodeFlow.identity(pool.get(1))));
        HashSet<String> urls = new HashSet<>(Collections.singleton(pool.get(1).url));
        assertEquals("não repete a já tentada", "Hulk.2008.1080p.WEB-DL.x265.mkv", SlowSource.lighter(cur, pool, ids, urls).filename);
        List<EpisodeFlow.Src> sem1080 = Arrays.asList(pool.get(0), pool.get(4), pool.get(5));
        assertEquals("sem 1080p: o 4K mais leve ganha ao 720p", "Hulk.2008.2160p.HEVC.WEB.mkv", SlowSource.lighter(cur, sem1080, new HashSet<>(), new HashSet<>()).filename);
        assertNull("sem mais leves", SlowSource.lighter(pool.get(4), Arrays.asList(pool.get(4), pool.get(0)), new HashSet<>(), new HashSet<>()));
        assertNull("evita a mesma fonte", SlowSource.lighter(cur, Collections.singletonList(cur), new HashSet<>(), new HashSet<>()));
    }

    @Test
    public void semTamanhoVaiPelaResolucao() {
        EpisodeFlow.Src a = src("rd", "Filme.2160p.mkv", 0), b = src("rd", "Filme.1080p.mkv", 0), c = src("rd", "Filme.720p.mkv", 0);
        assertEquals("Filme.1080p.mkv", SlowSource.lighter(a, Arrays.asList(a, c, b), new HashSet<>(), new HashSet<>()).filename);
        assertNull("mesma resolução, sem tamanho: nada", SlowSource.lighter(b, Arrays.asList(b, src("rd", "Outro.1080p.mkv", 0)), new HashSet<>(), new HashSet<>()));
        EpisodeFlow.Src cur = src("torbox", "Hulk.2160p.mkv", 58.3), semLink = src("rd", "Filme.1080p.sem.link.mkv", 2);
        semLink.url = "";
        assertNull("sem link direto não serve", SlowSource.lighter(cur, Arrays.asList(cur, semLink), new HashSet<>(), new HashSet<>()));
    }

    @Test
    public void linhaRede() {
        long gb583 = (long) (58.3 * 1073741824.0);
        assertEquals("58,3 GB", SlowSource.sizeText(gb583));
        assertEquals("700 MB", SlowSource.sizeText(700L * 1048576));
        assertEquals("?", SlowSource.sizeText(0));
        assertEquals(76, Math.round(SlowSource.videoMbps(gb583, 6_600_000)));
        assertEquals("rede: ficheiro=58,3 GB video=3840x2160 debito_video=76 Mbps download=35 Mbps paragens=10 parado_s=31 → a fonte é mais pesada do que a ligação",
                SlowSource.redeLine(gb583, 6_600_000, 3840, 2160, 35, 10, 31));
        assertTrue(SlowSource.redeLine(3L * 1073741824, 6_000_000, 1920, 1080, 80, 0, 0).endsWith("a ligação chega para o vídeo"));
        assertEquals("rede: ficheiro=? video=0x0 debito_video=? download=? paragens=2 parado_s=5 → sem dados para comparar a ligação com o vídeo",
                SlowSource.redeLine(0, 0, 0, 0, 0, 2, 5));
    }
}
