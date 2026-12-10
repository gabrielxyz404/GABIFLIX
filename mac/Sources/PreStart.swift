import Foundation

/// "Legenda certa no 1.º fotograma" (porte de PreStart.java): a escolha DETERMINÍSTICA da legenda (e da escala/deslocamento) ANTES de o filme tocar. Pura: usa o fps real do
/// contentor (HeaderInfo), a duração, o fim de cada legenda, o fps declarado, o hash (m="h"), o nome da release e o CONSENSO (AudioConsensus).
/// Regra de ouro: escala e deslocamento SÓ COM PROVA (ver o comentário do PreStart.java: níveis 0 = âncora, 1 = tokens raros de release, 2 = grupo/subfamília).
enum PreStart {
    static let tailStrictMs: Int64 = 150_000, tailLooseMs: Int64 = 360_000
    static let pal = 25.0 / 23.976, pal24 = 25.0 / 24.0, ratioTol = 0.0012, sameTol = 0.0025
    static let anchorResidMs = 180.0
    static let wMembers = 2.0, wBoth = 1.5, wFps = 3.0, penScale = 1.0

    final class Item {
        var id: String
        var pt: Bool
        var hash = false
        var embedded = false
        var scaledByDuration = false
        var fps = 0
        var rel = ""
        var cues: [AudioCue] = []
        var lastMs: Int64 = 0
        var rank = 0
        var variant = 1
        init(_ id: String, _ pt: Bool) { self.id = id; self.pt = pt }
    }

    struct Ctr {
        var durMs: Int64 = 0
        var fpsClass = 0
        var embeddedText = 0
        var fname = ""
        /// MKV: início do último capítulo (ms; 0 = não há)
        var lastChapterMs: Int64 = 0
    }

    final class Pick {
        var item = -1
        var level = -1
        var scale = 1.0, offsetMs = 0.0
        var proven = false
        var score = 0.0
        var why = ""
        var scaleOf: [Double] = []
        var classOf: [Int] = []
        var groupOf: [Int] = []
        var subOf: [Int] = []
        var groups = ""
        var applies: Bool { abs(scale - 1.0) > 0.0015 || abs(offsetMs) >= 1 }
    }

    static func subOf(_ k: Double) -> Int {
        if abs(k - 1.0) <= sameTol { return 0 }
        if abs(k - pal) <= ratioTol || abs(k - pal24) <= ratioTol { return 1 }
        if abs(k - 1.0 / pal) <= ratioTol || abs(k - 1.0 / pal24) <= ratioTol { return 2 }
        return 3
    }

    private static let common: Set<String> = ["the", "and", "for", "bluray", "blu", "ray", "brrip", "bdrip", "webrip", "web", "dl", "webdl", "hdtv", "dvdrip", "dvd", "dvdscr", "remux", "x264", "x265", "h264", "h265", "hevc", "avc", "aac", "ac3", "dts",
        "ddp", "dd5", "atmos", "truehd", "flac", "1080p", "720p", "480p", "2160p", "4k", "uhd", "hdr", "hdr10", "sdr", "10bit", "8bit", "mkv", "mp4", "avi", "srt", "sub", "subs", "por", "pob", "eng", "pt", "br", "ptbr",
        "english", "portuguese", "legendado", "legenda", "dual", "audio", "proper", "repack", "extended", "unrated", "directors", "cut", "internal", "rerip", "pal", "ntsc", "fps", "movie", "film", "hdrip", "xvid", "divx", "cd1", "cd2", "cam"]

    static func isBlankToken(_ t: String) -> Bool { t.count < 3 || common.contains(t) || t.allSatisfy { $0.isNumber } }

    static func tokens(_ s: String?) -> Set<String> {
        var out = Set<String>()
        guard let s = s else { return out }
        let parts = s.lowercased().split(whereSeparator: { c in !(("a"..."z").contains(c) || ("0"..."9").contains(c)) })
        for p in parts { let t = String(p); if !isBlankToken(t) { out.insert(t) } }
        return out
    }

    static func snap(_ f: Double) -> Double {
        for r in [1.0, pal, 1.0 / pal, pal24, 1.0 / pal24] where abs(f - r) <= (r == 1.0 ? sameTol : ratioTol) { return r }
        return f
    }

    static func fitScale(_ it: Item, _ proven: Double, _ C: Int) -> Double {
        if proven > 0 { return proven }
        let dc = HeaderInfo.fpsClassOf(it.fps)
        if dc == 0 || dc == C { return 1.0 }
        return 0
    }

    /// DurScore do nível 2 (auditoria externa); espelha PreStart.durScores do Java
    static func durScores(_ D: Int64, _ chapMs: Int64, _ keys: [[Int]], _ rawEnd: [Double]) -> [Double] {
        let n = keys.count
        var r = [Double](repeating: 0, count: n)
        if D < SourceVersion.minRealMs { return r }
        let chap = chapMs >= D - 600_000 && chapMs <= D - 45_000
        let dPal = 0.04271 * Double(D)
        var done = [Bool](repeating: false, count: n)
        for a in 0..<n {
            if done[a] { continue }
            var same: [Int] = []
            for b in a..<n where !done[b] && keys[b][0] == keys[a][0] && keys[a][0] >= 0 { same.append(b) }
            if same.isEmpty { same.append(a) }
            for b in same { done[b] = true }
            if same.count >= 2 {
                var lo = -1, hi = -1
                var gLo = 1e18, gHi = -1e18
                for b in same {
                    if rawEnd[b] <= 0 { continue }
                    let g = Double(D) - rawEnd[b]
                    if g < -15_000 { r[b] = -10; continue }
                    if g < gLo { gLo = g; lo = b }
                    if g > gHi { gHi = g; hi = b }
                }
                if lo >= 0 && hi >= 0 && lo != hi { r[lo] = 3.0; r[hi] = -3.0 } else if lo >= 0 { r[lo] = 0 }
            } else {
                let b = same[0]
                if rawEnd[b] <= 0 { continue }
                let g = (Double(D) - rawEnd[b]) / 1000.0, dp = dPal / 1000.0
                let up = min(450.0, dp + 180)
                if g < -15 { r[b] = -10 }
                else if g < 30 { r[b] = 1.0 }
                else if g <= 240 { r[b] = 2.5 }
                else if g <= up { r[b] = up > 240 ? 2.5 * (up - g) / (up - 240) : 0 }
                else if g > max(420.0, dp + 180) { r[b] = -2.5 }
                if chap {
                    let de = rawEnd[b] - Double(chapMs)
                    if de >= -60_000 && de <= 120_000 { r[b] += 0.5 } else if de < -300_000 { r[b] -= 0.5 }
                }
            }
        }
        return r
    }

    static func durScore(_ D: Int64, _ endMs: Double) -> Double {
        if D < SourceVersion.minRealMs || endMs <= 0 { return 0 }
        let tail = Double(D) - endMs
        let tol = Double(SourceVersion.tolMs(D))
        if tail < -tol { return -1.0 }
        if tail < 0 { return 1.5 }
        if tail <= Double(tailStrictMs) { return 2.0 }
        if tail <= Double(tailLooseMs) { return 1.0 - (tail - Double(tailStrictMs)) / Double(tailLooseMs - tailStrictMs) * 0.5 }
        return -0.5
    }

    static func decide(_ items: [Item], _ ctr: Ctr, _ P: AudioConsensus.Params = AudioConsensus.Params()) -> Pick {
        let pick = Pick()
        let n = items.count
        pick.scaleOf = [Double](repeating: 0, count: n)
        pick.classOf = [Int](repeating: 0, count: n)
        pick.groupOf = [Int](repeating: -1, count: n)
        pick.subOf = [Int](repeating: -1, count: n)
        if n == 0 { return pick }
        return decide0(items, ctr, P, pick)
    }

    private static func decide0(_ items: [Item], _ ctr: Ctr, _ P: AudioConsensus.Params, _ pick: Pick) -> Pick {
        let n = items.count
        var use: [Int] = []
        var tr: [AudioConsensus.Track] = []
        for i in 0..<n {
            let t = AudioConsensus.track(items[i].id, items[i].cues)
            if t.n >= P.minTrackCues { use.append(i); tr.append(t) }
        }
        let G: AudioConsensus.Groups? = tr.count >= 2 ? AudioConsensus.cluster(tr, P) : nil
        var grp = [Int](repeating: -1, count: n), tIdx = [Int](repeating: -1, count: n)
        if let G = G { for q in 0..<use.count { grp[use[q]] = G.group[q]; tIdx[use[q]] = q } }
        var sub = [Int](repeating: -1, count: n)
        var kRoot = [Double](repeating: 0, count: n)
        var affine = [Bool](repeating: false, count: n)
        let ng = G?.nGroups ?? 0
        var rootClass = [Int](repeating: 0, count: max(1, ng))
        var kSub = [[Double]](repeating: [0, 0, 0, 0], count: max(1, ng))
        if let G = G {
            for g in 0..<ng {
                var anyP = false, anyL = false
                var sum = [Double](repeating: 0, count: 4)
                var cnt = [Int](repeating: 0, count: 4)
                for q in G.membersOf(g) {
                    let i = use[q]
                    guard let e = G.toRoot[q] else { continue }
                    let aff = e.t.k.count == 1 && !e.partial
                    affine[i] = aff
                    kRoot[i] = aff ? e.t.k[0] : 1.0
                    let s = q == G.root[g] ? 0 : (aff ? subOf(kRoot[i]) : 3)
                    sub[i] = s
                    if s == 1 { anyP = true }
                    if s == 2 { anyL = true }
                    if s < 3 { sum[s] += kRoot[i]; cnt[s] += 1 }
                }
                for s in 0..<3 { kSub[g][s] = cnt[s] > 0 ? sum[s] / Double(cnt[s]) : (s == 0 ? 1.0 : 0) }
                rootClass[g] = anyP && !anyL ? 24 : (anyL && !anyP ? 25 : 0)
            }
        }
        let C = ctr.fpsClass
        for i in 0..<n {
            let it = items[i]
            pick.groupOf[i] = grp[i]
            pick.subOf[i] = sub[i]
            var cls = 0
            var f = 0.0
            if it.scaledByDuration && C > 0 { cls = C; f = 1.0 }
            else if grp[i] >= 0 && sub[i] >= 0 && sub[i] < 3 && rootClass[grp[i]] != 0 {
                let rc = rootClass[grp[i]]
                cls = sub[i] == 0 ? rc : (sub[i] == 1 ? 25 : 24)
                if C > 0 {
                    var target = -1
                    for s in 0..<3 where kSub[grp[i]][s] > 0 && (s == 0 ? rc : (s == 1 ? 25 : 24)) == C { target = s }
                    if target >= 0 { f = snap((sub[i] == 0 ? 1.0 : kRoot[i]) / kSub[grp[i]][target]) } else { f = 0 }
                }
            }
            pick.classOf[i] = cls
            pick.scaleOf[i] = f
        }
        var gs = ""
        if let G = G {
            for g in 0..<ng {
                var c = [Int](repeating: 0, count: 4)
                for i in 0..<n where grp[i] == g && sub[i] >= 0 { c[sub[i]] += 1 }
                gs += String(format: "g%d(pivo=%@,classe=%d: s0=%d,curta=%d,longa=%d,outra=%d) ", g, items[use[G.root[g]]].id, rootClass[g], c[0], c[1], c[2], c[3])
            }
        }
        pick.groups = gs.trimmingCharacters(in: .whitespaces)
        let D = ctr.durMs

        // NÍVEL 0: a âncora (hash m="h" ou embutida) com o fim compatível com a duração
        if D >= SourceVersion.minRealMs, let G = G {
            var anchor = -1
            for i in 0..<n {
                let it = items[i]
                if (it.hash || it.embedded) && SubtitlePre.endsAt(D, it.lastMs) { if anchor < 0 || (it.embedded && !items[anchor].embedded) { anchor = i } }
            }
            if anchor >= 0 {
                let a = items[anchor]
                if a.pt {
                    pick.item = anchor; pick.level = 0; pick.proven = true; pick.score = 100
                    pick.why = "nível 0: a legenda \(a.id)" + (a.embedded ? " é a embutida" : " casa com o hash") + " e o fim bate com a duração"
                    return pick
                }
                if grp[anchor] >= 0 && (affine[anchor] || (sub[anchor] == 0 && G.root[grp[anchor]] == tIdx[anchor])) {
                    let g = grp[anchor]
                    var bestI = -1
                    var bestQ = -1.0
                    for i in 0..<n {
                        if !items[i].pt || grp[i] != g || sub[i] < 0 || sub[i] > 2 { continue }
                        guard let e = G.toRoot[tIdx[i]] else { continue }
                        if e.partial || e.t.k.count != 1 || e.residMs > anchorResidMs { continue }
                        let q = e.quality - 0.001 * Double(items[i].rank) + (items[i].variant == 0 ? 0.02 : 0)
                        if q > bestQ { bestQ = q; bestI = i }
                    }
                    if bestI >= 0, let ep = G.toRoot[tIdx[bestI]], let ea = G.toRoot[tIdx[anchor]] {
                        let ka = ea.t.k[0], oa = ea.t.off[0]
                        var k = ep.t.k[0] / ka
                        let off = (ep.t.off[0] - oa) / ka
                        if subOf(k) <= 2 {
                            if abs(k - 1.0) <= sameTol { k = 1.0 }
                            pick.item = bestI; pick.level = 0; pick.scale = k; pick.offsetMs = off; pick.proven = true; pick.score = 90
                            pick.why = String(format: "nível 0: âncora %@ (%@), %@ -> âncora escala %.5f desloc %+.0f ms (resíduo %.0f ms)", a.id, a.embedded ? "embutida" : "hash", items[bestI].id, k, off, ep.residMs)
                            return pick
                        }
                    }
                }
            }
        }

        // NÍVEL 1
        var pts: [Int] = []
        for i in 0..<n where items[i].pt { pts.append(i) }
        if pts.isEmpty { return pick }
        let ft = tokens(ctr.fname)
        if !ft.isEmpty && D >= SourceVersion.minRealMs && C > 0 {
            var docFreq: [String: Int] = [:]
            for i in pts { for t in tokens(items[i].rel) { docFreq[t, default: 0] += 1 } }
            var bestI = -1, bestN = 0, secondN = 0
            for i in pts {
                var m = 0
                for t in tokens(items[i].rel) where ft.contains(t) && (docFreq[t] ?? 0) * 2 <= pts.count + 1 { m += 1 }
                if m <= 0 { continue }
                let f = fitScale(items[i], pick.scaleOf[i], C)
                if f <= 0 { continue }
                let tail = Double(D) - f * Double(items[i].lastMs)
                if tail < -Double(SourceVersion.tolMs(D)) || tail > Double(tailLooseMs) { continue }
                if m > bestN { secondN = bestN; bestN = m; bestI = i } else if m > secondN { secondN = m }
            }
            if bestI >= 0 && bestN >= 2 && bestN > secondN {
                let f = fitScale(items[bestI], pick.scaleOf[bestI], C)
                pick.item = bestI; pick.level = 1; pick.scale = f; pick.proven = true; pick.score = 50 + Double(bestN)
                pick.why = String(format: "nível 1: %d token(s) raros de release coincidem, fps compatível (contentor %d), duração-fim %.0f s", bestN, C, (Double(D) - f * Double(items[bestI].lastMs)) / 1000.0)
                return pick
            }
        }

        // NÍVEL 2
        var best = -1e9
        var bestItem = -1
        var bestScale = 1.0
        var bestWhy = ""
        var keys: [[Int]] = []
        for i in pts {
            let k = grp[i] >= 0 && sub[i] >= 0 ? [grp[i], sub[i]] : [-1 - i, 0]
            if !keys.contains(where: { $0[0] == k[0] && $0[1] == k[1] }) { keys.append(k) }
        }
        var rawEnd = [Double](repeating: 0, count: keys.count)
        for q in 0..<keys.count {
            let key = keys[q]
            var e: [Double] = []
            for i in 0..<n {
                let inKey = key[0] >= 0 ? (grp[i] == key[0] && sub[i] == key[1]) : (i == -1 - key[0])
                if inKey && items[i].lastMs > 0 { e.append(Double(items[i].lastMs)) }
            }
            e.sort()
            rawEnd[q] = e.isEmpty ? 0 : e[e.count / 2]
        }
        let durSc = durScores(D, ctr.lastChapterMs, keys, rawEnd)
        for (qk, key) in keys.enumerated() {
            var members = 0
            var anyPt = false, anyOther = false
            var mem: [Int] = []
            for i in 0..<n {
                let inKey = key[0] >= 0 ? (grp[i] == key[0] && sub[i] == key[1]) : (i == -1 - key[0])
                if !inKey { continue }
                members += 1
                mem.append(i)
                if items[i].pt { anyPt = true } else { anyOther = true }
            }
            var cls = 0
            for i in mem where pick.classOf[i] != 0 { cls = pick.classOf[i] }
            var declared = false
            if cls == 0 {
                var v24 = 0, v25 = 0
                for i in mem { let c = HeaderInfo.fpsClassOf(items[i].fps); if c == 24 { v24 += 1 } else if c == 25 { v25 += 1 } }
                cls = v24 > v25 ? 24 : (v25 > v24 ? 25 : 0)
                declared = cls != 0
            }
            let compat = C > 0 && cls == C
            var f = 1.0
            var needScale = false
            for i in mem where pick.scaleOf[i] > 0 { f = pick.scaleOf[i]; break }
            if abs(f - 1.0) > 0.0015 { needScale = true }
            var ends: [Double] = []
            for i in mem { let ff = pick.scaleOf[i] > 0 ? pick.scaleOf[i] : 1.0; ends.append(ff * Double(items[i].lastMs)) }
            ends.sort()
            let medEnd = ends.isEmpty ? 0 : ends[ends.count / 2]
            _ = medEnd
            let dur = durSc[qk]
            var agree = 0
            for i in mem {
                let ff = pick.scaleOf[i] > 0 ? pick.scaleOf[i] : f
                let tl = Double(D) - ff * Double(items[i].lastMs)
                let fits = D < SourceVersion.minRealMs || items[i].lastMs <= 0 || (tl >= -Double(SourceVersion.tolMs(D)) && tl <= Double(tailLooseMs))
                let mc = pick.classOf[i] != 0 ? pick.classOf[i] : HeaderInfo.fpsClassOf(items[i].fps)
                let fpsOk = C == 0 || mc == 0 || mc == C || abs(ff - 1.0) > 0.0015
                if fits && fpsOk { agree += 1 }
            }
            let eff = Double(agree) + 0.5 * Double(members - agree)
            let score = wMembers * eff + (anyPt && anyOther ? wBoth : 0) + (compat ? wFps : 0) + dur - (needScale ? penScale : 0)
            var bi = -1
            var bq = -1e9
            for i in mem {
                let it = items[i]
                if !it.pt { continue }
                let q = (it.hash ? 5.0 : 0) + Double(it.cues.count) / 10000.0 + (it.variant == 0 ? 0.02 : 0) - 0.001 * Double(it.rank)
                if q > bq { bq = q; bi = i }
            }
            if bi < 0 { continue }
            if score > best || (score == best && bestItem >= 0 && items[bi].rank < items[bestItem].rank) {
                best = score; bestItem = bi; bestScale = needScale ? f : 1.0
                bestWhy = String(format: "nível 2: %@ membros=%d PT+outra=%@ fps(classe %d%@, contentor %d)=%@ duração=%.1f escala=%.5f", key[0] >= 0 ? "g\(key[0])/s\(key[1])" : "sem grupo", members, anyPt && anyOther ? "true" : "false", cls, declared ? " declarada" : "", C, compat ? "true" : "false", dur, f)
            }
        }
        if bestItem >= 0 {
            pick.item = bestItem; pick.level = 2; pick.scale = bestScale
            pick.proven = pick.scaleOf[bestItem] > 0 || abs(bestScale - 1.0) <= 0.0015
            pick.score = best; pick.why = bestWhy
        }
        return pick
    }
}
