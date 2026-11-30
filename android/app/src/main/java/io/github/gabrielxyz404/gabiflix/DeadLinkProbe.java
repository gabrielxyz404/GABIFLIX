package io.github.gabrielxyz404.gabiflix;

import java.io.IOException;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;

/**
 * Pergunta ao servidor se o link do vídeo está MORTO de vez (e não só lento): resposta HTTP de erro (4xx/5xx, menos 429), ligação recusada, sem
 * rota ou nome que não existe. Pedido de 1 byte (Range 0-0), nada é descarregado. Tempo esgotado ou outro erro = DESCONHECIDO: aí fica a escada
 * de recuperação de sempre (retomar, pedir a posição, refazer), que serve para links lentos, pendurados ou em apagão. Sempre fora da thread da tela.
 */
final class DeadLinkProbe {
    private DeadLinkProbe() {}

    enum R { DEAD, ALIVE, UNKNOWN }

    /** o motivo da última resposta "morto" (para o registro) */
    static String classify(int code) {
        return code >= 400 && code != 429 ? "HTTP " + code : null;
    }

    static R check(String url, int timeoutMs, StringBuilder why) {
        if (url == null || !url.startsWith("http")) return R.UNKNOWN;
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("Range", "bytes=0-0");
            c.setRequestProperty("User-Agent", "Mozilla/5.0");
            int code = c.getResponseCode();
            String dead = classify(code);
            if (dead != null) { if (why != null) why.append(dead); return R.DEAD; }
            return code >= 200 && code < 400 ? R.ALIVE : R.UNKNOWN;
        } catch (ConnectException | UnknownHostException | NoRouteToHostException e) {
            if (why != null) why.append(e.getClass().getSimpleName());
            return R.DEAD;
        } catch (SocketTimeoutException e) {
            return R.UNKNOWN;
        } catch (IOException e) {
            return R.UNKNOWN;
        } finally {
            if (c != null) try { c.disconnect(); } catch (Throwable ignored) {}
        }
    }
}
