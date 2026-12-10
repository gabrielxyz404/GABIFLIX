import Foundation

// Lê os ficheiros gerados com ffmpeg (tools/container-info/mk-media.sh) como a app e confere com o ffprobe (esperado.txt). Uso: containerinfo DIR
let dir = CommandLine.arguments.count > 1 ? CommandLine.arguments[1] : "."
var bad = 0
let esp = (try? String(contentsOfFile: dir + "/esperado.txt", encoding: .utf8)) ?? ""
for ln in esp.split(separator: "\n") {
    let p = ln.split(separator: "|").map(String.init)
    guard p.count == 3, let data = FileManager.default.contents(atPath: dir + "/" + p[0]) else { print("FALHA sem ficheiro \(ln)"); bad += 1; continue }
    let all = [UInt8](data)
    let head = Array(all.prefix(HeaderDuration.headBytes))
    var h = HeaderInfo.parse(head, head.count)
    if h.fpsMilli == 0 && h.durationMs == 0 {
        let off = HeaderDuration.mp4MoovOffset(head, head.count)
        if off > 0 && Int(off) < all.count {
            let t = Array(all[Int(off)..<min(all.count, Int(off) + HeaderDuration.moovBytes)])
            h.merge(HeaderInfo.parse(t, t.count))
        }
    }
    let ok = abs(h.fpsMilli - Int(p[1])!) <= 2 && h.embeddedSubs == Int(p[2])! && h.durationMs > 3000 && h.durationMs < 7000
    print((ok ? "OK    " : "FALHA ") + p[0] + " fps=\(h.fpsMilli) fam=\(h.fpsClass) legendas=\(h.embeddedSubs) [\(h.subLangs)] dur=\(h.durationMs / 1000)s")
    if !ok { bad += 1 }
}
for (f, c) in [(23976, 24), (24000, 24), (29970, 24), (30000, 24), (59940, 24), (25000, 25), (50000, 25), (19200, 0), (0, 0)] where HeaderInfo.fpsClassOf(f) != c { print("FALHA família \(f)"); bad += 1 }
for n in [0, 5, 40, 200] { _ = HeaderInfo.parse([UInt8](repeating: 0, count: n), n) }
print(bad == 0 ? "TUDO OK" : "FALHAS=\(bad)")
exit(bad == 0 ? 0 : 1)
