package android.content;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
/** preferências num ficheiro .properties (o valor leva o tipo à frente: s| ou i|); uma instância por ficheiro */
public final class SharedPreferences {
    private static final Map<File, SharedPreferences> TODAS = new HashMap<>();
    static synchronized SharedPreferences de(File f) { return TODAS.computeIfAbsent(f, SharedPreferences::new); }
    private final File f;
    private final Properties p = new Properties();
    private SharedPreferences(File f) {
        this.f = f;
        try (Reader r = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)) { p.load(r); } catch (IOException | IllegalArgumentException e) { p.clear(); }
    }
    public synchronized String getString(String k, String d) { String v = p.getProperty(k); return v == null || !v.startsWith("s|") ? d : v.substring(2); }
    public synchronized int getInt(String k, int d) { String v = p.getProperty(k); try { return v == null || !v.startsWith("i|") ? d : Integer.parseInt(v.substring(2)); } catch (NumberFormatException e) { return d; } }
    public synchronized boolean contains(String k) { return p.containsKey(k); }
    public synchronized Map<String, ?> getAll() {
        Map<String, Object> m = new HashMap<>();
        for (String k : p.stringPropertyNames()) { String v = p.getProperty(k); m.put(k, v.startsWith("i|") ? (Object) getInt(k, 0) : v.startsWith("s|") ? v.substring(2) : v); }
        return m;
    }
    public Editor edit() { return new Editor(); }
    public final class Editor {
        private final Map<String, String> muda = new LinkedHashMap<>();
        private boolean limpa;
        public Editor putString(String k, String v) { muda.put(k, v == null ? null : "s|" + v); return this; }
        public Editor putInt(String k, int v) { muda.put(k, "i|" + v); return this; }
        public Editor remove(String k) { muda.put(k, null); return this; }
        public Editor clear() { limpa = true; return this; }
        public void apply() {
            synchronized (SharedPreferences.this) {
                if (limpa) p.clear();
                for (Map.Entry<String, String> e : muda.entrySet()) if (e.getValue() == null) p.remove(e.getKey()); else p.setProperty(e.getKey(), e.getValue());
                try {   // ao lado e troca: um corte a meio nunca deixa o ficheiro estragado
                    File t = new File(f.getPath() + ".tmp");
                    try (Writer w = new OutputStreamWriter(new FileOutputStream(t), StandardCharsets.UTF_8)) { p.store(w, null); }
                    Files.move(t.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException ignored) {}
            }
        }
    }
}
