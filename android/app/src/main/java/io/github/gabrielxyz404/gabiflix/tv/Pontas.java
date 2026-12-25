package io.github.gabrielxyz404.gabiflix.tv;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

/**
 * As pontas de uma fila horizontal desvanecem-se na cor da página, só do lado em que ainda há mais para ver. São dois retângulos por cima da fila (sem camadas nem
 * máscaras, que pesariam na Fire Stick), com a largura da margem: o cartão com o foco, que fica sempre dentro das margens, nunca escurece.
 */
final class Pontas extends RecyclerView.ItemDecoration {
    private final int cor;
    private final Paint antes = new Paint(), depois = new Paint();
    private int larg = -1;

    Pontas(int cor) { this.cor = cor | 0xFF000000; }

    /** quanto se vê do degradê (0 a 255): cresce com o que já passou da margem, para não aparecer de repente */
    static int alfa(int passou, int larg) { return larg <= 0 || passou <= 0 ? 0 : passou >= larg ? 255 : 255 * passou / larg; }

    @Override public void onDrawOver(@NonNull Canvas c, @NonNull RecyclerView r, @NonNull RecyclerView.State s) {
        int n = r.getChildCount(), w = r.getWidth(), h = r.getHeight(), lg = r.getPaddingRight();
        if (n == 0 || lg <= 0) return;
        int esq = 0, dir = 0;
        for (int i = 0; i < n; i++) {
            android.view.View v = r.getChildAt(i);
            esq = Math.max(esq, r.getPaddingLeft() - v.getLeft());
            dir = Math.max(dir, v.getRight() - (w - lg));
        }
        int a = alfa(esq, lg), d = alfa(dir, lg);
        if (a == 0 && d == 0) return;
        if (lg != larg) {
            larg = lg; int k = cor;
            antes.setShader(new LinearGradient(0, 0, lg, 0, k, k & 0x00FFFFFF, Shader.TileMode.CLAMP));
            depois.setShader(new LinearGradient(0, 0, lg, 0, k & 0x00FFFFFF, k, Shader.TileMode.CLAMP));
        }
        if (a > 0) { antes.setAlpha(a); c.drawRect(0, 0, lg, h, antes); }
        if (d > 0) { depois.setAlpha(d); int t = c.save(); c.translate(w - lg, 0); c.drawRect(0, 0, lg, h, depois); c.restoreToCount(t); }
    }
}
