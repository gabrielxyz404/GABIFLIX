// Completa uma janela de áudio que a captura entregou CURTA (porte de audiosync/CaptureFill.java; o app e a bancada usam o mesmo código).
// No teste real de 100 títulos, 5 de 6 erros foram "o áudio veio curto (10 s de 90 s)": a captura acabou cedo (fim do fluxo, erro, ligação cortada) e a janela inteira
// era deitada fora. Agora, quando a captura acaba ANTES do tempo por um motivo anormal (não o prazo), pede-se só o RESTO a partir de onde parou (a mesma ligação não
// é refeita desde o início) e junta-se; se o conjunto ainda fica abaixo do mínimo útil, tenta-se a janela inteira com a configuração alternativa. Uma janela cortada
// pelo prazo/engasgo nunca é completada aqui (o prazo manda). Cada parte fica registada para o relatório saber a causa.
import Foundation

enum AudioCaptureFill {
    /** uma tentativa de captura: o PCM (16 kHz mono) que veio e porquê acabou */
    struct Part {
        var pcm: [Int16] = []
        /** "fim", "erro", "a leitura parou", "tempo esgotado", "sem dados do servidor", "cancelado"... */
        var end = "?"
        var wallS = 0.0
        var bytes = -1
        /** a captura em si falhou (sem PCM, cancelada) */
        var failed = false
    }

    /** captura [startMs, startMs + lenMs) com a configuração cfg (-1 = a normal, 1 = alternativa); nil = cancelado / sem tempo */
    typealias Cap = (_ startMs: Int, _ lenMs: Int, _ cfg: Int) -> Part?
    typealias Stop = () -> Bool

    struct Fill {
        /** o PCM junto (nil = não serviu) e se tem o comprimento pedido */
        var pcm: [Int16]? = nil
        var complete = false
        /** as partes pedidas e o resumo delas (sem endereços): "1: 10,0 s (erro, 8,1 s, 0 MB); 2: ..." */
        var parts = 0
        var trail = ""
        var fail = ""
        var usedAlt = false
        /** v4/B2: o ficheiro é um vídeo de aviso (muito mais curto do que o título): a fonte não serve, não é falha de captura; nada mais se pede */
        var notice = false
        /** o áudio que o ficheiro de aviso trouxe (ms) */
        var noticeMs = 0
    }

    private static func abnormalEnd(_ end: String) -> Bool {
        return !(end == "tempo esgotado" || end == "cancelado" || end == "interrompido")
    }

    private static func partLine(_ p: Part) -> String {
        return String(format: "%.1f s (%@, %.1f s, %@)", Double(p.pcm.count) / 16000.0, p.end, p.wallS, p.bytes > 0 ? "\(p.bytes >> 20) MB" : "? MB")
    }

    /**
     - minFrac: fração mínima do pedido que ainda serve (a janela cortada com isto ou mais é válida, mais curta)
     - maxParts: no máximo tantas capturas para o mesmo pedido (a 1.ª e as continuações); a tentativa com a configuração alternativa vem a mais
     */
    static func fill(_ startMs: Int, _ lenMs: Int, _ cap: Cap, _ minFrac: Double, _ maxParts: Int, _ stop: Stop?, expectedMs: Int = 0) -> Fill {
        var f = Fill()
        let want = 16 * lenMs
        var acc: [Int16] = []
        var timedOut = false, network = false
        var failedParts = 0
        for _ in 0..<max(0, maxParts) {
            if let s = stop, s() { f.fail = "cancelado"; break }
            let have = acc.count / 16
            let rem = lenMs - have
            if rem < 1000 { break }
            let from = (startMs + have) / 10 * 10
            let part = cap(from, rem, -1)
            f.parts += 1
            guard let p = part else { f.trail += (f.trail.isEmpty ? "" : "; ") + "\(f.parts): sem resposta"; f.fail = "cancelado"; break }
            f.trail += (f.trail.isEmpty ? "" : "; ") + "\(f.parts): " + partLine(p)
            if p.failed || p.pcm.isEmpty {
                f.fail = p.end
                if p.end == "sem dados do servidor" || p.end == "a leitura parou" { network = true }   // a rede é que parou: outra configuração não ajuda
                // uma falha rápida pode ser passageira: tenta o mesmo pedido mais uma vez; uma lenta (minutos à espera do servidor) não se repete
                let again = failedParts >= 1
                failedParts += 1
                if !abnormalEnd(p.end) || again || p.wallS >= 20 { break }
                continue
            }
            if expectedMs > 0 && AudioSourceNotice.byCapture(p.end, (acc.count + p.pcm.count) / 16, lenMs, p.bytes, expectedMs) {
                f.notice = true
                f.noticeMs = (acc.count + p.pcm.count) / 16
                f.fail = AudioSourceNotice.message(f.noticeMs)
                f.pcm = nil
                return f
            }
            let take = min(p.pcm.count, 16 * rem + 16 * 150)   // o excesso (> 150 ms) já foi cortado por quem captura; aqui só não passa do pedido
            acc.append(contentsOf: p.pcm[0..<take])
            f.fail = ""
            if Double(acc.count) >= 0.97 * Double(want) { f.complete = true; break }
            if !abnormalEnd(p.end) { timedOut = true; break }   // prazo: a janela fica cortada (serve com >= minFrac), não se insiste
        }
        // o conjunto ficou abaixo do mínimo útil e o motivo foi anormal (não o prazo): a janela inteira com a configuração alternativa
        let stopped = stop?() ?? false
        if !f.complete && !timedOut && !network && Double(acc.count) < minFrac * Double(want) && !stopped && f.fail != "cancelado" {
            let part = cap(startMs, lenMs, 1)
            f.parts += 1
            f.usedAlt = true
            if let p = part {
                f.trail += "; alt: " + partLine(p)
                if !p.failed && p.pcm.count > acc.count {
                    acc = p.pcm.count > want ? Array(p.pcm[0..<want]) : p.pcm
                    f.fail = ""
                    if Double(acc.count) >= 0.97 * Double(want) { f.complete = true }
                }
            } else { f.trail += "; alt: sem resposta" }
        }
        if Double(acc.count) >= minFrac * Double(want) { f.pcm = acc; f.fail = "" }
        else if f.fail.isEmpty { f.fail = "o áudio veio curto (\(acc.count / 16000) s de \(lenMs / 1000) s)" }
        return f
    }
}
