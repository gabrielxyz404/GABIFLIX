package io.github.gabrielxyz404.gabiflix;

/**
 * O passo "moviehash + pesquisa de legendas" do teste de legendas, sem rede nem Android (a pesquisa entra por uma interface): provado na JVM.
 * Faz o mesmo que o player (PlayerActivity.loadSubtitlesInBackground): hash do ficheiro, pesquisa com videoHash/videoSize/filename e, se a pesquisa com hash não traz
 * nenhuma legenda PT, a pesquisa simples; e conta, com a MESMA regra do player, quantas legendas PT e quantas referências de outro idioma o addon marcou como "casa
 * com o hash" (m = f). Assim o resultado distingue "hash não calculado", "calculado e sem casamento" e "ficheiro identificado, mas sem legenda PT desse hash".
 */
final class SubTestHash {
    private SubTestHash() {}

    interface Searcher { SubtitleSync.SearchResult search(String extras); }

    static final class Outcome {
        SubtitleSync.SearchResult sr;
        boolean hashOk, sent, plainFallback;
        /** categoria curta do motivo (SubTestReport.hashReason), "" se o hash foi calculado */
        String reason = "";
        int hitsPt, hitsRef;
        /** a legenda que o teste escolhe (a primeira PT: as do hash vêm primeiro), ou null */
        SubtitleSync.Found chosen() { return sr == null || sr.pt.isEmpty() ? null : sr.pt.get(0); }
    }

    static Outcome run(SubtitleSync.VideoHash vh, String filename, Searcher s) {
        Outcome o = new Outcome();
        o.hashOk = vh != null && vh.hash != null;
        if (!o.hashOk) o.reason = SubTestReport.hashReason(vh == null ? "" : vh.error);
        String extras = SubtitleSync.extras(vh, filename);
        o.sent = o.hashOk;
        SubtitleSync.SearchResult sr = null;
        if (!extras.isEmpty()) sr = s.search(extras);
        if (sr == null || sr.pt.isEmpty()) {
            SubtitleSync.SearchResult plain = s.search("");
            o.plainFallback = true;
            if (sr == null) sr = plain;
            else {
                sr.pt.addAll(plain.pt);
                if (sr.refs.isEmpty()) { sr.refs.addAll(plain.refs); sr.refsAssumed = plain.refsAssumed; }
                if (!sr.ok) sr.ok = plain.ok;
                if (!sr.sawMatchField) sr.sawMatchField = plain.sawMatchField;
                if (sr.total == 0) sr.total = plain.total;
            }
        }
        for (SubtitleSync.Found f : sr.pt) if (f.hashMatch) o.hitsPt++;
        for (SubtitleSync.Found f : sr.refs) if (f.hashMatch) o.hitsRef++;
        o.sr = sr;
        return o;
    }

    /** copia o resultado para a linha do relatório (sem endereços: só contagens e a categoria do motivo) */
    static void fill(SubTestEngine.Row r, Outcome o, String sourceLabel) {
        r.hashTried = true;
        r.hashOk = o.hashOk;
        r.hashErr = o.reason;
        r.hashSent = o.sent;
        r.hashSrc = sourceLabel == null ? "" : sourceLabel;
        r.plainFallback = o.plainFallback;
        r.addonItems = o.sr == null ? 0 : o.sr.total;
        r.addonMatchField = o.sr != null && o.sr.sawMatchField;
        r.hashHitsPt = o.hitsPt;
        r.hashHitsRef = o.hitsRef;
        r.ptCount = o.sr == null ? 0 : o.sr.pt.size();
    }
}
