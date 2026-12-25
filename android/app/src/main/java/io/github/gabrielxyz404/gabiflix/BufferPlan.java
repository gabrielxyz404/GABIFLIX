package io.github.gabrielxyz404.gabiflix;

import java.util.Locale;

/**
 * Quanto o Exo (Fire TV) pode juntar à frente do filme, decidido ao abrir cada fonte. Sem Android (testado na JVM).
 *
 * O armazenamento do Exo fica na memória Java (byte[]). Com 40 MB um 4K de ~76 Mbps tem só ~4 s à frente e trava à primeira falha da rede;
 * mas a Fire TV Stick 4K Max tem 1,6 GB e já mostrou «memória cheia». Por isso o teto SOBE só para 4K ou débito alto e só se houver folga:
 *
 *   - 1080p ou menos (ou débito baixo): 40 MB, como sempre;
 *   - 4K / débito alto (altura >= 2160 ou >= 40 Mbps): 96 MB se a folga for confortável (livre - limiar >= 300 MB), 64 MB se a folga for média
 *     (>= 150 MB), senão 40 MB;
 *   - poucaMemoria (lowMemory), aparelho com pouca RAM (isLowRamDevice ou < 1 GB), pedido recente do sistema (onTrimMemory >= RUNNING_LOW) ou
 *     pouca pilha Java livre: 40 MB.
 *
 * O Exo não deixa mudar o LoadControl a quente: a decisão vale para a fonte que abre (cada troca de fonte abre um leitor novo e decide outra vez).
 */
public final class BufferPlan {
    private BufferPlan() {}

    public static final int BASE_MB = 40, MID_MB = 64, HIGH_MB = 96;
    /** acima disto (bits por segundo) o vídeo conta como «débito alto» */
    public static final long HIGH_BPS = 40_000_000L;
    /** a folga (livre - limiar) a partir da qual se pode ir aos 96 MB, e aos 64 MB */
    public static final long COMFORT_MB = 300, MID_FREE_MB = 150;
    /** o teto de tempo à frente: 30 s como sempre, 50 s nos 4K com folga (o teto em bytes continua a mandar) */
    public static final int BASE_MAX_MS = 30_000, HIGH_MAX_MS = 50_000;
    /** sem saber a duração, um ficheiro deste tamanho (bytes) já é de débito alto (um filme de 2 h a 40 Mbps ~ 36 GB; remux 4K típicos 50-80 GB) */
    private static final long BIG_FILE = 30L * 1073741824L;

    public static final class Plan {
        public final int mb, maxBufferMs;
        public final String why;
        Plan(int mb, int maxBufferMs, String why) { this.mb = mb; this.maxBufferMs = maxBufferMs; this.why = why; }
        public int bytes() { return mb * 1024 * 1024; }
        /** a migalha: «buffer: 96 MB (4K, livre 820 MB)» */
        public String crumb() { return "buffer: " + mb + " MB (" + why + ")"; }
    }

    /** débito alto: a altura é 4K, ou o débito (tamanho x 8 / duração) chega a 40 Mbps, ou (sem duração) o ficheiro é enorme. height/size/duration 0 = não se sabe. */
    public static boolean high(int height, boolean claims4k, long sizeBytes, long durationMs) {
        if (height >= 2160 || claims4k) return true;
        if (sizeBytes > 0 && durationMs > 0) return sizeBytes * 8.0 / (durationMs / 1000.0) >= HIGH_BPS;
        return sizeBytes >= BIG_FILE;
    }

    /**
     * A decisão. availMb/thresholdMb/totalMb vêm do ActivityManager.MemoryInfo (availMem, threshold, totalMem), javaFreeMb = maxMemory - usado da
     * pilha Java; lowRam = ActivityManager.isLowRamDevice; pressure = o sistema pediu memória (RUNNING_LOW ou pior) há pouco.
     */
    public static Plan decide(boolean high, long availMb, long thresholdMb, long totalMb, long javaFreeMb, boolean lowMemory, boolean lowRam, boolean pressure) {
        long folga = availMb - thresholdMb;
        if (!high) return new Plan(BASE_MB, BASE_MAX_MS, "1080p ou menos");
        String f = String.format(Locale.ROOT, "4K, livre %d MB", availMb);
        if (lowMemory) return new Plan(BASE_MB, BASE_MAX_MS, f + ", pouca memória no sistema");
        if (pressure) return new Plan(BASE_MB, BASE_MAX_MS, f + ", o sistema pediu memória");
        if (lowRam || (totalMb > 0 && totalMb < 1000)) return new Plan(BASE_MB, BASE_MAX_MS, f + ", aparelho de pouca RAM");
        // o buffer é byte[] na pilha Java: nunca mais de um terço do que ainda cabe nela
        if (javaFreeMb > 0 && javaFreeMb / 3 < MID_MB) return new Plan(BASE_MB, BASE_MAX_MS, f + ", pilha Java apertada (" + javaFreeMb + " MB livres)");
        if (folga >= COMFORT_MB && (javaFreeMb <= 0 || javaFreeMb / 3 >= HIGH_MB)) return new Plan(HIGH_MB, HIGH_MAX_MS, f);
        if (folga >= MID_FREE_MB) return new Plan(MID_MB, 40_000, f + ", folga média");
        return new Plan(BASE_MB, BASE_MAX_MS, f + ", pouca folga");
    }

    /** só nos testes: força o teto (mb) mantendo o tempo máximo que a decisão tinha */
    public static Plan forced(int mb, Plan p) {
        return new Plan(mb, mb > BASE_MB ? HIGH_MAX_MS : BASE_MAX_MS, "forçado nos testes (a decisão era " + p.mb + " MB)");
    }

    /**
     * Telemóvel (libVLC): memória para ler à frente em fundo (:prefetch-buffer-size, KB). Tapa as falhas do servidor sem atrasar o arranque (medido no Mac: 3 paragens -> 0).
     * 64 MB (~19 s de um filme de 27 Mbps), 128 MB num 4K; com pouca RAM fica a origem do libVLC (0 = não mexer, 16 MB).
     */
    public static int vlcPrefetchKB(boolean high, long totalMb, boolean lowMemory, boolean pressure) {
        if (totalMb < 3500 || lowMemory || pressure) return 0;
        return high && totalMb >= 7000 ? 131_072 : 65_536;
    }

    /** o pré-buffer do libVLC no telemóvel num 4K (ms) */
    public static final int VLC_HIGH_CACHE_MS = 3000;   // medido no emulador: 8000 arrancava ~6 s mais tarde e parava mais; o telemóvel fica nos 3000 de sempre

    /**
     * Telemóvel (libVLC): num 4K com RAM de sobra (>= 4 GB; um telefone «de 4 GB» diz um pouco menos, por isso 3,5 GB) o :network-caching sobe para 8 s.
     * Custa arranque: o libVLC só começa a tocar depois de o encher (medido no Mac: 3 s -> primeiro quadro aos ~5 s; 8 s -> ~11 s).
     */
    public static int vlcNetCacheMs(boolean high, long totalMb, boolean lowMemory, boolean pressure, int baseMs) {
        return high && totalMb >= 3500 && !lowMemory && !pressure ? Math.max(baseMs, VLC_HIGH_CACHE_MS) : baseMs;
    }
}
