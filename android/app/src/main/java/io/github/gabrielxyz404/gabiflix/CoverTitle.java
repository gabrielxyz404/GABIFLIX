package io.github.gabrielxyz404.gabiflix;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * «Ler capa»: de todas as linhas lidas num cartaz, qual é o título. Manda o tamanho (e a largura): a linha maior dentro da mira, mais as linhas coladas de tamanho
 * parecido (título em duas ou três). Nomes de atores, frases e créditos são mais pequenos e ficam de fora. Sem classes do Android (provado em CoverTitleTest).
 */
final class CoverTitle {
    static final class Line {
        final String text;
        final int left, top, right, bottom;
        Line(String text, int left, int top, int right, int bottom) { this.text = text; this.left = left; this.top = top; this.right = right; this.bottom = bottom; }
        int height() { return bottom - top; }
    }

    private CoverTitle() {}

    /** rótulos de caixa e de serviço que às vezes são maiores que o título */
    private static final String[] NOT_TITLES = {"bluray", "bluraydisc", "dvd", "dvdvideo", "4k", "4kultrahd", "ultrahd", "hdr", "netflix", "primevideo", "disney", "hbo", "hbomax", "max",
            "appletv", "umfilmenetflix", "umasérienetflix", "anetflixseries", "anetflixfilm"};

    static String key(String s) {
        String n = Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).toLowerCase(Locale.ROOT);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n.length(); i++) if (Character.isLetterOrDigit(n.charAt(i))) b.append(n.charAt(i));
        return b.toString();
    }

    private static boolean usable(Line l) {
        String k = key(l.text);
        if (k.length() < 2 || l.text.length() > 40) return false;
        for (String no : NOT_TITLES) if (k.equals(key(no))) return false;
        return true;
    }

    /** o título dentro da mira [left, top, right, bottom], ou null se não há texto grande o bastante */
    static String pick(List<Line> lines, int left, int top, int right, int bottom) {
        List<Line> in = new ArrayList<>();
        Line main = null;
        double best = 0;
        float frameW = Math.max(1, right - left);
        for (Line l : lines) {
            int cx = (l.left + l.right) / 2, cy = (l.top + l.bottom) / 2;
            if (cx < left || cx > right || cy < top || cy > bottom || !usable(l)) continue;
            in.add(l);
            double score = l.height() * (0.5 + Math.min(1, (l.right - l.left) / frameW));
            if (score > best) { best = score; main = l; }
        }
        if (main == null || main.height() < (bottom - top) * 0.03f) return null;   // só letra miúda: ficha técnica, não é o título
        List<Line> title = new ArrayList<>();
        title.add(main);
        in.remove(main);
        for (boolean grew = true; grew; ) {
            grew = false;
            for (int i = 0; i < in.size() && !grew; i++) {
                Line l = in.get(i);
                if (l.height() < main.height() * 0.62f || l.height() > main.height() * 1.6f) continue;
                for (Line t : title) {
                    int gap = Math.max(t.top - l.bottom, l.top - t.bottom);
                    if (gap < main.height() * 0.8f && Math.min(t.right, l.right) > Math.max(t.left, l.left)) {
                        title.add(l);
                        in.remove(i);
                        grew = true;
                        break;
                    }
                }
            }
        }
        StringBuilder b = new StringBuilder();
        while (!title.isEmpty()) {   // de cima para baixo
            Line first = title.get(0);
            for (Line l : title) if (l.top < first.top) first = l;
            title.remove(first);
            if (b.length() > 0) b.append(' ');
            b.append(first.text.trim());
        }
        return b.length() > 60 ? null : b.toString();
    }

    /** só há certeza quando o mesmo texto sai em várias imagens seguidas */
    static final class Stable {
        static final int NEEDED = 3;
        private String last = "";
        private int count;

        String push(String title) {
            String k = title == null ? "" : key(title);
            count = k.length() > 0 && k.equals(last) ? count + 1 : 1;
            last = k;
            return k.length() > 0 && count >= NEEDED ? title : null;
        }
    }
}
