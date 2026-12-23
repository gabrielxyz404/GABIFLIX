import Foundation

var bad = 0
let len: Int64 = 45 * 60_000
func s(_ r: (Int64, Int64)?) -> String { return r.map { "\($0.0)-\($0.1)" } ?? "-" }
func check(_ name: String, _ n: [String]?, _ st: [Int64]?, _ want: String, length: Int64 = len, audio: (Int64, Int64)? = nil) {
    let m = SkipMarks.of(names: n, starts: st, length: length, audioIntro: audio), got = s(m.recap) + " " + s(m.intro)
    if got != want { bad += 1 }
    print(got == want ? "OK   " : "FALHA", name, got)
}
check("resumo e abertura", ["Recap", "Intro", "Part 1"], [0, 60_000, 130_000], "0-60000 60000-130000")
check("a cena do meio não se salta", ["Previously on Lost", "Prologue", "Opening Credits", "A"], [0, 60_000, 200_000, 260_000], "0-60000 200000-260000")
check("o capítulo manda no som", ["A", "OP", "B"], [0, 30_000, 90_000], "- 30000-90000", audio: (31_000, 88_000))
check("sem capítulo vale o som", ["Chapter 1", "Chapter 2"], [0, 300_000], "- 31000-88000", audio: (31_000, 88_000))
check("prólogo longo", ["Intro", "B"], [0, 400_000], "- -")
check("nomes parecidos", ["Introducing Joe", "Operation", "The Recapture", "Z"], [0, 60_000, 120_000, 180_000], "- -")
check("sem fim conhecido", ["Intro"], [0], "- -")
check("sem capítulos", nil, nil, "- -")
exit(bad == 0 ? 0 : 1)
