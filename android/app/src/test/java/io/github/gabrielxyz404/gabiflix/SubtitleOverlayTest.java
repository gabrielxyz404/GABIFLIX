package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.*;

import org.junit.Test;

public class SubtitleOverlayTest {
    static String srt(String... cues) {   // "início-fim texto" em ms
        StringBuilder sb = new StringBuilder();
        int n = 1;
        for (String c : cues) {
            String[] p = c.split(" ", 2), t = p[0].split("-");
            sb.append(n++).append('\n').append(ts(Long.parseLong(t[0]))).append(" --> ").append(ts(Long.parseLong(t[1]))).append('\n').append(p[1]).append("\n\n");
        }
        return sb.toString();
    }
    static String ts(long ms) { return String.format("%02d:%02d:%02d,%03d", ms / 3600000, ms / 60000 % 60, ms / 1000 % 60, ms % 1000); }

    @Test public void shortOverlapReplacesInsteadOfStacking() {
        SubtitleOverlay o = SubtitleOverlay.parse(srt("1000-3500 Primeira", "3300-6000 Segunda"));
        assertEquals("Primeira", o.at(3200));
        assertEquals("Segunda", o.at(3400));   // antes: "Primeira\nSegunda" (a primeira subia e sumia)
    }

    @Test public void longOverlapStillStacks() {   // canção de 20 s com diálogo por baixo
        SubtitleOverlay o = SubtitleOverlay.parse(srt("1000-21000 ♪ Canção ♪", "5000-8000 Fala"));
        assertEquals("♪ Canção ♪\nFala", o.at(6000));
    }

    @Test public void sameStartStacks() {   // duas pessoas ao mesmo tempo
        SubtitleOverlay o = SubtitleOverlay.parse(srt("1000-4000 - Olá", "1050-4000 - Adeus"));
        assertEquals("- Olá\n- Adeus", o.at(2000));
    }
}
