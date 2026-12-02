package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * Símbolos desenhados no app (sem imagens), inspirados em cada serviço mas sem copiar os logos:
 * N, castelo, anel com play, televisão antiga, tela com mais, montanha, globo, farol de carro e rolo de filme.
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
            case "home":
                p.moveTo(14, 48); p.lineTo(50, 16); p.lineTo(86, 48); p.lineTo(86, 54); p.lineTo(78, 54); p.lineTo(78, 84); p.lineTo(22, 84); p.lineTo(22, 54); p.lineTo(14, 54); p.close();
                p.setFillType(Path.FillType.EVEN_ODD);
                p.addRoundRect(new RectF(42, 58, 58, 84), 3, 3, Path.Direction.CW);
                c.drawPath(p, fill);
                break;
            case "menu":
                line.setStrokeWidth(9);
                c.drawLine(18, 28, 82, 28, line); c.drawLine(18, 50, 82, 50, line); c.drawLine(18, 72, 82, 72, line);
                break;
            case "gear":
                line.setStrokeWidth(8);
                c.drawCircle(50, 50, 16, line);
                for (int i = 0; i < 8; i++) { double a = Math.toRadians(i * 45); c.drawLine(50 + (float) Math.cos(a) * 28, 50 + (float) Math.sin(a) * 28, 50 + (float) Math.cos(a) * 40, 50 + (float) Math.sin(a) * 40, line); }
                break;
            case "puzzle": // addons: dois blocos
                c.drawRoundRect(new RectF(14, 14, 46, 46), 8, 8, fill); c.drawRoundRect(new RectF(54, 14, 86, 46), 8, 8, fill);
                c.drawRoundRect(new RectF(14, 54, 46, 86), 8, 8, fill); line.setStrokeWidth(8); c.drawRoundRect(new RectF(58, 58, 82, 82), 8, 8, line);
                break;
            case "later": // relógio (como o "Mais Tarde" do celular)
                line.setStrokeWidth(8);
                c.drawCircle(50, 50, 36, line);
                c.drawLine(50, 50, 50, 28, line);
                c.drawLine(50, 50, 66, 60, line);
                break;
            default: { // CineTime: rolo de filme
                p.setFillType(Path.FillType.EVEN_ODD);
                p.addCircle(50, 50, 40, Path.Direction.CW);
                p.addCircle(50, 50, 7, Path.Direction.CW);
                for (int i = 0; i < 6; i++) {
                    double a = Math.toRadians(i * 60 - 90);
                    p.addCircle(50 + (float) (Math.cos(a) * 24), 50 + (float) (Math.sin(a) * 24), 9, Path.Direction.CW);
                }
                c.drawPath(p, fill);
                break;
            }
        }
        c.restore();
    }
}
