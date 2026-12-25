package io.github.gabrielxyz404.gabiflix.tv;

/** As regras de escrita do teclado próprio, sem vistas (testadas na JVM). */
final class TecladoTexto {
    private TecladoTexto() {}

    /** no nome, a primeira letra de cada palavra sai maiúscula sozinha */
    static boolean comecaPalavra(String t) {
        if (t.isEmpty()) return true;
        char c = t.charAt(t.length() - 1);
        return c == ' ' || c == '-';
    }

    /** acrescenta, até ao limite (0 = sem limite); no nome não há espaço no início nem dois seguidos */
    static String juntar(String t, String mais, int limite, boolean nome) {
        if (nome && mais.equals(" ") && (t.isEmpty() || t.endsWith(" "))) return t;
        if (limite > 0 && t.length() + mais.length() > limite) return t;
        return t + mais;
    }

    /** apaga o último carácter (inteiro, mesmo que ocupe duas posições) */
    static String apagar(String t) {
        if (t.isEmpty()) return t;
        return t.substring(0, t.offsetByCodePoints(t.length(), -1));
    }
}
