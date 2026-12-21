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

    static final String TITLE = "Esta fonte está lenta", BTN_LIGHTER = "Trocar para uma mais leve", BTN_PICKER = "Escolher outra fonte", BTN_KEEP = "Continuar";
    static final long SHOW_MS = 12_000;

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
