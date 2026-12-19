package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.json.JSONObject;
import org.junit.Test;

/** O extrator das etiquetas da janela de fontes (qualidade, áudio, tipo de som, tamanho, serviço) e o filtro dos links da internet. */
public class SourceTagsTest {
    @Test public void remuxUhdAtmos() {
        SourceTags t = SourceTags.of("[RD+] Torrentio\n4k DV | HDR", "Oppenheimer.2023.2160p.UHD.BluRay.REMUX.HDR.DV.HEVC.TrueHD.Atmos.7.1-GRP\n👤 80 💾 58.4 GB ⚙️ RARBG");
        assertEquals("4K", t.quality);
        assertEquals("DV + HDR", t.hdr);
        assertEquals("TrueHD Atmos 7.1", t.sound);
        assertEquals(58.4, t.sizeGb, 0.01);
        assertEquals("RD", t.service);
        assertTrue(t.cached);
    }

    @Test public void ddPlus51ComIdiomas() {
        SourceTags t = SourceTags.of("TB⚡ Comet 1080p", "Filme.2024.1080p.WEB-DL.DDP5.1.H264.Dual.PT-BR.ENG-GRP\n💾 4.2 GB");
        assertEquals("1080p", t.quality);
        assertEquals("", t.hdr);
        assertEquals("DD+ 5.1", t.sound);
        assertEquals(Arrays.asList("PT-BR", "EN"), t.langs);
        assertEquals("TB", t.service);
    }

    @Test public void dtsHdMa() {
        assertEquals("DTS-HD MA 7.1", SourceTags.sound("Movie 1080p BluRay DTS-HD.MA.7.1 x264"));
        assertEquals("DTS-HD MA 5.1", SourceTags.sound("Movie DTS-HD MA 5.1"));
        assertEquals("DTS:X 7.1", SourceTags.sound("Movie 2160p DTS-X 7.1"));
        assertEquals("DTS:X", SourceTags.sound("Movie 2160p DTS-X"));
        assertEquals("DTS 5.1", SourceTags.sound("Movie.DTS.5.1.x264"));
    }

    @Test public void ddEAac() {
        assertEquals("DD 5.1", SourceTags.sound("Movie.WEB-DL.DD5.1"));
        assertEquals("DD 5.1", SourceTags.sound("Movie AC3 5.1"));
        assertEquals("DD+ 5.1", SourceTags.sound("Movie E-AC-3 5.1"));
        assertEquals("DD+ Atmos 5.1", SourceTags.sound("Movie DDP5.1 Atmos"));
        assertEquals("AAC 2.0", SourceTags.sound("Movie WEBRip AAC2.0 x264"));
        assertEquals("AAC 2.0", SourceTags.sound("Movie WEBRip AAC 2.0 x264"));
        assertEquals("Atmos", SourceTags.sound("Movie Atmos"));
    }

    @Test public void soCanaisOuNada() {
        assertEquals("5.1", SourceTags.sound("Movie 1080p 5.1"));
        assertEquals("", SourceTags.sound("Movie 1080p WEB-DL x264"));
        assertEquals("", SourceTags.sound(null));
    }

    @Test public void numerosQueNaoSaoCanais() {
        assertEquals("", SourceTags.sound("Movie 2024 v1.20 12.0 GB"));
    }

    @Test public void semDadosNaoInventa() {
        SourceTags t = SourceTags.of("Addon", "Um filme qualquer");
        assertEquals("", t.quality);
        assertEquals("", t.hdr);
        assertEquals("", t.sound);
        assertTrue(t.langs.isEmpty());
        assertEquals(0, t.sizeGb, 0);
        assertEquals("", t.service);
    }

    @Test public void multi() {
        SourceTags t = SourceTags.of("Torrentio 720p", "Movie.720p.MULTi.x264");
        assertEquals("720p", t.quality);
        assertEquals(Arrays.asList("Multi"), t.langs);
    }

    @Test public void langCodes() {
        assertEquals(Arrays.asList("PT-BR", "PT", "EN"), SourceTags.langCodes("🇧🇷 🇵🇹 🇬🇧 +2"));
        assertEquals(Arrays.asList("EN"), SourceTags.langCodes("🇺🇸 🇬🇧"));
        assertTrue(SourceTags.langCodes("").isEmpty());
    }

    @Test public void linksDaInternetNaoSaoFontes() throws Exception {
        assertTrue(Conta.isWebLink(new JSONObject("{\"externalUrl\":\"https://site.com/x\"}")));
        assertTrue(Conta.isWebLink(new JSONObject("{\"ytId\":\"abc12345678\"}")));
        assertTrue(Conta.isWebLink(new JSONObject("{\"name\":\"sem nada\"}")));
        assertTrue(Conta.isWebLink(new JSONObject("{\"url\":\"magnet:?xt=1\"}")));
        assertFalse(Conta.isWebLink(new JSONObject("{\"url\":\"https://cdn.x/a.mkv\"}")));
        assertFalse(Conta.isWebLink(new JSONObject("{\"infoHash\":\"abcdef\"}")));
    }

    @Test public void parseStreamsDeixaSoTocaveis() throws Exception {
        String json = "{\"streams\":[{\"name\":\"A\",\"url\":\"https://cdn/a.mkv\"},{\"name\":\"B\",\"externalUrl\":\"https://site\"},"
                + "{\"name\":\"C\",\"ytId\":\"abc12345678\"},{\"name\":\"D\",\"infoHash\":\"abc\"}]}";
        java.util.List<Conta.Source> l = Conta.parseStreams(json, "X");
        assertEquals(2, l.size());
        assertEquals("A", l.get(0).name);
        assertEquals("D", l.get(1).name);
    }
}
