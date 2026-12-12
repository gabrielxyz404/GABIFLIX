import Foundation
#if canImport(Translation)
import Translation

/// Motor da Apple (fora do app: só os testes o compilam). Sem janela (fora de SwiftUI) só funciona com os idiomas JÁ instalados (Definições do Sistema > Geral > Idioma e região >
/// Idiomas de tradução); o primeiro download pede a folha do sistema, que num app AppKit exige um NSHostingView escondido (por fazer).
@available(macOS 15.0, *)
enum AppleTranslate {
    /// identificadores dos idiomas portugueses que o sistema suporta (ex. "pt-BR", "pt-PT"); só lista, não precisa de modelos
    static func supportedPortuguese() async -> [String] {
        let l = await LanguageAvailability().supportedLanguages
        return l.map { $0.minimalIdentifier == $0.maximalIdentifier ? $0.minimalIdentifier : "\($0.minimalIdentifier)|\($0.maximalIdentifier)" }.filter { $0.lowercased().hasPrefix("pt") }.sorted()
    }

    /// "installed" / "supported" (falta descarregar) / "unsupported" para en→destino
    static func status(target: String) async -> String {
        let s = await LanguageAvailability().status(from: Locale.Language(identifier: "en"), to: Locale.Language(identifier: target))
        switch s {
        case .installed: return "installed"
        case .supported: return "supported"
        case .unsupported: return "unsupported"
        @unknown default: return "unknown"
        }
    }

    #if compiler(>=6.2)
    /// motor sem janela (macOS 26+: `TranslationSession(installedSource:target:)`); lança se o par não estiver instalado
    @available(macOS 26.0, *)
    static func engine(target: String) -> ([String]) async throws -> [String] {
        let session = TranslationSession(installedSource: Locale.Language(identifier: "en"), target: Locale.Language(identifier: target))
        return { src in
            let reqs = src.enumerated().map { TranslationSession.Request(sourceText: $1, clientIdentifier: String($0)) }
            let resp = try await session.translations(from: reqs)
            var out = Array(repeating: "", count: src.count)
            for r in resp { if let id = r.clientIdentifier, let i = Int(id), i >= 0, i < out.count { out[i] = r.targetText } }
            return out
        }
    }
    #endif
}
#endif
