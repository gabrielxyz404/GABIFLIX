package io.github.gabrielxyz404.gabiflix.tv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Todos os esmaecimentos de um ecrã numa só passagem de desenho.
 *
 * Os ecrãs da TV punham 2 a 4 degradês translúcidos da mesma cor, um por cima do outro, em vistas do tamanho do ecrã: cada um é mais uma mistura sobre
 * milhões de pixéis em todos os quadros de qualquer animação (no Fire TV Stick isso conta). Como a cor é a mesma, a soma é só a da opacidade
 * (1 - produto de (1 - a_i)), por isso aqui junta-se tudo numa máscara ALPHA_8 pequena (480x270, cerca de 130 KB), feita uma vez por tamanho, e desenha-se
 * essa máscara esticada com a cor do fundo. O resultado é o mesmo, com uma só camada.
 *
 * Camadas: {@link #linear} (o degradê parte de um lado) e {@link #radial} (a vinheta). Fora do intervalo do degradê vale o valor da ponta mais próxima.
 */
final class Scrim extends Drawable {
    static final int LEFT = 0, TOP = 1, RIGHT = 2, BOTTOM = 3;

    private static final int MW = 480, MH = 270;

    private abstract static class Layer {}

    private static final class Linear extends Layer {
        final int from;          // lado de onde parte o degradê (o valor 0 do degradê está nesse lado)
        final float frac;        // extensão: fração da largura (LEFT, RIGHT) ou da altura (TOP, BOTTOM) ...
        final int minPx;         // ... mas nunca menos de tantos pixéis
        final float[] a;         // opacidades (0..1)
        final float[] at;        // posições (0..1) das opacidades
        Linear(int from, float frac, int minPx, float[] a, float[] at) { this.from = from; this.frac = frac; this.minPx = minPx; this.a = a; this.at = at; }
    }

    private static final class Radial extends Layer {
        final float cx, cy, rx, ry;   // centro e raios, em fração da largura e da altura
        final float[] a, at;
        Radial(float cx, float cy, float rx, float ry, float[] a, float[] at) { this.cx = cx; this.cy = cy; this.rx = rx; this.ry = ry; this.a = a; this.at = at; }
    }

    private final int rgb;
    private final List<Layer> layers = new ArrayList<>();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private Bitmap mask;
    private int builtW = -1, builtH = -1;
    private final Rect src = new Rect(0, 0, MW, MH);

    /** @param rgb cor do fundo (só os 24 bits de baixo contam) */
    Scrim(int rgb) {
        this.rgb = 0xFF000000 | (rgb & 0xFFFFFF);
        paint.setColor(this.rgb);
    }

    /**
     * Degradê que parte de um lado. {@code alphas} são as opacidades (0..255) da ponta que toca no lado até à ponta oposta; {@code stops}
     * as posições (0..1) ou null para espaçadas por igual. A extensão é max(minPx, frac do tamanho da vista).
     */
    Scrim linear(int from, float frac, int minPx, int[] alphas, float[] stops) {
        float[] a = new float[alphas.length];
        for (int i = 0; i < a.length; i++) a[i] = alphas[i] / 255f;
        layers.add(new Linear(from, frac, minPx, a, stops != null ? stops : even(a.length)));
        builtW = -1;
        return this;
    }

    /** Vinheta elíptica: centro e raios em fração da largura e da altura; das opacidades do centro às da borda. */
    Scrim radial(float cx, float cy, float rx, float ry, int[] alphas, float[] stops) {
        float[] a = new float[alphas.length];
        for (int i = 0; i < a.length; i++) a[i] = alphas[i] / 255f;
        layers.add(new Radial(cx, cy, rx, ry, a, stops != null ? stops : even(a.length)));
        builtW = -1;
        return this;
    }

    private static float[] even(int n) {
        float[] s = new float[n];
        for (int i = 0; i < n; i++) s[i] = n == 1 ? 0f : i / (float) (n - 1);
        return s;
    }

    private static float interp(float[] a, float[] at, float t) {
        if (t <= at[0]) return a[0];
        for (int i = 1; i < a.length; i++) {
            if (t <= at[i]) {
                float span = at[i] - at[i - 1];
                return span <= 0f ? a[i] : a[i - 1] + (a[i] - a[i - 1]) * ((t - at[i - 1]) / span);
            }
        }
        return a[a.length - 1];
    }

    @Override
    protected void onBoundsChange(Rect b) {
        super.onBoundsChange(b);
        build(b.width(), b.height());
    }

    private void build(int w, int h) {
        if (w <= 0 || h <= 0 || layers.isEmpty()) return;
        if (w == builtW && h == builtH && mask != null) return;
        builtW = w;
        builtH = h;
        // o que não depende do outro eixo calcula-se uma vez por coluna e uma vez por linha
        float[] col = new float[MW], row = new float[MH];
        java.util.Arrays.fill(col, 1f);
        java.util.Arrays.fill(row, 1f);
        List<Radial> radials = new ArrayList<>();
        for (Layer l : layers) {
            if (l instanceof Radial) { radials.add((Radial) l); continue; }
            Linear n = (Linear) l;
            boolean horizontal = n.from == LEFT || n.from == RIGHT;
            float ext = Math.max(n.minPx, n.frac * (horizontal ? w : h));
            if (ext < 1f) ext = 1f;
            int cells = horizontal ? MW : MH;
            float total = horizontal ? w : h;
            float[] dst = horizontal ? col : row;
            for (int i = 0; i < cells; i++) {
                float pos = (i + 0.5f) / cells * total;                       // posição do centro da célula, em pixéis da vista
                float dist = (n.from == LEFT || n.from == TOP) ? pos : total - pos; // distância ao lado de onde parte
                dst[i] *= 1f - interp(n.a, n.at, dist / ext);
            }
        }
        byte[] buf = new byte[MW * MH];
        for (int y = 0; y < MH; y++) {
            for (int x = 0; x < MW; x++) {
                float rem = col[x] * row[y];
                for (int k = 0; k < radials.size(); k++) {
                    Radial r = radials.get(k);
                    float dx = ((x + 0.5f) / MW - r.cx) / r.rx, dy = ((y + 0.5f) / MH - r.cy) / r.ry;
                    rem *= 1f - interp(r.a, r.at, (float) Math.sqrt(dx * dx + dy * dy));
                }
                int v = Math.round((1f - rem) * 255f);
                buf[y * MW + x] = (byte) (v < 0 ? 0 : Math.min(v, 255));
            }
        }
        if (mask == null) mask = Bitmap.createBitmap(MW, MH, Bitmap.Config.ALPHA_8);
        mask.copyPixelsFromBuffer(ByteBuffer.wrap(buf));
    }

    @Override
    public void draw(Canvas c) {
        if (mask == null) { Rect b = getBounds(); build(b.width(), b.height()); }
        if (mask != null) c.drawBitmap(mask, src, getBounds(), paint);
    }

    @Override public void setAlpha(int alpha) { paint.setColor((rgb & 0xFFFFFF) | (alpha << 24)); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter f) { paint.setColorFilter(f); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
