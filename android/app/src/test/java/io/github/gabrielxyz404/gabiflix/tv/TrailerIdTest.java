package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.json.JSONObject;
import org.junit.Test;

/** O código do trailer do YouTube que o Cinemeta devolve (igual à web: ui/js/v-detail.js). */
public class TrailerIdTest {
    private static JSONObject j(String s) throws Exception { return new JSONObject(s); }

    @Test public void ytIdDoTrailerStreams() throws Exception {
        assertEquals("zSWdZVtXT7E", Conta.trailerId(j("{\"trailerStreams\":[{\"title\":\"Interstellar\",\"ytId\":\"zSWdZVtXT7E\"}]}")));
    }

    @Test public void campoYtEReserva() throws Exception {
        assertEquals("HhesaQXLuRY", Conta.trailerId(j("{\"trailerStreams\":[{\"yt\":\"HhesaQXLuRY\"}]}")));
        assertEquals("abc_DEF-123", Conta.trailerId(j("{\"trailers\":[{\"source\":\"abc_DEF-123\",\"type\":\"Trailer\"}]}")));
    }

    @Test public void trailerStreamsTemPrioridade() throws Exception {
        assertEquals("aaaaaaaaaaa", Conta.trailerId(j("{\"trailerStreams\":[{\"ytId\":\"aaaaaaaaaaa\"}],\"trailers\":[{\"source\":\"bbbbbbbbbbb\"}]}")));
    }

    @Test public void semTrailerOuInvalido() throws Exception {
        assertNull(Conta.trailerId(null));
        assertNull(Conta.trailerId(j("{}")));
        assertNull(Conta.trailerId(j("{\"trailerStreams\":[]}")));
        assertNull(Conta.trailerId(j("{\"trailerStreams\":[{\"ytId\":\"\"}],\"trailers\":[]}")));
        assertNull(Conta.trailerId(j("{\"trailerStreams\":[{\"ytId\":\"a b'; alert(1)\"}]}")));   // nunca entra no HTML do player
    }
}
