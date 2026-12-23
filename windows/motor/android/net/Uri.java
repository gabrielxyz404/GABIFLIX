package android.net;
import java.nio.charset.StandardCharsets;
public final class Uri {
    private final String s;
    private Uri(String s) { this.s = s; }
    public static Uri parse(String s) { return new Uri(s); }
    public static Uri fromFile(java.io.File f) { return new Uri(f.toURI().toString()); }
    @Override public String toString() { return s; }
    public String getPath() {
        try { return java.net.URI.create(s).getPath(); } catch (IllegalArgumentException e) { return decode(semFim()); }
    }
    private String semFim() { String t = s; for (char c : new char[]{'#', '?'}) { int i = t.indexOf(c); if (i >= 0) t = t.substring(0, i); } return t; }
    /** o último pedaço do caminho, já sem %XX (null se não há) */
    public String getLastPathSegment() {
        String t = semFim();
        int h = t.indexOf("://");
        int i = t.lastIndexOf('/');
        if (h >= 0 && i < h + 3) return null;
        t = t.substring(i + 1);
        return t.isEmpty() ? null : decode(t);
    }
    private static String decode(String t) { try { return java.net.URLDecoder.decode(t.replace("+", "%2B"), "UTF-8"); } catch (Exception e) { return t; } }
    public static String encode(String t) { return encode(t, null); }
    /** como no Android: ficam letras, algarismos, _-!.~'()* e os de allow */
    public static String encode(String t, String allow) {
        if (t == null) return null;
        StringBuilder b = new StringBuilder();
        for (byte x : t.getBytes(StandardCharsets.UTF_8)) {
            char c = (char) (x & 255);
            if (c < 128 && (Character.isLetterOrDigit(c) || "_-!.~'()*".indexOf(c) >= 0 || allow != null && allow.indexOf(c) >= 0)) b.append(c);
            else b.append(String.format("%%%02X", x & 255));
        }
        return b.toString();
    }
}
