package io.github.gabrielxyz404.gabiflix;

import java.nio.charset.StandardCharsets;

/**
 * Motor de tradução EN→PT do Firefox (Bergamot/Marian, nativo ARM64) ligado ao {@link SubTranslate}. Só corre no processo ":traducao" (TradutorService),
 * nunca no do leitor: o modelo ocupa ~330 MB de RAM e um erro nativo não pode levar o vídeo atrás. A biblioteca (libgfbergamot.so) só existe no APK de 64 bits.
 */
final class NativeBergamot implements SubTranslate.Engine {
    private static native long nCreate(String configPath);
    private static native byte[][] nTranslate(long h, byte[][] src);
    private static native void nDestroy(long h);
    private static native long nPeakRssKb();

    private static volatile boolean loaded = false;
    private final String modelId;
    private long h;

    /** carrega a biblioteca (uma vez); false se este aparelho não a tem (32 bits, emulador x86...) */
    static boolean load() {
        if (loaded) return true;
        try { System.loadLibrary("gfbergamot"); loaded = true; } catch (Throwable t) { return false; }
        return true;
    }

    /** só nos testes da JVM (Linux ARM): carrega a biblioteca por caminho absoluto */
    static boolean loadFrom(String absPath) {
        try { System.load(absPath); loaded = true; return true; } catch (Throwable t) { return false; }
    }

    /** configPath: o config.yml do modelo (TradutorModelo); lança se o modelo não carrega */
    NativeBergamot(String configPath, String modelId) {
        if (!load()) throw new IllegalStateException("biblioteca do tradutor indisponível");
        this.modelId = modelId;
        this.h = nCreate(configPath);
    }

    @Override public String id() { return "bergamot-" + modelId; }

    @Override public String[] translate(String[] sources) {
        byte[][] in = new byte[sources.length][];
        for (int i = 0; i < in.length; i++) in[i] = sources[i].getBytes(StandardCharsets.UTF_8);
        byte[][] out = nTranslate(h, in);
        if (out == null) throw new IllegalStateException("o tradutor não devolveu nada");
        String[] r = new String[out.length];
        for (int i = 0; i < r.length; i++) r[i] = out[i] == null ? "" : new String(out[i], StandardCharsets.UTF_8).trim();
        return r;
    }

    void close() { if (h != 0) { nDestroy(h); h = 0; } }

    /** pico de memória residente do processo (KB), -1 se não souber */
    static long peakRssKb() { try { return loaded ? nPeakRssKb() : -1; } catch (Throwable t) { return -1; } }
}
