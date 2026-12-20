package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** a interpretação das fontes (janela de fontes da TV) com as formas de texto de Torrentio, TorrentsDB e Comet (dados inventados) */
public class SourceItemTest {
    private static SourceItem p(String name, String title) {
        Conta.Source s = new Conta.Source();
        s.addon = "A"; s.name = name; s.title = title; s.url = "http://x/" + Math.abs((name + title).hashCode());
        return SourceItem.parse(s);
    }

    @Test public void torrentio() {
        SourceItem i = p("[RD+] Torrentio 4k DV | HDR", "Filme.2026.2160p.WEB-DL.DV.HDR10.DDP5.1.Atmos.x265-GRP\n👤 120 💾 18.4 GB ⚙️ ThePirateBay\nPortuguese / English");
        assertEquals("RD", i.service); assertTrue(i.cached);
        assertEquals("4K", i.quality); assertEquals(4, i.qRank);
        assertEquals("DV + HDR10", i.hdrFmt); assertEquals("Atmos 5.1", i.audio);
        assertEquals("WEB-DL x265", i.type); assertEquals(18.4, i.sizeGb, 0.01); assertTrue(i.pt);
        assertEquals("DV + HDR10 · Atmos 5.1", i.kindLine());
        assertEquals("WEB-DL x265 · 18,4 GB · PT", i.metaLine());
        assertEquals("⚡ Imediato", i.stateLabel());
        SourceItem d = p("[TB download] Torrentio 1080p", "Filme.2026.1080p.BluRay.x264-GRP\n👤 5 💾 8.7 GB ⚙️ 1337x");
        assertEquals("TB", d.service); assertFalse(d.cached); assertEquals("A preparar", d.stateLabel());
        assertEquals("1080p", d.quality); assertEquals("BluRay", d.type);
        SourceItem dl = p("[RD download] Torrentio 720p", "Filme.720p.WEBRip\n💾 900 MB");
        assertFalse(dl.cached); assertEquals(900 / 1024.0, dl.sizeGb, 0.001); assertEquals("900 MB", SourceItem.sizeLabel(dl.sizeGb));
    }

    @Test public void torrentsDb() {
        SourceItem i = p("TorrentsDB RD+ 1080p", "Filme 2026 1080p WEBRip x265 AAC 2.0 Legendas PT\n💾 2.3 GB");
        assertEquals("RD", i.service); assertTrue(i.cached);
        assertEquals("1080p", i.quality); assertEquals("WEBRip x265", i.type);
        assertTrue(i.subsPt); assertEquals("2.0", i.audio);
        assertEquals("2.0 · legendas PT", i.kindLine());
        SourceItem t = p("TorrentsDB TB⚡ 4K", "Filme.2160p.HDR.WEB-DL.DDP5.1\n💾 14,2 GB");
        assertEquals("TB", t.service); assertTrue(t.cached); assertEquals("HDR", t.hdrFmt); assertEquals("5.1", t.audio);
        assertEquals("14,2 GB", SourceItem.sizeLabel(t.sizeGb));
    }

    @Test public void comet() {
        SourceItem i = p("[RD⚡] Comet 4k", "📄 Filme.2026.2160p.REMUX.HEVC.HDR.TrueHD.Atmos.7.1\n💾 52.8 GB 👤 9 🔎 torrentio\n🇵🇹");
        assertEquals("RD", i.service); assertTrue(i.cached);
        assertEquals("REMUX", i.type); assertEquals("Atmos 7.1", i.audio); assertTrue(i.pt);
        assertEquals(2, i.sizeTier());
        SourceItem w = p("[TB⬇️] Comet 1080p", "Filme.1080p.WEB-DL.DD5.1\n💾 3.6 GB");
        assertEquals("TB", w.service); assertFalse(w.cached);
        SourceItem u = p("Comet 4K", "Filme.2160p.WEB\n💾 9.9 GB");           // sem serviço: sem selo
        assertEquals("", u.service); assertEquals("", SourceItem.serviceName(u.service)); assertEquals("SDR", u.kindLine());
    }

    @Test public void nomesDosServicosEPalavras() {
        assertEquals("RD", p("Real-Debrid 1080p", "x").service);
        assertEquals("TB", p("Addon", "TorBox cached 720p").service);
        assertEquals("RD", p("RD Addon 1080p", "x").service);
        assertEquals("", p("Addon 2 TB 1080p", "Filme 2 TB").service);   // "2 TB" (terabytes) não é TorBox
        assertEquals("Real-Debrid", SourceItem.serviceName("RD")); assertEquals("TorBox", SourceItem.serviceName("TB"));
    }

    @Test public void qualidadeSemFalsosPositivos() {
        assertEquals(0, p("A", "Filme SDR HDR10").qRank);     // "SDR" não é "SD"
        assertEquals(1, p("A", "Filme 480p").qRank);
        assertEquals("Outras", SourceItem.groupOf(1)); assertEquals("Outras", SourceItem.groupOf(0));
        assertEquals("4K", SourceItem.groupOf(4)); assertEquals("1080p", SourceItem.groupOf(3)); assertEquals("720p", SourceItem.groupOf(2));
        assertEquals(4, p("A", "Filme UHD BluRay").qRank);
        assertEquals("", p("A", "Filme HDRip 1080p").hdrFmt);  // HDRip não é HDR
    }

    @Test public void melhorFonte() {
        SourceItem remux4k = p("[RD+] A 4k", "F.2160p.REMUX.DV.HDR.TrueHD.Atmos.7.1\n💾 52 GB");
        SourceItem web4k = p("[RD+] B 4k", "F.2160p.WEB-DL.HDR10.DDP5.1\n💾 18 GB");
        SourceItem web4kLento = p("[RD download] C 4k", "F.2160p.WEB-DL.DV.HDR.Atmos.7.1\n💾 20 GB");   // ainda não está pronta
        SourceItem full = p("[RD+] D 1080p", "F.1080p.WEB-DL\n💾 4 GB");
        List<SourceItem> l = new ArrayList<>(Arrays.asList(remux4k, web4kLento, full, web4k));
        assertSame(web4k, SourceItem.best(l));                   // pronta, 4K, tamanho razoável (o REMUX de 52 GB não ganha)
        l.remove(web4k); l.remove(remux4k);
        assertSame(full, SourceItem.best(l));                    // 1080p pronta ganha à 4K que ainda não está pronta
        assertNull(SourceItem.best(new ArrayList<>()));
        SourceItem hdr = p("[RD+] E 1080p", "F.1080p.WEB-DL.HDR.DDP5.1\n💾 6 GB"), sdr = p("[RD+] F 1080p", "F.1080p.WEB-DL.AAC2.0\n💾 3 GB");
        assertSame(hdr, SourceItem.best(Arrays.asList(sdr, hdr)));   // mesma qualidade: HDR primeiro
        SourceItem a = p("[RD+] G 1080p", "F.1080p.WEB-DL.DDP5.1\n💾 6 GB"), b = p("[RD+] H 1080p", "F.1080p.WEB-DL.DDP5.1\n💾 3 GB");
        assertSame(a, SourceItem.best(Arrays.asList(a, b)));        // 1080p: 6 GB está no tamanho bom (4–15 GB), 3 GB fica abaixo do mínimo
    }

    @Test public void tamanhos() {
        assertEquals("18 GB", SourceItem.sizeLabel(18)); assertEquals("4,5 GB", SourceItem.sizeLabel(4.5));
        assertEquals("52,8 GB", SourceItem.sizeLabel(52.8)); assertEquals("", SourceItem.sizeLabel(0));
    }
}
