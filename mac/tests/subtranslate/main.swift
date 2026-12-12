import Foundation

var fails = 0
func check(_ c: Bool, _ m: String) { if !c { print("FALHOU: \(m)"); fails += 1 } }

let srt = "1\n00:00:01,000 --> 00:00:03,000\nHello there.\n\n2\n00:00:04,000 --> 00:00:06,500\n<i>I am not sure</i>\n\n3\n00:00:07,000 --> 00:00:09,000\n- Where are you going?\n- Home.\n\n4\n00:00:10,000 --> 00:00:12,000\n♪ ♪\n\n5\n00:01:10,000 --> 00:01:12,000\n{\\an8}Last line here\n"

final class Seen { var l: [String] = []; var calls = 0 }

func run() async {
    var es = SubTranslate.parse(srt)
    check(es.count == 5, "parse: 5 falas, deu \(es.count)")
    check(es[0].plain == "Hello there.", "plain 0")
    check(es[1].italic && es[1].plain == "I am not sure", "itálico")
    check(es[2].plain == "- Where are you going?\n- Home.", "diálogo")
    check(es[3].music, "música")
    check(es[4].plain == "Last line here" && es[4].startMs == 70_000, "tags ass + tempo")

    let seen = Seen()
    let fake: ([String]) async throws -> [String] = { s in seen.calls += 1; seen.l += s; return s.map { "PT:" + $0.uppercased() } }
    let st = await SubTranslate.translate(es, startMs: 0, batch: 2, budgetMs: 0, stop: { false }, engine: fake)
    check(st.translated == 4 && st.skippedMusic == 1, "traduzidas 4, música 1; deu \(st.translated)/\(st.skippedMusic)")
    let out = SubTranslate.toSrt(es)
    let back = SubTranslate.parse(out)
    check(back.count == es.count, "mesmo número de falas")
    for i in 0..<min(back.count, es.count) { check(back[i].startMs == es[i].startMs && back[i].endMs == es[i].endMs, "tempos iguais \(i)") }
    check(out.contains("<i>PT:I AM NOT SURE</i>"), "itálico reposto")
    check(out.contains("♪ ♪"), "música intocada")
    check(!out.contains("{\\an8}"), "sem tags ass")

    // posição de retoma: a última fala primeiro
    es = SubTranslate.parse(srt)
    let seen2 = Seen()
    _ = await SubTranslate.translate(es, startMs: 65_000, batch: 1, budgetMs: 0, stop: { false }, engine: { s in seen2.l += s; return s })
    check(seen2.l.first == "Last line here" && seen2.l.count > 1 && seen2.l[1] == "Hello there.", "retoma: \(seen2.l)")

    // parcial: para antes do 3.º lote
    es = SubTranslate.parse(srt)
    var n = 0
    let st3 = await SubTranslate.translate(es, startMs: 0, batch: 1, budgetMs: 0, stop: { n += 1; return n > 2 }, engine: fake)
    check(st3.stopped && st3.translated == 2, "parcial: \(st3.translated)")
    check(SubTranslate.toSrt(es).contains("PT:HELLO THERE.") && !SubTranslate.toSrt(es).contains("LAST LINE"), "parcial só com as traduzidas")

    // três falhas seguidas param
    es = SubTranslate.parse(srt)
    let st4 = await SubTranslate.translate(es, startMs: 0, batch: 1, budgetMs: 0, stop: { false }, engine: { _ in throw NSError(domain: "x", code: 1) })
    check(st4.translated == 0 && st4.failedBatches == 3 && st4.stopped, "3 falhas")

    check(!SubTranslate.enabled, "desligado por omissão")
    check(SubTranslate.decide(hasAnyPt: false, allPtRejected: false, anyEn: true, enMatchesThisVersion: false, enabled: true) == .noPt, "regra (a)")
    check(SubTranslate.decide(hasAnyPt: true, allPtRejected: true, anyEn: true, enMatchesThisVersion: true, enabled: true) == .noPtMatches, "regra (b)")
    check(SubTranslate.decide(hasAnyPt: true, allPtRejected: true, anyEn: true, enMatchesThisVersion: false, enabled: true) == .none, "(b) sem EN que bata")
    check(SubTranslate.decide(hasAnyPt: true, allPtRejected: false, anyEn: true, enMatchesThisVersion: true, enabled: true) == .none, "há PT utilizável")
    check(SubTranslate.decide(hasAnyPt: false, allPtRejected: false, anyEn: true, enMatchesThisVersion: true, enabled: false) == .none, "desligado")

    // legenda de domínio público do repositório (se existir)
    let fx = FileManager.default.currentDirectoryPath + "/../tools/legendas-traducao/fixtures/alice-pd.en.srt"
    if let d = FileManager.default.contents(atPath: fx), let s = String(data: d, encoding: .utf8) {
        let ae = SubTranslate.parse(s)
        check(ae.count >= 100, "fixture >= 100 falas, deu \(ae.count)")
        let sa = await SubTranslate.translate(ae, startMs: 0, batch: 25, budgetMs: 0, stop: { false }, engine: fake)
        check(sa.translated == ae.count && SubTranslate.parse(SubTranslate.toSrt(ae)).count == ae.count, "fixture ida e volta")
    }

    #if canImport(Translation)
    if #available(macOS 15.0, *) {
        let pt = await AppleTranslate.supportedPortuguese()
        print("APPLE idiomas pt suportados: \(pt)")
        print("APPLE en->pt-BR: \(await AppleTranslate.status(target: "pt-BR"))")
        print("APPLE en->pt-PT: \(await AppleTranslate.status(target: "pt-PT"))")
        print("APPLE en->pt: \(await AppleTranslate.status(target: "pt"))")
    } else { print("APPLE: macOS < 15") }
    #else
    print("APPLE: sem o framework Translation neste SDK")
    #endif

    print(fails == 0 ? "OK" : "FALHAS: \(fails)")
    exit(fails == 0 ? 0 : 1)
}

Task { await run() }
RunLoop.main.run()
