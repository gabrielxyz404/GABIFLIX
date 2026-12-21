import Foundation

/// Quanto o VLC do Mac lê à frente do filme. Lógica pura (testada em mac/tests/buffer; o Android tem a mesma ideia em BufferPlan.java).
/// O :network-caching fica nos 3000 ms de sempre: o VLC só começa a tocar depois de o encher (medido: 3 s -> primeiro quadro aos ~9 s, 8 s -> ~34 s,
/// 15 s -> ~55 s). Para ter mais à frente sem atrasar o arranque usa-se o :prefetch-buffer-size (leitura antecipada numa thread à parte; origem 16 MB):
/// 4K ou débito alto (altura >= 2160, a fonte diz 4K, ou tamanho x 8 / duração >= 40 Mbps) 128 MB (~15 s a 70 Mbps), o resto 64 MB.
enum BufferPlan {
    static let highBps = 40_000_000.0
    /// ficheiro enorme sem duração conhecida (um filme de 2 h a 40 Mbps ~ 36 GB): conta como débito alto
    static let bigFile: Int64 = 30 * 1_073_741_824
    static let cacheMs = 3000
    static let highPrefetchKB = 131072
    static let normalPrefetchKB = 65536

    static func isHigh(height: Int, claims4k: Bool, sizeBytes: Int64, durationMs: Int64) -> Bool {
        if height >= 2160 || claims4k { return true }
        if sizeBytes > 0 && durationMs > 0 { return Double(sizeBytes) * 8 / (Double(durationMs) / 1000) >= highBps }
        return sizeBytes >= bigFile
    }

    /// env = o valor de FP_NET_CACHE (só nos ensaios); fora deles é nil
    static func netCacheMs(env: String? = nil) -> Int {
        if let e = env, let v = Int(e), v >= 500 { return v }
        return cacheMs
    }

    /// env = o valor de FP_PREFETCH_KB (só nos ensaios); fora deles é nil
    static func prefetchKB(high: Bool, env: String? = nil) -> Int {
        if let e = env, let v = Int(e), v >= 4 { return v }
        return high ? highPrefetchKB : normalPrefetchKB
    }
}
