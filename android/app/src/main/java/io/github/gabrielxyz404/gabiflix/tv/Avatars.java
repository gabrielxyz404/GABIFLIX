package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * Os 12 avatares dos perfis (a1..a12): os mesmos desenhos da UI web (ui/js/perfis.js), pintados à mão: fundo de uma cor, cabeça de uma forma simples, corpo redondo e olhos;
 * os seis últimos sorriem. Nada de imagens: leve e igual em qualquer resolução.
 */
final class Avatars {
    private Avatars() {}

    static final String[] IDS = {"a1", "a2", "a3", "a4", "a5", "a6", "a7", "a8", "a9", "a10", "a11", "a12"};
    private static final int[][] COLORS = {
            {0xFFE50914, 0xFFFF6B6B}, {0xFF2563EB, 0xFF60A5FA}, {0xFF16A34A, 0xFF86EFAC}, {0xFFF59E0B, 0xFFFDE68A}, {0xFF9333EA, 0xFFD8B4FE}, {0xFF0D9488, 0xFF99F6E4},
            {0xFFDB2777, 0xFFF9A8D4}, {0xFFEA580C, 0xFFFDBA74}, {0xFF4F46E5, 0xFFA5B4FC}, {0xFF65A30D, 0xFFD9F99D}, {0xFF0284C7, 0xFF7DD3FC}, {0xFF475569, 0xFFCBD5E1}};

    static int index(String id) {
        try { int n = Integer.parseInt(id.substring(1)) - 1; return Math.max(0, Math.min(11, n)); } catch (RuntimeException e) { return 0; }
    }

    /** desenha o avatar num quadrado de lado {@code size} com a origem no (0,0) do canvas */
    static void draw(Canvas cv, String id, float size) {
        int i = index(id), shape = i % 6;
        int a = COLORS[i][0], b = COLORS[i][1];
        float k = size / 200f;
        cv.save();
        cv.scale(k, k);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);
        p.setColor(a);
        cv.drawRect(0, 0, 200, 200, p);
        p.setColor(b);
        switch (shape) {
            case 0: cv.drawCircle(100, 90, 46, p); break;
            case 1: cv.drawRoundRect(new RectF(52, 46, 148, 142), 30, 30, p); break;
            case 2: { Path t = new Path(); t.moveTo(100, 36); t.lineTo(154, 132); t.lineTo(46, 132); t.close(); cv.drawPath(t, p); break; }
            case 3: { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(18); cv.drawCircle(100, 92, 46, p); p.setStyle(Paint.Style.FILL); break; }
            case 4: { Path t = new Path(); t.moveTo(56, 134); t.quadTo(100, 12, 144, 134); t.close(); cv.drawPath(t, p); break; }
            default: cv.save(); cv.rotate(45, 100, 90); cv.drawRoundRect(new RectF(58, 48, 142, 132), 10, 10, p); cv.restore();
        }
        cv.drawRoundRect(new RectF(40, 146, 160, 220), 36, 36, p);
        p.setColor(a);
        float ey = shape == 2 ? 110 : 94;
        cv.drawCircle(84, ey, 7, p);
        cv.drawCircle(116, ey, 7, p);
        if (i >= 6) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(6); p.setStrokeCap(Paint.Cap.ROUND);
            Path m = new Path(); m.moveTo(86, ey + 16); m.quadTo(100, ey + 28, 114, ey + 16); cv.drawPath(m, p);
        }
        cv.restore();
    }

    /** vista quadrada com cantos arredondados (22 %) */
    static final class AvatarView extends View {
        private String id = "a1";
        private final Path clip = new Path();
        AvatarView(Context c, String id) { super(c); this.id = id; }
        void set(String id) { this.id = id; invalidate(); }
        @Override protected void onDraw(Canvas cv) {
            float s = Math.min(getWidth(), getHeight());
            clip.reset();
            clip.addRoundRect(new RectF(0, 0, s, s), s * 0.22f, s * 0.22f, Path.Direction.CW);
            cv.clipPath(clip);
            Avatars.draw(cv, id, s);
        }
        @Override protected void onMeasure(int w, int h) {
            int s = MeasureSpec.getSize(w);
            setMeasuredDimension(s, s);
        }
    }
}
