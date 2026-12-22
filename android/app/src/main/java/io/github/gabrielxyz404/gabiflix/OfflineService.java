package io.github.gabrielxyz404.gabiflix;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Transferências para ver sem internet (só telemóvel): um vídeo de cada vez, em primeiro plano (dataSync) com notificação. Se o sistema o parar
 * (limite de horas do Android 15, memória, reinício), a fila fica no índice e continua quando a app abrir ou o telemóvel ligar.
 * Nada de endereços nem chaves em registos ou notificações.
 */
public final class OfflineService extends Service {
    static final String ACTION_PAUSE = "gf.offline.PAUSE", ACTION_CANCEL = "gf.offline.CANCEL";
    private static final String CHANNEL = "transferencias", PREFS = "gf-offline";
    private static final int NOTE_ID = 4207;

    private static OfflineStore store;
    /** o utilizador está a ver por Real-Debrid neste telemóvel: a transferência por ele espera */
    static volatile boolean holdRd;
    /** quem desenha (MainActivity) */
    static volatile Runnable listener;
    /** o título com que a transferência em curso se registou no «em uso» (a página não o conta como «outro aparelho») */
    static volatile String emUsoTitle = "";

    private Thread worker;
    private volatile boolean dead;
    private volatile String activeId = "";

    static synchronized OfflineStore store(Context c) {
        if (store == null) {
            Context a = c.getApplicationContext();
            // só armazenamento interno: no externo os ficheiros veem-se por cabo USB
            File dir = new File(a.getNoBackupFilesDir(), "transferencias");
            store = new OfflineStore(dir, new File(dir, "v"));
        }
        return store;
    }

    static boolean wifiOnly(Context c) { return c.getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("wifiOnly", false); }
    static void setWifiOnly(Context c, boolean on) { c.getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("wifiOnly", on).apply(); }

    /** há coisas por transferir: arranca o serviço (e deixa o arranque do telemóvel ligado só enquanto houver) */
    static void kick(Context c) {
        boolean pending = BuildConfig.TRANSFERENCIAS && store(c).pending();
        try {
            c.getPackageManager().setComponentEnabledSetting(new ComponentName(c, OfflineBoot.class),
                    pending ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        } catch (Throwable ignored) {}
        if (!pending) return;
        try {
            Intent i = new Intent(c, OfflineService.class);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Throwable t) {
            CrashReporter.crumb("Transferências: o sistema não deixou arrancar agora (" + t.getClass().getSimpleName() + ")");
        }
    }

    static void changed() {
        Runnable r = listener;
        if (r != null) r.run();
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        foreground(note(null, 0));
        if (!BuildConfig.TRANSFERENCIAS) { stopSelf(); return START_NOT_STICKY; }
        String a = i == null ? null : i.getAction(), id = i == null ? null : i.getStringExtra("id");
        if (ACTION_PAUSE.equals(a) && id != null) store(this).pause(id);
        if (ACTION_CANCEL.equals(a) && id != null) store(this).remove(id);
        changed();
        if (worker == null) {
            worker = new Thread(this::work, "gf-transferencias");
            worker.start();
        }
        return START_STICKY;
    }

    /** Android 15: o dataSync tem um limite de horas; para já e continua quando a app voltar a abrir */
    public void onTimeout(int startId, int fgsType) { stopSelf(); }

    @Override
    public void onDestroy() {
        dead = true;
        if (worker != null) worker.interrupt();
        super.onDestroy();
    }

    private void foreground(Notification n) {
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTE_ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            else startForeground(NOTE_ID, n);
        } catch (Throwable t) {
            stopSelf();
        }
    }

    @SuppressWarnings("deprecation")
    private Notification note(JSONObject it, int pct) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm.getNotificationChannel(CHANNEL) == null)
                nm.createNotificationChannel(new NotificationChannel(CHANNEL, getString(R.string.dl_channel), NotificationManager.IMPORTANCE_LOW));
        }
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        int fixed = Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0;
        b.setSmallIcon(android.R.drawable.stat_sys_download).setOngoing(true).setOnlyAlertOnce(true)
                .setContentTitle(it == null ? getString(R.string.dl_channel) : title(it))
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK), fixed));
        if (it != null) {
            b.setContentText(pct + " %").setProgress(100, pct, false);
            String id = it.optString("id");
            b.addAction(new Notification.Action.Builder(0, getString(R.string.dl_pause), action(ACTION_PAUSE, id, 1, fixed)).build());
            b.addAction(new Notification.Action.Builder(0, getString(R.string.dl_cancel), action(ACTION_CANCEL, id, 2, fixed)).build());
        } else b.setContentText(getString(R.string.dl_waiting));
        return b.build();
    }

    private PendingIntent action(String a, String id, int code, int fixed) {
        return PendingIntent.getService(this, code, new Intent(this, OfflineService.class).setAction(a).putExtra("id", id), PendingIntent.FLAG_UPDATE_CURRENT | fixed);
    }

    static String title(JSONObject it) {
        String n = it.optString("name");
        return it.optInt("episode", -1) >= 0 ? n + " · T" + it.optInt("season") + " E" + it.optInt("episode") : n;
    }

    private boolean online() {
        NetworkInfo n = ((ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).getActiveNetworkInfo();
        return n != null && n.isConnected();
    }

    private boolean onWifi() {
        NetworkInfo n = ((ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).getActiveNetworkInfo();
        return n != null && (n.getType() == ConnectivityManager.TYPE_WIFI || n.getType() == ConnectivityManager.TYPE_ETHERNET);
    }

    private void work() {
        PowerManager.WakeLock wake = null;
        WifiManager.WifiLock wifi = null;
        try {
            wake = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "frameplay:transferencias");
            wifi = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "frameplay:transferencias");
        } catch (Throwable ignored) {}
        OfflineStore s = store(this);
        Set<String> blocked = new HashSet<>();
        int failures = 0;
        try {
            while (!dead) {
                JSONObject it = s.next(blocked);
                if (it == null) {
                    if (blocked.isEmpty()) break;
                    Thread.sleep(10_000);
                    blocked.clear();
                    continue;
                }
                String id = it.optString("id");
                String wait = !online() ? "sem_rede" : wifiOnly(this) && !onWifi() ? "sem_wifi" : "";
                if (!wait.isEmpty()) {
                    if (!wait.equals(it.optString("reason")) || !OfflineStore.QUEUED.equals(it.optString("state"))) {
                        s.update(id, "state", OfflineStore.QUEUED, "reason", wait);
                        foreground(note(null, 0));
                        changed();
                    }
                    release(wake, wifi);
                    Thread.sleep(5_000);
                    continue;
                }
                boolean rd = "rd".equals(it.optString("provider"));
                if (rd && (holdRd || rdBusy(s.secret(id)))) {
                    s.update(id, "state", OfflineStore.QUEUED, "reason", "rd_em_uso");
                    blocked.add(id);
                    foreground(note(null, 0));
                    changed();
                    continue;
                }
                try { if (wake != null) wake.acquire(6 * 3600_000L); if (wifi != null) wifi.acquire(); } catch (Throwable ignored) {}
                s.update(id, "state", OfflineStore.ACTIVE, "reason", "");
                activeId = id;
                changed();
                extras(s, id);
                long before = s.part(id).length();
                OfflineDownload.Result r = download(s, id, rd);
                activeId = "";
                if (r == OfflineDownload.Result.DONE) {
                    JSONObject now = s.get(id);
                    if (now != null && s.part(id).renameTo(s.video(now))) {
                        s.update(id, "state", OfflineStore.DONE, "reason", "", "done", s.video(now).length());
                        extras(s, id);
                    } else s.move(id, OfflineStore.ACTIVE, OfflineStore.ERROR, "incompleto");
                    failures = 0;
                } else if (r == OfflineDownload.Result.NO_SPACE) s.move(id, OfflineStore.ACTIVE, OfflineStore.ERROR, "sem_espaco");
                else if (r == OfflineDownload.Result.SOURCE_GONE) s.move(id, OfflineStore.ACTIVE, OfflineStore.ERROR, "fonte");
                else if (r == OfflineDownload.Result.NET_ERROR) {
                    failures = s.part(id).length() > before ? 0 : failures + 1;
                    if (failures >= 12 && online()) { s.move(id, OfflineStore.ACTIVE, OfflineStore.ERROR, "servidor"); failures = 0; }
                    else {
                        s.move(id, OfflineStore.ACTIVE, OfflineStore.QUEUED, online() ? "servidor" : "sem_rede");
                        changed();
                        Thread.sleep(Math.min(60_000, 3_000L << Math.min(failures, 5)));
                    }
                } else s.move(id, OfflineStore.ACTIVE, OfflineStore.QUEUED, rd && holdRd ? "rd_em_uso" : "");   // parado (pausa, apagado, Wi-Fi, RD)
                changed();
            }
        } catch (InterruptedException ignored) {
        } finally {
            release(wake, wifi);
            activeId = "";
            worker = null;
            if (!dead) {
                if (s.pending()) kick(this);   // entrou algo mesmo no fim
                else { kick(this); stopForeground(true); stopSelf(); }
            }
        }
    }

    private static void release(PowerManager.WakeLock wake, WifiManager.WifiLock wifi) {
        try { if (wake != null && wake.isHeld()) wake.release(); } catch (Throwable ignored) {}
        try { if (wifi != null && wifi.isHeld()) wifi.release(); } catch (Throwable ignored) {}
    }

    private OfflineDownload.Result download(OfflineStore s, String id, boolean rd) {
        JSONObject it = s.get(id), sec = s.secret(id);
        if (it == null) return OfflineDownload.Result.STOPPED;
        JSONObject em = sec.optJSONObject("emUso");
        final String[] play = {null};
        final long[] beat = {0};
        if (rd && em != null) {
            emUsoTitle = "⇩ " + title(it);
            play[0] = emUsoStart(em, emUsoTitle);
            beat[0] = System.currentTimeMillis();
        }
        try {
            return OfflineDownload.run(sec.optString("url"), s.part(id), it.optLong("total"), it.optString("etag"), it.optLong("expected"), new OfflineDownload.Env() {
                @Override public boolean stopRequested() {
                    JSONObject now = s.get(id);
                    return dead || now == null || !OfflineStore.ACTIVE.equals(now.optString("state")) || (rd && holdRd) || (wifiOnly(OfflineService.this) && !onWifi());
                }
                @Override public long freeBytes() { return s.media.getUsableSpace(); }
                @Override public void progress(long done, long total, String etag) {
                    JSONObject now = s.get(id);
                    if (now == null) return;
                    s.update(id, "done", done, "total", total, "etag", etag);
                    foreground(note(now, total > 0 ? (int) (done * 100 / total) : 0));
                    changed();
                    if (play[0] != null && System.currentTimeMillis() - beat[0] > 55_000) {
                        beat[0] = System.currentTimeMillis();
                        emUsoCall(em, "playingBeat", "playId", play[0]);
                    }
                }
                @Override public String refreshUrl() { return refresh(s, id); }
                @Override public void restarted() { s.update(id, "notice", "recomecou", "done", 0, "total", 0, "etag", ""); }
            });
        } finally {
            if (play[0] != null) emUsoCall(em, "playingStop", "playId", play[0]);
            emUsoTitle = "";
        }
    }

    /** volta a pedir aos addons e escolhe a MESMA fonte (mesmo addon e ficheiro; sem nome de ficheiro, mesmo título e tamanho) */
    private String refresh(OfflineStore s, String id) {
        JSONObject it = s.get(id), sec = s.secret(id);
        if (it == null) return null;
        List<EpisodeFlow.Src> list = SourceResolver.streams(SourceResolver.parseBases(sec.optString("bases")), it.optString("type"), it.optString("videoId"), 20_000);
        String url = sameSource(list, sec.optString("srcAddon"), sec.optString("srcName"), sec.optString("srcTitle"), sec.optString("srcFile"));
        if (url != null) s.updateSecret(id, "url", url);
        return url;
    }

    static String sameSource(List<EpisodeFlow.Src> list, String addon, String name, String title, String file) {
        for (EpisodeFlow.Src c : list)
            if (!c.url.isEmpty() && c.addon.equals(addon) && !file.isEmpty() && c.filename.equals(file) && c.name.equals(name.replace('\n', ' ').trim())) return c.url;
        for (EpisodeFlow.Src c : list)
            if (!c.url.isEmpty() && c.addon.equals(addon) && !file.isEmpty() && c.filename.equals(file)) return c.url;
        for (EpisodeFlow.Src c : list)
            if (!c.url.isEmpty() && c.addon.equals(addon) && file.isEmpty() && c.title.equals(title.trim())) return c.url;
        return null;
    }

    // ---------- cartaz e legendas (guardados ao lado do vídeo) ----------
    private void extras(OfflineStore s, String id) {
        JSONObject it = s.get(id), sec = s.secret(id);
        if (it == null) return;
        try {
            String p = it.optString("posterUrl");
            if (p.startsWith("http") && !s.poster(id).isFile()) {
                byte[] b = HttpFetch.get(p, 6000, 8000, 12_000);
                if (b != null) save(s.poster(id), b);
            }
        } catch (Throwable ignored) {}
        if (it.optJSONArray("subs") != null) return;
        try {
            SubtitleSync.SearchResult r = SubtitleAddons.search(SubtitleSync.SUBS_BASE, it.optString("type"), it.optString("videoId"), "", sec.optString("srcFile"),
                    SubtitleAddons.accountAddons(sec.optString("subBases", "[]")));
            JSONArray subs = new JSONArray();
            for (SubtitleSync.Found f : r.pt) {
                if (subs.length() >= 4 || f.ai) continue;
                try {
                    byte[] raw = HttpFetch.get(f.url, 6000, 8000, 15_000);
                    String text = raw == null ? null : SubtitleText.decode(raw);
                    if (text == null || text.trim().isEmpty()) continue;
                    File out = new File(s.media, id + ".sub" + subs.length() + ".srt");
                    save(out, text.getBytes(StandardCharsets.UTF_8));
                    subs.put(new JSONObject().put("file", out.getName()).put("lang", ptLang(f.lang)).put("name", f.origin.isEmpty() ? "OpenSubtitles" : f.origin));
                } catch (Throwable ignored) {}
            }
            if (r.ok) s.update(id, "subs", subs);
        } catch (Throwable ignored) {}
    }

    /** a língua como o leitor a conhece: pob (Brasil) ou por */
    static String ptLang(String lang) {
        String l = lang == null ? "" : lang.toLowerCase(java.util.Locale.ROOT);
        return l.contains("br") || l.contains("pob") || l.contains("ptb") ? "pob" : "por";
    }

    private static void save(File f, byte[] b) throws java.io.IOException {
        try (FileOutputStream out = new FileOutputStream(f)) { out.write(b); }
    }

    // ---------- «em uso» (o Worker já publicado) ----------
    private static final String API = "https://frameplay-contas.frameplay-casa.workers.dev/api/";

    private static JSONObject emUsoCall(JSONObject em, String method, String key, String value) {
        HttpURLConnection c = null;
        try {
            JSONObject body = new JSONObject().put("authKey", em.optString("authKey")).put("type", Character.toUpperCase(method.charAt(0)) + method.substring(1));
            if (key != null) body.put(key, value);
            if ("playingStart".equals(method)) body.put("provider", "rd").put("profileId", em.optString("profileId")).put("profileName", em.optString("profileName"))
                    .put("device", "phone").put("deviceId", em.optString("deviceId") + "-dl").put("title", value);
            c = (HttpURLConnection) new URL(API + method).openConnection();
            c.setConnectTimeout(5000);
            c.setReadTimeout(5000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
            try (java.io.InputStream in = c.getInputStream()) {
                byte[] b = new byte[4096];
                int n;
                while ((n = in.read(b)) > 0) buf.write(b, 0, n);
            }
            return new JSONObject(new String(buf.toByteArray(), StandardCharsets.UTF_8)).optJSONObject("result");
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String emUsoStart(JSONObject em, String title) {
        JSONObject r = emUsoCall(em, "playingStart", "title", title);
        return r == null ? null : r.optString("playId", null);
    }

    /** outro aparelho (ou este, a ver) está no Real-Debrid? Sem resposta não há bloqueio (como na janela de fontes) */
    private static boolean rdBusy(JSONObject sec) {
        JSONObject em = sec.optJSONObject("emUso");
        if (em == null) return false;
        JSONObject r = emUsoCall(em, "playingList", "deviceId", em.optString("deviceId") + "-dl");
        JSONArray a = r == null ? null : r.optJSONArray("playing");
        if (a != null) for (int i = 0; i < a.length(); i++) if ("rd".equals(a.optJSONObject(i) == null ? "" : a.optJSONObject(i).optString("provider"))) return true;
        return false;
    }
}
