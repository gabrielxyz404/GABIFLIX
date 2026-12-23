package android.content;
public class Intent {
    private final android.os.Bundle b;
    Class<?> classe;
    public Intent(Context c, Class<?> servico) { b = null; classe = servico; }
    public Intent(android.os.Bundle b) { this.b = b; }
    public android.os.Bundle getExtras() { return b; }
}
