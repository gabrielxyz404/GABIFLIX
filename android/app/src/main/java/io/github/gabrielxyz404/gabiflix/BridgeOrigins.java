package io.github.gabrielxyz404.gabiflix;

import java.net.URI;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Quem pode usar a ponte window.GabiFlixNative: só a página de topo do próprio site do app (a origem do GitHub Pages).
 * Iframes e outras origens não recebem a ponte nem são atendidos, mesmo que apareçam dentro da página.
 * Só nos testes automáticos (site servido pelo runner em 10.0.2.2) essa origem também vale.
 */
final class BridgeOrigins {
    private BridgeOrigins() {}

    /** origens permitidas, no formato das regras do WebView: esquema://host[:porta] */
    static Set<String> allowed(String testWeb) {
        Set<String> s = new LinkedHashSet<>();
        s.add("https://" + Site.HOST);
        String t = originOf(testWeb);
        if (t != null && t.startsWith("http://10.0.2.2")) s.add(t);
        return Collections.unmodifiableSet(s);
    }

    /** esquema://host[:porta] de um endereço, ou null se não for um endereço http(s) válido */
    static String originOf(String url) {
        if (url == null) return null;
        try {
            URI u = new URI(url);
            String sc = u.getScheme(), h = u.getHost();
            if (sc == null || h == null) return null;
            sc = sc.toLowerCase(java.util.Locale.ROOT);
            if (!sc.equals("http") && !sc.equals("https")) return null;
            return sc + "://" + h.toLowerCase(java.util.Locale.ROOT) + (u.getPort() >= 0 ? ":" + u.getPort() : "");
        } catch (Exception e) {
            return null;
        }
    }

    /** a mensagem veio da página de topo de uma origem permitida? */
    static boolean accepts(Set<String> allowed, String sourceOrigin, boolean isMainFrame) {
        return isMainFrame && sourceOrigin != null && allowed.contains(sourceOrigin.toLowerCase(java.util.Locale.ROOT));
    }
}
