import Foundation

/// A duração de um ficheiro de vídeo lida só do CABEÇALHO (porte de HeaderDuration.java; mesmos vetores): MKV/WebM (EBML: Segment > Info > Duration) e MP4/MOV (moov > mvhd).
/// Puro (bytes -> ms; 0 = não se sabe). Num MP4 com o moov no fim, mp4MoovOffset diz onde o pedir (Range).
enum HeaderDuration {
    static let headBytes = 128 * 1024, moovBytes = 16 * 1024

    static func parse(_ d: [UInt8], _ len0: Int? = nil) -> Int64 {
        let len = min(len0 ?? d.count, d.count)
        if len < 12 { return 0 }
        let ms: Int64 = (d[0] == 0x1A && d[1] == 0x45 && d[2] == 0xDF && d[3] == 0xA3) ? mkv(d, len) : mp4(d, len)
        return ms > 0 && ms < 24 * 3_600_000 ? ms : 0
    }

    // ---------- MKV ----------
    private static func idLen(_ b: UInt8) -> Int {
        let v = Int(b)
        for i in 0..<4 where (v & (0x80 >> i)) != 0 { return i + 1 }
        return 0
    }

    private static func readId(_ d: [UInt8], _ p: Int, _ len: Int) -> Int64 {
        if p >= len { return -1 }
        let n = idLen(d[p])
        if n == 0 || p + n > len { return -1 }
        var v: Int64 = 0
        for i in 0..<n { v = (v << 8) | Int64(d[p + i]) }
        return v
    }

    /// (tamanho (-1 = desconhecido), bytes do campo)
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

    private static func mkv(_ d: [UInt8], _ len: Int) -> Int64 {
        var p = 0
        while p < len {
            let id = readId(d, p, len)
            if id < 0 { return 0 }
            let il = idLen(d[p])
            guard let sz = readSize(d, p + il, len) else { return 0 }
            let body = p + il + sz.1
            if id == 0x1A45DFA3 { p = Int(min(Int64(Int32.max), Int64(body) + sz.0)); continue }
            if id == 0x18538067 { p = body; continue }
            if id == 0x1549A966 { return info(d, body, Int(min(Int64(len), Int64(body) + max(0, sz.0)))) }
            if id == 0x1F43B675 { return 0 }
            if sz.0 < 0 || Int64(body) + sz.0 > Int64(len) { return 0 }
            p = Int(Int64(body) + sz.0)
        }
        return 0
    }

    private static func info(_ d: [UInt8], _ start: Int, _ end: Int) -> Int64 {
        var p = start
        var scale: Int64 = 1_000_000
        var dur = -1.0
        while p < end {
            let id = readId(d, p, end)
            if id < 0 { break }
            let il = idLen(d[p])
            guard let sz = readSize(d, p + il, end), sz.0 >= 0 else { break }
            let body = p + il + sz.1, n = Int(sz.0)
            if body + n > end { break }
            if id == 0x2AD7B1 {
                var v: Int64 = 0
                for i in 0..<n { v = (v << 8) | Int64(d[body + i]) }
                if v > 0 { scale = v }
            } else if id == 0x4489 {
                if n == 4 {
                    let bits = (UInt32(d[body]) << 24) | (UInt32(d[body + 1]) << 16) | (UInt32(d[body + 2]) << 8) | UInt32(d[body + 3])
                    dur = Double(Float(bitPattern: bits))
                } else if n == 8 {
                    var v: UInt64 = 0
                    for i in 0..<8 { v = (v << 8) | UInt64(d[body + i]) }
                    dur = Double(bitPattern: v)
                }
            }
            p = body + n
        }
        return dur > 0 ? SourceVersion.jround(dur * Double(scale) / 1_000_000.0) : 0
    }

    // ---------- MP4 ----------
    private static func be32(_ d: [UInt8], _ p: Int) -> Int64 { (Int64(d[p]) << 24) | (Int64(d[p + 1]) << 16) | (Int64(d[p + 2]) << 8) | Int64(d[p + 3]) }
    private static func be64(_ d: [UInt8], _ p: Int) -> Int64 { (be32(d, p) << 32) | be32(d, p + 4) }
    private static func isT(_ d: [UInt8], _ p: Int, _ t: String) -> Bool {
        let u = Array(t.utf8)
        return d[p] == u[0] && d[p + 1] == u[1] && d[p + 2] == u[2] && d[p + 3] == u[3]
    }

    private static func mp4(_ d: [UInt8], _ len: Int) -> Int64 {
        var p = 0
        while p + 8 <= len {
            var sz = be32(d, p)
            var hdr = 8
            if sz == 1 { if p + 16 > len { return 0 }; sz = be64(d, p + 8); hdr = 16 }
            if isT(d, p + 4, "moov") { return mvhdIn(d, p + hdr, sz == 0 ? len : Int(min(Int64(len), Int64(p) + sz))) }
            if sz < Int64(hdr) { return 0 }
            p = Int(min(Int64(Int32.max), Int64(p) + sz))
        }
        return 0
    }

    private static func mvhdIn(_ d: [UInt8], _ start: Int, _ end: Int) -> Int64 {
        var p = start
        while p + 8 <= end {
            let sz = be32(d, p)
            if sz < 8 { return 0 }
            if isT(d, p + 4, "mvhd") {
                let b = p + 8
                if b + 4 > end { return 0 }
                let ts: Int64, du: Int64
                if d[b] == 1 {
                    if b + 32 > end { return 0 }
                    ts = be32(d, b + 20); du = be64(d, b + 24)
                } else {
                    if b + 20 > end { return 0 }
                    ts = be32(d, b + 12); du = be32(d, b + 16)
                }
                return ts > 0 ? SourceVersion.jround(Double(du) * 1000.0 / Double(ts)) : 0
            }
            p += Int(min(Int64(Int32.max), sz))
        }
        return 0
    }

    /// MP4 sem moov no início: onde deve estar (a caixa a seguir ao mdat); -1 = não é MP4 / não se sabe
    static func mp4MoovOffset(_ d: [UInt8], _ len0: Int? = nil) -> Int64 {
        let len = min(len0 ?? d.count, d.count)
        if len < 16 || !isT(d, 4, "ftyp") { return -1 }
        var p: Int64 = 0
        while p + 8 <= Int64(len) {
            let q = Int(p)
            var sz = be32(d, q)
            var hdr: Int64 = 8
            if sz == 1 { if q + 16 > len { return -1 }; sz = be64(d, q + 8); hdr = 16 }
            if isT(d, q + 4, "moov") { return -1 }
            if sz < hdr { return -1 }
            if isT(d, q + 4, "mdat") { return sz == 0 ? -1 : p + sz }
            p += sz
        }
        return -1
    }
}
