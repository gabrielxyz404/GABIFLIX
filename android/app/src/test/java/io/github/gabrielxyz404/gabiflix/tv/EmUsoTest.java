package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

public class EmUsoTest {
    @After public void limpa() { SourceItem.setBusy(null); SourceItem.setAudioPref(""); }

    private static SourceItem src(String name, String title) {
        Conta.Source s = new Conta.Source();
        s.name = name; s.title = title; s.url = "http://x/";
        return SourceItem.parse(s);
    }

    private static EmUso.State state(String provider, int n) {
        List<EmUso.Use> l = new ArrayList<>();
        for (int i = 0; i < n; i++) l.add(new EmUso.Use(provider));
        return new EmUso.State(l);
    }

    @Test public void reconheceOServico() {
        assertEquals("rd", EmUso.providerOf("[RD+] Torrentio 1080p", ""));
        assertEquals("rd", EmUso.providerOf("Comet 4k", "Real-Debrid"));
        assertEquals("tb", EmUso.providerOf("[TB⚡] Comet", ""));
        assertNull(EmUso.providerOf("[AD+] Torrentio", ""));
        assertNull(EmUso.providerOf(null, null));
    }

    @Test public void cheioComUmaRdOuCincoTorbox() {
        assertEquals(Collections.singleton("RD"), state("rd", 1).busy());
        assertTrue(state("tb", 4).busy().isEmpty());
        assertEquals(Collections.singleton("TB"), state("tb", 5).busy());
        assertEquals("O Real-Debrid está em uso. Escolhe uma fonte TorBox.", state("rd", 1).banner());
        assertEquals("", EmUso.NONE.banner());
    }

    @Test public void comRdEmUsoATorboxVaiAFrenteEARdContinuaNaSeccao() {
        List<SourceItem> l = new ArrayList<>();
        for (int i = 0; i < 6; i++) l.add(src("[RD+] Torrentio 1080p", "Filme.1080p.WEB-DL\n" + (6 + i) + " GB"));
        for (int i = 0; i < 6; i++) l.add(src("[TB+] Torrentio 1080p", "Filme.1080p.WEB-DL\n" + (2 + i * 0.2) + " GB"));
        assertEquals("RD", SourceItem.best(l).service);   // sem nada em uso: a maior
        SourceItem.setBusy(new HashSet<>(Arrays.asList("RD")));
        assertEquals("TB", SourceItem.best(l).service);
        List<SourceItem> top = SourceItem.sections(l, true).get(0).items;
        assertEquals(5, top.size());
        assertEquals("TB", top.get(0).service);
        assertEquals("TB", top.get(2).service);
        assertEquals("RD", top.get(3).service);
        assertEquals("RD", top.get(4).service);
    }

    @Test public void soComRealDebridAMelhorContinuaASerRdEmUso() {
        SourceItem.setBusy(new HashSet<>(Arrays.asList("RD")));
        SourceItem best = SourceItem.best(Arrays.asList(src("[RD+] A 1080p", "x"), src("[RD+] B 4k", "y")));
        assertEquals("RD", best.service);
        assertTrue(best.inUse());   // a janela mostra a mensagem em vez de abrir
    }

    @Test public void torboxEmCachePorDescarregarAindaGanhaARdEmUso() {
        SourceItem.setBusy(new HashSet<>(Arrays.asList("RD")));
        List<SourceItem> l = Arrays.asList(src("[RD+] A 1080p", "x"), src("[TB download] B 1080p", "y"));
        assertEquals("TB", SourceItem.best(l).service);
    }
}
