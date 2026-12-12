package io.github.gabrielxyz404.gabiflix;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

import io.github.gabrielxyz404.gabiflix.audiosync.*;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * MODO VERDADE, lado offline. Lê o JSON do modo verdade do teste de legendas (campos "replay" v3 e "verdade" de cada título), corre o MOTOR DE PRODUÇÃO (V5Flow: consenso +
 * árbitro, os mesmos ficheiros do produto) sobre as janelas gravadas e compara a decisão com a verdade. Nunca lê áudio: o que o motor pede ("dá-me 90 s a partir de X") é
 * servido pelas janelas gravadas.
 *
 *   Verdade resultados.json [--pool produto|extra:K|so:K]... [--tol-ms 1000] [--min-frac 0.25] [--subst-ms 30000] [--detalhe saida.tsv] [--exigir minimo_certos] [--verdade-gravada]
 *
 * Políticas de janelas (--pool, pode repetir-se; por omissão produto):
 *   produto   só as janelas que o produto leu ('p'): é o que o motor atual faria, igual ao que correu no telemóvel;
 *   extra:K   as do produto mais as primeiras K janelas da verdade ('v', em ordem de espalhamento: qualquer prefixo cobre o filme);
 *   so:K      só as primeiras K janelas da verdade (sem as do produto).
 * A política produto é EXATA: só serve a janela gravada pelo produto com o mesmo início e duração (±2 s); o que o produto não leu fica "sem janela" (captura falhada), nunca se aproxima.
 * Nas outras políticas: 1) a janela gravada com o mesmo início e duração (±2 s); 2) senão a mais perto (até --subst-ms de diferença no início) com pelo menos --min-frac da
 * duração pedida (as da verdade têm 20-30 s e o produto pede 90 s: é uma aproximação, contada e mostrada); 3) senão "não ouvi" (captura falhada, como no produto).
 *
 * A VERDADE usada é, por omissão, a do oráculo ATUAL (reclassificada sobre as janelas 'v' gravadas, como o modo reclass); --verdade-gravada usa a classe, k e d gravadas no JSON.
 * Resultado por título, só para os que têm verdade na legenda escolhida (bate / bate_trocos):
 *   certo_aplica  corrigiu e a correção cai a menos de --tol-ms da verdade;   certo_deixa  deixou como estava e a legenda já estava certa;
 *   perdido       não corrigiu mas a legenda precisava;                      ERRADO       corrigiu para o sítio errado, ou mexeu numa legenda que já estava certa.
 * "SD certos" = certo_aplica + certo_deixa. Só imprime AGREGADOS (os dados do utilizador são privados); --detalhe grava uma linha por título sem nomes.
 */
public class Verdade {
    static final class Opts {
        List<String> pools = new ArrayList<>();
        double tolMs = 1000, minFrac = 0.25;
        long substMs = 30_000;
        String detalhe;
        int exigir = -1;
        /** --verdade-gravada: usa a classe/k/d gravadas no JSON (o oráculo do dia da corrida); por omissão reclassifica com o oráculo ATUAL */
        boolean gravada;
        String file;
    }

    /** a verdade de uma legenda: troços (t0, t1 no tempo do vídeo, k, d) com v = k*s + d */
    static final class Truth {
        String cls;
        double[][] runs;   // {t0, t1, k, d}
        boolean has() { return runs != null && runs.length > 0; }
        double map(double s) {
            if (runs.length == 1) return runs[0][2] * s + runs[0][3];
            int best = -1;
            double bd = Double.MAX_VALUE;
            for (int i = 0; i < runs.length; i++) {
                double m = runs[i][2] * s + runs[i][3];
                double dist = m < runs[i][0] ? runs[i][0] - m : m > runs[i][1] ? m - runs[i][1] : 0;
                if (dist < bd) { bd = dist; best = i; }
            }
            if (bd > 0) {
                double m = runs[best][2] * s + runs[best][3];
                boolean ends = (best == 0 && m < runs[best][0]) || (best == runs.length - 1 && m > runs[best][1]);
                return ends ? m : Double.NaN;
            }
            return runs[best][2] * s + runs[best][3];
        }
    }

    static Truth truthOf(JSONObject legendas, String id) {
        JSONObject j = legendas == null ? null : legendas.optJSONObject(id);
        Truth t = new Truth();
        if (j == null) return t;
        t.cls = j.optString("classe", "");
        if (!t.cls.equals("bate") && !t.cls.equals("bate_trocos")) return t;
        JSONArray tr = j.optJSONArray("trocos");
        if (tr != null && tr.length() > 1) {
            t.runs = new double[tr.length()][];
            for (int i = 0; i < tr.length(); i++) {
                JSONObject r = tr.optJSONObject(i);
                t.runs[i] = new double[]{r.optDouble("t0", 0), r.optDouble("t1", 0), r.optDouble("k", 1), r.optDouble("d", 0)};
            }
        } else t.runs = new double[][]{{Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, j.optDouble("k", 1), j.optDouble("d", 0)}};
        return t;
    }

    /** o conjunto de janelas de uma política */
    static Window[] pool(SubTestReplay.Data d, String pol) {
        ArrayList<Window> l = new ArrayList<>();
        int k = pol.contains(":") ? Integer.parseInt(pol.substring(pol.indexOf(':') + 1)) : 0;
        String kind = pol.contains(":") ? pol.substring(0, pol.indexOf(':')) : pol;
        int nv = 0;
        for (int i = 0; i < d.windows.length; i++) {
            char s = i < d.winSrc.length ? d.winSrc[i] : 'p';
            if (s == 'p') { if (!kind.equals("so")) l.add(d.windows[i]); }
            else if (nv++ < k && (kind.equals("extra") || kind.equals("so"))) l.add(d.windows[i]);
        }
        return l.toArray(new Window[0]);
    }

    static final class Counters { int exact, subst, none; }

    static V5Flow.Grab grab(Window[] ws, Opts o, Counters c, boolean exactOnly) {
        return (st, ln) -> {
            Window best = null;
            for (Window w : ws) if (Math.abs(w.startMs - st) <= 2000 && Math.abs(w.durationMs() - ln) <= 2000 && (best == null || Math.abs(w.startMs - st) < Math.abs(best.startMs - st))) best = w;
            if (best != null) { c.exact++; return best; }
            if (exactOnly) { c.none++; return null; }   // 'produto': EXATO, nunca uma janela parecida (o que o produto não leu, não foi ouvido)
            for (Window w : ws) {
                if (w.durationMs() < o.minFrac * ln || Math.abs(w.startMs - st) > o.substMs) continue;
                if (best == null || Math.abs(w.startMs - st) < Math.abs(best.startMs - st)) best = w;
            }
            if (best != null) { c.subst++; return best; }
            c.none++;
            return null;
        };
    }

    static final class Res {
        String outcome = "sem_verdade", chosen = "-", dec = "-";
        double err = Double.NaN;
        int windows, exact, subst, none;
    }

    static Res one(JSONObject t, SubTestReplay.Data d, Window[] ws, Opts o, boolean exactOnly, Map<String, Truth> fresh) throws Exception {
        Res r = new Res();
        JSONObject vd = t.optJSONObject("verdade");
        JSONObject leg = vd == null ? null : vd.optJSONObject("legendas");
        ArrayList<V5Flow.SubIn> subs = new ArrayList<>();
        ArrayList<String> ids = new ArrayList<>();
        subs.add(new V5Flow.SubIn("p0", d.chosen, true, PtVariant.UNKNOWN)); ids.add("p0");
        for (CandidateScan.Cand c : d.others) { subs.add(new V5Flow.SubIn("p" + c.id, c.cues, true, c.variant, 0)); ids.add("p" + c.id); }
        for (int i = 0; i < d.refs.size(); i++) {
            SubTestReplay.Meta mt = d.metas.get("r" + i);
            if (mt != null && !mt.product) continue;   // v4: as referências a mais (só para a verdade) não entram no consenso do produto
            subs.add(new V5Flow.SubIn("r" + i, d.refs.get(i), false, 0)); ids.add("r" + i);
        }
        Counters cn = new Counters();
        V5Flow.Out out = V5Flow.run(subs.toArray(new V5Flow.SubIn[0]), 0, d.durMs, d.posMs, 90_000L, grab(ws, o, cn, exactOnly), new AudioAligner.Params(), new Arbiter.Params(), new Consensus.Params(), d.posMs);
        r.windows = out.windows; r.exact = cn.exact; r.subst = cn.subst; r.none = cn.none;
        int pick = out.chosen < 0 ? 0 : out.chosen;
        r.chosen = ids.get(pick);
        r.dec = out.noGroup ? "sem_grupo" : out.dec.kind == Decision.FIX ? "corrige" : out.dec.kind == Decision.OK ? "certa" : "recusa";
        Truth tr = fresh != null ? fresh.getOrDefault(r.chosen, new Truth()) : truthOf(leg, r.chosen);
        if (!tr.has()) return r;
        boolean fix = out.dec.kind == Decision.FIX && out.xform != null;
        double worst = 0;
        int probes = 0;
        for (int q = 1; q <= 9; q++) {
            double film = d.durMs * q / 10.0;
            // o tempo da legenda cuja verdade cai neste ponto do filme (inverte o troço mais próximo)
            double s = film;
            for (int it = 0; it < 3; it++) { double m = tr.map(s); if (Double.isNaN(m)) { s = Double.NaN; break; } s += film - m; }
            if (Double.isNaN(s)) continue;
            double truthT = tr.map(s);
            if (Double.isNaN(truthT)) continue;
            double applied = fix ? out.xform.map(s) : s;
            worst = Math.max(worst, Math.abs(applied - truthT));
            probes++;
        }
        if (probes < 3) return r;
        r.err = worst;
        boolean right = worst <= o.tolMs;
        // "já estava certa" = a verdade a menos de tolMs sem correção em todo o filme (o teste anterior com fix=false)
        r.outcome = fix ? (right ? "certo_aplica" : "ERRADO") : (right ? "certo_deixa" : "perdido");
        return r;
    }

    /** a verdade do oráculo ATUAL, por legenda, sobre as janelas da verdade ('v') gravadas no replay (uma vez por título) */
    static Map<String, Truth> freshTruth(Map<Integer, Map<String, Truth>> cache, int idx, SubTestReplay.Data d) {
        Map<String, Truth> m = cache.get(idx);
        if (m != null) return m;
        ArrayList<Window> tw = new ArrayList<>();
        for (int w = 0; w < d.windows.length; w++) if (w < d.winSrc.length && d.winSrc[w] == 'v') tw.add(d.windows[w]);
        LinkedHashMap<String, SubTestTruth.Verdict> vs = new LinkedHashMap<>();
        SubTestTruth.Params P = new SubTestTruth.Params();
        Window[] twa = tw.toArray(new Window[0]);
        if (twa.length > 0) {
            vs.put("p0", SubTestTruth.analyze(twa, d.chosen, d.durMs, P));
            for (CandidateScan.Cand c : d.others) vs.put("p" + c.id, SubTestTruth.analyze(twa, c.cues, d.durMs, P));
            for (int r = 0; r < d.refs.size(); r++) vs.put("r" + r, SubTestTruth.analyze(twa, d.refs.get(r), d.durMs, P));
            for (SubTestReplay.Emb e : d.embs) vs.put(e.meta.id, SubTestTruth.analyze(twa, e.cues, d.durMs, P));
            SubTestTruth.classifyTitle(vs);
        }
        m = new HashMap<>();
        for (Map.Entry<String, SubTestTruth.Verdict> e : vs.entrySet()) {
            SubTestTruth.Verdict v = e.getValue();
            Truth t = new Truth();
            t.cls = v.cls;
            if (v.hasTruth() && !v.runs.isEmpty()) {
                if (v.runs.size() == 1) t.runs = new double[][]{{Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, v.runs.get(0).k, v.runs.get(0).d}};
                else {
                    t.runs = new double[v.runs.size()][];
                    for (int i = 0; i < t.runs.length; i++) { SubTestTruth.Run r = v.runs.get(i); t.runs[i] = new double[]{r.tLo, r.tHi, r.k, r.d}; }
                }
            }
            m.put(e.getKey(), t);
        }
        cache.put(idx, m);
        return m;
    }

    public static int run(String json, Opts o, PrintStream out, StringBuilder detail) throws Exception {
        JSONObject root = new JSONObject(json);
        JSONArray ts = root.optJSONArray("titulos");
        if (o.pools.isEmpty()) o.pools.add("produto");
        int minOk = Integer.MAX_VALUE;
        HashMap<Integer, Map<String, Truth>> cache = new HashMap<>();
        out.println("MODO VERDADE offline: motor de producao (V5Flow) sobre as janelas gravadas; tolerancia " + (long) o.tolMs + " ms; verdade: "
                + (o.gravada ? "a GRAVADA no JSON (--verdade-gravada)" : "reclassificada com o oraculo atual (SubTestTruth) sobre as janelas 'v' gravadas"));
        for (String pol : o.pools) {
            int n = 0, withReplay = 0, noTruth = 0;
            int[] cnt = new int[5];
            ArrayList<Double> errs = new ArrayList<>();
            long wins = 0, exact = 0, subst = 0, none = 0;
            String[] names = {"certo_aplica", "certo_deixa", "perdido", "ERRADO", "sem_verdade"};
            for (int i = 0; ts != null && i < ts.length(); i++) {
                JSONObject t = ts.optJSONObject(i);
                if (t == null) continue;
                n++;
                JSONObject rp = t.optJSONObject("replay");
                if (rp == null) continue;
                SubTestReplay.Data d = SubTestReplay.parse(rp);
                if (d.version < 3) continue;
                withReplay++;
                Res r = one(t, d, pool(d, pol), o, pol.equals("produto"), o.gravada ? null : freshTruth(cache, i, d));
                int k = Arrays.asList(names).indexOf(r.outcome);
                cnt[k]++;
                if (k == 4) noTruth++;
                if (!Double.isNaN(r.err) && r.dec.equals("corrige")) errs.add(r.err);
                wins += r.windows; exact += r.exact; subst += r.subst; none += r.none;
                if (detail != null) detail.append(String.format(Locale.ROOT, "%s\t%d\t%s\t%s\t%s\t%s\t%d\t%d\t%d\t%d%n", pol, t.optInt("n"), t.optString("audio", "?"), r.dec, r.chosen, r.outcome, r.windows, r.exact, r.subst, r.none));
            }
            Collections.sort(errs);
            int withTruth = cnt[0] + cnt[1] + cnt[2] + cnt[3];
            out.println(String.format(Locale.ROOT, "[%s] titulos=%d com_replay_v3=%d com_verdade=%d sem_verdade=%d", pol, n, withReplay, withTruth, cnt[4]));
            out.println(String.format(Locale.ROOT, "  SD certos=%d de %d (certo_aplica=%d, certo_deixa=%d); perdidos=%d; ERRADOS=%d", cnt[0] + cnt[1], withTruth, cnt[0], cnt[1], cnt[2], cnt[3]));
            if (!errs.isEmpty()) out.println(String.format(Locale.ROOT, "  erro das correcoes aplicadas (pior de 9 pontos): mediana %.0f ms, p90 %.0f ms, max %.0f ms", errs.get(errs.size() / 2), errs.get((int) (errs.size() * 0.9)), errs.get(errs.size() - 1)));
            out.println(String.format(Locale.ROOT, "  janelas lidas pelo motor=%d; pedidos servidos: exactos=%d, aproximados=%d, sem janela=%d", wins, exact, subst, none));
            minOk = Math.min(minOk, cnt[0] + cnt[1]);
        }
        return minOk == Integer.MAX_VALUE ? 0 : minOk;
    }

    /**
     * reclass: reclassifica a VERDADE de um JSON já gravado, sem reler áudio: usa as janelas da verdade ('v') do replay v3 (quantizadas em 4 níveis, como gravadas) e as legendas
     * gravadas, e corre o oráculo atual (SubTestTruth) em cada legenda, cada uma pela SUA transformação. Imprime só agregados: classe gravada -> classe nova, por legenda e por título.
     * Nota: as janelas gravadas são quantizadas, por isso pode haver pequenas diferenças face ao que o telefone calculou com as máscaras originais.
     */
    static void reclass(String json, PrintStream out, StringBuilder detail) throws Exception {
        JSONObject root = new JSONObject(json);
        JSONArray ts = root.optJSONArray("titulos");
        TreeMap<String, Integer> sub = new TreeMap<>(), tit = new TreeMap<>();
        TreeMap<String, Integer> newSub = new TreeMap<>(), newTit = new TreeMap<>(), oldSub = new TreeMap<>(), oldTit = new TreeMap<>();
        TreeMap<String, Integer> byKind = new TreeMap<>(), firstCls = new TreeMap<>();
        int ptOkButFirstNot = 0, withFirst = 0;
        int n = 0, used = 0, skipped = 0;
        SubTestTruth.Params P = new SubTestTruth.Params();
        for (int i = 0; ts != null && i < ts.length(); i++) {
            JSONObject t = ts.optJSONObject(i);
            if (t == null) continue;
            n++;
            JSONObject rp = t.optJSONObject("replay"), vd = t.optJSONObject("verdade");
            if (rp == null || vd == null) { skipped++; continue; }
            SubTestReplay.Data d = SubTestReplay.parse(rp);
            ArrayList<Window> tw = new ArrayList<>();
            for (int w = 0; w < d.windows.length; w++) if (w < d.winSrc.length && d.winSrc[w] == 'v') tw.add(d.windows[w]);
            if (tw.isEmpty()) { skipped++; continue; }
            used++;
            LinkedHashMap<String, SubTestTruth.Verdict> vs = new LinkedHashMap<>();
            Window[] twa = tw.toArray(new Window[0]);
            vs.put("p0", SubTestTruth.analyze(twa, d.chosen, d.durMs, P));
            for (CandidateScan.Cand c : d.others) vs.put("p" + c.id, SubTestTruth.analyze(twa, c.cues, d.durMs, P));
            for (int r = 0; r < d.refs.size(); r++) vs.put("r" + r, SubTestTruth.analyze(twa, d.refs.get(r), d.durMs, P));
            for (SubTestReplay.Emb e : d.embs) vs.put(e.meta.id, SubTestTruth.analyze(twa, e.cues, d.durMs, P));
            String best = SubTestTruth.classifyTitle(vs);
            JSONObject leg = vd.optJSONObject("legendas");
            for (Map.Entry<String, SubTestTruth.Verdict> e : vs.entrySet()) {
                JSONObject old = leg == null ? null : leg.optJSONObject(e.getKey());
                String oc = old == null ? "?" : old.optString("classe", "?"), nc = e.getValue().cls;
                sub.merge(oc + " -> " + nc, 1, Integer::sum);
                oldSub.merge(oc, 1, Integer::sum); newSub.merge(nc, 1, Integer::sum);
            }
            for (Map.Entry<String, SubTestTruth.Verdict> e : vs.entrySet()) {
                String id = e.getKey();
                String kind = id.startsWith("p") ? "PT" : id.startsWith("r") ? "referencia" : "embutida";
                SubTestReplay.Meta mt = d.metas.get(id);
                if (kind.equals("embutida") && mt != null && mt.lang.toLowerCase(Locale.ROOT).startsWith("p")) kind = "embutida_PT";
                byKind.merge(kind + ": " + e.getValue().cls, 1, Integer::sum);
            }
            if (!d.choice.first.isEmpty() && vs.containsKey(d.choice.first)) {   // a escolha ao play: a que o produto mostrou primeiro
                withFirst++;
                SubTestTruth.Verdict fv = vs.get(d.choice.first);
                firstCls.merge(fv.cls, 1, Integer::sum);
                boolean anyPt = false;
                for (Map.Entry<String, SubTestTruth.Verdict> e : vs.entrySet()) if (e.getKey().startsWith("p") && e.getValue().hasTruth()) anyPt = true;
                if (anyPt && !fv.hasTruth()) ptOkButFirstNot++;
            }
            JSONObject ot = vd.optJSONObject("titulo");
            String oc = ot == null ? "?" : ot.optString("classe", "?"), nc = best == null ? "inconclusivo" : vs.get(best).cls;
            tit.merge(oc + " -> " + nc, 1, Integer::sum);
            oldTit.merge(oc, 1, Integer::sum); newTit.merge(nc, 1, Integer::sum);
            if (detail != null) detail.append(String.format(Locale.ROOT, "%d\t%s\t%s\t%d\t%d\t%.0f\t%.2f%n", t.optInt("n"), oc, nc, vs.get("p0").used, vs.get("p0").info, vs.get("p0").margin, vs.get("p0").fracOk));
        }
        out.println(String.format(Locale.ROOT, "RECLASSIFICAR (sem reler audio): titulos=%d reclassificados=%d sem_janelas_v3=%d", n, used, skipped));
        out.println("  por titulo, gravado: " + oldTit + "  ->  agora: " + newTit);
        out.println("  por legenda, gravado: " + oldSub + "  ->  agora: " + newSub);
        out.println("  por tipo de candidata (agora): " + byKind);
        if (withFirst > 0) out.println("  escolha ao play (a primeira mostrada pelo produto): titulos=" + withFirst + " classe da primeira=" + firstCls + "; ha PT que bate mas a primeira nao bate=" + ptOkButFirstNot);
        out.println("  transicoes por titulo: " + tit);
        out.println("  transicoes por legenda: " + sub);
    }

    public static void main(String[] a) throws Exception {
        if (a.length >= 2 && a[0].equals("reclass")) {
            StringBuilder det = a.length >= 4 && a[2].equals("--detalhe") ? new StringBuilder("n\tgravado\tagora\tconcordam_p0\tinformativas_p0\tmargem_p0\tfrac_ok_p0\n") : null;
            reclass(new String(Files.readAllBytes(Paths.get(a[1])), StandardCharsets.UTF_8), System.out, det);
            if (det != null) Files.write(Paths.get(a[3]), det.toString().getBytes(StandardCharsets.UTF_8));
            return;
        }
        Opts o = new Opts();
        for (int i = 0; i < a.length; i++) {
            switch (a[i]) {
                case "--pool": o.pools.add(a[++i]); break;
                case "--tol-ms": o.tolMs = Double.parseDouble(a[++i]); break;
                case "--min-frac": o.minFrac = Double.parseDouble(a[++i]); break;
                case "--subst-ms": o.substMs = Long.parseLong(a[++i]); break;
                case "--detalhe": o.detalhe = a[++i]; break;
                case "--verdade-gravada": o.gravada = true; break;
                case "--exigir": o.exigir = Integer.parseInt(a[++i]); break;
                default: o.file = a[i];
            }
        }
        if (o.file == null) { System.err.println("uso: Verdade resultados.json [--pool produto|extra:K|so:K]... [--tol-ms N] [--min-frac F] [--subst-ms N] [--detalhe f.tsv] [--exigir N] [--verdade-gravada]"); System.exit(2); }
        StringBuilder det = o.detalhe == null ? null : new StringBuilder("politica\tn\tgravado\tmotor\tlegenda\tresultado\tjanelas\texactas\taproximadas\tsem_janela\n");
        int ok = run(new String(Files.readAllBytes(Paths.get(o.file)), StandardCharsets.UTF_8), o, System.out, det);
        if (det != null) Files.write(Paths.get(o.detalhe), det.toString().getBytes(StandardCharsets.UTF_8));
        if (o.exigir >= 0 && ok < o.exigir) { System.err.println("FALHOU: SD certos " + ok + " < " + o.exigir); System.exit(1); }
    }
}
