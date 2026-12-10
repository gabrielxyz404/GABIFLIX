// AudioOnlyRange: porte para Swift do módulo Java (android/.../audiorange/). Descarrega SÓ os pacotes de áudio de uma janela [t0, t1] de um filme remoto
// (MKV/WebM ou MP4/MOV por HTTP Range) e escreve um Matroska mínimo com a faixa de áudio mais leve (na língua original); o VLCKit descodifica esse ficheiro
// local para o mesmo WAV mono 16 kHz de sempre. Foundation puro: nada de VLCKit aqui (compila e testa-se no Linux e no macOS).
// A lógica (escolha da faixa, percurso dos Clusters, Cues, bisseção, MP4, escrita do ficheiro mínimo) é a do Java, passo a passo: os dois dão o MESMO ficheiro, byte a byte.
import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

// MARK: - erros e origem de bytes

struct ARError: Error, CustomStringConvertible {
    let msg: String
    var unsupported = false
    var noRange = false
    var budget = false
    init(_ m: String, unsupported: Bool = false, noRange: Bool = false, budget: Bool = false) { msg = m; self.unsupported = unsupported; self.noRange = noRange; self.budget = budget }
    var description: String { msg }
}

protocol ARRangeSource: AnyObject {
    func length() throws -> Int
    func read(_ off: Int, _ len: Int) throws -> [UInt8]
}

/// contadores de bytes e de pedidos à volta de outra origem
final class ARCounting: ARRangeSource {
    private let inner: ARRangeSource
    private let lock = NSLock()
    private var b = 0, r = 0
    private var maxReqs = Int.max
    init(_ s: ARRangeSource) { inner = s }
    var bytes: Int { lock.lock(); defer { lock.unlock() }; return b }
    var requests: Int { lock.lock(); defer { lock.unlock() }; return r }
    func setMaxRequests(_ m: Int) { lock.lock(); maxReqs = m; lock.unlock() }
    func length() throws -> Int { try inner.length() }
    func read(_ off: Int, _ len: Int) throws -> [UInt8] {
        lock.lock(); r += 1; let over = r > maxReqs; lock.unlock()
        if over { throw ARError("pedidos a mais", budget: true) }
        let d = try inner.read(off, len)
        lock.lock(); b += d.count; lock.unlock()
        return d
    }
}

/// HTTP(S) Range por URLSession (síncrono: quem chama corre em fio de fundo). Nunca regista o endereço (a chave dos addons vai no caminho).
final class ARHttpSource: ARRangeSource {
    private let url: URL
    private var len = -1
    private let lock = NSLock()
    private let session: URLSession
    init(_ url: URL) {
        self.url = url
        let c = URLSessionConfiguration.ephemeral
        c.timeoutIntervalForRequest = 30
        c.httpMaximumConnectionsPerHost = 8
        c.requestCachePolicy = .reloadIgnoringLocalCacheData
        session = URLSession(configuration: c)
    }
    private func fetch(_ range: String) throws -> (Int, [String: String], [UInt8]) {
        var req = URLRequest(url: url)
        req.setValue(range, forHTTPHeaderField: "Range")
        req.setValue("identity", forHTTPHeaderField: "Accept-Encoding")
        var out: (Int, [String: String], [UInt8])? = nil
        var err: Error? = nil
        let sem = DispatchSemaphore(value: 0)
        let t = session.dataTask(with: req) { d, resp, e in
            if let h = resp as? HTTPURLResponse {
                var hs: [String: String] = [:]
                for (k, v) in h.allHeaderFields { hs[String(describing: k).lowercased()] = String(describing: v) }
                out = (h.statusCode, hs, [UInt8](d ?? Data()))
            } else { err = e ?? ARError("sem resposta HTTP") }
            sem.signal()
        }
        t.resume()
        sem.wait()
        if let e = err { throw e }
        return out!
    }
    func length() throws -> Int {
        lock.lock(); let l = len; lock.unlock()
        if l >= 0 { return l }
        var last: Error = ARError("sem tamanho")
        for _ in 0..<3 {
            do {
                let (code, hs, _) = try fetch("bytes=0-0")
                if code == 200 { throw ARError("o servidor ignorou o Range (200)", noRange: true) }
                if code != 206 { throw ARError("HTTP \(code)") }
                guard let cr = hs["content-range"], let i = cr.lastIndex(of: "/"), let n = Int(cr[cr.index(after: i)...].trimmingCharacters(in: .whitespaces)) else { throw ARError("sem Content-Range") }
                lock.lock(); len = n; lock.unlock()
                return n
            } catch let e as ARError where e.noRange { throw e }
            catch { last = error }
        }
        throw last
    }
    func read(_ off: Int, _ n: Int) throws -> [UInt8] {
        if n <= 0 { return [] }
        var last: Error = ARError("leitura falhou")
        for a in 0..<3 {
            do {
                let (code, _, d) = try fetch("bytes=\(off)-\(off + n - 1)")
                if code == 416 { return [] }
                if code == 200 && off > 0 { throw ARError("o servidor ignorou o Range (200)", noRange: true) }
                if code != 206 && code != 200 {
                    if code >= 500 || code == 429 { throw ARError("HTTP \(code)") }
                    throw ARError("HTTP \(code)", noRange: true)
                }
                return d.count > n ? Array(d[0..<n]) : d
            } catch let e as ARError where e.noRange { throw e }
            catch { last = error; Thread.sleep(forTimeInterval: 0.25 * Double(a + 1)) }
        }
        throw last
    }
}

/// origem sobre um ficheiro local (testes)
final class ARFileSource: ARRangeSource {
    private let h: FileHandle
    private let size: Int
    private let lock = NSLock()
    init(path: String) throws {
        guard let fh = FileHandle(forReadingAtPath: path) else { throw ARError("não abre \(path)") }
        h = fh
        size = Int(fh.seekToEndOfFile())
    }
    func length() throws -> Int { size }
    func read(_ off: Int, _ len: Int) throws -> [UInt8] {
        lock.lock(); defer { lock.unlock() }
        if off >= size { return [] }
        h.seek(toFileOffset: UInt64(off))
        return [UInt8](h.readData(ofLength: min(len, size - off)))
    }
}

// MARK: - janela de leitura

final class ARWin {
    let src: ARRangeSource
    let fileLen: Int
    private var buf = [UInt8](repeating: 0, count: 4096)
    private var bo = 0, bl = 0
    private var ws = 0
    init(_ s: ARRangeSource, _ len: Int) { src = s; fileLen = len }
    var end: Int { ws + bl }
    func has(_ off: Int, _ n: Int) -> Bool { bl > 0 && off >= ws && off + n <= ws + bl }
    func need(_ off: Int, _ nIn: Int, _ fetch: Int) throws {
        var n = nIn
        if off + n > fileLen { n = max(0, fileLen - off) }
        if n <= 0 { throw ARError("fim do ficheiro em \(off)") }
        if has(off, n) { return }
        let to = min(fileLen, off + max(n, fetch))
        if bl > 0 && off >= ws && off <= end {
            let from = end
            append(try src.read(from, to - from))
            if !has(off, n) { throw ARError("leitura curta em \(from)") }
        } else {
            bo = 0; bl = 0; ws = off
            append(try src.read(off, to - off))
            if !has(off, n) { throw ARError("leitura curta em \(off)") }
        }
    }
    private func append(_ d: [UInt8]) {
        if bo > 0 && bo + bl + d.count > buf.count {
            buf.replaceSubrange(0..<bl, with: buf[bo..<(bo + bl)])
            bo = 0
        }
        if bo + bl + d.count > buf.count { buf.append(contentsOf: [UInt8](repeating: 0, count: max(buf.count, bo + bl + d.count - buf.count))) }
        buf.replaceSubrange((bo + bl)..<(bo + bl + d.count), with: d)
        bl += d.count
    }
    func dropBefore(_ off: Int) {
        if bl == 0 || off <= ws { return }
        let cut = min(off, end) - ws
        bo += cut; bl -= cut; ws += cut
        if bl == 0 { bo = 0 }
    }
    func u8(_ off: Int) -> Int { Int(buf[bo + off - ws]) }
    func copy(_ off: Int, _ n: Int) -> [UInt8] { Array(buf[(bo + off - ws)..<(bo + off - ws + n)]) }
    func uint(_ off: Int, _ n: Int) -> Int {
        var v = 0
        for i in 0..<n { v = v << 8 | u8(off + i) }
        return v
    }
}

// MARK: - EBML

enum EB {
    static let EBML = 0x1A45DFA3, DOCTYPE = 0x4282, SEGMENT = 0x18538067, SEEKHEAD = 0x114D9B74, SEEK = 0x4DBB, SEEKID = 0x53AB, SEEKPOS = 0x53AC,
        INFO = 0x1549A966, TIMESCALE = 0x2AD7B1, DURATION = 0x4489, TRACKS = 0x1654AE6B, TRACKENTRY = 0xAE, TRACKNUMBER = 0xD7, TRACKUID = 0x73C5,
        TRACKTYPE = 0x83, CODECID = 0x86, CODECPRIVATE = 0x63A2, LANGUAGE = 0x22B59C, LANGBCP = 0x22B59D, NAME = 0x536E, FLAGDEFAULT = 0x88,
        FLAGFORCED = 0x55AA, FLAGORIGINAL = 0x55AE, FLAGCOMMENTARY = 0x55AF, FLAGHEARING = 0x55AB, FLAGVISUAL = 0x55AC, FLAGENABLED = 0xB9,
        FLAGLACING = 0x9C, DEFAULTDUR = 0x23E383, AUDIO = 0xE1, SAMPFREQ = 0xB5, CHANNELS = 0x9F,
        CODECDELAY = 0x56AA, SEEKPREROLL = 0x56BB, CONTENTENCODINGS = 0x6D80, CONTENTENCODING = 0x6240, CONTENTENCRYPTION = 0x5035,
        CUES = 0x1C53BB6B, CUEPOINT = 0xBB, CUETIME = 0xB3, CUETRACKPOS = 0xB7, CUECLUSTERPOS = 0xF1, CUEREL = 0xF0,
        CLUSTER = 0x1F43B675, CTS = 0xE7, SIMPLEBLOCK = 0xA3, BLOCKGROUP = 0xA0, BLOCK = 0xA1, TAGS = 0x1254C367, ATTACHMENTS = 0x1941A469,
        CHAPTERS = 0x1043A770, VOID = 0xEC, CRC32 = 0xBF

    static func level1(_ id: Int) -> Bool {
        id == CLUSTER || id == CUES || id == TAGS || id == ATTACHMENTS || id == CHAPTERS || id == SEEKHEAD || id == INFO || id == TRACKS
    }
    static func idLen(_ b0: Int) -> Int { b0 >= 0x80 ? 1 : b0 >= 0x40 ? 2 : b0 >= 0x20 ? 3 : b0 >= 0x10 ? 4 : 0 }
    static func sizeLen(_ b0: Int) -> Int {
        if b0 == 0 { return 0 }
        var n = 1, m = 0x80
        while b0 & m == 0 { n += 1; m >>= 1 }
        return n
    }

    struct Hdr {
        var pos = 0, dataStart = 0, size = 0, id = 0, hdrLen = 0
        var end: Int { size < 0 ? -1 : dataStart + size }
        var total: Int { size < 0 ? -1 : hdrLen + size }
    }

    static func hdr(_ w: ARWin, _ pos: Int, _ fetch: Int) throws -> Hdr {
        try w.need(pos, 12, fetch)
        let b0 = w.u8(pos)
        let il = idLen(b0)
        if il == 0 { throw ARError("ID EBML inválido em \(pos)") }
        let avail = min(w.end, w.fileLen) - pos
        if avail < il + 1 { throw ARError("cabeçalho cortado em \(pos)") }
        let id = w.uint(pos, il)
        let s0 = w.u8(pos + il)
        let sl = sizeLen(s0)
        if sl == 0 || avail < il + sl { throw ARError("tamanho EBML inválido em \(pos)") }
        var v = s0 & (0xff >> sl)
        var allOnes = v == (0xff >> sl)
        if sl > 1 { for i in 1..<sl { let c = w.u8(pos + il + i); v = v << 8 | c; if c != 0xff { allOnes = false } } }
        var h = Hdr()
        h.pos = pos; h.id = id; h.hdrLen = il + sl; h.dataStart = pos + il + sl
        h.size = allOnes ? -1 : v
        return h
    }

    static func children(_ b: [UInt8], _ from: Int, _ to: Int, _ v: (Int, Int, Int) throws -> Void) rethrows {
        var p = from
        while p < to {
            let il = idLen(Int(b[p]))
            if il == 0 || p + il >= to { return }
            var id = 0
            for i in 0..<il { id = id << 8 | Int(b[p + i]) }
            let s0 = Int(b[p + il])
            let sl = sizeLen(s0)
            if sl == 0 || p + il + sl > to { return }
            var sz = s0 & (0xff >> sl)
            var ones = sz == (0xff >> sl)
            if sl > 1 { for i in 1..<sl { let c = Int(b[p + il + i]); sz = sz << 8 | c; if c != 0xff { ones = false } } }
            let ds = p + il + sl
            if ones { sz = to - ds }
            if ds + sz > to { sz = to - ds }
            try v(id, ds, sz)
            p = ds + sz
        }
    }

    static func uintOf(_ b: [UInt8], _ off: Int, _ n: Int) -> Int {
        var v = 0
        for i in 0..<min(n, 8) { v = v << 8 | Int(b[off + i]) }
        return v
    }
    static func floatOf(_ b: [UInt8], _ off: Int, _ n: Int) -> Double {
        if n == 4 { return Double(Float(bitPattern: UInt32(truncatingIfNeeded: uintOf(b, off, 4)))) }
        if n == 8 { return Double(bitPattern: UInt64(bitPattern: Int64(truncatingIfNeeded: uintOf(b, off, 8)))) }
        return 0
    }
    static func strOf(_ b: [UInt8], _ off: Int, _ n: Int) -> String {
        var e = off + n
        while e > off && b[e - 1] == 0 { e -= 1 }
        return String(decoding: b[off..<e], as: UTF8.self)
    }

    // escrita
    static func sizeBytes(_ v: Int) -> Int {
        var n = 1
        while n < 8 { if v < (1 << (7 * n)) - 1 { return n }; n += 1 }
        return 8
    }
    static func writeId(_ o: inout [UInt8], _ id: Int) {
        let n = id > 0xFFFFFF ? 4 : id > 0xFFFF ? 3 : id > 0xFF ? 2 : 1
        var i = n - 1
        while i >= 0 { o.append(UInt8((id >> (8 * i)) & 0xff)); i -= 1 }
    }
    static func writeSize(_ o: inout [UInt8], _ v: Int) {
        let n = sizeBytes(v)
        o.append(UInt8(((1 << (8 - n)) | (v >> (8 * (n - 1)))) & 0xff))
        var i = n - 2
        while i >= 0 { o.append(UInt8((v >> (8 * i)) & 0xff)); i -= 1 }
    }
    static func element(_ o: inout [UInt8], _ id: Int, _ data: [UInt8]) {
        writeId(&o, id); writeSize(&o, data.count); o.append(contentsOf: data)
    }
    static func uintBytes(_ v: Int) -> [UInt8] {
        var n = 1
        while n < 8 && (UInt64(bitPattern: Int64(v)) >> UInt64(8 * n)) != 0 { n += 1 }
        return (0..<n).map { UInt8((UInt64(bitPattern: Int64(v)) >> UInt64(8 * (n - 1 - $0))) & 0xff) }
    }
    static func uintElement(_ o: inout [UInt8], _ id: Int, _ v: Int) { element(&o, id, uintBytes(v)) }
    static func floatElement(_ o: inout [UInt8], _ id: Int, _ v: Double) {
        let x = v.bitPattern
        element(&o, id, (0..<8).map { UInt8((x >> UInt64(8 * (7 - $0))) & 0xff) })
    }
    static func strElement(_ o: inout [UInt8], _ id: Int, _ s: String) { element(&o, id, Array(s.utf8)) }
}

// MARK: - faixas e escolha

final class ARTrack {
    var id = 0
    var codec = "outro", codecId = "", lang = "", name = ""
    var def = false, forced = false, commentary = false, original = false, impaired = false, enabled = true, encrypted = false
    var channels = 2
    var rate = 48000.0
    var mkvExtra: [UInt8] = []
    var codecPrivate: [UInt8]? = nil
    var defaultDurNs = 0
    var codecDelayNs = 0
    var estKbps = 0.0

    static func lang3(_ l: String?) -> String {
        guard let l = l else { return "" }
        var s = l.trimmingCharacters(in: .whitespaces).lowercased()
        if let i = s.firstIndex(where: { $0 == "-" || $0 == "_" }), i != s.startIndex { s = String(s[s.startIndex..<i]) }
        switch s {
        case "pt", "por", "ptb": return "por"
        case "en", "eng": return "eng"
        case "es", "spa": return "spa"
        case "fr", "fre", "fra": return "fra"
        case "de", "ger", "deu": return "deu"
        case "it", "ita": return "ita"
        case "ja", "jpn": return "jpn"
        case "ko", "kor": return "kor"
        case "zh", "chi", "zho", "cmn": return "zho"
        case "ru", "rus": return "rus"
        case "nl", "dut", "nld": return "nld"
        case "sv", "swe": return "swe"
        case "da", "dan": return "dan"
        case "no", "nor", "nob": return "nor"
        case "fi", "fin": return "fin"
        case "pl", "pol": return "pol"
        case "tr", "tur": return "tur"
        case "ar", "ara": return "ara"
        case "he", "heb": return "heb"
        case "hi", "hin": return "hin"
        case "cs", "cze", "ces": return "ces"
        case "el", "gre", "ell": return "ell"
        case "hu", "hun": return "hun"
        case "ro", "rum", "ron": return "ron"
        case "uk", "ukr": return "ukr"
        case "th", "tha": return "tha"
        case "und", "mul", "zxx", "": return ""
        default: return s
        }
    }

    func looksLikeExtra() -> Bool {
        if commentary || impaired { return true }
        let n = name.lowercased()
        if n.contains("comment") || n.contains("descri") || n.contains("audio desc") || n.contains("isolated") || n.contains("narrat") || n.contains("trivia") || n.contains("karaoke") { return true }
        // \bad\b
        let parts = n.split(whereSeparator: { !($0.isLetter || $0.isNumber || $0 == "_") })
        return parts.contains("ad")
    }

    var describe: String {
        "#\(id) \(codec) \(channels)ch \(lang.isEmpty ? "und" : lang)\(name.isEmpty ? "" : " \"\(name)\"") ~\(Int(estKbps))kbps\(def ? " padrão" : "")\(commentary ? " comentário" : "")"
    }
}

enum ARCodecs {
    static func fromMkv(_ id: String) -> String {
        let c = id.uppercased()
        if c.hasPrefix("A_AAC") { return "aac" }
        if c == "A_AC3" || c.hasPrefix("A_AC3/") { return "ac3" }
        if c == "A_EAC3" { return "eac3" }
        if c.hasPrefix("A_DTS") { return "dts" }
        if c == "A_TRUEHD" || c == "A_MLP" { return "truehd" }
        if c == "A_OPUS" { return "opus" }
        if c == "A_FLAC" { return "flac" }
        if c.hasPrefix("A_VORBIS") { return "vorbis" }
        if c == "A_MPEG/L3" { return "mp3" }
        if c.hasPrefix("A_MPEG/L") { return "mp2" }
        if c.hasPrefix("A_PCM") { return "pcm" }
        if c == "A_ALAC" { return "alac" }
        return "outro"
    }

    static func estKbps(_ codec: String, _ ch: Int, _ rate: Double) -> Double {
        let c = max(1, ch)
        let surround = c <= 2 ? 1.0 : c <= 6 ? 2.0 : 3.5
        _ = surround
        let sur = c <= 2 ? 1.0 : c <= 6 ? 2.6 : 3.5
        switch codec {
        case "opus": return c <= 2 ? 96 : Double(96 + 40 * (c - 2))
        case "aac": return c <= 2 ? 128 : Double(128 + 64 * (c - 2))
        case "mp3", "mp2": return 160
        case "vorbis": return c <= 2 ? 128 : 256
        case "ac3": return c <= 2 ? 192 : 448
        case "eac3": return c <= 2 ? 192 : 640
        case "flac": return 700.0 * Double(c) * max(1, rate / 48000)
        case "alac": return 700.0 * Double(c)
        case "dts": return c <= 2 ? 768 : 1509 * (c <= 6 ? 1 : 1.2)
        case "truehd": return 3500 * sur / 2.6
        case "pcm": return rate * 16 * Double(c) / 1000.0
        default: return 2000
        }
    }

    static func choose(_ all: [ARTrack], _ p: ARPolicy) -> ARTrack? {
        var ok: [ARTrack] = []
        for t in all where t.enabled && !t.encrypted && t.codec != "outro" && (p.codecs == nil || p.codecs!.contains(t.codec)) { ok.append(t) }
        if ok.isEmpty { return nil }
        var main = ok.filter { !$0.looksLikeExtra() }
        if main.isEmpty { main = ok }
        var want = ARTrack.lang3(p.preferLang)
        if want.isEmpty {
            var pick: ARTrack? = main.first(where: { $0.original })
            if pick == nil { pick = main.first(where: { $0.def }) }
            if pick == nil { pick = main[0] }
            want = ARTrack.lang3(pick!.lang)
        }
        var cand = main.filter { want.isEmpty || ARTrack.lang3($0.lang) == want || ARTrack.lang3($0.lang).isEmpty }
        if cand.isEmpty { cand = main }
        var best: ARTrack? = nil
        for t in cand {
            if best == nil || t.estKbps < best!.estKbps - 1e-9 || (abs(t.estKbps - best!.estKbps) < 1e-9 && t.def && !best!.def) { best = t }
        }
        return best
    }
}

// MARK: - política, bloco, resultado

struct ARPolicy {
    var preRollMs = 600, postRollMs = 150
    var readAhead = 512
    var aheadFactor = 1.5
    var mergeGapBytes = 4096
    var cueSlackMs = 1000
    var threads = 4
    var codecs: Set<String>? = nil
    var preferLang: String? = nil
    var maxRequests = 6000
    var maxAudioBytes = 64 << 20
    var maxHoleMs = 1500
}

struct ARBlk {
    var ticks = 0
    var flags = 0
    var payload: [UInt8] = []
    var groupExtra: [UInt8]? = nil
}

struct ARStats { var segments = 0, blocksSeen = 0, audioBlocks = 0; var viaCues = false }

struct ARDesc {
    var codecId = ""
    var codecPrivate: [UInt8]? = nil
    var extra: [UInt8]? = nil
    var channels = 2
    var rate = 48000.0
    var scaleNs = 1_000_000
}

protocol ARDemux: AnyObject {
    var name: String { get }
    var audioTracks: [ARTrack] { get }
    var durationMs: Int { get }
    var scaleNs: Int { get }
    func collect(_ tr: ARTrack, _ t0: Int, _ t1: Int, _ pol: ARPolicy, _ cancel: ARCancel, _ st: inout ARStats) throws -> [ARBlk]
    func desc(_ t: ARTrack) -> ARDesc
    func ticksToUs(_ t: Int) -> Int
}

final class ARCancel {
    private let l = NSLock()
    private var f = false
    var value: Bool { get { l.lock(); defer { l.unlock() }; return f } set { l.lock(); f = newValue; l.unlock() } }
}

// MARK: - Matroska

final class ARMkv: ARDemux {
    let src: ARRangeSource
    let len: Int
    var segStart = 0, segEnd = 0
    var scaleNsV = 1_000_000
    var durTicks = -1.0
    var audio: [ARTrack] = []
    var video = Set<Int>()
    var cuesAbs = -1, firstCluster = -1
    var webm = false
    var cueT: [Int] = [], cueCl: [Int] = [], cueRel: [Int] = []
    var cuesLoaded = false
    var seek: [Int: Int] = [:]
    private let lock = NSLock()

    private init(_ s: ARRangeSource, _ l: Int) { src = s; len = l }

    var name: String { webm ? "webm" : "mkv" }
    var audioTracks: [ARTrack] { audio }
    var scaleNs: Int { scaleNsV }
    var durationMs: Int { durTicks < 0 ? -1 : Int(durTicks * Double(scaleNsV) / 1e6) }
    func ticksToUs(_ t: Int) -> Int { t * scaleNsV / 1000 }
    func msToTicks(_ ms: Int) -> Int { ms * 1_000_000 / scaleNsV }

    static func open(_ src: ARRangeSource, _ len: Int) throws -> ARMkv {
        let m = ARMkv(src, len)
        let w = ARWin(src, len)
        let e = try EB.hdr(w, 0, 32768)
        if e.id != EB.EBML || e.size < 0 { throw ARError("não é Matroska/WebM", unsupported: true) }
        let eh = try readAll(w, e)
        var doc = ""
        EB.children(eh, 0, eh.count) { id, off, sz in if id == EB.DOCTYPE { doc = EB.strOf(eh, off, sz) } }
        m.webm = doc == "webm"
        var pos = e.end
        let s = try EB.hdr(w, pos, 4096)
        if s.id != EB.SEGMENT { throw ARError("sem Segment", unsupported: true) }
        m.segStart = s.dataStart
        m.segEnd = s.size < 0 ? len : min(len, s.end)
        pos = m.segStart
        var haveTracks = false, haveInfo = false
        while pos < m.segEnd {
            let h = try EB.hdr(w, pos, 4096)
            if h.size < 0 && h.id != EB.CLUSTER { break }
            if h.id == EB.CLUSTER { m.firstCluster = h.pos; break }
            switch h.id {
            case EB.SEEKHEAD: m.parseSeekHead(try readAll(w, h))
            case EB.INFO: m.parseInfo(try readAll(w, h)); haveInfo = true
            case EB.TRACKS: m.parseTracks(try readAll(w, h)); haveTracks = true
            case EB.CUES: if m.cuesAbs < 0 { m.cuesAbs = h.pos }
            default: break
            }
            pos = h.end
        }
        if !haveTracks, let p = m.seek[EB.TRACKS] {
            let h = try EB.hdr(w, m.segStart + p, 4096)
            if h.id == EB.TRACKS && h.size >= 0 { m.parseTracks(try readAll(w, h)); haveTracks = true }
        }
        if !haveInfo, let p = m.seek[EB.INFO] {
            let h = try EB.hdr(w, m.segStart + p, 4096)
            if h.id == EB.INFO && h.size >= 0 { m.parseInfo(try readAll(w, h)) }
        }
        if m.cuesAbs < 0, let p = m.seek[EB.CUES] { m.cuesAbs = m.segStart + p }
        if !haveTracks { throw ARError("sem Tracks", unsupported: true) }
        if m.firstCluster < 0 {
            if let p = m.seek[EB.CLUSTER] { m.firstCluster = m.segStart + p } else { m.firstCluster = m.segStart }
        }
        return m
    }

    private static func readAll(_ w: ARWin, _ h: EB.Hdr) throws -> [UInt8] {
        if h.size < 0 || h.size > (64 << 20) { throw ARError("elemento grande demais (\(h.size))", unsupported: true) }
        if h.size == 0 { return [] }
        try w.need(h.dataStart, h.size, h.size)
        return w.copy(h.dataStart, h.size)
    }

    private func parseSeekHead(_ b: [UInt8]) {
        EB.children(b, 0, b.count) { id, off, sz in
            if id != EB.SEEK { return }
            var v0 = -1, v1 = -1
            EB.children(b, off, off + sz) { i2, o2, s2 in
                if i2 == EB.SEEKID { v0 = EB.uintOf(b, o2, s2) } else if i2 == EB.SEEKPOS { v1 = EB.uintOf(b, o2, s2) }
            }
            if v0 >= 0 && v1 >= 0 && seek[v0] == nil { seek[v0] = v1 }
        }
    }

    private func parseInfo(_ b: [UInt8]) {
        EB.children(b, 0, b.count) { id, off, sz in
            if id == EB.TIMESCALE { scaleNsV = max(1, EB.uintOf(b, off, sz)) } else if id == EB.DURATION { durTicks = EB.floatOf(b, off, sz) }
        }
    }

    private static func containsId(_ b: [UInt8], _ from: Int, _ to: Int, _ want: Int) -> Bool {
        var r = false
        EB.children(b, from, to) { id, off, sz in
            if id == want { r = true } else if id == EB.CONTENTENCODING { if containsId(b, off, off + sz, want) { r = true } }
        }
        return r
    }

    private func parseTracks(_ b: [UInt8]) {
        EB.children(b, 0, b.count) { id, off, sz in
            if id != EB.TRACKENTRY { return }
            let t = ARTrack()
            var type = 0
            var extra: [UInt8] = []
            EB.children(b, off, off + sz) { i2, o2, s2 in
                switch i2 {
                case EB.TRACKNUMBER: t.id = EB.uintOf(b, o2, s2)
                case EB.TRACKTYPE: type = EB.uintOf(b, o2, s2)
                case EB.CODECID: t.codecId = EB.strOf(b, o2, s2)
                case EB.CODECPRIVATE: t.codecPrivate = Array(b[o2..<(o2 + s2)])
                case EB.LANGUAGE: if t.lang.isEmpty { t.lang = EB.strOf(b, o2, s2) }
                case EB.LANGBCP: t.lang = EB.strOf(b, o2, s2)
                case EB.NAME: t.name = EB.strOf(b, o2, s2)
                case EB.FLAGDEFAULT: t.def = EB.uintOf(b, o2, s2) != 0
                case EB.FLAGFORCED: t.forced = EB.uintOf(b, o2, s2) != 0
                case EB.FLAGORIGINAL: t.original = EB.uintOf(b, o2, s2) != 0
                case EB.FLAGCOMMENTARY: t.commentary = EB.uintOf(b, o2, s2) != 0
                case EB.FLAGHEARING, EB.FLAGVISUAL: if EB.uintOf(b, o2, s2) != 0 { t.impaired = true }
                case EB.FLAGENABLED: t.enabled = EB.uintOf(b, o2, s2) != 0
                case EB.DEFAULTDUR: t.defaultDurNs = EB.uintOf(b, o2, s2)
                case EB.AUDIO:
                    EB.children(b, o2, o2 + s2) { i3, o3, s3 in
                        if i3 == EB.SAMPFREQ { t.rate = EB.floatOf(b, o3, s3) } else if i3 == EB.CHANNELS { t.channels = EB.uintOf(b, o3, s3) }
                    }
                    EB.element(&extra, EB.AUDIO, Array(b[o2..<(o2 + s2)]))
                case EB.CODECDELAY, EB.SEEKPREROLL:
                    if i2 == EB.CODECDELAY { t.codecDelayNs = EB.uintOf(b, o2, s2) }
                    EB.element(&extra, i2, Array(b[o2..<(o2 + s2)]))
                case EB.CONTENTENCODINGS:
                    if ARMkv.containsId(b, o2, o2 + s2, EB.CONTENTENCRYPTION) { t.encrypted = true }
                    EB.element(&extra, i2, Array(b[o2..<(o2 + s2)]))
                default: break
                }
            }
            if type == 1 { video.insert(t.id) }
            if type != 2 { return }
            t.codec = ARCodecs.fromMkv(t.codecId)
            t.mkvExtra = extra
            t.estKbps = ARCodecs.estKbps(t.codec, t.channels, t.rate)
            audio.append(t)
        }
    }

    func loadCues() -> Bool {
        lock.lock(); defer { lock.unlock() }
        if cuesLoaded { return !cueT.isEmpty }
        cuesLoaded = true
        if cuesAbs < 0 { return false }
        do {
            let w = ARWin(src, len)
            let h = try EB.hdr(w, cuesAbs, 64)
            if h.id != EB.CUES || h.size <= 0 || h.size > (64 << 20) { return false }
            let b = try ARMkv.readAll(w, h)
            var a0: [Int] = [], a1: [Int] = [], a2: [Int] = []
            EB.children(b, 0, b.count) { id, off, sz in
                if id != EB.CUEPOINT { return }
                var v0 = -1, v1 = -1, v2 = -1
                EB.children(b, off, off + sz) { i2, o2, s2 in
                    if i2 == EB.CUETIME { v0 = EB.uintOf(b, o2, s2) }
                    else if i2 == EB.CUETRACKPOS && v1 < 0 {
                        EB.children(b, o2, o2 + s2) { i3, o3, s3 in
                            if i3 == EB.CUECLUSTERPOS { v1 = EB.uintOf(b, o3, s3) } else if i3 == EB.CUEREL { v2 = EB.uintOf(b, o3, s3) }
                        }
                    }
                }
                if v0 < 0 || v1 < 0 { return }
                a0.append(v0); a1.append(segStart + v1); a2.append(v2)
            }
            if a0.isEmpty { return false }
            let idx = (0..<a0.count).sorted { (x, y) in
                if a0[x] != a0[y] { return a0[x] < a0[y] }
                if a1[x] != a1[y] { return a1[x] < a1[y] }
                if a2[x] != a2[y] { return a2[x] < a2[y] }
                return x < y
            }
            cueT = idx.map { a0[$0] }; cueCl = idx.map { a1[$0] }; cueRel = idx.map { a2[$0] }
            return true
        } catch {
            cueT = []; cueCl = []; cueRel = []
            return false
        }
    }

    // percurso
    private struct Cl { var abs = 0, dataStart = 0, end = -1, ts = -1 }
    private struct Seg { var cl = Cl(); var start = 0; var end = -1 }

    private func readCluster(_ w: ARWin, _ abs: Int) throws -> Cl {
        let h = try EB.hdr(w, abs, 96)
        if h.id != EB.CLUSTER { throw ARError("sem Cluster em \(abs)") }
        var c = Cl()
        c.abs = abs; c.dataStart = h.dataStart; c.end = h.end
        var p = h.dataStart
        var i = 0
        while i < 6 && p < len {
            let k = try EB.hdr(w, p, 96)
            if k.id == EB.CTS { try w.need(k.dataStart, k.size, 96); c.ts = w.uint(k.dataStart, k.size); break }
            if k.id != EB.VOID && k.id != EB.CRC32 && k.id != 0xA7 && k.id != 0xAB { break }
            p = k.end
            i += 1
        }
        if c.ts < 0 { throw ARError("Cluster sem Timestamp em \(abs)") }
        return c
    }

    private func bisect(_ w: ARWin, _ tTicks: Int, _ cancel: ARCancel) throws -> Cl {
        var loPos = firstCluster, hiPos = segEnd
        var best = try readCluster(w, firstCluster)
        if best.ts >= tTicks { return best }
        var hiT = durTicks > 0 ? durTicks : -1
        var it = 0
        while it < 14 && hiPos - loPos > (768 << 10) {
            if cancel.value { throw ARError("cancelado") }
            var mid: Int
            if hiT > Double(best.ts) {
                let frac = min(0.98, max(0.02, Double(tTicks - best.ts) / (hiT - Double(best.ts))))
                mid = loPos + Int(Double(hiPos - loPos) * frac)
            } else { mid = loPos + (hiPos - loPos) / 2 }
            if let c = try findClusterFrom(w, mid, hiPos) {
                if c.ts <= tTicks { best = c; loPos = c.abs + 1 } else { hiPos = c.abs; hiT = Double(c.ts) }
            } else { hiPos = mid }
            it += 1
        }
        var i = 0
        while i < 64 && best.end > 0 && best.end + 16 < len {
            if cancel.value { throw ARError("cancelado") }
            let nx = try EB.hdr(w, best.end, 96)
            if nx.id != EB.CLUSTER { break }
            let c = try readCluster(w, best.end)
            if c.ts > tTicks { break }
            best = c
            i += 1
        }
        return best
    }

    private func findClusterFrom(_ w: ARWin, _ from: Int, _ limit: Int) throws -> Cl? {
        var pos = from
        var round = 0
        while round < 6 && pos < limit {
            let n = min(384 * 1024, limit - pos)
            if n < 16 { return nil }
            try w.need(pos, n, n)
            var p = pos
            while p + 16 < pos + n {
                if w.u8(p) == 0x1F && w.u8(p + 1) == 0x43 && w.u8(p + 2) == 0xB6 && w.u8(p + 3) == 0x75 {
                    if let c = try? readCluster(w, p) {
                        if c.end > 0 && c.end + 8 < len {
                            guard let nx = try? EB.hdr(ARWin(src, len), c.end, 32), EB.level1(nx.id) else { p += 1; continue }
                        }
                        return c
                    }
                }
                p += 1
            }
            pos += n - 16
            round += 1
        }
        return nil
    }

    private func plan(_ w: ARWin, _ tLo: Int, _ tHi: Int, _ pol: ARPolicy, _ cancel: ARCancel) throws -> [Seg] {
        var segs: [Seg] = []
        if loadCues() {
            let nCues = cueT.count
            var i0 = 0
            let want = tLo - msToTicks(pol.cueSlackMs)
            var lo = 0, hi = nCues - 1
            while lo <= hi { let mid = (lo + hi) >> 1; if cueT[mid] <= want { i0 = mid; lo = mid + 1 } else { hi = mid - 1 } }
            var pts: [(Int, Int)] = []
            var i = i0
            while i < nCues && cueT[i] <= tHi {
                if let l = pts.last, l.0 == cueCl[i] && l.1 == cueRel[i] { i += 1; continue }
                pts.append((cueCl[i], cueRel[i]))
                i += 1
            }
            if pts.isEmpty { pts.append((cueCl[i0], cueRel[i0])) }
            var cls: [Int: Cl] = [:]
            for p in pts {
                var c: Cl
                if let x = cls[p.0] { c = x } else { c = try readCluster(w, p.0); cls[p.0] = c }
                let start = p.1 >= 0 ? c.dataStart + p.1 : c.dataStart
                if let l = segs.last, start <= l.start { continue }
                var s = Seg(); s.cl = c; s.start = start
                if !segs.isEmpty { segs[segs.count - 1].end = start }
                segs.append(s)
            }
            if segs[0].cl.ts > tLo && i0 > 0 { throw ARError("Cues incoerentes") }
            return segs
        }
        let c = try bisect(w, tLo - msToTicks(1500), cancel)
        var s = Seg(); s.cl = c; s.start = c.dataStart
        segs.append(s)
        return segs
    }

    func collect(_ tr: ARTrack, _ t0Ms: Int, _ t1Ms: Int, _ pol: ARPolicy, _ cancel: ARCancel, _ st: inout ARStats) throws -> [ARBlk] {
        let tLo = msToTicks(max(0, t0Ms - pol.preRollMs)), tHi = msToTicks(t1Ms + pol.postRollMs)
        let pw = ARWin(src, len)
        let segs = try plan(pw, tLo, tHi, pol, cancel)
        st.segments = segs.count
        st.viaCues = !cueT.isEmpty
        let th = max(1, min(pol.threads, segs.count))
        var outs = [[ARBlk]](repeating: [], count: segs.count)
        var errs = [Error?](repeating: nil, count: segs.count)
        var seen = 0, auds = 0
        let lk = NSLock()
        if th == 1 {
            for (i, s) in segs.enumerated() {
                var sn = 0
                outs[i] = try walk(s, tr, tLo, tHi, pol, cancel, &sn)
                seen += sn; auds += outs[i].count
            }
        } else {
            let sem = DispatchSemaphore(value: th)
            let grp = DispatchGroup()
            let q = DispatchQueue(label: "audiorange", attributes: .concurrent)
            for (i, s) in segs.enumerated() {
                sem.wait()
                if cancel.value { sem.signal(); break }
                grp.enter()
                q.async {
                    var sn = 0
                    do {
                        let r = try self.walk(s, tr, tLo, tHi, pol, cancel, &sn)
                        lk.lock(); outs[i] = r; seen += sn; auds += r.count; lk.unlock()
                    } catch {
                        lk.lock(); errs[i] = error; lk.unlock()
                        cancel.value = true
                    }
                    sem.signal(); grp.leave()
                }
            }
            grp.wait()
            for e in errs { if let e = e { throw e } }
        }
        st.blocksSeen += seen; st.audioBlocks += auds
        var all: [ARBlk] = outs.flatMap { $0 }
        // ordenação estável por tempo (como o Java: List.sort é estável)
        let order = all.indices.sorted { (x, y) in all[x].ticks != all[y].ticks ? all[x].ticks < all[y].ticks : x < y }
        all = order.map { all[$0] }
        var r: [ARBlk] = []
        for b in all {
            if let p = r.last, p.ticks == b.ticks, p.payload == b.payload { continue }
            r.append(b)
        }
        return r
    }

    private func walk(_ seg: Seg, _ tr: ARTrack, _ tLo: Int, _ tHi: Int, _ pol: ARPolicy, _ cancel: ARCancel, _ seen: inout Int) throws -> [ARBlk] {
        var out: [ARBlk] = []
        let w = ARWin(src, len)
        var pos = seg.start
        var clTs = seg.cl.ts, clEnd = seg.cl.end
        var inCl = true
        var probe = max(256, pol.readAhead)
        var grpEw = -1.0
        var aud = 0
        while !cancel.value {
            if seg.end >= 0 && pos >= seg.end { break }
            if pos >= segEnd { break }
            w.dropBefore(pos)
            let h = try EB.hdr(w, pos, probe)
            if inCl && EB.level1(h.id) { inCl = false }
            if !inCl {
                if h.id == EB.CLUSTER { inCl = true; clTs = -1; clEnd = h.end; pos = h.dataStart; continue }
                if h.size < 0 { break }
                pos = h.end
                continue
            }
            if h.size < 0 { throw ARError("elemento de tamanho desconhecido dentro do Cluster em \(pos)") }
            if h.id == EB.CTS {
                try w.need(h.dataStart, h.size, probe)
                clTs = w.uint(h.dataStart, h.size)
                pos = h.end
            } else if h.id == EB.SIMPLEBLOCK || h.id == EB.BLOCKGROUP {
                seen += 1
                let grp = h.id == EB.BLOCKGROUP
                var bd = h.dataStart, be = h.end
                if grp {
                    let peek = min(h.size, 64)
                    try w.need(h.dataStart, peek, probe)
                    var q = h.dataStart
                    let lim = h.dataStart + peek
                    var found = false
                    while q < lim {
                        guard let k = try? EB.hdr(w, q, 16) else { break }
                        if k.id == EB.BLOCK && k.size >= 0 { bd = k.dataStart; be = k.end; found = true; break }
                        if k.size < 0 { break }
                        q = k.end
                    }
                    if !found {
                        if h.size > 65536 { pos = h.end; continue }
                        try w.need(h.dataStart, h.size, h.size)
                        var q2 = h.dataStart
                        while q2 < h.end {
                            let k = try EB.hdr(w, q2, 16)
                            if k.id == EB.BLOCK && k.size >= 0 { bd = k.dataStart; be = k.end; found = true; break }
                            q2 = k.end
                        }
                        if !found { pos = h.end; continue }
                    }
                }
                try w.need(bd, min(be - bd, 12), probe)
                let tl = EB.sizeLen(w.u8(bd))
                if tl == 0 { throw ARError("faixa inválida no bloco em \(bd)") }
                try w.need(bd, tl + 3, probe)
                var trk = w.u8(bd) & (0xff >> tl)
                if tl > 1 { for i in 1..<tl { trk = trk << 8 | w.u8(bd + i) } }
                let rel = Int(Int16(truncatingIfNeeded: (w.u8(bd + tl) << 8) | w.u8(bd + tl + 1)))
                let flags = w.u8(bd + tl + 2)
                let ticks = (clTs < 0 ? 0 : clTs) + rel
                if trk == tr.id {
                    if ticks > tHi { break }
                    if ticks >= tLo {
                        let fs = grp ? h.pos : bd, fe = grp ? h.end : be
                        try w.need(fs, fe - fs, (fe - fs) + probe)
                        var b = ARBlk()
                        b.ticks = ticks; b.flags = flags
                        b.payload = w.copy(bd + tl + 3, be - (bd + tl + 3))
                        if grp {
                            var ex: [UInt8] = []
                            var q = h.dataStart
                            while q < h.end {
                                let k = try EB.hdr(w, q, 16)
                                if k.id != EB.BLOCK && k.size >= 0 { EB.element(&ex, k.id, w.copy(k.dataStart, k.size)) }
                                if k.size < 0 { break }
                                q = k.end
                            }
                            b.groupExtra = ex
                        }
                        out.append(b)
                        aud += h.total
                        pos = h.end
                        if clEnd >= 0 && pos >= clEnd { inCl = false }
                        continue
                    }
                }
                if video.contains(trk) {
                    if aud > 0 {
                        grpEw = grpEw < 0 ? Double(aud) : 0.7 * grpEw + 0.3 * Double(aud)
                        probe = Int(max(Double(pol.readAhead), min(32768.0, pol.aheadFactor * grpEw + 48)))
                    }
                    aud = 0
                } else { aud += h.total }
                pos = h.end
            } else {
                pos = h.end
            }
            if clEnd >= 0 && pos >= clEnd { inCl = false }
        }
        return out
    }

    func desc(_ t: ARTrack) -> ARDesc {
        var d = ARDesc()
        d.codecId = t.codecId; d.codecPrivate = t.codecPrivate; d.extra = t.mkvExtra; d.channels = t.channels; d.rate = t.rate; d.scaleNs = scaleNsV
        if t.codec == "opus" {
            if var cp = d.codecPrivate, cp.count >= 12, cp[0] == 0x4F { cp[10] = 0; cp[11] = 0; d.codecPrivate = cp }
            if let ex = d.extra {
                var o: [UInt8] = []
                EB.children(ex, 0, ex.count) { id, off, sz in if id != EB.CODECDELAY { EB.element(&o, id, Array(ex[off..<(off + sz)])) } }
                d.extra = o
            }
        }
        return d
    }
}

// MARK: - MP4

final class ARMp4: ARDemux {
    static func fcc(_ s: String) -> Int { var v = 0; for u in s.utf8 { v = v << 8 | Int(u) }; return v }
    static let MOOV = fcc("moov"), MVHD = fcc("mvhd"), TRAK = fcc("trak"), TKHD = fcc("tkhd"), EDTS = fcc("edts"), ELST = fcc("elst"), MDIA = fcc("mdia"),
        MDHD = fcc("mdhd"), HDLR = fcc("hdlr"), MINF = fcc("minf"), STBL = fcc("stbl"), STSD = fcc("stsd"), STTS = fcc("stts"), STSC = fcc("stsc"),
        STSZ = fcc("stsz"), STZ2 = fcc("stz2"), STCO = fcc("stco"), CO64 = fcc("co64"), MVEX = fcc("mvex"), SOUN = fcc("soun"), ESDS = fcc("esds"),
        DAC3 = fcc("dac3"), DEC3 = fcc("dec3"), DOPS = fcc("dOps"), DFLA = fcc("dfLa"), MOOF = fcc("moof")

    private struct Box { var pos = 0, dataStart = 0, end = 0, type = 0, hdr = 0 }

    private final class A {
        let t = ARTrack()
        var mediaTs = 48000, movieTs = 1000
        var mediaTime = 0, emptyMovie = 0
        var sttsCount: [Int] = [], sttsDelta: [Int] = [], sttsCum: [Int] = [], sttsTime: [Int] = []
        var totalSamples = 0
        var stscFirst: [Int] = [], stscN: [Int] = []
        var szEntries = 0, szCount = 0, szFixed = 0, szField = 32
        var coEntries = 0, coCount = 0
        var co64 = false
        var cp: [UInt8]? = nil
        var mkvCodecId: String? = nil
        var extra: [UInt8]? = nil
    }

    let src: ARRangeSource
    let len: Int
    private var asList: [A] = []
    private var tracks: [ARTrack] = []
    private var movieTs = 1000, movieDur = -1

    private init(_ s: ARRangeSource, _ l: Int) { src = s; len = l }
    var name: String { "mp4" }
    var audioTracks: [ARTrack] { tracks }
    var durationMs: Int { movieDur < 0 ? -1 : movieDur * 1000 / max(1, movieTs) }
    var scaleNs: Int { 10_000 }
    func ticksToUs(_ t: Int) -> Int { t * 10 }

    private static func box(_ w: ARWin, _ pos: Int, _ limit: Int, _ fetch: Int) throws -> Box {
        try w.need(pos, 16, fetch)
        let avail = min(w.end, w.fileLen) - pos
        if avail < 8 { throw ARError("caixa cortada em \(pos)") }
        var sz = w.uint(pos, 4)
        let type = w.uint(pos + 4, 4)
        var b = Box()
        b.pos = pos; b.type = type; b.hdr = 8
        if sz == 1 {
            if avail < 16 { throw ARError("caixa cortada em \(pos)") }
            sz = w.uint(pos + 8, 8); b.hdr = 16
        } else if sz == 0 { sz = limit - pos }
        if sz < b.hdr || pos + sz > limit + 8 { throw ARError("caixa inválida em \(pos)") }
        b.dataStart = pos + b.hdr
        b.end = min(limit, pos + sz)
        return b
    }

    static func open(_ src: ARRangeSource, _ len: Int) throws -> ARMp4 {
        let m = ARMp4(src, len)
        let w = ARWin(src, len)
        var pos = 0
        var found = false
        while pos + 8 <= len {
            let b = try box(w, pos, len, 16384)
            if b.type == MOOV { try m.parseMoov(w, b); found = true; break }
            if b.type == MOOF { throw ARError("MP4 fragmentado", unsupported: true) }
            pos = b.end
        }
        if !found { throw ARError("sem moov", unsupported: true) }
        if m.asList.isEmpty { throw ARError("sem faixa de áudio compatível", unsupported: true) }
        m.tracks[0].def = true
        return m
    }

    private func parseMoov(_ w: ARWin, _ moov: Box) throws {
        var p = moov.dataStart
        var id = 0
        while p + 8 <= moov.end {
            let b = try ARMp4.box(w, p, moov.end, 8192)
            if b.type == ARMp4.MVEX { throw ARError("MP4 fragmentado (mvex)", unsupported: true) }
            if b.type == ARMp4.MVHD {
                try w.need(b.dataStart, 32, 64)
                let v = w.u8(b.dataStart)
                if v == 1 { movieTs = w.uint(b.dataStart + 20, 4); movieDur = w.uint(b.dataStart + 24, 8) }
                else { movieTs = w.uint(b.dataStart + 12, 4); movieDur = w.uint(b.dataStart + 16, 4) }
            } else if b.type == ARMp4.TRAK {
                let a = A()
                a.movieTs = movieTs
                do {
                    if try parseTrak(w, b, a) {
                        if a.t.id == 0 { id += 1; a.t.id = id }
                        asList.append(a); tracks.append(a.t)
                    }
                } catch let e as ARError where e.unsupported { }
            }
            p = b.end
        }
    }

    private func parseTrak(_ w: ARWin, _ trak: Box, _ a: A) throws -> Bool {
        var p = trak.dataStart
        var audio = false
        while p + 8 <= trak.end {
            let b = try ARMp4.box(w, p, trak.end, 4096)
            if b.type == ARMp4.TKHD {
                try w.need(b.dataStart, 24, 128)
                let v = w.u8(b.dataStart)
                a.t.id = w.uint(b.dataStart + (v == 1 ? 20 : 12), 4)
                a.t.enabled = true
            } else if b.type == ARMp4.EDTS { try parseEdts(w, b, a) }
            else if b.type == ARMp4.MDIA { audio = try parseMdia(w, b, a) }
            p = b.end
        }
        if !audio { return false }
        if a.sttsCount.isEmpty || a.stscFirst.isEmpty || a.coCount == 0 || a.szCount == 0 { throw ARError("tabelas de amostras em falta", unsupported: true) }
        guard let cid = a.mkvCodecId else { throw ARError("codec de áudio não suportado em MP4", unsupported: true) }
        a.t.codecId = cid
        a.t.codecPrivate = a.cp
        a.t.mkvExtra = a.extra ?? []
        a.t.estKbps = ARCodecs.estKbps(a.t.codec, a.t.channels, a.t.rate)
        return true
    }

    private func parseEdts(_ w: ARWin, _ edts: Box, _ a: A) throws {
        var p = edts.dataStart
        while p + 8 <= edts.end {
            let b = try ARMp4.box(w, p, edts.end, 512)
            if b.type == ARMp4.ELST {
                try w.need(b.dataStart, min(b.end - b.dataStart, 4096), 4096)
                let v = w.u8(b.dataStart)
                let n = w.uint(b.dataStart + 4, 4)
                var q = b.dataStart + 8
                var first = true
                var i = 0
                while i < n && q + (v == 1 ? 20 : 12) <= b.end {
                    var dur: Int, mt: Int
                    if v == 1 { dur = w.uint(q, 8); mt = w.uint(q + 8, 8); q += 20 }
                    else { dur = w.uint(q, 4); mt = Int(Int32(truncatingIfNeeded: w.uint(q + 4, 4))); q += 12 }
                    if mt == -1 || mt == 0xFFFFFFFF { if first { a.emptyMovie += dur } }
                    else { a.mediaTime = mt; break }
                    first = false
                    i += 1
                }
            }
            p = b.end
        }
    }

    private func parseMdia(_ w: ARWin, _ mdia: Box, _ a: A) throws -> Bool {
        var p = mdia.dataStart
        var soun = false
        while p + 8 <= mdia.end {
            let b = try ARMp4.box(w, p, mdia.end, 2048)
            if b.type == ARMp4.MDHD {
                try w.need(b.dataStart, 36, 64)
                let v = w.u8(b.dataStart)
                if v == 1 { a.mediaTs = w.uint(b.dataStart + 20, 4); a.t.lang = ARMp4.lang(w.uint(b.dataStart + 32, 2)) }
                else { a.mediaTs = w.uint(b.dataStart + 12, 4); a.t.lang = ARMp4.lang(w.uint(b.dataStart + 20, 2)) }
            } else if b.type == ARMp4.HDLR {
                try w.need(b.dataStart, 12, 64)
                soun = w.uint(b.dataStart + 8, 4) == ARMp4.SOUN
                if !soun { return false }
                let nl = min(b.end - b.dataStart - 24, 200)
                if nl > 0 {
                    try w.need(b.dataStart + 24, nl, 256)
                    let raw = EB.strOf(w.copy(b.dataStart + 24, nl), 0, nl)
                    a.t.name = String(raw.unicodeScalars.filter { $0.value >= 32 && $0.value != 127 }.map { Character($0) })
                }
                if a.t.name.lowercased() == "soundhandler" || a.t.name.hasPrefix("Core Media Audio") || a.t.name == "Sound Media Handler" { a.t.name = "" }
            } else if b.type == ARMp4.MINF {
                if !soun { return false }
                try parseMinf(w, b, a)
            }
            p = b.end
        }
        return soun
    }

    private static func lang(_ packed: Int) -> String {
        if packed == 0 { return "" }
        let c1 = UInt8(((packed >> 10) & 0x1f) + 0x60), c2 = UInt8(((packed >> 5) & 0x1f) + 0x60), c3 = UInt8((packed & 0x1f) + 0x60)
        let s = String(decoding: [c1, c2, c3], as: UTF8.self)
        return s == "und" ? "" : s
    }

    private func parseMinf(_ w: ARWin, _ minf: Box, _ a: A) throws {
        var p = minf.dataStart
        while p + 8 <= minf.end {
            let b = try ARMp4.box(w, p, minf.end, 1024)
            if b.type == ARMp4.STBL { try parseStbl(w, b, a) }
            p = b.end
        }
    }

    private func parseStbl(_ w: ARWin, _ stbl: Box, _ a: A) throws {
        var p = stbl.dataStart
        while p + 8 <= stbl.end {
            let b = try ARMp4.box(w, p, stbl.end, 4096)
            let size = b.end - b.dataStart
            if b.type == ARMp4.STSD {
                try w.need(b.dataStart, min(size, 4096), 4096)
                try parseStsd(w, b, a)
            } else if b.type == ARMp4.STTS {
                if size > (32 << 20) { throw ARError("stts enorme", unsupported: true) }
                try w.need(b.dataStart, size, size)
                let n = w.uint(b.dataStart + 4, 4)
                a.sttsCount = [Int](repeating: 0, count: n); a.sttsDelta = a.sttsCount; a.sttsCum = a.sttsCount; a.sttsTime = a.sttsCount
                var cum = 0, tm = 0
                for i in 0..<n {
                    let c = w.uint(b.dataStart + 8 + 8 * i, 4), d = w.uint(b.dataStart + 12 + 8 * i, 4)
                    a.sttsCount[i] = c; a.sttsDelta[i] = d; a.sttsCum[i] = cum; a.sttsTime[i] = tm
                    cum += c; tm += c * d
                }
                a.totalSamples = cum
            } else if b.type == ARMp4.STSC {
                if size > (32 << 20) { throw ARError("stsc enorme", unsupported: true) }
                try w.need(b.dataStart, size, size)
                let n = w.uint(b.dataStart + 4, 4)
                a.stscFirst = [Int](repeating: 0, count: n); a.stscN = a.stscFirst
                for i in 0..<n { a.stscFirst[i] = w.uint(b.dataStart + 8 + 12 * i, 4); a.stscN[i] = w.uint(b.dataStart + 12 + 12 * i, 4) }
            } else if b.type == ARMp4.STSZ {
                try w.need(b.dataStart, 12, 64)
                a.szFixed = w.uint(b.dataStart + 4, 4)
                a.szCount = w.uint(b.dataStart + 8, 4)
                a.szEntries = b.dataStart + 12; a.szField = 32
            } else if b.type == ARMp4.STZ2 {
                try w.need(b.dataStart, 12, 64)
                a.szField = w.u8(b.dataStart + 7)
                a.szCount = w.uint(b.dataStart + 8, 4)
                a.szEntries = b.dataStart + 12; a.szFixed = 0
                if a.szField != 16 && a.szField != 8 { throw ARError("stz2 de \(a.szField) bits", unsupported: true) }
            } else if b.type == ARMp4.STCO || b.type == ARMp4.CO64 {
                try w.need(b.dataStart, 8, 64)
                a.coCount = w.uint(b.dataStart + 4, 4)
                a.coEntries = b.dataStart + 8; a.co64 = b.type == ARMp4.CO64
            }
            p = b.end
        }
    }

    private func parseStsd(_ w: ARWin, _ stsd: Box, _ a: A) throws {
        let e = stsd.dataStart + 8
        let esz = w.uint(e, 4)
        let type = w.uint(e + 4, 4)
        let d = e + 8 + 6 + 2
        let ver = w.uint(d, 2)
        let ch = w.uint(d + 8, 2)
        let rate = Double(w.uint(d + 16, 4)) / 65536.0
        var hdrLen = 28
        if ver == 1 { hdrLen += 16 } else if ver == 2 { hdrLen += 36 }
        a.t.channels = ch <= 0 ? 2 : ch
        a.t.rate = rate <= 0 ? Double(a.mediaTs) : rate
        let cs = e + 8 + hdrLen
        var ce = e + esz
        a.t.codecId = String(decoding: [UInt8((type >> 24) & 0xff), UInt8((type >> 16) & 0xff), UInt8((type >> 8) & 0xff), UInt8(type & 0xff)], as: UTF8.self)
        if ce > stsd.end { ce = stsd.end }
        try scanAudioChildren(w, a, cs, ce)
        if a.mkvCodecId == nil {
            if type == ARMp4.fcc("ac-3") { a.t.codec = "ac3"; a.mkvCodecId = "A_AC3" }
            else if type == ARMp4.fcc("ec-3") { a.t.codec = "eac3"; a.mkvCodecId = "A_EAC3" }
            else if type == ARMp4.fcc(".mp3") || type == ARMp4.fcc("mp3 ") { a.t.codec = "mp3"; a.mkvCodecId = "A_MPEG/L3" }
            else if type == ARMp4.fcc("dtsc") || type == ARMp4.fcc("dtsh") || type == ARMp4.fcc("dtsl") || type == ARMp4.fcc("dtse") { a.t.codec = "dts"; a.mkvCodecId = "A_DTS" }
        }
        if a.mkvCodecId != nil {
            var au: [UInt8] = []
            EB.floatElement(&au, EB.SAMPFREQ, a.t.rate)
            EB.uintElement(&au, EB.CHANNELS, a.t.channels)
            var ex: [UInt8] = []
            EB.element(&ex, EB.AUDIO, au)
            a.extra = ex
        }
    }

    private func scanAudioChildren(_ w: ARWin, _ a: A, _ cs: Int, _ ce: Int) throws {
        var p = cs
        while p + 8 <= ce {
            try w.need(p, 8, 512)
            let sz = w.uint(p, 4)
            let bt = w.uint(p + 4, 4)
            if sz < 8 || p + sz > ce + 1 { break }
            let dl = sz - 8
            try w.need(p + 8, dl, dl)
            let body = w.copy(p + 8, dl)
            if bt == ARMp4.ESDS { esds(a, body) }
            else if bt == ARMp4.DAC3 { a.t.codec = "ac3"; a.mkvCodecId = "A_AC3" }
            else if bt == ARMp4.DEC3 { a.t.codec = "eac3"; a.mkvCodecId = "A_EAC3" }
            else if bt == ARMp4.DOPS { dops(a, body) }
            else if bt == ARMp4.DFLA && body.count > 4 {
                a.cp = [0x66, 0x4C, 0x61, 0x43] + Array(body[4...])
                a.t.codec = "flac"; a.mkvCodecId = "A_FLAC"
            } else if bt == ARMp4.fcc("wave") {   // QuickTime/MOV: os descritores vêm dentro de "wave"
                try scanAudioChildren(w, a, p + 8, p + sz)
            }
            p += sz
        }
    }

    private func esds(_ a: A, _ b: [UInt8]) {
        var p = 4
        var oti = -1
        var dsi: [UInt8]? = nil
        while p < b.count {
            let tag = Int(b[p]); p += 1
            var l = 0, k = 0
            while p < b.count && k < 4 { let c = Int(b[p]); p += 1; l = l << 7 | (c & 0x7f); k += 1; if c & 0x80 == 0 { break } }
            if tag == 0x03 { p += 3 }
            else if tag == 0x04 { if p < b.count { oti = Int(b[p]) }; p += 13 }
            else if tag == 0x05 { dsi = Array(b[min(p, b.count)..<min(b.count, p + l)]); break }
            else { p += l }
        }
        if oti == 0x40 || oti == 0x66 || oti == 0x67 || oti == 0x68 { a.t.codec = "aac"; a.mkvCodecId = "A_AAC"; a.cp = dsi }
        else if oti == 0x69 || oti == 0x6B { a.t.codec = "mp3"; a.mkvCodecId = "A_MPEG/L3" }
        else if oti == 0xA5 { a.t.codec = "ac3"; a.mkvCodecId = "A_AC3" }
        else if oti == 0xA6 { a.t.codec = "eac3"; a.mkvCodecId = "A_EAC3" }
        else if oti == 0xA9 || oti == 0xAA || oti == 0xAB || oti == 0xAC { a.t.codec = "dts"; a.mkvCodecId = "A_DTS" }
    }

    private func dops(_ a: A, _ b: [UInt8]) {
        if b.count < 11 { return }
        var o: [UInt8] = Array("OpusHead".utf8)
        o.append(1); o.append(b[1]); o.append(0); o.append(0)
        o.append(b[5]); o.append(b[4]); o.append(b[3]); o.append(b[2])
        o.append(b[9]); o.append(b[8]); o.append(b[10])
        if b.count > 11 { o.append(contentsOf: b[11...]) }
        a.cp = o; a.t.codec = "opus"; a.mkvCodecId = "A_OPUS"; a.t.rate = 48000
    }

    func desc(_ t: ARTrack) -> ARDesc {
        let a = of(t)
        var d = ARDesc()
        d.codecId = a.mkvCodecId ?? ""; d.codecPrivate = a.cp; d.extra = a.extra; d.channels = a.t.channels; d.rate = a.t.rate; d.scaleNs = scaleNs
        return d
    }

    private func of(_ t: ARTrack) -> A { asList.first(where: { $0.t === t })! }

    private static func sampleAt(_ a: A, _ dts: Int) -> Int {
        if dts <= 0 { return 0 }
        var lo = 0, hi = a.sttsCount.count - 1, e = 0
        while lo <= hi { let mid = (lo + hi) >> 1; if a.sttsTime[mid] <= dts { e = mid; lo = mid + 1 } else { hi = mid - 1 } }
        let d = max(1, a.sttsDelta[e])
        let k = (dts - a.sttsTime[e]) / d
        return min(a.totalSamples - 1, a.sttsCum[e] + min(k, a.sttsCount[e] - 1))
    }

    private static func dtsOf(_ a: A, _ s: Int) -> Int {
        var lo = 0, hi = a.sttsCount.count - 1, e = 0
        while lo <= hi { let mid = (lo + hi) >> 1; if a.sttsCum[mid] <= s { e = mid; lo = mid + 1 } else { hi = mid - 1 } }
        return a.sttsTime[e] + (s - a.sttsCum[e]) * a.sttsDelta[e]
    }

    func collect(_ tr: ARTrack, _ t0Ms: Int, _ t1Ms: Int, _ pol: ARPolicy, _ cancel: ARCancel, _ st: inout ARStats) throws -> [ARBlk] {
        let a = of(tr)
        let emptyMedia = a.emptyMovie * a.mediaTs / max(1, a.movieTs)
        let lo = (max(0, t0Ms - pol.preRollMs)) * a.mediaTs / 1000 + a.mediaTime - emptyMedia
        let hi = (t1Ms + pol.postRollMs) * a.mediaTs / 1000 + a.mediaTime - emptyMedia
        if hi < 0 { throw ARError("janela antes do início da faixa", unsupported: true) }
        let s0 = ARMp4.sampleAt(a, max(0, lo)), s1 = ARMp4.sampleAt(a, max(0, hi))
        if s1 < s0 { throw ARError("janela sem amostras", unsupported: true) }
        let n = s1 - s0 + 1
        var chunkOf = [Int](repeating: 0, count: n), firstOf = [Int](repeating: 0, count: n)
        do {
            var sample = 0
            let runs = a.stscFirst.count
            var r = 0
            while r < runs {
                let firstChunk = a.stscFirst[r] - 1
                let nextFirst = r + 1 < runs ? a.stscFirst[r + 1] - 1 : a.coCount
                let spc = a.stscN[r]
                let runChunks = max(0, nextFirst - firstChunk)
                let runSamples = runChunks * spc
                if sample + runSamples <= s0 { sample += runSamples; r += 1; continue }
                let k = max(0, (s0 - sample) / max(1, spc))
                var c = firstChunk + k
                var sc = sample + k * spc
                while c < nextFirst && sc <= s1 {
                    for j in 0..<spc {
                        let si = sc + j
                        if si >= s0 && si <= s1 { chunkOf[si - s0] = c; firstOf[si - s0] = sc }
                    }
                    sc += spc; c += 1
                }
                if sc > s1 { break }
                sample += runSamples
                r += 1
            }
        }
        let cMin = chunkOf[0], cMax = chunkOf[n - 1]
        let w = a.co64 ? 8 : 4
        let co = try src.read(a.coEntries + cMin * w, (cMax - cMin + 1) * w)
        if co.count < (cMax - cMin + 1) * w { throw ARError("stco curto") }
        let sz0 = firstOf[0]
        var sizes = [Int](repeating: 0, count: s1 - sz0 + 1)
        if a.szFixed != 0 { for i in 0..<sizes.count { sizes[i] = a.szFixed } }
        else {
            let fw = a.szField / 8
            let sb = try src.read(a.szEntries + sz0 * fw, sizes.count * fw)
            if sb.count < sizes.count * fw { throw ARError("stsz curto") }
            for i in 0..<sizes.count { sizes[i] = EB.uintOf(sb, i * fw, fw) }
        }
        var off = [Int](repeating: 0, count: n), sz = [Int](repeating: 0, count: n)
        for i in 0..<n {
            let si = s0 + i, c = chunkOf[i], cs = firstOf[i]
            var o = EB.uintOf(co, (c - cMin) * w, w)
            var k = cs
            while k < si { o += sizes[k - sz0]; k += 1 }
            off[i] = o; sz[i] = sizes[si - sz0]
        }
        var rng: [[Int]] = []   // [início, fim, primeira, última]
        for i in 0..<n {
            if var last = rng.last, off[i] >= last[0], off[i] - last[1] <= pol.mergeGapBytes, off[i] + sz[i] - last[0] <= (8 << 20) {
                last[1] = max(last[1], off[i] + sz[i]); last[3] = i
                rng[rng.count - 1] = last
            } else { rng.append([off[i], off[i] + sz[i], i, i]) }
        }
        var data = [[UInt8]](repeating: [], count: rng.count)
        let th = max(1, min(pol.threads, rng.count))
        if th == 1 {
            for i in 0..<rng.count { data[i] = try src.read(rng[i][0], rng[i][1] - rng[i][0]) }
        } else {
            let sem = DispatchSemaphore(value: th)
            let grp = DispatchGroup()
            let q = DispatchQueue(label: "audiorange", attributes: .concurrent)
            let lk = NSLock()
            var err: Error? = nil
            for i in 0..<rng.count {
                sem.wait()
                grp.enter()
                q.async {
                    do { let d = try self.src.read(rng[i][0], rng[i][1] - rng[i][0]); lk.lock(); data[i] = d; lk.unlock() }
                    catch { lk.lock(); err = error; lk.unlock() }
                    sem.signal(); grp.leave()
                }
            }
            grp.wait()
            if let e = err { throw e }
        }
        var out: [ARBlk] = []
        for g in 0..<rng.count {
            let r = rng[g]
            for i in r[2]...r[3] {
                let rel = off[i] - r[0]
                if data[g].count < rel + sz[i] { throw ARError("leitura curta de amostra") }
                var b = ARBlk()
                let pts = ARMp4.dtsOf(a, s0 + i) - a.mediaTime + emptyMedia
                b.ticks = Int((Double(pts) * 100000.0 / Double(a.mediaTs)).rounded(.toNearestOrAwayFromZero))
                b.flags = 0x80
                b.payload = Array(data[g][rel..<(rel + sz[i])])
                out.append(b)
            }
        }
        st.segments = rng.count; st.viaCues = true; st.audioBlocks = n
        let order = out.indices.sorted { (x, y) in out[x].ticks != out[y].ticks ? out[x].ticks < out[y].ticks : x < y }
        return order.map { out[$0] }
    }
}

// MARK: - Matroska mínimo

enum ARMiniMkv {
    /// escreve o ficheiro mínimo; devolve o tempo (ticks) do primeiro bloco (o instante 0 do ficheiro)
    static func write(_ d: ARDesc, _ blocks: [ARBlk]) -> (bytes: [UInt8], base: Int) {
        var os: [UInt8] = []
        var eh: [UInt8] = []
        EB.uintElement(&eh, 0x4286, 1)
        EB.uintElement(&eh, 0x42F7, 1)
        EB.uintElement(&eh, 0x42F2, 4)
        EB.uintElement(&eh, 0x42F3, 8)
        EB.strElement(&eh, EB.DOCTYPE, "matroska")
        EB.uintElement(&eh, 0x4287, 4)
        EB.uintElement(&eh, 0x4285, 2)
        EB.element(&os, EB.EBML, eh)
        EB.writeId(&os, EB.SEGMENT)
        os.append(0x01)
        for _ in 0..<7 { os.append(0xff) }
        var info: [UInt8] = []
        EB.uintElement(&info, EB.TIMESCALE, d.scaleNs)
        EB.strElement(&info, 0x4D80, "audiorange")
        EB.strElement(&info, 0x5741, "audiorange")
        EB.element(&os, EB.INFO, info)
        var te: [UInt8] = []
        EB.uintElement(&te, EB.TRACKNUMBER, 1)
        EB.uintElement(&te, EB.TRACKUID, 1)
        EB.uintElement(&te, EB.TRACKTYPE, 2)
        EB.uintElement(&te, EB.FLAGLACING, 0)
        EB.strElement(&te, EB.CODECID, d.codecId)
        if let cp = d.codecPrivate, !cp.isEmpty { EB.element(&te, EB.CODECPRIVATE, cp) }
        var hasAudio = false
        if let ex = d.extra {
            te.append(contentsOf: ex)
            EB.children(ex, 0, ex.count) { id, _, _ in if id == EB.AUDIO { hasAudio = true } }
        }
        if !hasAudio {
            var au: [UInt8] = []
            EB.floatElement(&au, EB.SAMPFREQ, d.rate)
            EB.uintElement(&au, EB.CHANNELS, d.channels)
            EB.element(&te, EB.AUDIO, au)
        }
        var tr: [UInt8] = []
        EB.element(&tr, EB.TRACKENTRY, te)
        EB.element(&os, EB.TRACKS, tr)
        if blocks.isEmpty { return (os, 0) }
        let base = blocks[0].ticks
        var i = 0
        while i < blocks.count {
            let clTs = blocks[i].ticks - base
            var cl: [UInt8] = []
            EB.uintElement(&cl, EB.CTS, clTs)
            var j = i
            while j < blocks.count && blocks[j].ticks - base - clTs <= 30000 && j - i < 4000 {
                let b = blocks[j]
                let rel = b.ticks - base - clTs
                var blk: [UInt8] = [0x81, UInt8((rel >> 8) & 0xff), UInt8(rel & 0xff), UInt8(b.flags & 0xff)]
                blk.append(contentsOf: b.payload)
                if let ge = b.groupExtra {
                    var g: [UInt8] = []
                    EB.element(&g, EB.BLOCK, blk)
                    g.append(contentsOf: ge)
                    EB.element(&cl, EB.BLOCKGROUP, g)
                } else { EB.element(&cl, EB.SIMPLEBLOCK, blk) }
                j += 1
            }
            EB.element(&os, EB.CLUSTER, cl)
            i = j
        }
        return (os, base)
    }
}

// MARK: - API

struct ARResult {
    var file = ""
    var container = "", codec = "", lang = "", trackName = ""
    var trackId = 0, channels = 0
    var estKbps = 0.0
    var baseUs = 0
    var baseUsF = 0.0
    var fitMaxResUs = -1.0
    var t0Ms = 0, t1Ms = 0
    var endUs = 0.0
    var packets = 0
    var bytes = 0, requests = 0, indexBytes = 0, indexRequests = 0
    var audioPayloadBytes = 0
    var segments = 0
    var viaCues = false
    var wallMs = 0

    /// amostras (16 kHz) a tirar do início do PCM descodificado do ficheiro mínimo para ele começar em t0 (negativo = acrescentar silêncio)
    func skipSamples16k(_ decoded: Int) -> Int {
        var want = Int(((Double(t0Ms) * 1000.0 - baseUsF) * 16.0 / 1000.0).rounded(.toNearestOrAwayFromZero))
        let expected = Int(((endUs - baseUsF) * 16.0 / 1000.0).rounded(.toNearestOrAwayFromZero))
        let lost = expected - decoded
        if decoded > 0 && lost > 16 * 15 && lost < 16 * 4000 { want -= lost }
        return want
    }
    var windowSamples16k: Int { (t1Ms - t0Ms) * 16 }
}

final class ARHandle {
    private let ctr: ARCounting
    private let dx: ARDemux
    let chosen: ARTrack
    let pol: ARPolicy
    private let cancelFlag = ARCancel()
    private var indexCharged = false
    let openBytes: Int, openRequests: Int
    private let lock = NSLock()

    fileprivate init(_ ctr: ARCounting, _ dx: ARDemux, _ pol: ARPolicy, _ ob: Int, _ orq: Int) throws {
        self.ctr = ctr; self.dx = dx; self.pol = pol; openBytes = ob; openRequests = orq
        guard let c = ARCodecs.choose(dx.audioTracks, pol) else { throw ARError("nenhuma faixa de áudio utilizável (\(dx.audioTracks.count) faixas)", unsupported: true) }
        chosen = c
    }

    var container: String { dx.name }
    var tracks: [ARTrack] { dx.audioTracks }
    var durationMs: Int { dx.durationMs }
    func cancel() { cancelFlag.value = true }

    /// escreve o Matroska mínimo com os pacotes de [t0, t1] em `out`; uma janela de cada vez por handle
    func extract(t0Ms: Int, t1Ms: Int, out: String) throws -> ARResult {
        lock.lock(); defer { lock.unlock() }
        cancelFlag.value = false
        let t0 = Date()
        let b0 = ctr.bytes, r0 = ctr.requests
        ctr.setMaxRequests(r0 + pol.maxRequests)
        var st = ARStats()
        let blocks = try dx.collect(chosen, t0Ms, t1Ms, pol, cancelFlag, &st)
        if cancelFlag.value { throw ARError("cancelado") }
        if blocks.isEmpty { throw ARError("nenhum pacote de áudio em [\(t0Ms), \(t1Ms)] ms", unsupported: true) }
        var payload = 0
        for b in blocks { payload += b.payload.count }
        if payload > pol.maxAudioBytes { throw ARError("áudio demasiado pesado para a janela (\(payload / 1024) KB)", unsupported: true) }
        let scale = dx.scaleNs
        let firstMs = blocks[0].ticks * scale / 1_000_000, lastMs = blocks[blocks.count - 1].ticks * scale / 1_000_000
        if firstMs > t0Ms + 400 && firstMs > 0 { throw ARError("os pacotes só começam em \(firstMs) ms (pedido \(t0Ms))", unsupported: true) }
        if lastMs < t1Ms - 400 { throw ARError("os pacotes acabam em \(lastMs) ms (pedido \(t1Ms))", unsupported: true) }
        var maxHole = 0, prev = -1
        for b in blocks {
            let ms = b.ticks * scale / 1_000_000
            if prev >= 0 { maxHole = max(maxHole, ms - prev) }
            prev = ms
        }
        if maxHole > pol.maxHoleMs { throw ARError("lacuna de \(maxHole) ms entre pacotes", unsupported: true) }
        let (bytes, base) = ARMiniMkv.write(dx.desc(chosen), blocks)
        guard FileManager.default.createFile(atPath: out, contents: Data(bytes)) else { throw ARError("não grava \(out)") }
        var ds: [Int] = []
        if blocks.count > 1 { for i in 0..<(blocks.count - 1) { ds.append(blocks[i + 1].ticks - blocks[i].ticks) } }
        ds.sort()
        let lastDur = ds.isEmpty ? (scale > 0 ? 21_000_000 / scale : 21) : ds[ds.count / 2]
        var r = ARResult()
        r.file = out
        r.container = dx.name; r.codec = chosen.codec; r.lang = chosen.lang; r.trackName = chosen.name
        r.trackId = chosen.id; r.channels = chosen.channels; r.estKbps = chosen.estKbps
        r.baseUs = dx.ticksToUs(base)
        r.t0Ms = t0Ms; r.t1Ms = t1Ms
        r.baseUsF = Double(r.baseUs)
        r.endUs = Double(dx.ticksToUs(blocks[blocks.count - 1].ticks + lastDur))
        ARHandle.fit(&r, blocks, dx)
        if chosen.codecDelayNs > 0 && chosen.codec == "opus" { r.baseUsF -= Double(chosen.codecDelayNs) / 1000.0; r.endUs -= Double(chosen.codecDelayNs) / 1000.0 }
        r.packets = blocks.count
        r.bytes = ctr.bytes - b0; r.requests = ctr.requests - r0
        if !indexCharged { r.indexBytes = openBytes; r.indexRequests = openRequests; indexCharged = true }
        r.audioPayloadBytes = payload
        r.segments = st.segments; r.viaCues = st.viaCues
        r.wallMs = Int(Date().timeIntervalSince(t0) * 1000)
        return r
    }

    fileprivate static func fit(_ r: inout ARResult, _ blocks: [ARBlk], _ dx: ARDemux) {
        let n = blocks.count
        if n < 8 { return }
        var sx = 0.0, sy = 0.0, sxx = 0.0, sxy = 0.0
        var y = [Double](repeating: 0, count: n)
        for i in 0..<n {
            y[i] = Double(blocks[i].ticks) * (Double(dx.scaleNs) / 1000.0)
            sx += Double(i); sy += y[i]; sxx += Double(i) * Double(i); sxy += Double(i) * y[i]
        }
        let den = Double(n) * sxx - sx * sx
        if den == 0 { return }
        let d = (Double(n) * sxy - sx * sy) / den, a = (sy - d * sx) / Double(n)
        var mx = 0.0
        for i in 0..<n { mx = max(mx, abs(y[i] - (a + d * Double(i)))) }
        let tol = 0.75 * Double(dx.scaleNs) / 1000.0 + 20
        r.fitMaxResUs = mx
        if mx > tol || d <= 0 { r.fitMaxResUs = -mx; return }
        r.baseUsF = a
        r.endUs = a + d * Double(n)
    }
}

enum AudioOnlyRange {
    /// abre o ficheiro (lê só o índice). Qualquer erro = usar o caminho antigo
    static func open(_ raw: ARRangeSource, _ pol: ARPolicy = ARPolicy()) throws -> ARHandle {
        let c = (raw as? ARCounting) ?? ARCounting(raw)
        let b0 = c.bytes, r0 = c.requests
        let len = try c.length()
        if len < 1024 { throw ARError("ficheiro pequeno demais", unsupported: true) }
        let head = try c.read(0, 16)
        let dx: ARDemux
        if head.count >= 4 && head[0] == 0x1A && head[1] == 0x45 && head[2] == 0xDF && head[3] == 0xA3 { dx = try ARMkv.open(c, len) }
        else if head.count >= 12 && isBoxType(head) { dx = try ARMp4.open(c, len) }
        else { throw ARError("contentor desconhecido", unsupported: true) }
        return try ARHandle(c, dx, pol, c.bytes - b0, c.requests - r0)
    }

    private static func isBoxType(_ h: [UInt8]) -> Bool {
        let t = String(decoding: h[4..<8], as: UTF8.self)
        return ["ftyp", "moov", "mdat", "free", "wide", "skip", "pnot"].contains(t)
    }

    /// corta amostras [skip, skip+count) de um WAV s16 mono 16 kHz (skip < 0 acrescenta silêncio; count < 0 = até ao fim) e grava em `out`; devolve quantas ficaram
    static func wavCut(_ inPath: String, _ outPath: String, skip: Int, count: Int) -> Int {
        guard let d = FileManager.default.contents(atPath: inPath) else { return 0 }
        let b = [UInt8](d)
        var p = 12
        var dataPos = 44, dataLen = max(0, b.count - 44)
        while p + 8 <= b.count {
            let isData = b[p] == 0x64 && b[p + 1] == 0x61 && b[p + 2] == 0x74 && b[p + 3] == 0x61
            var sz = Int(b[p + 4]) | Int(b[p + 5]) << 8 | Int(b[p + 6]) << 16 | Int(b[p + 7]) << 24
            p += 8
            if isData {
                if sz == 0 || sz == 0xFFFFFFFF || p + sz > b.count { sz = b.count - p }
                dataPos = p; dataLen = sz
                break
            }
            p += sz + (sz & 1)
        }
        let total = dataLen / 2
        let from = max(0, skip), pad = max(0, -skip)
        let avail = max(0, total - from)
        let n = count < 0 ? avail + pad : min(avail + pad, count)
        let fromData = max(0, n - pad)
        var o = [UInt8](repeating: 0, count: 44)
        func put(_ at: Int, _ s: String) { for (i, u) in s.utf8.enumerated() { o[at + i] = u } }
        func le32(_ at: Int, _ v: Int) { for i in 0..<4 { o[at + i] = UInt8((v >> (8 * i)) & 0xff) } }
        put(0, "RIFF"); le32(4, 36 + n * 2); put(8, "WAVE"); put(12, "fmt "); le32(16, 16)
        o[20] = 1; o[22] = 1; le32(24, 16000); le32(28, 32000); o[32] = 2; o[34] = 16
        put(36, "data"); le32(40, n * 2)
        o.append(contentsOf: [UInt8](repeating: 0, count: min(pad, n) * 2))
        let s = dataPos + from * 2
        if fromData > 0 && s + fromData * 2 <= b.count { o.append(contentsOf: b[s..<(s + fromData * 2)]) }
        FileManager.default.createFile(atPath: outPath, contents: Data(o))
        return n
    }
}
