package io.github.gabrielxyz404.gabiflix.tv;

import java.util.Locale;

/** O código de convite (as mesmas regras de cloudflare/contas/worker.js): 12 caracteres de um alfabeto de 32 sem os ambíguos (0 O 1 I). Sem Android: testado na JVM. */
final class CodigoConvite {
    private CodigoConvite() {}

    static final String ALFABETO = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    static final int TAMANHO = 12;

    /** espaços, hífenes e minúsculas não contam */
    static String limpar(String v) { return v == null ? "" : v.replaceAll("[\\s\\p{Pd}]+", "").toUpperCase(Locale.ROOT); }

    /** junta um carácter ao que já está escrito; o que não é do alfabeto (ou passa dos 12) não entra */
    static String juntar(String escrito, char c) {
        char u = Character.toUpperCase(c);
        return escrito.length() < TAMANHO && ALFABETO.indexOf(u) >= 0 ? escrito + u : escrito;
    }

    static String apagar(String escrito) { return escrito.isEmpty() ? "" : escrito.substring(0, escrito.length() - 1); }

    /** XXXX-XXXX-XXXX com um ponto em cada lugar ainda vazio */
    static String mostrar(String escrito) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < TAMANHO; i++) {
            if (i > 0 && i % 4 == 0) b.append('-');
            b.append(i < escrito.length() ? escrito.charAt(i) : '·');
        }
        return b.toString();
    }
}
