package io.github.gabrielxyz404.gabiflix.tv;

import org.json.JSONObject;

/** Endereços das imagens de um título (as mesmas em todos os sítios, para a memória do Glide reconhecer a imagem). */
final class TvImages {
    private TvImages() {}

    static String idOf(JSONObject m) { return m.has("_id") ? m.optString("_id") : m.optString("id"); }

    /** imagem larga (fundo) do título */
    static String backdropUrl(JSONObject m) {
        String bg = m.optString("background", "");
        String id = idOf(m);
        if (bg.isEmpty() && id.startsWith("tt")) bg = "https://images.metahub.space/background/medium/" + id + "/img";
        return bg;
    }

    static String logoUrl(JSONObject m) {
        String lg = m.optString("logo", "");
        String id = idOf(m);
        if (lg.isEmpty() && id.startsWith("tt")) lg = "https://images.metahub.space/logo/medium/" + id + "/img";
        return lg;
    }
}
