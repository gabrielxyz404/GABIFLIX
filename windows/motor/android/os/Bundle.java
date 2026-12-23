package android.os;
import java.util.HashMap;
/** só textos, números e sim/não (é o que passa entre processos: ver android.content.Ponte) */
public class Bundle {
    final HashMap<String, Object> m = new HashMap<>();
    public Object get(String k) { return m.get(k); }
    public void putString(String k, String v) { m.put(k, v); }
    public void putInt(String k, int v) { m.put(k, (long) v); }
    public void putLong(String k, long v) { m.put(k, v); }
    public void putBoolean(String k, boolean v) { m.put(k, v); }
    public String getString(String k) { return (String) m.get(k); }
    public String getString(String k, String d) { String s = getString(k); return s == null ? d : s; }
    public long getLong(String k, long d) { Object v = m.get(k); return v == null ? d : (Long) v; }
    public long getLong(String k) { return getLong(k, 0); }
    public int getInt(String k) { return (int) getLong(k, 0); }
    public boolean getBoolean(String k) { return Boolean.TRUE.equals(m.get(k)); }
}
