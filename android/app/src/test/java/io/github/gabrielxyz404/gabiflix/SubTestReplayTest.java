package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.*;

import java.util.*;
import org.junit.Test;

import io.github.gabrielxyz404.gabiflix.audiosync.*;

/**
 * M2: o gravador de repetição do teste de legendas. Prova: 1) a codificação das janelas (4 níveis, sequências) e das falas (exata ao milissegundo) volta igual;
 * 2) o tamanho por título fica muito abaixo do limite (100 títulos < ~5 MB) e o limite por título nunca é passado; 3) o ficheiro não leva nada que pareça endereço ou
 * chave (SubTestReport.hasSecrets); 4) repetir a análise com os dados gravados dá a MESMA decisão e o mesmo deslocamento que a análise original (o motor corre
 * sobre as janelas gravadas, sem áudio).
 */
public class SubTestReplayTest {
    static final long DUR = 5_400_000L, LEN = 90_000L;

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

    /** o "VAD" de uma janela: a máscara das falas com a antecedência típica de 250 ms mais um ruído pequeno e suave (como a saída de um VAD a sério, não ruído branco) */
    static Window win(Cue[] truth, long st, long len, Random r) {
        float[] p = new float[(int) (len / 10)];
        Arrays.fill(p, 0.02f);
        for (Cue c : truth) {
            long a = Math.round(c.startMs + 250), b = Math.round(c.speechEnd(true) + 250);
            for (long x = Math.max(a, st); x < Math.min(b, st + len); x += 10) p[(int) ((x - st) / 10)] = 0.92f;
        }
        float v = 0;
        for (int i = 0; i < p.length; i++) { v = 0.9f * v + (float) (r.nextGaussian() * 0.01); p[i] = Math.max(0, Math.min(1, p[i] + v)); }
        return new Window(st, p);
    }

    @Test public void framesRoundTripKeepingTheLevelsTheEngineDecidesOn() {
        float[] p = {0f, 0.05f, 0.149f, 0.15f, 0.3f, 0.5f, 0.5001f, 0.7f, 0.849f, 0.85f, 1f, 0.2f, 0.2f};
        float[] q = SubTestReplay.decodeFrames(SubTestReplay.encodeFrames(p), p.length);
        for (int i = 0; i < p.length; i++) {
            assertEquals("nível " + i, SubTestReplay.level(p[i]), SubTestReplay.level(q[i]));
            assertEquals("a decisão p > 0,5 do motor não muda", p[i] > 0.5f, q[i] > 0.5f);
            assertTrue("erro pequeno", Math.abs(p[i] - q[i]) < 0.26f);
        }
    }

    @Test public void cuesRoundTripExactlyIncludingNonSpeechAndUnsortedStarts() {
        Cue[] c = {new Cue(1000, 2500, 20, true), new Cue(900, 1200, 0, false), new Cue(3_600_001, 3_600_999, 35, true), new Cue(0, 1, 1, true)};
        Cue[] d = SubTestReplay.decodeCues(SubTestReplay.encodeCues(c));
        assertEquals(c.length, d.length);
        for (int i = 0; i < c.length; i++) { assertEquals(c[i].startMs, d[i].startMs); assertEquals(c[i].endMs, d[i].endMs); assertEquals(c[i].chars, d[i].chars); assertEquals(c[i].speech, d[i].speech); }
        assertEquals(0, SubTestReplay.decodeCues("").length);
    }

    @Test public void sizePerTitleIsSmallAndCappedAndHasNoSecrets() throws Exception {
        Cue[] truth = gen(1);
        Random r = new Random(7);
        Window[] ws = new Window[12];
        for (int i = 0; i < ws.length; i++) ws[i] = win(truth, 600_000L + i * 300_000L, LEN, r);
        ArrayList<CandidateScan.Cand> others = new ArrayList<>();
        for (int k = 0; k < 6; k++) others.add(new CandidateScan.Cand(k + 1, gen(10 + k), PtVariant.PT, k + 1));
        String js = SubTestReplay.build(DUR, 60_000, ws, truth, others);
        assertFalse(js.isEmpty());
        assertTrue("limite por título: " + js.length(), js.length() <= SubTestReplay.MAX_CHARS);
        assertTrue("100 títulos < 5 MB (cada um " + js.length() + ")", 100L * js.length() < 5_000_000L);
        assertFalse(SubTestReport.hasSecrets(js));
        SubTestReplay.Data d = SubTestReplay.parse(js);
        assertEquals(Math.min(12, SubTestReplay.MAX_WINDOWS), d.windows.length);
        assertEquals(truth.length, d.chosen.length);
        assertTrue(d.others.size() <= SubTestReplay.MAX_OTHERS);
        // áudio terrível (ruído branco): nunca passa do limite; se nem 3 janelas cabem, não grava nada
        Window[] bad = new Window[10];
        Random rb = new Random(3);
        for (int i = 0; i < bad.length; i++) { float[] p = new float[9000]; for (int k = 0; k < p.length; k++) p[k] = rb.nextFloat(); bad[i] = new Window(i * 300_000L, p); }
        String jb = SubTestReplay.build(DUR, 60_000, bad, truth, others);
        assertTrue(jb.length() <= SubTestReplay.MAX_CHARS);
    }

    @Test public void nothingToRecordWithoutWindowsOrSubtitle() {
        assertEquals("", SubTestReplay.build(DUR, 60_000, null, gen(1), null));
        assertEquals("", SubTestReplay.build(DUR, 60_000, new Window[0], gen(1), null));
        assertEquals("", SubTestReplay.build(DUR, 60_000, new Window[]{new Window(0, new float[100])}, new Cue[0], null));
    }

    private static Result analyze(Cue[] subtitle, AudioSyncSession.Source src) throws Exception {
        return AudioSyncSession.analyzeNear(subtitle, DUR, LEN, 60_000, 300_000, src, new AudioAligner.Params(), () -> false, null, false, null, new AudioSyncSession.NearStats());
    }

    @Test public void replayingTheRecordedWindowsGivesTheSameDecisionAsTheLiveAnalysis() throws Exception {
        for (int seed = 1; seed <= 3; seed++) {
            Cue[] truth = gen(seed);
            double shiftMs = seed == 1 ? 0 : seed == 2 ? 3000 : -7500;   // já certa / atrasada 3 s / adiantada 7,5 s
            Cue[] sub = new Cue[truth.length];
            for (int i = 0; i < truth.length; i++) sub[i] = new Cue(Math.round(truth[i].startMs - shiftMs), Math.round(truth[i].endMs - shiftMs), truth[i].chars, true);
            final Random r = new Random(100 + seed);
            final ArrayList<Window> heard = new ArrayList<>();
            Result live = analyze(sub, (st, ln, i, tot) -> { Window w = win(truth, st, ln, r); heard.add(w); return w; });
            assertNotNull(live);
            // grava, passa pelo JSON e volta
            String js = SubTestReplay.build(DUR, 60_000, heard.toArray(new Window[0]), sub, null);
            assertFalse(js.isEmpty());
            final SubTestReplay.Data d = SubTestReplay.parse(js);
            assertEquals(DUR, d.durMs);
            Result again = analyze(d.chosen, (st, ln, i, tot) -> SubTestReplay.nearest(d.windows, st, ln, 0));
            assertNotNull("repetição sem janelas?", again);
            assertEquals("seed " + seed + ": mesma decisão", live.accepted, again.accepted);
            assertEquals("seed " + seed + ": mesmo deslocamento", live.offsetMs, again.offsetMs, 40.0);
            assertEquals("seed " + seed + ": mesma escala", live.scale, again.scale, 1e-4);
        }
    }

    @Test public void theDownloadedJsonCarriesTheReplayAndThePlayerPathWithoutSecrets() throws Exception {
        Cue[] truth = gen(2);
        Random r = new Random(5);
        Window[] ws = {win(truth, 600_000, LEN, r), win(truth, 900_000, LEN, r), win(truth, 1_200_000, LEN, r)};
        SubTestEngine.State st = new SubTestEngine.State();
        st.cfg = new SubTestEngine.Config();
        st.finished = true;
        SubTestEngine.Row row = new SubTestEngine.Row();
        row.idx = 0; row.imdb = "tt0000001"; row.name = "Filme"; row.type = "movie"; row.catalog = "netflix"; row.light = "ok"; row.subOrigin = "hash";
        row.audioDone = true; row.audio = "FIX"; row.offsetMs = 3000; row.hashTried = true; row.hashOk = true;
        row.pathKind = "outro idioma"; row.pathRef = "embutida"; row.embPt = 3; row.pathAligned = 4; row.pathCands = 5; row.pathRank = 2; row.textShiftMs = 120;
        row.replay = SubTestReplay.build(DUR, 60_000, ws, truth, null);
        assertFalse(row.replay.isEmpty());
        st.rows.add(row);
        String j = SubTestReport.json(st);
        assertTrue(j.contains("\"replay\":{\"v\":1"));
        assertTrue(j.contains("\"caminho\":\"outro idioma\"") && j.contains("\"pt_embutida\":3") && j.contains("\"escolhida_posicao\":2"));
        assertFalse("sem endereços nem chaves", SubTestReport.hasSecrets(j));
        // o replay lê-se de volta do .json inteiro
        org.json.JSONObject root = new org.json.JSONObject(j);
        SubTestReplay.Data d = SubTestReplay.parse(root.getJSONArray("titulos").getJSONObject(0).getJSONObject("replay"));
        assertEquals(3, d.windows.length);
        assertEquals(truth.length, d.chosen.length);
        String sum = SubTestReport.summary(st);
        assertTrue(sum, sum.contains("caminho do player") && sum.contains("PT embutida completa") && sum.contains("taxa do produto"));
        assertFalse(SubTestReport.hasSecrets(sum));
    }
}
