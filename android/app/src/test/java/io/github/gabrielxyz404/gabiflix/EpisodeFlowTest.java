package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

/** Próximo episódio, créditos, cartão, fonte parecida / de reserva, áudio e lista de vistos (mesma lógica e números do EpisodeFlow.swift do Mac). */
public class EpisodeFlowTest {

    private static JSONArray videos(String... ids) throws Exception {
        JSONArray a = new JSONArray();
        for (String id : ids) {
            String[] p = id.split(":");
            a.put(new JSONObject().put("id", id).put("season", Integer.parseInt(p[1])).put("episode", Integer.parseInt(p[2])));
        }
        return a;
    }

    // ---------- episódios ----------
    @Test public void nextEpisodeFollowsSeasonAndEpisodeOrderNotListOrder() throws Exception {
        JSONArray v = videos("tt1:1:2", "tt1:1:1", "tt1:2:1", "tt1:1:3", "tt1:0:1");
        assertEquals("tt1:1:2", EpisodeFlow.nextEpisodeId(v, "tt1:1:1", "2026-11-29"));
        assertEquals("tt1:1:3", EpisodeFlow.nextEpisodeId(v, "tt1:1:2", "2026-11-29"));
        assertEquals("tt1:2:1", EpisodeFlow.nextEpisodeId(v, "tt1:1:3", "2026-11-29"));   // vira de temporada
        assertNull("o último episódio não tem seguinte (os Especiais não contam)", EpisodeFlow.nextEpisodeId(v, "tt1:2:1", "2026-11-29"));
    }

    @Test public void specialsOnlyChainAmongThemselves() throws Exception {
        JSONArray v = videos("tt1:0:1", "tt1:0:2", "tt1:1:1");
        assertEquals("tt1:0:2", EpisodeFlow.nextEpisodeId(v, "tt1:0:1", "2026-11-29"));
    }

    @Test public void unreleasedAndUnknownEpisodesGiveNoNext() throws Exception {
        JSONArray v = videos("tt1:1:1", "tt1:1:2");
        v.getJSONObject(1).put("released", "2026-12-25T00:00:00.000Z");
        assertNull(EpisodeFlow.nextEpisodeId(v, "tt1:1:1", "2026-11-29"));
        v.getJSONObject(1).put("released", "2026-11-29T00:00:00.000Z");
        assertEquals("tt1:1:2", EpisodeFlow.nextEpisodeId(v, "tt1:1:1", "2026-11-29"));
        assertNull(EpisodeFlow.nextEpisodeId(v, "tt9:9:9", "2026-11-29"));
        assertNull(EpisodeFlow.nextEpisodeId(null, "tt1:1:1", "2026-11-29"));
    }

    @Test public void episodeIdParsing() {
        assertEquals("tt123", EpisodeFlow.parseEpisodeId("tt123:1:2")[0]);
        assertEquals("kitsu:1376", EpisodeFlow.parseEpisodeId("kitsu:1376:1:2")[0]);
        assertNull(EpisodeFlow.parseEpisodeId("tt123"));
        assertEquals("tt123", EpisodeFlow.seriesIdOf("tt123:4:5"));
        assertEquals("tt555", EpisodeFlow.seriesIdOf("tt555"));
    }

    // ---------- créditos ----------
    private static final long MIN = 60_000L;

    @Test public void creditsFromChapterName() {
        long len = 45 * MIN;
        EpisodeFlow.CreditsAt c = EpisodeFlow.creditsStart(len, new String[]{"Intro", "Episode", "Credits", "Preview"}, new long[]{0, 90_000, 43 * MIN, 44 * MIN + 30_000}, 0);
        assertEquals(43 * MIN, c.ms);
        assertEquals("capítulo", c.how);
        assertEquals("créditos", EpisodeFlow.creditsStart(len, new String[]{"Início", "Créditos finais"}, new long[]{0, 42 * MIN}, 0).ms == 42 * MIN ? "créditos" : "x");
        assertEquals(42 * MIN, EpisodeFlow.creditsStart(len, new String[]{"Cap 1", "Ending"}, new long[]{0, 42 * MIN}, 0).ms);
    }

    @Test public void chapterTooEarlyOrNotCreditsIsIgnored() {
        long len = 45 * MIN;
        // "Outro" no começo (abertura mal nomeada) e "Secret ending" não-final: só vale depois da metade
        EpisodeFlow.CreditsAt c = EpisodeFlow.creditsStart(len, new String[]{"Outro", "Parte 2"}, new long[]{2 * MIN, 20 * MIN}, 0);
        assertEquals("fim", c.how);
        // um capítulo chamado "Endgame" ou "Friend" não é "end"/"ending"
        assertEquals("fim", EpisodeFlow.creditsStart(len, new String[]{"Endgame", "Friends"}, new long[]{30 * MIN, 40 * MIN}, 0).how);
    }

    @Test public void creditsFromSubtitleTail() {
        long len = 45 * MIN;
        EpisodeFlow.CreditsAt c = EpisodeFlow.creditsStart(len, null, null, 42 * MIN);   // último diálogo aos 42:00, cauda de 3 min
        assertEquals("legenda", c.how);
        assertEquals(42 * MIN + 4000, c.ms);
        // cauda curta (a legenda vai quase até ao fim): usa o fim
        assertEquals("fim", EpisodeFlow.creditsStart(len, null, null, 44 * MIN + 30_000).how);
        // cauda enorme (legenda incompleta): não confia
        assertEquals("fim", EpisodeFlow.creditsStart(len, null, null, 30 * MIN).how);
        // legenda que acaba antes da metade: ignora
        assertEquals("fim", EpisodeFlow.creditsStart(len, null, null, 10 * MIN).how);
    }

    @Test public void fallbackIsLast30SecondsOrTwoPercent() {
        assertEquals(24 * MIN - 30_000, EpisodeFlow.creditsStart(24 * MIN, null, null, 0).ms);
        assertEquals(60 * MIN - 72_000, EpisodeFlow.creditsStart(60 * MIN, null, null, 0).ms);   // 2% de 60 min
        assertEquals(180 * MIN - 90_000, EpisodeFlow.creditsStart(180 * MIN, null, null, 0).ms); // teto de 90 s
    }

    // ---------- cartão ----------
    @Test public void cardAppearsAtCreditsOnceAndRespectsPause() {
        EpisodeFlow.Gate g = new EpisodeFlow.Gate();
        long len = 45 * MIN, cr = 43 * MIN;
        assertEquals(0, g.step(10 * MIN, len, cr, false, true));
        assertEquals("pausado de propósito: não aparece", 0, g.step(cr + 1000, len, cr, true, true));
        assertEquals(1, g.step(cr + 2000, len, cr, false, true));
        assertEquals("já à vista: nada a fazer", 0, g.step(cr + 5000, len, cr, false, true));
    }

    @Test public void cancelledCardNeverComesBack() {
        EpisodeFlow.Gate g = new EpisodeFlow.Gate();
        long len = 45 * MIN, cr = 43 * MIN;
        assertEquals(1, g.step(cr, len, cr, false, true));
        assertTrue(g.cancel());
        assertEquals(0, g.step(cr + 3000, len, cr, false, true));
        assertEquals(0, g.step(cr + 30_000, len, cr, false, true));
    }

    @Test public void seekingBackBeforeCreditsHidesTheCardAndItReturns() {
        EpisodeFlow.Gate g = new EpisodeFlow.Gate();
        long len = 45 * MIN, cr = 43 * MIN;
        assertEquals(1, g.step(cr + 1000, len, cr, false, true));
        assertEquals(2, g.step(30 * MIN, len, cr, false, true));
        assertEquals(1, g.step(cr + 500, len, cr, false, true));
    }

    @Test public void filmsAndShortVideosNeverShowTheCard() {
        EpisodeFlow.Gate g = new EpisodeFlow.Gate();
        assertEquals("sem próximo episódio (filme): desligado", 0, g.step(119 * MIN, 120 * MIN, 118 * MIN, false, false));
        assertEquals("vídeo curto (3 min)", 0, g.step(2 * MIN + 40_000, 3 * MIN, 2 * MIN + 30_000, false, true));
    }

    // ---------- fontes ----------
    private static EpisodeFlow.Src src(String addon, String name, String title, String url) {
        EpisodeFlow.Src s = new EpisodeFlow.Src();
        s.addon = addon; s.name = name; s.title = title; s.url = url;
        s.filename = title.split("\n")[0];
        s.size = EpisodeFlow.sizeFromText(title);
        return s;
    }

    private static final EpisodeFlow.Src CUR = src("Torrentio", "[RD+] Torrentio 1080p", "Show.S01E03.1080p.WEB-DL.DDP5.1.x265-NTb.mkv\n👤 12 💾 1.4 GB", "http://rd/e3");

    @Test public void parsesGroupQualitySize() {
        assertEquals("ntb", EpisodeFlow.groupOf(CUR));
        assertEquals(1080, EpisodeFlow.heightOf(CUR));
        assertEquals(1, EpisodeFlow.sizeClass(CUR.size));
        assertEquals("subsplease", EpisodeFlow.groupOf(src("A", "n", "[SubsPlease] Anime - 04 (1080p) [ABC123].mkv", "http://a")));
        assertEquals(2160, EpisodeFlow.heightOf(src("A", "[RD+] A 4k", "x", "http://a")));
        assertEquals(3L * 1024 * 1024 * 1024 / 2, EpisodeFlow.sizeFromText("💾 1,5 GB"));
    }

    @Test public void nextEpisodePicksSameGroupSameQualitySameAddon() {
        List<EpisodeFlow.Src> c = new ArrayList<>(Arrays.asList(
                src("Torrentio", "[RD+] Torrentio 1080p", "Show.S01E04.1080p.WEB-DL.DDP5.1.x265-OTHER.mkv\n💾 1.2 GB", "http://rd/o"),
                src("Torrentio", "[RD+] Torrentio 720p", "Show.S01E04.720p.WEB-DL.x265-NTb.mkv\n💾 500 MB", "http://rd/720"),
                src("Torrentio", "[RD+] Torrentio 1080p", "Show.S01E04.1080p.WEB-DL.DDP5.1.x265-NTb.mkv\n💾 1.5 GB", "http://rd/ntb"),
                src("Outro", "[RD+] Outro 1080p", "Show.S01E04.1080p.WEB-DL.DDP5.1.x265-NTb.mkv\n💾 1.5 GB", "http://o/ntb")));
        EpisodeFlow.Src m = EpisodeFlow.matchNext(CUR, c);
        assertNotNull(m);
        assertEquals("http://rd/ntb", m.url);
    }

    @Test public void noMatchOpensThePicker() {
        // só outra qualidade, ou só de outro addon, ou só de outro grupo muito diferente: nenhuma "é a mesma"
        List<EpisodeFlow.Src> c = Arrays.asList(
                src("Torrentio", "[RD+] Torrentio 720p", "Show.S01E04.720p.WEB-DL.x265-NTb.mkv\n💾 500 MB", "http://rd/720"),
                src("Outro", "[RD+] Outro 1080p", "Show.S01E04.1080p.WEB-DL.DDP5.1.x265-NTb.mkv\n💾 1.5 GB", "http://o/ntb"),
                src("Torrentio", "[RD+] Torrentio 1080p", "Show 4 1080p BluRay\n💾 9 GB", "http://rd/big"));
        assertNull(EpisodeFlow.matchNext(CUR, c));
        assertNull(EpisodeFlow.matchNext(CUR, new ArrayList<>()));
    }

    @Test public void torrentsWithoutLinkNeverMatch() {
        EpisodeFlow.Src t = src("Torrentio", "[RD+] Torrentio 1080p", "Show.S01E04.1080p.WEB-DL.DDP5.1.x265-NTb.mkv\n💾 1.5 GB", "");
        assertNull(EpisodeFlow.matchNext(CUR, Arrays.asList(t)));
    }

    @Test public void fallbackIsSameQualityUntriedAndPrefersAnotherAddon() {
        EpisodeFlow.Src sameAddon = src("Torrentio", "[RD+] Torrentio 1080p", "Show.S01E03.1080p.WEB-DL.DDP5.1.x265-GRP2.mkv\n💾 1.4 GB", "http://rd/e3-again");
        EpisodeFlow.Src other = src("Outro", "[RD+] Outro 1080p", "Show.S01E03.1080p.WEB.x264-FLUX.mkv\n💾 1.6 GB", "http://o/flux");
        EpisodeFlow.Src lower = src("Outro", "[RD+] Outro 720p", "Show.S01E03.720p.mkv\n💾 500 MB", "http://o/720");
        List<EpisodeFlow.Src> all = Arrays.asList(CUR, lower, sameAddon, other);
        HashSet<String> ids = new HashSet<>(Arrays.asList(EpisodeFlow.identity(CUR))), urls = new HashSet<>(Arrays.asList(CUR.url));
        EpisodeFlow.Src pick = EpisodeFlow.fallback(CUR, all, ids, urls);
        assertNotNull(pick);
        assertEquals("a que falhou não volta; outra qualidade nunca; a mais parecida primeiro", "http://rd/e3-again", pick.url);
        // depois de tentar também essa, a seguinte da mesma qualidade
        ids.add(EpisodeFlow.identity(pick)); urls.add(pick.url);
        assertEquals("http://o/flux", EpisodeFlow.fallback(CUR, all, ids, urls).url);
        ids.add(EpisodeFlow.identity(other)); urls.add(other.url);
        assertNull("esgotadas: nenhuma (não entra em ciclo)", EpisodeFlow.fallback(CUR, all, ids, urls));
    }

    @Test public void refreshFindsTheSameFileWithANewLink() {
        EpisodeFlow.Src fresh = src("Torrentio", "[RD+] Torrentio 1080p", "Show.S01E03.1080p.WEB-DL.DDP5.1.x265-NTb.mkv\n👤 12 💾 1.4 GB", "http://rd/e3?token=NEW");
        EpisodeFlow.Src other = src("Torrentio", "[RD+] Torrentio 1080p", "Show.S01E03.1080p.WEB.x264-FLUX.mkv\n💾 1.6 GB", "http://rd/flux");
        assertEquals("http://rd/e3?token=NEW", EpisodeFlow.refresh(CUR, Arrays.asList(other, fresh)).url);
        assertNull("sem o mesmo arquivo: nada", EpisodeFlow.refresh(CUR, Arrays.asList(other)));
        assertEquals("o mesmo link: devolve-o (quem chama vê que não mudou)", CUR.url, EpisodeFlow.refresh(CUR, Arrays.asList(CUR)).url);
    }

    // ---------- áudio ----------
    @Test public void audioPreferenceByNameThenLanguage() {
        String[] names = {"Track 1 - [English]", "Track 2 - [Japanese]", "Track 3 - [Portuguese]"};
        assertEquals(1, EpisodeFlow.pickAudioByPreference("Track 2 - [Japanese]", names));
        assertEquals("o outro episódio chama a faixa de outra forma, mesmo idioma", 1, EpisodeFlow.pickAudioByPreference("Japanese - AAC 2.0", names));
        assertEquals(2, EpisodeFlow.pickAudioByPreference("por", names));
        assertEquals(-1, EpisodeFlow.pickAudioByPreference("Track 9 - [Klingon]", names));
        assertEquals(-1, EpisodeFlow.pickAudioByPreference(null, names));
    }

    // ---------- lista de vistos ----------
    @Test public void watchedBitsRoundTripAndAreConservative() {
        List<String> ids = Arrays.asList("tt1:1:1", "tt1:1:2", "tt1:1:3", "tt1:1:4");
        String w = EpisodeFlow.markWatched(null, ids, "tt1:1:2");
        assertTrue(EpisodeFlow.isWatched(w, ids, "tt1:1:2"));
        assertFalse(EpisodeFlow.isWatched(w, ids, "tt1:1:1"));
        assertTrue("formato anchor:comprimento:dados", w.startsWith("tt1:1:4:4:"));
        String w2 = EpisodeFlow.markWatched(w, ids, "tt1:1:3");
        assertTrue(EpisodeFlow.isWatched(w2, ids, "tt1:1:2") && EpisodeFlow.isWatched(w2, ids, "tt1:1:3"));
        assertFalse(EpisodeFlow.isWatched(w2, ids, "tt1:1:4"));
        // texto que não se entende: fica como estava
        assertEquals("lixo", EpisodeFlow.markWatched("lixo", ids, "tt1:1:2"));
        assertEquals("tt9:1:1:1:AAAA", EpisodeFlow.markWatched("tt9:1:1:1:AAAA", ids, "tt1:1:2"));
        // episódio que não está na lista: não mexe
        assertEquals(w, EpisodeFlow.markWatched(w, ids, "tt1:9:9"));
    }

    @Test public void base64MatchesTheStandard() {
        assertEquals("Zm9vYg==", EpisodeFlow.base64Encode("foob".getBytes()));
        assertEquals("foob", new String(EpisodeFlow.base64Decode("Zm9vYg==")));
        assertEquals("fooba", new String(EpisodeFlow.base64Decode("Zm9vYmE")));
    }
}
