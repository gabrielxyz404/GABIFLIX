package io.github.gabrielxyz404.gabiflix;

import io.github.gabrielxyz404.gabiflix.audiosync.*;

import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Prova LOCAL da bancada (sem rede, sem áudio real): um filme sintético (a fala do "áudio" sai das falas verdadeiras + ruído de música) e legendas com defeitos conhecidos
 * (certa, atrasada, 25 fps, com corte, de outra versão). Confere que o oráculo recupera o modelo e que o caminho do motor corre de ponta a ponta.
 * Uso: SynthTest [semente]
 */
public final class SynthTest {
    static final long DUR = 5_700_000L;
    static final String[] WORDS = {"não", "você", "estou", "então", "isso", "são", "também", "muito", "porque", "obrigado", "tá", "nós"};

    static Cue[] truth(long seed) {
        Random r = new Random(seed);
        ArrayList<Cue> out = new ArrayList<>();
        long t = 40_000;
        while (t < DUR - 120_000) {
            // uma cena de diálogo (2-6 min) e depois uma sem diálogo (30-150 s)
            long sceneEnd = t + 120_000 + r.nextInt(240_000);
            while (t < sceneEnd && t < DUR - 120_000) {
                long d = 1200 + r.nextInt(3000);
                out.add(new Cue(t, t + d, (int) (d / 70), true));
                t += d + 300 + (long) (-Math.log(1 - r.nextDouble()) * 2500);
            }
            t += 30_000 + r.nextInt(120_000);
        }
        return out.toArray(new Cue[0]);
    }

    static float[] vad(Cue[] truth, long seed) {
        Random r = new Random(seed);
        int n = (int) (DUR / 10);
        float[] p = new float[n];
        Arrays.fill(p, 0.04f);
        for (int i = 0; i < n; i++) p[i] += (float) (r.nextDouble() * 0.04);
        // música/ação: blocos de "fala" que a legenda não tem
        for (int b = 0; b < 40; b++) {
            int s = r.nextInt(n - 6000), len = 1500 + r.nextInt(4500);
            for (int i = s; i < s + len; i++) p[i] = Math.max(p[i], 0.55f + (float) (r.nextDouble() * 0.25));
        }
        for (Cue c : truth) {
            long a = c.startMs + 250 + r.nextInt(80) - 40, e = c.speechEnd(true) + 250 + r.nextInt(80) - 40;
            for (long x = Math.max(0, a); x < e && x / 10 < n; x += 10) p[(int) (x / 10)] = 0.9f + (float) (r.nextDouble() * 0.08);
        }
        return p;
    }

    static String srt(Cue[] cues) {
        StringBuilder b = new StringBuilder();
        Random r = new Random(7);
        for (int i = 0; i < cues.length; i++) {
            b.append(i + 1).append('\n').append(ts(cues[i].startMs)).append(" --> ").append(ts(cues[i].endMs)).append('\n');
            int need = Math.max(8, cues[i].chars);
            StringBuilder t = new StringBuilder();
            while (t.length() < need) t.append(WORDS[r.nextInt(WORDS.length)]).append(' ');
            b.append(t.toString().trim()).append("\n\n");
        }
        return b.toString();
    }

    static String ts(long ms) {
        if (ms < 0) ms = 0;
        return String.format(Locale.ROOT, "%02d:%02d:%02d,%03d", ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000);
    }

    /** a legenda: o tempo da legenda sigma de cada fala verdadeira (tempo do vídeo t) por sigma = f(t) */
    static Cue[] derive(Cue[] truth, java.util.function.DoubleUnaryOperator inv) {
        Cue[] o = new Cue[truth.length];
        for (int i = 0; i < truth.length; i++) o[i] = new Cue(Math.round(inv.applyAsDouble(truth[i].startMs)), Math.round(inv.applyAsDouble(truth[i].endMs)), truth[i].chars, true);
        return o;
    }

    public static void main(String[] args) throws Exception {
        long seed = args.length > 0 ? Long.parseLong(args[0]) : 1;
        Cue[] tr = truth(seed);
        float[] v = vad(tr, seed + 1);
        Random rr = new Random(seed + 2);
        Cue[][] subs = new Cue[7][];
        String[] names = {"certa", "atrasada_3200", "25fps_1,0427", "corte_a_50pct_40s", "outra_versao", "adiantada_1500", "25fps_e_atraso"};
        int[] fps = {23976, 23976, 25000, 23976, 23976, 23976, 25000};
        subs[0] = derive(tr, t -> t);
        subs[1] = derive(tr, t -> t - 3200);
        subs[2] = derive(tr, t -> t / (25000 / 23976.0));
        subs[3] = derive(tr, t -> t < DUR / 2 ? t : t - 40_000);
        Cue[] other = truth(seed + 100);
        subs[4] = other;
        subs[5] = derive(tr, t -> t + 1500);
        subs[6] = derive(tr, t -> (t - 2500) / (25000 / 23976.0));
        Bancada.Ctx ctx = new Bancada.Ctx();
        ctx.id = "sintetico"; ctx.imdb = "tt0000000"; ctx.fname = "Filme.Sintetico.1080p.BluRay.x264.mkv"; ctx.durMs = DUR; ctx.size = 3_000_000_000L; ctx.fpsMilli = 23976;
        ctx.vad100 = v;
        ctx.win = (st, ln) -> {
            int a = (int) (st / 10), n = (int) (ln / 10);
            if (a >= v.length) return null;
            return new Window(st, Arrays.copyOfRange(v, a, Math.min(v.length, a + n)));
        };
        StringBuilder js = new StringBuilder("{\"subtitles\":[");
        for (int i = 0; i < subs.length; i++) {
            Bancada.SubIn s = new Bancada.SubIn();
            s.idx = i; s.kind = "pt"; s.lang = i % 2 == 0 ? "por" : "pob"; s.m = "i"; s.fps = fps[i]; s.url = "http://teste/" + i + ".srt"; s.rel = names[i];
            ctx.files.put(s.url, srt(subs[i]).getBytes(StandardCharsets.UTF_8));
            ctx.subs.add(s);
            js.append(i > 0 ? "," : "").append("{\"id\":\"").append(i).append("\",\"url\":\"").append(s.url).append("\",\"lang\":\"").append(s.lang).append("\",\"m\":\"i\",\"fpsMilli\":").append(fps[i])
                    .append(",\"subtitleFileName\":\"").append(names[i]).append("\"}");
        }
        js.append("]}");
        ctx.addon = js.toString().getBytes(StandardCharsets.UTF_8);
        String out = Bancada.run(ctx, null);
        System.out.println(out);
    }
}
