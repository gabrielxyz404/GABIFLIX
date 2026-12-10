import io.github.gabrielxyz404.gabiflix.HeaderInfo;
import io.github.gabrielxyz404.gabiflix.SubtitlePre;

import java.util.Locale;

/**
 * Vetores de paridade Java <-> Swift do pré-arranque das legendas (SubtitlePre): ordem das 5 PT, prova da escala de fps, ajuste pela duração, pré-versão e verificação a meio.
 * Uso: java Vetores gerar > vectors.txt   |   java Vetores conferir vectors.txt   (sai com 1 se alguma linha difere)
 * Números inventados, no estilo dos casos reais (25 fps num ficheiro 23,976; recorte de outra versão); nada de relatórios ou links reais.
 */
public final class Vetores {
    static final StringBuilder out = new StringBuilder();
    static void v(String name, Object r) { out.append(name).append('|').append(r).append('\n'); }
    static String f4(double d) { return String.format(Locale.ROOT, "%.4f", d); }
    static String csv(int[] a) { StringBuilder b = new StringBuilder(); for (int i = 0; i < a.length; i++) b.append(i > 0 ? "," : "").append(a[i]); return b.toString(); }
    static String csv(long[] a) { StringBuilder b = new StringBuilder(); for (int i = 0; i < a.length; i++) b.append(i > 0 ? "," : "").append(a[i]); return b.toString(); }
    static String csv(double[] a) { StringBuilder b = new StringBuilder(); for (int i = 0; i < a.length; i++) b.append(i > 0 ? "," : "").append(f4(a[i])); return b.toString(); }
    static String csv(boolean[] a) { StringBuilder b = new StringBuilder(); for (int i = 0; i < a.length; i++) b.append(i > 0 ? "," : "").append(a[i] ? 1 : 0); return b.toString(); }

    static void ord(String n, boolean[] hash, double[] sim, int[] fps, int[] var, int hint, int max) {
        v("ordem " + n + " hash=" + csv(hash) + " sim=" + csv(sim) + " fps=" + csv(fps) + " var=" + csv(var) + " hint=" + hint + " max=" + max, csv(SubtitlePre.order(hash, sim, fps, var, hint, max)));
    }

    static void sp(String n, long real, long end, int fps, int hint) { v("prova " + n + " real=" + real + " end=" + end + " fps=" + fps + " hint=" + hint, f4(SubtitlePre.scaleProof(real, end, fps, hint))); }

    public static void main(String[] a) throws Exception {
        for (String s : new String[]{"Filme.2020.1080p.BluRay.x264-GRP.mkv", "Show.S01E01.720p.HDTV.x264-LOL.mkv", "Filme.2019.WEB-DL.1080p.mkv", "Filme.PAL.DVDRip.avi", "Filme 25fps.mkv", "Filme.2020.1080p.WEBRip.HDTV.mkv", "Filme.REMUX.2160p.mkv", "filme.mkv", ""}) v("dica " + s, SubtitlePre.fileFpsHint(s));
        v("dica nulo", SubtitlePre.fileFpsHint(null));
        for (String l : new String[]{"por", "pob", "pt-br", "pt-pt", "pt", "ptb", "", "POR"}) v("variante " + l, SubtitlePre.variantOfLang(l));
        for (int[] c : new int[][]{{23976, 24000}, {24000, 23976}, {25000, 23976}, {25000, 25000}, {0, 25000}}) v("mesmofps " + c[0] + " " + c[1], c[0] == c[1] || (c[0] == 23976 && c[1] == 24000) || (c[0] == 24000 && c[1] == 23976));
        for (boolean h : new boolean[]{true, false}) for (double s : new double[]{0.0, 0.59, 0.6, 0.9}) for (int f : new int[]{0, 23976, 25000}) for (int hint : new int[]{0, 23976, 25000}) v("nivel hash=" + h + " sim=" + f4(s) + " fps=" + f + " hint=" + hint, SubtitlePre.tier(h, s, f, hint));

        // ordem: hash > release > fps compatível > resto; PT-PT antes de PT-BR; máximo 5
        ord("sem-dados", new boolean[]{false, false, false}, new double[]{0, 0, 0}, new int[]{0, 0, 0}, new int[]{1, 1, 1}, 0, 5);
        ord("hash-ultimo", new boolean[]{false, false, true, false}, new double[]{0.2, 0.3, 0, 0.9}, new int[]{25000, 23976, 0, 23976}, new int[]{1, 1, 1, 1}, 23976, 5);
        ord("release-antes-de-fps", new boolean[]{false, false, false, false}, new double[]{0.1, 0.7, 0.2, 0.65}, new int[]{23976, 25000, 23976, 23976}, new int[]{1, 1, 1, 1}, 23976, 5);
        ord("fps-incompativel-vai-ao-fim", new boolean[]{false, false, false}, new double[]{0.1, 0.1, 0.1}, new int[]{25000, 23976, 0}, new int[]{1, 1, 1}, 23976, 5);
        ord("ptpt-antes-de-ptbr", new boolean[]{false, false, false, false}, new double[]{0, 0, 0, 0}, new int[]{0, 0, 0, 0}, new int[]{1, 0, 1, 0}, 0, 5);
        ord("hash-ptbr-antes-de-ptpt", new boolean[]{true, false, true}, new double[]{0, 0, 0}, new int[]{0, 0, 0}, new int[]{1, 0, 0}, 0, 5);
        ord("corta-em-5", new boolean[]{false, false, false, false, false, false, false, true, false}, new double[]{0, 0, 0, 0, 0, 0, 0, 0, 0.8}, new int[]{0, 0, 0, 0, 0, 0, 0, 0, 0}, new int[]{1, 1, 1, 1, 1, 1, 1, 1, 1}, 0, 5);
        ord("corta-em-10", new boolean[]{false, false, false, false, false, false, false, true, false}, new double[]{0, 0, 0, 0, 0, 0, 0, 0, 0.8}, new int[]{0, 0, 0, 0, 0, 0, 0, 0, 0}, new int[]{1, 1, 1, 1, 1, 1, 1, 1, 1}, 0, 10);
        ord("24-e-23976-sao-iguais", new boolean[]{false, false}, new double[]{0, 0}, new int[]{25000, 24000}, new int[]{1, 1}, 23976, 5);
        ord("vazio", new boolean[]{}, new double[]{}, new int[]{}, new int[]{}, 0, 5);
        // diversidade de fps (Rocky IV): o nome do ficheiro sugere 25 fps (HDTV) mas as legendas 23,976 não podem ficar todas de fora
        ord("diversidade-fps", new boolean[]{false, false, false, false, false, false, false}, new double[]{0, 0, 0, 0, 0, 0, 0}, new int[]{25000, 25000, 25000, 25000, 25000, 23976, 23980}, new int[]{1, 1, 1, 1, 1, 1, 1}, 25000, 5);
        ord("diversidade-fps-hash-nao-sai", new boolean[]{true, true, true, true, true, false}, new double[]{0, 0, 0, 0, 0, 0}, new int[]{25000, 25000, 25000, 25000, 25000, 23976}, new int[]{1, 1, 1, 1, 1, 1}, 25000, 5);
        ord("diversidade-fps-ja-presente", new boolean[]{false, false, false, false, false, false}, new double[]{0, 0, 0, 0, 0, 0}, new int[]{25000, 23976, 25000, 25000, 25000, 25000}, new int[]{1, 1, 1, 1, 1, 1}, 0, 5);
        ord("rocky-5-legendas-do-dono", new boolean[]{false, false, false, false}, new double[]{0, 0, 0.7, 0}, new int[]{25000, 23980, 23976, 23976}, new int[]{0, 1, 1, 1}, 0, 5);
        // o nível do fim: a escala só como último recurso (Rocky IV: ficheiro de 5490 s)
        for (long[] r : new long[][]{{4988_800, 25000}, {4988_600, 23980}, {5200_100, 23976}, {5771_100, 23976}, {5490_000 - 60_000, 23976}, {5490_000 - 60_000, 25000}, {4988_800, 0}})
            v("fimnivel real=5490000 end=" + r[0] + " fps=" + r[1], SubtitlePre.endTier(5490_000, r[0], (int) r[1]));
        v("fimnivel curto", SubtitlePre.endTier(5 * 60_000L, 4 * 60_000L, 23976));
        for (int t = -1; t <= 4; t++) v("fimajuste tier=" + t, f4(SubtitlePre.tierAdj(t)) + "," + f4(SubtitlePre.refBonus(t)));

        // prova da escala de fps (25 fps num ficheiro de 23,976 etc.)
        long film = 100 * 60_000L;                        // 6 000 000 ms
        sp("25-em-23976", Math.round(film * 25.0 / 23.976) - 60_000, film - 60_000, 25000, 0);
        sp("25-em-23976-dica", Math.round(film * 25.0 / 23.976) - 60_000, film - 60_000, 25000, 23976);
        sp("25-em-23976-dica-25-contradiz", Math.round(film * 25.0 / 23.976) - 60_000, film - 60_000, 25000, 25000);
        sp("23976-em-25", Math.round(film * 23.976 / 25.0) - 60_000, film - 60_000, 23976, 0);
        sp("25-em-24", Math.round(film * 25.0 / 24.0) - 60_000, film - 60_000, 25000, 0);
        sp("24-em-25", Math.round(film * 24.0 / 25.0) - 60_000, film - 60_000, 24000, 0);
        sp("ja-bate", film + 60_000, film - 60_000 + 120_000, 25000, 0);
        sp("fps-desconhecido", Math.round(film * 25.0 / 23.976) - 60_000, film - 60_000, 0, 0);
        sp("fps-estranho", Math.round(film * 25.0 / 23.976) - 60_000, film - 60_000, 30000, 0);
        sp("outra-versao", Math.round(film * 1.12), film - 60_000, 25000, 0);
        sp("curto", 5 * 60_000L, 4 * 60_000L, 25000, 0);
        sp("23976-e-24-iguais", film + 60_000, film - 60_000, 24000, 0);
        sp("sem-fim", film, 0, 25000, 0);
        for (long e : new long[]{film - 200_000, film - 60_000, film, film + 80_000, film + 100_000}) v("fim-bate real=" + film + " end=" + e, SubtitlePre.endsAt(film, e));
        v("fim-bate curto", SubtitlePre.endsAt(5 * 60_000L, 4 * 60_000L));
        for (int fit : new int[]{-1, 0, 1}) v("ajuste fit=" + fit, f4(SubtitlePre.scoreAdj(fit)));
        for (boolean h : new boolean[]{true, false}) for (int fit : new int[]{-1, 0, 1}) v("hash-primeiro hash=" + h + " fit=" + fit, SubtitlePre.hashFirst(h, fit));
        v("melhor 1", SubtitlePre.bestIndex(film, new long[]{film - 60_000, Math.round((film - 60_000) / 1.0427)}, new int[]{23976, 25000}, new boolean[]{false, false}));
        v("melhor hash", SubtitlePre.bestIndex(film, new long[]{film - 60_000, film - 70_000}, new int[]{23976, 23976}, new boolean[]{false, true}));
        v("melhor nenhuma", SubtitlePre.bestIndex(film, new long[]{film / 2, film / 3}, new int[]{23976, 23976}, new boolean[]{false, false}));
        v("durfit bate", SubtitlePre.durFit(film, film - 60_000, 23976));
        v("durfit nao", SubtitlePre.durFit(film, film / 2, 23976));
        v("durfit curto", SubtitlePre.durFit(5 * 60_000L, 4 * 60_000L, 23976));

        // fonte de outra versão antes de tocar
        long[] ends = {4988_800, 5162_900, 5384_000, 5386_600};
        int[] fps = {25000, 25000, 23976, 0};
        v("preversao rocky real=5632000", SubtitlePre.preVersionWorth(5632_000, ends, fps, false, false));
        v("preversao rocky hash", SubtitlePre.preVersionWorth(5632_000, ends, fps, true, false));
        v("preversao rocky serie", SubtitlePre.preVersionWorth(5632_000, ends, fps, false, true));
        v("preversao uma-legenda", SubtitlePre.preVersionWorth(5632_000, new long[]{4988_800}, new int[]{25000}, false, false));
        v("preversao compativel", SubtitlePre.preVersionWorth(5440_000, ends, fps, false, false));
        v("preversao sem-legendas", SubtitlePre.preVersionWorth(5632_000, new long[]{}, new int[]{}, false, false));
        for (int f : new int[]{-1, 0, 1}) v("alvo fit=" + f, SubtitlePre.swapTargetOk(f));

        // a meio do filme
        long d = 100 * 60_000L;
        for (double f : new double[]{0.0, 0.2, 0.449, 0.45, 0.5, 0.55, 0.551, 0.9}) v("meio f=" + f4(f) + " dur=" + d, SubtitlePre.midDue(Math.round(f * d), d, false));
        v("meio feito", SubtitlePre.midDue(Math.round(0.5 * d), d, true));
        v("meio curto", SubtitlePre.midDue(10 * 60_000L, 20 * 60_000L - 1, false));
        v("meio 20min", SubtitlePre.midDue(10 * 60_000L, 20 * 60_000L, false));
        v("meio pos0", SubtitlePre.midDue(0, d, false));
        v("meio 2a janela 50%", SubtitlePre.midSecondWindow(Math.round(0.5 * d), d));
        v("meio 2a janela 59%", SubtitlePre.midSecondWindow(Math.round(0.59 * d), d));
        v("meio aplica", SubtitlePre.midApply(true, 2, 4000, true));
        v("meio aplica 1 janela", SubtitlePre.midApply(true, 1, 4000, true));
        v("meio aplica sem pausa", SubtitlePre.midApply(true, 2, 4000, false));
        v("meio aplica salto grande", SubtitlePre.midApply(true, 2, 121_000, true));
        v("meio aplica negativo", SubtitlePre.midApply(true, 2, -30_000, true));
        v("meio aplica sem change", SubtitlePre.midApply(false, 2, 4000, true));
        v("constantes", SubtitlePre.MAX_PT + "," + SubtitlePre.PRE_WAIT_MS + "," + SubtitlePre.PRE_SWAP_MAX_POS_MS + "," + SubtitlePre.MID_MAX_WINDOWS);

        // primeiro fotograma: o contentor (família de fps) desempata a escala contra o "genérico longo"; a escala provada pelo consenso manda
        for (int f : new int[]{0, 19200, 23976, 23980, 24000, 25000, 29970, 30000, 47952, 50000, 59940, 60000}) v("familia fps=" + f, HeaderInfo.fpsClassOf(f));
        // uma legenda PAL (25 fps) num filme de 23,976 de 100 min: acaba ~4,3 % antes (a diferença cabe no genérico longo de 330 s)
        long pal = Math.round(film * 23.976 / 25.0) - 60_000;   // fim da legenda de 25 fps quando o ficheiro tem 'film' de duração e 60 s de créditos na escala certa
        for (int ctr : new int[]{0, 24, 25}) for (double pr : new double[]{0, 1.0, 25.0 / 23.976}) for (int fp : new int[]{0, 23976, 25000})
            v("tier5 real=" + film + " end=" + (film - 290_000) + " fps=" + fp + " ctr=" + ctr + " prova=" + f4(pr), SubtitlePre.endTier(film, film - 290_000 * 1L - 0, fp, ctr, pr));
        for (int ctr : new int[]{0, 24, 25}) for (int fp : new int[]{23976, 25000}) for (long e : new long[]{film - 290_000, film - 60_000, film - 20_000})
            v("prova5 real=" + film + " end=" + e + " fps=" + fp + " ctr=" + ctr, f4(SubtitlePre.scaleProof(film, Math.round(e / 1.0), fp, 0, ctr)));
        v("prova5 rocky-25", f4(SubtitlePre.scaleProof(5490_000, 4991_000, 25000, 0, 24)) + "," + f4(SubtitlePre.scaleProof(5490_000, 4991_000, 25000, 0, 0)));
        v("tier5 rocky-pob", SubtitlePre.endTier(5490_000, 5202_000, 23976, 24, 0) + "," + SubtitlePre.endTier(5490_000, 5202_000, 23976, 0, 0) + "," + SubtitlePre.endTier(5490_000, 5202_000, 25000, 24, 0) + "," + SubtitlePre.endTier(5490_000, 5202_000, 25000, 0, 0));

        String res = out.toString();
        if (a.length > 1 && a[0].equals("conferir")) {
            String exp = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(a[1])), java.nio.charset.StandardCharsets.UTF_8);
            if (exp.equals(res)) { System.out.println("OK: " + res.split("\n").length + " vetores iguais"); return; }
            String[] x = exp.split("\n"), y = res.split("\n");
            int bad = 0;
            for (int i = 0; i < Math.max(x.length, y.length); i++) if (!(i < x.length && i < y.length && x[i].equals(y[i]))) { System.out.println("DIFERE linha " + (i + 1) + "\n  esperado: " + (i < x.length ? x[i] : "-") + "\n  obtido:   " + (i < y.length ? y[i] : "-")); if (++bad > 10) break; }
            System.exit(1);
        }
        System.out.print(res);
    }
}
