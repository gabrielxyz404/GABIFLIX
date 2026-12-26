import Foundation

var fails = 0
func check<T: Equatable>(_ what: String, _ got: T, _ want: T) {
    if got == want { print("ok    \(what): \(got)") } else { print("FALHA \(what): obtido \(got), esperado \(want)"); fails += 1 }
}
let MIN: Int64 = 60_000

func vids(_ ids: [String]) -> [[String: Any]] {
    return ids.map { id in
        let p = id.split(separator: ":").map(String.init)
        return ["id": id, "season": Int(p[1])!, "episode": Int(p[2])!]
    }
}

// episódios
let v = vids(["tt1:1:2", "tt1:1:1", "tt1:2:1", "tt1:1:3", "tt1:0:1"])
check("E1 -> E2", EpisodeFlow.nextEpisodeId(videos: v, current: "tt1:1:1", today: "2026-11-29"), "tt1:1:2")
check("E3 -> T2E1", EpisodeFlow.nextEpisodeId(videos: v, current: "tt1:1:3", today: "2026-11-29"), "tt1:2:1")
check("último não tem seguinte (Especiais não contam)", EpisodeFlow.nextEpisodeId(videos: v, current: "tt1:2:1", today: "2026-11-29"), nil)
var fut = vids(["tt1:1:1", "tt1:1:2"])
fut[1]["released"] = "2026-12-25T00:00:00.000Z"
check("ainda não estreou", EpisodeFlow.nextEpisodeId(videos: fut, current: "tt1:1:1", today: "2026-11-29"), nil)
check("id desconhecido", EpisodeFlow.nextEpisodeId(videos: v, current: "tt9:9:9", today: nil), nil)
check("parse", EpisodeFlow.parseEpisodeId("kitsu:1376:1:2")?.series, "kitsu:1376")

// créditos
let len45 = 45 * MIN
let c1 = EpisodeFlow.creditsStart(length: len45, chapterNames: ["Intro", "Episode", "Credits", "Preview"], chapterStarts: [0, 90_000, 43 * MIN, 44 * MIN + 30_000], lastCueEnd: 0)
check("créditos: capítulo", c1.ms, 43 * MIN); check("créditos: como", c1.how, "capítulo")
check("capítulo 'Créditos finais'", EpisodeFlow.creditsStart(length: len45, chapterNames: ["Início", "Créditos finais"], chapterStarts: [0, 42 * MIN], lastCueEnd: 0).ms, 42 * MIN)
check("Outro cedo demais é ignorado", EpisodeFlow.creditsStart(length: len45, chapterNames: ["Outro"], chapterStarts: [2 * MIN], lastCueEnd: 0).how, "fim")
check("Endgame/Friends não são créditos", EpisodeFlow.creditsStart(length: len45, chapterNames: ["Endgame", "Friends"], chapterStarts: [30 * MIN, 40 * MIN], lastCueEnd: 0).how, "fim")
let c2 = EpisodeFlow.creditsStart(length: len45, chapterNames: nil, chapterStarts: nil, lastCueEnd: 42 * MIN)
check("créditos: legenda", c2.how, "legenda"); check("créditos: legenda ms", c2.ms, 42 * MIN + 4000)
check("cauda curta usa o fim", EpisodeFlow.creditsStart(length: len45, chapterNames: nil, chapterStarts: nil, lastCueEnd: 44 * MIN + 30_000).how, "fim")
check("cauda enorme não é de confiança", EpisodeFlow.creditsStart(length: len45, chapterNames: nil, chapterStarts: nil, lastCueEnd: 30 * MIN).how, "fim")
check("24 min: últimos 30 s", EpisodeFlow.creditsStart(length: 24 * MIN, chapterNames: nil, chapterStarts: nil, lastCueEnd: 0).ms, 24 * MIN - 30_000)
check("60 min: 2%", EpisodeFlow.creditsStart(length: 60 * MIN, chapterNames: nil, chapterStarts: nil, lastCueEnd: 0).ms, 60 * MIN - 72_000)
check("3 h: teto de 90 s", EpisodeFlow.creditsStart(length: 180 * MIN, chapterNames: nil, chapterStarts: nil, lastCueEnd: 0).ms, 180 * MIN - 90_000)

// cartão
do {
    var g = EpisodeFlow.Gate()
    let cr = 43 * MIN
    check("antes dos créditos", g.step(time: 10 * MIN, length: len45, credits: cr, paused: false, enabled: true) == .none, true)
    check("pausado: não aparece", g.step(time: cr + 1000, length: len45, credits: cr, paused: true, enabled: true) == .none, true)
    check("aparece", g.step(time: cr + 2000, length: len45, credits: cr, paused: false, enabled: true) == .show, true)
    check("já à vista", g.step(time: cr + 5000, length: len45, credits: cr, paused: false, enabled: true) == .none, true)
    check("recuou: esconde", g.step(time: 30 * MIN, length: len45, credits: cr, paused: false, enabled: true) == .hide, true)
    check("volta", g.step(time: cr + 500, length: len45, credits: cr, paused: false, enabled: true) == .show, true)
    check("cancelar", g.cancel(), true)
    check("depois de cancelar nunca volta", g.step(time: cr + 9000, length: len45, credits: cr, paused: false, enabled: true) == .none, true)
    var f = EpisodeFlow.Gate()
    check("filme (desligado)", f.step(time: 119 * MIN, length: 120 * MIN, credits: 118 * MIN, paused: false, enabled: false) == .none, true)
    check("vídeo curto", f.step(time: 2 * MIN + 40_000, length: 3 * MIN, credits: 2 * MIN + 30_000, paused: false, enabled: true) == .none, true)
}

// fontes
func src(_ addon: String, _ name: String, _ title: String, _ url: String) -> EpisodeFlow.Src {
    var s = EpisodeFlow.Src()
    s.addon = addon; s.name = name; s.title = title; s.url = url
    s.filename = title.components(separatedBy: "\n")[0]
    s.size = EpisodeFlow.sizeFromText(title)
    return s
}
let cur = src("Torrentio", "[RD+] Torrentio 1080p", "Show.S01E03.1080p.WEB-DL.DDP5.1.x265-NTb.mkv\n👤 12 💾 1.4 GB", "http://rd/e3")
check("grupo", EpisodeFlow.group(cur), "ntb")
check("grupo [SubsPlease]", EpisodeFlow.group(src("A", "n", "[SubsPlease] Anime - 04 (1080p) [ABC123].mkv", "http://a")), "subsplease")
check("altura", EpisodeFlow.height(cur), 1080)
check("classe de tamanho", EpisodeFlow.sizeClass(cur.size), 1)
check("tamanho com vírgula", EpisodeFlow.sizeFromText("💾 1,5 GB"), Int64(1.5 * 1024 * 1024 * 1024))
let cands = [
    src("Torrentio", "[RD+] Torrentio 1080p", "Show.S01E04.1080p.WEB-DL.DDP5.1.x265-OTHER.mkv\n💾 1.2 GB", "http://rd/o"),
    src("Torrentio", "[RD+] Torrentio 720p", "Show.S01E04.720p.WEB-DL.x265-NTb.mkv\n💾 500 MB", "http://rd/720"),
    src("Torrentio", "[RD+] Torrentio 1080p", "Show.S01E04.1080p.WEB-DL.DDP5.1.x265-NTb.mkv\n💾 1.5 GB", "http://rd/ntb"),
    src("Outro", "[RD+] Outro 1080p", "Show.S01E04.1080p.WEB-DL.DDP5.1.x265-NTb.mkv\n💾 1.5 GB", "http://o/ntb")]
check("próximo: mesmo grupo/qualidade/addon", EpisodeFlow.matchNext(cur: cur, cands: cands)?.url, "http://rd/ntb")
check("próximo: nenhuma serve -> janela de fontes", EpisodeFlow.matchNext(cur: cur, cands: [cands[1], cands[3], src("Torrentio", "[RD+] Torrentio 1080p", "Show 4 1080p BluRay\n💾 9 GB", "http://rd/big")])?.url, nil)
check("torrent sem link nunca serve", EpisodeFlow.matchNext(cur: cur, cands: [src("Torrentio", "[RD+] Torrentio 1080p", "Show.S01E04.1080p.WEB-DL.DDP5.1.x265-NTb.mkv\n💾 1.5 GB", "")])?.url, nil)

let same2 = src("Torrentio", "[RD+] Torrentio 1080p", "Show.S01E03.1080p.WEB-DL.DDP5.1.x265-GRP2.mkv\n💾 1.4 GB", "http://rd/e3-again")
let other = src("Outro", "[RD+] Outro 1080p", "Show.S01E03.1080p.WEB.x264-FLUX.mkv\n💾 1.6 GB", "http://o/flux")
let lower = src("Outro", "[RD+] Outro 720p", "Show.S01E03.720p.mkv\n💾 500 MB", "http://o/720")
let all = [cur, lower, same2, other]
var ids: Set<String> = [EpisodeFlow.identity(cur)], urls: Set<String> = [cur.url]
let p1 = EpisodeFlow.fallback(cur: cur, cands: all, triedIds: ids, triedUrls: urls)
check("reserva 1: a mais parecida, mesma qualidade", p1?.url, "http://rd/e3-again")
ids.insert(EpisodeFlow.identity(p1!)); urls.insert(p1!.url)
let p2 = EpisodeFlow.fallback(cur: cur, cands: all, triedIds: ids, triedUrls: urls)
check("reserva 2", p2?.url, "http://o/flux")
ids.insert(EpisodeFlow.identity(p2!)); urls.insert(p2!.url)
check("reservas esgotadas: nenhuma (nunca em ciclo)", EpisodeFlow.fallback(cur: cur, cands: all, triedIds: ids, triedUrls: urls)?.url, nil)

let fresh = src("Torrentio", "[RD+] Torrentio 1080p", "Show.S01E03.1080p.WEB-DL.DDP5.1.x265-NTb.mkv\n👤 12 💾 1.4 GB", "http://rd/e3?token=NEW")
check("link renovado do mesmo arquivo", EpisodeFlow.refresh(cur: cur, cands: [other, fresh])?.url, "http://rd/e3?token=NEW")
check("sem o mesmo arquivo", EpisodeFlow.refresh(cur: cur, cands: [other])?.url, nil)

// áudio
let names = ["Track 1 - [English]", "Track 2 - [Japanese]", "Track 3 - [Portuguese]"]
check("áudio: mesmo nome", EpisodeFlow.pickAudioByPreference(wanted: "Track 2 - [Japanese]", names: names), 1)
check("áudio: mesmo idioma", EpisodeFlow.pickAudioByPreference(wanted: "Japanese - AAC 2.0", names: names), 1)
check("áudio: sigla", EpisodeFlow.pickAudioByPreference(wanted: "por", names: names), 2)
check("áudio: nenhum", EpisodeFlow.pickAudioByPreference(wanted: "Track 9 - [Klingon]", names: names), nil)


// ---- a última fala a sério ----
let talk = "1\n00:40:00,000 --> 00:40:02,000\nAdeus, Luke.\n\n2\n00:41:58,000 --> 00:42:00,000\nAté amanhã.\n\n", talkEnd = 42 * MIN
for s in ["Legendas: equipa X", "Legendado por Fulano", "Tradução e sincronia: Fulano", "Subtitles by someone", "Synced and corrected by someone\nwww.exemplo.com", "<font color=\"#fff\">Sync by X</font>", "Untertitel von X", "♪ ♪", "{\\an8}..."] {
    check("não é fala: \(s)", EpisodeFlow.speechEnd(talk + "3\n00:46:10,000 --> 00:46:14,000\n\(s)\n\n"), talkEnd)
}
for s in ["A tradução está errada.", "Sync the clocks.", "- Quem é?\n- Sou eu."] { check("é fala: \(s)", EpisodeFlow.speechEnd(talk + "3\n00:42:58,000 --> 00:43:00,000\n\(s)\n\n"), talkEnd + 60_000) }
check("fim com \\r\\n", EpisodeFlow.speechEnd(talk.replacingOccurrences(of: "\n", with: "\r\n")), talkEnd)
check("as outras corrigem", EpisodeFlow.agreedEnd(talkEnd + 250_000, [talkEnd, talkEnd + 2000, talkEnd + 240_000]), talkEnd + 2000)
check("uma sozinha não chega", EpisodeFlow.agreedEnd(talkEnd + 250_000, [talkEnd]), talkEnd + 250_000)
check("nunca para mais tarde", EpisodeFlow.agreedEnd(talkEnd, [talkEnd + 250_000, talkEnd + 251_000]), talkEnd)

// ---- fonte morta de vez (DeadLinkProbe) ----
check("sonda: 403 morto", DeadLinkProbe.classify(status: 403, errorCode: nil), .dead("HTTP 403"))
check("sonda: 404 morto", DeadLinkProbe.classify(status: 404, errorCode: nil), .dead("HTTP 404"))
check("sonda: 503 morto", DeadLinkProbe.classify(status: 503, errorCode: nil), .dead("HTTP 503"))
check("sonda: 429 não é morto", DeadLinkProbe.classify(status: 429, errorCode: nil), .unknown)
check("sonda: 206 vivo", DeadLinkProbe.classify(status: 206, errorCode: nil), .alive)
check("sonda: recusada morta", DeadLinkProbe.classify(status: nil, errorCode: NSURLErrorCannotConnectToHost), .dead("ligação recusada"))
check("sonda: DNS morto", DeadLinkProbe.classify(status: nil, errorCode: NSURLErrorDNSLookupFailed), .dead("nome não existe"))
check("sonda: tempo esgotado = desconhecido (escada normal)", DeadLinkProbe.classify(status: nil, errorCode: NSURLErrorTimedOut), .unknown)
check("sonda: outro erro = desconhecido", DeadLinkProbe.classify(status: nil, errorCode: NSURLErrorNetworkConnectionLost), .unknown)
print(fails == 0 ? "TUDO OK" : "\(fails) FALHAS")
exit(fails == 0 ? 0 : 1)
