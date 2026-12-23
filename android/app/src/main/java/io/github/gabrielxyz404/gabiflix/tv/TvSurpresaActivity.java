package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;

/**
 * «Surpresa» na TV: um filme ou série ao calhar. A escolha é a de {@link SurpresaRegra} (a mesma da web); aqui juntam-se os dados como em ui/js/surpresa.js:
 * até 4 vistos + 4 de Mais tarde (a ficha de cada um fica guardada) e os catálogos «top» dos 2 géneros que mais aparecem.
 */
public class TvSurpresaActivity extends TvBase {
    private static final int PER_KIND = 4, META_MAX = 60;
    private static final Map<String, List<String>> SHOWN = new HashMap<>();   // o que já saiu nesta sessão, por perfil

    private ImageView backdrop, poster;
    private TextView name, meta, why, whySub, note, message;
    private View skeleton;
    private LinearLayout buttons;
    private Ui.IconBtn see, trailer, later, again, retry;
    private JSONObject chosen;
    private int run;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        build();
        roll(false);
    }

    private void build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        backdrop = new ImageView(this);
        backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        backdrop.setAlpha(0.22f);
        root.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClipChildren(false);
        poster = new ImageView(this);
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setBackground(Ui.round(0xFF1A1A21, Ui.du(this, 24)));
        poster.setClipToOutline(true);
        row.addView(poster, new LinearLayout.LayoutParams(Ui.du(this, 420), Ui.du(this, 630)));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setClipChildren(false);
        info.addView(Ui.textPx(this, Tr.t("Surpresa"), 30, true, 0xFFA1A1AA));

        LinearLayout bars = new LinearLayout(this);
        bars.setOrientation(LinearLayout.VERTICAL);
        for (int[] s : new int[][]{{700, 80}, {420, 36}, {900, 110}}) {
            View v = new View(this);
            v.setBackground(Ui.round(0xFF1A1A21, Ui.du(this, 16)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.du(this, s[0]), Ui.du(this, s[1]));
            lp.topMargin = Ui.du(this, 24);
            bars.addView(v, lp);
        }
        skeleton = bars;
        info.addView(bars);

        name = line(info, 76, true, 0xFFF4F4F6, 2, 12);
        meta = line(info, 32, false, 0xFFA1A1AA, 1, 8);
        why = line(info, 36, true, 0xFFF4F4F6, 2, 32);
        whySub = line(info, 30, false, 0xFFA1A1AA, 2, 6);
        message = line(info, 34, false, 0xFFF4F4F6, 3, 24);

        buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setClipChildren(false);
        buttons.setClipToPadding(false);
        see = button("play", Tr.t("Ver"), true);
        trailer = button("film", Tr.t("Trailer"), false);
        later = button("plus", Tr.t("Mais Tarde"), false);
        again = button("shuffle", Tr.t("Outra"), false);
        retry = button("refresh", Tr.t("Tentar de novo"), true);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, -2);
        bl.topMargin = Ui.du(this, 40);
        info.addView(buttons, bl);
        note = line(info, 26, false, 0xFFA1A1AA, 1, 28);
        note.setText(Tr.t("Não repete o que já viste"));
        see.setOnClickListener(v -> openDetail());
        trailer.setOnClickListener(v -> openTrailer());
        later.setOnClickListener(v -> toggleLater());
        again.setOnClickListener(v -> roll(true));
        retry.setOnClickListener(v -> roll(false));

        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(0, -2, 1f);
        il.leftMargin = Ui.du(this, 80);
        row.addView(info, il);
        FrameLayout.LayoutParams rl = new FrameLayout.LayoutParams(-1, -1);
        rl.leftMargin = rl.rightMargin = Ui.safeX(this);
        root.addView(row, rl);
        setContentView(root);
    }

    private TextView line(LinearLayout to, int px, boolean bold, int color, int max, int top) {
        TextView t = Ui.textPx(this, "", px, bold, color);
        t.setMaxLines(max);
        t.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.du(this, top);
        t.setVisibility(View.GONE);
        to.addView(t, lp);
        return t;
    }

    private Ui.IconBtn button(String icon, String text, boolean primary) {
        Ui.IconBtn b = new Ui.IconBtn(this, icon, text, primary);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = Ui.du(this, 16);
        buttons.addView(b, lp);
        b.setVisibility(View.GONE);
        return b;
    }

    // ---------- escolher ----------
    /** @param fromAgain veio do «Outra»: o foco volta a ele */
    private void roll(boolean fromAgain) {
        final int n = ++run;
        chosen = null;
        for (View v : new View[]{name, meta, why, whySub, message, note, see, trailer, later, again, retry}) v.setVisibility(View.GONE);
        skeleton.setVisibility(View.VISIBLE);
        poster.setImageDrawable(null);
        backdrop.setImageDrawable(null);
        final Context c = getApplicationContext();
        Net.async(() -> choose(c), (res, e) -> {
            if (n != run || !alive()) return;
            skeleton.setVisibility(View.GONE);
            if (res == null) {
                if (e != null) Log.w("gftv", "surpresa: " + e.getClass().getSimpleName());
                message.setText(e != null ? Tr.t("Não foi possível carregar.") : Tr.t("Não há nada novo para sugerir."));
                message.setVisibility(View.VISIBLE);
                retry.setVisibility(View.VISIBLE);
                retry.requestFocus();
                return;
            }
            paint(res, fromAgain);
        });
    }

    /** thread de rede: null = não há nada novo; exceção = sem rede */
    private static JSONObject choose(Context c) throws Exception {
        final Map<String, JSONObject> lib = Conta.loggedIn(c) ? Conta.library(c, Conta.LIBRARY_TTL_MS) : new HashMap<>();
        List<JSONObject> seen = new ArrayList<>(), later = new ArrayList<>();
        List<String> watched = new ArrayList<>();
        for (JSONObject it : lib.values()) {
            String id = it.optString("_id"), type = it.optString("type");
            if (!id.matches("tt\\d+") || !("movie".equals(type) || "series".equals(type))) continue;
            if (SurpresaRegra.seen(it.optJSONObject("state"))) { watched.add(id); seen.add(it); }
            else if (!it.optBoolean("removed") && !it.optBoolean("temp")) later.add(it);
        }
        Collections.sort(seen, (a, b) -> seenAt(b).compareTo(seenAt(a)));
        Collections.sort(later, (a, b) -> b.optString("_ctime").compareTo(a.optString("_ctime")));
        List<JSONObject> items = new ArrayList<>(seen.subList(0, Math.min(PER_KIND, seen.size())));
        final int nSeen = items.size();
        items.addAll(later.subList(0, Math.min(PER_KIND, later.size())));

        final SharedPreferences prefs = c.getSharedPreferences("gf-surpresa", Context.MODE_PRIVATE);
        List<Future<JSONObject>> metas = new ArrayList<>();
        for (final JSONObject it : items) metas.add(Net.SIDE.submit((Callable<JSONObject>) () -> seedMeta(prefs, it.optString("type"), it.optString("_id"))));
        JSONArray seeds = new JSONArray(), cands = new JSONArray();
        final Map<String, Integer> count = new HashMap<>();
        for (int i = 0; i < items.size(); i++) {
            JSONObject it = items.get(i), m = metas.get(i).get();
            JSONObject s = m != null ? new JSONObject(m.toString()) : new JSONObject();
            s.put("id", it.optString("_id")).put("name", it.optString("name")).put("kind", i < nSeen ? "seen" : "later");
            seeds.put(s);
            if (m == null) continue;
            if (i >= nSeen) cands.put(new JSONObject(s.toString()).put("type", it.optString("type")).put("poster", it.optString("poster")).put("later", true));
            JSONArray g = s.optJSONArray("genres");
            for (int k = 0; g != null && k < g.length(); k++) { Integer old = count.get(g.optString(k)); count.put(g.optString(k), old == null ? 1 : old + 1); }
        }
        List<String> genres = new ArrayList<>(count.keySet());
        Collections.sort(genres, (a, b) -> count.get(b) - count.get(a));
        if (genres.size() > 2) genres = genres.subList(0, 2);
        if (genres.isEmpty()) genres = Collections.singletonList("");
        List<Future<JSONArray>> cats = new ArrayList<>();
        for (String g : genres) for (final String type : new String[]{"movie", "series"}) {
            final String url = Conta.CINEMETA + "/catalog/" + type + "/top" + (g.isEmpty() ? "" : "/genre=" + android.net.Uri.encode(g)) + ".json";
            cats.add(Net.SIDE.submit((Callable<JSONArray>) () -> {
                try {
                    JSONArray a = new JSONObject(Net.getCached(url, Net.TTL_MS, 6500)).optJSONArray("metas");
                    for (int i = 0; a != null && i < a.length(); i++) { JSONObject m = a.getJSONObject(i); if (m.optString("type").isEmpty()) m.put("type", type); }
                    return a;
                } catch (Exception e) { return null; }
            }));
        }
        boolean any = false;
        for (Future<JSONArray> f : cats) {
            JSONArray a = f.get();
            if (a == null) continue;
            any = true;
            for (int i = 0; i < a.length(); i++) cands.put(a.getJSONObject(i));
        }
        if (!any) throw new java.io.IOException("sem catálogos");

        String profile = Perfis.id() == null ? "" : Perfis.id();
        List<String> done;
        synchronized (SHOWN) {
            done = SHOWN.get(profile);
            if (done == null) { done = new ArrayList<>(); SHOWN.put(profile, done); }
        }
        String today = today();
        for (int tries = 0; tries < 3; tries++) {
            JSONObject pick = pick(seeds, cands, watched, done, today);
            if (pick == null && !done.isEmpty()) { done.clear(); pick = pick(seeds, cands, watched, done, today); }   // já saíram todos: recomeça
            if (pick == null) return null;
            JSONObject item = null;
            for (int i = 0; i < cands.length() && item == null; i++) if (pick.getString("id").equals(cands.getJSONObject(i).optString("id"))) item = cands.getJSONObject(i);
            done.add(pick.getString("id"));
            JSONObject m = null;
            try { m = Conta.meta(item.optString("type"), item.optString("id")); } catch (Exception ignored) { }
            String released = m == null ? "" : m.optString("released");
            if (released.length() >= 10 && released.substring(0, 10).compareTo(today) > 0) continue;   // afinal ainda não estreou
            JSONObject full = m != null ? m : new JSONObject(item.toString());
            full.put("id", item.optString("id"));
            if (full.optString("type").isEmpty()) full.put("type", item.optString("type"));
            if (full.optString("poster").isEmpty()) full.put("poster", item.optString("poster"));
            for (LocalSearch.Entry e : LocalSearch.index()) if (e.id.equals(item.optString("id"))) { full.put("name", e.name); break; }
            if (full.optString("name").isEmpty()) full.put("name", item.optString("name"));
            return new JSONObject().put("pick", pick).put("meta", full);
        }
        return null;
    }

    private static JSONObject pick(JSONArray seeds, JSONArray cands, List<String> watched, List<String> done, String today) throws Exception {
        JSONArray exclude = new JSONArray();
        for (String id : watched) exclude.put(id);
        for (String id : done) exclude.put(id);
        return SurpresaRegra.pick(new JSONObject().put("seeds", seeds).put("cands", cands).put("exclude", exclude).put("today", today)
                .put("r1", Math.random()).put("r2", Math.random()));
    }

    private static String seenAt(JSONObject it) {
        JSONObject st = it.optJSONObject("state");
        String t = st == null ? "" : st.optString("lastWatched");
        return t.isEmpty() ? it.optString("_mtime") : t;
    }

    private static String today() {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date());
    }

    /** a ficha de uma semente, guardada no aparelho (só o que a regra lê); null sem rede */
    private static JSONObject seedMeta(SharedPreferences prefs, String type, String id) {
        try {
            String raw = prefs.getString(id, null);
            if (raw != null) return new JSONObject(raw);
            JSONObject m = Conta.meta(type, id), slim = new JSONObject();
            for (String k : new String[]{"genres", "cast", "director"}) {
                Object v = m.opt(k);
                if (v == null && "genres".equals(k)) v = m.opt("genre");
                JSONArray a = v instanceof JSONArray ? (JSONArray) v : v == null ? new JSONArray() : new JSONArray().put(v);
                JSONArray cut = new JSONArray();
                for (int i = 0; i < a.length() && i < ("cast".equals(k) ? 4 : 20); i++) cut.put(a.get(i));
                slim.put(k, cut);
            }
            if (prefs.getAll().size() >= META_MAX) prefs.edit().clear().apply();
            prefs.edit().putString(id, slim.toString()).apply();
            return slim;
        } catch (Exception e) { return null; }
    }

    // ---------- mostrar ----------
    private void paint(JSONObject res, boolean fromAgain) {
        JSONObject m = res.optJSONObject("meta"), p = res.optJSONObject("pick");
        chosen = m;
        show(name, m.optString("name"));
        String year = m.optString("releaseInfo", m.optString("year")).replaceAll("[–-]$", "");
        show(meta, join(year, "series".equals(m.optString("type")) ? Tr.t("Série") : Tr.t("Filme"), runtime(m.optString("runtime"))));
        // «Porque viste X / guardaste Y»: só o que a regra confirmou para este título
        String from = p.optString("from"), seen = p.isNull("seen") ? "" : p.optString("seen"), saved = p.isNull("later") ? "" : p.optString("later");
        String title = "", sub = "";
        if ("later".equals(from)) title = Tr.t("Está no teu Mais tarde");
        else if ("popular".equals(from)) { title = Tr.t("Popular agora"); sub = Tr.t("Ainda não há histórico neste perfil."); }
        else if (!seen.isEmpty()) {
            title = Tr.t("Porque viste %s").replace("%s", seen);
            if (!saved.isEmpty()) sub = Tr.t("e guardaste %s em Mais tarde.").replace("%s", saved);
        } else if (!saved.isEmpty()) title = Tr.t("Porque guardaste %s").replace("%s", saved);
        show(why, title);
        show(whySub, sub);
        note.setVisibility(View.VISIBLE);
        String art = TvImages.backdropUrl(m);
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        if (art != null && !art.isEmpty()) Ui.imageSized(backdrop, art, dm.widthPixels / 2, dm.heightPixels / 2);
        if (!m.optString("poster").isEmpty()) Ui.imageSized(poster, m.optString("poster"), Ui.du(this, 420), Ui.du(this, 630));
        see.setVisibility(View.VISIBLE);
        trailer.setVisibility(Conta.trailerId(m) != null ? View.VISIBLE : View.GONE);
        later.setVisibility(View.VISIBLE);
        again.setVisibility(View.VISIBLE);
        paintLater(Conta.inLibrary(this, TvImages.idOf(m)));
        (fromAgain ? again : see).requestFocus();
    }

    private static void show(TextView t, String s) { t.setText(s); t.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE); }

    private static String join(String... parts) {
        StringBuilder b = new StringBuilder();
        for (String s : parts) if (!s.isEmpty()) { if (b.length() > 0) b.append(" · "); b.append(s); }
        return b.toString();
    }

    private static String runtime(String r) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)\\s*min").matcher(r);
        if (!m.find()) return "";
        int n = Integer.parseInt(m.group(1));
        return n >= 60 ? n / 60 + " h" + (n % 60 > 0 ? " " + n % 60 + " min" : "") : n + " min";
    }

    private void paintLater(boolean in) { later.setLabel(in ? Tr.t("Na lista") : Tr.t("Mais Tarde")); later.setIcon(in ? "check" : "plus"); }

    // ---------- botões ----------
    private void openDetail() {
        if (chosen == null) return;
        startActivity(new Intent(this, TvDetailActivity.class).putExtra("meta", chosen.toString()).putExtra("autoplay", true));
    }

    private void openTrailer() {
        String yt = chosen == null ? null : Conta.trailerId(chosen);
        if (yt != null) startActivity(new Intent(this, TvTrailerActivity.class).putExtra("yt", yt).putExtra("title", chosen.optString("name")));
    }

    private void toggleLater() {
        final JSONObject m = chosen;
        if (m == null) return;
        if (!Conta.loggedIn(this)) { startActivity(new Intent(this, TvLoginActivity.class)); return; }
        final boolean add = !Conta.inLibrary(this, TvImages.idOf(m));
        paintLater(add);
        final Context c = getApplicationContext();
        Net.async(() -> { Conta.setInLibrary(c, m, add); return true; }, (ok, e) -> {
            if (e != null && alive()) {
                Toast.makeText(this, Tr.t("Não foi possível guardar."), Toast.LENGTH_SHORT).show();
                if (chosen == m) paintLater(Conta.inLibrary(this, TvImages.idOf(m)));
            }
        });
    }
}
