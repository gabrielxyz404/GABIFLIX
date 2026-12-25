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
check("4K usa 3000 ms (8000 atrasava o arranque)", BufferPlan.netCacheMs(high: true), 3000)
check("o resto fica nos 3000 ms", BufferPlan.netCacheMs(high: false), 3000)
check("lê 128 MB à frente no 4K", BufferPlan.prefetchKB(high: true), 131_072)
check("lê 64 MB à frente no resto", BufferPlan.prefetchKB(high: false), 65_536)
check("FP_NET_CACHE manda nos ensaios", BufferPlan.netCacheMs(high: true, env: "3000"), 3000)
check("FP_NET_CACHE inválido é ignorado", BufferPlan.netCacheMs(high: false, env: "abc"), 3000)
if fails > 0 { print("falhas: \(fails)"); exit(1) }
print("tudo ok")
