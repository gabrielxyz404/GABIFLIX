package io.github.gabrielxyz404.gabiflix;

import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.widget.FrameLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import io.github.gabrielxyz404.gabiflix.audiosync.SourceNotice;

import java.text.SimpleDateFormat;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/**
 * Próximo episódio automático e fonte de reserva do player (celular e TV). A lógica pura está em {@link EpisodeFlow}; aqui ficam o cartão, os
 * pedidos aos addons (sempre em thread à parte) e a passagem para o vídeo seguinte. O PlayerActivity só chama tick() (a cada 0,5 s), onEnded(),
 * onGiveUp() e refreshedUrl() e atende os pedidos de PlayerActivity.openNext / openPicker / openSwitch.
 *
 * Extras da Intent (todos opcionais; sem eles o player continua como antes):
 *   gfBases      [{"n":addon,"b":endereço}] dos addons de fontes da conta
 *   gfSubBases   [{"n":addon,"b":endereço}] dos addons de LEGENDAS da conta (o endereço pode levar uma chave pessoal: nunca em logs nem relatórios)
 *   gfSrcAddon, gfSrcName, gfSrcTitle, gfSrcFile, gfSrcSize   a fonte que está tocando (para achar a parecida no episódio seguinte)
 *   gfMetaBase   endereço-base dos addons de fichas (senão o Cinemeta)
 *   gfSwitches, gfTried   quantas trocas de fonte já houve neste episódio e as fontes já tentadas
 */
final class PlayerFlow {
    static final String X_BASES = "gfBases", X_SUB_BASES = "gfSubBases", X_SRC_ADDON = "gfSrcAddon", X_SRC_NAME = "gfSrcName", X_SRC_TITLE = "gfSrcTitle", X_SRC_FILE = "gfSrcFile",
            X_SRC_SIZE = "gfSrcSize", X_META_BASE = "gfMetaBase", X_SWITCHES = "gfSwitches", X_TRIED = "gfTried", X_NOTICE = "gfNotice", X_VERSW = "gfVerSw";
    /** trocas de fonte seguidas permitidas por episódio, e renovações de link por sessão (nunca em ciclo) */
    static final int MAX_SWITCHES = 3, MAX_REFRESH = 3;
    /** trocas por "fonte de outra versão" por título (dentro das MAX_SWITCHES; nunca em ciclo: as fontes já tentadas viajam em gfTried) */
    static final int MAX_VER_SWITCHES = 2;

    /** o próximo episódio já resolvido: src == null = nenhuma fonte "igual" achada, abre-se a janela normal de fontes */
    static final class Next {
        String id, label, shortLabel;
        int season, episode;
        EpisodeFlow.Src src;
    }

    private final PlayerActivity a;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<String[]> bases;
    private final String type, videoId, seriesId, metaBase;
    private final boolean series;
    private final EpisodeFlow.Src cur;
    private final Set<String> triedIds = new HashSet<>(), triedUrls = new HashSet<>();
    private int switches, refreshes, verSwitches;
    private final NextUpCard card;
    private final EpisodeFlow.Gate gate = new EpisodeFlow.Gate();
    private long minLenMs = 4 * 60_000L;
    private volatile Next next;
    private volatile boolean resolving, resolved, destroyed, switching;
    private EpisodeFlow.CreditsAt credits;
    private long creditsLen = -1, creditsAt = 0;
    private long remainingMs;
    private long lastCountTick;
    private String catalogTitle = "";

    PlayerFlow(PlayerActivity a, FrameLayout root, boolean tv, String type, String videoId) {
        this.a = a;
        this.type = type == null ? "" : type;
        this.videoId = videoId == null ? "" : videoId;
        Intent in = a.getIntent();
        bases = SourceResolver.parseBases(a.offline() ? null : in.getStringExtra(X_BASES));
        if (a.offline()) resolved = noticeChecked = shortCleared = verChecked = true;   // filme transferido: nada a perguntar à rede (episódio seguinte, ficha, outras fontes)
        metaBase = in.getStringExtra(X_META_BASE);
        series = "series".equals(this.type) && EpisodeFlow.parseEpisodeId(this.videoId) != null;
        seriesId = EpisodeFlow.seriesIdOf(this.videoId);
        cur = new EpisodeFlow.Src();
        cur.addon = nz(in.getStringExtra(X_SRC_ADDON));
        cur.name = nz(in.getStringExtra(X_SRC_NAME));
        cur.title = nz(in.getStringExtra(X_SRC_TITLE));
        cur.filename = nz(in.getStringExtra(X_SRC_FILE));
        cur.size = in.getLongExtra(X_SRC_SIZE, 0);
        cur.url = nz(in.getStringExtra(PlayerActivity.EXTRA_URL));
        if (cur.filename.isEmpty()) { try { String f = SubtitleSync.fileNameOf(cur.url, null); if (f != null) cur.filename = f; } catch (Throwable ignored) {} }
        if (cur.size <= 0) cur.size = EpisodeFlow.sizeFromText(cur.title);
        switches = in.getIntExtra(X_SWITCHES, 0);
        verSwitches = in.getIntExtra(X_VERSW, 0);
        catalogTitle = nz(in.getStringExtra(PlayerActivity.EXTRA_TITLE));
        try {
            JSONArray t = new JSONArray(nz(in.getStringExtra(X_TRIED)).isEmpty() ? "[]" : in.getStringExtra(X_TRIED));
            for (int i = 0; i < t.length(); i++) { String s = t.optString(i); if (s.startsWith("http")) triedUrls.add(s); else triedIds.add(s); }
        } catch (Throwable ignored) {}
        triedIds.add(EpisodeFlow.identity(cur));
        triedUrls.add(cur.url);
        if (BuildConfig.GF_BENCH) try { String m = in.getStringExtra("gfFlowMinLenMs"); if (m != null) minLenMs = Long.parseLong(m); } catch (Throwable ignored) {}   // só nos testes

        card = new NextUpCard(a, tv);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        int side = Math.round(Math.max(a.getResources().getDisplayMetrics().widthPixels, a.getResources().getDisplayMetrics().heightPixels) * 0.04f);
        lp.rightMargin = side;
        lp.bottomMargin = Math.round(a.getResources().getDisplayMetrics().density * (tv ? 96 : 84));   // acima da barra de baixo dos controles
        root.addView(card, lp);
        card.setListener(new NextUpCard.Listener() {
            @Override public void onWatchNow() { watchNow(); }
            @Override public void onCancel() { cancel(); }
        });
        String n = in.getStringExtra(X_NOTICE);
        if (n != null) ui.postDelayed(() -> a.flowNotice(n), 2500);
    }

    private static String nz(String s) { return s == null ? "" : s; }

    boolean cardShown() { return card.isUp(); }
    boolean onKey(int code, boolean down, int repeat) { return card.isUp() && card.onKey(code, down, repeat); }
    void destroy() { destroyed = true; ui.removeCallbacksAndMessages(null); }
    int switches() { return switches; }
    Next next() { return next; }

    // ---------- próximo episódio ----------

    private static String today() {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new java.util.Date());
    }

    private void resolveNext() {
        if (resolving || resolved) return;
        resolving = true;
        Thread t = new Thread(() -> {
            Next n = null;
            try {
                JSONArray vids = SourceResolver.videos(metaBase, seriesId, 9000);
                String nid = EpisodeFlow.nextEpisodeId(vids, videoId, today());
                if (nid != null) {
                    n = new Next();
                    n.id = nid;
                    String[] p = EpisodeFlow.parseEpisodeId(nid);
                    n.season = Integer.parseInt(p[1]); n.episode = Integer.parseInt(p[2]);
                    String name = "";
                    for (int i = 0; i < vids.length(); i++) { JSONObject v = vids.optJSONObject(i); if (v != null && nid.equals(v.optString("id"))) { name = v.optString("name", v.optString("title", "")); break; } }
                    n.shortLabel = "T" + n.season + " E" + n.episode;
                    n.label = "T" + n.season + " · E" + n.episode + (name.isEmpty() ? "" : "  —  " + name);
                    if (!bases.isEmpty()) {
                        List<EpisodeFlow.Src> found = SourceResolver.streams(bases, "series", nid, 10000);
                        n.src = EpisodeFlow.matchNext(cur, found);
                        if (n.src != null) { final Next fn = n; ui.post(() -> a.prepNext(fn)); }
                        a.glog("próximo episódio: " + n.id + " fontes=" + found.size() + " igual=" + (n.src == null ? "nenhuma (abre a janela de fontes)" : n.src.addon + " | " + n.src.filename));
                    } else a.glog("próximo episódio: " + n.id + " sem addons: abre a janela de fontes");
                } else a.glog("próximo episódio: não há (última temporada/episódio ou ainda não estreou)");
            } catch (Throwable e) { a.glog("próximo episódio: não resolveu: " + e); }
            next = n;
            resolved = true;
            resolving = false;
        }, "gf-proximo");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.start();
    }

    private void refreshCredits(long len) {
        long now = SystemClock.uptimeMillis();
        if (credits != null && creditsLen == len && now - creditsAt < 4000) return;
        creditsAt = now;
        creditsLen = len;
        EpisodeFlow.CreditsAt c = EpisodeFlow.creditsStart(len, a.flowChapterNames(), a.flowChapterStarts(), a.flowLastCueEnd());
        if (credits == null || credits.ms != c.ms) a.glog("créditos: começam em " + c.ms + " ms de " + len + " ms (" + c.how + ")");
        credits = c;
    }

    /**
     * O genérico final já começou (capítulo de créditos, ou a cauda sem falas da legenda)? Quem fecha o player a meio do genérico, num filme ou num
     * episódio, acabou de ver: o Continuar a ver não o guarda a meio (os genéricos de 8 a 12 min dos filmes de 2 h passam dos 8 % dos 92 %).
     * Corre na thread da tela, a cada guardar do progresso (~5 s).
     */
    boolean creditsReached(long timeMs, long lenMs) {
        if (destroyed || lenMs <= 0 || timeMs <= 0) return false;
        try { refreshCredits(lenMs); } catch (Throwable t) { return false; }
        return EpisodeFlow.creditsReached(timeMs, lenMs, credits);
    }

    /** onde começa o genérico (ms), só quando se sabe pelo vídeo ou pela legenda; 0 = palpite pelos últimos segundos, não serve de regra */
    long creditsKnown(long lenMs) {
        if (destroyed || lenMs < 4 * 60_000L) return 0;
        try { refreshCredits(lenMs); } catch (Throwable t) { return 0; }
        return credits == null || "fim".equals(credits.how) ? 0 : credits.ms;
    }

    // ---------- ficheiro de aviso (v4/B2) ----------
    private boolean noticeChecked;
    private long noticeSeenAt, noticeLen = -1;
    private volatile boolean noticePending;
    private volatile boolean shortCleared;   // o ficheiro é curto mas o título também: progresso normal
    /** ficheiro curto (<= 3 min) que é um vídeo de aviso, ou ainda por decidir: o progresso não se grava (com 8 s de duração qualquer ponto contava como «visto») */
    boolean shortUndecided(long lenMs) { return !videoId.isEmpty() && lenMs > 0 && lenMs <= SourceNotice.MAX_NOTICE_MS && !shortCleared; }
    /** a verificação do ficheiro de aviso está a decidir: o fim do vídeo não o marca como visto até haver veredito */
    boolean noticePending() { return noticePending; }

    /**
     * O ficheiro que está a tocar é um vídeo de aviso (dura segundos, o título dura dezenas de minutos)? Vale para qualquer serviço: compara a duração real com a da ficha
     * (SourceNotice.byDuration). Barato: um ficheiro normal é despachado pela duração, sem rede; só um ficheiro curto (<= 3 min) pede a ficha, numa thread à parte, e só depois
     * de a duração se manter igual durante 1 s (a duração inicial do leitor pode estar errada). Se for aviso, passa à fonte seguinte (a mesma troca da fonte morta).
     */
    private void checkNotice(long lenMs) {
        if (noticeChecked) return;
        if (lenMs > SourceNotice.MAX_NOTICE_MS) { noticeChecked = true; return; }
        long now = SystemClock.uptimeMillis();
        if (noticeLen != lenMs) { noticeLen = lenMs; noticeSeenAt = now; return; }
        if (now - noticeSeenAt < 1000) return;
        noticeChecked = true;
        if (videoId.isEmpty()) return;
        final boolean canSwitch = !bases.isEmpty() && switches < MAX_SWITCHES;   // sem outra fonte para onde ir, o veredito serve só para não gravar o aviso como visto
        final long len = lenMs;
        noticePending = true;
        Thread t = new Thread(() -> {
            long exp = SourceResolver.runtimeMs(metaBase, series ? "series" : "movie", series ? seriesId : videoId, 8000);
            if (!SourceNotice.byDuration(len, exp)) {
                shortCleared = exp > 0 || len >= 30_000;   // sem duração na ficha, só um vídeo de poucos segundos continua suspeito
                noticePending = false;
                return;
            }
            ui.post(() -> {
                noticePending = false;
                if (destroyed || switching) return;
                a.glog("fonte de aviso: o ficheiro dura " + len / 1000 + " s e o título " + exp / 60_000 + " min: passa à fonte seguinte");
                a.noticeFile();
                if (!canSwitch) { a.flowNoFallback(); return; }
                if (!onGiveUp(Math.max(0, a.getIntent().getLongExtra(PlayerActivity.EXTRA_START, 0)))) a.flowNoFallback();
            });
        }, "gf-aviso");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.start();
    }

    // ---------- fonte de outra versão (SourceVersion) ----------
    private boolean subOk, audioRefused, verChecked, verPending;

    /** a frase do aviso (na TV diz como pedir outra fonte: o comando só tem OK) */
    static String versionMessage(boolean tv) { return SourceVersion.MESSAGE + (tv ? " (OK)" : " (toca aqui)"); }

    /** o texto de estado do motor de áudio (thread da tela): recusa "não casa" arma a regra; confirmação (ou ajuste do utilizador) desliga-a para sempre */
    void onAudioStatus(String text) {
        if (destroyed) return;
        if (SourceVersion.audioAcceptedText(text)) { subOk = true; return; }
        if (SourceVersion.audioRefusedText(text)) audioRefused = true;
    }

    /** o botão Sincronizar acabou: certa/acertada desliga a regra; recusada arma-a */
    void onButtonResult(boolean accepted, String userMsg) {
        if (accepted) subOk = true; else onAudioStatus(userMsg);
    }

    /**
     * Sem pedidos extra no arranque: só corre depois de o áudio ter recusado a legenda. Primeiro uma conta local (a duração do leitor contra o fim das legendas); só se nenhuma
     * legenda a explica é que se pede o runtime do catálogo (uma vez, em fundo). Séries, legenda que acertou ou mexida à mão: nunca.
     */
    private void checkVersion(final long lenMs, final long posMs) {
        if (verChecked || verPending || series || subOk || a.flowUserEdits() > 0) return;
        verChecked = true;
        final long[][] ends = a.flowSubEnds();
        final long[] e = ends[0];
        final int[] f = new int[e.length];
        for (int i = 0; i < f.length; i++) f[i] = (int) ends[1][i];
        if (!SourceVersion.worthAsking(lenMs, e, f, series, false)) { a.glog("fonte de outra versão: a duração (" + lenMs / 1000 + " s) é explicada pelas legendas: nada a fazer"); return; }
        verPending = true;
        Thread t = new Thread(() -> {
            long exp = SourceResolver.runtimeMs(metaBase, "movie", videoId, 8000);
            final boolean other = SourceVersion.otherVersion(lenMs, exp, e, f, false, false);
            final long fexp = exp;
            ui.post(() -> {
                verPending = false;
                if (destroyed || switching || subOk || a.flowUserEdits() > 0) return;
                a.glog("fonte de outra versão: ficheiro " + lenMs / 1000 + " s, catálogo " + fexp / 1000 + " s, legendas " + e.length + " -> " + (other ? "OUTRA VERSÃO" : "compatível"));
                if (!other) return;
                swapVersion(lenMs, fexp, posMs);
            });
        }, "gf-versao");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.start();
    }

    /**
     * PRÉ-ARRANQUE (sem esperar pela recusa do áudio): chamado pela thread das legendas logo que as 5 PT estão lidas e a duração do ficheiro (cabeçalho) é conhecida.
     * Só vale para filmes, sem legenda do hash (o hash prova que o ficheiro é aquele), sem nenhuma legenda a explicar a duração, e só nos primeiros 2 min de reprodução; só troca
     * para uma fonte provadamente compatível (a duração pelo cabeçalho bate com o catálogo). Nunca em série, nunca com ajuste manual. Em dúvida, fica.
     */
    void preVersion(final long realMs, final long[] ends, final int[] fps, final boolean anyHash) {
        if (destroyed || switching || verChecked || verPending || series || subOk || a.flowUserEdits() > 0) return;
        if (!SubtitlePre.preVersionWorth(realMs, ends, fps, anyHash, series)) { a.glog("pré-arranque: fonte compatível com as legendas (ou sem prova): nada a fazer"); return; }
        verChecked = true;
        verPending = true;
        final long pos0 = a.flowPosMs();
        Thread t = new Thread(() -> {
            long exp = SourceResolver.runtimeMs(metaBase, "movie", videoId, 8000);
            final boolean other = SourceVersion.otherVersion(realMs, exp, ends, fps, false, false);
            final long fexp = exp;
            ui.post(() -> {
                verPending = false;
                long pos = a.flowPosMs();
                if (destroyed || switching || subOk || a.flowUserEdits() > 0 || pos > SubtitlePre.PRE_SWAP_MAX_POS_MS) { verChecked = false; return; }
                a.glog("pré-arranque: ficheiro " + realMs / 1000 + " s, catálogo " + fexp / 1000 + " s, legendas " + ends.length + " -> " + (other ? "OUTRA VERSÃO" : "compatível"));
                if (!other) return;
                swapVersion(realMs, fexp, Math.max(pos, pos0), true);
            });
        }, "gf-pre-versao");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.start();
    }

    /** a fonte é outra versão: passa a outra (verificada pelo cabeçalho, no máximo 1-2 trocas por título); sem outra, a mensagem discreta */
    private void swapVersion(final long lenMs, final long expMs, final long posMs) { swapVersion(lenMs, expMs, posMs, false); }

    /** strict (pré-arranque): só uma fonte cuja duração BATE com o catálogo; sem ela não troca e não avisa (a regra pós-recusa do áudio continua a valer depois) */
    private void swapVersion(final long lenMs, final long expMs, final long posMs, final boolean strict) {
        if (bases.isEmpty() || verSwitches >= MAX_VER_SWITCHES || switches >= MAX_SWITCHES) { if (strict) verChecked = false; else a.flowVersionNotice(); return; }
        switching = true;
        Thread t = new Thread(() -> {
            EpisodeFlow.Src pick = null;
            try {
                List<EpisodeFlow.Src> found = SourceResolver.streams(bases, "movie", videoId, 10000);
                java.util.List<EpisodeFlow.Src> ranked = SourceSwap.ranked(cur, found, triedIds, triedUrls, catalogTitle);
                pick = probeAndPick(ranked, expMs, strict);
                a.glog("fonte de outra versão: " + found.size() + " fontes, " + ranked.size() + " do mesmo nível, escolhida=" + (pick == null ? "nenhuma" : pick.addon + " | " + pick.filename));
            } catch (Throwable e) { a.glog("fonte de outra versão: falhou: " + e); }
            final EpisodeFlow.Src p = pick;
            ui.post(() -> {
                if (destroyed) return;
                if (p == null) { switching = false; if (strict) { verChecked = false; a.glog("pré-arranque: nenhuma outra fonte provadamente compatível: fico com esta"); } else a.flowVersionNotice(); return; }
                JSONArray tried = new JSONArray();
                for (String s : triedIds) tried.put(s);
                for (String s : triedUrls) tried.put(s);
                tried.put(EpisodeFlow.identity(p)); tried.put(p.url);
                a.openVersionSwitch(p, SourceVersion.mapPosition(posMs, lenMs, expMs), switches + 1, verSwitches + 1, tried.toString());
            });
        }, "gf-versao-troca");
        t.setDaemon(true);
        t.start();
    }

    /** quantos ficheiros de outras fontes se abrem à procura do vídeo certo (4 de cada vez, só o índice da legenda de cada um) */
    private static final int OTHER_PROBES = 12;

    /**
     * O vídeo é OUTRO (SubtitleSync.otherVideo): procura, entre as outras fontes deste título, um ficheiro cuja legenda de dentro bata com as do título, e passa para ele.
     * Primeiro as da mesma resolução, depois as outras (mais vale 1080p do episódio certo do que 4K de outro). Só troca com prova: a legenda de dentro bate, ou (sem legenda de dentro)
     * a duração do ficheiro bate com o fim das legendas e a deste não. ptStarts = inícios das falas de cada legenda do título. none corre na thread da tela se não houver nenhuma.
     */
    void swapOther(final List<long[]> ptStarts, final long[] ends, final int[] fps, final long realMs, final Runnable none) {
        if (destroyed || switching || bases.isEmpty() || verSwitches >= MAX_VER_SWITCHES || switches >= MAX_SWITCHES) { none.run(); return; }
        switching = true;
        Thread t = new Thread(() -> {
            EpisodeFlow.Src pick = null;
            try {
                List<EpisodeFlow.Src> found = SourceResolver.streams(bases, series ? "series" : "movie", videoId, 10000);
                List<EpisodeFlow.Src> order = SourceSwap.otherVideo(cur, found, triedIds, triedUrls, catalogTitle, OTHER_PROBES);
                boolean curFits = realMs <= 0 || SourceVersion.explainedByAnySub(realMs, ends, fps);
                EpisodeFlow.Src byLen = null;
                for (int from = 0; from < order.size() && pick == null && !destroyed; from += 4) {
                    final List<EpisodeFlow.Src> lot = order.subList(from, Math.min(order.size(), from + 4));
                    int[] v = probeOther(lot, ptStarts, ends, fps, from);
                    for (int i = 0; i < v.length; i++) {
                        if (v[i] == 2 && pick == null) pick = lot.get(i);
                        if (v[i] == 1 && byLen == null && !curFits) byLen = lot.get(i);
                    }
                }
                if (pick == null) pick = byLen;
                a.glog("vídeo errado: " + found.size() + " fontes, " + order.size() + " a experimentar, escolhida=" + (pick == null ? "nenhuma" : pick.addon + " | " + pick.filename));
            } catch (Throwable e) { a.glog("vídeo errado: a procura falhou: " + e); }
            final EpisodeFlow.Src p = pick;
            ui.post(() -> {
                if (destroyed) return;
                if (p == null) { switching = false; none.run(); return; }
                JSONArray tried = new JSONArray();
                for (String s : triedIds) tried.put(s);
                for (String s : triedUrls) tried.put(s);
                tried.put(EpisodeFlow.identity(p)); tried.put(p.url);
                a.openOtherSwitch(p, a.flowPosMs(), switches + 1, verSwitches + 1, tried.toString());
            });
        }, "gf-outro-video");
        t.setDaemon(true);
        t.start();
    }

    /** 2 = a legenda de dentro bate com uma do título; 1 = sem legenda de dentro, mas a duração bate; 0 = não se sabe; -1 = também é outro vídeo */
    private int[] probeOther(final List<EpisodeFlow.Src> lot, final List<long[]> ptStarts, final long[] ends, final int[] fps, int from) {
        final int[] v = new int[lot.size()];
        final long end = SystemClock.uptimeMillis() + 9000;
        Thread[] th = new Thread[v.length];
        for (int i = 0; i < v.length; i++) {
            final int k = i;
            final String u = lot.get(i).url;
            th[i] = new Thread(() -> {
                EmbeddedSubs.Src es = EmbeddedSubs.source(u);
                if (es == null) return;
                try {
                    EmbeddedSubs.Out o = EmbeddedSubs.foreignStarts(es, () -> destroyed || SystemClock.uptimeMillis() > end, end, m -> {});
                    if (o.starts != null && o.starts.length >= 100) { v[k] = SourceSwap.sameVideo(o.starts, ptStarts) ? 2 : -1; return; }
                } finally { es.close(); }
                long d = SourceProbe.duration(EpisodeFlow.identity(lot.get(k)), u, Math.max(300, end - SystemClock.uptimeMillis()));
                if (d >= SourceVersion.MIN_REAL_MS && SourceVersion.explainedByAnySub(d, ends, fps)) v[k] = 1;
            }, "gf-sonda-outro");
            th[i].setDaemon(true);
            th[i].start();
        }
        for (Thread x : th) { try { x.join(Math.max(1, end + 1500 - SystemClock.uptimeMillis())); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; } }
        int[] out = v.clone();
        for (int i = 0; i < out.length; i++) a.glog("vídeo errado: sonda " + (from + i + 1) + " " + EpisodeFlow.heightOf(lot.get(i)) + "p -> " + (out[i] == 2 ? "É O CERTO (legenda de dentro bate)" : out[i] == 1 ? "duração bate, sem legenda de dentro" : out[i] < 0 ? "também é outro vídeo" : "não se sabe"));
        return out;
    }

    /**
     * As 4 primeiras da ordem, sondadas em paralelo pelo cabeçalho (até ~144 KiB cada, 3,5 s no total, cache por fonte): a primeira cuja duração bate com o catálogo ganha;
     * as de duração desconhecida só valem se nenhuma bateu (a nova fonte é avaliada pela mesma regra ao abrir). Bloqueia: chamar fora da thread da tela.
     */
    private EpisodeFlow.Src probeAndPick(List<EpisodeFlow.Src> ranked, final long expMs, final boolean strict) {
        int n = Math.min(4, ranked.size());
        if (n == 0) return null;
        final long[] dur = new long[n];
        Thread[] th = new Thread[n];
        for (int i = 0; i < n; i++) {
            final int k = i;
            final EpisodeFlow.Src c = ranked.get(i);
            th[i] = new Thread(() -> dur[k] = SourceProbe.duration(EpisodeFlow.identity(c), c.url, 3500), "gf-sonda");
            th[i].setDaemon(true);
            th[i].start();
        }
        long end = SystemClock.uptimeMillis() + 4000;
        for (Thread x : th) { try { x.join(Math.max(1, end - SystemClock.uptimeMillis())); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; } }
        EpisodeFlow.Src unknown = null;
        for (int i = 0; i < n; i++) {
            int fit = SourceVersion.fitExpected(dur[i], expMs);
            a.glog("sonda: fonte " + (i + 1) + " duração=" + dur[i] / 1000 + " s (" + (fit > 0 ? "bate" : fit < 0 ? "outra versão" : "desconhecida") + ")");
            if (SubtitlePre.swapTargetOk(fit)) return ranked.get(i);
            if (fit == 0 && unknown == null) unknown = ranked.get(i);
        }
        return strict ? null : unknown;
    }

    /** a cada ~0,5 s (thread da tela) */
    void tick(long timeMs, long lenMs, boolean paused) {
        if (!destroyed && !switching && lenMs > 0) checkNotice(lenMs);
        if (!destroyed && !switching && lenMs > 0 && audioRefused) checkVersion(lenMs, timeMs);
        if (!series || destroyed || switching || lenMs <= 0) return;
        if (!resolved && !resolving && timeMs >= lenMs / 2 && lenMs >= minLenMs) resolveNext();
        if (!resolved || next == null) return;
        refreshCredits(lenMs);
        gate.minLenMs = minLenMs;
        int s = gate.step(timeMs, lenMs, credits.ms, paused, true);
        if (s == 1) showCard();
        else if (s == 2) { card.hide(); ui.removeCallbacks(countdown); a.glog("próximo episódio: o cartão saiu (voltou antes dos créditos)"); }
    }

    private final Runnable countdown = new Runnable() {
        @Override public void run() {
            if (destroyed || !card.isUp()) return;
            long now = SystemClock.uptimeMillis();
            if (!a.flowUserPaused()) remainingMs -= now - lastCountTick;
            lastCountTick = now;
            if (remainingMs <= 0) { watchNow(); return; }
            if (next != null && next.src != null) card.setHead("Próximo episódio em " + ((remainingMs + 999) / 1000) + " s");
            else card.setHead("Próximo episódio: escolher a fonte em " + ((remainingMs + 999) / 1000) + " s");
            ui.postDelayed(this, 250);
        }
    };

    private void showCard() {
        Next n = next;
        if (n == null) return;
        if (n.src != null) LinkCache.warm(n.src.url);   // o destino do link fica pronto durante a contagem
        card.setEpisode(n.label);
        remainingMs = EpisodeFlow.COUNTDOWN_S * 1000L;
        lastCountTick = SystemClock.uptimeMillis();
        card.setHead("Próximo episódio em " + EpisodeFlow.COUNTDOWN_S + " s");
        card.show();
        a.glog("próximo episódio: cartão à vista (" + n.label + ", fonte " + (n.src == null ? "a escolher" : "igual achada") + ")");
        ui.removeCallbacks(countdown);
        ui.postDelayed(countdown, 250);
    }

    void cancel() {
        gate.cancel();
        card.hide();
        ui.removeCallbacks(countdown);
        a.glog("próximo episódio: cancelado pela pessoa");
    }

    void watchNow() {
        Next n = next;
        if (n == null || destroyed || switching) return;
        switching = true;
        card.hide();
        ui.removeCallbacks(countdown);
        a.glog("próximo episódio: " + (n.src != null ? "tocando " + n.id : "abrindo a janela de fontes de " + n.id));
        if (n.src != null) a.openNext(n); else a.openPicker(n);
    }

    /** o filme chegou ao fim: se há próximo episódio e a pessoa não cancelou, passa já; true = tratado (não fechar o player como antes) */
    boolean onEnded() {
        if (!series || destroyed || switching || gate.cancelled) return false;
        if (!resolved && !resolving) { /* terminou sem passar de 50% (arquivo curto/mal declarado): sem resposta a tempo, fecha como antes */ return false; }
        if (next == null) return false;
        watchNow();
        return switching;
    }

    // ---------- fonte de reserva ----------

    /** a recuperação desistiu: tenta a próxima fonte da mesma qualidade na mesma posição. true = o pedido foi feito (a troca vem em segundos) */
    boolean onGiveUp(long posMs) {
        if (destroyed || switching || switches >= MAX_SWITCHES || bases.isEmpty()) return false;
        switching = true;
        final String vid = videoId.isEmpty() ? "" : videoId;
        Thread t = new Thread(() -> {
            EpisodeFlow.Src pick = null;
            try {
                List<EpisodeFlow.Src> found = SourceResolver.streams(bases, series ? "series" : "movie", vid, 10000);
                pick = EpisodeFlow.fallback(cur, found, triedIds, triedUrls);
                a.glog("fonte de reserva: " + found.size() + " fontes, escolhida=" + (pick == null ? "nenhuma" : pick.addon + " | " + pick.filename));
            } catch (Throwable e) { a.glog("fonte de reserva: falhou: " + e); }
            final EpisodeFlow.Src p = pick;
            ui.post(() -> {
                if (destroyed) return;
                if (p == null) { switching = false; a.flowNoFallback(); return; }
                JSONArray tried = new JSONArray();
                for (String s : triedIds) tried.put(s);
                for (String s : triedUrls) tried.put(s);
                tried.put(EpisodeFlow.identity(p)); tried.put(p.url);
                a.openSwitch(p, posMs, switches + 1, tried.toString());
            });
        }, "gf-reserva");
        t.setDaemon(true);
        t.start();
        return true;
    }

    /**
     * O link do mesmo arquivo, renovado pelo addon (os links do debrid expiram). Bloqueia até ~8 s: chamar só da thread do libVLC. null = usa o
     * mesmo link (sem addon, sem resposta, ou o addon devolveu o mesmo).
     */
    String refreshedUrl(int rebuildCount, String why) {
        if (destroyed || bases.isEmpty() || refreshes >= MAX_REFRESH) return null;
        boolean likelyDead = rebuildCount >= 2 || (why != null && (why.contains("erro") || why.contains("fechada") || why.contains("renovad")));
        if (!likelyDead) return null;
        return renewNow();
    }

    /** pede já o link novo (sem as regras de "vale a pena"); chamar fora da thread da tela */
    String renewNow() {
        if (destroyed || bases.isEmpty() || refreshes >= MAX_REFRESH) return null;
        refreshes++;
        try {
            List<EpisodeFlow.Src> found = SourceResolver.streams(bases, series ? "series" : "movie", videoId, 8000);
            EpisodeFlow.Src r = EpisodeFlow.refresh(cur, found);
            if (r != null && !r.url.equals(cur.url)) {
                a.glog("recuperação: o addon deu um link novo para o mesmo arquivo (" + r.filename + ")");
                cur.url = r.url;
                triedUrls.add(r.url);
                return r.url;
            }
            a.glog("recuperação: o addon não deu link novo (" + found.size() + " fontes)");
        } catch (Throwable e) { a.glog("recuperação: renovar o link falhou: " + e); }
        return null;
    }

    // ---------- «Esta fonte está lenta» ----------

    /** interface própria: java.util.function.Consumer só existe a partir do Android 7 (API 24) */
    interface LighterDone { void accept(SlowSource.Choice c); }

    /** procura (em segundo plano) outra fonte da mesma resolução (senão a mais leve) do mesmo título/episódio; done corre na thread da tela com kind NONE = nenhuma (o botão passa a «Escolher outra fonte») */
    void findLighter(LighterDone done) {
        if (destroyed || switching || switches >= MAX_SWITCHES || bases.isEmpty()) { done.accept(new SlowSource.Choice(null, SlowSource.Choice.NONE)); return; }
        final String vid = videoId.isEmpty() ? "" : videoId;
        Thread t = new Thread(() -> {
            SlowSource.Choice pick = new SlowSource.Choice(null, SlowSource.Choice.NONE);
            try {
                List<EpisodeFlow.Src> found = SourceResolver.streams(bases, series ? "series" : "movie", vid, 10000);
                pick = SlowSource.choose(cur, found, triedIds, triedUrls);
                a.glog("fonte lenta: " + found.size() + " fontes, " + (pick.src == null ? "outra=nenhuma" : (pick.kind == SlowSource.Choice.SAME ? "mesma resolucao=sim " : "mais leve=sim ") + EpisodeFlow.heightOf(pick.src) + "p " + SlowSource.sizeText(pick.src.size)));
            } catch (Throwable e) { a.glog("fonte lenta: procura falhou: " + e); }
            final SlowSource.Choice p = pick;
            ui.post(() -> { if (!destroyed) done.accept(p); });
        }, "gf-lenta");
        t.setDaemon(true);
        t.start();
    }

    /** reabre o leitor nesta fonte, no mesmo ponto (as faixas lembradas e as legendas voltam a ser postas como numa troca de reserva). false = não deu */
    boolean swapTo(EpisodeFlow.Src p, long posMs) {
        if (destroyed || switching || p == null || switches >= MAX_SWITCHES) return false;
        switching = true;
        JSONArray tried = new JSONArray();
        for (String s : triedIds) tried.put(s);
        for (String s : triedUrls) tried.put(s);
        tried.put(EpisodeFlow.identity(p)); tried.put(p.url);
        a.openSwitch(p, posMs, switches + 1, tried.toString());
        return true;
    }

    boolean canFallback() { return !destroyed && !bases.isEmpty() && switches < MAX_SWITCHES; }

    EpisodeFlow.Src current() { return cur; }
    List<String[]> bases() { return bases; }
    String metaBase() { return metaBase; }
}
