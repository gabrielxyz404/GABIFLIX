// Só para os testes soltos: SubSync.swift usa AudioPtVariant (definido em AudioSync/AudioDecision.swift, que arrasta o motor todo). Aqui só o que SubSync precisa; não entra no app.
enum AudioPtVariant {
    static let pt = 0, br = 1, unknown = 2
    static func detect(_ lang: String?, _ text: String?) -> Int { return unknown }
}
