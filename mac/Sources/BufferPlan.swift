import Foundation

/// Quanto o VLC do Mac enche antes e à frente do filme (:network-caching, ms). Lógica pura (testada em mac/tests/buffer; o Android tem a mesma ideia em BufferPlan.java).
/// 4K ou débito alto (altura >= 2160, a fonte diz 4K, ou tamanho x 8 / duração >= 40 Mbps) 8000 ms; o resto os 3000 ms de sempre.
/// Medido no CI (mac-buffer-teste.yml): o VLC só começa a tocar depois de encher este buffer (3000 -> primeiro quadro aos ~5 s; 8000 -> ~11 s; 15000 -> muito mais),
/// por isso não se sobe mais. O :prefetch-buffer-size foi medido e não mudou as paragens (só gastava ~110 MB), por isso não se usa.
enum BufferPlan {
    static let highBps = 40_000_000.0
    /// ficheiro enorme sem duração conhecida (um filme de 2 h a 40 Mbps ~ 36 GB): conta como débito alto
    static let bigFile: Int64 = 30 * 1_073_741_824
    static let normalMs = 3000
    static let highMs = 3000   // medido: 8000 atrasava o arranque do 4K ~6 s para pouco ganho; fica igual ao resto (a ajuda no 4K lento é trocar de fonte)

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
