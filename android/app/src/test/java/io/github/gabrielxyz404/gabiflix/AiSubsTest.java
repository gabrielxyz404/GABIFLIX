package io.github.gabrielxyz404.gabiflix;

import static org.junit.Assert.*;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Test;

/**
 * Legendas de addons de tradução por IA (ex.: Auto-Subs): a 1.ª resposta é provisória ou lenta, depois vem a .srt. Servidor falso na JVM (sem rede, sem chaves).
 */
public class AiSubsTest {
    static final String KEY = "SEGREDOCHAVE0123456789";

    private ServerSocket ss;
    private final AtomicInteger hits = new AtomicInteger();

    /** n = número do pedido (1, 2, ...); path = caminho pedido */
    interface H { void on(int n, String path, OutputStream out) throws Exception; }

    private String serve(H h) throws Exception {
        ss = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(() -> {
            while (!ss.isClosed()) {
                try {
                    final Socket s = ss.accept();
                    final int n = hits.incrementAndGet();
                    Thread w = new Thread(() -> {
                        try {
                            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.ISO_8859_1));
                            String first = r.readLine(), ln;
                            while ((ln = r.readLine()) != null && !ln.isEmpty()) { /* cabeçalhos */ }
                            String path = first == null ? "" : first.split(" ")[1];
                            h.on(n, path, s.getOutputStream());
                        } catch (Exception ignored) {
                        } finally { try { s.close(); } catch (IOException ignored) {} }
                    });
                    w.setDaemon(true);
                    w.start();
                } catch (IOException e) { return; }
            }
        });
        t.setDaemon(true);
        t.start();
        return "http://127.0.0.1:" + ss.getLocalPort() + "/" + KEY + "/sub.srt";
    }

    @After public void down() throws IOException { if (ss != null) ss.close(); }

    static void send(OutputStream o, int code, String body, String... headers) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        StringBuilder h = new StringBuilder("HTTP/1.1 " + code + " X\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n");
        for (String x : headers) h.append(x).append("\r\n");
        o.write(h.append("\r\n").toString().getBytes(StandardCharsets.ISO_8859_1));
        o.write(b);
        o.flush();
    }


    static String srt(int cues) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < cues; i++) {
            int s = 5 + i * 3;
            b.append(i + 1).append('\n').append(String.format("00:%02d:%02d,000 --> 00:%02d:%02d,500\n", s / 60, s % 60, (s + 2) / 60, (s + 2) % 60))
                    .append("Você não sabe o que ela fez para nós, mas eu também estou aqui, então isso é muito bem porque ele já foi.\n\n");
        }
        return b.toString();
    }

    static final String PLACEHOLDER = "1\n00:00:01,000 --> 00:00:09,000\nA traduzir a legenda, aguarde um momento...\n\n";

    @Test public void realVersusPlaceholder() {
        assertTrue(AiSubs.isReal(srt(300)));
        assertFalse("aviso de uma fala", AiSubs.isReal(PLACEHOLDER));
        assertFalse("sem texto", AiSubs.isReal(""));
        assertFalse(AiSubs.isReal(null));
        assertTrue("legenda curta verdadeira (sem palavras de aviso) vale", AiSubs.isReal(srt(8)));
        assertFalse("poucas falas com palavras de aviso", AiSubs.isReal(PLACEHOLDER + PLACEHOLDER.replace("1\n", "2\n") + PLACEHOLDER.replace("1\n", "3\n") + PLACEHOLDER.replace("1\n", "4\n")));
    }

    @Test public void waitsThroughProvisional202ThenPlaceholderThenTheRealSrt() throws Exception {
        String u = serve((n, path, o) -> {
            if (n == 1) send(o, 202, "", "Retry-After: 1");
            else if (n == 2) send(o, 200, PLACEHOLDER);
            else send(o, 200, srt(200));
        });
        long t0 = System.currentTimeMillis();
        HttpFetch.Patient p = AiSubs.fetch(u, 30_000);
        assertNotNull(p.why, p.body);
        assertEquals("ok", p.why);
        assertEquals(3, p.attempts);
        assertTrue(SubtitleText.cueCount(SubtitleText.decode(p.body)) >= 200);
        assertTrue("esperou entre tentativas, sem ficar parado", System.currentTimeMillis() - t0 < 20_000);
    }

    @Test public void slowFirstResponseBeyondTheReadTimeoutIsRetriedUntilTheSrtComes() throws Exception {
        String u = serve((n, path, o) -> {
            if (n == 1) { Thread.sleep(2500); send(o, 200, srt(100)); }   // o cliente já desistiu desta ligação
            else send(o, 200, srt(100));
        });
        HttpFetch.Patient p = HttpFetch.getPatient(u, 1000, 800, 20_000, AiSubs.READY);
        assertNotNull(p.why, p.body);
        assertEquals(2, p.attempts);
    }

    @Test public void followsRedirectsIncludingRelativeOnes() throws Exception {
        String u = serve((n, path, o) -> {
            if (path.endsWith("/sub.srt")) send(o, 302, "", "Location: /cdn/final.srt");
            else send(o, 200, srt(60));
        });
        HttpFetch.Patient p = AiSubs.fetch(u, 10_000);
        assertNotNull(p.why, p.body);
        assertEquals(1, p.attempts);
    }

    @Test public void serverErrorsAreRetriedButNotFoundGivesUpAtOnce() throws Exception {
        String u = serve((n, path, o) -> { if (n < 3) send(o, 503, "ocupado"); else send(o, 200, srt(80)); });
        assertNotNull(AiSubs.fetch(u, 30_000).body);
        ss.close(); hits.set(0);
        String u2 = serve((n, path, o) -> send(o, 404, "nada"));
        long t0 = System.currentTimeMillis();
        HttpFetch.Patient p = AiSubs.fetch(u2, 30_000);
        assertNull(p.body);
        assertEquals("HTTP 404", p.why);
        assertEquals(1, p.attempts);
        assertTrue(System.currentTimeMillis() - t0 < 3000);
    }

    @Test public void giveUpAtTheDeadlineAndNeverReturnsThePlaceholder() throws Exception {
        String u = serve((n, path, o) -> send(o, 200, PLACEHOLDER));
        long t0 = System.currentTimeMillis();
        HttpFetch.Patient p = AiSubs.fetch(u, 6_000);
        assertNull("o aviso nunca vira legenda", p.body);
        assertTrue(p.attempts >= 2);
        assertTrue("respeita o prazo total", System.currentTimeMillis() - t0 < 9_000);
        assertFalse("o motivo nunca leva o endereço nem a chave", p.why.contains(KEY) || p.why.contains("127.0.0.1"));
    }

    @Test public void plainGetAlsoFollowsHttpRedirects() throws Exception {
        String u = serve((n, path, o) -> {
            if (path.endsWith("/sub.srt")) send(o, 301, "", "Location: /ok.srt");
            else send(o, 200, "ola");
        });
        assertArrayEquals("ola".getBytes(), HttpFetch.get(u, 2000, 2000, 5000));
    }

    @Test public void backoffGrowsAndHonoursRetryAfter() {
        assertTrue(HttpFetch.backoffMs(0, 0) < HttpFetch.backoffMs(2, 0));
        assertTrue(HttpFetch.backoffMs(10, 0) <= 8000);
        assertEquals(5000, HttpFetch.backoffMs(0, 5000));
        assertEquals(15000, HttpFetch.backoffMs(0, 120_000));
    }

    static String en(int cues, String tag) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < cues; i++) {
            int s = 5 + i * 3;
            b.append(i + 1).append('\n').append(String.format("00:%02d:%02d,000 --> 00:%02d:%02d,500\n", s / 60, s % 60, (s + 2) / 60, (s + 2) % 60))
                    .append("I don't know what you are saying, but that is what I want. ").append(tag).append("\n\n");
        }
        return b.toString();
    }

    @Test public void englishOriginalOrMultiCueEnglishNoticeIsProvisionalUntilPortugueseComes() throws Exception {
        String notice = "1\n00:00:01,000 --> 00:00:05,000\nThe subtitle is being prepared.\n\n2\n00:00:06,000 --> 00:00:10,000\nCome back in a minute.\n\n"
                + "3\n00:00:11,000 --> 00:00:15,000\nThank you for your patience.\n\n4\n00:00:16,000 --> 00:00:20,000\nThis may take a while.\n\n5\n00:00:21,000 --> 00:00:25,000\nStay with us.\n\n";
        String u = serve((n, path, o) -> {
            if (n == 1) send(o, 200, notice);              // provisória com várias falas, em inglês, sem palavras de aviso conhecidas
            else if (n == 2) send(o, 200, en(120, "orig"));  // a legenda original em inglês, enquanto traduz
            else send(o, 200, srt(120));
        });
        HttpFetch.Patient p = AiSubs.fetch(u, 40_000);
        assertNotNull(p.why, p.body);
        assertEquals(3, p.attempts);
        assertTrue(SubtitleText.looksPortuguese(SubtitleText.decode(p.body)));
    }

    @Test public void neverPortugueseGivesUpWithASampleOfTheFirstTwoCuesCutAt80() throws Exception {
        String u = serve((n, path, o) -> send(o, 200, en(120, "x".repeat(0)).replace("what I want.", "what I want. " + "z".repeat(120) + " http://exemplo.test/chave?k=" + KEY)));
        HttpFetch.Patient p = AiSubs.fetch(u, 5_000);
        assertNull(p.body);
        assertNotNull(p.sample);
        java.util.List<String> cues = AiSubs.sampleCues(p.sample);
        assertEquals(2, cues.size());
        for (String c : cues) { assertTrue(c.length() <= 80); assertFalse(c.contains(KEY) || c.contains("http")); }
        assertTrue(cues.get(0).startsWith("I don't know"));
    }

    @Test public void dualSubtitlesKeepOnlyThePortugueseLines() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 60; i++) {
            int s = 5 + i * 3;
            b.append(i + 1).append('\n').append(String.format("00:%02d:%02d,000 --> 00:%02d:%02d,500\n", s / 60, s % 60, (s + 2) / 60, (s + 2) % 60))
                    .append("I don't know what you are saying, but that is what you want.\nVocê não sabe o que ela fez para nós, mas eu também estou aqui, então isso é muito bem porque ele já foi.\n\n");
        }
        String dual = b.toString();
        String pt = AiSubs.toPortuguese(dual);
        assertNotNull(pt);
        assertFalse(pt.contains("I don't know"));
        assertEquals(60, SubtitleText.cueCount(pt));
        assertNull(AiSubs.toPortuguese(en(80, "")));
    }

    // ---------- erro de conta/chave do addon dito numa legenda (achado real: "A sua chave de API do Auto-Subs não foi reconhecida. Verifique em dash.auto-subs…") ----------

    static String cues(String... texts) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < texts.length; i++) {
            int s = 1 + i * 10;
            b.append(i + 1).append('\n').append(String.format("00:%02d:%02d,000 --> 00:%02d:%02d,500\n", s / 60, s % 60, (s + 8) / 60, (s + 8) % 60)).append(texts[i]).append("\n\n");
        }
        return b.toString();
    }

    static final String ERRO_PT = "A sua chave de API do Auto-Subs não foi reconhecida. Verifique em dash.auto-subs.example";

    @Test public void accountErrorMessagesAreDetectedInPtEnEs() {
        assertTrue("o achado real, repetido", AiSubs.isAccountError(cues(ERRO_PT, ERRO_PT, ERRO_PT)));
        assertTrue("uma só fala", AiSubs.isAccountError(cues(ERRO_PT)));
        assertTrue("EN: not recognized", AiSubs.isAccountError(cues("Your API key was not recognized. Please check dash.example.io", "Your API key was not recognized. Please check dash.example.io")));
        assertTrue("EN: invalid API key", AiSubs.isAccountError(cues("Invalid API key")));
        assertTrue("ES: clave", AiSubs.isAccountError(cues("Su clave de API no ha sido reconocida. Revise su cuenta.")));
        assertTrue("unauthorized", AiSubs.isAccountError(cues("401 Unauthorized", "401 Unauthorized")));
        assertTrue("assinatura expirada", AiSubs.isAccountError(cues("A sua assinatura expirou. Renove em dash.exemplo.pt")));
        assertTrue("subscription expired", AiSubs.isAccountError(cues("Your subscription has expired.")));
        assertTrue("quota", AiSubs.isAccountError(cues("Quota exceeded for this month", "Limite diário excedido")));
        assertTrue("limite excedido", AiSubs.isAccountError(cues("O limite de pedidos foi excedido.")));
        assertTrue("maiúsculas", AiSubs.isAccountError(cues("A SUA CHAVE DE API NÃO FOI RECONHECIDA.")));
        assertTrue("legenda VTT", AiSubs.isAccountError("WEBVTT\n\n00:00:01.000 --> 00:00:09.000\n<i>Invalid API key</i>\n"));
    }

    @Test public void normalSubtitlesAreNeverTakenForAccountErrors() {
        // várias falas de diálogo que falam em "chave"/"key" (nenhuma é mensagem de erro) e uma legenda a sério com centenas de falas
        assertFalse(AiSubs.isAccountError(cues("Perdi a chave do carro.", "Procura na gaveta, a chave está lá.", "Não é a chave certa.", "A chave de casa não é a mesma.")));
        assertFalse("falas de diálogo em inglês", AiSubs.isAccountError(cues("Where is the key?", "The key is not here.", "Your key is in the drawer.")));
        assertFalse(AiSubs.isAccountError(srt(300)));
        // 1 fala de erro no meio de uma legenda normal (menos de metade das falas): não é apanhada
        assertFalse("uma fala suspeita entre falas normais", AiSubs.isAccountError(cues("Bom dia.", "Não, a chave de API não foi reconhecida, disse o polícia.", "Vamos embora.", "Depressa.", "Sim.")));
        // legenda longa em que o início repete o aviso: tem falas a mais para ser uma resposta de erro
        String[] many = new String[40];
        java.util.Arrays.fill(many, ERRO_PT);
        assertFalse("muitas falas: nunca é a resposta de erro", AiSubs.isAccountError(cues(many)));
        assertFalse(AiSubs.isAccountError((String) null));
        assertFalse(AiSubs.isAccountError(""));
        assertFalse("o aviso de tradução em curso continua a ser provisório (repete-se), não erro de conta", AiSubs.isAccountError(PLACEHOLDER));
    }

    @Test public void accountErrorStopsAtTheFirstRequestAndNeverKeepsTheTextNorTheKey() throws Exception {
        final String eco = "A sua chave de API (" + KEY + ") do Auto-Subs não foi reconhecida. Verifique em dash.auto-subs.example";
        String u = serve((n, path, o) -> send(o, 200, cues(eco, eco, eco)));
        long t0 = System.currentTimeMillis();
        HttpFetch.Patient p = AiSubs.fetch(u, 30_000);
        assertNull("nunca é devolvida como legenda", p.body);
        assertNull("nem guardada como amostra de diagnóstico", p.sample);
        assertTrue(p.broken);
        assertEquals(AiSubs.BROKEN_WHY, p.why);
        assertEquals("parou à 1.ª resposta, sem repetir", 1, p.attempts);
        assertEquals(1, hits.get());
        assertTrue("sem esperar (nenhum backoff)", System.currentTimeMillis() - t0 < 5_000);
        assertFalse(p.why.contains(KEY) || p.why.contains("127.0.0.1") || p.why.contains("dash."));
    }

    @Test public void aPlaceholderStillRepeatsAndAnHttp401IsAlsoMarkedBroken() throws Exception {
        String u = serve((n, path, o) -> { if (n < 3) send(o, 200, PLACEHOLDER); else send(o, 200, srt(100)); });
        HttpFetch.Patient p = AiSubs.fetch(u, 30_000);
        assertNotNull(p.body);
        assertFalse(p.broken);
        assertEquals(3, p.attempts);
        down();
        hits.set(0);
        String u2 = serve((n, path, o) -> send(o, 401, "unauthorized"));
        HttpFetch.Patient q = AiSubs.fetch(u2, 30_000);
        assertNull(q.body);
        assertTrue(q.broken);
        assertEquals(1, q.attempts);
    }

    @Test public void brokenAddonIsRememberedForTheSessionAndNotAskedAgain() {
        AiSubs.resetSession();
        try {
            SubtitleAddons.Addon ia = new SubtitleAddons.Addon("Auto-Subs", "http://127.0.0.1:1/" + KEY, true, true);
            SubtitleAddons.Addon hum = new SubtitleAddons.Addon("Outro", "http://127.0.0.1:2/" + KEY, true, false);
            java.util.List<SubtitleAddons.Addon> acct = java.util.Arrays.asList(ia, hum);
            assertEquals(3, SubtitleAddons.addonsFor(SubtitleSync.SUBS_BASE, acct).size());
            assertFalse(AiSubs.anyBroken());
            AiSubs.markBroken("auto-subs");   // o nome vem de Found.origin
            assertTrue(AiSubs.isBroken("Auto-Subs"));
            assertEquals("o addon de IA mal configurado já não é perguntado; o outro continua", 2, SubtitleAddons.addonsFor(SubtitleSync.SUBS_BASE, acct).size());
            AiSubs.skipBroken = false;   // teste em lote: pergunta sempre
            assertEquals(3, SubtitleAddons.addonsFor(SubtitleSync.SUBS_BASE, acct).size());
            assertTrue(AiSubs.takeWarning());
            assertFalse("o aviso só aparece uma vez por sessão", AiSubs.takeWarning());
            assertEquals(java.util.Collections.singletonList("auto-subs"), AiSubs.brokenNames());
        } finally { AiSubs.resetSession(); }
    }

    @Test public void warningTextIsShortUsefulAndCarriesNoAddressNorKey() {
        String w = AiSubs.warningText("Auto-Subs");
        assertEquals("Auto-Subs: a chave da conta não é válida — atualiza o addon na tua conta Stremio", w);
        String bad = AiSubs.warningText("https://x.example/" + KEY + "/manifest.json");
        assertFalse(bad.contains("http") || bad.contains("manifest"));
        assertEquals("Addon de IA: a chave da conta não é válida — atualiza o addon na tua conta Stremio", AiSubs.warningText(null));
    }

    // ---------- conta sem plano: o teste grátis terminou (achado real no Stremio oficial) ----------

    static final String PLANO_PT = "Seu teste grátis de 7 dias terminou. Planos pagos a partir de $1.99/mês — faça upgrade em dash.auto-subs.example/plano. Os títulos que você já assistiu continuam grátis para reassistir.";

    @Test public void freeTrialEndedMessageIsDetectedAsPlanNotAsKey() {
        assertEquals(AiSubs.PLAN_WHY, AiSubs.accountErrorReason(cues(PLANO_PT)));
        assertEquals(AiSubs.PLAN_WHY, AiSubs.accountErrorReason(cues(PLANO_PT, PLANO_PT)));
        assertEquals(AiSubs.PLAN_WHY, AiSubs.accountErrorReason(cues("Your free trial has ended. Upgrade to a paid plan from $1.99/month at dash.example.io")));
        assertEquals(AiSubs.PLAN_WHY, AiSubs.accountErrorReason(cues("Su prueba gratuita ha terminado. Planes de pago desde $1.99/mes.")));
        assertEquals(AiSubs.PLAN_WHY, AiSubs.accountErrorReason(cues("O seu período de teste expirou.")));
        assertEquals(AiSubs.PLAN_WHY, AiSubs.accountErrorReason(cues("Faça upgrade para o plano pago.")));
        assertEquals("a chave errada continua a ser chave/conta", AiSubs.BROKEN_WHY, AiSubs.accountErrorReason(cues(ERRO_PT, ERRO_PT)));
        assertTrue(AiSubs.isAccountError(cues(PLANO_PT)));
    }

    @Test public void planPatternsNeverCatchNormalDialogue() {
        assertNull(AiSubs.accountErrorReason(cues("O teste de matemática foi difícil.", "O período da aula terminou.", "Vou fazer o teste amanhã.", "Acabou o tempo.")));
        assertNull(AiSubs.accountErrorReason(cues("The trial ended yesterday.", "The judge said the plan was good.", "I paid the bill.", "It costs ten dollars a month.")));
        assertNull(AiSubs.accountErrorReason(cues("Não preciso de upgrade nenhum.", "O plano era simples.", "Pagaste a renda?", "Sim, paguei 800 por mês.")));
        assertNull("1 fala de plano entre falas normais", AiSubs.accountErrorReason(cues("Bom dia.", "O teste grátis terminou, disse ele.", "Vamos.", "Sim.", "Depressa.")));
        assertNull(AiSubs.accountErrorReason(srt(300)));
    }

    @Test public void planErrorStopsAtTheFirstRequestWithThePlanReason() throws Exception {
        String u = serve((n, path, o) -> send(o, 200, cues(PLANO_PT)));
        HttpFetch.Patient p = AiSubs.fetch(u, 30_000);
        assertNull(p.body);
        assertNull(p.sample);
        assertTrue(p.broken);
        assertEquals(AiSubs.PLAN_WHY, p.why);
        assertEquals(1, p.attempts);
        assertEquals(1, hits.get());
        assertFalse(p.why.contains(KEY) || p.why.contains("dash.") || p.why.contains("$"));
    }

    @Test public void planReasonHasItsOwnWarningAndReportLine() {
        AiSubs.resetSession();
        try {
            AiSubs.markBroken("Auto-Subs", AiSubs.PLAN_WHY);
            AiSubs.markBroken("Outro IA");   // chave
            assertTrue(AiSubs.isBroken("auto-subs"));
            assertEquals("Auto-Subs: o período grátis terminou — as traduções IA precisam de plano pago", AiSubs.warningText("Auto-Subs", AiSubs.PLAN_WHY));
            assertEquals("Auto-Subs: a chave da conta não é válida — atualiza o addon na tua conta Stremio", AiSubs.warningText("Auto-Subs", AiSubs.BROKEN_WHY));
            assertEquals("legenda_motivo=addon mal configurado (chave/conta) addon=Outro IA\nlegenda_motivo=addon sem plano (teste grátis terminou) addon=Auto-Subs\n", AiSubs.reportLines());
            AiSubs.skipBroken = true;
            SubtitleAddons.Addon ia = new SubtitleAddons.Addon("Auto-Subs", "http://127.0.0.1:1/" + KEY, true, true);
            assertEquals("addon sem plano também não é perguntado outra vez (só fica o principal)", 1, SubtitleAddons.addonsFor(SubtitleSync.SUBS_BASE, java.util.Collections.singletonList(ia)).size());
        } finally { AiSubs.resetSession(); }
    }
}
