package io.github.gabrielxyz404.gabiflix;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Pattern;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Repetir um teste de legendas com EXATAMENTE a mesma lista de títulos (Java puro + org.json, provado na JVM), para comparar motores filme a filme.
 * A lista vem do último teste guardado no aparelho (estado completo) ou do JSON de um teste anterior (campos "semente" e "lista").
 * Reutiliza também a semente: o episódio sorteado de cada série (SubTestSample.episodeIndex) e a amostra de áudio da Poupança só dependem da semente e da posição,
 * por isso saem iguais. Só guarda código IMDb, nome, tipo e catálogo: nunca endereços.
 */
final class SubTestRepeat {
    private SubTestRepeat() {}

    static final String DE_ULTIMO = "ultimo", DE_FICHEIRO = "ficheiro";
    /** o máximo de títulos de um teste (a maior escolha do ecrã) */
    static final int MAX_TITLES = 300;
    private static final Pattern IMDB = Pattern.compile("tt\\d{5,10}");

    /** o que se repete: a lista (por ordem) e a semente do teste original */
    static final class Source {
        long seed;
        long when;
        String de = DE_ULTIMO;
        final ArrayList<SubTestEngine.Title> titles = new ArrayList<>();
        /** só para o ecrã: porque não deu (ficheiro inválido) */
        String error = "";
    }

    /** cópia limpa dos títulos (sem episódio nem duração: o teste novo volta a resolvê-los com a mesma semente) */
    static ArrayList<SubTestEngine.Title> copy(List<SubTestEngine.Title> in) {
        ArrayList<SubTestEngine.Title> out = new ArrayList<>();
        if (in == null) return out;
        for (SubTestEngine.Title t : in) {
            if (t == null || t.imdb == null || t.imdb.isEmpty()) continue;
            SubTestEngine.Title c = new SubTestEngine.Title();
            c.imdb = t.imdb; c.name = t.name == null ? "" : t.name; c.type = "series".equals(t.type) ? "series" : "movie";
            c.catalog = t.catalog == null ? "" : t.catalog; c.year = t.year; c.genre = t.genre == null ? "" : t.genre;
            out.add(c);
        }
        return out;
    }

    /** a lista de um teste guardado no aparelho; null se esse teste ainda não escolheu títulos */
    static Source fromState(SubTestEngine.State s) {
        if (s == null || s.cfg == null || s.titles == null || s.titles.isEmpty()) return null;
        Source r = new Source();
        r.seed = s.cfg.seed; r.de = DE_ULTIMO;
        r.when = s.finishedAt > 0 ? s.finishedAt : s.startedAt;
        r.titles.addAll(copy(s.titles));
        if (r.titles.size() > MAX_TITLES) r.titles.subList(MAX_TITLES, r.titles.size()).clear();
        return r.titles.isEmpty() ? null : r;
    }

    /** o último teste guardado: o do ficheiro de estado (terminado, cancelado ou a meio) se já tem lista; senão o anterior protegido */
    static Source last(SubTestEngine.State current, SubTestEngine.State previous) {
        Source s = fromState(current);
        return s != null ? s : fromState(previous);
    }

    /** a lista de um JSON de resultados ("semente" + "lista": imdb, nome, tipo, catalogo); source.error diz o motivo se não serve */
    static Source fromJson(String json) {
        Source r = new Source();
        r.de = DE_FICHEIRO;
        try {
            JSONObject o = new JSONObject(json == null ? "" : json.trim());
            JSONArray l = o.optJSONArray("lista");
            if (l == null) { r.error = "O ficheiro não tem a lista de títulos (não é o JSON de um teste de legendas)."; return r; }
            r.seed = o.has("semente") ? o.optLong("semente", SubTestEngine.newSeed()) : SubTestEngine.newSeed();
            HashSet<String> seen = new HashSet<>();
            for (int i = 0; i < l.length() && r.titles.size() < MAX_TITLES; i++) {
                JSONObject e = l.optJSONObject(i);
                if (e == null) continue;
                String imdb = e.optString("imdb", "").trim();
                if (!IMDB.matcher(imdb).matches()) continue;
                String type = "series".equals(e.optString("tipo", "")) ? "series" : "movie";
                if (!seen.add(type + imdb)) continue;
                SubTestEngine.Title t = new SubTestEngine.Title();
                t.imdb = imdb; t.type = type; t.name = e.optString("nome", ""); t.catalog = e.optString("catalogo", "");
                r.titles.add(t);
            }
            if (r.titles.isEmpty()) r.error = "A lista do ficheiro não tem nenhum título válido.";
        } catch (Throwable t) {
            r.titles.clear();
            r.error = "Não consegui ler o ficheiro (tem de ser o JSON de um teste de legendas).";
        }
        return r;
    }

    /** põe na configuração a lista e a semente a repetir: o teste usa estes títulos (sem sortear) e marca-se como repetição */
    static void apply(SubTestEngine.Config c, Source s) {
        c.repeatList = copy(s.titles);
        c.repeatDe = s.de;
        c.repeatSeed = s.seed;
        c.seed = s.seed;
        c.titles = c.repeatList.size();
        if (c.sampleN > c.titles) c.sampleN = c.titles;
    }

    static boolean isRepeat(SubTestEngine.Config c) { return c != null && c.repeatList != null && !c.repeatList.isEmpty(); }

    /** resumo para o ecrã e para o relatório: "repetição do último teste (mesmos 50 títulos, semente X)" */
    static String describe(SubTestEngine.Config c) {
        if (!isRepeat(c)) return "";
        return "repetição " + (DE_FICHEIRO.equals(c.repeatDe) ? "de um ficheiro" : "do último teste") + ": mesmos " + c.repeatList.size() + " títulos, mesma semente (" + c.repeatSeed + ")";
    }
}
