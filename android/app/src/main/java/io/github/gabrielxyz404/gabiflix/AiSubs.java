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

    // ---------- erro de CONTA/CHAVE do addon (configuração, não tradução em curso) ----------

    /** motivo fixo (PT-PT) que vai para o relatório ANALISE e para o teste em lote; nunca leva endereço nem chave */
    static final String BROKEN_WHY = "addon mal configurado (chave/conta)";
    /** motivo fixo quando a resposta diz que o período grátis/teste terminou (conta sem plano pago) */
    static final String PLAN_WHY = "addon sem plano (teste grátis terminou)";

    /** "Seu teste grátis de 7 dias terminou. Planos pagos a partir de $1.99/mês — faça upgrade em dash.auto-subs.com/…": conta sem plano (PT/EN/ES) */
    private static final Pattern PLAN_ERR = Pattern.compile("(?isu)"
            + "(?:teste|trial|per[ií]odo|prueba)\\b.{0,60}?(?:terminou|acabou|expirou|chegou\\s+ao\\s+fim|ended|expired|\\bover\\b|termin[óo]|finaliz|venci[óo])"
            + "|(?:terminou|acabou|expirou|ended|expired|termin[óo]|venci[óo])\\b.{0,40}?(?:teste\\s+gr[aá]tis|free\\s+trial|trial|per[ií]odo\\s+(?:de\\s+teste|gr[aá]tis|gratuito)|prueba\\s+gratu)"
            + "|teste\\s+gr[aá]tis|free\\s+trial|prueba\\s+gratu"
            + "|\\bplanos?\\s+pagos?\\b|\\bpaid\\s+plans?\\b|\\bplanes?\\s+de\\s+pago\\b"
            + "|(?:fa[cç]a|make|hacer|do)\\s+(?:o\\s+|an?\\s+)?upgrade|\\bupgrade\\s+(?:to|para|your|a)\\b|\\bupgrade\\b.{0,40}?(?:plano|plan)\\b"
            + "|\\$\\s?\\d+(?:[.,]\\d{1,2})?\\s*/\\s*(?:m[êe]s|month|mes|mo)\\b"
            + "|(?:a\\s+partir\\s+de|starting\\s+(?:at|from)|from)\\s+(?:US)?\\$\\s?\\d");

    /**
     * Alguns addons respondem a uma chave errada/antiga com uma LEGENDA cujas falas são a mensagem de erro ("A sua chave de API do Auto-Subs não foi reconhecida. Verifique em dash…"),
     * repetida. Isso não é tradução em curso: repetir o pedido até ao prazo é em vão. Padrões em PT/EN/ES (chave/API key/clave, não reconhecida/invalid, unauthorized,
     * assinatura/subscription expirada, quota/limite excedido, endereço "dash.").
     */
    private static final Pattern ACCOUNT_ERR = Pattern.compile("(?isu)"
            + "(?:chave|\\bkeys?\\b|clave|\\bapi\\b|\\btoken\\b|licen[cç]a|license|licencia)\\b.{0,60}?(?:n[ãa]o\\s+(?:foi\\s+|[ée]\\s+|est[áa]\\s+)?(?:reconhecid|v[áa]lid)|not\\s+(?:been\\s+)?(?:recogni[sz]ed|valid|found)|invalid|inv[áa]lid|incorrect|expired|expirad|caducad|no\\s+(?:ha\\s+sido\\s+|es\\s+)?(?:reconocid|v[áa]lid)|wrong|errad|revogad|revoked)"
            + "|(?:invalid|inv[áa]lid[ao]?|incorrect[ao]?|wrong|expired|expirad[ao]|revoked)\\s+(?:\\w+\\s+){0,3}?(?:api|key|chave|clave|token)\\b"
            + "|unauthori[sz]ed|n[ãa]o\\s+autorizad|no\\s+autorizad|access\\s+denied|acesso\\s+negado|acceso\\s+denegado"
            + "|(?:subscription|subscri[cç][ãa]o|assinatura|suscripci[óo]n)\\b.{0,40}?(?:expir|inactiv|inativ|cancel|venc|caduc|suspen|ended|terminad)"
            + "|(?:expired|expirad|vencid|caducad|inactiv|inativ|suspen)\\w*\\s+(?:\\w+\\s+){0,3}?(?:subscription|subscri[cç][ãa]o|assinatura|suscripci[óo]n)"
            + "|(?:quota|\\bcota\\b|cuota|rate\\s+limit|limite|\\blimit\\b)\\b.{0,40}?(?:exceed|exced|reached|atingid|alcanz|esgotad|agotad|ultrapassad)"
            + "|(?:exceeded|excedeu|excedido|atingiu|esgotou)\\b.{0,40}?(?:quota|\\bcota\\b|cuota|limit|limite)"
            + "|\\bdash\\.[a-z0-9-]{3,}");

    /** as falas (só o texto, uma por entrada) de um SRT/VTT; vazio se não há falas */
    static java.util.List<String> cueTexts(String text) {
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        if (text == null) return out;
        boolean inCue = false;
        StringBuilder cur = new StringBuilder();
        for (String ln : text.split("\\r?\\n", -1)) {
            if (ln.contains("-->")) { if (inCue && cur.length() > 0) out.add(cur.toString()); inCue = true; cur.setLength(0); continue; }
            if (inCue && ln.trim().isEmpty()) { if (cur.length() > 0) out.add(cur.toString()); inCue = false; cur.setLength(0); continue; }
            if (inCue) { if (cur.length() > 0) cur.append(' '); cur.append(ln.replaceAll("<[^>]*>", "").trim()); }
        }
        if (inCue && cur.length() > 0) out.add(cur.toString());
        return out;
    }

    /** no máximo isto de falas: uma resposta de erro tem 1-3 falas repetidas; uma legenda a sério tem centenas */
    static final int ERR_MAX_CUES = 6;

    /**
     * a resposta é a mensagem de erro de conta/chave do addon? Exige (1) poucas falas (<= 6) e (2) que PELO MENOS METADE delas tenha um padrão de erro:
     * uma legenda de verdade em que uma fala de diálogo fala numa "chave" ("Perdi a chave do carro", "Your API key is in the drawer") nunca é apanhada.
     */
    static boolean isAccountError(String text) { return accountErrorReason(text) != null; }

    /** BROKEN_WHY (chave/conta), PLAN_WHY (teste grátis terminou / sem plano pago) ou null se a resposta não é um erro de conta (mesmas regras de falas: poucas e pelo menos metade com padrão) */
    static String accountErrorReason(String text) {
        java.util.List<String> cues = cueTexts(text);
        int n = cues.size();
        if (n < 1 || n > ERR_MAX_CUES) return null;
        int hit = 0, plan = 0;
        for (String c : cues) {
            boolean pl = PLAN_ERR.matcher(c).find();
            if (pl) plan++;
            if (pl || ACCOUNT_ERR.matcher(c).find()) hit++;
        }
        if (hit < 1 || hit * 2 < n) return null;
        return plan > 0 ? PLAN_WHY : BROKEN_WHY;
    }

    static boolean isAccountError(byte[] body) { return accountErrorReason(body) != null; }

    static String accountErrorReason(byte[] body) {
        if (body == null || body.length == 0 || body.length > 6000) return null;   // uma mensagem de erro é minúscula
        try { return accountErrorReason(SubtitleText.decode(body)); } catch (Throwable t) { return null; }
    }

    /** para HttpFetch.getPatient: devolve o motivo fixo se a resposta é erro de conta/chave/plano (parar já), senão null */
    static final HttpFetch.Abort ABORT = AiSubs::accountErrorReason;

    // ---------- addons mal configurados nesta sessão (em memória: recomeça quando a app reinicia) ----------
    private static final java.util.Map<String, String[]> BROKEN = new java.util.concurrent.ConcurrentHashMap<>();   // nome em minúsculas -> {nome limpo para mostrar, motivo}
    private static final java.util.concurrent.atomic.AtomicBoolean WARNED = new java.util.concurrent.atomic.AtomicBoolean(false);
    /** só o teste em lote o desliga (mede cada título e conta os "mal configurado"); no player fica sempre ligado */
    static volatile boolean skipBroken = true;

    private static String key(String addon) { return addon == null ? "" : addon.trim().toLowerCase(java.util.Locale.ROOT); }

    static void markBroken(String addon) { markBroken(addon, BROKEN_WHY); }
    static void markBroken(String addon, String why) { BROKEN.put(key(addon), new String[]{cleanName(addon), PLAN_WHY.equals(why) ? PLAN_WHY : BROKEN_WHY}); }
    /** o nome como pode sair em relatórios e avisos: sem endereços, sem chaves (SubtitleAddons.scrub) e só letras/números/espaços/._+- */
    static String cleanName(String n) {
        if (n == null) return "";
        String s = SubtitleAddons.scrub(n).replaceAll("(?i)(https?://|www\\.)\\S+", "").replaceAll("[^\\p{L}\\p{N} ._+-]", "").trim();
        return s.length() > 40 ? s.substring(0, 40) : s;
    }
    static boolean isBroken(String addon) { return BROKEN.containsKey(key(addon)); }
    static boolean anyBroken() { return !BROKEN.isEmpty(); }
    /** os nomes (nunca endereços), ordenados, para o relatório */
    static java.util.List<String> brokenNames() { java.util.ArrayList<String> l = new java.util.ArrayList<>(); for (String[] v : BROKEN.values()) l.add(v[0]); java.util.Collections.sort(l); return l; }
    /** as linhas `legenda_motivo=<motivo> addon=<nomes>` do ANALISE, uma por motivo (só nomes); vazio se nenhum */
    static String reportLines() {
        StringBuilder b = new StringBuilder();
        for (String why : new String[]{BROKEN_WHY, PLAN_WHY}) {
            java.util.ArrayList<String> l = new java.util.ArrayList<>();
            for (String[] v : BROKEN.values()) if (v[1].equals(why)) l.add(v[0]);
            if (l.isEmpty()) continue;
            java.util.Collections.sort(l);
            b.append("legenda_motivo=").append(why).append(" addon=").append(String.join(",", l)).append('\n');
        }
        return b.toString();
    }
    /** true só na 1.ª vez da sessão: o aviso ao utilizador aparece no máximo uma vez */
    static boolean takeWarning() { return WARNED.compareAndSet(false, true); }
    /** só os testes */
    static void resetSession() { BROKEN.clear(); WARNED.set(false); skipBroken = true; }

    /** o aviso discreto (PT-PT) mostrado no player; o nome sai já limpo (sem endereços nem chaves) */
    static String warningText(String addonName) { return warningText(addonName, BROKEN_WHY); }

    static String warningText(String addonName, String why) {
        String n = cleanName(addonName);
        if (n.isEmpty()) n = "Addon de IA";
        if (PLAN_WHY.equals(why)) return n + ": o período grátis terminou — as traduções IA precisam de plano pago";
        return n + ": a chave da conta não é válida — atualiza o addon na tua conta Stremio";
    }

    /** o resultado (body != null se chegou; why = motivo, sem endereços; broken = erro de conta/chave) dentro do prazo total */
    static HttpFetch.Patient fetch(String url, long totalMs) {
        return HttpFetch.getPatient(url, CONNECT_MS, READ_MS, totalMs, READY, ABORT);
    }
}
