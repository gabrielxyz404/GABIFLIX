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

if fails > 0 { print("\(fails) falhas"); exit(1) }
print("todos ok")
