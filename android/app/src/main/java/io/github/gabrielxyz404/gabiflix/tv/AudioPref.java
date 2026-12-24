package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;

/**
 * A língua do áudio preferida das Definições da TV: "" (nenhuma), "pt", "en", "de", "es", "fr" ou "it". Vale a do perfil em uso (a conta grava-a; o leitor usa a mesma);
 * sem perfil, a gravada neste aparelho (não se apaga ao sair da conta).
 * As fontes com essa língua vão à frente na janela de fontes e «Tocar a melhor» prefere-as (SourceItem.setAudioPref).
 */
final class AudioPref {
    private AudioPref() {}

    static final String[] CODES = {"", "pt", "en", "de", "es", "fr", "it"};

    private static android.content.SharedPreferences prefs(Context c) { return c.getApplicationContext().getSharedPreferences("gf-tv-set", Context.MODE_PRIVATE); }

    static String get(Context c) {
        String v = prefs(c).getString("audioLang", "");
        for (String x : CODES) if (x.equals(v)) return v;
        return "";
    }

    /** a que vale agora: a do perfil em uso, senão a deste aparelho */
    static String current(Context c) {
        org.json.JSONObject p = Perfis.current();
        if (p == null) return get(c);
        String v = p.optString("audioLang", "");
        for (String x : CODES) if (x.equals(v)) return v;
        return "";
    }

    static void set(Context c, String code) {
        prefs(c).edit().putString("audioLang", code == null ? "" : code).apply();
        SourceItem.setAudioPref(code);
    }

    /** o nome da língua, na língua da interface */
    static String label(String code) {
        switch (code) {
            case "pt": return Tr.t("Português");
            case "en": return Tr.t("Inglês");
            case "de": return Tr.t("Alemão");
            case "es": return Tr.t("Espanhol");
            case "fr": return Tr.t("Francês");
            case "it": return Tr.t("Italiano");
            default: return Tr.t("Qualquer");   // sem preferência (há sempre som e legendas)
        }
    }
}
