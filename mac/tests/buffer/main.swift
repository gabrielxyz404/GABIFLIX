import Foundation

var fails = 0
func check<T: Equatable>(_ what: String, _ got: T, _ want: T) {
    if got == want { print("ok    \(what): \(got)") } else { print("FALHA \(what): obtido \(got), esperado \(want)"); fails += 1 }
}
let gb: Int64 = 1_073_741_824
check("1080p de 8 GB em 2 h: não é alto", BufferPlan.isHigh(height: 1080, claims4k: false, sizeBytes: 8 * gb, durationMs: 7_200_000), false)
check("altura 2160: alto", BufferPlan.isHigh(height: 2160, claims4k: false, sizeBytes: 0, durationMs: 0), true)
check("a fonte diz 4K: alto", BufferPlan.isHigh(height: 0, claims4k: true, sizeBytes: 0, durationMs: 0), true)
check("58 GB em 2 h 13: alto", BufferPlan.isHigh(height: 1080, claims4k: false, sizeBytes: 58 * gb, durationMs: 8_000_000), true)
check("5 GB em 10 min (68 Mbps): alto", BufferPlan.isHigh(height: 0, claims4k: false, sizeBytes: 5 * gb, durationMs: 600_000), true)
check("sem duração, 6 GB: não é alto", BufferPlan.isHigh(height: 0, claims4k: false, sizeBytes: 6 * gb, durationMs: 0), false)
check("sem duração, 45 GB: alto", BufferPlan.isHigh(height: 0, claims4k: false, sizeBytes: 45 * gb, durationMs: 0), true)
check("o network-caching fica nos 3000 (não atrasa o arranque)", BufferPlan.netCacheMs(), 3000)
check("FP_NET_CACHE manda nos ensaios", BufferPlan.netCacheMs(env: "8000"), 8000)
check("FP_NET_CACHE inválido é ignorado", BufferPlan.netCacheMs(env: "abc"), 3000)
check("alto lê 128 MB à frente", BufferPlan.prefetchKB(high: true), 131072)
check("normal lê 64 MB à frente", BufferPlan.prefetchKB(high: false), 65536)
check("FP_PREFETCH_KB manda nos ensaios", BufferPlan.prefetchKB(high: true, env: "16384"), 16384)
if fails > 0 { print("falhas: \(fails)"); exit(1) }
print("tudo ok")
