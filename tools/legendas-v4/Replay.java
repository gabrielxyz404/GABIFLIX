package io.github.gabrielxyz404.gabiflix;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

import io.github.gabrielxyz404.gabiflix.audiosync.*;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Repetição offline do teste de legendas (M2): lê o .json descarregado do teste (campo "replay" de cada título: janelas de fala quantizadas + falas da legenda) e
 * volta a correr a análise do motor (AudioSyncSession.analyzeNear, os mesmos parâmetros do player) SEM áudio nem rede. Compara com o que o teste gravou
 * (campos "audio", "deslocamento_ms", "escala"). É o gancho para provar qualquer mudança de algoritmo em títulos reais.
 *
 *   Replay resultados.json            repete todos os títulos com "replay" e imprime uma linha por título e o resumo
 *   Replay --selftest saida.json      gera um resultados.json sintético no mesmo formato (para a prova no CI) e repete-o
 *
 * Variantes do motor: o ponto onde o motor se muda é {@link #params()} (e a chamada a analyzeNear): altera-se aqui e compara-se com a coluna "gravado".
 */
public class Replay {
    static final long WIN_MS = 90_000L, POS_MS = 60_000L, GAP_MS = 300_000L;

    static AudioAligner.Params params() { return new AudioAligner.Params(); }

    static String run(String json, StringBuilder out) throws Exception {
        JSONObject root = new JSONObject(json);
        JSONArray ts = root.optJSONArray("titulos");
        int n = 0, withRep = 0, sameClass = 0, bothAccepted = 0, bothDiffOk = 0;
        ArrayList<Double> diffs = new ArrayList<>();
        for (int i = 0; ts != null && i < ts.length(); i++) {
            JSONObject t = ts.optJSONObject(i);
            if (t == null) continue;
            n++;
            JSONObject rp = t.optJSONObject("replay");
            if (rp == null) continue;
            withRep++;
            SubTestReplay.Data d = SubTestReplay.parse(rp);
            final Window[] ws = d.windows;
            Result r = AudioSyncSession.analyzeNear(d.chosen, d.durMs, WIN_MS, d.posMs, GAP_MS, (st, ln, k, tot) -> SubTestReplay.nearest(ws, st, ln, 0), params(), () -> false, null, false, null, new AudioSyncSession.NearStats());
            String rec = t.optString("audio", "?");
            boolean recAcc = rec.equals("OK") || rec.equals("FIX");
            boolean repAcc = r != null && r.accepted;
            double recOff = t.optLong("deslocamento_ms"), repOff = r == null ? 0 : r.offsetMs;
            // o gravado inclui o que o fluxo v3 fez depois (outras legendas, janela extra): só a etapa 1 é comparável, por isso a comparação é por classe e deslocamento quando ambos aceitam
            if (recAcc == repAcc) sameClass++;
            if (recAcc && repAcc) { bothAccepted++; double df = Math.abs(recOff - repOff); diffs.add(df); if (df <= 100) bothDiffOk++; }
            out.append(String.format(Locale.ROOT, "%3d %-30s gravado=%-8s %+7.0f ms | repetido=%-6s %+7.0f ms z=%.1f janelas=%d%n", t.optInt("n"), cut(t.optString("nome"), 30), rec, recOff,
                    r == null ? "ERRO" : r.accepted ? (r.inSync ? "certa" : "corrige") : "recusa", repOff, r == null ? 0 : r.z, ws.length));
        }
        out.append(String.format(Locale.ROOT, "RESUMO titulos=%d com_replay=%d mesma_classe=%d ambos_aceitam=%d dentro_de_100ms=%d%n", n, withRep, sameClass, bothAccepted, bothDiffOk));
        return withRep == 0 ? "sem dados" : (sameClass == withRep ? "igual" : "diferente");
    }

    static String cut(String s, int m) { return s.length() <= m ? s : s.substring(0, m - 1) + "…"; }

    // ---------------------------------------------------------------- selftest: dados sintéticos no mesmo formato do .json do teste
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
        Arrays.fill(p, 0.02f);
        for (Cue c : truth) {
            long a = Math.round(c.startMs + 250), b = Math.round(c.speechEnd(true) + 250);
            for (long x = Math.max(a, st); x < Math.min(b, st + len); x += 10) p[(int) ((x - st) / 10)] = 0.92f;
        }
        float v = 0;
        for (int i = 0; i < p.length; i++) { v = 0.9f * v + (float) (r.nextGaussian() * 0.01); p[i] = Math.max(0, Math.min(1, p[i] + v)); }
        return new Window(st, p);
    }

    static String selftestJson() throws Exception {
        StringBuilder b = new StringBuilder("{\"versao\":1,\"titulos\":[\n");
        double[] shifts = {0, 3000, -7500, 12000};
        for (int k = 0; k < shifts.length; k++) {
            Cue[] truth = gen(k + 1);
            Cue[] sub = new Cue[truth.length];
            for (int i = 0; i < truth.length; i++) sub[i] = new Cue(Math.round(truth[i].startMs - shifts[k]), Math.round(truth[i].endMs - shifts[k]), truth[i].chars, true);
            Random r = new Random(50 + k);
            ArrayList<Window> heard = new ArrayList<>();
            Result live = AudioSyncSession.analyzeNear(sub, DUR, WIN_MS, POS_MS, GAP_MS, (st, ln, i, tot) -> { Window w = win(truth, st, ln, r); heard.add(w); return w; }, params(), () -> false, null, false, null, new AudioSyncSession.NearStats());
            String rp = SubTestReplay.build(DUR, POS_MS, heard.toArray(new Window[0]), sub, null);
            b.append(k == 0 ? "" : ",\n").append("{\"n\":").append(k + 1).append(",\"nome\":\"Sintetico ").append(k + 1).append("\",\"audio\":\"").append(live == null || !live.accepted ? "REFUSED" : live.inSync ? "OK" : "FIX")
                    .append("\",\"deslocamento_ms\":").append(live == null ? 0 : Math.round(live.offsetMs)).append(",\"replay\":").append(rp).append('}');
        }
        return b.append("\n]}\n").toString();
    }

    // ---------------------------------------------------------------- fluxo completo (o que o player faz): analyzeNear + NearFlow.finish com as outras legendas
    static final class Serve {
        final Window[] rec; final long len; final ArrayList<Window> heard = new ArrayList<>(); final HashSet<Integer> used = new HashSet<>();
        int fails;
        Serve(Window[] rec, long len) { this.rec = rec; this.len = len; }
        /** a janela gravada que começa onde se pede (tolerância 0, como a repetição da etapa 1); null = o teste não a ouviu (conta como captura falhada) */
        Window get(long st, long ln) {
            for (int i = 0; i < rec.length; i++) {
                if (used.contains(i) || rec[i].startMs != st || Math.abs(rec[i].durationMs() - ln) > 2000) continue;
                used.add(i); heard.add(rec[i]); return rec[i];
            }
            fails++;
            return null;
        }
    }

    static String kind(Decision d) { return d == null ? "ERR" : d.kind == Decision.OK ? "OK" : d.kind == Decision.FIX ? "FIX" : "REF"; }

    /** campo opcional de NearStats/Result/Out por reflexão (a ferramenta compila contra o motor de antes e o de depois) */
    static String opt(Object o, String f) {
        try { java.lang.reflect.Field x = o.getClass().getField(f); Object v = x.get(o); return v == null ? "" : String.valueOf(v); } catch (Throwable t) { return ""; }
    }

    /**
     * Uma linha TSV por título com replay: n, classe gravada, classe do fluxo completo (OK/FIX/REF/ERR; SWAP = outra legenda escolhida), janelas ouvidas, janelas à data do resultado cedo (0 = não houve),
     * decisão cedo, auditoria igual?, id da alternativa, deslocamento (ms), escala, erro estimado, suspeita, rebaixada, janelas pedidas que o teste não tinha, flags do motor (futil, banda), inícios das janelas (min), nota.
     */
    static void fluxo(String json, java.io.PrintStream out, Set<Integer> only) throws Exception {
        JSONObject root = new JSONObject(json);
        JSONArray ts = root.optJSONArray("titulos");
        out.println("n\tgravado\tclasse\tjanelas\tcedo_n\tcedo\tcedo_igual\talt\tdesloc_ms\tescala\terr_ms\tsuspeita\trebaixada\tfalhadas\tfutil\tbanda\tinicios_min\tnota");
        for (int i = 0; ts != null && i < ts.length(); i++) {
            JSONObject t = ts.optJSONObject(i);
            JSONObject rp = t == null ? null : t.optJSONObject("replay");
            if (rp == null) continue;
            int n = t.optInt("n");
            if (!only.isEmpty() && !only.contains(n)) continue;
            SubTestReplay.Data d = SubTestReplay.parse(rp);
            AudioAligner.Params P = params();
            P.posMs = d.posMs;
            variant(P, t);
            Serve sv = new Serve(d.windows, WIN_MS);
            AudioSyncSession.NearStats ns = new AudioSyncSession.NearStats();
            Window[][] used = new Window[1][];
            final Decision[] early = new Decision[1];
            final int[] earlyN = {0};
            Result r;
            try {
                r = AudioSyncSession.analyzeNear(d.chosen, d.durMs, WIN_MS, d.posMs, GAP_MS, (st, ln, k, tot) -> sv.get(st, ln), P, () -> false, null, false,
                        (er, nn, two) -> { Decision dd = Decision.early(er, d.posMs, 0, P, two); if (dd != null && early[0] == null) { early[0] = dd; earlyN[0] = nn; } }, used, ns);
            } catch (Throwable e) { out.println(n + "\t" + t.optString("audio") + "\tEXC\t0\t0\t\t\t-1\t0\t1\t0\t\t\t0\t\t\t\t" + e); continue; }
            if (r == null) { out.println(n + "\t" + t.optString("audio") + "\tERR\t" + sv.heard.size() + "\t0\t\t\t-1\t0\t1\t0\t\t\t" + sv.fails + "\t" + opt(ns, "futile") + "\t\t" + starts(sv.heard) + "\tsem 2 janelas"); continue; }
            NearFlow.Out nf = NearFlow.finish(d.chosen, r, d.durMs, d.posMs, 0, P, sv.heard.toArray(new Window[0]), d.others, WIN_MS, 3L * GAP_MS + WIN_MS, (st, ln) -> sv.get(st, ln), () -> false);
            Decision fin = nf.altId >= 0 ? nf.dec : nf.dec;
            String cls = nf.altId >= 0 ? "SWAP" : kind(nf.dec);
            String same = early[0] == null ? "" : String.valueOf(nf.altId < 0 && Decision.same(early[0], nf.dec));
            double off = fin.kind == Decision.FIX ? fin.targetDelay : 0;
            if (System.getProperty("dbg") != null) System.err.println("#" + n + " raw=" + Math.round(r.rawOffsetMs) + " ms, banda=" + opt(r, "bandAccepted") + " largura=" + opt(r, "bandSpanMs") + " janelas=" + opt(r, "bandWins") + " alvo=" + fin.targetDelay);
            out.println(n + "\t" + t.optString("audio") + "\t" + cls + "\t" + sv.heard.size() + "\t" + earlyN[0] + "\t" + (early[0] == null ? "" : kind(early[0])) + "\t" + same + "\t" + nf.altId + "\t"
                    + String.format(Locale.ROOT, "%.0f", off) + "\t" + String.format(Locale.ROOT, "%.5f", fin.scale) + "\t" + String.format(Locale.ROOT, "%.0f", fin.estErrMs) + "\t" + (nf.altId >= 0 ? nf.activeDec.suspect : fin.suspect) + "\t" + nf.demoted
                    + "\t" + sv.fails + "\t" + opt(ns, "futile") + "\t" + opt(r, "bandAccepted") + "\t" + starts(sv.heard) + "\t" + (r.accepted ? "" : r.reason.trim()) + (nf.note.isEmpty() ? "" : " | " + nf.note));
            out.flush();
        }
    }

    /**
     * Interruptores do passo 3 por -Doff=banda,futil,e1,x1off,x1lit,n1 (x1lit = a etapa 2 nunca corre; sem isso corre se a etapa 1 mostra estrutura por provar) (para medir cada regra à parte). X1 aplica-se pelo caminho gravado do título (referência embutida e quantas PT o texto validou).
     * Os campos só existem no motor de depois: por reflexão, para a ferramenta compilar também contra o de antes.
     */
    static void variant(AudioAligner.Params P, JSONObject t) {
        String off = System.getProperty("off", "");
        set(P, "band", !off.contains("banda"));
        set(P, "futileStop", !off.contains("futil"));
        set(P, "farConfirm", !off.contains("n1"));
        if (off.contains("e1")) setInt(P, "farFailMax", 0);
        boolean emb = "embutida".equals(t.optString("caminho_ref")), x1 = !off.contains("x1off");
        int al = t.optInt("alinhadas_texto");
        boolean skip = x1 && emb && (al == 0 || System.getProperty("x1a") != null);   // (b) por omissão; (a) só com -Dx1a (desligado no produto: PathPolicy.VALIDATED_SKIPS_FAR)
        if (skip) { set(P, "farWindows", false); set(P, "farIfStructure", !off.contains("x1lit")); }   // referência embutida: validada por texto (a) ou nenhuma PT validada (b): sem etapa 2 (PathPolicy)
    }

    static void set(Object o, String f, boolean v) { try { o.getClass().getField(f).setBoolean(o, v); } catch (Throwable ignored) {} }
    static void setInt(Object o, String f, int v) { try { o.getClass().getField(f).setInt(o, v); } catch (Throwable ignored) {} }

    static String starts(List<Window> l) {
        StringBuilder b = new StringBuilder();
        for (Window w : l) b.append(b.length() == 0 ? "" : ",").append(w.startMs / 60000);
        return b.toString();
    }

    public static void main(String[] a) throws Exception {
        if (a.length >= 2 && a[0].equals("--fluxo")) {
            Set<Integer> only = new HashSet<>();
            if (a.length > 2) for (String x : a[2].split(",")) only.add(Integer.parseInt(x));
            fluxo(new String(Files.readAllBytes(Paths.get(a[1])), StandardCharsets.UTF_8), System.out, only);
            return;
        }
        String json;
        if (a.length >= 2 && a[0].equals("--selftest")) {
            json = selftestJson();
            Files.write(Paths.get(a[1]), json.getBytes(StandardCharsets.UTF_8));
            System.out.println("resultados sintéticos: " + json.length() + " caracteres");
        } else json = new String(Files.readAllBytes(Paths.get(a[0])), StandardCharsets.UTF_8);
        StringBuilder out = new StringBuilder();
        String verdict = run(json, out);
        System.out.print(out);
        if (a.length >= 1 && a[0].equals("--selftest") && !verdict.equals("igual")) { System.out.println("FALHOU: a repetição não deu a mesma decisão"); System.exit(1); }
    }
}
