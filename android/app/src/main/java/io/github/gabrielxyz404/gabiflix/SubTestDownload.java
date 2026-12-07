package io.github.gabrielxyz404.gabiflix;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Guarda os resultados do teste de legendas na pasta pública Transferências (Downloads): .json (completo) e .txt (resumo + tabela por título).
 * API 29+: MediaStore.Downloads, sem pedir permissões. API 24-28: ficheiro em Downloads (precisa de WRITE_EXTERNAL_STORAGE, pedida pelo ecrã).
 */
final class SubTestDownload {
    private SubTestDownload() {}

    static final class Saved {
        String jsonName, txtName;
        Uri jsonUri, txtUri;
    }

    static boolean needsLegacyPermission(Context c) {
        return Build.VERSION.SDK_INT < 29 && c.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    static Saved save(Context c, long nowMs, String json, String txt) throws IOException {
        Saved s = new Saved();
        String jn = SubTestReport.fileName(nowMs, "json"), tn = SubTestReport.fileName(nowMs, "txt");
        if (Build.VERSION.SDK_INT >= 29) {
            // duas descargas no mesmo minuto têm o mesmo nome: se o MediaStore recusa (já existe), tenta -2, -3...
            IOException last = null;
            for (int i = 1; i <= 6 && s.txtUri == null; i++) {
                try {
                    Uri ju = insert(c, withSuffix(jn, i), "application/json", json);
                    s.jsonUri = ju; s.jsonName = displayName(c, ju, withSuffix(jn, i));
                    s.txtUri = insert(c, withSuffix(tn, i), "text/plain", txt); s.txtName = displayName(c, s.txtUri, withSuffix(tn, i));
                } catch (IOException e) {
                    last = e;
                    if (s.jsonUri != null && s.txtUri == null) { try { c.getContentResolver().delete(s.jsonUri, null, null); } catch (Throwable ignored) {} s.jsonUri = null; }
                }
            }
            if (s.txtUri == null) throw last != null ? last : new IOException("MediaStore recusou o ficheiro");
        } else {
            File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (!dir.exists() && !dir.mkdirs()) throw new IOException("sem pasta Transferências");
            File jf = new File(dir, jn), tf = new File(dir, tn);
            write(jf, json); write(tf, txt);
            MediaScannerConnection.scanFile(c, new String[]{jf.getPath(), tf.getPath()}, new String[]{"application/json", "text/plain"}, null);
            s.jsonName = jn; s.txtName = tn;
            s.jsonUri = FileProvider.getUriForFile(c, c.getPackageName() + ".files", jf);
            s.txtUri = FileProvider.getUriForFile(c, c.getPackageName() + ".files", tf);
        }
        return s;
    }

    /** "nome.txt" -> "nome.txt" (i = 1) ou "nome-2.txt" (i = 2...) */
    static String withSuffix(String name, int i) {
        if (i <= 1) return name;
        int dot = name.lastIndexOf('.');
        return dot < 0 ? name + "-" + i : name.substring(0, dot) + "-" + i + name.substring(dot);
    }

    private static void write(File f, String text) throws IOException {
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(text.getBytes(StandardCharsets.UTF_8)); }
    }

    private static Uri insert(Context c, String name, String mime, String text) throws IOException {
        ContentResolver cr = c.getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.Downloads.DISPLAY_NAME, name);
        v.put(MediaStore.Downloads.MIME_TYPE, mime);
        v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
        v.put(MediaStore.Downloads.IS_PENDING, 1);
        Uri u;
        try { u = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v); } catch (RuntimeException e) { throw new IOException(e); }
        if (u == null) throw new IOException("MediaStore recusou o ficheiro");
        try (OutputStream o = cr.openOutputStream(u)) {
            if (o == null) throw new IOException("sem saída");
            o.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            try { cr.delete(u, null, null); } catch (Throwable ignored) {}
            throw e instanceof IOException ? (IOException) e : new IOException(e);
        }
        ContentValues done = new ContentValues();
        done.put(MediaStore.Downloads.IS_PENDING, 0);
        cr.update(u, done, null, null);
        return u;
    }

    /** o nome final (o MediaStore acrescenta " (1)" se já existir um igual) */
    private static String displayName(Context c, Uri u, String fallback) {
        try (Cursor q = c.getContentResolver().query(u, new String[]{MediaStore.Downloads.DISPLAY_NAME}, null, null, null)) {
            if (q != null && q.moveToFirst() && q.getString(0) != null) return q.getString(0);
        } catch (Throwable ignored) {}
        return fallback;
    }
}
