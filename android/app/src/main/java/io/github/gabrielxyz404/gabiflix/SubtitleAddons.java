package io.github.gabrielxyz404.gabiflix;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Vários addons de legendas do serviço de origem ao mesmo tempo (como o serviço de origem faz com os instalados), ; os da CONTA do utilizador são lidos sempre; os incluídos extra (TugaSubs, PRO) atrás de uma flag DESLIGADA.
 *
 * - Fixo: OpenSubtitles v3 (o principal, com os prazos de hoje). Incluídos de origem: TugaSubs (PT-PT) e OpenSubtitles PRO (configuração pública sem segredos).
 * - Da conta do utilizador (account): todos os addons da coleção da conta que declaram o recurso "subtitles" para movie/series (o site/TV calcula a lista [{n,b}] e passa-a ao
 *   player em gfSubBases). O endereço pode levar uma CHAVE PESSOAL (ex.: Auto-Subs): nunca vai para logs, relatórios, commits nem CI (scrub()).
 * - Pedidos em paralelo, com videoHash/videoSize/filename. Os secundários têm prazo curto (EXTRA_TIMEOUT_MS, 3 s desde o início); se não chegarem, não entram.
 *   A busca já corre fora do arranque do vídeo (thread própria): nada atrasa o início do filme.
 * - Só entram legendas PT (por/pob e variantes); outras línguas dos addons da conta são ignoradas (nem como referência de tempo: essas vêm do OpenSubtitles v3 / PRO).
 * - Deduplicação (a mesma legenda em dois addons), depois a mesma escolha de hoje (SubtitlePre.order: hash, release, fps; PT-PT antes de PT-BR em empate), no máximo 5 PT no total.
 * - Legendas de addons de tradução por IA (ex.: Auto-Subs) ficam em SearchResult.ai, nunca entram no lote humano: só como último recurso (aiAllowed).
 * - Cada legenda leva o NOME do addon de origem (Found.origin), nunca o endereço.
 * - O PRO pode ter autoAdjustment ligado (o servidor dele pode já ter mexido nos tempos): o motor mede o tempo real de qualquer legenda.
 * - Com a flag desligada e sem addons da conta, ou sem addons da conta e com um endereço de teste (gfSubsBase), nada muda: é só SubtitleSync.search().
 */
final class SubtitleAddons {
    private SubtitleAddons() {}

    /** desligada até as provas (JVM, emulador, Mac) e os números da bancada (tools/bancada-real, ramo bancada-real-run-fontes-1) serem vistos */
    static final boolean ENABLED = false;
    /** só os testes: força a flag (null = valor de ENABLED) */
    static volatile Boolean testOverride = null;

    static final int EXTRA_TIMEOUT_MS = 3000;
    /** na TV: se ao fim dos 3 s ainda não há português, espera até isto por quem falta (o filme não espera) */
    static final int PATIENT_MS = 12000;
    static volatile boolean patient = false;

    static boolean enabled() { return testOverride != null ? testOverride : ENABLED; }

    static final class Addon {
        final String name, base;
        final boolean account;   // vem da conta do utilizador (o endereço pode ter uma chave)
        final boolean ai;        // traduz por IA: só último recurso
        Addon(String name, String base, boolean account, boolean ai) { this.name = name; this.base = base; this.account = account; this.ai = ai; }
    }

    static final Addon OS_V3 = new Addon("OpenSubtitles", SubtitleSync.SUBS_BASE, false, false);
    /** TugaSubs: legendas só em PT-PT (filmes, séries e anime); sem configuração. Entra à frente do PRO (PT-PT antes de PT-BR). */
    static final Addon TUGASUBS = new Addon("TugaSubs", "https://tugasubs.pt-pt.workers.dev", false, false);
    /** {"langs":["portuguese","portuguese-br"],"source":"all","aiTranslated":false,"autoAdjustment":true} em base64: sem chaves nem conta */
    static final Addon OS_PRO = new Addon("OpenSubtitles PRO",
            "https://opensubtitlesv3-pro.dexter21767.com/eyJsYW5ncyI6WyJwb3J0dWd1ZXNlIiwicG9ydHVndWVzZS1iciJdLCJzb3VyY2UiOiJhbGwiLCJhaVRyYW5zbGF0ZWQiOmZhbHNlLCJhdXRvQWRqdXN0bWVudCI6dHJ1ZX0=", false, false);

    /** os addons de legendas incluídos de origem (o primeiro é o principal) */
    static List<Addon> included() { return Arrays.asList(OS_V3, TUGASUBS, OS_PRO); }

    /** os que se perguntam de facto: com a flag desligada só o OpenSubtitles v3; os da CONTA entram sempre (requisito do utilizador, não dependem da flag) */
    static List<Addon> active() { return enabled() ? included() : Arrays.asList(OS_V3); }

    // ---------- addons da conta ----------
    private static final Pattern AI_NAME = Pattern.compile("auto[\\s_-]?subs|translat|traduz|\\bAI\\b|\\bIA\\b", Pattern.CASE_INSENSITIVE);

    /** [{"n":nome,"b":endereço}] (ou, só nos testes, "nome=endereço,nome=endereço") -> addons da conta, sem repetir os fixos/incluídos. Regista os endereços para o scrub(). */
    static List<Addon> accountAddons(String json) {
        ArrayList<Addon> out = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        for (Addon a : included()) seen.add(canonBase(a.base));
        for (String[] nb : SourceResolver.parseBases(json)) {
            String name = nb[0] == null || nb[0].trim().isEmpty() ? "Addon" : nb[0].trim();
            if (!seen.add(canonBase(nb[1]))) continue;
            out.add(new Addon(name, nb[1], true, AI_NAME.matcher(name).find()));
        }
        registerSecrets(out);
        return out;
    }

    private static String canonBase(String b) { return b.replaceAll("/+$", "").toLowerCase(Locale.ROOT); }

    // ---------- chaves pessoais: nunca em logs ----------
    private static volatile Set<String> secretHosts = Collections.emptySet();
    private static volatile List<String> secretPieces = Collections.emptyList();

    private static void registerSecrets(List<Addon> as) {
        HashSet<String> hosts = new HashSet<>(secretHosts);
        ArrayList<String> pieces = new ArrayList<>(secretPieces);
        for (Addon a : as) {
            if (!a.account) continue;
            try {
                java.net.URI u = java.net.URI.create(a.base);
                if (u.getHost() != null) hosts.add(u.getHost().toLowerCase(Locale.ROOT));
                String q = u.getRawQuery();
                if (q != null && !q.isEmpty()) pieces.add(q);
                String path = u.getRawPath() == null ? "" : u.getRawPath();
                for (String seg : path.split("/")) if (seg.length() >= 8 && !pieces.contains(seg)) pieces.add(seg);   // segmentos longos = chaves/configuração pessoal
                if (u.getRawUserInfo() != null) pieces.add(u.getRawUserInfo());
            } catch (Exception ignored) {}
        }
        secretHosts = hosts;
        secretPieces = pieces;
    }

    private static final Pattern URL_RE = Pattern.compile("https?://[^\\s\"'<>)]+", Pattern.CASE_INSENSITIVE);

    /** tira do texto qualquer endereço de um addon da conta (e qualquer pedaço que seja chave/configuração dele). Idempotente; sem addons da conta registados, devolve o texto igual. */
    static String scrub(String s) {
        if (s == null || (secretHosts.isEmpty() && secretPieces.isEmpty())) return s;
        Set<String> hosts = secretHosts;
        if (!hosts.isEmpty()) {
            Matcher m = URL_RE.matcher(s);
            StringBuffer sb = new StringBuffer();
            while (m.find()) {
                String host = "";
                try { host = java.net.URI.create(m.group()).getHost(); } catch (Exception ignored) {}
                m.appendReplacement(sb, Matcher.quoteReplacement(host != null && hosts.contains(host.toLowerCase(Locale.ROOT)) ? "<addon>" : m.group()));
            }
            m.appendTail(sb);
            s = sb.toString();
        }
        for (String p : secretPieces) if (!p.isEmpty()) s = s.replace(p, "<chave>");
        return s;
    }

    // ---------- regra do último recurso (IA) ----------
    /**
     * Mesma tabela de verdade de SubTranslate.decide (ramo legendas-traducao), sem a parte do inglês (aqui o addon já dá PT):
     * (a) nenhuma PT humana; (b) há PT humana mas o motor de sincronização recusou todas. Qualquer outro caso: não (nunca substitui uma PT utilizável).
     * Quando o SubTranslate chegar à main, esta função passa a delegar nele (respeitando o seu interruptor).
     */
    static boolean aiAllowed(boolean hasHumanPt, boolean allHumanPtRejected) { return !hasHumanPt || allHumanPtRejected; }

    // ---------- pesquisa ----------
    private static final ExecutorService POOL = Executors.newFixedThreadPool(6, r -> {
        Thread t = new Thread(r, "gf-addons-legendas");
        t.setDaemon(true);
        return t;
    });

    /** como se pergunta a UM addon (trocável nos testes) */
    interface Fetch { SubtitleSync.SearchResult get(Addon a, boolean primary, String type, String id, String extras, String videoName, int totalMs); }

    static final Fetch NET = (a, primary, type, id, extras, videoName, totalMs) -> primary
            ? SubtitleSync.search(a.base, type, id, extras, videoName)
            : SubtitleSync.searchShort(a.base, type, id, extras, videoName, totalMs);

    /** o ponto de entrada: igual a SubtitleSync.search(), mas com os addons ativos (OpenSubtitles v3 + os incluídos se a flag está ligada) e SEMPRE os da conta, quando a base é a de produção */
    static SubtitleSync.SearchResult search(String base, String type, String id, String extras, String videoName, List<Addon> account) {
        return search(base, type, id, extras, videoName, account, NET);
    }

    /** os addons que a pesquisa pergunta, pela ordem (o 1.º é o principal). Um só = a pesquisa simples de sempre (sem addons da conta e sem a flag, ou com endereço de teste). */
    static List<Addon> addonsFor(String base, List<Addon> account) {
        if (account == null || account.isEmpty()) {
            if (!SubtitleSync.SUBS_BASE.equals(base) || !enabled()) return Collections.singletonList(new Addon("OpenSubtitles", base, false, false));
        }
        // com o endereço de teste (gfSubsBase) o principal é esse addon falso e os extras embutidos nunca entram (só os da conta, para as provas)
        ArrayList<Addon> all = new ArrayList<>(SubtitleSync.SUBS_BASE.equals(base) ? active() : Arrays.asList(new Addon("OpenSubtitles", base, false, false)));
        if (account != null) for (Addon a : account) {
            // um addon de IA que já respondeu com erro de conta/chave nesta sessão (AiSubs.markBroken) não se volta a perguntar até a app reiniciar
            if (a.ai && AiSubs.skipBroken && AiSubs.isBroken(a.name)) continue;
            all.add(a);
        }
        return all;
    }

    /** igual a search(), com a forma de perguntar a cada addon trocável (o teste de legendas em lote usa-a para medir cada addon; o player usa NET) */
    static SubtitleSync.SearchResult search(String base, String type, String id, String extras, String videoName, List<Addon> account, Fetch fetch) {
        List<Addon> all = addonsFor(base, account);
        if (all.size() == 1) return fetch.get(all.get(0), true, type, id, extras, videoName, 0);
        return searchAll(all, type, id, extras, videoName, EXTRA_TIMEOUT_MS, patient ? PATIENT_MS : EXTRA_TIMEOUT_MS, fetch);
    }

    static SubtitleSync.SearchResult searchAll(List<Addon> addons, String type, String id, String extras, String videoName, int extraTimeoutMs, Fetch fetch) {
        return searchAll(addons, type, id, extras, videoName, extraTimeoutMs, extraTimeoutMs, fetch);
    }

    /** patientMs > extraTimeoutMs: só enquanto não houver nenhuma portuguesa, espera-se até aí por quem ainda não respondeu */
    static SubtitleSync.SearchResult searchAll(List<Addon> addons, String type, String id, String extras, String videoName, int extraTimeoutMs, int patientMs, Fetch fetch) {
        final long t0 = System.currentTimeMillis();
        ArrayList<Future<SubtitleSync.SearchResult>> fs = new ArrayList<>();
        final long[] doneAt = new long[addons.size()];
        for (int i = 0; i < addons.size(); i++) {
            final int k = i;
            final Addon a = addons.get(i);
            fs.add(POOL.submit(() -> {
                SubtitleSync.SearchResult r = fetch.get(a, k == 0, type, id, extras, videoName, patientMs);
                doneAt[k] = System.currentTimeMillis() - t0;
                return r;
            }));
        }
        ArrayList<SubtitleSync.SearchResult> rs = new ArrayList<>();
        ArrayList<String> notes = new ArrayList<>();
        int limit = extraTimeoutMs;
        if (patientMs > extraTimeoutMs) {
            while (System.currentTimeMillis() - t0 < patientMs) {
                boolean pt = false, all = true;
                for (int i = 0; i < fs.size(); i++) {
                    Future<SubtitleSync.SearchResult> f = fs.get(i);
                    if (!f.isDone()) { all = false; continue; }
                    if (addons.get(i).ai) continue;   // a de IA é o último recurso: não conta como portuguesa
                    try { pt |= f.get() != null && !f.get().pt.isEmpty(); } catch (Exception ignored) {}
                }
                if (all || pt && System.currentTimeMillis() - t0 >= extraTimeoutMs) break;
                try { Thread.sleep(100); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
            }
            limit = 0;   // quem não respondeu até aqui fica de fora
        }
        for (int i = 0; i < fs.size(); i++) {
            SubtitleSync.SearchResult r = null;
            String state = "ok";
            try {
                if (i == 0) r = fs.get(i).get();
                else r = fs.get(i).get(Math.max(0, limit == 0 ? 0 : t0 + limit - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
            } catch (java.util.concurrent.TimeoutException e) { fs.get(i).cancel(true); state = "tempo esgotado"; }
            catch (Exception e) { state = "erro"; }
            if (r == null) r = new SubtitleSync.SearchResult();
            else if (!r.ok) state = "sem resposta";
            rs.add(r);
            // só o NOME do addon (nunca o endereço)
            notes.add(addons.get(i).name + "=" + r.pt.size() + " PT/" + r.total + (r.pt.isEmpty() && !r.ai.isEmpty() ? " (IA " + r.ai.size() + ")" : "") + " (" + (state.equals("ok") ? doneAt[i] + " ms" : state) + ")");
        }
        SubtitleSync.SearchResult m = merge(rs, addons, videoName);
        // último recurso: sem NENHUMA PT humana, as traduzidas por IA (ex.: Auto-Subs) passam a ser as candidatas; havendo humanas, a IA fica de fora
        boolean usouIa = m.pt.isEmpty() && !m.ai.isEmpty();
        if (usouIa) m.pt.addAll(m.ai);
        m.note = "addons de legendas: " + String.join(", ", notes) + " -> " + m.pt.size() + " PT" + (m.ai.isEmpty() ? "" : ", " + m.ai.size() + " IA (último recurso" + (usouIa ? ", usada" : ", não usada") + ")");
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

    /** junta os resultados (o 1.º é o principal): só PT, dedup, origem (nome), IA à parte, e a mesma escolha de hoje com o máximo de 5 PT no total. Função pura (provada na JVM). */
    static SubtitleSync.SearchResult merge(List<SubtitleSync.SearchResult> rs, List<Addon> addons, String videoName) {
        SubtitleSync.SearchResult out = new SubtitleSync.SearchResult();
        ArrayList<SubtitleSync.Found> all = new ArrayList<>();
        HashSet<String> urls = new HashSet<>(), files = new HashSet<>();
        for (int i = 0; i < rs.size(); i++) {
            SubtitleSync.SearchResult r = rs.get(i);
            Addon a = addons.get(i);
            if (r.ok) out.ok = true;
            if (r.sawMatchField) out.sawMatchField = true;
            out.total += r.total;
            for (SubtitleSync.Found f : r.pt) {
                if (f.origin.isEmpty()) f.origin = a.name;
                String fk = fileKey(f);
                if (!urls.add(canonUrl(f.url))) continue;
                if (a.ai) { f.ai = true; if (out.ai.size() < SubtitlePre.MAX_PT) out.ai.add(f); continue; }
                if (fk != null && !files.add(fk)) continue;
                all.add(f);
            }
        }
        // outras línguas (alemão, inglês...): de todos os addons (também os da conta), sem duplicados, pelo mesmo critério e no máximo SubtitlePre.MAX_DE de cada
        for (String l : SubtitleSync.OTHER_LANGS) {
            ArrayList<SubtitleSync.Found> one = new ArrayList<>();
            HashSet<String> oUrls = new HashSet<>(), oFiles = new HashSet<>();
            for (int i = 0; i < rs.size(); i++) {
                Addon a = addons.get(i);
                if (a.ai) continue;
                for (SubtitleSync.Found f : rs.get(i).of(l)) {
                    if (f.origin.isEmpty()) f.origin = a.name;
                    String fk = fileKey(f);
                    if (!oUrls.add(canonUrl(f.url))) continue;
                    if (fk != null && !oFiles.add(fk)) continue;
                    one.add(f);
                }
            }
            SubtitleSync.pickOther(one, videoName, out.of(l));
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
        // inglês para a tradução no aparelho: dos addons fixos/incluídos (os da conta só dão PT), as que casam com o hash primeiro
        HashSet<String> eu = new HashSet<>();
        for (int pass = 0; pass < 2; pass++) for (int i = 0; i < rs.size(); i++) {
            if (addons.get(i).account) continue;
            for (SubtitleSync.Found f : rs.get(i).en) if (f.hashMatch == (pass == 0) && out.en.size() < 3 && eu.add(canonUrl(f.url))) out.en.add(f);
        }
        // referências de tempo (outra língua): só dos addons fixos/incluídos; os da conta só dão PT
        HashSet<String> ru = new HashSet<>();
        for (int pass = 0; pass < 2 && out.refs.size() < 3; pass++) {
            for (int i = 0; i < rs.size(); i++) {
                if (addons.get(i).account) continue;
                for (SubtitleSync.Found f : rs.get(i).refs) {
                    if (out.refs.size() >= 3) break;
                    if ((pass == 0) != f.hashMatch) continue;
                    if (f.origin.isEmpty()) f.origin = addons.get(i).name;
                    if (ru.add(canonUrl(f.url))) out.refs.add(f);
                }
            }
        }
        out.refsAssumed = !out.refs.isEmpty() && rs.get(0).refsAssumed && out.refs.size() == rs.get(0).refs.size() && !hasHash(out.refs);
        return out;
    }

    private static boolean hasHash(List<SubtitleSync.Found> l) { for (SubtitleSync.Found f : l) if (f.hashMatch) return true; return false; }
}
