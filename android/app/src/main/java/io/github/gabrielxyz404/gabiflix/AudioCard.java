package io.github.gabrielxyz404.gabiflix;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** A página do áudio: um cartão no meio do ecrã com uma linha por língua. Uma língua com várias versões abre-as por baixo dela. */
final class AudioCard {
    interface Picked { void set(int id); }

    private final Activity a;
    private final boolean tv;
    private final Dialog d;
    private final List<TrackNames.Group> groups;
    private final Picked picked;
    private final LinearLayout list;
    private int current, open = -1;   // open = o grupo com as versões à vista

    static Dialog show(Activity a, boolean tv, Engine.Track[] tracks, int current, Picked p) {
        int[] ids = new int[tracks.length];
        String[] names = new String[tracks.length];
        for (int i = 0; i < ids.length; i++) { ids[i] = tracks[i].id; names[i] = tracks[i].name; }
        return new AudioCard(a, tv, TrackNames.audio(ids, names, Textos.lingua()), current, p).d;
    }

    private AudioCard(Activity a, boolean tv, List<TrackNames.Group> groups, int current, Picked p) {
        this.a = a; this.tv = tv; this.groups = groups; this.current = current; this.picked = p;
        d = new Dialog(a, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(tv ? 24 : 18), dp(22), dp(tv ? 20 : 14));
        box.setBackground(PageRow.pill(0xF7141419, dp(32)));
        TextView t = new TextView(a);
        t.setText(Textos.t("Áudio"));
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, tv ? 26 : 21);
        PlayerUi.weight(t, 600);
        t.setPadding(dp(18), 0, dp(18), dp(10));
        box.addView(t);
        list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        final int max = Math.round(a.getResources().getDisplayMetrics().heightPixels * 0.68f);
        ScrollView sv = new ScrollView(a) {
            @Override protected void onMeasure(int w, int h) { super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(max, View.MeasureSpec.AT_MOST)); }
        };
        sv.setVerticalScrollBarEnabled(false);
        sv.setFocusable(false);
        sv.addView(list);
        box.addView(sv);
        for (int i = 0; i < groups.size(); i++) if (groups.get(i).items.size() > 1 && groups.get(i).has(current)) open = i;
        fill(-1);
        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.setLayout(Math.min(dp(460), a.getResources().getDisplayMetrics().widthPixels - dp(40)), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setDimAmount(0.4f);
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        d.show();
    }

    private int dp(int v) { return Math.round(v * a.getResources().getDisplayMetrics().density); }

    /** focus = o grupo que fica com o comando; -1 = a faixa em uso */
    private void fill(int focus) {
        list.removeAllViews();
        PageRow on = null;
        for (int i = 0; i < groups.size(); i++) {
            final TrackNames.Group g = groups.get(i);
            final int n = i;
            final boolean many = g.items.size() > 1;
            if (g.comment && i > 0 && !groups.get(i - 1).comment) {
                View line = new View(a);
                line.setBackgroundColor(0x24FFFFFF);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(1));
                lp.setMargins(dp(18), dp(8), dp(18), dp(8));
                list.addView(line, lp);
            }
            String title = g.comment ? Textos.t("Comentários") : g.title.isEmpty() ? Textos.t("Áudio") : g.title;
            PageRow r = new PageRow(a, tv, title, g.comment ? g.title : Textos.t(g.note()), false);
            r.choose(g.has(current));
            r.setOnClickListener(v -> { if (many) { open = open == n ? -1 : n; fill(n); } else pick(g.items.get(0).id); });
            list.addView(r, new LinearLayout.LayoutParams(-1, dp(46)));
            if (focus == i || (focus < 0 && !many && g.has(current)) || on == null) on = r;
            if (!many || open != i) continue;
            for (int k = 0; k < g.items.size(); k++) {
                final TrackNames.Item it = g.items.get(k);
                PageRow v = new PageRow(a, tv, Textos.t("Versão " + (k + 1)), Textos.t(it.note), true);
                v.choose(it.id == current);
                v.setOnClickListener(x -> pick(it.id));
                list.addView(v, new LinearLayout.LayoutParams(-1, dp(46)));
                if (focus < 0 && it.id == current) on = v;
            }
        }
        final PageRow f = on;
        if (f != null) { f.requestFocus(); f.post(f::requestFocus); }
    }

    private void pick(int id) { current = id; picked.set(id); d.dismiss(); }
}
