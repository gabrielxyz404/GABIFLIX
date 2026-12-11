package io.github.gabrielxyz404.gabiflix;

import java.util.regex.Pattern;

/**
 * Download das legendas de addons de tradução por IA (ex.: Auto-Subs). Estes addons geram a tradução a pedido: a 1.ª vez que um título é pedido numa língua demora
 * minutos (a página do addon diz "1–2 minutos" e o AlternativeTo "vários minutos"), as seguintes vêm da cache, já. Um download normal (12 s por leitura, 20 s no total)
 * desiste antes de a legenda existir, e o título ficava sem PT ("legenda não descarregou").
 *
 * Regras (apps públicas, sem nada específico de uma conta): só se usa quando NÃO há PT humana (SubtitleAddons.aiAllowed / SearchResult.ai); corre SEMPRE numa thread
 * de fundo (o filme arranca sem esperar e a legenda entra quando chegar); segue redirects, repete respostas provisórias (202/5xx, "a traduzir…", ligação que cai) até ao
 * prazo e nunca aceita uma legenda-aviso como se fosse a tradução. Sem Android (provado na JVM).
 */
final class AiSubs {
    private AiSubs() {}

    /** prazo total para a tradução aparecer (a 1.ª tradução pode levar 1–3 minutos) */
    static final long TOTAL_MS = 240_000L;
    static final int CONNECT_MS = 10_000, READ_MS = 75_000;

    /** legenda-aviso: poucas falas a dizer que a tradução está em curso */
    private static final Pattern PLACEHOLDER = Pattern.compile("(?i)traduz|translat|aguard|\\bwait|loading|processing|a gerar|generat|please|try again|tente|em curso|in progress|queued|pending|a preparar|preparing");

    /** o texto já é uma legenda de verdade (muitas falas), e não a resposta provisória com um aviso? */
    static boolean isReal(String text) {
        if (text == null) return false;
        int n = SubtitleText.cueCount(text);
        if (n >= 20) return true;
        if (n <= 3) return false;
        return !PLACEHOLDER.matcher(text).find();
    }

    static final HttpFetch.Ready READY = body -> {
        try { return body != null && body.length >= 100 && isReal(SubtitleText.decode(body)); } catch (Throwable t) { return false; }
    };

    /** o resultado (body != null se chegou; why = motivo, sem endereços) dentro do prazo total */
    static HttpFetch.Patient fetch(String url, long totalMs) {
        return HttpFetch.getPatient(url, CONNECT_MS, READ_MS, totalMs, READY);
    }
}
