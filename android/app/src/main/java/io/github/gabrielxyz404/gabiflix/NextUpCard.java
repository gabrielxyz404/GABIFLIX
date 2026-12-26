package io.github.gabrielxyz404.gabiflix;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Cápsula «A seguir» (canto de baixo à direita): imagem, episódio e um círculo que conta os segundos até passar sozinho. Tocar (ou OK na TV) vê já; o «✕» (ou
 * Voltar na TV) fica nos créditos. O player manda as teclas para onKey. O círculo só se redesenha 4 vezes por segundo, para não pesar na Fire TV.
 */
final class NextUpCard extends FrameLayout {
    interface Listener { void onWatchNow(); void onCancel(); }

    private final TextView head, episode, title;
    private final ImageView image;
    private final Ring ring;
    private Listener listener;

    NextUpCard(Context c, boolean tv) {
        super(c);
        setVisibility(GONE);
        setFocusable(false);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        int p = dp(tv ? 14 : 11);
        box.setPadding(p, p, dp(tv ? 20 : 16), p);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xE6101014);
        bg.setCornerRadius(dp(tv ? 30 : 26));
        box.setBackground(bg);

        image = new ImageView(c);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        final int corner = dp(tv ? 16 : 15);
        image.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), corner); }
        });
        image.setClipToOutline(true);
        image.setVisibility(GONE);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(tv ? 150 : 112), dp(tv ? 84 : 63));
        ip.rightMargin = dp(tv ? 16 : 12);
        box.addView(image, ip);

        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        head = label(tv ? 14 : 12, 0xFFC9C9D0, 1);
        episode = label(tv ? 18 : 15, Color.WHITE, 1);
        title = label(tv ? 18 : 15, Color.WHITE, 2);
        for (TextView t : new TextView[]{head, episode, title}) {
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
            if (t != head) tp.topMargin = dp(3);
            col.addView(t, tp);
        }
        box.addView(col, new LinearLayout.LayoutParams(dp(tv ? 166 : 136), -2));

        ring = new Ring(c);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(dp(tv ? 58 : 48), dp(tv ? 58 : 48));
        rp.leftMargin = dp(tv ? 16 : 12);
        box.addView(ring, rp);
        box.setClickable(true);
        box.setContentDescription(Textos.t("Próximo episódio"));
        box.setOnClickListener(v -> { if (listener != null) listener.onWatchNow(); });

        int out = tv ? 0 : dp(12);   // no telemóvel o «✕» fica a cavalo no canto
        LayoutParams bp = new LayoutParams(-2, -2);
        bp.topMargin = out; bp.rightMargin = out;
        addView(box, bp);
        if (!tv) {
            TextView x = label(13, Color.WHITE, 1);
            x.setText("✕");
            x.setGravity(Gravity.CENTER);
            x.setContentDescription(Textos.t("Cancelar"));
            GradientDrawable xb = new GradientDrawable();
            xb.setShape(GradientDrawable.OVAL);
            xb.setColor(0xFF3A3A44);
            x.setBackground(new android.graphics.drawable.InsetDrawable(xb, dp(8)));   // 28 dp à vista, 44 para o dedo
            x.setOnClickListener(v -> { if (listener != null) listener.onCancel(); });
            addView(x, new LayoutParams(dp(44), dp(44), Gravity.TOP | Gravity.END));
        }
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private TextView label(int sp, int color, int lines) {
        TextView t = new TextView(getContext());
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(PlayerUi.font(getContext(), 600));
        t.setIncludeFontPadding(false);
        t.setMaxLines(lines);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }

    void setListener(Listener l) { listener = l; }

    /** pick = não se achou a mesma fonte: passar abre a janela das fontes */
    void set(String ep, String name, Bitmap pic, boolean pick) {
        head.setText(Textos.t(pick ? "Escolher a fonte" : "A seguir"));
        episode.setText(ep);
        title.setText(name);
        title.setVisibility(name.isEmpty() ? GONE : VISIBLE);
        image.setImageBitmap(pic);
        image.setVisibility(pic == null ? GONE : VISIBLE);
    }

    /** 0..1 da contagem já passada */
    void setProgress(float f) { ring.f = Math.max(0f, Math.min(1f, f)); ring.invalidate(); }

    boolean isUp() { return getVisibility() == VISIBLE; }

    void show() { setProgress(0); setVisibility(VISIBLE); }

    void hide() { setVisibility(GONE); }

    /** a imagem do episódio, já pequena (null = não há). Nunca na thread da tela */
    static Bitmap picture(String u) {
        if (u == null || !u.startsWith("http")) return null;
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL(u).openConnection();
            h.setConnectTimeout(6000);
            h.setReadTimeout(6000);
            if (h.getResponseCode() != 200) return null;
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            try (InputStream in = h.getInputStream()) {
                byte[] k = new byte[8192];
                int n;
                while ((n = in.read(k)) > 0) { b.write(k, 0, n); if (b.size() > 3 << 20) return null; }
            }
            byte[] d = b.toByteArray();
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(d, 0, d.length, o);
            o.inJustDecodeBounds = false;
            o.inSampleSize = 1;
            while (o.outWidth / (o.inSampleSize * 2) >= 300) o.inSampleSize *= 2;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeByteArray(d, 0, d.length, o);
        } catch (Throwable e) { return null; } finally { if (h != null) h.disconnect(); }
    }

    /** teclas do comando enquanto a cápsula está à vista; true = a tecla foi usada */
    boolean onKey(int keyCode, boolean down, int repeat) {
        switch (keyCode) {
            case android.view.KeyEvent.KEYCODE_DPAD_LEFT:
            case android.view.KeyEvent.KEYCODE_DPAD_RIGHT:
                return true;
            case android.view.KeyEvent.KEYCODE_DPAD_CENTER:
            case android.view.KeyEvent.KEYCODE_ENTER:
            case android.view.KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (down && repeat == 0 && listener != null) listener.onWatchNow();
                return true;
            case android.view.KeyEvent.KEYCODE_BACK:
            case android.view.KeyEvent.KEYCODE_ESCAPE:
                if (down && repeat == 0 && listener != null) listener.onCancel();
                return true;
            default:
                return false;   // cima/baixo, volume, play/pausa... seguem o caminho normal do player
        }
    }

    /** o círculo branco com o ▶ e o aro que enche */
    private static final class Ring extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Glyph play = new Glyph(false, 0xFF0B0B0F);
        float f = 0;
        Ring(Context c) { super(c); }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), s = w * 3 / 58f, m = s / 2 + 1;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(s);
            p.setStrokeCap(Paint.Cap.ROUND);
            r.set(m, m, w - m, w - m);
            p.setColor(0x40FFFFFF);
            c.drawOval(r, p);
            p.setColor(Color.WHITE);
            if (f > 0) c.drawArc(r, -90, 360 * f, false, p);
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(w / 2, w / 2, w * 22 / 58f, p);
            int g = Math.round(w * 12 / 58f), o = Math.round(w / 2);
            play.setBounds(o - g, o - g, o + g, o + g);
            play.draw(c);
        }
    }
}
