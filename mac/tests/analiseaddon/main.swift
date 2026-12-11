// Teste do bloco de addons do relatório ANALISE. A chave abaixo é FALSA (a mesma dos testes da conta no Android): nunca pode aparecer no texto.
import Foundation

var fails = 0
func check(_ ok: Bool, _ msg: String) { if !ok { fails += 1; print("FALHOU: \(msg)") } }

let chave = "SEGREDOCHAVE0123456789"
// addons da conta com a chave no endereço; um deles com nome que parece uma palavra-chave do sanitizador (torbox) e outro com o endereço como nome
_ = SubtitleAddons.accountAddons([(name: "TorBox Subs", base: "https://subs.example/\(chave)/manifest"),
                                  (name: "Outro", base: "https://outro.example/\(chave)x/a")])

func found(_ url: String, _ lang: String, _ hash: Bool, _ origin: String, _ rel: String) -> SubtitleSync.Found {
    let f = SubtitleSync.Found(url, hash, lang); f.origin = origin; f.rel = rel; return f
}
let pt = [found("https://subs.example/\(chave)/1.srt", "por", true, "TorBox Subs", "Filme.2020.1080p.WEB-DL.x264-GRUPO.srt Filme.2020.1080p.WEB-DL.x264-GRUPO WEB-DL"),
          found("https://dl.example/2.srt", "pob", false, "OpenSubtitles", "Filme 2020 BluRay"),
          found("https://subs.example/\(chave)/3.srt", "pt", false, "https://subs.example/\(chave)", "Release \(chave) 3.srt"),
          found("https://x.example/4.srt", "pt-br", false, "site", "")]
let note = "addons de legendas: OpenSubtitles=1 PT/10 (120 ms), TorBox Subs=2 PT/4 (850 ms), Outro=0 PT/0 (tempo esgotado), Lento=0 PT/0 (sem resposta) -> 4 PT"
let erro = "erro em https://subs.example/\(chave)/subtitles/movie/tt1.json e chave \(chave)"

let sec = AnalysisAddons.section(pt: pt, note: note, total: 14)
let text = AnalysisReport.buildText(origin: "botao_sincronizar", result: "sincronizada", reason: "ok | \(erro)", scale: 1.0427, offsetMs: -1200, z: 7.3,
                                    subSource: AnalysisAddons.sourceLabel(origin: "TorBox Subs"), fpsHint: "25/23.976",
                                    url: URL(string: "http://127.0.0.1:11470/stream/abc")!, durationMs: 5400000, attempt: 1, engineBody: "corpo \(erro)", addonInfo: sec)
print(text)

// 1) a chave e o endereço dos addons da conta não aparecem
check(!text.contains(chave), "a chave apareceu no relatório")
check(!text.contains("subs.example") && !text.contains("outro.example"), "o endereço de um addon da conta apareceu")
check(!AnalysisAddons.section(pt: pt, note: note + " " + erro, total: 14).contains(chave), "a chave apareceu na secção (nota com erro)")
check(!AnalysisAddons.sourceLabel(origin: "https://subs.example/\(chave)").contains(chave), "a chave apareceu na origem")
// 2) o conteúdo novo
check(text.contains("legenda=externa addon=TorBox Subs fps_dica=25/23.976"), "linha legenda= sem addon")
check(text.contains("pt_disponiveis=4"), "falta pt_disponiveis")
check(text.contains("addon=OpenSubtitles idioma=pt-br hash=não rel=Filme 2020 BluRay"), "candidata sem addon/idioma/hash/release")
check(text.contains("addon=TorBox Subs idioma=pt hash=sim rel=Filme.2020.1080p.WEB-DL.x264-GRUPO"), "candidata do hash")
check(text.contains("addon=site idioma=pt-br hash=não rel=-"), "candidata do site")
check(text.contains("TorBox Subs deu 2 PT/4 (850 ms)") && text.contains("OpenSubtitles deu 1 PT/10 (120 ms)"), "nota por addon sem PT/tempo")
check(text.contains("Outro deu 0 PT/0 (tempo esgotado)") && text.contains("Lento deu 0 PT/0 (sem resposta)"), "nota sem timeouts/erros")
check(text.contains("-> 4 PT"), "nota sem o total")
// 3) release encurtada (máx. 60) e sem extensão
let longa = AnalysisAddons.shortRel(String(repeating: "Abcdefghij.", count: 20) + ".srt")
check(longa.count <= 60 && longa.hasSuffix("..."), "release não encurtada (\(longa.count))")
check(!AnalysisAddons.shortRel("X.Release.srt").lowercased().contains(".srt"), "extensão ficou")
// 4) sem nota (um só addon): resumo com o que há
check(AnalysisAddons.section(pt: [pt[1]], note: "", total: 7).contains("OpenSubtitles deu 1 PT/7"), "resumo de um só addon")
// 5) sem origem: continua "externa"
check(AnalysisAddons.sourceLabel(origin: "") == "externa", "sem origem")
// 6) idempotente
check(AnalysisReport.clean(text) == text, "não idempotente")

if fails > 0 { print("\(fails) falhas"); exit(1) }
print("analiseaddon: tudo ok")
