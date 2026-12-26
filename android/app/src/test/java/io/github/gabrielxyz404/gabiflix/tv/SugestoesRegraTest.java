package io.github.gabrielxyz404.gabiflix.tv;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;

/** As sugestões do Início: os mesmos casos que o JavaScript (tools/sugestoes-test/casos.json). */
public class SugestoesRegraTest {
    @Test public void mesmosCasosQueAWeb() throws Exception {
        File f = new File("tools/sugestoes-test/casos.json");
        for (File d = new File("").getAbsoluteFile(); d != null && !f.isFile(); d = d.getParentFile()) f = new File(d, "tools/sugestoes-test/casos.json");
        JSONObject j = new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        JSONArray l = j.getJSONArray("casos");
        for (int i = 0; i < l.length(); i++) {
            JSONObject c = l.getJSONObject(i);
            Set<String> fora = new HashSet<>();
            for (int k = 0; k < c.getJSONArray("fora").length(); k++) fora.add(c.getJSONArray("fora").getString(k));
            String perfil = c.getString("perfil"), nome = perfil + " " + c.getString("dia");
            List<JSONObject> r = SugestoesRegra.escolhe(j.getJSONArray("cands"), j.getJSONObject("perfis").getJSONArray(perfil), fora, perfil, LocalDate.parse(c.getString("dia")).toEpochDay());
            JSONArray e = c.getJSONArray("espera");
            assertEquals(nome, e.length(), r.size());
            for (int k = 0; k < r.size(); k++) {
                assertEquals(nome, e.getJSONArray(k).getString(0), r.get(k).getJSONObject("m").getString("id"));
                JSONObject p = r.get(k).optJSONObject("porque");
                assertEquals(nome, e.getJSONArray(k).isNull(1) ? null : e.getJSONArray(k).getString(1), p == null ? null : p.getString("name"));
            }
        }
    }
}
