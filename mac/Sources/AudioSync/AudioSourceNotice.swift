// "Ficheiro de aviso" (v4/B2; porte de audiosync/SourceNotice.java): o vídeo curto que alguns serviços devolvem no lugar do filme quando o ficheiro não está pronto
// (dura ~10 s, ocupa poucas centenas de KB). Regra GENÉRICA, sem nomes de serviços: compara a duração REAL do ficheiro (ou o que a captura provou dele) com a duração ESPERADA
// do título/episódio. Os mesmos vetores de paridade que no Android.
import Foundation

enum AudioSourceNotice {
    /** só se decide com um título de duração esperada >= isto (abaixo disso, um vídeo curto é normal) */
    static let minExpectedMs = 15 * 60_000
    /** um aviso dura pouco: no máximo isto e no máximo 1/10 do título */
    static let maxNoticeMs = 180_000
    /** pelo tamanho (sem duração): um título de >= 20 min em menos de isto não é o filme */
    static let minExpectedForSizeMs = 20 * 60_000
    static let tinyBytes = 12 << 20
    /** uma captura que acabou em "fim" depois de ler menos disto da rede: o ficheiro é minúsculo */
    static let smallReadBytes = 8 << 20

    /** a duração real do ficheiro (ms; <= 0 = desconhecida) é muito inferior à esperada */
    static func byDuration(_ realMs: Int, _ expectedMs: Int) -> Bool {
        return realMs > 0 && expectedMs >= minExpectedMs && realMs <= maxNoticeMs && realMs * 10 <= expectedMs
    }

    /** o tamanho (bytes; <= 0 = desconhecido) é incompatível com a duração esperada */
    static func bySize(_ sizeBytes: Int, _ expectedMs: Int) -> Bool {
        return sizeBytes > 0 && expectedMs >= minExpectedForSizeMs && sizeBytes < tinyBytes
    }

    /** v4 passo 3 / E1: o início do ficheiro leu menos de 64 KiB ("início do arquivo curto (N bytes)" no cálculo do hash): o ficheiro todo é isso, e o tamanho fica desconhecido (bySize não decide) */
    static func byHashError(_ error: String?, _ expectedMs: Int) -> Bool {
        guard let error = error, expectedMs >= minExpectedForSizeMs, error.hasPrefix("início do arquivo curto (") else { return false }
        guard let open = error.firstIndex(of: "("), let close = error.range(of: " bytes)") else { return false }
        let a = error.index(after: open)
        if close.lowerBound <= a { return false }
        guard let n = Int64(error[a..<close.lowerBound].trimmingCharacters(in: .whitespaces)) else { return false }
        return n >= 0 && n < 65536
    }

    /** a captura acabou ("fim") com muito menos áudio do que o pedido, depois de ler muito pouco da rede: o ficheiro todo é isto */
    static func byCapture(_ end: String, _ gotMs: Int, _ wantMs: Int, _ bytes: Int, _ expectedMs: Int) -> Bool {
        return end == "fim" && expectedMs >= minExpectedMs && wantMs >= 20_000 && gotMs < wantMs / 2 && gotMs <= maxNoticeMs && gotMs * 10 <= expectedMs
            && bytes > 0 && bytes < smallReadBytes
    }

    /** frase para o registo e para o relatório (sem endereços) */
    static func message(_ shownMs: Int) -> String {
        return "fonte indisponível: o ficheiro é um vídeo de aviso (\(shownMs / 1000) s)"
    }
}
