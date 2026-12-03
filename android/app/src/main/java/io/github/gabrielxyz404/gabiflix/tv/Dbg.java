package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * Opções de desenho para o usuário escolher (3 formas dos botões do topo). Não aparecem em nenhum menu:
 * escolhem-se por um extra da intent (gfBotoes = A, B ou C) e ficam guardados até outro valor.
 */
final class Dbg {
    private Dbg() {}

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("gf-debug", Context.MODE_PRIVATE); }

    /** lê os extras da intent (se vierem) e guarda */
    static void apply(Context c, Intent i) {
        if (i == null) return;
        try {
            SharedPreferences.Editor e = p(c).edit();
            if (i.hasExtra("gfBotoes")) e.putString("botoes", String.valueOf(i.getExtras().get("gfBotoes")));
            // só nos testes do trailer: endereço base da página do player, servidor do player e endereço do script da API (vazio = o normal)
            for (String k : new String[]{"gfTrailerBase", "gfTrailerHost", "gfTrailerApi", "gfTrailerNoExternal"}) if (i.hasExtra(k)) e.putString(k, String.valueOf(i.getExtras().get(k)));
            e.apply();
        } catch (Exception ignored) {}
    }

    /** valor de teste do trailer (gfTrailerBase / gfTrailerHost / gfTrailerApi / gfTrailerNoExternal=1: não tenta a app do YouTube); "" quando não há */
    static String trailer(Context c, String key) {
        try {
            String v = p(c).getString(key, "");
            return seguro(key, v) ? v : "";
        } catch (Exception e) { return ""; }
    }

    /** a app é pública: um extra vindo de fora só pode apontar para a máquina de teste do emulador ou para os servidores normais */
    static boolean seguro(String key, String v) {
        if (v == null || v.isEmpty()) return true;
        if ("gfTrailerNoExternal".equals(key)) return "1".equals(v);
        if (v.startsWith("http://10.0.2.2:") || v.startsWith("http://10.0.2.2/")) return true;
        if ("gfTrailerApi".equals(key)) return "data:text/javascript,".equals(v);
        return v.equals("https://www.youtube.com") || v.equals("https://www.youtube-nocookie.com")
                || v.equals("https://www.youtube.com/") || v.equals("https://www.youtube-nocookie.com/")
                || v.equals("https://gabrielxyz404.github.io/");
    }

    /** "A", "B" ou "C" */
    static String botoes(Context c) { try { return p(c).getString("botoes", "A"); } catch (Exception e) { return "A"; } }
}
