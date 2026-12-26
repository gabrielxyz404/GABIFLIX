import Foundation

var fails = 0
func check<T: Equatable>(_ what: String, _ got: T, _ want: T) {
    if got == want { print("ok    \(what): \(got)") } else { print("FALHA \(what): obtido \(got), esperado \(want)"); fails += 1 }
}

// ---------- deteção ----------
/// corre uma sequência de (segundo, parado, ignorar) a ticks de 0,4 s; devolve o segundo em que avisou (-1 = nunca)
func run(_ segs: [(from: Double, to: Double, stalled: Bool, ignore: Bool)], total: Double) -> Double {
    var d = SlowDetector()
    var t = 1.0
    while t <= total {
        var st = false, ig = false
        for s in segs where t >= s.from && t < s.to { st = s.stalled; ig = s.ignore }
        if d.tick(now: t, stalled: st, ignore: ig) { return t }
        t += 0.4
    }
    return -1
}
check("sem paragens: nunca avisa", run([], total: 600), -1)
check("2 paragens curtas: não avisa", run([(10, 12, true, false), (60, 62, true, false)], total: 300), -1)
check("3 paragens em 3 min: avisa", run([(10, 12, true, false), (60, 62, true, false), (120, 122, true, false)], total: 300) > 0, true)
check("3 paragens espalhadas por mais de 3 min: não avisa", run([(10, 12, true, false), (100, 102, true, false), (250, 252, true, false)], total: 400), -1)
let longo = run([(20, 31, true, false)], total: 100)
check("11 s seguidos parado: avisa", longo > 29 && longo < 32, true)
check("8 s parado: não avisa", run([(20, 28, true, false)], total: 100), -1)
check("paragens no arranque (ignorar) não contam", run([(1, 40, true, true)], total: 100), -1)
check("paragens logo após um salto (ignorar) não contam", run([(30, 45, true, true)], total: 100), -1)
check("pausa/ignorar fecha a paragem aberta sem a prolongar", run([(10, 14, true, false), (14, 100, true, true)], total: 100), -1)
do {
    var d = SlowDetector()
    var n = 0
    var t = 1.0
    while t < 200 { if d.tick(now: t, stalled: t > 20 && t < 60, ignore: false) { n += 1 }; t += 0.4 }
    check("só avisa uma vez", n, 1)
    check("conta as paragens", d.stopsTotal, 1)
}

// ---------- fonte mais leve ----------
func src(_ addon: String, _ file: String, _ gb: Double, _ title: String = "") -> EpisodeFlow.Src {
    var s = EpisodeFlow.Src()
    s.addon = addon; s.filename = file; s.title = title
    s.size = Int64(gb * 1_073_741_824.0)
    s.url = "https://x.invalid/" + addon + "/" + file
    return s
}
let cur = src("torbox", "Hulk.2008.2160p.UHD.BluRay.REMUX.DTS-X.7.1.mkv", 58.3)
let pool = [
    cur,
    src("torbox", "Hulk.2008.1080p.BluRay.x264-GRP.mkv", 12.0),
    src("torbox", "Hulk.2008.1080p.WEB-DL.x265.mkv", 3.5),
    src("rd", "Hulk.2008.1080p.BluRay.x265.mkv", 3.0),
    src("torbox", "Hulk.2008.720p.BluRay.x264.mkv", 1.4),
    src("torbox", "Hulk.2008.2160p.HEVC.WEB.mkv", 40.0),
    src("torbox", "Hulk.2008.1080p.CAM.mkv", 0.3),
]
let pick = SlowSource.lighter(cur: cur, cands: pool, triedIds: [], triedUrls: [])
check("prefere 1080p do mesmo addon, a maior que cabe em 60 % (≥ 700 MB)", pick?.filename, "Hulk.2008.1080p.BluRay.x264-GRP.mkv")
let tried = SlowSource.lighter(cur: cur, cands: pool, triedIds: [EpisodeFlow.identity(pool[1])], triedUrls: [pool[1].url])
check("não repete a já tentada", tried?.filename, "Hulk.2008.1080p.WEB-DL.x265.mkv")
let no1080 = pool.filter { $0.filename.contains("720p") || $0.filename.contains("2160p") }
check("sem 1080p: o 4K mais leve ganha ao 720p",
      SlowSource.lighter(cur: cur, cands: no1080, triedIds: [], triedUrls: [])?.filename, "Hulk.2008.2160p.HEVC.WEB.mkv")
check("sem mais leves: nil (botão «Escolher outra fonte»)", SlowSource.lighter(cur: pool[4], cands: [pool[4], pool[0]], triedIds: [], triedUrls: []) == nil, true)
check("evita a mesma fonte", SlowSource.lighter(cur: cur, cands: [cur], triedIds: [], triedUrls: []) == nil, true)
// sem tamanho: resolução menor
var a = src("rd", "Filme.2160p.mkv", 0)
a.size = 0
var b = src("rd", "Filme.1080p.mkv", 0)
b.size = 0
var c = src("rd", "Filme.720p.mkv", 0)
c.size = 0
check("sem tamanho: 1080p antes de 720p", SlowSource.lighter(cur: a, cands: [a, c, b], triedIds: [], triedUrls: [])?.filename, "Filme.1080p.mkv")
check("sem tamanho e mesma resolução: nada", SlowSource.lighter(cur: b, cands: [b, src("rd", "Outro.1080p.mkv", 0)], triedIds: [], triedUrls: []) == nil, true)
var nolink = src("rd", "Filme.1080p.sem.link.mkv", 2)
nolink.url = ""
check("sem link direto não serve", SlowSource.lighter(cur: cur, cands: [cur, nolink], triedIds: [], triedUrls: []) == nil, true)

// ---------- outra fonte da MESMA resolução (4K -> 4K) ----------
func named(_ addon: String, _ name: String, _ file: String, _ gb: Double) -> EpisodeFlow.Src {
    var s = src(addon, file, gb)
    s.name = name
    return s
}
do {
    let cur4 = named("torbox", "[TB] 4K", "Hulk.2008.2160p.UHD.REMUX.mkv", 58.3)
    let outra = named("rd", "[RD+] 4K", "Hulk.2008.2160p.WEB-DL.HEVC.mkv", 22.0)
    let leve = named("torbox", "1080p", "Hulk.2008.1080p.BluRay.mkv", 8.0)
    let c1 = SlowSource.choose(cur: cur4, cands: [cur4, leve, outra], triedIds: [], triedUrls: [])
    check("4K lenta com outra 4K em cache noutro serviço: escolhe essa", c1.src?.filename, outra.filename)
    check("tipo: mesma resolução", c1.kind == .same, true)
    check("botão: outra fonte 4K", SlowSource.buttonText(c1, curHeight: 2160), "Trocar para outra fonte 4K")
    check("relatório: mesma resolução", SlowSource.reportText(c1, curHeight: 2160), "mesma resolucao 2160p")
    let semCache = named("rd", "[RD] 4K", "Hulk.2008.2160p.HEVC.WEB.mkv", 30.0)
    check("em cache primeiro", SlowSource.choose(cur: cur4, cands: [cur4, semCache, outra], triedIds: [], triedUrls: []).src?.filename, outra.filename)
    let c2 = SlowSource.choose(cur: cur4, cands: [cur4, leve], triedIds: [], triedUrls: [])
    check("4K com só 1080p: desce", c2.src?.filename, leve.filename)
    check("tipo: mais leve", c2.kind == .lighter, true)
    check("botão: mais leve", SlowSource.buttonText(c2, curHeight: 2160), "Trocar para uma mais leve")
    check("relatório: mais leve", SlowSource.reportText(c2, curHeight: 2160), "mais leve")
    let c3 = SlowSource.choose(cur: cur4, cands: [cur4], triedIds: [], triedUrls: [])
    check("nada: botão Escolher outra fonte", SlowSource.buttonText(c3, curHeight: 2160), "Escolher outra fonte")
    check("1080p lenta com outra 1080p", SlowSource.buttonText(SlowSource.Choice(src: leve, kind: .same), curHeight: 1080), "Trocar para outra fonte 1080p")
    let mesmo = named("rd", "[RD] 4K", "Hulk.2008.2160p.UHD.REMUX.mkv", 58.0)
    let outro = named("torbox", "[TB] 4K", "Hulk.2008.2160p.HEVC.WEB.mkv", 30.0)
    check("ficheiro diferente antes do mesmo ficheiro noutro serviço", SlowSource.choose(cur: cur4, cands: [cur4, mesmo, outro], triedIds: [], triedUrls: []).src?.filename, outro.filename)
    check("sem ficheiro diferente: o mesmo noutro serviço", SlowSource.choose(cur: cur4, cands: [cur4, mesmo], triedIds: [], triedUrls: []).src?.filename, mesmo.filename)
    let a = named("rd", "[RD] 4K", "Hulk.2160p.A.mkv", 50.0), b = named("rd", "[RD] 4K", "Hulk.2160p.B.mkv", 28.0), d = named("rd", "[RD] 4K", "Hulk.2160p.D.mkv", 70.0)
    check("tamanho bom de 4K (15–40 GB) e mais leve", SlowSource.choose(cur: cur4, cands: [cur4, d, a, b], triedIds: [], triedUrls: []).src?.filename, b.filename)
    check("sem a boa: qualquer menor", SlowSource.choose(cur: cur4, cands: [cur4, d, a], triedIds: [], triedUrls: []).src?.filename, a.filename)
    let b2 = named("rd", "[RD+] 4K", "Hulk.2160p.B.mkv", 28.0), d2 = named("rd", "[RD] 4K", "Hulk.2160p.D.mkv", 20.0)
    let ids: Set<String> = [EpisodeFlow.identity(cur4), EpisodeFlow.identity(b2)]
    let urls: Set<String> = [cur4.url, b2.url]
    check("troca repetida não volta às tentadas", SlowSource.choose(cur: b2, cands: [cur4, b2, d2], triedIds: ids, triedUrls: urls).src?.filename, d2.filename)
    check("tudo tentado: nada", SlowSource.choose(cur: d2, cands: [cur4, b2, d2], triedIds: ids.union([EpisodeFlow.identity(d2)]), triedUrls: urls.union([d2.url])).kind == .none, true)
}

// ---------- linha rede: ----------
check("tamanho em GB", SlowSource.sizeText(Int64(58.3 * 1_073_741_824.0)), "58,3 GB")
check("tamanho em MB", SlowSource.sizeText(700 * 1_048_576), "700 MB")
check("tamanho desconhecido", SlowSource.sizeText(0), "?")
let mbps = SlowSource.videoMbps(sizeBytes: Int64(58.3 * 1_073_741_824.0), durationMs: 2 * 3600 * 1000 - 600_000)
check("débito do vídeo ~ 76 Mbps", Int(mbps.rounded()), 76)
check("linha: fonte mais pesada que a ligação",
      SlowSource.redeLine(sizeBytes: Int64(58.3 * 1_073_741_824.0), durationMs: 6_600_000, width: 3840, height: 2160, downloadMbps: 35, stops: 10, stalledS: 31),
      "rede: ficheiro=58,3 GB video=3840x2160 debito_video=76 Mbps download=35 Mbps paragens=10 parado_s=31 → a fonte é mais pesada do que a ligação")
check("linha: a ligação chega",
      SlowSource.redeLine(sizeBytes: 3 * 1_073_741_824, durationMs: 6_000_000, width: 1920, height: 1080, downloadMbps: 80, stops: 0, stalledS: 0).hasSuffix("a ligação chega para o vídeo"), true)
check("linha: sem download medido",
      SlowSource.redeLine(sizeBytes: 0, durationMs: 0, width: 0, height: 0, downloadMbps: 0, stops: 2, stalledS: 5),
      "rede: ficheiro=? video=0x0 debito_video=? download=? paragens=2 parado_s=5 → sem dados para comparar a ligação com o vídeo")

// ---------- o filme que não chega a abrir ----------
do {
    let s = src("rd", "Filme.2160p.B.mkv", 20)
    let same = SlowSource.Choice(src: s, kind: .same), light = SlowSource.Choice(src: s, kind: .lighter), none = SlowSource.Choice(src: nil, kind: .none)
    check("arranque: 9,5 s espera", SlowSource.startStep(waited: 9.5, asked: false, found: nil, shown: false) == .wait, true)
    check("arranque: 10 s procura", SlowSource.startStep(waited: 10, asked: false, found: nil, shown: false) == .search, true)
    check("arranque: sem resposta espera", SlowSource.startStep(waited: 30, asked: true, found: nil, shown: false) == .wait, true)
    check("arranque: 15 s avisa", SlowSource.startStep(waited: 15, asked: true, found: same, shown: false) == .show, true)
    check("arranque: 25 s troca", SlowSource.startStep(waited: 25, asked: true, found: same, shown: true) == .swap, true)
    check("arranque: nunca desce sozinho", SlowSource.startStep(waited: 60, asked: true, found: light, shown: true) == .wait, true)
    check("arranque: sem outra só avisa", SlowSource.startStep(waited: 25, asked: true, found: none, shown: false) == .show, true)
}

// ---------- portão do registo ----------
do {
    var g = StatusLogGate()
    check("1.ª linha entra", g.shouldLog(key: "5|true|0/0", now: 100), true)
    check("igual 0,4 s depois: não", g.shouldLog(key: "5|true|0/0", now: 100.4), false)
    check("igual 9 s depois: não", g.shouldLog(key: "5|true|0/0", now: 109), false)
    check("igual 10 s depois: sim (batimento)", g.shouldLog(key: "5|true|0/0", now: 110.1), true)
    check("mudou o estado: sim", g.shouldLog(key: "2|false|0/0", now: 110.5), true)
    var n = 0
    var t = 200.0
    while t < 620 { if g.shouldLog(key: "5|true|3/3", now: t) { n += 1 }; t += 0.4 }
    check("7 minutos parados no mesmo estado: ~42 linhas, não ~1000", n >= 41 && n <= 44, true)
}

if fails > 0 { print("\n\(fails) falha(s)"); exit(1) }
print("\ntudo ok")
