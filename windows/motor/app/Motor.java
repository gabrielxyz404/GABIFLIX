package io.github.gabrielxyz404.gabiflix;

import android.app.Activity;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import io.github.gabrielxyz404.gabiflix.audiosync.PtVariant;
import io.github.gabrielxyz404.gabiflix.audiosync.Segment;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * O motor de legendas no Windows: um processo à parte que corre as MESMAS classes do Android (AudioSyncAuto, AudioSyncCore, SubtitleSync, NextPrep...) e fala com o leitor por
 * linhas JSON (stdin: ordens e estado do leitor; stdout: o que fazer). É o papel que a PlayerActivity tem no Android. Fecha sozinho quando o stdin fecha (o leitor fechou ou caiu).
 * Protocolo em windows/LEITOR.md. Endereços só passam pelo cano: nunca vão para o registo.
 */
public final class Motor {
    private static PrintStream saida;
    private static final Activity ACT = new Activity();
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final String ATRASOS = "atrasos";
    private static Sessao actual;

    public static void main(String[] a) throws Exception {
        saida = new PrintStream(new FileOutputStream(FileDescriptor.out), false, "UTF-8");
        System.setOut(System.err);   // nada mais escreve no cano
        android.content.Context.raiz = new File(a[0]);
        AudioCap.pesos = new File(a[1]);
        for (int i = 2; i + 1 < a.length; i += 2) ACT.extras.putString(a[i], a[i + 1]);   // só nos testes (gfAudio...)
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        enviar("m", "pronto");
        for (String l; (l = in.readLine()) != null; ) {
            final JSONObject o;
            try { o = new JSONObject(l); } catch (Exception e) { continue; }
            String c = o.optString("c");
            if (c.equals("cap")) AudioCap.resposta(o.optInt("id"), o.optBoolean("ok", false), o.optString("fim"), o.optDouble("pcm", 0), o.optDouble("seg", 0), o.optString("faixa"));   // nunca espera pelo fio principal
            else UI.post(() -> ordem(c, o));
        }
        Runtime.getRuntime().halt(0);
    }

    /** a biblioteca do Bergamot veio com a app (o processo dela carrega-a pelo java.library.path) */
    private static boolean podeTraduzir() { return BuildConfig.GF_BENCH || new File(System.getProperty("java.library.path"), System.mapLibraryName("gfbergamot")).isFile(); }

    /** o nome que o leitor do Windows dá à língua nos menus (escolhe por ele) */
    private static String nomeDe(String l) { String s = TrackMemory.langInPt(l); return Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    private static void ordem(String c, JSONObject o) {
        if (c.equals("abrir")) { if (actual != null) actual.fechar(); actual = new Sessao(o); actual.comecar(); return; }
        Sessao s = actual;
        if (s == null) return;
        switch (c) {
            case "estado": s.estado(o); break;
            case "usar": s.usar(o.optInt("i"), false); break;
            case "atraso": s.atrasoManual(o.optInt("ms")); break;
            case "sincronizar": s.sincronizar(); break;
            case "url": if (o.optString("url").startsWith("http")) s.url = o.optString("url"); break;
            case "traduzir": s.traduzir(); break;
            case "fontes": s.fontes(o); break;
            case "seguinte": s.seguinte(o.optString("id"), o.optString("url")); break;
            default: break;
        }
    }

    // ---------- o cano ----------
    public static void registo(String s) { enviar("m", "log", "t", SubtitleAddons.scrub(s)); }

    static void enviar(Object... kv) {
        StringBuilder b = new StringBuilder("{");
        for (int i = 0; i < kv.length; i += 2) { if (i > 0) b.append(','); texto(b, String.valueOf(kv[i])); b.append(':'); valor(b, kv[i + 1]); }
        b.append('}');
        synchronized (Motor.class) { saida.println(b); saida.flush(); }
    }
    private static void valor(StringBuilder b, Object v) {
        if (v == null) b.append("null");
        else if (v instanceof Number || v instanceof Boolean) b.append(v);
        else if (v instanceof List) { b.append('['); int n = 0; for (Object x : (List<?>) v) { if (n++ > 0) b.append(','); valor(b, x); } b.append(']'); }
        else if (v instanceof Object[]) { Object[] kv = (Object[]) v; b.append('{'); for (int i = 0; i < kv.length; i += 2) { if (i > 0) b.append(','); texto(b, String.valueOf(kv[i])); b.append(':'); valor(b, kv[i + 1]); } b.append('}'); }
        else texto(b, v.toString());
    }
    private static void texto(StringBuilder b, String s) {
        b.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 32) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        b.append('"');
    }

    // ---------- um vídeo aberto ----------
    private static final class Sessao implements AudioSyncAuto.Host {
        volatile String url;
        final String tipo, id, lingua, base;
        final List<String> doSite = new ArrayList<>();
        final List<SubtitleAddons.Addon> conta;
        final File pasta = new File(ACT.getCacheDir(), "legendas");
        final AudioSyncAuto auto;
        volatile boolean fechada, pausado = true, carregando = true, aTocar;
        volatile long t, tEm, dur;
        volatile int faixa = -1, atraso, perdidos = -1;
        volatile String hash, nome;
        volatile List<String> refTextos = Collections.emptyList();
        volatile List<long[]> refInicios = Collections.emptyList();
        /** as legendas, na ordem do menu (só o fio principal as muda) */
        volatile List<SubtitleSync.Cand> legendas = Collections.emptyList();
        volatile SubtitleSync.Cand ativa;
        boolean arrancou, prontas;
        AutoSync.Engine botao;
        int botaoGen, mexidas;
        boolean botaoACorrer;
        long[] abertura;
        /** a tradução do inglês para a língua das legendas (as regras são as do TradutorFlow): null se este PC não traduz ou a língua é o inglês */
        TradutorFlow tradutor;
        final boolean traduz, limite;
        List<SubtitleSync.Found> inglesas = new ArrayList<>();
        volatile SubtitleSync.Cand traduzida;
        /** as legendas do título quando o vídeo é outro: provam qual das outras fontes é a certa */
        final List<SubtitleSync.Cand> outroDe = new ArrayList<>();
        volatile boolean outroVideo, traduzidaMeia, pediu, faixas, ptVideo;
        boolean enVideo;
        int trFalas, trEstado;

        Sessao(JSONObject o) {
            url = o.optString("url"); tipo = o.optString("tipo"); id = o.optString("id");
            String l = o.optString("lingua"); lingua = l.isEmpty() ? "pt" : l;
            JSONArray s = o.optJSONArray("subs");
            for (int i = 0; s != null && i < s.length(); i++) if (s.optString(i).startsWith("http")) doSite.add(s.optString(i));
            conta = SubtitleAddons.accountAddons(o.optString("subBases"));
            traduz = o.optBoolean("traduzir", false); limite = o.optBoolean("limite", false);
            Object b = ACT.extras.get("subsBase");   // só nos testes: um addon de legendas falso
            base = b == null ? SubtitleSync.SUBS_BASE : b.toString();
            auto = new AudioSyncAuto(ACT, this);
            botao = auto.chain(new AutoSync.RefEngine(() -> refInicios, () -> legendas));
            auto.setProgress((i, n) -> UI.post(() -> { if (botaoACorrer) enviar("m", "estado", "t", "A ouvir o filme… parte " + i + " de " + n, "tom", 0); }));
        }

        void fechar() { fechada = true; auto.stop(); if (tradutor != null) tradutor.cancel(); CrashReporter.analiseHook = null; }

        void comecar() {
            Thread th = new Thread(() -> {
                try { procurar(); } catch (Throwable e) { registo("legendas: " + e); UI.post(() -> entregar(new ArrayList<>())); }
            }, "motor-legendas");
            th.setDaemon(true);
            th.start();
        }

        // ---------- procurar, descarregar e alinhar: a ordem de PlayerActivity.loadSubtitlesInBackground ----------
        private void procurar() throws Exception {
            boolean outra = !"pt".equals(lingua);
            SubtitleSync.VideoHash vh = NextPrep.hash(url);
            SubtitleSync.SearchResult sr = NextPrep.search(url, id);
            if (sr != null) registo("legendas deste episódio já preparadas no anterior: sem nova pesquisa");
            if (vh == null) vh = SubtitleSync.computeHashTimeboxed(url, 25000);
            hash = vh.hash;
            nome = SubtitleSync.fileNameOf(url, vh);
            registo("hash " + (vh.hash != null ? "calculado" : "não calculado: " + vh.error));
            if (sr == null && id.startsWith("tt")) {
                String extras = SubtitleSync.extras(vh, nome);
                if (!extras.isEmpty()) sr = SubtitleAddons.search(base, tipo, id, extras, nome, conta);
                if (sr == null || sr.pt.isEmpty() || sr.of(lingua).isEmpty()) {
                    SubtitleSync.SearchResult simples = SubtitleAddons.search(base, tipo, id, "", nome, conta);
                    if (sr == null) sr = simples;
                    else {
                        if (sr.pt.isEmpty()) sr.pt.addAll(simples.pt);
                        if (sr.refs.isEmpty()) { sr.refs.addAll(simples.refs); sr.refsAssumed = simples.refsAssumed; }
                        if (sr.en.isEmpty()) sr.en.addAll(simples.en);
                        sr.addOthers(simples);
                    }
                }
            }
            if (fechada) return;
            if (sr != null) inglesas = new ArrayList<>(sr.en);
            ArrayList<SubtitleSync.Found> quer = new ArrayList<>();
            HashSet<String> vistas = new HashSet<>();
            int max = outra ? SubtitlePre.MAX_DE : SubtitlePre.MAX_PT;
            if (sr != null) for (SubtitleSync.Found f : sr.of(lingua)) if (!f.ai && vistas.add(f.url)) quer.add(f);   // as traduzidas por IA demoram minutos a gerar: ainda não entram no Windows
            if (!outra) for (String u : doSite) if (vistas.add(u)) quer.add(new SubtitleSync.Found(u, false, "por"));
            while (quer.size() > max) quer.remove(quer.size() - 1);
            int principais = quer.size();
            if (!"en".equals(lingua) && sr != null && !sr.enMain.isEmpty()) quer.add(sr.enMain.get(0));   // uma inglesa no menu; nunca é alternativa às da língua

            pasta.mkdirs();
            File[] velhas = pasta.listFiles();
            if (velhas != null) for (File f : velhas) f.delete();
            ExecutorService pool = Executors.newFixedThreadPool(4, r -> { Thread x = new Thread(r, "motor-descarga"); x.setDaemon(true); return x; });
            List<String> refT = Collections.synchronizedList(new ArrayList<>());
            ArrayList<Future<long[]>> refF = new ArrayList<>();
            if (sr != null && !sr.refsAssumed) for (SubtitleSync.Found r : sr.refs) refF.add(pool.submit(() -> referencia(r.url, refT)));
            Future<EmbeddedSubs.Out> embF = null;
            if (refF.isEmpty() && principais > 0) embF = pool.submit(() -> {   // sem referência do hash: os tempos de uma legenda de outra língua que o próprio MKV traga
                EmbeddedSubs.Src es = EmbeddedSubs.source(url);
                if (es == null) return new EmbeddedSubs.Out();
                try { return EmbeddedSubs.foreignStarts(es, () -> fechada, SystemClock.uptimeMillis() + 12_000L, m -> registo(m)); } finally { es.close(); }
            });
            ArrayList<Callable<SubtitleSync.Cand>> jobs = new ArrayList<>();
            for (int i = 0; i < quer.size(); i++) { final int n = i; final SubtitleSync.Found f = quer.get(i); jobs.add(() -> candidata(f, n)); }
            ArrayList<SubtitleSync.Cand> ok = new ArrayList<>();
            SubtitleSync.Cand inglesa = null;
            int k = 0;
            for (Future<SubtitleSync.Cand> f : pool.invokeAll(jobs, 20, TimeUnit.SECONDS)) {
                SubtitleSync.Cand c = null;
                try { if (!f.isCancelled()) c = f.get(); } catch (Exception ignored) {}
                if (k++ >= principais) inglesa = c; else if (c != null) ok.add(c);
            }
            ArrayList<long[]> inicios = new ArrayList<>();
            for (Future<long[]> f : refF) try { long[] st = f.get(8, TimeUnit.SECONDS); if (st != null && st.length >= 20) inicios.add(st); } catch (Exception ignored) {}
            boolean emb = false;
            if (embF != null) try {
                EmbeddedSubs.Out eo = embF.get(6, TimeUnit.SECONDS);
                if (eo.starts != null && eo.starts.length >= 20) { inicios.add(eo.starts); emb = true; }
            } catch (Exception ignored) {}
            pool.shutdownNow();
            refTextos = new ArrayList<>(refT);
            refInicios = inicios;
            StringBuilder lg = new StringBuilder("alinhamento com " + inicios.size() + " referência(s):");
            SubtitleSync.AlignReport ar = SubtitleSync.alignAll(ok, inicios, lg);
            outroVideo = SubtitleSync.otherVideo(ok, emb, ar);
            if (outroVideo) for (SubtitleSync.Cand c : ok) if (c.text != null) outroDe.add(c);
            for (SubtitleSync.Cand c : ok) c.refEmb = emb && ar.refKind.equals("outro idioma");
            for (int i = 0; i < 100 && dur <= 0 && !fechada; i++) Thread.sleep(200);   // a ordem final usa a duração do filme
            ArrayList<SubtitleSync.Cand> fim = SubtitleSync.rank(ok, Math.max(0, dur), nome, lg);
            registo(lg.toString().replace('\n', ' '));
            if (inglesa != null) fim.add(inglesa);
            UI.post(() -> entregar(fim));
            if (outroVideo) { registo("VIDEO_OUTRO: nenhuma legenda do título bate com a do próprio vídeo"); enviar("m", "outro"); }
        }

        private static SubtitleSync.Cand candidata(SubtitleSync.Found f, int n) {
            String x = texto(f.url);
            return x == null ? null : doTexto(f, n, x);
        }
        private static String texto(String u) { try { return SubtitleText.decode(PlayerActivity.httpGet(u)); } catch (Exception e) { return null; } }

        private static SubtitleSync.Cand doTexto(SubtitleSync.Found f, int n, String x) {
            String l = SubtitleSync.otherLangOf(f.lang);
            if ("pt".equals(l) ? !SubtitleText.looksPortuguese(x) : !SubtitleText.looks(l, x)) return null;   // de outra língua com a etiqueta errada
            SubtitleSync.Cand c = new SubtitleSync.Cand();
            c.file = new File(new File(ACT.getCacheDir(), "legendas"), (n + 1) + (x.startsWith("WEBVTT") ? ".vtt" : ".srt"));
            try { Files.write(c.file.toPath(), x.getBytes(StandardCharsets.UTF_8)); } catch (java.io.IOException e) { return null; }
            c.uri = Uri.fromFile(c.file); c.url = f.url; c.text = c.rawText = x; c.lastMs = SubtitleText.lastCueEnd(x); c.rank = n;
            c.hashMatch = f.hashMatch; c.rel = f.rel; c.origin = f.origin; c.lang = f.lang; c.fpsMilli = f.fpsMilli;
            c.ptVariant = "pt".equals(l) ? PtVariant.detect(f.lang, x) : PtVariant.UNKNOWN;
            return c;
        }

        private static long[] referencia(String u, List<String> textos) {
            String x = texto(u);
            if (x == null) return null;
            long[] st = SubtitleAlign.alignStarts(x);
            if (st != null && st.length >= 20 && x.length() <= 700_000) synchronized (textos) { if (textos.size() < 3) textos.add(x); }
            return st;
        }

        private void entregar(List<SubtitleSync.Cand> l) {
            if (fechada) return;
            legendas = l;
            prontas = true;
            ArrayList<Object> v = new ArrayList<>();
            for (SubtitleSync.Cand c : l) v.add(new Object[]{"nome", labelOf(c), "ficheiro", c.file.getAbsolutePath(), "fim", c.speechEnd()});
            enviar("m", "legendas", "lista", v);
            if (TradutorRegras.target(lingua) && podeTraduzir()) comecarTradutor();
        }

        // ---------- tradução do inglês: o que a PlayerActivity faz em startTradutor, lateAttachTr e growTr ----------
        private void comecarTradutor() {
            final Sessao eu = this;
            final boolean mentira = BuildConfig.GF_BENCH;
            tradutor = new TradutorFlow(new TradutorFlow.Host() {
                @Override public android.content.Context ctx() { return ACT; }
                @Override public boolean dead() { return fechada; }
                @Override public boolean videoBusy() { return carregando; }
                @Override public boolean subsAttached() { return faixas; }
                @Override public boolean aiStarted() { return false; }
                @Override public boolean videoIsOther() { return outroVideo; }
                @Override public boolean aiPending() { return false; }
                @Override public boolean ptAvailable() { for (SubtitleSync.Cand c : legendas) if (humana(c)) return true; return false; }
                @Override public boolean embeddedPtFull() { return ptVideo; }
                @Override public String titleId() { return id; }
                @Override public String fileId() { return hash != null ? hash : String.valueOf(nome); }
                @Override public String videoUrl() { return url; }
                @Override public long positionMs() { return timeMs(); }
                @Override public String fetchText(String u) { return texto(u); }
                @Override public void log(String s) { registo(s); }
                @Override public void notice(String s, int ms) { eu.notice(s); }
                @Override public void deliver(TradutorFlow.Result r) { UI.post(() -> juntar(r)); }
                @Override public void report(String body, String result) { CrashReporter.analise("traducao_aparelho", result, "", 1.0, 0, 0, "traducao", null, dur, 1, body.replace("nativo arm64", "nativo Windows")); }
                @Override public boolean metered() { return limite; }
                /** com limite de dados só se descarrega o modelo quando é a pessoa a pedir a tradução */
                @Override public boolean askDownload(int mb) { return pediu; }
                @Override public boolean testFake() { return mentira; }
                @Override public boolean offline() { return false; }
                @Override public long testSlowMs() { return Long.getLong("gf.lento", 0); }
                @Override public void manualFailed(String why) { UI.post(() -> { pediu = false; eu.notice(why.replace("telemóvel", "PC")); dizerTraduzir(); }); }
            }, inglesas, lingua);
            // o som recusou todas as portuguesas: a tradução da inglesa que prova a versão passa a servir
            CrashReporter.analiseHook = (origem, resultado) -> {
                if (!"automatico".equals(origem) || !"sem_confianca".equals(resultado)) return;
                UI.post(() -> {
                    int n = 0;
                    for (SubtitleSync.Cand c : legendas) if (humana(c)) n++;
                    if (!fechada && traduz && ativa != null && humana(ativa)) tradutor.ptNotConfirmed(ativa, n);
                });
            };
            if (traduz) { if (outroVideo) tradutor.otherVideo(); else tradutor.start(); } else registo("tradução: desligada nas definições (só a pedido)");
            dizerTraduzir();
        }
        private boolean humana(SubtitleSync.Cand c) { return c != traduzida && lingua.equals(SubtitleSync.otherLangOf(c.lang)); }

        /** as outras fontes do título (a app é que as pede aos addons): responde com o endereço da que é mesmo este episódio, ou vazio */
        void fontes(JSONObject o) {
            EpisodeFlow.Src cur = fonte(o.optJSONObject("actual"));
            List<EpisodeFlow.Src> todas = new ArrayList<>();
            JSONArray l = o.optJSONArray("lista");
            for (int i = 0; l != null && i < l.length(); i++) todas.add(fonte(l.optJSONObject(i)));
            HashSet<String> ids = conjunto(o.optJSONArray("ids")), urls = conjunto(o.optJSONArray("urls"));
            List<long[]> inicios = new ArrayList<>();
            long[] fins = new long[outroDe.size()]; int[] fps = new int[fins.length];
            for (int i = 0; i < fins.length; i++) { SubtitleSync.Cand c = outroDe.get(i); inicios.add(SubtitleAlign.alignStarts(c.text)); fins[i] = c.lastMs; fps[i] = c.fpsMilli; }
            Thread th = new Thread(() -> {
                EpisodeFlow.Src p = null;
                try { p = OutroVideo.find(cur, todas, ids, urls, o.optString("titulo"), inicios, fins, fps, Math.max(0, dur), () -> fechada, m -> registo(m)); } catch (Throwable e) { registo("vídeo errado: a procura falhou: " + e); }
                if (!fechada) enviar("m", "certa", "url", p == null ? "" : p.url);
            }, "motor-outro-video");
            th.setDaemon(true);
            th.start();
        }
        private static EpisodeFlow.Src fonte(JSONObject j) {
            EpisodeFlow.Src s = new EpisodeFlow.Src();
            s.addon = j.optString("addon"); s.name = j.optString("nome"); s.title = j.optString("texto"); s.filename = j.optString("ficheiro"); s.size = j.optLong("tamanho"); s.url = j.optString("url");
            return s;
        }
        private static HashSet<String> conjunto(JSONArray a) { HashSet<String> h = new HashSet<>(); for (int i = 0; a != null && i < a.length(); i++) h.add(a.optString(i)); return h; }

        void traduzir() {
            if (tradutor == null || traduzida != null || tradutor.busy()) return;
            pediu = true;
            tradutor.request();
            dizerTraduzir();
        }

        /** o que o menu das legendas mostra: 0 = nada, 1 = «Traduzir do inglês», 2 = a traduzir */
        private void dizerTraduzir() {
            int e = tradutor == null || traduzida != null || inglesas.isEmpty() && !enVideo ? 0 : pediu ? 2 : 1;
            if (e != trEstado) { trEstado = e; enviar("m", "traduzir", "n", e); }
        }

        private void juntar(TradutorFlow.Result r) {
            if (fechada) return;
            if (traduzida != null) {
                if (!traduzidaMeia || r.partial && r.translated < trFalas) return;
                traduzida.text = traduzida.rawText = r.srt; traduzida.lastMs = SubtitleText.lastCueEnd(r.srt);
                gravar(traduzida);
            } else {
                boolean ha = false;
                for (SubtitleSync.Cand c : legendas) ha |= humana(c);
                if (ha && !r.forced && !r.manual) { registo("tradução: ignorada, entretanto há uma na língua"); return; }
                SubtitleSync.Found f = new SubtitleSync.Found("traducao:" + r.engineId, r.hashMatch, TradutorRegras.code(lingua));
                f.origin = "Tradução no aparelho";
                SubtitleSync.Cand c = doTexto(f, 900, r.srt);
                if (c == null) { registo("tradução: o resultado não passou como legenda PT"); return; }
                traduzida = c;
                ArrayList<SubtitleSync.Cand> l = new ArrayList<>(legendas);
                l.add(c);
                legendas = l;
                enviar("m", "juntar", "nome", labelOf(c), "ficheiro", c.file.getAbsolutePath(), "pedida", r.manual || pediu);
                dizerTraduzir();
            }
            trFalas = r.translated;
            traduzidaMeia = r.partial;
            if (!r.partial && !outroVideo) enviar("m", "traduzida", "ficheiro", traduzida.file.getAbsolutePath(), "lingua", lingua, "id", hash != null ? hash : String.valueOf(nome));   // completa: a app guarda-a na conta
            if (!r.partial) CrashReporter.analise("traducao_aparelho", "ok", r.source.label, 1.0, 0, 0, "traducao", null, dur, 1, TradutorFlow.reportBody(r, null, 0).replace("nativo arm64", "nativo Windows"));
        }
        private void gravar(SubtitleSync.Cand c) {
            try { Files.write(c.file.toPath(), c.text.getBytes(StandardCharsets.UTF_8)); } catch (java.io.IOException e) { registo("não gravou a legenda"); return; }
            enviar("m", "texto", "i", legendas.indexOf(c));
        }

        // ---------- ordens do leitor ----------
        void estado(JSONObject o) {
            aTocar = o.optBoolean("tocar", false); carregando = o.optBoolean("carregar", false); pausado = o.optBoolean("pausa", false);
            t = o.optLong("t"); tEm = SystemClock.uptimeMillis(); dur = o.optLong("dur"); faixa = o.optInt("audio"); perdidos = o.optInt("perdidos");
            long livre = o.optLong("livre");
            if (livre > 0) android.app.ActivityManager.livre = livre;
            ptVideo = o.optBoolean("ptVideo", false); enVideo = o.optBoolean("enVideo", false); faixas = prontas && o.optBoolean("faixas", false);
            dizerTraduzir();
            if (!arrancou && aTocar && t > 0) { arrancou = true; auto.start(); }
            if (abertura == null && !id.isEmpty()) { abertura = IntroStore.range(ACT, id); if (abertura != null) enviar("m", "abertura", "de", abertura[0], "ate", abertura[1]); }
        }

        /** a legenda em uso (-1 = nenhuma das nossas) */
        void usar(int i, boolean peloMotor) {
            SubtitleSync.Cand c = i >= 0 && i < legendas.size() ? legendas.get(i) : null;
            if (c == ativa) return;
            if (!peloMotor && botaoACorrer) { botaoGen++; botaoACorrer = false; auto.cancelButton(); enviar("m", "estado", "t", "", "tom", 0); }
            ativa = c;
            if (c == null) return;
            atraso = savedDelay(keyOfCand(c));
            enviar("m", "atraso", "ms", atraso);
        }

        void atrasoManual(int ms) { mexidas++; atraso = ms; guardar(); }
        private void guardar() { if (ativa != null) ACT.getSharedPreferences(ATRASOS, 0).edit().putInt(keyOfCand(ativa), atraso).apply(); }

        void sincronizar() {
            if (botaoACorrer) return;
            final SubtitleSync.Cand c = ativa;
            if (c == null || c.text == null) { fimBotao("Escolhe uma legenda descarregada (Legendas) e volta a tentar.", 2); return; }
            if (c == traduzida && traduzidaMeia) { fimBotao("Ainda estou a traduzir o resto da legenda. Tenta de novo daqui a pouco.", 2); return; }
            if (!aTocar || carregando) { fimBotao("O vídeo ainda está a carregar. Tenta daqui a pouco.", 2); return; }
            final int gen = ++botaoGen, d0 = atraso, m0 = mexidas;
            final long agora = timeMs();
            botaoACorrer = true;
            auto.setButtonKey(keyOfCand(c));
            enviar("m", "estado", "t", "A sincronizar…", "tom", 0);
            Thread th = new Thread(() -> {
                AutoSync.Result r;
                try { r = botao.sync(c, agora, d0); } catch (Throwable e) { r = AutoSync.Result.failed("erro: " + e); }
                final AutoSync.Result f = r;
                UI.post(() -> { if (gen == botaoGen && !fechada) { botaoACorrer = false; acabou(f, m0); } });
            }, "motor-botao");
            th.setDaemon(true);
            th.start();
        }

        /** PlayerActivity.finishAutoSync */
        private void acabou(AutoSync.Result r, int m0) {
            registo("sincronização: resultado=" + r.status + " atraso=" + r.delayMs + " ms escala=" + r.scale + " (" + r.note + ")");
            if (mexidas != m0) { fimBotao("Ajuste manual feito: não alterei.", 0); return; }
            if (r.status == AutoSync.FIXED) {
                boolean escala = r.fromAudio && Math.abs(r.scale - 1.0) > 1e-9;
                applyDelay(r.delayMs, true);
                if (escala) applyDelay(AudioSyncAuto.delayAt(r.scale, r.offsetMs, timeMs()), false);
                auto.noteExternalDelay();
                fimBotao("Legenda sincronizada (" + SubtitleSync.signedSecs(atraso) + ")" + (escala ? ", velocidade corrigida" : ""), 1);
            } else if (r.status == AutoSync.OK) {
                auto.noteExternalDelay();
                fimBotao("A legenda já estava certa" + (atraso != 0 ? " (" + SubtitleSync.signedSecs(atraso) + " confere)" : ""), 1);
            } else fimBotao((r.userMsg != null ? r.userMsg : "Não consegui acertar esta legenda.") + " Ajusta à mão com os botões.", 2);
        }
        private void fimBotao(String s, int tom) { enviar("m", "botao", "t", s, "tom", tom); }

        void seguinte(String idSeguinte, String u) {
            NextPrep.start(ACT, "series", idSeguinte, u, id, url, base, conta, () -> carregando, () -> fechada, lingua, traduz && TradutorRegras.target(lingua) && podeTraduzir(), m -> registo(m));
        }

        // ---------- AudioSyncAuto.Host ----------
        @Override public boolean playing() { return aTocar && !carregando; }
        @Override public boolean buffering() { return carregando; }
        @Override public boolean paused() { return pausado; }
        @Override public void corrected() { enviar("m", "acertadas"); }
        /** o estado chega a cada meio segundo: entre dois, o relógio */
        @Override public long timeMs() { return playing() ? t + Math.min(700, SystemClock.uptimeMillis() - tEm) : t; }
        @Override public long durationMs() { return dur; }
        @Override public String url() { return url; }
        @Override public SubtitleSync.Cand activeCand() { return outroVideo && ativa != traduzida || ativa != null && ativa == traduzida && traduzidaMeia ? null : ativa; }   // com a tradução a meio não se analisa
        @Override public String delayKey() { return keyOfCand(ativa); }
        @Override public int delayMs() { return atraso; }
        @Override public int savedDelay(String k) { return k == null ? 0 : ACT.getSharedPreferences(ATRASOS, 0).getInt(k, 0); }
        @Override public void applyDelay(int ms, boolean guarda) {
            atraso = Math.max(-600_000, Math.min(600_000, ms));
            if (guarda) guardar();
            enviar("m", "atraso", "ms", atraso);
        }
        @Override public void notice(String s) { enviar("m", "aviso", "t", s); }
        @Override public List<SubtitleSync.Cand> candidates() {
            ArrayList<SubtitleSync.Cand> l = new ArrayList<>();
            for (SubtitleSync.Cand c : legendas) if (SubtitleSync.otherLangOf(c.lang).equals(lingua) && !(c == traduzida && traduzidaMeia)) l.add(c);   // só as da língua mostrada: a inglesa nunca é alternativa
            return l;
        }
        /** por filme, ficheiro e legenda (com a reescrita automática que levou): só impressões, nunca o endereço */
        @Override public String keyOfCand(SubtitleSync.Cand c) {
            if (c == null) return null;
            String f = hash != null ? "h:" + hash : nome != null ? "f:" + nome : "u:" + Integer.toHexString(url.split("\\?")[0].hashCode());
            return "d3:" + (id.isEmpty() ? "u" : id) + "|" + f + "|" + Integer.toHexString(c.url.hashCode()) + "#" + c.sig;
        }
        @Override public String labelOf(SubtitleSync.Cand c) {
            if (c == traduzida) return nomeDe(lingua) + " (tradução no aparelho)";
            String l = SubtitleSync.otherLangOf(c.lang);
            int n = 0;
            for (SubtitleSync.Cand x : legendas) { if (SubtitleSync.otherLangOf(x.lang).equals(l)) n++; if (x == c) break; }
            String s = !"pt".equals(l) ? nomeDe(l)
                    : c.ptVariant == PtVariant.PT ? "Português (Portugal)" : c.ptVariant == PtVariant.BR ? "Português (Brasil)" : "Português";
            return s + " " + n + (c.origin == null || c.origin.isEmpty() ? "" : " · " + c.origin);
        }
        @Override public boolean switchTo(SubtitleSync.Cand c) {
            int i = legendas.indexOf(c);
            if (i < 0) return false;
            enviar("m", "usar", "i", i);
            usar(i, true);
            return true;
        }
        @Override public void applyPieces(SubtitleSync.Cand c, Segment[] sg) {
            if (c == null || sg == null || sg.length < 2) return;
            long[] cortes = new long[sg.length - 1], off = new long[sg.length];
            for (int i = 0; i < sg.length; i++) { off[i] = Math.round(sg[i].offsetMs); if (i > 0) cortes[i - 1] = sg[i].fromSubMs; }
            c.text = SubtitleAlign.transformSegments(c.rawText, sg[0].scale, cortes, off);   // sempre sobre o original: nunca duas vezes
            gravar(c);
        }
        @Override public long lostFrames() { return perdidos; }
        @Override public String debug() { return "tocando=" + aTocar + " carregando=" + carregando + " legendas=" + legendas.size() + " ativa=" + legendas.indexOf(ativa); }
        @Override public int audioTrackId() { return faixa; }
        @Override public void status(String s, int tom) { if (!botaoACorrer) enviar("m", "estado", "t", s == null ? "" : s, "tom", tom); }
        @Override public List<String> refTexts() { return refTextos; }
        @Override public String videoName() { return nome == null ? "" : nome; }
        @Override public String subSource() { return ativa == null ? "?" : "externa addon=" + ativa.origin; }
    }
}
