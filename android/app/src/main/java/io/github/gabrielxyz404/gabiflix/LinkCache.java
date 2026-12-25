package io.github.gabrielxyz404.gabiflix;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;

/**
 * O destino final de cada link de fonte. Os addons dão um link do serviço deles, que demora (pede o ficheiro ao debrid) e só depois redireciona para o ficheiro. O motor
 * da Fire TV voltava a passar por esse serviço em CADA pedido (começo, índice no fim, salto) e a assinatura, a sonda e as legendas embutidas também. Agora pergunta-se
 * uma vez, quem chega a meio espera pela mesma resposta, e o destino vale MAX_AGE_MS; se falhar, drop() e volta-se ao link original. Só na memória.
 */
public final class LinkCache {
    private LinkCache() {}
    static final long MAX_AGE_MS = 45 * 60_000L;

    private static final class E { String fin; long at, ms = -1; boolean done; }
    private static final Map<String, E> MAP = new HashMap<>();

    interface Ask { /** o destino do redirecionamento, ou u se não redireciona; lança se não conseguiu */ String ask(String u) throws Exception; }
    static Ask ask = LinkCache::askNet;

    /** o destino já sabido, sem rede; null = não se sabe */
    static String known(String u) {
        synchronized (MAP) { E e = MAP.get(u); return e != null && e.done && System.currentTimeMillis() - e.at < MAX_AGE_MS ? e.fin : null; }
    }

    /** o destino, perguntando se for preciso (fora da thread da tela). Se falhar devolve u: quem chama segue pelo caminho de sempre */
    static String resolve(String u) {
        if (u == null || !u.regionMatches(true, 0, "http", 0, 4)) return u;
        E e;
        synchronized (MAP) {
            String k = known(u);
            if (k != null) return k;
            e = MAP.get(u);
            if (e != null && !e.done) {   // outro já está a perguntar
                long until = System.currentTimeMillis() + 15_000;
                while (!e.done && System.currentTimeMillis() < until) try { MAP.wait(500); } catch (InterruptedException x) { Thread.currentThread().interrupt(); return u; }
                return e.done && e.fin != null ? e.fin : u;
            }
            if (MAP.size() > 60) MAP.clear();
            MAP.put(u, e = new E());
        }
        String fin = null;
        final long t0 = System.currentTimeMillis();
        try { fin = ask.ask(u); } catch (Throwable ignored) {}
        synchronized (MAP) {
            e.fin = fin; e.at = System.currentTimeMillis(); e.ms = e.at - t0; e.done = true;
            if (fin == null && MAP.get(u) == e) MAP.remove(u);
            MAP.notifyAll();
        }
        return fin == null ? u : fin;
    }

    /** quanto demorou o serviço a dar o ficheiro (ms), para o relatório de arranque; -1 = não se sabe */
    static long tookMs(String u) { synchronized (MAP) { E e = MAP.get(u); return e != null && e.done ? e.ms : -1; } }

    /** o destino deixou de servir (expirou): o próximo pedido volta a perguntar */
    static void drop(String u) { synchronized (MAP) { E e = MAP.get(u); if (e != null && e.done) MAP.remove(u); } }

    /** pergunta já, em segundo plano (a página de um título com «Continuar»: quando a pessoa carrega, o link está pronto) */
    public static void warm(final String u) {
        if (u == null || known(u) != null) return;
        Thread t = new Thread(() -> resolve(u), "gf-link");
        t.setDaemon(true);
        t.start();
    }

    /** só o primeiro passo: o serviço é que é lento; se o destino redirecionar outra vez, quem o abre segue-o */
    private static String askNet(String u) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(10_000);
        c.setReadTimeout(15_000);
        c.setInstanceFollowRedirects(false);
        c.setRequestProperty("User-Agent", "GabiFlix");
        c.setRequestProperty("Range", "bytes=0-0");
        try {
            int code = c.getResponseCode();
            if (code >= 400) return null;
            String loc = code >= 300 ? c.getHeaderField("Location") : null;
            return loc == null ? u : new URL(new URL(u), loc).toString();
        } finally { c.disconnect(); }
    }
}
