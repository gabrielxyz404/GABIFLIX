package io.github.gabrielxyz404.gabiflix;

import io.github.gabrielxyz404.gabiflix.audiosync.*;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.*;

/**
 * Bancada REAL de legendas (um filme): áudio real + legendas PT/eng reais; verdade pelo {@link Oracle}; o motor corre pelo CAMINHO DO PRODUTO na JVM
 * (SubtitleSync.parse/alignAll/rank + SubtitlePre -> AudioSyncSession.analyzeNear -> NearFlow.finish -> verificação a meio = Recheck, como AudioSyncAuto.startMid).
 * Nada de texto de legendas nas saídas: só tempos e números.
 *
 * Uso: Bancada DIR_DO_FILME RESULT.json TEMPOS.json   (DIR: meta.tsv, subs.tsv, addon.json[, addon_plain.json], pcm.raw[, vad.u8], silero_v5_16k.bin em SILERO_WEIGHTS)
 */
public final class Bancada {
    static final long WIN_MS = 90_000, NEAR_GAP_MS = 300_000, POS_MS = 10_000;
    static final int MIN_SPEECH_CUES = 40;
    static final long MIN_DURATION_MS = 8 * 60_000L;
    static final double RIGHT_MS = 350, RIGHT_FRAC = 0.90, CATASTROPHIC_MS = 1000;

    // ------------------------------------------------------------------------------------------------ contexto
    interface WinSource { Window get(long startMs, long lenMs); }

    static final class SubIn {
        int idx; String kind = "pt", lang = "", m = "", url = "", rel = "", file = "";
        int fps;
        String raw;               // texto decodificado (UTF-8)
        Cue[] cues = new Cue[0];
        Oracle.Out or;
        boolean inPool;
        int poolPos = -1;
    }

    static final class Ctx {
        String id = "", imdb = "", fname = "";
        long durMs, size;
        int fpsMilli;
        String hash = "";
        float[] vad100;
        WinSource win;
        List<SubIn> subs = new ArrayList<>();
        byte[] addon, addonPlain;
        Map<String, byte[]> files = new HashMap<>();   // url -> bytes
        long vadMsTotal;
        HashMap<Long, Window> winCache = new HashMap<>();   // variantes do arbitro: a mesma janela (inicio, duracao) so se processa uma vez por filme
        int refsUsed;
        int refsV5;
    }

    // ------------------------------------------------------------------------------------------------ JSON mínimo
    static final class J {
        final StringBuilder b = new StringBuilder();
        boolean first = true;
        J obj() { b.append('{'); first = true; return this; }
        J end() { b.append('}'); first = false; return this; }
        J arr() { b.append('['); first = true; return this; }
        J endArr() { b.append(']'); first = false; return this; }
        private void sep() { if (!first) b.append(','); first = false; }
        J k(String k) { sep(); b.append('"').append(esc(k)).append("\":"); first = true; return this; }
        J s(String k, String v) { k(k); b.append('"').append(esc(v)).append('"'); first = false; return this; }
        J n(String k, double v) { k(k); b.append(Double.isNaN(v) || Double.isInfinite(v) ? "null" : fmt(v)); first = false; return this; }
        J i(String k, long v) { k(k); b.append(v); first = false; return this; }
        J z(String k, boolean v) { k(k); b.append(v); first = false; return this; }
        J raw(String k, String v) { k(k); b.append(v); first = false; return this; }
        J item(String v) { sep(); b.append(v); first = false; return this; }
        static String fmt(double v) { return v == Math.rint(v) && Math.abs(v) < 1e12 ? Long.toString((long) v) : String.format(Locale.ROOT, "%.4f", v); }
        static String esc(String s) { return s.replace("\\", "\\\\").replace("\"", "'").replace("\n", " ").replace("\r", " ").replace("\t", " "); }
        @Override public String toString() { return b.toString(); }
    }

    // ------------------------------------------------------------------------------------------------ main (CI)
    public static void main(String[] a) throws Exception {
        Path dir = Paths.get(a[0]);
        Ctx ctx = new Ctx();
        for (String ln : Files.readAllLines(dir.resolve("meta.tsv"), StandardCharsets.UTF_8)) {
            String[] p = ln.split("\t", 2);
            if (p.length < 2) continue;
            switch (p[0]) {
                case "id": ctx.id = p[1]; break;
                case "imdb": ctx.imdb = p[1]; break;
                case "fname": ctx.fname = p[1]; break;
                case "dur_ms": ctx.durMs = Long.parseLong(p[1].trim()); break;
                case "size": ctx.size = Long.parseLong(p[1].trim()); break;
                case "fps_milli": ctx.fpsMilli = Integer.parseInt(p[1].trim()); break;
                case "hash": ctx.hash = p[1]; break;
                default: break;
            }
        }
        for (String ln : Files.readAllLines(dir.resolve("subs.tsv"), StandardCharsets.UTF_8)) {
            String[] p = ln.split("\t", -1);
            if (p.length < 7) continue;
            SubIn s = new SubIn();
            s.idx = Integer.parseInt(p[0]); s.kind = p[1]; s.lang = p[2]; s.m = p[3]; s.fps = Integer.parseInt(p[4].isEmpty() ? "0" : p[4]); s.url = p[5]; s.file = p[6];
            s.rel = p.length > 7 ? p[7] : "";
            Path f = dir.resolve(s.file);
            if (Files.exists(f)) ctx.files.put(s.url, Files.readAllBytes(f));
            ctx.subs.add(s);
        }
        ctx.addon = Files.exists(dir.resolve("addon.json")) ? Files.readAllBytes(dir.resolve("addon.json")) : null;
        ctx.addonPlain = Files.exists(dir.resolve("addon_plain.json")) ? Files.readAllBytes(dir.resolve("addon_plain.json")) : null;
        // áudio
        final short[] pcm = readPcm(dir.resolve("pcm.raw"));
        String wp = System.getenv("SILERO_WEIGHTS");
        byte[] weights = Files.readAllBytes(Paths.get(wp != null && !wp.isEmpty() ? wp : "android/app/src/main/assets/silero_v5_16k.bin"));
        int thr = Integer.parseInt(System.getenv().getOrDefault("VAD_THREADS", "4"));
        final JavaSileroVad vad = new JavaSileroVad(weights, thr, null);
        Path vf = dir.resolve("vad.u8");
        long t0 = System.nanoTime();
        if (Files.exists(vf)) {
            byte[] u = Files.readAllBytes(vf);
            ctx.vad100 = new float[u.length];
            for (int i = 0; i < u.length; i++) ctx.vad100[i] = (u[i] & 0xff) / 255f;
        } else {
            ctx.vad100 = vad.speechProb(pcm, pcm.length, 16000);
            byte[] u = new byte[ctx.vad100.length];
            for (int i = 0; i < u.length; i++) u[i] = (byte) Math.round(Math.min(1f, Math.max(0f, ctx.vad100[i])) * 255f);
            Files.write(vf, u);
        }
        Path v20 = dir.resolve("vad20.bin");
        if (!Files.exists(v20)) writeVad20(v20, pcm, ctx.vad100);
        System.out.printf(Locale.ROOT, "BANCADA %s: VAD do filme inteiro em %d s (%d min de áudio)%n", ctx.id, (System.nanoTime() - t0) / 1_000_000_000L, pcm.length / 16000 / 60);
        ctx.win = (st, ln) -> {
            long a0 = st * 16, n = ln * 16;
            if (a0 >= pcm.length) return null;
            int len = (int) Math.min(n, pcm.length - a0);
            if (len < 16000L * (ln / 1000) / 3) return null;      // como o app: janela curta demais
            short[] sl = Arrays.copyOfRange(pcm, (int) a0, (int) a0 + len);
            long v0 = System.nanoTime();
            float[] p = vad.speechProb(sl, sl.length, 16000);
            ctx.vadMsTotal += (System.nanoTime() - v0) / 1_000_000;
            return new Window(st, p);
        };
        String res = run(ctx, a.length > 2 ? a[2] : null);
        Files.write(Paths.get(a[1]), res.getBytes(StandardCharsets.UTF_8));
        vad.close();
    }

    /** ficheiro compacto para re-testar o motor offline: cabeçalho "FPV1" + n (int LE) + por quadro de 20 ms: prob. de fala (0..255) e energia RMS (0..255 = -80..0 dBFS) */
    static void writeVad20(Path f, short[] pcm, float[] v100) throws Exception {
        int n = pcm.length / 320;
        ByteBuffer bb = ByteBuffer.allocate(8 + 2 * n).order(ByteOrder.LITTLE_ENDIAN);
        bb.put((byte) 'F').put((byte) 'P').put((byte) 'V').put((byte) '1').putInt(n);
        for (int i = 0; i < n; i++) {
            double p = 0; int c = 0;
            for (int k = 0; k < 2; k++) { int j = i * 2 + k; if (j < v100.length) { p += v100[j]; c++; } }
            bb.put((byte) Math.round(Math.min(1.0, Math.max(0.0, c == 0 ? 0 : p / c)) * 255));
            double ss = 0;
            for (int k = 0; k < 320; k++) { double s = pcm[i * 320 + k] / 32768.0; ss += s * s; }
            double db = 10 * Math.log10(ss / 320 + 1e-12);
            bb.put((byte) Math.round(Math.min(1.0, Math.max(0.0, (db + 80) / 80)) * 255));
        }
        Files.write(f, bb.array());
    }

    static short[] readPcm(Path f) throws Exception {
        try (FileChannel ch = FileChannel.open(f, StandardOpenOption.READ)) {
            long n = ch.size() / 2;
            short[] out = new short[(int) n];
            ByteBuffer bb = ch.map(FileChannel.MapMode.READ_ONLY, 0, n * 2).order(ByteOrder.LITTLE_ENDIAN);
            bb.asShortBuffer().get(out);
            return out;
        }
    }

    // ------------------------------------------------------------------------------------------------ o filme
    static String run(Ctx ctx, String temposOut) throws Exception {
        long tAll = System.nanoTime();
        // 1) legendas e VERDADE
        Oracle oracle = new Oracle(ctx.vad100, ctx.durMs);
        long tOr = System.nanoTime();
        for (SubIn s : ctx.subs) {
            byte[] by = ctx.files.get(s.url);
            if (by == null) continue;
            try { s.raw = SubtitleText.decode(by); } catch (Throwable t) { s.raw = null; }
            if (s.raw == null) continue;
            s.cues = Cue.parseSrt(s.raw);
            s.or = oracle.analyze(s.cues);
            if (s.or.dbg != null && !s.or.dbg.isEmpty() && s.idx < 2) System.out.println("DIAG " + ctx.id + " #" + s.idx + " " + s.or.dbg);
            System.out.printf(Locale.ROOT, "ORACULO %s #%d %s %s falas=%d: %s %s %s%n", ctx.id, s.idx, s.kind, s.lang, s.cues.length, s.or.cls, s.or.modelStr(), s.or.why);
        }
        // uma legenda sem modelo, num filme em que OUTRA legenda mostrou que o áudio serve (>= 6 janelas explicadas), é de outra versão (e não "sem prova")
        int filmExpl = 0;
        for (SubIn s : ctx.subs) if (s.or != null) filmExpl = Math.max(filmExpl, s.or.nExpl);
        for (SubIn s : ctx.subs) if (s.or != null && s.or.cls.equals("sem_prova") && s.or.nInf >= 8 && filmExpl >= 6 && s.or.nExpl < 6) { s.or.cls = "outra_versao"; s.or.why = "sem modelo (" + s.or.nExpl + " janelas explicadas) e o áudio serve a outra legenda deste filme (" + filmExpl + ")"; }
        long oracleMs = (System.nanoTime() - tOr) / 1_000_000;
        // 2) validação cruzada do oráculo (legendas da mesma versão têm de dar o mesmo modelo)
        String coer = coherence(ctx);
        // 3) o caminho do produto
        List<SubtitleSync.Cand> pool = buildPool(ctx);
        final boolean soOraculo = "1".equals(System.getenv("SO_ORACULO"));   // TEST2: so a cache e o oraculo, NENHUM motor corre
        String escolhaPlayJson = null;
        try { if (!pool.isEmpty()) escolhaPlayJson = escolhaPlay(ctx, pool); } catch (Throwable t) { escolhaPlayJson = "{\"erro\":\"" + J.esc(String.valueOf(t)) + "\"}"; }
        Eng eng = pool.isEmpty() || soOraculo ? null : engine(ctx, pool);
        // 4) resultado
        J j = new J().obj();
        j.s("id", ctx.id).s("imdb", ctx.imdb).s("fname", ctx.fname).i("dur_ms", ctx.durMs).i("size", ctx.size).i("fps_milli", ctx.fpsMilli).s("hash", ctx.hash);
        j.i("oraculo_ms", oracleMs).i("janelas_oraculo", oracle.windows());
        boolean goodAny = false;
        for (SubIn s : ctx.subs) if (s.or != null && s.or.hasTruth()) goodAny = true;
        // perfil do filme: diálogo (falas por minuto da melhor legenda), cauda depois da última fala (genérico longo), variantes PT
        double fpm = 0, cauda = 0; int nPor = 0, nPob = 0;
        for (SubIn s : ctx.subs) {
            if (!s.kind.equals("pt")) continue;
            if (s.lang.equals("por") || s.lang.equals("pt-pt")) nPor++; else nPob++;
            if (s.or != null && s.or.hasTruth() && s.cues.length > 0) {
                double sp = 0; long last = 0;
                for (Cue c : s.cues) { if (c.speech) sp++; last = Math.max(last, c.endMs); }
                double f = sp / (ctx.durMs / 60000.0);
                if (f > fpm) { fpm = f; double mapped = s.or.map(last); cauda = Double.isNaN(mapped) ? 0 : (ctx.durMs - mapped) / 1000.0; }
            }
        }
        j.n("falas_por_min", fpm).n("cauda_s", cauda).i("n_por", nPor).i("n_pob", nPob);
        j.k("subs").arr();
        for (SubIn s : ctx.subs) {
            J o = new J().obj();
            o.s("rotulo", rotulo(s.or, goodAny)).i("idx", s.idx).s("kind", s.kind).s("lang", s.lang).s("m", s.m).i("fps", s.fps).z("baixada", s.raw != null).i("falas", s.cues.length).i("pool", s.poolPos);
            if (s.or != null) {
                long lastEnd = 0;
                for (Cue c : s.cues) lastEnd = Math.max(lastEnd, c.endMs);
                o.i("fim_ms", lastEnd);
                o.s("classe", s.or.cls).s("porque", s.or.why).i("janelas", s.or.nWin).i("janelas_pico", s.or.nInf).i("janelas_explicadas", s.or.nExpl).n("cobertura", s.or.cover)
                        .n("lead_med_ms", s.or.leadMed).i("lead_n", s.or.leadN).n("residuo_med_ms", s.or.medResMs).n("residuo_max_ms", s.or.maxResMs).n("abrange", s.or.spanFrac).i("trocos", s.or.nRuns);
                o.k("modelo").arr();
                for (Oracle.Run r : s.or.runs) o.item(new J().obj().i("t0", r.tLo).i("t1", r.tHi).n("a", r.a).n("off", r.off).i("janelas", r.nWin).s("dominio", Oracle.DOMAIN_NAME[r.h.k]).n("c1", r.h.c1).end().toString());
                o.endArr();
            }
            // erro do filme se a legenda fosse posta sem mexer (tal como o addon a dá)
            if (s.or != null && s.or.hasTruth()) {
                double[] st = errStats(s.cues, s.cues, s.or, x -> x, ctx.durMs);
                o.n("cru_frac", st[0]).n("cru_med_ms", st[1]).n("cru_max_ms", st[2]);
                double[] sd = soDeslocamento(s.cues, s.or, ctx.durMs);
                o.raw("so_desl", Eng.arr(sd));
            }
            o.end();
            j.item(o.toString());
        }
        j.endArr();
        j.s("coerencia", coer);
        // teto: há legenda boa nas PT (todas as descarregadas) / nas do pool?
        int goodAll = 0, goodPool = 0, nPt = 0, nPtPool = 0, goodAllRaw = 0;
        for (SubIn s : ctx.subs) {
            if (!s.kind.equals("pt")) continue;
            nPt++;
            if (s.inPool) nPtPool++;
            if (s.or != null && s.or.hasTruth()) { goodAll++; if (s.inPool) goodPool++; }
        }
        j.i("pt_n", nPt).i("pt_pool_n", nPtPool).i("pt_boas", goodAll).i("pt_boas_pool", goodPool);
        if (escolhaPlayJson != null) j.raw("escolha_play", escolhaPlayJson);
        if (eng != null) j.raw("motor", eng.toJson(ctx)); else j.raw("motor", "null");
        if (!pool.isEmpty() && !soOraculo) {
            Eng e5;
            try { e5 = engineV5(ctx, pool); } catch (Throwable t) { e5 = new Eng(); e5.kind = "ERROR"; e5.note = "v5: " + t; t.printStackTrace(); }
            j.raw("motor_v5", e5.toJson(ctx));
            // as variantes do arbitro sobre as MESMAS janelas (so no desenvolvimento: o teste fica fechado)
            boolean teste = (crc32(ctx.id) % 10) < 3;
            final boolean soTeste = "1".equals(System.getenv("SO_TESTE"));   // 8.a corrida: a prova final no TESTE (uma vez, so as variantes de variantesTeste())
            final boolean soTodos = "1".equals(System.getenv("SO_TODOS"));   // validacao cruzada: as variantes em TODOS os filmes
            if ((soTodos || (soTeste ? teste : !teste)) && !"0".equals(System.getenv("VARIANTES")) && !"ERROR".equals(e5.kind)) {
                J vj = new J().obj();
                for (Map.Entry<String, String[]> ve : (soTeste && !soTodos ? variantesTeste() : variantes()).entrySet()) {
                    try {
                        final String[] toks = ve.getValue();
                        Eng ev = engineV5(ctx, pool, (ab, ap) -> { for (String t : toks) aplicaVar(t, ab, ap); });
                        vj.raw(ve.getKey(), ev.toJsonVar());
                    } catch (Throwable t) { vj.raw(ve.getKey(), "{\"erro\":\"" + J.esc(String.valueOf(t)) + "\"}"); }
                }
                j.raw("variantes_v5", vj.end().toString());
                if (!"0".equals(System.getenv("SIMFALHAS"))) {
                    J sj = new J().obj();
                    Map<String, String[]> all = soTeste && !soTodos ? variantesTeste() : variantes();
                    for (String nome : all.keySet()) {
                        if (SIM_VARS != null && !SIM_VARS.contains(nome)) continue;
                        final String[] toks = all.get(nome);
                        StringBuilder arr = new StringBuilder("[");
                        for (int sd = -1; sd < 5; sd++) {
                            failSeed = sd;
                            try {
                                Eng ev = engineV5(ctx, pool, (ab, ap) -> { for (String t : toks) aplicaVar(t, ab, ap); });
                                arr.append(sd > -1 ? "," : "").append("{\"sd\":").append(sd).append(",\"kind\":\"").append(ev.kind).append("\",\"estado\":\"").append(ev.v5Estado).append("\",\"escolhida\":").append(ev.chosenIdx).append(",\"off\":").append(J.fmt(ev.offMs)).append(",\"scale\":").append(J.fmt(ev.scale)).append(",\"falhas\":").append(ev.simFails).append(",\"janelas\":").append(ev.windows).append("}");
                            } catch (Throwable t) { arr.append(sd > -1 ? "," : "").append("{\"sd\":").append(sd).append(",\"erro\":1}"); }
                            finally { failSeed = -1; }
                        }
                        sj.raw(nome, arr.append("]").toString());
                    }
                    j.raw("sim_falhas", sj.end().toString());
                }
            }
        } else j.raw("motor_v5", "null");
        j.i("total_ms", (System.nanoTime() - tAll) / 1_000_000);
        j.end();
        if (temposOut != null) Files.write(Paths.get(temposOut), tempos(ctx).getBytes(StandardCharsets.UTF_8));
        return j.toString();
    }

    /** só tempos (início/fim de cada fala) de cada legenda: sem texto */
    static String tempos(Ctx ctx) {
        J j = new J().obj();
        j.s("id", ctx.id);
        j.k("subs").arr();
        for (SubIn s : ctx.subs) {
            if (s.raw == null) continue;
            StringBuilder b = new StringBuilder();
            for (Cue c : s.cues) b.append(c.startMs).append(',').append(c.endMs).append(c.speech ? "" : "n").append(';');
            j.item(new J().obj().i("idx", s.idx).s("lang", s.lang).s("kind", s.kind).s("t", b.toString()).end().toString());
        }
        j.endArr().end();
        return j.toString();
    }

    // ------------------------------------------------------------------------------------------------ avaliação do erro
    interface Map1 { double f(double procMs); }

    /** {fração com erro < 300 ms, mediana, máx, p95, n avaliadas, n incertas}; legenda "processada" (a do produto depois de alignAll/escala) e "crua" têm as mesmas falas, por índice */
    /**
     * SO_DESLOCAMENTO (so bancada): o melhor UM unico (escala de fps conhecida, deslocamento) para a legenda inteira, escolhido contra a verdade do oraculo: {fracao das falas avaliadas em [-900,+500],
     * indice da escala (Oracle.DOMAIN), deslocamento (ms), n, fracao so com escala 1, deslocamento da escala 1}. Se a fracao >= 0,8, "bastava ajustar a mao um deslocamento".
     */
    static double[] soDeslocamento(Cue[] cues, Oracle.Out or, long durMs) {
        double[] none = {Double.NaN, -1, Double.NaN, 0, Double.NaN, Double.NaN};
        if (or == null || !or.hasTruth()) return none;
        double[] st = new double[cues.length], tt = new double[cues.length];
        int n = 0;
        for (Cue c : cues) {
            if (!c.speech || or.uncertain(c.startMs)) continue;
            double t = or.map(c.startMs);
            if (Double.isNaN(t) || t < 0 || t > durMs - 1000) continue;
            st[n] = c.startMs; tt[n] = t; n++;
        }
        if (n < 30) return none;
        double best = -1, bestOff = 0; int bestK = -1; double f1 = Double.NaN, o1 = Double.NaN;
        for (int k = 0; k < Oracle.DOMAIN.length; k++) {
            double a = Oracle.DOMAIN[k];
            double[] x = new double[n];
            for (int i = 0; i < n; i++) x[i] = a * st[i] - tt[i];
            Arrays.sort(x);
            int bi = 0, bc = 0, j = 0;
            for (int i = 0; i < n; i++) {
                while (x[i] - x[j] > PERC_HI - PERC_LO) j++;
                if (i - j + 1 > bc) { bc = i - j + 1; bi = j; }
            }
            // deslocamento d (somado a legenda) que poe a janela [x[bi], x[bi+bc-1]] no meio de [-900,+500]
            double lo = x[bi], hi = x[bi + bc - 1];
            double d = ((PERC_LO + PERC_HI) / 2) - (lo + hi) / 2;
            double fr = bc / (double) n;
            if (k == 0) { f1 = fr; o1 = d; }
            if (fr > best + 1e-9) { best = fr; bestK = k; bestOff = d; }
        }
        return new double[]{best, bestK, bestOff, n, f1, o1};
    }

    static double[] errStats(Cue[] raw, Cue[] proc, Oracle.Out or, Map1 m, long durMs) {
        if (or == null || !or.hasTruth() || raw.length != proc.length) return new double[]{Double.NaN, Double.NaN, Double.NaN, Double.NaN, 0, 0};
        ArrayList<Double> e = new ArrayList<>();
        int unc = 0, ok = 0;
        for (int i = 0; i < raw.length; i++) {
            if (!raw[i].speech) continue;
            if (or.uncertain(raw[i].startMs)) { unc++; continue; }
            double t = or.map(raw[i].startMs);
            if (Double.isNaN(t) || t < 0 || t > durMs - 1000) continue;
            double err = Math.abs(m.f(proc[i].startMs) - t);
            e.add(err);
            if (err < RIGHT_MS) ok++;
        }
        if (e.size() < 30) return new double[]{Double.NaN, Double.NaN, Double.NaN, Double.NaN, e.size(), unc};
        Collections.sort(e);
        return new double[]{ok / (double) e.size(), e.get(e.size() / 2), e.get(e.size() - 1), e.get((int) Math.min(e.size() - 1, Math.floor(e.size() * 0.95))), e.size(), unc};
    }

    /** erro COM SINAL (legenda levada ao vídeo - verdade) das falas avaliadas: {p10, p50, p90, n}; para ver se um deslocamento global resolvia */
    static double[] signedStats(Cue[] raw, Cue[] proc, Oracle.Out or, Map1 m, long durMs) {
        if (or == null || !or.hasTruth() || raw.length != proc.length) return new double[]{Double.NaN, Double.NaN, Double.NaN, 0, Double.NaN};
        ArrayList<Double> e = new ArrayList<>();
        for (int i = 0; i < raw.length; i++) {
            if (!raw[i].speech || or.uncertain(raw[i].startMs)) continue;
            double t = or.map(raw[i].startMs);
            if (Double.isNaN(t) || t < 0 || t > durMs - 1000) continue;
            e.add(m.f(proc[i].startMs) - t);
        }
        if (e.size() < 30) return new double[]{Double.NaN, Double.NaN, Double.NaN, e.size(), Double.NaN};
        Collections.sort(e);
        int inR = 0;
        for (double x : e) if (x >= PERC_LO && x <= PERC_HI) inR++;
        return new double[]{e.get((int) (e.size() * 0.10)), e.get(e.size() / 2), e.get((int) Math.min(e.size() - 1, e.size() * 0.90)), e.size(), inR / (double) e.size()};
    }

    /** fração das falas (filme INTEIRO) cujo início, depois de m, cai em [-900,+500] ms de um início de fala do VAD (p>0,5 com 25 quadros anteriores <=0,5); {fração, n, controlo +20 s, controlo -45 s}; independe do oráculo */
    static double[] vadFrac(Cue[] raw, Cue[] proc, Map1 m, Ctx ctx) {
        if (raw.length != proc.length || ctx.vad100 == null) return new double[]{Double.NaN, 0, Double.NaN, Double.NaN};
        float[] p = ctx.vad100;
        ArrayList<Integer> on = new ArrayList<>();
        int quiet = 25;
        for (int i = 0; i < p.length; i++) {
            if (p[i] > 0.5f) { if (quiet >= 25) on.add(i * 10); quiet = 0; } else quiet++;
        }
        int[] sh = {0, 20000, -45000};
        int[] in = new int[3]; int n = 0;
        for (int i = 0; i < raw.length; i++) {
            if (!raw[i].speech) continue;
            n++;
            double t0 = m.f(proc[i].startMs);
            for (int q = 0; q < 3; q++) {
                double t = t0 + sh[q];
                int lo = 0, hi = on.size();
                while (lo < hi) { int mid = (lo + hi) >>> 1; if (on.get(mid) < t) lo = mid + 1; else hi = mid; }
                double bd = 1e18, be = 0;
                for (int c = Math.max(0, lo - 1); c <= Math.min(on.size() - 1, lo); c++) { double e = t - on.get(c); if (Math.abs(e) < bd) { bd = Math.abs(e); be = e; } }
                if (bd < 1e17 && be >= PERC_LO && be <= PERC_HI) in[q]++;
            }
        }
        if (n < 30) return new double[]{Double.NaN, n, Double.NaN, Double.NaN};
        return new double[]{in[0] / (double) n, n, in[1] / (double) n, in[2] / (double) n};
    }

    /** critério PERCEPTUAL (assimétrico: cedo é tolerável, tarde não; relativo à verdade VAD): certa se o p50 do erro com sinal está em [-600, +300] ms e >= 80 % das falas avaliadas em [-900, +500]; só na bancada, nunca no motor */
    static final double PERC_LO = -900, PERC_HI = 500, P50_LO = -600, P50_HI = 300, PERC_FRAC = 0.80;
    static int rightPerc(double[] s, String cls) {
        if ("outra_versao".equals(cls)) return 0;
        if (s == null || Double.isNaN(s[1]) || Double.isNaN(s[4])) return -1;
        return s[1] >= P50_LO && s[1] <= P50_HI && s[4] >= PERC_FRAC ? 1 : 0;
    }

    /** 1 = certa (erro < 300 ms em >= 90 %), 0 = errada, -1 = indeterminado (sem verdade) */
    static int right(SubIn s, double[] st) {
        if (s == null || s.or == null) return -1;
        if (s.or.cls.equals("outra_versao")) return 0;
        if (!s.or.hasTruth() || Double.isNaN(st[0])) return -1;
        return st[0] >= RIGHT_FRAC ? 1 : 0;
    }

    // ------------------------------------------------------------------------------------------------ validação cruzada do oráculo
    /**
     * Duas legendas da MESMA versão têm de dar o mesmo modelo: o tempo de uma legenda B que o oráculo leva ao vídeo tem de coincidir com o que o oráculo de A dá para o tempo de A que
     * o alinhamento por TEXTO/TEMPOS (SubtitleAlign, sem áudio nenhum) diz ser o mesmo instante. Só pares em que o alinhamento por tempos é aceite e o oráculo tem verdade nas duas.
     */
    static String coherence(Ctx ctx) {
        int pairs = 0, agree = 0, ptpt = 0, ptptAgree = 0, pteng = 0, ptengAgree = 0;
        ArrayList<Double> meds = new ArrayList<>();
        StringBuilder det = new StringBuilder();
        List<SubIn> ok = new ArrayList<>();
        for (SubIn s : ctx.subs) if (s.or != null && s.or.hasTruth() && s.raw != null) ok.add(s);
        long[][] starts = new long[ok.size()][];
        for (int i = 0; i < ok.size(); i++) starts[i] = SubtitleAlign.alignStarts(ok.get(i).raw);
        for (int i = 0; i < ok.size(); i++) {
            for (int k = 0; k < ok.size(); k++) {
                if (i == k || starts[i].length < 40 || starts[k].length < 40) continue;
                if (ok.get(i).idx > ok.get(k).idx) continue;
                SubtitleAlign.Fit f = SubtitleAlign.align(starts[i], starts[k]);   // k -> i (tempo de k leva ao de i)
                if (!f.ok()) continue;
                ArrayList<Double> d = new ArrayList<>();
                for (long b : starts[k]) {
                    if (ok.get(k).or.uncertain(b)) continue;
                    long ai = f.map(b);
                    if (ok.get(i).or.uncertain(ai)) continue;
                    double tb = ok.get(k).or.map(b), ta = ok.get(i).or.map(ai);
                    if (Double.isNaN(tb) || Double.isNaN(ta) || tb < 0 || tb > ctx.durMs) continue;
                    d.add(Math.abs(tb - ta));
                }
                if (d.size() < 30) continue;
                Collections.sort(d);
                double med = d.get(d.size() / 2);
                int near = 0;
                for (double x : d) if (x < 500) near++;
                boolean agr = near / (double) d.size() >= 0.8;
                pairs++; if (agr) agree++;
                boolean eng = !ok.get(i).kind.equals("pt") || !ok.get(k).kind.equals("pt");
                if (eng) { pteng++; if (agr) ptengAgree++; } else { ptpt++; if (agr) ptptAgree++; }
                meds.add(med);
            }
        }
        Collections.sort(meds);
        return String.format(Locale.ROOT, "pares=%d concordam=%d (PT-PT %d/%d, PT-eng %d/%d) mediana_das_medianas=%.0fms", pairs, agree, ptptAgree, ptpt, ptengAgree, pteng, meds.isEmpty() ? 0 : meds.get(meds.size() / 2));
    }

    // ------------------------------------------------------------------------------------------------ o pool como o player o monta
    static List<SubtitleSync.Cand> buildPool(Ctx ctx) throws Exception {
        List<SubtitleSync.Cand> ok = new ArrayList<>();
        if (ctx.addon == null && ctx.addonPlain == null) return ok;
        SubtitleSync.SearchResult sr = ctx.addon != null ? SubtitleSync.parse(ctx.addon, ctx.fname) : SubtitleSync.parse(ctx.addonPlain, ctx.fname);
        if (sr.pt.isEmpty() && ctx.addonPlain != null && ctx.addon != null) {
            SubtitleSync.SearchResult plain = SubtitleSync.parse(ctx.addonPlain, ctx.fname);
            sr.pt.addAll(plain.pt);
            if (sr.refs.isEmpty()) { sr.refs.addAll(plain.refs); sr.refsAssumed = plain.refsAssumed; }
            if (!sr.ok) sr.ok = plain.ok;
        }
        ArrayList<SubtitleSync.Found> merged = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        for (SubtitleSync.Found f : sr.pt) if (seen.add(f.url)) merged.add(f);
        while (merged.size() > SubtitlePre.MAX_PT) merged.remove(merged.size() - 1);
        File tmp = Files.createTempDirectory("bancada-legendas").toFile();
        for (int n = 0; n < merged.size(); n++) {
            SubtitleSync.Found fo = merged.get(n);
            byte[] by = ctx.files.get(fo.url);
            if (by == null) continue;
            String text;
            try { text = SubtitleText.decode(by); } catch (Throwable t) { continue; }
            if (text == null || !SubtitleText.looksPortuguese(text)) continue;
            File out = new File(tmp, (n + 1) + ".srt");
            Files.write(out.toPath(), text.getBytes(StandardCharsets.UTF_8));
            SubtitleSync.Cand c = new SubtitleSync.Cand();
            c.url = fo.url; c.file = out; c.text = text; c.lastMs = SubtitleText.lastCueEnd(text); c.rank = n; c.hashMatch = fo.hashMatch; c.rel = fo.rel; c.lang = fo.lang;
            c.fpsMilli = fo.fpsMilli; c.rawText = text; c.ptVariant = PtVariant.detect(fo.lang, text);
            ok.add(c);
        }
        ArrayList<long[]> refStarts = new ArrayList<>();
        if (!sr.refsAssumed) for (SubtitleSync.Found rf : sr.refs) {
            byte[] by = ctx.files.get(rf.url);
            if (by == null) continue;
            try { long[] st = SubtitleAlign.alignStarts(SubtitleText.decode(by)); if (st != null && st.length >= 20) refStarts.add(st); } catch (Throwable ignored) {}
        }
        StringBuilder lg = new StringBuilder();
        SubtitleSync.alignAll(ok, refStarts, lg);
        for (SubtitleSync.Cand c : ok) c.refEmb = false;
        if (ctx.durMs >= SourceVersion.MIN_REAL_MS) SubtitleSync.prepareByDuration(ok, ctx.durMs, ctx.fname, new StringBuilder());
        List<SubtitleSync.Cand> ranked = SubtitleSync.rank(ok, ctx.durMs, ctx.fname, new StringBuilder());
        ctx.refsUsed = refStarts.size();
        for (int i = 0; i < ranked.size(); i++) {
            SubIn s = subByUrl(ctx, ranked.get(i).url);
            if (s != null) { s.inPool = true; s.poolPos = i; }
        }
        return ranked;
    }

    /** os enderecos das referencias que o produto entrega ao consenso (por ordem): as do hash (refs) e as so para o consenso (consRefs; com o addon sem campo m, as de palpite tambem) */
    static List<String> productRefUrls(Ctx ctx) {
        ArrayList<String> out = new ArrayList<>();
        if (ctx.addon == null && ctx.addonPlain == null) return out;
        SubtitleSync.SearchResult sr = ctx.addon != null ? SubtitleSync.parse(ctx.addon, ctx.fname) : SubtitleSync.parse(ctx.addonPlain, ctx.fname);
        if (sr.pt.isEmpty() && ctx.addonPlain != null && ctx.addon != null) {
            SubtitleSync.SearchResult plain = SubtitleSync.parse(ctx.addonPlain, ctx.fname);
            if (sr.refs.isEmpty()) { sr.refs.addAll(plain.refs); sr.refsAssumed = plain.refsAssumed; }
            if (sr.consRefs.isEmpty()) sr.consRefs.addAll(plain.consRefs);
        }
        HashSet<String> seen = new HashSet<>();
        int hashRefs = sr.refsAssumed ? 0 : sr.refs.size();
        if (!sr.refsAssumed) for (SubtitleSync.Found f : sr.refs) if (seen.add(f.url)) out.add(f.url);
        ArrayList<SubtitleSync.Found> cons = new ArrayList<>();
        if (sr.refsAssumed) cons.addAll(sr.refs);
        cons.addAll(sr.consRefs);
        for (SubtitleSync.Found f : cons) if (hashRefs + (out.size() - hashRefs) < 3 && seen.add(f.url)) out.add(f.url);
        return out;
    }

    static SubIn subByUrl(Ctx ctx, String url) {
        for (SubIn s : ctx.subs) if (s.url.equals(url)) return s;
        return null;
    }

    // ------------------------------------------------------------------------------------------------ o motor (caminho do produto)
    static final class Eng {
        String kind = "ERROR", note = "", reason = "";
        int activeIdx = 0, chosenIdx = 0;
        double scale = 1, offMs; int targetDelay; Segment[] pieces;
        boolean suspect, confirmed, demoted; int tried, triedOf, confirmWins;
        int simFails;
        int windows, earlyWins; long audioMs, bytes, vadMs, solveMs, totalMs, v5CpuMs;
        boolean alt, skipFar;
        // etapa 1 (o resultado do alinhador da ativa, antes do fluxo)
        boolean r1Accepted; String r1Reason = ""; double r1Z; int r1Wins;
        // meio do filme
        String midDecision = "não correu"; int midWindows; boolean midApplied; double midNewOff; long midFromSub = Long.MAX_VALUE, midMs;
        // erros
        double[] e0, e1, e2; int right0 = -1, right1 = -1, right2 = -1;
        String cls = "", cls2 = "";
        SubIn active, chosen;
        boolean activeIsHash;
        boolean changed, catastrophic;
        // v5: estado do árbitro, melhor/segunda hipótese, regiões, janelas curtas extra, grupos, bytes das extra
        double[] s0, s1, vf0, vf1, hip, h1; int onN = -1; double onMed = Double.NaN, onCorr = Double.NaN; boolean onEv;
        double fine = Double.NaN; String v5Why = ""; String v5Diag = "", v5Membros = "", v5Pool = ""; String v5Estado = "", v5Melhor = "", v5Segunda = ""; double v5Margem = Double.NaN; int v5Regioes, v5Extra, v5Grupos; long v5ExtraBytes;

        String toJson(Ctx ctx) {
            J j = new J().obj();
            j.s("kind", kind).s("nota", note).s("razao", reason).i("pool_ativa", activeIdx).i("pool_escolhida", chosenIdx).z("alt", alt).z("suspeita", suspect).z("confirmada", confirmed).z("rebaixada", demoted)
                    .i("testadas", tried).i("testadas_de", triedOf).i("janelas_confirm", confirmWins).z("skipFar", skipFar);
            j.n("escala", scale).n("deslocamento_ms", offMs).i("atraso", targetDelay).i("trocos", pieces == null ? 0 : pieces.length);
            j.z("etapa1_aceite", r1Accepted).s("etapa1_razao", r1Reason).n("etapa1_z", r1Z).i("etapa1_janelas_ok", r1Wins);
            j.i("janelas", windows).i("early_janelas", earlyWins).i("audio_s", audioMs / 1000).i("bytes_est", bytes).i("vad_ms", vadMs).i("resolve_ms", solveMs).i("total_ms", totalMs).i("cpu_ms", v5CpuMs);
            j.s("meio", midDecision).i("meio_janelas", midWindows).z("meio_aplicada", midApplied).n("meio_off", midNewOff).i("meio_ms", midMs);
            j.i("certa0", right0).i("certa1", right1).i("certa2", right2);
            j.raw("err0", arr(e0)).raw("err1", arr(e1)).raw("err2", arr(e2));
            j.s("classe", cls).s("classe_meio", cls2);
            j.raw("serr0", arr(s0)).raw("serr1", arr(s1));
            if (hip != null) j.raw("v5_hip", arr(hip));
            if (h1 != null) j.raw("v5_h1", arr(h1));
            if (vf0 != null) j.raw("vad_frac0", arr(vf0));
            if (vf1 != null) j.raw("vad_frac1", arr(vf1));
            j.i("certaN0", rightPerc(s0, active == null || active.or == null ? "" : active.or.cls)).i("certaN1", rightPerc(s1, chosen == null || chosen.or == null ? "" : chosen.or.cls));
            if (onN >= 0) j.i("on_n", onN).n("on_med", onMed).n("on_corr", onCorr).z("on_ev", onEv);
            if (!v5Estado.isEmpty()) j.i("v5_refs", ctx.refsV5).s("v5_estado", v5Estado).s("v5_melhor", v5Melhor).s("v5_why", v5Why).s("v5_segunda", v5Segunda).n("v5_margem", v5Margem).i("v5_regioes", v5Regioes).i("v5_extra", v5Extra).i("v5_grupos", v5Grupos).i("v5_extra_bytes", v5ExtraBytes).s("v5_diag", v5Diag).s("v5_membros", v5Membros).s("v5_pool", v5Pool);
            j.i("ativa_idx", active == null ? -1 : active.idx).i("escolhida_idx", chosen == null ? -1 : chosen.idx).s("ativa_classe", active == null || active.or == null ? "?" : active.or.cls)
                    .s("escolhida_classe", chosen == null || chosen.or == null ? "?" : chosen.or.cls).z("ativa_hash", activeIsHash).z("alterada", changed).z("catastrofe", catastrophic);
            return j.end().toString();
        }
        /** compacto, para as variantes do arbitro (so o necessario para contar certas, erros novos e a regra que decidiu) */
        String toJsonVar() {
            J j = new J().obj();
            j.s("kind", kind).s("v5_estado", v5Estado).n("v5_margem", v5Margem).s("v5_melhor", v5Melhor).s("why", v5Why).s("nota", note.length() > 500 ? note.substring(0, 500) : note);
            j.i("certaN0", rightPerc(s0, active == null || active.or == null ? "" : active.or.cls)).i("certaN1", rightPerc(s1, chosen == null || chosen.or == null ? "" : chosen.or.cls));
            j.raw("serr1", arr(s1)).s("classe", cls).z("alterada", changed).z("catastrofe", catastrophic).z("alt", alt);
            j.s("diag", v5Diag.length() > 700 ? v5Diag.substring(0, 700) : v5Diag).s("v5_segunda", v5Segunda);
            j.s("membros", v5Membros.length() > 600 ? v5Membros.substring(0, 600) : v5Membros).i("janelas", windows).i("v5_extra", v5Extra).i("v5_regioes", v5Regioes).i("escolhida_idx", chosen == null ? -1 : chosen.idx).s("escolhida_classe", chosen == null || chosen.or == null ? "?" : chosen.or.cls);
            j.n("escala", scale).n("deslocamento_ms", offMs).n("fino_ms", fine).i("on_n", onN).n("on_corr", onCorr);
            j.i("audio_s", audioMs / 1000).i("bytes_est", bytes).i("cpu_ms", v5CpuMs);
            j.z("snapk", note.contains("snapK:"));
            return j.end().toString();
        }
        static String arr(double[] a) {
            if (a == null) return "null";
            StringBuilder b = new StringBuilder("[");
            for (int i = 0; i < a.length; i++) b.append(i > 0 ? "," : "").append(Double.isNaN(a[i]) ? "null" : J.fmt(a[i]));
            return b.append(']').toString();
        }
    }

    /** a janela em cache + o contador (como o NearPipe/cachePut do AudioSyncCore: no máximo 24, nunca duas vezes a mesma) */
    static final class Heard {
        final ArrayList<Window> list = new ArrayList<>();
        long vadMs; final Ctx ctx;
        Heard(Ctx c) { ctx = c; }
        Window get(long st, long ln) {
            for (Window w : list) if (w.startMs == st && w.durationMs() == ln) return w;
            long key = st * 1_000_003L + ln;
            Window w = ctx.winCache.get(key);
            if (w == null) {
                long v0 = ctx.vadMsTotal;
                w = ctx.win.get(st, ln);
                vadMs += ctx.vadMsTotal - v0;
                if (w != null) ctx.winCache.put(key, w);
            }
            if (w != null && list.size() < 24) list.add(w);
            return w;
        }
        Window[] all() { return list.toArray(new Window[0]); }
    }

    /** rótulo do par (filme, legenda): mesma montagem sem correção / offset / escala / deriva / cortes; montagem diferente; sem correspondência */
    static String rotulo(Oracle.Out or, boolean filmHasGood) {
        if (or == null) return "sem_correspondencia";
        if (or.cls.equals("bate")) {
            Oracle.Run r = or.runs.get(0);
            double a = r.a;
            boolean known = false;
            for (double k : Oracle.DOMAIN) if (Math.abs(a - k) < 0.0007) known = true;
            if (Math.abs(a - 1.0) < 0.0007) return Math.abs(r.off) < RIGHT_MS ? "mesma_montagem_certa" : "offset";
            return known ? "escala" : (Math.abs(a - 1.0) < 0.012 ? "deriva" : "escala");
        }
        if (or.cls.equals("bate_trocos")) return "cortes";
        if (or.cls.equals("parcial")) return "montagem_diferente";
        return filmHasGood ? "montagem_diferente" : "sem_correspondencia";
    }

    static int countSpeech(Cue[] cues) { int n = 0; for (Cue c : cues) if (c.speech) n++; return n; }

    /**
     * ESCOLHA AO PLAY (sem audio): a ordem explicita 1) PT embutida (nao medivel na bancada: sem contentor), 2) PT que casa com o hash, 3) PT alinhada por texto/tempos a uma referencia que bate com o ficheiro
     * (so com referencias reais, nao assumidas), 4) PT do maior grupo do consenso, 5) a ordem atual (pool[0]). Por candidato: certa no 1.o fotograma (criterio perceptual, tal como o produto a mostra, ja alinhada).
     * Devolve o JSON com o candidato de cada passo e se estaria certa (1), errada (0) ou sem verdade (-1); -2 = o passo nao se aplica.
     */
    static String escolhaPlay(Ctx ctx, List<SubtitleSync.Cand> pool) {
        int n = pool.size();
        int[] rt = new int[n];
        for (int i = 0; i < n; i++) {
            SubtitleSync.Cand c = pool.get(i);
            SubIn s = subByUrl(ctx, c.url);
            if (s == null || s.or == null || s.cues == null || s.cues.length == 0) { rt[i] = -1; continue; }
            double[] st = signedStats(s.cues, Cue.parseSrt(c.text), s.or, x -> x, ctx.durMs);
            rt[i] = rightPerc(st, s.or.cls);
        }
        int p2 = -1, p3 = -1, p4 = -1, maxG = 1;
        for (int i = 0; i < n; i++) if (pool.get(i).hashMatch) { p2 = i; break; }
        if (ctx.refsUsed > 0) for (int i = 0; i < n; i++) if (pool.get(i).aligned) { p3 = i; break; }
        for (int i = 0; i < n; i++) maxG = Math.max(maxG, pool.get(i).groupSize);
        if (maxG >= 2) for (int i = 0; i < n; i++) if (pool.get(i).groupSize == maxG) { p4 = i; break; }
        int casc = p2 >= 0 ? p2 : p3 >= 0 ? p3 : p4 >= 0 ? p4 : 0;
        int passo = p2 >= 0 ? 2 : p3 >= 0 ? 3 : p4 >= 0 ? 4 : 5;
        boolean haBoa = false;
        for (int r : rt) if (r == 1) haBoa = true;
        J j = new J().obj();
        j.i("n", n).i("refs", ctx.refsUsed).z("ha_boa", haBoa);
        j.i("p2", p2).i("r2", p2 < 0 ? -2 : rt[p2]).i("p3", p3).i("r3", p3 < 0 ? -2 : rt[p3]).i("p4", p4).i("r4", p4 < 0 ? -2 : rt[p4]);
        j.i("p5", 0).i("r5", rt[0]).i("casc", casc).i("rc", rt[casc]).i("passo", passo);
        j.k("cands").arr();
        for (int i = 0; i < n; i++) { SubtitleSync.Cand c = pool.get(i); j.item("[" + (c.hashMatch ? 1 : 0) + "," + (c.aligned ? 1 : 0) + "," + c.groupSize + "," + rt[i] + "]"); }
        j.endArr();
        return j.end().toString();
    }

    static Eng engine(Ctx ctx, List<SubtitleSync.Cand> pool) throws Exception {
        long tEng = System.nanoTime();
        Eng E = new Eng();
        SubtitleSync.Cand active = pool.get(0);
        E.activeIdx = 0; E.chosenIdx = 0;
        E.active = subByUrl(ctx, active.url); E.chosen = E.active;
        E.activeIsHash = active.hashMatch;
        Cue[] cues = Cue.parseSrt(active.text);
        // o que o produto vê no 1.º fotograma: a ativa tal como ficou depois de alignAll/escala de fps
        E.e0 = errStats(E.active == null ? new Cue[0] : E.active.cues, cues, E.active == null ? null : E.active.or, x -> x, ctx.durMs);
        E.right0 = right(E.active, E.e0);
        if (countSpeech(cues) < MIN_SPEECH_CUES) { E.kind = "REFUSED"; E.note = "poucas falas na legenda"; E.right1 = E.right0; E.right2 = E.right0; E.e1 = E.e0; E.e2 = E.e0; classify(E); return E; }
        if (ctx.durMs < MIN_DURATION_MS) { E.kind = "SKIPPED"; E.note = "vídeo curto"; E.right1 = E.right0; E.right2 = E.right0; E.e1 = E.e0; E.e2 = E.e0; classify(E); return E; }
        final AudioAligner.Params P = new AudioAligner.Params();
        P.posMs = POS_MS;
        int nAligned = 0;
        boolean anyRefEmb = false;
        for (SubtitleSync.Cand c : pool) { if (c.refEmb) anyRefEmb = true; if (c.aligned) nAligned++; }
        boolean skipFar = PathPolicy.skipFarWindows(anyRefEmb, active.refEmb && active.aligned, nAligned);
        E.skipFar = skipFar;
        P.farWindows = !skipFar;
        ArrayList<CandidateScan.Cand> others = new ArrayList<>();
        for (int i = 0; i < pool.size(); i++) {
            SubtitleSync.Cand c = pool.get(i);
            if (c == null || c.text == null || c == active) continue;
            Cue[] cc;
            try { cc = Cue.parseSrt(c.text); } catch (Throwable t) { continue; }
            int var = c.ptVariant >= 0 ? c.ptVariant : PtVariant.detect(c.lang, c.text);
            others.add(new CandidateScan.Cand(i, cc, var, i));
        }
        final Heard heard = new Heard(ctx);
        AudioSyncSession.NearStats ns = new AudioSyncSession.NearStats();
        Window[][] used = new Window[1][];
        final Decision[] earlyDec = new Decision[1];
        AudioSyncSession.Early ec = (er, n, two) -> {
            Decision d = Decision.early(er, POS_MS, 0, P, two);
            if (d == null) return;
            earlyDec[0] = d;
        };
        long s0 = System.nanoTime();
        Result r = AudioSyncSession.analyzeNear(cues, ctx.durMs, WIN_MS, POS_MS, NEAR_GAP_MS, (st, ln, i, total) -> heard.get(st, ln), P, () -> false, null, false, ec, used, ns);
        if (r == null) {
            E.kind = "ERROR"; E.note = "menos de 2 janelas"; E.windows = heard.list.size(); E.right1 = E.right0; E.right2 = E.right0; E.e1 = E.e0; E.e2 = E.e0;
            classify(E);
            return E;
        }
        E.r1Accepted = r.accepted; E.r1Reason = r.reason == null ? "" : r.reason.trim(); E.r1Z = r.z; E.r1Wins = r.winsAgree;
        NearFlow.Out nf = NearFlow.finish(cues, r, ctx.durMs, POS_MS, 0, P, heard.all(), others, WIN_MS, 3L * NEAR_GAP_MS + WIN_MS, (st, ln) -> heard.get(st, ln), () -> false);
        E.solveMs = (System.nanoTime() - s0) / 1_000_000 - heard.vadMs;
        E.vadMs = heard.vadMs;
        E.earlyWins = ns.earlyWins;
        Decision d = nf.dec;
        E.note = (nf.activeDec == null ? "" : nf.activeDec.note) + (nf.note.isEmpty() ? "" : " | " + nf.note);
        E.reason = r.reason == null ? "" : r.reason.trim();
        E.suspect = nf.activeDec != null && nf.activeDec.suspect; E.confirmed = nf.confirmed; E.demoted = nf.demoted; E.tried = nf.tried; E.triedOf = nf.triedOf; E.confirmWins = nf.confirmWins;
        SubtitleSync.Cand chosenCand = active;
        if (nf.altId >= 0) { E.alt = true; E.chosenIdx = nf.altId; chosenCand = pool.get(nf.altId); E.chosen = subByUrl(ctx, chosenCand.url); }
        E.kind = d.kind == Decision.FIX ? "FIX" : d.kind == Decision.OK ? "OK" : "REFUSED";
        E.scale = d.scale; E.offMs = d.offsetMs; E.targetDelay = d.targetDelay; E.pieces = d.pieces;
        E.windows = heard.list.size();
        long bytesPerMs = ctx.durMs > 0 ? ctx.size / ctx.durMs : 0;
        E.audioMs = heard.list.size() * WIN_MS;
        E.bytes = ctx.durMs > 0 ? (long) ((double) ctx.size * E.audioMs / ctx.durMs) : 0;
        final Cue[] chosenProc = Cue.parseSrt(chosenCand.text);
        final Cue[] chosenRaw = E.chosen == null ? new Cue[0] : E.chosen.cues;
        final Decision fd = d;
        final String kind = E.kind;
        final Map1 afterEngine = x -> {
            if (kind.equals("REFUSED") || kind.equals("OK")) return x;
            if (fd.pieces != null) return Decision.retime(fd.pieces, Math.round(x));
            return fd.scale * x + (Math.abs(fd.scale - 1.0) > 1e-9 ? fd.offsetMs : fd.targetDelay);
        };
        E.e1 = errStats(chosenRaw, chosenProc, E.chosen == null ? null : E.chosen.or, afterEngine, ctx.durMs);
        E.right1 = right(E.chosen, E.e1);
        E.s0 = signedStats(E.active == null ? new Cue[0] : E.active.cues, cues, E.active == null ? null : E.active.or, x -> x, ctx.durMs);
        E.s1 = signedStats(chosenRaw, chosenProc, E.chosen == null ? null : E.chosen.or, afterEngine, ctx.durMs);
        // 2) verificação a meio (só com resultado confiante, sem partes, filme >= 20 min)
        E.e2 = E.e1; E.right2 = E.right1;
        if ((kind.equals("FIX") || kind.equals("OK")) && fd.pieces == null && ctx.durMs >= SubtitlePre.MID_MIN_DURATION_MS) {
            long m0 = System.nanoTime();
            mid(ctx, E, chosenCand, chosenProc, chosenRaw, kind.equals("OK") ? 1.0 : fd.scale, kind.equals("OK") ? 0 : fd.offsetMs, afterEngine);
            E.midMs = (System.nanoTime() - m0) / 1_000_000;
        } else E.midDecision = "não correu (" + (kind.equals("REFUSED") ? "recusada" : fd.pieces != null ? "por partes" : "filme curto") + ")";
        E.totalMs = (System.nanoTime() - tEng) / 1_000_000;
        classify(E);
        return E;
    }


    static long crc32(String id) { java.util.zip.CRC32 c = new java.util.zip.CRC32(); c.update(id.getBytes(StandardCharsets.UTF_8)); return c.getValue(); }

    // ------------------------------------------------------------------------------------------------ variantes do arbitro (so bancada; o motor nao muda)
    /** 5.a corrida (preparada): o safe (20 de 29, 0 erros) e, em cima, o adapt como ultimo recurso (adaptfb) e o refino com mais janelas so em APPLY de cobertura baixa (refmore) */
    static final String[] SAFE = {"orc12", "contra1", "tol150", "voto"};
    static String[] cat(String[]... p) { ArrayList<String> r = new ArrayList<>(); for (String[] x : p) r.addAll(Arrays.asList(x)); return r.toArray(new String[0]); }
    static LinkedHashMap<String, String[]> variantes() {
        LinkedHashMap<String, String[]> m = new LinkedHashMap<>();
        // TEST2 (corrida unica): a base v5.1, o sfr-lim e, se a regra da corrida 14 o decidiu, o candidato sfr-lim+detretry (TEST2_CAND=retry); o v4 vai no campo "motor"
        String[] LIM = {"orc12", "capconf", "contra1", "tol150", "voto", "adaptfb", "refmore"};
        m.put("base", new String[0]);
        m.put("sfr-lim", LIM);
        if ("retry".equals(System.getenv("TEST2_CAND"))) m.put("sfr-lim+detretry", cat(LIM, new String[]{"detretry"}));
        return m;
    }

    /** as variantes com simulacao de falhas de rede (5 sementes, 15 % das janelas) */
    static final java.util.Set<String> SIM_VARS = null;   // null = todas as variantes da corrida

    /** a prova final no conjunto TESTE: so o motor 6 proposto (preenchido depois da 7.a corrida; uma unica execucao, sem afinar depois) */
    static LinkedHashMap<String, String[]> variantesTeste() {
        LinkedHashMap<String, String[]> m = new LinkedHashMap<>();
        String[] SFR = cat(SAFE, new String[]{"adaptfb", "refmore"});
        m.put("sfr", SFR);
        m.put("sfr+determnl", cat(SFR, new String[]{"determnl"}));
        m.put("sfr+mscore+determnl", cat(SFR, new String[]{"mscore", "determnl"}));   // o candidato (decidido na 10.a corrida dev); a base v5.1 e o v4 vao nos campos motor_v5 e motor
        return m;
    }

    static void aplicaVar(String t, Arbiter.Params ab, AudioAligner.Params ap) {
        switch (t) {
            case "contra1": ab.maxContra = 1; break;                       // uma regiao com pico forte noutro atraso ja nao veta
            case "tercos0": ab.thirdsRule = false; break;                  // sem a regra dos tercos
            case "cobmin10": ab.minCoverage = 0.10; break;                 // cobertura minima 25 % -> 10 %
            case "big3": ab.bigRegions = 3; ab.bigCoverage = 0.25; break;  // bigShift: 4 regioes/40 % -> 3 regioes/25 %
            case "fam25": ab.famCoverage = 0.25; break;                    // familia 1,001: 55 % -> 25 %
            case "margem15": ab.margin = 1.5; break;                       // margem sobre a 2.a hipotese 2,5 -> 1,5
            case "orc12": ab.maxRegions = 12; ab.extraWins = 9; ab.extraFracs = new double[]{0.20, 0.50, 0.80, 0.35, 0.65, 0.92, 0.12, 0.42, 0.72}; break;   // ate 12 janelas no total (3 + 9)
            case "a": ab.coverRetry = true; aplicaVar("orc12", ab, ap); break; // "mais cobertura antes de recusar"
            case "f1": ab.fineMode = 1; break;
            case "f2": ab.fineMode = 2; break;
            case "f3": ab.fineMode = 3; break;
            case "semmembro": ab.memberRetry = false; break;
            case "voto": ab.memberVote = true; break;                      // voto entre membros (memberMinCov 0,45 com acordo e maioria estrita)
            case "adapt": ab.adaptPlan = true; break;                      // planeamento adaptativo das janelas extra (so tem efeito com mais de 6 extra, ie. com orc12)
            case "adaptc": ab.adaptPlan = true; ab.adaptConfirm = true; break;   // adapt-seguro: so confirma a hipotese que liderava (aos tempos 0, 1/2 e fim, a menos de 500 ms), nunca a vira
            case "snapk": ab.snapK = true; break;                          // escala continua da familia 1,001 -> escala fisica
            case "adaptfb": ab.adaptFallback = true; break;                // planeamento normal; so sem sitio, relaxa (adapt como ultimo recurso)
            case "refmore": ab.refineMore = true; break;                   // APPLY com cobertura < 60 %: +3 janelas so para afinar o delta, mesma hipotese
            case "early": ab.earlyContra = true; break;                    // contradicao precoce: 1 regiao a contradizer com poucas regioes pede mais janelas em vez de SEGMENT_MISMATCH
            case "pickw": ab.pickWhole = true; break;                      // escolha de membro: a ativa so liga ao pivo por troco parcial/partido -> membro PT com ligacao inteira
            case "pickev": ab.pickEvid = true; break;                      // escolha de membro por prova propria (a ativa sem prova e outro membro forte que concorda com o pivo)
            case "pickev2": ab.pickEvid = true; ab.pickEvAny = true; break;     // pickev tambem quando o pick ja nao e a ativa (a escolhida vs os outros membros)
            case "lowcov": ab.lowCov = true; break;                          // so com IQR + rho + LORO, bigCoverage 40 % -> 28 %
            case "lowcovperm": ab.lowCov = true; ab.lowCovPerm = true; break;
            case "lowcovveto": ab.lowCovVeto = true; break;                  // as provas so podem passar APPLY -> REJECT
            case "lowcovvetoperm": ab.lowCovVeto = true; ab.lowCovPerm = true; break;
            case "loro": ab.loroGate = true; break;
            case "lever": ab.lever = true; break;
            case "determ": ab.determ = true; break;                          // ordem canonica + 1 repeticao + LORO; falha = saltar a posicao
            case "determnext": ab.determ = true; ab.detNext = true; break;   // idem, mas falha = proxima posicao da lista
            case "determnl": ab.determ = true; ab.detNoLoro = true; break;   // determ sem a trava LORO (so ordem canonica + repeticao)
            case "capconf": ab.capConfirm = true; break;                   // janelas alem do orcamento da base so confirmam a lider
            case "detorder": ab.detOrder = true; break;                      // so a ordem canonica
            case "detretry": ab.detRetry = true; break;                      // so a repeticao por janela falhada
            case "detstab": ab.detStab = true; break;                        // estabilidade por subamostras (sem 1/3 de cada vez)
            case "mscoreshadow": ab.mscoreShadow = true; break;              // modo sombra: so regista
            case "mscore": ab.mscore = true; break;                          // troca de facto (margem 2,0)
            case "tol150": ab.postTolMs = 150; break;                      // verificacao final (depois do refino): 350 -> 150 ms; a hipotese e o ALREADY ficam a 350
            case "ref800": ab.refineMaxMs = 800; ap.onsetClampMs = 800; break;   // teto do refino e clamp dos inicios 400 -> 800 ms
            default: throw new IllegalArgumentException(t);
        }
    }

    // ------------------------------------------------------------------------------------------------ o motor v5 (consenso + árbitro) pelo mesmo pool e as mesmas janelas
    /** simulacao de falhas de rede nas janelas (so a bancada): semente (< 0 = sem falhas) e taxa */
    static int failSeed = -1;
    static double failRate = 0.15;
    static Eng engineV5(Ctx ctx, List<SubtitleSync.Cand> pool) throws Exception { return engineV5(ctx, pool, null); }

    static Eng engineV5(Ctx ctx, List<SubtitleSync.Cand> pool, java.util.function.BiConsumer<Arbiter.Params, AudioAligner.Params> mod) throws Exception {
        long tEng = System.nanoTime();
        Eng E = new Eng();
        SubtitleSync.Cand active = pool.get(0);
        E.activeIdx = 0; E.chosenIdx = 0;
        E.active = subByUrl(ctx, active.url); E.chosen = E.active;
        E.activeIsHash = active.hashMatch;
        Cue[] cues = Cue.parseSrt(active.text);
        E.e0 = errStats(E.active == null ? new Cue[0] : E.active.cues, cues, E.active == null ? null : E.active.or, x -> x, ctx.durMs);
        E.right0 = right(E.active, E.e0);
        if (countSpeech(cues) < MIN_SPEECH_CUES) { E.kind = "REFUSED"; E.note = "poucas falas na legenda"; E.right1 = E.right0; E.right2 = E.right0; E.e1 = E.e0; E.e2 = E.e0; classify(E); return E; }
        if (ctx.durMs < MIN_DURATION_MS) { E.kind = "SKIPPED"; E.note = "vídeo curto"; E.right1 = E.right0; E.right2 = E.right0; E.e1 = E.e0; E.e2 = E.e0; classify(E); return E; }
        ArrayList<V5Flow.SubIn> in = new ArrayList<>();
        ArrayList<Integer> poolOf = new ArrayList<>();
        for (int i = 0; i < pool.size() && in.size() < 5; i++) {
            SubtitleSync.Cand c = pool.get(i);
            if (c == null || c.text == null) continue;
            Cue[] cc;
            try { cc = i == 0 ? cues : Cue.parseSrt(c.text); } catch (Throwable t) { continue; }
            int var = c.ptVariant >= 0 ? c.ptVariant : PtVariant.detect(c.lang, c.text);
            V5Flow.SubIn sip = new V5Flow.SubIn("p" + i, cc, true, var, V5Flow.relScore(ctx.fname, c.rel));
            sip.key = (c.hashMatch ? "0" : "1") + "|" + (c.lang == null ? "" : c.lang) + "|" + c.url;   // so para ordenar (determ); nunca vai para o JSON
            in.add(sip);
            poolOf.add(i);
        }
        int nPt = in.size();
        ctx.refsV5 = 0;
        // referencias de outro idioma como no produto corrigido (build 198): as do hash e, sem hash (m="i"), ate 3 no total (ingles primeiro, release mais parecida): SubtitleSync.parse (refs + consRefs)
        for (String ru : productRefUrls(ctx)) {
            if (nPt + 3 <= in.size()) break;
            SubIn s = subByUrl(ctx, ru);
            if (s == null || s.raw == null || s.kind.equals("pt")) continue;
            Cue[] rc = Cue.parseSrt(s.raw);
            if (countSpeech(rc) < 60) continue;
            V5Flow.SubIn sir = new V5Flow.SubIn("r" + s.idx, rc, false, 0);
            sir.key = "2|" + s.idx;
            in.add(sir);
            poolOf.add(-1);
            ctx.refsV5++;
        }
        final Heard heard = new Heard(ctx);
        final java.util.HashMap<Long, Integer> attempts = new java.util.HashMap<>();
        Arbiter.Params AB = new Arbiter.Params();
        AudioAligner.Params AP = new AudioAligner.Params();
        if (mod != null) mod.accept(AB, AP);
        AB.bytesPerSec = ctx.durMs > 0 ? ctx.size / (ctx.durMs / 1000.0) : 0;
        AP.posMs = POS_MS;
        long s0 = System.nanoTime();
        V5Flow.Out out = V5Flow.run(in.toArray(new V5Flow.SubIn[0]), 0, ctx.durMs, POS_MS, WIN_MS, (st, ln) -> {
            if (failSeed >= 0) {
                int a = attempts.merge(st * 131L + ln, 1, Integer::sum);
                double u = new java.util.Random(failSeed * 1000003L + st * 31L + ln * 7L + a * 0x9E3779B1L).nextDouble();
                if (u < failRate) { E.simFails++; return null; }
            }
            return heard.get(st, ln);
        }, AP, AB, new Consensus.Params(), POS_MS);
        E.solveMs = (System.nanoTime() - s0) / 1_000_000 - heard.vadMs;
        E.vadMs = heard.vadMs;
        Decision d = out.dec;
        Arbiter.Verdict v = out.verdict;
        E.v5Estado = out.noGroup ? "SEM_GRUPO" : v == null ? "?" : Arbiter.STATE[v.state];
        if (v != null) {
            E.v5Melhor = v.best == null ? "" : v.best.label();
            E.v5Segunda = v.second == null ? "" : v.second.label();
            if (v.best != null && v.second != null) E.v5Margem = v.best.total - v.second.total;
        }
        if (v != null) E.v5Diag = v.diag;
        E.v5Why = v == null || v.note == null ? "" : v.note;
        E.fine = out.fineShift;
        E.v5Membros = out.members;
        {
            StringBuilder pb = new StringBuilder();
            for (int i = 0; i < in.size() && out.groups != null; i++) {
                int pi = poolOf.get(i);
                if (pi < 0) continue;
                SubIn sx = subByUrl(ctx, pool.get(pi).url);
                pb.append(pb.length() == 0 ? "" : ";").append("p").append(i).append(":g").append(out.groups.group[i]).append(":").append(sx == null || sx.or == null ? "?" : sx.or.cls);
            }
            E.v5Pool = pb.toString();
        }
        E.v5CpuMs = (out.consensusNs + out.arbiterNs) / 1_000_000;
        E.v5Regioes = out.regions; E.v5Extra = out.extraWins; E.v5ExtraBytes = out.extraBytes; E.v5Grupos = out.groups == null ? 0 : out.groups.nGroups;
        E.note = V5Flow.summary(out) + " | " + d.note;
        E.reason = out.note.isEmpty() ? d.msg : out.note;
        E.windows = heard.list.size();
        for (Window w : heard.list) E.audioMs += w.durationMs();
        E.bytes = ctx.durMs > 0 ? (long) ((double) ctx.size * E.audioMs / ctx.durMs) : 0;
        E.kind = d.kind == Decision.FIX ? "FIX" : d.kind == Decision.OK ? "OK" : "REFUSED";
        E.scale = d.scale; E.offMs = d.offsetMs; E.targetDelay = d.targetDelay; E.pieces = d.pieces;
        int pick = out.chosen >= 0 && out.chosen < poolOf.size() ? poolOf.get(out.chosen) : 0;
        if (pick < 0) pick = 0;
        SubtitleSync.Cand chosenCand = pool.get(pick);
        if (pick != 0 && E.kind.equals("FIX")) { E.alt = true; E.chosenIdx = pick; E.chosen = subByUrl(ctx, chosenCand.url); }
        final Cue[] chosenProc = Cue.parseSrt(chosenCand.text);
        final Cue[] chosenRaw = E.chosen == null ? new Cue[0] : E.chosen.cues;
        final Consensus.Xform X = out.xform;
        final String kind = E.kind;
        final Map1 afterEngine = x -> kind.equals("FIX") && X != null ? X.map(x) : x;
        E.e1 = errStats(chosenRaw, chosenProc, E.chosen == null ? null : E.chosen.or, afterEngine, ctx.durMs);
        E.right1 = right(E.chosen, E.e1);
        E.e2 = E.e1; E.right2 = E.right1;
        E.s0 = signedStats(E.active == null ? new Cue[0] : E.active.cues, cues, E.active == null ? null : E.active.or, x -> x, ctx.durMs);
        E.s1 = signedStats(chosenRaw, chosenProc, E.chosen == null ? null : E.chosen.or, afterEngine, ctx.durMs);
        E.vf0 = vadFrac(E.active == null ? new Cue[0] : E.active.cues, cues, x -> x, ctx);
        E.vf1 = vadFrac(chosenRaw, chosenProc, afterEngine, ctx);
        // SO DIAGNOSTICO (oraculo): o que daria aplicar a melhor hipotese do arbitro (k, delta) a cada legenda PT do grupo (sem a decisao do motor)
        if (v != null && v.best != null && out.groups != null) {
            double bf = -1, bp = Double.NaN, bn = 0, af = Double.NaN, ap = Double.NaN; int bi = -1; int actGroupOk = out.groups.group[0] == v.best.g ? 1 : 0;
            for (int i = 0; i < in.size(); i++) {
                int pi = poolOf.get(i);
                if (pi < 0 || out.groups.group[i] != v.best.g || out.groups.toRoot[i] == null) continue;
                SubIn sx = subByUrl(ctx, pool.get(pi).url);
                if (sx == null || sx.or == null || !sx.or.hasTruth()) continue;
                final Consensus.Xform HX = out.groups.toRoot[i].t.then(v.best.k, v.best.deltaMs);
                double[] ss = signedStats(sx.cues, Cue.parseSrt(pool.get(pi).text), sx.or, x -> HX.map(x), ctx.durMs);
                if (Double.isNaN(ss[4])) continue;
                boolean perc = ss[1] >= P50_LO && ss[1] <= P50_HI;
                double score = perc ? ss[4] : ss[4] - 1;
                if (i == 0) { af = ss[4]; ap = ss[1]; }
                if (score > bf) { bf = score; bp = ss[1]; bn = ss[3]; bi = i; }
            }
            E.hip = new double[]{bf < 0 ? bf + 1 : bf, bp, bn, bi, af, ap};
        }
        // SO DIAGNOSTICO (1.o fotograma): referencias (nao PT) com m=h (hash do ficheiro) contam como tempo verdadeiro; a transformacao PT activa -> pivo -> referencia aplicava-se ANTES de tocar
        {
            int nHashAll = 0;
            for (SubIn x : ctx.subs) if (!x.kind.equals("pt") && x.raw != null && (x.m.equalsIgnoreCase("h") || x.m.equalsIgnoreCase("hash") || x.m.equalsIgnoreCase("moviehash"))) nHashAll++;
            double nIn = 0, unan = 0, actIn = 0, frac = Double.NaN, p50 = Double.NaN, cn = -1, refOk = -1;
            if (out.groups != null && !out.noGroup) {
                Consensus.Groups G = out.groups;
                int ref = -1;
                for (int i = 0; i < in.size(); i++) {
                    if (poolOf.get(i) >= 0 || !in.get(i).id.startsWith("r")) continue;
                    int sidx = Integer.parseInt(in.get(i).id.substring(1));
                    SubIn rs = null; for (SubIn x : ctx.subs) if (x.idx == sidx) rs = x;
                    if (rs == null || !(rs.m.equalsIgnoreCase("h") || rs.m.equalsIgnoreCase("hash") || rs.m.equalsIgnoreCase("moviehash"))) continue;
                    nIn++;
                    if (G.group[i] == G.group[0] && ref < 0) { ref = i; refOk = rs.or != null && rs.or.cls.equals("bate") ? 1 : 0; }
                }
                actIn = G.group[0] >= 0 ? 1 : 0;
                if (ref >= 0 && G.group[0] >= 0) {
                    boolean u = true; int n = 0;
                    for (int i = 0; i < in.size(); i++) if (G.group[i] == G.group[0]) { n++; if (i != G.root[G.group[0]] && (G.toRoot[i] == null || G.toRoot[i].partial || G.toRoot[i].t.from.length != 1)) u = false; }
                    unan = u && n >= 2 ? 1 : 0;
                    final Consensus.Xform TA = G.toRoot[0].t, TR = G.toRoot[ref].t;
                    Map1 sim = x -> { double r = TA.map(x), lo = -1e7, hi = 2e8; for (int it = 0; it < 80; it++) { double mid = (lo + hi) / 2; if (TR.map(mid) < r) lo = mid; else hi = mid; } return (lo + hi) / 2; };
                    double[] ss = signedStats(E.active == null ? new Cue[0] : E.active.cues, cues, E.active == null ? null : E.active.or, sim, ctx.durMs);
                    frac = ss[4]; p50 = ss[1];
                    cn = Double.isNaN(frac) ? -1 : (p50 >= P50_LO && p50 <= P50_HI && frac >= PERC_FRAC ? 1 : 0);
                }
            }
            E.h1 = new double[]{nHashAll, nIn, actIn, unan, frac, p50, cn, refOk};
        }
        E.onN = out.onN; E.onMed = out.onMed; E.onCorr = out.onCorr; E.onEv = out.onEv;
        E.midDecision = "não aplicável (v5)";
        E.totalMs = (System.nanoTime() - tEng) / 1_000_000;
        classify(E);
        return E;
    }

    /** a verificação a meio como AudioSyncAuto.startMid/finishMid + AudioSyncCore.recheck */
    static void mid(Ctx ctx, Eng E, SubtitleSync.Cand cand, Cue[] proc, Cue[] raw, double scale, double off, Map1 afterEngine) {
        long pos = Math.round(0.46 * ctx.durMs), dur = ctx.durMs;
        Cue[] cues = proc;
        Recheck.Out prev = null;
        AudioAligner.Params AP = new AudioAligner.Params();
        Recheck.Params RP = new Recheck.Params();
        int nWin = 0;
        // 1.ª janela
        Window w1 = recheckWindow(ctx, pos);
        if (w1 == null) { E.midDecision = "nada: a janela não veio"; return; }
        nWin++;
        Recheck.Out ro1 = recheck(cues, new Window[]{w1}, scale, off, pos, dur, null, AP, RP);
        boolean explained1 = ro1.verdict == Recheck.Verdict.KEEP && "ok".equals(ro1.reason);
        Recheck.Out last = ro1;
        if (!explained1 && (ro1.verdict != Recheck.Verdict.KEEP || (ro1.z > 0 && ro1.reason != null && ro1.reason.startsWith("sem evidência")))) {
            long second = SubtitlePre.midSecondWindow(pos, dur);
            if (second > 0) {
                Window w2 = recheckWindow(ctx, second);
                if (w2 != null) {
                    nWin++;
                    last = recheck(cues, new Window[]{w2, w1}, scale, off, pos, dur, ro1, AP, RP);
                }
            }
        }
        E.midWindows = nWin;
        E.windows += nWin;
        E.audioMs += nWin * WIN_MS;
        E.bytes = ctx.durMs > 0 ? (long) ((double) ctx.size * E.audioMs / ctx.durMs) : 0;
        String dec;
        if (explained1) dec = "mantida: o modelo atual explica o áudio a meio";
        else if (last.verdict == Recheck.Verdict.KEEP) dec = "mantida: " + last.reason;
        else if (last.verdict == Recheck.Verdict.PROPOSED) dec = "mantida: salto proposto de " + Math.round(last.newOffsetMs - off) + " ms, sem confirmação (" + last.reason + ")";
        else {
            double jump = last.newOffsetMs - off;
            if (!SubtitlePre.midApply(true, nWin, jump, last.applyFromSubMs != Long.MAX_VALUE)) dec = "mantida: salto de " + Math.round(jump) + " ms sem prova suficiente (janelas=" + nWin + ")";
            else {
                E.midApplied = true; E.midNewOff = last.newOffsetMs; E.midFromSub = last.applyFromSubMs;
                dec = "corrigida: salto de " + Math.round(jump) + " ms (" + last.reason + ")";
            }
        }
        E.midDecision = dec;
        if (E.midApplied) {
            final double no = E.midNewOff; final long from = E.midFromSub;
            final double sc = scale, of = off;
            Map1 m2 = x -> x >= from ? sc * x + no : sc * x + of;
            E.e2 = errStats(raw, proc, E.chosen == null ? null : E.chosen.or, m2, ctx.durMs);
            E.right2 = right(E.chosen, E.e2);
        }
    }

    static Window recheckWindow(Ctx ctx, long posMs) {
        long st = Math.max(0, Math.min(posMs, ctx.durMs - WIN_MS)) / 10 * 10;
        long v0 = ctx.vadMsTotal;
        return ctx.win.get(st, WIN_MS);
    }

    static Recheck.Out recheck(Cue[] cues, Window[] wins, double scale, double off, long applyMs, long dur, Recheck.Out prev, AudioAligner.Params AP, Recheck.Params RP) {
        Result cur = new Result();
        cur.accepted = true; cur.scale = scale; cur.offsetMs = off;
        return Recheck.check(cues, wins, cur, applyMs, dur, false, prev, AP, RP);
    }

    static void classify(Eng E) {
        String k = E.kind;
        E.changed = k.equals("FIX") || E.alt || E.midApplied;
        double[] fin = E.e2 != null ? E.e2 : E.e1;
        // erro catastrófico: título ALTERADO pelo motor que ficou com erro > 1,0 s (mediana das falas avaliadas; sem verdade = não conta)
        E.catastrophic = E.changed && fin != null && !Double.isNaN(fin[1]) && fin[1] > CATASTROPHIC_MS;
        if (k.equals("ERROR") || k.equals("SKIPPED")) { E.cls = k.equals("ERROR") ? "erro" : "pulada"; E.cls2 = E.cls; return; }
        int r0 = E.right0, r1 = E.right1, r2 = E.right2;
        boolean changed = k.equals("FIX") || E.alt;
        if (r1 < 0) E.cls = "indeterminada";
        else if (r0 == 1 && r1 == 1) E.cls = "certa_ja";
        else if (r0 == 1 && r1 == 0) E.cls = "ESTRAGOU";
        else if (r0 != 1 && r1 == 1) E.cls = "corrigida";
        else if (k.equals("REFUSED")) E.cls = "recusada";
        else E.cls = changed ? "aplicou_errado" : "ja_certa_errada";
        if (r2 < 0) E.cls2 = E.cls;
        else if (r1 == 1 && r2 == 0) E.cls2 = "ESTRAGOU_NO_MEIO";
        else if (r1 != 1 && r2 == 1) E.cls2 = "corrigida_no_meio";
        else E.cls2 = E.cls;
    }
}
