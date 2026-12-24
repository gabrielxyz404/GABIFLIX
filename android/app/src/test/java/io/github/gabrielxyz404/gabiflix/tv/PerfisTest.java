package io.github.gabrielxyz404.gabiflix.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** Perfis da TV: lista em memória (até 5), perfil em uso, o que acontece ao apagar o que está em uso, e os avatares. */
public class PerfisTest {
    @After public void limpa() { Perfis.clear(); }

    private static JSONObject p(String id, String name) { return Perfis.make(id, name, "a" + (1 + Math.abs(id.hashCode()) % 12), "auto", "", "pt"); }

    @Test public void listaEPerfilEmUso() {
        List<JSONObject> l = new ArrayList<>();
        l.add(p("p1", "Gabriel")); l.add(p("p2", "Namorada"));
        Perfis.fake(l);
        assertTrue(Perfis.loaded());
        assertEquals(2, Perfis.list().size());
        assertNull(Perfis.id());
        assertFalse(Perfis.has());
        Perfis.setCurrentForTest(Perfis.find("p2"));
        assertEquals("p2", Perfis.id());
        assertEquals("Namorada", Perfis.current().optString("name"));
    }

    @Test public void apagarOPerfilEmUsoDeixaSemPerfil() {
        List<JSONObject> l = new ArrayList<>();
        l.add(p("p1", "A")); l.add(p("p2", "B"));
        Perfis.fake(l);
        Perfis.setCurrentForTest(Perfis.find("p1"));
        Perfis.removed("p2");   // outro perfil: o em uso fica
        assertEquals("p1", Perfis.id());
        assertEquals(1, Perfis.list().size());
        Perfis.removed("p1");
        assertNull(Perfis.id());
        assertEquals(0, Perfis.list().size());
    }

    @Test public void perfilApagadoNoutroAparelhoSaiDeUso() {
        List<JSONObject> l = new ArrayList<>();
        l.add(p("p1", "A"));
        Perfis.fake(l);
        Perfis.setCurrentForTest(Perfis.find("p1"));
        List<JSONObject> depois = new ArrayList<>();
        depois.add(p("p9", "Outro"));
        Perfis.fake(depois);   // a lista nova já não tem o p1
        assertNull(Perfis.id());
    }

    @Test public void adicionarGuardaNaLista() {
        Perfis.fake(new ArrayList<>());
        for (int i = 0; i < Perfis.MAX; i++) Perfis.added(p("x" + i, "N" + i));
        assertEquals(5, Perfis.list().size());
        assertEquals("N3", Perfis.find("x3").optString("name"));
    }

    @Test public void sairDaContaLimpaTudo() {
        Perfis.fake(new ArrayList<>(java.util.Collections.singletonList(p("p1", "A"))));
        Perfis.setCurrentForTest(Perfis.find("p1"));
        Perfis.clear();
        assertFalse(Perfis.has());
        assertFalse(Perfis.loaded());
        assertEquals(0, Perfis.list().size());
    }

    @Test public void avataresSaoDozeEIndiceSeguro() {
        assertEquals(12, Avatars.IDS.length);
        assertEquals(0, Avatars.index("a1"));
        assertEquals(11, Avatars.index("a12"));
        assertEquals(0, Avatars.index("lixo"));
        assertEquals(11, Avatars.index("a99"));
        assertEquals(0, Avatars.index("a0"));
    }

    @Test public void linguasDoPerfil() {
        assertEquals(6, Perfis.APP_LANGS.length);
        assertEquals("auto", Perfis.APP_LANGS[0]);
        assertEquals(7, Perfis.MEDIA_LANGS.length);
        assertEquals("", Perfis.MEDIA_LANGS[0]);
        assertEquals("Deutsch", Perfis.appLangLabel("de"));
    }

    @Test public void mudarSoOAudioGuardaORestoEDesfazSemPisarOMaisNovo() {
        List<JSONObject> l = new ArrayList<>();
        l.add(Perfis.make("p1", "Gabriel", "a3", "de", "pt", "en")); l.add(p("p2", "B"));
        Perfis.fake(l);
        Perfis.setCurrentForTest(Perfis.find("p1"));
        assertEquals("pt", Perfis.putAudio("p1", "fr", null));
        JSONObject now = Perfis.current();
        assertEquals("fr", now.optString("audioLang"));
        assertEquals("Gabriel", now.optString("name"));
        assertEquals("a3", now.optString("avatar"));
        assertEquals("de", now.optString("appLang"));
        assertEquals("en", now.optString("subLang"));
        assertEquals("fr", Perfis.find("p1").optString("audioLang"));
        // a gravação de «fr» falhou, mas entretanto escolheu-se «it»: não se desfaz
        Perfis.putAudio("p1", "it", null);
        assertNull(Perfis.putAudio("p1", "pt", "fr"));
        assertEquals("it", Perfis.current().optString("audioLang"));
        assertEquals("it", Perfis.putAudio("p1", "pt", "it"));
        assertEquals("pt", Perfis.current().optString("audioLang"));
        assertNull(Perfis.putAudio("nao-existe", "en", null));
    }

    @Test public void trocarLinguaSemContextoNaoRebenta() {
        assertFalse(Tr.setLang("de"));
        assertEquals("pt", Tr.lang());
        assertFalse(Tr.setLang("auto"));
    }

    @Test public void mudarSoUmaLinguaEDesfazerSemPisarAEscolhaNova() {
        List<JSONObject> l = new ArrayList<>();
        l.add(p("p1", "Gabriel"));
        Perfis.fake(l);
        Perfis.setCurrentForTest(Perfis.find("p1"));
        assertEquals("pt", Perfis.put("p1", "subLang", "de", null));
        assertEquals("de", Perfis.current().optString("subLang"));
        assertEquals("auto", Perfis.current().optString("appLang"));
        assertNull(Perfis.put("p1", "subLang", "pt", "en"));   // já não está «en»: não mexe
        assertEquals("de", Perfis.find("p1").optString("subLang"));
        assertNull(Perfis.put("outro", "subLang", "pt", null));
    }
}
