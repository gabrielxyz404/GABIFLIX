package io.github.gabrielxyz404.gabiflix;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.webkit.WebResourceResponse;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;

/** O que a página pede e recebe das transferências (ui/js/offline.js) e o que a WebView serve do disco. */
final class OfflineBridge {
    private OfflineBridge() {}

    /** endereço (dentro do site) por onde a página vê os cartazes guardados */
    static final String POSTER_PATH = "__dl/";

    /** um comando da página: {"op": "sync" | "add" | "pause" | "resume" | "remove" | "wifi", ...} */
    static void command(Activity a, String json) {
        if (!BuildConfig.TRANSFERENCIAS) return;
        try {
            JSONObject o = new JSONObject(json == null ? "" : json);
            OfflineStore s = OfflineService.store(a);
            String op = o.optString("op"), id = o.optString("id");
            if ("add".equals(op)) {
                JSONObject item = o.getJSONObject("item"), secret = o.getJSONObject("secret");
                if (!secret.optString("url").startsWith("http")) return;
                if (!s.add(item, secret, System.currentTimeMillis())) return;
                askNotifications(a);
            } else if ("pause".equals(op)) s.pause(id);
            else if ("resume".equals(op)) s.resume(id);
            else if ("remove".equals(op)) s.remove(id);
            else if ("wifi".equals(op)) OfflineService.setWifiOnly(a, o.optBoolean("on"));
            OfflineService.kick(a);
            OfflineService.changed();
        } catch (Exception ignored) {}
    }

    private static void askNotifications(Activity a) {
        if (Build.VERSION.SDK_INT >= 33 && a.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED)
            a.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 41);
    }

    /** o estado para a página: sem endereços de fontes nem chaves (só os caminhos dos ficheiros guardados) */
    static String state(Context c) {
        try {
            OfflineStore s = OfflineService.store(c);
            JSONArray items = new JSONArray();
            for (JSONObject it : s.all()) {
                it.remove("etag");
                it.remove("posterUrl");
                if (OfflineStore.DONE.equals(it.optString("state"))) {
                    File f = s.video(it);
                    if (!f.isFile()) it.put("state", OfflineStore.ERROR).put("reason", "incompleto");
                    else it.put("url", Uri.fromFile(f).toString()).put("subsLocais", s.subs(it));
                }
                it.put("traduz", OfflineService.translatable(it, TradutorFlow.unavailable(c, false, true)) && TradutorModelo.present(TradutorFlow.modelDir(c, OfflineService.subLang(it))));
                it.remove("subs");
                if (s.poster(it.optString("id")).isFile()) it.put("poster", "../" + POSTER_PATH + it.optString("id") + ".jpg");
                items.put(it);
            }
            return new JSONObject().put("items", items).put("free", s.media.getUsableSpace()).put("size", s.media.getTotalSpace())
                    .put("wifiOnly", OfflineService.wifiOnly(c)).put("emUsoTitle", OfflineService.emUsoTitle).toString();
        } catch (Exception e) {
            return "{\"items\":[]}";
        }
    }

    /** um ficheiro só se toca quando a página o pede como transferido (offline: 1) */
    static boolean markedOffline(String extraJson) {
        try { return extraJson != null && new JSONObject(extraJson).optInt("offline", 0) == 1; } catch (Exception e) { return false; }
    }

    /** o link que a página pede para tocar é mesmo um vídeo transferido? */
    static boolean isLocalVideo(Context c, String link) {
        if (!BuildConfig.TRANSFERENCIAS || link == null || !link.startsWith("file://")) return false;
        return OfflineStore.inside(OfflineService.store(c).media, Uri.parse(link).getPath());
    }

    /** as legendas locais pedidas pela página, só as que estão dentro da pasta */
    static String localSubs(Context c, JSONArray in) {
        JSONArray out = new JSONArray();
        if (in != null) for (int i = 0; i < in.length(); i++) {
            JSONObject s = in.optJSONObject(i);
            if (s != null && OfflineStore.inside(OfflineService.store(c).media, s.optString("path"))) out.put(s);
        }
        return out.toString();
    }

    /** cartazes guardados (sempre) e, sem rede, a cópia da UI que vai na APK; null = deixa a WebView pedir à rede */
    static WebResourceResponse intercept(Context c, String url, boolean offline, String testBase) {
        String asset = OfflineSite.asset(url, testBase);
        int at = url == null ? -1 : url.indexOf("/" + POSTER_PATH);
        if (at >= 0 && (url.startsWith(Site.NOVO) || url.startsWith(Site.ANTIGO) || (testBase != null && url.startsWith(testBase)))) {
            String name = url.substring(at + POSTER_PATH.length() + 1);
            if (name.matches("[0-9a-f]{24}\\.jpg")) try {
                return new WebResourceResponse("image/jpeg", null, new FileInputStream(new File(OfflineService.store(c).media, name)));
            } catch (Exception e) { return notFound(); }
        }
        if (!offline) return null;
        boolean ours = url != null && (url.startsWith(Site.NOVO) || url.startsWith(Site.ANTIGO) || (testBase != null && url.startsWith(testBase)));
        if (!ours) return null;
        if (asset == null) return notFound();
        try {
            InputStream in = c.getAssets().open(asset);
            String mime = OfflineSite.mime(asset);
            return new WebResourceResponse(mime, mime.startsWith("text/") || mime.endsWith("javascript") || mime.endsWith("json") ? "UTF-8" : null, in);
        } catch (Exception e) {
            return notFound();
        }
    }

    private static WebResourceResponse notFound() {
        WebResourceResponse r = new WebResourceResponse("text/plain", "UTF-8", new java.io.ByteArrayInputStream(new byte[0]));
        r.setStatusCodeAndReasonPhrase(404, "Not Found");
        return r;
    }

    static boolean hasBundle(Context c) {
        try (InputStream in = c.getAssets().open("offline/ui/index.html")) { return true; } catch (Exception e) { return false; }
    }
}
