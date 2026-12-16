package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;

public class SubLangTest {
    private static int pick(String... names) {
        int[] ids = new int[names.length];
        HashSet<Integer> emb = new HashSet<>();
        for (int i = 0; i < ids.length; i++) { ids[i] = i == 0 ? -1 : i + 2; emb.add(ids[i]); }
        return SubLang.pickEnglish(ids, names, emb);
    }

    @Test public void recognisesTheNamesVlcGives() {
        // "eng / SRT - [English]" é o nome visto no telemóvel real (16/12/2026)
        for (String n : new String[]{"eng / SRT - [English]", "Track 1 - [English]", "English (SDH)", "Inglês"}) assertTrue(n, SubLang.isEnglish(n));
        for (String n : new String[]{null, "Disable", "Track 1 - [Português]", "Track 2 - [French]", "Bengali", "Slovenian"}) assertTrue(String.valueOf(n), !SubLang.isEnglish(n));
    }

    @Test public void fullBeforeSdhAndNeverForced() {
        assertEquals(3, pick("Disable", "eng / SRT - [English]"));
        assertEquals(4, pick("Disable", "English SDH - [English]", "Track 2 - [English]"));
        assertEquals(3, pick("Disable", "English SDH - [English]"));
        assertEquals(SubLang.NONE, pick("Disable", "Forced - [English]", "Track 2 - [French]"));
    }

    @Test public void onlyTracksOfTheFile() {
        assertEquals(SubLang.NONE, SubLang.pickEnglish(new int[]{-1, 9}, new String[]{"Disable", "Track 1 - [English]"}, new HashSet<>(Arrays.asList(3))));
    }
}
