package io.github.gabrielxyz404.gabiflix;

import io.github.gabrielxyz404.gabiflix.audiorange.AudioOnlyRange;
import io.github.gabrielxyz404.gabiflix.audiorange.HttpRangeSource;
import io.github.gabrielxyz404.gabiflix.audiorange.RangeSource;
import io.github.gabrielxyz404.gabiflix.audiorange.Wav;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * Captura só com os pacotes de ÁUDIO: em vez de o libVLC ler o ficheiro remoto intercalado (vídeo incluído: ~100 MB por janela de 90 s), o
 * {@link AudioOnlyRange} pede por HTTP Range só os pacotes da faixa de áudio mais leve da janela e escreve um Matroska mínimo; o mesmo libVLC
 * descodifica esse ficheiro local para o mesmo WAV mono 16 kHz de sempre, cortado à amostra. Corre no processo ":audiocap" (a rede e o
 * descodificador nativo ficam fora do player). Qualquer falha devolve null e quem chama usa o caminho antigo, sem regressões.
 */
final class AudioRangeCapture {
    /** ligado por omissão só depois de as provas passarem; os testes forçam com o extra gfAudioRange=on|off|compare */
    static final boolean DEFAULT_ON = false;

    private static final Object L = new Object();
    private static String curUrl;
    private static AudioOnlyRange.Handle curHandle;
    private static long curAt;
    /** endereços (só o hash) em que o caminho novo já falhou duas vezes: não insiste nesta sessão */
    private static final Map<Integer, Integer> fails = new HashMap<>();

    private AudioRangeCapture() { }

    static boolean enabled(String mode) {
        if ("off".equals(mode)) return false;
        if ("on".equals(mode) || "compare".equals(mode)) return true;
        return DEFAULT_ON;
    }

    static void cancel() {
        AudioOnlyRange.Handle h;
        synchronized (L) { h = curHandle; }
        if (h != null) h.cancel();
    }

    private static void log(String m) { SubtitleSync.log("AUDIOSYNC RANGE " + m); }

    /**
     * @return o resultado da captura (já com o WAV em `out`) ou null = usar o caminho antigo
     */
    static AudioCapEngine.Out capture(AudioCapEngine engine, File cacheDir, String mode, String url, long startMs, long durMs, File out, long timeoutMs, int cfg, boolean crashTest) {
        if (!enabled(mode) || url == null || !(url.startsWith("http://") || url.startsWith("https://"))) return null;
        int key = url.hashCode();
        synchronized (L) { Integer f = fails.get(key); if (f != null && f >= 2) return null; }
        long t0 = System.nanoTime();
        File mini = new File(cacheDir, "arange-mini.mkv"), full = new File(cacheDir, "arange-full.wav");
        try {
            AudioOnlyRange.Handle h;
            synchronized (L) {
                if (curHandle == null || !url.equals(curUrl) || System.currentTimeMillis() - curAt > 20 * 60_000L) {
                    AudioOnlyRange.Policy p = new AudioOnlyRange.Policy();
                    p.threads = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors()));
                    curHandle = AudioOnlyRange.open(new RangeSource.Counting(new HttpRangeSource(url)), p);
                    curUrl = url;
                    log("índice lido: " + curHandle.container() + ", faixa escolhida " + curHandle.track() + " de [" + AudioOnlyRange.describe(curHandle.tracks()) + "]");
                }
                curAt = System.currentTimeMillis();
                h = curHandle;
            }
            AudioOnlyRange.Result r = h.extract(startMs, startMs + durMs, mini);
            log("janela " + startMs / 1000 + "-" + (startMs + durMs) / 1000 + " s: " + r);
            if (full.exists()) full.delete();
            // o descodificador de sempre, agora sobre o ficheiro local pequeno (sem corte: o corte à amostra faz-se a seguir)
            AudioCapEngine.Out o = engine.capture(android.net.Uri.fromFile(mini).toString(), -1, -1, full, Math.max(60_000L, timeoutMs), -1, cfg, crashTest);
            if (!o.ok || !full.exists()) { log("o descodificador não deu PCM do ficheiro pequeno (" + o.end + "): caminho antigo"); fail(key); return null; }
            long dec = Wav.samples(full);
            long skip = r.skipSamples16k(dec), want = r.windowSamples16k();
            long n = Wav.cut(full, out, skip, want);
            if (n < want * 0.9) { log("PCM curto (" + n + " de " + want + " amostras): caminho antigo"); fail(key); return null; }
            AudioCapEngine.Out res = new AudioCapEngine.Out();
            res.ok = true; res.end = "fim";
            res.pcmS = n / 16000.0;
            res.wallS = (System.nanoTime() - t0) / 1e9;
            res.bytes = r.bytes + r.indexBytes;
            res.track = "só áudio (" + r.container + " faixa " + r.trackId + " " + r.codec + " " + r.channels + "ch " + r.lang + ", " + r.requests + " pedidos)";
            return res;
        } catch (Throwable t) {
            log("falhou (" + t + "): caminho antigo");
            fail(key);
            synchronized (L) { if (!(t instanceof java.io.IOException) || t instanceof AudioOnlyRange.Unsupported) { curHandle = null; curUrl = null; } }
            return null;
        } finally {
            try { if (mini.exists()) mini.delete(); } catch (Throwable ignored) { }
            try { if (full.exists()) full.delete(); } catch (Throwable ignored) { }
        }
    }

    private static void fail(int key) { synchronized (L) { Integer f = fails.get(key); fails.put(key, f == null ? 1 : f + 1); } }

    /** modo de prova: compara o PCM dos dois caminhos (correlação e desvio) e regista-o; devolve o PCM do caminho antigo */
    static void compare(File newWav, File oldWav, long oldBytes, long newBytes) {
        try {
            short[] a = Wav.read(oldWav), b = Wav.read(newWav);
            int n = Math.min(Math.min(a.length, b.length), 16000 * 20);
            short[] aa = java.util.Arrays.copyOf(a, n), bb = java.util.Arrays.copyOf(b, n);
            double[] x = Wav.xcorr(aa, bb, 1600);
            log("COMPARA caminho novo x antigo: corr(lag 0)=" + String.format(java.util.Locale.ROOT, "%.4f", x[0]) + " melhor corr=" + String.format(java.util.Locale.ROOT, "%.4f", x[1])
                    + " desvio=" + (int) x[2] + " amostras (" + String.format(java.util.Locale.ROOT, "%.1f", x[2] / 16.0) + " ms) bytes novo=" + newBytes + " antigo=" + oldBytes
                    + " amostras novo=" + b.length + " antigo=" + a.length);
        } catch (Throwable t) { log("COMPARA falhou: " + t); }
    }
}
