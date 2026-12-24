package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.FileProvider;

import com.bumptech.glide.Glide;

import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.gabrielxyz404.gabiflix.AppUpdate;
import io.github.gabrielxyz404.gabiflix.R;
import io.github.gabrielxyz404.gabiflix.ReleaseNotes;
import io.github.gabrielxyz404.gabiflix.Site;
import io.github.gabrielxyz404.gabiflix.UpdateFile;

/**
 * Há uma versão nova: ecrã inteiro com as novidades, a transferência com percentagem (e Cancelar), a verificação do ficheiro e o pedido de instalação do
 * Android. Voltar é «Mais tarde» (durante a transferência, Cancelar). Depois de pedir a instalação não se insiste até ao dia seguinte.
 */
public class TvUpdateActivity extends TvBase {

    private static final int OFFER = 0, DOWNLOAD = 1, ERROR = 2, PERMISSION = 3, NOT_INSTALLED = 4;

    private final Handler main = new Handler(Looper.getMainLooper());
    private AppUpdate.Release release;
    private LinearLayout column;
    private int state;
    private AtomicBoolean cancel;
    private TextView percent, amount;
    private View bar;
    private boolean resumed, ready, installerOpened;

    private File apk() { return new File(getCacheDir(), "update/FramePlay.apk"); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        release = AvisoTv.found;
        if (release == null || release.url == null) { finish(); return; }
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(TvPecas.NOITE);
        ImageView art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.addView(art, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        Glide.with(TvImages.safe(this)).load(R.drawable.aviso_fundo).into(art);   // o Glide lê e descodifica fora da linha principal
        View veil = new View(this);
        android.graphics.drawable.ShapeDrawable shade = new android.graphics.drawable.ShapeDrawable(new android.graphics.drawable.shapes.RectShape());
        shade.setShaderFactory(new android.graphics.drawable.ShapeDrawable.ShaderFactory() {
            @Override public android.graphics.Shader resize(int w, int h) {
                return new android.graphics.LinearGradient(0, 0, w, 0, new int[]{0xF207070A, 0xE607070A, 0x8C07070A, 0x1A07070A, 0x0007070A},
                        new float[]{0f, 0.30f, 0.44f, 0.58f, 1f}, android.graphics.Shader.TileMode.CLAMP);
            }
        });
        veil.setBackground(shade);
        root.addView(veil, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TvPecas.em(root, TvPecas.marca(this, 48), 96, 64, 0, 0);
        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        TvPecas.em(root, column, 96, 200, 1000, 0);
        setContentView(root);
        show(OFFER, null);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (release == null) return;
        if (installerOpened) { installerOpened = false; show(NOT_INSTALLED, null); }   // continuamos cá: a pessoa não instalou
        else if (ready && (state != PERMISSION || canInstall())) install();
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
    }

    @Override
    protected void onDestroy() {
        if (cancel != null) cancel.set(true);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (state == DOWNLOAD) { stop(); return; }
        later();
    }

    private void later() {
        AvisoTv.later(this);
        finish();
    }

    // ---------- desenho ----------
    private TextView text(String s, float px, boolean semi, int color, int top) {
        TextView t = TvPecas.txt(this, s, px, semi, color);
        t.setPadding(0, Ui.du(this, top), 0, 0);
        column.addView(t, fit());
        return t;
    }

    /** à largura do texto: com a largura da coluna (o que o LinearLayout põe por omissão) o setMaxWidth não fazia nada */
    private static LinearLayout.LayoutParams fit() { return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); }

    private TextView title(String s, float px) {
        TextView t = TvPecas.titulo(this, s, px);
        t.setLineSpacing(0, 0.98f);
        t.setMaxWidth(Ui.du(this, 800));   // não passa por cima do desenho do fundo
        column.addView(t, fit());
        return t;
    }

    private void buttons(int top, String first, Runnable a, String second, Runnable b) {
        LinearLayout row = new LinearLayout(this);
        row.setClipChildren(false);
        TextView one = TvPecas.botao(this, first);
        one.setId(View.generateViewId());
        one.setPadding(Ui.du(this, 40), 0, Ui.du(this, 40), 0);
        one.setOnClickListener(v -> a.run());
        row.addView(one, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.du(this, 96)));
        View last = one;
        if (second != null) {
            TextView two = TvPecas.botao(this, second);
            two.setId(View.generateViewId());
            two.setPadding(Ui.du(this, 40), 0, Ui.du(this, 40), 0);
            two.setOnClickListener(v -> b.run());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.du(this, 96));
            lp.leftMargin = Ui.du(this, 24);
            row.addView(two, lp);
            one.setNextFocusRightId(two.getId());
            two.setNextFocusLeftId(one.getId());
            last = two;
            two.setNextFocusRightId(two.getId());
            two.setNextFocusUpId(two.getId());
            two.setNextFocusDownId(two.getId());
        } else one.setNextFocusRightId(one.getId());
        one.setNextFocusLeftId(one.getId());
        one.setNextFocusUpId(one.getId());
        one.setNextFocusDownId(one.getId());
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = Ui.du(this, top);
        column.addView(row, rp);
        focusLater(one);
    }

    private static long mb(long bytes) { return Math.max(1, Math.round(bytes / 1_000_000.0)); }

    private void show(int s, String error) {
        state = s;
        column.removeAllViews();
        switch (s) {
            case DOWNLOAD:
                title(Tr.t("A transferir"), 104);
                percent = title("0 %", 160);
                FrameLayout track = new FrameLayout(this);
                track.setBackground(Ui.round(0x24FFFFFF, Ui.du(this, 9)));
                bar = new View(this);
                bar.setBackground(Ui.round(TvTopBar.RED, Ui.du(this, 9)));
                track.addView(bar, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.du(this, 760), Ui.du(this, 18));
                lp.topMargin = Ui.du(this, 24);
                column.addView(track, lp);
                amount = text("", 28, false, 0xFFFFFFFF, 20);
                text(Tr.t("No fim, a TV pede-te para instalar."), 28, false, TvPecas.SEC, 14);
                buttons(44, Tr.t("Cancelar"), this::stop, null, null);
                break;
            case ERROR:
                title(Tr.t("Não correu bem"), 88);
                text(error, 34, false, 0xFFFFFFFF, 30).setMaxWidth(Ui.du(this, 860));
                buttons(56, Tr.t("Tentar de novo"), this::start, Tr.t("Mais tarde"), this::later);
                break;
            case PERMISSION:
                title(Tr.t("Falta uma permissão"), 88);
                text(Tr.t("Permite que o FramePlay instale aplicações: abre a definição, liga e volta."), 34, false, 0xFFFFFFFF, 30).setMaxWidth(Ui.du(this, 860));
                buttons(56, Tr.t("Abrir a definição"), this::openPermission, Tr.t("Mais tarde"), this::later);
                break;
            case NOT_INSTALLED:
                title(Tr.t("Ficou por instalar"), 88);
                text(Tr.t("A atualização já está na TV. Podes instalá-la agora ou mais tarde."), 34, false, 0xFFFFFFFF, 30).setMaxWidth(Ui.du(this, 860));
                buttons(56, Tr.t("Instalar"), this::start, Tr.t("Mais tarde"), this::later);
                break;
            default:
                title(Tr.t("Há uma versão nova"), 104).setMaxWidth(Ui.du(this, 620));   // em duas linhas, antes do poste do desenho (~800 de 1920)
                int top = 36;
                for (String line : ReleaseNotes.parse(release.body, Tr.lang())) {
                    text("•   " + line, 34, false, 0xFFFFFFFF, top).setMaxWidth(Ui.du(this, 700));
                    top = 14;
                }
                buttons(56, Tr.t("Atualizar agora"), this::start, Tr.t("Mais tarde"), this::later);
                if (release.size > 0) text(mb(release.size) + " MB", 28, false, TvPecas.SEC, 28);
        }
    }

    // ---------- transferir e instalar ----------
    private void start() {
        ready = false;
        final File out = apk();
        if (release.size > 0 && !UpdateFile.matches(out, release.size, release.digest) && getCacheDir().getUsableSpace() < release.size * 2) {
            show(ERROR, Tr.t("Falta espaço na TV. Apaga uma app que não uses e tenta outra vez."));
            return;
        }
        final AtomicBoolean stop = new AtomicBoolean();
        cancel = stop;
        show(DOWNLOAD, null);
        final AppUpdate.Release r = release;
        final android.content.pm.PackageManager pm = getPackageManager();
        final String mine = getPackageName();
        Thread t = new Thread(() -> {
            final int[] last = {-1};
            String problem = null;
            try {
                UpdateFile.fetch(r.url, out, r.size, r.digest, (got, total) -> {
                    int pct = total > 0 ? (int) Math.min(100, got * 100 / total) : 0;
                    if (pct == last[0]) return;
                    last[0] = pct;
                    main.post(() -> progress(stop, pct, got, total));
                }, stop);
                android.content.pm.PackageInfo info = pm.getPackageArchiveInfo(out.getPath(), 0);
                if (info == null || !mine.equals(info.packageName)) { out.delete(); problem = "wrong"; }
            } catch (UpdateFile.Cancelled e) { return; }
            catch (UpdateFile.Wrong e) { problem = "wrong"; }
            catch (Exception e) { android.util.Log.w("GFUpdate", "TV aviso: transferência falhou: " + e); problem = "net"; }
            final String p = problem;
            main.post(() -> {
                if (stop.get() || !alive()) return;
                if (p != null) {
                    show(ERROR, "wrong".equals(p) ? Tr.t("O ficheiro chegou diferente do publicado. Tenta outra vez.")
                            : Tr.t("A transferência parou a meio. Confirma a ligação à internet e tenta outra vez."));
                    return;
                }
                ready = true;
                if (resumed) install();
            });
        }, "gf-update-tv");
        t.setDaemon(true);
        t.start();
    }

    private void progress(AtomicBoolean of, int pct, long got, long total) {
        if (of.get() || state != DOWNLOAD || !alive()) return;
        percent.setText(pct + " %");
        ViewGroup.LayoutParams lp = bar.getLayoutParams();
        lp.width = Ui.du(this, 760) * pct / 100;
        bar.setLayoutParams(lp);
        if (total > 0) amount.setText(Tr.f("%d de %d MB", Math.round(got / 1_000_000.0), mb(total)));
    }

    private void stop() {
        if (cancel != null) cancel.set(true);
        show(OFFER, null);
    }

    private boolean canInstall() { return Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls(); }

    private void openPermission() {
        try { startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))); }
        catch (Exception e) { openInstaller(); }   // alguns Fire TV não têm este ecrã: o instalador pede a permissão
    }

    private void install() {
        if (!canInstall()) { if (state != PERMISSION) show(PERMISSION, null); return; }
        openInstaller();
    }

    private void openInstaller() {
        ready = false;
        AvisoTv.later(this);   // se a pessoa recusar, não se volta a insistir até amanhã
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".files", apk());
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
            installerOpened = true;
        } catch (Exception e) {
            show(ERROR, Tr.f("Não foi possível abrir o instalador. Abre o Downloader para instalar: %s", Site.tvHint()));
        }
    }
}
