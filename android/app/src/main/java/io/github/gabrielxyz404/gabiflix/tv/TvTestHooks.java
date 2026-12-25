package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Intent;

import org.json.JSONObject;

import io.github.gabrielxyz404.gabiflix.BuildConfig;

/**
 * Ganchos dos testes automáticos da TV (extras gfTest* e gfTrailer* da intent de arranque). Só existem em builds de teste (BuildConfig.GF_BENCH,
 * ligado pelos workflows com FRAMEPLAY_BENCH=1); no APK público ON é uma constante false e nada disto corre.
 */
final class TvTestHooks {
    private TvTestHooks() {}

    static final boolean ON = BuildConfig.GF_BENCH;

    // ---------- trailer (antes Dbg): valores guardados até outro valor ----------

    private static android.content.SharedPreferences p(android.content.Context c) { return c.getSharedPreferences("gf-debug", android.content.Context.MODE_PRIVATE); }

    /** lê os extras da intent (se vierem) e guarda */
    static void apply(android.content.Context c, Intent i) {
        if (!ON || i == null) return;
        try {
            android.content.SharedPreferences.Editor e = p(c).edit();
            // só nos testes do trailer: endereço base da página do player, servidor do player e endereço do script da API (vazio = o normal)
            for (String k : new String[]{"gfTrailerBase", "gfTrailerHost", "gfTrailerApi", "gfTrailerNoExternal"}) if (i.hasExtra(k)) e.putString(k, String.valueOf(i.getExtras().get(k)));
            e.apply();
        } catch (Exception ignored) {}
    }

    /** valor de teste do trailer (gfTrailerBase / gfTrailerHost / gfTrailerApi / gfTrailerNoExternal=1: não tenta a app do YouTube); "" quando não há */
    static String trailer(android.content.Context c, String key) {
        if (!ON) return "";
        try {
            String v = p(c).getString(key, "");
            return seguro(key, v) ? v : "";
        } catch (Exception e) { return ""; }
    }

    /** um extra vindo de fora só pode apontar para a máquina de teste do emulador ou para os servidores normais */
    static boolean seguro(String key, String v) {
        if (v == null || v.isEmpty()) return true;
        if ("gfTrailerNoExternal".equals(key)) return "1".equals(v);
        if (v.startsWith("http://10.0.2.2:") || v.startsWith("http://10.0.2.2/")) return true;
        if ("gfTrailerApi".equals(key)) return "data:text/javascript,".equals(v);
        return v.equals("https://www.youtube.com") || v.equals("https://www.youtube-nocookie.com")
                || v.equals("https://www.youtube.com/") || v.equals("https://www.youtube-nocookie.com/")
                || v.equals("https://gabrielxyz404.github.io/");
    }

    // ---------- arranque da Início ----------

    /** só nos testes: a biblioteca de mentira pedida em gfTestLib ({"tt123": {"type":..,"name":..,"state":{..}}}); sem ela, vazia */
    private static java.util.Map<String, org.json.JSONObject> testLibrary(String json) {
        java.util.Map<String, org.json.JSONObject> m = new java.util.concurrent.ConcurrentHashMap<>();
        if (json == null) return m;
        try {
            org.json.JSONObject o = new org.json.JSONObject(json);
            java.util.Iterator<String> k = o.keys();
            while (k.hasNext()) { String id = k.next(); org.json.JSONObject it = o.getJSONObject(id); it.put("_id", id); m.put(id, it); }
        } catch (Exception ignored) {}
        return m;
    }

    /** no onCreate da Início: o site da branch, a API de teste e a biblioteca de mentira */
    static void init(TvHomeActivity a) {
        if (!ON) return;
        Intent in = a.getIntent();
        io.github.gabrielxyz404.gabiflix.Site.useTestBase(in.getStringExtra("gfTestSite")); // só nos testes: o site da branch
        // só nos testes: os dois endereços do site (novo,antigo) a testar, em vez dos do GitHub Pages
        String testHosts = in.getStringExtra("gfTestSiteHosts");
        if (testHosts != null && testHosts.contains(",")) io.github.gabrielxyz404.gabiflix.Site.useTestHosts(testHosts.split(",")[0], testHosts.split(",")[1]);
        io.github.gabrielxyz404.gabiflix.AppUpdate.testRelease(in.getStringExtra("gfTestRelease"));   // só testes: a publicação lida de uma pasta do computador
        if (in.getIntExtra("gfTestAvisoCada", 0) > 0) AvisoTv.cada = in.getIntExtra("gfTestAvisoCada", 0);
        if (in.getStringExtra("gfTestApi") != null) {   // só nos testes (gfTestLib: biblioteca de mentira, {"codigo": {item}})
            Conta.useTestApi(in.getStringExtra("gfTestApi"));
            if (in.getBooleanExtra("gfTestApiLive", false)) Conta.testLogin(a.getApplicationContext());   // conta de mentira, mas a biblioteca vem da API de teste (caminho de verdade)
            else Conta.fakeLibrary(a.getApplicationContext(), testLibrary(in.getStringExtra("gfTestLib")));
            if (in.getBooleanExtra("gfTestGuest", false)) Conta.testGuest(a.getApplicationContext());   // já aqui: se a Início se refizer, a biblioteca de mentira não devolve o e-mail ao convidado
            if (in.getBooleanExtra("gfTestLogin", false)) Conta.testLoginLocal(a.getApplicationContext());   // conta de mentira com a biblioteca de mentira (nada é gravado na conta)
            Conta.testShiftHours(in.getIntExtra("gfTestHourShift", 0));
            // com a API de teste já há um perfil em uso (os ecrãs de teste não passam por «Quem está a ver?»), salvo gfTestPerfis (provas dos perfis)
            if (!in.getBooleanExtra("gfTestPerfis", false) && !Perfis.has()) Perfis.select(a.getApplicationContext(), Perfis.make("perfil-teste", "Teste", "a1", "auto", "", "pt"));
        }
    }

    // ---------- intents de teste da Início ----------

    /** só para os testes automáticos: abre um vídeo direto no player */
    static void play(TvHomeActivity a, Intent i) {
        if (!ON) return;
        // só nos testes (com a API de teste): como se o player tivesse fechado a meio de um vídeo: o próximo onResume entrega o progresso à biblioteca
        // {"meta": {id,type,name,poster}, "videoId": "...", "time": ms, "length": ms}
        String played = i != null ? i.getStringExtra("gfTestPlayed") : null;
        if (played != null && Conta.testApi()) {
            try {
                JSONObject p = new JSONObject(played);
                String vid = p.getString("videoId");
                a.getSharedPreferences("gf-tv-play", android.content.Context.MODE_PRIVATE).edit().putString("meta", p.getJSONObject("meta").toString()).putString("videoId", vid).putString("url", "http://x/e1").commit();
                a.getSharedPreferences("gf-last-session", android.content.Context.MODE_PRIVATE).edit().putLong("time", p.getLong("time")).putLong("length", p.getLong("length")).putBoolean("ended", false)
                        .putString("url", "http://x/e1").putString("videoId", vid).commit();
            } catch (Exception e) { android.util.Log.e("GFTest", "gfTestPlayed: " + e); }
            return;
        }
        if (i != null && i.getStringExtra("gfTestHeroTitle") != null) a.testTitle = i.getStringExtra("gfTestHeroTitle");
        String screen = i != null ? i.getStringExtra("gfTestScreen") : null;   // só nos testes de capturas (tools/tv-compat-teste/telas.sh): abre um ecrã da TV
        if (screen != null) { screen(a, screen); return; }
        if (i != null && i.getBooleanExtra("gfTestPicker", false)) {
            java.util.List<Conta.Source> l = new java.util.ArrayList<>();
            String[][] f = {
                    {"Torrentio", "[RD+] Torrentio\n1080p", "Filme.2024.1080p.WEB-DL.DUAL.mkv\n👤 120 💾 2.4 GB ⚙️ TPB"},
                    {"Torrentio", "[TB+] Torrentio\n4k", "Filme.2024.2160p.HDR.mkv\n👤 80 💾 14.2 GB ⚙️ RARBG"},
                    {"Torrentio", "[RD download] Torrentio\n720p", "Filme.2024.720p.mkv\n👤 5 💾 900 MB"},
                    {"Torrentio", "[TB+] Torrentio\n1080p", "Filme.2024.1080p.Dublado.PT-BR.mkv\n💾 3.1 GB"},
                    {"TorrentsDB", "[RD+] TorrentsDB 1080p", "Filme 2024 1080p BluRay\n💾 8.7 GB"},
                    {"TorrentsDB", "[TB⚡] TorrentsDB 720p", "Filme 2024 720p\n💾 1.2 GB"}};
            if (i.getBooleanExtra("gfTestPickerRich", false)) f = new String[][]{   // só nos testes: cinco fontes variadas (qualidade, HDR, idiomas, som) para a captura dos cartões
                    {"Torrentio", "[RD+] Torrentio\n4k DV | HDR", "The.Matrix.1999.2160p.UHD.BluRay.REMUX.DV.HDR10.TrueHD.Atmos.7.1.ENG.POR-GRP\n👤 80 💾 58.2 GB ⚙️ RARBG"},
                    {"Comet", "[TB⚡] Comet 4k", "The.Matrix.1999.2160p.WEB-DL.MULTI.HDR10.DDP5.1.x265-GRP\n💾 21.4 GB"},
                    {"Torrentio", "[RD+] Torrentio\n1080p", "The.Matrix.1999.1080p.WEB-DL.PT-BR.AAC2.0.H264-GRP\n💾 2.1 GB"},
                    {"Comet", "[TB+] Comet 1080p", "The.Matrix.1999.1080p.BluRay.DTS-HD.MA.5.1.ENG.x264-GRP\n💾 11.8 GB"},
                    {"Torrentio", "[RD download] Torrentio\n720p", "The.Matrix.1999.720p.HDTV.x264\n💾 900 MB"}};
            if (i.getBooleanExtra("gfTestPickerAudio", false)) f = new String[][]{   // só nos testes: línguas do áudio (alemão, PT-BR, multi, sem informação) e fontes 720p/SD, que a lista tem de esconder
                    {"Torrentio", "[RD+] Torrentio\n4k DV | HDR", "Interstellar.2014.2160p.WEB-DL.DV.HDR10.DDP5.1.Atmos.x265-GRP\n👤 80 💾 18.4 GB ⚙️ RARBG\n🇬🇧"},
                    {"Torrentio", "[RD+] Torrentio\n1080p", "Interstellar.2014.German.DL.1080p.BluRay.x264-GRP\n👤 45 💾 11.8 GB ⚙️ RARBG"},
                    {"Torrentio", "[RD+] Torrentio\n720p", "Interstellar.2014.720p.HDTV.x264-GRP\n💾 900 MB"},
                    {"TorrentsDB", "[TB⚡] TorrentsDB 1080p", "Interstellar 2014 1080p WEB-DL DUAL PT-BR AAC2.0\n💾 2.1 GB"},
                    {"TorrentsDB", "[TB+] TorrentsDB 720p", "Interstellar.2014.German.720p.WEB.h264\n💾 1.2 GB"},
                    {"TorrentsDB", "[TB+] TorrentsDB 4k", "Interstellar.2014.2160p.WEB-DL.MULTi.HDR10.DDP5.1.x265\n💾 21.4 GB"},
                    {"Comet", "[RD⚡] Comet 1080p", "Interstellar.2014.1080p.WEB-DL.x264\n🗣️ 🇬🇧 / 🇩🇪\n💾 4 GB"},
                    {"Comet", "[RD+] Comet 480p", "Interstellar.2014.DVDRip.480p\n💾 700 MB"},
                    {"Comet", "[RD+] Comet 1080p", "Interstellar.2014.1080p.BluRay.DTS-HD.MA.5.1.x264\n💾 9.5 GB"}};
            if (i.getBooleanExtra("gfTest4k", false)) f = new String[][]{   // só nos testes do 4K de verdade: nativo, ampliado, um que o leitor vai medir e 1080p
                    {"Torrentio", "[RD+] Torrentio\n4k DV | HDR", "Oppenheimer.2023.2160p.WEB-DL.DV.HDR10.DDP5.1.Atmos.x265-GRP\n👤 80 💾 18.4 GB ⚙️ RARBG"},
                    {"Torrentio", "[RD+] Torrentio\n4k", "Real Steel (2011) UpScaled 2160p H265 10bit HDR DDP5.1 Atmos\n👤 12 💾 18.4 GB ⚙️ YTS"},
                    {"Torrentio", "[TB+] Torrentio\n4k", "Filme.2024.NaoE4K.2160p.WEB-DL.x265-GRP.mkv\n👤 30 💾 7.5 GB ⚙️ TPB"},
                    {"Torrentio", "[RD+] Torrentio\n1080p", "Filme.2024.1080p.WEB-DL.mkv\n👤 120 💾 2.4 GB ⚙️ TPB"}};
            for (String[] x : f) { Conta.Source s = new Conta.Source(); s.addon = x[0]; s.name = x[1]; s.title = x[2]; s.url = "http://x/" + l.size(); l.add(s); }
            if (i.getBooleanExtra("gfTestPickerMany", false)) {   // só nos testes: 185 fontes TorBox como num filme popular (muitas 4K, várias 1080p, algumas 720p; alemão, «HI», tamanho no texto ou só no videoSize; bandeiras de língua na maioria)
                l.clear();
                String[] hdrs = {"DV.HDR10", "HDR10", "HDR", "", "HDR10+"}, auds = {"TrueHD.Atmos.7.1", "DDP5.1.Atmos", "DTS-HD.MA.5.1", "DDP5.1", "AAC2.0", "DD5.1"};
                for (int n = 0; n < 185; n++) {
                    String q = n < 60 ? "2160p" : n < 140 ? "1080p" : "720p";
                    double gb = q.equals("2160p") ? 8 + (n * 37 % 70) * 0.9 : q.equals("1080p") ? 1.2 + (n * 29 % 40) * 0.35 : 0.8 + (n % 9) * 0.2;
                    String t = "Shelter.2026." + (n % 13 == 5 ? "German.DL." : "") + q + ".WEB-DL." + (q.equals("2160p") ? hdrs[n % 5] + "." : "") + auds[n % 6] + (n % 17 == 3 ? ".HI" : "") + ".x265-GRP";
                    if (n % 7 != 0) t += "\n👤 " + (5 + n % 90) + " 💾 " + String.format(java.util.Locale.ROOT, "%.1f", gb) + " GB ⚙️ TorBox";
                    if (n % 9 != 0) t += (n % 7 != 0 ? " " : "\n") + (n % 5 == 0 ? "🇩🇪 / 🇬🇧" : n % 8 == 0 ? "🇬🇧 / 🇫🇷" : n % 13 == 5 ? "🇩🇪" : "🇬🇧");   // como os addons: a bandeira da língua do áudio (poucas sem nenhuma)
                    Conta.Source sc = new Conta.Source(); sc.addon = "TorBox"; sc.name = "[TB+] TorBox\n" + (q.equals("2160p") ? "4k" : q); sc.title = t; sc.url = "http://x/m" + n;
                    if (n % 7 == 0) sc.videoSize = (long) (gb * 1073741824L);   // em alguns o tamanho só vem em behaviorHints.videoSize (todas as fontes têm tamanho)
                    l.add(sc);
                }
            }
            if (i.hasExtra("gfTestAudioPref")) {   // só nos testes: a língua do áudio preferida (e a do perfil em uso, que é a que vale)
                AudioPref.set(a, i.getStringExtra("gfTestAudioPref"));
                try { if (Perfis.current() != null) Perfis.current().put("audioLang", i.getStringExtra("gfTestAudioPref")); } catch (org.json.JSONException ignored) { }
            }
            // só nos testes: outro aparelho a ver (rd) ou o TorBox cheio (tb), sem servidor
            String em = i.getStringExtra("gfTestEmUso");
            if (em == null) EmUso.testState = null;
            else {
                java.util.List<EmUso.Use> u = new java.util.ArrayList<>();
                if (em.contains("rd")) u.add(new EmUso.Use("rd"));
                if (em.contains("tb")) for (int n = 0; n < EmUso.TB_MAX; n++) u.add(new EmUso.Use("tb"));
                EmUso.testState = new EmUso.State(u);
            }
            SourcePicker p = new SourcePicker(a, "Filme de teste", src -> {});
            p.show();
            if (i.getBooleanExtra("gfTestPickerLate", false)) {
                // só para os testes: os addons respondem um a um. O 1º traz as fontes que o teste vai percorrer com o controle; os outros chegam
                // 5 s e 9 s depois (como um addon lento) e a seleção do teste NÃO pode ser mexida por eles.
                java.util.List<Conta.Source> first = new java.util.ArrayList<>();
                for (Conta.Source s : l) if ("Torrentio".equals(s.addon)) first.add(s);
                java.util.List<Conta.Source> second = new java.util.ArrayList<>(first);
                java.util.List<Conta.Source> third = new java.util.ArrayList<>(first);
                for (Conta.Source s : l) if ("TorrentsDB".equals(s.addon)) { second.add(s); third.add(s); }
                Conta.Source extra = new Conta.Source(); extra.addon = "Outro"; extra.name = "[RD+] Outro 1080p"; extra.title = "Filme 2024 1080p\n💾 1 GB"; extra.url = "http://x/9";
                third.add(extra);
                a.rail.postDelayed(() -> p.update(first, false), 500);
                a.rail.postDelayed(() -> p.update(second, false), 5000);
                a.rail.postDelayed(() -> p.update(third, true), 9000);
                return;
            }
            if (i.getBooleanExtra("gfTestPickerEmpty", false)) l.clear();   // só nos testes: nenhuma fonte (o aviso de «sem fontes»)
            a.rail.postDelayed(() -> p.update(l, true), 500);
            return;
        }
        if (i != null && i.getBooleanExtra("gfTestContinue", false)) {
            Net.async(() -> {
                java.util.Map<String, org.json.JSONObject> m = new java.util.LinkedHashMap<>();
                int n = 0;
                for (String id : Conta.ids("netflix")) {
                    org.json.JSONObject meta = null;
                    String type = "movie";
                    for (String t : new String[]{"movie", "series"}) {
                        try { meta = Conta.meta(t, id); type = t; break; } catch (Exception ignored) {}
                    }
                    if (meta == null) continue;
                    org.json.JSONObject st = new org.json.JSONObject().put("timeOffset", 900000L).put("duration", 2700000L)
                            .put("lastWatched", "2026-10-26T20:00:0" + n + ".000Z").put("video_id", org.json.JSONObject.NULL);
                    m.put(id, new org.json.JSONObject().put("_id", id).put("type", type).put("name", meta.optString("name"))
                            .put("poster", meta.optString("poster", "")).put("state", st));
                    if (++n >= 3) break;
                }
                return m;
            }, (m, e) -> {
                if (m != null) Conta.fakeLibrary(a.getApplicationContext(), m);
                a.startActivity(new Intent(a, TvCatalogActivity.class).putExtra("service", "netflix"));
            });
            return;
        }
        if (i != null && i.getBooleanExtra("gfTestHomeContinue", false)) {
            // só para os testes: histórico de mentira com 3 títulos da Netflix a meio, mostrado na Início
            Net.async(() -> {
                java.util.Map<String, org.json.JSONObject> m = new java.util.LinkedHashMap<>();
                int n = 0;
                for (String id : Conta.ids("netflix")) {
                    org.json.JSONObject meta = null;
                    String type = "movie";
                    for (String t : new String[]{"movie", "series"}) {
                        try { meta = Conta.meta(t, id); type = t; break; } catch (Exception ignored) {}
                    }
                    if (meta == null) continue;
                    org.json.JSONObject st = new org.json.JSONObject().put("timeOffset", 900000L).put("duration", 2700000L)
                            .put("lastWatched", "2026-10-26T20:00:0" + n + ".000Z").put("video_id", type.equals("series") ? id + ":2:5" : org.json.JSONObject.NULL);
                    m.put(id, new org.json.JSONObject().put("_id", id).put("type", type).put("name", meta.optString("name"))
                            .put("poster", meta.optString("poster", "")).put("state", st));
                    if (++n >= 3) break;
                }
                return m;
            }, (m, e) -> {
                if (m != null) Conta.fakeLibrary(a.getApplicationContext(), m);
                a.loadContinue();
            });
            return;
        }
        if (i != null && i.getStringExtra("gfTestQuery") != null) { // só para os testes: abre a pesquisa já com este texto
            a.startActivity(new Intent(a, TvSearchActivity.class).putExtra("gfTestQuery", i.getStringExtra("gfTestQuery")).putExtra("gfTestQueryGrid", i.getBooleanExtra("gfTestQueryGrid", false)));
            return;
        }
        if (i != null && i.getBooleanExtra("gfTestLibrary", false)) {
            a.startActivity(new Intent(a, TvSearchActivity.class).putExtra("library", true));
            return;
        }
        // só nos testes: o player acabou o episódio 1 de uma série (como se tivesse passado sozinho para o 2): o progresso é entregue à biblioteca (de mentira)
        // e a página da série tem de oferecer o episódio 2 (e a série continuar no Continuar a ver)
        if (i != null && i.getStringExtra("gfTestEpisodeEnd") != null) {
            try {
                String sid = i.getStringExtra("gfTestEpisodeEnd");   // por exemplo tt0903747
                org.json.JSONObject st = new org.json.JSONObject().put("timeOffset", 600000L).put("duration", 2700000L).put("lastWatched", "2026-11-28T20:00:00.000Z")
                        .put("video_id", sid + ":1:1").put("timeWatched", 0).put("overallTimeWatched", 0).put("timesWatched", 0).put("flaggedWatched", 0).put("watched", org.json.JSONObject.NULL);
                org.json.JSONObject item = new org.json.JSONObject().put("_id", sid).put("type", "series").put("name", "Série de teste").put("poster", "")
                        .put("removed", false).put("temp", false).put("state", st);
                java.util.Map<String, org.json.JSONObject> m = new java.util.concurrent.ConcurrentHashMap<>();
                m.put(sid, item);
                Conta.fakeLibrary(a.getApplicationContext(), m);
                org.json.JSONObject meta = new org.json.JSONObject().put("id", sid).put("type", "series").put("name", "Série de teste");
                org.json.JSONArray vids = new org.json.JSONArray();
                for (int e = 1; e <= 3; e++) vids.put(new org.json.JSONObject().put("id", sid + ":1:" + e).put("season", 1).put("episode", e).put("name", "Episódio " + e));
                meta.put("videos", vids);
                a.getSharedPreferences("gf-tv-play", android.content.Context.MODE_PRIVATE).edit().putString("meta", meta.toString()).putString("videoId", sid + ":1:1").putString("url", "http://x/e1").apply();
                a.getSharedPreferences("gf-chain", android.content.Context.MODE_PRIVATE).edit().putString("list", new org.json.JSONArray().put(new org.json.JSONObject()
                        .put("videoId", sid + ":1:1").put("time", 2700000L).put("length", 2700000L).put("ended", true).put("url", "http://x/e1")).toString()).apply();
                a.startActivity(new Intent(a, TvDetailActivity.class).putExtra("meta", meta.toString()));
            } catch (Exception e) { android.util.Log.e("GFTest", "gfTestEpisodeEnd: " + e); }
            return;
        }
        String testMeta = i != null ? i.getStringExtra("gfTestMeta") : null;
        if (testMeta != null) {
            Intent d = new Intent(a, TvDetailActivity.class);
            d.putExtra("meta", testMeta);
            if (i.getStringExtra("gfTestService") != null) d.putExtra("service", i.getStringExtra("gfTestService")); // só nos testes: de que serviço se "veio"
            a.startActivity(d);
            return;
        }
        String url = i != null ? i.getStringExtra("gfTestUrl") : null;
        if (url == null) return;
        // só nos testes: o perfil em uso («pt» ou «de»), escolhido como na TV (Perfis.select); o player recebe-o como recebe de TvBase.play
        String testPerfil = i.getStringExtra("gfTestPerfil");
        if (testPerfil != null) Perfis.select(a.getApplicationContext(), Perfis.make(testPerfil + "0001", "Teste " + testPerfil, "a1", "auto",
                i.getStringExtra("gfTestPerfilAudio") == null ? "" : i.getStringExtra("gfTestPerfilAudio"), testPerfil));
        String testSubs = i.getStringExtra("gfTestSubs"); // só para os testes: abre o player direto com legendas conhecidas (separadas por vírgula)
        if (testSubs != null) {
            String testRefs = i.getStringExtra("gfTestRefs"); // só para os testes: referências de tempo conhecidas (links, separados por vírgula)
            Intent pi = new Intent(a, io.github.gabrielxyz404.gabiflix.PlayerActivity.class).putExtra("url", url).putExtra("subs", testSubs.split(","));
            if (testRefs != null) pi.putExtra("gfTestRefs", testRefs.split(","));
            if (i.getExtras() != null) for (String k : i.getExtras().keySet()) if (k.startsWith("gf") && !k.startsWith("gfTest")) pi.putExtra(k, String.valueOf(i.getExtras().get(k))); // só para os testes da sincronização pelo áudio
            // só nos testes do próximo episódio: o player aberto como a TV o abre (tipo, código do vídeo e título)
            if (i.getStringExtra("gfTestId") != null) pi.putExtra("type", i.getStringExtra("gfTestType")).putExtra("id", i.getStringExtra("gfTestId")).putExtra("title", i.getStringExtra("gfTestTitle"));
            if (testPerfil != null) TvBase.profileExtras(pi);
            a.startActivity(pi);
            return;
        }
        try {
            org.json.JSONObject meta = new org.json.JSONObject().put("id", "tt1254207").put("type", "movie").put("name", "Big Buck Bunny");
            Conta.Source src = new Conta.Source();
            src.url = url;
            // só nos testes do «em uso»: conta e perfil de mentira numa API de mentira, e uma fonte com o nome de um serviço
            String emApi = i.getStringExtra("gfTestEmUsoApi");
            if (emApi != null) {
                Conta.useTestApi(emApi);
                Conta.testLogin(a);
                Perfis.setCurrentForTest(Perfis.make("p1", "Teste", "a1", "auto", "", "pt"));
                EmUso.testState = null;
                src.name = "[RD+] Teste 720p";
            }
            a.play(meta, "tt1254207", src);
        } catch (Exception ignored) {}
    }

    /** só nos testes de capturas: ecrãs da TV pedidos por gfTestScreen = login | account | library | libraryempty | search | search:<texto> | catalog:<serviço>:<aba> */
    private static void screen(TvHomeActivity a, String screen) {
        android.content.Context c = a.getApplicationContext();
        String[] p = screen.split(":");
        switch (p[0]) {
            case "login": a.startActivity(new Intent(a, TvLoginActivity.class)); break;
            case "email": a.startActivity(new Intent(a, TvLoginActivity.class).putExtra("gfTestEmail", true)); break;   // só testes: o ecrã já em «Entrar»
            case "codigo": a.startActivity(new Intent(a, TvLoginActivity.class).putExtra("gfTestCodeMode", true)); break;   // só testes: o ecrã já em «Tenho um código»
            case "criar": a.startActivity(new Intent(a, TvLoginActivity.class).putExtra("gfTestCreate", true)); break;   // só testes: o ecrã já em «Criar conta»
            case "account": Conta.fakeLibrary(c, new java.util.concurrent.ConcurrentHashMap<>()); a.onAccount(p.length > 1 ? p[1] : null); break;   // só testes: Definições (account) ou uma página (account:ver)
            // só testes: «Quem está a ver?» com 3 perfis (o 1.º com o foco), «Cria o primeiro perfil» e Definições > Perfis (N de 5); sem rede
            case "perfis": case "perfis-criar": case "perfis-definicoes": {
                java.util.List<JSONObject> l = new java.util.ArrayList<>();
                if (!"perfis-criar".equals(p[0])) {
                    l.add(Perfis.make("p1", "Gabriel", "a1", "auto", "", "pt")); l.add(Perfis.make("p2", "Namorada", "a2", "de", "de", "pt")); l.add(Perfis.make("p3", "Convidado", "a3", "auto", "", ""));
                }
                Perfis.fake(l);
                if ("perfis-definicoes".equals(p[0])) Perfis.select(c, l.get(0));
                else Perfis.forgetCurrent();
                a.startActivity(new Intent(a, TvProfilesActivity.class).putExtra("gfTestOffline", true).putExtra("manage", "perfis-definicoes".equals(p[0])).putExtra("switching", true));
                break;
            }
            case "perfis-conta": {   // só testes: a folha da conta com o perfil em uso (avatar e nome) e «Trocar de perfil»
                java.util.List<JSONObject> l = new java.util.ArrayList<>();
                l.add(Perfis.make("p1", "Gabriel", "a1", "auto", "", "pt")); l.add(Perfis.make("p2", "Namorada", "a2", "de", "de", "pt")); l.add(Perfis.make("p3", "Convidado", "a3", "auto", "", ""));
                Perfis.fake(l); Perfis.select(c, l.get(0));
                Conta.fakeLibrary(c, new java.util.concurrent.ConcurrentHashMap<>());
                if (a.getIntent().getBooleanExtra("gfTestGuest", false)) Conta.testGuest(c);
                a.onAccount();
                break;
            }
            case "libraryempty": Conta.fakeLibrary(c, new java.util.concurrent.ConcurrentHashMap<>()); a.startActivity(new Intent(a, TvSearchActivity.class).putExtra("library", true)); break;
            case "library":
                Net.async(() -> {
                    java.util.Map<String, org.json.JSONObject> m = new java.util.LinkedHashMap<>();
                    int n = 0;
                    for (String id : Conta.ids("netflix")) {
                        org.json.JSONObject meta = null;
                        String type = "movie";
                        for (String t : new String[]{"movie", "series"}) {
                            try { meta = Conta.meta(t, id); type = t; break; } catch (Exception ignored) {}
                        }
                        if (meta == null) continue;
                        m.put(id, new org.json.JSONObject().put("_id", id).put("type", type).put("name", meta.optString("name")).put("poster", meta.optString("poster", ""))
                                .put("removed", false).put("temp", false).put("state", new org.json.JSONObject()));
                        if (++n >= 9) break;
                    }
                    return m;
                }, (m, e) -> {
                    if (m != null) Conta.fakeLibrary(c, m);
                    a.startActivity(new Intent(a, TvSearchActivity.class).putExtra("library", true));
                });
                break;
            case "search": a.startActivity(new Intent(a, TvSearchActivity.class)); break;
            case "catalog":
                a.startActivity(new Intent(a, TvCatalogActivity.class).putExtra("service", p.length > 1 ? p[1] : "netflix").putExtra("gfTestTab", p.length > 2 ? Integer.parseInt(p[2]) : 0).putExtra("gfTestSkeleton", a.getIntent().getBooleanExtra("gfTestSkeleton", false)));
                break;
            default: android.util.Log.e("GFTest", "gfTestScreen desconhecido: " + screen);
        }
    }
}
