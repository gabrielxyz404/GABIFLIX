package io.github.gabrielxyz404.gabiflix;

import android.content.Context;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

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
    /** interface própria: java.util.function.BooleanSupplier só existe a partir do Android 7 (API 24) */
    interface Flag { boolean get(); }

    /** começa a preparar (uma vez por fonte); busy = o filme atual está a encher o buffer (espera) ou o leitor fechou (pára) */
    static synchronized void start(Context c, String type, String videoId, String url, String curId, String curUrl, String subsBase, List<SubtitleAddons.Addon> acct,
                                   Flag busy, Flag gone, String lang, boolean translate, Log log) {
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
                if (gone.get()) return;
                SubtitleSync.SearchResult sr = null;
                String extras = SubtitleSync.extras(n.vh, fname);
                if (!extras.isEmpty()) sr = SubtitleAddons.search(subsBase, type, videoId, extras, fname, acct);
                if (sr == null || sr.pt.isEmpty() || sr.of(lang).isEmpty()) {
                    SubtitleSync.SearchResult plain = SubtitleAddons.search(subsBase, type, videoId, "", fname, acct);
                    if (sr == null) sr = plain;
                    else {
                        if (sr.pt.isEmpty()) sr.pt.addAll(plain.pt);
                        if (sr.refs.isEmpty()) { sr.refs.addAll(plain.refs); sr.refsAssumed = plain.refsAssumed; }
                        if (sr.en.isEmpty()) sr.en.addAll(plain.en);
                        sr.addOthers(plain);
                        if (!sr.ok) sr.ok = plain.ok;
                    }
                }
                n.sr = sr;
                // as mesmas que o leitor descarrega: até MAX_PT humanas da língua das legendas e as referências que contam (não as de palpite), uma de cada vez
                ArrayList<String> want = new ArrayList<>();
                int pt = 0;
                for (SubtitleSync.Found f : sr.of(lang)) if (!f.ai && pt < ("pt".equals(lang) ? SubtitlePre.MAX_PT : SubtitlePre.MAX_DE)) { want.add(f.url); pt++; }
                if (!sr.refsAssumed) for (SubtitleSync.Found f : sr.refs) want.add(f.url);
                for (String u : want) {
                    if (!calm(busy, gone)) return;
                    try {
                        byte[] b = HttpFetch.get(u, 8000, 12000, 15000);
                        if (b != null && b.length <= MAX_BYTES) n.bytes.put(u, b);
                    } catch (Exception ignored) {}
                }
                log.on("próximo episódio preparado: hash " + (n.vh.hash != null ? "sim" : "não") + ", " + lang.toUpperCase(java.util.Locale.ROOT) + "=" + pt + ", referências=" + sr.refs.size() + ", " + n.bytes.size()
                        + " legendas em memória, " + (SystemClock.elapsedRealtime() - t0) / 1000 + " s");
                n.done = true;
                if (calm(busy, gone)) intro(app, n, curId, curUrl, busy, gone, log);
                if (pt == 0 && translate && !sr.en.isEmpty() && calm(busy, gone)) pretranslate(app, n, sr, lang, busy, gone, log);
            } catch (Throwable th) { log.on("próximo episódio: a preparação falhou (" + th.getClass().getSimpleName() + ")"); }
        }, "gf-proximo-prep");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /** sem legenda da língua para o seguinte: traduz já a inglesa que casa com o ficheiro (só essa: prova a versão), para entrar logo ao abrir */
    private static void pretranslate(Context c, Entry n, SubtitleSync.SearchResult sr, String lang, Flag busy, Flag gone, Log log) {
        String en = null;
        for (SubtitleSync.Found f : sr.en) {
            if (!f.hashMatch) continue;
            try { byte[] b = HttpFetch.get(f.url, 8000, 12000, 15000); String t = b == null ? null : SubtitleText.decode(b); if (TradutorRegras.isEnglishSrt(t)) { en = t; break; } } catch (Exception ignored) {}
        }
        if (en == null) { log.on("próximo episódio: sem inglesa que case com o ficheiro; traduz-se ao abrir"); return; }
        long t0 = SystemClock.elapsedRealtime();
        try {
            String ver = TradutorModelo.version(TradutorFlow.modelDir(c, lang));
            if (ver == null) { log.on("próximo episódio: o tradutor ainda não está descarregado; traduz-se ao abrir"); return; }
            String pt = TradutorFlow.translateNow(c, en, lang, false, () -> gone.get());
            if (pt == null) return;
            TradutorFlow.storeTranslation(c, n.videoId, en, TradutorFlow.engineId(lang, ver), pt);
            log.on("próximo episódio: legenda traduzida pronta antes de abrir (" + (SystemClock.elapsedRealtime() - t0) / 1000 + " s)");
        } catch (Throwable th) { log.on("próximo episódio: a tradução antecipada falhou (" + th.getClass().getSimpleName() + ")"); }
    }

    /** quanto do início de cada episódio se ouve para achar a abertura */
    static final long INTRO_CAP_MS = 5 * 60_000L;

    /**
     * «Saltar abertura»: ouve os primeiros minutos do seguinte (a captura de áudio do acerto, noutro processo) e procura a abertura da temporada;
     * sem abertura guardada, compara com o episódio anterior (o que está a tocar, ou o último ouvido) e guarda o trecho comum.
     */
    private static void intro(Context c, Entry n, String curId, String curUrl, Flag busy, Flag gone, Log log) {
        String season = IntroStore.seasonKey(n.videoId);
        if (season == null || IntroStore.range(c, n.videoId) != null) return;
        long t0 = SystemClock.elapsedRealtime();
        IntroFinder.Print next = listen(c, n.url, busy, gone, log);
        if (next == null) return;
        IntroFinder.Print known = IntroStore.intro(c, season);
        if (known != null) {
            IntroFinder.Match m = IntroFinder.common(next, known, Math.min(IntroFinder.MIN_INTRO_FRAMES, Math.max(80, known.size() * 6 / 10)));
            if (m != null) {
                IntroStore.putRange(c, n.videoId, ms(m.aStartS()), ms(m.aEndS()));
                log.on("abertura do próximo episódio: " + fmt(m.aStartS()) + "-" + fmt(m.aEndS()) + " (abertura da temporada, " + (SystemClock.elapsedRealtime() - t0) / 1000 + " s)");
            } else log.on("abertura do próximo episódio: não a encontrei nos primeiros " + INTRO_CAP_MS / 60000 + " min");
            return;
        }
        // sem abertura guardada: o par com o episódio anterior
        IntroFinder.Print prev = null; String prevId = null;
        Object[] last = IntroStore.last(c, season);
        if (last != null && !n.videoId.equals(last[0])) { prevId = (String) last[0]; prev = (IntroFinder.Print) last[1]; }
        else if (curId != null && curUrl != null && season.equals(IntroStore.seasonKey(curId)) && calm(busy, gone)) { prevId = curId; prev = listen(c, curUrl, busy, gone, log); }
        if (prev == null) { IntroStore.putLast(c, season, n.videoId, next); return; }
        IntroFinder.Match m = IntroFinder.common(prev, next, IntroFinder.MIN_INTRO_FRAMES);
        if (m == null) {
            IntroStore.putLast(c, season, n.videoId, next);   // o próximo par tenta com este
            log.on("abertura: sem trecho comum entre os dois episódios (" + (SystemClock.elapsedRealtime() - t0) / 1000 + " s)");
            return;
        }
        IntroStore.putIntro(c, season, IntroFinder.slice(prev, m.aStart, m.len));
        IntroStore.putRange(c, prevId, ms(m.aStartS()), ms(m.aEndS()));
        IntroStore.putRange(c, n.videoId, ms(m.bStartS()), ms(m.bEndS()));
        IntroStore.dropLast(c, season);
        log.on("abertura encontrada: " + m + "; o próximo episódio salta " + fmt(m.bStartS()) + "-" + fmt(m.bEndS()) + " (" + (SystemClock.elapsedRealtime() - t0) / 1000 + " s)");
    }

    /** a impressão dos primeiros minutos de um endereço; pára e desiste se o filme atual começar a encher o buffer */
    private static IntroFinder.Print listen(Context c, String url, Flag busy, Flag gone, Log log) {
        java.io.File f = new java.io.File(c.getCacheDir(), "abertura-" + Integer.toHexString(url.hashCode()) + ".wav");
        AudioCap cap = new AudioCap(c);
        final boolean[] stop = {false}, cancelledHere = {false};
        Thread guard = new Thread(() -> {
            while (!stop[0]) {
                if (busy.get() || gone.get()) { cancelledHere[0] = true; cap.cancelCapture(); return; }
                SystemClock.sleep(500);
            }
        }, "gf-abertura-guarda");
        guard.setDaemon(true);
        guard.start();
        try {
            AudioCap.Out o = cap.capture(url, 0, INTRO_CAP_MS, f, 240_000, -1);
            if (!o.ok || o.pcmS < INTRO_CAP_MS / 1000.0 * 0.8) { log.on("abertura: a escuta não chegou ao fim (" + o.end + ")"); return null; }
            return IntroFinder.print(AudioCap.readWav(f));
        } catch (Throwable t) {
            log.on("abertura: a escuta falhou (" + t.getClass().getSimpleName() + ")");
            return null;
        } finally {
            stop[0] = true;
            if (cancelledHere[0]) cap.reset();   // o processo de captura é um só: sem isto ficava «cancelado» para o acerto das legendas
            f.delete();
        }
    }

    private static long ms(double s) { return Math.round(s * 1000); }
    private static String fmt(double s) { int v = (int) Math.round(s); return v / 60 + ":" + String.format(java.util.Locale.ROOT, "%02d", v % 60); }

    /** espera que o filme atual esteja a tocar bem (no máximo 2 min); false = o leitor fechou */
    private static boolean calm(Flag busy, Flag gone) {
        for (int i = 0; i < 600 && busy.get(); i++) { if (gone.get()) return false; SystemClock.sleep(200); }
        SystemClock.sleep(300);   // devagar: é a mesma ligação que está a trazer o filme
        return !gone.get();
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
