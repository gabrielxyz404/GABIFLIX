package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** O contrato das fotos do elenco (tools/elenco-fotos/CONTRATO.md): os mesmos casos da web e da TV, a leitura da resposta em lote e as iniciais. */
public class CastPhotosTest {
    /** os casos partilhados com a web (ui/js/pessoas.js): a TV tem de dar o mesmo resultado em cada descrição */
    @Test public void casosPartilhadosComAWeb() throws Exception {
        Path f = Paths.get("../../tools/elenco-fotos/fixtures.json");
        if (!Files.exists(f)) f = Paths.get("tools/elenco-fotos/fixtures.json");
        JSONArray casos = new JSONObject(new String(Files.readAllBytes(f), StandardCharsets.UTF_8)).getJSONArray("casos");
        assertTrue(casos.length() >= 10);
        for (int i = 0; i < casos.length(); i++) {
            JSONObject c = casos.getJSONObject(i);
            assertEquals("\"" + c.getString("description") + "\" disambiguation=" + c.getBoolean("disambiguation"),
                    c.getBoolean("person"), CastPhotos.isPerson(c.getString("description"), c.getBoolean("disambiguation")));
        }
    }

    private static final String Q = "{\"normalized\":[{\"from\":\"hugh jackman\",\"to\":\"Hugh jackman\"}],\"redirects\":[{\"from\":\"Hugh jackman\",\"to\":\"Hugh Jackman\"}],"
            + "\"pages\":{\"1\":{\"title\":\"Hugh Jackman\",\"description\":\"Australian actor (born 1968)\",\"thumbnail\":{\"source\":\"https://upload.wikimedia.org/a/185px-H.jpg\"}},"
            + "\"2\":{\"title\":\"Chris Evans\",\"description\":\"Topics referred to by the same term\",\"pageprops\":{\"disambiguation\":\"\"}},"
            + "\"-1\":{\"title\":\"Nome Inexistente\",\"missing\":\"\"},"
            + "\"3\":{\"title\":\"Ator Sem Foto\",\"description\":\"British actress\"},"
            + "\"4\":{\"title\":\"Foto Insegura\",\"description\":\"American actor\",\"thumbnail\":{\"source\":\"http://evil.example/x.jpg\"}}}}";

    @Test public void leituraDaRespostaEmLote() throws Exception {
        CastPhotos.Lookup l = new CastPhotos.Lookup(new JSONObject(Q));
        CastPhotos.Page h = l.of("hugh jackman");           // normalizado e redirecionado até à página final
        assertTrue(h.person); assertFalse(h.missing); assertEquals("https://upload.wikimedia.org/a/185px-H.jpg", h.url);
        CastPhotos.Page d = l.of("Chris Evans");           // desambiguação: não é uma pessoa (segunda tentativa)
        assertFalse(d.person); assertFalse(d.missing);
        assertTrue(l.of("Nome Inexistente").missing);      // sem página: sem foto e sem segunda tentativa
        CastPhotos.Page n = l.of("Ator Sem Foto");         // pessoa sem miniatura: sem foto
        assertTrue(n.person); assertEquals("", n.url);
        assertEquals("", l.of("Foto Insegura").url);        // só https
        assertTrue(l.of("Ninguém Pedido").missing);
    }

    @Test public void soAlfabetoLatinoEChaves() {
        assertTrue(CastPhotos.latin("Hugh Jackman")); assertTrue(CastPhotos.latin("Rodrigo Santoro")); assertTrue(CastPhotos.latin("Zoë O'Brien-Smith"));
        assertTrue(CastPhotos.latin("Ngô Thanh Vân"));
        assertFalse(CastPhotos.latin("渡辺 謙")); assertFalse(CastPhotos.latin("Шон Коннери"));
        assertEquals("hugh jackman", CastPhotos.keyOf(" Hugh Jackman "));
        assertEquals("", CastPhotos.keyOf(null));
    }

    @Test public void iniciais() {
        assertEquals("HJ", CastFace.initialsOf("Hugh Jackman"));
        assertEquals("MW", CastFace.initialsOf("Mary Elizabeth Winstead"));
        assertEquals("M", CastFace.initialsOf("Madonna"));
        assertEquals("ÉD", CastFace.initialsOf("éric dupont"));
        assertEquals("", CastFace.initialsOf("  "));
    }
}
