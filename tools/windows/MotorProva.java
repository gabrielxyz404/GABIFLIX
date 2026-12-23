import io.github.gabrielxyz404.gabiflix.audiosync.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Locale;

/** Prova: o motor de acerto de legendas do Android (só as classes puras de audiosync/) a correr numa JRE no Windows. Uso: MotorProva pesos.bin fala.wav legenda.srt... */
public class MotorProva {
    public static void main(String[] a) throws Exception {
        short[] pcm;
        try (InputStream in = new BufferedInputStream(new FileInputStream(a[1]))) { pcm = WavPcm.read(in); }
        long dur = pcm.length / 16;
        JavaSileroVad vad;
        try (InputStream is = new FileInputStream(a[0])) { vad = JavaSileroVad.load(is, Math.min(2, Runtime.getRuntime().availableProcessors()), null); }
        AudioAligner.Params P = new AudioAligner.Params();
        for (int k = 2; k < a.length; k++) {
            Cue[] cues = Cue.parseSrt(new String(Files.readAllBytes(Paths.get(a[k])), StandardCharsets.UTF_8));
            long t0 = System.nanoTime();
            Result r = AudioSyncSession.analyze(cues, dur, 3, 90000, (st, len, i, total) -> {
                short[] w = new short[(int) (len * 16)];
                System.arraycopy(pcm, (int) (st * 16), w, 0, Math.min(w.length, pcm.length - (int) (st * 16)));
                return new Window(st, vad.speechProb(w, w.length, 16000));
            }, P, true, 3, null);
            Decision d = Decision.of(r, 0, 0, P);
            System.out.println(String.format(Locale.ROOT, "%s kind=%d atraso=%d janelas=%d ms=%d", new File(a[k]).getName(), d.kind, d.targetDelay, r.windows, (System.nanoTime() - t0) / 1_000_000));
        }
        vad.close();
    }
}
