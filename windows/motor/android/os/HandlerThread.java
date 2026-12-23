package android.os;
/** aqui as respostas chegam sempre pelo fio principal */
public class HandlerThread {
    public HandlerThread(String n) {}
    public void start() {}
    public Looper getLooper() { return Looper.getMainLooper(); }
    public void quitSafely() {}
}
