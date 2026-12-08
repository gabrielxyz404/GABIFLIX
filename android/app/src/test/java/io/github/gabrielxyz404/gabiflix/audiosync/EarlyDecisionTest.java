package io.github.gabrielxyz404.gabiflix.audiosync;

import static org.junit.Assert.*;

import org.junit.Test;

/** v4/T1-T2: o resultado "cedo" só sai quando é seguro e a auditoria compara com tolerância; os mesmos vetores correm no Swift (V3Parity) */
public class EarlyDecisionTest {
    private static Result accepted(double offset) {
        Result r = new Result();
        r.accepted = true; r.scale = 1.0; r.rawOffsetMs = offset; r.fitOffsetMs = offset;
        r.winsValid = 3; r.winsAgree = 3; r.winMaxDev = 40;
        r.winStrong = new boolean[]{true, true, true};
        return r;
    }

    @Test public void tresJanelasJaCertaESeguraSai() {
        AudioAligner.Params P = new AudioAligner.Params();
        Result r = accepted(0);
        assertTrue(AudioSyncSession.earlyThree(r, P));
        Decision d = Decision.early(r, 60_000, 0, P, false);
        assertNotNull(d);
        assertEquals(Decision.OK, d.kind);
    }

    @Test public void recusadaOuPorPartesNaoSai() {
        AudioAligner.Params P = new AudioAligner.Params();
        Result r = accepted(0);
        r.accepted = false;
        assertNull(Decision.early(r, 60_000, 0, P, false));
        assertFalse(AudioSyncSession.earlyThree(r, P));
        Result c = accepted(0);
        c.cutsWarning = true;
        assertFalse(AudioSyncSession.earlyThree(c, P));
    }

    @Test public void suspeitaNaoSai() {
        AudioAligner.Params P = new AudioAligner.Params();
        Result r = accepted(0);
        r.winMaxDev = P.suspectErrMs + 50;
        assertFalse(AudioSyncSession.earlyThree(r, P));
        Result f = accepted(3000);   // uma correção com o erro estimado alto é suspeita: Decision.early não a deixa sair
        f.winMaxDev = P.suspectErrMs + 50;
        assertNull(Decision.early(f, 60_000, 0, P, false));
    }

    @Test public void duasJanelasSoJaCertaComAcordoEDeslocamentoPequeno() {
        AudioAligner.Params P = new AudioAligner.Params();
        Result r = accepted(0);
        r.winsValid = 2; r.winsAgree = 2; r.winStrong = new boolean[]{true, true};
        assertTrue(AudioSyncSession.earlyTwo(r, P));
        r.rawOffsetMs = 400;   // nada se move? não: > 300 ms
        assertFalse(AudioSyncSession.earlyTwo(r, P));
        Result s = accepted(0);
        s.winsValid = 2; s.winsAgree = 2; s.winStrong = new boolean[]{true, false};   // uma janela fraca
        assertFalse(AudioSyncSession.earlyTwo(s, P));
        Result w = accepted(0);
        w.winsValid = 2; w.winsAgree = 1; w.winStrong = new boolean[]{true, true};
        assertFalse(AudioSyncSession.earlyTwo(w, P));
        Result e = accepted(0);
        e.winsValid = 2; e.winsAgree = 2; e.winStrong = new boolean[]{true, true}; e.winMaxDev = 120;
        assertFalse(AudioSyncSession.earlyTwo(e, P));
        // com 2 janelas só "já certa" vale: uma correção de 250 ms (acima da zona morta) espera pelo resultado final
        Result f = accepted(250);
        f.winsValid = 2; f.winsAgree = 2; f.winStrong = new boolean[]{true, true};
        Decision d = Decision.early(f, 60_000, 0, P, true);
        assertTrue(d == null || d.kind == Decision.OK);
    }

    @Test public void auditoriaConfirmaComTolerancia() {
        AudioAligner.Params P = new AudioAligner.Params();
        Decision a = Decision.of(accepted(3000), 60_000, 0, P);
        Decision b = Decision.of(accepted(3100), 60_000, 0, P);
        Decision c = Decision.of(accepted(3400), 60_000, 0, P);
        assertTrue(Decision.same(a, b));
        assertFalse(Decision.same(a, c));
        assertFalse(Decision.same(a, null));
        Decision ok = Decision.of(accepted(0), 60_000, 0, P);
        assertFalse(Decision.same(ok, a));
        assertTrue(Decision.same(ok, Decision.of(accepted(10), 60_000, 0, P)));
    }
}
