package io.github.gabrielxyz404.gabiflix.tv;

import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import io.github.gabrielxyz404.gabiflix.AppUpdate;
import io.github.gabrielxyz404.gabiflix.CrashReporter;
import io.github.gabrielxyz404.gabiflix.PlayerActivity;

/**
 * Definições da TV, num ecrã inteiro (no lugar da antiga folha «Conta»). Só há linhas que fazem mesmo alguma coisa. Cada página é desenhada quando se entra
 * nela; Voltar leva à lista principal (com o foco na linha de onde se veio) e, na principal, fecha. Muda na hora, sem botão de guardar.
 */
public class TvSettingsActivity extends TvBase {

    private static final String[] PAGES = {"conta", "ver", "lingua", "servicos", "addons", "ajuda", "sobre"};

    private FrameLayout root;
    private String page = "";
    private String lastFromMain = "conta";
    private int focusIndex;
    private boolean paused;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.bg(this, TvPecas.NOITE));
        setContentView(root);
        String start = b != null ? b.getString("page", "") : getIntent().getStringExtra("page");
        if (b != null) { lastFromMain = b.getString("from", "conta"); focusIndex = b.getInt("focus", 0); }
        open(start == null ? "" : start);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("page", page);
        out.putString("from", lastFromMain);
        out.putInt("focus", focusIndex);
    }

    @Override
    protected void onPause() {
        super.onPause();
        paused = true;
    }

    /** ao voltar de «Quem está a ver?» ou dos perfis: o nome, o avatar, as línguas e a ordem dos serviços podem ter mudado */
    @Override
    protected void onResume() {
        super.onResume();
        if (!Conta.loggedIn(this)) { finish(); return; }
        if (paused) { paused = false; open(page); }
    }

    @Override
    public void onBackPressed() {
        if (!page.isEmpty()) { open(""); return; }
        super.onBackPressed();
    }

    private void open(String p) {
        if (p.isEmpty()) { if (!page.isEmpty()) lastFromMain = page; }
        else if (!p.equals(page)) focusIndex = 0;
        page = p;
        root.removeAllViews();
        switch (p) {
            case "conta": account(); break;
            case "ver": watch(); break;
            case "servicos": services(); break;
            case "addons": addons(); break;
            case "ajuda": help(); break;
            case "sobre": about(); break;
            default: page = ""; main(); break;
        }
    }

    // ---------- peças ----------
    private int du(float v) { return Ui.du(this, v); }

    private FrameLayout sheet(String title) {
        FrameLayout f = new FrameLayout(this);
        root.addView(f, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TvPecas.em(f, TvPecas.txt(this, "‹  " + Tr.t("Definições"), 26, false, TvPecas.SEC), 96, 64, 0, 0);
        TvPecas.em(f, TvPecas.titulo(this, title, 72), 96, 112, 660, 0);
        return f;
    }

    private void para(FrameLayout f, String s, float x, float y, float w) {
        TextView t = TvPecas.txt(this, s, 28, false, TvPecas.SEC);
        t.setLineSpacing(0, 1.25f);
        TvPecas.em(f, t, x, y, w, 0);
    }

    /** linha: nome à esquerda, valor e «›» (ou um interruptor) à direita */
    private LinearLayout line(String name, String value, Boolean on, Runnable click) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(du(30), 0, du(30), 0);
        r.setBackground(TvPecas.foco(this, 0xFF141419, 18));
        r.setFocusable(true);
        r.setClickable(true);
        TextView n = TvPecas.dentro(this, name, 30, true, 0xFFFFFFFF, TvPecas.ESCURO);
        r.addView(n, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView v = TvPecas.dentro(this, on != null ? (on ? Tr.t("Ligado") : Tr.t("Desligado")) : value, 28, false, TvPecas.SEC, 0xFF44444C);
        v.setMaxWidth(du(420));
        v.setTag("valor");
        r.addView(v);
        if (on != null) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(du(96), du(52));
            lp.leftMargin = du(20);
            Ui.Toggle t = new Ui.Toggle(this, on);
            t.setTag("interruptor");
            r.addView(t, lp);
        } else if (click != null) {
            TextView arrow = TvPecas.dentro(this, "›", 36, false, TvPecas.SEC, 0xFF44444C);
            arrow.setPadding(du(18), 0, 0, 0);
            r.addView(arrow);
        }
        if (click != null) r.setOnClickListener(x -> click.run());
        return r;
    }

    /** o ícone pequeno à esquerda (só na lista principal); muda de cor com o foco, como o texto */
    private LinearLayout icon(LinearLayout row, final String simbolo) {
        ServiceIcon i = new ServiceIcon(this) {
            @Override
            protected void drawableStateChanged() {
                super.drawableStateChanged();
                boolean on = false;
                for (int st : getDrawableState()) on |= st == android.R.attr.state_focused;
                set(simbolo, on ? TvPecas.ESCURO : 0xFFFFFFFF);
            }
        };
        i.set(simbolo, 0xFFFFFFFF);
        i.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(du(36), du(36));
        lp.rightMargin = du(26);
        row.addView(i, 0, lp);
        return row;
    }

    private static void setValue(LinearLayout row, String value) { ((TextView) row.findViewWithTag("valor")).setText(value); }

    private static void setOn(LinearLayout row, boolean on) {
        setValue(row, on ? Tr.t("Ligado") : Tr.t("Desligado"));
        ((Ui.Toggle) row.findViewWithTag("interruptor")).set(on);
    }

    /** linhas umas por baixo das outras; o foco volta a {@code focus} */
    private void rows(FrameLayout f, List<View> l, float x, float y, float w, float h, int focus) {
        for (int i = 0; i < l.size(); i++) {
            TvPecas.em(f, l.get(i), x, y + i * (h + 6), w, h);
            final int index = i;
            l.get(i).setOnFocusChangeListener((v, has) -> { if (has && !page.isEmpty()) focusIndex = index; });
        }
        TvPecas.coluna(l.toArray(new View[0]));
        if (!l.isEmpty()) focusLater(l.get(Math.max(0, Math.min(focus, l.size() - 1))));
    }

    // ---------- principal ----------
    private void main() {
        FrameLayout f = new FrameLayout(this);
        root.addView(f, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TvPecas.em(f, TvPecas.titulo(this, Tr.t("Definições"), 72), 96, 88, 660, 0);
        JSONObject pr = Perfis.current();
        String name = pr != null ? pr.optString("name") : Conta.label(this);
        if (pr != null) TvPecas.em(f, new Avatars.AvatarView(this, pr.optString("avatar", "a1")), 96, 232, 96, 96);
        TextView n = TvPecas.txt(this, name, 40, true, 0xFFFFFFFF);
        n.setMaxLines(1);
        n.setEllipsize(android.text.TextUtils.TruncateAt.END);
        TvPecas.em(f, n, 96, 352, 660, 0);
        String mail = Conta.label(this);
        if (!mail.equals(name)) {
            TextView m = TvPecas.txt(this, mail, 26, false, TvPecas.SEC);
            m.setMaxLines(1);
            m.setEllipsize(android.text.TextUtils.TruncateAt.END);
            TvPecas.em(f, m, 96, 408, 660, 0);
        }
        TvPecas.em(f, TvPecas.txt(this, Tr.t("Voltar fecha as Definições"), 24, false, TvPecas.SEC), 96, 980, 0, 0);

        final List<String> ids = new ArrayList<>();
        final List<View> l = new ArrayList<>();
        HomeServices hs = HomeServices.load(this);
        ids.add("conta"); l.add(icon(line(Tr.t("Conta e perfis"), Perfis.list().isEmpty() ? "" : Tr.f("%d de %d perfis", Perfis.list().size(), Perfis.MAX), null, () -> open("conta")), "account"));
        ids.add("ver"); l.add(icon(line(Tr.t("Ver"), Tr.t("Áudio") + ": " + AudioPref.label(AudioPref.current(this)), null, () -> open("ver")), "ecra"));
        if (pr != null) { ids.add("lingua"); l.add(icon(line(Tr.t("Língua da app"), Perfis.appLangLabel(pr.optString("appLang", "auto")), null, this::chooseAppLang), "globoplay")); }
        ids.add("servicos"); l.add(icon(line(Tr.t("Serviços do Início"), Tr.f("%d de %d", hs.visible().size(), hs.order.size()), null, () -> open("servicos")), "grelha"));
        final LinearLayout add = icon(line(Tr.t("Addons"), "", null, () -> open("addons")), "puzzle");
        ids.add("addons"); l.add(add);
        ids.add("ajuda"); l.add(icon(line(Tr.t("Ajuda"), "", null, () -> open("ajuda")), "ajuda"));
        ids.add("sobre"); l.add(icon(line(Tr.t("Sobre"), Tr.f("Versão %s", version()), null, () -> open("sobre")), "info"));
        LinearLayout out = icon(line(Tr.t("Terminar sessão"), "", null, this::confirmLogout), "sair");
        l.add(out);
        ids.add("sair");
        for (int i = 0; i < l.size(); i++) TvPecas.em(f, l.get(i), 800, i == l.size() - 1 ? 900 : 88 + i * 90, 1024, 84);
        TvPecas.coluna(l.toArray(new View[0]));
        focusLater(l.get(Math.max(0, ids.indexOf(lastFromMain))));

        final android.content.Context c = getApplicationContext();
        Net.async(() -> Conta.addons(c), (a, e) -> { if (alive() && a != null) setValue(add, a.size() == 1 ? Tr.t("1 ligado") : Tr.f("%d ligados", a.size())); });
    }

    private void confirmLogout() {
        String mail = Conta.email(this);
        String volta = mail != null && mail.isEmpty() ? Tr.t("Vais precisar do teu código de convite para voltar a entrar.")   // entrou por código
                : Tr.t("Vai ser preciso o e-mail e a palavra-passe para voltar a entrar.");
        TvPecas.escolha(this, Tr.t("Sair da conta?"), volta, new String[]{Tr.t("Cancelar"), Tr.t("Sair")},
                new Runnable[]{null, () -> { Conta.logout(this); finish(); }}, 0);
    }

    // ---------- conta e perfis ----------
    private void account() {
        FrameLayout f = sheet(Tr.t("Conta e perfis"));
        para(f, Tr.f("Sessão iniciada como %s.", Conta.label(this)), 96, 320, 620);
        List<View> l = new ArrayList<>();
        l.add(line(Tr.t("Trocar de perfil"), "", null, () -> startActivity(new android.content.Intent(this, TvProfilesActivity.class).putExtra("switching", true))));
        l.add(line(Tr.f("Perfis (%d de %d)", Perfis.list().size(), Perfis.MAX), "", null, () -> startActivity(new android.content.Intent(this, TvProfilesActivity.class).putExtra("manage", true))));
        rows(f, l, 800, 248, 1024, 96, focusIndex);
    }

    // ---------- ver ----------
    private void watch() {
        FrameLayout f = sheet(Tr.t("Ver"));
        para(f, Tr.t("Muda na hora, sem botão de guardar."), 96, 248, 620);
        para(f, Tr.t("«Combinar a TV» ajusta a frequência do ecrã à do filme, para não haver solavancos."), 96, 340, 620);
        List<View> l = new ArrayList<>();
        l.add(line(Tr.t("Língua do áudio"), AudioPref.label(AudioPref.current(this)), null, this::chooseAudioLang));
        JSONObject pr = Perfis.current();
        if (pr != null) l.add(line(Tr.t("Língua das legendas"), Perfis.langLabel(pr.optString("subLang", "")), null, this::chooseSubLang));
        final LinearLayout[] rate = new LinearLayout[1], black = new LinearLayout[1];
        rate[0] = line(Tr.t("Combinar a TV com o filme"), null, PlayerActivity.readMatchRate(this), () -> {
            boolean on = !PlayerActivity.readMatchRate(this);
            PlayerActivity.storeMatchRate(this, on);
            setOn(rate[0], on);
        });
        black[0] = line(Tr.t("Fundo preto puro"), null, Ui.amoled(this), () -> {
            Ui.setAmoled(this, !Ui.amoled(this));
            root.setBackgroundColor(Ui.bg(this, TvPecas.NOITE));
            setOn(black[0], Ui.amoled(this));
        });
        l.add(rate[0]);
        l.add(black[0]);
        rows(f, l, 800, 248, 1024, 96, focusIndex);
    }

    private void chooseAudioLang() {
        String cur = AudioPref.current(this);
        int n = AudioPref.CODES.length, focus = 0;
        String[] labels = new String[n];
        Runnable[] acts = new Runnable[n];
        for (int i = 0; i < n; i++) {
            final String code = AudioPref.CODES[i];
            labels[i] = (code.equals(cur) ? "✓   " : "") + AudioPref.label(code);
            acts[i] = () -> saveAudioLang(code);
            if (code.equals(cur)) focus = i;
        }
        TvPecas.escolha(this, Tr.t("Língua do áudio preferida"), Tr.t("As fontes com esta língua aparecem primeiro."), labels, acts, focus);
    }

    /** vale já (fontes e leitor) e grava no perfil em uso; se a gravação falhar volta o valor antigo e diz porquê. Só vai o id e o áudio: o resto do perfil fica como está. */
    private void saveAudioLang(final String code) {
        final android.content.Context c = getApplicationContext();
        final String id = Perfis.id();
        final String old = id == null ? null : Perfis.putAudio(id, code, null);
        AudioPref.set(c, code);
        open(page);
        if (old == null || old.equals(code)) return;
        Net.async(() -> Conta.profileUpdate(c, new JSONObject().put("id", id).put("audioLang", code)), (res, e) -> {
            if (e == null && res != null) return;
            if (Perfis.putAudio(id, old, code) != null && id.equals(Perfis.id())) AudioPref.set(c, old);
            Toast.makeText(c, Tr.t("Sem ligação. Tenta outra vez."), Toast.LENGTH_LONG).show();
            if (alive()) open(page);
        });
    }

    private void chooseSubLang() {
        JSONObject pr = Perfis.current();
        if (pr == null) return;
        String cur = pr.optString("subLang", "");
        String[] codes = Perfis.MEDIA_LANGS;
        String[] labels = new String[codes.length];
        Runnable[] acts = new Runnable[codes.length];
        int focus = 0;
        for (int i = 0; i < codes.length; i++) {
            final String code = codes[i];
            labels[i] = (code.equals(cur) ? "✓   " : "") + Perfis.langLabel(code);
            acts[i] = () -> saveSubLang(code);
            if (code.equals(cur)) focus = i;
        }
        TvPecas.escolha(this, Tr.t("Língua das legendas"), "", labels, acts, focus);
    }

    private void saveSubLang(final String code) {
        final android.content.Context c = getApplicationContext();
        final String id = Perfis.id();
        final String old = id == null ? null : Perfis.put(id, "subLang", code, null);
        open(page);
        if (old == null || old.equals(code)) return;
        Net.async(() -> Conta.profileUpdate(c, new JSONObject().put("id", id).put("subLang", code)), (res, e) -> {
            if (e == null && res != null) return;
            Perfis.put(id, "subLang", old, code);
            Toast.makeText(c, Tr.t("Sem ligação. Tenta outra vez."), Toast.LENGTH_LONG).show();
            if (alive()) open(page);
        });
    }

    // ---------- língua da app ----------
    private void chooseAppLang() {
        JSONObject pr = Perfis.current();
        if (pr == null) return;
        lastFromMain = "lingua";
        String cur = pr.optString("appLang", "auto");
        String[] codes = Perfis.APP_LANGS;
        String[] labels = new String[codes.length];
        Runnable[] acts = new Runnable[codes.length];
        int focus = 0;
        for (int i = 0; i < codes.length; i++) {
            final String code = codes[i];
            labels[i] = (code.equals(cur) ? "✓   " : "") + Perfis.appLangLabel(code);
            acts[i] = () -> saveAppLang(code);
            if (code.equals(cur)) focus = i;
        }
        TvPecas.escolha(this, Tr.t("Língua da app"), "", labels, acts, focus);
    }

    /** os textos só mudam depois de a conta guardar (como em Editar perfil) */
    private void saveAppLang(final String code) {
        final android.content.Context c = getApplicationContext();
        final String id = Perfis.id();
        if (id == null) return;
        Net.async(() -> Conta.profileUpdate(c, new JSONObject().put("id", id).put("appLang", code)), (res, e) -> {
            if (e != null || res == null) { Toast.makeText(c, Tr.t("Sem ligação. Tenta outra vez."), Toast.LENGTH_LONG).show(); return; }
            Perfis.put(id, "appLang", code, null);
            if (id.equals(Perfis.id()) && Tr.setLang(code) && alive()) recreate();
            else if (alive()) open(page);
        });
    }

    // ---------- serviços do Início ----------
    private void services() {
        FrameLayout f = sheet(Tr.t("Serviços do Início"));
        para(f, Tr.t("OK mostra ou esconde. As setas ao lado mudam a ordem. Vale para este perfil nesta TV."), 96, 320, 620);
        para(f, Tr.t("Os cinco primeiros também aparecem no destaque."), 96, 480, 620);
        services(f, focusIndex, 0);
    }

    private final List<View> serviceViews = new ArrayList<>();

    /** as linhas (desenhadas de novo depois de mudar): coluna 0 = o serviço, 1 = subir, 2 = descer */
    private void services(FrameLayout f, int focus, int column) {
        for (View v : serviceViews) f.removeView(v);
        serviceViews.clear();
        final HomeServices h = HomeServices.load(this);
        final View[][] grid = new View[h.order.size()][3];
        for (int i = 0; i < h.order.size(); i++) {
            final String id = h.order.get(i);
            final int index = i;
            LinearLayout row = line(Services.find(id).name, null, !h.hidden.contains(id), () -> {
                if (!h.toggle(id)) { Toast.makeText(this, Tr.t("Tem de ficar pelo menos um serviço."), Toast.LENGTH_SHORT).show(); return; }
                h.save(this);
                services(f, index, 0);
            });
            if (!h.hidden.contains(id) && h.visible().size() == 1) row.findViewWithTag("interruptor").setAlpha(0.35f);   // é o único: não se desliga
            TvPecas.em(f, row, 800, 120 + i * 92, 792, 84);
            grid[i][0] = row;
            for (int k = 1; k <= 2; k++) {
                final int dir = k == 1 ? -1 : 1, col = k;
                TextView arrow = TvPecas.botao(this, k == 1 ? "↑" : "↓");
                arrow.setContentDescription((k == 1 ? Tr.t("Subir") : Tr.t("Descer")) + " " + Services.find(id).name);
                arrow.setOnClickListener(v -> {
                    if (!h.move(id, dir)) return;
                    h.save(this);
                    services(f, index + dir, col);
                });
                // na ponta a seta fica apagada (continua a receber o foco, para o caminho do comando não mudar)
                if (i + dir < 0 || i + dir >= h.order.size()) arrow.setTextColor(TvPecas.cor(0x45FFFFFF, 0x450B0B0F));
                TvPecas.em(f, arrow, k == 1 ? 1612 : 1720, 120 + i * 92, 100, 84);
                grid[i][k] = arrow;
            }
            for (View v : grid[i]) { serviceViews.add(v); v.setId(View.generateViewId()); }
        }
        for (int i = 0; i < grid.length; i++) for (int k = 0; k < 3; k++) {
            final int index = i;
            grid[i][k].setOnFocusChangeListener((v, has) -> { if (has) focusIndex = index; });
            grid[i][k].setNextFocusUpId(grid[Math.max(0, i - 1)][k].getId());
            grid[i][k].setNextFocusDownId(grid[Math.min(grid.length - 1, i + 1)][k].getId());
            grid[i][k].setNextFocusLeftId(grid[i][Math.max(0, k - 1)].getId());
            grid[i][k].setNextFocusRightId(grid[i][Math.min(2, k + 1)].getId());
        }
        focusLater(grid[Math.max(0, Math.min(focus, grid.length - 1))][column]);
    }

    // ---------- addons ----------
    private void addons() {
        final FrameLayout f = sheet(Tr.t("Addons"));
        para(f, Tr.t("Os addons da tua conta. Aqui só se vêem."), 96, 248, 620);
        final TextView state = TvPecas.txt(this, Tr.t("A carregar…"), 30, false, TvPecas.SEC);
        TvPecas.em(f, state, 800, 260, 1024, 0);
        final android.content.Context c = getApplicationContext();
        Net.async(() -> Conta.addons(c), (l, e) -> {
            if (!alive() || !page.equals("addons") || f.getParent() == null) return;
            if (l == null) { state.setText(Tr.t("Sem ligação. Volta atrás e tenta outra vez.")); return; }
            if (l.isEmpty()) { state.setText(Tr.t("Sem addons.")); return; }
            state.setVisibility(View.GONE);
            ScrollView sv = new ScrollView(this);
            sv.setVerticalScrollBarEnabled(false);
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            List<View> rows = new ArrayList<>();
            for (JSONObject a : l) {
                LinearLayout row = line(addonName(a), addonKinds(a), null, null);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, du(96));
                lp.bottomMargin = du(6);
                col.addView(row, lp);
                rows.add(row);
            }
            sv.addView(col);
            TvPecas.em(f, sv, 800, 248, 1024, 778);
            TvPecas.coluna(rows.toArray(new View[0]));
            focusLater(rows.get(0));
        });
    }

    /** o nome do manifesto, nunca um endereço (os endereços dos addons podem levar chaves da conta de quem os pôs) */
    static String addonName(JSONObject addon) {
        JSONObject m = addon.optJSONObject("manifest");
        String n = m == null ? "" : m.optString("name", "").trim();
        return n.isEmpty() || n.contains("://") ? "Addon" : n;
    }

    /** o que o addon dá, pelo manifesto */
    private static String addonKinds(JSONObject addon) {
        JSONObject m = addon.optJSONObject("manifest");
        JSONArray res = m == null ? null : m.optJSONArray("resources");
        boolean streams = false, subs = false, catalogs = false;
        if (res != null) for (int i = 0; i < res.length(); i++) {
            JSONObject o = res.optJSONObject(i);
            String r = o != null ? o.optString("name") : res.optString(i);
            streams |= "stream".equals(r);
            subs |= "subtitles".equals(r);
            catalogs |= "catalog".equals(r);
        }
        List<String> out = new ArrayList<>();
        if (streams) out.add(Tr.t("Fontes"));
        if (subs) out.add(Tr.t("Legendas"));
        if (catalogs) out.add(Tr.t("Catálogos"));
        StringBuilder b = new StringBuilder();
        for (String s : out) { if (b.length() > 0) b.append(" · "); b.append(s); }
        return b.toString();
    }

    // ---------- ajuda ----------
    private void help() {
        FrameLayout f = sheet(Tr.t("Ajuda"));
        para(f, Tr.t("Se algo correu mal, envia um relatório logo a seguir: leva o estado da app e o registo recente para quem trata do FramePlay."), 96, 248, 620);
        final LinearLayout[] row = new LinearLayout[1];
        row[0] = line(Tr.t("Reportar um problema"), "", null, () -> {
            row[0].setEnabled(false);
            setValue(row[0], Tr.t("A enviar…"));
            CrashReporter.settingsReport(ok -> {
                if (!alive()) return;
                row[0].setEnabled(!ok);
                setValue(row[0], ok ? Tr.t("Enviado ✓") : Tr.t("Sem ligação"));
            });
        });
        List<View> l = new ArrayList<>();
        l.add(row[0]);
        rows(f, l, 800, 248, 1024, 96, 0);
    }

    // ---------- sobre ----------
    private String version() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (Exception e) { return "?"; }
    }

    private void about() {
        FrameLayout f = sheet(Tr.t("Sobre"));
        long build = AppUpdate.versionCode(this);
        para(f, Tr.f("Versão %s", version()) + (build > 0 ? " (" + build + ")" : ""), 96, 248, 620);
        para(f, Build.MODEL + " · Android " + Build.VERSION.RELEASE, 96, 300, 620);
        List<View> l = new ArrayList<>();
        l.add(line(Tr.t("Procurar atualização"), "", null, () -> Updater.run(this)));
        rows(f, l, 800, 248, 1024, 96, 0);
    }
}
