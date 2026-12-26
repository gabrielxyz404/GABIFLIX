package io.github.gabrielxyz404.gabiflix;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Uma linha das páginas de áudio e de legendas: o certo vermelho na escolhida, o nome e uma palavra ao lado. Com o comando em cima fica branca. */
final class PageRow extends LinearLayout {
    private final Check check;
    private final TextView label, note;
    private final boolean tv;
    private boolean chosen = false;

    PageRow(Context c, boolean tv, String name, String side, boolean indent) {
        super(c);
        this.tv = tv;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(dp(indent ? 44 : 18), 0, dp(20), 0);
        setMinimumHeight(dp(46));
        setFocusable(true);
        setClickable(true);
        check = new Check(c);
        LayoutParams cp = new LayoutParams(dp(20), dp(20));
        cp.rightMargin = dp(12);
        addView(check, cp);
        label = line(c, tv ? 19 : 17);
        label.setText(name);
        addView(label, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        note = line(c, tv ? 16 : 14);
        note.setText(side);
        LayoutParams np = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        np.leftMargin = dp(12);
        addView(note, np);
        setContentDescription(side.isEmpty() ? name : name + ", " + side);
        setOnFocusChangeListener((v, has) -> style());
        style();
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private static TextView line(Context c, int sp) {
        TextView t = new TextView(c);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }

    void choose(boolean on) { if (chosen != on) { chosen = on; setSelected(on); style(); } }
    boolean chosen() { return chosen; }

    private void style() {
        boolean f = hasFocus();
        setBackground(f ? pill(Color.WHITE, dp(23)) : chosen && !tv ? pill(0x26FFFFFF, dp(23)) : null);   // com o dedo não há comando a mostrar onde se está
        check.setVisibility(chosen ? VISIBLE : INVISIBLE);
        label.setTextColor(f ? 0xFF0B0B0F : chosen ? Color.WHITE : 0xFFE4E4EA);
        PlayerUi.weight(label, f || chosen ? 600 : 500);
        note.setTextColor(f ? 0xFF55555F : 0xFF9C9CA8);
        PlayerUi.weight(note, 400);
    }

    static GradientDrawable pill(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    /** um botão da mesma família: cápsula cinzenta, branca com o comando em cima; quiet = só texto enquanto não tem o comando */
    static TextView button(Context c, boolean tv, String text, boolean quiet) {
        final TextView t = line(c, tv ? 18 : 16);
        final int side = tv ? 22 : 17;
        final float d = c.getResources().getDisplayMetrics().density;
        t.setText(text);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Math.round(side * d), 0, Math.round(side * d), 0);
        t.setMinHeight(Math.round(48 * d));
        t.setMinWidth(Math.round(48 * d));
        t.setFocusable(true);
        t.setClickable(true);
        Runnable s = () -> {
            boolean f = t.hasFocus();
            t.setBackground(pill(f ? Color.WHITE : quiet ? 0 : 0x21FFFFFF, Math.round(24 * d)));
            t.setTextColor(f ? 0xFF0B0B0F : quiet ? 0xFF9C9CA8 : Color.WHITE);
            PlayerUi.weight(t, f ? 600 : 500);
        };
        t.setOnFocusChangeListener((v, has) -> s.run());
        s.run();
        return t;
    }

    private static final class Check extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Check(Context c) {
            super(c);
            p.setColor(PlayerUi.RED);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }
        @Override protected void onDraw(Canvas c) {
            float u = getWidth() / 24f;
            p.setStrokeWidth(3.4f * u);
            Path a = new Path();
            a.moveTo(4 * u, 12.5f * u);
            a.lineTo(9.5f * u, 18 * u);
            a.lineTo(20 * u, 6.5f * u);
            c.drawPath(a, p);
        }
    }
}
