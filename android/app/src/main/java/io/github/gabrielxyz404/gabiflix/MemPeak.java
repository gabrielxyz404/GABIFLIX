package io.github.gabrielxyz404.gabiflix;

/**
 * O pico de memória do processo durante o filme (PSS máximo amostrado), para os relatórios ARRANQUE/REPORTE mostrarem se houve «memória cheia».
 * A parte pura (guardar o máximo e escrever o texto) não precisa de Android e é testada na JVM; a leitura do PSS é feita por quem chama.
 */
public final class MemPeak {
    private long maxPssMb = -1, maxNativeMb = -1, samples = 0, atMs = -1;

    /** uma amostra (PSS e memória nativa em MB); atMs = o ponto do filme em ms (ou -1) */
    public synchronized void add(long pssMb, long nativeMb, long atMs) {
        if (pssMb < 0) return;
        samples++;
        if (pssMb > maxPssMb) { maxPssMb = pssMb; this.atMs = atMs; }
        if (nativeMb > maxNativeMb) maxNativeMb = nativeMb;
    }

    public synchronized long maxPssMb() { return maxPssMb; }
    public synchronized long samples() { return samples; }

    /** «pico_pss=412 MB pico_nativo=233 MB (amostras=9)»; sem amostras: «pico_pss=? (sem amostras)» */
    public synchronized String text() {
        if (samples == 0) return "pico_pss=? (sem amostras)";
        return "pico_pss=" + maxPssMb + " MB pico_nativo=" + maxNativeMb + " MB (amostras=" + samples + ")";
    }
}
