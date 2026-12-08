package io.github.gabrielxyz404.gabiflix;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;

/**
 * Paridade da leitura da resposta do addon de legendas (B1): SubtitleSync.parse (Android, a fonte da verdade) contra SubSync.parseSearch (Mac).
 * Casos: as respostas REAIS da sonda (tools/legendas-v4/fixtures) e variações sintéticas da marca "m" (h, H, " h ", hash, moviehash, f, i, vazio, booleano, número, ausente).
 * Uso: ParseParity fixturesDir saida.tsv ; o Swift (ParseParity.swift) escreve o mesmo formato e o resultado tem de ser byte a byte igual.
 */
public class ParseParity {
    static long fnv(String s) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            h ^= (c & 0xFF); h *= 0x100000001b3L;
            h ^= (c >> 8); h *= 0x100000001b3L;
        }
        return h;
    }
    static String hx(long v) { return String.format(Locale.ROOT, "%016x", v); }
    static String b(boolean v) { return v ? "1" : "0"; }

    static String line(String name, String json) {
        SubtitleSync.SearchResult r = SubtitleSync.parse(json.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder(name);
        sb.append("\tflags=").append(b(r.ok)).append(b(r.sawMatchField)).append(b(r.refsAssumed)).append('/').append(r.total);
        sb.append("\tpt=");
        for (SubtitleSync.Found f : r.pt) sb.append(hx(fnv(f.url))).append(':').append(b(f.hashMatch)).append(':').append(f.lang).append(':').append(hx(fnv(f.rel))).append(';');
        sb.append("\trefs=");
        for (SubtitleSync.Found f : r.refs) sb.append(hx(fnv(f.url))).append(':').append(b(f.hashMatch)).append(':').append(f.lang).append(':').append(hx(fnv(f.rel))).append(';');
        return sb.toString();
    }

    /** as variações da marca: cada item tem um url próprio (u1..) e a marca testada */
    static String variant(String markJson, String lang) {
        return "{\"subtitles\":[{\"id\":\"1\",\"lang\":\"por\",\"url\":\"http://x/u1.srt\",\"m\":\"i\"},{\"id\":\"2\",\"lang\":\"" + lang + "\",\"url\":\"http://x/u2.srt\"" + (markJson == null ? "" : ",\"m\":" + markJson)
                + ",\"subtitleFileName\":\"Filme.2020.1080p.WEB-DL.x264-GRP.srt\"},{\"id\":\"3\",\"lang\":\"eng\",\"url\":\"http://x/u3.srt\",\"m\":\"i\"}]}";
    }

    public static void main(String[] a) throws Exception {
        Path dir = Paths.get(a[0]);
        List<String> out = new ArrayList<>();
        List<Path> files;
        try (Stream<Path> s = Files.list(dir)) { files = s.filter(p -> p.toString().endsWith(".json")).sorted().collect(Collectors.toList()); }
        for (Path p : files) {
            String n = p.getFileName().toString();
            if (n.equals("manifest.json") || n.startsWith("resumo")) continue;
            out.add(line("fx:" + n, new String(Files.readAllBytes(p), StandardCharsets.UTF_8)));
        }
        String[] marks = {"\"h\"", "\"H\"", "\" h \"", "\"hash\"", "\"moviehash\"", "\"MovieHash\"", "\"f\"", "\"i\"", "\"t\"", "\"\"", "true", "1", "null", null};
        for (String lang : new String[]{"por", "pob", "eng", "spa"}) {
            for (int i = 0; i < marks.length; i++) out.add(line("syn:" + lang + ":" + i, variant(marks[i], lang)));
        }
        out.add(line("syn:vazio", "{\"subtitles\":[]}"));
        out.add(line("syn:semcampo", "{}"));
        out.add(line("syn:lixo", "nao e json"));
        Collections.sort(out);
        Files.write(Paths.get(a[1]), (String.join("\n", out) + "\n").getBytes(StandardCharsets.UTF_8));
        System.out.println("casos: " + out.size());
    }
}
