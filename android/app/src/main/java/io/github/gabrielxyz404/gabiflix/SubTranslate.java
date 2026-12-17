package io.github.gabrielxyz404.gabiflix;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tradução automática de uma legenda inglesa para português, NO APARELHO (telemóvel; a TV nunca traduz). Ligada pela definição "Tradução no aparelho"
 * (ver TradutorFlow); {@link #enabled} é só o interruptor dos testes.
 * Só a lógica comum, sem Android e sem motor de tradução: lê o SRT, tira as marcações, pede a tradução a um {@link Engine}
 * (Bergamot/ML Kit/o que for), volta a pôr as marcações e devolve um SRT com EXATAMENTE os mesmos tempos da inglesa
 * (por isso o motor de sincronização v5 pode usar a traduzida como qualquer outra candidata).
 * Ordem de trabalho: primeiro as falas à volta da posição de retoma (e para a frente), depois o resto; pode parar a qualquer momento
 * (orçamento de tempo ou o player encravou) e entregar um SRT parcial.
 * Não mostra nada; a política de produto é só a de {@link #decide} (só quando não há PT utilizável).
 */
public final class SubTranslate {
    private SubTranslate() {}

    /** interruptor global: ligado (a decisão de usar vem da definição "Tradução no aparelho" e das provas em TradutorFlow); os testes de JVM podem desligá-lo */
    public static volatile boolean enabled = true;

    /** rótulo da faixa no leitor (o Mac diz "PT-BR" porque o framework da Apple só traduz para o português do Brasil) */
    public static final String LABEL = "PT (tradução no aparelho)";
    /** na TV: a que o telemóvel ou o Mac traduziu */
    public static final String LABEL_CLOUD = "PT (tradução guardada)";

    /** de onde veio a legenda inglesa traduzida, por ordem de preferência: a embutida no próprio ficheiro de vídeo herda tempos certos desde o 1.º fotograma */
    public enum Source {
        EMBEDDED("embutida"), HASH("hash"), CONSENSUS("consenso");
        public final String label;
        Source(String l) { label = l; }
    }

    /** a melhor fonte disponível (embutida > hash > consenso com o áudio); null se não há nenhuma */
    public static Source pickSource(boolean embeddedEn, boolean hashEn, boolean consensusEn) {
        if (embeddedEn) return Source.EMBEDDED;
        if (hashEn) return Source.HASH;
        return consensusEn ? Source.CONSENSUS : null;
    }

    /** as duas listas têm as mesmas falas (nº, início e fim em ms, por ordem): é a prova de que a traduzida herda os tempos da inglesa */
    public static boolean sameTimes(List<Entry> a, List<Entry> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (a.get(i).startMs != b.get(i).startMs || a.get(i).endMs != b.get(i).endMs) return false;
        return true;
    }

    /** motor de tradução (EN→PT) síncrono; devolve uma tradução por texto, na mesma ordem */
    public interface Engine {
        /** identifica motor+modelo (entra na chave da cache: mudar de modelo invalida) */
        String id();
        String[] translate(String[] sources) throws Exception;
    }

    /** uma fala: tempos, texto sem marcações e o que é preciso para repor a forma */
    public static final class Entry {
        public final int index;
        public final long startMs, endMs;
        public final String raw;          // texto original (com marcações)
        public final String plain;        // texto sem marcações, linhas unidas por espaço (ou por "\n" nos diálogos com "- ")
        public final boolean italic;      // todo o texto estava em <i>
        public final boolean music;       // só música/efeitos: não se traduz
        public String translated;         // null enquanto não traduzida
        Entry(int index, long startMs, long endMs, String raw) {
            this.index = index; this.startMs = startMs; this.endMs = endMs; this.raw = raw;
            String t = raw.trim();
            this.italic = t.startsWith("<i>") && t.endsWith("</i>") && t.indexOf("<i>", 3) < 0;
            String p = stripTags(raw);
            boolean dialog = false;
            String[] ls = p.split("\n");
            int dashes = 0;
            for (String l : ls) if (l.trim().startsWith("-")) dashes++;
            dialog = dashes >= 2;
            StringBuilder sb = new StringBuilder();
            for (String l : ls) {
                String s = l.trim();
                if (s.isEmpty()) continue;
                if (sb.length() > 0) sb.append(dialog ? '\n' : ' ');
                sb.append(s);
            }
            this.plain = sb.toString();
            boolean letters = false;
            for (int i = 0; i < plain.length(); i++) if (Character.isLetter(plain.charAt(i))) { letters = true; break; }
            this.music = !letters || plain.indexOf('♪') >= 0 && !hasWordsOutsideNotes(plain);
        }
    }

    private static boolean hasWordsOutsideNotes(String s) {
        int words = 0;
        for (String w : s.replace('♪', ' ').split("\\s+")) if (!w.isEmpty() && Character.isLetter(w.charAt(0))) words++;
        return words >= 3;
    }

    /** tira <tags> e {\ass} (sem regex, como o resto do motor, para portar 1:1 para Swift) */
    static String stripTags(String s) {
        StringBuilder out = new StringBuilder(s.length());
        int i = 0, n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c == '<') {
                int e = s.indexOf('>', i);
                if (e > i && e - i <= 12) { i = e + 1; continue; }
            } else if (c == '{') {
                int e = s.indexOf('}', i);
                if (e > i && e - i <= 40 && i + 1 < n && s.charAt(i + 1) == '\\') { i = e + 1; continue; }
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    // ---------- leitura e escrita de SRT ----------
    public static List<Entry> parse(String srt) {
        ArrayList<Entry> out = new ArrayList<>();
        if (srt == null) return out;
        if (!srt.isEmpty() && srt.charAt(0) == '﻿') srt = srt.substring(1);
        String[] lines = srt.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        int i = 0;
        while (i < lines.length) {
            int arrow = lines[i].indexOf("-->");
            if (arrow < 0) { i++; continue; }
            long a = ts(lines[i].substring(0, arrow)), b = ts(lines[i].substring(arrow + 3));
            i++;
            StringBuilder body = new StringBuilder();
            while (i < lines.length && !lines[i].trim().isEmpty() && lines[i].indexOf("-->") < 0) {
                if (body.length() > 0) body.append('\n');
                body.append(lines[i]);
                i++;
            }
            if (a >= 0 && b >= a && body.length() > 0) out.add(new Entry(out.size(), a, b, body.toString()));
        }
        return out;
    }

    /** "hh:mm:ss,mmm" (ou com ponto); -1 se inválido */
    static long ts(String s) {
        s = s.trim();
        int sp = s.indexOf(' ');
        if (sp > 0) s = s.substring(0, sp);
        String[] p = s.replace('.', ',').split("[:,]");
        if (p.length != 4) return -1;
        try {
            return Long.parseLong(p[0].trim()) * 3600000L + Long.parseLong(p[1].trim()) * 60000L + Long.parseLong(p[2].trim()) * 1000L + Long.parseLong(p[3].trim());
        } catch (NumberFormatException e) { return -1; }
    }

    static String fmt(long ms) {
        return String.format(Locale.ROOT, "%02d:%02d:%02d,%03d", ms / 3600000, ms / 60000 % 60, ms / 1000 % 60, ms % 1000);
    }

    /** SRT com só as falas já traduzidas (as outras ficam de fora), mesmos tempos da original */
    public static String toSrt(List<Entry> entries) {
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (Entry e : entries) {
            String body = e.music ? e.raw : e.translated;
            if (body == null) continue;
            if (!e.music) body = rewrap(body, e.italic);
            n++;
            sb.append(n).append('\n').append(fmt(e.startMs)).append(" --> ").append(fmt(e.endMs)).append('\n').append(body).append("\n\n");
        }
        return sb.toString();
    }

    /** duas linhas equilibradas se passar de 42 letras (diálogos "- " mantêm as suas linhas); repõe o itálico */
    static String rewrap(String t, boolean italic) {
        String s = t.trim();
        if (s.indexOf('\n') < 0 && s.length() > 42) {
            int mid = s.length() / 2, best = -1;
            for (int d = 0; d < mid; d++) {
                if (mid - d > 0 && s.charAt(mid - d) == ' ') { best = mid - d; break; }
                if (mid + d < s.length() && s.charAt(mid + d) == ' ') { best = mid + d; break; }
            }
            if (best > 0) s = s.substring(0, best) + "\n" + s.substring(best + 1);
        }
        return italic ? "<i>" + s.replace("\n", "</i>\n<i>") + "</i>" : s;
    }

    // ---------- tradução ----------
    public interface Progress { void onBatch(int done, int total); }

    public static final class Stats {
        public int total, translated, skippedMusic, failedBatches;
        public long ms;
        public boolean stopped;
    }

    /** ordem de trabalho: da fala mais perto de {@code startMs} para a frente até ao fim; depois do início até à posição */
    static int[] order(List<Entry> es, long startMs) {
        int first = es.size();
        for (int i = 0; i < es.size(); i++) if (es.get(i).endMs >= startMs) { first = i; break; }
        int[] o = new int[es.size()];
        int k = 0;
        for (int i = first; i < es.size(); i++) o[k++] = i;
        for (int i = 0; i < first; i++) o[k++] = i;
        return o;
    }

    /**
     * Traduz por lotes na ordem de {@link #order}. Para quando {@code budgetMs} passa (0 = sem limite) ou {@code stop} devolve true.
     * Um lote que falha deixa as suas falas por traduzir (nunca inventa texto) e conta em failedBatches; 3 falhas seguidas param.
     */
    public static Stats translate(List<Entry> es, Engine eng, long startMs, int batch, long budgetMs, java.util.function.BooleanSupplier stop, Progress pr) {
        return translate(es, eng, startMs, batch, batch, budgetMs, stop, pr);
    }

    /** {@code firstBatch}: tamanho do 1.º lote (os seguintes duplicam até {@code batch}): as primeiras falas saem logo, o resto vai em lotes grandes */
    public static Stats translate(List<Entry> es, Engine eng, long startMs, int firstBatch, int batch, long budgetMs, java.util.function.BooleanSupplier stop, Progress pr) {
        int size = Math.max(1, Math.min(firstBatch, batch));
        Stats st = new Stats();
        st.total = es.size();
        long t0 = System.nanoTime();
        int[] ord = order(es, startMs);
        ArrayList<Entry> cur = new ArrayList<>();
        int fails = 0;
        for (int p = 0; p <= ord.length; p++) {
            if (p < ord.length) {
                Entry e = es.get(ord[p]);
                if (e.music) { st.skippedMusic++; }
                else cur.add(e);
            }
            boolean flush = cur.size() >= size || (p == ord.length && !cur.isEmpty());
            if (!flush) continue;
            if (stop != null && stop.getAsBoolean() || budgetMs > 0 && (System.nanoTime() - t0) / 1_000_000 > budgetMs) { st.stopped = true; break; }
            String[] src = new String[cur.size()];
            for (int i = 0; i < src.length; i++) src[i] = cur.get(i).plain;
            try {
                String[] dst = eng.translate(src);
                if (dst == null || dst.length != src.length) throw new IllegalStateException("o motor devolveu " + (dst == null ? "nada" : dst.length + " em vez de " + src.length));
                for (int i = 0; i < dst.length; i++) {
                    String d = dst[i] == null ? "" : dst[i].trim();
                    if (!d.isEmpty()) { cur.get(i).translated = d; st.translated++; }
                }
                fails = 0;
            } catch (Exception ex) {
                st.failedBatches++;
                if (++fails >= 3) { st.stopped = true; break; }
            }
            cur.clear();
            size = Math.min(batch, size * 2);
            if (pr != null) pr.onBatch(st.translated, st.total - st.skippedMusic);
        }
        st.ms = (System.nanoTime() - t0) / 1_000_000;
        return st;
    }

    /** corre a tradução numa thread de fundo de prioridade mínima (na TV: 1 só fio, para não roubar CPU ao vídeo 4K); no Android o chamador baixa também com Process.setThreadPriority(THREAD_PRIORITY_BACKGROUND) dentro de {@code job} */
    public static Thread background(Runnable job) {
        Thread t = new Thread(job, "sub-traducao");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    }

    // ---------- inglesas candidatas no addon ----------
    /**
     * Até 3 legendas inglesas do addon (ordem do addon, as que casam com o hash primeiro). Função à parte de SubtitleSync.search
     * (que descarta as outras línguas): nada do fluxo atual muda enquanto o protótipo estiver desligado.
     * @return pares {url, "h" ou "n"} (h = casa com o hash do ficheiro)
     */
    public static List<String[]> pickEnglish(byte[] addonJson) {
        ArrayList<String[]> out = new ArrayList<>();
        try {
            org.json.JSONArray arr = new org.json.JSONObject(new String(addonJson, StandardCharsets.UTF_8)).optJSONArray("subtitles");
            if (arr == null) return out;
            for (int pass = 0; pass < 2; pass++) for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String lang = o.optString("lang", "").toLowerCase(Locale.ROOT), url = o.optString("url", "");
                if (!(lang.equals("eng") || lang.equals("en")) || !url.startsWith("http")) continue;
                String m = o.optString("m", "").trim().toLowerCase(Locale.ROOT);
                boolean hash = m.equals("h") || m.equals("hash") || m.equals("moviehash");
                if (hash == (pass == 0) && out.size() < 3) out.add(new String[]{url, hash ? "h" : "n"});
            }
        } catch (Exception ignored) {}
        return out;
    }

    // ---------- quando usar (regra de produto: só como último recurso) ----------
    public enum Reason { NONE, NO_PT, NO_PT_MATCHES }

    /**
     * (a) NO_PT: não há nenhuma legenda PT (PT-PT, PT-BR, nem embutida) e há alguma EN.
     * (b) NO_PT_MATCHES: há PT, mas o motor de sincronização recusou TODAS (REJECT/SEGMENT_MISMATCH em todos os membros) e existe uma EN que bate
     *     com esta versão (m="h", embutida, ou provada pelo áudio/consenso). Qualquer outro caso: NONE (nunca substitui uma PT utilizável).
     * Respeita o interruptor {@link #enabled}.
     */
    public static Reason decide(boolean hasAnyPt, boolean allPtRejected, boolean anyEn, boolean enMatchesThisVersion) { return decide(enabled, hasAnyPt, allPtRejected, anyEn, enMatchesThisVersion); }

    /** igual, com o interruptor dado (a definição do utilizador + telemóvel + biblioteca disponível) */
    public static Reason decide(boolean on, boolean hasAnyPt, boolean allPtRejected, boolean anyEn, boolean enMatchesThisVersion) {
        if (!on) return Reason.NONE;
        if (!hasAnyPt) return anyEn ? Reason.NO_PT : Reason.NONE;
        if (allPtRejected && enMatchesThisVersion) return Reason.NO_PT_MATCHES;
        return Reason.NONE;
    }

    // ---------- cache ----------
    /** chave: SHA-1 de título + endereço da inglesa + motor/modelo. Nunca contém o endereço em claro (nem vai para logs). */
    public static String cacheKey(String titleId, String enUrl, String engineId) { return cacheKey(titleId, "", enUrl, engineId); }

    /** com a identidade do ficheiro (moviehash ou tamanho+nome): a mesma tradução nunca se repete para o mesmo título/ficheiro */
    public static String cacheKey(String titleId, String fileId, String enUrl, String engineId) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] d = md.digest((titleId + "\n" + (fileId == null ? "" : fileId) + "\n" + enUrl + "\n" + engineId).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format(Locale.ROOT, "%02x", b));
            return sb.toString();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    /** só guarda traduções COMPLETAS (parcial não se guarda: voltaria a aparecer incompleta) */
    public static void cachePut(File dir, String key, String srt, boolean complete) throws java.io.IOException {
        if (!complete) return;
        if (!dir.isDirectory() && !dir.mkdirs()) throw new java.io.IOException("sem pasta de cache");
        File tmp = new File(dir, key + ".tmp"), dst = new File(dir, key + ".srt");
        Files.write(tmp.toPath(), srt.getBytes(StandardCharsets.UTF_8));
        if (!tmp.renameTo(dst)) { Files.deleteIfExists(dst.toPath()); if (!tmp.renameTo(dst)) throw new java.io.IOException("não gravou a cache"); }
    }

    public static String cacheGet(File dir, String key, long maxAgeMs, long nowMs) {
        File f = new File(dir, key + ".srt");
        if (!f.isFile() || nowMs - f.lastModified() > maxAgeMs) return null;
        try { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); } catch (Exception e) { return null; }
    }
}
