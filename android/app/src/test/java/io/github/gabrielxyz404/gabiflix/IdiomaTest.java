package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** Língua da interface: escolha por omissão, nomes de recurso (iguais aos do gerador), dicionários completos e a "língua de legendas preferida". */
public class IdiomaTest {

    @Test public void normalizar_e_sistema() {
        assertEquals("pt", IdiomaCore.normalizar("pt-PT"));
        assertEquals("en", IdiomaCore.normalizar("EN"));
        assertEquals("de", IdiomaCore.normalizar("de_AT"));
        assertNull(IdiomaCore.normalizar("it"));
        assertNull(IdiomaCore.normalizar(null));
        assertNull(IdiomaCore.normalizar(""));
        assertEquals("pt", IdiomaCore.doSistema("ja"));
        assertEquals("fr", IdiomaCore.doSistema("fr"));
        assertEquals("Deutsch", IdiomaCore.nome("de"));
        assertEquals("Português", IdiomaCore.nome("zz"));
    }

    @Test public void formatar_e_plural() {
        assertEquals("Parou em 5 min de 90 min", IdiomaCore.formatar("Parou em {0} min de {1} min", 5, 90));
        assertEquals("sem argumentos {0}", IdiomaCore.formatar("sem argumentos {0}"));
        assertTrue(IdiomaCore.singular("pt", 1));
        assertFalse(IdiomaCore.singular("pt", 0));
        assertTrue(IdiomaCore.singular("fr", 0));
        assertTrue(IdiomaCore.singular("en", 1));
        assertFalse(IdiomaCore.singular("de", 2));
        // sem Android (Idioma não iniciado) devolve o português e formata
        assertEquals("3 títulos", Idioma.n("{0} título", "{0} títulos", 3));
        assertEquals("1 título", Idioma.n("{0} título", "{0} títulos", 1));
        assertEquals("Início", Idioma.t("Início"));
    }

    @Test public void slug_igual_ao_do_gerador() {
        assertEquals("s_inicio_fc2c7", IdiomaCore.slug("Início"));
        assertEquals("s_mais_tarde_3bf99", IdiomaCore.slug("Mais Tarde"));
        assertEquals("s_imediato_dd8ce", IdiomaCore.slug("⚡ Imediato"));
        assertEquals("s_a_procurar_1f26c", IdiomaCore.slug("A procurar…"));
        assertEquals("s_t_0_e_1_96354", IdiomaCore.slug("T{0} E{1}"));
        assertEquals("s_top_10_series_hoje_no_brasil_c0543", IdiomaCore.slug("Top 10 séries hoje no Brasil"));
    }

    private static File res(String pasta) {
        for (String base : new String[]{"src/main/res/", "android/app/src/main/res/", "app/src/main/res/"}) {
            File f = new File(base + pasta + "/strings.xml");
            if (f.exists()) return f;
        }
        throw new IllegalStateException("não achei res/" + pasta + "/strings.xml (cwd " + new File(".").getAbsolutePath() + ")");
    }

    private static Map<String, String> ler(String pasta) throws Exception {
        String xml = new String(Files.readAllBytes(res(pasta).toPath()), StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("<string name=\"([^\"]+)\">(.*?)</string>").matcher(xml);
        Map<String, String> o = new LinkedHashMap<>();
        while (m.find()) o.put(m.group(1), m.group(2).replace("\\n", "\n").replace("\\'", "'").replace("\\\"", "\"").replace("\\u0020", " ")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&"));
        return o;
    }

    @Test public void dicionarios_completos_e_nomes_de_recurso_certos() throws Exception {
        Map<String, String> pt = ler("values");
        assertTrue("devia haver centenas de textos", pt.size() > 200);
        for (Map.Entry<String, String> e : pt.entrySet()) {
            String esperado = IdiomaCore.slug(e.getValue());
            assertEquals("nome do recurso de «" + e.getValue() + "»", esperado, e.getKey());
        }
        for (String l : new String[]{"en", "es", "fr", "de"}) {
            Map<String, String> o = ler("values-" + l);
            assertEquals("values-" + l + " tem os mesmos textos", new TreeSet<>(pt.keySet()), new TreeSet<>(o.keySet()));
            for (Map.Entry<String, String> e : o.entrySet()) {
                assertFalse("tradução vazia em " + l + ": " + e.getKey(), e.getValue().trim().isEmpty());
                // os argumentos {0} {1} são os mesmos
                Matcher a = Pattern.compile("\\{\\d\\}").matcher(pt.get(e.getKey())), b = Pattern.compile("\\{\\d\\}").matcher(e.getValue());
                TreeSet<String> sa = new TreeSet<>(), sb = new TreeSet<>();
                while (a.find()) sa.add(a.group());
                while (b.find()) sb.add(b.group());
                assertEquals("argumentos de " + e.getKey() + " em " + l, sa, sb);
            }
        }
    }

    private static JSONObject fixtures() throws Exception {
        for (String base : new String[]{"../../tools/idiomas/", "tools/idiomas/", "android/app/../../tools/idiomas/"}) {
            File f = new File(base + "legendas-fixtures.json");
            if (f.exists()) return new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        }
        throw new IllegalStateException("não achei tools/idiomas/legendas-fixtures.json");
    }

    @Test public void legendas_preferidas_pela_lingua() throws Exception {
        JSONObject fx = fixtures(), pref = fx.getJSONObject("preferidas");
        for (String ui : new String[]{"pt", "es", "en", "fr", "de"}) {
            JSONArray a = pref.getJSONArray(ui);
            String[] esperado = new String[a.length()];
            for (int i = 0; i < esperado.length; i++) esperado[i] = a.getString(i);
            assertArrayEquals(ui, esperado, IdiomaLegendas.preferidas(ui));
        }
        JSONArray casos = fx.getJSONArray("casos");
        for (int i = 0; i < casos.length(); i++) {
            JSONArray c = casos.getJSONArray(i);
            assertEquals(c.getString(0) + " / " + c.getString(1), c.getInt(2), IdiomaLegendas.rank(c.getString(0), c.getString(1)));
        }
        JSONArray sis = fx.getJSONArray("sistema");
        for (int i = 0; i < sis.length(); i++) assertEquals(sis.getJSONArray(i).getString(0), sis.getJSONArray(i).getString(1), IdiomaCore.doSistema(sis.getJSONArray(i).getString(0)));
        assertEquals(-1, IdiomaLegendas.rank("pt", null));
    }
}
