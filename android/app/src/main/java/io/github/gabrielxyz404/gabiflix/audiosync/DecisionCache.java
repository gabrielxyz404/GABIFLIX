package io.github.gabrielxyz404.gabiflix.audiosync;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;

/**
 * Cache da decisão do motor por ficheiro (lógica pura, sem Android: quem a usa guarda o texto de {@link #serialize()}).
 * Chave: o ficheiro (hash do addon/OpenSubtitles, ou tamanho + CRC do cabeçalho se não houver hash) + o id da legenda + a versão do motor.
 * Só se guardam decisões CONFIRMADAS (APPLY com a transformação global, ou ALREADY_ALIGNED); NEED_MORE, REJECT/REFUSED e ajustes por partes (cortes) não se guardam:
 * expiram de imediato e o motor corre outra vez. Uma versão diferente do motor nunca lê entradas de outra.
 */
public final class DecisionCache {
    public static final int APPLY = 0, ALREADY = 1;
    public static final int MAX_ENTRIES = 200;

    public static final class Entry {
        public final int state;
        public final double scale, offsetMs;
        public final long atMs;
        Entry(int state, double scale, double offsetMs, long atMs) { this.state = state; this.scale = scale; this.offsetMs = offsetMs; this.atMs = atMs; }
    }

    private final int engineVersion;
    private final LinkedHashMap<String, Entry> map = new LinkedHashMap<>();

    public DecisionCache(int engineVersion) { this.engineVersion = engineVersion; }

    /** a identificação do ficheiro: o hash (se houver) ou tamanho:CRC do cabeçalho; nunca o nome nem o endereço */
    public static String fileKey(String hash, long size, long headCrc) {
        if (hash != null && !hash.isEmpty()) return "h" + hash.toLowerCase(Locale.ROOT);
        return String.format(Locale.ROOT, "s%d:%08x", size, headCrc & 0xffffffffL);
    }

    private String key(String fileKey, String subId) { return engineVersion + "|" + fileKey + "|" + subId; }

    /** guarda só decisões confirmadas; devolve false se não guardou (NEED_MORE, REJECT, recusa, partes) */
    public boolean put(String fileKey, String subId, int verdictState, boolean pieces, double scale, double offsetMs, long nowMs) {
        int st;
        if (verdictState == Arbiter.APPLY && !pieces) st = APPLY;
        else if (verdictState == Arbiter.ALREADY_ALIGNED) st = ALREADY;
        else return false;
        String k = key(fileKey, subId);
        map.remove(k);
        map.put(k, new Entry(st, scale, offsetMs, nowMs));
        while (map.size() > MAX_ENTRIES) map.remove(map.keySet().iterator().next());
        return true;
    }

    /** a decisão guardada para este ficheiro e legenda, ou null; um acesso passa a entrada para a mais recente */
    public Entry get(String fileKey, String subId) {
        String k = key(fileKey, subId);
        Entry e = map.remove(k);
        if (e != null) map.put(k, e);
        return e;
    }

    public int size() { return map.size(); }

    /** uma linha por entrada: chave \t estado \t escala \t deslocamento \t instante (ordem do mais antigo para o mais recente) */
    public String serialize() {
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<String, Entry> e : map.entrySet())
            b.append(e.getKey()).append('\t').append(e.getValue().state).append('\t').append(Double.toString(e.getValue().scale)).append('\t')
                    .append(Double.toString(e.getValue().offsetMs)).append('\t').append(e.getValue().atMs).append('\n');
        return b.toString();
    }

    /** lê o texto guardado; entradas de outra versão do motor ou mal formadas são ignoradas */
    public static DecisionCache parse(String text, int engineVersion) {
        DecisionCache c = new DecisionCache(engineVersion);
        if (text == null) return c;
        String pre = engineVersion + "|";
        for (String ln : text.split("\n")) {
            String[] f = ln.split("\t");
            if (f.length != 5 || !f[0].startsWith(pre)) continue;
            try {
                int st = Integer.parseInt(f[1]);
                if (st != APPLY && st != ALREADY) continue;
                Entry en = new Entry(st, Double.parseDouble(f[2]), Double.parseDouble(f[3]), Long.parseLong(f[4]));
                c.map.remove(f[0]);
                c.map.put(f[0], en);
            } catch (NumberFormatException ignored) { }
        }
        while (c.map.size() > MAX_ENTRIES) c.map.remove(c.map.keySet().iterator().next());
        return c;
    }
}
