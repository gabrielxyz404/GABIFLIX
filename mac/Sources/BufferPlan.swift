import Foundation

/// Quanto o VLC do Mac enche antes e à frente do filme (:network-caching, ms). Lógica pura (testada em mac/tests/buffer; o Android tem a mesma ideia em BufferPlan.java).
/// 4K ou débito alto (altura >= 2160, a fonte diz 4K, ou tamanho x 8 / duração >= 40 Mbps) só muda a leitura à frente; hoje os dois usam 1500 ms.
/// Medido no CI (mac-buffer-teste.yml): o VLC só começa a tocar depois de encher este buffer (3000 -> primeiro quadro aos ~5 s; 8000 -> ~11 s; 15000 -> muito mais),
/// por isso não se sobe mais. O que tapa as falhas do servidor é o :prefetch-buffer-size (lê à frente em fundo, sem atrasar o arranque; a origem são 16 MB, ~5 s de um 4K):
/// medido com um filme de 27 Mbps e um servidor que para 9 s a cada 40 s (mac-buffer-teste.yml).
enum BufferPlan {
    static let highBps = 40_000_000.0
    /// ficheiro enorme sem duração conhecida (um filme de 2 h a 40 Mbps ~ 36 GB): conta como débito alto
    static let bigFile: Int64 = 30 * 1_073_741_824
    static let normalMs = 1500   // com a leitura à frente bastam 1500: medido, o filme começa ~0,8 s mais cedo e as falhas de 9 s do servidor continuam tapadas
    static let highMs = 1500   // medido: 8000 atrasava o arranque do 4K ~6 s para pouco ganho; fica igual ao resto (a ajuda no 4K lento é trocar de fonte)

    /// memória para ler à frente: ~19 s de um filme de 27 Mbps com 64 MB; o 4K e o débito alto levam o dobro
    static func prefetchKB(high: Bool, env: String? = nil) -> Int {
        if let e = env, let v = Int(e), v >= 4 { return v }
        return high ? 131_072 : 65_536
    }

    static func isHigh(height: Int, claims4k: Bool, sizeBytes: Int64, durationMs: Int64) -> Bool {
        if height >= 2160 || claims4k { return true }
        if sizeBytes > 0 && durationMs > 0 { return Double(sizeBytes) * 8 / (Double(durationMs) / 1000) >= highBps }
        return sizeBytes >= bigFile
    }

    /// env = o valor de FP_NET_CACHE (só nos ensaios); fora deles é nil
    static func netCacheMs(high: Bool, env: String? = nil) -> Int {
        if let e = env, let v = Int(e), v >= 500 { return v }
        return high ? highMs : normalMs
    }
}
