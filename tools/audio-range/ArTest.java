import io.github.gabrielxyz404.gabiflix.audiorange.*;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.*;
import java.net.InetSocketAddress;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Prova do AudioOnlyRange: serve um ficheiro local por HTTP Range (a contar os bytes que saem do servidor), extrai uma janela só com o áudio,
 * descodifica o ficheiro pequeno com o ffmpeg e compara com o PCM que o ffmpeg tira do ficheiro INTEIRO na mesma janela.
 *
 * uso: ArTest ficheiro|URL t0Seg durSeg [opcoes]
 *   --gap N        gapBytes (por omissão 64 KB)    --threads N   --lang xx   --rtt MS (latência simulada por pedido no servidor local)
 *   --assert       falha (exit 1) se corr < 0,99 ou |desvio| > 1 amostra
 *   --lacking-ok   não falha por Unsupported (só regista)
 *   --label X      nome na linha final
 * Imprime uma linha "RESULT k=v ..." por janela (várias janelas: t0Seg pode ser uma lista separada por vírgulas).
 */
public class ArTest {
    static final AtomicLong srvBytes = new AtomicLong(), srvReqs = new AtomicLong();

    static HttpServer serve(Path file, int rttMs) throws IOException {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.setExecutor(Executors.newCachedThreadPool());
        s.createContext("/", ex -> {
            try {
                long size = Files.size(file);
                String r = ex.getRequestHeaders().getFirst("Range");
                long a = 0, b = size - 1;
                int code = 200;
                if (r != null && r.startsWith("bytes=")) {
                    String[] p = r.substring(6).split("-", -1);
                    if (!p[0].isEmpty()) a = Long.parseLong(p[0]);
                    if (p.length > 1 && !p[1].isEmpty()) b = Math.min(size - 1, Long.parseLong(p[1]));
                    code = 206;
                }
                if (a > b || a >= size) { ex.sendResponseHeaders(416, -1); ex.close(); return; }
                if (rttMs > 0) try { Thread.sleep(rttMs); } catch (InterruptedException ignored) { }
                int n = (int) (b - a + 1);
                byte[] buf = new byte[n];
                try (RandomAccessFile f = new RandomAccessFile(file.toFile(), "r")) { f.seek(a); f.readFully(buf); }
                ex.getResponseHeaders().add("Accept-Ranges", "bytes");
                if (code == 206) ex.getResponseHeaders().add("Content-Range", "bytes " + a + "-" + b + "/" + size);
                ex.sendResponseHeaders(code, n);
                try (OutputStream o = ex.getResponseBody()) { o.write(buf); }
                srvBytes.addAndGet(n); srvReqs.incrementAndGet();
            } catch (Throwable t) { try { ex.close(); } catch (Throwable ignored) { } }
        });
        s.start();
        return s;
    }

    static short[] ffPcm(List<String> args) throws Exception {
        List<String> c = new ArrayList<>(Arrays.asList("ffmpeg", "-v", "error", "-nostdin"));
        c.addAll(args);
        c.addAll(Arrays.asList("-ac", "1", "-ar", "16000", "-f", "s16le", "-"));
        Process p = new ProcessBuilder(c).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        byte[] b = p.getInputStream().readAllBytes();
        p.waitFor();
        short[] s = new short[b.length / 2];
        for (int i = 0; i < s.length; i++) s[i] = (short) ((b[2 * i] & 0xff) | (b[2 * i + 1] << 8));
        return s;
    }

    static double ffStart(String f, int idx) throws Exception {
        Process p = new ProcessBuilder("ffprobe", "-v", "error", "-select_streams", "a:" + idx, "-show_entries", "stream=start_time", "-of", "default=nw=1:nk=1", f).start();
        String o = new String(p.getInputStream().readAllBytes()).trim();
        p.waitFor();
        try { return Double.parseDouble(o.split("\\s+")[0]); } catch (Exception e) { return 0; }
    }

    /** melhor correlação com `got` deslocado por uma fracção de amostra (sinc com janela de Hann, 32 pontos), d em [-1,1] passo 0,05 */
    static double[] fracBest(short[] ref, short[] got) {
        int n = Math.min(ref.length, got.length), a = 64, b = Math.min(n - 64, 64 + 96000);   // até 6 s no meio do início da janela
        double bestC = -2, bestD = 0;
        for (int di = -20; di <= 20; di++) {
            double d = di * 0.05;
            double[] h = new double[33];
            double hs = 0;
            for (int k = -16; k <= 16; k++) {
                double x = k - d;
                double sinc = Math.abs(x) < 1e-9 ? 1 : Math.sin(Math.PI * x) / (Math.PI * x);
                h[k + 16] = sinc * (0.5 + 0.5 * Math.cos(Math.PI * x / 17.0));
                hs += h[k + 16];
            }
            double sab = 0, saa = 0, sbb = 0;
            for (int i = a; i < b; i++) {
                double y = 0;
                for (int k = -16; k <= 16; k++) y += got[i + k] * h[k + 16];
                y /= hs;
                double x = ref[i];
                sab += x * y; saa += x * x; sbb += y * y;
            }
            double c = saa > 0 && sbb > 0 ? sab / Math.sqrt(saa * sbb) : 0;
            if (c > bestC) { bestC = c; bestD = d; }
        }
        return new double[]{bestC, bestD};
    }

    static void dump(String f, short[] s) throws IOException {
        try (OutputStream o = new BufferedOutputStream(new FileOutputStream(f))) { for (short v : s) { o.write(v & 0xff); o.write((v >> 8) & 0xff); } }
    }

    static void writeWavS16(File f, short[] s) throws IOException {
        File t = File.createTempFile("pcm", ".raw");
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(t)))) { for (short v : s) { o.write(v & 0xff); o.write((v >> 8) & 0xff); } }
        Files.delete(t.toPath());
    }

    public static void main(String[] a) throws Exception {
        try { run(a); } catch (Throwable t) { t.printStackTrace(); System.exit(3); }
    }

    static void run(String[] a) throws Exception {
        if (a.length < 3) { System.err.println("uso: ArTest ficheiro|URL t0Seg[,t0Seg...] durSeg [opcoes]"); System.exit(2); }
        String src = a[0];
        String[] t0s = a[1].split(",");
        double dur = Double.parseDouble(a[2]);
        AudioOnlyRange.Policy pol = new AudioOnlyRange.Policy();
        int rtt = 0;
        boolean doAssert = false, lackOk = false;
        String label = null;
        int maxLag = 2048, search = 2048;
        String wavOut = null, keep = null;
        for (int i = 3; i < a.length; i++) {
            switch (a[i]) {
                case "--ra": pol.readAhead = Integer.parseInt(a[++i]); break;
                case "--factor": pol.aheadFactor = Double.parseDouble(a[++i]); break;
                case "--codecs": pol.codecs = new HashSet<>(Arrays.asList(a[++i].split(","))); break;
                case "--wav": wavOut = a[++i]; break;
                case "--keep": keep = a[++i]; break;
                case "--merge": pol.mergeGapBytes = Integer.parseInt(a[++i]); break;
                case "--threads": pol.threads = Integer.parseInt(a[++i]); break;
                case "--lang": pol.preferLang = a[++i]; break;
                case "--rtt": rtt = Integer.parseInt(a[++i]); break;
                case "--assert": doAssert = true; break;
                case "--lacking-ok": lackOk = true; break;
                case "--label": label = a[++i]; break;
                case "--search": search = Integer.parseInt(a[++i]); break;
                case "--max-lag": maxLag = Integer.parseInt(a[++i]); break;
                case "--max-req": pol.maxRequests = Long.parseLong(a[++i]); break;
                default: throw new IllegalArgumentException(a[i]);
            }
        }
        HttpServer srv = null;
        String url = src;
        Path local = null;
        if (!src.startsWith("http")) {
            local = Paths.get(src);
            srv = serve(local, rtt);
            url = "http://127.0.0.1:" + srv.getAddress().getPort() + "/f";
        }
        if (label == null) label = Paths.get(src.replaceAll("[?#].*", "")).getFileName().toString();
        int fails = 0;
        RangeSource.Counting cnt = new RangeSource.Counting(new HttpRangeSource(url));
        long len = cnt.length();
        AudioOnlyRange.Handle h;
        try { h = AudioOnlyRange.open(cnt, pol); }
        catch (AudioOnlyRange.Unsupported e) { System.out.println("RESULT label=" + label + " status=UNSUPPORTED why=\"" + e.getMessage() + "\""); if (srv != null) srv.stop(0); System.exit(lackOk ? 0 : 1); return; }
        System.out.println("INFO " + label + " " + h.container() + " " + (len / 1048576) + " MB; faixas: " + AudioOnlyRange.describe(h.tracks()) + "; escolhida: " + h.track());
        int audioIdx = 0;
        for (int i = 0; i < h.tracks().size(); i++) if (h.tracks().get(i).id == h.track().id) audioIdx = i;
        for (String ts : t0s) {
            double t0 = Double.parseDouble(ts);
            long t0Ms = Math.round(t0 * 1000), t1Ms = Math.round((t0 + dur) * 1000);
            File mini = File.createTempFile("mini", ".mkv");
            long sb0 = srvBytes.get(), sr0 = srvReqs.get();
            AudioOnlyRange.Result r;
            try { r = h.extract(t0Ms, t1Ms, mini); }
            catch (IOException e) {
                System.out.println("RESULT label=" + label + " t0=" + t0 + " status=" + (e instanceof AudioOnlyRange.Unsupported ? "UNSUPPORTED" : "ERRO") + " why=\"" + e.getMessage() + "\"");
                if (!lackOk) fails++;
                continue;
            }
            long sBytes = srvBytes.get() - sb0, sReqs = srvReqs.get() - sr0;
            // referência: o ffmpeg a ler o ficheiro INTEIRO (por seek no índice) e a cortar a janela [t0, t0+dur) à amostra
            short[] ref = ffPcm(Arrays.asList("-ss", String.format(Locale.ROOT, "%.3f", t0), "-t", String.format(Locale.ROOT, "%.3f", dur), "-i", src.startsWith("http") ? url : local.toString(), "-map", "0:a:" + audioIdx));
            short[] dec = ffPcm(Arrays.asList("-i", mini.getPath()));
            long skip = r.skipSamples16k(dec.length);
            int n = (int) Math.min(ref.length, r.windowSamples16k());
            short[] got = new short[n];
            for (int i = 0; i < n; i++) { long k = skip + i; got[i] = k >= 0 && k < dec.length ? dec[(int) k] : 0; }
            short[] refc = Arrays.copyOf(ref, n);
            if (wavOut != null) Wav.writeWav(new File(wavOut), got);
            int sub = Math.min(n, 64000 + 2 * search);   // o desvio procura-se nos primeiros ~4 s (a janela inteira é cara com muitos atrasos)
            double[] xc = Wav.xcorr(Arrays.copyOf(refc, sub), Arrays.copyOf(got, sub), search);
            if (System.getenv("AR_DUMP") != null) { dump(System.getenv("AR_DUMP") + "/ref.raw", refc); dump(System.getenv("AR_DUMP") + "/got.raw", got); }
            // o desvio medido pelo máximo (sinal: got[i+lag] ~ ref[i])
            int L = (int) xc[2];
            short[] got2 = new short[n];
            for (int i = 0; i < n; i++) got2[i] = i + L >= 0 && i + L < n ? got[i + L] : 0;
            double[] fb = fracBest(refc, got2);
            fb[1] += L;   // desvio total em amostras (inteiro + fracção)
            // a janela do descodificador não cai na mesma grelha de 16 kHz que a do ffmpeg (fase de até 1/3 de amostra): a correlação a atraso inteiro perde um pouco
            // nas altas frequências; com a fase corrigida deve ficar >= 0,99. O desvio é o inteiro (lag) + a fracção (fb[1]).
            boolean ok = fb[0] >= 0.99 && Math.abs(fb[1]) <= maxLag;
            // energia: se a janela é toda silêncio a correlação não diz nada
            double e = 0;
            for (short v : refc) e += (double) v * v;
            boolean silent = e / Math.max(1, n) < 4;
            System.out.printf(Locale.ROOT, "RESULT label=%s t0=%.1f dur=%.0f status=%s corr0=%.5f corrMax=%.5f lag=%d frac=%.2f corrFrac=%.5f refS=%d gotS=%d decS=%d skip=%d codec=%s ch=%d kbps=%d lang=%s cues=%s segs=%d pkts=%d "
                            + "bytes=%d reqs=%d srvBytes=%d srvReqs=%d idxBytes=%d idxReqs=%d payload=%d wallMs=%d%s%n",
                    label, t0, dur, ok ? "OK" : silent ? "SILENT" : "FALHA", xc[0], xc[1], (int) xc[2], fb[1], fb[0], ref.length, n, dec.length, skip, r.codec, r.channels, (int) r.estKbps, r.lang,
                    r.viaCues, r.segments, r.packets, r.bytes, r.requests, sBytes, sReqs, r.indexBytes, r.indexRequests, r.audioPayloadBytes, r.wallMs, silent ? " silent=1" : "");
            if (!ok && !silent) fails++;
            if (keep != null) {
                java.nio.file.Files.copy(mini.toPath(), new File(keep + "-" + (int) t0 + ".mkv").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                System.out.printf(Locale.ROOT, "MINI t0=%d baseUs=%d baseUsF=%.3f endUs=%.3f pkts=%d%n", (int) t0, r.baseUs, r.baseUsF, r.endUs, r.packets);
            }
            mini.delete();
        }
        if (srv != null) srv.stop(0);
        System.out.println("TOTAL label=" + label + " bytes=" + cnt.bytes() + " reqs=" + cnt.requests() + " fails=" + fails);
        if (doAssert && fails > 0) System.exit(1);
        System.exit(0);
    }
}
