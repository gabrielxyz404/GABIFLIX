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

    check(SubTranslate.enabled, "ligado por omissão (a definição manda)")
    check(SubTranslate.label == "PT-BR (tradução no aparelho)", "rótulo diz pt-BR")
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

    // fonte da inglesa: embutida > hash > consenso
    check(SubTranslate.pickSource(embeddedEn: true, hashEn: true, consensusEn: true) == .embedded, "fonte: embutida primeiro")
    check(SubTranslate.pickSource(embeddedEn: false, hashEn: true, consensusEn: true) == .hash, "fonte: hash")
    check(SubTranslate.pickSource(embeddedEn: false, hashEn: false, consensusEn: true) == .consensus, "fonte: consenso")
    check(SubTranslate.pickSource(embeddedEn: false, hashEn: false, consensusEn: false) == nil, "fonte: nenhuma")

    // consenso por tempos
    let a1: [Int64] = (0..<100).map { Int64($0) * 4000 }
    let b1: [Int64] = a1.map { $0 + 800 }
    var c1: [Int64] = []
    for i in 0..<100 { c1.append(Int64(i) * 4000 + (i % 2 == 0 ? 30_000 : 60_000)) }
    check(TradutorRegras.agree(a1, b1), "consenso: mesma versão")
    check(!TradutorRegras.agree(a1, c1), "consenso: outra versão")
    check(!TradutorRegras.agree(a1, nil), "consenso: sem dados")

    // validação: português + os mesmos tempos
    func mk(_ n: Int, _ off: Int64, _ txt: String) -> String {
        var parts: [String] = []
        for i in 0..<n {
            let a: Int64 = off + Int64(i) * 4000
            let b: Int64 = a + 2500
            parts.append("\(i + 1)\n\(SubTranslate.fmt(a)) --> \(SubTranslate.fmt(b))\n\(txt) \(i)\n")
        }
        return parts.joined(separator: "\n")
    }
    let enS = mk(60, 1000, "I am going home now"), ptOk = mk(60, 1000, "Eu não sei o que você quer fazer com isso, mas também está tudo bem porque foi muito bom")
    check(TradutorRegras.validate(enS, ptOk) == nil, "validação: português com os mesmos tempos: \(TradutorRegras.validate(enS, ptOk) ?? "")")
    check(TradutorRegras.validate(enS, mk(60, 1500, "Eu não sei o que você quer fazer com isso, mas também está tudo bem porque foi muito bom")) != nil, "validação: tempos deslocados")
    check(TradutorRegras.validate(enS, mk(60, 1000, "I do not know what you want to do with that, but it is fine")) != nil, "validação: ainda inglês")
    check(TradutorRegras.settingOn(nil) && TradutorRegras.settingOn(true) && !TradutorRegras.settingOn(false), "definição ligada por omissão")

    // a fixture inteira com um motor falso em português: sai português e com os mesmos tempos (a prova com o tradutor da Apple a sério só é possível num Mac com o idioma instalado)
    if let d = FileManager.default.contents(atPath: fx), let s = String(data: d, encoding: .utf8) {
        let ae = SubTranslate.parse(s)
        let ptFake: ([String]) async throws -> [String] = { src in src.map { _ in "Eu não sei o que você quer fazer com isso, mas também está tudo bem porque foi muito bom" } }
        _ = await SubTranslate.translate(ae, startMs: 0, batch: 25, budgetMs: 0, stop: { false }, engine: ptFake)
        let ptSrt = SubTranslate.toSrt(ae)
        check(TradutorRegras.validate(s, ptSrt) == nil, "fixture: português e mesmos tempos: \(TradutorRegras.validate(s, ptSrt) ?? "")")
        check(SubTranslate.sameTimes(SubTranslate.parse(s), SubTranslate.parse(ptSrt)), "fixture: sameTimes")
    }

    // cache: uma vez por (título, ficheiro, inglesa, motor)
    let cdir = FileManager.default.temporaryDirectory.appendingPathComponent("tr-cache-\(UInt32.random(in: 0..<UInt32.max))")
    let k1 = TradutorCache.key(title: "tt0111161", file: "abc", enId: "emb", engineId: "apple")
    check(TradutorCache.get(cdir, k1) == nil, "cache vazia")
    TradutorCache.put(cdir, k1, "x")
    check(TradutorCache.get(cdir, k1) == "x", "cache guarda")
    check(k1 != TradutorCache.key(title: "tt0111161", file: "abc", enId: "h:http://a", engineId: "apple") && !k1.contains("tt0111161"), "cache: chave por inglesa e sem o título em claro")

    // a cache antiga passa para o sítio definitivo
    let oldD = FileManager.default.temporaryDirectory.appendingPathComponent("tr-velha-\(UUID().uuidString)"), newD = FileManager.default.temporaryDirectory.appendingPathComponent("tr-nova-\(UUID().uuidString)")
    TradutorCache.put(oldD, k1, "velha")
    TradutorCache.adopt(from: oldD, to: newD)
    check(TradutorCache.get(newD, k1) == "velha" && TradutorCache.get(oldD, k1) == nil, "cache: adota as antigas")

    // primeiros lotes pequenos, depois grandes, com avisos de progresso
    let many = SubTranslate.parse(mk(100, 0, "Line of the movie"))
    var seenDone: [Int] = []
    let st9 = await SubTranslate.translate(many, startMs: 150_000, firstBatch: 12, batch: 48, budgetMs: 0, stop: { false }, progress: { d, _ in seenDone.append(d) }, engine: { $0.map { "PT " + $0 } })
    check(seenDone == [12, 36, 84, 100] && st9.translated == 100, "lotes 12, 24, 48...: \(seenDone)")

    // a inglesa do addon confirmada pelo índice do vídeo: certa, deslocada (corrige-se) e de outro filme (recusada)
    var tt: Int64 = 1000, seed: UInt64 = 7
    var idx: [Int64] = []
    for _ in 0..<300 { seed = seed &* 6364136223846793005 &+ 1442695040888963407; tt += 1500 + Int64((seed >> 33) % 6000); idx.append(tt) }
    func srtOf(_ st: [Int64]) -> String { return st.enumerated().map { "\($0.offset + 1)\n\(SubTranslate.fmt($0.element)) --> \(SubTranslate.fmt($0.element + 1200))\nI do not know what she did to \($0.offset)\n" }.joined(separator: "\n") }
    check(TradutorRegras.fitToIndex(srtOf(idx), idx) != nil, "índice: a mesma versão serve")
    let late = TradutorRegras.fitToIndex(srtOf(idx.map { $0 + 7000 }), idx)
    check(late != nil && abs(SubtitleAlign.alignStarts(late!)[0] - idx[0]) < 300, "índice: deslocada 7 s corrige-se")
    var other: [Int64] = []; tt = 500
    for _ in 0..<300 { seed = seed &* 6364136223846793005 &+ 1442695040888963407; tt += 1500 + Int64((seed >> 33) % 6000); other.append(tt) }
    check(TradutorRegras.fitToIndex(srtOf(other), idx) == nil, "índice: outro filme recusado")

    // o tradutor da Apple: só estado (num runner sem o idioma instalado não se traduz)
    for l in ["pt", "es", "fr", "de", "it"] {
        let ast = await AppleTranslator.status(l)
        print("APPLE en->\(AppleTranslator.target(l)): \(ast) (\(AppleTranslator.unavailableReason(ast, l) ?? "pode traduzir"))")
        let falas = (0..<60).map { "\($0 + 1)\n00:00:\(String(format: "%02d", $0)),000 --> 00:00:\(String(format: "%02d", $0)),900\n" }
        let enL = falas.map { $0 + "I do not know what you want to do with that, but it is fine\n" }.joined(separator: "\n"), out = falas.map { $0 + TradutorRegras.fakeLine(l) + "\n" }.joined(separator: "\n")
        check(TradutorRegras.validate(enL, out, l) == nil, "validação em \(l): \(TradutorRegras.validate(enL, out, l) ?? "")")
        check(TradutorRegras.validate(enL, enL, l) != nil, "validação em \(l): o inglês por traduzir não passa")
        for o in ["pt", "es", "fr", "de", "it"] where o != l { check(TradutorRegras.validate(enL, out, o) != nil, "validação: \(l) não passa por \(o)") }
    }

    print(fails == 0 ? "OK" : "FALHAS: \(fails)")
    exit(fails == 0 ? 0 : 1)
}

Task { await run() }
RunLoop.main.run()
