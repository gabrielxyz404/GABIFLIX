package io.github.gabrielxyz404.gabiflix;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

import io.github.gabrielxyz404.gabiflix.audiosync.*;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Legendas v5 / F2: repetição offline do consenso + arbitragem sobre os títulos REAIS do teste de legendas (campo "replay": janelas de áudio quantizadas e as legendas PT:
 * a usada e as outras). Sem referências noutro idioma (o teste não as gravou): o consenso só relaciona as PT. Só imprime AGREGADOS (os dados são privados); o detalhe por título,
 * sem nomes, vai para o ficheiro dado em --detalhe.
 *   V5Replay resultados.json [--detalhe saida.tsv]
 * Compara com o que o v4 gravou: concordam / v5 aplica onde o v4 recusou / v5 recusa onde o v4 aplicou / conflito (os dois aplicam, mais de 1 s de diferença).
 */
public class V5Replay {
    static String cls(String audio) { return audio.equals("OK") ? "certa" : audio.equals("FIX") ? "corrige" : "recusa"; }

    public static void main(String[] a) throws Exception {
        String json = new String(Files.readAllBytes(Paths.get(a[0])), StandardCharsets.UTF_8);
        String det = null;
        for (int i = 1; i < a.length - 1; i++) if (a[i].equals("--detalhe")) det = a[i + 1];
        JSONObject root = new JSONObject(json);
        JSONArray ts = root.optJSONArray("titulos");
        Arbiter.Params AB = new Arbiter.Params();
        Consensus.Params CP = new Consensus.Params();
        AudioAligner.Params AP = new AudioAligner.Params();
        for (int i = 0; i < a.length; i++) if (a[i].startsWith("-Dab.")) { }
        int onlyCov = 0, n = 0, withRep = 0, agree = 0, v5new = 0, v5lost = 0, conflict = 0, noGroup = 0, groupsMulti = 0, needMoreEnd = 0, mismatch = 0;
        int[] states = new int[5];
        ArrayList<Double> diffs = new ArrayList<>();
        ArrayList<Double> cpu = new ArrayList<>();
        StringBuilder dsb = new StringBuilder("n\tgravado\tv4_off\tv4_escala\tv5_estado\tv5_off\tv5_escala\tjanelas\tgrupos\tmembros_grupo_ativa\tZ\tmargem\tapoio\tcob\n");
        for (int i = 0; ts != null && i < ts.length(); i++) {
            JSONObject t = ts.optJSONObject(i);
            if (t == null) continue;
            n++;
            JSONObject rp = t.optJSONObject("replay");
            if (rp == null) continue;
            withRep++;
            SubTestReplay.Data d = SubTestReplay.parse(rp);
            final Window[] ws = d.windows;
            ArrayList<V5Flow.SubIn> subs = new ArrayList<>();
            subs.add(new V5Flow.SubIn("ativa", d.chosen, true, PtVariant.UNKNOWN));
            for (CandidateScan.Cand c : d.others) subs.add(new V5Flow.SubIn("o" + c.id, c.cues, true, c.variant));
            long t0 = System.nanoTime();
            V5Flow.Out o = V5Flow.run(subs.toArray(new V5Flow.SubIn[0]), 0, d.durMs, d.posMs, 90_000L, (st, ln) -> SubTestReplay.nearest(ws, st, ln, 0), AP, AB, CP, d.posMs);
            cpu.add((System.nanoTime() - t0) / 1e6);
            String rec = cls(t.optString("audio", "?"));
            double recOff = t.optLong("deslocamento_ms"), recK = t.optDouble("escala", 1.0);
            String s5;
            double off5 = 0, k5 = 1;
            if (o.noGroup) { s5 = "sem_grupo"; noGroup++; }
            else {
                states[o.verdict.state]++;
                s5 = o.dec.kind == Decision.OK ? "certa" : o.dec.kind == Decision.FIX ? "corrige" : "recusa";
                if (o.verdict.state == Arbiter.NEED_MORE) needMoreEnd++;
                String nt = o.verdict.note;
                if (o.verdict.state == Arbiter.NEED_MORE && nt.contains("cobertura") && !nt.contains(" Z ") && !nt.contains("margem") && !nt.contains("apoio") && !nt.contains("contradiz")) onlyCov++;
                if (o.verdict.state == Arbiter.SEGMENT_MISMATCH) mismatch++;
                if (o.dec.kind == Decision.FIX) { k5 = o.dec.scale; off5 = o.dec.offsetMs; }
                int ng = o.groups.nGroups;
                if (ng > 1) groupsMulti++;
            }
            if (s5.equals(rec) || (s5.equals("recusa") && rec.equals("recusa"))) agree++;
            if (rec.equals("recusa") && !s5.equals("recusa") && !s5.equals("sem_grupo")) v5new++;
            if (!rec.equals("recusa") && s5.equals("recusa")) v5lost++;
            if (rec.equals("corrige") && s5.equals("corrige")) {
                // diferença no meio do filme
                double mid = d.durMs / 2.0;
                double df = Math.abs((k5 * mid + off5) - (recK * mid + recOff));
                diffs.add(df);
                if (df > 1000) conflict++;
            } else if ((rec.equals("certa") && s5.equals("corrige") && Math.abs(off5) > 1000) || (rec.equals("corrige") && s5.equals("certa") && Math.abs(recOff) > 1000)) conflict++;
            Arbiter.Cand b = o.verdict == null ? null : o.verdict.best;
            dsb.append(String.format(Locale.ROOT, "%d\t%s\t%.0f\t%.5f\t%s\t%.0f\t%.5f\t%d\t%d\t%d\t%s\t%s\t%s\t%s%n", t.optInt("n"), rec, recOff, recK, s5, off5, k5, o.windows, o.groups == null ? 0 : o.groups.nGroups,
                    o.groups == null ? 0 : o.groups.membersOf(o.groups.group[0] < 0 ? 0 : o.groups.group[0]).length,
                    b == null ? "-" : String.format(Locale.ROOT, "%.1f", b.total), o.verdict == null || o.verdict.second == null || b == null ? "-" : String.format(Locale.ROOT, "%.1f", b.total - o.verdict.second.total),
                    b == null ? "-" : "" + b.support, b == null ? "-" : String.format(Locale.ROOT, "%.2f", b.coverage)));
        }
        Collections.sort(diffs);
        Collections.sort(cpu);
        System.out.println(String.format(Locale.ROOT, "RESUMO titulos=%d com_replay=%d", n, withRep));
        System.out.println(String.format(Locale.ROOT, "  estados V5: APPLY=%d ALREADY_ALIGNED=%d NEED_MORE(no fim)=%d REJECT=%d SEGMENT_MISMATCH=%d sem_grupo=%d; titulos com mais de um grupo=%d",
                states[Arbiter.APPLY], states[Arbiter.ALREADY_ALIGNED], states[Arbiter.NEED_MORE], states[Arbiter.REJECT], states[Arbiter.SEGMENT_MISMATCH], noGroup, groupsMulti));
        System.out.println(String.format(Locale.ROOT, "  NEED_MORE só por falta de cobertura do filme (Z, margem e apoio já passam; faltam janelas longe)=%d", onlyCov));
        System.out.println(String.format(Locale.ROOT, "  concordam com o gravado (certa/corrige/recusa)=%d; v5 aplica onde o v4 recusou=%d; v5 recusa onde o v4 aplicou=%d; CONFLITOS (aplicam e diferem > 1 s)=%d", agree, v5new, v5lost, conflict));
        if (!diffs.isEmpty()) System.out.println(String.format(Locale.ROOT, "  ambos corrigem: n=%d diferença a meio do filme: mediana %.0f ms, p90 %.0f ms, máx %.0f ms", diffs.size(), diffs.get(diffs.size() / 2), diffs.get((int) (diffs.size() * 0.9)), diffs.get(diffs.size() - 1)));
        if (!cpu.isEmpty()) System.out.println(String.format(Locale.ROOT, "  CPU por título (consenso + arbitragem, JVM): mediana %.0f ms, p90 %.0f ms, máx %.0f ms", cpu.get(cpu.size() / 2), cpu.get((int) (cpu.size() * 0.9)), cpu.get(cpu.size() - 1)));
        if (det != null) Files.write(Paths.get(det), dsb.toString().getBytes(StandardCharsets.UTF_8));
    }
}
