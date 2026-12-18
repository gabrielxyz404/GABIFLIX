package io.github.gabrielxyz404.gabiflix;

import android.content.Context;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/**
 * Episódio seguinte instantâneo: a meio do episódio, quando já se sabe a fonte do seguinte, faz-se em segundo plano o que o leitor faria ao abri-lo
 * (o hash do ficheiro, que também acorda o link do debrid, a pesquisa de legendas e o descarregamento das PT e das referências) e, se não houver PT
 * e o aparelho traduz, a tradução da inglesa. Fica tudo em memória (o leitor seguinte abre no mesmo processo) e a tradução no sítio de sempre;
 * o leitor seguinte usa-o em vez de voltar à rede. Com cuidado: devagar, só com o filme a tocar bem, e nada que demore mais do que o episódio.
 * Nunca guarda nem regista endereços (têm chaves).
 */
final class NextPrep {
    private NextPrep() {}

    static final class Entry {
        final String url, videoId;
        volatile SubtitleSync.VideoHash vh;
        volatile SubtitleSync.SearchResult sr;
        final ConcurrentHashMap<String, byte[]> bytes = new ConcurrentHashMap<>();
        volatile boolean done;
        final long at = SystemClock.elapsedRealtime();
        Entry(String url, String videoId) { this.url = url; this.videoId = videoId; }
    }

    /** só um episódio preparado de cada vez; caduca ao fim de 3 h (os links do debrid também) */
    private static volatile Entry cur;
    private static final long MAX_AGE_MS = 3 * 3_600_000L;
    private static final int MAX_BYTES = 2_000_000;

    interface Log { void on(String m); }

    /** começa a preparar (uma vez por fonte); busy = o filme atual está a encher o buffer (espera) ou o leitor fechou (pára) */
    static synchronized void start(Context c, String type, String videoId, String url, String subsBase, List<SubtitleAddons.Addon> acct,
                                   BooleanSupplier busy, BooleanSupplier gone, boolean translate, Log log) {
        if (url == null || videoId == null) return;
        Entry e = cur;
        if (e != null && e.url.equals(url) && e.videoId.equals(videoId)) return;
        final Entry n = new Entry(url, videoId);
        cur = n;
        final Context app = c.getApplicationContext();
        Thread t = new Thread(() -> {
            long t0 = SystemClock.elapsedRealtime();
            try {
                n.vh = SubtitleSync.computeHashTimeboxed(url, 25000);
                String fname = SubtitleSync.fileNameOf(url, n.vh);
                if (gone.getAsBoolean()) return;
                SubtitleSync.SearchResult sr = null;
                String extras = SubtitleSync.extras(n.vh, fname);
                if (!extras.isEmpty()) sr = SubtitleAddons.search(subsBase, type, videoId, extras, fname, acct);
                if (sr == null || sr.pt.isEmpty()) {
                    SubtitleSync.SearchResult plain = SubtitleAddons.search(subsBase, type, videoId, "", fname, acct);
                    if (sr == null) sr = plain;
                    else {
                        sr.pt.addAll(plain.pt);
                        if (sr.refs.isEmpty()) { sr.refs.addAll(plain.refs); sr.refsAssumed = plain.refsAssumed; }
                        if (sr.en.isEmpty()) sr.en.addAll(plain.en);
                        if (!sr.ok) sr.ok = plain.ok;
                    }
                }
                n.sr = sr;
                // as mesmas que o leitor descarrega: até MAX_PT PT humanas e as referências que contam (não as de palpite), uma de cada vez
                ArrayList<String> want = new ArrayList<>();
                int pt = 0;
                for (SubtitleSync.Found f : sr.pt) if (!f.ai && pt < SubtitlePre.MAX_PT) { want.add(f.url); pt++; }
                if (!sr.refsAssumed) for (SubtitleSync.Found f : sr.refs) want.add(f.url);
                for (String u : want) {
                    if (!calm(busy, gone)) return;
                    try {
                        byte[] b = HttpFetch.get(u, 8000, 12000, 15000);
                        if (b != null && b.length <= MAX_BYTES) n.bytes.put(u, b);
                    } catch (Exception ignored) {}
                }
                log.on("próximo episódio preparado: hash " + (n.vh.hash != null ? "sim" : "não") + ", PT=" + pt + ", referências=" + sr.refs.size() + ", " + n.bytes.size()
                        + " legendas em memória, " + (SystemClock.elapsedRealtime() - t0) / 1000 + " s");
                n.done = true;
                if (pt == 0 && translate && !sr.en.isEmpty() && calm(busy, gone)) pretranslate(app, n, sr, busy, gone, log);
            } catch (Throwable th) { log.on("próximo episódio: a preparação falhou (" + th.getClass().getSimpleName() + ")"); }
        }, "gf-proximo-prep");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /** sem PT para o seguinte: traduz já a inglesa que casa com o ficheiro (só essa: prova a versão), para entrar logo ao abrir */
    private static void pretranslate(Context c, Entry n, SubtitleSync.SearchResult sr, BooleanSupplier busy, BooleanSupplier gone, Log log) {
        String en = null;
        for (SubtitleSync.Found f : sr.en) {
            if (!f.hashMatch) continue;
            try { byte[] b = HttpFetch.get(f.url, 8000, 12000, 15000); String t = b == null ? null : SubtitleText.decode(b); if (TradutorRegras.isEnglishSrt(t)) { en = t; break; } } catch (Exception ignored) {}
        }
        if (en == null) { log.on("próximo episódio: sem inglesa que case com o ficheiro; traduz-se ao abrir"); return; }
        long t0 = SystemClock.elapsedRealtime();
        try {
            String ver = TradutorModelo.version(TradutorFlow.modelDir(c));
            if (ver == null) { log.on("próximo episódio: o tradutor ainda não está descarregado; traduz-se ao abrir"); return; }
            String pt = TradutorFlow.translateNow(c, en, false, () -> gone.getAsBoolean());
            if (pt == null) return;
            TradutorFlow.storeTranslation(c, n.videoId, en, "bergamot-enpt-" + ver, pt);
            log.on("próximo episódio: legenda traduzida pronta antes de abrir (" + (SystemClock.elapsedRealtime() - t0) / 1000 + " s)");
        } catch (Throwable th) { log.on("próximo episódio: a tradução antecipada falhou (" + th.getClass().getSimpleName() + ")"); }
    }

    /** espera que o filme atual esteja a tocar bem (no máximo 2 min); false = o leitor fechou */
    private static boolean calm(BooleanSupplier busy, BooleanSupplier gone) {
        for (int i = 0; i < 600 && busy.getAsBoolean(); i++) { if (gone.getAsBoolean()) return false; SystemClock.sleep(200); }
        SystemClock.sleep(300);   // devagar: é a mesma ligação que está a trazer o filme
        return !gone.getAsBoolean();
    }

    private static Entry fresh(String url) {
        Entry e = cur;
        if (e == null || url == null || !e.url.equals(url)) return null;
        if (SystemClock.elapsedRealtime() - e.at > MAX_AGE_MS) { cur = null; return null; }
        return e;
    }

    /** o leitor que abre: o hash já calculado (null = calcula) */
    static SubtitleSync.VideoHash hash(String url) { Entry e = fresh(url); return e == null ? null : e.vh; }
    /** a pesquisa já feita para este título e ficheiro (null = pesquisa) */
    static SubtitleSync.SearchResult search(String url, String videoId) { Entry e = fresh(url); return e == null || !e.done || !e.videoId.equals(videoId) ? null : e.sr; }
    /** uma legenda já descarregada (null = descarrega); fica disponível uma só vez */
    static byte[] bytes(String u) { Entry e = cur; return e == null || u == null ? null : e.bytes.remove(u); }
}
