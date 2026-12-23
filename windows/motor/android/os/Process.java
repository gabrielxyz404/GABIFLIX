package android.os;
/** as prioridades dos fios: o processo inteiro já corre abaixo do normal (posto pelo C#) */
public final class Process {
    public static final int THREAD_PRIORITY_BACKGROUND = 10, THREAD_PRIORITY_LOWEST = 19;
    public static int myPid() { return (int) ProcessHandle.current().pid(); }
    public static void killProcess(int pid) { Runtime.getRuntime().halt(0); }
    public static int myTid() { return (int) Thread.currentThread().getId(); }
    public static void setThreadPriority(int p) { Thread.currentThread().setPriority(p >= 10 ? Thread.MIN_PRIORITY : 3); }
    public static void setThreadPriority(int tid, int p) {}
}
