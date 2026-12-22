package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** A SurfaceView só em 4K ou HDR, e a guarda que recua para a TextureView quando não aparecem quadros nos primeiros segundos. */
public class Video4kTest {
    @Test public void fonte4kOuHdrAbreLogoNaSurfaceView() {
        assertTrue(Video4k.surfaceFromStart(true, false));
        assertTrue(Video4k.surfaceFromStart(false, true));
        assertFalse(Video4k.surfaceFromStart(false, false));
    }

    @Test public void soEm4kOuHdr() {
        assertTrue(Video4k.wantSurface(3840, 2160, false));
        assertTrue(Video4k.wantSurface(3840, 1600, false));      // 4K em ecrã largo: a largura chega
        assertTrue(Video4k.wantSurface(4096, 2160, false));
        assertFalse(Video4k.wantSurface(1920, 1080, false));
        assertFalse(Video4k.wantSurface(1920, 800, false));
        assertFalse(Video4k.wantSurface(2560, 1440, false));
        assertFalse(Video4k.wantSurface(0, 0, false));           // ainda não se sabe: TextureView
        assertTrue(Video4k.wantSurface(1920, 1080, true));       // HDR em 1080p também
        assertTrue(Video4k.wantSurface(0, 0, true));
    }

    @Test public void fonteDizHdr() {
        assertTrue(Video4k.claimsHdr("[RD+] Torrentio 4k DV | HDR", ""));
        assertTrue(Video4k.claimsHdr("x", "Oppenheimer.2023.2160p.WEB-DL.DV.HDR10.DDP5.1.Atmos.x265-GRP"));
        assertTrue(Video4k.claimsHdr("x", "Filme 2160p Dolby Vision"));
        assertTrue(Video4k.claimsHdr("x", "Filme.2160p.HDR10+.x265"));
        assertTrue(Video4k.claimsHdr("x", "Filme.2160p.HLG"));
        assertFalse(Video4k.claimsHdr("x", "Filme.2018.1080p.HDRip.x264"));
        assertFalse(Video4k.claimsHdr("x", "Filme.720p.HDTV.x264"));
        assertFalse(Video4k.claimsHdr("x", "Filme.2160p.WEB-DL.x265"));
        assertFalse(Video4k.claimsHdr((String) null));
    }

    @Test public void vistaQueDesenhaFicaSemFallback() {
        Video4k.Guard g = new Video4k.Guard(100);
        assertEquals(Video4k.Guard.WAIT, g.step(500, true, 100, 1));
        assertEquals(Video4k.Guard.WAIT, g.step(500, true, 101, 1));
        assertEquals(Video4k.Guard.OK, g.step(500, true, 103, 1));
    }

    @Test public void semQuadrosRecuaDepoisDe6sAtivos() {
        Video4k.Guard g = new Video4k.Guard(0);
        int r = Video4k.Guard.WAIT;
        long t = 0;
        while (r == Video4k.Guard.WAIT && t < 20000) { t += 500; r = g.step(500, true, 0, 1); }
        assertEquals(Video4k.Guard.FALL_BACK, r);
        assertEquals(6000, t);
    }

    @Test public void bufferingEPausaNaoContam() {
        Video4k.Guard g = new Video4k.Guard(0);
        for (int i = 0; i < 100; i++) assertEquals(Video4k.Guard.WAIT, g.step(500, false, 0, 1));   // 50 s a carregar: nada
        assertEquals(Video4k.Guard.WAIT, g.step(500, true, 0, 1));
    }

    @Test public void erroDoVoutRecuaLogo() {
        Video4k.Guard g = new Video4k.Guard(0);
        assertEquals(Video4k.Guard.WAIT, g.step(500, true, 0, 1));
        g.error();
        assertEquals(Video4k.Guard.FALL_BACK, g.step(500, false, 0, 1));
    }

    @Test public void voutPerdidoRecuaAntesDeEsgotarOTempo() {
        Video4k.Guard g = new Video4k.Guard(0);
        int r = Video4k.Guard.WAIT;
        long t = 0;
        while (r == Video4k.Guard.WAIT && t < 20000) { t += 500; r = g.step(500, true, 0, 0); }
        assertEquals(Video4k.Guard.FALL_BACK, r);
        assertTrue("recuou antes dos 6 s: " + t, t < 6000);
    }

    @Test public void voutVoltaAntesDoLimiteNaoRecua() {
        Video4k.Guard g = new Video4k.Guard(0);
        assertEquals(Video4k.Guard.WAIT, g.step(1200, true, 0, 0));
        assertEquals(Video4k.Guard.WAIT, g.step(1000, true, 0, 0));
        assertEquals(Video4k.Guard.WAIT, g.step(500, true, 1, 1));    // voltou a haver imagem: o contador reinicia
        assertEquals(Video4k.Guard.WAIT, g.step(500, true, 2, 0));
    }
}
