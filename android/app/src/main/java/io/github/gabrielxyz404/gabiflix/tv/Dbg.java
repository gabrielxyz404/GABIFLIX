package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * Opções de desenho para o usuário escolher (3 modelos da página do serviço e 3 formas dos botões do topo). Não aparecem em nenhum menu:
 * escolhem-se por um extra da intent (gfModelo = 1, 2 ou 3 e gfBotoes = A, B ou C; 0 / vazio = o desenho de agora) e ficam guardados até outro valor.
 */
final class Dbg {
    private Dbg() {}

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("gf-debug", Context.MODE_PRIVATE); }

    /** lê os extras da intent (se vierem) e guarda */
    static void apply(Context c, Intent i) {
        if (i == null) return;
        try {
            SharedPreferences.Editor e = p(c).edit();
            if (i.hasExtra("gfModelo")) e.putInt("modelo", Integer.parseInt(String.valueOf(i.getExtras().get("gfModelo"))));
            if (i.hasExtra("gfBotoes")) e.putString("botoes", String.valueOf(i.getExtras().get("gfBotoes")));
            e.apply();
        } catch (Exception ignored) {}
    }

    static int modelo(Context c) { try { return p(c).getInt("modelo", 0); } catch (Exception e) { return 0; } }

    /** "A", "B" ou "C" */
    static String botoes(Context c) { try { return p(c).getString("botoes", "A"); } catch (Exception e) { return "A"; } }
}
