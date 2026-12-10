package io.github.gabrielxyz404.gabiflix;

import android.net.Uri;
import android.util.Log;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Ajuda a achar a legenda certa para o arquivo exato que está tocando:
 * hash do OpenSubtitles (igual ao Stremio desktop), busca com o hash no addon, alinhamento das legendas
 * em português a uma legenda de referência (outro idioma, do mesmo hash) e ranking das candidatas.
 * A matemática do alinhamento fica em SubtitleAlign (Java puro).
 */
final class SubtitleSync {
    private SubtitleSync() {}

    static final String TAG = "GabiFlixPlayer";
    static void log(String s) {
        try { Log.i(TAG, s); } catch (Throwable ignored) {}
        try { CrashReporter.crumb(s); } catch (Throwable ignored) {}
        try {
            synchronized (RING) {
                RING.add(System.currentTimeMillis() + "|" + s);
                while (RING.size() > 600) RING.removeFirst();
            }
        } catch (Throwable ignored) {}
    }

    /** as últimas linhas do registro (para a tela "Detalhes" do painel de legendas): só as que começam com um dos prefixos; hora local no começo de cada uma */
    private static final java.util.ArrayDeque<String> RING = new java.util.ArrayDeque<>();
    static String recent(int max, String... prefixes) {
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        synchronized (RING) {
            for (String e : RING) {
                int i = e.indexOf('|');
                String m = e.substring(i + 1);
                boolean ok = prefixes == null || prefixes.length == 0;
                if (!ok) for (String p : prefixes) if (m.startsWith(p)) { ok = true; break; }
                if (ok) out.add(e);
            }
        }
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT);
        StringBuilder b = new StringBuilder();
        for (int k = Math.max(0, out.size() - max); k < out.size(); k++) {
            String e = out.get(k);
            int i = e.indexOf('|');
            String m = e.substring(i + 1);
            if (m.length() > 220) m = m.substring(0, 220) + "…";
            b.append(f.format(new java.util.Date(Long.parseLong(e.substring(0, i))))).append(' ').append(m).append('\n');
        }
        return b.toString();
    }

    /** uma legenda baixada */
    static final class Cand {
        Uri uri;
        String url;           // endereço de onde veio (identifica a legenda para guardar o atraso)
        java.io.File file;
        String text;          // texto UTF-8 atual (já alinhado), base para os ajustes manuais
        long lastMs;          // fim da última fala
        int rank;             // posição na lista (menor = melhor): resultados da busca com hash vêm primeiro
        boolean hashMatch;    // o addon marcou como "casa com o hash do arquivo"
        boolean fixed;        // tempos reescalados pela heurística de taxa de quadros
        boolean aligned;      // alinhada a uma referência
        boolean refSelf;      // é a legenda PT do hash usada como referência das outras (já está certa, não é reescrita)
        String alignNote = "";// resultado do ajuste automático para o diagnóstico (ex.: "rejeitado: versão diferente")
        double alignScore;
        double alignScale = 1.0;
        long alignOffsetMs;
        int manualMs;         // ajuste manual atual (ms)
        double score;
        String lang = "";     // etiqueta de idioma do addon (por, pob, pt-br, pt-pt...)
        String rawText;       // texto como veio (antes de qualquer reescrita por partes feita pelo áudio)
        String rel = "";      // nome da release da legenda (arquivo + release + grupo + formato, do addon)
        int group = -1;       // grupo de consenso (legendas PT com os mesmos tempos); -1 = não calculado
        int groupSize;
        boolean consensus;    // escolhida por consenso (não alinhada: não há referência de tempo)
        int ptVariant = -1;   // PtVariant.PT / BR / UNKNOWN (-1 = ainda não calculado)
        boolean refEmb;       // v4 passo 3 / X1: a referência de tempo do alinhamento por texto foi a legenda EMBUTIDA no próprio ficheiro (não a do hash)
        boolean pieced;       // ajuste por partes (cortes)
        boolean partial;      // cobre só parte do vídeo (ex.: só o CD1 do filme): vai depois das completas
        boolean sparse;       // tem muito menos falas que a referência (forçada / só falas estrangeiras / incompleta): nunca é a primeira
        String sig = "raw";   // assinatura da reescrita automática (escala/deslocamento/partes): o atraso manual guardado só vale para a MESMA reescrita
        int fpsMilli;         // taxa de quadros declarada pelo addon (milésimos: 23976, 25000...; 0 = não declarada)
        int durFit;           // pré-arranque: 1 = o fim da legenda bate com a duração do ficheiro, -1 = não bate, 0 = não se sabe (SubtitlePre.durFit)
        double preScale = 1.0;// pré-arranque: a escala de fps aplicada ANTES de tocar (1 = nenhuma)
        long preOffsetMs;     // pré-arranque: o deslocamento aplicado ANTES de tocar (só com âncora: hash ou embutida)
        int endTier = -1;     // SubtitlePre.endTier: 0 bate sem escala ... 4 não bate; -1 = não se sabe (só ordena)
    }

    /** uma referência (outra língua) para o consenso do pré-arranque: só os tempos; hash = o addon diz que casa com o hash do ficheiro */
    static final class RefIn {
        String id = "";
        io.github.gabrielxyz404.gabiflix.audiosync.Cue[] cues = new io.github.gabrielxyz404.gabiflix.audiosync.Cue[0];
        int fps;
        boolean hash = true;
        String rel = "";
    }

    /**
     * O que se sabe ANTES de tocar e que o pré-arranque usa (PreStart): o fps real do contentor (HeaderInfo), as legendas embutidas, as referências. {@code step} só serve a bancada
     * para medir cada passo à parte: 0 = comportamento antigo; 1 = + a correção do endTier/scaleProof (sem contentor: só o consenso prova); 2 = + o fps do contentor;
     * 3 ou mais = + a escolha por níveis (PreStart). O produto usa sempre {@link #STEP_ALL}.
     */
    static PreStart.Ctr ctrOf(long len, PreCtx ctx, String videoName) { PreStart.Ctr c = new PreStart.Ctr(len, ctx.ctrClass(), ctx.embeddedText, videoName); c.lastChapterMs = ctx.ctrLastChapterMs; return c; }

    static final class PreCtx {
        static final int STEP_ALL = 9;
        long ctrLastChapterMs;                 // MKV: início do último capítulo (0 = não há)
        int ctrFpsMilli;                       // fps real do contentor (0 = não se sabe)
        int embeddedText;                      // legendas embutidas de texto (qualquer idioma)
        long[] embStarts;                      // início das falas de uma legenda embutida (se já se leu), ou null
        final ArrayList<RefIn> refs = new ArrayList<>();
        int step = STEP_ALL;
        int ctrClass() { return step >= 2 ? HeaderInfo.fpsClassOf(ctrFpsMilli) : 0; }
        static final PreCtx NONE = new PreCtx();
        static { NONE.step = 0; }
    }

    /** um resultado da busca no addon */
    static final class Found {
        final String url;
        final boolean hashMatch;
        final String lang;
        String rel = "";
        int fpsMilli;         // taxa de quadros declarada pelo addon (0 = não declarada)
        Found(String url, boolean hashMatch, String lang) { this.url = url; this.hashMatch = hashMatch; this.lang = lang; }
    }

    /** resposta do addon: legendas em português + candidatas a referência de tempo (outros idiomas, nunca mostradas) */
    /** total de legendas que o consenso pode usar (PT do menu + PT extra + referências): igual a AudioSyncCore.V5_MAX_SUBS */
    static final int CONSENSUS_MAX = 8;

    static final class SearchResult {
        final ArrayList<Found> pt = new ArrayList<>();
        final ArrayList<Found> refs = new ArrayList<>();
        /** PT além das 5 do menu: só para o consenso (descarregadas em segundo plano, nunca mostradas); no máximo o que falta para CONSENSUS_MAX com as referências */
        final ArrayList<Found> extraPt = new ArrayList<>();
        boolean sawMatchField = false; // o addon mandou o campo "m" em algum item?
        boolean refsAssumed = false;   // sem campo "m": referências são só um palpite (as primeiras de outro idioma)
        int total = 0;
        boolean ok = false;
    }

    static final class VideoHash {
        String hash;          // null se falhou
        long size;
        String error;         // motivo da falha (para o diagnóstico)
        String headerName;    // nome vindo do Content-Disposition
        String finalUrl;
    }

    // ---------- hash do OpenSubtitles ----------
    private static final int CHUNK = 65536;
    private static final int FIRST_TIMEOUT_MS = 12000; // o debrid pode demorar para resolver o link

    /** calcula o hash com limite de tempo; nunca devolve null (error diz o que houve) */
    static VideoHash computeHashTimeboxed(final String url, long timeoutMs) {
        ExecutorService ex = Executors.newSingleThreadExecutor();
        try {
            Future<VideoHash> f = ex.submit((Callable<VideoHash>) () -> computeHash(url));
            return f.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            VideoHash v = new VideoHash();
            v.error = "tempo esgotado (" + (timeoutMs / 1000) + " s)";
            return v;
        } finally {
            ex.shutdownNow();
        }
    }

    /** hash = tamanho + soma das palavras de 64 bits (little-endian) dos primeiros e dos últimos 64 KiB, módulo 2^64 */
    static VideoHash computeHash(String u) {
        VideoHash v = new VideoHash();
        try {
            if (u == null || !u.startsWith("http")) { v.error = "link não é http"; return v; }
            Chunk a = getRange(u, "bytes=0-" + (CHUNK - 1), false);
            if (a.data == null) { v.error = "início do arquivo: " + a.error; return v; }
            if (a.data.length != CHUNK) { v.error = "início do arquivo curto (" + a.data.length + " bytes)"; return v; }
            v.headerName = a.dispositionName;
            v.finalUrl = a.finalUrl;
            long size = a.total;
            if (size < 0) size = headSize(a.finalUrl != null ? a.finalUrl : u);
            if (size < CHUNK) { v.error = "tamanho do arquivo desconhecido"; return v; }
            String range = "bytes=" + (size - CHUNK) + "-" + (size - 1);
            // o link final já está resolvido pelo debrid: usa direto; se falhar, tenta o link original
            Chunk b = getRange(a.finalUrl != null ? a.finalUrl : u, range, true);
            if (b.data == null && a.finalUrl != null && !a.finalUrl.equals(u)) b = getRange(u, range, true);
            if (b.data == null) { v.error = "fim do arquivo: " + b.error; return v; }
            if (b.data.length != CHUNK) { v.error = "fim do arquivo curto (" + b.data.length + " bytes)"; return v; }
            long h = size + sum(a.data) + sum(b.data);
            v.hash = String.format(Locale.ROOT, "%016x", h);
            v.size = size;
            return v;
        } catch (Exception e) {
            v.error = "erro " + e.getClass().getSimpleName();
            return v;
        }
    }

    private static long sum(byte[] d) {
        ByteBuffer bb = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN);
        long s = 0;
        while (bb.remaining() >= 8) s += bb.getLong(); // estouro de long = módulo 2^64
        return s;
    }

    private static final class Chunk {
        byte[] data;          // null = falhou
        String error = "";
        long total = -1;
        String finalUrl;
        String dispositionName;
    }

    private static long parseLong(String s) {
        try { return s == null ? -1 : Long.parseLong(s.trim()); } catch (NumberFormatException e) { return -1; }
    }

    /** nome do arquivo no Content-Disposition (filename*=UTF-8''... ou filename="...") */
    static String dispositionName(String cd) {
        if (cd == null) return null;
        try {
            java.util.regex.Matcher m = Pattern.compile("filename\\*\\s*=\\s*[^']*'[^']*'([^;]+)", Pattern.CASE_INSENSITIVE).matcher(cd);
            if (m.find()) return java.net.URLDecoder.decode(m.group(1).trim().replace("+", "%2B"), "UTF-8");
            m = Pattern.compile("filename\\s*=\\s*\"?([^\";]+)\"?", Pattern.CASE_INSENSITIVE).matcher(cd);
            if (m.find()) return m.group(1).trim();
        } catch (Exception ignored) {}
        return null;
    }

    /** GET com Range seguindo os redirecionamentos na mão (o link do debrid redireciona, e http->https não é seguido sozinho) */
    private static Chunk getRange(String u, String range, boolean mustBePartial) {
        Chunk k = new Chunk();
        String cur = u;
        try {
            for (int hop = 0; hop < 6; hop++) {
                HttpURLConnection c = (HttpURLConnection) new URL(cur).openConnection();
                c.setConnectTimeout(FIRST_TIMEOUT_MS);
                c.setReadTimeout(FIRST_TIMEOUT_MS);
                c.setInstanceFollowRedirects(false);
                c.setRequestProperty("User-Agent", "GabiFlix");
                c.setRequestProperty("Range", range);
                c.setRequestProperty("Accept-Encoding", "identity");
                try {
                    int code = c.getResponseCode();
                    if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                        String loc = c.getHeaderField("Location");
                        if (loc == null) { k.error = "redirecionamento sem destino"; return k; }
                        cur = new URL(new URL(cur), loc).toString();
                        continue;
                    }
                    if (code != 206 && !(code == 200 && !mustBePartial)) {
                        k.error = code == 200 ? "servidor sem suporte a Range" : "HTTP " + code;
                        return k;
                    }
                    k.finalUrl = cur;
                    k.dispositionName = dispositionName(c.getHeaderField("Content-Disposition"));
                    String cr = c.getHeaderField("Content-Range"); // "bytes 0-65535/123456"
                    if (cr != null) {
                        int slash = cr.lastIndexOf('/');
                        if (slash >= 0) k.total = parseLong(cr.substring(slash + 1));
                    }
                    if (k.total < 0 && code == 200) k.total = parseLong(c.getHeaderField("Content-Length"));
                    InputStream in = c.getInputStream();
                    byte[] buf = new byte[CHUNK];
                    int off = 0, r;
                    while (off < CHUNK && (r = in.read(buf, off, CHUNK - off)) > 0) off += r;
                    k.data = off == CHUNK ? buf : Arrays.copyOf(buf, off);
                    return k;
                } finally { c.disconnect(); }
            }
            k.error = "redirecionamentos demais";
        } catch (Exception e) {
            k.error = e.getClass().getSimpleName() + (e.getMessage() != null ? " " + e.getMessage() : "");
        }
        return k;
    }

    private static long headSize(String u) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
            c.setRequestMethod("HEAD");
            c.setConnectTimeout(6000);
            c.setReadTimeout(6000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "GabiFlix");
            try {
                if (c.getResponseCode() >= 400) return -1;
                return parseLong(c.getHeaderField("Content-Length"));
            } finally { c.disconnect(); }
        } catch (Exception e) { return -1; }
    }

    // ---------- busca no addon ----------
    private static final Pattern VIDEO_FILE = Pattern.compile(".+\\.(mkv|mp4|avi|m4v|mov|wmv|ts|webm|mpg|mpeg)$", Pattern.CASE_INSENSITIVE);

    private static String videoLike(String s) {
        return s != null && VIDEO_FILE.matcher(s).matches() ? s : null;
    }

    /** nome do arquivo: último trecho do caminho do link ORIGINAL (decodificado; nos links do Torrentio é o nome real da release),
     *  senão o Content-Disposition, senão o último trecho do link final; null se nenhum parecer um vídeo */
    static String fileNameOf(String url, VideoHash vh) {
        String n = null;
        try { n = videoLike(Uri.parse(url).getLastPathSegment()); } catch (Exception ignored) {}
        if (n == null && vh != null) n = videoLike(vh.headerName);
        if (n == null && vh != null && vh.finalUrl != null) {
            try { n = videoLike(Uri.parse(vh.finalUrl).getLastPathSegment()); } catch (Exception ignored) {}
        }
        return n;
    }

    /** extras no formato do Stremio (videoHash=...&videoSize=...&filename=...), só com o que temos; "" se nada */
    static String extras(VideoHash vh, String filename) {
        StringBuilder sb = new StringBuilder();
        if (vh != null && vh.hash != null) sb.append("videoHash=").append(vh.hash).append("&videoSize=").append(vh.size);
        if (filename != null) {
            if (sb.length() > 0) sb.append('&');
            sb.append("filename=").append(Uri.encode(filename));
        }
        return sb.toString();
    }

    static boolean isPtLang(String lang) {
        return lang.equals("pob") || lang.equals("pt-br") || lang.equals("ptb") || lang.equals("ptbr")
                || lang.equals("por") || lang.equals("pt") || lang.equals("pt-pt");
    }

    /** legendas do OpenSubtitles do Stremio: português (na ordem do addon, hash primeiro) e candidatas a referência (outro idioma) */
    static final String SUBS_BASE = "https://opensubtitles-v3.strem.io";

    static SearchResult search(String type, String id, String extras) { return search(SUBS_BASE, type, id, extras, null); }

    static SearchResult search(String base, String type, String id, String extras) { return search(base, type, id, extras, null); }

    /** {@code base}: só o teste de legendas com servidor falso passa outro endereço (nunca um estado global); {@code videoName}: o nome do ficheiro (ordena as 5 PT pela release) */
    static SearchResult search(String base, String type, String id, String extras, String videoName) {
        try {
            String api = base + "/subtitles/" + Uri.encode(type) + "/" + Uri.encode(id, ":")
                    + (extras == null || extras.isEmpty() ? "" : "/" + extras) + ".json";
            byte[] data = PlayerActivity.httpGet(api);
            if (data == null) return new SearchResult();
            return parse(data, videoName);
        } catch (Exception ignored) { return new SearchResult(); }
    }

    /**
     * A marca "esta legenda casa com o moviehash do ficheiro". O addon público manda m="h" (hash) ou m="i" (só o id do título), como mediu a sonda de
     * 08/12/2026 (tools/legendas-v4/SONDA.md). Tolerante ao nome por extenso ("hash", "moviehash") e à caixa; "f" NÃO conta (nunca foi medido como hash e, no
     * OpenSubtitles, a letra de texto livre/nome de ficheiro dá uma legenda sem prova de ser deste ficheiro).
     */
    /** a marca de hash de QUALQUER addon: m="h" (OpenSubtitles do Stremio) ou os nomes que outros usam (matchedBy/matched_by = moviehash, hashMatch/moviehash_match = true) */
    static boolean hashOf(org.json.JSONObject o) {
        if (isHashMark(o.optString("m", ""))) return true;
        String mb = o.optString("matchedBy", o.optString("matched_by", "")).trim().toLowerCase(Locale.ROOT);
        if (mb.equals("moviehash") || mb.equals("hash")) return true;
        for (String k : new String[]{"hashMatch", "hash_match", "moviehash_match", "moviehashMatch"}) if (o.optBoolean(k, false)) return true;
        return false;
    }

    static boolean isHashMark(String m) {
        if (m == null) return false;
        String v = m.trim().toLowerCase(Locale.ROOT);
        return v.equals("h") || v.equals("hash") || v.equals("moviehash");
    }

    /** a resposta do addon já descarregada -> português (hash primeiro) e referências; separada de search() para ser provada na JVM (sem rede nem Android) */
    static SearchResult parse(byte[] data) { return parse(data, null); }

    /**
     * No máximo SubtitlePre.MAX_PT (5) legendas PT, pela compatibilidade com o ficheiro (videoName = o nome dele, pode ser null): hash 'h' > mesma release > fps compatível > resto,
     * PT-PT antes de PT-BR em empate, depois a ordem do addon.
     */
    static SearchResult parse(byte[] data, String videoName) {
        SearchResult res = new SearchResult();
        try {
            org.json.JSONArray arr = new org.json.JSONObject(new String(data, StandardCharsets.UTF_8)).optJSONArray("subtitles");
            if (arr == null) return res;
            res.ok = true;
            res.total = arr.length();
            ArrayList<Found> others = new ArrayList<>(), ptAll = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String lang = o.optString("lang", "").toLowerCase(Locale.ROOT), url = o.optString("url", "");
                if (!url.startsWith("http")) continue;
                if (o.has("m") || o.has("matchedBy") || o.has("matched_by") || o.has("hashMatch") || o.has("hash_match") || o.has("moviehash_match") || o.has("moviehashMatch")) res.sawMatchField = true;
                // o addon marca as que casam com o hash do ficheiro (medido no addon público a 08/12/2026: m="h"; m="i" = só o id do título)
                boolean hash = hashOf(o);
                Found fo = new Found(url, hash, lang);
                fo.fpsMilli = Math.max(0, o.optInt("fpsMilli"));
                fo.rel = (o.optString("subtitleFileName", "") + " " + o.optString("movieReleaseName", "") + " " + o.optString("releaseGroup", "") + " " + o.optString("releaseFormat", "")).trim();
                if (isPtLang(lang)) ptAll.add(fo);
                else others.add(fo);
            }
            // as 5 mais compatíveis com o ficheiro (hash primeiro, depois a mesma release, depois o fps compatível; PT-PT antes de PT-BR em empate; resto na ordem do addon)
            int n = ptAll.size();
            boolean[] hs = new boolean[n];
            double[] ns = new double[n];
            int[] fp = new int[n], vr = new int[n];
            for (int i = 0; i < n; i++) { Found f = ptAll.get(i); hs[i] = f.hashMatch; ns[i] = SubtitleAlign.nameSimilarity(videoName, f.rel); fp[i] = f.fpsMilli; vr[i] = SubtitlePre.variantOfLang(f.lang); }
            int[] ord = SubtitlePre.order(hs, ns, fp, vr, SubtitlePre.fileFpsHint(videoName), n);
            for (int q = 0; q < ord.length && q < SubtitlePre.MAX_PT; q++) res.pt.add(ptAll.get(ord[q]));
            // referência: de preferência inglês (eng) com hash; até 3
            for (int pass = 0; pass < 2; pass++) {
                for (Found f : others) {
                    if (res.refs.size() >= 3) break;
                    boolean eng = f.lang.equals("eng") || f.lang.equals("en");
                    if (f.hashMatch && (pass == 0) == eng) res.refs.add(f);
                }
            }
            // as PT que ficaram de fora do menu servem o consenso: no máximo o que falta para CONSENSUS_MAX (nunca mostradas)
            int room = Math.max(0, CONSENSUS_MAX - res.pt.size() - res.refs.size());
            for (int q = SubtitlePre.MAX_PT; q < ord.length && res.extraPt.size() < room; q++) res.extraPt.add(ptAll.get(ord[q]));
            if (res.refs.isEmpty() && !res.sawMatchField) {
                // sem o campo "m" não dá para saber quem casa com o hash: usa as primeiras (inglês antes) e o alinhamento confere
                res.refsAssumed = true;
                for (Found f : others) if ((f.lang.equals("eng") || f.lang.equals("en")) && res.refs.size() < 2) res.refs.add(f);
                for (Found f : others) if (!res.refs.contains(f) && res.refs.size() < 2) res.refs.add(f);
            }
        } catch (Exception ignored) {}
        return res;
    }

    // ---------- alinhamento a uma referência ----------
    /** resultado do alinhamento: quantas ficaram alinhadas e que tipo de referência foi usada */
    static final class AlignReport {
        int aligned;
        /** "outro idioma", "PT do hash", "consenso" (sem referência de tempo: só escolhe) ou "nenhuma" */
        String refKind = "nenhuma";
        int pieced;       // quantas foram ajustadas por partes (cortes)
        int freeScaled;   // quantas precisaram de escala fora das razões fixas de fps
        int consensusMax; // tamanho do maior grupo de PT parecidas (modo consenso)
        int ptCount;
    }

    private static String f2(double v) { return String.format(Locale.ROOT, "%.2f", v).replace('.', ','); }

    /**
     * Alinha cada candidata (reescrevendo o arquivo) à melhor das referências; só reescreve se a nota global for boa E as duas
     * metades baterem (senão é outra versão/corte do filme). Sem referência de outro idioma, a melhor PT que casa com o hash
     * (a de menor posição) serve de referência para as outras PT. Sem nenhuma, não inventa nada.
     */
    /** duas referências "concordam" se levam 90% das falas a menos de 2 s uma da outra (deriva pequena de escala é normal; 20-30 s de diferença é outra versão) */
    private static final long AGREE_TOL_MS = 2000;
    private static final double AGREE_MIN = 0.90;

    static AlignReport alignAll(List<Cand> all, List<long[]> refs, StringBuilder lg) {
        AlignReport rep = new AlignReport();
        markSparse(all, lg);
        ArrayList<long[]> use = new ArrayList<>(refs);
        Cand self = null;
        if (!use.isEmpty()) rep.refKind = "outro idioma";
        else {
            // a PT do hash que serve de referência: a de menor posição entre as COMPLETAS (uma forçada tem poucas falas e não serve)
            int maxCues = 0;
            for (Cand c : all) if (c.hashMatch && c.text != null) maxCues = Math.max(maxCues, SubtitleAlign.alignStarts(c.text).length);
            for (Cand c : all) if (c.hashMatch && c.text != null && (self == null || c.rank < self.rank)) {
                long[] st = SubtitleAlign.alignStarts(c.text);
                if (st.length >= 20 && st.length >= 0.6 * maxCues) self = c;
            }
            if (self == null) {
                consensus(all, rep, lg);
                return rep;
            }
            use.add(SubtitleAlign.alignStarts(self.text));
            self.refSelf = true;
            self.alignNote = "é a referência (PT do hash)";
            rep.refKind = "PT do hash";
            lg.append("\n  referência = PT do hash #").append(self.rank);
        }
        for (Cand c : all) {
            if (c == self) continue;
            long[] starts = SubtitleAlign.alignStarts(c.text);
            SubtitleAlign.Fit best = null;
            ArrayList<SubtitleAlign.Fit> oks = new ArrayList<>();
            for (long[] r : use) {
                SubtitleAlign.Fit f = SubtitleAlign.align(r, starts);
                // prefere uma referência que valide por inteiro; entre iguais, a de maior nota
                if (best == null || (f.ok() && !best.ok()) || (f.ok() == best.ok() && f.score > best.score)) best = f;
                if (f.ok()) oks.add(f);
                // com 2 referências que validam E concordam, está confirmado: não precisa das outras
                if (oks.size() >= 2 && SubtitleAlign.agreement(oks.get(0), oks.get(oks.size() - 1), starts, AGREE_TOL_MS) >= AGREE_MIN) break;
            }
            if (best == null) continue;
            if (oks.size() >= 2) {
                // referências do mesmo vídeo têm de dar a MESMA transformação; se discordam, algo está errado (outra versão, referência errada): não alinha
                SubtitleAlign.Fit pick = null;
                int bestVotes = 0;
                for (SubtitleAlign.Fit a : oks) {
                    int votes = 0;
                    for (SubtitleAlign.Fit b : oks) if (SubtitleAlign.agreement(a, b, starts, AGREE_TOL_MS) >= AGREE_MIN) votes++;
                    if (votes > bestVotes || (votes == bestVotes && pick != null && a.score > pick.score)) { bestVotes = votes; pick = a; }
                }
                if (bestVotes < 2) {
                    lg.append("\n  #").append(c.rank).append(" REFERÊNCIAS DISCORDAM (").append(oks.size()).append(" validam com transformações diferentes): não alinha");
                    c.alignNote = "não alinhada: as referências de tempo discordam entre si";
                    continue;
                }
                best = pick;
            }
            String nums = "nota=" + String.format(Locale.ROOT, "%.2f", best.score) + " metades=" + String.format(Locale.ROOT, "%.2f/%.2f", best.scoreFirstHalf, best.scoreSecondHalf)
                    + " escala=" + String.format(Locale.ROOT, "%.4f", best.scale) + " deslocamento=" + best.offsetMs + "ms";
            lg.append("\n  #").append(c.rank).append(" alinhamento: ").append(nums);
            if (!best.ok()) {
                if (best.sparse) c.sparse = true;
                c.alignNote = best.sparse ? "rejeitada: tem só " + Math.round(best.cueRatio * 100) + "% das falas da referência (forçada ou incompleta)"
                        : best.sparseRef ? "sem validação: a referência tem poucas falas"
                        : best.differentVersion()
                        ? "rejeitado: versão diferente (corte) — nota " + f2(best.score) + ", metades " + f2(best.scoreFirstHalf) + "/" + f2(best.scoreSecondHalf)
                        : "sem casamento com a referência (nota " + f2(best.score) + ")";
                lg.append(" -> ").append(best.differentVersion() ? "REJEITADO: corte/versão diferente" : "não casa");
                continue;
            }
            c.aligned = true;
            c.sig = sigOf(best);
            c.alignScore = best.score;
            c.partial = best.coverage < 0.75;
            c.alignScale = best.scale;
            c.alignOffsetMs = best.offsetMs;
            rep.aligned++;
            c.alignNote = "ajuste auto " + signedSecs(best.offsetMs) + (best.scale != 1.0 ? ", ×" + String.format(Locale.ROOT, "%.4f", best.scale).replace('.', ',') : "");
            if (best.piecewise()) {
                int cuts = best.cuts.length;
                StringBuilder sb = new StringBuilder("ajuste por partes: " + cuts + (cuts == 1 ? " corte" : " cortes") + " (");
                for (int q = 0; q < best.offs.length; q++) sb.append(q > 0 ? "; " : "").append(signedSecs(best.offs[q]));
                c.alignNote = sb.append(")").append(best.scale != 1.0 ? ", ×" + String.format(Locale.ROOT, "%.4f", best.scale).replace('.', ',') : "").toString();
                c.pieced = true;
                rep.pieced++;
                lg.append(" PARTES ").append(cuts).append(" cortes");
            }
            if (best.freeScale) { rep.freeScaled++; lg.append(" escala-livre"); }
            if (c.partial) { c.alignNote += " (parcial: cobre " + Math.round(best.coverage * 100) + "% do tempo da referência)"; lg.append(" PARCIAL ").append(String.format(Locale.ROOT, "%.2f", best.coverage)); }
            if (best.changes()) {
                String t = best.apply(c.text);
                try {
                    FileOutputStream os = new FileOutputStream(c.file);
                    os.write(t.getBytes(StandardCharsets.UTF_8));
                    os.close();
                    c.text = t;
                    c.lastMs = SubtitleText.lastCueEnd(t);
                } catch (IOException e) { c.aligned = false; c.alignNote = "falhou ao gravar o ajuste"; rep.aligned--; }
            }
        }
        return rep;
    }

    /** assinatura curta da reescrita (escala, deslocamento, cortes) */
    static String sigOf(SubtitleAlign.Fit f) {
        StringBuilder sb = new StringBuilder("a").append(String.format(Locale.ROOT, "%.4f", f.scale)).append('/').append(Math.round(f.offsetMs / 100.0));
        if (f.cuts != null) for (int i = 0; i < f.cuts.length; i++) sb.append('/').append(f.cuts[i] / 1000).append(':').append(Math.round(f.offs[i + 1] / 100.0));
        return sb.toString();
    }

    /** legenda "forçada"/incompleta: tem muito menos falas que a mediana das candidatas (só com 3 ou mais) */
    private static void markSparse(List<Cand> all, StringBuilder lg) {
        ArrayList<Integer> n = new ArrayList<>();
        int[] cnt = new int[all.size()];
        for (int i = 0; i < all.size(); i++) {
            Cand c = all.get(i);
            cnt[i] = c.text == null ? 0 : SubtitleAlign.alignStarts(c.text).length;
            if (cnt[i] >= 20) n.add(cnt[i]);
        }
        if (n.size() < 3) return;
        Collections.sort(n);
        int med = n.get(n.size() / 2);
        for (int i = 0; i < all.size(); i++) if (cnt[i] < 0.4 * med) {
            all.get(i).sparse = true;
            lg.append("\n  #").append(all.get(i).rank).append(" parece forçada/incompleta: ").append(cnt[i]).append(" falas (mediana ").append(med).append(")");
        }
    }

    static String signedSecs(long ms) {
        String v = String.format(Locale.ROOT, "%.1f", Math.abs(ms) / 1000.0).replace('.', ',');
        return (ms > 0 ? "+" : ms < 0 ? "−" : "") + v + " s";
    }

    // ---------- ranking ----------
    /** razões entre taxas de quadros que dá para distinguir pelo fim da legenda (24/23,976 é pequena demais: 0,1%) */
    private static final double[] FPS_FACTORS = {25.0 / 23.976, 23.976 / 25.0, 25.0 / 24.0, 24.0 / 25.0};

    private static double matchFactor(double ratio) {
        double best = 0, bestD = 0.012; // tolerância de 1,2%
        for (double f : FPS_FACTORS) {
            double d = Math.abs(ratio - f);
            if (d < bestD) { bestD = d; best = f; }
        }
        return best;
    }

    private static boolean plausible(long lastMs, long len) {
        return lastMs > 0 && lastMs >= len * 0.6 && lastMs <= len * 1.05;
    }

    /**
     * Ordem final: primeiro as ALINHADAS a uma referência (maior nota primeiro); depois as demais pela heurística antiga,
     * usada também quando não há referência:
     * A última fala costuma terminar alguns minutos antes do fim do vídeo (créditos), então não comparamos com a
     * duração e sim com uma legenda de REFERÊNCIA DE FIM:
     *  1) a primeira candidata que o addon marcou como casando com o hash (e com duração plausível); ou
     *  2) o maior grupo de candidatas cujo fim da última fala difere menos de 1,5% (mín. 2).
     * Uma candidata (que não seja de hash) cujo fim é ~4,27% maior/menor (25/23,976, 23,976/25, 25/24, 24/25)
     * foi feita para outra taxa de quadros: reescalamos os tempos pelo fator inverso, conferimos que agora bate (1,5%)
     * e marcamos como "corrigida".
     * Nota = ajuste à referência (ou a 0,93 da duração) + 0,01 por posição na lista do addon + 0,01 se corrigida
     * - 0,02 se casa com o hash. Menor = melhor. Fim fora de 0,5x..1,12x da duração é descartado (se sobrar alguma).
     */
    static ArrayList<Cand> rank(List<Cand> all, long len, StringBuilder lg) { return rank(all, len, null, lg); }

    /** videoName = nome do arquivo de vídeo (para comparar com a release de cada legenda no consenso); pode ser null */
    static ArrayList<Cand> rank(List<Cand> all, long len, String videoName, StringBuilder lg) { return rank(all, len, videoName, PreCtx.NONE, lg); }

    /** a última escolha do pré-arranque (para o registo e para a bancada): o PreStart.Pick e a candidata escolhida; só diagnóstico */
    static volatile PreStart.Pick lastPick;
    static volatile Cand lastPicked;

    static ArrayList<Cand> rank(List<Cand> all, long len, String videoName, PreCtx ctx, StringBuilder lg) {
        PreStart.Pick pk = null;
        ArrayList<Cand> candOf = new ArrayList<>();
        lastPick = null; lastPicked = null;
        if (ctx.step >= 1 && len >= SourceVersion.MIN_REAL_MS) {
            pk = PreStart.decide(preItems(all, ctx, candOf), ctrOf(len, ctx, videoName), null);
            lg.append("\n  pré-arranque (consenso): ").append(pk.groups).append(pk.item >= 0 ? " | " + pk.why : "");
        }
        prepareByDuration(all, len, videoName, ctx, pk, lg);
        ArrayList<Cand> good = new ArrayList<>(), rest = new ArrayList<>();
        for (Cand c : all) { if (c.aligned || c.refSelf) good.add(c); else rest.add(c); }
        for (Cand c : all) if (c.ptVariant < 0) c.ptVariant = io.github.gabrielxyz404.gabiflix.audiosync.PtVariant.detect(c.lang, c.text);
        Collections.sort(good, (a, b) -> {
            if (a.refSelf != b.refSelf) return a.refSelf ? -1 : 1; // a PT do hash usada como referência vem primeiro
            if (a.partial != b.partial) return a.partial ? 1 : -1;  // as que cobrem só parte do vídeo (CD1/CD2) vão depois
            // notas de alinhamento quase iguais: PT-PT antes de PT-BR (só desempata entre legendas que já passaram na validação)
            if (Math.abs(a.alignScore - b.alignScore) < 0.03 && variantTier(a) != variantTier(b)) return Integer.compare(variantTier(a), variantTier(b));
            int d = Double.compare(b.alignScore, a.alignScore);
            return d != 0 ? d : Integer.compare(a.rank, b.rank);
        });
        ArrayList<Cand> out = new ArrayList<>(good);
        if (good.isEmpty()) {
            ArrayList<Cand> cons = consensusPick(rest, len, videoName, lg);
            out.addAll(cons);
            rest.removeAll(cons);
        }
        out.addAll(rankHeuristic(rest, len, videoName, lg));
        if (pk != null && ctx.step >= 3 && pk.item >= 0 && pk.item < all.size() && candOf.get(pk.item) != null) {
            Cand ch = candOf.get(pk.item);
            // a alinhada a uma referência (alignAll) tem a prova do alinhamento: a escolha determinística só manda quando ninguém foi alinhado
            if (good.isEmpty() && !ch.sparse && ch.text != null && out.contains(ch)) {
                if (pk.level == 0) applyPick(ch, pk, len, lg);
                out.remove(ch);
                out.add(0, ch);
                lastPick = pk; lastPicked = ch;
                lg.append("\n  pré-arranque: escolhida #").append(ch.rank).append(" (").append(pk.why).append(")");
            }
        }
        // forçadas/incompletas nunca vão na frente das outras (ficam no menu, no fim)
        ArrayList<Cand> full = new ArrayList<>(), thin = new ArrayList<>();
        for (Cand c : out) (c.sparse && !c.refSelf ? thin : full).add(c);
        full.addAll(thin);
        return full;
    }

    // ---------- pré-arranque: a duração do ficheiro ----------
    /**
     * Com a duração do ficheiro (do cabeçalho ou do leitor): marca em cada legenda se o fim dela bate (durFit) e, SÓ com prova (SubtitlePre.scaleProof), reescala uma legenda
     * de outro fps ANTES de ela ser mostrada (25 fps num ficheiro de 23,976: x1,0427). Nunca mexe na do hash, nem numa já alinhada a uma referência, nem em "por partes".
     * Mesmo caminho no player e no teste de legendas (rank).
     */
    static void prepareByDuration(List<Cand> all, long len, String videoName, StringBuilder lg) { prepareByDuration(all, len, videoName, PreCtx.NONE, null, lg); }

    static void prepareByDuration(List<Cand> all, long len, String videoName, PreCtx ctx, PreStart.Pick pk, StringBuilder lg) {
        if (len < SourceVersion.MIN_REAL_MS) return;
        final int cc = ctx.ctrClass();
        int hint = cc > 0 ? (cc == 25 ? 25000 : 23976) : SubtitlePre.fileFpsHint(videoName);
        int idx = -1;
        for (Cand c : all) {
            idx++;
            if (c.text == null) continue;
            c.durFit = SubtitlePre.durFit(len, c.lastMs, c.fpsMilli);
            double proven = pk != null && idx < pk.scaleOf.length ? pk.scaleOf[idx] : 0;
            int tier = ctx.step >= 1 ? SubtitlePre.endTier(len, c.lastMs, c.fpsMilli, cc, proven) : SubtitlePre.endTier(len, c.lastMs, c.fpsMilli);
            c.endTier = c.fixed && tier >= 0 ? Math.max(2, tier) : tier;   // já reescalada (por aqui ou pela heurística de fps): no melhor dos casos só bate com escala
            if (c.aligned || c.refSelf || c.hashMatch || c.pieced || c.fixed) continue;
            double r;
            boolean viaConsensus = false;
            if (ctx.step >= 1 && proven > 0 && Math.abs(proven - 1.0) > 0.0015 && cc > 0) {
                // o consenso provou a razão exata e o contentor diz qual é a do ficheiro: aplica se o fim, na escala, ainda cabe na duração (créditos até 360 s)
                double d = len - proven * c.lastMs;
                r = d >= -SourceVersion.tolMs(len) && d <= PreStart.TAIL_LOOSE_MS ? proven : 0;
                viaConsensus = r > 0;
            } else r = ctx.step >= 1 ? SubtitlePre.scaleProof(len, c.lastMs, c.fpsMilli, hint, cc) : SubtitlePre.scaleProof(len, c.lastMs, c.fpsMilli, hint);
            if (r <= 0 || c.file == null) continue;
            String fixed = SubtitleAlign.transform(c.text, r, 0);
            long nl = SubtitleText.lastCueEnd(fixed);
            if (!viaConsensus && !SubtitlePre.endsAt(len, nl)) continue;   // depois de reescalada tem de bater SEM mais escala nenhuma
            try {
                FileOutputStream os = new FileOutputStream(c.file);
                os.write(fixed.getBytes(StandardCharsets.UTF_8));
                os.close();
            } catch (IOException e) { continue; }
            lg.append("\n  #").append(c.rank).append(" pré-arranque: fim ").append(c.lastMs).append("->").append(nl).append("ms (").append(c.fpsMilli).append(" fps declarados, escala ")
                    .append(String.format(Locale.ROOT, "%.4f", r)).append(viaConsensus ? " provada pelo consenso" : "").append(", duração do ficheiro ").append(len).append("ms)");
            c.text = fixed;
            c.lastMs = nl;
            c.fixed = true;
            c.preScale = r;
            c.durFit = 1;
            c.endTier = 2;   // bate, mas só com escala
            c.sig = "pre" + String.format(Locale.ROOT, "%.4f", r);
        }
    }

    /** nível 0 (âncora: hash ou embutida): leva a PT ao tempo da âncora (escala provada + deslocamento), corrigindo o que prepareByDuration já fez (c.preScale) */
    private static void applyPick(Cand c, PreStart.Pick pk, long len, StringBuilder lg) {
        if (c.file == null || c.aligned || c.refSelf || c.hashMatch || c.pieced) return;
        double kk = pk.scale / (c.preScale > 0 ? c.preScale : 1.0);
        long off = Math.round(pk.offsetMs);
        if (Math.abs(kk - 1.0) <= 0.0015) kk = 1.0;
        if (kk == 1.0 && off == 0) return;
        String fixed = SubtitleAlign.transform(c.text, kk, off);
        long nl = SubtitleText.lastCueEnd(fixed);
        // depois de levada à âncora o fim tem de continuar compatível com a duração (créditos normais)
        double d = len - (double) nl;
        if (d < -SourceVersion.tolMs(len) || d > PreStart.TAIL_LOOSE_MS) { lg.append("\n  #").append(c.rank).append(" âncora: fim fora da duração depois da transformação, não aplicada"); return; }
        try {
            FileOutputStream os = new FileOutputStream(c.file);
            os.write(fixed.getBytes(StandardCharsets.UTF_8));
            os.close();
        } catch (IOException e) { return; }
        lg.append("\n  #").append(c.rank).append(" âncora: escala ").append(String.format(Locale.ROOT, "%.5f", pk.scale)).append(" deslocamento ").append(off).append(" ms");
        c.text = fixed;
        c.lastMs = nl;
        c.fixed = true;
        c.preScale = pk.scale;
        c.preOffsetMs = off;
        c.durFit = 1;
        c.sig = "anc" + String.format(Locale.ROOT, "%.4f", pk.scale) + "/" + off;
    }

    /** o pré-arranque (com a duração do cabeçalho): o consenso prova as escalas e prepareByDuration aplica as provadas; a ordem final vem de rank() */
    static void preparePre(List<Cand> all, long len, String videoName, PreCtx ctx, StringBuilder lg) {
        if (len < SourceVersion.MIN_REAL_MS) return;
        PreStart.Pick pk = null;
        if (ctx.step >= 1) {
            pk = PreStart.decide(preItems(all, ctx, new ArrayList<>()), ctrOf(len, ctx, videoName), null);
            lg.append("\n  pré-arranque (consenso): ").append(pk.groups);
        }
        prepareByDuration(all, len, videoName, ctx, pk, lg);
    }

    // ---------- pré-arranque: a escolha determinística (PreStart) ----------
    /**
     * Os itens (PT candidatas + referências) para o PreStart, como estão agora. {@code candOf[i]} = a candidata do item i (null nas referências). Só as que têm texto.
     */
    static List<PreStart.Item> preItems(List<Cand> all, PreCtx ctx, List<Cand> candOf) {
        ArrayList<PreStart.Item> items = new ArrayList<>();
        for (Cand c : all) {   // uma por candidata (a posição do item é a da lista), as sem texto ficam sem falas
            PreStart.Item it = new PreStart.Item("p" + c.rank, true);
            it.cues = io.github.gabrielxyz404.gabiflix.audiosync.Cue.parseSrt(c.text);
            it.lastMs = c.lastMs;
            it.hash = c.hashMatch;
            it.fps = c.fpsMilli;
            it.rel = c.rel;
            it.rank = c.rank;
            it.variant = PreStartVariant(c);
            it.scaledByDuration = c.fixed && c.preScale != 1.0;
            items.add(it);
            candOf.add(c);
        }
        for (RefIn r : ctx.refs) {
            PreStart.Item it = new PreStart.Item("r" + r.id, false);
            it.cues = r.cues;
            for (io.github.gabrielxyz404.gabiflix.audiosync.Cue q : r.cues) it.lastMs = Math.max(it.lastMs, q.endMs);
            it.hash = r.hash;
            it.fps = r.fps;
            it.rel = r.rel;
            it.rank = 99;
            items.add(it);
            candOf.add(null);
        }
        if (ctx.embStarts != null && ctx.embStarts.length >= 20) {
            io.github.gabrielxyz404.gabiflix.audiosync.Cue[] cs = new io.github.gabrielxyz404.gabiflix.audiosync.Cue[ctx.embStarts.length];
            long last = 0;
            for (int i = 0; i < cs.length; i++) { long e = ctx.embStarts[i] + (i + 1 < cs.length ? Math.min(2500, Math.max(500, ctx.embStarts[i + 1] - ctx.embStarts[i] - 50)) : 2500); cs[i] = new io.github.gabrielxyz404.gabiflix.audiosync.Cue(ctx.embStarts[i], e, 30, true); last = Math.max(last, e); }
            PreStart.Item it = new PreStart.Item("emb", false);
            it.cues = cs; it.lastMs = last; it.embedded = true; it.rank = 98;
            items.add(it);
            candOf.add(null);
        }
        return items;
    }

    private static int PreStartVariant(Cand c) { return c.ptVariant >= 0 ? (c.ptVariant == io.github.gabrielxyz404.gabiflix.audiosync.PtVariant.PT ? 0 : 1) : SubtitlePre.variantOfLang(c.lang); }

    // ---------- consenso (sem nenhuma referência de tempo) ----------
    /**
     * Sem referência de outro idioma nem PT do hash não dá para alinhar nada. Mas dá para ESCOLHER: as legendas PT que têm os mesmos
     * tempos entre si (concordância >= 50% sem ajuste nenhum) formam grupos, e o maior grupo costuma ser a versão mais comum do filme.
     * Aqui só se marcam os grupos; a escolha (com hash, nome da release e duração) é feita em rank(), que conhece a duração do vídeo.
     */
    private static void consensus(List<Cand> all, AlignReport rep, StringBuilder lg) {
        ArrayList<Cand> use = new ArrayList<>();
        ArrayList<long[]> st = new ArrayList<>();
        for (Cand c : all) {
            c.group = -1;
            long[] s = SubtitleAlign.alignStarts(c.text);
            if (s.length >= 20 && !c.sparse) { use.add(c); st.add(s); }
        }
        rep.ptCount = all.size();
        if (use.size() < 2) {
            for (Cand c : all) c.alignNote = "sem referência — use Sincronizar pela fala";
            lg.append("\n  sem referência (nem outro idioma, nem PT do hash) e menos de 2 PT para comparar: ranking antigo");
            return;
        }
        int[] comp = SubtitleAlign.consensusGroups(st);
        int ng = 0;
        for (int g : comp) ng = Math.max(ng, g + 1);
        int[] size = new int[ng];
        for (int g : comp) size[g]++;
        for (int i = 0; i < use.size(); i++) { use.get(i).group = comp[i]; use.get(i).groupSize = size[comp[i]]; }
        for (int g : size) rep.consensusMax = Math.max(rep.consensusMax, g);
        rep.refKind = "consenso";
        for (Cand c : all) c.alignNote = c.group < 0 ? "sem referência — use Sincronizar pela fala"
                : c.groupSize >= 2 ? "consenso: faz parte de um grupo de " + c.groupSize + " PT iguais (sem alinhar)" : "consenso: sem PT parecida";
        lg.append("\n  sem referência: consenso entre ").append(use.size()).append(" PT, grupos ").append(java.util.Arrays.toString(size));
    }

    /** o grupo de consenso escolhido (hash, nome da release, duração), com os membros em ordem de preferência; vazio se não houver grupo de >= 2 */
    private static ArrayList<Cand> consensusPick(List<Cand> rest, long len, String videoName, StringBuilder lg) {
        ArrayList<Cand> out = new ArrayList<>();
        boolean any = false;
        for (Cand c : rest) if (c.group >= 0 && c.groupSize >= 2) any = true;
        if (!any) return out;
        int n = rest.size();
        int[] comp = new int[n];
        boolean[] hash = new boolean[n];
        double[] name = new double[n];
        long[] last = new long[n];
        int next = 0;
        for (Cand c : rest) next = Math.max(next, c.group + 1);
        for (int i = 0; i < n; i++) {
            Cand c = rest.get(i);
            comp[i] = c.group >= 0 ? c.group : next++;
            hash[i] = c.hashMatch;
            name[i] = SubtitleAlign.nameSimilarity(videoName, c.rel);
            last[i] = c.lastMs;
        }
        StringBuilder why = new StringBuilder();
        int g = SubtitleAlign.pickGroup(comp, hash, name, last, len, why);
        lg.append(why);
        if (g < 0) return out;
        ArrayList<Integer> idx = new ArrayList<>();
        for (int i = 0; i < n; i++) if (comp[i] == g) idx.add(i);
        if (idx.size() < 2) return out;
        final double[] nm = name;
        final List<Cand> rr = rest;
        Collections.sort(idx, (a, b) -> {
            Cand ca = rr.get(a), cb = rr.get(b);
            if (ca.hashMatch != cb.hashMatch) return ca.hashMatch ? -1 : 1;
            int d = Double.compare(nm[b], nm[a]);
            return d != 0 ? d : Integer.compare(ca.rank, cb.rank);
        });
        for (int k = 0; k < idx.size(); k++) {
            Cand c = rest.get(idx.get(k));
            c.consensus = true;
            c.alignNote = "escolhida por consenso: grupo de " + idx.size() + " PT iguais (escolhe, não alinha)";
            out.add(c);
        }
        lg.append("\n  consenso escolheu o grupo ").append(g).append(" (").append(idx.size()).append(" PT), primeira #").append(out.get(0).rank);
        return out;
    }

    /** 0 = PT-PT, 1 = PT-BR ou desconhecida: só serve para ordenar */
    static int variantTier(Cand c) { return c.ptVariant == io.github.gabrielxyz404.gabiflix.audiosync.PtVariant.PT ? 0 : 1; }

    /** 0,02 se o nome da legenda indica uma taxa de quadros (25 fps / PAL) que o nome do vídeo (BluRay/WEB = 23,976) contradiz, ou o contrário; só ordena */
    static double fpsPenalty(String videoName, String subName) {
        if (videoName == null || subName == null) return 0;
        String v = videoName.toLowerCase(Locale.ROOT), s = subName.toLowerCase(Locale.ROOT);
        boolean sub25 = s.contains("25fps") || s.contains("25.000") || s.contains("pal") || s.contains("25 fps");
        boolean sub23 = s.contains("23.976") || s.contains("23976") || s.contains("23,976") || s.contains("24fps");
        boolean vid25 = v.contains("25fps") || v.contains("pal") || v.contains("hdtv");
        boolean vid23 = v.contains("bluray") || v.contains("blu-ray") || v.contains("brrip") || v.contains("bdrip") || v.contains("web") || v.contains("23.976") || v.contains("remux");
        if (sub25 && vid23 && !vid25) return 0.02;
        if (sub23 && vid25 && !vid23) return 0.02;
        return 0;
    }

    private static ArrayList<Cand> rankHeuristic(List<Cand> all, long len, StringBuilder lg) { return rankHeuristic(all, len, null, lg); }

    private static ArrayList<Cand> rankHeuristic(List<Cand> all, long len, String videoName, StringBuilder lg) {
        ArrayList<Cand> sorted = new ArrayList<>(all);
        Collections.sort(sorted, (a, b) -> Integer.compare(a.rank, b.rank));
        if (len <= 0 || sorted.isEmpty()) return sorted;

        long ref = 0;
        Cand refCand = null;
        String why = "sem referência";
        for (Cand c : sorted) {
            if (c.hashMatch && plausible(c.lastMs, len)) { ref = c.lastMs; refCand = c; why = "legenda do hash #" + c.rank; break; }
        }
        if (ref == 0) {
            int bestN = 0;
            double bestW = 0;
            for (Cand a : sorted) {
                if (!plausible(a.lastMs, len)) continue;
                int n = 0;
                for (Cand b : sorted) if (b != a && b.lastMs > 0 && Math.abs((double) b.lastMs / a.lastMs - 1) <= 0.015) n++;
                // a escala é o último recurso: uma legenda cujo fim bate com o ficheiro SEM escala pesa mais do que um pequeno grupo que só bate com escala (ou nunca)
                double w = n + SubtitlePre.refBonus(a.endTier);
                if (w > bestW) { bestW = w; bestN = n; ref = a.lastMs; refCand = a; }
            }
            if (ref > 0) why = "grupo de " + (bestN + 1) + " legendas parecidas";
        }
        lg.append("\n  referência de fim=").append(ref).append("ms (").append(why).append("), duração=").append(len).append("ms");

        if (ref > 0) {
            for (Cand c : sorted) {
                if (c.hashMatch || c.lastMs <= 0 || c.text == null || c.file == null) continue;
                double f = matchFactor((double) c.lastMs / ref);
                if (f <= 0) continue;
                String fixed = SubtitleAlign.transform(c.text, 1.0 / f, 0);
                long nl = SubtitleText.lastCueEnd(fixed);
                if (nl <= 0 || Math.abs((double) nl / ref - 1) > 0.015) continue;
                // só o fim bate? Confirma pelas falas: depois da correção os inícios têm de concordar com os da legenda de referência
                // (um corte maior/menor do filme também tem o fim ~4% diferente e NÃO deve ser esticado)
                if (refCand == null || refCand.text == null) continue;
                long[] rs = SubtitleAlign.alignStarts(refCand.text), ns = SubtitleAlign.alignStarts(fixed);
                if (SubtitleAlign.rawAgreement(ns, rs) < 0.4 || !SubtitleAlign.sameTiming(ns, rs)) {
                    lg.append("\n  #").append(c.rank).append(" não corrigida: o fim sugere fator ").append(String.format(Locale.ROOT, "%.4f", f)).append(" mas as falas não confirmam");
                    continue;
                }
                try {
                    FileOutputStream os = new FileOutputStream(c.file);
                    os.write(fixed.getBytes(StandardCharsets.UTF_8));
                    os.close();
                } catch (IOException e) { continue; }
                lg.append("\n  #").append(c.rank).append(" corrigida: fim ").append(c.lastMs).append("->").append(nl)
                        .append("ms (fator ").append(String.format(Locale.ROOT, "%.4f", f)).append(")");
                c.text = fixed;
                c.lastMs = nl;
                c.fixed = true;
                c.sig = "fps" + String.format(Locale.ROOT, "%.4f", f);
            }
        }

        ArrayList<Cand> use = new ArrayList<>();
        for (Cand c : sorted) if (c.lastMs <= 0 || (c.lastMs >= len * 0.5 && c.lastMs <= len * 1.12)) use.add(c);
        if (use.isEmpty()) use.addAll(sorted);
        for (Cand c : use) {
            double fit;
            if (c.lastMs <= 0) fit = 0.3;
            else {
                double d = ref > 0 ? Math.abs((double) c.lastMs / ref - 1) : Math.abs((double) c.lastMs / len - 0.93);
                fit = Math.min(0.3, Math.max(0, d - 0.005));
            }
            // só ordena (nenhuma porta muda): parecença do nome da release, taxa de quadros que o nome sugere, e PT-PT antes de PT-BR
            c.score = fit + 0.01 * c.rank + (c.fixed ? 0.01 : 0) - (c.hashMatch ? 0.02 : 0)
                    - 0.03 * SubtitleAlign.nameSimilarity(videoName, c.rel) + fpsPenalty(videoName, c.rel) + 0.012 * variantTier(c)
                    + (c.hashMatch ? 0 : c.endTier >= 0 ? SubtitlePre.tierAdj(c.endTier) : SubtitlePre.scoreAdj(c.durFit));
            lg.append("\n  #").append(c.rank).append(" fim=").append(c.lastMs).append("ms hash=").append(c.hashMatch)
                    .append(" corrigida=").append(c.fixed).append(" nota=").append(String.format(Locale.ROOT, "%.4f", c.score));
        }
        Collections.sort(use, (a, b) -> {
            boolean ha = SubtitlePre.hashFirst(a.hashMatch, a.durFit), hb = SubtitlePre.hashFirst(b.hashMatch, b.durFit);
            if (ha != hb) return ha ? -1 : 1;   // a do hash fica à frente (a não ser que o fim dela prove que não é deste ficheiro)
            return Double.compare(a.score, b.score);
        });
        return use;
    }
}
