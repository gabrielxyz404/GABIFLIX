package io.github.gabrielxyz404.gabiflix;

import java.util.ArrayList;
import java.util.List;

import io.github.gabrielxyz404.gabiflix.audiosync.CandidateScan;
import io.github.gabrielxyz404.gabiflix.audiosync.Cue;
import io.github.gabrielxyz404.gabiflix.audiosync.Window;

/**
 * Gravador de repetição do teste de legendas (M2): por título, os dados mínimos para repetir a análise de áudio OFFLINE com qualquer variante do motor
 * (tools/legendas-v4/Replay.java), sem áudio bruto, sem texto de legendas, sem endereços nem chaves.
 *
 * O que se guarda (só números e letras, tudo em tokens curtos separados por espaços, para nunca parecer chave/endereço):
 *  - janelas: a probabilidade de fala (100 quadros/s) quantizada em 4 níveis, com os limites onde o motor decide (p > 0,5 conta como fala) e em comprimento de
 *    sequência: "a12 d3 b1 ...". Níveis a/b/c/d = [0;0,15) [0,15;0,5] (0,5;0,85) [0,85;1]; ao ler volta o valor médio do nível. Uma janela de 90 s dá ~3 KB;
 *  - falas da legenda usada (início em delta, duração, nº de letras, sinal de "não é fala"), exatas ao milissegundo; e as das outras legendas PT testadas;
 *  - duração do filme e a posição de partida.
 * Limite por título (MAX_CHARS): se passar, saem primeiro as outras legendas, depois as janelas mais afastadas (v2: 400 KB; o normal são ~60 KB).
 * v2: também o que o texto fez à legenda usada (deslocamento, escala, por partes) para o replay o poder DESFAZER ("texto"), em vez de só a legenda já alinhada.
 */
final class SubTestReplay {
    private SubTestReplay() {}

    static final int VERSION = 2;
    /** v4 passo 3 / M5: o replay completo (antes 10 janelas, 2 outras legendas e 50 000 caracteres cortavam análises de 18 janelas e as alternativas escolhidas): todas as janelas que a análise pode ouvir (etapa 1 + 10 + troços + confirmações) e todas as outras PT */
    static final int MAX_WINDOWS = 30, MAX_OTHERS = 10;
    /** v4 (modo verdade): quantas referências e faixas embutidas se guardam, no máximo */
    static final int MAX_REFS_FULL = 8, MAX_EMB_FULL = 8;
    static final int MAX_CHARS = 400_000;
    private static final float[] LEVEL_MID = {0.05f, 0.32f, 0.68f, 0.96f};

    static int level(float p) { return p < 0.15f ? 0 : p <= 0.5f ? 1 : p < 0.85f ? 2 : 3; }

    /** "a12 d3 b1 ..." (nível + comprimento da sequência) */
    static String encodeFrames(float[] p) {
        StringBuilder b = new StringBuilder();
        int i = 0;
        while (i < p.length) {
            int lv = level(p[i]), j = i + 1;
            while (j < p.length && level(p[j]) == lv) j++;
            if (b.length() > 0) b.append(' ');
            b.append((char) ('a' + lv)).append(j - i);
            i = j;
        }
        return b.toString();
    }

    static float[] decodeFrames(String s, int n) {
        float[] p = new float[n];
        int at = 0;
        for (String tok : s.trim().isEmpty() ? new String[0] : s.trim().split(" ")) {
            int lv = tok.charAt(0) - 'a', len = Integer.parseInt(tok.substring(1));
            for (int k = 0; k < len && at < n; k++) p[at++] = LEVEL_MID[lv];
        }
        return p;
    }

    /** "ds:du:ch" em base 36 (início menos o início anterior, duração, letras); "~" à frente = não é fala (efeito sonoro/música); exato ao milissegundo */
    static String encodeCues(Cue[] cues) {
        StringBuilder b = new StringBuilder();
        long prev = 0;
        for (Cue c : cues) {
            if (b.length() > 0) b.append(' ');
            if (!c.speech) b.append('~');
            b.append(Long.toString(c.startMs - prev, 36)).append(':').append(Long.toString(c.endMs - c.startMs, 36)).append(':').append(Integer.toString(c.chars, 36));
            prev = c.startMs;
        }
        return b.toString();
    }

    static Cue[] decodeCues(String s) {
        if (s == null || s.trim().isEmpty()) return new Cue[0];
        String[] toks = s.trim().split(" ");
        Cue[] out = new Cue[toks.length];
        long prev = 0;
        for (int i = 0; i < toks.length; i++) {
            String t = toks[i];
            boolean speech = true;
            if (t.charAt(0) == '~') { speech = false; t = t.substring(1); }
            String[] f = t.split(":");
            long start = prev + Long.parseLong(f[0], 36);
            out[i] = new Cue(start, start + Long.parseLong(f[1], 36), Integer.parseInt(f[2], 36), speech);
            prev = start;
        }
        return out;
    }

    private static String variantName(int v) { return v == io.github.gabrielxyz404.gabiflix.audiosync.PtVariant.PT ? "PT" : v == io.github.gabrielxyz404.gabiflix.audiosync.PtVariant.BR ? "BR" : "?"; }

    /** as janelas a guardar: no máximo MAX_WINDOWS, as mais perto da posição de partida primeiro (as que o motor ouve antes), por ordem de início */
    static List<Window> pick(Window[] ws, long posMs, int max) {
        ArrayList<Window> l = new ArrayList<>();
        if (ws == null) return l;
        for (Window w : ws) if (w != null && w.p != null && w.p.length > 0) l.add(w);
        l.sort((a, b) -> Long.compare(Math.abs(a.startMs - posMs), Math.abs(b.startMs - posMs)));
        while (l.size() > max) l.remove(l.size() - 1);
        l.sort((a, b) -> Long.compare(a.startMs, b.startMs));
        return l;
    }

    /**
     * O objeto JSON ("replay") de um título. durMs = duração do filme; posMs = onde o motor começa a ouvir; ws = janelas ouvidas; chosen = as falas da legenda usada;
     * others = as outras legendas PT testadas (só as primeiras MAX_OTHERS). Devolve "" se não há nada que valha a pena guardar (sem janelas).
     */
    static String build(long durMs, long posMs, Window[] ws, Cue[] chosen, List<CandidateScan.Cand> others) { return build(durMs, posMs, ws, chosen, others, 0, 1.0, false); }

    static String build(long durMs, long posMs, Window[] ws, Cue[] chosen, List<CandidateScan.Cand> others, long textOffMs, double textScale, boolean textPieced) {
        List<Window> w = pick(ws, posMs, MAX_WINDOWS);
        if (w.isEmpty() || chosen == null || chosen.length == 0) return "";
        ArrayList<CandidateScan.Cand> oth = new ArrayList<>();
        if (others != null) for (CandidateScan.Cand c : others) if (oth.size() < MAX_OTHERS) oth.add(c);
        while (true) {
            String s = assemble(durMs, posMs, w, chosen, oth, textOffMs, textScale, textPieced);
            if (s.length() <= MAX_CHARS) return s;
            if (!oth.isEmpty()) oth.remove(oth.size() - 1);
            else if (w.size() > 3) { w = pick(w.toArray(new Window[0]), posMs, w.size() - 1); }
            else return "";   // mesmo com 3 janelas passa do limite (áudio muito ruidoso): não grava, o resto do resultado fica
        }
    }

    private static String assemble(long durMs, long posMs, List<Window> w, Cue[] chosen, List<CandidateScan.Cand> oth, long textOffMs, double textScale, boolean textPieced) {
        StringBuilder b = new StringBuilder("{\"v\":").append(VERSION).append(",\"dur_ms\":").append(durMs).append(",\"pos_ms\":").append(posMs);
        if (textOffMs != 0 || Math.abs(textScale - 1.0) > 1e-9 || textPieced) b.append(",\"texto_off_ms\":").append(textOffMs).append(",\"texto_escala\":").append(String.format(java.util.Locale.ROOT, "%.6f", textScale)).append(",\"texto_partes\":").append(textPieced);
        b.append(",\"janelas\":[");
        for (int i = 0; i < w.size(); i++) {
            Window x = w.get(i);
            b.append(i == 0 ? "" : ",").append("{\"t\":").append(x.startMs).append(",\"n\":").append(x.p.length).append(",\"q\":\"").append(encodeFrames(x.p)).append("\"}");
        }
        b.append("],\"legenda\":\"").append(encodeCues(chosen)).append("\",\"outras\":[");
        for (int i = 0; i < oth.size(); i++) {
            CandidateScan.Cand c = oth.get(i);
            b.append(i == 0 ? "" : ",").append("{\"id\":").append(c.id).append(",\"var\":\"").append(variantName(c.variant)).append("\",\"c\":\"").append(encodeCues(c.cues)).append("\"}");
        }
        return b.append("]}").toString();
    }

    // ------------------------------------------------------------------------------------------------------------------ v3: o modo verdade
    /** v3 (modo verdade): TODAS as janelas lidas (as do produto, marca "p", e as do modo verdade, marca "v"), a legenda usada, as outras PT e as referências de outro idioma */
    static final int VERSION_FULL = 4;
    static final int MAX_CHARS_FULL = 2_500_000;

    /**
     * v4: o que se sabe de cada candidata, SEM texto de fala e sem endereços: id anonimizado (p0 = a mostrada primeiro, pN = N-ésima do ranking do produto, rN = referências, eN = faixas
     * embutidas), de onde veio (nome do addon ou "embutida"), língua e variante, marca (h = hash; i = tradução por IA; vazio = nada), fps declarado (milésimos; 0 = não declarado),
     * posição no ranking do produto (-1 = não está), se o produto a usou no consenso (refs) e, nas embutidas, o tipo de dados ("inicios": só inícios das falas, durações estimadas).
     */
    static final class Meta {
        String id = "", origin = "", lang = "", variant = "", mark = "", kind = "";
        int fpsMilli, pos = -1, urlIdx = -1;
        boolean product, forced;
        Meta(String id) { this.id = id; }
    }

    /** uma faixa embutida: metadados e falas (início/fim estimados; sem texto) */
    static final class Emb {
        final Meta meta;
        final Cue[] cues;
        Emb(Meta m, Cue[] c) { meta = m; cues = c; }
    }

    /** o que o produto tinha à saída da escolha: a ordem do ranking, a que mostrou primeiro e se o ficheiro trazia PT embutida (0-3, ver EmbeddedSubs.Out.ptEmb) */
    static final class Choice {
        List<String> order = new ArrayList<>();
        String first = "";
        int embPt;
    }

    static String buildFull(long durMs, long posMs, Window[] productWs, Window[] truthWs, Cue[] chosen, List<CandidateScan.Cand> others, List<Cue[]> refs, long textOffMs, double textScale, boolean textPieced) {
        return buildFull(durMs, posMs, productWs, truthWs, chosen, others, refs, textOffMs, textScale, textPieced, null, null, null);
    }

    static String buildFull(long durMs, long posMs, Window[] productWs, Window[] truthWs, Cue[] chosen, List<CandidateScan.Cand> others, List<Cue[]> refs, long textOffMs, double textScale, boolean textPieced,
                            List<Meta> metas, List<Emb> embs, Choice choice) {
        ArrayList<Window> ws = new ArrayList<>();
        ArrayList<Character> src = new ArrayList<>();
        if (productWs != null) for (Window w : productWs) if (w != null && w.p != null && w.p.length > 0) { ws.add(w); src.add('p'); }
        if (truthWs != null) for (Window w : truthWs) {
            if (w == null || w.p == null || w.p.length == 0) continue;
            boolean dup = false;
            for (Window q : ws) if (q.startMs == w.startMs && q.p.length == w.p.length) { dup = true; break; }
            if (!dup) { ws.add(w); src.add('v'); }
        }
        if (ws.isEmpty() || chosen == null || chosen.length == 0) return "";
        ArrayList<CandidateScan.Cand> oth = new ArrayList<>();
        if (others != null) for (CandidateScan.Cand c : others) if (oth.size() < MAX_OTHERS) oth.add(c);
        ArrayList<Cue[]> rf = new ArrayList<>();
        if (refs != null) for (Cue[] c : refs) if (c != null && c.length > 0 && rf.size() < MAX_REFS_FULL) rf.add(c);
        ArrayList<Emb> em = new ArrayList<>();
        if (embs != null) for (Emb e : embs) if (e != null && e.cues != null && e.cues.length > 0 && em.size() < MAX_EMB_FULL) em.add(e);
        while (true) {
            String s = assembleFull(durMs, posMs, ws, src, chosen, oth, rf, textOffMs, textScale, textPieced, metas, em, choice);
            if (s.length() <= MAX_CHARS_FULL) return s;
            if (!em.isEmpty()) em.remove(em.size() - 1);
            else if (!rf.isEmpty()) rf.remove(rf.size() - 1);
            else if (!oth.isEmpty()) oth.remove(oth.size() - 1);
            else return "";
        }
    }

    private static String assembleFull(long durMs, long posMs, List<Window> w, List<Character> src, Cue[] chosen, List<CandidateScan.Cand> oth, List<Cue[]> refs, long textOffMs, double textScale, boolean textPieced,
                                       List<Meta> metas, List<Emb> embs, Choice choice) {
        StringBuilder b = new StringBuilder("{\"v\":").append(VERSION_FULL).append(",\"dur_ms\":").append(durMs).append(",\"pos_ms\":").append(posMs);
        if (textOffMs != 0 || Math.abs(textScale - 1.0) > 1e-9 || textPieced) b.append(",\"texto_off_ms\":").append(textOffMs).append(",\"texto_escala\":").append(String.format(java.util.Locale.ROOT, "%.6f", textScale)).append(",\"texto_partes\":").append(textPieced);
        b.append(",\"janelas\":[");
        for (int i = 0; i < w.size(); i++) {
            Window x = w.get(i);
            b.append(i == 0 ? "" : ",").append("{\"t\":").append(x.startMs).append(",\"n\":").append(x.p.length).append(",\"f\":\"").append(src.get(i)).append("\",\"q\":\"").append(encodeFrames(x.p)).append("\"}");
        }
        b.append("],\"legenda\":\"").append(encodeCues(chosen)).append("\",\"outras\":[");
        for (int i = 0; i < oth.size(); i++) {
            CandidateScan.Cand c = oth.get(i);
            b.append(i == 0 ? "" : ",").append("{\"id\":").append(c.id).append(",\"var\":\"").append(variantName(c.variant)).append("\",\"c\":\"").append(encodeCues(c.cues)).append("\"}");
        }
        b.append("],\"refs\":[");
        for (int i = 0; i < refs.size(); i++) b.append(i == 0 ? "" : ",").append("{\"c\":\"").append(encodeCues(refs.get(i))).append("\"}");
        b.append("]");
        // v4: os metadados das candidatas (só dos ids que estão no ficheiro), as embutidas e a escolha do produto
        java.util.HashSet<String> have = new java.util.HashSet<>();
        have.add("p0");
        for (CandidateScan.Cand c : oth) have.add("p" + c.id);
        for (int i = 0; i < refs.size(); i++) have.add("r" + i);
        for (Emb e : embs) have.add(e.meta.id);
        if (metas != null || !embs.isEmpty()) {
            b.append(",\"cands\":[");
            boolean first = true;
            ArrayList<Meta> all = new ArrayList<>();
            if (metas != null) for (Meta m : metas) if (have.contains(m.id)) all.add(m);
            for (Emb e : embs) all.add(e.meta);
            for (Meta m : all) { b.append(first ? "" : ",").append(metaJson(m)); first = false; }
            b.append("],\"emb\":[");
            for (int i = 0; i < embs.size(); i++) b.append(i == 0 ? "" : ",").append("{\"i\":\"").append(embs.get(i).meta.id).append("\",\"c\":\"").append(encodeCues(embs.get(i).cues)).append("\"}");
            b.append("]");
        }
        if (choice != null) {
            b.append(",\"escolha\":{\"ordem\":[");
            boolean first = true;
            for (String id : choice.order) { b.append(first ? "" : ",").append('"').append(safeId(id)).append('"'); first = false; }
            b.append("],\"primeira\":\"").append(safeId(choice.first)).append("\",\"emb_pt\":").append(choice.embPt).append('}');
        }
        return b.append("}").toString();
    }

    /** falas só com início: a duração é o intervalo até à seguinte (entre 0,8 s e 3,5 s); "chars" dá o fim de fala estimado (Cue.speechEnd) igual a essa duração */
    static Cue[] cuesFromStarts(long[] st) {
        ArrayList<Cue> l = new ArrayList<>();
        for (int i = 0; i < st.length; i++) {
            if (i > 0 && st[i] == st[i - 1]) continue;
            long next = i + 1 < st.length ? st[i + 1] : st[i] + 3500;
            long d = Math.max(800L, Math.min(3500L, next - st[i] - 100));
            l.add(new Cue(st[i], st[i] + d, (int) Math.max(1, (d - 500) / 62), true));
        }
        return l.toArray(new Cue[0]);
    }

    /** só letras, dígitos e _ - . (nunca texto livre) */
    static String safeId(String s) {
        if (s == null) return "";
        String lo = s.toLowerCase(java.util.Locale.ROOT);
        if (lo.contains("http") || lo.contains("://") || lo.contains("www.") || lo.contains("token") || lo.contains("key=")) return "";   // nunca um endereço nem uma chave, mesmo que um nome venha mal
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length() && b.length() < 40; i++) { char c = s.charAt(i); if (Character.isLetterOrDigit(c) && c < 128 || c == '_' || c == '-' || c == '.') b.append(c); }
        return b.toString();
    }

    private static String metaJson(Meta m) {
        return "{\"i\":\"" + safeId(m.id) + "\",\"o\":\"" + safeId(m.origin) + "\",\"l\":\"" + safeId(m.lang) + "\",\"v\":\"" + safeId(m.variant) + "\",\"m\":\"" + safeId(m.mark) + "\",\"f\":" + m.fpsMilli
                + ",\"pos\":" + m.pos + ",\"u\":" + m.urlIdx + ",\"pr\":" + (m.product ? 1 : 0) + ",\"fc\":" + (m.forced ? 1 : 0) + ",\"t\":\"" + safeId(m.kind) + "\"}";
    }

    /** o que se lê de volta de um objeto "replay" (para a ferramenta offline e para as provas) */
    static final class Data {
        long durMs, posMs;
        /** v2: o que o texto fez à legenda usada (tempo antes do texto = (tempo - off) / escala); partes = por partes (não se desfaz) */
        long textOffMs;
        double textScale = 1.0;
        boolean textPieced;
        Window[] windows = new Window[0];
        /** v3: de onde veio cada janela ('p' = lida pelo produto, 'v' = lida pelo modo verdade); v2: tudo 'p' */
        char[] winSrc = new char[0];
        Cue[] chosen = new Cue[0];
        ArrayList<CandidateScan.Cand> others = new ArrayList<>();
        /** v3: as legendas de referência (outro idioma) */
        ArrayList<Cue[]> refs = new ArrayList<>();
        /** v4: metadados por id (p0, pN, rN, eN), as faixas embutidas (mesma ordem que cands com id eN) e a escolha do produto */
        java.util.LinkedHashMap<String, Meta> metas = new java.util.LinkedHashMap<>();
        ArrayList<Emb> embs = new ArrayList<>();
        Choice choice = new Choice();
        int version = 2;
    }

    static Data parse(String json) throws Exception { return parse(new org.json.JSONObject(json)); }

    static Data parse(org.json.JSONObject o) throws Exception {
        Data d = new Data();
        d.durMs = o.optLong("dur_ms");
        d.posMs = o.optLong("pos_ms");
        d.textOffMs = o.optLong("texto_off_ms");
        d.textScale = o.optDouble("texto_escala", 1.0);
        d.textPieced = o.optBoolean("texto_partes", false);
        d.version = o.has("v") ? (int) o.optLong("v") : 2;
        org.json.JSONArray ja = o.optJSONArray("janelas");
        ArrayList<Window> ws = new ArrayList<>();
        StringBuilder srcs = new StringBuilder();
        if (ja != null) for (int i = 0; i < ja.length(); i++) {
            org.json.JSONObject x = ja.getJSONObject(i);
            ws.add(new Window(x.getLong("t"), decodeFrames(x.getString("q"), x.getInt("n"))));
            String f = x.optString("f", "p");
            srcs.append(f.isEmpty() ? 'p' : f.charAt(0));
        }
        d.windows = ws.toArray(new Window[0]);
        d.winSrc = srcs.toString().toCharArray();
        org.json.JSONArray ra = o.optJSONArray("refs");
        if (ra != null) for (int i = 0; i < ra.length(); i++) d.refs.add(decodeCues(ra.getJSONObject(i).optString("c", "")));
        d.chosen = decodeCues(o.optString("legenda", ""));
        org.json.JSONArray oa = o.optJSONArray("outras");
        if (oa != null) for (int i = 0; i < oa.length(); i++) {
            org.json.JSONObject x = oa.getJSONObject(i);
            String v = x.optString("var", "?");
            d.others.add(new CandidateScan.Cand(x.getInt("id"), decodeCues(x.optString("c", "")),
                    "PT".equals(v) ? io.github.gabrielxyz404.gabiflix.audiosync.PtVariant.PT : "BR".equals(v) ? io.github.gabrielxyz404.gabiflix.audiosync.PtVariant.BR : io.github.gabrielxyz404.gabiflix.audiosync.PtVariant.UNKNOWN, x.getInt("id")));
        }
        org.json.JSONArray ca = o.optJSONArray("cands");
        if (ca != null) for (int i = 0; i < ca.length(); i++) {
            org.json.JSONObject x = ca.getJSONObject(i);
            Meta m = new Meta(x.optString("i", ""));
            m.origin = x.optString("o", ""); m.lang = x.optString("l", ""); m.variant = x.optString("v", ""); m.mark = x.optString("m", ""); m.kind = x.optString("t", "");
            m.fpsMilli = (int) x.optLong("f"); m.pos = x.has("pos") ? (int) x.optLong("pos") : -1; m.urlIdx = x.has("u") ? (int) x.optLong("u") : -1;
            m.product = x.optLong("pr") != 0; m.forced = x.optLong("fc") != 0;
            d.metas.put(m.id, m);
        }
        org.json.JSONArray ea = o.optJSONArray("emb");
        if (ea != null) for (int i = 0; i < ea.length(); i++) {
            org.json.JSONObject x = ea.getJSONObject(i);
            Meta m = d.metas.get(x.optString("i", ""));
            if (m == null) m = new Meta(x.optString("i", ""));
            d.embs.add(new Emb(m, decodeCues(x.optString("c", ""))));
        }
        org.json.JSONObject ch = o.optJSONObject("escolha");
        if (ch != null) {
            org.json.JSONArray oa2 = ch.optJSONArray("ordem");
            if (oa2 != null) for (int i = 0; i < oa2.length(); i++) d.choice.order.add(oa2.optString(i));
            d.choice.first = ch.optString("primeira", "");
            d.choice.embPt = (int) ch.optLong("emb_pt");
        }
        return d;
    }

    /** o mais próximo (início, duração) das janelas gravadas, até tolHz de diferença no início; null = "não ouvi isso" (a repetição trata como captura falhada) */
    static Window nearest(Window[] ws, long st, long ln, long tolMs) {
        Window best = null;
        for (Window w : ws) {
            if (Math.abs(w.durationMs() - ln) > 2000) continue;
            if (best == null || Math.abs(w.startMs - st) < Math.abs(best.startMs - st)) best = w;
        }
        return best != null && Math.abs(best.startMs - st) <= tolMs ? best : null;
    }
}
