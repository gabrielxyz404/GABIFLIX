package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

/** as três linhas do cartão da janela de fontes: a informação útil à frente e nada de «Sem detalhes» */
public class SourceItemCardTest {
    private static SourceItem p(String addon, String name, String title) {
        Conta.Source s = new Conta.Source();
        s.addon = addon; s.name = name; s.title = title; s.url = "http://x/" + Math.abs((name + title).hashCode());
        return SourceItem.parse(s);
    }

    @Test public void qualidadeEHdrPrimeiro() {
        SourceItem i = p("Torrentio", "[RD+] Torrentio 4k DV | HDR", "Filme.2026.2160p.WEB-DL.DV.HDR10.DDP5.1.Atmos.x265-GRP\n💾 18.4 GB\nPortuguese / English");
        assertEquals("4K · DV + HDR10", i.headline());
        assertEquals("WEB-DL x265 · Real-Debrid · Torrentio", i.originLine());
        assertEquals("Pronta", i.cacheLabel());
        assertFalse(i.detailLine().isEmpty());
        assertEquals(true, i.detailLine().startsWith("18,4 GB"));
        assertEquals(true, i.detailLine().contains("Atmos 5.1"));
    }

    @Test public void semHdrMostraAOrigemNaPrimeiraLinha() {
        SourceItem i = p("Comet", "[TB download] Comet 1080p", "Filme.1080p.BluRay.x264-GRP\n💾 8.7 GB");
        assertEquals("1080p · BluRay", i.headline());
        assertEquals("TorBox · Comet", i.originLine());
        assertEquals("A preparar", i.cacheLabel());
        assertEquals("8,7 GB", i.detailLine());
    }

    @Test public void nuncaVazio() {
        SourceItem i = p("", "Real-Debrid", "ficheiro");
        assertEquals("Fonte", i.headline());
        assertFalse(i.headline().contains("Sem detalhes"));
    }
}
