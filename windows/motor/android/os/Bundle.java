package android.os;
import java.util.HashMap;
public class Bundle {
    private final HashMap<String, Object> m = new HashMap<>();
    public Object get(String k) { return m.get(k); }
    public void putString(String k, String v) { m.put(k, v); }
}
