package io.github.gabrielxyz404.gabiflix;

import java.nio.charset.StandardCharsets;

/** Prova na JVM (sem rede): com o addon a mandar m="i" (nenhuma legenda casa com o hash) o v5 continua a receber até 3 legendas de outro idioma para o CONSENSO (consRefs), sem as tratar como verdade de tempo (refs vazio). */
public class RefParseTest {
    static int fails = 0;
    static void check(boolean ok, String msg) { System.out.println((ok ? "OK     " : "FALHA  ") + msg); if (!ok) fails++; }
    static String it(int n, String lang, String m, String name) { return "{\"id\":\"" + n + "\",\"lang\":\"" + lang + "\",\"url\":\"http://x/" + n + ".srt\",\"m\":\"" + m + "\",\"subtitleFileName\":\"" + name + "\"}"; }

    public static void main(String[] a) {
        // Rocky IV real: 5 PT e várias EN, todas m="i"
        StringBuilder sb = new StringBuilder("{\"subtitles\":[");
        sb.append(it(1, "por", "i", "Rocky.IV.1985.DvDrip")).append(',').append(it(2, "pob", "i", "Rocky 4 BluRay"));
        sb.append(',').append(it(3, "spa", "i", "Rocky IV 1080p BluRay x264")).append(',').append(it(4, "eng", "i", "Rocky.IV.1985.DvDrip-aXXo"));
        sb.append(',').append(it(5, "eng", "i", "Rocky.IV.1985.1080p.BluRay.x264-CiNEFiLE")).append(',').append(it(6, "eng", "i", "Rocky 4")).append(',').append(it(7, "eng", "i", "Rocky IV (1985)")).append("]}");
        SubtitleSync.SearchResult r = SubtitleSync.parse(sb.toString().getBytes(StandardCharsets.UTF_8), "Rocky.IV.1985.1080p.BluRay.x264-CiNEFiLE.mkv");
        check(r.ok && r.sawMatchField, "o addon mandou o campo m");
        check(r.refs.isEmpty() && !r.refsAssumed, "sem hash: refs (verdade de tempo) vazio, sem palpite");
        check(r.consRefs.size() == 3, "consRefs: 3 referências para o consenso (" + r.consRefs.size() + ")");
        boolean allEng = true; for (SubtitleSync.Found f : r.consRefs) if (!f.lang.equals("eng")) allEng = false;
        check(allEng, "as 3 são inglês (inglês antes de espanhol)");
        check(r.consRefs.size() > 0 && r.consRefs.get(0).url.endsWith("/5.srt"), "a release mais parecida (BluRay CiNEFiLE) vem primeiro");
        check(r.pt.size() == 2, "as 2 PT continuam a vir");
        // com uma referência do hash: contam para o limite de 3
        String h = "{\"subtitles\":[" + it(1, "por", "i", "a") + "," + it(2, "eng", "h", "b") + "," + it(3, "eng", "i", "c") + "," + it(4, "eng", "i", "d") + "," + it(5, "eng", "i", "e") + "]}";
        r = SubtitleSync.parse(h.getBytes(StandardCharsets.UTF_8), null);
        check(r.refs.size() == 1 && r.refs.get(0).hashMatch, "1 referência com hash");
        check(r.consRefs.size() == 2 && !r.consRefs.contains(r.refs.get(0)), "mais 2 só para o consenso (total 3), sem repetir a do hash");
        // só PT: não há nenhuma outra
        r = SubtitleSync.parse(("{\"subtitles\":[" + it(1, "por", "i", "a") + "," + it(2, "pob", "i", "b") + "]}").getBytes(StandardCharsets.UTF_8), null);
        check(r.refs.isEmpty() && r.consRefs.isEmpty(), "só PT: sem referências nenhumas");
        System.out.println(fails == 0 ? "tudo certo" : fails + " falhas");
        System.exit(fails == 0 ? 0 : 1);
    }
}
