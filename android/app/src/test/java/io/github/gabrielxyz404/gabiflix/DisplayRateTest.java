package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

import io.github.gabrielxyz404.gabiflix.DisplayRate.Mode;

/** A escolha do modo do ecrã para a cadência do filme, com listas de modos de mentira (como as de um Fire TV Stick 4K Max). */
public class DisplayRateTest {
    // 1080p (o modo em que o Fire TV arranca) e 4K, com as cadências que uma TV costuma anunciar
    static final Mode P60 = new Mode(1, 1920, 1080, 60f);
    static final Mode P5994 = new Mode(2, 1920, 1080, 59.94f);
    static final Mode P50 = new Mode(3, 1920, 1080, 50f);
    static final Mode P30 = new Mode(4, 1920, 1080, 30f);
    static final Mode P2997 = new Mode(5, 1920, 1080, 29.97f);
    static final Mode P25 = new Mode(6, 1920, 1080, 25f);
    static final Mode P24 = new Mode(7, 1920, 1080, 24f);
    static final Mode P23976 = new Mode(8, 1920, 1080, 23.976f);
    static final Mode U60 = new Mode(11, 3840, 2160, 60f);
    static final Mode U30 = new Mode(12, 3840, 2160, 30f);
    static final Mode U25 = new Mode(13, 3840, 2160, 25f);
    static final Mode U24 = new Mode(14, 3840, 2160, 24f);
    static final Mode U23976 = new Mode(15, 3840, 2160, 23.976f);

    static final List<Mode> ALL = Arrays.asList(P60, P5994, P50, P30, P2997, P25, P24, P23976, U60, U30, U25, U24, U23976);

    static final float F23976 = 24000f / 1001f, F2997 = 30000f / 1001f, F5994 = 60000f / 1001f;

    @Test public void fpsFromTrack() {
        assertEquals(23.976f, DisplayRate.fps(24000, 1001), 0.001f);
        assertEquals(25f, DisplayRate.fps(25, 1), 0f);
        assertEquals(0f, DisplayRate.fps(0, 1), 0f);       // o libVLC não sabe
        assertEquals(0f, DisplayRate.fps(24, 0), 0f);
        assertEquals(0f, DisplayRate.fps(1, 1), 0f);       // lixo: 1 quadro por segundo
        assertEquals(0f, DisplayRate.fps(1000, 1), 0f);    // lixo: 1000
        assertEquals(0f, DisplayRate.fps(-24, 1), 0f);
    }

    @Test public void filme23976IdaAos23976() {
        assertEquals(P23976, DisplayRate.pick(P60, ALL, F23976));
        assertEquals(U23976, DisplayRate.pick(U60, ALL, F23976));   // em 4K fica em 4K
    }

    @Test public void filme24VaiAos24() {
        assertEquals(P24, DisplayRate.pick(P60, ALL, 24f));
        assertEquals(U24, DisplayRate.pick(U60, ALL, 24f));
    }

    @Test public void filme25Vai25() { assertEquals(P25, DisplayRate.pick(P60, ALL, 25f)); }

    @Test public void filme25SemOs25VaiAosCinquenta() {
        List<Mode> sem25 = new ArrayList<>(ALL); sem25.remove(P25);
        assertEquals(P50, DisplayRate.pick(P60, sem25, 25f));
    }

    @Test public void filme2997() {
        assertNull(DisplayRate.pick(P60, ALL, F2997));                       // 60 / 29,97 = 2,002: serve, não vale a troca
        assertEquals(P2997, DisplayRate.pick(P50, ALL, F2997));              // a 50 Hz não serve: vai ao 29,97
    }

    @Test public void filme30Vai30() { assertEquals(P30, DisplayRate.pick(P50, ALL, 30f)); }

    @Test public void filme5994DeUmModoA60NaoMuda() {
        // 60 / 59,94 = 1,001: repete um quadro a cada 17 s, não vale 1 a 3 s de ecrã preto
        assertNull(DisplayRate.pick(P60, ALL, F5994));
    }

    @Test public void filme50VaiAos50() { assertEquals(P50, DisplayRate.pick(P60, ALL, 50f)); }

    @Test public void jaServeNaoMuda() {
        assertNull(DisplayRate.pick(P24, ALL, 24f));
        assertNull(DisplayRate.pick(P50, ALL, 25f));          // 50 = 2 x 25
        assertNull(DisplayRate.pick(P60, ALL, 30f));          // 60 = 2 x 30
        assertNull(DisplayRate.pick(P24, ALL, F23976));       // 24 contra 23,976: 0,1 %, um quadro a cada 42 s
        assertNull(DisplayRate.pick(P23976, ALL, 24f));
        assertTrue(DisplayRate.serves(P60, 30f));
        assertFalse(DisplayRate.serves(P60, 24f));            // 60 / 24 = 2,5: o 3:2 que treme
        assertFalse(DisplayRate.serves(P60, 25f));            // 60 / 25 = 2,4
    }

    @Test public void maisBaixoDosMultiplos() {
        // com 24 e 48 Hz à escolha, 24
        Mode p48 = new Mode(20, 1920, 1080, 48f);
        assertEquals(P24, DisplayRate.pick(P60, Arrays.asList(P60, p48, P24), 24f));
        // só com 48: serve
        assertEquals(p48, DisplayRate.pick(P60, Arrays.asList(P60, p48), 24f));
    }

    @Test public void exatoGanhaAoQuaseIgual() {
        // filme a 24 e a TV tem 23,976 e 24: o 24 (exato)
        assertEquals(P24, DisplayRate.pick(P60, Arrays.asList(P60, P23976, P24), 24f));
        // filme a 23,976 e a TV só tem 24: serve (quase igual), melhor que o 3:2
        assertEquals(P24, DisplayRate.pick(P60, Arrays.asList(P60, P24), F23976));
        // filme a 23,976 e a TV tem os dois: o 23,976
        assertEquals(P23976, DisplayRate.pick(P60, Arrays.asList(P60, P24, P23976), F23976));
    }

    @Test public void nuncaMudaDeResolucao() {
        // só há 24 Hz em 4K e o ecrã está em 1080p: não troca (4K pelo menos demora mais e muda a interface)
        assertNull(DisplayRate.pick(P60, Arrays.asList(P60, U24, U23976), 24f));
        assertNull(DisplayRate.pick(U60, Arrays.asList(U60, P24), 24f));
    }

    @Test public void semNadaMelhor() {
        assertNull(DisplayRate.pick(P60, Collections.singletonList(P60), 24f));   // o emulador: um só modo
        assertNull(DisplayRate.pick(P60, Arrays.asList(P60, P50), 24f));          // 50 / 24 = 2,08: não serve
        assertNull(DisplayRate.pick(P60, Arrays.asList(P60, P5994), 24f));
    }

    @Test public void entradasInvalidas() {
        assertNull(DisplayRate.pick(null, ALL, 24f));
        assertNull(DisplayRate.pick(P60, null, 24f));
        assertNull(DisplayRate.pick(P60, ALL, 0f));
        assertNull(DisplayRate.pick(P60, ALL, Float.NaN));
        assertNull(DisplayRate.pick(P60, Arrays.asList(null, P60), 24f));
    }

    @Test public void desempataPeloMenorId() {
        Mode a = new Mode(30, 1920, 1080, 24f), b = new Mode(31, 1920, 1080, 24f);
        assertEquals(a, DisplayRate.pick(P60, Arrays.asList(P60, b, a), 24f));
    }

    @Test public void texto() {
        assertEquals("1920x1080 a 60 Hz", DisplayRate.describe(P60));
        assertEquals("3840x2160 a 23,976 Hz", DisplayRate.describe(U23976));
        assertEquals("1920x1080 a 59,94 Hz", DisplayRate.describe(P5994));
        assertEquals("23,976", DisplayRate.fpsText(F23976 > 23.9759f ? 23.976f : F23976));
        assertEquals("?", DisplayRate.fpsText(0f));
    }

    // telemóvel: o modo mais alto à mesma resolução (ecrã de 120 Hz que as apps deixam a 60 Hz)
    static final Mode H60 = new Mode(1, 1080, 2400, 60f), H90 = new Mode(2, 1080, 2400, 90f), H120 = new Mode(3, 1080, 2400, 120f), H120b = new Mode(4, 1080, 2400, 120f), Q120 = new Mode(5, 1440, 3200, 120f);

    @Test public void highestPicksTopRateSameResolution() {
        assertEquals(H120, DisplayRate.highest(H60, Arrays.asList(H60, H90, H120, H120b, Q120)));   // no empate, o menor id; nunca a resolução maior (Q120)
        assertEquals(H90, DisplayRate.highest(H60, Arrays.asList(H60, H90)));
    }

    @Test public void highestNullWhenAlreadyTopOrNothingToChoose() {
        assertNull(DisplayRate.highest(H120, Arrays.asList(H60, H90, H120)));
        assertNull(DisplayRate.highest(H60, Arrays.asList(H60)));
        assertNull(DisplayRate.highest(H60, Arrays.asList(H60, Q120)));   // outra resolução não conta
        assertNull(DisplayRate.highest(null, ALL));
        assertNull(DisplayRate.highest(H60, null));
        assertNull(DisplayRate.highest(H60, Collections.<Mode>emptyList()));
        assertNull(DisplayRate.highest(P60, Arrays.asList(P60, P5994)));   // ganhar menos de 1 Hz não vale uma troca
    }
}
