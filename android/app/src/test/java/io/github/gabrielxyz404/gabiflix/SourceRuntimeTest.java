package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.*;

import org.junit.Test;

/** v4/B2: a duração "runtime" da ficha ("148 min", "2h 10min", "1h") */
public class SourceRuntimeTest {
    @Test public void minutosHorasEVazio() {
        assertEquals(148 * 60_000L, SourceResolver.parseRuntimeMs("148 min"));
        assertEquals(130 * 60_000L, SourceResolver.parseRuntimeMs("2h 10min"));
        assertEquals(60 * 60_000L, SourceResolver.parseRuntimeMs("1h"));
        assertEquals(45 * 60_000L, SourceResolver.parseRuntimeMs("45"));
        assertEquals(0, SourceResolver.parseRuntimeMs(""));
        assertEquals(0, SourceResolver.parseRuntimeMs(null));
        assertEquals(0, SourceResolver.parseRuntimeMs("sem duração"));
    }
}
