package io.github.gabrielxyz404.gabiflix;
/** os relatórios do motor: no Windows ficam só no registo da app */
final class CrashReporter {
    static volatile boolean analiseOff;
    interface AnaliseHook { void on(String origem, String resultado); }
    /** o tradutor quer saber quando o som recusou a legenda (como no Android) */
    static volatile AnaliseHook analiseHook;
    static void crumb(String s) {}
    static void stage(String s) {}
    static String memLine() { Runtime r = Runtime.getRuntime(); return "motor java=" + ((r.totalMemory() - r.freeMemory()) >> 20) + "/" + (r.maxMemory() >> 20) + " MB"; }
    static void event(String kind, String body) { Motor.registo(kind + " " + body); }
    static void analise(String body) { Motor.registo("ANALISE " + body.replace('\n', ' ')); }
    static void analise(String origem, String resultado, String motivo, double escala, double off, double z, String legenda, String url, long durMs, int tentativa, String body) {
        AnaliseHook h = analiseHook;
        if (h != null) h.on(origem, resultado);
        analise("origem=" + origem + " resultado=" + resultado + " motivo=" + motivo + " legenda=" + legenda + " tentativa=" + tentativa + " | " + body);
    }
    static String fpsHint(double k) { return String.format(java.util.Locale.ROOT, "%.3f", k).replace('.', ',') + "×"; }
}
