package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;

import org.json.JSONObject;
import org.junit.Test;

/** O texto do cartão do Continuar a ver (reescrito sem expressões regulares): tem de dar o mesmo que antes. */
public class PosterLabelTest {

    private static JSONObject item(String name, String type, String videoId) throws Exception {
        JSONObject st = new JSONObject();
        if (videoId != null) st.put("video_id", videoId);
        return new JSONObject().put("name", name).put("type", type).put("state", st);
    }

    @Test public void serieComEpisodio() throws Exception {
        assertEquals("Dark\nT2 E5\nPróximo episódio", PosterAdapter.continueLabel(item("Dark", "series", "tt5753856:2:5")));
        assertEquals("Dark\nT10 E12\nPróximo episódio", PosterAdapter.continueLabel(item("Dark", "series", "tt5753856:10:12")));
    }

    @Test public void filmeEOutrosFicamSoComONome() throws Exception {
        assertEquals("Matrix", PosterAdapter.continueLabel(item("Matrix", "movie", "tt0133093:1:1")));
        assertEquals("Canal", PosterAdapter.continueLabel(item("Canal", "other", "tt1:1:1")));
    }

    @Test public void codigosForaDoFormatoFicamSoComONome() throws Exception {
        assertEquals("Dark", PosterAdapter.continueLabel(item("Dark", "series", null)));
        assertEquals("Dark", PosterAdapter.continueLabel(item("Dark", "series", "null")));
        assertEquals("Dark", PosterAdapter.continueLabel(item("Dark", "series", "tt5753856")));
        assertEquals("Dark", PosterAdapter.continueLabel(item("Dark", "series", "tt5753856:2")));
        assertEquals("Dark", PosterAdapter.continueLabel(item("Dark", "series", "tt5753856:a:5")));
        assertEquals("Dark", PosterAdapter.continueLabel(item("Dark", "series", "tt5753856:2:")));
        assertEquals("Dark\nT5 E9\nPróximo episódio", PosterAdapter.continueLabel(item("Dark", "series", "tt5753856:2:5:9")));   // prefixo com «:» (addons de anime): vale os dois últimos números
    }

    @Test public void codigoDoTitulo() throws Exception {
        assertEquals("tt1", PosterAdapter.keyOf(new JSONObject().put("_id", "tt1").put("id", "x")));
        assertEquals("tt2", PosterAdapter.keyOf(new JSONObject().put("id", "tt2")));
    }
}
