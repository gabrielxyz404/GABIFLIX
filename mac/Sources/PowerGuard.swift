import Foundation
import IOKit.pwr_mgt

/// Impede o ecrã de apagar / o protetor de ecrã de entrar / o Mac de adormecer por inatividade ENQUANTO um vídeo toca.
/// Pede ao macOS uma "asserção" (a mesma que o Safari/VLC/QuickTime usam): aparece em `pmset -g assertions` com o nome do FramePlay.
/// Segurança contra fugas (o Mac nunca fica acordado para sempre):
///   - é solta ao pausar, parar, fechar o player, terminar o filme, e ao sair do app (applicationWillTerminate);
///   - a asserção tem um prazo de 5 min que o app renova a cada ~60 s enquanto toca: se o app bloquear, o próprio macOS larga-a;
///   - o macOS também larga as asserções de um processo que morre.
final class PowerGuard {
    static let shared = PowerGuard()
    private var id: IOPMAssertionID = IOPMAssertionID(kIOPMNullAssertionID)
    private var lastRenew = Date.distantPast
    private(set) var isHeld = false
    private let timeoutS = 300.0
    private let lock = NSLock()
    var onLog: ((String) -> Void)?

    /// liga/desliga conforme se quer o ecrã acordado; idempotente (pode ser chamado a cada tick)
    func set(_ want: Bool, reason: String = "FramePlay: a reproduzir um vídeo") {
        want ? acquire(reason: reason) : release()
    }

    private func acquire(reason: String) {
        lock.lock(); defer { lock.unlock() }
        if isHeld {
            if Date().timeIntervalSince(lastRenew) < 60 { return }
            // renovar = criar uma asserção nova e só depois soltar a antiga (não depende de o macOS reiniciar o prazo
            // ao mudar a propriedade; se o prazo de 5 min já tivesse expirado, a nova repõe o ecrã acordado)
            var fresh = IOPMAssertionID(kIOPMNullAssertionID)
            let r = IOPMAssertionCreateWithName(kIOPMAssertionTypePreventUserIdleDisplaySleep as CFString,
                                                IOPMAssertionLevel(kIOPMAssertionLevelOn), reason as CFString, &fresh)
            if r == kIOReturnSuccess {
                IOPMAssertionRelease(id)
                id = fresh
                renewLocked()
            } else {
                lastRenew = Date()
                onLog?("sono: não consegui renovar a asserção (erro \(r))")
            }
            return
        }
        var newId = IOPMAssertionID(kIOPMNullAssertionID)
        let r = IOPMAssertionCreateWithName(kIOPMAssertionTypePreventUserIdleDisplaySleep as CFString,
                                            IOPMAssertionLevel(kIOPMAssertionLevelOn), reason as CFString, &newId)
        if r == kIOReturnSuccess {
            id = newId; isHeld = true
            renewLocked()
            onLog?("sono: asserção de ecrã acordado ligada (id \(newId))")
        } else {
            onLog?("sono: não consegui ligar a asserção (erro \(r))")
        }
    }

    private func renewLocked() {
        lastRenew = Date()
        _ = IOPMAssertionSetProperty(id, kIOPMAssertionTimeoutKey as CFString, NSNumber(value: timeoutS))
        _ = IOPMAssertionSetProperty(id, kIOPMAssertionTimeoutActionKey as CFString, kIOPMAssertionTimeoutActionRelease as CFString)
    }

    func release() {
        lock.lock(); defer { lock.unlock() }
        guard isHeld else { return }
        IOPMAssertionRelease(id)
        id = IOPMAssertionID(kIOPMNullAssertionID)
        isHeld = false
        onLog?("sono: asserção de ecrã acordado solta")
    }

    deinit { if isHeld { IOPMAssertionRelease(id) } }
}
