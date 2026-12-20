import Foundation

// Mesmos casos de android/app/src/test/.../SubtitleAddonsTest.java (sem a parte dos servidores falsos, que o Mac prova com FP_TEST_ADDON_BASE/FP_TEST_SUBBASES no mac-compila).
var fails = 0
func check(_ ok: Bool, _ msg: String) { if !ok { fails += 1; print("FALHOU: \(msg)") } }

func json(_ items: [String]) -> Data { return "{\"subtitles\":[\(items.joined(separator: ","))]}".data(using: .utf8)! }
func sub(_ url: String, _ lang: String, _ m: String, _ rel: String) -> String { return "{\"url\":\"\(url)\",\"lang\":\"\(lang)\",\"m\":\"\(m)\",\"subtitleFileName\":\"\(rel)\"}" }
func ad(_ n: String, _ b: String, _ account: Bool, _ ai: Bool) -> SubtitleAddons.Addon { return SubtitleAddons.Addon(name: n, base: b, account: account, ai: ai) }
let two = [SubtitleAddons.osV3, SubtitleAddons.osPro]

check(!SubtitleAddons.enabled && !SubtitleAddons.isEnabled, "flag desligada por omissão")
check(SubtitleAddons.included.map { $0.name } == ["OpenSubtitles", "TugaSubs", "OpenSubtitles PRO"], "lista incluída")

do {
    let a = SubtitleSync.parseSearch(json([sub("https://dl.example/a/1.srt?x=1", "por", "i", "Film.1950.DVDRip.srt")]), videoName: "Film.1950.DVDRip.mkv")
    let b = SubtitleSync.parseSearch(json([sub("https://dl.example/a/1.srt?x=2", "por", "i", "Film.1950.DVDRip.srt"), sub("https://pro.example/b/2.srt", "pob", "i", "Film.1950.BluRay.srt")]), videoName: "Film.1950.DVDRip.mkv")
    let m = SubtitleAddons.merge([a, b], two, videoName: "Film.1950.DVDRip.mkv")
    check(m.pt.count == 2, "dedup pelo endereço sem parâmetros (\(m.pt.count))")
    check(m.pt.first?.origin == "OpenSubtitles" && m.pt.last?.origin == "OpenSubtitles PRO", "origem = nome do addon")
}
do {
    var v3: [String] = [], pro: [String] = []
    for i in 0..<4 { v3.append(sub("https://v3/\(i).srt", "pob", "i", "BR.release.\(i).srt")) }
    for i in 0..<4 { pro.append(sub("https://pro/\(i).srt", i == 3 ? "por" : "pob", "i", "Outra.release.\(i).srt")) }
    let m = SubtitleAddons.merge([SubtitleSync.parseSearch(json(v3), videoName: nil), SubtitleSync.parseSearch(json(pro), videoName: nil)], two, videoName: nil)
    check(m.pt.count == SubtitlePre.maxPt, "máximo de 5 PT no total")
    check(m.pt.first?.url == "https://pro/3.srt", "PT-PT do 2.º addon à frente das PT-BR em empate")
}
do {
    let a = SubtitleSync.parseSearch(json([sub("https://v3/1.srt", "por", "i", "x.release.1.srt")]), videoName: nil)
    let b = SubtitleSync.parseSearch(json([sub("https://pro/9.srt", "pob", "h", "y.release.9.srt")]), videoName: nil)
    let m = SubtitleAddons.merge([a, b], two, videoName: nil)
    check(m.pt.first?.hashMatch == true && m.pt.first?.origin == "OpenSubtitles PRO", "a do hash de qualquer addon primeiro")
    let m2 = SubtitleAddons.merge([a, SubtitleSync.SearchResult()], two, videoName: nil)
    check(m2.ok && m2.pt.count == 1, "um addon sem resposta não estraga o outro")
}
do {
    let v3 = SubtitleSync.parseSearch(json([sub("https://v3/1.srt", "por", "i", "x.release.1.srt")]), videoName: nil)
    let auto = SubtitleSync.parseSearch(json([sub("https://auto.example/KEY/en.srt", "eng", "h", "en.release.srt"), sub("https://auto.example/KEY/pt.srt", "por", "i", "Traduzida.release.srt")]), videoName: nil)
    let m = SubtitleAddons.merge([v3, auto], [SubtitleAddons.osV3, ad("Auto-Subs", "https://auto.example/KEY", true, true)], videoName: nil)
    check(m.pt.count == 1 && m.ai.count == 1 && m.ai.first?.origin == "Auto-Subs", "IA à parte")
    check(m.refs.isEmpty, "o inglês de um addon da conta não serve de referência")
}
check(SubtitleAddons.aiAllowed(hasHumanPt: false, allHumanPtRejected: false) && SubtitleAddons.aiAllowed(hasHumanPt: true, allHumanPtRejected: true) && !SubtitleAddons.aiAllowed(hasHumanPt: true, allHumanPtRejected: false), "regra do último recurso")
do {
    let l = SubtitleAddons.accountAddons([("Auto-Subs", "https://auto.example/SEGREDOLONGODACHAVE123"), ("Outro", "https://outro.example"), ("TugaSubs", "https://tugasubs.pt-pt.workers.dev")])
    check(l.count == 2 && l[0].ai && !l[1].ai && l[0].account, "conta: deteta IA e não repete os incluídos")
    let linha = "erro em https://auto.example/SEGREDOLONGODACHAVE123/subtitles/movie/tt1.json e noutro https://v3.example/x.json; chave SEGREDOLONGODACHAVE123"
    let limpa = SubtitleAddons.scrub(linha)
    check(!limpa.contains("SEGREDOLONGODACHAVE123") && !limpa.contains("auto.example"), "scrub tira endereço e chave: \(limpa)")
    check(limpa.contains("https://v3.example/x.json"), "os outros endereços ficam")
    check(SubtitleAddons.scrub(limpa) == limpa, "idempotente")
}
// ---------- legendas alemãs (língua «de»): as PT ficam iguais, as DE entram ordenadas (máx. 3) e os códigos alemães são todos aceites ----------
for c in ["ger", "deu", "de", "de-de", "de-at", "de-ch", "GER", "De-AT"] { check(SubtitleSync.isDeLang(c), "código alemão aceite: \(c)") }
for c in ["por", "eng", "en", "dut", "fre", "", "den", "deb"] { check(!SubtitleSync.isDeLang(c), "não é alemão: \(c)") }
for c in ["ger", "deu", "de", "de-de", "de-at", "de-ch"] {
    let r = SubtitleSync.parseSearch(json([sub("https://x/\(c).srt", c, "i", "a.srt")]), videoName: nil)
    check(r.de.count == 1 && r.pt.isEmpty, "parse: \(c) vai para a lista de alemão")
}
do {
    let pt = [sub("https://x/p1.srt", "por", "i", "Outro.Nome.srt"), sub("https://x/p2.srt", "pob", "i", "Film.2020.BluRay.x264-GRP.srt"), sub("https://x/p3.srt", "pt-pt", "h", "Terceiro.Ficheiro.srt")]
    let soPt = SubtitleSync.parseSearch(json(pt), videoName: "Film.2020.BluRay.x264-GRP.mkv")
    let all = [pt[0], sub("https://x/d1.srt", "ger", "i", "Outro.Nome.srt"), pt[1], sub("https://x/d2.srt", "deu", "i", "Film.2020.BluRay.x264-GRP.srt"), sub("https://x/en.srt", "eng", "h", "en.srt"),
               pt[2], sub("https://x/d3.srt", "de-AT", "h", "Terceiro.Ficheiro.srt"), sub("https://x/d4.srt", "de", "i", "Outro.Nome.srt")]
    let r = SubtitleSync.parseSearch(json(all), videoName: "Film.2020.BluRay.x264-GRP.mkv")
    check(r.pt.map { $0.url } == soPt.pt.map { $0.url }, "as PT: mesma lista, mesma ordem")
    check(r.de.map { $0.url } == ["https://x/d3.srt", "https://x/d2.srt", "https://x/d1.srt"], "DE: hash > mesma release > ordem do addon; no máximo 3 (\(r.de.map { $0.url }))")
    check(r.en.count == 1 && r.total == 8, "inglês e total como antes")
}
do {
    let r = SubtitleSync.parseSearch(json([sub("https://x/p1.srt", "por", "i", "a"), sub("https://x/d1.srt", "ger", "h", "a")]), videoName: nil)
    check(r.refs.count == 1 && r.de.count == 1, "a alemã com hash continua a poder ser referência de tempo")
}
do {
    let a = SubtitleSync.parseSearch(json([sub("https://a/1.srt", "por", "i", "x"), sub("https://a/d1.srt", "ger", "i", "x.d1")]), videoName: nil)
    let b = SubtitleSync.parseSearch(json([sub("https://b/d2.srt", "deu", "h", "x.d2"), sub("https://a/d1.srt", "ger", "i", "x.d1")]), videoName: nil)
    let m = SubtitleAddons.merge([a, b], [ad("A", "https://a.example", false, false), ad("B", "https://b.example", true, false)], videoName: nil)
    check(m.de.map { $0.url } == ["https://b/d2.srt", "https://a/d1.srt"], "merge: alemãs de todos os addons, sem duplicados, a do hash primeiro")
    check(m.pt.count == 1, "merge: PT iguais")
}
do {
    let de = "Ich bin nicht sicher, ob das eine gute Idee ist. Du weißt, dass wir hier nicht bleiben können. Es ist schon spät und wir sind müde. Was wird er dazu sagen?"
    check(SubtitleText.looksGerman(de), "texto alemão reconhecido")
    check(!SubtitleText.looksGerman("I am not sure that this is a good idea. You know that we cannot stay here. It is late and we are tired and they are not here."), "inglês não é alemão")
    check(!SubtitleText.looksGerman("Não tenho a certeza de que seja uma boa ideia. Você sabe que nós não podemos ficar aqui. Já é tarde e estamos muito cansados."), "português não é alemão")
}

if fails > 0 { print("\(fails) falhas"); exit(1) }
print("subaddons: tudo ok")
