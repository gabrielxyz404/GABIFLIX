import Foundation

// Paridade com o Java: gera as MESMAS linhas que tools/legenda-pre/Vetores.java e compara com tools/legenda-pre/vectors.txt (argumento 1).
var out = ""
func v(_ name: String, _ r: Any) { out += "\(name)|\(r)\n" }
func f4(_ d: Double) -> String { String(format: "%.4f", d) }
func csv(_ a: [Int]) -> String { a.map { "\($0)" }.joined(separator: ",") }
func csv(_ a: [Int64]) -> String { a.map { "\($0)" }.joined(separator: ",") }
func csv(_ a: [Double]) -> String { a.map { f4($0) }.joined(separator: ",") }
func csv(_ a: [Bool]) -> String { a.map { $0 ? "1" : "0" }.joined(separator: ",") }
func jr(_ x: Double) -> Int64 { Int64((x + 0.5).rounded(.down)) }

func ord(_ n: String, _ hash: [Bool], _ sim: [Double], _ fps: [Int], _ vr: [Int], _ hint: Int, _ max: Int) {
    v("ordem \(n) hash=\(csv(hash)) sim=\(csv(sim)) fps=\(csv(fps)) var=\(csv(vr)) hint=\(hint) max=\(max)", csv(SubtitlePre.order(hash, sim, fps, vr, hint, max)))
}
func sp(_ n: String, _ real: Int64, _ end: Int64, _ fps: Int, _ hint: Int) { v("prova \(n) real=\(real) end=\(end) fps=\(fps) hint=\(hint)", f4(SubtitlePre.scaleProof(real, end, fps, hint))) }

for s in ["Filme.2020.1080p.BluRay.x264-GRP.mkv", "Show.S01E01.720p.HDTV.x264-LOL.mkv", "Filme.2019.WEB-DL.1080p.mkv", "Filme.PAL.DVDRip.avi", "Filme 25fps.mkv", "Filme.2020.1080p.WEBRip.HDTV.mkv", "Filme.REMUX.2160p.mkv", "filme.mkv", ""] { v("dica \(s)", SubtitlePre.fileFpsHint(s)) }
v("dica nulo", SubtitlePre.fileFpsHint(nil))
for l in ["por", "pob", "pt-br", "pt-pt", "pt", "ptb", "", "POR"] { v("variante \(l)", SubtitlePre.variantOfLang(l)) }
for c in [[23976, 24000], [24000, 23976], [25000, 23976], [25000, 25000], [0, 25000]] { v("mesmofps \(c[0]) \(c[1])", c[0] == c[1] || (c[0] == 23976 && c[1] == 24000) || (c[0] == 24000 && c[1] == 23976)) }
for h in [true, false] { for s in [0.0, 0.59, 0.6, 0.9] { for f in [0, 23976, 25000] { for hint in [0, 23976, 25000] { v("nivel hash=\(h) sim=\(f4(s)) fps=\(f) hint=\(hint)", SubtitlePre.tier(h, s, f, hint)) } } } }

ord("sem-dados", [false, false, false], [0, 0, 0], [0, 0, 0], [1, 1, 1], 0, 5)
ord("hash-ultimo", [false, false, true, false], [0.2, 0.3, 0, 0.9], [25000, 23976, 0, 23976], [1, 1, 1, 1], 23976, 5)
ord("release-antes-de-fps", [false, false, false, false], [0.1, 0.7, 0.2, 0.65], [23976, 25000, 23976, 23976], [1, 1, 1, 1], 23976, 5)
ord("fps-incompativel-vai-ao-fim", [false, false, false], [0.1, 0.1, 0.1], [25000, 23976, 0], [1, 1, 1], 23976, 5)
ord("ptpt-antes-de-ptbr", [false, false, false, false], [0, 0, 0, 0], [0, 0, 0, 0], [1, 0, 1, 0], 0, 5)
ord("hash-ptbr-antes-de-ptpt", [true, false, true], [0, 0, 0], [0, 0, 0], [1, 0, 0], 0, 5)
ord("corta-em-5", [false, false, false, false, false, false, false, true, false], [0, 0, 0, 0, 0, 0, 0, 0, 0.8], [Int](repeating: 0, count: 9), [Int](repeating: 1, count: 9), 0, 5)
ord("corta-em-10", [false, false, false, false, false, false, false, true, false], [0, 0, 0, 0, 0, 0, 0, 0, 0.8], [Int](repeating: 0, count: 9), [Int](repeating: 1, count: 9), 0, 10)
ord("24-e-23976-sao-iguais", [false, false], [0, 0], [25000, 24000], [1, 1], 23976, 5)
ord("vazio", [], [], [], [], 0, 5)
// diversidade de fps (Rocky IV)
ord("diversidade-fps", [false, false, false, false, false, false, false], [0, 0, 0, 0, 0, 0, 0], [25000, 25000, 25000, 25000, 25000, 23976, 23980], [1, 1, 1, 1, 1, 1, 1], 25000, 5)
ord("diversidade-fps-hash-nao-sai", [true, true, true, true, true, false], [0, 0, 0, 0, 0, 0], [25000, 25000, 25000, 25000, 25000, 23976], [1, 1, 1, 1, 1, 1], 25000, 5)
ord("diversidade-fps-ja-presente", [false, false, false, false, false, false], [0, 0, 0, 0, 0, 0], [25000, 23976, 25000, 25000, 25000, 25000], [1, 1, 1, 1, 1, 1], 0, 5)
ord("rocky-5-legendas-do-dono", [false, false, false, false], [0, 0, 0.7, 0], [25000, 23980, 23976, 23976], [0, 1, 1, 1], 0, 5)
// o nível do fim: a escala só como último recurso (Rocky IV: ficheiro de 5490 s)
let rockyEnds: [[Int64]] = [[4988_800, 25000], [4988_600, 23980], [5200_100, 23976], [5771_100, 23976], [5490_000 - 60_000, 23976], [5490_000 - 60_000, 25000], [4988_800, 0]]
for r in rockyEnds {
    v("fimnivel real=5490000 end=\(r[0]) fps=\(r[1])", SubtitlePre.endTier(5490_000, r[0], Int(r[1])))
}
v("fimnivel curto", SubtitlePre.endTier(5 * 60_000, 4 * 60_000, 23976))
for t in -1...4 { v("fimajuste tier=\(t)", f4(SubtitlePre.tierAdj(t)) + "," + f4(SubtitlePre.refBonus(t))) }

let film: Int64 = 100 * 60_000
sp("25-em-23976", jr(Double(film) * 25.0 / 23.976) - 60_000, film - 60_000, 25000, 0)
sp("25-em-23976-dica", jr(Double(film) * 25.0 / 23.976) - 60_000, film - 60_000, 25000, 23976)
sp("25-em-23976-dica-25-contradiz", jr(Double(film) * 25.0 / 23.976) - 60_000, film - 60_000, 25000, 25000)
sp("23976-em-25", jr(Double(film) * 23.976 / 25.0) - 60_000, film - 60_000, 23976, 0)
sp("25-em-24", jr(Double(film) * 25.0 / 24.0) - 60_000, film - 60_000, 25000, 0)
sp("24-em-25", jr(Double(film) * 24.0 / 25.0) - 60_000, film - 60_000, 24000, 0)
sp("ja-bate", film + 60_000, film - 60_000 + 120_000, 25000, 0)
sp("fps-desconhecido", jr(Double(film) * 25.0 / 23.976) - 60_000, film - 60_000, 0, 0)
sp("fps-estranho", jr(Double(film) * 25.0 / 23.976) - 60_000, film - 60_000, 30000, 0)
sp("outra-versao", jr(Double(film) * 1.12), film - 60_000, 25000, 0)
sp("curto", 5 * 60_000, 4 * 60_000, 25000, 0)
sp("23976-e-24-iguais", film + 60_000, film - 60_000, 24000, 0)
sp("sem-fim", film, 0, 25000, 0)
for e in [film - 200_000, film - 60_000, film, film + 80_000, film + 100_000] { v("fim-bate real=\(film) end=\(e)", SubtitlePre.endsAt(film, e)) }
v("fim-bate curto", SubtitlePre.endsAt(5 * 60_000, 4 * 60_000))
for fit in [-1, 0, 1] { v("ajuste fit=\(fit)", f4(SubtitlePre.scoreAdj(fit))) }
for h in [true, false] { for fit in [-1, 0, 1] { v("hash-primeiro hash=\(h) fit=\(fit)", SubtitlePre.hashFirst(h, fit)) } }
v("melhor 1", SubtitlePre.bestIndex(film, [film - 60_000, jr(Double(film - 60_000) / 1.0427)], [23976, 25000], [false, false]))
v("melhor hash", SubtitlePre.bestIndex(film, [film - 60_000, film - 70_000], [23976, 23976], [false, true]))
v("melhor nenhuma", SubtitlePre.bestIndex(film, [film / 2, film / 3], [23976, 23976], [false, false]))
v("durfit bate", SubtitlePre.durFit(film, film - 60_000, 23976))
v("durfit nao", SubtitlePre.durFit(film, film / 2, 23976))
v("durfit curto", SubtitlePre.durFit(5 * 60_000, 4 * 60_000, 23976))

let ends: [Int64] = [4988_800, 5162_900, 5384_000, 5386_600]
let fps = [25000, 25000, 23976, 0]
v("preversao rocky real=5632000", SubtitlePre.preVersionWorth(5632_000, ends, fps, anyHash: false, series: false))
v("preversao rocky hash", SubtitlePre.preVersionWorth(5632_000, ends, fps, anyHash: true, series: false))
v("preversao rocky serie", SubtitlePre.preVersionWorth(5632_000, ends, fps, anyHash: false, series: true))
v("preversao uma-legenda", SubtitlePre.preVersionWorth(5632_000, [4988_800], [25000], anyHash: false, series: false))
v("preversao compativel", SubtitlePre.preVersionWorth(5440_000, ends, fps, anyHash: false, series: false))
v("preversao sem-legendas", SubtitlePre.preVersionWorth(5632_000, [], [], anyHash: false, series: false))
for f in [-1, 0, 1] { v("alvo fit=\(f)", SubtitlePre.swapTargetOk(f)) }

let d: Int64 = 100 * 60_000
for f in [0.0, 0.2, 0.449, 0.45, 0.5, 0.55, 0.551, 0.9] { v("meio f=\(f4(f)) dur=\(d)", SubtitlePre.midDue(jr(f * Double(d)), d, done: false)) }
v("meio feito", SubtitlePre.midDue(jr(0.5 * Double(d)), d, done: true))
v("meio curto", SubtitlePre.midDue(10 * 60_000, 20 * 60_000 - 1, done: false))
v("meio 20min", SubtitlePre.midDue(10 * 60_000, 20 * 60_000, done: false))
v("meio pos0", SubtitlePre.midDue(0, d, done: false))
v("meio 2a janela 50%", SubtitlePre.midSecondWindow(jr(0.5 * Double(d)), d))
v("meio 2a janela 59%", SubtitlePre.midSecondWindow(jr(0.59 * Double(d)), d))
v("meio aplica", SubtitlePre.midApply(change: true, windows: 2, jumpMs: 4000, hasGap: true))
v("meio aplica 1 janela", SubtitlePre.midApply(change: true, windows: 1, jumpMs: 4000, hasGap: true))
v("meio aplica sem pausa", SubtitlePre.midApply(change: true, windows: 2, jumpMs: 4000, hasGap: false))
v("meio aplica salto grande", SubtitlePre.midApply(change: true, windows: 2, jumpMs: 121_000, hasGap: true))
v("meio aplica negativo", SubtitlePre.midApply(change: true, windows: 2, jumpMs: -30_000, hasGap: true))
v("meio aplica sem change", SubtitlePre.midApply(change: false, windows: 2, jumpMs: 4000, hasGap: true))
v("constantes", "\(SubtitlePre.maxPt),\(SubtitlePre.preWaitMs),\(SubtitlePre.preSwapMaxPosMs),\(SubtitlePre.midMaxWindows)")

// primeiro fotograma: o contentor (família de fps) desempata a escala contra o "genérico longo"; a escala provada pelo consenso manda
for f in [0, 19200, 23976, 23980, 24000, 25000, 29970, 30000, 47952, 50000, 59940, 60000] { v("familia fps=\(f)", HeaderInfo.fpsClassOf(f)) }
for ctr in [0, 24, 25] { for pr in [0.0, 1.0, 25.0 / 23.976] { for fp in [0, 23976, 25000] {
    v("tier5 real=\(film) end=\(film - 290_000) fps=\(fp) ctr=\(ctr) prova=\(f4(pr))", SubtitlePre.endTier(film, film - 290_000, fp, ctr, pr))
} } }
for ctr in [0, 24, 25] { for fp in [23976, 25000] { for e in [film - 290_000, film - 60_000, film - 20_000] {
    v("prova5 real=\(film) end=\(e) fps=\(fp) ctr=\(ctr)", f4(SubtitlePre.scaleProof(film, e, fp, 0, ctr)))
} } }
v("prova5 rocky-25", f4(SubtitlePre.scaleProof(5490_000, 4991_000, 25000, 0, 24)) + "," + f4(SubtitlePre.scaleProof(5490_000, 4991_000, 25000, 0, 0)))
v("tier5 rocky-pob", "\(SubtitlePre.endTier(5490_000, 5202_000, 23976, 24, 0)),\(SubtitlePre.endTier(5490_000, 5202_000, 23976, 0, 0)),\(SubtitlePre.endTier(5490_000, 5202_000, 25000, 24, 0)),\(SubtitlePre.endTier(5490_000, 5202_000, 25000, 0, 0))")

guard CommandLine.arguments.count > 1, let want = try? String(contentsOfFile: CommandLine.arguments[1], encoding: .utf8) else { print(out); exit(0) }
if want == out { print("vetores iguais: \(out.split(separator: "\n").count) linhas"); exit(0) }
let x = want.split(separator: "\n", omittingEmptySubsequences: false).map(String.init), y = out.split(separator: "\n", omittingEmptySubsequences: false).map(String.init)
for i in 0..<max(x.count, y.count) where i >= x.count || i >= y.count || x[i] != y[i] {
    FileHandle.standardError.write("esperado: \(i < x.count ? x[i] : "-")\n obtido: \(i < y.count ? y[i] : "-")\n".data(using: .utf8)!)
}
exit(1)
