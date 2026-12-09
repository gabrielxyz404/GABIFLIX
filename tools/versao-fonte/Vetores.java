import io.github.gabrielxyz404.gabiflix.HeaderDuration;
import io.github.gabrielxyz404.gabiflix.SourceVersion;

import java.util.Locale;

/**
 * Gera (e confere) os vetores de paridade Java <-> Swift da regra "fonte de outra versão": cada linha "caso|resultado".
 * Uso: java Vetores gerar > vectors.txt   |   java Vetores conferir vectors.txt   (sai com 1 se alguma linha difere)
 * Nada aqui vem de relatórios reais: os números são os do caso Rocky IV (duração do ficheiro e fim das legendas) e variações inventadas.
 */
public final class Vetores {
    static final StringBuilder out = new StringBuilder();

    static void v(String name, Object r) { out.append(name).append('|').append(r).append('\n'); }

    static long[] L(long... a) { return a; }
    static int[] I(int... a) { return a; }
    static String csv(long[] a) { StringBuilder b = new StringBuilder(); for (int i = 0; i < a.length; i++) b.append(i > 0 ? "," : "").append(a[i]); return b.toString(); }
    static String csv(int[] a) { StringBuilder b = new StringBuilder(); for (int i = 0; i < a.length; i++) b.append(i > 0 ? "," : "").append(a[i]); return b.toString(); }

    static void ov(String n, long real, long exp, long[] ends, int[] fps, boolean series, boolean ok) {
        v("outra " + n + " real=" + real + " exp=" + exp + " ends=" + csv(ends) + " fps=" + csv(fps) + " serie=" + series + " ok=" + ok, SourceVersion.otherVersion(real, exp, ends, fps, series, ok));
    }

    static byte[] hex(String h) { byte[] b = new byte[h.length() / 2]; for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(h.substring(2 * i, 2 * i + 2), 16); return b; }

    static String hexOf(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x)); return s.toString(); }

    static byte[] mkv(double durUnits, long scale, boolean f64) {
        // EBML header vazio + Segment (tamanho desconhecido) + Info {TimecodeScale, Duration}
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] eb = {0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, (byte) 0x84, 0x42, (byte) 0x86, (byte) 0x81, 0x01};
        o.write(eb, 0, eb.length);
        byte[] seg = {0x18, 0x53, (byte) 0x80, 0x67, 0x01, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF};
        o.write(seg, 0, seg.length);
        java.io.ByteArrayOutputStream info = new java.io.ByteArrayOutputStream();
        info.write(0x2A); info.write(0xD7); info.write(0xB1); info.write(0x83);
        info.write((int) (scale >> 16) & 0xFF); info.write((int) (scale >> 8) & 0xFF); info.write((int) scale & 0xFF);
        info.write(0x44); info.write(0x89);
        if (f64) { info.write(0x88); long bits = Double.doubleToLongBits(durUnits); for (int i = 7; i >= 0; i--) info.write((int) (bits >> (8 * i)) & 0xFF); }
        else { info.write(0x84); int bits = Float.floatToIntBits((float) durUnits); for (int i = 3; i >= 0; i--) info.write((bits >> (8 * i)) & 0xFF); }
        o.write(0x15); o.write(0x49); o.write(0xA9); o.write(0x66); o.write(0x80 | info.size());
        byte[] ib = info.toByteArray(); o.write(ib, 0, ib.length);
        return o.toByteArray();
    }

    static byte[] mp4(boolean moovFirst, long timescale, long dur, boolean v1) {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] ftyp = {0, 0, 0, 16, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm', 0, 0, 0, 0};
        o.write(ftyp, 0, 16);
        byte[] mvhd = mvhdBox(timescale, dur, v1);
        int moovSize = 8 + mvhd.length;
        byte[] moov = new byte[moovSize];
        moov[0] = 0; moov[1] = 0; moov[2] = (byte) (moovSize >> 8); moov[3] = (byte) moovSize;
        moov[4] = 'm'; moov[5] = 'o'; moov[6] = 'o'; moov[7] = 'v';
        System.arraycopy(mvhd, 0, moov, 8, mvhd.length);
        byte[] mdat = {0, 0, 0, 40, 'm', 'd', 'a', 't'};
        if (moovFirst) { o.write(moov, 0, moov.length); o.write(mdat, 0, 8); }
        else { o.write(mdat, 0, 8); }
        return o.toByteArray();
    }

    static byte[] mvhdBox(long ts, long dur, boolean v1) {
        int body = v1 ? 4 + 8 + 8 + 4 + 8 : 4 + 4 + 4 + 4 + 4;
        byte[] b = new byte[8 + body];
        b[3] = (byte) (8 + body); b[4] = 'm'; b[5] = 'v'; b[6] = 'h'; b[7] = 'd';
        int p = 8;
        b[p] = (byte) (v1 ? 1 : 0);
        if (v1) { p += 4 + 16; put32(b, p, ts); p += 4; put64(b, p, dur); }
        else { p += 4 + 8; put32(b, p, ts); p += 4; put32(b, p, dur); }
        return b;
    }

    static void put32(byte[] b, int p, long v) { for (int i = 0; i < 4; i++) b[p + i] = (byte) (v >> (8 * (3 - i))); }
    static void put64(byte[] b, int p, long v) { for (int i = 0; i < 8; i++) b[p + i] = (byte) (v >> (8 * (7 - i))); }

    static String gerar() {
        out.setLength(0);
        long ROCKY85 = 5460_000L, REAL = 5632_000L;
        long[] ends = L(4988_800, 5162_900, 5384_000, 5386_600, 5229_100);
        int[] fps = I(25000, 25000, 23976, 0, 30000);
        // o caso real: o recorte de 2021 com as legendas de 1985
        ov("rocky-2021", REAL, ROCKY85, ends, fps, false, false);
        ov("rocky-2021-sem-legendas", REAL, ROCKY85, L(), I(), false, false);
        ov("rocky-1985", 5440_000, ROCKY85, ends, fps, false, false);
        // PAL: 91 min acelerado (x 23,976/25) e 24 fps
        ov("pal", Math.round(ROCKY85 * 23.976 / 25.0), ROCKY85, ends, fps, false, false);
        ov("pal-24", Math.round(ROCKY85 * 24.0 / 25.0), ROCKY85, ends, fps, false, false);
        // séries nunca; legenda que acertou nunca; sem runtime nunca; título curto nunca
        ov("serie", REAL, ROCKY85, ends, fps, true, false);
        ov("legenda-certa", REAL, ROCKY85, ends, fps, false, true);
        ov("sem-runtime", REAL, 0, ends, fps, false, false);
        ov("curto", 12 * 60_000L, 20 * 60_000L, L(600_000), I(0), false, false);
        // extended: o catálogo diz 91 min, o ficheiro tem 108 min e as legendas (do extended) acabam a 6400 s
        ov("extended-legendas-certas", 6480_000, ROCKY85, L(6420_000), I(23976), false, false);
        ov("extended-legendas-1985", 6480_000, ROCKY85, L(4988_800, 5162_900, 5384_000, 5386_600), I(25000, 25000, 23976, 0), false, false);
        // catálogo errado mas as legendas batem com o ficheiro
        ov("catalogo-errado", 7000_000, 6000_000, L(6900_000), I(23976), false, false);
        // ficheiro mais curto do que a última fala
        ov("curto-demais", 4800_000, ROCKY85, ends, fps, false, false);
        // limiares: 90 s e 1,5 %
        ov("limiar-90s", ROCKY85 + 89_000, ROCKY85, L(1), I(0), false, false);
        ov("limiar-fora", ROCKY85 + 172_000, ROCKY85, L(1), I(0), false, false);
        ov("longo-1_5pc", 8000_000 + 119_000, 8000_000L, L(1), I(0), false, false);
        ov("longo-fora", 8000_000 + 125_000, 8000_000L, L(1), I(0), false, false);
        // ficheiro 4 % MAIS LONGO que o runtime: recorte, não PAL
        ov("mais-longo-4pc", Math.round(ROCKY85 * 25 / 23.976), ROCKY85, L(1), I(0), false, false);
        v("tol 5632000", SourceVersion.tolMs(5632_000));
        v("tol 9000000", SourceVersion.tolMs(9000_000));
        // fit
        v("fit 5632000 5384000 23976", SourceVersion.fit(5632_000, 5384_000, 23976));
        v("fit 5460000 5384000 23976", SourceVersion.fit(5460_000, 5384_000, 23976));
        v("fit 5237000 5384000 23976", SourceVersion.fit(5237_000, 5384_000, 23976));
        v("fit 5614000 5384000 25000", SourceVersion.fit(5614_000, 5384_000, 25000));
        v("fit 5460000 0 23976", SourceVersion.fit(5460_000, 0, 23976));
        v("fit 100000 50000 0", SourceVersion.fit(100_000, 50_000, 0));
        v("fitExp 5632000 5460000", SourceVersion.fitExpected(5632_000, 5460_000));
        v("fitExp 5460000 5460000", SourceVersion.fitExpected(5460_000, 5460_000));
        v("fitExp 5460000 0", SourceVersion.fitExpected(5460_000, 0));
        // matriz e escolhas: fonte 0 = recorte de 2021 (5632 s), fonte 1 = 1985 (5460 s), fonte 2 = não sondada
        int[][] m = SourceVersion.matrix(L(REAL, 5460_000, 0), ends, fps, false);
        for (int i = 0; i < m.length; i++) v("matriz linha " + i, csv(m[i]));
        v("matriz serie", csv(SourceVersion.matrix(L(REAL), ends, fps, true)[0]));
        v("preferir", SourceVersion.preferCompatible(m, L(REAL, 5460_000, 0), ROCKY85, new boolean[]{true, true, true}));
        v("preferir-outro-pool", SourceVersion.preferCompatible(m, L(REAL, 5460_000, 0), ROCKY85, new boolean[]{true, false, true}));
        v("preferir-primeira-serve", SourceVersion.preferCompatible(SourceVersion.matrix(L(5460_000, REAL), ends, fps, false), L(5460_000, REAL), ROCKY85, new boolean[]{true, true}));
        v("subs-compativeis 0", csv(SourceVersion.compatibleSubs(m[0])));
        v("subs-compativeis 1", csv(SourceVersion.compatibleSubs(m[1])));
        v("melhor-legenda 1", SourceVersion.bestSub(m[1], new boolean[]{false, false, false, false, false}));
        v("melhor-legenda 1 hash", SourceVersion.bestSub(m[1], new boolean[]{false, false, true, false, false}));
        v("melhor-legenda 0", SourceVersion.bestSub(m[0], null));
        // posição
        v("pos 600000 5632000 5460000", SourceVersion.mapPosition(600_000, 5632_000, 5460_000));
        v("pos 600000 5632000 9000000", SourceVersion.mapPosition(600_000, 5632_000, 9000_000));
        v("pos 0", SourceVersion.mapPosition(0, 5632_000, 5460_000));
        // textos do motor
        v("txt recusa", SourceVersion.audioRefusedText("Sem confiança: o áudio não confirma esta legenda (pode ser de outra versão do filme). Tento de novo daqui a 45 s."));
        v("txt recusa2", SourceVersion.audioRefusedText("Já conferida pelo áudio: sem confiança nesta legenda (pode ser de outra versão do filme). Se estiver fora, usa os botões."));
        v("txt rede", SourceVersion.audioRefusedText("A rede não deu folga para conferir a legenda. Tento de novo daqui a pouco."));
        v("txt cortes", SourceVersion.audioRefusedText("A legenda parece ter cortes em relação ao filme: não mexi. Usa o ajuste manual."));
        v("txt certa", SourceVersion.audioAcceptedText("Legenda conferida pelo áudio: já estava certa."));
        v("txt acertada", SourceVersion.audioAcceptedText("Legenda acertada pelo áudio antes (+1,2 s)."));
        v("txt recusa-nao-certa", SourceVersion.audioAcceptedText("Sem confiança: o áudio não confirma esta legenda"));
        // marcas no nome
        String[][] nomes = {
            {"Rocky.IV.Rocky.vs.Drago.2021.1080p.BluRay.x264-GRP.mkv", "Rocky IV"},
            {"Rocky.IV.1985.1080p.BluRay.x264-GRP.mkv", "Rocky IV"},
            {"Blade.Runner.Final.Cut.2007.2160p.UHD", "Blade Runner"},
            {"Blade.Runner.Final.Cut.2007.2160p.UHD", "Blade Runner: The Final Cut"},
            {"Aliens.Directors.Cut.1986.1080p", "Aliens"},
            {"Aliens.Director's.Cut.1986.1080p", "Aliens"},
            {"Batman.v.Superman.2016.Ultimate.Edition.1080p", "Batman v Superman: Dawn of Justice"},
            {"Heat.1995.Extended.1080p", "Heat"},
            {"Avatar.2009.Remastered.4K", "Avatar"},
            {"Avatar.2009.1080p.WEB-DL", "Avatar"},
            {"Jaws.1975.IMAX.1080p", "Jaws"},
            {"Pulp Fiction (1994) 1080p [Uncut]", "Pulp Fiction"},
        };
        for (String[] n : nomes) v("marca " + n[0] + " / " + n[1], "[" + SourceVersion.versionMark(n[0], n[1]) + "]");
        // cabeçalhos
        v("mkv f32", HeaderDuration.parse(mkv(5460000.0, 1_000_000, false), mkv(5460000.0, 1_000_000, false).length));
        v("mkv f64 escala 1ms", HeaderDuration.parse(mkv(5632000.0, 1_000_000, true), mkv(5632000.0, 1_000_000, true).length));
        v("mkv f64 escala 1us", HeaderDuration.parse(mkv(5632000000.0, 1_000, true), mkv(5632000000.0, 1_000, true).length));
        v("mkv truncado", HeaderDuration.parse(mkv(5632000.0, 1_000_000, true), 20));
        v("mp4 moov-no-inicio", HeaderDuration.parse(mp4(true, 90000, 90000L * 5632, false), mp4(true, 90000, 90000L * 5632, false).length));
        v("mp4 v1", HeaderDuration.parse(mp4(true, 1000, 5460_000, true), mp4(true, 1000, 5460_000, true).length));
        v("mp4 moov-no-fim hint", HeaderDuration.mp4MoovOffset(mp4(false, 1000, 5460_000, false), mp4(false, 1000, 5460_000, false).length));
        v("mp4 moov-no-fim parse", HeaderDuration.parse(mp4(false, 1000, 5460_000, false), mp4(false, 1000, 5460_000, false).length));
        v("lixo", HeaderDuration.parse(new byte[64], 64));
        return out.toString();
    }

    public static void main(String[] a) throws Exception {
        String g = gerar();
        if (a.length > 0 && a[0].equals("conferir")) {
            String want = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(a[1])), "UTF-8");
            if (!want.equals(g)) { System.err.println("DIFERE"); String[] x = want.split("\n"), y = g.split("\n"); for (int i = 0; i < Math.max(x.length, y.length); i++) if (i >= x.length || i >= y.length || !x[i].equals(y[i])) System.err.println("esperado: " + (i < x.length ? x[i] : "-") + "\n obtido: " + (i < y.length ? y[i] : "-")); System.exit(1); }
            System.out.println("vetores iguais: " + g.split("\n").length + " linhas");
        } else System.out.print(g);
    }
}
