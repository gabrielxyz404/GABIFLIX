package io.github.gabrielxyz404.gabiflix;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * «Esta fonte está lenta»: lógica pura (sem player nem vistas), as MESMAS regras de mac/Sources/SlowSource.swift. Se mudar uma, mude a outra.
 */
final class SlowSource {
    private SlowSource() {}

    static final String TITLE = "Esta fonte está lenta", BTN_LIGHTER = "Trocar para uma mais leve", BTN_SAME_PREFIX = "Trocar para outra fonte ", BTN_PICKER = "Escolher outra fonte", BTN_KEEP = "Continuar";
    static final long SHOW_MS = 12_000;

    /** o filme ainda não abriu: aos 10 s procura outra fonte em segundo plano, aos 15 s mostra o aviso e aos 25 s troca sozinho, só por outra da MESMA resolução (nunca desce sem a pessoa mandar) */
    static final int START_WAIT = 0, START_SEARCH = 1, START_SHOW = 2, START_SWAP = 3;

    /** waitedMs = à espera do primeiro quadro (sem contar com a app escondida); asked = já se procurou; found = o que se achou (null = ainda não respondeu) */
    static int startStep(long waitedMs, boolean asked, Choice found, boolean shown) {
        if (!asked) return waitedMs >= 10_000 ? START_SEARCH : START_WAIT;
        if (found == null) return START_WAIT;
        if (waitedMs >= 25_000 && found.src != null && found.kind == Choice.SAME) return START_SWAP;
        return !shown && waitedMs >= 15_000 ? START_SHOW : START_WAIT;
    }

    /**
     * Conta as paragens por falta de dados a meio do filme e decide, uma vez, se vale a pena avisar. Chamado a cada ~0,5 s com «parado» (a carregar há
     * mais de ~1 s) e «ignorar» (arranque, logo a seguir a um salto do utilizador, pausa): o que acontece em «ignorar» nunca conta.
     * Avisa se na janela dos últimos 180 s houve ≥ 3 paragens ou ≥ 10 s parado no total.
     */
    static final class Detector {
        static final double WINDOW_S = 180, MIN_STALLED_S = 10;
        static final int MIN_STOPS = 3;
        private boolean warned;
        private int stopsTotal;
        private double stalledTotalS, last = -1, open = -1;
        private final List<double[]> stops = new ArrayList<>();

        /** agora em segundos (origem monótona qualquer); true UMA vez, no instante em que o aviso passa a justificar-se */
        boolean tick(double now, boolean stalled, boolean ignore) {
            double dt = last > 0 ? Math.max(0, Math.min(now - last, 2.0)) : 0;
            last = now;
            if (ignore) {
                if (open >= 0) { stops.add(new double[]{open, now}); open = -1; }
                return false;
            }
            if (stalled) {
                if (open < 0) { open = now; stopsTotal++; }
                stalledTotalS += dt;
            } else if (open >= 0) {
                stops.add(new double[]{open, now}); open = -1;
            }
            for (int i = stops.size() - 1; i >= 0; i--) if (stops.get(i)[1] < now - WINDOW_S) stops.remove(i);
            if (warned) return false;
            double from = now - WINDOW_S, secs = 0;
            int n = 0;
            for (double[] s : stops) { n++; secs += Math.max(0, s[1] - Math.max(s[0], from)); }
            if (open >= 0) { n++; secs += Math.max(0, now - Math.max(open, from)); }
            if (n >= MIN_STOPS || secs >= MIN_STALLED_S) { warned = true; return true; }
            return false;
        }

        boolean warned() { return warned; }
        int stopsTotal() { return stopsTotal; }
        int stalledTotalS() { return (int) stalledTotalS; }
    }

    /** ordem de preferência por altura: 1080p primeiro, nunca 720p se houver 1080p */
    static int heightRank(int h) {
        switch (h) {
            case 1080: return 5;
            case 1440: return 4;
            case 2160: return 3;
            case 720: return 2;
            case 0: return 1;
            default: return 0;
        }
    }

    /**
     * A fonte mais leve do mesmo título/episódio (cands vêm do mesmo videoId). null = nenhuma mais leve (o botão passa a «Escolher outra fonte»).
     * Mais leve = com tamanhos conhecidos dos dois lados, pelo menos 20 % menor; sem tamanho, de resolução menor. Entre as mais leves: 1080p primeiro,
     * o mesmo addon/serviço, e dentro disso a maior que ainda caiba em 60 % da atual (e ≥ 700 MB); se nenhuma, a mais pequena.
     */
    static EpisodeFlow.Src lighter(EpisodeFlow.Src cur, List<EpisodeFlow.Src> cands, Set<String> triedIds, Set<String> triedUrls) {
        int ch = EpisodeFlow.heightOf(cur);
        String curId = EpisodeFlow.identity(cur);
        long minIdeal = 700L * 1024 * 1024;
        EpisodeFlow.Src best = null;
        long[] bestKey = null;
        for (EpisodeFlow.Src c : cands) {
            if (c.url == null || c.url.isEmpty() || c.url.equals(cur.url) || triedUrls.contains(c.url)) continue;
            String id = EpisodeFlow.identity(c);
            if (id.equals(curId) || triedIds.contains(id)) continue;
            int h = EpisodeFlow.heightOf(c);
            boolean light = false;
            if (cur.size > 0 && c.size > 0) light = c.size * 10 <= cur.size * 8;
            else if (ch > 0 && h > 0) light = h < ch;
            if (!light) continue;
            boolean ideal = cur.size > 0 && c.size >= minIdeal && c.size * 10 <= cur.size * 6;
            long sizeKey = ideal ? c.size : (c.size > 0 ? -c.size : 0);
            long[] key = {heightRank(h), c.addon.equals(cur.addon) ? 1 : 0, ideal ? 1 : 0, sizeKey};
            if (best == null || less(bestKey, key)) { best = c; bestKey = key; }
        }
        return best;
    }

    /** o que o botão vai fazer: SAME = outra fonte da mesma resolução; LIGHTER = desce (mais leve); NONE = «Escolher outra fonte» */
    static final class Choice {
        static final int NONE = 0, SAME = 1, LIGHTER = 2;
        final EpisodeFlow.Src src;
        final int kind;
        Choice(EpisodeFlow.Src src, int kind) { this.src = src; this.kind = kind; }
    }

    /** «4K» / «1080p» (o texto do botão e do relatório) */
    static String resLabel(int h) { return h >= 2160 ? "4K" : h + "p"; }

    /** o texto do botão conforme o que vai acontecer; curHeight = altura da fonte atual */
    static String buttonText(Choice c, int curHeight) {
        if (c == null || c.src == null) return BTN_PICKER;
        return c.kind == Choice.SAME ? BTN_SAME_PREFIX + resLabel(curHeight) : BTN_LIGHTER;
    }

    /** o texto do relatório: «mesma resolucao 2160p» / «mais leve» / «página de fontes» */
    static String reportText(Choice c, int curHeight) {
        if (c == null || c.src == null) return "página de fontes";
        return c.kind == Choice.SAME ? "mesma resolucao " + curHeight + "p" : "mais leve";
    }

    /** «tamanho bom» por resolução (GB), como a página de fontes (tv/SourceItem.sizeFit e ui/js/fontes.js): 4K 15–40, 1080p 4–15, 720p 0,6–4 */
    private static double[] goodGb(int h) {
        if (h >= 1440) return new double[]{15, 40};
        if (h >= 1080) return new double[]{4, 15};
        if (h >= 720) return new double[]{0.6, 4};
        return new double[]{0, 1e9};
    }

    /**
     * Regra nova: primeiro OUTRA fonte da MESMA resolução (outra identidade, não tentada, outro link); entre elas: já em cache no debrid (a mesma marca
     * que SourceSwap.debridBonus lê: [RD+]/[TB+]/⚡/cached), outro ficheiro antes do mesmo ficheiro noutro serviço, outro addon antes do mesmo,
     * e por tamanho: mais leve que a atual dentro do «tamanho bom», depois qualquer menor, depois o resto. Só sem nenhuma assim, cai em {@link #lighter}
     * (resolução menor); sem nada, NONE («Escolher outra fonte»).
     */
    static Choice choose(EpisodeFlow.Src cur, List<EpisodeFlow.Src> cands, Set<String> triedIds, Set<String> triedUrls) {
        int ch = EpisodeFlow.heightOf(cur);
        String curId = EpisodeFlow.identity(cur);
        String curFile = cur.filename == null ? "" : cur.filename.trim().toLowerCase(Locale.ROOT);
        double[] good = goodGb(ch);
        EpisodeFlow.Src best = null;
        long[] bestKey = null;
        if (ch > 0) for (EpisodeFlow.Src c : cands) {
            if (c.url == null || c.url.isEmpty() || c.url.equals(cur.url) || triedUrls.contains(c.url)) continue;
            String id = EpisodeFlow.identity(c);
            if (id.equals(curId) || triedIds.contains(id)) continue;
            if (EpisodeFlow.heightOf(c) != ch) continue;
            boolean cached = SourceSwap.debridBonus(c) >= 60;
            boolean otherFile = !c.filename.trim().toLowerCase(Locale.ROOT).equals(curFile);
            boolean otherAddon = !c.addon.equals(cur.addon);
            double gb = c.size / 1073741824.0;
            boolean lighter = cur.size > 0 && c.size > 0 && c.size < cur.size;
            int tier = lighter && gb >= good[0] && gb <= good[1] ? 2 : lighter ? 1 : 0;
            long sizeKey = tier > 0 ? c.size : (c.size > 0 ? -c.size : Long.MIN_VALUE / 2);
            long[] key = {cached ? 1 : 0, otherFile ? 1 : 0, otherAddon ? 1 : 0, tier, sizeKey};
            if (best == null || less(bestKey, key)) { best = c; bestKey = key; }
        }
        if (best != null) return new Choice(best, Choice.SAME);
        EpisodeFlow.Src l = lighter(cur, cands, triedIds, triedUrls);
        return l != null ? new Choice(l, Choice.LIGHTER) : new Choice(null, Choice.NONE);
    }

    private static boolean less(long[] a, long[] b) {
        for (int i = 0; i < a.length; i++) if (a[i] != b[i]) return a[i] < b[i];
        return false;
    }

    // ---------- a linha «rede:» dos relatórios ----------

    private static String pt(double v) { return String.format(Locale.ROOT, "%.1f", v).replace('.', ','); }

    /** «58,3 GB» / «700 MB» / «?» */
    static String sizeText(long bytes) {
        if (bytes <= 0) return "?";
        double gb = bytes / 1073741824.0;
        if (gb >= 1) return pt(gb) + " GB";
        return Math.round(bytes / 1048576.0) + " MB";
    }

    /** débito médio do vídeo (Mbps) = tamanho × 8 / duração; 0 = não se sabe */
    static double videoMbps(long sizeBytes, long durationMs) {
        if (sizeBytes <= 0 || durationMs <= 0) return 0;
        return sizeBytes * 8.0 / (durationMs / 1000.0) / 1_000_000.0;
    }

    /** downloadMbps <= 0 = não se mediu. Só números e rótulos: nunca endereços. */
    static String redeLine(long sizeBytes, long durationMs, int width, int height, double downloadMbps, int stops, int stalledS) {
        double v = videoMbps(sizeBytes, durationMs);
        StringBuilder s = new StringBuilder("rede: ficheiro=").append(sizeText(sizeBytes)).append(" video=").append(width).append('x').append(height);
        s.append(" debito_video=").append(v > 0 ? Math.round(v) + " Mbps" : "?");
        s.append(" download=").append(downloadMbps > 0 ? Math.round(downloadMbps) + " Mbps" : "?");
        s.append(" paragens=").append(stops).append(" parado_s=").append(stalledS);
        if (v > 0 && downloadMbps > 0) s.append(downloadMbps < v * 1.1 ? " → a fonte é mais pesada do que a ligação" : " → a ligação chega para o vídeo");
        else if (stops > 0) s.append(" → sem dados para comparar a ligação com o vídeo");
        return s.toString();
    }

    /** os mesmos números em pares chave=valor sem espaços (para o resumo ARRANQUE/ANALISE) */
    static String redeFields(long sizeBytes, long durationMs, double downloadMbps) {
        double v = videoMbps(sizeBytes, durationMs);
        return "ficheiro=" + sizeText(sizeBytes).replace(" ", "") + " debito_video_mbps=" + (v > 0 ? String.valueOf(Math.round(v)) : "?")
                + " download_mbps=" + (downloadMbps > 0 ? String.valueOf(Math.round(downloadMbps)) : "?");
    }
}
