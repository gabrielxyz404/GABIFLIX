import Foundation

/// Quanto o VLC do Mac enche de rede (:network-caching, em ms). Lógica pura (testada em mac/tests/buffer; o Android tem a mesma ideia em BufferPlan.java).
/// O Mac tem memória de sobra: 4K ou débito alto (altura >= 2160, a fonte diz 4K, ou tamanho x 8 / duração >= 40 Mbps) usa o valor «alto»,
/// o resto o valor «normal». Os valores estão em `highMs` / `normalMs` e foram escolhidos medindo o arranque (ver o relatório da mudança).
enum BufferPlan {
    static let highBps = 40_000_000.0
    /// ficheiro enorme sem duração conhecida (um filme de 2 h a 40 Mbps ~ 36 GB): conta como débito alto
    static let bigFile: Int64 = 30 * 1_073_741_824
    static var highMs = 15000
    static var normalMs = 8000
    /// o valor de sempre, só para o ensaio de comparação (FP_NET_CACHE=3000)
    static let oldMs = 3000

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
