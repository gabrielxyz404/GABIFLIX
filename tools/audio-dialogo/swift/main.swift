// Dump do modo diálogo em Swift (mesmos sinais determinísticos que ParityDump.java). Uso: dialogo-swift /tmp/pd6.wav
import Foundation

var st: Int = 12345
func rnd() -> Double { st = (st &* 1103515245 &+ 12345) & 0x7fffffff; return Double(st) / 1073741824.0 - 1.0 }

func signal(_ ch: Int, _ secs: Int) -> [Int16] {
    let n = 16000 * secs
    var x = [Int16](repeating: 0, count: n * ch)
    st = 12345
    for i in 0..<n {
        let t = Double(i) / 16000.0
        let env = 0.5 + 0.5 * sin(2 * Double.pi * 4.0 * t)
        var voice = 0.0
        for k in 1...6 { voice += sin(2 * Double.pi * 130.0 * Double(k) * t) / Double(k) }
        voice *= 5000 * env
        let mus = 2500 * sin(2 * Double.pi * 440.0 * t) + 1500 * sin(2 * Double.pi * 660.0 * t + 1.0)
        var v = [Double](repeating: 0, count: ch)
        if ch == 6 {
            v[0] = mus + 1500 * rnd(); v[1] = 0.7 * mus + 1500 * rnd(); v[2] = voice + 300 * rnd(); v[3] = 800 * rnd(); v[4] = 1200 * rnd(); v[5] = 1200 * rnd()
        } else {
            v[0] = 0.5 * voice + mus + 800 * rnd(); v[1] = 0.5 * voice - 0.8 * mus + 800 * rnd()
        }
        for c in 0..<ch { x[i * ch + c] = DialogReduce.clipJ(v[c]) }
    }
    return x
}

func dump(_ name: String, _ y: [Int16]) { var i = 0; while i < y.count { print("\(name) \(i) \(y[i])"); i += 37 } }
func dumpF(_ name: String, _ y: [Float]) { var i = 0; while i < y.count { print("\(name) \(i) \(String(format: "%.6f", Double(y[i])))"); i += 7 } }

func writeWav(_ url: URL, _ x: [Int16], _ ch: Int, _ mask: Int) throws {
    var d = [UInt8]()
    func le16(_ v: Int) { d.append(UInt8(v & 0xff)); d.append(UInt8((v >> 8) & 0xff)) }
    func le32(_ v: Int) { for i in 0..<4 { d.append(UInt8((v >> (8 * i)) & 0xff)) } }
    let dl = x.count * 2
    let ext = ch > 2
    let fmtLen = ext ? 40 : 16
    d += Array("RIFF".utf8); le32(4 + 8 + fmtLen + 8 + dl); d += Array("WAVE".utf8); d += Array("fmt ".utf8); le32(fmtLen)
    le16(ext ? 0xFFFE : 1); le16(ch); le32(16000); le32(16000 * 2 * ch); le16(2 * ch); le16(16)
    if ext { le16(22); le16(16); le32(mask); le32(1); le16(0); le16(0x10); d += [0x80, 0, 0, 0xAA, 0, 0x38, 0x9B, 0x71] }
    d += Array("data".utf8); le32(dl)
    for s in x { le16(Int(UInt16(bitPattern: s))) }
    try Data(d).write(to: url)
}

func readMono(_ url: URL) -> [Int16] {
    let b = [UInt8](try! Data(contentsOf: url))
    let f = DialogReduce.parse(b, min(b.count, 4096), b.count)
    var o = [Int16](repeating: 0, count: f.dataBytes / 2)
    for i in 0..<o.count { o[i] = Int16(bitPattern: UInt16(b[f.dataOff + 2 * i]) | UInt16(b[f.dataOff + 2 * i + 1]) << 8) }
    return o
}

let P = DialogParams()
let x6 = signal(6, 12), x2 = signal(2, 12)
dump("c51", DialogReduce.reduce(x6, 6, 0x3F, P))
var q = DialogParams(); q.centerLR = 0.25
dump("c51k", DialogReduce.reduce(x6, 6, 0x60F, q))
for mode in 0..<4 { var m = DialogParams(); m.stereoMode = mode; dump("st\(mode)", DialogReduce.reduce(x2, 2, 0x3, m)) }
let tr: [(String, String)] = [("pt", "Portuguese 5.1"), ("por", "Commentary"), ("ru", "Lektor"), ("eng", "Audio Description"), ("ja", ""), ("pl", ""), ("fr", "Director cut"), ("xx", ""), ("de-DE", "Voice Over"), ("kor", "Dolby")]
for (i, t) in tr.enumerated() {
    let a = DubTrack.eligible(t.0, t.1, visualImpaired: false, commentary: false, channels: 6) ? 1 : 0
    let b = DubTrack.eligible(t.0, t.1, visualImpaired: false, commentary: true, channels: 6) ? 1 : 0
    let c = DubTrack.eligible(t.0, t.1, visualImpaired: false, commentary: false, channels: 2) ? 1 : 0
    let d = DubTrack.crossCheck(Double(i) * 0.3, i % 3) ? 1 : 0
    print("dub \(i) \(a)\(b)\(c)\(d)")
}
for ch in 2...8 {
    var sb = ""
    for bit in [0, 1, 2, 3, 4, 5, 9, 10] { sb += "\(DialogReduce.indexOf(ch, 0x33, bit) + 2)\(DialogReduce.indexOf(ch, 0x3F, bit) + 2)" }
    print("idx \(ch) \(sb)")
}
var xs = x6
for i in 0..<(xs.count / 6) { xs[i * 6 + 2] = 0 }
dump("c51mudo", DialogReduce.reduce(xs, 6, 0x3F, P))
let w = URL(fileURLWithPath: CommandLine.arguments.count > 1 ? CommandLine.arguments[1] : "/tmp/pd6s.wav")
let o = URL(fileURLWithPath: w.path + ".mono.wav")
try writeWav(w, x6, 6, 0x3F)
try DialogReduce.reduceFile(w, o, P)
dump("file51", readMono(o))
let w2 = URL(fileURLWithPath: w.path + ".st.wav"), o2 = URL(fileURLWithPath: w.path + ".st.mono.wav")
try writeWav(w2, x2, 2, 0x3)
try DialogReduce.reduceFile(w2, o2, P)
dump("filest", readMono(o2))
let n = 16000 * 12
var l = [Int16](repeating: 0, count: n), r = [Int16](repeating: 0, count: n), mono = [Int16](repeating: 0, count: n)
for i in 0..<n { l[i] = x2[i * 2]; r[i] = x2[i * 2 + 1]; mono[i] = DialogReduce.clipJ(0.5 * Double(Int(l[i]) + Int(r[i]))) }
let wc = DialogClean.centerWeight(l, r, n)
let m = DialogClean.syllabic(mono, n)
dumpF("wc", wc); dumpF("syl", m)
var sil = [Float](repeating: 0, count: n / 160)
st = 777
for i in 0..<sil.count { sil[i] = Float(0.5 + 0.5 * sin(Double(i) * 0.05) * 0.8 + 0.1 * rnd()) }
dumpF("gate", DialogClean.gate(sil, wc, m))
let cl = DialogClean.clean(sil, wc, m)
dumpF("clean", cl)
dumpF("ons", DialogClean.onsets(cl))
dumpF("onsmask", DialogClean.onsetMask([1000, 5230, 10000], 1300))
