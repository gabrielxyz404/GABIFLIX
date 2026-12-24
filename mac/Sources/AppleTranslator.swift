import Foundation
import AppKit
#if canImport(Translation) && canImport(SwiftUI)
import SwiftUI
import Translation
#endif

/// O tradutor da Apple (framework Translation, macOS 15+) para o app AppKit. O framework está LIGADO FRACO (weak) na montagem: num macOS mais velho o app abre na mesma
/// e a tradução fica desligada com uma mensagem. Em português só traduz para o do Brasil ("pt-BR"; o macOS não oferece pt-PT): o rótulo da faixa di-lo.
/// Sem janela própria o framework só serve idiomas já instalados; por isso há uma vista SwiftUI escondida (1 pixel, quase transparente) no leitor, onde o macOS
/// pode mostrar a sua folha de descarregamento do idioma na primeira vez. Os pedidos chegam por uma fila (AsyncStream) a uma sessão que vive enquanto durar a tradução.
enum AppleTranslator {
    /// o identificador da Apple para a língua das legendas
    static func target(_ lang: String) -> String { return lang == "pt" ? "pt-BR" : lang }

    /// só nos testes automáticos (--gf-test-tradutor <segundos por lote>): motor de mentira que devolve uma fala da língua pedida; prova o fluxo todo menos o tradutor da Apple
    static let fakeBatchSeconds: Double? = {
        let a = CommandLine.arguments
        if let i = a.firstIndex(of: "--gf-test-tradutor"), i + 1 < a.count { return Double(a[i + 1]) }
        return nil
    }()

    /// este macOS tem o tradutor (o idioma pode ainda faltar)
    static var exists: Bool {
        if fakeBatchSeconds != nil { return true }
        #if canImport(Translation) && canImport(SwiftUI)
        if #available(macOS 15.0, *) { return true }
        #endif
        return false
    }

    /// "installed" / "supported" (falta descarregar o idioma) / "unsupported" / "indisponivel" (macOS < 15) do inglês para essa língua
    static func status(_ lang: String) async -> String {
        if fakeBatchSeconds != nil { return "installed" }
        #if canImport(Translation) && canImport(SwiftUI)
        if #available(macOS 15.0, *) {
            let s = await LanguageAvailability().status(from: Locale.Language(identifier: "en"), to: Locale.Language(identifier: target(lang)))
            switch s {
            case .installed: return "installed"
            case .supported: return "supported"
            case .unsupported: return "unsupported"
            @unknown default: return "unknown"
            }
        }
        #endif
        return "indisponivel"
    }

    /// mensagem para o utilizador quando a tradução não pode ligar (nil = pode)
    static func unavailableReason(_ status: String, _ lang: String) -> String? {
        switch status {
        case "installed", "supported": return nil
        case "indisponivel": return "precisa do macOS 15 ou mais recente"
        case "unsupported": return "o macOS não traduz de inglês para \(TrackMemory.langInPt(lang)) neste Mac"
        default: return "o macOS não respondeu"
        }
    }

    /// uma sessão de tradução (ver acima); create() só se chama na thread principal
    final class Session {
        private let impl: AnyObject?
        private let lang: String
        private init(_ i: AnyObject?, _ l: String) { impl = i; lang = l }

        static func create(attachedTo parent: NSView, lang: String, offscreen: Bool = false) -> Session? {
            if AppleTranslator.fakeBatchSeconds != nil { return Session(nil, lang) }
            #if canImport(Translation) && canImport(SwiftUI)
            if #available(macOS 15.0, *) { return Session(AppleSessionImpl(parent: parent, target: AppleTranslator.target(lang), offscreen: offscreen), lang) }
            #endif
            return nil
        }

        /// traduz um lote (a mesma ordem; um texto por entrada). Lança se a Apple falhar ou o idioma não estiver instalado e o utilizador recusar o descarregamento
        func translate(_ sources: [String]) async throws -> [String] {
            if let s = AppleTranslator.fakeBatchSeconds {
                try await Task.sleep(nanoseconds: UInt64(s * 1_000_000_000))
                return sources.map { _ in TradutorRegras.fakeLine(lang) }
            }
            #if canImport(Translation) && canImport(SwiftUI)
            if #available(macOS 15.0, *), let i = impl as? AppleSessionImpl { return try await i.submit(sources) }
            #endif
            throw NSError(domain: "AppleTranslator", code: 1, userInfo: [NSLocalizedDescriptionKey: "tradutor da Apple indisponível"])
        }

        func close() {
            #if canImport(Translation) && canImport(SwiftUI)
            if #available(macOS 15.0, *), let i = impl as? AppleSessionImpl { i.close() }
            #endif
        }
    }
}

#if canImport(Translation) && canImport(SwiftUI)
@available(macOS 15.0, *)
final class AppleSessionImpl: ObservableObject {
    struct Batch { let sources: [String]; let done: (Result<[String], Error>) -> Void }
    @Published var config: TranslationSession.Configuration?
    let stream: AsyncStream<Batch>
    private var cont: AsyncStream<Batch>.Continuation!
    private var host: NSView?
    private var win: NSWindow?

    init(parent: NSView, target: String, offscreen: Bool) {
        var c: AsyncStream<Batch>.Continuation!
        stream = AsyncStream<Batch> { c = $0 }
        cont = c
        let v = NSHostingView(rootView: AppleHiddenView(model: self))
        v.frame = NSRect(x: 0, y: 0, width: 1, height: 1)
        host = v
        // com o idioma instalado, numa janela própria fora do ecrã: em cima do vídeo obrigava o sistema a compor a imagem do VLC com uma vista SwiftUI em cada quadro.
        // Sem o idioma fica no leitor (o pedido de descarregar do macOS precisa de uma janela visível), só até acabar
        if !offscreen { v.alphaValue = 0.01; parent.addSubview(v); config = TranslationSession.Configuration(source: Locale.Language(identifier: "en"), target: Locale.Language(identifier: target)); return }
        let w = NSWindow(contentRect: NSRect(x: -10_000, y: -10_000, width: 1, height: 1), styleMask: .borderless, backing: .buffered, defer: false)
        w.isReleasedWhenClosed = false
        w.ignoresMouseEvents = true
        w.alphaValue = 0
        w.hasShadow = false
        w.collectionBehavior = [.transient, .ignoresCycle, .stationary]
        w.contentView = v
        w.orderBack(nil)
        win = w
        config = TranslationSession.Configuration(source: Locale.Language(identifier: "en"), target: Locale.Language(identifier: target))
    }

    func submit(_ sources: [String]) async throws -> [String] {
        return try await withCheckedThrowingContinuation { (k: CheckedContinuation<[String], Error>) in
            cont.yield(Batch(sources: sources, done: { k.resume(with: $0) }))
        }
    }

    func close() {
        cont.finish()
        DispatchQueue.main.async { [weak self] in self?.win?.orderOut(nil); self?.win?.contentView = nil; self?.win = nil; self?.host?.removeFromSuperview(); self?.host = nil }
    }
}

@available(macOS 15.0, *)
struct AppleHiddenView: View {
    @ObservedObject var model: AppleSessionImpl
    var body: some View {
        Color.clear.frame(width: 1, height: 1)
            .translationTask(model.config) { session in
                do { try await session.prepareTranslation() } catch { /* o utilizador recusou o idioma: os lotes falham abaixo */ }
                for await b in model.stream {
                    do {
                        let reqs = b.sources.enumerated().map { TranslationSession.Request(sourceText: $1, clientIdentifier: String($0)) }
                        let resp = try await session.translations(from: reqs)
                        var out = Array(repeating: "", count: b.sources.count)
                        for r in resp { if let id = r.clientIdentifier, let i = Int(id), i >= 0, i < out.count { out[i] = r.targetText } }
                        b.done(.success(out))
                    } catch { b.done(.failure(error)) }
                }
            }
    }
}
#endif
