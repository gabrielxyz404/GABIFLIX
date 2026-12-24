package io.github.gabrielxyz404.gabiflix;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * As traduções feitas no telemóvel ficam guardadas na conta FramePlay (cloudflare/contas: subtitlePut/subtitleGet) para a TV, que não traduz, as ter.
 * A chave é a sessão da conta: nunca vai para registos.
 */
final class NuvemLegendas {
    private NuvemLegendas() {}

    static final String BASE = "https://frameplay-contas.frameplay-casa.workers.dev/api/";
    private static final String SENT = "fp_nuvem_enviadas";
    private static final int MAX = 400_000;

    static boolean okTitle(String t) { return t != null && t.matches("[A-Za-z0-9_-]{1,40}(:\\d{1,4}){0,2}"); }
    static boolean okKey(String k) { return k != null && k.matches("[0-9a-f]{64}"); }

    /** {srt, file}; null = a conta ainda não tem tradução deste título */
    static String[] get(String base, String key, String title, String lang) throws Exception {
        JSONObject r = call(base, "subtitleGet", new JSONObject().put("authKey", key).put("title", title).put("lang", lang));
        return r.isNull("srt") ? null : new String[]{r.getString("srt"), r.optString("file")};
    }

    static void put(String base, String key, String title, String lang, String file, String srt) throws Exception {
        call(base, "subtitlePut", new JSONObject().put("authKey", key).put("title", title).put("lang", lang).put("file", file).put("srt", srt));
    }

    private static JSONObject call(String base, String method, JSONObject body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(base + method).openConnection();
        try {
            byte[] b = body.toString().getBytes(StandardCharsets.UTF_8);
            c.setConnectTimeout(10000);
            c.setReadTimeout(20000);
            c.setInstanceFollowRedirects(false);   // a chave não segue para outro sítio
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setFixedLengthStreamingMode(b.length);
            c.getOutputStream().write(b);
            if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            try (InputStream in = c.getInputStream()) { for (int n; (n = in.read(buf)) > 0; ) { o.write(buf, 0, n); if (o.size() > MAX * 6) throw new Exception("grande demais"); } }
            JSONObject r = new JSONObject(new String(o.toByteArray(), StandardCharsets.UTF_8));
            if (r.optJSONObject("result") == null) throw new Recusa(r.optJSONObject("error") == null ? 0 : r.optJSONObject("error").optInt("code"));
            return r.getJSONObject("result");
        } finally { c.disconnect(); }
    }

    /** o servidor respondeu que não (sessão terminada, legenda inválida...): repetir não ajuda */
    static final class Recusa extends Exception { Recusa(int code) { super("recusado (" + code + ")"); } }

    /** a mesma legenda só se envia uma vez */
    static boolean alreadySent(Context c, String what, String srt) { return mark(srt).equals(sent(c).getString(what, "")); }
    static void markSent(Context c, String what, String srt) { sent(c).edit().putString(what, mark(srt)).commit(); }
    private static SharedPreferences sent(Context c) { return c.getSharedPreferences(SENT, Context.MODE_PRIVATE); }
    static String mark(String srt) { return srt.length() + "-" + Integer.toHexString(srt.hashCode()); }
}
