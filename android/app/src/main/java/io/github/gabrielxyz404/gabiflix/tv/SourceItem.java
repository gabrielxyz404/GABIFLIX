package io.github.gabrielxyz404.gabiflix.tv;

import io.github.gabrielxyz404.gabiflix.SourceRes;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Uma fonte (stream de um addon) já interpretada para a janela de fontes da TV. Sem Android: testado na JVM.
 * Tudo sai do TEXTO do stream (nome + título/descrição): "[RD+] Torrentio 4k", "RD⚡ Comet", "TB download", "Real-Debrid", "TorBox"...
 * Nada vem de chaves nem de endereços. O que não se reconhece fica vazio (e não aparece).
 */
final class SourceItem {
    Conta.Source src;
    String service = "";    // RD, TB, AD, PM, DL, … (vazio: desconhecido, sem selo)
    boolean cached;         // pronto no serviço (toca na hora)
    String quality = "";    // 4K, 1080p, 720p, SD (vazio: desconhecida)
    int qRank;              // 4, 3, 2, 1 (SD), 0 (desconhecida)
    double sizeGb;
    boolean pt;             // áudio em português
    String hdrFmt = "";     // Dolby Vision, HDR10+… (vazio: SDR/desconhecido)
    String audio = "";      // "Atmos 5.1", "7.1", "5.1", "2.0", "DTS", "TrueHD" ou vazio
    boolean subsPt;         // legendas em português
    String type = "";       // REMUX, BluRay, WEB-DL, WEBRip, WEB, HDTV… (+ codec x265/AV1)
    String langs = "";
    boolean upscaled;       // diz 4K mas o nome diz que foi ampliado ("UpScaled 2160p", "AI Upscale"...): fica depois do 4K nativo, com a etiqueta "4K (ampliado)"
    boolean not4k;          // o leitor já mediu esta fonte (mesmo ficheiro e tamanho) e a imagem não era 4K
    String verText = "";    // nome + descrição crus (para a marca de "outra versão")
    int measuredH;          // a altura medida (só quando not4k)
    String key = "";        // nome do ficheiro normalizado + tamanho (SourceRes.key); a identidade para "não é 4K"
    private double qEff;    // qualidade para ordenar: 4 (nativo), 3,5 (4K ampliado), ou a medida
    int gRank;              // a fila: 4, G_UPSCALED, 3, 2, 0
    /** a fila "4K (ampliado)": entre o 4K nativo e o 1080p */
    static final int G_UPSCALED = 35;

    private static final String W = "a-z0-9\\u00e0-\\u00ff";
    private static final Pattern SVC_BRACKET = Pattern.compile("\\[\\s*(RD|TB|AD|PM|DL|OC|ED|PKP)\\s*(\\+|⚡|⬇\\uFE0F?|download|cached)?\\s*\\]", Pattern.CASE_INSENSITIVE);
    private static final Pattern SVC_LOOSE = Pattern.compile("(?<![" + W + "])(RD|TB|AD|PM|DL)\\s*(\\+|⚡|⬇\\uFE0F?|download)(?![" + W + "+])", Pattern.CASE_INSENSITIVE);
    private static final Pattern SVC_START = Pattern.compile("^\\s*(RD|TB)(?![" + W + "])", Pattern.CASE_INSENSITIVE);
    private static final Pattern SIZE = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(GB|GiB|MB|MiB)(?![a-z])", Pattern.CASE_INSENSITIVE);
    private static final Pattern PT = Pattern.compile("🇧🇷|🇵🇹|\\bdublado\\b|\\bdual\\b|pt[-_. ]?br|\\bportugu", Pattern.CASE_INSENSITIVE);
    private static final Pattern SUBS_PT = Pattern.compile("(legendas?|subs?|subtitles?)[^\\n]{0,24}(?<![" + W + "])(pt|por|portugu)|(?<![" + W + "])(pt|por|portugu)[^\\n]{0,24}(legendas?|subs?|subtitles?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern Q4K = Pattern.compile("(?<![" + W + "])(2160p|4k|uhd)(?![" + W + "])", Pattern.CASE_INSENSITIVE);
    private static final Pattern Q1080 = Pattern.compile("(?<![" + W + "])(1080[pi]|fullhd|fhd)(?![" + W + "])", Pattern.CASE_INSENSITIVE);
    private static final Pattern Q720 = Pattern.compile("(?<![" + W + "])720p(?![" + W + "])", Pattern.CASE_INSENSITIVE);
    private static final Pattern QSD = Pattern.compile("(?<![" + W + "])(480p|576p|sd|dvdrip|dvdscr|cam|camrip|telesync)(?![" + W + "])", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATMOS = Pattern.compile("atmos", Pattern.CASE_INSENSITIVE);
    private static final Pattern CH71 = Pattern.compile("(?<![0-9])7[. ]1(?![0-9])");
    private static final Pattern CH51 = Pattern.compile("(?<![0-9])5[. ]1(?![0-9])");
    private static final Pattern CH20 = Pattern.compile("(?<![0-9])2[. ]0(?![0-9])");
    private static final Pattern TRUEHD = Pattern.compile("true[ ._-]?hd", Pattern.CASE_INSENSITIVE);
    private static final Pattern DTS = Pattern.compile("(?<![" + W + "])dts(?![" + W + "])", Pattern.CASE_INSENSITIVE);
    private static final Pattern REMUX = Pattern.compile("remux", Pattern.CASE_INSENSITIVE);
    private static final Pattern BLURAY = Pattern.compile("blu[-. ]?ray|bdrip|brrip|(?<![" + W + "])bd(?:25|50|remux)?(?![" + W + "])", Pattern.CASE_INSENSITIVE);
    private static final Pattern WEBDL = Pattern.compile("web[-. ]?dl", Pattern.CASE_INSENSITIVE);
    private static final Pattern WEBRIP = Pattern.compile("web[-. ]?rip", Pattern.CASE_INSENSITIVE);
    private static final Pattern WEB = Pattern.compile("(?<![" + W + "])web(?![" + W + "])", Pattern.CASE_INSENSITIVE);
    private static final Pattern HDTV = Pattern.compile("hdtv|pdtv", Pattern.CASE_INSENSITIVE);
    private static final Pattern DVD = Pattern.compile("dvd[-. ]?rip|dvdscr", Pattern.CASE_INSENSITIVE);
    private static final Pattern HEVC = Pattern.compile("(?<![" + W + "])(x265|h[. ]?265|hevc)(?![" + W + "])", Pattern.CASE_INSENSITIVE);
    private static final Pattern AV1 = Pattern.compile("(?<![" + W + "])av1(?![" + W + "])", Pattern.CASE_INSENSITIVE);
    private static final Pattern UNCACHED = Pattern.compile("uncached|not[ -]cached|(?<![" + W + "])download(?![" + W + "])", Pattern.CASE_INSENSITIVE);
    private static final Pattern CACHED = Pattern.compile("(?<![" + W + "])(cached|instant|imediato)(?![" + W + "])", Pattern.CASE_INSENSITIVE);

    static SourceItem parse(Conta.Source s) {
        SourceItem it = new SourceItem();
        it.src = s;
        it.verText = (s.name == null ? "" : s.name) + " " + (s.title == null ? "" : s.title);
        String name = s.name == null ? "" : s.name, title = s.title == null ? "" : s.title;
        String all = name + "\n" + title;
        String low = all.toLowerCase(Locale.ROOT);
        // serviço de debrid e se já está pronto
        String flag = null;
        Matcher m = SVC_BRACKET.matcher(all);
        if (m.find()) { it.service = m.group(1).toUpperCase(Locale.ROOT); flag = m.group(2); }
        else if ((m = SVC_LOOSE.matcher(name)).find()) { it.service = m.group(1).toUpperCase(Locale.ROOT); flag = m.group(2); }
        else if ((m = SVC_START.matcher(name)).find()) it.service = m.group(1).toUpperCase(Locale.ROOT);
        else if (low.contains("real-debrid") || low.contains("realdebrid") || low.contains("real debrid")) it.service = "RD";
        else if (low.contains("torbox")) it.service = "TB";
        else if (low.contains("alldebrid") || low.contains("all-debrid")) it.service = "AD";
        else if (low.contains("premiumize")) it.service = "PM";
        else if (low.contains("debrid-link") || low.contains("debridlink")) it.service = "DL";
        if (flag != null) {
            String f = flag.toLowerCase(Locale.ROOT);
            it.cached = !(f.startsWith("⬇") || f.equals("download"));
        } else if (UNCACHED.matcher(name).find()) it.cached = false;
        else it.cached = true;   // um link direto sem marca de "a descarregar" já toca
        if (flag == null && CACHED.matcher(all).find()) it.cached = true;
        // qualidade
        if (Q4K.matcher(all).find()) { it.quality = "4K"; it.qRank = 4; }
        else if (Q1080.matcher(all).find()) { it.quality = "1080p"; it.qRank = 3; }
        else if (Q720.matcher(all).find()) { it.quality = "720p"; it.qRank = 2; }
        else if (QSD.matcher(all).find()) { it.quality = "SD"; it.qRank = 1; }
        // tamanho (primeiro valor com unidade)
        Matcher z = SIZE.matcher(title);
        boolean hasSize = z.find();
        if (!hasSize) { z = SIZE.matcher(name); hasSize = z.find(); }
        if (hasSize) {
            try {
                double v = Double.parseDouble(z.group(1).replace(',', '.'));
                it.sizeGb = z.group(2).toUpperCase(Locale.ROOT).startsWith("M") ? v / 1024 : v;
            } catch (NumberFormatException ignored) {}
        }
        if (it.sizeGb <= 0 && s.videoSize > 0) it.sizeGb = s.videoSize / 1073741824.0;   // sem tamanho no texto: o do addon (behaviorHints.videoSize, em bytes)
        it.pt = PT.matcher(all).find();
        it.subsPt = SUBS_PT.matcher(all).find();
        // áudio
        String ch = CH71.matcher(all).find() ? "7.1" : CH51.matcher(all).find() ? "5.1" : CH20.matcher(all).find() ? "2.0" : "";
        if (ATMOS.matcher(all).find()) it.audio = ch.isEmpty() ? "Atmos" : "Atmos " + ch;
        else if (!ch.isEmpty()) it.audio = ch;
        else if (TRUEHD.matcher(all).find()) it.audio = "TrueHD";
        else if (DTS.matcher(all).find()) it.audio = "DTS";
        // origem
        String ty = "";
        if (REMUX.matcher(all).find()) ty = "REMUX";
        else if (BLURAY.matcher(all).find()) ty = "BluRay";
        else if (WEBDL.matcher(all).find()) ty = "WEB-DL";
        else if (WEBRIP.matcher(all).find()) ty = "WEBRip";
        else if (WEB.matcher(all).find()) ty = "WEB";
        else if (HDTV.matcher(all).find()) ty = "HDTV";
        else if (DVD.matcher(all).find()) ty = "DVDRip";
        if (!ty.equals("REMUX")) {
            if (HEVC.matcher(all).find()) ty = ty.isEmpty() ? "x265" : ty + " x265";
            else if (AV1.matcher(all).find()) ty = ty.isEmpty() ? "AV1" : ty + " AV1";
        }
        it.type = ty;
        if (s.langs == null) s.langs = SourceLangs.detect(s.name, s.title, s.file);   // uma vez por fonte
        it.langs = s.langs;
        if (s.hdrFmt == null) s.hdrFmt = SourceHdr.detect(s.name, s.title);   // uma vez por fonte
        it.hdrFmt = s.hdrFmt;
        if (it.qRank == 4) {
            it.key = SourceRes.key("", s.title, 0);
            it.upscaled = SourceRes.upscaled(name, title);
        }
        it.tier();
        return it;
    }

    /** o leitor já mediu esta fonte ({@code h} px de altura, 0 = nunca): se tinha dito 4K e a imagem tem menos de 2000 px, passa a "não é 4K" na qualidade medida */
    SourceItem applyMeasured(int h) {
        if (qRank == 4 && h > 0 && h < 2000) { not4k = true; measuredH = h; upscaled = false; }
        else { not4k = false; measuredH = 0; if (qRank == 4) upscaled = SourceRes.upscaled(src == null ? "" : src.name, src == null ? "" : src.title); }
        tier();
        return this;
    }

    private void tier() {
        int q = qRank;
        if (not4k) q = measuredH >= 1000 ? 3 : measuredH >= 700 ? 2 : 1;
        qEff = upscaled ? 3.5 : q;
        gRank = upscaled ? G_UPSCALED : groupRank(q);
    }

    // ---------- texto do cartão ----------

    static String serviceName(String code) {
        switch (code) {
            case "RD": return "Real-Debrid";
            case "TB": return "TorBox";
            case "AD": return "AllDebrid";
            case "PM": return "Premiumize";
            case "DL": return "Debrid-Link";
            case "OC": return "Offcloud";
            case "ED": return "EasyDebrid";
            case "PKP": return "PikPak";
            default: return "";
        }
    }

    String stateLabel() { return cached ? "⚡ " + Tr.t("Imediato") : Tr.t("A preparar"); }

    /** "HDR · Atmos 5.1 · legendas PT": o que mais pesa na escolha; em 4K sem HDR diz "SDR" */
    String kindLine() {
        List<String> p = new ArrayList<>();
        if (not4k) p.add(Tr.t("não é 4K"));
        if (!hdrFmt.isEmpty()) p.add(hdrFmt); else if (qRank == 4 && !not4k) p.add("SDR");
        if (!audio.isEmpty()) p.add(audio);
        if (subsPt) p.add(Tr.t("legendas PT"));
        return p.isEmpty() ? Tr.t("Sem detalhes") : join(p);
    }

    /** "WEB-DL · 18,4 GB · PT" */
    String metaLine() {
        List<String> p = new ArrayList<>();
        if (!type.isEmpty()) p.add(type);
        String sz = sizeLabel(sizeGb);
        if (!sz.isEmpty()) p.add(sz);
        if (pt) p.add("PT");
        return join(p);
    }

    // ---------- o cartão da janela de fontes (a informação útil à frente; as três linhas abaixo nunca ficam vazias) ----------

    /** 1.ª linha, a que mais pesa na escolha: «4K · Dolby Vision», «1080p · WEB-DL», «720p». Sem nada reconhecido: «Fonte». */
    String headline() {
        List<String> p = new ArrayList<>();
        if (not4k) p.add(Tr.t("não é 4K"));
        else if (upscaled) p.add(Tr.t("4K ampliado"));
        else if (!quality.isEmpty()) p.add(quality);
        if (!hdrFmt.isEmpty()) p.add(hdrFmt); else if (!type.isEmpty()) p.add(type);
        return p.isEmpty() ? Tr.t("Fonte") : join(p);
    }

    /** 2.ª linha: o tamanho, as bandeiras dos áudios e o som: «14,2 GB · 🇧🇷 🇬🇧 · Atmos 5.1 · legendas PT». Só o que o addon disse. */
    String detailLine() {
        List<String> p = new ArrayList<>();
        String sz = sizeLabel(sizeGb);
        if (!sz.isEmpty()) p.add(sz);
        if (!langs.isEmpty()) p.add(langs); else if (pt) p.add("PT");
        if (!audio.isEmpty()) p.add(audio);
        if (subsPt) p.add(Tr.t("legendas PT"));
        return join(p);
    }

    /** 3.ª linha: de onde vem: «WEB-DL · Real-Debrid · Torrentio» (a origem só quando já não está na 1.ª linha) */
    String originLine() {
        List<String> p = new ArrayList<>();
        if (!hdrFmt.isEmpty() && !type.isEmpty()) p.add(type);
        String svc = serviceName(service);
        if (!svc.isEmpty()) p.add(svc);
        String ad = src == null || src.addon == null ? "" : src.addon.trim();
        if (!ad.isEmpty()) p.add(ad);
        return join(p);
    }

    /** a cache: «Pronta» (toca na hora) ou «A preparar» (o serviço ainda a vai buscar) */
    String cacheLabel() { return cached ? Tr.t("Pronta") : Tr.t("A preparar"); }

    private static String join(List<String> p) {
        StringBuilder b = new StringBuilder();
        for (String s : p) { if (b.length() > 0) b.append(" · "); b.append(s); }
        return b.toString();
    }

    /** "18,4 GB", "4 GB", "850 MB"; vazio se o addon não disse o tamanho */
    static String sizeLabel(double gb) {
        if (gb <= 0) return "";
        if (gb < 1) return Math.round(gb * 1024) + " MB";
        String s = String.format(Locale.ROOT, "%.1f", gb);
        if (s.endsWith(".0")) s = s.substring(0, s.length() - 2);
        return s.replace('.', ',') + " GB";
    }

    // ---------- grupos e a melhor fonte ----------

    /** título do grupo: 4K, 1080p, 720p e "Outras" (SD e desconhecidas) */
    static String groupOf(int qRank) { return qRank == G_UPSCALED ? Tr.t("4K (ampliado)") : qRank >= 4 ? "4K" : qRank == 3 ? "1080p" : qRank == 2 ? "720p" : Tr.t("Outras"); }
    static int groupRank(int qRank) { return qRank >= 2 ? qRank : 0; }

    int hdrRank() {
        String h = hdrFmt;
        if (h.startsWith("DV +")) return 5;
        if (h.equals("HDR10+") || h.equals("Dolby Vision")) return 4;
        if (h.equals("HDR10")) return 3;
        if (h.equals("HDR")) return 2;
        return h.isEmpty() ? 0 : 1;
    }

    int audioRank() {
        if (audio.startsWith("Atmos")) return 4;
        if (audio.equals("7.1")) return 3;
        if (audio.equals("5.1") || audio.equals("TrueHD") || audio.equals("DTS")) return 2;
        return audio.isEmpty() ? 0 : 1;
    }

    /** 0 = tamanho razoável; 1 = pequeno demais para a qualidade (provavelmente pouco débito); 2 = enorme (REMUX de 40+ GB engasga um Fire TV Stick) */
    int sizeTier() {
        if (sizeGb <= 0) return 0;
        if (sizeGb > 40) return 2;
        int q = not4k ? (int) qEff : qRank;
        double min = q >= 4 ? 6 : q == 3 ? 1.5 : q == 2 ? 0.6 : 0;
        return sizeGb < min ? 1 : 0;
    }

    /** o quanto o tamanho se afasta do «bom» (maior = pior): 0 = dentro do ideal (1080p 4–15 GB, 4K 15–40 GB), 1 = desconhecido, 2 = acima do ideal, 3 = abaixo do mínimo (pouco débito) */
    int sizeFit() {
        if (sizeGb <= 0) return 1;
        int q = not4k ? (int) qEff : qRank;
        double min = q >= 4 ? 15 : q == 3 ? 4 : q == 2 ? 0.6 : 0, max = q >= 4 ? 40 : q == 3 ? 15 : q == 2 ? 4 : 1e9;
        return sizeGb < min ? 3 : sizeGb > max ? 2 : 0;
    }

    // ---------- língua do áudio preferida e o filtro de qualidade (as mesmas regras de ui/js/fontes.js) ----------

    private static volatile String audioPref = "";
    /** a língua do áudio preferida das Definições: "" (nenhuma), "pt", "en", "de", "es", "fr" ou "it"; fontes com essa língua vão à frente (e «Tocar a melhor» prefere-as) */
    static void setAudioPref(String code) { audioPref = code == null ? "" : code.trim().toLowerCase(Locale.ROOT); }
    static String audioPref() { return audioPref; }
    private String lmPref = null;
    private boolean lm;
    /** o áudio desta fonte inclui a língua preferida ("pt" aceita PT e PT-BR); sem preferência ou sem língua conhecida: não */
    boolean langMatch() {
        String p = audioPref;
        if (!p.equals(lmPref)) {
            lm = false;
            if (!p.isEmpty()) for (String c : SourceTags.langCodes(langs)) if (c.equalsIgnoreCase(p) || (p.equals("pt") && c.equals("PT-BR"))) lm = true;
            lmPref = p;
        }
        return lm;
    }

    /** 4K (também o ampliado) ou 1080p: o que se mostra. Abaixo disso (720p, SD, CAM, sem resolução conhecida) só entra quando não há nada melhor */
    boolean high() { return qEff >= 3; }

    /**
     * As fontes a mostrar: só 4K e 1080p; se não houver nenhuma, as restantes (para não ficar sem nada) — mas só quando a procura acabou ({@code finished}),
     * para um 720p que chega primeiro não aparecer e desaparecer logo a seguir. Fontes sem resolução conhecida contam como «restantes».
     */
    static List<SourceItem> visible(List<SourceItem> all, boolean finished) {
        List<SourceItem> hi = new ArrayList<>();
        for (SourceItem it : all) if (it.high()) hi.add(it);
        if (!hi.isEmpty()) return hi;
        return finished ? new ArrayList<>(all) : hi;
    }

    /** os serviços em uso noutro aparelho («RD», «TB»; ver EmUso): essas fontes ficam para trás e «Tocar a melhor» prefere o outro debrid. As mesmas regras em ui/js/fontes.js */
    private static volatile java.util.Set<String> busy = java.util.Collections.emptySet();
    static void setBusy(java.util.Set<String> s) { busy = s == null ? java.util.Collections.<String>emptySet() : s; }
    boolean inUse() { return busy.contains(service); }
    private boolean otherDebrid() { return (service.equals("RD") || service.equals("TB")) && !inUse(); }

    private static volatile String catalogTitle = "";
    /** o título do catálogo da janela de fontes aberta (vazio = sem desempate por versão) */
    static void setTitle(String t) { catalogTitle = t == null ? "" : t; }
    boolean otherVersion() { String t = catalogTitle; return !t.isEmpty() && !io.github.gabrielxyz404.gabiflix.SourceVersion.versionMark(verText, t).isEmpty(); }

    /** positivo se {@code a} é melhor que {@code b}: pronta na hora, qualidade, tamanho razoável, HDR, áudio, e por fim a mais pequena */
    static int compareBest(SourceItem a, SourceItem b) {
        if (a.inUse() != b.inUse()) return a.inUse() ? -1 : 1;
        if (a.cached != b.cached) return a.cached ? 1 : -1;
        if (!busy.isEmpty() && a.otherDebrid() != b.otherDebrid()) return a.otherDebrid() ? 1 : -1;
        if (a.langMatch() != b.langMatch()) return a.langMatch() ? 1 : -1;   // a língua do áudio preferida vem antes da qualidade (só há 4K/1080p à vista)
        if (a.qEff != b.qEff) return Double.compare(a.qEff, b.qEff);
        if (a.sizeFit() != b.sizeFit()) return Integer.compare(b.sizeFit(), a.sizeFit());
        if (a.hdrRank() != b.hdrRank()) return Integer.compare(a.hdrRank(), b.hdrRank());
        if (a.audioRank() != b.audioRank()) return Integer.compare(a.audioRank(), b.audioRank());
        boolean oa = a.otherVersion(), ob = b.otherVersion();   // desempate: a que traz marca de outra versão (que o título não traz) fica atrás
        if (oa != ob) return oa ? -1 : 1;
        // mesmo encaixe de tamanho: dentro do ideal (ou abaixo dele) a maior (mais débito); acima do ideal a mais pequena (mais perto dele)
        return a.sizeFit() == 2 ? Double.compare(b.sizeGb, a.sizeGb) : Double.compare(a.sizeGb, b.sizeGb);
    }

    // ---------- as secções da janela de fontes: «4K» e «1080p», no máximo 5 fontes cada ----------
    // O critério de «melhor» é UM SÓ, o de compareBest (e «Tocar a melhor» usa-o): fonte pronta na hora > língua do áudio preferida > qualidade > tamanho razoável
    // (nada de remuxes enormes) > Dolby Vision/HDR10+/HDR > áudio (Atmos/TrueHD > 7.1 > 5.1/DTS > estéreo) > sem marca de outra versão > em 4K a maior, nas outras a mais pequena.
    // Fontes quase iguais (mesmas etiquetas e tamanho ±1 %) contam como uma. As mesmas regras em ui/js/fontes.js (sections).
    static final int TOP_N = 5;

    static final class Section {
        final int rank;                 // 4 = 4K, 3 = 1080p, 2 = 720p, 0 = outras (as duas últimas só quando não há 4K nem 1080p)
        final int total;                // quantas fontes há na secção (antes de cortar nas 5 melhores)
        final List<SourceItem> items;   // as melhores, da melhor para a pior
        Section(int rank, int total, List<SourceItem> items) { this.rank = rank; this.total = total; this.items = items; }
    }

    private int secRank() { return qEff >= 4 ? 4 : qEff >= 3 ? 3 : qEff >= 2 ? 2 : 0; }

    private static boolean nearDuplicate(SourceItem a, SourceItem b) {
        if (a.inUse() != b.inUse() || a.not4k != b.not4k || !a.quality.equals(b.quality) || !a.hdrFmt.equals(b.hdrFmt) || !a.audio.equals(b.audio) || !a.langs.equals(b.langs)
                || !a.type.equals(b.type) || a.cached != b.cached) return false;
        double x = a.sizeGb, y = b.sizeGb;
        if (x <= 0 || y <= 0) return x <= 0 && y <= 0;
        return Math.abs(x - y) <= 0.01 * Math.max(x, y);
    }

    /** as secções (4K, 1080p; ou 720p e outras se não houver nenhuma das duas): cada uma com as {@link #TOP_N} melhores; as quase-repetidas só entram se sobrarem lugares */
    static List<Section> sections(List<SourceItem> all, boolean finished) {
        List<SourceItem> vis = visible(all, finished);
        List<Section> out = new ArrayList<>();
        for (int r : new int[]{4, 3, 2, 0}) {
            List<SourceItem> l = new ArrayList<>();
            for (SourceItem it : vis) if (it.secRank() == r) l.add(it);
            if (l.isEmpty()) continue;
            java.util.Collections.sort(l, (x, y) -> compareBest(y, x));   // estável: a ordem do addon mantém-se nos empates
            List<SourceItem> top = new ArrayList<>();
            int used = 0;   // as em uso vêm no fim da ordem: guardam-se até 2 lugares para continuarem à vista (marcadas, ainda escolhíveis)
            for (SourceItem it : l) if (it.inUse()) used++;
            for (SourceItem it : l) {
                if (top.size() >= TOP_N) break;
                if (!it.inUse() && top.size() >= TOP_N - Math.min(2, used)) continue;
                boolean dup = false;
                for (SourceItem t : top) if (nearDuplicate(t, it)) { dup = true; break; }
                if (!dup) top.add(it);
            }
            // sobram lugares: entram também as quase iguais (servem de reserva se a primeira falhar, e o número de fontes bate certo), pela mesma ordem
            if (top.size() < Math.min(TOP_N, l.size())) {
                for (SourceItem it : l) if (top.size() < TOP_N && !top.contains(it)) top.add(it);
                List<SourceItem> ord = new ArrayList<>();
                for (SourceItem it : l) if (top.contains(it)) ord.add(it);
                top = ord;
            }
            out.add(new Section(r, l.size(), top));
        }
        return out;
    }

    /** a melhor de todas (a primeira em caso de empate); null se a lista é vazia */
    static SourceItem best(List<SourceItem> l) {
        SourceItem b = null;
        if (l != null) for (SourceItem x : l) if (b == null || compareBest(x, b) > 0) b = x;
        return b;
    }
}
