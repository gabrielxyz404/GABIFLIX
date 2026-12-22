package io.github.gabrielxyz404.gabiflix;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Lógica pura (sem libVLC, sem Android) do "próximo episódio" e da "fonte de reserva". Mesmos números e regras do EpisodeFlow.swift do Mac;
 * separada para ter testes unitários na JVM.
 *
 *  - qual é o episódio seguinte (nextEpisodeId);
 *  - onde começam os créditos (creditsStart): capítulos com nome de créditos, senão a cauda sem falas da legenda, senão os últimos ~30 s;
 *  - o cartão "Próximo episódio em 10 s" (Gate): quando mostrar, quando o utilizador cancelou;
 *  - que fonte do episódio seguinte é "da mesma série de lançamentos" (grupo, qualidade, tamanho) que a fonte atual (match);
 *  - a próxima fonte da mesma qualidade quando a atual caiu de vez (fallback), e a mesma fonte com o link renovado (refresh);
 *  - a lista de episódios vistos do serviço de origem (WatchedBits), para marcar o episódio terminado.
 */
public final class EpisodeFlow {
    private EpisodeFlow() {}

    /** segundos do aviso antes de passar sozinho para o próximo episódio */
    static final int COUNTDOWN_S = 10;

    // ---------- episódios ----------

    /** "tt123:1:2" -> {"tt123", "1", "2"}; null se não for um episódio */
    static String[] parseEpisodeId(String videoId) {
        if (videoId == null) return null;
        String[] p = videoId.split(":");
        if (p.length < 3) return null;
        try {
            int s = Integer.parseInt(p[p.length - 2]), e = Integer.parseInt(p[p.length - 1]);
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < p.length - 2; i++) b.append(i > 0 ? ":" : "").append(p[i]);
            return new String[]{b.toString(), String.valueOf(s), String.valueOf(e)};
        } catch (NumberFormatException x) { return null; }
    }

    /** o código do título (série) de um episódio, ou o próprio código */
    static String seriesIdOf(String videoId) {
        String[] p = parseEpisodeId(videoId);
        return p != null ? p[0] : videoId;
    }

    /**
     * O episódio depois de cur (mesma ordem de temporada e episódio do serviço de origem; as "Especiais", temporada 0, só entram se cur também for especial).
     * today = "yyyy-MM-dd" (UTC): episódios com data de estreia no futuro não contam. null = não há próximo (ou não se sabe qual é).
     */
    public static String nextEpisodeId(JSONArray videos, String cur, String today) {
        if (videos == null || cur == null) return null;
        List<int[]> order = new ArrayList<>();   // {season, episode, index}
        int curSeason = -1;
        for (int i = 0; i < videos.length(); i++) {
            JSONObject v = videos.optJSONObject(i);
            if (v == null || v.optString("id").isEmpty()) continue;
            int s = v.optInt("season", -1), e = v.optInt("episode", v.optInt("number", -1));
            if (s < 0 || e < 0) continue;
            if (cur.equals(v.optString("id"))) curSeason = s;
            order.add(new int[]{s, e, i});
        }
        if (curSeason < 0) return null;
        final boolean special = curSeason == 0;
        java.util.Collections.sort(order, (a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0]) : Integer.compare(a[1], b[1]));
        boolean seen = false;
        for (int[] o : order) {
            JSONObject v = videos.optJSONObject(o[2]);
            String id = v.optString("id");
            if (!seen) { if (id.equals(cur)) seen = true; continue; }
            if (o[0] == 0 && !special) continue;
            String rel = v.optString("released", v.optString("firstAired", ""));
            if (today != null && rel.length() >= 10 && rel.substring(0, 10).compareTo(today) > 0) return null;   // ainda não saiu
            return id;
        }
        return null;
    }

    /** o código está na lista de episódios? */
    public static boolean hasEpisode(JSONArray videos, String id) {
        if (videos == null || id == null) return false;
        for (int i = 0; i < videos.length(); i++) { JSONObject v = videos.optJSONObject(i); if (v != null && id.equals(v.optString("id"))) return true; }
        return false;
    }

    /** os códigos dos episódios na ordem de ver (temporada, episódio); as "Especiais" (temporada 0) só entram com includeSpecials; os que ainda não estrearam (today = "yyyy-MM-dd") ficam de fora */
    public static List<String> orderedIds(JSONArray videos, boolean includeSpecials, String today) {
        List<int[]> order = new ArrayList<>();
        if (videos != null) for (int i = 0; i < videos.length(); i++) {
            JSONObject v = videos.optJSONObject(i);
            if (v == null || v.optString("id").isEmpty()) continue;
            int s = v.optInt("season", -1), e = v.optInt("episode", v.optInt("number", -1));
            if (s < 0 || e < 0 || (s == 0 && !includeSpecials)) continue;
            String rel = v.optString("released", v.optString("firstAired", ""));
            if (today != null && rel.length() >= 10 && rel.substring(0, 10).compareTo(today) > 0) continue;
            order.add(new int[]{s, e, i});
        }
        java.util.Collections.sort(order, (a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0]) : Integer.compare(a[1], b[1]));
        List<String> out = new ArrayList<>();
        for (int[] o : order) out.add(videos.optJSONObject(o[2]).optString("id"));
        return out;
    }

    // ---------- créditos ----------

    private static final Pattern CREDITS_NAME = Pattern.compile("(?i)(^|[^a-z])(credits?|end ?credits?|ending|outro|cr[eé]ditos?|encerramento|closing)([^a-z]|$)|^\\s*end\\s*$");

    public static final class CreditsAt {
        public final long ms;
        public final String how;   // "capítulo", "legenda", "fim"
        CreditsAt(long ms, String how) { this.ms = ms; this.how = how; }
    }

    /**
     * Onde começam os créditos finais (ms). Capítulos (nome com credits/ending/outro/créditos...) se houver; senão a cauda sem falas da legenda
     * (último diálogo + 4 s, quando depois dele sobra entre 45 s e 8 min); senão os últimos 30 s (2% da duração nos episódios longos, até 90 s).
     * chNames/chStartsMs podem ser null; lastCueEndMs <= 0 = sem legenda lida.
     */
    public static CreditsAt creditsStart(long lenMs, String[] chNames, long[] chStartsMs, long lastCueEndMs) {
        if (chNames != null && chStartsMs != null) {
            int n = Math.min(chNames.length, chStartsMs.length);
            for (int i = 0; i < n; i++) {
                if (chNames[i] == null || !CREDITS_NAME.matcher(chNames[i]).find()) continue;
                long st = chStartsMs[i];
                if (st >= lenMs / 2 && lenMs - st >= 10_000 && lenMs - st <= 15 * 60_000L) return new CreditsAt(st, "capítulo");
            }
        }
        if (lastCueEndMs > 0 && lastCueEndMs >= lenMs / 2) {
            long tail = lenMs - lastCueEndMs;
            if (tail >= 45_000 && tail <= 8 * 60_000L) return new CreditsAt(Math.min(lastCueEndMs + 4000, lenMs - 25_000), "legenda");
        }
        long win = Math.max(30_000, Math.min(90_000, lenMs / 50));
        return new CreditsAt(Math.max(0, lenMs - win), "fim");
    }

    /**
     * O genérico final já começou? (para o Continuar a ver: quem fecha o player a meio do genérico acabou o filme ou o episódio, mesmo antes dos 92 %.)
     * Só conta em vídeos com pelo menos 4 min, como o cartão do próximo episódio.
     */
    public static boolean creditsReached(long timeMs, long lenMs, CreditsAt c) {
        return c != null && lenMs >= 4 * 60_000L && timeMs >= c.ms && timeMs <= lenMs + 2000;
    }

    // ---------- o cartão "Próximo episódio em 10 s" ----------

    /**
     * Estado do cartão: aparece quando o filme chega aos créditos (e só em séries, com próximo episódio, sem pausa feita pela pessoa); depois de
     * Cancelar não volta mais; se a pessoa recuar antes dos créditos o cartão some e pode voltar quando chegar de novo. Pura: só números.
     */
    static final class Gate {
        boolean cancelled, shown;
        long minLenMs = 4 * 60_000L;
        boolean cancel() { cancelled = true; boolean was = shown; shown = false; return was; }

        /** devolve: 0 nada a mudar, 1 mostrar o cartão agora, 2 esconder o cartão (recuou) */
        int step(long timeMs, long lenMs, long creditsMs, boolean paused, boolean enabled) {
            if (!enabled || cancelled || lenMs < minLenMs) return shown ? hide() : 0;
            boolean inCredits = timeMs >= creditsMs && timeMs <= lenMs + 2000;
            if (shown) return inCredits ? 0 : hide();
            if (inCredits && !paused) { shown = true; return 1; }
            return 0;
        }
        private int hide() { shown = false; return 2; }
    }

    // ---------- fontes ----------

    /** uma fonte (um "stream" do addon) já lida */
    public static final class Src {
        public String addon = "", name = "", title = "", url = "", filename = "";
        public long size;   // bytes; 0 = não se sabe
        public boolean torrent;
    }

    /** uma fonte já lida (nome, título e link) a partir do que a app guarda de uma fonte tocada; o nome do arquivo e o tamanho saem do título, como no player */
    public static Src srcOf(String addon, String name, String title, String url) {
        Src r = new Src();
        r.addon = addon == null ? "" : addon;
        r.name = name == null ? "" : name.replace('\n', ' ').trim();
        r.title = title == null ? "" : title.trim();
        r.url = url == null ? "" : url;
        r.filename = r.title.split("\n")[0].trim();
        r.size = sizeFromText(r.title);
        return r;
    }

    static Src srcFrom(JSONObject s, String addon) {
        Src r = new Src();
        r.addon = addon == null ? "" : addon;
        r.name = s.optString("name", "").replace('\n', ' ').trim();
        r.title = s.optString("title", s.optString("description", "")).trim();
        String u = s.optString("url", "");
        r.url = u.startsWith("http") ? u : "";
        r.torrent = r.url.isEmpty();
        JSONObject h = s.optJSONObject("behaviorHints");
        if (h != null) { r.filename = h.optString("filename", ""); r.size = h.optLong("videoSize", 0); }
        if (r.size <= 0) r.size = sizeFromText(r.title);
        if (r.filename.isEmpty()) {
            String first = r.title.split("\n")[0].trim();
            r.filename = first;
        }
        return r;
    }

    private static final Pattern SIZE = Pattern.compile("(?i)(\\d+(?:[.,]\\d+)?)\\s*(GiB|GB|MiB|MB)");
    static long sizeFromText(String t) {
        if (t == null) return 0;
        Matcher m = SIZE.matcher(t);
        if (!m.find()) return 0;
        try {
            double v = Double.parseDouble(m.group(1).replace(',', '.'));
            return (long) (v * (m.group(2).toLowerCase(Locale.ROOT).startsWith("g") ? 1024.0 * 1024 * 1024 : 1024.0 * 1024));
        } catch (NumberFormatException e) { return 0; }
    }

    static int sizeClass(long bytes) {
        if (bytes <= 0) return -1;
        long mb = bytes / (1024 * 1024);
        return mb < 700 ? 0 : mb < 2048 ? 1 : mb < 5120 ? 2 : mb < 12288 ? 3 : mb < 30720 ? 4 : 5;
    }

    static int heightOf(Src s) {
        String t = (s.name + " " + s.title + " " + s.filename).toLowerCase(Locale.ROOT);
        if (t.contains("2160") || t.contains("4k") || t.contains("uhd")) return 2160;
        if (t.contains("1440")) return 1440;
        if (t.contains("1080")) return 1080;
        if (t.contains("720")) return 720;
        if (t.contains("480")) return 480;
        return 0;
    }

    private static final Pattern GROUP_DASH = Pattern.compile("-([A-Za-z0-9]{2,12})(?:\\.[A-Za-z0-9]{2,4})?$");
    private static final Pattern GROUP_BRACKET = Pattern.compile("^\\s*\\[([^\\]]{2,24})\\]");

    /** o grupo de lançamento do nome do arquivo ("Show.S01E03.1080p.WEB-DL.x265-GRUPO.mkv" -> "grupo"; "[SubsPlease] Show - 03" -> "subsplease"); "" se não há */
    static String groupOf(Src s) {
        String f = s.filename == null ? "" : s.filename.trim();
        int nl = f.indexOf('\n');
        if (nl >= 0) f = f.substring(0, nl).trim();
        Matcher b = GROUP_BRACKET.matcher(f);
        if (b.find()) return b.group(1).toLowerCase(Locale.ROOT);
        Matcher d = GROUP_DASH.matcher(f);
        if (d.find() && !d.group(1).matches("(?i)\\d{3,4}p|x26[45]|hevc|dl|rip|ray")) return d.group(1).toLowerCase(Locale.ROOT);
        return "";
    }

    private static String tag(Src s, String... opts) {
        String t = (s.name + " " + s.title + " " + s.filename).toLowerCase(Locale.ROOT).replace('.', ' ').replace('-', ' ').replace('_', ' ');
        for (String o : opts) if (t.contains(o)) return o;
        return "";
    }
    private static String sourceTag(Src s) { return tag(s, "remux", "blu ray", "bluray", "web dl", "webdl", "webrip", "hdtv", "bdrip"); }
    private static String codecTag(Src s) { return tag(s, "x265", "hevc", "h265", "x264", "h264", "av1"); }
    private static boolean hdr(Src s) { String t = (s.name + " " + s.title + " " + s.filename).toLowerCase(Locale.ROOT); return t.contains("hdr") || t.contains("dolby vision") || t.contains(" dv "); }

    /** nota de parecença de cand com cur (-1 = não serve: outra qualidade ou sem link direto) */
    static int similarity(Src cur, Src cand) {
        if (cand.url.isEmpty()) return -1;
        int hc = heightOf(cur), hd = heightOf(cand);
        if (hc != hd) return -1;
        int s = 0;
        String gc = groupOf(cur), gd = groupOf(cand);
        if (!gc.isEmpty() && gc.equals(gd)) s += 40; else if (gc.isEmpty() && gd.isEmpty()) s += 20;
        if (cur.addon.equals(cand.addon)) s += 20;
        if (!sourceTag(cur).isEmpty() && sourceTag(cur).replace(" ", "").equals(sourceTag(cand).replace(" ", ""))) s += 15;
        String cc = codecTag(cur).replace("hevc", "x265").replace("h265", "x265").replace("h264", "x264");
        String cd = codecTag(cand).replace("hevc", "x265").replace("h265", "x265").replace("h264", "x264");
        if (!cc.isEmpty() && cc.equals(cd)) s += 10;
        if (hdr(cur) == hdr(cand)) s += 10;
        int a = sizeClass(cur.size), b = sizeClass(cand.size);
        if (a >= 0 && b >= 0) { if (a == b) s += 15; else if (Math.abs(a - b) == 1) s += 5; else s -= 10; }
        return s;
    }

    /**
     * A fonte do próximo episódio que "é a mesma" (mesmo addon, mesma qualidade, grupo e tamanho parecidos). null = nenhuma serve: abre-se a janela
     * normal de fontes para a pessoa escolher. Nota mínima 60: o addon igual (20) + grupo igual (40), ou addon + fonte + codec + tamanho...
     */
    public static Src matchNext(Src cur, List<Src> cands) {
        Src best = null;
        int bs = -1;
        for (Src c : cands) {
            if (!cur.addon.equals(c.addon)) continue;
            int s = similarity(cur, c);
            if (s > bs) { bs = s; best = c; }
        }
        return bs >= 60 ? best : null;
    }

    /** a identidade de uma fonte (para não repetir a que já falhou): addon + nome do arquivo + tamanho */
    static String identity(Src s) {
        return s.addon + "|" + (s.filename.isEmpty() ? s.title : s.filename).toLowerCase(Locale.ROOT).trim() + "|" + s.size;
    }

    /** o mesmo arquivo com o link renovado (os links do debrid expiram a meio do filme): mesmo addon e mesmo nome de arquivo, link diferente */
    static Src refresh(Src cur, List<Src> cands) {
        String id = identity(cur);
        Src best = null;
        for (Src c : cands) {
            if (c.url.isEmpty() || !cur.addon.equals(c.addon)) continue;
            if (!identity(c).equals(id) && !(cur.filename.length() > 8 && cur.filename.equalsIgnoreCase(c.filename))) continue;
            if (best == null || c.url.equals(cur.url)) best = c;   // prefere o de link novo (se só há o igual, devolve-o: a quem chama cabe ver se mudou)
            if (!c.url.equals(cur.url)) return c;
        }
        return best;
    }

    /** a próxima fonte da MESMA qualidade que ainda não foi tentada (outra identidade e outro link); a mais parecida primeiro, com bónus para outro addon */
    static Src fallback(Src cur, List<Src> cands, Set<String> triedIds, Set<String> triedUrls) {
        Src best = null;
        int bs = Integer.MIN_VALUE;
        for (Src c : cands) {
            if (c.url.isEmpty() || triedUrls.contains(c.url) || triedIds.contains(identity(c))) continue;
            int s = similarity(cur, c);
            if (s < 0) continue;
            if (!cur.addon.equals(c.addon)) s += 25;   // outro addon = outro servidor/debrid provável
            if (s > bs) { bs = s; best = c; }
        }
        return best;
    }

    // ---------- faixa de áudio: o mesmo idioma no episódio seguinte ----------

    private static final String[] LANGS = {"portuguese", "português", "portugues", "brazil", "english", "inglês", "ingles", "japanese", "japonês", "spanish", "español", "french", "français", "german", "deutsch", "italian", "korean", "chinese", "russian", "hindi", "arabic", "turkish", "polish", "dutch", "swedish", "por", "eng", "jpn", "spa", "fre", "fra", "ger", "deu", "ita", "kor", "chi", "zho", "rus"};

    /** o idioma lido do nome da faixa ("Track 2 - [Japanese]", "English - AC3 5.1"); "" se não achou */
    static String langOfTrackName(String name) {
        if (name == null) return "";
        String t = name.toLowerCase(Locale.ROOT);
        for (String l : LANGS) {
            Matcher m = Pattern.compile("(^|[^a-zà-ú])" + Pattern.quote(l) + "([^a-zà-ú]|$)").matcher(t);
            if (m.find()) return canon(l);
        }
        return "";
    }
    private static String canon(String l) {
        switch (l) {
            case "portuguese": case "português": case "portugues": case "brazil": case "por": return "pt";
            case "english": case "inglês": case "ingles": case "eng": return "en";
            case "japanese": case "japonês": case "jpn": return "ja";
            case "spanish": case "español": case "spa": return "es";
            case "french": case "français": case "fre": case "fra": return "fr";
            case "german": case "deutsch": case "ger": case "deu": return "de";
            case "italian": case "ita": return "it";
            case "korean": case "kor": return "ko";
            case "chinese": case "chi": case "zho": return "zh";
            case "russian": case "rus": return "ru";
            default: return l;
        }
    }

    /** qual das faixas de áudio (nomes) é a que a pessoa usava: o mesmo nome; senão o mesmo idioma; -1 se nenhuma */
    static int pickAudioByPreference(String wantedName, String[] names) {
        if (wantedName == null || names == null) return -1;
        for (int i = 0; i < names.length; i++) if (wantedName.equals(names[i])) return i;
        String lang = langOfTrackName(wantedName);
        if (lang.isEmpty()) return -1;
        for (int i = 0; i < names.length; i++) if (lang.equals(langOfTrackName(names[i]))) return i;
        return -1;
    }

    // ---------- lista de vistos do serviço de origem ("anchorVideoId:anchorLength:base64(zlib(bits))") ----------

    /**
     * Marca o episódio no texto "watched" do item da biblioteca. Conservador: se o texto que já existe não for lido sem dúvida, devolve-o
     * como estava (nunca estraga o que o serviço de origem já guardou). videoIds = ids dos episódios na ordem do serviço de origem.
     */
    public static String markWatched(String serialized, List<String> videoIds, String videoId) {
        int idx = videoIds.indexOf(videoId);
        if (idx < 0) return serialized;
        try {
            byte[] bits = new byte[(videoIds.size() + 7) / 8];
            if (serialized != null && !serialized.isEmpty() && !"null".equals(serialized)) {
                int c2 = serialized.lastIndexOf(':');
                int c1 = c2 > 0 ? serialized.lastIndexOf(':', c2 - 1) : -1;
                if (c1 <= 0) return serialized;
                String anchorId = serialized.substring(0, c1);
                int anchorLen = Integer.parseInt(serialized.substring(c1 + 1, c2));
                byte[] old = inflate(base64Decode(serialized.substring(c2 + 1)));
                int anchorIdx = videoIds.indexOf(anchorId);
                if (anchorIdx < 0 || anchorIdx + 1 != anchorLen) return serialized;   // a lista de episódios mudou: deixa como está
                if (old.length > bits.length) return serialized;
                System.arraycopy(old, 0, bits, 0, old.length);
            }
            bits[idx / 8] |= (byte) (1 << (idx % 8));
            int last = videoIds.size() - 1;
            return videoIds.get(last) + ":" + (last + 1) + ":" + base64Encode(deflate(bits));
        } catch (Exception e) { return serialized; }
    }

    /** os ids dos episódios marcados como vistos neste texto (vazio se não se lê sem dúvida); videoIds = ids dos episódios na ordem do serviço de origem */
    public static java.util.Set<String> watchedSet(String serialized, List<String> videoIds) {
        java.util.Set<String> out = new java.util.HashSet<>();
        if (serialized == null || serialized.isEmpty() || "null".equals(serialized) || videoIds == null) return out;
        try {
            int c2 = serialized.lastIndexOf(':');
            byte[] b = inflate(base64Decode(serialized.substring(c2 + 1)));
            for (int i = 0; i < videoIds.size(); i++) if (i / 8 < b.length && (b[i / 8] & (1 << (i % 8))) != 0) out.add(videoIds.get(i));
        } catch (Exception e) { /* ilegível: ninguém visto */ }
        return out;
    }

    /** o episódio está marcado como visto neste texto? (para os testes) */
    public static boolean isWatched(String serialized, List<String> videoIds, String videoId) {
        try {
            int idx = videoIds.indexOf(videoId);
            int c2 = serialized.lastIndexOf(':');
            byte[] b = inflate(base64Decode(serialized.substring(c2 + 1)));
            return idx >= 0 && idx / 8 < b.length && (b[idx / 8] & (1 << (idx % 8))) != 0;
        } catch (Exception e) { return false; }
    }

    private static byte[] deflate(byte[] in) {
        Deflater d = new Deflater();
        d.setInput(in);
        d.finish();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[256];
        while (!d.finished()) o.write(buf, 0, d.deflate(buf));
        d.end();
        return o.toByteArray();
    }

    private static byte[] inflate(byte[] in) throws Exception {
        Inflater f = new Inflater();
        f.setInput(in);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[256];
        while (!f.finished()) {
            int n = f.inflate(buf);
            if (n == 0 && (f.needsInput() || f.needsDictionary())) throw new Exception("zlib incompleto");
            o.write(buf, 0, n);
        }
        f.end();
        return o.toByteArray();
    }

    private static final String B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";

    static String base64Encode(byte[] d) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < d.length; i += 3) {
            int v = (d[i] & 255) << 16 | (i + 1 < d.length ? (d[i + 1] & 255) << 8 : 0) | (i + 2 < d.length ? d[i + 2] & 255 : 0);
            b.append(B64.charAt(v >> 18 & 63)).append(B64.charAt(v >> 12 & 63));
            b.append(i + 1 < d.length ? B64.charAt(v >> 6 & 63) : '=').append(i + 2 < d.length ? B64.charAt(v & 63) : '=');
        }
        return b.toString();
    }

    static byte[] base64Decode(String s) {
        s = s.trim().replace('-', '+').replace('_', '/');
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        int acc = 0, bits = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '=') break;
            int v = B64.indexOf(ch);
            if (v < 0) throw new IllegalArgumentException("base64");
            acc = acc << 6 | v;
            bits += 6;
            if (bits >= 8) { bits -= 8; o.write((acc >> bits) & 255); }
        }
        return o.toByteArray();
    }
}
