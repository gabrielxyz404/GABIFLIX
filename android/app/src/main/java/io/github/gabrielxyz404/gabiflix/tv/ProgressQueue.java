package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * O progresso que ainda não chegou à conta (TV): fica no aparelho até a conta confirmar. Antes apagava-se primeiro e gravava-se depois, e uma falha de rede ao sair do
 * filme perdia o ponto. Cada registo leva o perfil em que se viu e a hora; Conta.saveProgress não passa por cima do que outro aparelho viu depois.
 */
final class ProgressQueue {
    private ProgressQueue() {}
    private static final String PREFS = "gf-progress-queue", KEY = "list";
    static final int MAX = 30;
    static final long MAX_AGE_MS = 30L * 24 * 3600_000L;

    interface Saver { void save(JSONObject meta, String videoId, long time, long length, boolean ended, long at, long credits) throws Exception; }

    private static SharedPreferences sp(Context c) { return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE); }
    private static volatile Boolean some;   // se há alguma coisa à espera (evita abrir o ficheiro a cada ecrã)

    static JSONObject item(String videoId, long time, long length, boolean ended, long at, long credits) throws Exception {
        return new JSONObject().put("videoId", videoId == null ? "" : videoId).put("time", time).put("length", length).put("ended", ended)
                .put("at", at > 0 ? at : System.currentTimeMillis()).put("credits", credits);
    }

    static synchronized void add(Context c, String profile, JSONObject meta, JSONArray items) throws Exception {
        JSONArray l = read(c);
        for (int i = 0; i < items.length(); i++) l.put(items.getJSONObject(i).put("meta", meta).put("profile", profile == null ? "" : profile));
        store(c, l);
    }

    static boolean waiting(Context c) { Boolean b = some; if (b == null) some = b = !"[]".equals(sp(c).getString(KEY, "[]")); return b; }

    private static void store(Context c, JSONArray l) {
        some = l.length() > 0;
        sp(c).edit().putString(KEY, l.toString()).commit();   // já no disco: o Fire TV mata a app em segundo plano
    }

    /** fora da thread da tela; true = gravou alguma coisa. Pára na primeira falha: o resto segue na próxima vez, pela mesma ordem */
    static boolean flush(Context c) {
        synchronized (FLUSH) {   // um envio de cada vez; a lista (add, na thread da tela) nunca espera pela rede
            try {
                JSONArray before = read(c);
                JSONArray left = drain(before, Perfis.id(), System.currentTimeMillis(), (m, v, t, l, e, at, cr) -> Conta.saveProgress(c, m, v, t, l, e, at, cr));
                if (left.length() == before.length()) return false;
                synchronized (ProgressQueue.class) {
                    JSONArray now = read(c);
                    for (int i = before.length(); i < now.length(); i++) left.put(now.opt(i));   // o que entrou durante o envio
                    store(c, left);
                }
                return true;
            } catch (Exception e) { return false; }
        }
    }
    private static final Object FLUSH = new Object();
    private static synchronized JSONArray read(Context c) throws Exception { return new JSONArray(sp(c).getString(KEY, "[]")); }

    /** a lógica, sem Android (provada na JVM): devolve o que fica à espera */
    static JSONArray drain(JSONArray list, String profile, long now, Saver s) {
        JSONArray left = new JSONArray();
        boolean stopped = false;
        for (int i = Math.max(0, list.length() - MAX); i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o == null || o.optJSONObject("meta") == null || now - o.optLong("at") > MAX_AGE_MS) continue;
            if (stopped || !o.optString("profile", "").equals(profile == null ? "" : profile)) { left.put(o); continue; }
            try { s.save(o.getJSONObject("meta"), o.optString("videoId"), o.optLong("time"), o.optLong("length"), o.optBoolean("ended"), o.optLong("at"), o.optLong("credits")); }
            catch (Exception e) { stopped = true; left.put(o); }
        }
        return left;
    }
}
