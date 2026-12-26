package io.github.gabrielxyz404.gabiflix.tv;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import io.github.gabrielxyz404.gabiflix.PlayerActivity;

/** Base das telas da TV: tela cheia preta e o caminho até o player (VLC) com o progresso guardado na biblioteca. */
public abstract class TvBase extends Activity {

    private static final String PLAY_PREFS = "gf-tv-play";

    /** o progresso de um vídeo acabado de ver está a ser entregue à conta: as telas esperam por {@link #onProgressSaved} em vez de pedir a biblioteca duas vezes */
    private boolean progressPending;
    protected final boolean progressPending() { return progressPending; }

    private static boolean crashHook;
    private SharedPreferences playPrefs;

    /** se o app fechar com erro, guarda o motivo para mostrar na próxima vez que abrir */
    static void installCrashHook(android.content.Context c) {
        if (crashHook) return;
        crashHook = true;
        final java.io.File f = new java.io.File(c.getFilesDir(), "gf-crash.txt");
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try (java.io.PrintWriter w = new java.io.PrintWriter(new java.io.FileWriter(f))) {
                w.println(new java.util.Date() + " · " + t.getName());
                e.printStackTrace(w);
            } catch (Exception ignored) {}
            if (prev != null) prev.uncaughtException(t, e);
        });
    }

    /** o erro guardado da última vez (e apaga) */
    static String takeCrash(android.content.Context c) {
        java.io.File f = new java.io.File(c.getFilesDir(), "gf-crash.txt");
        if (!f.exists()) return null;
        StringBuilder b = new StringBuilder();
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(f))) {
            String line; int n = 0;
            while ((line = r.readLine()) != null && n++ < 18) b.append(line.trim()).append('\n');
        } catch (Exception ignored) {}
        f.delete();
        return b.toString();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        installCrashHook(getApplicationContext());
        TvImages.init(getApplicationContext());     // as duas em fundo: nada pesado antes do primeiro quadro (quem as usa espera por elas, ver TvImages.safe e Net.request)
        Net.initAsync(getApplicationContext());
        TvTestHooks.apply(getApplicationContext(), getIntent());
        TvPerf.init(getIntent());
        io.github.gabrielxyz404.gabiflix.Site.init(getApplicationContext());   // o último endereço do site que respondeu (os pedidos de dados usam-no logo, sem testar os dois)
        getWindow().getDecorView().setBackgroundColor(Ui.BG);
        // O ecrã NÃO fica sempre ligado nestas telas: com a app parada no Início a proteção de ecrã do Fire TV tem de entrar. Só o player (e o trailer) o seguram.
    }

    /**
     * A tela ainda existe? Um retorno de rede que chegue depois de a tela ser destruída (sem finish: mudança de configuração, falta de memória,
     * "não manter atividades") não pode mexer nela: isFinishing() é falso nesse caso e o Glide recusa-se a carregar imagens para uma Activity destruída.
     * Usar em TODO o retorno de pedido (Net.async, postDelayed).
     */
    final boolean alive() { return !isFinishing() && !isDestroyed(); }

    // ---------- rede: quando volta, as telas refazem o que falhou ----------

    private ConnectivityManager.NetworkCallback netCb;
    private volatile boolean netDown;

    /** a rede voltou depois de ter caído: refazer os pedidos que falharam (só chamado com a tela viva e visível) */
    protected void onNetworkBack() {}

    @Override
    protected void onStart() {
        super.onStart();
        watchNetwork();
    }

    @Override
    protected void onStop() {
        unwatchNetwork();
        super.onStop();
    }

    private void watchNetwork() {
        if (netCb != null) return;
        try {
            ConnectivityManager cm = (ConnectivityManager) getApplicationContext().getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null) return;
            netDown = android.os.Build.VERSION.SDK_INT >= 23 ? cm.getActiveNetwork() == null : cm.getActiveNetworkInfo() == null;
            netCb = new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network n) {
                    if (!netDown) return;
                    netDown = false;
                    // o Wi-Fi acabou de ligar: dá-lhe um instante para o DNS responder
                    Net.MAIN.postDelayed(() -> { if (alive()) { android.util.Log.i("GFPERF", "rede-voltou"); onNetworkBack(); } }, 800);
                }
                @Override public void onLost(Network n) { netDown = true; }
            };
            if (android.os.Build.VERSION.SDK_INT >= 24) cm.registerDefaultNetworkCallback(netCb);
            else cm.registerNetworkCallback(new android.net.NetworkRequest.Builder().addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), netCb);   // Android 5 e 6: sem a "rede por omissão"; o filtro por internet serve igual
        } catch (Throwable e) { netCb = null; }
    }

    private void unwatchNetwork() {
        ConnectivityManager.NetworkCallback cb = netCb;
        netCb = null;
        if (cb == null) return;
        try { ((ConnectivityManager) getApplicationContext().getSystemService(CONNECTIVITY_SERVICE)).unregisterNetworkCallback(cb); } catch (Throwable ignored) {}
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        // comandos de jogo e teclados: A = OK, B = voltar (o sistema nem sempre faz esta tradução); só mexe nestas teclas
        int mapped = e.getKeyCode() == android.view.KeyEvent.KEYCODE_BUTTON_A ? android.view.KeyEvent.KEYCODE_DPAD_CENTER
                : e.getKeyCode() == android.view.KeyEvent.KEYCODE_BUTTON_B || e.getKeyCode() == android.view.KeyEvent.KEYCODE_ESCAPE ? android.view.KeyEvent.KEYCODE_BACK : 0;
        if (mapped != 0) {
            e = new android.view.KeyEvent(e.getDownTime(), e.getEventTime(), e.getAction(), mapped, e.getRepeatCount(), e.getMetaState(), e.getDeviceId(), e.getScanCode(), e.getFlags(), e.getSource());
        }
        int k = e.getKeyCode();
        if (k >= android.view.KeyEvent.KEYCODE_DPAD_UP && k <= android.view.KeyEvent.KEYCODE_DPAD_RIGHT)   // cima, baixo, esquerda, direita
            PosterAdapter.Linear.hold = e.getAction() == android.view.KeyEvent.ACTION_DOWN && e.getRepeatCount() > 0;
        return super.dispatchKeyEvent(e);
    }

    // ---------- Continuar a ver: clicar abre logo o que falta ver ----------

    /**
     * Clique num título do Continuar a ver, como na Netflix. Filme: toca no minuto onde parou, com a fonte guardada. Série: vai direto ao episódio certo
     * (ContinueRules.plan): a meio de um episódio abre o player no minuto onde parou, com a fonte guardada; um episódio por começar toca do início com
     * a fonte «igual» à do episódio anterior (mesmo addon, qualidade e grupo: EpisodeFlow.matchNext, o que já serve o próximo episódio automático).
     * Sem fonte guardada nem igual abre logo a janela de fontes desse episódio; só se não se sabe qual é o episódio é que abre a ficha.
     */
    protected final void openContinueItem(JSONObject item) {
        final io.github.gabrielxyz404.gabiflix.ContinueRules.Plan p = Conta.plan(item);
        if (p.kind == io.github.gabrielxyz404.gabiflix.ContinueRules.Kind.NEED_VIDEOS) {
            final Context c = getApplicationContext();
            final String id = item.optString("_id"), type = item.optString("type", "series");
            Net.async(() -> { Conta.warmEpisodesNow(c, item); return true; }, (ok, e) -> {
                if (!alive()) return;
                io.github.gabrielxyz404.gabiflix.ContinueRules.Plan q = Conta.plan(item);
                if (q.kind == io.github.gabrielxyz404.gabiflix.ContinueRules.Kind.NEED_VIDEOS) PosterAdapter.open(this, item);   // sem a lista de episódios: a ficha
                else openPlanned(item, q);
            });
            return;
        }
        openPlanned(item, p);
    }

    private void openPlanned(JSONObject item, io.github.gabrielxyz404.gabiflix.ContinueRules.Plan p) {
        final String id = item.optString("_id"), type = item.optString("type");
        final boolean movie = "movie".equals(type);
        if (p.kind == io.github.gabrielxyz404.gabiflix.ContinueRules.Kind.NONE || p.videoId == null && !movie) { PosterAdapter.open(this, item); return; }
        final String vid = movie ? id : p.videoId;
        final JSONObject meta;
        try { meta = new JSONObject().put("id", id).put("type", type).put("name", item.optString("nameBase", item.optString("name"))).put("poster", item.optString("poster", "")); }
        catch (Exception e) { PosterAdapter.open(this, item); return; }
        resumeDirect(meta, vid, movie, () -> PosterAdapter.open(this, item, vid));
    }

    /**
     * «Continuar» (ficha e Início): toca já, sem janela, na fonte escolhida da primeira vez para este vídeo, no minuto onde parou. Se o link guardado é velho
     * (os dos debrids expiram, Conta.fresh) volta a pedir as fontes aos addons, em silêncio, e toca a que é a mesma (addon, qualidade, grupo, tamanho:
     * EpisodeFlow.matchNext). Um episódio que ainda não tocou usa a fonte igual à do episódio anterior. Só se não há fonte igual é que corre fallback (a janela de fontes).
     */
    /** como se chegou à fonte (para o relatório ARRANQUE) */
    private String srcHow;
    private long clickAt;

    protected final void resumeDirect(final JSONObject meta, final String vid, boolean movie, final Runnable fallback) {
        final Conta.Source saved = Conta.savedSource(this, vid);
        final long t0 = android.os.SystemClock.elapsedRealtime();
        clickAt = t0;   // o «Continuar» da ficha: daqui até o filme andar
        if (Conta.fresh(saved, System.currentTimeMillis())) { srcHow = "fonte guardada ainda válida, sem pedir aos addons"; playUnlessBusy(meta, vid, saved, fallback); return; }
        final Conta.Source cur = saved != null ? saved : (movie ? null : Conta.latestSourceOfSeries(this, meta.optString("id"), vid));
        if (cur == null) { fallback.run(); return; }   // nenhuma fonte para comparar
        final String type = meta.optString("type");
        final boolean[] done = {false};
        final java.util.concurrent.atomic.AtomicReference<java.util.List<Conta.Source>> last = new java.util.concurrent.atomic.AtomicReference<>();
        final Runnable finish = () -> {
            if (done[0]) return;
            done[0] = true;
            if (!alive()) return;
            Conta.Source m = Conta.matchSame(cur, last.get());
            long ms = android.os.SystemClock.elapsedRealtime() - t0;
            srcHow = (m != null ? "fonte pedida de novo aos addons e achada" : "fonte pedida de novo aos addons, sem igual: janela das fontes") + " em " + (ms / 100) / 10.0 + " s";
            if (m != null) playUnlessBusy(meta, vid, m, fallback); else fallback.run();
        };
        Conta.streams(getApplicationContext(), type, vid, (all, finished) -> {
            if (done[0]) return;
            last.set(all);
            // o addon da fonte de antes responde de uma vez: chegou uma fonte igual, já é a melhor; senão espera pelos outros (até 8 s)
            if (Conta.matchSame(cur, all) != null || finished) finish.run();
        });
        Net.MAIN.postDelayed(finish, 8000);
    }

    /** «Continuar» numa fonte cujo serviço está em uso noutro aparelho: em vez de tocar às cegas abre a janela de fontes (com o aviso) */
    private void playUnlessBusy(JSONObject meta, String vid, Conta.Source src, Runnable fallback) {
        io.github.gabrielxyz404.gabiflix.LinkCache.warm(src.url);   // enquanto se pergunta se a fonte está em uso
        EmUso.check(this, src, busy -> {
            if (!alive()) return;
            if (busy) { srcHow = null; fallback.run(); } else play(meta, vid, src);
        });
    }

    /** abre o vídeo no player VLC do app; ao voltar, o progresso vai para o Continuar assistindo */
    protected void play(JSONObject meta, String videoId, Conta.Source src) {
        if (src == null || src.url == null) {
            Toast.makeText(this, Tr.t("Esta fonte é torrent: só toca com Real-Debrid no addon."), Toast.LENGTH_LONG).show();
            return;
        }
        Conta.rememberSource(this, videoId, src);
        getSharedPreferences(PLAY_PREFS, MODE_PRIVATE).edit()
                .putString("meta", meta.toString()).putString("videoId", videoId).putString("url", src.url).apply();
        Intent i = new Intent(this, PlayerActivity.class);
        i.putExtra("url", src.url);
        i.putExtra("type", meta.optString("type"));
        i.putExtra("id", videoId);
        i.putExtra("title", titleFor(meta, videoId));
        i.putExtra("start", Conta.resumeFor(this, meta.optString("id"), videoId));
        // para o próximo episódio automático e a fonte de reserva: os addons de fontes e como é a fonte que toca (nomes iguais aos extras do PlayerFlow)
        i.putExtra("gfBases", Conta.streamBases(meta.optString("type"), videoId));
        i.putExtra("gfSubBases", Conta.subtitleBases(meta.optString("type"), videoId));   // addons de legendas da conta (podem ter chave no endereço: nunca em logs)
        long ca = getIntent().getLongExtra("gfClickAt", 0);
        i.putExtra("gfClickAt", ca > 0 ? ca : clickAt > 0 ? clickAt : android.os.SystemClock.elapsedRealtime());
        clickAt = 0;
        if (srcHow != null) i.putExtra("gfSrcHow", srcHow);
        srcHow = null;
        i.putExtra("gfSrcAddon", src.addon == null ? "" : src.addon).putExtra("gfSrcName", src.name == null ? "" : src.name)
                .putExtra("gfSrcTitle", src.title == null ? "" : src.title);
        profileExtras(i);
        i.putExtra("gfConta", Conta.authKey(this));   // para ir buscar as legendas que outro aparelho da conta traduziu
        startActivity(i);
    }

    /** o perfil em uso vai para o player: id e línguas (a mesma memória por título e a mesma precedência do telemóvel) */
    /** a língua escolhida no filtro da janela de fontes (SourcePicker): o leitor abre nela em vez da do perfil; vazio = a do perfil */
    static volatile String audioFiltro = "";

    static void profileExtras(Intent i) {
        JSONObject p = Perfis.current();
        if (p == null) { if (!audioFiltro.isEmpty()) i.putExtra("gfAudioLang", audioFiltro); return; }
        i.putExtra("gfPerfil", p.optString("id", "")).putExtra("gfSubLang", p.optString("subLang", "")).putExtra("gfAudioLang", audioFiltro.isEmpty() ? p.optString("audioLang", "") : audioFiltro);
    }

    /** título do player: o nome, e nas séries o episódio (id no formato tt123:1:2) */
    private static String titleFor(JSONObject meta, String videoId) {
        String n = meta.optString("name", "");
        String[] p = videoId == null ? new String[0] : videoId.split(":");
        if (p.length == 3 && n.length() > 0) return n + "  ·  T" + p[1] + " E" + p[2];
        return n;
    }

    @Override
    protected void onResume() {
        super.onResume();
        // sem filme em curso não há nada a fazer: só se abre o ficheiro de preferências do filme (cada getSharedPreferences confere a pasta no disco, na thread da tela)
        if (playPrefs == null) playPrefs = getApplicationContext().getSharedPreferences(PLAY_PREFS, MODE_PRIVATE);
        SharedPreferences mine = playPrefs;
        if (!mine.contains("meta")) { if (ProgressQueue.waiting(this)) Net.async(() -> ProgressQueue.flush(this), (ok, err) -> { if (Boolean.TRUE.equals(ok) && alive()) onProgressSaved(); }); return; }
        SharedPreferences last = getApplicationContext().getSharedPreferences("gf-last-session", MODE_PRIVATE);
        SharedPreferences chain = getApplicationContext().getSharedPreferences("gf-chain", MODE_PRIVATE);
        SharedPreferences pick = getApplicationContext().getSharedPreferences("gf-next-pick", MODE_PRIVATE);
        String metaJson = mine.getString("meta", null), myVideo = mine.getString("videoId", null), myUrl = mine.getString("url", "");
        // episódios que acabaram dentro do player (passou sozinho para o seguinte): primeiro estes, em ordem
        java.util.List<JSONObject> done = new java.util.ArrayList<>();
        try {
            org.json.JSONArray arr = new org.json.JSONArray(chain.getString("list", "[]"));
            for (int k = 0; k < arr.length(); k++) if (arr.optJSONObject(k) != null) done.add(arr.optJSONObject(k));
        } catch (Exception ignored) {}
        // o último vídeo (onde a pessoa saiu); se o player trocou de episódio ou de fonte, o código vem junto
        boolean has = last.contains("time");
        long time = last.getLong("time", 0), length = last.getLong("length", 0);
        boolean ended = last.getBoolean("ended", false);
        String url = last.getString("url", ""), lastVideo = last.getString("videoId", ""), nextPick = pick.getString("videoId", null);
        String lAddon = last.getString("srcAddon", ""), lName = last.getString("srcName", ""), lTitle = last.getString("srcTitle", "");
        final long at = last.getLong("at", 0), credits = last.getLong("credits", 0);
        if (!has && done.isEmpty()) { pick.edit().clear().apply(); return; }
        final String videoId = !lastVideo.isEmpty() ? lastVideo : myVideo;
        boolean sameSession = !lastVideo.isEmpty() || url.isEmpty() || url.equals(myUrl);
        // primeiro fica na fila (ProgressQueue), só depois se apaga: se a rede falhar agora, o ponto não se perde
        try {
            JSONArray items = new JSONArray();
            for (JSONObject d : done) {
                String vid = d.optString("videoId", "");
                if (vid.isEmpty()) continue;
                rememberChained(vid, d.optString("url"), d.optString("srcAddon"), d.optString("srcName"), d.optString("srcTitle"));
                items.put(ProgressQueue.item(vid, d.optLong("time"), d.optLong("length"), d.optBoolean("ended"), d.optLong("at"), 0));
            }
            if (has && time > 0 && sameSession) {
                if (videoId != null && !videoId.equals(myVideo)) rememberChained(videoId, url, lAddon, lName, lTitle);
                items.put(ProgressQueue.item(videoId, time, length, ended, at, credits));
            }
            if (metaJson != null && items.length() > 0) ProgressQueue.add(this, Perfis.id(), new JSONObject(metaJson), items);
        } catch (Exception ignored) {}
        last.edit().clear().apply();
        chain.edit().clear().apply();
        pick.edit().clear().apply();
        mine.edit().clear().apply();
        if (metaJson == null) return;
        final String fPick = nextPick;
        progressPending = true;
        Net.async(() -> ProgressQueue.flush(this), (ok, err) -> {
            progressPending = false;
            if (alive()) onProgressSaved();
            if (fPick != null) onNextPick(fPick, metaJson);
        });
    }

    /** guarda a fonte de um episódio que o player abriu sozinho (para o Continuar assistindo o abrir direto) */
    private void rememberChained(String videoId, String url, String addon, String name, String title) {
        if (url == null || url.isEmpty()) return;
        Conta.Source s = new Conta.Source();
        s.url = url; s.addon = addon; s.name = name; s.title = title;
        Conta.rememberSource(this, videoId, s);
    }

    /** o player não achou uma fonte igual no próximo episódio: mostra a janela normal de fontes dele */
    protected void onNextPick(String videoId, String metaJson) {
        try {
            Intent i = new Intent(this, TvDetailActivity.class);
            i.putExtra("meta", metaJson);
            i.putExtra("pick", videoId);
            startActivity(i);
        } catch (Exception ignored) {}
    }

    // ---------- efeito leve ao trocar de tela ----------
    @Override
    public void startActivity(Intent i) {
        super.startActivity(i);
        overridePendingTransition(io.github.gabrielxyz404.gabiflix.R.anim.gf_in, io.github.gabrielxyz404.gabiflix.R.anim.gf_stay);
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(io.github.gabrielxyz404.gabiflix.R.anim.gf_stay, io.github.gabrielxyz404.gabiflix.R.anim.gf_out);
    }

    /** aparece suavemente (usado quando um texto só chega depois) */
    static void fadeIn(View v) {
        v.setAlpha(0f);
        v.animate().alpha(1f).setDuration(220).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }

    /** o progresso foi salvo: as telas atualizam o Continuar assistindo */
    protected void onProgressSaved() {}

    protected void focusLater(View v) {
        if (v != null) v.post(v::requestFocus);
    }
}
