package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * 4K de verdade ou ampliado, com os nomes reais de tools/fontes-fixtures/res4k.json (os mesmos que lêem tools/fontes-fixtures/res4k.test.js e o teste Swift
 * do Mac): a detecção do "ampliado", o tamanho real da imagem, a chave da fonte e a memória local.
 */
public class SourceResTest {
    private static JSONObject fixtures() throws Exception {
        File d = new File("").getAbsoluteFile();
        for (int i = 0; i < 6 && d != null; i++, d = d.getParentFile()) {
            File f = new File(d, "tools/fontes-fixtures/res4k.json");
            if (f.exists()) return new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        }
        throw new IllegalStateException("tools/fontes-fixtures/res4k.json não encontrado");
    }

    @Test public void upscaledEClaims4kDosNomesReais() throws Exception {
        JSONArray a = fixtures().getJSONArray("streams");
        assertTrue(a.length() > 20);
        for (int i = 0; i < a.length(); i++) {
            JSONObject s = a.getJSONObject(i);
            String id = s.getString("id");
            assertEquals(id + " / upscaled", s.getBoolean("upscaled"), SourceRes.upscaled(s.getString("name"), s.getString("title"), s.optString("filename", "")));
            assertEquals(id + " / claims4k", s.getBoolean("claims4k"), SourceRes.claims4k(s.getString("name"), s.getString("title")));
        }
    }

    @Test public void tamanhoRealDaImagem() throws Exception {
        JSONArray a = fixtures().getJSONArray("dims");
        for (int i = 0; i < a.length(); i++) {
            JSONArray d = a.getJSONArray(i);
            assertEquals(d.getInt(0) + "x" + d.getInt(1), d.getBoolean(2), SourceRes.isNot4k(d.getInt(0), d.getInt(1)));
        }
    }

    @Test public void chaveDaFonte() throws Exception {
        JSONArray a = fixtures().getJSONArray("streams");
        int n = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject s = a.getJSONObject(i);
            if (!s.has("key")) continue;
            n++;
            String k = SourceRes.key(s.optString("filename", ""), s.getString("title"), s.optLong("size", 0));
            assertEquals(s.getString("id"), s.getString("key"), k);
            assertFalse(k.contains("http") || k.contains("//"));
        }
        assertTrue(n >= 5);
    }

    @Test public void memoriaLocal() throws Exception {
        String j = Not4kMem.put("[]", "a|1", 1080);
        assertEquals(1080, Not4kMem.get(j, "a|1"));
        assertEquals(0, Not4kMem.get(j, "b|2"));
        assertEquals(j, Not4kMem.put(j, "a|1", 1080));                                  // repetir não muda
        assertEquals(720, Not4kMem.get(Not4kMem.put(j, "a|1", 720), "a|1"));           // atualiza a altura
        assertEquals(j, Not4kMem.put(j, "", 1080));
        assertEquals(j, Not4kMem.put(j, "x|1", 0));
        String m = "[]";
        for (int i = 0; i < 450; i++) m = Not4kMem.put(m, "k" + i + "|1", 1080);
        assertEquals(400, Not4kMem.MEM_CAP);
        assertEquals(0, Not4kMem.get(m, "k0|1"));                                       // as mais antigas saem
        assertEquals(1080, Not4kMem.get(m, "k449|1"));
        assertEquals(400, new org.json.JSONArray(m).length());
        assertEquals(0, Not4kMem.get("lixo", "a|1"));
        assertEquals("[]", Not4kMem.put(null, "", 1));
    }
}
