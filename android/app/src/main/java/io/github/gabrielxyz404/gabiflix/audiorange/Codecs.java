package io.github.gabrielxyz404.gabiflix.audiorange;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Codecs de áudio: nome normalizado, estimativa do débito e a escolha da faixa mais leve. */
final class Codecs {
    private Codecs() { }

    static String fromMkv(String id) {
        if (id == null) return "outro";
        String c = id.toUpperCase(java.util.Locale.ROOT);
        if (c.startsWith("A_AAC")) return "aac";
        if (c.equals("A_AC3") || c.startsWith("A_AC3/")) return "ac3";
        if (c.equals("A_EAC3")) return "eac3";
        if (c.startsWith("A_DTS")) return "dts";
        if (c.equals("A_TRUEHD") || c.equals("A_MLP")) return "truehd";
        if (c.equals("A_OPUS")) return "opus";
        if (c.equals("A_FLAC")) return "flac";
        if (c.startsWith("A_VORBIS")) return "vorbis";
        if (c.equals("A_MPEG/L3")) return "mp3";
        if (c.startsWith("A_MPEG/L")) return "mp2";
        if (c.startsWith("A_PCM")) return "pcm";
        if (c.equals("A_ALAC")) return "alac";
        return "outro";
    }

    /** débito típico em kbps; só serve para ordenar as faixas (o MKV quase nunca diz o débito) */
    static double estKbps(String codec, int ch, double rate) {
        int c = Math.max(1, ch);
        double surround = c <= 2 ? 1 : c <= 6 ? 2.6 : 3.5;
        switch (codec) {
            case "opus": return (c <= 2 ? 96 : 96 + 40 * (c - 2));
            case "aac": return c <= 2 ? 128 : 128 + 64 * (c - 2);
            case "mp3": case "mp2": return 160;
            case "vorbis": return c <= 2 ? 128 : 256;
            case "ac3": return c <= 2 ? 192 : 448;
            case "eac3": return c <= 2 ? 192 : 640;
            case "flac": return 700 * c * Math.max(1, rate / 48000);
            case "alac": return 700 * c;
            case "dts": return c <= 2 ? 768 : 1509 * (c <= 6 ? 1 : 1.2);
            case "truehd": return 3500 * surround / 2.6;
            case "pcm": return rate * 16 * c / 1000.0;
            default: return 2000;
        }
    }

    /** a escolha: sem comentários/descrição, na língua pedida (ou a original), a de menor débito */
    static Track choose(List<Track> all, AudioOnlyRange.Policy p) {
        List<Track> ok = new ArrayList<>();
        Set<String> allowed = p.codecs;
        for (Track t : all) if (t.enabled && !t.encrypted && !"outro".equals(t.codec) && (allowed == null || allowed.contains(t.codec))) ok.add(t);
        if (ok.isEmpty()) return null;
        List<Track> main = new ArrayList<>();
        for (Track t : ok) if (!t.looksLikeExtra()) main.add(t);
        if (main.isEmpty()) main = ok;
        String want = Track.lang3(p.preferLang);
        if (want.isEmpty()) {   // a original: a marcada como original, senão a padrão, senão a primeira
            Track pick = null;
            for (Track t : main) if (t.original) { pick = t; break; }
            if (pick == null) for (Track t : main) if (t.def) { pick = t; break; }
            if (pick == null) pick = main.get(0);
            want = Track.lang3(pick.lang);
        }
        List<Track> cand = new ArrayList<>();
        for (Track t : main) if (want.isEmpty() || Track.lang3(t.lang).equals(want) || Track.lang3(t.lang).isEmpty()) cand.add(t);
        if (cand.isEmpty()) cand = main;
        Track best = null;
        for (Track t : cand) {
            if (best == null || t.estKbps < best.estKbps - 1e-9 || (Math.abs(t.estKbps - best.estKbps) < 1e-9 && t.def && !best.def)) best = t;
        }
        return best;
    }
}
