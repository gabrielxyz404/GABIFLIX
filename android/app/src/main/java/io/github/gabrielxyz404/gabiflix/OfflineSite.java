package io.github.gabrielxyz404.gabiflix;

/**
 * Sem rede (só telemóvel): a cópia da UI que vai dentro da APK (assets/offline, gerada no build a partir de ui/) é servida no MESMO endereço do site,
 * por isso o localStorage (sessão, perfis, listas) continua a valer. Ou tudo vem da cópia ou tudo vem da rede: nunca se misturam versões.
 */
final class OfflineSite {
    private OfflineSite() {}

    /** o asset que responde a um endereço do site, ou null quando o endereço não é do site ou não está na cópia (testBase: o site dos testes) */
    static String asset(String url, String testBase) {
        if (url == null) return null;
        String rest = null;
        if (testBase != null && url.startsWith(testBase)) rest = url.substring(testBase.length());
        else if (url.startsWith(Site.NOVO)) rest = url.substring(Site.NOVO.length());
        else if (url.startsWith(Site.ANTIGO)) rest = url.substring(Site.ANTIGO.length());
        if (rest == null) return null;
        int q = rest.indexOf('?');
        if (q >= 0) rest = rest.substring(0, q);
        q = rest.indexOf('#');
        if (q >= 0) rest = rest.substring(0, q);
        if (rest.isEmpty() || rest.endsWith("/")) rest += "index.html";
        if (rest.contains("..") || rest.contains("%") || rest.contains("\\") || rest.startsWith("/")) return null;
        if (rest.startsWith("privado/servicos/")) return "servicos/" + rest.substring("privado/servicos/".length());
        if (rest.startsWith("ui/") || rest.startsWith("fonts/") || rest.startsWith("images/") || rest.startsWith("favicons/")) return "offline/" + rest;
        return null;
    }

    static String mime(String path) {
        String e = path.substring(path.lastIndexOf('.') + 1).toLowerCase(java.util.Locale.ROOT);
        switch (e) {
            case "html": return "text/html";
            case "js": return "application/javascript";
            case "css": return "text/css";
            case "json": return "application/json";
            case "png": return "image/png";
            case "jpg": case "jpeg": return "image/jpeg";
            case "webp": return "image/webp";
            case "svg": return "image/svg+xml";
            case "ico": return "image/x-icon";
            case "woff": return "font/woff";
            case "woff2": return "font/woff2";
            case "ttf": return "font/ttf";
            default: return "application/octet-stream";
        }
    }
}
