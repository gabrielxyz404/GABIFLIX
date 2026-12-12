package io.github.gabrielxyz404.gabiflix;

import java.util.Locale;

/**
 * Custo estimado do teste de legendas (dados e tempo), em Java puro (provado na JVM). Os números por título vêm do desenho do teste (Completo: fase leve + 3 janelas de
 * 90 s da fonte do player, cerca de 0,3 GB, mais cerca de 0,4 GB se o motor antigo (só para comparar; desligado por omissão) estiver ligado, 0,7 GB no total; Poupança: fase leve em todos + amostra com 3 janelas da fonte 1080p mais leve, cerca de 0,18 GB).
 * O TEMPO é só uma ordem de grandeza: usa velocidades típicas (Wi-Fi 40 Mbps, 5G 25 Mbps) e um custo fixo por título; depende da ligação, e o ecrã de progresso
 * troca esta estimativa pela real (média dos títulos já acabados) logo a seguir ao 1.º título.
 */
final class SubTestEstimate {
    private SubTestEstimate() {}

    static final double LIGHT_GB = 0.0003, COMPLETE_AUDIO_GB = 0.3, OLD_ENGINE_GB = 0.4, SAVER_AUDIO_GB = 0.18;
    /** MB/s úteis (megabits típicos / 8) */
    static final double WIFI_MBPS = 40, MOBILE_MBPS = 25;
    /** segundos fixos por título além da transferência: fase leve (pesquisas, moviehash, legenda) e análise do áudio (arranque, descodificação, ajuste) */
    static final double LIGHT_SECS = 6, AUDIO_SECS = 25;
    /** o Android 15 pára os serviços "dataSync" ao fim de 6 h seguidas */
    static final long LONG_RUN_MS = 5L * 3600_000 + 30 * 60_000;

    static final class Cost {
        double gb;
        long ms;
        /** o limite de dados é mais baixo do que a estimativa (pára o teste antes) */
        boolean overLimit;
        /** tempo acima de 5 h 30 */
        boolean longRun;
    }

    /** titles = quantos títulos; sampleN = amostra de áudio da Poupança (limitada aos títulos); net = NET_WIFI ou NET_MOBILE; limitBytes < 0 = sem limite */
    static Cost of(int mode, int titles, int sampleN, int net, long limitBytes) {
        return of(mode, titles, sampleN, net, limitBytes, SubTestEngine.RUN_OLD_ENGINE);
    }

    /** oldEngine: conta o passo "motor antigo" (só no Completo; a Poupança nunca o corre) */
    static Cost of(int mode, int titles, int sampleN, int net, long limitBytes, boolean oldEngine) {
        Cost c = new Cost();
        double mbps = net == SubTestEngine.NET_MOBILE ? MOBILE_MBPS : WIFI_MBPS;
        double bytesPerSec = mbps * 1_000_000 / 8.0;
        int audio = mode == SubTestEngine.MODE_COMPLETE ? titles : Math.min(sampleN, titles);
        double audioGb = mode == SubTestEngine.MODE_COMPLETE ? COMPLETE_AUDIO_GB + (oldEngine ? OLD_ENGINE_GB : 0) : SAVER_AUDIO_GB;
        c.gb = titles * LIGHT_GB + audio * audioGb;
        double secs = titles * LIGHT_SECS + audio * AUDIO_SECS + c.gb * SubTestEngine.GB / bytesPerSec;
        c.ms = Math.round(secs * 1000);
        c.overLimit = limitBytes >= 0 && c.gb * SubTestEngine.GB > limitBytes;
        c.longRun = c.ms > LONG_RUN_MS;
        return c;
    }

    static String gbText(double gb) {
        return (gb >= 10 ? String.valueOf(Math.round(gb)) : String.format(Locale.ROOT, "%.1f", gb).replace('.', ',')) + " GB";
    }

    /** "45 min", "2 h 40 min" (arredondado a 5 min) */
    static String timeText(long ms) {
        long min = Math.max(1, Math.round(ms / 60000.0 / 5.0) * 5);
        if (min < 60) return min + " min";
        return (min / 60) + " h" + (min % 60 == 0 ? "" : " " + String.format(Locale.ROOT, "%02d", min % 60) + " min");
    }

    /** a linha de estimativa do ecrã inicial */
    static String line(Cost c, int net, long limitBytes) {
        StringBuilder b = new StringBuilder("Estimativa: cerca de ").append(gbText(c.gb)).append(" e ").append(timeText(c.ms))
                .append(net == SubTestEngine.NET_MOBILE ? " em 5G/dados móveis" : " em Wi-Fi").append('.');
        if (c.overLimit) b.append(" O limite de dados (").append(SubTestReport.limitName(limitBytes)).append(") pára o teste antes, com os resultados do que já fez.");
        return b.toString();
    }

    /** aviso de custo em dados móveis: claro, mas só informa (não impede nada); null em Wi-Fi */
    static String mobileWarning(Cost c, int net) {
        if (net != SubTestEngine.NET_MOBILE) return null;
        StringBuilder b = new StringBuilder("Atenção: em dados móveis isto gasta cerca de ").append(gbText(c.gb)).append(" do seu plano. ");
        b.append("Pode cancelar quando quiser (ficam os resultados até lá) ou escolher um limite de dados mais baixo.");
        if (c.longRun) b.append(" Vai demorar muitas horas: no Android 15 ou mais recente o sistema pode parar o teste ao fim de 6 h seguidas, e ficam os resultados até lá.");
        return b.toString();
    }

    // ------------------------------------------------------------------------------------------------------------------ modo verdade
    /** MB por segundo de áudio lido (o libVLC lê o ficheiro entrelaçado: vídeo + áudio): o medido nas janelas do produto, ~0,3 GB por 270 s */
    static final double TRUTH_MB_PER_SEC = 1.1;
    /** segundos fixos por janela (abrir e saltar no ficheiro, VAD) e por título (o oráculo e a escolha da fonte) no modo verdade */
    static final double TRUTH_WIN_SECS = 8, TRUTH_TITLE_SECS = 25;

    /** GB só da leitura do modo verdade (wins janelas de winSec segundos) num título */
    static double truthGbPerTitle(int wins, int winSec) { return wins * (double) winSec * TRUTH_MB_PER_SEC / 1024.0; }

    /** custo do modo verdade: por título, a fase leve + o áudio do produto (0,3 GB) + as janelas da verdade; ~1 a 2 GB por título com 30-40 janelas de 20-30 s */
    static Cost ofTruth(int titles, int wins, int winSec, int net, long limitBytes) {
        Cost c = new Cost();
        double mbps = net == SubTestEngine.NET_MOBILE ? MOBILE_MBPS : WIFI_MBPS;
        double bytesPerSec = mbps * 1_000_000 / 8.0;
        double perTitle = LIGHT_GB + COMPLETE_AUDIO_GB + truthGbPerTitle(wins, winSec);
        c.gb = titles * perTitle;
        double secs = titles * (LIGHT_SECS + AUDIO_SECS + TRUTH_TITLE_SECS + wins * TRUTH_WIN_SECS) + c.gb * SubTestEngine.GB / bytesPerSec;
        c.ms = Math.round(secs * 1000);
        c.overLimit = limitBytes >= 0 && c.gb * SubTestEngine.GB > limitBytes;
        c.longRun = c.ms > LONG_RUN_MS;
        return c;
    }

    /** a linha do ecrã inicial no modo verdade: GB por título e total, tempo; sempre com o conselho do Wi-Fi */
    static String truthLine(int titles, int wins, int winSec, int net, long limitBytes) {
        Cost c = ofTruth(titles, wins, winSec, net, limitBytes);
        double per = c.gb / Math.max(1, titles);
        StringBuilder b = new StringBuilder("Modo verdade: cerca de ").append(gbText(per)).append(" por título (").append(wins).append(" janelas de ").append(winSec).append(" s além do teste normal), ")
                .append(titles).append(" títulos = cerca de ").append(gbText(c.gb)).append(" e ").append(timeText(c.ms)).append(net == SubTestEngine.NET_MOBILE ? " em 5G/dados móveis." : " em Wi-Fi.");
        if (c.overLimit) b.append(" O limite de dados (").append(SubTestReport.limitName(limitBytes)).append(") pára o teste antes, com os resultados do que já fez.");
        return b.toString();
    }

    /** aviso do modo verdade: usar Wi-Fi (sempre, em letras claras); em dados móveis, o custo no plano */
    static String truthWarning(int titles, int wins, int winSec, int net) {
        Cost c = ofTruth(titles, wins, winSec, net, -1);
        if (net == SubTestEngine.NET_MOBILE)
            return "ATENÇÃO: o modo verdade lê muito áudio (cerca de " + gbText(c.gb / Math.max(1, titles)) + " por título, " + gbText(c.gb) + " no total). Em dados móveis isto gasta o seu plano: use Wi-Fi. Pode cancelar quando quiser (ficam os resultados até lá).";
        return "Use Wi-Fi: o modo verdade lê cerca de " + gbText(c.gb / Math.max(1, titles)) + " por título (" + gbText(c.gb) + " no total). Pode cancelar ou pausar quando quiser.";
    }

    /** modo verdade a arrancar com dados móveis permitidos: texto da confirmação explícita (o custo vai em GB, para ninguém gastar o plano sem querer) */
    static String mobileConfirm(int titles, int wins, int winSec) {
        Cost c = ofTruth(titles, wins, winSec, SubTestEngine.NET_MOBILE, -1);
        return "O modo verdade vai gastar cerca de " + gbText(c.gb) + " em dados móveis (" + titles + (titles == 1 ? " título" : " títulos") + ", cerca de " + gbText(c.gb / Math.max(1, titles))
                + " cada) se não estiver em Wi-Fi. Continuar?";
    }
}
