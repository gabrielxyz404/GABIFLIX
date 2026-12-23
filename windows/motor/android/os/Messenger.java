package android.os;
public final class Messenger {
    private final IBinder b;
    public Messenger(Handler h) { b = m -> h.post(() -> h.handleMessage(m)); }
    public Messenger(IBinder b) { this.b = b; }
    public IBinder getBinder() { return b; }
    public void send(Message m) throws java.io.IOException { b.enviar(m); }
}
