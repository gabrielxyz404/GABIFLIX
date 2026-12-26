package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Pesquisa em qualquer língua: os mesmos casos que o JavaScript (tools/pesquisa-test). */
public class PesquisaRegraTest {
    private static JSONObject ler(String nome) throws Exception {
        File f = new File("tools/pesquisa-test/" + nome);
        for (File d = new File("").getAbsoluteFile(); d != null && !f.isFile(); d = d.getParentFile()) f = new File(d, "tools/pesquisa-test/" + nome);
        return new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
    }

    private static List<String> lista(JSONArray a) { List<String> l = new ArrayList<>(); for (int i = 0; i < a.length(); i++) l.add(a.optString(i)); return l; }

    @Test public void mesmosCasosQueAWeb() throws Exception {
        JSONObject d = ler("dados.json");
        List<LocalSearch.Entry> idx = LocalSearch.parse(d.toString());
        try {
            LocalSearch.nomes(idx, d.toString());
            JSONArray casos = ler("casos.json").getJSONArray("casos");
            for (int i = 0; i < casos.length(); i++) {
                JSONObject c = casos.getJSONObject(i);
                String q = c.getString("q");
                PesquisaRegra.Termos t = LocalSearch.termos(idx, q);
                assertEquals(q, c.getString("como"), t.como);
                assertEquals(q, lista(c.getJSONArray("local")), t.local);
                assertEquals(q, c.getString("solto"), t.solto);
                assertEquals(q, lista(c.getJSONArray("fora")), t.fora);
                List<String> ids = new ArrayList<>();
                for (JSONObject m : LocalSearch.search(idx, q, 60, t)) ids.add(m.optString("id"));
                assertEquals(q, lista(c.getJSONArray("ids")), ids);
            }
        } finally { LocalSearch.nomes(idx, "{\"n\":{},\"g\":[]}"); }
    }
}
