package io.github.gabrielxyz404.gabiflix;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Teste de legendas: o que cada addon de legendas deu num título (PT por addon e tempo), sem rede nem Android (provado na JVM). A pesquisa é a do player
 * (SubtitleAddons.search com os addons da conta); só se troca a forma de perguntar a cada addon, para a medir. Só NOMES de addons: nunca endereços (têm chaves
 * pessoais); todo o nome passa por SubtitleAddons.scrub.
 */
final class SubTestAddons {
    private SubTestAddons() {}

    static final String TIMEOUT = "timeout", ERROR = "erro";

    /** o nome do addon como pode ir para o relatório: sem endereços nem chaves */
    static String safeName(String name) {
        String n = SubtitleAddons.scrub(name == null ? "" : name);
        n = SubTestReport.clean(n == null ? "" : n).trim();
        return n.isEmpty() ? "Addon" : n.length() > 40 ? n.substring(0, 40) : n;
    }

    /** as medições de UMA pesquisa (ou das duas do título: com hash e simples); chaves = nomes (repetidos ficam "Nome 2") */
    static final class Stats {
        private final List<SubtitleAddons.Addon> addons;
        private final IdentityHashMap<SubtitleAddons.Addon, String> keys = new IdentityHashMap<>();
        final LinkedHashMap<String, Integer> pt = new LinkedHashMap<>();
        final LinkedHashMap<String, String> ms = new LinkedHashMap<>();
        private final Map<String, Long> msNum = new LinkedHashMap<>();
        private boolean done;

        Stats(List<SubtitleAddons.Addon> addons) {
            this.addons = addons;
            java.util.HashSet<String> used = new java.util.HashSet<>();
            for (SubtitleAddons.Addon a : addons) {
                String k = safeName(a.name);
                for (int n = 2; !used.add(k); n++) k = safeName(a.name) + " " + n;
                keys.put(a, k);
                pt.put(k, 0);
            }
        }

        /** a chave (nome) do 1.º addon com este nome de origem ("" = o principal) */
        String keyOfOrigin(String origin) {
            if (origin == null || origin.isEmpty()) return addons.isEmpty() ? "" : keys.get(addons.get(0));
            for (SubtitleAddons.Addon a : addons) if (a.name.equals(origin)) return keys.get(a);
            return safeName(origin);
        }

        /** envolve a forma de perguntar: regista, por addon, as PT e o tempo (ou "erro") */
        SubtitleAddons.Fetch wrap(SubtitleAddons.Fetch inner) {
            return (a, primary, type, id, extras, videoName, totalMs) -> {
                long t0 = System.currentTimeMillis();
                try {
                    SubtitleSync.SearchResult r = inner.get(a, primary, type, id, extras, videoName, totalMs);
                    record(a, r == null ? 0 : r.pt.size(), r != null && r.ok, System.currentTimeMillis() - t0);
                    return r;
                } catch (RuntimeException | Error e) {
                    // interrompido porque o prazo acabou (a pesquisa cancela os lentos): é "timeout", não "erro"
                    if (!Thread.currentThread().isInterrupted() && !(e.getCause() instanceof InterruptedException)) record(a, 0, false, -1);
                    throw e;
                }
            };
        }

        private synchronized void record(SubtitleAddons.Addon a, int n, boolean ok, long elapsed) {
            String k = keys.get(a);
            if (k == null || done) return;
            if (n > pt.get(k)) pt.put(k, n);
            if (ok && elapsed >= 0) msNum.merge(k, elapsed, Math::max);
            else if (!msNum.containsKey(k)) ms.put(k, ERROR);
        }

        /** no fim da pesquisa: os que não responderam a tempo ficam "timeout"; os números vão para ms */
        synchronized void finish() {
            done = true;
            for (SubtitleAddons.Addon a : addons) {
                String k = keys.get(a);
                if (msNum.containsKey(k)) ms.put(k, String.valueOf(msNum.get(k)));
                else if (!ms.containsKey(k)) ms.put(k, TIMEOUT);
            }
        }

        /** junta a 2.ª pesquisa do título (a simples, depois da do hash): o máximo de PT e o pior/maior tempo por addon */
        synchronized void mergeFrom(Stats o) {
            for (Map.Entry<String, Integer> e : o.pt.entrySet()) pt.merge(e.getKey(), e.getValue(), Math::max);
            for (Map.Entry<String, String> e : o.ms.entrySet()) {
                String cur = ms.get(e.getKey()), nv = e.getValue();
                if (cur == null || !isNum(cur) && isNum(nv)) ms.put(e.getKey(), nv);
                else if (isNum(cur) && isNum(nv)) ms.put(e.getKey(), String.valueOf(Math.max(Long.parseLong(cur), Long.parseLong(nv))));
            }
        }
    }

    static boolean isNum(String s) {
        if (s == null || s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) if (!Character.isDigit(s.charAt(i))) return false;
        return true;
    }

    /** a legenda escolhida: o NOME do addon de onde veio (pelo endereço dentro dos resultados da pesquisa; o endereço nunca sai daqui) */
    static String chosenName(SubtitleSync.SearchResult sr, String chosenUrl, Stats st) {
        if (sr == null || chosenUrl == null) return "";
        for (SubtitleSync.Found f : sr.pt) if (chosenUrl.equals(f.url)) return st.keyOfOrigin(f.origin);
        return "";
    }

    /** a lista dos addons de legendas da conta para um título, a partir do JSON [{"n":nome,"b":endereço}] (como o player; regista os endereços para o scrub) */
    static List<SubtitleAddons.Addon> account(String subBasesJson) {
        return subBasesJson == null || subBasesJson.isEmpty() ? new ArrayList<>() : SubtitleAddons.accountAddons(subBasesJson);
    }
}
