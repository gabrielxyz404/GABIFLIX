import Foundation

/// O que se sabe de um ficheiro de vídeo só pelo CABEÇALHO (porte de HeaderInfo.java; mesmos ficheiros de prova, gerados com ffmpeg no CI): a duração, o fps REAL do vídeo
/// (o do contentor) e as faixas de legendas EMBUTIDAS (qualquer idioma). Puro (bytes -> números). 0 = não se sabe.
struct HeaderInfo {
    struct Sub { var lang = ""; var codec = ""; var text = false; var forced = false }
    var durationMs: Int64 = 0
    var fpsMilli = 0
    /// MKV: início do último capítulo (ms; 0 = não há) e quantos há
    var lastChapterStartMs: Int64 = 0
    var chapters = 0
    var container = ""
    var subs: [Sub] = []

    var embeddedSubs: Int { subs.count }
    var embeddedTextSubs: Int { subs.filter { $0.text }.count }
    var subLangs: String { subs.map { $0.lang.isEmpty ? "und" : $0.lang }.joined(separator: ",") }
    var fpsClass: Int { HeaderInfo.fpsClassOf(fpsMilli) }

    /// 24 = ritmo do filme (23,976/24 e o telecine NTSC 29,97/30/47,95/59,94/60: razão 1,0), 25 = PAL (25/50), 0 = desconhecida
    static func fpsClassOf(_ milli: Int) -> Int {
        if milli <= 0 { return 0 }
        for r in [23976, 24000, 29970, 30000, 47952, 48000, 59940, 60000] where near(milli, r) { return 24 }
        for r in [25000, 50000] where near(milli, r) { return 25 }
        return 0
    }
    private static func near(_ v: Int, _ ref: Int) -> Bool { abs(v - ref) <= max(25, ref / 600) }

    static func fpsFromFrameNs(_ ns: Int64) -> Int {
        if ns <= 0 { return 0 }
        let f = 1e9 / Double(ns)
        if f < 5 || f > 241 { return 0 }
        return Int((f * 1000).rounded())
    }

    static func parse(_ d: [UInt8], _ len0: Int? = nil) -> HeaderInfo {
        var h = HeaderInfo()
        let len = min(len0 ?? d.count, d.count)
        if len < 12 { return h }
        h.durationMs = HeaderDuration.parse(d, len)
        if d[0] == 0x1A && d[1] == 0x45 && d[2] == 0xDF && d[3] == 0xA3 { h.container = "mkv"; mkv(d, len, &h) }
        else { mp4(d, len, &h); if h.durationMs > 0 || h.fpsMilli > 0 || !h.subs.isEmpty { h.container = "mp4" } }
        return h
    }

    mutating func merge(_ o: HeaderInfo) {
        if durationMs == 0 { durationMs = o.durationMs }
        if fpsMilli == 0 { fpsMilli = o.fpsMilli }
        if container.isEmpty { container = o.container }
        if subs.isEmpty { subs = o.subs }
    }

    // ---------- EBML ----------
    private static func idLen(_ b: UInt8) -> Int { let v = Int(b); for i in 0..<4 where (v & (0x80 >> i)) != 0 { return i + 1 }; return 0 }
    private static func readId(_ d: [UInt8], _ p: Int, _ len: Int) -> Int64 {
        if p >= len { return -1 }
        let n = idLen(d[p])
        if n == 0 || p + n > len { return -1 }
        var v: Int64 = 0
        for i in 0..<n { v = (v << 8) | Int64(d[p + i]) }
        return v
    }
    private static func readSize(_ d: [UInt8], _ p: Int, _ len: Int) -> (Int64, Int)? {
        if p >= len { return nil }
        let b = Int(d[p])
        var n = 1
        while n <= 8 && (b & (0x80 >> (n - 1))) == 0 { n += 1 }
        if n > 8 || p + n > len { return nil }
        let mask = (0x80 >> (n - 1)) - 1
        var v = Int64(b & mask)
        var allOnes = (b & mask) == mask
        if n > 1 { for i in 1..<n { let x = Int(d[p + i]); v = (v << 8) | Int64(x); if x != 0xFF { allOnes = false } } }
        return (allOnes ? -1 : v, n)
    }
    private static func uint(_ d: [UInt8], _ p: Int, _ n: Int) -> Int64 { var v: Int64 = 0; for i in 0..<min(n, 8) { v = (v << 8) | Int64(d[p + i]) }; return v }
    private static func str(_ d: [UInt8], _ p: Int, _ n: Int) -> String {
        var e = p + n
        while e > p && d[e - 1] == 0 { e -= 1 }
        return String(decoding: d[p..<e], as: UTF8.self)
    }

    private static func mkv(_ d: [UInt8], _ len: Int, _ h: inout HeaderInfo) {
        var p = 0
        while p < len {
            let id = readId(d, p, len)
            if id < 0 { return }
            let il = idLen(d[p])
            guard let sz = readSize(d, p + il, len) else { return }
            let body = p + il + sz.1
            if id == 0x1A45DFA3 { if sz.0 < 0 { return }; p = Int(min(Int64(Int32.max), Int64(body) + sz.0)); continue }
            if id == 0x18538067 { p = body; continue }
            if id == 0x1F43B675 { return }
            if sz.0 < 0 { return }
            let end = Int64(body) + sz.0
            if id == 0x1654AE6B { tracks(d, body, Int(min(Int64(len), end)), &h); if end > Int64(len) { return }; p = Int(end); continue }
            if id == 0x1043A770 { chapters(d, body, Int(min(Int64(len), end)), &h, 0); if end > Int64(len) { return }; p = Int(end); continue }
            if end > Int64(len) { return }
            p = Int(end)
        }
    }

    private static func chapters(_ d: [UInt8], _ p0: Int, _ end: Int, _ h: inout HeaderInfo, _ depth: Int) {
        var p = p0
        while p < end && depth < 6 {
            let id = readId(d, p, end)
            if id < 0 { return }
            let il = idLen(d[p])
            guard let sz = readSize(d, p + il, end), sz.0 >= 0 else { return }
            let body = p + il + sz.1
            let e = Int(min(Int64(end), Int64(body) + sz.0))
            if id == 0x45B9 || id == 0xB6 { chapters(d, body, e, &h, depth + 1) }
            else if id == 0x91 && Int64(body) + sz.0 <= Int64(end) { let ms = uint(d, body, Int(sz.0)) / 1_000_000; if ms > h.lastChapterStartMs { h.lastChapterStartMs = ms }; h.chapters += 1 }
            if Int64(body) + sz.0 > Int64(end) { return }
            p = body + Int(sz.0)
        }
    }

    private static func tracks(_ d: [UInt8], _ p0: Int, _ end: Int, _ h: inout HeaderInfo) {
        var p = p0
        while p < end {
            let id = readId(d, p, end)
            if id < 0 { return }
            let il = idLen(d[p])
            guard let sz = readSize(d, p + il, end), sz.0 >= 0 else { return }
            let body = p + il + sz.1
            let e = Int(min(Int64(end), Int64(body) + sz.0))
            if id == 0xAE { trackEntry(d, body, e, &h) }
            if Int64(body) + sz.0 > Int64(end) { return }
            p = body + Int(sz.0)
        }
    }

    private static func trackEntry(_ d: [UInt8], _ p0: Int, _ end: Int, _ h: inout HeaderInfo) {
        var type: Int64 = 0, defDur: Int64 = 0
        var lang = "", lang2 = "", codec = ""
        var forced = false
        var p = p0
        while p < end {
            let id = readId(d, p, end)
            if id < 0 { break }
            let il = idLen(d[p])
            guard let sz = readSize(d, p + il, end), sz.0 >= 0 else { break }
            let body = p + il + sz.1, n = Int(sz.0)
            if body + n > end { break }
            switch id {
            case 0x83: type = uint(d, body, n)
            case 0x23E383: defDur = uint(d, body, n)
            case 0x22B59C: lang = str(d, body, n)
            case 0x22B59D: lang2 = str(d, body, n)
            case 0x86: codec = str(d, body, n)
            case 0x55AA: forced = uint(d, body, n) != 0
            default: break
            }
            p = body + n
        }
        if type == 1 { if h.fpsMilli == 0 { h.fpsMilli = fpsFromFrameNs(defDur) } }
        else if type == 17 {
            var s = Sub()
            s.lang = !lang.isEmpty ? lang : !lang2.isEmpty ? String(lang2.split(separator: "-").first ?? "eng") : "eng"
            s.codec = codec
            let c = codec.uppercased()
            s.text = c.hasPrefix("S_TEXT") || c == "S_VTT" || c.hasPrefix("D_WEBVTT")
            s.forced = forced
            h.subs.append(s)
        }
    }

    // ---------- MP4 ----------
    private static func be32(_ d: [UInt8], _ p: Int) -> Int64 { (Int64(d[p]) << 24) | (Int64(d[p + 1]) << 16) | (Int64(d[p + 2]) << 8) | Int64(d[p + 3]) }
    private static func be64(_ d: [UInt8], _ p: Int) -> Int64 { (be32(d, p) << 32) | be32(d, p + 4) }
    private static func tag(_ d: [UInt8], _ p: Int, _ t: String) -> Bool { Array(d[p..<p + 4]) == Array(t.utf8) }

    private static func mp4(_ d: [UInt8], _ len: Int, _ h: inout HeaderInfo) {
        var p = 0
        while p + 8 <= len {
            var sz = be32(d, p)
            var hdr = 8
            if sz == 1 { if p + 16 > len { return }; sz = be64(d, p + 8); hdr = 16 }
            if tag(d, p + 4, "moov") { moov(d, p + hdr, Int(min(Int64(len), sz == 0 ? Int64(len) : Int64(p) + sz)), &h); return }
            if sz < Int64(hdr) { return }
            p = Int(min(Int64(Int32.max), Int64(p) + sz))
        }
    }

    private static func moov(_ d: [UInt8], _ p0: Int, _ end: Int, _ h: inout HeaderInfo) {
        var p = p0
        while p + 8 <= end {
            let sz = be32(d, p)
            if sz < 8 { return }
            let e = Int(min(Int64(end), Int64(p) + sz))
            if tag(d, p + 4, "trak") { trak(d, p + 8, e, &h) }
            let np = Int64(p) + sz
            if np > Int64(Int32.max) { return }
            p = Int(np)
        }
    }

    private static func trak(_ d: [UInt8], _ p: Int, _ end: Int, _ h: inout HeaderInfo) {
        var ts: Int64 = 0
        var handler = "", codec = ""
        var samples: Int64 = 0, ticks: Int64 = 0
        var stsdCodec: UInt32 = 0
        var q = p
        while q + 8 <= end {
            let sz = be32(d, q)
            if sz < 8 { break }
            let e = Int(min(Int64(end), Int64(q) + sz))
            if tag(d, q + 4, "mdia") {
                var r = q + 8
                while r + 8 <= e {
                    let s2 = be32(d, r)
                    if s2 < 8 { break }
                    let e2 = Int(min(Int64(e), Int64(r) + s2))
                    if tag(d, r + 4, "mdhd") && r + 8 + 24 <= e2 {
                        let b = r + 8
                        if d[b] == 1 && b + 32 <= e2 { ts = be32(d, b + 20) } else if b + 20 <= e2 { ts = be32(d, b + 12) }
                    } else if tag(d, r + 4, "hdlr") && r + 8 + 12 <= e2 {
                        handler = String(decoding: d[(r + 16)..<(r + 20)], as: UTF8.self)
                    } else if tag(d, r + 4, "minf") {
                        let st = stbl(d, r + 8, e2, &stsdCodec)
                        samples = st.0; ticks = st.1
                    }
                    let nr = Int64(r) + s2
                    if nr > Int64(Int32.max) { break }
                    r = Int(nr)
                }
            }
            let nq = Int64(q) + sz
            if nq > Int64(Int32.max) { break }
            q = Int(nq)
        }
        if stsdCodec != 0 {
            codec = String(decoding: [UInt8(stsdCodec >> 24), UInt8((stsdCodec >> 16) & 255), UInt8((stsdCodec >> 8) & 255), UInt8(stsdCodec & 255)], as: UTF8.self)
        }
        if handler == "vide" {
            if h.fpsMilli == 0 && samples > 1 && ticks > 0 && ts > 0 {
                let f = Double(samples) * Double(ts) / Double(ticks)
                if f >= 5 && f <= 241 { h.fpsMilli = Int((f * 1000).rounded()) }
            }
        } else if handler == "sbtl" || handler == "subt" || handler == "text" || handler == "clcp" {
            if handler != "clcp" {
                var s = Sub()
                s.lang = "und"; s.codec = codec
                s.text = codec == "tx3g" || codec == "wvtt" || codec == "stpp" || handler == "text"
                h.subs.append(s)
            }
        }
    }

    private static func stbl(_ d: [UInt8], _ p0: Int, _ end: Int, _ stsdCodec: inout UInt32) -> (Int64, Int64) {
        var samples: Int64 = 0, ticks: Int64 = 0
        var p = p0
        while p + 8 <= end {
            let sz = be32(d, p)
            if sz < 8 { break }
            let e = Int(min(Int64(end), Int64(p) + sz))
            if tag(d, p + 4, "stbl") {
                var r = p + 8
                while r + 8 <= e {
                    let s2 = be32(d, r)
                    if s2 < 8 { break }
                    let e2 = Int(min(Int64(e), Int64(r) + s2))
                    if tag(d, r + 4, "stsd") && r + 8 + 8 + 8 <= e2 { stsdCodec = UInt32(truncatingIfNeeded: be32(d, r + 8 + 8 + 4)) }
                    else if tag(d, r + 4, "stts") && r + 8 + 8 <= e2 {
                        let n = be32(d, r + 8 + 4)
                        var q = r + 8 + 8
                        var i: Int64 = 0
                        while i < n && q + 8 <= e2 { let c = be32(d, q), dl = be32(d, q + 4); samples += c; ticks += c * dl; i += 1; q += 8 }
                    }
                    let nr = Int64(r) + s2
                    if nr > Int64(Int32.max) { break }
                    r = Int(nr)
                }
            }
            let np = Int64(p) + sz
            if np > Int64(Int32.max) { break }
            p = Int(np)
        }
        return (samples, ticks)
    }
}
