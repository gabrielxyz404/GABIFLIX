package io.github.gabrielxyz404.gabiflix;

import android.content.Context;
import android.content.SharedPreferences;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Endereço do site do app. O site mora no GitHub Pages, que NÃO redireciona quando o repositório muda de nome:
 * por isso o app conhece os dois endereços (o novo, FramePlay, e o antigo) e usa o que responder.
 * Funciona antes e depois de renomear o repositório. Ambos têm a mesma origem (gabrielxyz404.github.io),
 * então o login e os dados guardados no WebView continuam os mesmos.
 *
 * Como se decide (uma só vez, partilhada por todos os pedidos que chegam ao mesmo tempo):
 *  - com um endereço já confirmado (nesta sessão, ou guardado da última vez com {@link #init}) usa-se logo, sem esperar pela rede; se a confirmação
 *    tem mais de 10 min, volta a ser confirmada em segundo plano;
 *  - sem nenhum (primeira abertura) testa-se os dois ao mesmo tempo e decide-se logo que o preferido responde (o novo tem preferência; o antigo só
 *    ganha se o novo falhar ou demorar mais de {@value #GRACE_MS} ms depois de o antigo responder).
 */
public final class Site {
    private Site() {}

    public static final String HOST = "gabrielxyz404.github.io";
    public static final String NOVO = "https://" + HOST + "/FramePlay/";
    public static final String ANTIGO = "https://" + HOST + "/GABIFLIX/";
    /** nomes do repositório, na ordem em que a API de releases é tentada */
    public static final String[] REPOS = {"FramePlay", "GABIFLIX"};

    /** quanto tempo um endereço confirmado vale sem voltar a ser confirmado */
    static final long FRESH_MS = 10 * 60 * 1000L;
    /** com o antigo a responder e o novo ainda não: quanto se espera pelo novo antes de ficar com o antigo */
    static final long GRACE_MS = 600;
    /** o teste dos dois endereços não espera mais do que isto */
    static final long PROBE_MAX_MS = 5000;

    /** só nos testes automáticos: o site da branch servido pelo runner (http://10.0.2.2:PORTA/), em vez do GitHub Pages */
    private static volatile String testBase;
    public static void useTestBase(String base) { if (base != null && base.startsWith("http://10.0.2.2")) testBase = base.endsWith("/") ? base : base + "/"; }

    /** só nos testes automáticos: o par de endereços a testar (novo, antigo), servidos pelo runner em http://10.0.2.2:PORTA/..., em vez dos do GitHub Pages */
    private static volatile String[] testHosts;
    public static void useTestHosts(String novo, String antigo) {
        if (novo == null || antigo == null || !novo.startsWith("http://10.0.2.2") || !antigo.startsWith("http://10.0.2.2")) return;
        testHosts = new String[]{novo.endsWith("/") ? novo : novo + "/", antigo.endsWith("/") ? antigo : antigo + "/"};
    }
    private static String[] urls() { String[] t = testHosts; return t != null ? t : new String[]{NOVO, ANTIGO}; }

    /** o teste de UM endereço (trocável na prova da JVM, que conta os pedidos) */
    interface Alive { boolean test(String base); }
    private static volatile Alive aliveFn = Site::alive;

    private static volatile String resolved;
    private static volatile long resolvedAt;      // quando o endereço foi confirmado (ms); 0 = nunca confirmado nesta sessão
    private static volatile Context app;

    private static final String PREFS = "gf-site";

    /** o último endereço que respondeu, guardado: as telas da TV chamam isto ao abrir (barato: um ficheiro pequeno, uma vez) */
    public static void init(Context c) {
        if (c == null) return;
        Context a = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        app = a;
        if (resolved != null) return;
        try {
            SharedPreferences p = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String last = p.getString("last", null);
            // só endereços que este app conhece (ou o da máquina de teste do emulador): o que está no ficheiro nunca é seguido às cegas
            if (last != null && (last.equals(NOVO) || last.equals(ANTIGO) || last.startsWith("http://10.0.2.2"))) {
                resolved = last;
                resolvedAt = p.getLong("at", 0);
            }
        } catch (Throwable ignored) {}
    }

    /** o último endereço que respondeu (ou o antigo, se ainda não houve resposta); nunca bloqueia */
    public static String last() { return testBase != null ? testBase : (resolved != null ? resolved : urls()[1]); }

    /** "gabrielxyz404.github.io/FramePlay/tv": o texto para digitar no Downloader */
    public static String tvHint() { return last().replace("https://", "") + "tv"; }

    /**
     * O endereço a usar. Com um endereço conhecido responde logo (e, se a confirmação já é velha, confirma-o em segundo plano);
     * sem nenhum espera pelo teste partilhado. Chamar fora da thread principal.
     */
    public static String resolve() {
        if (testBase != null) return testBase;
        String r = resolved;
        if (r != null) {
            if (System.currentTimeMillis() - resolvedAt >= FRESH_MS) revalidateAsync();
            return r;
        }
        String pick = probe();
        return pick != null ? pick : urls()[1]; // sem internet nem nada guardado: o antigo
    }

    // ---------- o teste dos dois endereços: um só de cada vez ----------

    private static final Object LOCK = new Object();
    private static FutureTask<String> inflight;

    /**
     * Testa os dois endereços (os pedidos que chegam enquanto um teste corre esperam por esse) e devolve o que responde, ou null quando nenhum
     * respondeu (sem internet), em vez de adivinhar. Chamar fora da thread principal.
     */
    public static String probe() {
        FutureTask<String> t;
        boolean owner = false;
        synchronized (LOCK) {
            if (inflight == null) { inflight = new FutureTask<>(Site::probeNow); owner = true; }
            t = inflight;
        }
        if (owner) {
            try { t.run(); } finally { synchronized (LOCK) { inflight = null; } }
        }
        try { return t.get(PROBE_MAX_MS + 2000, TimeUnit.MILLISECONDS); }
        catch (Exception e) { return null; }
    }

    private static String probeNow() {
        final String[] urls = urls();
        final Alive test = aliveFn;
        final Object lock = new Object();
        final boolean[] done = new boolean[2], ok = new boolean[2];
        for (int i = 0; i < 2; i++) {
            final int k = i;
            Thread th = new Thread(() -> {
                boolean r = false;
                try { r = test.test(urls[k]); } catch (Throwable ignored) {}
                synchronized (lock) { ok[k] = r; done[k] = true; lock.notifyAll(); }
            }, "gf-site-" + k);
            th.setDaemon(true);
            th.start();
        }
        final long t0 = System.nanoTime() / 1_000_000;
        long oldOkAt = -1;
        String pick = null;
        synchronized (lock) {
            while (true) {
                long now = System.nanoTime() / 1_000_000;
                if (ok[0]) { pick = urls[0]; break; }                       // o preferido respondeu: decidido
                if (done[0]) {                                              // o novo falhou
                    if (ok[1]) { pick = urls[1]; break; }
                    if (done[1]) break;                                     // nenhum
                } else if (ok[1]) {                                         // o antigo respondeu e o novo ainda não: um instante de espera pelo novo
                    if (oldOkAt < 0) oldOkAt = now;
                    if (now - oldOkAt >= GRACE_MS) { pick = urls[1]; break; }
                }
                long left = PROBE_MAX_MS - (now - t0);
                if (left <= 0) { if (ok[1]) pick = urls[1]; break; }
                long wait = oldOkAt >= 0 ? Math.max(5, Math.min(left, GRACE_MS - (now - oldOkAt))) : left;
                try { lock.wait(wait); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
            }
        }
        if (pick != null) remember(pick);
        return pick;
    }

    private static void remember(String pick) {
        resolved = pick;
        resolvedAt = System.currentTimeMillis();
        Context a = app;
        if (a == null) return;
        try { a.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("last", pick).putLong("at", resolvedAt).apply(); } catch (Throwable ignored) {}
    }

    private static final AtomicBoolean revalidating = new AtomicBoolean();

    /** confirma o endereço guardado sem fazer ninguém esperar */
    private static void revalidateAsync() {
        if (!revalidating.compareAndSet(false, true)) return;
        // sem internet o teste não resolve: não repete a cada pedido, só passado um minuto
        resolvedAt = System.currentTimeMillis() - FRESH_MS + 60_000;
        Thread th = new Thread(() -> {
            try { probe(); } finally { revalidating.set(false); }
        }, "gf-site-revalida");
        th.setDaemon(true);
        th.start();
    }

    /**
     * Um pedido a {@code bad} deu "não existe" (404): o repositório pode ter mudado de nome desde a última vez que o endereço foi confirmado.
     * Testa de novo e devolve o endereço que responde (ou {@code bad} se nada mudou). Chamar fora da thread principal.
     */
    public static String recheck(String bad) {
        if (testBase != null) return testBase;
        String r = resolved;
        if (r != null && !r.equals(bad)) return r;   // já mudou entretanto
        String p = probe();
        return p != null ? p : bad;
    }

    private static boolean alive(String base) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(base + "manifest.json").openConnection();
            c.setRequestMethod("HEAD");
            c.setConnectTimeout(3500);
            c.setReadTimeout(3500);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "FramePlay");
            return c.getResponseCode() == 200;
        } catch (Exception e) { return false; }
        finally { if (c != null) c.disconnect(); }
    }

    // ---------- só para as provas da JVM ----------
    static void resetForTest(Alive fn) {
        aliveFn = fn != null ? fn : Site::alive;
        resolved = null;
        resolvedAt = 0;
        testBase = null;
        testHosts = null;
        app = null;
        revalidating.set(false);
        synchronized (LOCK) { inflight = null; }
    }
    static void seedForTest(String addr, long confirmedAtMs) { resolved = addr; resolvedAt = confirmedAtMs; }
}
