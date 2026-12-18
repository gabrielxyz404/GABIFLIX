package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Filtro «Tudo · Filmes · Séries» da pesquisa da TV: só separa o que já veio, sem nova pesquisa. */
public class SearchFilterTest {

    private static JSONObject m(String id, String type) throws Exception {
        JSONObject o = new JSONObject().put("id", id);
        if (type != null) o.put("type", type);
        return o;
    }

    private static List<String> ids(List<JSONObject> l) { List<String> o = new ArrayList<>(); for (JSONObject m : l) o.add(m.optString("id")); return o; }

    private static List<JSONObject> sample() throws Exception {
        return Arrays.asList(m("tt1", "movie"), m("tt2", "series"), m("tt3", "movie"), m("tt4", null), m("tt5", "series"));
    }

    @Test public void allKeepsEverythingInOrder() throws Exception {
        assertEquals(Arrays.asList("tt1", "tt2", "tt3", "tt4", "tt5"), ids(LocalSearch.byType(sample(), 0)));
    }

    @Test public void moviesIncludeItemsWithoutType() throws Exception {
        assertEquals(Arrays.asList("tt1", "tt3", "tt4"), ids(LocalSearch.byType(sample(), 1)));
    }

    @Test public void seriesOnly() throws Exception {
        assertEquals(Arrays.asList("tt2", "tt5"), ids(LocalSearch.byType(sample(), 2)));
    }

    @Test public void countsFollowTheFilterAndNeverMutateTheInput() throws Exception {
        List<JSONObject> in = new ArrayList<>(sample());
        assertEquals(3, LocalSearch.byType(in, 1).size());
        assertEquals(2, LocalSearch.byType(in, 2).size());
        assertEquals(5, LocalSearch.byType(in, 0).size());
        assertEquals(5, in.size());
    }

    @Test public void nullAndEmptyAreSafe() throws Exception {
        assertEquals(0, LocalSearch.byType(null, 2).size());
        assertEquals(0, LocalSearch.byType(new ArrayList<JSONObject>(), 1).size());
        assertEquals(Arrays.asList("tt9"), ids(LocalSearch.byType(Arrays.asList((JSONObject) null, m("tt9", "series")), 2)));
    }
}
