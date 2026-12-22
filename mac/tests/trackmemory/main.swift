import Foundation

var fails = 0
func check<T: Equatable>(_ what: String, _ got: T, _ want: T) {
    if got == want { print("ok    \(what): \(got)") } else { print("FALHA \(what): obtido \(got), esperado \(want)"); fails += 1 }
}
let jaEn = ["Track 1 - [Japanese]", "Track 2 - [English]"]

check("chave: língua", TrackMemory.audioKey("Track 2 - [Japanese]"), "l:ja")
check("chave: língua (outro formato)", TrackMemory.audioKey("Japanese - AC3 5.1"), "l:ja")
check("chave: português", TrackMemory.audioKey("Português (Brasil)"), "l:pt")
check("chave: nome", TrackMemory.audioKey("Track 3 - [Comentário do diretor]"), "n:comentário do diretor")
check("chave: nil", TrackMemory.audioKey(nil), nil as String?)
check("chave: vazio", TrackMemory.audioKey("   "), nil as String?)

check("episódio novo, outra ordem", TrackMemory.decideAudio(seriesKey: "l:ja", globalKey: nil, names: ["Track 1 - [English]", "Track 2 - [Japanese]"], cur: 0), 1)
check("já está na faixa certa", TrackMemory.decideAudio(seriesKey: "l:en", globalKey: nil, names: ["English commentary", "English"], cur: 1), 1)
check("língua inexistente fica automático", TrackMemory.decideAudio(seriesKey: "l:ja", globalKey: "l:en", names: ["Track 1 - [English]", "Track 2 - [Portuguese]"], cur: 0), nil as Int?)
check("global sem memória da série", TrackMemory.decideAudio(seriesKey: nil, globalKey: "l:en", names: jaEn, cur: 0), 1)
check("série manda sobre a global", TrackMemory.decideAudio(seriesKey: "l:ja", globalKey: "l:en", names: jaEn, cur: 1), 0)
check("global inexistente", TrackMemory.decideAudio(seriesKey: nil, globalKey: "l:fr", names: jaEn, cur: 0), nil as Int?)
check("nada lembrado", TrackMemory.decideAudio(seriesKey: nil, globalKey: nil, names: jaEn, cur: 0), nil as Int?)

check("tipo: desativado", TrackMemory.subKind("Desativado"), "off")
check("tipo: inglês do vídeo", TrackMemory.subKind("Inglês (do vídeo) (SDH)"), "en")
check("tipo: inglês", TrackMemory.subKind("Inglês"), "en")
check("tipo: traduzida", TrackMemory.subKind("Legenda traduzida"), "tr")
check("tipo: PT tradução", TrackMemory.subKind("PT (tradução no aparelho)"), "tr")
check("tipo: PT-BR tradução", TrackMemory.subKind("Português do Brasil (tradução no aparelho)"), "tr")
check("tipo: português", TrackMemory.subKind("Português 2"), "pt")
check("tipo: português do vídeo", TrackMemory.subKind("Português (do vídeo) 1 (PT-BR)"), "pt")
check("tipo: outra língua", TrackMemory.subKind("Japanese"), nil as String?)

let menu = ["Desativado", "Português 1", "Português (do vídeo)", "Inglês", "Legenda traduzida"]
check("repor: off", TrackMemory.pickSub(kind: "off", labels: menu), 0)
check("repor: en", TrackMemory.pickSub(kind: "en", labels: menu), 3)
check("repor: tr", TrackMemory.pickSub(kind: "tr", labels: menu), 4)
check("repor: pt é automático", TrackMemory.pickSub(kind: "pt", labels: menu), nil as Int?)
check("repor: en inexistente", TrackMemory.pickSub(kind: "en", labels: ["Desativado", "Português 1"]), nil as Int?)
check("repor: nil", TrackMemory.pickSub(kind: nil, labels: menu), nil as Int?)

// ---------- língua das legendas (pt | de) ----------
var mem: [String: String] = [:]
func lembrar(_ videoId: String, _ lang: String) { mem[TrackMemory.subLangKey(EpisodeFlow.seriesId(of: videoId))] = lang }
func lembrado(_ videoId: String) -> String? { mem[TrackMemory.subLangKey(EpisodeFlow.seriesId(of: videoId))] }
lembrar("tt0944947:1:1", "de")
check("língua: o episódio seguinte herda", TrackMemory.decideSubLang(remembered: lembrado("tt0944947:1:2"), audioKey: nil), "de")
check("língua: outra temporada da mesma série", TrackMemory.decideSubLang(remembered: lembrado("tt0944947:2:7"), audioKey: "l:pt"), "de")
check("língua: outra série sem memória", TrackMemory.decideSubLang(remembered: lembrado("tt9999999:1:1"), audioKey: nil), "pt")
check("língua: filme novo sem memória = pt", TrackMemory.decideSubLang(remembered: lembrado("tt1375666"), audioKey: nil), "pt")
check("língua: filme novo com áudio inglês = pt", TrackMemory.decideSubLang(remembered: lembrado("tt1375666"), audioKey: "l:en"), "pt")
lembrar("tt1375666", "de")
check("língua: filme com memória", TrackMemory.decideSubLang(remembered: lembrado("tt1375666"), audioKey: nil), "de")
check("língua: áudio alemão sem memória = de", TrackMemory.decideSubLang(remembered: nil, audioKey: TrackMemory.audioKey("Track 2 - [Deutsch]")), "de")
check("língua: áudio German sem memória = de", TrackMemory.decideSubLang(remembered: nil, audioKey: TrackMemory.audioKey("German - AC3 5.1")), "de")
check("língua: áudio inglês sem memória = pt", TrackMemory.decideSubLang(remembered: nil, audioKey: TrackMemory.audioKey("English")), "pt")
check("língua: a memória ganha ao áudio (pt)", TrackMemory.decideSubLang(remembered: "pt", audioKey: "l:de"), "pt")
check("língua: lixo guardado = nada lembrado", TrackMemory.decideSubLang(remembered: "xx", audioKey: nil), "pt")
check("língua: rótulo alemão não vira tipo", TrackMemory.subKind("Deutsch 1"), nil as String?)

// ---------- perfis ----------
check("perfil: escolha do título ganha", TrackMemory.decideSubLang(remembered: "pt", profileLang: "de", audioKey: "l:de"), "pt")
check("perfil: sem escolha vale o perfil", TrackMemory.decideSubLang(remembered: nil, profileLang: "de", audioKey: nil), "de")
check("perfil: ganha ao áudio alemão", TrackMemory.decideSubLang(remembered: nil, profileLang: "pt", audioKey: "l:de"), "pt")
check("perfil vazio: áudio alemão como antes", TrackMemory.decideSubLang(remembered: nil, profileLang: "", audioKey: "l:de"), "de")
check("perfil vazio: pt", TrackMemory.decideSubLang(remembered: nil, profileLang: "", audioKey: "l:en"), "pt")
for l in ["en", "es", "fr", "it"] { check("perfil: \(l)", TrackMemory.decideSubLang(remembered: nil, profileLang: l, audioKey: nil), l) }
check("chave sem perfil = a antiga", TrackMemory.scoped("", TrackMemory.subLangKey("tt1")), "slang:tt1")
check("chave por perfil", TrackMemory.scoped("a1", TrackMemory.subLangKey("tt1")), "p:a1|slang:tt1")
check("id curto", TrackMemory.shortProfile("abcdef012345"), "abcdef")
check("sem perfil", TrackMemory.shortProfile(""), "-")
let tres = ["Track 1 - [Japanese]", "Track 2 - [English]", "Track 3 - [German]"]
check("áudio: perfil antes da global", TrackMemory.decideAudio(seriesKey: nil, profileLang: "en", globalKey: "l:de", names: tres, cur: 0), 1)
check("áudio: série antes do perfil", TrackMemory.decideAudio(seriesKey: "l:de", profileLang: "en", globalKey: nil, names: tres, cur: 0), 2)
check("áudio: série inexistente cai no perfil", TrackMemory.decideAudio(seriesKey: "l:fr", profileLang: "en", globalKey: nil, names: tres, cur: 0), 1)
check("áudio: perfil inexistente cai na global", TrackMemory.decideAudio(seriesKey: nil, profileLang: "fr", globalKey: "l:de", names: tres, cur: 0), 2)
check("áudio: sem perfil como antes", TrackMemory.decideAudio(seriesKey: "l:fr", profileLang: "", globalKey: "l:de", names: tres, cur: 0), nil as Int?)
check("menu: perfil pt", TrackMemory.langChoices(profileLang: "pt", current: "pt"), ["pt", "de"])
check("menu: perfil en", TrackMemory.langChoices(profileLang: "en", current: "en"), ["pt", "en"])
check("menu: perfil en com «de» lembrado", TrackMemory.langChoices(profileLang: "en", current: "de"), ["pt", "en", "de"])

if fails > 0 { print("\(fails) falhas"); exit(1) }
print("todos ok")
