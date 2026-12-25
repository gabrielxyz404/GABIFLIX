package io.github.gabrielxyz404.gabiflix;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Texto da legenda EMBUTIDA no arquivo (faixa de texto de um MKV/WebM), lido SEM baixar o filme: o índice do Matroska (Cues) aponta para cada fala da faixa
 * (cluster + posição dentro dele) e cada fala é lida com um pedido pequeno (Range) ao arquivo ou ao servidor de streaming. Com o texto e os tempos o app
 * desenha a legenda ele mesmo (SubtitleOverlay) e a sincronização pelo áudio passa a funcionar como numa legenda baixada. É a mesma leitura do Mac (EmbeddedSubs.swift).
 *
 * Memória baixa (Fire TV Stick 4K Max: ARM de 32 bits, ~1,6 GB de RAM): o arquivo nunca é carregado; o índice (Cues) é lido em pedaços de 128 KB e só as
 * entradas da faixa escolhida ficam guardadas (quatro números por fala); cada fala é um pedido de 4 KB; poucas conexões ao mesmo tempo.
 *
 * Limites (ditos ao usuário, nunca em silêncio): só MKV/WebM; só faixas de TEXTO (SRT, ASS/SSA; as de imagem, PGS/VobSub, não têm texto); o arquivo precisa
 * ter as falas da faixa no índice (o mkvmerge e o ffmpeg põem). Sem isso a razão exata volta em Out.why.
 */
final class EmbeddedSubs {
    private EmbeddedSubs() {}

    /** fonte de bytes: até len bytes a partir de pos (menos no fim do arquivo); null se falhou (a razão fica em failure) */
    interface Src {
        byte[] read(long pos, int len);
        String failure();
        void close();
    }

    interface Cancel { boolean is(); }
    interface Say { void on(String s); }
    /** a legenda inteira, já com os tempos deste ficheiro, se houver uma fora do vídeo que bata com o índice (inícios em ms); null = lê-se a do vídeo fala a fala */
    interface Whole { String match(long[] indexStarts); }

    static final class Out {
        String srt;
        /** srt veio do Whole (um só pedido a outro servidor), não do vídeo */
        boolean whole;
        int cues;
        String why = "";
        String codec = "";
        String track = "";
        long ms;
        /** só em foreignStarts: início (ms) de cada fala da faixa de OUTRO idioma escolhida, em ordem; null se não deu */
        long[] starts;
        String lang = "";
        /** só para o teste de legendas (M1): a PT embutida que o player usaria. 0 = não li as faixas, 1 = o ficheiro não tem PT embutida, 2 = só "forçada", 3 = tem PT completa (texto ou imagem) */
        int ptEmb;
        /** só em foreignStarts(..., allTracks=true) (teste de legendas, modo verdade): TODAS as faixas de texto do ficheiro (também PT e forçadas) com os inícios das falas lidos do índice; sem texto */
        java.util.ArrayList<Trk> tracks = new java.util.ArrayList<>();
    }

    /** uma faixa de texto embutida (só metadados e inícios das falas; nunca o texto) */
    static final class Trk {
        String lang = "", codec = "";
        boolean forced, pt;
        long[] starts = new long[0];
    }

    // ---------------------------------------------------------------- fontes

    static final class FileSrc implements Src {
        private final RandomAccessFile f;
        private String fail = "";
        FileSrc(File file) throws IOException { f = new RandomAccessFile(file, "r"); }
        @Override public synchronized byte[] read(long pos, int len) {
            try {
                f.seek(Math.max(0, pos));
                byte[] b = new byte[len];
                int n = 0;
                while (n < len) { int r = f.read(b, n, len - n); if (r < 0) break; n += r; }
                if (n == 0) return null;
                return n == len ? b : Arrays.copyOf(b, n);
            } catch (IOException e) { fail = String.valueOf(e); return null; }
        }
        @Override public String failure() { return fail; }
        @Override public void close() { try { f.close(); } catch (IOException ignored) {} }
    }

    /** HTTP com Range (o servidor de streaming do serviço de origem, links diretos do debrid); segue redirecionamentos e lembra o destino final */
    static final class HttpSrc implements Src {
        private volatile String cur;
        private volatile String fail = "";
        private final String orig;
        HttpSrc(String url) { orig = url; }
        @Override public byte[] read(long pos, int len) {
            if (cur == null) cur = LinkCache.resolve(orig);
            byte[] b = readAt(pos, len);
            if (b != null || cur.equals(orig) || !fail.startsWith("HTTP ")) return b;
            LinkCache.drop(orig);   // o destino expirou
            cur = orig;
            return readAt(pos, len);
        }
        private byte[] readAt(long pos, int len) {
            String u = cur;
            for (int hop = 0; hop < 6; hop++) {
                HttpURLConnection c = null;
                boolean reuse = false;
                try {
                    c = (HttpURLConnection) new URL(u).openConnection();
                    c.setInstanceFollowRedirects(false);
                    c.setConnectTimeout(10_000);
                    c.setReadTimeout(20_000);
                    c.setRequestProperty("Range", "bytes=" + pos + "-" + (pos + len - 1));
                    c.setRequestProperty("Accept-Encoding", "identity");
                    c.setRequestProperty("User-Agent", "FramePlay");
                    int code = c.getResponseCode();
                    if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                        String loc = c.getHeaderField("Location");
                        if (loc == null) { fail = "redirecionamento sem destino"; return null; }
                        u = new URL(new URL(u), loc).toString();
                        continue;
                    }
                    if (code == 206 || (code == 200 && pos == 0)) {
                        if (!u.equals(cur)) cur = u;
                        InputStream in = c.getInputStream();
                        byte[] b = new byte[len];
                        int n = 0;
                        while (n < len) { int r = in.read(b, n, len - n); if (r < 0) break; n += r; }
                        reuse = code == 206 && c.getContentLength() >= 0 && c.getContentLength() <= len;   // a resposta toda foi lida: a conexão volta para o grupo
                        try { in.close(); } catch (IOException ignored) {}
                        if (n == 0) { fail = "resposta vazia"; return null; }
                        return n == len ? b : Arrays.copyOf(b, n);
                    }
                    fail = code == 200 ? "servidor sem suporte a Range" : code == 416 ? "além do fim do arquivo" : "HTTP " + code;
                    return null;
                } catch (IOException e) {
                    fail = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
                    return null;
                } finally {
                    if (c != null && !reuse) { try { c.disconnect(); } catch (Throwable ignored) {} }
                }
            }
            fail = "redirecionamentos demais";
            return null;
        }
        @Override public String failure() { return fail; }
        @Override public void close() {}
    }

    /** a fonte certa para o endereço do filme (arquivo local ou HTTP); null se não for suportado */
    static Src source(String url) {
        if (url == null) return null;
        try {
            String l = url.toLowerCase(java.util.Locale.ROOT);
            if (l.startsWith("http://") || l.startsWith("https://")) return new HttpSrc(url);
            if (l.startsWith("file:")) return new FileSrc(new File(android.net.Uri.parse(url).getPath()));
            if (url.startsWith("/")) return new FileSrc(new File(url));
        } catch (Throwable ignored) {}
        return null;
    }

    // ---------------------------------------------------------------- EBML

    private static final int ID_EBML = 0x1A45DFA3, ID_SEGMENT = 0x18538067, ID_SEEKHEAD = 0x114D9B74, ID_SEEK = 0x4DBB, ID_SEEK_ID = 0x53AB, ID_SEEK_POS = 0x53AC;
    private static final int ID_INFO = 0x1549A966, ID_SCALE = 0x2AD7B1, ID_TRACKS = 0x1654AE6B, ID_ENTRY = 0xAE, ID_NUMBER = 0xD7, ID_TYPE = 0x83, ID_CODEC = 0x86;
    private static final int ID_LANG = 0x22B59C, ID_LANG_BCP = 0x22B59D, ID_NAME = 0x536E, ID_FORCED = 0x55AA;
    private static final int ID_CUES = 0x1C53BB6B, ID_CUE_POINT = 0xBB, ID_CUE_TIME = 0xB3, ID_CUE_POS = 0xB7, ID_CUE_TRACK = 0xF7, ID_CUE_CLUSTER = 0xF1, ID_CUE_REL = 0xF0, ID_CUE_DUR = 0xB2;
    private static final int ID_CLUSTER = 0x1F43B675, ID_BLOCK_GROUP = 0xA0, ID_BLOCK = 0xA1, ID_SIMPLE = 0xA3, ID_BLOCK_DUR = 0x9B;

    private static final class Head { int id; long size; int hl; boolean unknown; }

    /** id (com os bits de tamanho, como no arquivo) em b[p]; devolve {valor, bytes} ou null */
    private static long[] readId(byte[] b, int p) {
        if (p < 0 || p >= b.length) return null;
        int f = b[p] & 0xFF, l = 1, m = 0x80;
        while (l <= 4 && (f & m) == 0) { l++; m >>= 1; }
        if (l > 4 || p + l > b.length) return null;
        long v = 0;
        for (int i = 0; i < l; i++) v = (v << 8) | (b[p + i] & 0xFF);
        return new long[]{v, l};
    }

    /** tamanho em b[p]: {valor, bytes usados, 1 se desconhecido} ou null */
    private static long[] readSize(byte[] b, int p) {
        if (p < 0 || p >= b.length) return null;
        int f = b[p] & 0xFF, l = 1, m = 0x80;
        while (l <= 8 && (f & m) == 0) { l++; m >>= 1; }
        if (l > 8 || p + l > b.length) return null;
        long v = f & (m - 1);
        for (int i = 1; i < l; i++) v = (v << 8) | (b[p + i] & 0xFF);
        long allOnes = (1L << (7 * l)) - 1;
        return new long[]{v, l, v == allOnes ? 1 : 0};
    }

    private static Head head(byte[] b, int p) {
        long[] id = readId(b, p);
        if (id == null) return null;
        long[] sz = readSize(b, p + (int) id[1]);
        if (sz == null) return null;
        Head h = new Head();
        h.id = (int) id[0];
        h.size = sz[0];
        h.hl = (int) (id[1] + sz[1]);
        h.unknown = sz[2] == 1;
        return h;
    }

    private static long uint(byte[] b, int p, int n) {
        long v = 0;
        for (int i = 0; i < Math.min(n, 8) && p + i < b.length; i++) v = (v << 8) | (b[p + i] & 0xFF);
        return v;
    }

    private static String str(byte[] b, int p, int n) {
        int e = Math.min(b.length, p + n);
        if (p >= e) return "";
        while (e > p && b[e - 1] == 0) e--;
        return new String(b, p, e - p, StandardCharsets.UTF_8);
    }

    /** filhos de um elemento já em memória: {id, posição do corpo, tamanho do corpo} */
    private static ArrayList<long[]> children(byte[] b, int from, int to) {
        ArrayList<long[]> out = new ArrayList<>();
        int p = from;
        int end = Math.min(to, b.length);
        while (p < end) {
            Head h = head(b, p);
            if (h == null) break;
            int body = p + h.hl;
            long sz = h.unknown ? end - body : Math.min(h.size, (long) (end - body));
            if (sz < 0) break;
            out.add(new long[]{h.id, body, sz});
            p = body + (int) sz;
        }
        return out;
    }

    private static final int ID_CHAPTERS = 0x1043A770, ID_EDITION = 0x45B9, ID_ATOM = 0xB6, ID_ATOM_START = 0x91, ID_ATOM_HIDDEN = 0x98, ID_ATOM_DISPLAY = 0x80, ID_ATOM_STRING = 0x85;

    /** os capítulos de um MKV: {String[] nomes, long[] inícios em ms}; null se não há ou não é MKV. O motor da Fire TV (Media3) não os mostra. Lê só o começo do ficheiro. */
    static Object[] chapters(Src src) {
        byte[] b0 = src.read(0, 256 * 1024);
        Head eh = b0 == null ? null : head(b0, 0);
        if (eh == null || eh.id != ID_EBML) return null;
        int seg = (int) Math.min(Integer.MAX_VALUE, eh.size + eh.hl);
        Head sh = head(b0, seg);
        if (sh == null || sh.id != ID_SEGMENT) return null;
        final long base = seg + sh.hl;
        long pos = -1, len = 0, seek = -1, q = base;
        for (int n = 0; n < 64 && pos < 0; n++) {
            byte[] hb = readAt(src, b0, q, 16);
            Head h = hb == null ? null : head(hb, 0);
            if (h == null || h.id == ID_CLUSTER || h.unknown) break;
            if (h.id == ID_CHAPTERS) { pos = q + h.hl; len = h.size; }
            else if (h.id == ID_SEEKHEAD) {
                byte[] bb = readAt(src, b0, q + h.hl, (int) Math.min(h.size, 64 * 1024));
                if (bb != null) for (long[] e : children(bb, 0, bb.length)) if (e[0] == ID_SEEK) {
                    long id = 0, sp = -1;
                    for (long[] c : children(bb, (int) e[1], (int) (e[1] + e[2]))) {
                        if (c[0] == ID_SEEK_ID) id = uint(bb, (int) c[1], (int) c[2]);
                        if (c[0] == ID_SEEK_POS) sp = uint(bb, (int) c[1], (int) c[2]);
                    }
                    if (id == ID_CHAPTERS) seek = sp;
                }
            }
            q += h.hl + h.size;
        }
        if (pos < 0 && seek >= 0) {
            byte[] hb = readAt(src, b0, base + seek, 16);
            Head h = hb == null ? null : head(hb, 0);
            if (h != null && h.id == ID_CHAPTERS) { pos = base + seek + h.hl; len = h.size; }
        }
        byte[] cb = pos < 0 ? null : readAt(src, b0, pos, (int) Math.min(len, 256 * 1024));
        if (cb == null) return null;
        ArrayList<String> names = new ArrayList<>();
        ArrayList<Long> starts = new ArrayList<>();
        for (long[] ed : children(cb, 0, cb.length)) {
            if (ed[0] != ID_EDITION) continue;
            for (long[] at : children(cb, (int) ed[1], (int) (ed[1] + ed[2]))) {
                if (at[0] != ID_ATOM) continue;
                long start = 0; boolean hidden = false; String name = "";
                for (long[] c : children(cb, (int) at[1], (int) (at[1] + at[2]))) {
                    if (c[0] == ID_ATOM_START) start = uint(cb, (int) c[1], (int) c[2]) / 1_000_000;
                    else if (c[0] == ID_ATOM_HIDDEN) hidden = uint(cb, (int) c[1], (int) c[2]) != 0;
                    else if (c[0] == ID_ATOM_DISPLAY && name.isEmpty()) for (long[] d : children(cb, (int) c[1], (int) (c[1] + c[2]))) if (d[0] == ID_ATOM_STRING) name = str(cb, (int) d[1], (int) d[2]);
                }
                if (!hidden) { names.add(name); starts.add(start); }
            }
            break;   // a primeira edição é a que os leitores mostram
        }
        if (names.isEmpty()) return null;
        long[] st = new long[starts.size()];
        for (int i = 0; i < st.length; i++) st[i] = starts.get(i);
        return new Object[]{names.toArray(new String[0]), st};
    }

    private static final class Track {
        int number, type;
        String codec = "", lang = "", name = "";
        boolean forced;
        boolean isText() { return codec.startsWith("S_TEXT"); }
        boolean isPt() {
            String l = lang.toLowerCase(java.util.Locale.ROOT);
            if (l.equals("por") || l.equals("pob") || l.startsWith("pt")) return true;
            String n = name.toLowerCase(java.util.Locale.ROOT);
            return n.contains("portug") || n.contains("brazil") || n.contains("brasil") || n.contains("pt-br");
        }
    }

    // ---------------------------------------------------------------- leitura

    /** pedaço do arquivo em memória (janela deslizante sobre o índice) */
    private static final class Win {
        final Src src;
        byte[] buf = new byte[0];
        long start = 0;
        Win(Src s) { src = s; }
        /** garante [pos, pos+need) na janela, lendo um pedaço de pelo menos `chunk` bytes; false se não deu */
        boolean ensure(long pos, int need, int chunk) {
            if (pos >= start && pos + need <= start + buf.length) return true;
            byte[] d = src.read(pos, Math.max(need, chunk));
            if (d == null || d.length < need) return false;
            buf = d;
            start = pos;
            return true;
        }
        int at(long pos) { return (int) (pos - start); }
    }

    /**
     * Lê a faixa de texto de ordem `ordinal` (entre as faixas de legenda do arquivo, na ordem do arquivo; o libVLC lista na mesma ordem); se ela não for
     * em português e houver uma única de texto em português, usa essa. cancel: true para parar; deadlineUptime: limite (SystemClock.uptimeMillis).
     */
    static Out extract(final Src src, int ordinal, final Cancel cancel, final long deadlineUptime, final int workers, final Say log) {
        final Out out = new Out();
        final long t0 = android.os.SystemClock.uptimeMillis();
        try {
            return extract0(src, ordinal, cancel, deadlineUptime, workers, log, out, t0);
        } catch (Throwable t) {
            out.srt = null;
            out.why = "erro ao ler a legenda do vídeo (" + t.getClass().getSimpleName() + ")";
            out.ms = android.os.SystemClock.uptimeMillis() - t0;
            return out;
        }
    }

    /** ordinal especial de extract(): "a faixa de texto em inglês completa" (a que a tradução no aparelho traduz) */
    static final int ORDINAL_ENGLISH = -2;

    /** o texto (SRT) da legenda inglesa embutida no MKV, lido pelo índice sem baixar o filme; Out.srt = null e Out.why dizem o porquê quando não dá (não MKV, sem inglês, só imagem, sem índice) */
    static Out extractEnglish(final Src src, final Cancel cancel, final long deadlineUptime, final Say log, final Whole whole, final Cancel hold) {
        final Out out = new Out();
        final long t0 = android.os.SystemClock.uptimeMillis();
        try {
            // uma só ligação e com pausas: é o mesmo servidor que está a enviar o filme (centenas de pedidos seguidos podem fazê-lo cortar o vídeo)
            return extract0(src, ORDINAL_ENGLISH, cancel, deadlineUptime, 1, log, out, t0, false, false, whole, hold, GENTLE_MS);
        } catch (Throwable t) {
            out.srt = null;
            out.why = "erro ao ler a legenda do vídeo (" + t.getClass().getSimpleName() + ")";
            out.ms = android.os.SystemClock.uptimeMillis() - t0;
            return out;
        }
    }

    /** espera entre duas falas na leitura suave */
    static final long GENTLE_MS = 150;

    /** o servidor queixou-se (4xx/5xx): insistir pode fazê-lo cortar também o filme */
    static boolean refused(String failure) { return failure != null && failure.matches("HTTP [45]\\d\\d") && !failure.equals("HTTP 416"); }

    private static Out fail(Out out, long t0, String why) {
        out.srt = null;
        out.why = why;
        out.ms = android.os.SystemClock.uptimeMillis() - t0;
        return out;
    }

    /**
     * REFERÊNCIA DE TEMPO BARATA: os inícios das falas da melhor faixa de texto em OUTRO idioma que o MKV traz (inglês de preferência), lidos só do índice (Cues),
     * sem ler nenhuma fala (alguns centenas de KB em pedaços de 128 KB, uma conexão, sem texto). Os tempos são os do arquivo exato que se está tocando; servem
     * de referência de tempo para alinhar a legenda PT baixada (texto contra texto), como a referência do hash. Out.starts = null e Out.why dizem o porquê quando não dá.
     */
    static Out foreignStarts(final Src src, final Cancel cancel, final long deadlineUptime, final Say log) { return foreignStarts(src, cancel, deadlineUptime, log, false); }

    /** allTracks=true (só o modo verdade do teste de legendas): além do que o player faz (a melhor de outro idioma, que continua a ser a escolhida), devolve em Out.tracks os inícios de TODAS as faixas de texto */
    static Out foreignStarts(final Src src, final Cancel cancel, final long deadlineUptime, final Say log, final boolean allTracks) {
        final Out out = new Out();
        final long t0 = android.os.SystemClock.uptimeMillis();
        try {
            return extract0(src, -1, cancel, deadlineUptime, 1, log, out, t0, true, allTracks, null, null, 0);
        } catch (Throwable t) {
            out.starts = null;
            out.why = "erro ao ler o índice da legenda do vídeo (" + t.getClass().getSimpleName() + ")";
            out.ms = android.os.SystemClock.uptimeMillis() - t0;
            return out;
        }
    }

    private static Out extract0(final Src src, int ordinal, final Cancel cancel, final long deadlineUptime, int workers, final Say log, final Out out, final long t0) {
        return extract0(src, ordinal, cancel, deadlineUptime, workers, log, out, t0, false, false, null, null, 0);
    }

    private static Out extract0(final Src src, int ordinal, final Cancel cancel, final long deadlineUptime, int workers, final Say log, final Out out, final long t0, final boolean startsOnly, final boolean allTracks,
                                final Whole whole, final Cancel hold, final long paceMs) {
        byte[] b0 = src.read(0, 256 * 1024);
        if (b0 == null) return fail(out, t0, "não consegui ler o começo do arquivo (" + src.failure() + ")");
        Head eh = head(b0, 0);
        if (eh == null || eh.id != ID_EBML) return fail(out, t0, "o arquivo não é MKV (só MKV/WebM tem a legenda lida)");
        int segPos = (int) Math.min(Integer.MAX_VALUE, eh.size + eh.hl);
        Head sh = head(b0, segPos);
        if (sh == null || sh.id != ID_SEGMENT) return fail(out, t0, "MKV sem segmento");
        final long segStart = segPos + sh.hl;

        // elementos de nível 1 antes do primeiro cluster
        long tracksPos = -1, infoPos = -1, cuesPos = -1;
        long tracksLen = 0, infoLen = 0, cuesLen = 0;
        long seekTracks = -1, seekInfo = -1, seekCues = -1;
        long q = segStart;
        for (int n = 0; n < 64; n++) {
            byte[] hb = readAt(src, b0, q, 16);
            Head h = hb == null ? null : head(hb, 0);
            if (h == null || h.id == ID_CLUSTER || h.unknown) break;
            long body = q + h.hl;
            if (h.id == ID_SEEKHEAD) {
                byte[] bb = readAt(src, b0, body, (int) Math.min(h.size, 64 * 1024));
                if (bb != null) for (long[] e : children(bb, 0, bb.length)) {
                    if (e[0] != ID_SEEK) continue;
                    long sid = 0, spos = -1;
                    for (long[] c : children(bb, (int) e[1], (int) (e[1] + e[2]))) {
                        if (c[0] == ID_SEEK_ID) sid = uint(bb, (int) c[1], (int) c[2]);
                        if (c[0] == ID_SEEK_POS) spos = uint(bb, (int) c[1], (int) c[2]);
                    }
                    if (spos >= 0 && sid == ID_TRACKS) seekTracks = spos;
                    if (spos >= 0 && sid == ID_INFO) seekInfo = spos;
                    if (spos >= 0 && sid == ID_CUES) seekCues = spos;
                }
            } else if (h.id == ID_TRACKS) { tracksPos = body; tracksLen = h.size; }
            else if (h.id == ID_INFO) { infoPos = body; infoLen = h.size; }
            else if (h.id == ID_CUES) { cuesPos = body; cuesLen = h.size; }
            q = body + h.size;
        }
        if (tracksPos < 0 && seekTracks >= 0) {
            byte[] hb = src.read(segStart + seekTracks, 16);
            Head h = hb == null ? null : head(hb, 0);
            if (h != null && h.id == ID_TRACKS) { tracksPos = segStart + seekTracks + h.hl; tracksLen = h.size; }
        }
        if (infoPos < 0 && seekInfo >= 0) {
            byte[] hb = src.read(segStart + seekInfo, 16);
            Head h = hb == null ? null : head(hb, 0);
            if (h != null && h.id == ID_INFO) { infoPos = segStart + seekInfo + h.hl; infoLen = h.size; }
        }
        if (cuesPos < 0 && seekCues >= 0) {
            byte[] hb = src.read(segStart + seekCues, 16);
            Head h = hb == null ? null : head(hb, 0);
            if (h != null && h.id == ID_CUES) { cuesPos = segStart + seekCues + h.hl; cuesLen = h.size; }
        }
        byte[] tb = tracksPos < 0 ? null : readAt(src, b0, tracksPos, (int) Math.min(tracksLen, 4_000_000L));
        if (tb == null) return fail(out, t0, "MKV sem lista de faixas");

        long scaleNs = 1_000_000;
        if (infoPos >= 0) {
            byte[] ib = readAt(src, b0, infoPos, (int) Math.min(infoLen, 100_000L));
            if (ib != null) for (long[] e : children(ib, 0, ib.length)) if (e[0] == ID_SCALE) scaleNs = Math.max(1, uint(ib, (int) e[1], (int) e[2]));
        }

        ArrayList<Track> tracks = new ArrayList<>();
        for (long[] e : children(tb, 0, tb.length)) {
            if (e[0] != ID_ENTRY) continue;
            Track t = new Track();
            for (long[] c : children(tb, (int) e[1], (int) (e[1] + e[2]))) {
                int p = (int) c[1], l = (int) c[2];
                switch ((int) c[0]) {
                    case ID_NUMBER: t.number = (int) uint(tb, p, l); break;
                    case ID_TYPE: t.type = (int) uint(tb, p, l); break;
                    case ID_CODEC: t.codec = str(tb, p, l); break;
                    case ID_LANG: if (t.lang.isEmpty() || t.lang.equals("eng")) t.lang = str(tb, p, l); break;
                    case ID_LANG_BCP: t.lang = str(tb, p, l); break;
                    case ID_NAME: t.name = str(tb, p, l); break;
                    case ID_FORCED: t.forced = uint(tb, p, l) != 0; break;
                    default: break;
                }
            }
            tracks.add(t);
        }
        ArrayList<Track> subs = new ArrayList<>();
        for (Track t : tracks) if (t.type == 17) subs.add(t);
        out.ptEmb = ptEmbedded(subs);
        if (subs.isEmpty()) return fail(out, t0, "o arquivo não tem faixas de legenda");
        if (startsOnly) return foreignStarts0(src, subs, cuesPos, cuesLen, scaleNs, cancel, deadlineUptime, log, out, t0, allTracks);
        Track pick = ordinal >= 0 && ordinal < subs.size() ? subs.get(ordinal) : null;
        if (ordinal == ORDINAL_ENGLISH) {
            // tradução no aparelho: a faixa de texto em inglês completa (nunca "forçada", letreiros, canções ou comentários)
            pick = null;
            for (Track t : subs) {
                String n = t.name.toLowerCase(java.util.Locale.ROOT);
                if (!t.isText() || !isEng(t) || t.forced || n.contains("forced") || n.contains("forçad") || n.contains("foreign") || n.contains("sign") || n.contains("song") || n.contains("commentary")) continue;
                pick = t;   // a primeira faixa inglesa completa ("English [CC]" serve)
                break;
            }
            if (pick == null) return fail(out, t0, "o arquivo não tem legenda de texto em inglês");
        } else if (pick == null || !pick.isPt()) {
            ArrayList<Track> pts = new ArrayList<>();
            for (Track t : subs) if (t.isPt() && t.isText()) pts.add(t);
            if (pts.size() == 1) pick = pts.get(0);
            else if (pick == null) {
                for (Track t : pts) if (!t.forced) { pick = t; break; }
                if (pick == null && !pts.isEmpty()) pick = pts.get(0);
            }
        }
        if (pick == null) return fail(out, t0, "não achei a faixa de legenda no arquivo");
        final Track tr = pick;
        out.codec = tr.codec;
        out.track = tr.name.isEmpty() ? tr.lang : tr.name;
        if (!tr.isText()) return fail(out, t0, "a legenda do vídeo é em imagem (" + tr.codec + "): não tem texto para ler");
        if (cuesPos < 0) return fail(out, t0, "o MKV não tem índice (Cues): não dá para achar as falas sem ler o filme todo");
        if (cuesLen > 96_000_000L) return fail(out, t0, "o índice do MKV é grande demais (" + (cuesLen >> 20) + " MB)");

        // ---- as falas da faixa no índice (Cues), em pedaços: só quatro números por fala ficam guardados
        long[] eT = new long[1024], eC = new long[1024], eR = new long[1024], eD = new long[1024];
        int ne = 0;
        Win w = new Win(src);
        long p = cuesPos, end = cuesPos + cuesLen;
        while (p < end) {
            if (cancel.is()) return fail(out, t0, "cancelado");
            if (!w.ensure(p, (int) Math.min(16, end - p), 128 * 1024)) return fail(out, t0, "não consegui ler o índice do MKV (" + src.failure() + ")");
            Head h = head(w.buf, w.at(p));
            if (h == null) break;
            long body = p + h.hl;
            if (h.unknown) break;
            if (h.id == ID_CUE_POINT && h.size <= 64 * 1024) {
                if (!w.ensure(body, (int) h.size, 128 * 1024)) return fail(out, t0, "não consegui ler o índice do MKV (" + src.failure() + ")");
                int bp = w.at(body);
                long time = 0;
                for (long[] c : children(w.buf, bp, bp + (int) h.size)) {
                    if (c[0] == ID_CUE_TIME) time = uint(w.buf, (int) c[1], (int) c[2]);
                    if (c[0] != ID_CUE_POS) continue;
                    int tn = 0;
                    long cluster = -1, rel = -1, dur = 0;
                    for (long[] x : children(w.buf, (int) c[1], (int) (c[1] + c[2]))) {
                        if (x[0] == ID_CUE_TRACK) tn = (int) uint(w.buf, (int) x[1], (int) x[2]);
                        if (x[0] == ID_CUE_CLUSTER) cluster = uint(w.buf, (int) x[1], (int) x[2]);
                        if (x[0] == ID_CUE_REL) rel = uint(w.buf, (int) x[1], (int) x[2]);
                        if (x[0] == ID_CUE_DUR) dur = uint(w.buf, (int) x[1], (int) x[2]);
                    }
                    if (tn == tr.number && cluster >= 0 && ne < 400_000) {
                        if (ne == eT.length) { int nl = ne * 2; eT = Arrays.copyOf(eT, nl); eC = Arrays.copyOf(eC, nl); eR = Arrays.copyOf(eR, nl); eD = Arrays.copyOf(eD, nl); }
                        eT[ne] = time; eC[ne] = cluster; eR[ne] = rel; eD[ne] = dur; ne++;
                    }
                }
            }
            p = body + h.size;
        }
        w.buf = new byte[0];
        log.on("EMBUTIDA faixa " + tr.number + " " + tr.codec + " lang=" + tr.lang + " falas no índice: " + ne);
        if (ne < 40) return fail(out, t0, ne == 0 ? "o índice do MKV não lista as falas da legenda (sem como achá-las sem ler o filme todo)" : "poucas falas no índice da legenda (" + ne + ")");
        if (cancel.is()) return fail(out, t0, "cancelado");

        if (whole != null) {
            long[] st = new long[ne];
            for (int i = 0; i < ne; i++) st[i] = eT[i] * scaleNs / 1_000_000L;
            Arrays.sort(st);
            String s = whole.match(st);
            if (s != null) {
                out.srt = s; out.whole = true; out.cues = SubtitleAlign.cueStarts(s).length;
                out.ms = android.os.SystemClock.uptimeMillis() - t0;
                return out;
            }
            if (cancel.is()) return fail(out, t0, "cancelado");
        }

        // ---- cada fala: um pedido pequeno. O cabeçalho do cluster costuma ter o mesmo tamanho em todos: aprende no primeiro e confere em cada leitura
        final int count = ne;
        final long[] fT = eT, fC = eC, fR = eR, fD = eD;
        final long fScale = scaleNs;
        final int trackNo = tr.number;
        final boolean isAss = tr.codec.contains("ASS") || tr.codec.contains("SSA");
        final long[] gStart = new long[count], gEnd = new long[count];
        final String[] gText = new String[count];
        final int[] guessHl = {0};
        final AtomicInteger next = new AtomicInteger(), bad = new AtomicInteger();
        final boolean[] timedOut = {false}, refused = {false};
        Thread[] th = new Thread[Math.max(1, workers)];
        for (int wi = 0; wi < th.length; wi++) {
            th[wi] = new Thread(() -> {
                int i;
                while ((i = next.getAndIncrement()) < count) {
                    if (cancel.is() || refused[0]) return;
                    if (paceMs > 0) {
                        try {
                            Thread.sleep(paceMs);
                            while (hold != null && hold.is() && !cancel.is() && android.os.SystemClock.uptimeMillis() < deadlineUptime) Thread.sleep(500);   // o filme está a encher o buffer: a rede é dele
                        } catch (InterruptedException e) { return; }
                        if (cancel.is()) return;
                    }
                    if (android.os.SystemClock.uptimeMillis() > deadlineUptime) { timedOut[0] = true; return; }
                    boolean ok = false;
                    for (int attempt = 0; attempt < 4 && !ok; attempt++) {
                        if (attempt > 1) {   // a rede falhou (o filme a encher): espera e repete, em vez de dar a fala por ilegível
                            try { Thread.sleep(700L * attempt); } catch (InterruptedException e) { return; }
                            if (cancel.is()) return;
                        }
                        int hl;
                        if (attempt == 0 && guessHl[0] > 0) hl = guessHl[0];
                        else {
                            byte[] ch = src.read(segStart + fC[i], 16);
                            Head h = ch == null ? null : head(ch, 0);
                            if (ch == null && !refused(src.failure())) continue;
                            if (h == null || h.id != ID_CLUSTER) break;
                            hl = h.hl;
                            if (guessHl[0] == 0) guessHl[0] = hl;
                        }
                        byte[] blk = src.read(segStart + fC[i] + hl + Math.max(0, fR[i]), 4096);
                        if (blk == null) { if (refused(src.failure())) break; continue; }
                        Object[] r = parseBlock(blk, trackNo);
                        if (r == null) { if (attempt == 0) { guessHl[0] = 0; continue; } break; }
                        long start = fT[i] * fScale / 1_000_000L;
                        long bd = (Long) r[1];
                        long durTicks = bd >= 0 ? bd : (fD[i] > 0 ? fD[i] : 3000L * 1_000_000L / fScale);
                        gStart[i] = start;
                        gEnd[i] = start + Math.max(300, durTicks * fScale / 1_000_000L);
                        gText[i] = (String) r[0];
                        ok = true;
                    }
                    if (!ok && paceMs > 0 && refused(src.failure())) { refused[0] = true; return; }
                    if (!ok) { if (bad.incrementAndGet() > 30 && bad.get() * 4 > count) return; }
                }
            }, "gf-embsubs");
            th[wi].setPriority(Thread.MIN_PRIORITY);
            th[wi].start();
        }
        for (Thread t : th) { try { t.join(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return fail(out, t0, "cancelado"); } }
        if (cancel.is()) return fail(out, t0, "cancelado");
        if (refused[0]) return fail(out, t0, "o servidor do vídeo recusou a leitura (" + src.failure() + "); parou logo para não prejudicar o filme");
        if (timedOut[0]) return fail(out, t0, "a leitura da legenda do vídeo demorou demais (" + (android.os.SystemClock.uptimeMillis() - t0) / 1000 + " s)");
        if (bad.get() > 30 && bad.get() * 4 > count) return fail(out, t0, "o índice do MKV não bate com o conteúdo (" + bad.get() + " de " + count + " falas ilegíveis, " + src.failure() + ")");

        // ---- texto -> SRT
        ArrayList<Object[]> items = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        for (int i = 0; i < count; i++) {
            if (gText[i] == null) continue;
            String t = gText[i].replace("\r\n", "\n").replace('\r', '\n');
            if (isAss) {
                // "ReadOrder,Layer,Style,Name,MarginL,MarginR,MarginV,Effect,Text": o texto vem depois da 8ª vírgula
                int commas = 0, idx = 0;
                while (idx < t.length() && commas < 8) { if (t.charAt(idx) == ',') commas++; idx++; }
                if (commas == 8) t = t.substring(idx);
                t = t.replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " ").replaceAll("\\{[^}]*\\}", "");
            }
            t = t.trim();
            if (t.isEmpty()) continue;
            if (!seen.add(gStart[i] + "|" + t)) continue;
            items.add(new Object[]{gStart[i], gEnd[i], t});
        }
        java.util.Collections.sort(items, (a, b) -> Long.compare((Long) a[0], (Long) b[0]));
        if (items.size() < 40) return fail(out, t0, "poucas falas legíveis na legenda do vídeo (" + items.size() + ")");
        StringBuilder sb = new StringBuilder(items.size() * 80);
        for (int i = 0; i < items.size(); i++) {
            Object[] it = items.get(i);
            sb.append(i + 1).append('\n').append(ts((Long) it[0])).append(" --> ").append(ts((Long) it[1])).append('\n').append((String) it[2]).append("\n\n");
        }
        out.srt = sb.toString();
        out.cues = items.size();
        out.ms = android.os.SystemClock.uptimeMillis() - t0;
        return out;
    }

    /** a mesma regra do player (PlayerActivity.findEmbeddedPt): a primeira faixa PT que não seja "forçada" vale; só forçadas = 2; nenhuma = 1 */
    private static int ptEmbedded(ArrayList<Track> subs) {
        boolean forced = false;
        for (Track t : subs) {
            if (!t.isPt()) continue;
            String n = t.name.toLowerCase(java.util.Locale.ROOT);
            if (t.forced || n.contains("forced") || n.contains("forçad") || n.contains("forcad") || n.contains("foreign")) forced = true;
            else return 3;
        }
        return forced ? 2 : 1;
    }

    private static boolean isEng(Track t) { String l = t.lang.toLowerCase(java.util.Locale.ROOT); return l.equals("eng") || l.startsWith("en"); }

    private static Out foreignStarts0(Src src, ArrayList<Track> subs, long cuesPos, long cuesLen, long scaleNs, Cancel cancel, long deadlineUptime, Say log, Out out, long t0, boolean all) {
        // candidatas: texto, de outro idioma que não o português, nem "forçada" (só falas estrangeiras) nem de letreiros/canções
        // (all = só o modo verdade: lê também as outras faixas de texto, mas a escolha da "melhor" só olha para as candidatas de sempre)
        ArrayList<Track> cand = new ArrayList<>();
        ArrayList<Track> rd = new ArrayList<>();
        ArrayList<Boolean> isCand = new ArrayList<>();
        for (Track t : subs) {
            String n = t.name.toLowerCase(java.util.Locale.ROOT);
            boolean c = t.isText() && !t.isPt() && !t.forced && !n.contains("forced") && !n.contains("sign") && !n.contains("song") && !n.contains("commentary");
            if (c) cand.add(t);
            if (c || (all && t.isText())) { rd.add(t); isCand.add(c); }
        }
        if (cand.isEmpty() && !all) return fail(out, t0, "o arquivo não tem legenda de texto em outro idioma");
        if (rd.isEmpty()) return fail(out, t0, "o arquivo não tem legenda de texto em outro idioma");
        if (cuesPos < 0) return fail(out, t0, "o MKV não tem índice (Cues)");
        if (cuesLen > 24_000_000L) return fail(out, t0, "o índice do MKV é grande demais para ler só os tempos (" + (cuesLen >> 20) + " MB)");
        long[][] ts = new long[rd.size()][];
        int[] nt = new int[rd.size()];
        for (int i = 0; i < ts.length; i++) ts[i] = new long[512];
        Win w = new Win(src);
        long p = cuesPos, end = cuesPos + cuesLen;
        while (p < end) {
            if (cancel.is()) return fail(out, t0, "cancelado");
            if (android.os.SystemClock.uptimeMillis() > deadlineUptime) return fail(out, t0, "a leitura do índice demorou demais");
            if (!w.ensure(p, (int) Math.min(16, end - p), 128 * 1024)) return fail(out, t0, "não consegui ler o índice do MKV (" + src.failure() + ")");
            Head h = head(w.buf, w.at(p));
            if (h == null) break;
            long body = p + h.hl;
            if (h.unknown) break;
            if (h.id == ID_CUE_POINT && h.size <= 64 * 1024) {
                if (!w.ensure(body, (int) h.size, 128 * 1024)) return fail(out, t0, "não consegui ler o índice do MKV (" + src.failure() + ")");
                int bp = w.at(body);
                long time = 0;
                for (long[] c : children(w.buf, bp, bp + (int) h.size)) {
                    if (c[0] == ID_CUE_TIME) time = uint(w.buf, (int) c[1], (int) c[2]);
                    if (c[0] != ID_CUE_POS) continue;
                    for (long[] x : children(w.buf, (int) c[1], (int) (c[1] + c[2]))) {
                        if (x[0] != ID_CUE_TRACK) continue;
                        int tn = (int) uint(w.buf, (int) x[1], (int) x[2]);
                        for (int i = 0; i < ts.length; i++) if (rd.get(i).number == tn && nt[i] < 400_000) {
                            if (nt[i] == ts[i].length) ts[i] = Arrays.copyOf(ts[i], nt[i] * 2);
                            ts[i][nt[i]++] = time * scaleNs / 1_000_000L;
                        }
                    }
                }
            }
            p = body + h.size;
        }
        w.buf = new byte[0];
        // a melhor: a mais cheia; inglês ganha se tiver pelo menos 70% das falas da mais cheia (as outras línguas do mesmo filme têm tempos parecidos, mas o inglês é o mais comum)
        int best = -1, max = 0;
        if (all) for (int i = 0; i < nt.length; i++) { Trk k = new Trk(); k.lang = rd.get(i).lang; k.codec = rd.get(i).codec; k.forced = rd.get(i).forced; k.pt = rd.get(i).isPt(); k.starts = Arrays.copyOf(ts[i], nt[i]); Arrays.sort(k.starts); out.tracks.add(k); }
        for (int i = 0; i < nt.length; i++) if (isCand.get(i)) max = Math.max(max, nt[i]);
        for (int i = 0; i < nt.length; i++) {
            if (!isCand.get(i) || nt[i] < 80 || nt[i] < 0.5 * max) continue;
            if (best < 0 || isEng(rd.get(i)) && !isEng(rd.get(best)) || isEng(rd.get(i)) == isEng(rd.get(best)) && nt[i] > nt[best]) best = i;
        }
        log.on("EMBUTIDA tempos: faixas de outro idioma " + cand.size() + ", falas no índice " + Arrays.toString(nt));
        if (best < 0) return fail(out, t0, max == 0 ? "o índice do MKV não lista as falas da legenda de outro idioma" : "poucas falas no índice da legenda de outro idioma (" + max + ")");
        long[] st = Arrays.copyOf(ts[best], nt[best]);
        Arrays.sort(st);
        out.starts = st;
        out.lang = rd.get(best).lang;
        out.codec = rd.get(best).codec;
        out.track = rd.get(best).name.isEmpty() ? rd.get(best).lang : rd.get(best).name;
        out.cues = st.length;
        out.ms = android.os.SystemClock.uptimeMillis() - t0;
        return out;
    }

    private static String ts(long v) {
        long x = Math.max(0, v);
        return String.format(java.util.Locale.ROOT, "%02d:%02d:%02d,%03d", x / 3_600_000, x / 60_000 % 60, x / 1000 % 60, x % 1000);
    }

    /** bytes [abs, abs+len) do arquivo, usando o começo já lido quando der */
    private static byte[] readAt(Src src, byte[] b0, long abs, int len) {
        if (len <= 0) return new byte[0];
        if (abs >= 0 && abs + len <= b0.length) return Arrays.copyOfRange(b0, (int) abs, (int) abs + len);
        return src.read(abs, len);
    }

    /** um SimpleBlock ou BlockGroup da faixa: {texto, duração em ticks (-1 se não diz)}; null se não for desta faixa ou não for um bloco */
    private static Object[] parseBlock(byte[] buf, int trackNo) {
        Head h = head(buf, 0);
        if (h == null) return null;
        int pp = -1, pl = 0;
        long dur = -1;
        if (h.id == ID_SIMPLE) {
            pp = h.hl;
            pl = (int) Math.min(h.size, (long) (buf.length - h.hl));
        } else if (h.id == ID_BLOCK_GROUP) {
            for (long[] c : children(buf, h.hl, (int) Math.min(buf.length, h.hl + Math.min(h.size, (long) buf.length)))) {
                if (c[0] == ID_BLOCK && pp < 0) { pp = (int) c[1]; pl = (int) c[2]; }
                if (c[0] == ID_BLOCK_DUR) dur = uint(buf, (int) c[1], (int) c[2]);
            }
        } else return null;
        if (pp < 0 || pl <= 4) return null;
        long[] tk = readSize(buf, pp);
        if (tk == null || (int) tk[0] != trackNo) return null;
        int tl = (int) tk[1];
        if (pp + tl + 3 > buf.length) return null;
        int flags = buf[pp + tl + 2] & 0xFF;
        if (((flags >> 1) & 3) != 0) return null;   // legenda de texto não usa "lacing"
        int fs = pp + tl + 3, fe = Math.min(buf.length, pp + pl);
        if (fs >= fe) return new Object[]{"", dur};
        while (fe > fs && buf[fe - 1] == 0) fe--;
        return new Object[]{new String(buf, fs, fe - fs, StandardCharsets.UTF_8), dur};
    }
}
