package android.app;
/** a memória do PC é gerida pelo Windows (o processo auxiliar já tem um teto, -Xmx): nunca «pouca memória» */
public class ActivityManager {
    public static class MemoryInfo { public boolean lowMemory; public long availMem = Long.MAX_VALUE; }
    public void getMemoryInfo(MemoryInfo m) {}
}
