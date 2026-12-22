package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Sem data/<serviço>-filas.json a Início do serviço monta-se com os ficheiros de sempre: sem títulos repetidos e sem as filas «em alta». */
public class ServiceRowsTest {
    private static JSONArray metas(int from, int n) throws Exception {
        JSONArray a = new JSONArray();
        for (int i = from; i < from + n; i++) a.put(new JSONObject().put("id", "tt" + i).put("name", "t" + i));
        return a;
    }

    @Test
    public void fallbackNeverRepeats() throws Exception {
        for (String svc : Services.SERVICE_IDS) {
            JSONObject home = new JSONObject().put("top10", metas(0, 10)).put("movie", metas(0, 30)).put("series", metas(100, 30))
                    .put("brMovie", metas(5, 30)).put("brSeries", metas(200, 7))
                    .put("genres", new JSONArray().put(new JSONObject().put("code", "act").put("title", "Ação e aventura").put("metas", metas(0, 40)))
                            .put(new JSONObject().put("code", "cmy").put("title", "Comédia").put("metas", metas(30, 30))));
            Map<String, JSONArray> lists = new HashMap<>();
            lists.put("netflix-top10-br-movie", metas(0, 10));
            lists.put("netflix-top10-br-series", metas(5, 20));
            lists.put("disney-pixar", metas(0, 40));
            JSONArray rows = Services.fallback(svc, home, lists).getJSONArray("filas");
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < rows.length(); i++) {
                JSONObject r = rows.getJSONObject(i);
                assertTrue(r.getString("title"), !r.getString("title").contains("em alta"));
                JSONArray m = r.getJSONArray("metas");
                assertTrue(r.getString("id"), m.length() >= Services.FILA_MIN);
                for (int k = 0; k < m.length(); k++) assertTrue(svc + " repetido " + m.getJSONObject(k).getString("id"), seen.add(m.getJSONObject(k).getString("id")));
            }
            assertTrue(rows.length() >= 2);
        }
    }

    @Test
    public void startPageIsOneFilasSection() {
        for (String svc : Services.SERVICE_IDS) {
            assertEquals(1, Services.sections(Services.find(svc), "Início").size());
            assertTrue(Services.sections(Services.find(svc), "Início").get(0).filas);
        }
        assertTrue(Services.sections(Services.find("netflix"), "Bombando").isEmpty());
    }
}
