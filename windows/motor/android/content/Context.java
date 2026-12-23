package android.content;
import java.io.File;
/** Substitutos mínimos do Android: o motor das legendas é o do telemóvel, compilado sem alterações (ver windows/LEITOR.md). */
public class Context {
    public static final int MODE_PRIVATE = 0;
    public static final String ACTIVITY_SERVICE = "activity";
    /** a pasta de dados do motor, posta ao arrancar */
    public static File raiz;
    public Context getApplicationContext() { return this; }
    public File getCacheDir() { File f = new File(raiz, "cache"); f.mkdirs(); return f; }
    public File getFilesDir() { raiz.mkdirs(); return raiz; }
    public SharedPreferences getSharedPreferences(String nome, int modo) { return SharedPreferences.de(new File(getFilesDir(), nome + ".properties")); }
    public Object getSystemService(String n) { return ACTIVITY_SERVICE.equals(n) ? new android.app.ActivityManager() : null; }
}
