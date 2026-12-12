package io.github.gabrielxyz404.gabiflix;

/**
 * Prova (com um MKV sintético) que EmbeddedSubs.foreignStarts(..., allTracks) devolve TODAS as faixas de texto (também PT e forçadas) e que, sem allTracks, o comportamento do
 * player é exatamente o de sempre (a melhor faixa de outro idioma; nenhuma faixa em Out.tracks).   Embutidas ficheiro.mkv
 */
public class Embutidas {
    static void check(boolean ok, String m) { if (!ok) { System.err.println("FALHOU: " + m); System.exit(1); } }

    public static void main(String[] a) {
        EmbeddedSubs.Out o0 = EmbeddedSubs.foreignStarts(EmbeddedSubs.source(a[0]), () -> false, android.os.SystemClock.uptimeMillis() + 20000, m -> {}, false);
        check(o0.why.isEmpty() && o0.starts != null && o0.starts.length == 300 && "eng".equals(o0.lang) && o0.tracks.isEmpty() && o0.ptEmb == 3, "comportamento do player mudou");
        EmbeddedSubs.Out o1 = EmbeddedSubs.foreignStarts(EmbeddedSubs.source(a[0]), () -> false, android.os.SystemClock.uptimeMillis() + 20000, m -> {}, true);
        check(o1.why.isEmpty() && o1.starts != null && o1.starts.length == 300 && "eng".equals(o1.lang) && o1.ptEmb == 3, "a escolha de sempre mudou com allTracks");
        check(o1.tracks.size() == 4, "faixas: " + o1.tracks.size());
        check(o1.tracks.get(1).pt && o1.tracks.get(1).starts.length == 300, "PT embutida");
        check(o1.tracks.get(2).forced && o1.tracks.get(2).starts.length == 100, "forçada");
        System.out.println("embutidas OK: sem allTracks igual ao player; com allTracks " + o1.tracks.size() + " faixas");
    }
}
