import Foundation

/**
 * v4 passo 3 / X1: o que o CAMINHO da escolha da legenda já provou, para não gastar áudio onde ele não acrescenta nada. Espelho exato de PathPolicy.java (os mesmos vetores no V3Parity).
 * Só vale para a referência de tempo EMBUTIDA no próprio ficheiro. (b) Havendo referência embutida e NENHUMA PT validada por ela: só a etapa 1 e a janela tardia.
 * (a) A PT validada por texto dispensar a etapa 2: DESLIGADO (validatedSkipsFar), ver PathPolicy.java.
 */
enum AudioPathPolicy {
    static let validatedSkipsFar = false

    static func skipFarWindows(_ refEmbedded: Bool, _ chosenAligned: Bool, _ alignedCount: Int) -> Bool {
        if !refEmbedded { return false }
        return alignedCount <= 0 || (validatedSkipsFar && chosenAligned)
    }
}
