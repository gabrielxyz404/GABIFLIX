package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

/**
 * Página de serviço «Palco»: as cores e os motivos de cada serviço (os do desenho aprovado) e o que se desenha só aqui. Nada disto marca o separador ativo com pontos nem linhas:
 * o ativo é a pílula cheia.
 */
final class TvPalco {
    private TvPalco() {}

    /** o que separa a imagem das filas, no fundo do destaque */
    static final int LISO = 0, LINHA = 1, MONTANHAS = 2, COR = 3, CUNHA = 4;

    static final class Tema {
        final int fundo, veu, numero, aba, aba2, abaTexto, raio, raioAba, motivo;
        final boolean inclinada, moldura;
        Tema(int fundo, int veu, int numero, int aba, int aba2, int abaTexto, int raio, int raioAba, int motivo, boolean inclinada, boolean moldura) {
            this.fundo = fundo; this.veu = veu; this.numero = numero; this.aba = aba; this.aba2 = aba2; this.abaTexto = abaTexto;
            this.raio = raio; this.raioAba = raioAba; this.motivo = motivo; this.inclinada = inclinada; this.moldura = moldura;
        }
    }

    /** cores em px de desenho (1080p): raio das capas e das pílulas */
    static Tema tema(String id) {
        switch (id) {
            case "netflix": return new Tema(0xFF0D0708, 0xFF0D0708, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF0B0B0F, 14, 32, LISO, false, false);
            case "disney": return new Tema(0xFF050B1A, 0xFF050B1A, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF0B0B0F, 14, 32, LISO, false, false);
            case "prime": return new Tema(0xFF062833, 0xFF043744, 0xFF4FD1E8, 0xFF4FD1E8, 0xFF4FD1E8, 0xFF04161B, 6, 32, LISO, false, false);
            case "hbo": return new Tema(0xFF12092A, 0xFF24104F, 0xFFC4A0FF, 0xFFB98CFF, 0xFFB98CFF, 0xFF120726, 0, 0, LINHA, false, false);
            case "appletv": return new Tema(0xFF000000, 0xFF000000, 0xFFF4F4F6, 0xFFF4F4F6, 0xFFF4F4F6, 0xFF0B0B0F, 16, 32, LISO, false, false);
            case "paramount": return new Tema(0xFF0A2B78, 0xFF06184A, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF0A2B78, 8, 32, MONTANHAS, false, false);
            case "globoplay": return new Tema(0xFF0D2413, 0xFF0B2A12, 0xFFE3D25A, 0xFFF5C518, 0xFF3ECF6B, 0xFF10240F, 20, 32, COR, false, false);
            case "clarovideo": return new Tema(0xFF37130A, 0xFF5A1C06, 0xFFFFB27A, 0xFFFF8A4C, 0xFFFF8A4C, 0xFF2A0D04, 4, 6, CUNHA, true, false);
            case "cinemateca": return new Tema(0xFF1D160C, 0xFF241A0C, 0xFFE7C07A, 0xFFE7C07A, 0xFFE7C07A, 0xFF221A0C, 2, 32, LISO, false, true);
            default: return new Tema(0xFF07070A, 0xFF07070A, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF0B0B0F, 14, 32, LISO, false, false);
        }
    }

    /** o fundo da pílula: cheio (com degradê no Globoplay), inclinado no Claro video; anel opcional (foco) */
    static Drawable pilula(Context c, Tema t, int cor, int cor2, int anel) {
        final float r = Ui.du(c, t.raioAba);
        final int traco = anel == 0 ? 0 : Math.max(3, Ui.du(c, 4));
        if (t.inclinada) return new Inclinada(cor, anel, traco, Ui.du(c, 12));
        GradientDrawable g = cor == cor2 ? Ui.round(cor, r) : new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{cor, cor2});
        g.setCornerRadius(r);
        if (traco > 0) g.setStroke(traco, anel);
        return g;
    }

    private static final class Inclinada extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int cor, anel, traco, desvio;
        private final Path path = new Path();
        Inclinada(int cor, int anel, int traco, int desvio) { this.cor = cor; this.anel = anel; this.traco = traco; this.desvio = desvio; }
        @Override public void draw(Canvas c) {
            float m = traco / 2f, l = getBounds().left + m, t = getBounds().top + m, r = getBounds().right - m, b = getBounds().bottom - m;
            path.reset();
            path.moveTo(l + desvio, t); path.lineTo(r, t); path.lineTo(r - desvio, b); path.lineTo(l, b); path.close();
            p.setStyle(Paint.Style.FILL); p.setColor(cor); c.drawPath(path, p);
            if (traco > 0) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(traco); p.setColor(anel); c.drawPath(path, p); }
        }
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** o recorte do serviço, na cor do fundo, por cima do fim da imagem (desenhado uma vez: não mexe) */
    static final class Motivo extends View {
        static final int ALTURA = 132;   // px de desenho
        private final Tema t;
        private final int fundo;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private static final float[] MONTES = {0, .66f, .14f, .30f, .24f, .62f, .42f, 0, .58f, .58f, .70f, .34f, .84f, .70f, .93f, .44f, 1, .64f};

        Motivo(Context c, Tema t, int fundo) { super(c); this.t = t; this.fundo = fundo; setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            if (t.motivo == COR) p.setShader(new LinearGradient(0, 0, w, 0, t.aba, t.aba2, Shader.TileMode.CLAMP));
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), k = h / ALTURA;
            p.setColor(fundo);
            if (t.motivo == LINHA) { p.setColor(0x47FFFFFF); c.drawRect(w * .05f, h - 2 * k, w * .95f, h, p); }
            else if (t.motivo == COR) { p.setColor(0xFFFFFFFF); c.drawRect(0, h - 6 * k, w, h, p); }
            else if (t.motivo == MONTANHAS) {
                path.reset(); path.moveTo(0, h);
                for (int i = 0; i < MONTES.length; i += 2) path.lineTo(MONTES[i] * w, MONTES[i + 1] * h);
                path.lineTo(w, h); path.close();
                c.drawPath(path, p);
            } else if (t.motivo == CUNHA) {
                path.reset(); path.moveTo(0, h); path.lineTo(w, h - 94 * k); path.lineTo(w, h); path.close();
                c.drawPath(path, p);
            }
        }
    }
}
