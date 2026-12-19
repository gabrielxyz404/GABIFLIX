package io.github.gabrielxyz404.gabiflix.tv;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.Locale;

/**
 * Mensagens para a pessoa (português de Portugal, sem texto técnico). O erro verdadeiro vai só para os registos (log); no ecrã vê-se uma frase simples
 * e o que fazer a seguir. Sem Android nas regras: testado na JVM.
 */
final class TvMsg {
    private TvMsg() {}

    static final String OFFLINE = "Sem ligação à internet. Verifica a rede e tenta de novo.";
    static final String SLOW = "A ligação está lenta. Tenta de novo daqui a pouco.";
    static final String SERVER = "O serviço não respondeu. Tenta de novo daqui a pouco.";
    static final String GENERIC = "Algo correu mal. Tenta de novo.";
    static final String SOURCES = "Não foi possível mostrar as fontes. Tenta de novo.";
    static final String LOGIN = "Não foi possível entrar. Verifica a ligação e tenta de novo.";
    static final String WRONG = "E-mail ou palavra-passe incorretos.";

    /** a mensagem simples para um erro qualquer (as causas são percorridas: a rede costuma vir embrulhada) */
    static String friendly(Throwable e) { return Tr.t(raw(e)); }

    /** as constantes em português são as chaves das traduções (Tr.t); só o que sai para o ecrã passa por Tr.t */
    private static String raw(Throwable e) {
        boolean timeout = false, offline = false, http5 = false;
        int depth = 0;
        for (Throwable t = e; t != null && depth < 6; t = t.getCause(), depth++) {
            if (t instanceof SocketTimeoutException) timeout = true;
            else if (t instanceof UnknownHostException || t instanceof ConnectException || t instanceof java.net.NoRouteToHostException || t instanceof java.net.SocketException) offline = true;
            else if (t instanceof IOException) {
                String m = t.getMessage() == null ? "" : t.getMessage();
                if (m.startsWith("HTTP 5")) http5 = true;
                else if (m.toLowerCase(Locale.ROOT).contains("timeout") || m.toLowerCase(Locale.ROOT).contains("timed out")) timeout = true;
                else if (m.toLowerCase(Locale.ROOT).contains("unable to resolve") || m.toLowerCase(Locale.ROOT).contains("failed to connect")) offline = true;
            }
        }
        if (timeout) return SLOW;
        if (offline) return OFFLINE;
        if (http5) return SERVER;
        return GENERIC;
    }

    /** o aviso do ecrã de entrar: o erro de palavra-passe do próprio servidor já é simples; o resto (rede, texto técnico) vira uma frase simples */
    static String login(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) if (t instanceof ContaErro) return Tr.t(t.getMessage());   // frase pronta do servidor de contas
        String m = e == null ? null : e.getMessage();
        if (WRONG.equals(m)) return Tr.t(WRONG);
        String f = raw(e);
        return Tr.t(GENERIC.equals(f) ? LOGIN : f);
    }

    /** a janela de fontes: se a rede caiu diz isso; senão a frase da janela */
    static String sources(Throwable e) {
        String f = raw(e);
        return Tr.t(GENERIC.equals(f) ? SOURCES : f);
    }

    /** o erro completo, só para os registos */
    static void log(String where, Throwable e) {
        try { android.util.Log.w("GFERR", where + ": " + e, e); } catch (Throwable ignored) {}
    }
}
