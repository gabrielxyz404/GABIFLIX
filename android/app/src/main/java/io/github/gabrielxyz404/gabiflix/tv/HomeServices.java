package io.github.gabrielxyz404.gabiflix.tv;

import android.content.Context;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Que serviços aparecem no Início e por que ordem: é de cada perfil, guardado neste aparelho. O guardado é «ordem|escondidos» (ids separados por vírgulas);
 * um serviço que a app ganhe depois aparece no fim, e nunca se escondem todos. A parte sem Android testa-se na JVM.
 */
final class HomeServices {
    private HomeServices() {}

    private static final String PREFS = "gf-home-services";

    final List<String> order = new ArrayList<>();
    final Set<String> hidden = new LinkedHashSet<>();

    static HomeServices parse(String saved, List<String> all) {
        HomeServices h = new HomeServices();
        String[] parts = (saved == null ? "" : saved).split("\\|", -1);
        for (String id : parts[0].split(",")) if (all.contains(id) && !h.order.contains(id)) h.order.add(id);
        for (String id : all) if (!h.order.contains(id)) h.order.add(id);
        if (parts.length > 1) for (String id : parts[1].split(",")) if (all.contains(id)) h.hidden.add(id);
        if (h.hidden.size() >= h.order.size()) h.hidden.clear();
        return h;
    }

    String serialize() { return join(order) + "|" + join(hidden); }

    private static String join(Iterable<String> l) {
        StringBuilder b = new StringBuilder();
        for (String s : l) { if (b.length() > 0) b.append(','); b.append(s); }
        return b.toString();
    }

    List<String> visible() {
        List<String> out = new ArrayList<>(order);
        out.removeAll(hidden);
        return out;
    }

    /** mostra ou esconde; false = era o único à vista e fica como está */
    boolean toggle(String id) {
        if (hidden.remove(id)) return true;
        if (visible().size() <= 1) return false;
        hidden.add(id);
        return true;
    }

    /** sobe (-1) ou desce (+1) na ordem; false = já estava na ponta */
    boolean move(String id, int dir) {
        int i = order.indexOf(id), j = i + dir;
        if (i < 0 || j < 0 || j >= order.size()) return false;
        order.set(i, order.get(j));
        order.set(j, id);
        return true;
    }

    private static List<String> allIds() {
        List<String> l = new ArrayList<>();
        for (Services.Service s : Services.ALL) l.add(s.id);
        return l;
    }

    private static String key() { String id = Perfis.id(); return "p-" + (id == null ? "" : id); }

    static HomeServices load(Context c) {
        return parse(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key(), null), allIds());
    }

    void save(Context c) { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key(), serialize()).apply(); }

    /** os serviços do Início, já na ordem do perfil */
    static List<Services.Service> shown(Context c) {
        List<Services.Service> out = new ArrayList<>();
        for (String id : load(c).visible()) out.add(Services.find(id));
        return out;
    }
}
