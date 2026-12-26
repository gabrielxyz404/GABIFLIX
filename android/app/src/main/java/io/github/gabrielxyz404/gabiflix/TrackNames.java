package io.github.gabrielxyz404.gabiflix;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Os nomes simples das páginas de áudio e de legendas. Os do ficheiro vêm como quem o fez os escreveu («Dub, LeDoyen - [Ukrainian]», «Track 5 - [English]»):
 * aqui viram a língua, na língua da app, e uma palavra ao lado («original», «dobrado»). Só texto, sem Android: ver TrackNamesTest.
 */
final class TrackNames {
    private TrackNames() {}

    /** uma faixa de áudio; note em português (passa por Textos), "" = nada a dizer */
    static final class Item {
        final int id; String note = "";
        boolean dub, original, comment;
        Item(int id) { this.id = id; }
    }
    /** uma linha da página do áudio: uma língua com as suas versões, ou os comentários */
    static final class Group {
        String title = "";
        boolean comment;
        final List<Item> items = new ArrayList<>();
        /** a palavra ao lado: «original», «2 versões»… em português (passa por Textos) */
        String note() { return comment ? title.isEmpty() ? "" : title : items.size() > 1 ? items.size() + " versões" : items.get(0).note; }
        boolean has(int id) { for (Item i : items) if (i.id == id) return true; return false; }
    }

    private static final int F = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern BRACKET = Pattern.compile("\\s*-?\\s*\\[([^\\]]+)\\]\\s*$");
    private static final Pattern COMMENT = Pattern.compile("comment|comentári|comentario|kommentar|commento|коммент", F);
    private static final Pattern DUB = Pattern.compile("\\bdub|dobrad|dublad|doblad|doublage|synchronis|дубл|\\bmvo\\b|\\bavo\\b|\\bdvo\\b|voice.?over|закадр", F);
    private static final Pattern ORIG = Pattern.compile("\\borig", F);
    private static final Pattern BLIND = Pattern.compile("audio.?descri|descri(ptive|ption|ção|pción)|visually|тифло", F);
    private static final Pattern TECH = Pattern.compile("atmos|truehd|dts(-?hd)?|7\\.1|5\\.1|2\\.0|st[eé]r[eé]o", F);
    private static final Map<String, String> CODES = new LinkedHashMap<>();   // nome da língua em inglês, em minúsculas -> código

    private static synchronized String code(String english) {
        if (CODES.isEmpty()) for (String c : Locale.getISOLanguages()) CODES.put(new Locale(c).getDisplayLanguage(Locale.ENGLISH).toLowerCase(Locale.ROOT), c);
        String k = english.toLowerCase(Locale.ROOT).replaceAll("\\s*\\(.*", "").trim();
        String c = CODES.get(k);
        return c != null ? c : k.matches("[a-z]{2}") && CODES.containsValue(k) ? k : null;
    }

    /** «English» -> «Inglês» (na língua da app); o que não se conhece fica como vem */
    static String language(String english, String ui) {
        String c = code(english);
        if (c == null) return english;
        String n = new Locale(c).getDisplayLanguage(new Locale(ui));
        if (n.isEmpty()) return english;
        return n.substring(0, 1).toUpperCase(new Locale(ui)) + n.substring(1);
    }

    /** as faixas de áudio (sem a «desativado», id -1) agrupadas por língua: a original primeiro, depois as outras, os comentários no fim */
    static List<Group> audio(int[] ids, String[] raw, String ui) {
        LinkedHashMap<String, Group> by = new LinkedHashMap<>();
        for (int i = 0; i < ids.length; i++) {
            if (ids[i] == -1) continue;
            String r = raw[i] == null ? "" : raw[i].trim(), lang = "";
            Matcher m = BRACKET.matcher(r);
            if (m.find()) { lang = m.group(1).trim(); r = r.substring(0, m.start()).trim(); }
            else { for (String w : r.split("[^\\p{L}]+")) if (w.length() > 3 && code(w) != null) { lang = w; break; } }
            String low = (r + " " + lang).toLowerCase(Locale.ROOT);
            String title = lang.isEmpty() || lang.equalsIgnoreCase("und") || lang.equalsIgnoreCase("undetermined") ? "" : language(lang, ui);
            if (title.equals(language("Portuguese", ui))) title += low.contains("brasil") || low.contains("brazil") || low.contains("pt-br") ? " (Brasil)" : low.contains("portugal") || low.contains("pt-pt") || low.contains("europe") ? " (Portugal)" : "";
            Item it = new Item(ids[i]);
            it.comment = COMMENT.matcher(r).find();
            it.dub = DUB.matcher(r).find();
            it.original = !it.dub && ORIG.matcher(r).find();
            Matcher t = TECH.matcher(r);
            it.note = BLIND.matcher(r).find() ? "descrição de áudio" : it.dub ? "dobrado" : it.original ? "original" : t.find() ? tech(t.group()) : "";
            String k = (it.comment ? "c|" : "l|") + title;
            Group g = by.get(k);
            if (g == null) { g = new Group(); g.title = title; g.comment = it.comment; by.put(k, g); }
            g.items.add(it);
        }
        List<Group> langs = new ArrayList<>(), comments = new ArrayList<>();
        for (Group g : by.values()) (g.comment ? comments : langs).add(g);
        // a original: a que o diz; senão, a única língua sem nenhuma faixa dobrada quando há outras dobradas
        Group orig = null, plain = null;
        int plains = 0;
        for (Group g : langs) {
            boolean dub = false;
            for (Item it : g.items) { dub |= it.dub; if (it.original && orig == null) orig = g; }
            if (!dub) { plains++; plain = g; }
        }
        if (orig == null && langs.size() > 1 && plains == 1) { orig = plain; if (orig.items.size() == 1 && orig.items.get(0).note.isEmpty()) orig.items.get(0).note = "original"; }
        if (orig != null) { langs.remove(orig); langs.add(0, orig); }
        langs.addAll(comments);
        return langs;
    }

    private static String tech(String s) {
        String l = s.toLowerCase(Locale.ROOT);
        return l.equals("atmos") ? "Atmos" : l.equals("truehd") ? "TrueHD" : l.startsWith("st") ? "2.0" : l.toUpperCase(Locale.ROOT);
    }

    /** os nomes das versões de uma língua: «Português (Brasil) 3» -> «Brasil 1» (conta dentro de cada tipo); lang = o nome da língua que está escolhida */
    static List<String> versions(List<String> names, String lang) {
        List<String> base = new ArrayList<>(), out = new ArrayList<>();
        for (String n : names) {
            String b = n.replaceAll("\\s+\\d+$", "").replace(", sincronizável", "").replace("PT-BR", "Brasil").replace("PT-PT", "Portugal");
            if (b.startsWith(lang)) b = b.substring(lang.length()).trim();
            b = b.replaceAll("^\\d+\\s*", "");
            Matcher m = Pattern.compile("^\\(([^)]*)\\)\\s*\\d*\\s*(.*)$").matcher(b);
            if (m.find()) b = (m.group(1) + " " + m.group(2)).trim();
            base.add(b.isEmpty() ? "" : b.substring(0, 1).toUpperCase(Locale.ROOT) + b.substring(1));
        }
        for (int i = 0; i < base.size(); i++) {
            int all = 0, k = 0;
            for (int j = 0; j < base.size(); j++) if (base.get(j).equals(base.get(i))) { all++; if (j <= i) k++; }
            out.add(base.get(i).isEmpty() ? "Versão " + k : all > 1 ? base.get(i) + " " + k : base.get(i));
        }
        return out;
    }
}
