package io.github.gabrielxyz404.gabiflix;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Limpeza de TODO o texto que sai do app para o relatório de erros (CRASH_JAVA, MORTE_SUSPEITA, MEMORIA, ANALISE, eventos, logcat, migalhas...).
 * Aplicada num só ponto ({@link CrashReporter#send}), por isso nenhum tipo de relatório escapa. Tira: endereços (com utilizador, caminho, consulta e
 * ímanes magnet), chaves e tokens (debrid, API, authKey do Stremio, Authorization/Bearer), e-mails, IPs e MACs, nomes de pastas pessoais e nomes de
 * ficheiros de vídeo/legenda, e qualquer sequência longa que pareça um token.
 * Os mesmos padrões estão em mac/Sources/ReportSanitizer.swift (teste paralelo nos dois lados); mudar um implica mudar o outro.
 * Classe de Java puro (sem Android) para correr nos testes da JVM. A limpeza é idempotente.
 */
final class ReportSanitizer {
    private ReportSanitizer() {}

    // [padrão, substituição]. A ordem importa: primeiro os endereços inteiros, depois os pares chave=valor, depois o resto.
    private static final String[][] RULES = {
        // 1) endereços inteiros (qualquer esquema://, magnet:) e anfitrião.com/caminho sem esquema
        {"(?i)\\bmagnet:\\?\\S+", "<url>"},
        {"(?i)\\b[a-z][a-z0-9+.-]{1,15}://[^\\s\"'<>]+", "<url>"},
        {"(?i)\\b(?:[a-z0-9-]+\\.)+(?:com|net|org|io|tv|me|cc|to|xyz|app|dev|co|info|stream|link|club|ru|de|fr|pt|br|eu|us|uk|biz|top|site|online|cloud)(?::\\d+)?/[^\\s\"'<>]*", "<url>"},
        // 2) cabeçalhos e pares chave=valor / \"chave\":\"valor\"
        {"(?i)\\b(authorization|proxy-authorization)\\b(\\s*[:=]\\s*)(?:(?:bearer|basic|token)\\s+)?[^\\s\"',;]+", "$1$2<segredo>"},
        {"(?i)\\bbearer\\s+[A-Za-z0-9._~+/=-]{8,}", "Bearer <segredo>"},
        {"(?i)(\\b[\\w.-]*(?:api[_-]?key|apikey|auth[_-]?key|authkey|access[_-]?token|refresh[_-]?token|token|secret|passw(?:or)?d|pwd|passkey|credential|cookie|session[_-]?id|signature|debrid|torbox|premiumize|offcloud|putio)[\\w.-]*|\\b(?:key|auth|sig|sid|username|login))(\"?\\s*[:=]\\s*\"?)[^\\s\"',;&|}\\]]+", "$1$2<segredo>"},
        // 3) utilizador:senha@anfitrião sem esquema, e-mails
        {"(?<![\\w/])[\\w.%+~-]+:[^\\s@/]+@(?=[\\w-]+\\.)", "<credenciais>@"},
        {"[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+", "<email>"},
        // 4) endereços de rede
        {"(?<![\\w.])(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)(?:\\.(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)){3}(?![\\w.]*\\d)", "<ip>"},
        {"(?i)(?<![\\w:])(?:[0-9a-f]{1,4}:){7}[0-9a-f]{1,4}(?![\\w:])", "<ip>"},
        {"(?i)(?<![\\w:])(?=[^\\s]*\\d)(?:[0-9a-f]{1,4}:){1,7}:(?:[0-9a-f]{1,4}(?::[0-9a-f]{1,4}){0,6})?(?![\\w:])", "<ip>"},
        {"(?i)(?<![\\w:])(?:[0-9a-f]{2}:){5}[0-9a-f]{2}(?![\\w:])", "<mac>"},
        // 5) pastas pessoais
        {"/Users/[^/\\s\"']+", "/Users/<utilizador>"},
        {"/home/[^/\\s\"']+", "/home/<utilizador>"},
        {"/Volumes/[^/\\s\"']+", "/Volumes/<volume>"},
        {"(?i)[A-Z]:\\\\Users\\\\[^\\\\\\s\"']+", "C:\\\\Users\\\\<utilizador>"},
        {"(?<=/storage/)(?!emulated\\b|self\\b)[A-Za-z0-9-]{4,}", "<cartao>"},
        // 6) nomes de ficheiros de vídeo/legenda
        {"(?i)[A-Za-z0-9_.()\\[\\]-]+\\.(mkv|mp4|avi|srt|ass|ssa|vtt|sub|m4v|webm|ts|mov|wmv|flv|m2ts)\\b", "<arquivo>"},
        // 7) o que ainda parece token: UUID, hexadecimal longo, sequência longa com letras e dígitos
        {"(?i)\\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\b", "<token>"},
        {"\\b(?=[A-Za-z0-9_-]*\\d)(?=[A-Za-z0-9_-]*[A-Za-z])[A-Za-z0-9_-]{20,}\\b", "<token>"},
        {"(?i)\\b[0-9a-f]{32,}\\b", "<token>"},
    };

    private static final Pattern[] COMPILED = new Pattern[RULES.length];
    static { for (int i = 0; i < RULES.length; i++) COMPILED[i] = Pattern.compile(RULES[i][0]); }

    /** devolve o texto sem nada que identifique o utilizador ou dê acesso a uma conta; null vira "" */
    static String clean(String s) {
        if (s == null || s.isEmpty()) return "";
        String t = s;
        for (int i = 0; i < COMPILED.length; i++) t = COMPILED[i].matcher(t).replaceAll(RULES[i][1]);
        return t;
    }
}
