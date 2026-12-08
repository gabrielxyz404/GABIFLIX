package io.github.gabrielxyz404.gabiflix;

import android.content.Context;

import org.json.JSONArray;

import java.util.HashMap;

/**
 * A memória local de "esta fonte dizia 4K e a imagem não era" (ver {@link SourceRes}): só a chave (nome do ficheiro normalizado + tamanho) e a altura medida,
 * nas preferências da app; nunca endereços. A TV lê-a direto (janela de fontes e etiquetas da ficha); o telemóvel e o Mac passam-na à página
 * (window.gfNot4k) e ela guarda a sua cópia.
 */
public final class Not4kStore {
    private Not4kStore() {}

    static final String PREFS = "gf-not4k", KEY = "mem";
    private static String json = null;
    private static HashMap<String, Integer> idx = new HashMap<>();

    private static synchronized void load(Context c) {
        if (json != null) return;
        String j = "[]";
        try { j = c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]"); } catch (Throwable ignored) {}
        set(j);
    }

    private static void set(String j) {
        HashMap<String, Integer> m = new HashMap<>();
        try {
            JSONArray a = new JSONArray(j);
            for (int i = 0; i < a.length(); i++) { JSONArray e = a.optJSONArray(i); if (e != null) m.put(e.optString(0), e.optInt(1, 0)); }
        } catch (Throwable ignored) { j = "[]"; }
        json = j; idx = m;
    }

    /** a altura medida desta fonte (0 = nunca foi medida) */
    public static synchronized int height(Context c, String key) {
        if (key == null || key.isEmpty()) return 0;
        load(c);
        Integer h = idx.get(key);
        return h == null ? 0 : h;
    }

    /** regista que esta fonte (que dizia 4K) tem {@code height} px de altura; true se mudou alguma coisa */
    public static synchronized boolean record(Context c, String key, int height) {
        if (key == null || key.isEmpty() || height <= 0) return false;
        load(c);
        Integer cur = idx.get(key);
        if (cur != null && cur == height) return false;
        set(Not4kMem.put(json, key, height));
        try { c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, json).apply(); } catch (Throwable ignored) {}
        return true;
    }

    /** tudo o que está guardado, no formato que a página recebe: [["chave",altura],...] */
    public static synchronized String all(Context c) {
        load(c);
        return json;
    }
}
