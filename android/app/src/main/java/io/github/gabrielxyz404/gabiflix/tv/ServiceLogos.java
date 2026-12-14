package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.SparseArray;

import org.json.JSONObject;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * Logótipos dos serviços na TV. Um único sítio: assets/servicos/mapa.json (id -> PNG), que vem da pasta privado/servicos/ do repositório
 * (build.gradle junta-a aos assets). Sem a pasta, ou sem um dos ficheiros, {@link #bitmap} devolve null e quem chama mostra o nome de sempre.
 * O CineTime tem logótipo próprio (res/drawable-xhdpi/logo_cinetime.png), que não depende da pasta privada.
 * Cada PNG (lado maior 320 px) é descodificado uma vez e fica guardado: são 9 imagens pequenas.
 */
final class ServiceLogos {
    private ServiceLogos() {}

    private static JSONObject map;
    private static final Map<String, Bitmap> CACHE = new HashMap<>();
    private static final Map<String, Boolean> MISS = new HashMap<>();

    private static synchronized JSONObject map(Context c) {
        if (map != null) return map;
        JSONObject m = new JSONObject();
        try (InputStream in = c.getApplicationContext().getAssets().open("servicos/mapa.json")) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096]; int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            m = new JSONObject(out.toString("UTF-8"));
        } catch (Exception ignored) {}   // sem a pasta privada: sem logótipos
        map = m;
        return m;
    }

    /** o logótipo do serviço (ARGB, fundo transparente) ou null */
    static synchronized Bitmap bitmap(Context c, String id) {
        Bitmap b = CACHE.get(id);
        if (b != null) return b;
        if (MISS.containsKey(id)) return null;
        try {
            if ("cinemateca".equals(id)) {
                BitmapFactory.Options o = new BitmapFactory.Options(); o.inSampleSize = 1;
                b = BitmapFactory.decodeResource(c.getResources(), io.github.gabrielxyz404.gabiflix.R.drawable.logo_cinetime, o);
            } else {
                JSONObject e = map(c).optJSONObject(id);
                String path = e == null ? "" : e.optString("tv", "");
                if (!path.isEmpty()) {
                    try (InputStream in = c.getApplicationContext().getAssets().open("servicos/" + path)) { b = BitmapFactory.decodeStream(in); }
                }
            }
        } catch (Exception ignored) {}
        if (b != null) {   // no tamanho em que se desenha (a caixa do logótipo num cartão de 156 x 92 dp): menos memória e textura que o PNG de 320 px
            float d = c.getResources().getDisplayMetrics().density;
            float s = Math.min(1f, Math.min(116f * d / b.getWidth(), 62f * d / b.getHeight()));
            if (s < 0.95f) {
                try {
                    Bitmap sc = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * s)), Math.max(1, Math.round(b.getHeight() * s)), true);
                    if (sc != b) { b.recycle(); b = sc; }
                } catch (Throwable ignored) {}
            }
        }
        if (b == null) MISS.put(id, Boolean.TRUE); else CACHE.put(id, b);
        return b;
    }

    private static final Map<String, Bitmap> BRAND = new HashMap<>();
    private static final Map<String, Boolean> BRAND_MISS = new HashMap<>();

    /**
     * Logótipo de uma marca (Disney+: disney, pixar, marvel, starwars, natgeo) ou null. Opcional: privado/servicos/tv/marca-&lt;id&gt;.png (ou o caminho em mapa.json, «marcas» -> id -> «tv»).
     * Não pode chamar-se tv/marcas/: o build.gradle exclui as pastas «marcas» (as da web) dos assets. Sem o ficheiro devolve null e a TV mostra o nome.
     * Redimensiona para a altura pedida (px), ou menos, para a textura ser pequena.
     */
    static synchronized Bitmap brand(Context c, String id, int hPx) {
        String key = id + "@" + hPx;
        Bitmap b = BRAND.get(key);
        if (b != null) return b;
        if (BRAND_MISS.containsKey(key)) return null;
        try {
            String path = "tv/marca-" + id + ".png";
            JSONObject ms = map(c).optJSONObject("marcas"), e = ms == null ? null : ms.optJSONObject(id);
            if (e != null && !e.optString("tv", "").isEmpty()) path = e.optString("tv");
            try (InputStream in = c.getApplicationContext().getAssets().open("servicos/" + path)) { b = BitmapFactory.decodeStream(in); }
        } catch (Exception ignored) {}
        if (b != null && b.getHeight() > 0 && b.getHeight() != hPx) {
            try {
                Bitmap sc = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * (float) hPx / b.getHeight())), hPx, true);
                if (sc != b) { b.recycle(); b = sc; }
            } catch (Throwable ignored) {}
        }
        if (b == null) BRAND_MISS.put(key, Boolean.TRUE); else BRAND.put(key, b);
        return b;
    }

    /** largura / altura do desenho */
    static float aspect(Bitmap b) { return b == null || b.getHeight() == 0 ? 1f : (float) b.getWidth() / b.getHeight(); }

    /** margens (dp) à volta do logótipo dentro do cartão de 86x84 dp: horizontal e vertical, por forma (mais alto que largo, quase quadrado, largo) */
    static int[] padDp(float aspect) {
        if (aspect < 1f) return new int[]{26, 15};
        if (aspect < 2f) return new int[]{13, 14};
        return new int[]{aspect >= 3f ? 11 : 14, 17};
    }
}
