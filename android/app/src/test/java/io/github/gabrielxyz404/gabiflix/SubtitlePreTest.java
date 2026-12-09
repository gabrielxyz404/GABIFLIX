package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import org.junit.Test;

/** O pré-arranque das legendas: no máximo 5 PT por compatibilidade, escala de fps só com prova, a do hash intocável, e a janela da verificação a meio. Os mesmos números estão nos vetores de paridade com o Mac. */
public class SubtitlePreTest {
    static final long FILM = 100 * 60_000L;   // 100 min

    static byte[] addon(String... items) { return ("{\"subtitles\":[" + String.join(",", items) + "]}").getBytes(StandardCharsets.UTF_8); }
    static String item(int n, String lang, String m, int fps, String rel) {
        return "{\"id\":\"" + n + "\",\"lang\":\"" + lang + "\",\"url\":\"http://127.0.0.1/s" + n + ".srt\",\"m\":\"" + m + "\"" + (fps > 0 ? ",\"fpsMilli\":" + fps : "") + (rel == null ? "" : ",\"movieReleaseName\":\"" + rel + "\"") + "}";
    }

    @Test public void atMostFivePtAreKeptAndTheHashOneIsFirst() {
        String[] it = new String[10];
        for (int i = 0; i < 10; i++) it[i] = item(i + 1, i % 2 == 0 ? "pob" : "por", i == 7 ? "h" : "i", 0, null);
        SubtitleSync.SearchResult r = SubtitleSync.parse(addon(it));
        assertEquals(5, r.pt.size());
        assertTrue(r.pt.get(0).hashMatch);
        assertTrue(r.pt.get(0).url.endsWith("s8.srt"));
        assertEquals("PT-PT (por) antes de PT-BR (pob) no empate", "por", r.pt.get(1).lang);
    }

    @Test public void sameReleaseAndCompatibleFpsComeBeforeTheRest() {
        String vn = "Filme.2020.1080p.BluRay.x264-GRP.mkv";
        SubtitleSync.SearchResult r = SubtitleSync.parse(addon(
            item(1, "pob", "i", 25000, "Filme.2020.HDTV.x264-LOL"),
            item(2, "pob", "i", 23976, null),
            item(3, "pob", "i", 23976, "Filme.2020.1080p.BluRay.x264-GRP"),
            item(4, "pob", "i", 25000, null)), vn);
        assertTrue("a da mesma release primeiro", r.pt.get(0).url.endsWith("s3.srt"));
        assertTrue("fps compatível a seguir", r.pt.get(1).url.endsWith("s2.srt"));
        assertEquals(23976, r.pt.get(1).fpsMilli);
        assertEquals("as de 25 fps (incompatível com BluRay) vão para o fim", 25000, r.pt.get(3).fpsMilli);
    }

    @Test public void fpsIsKeptFromTheAddon() {
        SubtitleSync.SearchResult r = SubtitleSync.parse(addon(item(1, "por", "i", 25000, null), item(2, "por", "i", 0, null)));
        assertEquals(25000, r.pt.get(0).fpsMilli);
        assertEquals(0, r.pt.get(1).fpsMilli);
    }

    @Test public void scaleProofOnlyWhenTheDurationNeedsIt() {
        long end = FILM - 60_000;
        long real = Math.round(FILM * 25.0 / 23.976) - 60_000;
        assertEquals(25.0 / 23.976, SubtitlePre.scaleProof(real, end, 25000, 0), 1e-9);
        assertEquals("a legenda já bate: sem escala", 0, SubtitlePre.scaleProof(FILM, end, 25000, 0), 0);
        assertEquals("fps desconhecido: sem prova", 0, SubtitlePre.scaleProof(real, end, 0, 0), 0);
        assertEquals("o nome do ficheiro diz 25 fps: contradiz", 0, SubtitlePre.scaleProof(real, end, 25000, 25000), 0);
        assertEquals("outra versão (12 % mais longa) nunca é escalada", 0, SubtitlePre.scaleProof(Math.round(FILM * 1.12), end, 25000, 0), 0);
        assertEquals("ficheiro curto", 0, SubtitlePre.scaleProof(5 * 60_000L, 4 * 60_000L, 25000, 0), 0);
    }

    @Test public void midWindowIsFortyFiveToFiftyFivePercentOnce() {
        assertFalse(SubtitlePre.midDue(Math.round(0.449 * FILM), FILM, false));
        assertTrue(SubtitlePre.midDue(Math.round(0.45 * FILM), FILM, false));
        assertTrue(SubtitlePre.midDue(Math.round(0.55 * FILM), FILM, false));
        assertFalse(SubtitlePre.midDue(Math.round(0.551 * FILM), FILM, false));
        assertFalse("já feita", SubtitlePre.midDue(Math.round(0.5 * FILM), FILM, true));
        assertFalse("conteúdo curto", SubtitlePre.midDue(8 * 60_000L, 16 * 60_000L, false));
        assertTrue(SubtitlePre.midApply(true, 2, 4000, true));
        assertFalse("com uma janela só não se mexe", SubtitlePre.midApply(true, 1, 4000, true));
        assertFalse("sem veredito CHANGE não se mexe", SubtitlePre.midApply(false, 2, 4000, true));
        assertFalse("salto enorme não é de legenda", SubtitlePre.midApply(true, 2, 130_000, true));
    }

    @Test public void preVersionNeverWithHashOrSeriesOrOneSubtitle() {
        long[] ends = {4988_800, 5162_900, 5384_000, 5386_600};
        int[] fps = {25000, 25000, 23976, 0};
        assertTrue(SubtitlePre.preVersionWorth(5632_000, ends, fps, false, false));
        assertFalse(SubtitlePre.preVersionWorth(5632_000, ends, fps, true, false));
        assertFalse(SubtitlePre.preVersionWorth(5632_000, ends, fps, false, true));
        assertFalse(SubtitlePre.preVersionWorth(5632_000, new long[]{4988_800}, new int[]{25000}, false, false));
        assertFalse("compatível", SubtitlePre.preVersionWorth(5440_000, ends, fps, false, false));
        assertTrue(SubtitlePre.swapTargetOk(1));
        assertFalse("na troca antes de tocar, duração desconhecida não chega", SubtitlePre.swapTargetOk(0));
    }

    // ---- a conta completa sobre ficheiros: legenda de 25 fps num ficheiro de 23,976 abre já escalada; a do hash não se mexe; uma legenda certa não se mexe

    static String srt(long endMs, int cues) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < cues; i++) {
            long s = 30_000 + (endMs - 40_000 - 30_000) * i / cues, e = s + 2000;
            if (i == cues - 1) { s = endMs - 2000; e = endMs; }
            b.append(i + 1).append('\n').append(ts(s)).append(" --> ").append(ts(e)).append('\n').append("Fala ").append(i).append('\n').append('\n');
        }
        return b.toString();
    }
    static String ts(long ms) { return String.format(Locale.ROOT, "%02d:%02d:%02d,%03d", ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000); }

    static SubtitleSync.Cand cand(File dir, String name, long end, int fps, boolean hash, int rank) throws Exception {
        SubtitleSync.Cand c = new SubtitleSync.Cand();
        c.file = new File(dir, name);
        c.text = srt(end, 300);
        Files.write(c.file.toPath(), c.text.getBytes(StandardCharsets.UTF_8));
        c.lastMs = SubtitleText.lastCueEnd(c.text);
        c.fpsMilli = fps; c.hashMatch = hash; c.rank = rank; c.lang = "pob"; c.rawText = c.text;
        return c;
    }

    @Test public void a25FpsSubtitleIsScaledBeforeBeingShownAndTheHashOneIsUntouched() throws Exception {
        File dir = Files.createTempDirectory("pre").toFile();
        long real = Math.round(FILM * 25.0 / 23.976) - 60_000;   // o ficheiro (23,976 fps): os créditos acabam 1 min antes do fim
        SubtitleSync.Cand a = cand(dir, "a.srt", FILM - 60_000, 25000, false, 0);       // feita para 25 fps: acaba cedo demais
        SubtitleSync.Cand h = cand(dir, "h.srt", real - 60_000, 23976, true, 1);          // a do hash: já é deste ficheiro
        SubtitleSync.Cand ok = cand(dir, "ok.srt", real - 60_000, 23976, false, 2);       // certa sem escala
        String before = a.text, hashBefore = h.text, okBefore = ok.text;
        List<SubtitleSync.Cand> all = new ArrayList<>();
        Collections.addAll(all, a, h, ok);
        SubtitleSync.prepareByDuration(all, real, "Filme.2020.1080p.BluRay.x264-GRP.mkv", new StringBuilder());
        assertEquals(25.0 / 23.976, a.preScale, 1e-9);
        assertTrue("o fim agora bate com a duração do ficheiro", SubtitlePre.endsAt(real, a.lastMs));
        assertTrue(!before.equals(a.text));
        assertEquals(1, a.durFit);
        assertEquals("a do hash não se mexe", hashBefore, h.text);
        assertEquals(1.0, h.preScale, 0);
        assertEquals("a que já batia não se mexe", okBefore, ok.text);
        assertEquals(1.0, ok.preScale, 0);
        assertEquals("o ficheiro em disco também foi reescrito (é o que o leitor abre)", a.text, new String(Files.readAllBytes(a.file.toPath()), StandardCharsets.UTF_8));
        // idempotente: voltar a correr (o rank corre-a outra vez com a duração do leitor) não escala duas vezes
        String once = a.text;
        SubtitleSync.prepareByDuration(all, real, "Filme.2020.1080p.BluRay.x264-GRP.mkv", new StringBuilder());
        assertEquals(once, a.text);
        // a ordem final: a do hash primeiro; entre as outras a que bate
        ArrayList<SubtitleSync.Cand> ranked = SubtitleSync.rank(all, real, "Filme.2020.1080p.BluRay.x264-GRP.mkv", new StringBuilder());
        assertTrue(ranked.get(0).hashMatch);
        assertEquals(3, ranked.size());
    }

    @Test public void aSubtitleWhoseEndNeverFitsGoesAfterTheOnesThatDo() throws Exception {
        File dir = Files.createTempDirectory("pre2").toFile();
        SubtitleSync.Cand wrong = cand(dir, "w.srt", FILM / 2, 0, false, 0);   // acaba a meio do filme: de outro corte
        SubtitleSync.Cand right = cand(dir, "r.srt", FILM - 60_000, 0, false, 1);
        List<SubtitleSync.Cand> all = new ArrayList<>();
        Collections.addAll(all, wrong, right);
        ArrayList<SubtitleSync.Cand> ranked = SubtitleSync.rank(all, FILM, "x.mkv", new StringBuilder());
        assertEquals(right, ranked.get(0));
    }

    /** Rocky IV (1985), ficheiro de 5490 s: a legenda 23,976 que acaba aos 5200 s bate SEM escala (créditos longos) e tem de ficar à frente da de 25 fps (4988,8 s), que só bate com escala */
    @Test public void rockyUnscaledSubtitleBeatsTheOneThatNeedsAScale() throws Exception {
        File dir = Files.createTempDirectory("rocky").toFile();
        long real = 5_490_000L;
        for (String vn : new String[]{"Rocky.IV.1985.mkv", "Rocky.IV.1985.1080p.BluRay.x264-GRP.mkv", "Rocky.IV.1985.HDTV.x264.mkv"}) {
            SubtitleSync.Cand por25 = cand(dir, "por25.srt", 4_988_800L, 25000, false, 0); por25.lang = "por";
            SubtitleSync.Cand pob98 = cand(dir, "pob98.srt", 4_988_600L, 23980, false, 1);
            SubtitleSync.Cand good = cand(dir, "good.srt", 5_200_100L, 23976, false, 2); good.rel = "rocky.4.1985.dvd5.720p.hdtv.x264-nbs";
            SubtitleSync.Cand dmd = cand(dir, "dmd.srt", 5_771_100L, 23976, false, 3); dmd.rel = "dmd-rocky";
            List<SubtitleSync.Cand> all = new ArrayList<>();
            Collections.addAll(all, por25, pob98, good, dmd);
            ArrayList<SubtitleSync.Cand> ranked = SubtitleSync.rank(all, real, vn, new StringBuilder());
            assertEquals("a que bate sem escala vem primeiro (" + vn + ")", good, ranked.get(0));
            assertTrue("a de 25 fps só bate com escala: nunca à frente", ranked.indexOf(por25) > 0);
            // o rank volta a correr com a duração do leitor sobre as mesmas legendas (já reescaladas): a ordem não muda
            ArrayList<SubtitleSync.Cand> again = SubtitleSync.rank(all, real, vn, new StringBuilder());
            assertEquals("segunda passagem (" + vn + ")", good, again.get(0));
        }
        assertEquals(1, SubtitlePre.endTier(real, 5_200_100L, 23976));
        assertEquals(3, SubtitlePre.endTier(real, 4_988_800L, 25000));
    }

    @Test public void everyFpsFamilyKeepsASlotAmongTheFive() {
        // 5 legendas de 25 fps e 2 de 23,976 (o ficheiro sugere 25 fps): a melhor de 23,976 entra no lugar da última de 25 fps
        int[] o = SubtitlePre.order(new boolean[7], new double[7], new int[]{25000, 25000, 25000, 25000, 25000, 23976, 23980}, new int[]{1, 1, 1, 1, 1, 1, 1}, 25000, 5);
        assertArrayEquals(new int[]{0, 1, 2, 3, 5}, o);
        // as do hash nunca saem
        int[] h = SubtitlePre.order(new boolean[]{true, true, true, true, true, false}, new double[6], new int[]{25000, 25000, 25000, 25000, 25000, 23976}, new int[]{1, 1, 1, 1, 1, 1}, 25000, 5);
        assertArrayEquals(new int[]{0, 1, 2, 3, 4}, h);
        assertTrue(SubtitlePre.sameFps(23976, 23980) && SubtitlePre.sameFps(23976, 24000) && !SubtitlePre.sameFps(25000, 24000));
    }
}
