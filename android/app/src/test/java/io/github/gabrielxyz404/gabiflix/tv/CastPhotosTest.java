package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

/** A regra que decide se a página da Wikipédia dá uma foto do elenco (nunca a de um homónimo) e as iniciais do círculo. */
public class CastPhotosTest {
    private static JSONObject page(String type, String desc, String thumb) throws Exception {
        JSONObject o = new JSONObject().put("type", type);
        if (desc != null) o.put("description", desc);
        if (thumb != null) o.put("thumbnail", new JSONObject().put("source", thumb).put("width", 320).put("height", 400));
        return o;
    }

    private static final String OK = "https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/Foto.jpg/320px-Foto.jpg";

    @Test public void atorComFotoDaWikimediaServe() throws Exception {
        CastPhotos.Verdict v = CastPhotos.judge(page("standard", "Australian actor (born 1968)", OK));
        assertEquals(OK, v.url);
        assertFalse(v.retry);
        assertEquals(OK, CastPhotos.judge(page("standard", "American film director and producer", OK)).url);
        assertEquals(OK, CastPhotos.judge(page("standard", "British Actress", OK)).url);
        assertEquals(OK, CastPhotos.judge(page("standard", "Brazilian filmmaker", OK)).url);
    }

    @Test public void desambiguacaoEOutraPessoaNaoServemMasPedemNovaTentativa() throws Exception {
        CastPhotos.Verdict d = CastPhotos.judge(page("disambiguation", "Topics referred to by the same term", OK));
        assertNull(d.url); assertTrue(d.retry);
        CastPhotos.Verdict p = CastPhotos.judge(page("standard", "American politician", OK));
        assertNull(p.url); assertTrue(p.retry);
        CastPhotos.Verdict n = CastPhotos.judge(page("standard", null, OK));
        assertNull(n.url); assertTrue(n.retry);
        assertTrue(CastPhotos.judge(null).retry);
    }

    @Test public void atorSemFotoOuComFotoDeOutroServidorFicaSemFotoSemNovaTentativa() throws Exception {
        CastPhotos.Verdict a = CastPhotos.judge(page("standard", "American actor", null));
        assertNull(a.url); assertFalse(a.retry);
        CastPhotos.Verdict b = CastPhotos.judge(page("standard", "American actor", "https://evil.example/x.jpg"));
        assertNull(b.url); assertFalse(b.retry);
        CastPhotos.Verdict c = CastPhotos.judge(page("standard", "American actor", "http://upload.wikimedia.org/x.jpg"));
        assertNull(c.url);
    }

    @Test public void titulosEChaves() {
        assertEquals("Hugh_Jackman", CastPhotos.pageTitle("Hugh Jackman"));
        assertEquals("Mary_Elizabeth_Winstead", CastPhotos.pageTitle("  Mary  Elizabeth Winstead "));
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
