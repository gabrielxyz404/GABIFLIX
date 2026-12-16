package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import io.github.gabrielxyz404.gabiflix.PlayerRecovery.Action;
import io.github.gabrielxyz404.gabiflix.PlayerRecovery.Kind;
import io.github.gabrielxyz404.gabiflix.PlayerRecovery.State;

/** Vigia de quedas do player (mesma lógica e mesmos números do PlayerRecovery.swift do Mac). */
public class PlayerRecoveryTest {
    private static final long LEN = 7_200_000L;   // 2 h

    /** anda o relógio de 0,5 em 0,5 s com o tempo do filme parado em t; devolve a primeira ação que não é NONE (e quando) */
    private static Action stallUntilAction(PlayerRecovery r, double[] clock, long t, double maxSec) {
        for (double end = clock[0] + maxSec; clock[0] < end; clock[0] += 0.5) {
            Action a = r.observe(clock[0], t, LEN, State.PLAYING, true, false);
            if (a.kind != Kind.NONE) return a;
        }
        return Action.NONE;
    }

    private static void play(PlayerRecovery r, double[] clock, long fromMs, double seconds) {
        long t = fromMs;
        for (double end = clock[0] + seconds; clock[0] < end; clock[0] += 0.5) { t += 500; r.observe(clock[0], t, LEN, State.PLAYING, true, false); }
    }

    @Test public void normalPlaybackNeverActs() {
        PlayerRecovery r = new PlayerRecovery();
        double[] c = {0};
        long t = 100_000;
        for (int i = 0; i < 2000; i++) { t += 500; assertEquals(Kind.NONE, r.observe(c[0], t, LEN, State.PLAYING, true, false).kind); c[0] += 0.5; }
    }

    @Test public void stalledTimeClimbsTheLadderPlayThenReseekThenRebuild() {
        PlayerRecovery r = new PlayerRecovery();
        double[] c = {0};
        play(r, c, 0, 30);
        double t0 = c[0];
        Action a1 = stallUntilAction(r, c, 15_000, 60);
        assertEquals(Kind.RESUME, a1.kind);
        assertTrue("play aos ~6 s: " + (c[0] - t0), c[0] - t0 >= 6 && c[0] - t0 <= 7);
        c[0] += 0.5;
        Action a2 = stallUntilAction(r, c, 15_000, 60);
        assertEquals(Kind.RESEEK, a2.kind);
        assertEquals(15_000, a2.posMs);
        assertTrue("seek aos ~12 s: " + (c[0] - t0), c[0] - t0 >= 12 && c[0] - t0 <= 13);
        c[0] += 0.5;
        Action a3 = stallUntilAction(r, c, 15_000, 60);
        assertEquals(Kind.REBUILD, a3.kind);
        assertEquals(15_000, a3.posMs);
        assertTrue("refazer aos ~20 s: " + (c[0] - t0), c[0] - t0 >= 20 && c[0] - t0 <= 21);
    }

    @Test public void recoveryAtAnyRungResetsTheLadder() {
        PlayerRecovery r = new PlayerRecovery();
        double[] c = {0};
        play(r, c, 0, 10);
        assertEquals(Kind.RESUME, stallUntilAction(r, c, 5000, 30).kind);
        play(r, c, 5000, 5);    // voltou a andar
        assertEquals("a escada recomeça do primeiro degrau", Kind.RESUME, stallUntilAction(r, c, 9000, 30).kind);
    }

    @Test public void userPauseNeverTriggersAnything() {
        PlayerRecovery r = new PlayerRecovery();
        double[] c = {0};
        play(r, c, 0, 10);
        for (int i = 0; i < 1200; i++) { assertEquals(Kind.NONE, r.observe(c[0], 5000, LEN, State.PAUSED, true, true).kind); c[0] += 0.5; }
        // e ao retomar a contagem começa do zero (não herda os 10 minutos de pausa)
        assertEquals(Kind.NONE, r.observe(c[0], 5000, LEN, State.PLAYING, true, false).kind);
        c[0] += 5;
        assertEquals(Kind.NONE, r.observe(c[0], 5001, LEN, State.PLAYING, true, false).kind);
    }

    @Test public void suspendedClockDoesNotCountAsAStall() {
        PlayerRecovery r = new PlayerRecovery();
        double[] c = {0};
        play(r, c, 0, 10);
        c[0] += 600;   // aparelho a dormir 10 min
        assertEquals(Kind.NONE, r.observe(c[0], 5000, LEN, State.PLAYING, true, false).kind);
    }

    @Test public void falseEndInTheMiddleRebuildsAtThePosition() {
        PlayerRecovery r = new PlayerRecovery();
        double[] c = {0};
        play(r, c, 0, 10);
        Action a = r.observe(c[0], 3_000_000, LEN, State.ENDED, true, false);
        assertEquals(Kind.REBUILD, a.kind);
        assertEquals(3_000_000, a.posMs);
    }

    @Test public void trueEndFinishes() {
        PlayerRecovery r = new PlayerRecovery();
        assertEquals(Kind.FINISH, r.observe(1, LEN - 2000, LEN, State.ENDED, true, false).kind);
        // duração mal declarada: 0,5% do filme (36 s numa de 2 h) ainda é o fim
        PlayerRecovery r2 = new PlayerRecovery();
        assertEquals(Kind.FINISH, r2.observe(1, LEN - 30_000, LEN, State.ENDED, true, false).kind);
        // sem duração conhecida: fim
        PlayerRecovery r3 = new PlayerRecovery();
        assertEquals(Kind.FINISH, r3.observe(1, 50_000, 0, State.ENDED, true, false).kind);
    }

    /** a fonte morre ao abrir: o libVLC diz "a tocar" e logo "terminou", sem duração. Nunca FINISH (fechava o leitor): refaz e depois desiste, e quem chama passa à fonte seguinte */
    @Test public void sourceThatDiesOnOpenNeverFinishes() {
        for (State st : new State[]{State.ENDED, State.STOPPED}) for (boolean started : new boolean[]{true, false}) {
            PlayerRecovery r = new PlayerRecovery();
            int rebuilds = 0;
            Action last = Action.NONE;
            for (double now = 0; now < 60 && last.kind != Kind.GIVE_UP; now += 0.5) {
                last = r.observe(now, 0, 0, st, started, false);
                assertTrue(last.kind != Kind.FINISH);
                if (last.kind == Kind.REBUILD) { rebuilds++; r.rebuilt(now); }
            }
            assertEquals(2, rebuilds);
            assertEquals(Kind.GIVE_UP, last.kind);
        }
    }

    @Test public void errorInTheMiddleRebuilds() {
        PlayerRecovery r = new PlayerRecovery();
        assertEquals(Kind.REBUILD, r.observe(1, 600_000, LEN, State.ERROR, true, false).kind);
    }

    @Test public void stalledRightAtTheEndIsTheEnd() {
        PlayerRecovery r = new PlayerRecovery();
        double[] c = {0};
        long t = LEN - 1000;
        r.observe(c[0], t, LEN, State.PLAYING, true, false);
        Action a = Action.NONE;
        for (; c[0] < 20 && a.kind == Kind.NONE; c[0] += 0.5) a = r.observe(c[0], t, LEN, State.PLAYING, true, false);
        assertEquals(Kind.FINISH, a.kind);
    }

    @Test public void rebuildsAreBoundedThenGiveUp() {
        PlayerRecovery r = new PlayerRecovery();
        double[] c = {0};
        play(r, c, 0, 5);
        int rebuilds = 0;
        Action last = Action.NONE;
        for (int i = 0; i < 20; i++) {
            Action a = stallUntilAction(r, c, 5000, 200);
            while (a.kind == Kind.RESUME || a.kind == Kind.RESEEK) { c[0] += 0.5; a = stallUntilAction(r, c, 5000, 200); }
            last = a;
            if (a.kind == Kind.REBUILD) { rebuilds++; r.rebuilt(c[0]); c[0] += 0.5; } else break;
        }
        assertEquals(6, rebuilds);
        assertEquals(Kind.GIVE_UP, last.kind);
        assertTrue(r.isGaveUp());
        assertEquals(Kind.NONE, r.observe(c[0] + 1, 5000, LEN, State.ERROR, true, false).kind);
    }

    @Test public void goodPlaybackRestoresTheRebuildBudget() {
        PlayerRecovery r = new PlayerRecovery();
        double[] c = {0};
        play(r, c, 0, 5);
        for (int k = 0; k < 5; k++) {   // 5 quedas, cada uma seguida de 60 s de reprodução boa
            Action a = stallUntilAction(r, c, 5000, 200);
            while (a.kind != Kind.REBUILD) { c[0] += 0.5; a = stallUntilAction(r, c, 5000, 200); }
            r.rebuilt(c[0]);
            play(r, c, 5000, 60);
        }
        assertEquals(0, r.rebuildCount());
    }

    @Test public void immediateErrorsAreSpacedByMinGap() {
        PlayerRecovery r = new PlayerRecovery();
        assertEquals(Kind.REBUILD, r.observe(10, 600_000, LEN, State.ERROR, true, false).kind);
        assertEquals("segundo erro logo a seguir espera", Kind.NONE, r.observe(10.5, 600_000, LEN, State.ERROR, true, false).kind);
        assertEquals(Kind.REBUILD, r.observe(13.6, 600_000, LEN, State.ERROR, true, false).kind);
    }

    @Test public void openingThatHangsIsRetriedTwiceThenGivesUp() {
        PlayerRecovery r = new PlayerRecovery();
        int rebuilds = 0;
        Action last = Action.NONE;
        for (double now = 0; now < 400 && last.kind != Kind.GIVE_UP; now += 0.5) {
            Action a = r.observe(now, 0, 0, State.OPENING, false, false);
            if (a.kind == Kind.REBUILD) rebuilds++;
            if (a.kind != Kind.NONE) last = a;
            if (a.kind == Kind.REBUILD) r.rebuilt(now);
        }
        assertEquals(2, rebuilds);
        assertEquals(Kind.GIVE_UP, last.kind);
    }

    @Test public void openingThatKeepsLoadingIsNotRetried() {
        PlayerRecovery r = new PlayerRecovery();
        // carregamento lento mas vivo (o libVLC vai avisando o progresso): nunca refaz
        for (double now = 0; now < 300; now += 0.5) {
            if (((int) now) % 10 == 0) r.touchOpen(now);
            assertEquals(Kind.NONE, r.observe(now, 0, 0, State.OPENING, false, false).kind);
        }
    }

    @Test public void errorWhileOpeningRetriesAtOnce() {
        PlayerRecovery r = new PlayerRecovery();
        assertEquals(Kind.NONE, r.observe(0, 0, 0, State.OPENING, false, false).kind);
        assertEquals(Kind.REBUILD, r.observe(2, 0, 0, State.ERROR, false, false).kind);
    }

    @Test public void slowButAliveLoadingIsNotAStall() {
        PlayerRecovery r = new PlayerRecovery();
        double[] c = {0};
        play(r, c, 0, 10);
        // o tempo do filme não anda 3 minutos, mas o buffer vai avisando progresso a cada 5 s: nunca age
        for (int i = 0; i < 360; i++) {
            if (i % 10 == 0) r.alive(c[0]);
            assertEquals(Kind.NONE, r.observe(c[0], 5000, LEN, State.PLAYING, true, false).kind);
            c[0] += 0.5;
        }
        // e quando o aviso pára, a escada recomeça do primeiro degrau
        assertEquals(Kind.RESUME, stallUntilAction(r, c, 5000, 30).kind);
    }
}
