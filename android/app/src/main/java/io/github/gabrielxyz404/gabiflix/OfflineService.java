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
    /** o leitor está aberto: não se descarrega o modelo de tradução ao mesmo tempo que ele */
    static volatile boolean playerOpen;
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
        boolean extra = BuildConfig.TRANSFERENCIAS && !pending && nextExtra(c) != null;
        try {
            c.getPackageManager().setComponentEnabledSetting(new ComponentName(c, OfflineBoot.class),
                    pending ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        } catch (Throwable ignored) {}
        if (!pending && !extra) return;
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
                    String left = nextExtra(this);
                    if (left != null) {
                        lastTry.put(left, android.os.SystemClock.elapsedRealtime());
                        extras(s, left);
                        changed();
                        continue;
                    }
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
        if (it.optJSONArray("subs") == null) try {
            SubtitleSync.SearchResult r = SubtitleAddons.search(SubtitleSync.SUBS_BASE, it.optString("type"), it.optString("videoId"), "", sec.optString("srcFile"),
                    SubtitleAddons.accountAddons(sec.optString("subBases", "[]")));
            saveSubs(s, id, r, url -> {
                byte[] raw = HttpFetch.get(url, 6000, 8000, 15_000);
                return raw == null ? null : SubtitleText.decode(raw);
            });
        } catch (Throwable ignored) {}
        if (Build.VERSION.SDK_INT >= 24) model(s, id);
    }

    interface SubText { String get(String url) throws Exception; }

    /** a língua das legendas pedida (a do perfil); sem escolha, português */
    static String subLang(JSONObject it) {
        String l = it.optString("subLang");
        for (String o : SubtitleSync.OTHER_LANGS) if (o.equals(l)) return l;
        return "pt";
    }

    /** até 4 na língua do perfil e 2 em inglês de reserva. false = a pesquisa (ou a descarga) falhou: não se grava nada e volta-se a tentar com rede */
    static boolean saveSubs(OfflineStore s, String id, SubtitleSync.SearchResult r, SubText net) {
        JSONObject it = s.get(id);
        if (it == null || !r.ok) return false;
        String lang = subLang(it);
        JSONArray subs = new JSONArray();
        int wanted = 0;
        for (SubtitleSync.Found f : r.of(lang)) if (!f.ai) wanted++;
        int got = fetch(s, id, r.of(lang), 4, "pt".equals(lang) ? null : lang, net, subs);
        if (wanted > 0 && got == 0) return false;
        if (!"en".equals(lang)) fetch(s, id, r.enMain.isEmpty() ? r.en : r.enMain, 2, "en", net, subs);
        s.update(id, "subs", subs, "subsNone", got == 0);
        return true;
    }

    /** {@code lang} null = português (por ou pob conforme o addon) */
    private static int fetch(OfflineStore s, String id, List<SubtitleSync.Found> list, int max, String lang, SubText net, JSONArray out) {
        int got = 0;
        for (SubtitleSync.Found f : list) {
            if (got >= max) break;
            if (f.ai) continue;
            try {
                String text = net.get(f.url);
                if (text == null || text.trim().isEmpty()) continue;
                String name = OfflineStore.SUB_DIR + "/" + id + ".sub" + out.length() + ".srt";
                File file = new File(s.media, name);
                file.getParentFile().mkdirs();
                save(file, text.getBytes(StandardCharsets.UTF_8));
                String code = lang == null ? ptLang(f.lang) : SubtitleSync.otherLangOf(f.lang).equals(lang) ? f.lang : lang;
                out.put(new JSONObject().put("file", name).put("lang", code).put("name", f.origin.isEmpty() ? "OpenSubtitles" : f.origin));
                got++;
            } catch (Throwable ignored) {}
        }
        return got;
    }

    // ---------- o modelo do tradutor (do inglês para a língua do perfil, no aparelho) ----------
    static boolean hasEnglish(JSONObject it) {
        JSONArray a = it.optJSONArray("subs");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && "en".equals(SubtitleSync.otherLangOf(o.optString("lang")))) return true;
        }
        return false;
    }

    /** a tradução serve a esta transferência: sem legendas na língua do perfil, com inglês guardado, tradução ligada e o aparelho capaz */
    static boolean translatable(JSONObject it, String unavailable) {
        return TradutorRegras.target(subLang(it)) && it.optBoolean("subsNone") && it.optBoolean("traducao", true) && hasEnglish(it) && unavailable == null;
    }

    static boolean wantsModel(JSONObject it, String unavailable, boolean present) { return !present && translatable(it, unavailable); }

    private boolean needsModel(JSONObject it) {
        return Build.VERSION.SDK_INT >= 24 && wantsModel(it, TradutorFlow.unavailable(this, false, true), TradutorModelo.present(TradutorFlow.modelDir(this, subLang(it))));
    }

    /** só com o leitor fechado (ele descarrega o mesmo modelo para a mesma pasta) e respeitando «Só por Wi-Fi»; falhar nunca estraga a transferência */
    @android.annotation.TargetApi(24)
    private void model(OfflineStore s, String id) {
        JSONObject it = s.get(id);
        if (it == null || playerOpen || !needsModel(it) || !online() || wifiOnly(this) && !onWifi()) return;
        try {
            TradutorModelo.download(TradutorFlow.modelDir(this, subLang(it)), subLang(it), (done, total) -> {}, () -> dead || playerOpen || wifiOnly(OfflineService.this) && !onWifi());
        } catch (Throwable t) {
            CrashReporter.crumb("Transferências: o modelo de tradução não descarregou (" + t.getClass().getSimpleName() + ")");
        }
    }

    // ---------- o que ficou por fazer depois do vídeo (legendas que falharam, modelo) ----------
    private static final long RETRY_MS = 10 * 60_000L;
    private static final java.util.Map<String, Long> lastTry = new java.util.concurrent.ConcurrentHashMap<>();

    /** um transferido a que faltam as legendas (ou o modelo), que se possa tentar agora */
    private static String nextExtra(Context c) {
        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(CONNECTIVITY_SERVICE);
        NetworkInfo n = cm.getActiveNetworkInfo();
        if (n == null || !n.isConnected() || playerOpen) return null;
        boolean wifi = n.getType() == ConnectivityManager.TYPE_WIFI || n.getType() == ConnectivityManager.TYPE_ETHERNET;
        if (wifiOnly(c) && !wifi) return null;
        for (JSONObject it : store(c).all()) {
            if (!OfflineStore.DONE.equals(it.optString("state"))) continue;
            Long at = lastTry.get(it.optString("id"));
            if (at != null && android.os.SystemClock.elapsedRealtime() - at < RETRY_MS) continue;
            boolean model = Build.VERSION.SDK_INT >= 24 && wantsModel(it, TradutorFlow.unavailable(c, false, true), TradutorModelo.present(TradutorFlow.modelDir(c, subLang(it))));
            if (it.optJSONArray("subs") == null || model) return it.optString("id");
        }
        return null;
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
