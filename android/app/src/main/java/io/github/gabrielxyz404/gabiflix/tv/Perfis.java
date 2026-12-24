package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Perfis da conta na TV (até 5, como a Netflix). O perfil em uso vive só na memória do processo: ao abrir a app volta sempre «Quem está a ver?».
 * Cada perfil: id, name, avatar (a1..a12), appLang (auto|pt|en|es|fr|de), audioLang e subLang ("" ou pt|en|de|es|fr|it). A biblioteca (Mais tarde, Continuar a ver, vistos) é por perfil
 * (Conta pede-a com o profileId); os addons são da conta. A língua do áudio aplica-se já (AudioPref); a das legendas fica guardada no perfil.
 */
final class Perfis {
    private Perfis() {}

    static final int MAX = 5;
    static final String[] APP_LANGS = {"auto", "pt", "en", "es", "fr", "de"};
    static final String[] MEDIA_LANGS = {"", "pt", "en", "de", "es", "fr", "it"};

    private static volatile JSONObject cur;
    private static volatile List<JSONObject> list = new ArrayList<>();
    private static volatile boolean loaded;

    static String id() { JSONObject c = cur; return c == null ? null : c.optString("id", null); }
    static JSONObject current() { return cur; }
    static boolean has() { return cur != null; }
    static List<JSONObject> list() { return new ArrayList<>(list); }
    static boolean loaded() { return loaded; }

    /** sair da conta ou apagar o perfil em uso */
    static void clear() { cur = null; list = new ArrayList<>(); loaded = false; }

    /** deixa de haver perfil em uso (a app fechou): a próxima abertura volta a perguntar */
    static void forgetCurrent() { cur = null; }

    /** pede os perfis à conta (thread de rede) */
    static List<JSONObject> load(Context c) throws Exception {
        JSONArray a = Conta.profilesGet(c).optJSONArray("profiles");
        List<JSONObject> l = new ArrayList<>();
        if (a != null) for (int i = 0; i < a.length(); i++) { JSONObject p = a.optJSONObject(i); if (p != null) l.add(p); }
        set(l);
        return l;
    }

    private static void set(List<JSONObject> l) {
        list = l; loaded = true;
        JSONObject c = cur;
        if (c != null) {   // o perfil em uso foi apagado noutro aparelho
            JSONObject now = find(c.optString("id"));
            if (now == null) cur = null; else cur = now;
        }
    }

    static JSONObject find(String id) { for (JSONObject p : list) if (id != null && id.equals(p.optString("id"))) return p; return null; }

    /** só para os testes de JVM: põe o perfil em uso sem Context */
    static void setCurrentForTest(JSONObject p) { cur = p; }

    /** só para os testes (capturas): perfis de mentira, sem rede */
    static void fake(List<JSONObject> l) { set(l); }

    static JSONObject make(String id, String name, String avatar, String appLang, String audioLang, String subLang) {
        try { return new JSONObject().put("id", id).put("name", name).put("avatar", avatar).put("appLang", appLang).put("audioLang", audioLang).put("subLang", subLang); }
        catch (JSONException e) { throw new IllegalStateException(e); }
    }

    /**
     * Escolhe o perfil: a biblioteca do anterior sai da memória, o áudio preferido e a língua da app passam a ser os dele.
     * Devolve true se a língua da app mudou (as telas já desenhadas têm de se refazer).
     */
    static boolean select(Context c, JSONObject p) {
        cur = p;
        Conta.forget();
        AudioPref.set(c, p.optString("audioLang", ""));
        return Tr.setLang(p.optString("appLang", "auto"));
    }

    /** guarda uma alteração ao perfil em uso na memória (o servidor já a tem) e aplica-a */
    static boolean updated(Context c, JSONObject p) {
        List<JSONObject> l = new ArrayList<>(list);
        for (int i = 0; i < l.size(); i++) if (l.get(i).optString("id").equals(p.optString("id"))) l.set(i, p);
        list = l;
        if (id() != null && id().equals(p.optString("id"))) return select(c, p);
        return false;
    }

    /**
     * Muda só um campo (uma das línguas) de um perfil na memória (o resto fica; a biblioteca não se mexe). Devolve o valor que lá estava, ou null se o perfil
     * já não existe. Com {@code only != null} só muda se o valor atual ainda for esse (desfazer uma gravação que falhou sem pisar uma escolha mais nova).
     */
    static String put(String id, String field, String value, String only) {
        List<JSONObject> l = new ArrayList<>(list);
        for (int i = 0; i < l.size(); i++) {
            JSONObject p = l.get(i);
            if (!p.optString("id").equals(id)) continue;
            String old = p.optString(field, "");
            if (only != null && !only.equals(old)) return null;
            JSONObject now;
            try { now = new JSONObject(p.toString()).put(field, value); }
            catch (JSONException e) { throw new IllegalStateException(e); }
            l.set(i, now);
            list = l;
            if (cur != null && id.equals(cur.optString("id"))) cur = now;
            return old;
        }
        return null;
    }

    static String putAudio(String id, String code, String only) { return put(id, "audioLang", code, only); }

    static void added(JSONObject p) { List<JSONObject> l = new ArrayList<>(list); l.add(p); list = l; loaded = true; }

    static void removed(String id) {
        List<JSONObject> l = new ArrayList<>();
        for (JSONObject p : list) if (!p.optString("id").equals(id)) l.add(p);
        list = l;
        if (id.equals(id())) cur = null;
    }

    /** nome da língua da app / do áudio / das legendas, na língua da interface */
    static String langLabel(String code) {
        switch (code) {
            case "auto": return Tr.t("Automática");
            case "pt": return Tr.t("Português");
            case "en": return Tr.t("Inglês");
            case "es": return Tr.t("Espanhol");
            case "fr": return Tr.t("Francês");
            case "de": return Tr.t("Alemão");
            case "it": return Tr.t("Italiano");
            default: return Tr.t("Qualquer");   // sem preferência (há sempre som e legendas)
        }
    }

    /** a língua da app mostra-se no seu próprio nome (como na web) */
    static String appLangLabel(String code) {
        switch (code) {
            case "pt": return "Português";
            case "en": return "English";
            case "es": return "Español";
            case "fr": return "Français";
            case "de": return "Deutsch";
            default: return Tr.t("Automática");
        }
    }
}
