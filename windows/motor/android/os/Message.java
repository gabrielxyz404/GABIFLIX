package android.os;
import java.io.*;
import java.util.Map;
public final class Message {
    public int what, arg1, arg2;
    public Messenger replyTo;
    private Bundle data = new Bundle();
    public static Message obtain(Handler h, int what) { return obtain(h, what, 0, 0); }
    public static Message obtain(Handler h, int what, int a1, int a2) { Message m = new Message(); m.what = what; m.arg1 = a1; m.arg2 = a2; return m; }
    public Bundle getData() { return data; }
    public void setData(Bundle b) { data = b; }
    public void escrever(DataOutputStream o) throws IOException {
        synchronized (o) {
            o.writeInt(what); o.writeInt(arg1); o.writeInt(data.m.size());
            for (Map.Entry<String, Object> e : data.m.entrySet()) {
                Object v = e.getValue();
                o.writeUTF(e.getKey()); o.writeByte(v instanceof Long ? 1 : v instanceof Boolean ? 2 : v == null ? 0 : 3); o.writeUTF(v == null ? "" : v.toString());
            }
            o.flush();
        }
    }
    public static Message ler(DataInputStream i) throws IOException {
        Message m = new Message();
        m.what = i.readInt(); m.arg1 = i.readInt();
        for (int n = i.readInt(); n > 0; n--) {
            String k = i.readUTF(); int t = i.readByte(); String v = i.readUTF();
            m.data.m.put(k, t == 1 ? (Object) Long.valueOf(v) : t == 2 ? Boolean.valueOf(v) : t == 0 ? null : v);
        }
        return m;
    }
}
