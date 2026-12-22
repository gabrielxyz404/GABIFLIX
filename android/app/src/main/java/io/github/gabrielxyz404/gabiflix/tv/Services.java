package io.github.gabrielxyz404.gabiflix.tv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Os serviços e as abas de cada catálogo (iguais aos do celular). */
final class Services {
    private Services() {}

    static final class Service {
        final String id, name, color;
        final String[] tabs;
        Service(String id, String name, String color, String... tabs) { this.id = id; this.name = name; this.color = color; this.tabs = tabs; }
    }

    /** uma fileira (ou grade) do catálogo */
    static final class Section {
        String title;
        String file;          // data/<file>.json com { metas: [...] }
        String home, key;     // data/<home>-home.json, campo top10/movie/series
        boolean top10, numbered, grid, cont, filas, byGenre, timeline;
        Section(String title) { this.title = title; }
        Section file(String f) { file = f; return this; }
        Section home(String h, String k) { home = h; key = k; return this; }
        Section top10() { top10 = true; return this; }
        Section numbered() { numbered = true; return this; }
        /** Marvel: linha do tempo «Pela ordem da história» (ano da história, número e tipo em cada cartão) */
        Section timeline() { timeline = true; return this; }
        Section grid() { grid = true; return this; }
        /** a grade tem o filtro por género ao lado do título (abas Filmes e Séries) */
        Section byGenre() { byGenre = true; return this; }
    }

    static final String[] SERVICE_IDS = {"netflix", "disney", "prime", "hbo", "appletv", "paramount", "globoplay", "clarovideo"};

    static final List<Service> ALL = Arrays.asList(
            new Service("netflix", "Netflix", "#e50914", "Início", "Filmes", "Séries"),
            new Service("disney", "Disney+", "#3aa3ff", "Início", "Filmes", "Séries", "Disney", "Pixar", "Marvel", "Star Wars", "National Geographic"),
            new Service("prime", "Prime Video", "#1ba8e0", "Início", "Filmes", "Séries"),
            new Service("hbo", "HBO Max", "#a36bff", "Início", "Filmes", "Séries"),
            new Service("appletv", "Apple TV+", "#f5f5f7", "Início", "Filmes", "Séries"),
            new Service("paramount", "Paramount+", "#2f7dff", "Início", "Filmes", "Séries"),
            new Service("globoplay", "Globoplay", "#f5c518", "Início", "Filmes", "Séries"),
            new Service("clarovideo", "Claro Video", "#ff2a2a", "Início", "Filmes", "Séries"),
            new Service("cinemateca", "CineTime", "#e9c46a", "Início", "Nos cinemas", "Clássicos", "Filmes", "Séries")
    );

    static Service find(String id) {
        for (Service s : ALL) if (s.id.equals(id)) return s;
        return ALL.get(0);
    }

    private static final String[][] DISNEY_BRANDS = {
            {"Disney", "disney"}, {"Pixar", "pixar"}, {"Marvel", "marvel"}, {"Star Wars", "starwars"}, {"National Geographic", "natgeo"}};

    static List<Section> sections(Service s, String tab) {
        List<Section> out = new ArrayList<>();
        if (s.id.equals("cinemateca")) {
            switch (tab) {
                case "Início":
                    out.add(new Section("Nos cinemas e lançamentos").file("cine-cinemas"));
                    out.add(new Section("Clássicos").file("cine-classicos"));
                    out.add(new Section("Filmes fora dos streamings").file("cine-movie"));
                    out.add(new Section("Séries fora dos streamings").file("cine-series"));
                    break;
                case "Nos cinemas": out.add(new Section("Nos cinemas e lançamentos").file("cine-cinemas").grid()); break;
                case "Clássicos": out.add(new Section("Clássicos").file("cine-classicos").grid()); break;
                case "Filmes": out.add(new Section("Filmes fora dos streamings").file("cine-movie").grid().byGenre()); break;
                case "Séries": out.add(new Section("Séries fora dos streamings").file("cine-series").grid().byGenre()); break;
            }
            return out;
        }
        if (s.id.equals("disney")) {
            for (String[] b : DISNEY_BRANDS) if (b[0].equals(tab)) {
                if (tab.equals("Marvel")) {   // linha do tempo e, por baixo, as abas Tudo | Filmes | Séries com a grade (TvCatalogActivity.showMarvel)
                    out.add(new Section("Pela ordem da história").file("disney-marvel-cronologia").numbered().timeline());
                    out.add(new Section("Tudo").file("disney-marvel").grid());
                    return out;
                }
                // botões Filmes | Séries no topo e, por baixo, a grade como em «Todos os filmes» (TvCatalogActivity.showBrand)
                out.add(new Section("Todos os filmes").file("disney-" + b[1] + "-movie").grid().byGenre());
                out.add(new Section("Todas as séries").file("disney-" + b[1] + "-series").grid().byGenre());
                return out;
            }
        }
        switch (tab) {
            case "Início":   // uma só entrada: as filas vêm todas de data/<serviço>-filas.json (TvCatalogActivity.loadSection)
                Section f = new Section("");
                f.filas = true;
                f.home = s.id;
                out.add(f);
                break;
            case "Filmes": out.add(new Section("Todos os filmes").file(s.id + "-movie").grid().byGenre()); break;
            case "Séries": out.add(new Section("Todas as séries").file(s.id + "-series").grid().byGenre()); break;
        }
        return out;
    }

    // ---------- filas da Início do serviço ----------
    static final int FILA_MAX = 30, FILA_MIN = 8;

    /** data/<serviço>-filas.json (tools/build-filas.mjs), já por ordem e sem repetidos; se faltar, monta-se com o que houver, também sem repetidos */
    static JSONObject filas(String svc) throws Exception {
        try {
            JSONObject d = Conta.data(svc + "-filas");
            JSONArray a = d.optJSONArray("filas");
            if (a != null && a.length() > 0) return d;
        } catch (Exception ignored) {}   // sem o ficheiro novo: recua para o de sempre (se também falhar, o erro aparece com «Tentar de novo»)
        JSONObject home = Conta.data(svc + "-home");
        Map<String, JSONArray> lists = new HashMap<>();
        List<String> files = new ArrayList<>();
        if (svc.equals("netflix")) { files.add("netflix-top10-br-movie"); files.add("netflix-top10-br-series"); }
        if (svc.equals("disney")) for (String[] b : DISNEY_BRANDS) files.add("disney-" + b[1]);
        for (String file : files) try { lists.put(file, Conta.data(file).optJSONArray("metas")); } catch (Exception ignored) {}
        return fallback(svc, home, lists);
    }

    static JSONObject fallback(String svc, JSONObject home, Map<String, JSONArray> lists) throws JSONException {
        JSONArray out = new JSONArray();
        Set<String> seen = new HashSet<>();
        JSONArray movies = lists.get("netflix-top10-br-movie");
        if (svc.equals("netflix") && movies != null && movies.length() > 0) {
            add(out, seen, "top10-movie", "Top 10 filmes hoje", movies, 10);
            add(out, seen, "top10-series", "Top 10 séries hoje", lists.get("netflix-top10-br-series"), 10);
        } else add(out, seen, "top10", "Top 10 hoje", home.optJSONArray("top10"), 10);
        if (svc.equals("disney")) for (String[] b : DISNEY_BRANDS) add(out, seen, "marca-" + b[1], b[0], lists.get("disney-" + b[1]), FILA_MAX);
        add(out, seen, "br-filmes", "Filmes brasileiros", home.optJSONArray("brMovie"), FILA_MAX);
        add(out, seen, "br-series", "Séries brasileiras", home.optJSONArray("brSeries"), FILA_MAX);
        JSONArray genres = home.optJSONArray("genres");
        for (int i = 0; genres != null && i < genres.length(); i++) {
            JSONObject g = genres.optJSONObject(i);
            if (g != null) add(out, seen, "g-" + g.optString("code"), g.optString("title"), g.optJSONArray("metas"), FILA_MAX);
        }
        if (genres == null || genres.length() == 0) {
            add(out, seen, "filmes", "Filmes", home.optJSONArray("movie"), FILA_MAX);
            add(out, seen, "series", "Séries", home.optJSONArray("series"), FILA_MAX);
        }
        return new JSONObject().put("filas", out);
    }

    private static void add(JSONArray out, Set<String> seen, String id, String title, JSONArray list, int max) throws JSONException {
        JSONArray metas = new JSONArray();
        Set<String> mine = new HashSet<>();
        for (int i = 0; list != null && i < list.length() && metas.length() < max; i++) {
            JSONObject m = list.optJSONObject(i);
            if (m != null && !seen.contains(m.optString("id")) && mine.add(m.optString("id"))) metas.put(m);
        }
        if (metas.length() < FILA_MIN) return;
        seen.addAll(mine);
        out.put(new JSONObject().put("id", id).put("title", title).put("metas", metas));
    }
}
