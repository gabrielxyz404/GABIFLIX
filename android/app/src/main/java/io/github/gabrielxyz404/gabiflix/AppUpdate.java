package io.github.gabrielxyz404.gabiflix;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Atualização do app dentro do próprio app: partes comuns à TV (tv/Updater) e ao celular (MainActivity).
 * Lê a release do GitHub (etiqueta "tv" ou "android"), compara o build (1.0.N do marcador) com o versionCode, baixa o APK certo para o processador (ApkChoice) e abre o instalador do sistema.
 * Só o celular usa a verificação automática e o diálogo de {@link #checkAuto}/{@link #checkManual}; o fluxo da TV continua no Updater.
 */
public final class AppUpdate {
    private AppUpdate() {}

    public static final String TAG_TV = "tv";
    public static final String TAG_PHONE = "android";

    private static final long AUTO_EVERY_MS = 6L * 60 * 60 * 1000;
    private static final String PREFS = "gf_update";
    private static final String KEY_LAST = "last_check";

    private static final ExecutorService IO = Executors.newFixedThreadPool(2, r -> { Thread t = new Thread(r, "gf-update"); t.setDaemon(true); return t; });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** o que a release publicada diz: número do build (o N do marcador 1.0.N, ou -1), a versão mostrada ("2.6") e o endereço do FramePlay.apk (ou null) */
    public static final class Release {
        public final long latest;
        public final String version;
        public final String url;
        /** tamanho e "sha256:…" do APK escolhido (0 e "" se a release não os diz) e o corpo da release (novidades) */
        public final long size;
        public final String digest;
        public final String body;
        Release(long latest, String version, String url) { this(latest, version, url, 0, "", ""); }
        Release(long latest, String version, String url, long size, String digest, String body) {
            this.latest = latest; this.version = version; this.url = url; this.size = size; this.digest = digest; this.body = body;
        }
        /** "Nova atualização disponível." se a versão mostrada é a instalada, senão "Versão 1.0 disponível." (o build fica interno) */
        public String offerText(Context c) { return ReleaseVersion.offerText(version, BuildConfigHelper.versionName(c)); }
    }

    /** textos de cada tela (a TV mantém os dela; o celular usa português de Portugal) */
    public static final class Texts {
        final String progressTitle, downloadFail, needPermission, installFail;
        Texts(String progressTitle, String downloadFail, String needPermission, String installFail) {
            this.progressTitle = progressTitle; this.downloadFail = downloadFail; this.needPermission = needPermission; this.installFail = installFail;
        }
        /** exatamente os textos que a TV sempre usou */
        public static Texts tv() {
            return new Texts("A transferir a atualização…", "Não foi possível transferir a atualização.",
                    "Permite que o FramePlay instale aplicações e carrega em Atualizar de novo.",
                    "Abre o Downloader para instalar: " + Site.tvHint());
        }
        static Texts phone() {
            return new Texts("A transferir a atualização…", "Não foi possível transferir a atualização.",
                    "Permite que o FramePlay instale aplicações e volta para continuar a atualização.",
                    "Não foi possível abrir o instalador. Tenta outra vez mais tarde.");
        }
    }

    // ------------------------------------------------------------------ release

    // o que cada endereço respondeu da última vez e o seu ETag: se não mudou, o servidor diz só «304» e usa-se o guardado
    private static final java.util.Map<String, String[]> READ = new java.util.concurrent.ConcurrentHashMap<>();

    private static String get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(15000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "FramePlay");
        c.setRequestProperty("Accept", "application/json");
        String[] seen = READ.get(url);
        if (seen != null) c.setRequestProperty("If-None-Match", seen[0]);
        try {
            int code = c.getResponseCode();
            if (code == 304 && seen != null) return seen[1];
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            if (in == null) throw new IOException("HTTP " + code);
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int r;
            while ((r = in.read(b)) > 0) buf.write(b, 0, r);
            in.close();
            String s = new String(buf.toByteArray(), StandardCharsets.UTF_8);
            if (code >= 400) throw new IOException("HTTP " + code + ": " + s.substring(0, Math.min(200, s.length())));
            String etag = c.getHeaderField("ETag");
            if (etag != null) READ.put(url, new String[]{etag, s});
            else READ.remove(url);
            return s;
        } finally {
            c.disconnect();
        }
    }

    // só para os testes automáticos: lê a release de uma pasta servida pelo runner (a API do GitHub limita os pedidos do mesmo IP)
    private static volatile String testBase;

    public static void testRelease(String base) {
        if (base != null && base.startsWith("http://10.0.2.2")) testBase = base.endsWith("/") ? base : base + "/";
    }

    /** lê a release pelo nome novo do repositório e, se não responder, pelo antigo. Chamar fora da thread principal. */
    public static String releaseJson(String tag) throws Exception {
        if (testBase != null) return get(testBase + tag + ".json");
        Exception last = null;
        for (String r : Site.REPOS) {
            try { return get("https://api.github.com/repos/gabrielxyz404/" + r + "/releases/tags/" + tag); }
            catch (Exception e) { last = e; }
        }
        throw last;
    }

    /** busca e lê a release da etiqueta ("tv" ou "android"). Chamar fora da thread principal. */
    public static Release fetch(String tag) throws Exception {
        JSONObject rel = new JSONObject(releaseJson(tag));
        // o build vem do marcador escondido "<!-- build 1.0.N -->" (ou do formato antigo "Versão 1.0.N"); a versão mostrada vem de "Versão X.Y"
        long latest = ReleaseVersion.build(rel.optString("name"), rel.optString("body"));
        String version = ReleaseVersion.marketing(rel.optString("body"));
        java.util.ArrayList<String> names = new java.util.ArrayList<>(), urls = new java.util.ArrayList<>();
        JSONArray assets = rel.optJSONArray("assets");
        if (assets != null) for (int i = 0; i < assets.length(); i++) {
            JSONObject as = assets.getJSONObject(i);
            names.add(as.optString("name"));
            urls.add(as.optString("browser_download_url"));
        }
        // o APK leve do processador deste aparelho (FramePlay-<abi>.apk); sem ele, o universal FramePlay.apk (o das versões antigas), e só sem esse, qualquer .apk
        java.util.List<String> abis = Build.SUPPORTED_ABIS == null ? null : java.util.Arrays.asList(Build.SUPPORTED_ABIS);
        String url = ApkChoice.pick(names, urls, abis);
        android.util.Log.i("GFUpdate", "apks da release: " + names + " processadores: " + abis + " -> " + (url == null ? "nenhum" : url.substring(url.lastIndexOf('/') + 1)));
        long size = 0;
        String digest = "";
        if (assets != null && url != null) for (int i = 0; i < assets.length(); i++) {
            JSONObject as = assets.getJSONObject(i);
            if (!url.equals(as.optString("browser_download_url"))) continue;
            size = as.optLong("size", 0);
            digest = as.isNull("digest") ? "" : as.optString("digest", "");
        }
        return new Release(latest, version, url, size, digest, rel.optString("body"));
    }

    /** só para os testes: há uma release de mentira montada? */
    public static boolean testing() { return testBase != null; }

    public static long versionCode(Context c) {
        try {
            android.content.pm.PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode;
        } catch (Exception e) { return 0; }
    }

    // ------------------------------------------------------------------ transferir e instalar

    /** baixa o APK com o progresso numa janela e, quando acaba, abre o instalador. */
    public static void download(Activity a, String url, Texts t, boolean continueAfterPermission) {
        download(a, url, t, continueAfterPermission, 0, "");
    }

    /** o mesmo, a conferir também o tamanho e a soma que a release diz (0 e "" quando não os diz) */
    private static void download(Activity a, String url, Texts t, boolean continueAfterPermission, long size, String digest) {
        AlertDialog progress = new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(Textos.t(t.progressTitle)).setMessage("0%").setCancelable(false).show();
        File out = new File(a.getCacheDir(), "update/FramePlay.apk");
        IO.execute(() -> {
            try {
                int[] last = {-1};
                transfer(url, out, (got, total) -> {
                    int pct = total > 0 ? (int) (got * 100 / total) : -1;
                    if (pct != last[0]) { last[0] = pct; MAIN.post(() -> progress.setMessage(pct >= 0 ? pct + "%" : "…")); }
                });
                verify(out, size, digest);
                MAIN.post(() -> { dismiss(progress); install(a, out, t, continueAfterPermission); });
            } catch (Exception e) {
                out.delete();
                MAIN.post(() -> { dismiss(progress); Toast.makeText(a, Textos.t(t.downloadFail), Toast.LENGTH_LONG).show(); });
            }
        });
    }

    private interface Progress { void at(long got, long total); }

    private static void transfer(String url, File out, Progress progress) throws IOException {
        out.getParentFile().mkdirs();
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        int code = c.getResponseCode();
        if (code >= 300 && code < 400) { // o GitHub manda para outro endereço
            String loc = c.getHeaderField("Location");
            c.disconnect();
            c = (HttpURLConnection) new URL(loc).openConnection();
        }
        long total = Build.VERSION.SDK_INT >= 24 ? c.getContentLengthLong() : c.getContentLength(), got = 0;
        try (InputStream in = c.getInputStream(); FileOutputStream fo = new FileOutputStream(out)) {
            byte[] b = new byte[65536];
            int r;
            while ((r = in.read(b)) > 0) {
                fo.write(b, 0, r);
                got += r;
                progress.at(got, total);
            }
        }
        c.disconnect();
        if (total > 0 && got != total) throw new IOException("download incompleto: " + got + " de " + total);
    }

    /** o ficheiro transferido tem o tamanho e a soma ("sha256:…") da publicação */
    private static void verify(File f, long size, String digest) throws Exception {
        if (size > 0 && f.length() != size) throw new IOException("tamanho errado: " + f.length() + " de " + size);
        if (digest == null || !digest.startsWith("sha256:")) return;
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
        try (InputStream in = new java.io.FileInputStream(f)) {
            byte[] b = new byte[65536];
            int r;
            while ((r = in.read(b)) > 0) md.update(b, 0, r);
        }
        StringBuilder hex = new StringBuilder();
        for (byte x : md.digest()) hex.append(String.format(java.util.Locale.ROOT, "%02x", x & 0xff));
        if (!digest.substring(7).equalsIgnoreCase(hex.toString())) throw new IOException("soma errada");
    }

    private static void dismiss(AlertDialog d) {
        try { d.dismiss(); } catch (Exception ignored) {} // a tela pode já ter sido fechada
    }

    // APK já baixado à espera de o utilizador dar a permissão "instalar apps desconhecidas" (só o celular)
    private static File waitingApk;
    private static Texts waitingTexts;

    /** abre o instalador do sistema. Sem a permissão (Android 8+), abre a definição do app; com continueAfterPermission, {@link #resumeWaiting} continua depois. */
    public static void install(Activity a, File apk, Texts t, boolean continueAfterPermission) {
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(a, Textos.t(t.needPermission), Toast.LENGTH_LONG).show();
            try {
                a.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName())));
                if (continueAfterPermission) { waitingApk = apk; waitingTexts = t; }
                return;
            } catch (Exception ignored) {} // alguns Fire TV não têm esta tela: tenta instalar mesmo assim
        }
        Uri uri = FileProvider.getUriForFile(a, a.getPackageName() + ".files", apk);
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try { a.startActivity(i); }
        catch (Exception e) { Toast.makeText(a, Textos.t(t.installFail), Toast.LENGTH_LONG).show(); }
    }

    /** ao voltar da definição de permissão: se foi dada, continua a instalação; se não, desiste. */
    public static void resumeWaiting(Activity a) {
        // o aviso da página: a transferência acabou com outra coisa à frente (o leitor); instala agora
        if (readyApk != null) { installReady(a, () -> true); return; }
        File apk = waitingApk;
        if (apk == null) return;
        Texts t = waitingTexts;
        waitingApk = null; waitingTexts = null;
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(a, Textos.t("Sem essa permissão não é possível instalar a atualização."), Toast.LENGTH_LONG).show();
            return;
        }
        if (apk.exists()) install(a, apk, t, false);
    }

    // ------------------------------------------------------------------ celular: verificação automática e manual

    // versão nova encontrada enquanto o ecrã não estava à frente (o diálogo nunca aparece por cima do player)
    // fica guardada até o utilizador responder (Instalar/Depois): se a tela for recriada ou fechada antes, a próxima a mostra de novo
    private static Release offer;
    private static long offerMine;
    private static AlertDialog offerDialog;

    /** ao abrir o app: no máximo de 6 em 6 horas, procura em segundo plano e, se houver versão nova, mostra o diálogo. */
    /** a tela está à frente? (interface própria: java.util.function.BooleanSupplier só existe a partir do Android 7) */
    public interface Front { boolean get(); }

    public static void checkAuto(Activity a, Front inFront) {
        webOwns = false; // tela nova: a página volta a dizer que é ela que mostra o aviso
        SharedPreferences sp = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long now = System.currentTimeMillis(), last = sp.getLong(KEY_LAST, 0);
        boolean cedo = last <= now && now - last < AUTO_EVERY_MS; // (relógio atrasado: last > now conta como vencido)
        android.util.Log.i("GFUpdate", "checkAuto: " + (cedo ? "menos de 6 h desde a última, não procura" : "procura"));
        if (cedo) return;
        check(a, inFront, false);
    }

    /** botão "Atualizar" do site (ponte JS): procura já e responde sempre, com diálogo ou aviso. */
    public static void checkManual(Activity a, Front inFront) {
        webOwns = false; // botão de uma página antiga: a resposta é o diálogo nativo
        Toast.makeText(a, Textos.t("A procurar atualização…"), Toast.LENGTH_SHORT).show();
        check(a, inFront, true);
    }

    private static void check(Activity a, Front inFront, boolean manual) {
        Context app = a.getApplicationContext();
        IO.execute(() -> {
            Release rel = null;
            try { rel = fetch(TAG_PHONE); } catch (Exception e) { android.util.Log.w("GFUpdate", "falhou a busca: " + e); }
            final Release r = rel;
            if (r != null) app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(KEY_LAST, System.currentTimeMillis()).apply();
            MAIN.post(() -> {
                long mine = versionCode(a);
                boolean gone = a.isFinishing() || a.isDestroyed();
                android.util.Log.i("GFUpdate", "release=" + (r == null ? "null" : r.latest + " " + r.url) + " minha=" + mine + " manual=" + manual + " frente=" + inFront.get());
                if (r == null || r.url == null) {
                    if (manual && !gone) Toast.makeText(a, Textos.t("Sem acesso às versões agora. Tente mais tarde."), Toast.LENGTH_LONG).show();
                    return;
                }
                if (r.latest <= mine) {
                    if (manual && !gone) Toast.makeText(a, Textos.t("O app já está na versão mais recente."), Toast.LENGTH_LONG).show();
                    return;
                }
                offer = r; offerMine = mine;
                // o diálogo nativo é o recurso: dá à página uns segundos para dizer que é ela que avisa
                if (manual) { offerAfter = 0; if (!gone && inFront.get()) showPendingOffer(a); return; }
                offerAfter = SystemClock.elapsedRealtime() + WEB_WAIT_MS;
                MAIN.postDelayed(() -> { if (inFront.get()) showPendingOffer(a); }, WEB_WAIT_MS);
            });
        });
    }

    /** a tela vai ser destruída: fecha o diálogo dela (a versão nova continua guardada e a próxima tela a mostra) */
    public static void screenGone() {
        AlertDialog d = offerDialog;
        offerDialog = null;
        if (d != null) { try { d.dismiss(); } catch (Exception ignored) {} }
    }

    // ------------------------------------------------------------------ celular: o aviso desenhado pela página (ui/js/aviso.js)

    /** para onde vão as respostas: window.gfUpdate(json) da página que está aberta */
    public interface Web {
        void send(String json);
        /** corre yes se a página não tiver um trailer a tocar, senão no */
        void ifNoTrailer(Runnable yes, Runnable no);
    }

    private static final long WEB_WAIT_MS = 8000;
    private static boolean webOwns;
    private static long nativeAnswered;
    private static long offerAfter;
    private static Web web;
    private static Release webRelease;   // só o que a própria app leu: a página nunca passa endereços
    private static boolean webBusy;
    private static long webDone, webTotal;
    private static File readyApk;

    /** a tela vai ser destruída: nada de lhe mandar mais respostas */
    public static void webGone() { web = null; }

    private static void say(String json) {
        if (web == null) return;
        try { web.send(json); } catch (Exception ignored) {}
    }

    private static String progressJson() {
        return "{\"state\":\"progress\",\"build\":" + (webRelease == null ? 0 : webRelease.latest) + ",\"done\":" + webDone + ",\"total\":" + webTotal + "}";
    }

    /** a página pergunta se há versão nova (e passa a ser ela a avisar). Sempre na thread principal. */
    public static void webCheck(Activity a, String lang, Web to) {
        web = to;
        webOwns = true;
        offer = null;
        screenGone();
        if (webBusy) { say(progressJson()); return; }
        long mine = versionCode(a);
        IO.execute(() -> {
            Release rel = null;
            try { rel = fetch(TAG_PHONE); } catch (Exception e) { android.util.Log.w("GFUpdate", "falhou a busca: " + e); }
            final Release r = rel;
            MAIN.post(() -> {
                if (webBusy) return;
                android.util.Log.i("GFUpdate", "página: release=" + (r == null ? "null" : r.latest + " " + r.url) + " minha=" + mine);
                if (r == null || r.url == null) { say("{\"state\":\"nocheck\"}"); return; }
                if (r.latest <= mine) { webRelease = null; say("{\"state\":\"none\"}"); return; }
                if (r.latest == nativeAnswered) return;
                webRelease = r;
                try {
                    say(new JSONObject().put("state", "offer").put("build", r.latest).put("version", r.version == null ? "" : r.version)
                            .put("size", r.size).put("notes", new JSONArray(ReleaseNotes.parse(r.body, lang))).toString());
                } catch (Exception ignored) {}
            });
        });
    }

    /** a pessoa carregou em «Atualizar» na página: transfere, confere e abre o instalador. Sempre na thread principal. */
    public static void webStart(Activity a, Front inFront, Web to) {
        web = to;
        Release r = webRelease;
        if (webBusy) { say(progressJson()); return; }
        if (r == null) { say("{\"state\":\"error\"}"); return; }
        webBusy = true; webDone = 0; webTotal = r.size;
        File out = new File(a.getCacheDir(), "update/FramePlay.apk");
        IO.execute(() -> {
            try {
                long[] last = {0};
                transfer(r.url, out, (got, total) -> {
                    long now = SystemClock.elapsedRealtime();
                    if (now - last[0] < 200 && got != total) return;
                    last[0] = now;
                    MAIN.post(() -> { if (!webBusy) return; webDone = got; webTotal = total > 0 ? total : r.size; say(progressJson()); });
                });
                verify(out, r.size, r.digest);
                MAIN.post(() -> { webBusy = false; readyApk = out; installReady(a, inFront); });
            } catch (Exception e) {
                android.util.Log.w("GFUpdate", "falhou a transferência: " + e);
                out.delete();
                MAIN.post(() -> { webBusy = false; say("{\"state\":\"error\"}"); });
            }
        });
    }

    /** nunca por cima de um vídeo: com o leitor à frente fica para quando voltar (resumeWaiting); com um trailer aberto, espera que feche */
    private static void installReady(Activity a, Front inFront) {
        File apk = readyApk;
        if (apk == null || a.isFinishing() || a.isDestroyed() || !inFront.get() || web == null) return;
        web.ifNoTrailer(() -> {
            if (readyApk == null || !inFront.get()) return;
            readyApk = null;
            if (!apk.exists()) return;
            say("{\"state\":\"installing\"}");
            // um instante para a página fechar o aviso antes de o instalador a pôr em pausa (senão fica desenhado por trás dele)
            MAIN.postDelayed(() -> install(a, apk, Texts.phone(), true), 350);
        }, () -> MAIN.postDelayed(() -> installReady(a, inFront), 3000));
    }

    /** MainActivity com a janela à frente e com foco: mostra a versão nova ainda por responder (achada com o ecrã atrás, por exemplo durante um filme). */
    public static void showPendingOffer(Activity a) {
        Release r = offer;
        if (r == null || a.isFinishing() || a.isDestroyed()) return;
        if (webOwns || SystemClock.elapsedRealtime() < offerAfter) return;
        if (offerDialog != null && offerDialog.isShowing()) return;
        android.util.Log.i("GFUpdate", "showOffer " + r.latest);
        offerDialog = new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(Textos.t("Nova versão do FramePlay"))
                .setMessage(Textos.t(r.offerText(a) + " Instalar agora?"))
                .setPositiveButton(Textos.t("Instalar"), (d, w) -> {
                    offer = null;
                    nativeAnswered = r.latest;
                    Toast.makeText(a, Textos.t("A transferir…"), Toast.LENGTH_SHORT).show();
                    download(a, r.url, Texts.phone(), true, r.size, r.digest);
                })
                .setNegativeButton(Textos.t("Depois"), (d, w) -> { offer = null; nativeAnswered = r.latest; })
                .setOnCancelListener(d -> { offer = null; nativeAnswered = r.latest; })
                .setOnDismissListener(d -> { android.util.Log.i("GFUpdate", "diálogo fechado (resposta=" + (offer == null) + ")"); offerDialog = null; })
                .show();
    }
}
