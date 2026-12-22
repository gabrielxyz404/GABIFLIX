package io.github.gabrielxyz404.gabiflix.tv;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * «Em uso»: o Real-Debrid só aceita 1 reprodução de cada vez por conta (o TorBox 5) e a conta é partilhada por várias pessoas.
 * Duas metades, ambas só informativas (nunca param nem cortam nada, e sem rede não há aviso nem atraso):
 * 1. diz à conta o que este aparelho está a tocar, a partir do ciclo de vida da PlayerActivity (chamado pelo App; o leitor não sabe de nada);
 * 2. pergunta o que está a tocar nos outros aparelhos, para a janela de fontes avisar.
 * Serve a TV (conta e perfil do Java) e o telemóvel (a página entrega a identidade com o vídeo: {@link #web}).
 */
public final class EmUso {
    private EmUso() {}

    static final int TB_MAX = 5;
    private static final long BEAT_MS = 60_000L;

    /** uma reprodução noutro aparelho */
    static final class Use {
        final String provider, profileName, device;
        Use(String provider, String profileName, String device) { this.provider = provider; this.profileName = profileName; this.device = device; }
    }

    static final class State {
        final List<Use> list;
        State(List<Use> list) { this.list = list; }

        /** os serviços cheios, com os códigos da janela de fontes: «RD» com 1 reprodução, «TB» só com 5 */
        Set<String> busy() {
            int rd = 0, tb = 0;
            for (Use u : list) { if ("rd".equals(u.provider)) rd++; else if ("tb".equals(u.provider)) tb++; }
            Set<String> out = new HashSet<>();
            if (rd >= 1) out.add("RD");
            if (tb >= TB_MAX) out.add("TB");
            return out;
        }

        /** «Namorada · Mac»: quem está a usar o serviço */
        String who(String provider) {
            for (Use u : list) if (provider.equals(u.provider)) {
                String d = deviceName(u.device);
                return u.profileName.isEmpty() ? d : u.profileName + " · " + d;
            }
            return "";
        }

        /** o aviso do topo da janela de fontes; vazio quando nada está cheio */
        String banner() {
            Set<String> b = busy();
            if (b.contains("RD") && b.contains("TB")) return Tr.t("O Real-Debrid e o TorBox estão em uso.");
            if (b.contains("RD")) return Tr.f("O Real-Debrid está em uso (%s). Escolhe uma fonte TorBox.", who("rd"));
            if (b.contains("TB")) return Tr.t("O TorBox está em uso (5 reproduções). Escolhe uma fonte Real-Debrid.");
            return "";
        }
    }

    static final State NONE = new State(new ArrayList<Use>());

    static String deviceName(String code) { return "phone".equals(code) ? Tr.t("Telemóvel") : "mac".equals(code) ? "Mac" : "tv".equals(code) ? "TV" : "Web"; }

    static String confirmText(String service) {
        return "TB".equals(service) ? Tr.t("O TorBox já está em uso noutro aparelho e pode não funcionar. Continuar?")
                : Tr.t("O Real-Debrid já está em uso noutro aparelho e pode não funcionar. Continuar?");
    }

    /** «rd», «tb» ou null: o mesmo reconhecimento das etiquetas dos cartões (nome e descrição do stream) */
    static String providerOf(String name, String title) {
        Conta.Source s = new Conta.Source();
        s.name = name == null ? "" : name;
        s.title = title == null ? "" : title;
        String svc = SourceItem.parse(s).service;
        return "RD".equals(svc) ? "rd" : "TB".equals(svc) ? "tb" : null;
    }

    static State parse(JSONObject result) {
        List<Use> l = new ArrayList<>();
        JSONArray a = result == null ? null : result.optJSONArray("playing");
        if (a != null) for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) l.add(new Use(o.optString("provider"), o.optString("profileName"), o.optString("device")));
        }
        return new State(l);
    }

    // ---------- quem é este aparelho ----------
    private static final class Id {
        final String authKey, profileId, profileName, device, deviceId;
        Id(String authKey, String profileId, String profileName, String device, String deviceId) {
            this.authKey = authKey; this.profileId = profileId; this.profileName = profileName; this.device = device; this.deviceId = deviceId;
        }
    }

    private static volatile Id web;

    /** telemóvel: a página manda {authKey, profileId, profileName, device, deviceId} com o vídeo que vai abrir (null: sem sessão). Fica só em memória. */
    public static void web(JSONObject o) {
        web = o == null || o.optString("authKey").isEmpty() ? null
                : new Id(o.optString("authKey"), o.optString("profileId"), o.optString("profileName"), o.optString("device", "phone"), o.optString("deviceId"));
    }

    private static Id identity(Context c) {
        Id w = web;
        if (w != null && !Perfis.has()) return w;
        JSONObject p = Perfis.current();
        String key = Conta.authKey(c);
        if (key == null || p == null) return null;
        return new Id(key, p.optString("id"), p.optString("name"), "tv", deviceId(c));
    }

    private static String deviceId(Context c) {
        SharedPreferences sp = c.getApplicationContext().getSharedPreferences("gf-emuso", Context.MODE_PRIVATE);
        String id = sp.getString("deviceId", null);
        if (id == null) { id = java.util.UUID.randomUUID().toString().replace("-", ""); sp.edit().putString("deviceId", id).apply(); }
        return id;
    }

    private static JSONObject post(Id id, String method, JSONObject body) throws Exception {
        body.put("authKey", id.authKey);
        return new JSONObject(Net.post(Conta.API + method, body.toString())).optJSONObject("result");
    }

    // ---------- o que os outros estão a ver ----------
    /** só nos testes (capturas): em vez de perguntar à conta */
    static volatile State testState;

    interface Cb { void done(State s); }

    /** pergunta à conta e responde na thread da tela; sem sessão ou sem rede: nada em uso */
    static void fetch(Context c, Cb cb) {
        State t = testState;
        if (t != null) { Net.MAIN.post(() -> cb.done(t)); return; }
        final Id id = identity(c);
        if (id == null) return;
        Net.async(() -> parse(post(id, "playingList", new JSONObject().put("type", "PlayingList").put("deviceId", id.deviceId))),
                (s, e) -> cb.done(s == null ? NONE : s));
    }

    interface Busy { void done(boolean busy); }

    /** «Continuar»: o serviço desta fonte está cheio? Responde sempre uma vez, ao fim de 1,5 s no máximo (sem resposta: não está) */
    static void check(Context c, Conta.Source src, Busy cb) {
        String prov = src == null ? null : providerOf(src.name, src.title);
        if (prov == null || (testState == null && identity(c) == null)) { cb.done(false); return; }
        final boolean[] done = {false};
        final Runnable late = () -> { if (!done[0]) { done[0] = true; cb.done(false); } };
        Net.MAIN.postDelayed(late, 1500);
        fetch(c, s -> {
            if (done[0]) return;
            done[0] = true;
            Net.MAIN.removeCallbacks(late);
            cb.done(s.busy().contains("rd".equals(prov) ? "RD" : "TB"));
        });
    }

    // ---------- o que este aparelho está a ver ----------
    private static final class Play {
        final Id id; final String provider, title;
        volatile String playId;   // só a fila EXEC escreve
        boolean visible, hidden;
        Play(Id id, String provider, String title) { this.id = id; this.provider = provider; this.title = title; }
    }

    private static final Map<Activity, Play> PLAYS = new IdentityHashMap<>();   // só na thread da tela
    private static ExecutorService exec;   // um de cada vez e por ordem: o stop nunca passa à frente do start
    private static Handler ui;

    private static void run(Runnable r) {
        if (exec == null) exec = Executors.newSingleThreadExecutor(Net.background("gf-emuso-"));
        exec.execute(r);
    }

    private static final Runnable BEAT = new Runnable() {
        @Override public void run() {
            for (Play p : PLAYS.values()) if (p.visible) beat(p);
            if (!PLAYS.isEmpty()) ui.postDelayed(this, BEAT_MS);
        }
    };

    private static void start(final Play p) {
        run(() -> {
            try {
                JSONObject r = post(p.id, "playingStart", new JSONObject().put("type", "PlayingStart").put("provider", p.provider).put("profileId", p.id.profileId)
                        .put("profileName", p.id.profileName).put("device", p.id.device).put("deviceId", p.id.deviceId).put("title", p.title));
                p.playId = r == null ? null : r.optString("playId", null);
            } catch (Exception ignored) { }
        });
    }

    private static void beat(final Play p) {
        run(() -> {
            try {
                JSONObject r = p.playId == null ? null : post(p.id, "playingBeat", new JSONObject().put("type", "PlayingBeat").put("playId", p.playId));
                if (r == null || !r.optBoolean("ok")) start(p);   // expirou (aparelho suspenso) ou o start falhou
            } catch (Exception ignored) { }
        });
    }

    /** o leitor abriu: o Intent dele traz o nome e a descrição da fonte (também nas trocas de fonte e no episódio seguinte) */
    public static void playerCreated(Activity a) {
        try {
            Intent i = a.getIntent();
            if (i == null) return;
            String prov = providerOf(i.getStringExtra("gfSrcName"), i.getStringExtra("gfSrcTitle"));
            Id id = prov == null ? null : identity(a);
            if (id == null) return;
            String title = i.getStringExtra("title");
            Play p = new Play(id, prov, title == null ? "" : title);
            if (ui == null) ui = new Handler(Looper.getMainLooper());
            ui.removeCallbacks(BEAT);
            ui.postDelayed(BEAT, BEAT_MS);
            PLAYS.put(a, p);
            start(p);
        } catch (Throwable ignored) { }
    }

    public static void playerStarted(Activity a) {
        Play p = PLAYS.get(a);
        if (p == null) return;
        p.visible = true;
        if (p.hidden) { p.hidden = false; beat(p); }
    }

    /** fora de vista (HOME, ecrã apagado) deixa de bater: ao fim de 3 min o servidor deixa de contar */
    public static void playerStopped(Activity a) {
        Play p = PLAYS.get(a);
        if (p != null) { p.visible = false; p.hidden = true; }
    }

    public static void playerDestroyed(Activity a) {
        final Play p = PLAYS.remove(a);
        if (p == null) return;
        run(() -> {
            try { if (p.playId != null) post(p.id, "playingStop", new JSONObject().put("type", "PlayingStop").put("playId", p.playId)); }
            catch (Exception ignored) { }
        });
    }
}
