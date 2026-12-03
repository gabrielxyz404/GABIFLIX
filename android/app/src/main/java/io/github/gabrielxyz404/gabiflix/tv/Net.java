package io.github.gabrielxyz404.gabiflix.tv;

import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/** Rede simples: pedidos em segundo plano e resposta na tela principal. */
final class Net {
    private Net() {}

    /**
     * Threads em prioridade de segundo plano (como o antigo AsyncTask): no Fire TV Stick (4 núcleos fracos) o JSON de 200 KB do catálogo e o
     * resto do trabalho de rede não podem disputar o processador com a thread da tela na mesma prioridade (ela desenha o foco do controle).
     */
    private static ThreadFactory background(final String prefix) {
        final AtomicInteger n = new AtomicInteger();
        return r -> new Thread(() -> {
            try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); } catch (Throwable ignored) {}
            r.run();
        }, prefix + n.incrementAndGet());
    }

    /** catálogos, títulos, biblioteca e conta */
    static final ExecutorService IO = Executors.newFixedThreadPool(6, background("gf-io-"));
    /**
     * pedidos aos addons de fontes: ficam à parte porque um addon lento ou parado segura a thread até 15 s (o limite de leitura) e, na mesma
     * fila dos catálogos, 6 addons parados deixavam a tela do título e a fila de progresso sem nenhuma thread livre
     */
    static final ExecutorService ADDONS = Executors.newFixedThreadPool(8, background("gf-addon-"));
    static final Handler MAIN = new Handler(Looper.getMainLooper());
    /**
     * Respostas em memória limitadas pelo TAMANHO (antes eram "80 entradas": 80 catálogos de 200 KB ocupavam ~32 MB de texto UTF-16 no Fire TV Stick,
     * enquanto 80 respostas pequenas deixavam espaço de sobra). Cada caractere conta 2 bytes; teto de 6 MB.
     */
    static final int CACHE_BYTES = 6 * 1024 * 1024;
    /** quanto tempo uma resposta em memória vale (os endereços dos catálogos já levam a hora/o dia no próprio texto; isto cobre as fichas do Cinemeta) */
    static final long TTL_MS = 30 * 60 * 1000L;

    /** resposta guardada com a hora a que chegou */
    private static final class Entry {
        final String body; final long at;
        Entry(String body, long at) { this.body = body; this.at = at; }
    }

    private static final LruCache<String, Entry> CACHE = new LruCache<String, Entry>(CACHE_BYTES) {
        @Override protected int sizeOf(String key, Entry value) { return 2 * (key.length() + value.body.length()); }
    };

    /** pedido em curso: quem pede o mesmo endereço enquanto ele corre espera por este em vez de baixar de novo */
    private static final class Flight {
        final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        volatile String body;
        volatile IOException error;
    }
    private static final java.util.concurrent.ConcurrentHashMap<String, Flight> FLIGHTS = new java.util.concurrent.ConcurrentHashMap<>();
    /** quantos pedidos de rede de verdade (não vindos da memória nem de outro pedido em curso) já se fizeram: para as medições */
    private static final AtomicInteger NETWORK_CALLS = new AtomicInteger(), JOINED = new AtomicInteger();
    static int networkCalls() { return NETWORK_CALLS.get(); }
    static int joinedCalls() { return JOINED.get(); }

    /**
     * Cache de disco do HttpURLConnection (20 MB): respeita o ETag e o Cache-Control do GitHub Pages, então os catálogos que não mudaram voltam com
     * "304 Não modificado" (sem baixar de novo) e sobrevivem ao fecho do app. Chamar uma vez (App/TvBase); falhar aqui não impede nada.
     */
    static synchronized void init(android.content.Context c) {
        try {
            if (android.net.http.HttpResponseCache.getInstalled() != null) return;
            android.net.http.HttpResponseCache.install(new java.io.File(c.getCacheDir(), "http"), 20L * 1024 * 1024);
        } catch (Throwable ignored) {}
    }

    /** quantos bytes (aprox.) as respostas guardadas em memória ocupam (para as medições) */
    static int cacheBytes() { return CACHE.size(); }

    interface Cb<T> { void done(T value, Exception error); }

    static <T> void async(Callable<T> work, Cb<T> cb) { run(IO, work, cb); }

    /** como {@link #async}, mas na fila dos addons de fontes (que podem demorar) */
    static <T> void asyncAddon(Callable<T> work, Cb<T> cb) { run(ADDONS, work, cb); }

    private static <T> void run(ExecutorService pool, Callable<T> work, Cb<T> cb) {
        pool.execute(() -> {
            try {
                T v = work.call();
                MAIN.post(() -> cb.done(v, null));
            } catch (Exception e) {
                MAIN.post(() -> cb.done(null, e));
            }
        });
    }

    static void clearCache() { CACHE.evictAll(); }

    /** GET com memória: o mesmo endereço não é baixado duas vezes enquanto o app está aberto (nem ao mesmo tempo: o segundo pedido espera o primeiro) */
    static String getCached(String url) throws IOException {
        return getCached(url, TTL_MS);
    }

    static String getCached(String url, long ttlMs) throws IOException {
        Entry c = CACHE.get(url);
        if (c != null && System.currentTimeMillis() - c.at <= ttlMs) return c.body;
        Flight mine = new Flight();
        Flight other = FLIGHTS.putIfAbsent(url, mine);
        if (other != null) {
            JOINED.incrementAndGet();
            try { other.done.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IOException("interrompido"); }
            if (other.error != null) throw other.error;
            if (other.body != null) return other.body;
            return get(url);
        }
        try {
            NETWORK_CALLS.incrementAndGet();
            String s = get(url);
            CACHE.put(url, new Entry(s, System.currentTimeMillis()));
            mine.body = s;
            return s;
        } catch (IOException e) {
            mine.error = e;
            throw e;
        } finally {
            FLIGHTS.remove(url);
            mine.done.countDown();
        }
    }

    static String get(String url) throws IOException {
        return request(url, null, 15000);
    }

    static String post(String url, String json) throws IOException {
        return request(url, json, 20000);
    }

    private static String request(String url, String body, int timeout) throws IOException {
        if (TvPerf.on) TvPerf.net(body != null ? "post" : "get", url);
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(timeout);
        c.setReadTimeout(timeout);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "FramePlayTV");
        c.setRequestProperty("Accept", "application/json");
        try {
            if (body != null) {
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
            }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            if (in == null) throw new IOException("HTTP " + code);
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int r;
            while ((r = in.read(b)) > 0) buf.write(b, 0, r);
            in.close();
            String s = new String(buf.toByteArray(), StandardCharsets.UTF_8);
            if (code >= 400) throw new IOException("HTTP " + code + ": " + s.substring(0, Math.min(200, s.length())));
            return s;
        } finally {
            c.disconnect();
        }
    }
}
