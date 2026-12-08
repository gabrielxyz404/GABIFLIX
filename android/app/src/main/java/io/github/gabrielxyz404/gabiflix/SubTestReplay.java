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
 * Limite por título (MAX_CHARS): se passar, saem primeiro as outras legendas, depois as janelas mais afastadas; no máximo 50 KB por título (100 títulos < 5 MB; o normal é bem menos).
 */
final class SubTestReplay {
    private SubTestReplay() {}

    static final int VERSION = 1;
    static final int MAX_WINDOWS = 10, MAX_OTHERS = 2;
    static final int MAX_CHARS = 50_000;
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
    static String build(long durMs, long posMs, Window[] ws, Cue[] chosen, List<CandidateScan.Cand> others) {
        List<Window> w = pick(ws, posMs, MAX_WINDOWS);
        if (w.isEmpty() || chosen == null || chosen.length == 0) return "";
        ArrayList<CandidateScan.Cand> oth = new ArrayList<>();
        if (others != null) for (CandidateScan.Cand c : others) if (oth.size() < MAX_OTHERS) oth.add(c);
        while (true) {
            String s = assemble(durMs, posMs, w, chosen, oth);
            if (s.length() <= MAX_CHARS) return s;
            if (!oth.isEmpty()) oth.remove(oth.size() - 1);
            else if (w.size() > 3) { w = pick(w.toArray(new Window[0]), posMs, w.size() - 1); }
            else return "";   // mesmo com 3 janelas passa do limite (áudio muito ruidoso): não grava, o resto do resultado fica
        }
    }

    private static String assemble(long durMs, long posMs, List<Window> w, Cue[] chosen, List<CandidateScan.Cand> oth) {
        StringBuilder b = new StringBuilder("{\"v\":").append(VERSION).append(",\"dur_ms\":").append(durMs).append(",\"pos_ms\":").append(posMs).append(",\"janelas\":[");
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

    /** o que se lê de volta de um objeto "replay" (para a ferramenta offline e para as provas) */
    static final class Data {
        long durMs, posMs;
        Window[] windows = new Window[0];
        Cue[] chosen = new Cue[0];
        ArrayList<CandidateScan.Cand> others = new ArrayList<>();
    }

    static Data parse(String json) throws Exception { return parse(new org.json.JSONObject(json)); }

    static Data parse(org.json.JSONObject o) throws Exception {
        Data d = new Data();
        d.durMs = o.optLong("dur_ms");
        d.posMs = o.optLong("pos_ms");
        org.json.JSONArray ja = o.optJSONArray("janelas");
        ArrayList<Window> ws = new ArrayList<>();
        if (ja != null) for (int i = 0; i < ja.length(); i++) {
            org.json.JSONObject x = ja.getJSONObject(i);
            ws.add(new Window(x.getLong("t"), decodeFrames(x.getString("q"), x.getInt("n"))));
        }
        d.windows = ws.toArray(new Window[0]);
        d.chosen = decodeCues(o.optString("legenda", ""));
        org.json.JSONArray oa = o.optJSONArray("outras");
        if (oa != null) for (int i = 0; i < oa.length(); i++) {
            org.json.JSONObject x = oa.getJSONObject(i);
            String v = x.optString("var", "?");
            d.others.add(new CandidateScan.Cand(x.getInt("id"), decodeCues(x.optString("c", "")),
                    "PT".equals(v) ? io.github.gabrielxyz404.gabiflix.audiosync.PtVariant.PT : "BR".equals(v) ? io.github.gabrielxyz404.gabiflix.audiosync.PtVariant.BR : io.github.gabrielxyz404.gabiflix.audiosync.PtVariant.UNKNOWN, x.getInt("id")));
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
