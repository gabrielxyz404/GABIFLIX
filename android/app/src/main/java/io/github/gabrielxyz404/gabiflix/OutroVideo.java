package io.github.gabrielxyz404.gabiflix;

import android.os.SystemClock;

import java.util.List;
import java.util.Set;

/** O vídeo aberto é de outro episódio ou de outra série (SubtitleSync.otherVideo): procura, nas outras fontes do título, o ficheiro que é mesmo ele. O mesmo no Android e no motor do Windows; gémeo no Mac em PlayerFlow.swapOther. */
final class OutroVideo {
    private OutroVideo() {}
    interface Say { void log(String s); }
    interface Stop { boolean is(); }

    /** quantos ficheiros de outras fontes se abrem à procura do vídeo certo (4 de cada vez, só o índice da legenda de cada um) */
    private static final int PROBES = 12;

    /** o ficheiro certo, ou null. Só com prova: a legenda de dentro bate com uma do título, ou (sem legenda de dentro) a duração bate e a deste não. Nunca na thread da tela */
    static EpisodeFlow.Src find(EpisodeFlow.Src cur, List<EpisodeFlow.Src> found, Set<String> triedIds, Set<String> triedUrls, String catalogTitle,
                                List<long[]> ptStarts, long[] ends, int[] fps, long realMs, Stop stop, Say say) {
        List<EpisodeFlow.Src> order = SourceSwap.otherVideo(cur, found, triedIds, triedUrls, catalogTitle, PROBES);
        boolean curFits = realMs <= 0 || SourceVersion.explainedByAnySub(realMs, ends, fps);
        EpisodeFlow.Src pick = null, byLen = null;
        for (int from = 0; from < order.size() && pick == null && !stop.is(); from += 4) {
            List<EpisodeFlow.Src> lot = order.subList(from, Math.min(order.size(), from + 4));
            int[] v = probe(lot, ptStarts, ends, fps, from, stop, say);
            for (int i = 0; i < v.length; i++) {
                if (v[i] == 2 && pick == null) pick = lot.get(i);
                if (v[i] == 1 && byLen == null && !curFits) byLen = lot.get(i);
            }
        }
        if (pick == null) pick = byLen;
        say.log("vídeo errado: " + found.size() + " fontes, " + order.size() + " a experimentar, escolhida=" + (pick == null ? "nenhuma" : pick.addon + " | " + pick.filename));
        return pick;
    }

    /** 2 = a legenda de dentro bate com uma do título; 1 = sem legenda de dentro, mas a duração bate; 0 = não se sabe; -1 = também é outro vídeo */
    private static int[] probe(final List<EpisodeFlow.Src> lot, final List<long[]> ptStarts, final long[] ends, final int[] fps, int from, final Stop stop, Say say) {
        final int[] v = new int[lot.size()];
        final long end = SystemClock.uptimeMillis() + 9000;
        Thread[] th = new Thread[v.length];
        for (int i = 0; i < v.length; i++) {
            final int k = i;
            final String u = lot.get(i).url;
            th[i] = new Thread(() -> {
                EmbeddedSubs.Src es = EmbeddedSubs.source(u);
                if (es == null) return;
                try {
                    EmbeddedSubs.Out o = EmbeddedSubs.foreignStarts(es, () -> stop.is() || SystemClock.uptimeMillis() > end, end, m -> {});
                    if (o.starts != null && o.starts.length >= 100) { v[k] = SourceSwap.sameVideo(o.starts, ptStarts) ? 2 : -1; return; }
                } finally { es.close(); }
                long d = SourceProbe.duration(EpisodeFlow.identity(lot.get(k)), u, Math.max(300, end - SystemClock.uptimeMillis()));
                if (d >= SourceVersion.MIN_REAL_MS && SourceVersion.explainedByAnySub(d, ends, fps)) v[k] = 1;
            }, "gf-sonda-outro");
            th[i].setDaemon(true);
            th[i].start();
        }
        for (Thread x : th) { try { x.join(Math.max(1, end + 1500 - SystemClock.uptimeMillis())); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; } }
        int[] out = v.clone();
        for (int i = 0; i < out.length; i++) say.log("vídeo errado: sonda " + (from + i + 1) + " " + EpisodeFlow.heightOf(lot.get(i)) + "p -> " + (out[i] == 2 ? "É O CERTO (legenda de dentro bate)" : out[i] == 1 ? "duração bate, sem legenda de dentro" : out[i] < 0 ? "também é outro vídeo" : "não se sabe"));
        return out;
    }
}
