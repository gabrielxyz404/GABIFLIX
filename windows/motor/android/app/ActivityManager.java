package android.app;
/** a memória livre do PC chega do leitor (só o tradutor a olha); o motor em si já tem um teto (-Xmx): nunca «pouca memória» */
public class ActivityManager {
    public static volatile long livre = Long.MAX_VALUE;
    public static class MemoryInfo { public boolean lowMemory; public long availMem = livre, totalMem = Long.MAX_VALUE; }
    public void getMemoryInfo(MemoryInfo m) {}
}
