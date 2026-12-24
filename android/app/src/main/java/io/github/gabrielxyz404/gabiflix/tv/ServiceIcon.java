package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * Símbolos desenhados no app (sem imagens), inspirados em cada serviço mas sem copiar os logos:
 * N, castelo, anel com play, televisão antiga, tela com mais, montanha, globo, farol de carro e o monograma CT do CineTime.
 * Também os ícones do topo (pesquisar, atualizar, conta, Mais Tarde).
 */
class ServiceIcon extends View {

    private String id = "";
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hole = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path p = new Path();

    ServiceIcon(Context c) {
        super(c);
        fill.setStyle(Paint.Style.FILL);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        hole.setColor(0x99000000);
    }

    void set(String iconId, int color) {
        id = iconId;
        fill.setColor(color);
        line.setColor(color);
        invalidate();
    }

    private void definicoes(Canvas c) {
        line.setStrokeWidth(2);
        switch (id) {
            case "ecra":
                c.drawRoundRect(new RectF(3, 5, 21, 18), 2, 2, line);
                c.drawLine(8, 21, 16, 21, line);
                break;
            case "grelha":
                for (int x = 4; x <= 13; x += 9) for (int y = 4; y <= 13; y += 9) c.drawRect(x, y, x + 7, y + 7, line);
                break;
            case "puzzle":
                p.moveTo(9, 4); p.lineTo(14, 4); p.lineTo(14, 7); p.arcTo(new RectF(14, 5, 18, 9), 180, -180, false); p.lineTo(20, 7); p.lineTo(20, 12);
                p.lineTo(18, 12); p.arcTo(new RectF(15.5f, 12, 20.5f, 17), 270, -180, false); p.lineTo(20, 17); p.lineTo(20, 20); p.lineTo(9, 20);
                p.lineTo(9, 16); p.lineTo(6, 16); p.arcTo(new RectF(4, 12, 8, 16), 90, 180, false); p.lineTo(9, 12); p.close();
                c.drawPath(p, line);
                break;
            case "ajuda":
                c.drawCircle(12, 12, 8.5f, line);
                p.moveTo(9.5f, 9.5f); p.cubicTo(9.5f, 6.2f, 14.5f, 6.2f, 14.5f, 9.5f); p.cubicTo(14.5f, 11.8f, 12, 11.2f, 12, 13.8f);
                c.drawPath(p, line);
                c.drawPoint(12, 17, line);
                break;
            case "info":
                c.drawCircle(12, 12, 8.5f, line);
                c.drawLine(12, 11, 12, 17, line);
                c.drawPoint(12, 7.5f, line);
                break;
            default: // sair: porta aberta e seta
                p.moveTo(14, 4); p.lineTo(5, 4); p.lineTo(5, 20); p.lineTo(14, 20);
                p.moveTo(10, 12); p.lineTo(21, 12); p.moveTo(17, 8); p.lineTo(21, 12); p.lineTo(17, 16);
                c.drawPath(p, line);
                break;
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight()) / 100f;
        c.save();
        c.translate((getWidth() - 100 * s) / 2f, (getHeight() - 100 * s) / 2f);
        c.scale(s, s);
        p.reset();
        line.setStrokeWidth(8);
        switch (id) {
            case "netflix": // N
                c.drawRect(24, 10, 40, 90, fill);
                c.drawRect(60, 10, 76, 90, fill);
                p.moveTo(24, 10); p.lineTo(40, 10); p.lineTo(76, 90); p.lineTo(60, 90); p.close();
                c.drawPath(p, fill);
                break;
            case "disney": // castelo
                c.drawRect(18, 56, 82, 90, fill);
                c.drawRect(40, 34, 60, 90, fill);
                c.drawRect(14, 44, 28, 90, fill);
                c.drawRect(72, 44, 86, 90, fill);
                p.moveTo(37, 36); p.lineTo(50, 8); p.lineTo(63, 36); p.close();
                p.moveTo(11, 46); p.lineTo(21, 24); p.lineTo(31, 46); p.close();
                p.moveTo(69, 46); p.lineTo(79, 24); p.lineTo(89, 46); p.close();
                c.drawPath(p, fill);
                c.drawRoundRect(new RectF(44, 70, 56, 90), 6, 6, hole);
                c.drawRect(47, 46, 53, 54, hole);
                break;
            case "prime": // anel com o botão de play
                line.setStrokeWidth(9);
                c.drawCircle(50, 50, 38, line);
                p.moveTo(41, 33); p.lineTo(70, 50); p.lineTo(41, 67); p.close();
                c.drawPath(p, fill);
                break;
            case "hbo": // televisão antiga com antenas
                p.setFillType(Path.FillType.EVEN_ODD);
                p.addRoundRect(new RectF(10, 36, 90, 88), 11, 11, Path.Direction.CW);
                p.addRoundRect(new RectF(19, 45, 81, 79), 6, 6, Path.Direction.CW);
                c.drawPath(p, fill);
                line.setStrokeWidth(6);
                c.drawLine(50, 36, 29, 12, line);
                c.drawLine(50, 36, 71, 12, line);
                break;
            case "appletv": // tela com um sinal de mais (Apple TV+) e pé
                p.setFillType(Path.FillType.EVEN_ODD);
                p.addRoundRect(new RectF(8, 16, 92, 74), 11, 11, Path.Direction.CW);
                p.moveTo(46, 30); p.lineTo(54, 30); p.lineTo(54, 41); p.lineTo(65, 41); p.lineTo(65, 49);
                p.lineTo(54, 49); p.lineTo(54, 60); p.lineTo(46, 60); p.lineTo(46, 49); p.lineTo(35, 49);
                p.lineTo(35, 41); p.lineTo(46, 41); p.close();
                c.drawPath(p, fill);
                c.drawRoundRect(new RectF(32, 81, 68, 88), 3.5f, 3.5f, fill);
                break;
            case "paramount": // montanha
                p.moveTo(6, 86); p.lineTo(42, 22); p.lineTo(58, 48); p.lineTo(68, 36); p.lineTo(94, 86); p.close();
                c.drawPath(p, fill);
                p.reset();
                p.moveTo(42, 22); p.lineTo(51, 38); p.lineTo(45, 34); p.lineTo(38, 40); p.lineTo(34, 36); p.close();
                Paint snow = new Paint(Paint.ANTI_ALIAS_FLAG);
                snow.setColor(0xE6FFFFFF);
                c.drawPath(p, snow);
                break;
            case "globoplay": // globo
                line.setStrokeWidth(6);
                c.drawCircle(50, 50, 38, line);
                c.drawOval(new RectF(32, 12, 68, 88), line);
                c.drawLine(12, 50, 88, 50, line);
                c.drawLine(50, 12, 50, 88, line);
                break;
            case "clarovideo": // farol de carro: lâmpada e feixes de luz
                p.moveTo(46, 20); p.cubicTo(14, 20, 14, 80, 46, 80); p.close();
                c.drawPath(p, fill);
                line.setStrokeWidth(7);
                c.drawLine(58, 28, 90, 22, line);
                c.drawLine(58, 43, 90, 40, line);
                c.drawLine(58, 58, 90, 58, line);
                c.drawLine(58, 73, 90, 76, line);
                break;
            // ---------- linhas das Definições (traço único, desenhado em 24 x 24) ----------
            case "ecra": case "grelha": case "puzzle": case "ajuda": case "info": case "sair":
                c.scale(100 / 24f, 100 / 24f);
                definicoes(c);
                break;
            // ---------- ícones do topo ----------
            case "search":
                line.setStrokeWidth(9);
                c.drawCircle(43, 43, 24, line);
                c.drawLine(61, 61, 84, 84, line);
                break;
            case "refresh":
                line.setStrokeWidth(9);
                c.drawArc(new RectF(20, 20, 80, 80), 300, 290, false, line);
                p.moveTo(64, 10); p.lineTo(86, 26); p.lineTo(62, 36); p.close();
                c.drawPath(p, fill);
                break;
            case "account":
                c.drawCircle(50, 34, 18, fill);
                p.addRoundRect(new RectF(18, 58, 82, 92), new float[]{30, 30, 30, 30, 6, 6, 6, 6}, Path.Direction.CW);
                c.drawPath(p, fill);
                break;
            case "key": // chave (código de convite)
                line.setStrokeWidth(10);
                c.drawCircle(32, 50, 20, line);
                p.moveTo(52, 50); p.lineTo(90, 50); p.moveTo(76, 50); p.lineTo(76, 68); p.moveTo(90, 50); p.lineTo(90, 64);
                c.drawPath(p, line);
                break;
            case "play": // triângulo cheio (centro de massa no centro da caixa)
                p.moveTo(26, 12); p.lineTo(86, 50); p.lineTo(26, 88); p.close();
                c.drawPath(p, fill);
                break;
            case "shuffle": // «Surpresa»: duas setas que se cruzam
                line.setStrokeWidth(8);
                p.moveTo(10, 28); p.lineTo(28, 28); p.cubicTo(50, 28, 52, 72, 74, 72); p.lineTo(86, 72);
                p.moveTo(10, 72); p.lineTo(28, 72); p.cubicTo(50, 72, 52, 28, 74, 28); p.lineTo(86, 28);
                p.moveTo(76, 17); p.lineTo(88, 28); p.lineTo(76, 39);
                p.moveTo(76, 61); p.lineTo(88, 72); p.lineTo(76, 83);
                c.drawPath(p, line);
                break;
            case "film": // «Trailer»: ecrã com o triângulo
                line.setStrokeWidth(8);
                c.drawRoundRect(new RectF(10, 20, 90, 80), 10, 10, line);
                p.moveTo(42, 36); p.lineTo(64, 50); p.lineTo(42, 64); p.close();
                c.drawPath(p, fill);
                break;
            case "plus":
                line.setStrokeWidth(12);
                c.drawLine(50, 14, 50, 86, line);
                c.drawLine(14, 50, 86, 50, line);
                break;
            case "check":
                line.setStrokeWidth(12);
                p.moveTo(16, 54); p.lineTo(40, 78); p.lineTo(86, 24);
                c.drawPath(p, line);
                break;
            case "later": // relógio (como o "Mais Tarde" do celular)
                line.setStrokeWidth(8);
                c.drawCircle(50, 50, 36, line);
                c.drawLine(50, 50, 50, 28, line);
                c.drawLine(50, 50, 66, 60, line);
                break;
            default: { // CineTime: monograma CT (quadrado arredondado com o C e o T vazados)
                c.save();
                c.translate(10, 10); c.scale(80f / 64f, 80f / 64f);
                int layer = c.saveLayer(0, 0, 64, 64, null);
                c.drawRoundRect(new RectF(0, 0, 64, 64), 15.36f, 15.36f, fill);
                Paint cut = new Paint(Paint.ANTI_ALIAS_FLAG);
                cut.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR));
                cut.setStyle(Paint.Style.STROKE); cut.setStrokeWidth(7.36f); cut.setStrokeCap(Paint.Cap.BUTT);
                p.moveTo(34.56f, 45.3f);
                p.arcTo(new RectF(26.88f - 15.36f, 32f - 15.36f, 26.88f + 15.36f, 32f + 15.36f), 60f, 210f, false);
                p.lineTo(53.76f, 16.64f);
                c.drawPath(p, cut);
                cut.setStyle(Paint.Style.FILL);
                c.drawRect(42.08f, 16.64f, 49.44f, 51.04f, cut);
                c.restoreToCount(layer);
                c.restore();
                break;
            }
        }
        c.restore();
    }
}
