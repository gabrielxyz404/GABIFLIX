package io.github.gabrielxyz404.gabiflix;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Download pequeno (legendas, buscas de legendas) com tempo-limite TOTAL e uma nova tentativa para falhas passageiras (ligação que cai, tempo esgotado,
 * resposta 5xx/429). Uma legenda ou a busca que falha por um soluço da rede deixava o filme inteiro sem legendas; o tempo-limite de leitura sozinho
 * (por leitura) também deixava um servidor que pinga um byte de vez em quando prender a thread para sempre.
 * Erros 4xx (404, 403...) não são repetidos: devolve null como antes.
 */
final class HttpFetch {
    private HttpFetch() {}

    static final int MAX_BYTES = 5_000_000;

    /** uma tentativa de verdade + 1 nova, no máximo; totalMs = prazo somado das duas */
    static byte[] get(String u, int connectMs, int readMs, long totalMs) throws IOException {
        long deadline = System.currentTimeMillis() + totalMs;
        IOException last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            long left = deadline - System.currentTimeMillis();
            if (left <= 300) break;
            try {
                return once(u, (int) Math.min(connectMs, left), (int) Math.min(readMs, left), deadline);
            } catch (Retry r) {
                last = new IOException(r.getMessage());
            } catch (IOException e) {
                last = e;
            }
            if (attempt == 0) { try { Thread.sleep(300); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; } }
        }
        if (last != null) throw last;
        throw new IOException("sem tempo");
    }

    private static final class Retry extends IOException { Retry(String m) { super(m); } }

    static final int MAX_REDIRECTS = 6;

    /** abre a ligação e segue os redirects à mão (o HttpURLConnection não segue http -> https nem https -> http); devolve a ligação já com a resposta final */
    private static HttpURLConnection open(String u, int connectMs, int readMs) throws IOException {
        String cur = u;
        for (int hop = 0; ; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(cur).openConnection();
            c.setConnectTimeout(connectMs);
            c.setReadTimeout(readMs);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", "GabiFlix");
            int code;
            try { code = c.getResponseCode(); } catch (IOException e) { c.disconnect(); throw e; }
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null || loc.isEmpty() || hop >= MAX_REDIRECTS) throw new IOException("redirect inválido");
                cur = new URL(new URL(cur), loc).toString();
                continue;
            }
            return c;
        }
    }

    private static byte[] once(String u, int connectMs, int readMs, long deadline) throws IOException {
        HttpURLConnection c = open(u, connectMs, readMs);
        try {
            int code = c.getResponseCode();
            if (code >= 500 || code == 429 || code == 408) throw new Retry("HTTP " + code);
            if (code >= 400) return null;
            InputStream in = c.getInputStream();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int r;
            while ((r = in.read(b)) > 0) {
                buf.write(b, 0, r);
                if (buf.size() > MAX_BYTES) break;
                if (System.currentTimeMillis() > deadline) throw new Retry("prazo total esgotado");
            }
            in.close();
            long promised = android.os.Build.VERSION.SDK_INT >= 24 ? c.getContentLengthLong() : c.getContentLength();
            if (promised >= 0 && buf.size() < promised && buf.size() <= MAX_BYTES) throw new Retry("corpo truncado: " + buf.size() + " de " + promised + " bytes");
            return buf.toByteArray();
        } finally { c.disconnect(); }
    }

    // ---------- download PACIENTE (addons de legendas traduzidas por IA) ----------

    /** a legenda já é a verdadeira (e não uma resposta provisória do tipo "a traduzir…")? */
    interface Ready { boolean test(byte[] body); }

    /** a resposta é um erro DEFINITIVO do addon (ex.: chave/conta inválida, dito numa legenda)? Devolve o motivo fixo (parar já, sem repetir) ou null para continuar */
    interface Abort { String test(byte[] body); }

    /** esperas entre tentativas (ms): a 1.ª resposta de uma tradução nova pode demorar minutos; as seguintes vêm da cache do addon */
    static long backoffMs(int attempt, long retryAfterMs) {
        long base = Math.min(8000L, 1500L * (1L << Math.min(attempt, 3)));
        return retryAfterMs > 0 ? Math.max(1000L, Math.min(retryAfterMs, 15000L)) : base;
    }

    /** estado sem texto de erro com endereços: só o motivo (o endereço pode levar uma chave pessoal) */
    static final class Patient {
        byte[] body;
        byte[] sample;   // a última resposta 200 que ready recusou (para diagnóstico: só o texto, nunca o endereço)
        int attempts;
        String why = "";
        boolean broken;  // o addon respondeu com um erro de conta/chave (configuração): não repetir nem mostrar
    }

    /**
     * Pede ao endereço até haver uma resposta pronta ou o prazo total acabar: segue redirects, repete quando a resposta é provisória (202/204/425/429/5xx, corpo que
     * ready recusa) ou a ligação cai/estoura o tempo (um servidor que gera a legenda a pedido segura a ligação ou responde "a traduzir"). 4xx definitivo (404, 403...)
     * desiste. Fica numa thread de fundo: nunca chamar da thread da tela. Interrompível. Nunca guarda nem devolve o endereço no motivo.
     */
    static Patient getPatient(String u, int connectMs, int readMs, long totalMs, Ready ready) { return getPatient(u, connectMs, readMs, totalMs, ready, null); }

    /** com `abort` (opcional): uma resposta que ele reconhece como erro de configuração do addon pára já (broken, sem repetir, sem guardar o texto); 401/402 também */
    static Patient getPatient(String u, int connectMs, int readMs, long totalMs, Ready ready, Abort abort) {
        Patient p = new Patient();
        long deadline = System.currentTimeMillis() + totalMs;
        long retryAfter = 0;
        while (true) {
            long left = deadline - System.currentTimeMillis();
            if (left <= 500 || Thread.currentThread().isInterrupted()) { if (p.why.isEmpty()) p.why = "prazo"; return p; }
            p.attempts++;
            retryAfter = 0;
            HttpURLConnection c = null;
            try {
                c = open(u, (int) Math.min(connectMs, left), (int) Math.min(readMs, left));
                int code = c.getResponseCode();
                String ra = c.getHeaderField("Retry-After");
                if (ra != null) { try { retryAfter = Long.parseLong(ra.trim()) * 1000L; } catch (NumberFormatException ignored) {} }
                if (code == 200 || code == 206) {
                    java.io.InputStream in = c.getInputStream();
                    ByteArrayOutputStream buf = new ByteArrayOutputStream();
                    byte[] b = new byte[16384];
                    int r;
                    while ((r = in.read(b)) > 0) {
                        buf.write(b, 0, r);
                        if (buf.size() > MAX_BYTES) break;
                        if (System.currentTimeMillis() > deadline) throw new IOException("prazo");
                    }
                    in.close();
                    long promised = android.os.Build.VERSION.SDK_INT >= 24 ? c.getContentLengthLong() : c.getContentLength();
                    if (promised >= 0 && buf.size() < promised && buf.size() <= MAX_BYTES) throw new IOException("corpo truncado");
                    byte[] body = buf.toByteArray();
                    String stop = abort == null ? null : abort.test(body);
                    if (stop != null) { p.why = stop; p.broken = true; p.sample = null; return p; }
                    if (ready == null || ready.test(body)) { p.body = body; p.why = "ok"; return p; }
                    p.why = "provisória";
                    p.sample = body;
                } else if (code == 202 || code == 204 || code == 425 || code == 429 || code == 408 || code >= 500) {
                    p.why = "HTTP " + code;
                } else {
                    p.why = "HTTP " + code;
                    if (abort != null && (code == 401 || code == 402)) p.broken = true;   // não autorizado / pagamento necessário: a conta do addon
                    return p;   // 404/403/410...: definitivo
                }
            } catch (IOException e) {
                p.why = e instanceof java.net.SocketTimeoutException ? "tempo esgotado" : "ligação";
            } finally { if (c != null) c.disconnect(); }
            long wait = Math.min(backoffMs(p.attempts - 1, retryAfter), Math.max(0, deadline - System.currentTimeMillis() - 500));
            if (wait <= 0) return p;
            try { Thread.sleep(wait); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); p.why = "interrompido"; return p; }
        }
    }
}
