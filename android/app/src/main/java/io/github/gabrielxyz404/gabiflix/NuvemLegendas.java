package io.github.gabrielxyz404.gabiflix;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * As traduções feitas no telemóvel passam para a TV pelo servidor do FramePlay (tools/servidor): o telemóvel envia a legenda completa, a TV pede-a pelo título.
 * A sessão é da conta do FramePlay: o ecrã de entrada (feito à parte) grava o token em PREFS/TOKEN; sem ele não sai nem entra nada. O token nunca vai para registos.
 */
final class NuvemLegendas {
    private NuvemLegendas() {}

    static final String BASE = "https://frameplay.frameplay-casa.workers.dev";
    /** contrato com o ecrã de entrada: SharedPreferences "fp_conta", chave "token" (64 hex, o que /conta e /entrar devolvem) */
    static final String PREFS = "fp_conta", TOKEN = "token";
    private static final String SENT = "fp_nuvem_enviadas";
    private static final int MAX = 400_000;

    static boolean okTitle(String t) { return t != null && t.matches("[A-Za-z0-9_-]{1,40}(:\\d{1,4}){0,2}"); }
    static boolean okToken(String t) { return t != null && t.matches("[0-9a-f]{64}"); }

    /** null = sem sessão */
    static String token(Context c) {
        String t = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(TOKEN, null);
        return okToken(t) ? t : null;
    }

    static final class Answer { int code; String srt; }

    static Answer get(String base, String token, String title) throws Exception {
        HttpURLConnection c = open(base, token, title);
        try {
            Answer a = new Answer();
            a.code = c.getResponseCode();
            if (a.code != 200) return a;
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            try (InputStream in = c.getInputStream()) { for (int n; (n = in.read(b)) > 0; ) { o.write(b, 0, n); if (o.size() > MAX * 2) throw new Exception("grande demais"); } }
            a.srt = new String(o.toByteArray(), StandardCharsets.UTF_8);
            return a;
        } finally { c.disconnect(); }
    }

    static int put(String base, String token, String title, String srt) throws Exception {
        HttpURLConnection c = open(base, token, title);
        try {
            byte[] b = srt.getBytes(StandardCharsets.UTF_8);
            c.setRequestMethod("PUT");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "text/plain; charset=utf-8");
            c.setFixedLengthStreamingMode(b.length);
            c.getOutputStream().write(b);
            return c.getResponseCode();
        } finally { c.disconnect(); }
    }

    private static HttpURLConnection open(String base, String token, String title) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(base + "/legenda/" + title).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(15000);
        c.setInstanceFollowRedirects(false);   // o token não segue para outro sítio
        c.setRequestProperty("Authorization", "Bearer " + token);
        return c;
    }

    /** a mesma legenda só se envia uma vez */
    static boolean alreadySent(Context c, String title, String srt) { return mark(srt).equals(sent(c).getString(title, "")); }
    static void markSent(Context c, String title, String srt) { sent(c).edit().putString(title, mark(srt)).commit(); }
    private static SharedPreferences sent(Context c) { return c.getSharedPreferences(SENT, Context.MODE_PRIVATE); }
    private static String mark(String srt) { return srt.length() + "-" + Integer.toHexString(srt.hashCode()); }
}
