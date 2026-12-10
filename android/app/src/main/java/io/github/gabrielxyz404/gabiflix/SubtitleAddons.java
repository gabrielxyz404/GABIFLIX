package io.github.gabrielxyz404.gabiflix;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Vários addons de legendas do Stremio ao mesmo tempo (como o Stremio faz com os instalados), atrás de uma flag DESLIGADA.
 *
 * - A lista "incluída" de origem: OpenSubtitles v3 (o de sempre), TugaSubs (PT-PT) e OpenSubtitles PRO (configuração pública sem segredos: português + português-BR, fonte "all", sem IA, autoAdjustment).
 * - Pedidos em paralelo, com videoHash/videoSize/filename (os mesmos extras de hoje). O addon de sempre mantém os prazos de hoje; os outros têm um prazo curto
 *   (EXTRA_TIMEOUT_MS contado desde o início) e, se não chegarem a tempo, simplesmente não entram. A busca já corre fora do arranque do vídeo (thread própria).
 * - Deduplicação (o mesmo ficheiro de legenda em dois addons), depois a mesma escolha de hoje (SubtitlePre.order: hash, release, fps; PT-PT antes de PT-BR em empate)
 *   com o máximo de SubtitlePre.MAX_PT (5) PT no total. Cada legenda leva o id do addon de origem (Found.origin) para o registo.
 * - O PRO pode ter o autoAdjustment ligado: o servidor dele pode já ter mexido nos tempos. Não se confia nisso: o motor mede o tempo real de qualquer legenda.
 * - Com a flag desligada, ou com um endereço de teste (gfSubsBase), nada muda: é só SubtitleSync.search().
 */
final class SubtitleAddons {
    private SubtitleAddons() {}

    /** desligada até os números da bancada (tools/bancada-real, ramo bancada-real-run-fontes-1) serem vistos */
    static final boolean ENABLED = false;
    /** só os testes: força a flag (null = valor de ENABLED) */
    static volatile Boolean testOverride = null;

    static final int EXTRA_TIMEOUT_MS = 5000;

    static boolean enabled() { return testOverride != null ? testOverride : ENABLED; }

    static final class Addon {
        final String id, name, base;
        Addon(String id, String name, String base) { this.id = id; this.name = name; this.base = base; }
    }

    static final Addon OS_V3 = new Addon("os_v3", "OpenSubtitles", SubtitleSync.SUBS_BASE);
    /** {"langs":["portuguese","portuguese-br"],"source":"all","aiTranslated":false,"autoAdjustment":true} em base64: sem chaves nem conta */
    static final Addon OS_PRO = new Addon("os_pro", "OpenSubtitles PRO",
            "https://opensubtitlesv3-pro.dexter21767.com/eyJsYW5ncyI6WyJwb3J0dWd1ZXNlIiwicG9ydHVndWVzZS1iciJdLCJzb3VyY2UiOiJhbGwiLCJhaVRyYW5zbGF0ZWQiOmZhbHNlLCJhdXRvQWRqdXN0bWVudCI6dHJ1ZX0=");

    /** TugaSubs: legendas só em PT-PT (filmes, séries e anime); sem configuração. Entra à frente do PRO (PT-PT antes de PT-BR). */
    static final Addon TUGASUBS = new Addon("tugasubs", "TugaSubs", "https://tugasubs.pt-pt.workers.dev");

    /** os addons de legendas incluídos de origem (o primeiro é o principal) */
    static List<Addon> included() { return Arrays.asList(OS_V3, TUGASUBS, OS_PRO); }

    private static final ExecutorService POOL = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "gf-addons-legendas");
        t.setDaemon(true);
        return t;
    });

    /** o ponto de entrada: igual a SubtitleSync.search(), mas com os addons incluídos quando a flag está ligada e a base é a de produção */
    static SubtitleSync.SearchResult search(String base, String type, String id, String extras, String videoName) {
        if (!enabled() || !SubtitleSync.SUBS_BASE.equals(base)) return SubtitleSync.search(base, type, id, extras, videoName);
        return searchAll(included(), type, id, extras, videoName, EXTRA_TIMEOUT_MS);
    }

    static SubtitleSync.SearchResult searchAll(List<Addon> addons, String type, String id, String extras, String videoName, int extraTimeoutMs) {
        final long t0 = System.currentTimeMillis();
        ArrayList<Future<SubtitleSync.SearchResult>> fs = new ArrayList<>();
        final long[] doneAt = new long[addons.size()];
        for (int i = 0; i < addons.size(); i++) {
            final int k = i;
            final Addon a = addons.get(i);
            fs.add(POOL.submit(() -> {
                SubtitleSync.SearchResult r = k == 0 ? SubtitleSync.search(a.base, type, id, extras, videoName)
                        : SubtitleSync.searchShort(a.base, type, id, extras, videoName, extraTimeoutMs);
                doneAt[k] = System.currentTimeMillis() - t0;
                return r;
            }));
        }
        ArrayList<SubtitleSync.SearchResult> rs = new ArrayList<>();
        ArrayList<String> ids = new ArrayList<>(), notes = new ArrayList<>();
        for (int i = 0; i < fs.size(); i++) {
            SubtitleSync.SearchResult r = null;
            String state = "ok";
            try {
                if (i == 0) r = fs.get(i).get();
                else r = fs.get(i).get(Math.max(0, t0 + extraTimeoutMs - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
            } catch (java.util.concurrent.TimeoutException e) { fs.get(i).cancel(true); state = "tempo esgotado"; }
            catch (Exception e) { state = "erro"; }
            if (r == null) r = new SubtitleSync.SearchResult();
            else if (!r.ok) state = "sem resposta";
            rs.add(r);
            ids.add(addons.get(i).id);
            notes.add(addons.get(i).id + "=" + r.pt.size() + " PT/" + r.total + " (" + (state.equals("ok") ? doneAt[i] + " ms" : state) + ")");
        }
        SubtitleSync.SearchResult m = merge(rs, ids, videoName);
        m.note = "addons de legendas: " + String.join(", ", notes) + " -> " + m.pt.size() + " PT";
        return m;
    }

    private static String canonUrl(String u) {
        int q = u.indexOf('?');
        if (q >= 0) u = u.substring(0, q);
        int h = u.indexOf('#');
        if (h >= 0) u = u.substring(0, h);
        return u.toLowerCase(Locale.ROOT);
    }

    /** a mesma legenda listada por dois addons: o mesmo endereço (sem parâmetros), ou o mesmo nome de ficheiro/release na mesma variante e fps */
    private static String fileKey(SubtitleSync.Found f) {
        String rel = f.rel == null ? "" : f.rel.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "");
        return rel.length() < 8 ? null : SubtitlePre.variantOfLang(f.lang) + "|" + f.fpsMilli + "|" + rel;
    }

    /** junta os resultados (o 1.º é o principal): dedup, origem, e a mesma escolha de hoje com o máximo de 5 PT no total. Função pura (provada na JVM). */
    static SubtitleSync.SearchResult merge(List<SubtitleSync.SearchResult> rs, List<String> ids, String videoName) {
        SubtitleSync.SearchResult out = new SubtitleSync.SearchResult();
        ArrayList<SubtitleSync.Found> all = new ArrayList<>();
        java.util.HashSet<String> urls = new java.util.HashSet<>(), files = new java.util.HashSet<>();
        for (int i = 0; i < rs.size(); i++) {
            SubtitleSync.SearchResult r = rs.get(i);
            if (r.ok) out.ok = true;
            if (r.sawMatchField) out.sawMatchField = true;
            out.total += r.total;
            for (SubtitleSync.Found f : r.pt) {
                if (f.origin.isEmpty()) f.origin = ids.get(i);
                String fk = fileKey(f);
                if (!urls.add(canonUrl(f.url)) || (fk != null && !files.add(fk))) continue;
                all.add(f);
            }
        }
        int n = all.size();
        boolean[] hs = new boolean[n];
        double[] ns = new double[n];
        int[] fp = new int[n], vr = new int[n];
        for (int i = 0; i < n; i++) {
            SubtitleSync.Found f = all.get(i);
            hs[i] = f.hashMatch; ns[i] = SubtitleAlign.nameSimilarity(videoName, f.rel); fp[i] = f.fpsMilli; vr[i] = SubtitlePre.variantOfLang(f.lang);
        }
        for (int i : SubtitlePre.order(hs, ns, fp, vr, SubtitlePre.fileFpsHint(videoName), SubtitlePre.MAX_PT)) out.pt.add(all.get(i));
        // referências de tempo: as com hash primeiro (de qualquer addon), sem repetidas, até 3; senão as do principal
        java.util.HashSet<String> ru = new java.util.HashSet<>();
        for (int pass = 0; pass < 2 && out.refs.size() < 3; pass++) {
            for (int i = 0; i < rs.size(); i++) {
                for (SubtitleSync.Found f : rs.get(i).refs) {
                    if (out.refs.size() >= 3) break;
                    if ((pass == 0) != f.hashMatch) continue;
                    if (f.origin.isEmpty()) f.origin = ids.get(i);
                    if (ru.add(canonUrl(f.url))) out.refs.add(f);
                }
            }
        }
        out.refsAssumed = out.refs.isEmpty() ? false : (rs.get(0).refsAssumed && out.refs.size() == rs.get(0).refs.size() && !hasHash(out.refs));
        return out;
    }

    private static boolean hasHash(List<SubtitleSync.Found> l) { for (SubtitleSync.Found f : l) if (f.hashMatch) return true; return false; }
}
