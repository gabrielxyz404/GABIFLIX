import Foundation

var bad = 0
func check(_ n: String, _ got: String, _ want: String) { print((got == want ? "ok    " : "FALHA ") + n + ": " + got + (got == want ? "" : " (esperava \(want))")); if got != want { bad += 1 } }
func show(_ names: [String], _ ui: String = "pt", _ f: [Int: String] = [:]) -> String {
    TrackNames.audio([(-1, "Disable")] + names.enumerated().map { ($0.offset + 1, $0.element) }, format: f, ui: ui)
        .map { $0.title + "=" + $0.items.map { "\($0.id):\($0.name)" + ($0.note.isEmpty ? "" : "/\($0.note)") }.joined(separator: ",") }.joined(separator: " ")
}
check("o filme da fotografia", show(["Dub, СинеЛаб СаундМикс - [Russian]", "А. Гаврилов - [Russian]", "Dub, LeDoyen - [Ukrainian]", "Dub, Cinema Tone Production - [Kazakh]", "Track 5 - [English]", "Commentary by Writers Alex Kurtzman - [English]"], "pt", [5: "5.1"]),
      "Inglês=5:Original/5.1,6:Comentários Russo=1:Dobrado,2:Versão 1 Ucraniano=3:Dobrado Cazaque=4:Dobrado")
check("uma só", show(["Track 1 - [English]"], "de"), "Englisch=1:Versão 1")
check("sem língua", show(["Track 1"]), "=1:Versão 1")
check("sem dobradas não adivinha", show(["Track 1 - [English]", "Track 2 - [German]"]), "Inglês=1:Versão 1 Alemão=2:Versão 1")
check("português de onde", show(["Dublado Brasil - [Portuguese]", "Dobrado Portugal - [Portuguese]"]), "Português (Brasil)=1:Dobrado Português (Portugal)=2:Dobrado")
let v = TrackNames.versions([("Português (do vídeo) 1 (SDH)", 1), ("Português 1", 2), ("Português 2", 3), ("Português (Brasil) 3", 4), ("Português do Brasil (tradução no aparelho)", 5), ("Português (do vídeo, sincronizável)", 6)], lang: "Português")
check("versões", v.map { $0.name }.joined(separator: ", "), "Do vídeo (SDH), Versão 1, Versão 2, Brasil, Tradução no aparelho, Do vídeo")
if bad > 0 { print("\(bad) falha(s)"); exit(1) }
print("TUDO OK")
