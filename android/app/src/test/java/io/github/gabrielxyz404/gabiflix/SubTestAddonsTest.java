package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Test;

/** Teste de legendas em lote: pesquisa também nos addons de legendas da conta (como o player), mede cada addon e nunca deixa endereços nem chaves no relatório. */
public class SubTestAddonsTest {
    static final String KEY = "SEGREDOCHAVE0123456789";
    static final String ACCOUNT = "[{\"n\":\"Conta Ok\",\"b\":\"https://conta-ok.example.com/" + KEY + "\"},"
            + "{\"n\":\"Conta Lenta\",\"b\":\"https://conta-lenta.example.com/" + KEY + "\"},"
            + "{\"n\":\"Conta Erro\",\"b\":\"https://conta-erro.example.com/" + KEY + "\"},"
            + "{\"n\":\"Extra " + KEY + "\",\"b\":\"https://conta-extra.example.com/" + KEY + "\"}]";

    @After public void reset() { SubtitleAddons.testOverride = null; }

    static SubtitleSync.Found found(String url, String rel, boolean hash) {
        SubtitleSync.Found f = new SubtitleSync.Found(url, hash, "por");
        f.rel = rel;
        return f;
    }

    static SubtitleSync.SearchResult res(int n, String tag) {
        SubtitleSync.SearchResult r = new SubtitleSync.SearchResult();
        r.ok = true; r.total = n;
        for (int i = 0; i < n; i++) r.pt.add(found("https://" + tag + ".example.com/" + KEY + "/" + i + ".srt", "Filme." + tag + "." + i + ".1080p.WEB-DL", false));
        return r;
    }

    /** a pesquisa do player (SubtitleAddons.searchAll) com cada addon medido; "lenta" passa o prazo, "erro" rebenta */
    static SubTestEngine.Row runTitle(int idx, boolean osGives, boolean okGives) {
        List<SubtitleAddons.Addon> acct = SubTestAddons.account(ACCOUNT);
        List<SubtitleAddons.Addon> all = SubtitleAddons.addonsFor("https://mock.example.com", acct);
        SubTestAddons.Stats st = new SubTestAddons.Stats(all);
        SubtitleAddons.Fetch fake = (a, primary, type, id, extras, videoName, totalMs) -> {
            if (a.name.equals("OpenSubtitles")) return res(osGives ? 2 : 0, "os");
            if (a.name.equals("Conta Ok")) return res(okGives ? 1 : 0, "ok");
            if (a.name.equals("Conta Lenta")) { try { Thread.sleep(2000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new RuntimeException(e); } return res(1, "lenta"); }
            if (a.name.equals("Conta Erro")) throw new RuntimeException("falhou");
            return res(0, "extra");
        };
        SubtitleSync.SearchResult sr = SubtitleAddons.searchAll(all, "movie", "tt1", "", "Filme.1080p", 150, st.wrap(fake));
        st.finish();
        SubTestEngine.Row r = new SubTestEngine.Row();
        r.idx = idx; r.imdb = "tt" + idx; r.name = "Filme " + idx; r.type = "movie"; r.light = "ok";
        r.addonPt = new java.util.LinkedHashMap<>(st.pt);
        r.addonMs = new java.util.LinkedHashMap<>(st.ms);
        r.addonChosen = SubTestAddons.chosenName(sr, sr.pt.isEmpty() ? null : sr.pt.get(0).url, st);
        return r;
    }

    static SubTestEngine.State state(SubTestEngine.Row... rows) {
        SubTestEngine.Config c = new SubTestEngine.Config();
        c.seed = 1; c.titles = rows.length;
        SubTestEngine.State s = SubTestEngine.fresh(c);
        for (SubTestEngine.Row r : rows) s.rows.add(r);
        s.finished = true;
        return s;
    }

    /** na TV: um addon da conta que demora mais do que o prazo curto só faz esperar quando ainda não há nenhuma portuguesa */
    @Test public void tvEsperaPeloAddonLentoSoSemPortugues() {
        List<SubtitleAddons.Addon> all = SubtitleAddons.addonsFor("https://mock.example.com", SubTestAddons.account(ACCOUNT));
        for (final boolean osGives : new boolean[]{false, true}) {
            SubtitleAddons.Fetch fake = (a, primary, type, id, extras, videoName, totalMs) -> {
                if (a.name.equals("OpenSubtitles")) return res(osGives ? 2 : 0, "os");
                if (a.name.equals("Conta Lenta")) { try { Thread.sleep(600); } catch (InterruptedException e) { throw new RuntimeException(e); } return res(1, "lenta"); }
                return res(0, "extra");
            };
            SubtitleSync.SearchResult curto = SubtitleAddons.searchAll(all, "movie", "tt1", "", "Filme.1080p", 150, fake);
            assertEquals(osGives ? 2 : 0, curto.pt.size());
            long t1 = System.currentTimeMillis();
            SubtitleSync.SearchResult tv = SubtitleAddons.searchAll(all, "movie", "tt1", "", "Filme.1080p", 150, 5000, fake);
            assertEquals(osGives ? 2 : 1, tv.pt.size());
            assertTrue("não espera mais do que precisa", System.currentTimeMillis() - t1 < (osGives ? 550 : 3000));
        }
    }

    @Test public void measuresEachAddonByNameWithTimeoutAndError() {
        SubTestEngine.Row r = runTitle(0, true, true);
        assertEquals(Integer.valueOf(2), r.addonPt.get("OpenSubtitles"));
        assertEquals(Integer.valueOf(1), r.addonPt.get("Conta Ok"));
        assertEquals(Integer.valueOf(0), r.addonPt.get("Conta Lenta"));
        assertTrue(SubTestAddons.isNum(r.addonMs.get("OpenSubtitles")));
        assertTrue(SubTestAddons.isNum(r.addonMs.get("Conta Ok")));
        assertEquals("timeout", r.addonMs.get("Conta Lenta"));
        assertEquals("erro", r.addonMs.get("Conta Erro"));
        assertFalse("a chave no nome é limpa", r.addonPt.keySet().toString().contains(KEY));
        assertTrue("o nome (nunca o endereço) de um dos addons que deram PT: " + r.addonChosen, r.addonChosen.equals("OpenSubtitles") || r.addonChosen.equals("Conta Ok"));
        assertFalse(r.addonChosen.contains("http"));
    }

    @Test public void jsonAndReportCarryOnlyNamesNeverAddressesOrTheKey() {
        SubTestEngine.Row a = runTitle(0, true, true), b = runTitle(1, false, true), c = runTitle(2, false, false);
        SubTestEngine.State s = state(a, b, c);
        String json = SubTestReport.json(s), txt = SubTestReport.txt(s), sum = SubTestReport.summary(s), tab = SubTestReport.table(s), all = json + txt + sum + tab;
        assertFalse(all, all.contains(KEY));
        assertFalse(all, all.contains("conta-ok.example.com") || all.contains("conta-lenta.example.com") || all.contains("https://"));
        assertTrue(json, json.contains("\"pt_por_addon\":{\"OpenSubtitles\":2,\"Conta Ok\":1,\"Conta Lenta\":0,\"Conta Erro\":0,"));
        assertTrue(json, json.contains("\"addon_ms\":{"));
        assertTrue(json, json.contains("\"Conta Lenta\":\"timeout\""));
        assertTrue(json, json.contains("\"Conta Erro\":\"erro\""));
        assertTrue(json, json.contains("\"addon_escolhida\":\""));
    }

    /** o caso real: a única PT veio do addon de IA e a descarga falhou; o relatório diz QUAL addon (nome) e porquê, nunca "Addon" nem o endereço/chave */
    @Test public void failedDownloadNamesTheAddonAndNeverTheKeyOrTheGenericName() {
        List<SubtitleAddons.Addon> acct = SubTestAddons.account("[{\"n\":\"Auto-Subs\",\"b\":\"https://auto.example.com/" + KEY + "\"}]");
        List<SubtitleAddons.Addon> all = SubtitleAddons.addonsFor("https://mock.example.com", acct);
        SubTestAddons.Stats st = new SubTestAddons.Stats(all);
        SubtitleAddons.Fetch fake = (a, primary, type, id, extras, videoName, totalMs) -> a.name.equals("Auto-Subs") ? res(1, "auto") : res(0, "os");
        SubtitleSync.SearchResult sr = SubtitleAddons.searchAll(all, "movie", "tt9", "", "Filme.1080p", 500, st.wrap(fake));
        st.finish();
        assertEquals(1, sr.pt.size());
        assertTrue("marcada como IA para o download paciente", sr.pt.get(0).ai);
        SubTestEngine.Row r = new SubTestEngine.Row();
        r.idx = 0; r.imdb = "tt9"; r.name = "Filme"; r.type = "movie"; r.light = "falha"; r.fail = "legenda não descarregou";
        r.addonPt = new java.util.LinkedHashMap<>(st.pt);
        r.addonMs = new java.util.LinkedHashMap<>(st.ms);
        r.addonTried = st.keyOfOrigin(sr.pt.get(0).origin);
        r.subWhy = "IA: prazo (3 tentativas)";
        r.subSample = new ArrayList<>(java.util.Arrays.asList("The subtitle is being prepared. https://x.example.com/" + KEY, "Come back in a minute."));
        String json = SubTestReport.json(state(r));
        assertTrue(json, json.contains("\"legenda_resposta\":[\"The subtitle is being prepared. [link]\",\"Come back in a minute.\"]"));
        assertTrue(json, json.contains("\"addon_escolhida\":\"\""));
        assertTrue(json, json.contains("\"addon_tentada\":\"Auto-Subs\",\"legenda_motivo\":\"IA: prazo (3 tentativas)\""));
        assertFalse(json, json.contains("\"Addon\"") || json.contains(KEY) || json.contains("https://"));
        assertTrue(json, json.contains("\"Auto-Subs\":1"));
    }

    /** addon de IA com a chave errada: o motivo fixo vai para a linha do título (legenda_motivo) e o resumo tem uma linha por addon com a contagem de "mal configurado"; sem resposta, sem chave */
    @Test public void misconfiguredAddonIsCountedPerAddonAndNeverLeaksTheKey() {
        List<SubtitleAddons.Addon> acct = java.util.Collections.singletonList(new SubtitleAddons.Addon("Auto-Subs", "https://auto.example.com/" + KEY, true, true));
        AiSubs.skipBroken = false;
        try {
            List<SubtitleAddons.Addon> all = SubtitleAddons.addonsFor("https://mock.example.com", acct);
            ArrayList<SubTestEngine.Row> rows = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                SubTestAddons.Stats st = new SubTestAddons.Stats(all);
                SubtitleAddons.Fetch fake = (a, primary, type, id, extras, videoName, totalMs) -> a.name.equals("Auto-Subs") ? res(1, "auto") : res(0, "os");
                SubtitleSync.SearchResult sr = SubtitleAddons.searchAll(all, "movie", "tt" + i, "", "Filme.1080p", 500, st.wrap(fake));
                st.finish();
                SubTestEngine.Row r = new SubTestEngine.Row();
                r.idx = i; r.imdb = "tt" + i; r.name = "Filme " + i; r.type = "movie"; r.light = "falha"; r.fail = "legenda não descarregou";
                r.addonPt = new java.util.LinkedHashMap<>(st.pt);
                r.addonMs = new java.util.LinkedHashMap<>(st.ms);
                r.addonTried = st.keyOfOrigin(sr.pt.get(0).origin);
                r.subWhy = i < 2 ? AiSubs.BROKEN_WHY : "IA: prazo (3 tentativas)";   // 2 títulos com a chave errada, 1 com outra falha
                rows.add(r);
            }
            SubTestEngine.State s = state(rows.toArray(new SubTestEngine.Row[0]));
            String t = SubTestReport.addonSummary(s);
            assertTrue(t, t.contains("Auto-Subs: deu PT em 3/3"));
            assertTrue(t, t.contains("mal configurado (chave/conta): 2 títulos"));
            assertFalse("só o addon de IA aparece como mal configurado", t.split("OpenSubtitles: ")[1].split("\n")[0].contains("mal configurado"));
            String json = SubTestReport.json(s);
            assertTrue(json, json.contains("\"legenda_motivo\":\"addon mal configurado (chave/conta)\""));
            assertFalse(json, json.contains("legenda_resposta"));
            assertFalse(t + json + SubTestReport.txt(s), (t + json + SubTestReport.txt(s)).contains(KEY));
        } finally { AiSubs.resetSession(); }
    }

    @Test public void nameSurvivesEvenWhenTheAddressPathHasWordsAndAKey() {
        SubTestAddons.account("[{\"n\":\"Auto-Subs\",\"b\":\"https://auto.example.com/pt/" + KEY + "/auto-subs\"}]");
        assertEquals("Auto-Subs", SubTestAddons.safeName("Auto-Subs"));
        assertEquals("", SubTestReport.addonName(""));
        assertFalse(SubTestAddons.safeName("Auto-Subs " + KEY).contains(KEY));
    }

    @Test public void textSummaryPerAddon() {
        SubTestEngine.Row r0 = runTitle(0, true, true), r1 = runTitle(1, false, true), r2 = runTitle(2, false, false);
        r0.addonChosen = "OpenSubtitles"; r1.addonChosen = "Conta Ok"; r2.addonChosen = "";
        SubTestEngine.State s = state(r0, r1, r2);
        String t = SubTestReport.addonSummary(s);
        assertTrue(t, t.startsWith("ADDONS DE LEGENDAS (3 títulos pesquisados; só nomes)"));
        assertTrue(t, t.contains("OpenSubtitles: deu PT em 1/3 · único a dar PT em 0 · deu a escolhida em 1 · tempo mediano "));
        assertTrue(t, t.contains("Conta Ok: deu PT em 2/3 · único a dar PT em 1 · deu a escolhida em 1 · tempo mediano "));
        assertTrue(t, t.contains("Conta Lenta: deu PT em 0/3"));
        assertTrue(t, t.contains("3 timeout, 0 erro"));
        assertTrue(t, t.contains("0 timeout, 3 erro"));
        assertTrue(SubTestReport.txt(s).contains("ADDONS DE LEGENDAS"));
    }

    @Test public void reportWithoutAddonDataStaysTheSame() {
        SubTestEngine.Row r = new SubTestEngine.Row();   // linha antiga (guardada antes): campos a null
        r.idx = 0; r.imdb = "tt0"; r.name = "Velho"; r.type = "movie"; r.light = "ok";
        SubTestEngine.State s = state(r);
        assertEquals("", SubTestReport.addonSummary(s));
        String json = SubTestReport.json(s);
        assertFalse(json.contains("pt_por_addon") || json.contains("addon_ms") || json.contains("addon_escolhida"));
        assertFalse(SubTestReport.txt(s).contains("ADDONS DE LEGENDAS"));
    }

    @Test public void accountBasesFollowThePlayerRuleOpenSubtitlesV3NeverTwiceAndOtherResourcesOut() throws Exception {
        org.json.JSONArray arr = new org.json.JSONArray("["
                + "{\"transportUrl\":\"https://a.example.com/" + KEY + "/manifest.json\",\"manifest\":{\"name\":\"Subs A\",\"resources\":[\"subtitles\"],\"types\":[\"movie\",\"series\"]}},"
                + "{\"transportUrl\":\"https://opensubtitles-v3.strem.io/manifest.json\",\"manifest\":{\"name\":\"OpenSubtitles v3\",\"resources\":[\"subtitles\"],\"types\":[\"movie\"]}},"
                + "{\"transportUrl\":\"https://b.example.com/manifest.json\",\"manifest\":{\"name\":\"So streams\",\"resources\":[\"stream\"],\"types\":[\"movie\"]}},"
                + "{\"transportUrl\":\"https://c.example.com/manifest.json\",\"manifest\":{\"name\":\"So series\",\"resources\":[{\"name\":\"subtitles\",\"types\":[\"series\"]}],\"types\":[\"series\"]}}]");
        ArrayList<org.json.JSONObject> l = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) l.add(arr.getJSONObject(i));
        org.json.JSONArray mv = new org.json.JSONArray(SubTestMeasure.subBasesJson(l, "movie", "tt1"));
        assertEquals(1, mv.length());
        assertEquals("Subs A", mv.getJSONObject(0).getString("n"));
        assertEquals("https://a.example.com/" + KEY, mv.getJSONObject(0).getString("b"));
        org.json.JSONArray se = new org.json.JSONArray(SubTestMeasure.subBasesJson(l, "series", "tt1:1:1"));
        assertEquals(2, se.length());
        assertEquals("[]", SubTestMeasure.subBasesJson(l, "channel", "x"));
    }

    @Test public void searchWithTheDefaultFetchIsTheSameAsBefore() {
        // sem addons da conta e sem a flag: um só addon (a pesquisa simples de sempre); com addons da conta: o principal + os da conta, pela ordem
        SubtitleAddons.testOverride = false;
        assertEquals(1, SubtitleAddons.addonsFor(SubtitleSync.SUBS_BASE, new ArrayList<>()).size());
        assertEquals(1, SubtitleAddons.addonsFor("https://mock.example.com", null).size());
        List<SubtitleAddons.Addon> acct = SubtitleAddons.accountAddons(ACCOUNT);
        List<SubtitleAddons.Addon> all = SubtitleAddons.addonsFor(SubtitleSync.SUBS_BASE, acct);
        assertEquals(1 + acct.size(), all.size());
        assertEquals("OpenSubtitles", all.get(0).name);
        assertSame(acct.get(0), all.get(1));
        SubtitleAddons.testOverride = true;
        assertEquals(SubtitleAddons.included().size() + acct.size(), SubtitleAddons.addonsFor(SubtitleSync.SUBS_BASE, acct).size());
        assertEquals(SubtitleAddons.included().size(), SubtitleAddons.addonsFor(SubtitleSync.SUBS_BASE, null).size());
    }
}
