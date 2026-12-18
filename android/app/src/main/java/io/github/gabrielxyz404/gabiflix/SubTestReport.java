package io.github.gabrielxyz404.gabiflix;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Resultados do teste de legendas: JSON + resumo legível. NUNCA leva endereços de addons, chaves do Real-Debrid/TorBox, tokens ou links de vídeo:
 * todo o texto passa por clean(), os títulos vão como código IMDb + nome e as fontes só como "RD 1080p". Sem Android (provado na JVM).
 */
final class SubTestReport {
    private SubTestReport() {}

    private static final Pattern URL = Pattern.compile("(?i)(https?|ftp)://\\S+|\\b[a-z0-9.-]+\\.(com|net|org|io|tv|me|xyz|app|fun|dev|cc|to|co|info|ws|site|club|top)/\\S*");
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_\\-]{24,}");
    private static final Pattern KEYVAL = Pattern.compile("(?i)(api[_-]?key|token|apikey|auth|password|senha|key|secret|real-?debrid|torbox|debrid)\\s*[=:]\\s*\\S+");
    /** "?x=abc&y=def" ou "&x=abc" soltos (restos de endereços) e caminhos de manifestos de addons */
    private static final Pattern QUERY = Pattern.compile("[?&][A-Za-z0-9_.\\-]+=\\S*");
    private static final Pattern MANIFEST = Pattern.compile("(?i)\\S*manifest\\.json\\S*");

    /** tira de um texto livre tudo o que pareça endereço, chave ou token */
    static String clean(String s) {
        if (s == null) return "";
        String r = URL.matcher(s).replaceAll("[link]");
        r = MANIFEST.matcher(r).replaceAll("[link]");
        r = QUERY.matcher(r).replaceAll("[x]");
        r = KEYVAL.matcher(r).replaceAll("[x]");
        r = TOKEN.matcher(r).replaceAll("[x]");
        if (r.length() > 160) r = r.substring(0, 160) + "…";
        return r.replace('\n', ' ').replace('"', '\'');
    }

    /** tira também as chaves conhecidas desta sessão (ex.: a authKey), seja qual for o formato */
    static String scrub(String text, String... secrets) {
        String r = text == null ? "" : text;
        if (secrets != null) for (String k : secrets) if (k != null && k.length() >= 6) r = r.replace(k, "[x]");
        return r;
    }

    static String esc(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : clean(s).toCharArray()) {
            if (c == '\\') b.append("\\\\"); else if (c == '"') b.append("\\\""); else if (c < 32) b.append(' '); else b.append(c);
        }
        return b.toString();
    }

    static double median(List<Double> v) {
        if (v.isEmpty()) return Double.NaN;
        ArrayList<Double> s = new ArrayList<>(v);
        Collections.sort(s);
        int n = s.size();
        return n % 2 == 1 ? s.get(n / 2) : (s.get(n / 2 - 1) + s.get(n / 2)) / 2;
    }

    static double pct(List<Double> v, double p) {
        if (v.isEmpty()) return Double.NaN;
        ArrayList<Double> s = new ArrayList<>(v);
        Collections.sort(s);
        int i = (int) Math.ceil(p * s.size()) - 1;
        return s.get(Math.max(0, Math.min(s.size() - 1, i)));
    }

    static String bytes(long b) {
        if (b >= SubTestEngine.GB) return String.format(Locale.ROOT, "%.2f GB", b / (double) SubTestEngine.GB).replace('.', ',');
        return String.format(Locale.ROOT, "%.1f MB", b / 1048576.0).replace('.', ',');
    }

    static String secs(double ms) { return Double.isNaN(ms) ? "–" : String.format(Locale.ROOT, "%.1f s", ms / 1000).replace('.', ','); }

    static String modeName(SubTestEngine.Config c) {
        if (c.truth) return "Verdade (" + c.truthWins + " janelas de " + c.truthWinSec + " s por título)";
        return c.mode == SubTestEngine.MODE_COMPLETE ? "Completo" : "Poupança (amostra de " + c.sampleN + ")";
    }

    static String limitName(long l) { return l < 0 ? "sem limite" : (l >= SubTestEngine.GB ? (l / SubTestEngine.GB) + " GB" : (l >> 20) + " MB"); }

    /** estatística por grupo (catálogo ou tipo) */
    static final class Group {
        int titles, withSub, hash, audio, ok, fix, swap, refused, error;
        final ArrayList<Double> times = new ArrayList<>(), errs = new ArrayList<>();
    }

    static Map<String, Group> groups(SubTestEngine.State s, boolean byType) {
        Map<String, Group> out = new LinkedHashMap<>();
        for (SubTestEngine.Row r : s.rows) {
            String k = byType ? ("series".equals(r.type) ? "séries" : "filmes") : (r.catalog.isEmpty() ? "?" : r.catalog);
            Group g = out.get(k);
            if (g == null) { g = new Group(); out.put(k, g); }
            g.titles++;
            if ("ok".equals(r.light)) g.withSub++;
            if ("hash".equals(r.subOrigin)) g.hash++;
            if (r.audioDone && !"ERROR".equals(r.audio) && !"SKIPPED".equals(r.audio)) {
                g.audio++;
                if ("OK".equals(r.audio)) g.ok++; else if ("FIX".equals(r.audio)) g.fix++; else if ("SWAP".equals(r.audio)) g.swap++; else if ("REFUSED".equals(r.audio)) g.refused++;
                if (r.audioMs > 0) g.times.add((double) r.productMs > 0 ? (double) r.productMs : (double) r.audioMs);
                if (r.estErrMs >= 0 && ("OK".equals(r.audio) || "FIX".equals(r.audio))) g.errs.add(r.estErrMs);
            } else if (r.audioDone) g.error++;
        }
        return out;
    }

    static String statusLine(SubTestEngine.State s) {
        int n = s.titles.isEmpty() ? s.cfg.titles : s.titles.size();
        String data = bytes(s.bytesLight + s.bytesAudio);
        if (s.phase == 2) return "Teste de legendas: " + n + "/" + n + " · áudio " + Math.min(s.next, s.sample.size()) + "/" + s.sample.size() + " · " + data;
        return "Teste de legendas: " + Math.min(s.next, n) + "/" + n + " · " + data;
    }

    /** nome do título para mostrar; séries com SxEy (do código imdb:S:E) */
    static String label(String name, String type, String videoId) {
        String id = videoId == null ? "" : videoId;
        String[] p = id.split(":");
        String n = name == null || name.isEmpty() ? (p.length > 0 ? p[0] : "") : name;
        if ("series".equals(type) && p.length >= 3) n += " S" + p[1] + "E" + p[2];
        return n;
    }

    /** "áudio janela 2/3" -> "áudio (janela 2/3)"; os outros passos ficam como estão */
    static String stepText(String step) {
        if (step != null && step.startsWith("áudio janela ")) return "áudio (" + step.substring("áudio ".length()) + ")";
        if (step != null && step.startsWith("verdade: janela ")) return "verdade (" + step.substring("verdade: ".length()) + ")";
        return step == null ? "" : step;
    }

    /** "A medir: Gigantes de Aço · áudio (janela 2/3)" (ou só o passo, se ainda não há título) */
    static String nowLine(SubTestEngine.State s) {
        String t = s.curTitle == null ? "" : s.curTitle, p = stepText(s.curStep);
        if (t.isEmpty() && p.isEmpty()) return "";
        if (t.isEmpty()) return Character.toUpperCase(p.charAt(0)) + p.substring(1) + "…";
        return "A medir: " + t + (p.isEmpty() ? "" : " · " + p);
    }

    /** 45 s · 12 min 03 s · 1 h 05 min */
    static String dur(long ms) {
        long s = Math.max(0, ms / 1000);
        if (s < 60) return s + " s";
        if (s < 3600) return (s / 60) + " min " + String.format(Locale.ROOT, "%02d", s % 60) + " s";
        return (s / 3600) + " h " + String.format(Locale.ROOT, "%02d", (s % 3600) / 60) + " min";
    }

    /** "Tempo: 12 min 03 s · falta cerca de 1 h 05 min" (a estimativa só depois do 1.º título acabado) */
    static String timeLine(SubTestEngine.State s) {
        String t = "Tempo: " + dur(s.elapsedMs);
        if (s.finished) return t;
        if (s.etaMs < 0) return t + " · estimativa depois do 1.º título";
        return t + " · falta cerca de " + dur(s.etaMs < 60_000 ? s.etaMs : Math.round(s.etaMs / 60_000.0) * 60_000L);
    }

    /** resumo legível (PT-PT), sem segredos */
    static String summary(SubTestEngine.State s) {
        StringBuilder b = new StringBuilder();
        int total = s.rows.size();
        b.append("TESTE DE LEGENDAS\n");
        b.append("Modo: ").append(modeName(s.cfg)).append(" · ").append(s.cfg.net == SubTestEngine.NET_WIFI ? "Wi-Fi" : "dados móveis")
                .append(" · limite: ").append(limitName(s.cfg.limitBytes)).append('\n');
        String used = s.sawWifi && s.sawMobile ? "Wi-Fi e dados móveis" : s.sawMobile ? "dados móveis" : s.sawWifi ? "Wi-Fi" : "";
        if (!used.isEmpty()) b.append("Rede em que os dados passaram: ").append(used).append('\n');
        b.append("Títulos sorteados de todo o catálogo: ").append(s.cfg.titles).append(" (proporção de filmes/séries, catálogos, décadas e géneros do catálogo)\n");
        b.append("Semente do sorteio: ").append(s.cfg.seed).append(" (a lista completa está no fim)\n");
        if (SubTestRepeat.isRepeat(s.cfg)) b.append("REPETIÇÃO — ").append(SubTestRepeat.describe(s.cfg)).append(" (para comparar filme a filme)\n");
        b.append("Estado: ").append(s.limitHit ? "parou no limite de dados" : s.cancelled ? "cancelado (resultados do que foi feito)" : s.finished ? "concluído" : "parcial (o teste não acabou; resultados até ao último título medido)").append('\n');
        b.append("Títulos medidos: ").append(total).append(" de ").append(s.titles.isEmpty() ? s.cfg.titles : s.titles.size()).append('\n');
        b.append("Dados gastos: ").append(bytes(s.bytesLight + s.bytesAudio)).append(" (fase leve ").append(bytes(s.bytesLight)).append(", fase de áudio ").append(bytes(s.bytesAudio)).append(")\n");
        if (s.bytesOld > 0) b.append("  dos quais o motor antigo (só para comparar, não é custo do produto): ").append(bytes(s.bytesOld)).append(" · custo do produto: ").append(bytes(s.bytesLight + s.bytesAudio - s.bytesOld)).append('\n');
        b.append("Tempo ativo: ").append(secs(s.activeMs)).append(" · pausas: ").append(s.pauseCount).append("\n\n");
        int hTried = 0, hCalc = 0, hIdent = 0, hPt = 0, hNoM = 0;
        Map<String, Integer> hWhy = new LinkedHashMap<>();
        int swapped = 0, triedAny = 0, confAny = 0, demAny = 0, contAny = 0;
        int embSeen = 0, embFull = 0, embOnly = 0, pAligned = 0, pHashPt = 0, pCons = 0, pList = 0, rHash = 0, rEmb = 0, rNone = 0, product = 0;
        int withSub = 0, hash = 0, noSrc = 0, noSub = 0, fail = 0, aud = 0, ok = 0, fix = 0, swp = 0, ref = 0, err = 0, oldAgree = 0, oldN = 0;
        int noSubEmb = 0, noSubSeen = 0, productAll = 0, withSource = 0, earlyN = 0, earlyRev = 0;
        long oldBytesTotal = 0;
        LinkedHashMap<String, int[]> cross = new LinkedHashMap<>();
        ArrayList<Double> early = new ArrayList<>(), prodTimes = new ArrayList<>();
        ArrayList<Double> times = new ArrayList<>(), errs = new ArrayList<>(), div = new ArrayList<>();
        for (SubTestEngine.Row r : s.rows) {
            switch (r.light) { case "ok": withSub++; break; case "sem_fonte": noSrc++; break; case "sem_legenda": noSub++; break; default: fail++; }
            if ("hash".equals(r.subOrigin)) hash++;
            if ("ok".equals(r.light) && !r.pathKind.isEmpty()) {
                if (r.embPt > 0) embSeen++;
                if (r.embPt == 3) embFull++;
                switch (r.pathKind) { case "outro idioma": pAligned++; break; case "PT do hash": pHashPt++; break; case "consenso": pCons++; break; default: pList++; }
                switch (r.pathRef) { case "hash": rHash++; break; case "embutida": rEmb++; break; default: rNone++; }
            }
            if ("ok".equals(r.light) && (r.embPt == 3 || hit(r))) {
                product++;
                if (r.embPt == 3 && !hit(r)) embOnly++;
            }
            // v4 passo 3 / M5: "sem legenda" também olha para a PT embutida (o player usa-a); o produto conta sobre todos os títulos com fonte
            if ("sem_legenda".equals(r.light)) { if (r.embPt > 0) noSubSeen++; if (r.embPt == 3) noSubEmb++; }
            if ("ok".equals(r.light) || "sem_legenda".equals(r.light)) { withSource++; if (hit(r) || r.embPt == 3) productAll++; }
            if ("ok".equals(r.light) && r.audioDone && !r.pathKind.isEmpty()) {
                int[] c = cross.get(pathClass(r));
                if (c == null) { c = new int[3]; cross.put(pathClass(r), c); }
                c[0]++; if (hit(r)) c[1]++; else if ("REFUSED".equals(r.audio)) c[2]++;
            }
            oldBytesTotal += r.oldBytes;
            if (r.hashTried) {
                hTried++;
                if (r.hashOk) {
                    hCalc++;
                    if (r.hashHitsPt + r.hashHitsRef > 0) hIdent++;
                    if (r.hashHitsPt > 0) hPt++;
                    if (r.hashSent && r.addonItems > 0 && !r.addonMatchField) hNoM++;
                } else { String k = hashReason(r.hashErr); hWhy.put(k, hWhy.containsKey(k) ? hWhy.get(k) + 1 : 1); }
            }
            if (r.audioDone) {
                if (r.subKept > 0) swapped++;
                if (r.subTried > 0) triedAny++;
                if (r.confirmWins > 0) confAny++;
                if (r.demoted) demAny++;
                if (r.capParts > 0) contAny++;
                if ("OK".equals(r.audio)) { ok++; aud++; } else if ("FIX".equals(r.audio)) { fix++; aud++; } else if ("SWAP".equals(r.audio)) { swp++; aud++; } else if ("REFUSED".equals(r.audio)) { ref++; aud++; } else err++;
                if (r.audioMs > 0 && hit(r)) { times.add((double) r.audioMs); prodTimes.add((double) (r.productMs > 0 ? r.productMs : r.audioMs)); }
                if (r.earlyMs > 0) { earlyN++; if (!r.earlySame) earlyRev++; if (hit(r)) early.add((double) r.earlyMs); }
                if (r.estErrMs >= 0 && ("OK".equals(r.audio) || "FIX".equals(r.audio))) errs.add(r.estErrMs);
                if (r.oldDone) {
                    oldN++;
                    boolean oldOk = "OK".equals(r.oldAudio) || "FIX".equals(r.oldAudio);
                    boolean newOk = "OK".equals(r.audio) || "FIX".equals(r.audio);
                    if (oldOk == newOk) oldAgree++;
                    if (oldOk && newOk) div.add(Math.abs(r.oldOffsetMs - r.offsetMs));
                }
            }
        }
        b.append("FASE LEVE (pesquisa, moviehash, escolha)\n");
        b.append("  com legenda PT: ").append(withSub).append("/").append(total).append(pc(withSub, total)).append('\n');
        if (hTried > 0) {
            b.append("  moviehash calculado (no ficheiro que o player tocaria): ").append(hCalc).append("/").append(hTried).append(pc(hCalc, hTried)).append('\n');
            b.append("  ficheiro identificado pelo hash (legenda de qualquer idioma casa): ").append(hIdent).append("/").append(hCalc).append(pc(hIdent, hCalc)).append('\n');
            b.append("  com legenda PT que casa com o hash: ").append(hPt).append("/").append(hCalc).append(pc(hPt, hCalc)).append('\n');
            if (hNoM > 0) b.append("  o addon não manda a marca de correspondência (campo m): ").append(hNoM).append(" títulos\n");
            if (!hWhy.isEmpty()) {
                b.append("  moviehash não calculado por: ");
                boolean first = true;
                for (Map.Entry<String, Integer> e : hWhy.entrySet()) { if (!first) b.append(", "); first = false; b.append(e.getValue()).append("x ").append(e.getKey()); }
                b.append('\n');
            }
        }
        b.append("  legenda escolhida do hash (casa com o ficheiro): ").append(hash).append("/").append(total).append(pc(hash, total)).append('\n');
        if (embSeen + pAligned + pHashPt + pCons + pList > 0) {
            b.append("  caminho do player (legenda escolhida como no player): alinhada a outro idioma ").append(pAligned).append(" · PT do hash ").append(pHashPt)
                    .append(" · consenso ").append(pCons).append(" · só a lista ").append(pList).append('\n');
            b.append("  referência de tempo: do hash ").append(rHash).append(" · legenda embutida de outro idioma ").append(rEmb).append(" · nenhuma ").append(rNone).append('\n');
            b.append("  ficheiro com PT embutida completa (o player usa-a): ").append(embFull).append("/").append(embSeen).append(pc(embFull, embSeen)).append('\n');
        }
        int noticeRows = 0, noticeTotal = 0;
        for (SubTestEngine.Row r : s.rows) if (r.noticeSkips > 0) { noticeRows++; noticeTotal += r.noticeSkips; }
        if (noticeRows > 0) b.append("  ficheiros de aviso saltados (vídeo curto no lugar do filme; a fonte seguinte foi usada): ").append(noticeTotal).append(" em ").append(noticeRows).append(" títulos\n");
        b.append("  sem fonte: ").append(noSrc).append(" · sem legenda: ").append(noSub).append(" · falhas: ").append(fail).append("\n\n");
        b.append(addonSummary(s));
        b.append("FASE DE ÁUDIO (").append(aud + err).append(" títulos)\n");
        b.append("  já certa: ").append(ok).append(" · corrigida: ").append(fix).append(" · legenda trocada por outra (acerto): ").append(swp).append(" · recusada: ").append(ref).append(" · erro: ").append(err).append('\n');
        if (embSeen > 0) b.append("  taxa do produto (PT embutida, ou áudio certo/corrigido/trocado), títulos com legenda PT: ").append(product).append("/").append(withSub).append(pc(product, withSub))
                .append(" · só pela PT embutida: ").append(embOnly).append('\n');
        if (noSub > 0) b.append("  sem legenda no addon mas com PT embutida (o player usa-a): ").append(noSubEmb).append("/").append(noSub).append(noSubSeen < noSub ? " (viu as faixas em " + noSubSeen + ")" : "").append('\n');
        if (withSource > 0) b.append("  taxa do produto sobre todos os títulos com fonte (com e sem legenda no addon): ").append(productAll).append("/").append(withSource).append(pc(productAll, withSource)).append('\n');
        if (s.cfg.fix) {
            int fg = 0, fr = 0, fe = 0, fn = 0, fa = 0;
            for (SubTestEngine.Row r : s.rows) {
                if (r.fix == null || r.fix.isEmpty()) continue;
                fa++;
                if ("guardada".equals(r.fix)) fg++; else if ("recusada".equals(r.fix)) fr++; else if ("sem_inglesa".equals(r.fix)) fn++; else fe++;
            }
            b.append("  CORRIGIR (legenda recusada ou sem PT): ").append(fa).append(" títulos · traduzida e guardada: ").append(fg).append(" · o áudio recusou a traduzida: ").append(fr)
                    .append(" · sem inglesa: ").append(fn).append(" · erro: ").append(fe).append('\n');
        }
        b.append("  taxa de acerto do áudio (certa, corrigida ou trocada): ").append(aud + err == 0 ? "–" : pctOf(ok + fix + swp, aud + err)).append('\n');
        b.append("  tempo até acertar (resultado final): mediana ").append(secs(SubTestReport.median(times))).append(" · p90 ").append(secs(pct(times, 0.9))).append('\n');
        b.append("  tempo até acertar (o que o produto mostra: o resultado cedo, se a auditoria o confirmou): mediana ").append(secs(SubTestReport.median(prodTimes))).append(" · p90 ").append(secs(pct(prodTimes, 0.9)))
                .append(" · resultados cedo: ").append(earlyN).append(" (revistos pela auditoria: ").append(earlyRev).append(")").append(early.isEmpty() ? "" : ", mediana do instante " + secs(SubTestReport.median(early))).append('\n');
        if (!cross.isEmpty()) {
            b.append("  caminho da legenda x resultado do áudio (títulos, acertos, recusas):\n");
            for (Map.Entry<String, int[]> e : cross.entrySet()) b.append("    ").append(e.getKey()).append(": ").append(e.getValue()[0]).append(" · ").append(e.getValue()[1]).append(" · ").append(e.getValue()[2]).append('\n');
        }
        b.append("  erro estimado: mediana ").append(Double.isNaN(median(errs)) ? "–" : String.format(Locale.ROOT, "%.0f ms", median(errs)))
                .append(" · p90 ").append(Double.isNaN(pct(errs, 0.9)) ? "–" : String.format(Locale.ROOT, "%.0f ms", pct(errs, 0.9))).append('\n');
        b.append("  legendas: outra substituiu a ativa em ").append(swapped).append(" · testadas outras em ").append(triedAny).append(" · confirmação extra em ").append(confAny)
                .append(" (rebaixadas a recusa: ").append(demAny).append(") · capturas continuadas: ").append(contAny).append('\n');
        if (oldN > 0) b.append("  motor antigo: concorda com o novo em ").append(oldAgree).append("/").append(oldN).append(" (divergência mediana ")
                .append(Double.isNaN(median(div)) ? "–" : String.format(Locale.ROOT, "%.0f ms", median(div))).append(")\n");
        if (s.cfg.truth) b.append(truthSummary(s));
        b.append('\n');
        for (int pass = 0; pass < 2; pass++) {
            b.append(pass == 0 ? "POR CATÁLOGO\n" : "POR TIPO\n");
            for (Map.Entry<String, Group> e : groups(s, pass == 1).entrySet()) {
                Group g = e.getValue();
                b.append("  ").append(e.getKey()).append(": ").append(g.titles).append(" títulos, legenda ").append(g.withSub).append(", áudio ").append(g.audio)
                        .append(" (certa ").append(g.ok).append(", corrigida ").append(g.fix).append(", troca ").append(g.swap).append(", recusada ").append(g.refused).append(")")
                        .append(g.times.isEmpty() ? "" : ", mediana " + secs(median(g.times)))
                        .append(g.errs.isEmpty() ? "" : ", erro " + String.format(Locale.ROOT, "%.0f ms", median(g.errs))).append('\n');
            }
            b.append('\n');
        }
        // falhas por motivo (sem endereços)
        Map<String, Integer> why = new LinkedHashMap<>();
        for (SubTestEngine.Row r : s.rows) {
            String k = !r.fail.isEmpty() ? r.fail : ("ERROR".equals(r.audio) ? r.note : "");
            if (!k.isEmpty()) why.put(clean(k), why.containsKey(clean(k)) ? why.get(clean(k)) + 1 : 1);
        }
        if (!why.isEmpty()) {
            b.append("FALHAS\n");
            int n = 0;
            for (Map.Entry<String, Integer> e : why.entrySet()) { if (n++ >= 8) break; b.append("  ").append(e.getValue()).append("x ").append(e.getKey()).append('\n'); }
        }
        return clean0(b.toString());
    }

    /** o bloco do modo verdade do resumo: classes (por título e pela legenda usada), o produto contra a verdade, dados e tempo da leitura */
    static String truthSummary(SubTestEngine.State s) {
        StringBuilder b = new StringBuilder("\nMODO VERDADE (").append(s.cfg.truthWins).append(" janelas de ").append(s.cfg.truthWinSec).append(" s por título, espalhadas pelo filme; oráculo independente do motor)\n");
        LinkedHashMap<String, Integer> byTitle = new LinkedHashMap<>(), byActive = new LinkedHashMap<>();
        int withTruth = 0, right = 0, wrong = 0, noTruth = 0, partial = 0, read = 0;
        long bytes = 0, ms = 0;
        ArrayList<Double> winsInfo = new ArrayList<>();
        for (SubTestEngine.Row r : s.rows) {
            if (!"ok".equals(r.light) || !r.audioDone) continue;
            bytes += r.truthBytes; ms += r.truthMs;
            if (r.truth.isEmpty()) { noTruth++; continue; }
            read++;
            if (r.truthPartial) partial++;
            byTitle.merge(r.truthClass, 1, Integer::sum);
            byActive.merge(r.truthClassP0, 1, Integer::sum);
            winsInfo.add((double) r.truthWinsInfo);
            if (r.productRight != null) { withTruth++; if (r.productRight) right++; else wrong++; }
        }
        b.append("  títulos com verdade medida: ").append(read).append(" · sem verdade (sem fonte, poucas janelas ou erro): ").append(noTruth).append(partial > 0 ? " · parou antes de ler todas as janelas: " + partial : "").append('\n');
        b.append("  melhor legenda do título: ").append(classes(byTitle)).append('\n');
        b.append("  legenda ativa (a que o produto escolheu): ").append(classes(byActive)).append('\n');
        if (!winsInfo.isEmpty()) b.append("  janelas com fala por título: mediana ").append(String.format(Locale.ROOT, "%.0f", median(winsInfo))).append('\n');
        b.append("  o produto contra a verdade (só títulos em que a legenda ativa bate ou bate com troços): acertou ").append(right).append("/").append(withTruth).append(pc(right, withTruth))
                .append(" · errou ").append(wrong).append('\n');
        b.append("  leitura do modo verdade: ").append(bytes(bytes)).append(" · tempo ").append(dur(ms)).append(read > 0 ? " · por título " + bytes(bytes / Math.max(1, read)) + " e " + dur(ms / Math.max(1, read)) : "").append('\n');
        return b.toString();
    }

    private static String classes(Map<String, Integer> m) {
        if (m.isEmpty()) return "–";
        StringBuilder b = new StringBuilder();
        for (String k : new String[]{"bate", "bate_trocos", "parcial", "outra_versao", "inconclusivo"}) if (m.containsKey(k)) b.append(b.length() > 0 ? " · " : "").append(k).append(' ').append(m.get(k));
        return b.length() == 0 ? "–" : b.toString();
    }

    /** o áudio acertou? certa, corrigida ou legenda trocada por outra que o áudio confirmou (v4 passo 3 / M5: a troca é um acerto do produto) */
    /** o nome de um addon como pode sair no relatório: sem endereços nem chaves (SubtitleAddons.scrub) */
    static String addonName(String n) { return n == null || n.isEmpty() ? "" : SubTestAddons.safeName(n); }

    /** resumo por addon de legendas: títulos em que deu PT, em que foi o ÚNICO, em que deu a escolhida, tempo mediano (e timeouts/erros); vazio se o teste não mediu addons */
    static String addonSummary(SubTestEngine.State s) {
        int n = 0;
        LinkedHashMap<String, int[]> a = new LinkedHashMap<>();   // [com PT, único, escolhida, timeouts, erros, mal configurado (chave/conta), sem plano]
        LinkedHashMap<String, List<Double>> ms = new LinkedHashMap<>();
        for (SubTestEngine.Row r : s.rows) {
            if (r.addonPt == null || r.addonPt.isEmpty()) continue;
            n++;
            int with = 0;
            for (int v : r.addonPt.values()) if (v > 0) with++;
            for (Map.Entry<String, Integer> e : r.addonPt.entrySet()) {
                String k = addonName(e.getKey());
                int[] c = a.computeIfAbsent(k, x -> new int[7]);
                ms.computeIfAbsent(k, x -> new ArrayList<>());
                if (e.getValue() > 0) { c[0]++; if (with == 1) c[1]++; }
                String m = r.addonMs == null ? null : r.addonMs.get(e.getKey());
                if (SubTestAddons.isNum(m)) ms.get(k).add(Double.parseDouble(m));
                else if (SubTestAddons.TIMEOUT.equals(m)) c[3]++;
                else if (SubTestAddons.ERROR.equals(m)) c[4]++;
            }
            if (!r.addonChosen.isEmpty()) a.computeIfAbsent(addonName(r.addonChosen), x -> new int[7])[2]++;
            if (AiSubs.BROKEN_WHY.equals(r.subWhy) && !r.addonTried.isEmpty()) a.computeIfAbsent(addonName(r.addonTried), x -> new int[7])[5]++;
            if (AiSubs.PLAN_WHY.equals(r.subWhy) && !r.addonTried.isEmpty()) a.computeIfAbsent(addonName(r.addonTried), x -> new int[7])[6]++;
        }
        if (n == 0) return "";
        StringBuilder b = new StringBuilder("ADDONS DE LEGENDAS (").append(n).append(" títulos pesquisados; só nomes)\n");
        for (Map.Entry<String, int[]> e : a.entrySet()) {
            int[] c = e.getValue();
            List<Double> t = ms.get(e.getKey());
            b.append("  ").append(e.getKey()).append(": deu PT em ").append(c[0]).append("/").append(n).append(" · único a dar PT em ").append(c[1])
                    .append(" · deu a escolhida em ").append(c[2]).append(" · tempo mediano ").append(t == null || t.isEmpty() ? "–" : String.format(Locale.ROOT, "%.0f ms", median(t)));
            if (c[3] + c[4] > 0) b.append(" · sem resposta: ").append(c[3]).append(" timeout, ").append(c[4]).append(" erro");
            if (c[5] > 0) b.append(" · mal configurado (chave/conta): ").append(c[5]).append(c[5] == 1 ? " título" : " títulos");
            if (c[6] > 0) b.append(" · sem plano (teste grátis terminou): ").append(c[6]).append(c[6] == 1 ? " título" : " títulos");
            b.append('\n');
        }
        return b.append('\n').toString();
    }

    static boolean hit(SubTestEngine.Row r) { return r.audioDone && ("OK".equals(r.audio) || "FIX".equals(r.audio) || "SWAP".equals(r.audio)); }

    /** a linha da tabela "caminho x áudio": como a legenda foi escolhida (a referência de tempo que o texto teve) */
    static String pathClass(SubTestEngine.Row r) {
        if ("embutida".equals(r.pathRef)) return r.pathAligned > 0 ? "alinhada por texto à embutida de outro idioma" : "havia embutida mas nenhuma PT validou";
        if ("hash".equals(r.pathRef) || "PT do hash".equals(r.pathKind)) return "referência do hash";
        return "sem referência (consenso ou só a lista)";
    }

    /** o motivo de o moviehash não ter sido calculado, em poucas palavras fixas (nunca leva endereços nem texto de erro de rede) */
    static String hashReason(String err) {
        String e = err == null ? "" : err;
        if (e.isEmpty() || e.equals("motivo desconhecido")) return "motivo desconhecido";
        if (e.startsWith("tempo esgotado")) return "tempo esgotado";
        java.util.regex.Matcher m = Pattern.compile("HTTP (\\d{3})").matcher(e);
        if (m.find()) return "HTTP " + m.group(1);
        if (e.contains("Range")) return "servidor sem suporte a Range";
        if (e.contains("tamanho")) return "tamanho desconhecido";
        if (e.contains("curto")) return "ficheiro curto";
        if (e.contains("não é http")) return "link não é http";
        if (e.contains("redirecionamento")) return "redirecionamentos";
        return "ligação falhou";
    }

    /** o resumo já só tem texto nosso (títulos não entram), mas passa por um último filtro de endereços */
    private static String clean0(String s) { return URL.matcher(s).replaceAll("[link]"); }

    private static String pc(int a, int n) { return n == 0 ? "" : " (" + Math.round(100.0 * a / n) + " %)"; }
    private static String pctOf(int a, int n) { return Math.round(100.0 * a / n) + " %"; }

    /** JSON completo (uma linha por título); títulos = código IMDb + nome */
    static String json(SubTestEngine.State s) {
        StringBuilder b = new StringBuilder();
        b.append("{\"versao\":1,\"semente\":").append(s.cfg.seed).append(",\"titulos_pedidos\":").append(s.cfg.titles).append(repeatJson(s.cfg)).append(",\"rede_usada\":\"").append(s.sawWifi && s.sawMobile ? "wifi+movel" : s.sawMobile ? "movel" : s.sawWifi ? "wifi" : "").append("\",\"modo\":\"").append(s.cfg.truth ? "verdade" : s.cfg.mode == SubTestEngine.MODE_COMPLETE ? "completo" : "poupanca").append("\",");
        if (s.cfg.truth) b.append("\"verdade_janelas\":").append(s.cfg.truthWins).append(",\"verdade_janela_s\":").append(s.cfg.truthWinSec).append(',');
        b.append("\"rede\":\"").append(s.cfg.net == SubTestEngine.NET_WIFI ? "wifi" : "movel").append("\",\"limite_bytes\":").append(s.cfg.limitBytes).append(',');
        b.append("\"parou_no_limite\":").append(s.limitHit).append(",\"cancelado\":").append(s.cancelled).append(",\"concluido\":").append(s.finished).append(',');
        b.append("\"bytes_fase_leve\":").append(s.bytesLight).append(",\"bytes_fase_audio\":").append(s.bytesAudio).append(s.bytesOld > 0 ? ",\"bytes_motor_antigo\":" + s.bytesOld : "").append(",\"tempo_ativo_ms\":").append(s.activeMs)
                .append(",\"pausas\":").append(s.pauseCount).append(",\"titulos\":[\n");
        boolean first = true;
        for (SubTestEngine.Row r : s.rows) {
            if (!first) b.append(",\n");
            first = false;
            b.append("{\"n\":").append(r.idx + 1).append(",\"imdb\":\"").append(esc(r.imdb)).append("\",\"nome\":\"").append(esc(r.name)).append("\",\"tipo\":\"").append(esc(r.type))
                    .append("\",\"catalogo\":\"").append(esc(r.catalog)).append("\",\"leve\":\"").append(esc(r.light)).append("\",\"origem_legenda\":\"").append(esc(r.subOrigin))
                    .append("\",\"legendas_pt\":").append(r.ptCount).append(",\"fonte\":\"").append(esc(r.fonte)).append("\",\"leve_ms\":").append(r.lightMs).append(",\"leve_bytes\":").append(r.lightBytes);
            if (r.hashTried) b.append(",\"hash_calculado\":").append(r.hashOk).append(",\"hash_enviado\":").append(r.hashSent).append(",\"hash_fonte\":\"").append(esc(r.hashSrc))
                    .append("\",\"addon_itens\":").append(r.addonItems).append(",\"addon_campo_m\":").append(r.addonMatchField).append(",\"pt_do_hash\":").append(r.hashHitsPt)
                    .append(",\"ref_do_hash\":").append(r.hashHitsRef).append(",\"busca_sem_hash\":").append(r.plainFallback);
            if (r.light.equals("ok") && r.pathKind.length() > 0) b.append(",\"caminho\":\"").append(esc(r.pathKind)).append("\",\"caminho_ref\":\"").append(esc(r.pathRef))
                    .append("\",\"pt_embutida\":").append(r.embPt).append(",\"alinhadas_texto\":").append(r.pathAligned).append(",\"candidatas_baixadas\":").append(r.pathCands)
                    .append(",\"escolhida_posicao\":").append(r.pathRank).append(",\"deslocamento_texto_ms\":").append(r.textShiftMs)
                    .append(",\"escala_texto\":").append(String.format(Locale.ROOT, "%.6f", r.textScale)).append(",\"texto_por_partes\":").append(r.textPieced).append(",\"escolhida_alinhada\":").append(r.pathChosenAligned);
            if ("sem_legenda".equals(r.light) && r.embPt > 0) b.append(",\"pt_embutida\":").append(r.embPt);
            if (r.noticeSkips > 0) b.append(",\"fontes_aviso_saltadas\":").append(r.noticeSkips);
            if (r.addonPt != null && !r.addonPt.isEmpty()) {
                // só NOMES de addons (nunca endereços: têm chaves pessoais); todos passam por SubtitleAddons.scrub
                b.append(",\"pt_por_addon\":{");
                boolean fa = true;
                for (Map.Entry<String, Integer> e : r.addonPt.entrySet()) { if (!fa) b.append(','); fa = false; b.append('"').append(esc(addonName(e.getKey()))).append("\":").append(e.getValue()); }
                b.append("},\"addon_ms\":{");
                fa = true;
                if (r.addonMs != null) for (Map.Entry<String, String> e : r.addonMs.entrySet()) {
                    if (!fa) b.append(','); fa = false;
                    b.append('"').append(esc(addonName(e.getKey()))).append("\":");
                    if (SubTestAddons.isNum(e.getValue())) b.append(e.getValue()); else b.append('"').append(esc(e.getValue())).append('"');
                }
                b.append("},\"addon_escolhida\":\"").append(esc(addonName(r.addonChosen))).append('"');
                if (!r.addonTried.isEmpty()) b.append(",\"addon_tentada\":\"").append(esc(addonName(r.addonTried))).append("\",\"legenda_motivo\":\"").append(esc(r.subWhy)).append('"');
                if (r.subSample != null) { b.append(",\"legenda_resposta\":["); for (int q = 0; q < r.subSample.size(); q++) { if (q > 0) b.append(','); b.append('"').append(esc(r.subSample.get(q))).append('"'); } b.append(']'); }
            }
            if (r.hashTried && !r.hashOk) b.append(",\"hash_motivo\":\"").append(esc(hashReason(r.hashErr))).append("\"");
            if (r.audioDone) {
                b.append(",\"audio\":\"").append(esc(r.audio)).append("\",\"deslocamento_ms\":").append(Math.round(r.offsetMs)).append(",\"escala\":").append(String.format(Locale.ROOT, "%.5f", r.scale))
                        .append(",\"z\":").append(String.format(Locale.ROOT, "%.1f", r.z)).append(",\"janelas\":").append(r.windows).append(",\"janelas_concordam\":").append(r.winsAgree).append(",\"janelas_validas\":").append(r.winsValid)
                        .append(",\"erro_estimado_ms\":").append(Math.round(r.estErrMs)).append(",\"audio_ms\":").append(r.audioMs).append(",\"audio_bytes\":").append(r.audioBytes)
                        .append(",\"origem_resultado\":\"").append(esc(r.origem)).append("\"")
                        .append(",\"legendas_pt_total\":").append(r.subTriedOf).append(",\"legendas_testadas\":").append(r.subTried).append(",\"legenda_escolhida\":").append(r.subKept)
                        .append(",\"variante\":\"").append(esc(r.subVariant)).append("\",\"janelas_confirmacao\":").append(r.confirmWins).append(",\"rondas_corte\":").append(r.cutRounds)
                        .append(",\"janelas_fim\":").append(r.tailWins).append(",\"partes_captura\":").append(r.capParts).append(",\"suspeita\":").append(r.suspect).append(",\"rebaixada\":").append(r.demoted)
                        .append(",\"fluxo\":\"").append(esc(r.flowNote)).append("\"")
                        .append(",\"troca\":").append(r.swapped).append(",\"tempo_produto_ms\":").append(r.productMs).append(",\"regras\":\"").append(esc(r.rules)).append("\"");
                if (r.earlyMs > 0) b.append(",\"cedo_ms\":").append(r.earlyMs).append(",\"cedo_janelas\":").append(r.earlyWins).append(",\"cedo_tipo\":\"").append(esc(r.earlyKind)).append("\",\"cedo_confirmado\":").append(r.earlySame);
                if (r.srcRetries > 0) b.append(",\"fontes_tentadas_erro\":").append(r.srcRetries);
                if (!r.v5Estado.isEmpty()) b.append(",\"v5\":{\"estado\":\"").append(esc(r.v5Estado)).append("\",\"melhor\":\"").append(esc(r.v5Melhor)).append("\",\"segunda\":\"").append(esc(r.v5Segunda))
                        .append("\",\"margem\":").append(String.format(Locale.ROOT, "%.1f", r.v5Margem)).append(",\"regioes\":").append(r.v5Regioes).append(",\"grupos\":").append(r.v5Grupos)
                        .append(",\"janelas_curtas_extra\":").append(r.v5Extra).append(",\"leitura_mb\":").append(r.v5Mb).append(",\"v4_contou\":").append(r.v5V4).append("}");
                if (!r.replay.isEmpty()) b.append(",\"replay\":").append(r.replay);
                if (!r.truth.isEmpty()) b.append(",\"verdade\":").append(r.truth);
                if (s.cfg.truth) b.append(",\"verdade_ms\":").append(r.truthMs).append(",\"verdade_bytes\":").append(r.truthBytes).append(",\"verdade_janelas_lidas\":").append(r.truthWinsRead)
                        .append(",\"verdade_janelas_com_fala\":").append(r.truthWinsInfo).append(r.productRight == null ? "" : ",\"produto_certo\":" + r.productRight).append(r.truthNote.isEmpty() ? "" : ",\"verdade_nota\":\"" + esc(r.truthNote) + "\"");
                if (r.oldDone) b.append(",\"antigo\":\"").append(esc(r.oldAudio)).append("\",\"antigo_deslocamento_ms\":").append(Math.round(r.oldOffsetMs)).append(",\"antigo_ms\":").append(r.oldMs).append(",\"antigo_bytes\":").append(r.oldBytes);
            }
            if (!r.fail.isEmpty()) b.append(",\"falha\":\"").append(esc(r.fail)).append("\"");
            if (!r.note.isEmpty()) b.append(",\"nota\":\"").append(esc(r.note)).append("\"");
            b.append('}');
        }
        b.append("\n],\"lista\":[");
        for (int i = 0; i < s.titles.size(); i++) {
            SubTestEngine.Title t = s.titles.get(i);
            b.append(i == 0 ? "" : ",").append("{\"n\":").append(i + 1).append(",\"imdb\":\"").append(esc(t.imdb)).append("\",\"nome\":\"").append(esc(t.name))
                    .append("\",\"tipo\":\"").append(esc(t.type)).append("\",\"catalogo\":\"").append(esc(t.catalog)).append("\"}");
        }
        b.append("]}\n");
        return b.toString();
    }

    /** só nas repetições: ,"repete_de":"ultimo|ficheiro","repete_semente":N (a semente do teste original, igual à "semente" deste) */
    static String repeatJson(SubTestEngine.Config c) {
        if (!SubTestRepeat.isRepeat(c)) return "";
        return ",\"repete_de\":\"" + (SubTestRepeat.DE_FICHEIRO.equals(c.repeatDe) ? "ficheiro" : "ultimo") + "\",\"repete_semente\":" + c.repeatSeed;
    }

    /** nome dos ficheiros descarregados: gabiflix-teste-legendas-yyyyMMdd-HHmm + extensão */
    static String fileName(long timeMs, String ext) {
        return "gabiflix-teste-legendas-" + new java.text.SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(new java.util.Date(timeMs)) + "." + ext;
    }

    private static String cell(String s, int max) {
        String c = clean(s).replace('|', '/').replace('\t', ' ').trim();
        return c.length() > max ? c.substring(0, max - 1) + "…" : c;
    }

    private static String pad(String s, int w) {
        StringBuilder b = new StringBuilder(s);
        while (b.length() < w) b.append(' ');
        return b.toString();
    }

    /** coluna "Hash": pt = há legenda PT que casa; id = ficheiro identificado (outro idioma); calc = calculado sem casamento; não = não calculado; – = não tentado */
    static String hashCell(SubTestEngine.Row r) {
        if (!r.hashTried) return "–";
        if (!r.hashOk) return "não";
        return r.hashHitsPt > 0 ? "pt" : r.hashHitsRef > 0 ? "id" : "calc";
    }

    /** "1.ª de 4" (a 1.ª PT do addon), "3.ª de 4 BR, 2 testadas" quando outra substituiu a ativa; – sem áudio */
    static String usedCell(SubTestEngine.Row r) {
        if (!r.audioDone || r.subTriedOf <= 0) return "–";
        String k = (r.subKept + 1) + "/" + r.subTriedOf + (r.subKept > 0 ? " " + r.subVariant : "");
        return r.subTried > 0 ? k + " (+" + r.subTried + ")" : k;
    }

    /** tabela por título (uma linha por título), só com texto limpo */
    static String table(SubTestEngine.State s) {
        StringBuilder b = new StringBuilder("TABELA POR TÍTULO\n");
        b.append(pad("#", 4)).append("| ").append(pad("Nome", 34)).append("| ").append(pad("Tipo", 7)).append("| ").append(pad("Catálogo", 14)).append("| ").append(pad("Leve", 12))
                .append("| ").append(pad("Legenda", 8)).append("| ").append(pad("Hash", 8)).append("| ").append(pad("Áudio", 8)).append("| ").append(pad("Desloc.", 10)).append("| ").append(pad("Erro est.", 9))
                .append("| ").append(pad("Legenda usada", 14)).append("| ").append(pad("Tempo", 8)).append("| ").append(pad("Bytes", 10)).append("| Falha/nota\n");
        for (SubTestEngine.Row r : s.rows) {
            String off = r.audioDone && ("OK".equals(r.audio) || "FIX".equals(r.audio)) ? String.format(Locale.ROOT, "%+d ms", Math.round(r.offsetMs)) : r.audioDone && "SWAP".equals(r.audio) ? "troca" : "–";
            String err = r.estErrMs >= 0 && r.audioDone ? Math.round(r.estErrMs) + " ms" : "–";
            long ms = r.lightMs + (r.audioDone ? r.audioMs : 0);
            String why = (r.fail.isEmpty() ? "" : r.fail) + (!r.fail.isEmpty() && !r.note.isEmpty() ? "; " : "") + r.note;
            b.append(pad(String.valueOf(r.idx + 1), 4)).append("| ").append(pad(cell(label(r.name, r.type, r.videoId.isEmpty() ? r.imdb : r.videoId), 33), 34))
                    .append("| ").append(pad(cell("series".equals(r.type) ? "série" : "filme", 7), 7)).append("| ").append(pad(cell(r.catalog.isEmpty() ? "?" : r.catalog, 14), 14))
                    .append("| ").append(pad(cell(r.light, 12), 12)).append("| ").append(pad(cell(r.subOrigin, 8), 8)).append("| ").append(pad(hashCell(r), 8)).append("| ").append(pad(r.audioDone ? cell(r.audio, 8) : "–", 8))
                    .append("| ").append(pad(off, 10)).append("| ").append(pad(err, 9)).append("| ").append(pad(usedCell(r), 14)).append("| ").append(pad(secs(ms), 8)).append("| ").append(pad(bytes(r.lightBytes + (r.audioDone ? r.audioBytes : 0)), 10))
                    .append("| ").append(cell(why, 80)).append('\n');
        }
        return b.toString();
    }

    /** a lista sorteada, na ordem do teste (para reproduzir: mesma semente e mesmo catálogo dão a mesma lista) */
    static String list(SubTestEngine.State s) {
        StringBuilder b = new StringBuilder("LISTA DE TÍTULOS SORTEADOS (semente ").append(s.cfg.seed).append(")\n");
        for (int i = 0; i < s.titles.size(); i++) {
            SubTestEngine.Title t = s.titles.get(i);
            b.append(i + 1).append(" | ").append(clean(t.imdb)).append(" | ").append("series".equals(t.type) ? "série" : "filme").append(" | ").append(clean(t.catalog)).append(" | ").append(clean(t.name)).append('\n');
        }
        return b.toString();
    }

    /** ficheiro .txt completo: resumo + tabela por título (para as apps de conversa que recusam .json) */
    static String txt(SubTestEngine.State s) {
        return clean0(summary(s) + "\n" + table(s) + "\n" + list(s));
    }

    /** alguma coisa que não devia estar no resultado? (para as provas) */
    static boolean hasSecrets(String text) {
        return text != null && (Pattern.compile("(?i)https?://").matcher(text).find() || Pattern.compile("[A-Za-z0-9]{32,}").matcher(text).find()
                || Pattern.compile("(?i)(api[_-]?key|token|apikey|password)\\s*[=:]").matcher(text).find()
                || Pattern.compile("[?&][A-Za-z0-9_.\\-]+=").matcher(text).find() || Pattern.compile("(?i)manifest\\.json").matcher(text).find());
    }
}
