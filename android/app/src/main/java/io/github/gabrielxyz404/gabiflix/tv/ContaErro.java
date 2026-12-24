package io.github.gabrielxyz404.gabiflix.tv;

/** Erro do servidor de contas com a frase já pronta para o ecrã (português, sem texto técnico). Sem Android: testado na JVM. */
final class ContaErro extends Exception {
    final int code;

    ContaErro(int code, String message) { super(message); this.code = code; }

    /** code da API da conta (1 sessão inexistente, 2 dados errados, 3 registo fechado, 4 palavra-passe, 5 já existe, 429 demasiadas tentativas) → frase */
    static ContaErro of(int code, String serverMsg) {
        switch (code) {
            case 1: return new ContaErro(1, "A sessão acabou. Entra outra vez.");
            case 2: return new ContaErro(2, "E-mail ou palavra-passe errados.");
            case 3: return new ContaErro(3, "Esta conta não está autorizada no FramePlay.");
            case 5: return new ContaErro(5, "Já existe uma conta com este e-mail. Usa «Entrar».");
            case 4: return new ContaErro(4, "A palavra-passe tem de ter entre 8 e 200 caracteres.");
            case 13: return new ContaErro(13, "Esse código não serve. Confirma-o ou pede um novo.");
            case 429: return new ContaErro(429, "Demasiadas tentativas. Tenta daqui a 15 minutos.");
            default: return new ContaErro(code, serverMsg == null || serverMsg.isEmpty() ? "Algo correu mal. Tenta de novo." : serverMsg);
        }
    }
}
