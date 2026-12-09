package io.github.gabrielxyz404.gabiflix;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** As fontes para onde passar quando a atual é outra versão do filme, da melhor para a pior (a decisão de ser outra versão está em {@link SourceVersion}). */
final class SourceSwap {
    private SourceSwap() {}

    /**
     * Da mesma qualidade (EpisodeFlow.similarity >= 0), ainda não tentadas, sem marca de outra versão no nome (o título do catálogo desculpa as marcas que ele próprio traz),
     * de preferência de outro addon/grupo (o mesmo grupo serviu o recorte errado); o mesmo ficheiro com outro link fica de fora. Empates mantêm a ordem de chegada.
     */
    static List<EpisodeFlow.Src> ranked(EpisodeFlow.Src cur, List<EpisodeFlow.Src> cands, Set<String> triedIds, Set<String> triedUrls, String catalogTitle) {
        List<EpisodeFlow.Src> out = new ArrayList<>();
        List<Integer> scores = new ArrayList<>();
        for (EpisodeFlow.Src c : cands) {
            if (c.url.isEmpty() || triedUrls.contains(c.url) || triedIds.contains(EpisodeFlow.identity(c))) continue;
            int sim = EpisodeFlow.similarity(cur, c);
            if (sim < 0) continue;
            int s = 0;
            if (!SourceVersion.versionMark(c.name + " " + c.title + " " + c.filename, catalogTitle).isEmpty()) s -= 200;
            if (!cur.addon.equals(c.addon)) s += 25;
            String gc = EpisodeFlow.groupOf(cur), gd = EpisodeFlow.groupOf(c);
            if (!gc.isEmpty() && !gc.equals(gd)) s += 30;
            if (cur.size > 0 && c.size > 0 && c.size == cur.size) s -= 100;
            s += sim / 4;
            if (s < -150) continue;
            int at = out.size();
            while (at > 0 && scores.get(at - 1) < s) at--;   // inserção estável
            out.add(at, c);
            scores.add(at, s);
        }
        return out;
    }
}
