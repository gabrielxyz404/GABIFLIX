package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.file.Files;

public class LocalSubsTest {
    private static JSONObject sub(String path, String lang) throws Exception { return new JSONObject().put("path", path).put("lang", lang).put("name", "Filme 1080p"); }

    @Test public void separaPorLinguaELeDoDisco() throws Exception {
        File d = Files.createTempDirectory("subs").toFile(), pt = new File(d, "legenda nº 1.srt"), en = new File(d, "en.srt"), de = new File(d, "de.srt");
        for (File f : new File[]{pt, en, de}) Files.write(f.toPath(), f.getName().getBytes("UTF-8"));
        SubtitleSync.SearchResult r = LocalSubs.parse(new JSONArray().put(sub(pt.getPath(), "pt-BR")).put(sub(en.toURI().toString(), "eng")).put(sub("file://" + de.getPath(), "de"))
                .put(sub(en.getPath(), "kor")).put(sub(d + "/falta.srt", "por")).toString());
        assertTrue(r.ok);
        assertEquals(1, r.pt.size());
        assertEquals(1, r.en.size());
        assertEquals(1, r.of("en").size());
        assertEquals(1, r.of("de").size());
        assertEquals("Filme 1080p", r.pt.get(0).rel);
        assertEquals(pt.getName(), new String(LocalSubs.read(r.pt.get(0).url), "UTF-8"));   // espaço e acento no nome
        assertEquals(pt, LocalSubs.file("file://" + pt.getPath()));
    }

    @Test public void semLegendasOuJsonEstragado() {
        for (String s : new String[]{null, "", "[]", "{", "[1,null]"}) { SubtitleSync.SearchResult r = LocalSubs.parse(s); assertTrue(r.pt.isEmpty() && r.en.isEmpty()); }
    }

    @Test public void marcaDeOffline() {
        for (Object v : new Object[]{1, "1", true, "true"}) assertTrue(LocalSubs.isOffline(v, "https://x/f.mkv"));
        assertTrue(LocalSubs.isOffline(null, "file:///a/f.mkv"));
        for (Object v : new Object[]{null, 0, "0", false, ""}) assertFalse(LocalSubs.isOffline(v, "https://x/f.mkv"));
    }
}
