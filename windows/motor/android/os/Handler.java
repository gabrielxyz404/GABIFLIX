package android.os;
import java.util.*;
import java.util.concurrent.*;
/** a «thread da interface» do motor: um só fio, por ordem */
public class Handler {
    private static final ScheduledThreadPoolExecutor FIO = new ScheduledThreadPoolExecutor(1, r -> { Thread t = new Thread(r, "motor-principal"); t.setDaemon(true); return t; });
    static { FIO.setRemoveOnCancelPolicy(true); }
    private final Map<Runnable, List<Future<?>>> postos = new IdentityHashMap<>();
    public Handler(Looper l) {}
    public void handleMessage(Message m) {}
    public boolean post(Runnable r) { return postDelayed(r, 0); }
    public synchronized boolean postDelayed(Runnable r, long ms) {
        final Future<?>[] eu = new Future<?>[1];
        eu[0] = FIO.schedule(() -> {
            synchronized (this) { List<Future<?>> l = postos.get(r); if (l != null) { l.remove(eu[0]); if (l.isEmpty()) postos.remove(r); } }
            try { r.run(); } catch (Throwable t) { android.util.Log.i("motor", "erro no fio principal: " + t); }
        }, ms, TimeUnit.MILLISECONDS);
        postos.computeIfAbsent(r, k -> new ArrayList<>()).add(eu[0]);
        return true;
    }
    public synchronized void removeCallbacks(Runnable r) { List<Future<?>> l = postos.remove(r); if (l != null) for (Future<?> f : l) f.cancel(false); }
    public synchronized void removeCallbacksAndMessages(Object o) { for (List<Future<?>> l : postos.values()) for (Future<?> f : l) f.cancel(false); postos.clear(); }
}
