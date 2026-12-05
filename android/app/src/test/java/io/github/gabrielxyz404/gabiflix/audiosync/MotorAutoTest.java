package io.github.gabrielxyz404.gabiflix.audiosync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Random;
import org.junit.Test;

/**
 * Ouvir uma vez, testar todas; ajuste por partes; motivo sempre dito; PT-PT/PT-BR. Filme sintético de 90 min (falas aleatórias) com "VAD" = a máscara
 * verdadeira das falas + ruído, igual para todas as legendas candidatas (o áudio não depende da legenda).
 */
public class MotorAutoTest {
    static final long DUR = 5_400_000L;

    static Cue[] gen(long seed) {
        Random r = new Random(seed);
        ArrayList<Cue> out = new ArrayList<>();
        long t = 30_000;
        while (t < DUR - 60_000) {
            if (r.nextDouble() < 0.02) t += 60_000 + r.nextInt(120_000);
            long d = 1200 + r.nextInt(3000);
            out.add(new Cue(t, t + d, (int) (d / 70), true));
            t += d + 300 + (long) (-Math.log(1 - r.nextDouble()) * 3500);
        }
        return out.toArray(new Cue[0]);
    }

    static Window win(Cue[] truth, long st, long len, Random r) {
        float[] p = new float[(int) (len / 10)];
        for (Cue c : truth) {
            long b = c.speechEnd(true);
            for (long x = Math.max(c.startMs, st); x < Math.min(b, st + len); x += 10) p[(int) ((x - st) / 10)] = 0.9f;
        }
        for (int i = 0; i < p.length; i++) p[i] = Math.max(0, Math.min(1, p[i] + (float) (r.nextGaussian() * 0.12)));
        return new Window(st, p);
    }

    static Cue[] shift(Cue[] c, long o) {
        Cue[] x = new Cue[c.length];
        for (int i = 0; i < c.length; i++) x[i] = new Cue(c[i].startMs + o, c[i].endMs + o, c[i].chars, c[i].speech);
        return x;
    }

    static Window[] windowsFor(Cue[] plannedBy, Cue[] truth, Random r) {
        long[][] plan = AudioSyncSession.planUnion(AudioSyncSession.planDense(plannedBy, DUR, 3, 90000), AudioSyncSession.planSpread(plannedBy, DUR, 6, 90000), 90000);
        Window[] ws = new Window[plan.length];
        for (int i = 0; i < ws.length; i++) ws[i] = win(truth, plan[i][0], plan[i][1], r);
        return ws;
    }

    @Test public void listenOnceTestAll_picksTheOneThatFitsAndNeverAFalseOne() {
        Cue[] truth = gen(7);
        Random r = new Random(7);
        Window[] ws = windowsFor(shift(truth, 3000), truth, r);   // áudio ouvido a partir do plano da legenda ativa (errada em 3 s)
        AudioAligner.Params P = new AudioAligner.Params();
        ArrayList<CandidateScan.Row> rows = new ArrayList<>();
        // 0: outro filme (PT-PT), 1: a certa deslocada de 3 s (PT-BR), 2: outro filme (BR), 3: a certa deslocada de -2,5 s (PT-PT)
        rows.add(CandidateScan.score(new CandidateScan.Cand(0, gen(900), PtVariant.PT, 0), ws, DUR, 0, 0, P));
        rows.add(CandidateScan.score(new CandidateScan.Cand(1, shift(truth, 3000), PtVariant.BR, 1), ws, DUR, 0, 0, P));
        rows.add(CandidateScan.score(new CandidateScan.Cand(2, gen(901), PtVariant.BR, 2), ws, DUR, 0, 0, P));
        rows.add(CandidateScan.score(new CandidateScan.Cand(3, shift(truth, -2500), PtVariant.PT, 3), ws, DUR, 0, 0, P));
        assertEquals("outro filme nunca é aceito", Decision.REFUSED, rows.get(0).decision.kind);
        assertEquals(Decision.REFUSED, rows.get(2).decision.kind);
        assertEquals(Decision.FIX, rows.get(1).decision.kind);
        assertEquals(-3000 - P.onsetLeadMs, rows.get(1).decision.targetDelay, 100);   // áudio sintético sem antecedência: o refino desconta onsetLeadMs
        assertEquals(Decision.FIX, rows.get(3).decision.kind);
        // as duas confirmadas passam nas portas: PT-PT antes de PT-BR (só desempata entre aceitas)
        assertEquals(3, CandidateScan.best(rows).cand.id);
        // uma BR confirmada vence uma PT-PT NÃO confirmada
        rows.remove(3);
        assertEquals(1, CandidateScan.best(rows).cand.id);
        rows.remove(1);
        assertNull(CandidateScan.best(rows));
    }

    @Test public void correctSubtitleIsNeverMoved() {
        Cue[] truth = gen(11);
        Window[] ws = windowsFor(truth, truth, new Random(11));
        Result r = AudioSyncSession.solveCached(truth, ws, DUR, new AudioAligner.Params(), 3);
        Decision d = Decision.of(r, 0, 0, new AudioAligner.Params());
        assertEquals(Decision.OK, d.kind);
    }

    @Test public void refusalAlwaysSaysWhy() {
        Cue[] truth = gen(13);
        Window[] ws = windowsFor(truth, truth, new Random(13));
        Result r = AudioSyncSession.solveCached(gen(77), ws, DUR, new AudioAligner.Params(), 3);
        assertFalse(r.accepted);
        assertFalse(r.reason.trim().isEmpty());
    }

    @Test public void cutIsAppliedByPiecesOnlyWithPerPieceProof() {
        int applied = 0;
        for (int seed = 1; seed <= 4; seed++) {
            final Cue[] truth = gen(seed);
            ArrayList<Cue> o = new ArrayList<>();
            for (Cue q : truth) {   // legenda de uma versão com 20 s a menos aos 45 min
                if (q.startMs < 2_700_000) o.add(q);
                else if (q.startMs >= 2_720_000) o.add(new Cue(q.startMs - 20_000, q.endMs - 20_000, q.chars, true));
            }
            final Cue[] sc = o.toArray(new Cue[0]);
            final Random rr = new Random(seed);
            Result r = null;
            try { r = AudioSyncSession.analyze(sc, DUR, 6, 90000, (st, ln, i, tot) -> win(truth, st, ln, rr), new AudioAligner.Params(), true, 3, null); } catch (Exception e) { throw new RuntimeException(e); }
            Decision d = Decision.of(r, 0, 0, new AudioAligner.Params());
            if (d.kind == Decision.FIX && d.pieces != null) {
                applied++;
                int bad = 0;
                for (Cue q : sc) {
                    long want = q.startMs < 2_700_000 ? q.startMs : q.startMs + 20_000;
                    if (Math.abs(Decision.retime(d.pieces, q.startMs) - want) > 800) bad++;
                }
                assertTrue("só a faixa incerta do corte pode errar (" + bad + " de " + sc.length + ")", bad <= 0.03 * sc.length);
            } else assertEquals(Decision.REFUSED, d.kind);   // sem prova por trecho: recusa como antes, nunca aplica um corte errado
        }
        assertTrue("pelo menos um dos casos fecha a prova por trecho", applied >= 1);
    }

    @Test public void ptVariantFromTagAndText() {
        String pt = "Tu estás a fazer isto no ecrã do telemóvel. Tu vais ao autocarro? Estás a ver o miúdo e a rapariga? O gajo é fixe. A equipa vai ao comboio. Tu estás bem? Pá, o facto é esse. ";
        String br = "Você está fazendo isso no celular. Você vai de ônibus? O cara e a garota estão no trem. Legal, a gente vai pra casa. Você tá bem? O time está falando. ";
        assertEquals(PtVariant.PT, PtVariant.detect("por", pt + pt));
        assertEquals(PtVariant.BR, PtVariant.detect("por", br + br));
        assertEquals("a etiqueta mente: o texto manda", PtVariant.BR, PtVariant.detect("pt-pt", br + br));
        assertEquals(PtVariant.BR, PtVariant.detect("pob", "Olá."));
        assertEquals(PtVariant.PT, PtVariant.detect("pt-pt", "Olá."));
        assertEquals(PtVariant.UNKNOWN, PtVariant.detect("por", "Olá."));
    }

    @Test public void planFreshAvoidsHeardWindows() {
        Cue[] c = gen(3);
        long[][] first = AudioSyncSession.planDense(c, DUR, 3, 90000);
        long[] have = new long[first.length];
        for (int i = 0; i < have.length; i++) have[i] = first[i][0];
        long[][] more = AudioSyncSession.planFresh(c, DUR, 3, 90000, have);
        assertEquals(3, more.length);
        for (long[] m : more) for (long h : have) assertTrue(Math.abs(m[0] - h) >= 90000);
        assertNotNull(more[0]);
    }

    @Test public void quietCorrectionBelowDeadbandEverywhereDoesNotMove() {
        AudioAligner.Params P = new AudioAligner.Params();
        Decision d = new Decision();
        d.kind = Decision.FIX; d.scale = 0.999; d.offsetMs = 716; d.targetDelay = 700;
        Decision.quiet(d, 1_500_000L, P);   // episódio de 25 min: a mudança vai de +716 ms a -784 ms, tudo abaixo da zona morta
        assertEquals(Decision.OK, d.kind);
        Decision e = new Decision();
        e.kind = Decision.FIX; e.scale = 0.999; e.offsetMs = 716; e.targetDelay = 700;
        Decision.quiet(e, 7_200_000L, P);   // filme de 2 h: no fim a mudança é de -6,5 s, aí a escala vale
        assertEquals(Decision.FIX, e.kind);
        Decision f = new Decision();
        f.kind = Decision.FIX; f.scale = 1.0; f.offsetMs = 3000; f.targetDelay = 3000;
        Decision.quiet(f, 5_400_000L, P);
        assertEquals(Decision.FIX, f.kind);
    }
}
