package io.github.gabrielxyz404.gabiflix;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * O índice das transferências. Tudo fica em armazenamento interno privado (noBackupFilesDir): os vídeos em {@code media}; o índice (index.json) e os
 * segredos (secrets.json: endereços, addons, sessão) em {@code meta}. Nada disto sai da app (nem USB, nem MediaStore, nem cópias de segurança). Escrita atómica (tmp + fsync + rename) com cópia anterior (.bak). Nada aqui apaga um vídeo
 * sem a pessoa pedir ({@link #remove}).
 */
final class OfflineStore {
    static final String QUEUED = "fila", ACTIVE = "a_baixar", PAUSED = "pausado", DONE = "concluido", ERROR = "erro";

    final File meta, media;
    private final JSONObject items, secrets;

    OfflineStore(File meta, File media) {
        this.meta = meta;
        this.media = media;
        meta.mkdirs();
        media.mkdirs();
        items = load(new File(meta, "index.json"));
        secrets = load(new File(meta, "secrets.json"));
    }

    private static JSONObject read(File f) {
        if (!f.isFile()) return null;
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int at = 0, n;
            while (at < b.length && (n = in.read(b, at, b.length - at)) > 0) at += n;
            return new JSONObject(new String(b, 0, at, StandardCharsets.UTF_8));
        } catch (Exception e) {
            return null;
        }
    }

    private static JSONObject load(File f) {
        JSONObject o = read(f);
        if (o != null) return o;
        // estragado: fica de lado (nunca se perde) e vale a cópia anterior
        if (f.isFile()) f.renameTo(new File(f.getPath() + ".corrupt"));
        o = read(new File(f.getPath() + ".bak"));
        return o != null ? o : new JSONObject();
    }

    private static void write(File f, JSONObject o) {
        File tmp = new File(f.getPath() + ".tmp");
        try {
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(o.toString().getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            if (read(f) != null) copy(f, new File(f.getPath() + ".bak"));
            if (!tmp.renameTo(f)) throw new IOException("rename");
        } catch (IOException e) {
            tmp.delete();
        }
    }

    private static void copy(File a, File b) throws IOException {
        try (FileInputStream in = new FileInputStream(a); FileOutputStream out = new FileOutputStream(b)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
    }

    /** id ao acaso, só hexadecimal: é o nome dos ficheiros no disco (não diz o título nem o perfil) */
    static String newId() {
        byte[] r = new byte[12];
        new java.security.SecureRandom().nextBytes(r);
        StringBuilder b = new StringBuilder();
        for (byte x : r) b.append(String.format("%02x", x & 0xff));
        return b.toString();
    }

    /** o id da transferência deste vídeo neste perfil, ou null */
    synchronized String find(String profile, String videoId) {
        for (JSONObject o : all()) if (o.optString("profile").equals(profile) && o.optString("videoId").equals(videoId)) return o.optString("id");
        return null;
    }

    /** o caminho está mesmo dentro da pasta (sem "..", sem ligações para fora)? */
    static boolean inside(File dir, String path) {
        if (dir == null || path == null || path.isEmpty()) return false;
        try {
            return new File(path).getCanonicalPath().startsWith(dir.getCanonicalPath() + File.separator);
        } catch (IOException e) {
            return false;
        }
    }

    /** sem extensão de vídeo: o leitor reconhece o formato pelo conteúdo */
    File video(JSONObject it) { return new File(media, it.optString("id")); }
    /**
     * As legendas ficam numa subpasta com nome que o libVLC não procura. Ao lado do vídeo ele carregava-as sozinho (além das que o leitor junta) e, com
     * duas, a app caía ao retomar (SIGSEGV em demux_vaControl). Também não pode ser «subs» nem «subtitles», que ele também vê.
     */
    static final String SUB_DIR = "l";
    File part(String id) { return new File(media, id + ".part"); }
    File poster(String id) { return new File(media, id + ".jpg"); }

    /** cópia do item (quem a muda tem de voltar a gravar com {@link #update}) */
    synchronized JSONObject get(String id) {
        JSONObject o = items.optJSONObject(id);
        try { return o == null ? null : new JSONObject(o.toString()); } catch (Exception e) { return null; }
    }

    synchronized JSONObject secret(String id) {
        JSONObject o = secrets.optJSONObject(id);
        return o == null ? new JSONObject() : o;
    }

    synchronized List<JSONObject> all() {
        List<JSONObject> out = new ArrayList<>();
        java.util.Iterator<String> k = items.keys();
        while (k.hasNext()) { JSONObject o = get(k.next()); if (o != null) out.add(o); }
        java.util.Collections.sort(out, (a, b) -> {
            int c = Long.compare(a.optLong("created"), b.optLong("created"));
            return c != 0 ? c : a.optString("id").compareTo(b.optString("id"));
        });
        return out;
    }

    /** acrescenta; se já existe (mesmo perfil e vídeo) e não acabou em erro, fica como está */
    synchronized boolean add(JSONObject item, JSONObject secret, long now) {
        try {
            String profile = item.optString("profile"), video = item.optString("videoId");
            if (profile.isEmpty() || video.isEmpty()) return false;
            String id = find(profile, video);
            JSONObject old = id == null ? null : items.optJSONObject(id);
            if (id == null) id = newId();
            if (old != null && !ERROR.equals(old.optString("state"))) return false;
            if (old != null) part(id).delete();   // tentar outra vez com outra fonte: o que havia era de outro ficheiro
            item.put("id", id).put("state", QUEUED).put("reason", "").put("done", 0).put("created", now);
            items.put(id, item);
            secrets.put(id, secret);
            write(new File(meta, "secrets.json"), secrets);
            write(new File(meta, "index.json"), items);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** muda só os campos dados; um item apagado entretanto não volta */
    synchronized void update(String id, Object... kv) {
        JSONObject o = items.optJSONObject(id);
        if (o == null) return;
        try {
            for (int i = 0; i + 1 < kv.length; i += 2) o.put((String) kv[i], kv[i + 1]);
        } catch (Exception ignored) {}
        write(new File(meta, "index.json"), items);
    }

    /** muda o estado só se o atual é o esperado (a pessoa pode ter pausado enquanto a transferência corria) */
    synchronized boolean move(String id, String from, String to, String reason) {
        JSONObject o = items.optJSONObject(id);
        if (o == null || !o.optString("state").equals(from)) return false;
        update(id, "state", to, "reason", reason);
        return true;
    }

    synchronized void updateSecret(String id, String key, String value) {
        JSONObject o = secrets.optJSONObject(id);
        if (o == null) return;
        try { o.put(key, value); } catch (Exception ignored) {}
        write(new File(meta, "secrets.json"), secrets);
    }

    synchronized void pause(String id) {
        if (!move(id, QUEUED, PAUSED, "")) move(id, ACTIVE, PAUSED, "");
    }

    synchronized void resume(String id) {
        if (!move(id, PAUSED, QUEUED, "")) move(id, ERROR, QUEUED, "");
    }

    /** a pessoa pediu para apagar (ou cancelar) */
    synchronized void remove(String id) {
        JSONObject o = items.optJSONObject(id);
        if (o == null) return;
        video(o).delete();
        part(id).delete();
        poster(id).delete();
        File[] subs = new File(media, SUB_DIR).listFiles();
        if (subs != null) for (File f : subs) if (f.getName().startsWith(id + ".")) f.delete();
        items.remove(id);
        secrets.remove(id);
        write(new File(meta, "index.json"), items);
        write(new File(meta, "secrets.json"), secrets);
        // as cópias anteriores também deixam de ter os endereços deste item
        write(new File(meta, "secrets.json"), secrets);
    }

    /** o próximo a transferir: o mais antigo em fila (ou interrompido a meio), saltando os bloqueados agora */
    synchronized JSONObject next(Set<String> blocked) {
        for (JSONObject o : all()) {
            String s = o.optString("state");
            if ((QUEUED.equals(s) || ACTIVE.equals(s)) && !blocked.contains(o.optString("id"))) return o;
        }
        return null;
    }

    synchronized boolean pending() { return next(new java.util.HashSet<>()) != null; }

    /** as legendas guardadas de um item: [{path, lang, name}] com caminhos completos (só as que existem) */
    JSONArray subs(JSONObject it) {
        JSONArray out = new JSONArray(), in = it.optJSONArray("subs");
        if (in != null) for (int i = 0; i < in.length(); i++) {
            JSONObject s = in.optJSONObject(i);
            if (s == null) continue;
            File f = new File(media, s.optString("file"));
            if (!f.isFile() || !inside(media, f.getPath())) continue;
            try { out.put(new JSONObject().put("path", f.getAbsolutePath()).put("lang", s.optString("lang")).put("name", s.optString("name"))); } catch (Exception ignored) {}
        }
        return out;
    }
}
