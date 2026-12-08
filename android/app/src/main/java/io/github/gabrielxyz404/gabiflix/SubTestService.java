package io.github.gabrielxyz404.gabiflix;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.app.UiModeManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Teste de legendas em segundo plano: serviço em primeiro plano com a notificação "Teste de legendas: 37/300 · 1,2 GB", que continua com o ecrã bloqueado ou a
 * app fechada até acabar ou ser cancelado. O estado é guardado a cada título (sobrevive à morte do processo: "Retomar"). Resultados em
 * filesDir/subtest/resultados.json e resumo.txt (sem endereços, chaves nem tokens).
 */
public class SubTestService extends Service {
    static final String ACTION_START = "gf.subtest.start", ACTION_CANCEL = "gf.subtest.cancel", ACTION_RESUME = "gf.subtest.resume";
    private static final String CHANNEL = "gf-subtest";
    private static final int NOTIF_ID = 4711;

    /** o estado que a ecrã mostra (null = nada a correr nem guardado); o último estado também fica depois do fim */
    static volatile SubTestEngine.State current;
    static volatile boolean running;
    private static volatile SubTestEngine engine;

    private PowerManager.WakeLock wake;
    private Thread worker;
    private SubTestMeasure measure;
    private long lastNotif;
    private volatile boolean ended;

    static File dir(Context c) { File d = new File(c.getFilesDir(), "subtest"); d.mkdirs(); return d; }
    static File stateFile(Context c) { return new File(dir(c), "estado.bin"); }
    static File jsonFile(Context c) { return new File(dir(c), "resultados.json"); }
    static File summaryFile(Context c) { return new File(dir(c), "resumo.txt"); }
    /** resumo + tabela por título (o mesmo texto do .txt descarregado) */
    static File txtFile(Context c) { return new File(dir(c), "resultados.txt"); }

    static SubTestEngine.State load(Context c) {
        try (ObjectInputStream in = new ObjectInputStream(new FileInputStream(stateFile(c)))) { return (SubTestEngine.State) in.readObject(); } catch (Throwable t) { return null; }
    }

    /** o último teste TERMINADO e não cancelado (com linhas) fica guardado em subtest/anterior/ quando se começa outro: um "Começar" por engano, ou um teste cancelado, não o apaga */
    static File prevDir(Context c) { return new File(dir(c), "anterior"); }

    static SubTestEngine.State loadPrevious(Context c) {
        try (ObjectInputStream in = new ObjectInputStream(new FileInputStream(new File(prevDir(c), "estado.bin")))) {
            SubTestEngine.State s = (SubTestEngine.State) in.readObject();
            return s != null && s.finished && !s.rows.isEmpty() ? s : null;
        } catch (Throwable t) { return null; }
    }

    private static void keepPrevious(Context c) {
        try {
            SubTestEngine.State old = load(c);
            if (old == null || !old.finished || old.cancelled || old.rows.isEmpty()) return;   // um cancelado não substitui o anterior
            File d = prevDir(c); d.mkdirs();
            java.nio.file.CopyOption rep = java.nio.file.StandardCopyOption.REPLACE_EXISTING;
            for (File f : new File[]{jsonFile(c), txtFile(c)}) if (f.exists()) Files.copy(f.toPath(), new File(d, f.getName()).toPath(), rep);
            Files.copy(stateFile(c).toPath(), new File(d, "estado.bin").toPath(), rep);   // o estado por último: é ele que marca o anterior como válido
        } catch (Throwable ignored) {}
    }

    /** cópia profunda do estado no último título acabado (feita na thread do teste, por isso consistente): é o que o botão "Descarregar resultados" usa enquanto o teste corre */
    private static volatile byte[] snapBytes;

    private static void save(Context c, SubTestEngine.State s) {
        try {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            try (ObjectOutputStream o = new ObjectOutputStream(bo)) { o.writeObject(s); }
            byte[] b = bo.toByteArray();
            snapBytes = b;
            try (FileOutputStream f = new FileOutputStream(stateFile(c))) { f.write(b); }
        } catch (Throwable ignored) {}
    }

    /** os resultados parciais (até ao último título acabado) de um teste a correr, ou null se ainda não há estado */
    static SubTestEngine.State partial() {
        byte[] b = snapBytes;
        if (b == null) return null;
        try (java.io.ObjectInputStream in = new ObjectInputStream(new java.io.ByteArrayInputStream(b))) { return (SubTestEngine.State) in.readObject(); } catch (Throwable t) { return null; }
    }

    /** o cancelamento chegou antes de o motor existir: o motor, quando nascer, começa já cancelado */
    private static volatile boolean cancelAsked;

    static void start(Context c, SubTestEngine.Config cfg, String authKey) {
        c.getSharedPreferences("subtest", Context.MODE_PRIVATE).edit().putString("auth", authKey == null ? "" : authKey).apply();
        SubTestEngine.State s = SubTestEngine.fresh(cfg);
        cancelAsked = false;
        keepPrevious(c);
        save(c, s);
        current = s;
        Intent i = new Intent(c, SubTestService.class).setAction(ACTION_START);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }

    static void resume(Context c) {
        Intent i = new Intent(c, SubTestService.class).setAction(ACTION_RESUME);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }

    static void cancel(Context c) {
        if (running) cancelAsked = true;
        SubTestEngine e = engine;
        if (e != null) e.cancel();
        c.startService(new Intent(c, SubTestService.class).setAction(ACTION_CANCEL));
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent == null ? ACTION_RESUME : intent.getAction();
        if (ACTION_CANCEL.equals(a)) {
            SubTestEngine e = engine;
            if (e != null) e.cancel();
            SubTestMeasure m = measure;
            if (m != null) m.cancel();
            if (e == null && !running) stopSelf();   // a correr mas ainda sem motor: o motor nasce cancelado (cancelAsked)
            return START_NOT_STICKY;
        }
        startForegroundCompat(notification("Teste de legendas: a preparar…", true));
        if (running) return START_STICKY;
        SubTestEngine.State s = current != null && ACTION_START.equals(a) ? current : load(this);
        if (s == null || (s.finished && !ACTION_START.equals(a))) { stopForeground(true); stopSelf(); return START_NOT_STICKY; }
        s.finished = false; s.cancelled = false;
        current = s;
        running = true;
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gabiflix:subtest");
        wake.acquire(12 * 60 * 60 * 1000L);
        final String auth = getSharedPreferences("subtest", MODE_PRIVATE).getString("auth", "");
        final SubTestEngine.State st = s;
        worker = new Thread(() -> runAll(st, auth), "gf-subtest");
        worker.start();
        return START_STICKY;
    }

    private void runAll(SubTestEngine.State st, String auth) {
        try {
            measure = new SubTestMeasure(this, st.cfg, auth);
            SubTestEngine e = new SubTestEngine(st, measure, new AndroidEnv(this), s -> {
                save(this, s);
                wakeFor(s.pausedReason.isEmpty() && !s.finished);
                maybeNotify(s);
            });
            e.onTick(this::maybeNotify);   // a cada segundo, mesmo no meio de um título longo (só a notificação; guardar o estado fica para o fim de cada título)
            engine = e;
            if (cancelAsked) e.cancel();
            e.run();
            // resultados
            try {
                Files.write(jsonFile(this).toPath(), SubTestReport.json(st).getBytes(StandardCharsets.UTF_8));
                Files.write(summaryFile(this).toPath(), SubTestReport.summary(st).getBytes(StandardCharsets.UTF_8));
                Files.write(txtFile(this).toPath(), SubTestReport.txt(st).getBytes(StandardCharsets.UTF_8));
            } catch (Throwable ignored) {}
            save(this, st);
            if (st.cfg.mockBase != null) {   // só nos testes automáticos (servidor falso): cópia legível pelo adb, sem run-as
                try {
                    File x = new File(getExternalFilesDir(null), "subtest"); x.mkdirs();
                    Files.copy(jsonFile(this).toPath(), new File(x, "resultados.json").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    Files.copy(summaryFile(this).toPath(), new File(x, "resumo.txt").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    Files.copy(txtFile(this).toPath(), new File(x, "resultados.txt").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                } catch (Throwable t2) { android.util.Log.w("GabiFlixPlayer", "SubTest copia para o adb falhou: " + t2); }
                android.util.Log.i("GabiFlixPlayer", "SubTest fim cancelado=" + st.cancelled);
            }
            if (measure != null) { measure.clearCache(); }
            ended = true;
            notify(notification("Teste de legendas concluído · " + SubTestReport.bytes(st.bytesLight + st.bytesAudio), false));
        } catch (Throwable t) {
            st.finished = true;
            st.phaseNote = SubTestReport.clean(String.valueOf(t));
            save(this, st);
        } finally {
            if (measure != null) measure.close();
            engine = null;
            try { getSharedPreferences("subtest", MODE_PRIVATE).edit().remove("auth").apply(); } catch (Throwable ignored) {}   // a chave não fica guardada depois do teste
            running = false;
            if (wake != null && wake.isHeld()) wake.release();
            stopForeground(false);
            stopSelf();
        }
    }

    /** no máximo uma atualização por segundo, nunca depois do fim */
    private synchronized void maybeNotify(SubTestEngine.State s) {
        long now = System.currentTimeMillis();
        if (ended || s.finished || now - lastNotif < 1000) return;
        lastNotif = now;
        notify(notification(text(s), true, big(s)));
    }

    /** a linha curta: "Teste de legendas: 3/300 · 1,2 GB · Gigantes de Aço · áudio (janela 2/3)" */
    private static String text(SubTestEngine.State s) {
        String t = SubTestReport.statusLine(s);
        if (!s.pausedReason.isEmpty()) return t + " · em pausa (" + s.pausedReason + ")";
        String t2 = s.curTitle == null ? "" : s.curTitle, p = SubTestReport.stepText(s.curStep);
        if (!t2.isEmpty()) t += " · " + t2 + (p.isEmpty() ? "" : " · " + p);
        else if (!p.isEmpty()) t += " · " + p;
        return t;
    }

    /** o texto completo (ao expandir a notificação): linha "A medir" e tempo/estimativa */
    private static String big(SubTestEngine.State s) {
        String now = SubTestReport.nowLine(s);
        return SubTestReport.statusLine(s) + (now.isEmpty() ? "" : "\n" + now) + "\n" + SubTestReport.timeLine(s);
    }

    private void notify(Notification n) {
        try { ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NOTIF_ID, n); } catch (Throwable ignored) {}
    }

    private void startForegroundCompat(Notification n) {
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            else startForeground(NOTIF_ID, n);
        } catch (Throwable t) {   // Android 12+: arranque em segundo plano (reinício START_STICKY) sem permissão para primeiro plano
            android.util.Log.w("GabiFlixPlayer", "SubTest startForeground falhou: " + t);
            stopSelf();
        }
    }

    /** Android 15: o tipo dataSync tem teto de 6 h e o sistema chama isto (método novo da API 35; sem @Override para compilar com a API 34) */
    public void onTimeout(int startId, int fgsType) {
        SubTestEngine e = engine;
        if (e != null) e.cancel();
        SubTestMeasure m = measure;
        if (m != null) m.cancel();
    }

    /** o wake lock só vale enquanto o teste trabalha: nas pausas (sem Wi-Fi, bateria fraca, a ver outra coisa) fica solto */
    private synchronized void wakeFor(boolean working) {
        try {
            if (wake == null) return;
            if (working && !wake.isHeld()) wake.acquire(12 * 60 * 60 * 1000L);
            else if (!working && wake.isHeld()) wake.release();
        } catch (Throwable ignored) {}
    }

    private Notification notification(String text, boolean ongoing) { return notification(text, ongoing, null); }

    private Notification notification(String text, boolean ongoing, String bigText) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Teste de legendas", NotificationManager.IMPORTANCE_LOW));
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("FramePlay").setContentText(text).setOngoing(ongoing).setOnlyAlertOnce(true);
        if (bigText != null) b.setStyle(new Notification.BigTextStyle().bigText(bigText));
        int fl = Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT : PendingIntent.FLAG_UPDATE_CURRENT;
        b.setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, SubTestActivity.class), fl));
        if (ongoing) b.addAction(new Notification.Action.Builder(null, "Cancelar", PendingIntent.getService(this, 1, new Intent(this, SubTestService.class).setAction(ACTION_CANCEL), fl)).build());
        return b.build();
    }

    @Override public void onDestroy() {
        if (wake != null && wake.isHeld()) wake.release();
        super.onDestroy();
    }

    /** rede, bateria e "a ver outra coisa" (só na TV) */
    static final class AndroidEnv implements SubTestEngine.Env {
        private final Context c;
        AndroidEnv(Context c) { this.c = c.getApplicationContext(); }

        @Override public int netKind() {
            try {
                ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
                Network n = cm.getActiveNetwork();
                NetworkCapabilities nc = n == null ? null : cm.getNetworkCapabilities(n);
                if (nc == null) return SubTestEngine.NETK_NONE;
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return SubTestEngine.NETK_WIFI;
                return nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? SubTestEngine.NETK_MOBILE : SubTestEngine.NETK_NONE;
            } catch (Throwable t) { return SubTestEngine.NETK_NONE; }
        }

        @Override public boolean networkOk(int net) {
            try {
                ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
                Network n = cm.getActiveNetwork();
                NetworkCapabilities nc = n == null ? null : cm.getNetworkCapabilities(n);
                if (nc == null || !nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false;
                if (net == SubTestEngine.NET_WIFI) return nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
                return true;
            } catch (Throwable t) { return true; }
        }

        private Intent battery() { return c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)); }

        @Override public int batteryPct() {
            Intent i = battery();
            if (i == null) return -1;
            int l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), s = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            return l < 0 ? -1 : (int) (100L * l / Math.max(1, s));
        }

        @Override public boolean charging() {
            Intent i = battery();
            if (i == null) return false;
            int st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1), plug = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
            return plug != 0 || st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
        }

        @Override public boolean userBusy() {
            try {
                UiModeManager um = (UiModeManager) c.getSystemService(Context.UI_MODE_SERVICE);
                boolean tv = um != null && um.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION;
                return PlayerActivity.visible;   // telemóvel e TV: o teste não disputa rede e CPU com um filme
            } catch (Throwable t) { return false; }
        }

        @Override public void sleep(long ms) throws InterruptedException { Thread.sleep(ms); }
        @Override public long now() { return System.currentTimeMillis(); }
    }
}
