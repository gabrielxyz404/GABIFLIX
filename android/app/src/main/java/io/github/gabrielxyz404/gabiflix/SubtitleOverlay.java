package io.github.gabrielxyz404.gabiflix;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Layout;
import android.text.TextPaint;
import android.view.Gravity;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;

/**
 * Legenda desenhada pelo próprio app (na TV), numa vista à parte, acima do vídeo: não entra na imagem do libVLC, então o zoom do
 * "Preencher" nunca a corta nem a amplia. Esta classe lê as falas (SRT, VTT, ASS já convertido em SRT) e responde "o que mostrar neste instante".
 * A leitura das falas (parse/at) não usa Android.
 */
final class SubtitleOverlay {
    private final long[] start, end;
    private final String[] text;
    /** a fala mais longa (ms): o limite de quanto voltar na lista procurando falas ainda ativas */
    private final long maxDur;

    private SubtitleOverlay(long[] s, long[] e, String[] t) {
        start = s; end = e; text = t;
        long m = 0;
        for (int i = 0; i < s.length; i++) m = Math.max(m, e[i] - s[i]);
        maxDur = m;
    }

    int size() { return start.length; }

    /** falas já prontas (ordenadas por início): a legenda embutida que o motor Exo entrega à app (ver CueLog) */
    static SubtitleOverlay of(long[] s, long[] e, String[] t) { return new SubtitleOverlay(s, e, t); }

    /** falas com tags ({\an8}, <i>, ASS...) tiradas; fala que só tem tag é ignorada, mas uma fala com texto nunca é descartada */
    static SubtitleOverlay parse(String src) {
        ArrayList<long[]> times = new ArrayList<>();
        ArrayList<String> texts = new ArrayList<>();
        if (src == null) return new SubtitleOverlay(new long[0], new long[0], new String[0]);
        if (src.length() > 0 && src.charAt(0) == '﻿') src = src.substring(1);
        String[] lines = src.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        int i = 0;
        while (i < lines.length) {
            String ln = lines[i];
            int arrow = ln.indexOf("-->");
            if (arrow < 0) { i++; continue; }
            long a = ts(ln.substring(0, arrow));
            String rest = ln.substring(arrow + 3).trim();
            int sp = rest.indexOf(' ');
            if (sp > 0) rest = rest.substring(0, sp);   // VTT: "00:01.000 --> 00:03.000 align:start"
            long b = ts(rest);
            i++;
            StringBuilder body = new StringBuilder();
            while (i < lines.length && lines[i].trim().length() > 0 && lines[i].indexOf("-->") < 0) {
                if (body.length() > 0) body.append('\n');
                body.append(lines[i]);
                i++;
            }
            // SRT sem linha em branco entre as falas: o número da fala SEGUINTE ficaria colado no fim desta ("Olá\n2"). Só se tira quando a fala
            // tem outra linha antes (uma fala que é só um número, como "1984", fica) e a linha seguinte é um tempo ("-->")
            if (i < lines.length && lines[i].indexOf("-->") >= 0) {
                int nl = body.lastIndexOf("\n");
                if (nl > 0 && isIndexLine(body.substring(nl + 1))) body.setLength(nl);
            }
            if (a < 0 || b < 0) continue;
            if (b < a) b = a + 2000;
            String t = clean(body.toString());
            if (t.isEmpty()) continue;
            times.add(new long[]{a, b});
            texts.add(t);
        }
        int n = times.size();
        Integer[] idx = new Integer[n];
        for (int k = 0; k < n; k++) idx[k] = k;
        Arrays.sort(idx, (x, y) -> Long.compare(times.get(x)[0], times.get(y)[0]));
        long[] s = new long[n], e = new long[n];
        String[] t = new String[n];
        for (int k = 0; k < n; k++) { s[k] = times.get(idx[k])[0]; e[k] = times.get(idx[k])[1]; t[k] = texts.get(idx[k]); }
        return new SubtitleOverlay(s, e, t);
    }

    /** linha só com dígitos (o número de ordem de uma fala do SRT) */
    private static boolean isIndexLine(String s) {
        s = s.trim();
        if (s.isEmpty() || s.length() > 6) return false;
        for (int k = 0; k < s.length(); k++) if (s.charAt(k) < '0' || s.charAt(k) > '9') return false;
        return true;
    }

    /** o que está na tela em ms (já sem o atraso); null se nada. Falas sobrepostas ficam uma embaixo da outra. */
    String at(long ms) { return at(ms, 0); }

    /** tolEarlyMs: a fala já aparece até isto antes do começo dela (o relógio do player anda aos saltos de ~10 ms; no começo exato de uma fala, logo depois de pular, isso fazia a fala piscar) */
    String at(long ms, long tolEarlyMs) {
        int lo = 0, hi = start.length - 1, last = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (start[mid] <= ms + tolEarlyMs) { last = mid; lo = mid + 1; } else hi = mid - 1;
        }
        if (last < 0) return null;
        // volta até onde uma fala ainda poderia estar ativa (começo + a fala mais longa): uma fala longa (canção, placa) não some depois de 7 curtas
        int first = last;
        while (first > 0 && start[first - 1] + maxDur > ms) first--;
        String out = null;
        for (int k = first; k <= last; k++) {
            if (end[k] > ms && !replaced(k, first, last, ms, tolEarlyMs)) {
                if (out != null && (out.equals(text[k]) || out.endsWith("\n" + text[k]) || out.startsWith(text[k] + "\n") || out.contains("\n" + text[k] + "\n"))) continue;   // fala idêntica repetida: uma só vez
                out = out == null ? text[k] : out + "\n" + text[k];
            }
        }
        return out;
    }

    /** a fala nova SUBSTITUI a anterior quando esta já ia acabar (menos de 2 s em comum): antes ficavam as duas, a antiga subia uma linha e sumia logo
     *  a seguir (via-se a legenda «saltar»). Sobreposição longa (canção, letreiro) e falas que começam juntas (duas pessoas) continuam uma por baixo da outra. */
    static final long REPLACE_OVERLAP_MS = 2000, SAME_START_MS = 200;
    private boolean replaced(int k, int first, int last, long ms, long tolEarlyMs) {
        for (int j = k + 1; j <= last; j++)
            if (start[j] <= ms + tolEarlyMs && end[j] > ms && start[j] - start[k] > SAME_START_MS && end[k] - start[j] < REPLACE_OVERLAP_MS) return true;
        return false;
    }

    private static long ts(String s) {
        s = s.trim();
        if (s.isEmpty()) return -1;
        try {
            int dot = Math.max(s.lastIndexOf(','), s.lastIndexOf('.'));
            long ms = 0;
            String main = s;
            if (dot >= 0) {
                String f = s.substring(dot + 1).trim();
                while (f.length() < 3) f += "0";
                ms = Long.parseLong(f.substring(0, 3));
                main = s.substring(0, dot);
            }
            String[] p = main.trim().split(":");
            long h = 0, m, sec;
            if (p.length == 3) { h = Long.parseLong(p[0].trim()); m = Long.parseLong(p[1].trim()); sec = Long.parseLong(p[2].trim()); }
            else if (p.length == 2) { m = Long.parseLong(p[0].trim()); sec = Long.parseLong(p[1].trim()); }
            else return -1;
            return ((h * 60 + m) * 60 + sec) * 1000 + ms;
        } catch (NumberFormatException e) { return -1; }
    }

    /** "<00:01.500>" (marca de tempo dentro da fala, do VTT): só dígitos, ':', '.' e ',' até o '>' */
    private static boolean isTimeTag(String s, int i) {
        if (i + 1 >= s.length() || s.charAt(i + 1) < '0' || s.charAt(i + 1) > '9') return false;
        for (int k = i + 1; k < s.length() && k < i + 16; k++) {
            char c = s.charAt(k);
            if (c == '>') return true;
            if (!((c >= '0' && c <= '9') || c == ':' || c == '.' || c == ',')) return false;
        }
        return false;
    }

    private static final java.util.regex.Pattern ENTITY = java.util.regex.Pattern.compile("&(#[xX][0-9a-fA-F]{1,6}|#[0-9]{1,7}|[a-zA-Z]{2,6});");

    /** entidades HTML das legendas (&amp; &quot; &#39; &nbsp;...) numa passada só: "&amp;lt;" vira "&lt;" (não "<"); o que não se conhece fica como está */
    static String decodeEntities(String s) {
        if (s.indexOf('&') < 0) return s;
        java.util.regex.Matcher m = ENTITY.matcher(s);
        StringBuilder out = new StringBuilder();
        int last = 0;
        while (m.find()) {
            String g = m.group(1), rep = null;
            if (g.charAt(0) == '#') {
                try {
                    int cp = g.charAt(1) == 'x' || g.charAt(1) == 'X' ? Integer.parseInt(g.substring(2), 16) : Integer.parseInt(g.substring(1));
                    if (cp > 0 && cp <= 0x10FFFF && !(cp >= 0xD800 && cp <= 0xDFFF)) rep = new String(Character.toChars(cp));
                } catch (NumberFormatException ignored) {}
            } else switch (g) {
                case "amp": rep = "&"; break;
                case "lt": rep = "<"; break;
                case "gt": rep = ">"; break;
                case "quot": rep = "\""; break;
                case "apos": rep = "'"; break;
                case "nbsp": rep = " "; break;
                case "lrm": case "rlm": rep = ""; break;
                default: break;
            }
            if (rep == null) continue;
            out.append(s, last, m.start()).append(rep);
            last = m.end();
        }
        return out.append(s, last, s.length()).toString();
    }

    /** tira {...} (ASS: {\an8}, {\i1}...), <...> (HTML do SRT/VTT), \N e \n literais do ASS; junta espaços; mantém as quebras de linha */
    static String clean(String s) {
        StringBuilder o = new StringBuilder();
        int depthBrace = 0;
        boolean tag = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (depthBrace > 0) { if (c == '}') depthBrace--; continue; }
            if (tag) { if (c == '>') tag = false; continue; }
            if (c == '{' && s.indexOf('}', i) >= 0) { depthBrace++; continue; }   // um '{' sem '}' depois é texto, não engole o resto da fala
            if (c == '<' && i + 1 < s.length() && (Character.isLetter(s.charAt(i + 1)) || s.charAt(i + 1) == '/' || isTimeTag(s, i))) { tag = true; continue; }
            if (c == '\\' && i + 1 < s.length() && (s.charAt(i + 1) == 'N' || s.charAt(i + 1) == 'n')) { o.append('\n'); i++; continue; }
            if (c == '\\' && i + 1 < s.length() && s.charAt(i + 1) == 'h') { o.append(' '); i++; continue; }
            o.append(c);
        }
        String r = decodeEntities(o.toString()).replace('\u00A0', ' ');
        StringBuilder out = new StringBuilder();
        for (String ln : r.split("\n")) {
            String t = ln.trim().replaceAll("[ \\t]+", " ");
            if (t.isEmpty()) continue;
            if (out.length() > 0) out.append('\n');
            out.append(t);
        }
        return out.toString();
    }

    /** TextView com contorno preto (como a legenda do libVLC): branco, contorno, centralizado, quebra de linha */
    static final class Text extends TextView {
        private final float stroke;
        Text(Context c, float strokePx) {
            super(c);
            stroke = strokePx;
            setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
            setTextColor(0xFFFFFFFF);
            setIncludeFontPadding(true);
        }
        @Override protected void onDraw(Canvas canvas) {
            Layout l = getLayout();
            if (l == null) return;
            canvas.save();
            canvas.translate(getCompoundPaddingLeft(), getExtendedPaddingTop());
            TextPaint p = getPaint();
            p.setStyle(Paint.Style.FILL);
            // contorno: o mesmo texto em preto, deslocado em círculo (mais confiável que Paint.Style.STROKE através do Layout)
            p.setColor(0xFF000000);
            float r = stroke / 2f;
            for (int k = 0; k < 16; k++) {
                double a = k * Math.PI / 8;
                canvas.save();
                canvas.translate((float) (Math.cos(a) * r), (float) (Math.sin(a) * r));
                l.draw(canvas);
                canvas.restore();
            }
            p.setColor(0xFFFFFFFF);
            l.draw(canvas);
            canvas.restore();
        }
    }
}
