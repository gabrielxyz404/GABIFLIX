import Foundation

// Paridade com o Java: gera as MESMAS linhas que tools/versao-fonte/Vetores.java e compara com tools/versao-fonte/vectors.txt (argumento 1).
var out = ""
func v(_ name: String, _ r: Any) { out += "\(name)|\(r)\n" }
func csv<T>(_ a: [T]) -> String { a.map { "\($0)" }.joined(separator: ",") }

func ov(_ n: String, _ real: Int64, _ exp: Int64, _ ends: [Int64], _ fps: [Int], _ series: Bool, _ ok: Bool) {
    v("outra \(n) real=\(real) exp=\(exp) ends=\(csv(ends)) fps=\(csv(fps)) serie=\(series) ok=\(ok)", SourceVersion.otherVersion(real, exp, ends, fps, series: series, subOk: ok))
}

func put32(_ b: inout [UInt8], _ p: Int, _ x: Int64) { for i in 0..<4 { b[p + i] = UInt8(truncatingIfNeeded: x >> Int64(8 * (3 - i))) } }
func put64(_ b: inout [UInt8], _ p: Int, _ x: Int64) { for i in 0..<8 { b[p + i] = UInt8(truncatingIfNeeded: x >> Int64(8 * (7 - i))) } }

func mkv(_ durUnits: Double, _ scale: Int64, _ f64: Bool) -> [UInt8] {
    var o: [UInt8] = [0x1A, 0x45, 0xDF, 0xA3, 0x84, 0x42, 0x86, 0x81, 0x01]
    o.append(contentsOf: [0x18, 0x53, 0x80, 0x67, 0x01, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF] as [UInt8])
    var info: [UInt8] = [0x2A, 0xD7, 0xB1, 0x83]
    info.append(UInt8(truncatingIfNeeded: scale >> 16))
    info.append(UInt8(truncatingIfNeeded: scale >> 8))
    info.append(UInt8(truncatingIfNeeded: scale))
    info.append(0x44)
    info.append(0x89)
    if f64 {
        info.append(0x88)
        let bits = durUnits.bitPattern
        for i in stride(from: 7, through: 0, by: -1) { info.append(UInt8(truncatingIfNeeded: bits >> UInt64(8 * i))) }
    } else {
        info.append(0x84)
        let bits = Float(durUnits).bitPattern
        for i in stride(from: 3, through: 0, by: -1) { info.append(UInt8(truncatingIfNeeded: bits >> UInt32(8 * i))) }
    }
    o.append(contentsOf: [0x15, 0x49, 0xA9, 0x66] as [UInt8])
    o.append(UInt8(0x80 | info.count))
    o.append(contentsOf: info)
    return o
}

func mvhdBox(_ ts: Int64, _ dur: Int64, _ v1: Bool) -> [UInt8] {
    let body = v1 ? 4 + 8 + 8 + 4 + 8 : 4 + 4 + 4 + 4 + 4
    var b = [UInt8](repeating: 0, count: 8 + body)
    b[3] = UInt8(8 + body); b[4] = 0x6D; b[5] = 0x76; b[6] = 0x68; b[7] = 0x64
    var p = 8
    b[p] = v1 ? 1 : 0
    if v1 { p += 4 + 16; put32(&b, p, ts); p += 4; put64(&b, p, dur) } else { p += 4 + 8; put32(&b, p, ts); p += 4; put32(&b, p, dur) }
    return b
}

func mp4(_ moovFirst: Bool, _ ts: Int64, _ dur: Int64, _ v1: Bool) -> [UInt8] {
    var o: [UInt8] = [0, 0, 0, 16]
    o.append(contentsOf: Array("ftyp".utf8))
    o.append(contentsOf: Array("isom".utf8))
    o.append(contentsOf: [0, 0, 0, 0] as [UInt8])
    let mvhd = mvhdBox(ts, dur, v1)
    let moovSize = 8 + mvhd.count
    var moov: [UInt8] = [0, 0]
    moov.append(UInt8(moovSize >> 8))
    moov.append(UInt8(moovSize & 0xFF))
    moov.append(contentsOf: Array("moov".utf8))
    moov.append(contentsOf: mvhd)
    var mdat: [UInt8] = [0, 0, 0, 40]
    mdat.append(contentsOf: Array("mdat".utf8))
    if moovFirst { o.append(contentsOf: moov); o.append(contentsOf: mdat) } else { o.append(contentsOf: mdat) }
    return o
}

let ROCKY85: Int64 = 5_460_000, REAL: Int64 = 5_632_000
let ends: [Int64] = [4_988_800, 5_162_900, 5_384_000, 5_386_600, 5_229_100]
let fps: [Int] = [25000, 25000, 23976, 0, 30000]
ov("rocky-2021", REAL, ROCKY85, ends, fps, false, false)
ov("rocky-2021-sem-legendas", REAL, ROCKY85, [], [], false, false)
ov("rocky-1985", 5_440_000, ROCKY85, ends, fps, false, false)
ov("pal", SourceVersion.jround(Double(ROCKY85) * 23.976 / 25.0), ROCKY85, ends, fps, false, false)
ov("pal-24", SourceVersion.jround(Double(ROCKY85) * 24.0 / 25.0), ROCKY85, ends, fps, false, false)
ov("serie", REAL, ROCKY85, ends, fps, true, false)
ov("legenda-certa", REAL, ROCKY85, ends, fps, false, true)
ov("sem-runtime", REAL, 0, ends, fps, false, false)
ov("curto", 12 * 60_000, 20 * 60_000, [600_000], [0], false, false)
ov("extended-legendas-certas", 6_480_000, ROCKY85, [6_420_000], [23976], false, false)
ov("extended-legendas-1985", 6_480_000, ROCKY85, [4_988_800, 5_162_900, 5_384_000, 5_386_600], [25000, 25000, 23976, 0], false, false)
ov("catalogo-errado", 7_000_000, 6_000_000, [6_900_000], [23976], false, false)
ov("curto-demais", 4_800_000, ROCKY85, ends, fps, false, false)
ov("limiar-90s", ROCKY85 + 89_000, ROCKY85, [1], [0], false, false)
ov("limiar-fora", ROCKY85 + 172_000, ROCKY85, [1], [0], false, false)
ov("longo-1_5pc", 8_000_000 + 119_000, 8_000_000, [1], [0], false, false)
ov("longo-fora", 8_000_000 + 125_000, 8_000_000, [1], [0], false, false)
ov("mais-longo-4pc", SourceVersion.jround(Double(ROCKY85) * 25 / 23.976), ROCKY85, [1], [0], false, false)
v("tol 5632000", SourceVersion.tolMs(5_632_000))
v("tol 9000000", SourceVersion.tolMs(9_000_000))
v("fit 5632000 5384000 23976", SourceVersion.fit(5_632_000, 5_384_000, 23976))
v("fit 5460000 5384000 23976", SourceVersion.fit(5_460_000, 5_384_000, 23976))
v("fit 5237000 5384000 23976", SourceVersion.fit(5_237_000, 5_384_000, 23976))
v("fit 5614000 5384000 25000", SourceVersion.fit(5_614_000, 5_384_000, 25000))
v("fit 5460000 0 23976", SourceVersion.fit(5_460_000, 0, 23976))
v("fit 100000 50000 0", SourceVersion.fit(100_000, 50_000, 0))
v("fitExp 5632000 5460000", SourceVersion.fitExpected(5_632_000, 5_460_000))
v("fitExp 5460000 5460000", SourceVersion.fitExpected(5_460_000, 5_460_000))
v("fitExp 5460000 0", SourceVersion.fitExpected(5_460_000, 0))
let realRow: [Int64] = [REAL, 5_460_000, 0]
let m = SourceVersion.matrix(realRow, ends, fps, series: false)
for i in 0..<m.count { v("matriz linha \(i)", csv(m[i])) }
v("matriz serie", csv(SourceVersion.matrix([REAL], ends, fps, series: true)[0]))
v("preferir", SourceVersion.preferCompatible(m, realRow, ROCKY85, samePool: [true, true, true]))
v("preferir-outro-pool", SourceVersion.preferCompatible(m, realRow, ROCKY85, samePool: [true, false, true]))
v("preferir-primeira-serve", SourceVersion.preferCompatible(SourceVersion.matrix([5_460_000, REAL], ends, fps, series: false), [5_460_000, REAL], ROCKY85, samePool: [true, true]))
v("subs-compativeis 0", csv(SourceVersion.compatibleSubs(m[0])))
v("subs-compativeis 1", csv(SourceVersion.compatibleSubs(m[1])))
v("melhor-legenda 1", SourceVersion.bestSub(m[1], hash: [false, false, false, false, false]))
v("melhor-legenda 1 hash", SourceVersion.bestSub(m[1], hash: [false, false, true, false, false]))
v("melhor-legenda 0", SourceVersion.bestSub(m[0], hash: nil))
v("pos 600000 5632000 5460000", SourceVersion.mapPosition(600_000, 5_632_000, 5_460_000))
v("pos 600000 5632000 9000000", SourceVersion.mapPosition(600_000, 5_632_000, 9_000_000))
v("pos 0", SourceVersion.mapPosition(0, 5_632_000, 5_460_000))
v("txt recusa", SourceVersion.audioRefusedText("Sem confiança: o áudio não confirma esta legenda (pode ser de outra versão do filme). Tento de novo daqui a 45 s."))
v("txt recusa2", SourceVersion.audioRefusedText("Já conferida pelo áudio: sem confiança nesta legenda (pode ser de outra versão do filme). Se estiver fora, usa os botões."))
v("txt rede", SourceVersion.audioRefusedText("A rede não deu folga para conferir a legenda. Tento de novo daqui a pouco."))
v("txt cortes", SourceVersion.audioRefusedText("A legenda parece ter cortes em relação ao filme: não mexi. Usa o ajuste manual."))
v("txt certa", SourceVersion.audioAcceptedText("Legenda conferida pelo áudio: já estava certa."))
v("txt acertada", SourceVersion.audioAcceptedText("Legenda acertada pelo áudio antes (+1,2 s)."))
v("txt recusa-nao-certa", SourceVersion.audioAcceptedText("Sem confiança: o áudio não confirma esta legenda"))
let nomes: [[String]] = [
    ["Rocky.IV.Rocky.vs.Drago.2021.1080p.BluRay.x264-GRP.mkv", "Rocky IV"],
    ["Rocky.IV.1985.1080p.BluRay.x264-GRP.mkv", "Rocky IV"],
    ["Blade.Runner.Final.Cut.2007.2160p.UHD", "Blade Runner"],
    ["Blade.Runner.Final.Cut.2007.2160p.UHD", "Blade Runner: The Final Cut"],
    ["Aliens.Directors.Cut.1986.1080p", "Aliens"],
    ["Aliens.Director's.Cut.1986.1080p", "Aliens"],
    ["Batman.v.Superman.2016.Ultimate.Edition.1080p", "Batman v Superman: Dawn of Justice"],
    ["Heat.1995.Extended.1080p", "Heat"],
    ["Avatar.2009.Remastered.4K", "Avatar"],
    ["Avatar.2009.1080p.WEB-DL", "Avatar"],
    ["Jaws.1975.IMAX.1080p", "Jaws"],
    ["Pulp Fiction (1994) 1080p [Uncut]", "Pulp Fiction"],
]
for n in nomes { v("marca \(n[0]) / \(n[1])", "[\(SourceVersion.versionMark(n[0], n[1]))]") }
let k1 = mkv(5460000.0, 1_000_000, false), k2 = mkv(5632000.0, 1_000_000, true), k3 = mkv(5632000000.0, 1_000, true)
v("mkv f32", HeaderDuration.parse(k1, k1.count))
v("mkv f64 escala 1ms", HeaderDuration.parse(k2, k2.count))
v("mkv f64 escala 1us", HeaderDuration.parse(k3, k3.count))
v("mkv truncado", HeaderDuration.parse(k2, 20))
let a1 = mp4(true, 90000, 90000 * 5632, false), a2 = mp4(true, 1000, 5_460_000, true), a3 = mp4(false, 1000, 5_460_000, false)
v("mp4 moov-no-inicio", HeaderDuration.parse(a1, a1.count))
v("mp4 v1", HeaderDuration.parse(a2, a2.count))
v("mp4 moov-no-fim hint", HeaderDuration.mp4MoovOffset(a3, a3.count))
v("mp4 moov-no-fim parse", HeaderDuration.parse(a3, a3.count))
v("lixo", HeaderDuration.parse([UInt8](repeating: 0, count: 64), 64))

guard CommandLine.arguments.count > 1, let want = try? String(contentsOfFile: CommandLine.arguments[1], encoding: .utf8) else { print(out); exit(0) }
if want == out { print("vetores iguais: \(out.split(separator: "\n").count) linhas"); exit(0) }
let x = want.split(separator: "\n", omittingEmptySubsequences: false).map(String.init), y = out.split(separator: "\n", omittingEmptySubsequences: false).map(String.init)
for i in 0..<max(x.count, y.count) where i >= x.count || i >= y.count || x[i] != y[i] {
    FileHandle.standardError.write("esperado: \(i < x.count ? x[i] : "-")\n obtido: \(i < y.count ? y[i] : "-")\n".data(using: .utf8)!)
}
exit(1)
