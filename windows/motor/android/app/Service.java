package android.app;
public abstract class Service extends android.content.Context {
    public abstract android.os.IBinder onBind(android.content.Intent i);
    public boolean onUnbind(android.content.Intent i) { return false; }
    public void onDestroy() {}
}
