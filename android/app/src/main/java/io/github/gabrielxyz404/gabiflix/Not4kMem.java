package io.github.gabrielxyz404.gabiflix;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

/** A parte pura (JSON) da memória de "não é 4K" (ver {@link Not4kStore}): [["chave",altura],...], das mais antigas para as mais recentes. Testada na JVM. */
public final class Not4kMem {
    private Not4kMem() {}

    public static final int MEM_CAP = 400;

    /** a altura medida guardada para esta chave (0 = nunca foi medida) */
    public static int get(String json, String key) {
        if (key == null || key.isEmpty() || json == null || json.isEmpty()) return 0;
        try {
            JSONArray a = new JSONArray(json);
            for (int i = a.length() - 1; i >= 0; i--) { JSONArray e = a.optJSONArray(i); if (e != null && key.equals(e.optString(0))) return e.optInt(1, 0); }
        } catch (Exception ignored) {}
        return 0;
    }

    /** o JSON novo com esta fonte registada (as mais antigas saem quando passa de {@link #MEM_CAP}); o mesmo JSON se nada mudou */
    public static String put(String json, String key, int height) {
        String cur = json == null || json.isEmpty() ? "[]" : json;
        if (key == null || key.isEmpty() || height <= 0) return cur;
        try {
            JSONArray a = new JSONArray(cur);
            List<JSONArray> keep = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) { JSONArray e = a.optJSONArray(i); if (e != null && !key.equals(e.optString(0))) keep.add(e); }
            keep.add(new JSONArray().put(key).put(height));
            JSONArray out = new JSONArray();
            for (int i = Math.max(0, keep.size() - MEM_CAP); i < keep.size(); i++) out.put(keep.get(i));
            return out.toString();
        } catch (Exception e) { return cur; }
    }
}
