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

    private static final java.util.regex.Pattern EN_LINE = java.util.regex.Pattern.compile("(?i)\\b(the|you|and|that|what|this|with|have|are|not|but|your|i'm|it's|don't|they|there|just|know|is|to|of|in|for|me|my|we|he|she|was|do|can|will)\\b");
    private static final java.util.regex.Pattern PT_LINE = java.util.regex.Pattern.compile("(?i)\\b(não|você|vocês|estou|então|isso|são|também|muito|porque|pra|obrigado|tá|nós|meu|minha|ele|dela|já|até|bem|tudo|aqui|foi|vai|tem|sim|uma|um|de|que|o|a|os|as|e|é|em|com|para|por|se|mas|eu|te|lhe)\\b");

    /** detetor para texto de IA, mais tolerante que SubtitleText.looksPortuguese (que exige várias palavras raras do português e rejeita traduções com nomes/gíria em inglês): conta palavras funcionais */
    static boolean relaxedPt(String text) {
        if (text == null) return false;
        String s = text.length() > 300000 ? text.substring(0, 300000) : text;
        int pt = 0, en = 0, ptMark = 0, esMark = 0;
        java.util.regex.Matcher m = PT_LINE.matcher(s);
        while (m.find()) pt++;
        m = EN_LINE.matcher(s);
        while (m.find()) en++;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == 'ã' || c == 'õ' || c == 'Ã' || c == 'Õ' || c == 'ç' || c == 'Ç') ptMark++;
            else if (c == 'ñ' || c == 'Ñ' || c == '¿' || c == '¡') esMark++;
        }
        return pt >= 30 && pt > 2.0 * en && ptMark >= 5 && ptMark > esMark;
    }

    private static boolean isPt(String t) { return SubtitleText.looksPortuguese(t) || relaxedPt(t); }

    /** só português: o texto, ou (legenda dupla: original + tradução) o texto sem as linhas em inglês; null se mesmo assim não é português (inglês original, aviso em inglês, outra língua) */
    static String toPortuguese(String text) {
        if (text == null) return null;
        if (isPt(text)) return text;
        StringBuilder b = new StringBuilder();
        for (String ln : text.split("\\r?\\n", -1)) {
            boolean structural = ln.isEmpty() || ln.contains("-->") || ln.trim().matches("\\d+") || ln.startsWith("WEBVTT");
            if (!structural) {
                int en = 0, pt = 0;
                java.util.regex.Matcher m = EN_LINE.matcher(ln);
                while (m.find()) en++;
                m = PT_LINE.matcher(ln);
                while (m.find()) pt++;
                if (en > pt) continue;   // linha do original em inglês
            }
            b.append(ln).append('\n');
        }
        String t = b.toString();
        return SubtitleText.cueCount(t) > 0 && isPt(t) ? t : null;
    }

    /** pronta = legenda de verdade (não um aviso, em qualquer língua) E em português; o original em inglês ou um aviso em inglês com várias falas contam como provisórios e repete-se até ao prazo */
    static final HttpFetch.Ready READY = body -> {
        try {
            if (body == null || body.length < 100) return false;
            String t = SubtitleText.decode(body);
            return isReal(t) && toPortuguese(t) != null;
        } catch (Throwable th) { return false; }
    };

    /** diagnóstico das falhas: as 2 primeiras falas (só o texto da legenda, cada uma encurtada a 80 caracteres, sem endereços); vazio se não é legenda */
    static java.util.List<String> sampleCues(byte[] body) {
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        if (body == null) return out;
        String t;
        try { t = SubtitleText.decode(body); } catch (Throwable th) { t = null; }
        if (t == null) t = new String(body, java.nio.charset.StandardCharsets.UTF_8);
        boolean inCue = false;
        StringBuilder cur = new StringBuilder();
        for (String ln : t.split("\\r?\\n", -1)) {
            if (ln.contains("-->")) { inCue = true; cur.setLength(0); continue; }
            if (inCue && ln.trim().isEmpty()) { if (cur.length() > 0) out.add(cut(cur.toString())); inCue = false; if (out.size() >= 2) break; continue; }
            if (inCue) { if (cur.length() > 0) cur.append(" / "); cur.append(ln.trim()); }
        }
        if (inCue && cur.length() > 0 && out.size() < 2) out.add(cut(cur.toString()));
        return out;
    }

    private static String cut(String s) {
        s = s.replaceAll("(?i)(https?://|www\\.)\\S+", "[link]").replaceAll("<[^>]*>", "");
        return s.length() > 80 ? s.substring(0, 80) : s;
    }

    /** o resultado (body != null se chegou; why = motivo, sem endereços) dentro do prazo total */
    static HttpFetch.Patient fetch(String url, long totalMs) {
        return HttpFetch.getPatient(url, CONNECT_MS, READ_MS, totalMs, READY);
    }
}
